package com.ishar.mangahero.ui

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.lifecycle.Lifecycle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.ishar.mangahero.LegacyStartupCleanup
import com.ishar.mangahero.data.ImportFailure
import com.ishar.mangahero.data.FolderImportProgress
import com.ishar.mangahero.data.MangaBook
import com.ishar.mangahero.data.MangaCategory
import com.ishar.mangahero.data.ACTIVE_MANGA_CATEGORIES
import com.ishar.mangahero.data.LIBRARY_MANGA_CATEGORIES
import com.ishar.mangahero.data.ChapterListSort
import com.ishar.mangahero.data.ThemeMode
import com.ishar.mangahero.data.MangaSeries
import com.ishar.mangahero.data.MangaSeriesSort
import com.ishar.mangahero.data.MangaRepository
import com.ishar.mangahero.data.LibrarySummarySnapshot
import com.ishar.mangahero.data.LocalUserFeatures
import com.ishar.mangahero.data.WeeklyReadingSummary
import com.ishar.mangahero.data.TitleReadingProgress
import com.ishar.mangahero.data.mangaSeriesSearchText
import com.ishar.mangahero.data.matchesMangaSeriesSearch
import com.ishar.mangahero.data.RecentChapter
import com.ishar.mangahero.data.formatMissingChapterRanges
import com.ishar.mangahero.data.groupMangaBooks
import com.ishar.mangahero.data.equivalentMangaBookGroups
import com.ishar.mangahero.data.missingChapterRanges
import com.ishar.mangahero.data.parsedChapterNumber
import com.ishar.mangahero.data.sortChapterList
import com.ishar.mangahero.data.sortAndFilterMangaSeries
import com.ishar.mangahero.data.recentImportPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import java.util.Locale

private data class LibraryUiProjection(
    val visibleSeries: List<MangaSeries>,
    val visibleRecentChapters: List<RecentChapter>,
    val lastOpenedAtBySeriesIdentity: Map<String, Long>,
    val continueProgress: TitleReadingProgress?,
    val continueRail: List<Pair<MangaSeries, TitleReadingProgress>> = emptyList(),
    val displayReady: Boolean = false,
    val searchIndex: Map<String, String> = emptyMap()
)

/**
 * Immutable navigation destination snapshot (1.10.1 crash fix).
 *
 * The destination is selected once from live navigation state and the
 * screen renders from this snapshot. In 1.10.0 a transition composed the
 * outgoing and incoming screens together while reading live state, so both
 * copies rendered the new screen and attached the same hoisted lazy state
 * twice, force-closing the app on every navigation. Since 1.10.2 there is
 * no transition machinery at all: exactly one destination composes.
 */
internal sealed interface NavigationDestination {
    val stateKey: String

    data object Tools : NavigationDestination {
        override val stateKey: String = "tools"
    }

    data object MissingChapters : NavigationDestination {
        override val stateKey: String = "missing"
    }

    data object Favorites : NavigationDestination {
        override val stateKey: String = "favorites"
    }

    // 1.11.5: full "See all" page for the homepage Recent imports rail.
    data object RecentImports : NavigationDestination {
        override val stateKey: String = "recent-imports"
    }

    data class Detail(val seriesIdentity: String) : NavigationDestination {
        override val stateKey: String = "detail-$seriesIdentity"
    }

    data class Provider(val providerName: String) : NavigationDestination {
        override val stateKey: String = "provider-$providerName"
    }

    data class Category(val category: MangaCategory) : NavigationDestination {
        override val stateKey: String = "category-${category.name}"
    }

    data class Tab(val tab: HomeTab) : NavigationDestination {
        override val stateKey: String = "tab-${tab.name}"
    }
}

internal fun selectNavigationDestination(
    localToolsOpen: Boolean,
    missingChaptersOpen: Boolean,
    favoritesOpen: Boolean,
    selectedSeriesIdentity: String?,
    selectedProviderName: String?,
    selectedCategory: MangaCategory?,
    selectedTab: HomeTab,
    recentImportsOpen: Boolean = false
): NavigationDestination = when {
    localToolsOpen -> NavigationDestination.Tools
    missingChaptersOpen -> NavigationDestination.MissingChapters
    favoritesOpen -> NavigationDestination.Favorites
    recentImportsOpen -> NavigationDestination.RecentImports
    selectedSeriesIdentity != null -> NavigationDestination.Detail(selectedSeriesIdentity)
    selectedProviderName != null -> NavigationDestination.Provider(selectedProviderName)
    selectedCategory != null -> NavigationDestination.Category(selectedCategory)
    else -> NavigationDestination.Tab(selectedTab)
}

