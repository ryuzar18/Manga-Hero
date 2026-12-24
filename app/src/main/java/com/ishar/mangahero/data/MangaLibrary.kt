package com.ishar.mangahero.data

import java.util.Locale
import java.math.BigDecimal
import java.math.BigInteger
import java.util.PriorityQueue

enum class MangaCategory(val displayName: String) {
    Manga("Manga"),
    Doujin("Doujin"),
    Manhwa("Manhwa"),
    Pornhwa("Pornhwa"),
    Hentai("Hentai"),
    Adult("Adult"),
    Ecchi("Ecchi"),
    EighteenPlus("18+"),
    R18("R18"),
    NoCategory("No category");

    val isNsfw: Boolean get() = isNsfwCategoryName(displayName)
}

/** Categories available for user-facing category controls. Legacy values remain readable internally. */
val ACTIVE_MANGA_CATEGORIES = listOf(
    MangaCategory.Manga,
    MangaCategory.Manhwa,
    MangaCategory.Doujin,
    MangaCategory.Pornhwa
)

/** Categories shown in Library; No category is discoverable but never assignable. */
val LIBRARY_MANGA_CATEGORIES = ACTIVE_MANGA_CATEGORIES + MangaCategory.NoCategory

private val NSFW_CATEGORY_NAMES = setOf("doujin", "pornhwa", "hentai", "adult", "ecchi", "18+", "r18")

/** Exact category-name matching only; title, provider, filename and chapter text are never inspected. */
fun isNsfwCategoryName(categoryName: String): Boolean =
    categoryName.trim().lowercase(Locale.ROOT) in NSFW_CATEGORY_NAMES

enum class MangaSeriesSort(val displayName: String) {
    NewestImport("Newest import first"),
    OldestImport("Oldest import first"),
    TitleAscending("Title A–Z"),
    TitleDescending("Title Z–A"),
    MostChapters("Most chapters"),
    FewestChapters("Fewest chapters"),
    LastOpened("Last opened")
}

enum class ChapterListSort(val displayName: String) {
    ChapterNumber("Chapter number (ascending)"),
    ChapterNumberDescending("Chapter number (descending)"),
    ImportDate("Import date (newest first)")
}

data class MangaSeries(
    val title: String,
    val chapters: List<MangaBook>,
    val providerName: String? = null,
    val mangaFolderName: String? = null,
    val sourceFolderUri: String? = null,
    /** Every provider represented by this title, including providers with duplicate chapters. */
    val providerNames: List<String> = providerName?.let(::listOf).orEmpty(),
    /** All physical library copies before logical chapter de-duplication. */
    val allChapters: List<MangaBook> = chapters
) {
    // A title is the stable identity now; provider/source metadata is descriptive only.
    val identity: String get() = "title:${title.lowercase(Locale.ROOT)}"
    val normalizedTitleKey: String = title.lowercase(Locale.ROOT)
    val normalizedProviderKey: String = providerNames.joinToString("|").lowercase(Locale.ROOT)
    val newestImportTimestamp: Long = allChapters.maxOfOrNull { it.file.lastModified() } ?: 0L
    val oldestImportTimestamp: Long = allChapters.minOfOrNull { it.file.lastModified() } ?: 0L
    val chapterCount: Int get() = chapters.size
    val pageCount: Int get() = chapters.sumOf { it.pageCount }
}

/** Lowercased haystack with the same fields [matchesMangaSeriesSearch] checks, built
 *  once per series list so a keystroke never rescans every chapter of every title. */
fun mangaSeriesSearchText(series: MangaSeries): String = buildString {
    append(series.title.lowercase(java.util.Locale.ROOT)); append('\n')
    series.providerNames.forEach { append(it.lowercase(java.util.Locale.ROOT)); append('\n') }
    series.allChapters.forEach { book ->
        listOfNotNull(book.sourceMangaFolder, book.sourceProvider, book.chapter, book.chapterName, book.chapterNumber, book.file.nameWithoutExtension)
            .forEach { append(it.lowercase(java.util.Locale.ROOT)); append('\n') }
    }
}

/** Match Home/Library searches against title, every associated provider, and all physical chapter labels/numbers. */
fun matchesMangaSeriesSearch(series: MangaSeries, query: String): Boolean {
    val term = query.trim()
    if (term.isEmpty()) return true
    return series.title.contains(term, ignoreCase = true) ||
        series.providerNames.any { it.contains(term, ignoreCase = true) } ||
        series.allChapters.any { book ->
            listOfNotNull(book.sourceMangaFolder, book.sourceProvider, book.chapter, book.chapterName, book.chapterNumber, book.file.nameWithoutExtension)
                .any { it.contains(term, ignoreCase = true) }
        }
}

