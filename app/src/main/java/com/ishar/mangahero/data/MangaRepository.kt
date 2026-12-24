package com.ishar.mangahero.data

import android.content.Context
import android.content.SharedPreferences
import android.provider.DocumentsContract
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.util.LruCache
import android.util.Xml
import androidx.documentfile.provider.DocumentFile
import org.xmlpull.v1.XmlPullParser
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.FilterInputStream
import java.security.MessageDigest
import java.util.ArrayDeque
import java.util.Locale
import java.util.UUID
import java.util.Properties
import kotlin.math.roundToInt
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_PAGE_BYTES = 80L * 1024 * 1024
private const val PAGE_SIZE_PREFIX_BYTES = 512L * 1024
private const val MAX_ARCHIVE_BYTES = 200L * 1024 * 1024
private const val MAX_ARCHIVE_ENTRIES = 20_000
private const val ROOM_MIGRATION_DONE_KEY = "room-migration-v1-done"
private const val MAX_THUMBNAIL_CACHE_BYTES = 64L * 1024 * 1024
private const val PAGE_PROGRESS_FORMAT = 3

internal enum class LibraryDeleteCheckpoint {
    BEFORE_LIBRARY_FILE_DELETION,
    AFTER_LIBRARY_FILES_DELETED,
    AFTER_PREFERENCES_COMMITTED,
    AFTER_COMPLETION_PROGRESS_SAVED,
    AFTER_CACHE_INVALIDATED
}

internal enum class LibrarySummaryWork {
    GLOBAL_FINGERPRINT,
    FULL_INDEX_SCAN,
    FULL_GROUPING,
    FULL_CACHE_WRITE,
    FULL_READING_HISTORY_SCAN
}

internal data class DeleteSeriesSummaryResult(
    val outcome: DeleteOutcome,
    val updatedSummary: LibrarySummarySnapshot?
)

private data class BookMetadataIndex(
    val identityPath: String,
    val size: Long,
    val modified: Long,
    val pageEntries: List<String>,
    val baseTitle: String,
    val baseChapter: String,
    val suggestedCategory: MangaCategory,
    val chapterName: String?,
    val chapterNumber: String?,
    val categoryMetadataVersion: Int = 1
)

class MangaRepository(context: Context) {
    private val appContext = context.applicationContext
    private val libraryDirectory = File(appContext.filesDir, "manga-library")
    private val libraryIndexDirectory = File(appContext.filesDir, "manga-library-index-v1")
    private val librarySummaryCache = LibrarySummaryCache(
        File(appContext.filesDir, "manga-library-summary-v2.json"),
        pageEntriesResolver = { file -> pageEntriesFor(file) }
    )
    private val librarySummaryRemovalJournal = LibrarySummaryRemovalJournal(
        File(appContext.filesDir, "manga-library-summary-remove-journal-v1")
    )
    /** Page-name lists are loaded only on demand and retained in a byte-bounded LRU. */
    private val pageEntriesCache = PageEntriesCache()
    private val thumbnailCacheDirectory = File(appContext.cacheDir, "manga-cover-thumbnails-v1")
    private val retiredLibraryUndoDirectory = File(appContext.filesDir, "manga-library-undo-v1")
    private val retiredRecycleBinDirectory = File(appContext.filesDir, "manga-recycle-bin-v1")
    private val preferences = appContext.getSharedPreferences("manga-reader", Context.MODE_PRIVATE)

    private companion object {
        const val REFERENCE_SOURCE_PATHS_KEY = "reference-source-paths-v1"
        const val REFERENCE_SOURCE_URIS_KEY = "reference-source-uris-v1"
    }
    private val coverDecodePermits = java.util.concurrent.Semaphore(3)
    private val thumbnailMemoryCache = object : LruCache<String, Bitmap>(
        minOf(32L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 8).toInt()
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val thumbnailCacheLock = Any()
    private val bookIndexLock = Any()
    private val librarySummaryLock = Any()
    private var currentLibrarySummary: LibrarySummaryCacheEntry? = null
    private var currentSummaryNeedsPersistence = false
    @Volatile
    private var currentLibrarySummaryIsTrusted = false
    private var progressWriteInFlight = false
    internal var deleteCheckpointForTesting: ((LibraryDeleteCheckpoint) -> Unit)? = null
    internal var summaryWorkObserverForTesting: ((LibrarySummaryWork) -> Unit)? = null
    private val summaryPreferencesListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        val invalidatesBookSnapshot = key != null && listOf(
            "manual-title:", "manual-chapter:", "source-provider:", "source-manga-folder:",
            "source-folder-uri:", "display-title-override:"
        ).any(key::startsWith)
        val progressChangedExternally = key != null &&
            (key.startsWith("progress:") || key.startsWith("progress-format:")) && !progressWriteInFlight
        if (invalidatesBookSnapshot || progressChangedExternally) {
            synchronized(librarySummaryLock) { currentLibrarySummaryIsTrusted = false }
        }
    }

    init {
        preferences.registerOnSharedPreferenceChangeListener(summaryPreferencesListener)
    }

    // ---- Room metadata store (1.8.0) ----
    // Books, per-book scalar metadata and references live in SQLite (LibraryDb.kt).
    // Until the verified one-time migration flips ROOM_MIGRATION_DONE_KEY, every
    // accessor below transparently uses the legacy stores, so a failed migration
    // leaves the app behaving exactly like 1.7.6 with its data untouched.
    private val libraryDb: LibraryDatabase by lazy { LibraryDatabase.get(appContext) }
    private val libraryDao: LibraryDao by lazy { libraryDb.dao() }
    internal val metaStore: LibraryMetaStore by lazy {
        LibraryMetaStore(libraryDao).also { store ->
            store.onChanged = { key -> handleMetaChanged(key) }
        }
    }

    @Volatile
    private var roomMigrated = false

    private fun handleMetaChanged(key: String) {
        val invalidatesBookSnapshot = listOf(
            "manual-title:", "manual-chapter:", "source-provider:", "source-manga-folder:",
            "source-folder-uri:", "display-title-override:"
        ).any(key::startsWith)
        val progressChangedExternally = (key.startsWith("progress:") || key.startsWith("progress-format:")) &&
            !progressWriteInFlight
        if (invalidatesBookSnapshot || progressChangedExternally) {
            synchronized(librarySummaryLock) { currentLibrarySummaryIsTrusted = false }
        }
    }

    /** True once the Room migration has completed (in this or a previous process).
     *  The flag is re-read every call: the in-app BackupArchive restore strips it
     *  (restored data must re-migrate), and this notices within the same process.
     *  A SYSTEM backup restore is different: it can return the flag without the
     *  database — ensureRoomMigration cross-checks for exactly that case. */
    private fun roomReady(): Boolean {
        if (!preferences.getBoolean(ROOM_MIGRATION_DONE_KEY, false)) {
            if (roomMigrated) {
                roomMigrated = false
                metaStore.invalidate()
            }
            return false
        }
        if (!roomMigrated) {
            metaStore.ensureLoaded()
            roomMigrated = true
        }
        return true
    }

    private val roomMigrationLock = Any()

    /** Runs the one-time migration from an IO entry point; safe to call repeatedly.
     *  Uses its own lock: callers may already hold librarySummaryLock, and the
     *  migration path never takes that lock, so the order stays one-directional. */
    internal fun ensureRoomMigration() {
        synchronized(roomMigrationLock) {
            if (roomReady()) {
                // C-1 cross-check (full-code review, 2026-12-08): a system backup
                // restore / device transfer can bring back the done flag (it lives
                // in SharedPreferences) without the Room database, leaving the
                // library apparently empty forever. Flag set + books table empty
                // + legacy index files still on disk means the database never
                // arrived — rebuild it from the legacy stores. A genuinely empty
                // library has no legacy index files either, so this cannot loop.
                val legacyIndexPresent = libraryIndexDirectory.listFiles().orEmpty()
                    .any { it.isFile && it.extension == "properties" }
                if (legacyIndexPresent &&
                    runCatching { libraryDao.bookCount() }.getOrDefault(1) == 0
                ) {
                    runCatching { migrateLegacyToRoom() }
                    roomReady()
                }
                return
            }
            runCatching { migrateLegacyToRoom() }
            roomReady()
        }
    }

    /**
     * Copies the legacy stores into Room and verifies row counts before flipping the
     * done flag. Legacy data is never deleted — it stays on disk as the backup copy.
     * Any failure leaves the flag unset, so the app keeps using the legacy stores.
     */
    private fun migrateLegacyToRoom(): Boolean {
        // Finish the 1.7.1 name-keyed -> digest-keyed rename first, in the legacy
        // store, so the digest-keyed families below see every book's records.
        val knownFiles = libraryDirectory.listFiles()?.toList().orEmpty() + referencedSourceFiles()
        migrateNameKeyedPreferences(knownFiles)

        val bookRows = libraryIndexDirectory.listFiles().orEmpty()
            .filter { it.isFile && it.extension == "properties" }
            .mapNotNull { readBookIndexFile(it) }
            .map { metadata ->
                BookRow(
                    identityPath = metadata.identityPath,
                    size = metadata.size,
                    modified = metadata.modified,
                    pageCount = metadata.pageEntries.size,
                    pageEntries = metadata.pageEntries.joinToString("\u0001"),
                    title = metadata.baseTitle,
                    chapter = metadata.baseChapter,
                    category = metadata.suggestedCategory.name,
                    chapterName = metadata.chapterName,
                    chapterNumber = metadata.chapterNumber,
                    categoryMetadataVersion = metadata.categoryMetadataVersion
                )
            }
        val metaRows = preferences.all.entries
            .filter { (key, _) -> isMovedMetaKey(key) }
            .mapNotNull { (key, value) -> value?.let { metaRowOfLegacy(key, it) } }
        val uriByPath = HashMap<String, String>()
        referenceUriEntries().forEach { entry ->
            val separator = entry.indexOf('\u0001')
            if (separator > 0) uriByPath[entry.substring(0, separator)] = entry.substring(separator + 1)
        }
        val referenceRows = referenceSourcePaths().map { ReferenceRow(it, uriByPath[it]) }

        libraryDb.runInTransaction {
            libraryDao.clearBooks()
            libraryDao.clearMeta()
            libraryDao.clearReferences()
            bookRows.forEach { libraryDao.upsertBook(it) }
            if (metaRows.isNotEmpty()) libraryDao.upsertMeta(metaRows)
            referenceRows.forEach { libraryDao.upsertReference(it) }
        }
        val verified = libraryDao.bookCount() == bookRows.size &&
            libraryDao.metaCount() == metaRows.size &&
            libraryDao.referenceCount() == referenceRows.size
        if (verified) {
            preferences.edit().putBoolean(ROOM_MIGRATION_DONE_KEY, true).apply()
            metaStore.invalidate()
        }
        return verified
    }

    private fun BookRow.toMetadata(loadPages: Boolean = true): BookMetadataIndex {
        val pages = if (loadPages) {
            if (pageEntries.isEmpty()) emptyList() else pageEntries.split("\u0001")
        } else {
            LazyPageEntries(pageCount, identityPath) { pageEntriesFor(File(identityPath)) }
        }
        return BookMetadataIndex(
            identityPath = identityPath,
            size = size,
            modified = modified,
            pageEntries = pages,
            baseTitle = title,
            baseChapter = chapter,
            suggestedCategory = runCatching { MangaCategory.valueOf(category) }
                .getOrDefault(MangaCategory.NoCategory),
            chapterName = chapterName,
            chapterNumber = chapterNumber,
            categoryMetadataVersion = categoryMetadataVersion
        )
    }

    /** Light projection: page names stay unloaded (lazy), exactly like loadPages=false. */
    private fun BookIndexRow.toMetadata(): BookMetadataIndex = BookMetadataIndex(
        identityPath = identityPath,
        size = size,
        modified = modified,
        pageEntries = LazyPageEntries(pageCount, identityPath) { pageEntriesFor(File(identityPath)) },
        baseTitle = title,
        baseChapter = chapter,
        suggestedCategory = runCatching { MangaCategory.valueOf(category) }
            .getOrDefault(MangaCategory.NoCategory),
        chapterName = chapterName,
        chapterNumber = chapterNumber,
        categoryMetadataVersion = categoryMetadataVersion
    )

    private fun BookMetadataIndex.toRow(): BookRow = BookRow(
        identityPath = identityPath,
        size = size,
        modified = modified,
        pageCount = pageEntries.size,
        pageEntries = pageEntries.joinToString("\u0001"),
        title = baseTitle,
        chapter = baseChapter,
        category = suggestedCategory.name,
        chapterName = chapterName,
        chapterNumber = chapterNumber,
        categoryMetadataVersion = categoryMetadataVersion
    )

    // ---- Dual-store accessors: moved keys read/write Room after migration, the
    // ---- legacy preferences before it; unmoved keys always use preferences.
    // Wrong-type legacy values read as defaults, never ClassCastException.
    private fun metaGetString(key: String, default: String?): String? =
        if (isMovedMetaKey(key) && roomReady()) metaStore.getString(key) ?: default
        else preferences.all[key] as? String ?: default

    private fun metaGetInt(key: String, default: Int): Int =
        if (isMovedMetaKey(key) && roomReady()) metaStore.getInt(key, default)
        else (preferences.all[key] as? Number)?.toInt() ?: default

    private fun metaGetLong(key: String, default: Long): Long =
        if (isMovedMetaKey(key) && roomReady()) metaStore.getLong(key, default)
        else (preferences.all[key] as? Number)?.toLong() ?: default

    private fun metaGetBoolean(key: String, default: Boolean): Boolean =
        if (isMovedMetaKey(key) && roomReady()) metaStore.getBoolean(key, default)
        else preferences.all[key] as? Boolean ?: default

    private fun storeContains(key: String): Boolean =
        if (isMovedMetaKey(key) && roomReady()) metaStore.contains(key)
        else preferences.contains(key)

    private fun storeValue(key: String): Any? =
        if (isMovedMetaKey(key) && roomReady()) metaStore.value(key)
        else preferences.all[key]

    /** An editor that routes each key to its current store (see isMovedMetaKey). */
    private fun dualEdit(): DualEditor = DualEditor(
        preferences.edit(),
        if (roomReady()) metaStore.edit() else null
    )

    private class DualEditor(
        private val prefsEditor: android.content.SharedPreferences.Editor,
        private val metaEditor: LibraryMetaStore.Editor?
    ) {
        private fun meta(key: String): LibraryMetaStore.Editor? =
            metaEditor?.takeIf { isMovedMetaKey(key) }

        fun putString(key: String, value: String?): DualEditor = apply {
            val target = meta(key)
            if (target != null) target.putString(key, value) else prefsEditor.putString(key, value)
        }

        fun putInt(key: String, value: Int): DualEditor = apply {
            val target = meta(key)
            if (target != null) target.putInt(key, value) else prefsEditor.putInt(key, value)
        }

        fun putLong(key: String, value: Long): DualEditor = apply {
            val target = meta(key)
            if (target != null) target.putLong(key, value) else prefsEditor.putLong(key, value)
        }

        fun putBoolean(key: String, value: Boolean): DualEditor = apply {
            val target = meta(key)
            if (target != null) target.putBoolean(key, value) else prefsEditor.putBoolean(key, value)
        }

        fun putFloat(key: String, value: Float): DualEditor = apply {
            // No moved key holds a Float; floats always stay in preferences.
            prefsEditor.putFloat(key, value)
        }

        fun remove(key: String): DualEditor = apply {
            val target = meta(key)
            if (target != null) target.remove(key) else prefsEditor.remove(key)
        }

        fun apply() {
            metaEditor?.apply()
            prefsEditor.apply()
        }

        fun commit(): Boolean {
            val metaSaved = metaEditor?.commit() ?: true
            val prefsSaved = prefsEditor.commit()
            return metaSaved && prefsSaved
        }
    }

    @Synchronized
    fun importUri(uri: Uri, sourceName: String): List<File> {
        require(!isLibraryFileUri(uri)) { "The app library cannot be imported as an original source." }
        val knownChapters = LibraryChapterIndex(listBooks())
        return try {
            // Single-file pick: no parent-folder grant, so no source-folder cleanup here;
            // folder imports clean their emptied source folders (see importFromFolder).
            importSourceByMoving(uri, sourceName, null, knownChapters).files
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            throw ImportFailureException(
                ImportFailure(sourceName, conciseImportError(error), 1, false, null)
            )
        }
    }


    /** Sources whose import succeeded but provider deletion was denied or otherwise failed. */
    fun pendingSourceCleanupWarnings(): List<SourceCleanupWarning> = preferences.all.keys
        .filter { it.startsWith(PENDING_SOURCE_CLEANUP_PREFIX) }
        .mapNotNull { key -> Uri.parse(key.removePrefix(PENDING_SOURCE_CLEANUP_PREFIX)).let { uri ->
            preferences.getString(key, null)?.let { SourceCleanupWarning(uri, it) }
        } }

    fun savedImportFolderUri(): Uri? = (preferences.all[IMPORT_FOLDER_URI] as? String)
        ?.let { runCatching { Uri.parse(it) }.getOrNull() }

    /** The one folder every book lives in (1.6 model): imports move originals into it. */
    fun savedLibraryFolderUri(): Uri? = (preferences.all[LIBRARY_FOLDER_URI] as? String)
        ?.let { runCatching { Uri.parse(it) }.getOrNull() }

    fun savedLibraryFolderName(): String? = preferences.all[LIBRARY_FOLDER_NAME] as? String

    fun setLibraryFolder(uri: Uri): String? {
        val name = runCatching { DocumentFile.fromTreeUri(appContext, uri)?.name }.getOrNull()
        preferences.edit()
            .putString(LIBRARY_FOLDER_URI, uri.toString())
            .putString(LIBRARY_FOLDER_NAME, name)
            .apply()
        return name
    }

    fun savedImportFolderName(): String? = preferences.all[IMPORT_FOLDER_NAME] as? String

    /** Rename a Library title's local display identity without touching source folders or CBZ files. */
    @Synchronized
    fun renameSeries(series: MangaSeries, newTitle: String): Boolean {
        val label = newTitle.trim().replace(Regex("\\s+"), " ")
        if (label.isBlank()) return false
        if (label.equals(series.title, ignoreCase = true)) return true
        val newIdentity = "title:${label.lowercase(Locale.ROOT)}"
        val collision = groupMangaBooks(listBooks()).any { it.identity == newIdentity && it.identity != series.identity }
        if (collision) return false
        val editor = dualEdit()
        series.allChapters.forEach { book ->
            editor.putString(displayTitleOverridePreferenceKey(book.file), label)
        }
        val oldIdentity = series.identity
        listOf(
            "category:", "category-prompt-handled:", "series-color-override:",
            "title-progress-file:", "title-progress-size:", "title-progress-modified:",
            "title-progress-chapter:", "title-progress-page:", "title-progress-slice:",
            "title-progress-reset:"
        ).forEach { prefix ->
            val oldKey = "$prefix$oldIdentity"
            val newKey = "$prefix$newIdentity"
            if (storeContains(oldKey) && !storeContains(newKey)) {
                when (val value = storeValue(oldKey)) {
                    is String -> editor.putString(newKey, value)
                    is Int -> editor.putInt(newKey, value)
                    is Long -> editor.putLong(newKey, value)
                    is Float -> editor.putFloat(newKey, value)
                    is Boolean -> editor.putBoolean(newKey, value)
                }
            }
            // The old identity is fully migrated: leaving its keys behind would let
            // a future title that takes the old name inherit this title's state.
            editor.remove(oldKey)
        }
        return editor.commit()
    }