@Composable
internal fun MangaHeroApp(repositoryForTesting: MangaRepository? = null) {
    val context = LocalContext.current
    val repository = remember(context, repositoryForTesting) { repositoryForTesting ?: MangaRepository(context) }
    val localUserFeatures = remember(context) { LocalUserFeatures(context) }
    var hideNsfwCategories by remember(localUserFeatures) { mutableStateOf(localUserFeatures.hideNsfwCategories()) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    // Only the explicit Home Refresh action enqueues a source-folder scan.
    val folderRefreshRequests = remember { Channel<Boolean>(Channel.CONFLATED) }
    var books by remember { mutableStateOf<List<MangaBook>>(emptyList()) }
    var recentChapters by remember { mutableStateOf<List<RecentChapter>>(emptyList()) }
    var seriesGroups by remember { mutableStateOf<List<MangaSeries>>(emptyList()) }
    var importFolderUri by remember { mutableStateOf(repository.savedImportFolderUri()) }
    var importFolderName by remember { mutableStateOf(repository.savedImportFolderName()) }
    var selectedBook by remember { mutableStateOf<MangaBook?>(null) }
    var showFirstReaderGestureHint by remember { mutableStateOf(false) }
    var selectedSeriesId by remember { mutableStateOf<String?>(null) }
    var selectedCategory by remember { mutableStateOf<MangaCategory?>(null) }
    var selectedProviderName by remember { mutableStateOf<String?>(null) }
    var categorySortOption by remember { mutableStateOf(MangaSeriesSort.NewestImport) }
    var categoryUnopenedFilters by remember { mutableStateOf(emptyMap<MangaCategory, Boolean>()) }
    var categoryDisplayMode by remember {
        mutableStateOf(
            (context.getSharedPreferences("manga-home-ui", android.content.Context.MODE_PRIVATE)
                .all["category-display-mode"] as? String)
                ?.let { runCatching { CategoryDisplayMode.valueOf(it) }.getOrNull() }
                ?: CategoryDisplayMode.Grid
        )
    }
    var providerSortOption by remember { mutableStateOf(MangaSeriesSort.NewestImport) }
    // Lazy states are cached per destination identity, so a state attaches
    // to exactly one lazy layout at a time; the cache also preserves scroll
    // position when returning to a destination.
    val lazyListStates = remember { mutableMapOf<String, LazyListState>() }
    val lazyGridStates = remember { mutableMapOf<String, LazyGridState>() }
    fun lazyListState(key: String): LazyListState =
        lazyListStates.getOrPut(key) { LazyListState() }
    fun lazyGridState(key: String): LazyGridState =
        lazyGridStates.getOrPut(key) { LazyGridState() }
    var homeSearchOpen by remember { mutableStateOf(false) }
    var homeSearchQuery by remember { mutableStateOf("") }
    var librarySearchOpen by remember { mutableStateOf(false) }
    var librarySearchQuery by remember { mutableStateOf("") }
    var categoryGridRestoreKey by remember { mutableStateOf<String?>(null) }
    var categoryGridRestoreIndex by remember { mutableIntStateOf(0) }
    var categoryGridRestoreOffset by remember { mutableIntStateOf(0) }
    var categoryGridRestorePending by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf(HomeTab.Home) }
    var readerOriginTab by remember { mutableStateOf(HomeTab.Home) }
    var readerOriginSeriesId by remember { mutableStateOf<String?>(null) }
    var readerSeriesIdentity by remember { mutableStateOf<String?>(null) }
    var readerOriginCategory by remember { mutableStateOf<MangaCategory?>(null) }
    var localToolsOpen by remember { mutableStateOf(false) }
    var missingChaptersOpen by remember { mutableStateOf(false) }
    var favoritesOpen by remember { mutableStateOf(false) }
    var recentImportsOpen by remember { mutableStateOf(false) }
    var readingStep by remember { mutableIntStateOf(0) }
    var readingSlice by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var recentHistoryLoaded by remember { mutableStateOf(false) }
    var libraryLoadError by remember { mutableStateOf<String?>(null) }
    var librarySnapshotGeneration by remember { mutableIntStateOf(0) }
    var isImporting by remember { mutableStateOf(false) }
    var checkingFolder by remember { mutableStateOf(false) }
    var folderStatus by remember { mutableStateOf<String?>(null) }
    var importFailureMessages by remember { mutableStateOf<List<String>>(emptyList()) }
    var lastSuccessfulRefreshAt by remember {
        mutableStateOf((context.getSharedPreferences("manga-home-ui", android.content.Context.MODE_PRIVATE).all["last-successful-refresh"] as? Number)?.toLong() ?: 0L)
    }
    var refreshedTitleIds by remember {
        mutableStateOf((context.getSharedPreferences("manga-home-ui", android.content.Context.MODE_PRIVATE)
            .all["last-refresh-new-titles"] as? Set<*>).orEmpty().filterIsInstance<String>().toSet())
    }
    var isDeleting by remember { mutableStateOf(false) }
    // Manga Hero busy overlay (Ishar's spec): during long operations — importing,
    // deleting, mass category change — the whole UI is disabled behind a full-screen
    // overlay with a live progress count until the work finishes.
    var busyLabel by remember { mutableStateOf<String?>(null) }
    var busyDetail by remember { mutableStateOf<String?>(null) }
    var busyDone by remember { mutableIntStateOf(0) }
    var busyTotal by remember { mutableIntStateOf(0) }
    // Bumped whenever the display-data cache changes outside the projection
    // (category edits), so Library grouping and cards re-read it.
    var displayDataEpoch by remember { mutableIntStateOf(0) }
    val libraryUiProjection by produceState(
        initialValue = LibraryUiProjection(emptyList(), emptyList(), emptyMap(), null),
        seriesGroups, recentChapters, hideNsfwCategories, repository
    ) {
        // Phase 1 (fast): the series list, Continue Reading and the search index are
        // published as soon as they are ready — the screen no longer waits for the
        // per-title display math (the old all-in-one block froze at the end of load).
        val fast = withContext(Dispatchers.Default) {
            val visibleSeries = if (hideNsfwCategories) seriesGroups.filterNot(repository::isNsfwSeries) else seriesGroups
            val visibleChapterPaths = visibleSeries.flatMapTo(mutableSetOf()) { series ->
                series.allChapters.map { it.file.absolutePath }
            }
            val visibleRecent = recentChapters.filter { it.book.file.absolutePath in visibleChapterPaths }
            val timestampsByPath = visibleRecent.associate { it.book.file.absolutePath to it.lastReadAt }
            val lastOpenedAt = visibleSeries.mapNotNull { title ->
                title.allChapters.mapNotNull { timestampsByPath[it.file.absolutePath] }.maxOrNull()
                    ?.let { title.identity to it }
            }.toMap()
            val seriesByFilePath = HashMap<String, MangaSeries>(visibleChapterPaths.size)
            visibleSeries.forEach { title ->
                title.allChapters.forEach { book -> seriesByFilePath[book.file.absolutePath] = title }
            }
            val continueProgress = visibleRecent.firstNotNullOfOrNull { recent ->
                seriesByFilePath[recent.book.file.absolutePath]?.let(repository::titleProgress)
            }
            // 1.10.3 "Lanjut membaca" rail: in-progress titles, most
            // recently read first. visibleRecent is already NSFW-filtered.
            // The featured Last Reading title is excluded (no duplicate);
            // a title finished at its last chapter's last page is excluded.
            val featuredIdentity = continueProgress?.let { progress ->
                seriesByFilePath[progress.book.file.absolutePath]?.identity
            }
            val continueRail = visibleRecent.asSequence()
                .mapNotNull { seriesByFilePath[it.book.file.absolutePath] }
                .distinctBy { it.identity }
                .filter { it.identity != featuredIdentity }
                .mapNotNull { title ->
                    val progress = runCatching { repository.titleProgress(title) }.getOrNull()
                        ?: return@mapNotNull null
                    val lastChapter = sortChapterList(title.chapters, ChapterListSort.ChapterNumber).lastOrNull()
                    val finished = lastChapter != null &&
                        progress.book.file.absolutePath == lastChapter.file.absolutePath &&
                        progress.pageIndex >= (progress.book.pageCount - 1).coerceAtLeast(0)
                    if (finished) null else title to progress
                }
                .take(12)
                .toList()
            val searchIndex = seriesGroups.associate { title -> title.identity to mangaSeriesSearchText(title) }
            LibraryUiProjection(visibleSeries, visibleRecent, lastOpenedAt, continueProgress, continueRail = continueRail, searchIndex = searchIndex)
        }
        value = fast
        // Phase 2: per-series display data. Each title carries its own input key, so
        // only titles whose own inputs changed are recomputed — reading or
        // re-categorising one title no longer invalidates the whole library.
        withContext(Dispatchers.Default) {
            val stored = withContext(Dispatchers.IO) { repository.loadSeriesDisplayCacheV2() }
            val allTimestamps = recentChapters.associate { it.book.file.absolutePath to it.lastReadAt }
            val displayData = HashMap<String, com.ishar.mangahero.data.SeriesDisplayData>(seriesGroups.size)
            var changed = false
            seriesGroups.forEach { title ->
                val key = repository.seriesDisplayInputKey(title)
                val hit = stored[title.identity]
                if (hit != null && hit.first == key) {
                    displayData[title.identity] = hit.second
                } else {
                    val lastRead = title.allChapters
                        .mapNotNull { allTimestamps[it.file.absolutePath] }.maxOrNull()
                    val data = repository.computeSeriesDisplayData(title, lastRead)
                    displayData[title.identity] = data
                    stored[title.identity] = key to data
                    changed = true
                }
            }
            val identities = seriesGroups.mapTo(HashSet()) { it.identity }
            if (stored.keys.retainAll(identities)) changed = true
            if (changed) withContext(Dispatchers.IO) { repository.saveSeriesDisplayCacheV2(stored) }
            repository.setDisplayDataCache(displayData)
        }
        value = fast.copy(displayReady = true)
    }
    val visibleSeriesGroups = libraryUiProjection.visibleSeries
    val visibleRecentChapters = libraryUiProjection.visibleRecentChapters
    val lastOpenedAtBySeriesIdentity = libraryUiProjection.lastOpenedAtBySeriesIdentity
    fun refreshRecentChapterForSeries(series: MangaSeries?) {
        series ?: return
        val seriesPaths = series.allChapters.mapTo(mutableSetOf()) { it.file.absolutePath }
        val latest = repository.recentChaptersForSeries(listOf(series)).singleOrNull()
        val retained = recentChapters.filterNot { it.book.file.absolutePath in seriesPaths }
        recentChapters = (retained + listOfNotNull(latest)).sortedWith(
            compareByDescending<RecentChapter> { it.lastReadAt }
                .thenBy { it.book.title.lowercase(Locale.ROOT) }
        )
    }
    val homeContinueProgress = libraryUiProjection.continueProgress
    suspend fun readLibrarySnapshot(
        cached: Boolean,
        includeRecentHistory: Boolean = true
    ): Triple<List<MangaBook>, List<RecentChapter>, List<MangaSeries>> = withContext(Dispatchers.IO) {
        val snapshot = if (cached) repository.cachedLibrarySnapshot() else repository.freshLibrarySnapshot()
        val recent = if (includeRecentHistory) repository.recentChaptersForSeries(snapshot.series) else emptyList()
        Triple(snapshot.books, recent, snapshot.series)
    }
    fun applyLibrarySnapshot(
        loaded: Triple<List<MangaBook>, List<RecentChapter>, List<MangaSeries>>,
        hasRecentHistory: Boolean = true
    ) {
        books = loaded.first
        recentChapters = loaded.second
        seriesGroups = loaded.third
        if (hasRecentHistory) recentHistoryLoaded = true
    }
    suspend fun reloadSavedLibrary() {
        val generation = ++librarySnapshotGeneration
        try {
            val loaded = readLibrarySnapshot(cached = false)
            if (generation == librarySnapshotGeneration) {
                applyLibrarySnapshot(loaded)
                libraryLoadError = null
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: OutOfMemoryError) {
            repository.releaseMemoryCaches()
            libraryLoadError = "Not enough memory to reload the Library. Your CBZs, progress, and settings are unchanged."
        } catch (_: Exception) {
            libraryLoadError = "Could not load your saved Library. Your CBZs, progress, and settings are unchanged."
        }
    }

    suspend fun applyLibrarySummaryAfterRemoval(
        incrementalSnapshot: LibrarySummarySnapshot?,
        removedFileNames: Set<String> = emptySet()
    ) {
        val generation = ++librarySnapshotGeneration
        val recentBeforeRemoval = recentChapters
        try {
            val loaded = withContext(Dispatchers.IO) {
                val snapshot = incrementalSnapshot ?: repository.rebuildCachedLibrarySummary()
                val recent = if (incrementalSnapshot != null) {
                    recentBeforeRemoval.filterNot { it.book.file.name in removedFileNames }
                } else repository.recentChaptersForSeries(snapshot.series)
                Triple(snapshot.books, recent, snapshot.series)
            }
            if (generation == librarySnapshotGeneration) {
                applyLibrarySnapshot(loaded)
                libraryLoadError = null
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: OutOfMemoryError) {
            repository.releaseMemoryCaches()
            libraryLoadError = "Not enough memory to reload the Library. Your CBZs, progress, and settings are unchanged."
        } catch (_: Exception) {
            libraryLoadError = "Could not load your saved Library. Your CBZs, progress, and settings are unchanged."
        }
    }
    suspend fun rebuildCachedLibrarySummary() = applyLibrarySummaryAfterRemoval(null)


    // Reopen from persisted metadata only. CBZ contents load lazily when a chapter is read.
    LaunchedEffect(Unit) {
        try {
            val cached = readLibrarySnapshot(cached = true, includeRecentHistory = false)
            applyLibrarySnapshot(cached, hasRecentHistory = false)
            libraryLoadError = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: OutOfMemoryError) {
            repository.releaseMemoryCaches()
            libraryLoadError = "Not enough memory to load the Library. Your CBZs, progress, and settings are unchanged."
        } catch (_: Exception) {
            libraryLoadError = "Could not load your saved Library. Your CBZs, progress, and settings are unchanged."
        } finally {
            isLoading = false
        }
    }

    // Reading-history restoration begins only after a frame has rendered the cached Library.
    // 1.7.2 (Ishar's decision): startup does NOT validate the summary against the filesystem —
    // the cached snapshot is trusted as-is so Last Reading appears immediately, and the deep
    // check happens only on Home Refresh. cachedLibrarySnapshot still recovers an interrupted
    // deletion journal internally; that is a correctness path, not a validation.
    LaunchedEffect(isLoading) {
        if (!isLoading) {
            val generation = ++librarySnapshotGeneration
            withFrameNanos { }
            try {
                // 1.7.3: reuse the snapshot the first effect already loaded and applied —
                // calling cachedLibrarySnapshot() again here re-read and re-parsed the
                // whole summary cache a second time on every startup.
                val recent = withContext(Dispatchers.IO) {
                    LegacyStartupCleanup.run(context)
                    repository.cleanupRetiredDeletionStores()
                    repository.recentChaptersForSeries(seriesGroups)
                }
                if (generation == librarySnapshotGeneration) {
                    recentChapters = recent
                    libraryLoadError = null
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: OutOfMemoryError) {
                // Keep the displayed cached list; drop disposable caches so the app stays alive.
                repository.releaseMemoryCaches()
            } catch (_: Exception) {
                // The displayed cached list remains usable; retry or Home Refresh can reconcile later.
            } finally {
                if (generation == librarySnapshotGeneration) recentHistoryLoaded = true
            }
        }
    }

    // Serialized fresh scans begin only after the user presses Home Refresh.
    LaunchedEffect(Unit) {
        for (manual in folderRefreshRequests) {
            checkingFolder = true
            folderStatus = "Scanning all CBZs in the selected folder…"
            isImporting = true
            try {
                val folder = importFolderUri
                if (folder == null) {
                    if (manual) scope.launch { snackbar.showSnackbar("Choose an import folder first.") }
                    continue
                }
                val scan = runInterruptible(Dispatchers.IO) {
                    runCatching {
                        var lastProgressAt = 0L
                        var lastPhase = ""
                        repository.importNewFromFolder(folder, forceContentScan = manual) { progress ->
                            val now = android.os.SystemClock.elapsedRealtime()
                            // Throttle every phase: a fully cached (skipped) refresh emits
                            // thousands of events in a burst and froze the overlay animation
                            // for seconds while the main thread drained the queue.
                            val isFinalEvent = progress.totalFiles > 0 && progress.completedFiles >= progress.totalFiles
                            if (progress.phase != lastPhase || now - lastProgressAt >= 100L || isFinalEvent) {
                                lastPhase = progress.phase
                                lastProgressAt = now
                                if (progress.totalFiles > 0) {
                                    busyDone = progress.completedFiles
                                    busyTotal = progress.totalFiles
                                }
                                busyDetail = formatFolderImportProgress(progress)
                                scope.launch { if (checkingFolder) folderStatus = formatFolderImportProgress(progress) }
                            }
                        }
                    }.onFailure { if (it is CancellationException) throw it }
                }
                scan.onSuccess { result ->
                    // No new CBZ means no archive re-read; a manual scan still refreshes its derived summary.
                    importFailureMessages = importFailureMessages + result.importFailures.map(::formatImportFailure)
                    val previousTitles = seriesGroups.mapTo(mutableSetOf()) { it.identity }
                    val previousMergedDuplicates = seriesGroups.sumOf { (it.allChapters.size - it.chapters.size).coerceAtLeast(0) }
                    if (result.importedFiles.isNotEmpty()) reloadSavedLibrary()
                    else if (manual) rebuildCachedLibrarySummary()
                    refreshedTitleIds = seriesGroups.mapNotNull { it.identity.takeIf { identity -> identity !in previousTitles } }.toSet()
                    val newTitles = refreshedTitleIds.size
                    val mergedDuplicates = (seriesGroups.sumOf { (it.allChapters.size - it.chapters.size).coerceAtLeast(0) } - previousMergedDuplicates).coerceAtLeast(0)
                    lastSuccessfulRefreshAt = System.currentTimeMillis()
                    context.getSharedPreferences("manga-home-ui", android.content.Context.MODE_PRIVATE)
                        .edit()
                        .putLong("last-successful-refresh", lastSuccessfulRefreshAt)
                        .putStringSet("last-refresh-new-titles", refreshedTitleIds)
                        .apply()
                    val retained = if (result.pendingSourceCleanup.isNotEmpty()) " ${result.pendingSourceCleanup.size} original CBZ(s) could not be removed from the import folder; the library is unaffected." else ""
                    val folderCleanup = buildString {
                        if (result.removedEmptySourceFolders > 0) append(" ${result.removedEmptySourceFolders} empty source folder(s) removed.")
                        if (result.failedEmptySourceFolderDeletions > 0) append(" ${result.failedEmptySourceFolderDeletions} empty source folder(s) could not be removed; retried on next refresh.")
                        if (result.removedEmptyLibraryFolders > 0) append(" ${result.removedEmptyLibraryFolders} empty library folder(s) removed.")
                        if (result.failedEmptyLibraryFolderDeletions > 0) append(" ${result.failedEmptyLibraryFolderDeletions} empty library folder(s) could not be removed.")
                    }
                    if (manual || result.importedFiles.isNotEmpty() || result.failedFiles > 0 || folderCleanup.isNotEmpty()) {
                        scope.launch {
                            snackbar.showSnackbar(
                                "Refresh complete: $newTitles new title(s), ${result.importedFiles.size} new chapter(s), $mergedDuplicates duplicate chapter cop(ies), ${result.failedFiles} failed file(s).$retained$folderCleanup${if (mergedDuplicates > 0) " Resolve duplicates from the title page menu." else ""}"
                            )
                        }
                    }
                }.onFailure { error ->
                    scope.launch { snackbar.showSnackbar("Could not check the selected folder: ${error.message ?: "folder access failed"}") }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: OutOfMemoryError) {
                // The import itself is already committed. Never let a post-import reload take the app down.
                repository.releaseMemoryCaches()
                scope.launch {
                    snackbar.showSnackbar("Refresh finished, but memory ran low while updating the list. Your Library is saved; reopen the app if titles look outdated.")
                }
            } catch (error: Exception) {
                scope.launch { snackbar.showSnackbar("Refresh finished, but the list could not be updated: ${error.message ?: "unexpected error"}") }
            } finally {
                checkingFolder = false
                folderStatus = null
                isImporting = false
                busyDone = 0
                busyTotal = 0
                busyDetail = null
            }
        }
    }

    fun startReading(book: MangaBook, initialSliceIndex: Int, atBeginning: Boolean = false) {
        if (book.sourceMissing) {
            scope.launch {
                snackbar.showSnackbar("Sumber tidak ditemukan: berkas CBZ \"${book.displayTitle}\" sudah tidak ada di lokasi aslinya.")
            }
            return
        }
        showFirstReaderGestureHint = repository.consumeFirstReaderGestureHint()
        readerOriginTab = selectedTab
        readerOriginSeriesId = selectedSeriesId
        readerOriginCategory = selectedCategory
        val readingSeries = seriesGroups.firstOrNull { group -> group.allChapters.any { it.file == book.file } }
        readerSeriesIdentity = readingSeries?.identity
        repository.recordChapterRead(book)
        localUserFeatures.recordChapterOpened()
        refreshRecentChapterForSeries(readingSeries)
        selectedSeriesId = null
        selectedCategory = null
        val savedPosition = if (atBeginning) null else repository.chapterReadingProgress(book)
        val readingBook = if (savedPosition != null) book.copy(lastPageIndex = savedPosition.pageIndex) else book
        readingStep = if (atBeginning) 0 else savedPosition?.pageIndex
            ?: book.lastPageIndex.coerceIn(0, (book.pageCount - 1).coerceAtLeast(0))
        readingSlice = if (atBeginning) 0 else savedPosition?.sliceIndex ?: initialSliceIndex.coerceAtLeast(0)
        repository.saveTitleProgress(readingBook, readingStep, readingSlice)
        selectedBook = readingBook
    }
    val openChapter: (MangaBook) -> Unit = { book -> startReading(book, 0) }
    val closeReader = {
        selectedBook?.let { repository.saveTitleProgress(it, readingStep, readingSlice) }
        refreshRecentChapterForSeries(seriesGroups.firstOrNull { it.identity == readerSeriesIdentity })
        selectedBook = null
        readerSeriesIdentity = null
        selectedTab = readerOriginTab
        selectedSeriesId = readerOriginSeriesId
        selectedCategory = readerOriginCategory
    }
    fun openSeries(series: MangaSeries) {
        if (selectedSeriesId != series.identity) {
            scope.launch { runCatching { lazyListState("detail-${series.identity}").scrollToItem(0) } }
        }
        selectedSeriesId = series.identity
    }
    val requestDeleteSeries: (MangaSeries) -> Unit = { mangaSeries ->
        scope.launch {
            isDeleting = true
            try {
                val removedFileNames = mangaSeries.allChapters.mapTo(mutableSetOf()) { it.file.name }
                val removal = withContext(Dispatchers.IO) {
                    repository.deleteSeriesAndUpdateSummary(mangaSeries)
                }
                applyLibrarySummaryAfterRemoval(removal.updatedSummary, removedFileNames)
                val outcome = removal.outcome
                if (outcome.failedFiles == 0) selectedSeriesId = null
                snackbar.showSnackbar(formatDeleteOutcome(outcome.deletedFiles, outcome.failedFiles, outcome.removedEmptyFolders, outcome.failedEmptyFolderDeletions))
            } finally {
                isDeleting = false
            }
        }
    }

    val requestResetTitleProgress: (MangaSeries) -> Unit = { mangaSeries ->
        scope.launch {
            isDeleting = true
            try {
                val saved = withContext(Dispatchers.IO) {
                    repository.resetTitleProgress(mangaSeries)
                }
                rebuildCachedLibrarySummary()
                snackbar.showSnackbar(
                    if (saved) "Reading position reset for ${mangaSeries.title}; last-opened history was kept."
                    else "Could not save the reset reading position for ${mangaSeries.title}."
                )
            } finally {
                isDeleting = false
            }
        }
    }

    val requestDeleteSeriesBatch: (List<MangaSeries>) -> Unit = { selectedTitles ->
        val titles = selectedTitles.distinctBy { it.identity }
        if (titles.isNotEmpty()) scope.launch {
            isDeleting = true
            try {
                val outcome = withContext(Dispatchers.IO) { repository.deleteSeriesBatch(titles) }
                rebuildCachedLibrarySummary()
                snackbar.showSnackbar(formatDeleteOutcome(outcome.deletedFiles, outcome.failedFiles, outcome.removedEmptyFolders, outcome.failedEmptyFolderDeletions))
            } finally {
                isDeleting = false
            }
        }
    }

    val requestEditSeriesCategories: (List<MangaSeries>, MangaCategory) -> Unit = { selectedTitles, category ->
        val titles = selectedTitles.distinctBy { it.identity }
        if (titles.isNotEmpty()) scope.launch {
            isDeleting = true
            busyLabel = "Changing category"
            busyDone = 0
            busyTotal = titles.size
            try {
                withContext(Dispatchers.IO) {
                    repository.saveCategoryBatch(titles, category) { done, total ->
                        busyDone = done
                        busyTotal = total
                    }
                }
                // No summary rebuild: only the touched titles' display entries are
                // recomputed (their category input changed), then the epoch bump makes
                // the Library grouping re-read the cache.
                withContext(Dispatchers.IO) {
                    repository.refreshSeriesDisplayData(
                        titles.map { title -> title to repository.cachedDisplayData(title.identity)?.lastReadAt }
                    )
                }
                displayDataEpoch++
                snackbar.showSnackbar("Set ${category.displayName} for ${titles.size} selected title(s).")
            } finally {
                isDeleting = false
                busyLabel = null
                busyDone = 0
                busyTotal = 0
            }
        }
    }

    val requestDeleteChapter: (MangaSeries, MangaBook) -> Unit = { mangaSeries, book ->
        scope.launch {
            isDeleting = true
            try {
                val outcome = withContext(Dispatchers.IO) { repository.deleteLogicalChapter(mangaSeries, book) }
                rebuildCachedLibrarySummary()
                if (books.none { it.displayTitle.equals(mangaSeries.title, ignoreCase = true) }) selectedSeriesId = null
                snackbar.showSnackbar(formatDeleteOutcome(outcome.deletedFiles, outcome.failedFiles, outcome.removedEmptyFolders, outcome.failedEmptyFolderDeletions))
            } finally { isDeleting = false }
        }
    }

    val requestDeleteChapters: (MangaSeries, List<MangaBook>) -> Unit = { mangaSeries, selectedBooks ->
        scope.launch {
            isDeleting = true
            try {
                val outcome = withContext(Dispatchers.IO) {
                    repository.deleteLogicalChapters(mangaSeries, selectedBooks)
                }
                rebuildCachedLibrarySummary()
                if (books.none { it.displayTitle.equals(mangaSeries.title, ignoreCase = true) }) selectedSeriesId = null
                snackbar.showSnackbar(formatDeleteOutcome(outcome.deletedFiles, outcome.failedFiles, outcome.removedEmptyFolders, outcome.failedEmptyFolderDeletions))
            } finally { isDeleting = false }
        }
    }

    val requestKeepCurrentAndNewer: (MangaSeries) -> Unit = { mangaSeries ->
        scope.launch {
            isDeleting = true
            try {
                val outcome = withContext(Dispatchers.IO) {
                    repository.keepCurrentAndNewerChapters(mangaSeries)
                }
                rebuildCachedLibrarySummary()
                snackbar.showSnackbar(formatDeleteOutcome(outcome.deletedFiles, outcome.failedFiles, outcome.removedEmptyFolders, outcome.failedEmptyFolderDeletions))
            } finally { isDeleting = false }
        }
    }

    if (importFailureMessages.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { importFailureMessages = emptyList() },
            title = { Text("CBZ import failed") },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    importFailureMessages.forEach { Text(it) }
                }
            },
            confirmButton = { TextButton(onClick = { importFailureMessages = emptyList() }) { Text("OK") } }
        )
    }

    val busyActive = busyLabel != null || isImporting || isDeleting || checkingFolder
    BackHandler(enabled = busyActive) { /* Long operation running: back is disabled until it finishes. */ }
    BackHandler(enabled = selectedBook != null || localToolsOpen || missingChaptersOpen || favoritesOpen || recentImportsOpen || selectedSeriesId != null || selectedProviderName != null || selectedCategory != null) {
        when {
            selectedBook != null -> closeReader()
            localToolsOpen -> localToolsOpen = false
            missingChaptersOpen -> missingChaptersOpen = false
            favoritesOpen -> favoritesOpen = false
            recentImportsOpen -> recentImportsOpen = false
            selectedSeriesId != null -> selectedSeriesId = null
            selectedProviderName != null -> selectedProviderName = null
            else -> selectedCategory = null
        }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            scope.launch {
                val permissionSaved = runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    )
                }.isSuccess || runCatching {
                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }.isSuccess
                if (!permissionSaved) {
                    snackbar.showSnackbar("Android could not keep access to that folder. Please choose it again.")
                } else {
                    importFolderName = withContext(Dispatchers.IO) {
                        repository.setImportFolder(uri)
                    } ?: "Selected folder"
                    importFolderUri = uri
                    snackbar.showSnackbar("Folder selected. Use Home Refresh whenever you want to scan it.")
                }
            }
        }
    }

    // Flush deferred reading-stats writes whenever the reader opens or closes.
    DisposableEffect(selectedBook != null) {
        localUserFeatures.flushDeferredWrites()
        onDispose { localUserFeatures.flushDeferredWrites() }
    }

    DisposableEffect(selectedBook != null) {
        val activity = context as? Activity
        val window = activity?.window
        if (selectedBook != null) {
            window?.let {
                WindowCompat.setDecorFitsSystemWindows(it, false)
                WindowInsetsControllerCompat(it, it.decorView).hide(
                    WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars()
                )
            }
        } else {
            window?.let {
                WindowInsetsControllerCompat(it, it.decorView).show(
                    WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars()
                )
            }
        }
        onDispose {
            window?.let {
                WindowInsetsControllerCompat(it, it.decorView).show(
                    WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars()
                )
            }
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
        val activeBook = selectedBook
        if (activeBook == null) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(snackbar) },
                topBar = {
                    val showHomeTopBar = selectedTab == HomeTab.Home && selectedSeriesId == null &&
                        selectedProviderName == null && selectedCategory == null && !localToolsOpen && !missingChaptersOpen && !favoritesOpen
                    Column {
                        if (showHomeTopBar) {
                            MainTopBar(
                                importing = isImporting,
                                hasImportFolder = importFolderUri != null,
                                folderName = importFolderName,
                                hideNsfwCategories = hideNsfwCategories,
                                onHideNsfwCategoriesChange = { hide ->
                                    localUserFeatures.setHideNsfwCategories(hide)
                                    hideNsfwCategories = hide
                                },
                                onChooseFolder = { folderPicker.launch(importFolderUri) },
                                onOpenTools = { localToolsOpen = true },
                                onOpenMissingChapters = { missingChaptersOpen = true },
                            )
                            folderStatus?.let { status ->
                                Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                                    Row(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                                        Spacer(Modifier.width(10.dp))
                                        Text(status, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                        libraryLoadError?.let { message ->
                            Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(message, color = MaterialTheme.colorScheme.onErrorContainer, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                },
                bottomBar = {
                    if (selectedSeriesId == null && selectedProviderName == null && selectedCategory == null && !localToolsOpen && !missingChaptersOpen && !favoritesOpen) {
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, contentColor = MaterialTheme.colorScheme.primary) {
                            NavigationBarItem(
                                colors = NavigationBarItemDefaults.colors(selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer, selectedTextColor = MaterialTheme.colorScheme.onSurface, indicatorColor = MaterialTheme.colorScheme.primaryContainer, unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant, unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant),
                                selected = selectedTab == HomeTab.Home,
                                onClick = { selectedTab = HomeTab.Home },
                                icon = { Icon(Icons.Default.Home, contentDescription = null) },
                                label = { Text("Home") }
                            )
                            NavigationBarItem(
                                colors = NavigationBarItemDefaults.colors(selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer, selectedTextColor = MaterialTheme.colorScheme.onSurface, indicatorColor = MaterialTheme.colorScheme.primaryContainer, unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant, unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant),
                                selected = selectedTab == HomeTab.Library,
                                onClick = { selectedTab = HomeTab.Library },
                                icon = { Icon(Icons.Default.AutoStories, contentDescription = null) },
                                label = { Text("Library") }
                            )
                            NavigationBarItem(
                                colors = NavigationBarItemDefaults.colors(selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer, selectedTextColor = MaterialTheme.colorScheme.onSurface, indicatorColor = MaterialTheme.colorScheme.primaryContainer, unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant, unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant),
                                selected = selectedTab == HomeTab.History,
                                onClick = { selectedTab = HomeTab.History },
                                icon = { Icon(Icons.Default.History, contentDescription = null) },
                                label = { Text("History") }
                            )
                        }
                    }
                }
            ) { insets ->
                val layoutDirection = LocalLayoutDirection.current
                val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                val contentModifier = Modifier.padding(
                    start = insets.calculateStartPadding(layoutDirection),
                    top = maxOf(insets.calculateTopPadding(), statusBarTop),
                    end = insets.calculateEndPadding(layoutDirection),
                    bottom = insets.calculateBottomPadding()
                )
                val selectedSeries = seriesGroups.firstOrNull { it.identity == selectedSeriesId }
                // 1.10.2: instant screen switching; all decorative animation removed.
                // The reader is outside this, so opening a chapter stays instant.
                // 1.10.1 crash fix: targetState is an immutable destination
                // snapshot and the content below renders ONLY from that
                // snapshot. Reading live navigation state there made both
                // transition copies render the new screen and attach the same
                // lazy state twice (force-close on every navigation).
                val destination = selectNavigationDestination(
                    localToolsOpen = localToolsOpen,
                    missingChaptersOpen = missingChaptersOpen,
                    favoritesOpen = favoritesOpen,
                    selectedSeriesIdentity = selectedSeries?.identity,
                    selectedProviderName = selectedProviderName,
                    selectedCategory = selectedCategory,
                    selectedTab = selectedTab,
                    recentImportsOpen = recentImportsOpen
                )
                when (destination) {
                    NavigationDestination.Tools -> LocalToolsScreen(
                        repository = repository,
                        userFeatures = localUserFeatures,
                        modifier = contentModifier,
                        importFolderUri = importFolderUri,
                        onBusyStart = { label, total ->
                            busyLabel = label
                            busyDone = 0
                            busyTotal = total
                            busyDetail = null
                        },
                        onBusyProgress = { done, total, detail ->
                            busyDone = done
                            busyTotal = total
                            busyDetail = detail
                        },
                        onBusyEnd = {
                            busyLabel = null
                            busyDone = 0
                            busyTotal = 0
                            busyDetail = null
                        },
                        onBack = { localToolsOpen = false },
                        onDataRestored = { scope.launch { reloadSavedLibrary() } },
                        titleCount = visibleSeriesGroups.size,
                        chapterCount = visibleSeriesGroups.sumOf { it.chapterCount },
                        onClearCache = {
                            val cleared = withContext(Dispatchers.IO) { repository.clearThumbnailCache() }
                            snackbar.showSnackbar("Cleared ${formatStorageBytes(cleared)} of thumbnails only; Library files and reading progress were kept.")
                            cleared
                        }
                    )
                    NavigationDestination.MissingChapters -> MissingChaptersScreen(
                        series = visibleSeriesGroups,
                        repository = repository,
                        modifier = contentModifier,
                        onBack = { missingChaptersOpen = false },
                        onOpenSeries = { series ->
                            missingChaptersOpen = false
                            openSeries(series)
                        }
                    )
                    NavigationDestination.Favorites -> FavoritesScreen(
                        series = visibleSeriesGroups,
                        repository = repository,
                        modifier = contentModifier,
                        onBack = { favoritesOpen = false },
                        onOpenSeries = { favoritesOpen = false; openSeries(it) }
                    )
                    NavigationDestination.RecentImports -> RecentImportsScreen(
                        series = visibleSeriesGroups,
                        repository = repository,
                        modifier = contentModifier,
                        listState = lazyListState(destination.stateKey),
                        onBack = { recentImportsOpen = false },
                        onOpenSeries = { recentImportsOpen = false; openSeries(it) }
                    )
                    is NavigationDestination.Detail -> {
                        val snapshotSeries = seriesGroups.firstOrNull {
                            it.identity == destination.seriesIdentity
                        }
                        if (snapshotSeries == null) {
                            // Title vanished mid-transition (deleted/renamed):
                            // render nothing rather than crash.
                            Box(contentModifier)
                        } else ChapterListScreen(
                        series = snapshotSeries,
                        repository = repository,
                        listState = lazyListState(destination.stateKey),
                        onRefreshSeries = { renamedIdentity ->
                            scope.launch {
                                reloadSavedLibrary()
                                if (renamedIdentity != null) selectedSeriesId = renamedIdentity
                            }
                        },
                        modifier = contentModifier,
                        onOpenChapter = openChapter,
                        onContinueReading = {
                            repository.titleProgress(snapshotSeries)?.let { progress ->
                                startReading(
                                    progress.book.copy(lastPageIndex = progress.pageIndex),
                                    progress.sliceIndex
                                )
                            }
                        },
                        onStartReading = { book -> startReading(book, 0, atBeginning = true) },
                        onDeleteSeries = requestDeleteSeries,
                        onCategorySaved = { savedSeries ->
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    repository.refreshSeriesDisplayData(
                                        listOf(savedSeries to repository.cachedDisplayData(savedSeries.identity)?.lastReadAt)
                                    )
                                }
                                displayDataEpoch++
                            }
                        },
                        onResolveDuplicates = { targetSeries, copies ->
                            scope.launch {
                                isDeleting = true
                                try {
                                    val outcome = withContext(Dispatchers.IO) {
                                        repository.deleteBookCopies(copies, targetSeries.identity)
                                    }
                                    reloadSavedLibrary()
                                    snackbar.showSnackbar(formatDeleteOutcome(outcome.deletedFiles, outcome.failedFiles, outcome.removedEmptyFolders, outcome.failedEmptyFolderDeletions))
                                } finally {
                                    isDeleting = false
                                }
                            }
                        },
                        onResetTitleProgress = requestResetTitleProgress,
                        onDeleteChapter = { book -> requestDeleteChapter(snapshotSeries, book) },
                        onDeleteChapters = { booksToDelete -> requestDeleteChapters(snapshotSeries, booksToDelete) },
                        onKeepCurrentAndNewer = { requestKeepCurrentAndNewer(snapshotSeries) },
                        deleting = isDeleting
                        )
                    }
                    is NavigationDestination.Provider -> ProviderTitlesScreen(
                        providerName = destination.providerName,
                        series = visibleSeriesGroups,
                        repository = repository,
                        recentChapters = visibleRecentChapters,
                        lastOpenedAtBySeriesIdentity = lastOpenedAtBySeriesIdentity,
                        modifier = contentModifier,
                        listState = lazyListState(destination.stateKey),
                        sortOption = providerSortOption,
                        onSortChange = { providerSortOption = it },
                        onBack = { selectedProviderName = null },
                        onOpenSeries = { openSeries(it) }
                    )
                    is NavigationDestination.Category -> {
                        val snapshotCategory = destination.category
                        val snapshotGridState = lazyGridState(destination.stateKey + "-grid")
                        CategoryGridScreen(
                        category = snapshotCategory,
                        series = visibleSeriesGroups.filter {
                            repository.categoryFor(it) == snapshotCategory &&
                                (!hideNsfwCategories || !snapshotCategory.isNsfw)
                        },
                        repository = repository,
                        lastOpenedAtBySeriesIdentity = lastOpenedAtBySeriesIdentity,
                        modifier = contentModifier,
                        allSeries = visibleSeriesGroups,
                        unopenedOnly = categoryUnopenedFilters[snapshotCategory] == true,
                        onUnopenedOnlyChange = { unopenedOnly ->
                            categoryUnopenedFilters =
                                categoryUnopenedFilters + (snapshotCategory to unopenedOnly)
                        },
                        sortOption = categorySortOption,
                        gridState = snapshotGridState,
                        listState = lazyListState(destination.stateKey + "-list"),
                        displayMode = categoryDisplayMode,
                        restoreAnchorKey = categoryGridRestoreKey,
                        restoreAnchorIndex = categoryGridRestoreIndex,
                        restoreScrollOffset = categoryGridRestoreOffset,
                        restoreAnchorPending = categoryGridRestorePending && selectedCategory == snapshotCategory,
                        onAnchorRestored = { categoryGridRestorePending = false },
                        onSortChange = { categorySortOption = it },
                        onDisplayModeChange = { mode ->
                            categoryDisplayMode = mode
                            context.getSharedPreferences("manga-home-ui", android.content.Context.MODE_PRIVATE)
                                .edit().putString("category-display-mode", mode.name).apply()
                        },
                        hideNsfwCategories = hideNsfwCategories,
                        busy = isDeleting,
                        onBack = { selectedCategory = null },
                        onOpenSeries = { series ->
                            if (categoryDisplayMode == CategoryDisplayMode.Grid) {
                                val firstVisible = snapshotGridState.layoutInfo.visibleItemsInfo
                                    .firstOrNull { it.index == snapshotGridState.firstVisibleItemIndex }
                                categoryGridRestoreKey = firstVisible?.key?.toString()
                                categoryGridRestoreIndex = snapshotGridState.firstVisibleItemIndex
                                categoryGridRestoreOffset = snapshotGridState.firstVisibleItemScrollOffset
                                categoryGridRestorePending = true
                            }
                            openSeries(series)
                        },
                        onMergeTitles = { titles, displayTitle, copiesToDelete ->
                            val ok = withContext(Dispatchers.IO) { repository.mergeTitles(titles, displayTitle) }
                            if (ok) {
                                if (copiesToDelete.isNotEmpty()) {
                                    val mergedIdentity = "title:" + displayTitle.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)
                                    withContext(Dispatchers.IO) { repository.deleteBookCopies(copiesToDelete, mergedIdentity) }
                                }
                                reloadSavedLibrary()
                            }
                            ok
                        },
                        onRemoveTitles = requestDeleteSeriesBatch,
                        onEditCategories = requestEditSeriesCategories
                        )
                    }
                    is NavigationDestination.Tab -> when (destination.tab) {
                    HomeTab.Home -> HomeScreen(
                        series = visibleSeriesGroups,
                        listState = lazyListState(destination.stateKey),
                        searchOpen = homeSearchOpen,
                        searchQuery = homeSearchQuery,
                        onSearchOpenChange = { homeSearchOpen = it },
                        onSearchQueryChange = { homeSearchQuery = it },
                        recentBook = homeContinueProgress?.book,
                        continueRail = libraryUiProjection.continueRail,
                        onResumeProgress = { progress ->
                            startReading(progress.book.copy(lastPageIndex = progress.pageIndex), progress.sliceIndex)
                        },
                        recentHistoryLoaded = recentHistoryLoaded,
                        searchIndex = libraryUiProjection.searchIndex,
                        onContinueReading = {
                            homeContinueProgress?.let { progress ->
                                startReading(progress.book.copy(lastPageIndex = progress.pageIndex), progress.sliceIndex)
                            }
                        },
                        repository = repository,
                        lastSuccessfulRefreshAt = lastSuccessfulRefreshAt,
                        loading = isLoading,
                        modifier = contentModifier,
                        onRefresh = { folderRefreshRequests.trySend(true) },
                        refreshing = isImporting,
                        onOpenLibrary = { selectedTab = HomeTab.Library },
                        onOpenSeries = { openSeries(it) },
                        hideNsfwCategories = hideNsfwCategories,
                        onOpenCategory = { category ->
                            selectedCategory = category
                            scope.launch { lazyGridState("category-${category.name}-grid").scrollToItem(0) }
                            scope.launch { lazyListState("category-${category.name}-list").scrollToItem(0) }
                        },
                        onOpenFavorites = { favoritesOpen = true },
                        onOpenRecentImports = { recentImportsOpen = true },
                    )
                    HomeTab.History -> HistoryScreen(
                        history = visibleRecentChapters,
                        repository = repository,
                        listState = lazyListState(destination.stateKey),
                        loading = isLoading,
                        modifier = contentModifier,
                        onOpenChapter = openChapter
                    )
                    HomeTab.Library -> LibraryScreen(
                        series = visibleSeriesGroups,
                        recentChapters = visibleRecentChapters,
                        repository = repository,
                        loading = isLoading,
                        modifier = contentModifier,
                        listState = lazyListState(destination.stateKey),
                        searchOpen = librarySearchOpen,
                        searchQuery = librarySearchQuery,
                        onSearchOpenChange = { librarySearchOpen = it },
                        onSearchQueryChange = { librarySearchQuery = it },
                        hideNsfwCategories = hideNsfwCategories,
                        searchIndex = libraryUiProjection.searchIndex,
                        displayDataEpoch = displayDataEpoch,
                        onOpenSeries = { openSeries(it) },
                        onOpenProvider = { selectedProviderName = it },
                        onOpenCategory = { category ->
                            selectedCategory = category
                            scope.launch { lazyGridState("category-${category.name}-grid").scrollToItem(0) }
                            scope.launch { lazyListState("category-${category.name}-list").scrollToItem(0) }
                        }
                    )
                    }
                }
            }

        } else {
            AdaptiveReaderScreen(
                book = activeBook,
                repository = repository,
                step = readingStep,
                sliceIndex = readingSlice,
                firstUseGestureHint = showFirstReaderGestureHint,
                onGestureHintDismiss = { showFirstReaderGestureHint = false },
                chapterOptions = seriesGroups.firstOrNull { group -> group.allChapters.any { it.file == activeBook.file } }?.chapters.orEmpty(),
                onClose = closeReader,
                onRotate180 = {},
                onStepChange = { step ->
                    readingStep = step.coerceIn(0, (activeBook.pageCount - 1).coerceAtLeast(0))
                    readingSlice = 0
                    repository.saveTitleProgress(activeBook, readingStep, readingSlice)
                    repository.recordChapterRead(activeBook)
                    localUserFeatures.recordPageTurn()
                },
                onSliceChange = { slice ->
                    readingSlice = slice.coerceAtLeast(0)
                    repository.saveTitleProgress(activeBook, readingStep, readingSlice)
                },
                onChapterBoundary = { direction ->
                    val series = seriesGroups.firstOrNull { group ->
                        group.allChapters.any { it.file == activeBook.file }
                    }
                    if (series != null) {
                        // Use the same natural, de-duplicated chapter order as title detail.
                        // A saved physical copy may no longer be the displayed representative.
                        val index = series.chapters.indexOfFirst { chapter ->
                            chapter.file == activeBook.file ||
                                groupMangaBooks(listOf(chapter, activeBook)).singleOrNull()?.chapterCount == 1
                        }
                        val target = if (index >= 0) series.chapters.getOrNull(index + direction) else null
                        if (target != null && target.pageCount > 0) {
                            readingStep = if (direction > 0) 0 else target.pageCount - 1
                            readingSlice = 0
                            repository.saveTitleProgress(target, readingStep, readingSlice)
                            repository.recordChapterRead(target)
                            localUserFeatures.recordChapterOpened()
                            readerSeriesIdentity = series.identity
                            selectedBook = target.copy(lastPageIndex = readingStep)
                            refreshRecentChapterForSeries(series)
                        }
                    }
                }
            )
        }
        if (activeBook != null) folderStatus?.let { status ->
            Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(6.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.align(Alignment.TopCenter).padding(8.dp)) {
                Text(status, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    color = MaterialTheme.colorScheme.primary, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (busyActive) {
            val label = busyLabel ?: when {
                isImporting -> "Importing"
                isDeleting -> "Deleting"
                else -> "Scanning folder"
            }
            Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = 0.96f))
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null
                    ) { /* Consume every tap: the UI stays locked until the operation ends. */ },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(Modifier.size(52.dp), strokeWidth = 4.dp, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(18.dp))
                    Text(label, color = MaterialTheme.colorScheme.onSurface, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    busyDetail?.let { detail ->
                        Spacer(Modifier.height(6.dp))
                        Text(detail, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (busyTotal > 0) {
                        Spacer(Modifier.height(6.dp))
                        Text("$label $busyDone/$busyTotal", color = MaterialTheme.colorScheme.primary, fontSize = 14.sp, style = TextStyle(fontFeatureSettings = "tnum"))
                    }
                }
            }
        }
        }
    }
}

