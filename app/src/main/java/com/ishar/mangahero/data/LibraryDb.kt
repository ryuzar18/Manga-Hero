package com.ishar.mangahero.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import java.util.concurrent.Executors

/**
 * Room storage adopted in 1.8.0 (from the open-source reader research: every large
 * reader keeps library metadata in SQLite, never in a giant preferences file).
 *
 * - [BookRow] replaces the per-book `.properties` index files.
 * - [MetaRow] replaces the per-book scalar families that used to live in the
 *   "manga-reader" SharedPreferences (progress, history, title pointers, categories,
 *   source/manual/display metadata — see [MOVED_META_PREFIXES]). Global settings stay
 *   in SharedPreferences.
 * - [ReferenceRow] replaces the two reference string sets; unregistering a book is
 *   one indexed delete instead of a whole-set rescan per file.
 *
 * The one-time migration from the legacy stores lives in MangaRepository and only
 * flips its done flag after row counts verify; legacy data is left on disk as a
 * backup, exactly like the field's prefs-to-DB migrations.
 */

@Entity(tableName = "books")
internal data class BookRow(
    @PrimaryKey val identityPath: String,
    val size: Long,
    val modified: Long,
    val pageCount: Int,
    /** Page entry names joined with \u0001 (the scan snapshot's separator convention). */
    val pageEntries: String,
    val title: String,
    val chapter: String,
    val category: String,
    val chapterName: String?,
    val chapterNumber: String?,
    val categoryMetadataVersion: Int
)

@Entity(tableName = "meta")
internal data class MetaRow(
    @PrimaryKey val key: String,
    /** 0 = String, 1 = Int, 2 = Long, 3 = Boolean. */
    val type: Int,
    val value: String
)

@Entity(tableName = "reference_sources")
internal data class ReferenceRow(
    @PrimaryKey val identityPath: String,
    val documentUri: String?
)

/** Legacy preference-key prefixes whose values moved into the meta table. */
internal val MOVED_META_PREFIXES = listOf(
    "progress:", "progress-format:", "history:",
    "manual-title:", "manual-chapter:",
    "source-provider:", "source-manga-folder:", "source-folder-uri:",
    "display-title-override:", "category:",
    "title-progress-file:", "title-progress-size:", "title-progress-modified:",
    "title-progress-chapter:", "title-progress-page:", "title-progress-slice:",
    "title-progress-reset:"
)

internal fun isMovedMetaKey(key: String): Boolean = MOVED_META_PREFIXES.any(key::startsWith)

internal sealed interface MetaValue {
    data class S(val v: String) : MetaValue
    data class I(val v: Int) : MetaValue
    data class L(val v: Long) : MetaValue
    data class B(val v: Boolean) : MetaValue
}

internal fun MetaRow.toValue(): MetaValue = when (type) {
    1 -> MetaValue.I(value.toIntOrNull() ?: 0)
    2 -> MetaValue.L(value.toLongOrNull() ?: 0L)
    3 -> MetaValue.B(value == "1")
    else -> MetaValue.S(value)
}

internal fun metaRowOf(key: String, value: MetaValue): MetaRow = when (value) {
    is MetaValue.S -> MetaRow(key, 0, value.v)
    is MetaValue.I -> MetaRow(key, 1, value.v.toString())
    is MetaValue.L -> MetaRow(key, 2, value.v.toString())
    is MetaValue.B -> MetaRow(key, 3, if (value.v) "1" else "0")
}

/** Converts a legacy SharedPreferences value; unsupported types (sets) return null. */
internal fun metaRowOfLegacy(key: String, value: Any): MetaRow? = when (value) {
    is String -> MetaRow(key, 0, value)
    is Int -> MetaRow(key, 1, value.toString())
    is Long -> MetaRow(key, 2, value.toString())
    is Boolean -> MetaRow(key, 3, if (value) "1" else "0")
    else -> null
}

/**
 * [BookRow] without the pageEntries blob: listing/fingerprinting the whole
 * Library must not load every book's page-name list (1.10.6 removal speed).
 * Query projection only — the schema is unchanged.
 */