    /**
     * Combine existing Library titles by writing reversible per-copy display-title overrides only.
     * The source/provider metadata and all original CBZ bytes remain untouched.
     */
    @Synchronized
    fun mergeTitles(seriesToMerge: List<MangaSeries>, displayTitle: String): Boolean {
        val label = displayTitle.trim().replace(Regex("\\s+"), " ").take(120)
        val requestedIds = seriesToMerge.map { it.identity }.distinct()
        if (requestedIds.size < 2 || label.isBlank()) return false
        val available = groupMangaBooks(listBooks())
        val selected = requestedIds.mapNotNull { id -> available.firstOrNull { it.identity == id } }
        if (selected.size != requestedIds.size) return false
        val selectedIds = selected.mapTo(mutableSetOf()) { it.identity }
        val targetIdentity = "title:${label.lowercase(Locale.ROOT)}"
        if (available.any { it.identity == targetIdentity && it.identity !in selectedIds }) return false
        val physicalBooks = selected.flatMap { it.allChapters }
            .distinctBy { runCatching { it.file.canonicalPath }.getOrDefault(it.file.absolutePath) }
        if (physicalBooks.size < 2) return false

        val editor = dualEdit()
        physicalBooks.forEach { book ->
            editor.putString(displayTitleOverridePreferenceKey(book.file), label)
        }

        // Continue Reading resolves to the latest per-title saved chapter; per-file page/history
        // records remain untouched for every chapter and source title.
        val latestProgress = selected.mapNotNull { sourceSeries ->
            val progress = titleProgress(sourceSeries) ?: return@mapNotNull null
            val timestamp = metaGetLong(historyPreferenceKey(progress.book.file), 0L)
            Triple(timestamp, progress, groupMangaBooks(sourceSeries.allChapters).singleOrNull()?.identity ?: sourceSeries.identity)
        }.maxByOrNull { it.first }
        latestProgress?.let { (_, progress, _) ->
            editor.putString(titleProgressFileKey(targetIdentity), progress.book.file.name)
                .putLong(titleProgressSizeKey(targetIdentity), progress.book.file.length())
                .putLong(titleProgressModifiedKey(targetIdentity), progress.book.file.lastModified())
                .putString(titleProgressChapterKey(targetIdentity), progress.book.chapter)
                .putInt(titleProgressPageKey(targetIdentity), progress.pageIndex)
                .putInt(titleProgressSliceKey(targetIdentity), progress.sliceIndex)
        }
        val resetBaseline = latestProgress?.third?.let { sourceIdentity ->
            metaGetBoolean(titleProgressResetKey(sourceIdentity), false)
        } ?: selected.any { sourceSeries ->
            val sourceIdentity = groupMangaBooks(sourceSeries.allChapters).singleOrNull()?.identity ?: sourceSeries.identity
            metaGetBoolean(titleProgressResetKey(sourceIdentity), false)
        }
        if (resetBaseline) editor.putBoolean(titleProgressResetKey(targetIdentity), true)
        else editor.remove(titleProgressResetKey(targetIdentity))
        return editor.commit()
    }

    /** Corrects only a local chapter label; source CBZ bytes and source metadata remain unchanged. */
    @Synchronized
    fun setManualChapterLabel(book: MangaBook, label: String): MangaBook {
        val trimmed = label.trim()
        val editor = dualEdit()
        if (trimmed.isBlank()) editor.remove(manualChapterPreferenceKey(book.file))
        else editor.putString(manualChapterPreferenceKey(book.file), trimmed)
        check(editor.commit()) { "Could not save the local chapter label." }
        return listBooks().firstOrNull { it.file.name == book.file.name } ?: book.copy(
            chapter = trimmed.ifBlank { book.chapter }, chapterName = null, chapterNumber = null
        )
    }

    fun setImportFolder(uri: Uri): String? {
        val name = runCatching { DocumentFile.fromTreeUri(appContext, uri)?.name }.getOrNull()
        preferences.edit()
            .putString(IMPORT_FOLDER_URI, uri.toString())
            .putString(IMPORT_FOLDER_NAME, name)
            .apply()
        return name
    }

    /** Re-scan every CBZ under the selected tree; Library title/chapter data alone deduplicates imports. */
    @Synchronized
    fun importNewFromFolder(
        treeUri: Uri,
        forceContentScan: Boolean = false,
        onProgress: (FolderImportProgress) -> Unit = {}
    ): FolderImportResult {
        @Suppress("UNUSED_VARIABLE")
        val legacyForceContentScan = forceContentScan
        return importFromFolder(treeUri, onProgress)
    }

    private fun importFromFolder(
        treeUri: Uri,
        onProgress: (FolderImportProgress) -> Unit = {}
    ): FolderImportResult {
        ensureImportNotInterrupted()
        clearLegacyFolderScanState()
        val existingCleanup = pendingSourceCleanupWarnings().map { it.uri.toString() }.toSet()
        fun newCleanupWarnings() = pendingSourceCleanupWarnings().filter { it.uri.toString() !in existingCleanup }
        val rootUri = treeUri
        // 1.6 model: imports MOVE originals into the picked library folder and reference
        // them there — without that folder there is nowhere for a book to live.
        savedLibraryFolderUri()
            ?: throw IllegalStateException("Pilih folder perpustakaan dulu di Alat Lokal, lalu impor lagi.")
        val root = DocumentFile.fromTreeUri(appContext, rootUri)
            ?: throw IllegalArgumentException("Android could not open the selected folder.")
        require(root.isDirectory || isDirectoryMimeType(appContext.contentResolver.getType(root.uri).orEmpty())) {
            "The selected location is not a folder."
        }
        data class WalkNode(val uri: Uri, val names: List<String>, val mangaFolderUri: String?)
        data class Candidate(
            val uri: Uri,
            val name: String,
            val source: FolderImportSource?,
            val size: Long?,
            val lastModified: Long?
        )
        val queue = ArrayDeque<WalkNode>()
        val scheduled = HashSet<String>()
        val candidates = mutableListOf<Candidate>()
        val sources = linkedMapOf<String, FolderImportSource>()
        var scannedCbzCount = 0
        var failedFiles = 0
        var scannedDirectories = 0
        var discoveredFiles = 0
        val rootName = root.name
        queue.addLast(WalkNode(root.uri, emptyList(), null))
        scheduled.add(root.uri.toString())
        while (queue.isNotEmpty()) {
            ensureImportNotInterrupted()
            val node = queue.removeFirst()
            scannedDirectories++
            onProgress(FolderImportProgress(phase = "scanning-directory", directoryUri = node.uri, directoryPath = node.names.joinToString("/"), currentName = node.names.lastOrNull(), scannedDirectories = scannedDirectories, discoveredFiles = discoveredFiles))
            val children = runCatching { queryFolderChildren(rootUri, node.uri) }
                .getOrElse { error ->
                    if (error is CancellationException) throw error
                    if (node.uri == rootUri) {
                        throw IllegalStateException(
                            "Android could not access the selected folder. Your saved Library is unchanged; reselect the folder and try again.",
                            error
                        )
                    }
                    failedFiles++; emptyList()
                }
            children.forEach { child ->
                ensureImportNotInterrupted()
                if (child.isDirectory) {
                    if (scheduled.add(child.uri.toString())) {
                        require(scheduled.size <= MAX_FOLDER_DOCUMENTS) { "The selected folder contains too many documents to scan safely." }
                        val names = node.names + child.name
                        val mangaUri = if (names.size == 2) child.uri.toString() else node.mangaFolderUri
                        queue.addLast(WalkNode(child.uri, names, mangaUri))
                    }
                } else if (isComicArchive(child.name, child.mimeType)) {
                    scannedCbzCount++
                    val source = if (node.names.size >= 2 && node.mangaFolderUri != null) {
                        val provider = node.names[0]
                        val mangaFolder = node.names[1]
                        val uri = node.mangaFolderUri
                        sources.getOrPut(uri) { FolderImportSource(provider, mangaFolder, uri,
                            listOf(rootName, provider, mangaFolder).filterNotNull().joinToString("/"), emptyList()) }
                    } else null
                    val sourceName = originalSourceName(child.uri, child.name.ifBlank { "Manga.cbz" })
                    candidates += Candidate(child.uri, sourceName, source, child.size, child.lastModified)
                    discoveredFiles++
                    onProgress(FolderImportProgress(phase = "found-cbz", directoryUri = node.uri, directoryPath = node.names.joinToString("/"), currentName = child.name, scannedDirectories = scannedDirectories, discoveredFiles = discoveredFiles, sourceUri = child.uri, sourceName = child.name))
                    if (source != null) {
                        val current = sources.getOrPut(source.folderUri) { source }
                        sources[source.folderUri] = current.copy(pendingDocumentUris = current.pendingDocumentUris + child.uri.toString())
                    }
                }
            }
        }
        // No source markers are consulted: every discovered CBZ goes through the same fresh read.
        if (candidates.isEmpty()) {
            // Refresh still retries pending source-folder cleanup and prunes empty
            // title folders left in the library folder by earlier removals.
            val sourceFolders = cleanupEmptySourceFolders(rootUri, emptyList())
            val libraryFolders = cleanupEmptyLibraryFolders()
            return FolderImportResult(
                emptyList(), scannedCbzCount, failedFiles, newCleanupWarnings(), emptyList(),
                removedEmptySourceFolders = sourceFolders.removed,
                failedEmptySourceFolderDeletions = sourceFolders.failed,
                removedEmptyLibraryFolders = libraryFolders.removed,
                failedEmptyLibraryFolderDeletions = libraryFolders.failed
            )
        }
        val existingBooks = listBooks()
        val knownChapters = LibraryChapterIndex(existingBooks)
        // Scan snapshot (Ishar's cache): a source whose size + mtime are unchanged and whose
        // chapters are still in the Library is skipped without opening the file at all.
        val existingIdentities = HashSet<String>().apply {
            existingBooks.forEach { addAll(scanIdentityKeys(it)) }
        }
        val scanSnapshot = loadScanSnapshot()
        val seenScanUris = HashSet<String>()
        val imported = mutableListOf<File>()
        val importFailures = mutableListOf<ImportFailure>()
        val deletedSourceUris = mutableListOf<Uri>()
        var unsavedSnapshotEntries = 0
        candidates.forEachIndexed { index, candidate ->
            ensureImportNotInterrupted()
            val uriKey = candidate.uri.toString()
            seenScanUris += uriKey
            val snapshotEntry = scanSnapshot[uriKey]
            if (snapshotEntry != null && snapshotEntry.size == candidate.size &&
                snapshotEntry.lastModified == candidate.lastModified &&
                (snapshotEntry.deleted ||
                    (snapshotEntry.libraryFiles.isNotEmpty() && snapshotEntry.libraryFiles.all { File(it).isFile } ||
                        snapshotEntry.identityKeys.any { it in existingIdentities }))
            ) {
                onProgress(FolderImportProgress(
                    phase = "import-duplicate-skipped",
                    scannedDirectories = scannedDirectories,
                    discoveredFiles = discoveredFiles,
                    currentName = candidate.name,
                    sourceUri = candidate.uri,
                    sourceName = candidate.name,
                    completedFiles = index,
                    totalFiles = candidates.size
                ))
                onProgress(FolderImportProgress(
                    phase = "import-completed",
                    scannedDirectories = scannedDirectories,
                    discoveredFiles = discoveredFiles,
                    currentName = candidate.name,
                    sourceUri = candidate.uri,
                    sourceName = candidate.name,
                    completedFiles = index + 1,
                    totalFiles = candidates.size
                ))
                return@forEachIndexed
            }
            onProgress(FolderImportProgress(
                phase = "import-started",
                scannedDirectories = scannedDirectories,
                discoveredFiles = discoveredFiles,
                currentName = candidate.name,
                sourceUri = candidate.uri,
                sourceName = candidate.name,
                completedFiles = index,
                totalFiles = candidates.size
            ))
            var duplicateCandidate: MangaBook? = null
            val outcome = try {
                val move = importSourceByMoving(candidate.uri, candidate.name, candidate.source, knownChapters) { dup ->
                    duplicateCandidate = dup
                    onProgress(FolderImportProgress(
                        phase = "import-duplicate-copy",
                        scannedDirectories = scannedDirectories,
                        discoveredFiles = discoveredFiles,
                        currentName = candidate.name,
                        sourceUri = candidate.uri,
                        sourceName = candidate.name,
                        completedFiles = index,
                        totalFiles = candidates.size
                    ))
                }
                FolderImportAttemptResult(move.files, null, move.sourceDeleted)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                FolderImportAttemptResult(
                    emptyList(), ImportFailure(candidate.name, conciseImportError(error), 1, false, null)
                )
            }
            imported += outcome.importedFiles
            if (outcome.sourceDeleted) deletedSourceUris += candidate.uri
            outcome.failure?.let {
                failedFiles++
                importFailures += it
            }
            if (outcome.failure == null) {
                if (outcome.importedFiles.isNotEmpty()) {
                    scanSnapshot[uriKey] = ScanSnapshotEntry(
                        candidate.size, candidate.lastModified,
                        outcome.importedFiles.map { it.absolutePath }, emptySet()
                    )
                } else if (duplicateCandidate != null) {
                    scanSnapshot[uriKey] = ScanSnapshotEntry(
                        candidate.size, candidate.lastModified,
                        emptyList(), scanIdentityKeys(duplicateCandidate!!)
                    )
                }
                if (outcome.importedFiles.isNotEmpty() || duplicateCandidate != null) {
                    // 1.10.6: batched persistence. Saving the full map after every
                    // file was O(files x snapshot) and dominated large imports.
                    // Every 32 entries bounds crash loss to at most 31 sources
                    // being rechecked next scan (moved sources are already gone;
                    // only a retained source could re-import as a duplicate copy).
                    if (++unsavedSnapshotEntries >= SCAN_SNAPSHOT_SAVE_BATCH) {
                        saveScanSnapshot(scanSnapshot)
                        unsavedSnapshotEntries = 0
                    }
                }
            }
            onProgress(FolderImportProgress(
                phase = "import-completed",
                scannedDirectories = scannedDirectories,
                discoveredFiles = discoveredFiles,
                currentName = candidate.name,
                sourceUri = candidate.uri,
                sourceName = candidate.name,
                completedFiles = index + 1,
                totalFiles = candidates.size,
                file = outcome.importedFiles.firstOrNull()
            ))
        }
        saveScanSnapshot(scanSnapshot.filterKeys { it in seenScanUris })
        onProgress(FolderImportProgress(
            phase = "import-cleanup-folders",
            scannedDirectories = scannedDirectories,
            discoveredFiles = discoveredFiles,
            completedFiles = candidates.size,
            totalFiles = candidates.size
        ))
        // Move-import cleanup: source folders emptied by this batch (plus retries
        // of earlier failures), then empty title folders in the library folder.
        // Failures are counted in the result, never fatal to the import.
        val sourceFolders = cleanupEmptySourceFolders(rootUri, deletedSourceUris)
        val libraryFolders = cleanupEmptyLibraryFolders()
        return FolderImportResult(
            imported, scannedCbzCount, failedFiles, newCleanupWarnings(), importFailures,
            removedEmptySourceFolders = sourceFolders.removed,
            failedEmptySourceFolderDeletions = sourceFolders.failed,
            removedEmptyLibraryFolders = libraryFolders.removed,
            failedEmptyLibraryFolderDeletions = libraryFolders.failed
        )
    }

    // ---- Move-into-library-folder imports (1.6 model) --------------------------------
    // Every import MOVES the original into the picked library folder and references it
    // there; nothing is ever copied into the app's internal storage. Per file: copy in,
    // verify size, read back through the seekable channel, register — only then is the
    // source deleted. Any doubt before registration removes the moved copy, keeps the
    // source untouched, and surfaces as an import failure (skip + report).

    private fun libraryFolderRoot(): DocumentFile {
        val uri = savedLibraryFolderUri()
            ?: throw IllegalStateException("Pilih folder perpustakaan dulu di Alat Lokal, lalu impor lagi.")
        return DocumentFile.fromTreeUri(appContext, uri)
            ?: throw IllegalStateException("Folder perpustakaan tidak bisa dibuka.")
    }

    private fun isDirectCbzChannel(reader: SeekableCbzReader): Boolean {
        var hasImage = false
        for (entry in reader.entries) {
            if (entry.name.endsWith('/')) continue
            if (entry.name.endsWith(".cbz", ignoreCase = true) ||
                entry.name.endsWith(".zip", ignoreCase = true)
            ) return false
            if (ComicArchiveImporter.isImage(entry.name)) hasImage = true
        }
        return hasImage
    }

    /** Direct-CBZ metadata read from the source itself, without copying it; null when the
     *  source is a container archive or unreadable through both routes. */
    private fun directSourceMetadata(uri: Uri, sourceName: String): BookMetadataIndex? {
        runCatching {
            SeekableCbzReader.openUri(appContext.contentResolver, uri).use { reader ->
                if (isDirectCbzChannel(reader)) {
                    return readBookMetadataFromReader(reader, File(sourceName), sourceName)
                }
            }
        }
        val file = resolveDocumentFile(uri) ?: return null
        return runCatching {
            if (ComicArchiveImporter.isDirectCbz(file)) readBookMetadataFromArchive(file, sourceName) else null
        }.getOrNull()
    }

    /** Places one chapter file inside its title folder in the library folder, reads the
     *  result back through its channel, and registers it as a referenced book. */
    private fun placeBookInLibraryFolder(
        libraryRoot: DocumentFile,
        seriesTitle: String,
        fileName: String,
        expectedSize: Long,
        expectedPages: Int,
        openInput: () -> InputStream,
        candidate: MangaBook,
        knownChapters: LibraryChapterIndex,
        uniqueName: Boolean = false
    ): File {
        val folderName = sanitizeExportFolderName(seriesTitle)
        val seriesDir = libraryRoot.findFile(folderName)?.takeIf { it.isDirectory }
            ?: libraryRoot.createDirectory(folderName)
            ?: throw IllegalStateException("Tidak bisa membuat folder judul di folder perpustakaan.")
        val (destDoc, alreadyThere) = if (uniqueName) {
            createUniqueDocument(seriesDir, fileName) to false
        } else findExportFile(seriesDir, fileName, expectedSize)
        destDoc ?: throw IllegalStateException("Tidak bisa membuat berkas di folder perpustakaan.")
        var committed = false
        try {
            val destFile = resolveDocumentFile(destDoc.uri)
                ?: throw IllegalStateException("Folder perpustakaan tidak bisa dipetakan ke berkas nyata.")
            if (!alreadyThere) {
                openInput().use { stream ->
                    appContext.contentResolver.openOutputStream(destDoc.uri, "wt")?.use { out ->
                        stream.copyTo(out, 256 * 1024)
                    } ?: throw IllegalStateException("Tidak bisa menulis ke folder perpustakaan.")
                }
                if (expectedSize > 0 && destDoc.length() != expectedSize) {
                    throw IllegalStateException("Ukuran berkas hasil pindahan tidak cocok.")
                }
            }
            // Full content validation (1.6.1): stream every entry of the moved file to
            // its end — ZipInputStream verifies each entry's CRC32 and deflate integrity.
            // A silently corrupt page is caught here, while the source still exists.
            runCatching { validateArchiveContents(destDoc.uri) }.getOrElse { error ->
                if (error is InterruptedException) throw error
                throw IllegalStateException("Berkas pindahan rusak — gagal validasi isi (CRC).")
            }
            val destMetadata = runCatching {
                SeekableCbzReader.openUri(appContext.contentResolver, destDoc.uri).use { reader ->
                    readBookMetadataFromReader(reader, destFile, destDoc.name ?: fileName)
                }
            }.getOrElse { throw IllegalStateException("Berkas pindahan tidak bisa dibaca kembali.") }
            require(destMetadata.pageEntries.size == expectedPages) {
                "Jumlah halaman berkas pindahan tidak cocok."
            }
            val committedMetadata = destMetadata.copy(
                identityPath = bookIdentityPath(destFile),
                size = destFile.length(),
                modified = destFile.lastModified()
            )
            synchronized(bookIndexLock) { writeBookIndexOrThrow(committedMetadata) }
            registerReferenceFile(destFile)
            registerReferenceUri(destFile, destDoc.uri)
            knownChapters.add(candidate.copy(file = destFile))
            committed = true
            return destFile
        } finally {
            if (!committed) runCatching { destDoc.delete() }
        }
    }

    /** Reads a whole archive entry by entry; ZipInputStream throws on CRC mismatch,
     *  truncated data, or a broken deflate stream. */
    private fun validateArchiveContents(uri: Uri) {
        val input = appContext.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Berkas tidak bisa dibuka untuk validasi.")
        input.use { raw ->
            ZipInputStream(raw.buffered()).use { zip ->
                val buffer = ByteArray(32 * 1024)
                while (true) {
                    if (Thread.currentThread().isInterrupted) throw InterruptedException("Validation interrupted")
                    val entry = zip.nextEntry ?: break
                    if (!entry.isDirectory) {
                        var total = 0L
                        while (true) {
                            if (Thread.currentThread().isInterrupted) throw InterruptedException("Validation interrupted")
                            val read = zip.read(buffer)
                            if (read < 0) break
                            total += read
                            require(total <= MAX_PAGE_BYTES) { "Isi berkas melebihi batas aman." }
                        }
                    }
                    zip.closeEntry()
                }
            }
        }
    }