private fun formatDeleteOutcome(
    deletedFiles: Int,
    failedFiles: Int,
    removedEmptyFolders: Int = 0,
    failedEmptyFolderDeletions: Int = 0
): String {
    val base = if (failedFiles > 0) {
        "Removed $deletedFiles title file(s) permanently; $failedFiles item(s) could not be fully removed. Check Library and try again if needed."
    } else {
        "Removed $deletedFiles title file(s) permanently."
    }
    val folders = buildString {
        if (removedEmptyFolders > 0) append(" $removedEmptyFolders empty title folder(s) removed.")
        if (failedEmptyFolderDeletions > 0) {
            append(" $failedEmptyFolderDeletions empty title folder(s) could not be removed; pruned on next refresh.")
        }
    }
    return base + folders
}

internal fun formatFolderImportProgress(progress: FolderImportProgress): String =
    if (progress.phase == "import-cleanup-folders") {
        "Cleaning up empty folders"
    } else if (progress.phase.startsWith("import")) {
        "Processing CBZs: ${progress.completedFiles} / ${progress.totalFiles}" +
            (progress.currentName?.let { " · $it" } ?: "")
    } else {
        "Scanning folders: ${progress.scannedDirectories} checked · ${progress.discoveredFiles} CBZ(s) found" +
            (progress.currentName?.let { " · $it" } ?: "")
    }

internal enum class HomeTab { Home, Library, History }
private enum class CategoryGridMenu { Sort, Filter, View }
private enum class CategoryDisplayMode { Grid, List }