internal data class BookIndexRow(
    val identityPath: String,
    val size: Long,
    val modified: Long,
    val pageCount: Int,
    val title: String,
    val chapter: String,
    val category: String,
    val chapterName: String?,
    val chapterNumber: String?,
    val categoryMetadataVersion: Int
)

@Dao
internal interface LibraryDao {
    @Query("SELECT * FROM books")
    fun allBooks(): List<BookRow>

    @Query(
        "SELECT identityPath, size, modified, pageCount, title, chapter, category, " +
            "chapterName, chapterNumber, categoryMetadataVersion FROM books"
    )
    fun allBooksLight(): List<BookIndexRow>

    @Query("SELECT * FROM books WHERE identityPath = :id")
    fun book(id: String): BookRow?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertBook(row: BookRow)

    @Query("DELETE FROM books WHERE identityPath = :id")
    fun deleteBook(id: String)

    /** Batch form for title deletion: one statement instead of one transaction per chapter. */
    @Query("DELETE FROM books WHERE identityPath IN (:ids)")
    fun deleteBooks(ids: List<String>)

    @Query("DELETE FROM books")
    fun clearBooks()

    @Query("SELECT COUNT(*) FROM books")
    fun bookCount(): Int

    @Query("SELECT * FROM meta")
    fun allMeta(): List<MetaRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertMeta(row: MetaRow)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertMeta(rows: List<MetaRow>)

    @Query("DELETE FROM meta WHERE key = :key")
    fun deleteMeta(key: String)

    @Query("DELETE FROM meta")
    fun clearMeta()

    @Query("SELECT COUNT(*) FROM meta")
    fun metaCount(): Int

    @Transaction
    fun applyMeta(puts: List<MetaRow>, removes: List<String>) {
        if (puts.isNotEmpty()) upsertMeta(puts)
        removes.forEach { deleteMeta(it) }
    }

    @Query("SELECT * FROM `reference_sources`")
    fun allReferences(): List<ReferenceRow>

    @Query("SELECT * FROM `reference_sources` WHERE identityPath = :id")
    fun reference(id: String): ReferenceRow?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertReference(row: ReferenceRow)

    @Query("DELETE FROM `reference_sources` WHERE identityPath = :id")
    fun deleteReference(id: String)

    @Query("DELETE FROM `reference_sources` WHERE identityPath IN (:ids)")
    fun deleteReferences(ids: List<String>)

    @Query("DELETE FROM `reference_sources`")
    fun clearReferences()

    @Query("SELECT COUNT(*) FROM `reference_sources`")
    fun referenceCount(): Int
}

@Database(
    entities = [BookRow::class, MetaRow::class, ReferenceRow::class],
    version = 1,
    exportSchema = false
)
internal abstract class LibraryDatabase : RoomDatabase() {
    abstract fun dao(): LibraryDao

    companion object {
        @Volatile
        private var instance: LibraryDatabase? = null

        fun get(context: Context): LibraryDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext, LibraryDatabase::class.java, "manga-hero-library.db"
            )
                // The repository's API is synchronous (the role SharedPreferences filled)
                // and its heavy paths already run on IO dispatchers; this flag covers
                // only the small metadata calls that can originate from UI callbacks.
                .allowMainThreadQueries()
                .build()
                .also { instance = it }
        }
    }
}

/**
 * In-memory view of the meta table with SharedPreferences-like semantics: reads are
 * served from memory, writes update memory immediately and persist to Room —
 * synchronously for commit(), queued on a single writer thread for apply()
 * (the same durability contract as SharedPreferences.apply()).
 */
internal class LibraryMetaStore(private val dao: LibraryDao) {
    private val lock = Any()
    private val values = HashMap<String, MetaValue>()

    @Volatile
    private var loaded = false