    private fun importSourceByMoving(
        uri: Uri,
        sourceName: String,
        source: FolderImportSource?,
        knownChapters: LibraryChapterIndex,
        onDuplicateSkipped: (MangaBook) -> Unit = {}
    ): MoveImportResult {
        ensureImportNotInterrupted()
        val libraryRoot = libraryFolderRoot()
        val metadata = directSourceMetadata(uri, sourceName)
        if (metadata != null) {
            val candidate = candidateBook(File(sourceName), metadata, source)
            // Duplicate chapter (1.6.3): no longer silently discarded. The incoming
            // file is imported as an additional copy of the chapter; the user settles
            // which copy to keep from the Combine preview or the title page.
            val isDuplicate = knownChapters.contains(candidate)
            if (isDuplicate) onDuplicateSkipped(candidate)
            val expectedSize = DocumentFile.fromSingleUri(appContext, uri)?.length() ?: -1L
            val destFile = placeBookInLibraryFolder(
                libraryRoot, metadata.baseTitle, sourceName, expectedSize,
                metadata.pageEntries.size,
                {
                    appContext.contentResolver.openInputStream(uri)?.let(::InterruptibleImportStream)
                        ?: throw IllegalArgumentException("Android could not open this CBZ file.")
                },
                candidate, knownChapters, uniqueName = isDuplicate
            )
            markImportedSource(uri, listOf(destFile), source)
            return MoveImportResult(listOf(destFile), attemptSourceDelete(uri))
        }
        // Container stays in the source folder by design, so that folder is
        // never emptied by the import and is never a cleanup candidate.
        return MoveImportResult(
            moveContainerIntoLibraryFolder(uri, sourceName, source, libraryRoot, knownChapters, onDuplicateSkipped),
            sourceDeleted = false
        )
    }

    /** Container archives (a ZIP of chapter CBZs): chapters are staged briefly in cache,
     *  then moved into the library folder one by one. The container itself stays put;
     *  the scan snapshot keeps later refreshes from processing it again. */
    private fun moveContainerIntoLibraryFolder(
        uri: Uri,
        sourceName: String,
        source: FolderImportSource?,
        libraryRoot: DocumentFile,
        knownChapters: LibraryChapterIndex,
        onDuplicateSkipped: (MangaBook) -> Unit
    ): List<File> {
        val stagingDirectory = File(appContext.cacheDir, "manga-import-staging-${UUID.randomUUID()}")
        check(stagingDirectory.mkdirs()) { "Could not create temporary import storage." }
        try {
            val input = appContext.contentResolver.openInputStream(uri)?.let(::InterruptibleImportStream)
                ?: throw IllegalArgumentException("Android could not open this CBZ file.")
            val stagedFiles = input.use { stream -> ComicArchiveImporter.importAll(stream, sourceName, stagingDirectory) }
            val newlyStaged = LibraryChapterIndex()
            val destFiles = mutableListOf<File>()
            for (stagedFile in stagedFiles) {
                ensureImportNotInterrupted()
                val stagedMetadata = readBookMetadataFromArchive(stagedFile)
                val candidate = candidateBook(stagedFile, stagedMetadata, source)
                val isDuplicate = knownChapters.contains(candidate) || newlyStaged.contains(candidate)
                if (isDuplicate) onDuplicateSkipped(candidate)
                val destFile = placeBookInLibraryFolder(
                    libraryRoot, stagedMetadata.baseTitle, stagedFile.name, stagedFile.length(),
                    stagedMetadata.pageEntries.size,
                    { InterruptibleImportStream(stagedFile.inputStream()) },
                    candidate, knownChapters, uniqueName = isDuplicate
                )
                newlyStaged.add(candidate.copy(file = destFile))
                destFiles += destFile
            }
            if (destFiles.isNotEmpty()) markImportedSource(uri, destFiles, source)
            return destFiles
        } finally {
            stagingDirectory.deleteRecursively()
        }
    }

    // ---- Internal copies purge ---------------------------------------------------------
    // Books imported by the old copy model live as files inside the app. Their originals
    // were never deleted from the user's folder, so purging the internal copies (with
    // their Library entries and reading records) only frees space — titles return by
    // re-importing, which now moves the originals into the library folder.

    private fun internalCopyBooks(): List<MangaBook> {
        val root = runCatching { libraryDirectory.canonicalFile }.getOrNull() ?: return emptyList()
        val references = referenceSourcePaths()
        return listBooks().filter { book ->
            val file = runCatching { book.file.canonicalFile }.getOrNull() ?: return@filter false
            file.parentFile == root && file.isFile && bookIdentityPath(file) !in references
        }
    }

    fun internalCopyStats(): InternalCopyStats {
        val books = internalCopyBooks()
        return InternalCopyStats(books.size, books.sumOf { it.file.length() })
    }

    fun purgeInternalCopies(onProgress: (Int, Int, String) -> Unit): InternalCopyPurgeResult {
        val before = internalCopyStats()
        val targets = internalCopyBooks()
        val targetPaths = targets.mapTo(HashSet()) { bookIdentityPath(it.file) }
        val work = groupMangaBooks(listBooks()).mapNotNull { series ->
            val mine = series.allChapters.filter { bookIdentityPath(it.file) in targetPaths }
            if (mine.isEmpty()) null else Triple(series, mine, mine.size == series.allChapters.size)
        }
        var done = 0
        for ((series, mine, wholeTitle) in work) {
            if (Thread.currentThread().isInterrupted) throw InterruptedException("Purge interrupted")
            onProgress(done, targets.size, series.title)
            deleteLibraryCopies(mine, titleIdentity = series.identity, deleteWholeTitle = wholeTitle)
            done += mine.size
        }
        onProgress(targets.size, targets.size, "")
        val after = internalCopyStats()
        return InternalCopyPurgeResult(before.books - after.books, before.bytes - after.bytes, after.books)
    }


    private fun sanitizeExportFolderName(title: String): String =
        title.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().trim('.').take(80)
            .ifBlank { "Tanpa judul" }

    /** Creates a new document under a unique name (Name, Name (2), Name (3), ...),
     *  never reusing an existing file — a duplicate chapter imported as an extra copy
     *  must land in its own file even when the sizes match. */
    private fun createUniqueDocument(dir: DocumentFile, desiredName: String): DocumentFile? {
        var candidate = desiredName
        var attempt = 1
        while (attempt <= 50) {
            if (dir.findFile(candidate) == null) return dir.createFile("*/*", candidate)
            attempt++
            val dot = desiredName.lastIndexOf('.')
            candidate = if (dot > 0) {
                desiredName.substring(0, dot) + " (" + attempt + ")" + desiredName.substring(dot)
            } else "$desiredName ($attempt)"
        }
        return null
    }

    private fun findExportFile(dir: DocumentFile, desiredName: String, expectedSize: Long): Pair<DocumentFile?, Boolean> {
        var candidate = desiredName
        var attempt = 1
        while (attempt <= 50) {
            val existing = dir.findFile(candidate)
            if (existing == null) {
                return dir.createFile("*/*", candidate) to false
            }
            if (existing.length() == expectedSize) return existing to true
            attempt++
            val dot = desiredName.lastIndexOf('.')
            candidate = if (dot > 0) {
                desiredName.substring(0, dot) + " (" + attempt + ")" + desiredName.substring(dot)
            } else "$desiredName ($attempt)"
        }
        return null to false
    }

    // ---- Folder scan snapshot: skip unchanged, already-imported sources -------------

    private fun scanIdentityKeys(book: MangaBook): Set<String> {
        val title = book.displayTitle.lowercase(Locale.ROOT)
        val keys = mutableSetOf("n|$title|${(book.chapterName ?: book.chapter).lowercase(Locale.ROOT)}")
        parsedChapterNumber(book)?.let { keys += "num|$title|${it.toPlainString()}" }
        return keys
    }

    private fun scanSnapshotFile(): File = File(appContext.filesDir, "folder-scan-snapshot-v1.tsv")

    private fun loadScanSnapshot(): MutableMap<String, ScanSnapshotEntry> {
        val file = scanSnapshotFile()
        if (!file.isFile) return mutableMapOf()
        return runCatching {
            file.readLines().mapNotNull { line ->
                val parts = line.split('\t')
                if (parts.size < 5) return@mapNotNull null
                parts[0] to ScanSnapshotEntry(
                    size = parts[1].toLongOrNull()?.takeIf { it >= 0 },
                    lastModified = parts[2].toLongOrNull()?.takeIf { it >= 0 },
                    libraryFiles = parts[3].split('\u0001').filter { it.isNotBlank() },
                    identityKeys = parts[4].split('\u0002').filter { it.isNotBlank() }.toSet(),
                    deleted = parts.getOrNull(5) == "1"
                )
            }.toMap().toMutableMap()
        }.getOrDefault(mutableMapOf())
    }

    private fun saveScanSnapshot(entries: Map<String, ScanSnapshotEntry>) {
        // Streamed line by line: building one joined String for the whole map
        // doubled the snapshot's memory on every save.
        runCatching {
            scanSnapshotFile().bufferedWriter().use { writer ->
                var first = true
                entries.forEach { (uri, entry) ->
                    if (!first) writer.newLine()
                    first = false
                    writer.write(uri)
                    writer.write('\t'.code)
                    writer.write((entry.size ?: -1L).toString())
                    writer.write('\t'.code)
                    writer.write((entry.lastModified ?: -1L).toString())
                    writer.write('\t'.code)
                    writer.write(entry.libraryFiles.joinToString("\u0001"))
                    writer.write('\t'.code)
                    writer.write(entry.identityKeys.joinToString("\u0002"))
                    writer.write('\t'.code)
                    writer.write(if (entry.deleted) "1" else "0")
                }
            }
        }
    }