fun sortAndFilterMangaSeries(
    series: List<MangaSeries>,
    sort: MangaSeriesSort = MangaSeriesSort.NewestImport,
    lastOpenedAtBySeriesIdentity: Map<String, Long> = emptyMap()
): List<MangaSeries> {
    return when (sort) {
        MangaSeriesSort.NewestImport -> series.sortedWith(
            compareByDescending<MangaSeries> { it.newestImportTimestamp }
                .thenBy { it.normalizedTitleKey }.thenBy { it.normalizedProviderKey }
        )
        MangaSeriesSort.OldestImport -> series.sortedWith(
            compareBy<MangaSeries> { it.oldestImportTimestamp }
                .thenBy { it.normalizedTitleKey }.thenBy { it.normalizedProviderKey }
        )
        MangaSeriesSort.TitleAscending -> series.sortedWith(compareBy<MangaSeries> { it.normalizedTitleKey }.thenBy { it.normalizedProviderKey })
        MangaSeriesSort.TitleDescending -> series.sortedWith(compareByDescending<MangaSeries> { it.normalizedTitleKey }.thenByDescending { it.normalizedProviderKey })
        MangaSeriesSort.MostChapters -> series.sortedWith(compareByDescending<MangaSeries> { it.chapterCount }.thenBy { it.normalizedTitleKey }.thenBy { it.normalizedProviderKey })
        MangaSeriesSort.FewestChapters -> series.sortedWith(compareBy<MangaSeries> { it.chapterCount }.thenBy { it.normalizedTitleKey }.thenBy { it.normalizedProviderKey })
        MangaSeriesSort.LastOpened -> series.sortedWith(
            compareByDescending<MangaSeries> { lastOpenedAtBySeriesIdentity[it.identity] ?: 0L }
                .thenBy { it.normalizedTitleKey }.thenBy { it.normalizedProviderKey }
        )
    }
}

/** Selects a small, newest-first preview without sorting the full library. */
fun recentImportPreview(series: List<MangaSeries>, limit: Int = 5): List<MangaSeries> {
    if (limit <= 0 || series.isEmpty()) return emptyList()
    val newestFirst = compareByDescending<MangaSeries> { it.newestImportTimestamp }
        .thenBy { it.normalizedTitleKey }
        .thenBy { it.normalizedProviderKey }
    val candidates = PriorityQueue<MangaSeries>(limit, newestFirst.reversed())
    series.forEach { candidate ->
        if (candidates.size < limit) {
            candidates.add(candidate)
        } else if (newestFirst.compare(candidate, candidates.peek()) < 0) {
            candidates.poll()
            candidates.add(candidate)
        }
    }
    return candidates.sortedWith(newestFirst)
}

data class RecentChapter(val book: MangaBook, val lastReadAt: Long)

private val CHAPTER_NUMBER = Regex("^(?:(?:chapter|ch\\.?|episode|ep\\.?|vol(?:ume)?\\.?)\\s*)([0-9]+(?:\\.[0-9]+)?)$|^([0-9]+(?:\\.[0-9]+)?)$", RegexOption.IGNORE_CASE)

private fun normalizedChapterNumber(label: String): BigDecimal? =
    CHAPTER_NUMBER.matchEntire(label.trim())?.let { match ->
        (match.groupValues.getOrNull(1)?.takeIf(String::isNotBlank) ?: match.groupValues.getOrNull(2))
    }?.let { runCatching { BigDecimal(it).stripTrailingZeros() }.getOrNull() }

/** The parsed numeric chapter value used by title-detail sorting and safe pruning. */
fun parsedChapterNumber(book: MangaBook): BigDecimal? =
    normalizedChapterNumber(book.chapterNumber?.takeIf(String::isNotBlank) ?: book.chapter)