    private val writer = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "library-meta-writer").apply { isDaemon = true }
    }

    /** Fired after a write lands in memory, mirroring the old prefs change listener. */
    var onChanged: ((String) -> Unit)? = null

    fun ensureLoaded() {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            dao.allMeta().forEach { values[it.key] = it.toValue() }
            loaded = true
        }
    }

    fun isLoaded(): Boolean = loaded

    fun getString(key: String): String? {
        ensureLoaded()
        return synchronized(lock) { (values[key] as? MetaValue.S)?.v }
    }

    fun getInt(key: String, default: Int): Int {
        ensureLoaded()
        return synchronized(lock) { (values[key] as? MetaValue.I)?.v ?: default }
    }

    fun getLong(key: String, default: Long): Long {
        ensureLoaded()
        return synchronized(lock) { (values[key] as? MetaValue.L)?.v ?: default }
    }

    fun getBoolean(key: String, default: Boolean): Boolean {
        ensureLoaded()
        return synchronized(lock) { (values[key] as? MetaValue.B)?.v ?: default }
    }

    fun contains(key: String): Boolean {
        ensureLoaded()
        return synchronized(lock) { values.containsKey(key) }
    }

    fun value(key: String): Any? {
        ensureLoaded()
        return synchronized(lock) {
            when (val stored = values[key]) {
                is MetaValue.S -> stored.v
                is MetaValue.I -> stored.v
                is MetaValue.L -> stored.v
                is MetaValue.B -> stored.v
                null -> null
            }
        }
    }

    fun snapshot(): Map<String, MetaValue> {
        ensureLoaded()
        return synchronized(lock) { HashMap(values) }
    }

    /** Filtered, key-sorted entries without copying the whole meta map (fingerprint path). */
    fun entriesWithPrefixes(prefixes: List<String>): List<Pair<String, MetaValue>> {
        ensureLoaded()
        return synchronized(lock) {
            values.entries.asSequence()
                .filter { (key, _) -> prefixes.any(key::startsWith) }
                .map { (key, value) -> key to value }
                .sortedBy { it.first }
                .toList()
        }
    }

    /** Replaces the whole table (migration / restore) and reseeds the memory view. */
    fun replaceAll(rows: List<MetaRow>) {
        dao.clearMeta()
        if (rows.isNotEmpty()) dao.upsertMeta(rows)
        synchronized(lock) {
            values.clear()
            rows.forEach { values[it.key] = it.toValue() }
            loaded = true
        }
    }

    /** Drops the memory view; the next read reloads from the database. */
    fun invalidate() {
        synchronized(lock) {
            values.clear()
            loaded = false
        }
    }

    /** Waits until every queued apply() write has reached the database. */
    fun flush() {
        runCatching { writer.submit { }.get() }
    }

    fun edit(): Editor = Editor()

    inner class Editor {
        private val puts = LinkedHashMap<String, MetaValue>()
        private val removes = LinkedHashSet<String>()

        fun putString(key: String, value: String?): Editor = apply {
            if (value == null) remove(key) else {
                removes.remove(key)
                puts[key] = MetaValue.S(value)
            }
        }

        fun putInt(key: String, value: Int): Editor = apply {
            removes.remove(key)
            puts[key] = MetaValue.I(value)
        }

        fun putLong(key: String, value: Long): Editor = apply {
            removes.remove(key)
            puts[key] = MetaValue.L(value)
        }

        fun putBoolean(key: String, value: Boolean): Editor = apply {
            removes.remove(key)
            puts[key] = MetaValue.B(value)
        }

        fun remove(key: String): Editor = apply {
            puts.remove(key)
            removes.add(key)
        }

        fun apply() {
            finish(async = true)
        }

        fun commit(): Boolean = finish(async = false)

        private fun finish(async: Boolean): Boolean {
            val putRows = puts.map { (key, value) -> metaRowOf(key, value) }
            val removeKeys = removes.toList()
            val changedKeys = putRows.map { it.key } + removeKeys
            synchronized(lock) {
                ensureLoaded()
                puts.forEach { (key, value) -> values[key] = value }
                removes.forEach { values.remove(it) }
            }
            val persist = {
                runCatching { dao.applyMeta(putRows, removeKeys) }.isSuccess
            }
            val result = if (async) {
                writer.execute { persist() }
                true
            } else {
                persist()
            }
            changedKeys.forEach { key -> onChanged?.invoke(key) }
            return result
        }
    }
}