    private fun queryFolderChildren(treeUri: Uri, directoryUri: Uri): List<FolderChild> {
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_FLAGS,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, DocumentsContract.getDocumentId(directoryUri))
        val cursor = appContext.contentResolver.query(childrenUri, projection, null, null, null)
            ?: throw IllegalStateException("Android returned no listing for the selected folder.")
        return cursor.use {
            val id = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val name = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mime = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val flags = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS)
            val size = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val lastModified = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            buildList {
                while (cursor.moveToNext()) {
                    val childId = cursor.getString(id)
                    val childName = cursor.getString(name).orEmpty()
                    val childMime = cursor.getString(mime).orEmpty()
                    val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                    val childFlags = flags.takeIf { it >= 0 && !cursor.isNull(it) }?.let(cursor::getInt) ?: 0
                    add(FolderChild(
                        childUri,
                        childName, childMime,
                        isDirectoryMimeType(childMime) ||
                            childFlags and DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE != 0 ||
                            runCatching { DocumentFile.fromSingleUri(appContext, childUri)?.isDirectory == true }
                                .getOrDefault(false),
                        size.takeIf { it >= 0 && !cursor.isNull(it) }?.let(cursor::getLong),
                        lastModified.takeIf { it >= 0 && !cursor.isNull(it) }?.let(cursor::getLong)
                    ))
                }
            }
        }
    }






    private fun candidateBook(
        file: File,
        metadata: BookMetadataIndex,
        source: FolderImportSource?
    ): MangaBook = MangaBook(
        file = file,
        title = metadata.baseTitle,
        chapter = metadata.baseChapter,
        pageEntries = metadata.pageEntries,
        lastPageIndex = 0,
        suggestedCategory = metadata.suggestedCategory,
        sourceProvider = source?.providerName,
        sourceMangaFolder = source?.mangaFolderName,
        sourceFolderUri = source?.folderUri,
        chapterName = metadata.chapterName,
        chapterNumber = metadata.chapterNumber
    )

    private fun copyStagedFileIntoLibrary(stagedFile: File): File {
        if (!libraryDirectory.exists() && !libraryDirectory.mkdirs()) {
            throw IllegalStateException("Could not create the library folder.")
        }
        val destination = uniqueLibraryDestination(stagedFile.name)
        val temporary = File(libraryDirectory, ".incoming-${UUID.randomUUID()}.tmp")
        var destinationCreated = false
        try {
            stagedFile.copyTo(temporary, overwrite = false)
            syncImportedFiles(listOf(temporary))
            if (temporary.renameTo(destination)) {
                destinationCreated = true
            } else {
                check(destination.createNewFile()) { "Could not reserve a unique Library filename." }
                destinationCreated = true
                FileInputStream(temporary).use { input ->
                    FileOutputStream(destination).use { output ->
                        input.copyTo(output)
                        output.fd.sync()
                    }
                }
            }
            return destination
        } catch (error: Exception) {
            if (destinationCreated) destination.delete()
            throw error
        } finally {
            temporary.delete()
        }
    }

    private fun uniqueLibraryDestination(sourceName: String): File {
        val stem = sourceName.substringAfterLast('/').substringBeforeLast('.')
            .trim()
            .replace(Regex("[^\\p{L}\\p{N} _-]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(70)
            .ifBlank { "Manga" }
        var destination = File(libraryDirectory, "$stem.cbz")
        var suffix = 2
        while (destination.exists()) {
            destination = File(libraryDirectory, "$stem ($suffix).cbz")
            suffix++
        }
        return destination
    }

    /** Ensure every imported archive is durable before the source is marked imported or deleted. */
    private fun syncImportedFiles(files: List<File>) {
        files.forEach { file ->
            FileOutputStream(file, true).use { output -> output.fd.sync() }
        }
    }

    private fun markImportedSource(
        uri: Uri,
        files: List<File>,
        source: FolderImportSource?
    ) {
        val editor = dualEdit()
        files.forEach { file ->
            if (source != null) editor.putString(sourceProviderPreferenceKey(file), source.providerName)
                .putString(sourceMangaFolderPreferenceKey(file), source.mangaFolderName)
                .putString(sourceFolderUriPreferenceKey(file), source.folderUri)
        }
        check(editor.commit()) { "Could not durably record the completed manga import." }
    }

    private fun attemptSourceDelete(uri: Uri): Boolean {
        if (isLibraryFileUri(uri)) return false
        val deleted = runCatching {
            if (uri.scheme.equals("file", true)) uri.path?.let(::File)?.delete() == true
            else DocumentFile.fromSingleUri(appContext, uri)?.delete() == true
        }.getOrDefault(false)
        val key = pendingSourceCleanupPreferenceKey(uri)
        if (deleted) preferences.edit()
            .remove(key)
            .remove(importedDocumentPreferenceKey(uri))
            .commit()
        else preferences.edit().putString(key, "Import succeeded, but Android could not delete the original source.").commit()
        return deleted
    }

    // ---- Empty-folder cleanup (1.10.6) -------------------------------------------------
    // Rules, everywhere below: a folder is deleted only through the SAF tree the
    // user picked, only after the provider lists it as empty at that moment, and
    // never recursively (DocumentsContract.deleteDocument on a verified-empty
    // folder). Anything non-empty, outside the picked tree, or unverifiable is
    // left untouched; verified-empty deletions that fail are counted so the end
    // summary can report them.

    private enum class EmptyFolderDelete { DELETED, NOT_EMPTY, FAILED }

    /** Prefix every descendant document id of [rootDocId] starts with ("primary:Dir/" or "primary:"). */
    private fun treeDocIdPrefix(rootDocId: String): String =
        if (rootDocId.endsWith(":")) rootDocId else "$rootDocId/"

    /** Parent document id in a hierarchical (path-like) id, or null at the volume root. */
    private fun parentDocumentId(documentId: String): String? =
        documentId.substringBeforeLast('/', "").takeIf { it.isNotEmpty() }

    /** True only for a folder directly inside the picked tree root (a title folder). */
    private fun isDirectChildOfTreeRoot(rootDocId: String, folderDocId: String): Boolean {
        if (folderDocId == rootDocId) return false
        val prefix = treeDocIdPrefix(rootDocId)
        if (!folderDocId.startsWith(prefix)) return false
        val remainder = folderDocId.removePrefix(prefix)
        return remainder.isNotEmpty() && '/' !in remainder
    }

    private fun deleteFolderIfEmpty(treeUri: Uri, folderDocId: String): EmptyFolderDelete {
        val folderUri = runCatching {
            DocumentsContract.buildDocumentUriUsingTree(treeUri, folderDocId)
        }.getOrNull() ?: return EmptyFolderDelete.FAILED
        val children = runCatching { queryFolderChildren(treeUri, folderUri) }
            .getOrElse { return EmptyFolderDelete.FAILED }
        if (children.isNotEmpty()) return EmptyFolderDelete.NOT_EMPTY
        val deleted = runCatching {
            DocumentsContract.deleteDocument(appContext.contentResolver, folderUri)
        }.getOrDefault(false)
        return if (deleted) EmptyFolderDelete.DELETED else EmptyFolderDelete.FAILED
    }

    /**
     * Deletes the title folders emptied by a removal. Only folders directly
     * inside the picked library folder qualify, derived from the removed books'
     * own registered document URIs; legacy reference-in-place folders elsewhere
     * are never touched. A folder still holding other files is kept silently.
     */
    private fun deleteEmptyLibraryTitleFolders(referenceUris: Collection<Uri>): EmptyFolderCleanupResult {
        val libraryUri = savedLibraryFolderUri() ?: return EmptyFolderCleanupResult(0, 0)
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(libraryUri) }
            .getOrNull() ?: return EmptyFolderCleanupResult(0, 0)
        val folderDocIds = referenceUris.mapNotNull { uri ->
            if (uri.authority != libraryUri.authority) return@mapNotNull null
            val documentId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
                ?: return@mapNotNull null
            parentDocumentId(documentId)?.takeIf { isDirectChildOfTreeRoot(rootDocId, it) }
        }.distinct()
        var removed = 0
        var failed = 0
        folderDocIds.forEach { folderDocId ->
            when (deleteFolderIfEmpty(libraryUri, folderDocId)) {
                EmptyFolderDelete.DELETED -> removed++
                EmptyFolderDelete.FAILED -> failed++
                EmptyFolderDelete.NOT_EMPTY -> Unit
            }
        }
        return EmptyFolderCleanupResult(removed, failed)
    }

    /**
     * Refresh-time sweep of the picked library folder: direct-child folders
     * that hold no registered book are checked and deleted only if the
     * provider lists them empty. Folders of known titles are not even queried,
     * so a steady-state refresh costs one root listing. Safe to call on every
     * manual refresh, including when no import folder is chosen.
     */
    @Synchronized
    fun cleanupEmptyLibraryFolders(): EmptyFolderCleanupResult {
        val libraryUri = savedLibraryFolderUri() ?: return EmptyFolderCleanupResult(0, 0)
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(libraryUri) }
            .getOrNull() ?: return EmptyFolderCleanupResult(0, 1)
        val rootUri = runCatching {
            DocumentsContract.buildDocumentUriUsingTree(libraryUri, rootDocId)
        }.getOrNull() ?: return EmptyFolderCleanupResult(0, 1)
        val children = runCatching { queryFolderChildren(libraryUri, rootUri) }
            .getOrElse { return EmptyFolderCleanupResult(0, 1) }
        val prefix = treeDocIdPrefix(rootDocId)
        // Title folders with at least one registered book (even source-missing)
        // are known and skipped without a per-folder query.
        val knownFolderNames = HashSet<String>()
        referenceUriMap().values.forEach { uri ->
            if (uri.authority != libraryUri.authority) return@forEach
            val documentId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
                ?: return@forEach
            val parent = parentDocumentId(documentId) ?: return@forEach
            if (isDirectChildOfTreeRoot(rootDocId, parent)) {
                knownFolderNames += parent.removePrefix(prefix)
            }
        }
        resolveDocumentPath(rootDocId)?.let { rootPath ->
            val root = runCatching { File(rootPath).canonicalPath }.getOrDefault(rootPath)
            referenceSourcePaths().forEach { path ->
                val parent = path.substringBeforeLast('/', "")
                if (parent.substringBeforeLast('/', "") == root) {
                    knownFolderNames += parent.substringAfterLast('/')
                }
            }
        }
        var removed = 0
        var failed = 0
        children.filter { it.isDirectory && it.name !in knownFolderNames }.forEach { child ->
            val folderDocId = runCatching { DocumentsContract.getDocumentId(child.uri) }
                .getOrNull() ?: return@forEach
            if (!isDirectChildOfTreeRoot(rootDocId, folderDocId)) return@forEach
            when (deleteFolderIfEmpty(libraryUri, folderDocId)) {
                EmptyFolderDelete.DELETED -> removed++
                EmptyFolderDelete.FAILED -> failed++
                EmptyFolderDelete.NOT_EMPTY -> Unit
            }
        }
        return EmptyFolderCleanupResult(removed, failed)
    }

    /**
     * After a move-import batch, deletes source folders emptied by the moved
     * files: each deleted source's parent chain is walked up to but never
     * including the user-picked import root, stopping at the first folder that
     * is non-empty or fails. Folders that failed are remembered and retried on
     * the next refresh of the same root; pre-existing empty folders that this
     * import did not empty are never touched.
     */
    private fun cleanupEmptySourceFolders(
        rootUri: Uri,
        deletedSourceUris: List<Uri>
    ): EmptyFolderCleanupResult {
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(rootUri) }
            .getOrNull() ?: return EmptyFolderCleanupResult(0, 0)
        val prefix = treeDocIdPrefix(rootDocId)
        val pending = pendingEmptySourceFolders(rootUri).toMutableSet()
        // Chain starts: each deleted source's parent folder, plus folders
        // that failed cleanup on a previous refresh of this root.
        val chains = deletedSourceUris.mapNotNull { uri ->
            if (uri.authority != rootUri.authority) return@mapNotNull null
            val documentId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
                ?: return@mapNotNull null
            parentDocumentId(documentId)
        } + pending.toList()
        if (chains.isEmpty()) return EmptyFolderCleanupResult(0, 0)
        // Collect every candidate folder (each chain plus its ancestors)
        // first, then process deepest-first globally. Walking one chain at
        // a time would check a shared ancestor (e.g. Title/) while a
        // sibling subfolder (Title/Vol2) still exists, see it non-empty,
        // and never retry it after the sibling is deleted.
        val candidates = HashSet<String>()
        chains.forEach { start ->
            var folder: String? = start
            while (folder != null && folder != rootDocId && folder.startsWith(prefix)) {
                candidates += folder
                folder = parentDocumentId(folder)
            }
        }
        var removed = 0
        var failed = 0
        candidates.sortedByDescending { it.count { ch -> ch == '/' } }.forEach { current ->
            when (deleteFolderIfEmpty(rootUri, current)) {
                EmptyFolderDelete.DELETED -> {
                    removed++
                    pending.remove(current)
                }
                EmptyFolderDelete.FAILED -> {
                    failed++
                    pending += current
                }
                EmptyFolderDelete.NOT_EMPTY -> pending.remove(current)
            }
        }
        savePendingEmptySourceFolders(rootUri, pending)
        return EmptyFolderCleanupResult(removed, failed)
    }

    private fun pendingEmptySourceFolders(rootUri: Uri): Set<String> {
        val prefix = rootUri.toString() + "\u0001"
        return preferences.getStringSet(PENDING_EMPTY_SOURCE_FOLDERS_KEY, emptySet()).orEmpty()
            .filter { it.startsWith(prefix) }
            .mapTo(HashSet()) { it.removePrefix(prefix) }
    }

    private fun savePendingEmptySourceFolders(rootUri: Uri, folderDocIds: Set<String>) {
        val prefix = rootUri.toString() + "\u0001"
        val others = preferences.getStringSet(PENDING_EMPTY_SOURCE_FOLDERS_KEY, emptySet()).orEmpty()
            .filterNot { it.startsWith(prefix) }
        preferences.edit()
            .putStringSet(PENDING_EMPTY_SOURCE_FOLDERS_KEY, (others + folderDocIds.map { prefix + it }).toSet())
            .apply()
    }

    private fun isLibraryFileUri(uri: Uri): Boolean {
        val authority = uri.authority.orEmpty()
        if (authority == appContext.packageName || authority == "${appContext.packageName}.fileprovider" ||
            authority.startsWith("${appContext.packageName}.fileprovider.")) return true
        val path = uri.path ?: return false
        val candidate = runCatching { File(path).canonicalFile }.getOrNull() ?: return false
        val root = runCatching { libraryDirectory.canonicalFile }.getOrNull() ?: return false
        return candidate == root || candidate.toPath().startsWith(root.toPath())
    }

    private fun isComicArchive(name: String, mimeType: String): Boolean =
        name.endsWith(".cbz", ignoreCase = true) ||
            mimeType.lowercase(Locale.ROOT) in setOf(
                "application/vnd.comicbook+zip",
                "application/zip",
                "application/x-cbz"
            )

    private fun isDirectoryMimeType(mimeType: String): Boolean {
        val normalized = mimeType.substringBefore(';').trim().lowercase(Locale.ROOT)
        return normalized == DocumentsContract.Document.MIME_TYPE_DIR ||
            normalized == "inode/directory" ||
            normalized == "application/x-directory" ||
            normalized == "application/directory" ||
            normalized == "application/x-folder" ||
            normalized == "folder" ||
            normalized.endsWith("/directory") ||
            normalized.endsWith(".directory")
    }

    /** Remove obsolete persistent scan markers and exhausted scan counters from previous releases. */
    private fun clearLegacyFolderScanState() {
        val obsoleteKeys = preferences.all.keys.filter {
            it.startsWith("folder-imported:") || it.startsWith(IMPORT_FAILURE_PREFIX)
        }
        if (obsoleteKeys.isNotEmpty()) {
            val editor = preferences.edit()
            obsoleteKeys.forEach(editor::remove)
            check(editor.commit()) { "Could not clear obsolete folder scan state." }
        }
    }

    private fun sourceIdentity(uri: Uri): String = if (uri.scheme.equals("file", true)) {
        runCatching { File(requireNotNull(uri.path)).canonicalPath }.getOrDefault(uri.toString())
    } else {
        runCatching { "${uri.authority}:${DocumentsContract.getDocumentId(uri)}" }.getOrDefault(uri.toString())
    }

    private fun stableSourceIdentity(uri: Uri): String =
        preferences.getString(importSourceAliasPreferenceKey(uri), null) ?: sourceIdentity(uri)


    private fun importOriginalNamePreferenceKey(identity: String): String =
        IMPORT_ORIGINAL_NAME_PREFIX + digestHex(identity)

    private fun originalSourceName(uri: Uri, fallback: String): String =
        preferences.getString(importOriginalNamePreferenceKey(stableSourceIdentity(uri)), null) ?: fallback

    private fun importSourceAliasPreferenceKey(uri: Uri): String =
        IMPORT_SOURCE_ALIAS_PREFIX + digestHex(sourceIdentity(uri))




    private fun conciseImportError(error: Exception): String =
        error.message?.trim()?.lineSequence()?.firstOrNull()?.takeIf { it.isNotBlank() }
            ?: error::class.java.simpleName



    /** Fast launch snapshot: trust the last checksummed summary without fingerprinting every file. */
    internal fun cachedLibrarySnapshot(): LibrarySummarySnapshot = synchronized(librarySummaryLock) {
        ensureRoomMigration()
        if (currentLibrarySummaryIsTrusted && !librarySummaryRemovalJournal.hasPendingRecovery()) {
            currentLibrarySummary?.let { return it.snapshot }
        }
        // 1.7.3: no journal recovery on the startup path. A leftover deletion journal
        // used to route every launch into a full index scan + fingerprint rebuild here;
        // per Ishar's trust-the-cache decision the persisted snapshot is returned as-is
        // and the journal is folded by the next full rebuild (Home Refresh).
        val cached = librarySummaryCache.readLatestEntry()
        if (cached != null) {
            currentLibrarySummary = cached
            currentSummaryNeedsPersistence = false
            currentLibrarySummaryIsTrusted = false
            return cached.snapshot
        }
        val books = listCachedBooks()
        val snapshot = newLibrarySummary(books)
        currentLibrarySummary = LibrarySummaryCacheEntry(librarySummaryFingerprint(), snapshot)
        currentSummaryNeedsPersistence = true
        currentLibrarySummaryIsTrusted = false
        snapshot
    }

    /** Validate the launch snapshot off the UI thread and rebuild it from saved metadata if stale. */
    internal fun validateCachedLibrarySummary(): LibrarySummarySnapshot = synchronized(librarySummaryLock) {
        if (currentLibrarySummaryIsTrusted && !librarySummaryRemovalJournal.hasPendingRecovery()) {
            currentLibrarySummary?.let { current ->
                if (!librarySummaryCache.hasSnapshotFile()) {
                    currentSummaryNeedsPersistence = !runCatching {
                        writeLibrarySummaryCache(current.fingerprint, current.snapshot)
                    }.getOrDefault(false)
                }
                return current.snapshot
            }
        }
        if (librarySummaryRemovalJournal.hasEntries()) return recoverSummaryAfterRemovalJournal()
        val before = librarySummaryFingerprint()
        currentLibrarySummary?.takeIf { it.fingerprint == before }?.let { current ->
            if (currentSummaryNeedsPersistence) {
                runCatching { writeLibrarySummaryCache(before, current.snapshot) }
                currentSummaryNeedsPersistence = false
            }
            currentLibrarySummaryIsTrusted = true
            return current.snapshot
        }
        librarySummaryCache.read(before)?.let { cached ->
            if (before == librarySummaryFingerprint()) {
                currentLibrarySummary = LibrarySummaryCacheEntry(before, cached)
                currentSummaryNeedsPersistence = false
                currentLibrarySummaryIsTrusted = true
                return cached
            }
        }
        val books = listCachedBooks()
        val snapshot = newLibrarySummary(books)
        val after = librarySummaryFingerprint()
        if (after == librarySummaryFingerprint()) {
            runCatching { writeLibrarySummaryCache(after, snapshot) }
            currentLibrarySummary = LibrarySummaryCacheEntry(after, snapshot)
            currentSummaryNeedsPersistence = false
            currentLibrarySummaryIsTrusted = true
        } else {
            currentLibrarySummary = null
            currentSummaryNeedsPersistence = false
            currentLibrarySummaryIsTrusted = false
        }
        snapshot
    }

    /** Fresh Library reload after a successful source import; updates the derived snapshot as well. */
    internal fun freshLibrarySnapshot(): LibrarySummarySnapshot = synchronized(librarySummaryLock) {
        ensureRoomMigration()
        val books = listBooks()
        val snapshot = newLibrarySummary(books)
        val after = librarySummaryFingerprint()
        if (after == librarySummaryFingerprint()) {
            val written = runCatching { writeLibrarySummaryCache(after, snapshot) }.getOrDefault(false)
            currentLibrarySummary = LibrarySummaryCacheEntry(after, snapshot)
            currentSummaryNeedsPersistence = false
            if (written) librarySummaryRemovalJournal.clearAfterFullRebuild()
            currentLibrarySummaryIsTrusted = !librarySummaryRemovalJournal.hasPendingRecovery()
        } else {
            currentLibrarySummary = null
            currentSummaryNeedsPersistence = false
            currentLibrarySummaryIsTrusted = false
        }
        snapshot
    }

    /** Rebuild after a completed manual scan without reopening CBZs or altering their metadata. */
    internal fun rebuildCachedLibrarySummary(): LibrarySummarySnapshot = synchronized(librarySummaryLock) {
        ensureRoomMigration()
        val books = listCachedBooks()
        val snapshot = newLibrarySummary(books)
        val after = librarySummaryFingerprint()
        if (after == librarySummaryFingerprint()) {
            val written = runCatching { writeLibrarySummaryCache(after, snapshot) }.getOrDefault(false)
            currentLibrarySummary = LibrarySummaryCacheEntry(after, snapshot)
            currentSummaryNeedsPersistence = false
            if (written) librarySummaryRemovalJournal.clearAfterFullRebuild()
            currentLibrarySummaryIsTrusted = !librarySummaryRemovalJournal.hasPendingRecovery()
        } else {
            currentLibrarySummary = null
            currentSummaryNeedsPersistence = false
            currentLibrarySummaryIsTrusted = false
        }
        snapshot
    }

    private fun recoverSummaryAfterRemovalJournal(): LibrarySummarySnapshot {
        val before = librarySummaryFingerprint()
        val books = listCachedBooks()
        val snapshot = newLibrarySummary(books)
        val after = librarySummaryFingerprint()
        if (before == after && after == librarySummaryFingerprint()) {
            val written = runCatching { writeLibrarySummaryCache(after, snapshot) }.getOrDefault(false)
            if (written) librarySummaryRemovalJournal.clearAfterFullRebuild()
            currentLibrarySummary = LibrarySummaryCacheEntry(after, snapshot)
            currentSummaryNeedsPersistence = false
            currentLibrarySummaryIsTrusted = !librarySummaryRemovalJournal.hasPendingRecovery()
        } else {
            currentLibrarySummary = null
            currentSummaryNeedsPersistence = false
            currentLibrarySummaryIsTrusted = false
        }
        return snapshot
    }

    private fun newLibrarySummary(books: List<MangaBook>): LibrarySummarySnapshot {
        summaryWorkObserverForTesting?.invoke(LibrarySummaryWork.FULL_GROUPING)
        return LibrarySummarySnapshot(books, groupMangaBooks(books))
    }

    private fun writeLibrarySummaryCache(fingerprint: String, snapshot: LibrarySummarySnapshot): Boolean {
        summaryWorkObserverForTesting?.invoke(LibrarySummaryWork.FULL_CACHE_WRITE)
        return librarySummaryCache.write(fingerprint, snapshot)
    }

    /**
     * Fingerprint only cheap metadata: index entry names/stat data, Library CBZ stat data, and
     * preferences that affect cached book fields or recent-reading state. No archive is opened.
     */
    private fun librarySummaryFingerprint(): String {
        summaryWorkObserverForTesting?.invoke(LibrarySummaryWork.GLOBAL_FINGERPRINT)
        val digest = MessageDigest.getInstance("SHA-256")
        fun add(value: String) {
            digest.update(value.toByteArray(Charsets.UTF_8))
            digest.update(0)
        }
        fun addFiles(directory: File, predicate: (File) -> Boolean) {
            add(directory.absolutePath)
            add(if (directory.isDirectory) "present" else "absent")
            directory.listFiles().orEmpty().asSequence()
                .filter { it.isFile && predicate(it) }
                .sortedBy { it.name }
                .forEach { file ->
                    add(file.name)
                    add(file.length().toString())
                    add(file.lastModified().toString())
                }
        }
        addFiles(libraryDirectory) { it.extension.equals("cbz", ignoreCase = true) }
        addFiles(libraryIndexDirectory) { it.extension == "properties" }
        // Paths directly, no isFile pre-filter: one less stat per referenced book,
        // and a vanished file (length/mtime 0) still changes the fingerprint.
        referenceSourcePaths().sorted().forEach { path ->
            val file = File(path)
            add(path)
            add(file.length().toString())
            add(file.lastModified().toString())
        }

        val relevantPrefixes = listOf(
            "progress:", "progress-format:", "history:", "manual-title:", "manual-chapter:",
            "source-provider:", "source-manga-folder:", "source-folder-uri:", "reference-source-paths-v1",
            "display-title-override:", "category:", "title-progress-file:", "title-progress-size:",
            "title-progress-modified:", "title-progress-chapter:", "title-progress-page:",
            "title-progress-slice:", "title-progress-reset:"
        )
        preferences.all.entries.asSequence()
            .filter { (key, _) -> relevantPrefixes.any(key::startsWith) }
            .sortedBy { it.key }
            .forEach { (key, value) ->
                add(key)
                add(when (value) {
                    is Set<*> -> value.map { it.toString() }.sorted().joinToString("|")
                    else -> value?.toString().orEmpty()
                })
            }
        if (roomReady()) {
            // Post-migration the live values for the moved prefixes are in Room (the
            // preference copies hashed above are frozen at migration time), and the
            // book index lives in the books table instead of the .properties files.
            metaStore.entriesWithPrefixes(relevantPrefixes)
                .forEach { (key, value) ->
                    add(key)
                    add(
                        when (value) {
                            is MetaValue.S -> value.v
                            is MetaValue.I -> value.v.toString()
                            is MetaValue.L -> value.v.toString()
                            is MetaValue.B -> value.v.toString()
                        }
                    )
                }
            libraryDao.allBooksLight().sortedBy { it.identityPath }.forEach { row ->
                add(row.identityPath)
                add(row.size.toString())
                add(row.modified.toString())
            }
        }
        return digest.digest().joinToString("") { byte -> "%02x".format(byte) }
    }


    // ---- Series display-data cache ---------------------------------------------------
    // Card values (progress, category, recency, missing ranges) are computed once per
    // Library state in the background and persisted under the summary fingerprint, so
    // scrolling and app restarts never recompute them per card.

    @Volatile
    private var seriesDisplayDataCache: Map<String, SeriesDisplayData> = emptyMap()

    fun cachedDisplayData(identity: String): SeriesDisplayData? = seriesDisplayDataCache[identity]

    fun setDisplayDataCache(entries: Map<String, SeriesDisplayData>) {
        seriesDisplayDataCache = entries
    }





    fun computeSeriesDisplayData(series: MangaSeries, lastReadAt: Long?): SeriesDisplayData =
        SeriesDisplayData(
            progressPercent = titleProgressPercentage(series, series.identity),
            neverOpened = !hasTitleBeenOpened(series, series.identity),
            category = categoryFor(series),
            latestImportModified = series.chapters.maxOfOrNull { it.file.lastModified() } ?: 0L,
            lastReadAt = lastReadAt,
            missingRanges = missingChapterRanges(series.allChapters).map { it.display() }
        )

    /** Cheap per-series cache key: only this title's own inputs (chapter stats and
     *  metadata, its progress/history values, its title-progress pointers, its
     *  category). Reading or re-categorising one title changes only its own key. */
    fun seriesDisplayInputKey(series: MangaSeries): String {
        val identity = series.identity
        val digest = MessageDigest.getInstance("SHA-256")
        fun add(value: String) {
            digest.update(value.toByteArray(Charsets.UTF_8))
            digest.update(0)
        }
        add(identity)
        add(categoryFor(series).name)
        add(metaGetString(titleProgressFileKey(identity), null).orEmpty())
        add(metaGetBoolean(titleProgressResetKey(identity), false).toString())
        series.allChapters.sortedBy { it.file.name }.forEach { book ->
            add(book.file.name)
            add(book.file.length().toString())
            add(book.file.lastModified().toString())
            add(book.chapter)
            add(book.chapterNumber.orEmpty())
            add(book.pageCount.toString())
            add(metaGetInt(progressPreferenceKey(book.file), 0).toString())
            add(metaGetLong(historyPreferenceKey(book.file), 0L).toString())
        }
        return digest.digest().joinToString("") { byte -> "%02x".format(byte) }
    }

    private fun seriesDisplayCacheFileV2(): File = File(appContext.filesDir, "series-display-cache-v2.json")

    fun loadSeriesDisplayCacheV2(): MutableMap<String, Pair<String, SeriesDisplayData>> {
        val file = seriesDisplayCacheFileV2()
        if (!file.isFile) return mutableMapOf()
        return runCatching { SeriesDisplayDataJson.readV2(file.readText()) }.getOrElse { mutableMapOf() }
    }

    fun saveSeriesDisplayCacheV2(entries: Map<String, Pair<String, SeriesDisplayData>>) {
        runCatching { seriesDisplayCacheFileV2().writeText(SeriesDisplayDataJson.writeV2(entries)) }
    }

    /** Recomputes display data for just the given titles and merges it into the
     *  in-memory + persisted per-series caches. Call on a background thread. */
    fun refreshSeriesDisplayData(targets: List<Pair<MangaSeries, Long?>>) {
        if (targets.isEmpty()) return
        val stored = loadSeriesDisplayCacheV2()
        val merged = HashMap(seriesDisplayDataCache)
        targets.forEach { (series, lastRead) ->
            val data = computeSeriesDisplayData(series, lastRead)
            stored[series.identity] = seriesDisplayInputKey(series) to data
            merged[series.identity] = data
        }
        saveSeriesDisplayCacheV2(stored)
        seriesDisplayDataCache = merged
    }

    // ---- Manga Hero reference-in-place sources -------------------------------------
    // Folder-imported CBZs stay in the user's own folder. The app registers their real
    // paths here and only reads them; nothing is copied into the internal library and
    // importing never deletes an original. Internal storage holds just the index,
    // preferences and disposable caches, so uninstalling can never trap the manga.

    private fun referenceSourcePaths(): Set<String> =
        if (roomReady()) libraryDao.allReferences().mapTo(HashSet()) { it.identityPath }
        else preferences.getStringSet(REFERENCE_SOURCE_PATHS_KEY, emptySet()).orEmpty().toSet()

    private fun registerReferenceFile(file: File) {
        val path = bookIdentityPath(file)
        if (roomReady()) {
            if (libraryDao.reference(path) == null) {
                libraryDao.upsertReference(ReferenceRow(path, null))
            }
            return
        }
        val current = referenceSourcePaths()
        if (path !in current) {
            preferences.edit().putStringSet(REFERENCE_SOURCE_PATHS_KEY, current + path).apply()
        }
    }

    private fun unregisterReferenceFile(file: File) {
        val path = bookIdentityPath(file)
        if (roomReady()) {
            // One indexed delete replaces the legacy whole-set rescan + rewrite.
            libraryDao.deleteReference(path)
            return
        }
        val current = referenceSourcePaths()
        if (path in current) {
            preferences.edit().putStringSet(REFERENCE_SOURCE_PATHS_KEY, current - path).apply()
        }
        val uriEntries = referenceUriEntries()
        val keptUris = uriEntries.filterNot { it.startsWith(path + "\u0001") }.toSet()
        if (keptUris.size != uriEntries.size) {
            preferences.edit().putStringSet(REFERENCE_SOURCE_URIS_KEY, keptUris).apply()
        }
    }

    /**
     * Batch form for title deletion: one transaction for every removed
     * reference (chunked under SQLite's bound-variable limit). The legacy
     * store rewrites each string set once, not once per file.
     */
    private fun unregisterReferenceIdentities(identities: Collection<String>) {
        if (identities.isEmpty()) return
        if (roomReady()) {
            libraryDb.runInTransaction {
                identities.chunked(SQLITE_IN_CHUNK).forEach(libraryDao::deleteReferences)
            }
            return
        }
        val removed = identities.toSet()
        val editor = preferences.edit()
        val currentPaths = referenceSourcePaths()
        if (currentPaths.any { it in removed }) {
            editor.putStringSet(REFERENCE_SOURCE_PATHS_KEY, currentPaths - removed)
        }
        val uriEntries = referenceUriEntries()
        val keptUris = uriEntries.filterNot {
            it.substringBefore('\u0001') in removed
        }.toSet()
        if (keptUris.size != uriEntries.size) {
            editor.putStringSet(REFERENCE_SOURCE_URIS_KEY, keptUris)
        }
        editor.apply()
    }

    // Method 1 (seekable SAF reading): some referenced books cannot be opened through
    // their real path under scoped storage, only through their document URI. The URI is
    // remembered per identity path so the reader can open a seekable channel instead.
    private fun referenceUriEntries(): Set<String> =
        if (roomReady()) libraryDao.allReferences().mapNotNull { row ->
            row.documentUri?.let { row.identityPath + "\u0001" + it }
        }.toSet()
        else preferences.getStringSet(REFERENCE_SOURCE_URIS_KEY, emptySet()).orEmpty().toSet()

    private fun registerReferenceUri(file: File, uri: Uri) {
        if (roomReady()) {
            libraryDao.upsertReference(ReferenceRow(bookIdentityPath(file), uri.toString()))
            return
        }
        val entry = bookIdentityPath(file) + "\u0001" + uri.toString()
        val current = referenceUriEntries()
        if (entry !in current) {
            preferences.edit().putStringSet(REFERENCE_SOURCE_URIS_KEY, current + entry).apply()
        }
    }

    private fun referenceUriFor(file: File): Uri? {
        if (roomReady()) {
            val stored = libraryDao.reference(bookIdentityPath(file))?.documentUri ?: return null
            return runCatching { Uri.parse(stored) }.getOrNull()
        }
        val prefix = bookIdentityPath(file) + "\u0001"
        val stored = referenceUriEntries().firstOrNull { it.startsWith(prefix) } ?: return null
        return runCatching { Uri.parse(stored.substring(prefix.length)) }.getOrNull()
    }

    /** Every registered reference URI in one query, for batch paths (title removal). */
    private fun referenceUriMap(): Map<String, Uri> =
        if (roomReady()) {
            libraryDao.allReferences().mapNotNull { row ->
                row.documentUri?.let { stored ->
                    runCatching { Uri.parse(stored) }.getOrNull()?.let { row.identityPath to it }
                }
            }.toMap()
        } else {
            referenceUriEntries().mapNotNull { entry ->
                val separator = entry.indexOf('\u0001')
                if (separator <= 0) null else runCatching {
                    Uri.parse(entry.substring(separator + 1))
                }.getOrNull()?.let { entry.substring(0, separator) to it }
            }.toMap()
        }

    internal fun referencedSourceFiles(): List<File> =
        referenceSourcePaths().map(::File).filter { it.isFile }

    /** Real path behind a document id on a mounted volume, or null when unresolvable. */
    private fun resolveDocumentPath(documentId: String): String? {
        val separator = documentId.indexOf(':')
        if (separator <= 0) return null
        val volume = documentId.substring(0, separator)
        val relative = documentId.substring(separator + 1)
        val base = if (volume.equals("primary", ignoreCase = true)) {
            android.os.Environment.getExternalStorageDirectory()
        } else {
            File("/storage/$volume")
        }
        return if (relative.isBlank()) base.absolutePath else File(base, relative).absolutePath
    }

    /** Real file behind a document URI on a mounted volume, or null when unresolvable. */
    private fun resolveDocumentFile(uri: Uri): File? {
        val documentId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull() ?: return null
        if (documentId.substringAfter(':', "").isBlank()) return null
        return resolveDocumentPath(documentId)?.let(::File)?.takeIf { it.isFile }
    }


    fun listBooks(): List<MangaBook> {
        ensureRoomMigration()
        val internalFiles = libraryDirectory.listFiles()?.toList().orEmpty()
        val allFiles = (internalFiles + referencedSourceFiles())
            .distinctBy { bookIdentityPath(it) }
        if (allFiles.isEmpty() && !libraryDirectory.exists()) return listBooksFromIndex()
        migrateNameKeyedPreferences(
            allFiles.filter { it.isFile && it.extension.equals("cbz", ignoreCase = true) }
        )
        val files = allFiles
        val pendingProgress = LinkedHashMap<String, Int>()
        try {
            val present = files
                .filter { it.isFile && it.extension.equals("cbz", ignoreCase = true) }
                .sortedByDescending { it.lastModified() }
                .mapNotNull { file ->
                    try {
                        readBook(file, pendingProgress)
                    } catch (error: OutOfMemoryError) {
                        throw error
                    } catch (_: Exception) {
                        null
                    }
                }
            // Indexed books whose files have vanished stay listed, flagged as
            // source-missing, instead of dropping out of the Library silently.
            val presentPaths = present.mapTo(HashSet()) { bookIdentityPath(it.file) }
            val missing = synchronized(bookIndexLock) {
                // I-7: post-migration, books live only as Room rows (no index
                // files), so the missing-file scan must read the same source as
                // listCachedBooks — otherwise a vanished Room-only book drops
                // out silently here instead of getting its source-missing badge.
                val indexed = if (roomReady()) {
                    libraryDao.allBooksLight().map { it.toMetadata() }
                } else {
                    libraryIndexDirectory.listFiles().orEmpty()
                        .filter { it.isFile && it.extension == "properties" }
                        .mapNotNull { readBookIndexFile(it, loadPages = false) }
                }
                indexed
                    .filter { metadata ->
                        metadata.identityPath !in presentPaths && !File(metadata.identityPath).exists()
                    }
                    .mapNotNull { metadata ->
                        try {
                            buildBook(File(metadata.identityPath), metadata, pendingProgress, sourceMissing = true)
                        } catch (error: OutOfMemoryError) {
                            throw error
                        } catch (_: Exception) {
                            null
                        }
                    }
            }
            return present + missing
        } finally {
            flushProgressNormalization(pendingProgress)
        }
    }

    private var nameKeyMigrationChecked = false

    /**
     * 1.7.0: per-book preferences (progress, history, manual labels, source metadata)
     * used to be keyed by bare file name, which collides across titles in the
     * per-title-folder move model. They are now keyed by the book's identity-path
     * digest. This one-time pass copies each book's name-keyed values to its digest
     * key (a name shared by several books copies its value to all of them, matching
     * what the user saw) and then removes the old name keys of the migrated books.
     */
    private fun migrateNameKeyedPreferences(files: List<File>) {
        if (nameKeyMigrationChecked) return
        nameKeyMigrationChecked = true
        // After the Room migration these families live in the database; the legacy
        // rename must not run against the frozen preference copies.
        if (roomReady()) return
        if (preferences.getBoolean(PREF_KEY_MIGRATION_DONE, false)) return
        val prefixes = listOf(
            "progress:", "progress-format:", "history:", "manual-title:", "manual-chapter:",
            "display-title-override:", "source-provider:", "source-manga-folder:", "source-folder-uri:"
        )
        // Snapshot the whole map ONCE: SharedPreferences.getAll() copies the entire map on
        // every access, so reading it inside the loop below made startup copy the map
        // files x prefixes times (the 1.7.0 startup freeze).
        val all = preferences.all
        val editor = preferences.edit()
        val migratedNames = HashSet<String>()
        files.forEach { file ->
            migratedNames += file.name
            val digest = bookPreferenceKey(file)
            prefixes.forEach { prefix ->
                val value = all[prefix + file.name] ?: return@forEach
                val newKey = prefix + digest
                if (preferences.contains(newKey)) return@forEach
                when (value) {
                    is Int -> editor.putInt(newKey, value)
                    is Long -> editor.putLong(newKey, value)
                    is Float -> editor.putFloat(newKey, value)
                    is Boolean -> editor.putBoolean(newKey, value)
                    is String -> editor.putString(newKey, value)
                }
            }
        }
        // Remove an old name key only when every indexed book bearing that name was among
        // the migrated files. A name shared with a book whose file is currently absent
        // keeps its old key (copy-only), so that book's data survives until a later launch
        // can migrate it; the done flag is set only when nothing was left behind.
        val knownPaths = runCatching {
            libraryIndexDirectory.listFiles().orEmpty()
                .filter { it.isFile && it.extension == "properties" }
                .mapNotNull { readBookIndexFile(it, loadPages = false)?.identityPath }
        }.getOrDefault(emptyList())
        val knownCountByName = (knownPaths + files.map { bookIdentityPath(it) })
            .distinct().groupingBy { File(it).name }.eachCount()
        val presentCountByName = files.groupingBy { it.name }.eachCount()
        var leftBehind = false
        migratedNames.forEach { name ->
            if ((knownCountByName[name] ?: 0) <= (presentCountByName[name] ?: 0)) {
                prefixes.forEach { prefix -> editor.remove(prefix + name) }
            } else {
                leftBehind = true
            }
        }
        if (!leftBehind) editor.putBoolean(PREF_KEY_MIGRATION_DONE, true)
        editor.apply()
    }

    /** Frees only disposable in-memory caches; Library files, indexes and user data are untouched. */
    fun releaseMemoryCaches() {
        thumbnailMemoryCache.evictAll()
        pageEntriesCache.clear()
    }

    /**
     * Legacy progress normalization is collected during a Library listing and written with ONE
     * editor. A per-book edit().apply() made SharedPreferences clone its whole map and queue a full
     * XML rewrite for every book, which exhausted the heap right after a large import.
     */
    private fun flushProgressNormalization(pending: Map<String, Int>) {
        if (pending.isEmpty()) return
        val editor = dualEdit()
        pending.forEach { (bookKey, page) ->
            editor.putInt("progress:$bookKey", page)
                .putInt("progress-format:$bookKey", PAGE_PROGRESS_FORMAT)
        }
        editor.apply()
    }


    /** Storage breakdown excludes source archives outside app-owned Library storage. */
    fun storageUsage(): MangaStorageUsage {
        // Library + derived totals are cached under the Library fingerprint; only the
        // (flat, cheap) thumbnail directory is measured live on every call.
        val fingerprint = runCatching { librarySummaryFingerprint() }.getOrNull()
        if (fingerprint != null) {
            preferences.getString(STORAGE_USAGE_CACHE_KEY, null)?.let { raw ->
                val parts = raw.split('|')
                if (parts.size == 3 && parts[0] == fingerprint) {
                    val library = parts[1].toLongOrNull()
                    val derived = parts[2].toLongOrNull()
                    if (library != null && derived != null) {
                        return MangaStorageUsage(library, directorySize(thumbnailCacheDirectory), derived)
                    }
                }
            }
        }
        val usage = computeStorageUsage()
        if (fingerprint != null) {
            preferences.edit()
                .putString(STORAGE_USAGE_CACHE_KEY, "$fingerprint|${usage.libraryCopiesBytes}|${usage.derivedDataBytes}")
                .apply()
        }
        return usage
    }

    private fun computeStorageUsage(): MangaStorageUsage {
        val known = setOf(
            libraryDirectory.absolutePath,
            libraryIndexDirectory.absolutePath,
            retiredRecycleBinDirectory.absolutePath,
            retiredLibraryUndoDirectory.absolutePath
        )
        val otherFiles = appContext.filesDir.listFiles().orEmpty()
            .filterNot { it.absolutePath in known }
            .sumOf(::directorySize)
        val otherCaches = appContext.cacheDir.listFiles().orEmpty()
            .filterNot { it.absolutePath == thumbnailCacheDirectory.absolutePath }
            .sumOf(::directorySize)
        // The Library lives in the user's picked folder (move model), so its size
        // is the sum of the indexed book sizes; walking the internal directory
        // would only measure leftover internal copies.
        val libraryBytes = runCatching {
            listBooks().sumOf { book ->
                readBookIndex(book.file, loadPages = false)?.size ?: book.file.length()
            }
        }.getOrDefault(0L)
        return MangaStorageUsage(
            libraryCopiesBytes = libraryBytes,
            thumbnailCacheBytes = directorySize(thumbnailCacheDirectory),
            derivedDataBytes = directorySize(libraryIndexDirectory) +
                directorySize(retiredRecycleBinDirectory) + directorySize(retiredLibraryUndoDirectory) + otherFiles + otherCaches
        )
    }

    /** Removes only rebuildable thumbnail files and decoded bitmaps. */
    @Synchronized
    fun clearThumbnailCache(): Long {
        val oldSize = directorySize(thumbnailCacheDirectory)
        synchronized(thumbnailCacheLock) { thumbnailMemoryCache.evictAll() }
        if (thumbnailCacheDirectory.exists()) thumbnailCacheDirectory.deleteRecursively()
        return oldSize
    }

    private fun directorySize(file: File): Long = when {
        !file.exists() -> 0L
        file.isFile -> file.length()
        else -> file.listFiles().orEmpty().sumOf(::directorySize)
    }

    @Synchronized
    fun saveProgress(book: MangaBook, pageIndex: Int) {
        synchronized(librarySummaryLock) {
            val wasTrusted = currentLibrarySummaryIsTrusted
            progressWriteInFlight = true
            try {
                dualEdit()
                    .putInt(progressPreferenceKey(book.file), pageIndex.coerceAtLeast(0))
                    .putInt(progressFormatPreferenceKey(book.file), PAGE_PROGRESS_FORMAT)
                    .apply()
            } finally {
                progressWriteInFlight = false
            }
            if (wasTrusted) {
                val current = currentLibrarySummary
                val updated = current?.snapshot?.withBookProgress(book.file, pageIndex)
                if (current != null && updated != null) {
                    currentLibrarySummary = current.copy(snapshot = updated)
                    currentLibrarySummaryIsTrusted = true
                } else {
                    currentLibrarySummaryIsTrusted = false
                }
            }
        }
    }

    /** Save the reader position for a title while retaining the old chapter key. */
    @Synchronized
    fun saveTitleProgress(book: MangaBook, pageIndex: Int, sliceIndex: Int = 0) {
        val identity = groupMangaBooks(listOf(book)).single().identity
        dualEdit()
            .putString(titleProgressFileKey(identity), book.file.name)
            .putLong(titleProgressSizeKey(identity), book.file.length())
            .putLong(titleProgressModifiedKey(identity), book.file.lastModified())
            .putString(titleProgressChapterKey(identity), book.chapter)
            .putInt(titleProgressPageKey(identity), pageIndex.coerceAtLeast(0))
            .putInt(titleProgressSliceKey(identity), sliceIndex.coerceAtLeast(0))
            .apply()
        saveProgress(book, pageIndex)
    }

    /** Resolve the newest saved position for this exact chapter, independent of a stale UI model. */
    fun chapterReadingProgress(book: MangaBook): TitleReadingProgress? {
        val identity = groupMangaBooks(listOf(book)).single().identity
        val storedFile = metaGetString(titleProgressFileKey(identity), null)
        val storedSize = metaGetLong(titleProgressSizeKey(identity), Long.MIN_VALUE)
        val storedModified = metaGetLong(titleProgressModifiedKey(identity), Long.MIN_VALUE)
        val storedPage = metaGetInt(titleProgressPageKey(identity), Int.MIN_VALUE)
        val storedSlice = metaGetInt(titleProgressSliceKey(identity), 0).coerceAtLeast(0)
        val matchesExactChapter = storedFile == book.file.name &&
            (storedSize == Long.MIN_VALUE ||
                (storedSize == book.file.length() && storedModified == book.file.lastModified()))
        if (matchesExactChapter && storedPage != Int.MIN_VALUE) {
            return TitleReadingProgress(
                book,
                storedPage.coerceIn(0, (book.pageCount - 1).coerceAtLeast(0)),
                storedSlice
            )
        }

        val legacyPage = metaGetInt(progressPreferenceKey(book.file), Int.MIN_VALUE)
        val wasOpened = metaGetLong(historyPreferenceKey(book.file), 0L) > 0L || legacyPage > 0
        if (!wasOpened || legacyPage == Int.MIN_VALUE) return null
        return TitleReadingProgress(
            book,
            legacyPage.coerceIn(0, (book.pageCount - 1).coerceAtLeast(0)),
            0
        )
    }

    /** Resolve title progress to a currently available physical chapter. */
    fun titleProgress(series: MangaSeries): TitleReadingProgress? {
        val identity = groupMangaBooks(series.allChapters).singleOrNull()?.identity ?: series.identity
        val storedFile = metaGetString(titleProgressFileKey(identity), null)
        val storedSize = metaGetLong(titleProgressSizeKey(identity), Long.MIN_VALUE)
        val storedModified = metaGetLong(titleProgressModifiedKey(identity), Long.MIN_VALUE)
        val storedChapter = metaGetString(titleProgressChapterKey(identity), null)
        val storedPage = metaGetInt(titleProgressPageKey(identity), Int.MIN_VALUE)
        val storedSlice = metaGetInt(titleProgressSliceKey(identity), 0).coerceAtLeast(0)
        val chapters = series.allChapters
        val exact = chapters.firstOrNull { book ->
            storedFile != null && book.file.name == storedFile &&
                (storedSize == Long.MIN_VALUE ||
                    (book.file.length() == storedSize && book.file.lastModified() == storedModified))
        }
        val logical = if (exact == null && storedChapter != null) {
            chapters.firstOrNull { it.chapter == storedChapter }
        } else null
        val selected = exact ?: logical
        if (selected != null && storedPage != Int.MIN_VALUE) {
            return TitleReadingProgress(
                selected,
                storedPage.coerceIn(0, (selected.pageCount - 1).coerceAtLeast(0)),
                storedSlice
            )
        }
        if (metaGetBoolean(titleProgressResetKey(identity), false)) return null

        // Upgrade fallback: only chapters belonging to this title may supply legacy progress.
        val history = chapters.mapNotNull { book ->
            metaGetLong(historyPreferenceKey(book.file), 0L).takeIf { it > 0L }?.let { it to book }
        }.maxByOrNull { it.first }?.second
        val legacy = history ?: chapters
            .filter { metaGetInt(progressPreferenceKey(it.file), 0) > 0 }
            .maxByOrNull { it.file.lastModified() }
        return legacy?.let { book ->
            TitleReadingProgress(
                book,
                metaGetInt(progressPreferenceKey(book.file), 0)
                    .coerceIn(0, (book.pageCount - 1).coerceAtLeast(0)),
                0
            )
        }
    }

    /** True only when at least one chapter has an open-history or saved-position record. */
    fun hasTitleBeenOpened(series: MangaSeries): Boolean =
        hasTitleBeenOpened(series, groupMangaBooks(series.allChapters).singleOrNull()?.identity ?: series.identity)

    private fun hasTitleBeenOpened(series: MangaSeries, identity: String): Boolean {
        return series.allChapters.any { book ->
            metaGetLong(historyPreferenceKey(book.file), 0L) > 0L ||
                metaGetInt(progressPreferenceKey(book.file), 0) > 0 ||
                metaGetString(titleProgressFileKey(identity), null) == book.file.name
        }
    }

    /** Aggregate saved page positions across logical chapters; unread imports contribute zero. */
    fun titleProgressPercentage(series: MangaSeries): Int =
        titleProgressPercentage(series, groupMangaBooks(series.allChapters).singleOrNull()?.identity ?: series.identity)

    private fun titleProgressPercentage(series: MangaSeries, identity: String): Int {
        val chapters = series.chapters
        val totalPages = chapters.sumOf { it.pageCount }
        if (totalPages <= 0) return 0

        val ignoreHistory = metaGetBoolean(titleProgressResetKey(identity), false)
        val physicalGroups = equivalentMangaBookGroups(series.allChapters.ifEmpty { chapters })
        // Index copies by file once: the old per-chapter group scan was O(chapters^2).
        val copiesByFile = HashMap<File, List<MangaBook>>()
        physicalGroups.forEach { group -> group.forEach { book -> copiesByFile[book.file] = group } }
        val progressedPages = chapters.fold(0f) { total, chapter ->
            val copies = copiesByFile[chapter.file] ?: listOf(chapter)
            val progress = copies.maxOfOrNull { chapterProgressFraction(it, identity, ignoreHistory) } ?: 0f
            total + chapter.pageCount * progress
        }
        return (progressedPages * 100f / totalPages).roundToInt().coerceIn(0, 100)
    }

    /** Clear this title's saved positions while leaving its read-history timestamps intact. */
    @Synchronized
    fun resetTitleProgress(series: MangaSeries): Boolean {
        val chapters = series.allChapters.distinctBy { it.file.name }
        if (chapters.isEmpty()) return false
        val identity = groupMangaBooks(series.allChapters).singleOrNull()?.identity ?: series.identity
        val editor = dualEdit().putBoolean(titleProgressResetKey(identity), true)
        titleProgressPreferenceKeys(identity).forEach(editor::remove)
        chapters.forEach { book ->
            editor.remove(progressPreferenceKey(book.file))
                .remove(progressFormatPreferenceKey(book.file))
        }
        val saved = editor.commit()
        synchronized(librarySummaryLock) {
            currentLibrarySummary = null
            currentSummaryNeedsPersistence = false
            currentLibrarySummaryIsTrusted = false
            librarySummaryCache.delete()
        }
        return saved
    }

    private fun chapterProgressFraction(book: MangaBook, titleIdentity: String, ignoreHistory: Boolean): Float {
        if (book.pageCount <= 0) return 0f
        val pageIndex = metaGetInt(progressPreferenceKey(book.file), 0)
            .coerceIn(0, book.pageCount - 1)
        val hasSavedPosition = (!ignoreHistory && metaGetLong(historyPreferenceKey(book.file), 0L) > 0L) ||
            metaGetString(titleProgressFileKey(titleIdentity), null) == book.file.name ||
            pageIndex > 0
        return if (hasSavedPosition) (pageIndex + 1f) / book.pageCount else 0f
    }

    /** Display helper only; Continue Reading must continue to use [titleProgress]. */
    fun highestReadChapter(series: MangaSeries): MangaBook? {
        val chapters = series.allChapters
        val timestamps = chapters.associate { book ->
            book.file.name to metaGetLong(historyPreferenceKey(book.file), 0L)
        }
        return highestReadChapter(chapters, timestamps)
    }

    @Synchronized
    fun recordChapterRead(book: MangaBook, timestamp: Long = System.currentTimeMillis()) {
        dualEdit().putLong(historyPreferenceKey(book.file), timestamp).apply()
    }

    fun recentChapters(books: List<MangaBook>): List<RecentChapter> =
        recentChaptersForSeries(groupMangaBooks(books))

    /** Reuse cached title groups instead of grouping the same books a second time at startup. */
    fun recentChaptersForSeries(series: List<MangaSeries>): List<RecentChapter> {
        summaryWorkObserverForTesting?.invoke(LibrarySummaryWork.FULL_READING_HISTORY_SCAN)
        return series.mapNotNull { group ->
            group.allChapters
                .mapNotNull { book ->
                    metaGetLong(historyPreferenceKey(book.file), 0L)
                        .takeIf { it > 0L }
                        ?.let { RecentChapter(book, it) }
                }
                .maxByOrNull { it.lastReadAt }
        }.sortedWith(
            compareByDescending<RecentChapter> { it.lastReadAt }
                .thenBy { it.book.title.lowercase(Locale.ROOT) }
        )
    }

    fun categoryFor(series: MangaSeries): MangaCategory {
        val stored = storedCategoryFor(series)
        if (stored != null) return stored
        val metadataCategories = series.allChapters.mapTo(mutableSetOf()) { it.suggestedCategory }
        ACTIVE_MANGA_CATEGORIES.firstOrNull { it.isNsfw && it in metadataCategories }?.let { return it }
        if (metadataCategories.any { it.isNsfw && it !in ACTIVE_MANGA_CATEGORIES }) return MangaCategory.NoCategory
        ACTIVE_MANGA_CATEGORIES.firstOrNull { it in metadataCategories }?.let { return it }
        return inferMangaSeriesCategoryFromClues(series)
    }

    /** Uses explicit assignments first; otherwise keeps legacy import metadata available to NSFW filters. */
    fun isNsfwSeries(series: MangaSeries): Boolean =
        storedCategoryFor(series)?.isNsfw
            ?: series.allChapters.any { it.suggestedCategory.isNsfw }

    private fun storedCategoryFor(series: MangaSeries): MangaCategory? = preferenceCandidates(series).asSequence()
        .mapNotNull { metaGetString(it, null) }
        .firstOrNull()
        ?.let { runCatching { MangaCategory.valueOf(it) }.getOrNull() }

    @Synchronized
    fun saveCategory(title: String, category: MangaCategory) {
        require(category in ACTIVE_MANGA_CATEGORIES) { "Only active manga categories can be assigned." }
        dualEdit().putString(categoryPreferenceKey(title), category.name).apply()
    }

    /** Manga Hero: one editor for a whole mass category change — one map clone and one
     * queued write for the batch, instead of one full SharedPreferences rewrite per title. */
    @Synchronized
    fun saveCategoryBatch(
        seriesList: List<MangaSeries>,
        category: MangaCategory,
        onProgress: ((done: Int, total: Int) -> Unit)? = null
    ) {
        require(category in ACTIVE_MANGA_CATEGORIES) { "Only active manga categories can be assigned." }
        if (seriesList.isEmpty()) return
        val editor = dualEdit()
        seriesList.forEachIndexed { index, series ->
            editor.putString(categoryPreferenceKey(series), category.name)
            preferenceCandidates(series).drop(1).forEach(editor::remove)
            onProgress?.invoke(index + 1, seriesList.size)
        }
        editor.apply()
    }

    @Synchronized
    fun saveCategory(series: MangaSeries, category: MangaCategory) {
        require(category in ACTIVE_MANGA_CATEGORIES) { "Only active manga categories can be assigned." }
        val editor = dualEdit().putString(categoryPreferenceKey(series), category.name)
        preferenceCandidates(series).drop(1).forEach(editor::remove)
        editor.apply()
    }

    /** Show the gesture hint once; this preference does not touch any Library or derived page files. */
    fun consumeFirstReaderGestureHint(): Boolean {
        val key = "reader-gesture-hint-seen"
        if (preferences.getBoolean(key, false)) return false
        preferences.edit().putBoolean(key, true).apply()
        return true
    }


    @Synchronized
    internal fun deleteSeriesAndUpdateSummary(series: MangaSeries): DeleteSeriesSummaryResult =
        synchronized(librarySummaryLock) {
            val identity = groupMangaBooks(series.allChapters).singleOrNull()?.identity ?: series.identity
            val requestedPaths = series.allChapters.map { summaryFileKey(it.file) }.toSet()
            val previousEntry = currentLibrarySummary
            val trustedBeforeRemove = currentLibrarySummaryIsTrusted && !librarySummaryRemovalJournal.hasPendingRecovery()
            val indexedDelta = if (trustedBeforeRemove) previousEntry?.snapshot?.withoutTitle(identity, requestedPaths) else null
            val journalToken = indexedDelta?.let { librarySummaryRemovalJournal.prepare(identity, requestedPaths) }
            val previousSnapshot = if (journalToken != null) {
                indexedDelta
            } else {
                val previousFingerprint = previousEntry?.let {
                    runCatching { librarySummaryFingerprint() }.getOrNull()
                }
                previousEntry?.takeIf { it.fingerprint == previousFingerprint }?.snapshot
            }
            if (previousEntry != null && previousSnapshot == null && journalToken == null) {
                currentLibrarySummary = null
                currentSummaryNeedsPersistence = false
                currentLibrarySummaryIsTrusted = false
            }
            val persistUpdatedSummary = librarySummaryCache.hasPersistableSnapshot()
            if (journalToken != null) currentLibrarySummaryIsTrusted = false
            val outcome = deleteLibraryCopies(
                series.allChapters,
                identity,
                deleteWholeTitle = true,
                legacyCategoryKey = legacyCategoryPreferenceKey(series),
                preserveSummaryCache = journalToken != null
            )
            if (journalToken != null) {
                val updatedSnapshot = checkNotNull(indexedDelta)
                if (outcome.deletedFiles == 0) {
                    val discarded = librarySummaryRemovalJournal.discard(journalToken)
                    currentLibrarySummaryIsTrusted = trustedBeforeRemove && discarded
                    return@synchronized DeleteSeriesSummaryResult(outcome, null)
                }
                if (outcome.failedFiles == 0 && outcome.deletedFiles == requestedPaths.size &&
                    librarySummaryRemovalJournal.commit(journalToken)
                ) {
                    currentLibrarySummary = LibrarySummaryCacheEntry(previousEntry?.fingerprint.orEmpty(), updatedSnapshot)
                    currentSummaryNeedsPersistence = false
                    currentLibrarySummaryIsTrusted = !librarySummaryRemovalJournal.hasPendingRecovery()
                    return@synchronized DeleteSeriesSummaryResult(outcome, updatedSnapshot)
                }
                librarySummaryCache.delete()
                currentLibrarySummary = null
                currentSummaryNeedsPersistence = false
                currentLibrarySummaryIsTrusted = false
                return@synchronized DeleteSeriesSummaryResult(outcome, null)
            }
            if (outcome.deletedFiles == 0 || outcome.failedFiles != 0) {
                if (outcome.deletedFiles > 0) {
                    currentLibrarySummary = null
                    currentSummaryNeedsPersistence = false
                    currentLibrarySummaryIsTrusted = false
                }
                return@synchronized DeleteSeriesSummaryResult(outcome, null)
            }
            if (outcome.deletedFiles != requestedPaths.size) {
                currentLibrarySummary = null
                currentSummaryNeedsPersistence = false
                currentLibrarySummaryIsTrusted = false
                return@synchronized DeleteSeriesSummaryResult(outcome, null)
            }

            val updated = previousSnapshot?.withoutTitle(identity, requestedPaths)
            if (updated == null) {
                currentLibrarySummary = null
                currentSummaryNeedsPersistence = false
                currentLibrarySummaryIsTrusted = false
                return@synchronized DeleteSeriesSummaryResult(outcome, null)
            }
            val updatedFingerprint = runCatching { librarySummaryFingerprint() }.getOrNull()
            val verifiedFingerprint = runCatching { librarySummaryFingerprint() }.getOrNull()
            if (updatedFingerprint == null || updatedFingerprint != verifiedFingerprint) {
                currentLibrarySummary = null
                currentSummaryNeedsPersistence = false
                currentLibrarySummaryIsTrusted = false
                return@synchronized DeleteSeriesSummaryResult(outcome, null)
            }

            currentLibrarySummary = LibrarySummaryCacheEntry(updatedFingerprint, updated)
            currentSummaryNeedsPersistence = false
            currentLibrarySummaryIsTrusted = true
            if (persistUpdatedSummary) {
                val written = runCatching { writeLibrarySummaryCache(updatedFingerprint, updated) }.getOrDefault(false)
                if (written) librarySummaryRemovalJournal.clearAfterFullRebuild()
            }
            DeleteSeriesSummaryResult(outcome, updated)
        }

    private fun summaryFileKey(file: File): String =
        runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)

    /** Permanently remove several titles. Manga Hero rule: a referenced title's source
     * CBZ in the user's folder is deleted with it; failed imports never delete sources. */
    @Synchronized
    fun deleteSeriesBatch(series: List<MangaSeries>): DeleteOutcome {
        val titles = series.distinctBy { it.identity }
        if (titles.isEmpty()) return DeleteOutcome(0, 0)
        val titleMetadata = titles.associate { title ->
            val identity = groupMangaBooks(title.allChapters).singleOrNull()?.identity ?: title.identity
            identity to legacyCategoryPreferenceKey(title)
        }
        return deleteLibraryCopies(
            books = titles.flatMap { it.allChapters },
            titleIdentity = null,
            wholeTitleMetadata = titleMetadata
        )
    }


    /** Permanently remove every physical copy represented by one logical chapter. */
    @Synchronized
    fun deleteLogicalChapter(series: MangaSeries, book: MangaBook): DeleteOutcome {
        val selected = series.allChapters.firstOrNull { candidate ->
            runCatching { candidate.file.canonicalFile == book.file.canonicalFile }.getOrDefault(false)
        } ?: book
        val equivalent = equivalentMangaBookGroups(series.allChapters)
            .firstOrNull { group -> group.any { candidate ->
                runCatching { candidate.file.canonicalFile == selected.file.canonicalFile }.getOrDefault(false)
            } }
            ?: listOf(selected)
        return deleteLibraryCopies(equivalent, series.identity)
    }

    /** Permanently remove only numbered chapters below the saved reading chapter. */
    @Synchronized
    fun keepCurrentAndNewerChapters(series: MangaSeries): DeleteOutcome {
        val currentNumber = titleProgress(series)?.book?.let(::parsedChapterNumber)
            ?: return DeleteOutcome(0, 0)
        val toRemove = series.allChapters.filter { book ->
            parsedChapterNumber(book)?.let { it < currentNumber } == true
        }
        return deleteLibraryCopies(toRemove, series.identity)
    }

    /** Permanently remove only selected logical chapters belonging to this title. */
    @Synchronized
    fun deleteLogicalChapters(series: MangaSeries, selectedBooks: List<MangaBook>): DeleteOutcome {
        if (selectedBooks.isEmpty()) return DeleteOutcome(0, 0)
        val selectedPaths = selectedBooks.mapNotNull { book -> runCatching { book.file.canonicalPath }.getOrNull() }.toSet()
        val selectedGroups = equivalentMangaBookGroups(series.allChapters)
            .filter { group -> group.any { runCatching { it.file.canonicalPath }.getOrNull() in selectedPaths } }
        return deleteLibraryCopies(selectedGroups.flatten(), series.identity)
    }

    /** Permanently remove exactly the given copies (no logical-group expansion):
     *  duplicate resolution deletes the copies the user did not keep. */
    @Synchronized
    fun deleteBookCopies(books: List<MangaBook>, seriesIdentity: String): DeleteOutcome =
        deleteLibraryCopies(books, seriesIdentity)

    /** One-time upgrade cleanup for copies retained by the retired Recycle Bin/Undo stores. */
    @Synchronized
    fun cleanupRetiredDeletionStores(): Boolean {
        if (preferences.getBoolean(DELETE_STORES_CLEANED_KEY, false)) return true
        val removed = listOf(retiredRecycleBinDirectory, retiredLibraryUndoDirectory).all { directory ->
            !directory.exists() || directory.deleteRecursively()
        }
        if (!removed) return false
        return preferences.edit()
            .remove(LAST_LIBRARY_DELETE_UNDO_KEY)
            .putBoolean(DELETE_STORES_CLEANED_KEY, true)
            .commit()
    }

    /**
     * Title identity of one book alone, without grouping: the same value
     * groupMangaBooks(listOf(book)).single().identity produces.
     */
    private fun singleBookTitleIdentity(book: MangaBook): String = "title:" + (
        book.displayTitleOverride?.takeIf { it.isNotBlank() }
            ?: book.sourceMangaFolder?.takeIf { it.isNotBlank() }
            ?: book.title
        ).lowercase(Locale.ROOT)

    private fun deleteLibraryCopies(
        books: List<MangaBook>,
        titleIdentity: String?,
        deleteWholeTitle: Boolean = false,
        legacyCategoryKey: String? = null,
        wholeTitleMetadata: Map<String, String?> = emptyMap(),
        preserveSummaryCache: Boolean = false
    ): DeleteOutcome = synchronized(librarySummaryLock) {
        // 1.10.6 batching: canonical path and identity are computed once per
        // candidate and reused for the reference lookup, unregistration,
        // preference keys and index file. Before, each chapter paid ~6
        // canonicalPath resolutions, 9 SHA-256 preference keys, one Room
        // transaction to unregister its reference and another to delete its
        // book row — the per-chapter transactions dominated title removal.
        data class Candidate(val book: MangaBook, val file: File?, val identity: String)
        val candidates = books.map { book ->
            val file = runCatching { book.file.absoluteFile.canonicalFile }.getOrNull()
            Candidate(book, file, file?.absolutePath ?: bookIdentityPath(book.file))
        }.distinctBy { it.identity }
        if (candidates.isEmpty()) return DeleteOutcome(0, 0)
        val root = runCatching { libraryDirectory.canonicalFile }.getOrNull()
            ?: return DeleteOutcome(0, candidates.size)
        deleteCheckpointForTesting?.invoke(LibraryDeleteCheckpoint.BEFORE_LIBRARY_FILE_DELETION)
        val removed = mutableListOf<Candidate>()
        val removedReferenceUris = mutableListOf<Uri>()
        var failed = 0
        val referencedPaths = referenceSourcePaths()
        var referenceUris: Map<String, Uri>? = null
        candidates.forEach { candidate ->
            val file = candidate.file
            val inLibrary = file != null && file.parentFile == root &&
                runCatching { candidate.book.file.absoluteFile.parentFile?.canonicalFile }
                    .getOrNull() == root
            // Manga Hero rule (Ishar, 2026-11-26): removing a title also deletes its
            // referenced source CBZ in the user's folder. Only files this app itself
            // registered as references qualify — never arbitrary user files.
            val isReference = file != null && candidate.identity in referencedPaths
            // Internal copies are plain files in the app-private Library. Referenced
            // books live in the user's library folder, where scoped storage blocks
            // java.io.File — those are deleted through their registered document URI.
            var referenceUri: Uri? = null
            val deleted = if (file == null || !file.extension.equals("cbz", ignoreCase = true)) {
                false
            } else if (inLibrary) {
                file.isFile && file.delete()
            } else if (isReference) {
                // The reference registry itself is the trust anchor: the map only
                // ever returns a URI this app registered for this exact file.
                // (1.8.0's extra tree check compared the file against the folder it
                // was imported FROM, but imports MOVE files into the library folder,
                // so the check blocked every legitimate delete — removed in 1.8.2.)
                if (referenceUris == null) referenceUris = referenceUriMap()
                referenceUri = referenceUris!![candidate.identity]
                referenceUri?.let { uri ->
                    runCatching {
                        DocumentsContract.deleteDocument(appContext.contentResolver, uri)
                    }.getOrDefault(false)
                } ?: false
            } else {
                false
            }
            if (!deleted) {
                failed++
            } else {
                removed += candidate
                referenceUri?.let(removedReferenceUris::add)
            }
        }
        if (removed.isEmpty()) return DeleteOutcome(0, failed)
        // One transaction for every removed reference, not one per chapter.
        unregisterReferenceIdentities(
            removed.filter { it.identity in referencedPaths }.map { it.identity }
        )
        flagDeletedInScanSnapshot(
            removed.flatMapTo(HashSet()) { listOf(it.identity, it.book.file.absolutePath) }
        )
        deleteCheckpointForTesting?.invoke(LibraryDeleteCheckpoint.AFTER_LIBRARY_FILES_DELETED)

        val fileNames = removed.mapTo(mutableSetOf()) { it.file!!.name }
        val removedBooks = removed.map { it.book }
        val wholeTitles = buildMap {
            if (deleteWholeTitle && titleIdentity != null) put(titleIdentity, legacyCategoryKey)
            putAll(wholeTitleMetadata)
        }
        val titleIdentities = wholeTitles.keys + listOfNotNull(titleIdentity)
        val editor = dualEdit()
        removed.forEach { candidate -> clearBookPreferences(editor, candidate.file!!, candidate.identity) }
        if (roomReady()) {
            // One transaction for every removed book row, not one per chapter.
            val ids = removed.map { it.identity }
            libraryDb.runInTransaction {
                ids.chunked(SQLITE_IN_CHUNK).forEach(libraryDao::deleteBooks)
            }
        }
        titleIdentities.forEach { identity ->
            val storedFile = metaGetString(titleProgressFileKey(identity), null)
            val storedChapter = metaGetString(titleProgressChapterKey(identity), null)
            val shouldClearProgress = (failed == 0 && identity in wholeTitles) ||
                (storedFile != null && storedFile in fileNames) ||
                (storedFile == null && removedBooks.any { it.chapter == storedChapter })
            if (shouldClearProgress) titleProgressPreferenceKeys(identity).forEach(editor::remove)
        }
        if (failed == 0) {
            wholeTitles.forEach { (identity, legacyKey) ->
                editor.remove("category:$identity").remove("series-color-override:$identity")
                    .remove(titleProgressResetKey(identity))
                legacyKey?.let(editor::remove)
            }
        }
        val preferencesSaved = editor.commit()
        deleteCheckpointForTesting?.invoke(LibraryDeleteCheckpoint.AFTER_PREFERENCES_COMMITTED)
        val userFeatures = LocalUserFeatures(appContext)
        var completedProgressSaved = true
        // Grouped once: before, every title rescanned every removed book and
        // re-grouped it alone (O(titles x chapters) grouping calls).
        val removedChapterIdsByIdentity = removedBooks.groupBy(
            { singleBookTitleIdentity(it) },
            { it.file.name }
        ).mapValues { (_, names) -> names.toSet() }
        titleIdentities.forEach { identity ->
            val chapterIds = removedChapterIdsByIdentity[identity].orEmpty()
            val removeAll = failed == 0 && identity in wholeTitles
            if (!userFeatures.removeCompletedChapters(identity, if (removeAll) null else chapterIds)) {
                completedProgressSaved = false
            }
        }
        deleteCheckpointForTesting?.invoke(LibraryDeleteCheckpoint.AFTER_COMPLETION_PROGRESS_SAVED)
        if (!preserveSummaryCache) librarySummaryCache.delete()
        currentLibrarySummaryIsTrusted = false
        deleteCheckpointForTesting?.invoke(LibraryDeleteCheckpoint.AFTER_CACHE_INVALIDATED)
        // Title folders emptied by this removal (verified empty via SAF, direct
        // children of the picked library folder only). A leftover empty folder
        // is also pruned by the next refresh sweep, so this never blocks removal.
        val emptyFolders = deleteEmptyLibraryTitleFolders(removedReferenceUris)
        return DeleteOutcome(
            deletedFiles = removed.size,
            failedFiles = failed + (if (preferencesSaved) 0 else 1) +
                (if (completedProgressSaved) 0 else 1),
            removedEmptyFolders = emptyFolders.removed,
            failedEmptyFolderDeletions = emptyFolders.failed
        )
    }

    /**
     * A deleted book must stay deleted: container ZIPs remain in the import folder
     * by design, so the scan-snapshot entries that produced the removed files are
     * flagged deleted and the folder scan keeps skipping them while the container
     * itself is unchanged.
     */
    private fun flagDeletedInScanSnapshot(removedKeys: Set<String>) {
        val snapshot = loadScanSnapshot()
        if (snapshot.isEmpty()) return
        var changed = false
        snapshot.keys.toList().forEach { key ->
            val entry = snapshot.getValue(key)
            if (!entry.deleted && entry.libraryFiles.any { it in removedKeys }) {
                snapshot[key] = entry.copy(deleted = true)
                changed = true
            }
        }
        if (changed) saveScanSnapshot(snapshot)
    }

    private fun titleProgressPreferenceKeys(identity: String): List<String> = listOf(
        titleProgressFileKey(identity), titleProgressSizeKey(identity), titleProgressModifiedKey(identity),
        titleProgressChapterKey(identity), titleProgressPageKey(identity), titleProgressSliceKey(identity)
    )

    /**
     * Clears one removed book's per-book records. [identity] is its canonical
     * path, so one digest derives the index filename and every preference key
     * (previously nine canonicalPath + SHA-256 computations per chapter). The
     * Room book row is deleted by the caller's batch, not here.
     */
    private fun clearBookPreferences(editor: DualEditor, file: File, identity: String) {
        invalidatePageEntriesCache(file)
        val key = digestHex(identity)
        File(libraryIndexDirectory, "$key.properties").delete()
        editor.remove("progress:$key")
            .remove("progress-format:$key")
            .remove("history:$key")
            .remove("source-provider:$key")
            .remove("source-manga-folder:$key")
            .remove("source-folder-uri:$key")
            .remove("manual-title:$key")
            .remove("display-title-override:$key")
            .remove("manual-chapter:$key")
    }

    private fun duplicateDecisionPreferenceKey(title: String, providers: List<String>): String =
        "duplicate-choice:${title.lowercase(Locale.ROOT)}:${providers.sorted().joinToString("|")}"