/** Stable title-detail order: numeric chapters ascend; specials follow numbered chapters. */
fun sortChapterList(books: List<MangaBook>, sort: ChapterListSort = ChapterListSort.ChapterNumber): List<MangaBook> {
    val numericOrder = Comparator<MangaBook> { left, right ->
        val leftNumber = parsedChapterNumber(left)
        val rightNumber = parsedChapterNumber(right)
        when {
            leftNumber == null && rightNumber != null -> 1
            leftNumber != null && rightNumber == null -> -1
            leftNumber != null && rightNumber != null -> leftNumber.compareTo(rightNumber)
            else -> 0
        }
    }.thenBy { ComicArchiveImporter.naturalSortKey(it.chapter) }
        .thenBy { it.file.name.lowercase(Locale.ROOT) }
    val numericDescending = Comparator<MangaBook> { left, right ->
        val leftNumber = parsedChapterNumber(left)
        val rightNumber = parsedChapterNumber(right)
        when {
            leftNumber == null && rightNumber != null -> 1
            leftNumber != null && rightNumber == null -> -1
            leftNumber != null && rightNumber != null -> rightNumber.compareTo(leftNumber)
            else -> 0
        }
    }.thenBy { ComicArchiveImporter.naturalSortKey(it.chapter) }
        .thenBy { it.file.name.lowercase(Locale.ROOT) }
    return when (sort) {
        ChapterListSort.ChapterNumber -> books.sortedWith(numericOrder)
        ChapterListSort.ChapterNumberDescending -> books.sortedWith(numericDescending)
        ChapterListSort.ImportDate -> books.sortedWith(
            compareByDescending<MangaBook> { it.file.lastModified() }
                .then(numericOrder)
        )
    }
}

/** A compact inclusive range of missing whole-number chapters. */
data class MissingChapterRange(val start: BigInteger, val end: BigInteger) {
    fun display(): String = if (start == end) start.toString() else "$start–$end"
}

/**
 * Finds whole numbered chapters absent strictly between the imported numeric
 * minimum and maximum. This deliberately examines every physical copy rather
 * than [MangaSeries.chapters], whose representatives may hide a provider's
 * otherwise-known number. Decimal labels and unparseable labels are specials.
 */
fun missingChapterRanges(books: List<MangaBook>): List<MissingChapterRange> {
    val wholeNumbers = books.mapNotNull { book ->
        normalizedChapterNumber(book.chapterNumber ?: book.chapter)
            ?.takeIf { it.scale() <= 0 }
            ?.toBigIntegerExact()
    }.toSortedSet()
    if (wholeNumbers.size < 2) return emptyList()

    val ranges = mutableListOf<MissingChapterRange>()
    wholeNumbers.zipWithNext().forEach { (previous, next) ->
        if (next > previous + BigInteger.ONE) {
            ranges += MissingChapterRange(previous + BigInteger.ONE, next - BigInteger.ONE)
        }
    }
    return ranges
}

/** Render a bounded, compact notification value without expanding large gaps. */
fun formatMissingChapterRanges(ranges: List<MissingChapterRange>, maxRanges: Int = 12): String {
    if (ranges.isEmpty() || maxRanges <= 0) return ""
    val shown = ranges.take(maxRanges).joinToString(", ") { it.display() }
    return if (ranges.size > maxRanges) "$shown, +${ranges.size - maxRanges} more gaps" else shown
}

/** Groups physical chapters by transitive label/name/normalized-number equivalence. */
fun equivalentMangaBookGroups(books: List<MangaBook>): List<List<MangaBook>> {
    if (books.isEmpty()) return emptyList()
    val parent = IntArray(books.size) { it }
    fun root(index: Int): Int {
        var current = index
        while (parent[current] != current) {
            parent[current] = parent[parent[current]]
            current = parent[current]
        }
        return current
    }
    fun unite(a: Int, b: Int) {
        val x = root(a); val y = root(b)
        if (x != y) parent[maxOf(x, y)] = minOf(x, y)
    }
    val names = mutableMapOf<String, Int>()
    val numbers = mutableMapOf<BigDecimal, Int>()
    books.forEachIndexed { index, book ->
        val name = (book.chapterName ?: book.chapter).lowercase(Locale.ROOT)
        names.putIfAbsent(name, index)?.let { unite(index, it) }
        normalizedChapterNumber(book.chapterNumber ?: book.chapter)?.let { number ->
            numbers.putIfAbsent(number, index)?.let { unite(index, it) }
        }
    }
    return books.indices.groupBy(::root).values.map { indexes -> indexes.map(books::get) }
}

fun groupMangaBooks(books: List<MangaBook>): List<MangaSeries> = books
    .groupBy { book -> (book.displayTitleOverride ?: book.sourceMangaFolder ?: book.title).lowercase(Locale.ROOT) }
    .values
    .map { allChapters ->
        val first = allChapters.first()
        val mangaFolder = allChapters.firstNotNullOfOrNull { it.sourceMangaFolder?.takeIf(String::isNotBlank) }
        val displayTitle = allChapters.firstNotNullOfOrNull { it.displayTitleOverride?.takeIf(String::isNotBlank) }
        val providers = allChapters.mapNotNull { it.sourceProvider?.takeIf(String::isNotBlank) }
            .distinctBy { it.lowercase(Locale.ROOT) }
        val equivalenceGroups = equivalentMangaBookGroups(allChapters)
        // Keep the original logical representative semantics: the first physical
        // chapter in the imported list represents each equivalence class.
        val chapters = equivalenceGroups.map { it.first() }
        MangaSeries(
            title = displayTitle ?: mangaFolder ?: first.title,
            chapters = chapters.sortedWith(
                compareBy<MangaBook>({ ComicArchiveImporter.naturalSortKey(it.chapter) }, { it.file.name.lowercase(Locale.ROOT) })
            ),
            providerName = providers.firstOrNull(),
            mangaFolderName = mangaFolder,
            sourceFolderUri = first.sourceFolderUri,
            providerNames = providers,
            allChapters = allChapters
        )
    }
    .sortedWith(compareBy<MangaSeries>({ it.title.lowercase(Locale.ROOT) }, { it.providerNames.joinToString("|").lowercase(Locale.ROOT) }))