@Composable
private fun MainTopBar(
    importing: Boolean,
    hasImportFolder: Boolean,
    folderName: String?,
    hideNsfwCategories: Boolean,
    onHideNsfwCategoriesChange: (Boolean) -> Unit,
    onChooseFolder: () -> Unit,
    onOpenTools: () -> Unit,
    onOpenMissingChapters: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Surface(color = MaterialTheme.colorScheme.surface) {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Manga Hero", color = MaterialTheme.colorScheme.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(
                    if (hasImportFolder) folderName?.let { "Import folder: $it" } ?: "Selected import folder"
                    else "Choose a folder for automatic CBZ checks",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (hasImportFolder) {
                IconButton(
                    onClick = onChooseFolder,
                    modifier = Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    if (importing) CircularProgressIndicator(Modifier.size(19.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                    else Icon(Icons.Default.Folder, contentDescription = "Change import folder", tint = MaterialTheme.colorScheme.primary)
                }
            } else {
                OutlinedButton(onClick = onChooseFolder, modifier = Modifier.height(44.dp)) {
                    if (importing) CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                    else Icon(Icons.Default.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Choose folder", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.width(8.dp))
            Box {
                IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(44.dp).semantics { contentDescription = "Home options menu" }) {
                    Icon(Icons.Default.MoreVert, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    TextButton(
                        onClick = {
                            onHideNsfwCategoriesChange(!hideNsfwCategories)
                            menuExpanded = false
                        },
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Hide NSFW categories: ${if (hideNsfwCategories) "On" else "Off"}" }
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.FilterList, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("Hide NSFW categories", color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                            Text(if (hideNsfwCategories) "✓" else "○", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    TextButton(
                        onClick = { menuExpanded = false; onOpenMissingChapters() },
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Open missing chapters" }
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("Missing Chapters", color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    TextButton(
                        onClick = { menuExpanded = false; onOpenTools() },
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Open local tools and storage" }
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Settings, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("Local tools and storage", color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        }
    }
}

private data class FavoriteTitleState(
    val ids: Set<String>,
    val toggle: (String) -> Unit
)

@Composable
private fun rememberFavoriteTitleState(refreshKey: String? = null): FavoriteTitleState {
    val context = LocalContext.current
    val features = remember(context) { LocalUserFeatures(context) }
    var favoriteIds by remember(features) { mutableStateOf(features.getFavoriteTitleIds().toSet()) }
    LaunchedEffect(refreshKey) {
        favoriteIds = features.getFavoriteTitleIds().toSet()
    }
    val toggle: (String) -> Unit = { identity ->
        val shouldFavorite = identity !in favoriteIds
        features.setFavorite(identity, shouldFavorite)
        favoriteIds = if (shouldFavorite) favoriteIds + identity else favoriteIds - identity
    }
    return FavoriteTitleState(favoriteIds, toggle)
}


/**
 * 1.10.6 (Ishar: overlay backgrounds smaller): draws a centred circular
 * background of [diameter] behind the content WITHOUT changing layout,
 * touch target or semantics — the host keeps its full size (e.g. a 32dp
 * IconButton shows a 26dp circle). The optional 1dp ring sits inside the
 * diameter, so the visual size is exactly [diameter].
 */
internal fun Modifier.shrunkOverlayCircle(
    diameter: Dp,
    color: Color,
    borderColor: Color? = null
): Modifier = drawBehind {
    drawCircle(color = color, radius = diameter.toPx() / 2f)
    if (borderColor != null) {
        drawCircle(
            color = borderColor,
            radius = diameter.toPx() / 2f - 0.5.dp.toPx(),
            style = Stroke(width = 1.dp.toPx())
        )
    }
}

/**
 * Floating rail arrows (Ishar: floating, in line with the list; 1.10.4:
 * smaller and more translucent; 1.10.6: visual circle 26dp inside the
 * unchanged 32dp touch target): overlaid on the rail edges, vertically
 * centred on the covers, translucent surface with an onSurface
 * border/icon so they read over any cover art. Labelled for Voice Access;
 * dimmed + disabled at the ends; instant scroll.
 */
@Composable
private fun RailWithFloatingArrows(
    state: LazyListState,
    leftLabel: String,
    rightLabel: String,
    arrowCenterOffset: androidx.compose.ui.unit.Dp = (-18).dp,
    content: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxWidth()) {
        content()
        listOf(true, false).forEach { left ->
            val enabled = if (left) state.canScrollBackward else state.canScrollForward
            IconButton(
                onClick = {
                    scope.launch {
                        val page = with(state.layoutInfo) {
                            (viewportEndOffset - viewportStartOffset).toFloat()
                        }
                        val amount = (page * 0.85f).coerceAtLeast(360f)
                        state.scrollBy(if (left) -amount else amount)
                    }
                },
                enabled = enabled,
                modifier = Modifier
                    .align(if (left) Alignment.CenterStart else Alignment.CenterEnd)
                    .offset(y = arrowCenterOffset)
                    .padding(horizontal = 2.dp)
                    .size(32.dp)
                    .shrunkOverlayCircle(
                        diameter = 26.dp,
                        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.55f),
                        borderColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                    .semantics { contentDescription = if (left) leftLabel else rightLabel }
            ) {
                Icon(
                    if (left) Icons.AutoMirrored.Filled.ArrowBack else Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = if (enabled) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun HomeScreen(
    series: List<MangaSeries>,
    listState: LazyListState,
    searchOpen: Boolean,
    searchQuery: String,
    onSearchOpenChange: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    recentBook: MangaBook?,
    continueRail: List<Pair<MangaSeries, TitleReadingProgress>> = emptyList(),
    onResumeProgress: (TitleReadingProgress) -> Unit = {},
    recentHistoryLoaded: Boolean,
    searchIndex: Map<String, String> = emptyMap(),
    repository: MangaRepository,
    lastSuccessfulRefreshAt: Long,
    loading: Boolean,
    modifier: Modifier = Modifier,
    onRefresh: () -> Unit,
    refreshing: Boolean,
    onOpenLibrary: () -> Unit,
    onContinueReading: () -> Unit,
    onOpenSeries: (MangaSeries) -> Unit,
    hideNsfwCategories: Boolean = false,
    onOpenCategory: (MangaCategory) -> Unit = {},
    onOpenFavorites: () -> Unit = {},
    onOpenRecentImports: () -> Unit = {},
) {
    // 1.10.0 one-page homepage (Ishar: simple, only one page): compact top
    // bar, Last Reading, ONE recent-imports cover rail, category shortcuts.
    // Everything fits one portrait screen; landscape may scroll a little.
    val context = LocalContext.current
    val localFeatures = remember(context) { LocalUserFeatures(context) }
    val favoriteState = rememberFavoriteTitleState()
    var recentSearches by remember {
        mutableStateOf(localFeatures.getRecentSearches())
    }
    val trimmedQuery = searchQuery.trim()
    LaunchedEffect(trimmedQuery) {
        if (trimmedQuery.isNotBlank()) {
            delay(900)
            localFeatures.addRecentSearch(trimmedQuery)
            recentSearches = localFeatures.getRecentSearches()
        }
    }
    val matches = remember(series, trimmedQuery, searchIndex) {
        if (trimmedQuery.isBlank()) emptyList()
        else if (searchIndex.isNotEmpty()) {
            val term = trimmedQuery.lowercase(Locale.ROOT)
            series.filter { title -> searchIndex[title.identity]?.contains(term) == true }
        } else series.filter { matchesMangaSeriesSearch(it, trimmedQuery) }
    }
    // distinctBy guards the rail's lazy keys
    // against a duplicated identity ever appearing twice in one scope.
    val recentImports = remember(series) {
        recentImportPreview(series, limit = 12).distinctBy { it.identity }
    }
    val recentRailState = rememberLazyListState()
    val categoryCounts = remember(series, hideNsfwCategories) {
        val counts = mutableMapOf<MangaCategory, Int>()
        series.forEach { title ->
            val category = repository.cachedDisplayData(title.identity)?.category ?: repository.categoryFor(title)
            counts[category] = (counts[category] ?: 0) + 1
        }
        counts
    }
    val favoriteCount = remember(series, favoriteState.ids) {
        series.count { it.identity in favoriteState.ids }
    }
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Home", color = MaterialTheme.colorScheme.onSurface, fontSize = 23.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)
                    .semantics { heading() }
            )
            IconButton(
                onClick = {
                    onSearchOpenChange(!searchOpen)
                    if (searchOpen) onSearchQueryChange("")
                },
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Icon(if (searchOpen) Icons.Default.Close else Icons.Default.Search,
                    contentDescription = if (searchOpen) "Close Home search" else "Search Home",
                    tint = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = onRefresh, enabled = !refreshing) {
                if (refreshing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                else Icon(Icons.Default.Refresh, contentDescription = "Refresh Library", tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(3.dp))
                Text(if (refreshing) "Scan" else "Refresh", color = MaterialTheme.colorScheme.primary, fontSize = 11.sp)
            }
        }
        if (lastSuccessfulRefreshAt > 0L) {
            Text(
                "Last successful refresh · ${formatRecency(lastSuccessfulRefreshAt)}",
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp
            )
        }
        InstantSearchField(visible = searchOpen, value = searchQuery, onValueChange = onSearchQueryChange)
        if (searchOpen && searchQuery.isBlank() && recentSearches.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Recent searches", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    recentSearches.forEach { term ->
                        TextButton(onClick = { onSearchQueryChange(term) }, modifier = Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainer)) {
                            Text(term, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                        }
                    }
                    TextButton(onClick = {
                        localFeatures.clearRecentSearches()
                        recentSearches = emptyList()
                    }) { Text("Clear", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
        if (trimmedQuery.isNotBlank()) {
            Text(
                "Results · ${matches.size} titles", color = MaterialTheme.colorScheme.onSurface,
                fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { heading() }
            )
            if (matches.isEmpty()) {
                Text("No titles, sources, or chapter numbers match “$trimmedQuery”. Try a shorter title or chapter number.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            } else {
                matches.forEach { entry ->
                    TitleSearchResultCard(
                        entry, repository,
                        favorite = entry.identity in favoriteState.ids,
                        onToggleFavorite = { favoriteState.toggle(entry.identity) },
                        onClick = { onOpenSeries(entry) }
                    )
                }
            }
        } else {
            when {
                recentBook != null -> FeaturedCard(recentBook, repository) { onContinueReading() }
                loading -> Box(Modifier.fillMaxWidth().height(130.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = MaterialTheme.colorScheme.primary) }
                !recentHistoryLoaded -> Card(shape = RoundedCornerShape(8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), modifier = Modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(defaultElevation = 0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) ) {
                    Row(Modifier.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(11.dp))
                        Text("Restoring saved reading activity…", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    }
                }
                else -> Card(shape = RoundedCornerShape(8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), modifier = Modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(defaultElevation = 0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) ) {
                    Row(Modifier.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.width(11.dp))
                        Column {
                            Text("Nothing read yet", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("Open a chapter; your saved position will appear here.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                        }
                    }
                }
            }
            if (series.isEmpty() && !loading) {
                EmptyLibrary()
            } else if (series.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Categories", color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 17.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() }
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ACTIVE_MANGA_CATEGORIES
                            .filter { !hideNsfwCategories || !it.isNsfw }
                            .forEach { category ->
                                val count = categoryCounts[category] ?: 0
                                Card(
                                    onClick = { onOpenCategory(category) },
                                    enabled = count > 0,
                                    shape = RoundedCornerShape(8.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                                                        modifier = Modifier.weight(1f)
                                        .semantics {
                                            contentDescription = "Open ${category.displayName} category, $count titles"
                                        }
                                ) {
                                    Column(
                                        Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            category.displayName, color = MaterialTheme.colorScheme.onSurface,
                                            fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            "$count", color = MaterialTheme.colorScheme.primary,
                                            fontSize = 12.sp, style = TextStyle(fontFeatureSettings = "tnum")
                                        )
                                    }
                                }
                            }
                        Card(
                            onClick = onOpenFavorites,
                            enabled = favoriteCount > 0,
                            shape = RoundedCornerShape(8.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                                        modifier = Modifier.weight(1f)
                                .semantics { contentDescription = "Open Favorites, $favoriteCount titles" }
                        ) {
                            Column(
                                Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    "Favorites", color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "$favoriteCount", color = MaterialTheme.colorScheme.primary,
                                    fontSize = 12.sp, style = TextStyle(fontFeatureSettings = "tnum")
                                )
                            }
                        }
                    }
                }
            }
            if (continueRail.isNotEmpty()) {
                val continueRailState = rememberLazyListState()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Lanjut membaca", color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 17.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() }
                    )
                    RailWithFloatingArrows(
                        state = continueRailState,
                        leftLabel = "Scroll continue reading left",
                        rightLabel = "Scroll continue reading right",
                        arrowCenterOffset = (-21).dp
                    ) {
                        androidx.compose.foundation.lazy.LazyRow(
                            state = continueRailState,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(end = 4.dp)
                        ) {
                            itemsIndexed(
                                continueRail,
                                key = { index, entry -> "home-continue-${entry.first.identity}-$index" },
                                contentType = { _, _ -> "home-continue-cover" }
                            ) { index, (entry, progress) ->
                                val fraction = if (progress.book.pageCount > 1) {
                                    progress.pageIndex.toFloat() / (progress.book.pageCount - 1)
                                } else 1f
                                Column(
                                    modifier = Modifier.width(96.dp)
                                        .clickable { onResumeProgress(progress) }
                                        .semantics {
                                            contentDescription =
                                                "Continue reading ${entry.title}, ${progress.book.chapter}"
                                        }
                                ) {
                                    Box {
                                        MangaCover(
                                            progress.book, repository,
                                            Modifier.width(96.dp).height(144.dp),
                                            radius = 3.dp, maxDimension = 480,
                                        )
                                        TitleProgressBadge(entry, repository, Modifier.align(Alignment.TopStart).padding(4.dp))
                                    }
                                    Spacer(Modifier.height(5.dp))
                                    Box(
                                        Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                    ) {
                                        Box(
                                            Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(4.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(MaterialTheme.colorScheme.primary)
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        entry.title, color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${progress.book.chapter} · page ${progress.pageIndex + 1}/${progress.book.pageCount}",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 11.sp, lineHeight = 14.sp,
                                        style = TextStyle(fontFeatureSettings = "tnum"),
                                        maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (recentImports.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Recent imports", color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 17.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f).semantics { heading() }
                        )
                        // 1.11.5: full "See all" page for this rail.
                        TextButton(
                            onClick = onOpenRecentImports,
                            modifier = Modifier.semantics { contentDescription = "See all recent imports" }
                        ) {
                            Text("Lihat semua", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                        }
                    }
                    RailWithFloatingArrows(
                        state = recentRailState,
                        leftLabel = "Scroll recent imports left",
                        rightLabel = "Scroll recent imports right"
                    ) {
                        androidx.compose.foundation.lazy.LazyRow(
                            state = recentRailState,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(end = 4.dp)
                        ) {
                            itemsIndexed(
                                recentImports,
                                key = { index, entry -> "home-rail-${entry.identity}-$index" },
                                contentType = { _, _ -> "home-rail-cover" }
                            ) { index, entry ->
                                Column(
                                    modifier = Modifier.width(96.dp)
                                        .clickable { onOpenSeries(entry) }
                                        .semantics { contentDescription = "Open ${entry.title}" }
                                ) {
                                    Box {
                                        val coverBook = entry.chapters.firstOrNull()
                                        if (coverBook != null) {
                                            MangaCover(
                                                coverBook, repository,
                                                Modifier.width(96.dp).height(144.dp),
                                                radius = 3.dp, maxDimension = 480,
                                            )
                                        } else {
                                            Box(Modifier.width(96.dp).height(144.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.surfaceVariant))
                                        }
                                        TitleProgressBadge(entry, repository, Modifier.align(Alignment.TopStart).padding(4.dp))
                                    }
                                    Spacer(Modifier.height(5.dp))
                                    Text(
                                        entry.title, color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis, minLines = 2
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoritesScreen(
    series: List<MangaSeries>,
    repository: MangaRepository,
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
    onOpenSeries: (MangaSeries) -> Unit
) {
    val favoriteState = rememberFavoriteTitleState()
    val favorites = remember(series, favoriteState.ids) {
        series.filter { it.identity in favoriteState.ids }
            .sortedBy { it.title.lowercase(Locale.ROOT) }
    }
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Home", tint = MaterialTheme.colorScheme.onSurface)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    "Favorites", color = MaterialTheme.colorScheme.onSurface, fontSize = 22.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() }
                )
                Text(
                    "${favorites.size} ${if (favorites.size == 1) "title" else "titles"}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp
                )
            }
        }
        if (favorites.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(18.dp), contentAlignment = Alignment.TopStart) {
                Text("No favorite titles yet. Use the star on a title card to add one.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(
                    favorites,
                    key = { index, title -> "favorites-${title.identity}-$index" },
                    contentType = { _, _ -> "title-card" }
                ) { _, title ->
                    TitleSearchResultCard(
                        title, repository,
                        favorite = true,
                        onToggleFavorite = { favoriteState.toggle(title.identity) },
                        onClick = { onOpenSeries(title) }
                    )
                }
            }
        }
    }
}

/**
 * 1.11.5: full "See all" page for the homepage Recent imports rail — every
 * recent import, newest first, in the rail's own order and with the same
 * item cards and open handler as the rail. Back returns to the homepage.
 * The list state is hoisted per destination (see NavigationDestination),
 * so it attaches to exactly one lazy layout.
 */
@Composable
private fun RecentImportsScreen(
    series: List<MangaSeries>,
    repository: MangaRepository,
    modifier: Modifier = Modifier,
    listState: LazyListState,
    onBack: () -> Unit,
    onOpenSeries: (MangaSeries) -> Unit
) {
    val favoriteState = rememberFavoriteTitleState()
    // The rail's own source and order, without the 12-item cap; distinctBy
    // guards the lazy keys against a duplicated identity ever appearing
    // twice in one scope.
    val allRecentImports = remember(series) {
        recentImportPreview(series, limit = series.size).distinctBy { it.identity }
    }
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Home", tint = MaterialTheme.colorScheme.onSurface)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    "Recent imports", color = MaterialTheme.colorScheme.onSurface, fontSize = 22.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() }
                )
                Text(
                    "${allRecentImports.size} ${if (allRecentImports.size == 1) "title" else "titles"}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp
                )
            }
        }
        if (allRecentImports.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(18.dp), contentAlignment = Alignment.TopStart) {
                Text("No recent imports yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(
                    allRecentImports,
                    key = { index, title -> "recent-imports-${title.identity}-$index" },
                    contentType = { _, _ -> "title-card" }
                ) { _, title ->
                    TitleSearchResultCard(
                        title, repository,
                        favorite = title.identity in favoriteState.ids,
                        onToggleFavorite = { favoriteState.toggle(title.identity) },
                        onClick = { onOpenSeries(title) }
                    )
                }
            }
        }
    }
}

@Composable
private fun MissingChaptersScreen(
    series: List<MangaSeries>,
    repository: MangaRepository,
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
    onOpenSeries: (MangaSeries) -> Unit
) {
    val titlesWithGaps = remember(series) {
        series.mapNotNull { title ->
            val ranges = repository.cachedDisplayData(title.identity)?.missingRanges
                ?: return@mapNotNull null
            ranges.takeIf { it.isNotEmpty() }?.let { title to it }
        }.sortedBy { it.first.title.lowercase(Locale.ROOT) }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to Home", tint = MaterialTheme.colorScheme.onSurface)
                }
                Text(
                    "Missing Chapters",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                "Gaps between whole-number chapters in your Library.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp,
                modifier = Modifier.padding(start = 8.dp, bottom = 4.dp)
            )
        }
        if (titlesWithGaps.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(defaultElevation = 0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) ) {
                    Text(
                        "No missing chapters found.",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            }
        } else {
            itemsIndexed(titlesWithGaps, key = { index, entry -> "missing-${entry.first.identity}-$index" }, contentType = { _, _ -> "row" }) { _, entry ->
                val (title, ranges) = entry
                Card(
                    onClick = { onOpenSeries(title) },
                    shape = RoundedCornerShape(8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth().semantics {
                        contentDescription = "Missing chapters for ${title.title}: ${ranges.joinToString(", ")}"
                    }, elevation = CardDefaults.cardElevation(defaultElevation = 0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) ) {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(title.title, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                        Text(
                            "Missing · ${ranges.joinToString(", ")}",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}

private fun MangaSeries.providerLabel(): String? =
    providerNames.filter(String::isNotBlank).joinToString(", ").takeIf(String::isNotBlank)

@Composable
private fun TitleProgressBadge(series: MangaSeries, repository: MangaRepository, modifier: Modifier = Modifier) {
    val display = repository.cachedDisplayData(series.identity) ?: return
    val percent = display.progressPercent
    val neverOpened = display.neverOpened
    Surface(
        modifier = modifier.semantics {
            contentDescription = if (neverOpened) "Reading progress $percent · never opened" else "Reading progress $percent"
        },
        shape = RoundedCornerShape(50),
        // 1.9.0: one accent only — vermilion container once opened, quiet
        // neutral while never opened; solid so it reads over any cover.
        color = if (neverOpened) MaterialTheme.colorScheme.surfaceVariant
            else MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Text(
            "$percent",
            // 1.10.6: smaller overlay badge (was 18sp, 6/2dp padding);
            // 14sp bold tabular still reads at a glance over cover art.
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
            color = if (neverOpened) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.onPrimaryContainer,
            fontSize = 14.sp,
            style = TextStyle(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun TitleSearchResultCard(
    series: MangaSeries,
    repository: MangaRepository,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Open ${series.title}" }, elevation = CardDefaults.cardElevation(defaultElevation = 0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) ) {
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                series.chapters.firstOrNull()?.let { MangaCover(it, repository, Modifier.width(54.dp).height(72.dp), 9.dp, maxDimension = 256) }
                    ?: Box(Modifier.width(54.dp).height(72.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.surfaceVariant))
                TitleProgressBadge(series, repository, Modifier.align(Alignment.TopStart).padding(4.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(series.title, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${series.chapterCount} ${if (series.chapterCount == 1) "chapter" else "chapters"}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                series.providerLabel()?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            FavoriteStarButton(series.title, favorite, onToggleFavorite)
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun FavoriteStarButton(
    title: String,
    favorite: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onCover: Boolean = false
) {
    IconButton(
        onClick = onToggle,
        enabled = enabled,
        modifier = modifier.size(44.dp).then(
            // 1.10.4 (Ishar: grid favorite didn't read clearly): on cover art
            // the star sits on a contrasting circle — accent container when
            // favorite, near-opaque surface when not — with a hairline ring.
            // 1.10.6: visual circle 34dp inside the unchanged 44dp touch
            // target; the 24dp star icon keeps a 5dp margin all round.
            if (onCover) Modifier.shrunkOverlayCircle(
                diameter = 34.dp,
                color = if (favorite) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                borderColor = MaterialTheme.colorScheme.outline
            )
            else Modifier
        ).semantics {
            contentDescription = if (favorite) "Remove $title from Favorites" else "Add $title to Favorites"
            stateDescription = if (favorite) "Favorite" else "Not a favorite"
        }
    ) {
        Icon(
            if (favorite) Icons.Default.Star else Icons.Default.StarBorder,
            contentDescription = null,
            tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun LocalToolsScreen(
    repository: MangaRepository,
    userFeatures: LocalUserFeatures,
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
    onClearCache: suspend () -> Long,
    onDataRestored: () -> Unit = {},
    importFolderUri: Uri? = null,
    titleCount: Int = 0,
    chapterCount: Int = 0,
    onBusyStart: (String, Int) -> Unit = { _, _ -> },
    onBusyProgress: (Int, Int, String?) -> Unit = { _, _, _ -> },
    onBusyEnd: () -> Unit = {}
) {
    var storage by remember { mutableStateOf(com.ishar.mangahero.data.MangaStorageUsage(0L, 0L, 0L)) }
    var storageLoading by remember { mutableStateOf(true) }
    val toolScope = rememberCoroutineScope()
    val toolContext = LocalContext.current
    var backupStatus by remember { mutableStateOf<String?>(null) }
    var backupBusy by remember { mutableStateOf(false) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        backupBusy = true
        toolScope.launch {
            backupStatus = runCatching {
                withContext(Dispatchers.IO) {
                    toolContext.contentResolver.openOutputStream(uri)?.use { out ->
                        com.ishar.mangahero.data.BackupArchive.write(toolContext, out)
                    } ?: error("Could not open the destination file.")
                }
                "Cadangan tersimpan. Simpan berkas itu di tempat aman."
            }.getOrElse { "Ekspor gagal: ${it.message ?: "unknown error"}" }
            backupBusy = false
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        backupBusy = true
        toolScope.launch {
            backupStatus = runCatching {
                val result = withContext(Dispatchers.IO) {
                    toolContext.contentResolver.openInputStream(uri)?.use { input ->
                        com.ishar.mangahero.data.BackupArchive.read(toolContext, input)
                    } ?: error("Could not open the backup file.")
                }
                userFeatures.reloadFromStorage()
                onDataRestored()
                "Cadangan dipulihkan: ${result.indexFilesRestored} berkas indeks. Perpustakaan dimuat ulang."
            }.getOrElse { "Impor gagal: ${it.message ?: "unknown error"}" }
            backupBusy = false
        }
    }
    LaunchedEffect(repository) {
        runCatching { storage = withContext(Dispatchers.IO) { repository.storageUsage() } }
        storageLoading = false
    }
    var libraryFolderName by remember { mutableStateOf(repository.savedLibraryFolderName()) }
    val libraryFolderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        toolScope.launch {
            val permissionSaved = runCatching {
                toolContext.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }.isSuccess || runCatching {
                toolContext.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.isSuccess
            if (permissionSaved) {
                libraryFolderName = withContext(Dispatchers.IO) { repository.setLibraryFolder(uri) } ?: "Folder terpilih"
            }
        }
    }
    var internalStats by remember { mutableStateOf<com.ishar.mangahero.data.InternalCopyStats?>(null) }
    var purgeConfirmOpen by remember { mutableStateOf(false) }
    var purgeStatus by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(repository) {
        runCatching { internalStats = withContext(Dispatchers.IO) { repository.internalCopyStats() } }
    }
    val weekly = remember(userFeatures) { userFeatures.getWeeklySummary() }
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onSurface) }
            Column(Modifier.weight(1f)) {
                Text("Local tools", color = MaterialTheme.colorScheme.onSurface, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text("Offline, stored on this device", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                // 1.9.0: light + night theme choice (default follows the phone).
                val themeModeState = LocalThemeMode.current
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(defaultElevation = 0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Tema", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("Terang kertas atau malam tinta. Otomatis mengikuti HP; TV selalu malam.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                ThemeMode.AUTO to "Otomatis",
                                ThemeMode.LIGHT to "Terang",
                                ThemeMode.DARK to "Malam"
                            ).forEach { (mode, label) ->
                                FilterChip(
                                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer),
                                    selected = themeModeState.mode == mode,
                                    onClick = { themeModeState.setMode(mode) },
                                    label = { Text(label) },
                                    modifier = Modifier.semantics { contentDescription = "Tema $label" }
                                )
                            }
                        }
                    }
                }
            }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(defaultElevation = 0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("This week", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("${weekly.chapterOpenCount} chapter opens · ${weekly.pageTurnCount} page turns", color = MaterialTheme.colorScheme.primary, fontSize = 14.sp)
                        Text(
                            "$titleCount titles · $chapterCount chapters · ${userFeatures.getFavoriteTitleIds().size} favorites",
                            color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        Text(
                            "${userFeatures.totalCompletedChapterCount()} chapters completed",
                            color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        Text("Counts only — reading time is not tracked.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                        weekly.daily.values.forEach { day ->
                            if (day.chapterOpenCount > 0 || day.pageTurnCount > 0) {
                                Text("${day.date} · ${day.chapterOpenCount} chapters · ${day.pageTurnCount} pages", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                            }
                        }
                        if (weekly.chapterOpenCount == 0 && weekly.pageTurnCount == 0) Text("Reading activity will appear after you open or turn pages.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                    }
                }
            }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(defaultElevation = 0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("Storage", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text(if (storageLoading) "Calculating storage…" else "Library · ${formatStorageBytes(storage.libraryCopiesBytes)}", color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp)
                        if (!storageLoading) {
                            Text("Thumbnail cache · ${formatStorageBytes(storage.thumbnailCacheBytes)}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                            Text("Remaining derived data · ${formatStorageBytes(storage.derivedDataBytes)}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                        }
                        Text("Clear cache removes thumbnail files only. It never clears CBZs, library files, or saved reading data.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                        OutlinedButton(onClick = {
                            toolScope.launch {
                                storageLoading = true
                                onClearCache()
                                storage = withContext(Dispatchers.IO) { repository.storageUsage() }
                                storageLoading = false
                            }
                        }, enabled = !storageLoading) { Text("Clear thumbnail cache", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(defaultElevation = 0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("Cadangan data baca", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("Ekspor progres baca, kategori, favorit, statistik, dan indeks perpustakaan ke satu berkas ZIP di folder pilihanmu. Berkas CBZ tidak ikut — cadangan ini untuk memulihkan data bacamu di perangkat ini atau perangkat baru.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                        backupStatus?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { exportLauncher.launch("manga-hero-backup.zip") },
                                enabled = !backupBusy
                            ) { Text("Ekspor cadangan", color = MaterialTheme.colorScheme.primary) }
                            OutlinedButton(
                                onClick = { importLauncher.launch(arrayOf("application/zip", "application/octet-stream")) },
                                enabled = !backupBusy
                            ) { Text("Impor cadangan", color = MaterialTheme.colorScheme.primary) }
                        }
                    }
                }
            }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(defaultElevation = 0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("Folder perpustakaan", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("Semua judul tinggal di folder ini, disusun per judul. Saat impor, berkas asli DIPINDAHKAN ke sini lalu dibaca dari sana — app tidak menyimpan salinan CBZ di dalamnya. Impor tidak bisa jalan sebelum folder ini dipilih.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                        Text("Folder saat ini: ${libraryFolderName ?: "belum dipilih"}", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                        OutlinedButton(onClick = { libraryFolderLauncher.launch(null) }) { Text("Pilih folder perpustakaan", color = MaterialTheme.colorScheme.primary) }
                    }
                }
            }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(defaultElevation = 0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("Hapus salinan internal", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("Judul lama hasil impor model salin masih menyimpan CBZ di dalam app. Hapus salinan itu beserta entri perpustakaannya untuk membebaskan ruang — berkas aslinya tetap aman di folder sumbermu, dan judul bisa kembali lewat impor ulang (sekarang model pindah). Progres baca Manga Hero untuk judul-judul itu ikut terhapus.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                        purgeStatus?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp) }
                        val stats = internalStats
                        if (stats == null) {
                            Text("Menghitung…", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                        } else if (stats.books == 0) {
                            Text("Tidak ada salinan internal. Semua judul sudah berupa referensi.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                        } else {
                            Text("${stats.books} chapter · ${formatStorageBytes(stats.bytes)} di dalam app", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                            OutlinedButton(onClick = { purgeConfirmOpen = true }) { Text("Hapus salinan internal", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
        }
    }
    if (purgeConfirmOpen) {
        val stats = internalStats
        AlertDialog(
            onDismissRequest = { purgeConfirmOpen = false },
            title = { Text("Hapus salinan internal?") },
            text = {
                Text("${stats?.books ?: 0} chapter (${formatStorageBytes(stats?.bytes ?: 0)}) akan dihapus dari dalam app beserta entri perpustakaan dan progres bacanya. Berkas asli di folder sumbermu TIDAK disentuh. Lanjutkan?")
            },
            confirmButton = {
                TextButton(onClick = {
                    purgeConfirmOpen = false
                    onBusyStart("Menghapus salinan internal", stats?.books ?: 0)
                    toolScope.launch {
                        try {
                            val result = withContext(Dispatchers.IO) {
                                repository.purgeInternalCopies { done, total, name ->
                                    onBusyProgress(done, total, name)
                                }
                            }
                            purgeStatus = buildString {
                                append("Selesai: ${result.removedBooks} chapter terhapus, ${formatStorageBytes(result.freedBytes)} terbebas.")
                                if (result.remainingBooks > 0) append(" ${result.remainingBooks} chapter tidak bisa dihapus dan masih tersimpan di dalam app.")
                            }
                            internalStats = withContext(Dispatchers.IO) { repository.internalCopyStats() }
                            storage = withContext(Dispatchers.IO) { repository.storageUsage() }
                        } catch (error: Exception) {
                            purgeStatus = "Penghapusan berhenti: ${error.message ?: "kesalahan tak dikenal"}"
                        } finally {
                            onBusyEnd()
                        }
                    }
                }) { Text("Hapus", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { purgeConfirmOpen = false }) { Text("Batal") }
            }
        )
    }
}

private fun formatStorageBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kib = bytes / 1024.0
    if (kib < 1024) return "${"%.1f".format(java.util.Locale.ROOT, kib)} KiB"
    val mib = kib / 1024.0
    return "${"%.1f".format(java.util.Locale.ROOT, mib)} MiB"
}


@Composable
private fun LibraryScreen(
    series: List<MangaSeries>,
    recentChapters: List<RecentChapter>,
    listState: LazyListState,
    searchOpen: Boolean,
    searchQuery: String,
    onSearchOpenChange: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    repository: MangaRepository,
    loading: Boolean,
    hideNsfwCategories: Boolean,
    searchIndex: Map<String, String> = emptyMap(),
    displayDataEpoch: Int = 0,
    modifier: Modifier = Modifier,
    onOpenSeries: (MangaSeries) -> Unit,
    onOpenProvider: (String) -> Unit,
    onOpenCategory: (MangaCategory) -> Unit
) {
    var expandedCategories by remember { mutableStateOf<Set<MangaCategory>>(emptySet()) }
    var providersExpanded by remember { mutableStateOf(false) }
    var favoritesExpanded by remember { mutableStateOf(false) }
    val favoriteState = rememberFavoriteTitleState()
    val filteredSeries = remember(series, searchQuery, searchIndex) {
        if (searchQuery.isBlank()) series
        else if (searchIndex.isNotEmpty()) {
            val term = searchQuery.trim().lowercase(Locale.ROOT)
            series.filter { title -> searchIndex[title.identity]?.contains(term) == true }
        } else series.filter { title -> matchesMangaSeriesSearch(title, searchQuery) }
    }
    val favoriteSeries = remember(filteredSeries, favoriteState.ids) {
        filteredSeries.filter { it.identity in favoriteState.ids }
    }
    val providers = filteredSeries.flatMap { it.providerNames }
        .filter(String::isNotBlank)
        .distinctBy { it.lowercase(Locale.ROOT) }
        .sortedBy { it.lowercase(Locale.ROOT) }
    val categoryGroups = remember(filteredSeries, repository, displayDataEpoch) {
        filteredSeries.groupBy { repository.cachedDisplayData(it.identity)?.category ?: repository.categoryFor(it) }
            .let { grouped -> LIBRARY_MANGA_CATEGORIES.associateWith { category -> grouped[category].orEmpty() } }
    }
    val orderedCategoryTitles = remember(categoryGroups) {
        LIBRARY_MANGA_CATEGORIES.associateWith { category ->
            sortAndFilterMangaSeries(categoryGroups[category].orEmpty(), MangaSeriesSort.TitleAscending)
        }
    }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("Library", color = MaterialTheme.colorScheme.onSurface, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    Text("Your manga, organized", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                }
                IconButton(
                    onClick = {
                        onSearchOpenChange(!searchOpen)
                        if (searchOpen) onSearchQueryChange("")
                    },
                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Icon(
                        if (searchOpen) Icons.Default.Close else Icons.Default.Search,
                        contentDescription = if (searchOpen) "Close search" else "Search Library",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(25.dp)
                    )
                }
            }
        }
        item(key = "library-search") {
            InstantSearchField(visible = searchOpen, value = searchQuery, onValueChange = onSearchQueryChange)
        }
        if (filteredSeries.isNotEmpty() && searchQuery.isBlank()) {
            item(key = "library-favorite-header") {
                Card(shape = RoundedCornerShape(8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), modifier = Modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(defaultElevation = 0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) ) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Star, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Favorite", color = MaterialTheme.colorScheme.onSurface, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
                            Text("${favoriteSeries.size} ${if (favoriteSeries.size == 1) "title" else "titles"}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp))
                        }
                        IconButton(
                            onClick = { favoritesExpanded = !favoritesExpanded },
                            modifier = Modifier.size(40.dp).semantics {
                                contentDescription = if (favoritesExpanded) "Collapse Favorite section" else "Expand Favorite section"
                            }
                        ) {
                            Icon(if (favoritesExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            if (favoritesExpanded && favoriteSeries.isEmpty()) {
                item(key = "library-no-favorites") {
                    Text("No favorite titles yet. Use the star on a title card to add one.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                }
            } else if (favoritesExpanded) {
                itemsIndexed(favoriteSeries, key = { index, title -> "library-favorite-${title.identity}-$index" }, contentType = { _, _ -> "row" }) { _, title ->
                    SeriesCard(
                        title, repository, recentChapters,
                        onClick = { onOpenSeries(title) },
                        favorite = true,
                        onToggleFavorite = { favoriteState.toggle(title.identity) }
                    )
                }
            }
            item(key = "library-provider-header") {
                ProviderSectionHeader(
                    count = providers.size,
                    expanded = providersExpanded,
                    onToggleExpanded = { providersExpanded = !providersExpanded }
                )
            }
            if (providersExpanded && providers.isEmpty()) {
                item(key = "library-no-providers") {
                    Text("No provider information available.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                }
            } else if (providersExpanded) providers.forEachIndexed { providerIndex, provider ->
                val titleCount = filteredSeries.count { title ->
                    title.providerNames.any { it.equals(provider, ignoreCase = true) }
                }
                item(key = "provider-${provider.lowercase(Locale.ROOT)}-$providerIndex") {
                    ProviderRow(provider, titleCount) { onOpenProvider(provider) }
                }
            }
        }
        if (searchQuery.isNotBlank()) {
            item(key = "library-search-results") {
                Text("Results · ${filteredSeries.size} titles", color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
            if (filteredSeries.isEmpty()) {
                item { Text("No titles or chapters match “${searchQuery.trim()}”.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, modifier = Modifier.padding(vertical = 12.dp)) }
            } else {
                itemsIndexed(filteredSeries, key = { index, title -> "library-search-${title.identity}-$index" }, contentType = { _, _ -> "row" }) { _, title ->
                    TitleSearchResultCard(
                        title, repository,
                        favorite = title.identity in favoriteState.ids,
                        onToggleFavorite = { favoriteState.toggle(title.identity) },
                        onClick = { onOpenSeries(title) }
                    )
                }
            }
        } else if (filteredSeries.isEmpty()) {
            if (loading && searchQuery.isBlank()) {
                item { Box(Modifier.fillMaxWidth().height(240.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = MaterialTheme.colorScheme.primary) } }
            } else if (searchQuery.isNotBlank()) {
                item { Text("No titles or chapters match “${searchQuery.trim()}”.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, modifier = Modifier.padding(vertical = 12.dp)) }
            } else {
                item { EmptyLibrary() }
            }
        } else {
            LIBRARY_MANGA_CATEGORIES.filter {
                categoryGroups[it].orEmpty().isNotEmpty() && (!hideNsfwCategories || !it.isNsfw)
            }.forEach { category ->
                val titles = categoryGroups[category].orEmpty()
                val isExpanded = category in expandedCategories
                val orderedTitles = orderedCategoryTitles[category].orEmpty()
                item(key = "category-${category.name}") {
                    CategorySectionHeader(
                        category = category,
                        count = titles.size,
                        expanded = isExpanded,
                        onOpenCategory = { onOpenCategory(category) },
                        onToggleExpanded = {
                            expandedCategories = if (isExpanded) {
                                expandedCategories - category
                            } else {
                                expandedCategories + category
                            }
                        }
                    )
                }
                if (isExpanded) {
                    itemsIndexed(orderedTitles, key = { index, mangaSeries -> "${category.name}-${mangaSeries.identity}-$index" }, contentType = { _, _ -> "row" }) { _, mangaSeries ->
                        SeriesCard(
                            mangaSeries, repository, recentChapters,
                            onClick = { onOpenSeries(mangaSeries) },
                            favorite = mangaSeries.identity in favoriteState.ids,
                            onToggleFavorite = { favoriteState.toggle(mangaSeries.identity) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderRow(providerName: String, titleCount: Int, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
            .semantics { contentDescription = "Show titles from $providerName" },
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), elevation = CardDefaults.cardElevation(defaultElevation = 0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(providerName, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text("$titleCount ${if (titleCount == 1) "title" else "titles"}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun ProviderTitlesScreen(
    providerName: String,
    series: List<MangaSeries>,
    repository: MangaRepository,
    recentChapters: List<RecentChapter>,
    lastOpenedAtBySeriesIdentity: Map<String, Long>,
    modifier: Modifier = Modifier,
    listState: LazyListState,
    sortOption: MangaSeriesSort,
    onSortChange: (MangaSeriesSort) -> Unit,
    onBack: () -> Unit,
    onOpenSeries: (MangaSeries) -> Unit
) {
    val favoriteState = rememberFavoriteTitleState()
    var openMenu by remember(providerName) { mutableStateOf<CategoryGridMenu?>(null) }
    val providerSeries = remember(providerName, series) {
        series.filter { title -> title.providerNames.any { it.equals(providerName, ignoreCase = true) } }
    }
    val visibleSeries = remember(providerSeries, sortOption, lastOpenedAtBySeriesIdentity) {
        sortAndFilterMangaSeries(providerSeries, sortOption, lastOpenedAtBySeriesIdentity)
    }
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to providers", tint = MaterialTheme.colorScheme.onSurface)
            }
            Column(Modifier.weight(1f)) {
                Text(providerName, color = MaterialTheme.colorScheme.onSurface, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${providerSeries.size} ${if (providerSeries.size == 1) "title" else "titles"}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            }
            Box {
                IconButton(
                    onClick = { openMenu = if (openMenu == CategoryGridMenu.Sort) null else CategoryGridMenu.Sort },
                    modifier = Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)
                ) { Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort titles: ${sortOption.displayName}", tint = MaterialTheme.colorScheme.primary) }
                DropdownMenu(expanded = openMenu == CategoryGridMenu.Sort, onDismissRequest = { openMenu = null }, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    MangaSeriesSort.values().forEach { option ->
                        TextButton(onClick = { onSortChange(option); openMenu = null }) {
                            Text(if (sortOption == option) "✓ ${option.displayName}" else option.displayName, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        }
        if (visibleSeries.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(18.dp), contentAlignment = Alignment.TopStart) {
                Text("No titles from this provider.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(visibleSeries, key = { index, title -> "provider-title-${title.identity}-$index" }, contentType = { _, _ -> "row" }) { _, title ->
                    SeriesCard(
                        title, repository, recentChapters,
                        onClick = { onOpenSeries(title) },
                        favorite = title.identity in favoriteState.ids,
                        onToggleFavorite = { favoriteState.toggle(title.identity) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryGridScreen(
    category: MangaCategory,
    series: List<MangaSeries>,
    repository: MangaRepository,
    lastOpenedAtBySeriesIdentity: Map<String, Long>,
    modifier: Modifier = Modifier,
    allSeries: List<MangaSeries>,
    unopenedOnly: Boolean,
    onUnopenedOnlyChange: (Boolean) -> Unit,
    sortOption: MangaSeriesSort,
    gridState: LazyGridState,
    listState: LazyListState,
    displayMode: CategoryDisplayMode,
    restoreAnchorKey: String?,
    restoreAnchorIndex: Int,
    restoreScrollOffset: Int,
    restoreAnchorPending: Boolean,
    onAnchorRestored: () -> Unit,
    onSortChange: (MangaSeriesSort) -> Unit,
    onDisplayModeChange: (CategoryDisplayMode) -> Unit,
    hideNsfwCategories: Boolean,
    busy: Boolean,
    onBack: () -> Unit,
    onOpenSeries: (MangaSeries) -> Unit,
    onMergeTitles: suspend (List<MangaSeries>, String, List<MangaBook>) -> Boolean,
    onRemoveTitles: (List<MangaSeries>) -> Unit,
    onEditCategories: (List<MangaSeries>, MangaCategory) -> Unit
) {
    val favoriteState = rememberFavoriteTitleState()
    var openMenu by remember(category) { mutableStateOf<CategoryGridMenu?>(null) }
    var selectionMode by remember(category) { mutableStateOf(false) }
    var selectedIds by remember(category) { mutableStateOf<Set<String>>(emptySet()) }
    var showMergePreview by remember(category) { mutableStateOf(false) }
    var showRemovePreview by remember(category) { mutableStateOf(false) }
    var showBulkCategoryPicker by remember(category) { mutableStateOf(false) }
    var mergeError by remember(category) { mutableStateOf<String?>(null) }
    var merging by remember(category) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val categorySeries = if (hideNsfwCategories && category.isNsfw) emptyList() else series
    val visibleSeries = sortAndFilterMangaSeries(
        categorySeries.filter { title -> !unopenedOnly || !repository.hasTitleBeenOpened(title) },
        sortOption,
        lastOpenedAtBySeriesIdentity
    )
    LaunchedEffect(restoreAnchorPending, restoreAnchorKey, restoreAnchorIndex, restoreScrollOffset, visibleSeries, displayMode) {
        if (!restoreAnchorPending || displayMode != CategoryDisplayMode.Grid) return@LaunchedEffect
        withFrameNanos { }
        if (visibleSeries.isEmpty()) {
            onAnchorRestored()
            return@LaunchedEffect
        }
        val keyedIndex = restoreAnchorKey?.let { anchorKey ->
            visibleSeries.withIndex().indexOfFirst { (index, series) ->
                "category-grid-${category.name}-${series.identity}-$index" == anchorKey
            }
        }?.takeIf { it >= 0 }
        val restoreIndex = keyedIndex ?: restoreAnchorIndex.coerceIn(0, visibleSeries.lastIndex)
        gridState.scrollToItem(restoreIndex, restoreScrollOffset.coerceAtLeast(0))
        withFrameNanos { }
        onAnchorRestored()
    }
    val selectedSeries = visibleSeries.filter { it.identity in selectedIds }
    fun toggleSelection(identity: String) {
        val next = if (identity in selectedIds) selectedIds - identity else selectedIds + identity
        selectedIds = next
        if (next.isEmpty()) selectionMode = false
    }
    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(bottom = if (selectionMode) 70.dp else 0.dp)) {
            Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Library", tint = MaterialTheme.colorScheme.onSurface)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(category.displayName, color = MaterialTheme.colorScheme.onSurface, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                        Text(
                            if (unopenedOnly) "${visibleSeries.size} unopened · ${categorySeries.size} ${if (categorySeries.size == 1) "title" else "titles"}"
                            else "${categorySeries.size} ${if (categorySeries.size == 1) "title" else "titles"}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                    Box {
                        IconButton(
                            onClick = { openMenu = if (openMenu == CategoryGridMenu.Sort) null else CategoryGridMenu.Sort },
                            modifier = Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)
                        ) { Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort titles: ${sortOption.displayName}", tint = MaterialTheme.colorScheme.primary) }
                        DropdownMenu(expanded = openMenu == CategoryGridMenu.Sort, onDismissRequest = { openMenu = null }, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                            MangaSeriesSort.values().forEach { option ->
                                TextButton(onClick = { onSortChange(option); openMenu = null }) {
                                    Text(if (sortOption == option) "✓ ${option.displayName}" else option.displayName, color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Box {
                        IconButton(
                            onClick = { openMenu = if (openMenu == CategoryGridMenu.Filter) null else CategoryGridMenu.Filter },
                            modifier = Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)
                                .semantics { contentDescription = "Filter titles: ${if (unopenedOnly) "Unopened only" else "All titles"}" }
                        ) {
                            Icon(Icons.Default.Tune, contentDescription = null, tint = if (unopenedOnly) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary)
                        }
                        DropdownMenu(expanded = openMenu == CategoryGridMenu.Filter, onDismissRequest = { openMenu = null }, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                            TextButton(onClick = {
                                selectedIds = emptySet()
                                selectionMode = false
                                onUnopenedOnlyChange(false)
                                openMenu = null
                            }) {
                                Text(if (unopenedOnly) "All titles" else "✓ All titles", color = MaterialTheme.colorScheme.onSurface)
                            }
                            TextButton(onClick = {
                                selectedIds = emptySet()
                                selectionMode = false
                                onUnopenedOnlyChange(true)
                                openMenu = null
                            }) {
                                Text(if (unopenedOnly) "✓ Unopened titles" else "Unopened titles", color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Box {
                        IconButton(
                            onClick = { openMenu = if (openMenu == CategoryGridMenu.View) null else CategoryGridMenu.View },
                            modifier = Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)
                                .semantics { contentDescription = "Category display: ${displayMode.name}" }
                        ) {
                            Icon(if (displayMode == CategoryDisplayMode.Grid) Icons.Default.GridView else Icons.Default.ViewList,
                                contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                        DropdownMenu(expanded = openMenu == CategoryGridMenu.View, onDismissRequest = { openMenu = null }, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                            CategoryDisplayMode.values().forEach { mode ->
                                TextButton(onClick = { onDisplayModeChange(mode); openMenu = null }) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(if (mode == CategoryDisplayMode.Grid) Icons.Default.GridView else Icons.Default.ViewList,
                                            contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(if (displayMode == mode) "✓ ${mode.name}" else mode.name, color = MaterialTheme.colorScheme.onSurface)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (visibleSeries.isEmpty()) {
                Box(Modifier.fillMaxWidth().weight(1f).padding(18.dp), contentAlignment = Alignment.TopStart) {
                    Text(
                        if (unopenedOnly && categorySeries.isNotEmpty()) "No unopened titles in this category."
                        else "No titles in this category yet.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (displayMode == CategoryDisplayMode.Grid) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 148.dp),
                    state = gridState,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = if (selectionMode) 132.dp else 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    gridItemsIndexed(visibleSeries, key = { index, series -> "category-grid-${category.name}-${series.identity}-$index" }, contentType = { _, _ -> "grid-card" }) { _, mangaSeries ->
                        SeriesGridCard(
                            mangaSeries,
                            repository,
                            favorite = mangaSeries.identity in favoriteState.ids,
                            onToggleFavorite = { favoriteState.toggle(mangaSeries.identity) },
                            selected = mangaSeries.identity in selectedIds,
                            selectionMode = selectionMode,
                            onClick = {
                                if (selectionMode) toggleSelection(mangaSeries.identity) else onOpenSeries(mangaSeries)
                            },
                            onLongPress = {
                                if (!selectionMode) {
                                    selectionMode = true
                                    selectedIds = setOf(mangaSeries.identity)
                                } else toggleSelection(mangaSeries.identity)
                            },
                            onSelect = { toggleSelection(mangaSeries.identity) }
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = if (selectionMode) 132.dp else 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(visibleSeries, key = { index, title -> "category-list-${category.name}-${title.identity}-$index" }, contentType = { _, _ -> "row" }) { _, mangaSeries ->
                        CategoryListCard(
                            mangaSeries = mangaSeries,
                            repository = repository,
                            favorite = mangaSeries.identity in favoriteState.ids,
                            onToggleFavorite = { favoriteState.toggle(mangaSeries.identity) },
                            selected = mangaSeries.identity in selectedIds,
                            selectionMode = selectionMode,
                            onClick = {
                                if (selectionMode) toggleSelection(mangaSeries.identity) else onOpenSeries(mangaSeries)
                            },
                            onLongPress = {
                                if (!selectionMode) {
                                    selectionMode = true
                                    selectedIds = setOf(mangaSeries.identity)
                                } else toggleSelection(mangaSeries.identity)
                            },
                            onSelect = { toggleSelection(mangaSeries.identity) }
                        )
                    }
                }
            }
        }
        if (selectionMode) {
            Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding(), color = MaterialTheme.colorScheme.surfaceContainer, shadowElevation = 0.dp) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("${selectedSeries.size} selected", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        TextButton(
                            onClick = { selectedIds = visibleSeries.mapTo(mutableSetOf()) { it.identity }; selectionMode = true },
                            enabled = visibleSeries.isNotEmpty() && !busy,
                            modifier = Modifier.semantics { contentDescription = "Select all visible titles" }
                        ) { Text("Select all", color = MaterialTheme.colorScheme.primary) }
                        IconButton(onClick = { selectionMode = false; selectedIds = emptySet() }, modifier = Modifier.size(38.dp).semantics { contentDescription = "Cancel title selection" }) {
                            Icon(Icons.Default.Close, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        OutlinedButton(
                        onClick = { showBulkCategoryPicker = true },
                        enabled = selectedSeries.isNotEmpty() && !busy,
                        modifier = Modifier.weight(1f).semantics { contentDescription = "Edit category for selected titles" },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 5.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(3.dp))
                        Text("Category", color = MaterialTheme.colorScheme.primary)
                    }
                    OutlinedButton(
                        onClick = { showRemovePreview = true },
                        enabled = selectedSeries.isNotEmpty() && !busy,
                        modifier = Modifier.weight(1f).semantics { contentDescription = "Remove selected titles from Library" },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 5.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(3.dp))
                        Text("Remove", color = MaterialTheme.colorScheme.primary)
                    }
                    OutlinedButton(
                        onClick = { mergeError = null; showMergePreview = true },
                        enabled = selectedSeries.size >= 2 && !busy,
                        modifier = Modifier.weight(1f).semantics { contentDescription = "Combine selected titles" },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 5.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(4.dp))
                        Text("Combine", color = MaterialTheme.colorScheme.primary)
                    }
                    }
                }
            }
        }
    }
    if (showMergePreview) {
        MergeTitlesDialog(
            selectedTitles = selectedSeries,
            allTitles = allSeries,
            merging = merging,
            error = mergeError,
            onDismiss = { if (!merging) showMergePreview = false },
            onConfirm = { displayTitle, copiesToDelete ->
                scope.launch {
                    merging = true
                    val ok = runCatching { onMergeTitles(selectedSeries, displayTitle, copiesToDelete) }.getOrDefault(false)
                    merging = false
                    if (ok) {
                        showMergePreview = false
                        selectionMode = false
                        selectedIds = emptySet()
                        mergeError = null
                    } else mergeError = "Could not combine these titles. Choose a name not used by an unselected title and try again."
                }
            }
        )
    }
    if (showBulkCategoryPicker) {
        BulkCategoryPickerDialog(
            selectedCount = selectedSeries.size,
            current = category,
            onDismiss = { showBulkCategoryPicker = false },
            onSave = { target ->
                onEditCategories(selectedSeries, target)
                showBulkCategoryPicker = false
                selectionMode = false
                selectedIds = emptySet()
            }
        )
    }
    if (showRemovePreview) {
        AlertDialog(
            onDismissRequest = { showRemovePreview = false },
            title = { Text("Remove selected titles?") },
            text = {
                Text("Permanently remove ${selectedSeries.size} selected title(s) and ${selectedSeries.sumOf { it.allChapters.size }} chapter CBZ file(s)? For titles referenced from your folder, the source CBZ files there are deleted too. Saved reading progress is removed. This cannot be undone.")
            },
            confirmButton = {
                TextButton(onClick = {
                    onRemoveTitles(selectedSeries)
                    showRemovePreview = false
                    selectionMode = false
                    selectedIds = emptySet()
                }) { Text("Remove permanently") }
            },
            dismissButton = { TextButton(onClick = { showRemovePreview = false }) { Text("Cancel") } }
        )
    }
}

private fun copyKeeperKey(book: MangaBook): String =
    runCatching { book.file.canonicalPath }.getOrDefault(book.file.absolutePath)

/** Keeper choice for duplicate chapters: one radio per physical copy, so the user
 *  decides which copy survives and which are deleted. Shared by Combine and the
 *  title page resolver. */
@Composable
private fun DuplicateCopyPicker(
    groups: List<List<MangaBook>>,
    keepers: Map<Int, String>,
    onKeeperChange: (Int, MangaBook) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        groups.forEachIndexed { index, group ->
            val label = group.firstOrNull()?.let { book ->
                book.chapterName?.takeIf(String::isNotBlank) ?: book.chapterNumber?.takeIf(String::isNotBlank) ?: book.chapter
            } ?: "Chapter"
            Text(label, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            group.forEach { book ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { onKeeperChange(index, book) }
                ) {
                    RadioButton(selected = keepers[index] == copyKeeperKey(book), onClick = { onKeeperChange(index, book) })
                    Text(
                        "${book.sourceProvider ?: book.file.name} · ${formatStorageBytes(book.file.length())} · ${book.pageCount} pages · ${formatRecency(book.file.lastModified())}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, lineHeight = 14.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun ResolveDuplicatesDialog(
    series: MangaSeries,
    groups: List<List<MangaBook>>,
    onDismiss: () -> Unit,
    onConfirm: (List<MangaBook>) -> Unit
) {
    var keepers by remember(series.identity, groups) {
        mutableStateOf(groups.mapIndexed { index, group -> index to copyKeeperKey(group.first()) }.toMap())
    }
    val copiesToDelete = groups.flatMapIndexed { index, group ->
        group.filter { copyKeeperKey(it) != keepers[index] }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Resolve duplicates") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("Choose the copy to keep for each duplicate chapter of ${series.title}.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                DuplicateCopyPicker(groups, keepers) { index, book -> keepers = keepers + (index to copyKeeperKey(book)) }
                Text("${copiesToDelete.size} cop(ies) (${formatStorageBytes(copiesToDelete.sumOf { it.file.length() })}) will be permanently deleted.", color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(copiesToDelete) }, enabled = copiesToDelete.isNotEmpty()) {
                Text("Delete duplicates", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun MergeTitlesDialog(
    selectedTitles: List<MangaSeries>,
    allTitles: List<MangaSeries>,
    merging: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onConfirm: (String, List<MangaBook>) -> Unit
) {
    var displayTitle by remember(selectedTitles.map { it.identity }) { mutableStateOf(selectedTitles.firstOrNull()?.title.orEmpty()) }
    val books = selectedTitles.flatMap { it.allChapters }
    val conflicts = equivalentMangaBookGroups(books).filter { it.size > 1 }
    var keepers by remember(selectedTitles.map { it.identity }) {
        mutableStateOf(conflicts.mapIndexed { index, group -> index to copyKeeperKey(group.first()) }.toMap())
    }
    val copiesToDelete = conflicts.flatMapIndexed { index, group ->
        group.filter { copyKeeperKey(it) != keepers[index] }
    }
    val sources = books.map { "${it.sourceMangaFolder ?: "Unknown source"} · ${it.sourceProvider ?: "Unknown provider"}" }.distinct()
    val normalizedIdentity = "title:${displayTitle.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)}"
    val collision = allTitles.firstOrNull { it.identity == normalizedIdentity && selectedTitles.none { selected -> selected.identity == it.identity } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Combine preview") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("${selectedTitles.size} titles · ${books.size} chapter file(s) · ${books.size - conflicts.sumOf { it.size - 1 }} logical chapters", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                OutlinedTextField(value = displayTitle, onValueChange = { displayTitle = it.take(120) }, label = { Text("Display title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Use a selected title name or type a custom name.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                selectedTitles.forEach { selected ->
                    TextButton(onClick = { displayTitle = selected.title }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 0.dp)) {
                        Text("Use ${selected.title}", color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                collision?.let { Text("That name is already used by unselected title ${it.title}.", color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
                Text("Provider/source identities stay attached. The merge changes only display metadata; no CBZ or Library file is moved or deleted.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                if (sources.isNotEmpty()) Text("Sources retained: ${sources.take(16).joinToString("; ")}${if (sources.size > 16) "; +${sources.size - 16} more" else ""}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, lineHeight = 14.sp)
                if (conflicts.isEmpty()) Text("No duplicate chapter names or numbers.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                else {
                    Text("Duplicate chapters — choose the copy to keep for each:", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    DuplicateCopyPicker(conflicts, keepers) { index, book -> keepers = keepers + (index to copyKeeperKey(book)) }
                    Text("${copiesToDelete.size} duplicate cop(ies) (${formatStorageBytes(copiesToDelete.sumOf { it.file.length() })}) will be deleted when you combine. The copies you keep stay untouched.", color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(displayTitle.trim(), copiesToDelete) }, enabled = !merging && selectedTitles.size >= 2 && displayTitle.isNotBlank() && collision == null) {
                Text(if (merging) "Combining…" else "Combine", color = MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !merging) { Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant) } }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SeriesGridCard(
    series: MangaSeries,
    repository: MangaRepository,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onSelect: () -> Unit
) {
    val coverBook = series.chapters.firstOrNull()
    Card(
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = if (selected) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surfaceContainerLow),
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier.fillMaxWidth().combinedClickable(
            onClick = onClick,
            onLongClick = onLongPress
        ).semantics { contentDescription = if (selectionMode) "Select ${series.title}" else "Open ${series.title}" }, elevation = CardDefaults.cardElevation(defaultElevation = 0.dp) ) {
        Column(Modifier.fillMaxWidth().padding(8.dp)) {
            Box {
                if (coverBook != null) {
                    MangaCover(coverBook, repository, Modifier.fillMaxWidth().aspectRatio(0.72f), radius = 3.dp)
                } else {
                    Box(Modifier.fillMaxWidth().aspectRatio(0.72f).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.surfaceVariant))
                }
                TitleProgressBadge(series, repository, Modifier.align(Alignment.TopStart).padding(5.dp))
                if (selectionMode) {
                    Checkbox(checked = selected, onCheckedChange = { onSelect() }, modifier = Modifier.align(Alignment.TopEnd).semantics {
                        contentDescription = if (selected) "Deselect ${series.title}" else "Select ${series.title}"
                    })
                } else {
                    FavoriteStarButton(series.title, favorite, onToggleFavorite, Modifier.align(Alignment.TopEnd), onCover = true)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(series.title, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, minLines = 2)
            Text("${series.chapterCount} ${if (series.chapterCount == 1) "chapter" else "chapters"}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            series.providerLabel()?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Spacer(Modifier.height(6.dp))
            repository.categoryFor(series).takeIf { it in ACTIVE_MANGA_CATEGORIES }?.let { category ->
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
                    Text(category.displayName.uppercase(), modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.primary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CategoryListCard(
    mangaSeries: MangaSeries,
    repository: MangaRepository,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onSelect: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = if (selected) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surfaceContainerLow),
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongPress)
            .semantics { contentDescription = if (selectionMode) "Select ${mangaSeries.title}" else "Open ${mangaSeries.title}" }, elevation = CardDefaults.cardElevation(defaultElevation = 0.dp) ) {
        Row(Modifier.fillMaxWidth().padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                mangaSeries.chapters.firstOrNull()?.let {
                    MangaCover(it, repository, Modifier.width(54.dp).height(72.dp), radius = 3.dp, maxDimension = 256)
                } ?: Box(Modifier.width(54.dp).height(72.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant))
                TitleProgressBadge(mangaSeries, repository, Modifier.align(Alignment.TopStart).padding(4.dp))
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(mangaSeries.title, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${mangaSeries.chapterCount} ${if (mangaSeries.chapterCount == 1) "chapter" else "chapters"}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                mangaSeries.providerLabel()?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                repository.categoryFor(mangaSeries).takeIf { it in ACTIVE_MANGA_CATEGORIES }?.let { category ->
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
                        Text(category.displayName.uppercase(), modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp), color = MaterialTheme.colorScheme.primary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (selectionMode) {
                Checkbox(checked = selected, onCheckedChange = { onSelect() }, modifier = Modifier.semantics {
                    contentDescription = if (selected) "Deselect ${mangaSeries.title}" else "Select ${mangaSeries.title}"
                })
            } else {
                FavoriteStarButton(mangaSeries.title, favorite, onToggleFavorite)
                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun LibrarySearchField(value: String, onValueChange: (String) -> Unit) {
    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceContainer, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Search, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                modifier = Modifier.weight(1f).semantics { contentDescription = "Search titles, providers or chapter numbers" },
                textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                decorationBox = { innerTextField ->
                    Box {
                        if (value.isEmpty()) Text("Search titles or chapters", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                        innerTextField()
                    }
                }
            )
        }
    }
}

@Composable
private fun InstantSearchField(visible: Boolean, value: String, onValueChange: (String) -> Unit) {
    if (visible) {
        LibrarySearchField(value = value, onValueChange = onValueChange)
    }
}

@Composable
private fun CategorySectionHeader(
    category: MangaCategory,
    count: Int,
    expanded: Boolean,
    onOpenCategory: () -> Unit,
    onToggleExpanded: () -> Unit
) {
    Card(shape = RoundedCornerShape(8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), modifier = Modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(defaultElevation = 0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).clickable(onClick = onOpenCategory),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(category.displayName, color = MaterialTheme.colorScheme.onSurface, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
                    Text("$count ${if (count == 1) "title" else "titles"}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp))
                }
                Icon(Icons.Default.ChevronRight, contentDescription = "Open ${category.displayName} titles", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 6.dp))
            }
            IconButton(onClick = onToggleExpanded, modifier = Modifier.size(40.dp)) {
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse ${category.displayName} titles" else "Expand ${category.displayName} titles",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun FeaturedCard(book: MangaBook, repository: MangaRepository, onOpen: (MangaBook) -> Unit) {
    val started = book.lastPageIndex > 0
    val positionText = if (started) "${book.chapter}  ·  page ${book.lastPageIndex + 1}/${book.pageCount}"
        else "${book.chapter}  ·  ${book.pageCount} pages"
    Card(
        onClick = { onOpen(book) },
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth().semantics {
            contentDescription = (if (started) "Continue reading " else "Start reading ") + "${book.displayTitle}, $positionText"
        },
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MangaCover(book, repository, Modifier.width(100.dp).height(150.dp), radius = 3.dp, maxDimension = 480)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Last reading", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(book.displayTitle, color = MaterialTheme.colorScheme.onSurface, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(5.dp))
                Text(positionText, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, style = TextStyle(fontFeatureSettings = "tnum"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.65f))
                ) {
                    Box(
                        Modifier.fillMaxWidth(book.pageProgress.coerceIn(0f, 1f)).height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { onOpen(book) },
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                    modifier = Modifier.heightIn(min = 42.dp).semantics {
                        contentDescription = (if (started) "Continue reading " else "Start reading ") + book.displayTitle
                    },
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (started) "Continue reading" else "Start reading", color = MaterialTheme.colorScheme.onPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun ProviderSectionHeader(
    count: Int,
    expanded: Boolean,
    onToggleExpanded: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(defaultElevation = 0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text("Provider", color = MaterialTheme.colorScheme.onSurface, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
                Text("$count ${if (count == 1) "provider" else "providers"}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp))
            }
            IconButton(
                onClick = onToggleExpanded,
                modifier = Modifier.size(40.dp).semantics {
                    contentDescription = if (expanded) "Collapse Provider section" else "Expand Provider section"
                }
            ) {
                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun MangaCover(
    book: MangaBook,
    repository: MangaRepository,
    modifier: Modifier,
    radius: androidx.compose.ui.unit.Dp,
    maxDimension: Int = 700,
) {
    // Coil loads covers (cache + cancellation); the icon behind
    // shows while loading or when a cover cannot be decoded.
    Box(
        modifier = modifier.clip(RoundedCornerShape(radius))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.72f), modifier = Modifier.size(30.dp))
        CoilCover(
            book = book,
            repository = repository,
            modifier = Modifier.fillMaxSize(),
            maxDimension = maxDimension,
            contentDescription = "Cover of ${book.title}"
        )
    }
}

@Composable
private fun EmptyLibrary() {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(horizontal = 24.dp, vertical = 34.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(74.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(17.dp))
        Text("Your shelf is waiting", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 19.sp)
        Spacer(Modifier.height(7.dp))
        Text("Choose a folder with the top-bar button, then use Home Refresh to scan all CBZs. Its subfolders are included. Reopening shows your saved Library immediately; all data stays on this device.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 19.sp)
    }
}

@Composable
private fun SeriesCard(
    series: MangaSeries,
    repository: MangaRepository,
    recentChapters: List<RecentChapter>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    favorite: Boolean,
    onToggleFavorite: () -> Unit
) {
    val coverBook = series.chapters.firstOrNull()
    val display = repository.cachedDisplayData(series.identity)
    val category = display?.category ?: repository.categoryFor(series)
    val chapterFiles = series.chapters.mapTo(mutableSetOf()) { it.file.name }
    val lastReadAt = display?.lastReadAt ?: recentChapters.asSequence()
        .filter { it.book.file.name in chapterFiles }
        .maxOfOrNull { it.lastReadAt }
    val latestImport = display?.latestImportModified ?: 0L
    val recency = lastReadAt?.let { "Last read ${formatRecency(it)}" }
        ?: latestImport.takeIf { it > 0L }?.let { "Imported ${formatRecency(it)}" }
        ?: "Recently added"
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(defaultElevation = 0.dp) ) {
        BoxWithConstraints {
            val wide = maxWidth >= 600.dp
            val coverWidth = if (wide) 112.dp else 76.dp
            val coverHeight = if (wide) 154.dp else 104.dp
        Row(Modifier.fillMaxWidth().padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                if (coverBook != null) {
                    MangaCover(coverBook, repository, Modifier.width(coverWidth).height(coverHeight), radius = 3.dp)
                } else {
                    Box(Modifier.width(coverWidth).height(coverHeight).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.surfaceVariant))
                }
                TitleProgressBadge(series, repository, Modifier.align(Alignment.TopStart).padding(5.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(series.title, color = MaterialTheme.colorScheme.onSurface, fontSize = if (wide) 18.sp else 15.sp, lineHeight = if (wide) 22.sp else 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val sourceTitles = series.allChapters.mapNotNull { it.sourceMangaFolder?.takeIf(String::isNotBlank) }.distinct()
                    .filterNot { it.equals(series.title, ignoreCase = true) }
                if (sourceTitles.isNotEmpty()) Text("Sources · ${sourceTitles.take(2).joinToString(", ")}${if (sourceTitles.size > 2) " · +${sourceTitles.size - 2}" else ""}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                series.providerLabel()?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                Spacer(Modifier.height(5.dp))
                Text("${series.chapterCount} ${if (series.chapterCount == 1) "chapter" else "chapters"}  ·  $recency", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (category in ACTIVE_MANGA_CATEGORIES) {
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
                            Text(category.displayName.uppercase(), modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp), color = MaterialTheme.colorScheme.primary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    FavoriteStarButton(series.title, favorite, onToggleFavorite)
                }
            }
        }
        }
    }
}

@Composable
private fun ChapterListScreen(
    series: MangaSeries,
    repository: MangaRepository,
    listState: LazyListState,
    onRefreshSeries: (String?) -> Unit,
    modifier: Modifier = Modifier,
    onOpenChapter: (MangaBook) -> Unit,
    onContinueReading: () -> Unit,
    onDeleteSeries: (MangaSeries) -> Unit,
    onCategorySaved: (MangaSeries) -> Unit = {},
    onResolveDuplicates: (MangaSeries, List<MangaBook>) -> Unit = { _, _ -> },
    onResetTitleProgress: (MangaSeries) -> Unit,
    onDeleteChapter: (MangaBook) -> Unit,
    onDeleteChapters: (List<MangaBook>) -> Unit,
    onKeepCurrentAndNewer: () -> Unit,
    onStartReading: (MangaBook) -> Unit,
    deleting: Boolean,
) {
    var category by remember(series.identity) { mutableStateOf(runCatching { repository.categoryFor(series) }.getOrDefault(MangaCategory.NoCategory)) }
    var showCategoryDialog by remember(series.identity) { mutableStateOf(false) }
    var showResolveDuplicatesDialog by remember(series.identity) { mutableStateOf(false) }
    val context = LocalContext.current
    val userFeatures = remember(context) { LocalUserFeatures(context) }
    val favoriteState = rememberFavoriteTitleState(series.identity)
    var showDeleteDialog by remember(series.identity) { mutableStateOf(false) }
    var showTitleActions by remember(series.identity) { mutableStateOf(false) }
    var showResetProgressDialog by remember(series.identity) { mutableStateOf(false) }
    var showRenameDialog by remember(series.identity) { mutableStateOf(false) }
    var renameText by remember(series.identity) { mutableStateOf(series.title) }
    var renameError by remember(series.identity) { mutableStateOf<String?>(null) }
    var chapterLabelTarget by remember(series.identity) { mutableStateOf<MangaBook?>(null) }
    var chapterLabelText by remember(series.identity) { mutableStateOf("") }
    var chapterToDelete by remember(series.identity) { mutableStateOf<MangaBook?>(null) }
    var chapterSort by remember(series.identity) { mutableStateOf(ChapterListSort.ChapterNumber) }
    var showSortMenu by remember(series.identity) { mutableStateOf(false) }
    var selectionMode by remember(series.identity) { mutableStateOf(false) }
    val chapterListState = listState
    var selectedChapterNames by remember(series.identity) { mutableStateOf<Set<String>>(emptySet()) }
    var showBulkDeleteDialog by remember(series.identity) { mutableStateOf(false) }
    var showKeepCurrentAndNewerDialog by remember(series.identity) { mutableStateOf(false) }
    val savedProgress = remember(series) { runCatching { repository.titleProgress(series) }.getOrNull() }
    val highestReadChapter = remember(series, savedProgress) {
        runCatching { repository.highestReadChapter(series) }.getOrNull() ?: savedProgress?.book
    }
    var completedChapterIds by remember(series.identity) { mutableStateOf(runCatching { userFeatures.getCompletedChapterIds(series.identity) }.getOrDefault(emptySet())) }
    val orderedChapters = remember(series.chapters, chapterSort) { runCatching { sortChapterList(series.chapters, chapterSort) }.getOrDefault(series.chapters) }
    val startChapter = remember(series.chapters) { sortChapterList(series.chapters, ChapterListSort.ChapterNumber).firstOrNull() }
    val selectedChapters = orderedChapters.filter { it.file.name in selectedChapterNames }
    val currentProgressChapterNumber = savedProgress?.book?.let(::parsedChapterNumber)
    val earlierNumberedCopies = remember(series.allChapters, currentProgressChapterNumber) {
        currentProgressChapterNumber?.let { currentNumber ->
            series.allChapters.count { parsedChapterNumber(it)?.let { number -> number < currentNumber } == true }
        } ?: 0
    }
    val missingRanges = remember(series.allChapters) { runCatching { missingChapterRanges(series.allChapters) }.getOrDefault(emptyList()) }
    val missingText = remember(missingRanges) { formatMissingChapterRanges(missingRanges) }
    val duplicateGroups = remember(series.allChapters) {
        runCatching { equivalentMangaBookGroups(series.allChapters).filter { it.size > 1 } }.getOrDefault(emptyList())
    }
    val detailScope = rememberCoroutineScope()
    var showJumpDialog by remember(series.identity) { mutableStateOf(false) }
    var jumpText by remember(series.identity) { mutableStateOf("") }

    if (showResolveDuplicatesDialog) {
        ResolveDuplicatesDialog(
            series = series,
            groups = duplicateGroups,
            onDismiss = { showResolveDuplicatesDialog = false },
            onConfirm = { copies ->
                showResolveDuplicatesDialog = false
                onResolveDuplicates(series, copies)
            }
        )
    }
    if (showCategoryDialog) {
        CategoryPickerDialog(
            current = category,
            onDismiss = { showCategoryDialog = false },
            onSave = { updatedCategory ->
                repository.saveCategory(series, updatedCategory)
                category = updatedCategory
                showCategoryDialog = false
                onCategorySaved(series)
            }
        )
    }
    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false; renameError = null },
            title = { Text("Rename title") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = renameText, onValueChange = { renameText = it.take(120); renameError = null }, label = { Text("Display title") }, singleLine = true)
                    renameError?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val normalizedTitle = renameText.trim().replace(Regex("\\s+"), " ")
                    val newIdentity = "title:${normalizedTitle.lowercase(Locale.ROOT)}"
                    val oldIdentity = series.identity
                    if (repository.renameSeries(series, renameText)) {
                        userFeatures.renameTitleId(oldIdentity, newIdentity)
                        showRenameDialog = false
                        renameError = null
                        onRefreshSeries(newIdentity)
                    } else renameError = "Another Library title already uses that name. Merge preview is required; existing titles were left unchanged."
                }, enabled = renameText.isNotBlank()) { Text("Save", color = MaterialTheme.colorScheme.primary) }
            },
            dismissButton = { TextButton(onClick = { showRenameDialog = false; renameError = null }) { Text("Cancel") } }
        )
    }
    chapterLabelTarget?.let { bookToRename ->
        AlertDialog(
            onDismissRequest = { chapterLabelTarget = null },
            title = { Text("Correct chapter label") },
            text = { OutlinedTextField(value = chapterLabelText, onValueChange = { chapterLabelText = it.take(120) }, label = { Text("Chapter number or label") }, singleLine = true) },
            confirmButton = { TextButton(onClick = { repository.setManualChapterLabel(bookToRename, chapterLabelText); chapterLabelTarget = null; onRefreshSeries(null) }) { Text("Save", color = MaterialTheme.colorScheme.primary) } },
            dismissButton = { TextButton(onClick = { chapterLabelTarget = null }) { Text("Cancel") } }
        )
    }
    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { if (!deleting) showDeleteDialog = false },
            title = { Text("Remove ${series.title} from Library?") },
            text = { Text("Permanently remove the ${series.allChapters.size} chapter file(s) of this title from your library folder and delete the saved reading progress. This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = { showDeleteDialog = false; onDeleteSeries(series) },
                    enabled = !deleting
                ) { Text(if (deleting) "Removing…" else "Remove permanently", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }, enabled = !deleting) { Text("Cancel") }
            }
        )
    }

    if (showResetProgressDialog) {
        AlertDialog(
            onDismissRequest = { if (!deleting) showResetProgressDialog = false },
            title = { Text("Reset progress for ${series.title}?") },
            text = {
                Text("Clear the saved chapter and page position. The title will start from the first chapter next time. Last-opened history and category, Library/source CBZ files, and other titles' progress stay unchanged.")
            },
            confirmButton = {
                TextButton(
                    onClick = { showResetProgressDialog = false; onResetTitleProgress(series) },
                    enabled = !deleting
                ) { Text(if (deleting) "Resetting…" else "Reset progress", color = MaterialTheme.colorScheme.primary) }
            },
            dismissButton = {
                TextButton(onClick = { showResetProgressDialog = false }, enabled = !deleting) { Text("Cancel") }
            }
        )
    }

    chapterToDelete?.let { chapter ->
        val chapterCopies = equivalentMangaBookGroups(series.allChapters)
            .firstOrNull { group -> group.any { copyKeeperKey(it) == copyKeeperKey(chapter) } }?.size ?: 1
        AlertDialog(
            onDismissRequest = { if (!deleting) chapterToDelete = null },
            title = { Text("Delete ${chapter.chapter}?") },
            text = { Text(if (chapterCopies > 1) "Permanently remove this chapter and its saved reading progress. All $chapterCopies copies of this chapter in your library folder are deleted. This cannot be undone." else "Permanently remove this chapter's file from your library folder and delete the saved reading progress. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = { chapterToDelete = null; onDeleteChapter(chapter) }, enabled = !deleting) { Text("Delete permanently", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { chapterToDelete = null }, enabled = !deleting) { Text("Cancel") } }
        )
    }

    if (showBulkDeleteDialog) {
        AlertDialog(
            onDismissRequest = { if (!deleting) showBulkDeleteDialog = false },
            title = { Text("Delete ${selectedChapters.size} selected chapters?") },
            text = {
                Text("Permanently delete these ${selectedChapters.size} selected chapter(s), including all copies of each chapter, and remove saved reading progress. The files are deleted from your library folder. This cannot be undone.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val toDelete = selectedChapters
                        showBulkDeleteDialog = false
                        selectionMode = false
                        selectedChapterNames = emptySet()
                        onDeleteChapters(toDelete)
                    },
                    enabled = !deleting && selectedChapters.isNotEmpty()
                ) { Text("Delete ${selectedChapters.size} permanently", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDeleteDialog = false }, enabled = !deleting) { Text("Cancel") }
            }
        )
    }

    if (showKeepCurrentAndNewerDialog) {
        val currentChapter = savedProgress?.book?.chapter ?: "the current chapter"
        AlertDialog(
            onDismissRequest = { if (!deleting) showKeepCurrentAndNewerDialog = false },
            title = { Text("Remove earlier chapters permanently?") },
            text = { Text("Permanently remove $earlierNumberedCopies numbered chapter file(s) below $currentChapter from your library folder. Keep the current chapter, all higher-numbered chapters, and unnumbered chapters. This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = { showKeepCurrentAndNewerDialog = false; onKeepCurrentAndNewer() },
                    enabled = !deleting && currentProgressChapterNumber != null && earlierNumberedCopies > 0
                ) { Text("Remove earlier chapters", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showKeepCurrentAndNewerDialog = false }, enabled = !deleting) { Text("Cancel") }
            }
        )
    }

    if (showJumpDialog) {
        AlertDialog(
            onDismissRequest = { showJumpDialog = false },
            title = { Text("Jump to chapter") },
            text = {
                OutlinedTextField(
                    value = jumpText,
                    onValueChange = { jumpText = it.filter { ch -> ch.isDigit() || ch == '.' }.take(12) },
                    label = { Text("Chapter number") },
                    singleLine = true,
                    modifier = Modifier.semantics { contentDescription = "Chapter number to jump to" }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = jumpText.toBigDecimalOrNull()
                        if (target != null) {
                            val index = orderedChapters.indexOfFirst { book ->
                                parsedChapterNumber(book)?.let { it >= target } == true
                            }.takeIf { it >= 0 } ?: orderedChapters.lastIndex
                            if (index >= 0) {
                                detailScope.launch {
                                    runCatching { chapterListState.scrollToItem(index + if (missingText.isNotEmpty()) 2 else 1) }
                                }
                            }
                        }
                        showJumpDialog = false
                    },
                    enabled = jumpText.toDoubleOrNull() != null
                ) { Text("Jump", color = MaterialTheme.colorScheme.primary) }
            },
            dismissButton = { TextButton(onClick = { showJumpDialog = false }) { Text("Cancel") } }
        )
    }
    Box(modifier = modifier.fillMaxSize()) {
    LazyColumn(
        state = chapterListState,
        modifier = Modifier.fillMaxSize().padding(bottom = if (selectionMode) 76.dp else 0.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    series.chapters.firstOrNull()?.let { coverBook ->
                        MangaCover(
                            coverBook, repository,
                            Modifier.width(60.dp).height(90.dp),
                            radius = 3.dp, maxDimension = 256,
                        )
                        Spacer(Modifier.width(10.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(series.title, color = MaterialTheme.colorScheme.onSurface, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(
                                "${series.chapterCount} ${if (series.chapterCount == 1) "chapter" else "chapters"}",
                                category.displayName,
                                series.providerLabel()
                            ).joinToString(" · "),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        savedProgress?.let { progress ->
                            Text(
                                "${progress.book.chapter} · page ${progress.pageIndex + 1}/${progress.book.pageCount}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    FavoriteStarButton(
                        series.title,
                        series.identity in favoriteState.ids,
                        { favoriteState.toggle(series.identity) },
                        enabled = !deleting
                    )
                    Spacer(Modifier.width(8.dp))
                    Box {
                        IconButton(onClick = { showTitleActions = true }, enabled = !deleting, modifier = Modifier.size(44.dp).semantics { contentDescription = "More actions for ${series.title}" }) {
                            Icon(Icons.Default.MoreVert, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                        DropdownMenu(expanded = showTitleActions, onDismissRequest = { showTitleActions = false }) {
                            TextButton(onClick = { renameText = series.title; renameError = null; showRenameDialog = true; showTitleActions = false }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp).testTag("title-action-icon-rename"))
                                    Spacer(Modifier.width(7.dp))
                                    Text("Rename title", color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            TextButton(onClick = { showCategoryDialog = true; showTitleActions = false }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp).testTag("title-action-icon-category"))
                                    Spacer(Modifier.width(7.dp))
                                    Text("Edit category", color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            if (duplicateGroups.isNotEmpty()) {
                                TextButton(onClick = { showResolveDuplicatesDialog = true; showTitleActions = false }, enabled = !deleting) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.SwapHoriz, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp).testTag("title-action-icon-resolve-duplicates"))
                                        Spacer(Modifier.width(7.dp))
                                        Text("Resolve duplicates (${duplicateGroups.size})", color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                            TextButton(onClick = { showKeepCurrentAndNewerDialog = true; showTitleActions = false }, enabled = !deleting && currentProgressChapterNumber != null && earlierNumberedCopies > 0) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp).testTag("title-action-icon-keep-earlier"))
                                    Spacer(Modifier.width(7.dp))
                                    Text("Remove earlier chapters", color = MaterialTheme.colorScheme.error)
                                }
                            }
                            if (savedProgress != null) {
                                TextButton(
                                    onClick = { showResetProgressDialog = true; showTitleActions = false },
                                    enabled = !deleting
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Refresh, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp).testTag("title-action-icon-reset-progress"))
                                        Spacer(Modifier.width(7.dp))
                                        Text("Reset progress", color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                            TextButton(onClick = { showDeleteDialog = true; showTitleActions = false }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp).testTag("title-action-icon-remove-library"))
                                    Spacer(Modifier.width(7.dp))
                                    Text("Remove from Library", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    savedProgress?.let { progress ->
                        Button(
                            onClick = onContinueReading,
                            enabled = !deleting,
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                            modifier = Modifier.weight(1f).widthIn(max = 260.dp).heightIn(min = 42.dp).semantics {
                                contentDescription = "Continue reading ${highestReadChapter?.chapter ?: progress.book.chapter}"
                            },
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 9.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("Continue · ${highestReadChapter?.chapter ?: progress.book.chapter}", color = MaterialTheme.colorScheme.onPrimary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (savedProgress == null) {
                        startChapter?.let { firstChapter ->
                            Button(
                                onClick = { onStartReading(firstChapter) },
                                enabled = !deleting,
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                                modifier = Modifier.weight(1f).widthIn(max = 260.dp).heightIn(min = 42.dp).semantics { contentDescription = "Start reading ${firstChapter.chapter}" },
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 9.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(3.dp))
                                Text("Start reading", color = MaterialTheme.colorScheme.onPrimary, fontSize = 11.sp, maxLines = 1)
                            }
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = { jumpText = ""; showJumpDialog = true },
                        enabled = !deleting && orderedChapters.isNotEmpty(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        modifier = Modifier.semantics { contentDescription = "Jump to chapter by number" }
                    ) { Text("Jump", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp) }
                    if (!selectionMode) {
                        TextButton(
                            onClick = { selectionMode = true },
                            enabled = !deleting && orderedChapters.isNotEmpty(),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier.semantics { contentDescription = "Select chapters" }
                        ) { Text("Select", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp) }
                    }
                    Spacer(Modifier.width(8.dp))
                    Box {
                        IconButton(onClick = { showSortMenu = true }, enabled = !deleting, modifier = Modifier.size(44.dp)
                            .clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)
                            .semantics { contentDescription = "Sort chapters: ${chapterSort.displayName}" }) {
                            Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
                        }
                        DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                            ChapterListSort.values().forEach { option ->
                                TextButton(onClick = { chapterSort = option; showSortMenu = false }) {
                                    Text(if (chapterSort == option) "✓ ${option.displayName}" else option.displayName, color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (missingText.isNotEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().clickable {
                        val gapStart = missingRanges.firstOrNull()?.start?.toBigDecimal() ?: return@clickable
                        val nextChapter = orderedChapters.indexOfFirst { book -> parsedChapterNumber(book)?.compareTo(gapStart)?.let { it >= 0 } == true }
                        if (nextChapter >= 0) {
                            val firstChapterRow = 3
                            detailScope.launch { runCatching { chapterListState.scrollToItem(firstChapterRow + nextChapter) } }
                        }
                    }, elevation = CardDefaults.cardElevation(defaultElevation = 0.dp) ) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text("Missing chapters · tap to jump", color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "No imported whole-number chapters for $missingText. Tap to jump to the next available chapter. This checks library files only.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp
                        )
                    }
                }
            }
        }
        itemsIndexed(orderedChapters, key = { index, book -> "chapter-${book.file.absolutePath}-$index" }, contentType = { _, _ -> "row" }) { _, book ->
            ChapterRow(book, repository, onClick = { onOpenChapter(book) },
                onDelete = { chapterToDelete = book }, deleting = deleting,
                selectionMode = selectionMode,
                selected = book.file.name in selectedChapterNames,
                showTitleMetadata = false,
                showCover = false,
                dense = true,
                completed = book.file.name in completedChapterIds,
                onToggleComplete = {
                    val next = book.file.name !in completedChapterIds
                    userFeatures.setChapterCompleted(series.identity, book.file.name, next)
                    completedChapterIds = if (next) completedChapterIds + book.file.name else completedChapterIds - book.file.name
                },
                onEditLabel = {
                    chapterLabelText = book.chapter
                    chapterLabelTarget = book
                },
                onLongPressSelect = {
                    if (!selectionMode) {
                        selectionMode = true
                        selectedChapterNames = setOf(book.file.name)
                    }
                },
                onSelect = {
                    selectedChapterNames = if (book.file.name in selectedChapterNames) {
                        selectedChapterNames - book.file.name
                    } else {
                        selectedChapterNames + book.file.name
                    }
                })
        }
    }
    if (selectionMode) {
        Surface(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding(),
            color = MaterialTheme.colorScheme.surfaceContainer, shadowElevation = 0.dp
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${selectedChapters.size} selected", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                IconButton(onClick = { selectionMode = false; selectedChapterNames = emptySet() }, enabled = !deleting,
                    modifier = Modifier.semantics { contentDescription = "Finish chapter selection" }) {
                    Icon(Icons.Default.Close, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = { selectedChapterNames = orderedChapters.mapTo(mutableSetOf()) { it.file.name }; selectionMode = true },
                    enabled = !deleting && orderedChapters.isNotEmpty(),
                    modifier = Modifier.semantics { contentDescription = "Select all chapters" }) {
                    Icon(Icons.Default.CheckBox, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = { showBulkDeleteDialog = true }, enabled = !deleting && selectedChapters.isNotEmpty(),
                    modifier = Modifier.semantics { contentDescription = "Delete selected chapters" }) {
                    Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
    }
}

@Composable
private fun HistoryScreen(
    history: List<RecentChapter>,
    repository: MangaRepository,
    listState: LazyListState,
    loading: Boolean,
    modifier: Modifier = Modifier,
    onOpenChapter: (MangaBook) -> Unit
) {
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(Modifier.padding(bottom = 5.dp)) {
                Spacer(Modifier.height(4.dp))
                Text("History", color = MaterialTheme.colorScheme.onSurface, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                Text("Recently read chapters · newest first", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            }
        }
        if (history.isNotEmpty()) {
            itemsIndexed(history, key = { index, entry -> "history-${entry.book.file.absolutePath}-$index" }, contentType = { _, _ -> "row" }) { _, entry ->
                ChapterRow(
                    book = entry.book,
                    repository = repository,
                    onClick = { onOpenChapter(entry.book) },
                    trailingText = formatRecency(entry.lastReadAt)
                )
            }
        } else if (!loading) {
            item { EmptyHistory() }
        } else {
            item { Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = MaterialTheme.colorScheme.primary) } }
        }
    }
}

internal fun formatChapterDisplayName(book: MangaBook): String {
    val chapterName = book.chapterName?.trim()?.takeIf(String::isNotBlank)
    val chapterNumber = book.chapterNumber?.trim()?.takeIf(String::isNotBlank)
    if (chapterName == null || chapterNumber == null) return book.chapter
    if (chapterName.equals(chapterNumber, ignoreCase = true)) return chapterName
    val numberAlreadyAtEnd = Regex("(?i)(?:^|\\s)${Regex.escape(chapterNumber)}$").containsMatchIn(chapterName)
    return if (numberAlreadyAtEnd) chapterName else "$chapterName $chapterNumber"
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChapterRow(
    book: MangaBook,
    repository: MangaRepository,
    onClick: () -> Unit,
    trailingText: String? = null,
    onDelete: (() -> Unit)? = null,
    deleting: Boolean = false,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    showTitleMetadata: Boolean = true,
    showCover: Boolean = true,
    completed: Boolean = false,
    onToggleComplete: (() -> Unit)? = null,
    onEditLabel: (() -> Unit)? = null,
    onLongPressSelect: (() -> Unit)? = null,
    dense: Boolean = false,
    onSelect: () -> Unit = {}
) {
    var showOverflow by remember(book.file.absolutePath) { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth().combinedClickable(
            onClick = { if (selectionMode) onSelect() else onClick() },
            onLongClick = { onLongPressSelect?.invoke() }
        ).semantics {
            contentDescription = buildString {
                append(if (selectionMode) "Select " else "Open ")
                append(formatChapterDisplayName(book))
                append(if (completed) ", completed" else ", unread")
                append(", ${book.pageCount} pages")
                if (book.sourceMissing) append(", source missing")
            }
            stateDescription = if (completed) "Completed" else "Unread"
        },
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = if (selected) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surfaceContainerLow), elevation = CardDefaults.cardElevation(defaultElevation = 0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = if (dense) 6.dp else 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (selectionMode) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onSelect() },
                    enabled = !deleting,
                    modifier = Modifier.semantics {
                        contentDescription = if (selected) "Deselect ${book.chapter}" else "Select ${book.chapter}"
                    }
                )
                Spacer(Modifier.width(6.dp))
            }
            if (showCover) {
                MangaCover(book, repository, Modifier.width(if (showTitleMetadata) 48.dp else 40.dp).height(if (showTitleMetadata) 64.dp else 54.dp), radius = 3.dp, maxDimension = 256)
                Spacer(Modifier.width(10.dp))
            }
            // 1.10.0 unread indicator: filled dot unread, check completed.
            Box(Modifier.width(18.dp), contentAlignment = Alignment.Center) {
                if (completed) {
                    Icon(
                        Icons.Default.CheckBox, contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp)
                    )
                } else {
                    Box(
                        Modifier.size(8.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }
            Spacer(Modifier.width(4.dp))
            Column(Modifier.weight(1f)) {
                if (showTitleMetadata) {
                    Text(book.displayTitle, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(3.dp))
                }
                Text(formatChapterDisplayName(book), color = MaterialTheme.colorScheme.onSurface, style = TextStyle(fontFeatureSettings = "tnum"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${book.pageCount} pages", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, style = TextStyle(fontFeatureSettings = "tnum"))
                if (book.sourceMissing) {
                    Text("Sumber tidak ditemukan", color = MaterialTheme.colorScheme.error, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
                if (trailingText != null) Text(trailingText, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            }
            if (!selectionMode && (onDelete != null || onToggleComplete != null)) {
                Box {
                    IconButton(onClick = { showOverflow = true }, enabled = !deleting,
                        modifier = Modifier.semantics { contentDescription = "More actions for ${book.chapter}" }) {
                        Icon(Icons.Default.MoreVert, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                    DropdownMenu(expanded = showOverflow, onDismissRequest = { showOverflow = false }) {
                        onEditLabel?.let { edit ->
                            TextButton(onClick = { showOverflow = false; edit() }) { Text("Correct chapter label", color = MaterialTheme.colorScheme.primary) }
                        }
                        onToggleComplete?.let { toggle ->
                            TextButton(onClick = { toggle(); showOverflow = false }) {
                                Text(if (completed) "Mark unread" else "Mark complete", color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        onDelete?.let { delete ->
                            TextButton(onClick = { showOverflow = false; delete() }, enabled = !deleting) {
                                Text("Delete Library copy", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            } else if (!selectionMode) Icon(Icons.Default.ChevronRight, contentDescription = "Open chapter", tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun EmptyHistory() {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Default.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
        Spacer(Modifier.height(12.dp))
        Text("Nothing read yet", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Spacer(Modifier.height(6.dp))
        Text("Chapters you open will appear here, newest first.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
    }
}

private fun formatRecency(timestamp: Long): String {
    val elapsed = (System.currentTimeMillis() - timestamp).coerceAtLeast(0L)
    return when {
        elapsed < 60_000L -> "Just now"
        elapsed < 3_600_000L -> "${elapsed / 60_000L} min ago"
        elapsed < 86_400_000L -> "${elapsed / 3_600_000L} hr ago"
        else -> "${elapsed / 86_400_000L} days ago"
    }
}

@Composable
private fun BulkCategoryPickerDialog(
    selectedCount: Int,
    current: MangaCategory,
    onDismiss: () -> Unit,
    onSave: (MangaCategory) -> Unit
) {
    var selected by remember(selectedCount, current) {
        mutableStateOf(current.takeIf { it in ACTIVE_MANGA_CATEGORIES })
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit category for $selectedCount titles") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text("Set all selected titles to one category. Choose an option to replace any legacy assignment.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                ACTIVE_MANGA_CATEGORIES.forEach { option ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { selected = option }
                    ) {
                        RadioButton(selected = selected == option, onClick = { selected = option })
                        Text(option.displayName, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { selected?.let(onSave) }, enabled = selected != null) { Text("Save category") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun CategoryPickerDialog(
    current: MangaCategory,
    onDismiss: () -> Unit,
    onSave: (MangaCategory) -> Unit
) {
    var selected by remember(current) {
        mutableStateOf(current.takeIf { it in ACTIVE_MANGA_CATEGORIES })
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit title category") },
        text = {
            Column {
                Text("Choose one of four categories. A saved legacy assignment stays unchanged unless you select a new category.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                ACTIVE_MANGA_CATEGORIES.forEach { option ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        RadioButton(selected = selected == option, onClick = { selected = option })
                        Text(option.displayName, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { selected?.let(onSave) }, enabled = selected != null) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** One line per failed import: the file name and why it failed. A failed import
 * never touches the source file. */
internal fun formatImportFailure(failure: ImportFailure): String =
    "${failure.sourceName}: ${failure.reason}"