private fun categoryPreferenceKey(title: String): String =
    "category:${title.lowercase(java.util.Locale.ROOT)}"

    private fun categoryPreferenceKey(series: MangaSeries): String = "category:${series.identity}"

    private fun legacyCategoryPreferenceKey(series: MangaSeries): String? =
        series.providerName?.takeIf { series.mangaFolderName != null }?.let {
            categoryPreferenceKey("${series.mangaFolderName} — $it")
        }

    private fun preferenceCandidates(series: MangaSeries): List<String> = buildList {
        add(categoryPreferenceKey(series))
        add(categoryPreferenceKey(series.title))
        series.allChapters.forEach { book ->
            book.sourceFolderUri?.let { add("category:source:$it") }
            if (!book.sourceProvider.isNullOrBlank() && !book.sourceMangaFolder.isNullOrBlank()) {
                add(categoryPreferenceKey("${book.sourceMangaFolder} — ${book.sourceProvider}"))
            }
        }
        legacyCategoryPreferenceKey(series)?.let(::add)
    }.distinct()

    private fun importedDocumentPreferenceKey(uri: Uri): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(uri.toString().toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(byte) }
        return "folder-imported:$digest"
    }

    private fun digestHex(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { byte -> "%02x".format(byte) }

    /**
     * One archive entry's uncompressed bytes. Books referenced through a SAF document
     * (Method 1) are read through a seekable channel on their document URI — their real
     * path cannot be opened under scoped storage; everything else keeps the classic
     * ZipFile route. Null when the entry is missing, oversized or unreadable.
     */
    private fun readArchiveEntryBytes(file: File, entryName: String, maxBytes: Long): ByteArray? {
        referenceUriFor(file)?.let { uri ->
            return runCatching {
                SeekableCbzReader.openUri(appContext.contentResolver, uri).use { reader ->
                    reader.readEntry(entryName, maxBytes)
                }
            }.getOrNull()
        }
        return runCatching {
            ZipFile(file).use { zip ->
                val entry = zip.getEntry(entryName) ?: return@use null
                if (entry.size > maxBytes) return@use null
                zip.getInputStream(entry).use { stream ->
                    val declared = entry.size
                    if (declared in 1..maxBytes) {
                        // Read straight into an exact-size array: no growing buffer, no second copy.
                        val data = ByteArray(declared.toInt())
                        var offset = 0
                        while (offset < data.size) {
                            val read = stream.read(data, offset, data.size - offset)
                            if (read < 0) break
                            offset += read
                        }
                        if (offset == data.size) data else data.copyOf(offset)
                    } else {
                        val output = ByteArrayOutputStream()
                        val buffer = ByteArray(32 * 1024)
                        var total = 0L
                        var overflow = false
                        while (true) {
                            val read = stream.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > maxBytes) {
                                overflow = true
                                break
                            }
                            output.write(buffer, 0, read)
                        }
                        if (overflow) null else output.toByteArray()
                    }
                }
            }
        }.getOrNull()
    }

    fun readPageBytes(book: MangaBook, pageIndex: Int): ByteArray {
        val name = book.pageEntryOrNull(pageIndex) ?: error("This manga page no longer exists.")
        return readArchiveEntryBytes(book.file, name, MAX_PAGE_BYTES)
            ?: error("Could not find manga page $name.")
    }

    /** Image dimensions read from the archive entry header only; null if unavailable. */
    fun readPageSize(book: MangaBook, pageIndex: Int): Pair<Int, Int>? {
        val name = book.pageEntryOrNull(pageIndex) ?: return null
        return try {
            // I-6: image bounds live in the first bytes of the entry, so a
            // bounded prefix almost always suffices; only exotic header layouts
            // fall back to the full read. (Before 1.8.3 this always materialized
            // the whole entry — up to 80 MB — defeating the size-only fast path
            // the vertical reader plans pages with.)
            decodeImageBounds(readArchiveEntryPrefix(book.file, name, PAGE_SIZE_PREFIX_BYTES))
                ?: decodeImageBounds(readArchiveEntryBytes(book.file, name, MAX_PAGE_BYTES))
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Dimensions of every page, archive opened once (1.10.5: horizontal
     * auto-scroll plans the same band screens as manual reading, which needs
     * each page's size up front). Null entries are unreadable pages.
     */
    fun readAllPageSizes(book: MangaBook): List<Pair<Int, Int>?> {
        val names = (0 until book.pageCount).map { book.pageEntryOrNull(it) }
        return try {
            referenceUriFor(book.file)?.let { uri ->
                SeekableCbzReader.openUri(appContext.contentResolver, uri).use { reader ->
                    names.map { name ->
                        // Per-entry guard: one bad page must not null every size.
                        name?.let {
                            runCatching {
                                decodeImageBounds(reader.readEntryPrefix(it, PAGE_SIZE_PREFIX_BYTES))
                                    ?: decodeImageBounds(reader.readEntry(it, MAX_PAGE_BYTES))
                            }.getOrNull()
                        }
                    }
                }
            } ?: ZipFile(book.file).use { zip ->
                names.map { name ->
                    // Per-entry guard: one bad page must not null every size.
                    name?.let { entryName ->
                        runCatching {
                        val entry = zip.getEntry(entryName) ?: return@runCatching null
                        val prefix = zip.getInputStream(entry).use { stream ->
                            val buffer = ByteArray(PAGE_SIZE_PREFIX_BYTES.toInt())
                            var offset = 0
                            while (offset < buffer.size) {
                                val read = stream.read(buffer, offset, buffer.size - offset)
                                if (read < 0) break
                                offset += read
                            }
                            if (offset == buffer.size) buffer else buffer.copyOf(offset)
                        }
                        decodeImageBounds(prefix) ?: decodeImageBounds(
                            zip.getInputStream(entry).use { stream ->
                                val output = java.io.ByteArrayOutputStream()
                                val buffer = ByteArray(64 * 1024)
                                var total = 0L
                                while (true) {
                                    val read = stream.read(buffer)
                                    if (read < 0) break
                                    total += read
                                    if (total > MAX_PAGE_BYTES) return@use null
                                    output.write(buffer, 0, read)
                                }
                                output.toByteArray()
                            }
                        )
                        }.getOrNull()
                    }
                }
            }
        } catch (_: Exception) {
            List(book.pageCount) { null }
        }
    }

    private fun decodeImageBounds(bytes: ByteArray?): Pair<Int, Int>? {
        if (bytes == null || bytes.isEmpty()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        return if (bounds.outWidth > 0 && bounds.outHeight > 0) {
            bounds.outWidth to bounds.outHeight
        } else {
            null
        }
    }

    /** The first [maxBytes] uncompressed bytes of an archive entry, via whichever
     *  reader serves the file (SAF seekable reader or classic ZipFile stream). */
    private fun readArchiveEntryPrefix(file: File, entryName: String, maxBytes: Long): ByteArray? {
        referenceUriFor(file)?.let { uri ->
            return runCatching {
                SeekableCbzReader.openUri(appContext.contentResolver, uri).use { reader ->
                    reader.readEntryPrefix(entryName, maxBytes)
                }
            }.getOrNull()
        }
        return runCatching {
            ZipFile(file).use { zip ->
                val entry = zip.getEntry(entryName) ?: return@use null
                zip.getInputStream(entry).use { stream ->
                    val buffer = ByteArray(maxBytes.toInt())
                    var offset = 0
                    while (offset < buffer.size) {
                        val read = stream.read(buffer, offset, buffer.size - offset)
                        if (read < 0) break
                        offset += read
                    }
                    if (offset == buffer.size) buffer else buffer.copyOf(offset)
                }
            }
        }.getOrNull()
    }

    fun decodeCover(book: MangaBook, maxDimension: Int = 900): Bitmap? {
        val entryName = book.pageEntryOrNull(0) ?: return null
        val key = thumbnailCacheKey(book.file, entryName, maxDimension)
        thumbnailMemoryCache.get(key)?.let { return it }
        val cacheFile = File(thumbnailCacheDirectory, "$key.webp")
        if (cacheFile.isFile) {
            val cached = runCatching { BitmapFactory.decodeFile(cacheFile.absolutePath) }.getOrNull()
            if (cached != null) {
                thumbnailMemoryCache.put(key, cached)
                cacheFile.setLastModified(System.currentTimeMillis())
                return cached
            }
            cacheFile.delete()
        }

        val decoded = decodeEntry(book.file, entryName, maxDimension) ?: return null
        thumbnailMemoryCache.put(key, decoded)
        writeThumbnailCache(cacheFile, decoded)
        return decoded
    }

    private fun thumbnailCacheKey(file: File, entryName: String, maxDimension: Int): String {
        val identity = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
        val fingerprint = "$identity|${file.length()}|${file.lastModified()}|$entryName|$maxDimension"
        return digestHex(fingerprint)
    }

    private fun writeThumbnailCache(cacheFile: File, bitmap: Bitmap) {
        runCatching {
            synchronized(thumbnailCacheLock) {
                if (!thumbnailCacheDirectory.exists() && !thumbnailCacheDirectory.mkdirs()) return
                val temporary = File(thumbnailCacheDirectory, "${cacheFile.name}.tmp")
                FileOutputStream(temporary).use { output ->
                    check(bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 85, output))
                }
                if (cacheFile.exists()) cacheFile.delete()
                if (!temporary.renameTo(cacheFile)) temporary.delete()
                trimThumbnailCache()
            }
        }
    }

    private fun trimThumbnailCache() {
        val files = thumbnailCacheDirectory.listFiles().orEmpty()
            .filter { it.isFile && (it.extension == "webp" || it.extension == "png") }
            .sortedBy { it.lastModified() }
        var total = files.sumOf { it.length() }
        if (total <= MAX_THUMBNAIL_CACHE_BYTES) return
        for (file in files) {
            if (total <= MAX_THUMBNAIL_CACHE_BYTES * 3 / 4) break
            val length = file.length()
            if (file.delete()) total -= length
        }
    }


    private fun decodeEntry(file: File, entryName: String, maxDimension: Int): Bitmap? {
        // Bounds pass first, then a sampled decode, both over the entry bytes so SAF
        // document references (Method 1) decode exactly like internal copies.
        coverDecodePermits.acquire()
        return try {
            val bytes = readArchiveEntryBytes(file, entryName, MAX_PAGE_BYTES) ?: return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            val limit = maxDimension.coerceAtLeast(1)
            while (sample < 1024 && maxOf(bounds.outWidth, bounds.outHeight) / sample > limit) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        } catch (_: Exception) {
            // Cover failures show the placeholder; they never crash a screen.
            null
        } finally {
            coverDecodePermits.release()
        }
    }

    private fun readBook(file: File, pendingProgress: MutableMap<String, Int>? = null): MangaBook {
        val metadata = synchronized(bookIndexLock) {
            // Page names are not needed to list the Library; they load lazily when a page is used.
            readBookIndex(file, loadPages = false) ?: readBookMetadataFromArchive(file).also(::writeBookIndex)
        }
        return buildBook(file, metadata, pendingProgress)
    }

    /** Reads only saved properties; stale/missing CBZ files are ignored without opening archives. */
    internal fun listCachedBooks(): List<MangaBook> {
        summaryWorkObserverForTesting?.invoke(LibrarySummaryWork.FULL_INDEX_SCAN)
        val rootPath = runCatching { libraryDirectory.canonicalPath }.getOrDefault(libraryDirectory.absolutePath)
        val indexed = synchronized(bookIndexLock) {
            if (roomReady()) {
                // One indexed query replaces the per-file .properties parse scan.
                libraryDao.allBooksLight().map { it.toMetadata() }
            } else {
                libraryIndexDirectory.listFiles().orEmpty()
                    .filter { it.isFile && it.extension == "properties" }
                    .mapNotNull { readBookIndexFile(it, loadPages = false) }
                // Manga Hero: indexed books may live in the user's own folders
                // (reference-in-place), not only in the internal library directory.
            }
        }
        val pendingProgress = LinkedHashMap<String, Int>()
        try {
            return indexed.asSequence()
                .filter { metadata ->
                    val file = File(metadata.identityPath)
                    // Source-not-found marker: a book whose file has vanished
                    // stays listed (flagged) instead of silently disappearing.
                    // A file that exists but changed is a stale index and is
                    // still dropped for the rescan path to rebuild.
                    !file.exists() ||
                        (file.isFile && file.extension.equals("cbz", ignoreCase = true) &&
                            file.length() == metadata.size && file.lastModified() == metadata.modified)
                }
                .sortedByDescending { it.modified }
                .mapNotNull { metadata ->
                    try {
                        val file = File(metadata.identityPath)
                        buildBook(file, metadata, pendingProgress, sourceMissing = !file.exists())
                    } catch (error: OutOfMemoryError) {
                        throw error
                    } catch (_: Exception) {
                        null
                    }
                }
                .toList()
        } finally {
            flushProgressNormalization(pendingProgress)
        }
    }

    private fun listBooksFromIndex(): List<MangaBook> {
        val rootPath = runCatching { libraryDirectory.canonicalPath }.getOrDefault(libraryDirectory.absolutePath)
        val indexed = libraryIndexDirectory.listFiles().orEmpty()
            .filter { it.isFile && it.extension == "properties" }
            .mapNotNull { readBookIndexFile(it, loadPages = false) }
            // Manga Hero: see listCachedBooks — referenced books live outside the
            // internal library directory and are valid library members.
            .sortedByDescending { it.modified }
        migrateNameKeyedPreferences(
            indexed.map { File(it.identityPath) }
                .filter { it.isFile && it.extension.equals("cbz", ignoreCase = true) }
        )
        val pendingProgress = LinkedHashMap<String, Int>()
        try {
            return indexed.mapNotNull { metadata ->
                try {
                    val file = File(metadata.identityPath)
                    buildBook(file, metadata, pendingProgress, sourceMissing = !file.exists())
                } catch (error: OutOfMemoryError) {
                    throw error
                } catch (_: Exception) {
                    null
                }
            }
        } finally {
            flushProgressNormalization(pendingProgress)
        }
    }

    private fun bookIdentityPath(file: File): String =
        runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)

    private fun bookIndexFile(file: File): File =
        File(libraryIndexDirectory, "${digestHex(bookIdentityPath(file))}.properties")

    private fun readBookIndex(file: File, loadPages: Boolean = true): BookMetadataIndex? {
        val metadata = if (roomReady()) {
            libraryDao.book(bookIdentityPath(file))?.toMetadata(loadPages)
        } else {
            readBookIndexFile(bookIndexFile(file), loadPages)
        } ?: return null
        return metadata.takeIf {
            it.identityPath == bookIdentityPath(file) &&
                it.size == file.length() && it.modified == file.lastModified()
        }
    }

    /** Page names for one book, from its current saved index (or the archive if the index is stale). */
    private fun pageEntriesFor(file: File): List<String> {
        val key = PageEntriesCacheKey.forFile(file)
        pageEntriesCache.get(key)?.let { return it }
        val indexedPages = synchronized(bookIndexLock) { readBookIndex(file)?.pageEntries }
        val pages = indexedPages ?: readBookMetadataFromArchive(file).also { metadata ->
            synchronized(bookIndexLock) { writeBookIndex(metadata) }
        }.pageEntries
        if (key == PageEntriesCacheKey.forFile(file)) pageEntriesCache.put(key, pages)
        return pages
    }

    private fun invalidatePageEntriesCache(file: File) = pageEntriesCache.invalidate(file)

    internal fun pageEntriesCacheSizeBytesForTesting(): Int = pageEntriesCache.sizeBytes()

    /** loadPages=false keeps only the page count so listing the Library never holds every page name. */
    private fun readBookIndexFile(indexFile: File, loadPages: Boolean = true): BookMetadataIndex? = runCatching {
        if (!indexFile.isFile) return null
        val properties = Properties()
        FileInputStream(indexFile).use(properties::load)
        if (properties.getProperty("version") != "1") return null
        val identityPath = properties.getProperty("path") ?: return null
        val size = properties.getProperty("size")?.toLongOrNull() ?: return null
        val modified = properties.getProperty("modified")?.toLongOrNull() ?: return null
        val count = properties.getProperty("page-count")?.toIntOrNull() ?: return null
        if (count !in 1..100_000) return null
        val pages: List<String> = if (loadPages) {
            (0 until count).map { index -> properties.getProperty("page.$index") ?: return null }
        } else {
            LazyPageEntries(count, identityPath) { pageEntriesFor(File(identityPath)) }
        }
        val category = properties.getProperty("category")
            ?.let { runCatching { MangaCategory.valueOf(it) }.getOrNull() } ?: return null
        BookMetadataIndex(
            identityPath = identityPath,
            size = size,
            modified = modified,
            pageEntries = pages,
            baseTitle = properties.getProperty("title") ?: return null,
            baseChapter = properties.getProperty("chapter") ?: return null,
            suggestedCategory = category,
            chapterName = properties.getProperty("chapter-name")?.takeIf(String::isNotEmpty),
            chapterNumber = properties.getProperty("chapter-number")?.takeIf(String::isNotEmpty),
            categoryMetadataVersion = properties.getProperty("category-metadata-version")?.toIntOrNull() ?: 0
        )
    }.getOrNull()

    private fun writeBookIndex(metadata: BookMetadataIndex) {
        runCatching { writeBookIndexOrThrow(metadata) }
    }

    /** Strict variant used before source deletion; a missing index must leave the source untouched. */
    private fun writeBookIndexOrThrow(metadata: BookMetadataIndex) {
        if (roomReady()) {
            // The database row is the durable index commit the import pipeline checks
            // for before it may delete a source file (same role as the fsynced file).
            libraryDao.upsertBook(metadata.toRow())
            invalidatePageEntriesCache(File(metadata.identityPath))
            currentLibrarySummaryIsTrusted = false
            return
        }
        if (!libraryIndexDirectory.exists() && !libraryIndexDirectory.mkdirs()) {
            throw IllegalStateException("Could not create the Library metadata folder.")
        }
        val indexFile = File(libraryIndexDirectory, "${digestHex(metadata.identityPath)}.properties")
        val temporary = File(libraryIndexDirectory, "${indexFile.name}.tmp")
        val properties = Properties().apply {
            setProperty("version", "1")
            setProperty("path", metadata.identityPath)
            setProperty("size", metadata.size.toString())
            setProperty("modified", metadata.modified.toString())
            setProperty("page-count", metadata.pageEntries.size.toString())
            metadata.pageEntries.forEachIndexed { index, entry -> setProperty("page.$index", entry) }
            setProperty("title", metadata.baseTitle)
            setProperty("chapter", metadata.baseChapter)
            setProperty("category", metadata.suggestedCategory.name)
            setProperty("chapter-name", metadata.chapterName.orEmpty())
            setProperty("chapter-number", metadata.chapterNumber.orEmpty())
            setProperty("category-metadata-version", metadata.categoryMetadataVersion.toString())
        }
        try {
            FileOutputStream(temporary).use { output ->
                properties.store(output, null)
                output.fd.sync()
            }
            if (indexFile.exists() && !indexFile.delete()) {
                throw IllegalStateException("Could not replace Library metadata.")
            }
            if (!temporary.renameTo(indexFile)) {
                temporary.copyTo(indexFile, overwrite = false)
                FileOutputStream(indexFile, true).use { output -> output.fd.sync() }
                check(temporary.delete() || !temporary.exists()) { "Could not finalize Library metadata." }
            }
            check(indexFile.isFile && indexFile.length() > 0L) { "Could not commit Library metadata." }
            invalidatePageEntriesCache(File(metadata.identityPath))
            currentLibrarySummaryIsTrusted = false
        } catch (error: Exception) {
            temporary.delete()
            throw error
        }
    }

    private fun readBookMetadataFromArchive(file: File, displayName: String = file.name): BookMetadataIndex {
        val pages: List<String>
        var comicInfo: ByteArray? = null
        ZipFile(file).use { zip ->
            // Same untrusted-archive entry cap as the seekable reader (1.8.0): beyond
            // this the archive is treated as hostile/broken and yields no pages.
            pages = if (zip.size() > MAX_ARCHIVE_ENTRIES) emptyList() else zip.entries().asSequence()
                .filter { !it.isDirectory && ComicArchiveImporter.isImage(it.name) }
                .map { it.name }
                .sortedBy(ComicArchiveImporter::naturalSortKey)
                .toList()
            val metadataEntry = zip.entries().asSequence().firstOrNull {
                !it.isDirectory && it.name.substringAfterLast('/').equals("ComicInfo.xml", true)
            }
            if (metadataEntry != null && metadataEntry.size <= 512 * 1024) {
                comicInfo = runCatching {
                    zip.getInputStream(metadataEntry).use { stream -> stream.readBytes() }
                }.getOrNull()
            }
        }
        return buildBookMetadata(bookIdentityPath(file), file.length(), file.lastModified(), pages, comicInfo, displayName)
    }

    /** Metadata for a SAF document read through its seekable channel (Method 1). */
    private fun readBookMetadataFromReader(
        reader: SeekableCbzReader,
        identityFile: File,
        displayName: String = identityFile.name
    ): BookMetadataIndex {
        val pages = reader.entries.asSequence()
            .filter { !it.name.endsWith('/') && ComicArchiveImporter.isImage(it.name) }
            .map { it.name }
            .sortedBy(ComicArchiveImporter::naturalSortKey)
            .toList()
        val comicInfoEntry = reader.entries.firstOrNull {
            !it.name.endsWith('/') && it.name.substringAfterLast('/').equals("ComicInfo.xml", true)
        }
        val comicInfo = comicInfoEntry?.takeIf { it.size <= 512 * 1024 }
            ?.let { reader.readEntry(it, 512 * 1024) }
        return buildBookMetadata(
            bookIdentityPath(identityFile), identityFile.length(), identityFile.lastModified(),
            pages, comicInfo, displayName
        )
    }

    private fun buildBookMetadata(
        identityPath: String,
        size: Long,
        modified: Long,
        pages: List<String>,
        comicInfo: ByteArray?,
        displayName: String
    ): BookMetadataIndex {
        val displayStem = displayName.substringAfterLast('/').substringBeforeLast('.', displayName).trim()
        var series = ""
        var chapterTitle = ""
        var chapterNumber = ""
        val categoryMetadata = StringBuilder()
        if (comicInfo != null) {
            runCatching {
                comicInfo.inputStream().bufferedReader().use { reader ->
                    val parser = Xml.newPullParser()
                    parser.setInput(reader)
                    var currentTag = ""
                    while (parser.next() != XmlPullParser.END_DOCUMENT) {
                        when (parser.eventType) {
                            XmlPullParser.START_TAG -> currentTag = parser.name
                            XmlPullParser.TEXT -> {
                                val text = parser.text.orEmpty()
                                when (currentTag) {
                                    "Series" -> series += text
                                    "Title" -> {
                                        chapterTitle += text
                                    }
                                    "Number" -> chapterNumber += text
                                    "Genre", "Tags", "Format" -> {
                                        categoryMetadata.append('|').append(text)
                                    }
                                    "Web", "Notes" -> Unit
                                }
                            }
                            XmlPullParser.END_TAG -> currentTag = ""
                        }
                    }
                }
            }
        }
        require(pages.isNotEmpty())
        val filenameChapter = parseMangaFilenameChapter(displayStem)
        val title = series.trim().ifBlank { filenameChapter?.first ?: displayStem.replace('_', ' ').trim() }
        val suggestedCategory = inferMangaCategory(categoryMetadata.toString())
        val chapter = when {
            chapterNumber.isNotBlank() -> "Chapter ${chapterNumber.trim().removeSuffix(".0")}"
            chapterTitle.isNotBlank() -> chapterTitle.trim()
            filenameChapter != null -> filenameChapter.second
            else -> "${displayStem.ifBlank { "Manga" }} (${pages.size} pages)"
        }
        return BookMetadataIndex(
            identityPath = identityPath,
            size = size,
            modified = modified,
            pageEntries = pages,
            baseTitle = title,
            baseChapter = chapter,
            suggestedCategory = suggestedCategory,
            chapterName = chapterTitle.trim().takeIf { it.isNotBlank() },
            chapterNumber = chapterNumber.trim().takeIf { it.isNotBlank() }
        )
    }
    private fun buildBook(
        file: File,
        metadata: BookMetadataIndex,
        pendingProgress: MutableMap<String, Int>? = null,
        sourceMissing: Boolean = false
    ): MangaBook {
        // One digest per book: every per-book preference key below derives from it, and
        // recomputing the SHA-256 (plus canonical path) per key cost ~9x per book per load.
        val bookKey = bookPreferenceKey(file)
        val manualChapter = metaGetString("manual-chapter:$bookKey", null)
        val progressKey = "progress:$bookKey"
        val formatKey = "progress-format:$bookKey"
        val storedProgress = metaGetInt(progressKey, 0)
        val isLegacySliceProgress = metaGetInt(formatKey, 1) < PAGE_PROGRESS_FORMAT
        val pageProgress = (if (isLegacySliceProgress) storedProgress / 3 else storedProgress)
            .coerceIn(0, metadata.pageEntries.size - 1)
        // Write only when something actually changes: one edit()/apply() per book made every
        // Library load rewrite the whole preferences file thousands of times.
        if (isLegacySliceProgress || pageProgress != storedProgress ||
            metaGetInt(formatKey, 1) != PAGE_PROGRESS_FORMAT
        ) {
            if (pendingProgress != null) {
                pendingProgress[bookKey] = pageProgress
            } else {
                dualEdit()
                    .putInt(progressKey, pageProgress)
                    .putInt(formatKey, PAGE_PROGRESS_FORMAT)
                    .apply()
            }
        }
        return MangaBook(
            file = file,
            title = metaGetString("manual-title:$bookKey", null) ?: metadata.baseTitle,
            chapter = manualChapter ?: metadata.baseChapter,
            // Always a lazy list keyed by the book path: never retain the loaded names, and keep
            // MangaBook equality O(1) instead of reading every page name from disk.
            pageEntries = LazyPageEntries(metadata.pageEntries.size, file.absolutePath) { pageEntriesFor(file) },
            lastPageIndex = pageProgress,
            suggestedCategory = metadata.suggestedCategory,
            sourceProvider = metaGetString("source-provider:$bookKey", null),
            sourceMangaFolder = metaGetString("source-manga-folder:$bookKey", null),
            sourceFolderUri = metaGetString("source-folder-uri:$bookKey", null),
            chapterName = if (manualChapter == null) metadata.chapterName else null,
            chapterNumber = if (manualChapter == null) metadata.chapterNumber else null,
            displayTitleOverride = metaGetString("display-title-override:$bookKey", null),
            sourceMissing = sourceMissing
        )
    }

}

data class FolderImportResult(
    val importedFiles: List<File>,
    val scannedCbzCount: Int,
    val failedFiles: Int,
    val pendingSourceCleanup: List<SourceCleanupWarning> = emptyList(),
    val importFailures: List<ImportFailure> = emptyList(),
    /** Source folders deleted after the move emptied them (never the picked root). */
    val removedEmptySourceFolders: Int = 0,
    /** Emptied source folders that could not be deleted; retried next refresh. */
    val failedEmptySourceFolderDeletions: Int = 0,
    /** Empty title folders pruned from the picked library folder during refresh. */
    val removedEmptyLibraryFolders: Int = 0,
    val failedEmptyLibraryFolderDeletions: Int = 0
)

/** Counts from one empty-folder cleanup pass, for the end-of-operation summary. */
data class EmptyFolderCleanupResult(val removed: Int, val failed: Int)

data class ImportFailure(
    val sourceName: String,
    val reason: String,
    val attempt: Int,
    val sourceDeleted: Boolean,
    val deletionError: String?,
    val renameError: String? = null
)

private data class FolderImportAttemptResult(
    val importedFiles: List<File>,
    val failure: ImportFailure?,
    val sourceDeleted: Boolean = false
)

/** One moved source: library files created, and whether the source itself was deleted. */
private data class MoveImportResult(val files: List<File>, val sourceDeleted: Boolean)

class ImportFailureException(val failure: ImportFailure) : IllegalArgumentException(
    "${failure.sourceName}: ${failure.reason}"
)

/** UI-friendly progress emitted while a folder is scanned and new archives are imported. */
data class FolderImportProgress(
    val phase: String,
    val scannedDirectories: Int = 0,
    val discoveredFiles: Int = 0,
    val completedFiles: Int = 0,
    val totalFiles: Int = 0,
    val currentName: String? = null,
    val directoryUri: Uri? = null,
    val directoryPath: String = "",
    val sourceUri: Uri? = null,
    val sourceName: String? = null,
    val file: File? = null
) {
    /** Structured equivalent for callers that prefer type-safe phase handling. */
    val stage: String get() = phase
}

data class SourceCleanupWarning(val uri: Uri, val message: String)

data class FolderImportSource(
    val providerName: String,
    val mangaFolderName: String,
    val folderUri: String,
    val displayPath: String,
    val pendingDocumentUris: List<String> = emptyList()
)



data class InternalCopyStats(val books: Int, val bytes: Long)

data class InternalCopyPurgeResult(val removedBooks: Int, val freedBytes: Long, val remainingBooks: Int)

private data class ScanSnapshotEntry(
    val size: Long?,
    val lastModified: Long?,
    val libraryFiles: List<String>,
    val identityKeys: Set<String>,
    val deleted: Boolean = false
)

private data class FolderChild(
    val uri: Uri,
    val name: String,
    val mimeType: String,
    val isDirectory: Boolean,
    val size: Long?,
    val lastModified: Long?
)
private const val STORAGE_USAGE_CACHE_KEY = "storage-usage-cache-v1"
private const val PENDING_SOURCE_CLEANUP_PREFIX = "pending-source-cleanup:"
private const val IMPORT_FAILURE_PREFIX = "import-failure:"
private const val IMPORT_ORIGINAL_NAME_PREFIX = "import-original-name:"
private const val IMPORT_SOURCE_ALIAS_PREFIX = "import-source-alias:"
private const val IMPORT_FOLDER_URI = "import-folder-uri"
private const val IMPORT_FOLDER_NAME = "import-folder-name"
private const val LIBRARY_FOLDER_URI = "library-folder-uri-v1"
private const val PREF_KEY_MIGRATION_DONE = "pref-key-migration-v1-done"
private const val LIBRARY_FOLDER_NAME = "library-folder-name-v1"
private const val MAX_FOLDER_DOCUMENTS = 100_000
private const val SCAN_SNAPSHOT_SAVE_BATCH = 32
private const val SQLITE_IN_CHUNK = 400
private const val PENDING_EMPTY_SOURCE_FOLDERS_KEY = "pending-empty-source-folders-v1"
private fun bookPreferenceKey(file: File): String {
    val path = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
    return MessageDigest.getInstance("SHA-256").digest(path.toByteArray(Charsets.UTF_8))
        .joinToString("") { byte -> "%02x".format(byte) }
}
private fun progressPreferenceKey(file: File) = "progress:${bookPreferenceKey(file)}"
private fun progressFormatPreferenceKey(file: File) = "progress-format:${bookPreferenceKey(file)}"
private fun historyPreferenceKey(file: File) = "history:${bookPreferenceKey(file)}"
private fun sourceProviderPreferenceKey(file: File) = "source-provider:${bookPreferenceKey(file)}"
private fun sourceMangaFolderPreferenceKey(file: File) = "source-manga-folder:${bookPreferenceKey(file)}"
private fun sourceFolderUriPreferenceKey(file: File) = "source-folder-uri:${bookPreferenceKey(file)}"
private fun manualTitlePreferenceKey(file: File) = "manual-title:${bookPreferenceKey(file)}"
private fun displayTitleOverridePreferenceKey(file: File) = "display-title-override:${bookPreferenceKey(file)}"
private fun manualChapterPreferenceKey(file: File) = "manual-chapter:${bookPreferenceKey(file)}"
private fun pendingSourceCleanupPreferenceKey(uri: Uri) = PENDING_SOURCE_CLEANUP_PREFIX + uri.toString()
private const val LAST_LIBRARY_DELETE_UNDO_KEY = "last-library-delete-undo-v1"
private const val DELETE_STORES_CLEANED_KEY = "permanent-delete-stores-cleaned-v1"
private fun titleProgressFileKey(identity: String) = "title-progress-file:$identity"
private fun titleProgressSizeKey(identity: String) = "title-progress-size:$identity"
private fun titleProgressModifiedKey(identity: String) = "title-progress-modified:$identity"
private fun titleProgressChapterKey(identity: String) = "title-progress-chapter:$identity"
private fun titleProgressPageKey(identity: String) = "title-progress-page:$identity"
private fun titleProgressSliceKey(identity: String) = "title-progress-slice:$identity"
private fun titleProgressResetKey(identity: String) = "title-progress-reset:$identity"

data class TitleReadingProgress(
    val book: MangaBook,
    val pageIndex: Int,
    val sliceIndex: Int
)

data class MangaBook(
    val file: File,
    val title: String,
    val chapter: String,
    val pageEntries: List<String>,
    val lastPageIndex: Int,
    val suggestedCategory: MangaCategory = MangaCategory.NoCategory,
    val sourceProvider: String? = null,
    val sourceMangaFolder: String? = null,
    val sourceFolderUri: String? = null,
    val chapterName: String? = null,
    val chapterNumber: String? = null,
    val displayTitleOverride: String? = null,
    /** True when the index knows this book but its CBZ file is gone from its location. */
    val sourceMissing: Boolean = false
) {
    val pageCount: Int get() = pageEntries.size

    /** Safe lookup that never throws if the saved page list is stale or unreadable. */
    fun pageEntryOrNull(index: Int): String? =
        if (index < 0 || index >= pageCount) null else runCatching { pageEntries[index] }.getOrNull()
    val displayTitle: String get() = displayTitleOverride?.takeIf { it.isNotBlank() } ?: sourceMangaFolder?.takeIf { it.isNotBlank() } ?: title
    val pageProgress: Float get() = if (pageCount == 0) 0f else (lastPageIndex + 1f) / pageCount
}

data class DeleteOutcome(
    val deletedFiles: Int,
    val failedFiles: Int,
    /** Title folders deleted after this removal emptied them. */
    val removedEmptyFolders: Int = 0,
    /** Emptied title folders that could not be deleted; pruned on next refresh. */
    val failedEmptyFolderDeletions: Int = 0
)

typealias LibraryDeleteResult = DeleteOutcome

private fun ensureImportNotInterrupted() {
    if (Thread.currentThread().isInterrupted) throw CancellationException("CBZ check cancelled")
}

private class InterruptibleImportStream(input: InputStream) : FilterInputStream(input) {
    override fun read(): Int { ensureImportNotInterrupted(); return super.read() }
    override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
        ensureImportNotInterrupted()
        return `in`.read(bytes, offset, length)
    }
}

/** Usage is separated so "clear cache" can never imply clearing Library/user data. */
data class MangaStorageUsage(
    val libraryCopiesBytes: Long,
    val thumbnailCacheBytes: Long,
    val derivedDataBytes: Long
)
