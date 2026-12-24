package com.ishar.mangahero.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import kotlinx.coroutines.CancellationException

/** Handles CBZ archives directly and ZIP files that contain a CBZ. Never extracts untrusted paths. */
object ComicArchiveImporter {
    private const val MAX_ARCHIVE_BYTES = 200L * 1024 * 1024
    private const val MAX_ENTRY_BYTES = 80L * 1024 * 1024
    private const val MAX_TOTAL_UNCOMPRESSED = 300L * 1024 * 1024
    private const val MAX_ENTRIES = 12_000


    /** Inspect central-directory identity and limits without opening image payloads. */
    internal fun isDirectCbz(file: File): Boolean {
        var entryCount = 0
        var totalUncompressed = 0L
        var pageCount = 0
        var hasNestedArchive = false
        ZipFile(file).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                if (Thread.currentThread().isInterrupted) throw CancellationException("CBZ check cancelled")
                val entry = entries.nextElement()
                entryCount++
                require(entryCount <= MAX_ENTRIES) { "Archive contains too many files." }
                if (entry.isDirectory) continue
                val size = entry.size
                require(size in 0..MAX_ENTRY_BYTES) { "An archive entry is too large or unreadable." }
                totalUncompressed += size
                require(totalUncompressed <= MAX_TOTAL_UNCOMPRESSED) { "The expanded archive is too large to import safely." }
                if (entry.name.endsWith(".cbz", ignoreCase = true)) hasNestedArchive = true
                if (isImage(entry.name)) pageCount++
            }
        }
        if (hasNestedArchive) return false
        require(pageCount > 0) { "Choose a CBZ manga archive or a ZIP file containing one." }
        return true
    }


    /** Compatibility helper for callers that expect one result; multi-chapter wrappers should use [importAll]. */
    fun import(input: InputStream, sourceName: String, libraryDirectory: File): File =
        importAll(input, sourceName, libraryDirectory).first()

    /** Imports a CBZ as one chapter or every readable CBZ nested in a ZIP as separate chapters. */
    fun importAll(input: InputStream, sourceName: String, libraryDirectory: File): List<File> {
        if (!libraryDirectory.exists() && !libraryDirectory.mkdirs()) {
            throw IllegalStateException("Could not create the library folder.")
        }
        // Stream the archive to a spool file first: the previous implementation
        // held the whole archive (up to the 200 MB cap) in the heap, which could
        // OOM a large import. All limits below are unchanged; only the storage
        // medium moved from RAM to disk.
        val spool = File.createTempFile("manga-import-spool-", ".tmp", libraryDirectory)
        try {
            spool.outputStream().buffered().use { out ->
                input.use { source ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) break
                        total += read
                        require(total <= MAX_ARCHIVE_BYTES) { "Archive exceeds the 200 MB import limit." }
                        out.write(buffer, 0, read)
                    }
                }
            }
        } catch (error: Exception) {
            spool.delete()
            throw error
        }

        val pending = mutableListOf<Pair<File, String>>()
        val committed = mutableListOf<File>()
        try {
            var hasDirectImages = false
            var nestedArchiveCount = 0
            var invalidNestedArchiveCount = 0
            var totalUncompressed = 0L
            var entryCount = 0
            ZipInputStream(spool.inputStream().buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    entryCount++
                    require(entryCount <= MAX_ENTRIES) { "Archive contains too many files." }
                    if (entry.isDirectory) {
                        zip.closeEntry()
                        continue
                    }

                    val nested = entry.name.endsWith(".cbz", ignoreCase = true)
                    if (nested) nestedArchiveCount++
                    val isDirectImage = isImage(entry.name)
                    val temporary = if (nested) File.createTempFile("manga-import-", ".tmp", libraryDirectory) else null
                    val output = temporary?.outputStream()?.buffered()
                    var entryBytes = 0L
                    try {
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = zip.read(buffer)
                            if (read < 0) break
                            entryBytes += read
                            totalUncompressed += read
                            require(entryBytes <= MAX_ENTRY_BYTES) { "An archive entry is too large to import safely." }
                            require(totalUncompressed <= MAX_TOTAL_UNCOMPRESSED) { "The expanded archive is too large to import safely." }
                            output?.write(buffer, 0, read)
                        }
                    } finally {
                        output?.close()
                    }

                    if (nested && temporary != null) {
                        if (runCatching { pageEntries(temporary).isNotEmpty() }.getOrDefault(false)) {
                            pending += temporary to nestedSourceName(entry.name, sourceName)
                        } else {
                            invalidNestedArchiveCount++
                            temporary.delete()
                        }
                    } else if (isDirectImage) {
                        hasDirectImages = true
                    }
                    zip.closeEntry()
                }
            }

            require(invalidNestedArchiveCount == 0) { "The ZIP contains an unreadable CBZ chapter." }
            require(!hasDirectImages || nestedArchiveCount == 0) {
                "This archive mixes loose pages and CBZ chapters. Import its chapters separately to avoid omitting pages."
            }
            if (pending.isEmpty() && hasDirectImages && nestedArchiveCount == 0) {
                // The spool file IS the chapter archive; it is renamed on commit.
                pending += spool to sourceName
            }
            require(pending.isNotEmpty()) { "Choose a CBZ manga archive or a ZIP file containing one." }

            val result = pending.map { (temporary, chapterName) ->
                val destination = uniqueDestination(chapterName, libraryDirectory)
                if (!temporary.renameTo(destination)) {
                    temporary.copyTo(destination, overwrite = false)
                    temporary.delete()
                }
                committed += destination
                destination
            }
            // In the nested-chapters case the spool was only a scan source.
            if (pending.none { it.first == spool }) spool.delete()
            return result
        } catch (error: Exception) {
            pending.forEach { (temporary, _) -> temporary.delete() }
            committed.forEach { it.delete() }
            if (pending.none { it.first == spool }) spool.delete()
            throw error
        }
    }

    /** Exposed for tests and the library scanner; page paths are sorted in natural numeric order. */
    fun pageEntries(archiveBytes: ByteArray): List<String> {
        val names = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(archiveBytes)).use { zip ->
            var count = 0
            while (true) {
                val entry = zip.nextEntry ?: break
                count++
                require(count <= MAX_ENTRIES) { "Archive contains too many files." }
                if (!entry.isDirectory && isImage(entry.name)) names += entry.name
                zip.closeEntry()
            }
        }
        return names.sortedBy(::naturalSortKey)
    }

    private fun pageEntries(archiveFile: File): List<String> {
        val names = mutableListOf<String>()
        ZipFile(archiveFile).use { zip ->
            val entries = zip.entries()
            var count = 0
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                count++
                require(count <= MAX_ENTRIES) { "Archive contains too many files." }
                if (!entry.isDirectory && isImage(entry.name)) names += entry.name
            }
        }
        return names.sortedBy(::naturalSortKey)
    }

    private fun uniqueDestination(sourceName: String, libraryDirectory: File): File {
        val base = safeFileStem(sourceName)
        var destination = File(libraryDirectory, "$base.cbz")
        var suffix = 2
        while (destination.exists()) {
            destination = File(libraryDirectory, "$base ($suffix).cbz")
            suffix++
        }
        return destination
    }

    private fun nestedSourceName(entryName: String, wrapperName: String): String {
        val chapterName = entryName.substringAfterLast('/')
        val chapterStem = chapterName.substringBeforeLast('.', chapterName).trim()
        val standaloneChapter = Regex(
            "^(?:(?:chapter|ch\\.?|episode|ep\\.?|vol(?:ume)?\\.?)[\\s._-]*)?[0-9]{1,4}(?:[.-][0-9]+)?$",
            RegexOption.IGNORE_CASE
        ).matches(chapterStem)
        if (!standaloneChapter) return chapterName
        val wrapperTitle = safeFileStem(wrapperName)
        return "$wrapperTitle - $chapterName"
    }

    internal fun isImage(name: String): Boolean = when (name.substringAfterLast('.', "").lowercase()) {
        "jpg", "jpeg", "png", "webp", "gif", "bmp" -> true
        else -> false
    }

    internal fun naturalSortKey(value: String): String =
        value.lowercase().replace(Regex("\\d+")) { it.value.padStart(12, '0') }

    private fun safeFileStem(sourceName: String): String {
        val stem = sourceName.substringAfterLast('/').substringBeforeLast('.', sourceName)
            .trim()
            .replace(Regex("[^\\p{L}\\p{N} _-]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(70)
        return stem.ifBlank { "Manga" }
    }

}

data class PageBandBounds(val top: Int, val bottom: Int)

/** Reflows tall portrait pages into the band count that best fills the landscape reader frame. */
object MangaReflowLayout {
    /** A page counts as tall when it is portrait at all (height > width, compared
     *  strictly so square pages stay whole): in the landscape reader ANY portrait
     *  page shown whole is too small to read, so it is banded. This was 1.2 until
     *  1.8.3 — pages between 1.0 and 1.2 (ordinary manga pages, e.g. ratio 1.11)
     *  slipped under the gate and rendered as one small page (field report
     *  2026-12-08). */
    const val MIN_TALL_PAGE_RATIO = 1.0f

    /** Clamp for the legacy single-composite planner (whole-page fallback only).
     *  The paged reader's rule — at most 3 bands PER SCREEN, never just 1 — lives
     *  in screenBandGroups/screenPlans below; this is NOT a per-page cap. */
    const val MAX_BANDS = 3

    fun isTallPortrait(width: Int, height: Int): Boolean {
        require(width > 0 && height > 0) { "Image dimensions must be positive." }
        return height.toFloat() / width > MIN_TALL_PAGE_RATIO
    }

    /** Choose the integer band count with the greatest area visible under ContentScale.Fit. */
    fun bandCount(width: Int, height: Int, targetAspectRatio: Float): Int {
        require(width > 0 && height > 0) { "Image dimensions must be positive." }
        require(targetAspectRatio.isFinite() && targetAspectRatio > 0f) { "Target aspect ratio must be positive." }
        if (!isTallPortrait(width, height)) return 1

        fun compositeAspect(count: Int): Double =
            width.toDouble() * count / ((height.toDouble() / count).toInt() + if (height % count == 0) 0 else 1)

        var low = 2
        var high = height
        while (low < high) {
            val middle = low + (high - low) / 2
            if (compositeAspect(middle) >= targetAspectRatio) high = middle else low = middle + 1
        }
        val candidates = listOf(low, (low - 1).coerceAtLeast(2)).distinct()
        val best = candidates.maxBy { count ->
            val aspect = compositeAspect(count)
            minOf(aspect / targetAspectRatio, targetAspectRatio / aspect)
        }
        // This single-composite planner now serves only whole-page fallbacks; the
        // paged reader plans screens via screenBandGroups/screenPlans instead
        // (Ishar's rule is per SCREEN, not per page — corrected 2026-12-07 evening).
        return best.coerceAtMost(MAX_BANDS)
    }

    /** Contiguous, near-equal horizontal bands that cover every source row exactly once. */
    fun bands(height: Int, count: Int): List<PageBandBounds> {
        require(height > 0) { "Image height must be positive." }
        require(count in 1..height) { "Band count must be between one and the image height." }
        return List(count) { index ->
            PageBandBounds(
                top = (index * height) / count,
                bottom = ((index + 1) * height) / count
            )
        }
    }

    /**
     * Ishar's on-screen rule (2026-12-07, corrected): a screen shows at most 3 bands
     * and never just 1, so [totalBands] bands are split into balanced groups of 2–3
     * (10 → 3,3,2,2; 7 → 3,2,2; 4 → 2,2). The page itself may need any number of
     * bands; only the per-screen grouping is bounded.
     */
    fun screenBandGroups(totalBands: Int): List<Int> {
        require(totalBands >= 1) { "Band count must be positive." }
        if (totalBands == 1) return listOf(1)
        val screens = (totalBands + 2) / 3
        val base = totalBands / screens
        val extra = totalBands % screens
        return List(screens) { index -> if (index < extra) base + 1 else base }
    }

    /** How many bands a page is cut into for paged screens: bands are sized so
     *  three side by side exactly fill the viewport (band height =
     *  pageWidth * 3 / viewportAspect). Shared by the phone and TV planners so
     *  the rule cannot drift between them. */
    fun screenBandCount(pageWidth: Int, pageHeight: Int, viewportWidth: Int, viewportHeight: Int): Int {
        require(pageWidth > 0 && pageHeight > 0 && viewportWidth > 0 && viewportHeight > 0) {
            "Page and viewport dimensions must be positive."
        }
        val bandTargetHeight = pageWidth * 3.0 * viewportHeight / viewportWidth
        return kotlin.math.ceil(pageHeight / bandTargetHeight).toInt().coerceIn(1, pageHeight)
    }

    /** One plan per screen: the page's [totalBands] near-equal bands, grouped by
     *  [screenBandGroups]. Each plan holds only its screen's contiguous bands. */
    fun screenPlans(pageWidth: Int, pageHeight: Int, totalBands: Int): List<AdaptivePagePlan> {
        val all = bands(pageHeight, totalBands)
        var offset = 0
        return screenBandGroups(totalBands).map { count ->
            val slices = all.subList(offset, offset + count).map { PageSlice(it.top, it.bottom) }
            offset += count
            AdaptivePagePlan(pageWidth, pageHeight, false, slices)
        }
    }
}