/** Returns the numerically highest chapter with a positive reading-history timestamp. */
fun highestReadChapter(books: List<MangaBook>, timestampsByFileName: Map<String, Long>): MangaBook? =
    books.asSequence()
        .filter { (timestampsByFileName[it.file.name] ?: 0L) > 0L }
        .mapNotNull { book -> normalizedChapterNumber(book.chapterNumber ?: book.chapter)?.let { it to book } }
        .maxWithOrNull(
            compareBy<Pair<BigDecimal, MangaBook>> { it.first }
                .thenBy { it.second.file.name.lowercase(Locale.ROOT) }
        )
        ?.second

/** Derive a shared title and chapter label from common archive filenames when metadata is missing. */
fun parseMangaFilenameChapter(stem: String): Pair<String, String>? {
    val normalizedStem = stem.trim()
    val explicit = Regex(
        "^(.*?)[\\s._-]+(chapter|ch\\.?|episode|ep\\.?|vol(?:ume)?\\.?)[\\s._-]*([\\w.-]+)$",
        RegexOption.IGNORE_CASE
    ).matchEntire(normalizedStem)
    if (explicit != null) {
        val title = explicit.groupValues[1].replace(Regex("[._-]+"), " ").trim()
        if (title.isNotBlank()) {
            val marker = explicit.groupValues[2].lowercase(Locale.ROOT)
            val label = when {
                marker.startsWith("vol") -> "Volume"
                marker.startsWith("ep") || marker == "episode" -> "Episode"
                else -> "Chapter"
            }
            return title to "$label ${explicit.groupValues[3].trimEnd('.', '-', '_')}"
        }
    }

    val numericSuffix = Regex("^(.*?)[\\s._-]+[\\[(]?([0-9]{1,4}(?:\\.[0-9]+)?)[\\])]?$")
        .matchEntire(normalizedStem) ?: return null
    val title = numericSuffix.groupValues[1].replace(Regex("[._-]+"), " ").trim()
    return title.takeIf { it.isNotBlank() }?.let { it to "Chapter ${numericSuffix.groupValues[2]}" }
}

fun inferMangaCategory(explicitCategoryMetadata: String): MangaCategory {
    val categoryNames = explicitCategoryMetadata
        .split(Regex("[|,;\\n\\r]+"))
        .mapTo(mutableSetOf()) { it.trim().lowercase(Locale.ROOT) }
    return when {
        "pornhwa" in categoryNames -> MangaCategory.Pornhwa
        "doujin" in categoryNames -> MangaCategory.Doujin
        "hentai" in categoryNames -> MangaCategory.Hentai
        "adult" in categoryNames -> MangaCategory.Adult
        "ecchi" in categoryNames -> MangaCategory.Ecchi
        "18+" in categoryNames -> MangaCategory.EighteenPlus
        "r18" in categoryNames -> MangaCategory.R18
        "manhwa" in categoryNames -> MangaCategory.Manhwa
        "manga" in categoryNames -> MangaCategory.Manga
        else -> MangaCategory.NoCategory
    }
}

private val MANHWA_LABEL = Regex("(^|[^\\p{L}\\p{N}])manhwa($|[^\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)

/**
 * Infer only the safe, unambiguous Manhwa label from descriptive text. Mature
 * categories remain metadata-driven; unclear titles use Manga as the safe default.
 */
fun inferMangaSeriesCategoryFromClues(series: MangaSeries): MangaCategory {
    val manhwaLabel = MANHWA_LABEL
    val clues = buildList {
        add(series.title)
        series.mangaFolderName?.let(::add)
        series.allChapters.forEach { book ->
            add(book.file.nameWithoutExtension)
            book.sourceMangaFolder?.let(::add)
        }
    }
    return if (clues.any(manhwaLabel::containsMatchIn)) MangaCategory.Manhwa else MangaCategory.Manga
}
