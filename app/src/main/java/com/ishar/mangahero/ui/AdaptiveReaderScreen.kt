package com.ishar.mangahero.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.PowerManager
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ishar.mangahero.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.text.TextStyle
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

private data class LoadedReaderPage(
    val index: Int,
    val bytes: ByteArray,
    val plans: List<AdaptivePagePlan>,
    val hasBytes: Boolean = true
)

// At most two page decodes at once, so fast scrolling can't pile up large allocations.
private val verticalDecodePermits = Semaphore(2)

private fun verticalCacheKey(book: MangaBook, pageIndex: Int, targetWidth: Int) =
    VerticalPageCache.key(book.file.absolutePath, pageIndex, targetWidth)

private suspend fun loadVerticalPage(
    repository: MangaRepository,
    book: MangaBook,
    pageIndex: Int,
    targetWidth: Int
): Bitmap {
    val cacheKey = verticalCacheKey(book, pageIndex, targetWidth)
    VerticalPageCache.get(cacheKey)?.let { return it }
    return withContext(Dispatchers.IO) {
        verticalDecodePermits.withPermit {
            VerticalPageCache.get(cacheKey)?.let { return@withPermit it }
            ensureActive()
            val decoded = decodeVerticalPageForDisplay(repository.readPageBytes(book, pageIndex), targetWidth)
            VerticalPageCache.put(cacheKey, decoded)
            decoded
        }
    }
}
private data class ExternalPage(
    val source: LoadedReaderPage,
    val images: List<Bitmap>,
    val mode: ExternalPresentationMode
)
private data class PhonePage(val source: LoadedReaderPage, val sliceIndex: Int, val image: Bitmap)
// 1.11.2: one prefetched next page (manual horizontal phone paged mode only):
// the next page's bytes + plans plus its first-screen bitmap, with the
// viewports they were planned/decoded for so a stale prefetch is never used.
// bookKey is the chapter the prefetch belongs to: the slot is deliberately
// NOT keyed by book, so a chapter change cannot strand an unrecycled bitmap
// in a discarded state object — the load effect recycles it on the miss path
// instead, and bookKey stops a same-index page from another chapter ever
// being consumed.
private data class PrefetchedNextPage(
    val bookKey: String,
    val data: LoadedReaderPage,
    val page: PhonePage,
    val viewport: IntSize,
    val imageViewport: IntSize
)
// Continuous TV view: the page at the top of the phone plus the pages after it.
private data class TvStrip(val anchor: Int, val mode: ExternalPresentationMode, val images: List<Bitmap>)

/** Dark placeholder for one undecodable TV strip slot; placement is index-based. */
private fun tvPlaceholderBitmap(): Bitmap =
    Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF2A2723.toInt()) }

/**
 * Displays the v2.0.5 horizontal band composite, planned from the phone viewport.
 * TV uses its own maximal-fit band plan, sharing the source page and reading order.
 * Progress is deliberately reported as the original page index, not a slice index.
 * Off-mirror, the image fits the full phone viewport with auto-hiding overlays.
 * While mirrored, controls stay visible and keep their existing reserved margins.
 */
@Composable
fun AdaptiveReaderScreen(
    book: MangaBook,
    repository: MangaRepository,
    step: Int,
    onClose: () -> Unit,
    onRotate180: () -> Unit,
    onStepChange: (Int) -> Unit,
    onChapterBoundary: (Int) -> Unit = {},
    onSliceChange: (Int) -> Unit = {},
    sliceIndex: Int = 0,
    firstUseGestureHint: Boolean = false,
    onGestureHintDismiss: () -> Unit = {},
    chapterOptions: List<MangaBook> = emptyList()
) {
    val key = book.file.absolutePath
    val context = LocalContext.current
    val titleKey = "title:${book.displayTitle.lowercase(Locale.ROOT)}"
    val localFeatures = remember(context) { LocalUserFeatures(context) }
    val hostActivity = remember(context) { context.findActivityOrNull() }
    // 1.11.0: title-scoped, not chapter-scoped — rotate-180 survives chapter
    // changes within the title (was keyed by book file path, so every chapter
    // boundary silently un-flipped). Only the rotate button toggles it; a
    // different titleKey starts un-flipped. titleKey is the same identity
    // readerSettings/autoSwipe already key on, so no data change is needed.
    var rotationFlipped by androidx.compose.runtime.saveable.rememberSaveable(titleKey) { mutableStateOf(false) }
    val originalRequestedOrientation = remember(hostActivity) {
        hostActivity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
    var readerSettings by remember(titleKey) {
        val saved = localFeatures.getReaderSettings(titleKey)
        mutableStateOf(saved.copy(
            verticalMirrorMode = localFeatures.getEffectiveVerticalMirrorMode(titleKey)
        ))
    }
    LaunchedEffect(titleKey) {
        if (localFeatures.getGlobalVerticalMirrorMode() == null) {
            localFeatures.setGlobalVerticalMirrorMode(readerSettings.verticalMirrorMode)
        }
    }
    // 1.10.4 (Ishar: "I have my own preference"): no per-title auto-detect
    // and no per-title override — the mode is his global preference only.
    var readerMode by remember(titleKey) {
        mutableStateOf(localFeatures.getGlobalReaderMode())
    }
    // 1.11.5 zoom (paged mode): buttons + double-tap + drag pan. The zoom
    // carries across pages and screens of one chapter and resets only when
    // the chapter changes (`key`) or the reader closes. `remember(key)`
    // re-initialises the state on a chapter change; the effect below makes
    // that reset explicit at the same boundary.
    var zoomScale by remember(key) { mutableFloatStateOf(1f) }
    var zoomOffsetX by remember(key) { mutableFloatStateOf(0f) }
    var zoomOffsetY by remember(key) { mutableFloatStateOf(0f) }
    val zoomed = zoomScale > 1.01f
    fun resetZoom() { zoomScale = 1f; zoomOffsetX = 0f; zoomOffsetY = 0f }
    LaunchedEffect(key) { resetZoom() }
    var showReaderSettingsDialog by remember { mutableStateOf(false) }
    // Keep one session state across chapter changes so boundary navigation can continue scrolling.
    var autoScrollEnabled by remember { mutableStateOf(false) }
    var autoSwipeEnabled by remember(titleKey) { mutableStateOf(false) }
    val isVerticalReader = readerMode == ReaderMode.VERTICAL_CONTINUOUS
    val isHorizontalAutoScroll = !isVerticalReader &&
        readerSettings.horizontalAutoMode == HorizontalAutoMode.AUTO_SCROLL && autoScrollEnabled
    val isHorizontalAutoSwipe = !isVerticalReader &&
        readerSettings.horizontalAutoMode == HorizontalAutoMode.AUTO_SWIPE && autoSwipeEnabled
    val readerScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val maxPage = (book.pageCount - 1).coerceAtLeast(0)
    val page = step.coerceIn(0, maxPage)
    val verticalListState = remember(isVerticalReader, key) { LazyListState(0) }
    val horizontalListState = remember(key) { LazyListState(0) }
    var horizontalAutoContentReady by remember(key) { mutableStateOf(false) }
    var imageViewport by remember(key) { mutableStateOf(IntSize.Zero) }
    val verticalPageReadiness = remember(isVerticalReader, key, imageViewport.width) { mutableStateMapOf<Int, Boolean>() }
    var lastReportedPage by remember(key) { mutableIntStateOf(page) }
    LaunchedEffect(key, page) { lastReportedPage = page }
    val currentChapterIndex = remember(book.file, chapterOptions) {
        chapterOptions.indexOfFirst { it.file == book.file }.takeIf { it >= 0 }
            ?: chapterOptions.indexOfFirst { option ->
                groupMangaBooks(listOf(book, option)).singleOrNull()?.chapterCount == 1
            }
    }
    val canPreviousChapter = currentChapterIndex > 0
    val canNextChapter = currentChapterIndex >= 0 && currentChapterIndex < chapterOptions.lastIndex
    var viewport by remember(key) { mutableStateOf(IntSize.Zero) }
    var loaded by remember(key) { mutableStateOf<LoadedReaderPage?>(null) }
    var phonePage by remember(key) { mutableStateOf<PhonePage?>(null) }
    // 1.11.2: one prefetched next page ahead (manual horizontal phone only).
    // Deliberately NOT keyed by book (see PrefetchedNextPage): the slot must
    // survive a chapter change so the load effect can recycle a stale bitmap
    // instead of dropping it to GC finalization.
    var prefetchedNext by remember { mutableStateOf<PrefetchedNextPage?>(null) }
    var error by remember(key) { mutableStateOf<String?>(null) }
    var retryGeneration by remember(key) { mutableIntStateOf(0) }
    val rootFocus = remember { FocusRequester() }
    var rootFocused by remember { mutableStateOf(false) }
    var mirroring by remember { mutableStateOf(false) }
    val bytesNeeded = !isVerticalReader && (!isHorizontalAutoScroll || mirroring)
    val current = loaded?.takeIf { it.index == page && (it.hasBytes || !bytesNeeded) }
    // 1.8.1: a paged horizontal page can span several screens (groups of 2–3
    // bands). sliceIndex is the screen ordinal within the page; it is clamped
    // against the plans actually loaded for the current viewport.
    val screenPlans = current?.plans.orEmpty()
    val screenCount = screenPlans.size.coerceAtLeast(1)
    val activeSlice = sliceIndex.coerceIn(0, screenCount - 1)
    // 1.9.0 TV tail-repeat fix: while mirroring, the phone cuts a tall page
    // into more screens than the TV (wider aspect), so the last phone
    // swipe(s) repeated the TV's last screen while the Band counter rose.
    // Navigation and the chip now follow the TV's screen count; the TV's own
    // screens cover the whole page, so nothing is hidden. Phone-only reading
    // is unchanged (tvScreenCount 0 keeps the phone count).
    var externalSize by remember { mutableStateOf(IntSize.Zero) }
    val tvScreenCount = if (mirroring && !isVerticalReader && !isHorizontalAutoScroll &&
        externalSize.width > 0 && externalSize.height > 0
    ) {
        current?.plans?.firstOrNull()?.let { plan ->
            runCatching {
                planExternalScreens(plan.pageWidth, plan.pageHeight, externalSize.width, externalSize.height).size
            }.getOrDefault(0)
        } ?: 0
    } else 0
    val navScreenCount = mirroredNavScreenCount(screenCount, tvScreenCount)
    val plan = screenPlans.getOrNull(activeSlice)
    val bitmap = phonePage?.takeIf { it.source === current && it.sliceIndex == activeSlice }?.image
    val readerContentReady = when {
        isVerticalReader -> current != null
        isHorizontalAutoScroll -> horizontalAutoContentReady
        else -> bitmap != null
    }
    // 1.10.5: horizontal auto-scroll shows the same band screens as manual
    // reading, one slot per screen, instead of the legacy whole-page
    // composite that rendered taller than manual. Page sizes are read once
    // per chapter (archive opened once) and planned with the same viewport
    // the manual screens use, so toggling manual <-> auto lands on the
    // same band screen.
    val horizontalAutoScrollMethod = !isVerticalReader &&
        readerSettings.horizontalAutoMode == HorizontalAutoMode.AUTO_SCROLL
    var pageSizes by remember(key) { mutableStateOf<List<Pair<Int, Int>?>>(emptyList()) }
    LaunchedEffect(key, horizontalAutoScrollMethod) {
        if (!horizontalAutoScrollMethod) return@LaunchedEffect
        pageSizes = withContext(Dispatchers.IO) { repository.readAllPageSizes(book) }
    }
    val phoneScreenPlans = remember(pageSizes, viewport) {
        if (viewport.width <= 0 || viewport.height <= 0) emptyList()
        else pageSizes.map { size ->
            size?.let { (width, height) ->
                runCatching { planReflowScreens(width, height, viewport.width, viewport.height) }.getOrNull()
            } ?: emptyList()
        }
    }
    val phoneScreenLayout = remember(phoneScreenPlans) {
        if (phoneScreenPlans.isEmpty()) null
        else ScreenSlotLayout(phoneScreenPlans.map { plans -> maxOf(1, plans.size) })
    }
    val tvScreenLayout = remember(pageSizes, externalSize) {
        if (pageSizes.isEmpty() || externalSize.width <= 0 || externalSize.height <= 0) null
        else ScreenSlotLayout(pageSizes.map { size ->
            size?.let { (width, height) ->
                runCatching { planExternalScreens(width, height, externalSize.width, externalSize.height).size }.getOrNull()
            } ?: 1
        })
    }
    var visibleTvSlot by remember(key) { mutableIntStateOf(-1) }
    val orientationPreset = phoneOrientationPreset(readerSettings)
    val baseRequestedOrientation = when {
        mirroring && !isVerticalReader -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        orientationPreset == "portrait" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        orientationPreset == "system" -> originalRequestedOrientation
        orientationPreset == "landscape" -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        isVerticalReader -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        else -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
    }
    val reverseRequestedOrientation = when (baseRequestedOrientation) {
        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
        ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
        ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        else -> if (context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT) {
            ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
        } else {
            ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
        }
    }
    val requestedOrientation = if (rotationFlipped) reverseRequestedOrientation else baseRequestedOrientation
    DisposableEffect(hostActivity) {
        onDispose { hostActivity?.requestedOrientation = originalRequestedOrientation }
    }
    SideEffect {
        if (hostActivity?.requestedOrientation != requestedOrientation) {
            hostActivity?.requestedOrientation = requestedOrientation
        }
    }
    // The bundled soundtrack is opt-in and is only eligible during mirroring.
    val audioPreferences = remember(context) {
        context.getSharedPreferences("mirror_audio", android.content.Context.MODE_PRIVATE)
    }
    var backgroundMusic by remember { mutableStateOf(audioPreferences.all["enabled"] as? Boolean ?: false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    var foreground by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    val backgroundAudio = remember(context) { MirrorBackgroundAudio(context.applicationContext) }
    DisposableEffect(lifecycleOwner, backgroundAudio) {
        val observer = LifecycleEventObserver { _, _ ->
            foreground = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            // Stop synchronously on pause, rather than waiting for recomposition.
            if (!foreground) backgroundAudio.update(false, false, false)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            backgroundAudio.close()
        }
    }
    SideEffect { backgroundAudio.update(backgroundMusic, mirroring, foreground) }
    // A chapter swipe is still the same reader session; do not reveal overlays.
    var controlsVisible by remember { mutableStateOf(true) }
    var interactionGeneration by remember { mutableIntStateOf(0) }
    var touching by remember(key) { mutableStateOf(false) }
    var gestureHintVisible by remember(key) { mutableStateOf(firstUseGestureHint) }
    val showControls = mirroring || isHorizontalAutoSwipe || controlsVisible || error != null

    fun interact() {
        controlsVisible = true
        interactionGeneration++
    }

    fun reportPageChange(target: Int) {
        val targetPage = target.coerceIn(0, maxPage)
        if (targetPage != lastReportedPage) {
            lastReportedPage = targetPage
            onStepChange(targetPage)
        }
    }

    // The auto-scroll / auto-swipe play-pause toggle, shared by the top control bar
    // and the always-available standalone button shown while controls are hidden (1.7.4).
    @Composable
    fun AutoActionButton(revealControls: Boolean, overlayCircle: Boolean = false) {
        val scrollMode = isVerticalReader || readerSettings.horizontalAutoMode == HorizontalAutoMode.AUTO_SCROLL
        val autoEnabled = if (scrollMode) autoScrollEnabled else autoSwipeEnabled
        IconButton(
            onClick = {
                if (revealControls) interact()
                if (scrollMode) {
                    // Restore must land on the current band screen before the
                    // loop or TV velocity starts (manual <-> auto continuity).
                    horizontalAutoContentReady = false
                    autoScrollEnabled = !autoScrollEnabled
                } else {
                    autoSwipeEnabled = !autoSwipeEnabled
                }
            },
            modifier = Modifier.size(40.dp).then(
                // 1.11.0: standalone (controls hidden) visual circle 32dp
                // inside the unchanged 40dp touch target; in the top bar the
                // bar itself is the background, so no circle there.
                if (overlayCircle) Modifier.shrunkOverlayCircle(
                    diameter = 32.dp,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                ) else Modifier
            ).semantics {
                contentDescription = if (scrollMode) {
                    "Auto-scroll: " + if (autoScrollEnabled) "On" else "Off"
                } else {
                    "Auto-swipe: " + if (autoSwipeEnabled) "On" else "Off"
                }
            }
        ) {
            Icon(
                if (autoEnabled) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = null,
                tint = if (autoEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
        }
    }

    LaunchedEffect(mirroring, autoScrollEnabled, isHorizontalAutoSwipe, isVerticalReader, readerContentReady, error, controlsVisible, touching, interactionGeneration) {
        if (mirroring || isHorizontalAutoSwipe) controlsVisible = true
        else if (readerContentReady && error == null && controlsVisible && !touching) {
            delay(3_000)
            controlsVisible = false
        }
    }
    LaunchedEffect(gestureHintVisible) {
        if (gestureHintVisible) {
            delay(5_000)
            gestureHintVisible = false
            onGestureHintDismiss()
        }
    }

    fun goPage(target: Int) {
        // Navigation must not reveal a hidden overlay. Only an image tap does;
        // an already-visible overlay still gets its normal idle timeout renewed.
        interactionGeneration++
        val next = target.coerceIn(0, maxPage)
        if (next != page) {
            if (isVerticalReader) readerScope.launch {
                runCatching { verticalListState.scrollToItem(next) }
                // Bounded wait: a page that never reports readiness must not
                // park this coroutine forever.
                withTimeoutOrNull(2_000) {
                    snapshotFlow { verticalPageReadiness[next] == true }.first { ready -> ready }
                }
                withFrameNanos { }
                runCatching { verticalListState.scrollToItem(next) }
            } else if (isHorizontalAutoScroll) {
                val slot = phoneScreenLayout?.slotOf(next, 0) ?: next
                readerScope.launch { runCatching { horizontalListState.scrollToItem(slot) } }
            } else reportPageChange(next)
        }
    }
    // In the paged horizontal view, Next/Previous first walk the current page's
    // screens (1.8.1) and only turn the page at the last/first screen. Other modes
    // always have a single screen, so their behaviour is unchanged.
    val pagedHorizontal = !isVerticalReader && !isHorizontalAutoScroll
    // Horizontal auto-scroll: Next/Previous move one band-screen slot, the
    // same step manual reading takes, instead of jumping whole pages.
    fun scrollOneSlot(delta: Int) {
        interactionGeneration++
        val totalSlots = phoneScreenLayout?.totalSlots ?: return
        val target = (mostVisibleHorizontalSlot(horizontalListState) + delta)
            .coerceIn(0, maxOf(totalSlots - 1, 0))
        readerScope.launch { runCatching { horizontalListState.scrollToItem(target) } }
    }
    fun next() {
        if (isHorizontalAutoScroll) scrollOneSlot(1)
        else if (pagedHorizontal && activeSlice < navScreenCount - 1) onSliceChange(activeSlice + 1)
        else goPage(page + 1)
    }
    fun previous() {
        if (isHorizontalAutoScroll) scrollOneSlot(-1)
        else if (pagedHorizontal && activeSlice > 0) onSliceChange(activeSlice - 1)
        else goPage(page - 1)
    }
    // 1.11.3: zoom step shared by the top-bar buttons and the always-visible
    // zoom buttons (same 0.5 step, range 1–4).
    fun zoomIn() { zoomScale = (zoomScale + 0.5f).coerceAtMost(4f) }
    fun zoomOut() {
        zoomScale = (zoomScale - 0.5f).coerceAtLeast(1f)
        if (zoomScale <= 1.01f) resetZoom()
    }
    // 1.11.3: button pan jumps straight to the edge (Ishar: "I don't want if
    // it's little"). The image translates opposite to the viewed edge, so
    // viewing the left edge is a positive X offset.
    // Exact limits: the decoded bitmap is Fit into imageViewport, so it
    // letterboxes in one dimension — the viewport-based clamp (viewport *
    // (zoomScale - 1) / 2) is only exact when the image fills the viewport
    // in that dimension. A portrait page is ~65% of the viewport height,
    // so the viewport formula overshoots the Y clamp ~3x and "Pan down"
    // would leave a blank band. The true limit is (zoom * displayed -
    // viewport) / 2 per dimension. The drag pan keeps its pre-existing
    // viewport formula; only the button jumps use the exact limits. When
    // no bitmap is loaded yet, fall back to the viewport formula.
    // No vertical drag exists today, so zoomOffsetY was write-only until now.
    fun displayedImageSize(): IntSize {
        val image = bitmap ?: return IntSize.Zero
        if (image.width <= 0 || image.height <= 0 ||
            imageViewport.width <= 0 || imageViewport.height <= 0
        ) return IntSize.Zero
        val scale = minOf(
            imageViewport.width.toFloat() / image.width,
            imageViewport.height.toFloat() / image.height
        )
        return IntSize(
            (image.width * scale).roundToInt(),
            (image.height * scale).roundToInt()
        )
    }
    fun maxPanX(): Float {
        val displayed = displayedImageSize()
        return if (displayed.width <= 0) viewport.width * (zoomScale - 1f) / 2f
        else maxOf(0f, (zoomScale * displayed.width - imageViewport.width) / 2f)
    }
    fun maxPanY(): Float {
        val displayed = displayedImageSize()
        return if (displayed.height <= 0) viewport.height * (zoomScale - 1f) / 2f
        else maxOf(0f, (zoomScale * displayed.height - imageViewport.height) / 2f)
    }
    fun panToLeftEdge() { zoomOffsetX = maxPanX() }
    fun panToRightEdge() { zoomOffsetX = -maxPanX() }
    fun panToTopEdge() { zoomOffsetY = maxPanY() }
    fun panToBottomEdge() { zoomOffsetY = -maxPanY() }
    // 1.11.3 (review M3): re-clamp the offsets when the viewport, the
    // displayed bitmap, or the zoom changes — rotation while zoomed or
    // zooming out from an edge would otherwise leave an offset past the
    // new limit until the next drag or pan tap. 1.11.5: page turns no
    // longer reset the zoom, so `page` is a key too — the carried-over
    // offsets are clamped to the new page's limits as soon as the page
    // changes, and again when its bitmap lands.
    LaunchedEffect(viewport, imageViewport, zoomScale, bitmap, page) {
        zoomOffsetX = zoomOffsetX.coerceIn(-maxPanX(), maxPanX())
        zoomOffsetY = zoomOffsetY.coerceIn(-maxPanY(), maxPanY())
    }
    fun pageForSwipe(distance: Float) {
        val forward = if (readerSettings.direction == ReadingDirection.RTL) distance > 0f else distance < 0f
        if (forward && page == maxPage && activeSlice >= navScreenCount - 1) onChapterBoundary(1)
        else if (!forward && page == 0 && activeSlice <= 0) onChapterBoundary(-1)
        else if (forward) next() else previous()
    }

    LaunchedEffect(
        key,
        isVerticalReader,
        autoScrollEnabled,
        readerSettings.horizontalAutoMode,
        readerSettings.autoScrollSpeedDpPerSecond,
        foreground,
        showReaderSettingsDialog,
        touching,
        readerContentReady,
        phoneScreenLayout
    ) {
        if (!autoScrollEnabled || (!isVerticalReader && readerSettings.horizontalAutoMode != HorizontalAutoMode.AUTO_SCROLL) ||
            !foreground || showReaderSettingsDialog || touching || !readerContentReady
        ) return@LaunchedEffect
        val speedPixelsPerSecond = with(density) { readerSettings.autoScrollSpeedDpPerSecond.dp.toPx() }
        val scrollState = if (isVerticalReader) verticalListState else horizontalListState
        var lastFrame = withFrameNanos { it }
        while (true) {
            val frame = withFrameNanos { it }
            val totalItems = scrollState.layoutInfo.totalItemsCount
            val expectedItems = if (isVerticalReader) book.pageCount
                else phoneScreenLayout?.totalSlots ?: book.pageCount
            if (totalItems >= expectedItems && !scrollState.canScrollForward) {
                if (canNextChapter) {
                    onChapterBoundary(1)
                } else {
                    autoScrollEnabled = false
                }
                break
            }
            if (scrollState.canScrollForward) {
                val elapsedSeconds = (frame - lastFrame).coerceAtLeast(0L) / 1_000_000_000f
                scrollState.scrollBy(speedPixelsPerSecond * elapsedSeconds)
            }
            lastFrame = frame
        }
    }

    LaunchedEffect(
        key,
        isVerticalReader,
        readerSettings.horizontalAutoMode,
        autoSwipeEnabled,
        readerSettings.autoAdvanceIntervalSeconds,
        readerSettings.direction,
        page,
        sliceIndex,
        canNextChapter,
        readerContentReady,
        error,
        foreground,
        showReaderSettingsDialog
    ) {
        if (!autoSwipeEnabled || isVerticalReader || readerSettings.horizontalAutoMode != HorizontalAutoMode.AUTO_SWIPE ||
            !foreground || showReaderSettingsDialog || !readerContentReady || error != null
        ) return@LaunchedEffect
        delay(readerSettings.autoAdvanceIntervalSeconds.coerceIn(1, 30) * 1_000L)
        if (page >= maxPage && activeSlice >= navScreenCount - 1 && !canNextChapter) {
            autoSwipeEnabled = false
        } else {
            val forwardSwipeDistance = if (readerSettings.direction == ReadingDirection.RTL) 1f else -1f
            pageForSwipe(forwardSwipeDistance)
        }
    }

    LaunchedEffect(key) { rootFocus.requestFocus() }
    LaunchedEffect(page, viewport, key, bytesNeeded, retryGeneration, isVerticalReader, isHorizontalAutoScroll) {
        if (viewport.width <= 0 || viewport.height <= 0) return@LaunchedEffect
        loaded = null; phonePage = null; error = null
        // 1.11.2: a prefetch is only valid in manual horizontal phone paged
        // mode, for its own book, page, and viewport. Anything else is a
        // stale slot, provably unconsumed here (the decode effect can only
        // consume it for the page this load is serving), so recycle its
        // bitmap now instead of retaining it until reader exit. This is also
        // the chapter-change cleanup: the slot survives the chapter change
        // by design, and this miss path is what recycles the old bitmap.
        val manualHorizontalPaged = !isVerticalReader && !isHorizontalAutoScroll && !isHorizontalAutoSwipe && !mirroring
        val cached = if (manualHorizontalPaged) {
            prefetchedNext?.takeIf { it.bookKey == key && it.data.index == page && it.viewport == viewport }
        } else null
        if (cached != null) {
            loaded = cached.data
            return@LaunchedEffect
        }
        prefetchedNext?.page?.image?.recycle()
        prefetchedNext = null
        try {
            val data = withContext(Dispatchers.IO) {
                if (!bytesNeeded) {
                    // Vertical scrolling without a TV: only the page size is needed, so skip
                    // reading the whole image on every page turn.
                    repository.readPageSize(book, page)?.let { (width, height) ->
                        return@withContext LoadedReaderPage(
                            page, ByteArray(0),
                            listOf(planReflowPage(width, height, viewport.width, viewport.height)),
                            hasBytes = false
                        )
                    }
                }
                val bytes = repository.readPageBytes(book, page)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                LoadedReaderPage(page, bytes, planReflowScreens(bounds.outWidth, bounds.outHeight, viewport.width, viewport.height))
            }
            loaded = data
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: OutOfMemoryError) { error = "Not enough memory to read this page. Use Next or swipe to skip it." }
        catch (_: Exception) { error = "Unable to read this page. Use Next or swipe to skip it." }
    }
    LaunchedEffect(page, current, imageViewport, isVerticalReader, isHorizontalAutoScroll, mirroring, retryGeneration, sliceIndex) {
        val data = current ?: return@LaunchedEffect
        // Auto-scroll renders its own slot bitmaps (and mirroring shows the
        // black TV screen), so the paged band bitmap is never displayed here.
        if (isVerticalReader || isHorizontalAutoScroll) {
            phonePage = null
            return@LaunchedEffect
        }
        if (imageViewport.width <= 0 || imageViewport.height <= 0) return@LaunchedEffect
        phonePage = null; error = null
        val screenIndex = sliceIndex.coerceIn(0, (data.plans.size - 1).coerceAtLeast(0))
        // 1.11.2: reuse the prefetched first-screen bitmap when the turn lands
        // on it (same source object, first screen, decoded for this viewport).
        // Ownership transfers to phonePage, so clear the prefetch slot without
        // recycling the bitmap.
        prefetchedNext?.takeIf { it.page.source === data && it.page.sliceIndex == screenIndex && it.imageViewport == imageViewport }?.let { cached ->
            phonePage = cached.page
            prefetchedNext = null
            return@LaunchedEffect
        }
        // 1.11.2: the guard failed for a prefetch made for this page — e.g.
        // the image viewport changed on a mirroring toggle — so its bitmap
        // is useless for this arrival; recycle it instead of retaining it.
        // A slot for another page is left alone: it may still be consumed.
        prefetchedNext?.takeIf { it.bookKey == key && it.data.index == page }?.let {
            it.page.image.recycle()
            prefetchedNext = null
        }
        try {
            val image = withContext(Dispatchers.IO) {
                decodeReflowPage(data.bytes, data.plans[screenIndex], imageViewport.width, imageViewport.height)
            }
            phonePage = PhonePage(data, screenIndex, image)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: OutOfMemoryError) { error = "Not enough memory to display this page. Use Next or swipe to skip it." }
        catch (failure: Exception) { error = (failure.message ?: "This page could not be decoded.") + " Use Next or swipe to skip it." }
    }

    // 1.11.2: prefetch the next page in manual horizontal phone paged mode
    // only. It starts once the current screen is displayed (bitmap != null)
    // so it never competes with the page being read, and only on the last
    // screen of the current page. One page ahead, first screen only, through
    // the same load path (readPageBytes + planReflowScreens +
    // decodeReflowPage) under the existing PageDecodeLimiter. A failed
    // prefetch is best effort: the normal load path still runs on arrival.
    // Auto-scroll, auto-swipe, vertical mode and mirroring never run this.
    LaunchedEffect(page, activeSlice, screenCount, current, bitmap, viewport, imageViewport, foreground, isVerticalReader, isHorizontalAutoScroll, isHorizontalAutoSwipe, mirroring, key, maxPage) {
        val target = page + 1
        val manualHorizontalPaged = !isVerticalReader && !isHorizontalAutoScroll && !isHorizontalAutoSwipe && !mirroring
        // Leaving manual horizontal mode with a pending prefetch: the slot
        // can never be consumed in the new mode (the load effect never hits
        // it there), so recycle it now. Mid-page (not last screen) returns
        // below without touching the slot: the next page's prefetch is
        // still valid there.
        if (!manualHorizontalPaged) {
            prefetchedNext?.page?.image?.recycle()
            prefetchedNext = null
            return@LaunchedEffect
        }
        val applicable = foreground && current != null && bitmap != null &&
            target <= maxPage && activeSlice == screenCount - 1 &&
            viewport.width > 0 && viewport.height > 0 &&
            imageViewport.width > 0 && imageViewport.height > 0
        if (!applicable) return@LaunchedEffect
        if (prefetchedNext?.bookKey == key && prefetchedNext?.data?.index == target && prefetchedNext?.viewport == viewport &&
            prefetchedNext?.imageViewport == imageViewport
        ) return@LaunchedEffect
        // Discard a stale prefetch (different page or viewport); recycle its bitmap.
        prefetchedNext?.page?.image?.recycle()
        prefetchedNext = null
        try {
            val data = withContext(Dispatchers.IO) {
                val bytes = repository.readPageBytes(book, target)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                LoadedReaderPage(target, bytes, planReflowScreens(bounds.outWidth, bounds.outHeight, viewport.width, viewport.height))
            }
            val firstPlan = data.plans.firstOrNull() ?: return@LaunchedEffect
            val image = withContext(Dispatchers.IO) {
                decodeReflowPage(data.bytes, firstPlan, imageViewport.width, imageViewport.height)
            }
            prefetchedNext = PrefetchedNextPage(key, data, PhonePage(data, 0, image), viewport, imageViewport)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Throwable) { /* Best effort: the normal load path still runs on arrival. */ }
    }
    // 1.11.2: recycle an unconsumed prefetched bitmap when the reader is
    // left or the chapter changes. rememberUpdatedState so the dispose reads
    // the latest slot value, not the one captured at effect creation.
    // Double-recycle with the load effect's miss path is harmless
    // (Bitmap.recycle() is idempotent); a consumed bitmap is not recycled
    // here in practice because consumption clears the slot first.
    val latestPrefetchedNext by rememberUpdatedState(prefetchedNext)
    DisposableEffect(key) {
        onDispose { latestPrefetchedNext?.page?.image?.recycle() }
    }

    var externalPage by remember(key) { mutableStateOf<ExternalPage?>(null) }
    var externalError by remember(key) { mutableStateOf<String?>(null) }
    var visiblePhonePageIndices by remember(key) { mutableStateOf<List<Int>>(emptyList()) }
    val externalDisplay = remember(context) {
        ExternalReaderDisplay(context, onMirroringChanged = {
            mirroring = it
            if (!it) backgroundAudio.update(false, false, false)
        }) { width, height ->
            externalSize = IntSize(width, height)
        }
    }
    DisposableEffect(externalDisplay) {
        externalDisplay.start()
        onDispose { externalDisplay.close() }
    }
    // Keep the phone screen awake while an automatic mode is driving reading, and
    // (1.7.4, Ishar's scope) whenever the reader is connected to the TV — his system
    // timeout is 10 minutes without touch, and the panel must not sleep mid-reading
    // on the TV even in manual mode. Placed here because it reads `mirroring`.
    //
    // 1.11.0 rewrite: ONE owner driven by the keepOn VALUE only. The old
    // DisposableEffect(autoScrollEnabled, autoSwipeEnabled, mirroring) cleared
    // the flag + released the lock on ANY boolean change and re-added them,
    // so churn between the three (e.g. mirroring flapping) could let the
    // panel sleep in the gap, and nothing ever re-asserted. Now:
    //  - keepOn true -> addFlags + acquire; keepOn false -> clear + release.
    //    Boolean churn that leaves keepOn true restarts nothing.
    //  - mirroring going false is debounced 5s, so a brief TV reconnect
    //    flap never drops keepOn at all.
    //  - re-assert (idempotent) on ON_RESUME, on window-focus-gained, and
    //    every 45s while keepOn, in case the system dropped either hold.
    //  - one remembered wake lock, non-reference-counted, no timeout;
    //    released only when keepOn goes false or the reader closes.
    // 1.7.3: the window flag alone does not keep the phone panel awake while
    // Miracast casting on Ishar's device (the TV kept playing, the panel
    // slept), so the screen-bright wake lock covers the same span. The lock
    // is bound to this process, so the system releases it if the app dies.
    // The Presentation window carries its own FLAG_KEEP_SCREEN_ON
    // (ExternalReaderDisplay) — untouched.
    var mirroringHeld by remember { mutableStateOf(false) }
    LaunchedEffect(mirroring) {
        if (mirroring) {
            mirroringHeld = true
        } else if (mirroringHeld) {
            delay(5_000)
            mirroringHeld = false
        }
    }
    val keepScreenOn = autoScrollEnabled || autoSwipeEnabled || mirroringHeld
    val keepScreenOnState = rememberUpdatedState(keepScreenOn)
    val keepOnWakeLock = remember(hostActivity) {
        (hostActivity?.getSystemService(Context.POWER_SERVICE) as? PowerManager)
            ?.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK, "MangaHero:AutoRead")
            ?.apply { setReferenceCounted(false) }
    }
    // 1.11.1: the Compose host View's own keepScreenOn is a third, independent
    // hold. ViewRootImpl re-applies it to the window on every traversal, so it
    // survives anything that rewrites the activity window's flags.
    val hostView = LocalView.current
    // hostActivity/keepOnWakeLock/hostView are stable for the reader's life, so
    // the long-lived effects below may capture these helpers safely.
    fun setWakeLockHeld(hold: Boolean) {
        val lock = keepOnWakeLock ?: return
        try {
            if (hold && !lock.isHeld) lock.acquire()
            else if (!hold && lock.isHeld) lock.release()
        } catch (ignored: RuntimeException) {
            // A refused wake lock must never take the reader down; the two
            // window-level holds still keep the panel awake.
        }
    }
    fun assertKeepScreenOn() {
        try {
            hostActivity?.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } catch (ignored: RuntimeException) { }
        hostView.keepScreenOn = true
        // 1.11.1: the screen-bright lock is only held while the reader is
        // RESUMED. It used to stay held (and keep the panel lit) after the
        // app went to the background with auto-read still on.
        setWakeLockHeld(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    fun releaseKeepScreenOn() {
        try {
            hostActivity?.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } catch (ignored: RuntimeException) { }
        hostView.keepScreenOn = false
        setWakeLockHeld(false)
    }
    DisposableEffect(keepScreenOn) {
        if (keepScreenOn) assertKeepScreenOn() else releaseKeepScreenOn()
        // No onDispose clearing: disposal here only means keepOn flipped
        // (handled by the next effect body) or the reader is closing
        // (handled by the Unit effect below). Clearing here was the churn bug.
        onDispose { }
    }
    DisposableEffect(Unit) {
        onDispose { releaseKeepScreenOn() }
    }
    DisposableEffect(lifecycleOwner, hostActivity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && keepScreenOnState.value) {
                assertKeepScreenOn()
            } else if (event == Lifecycle.Event.ON_PAUSE) {
                setWakeLockHeld(false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        val decorView = hostActivity?.window?.decorView
        val focusListener = android.view.ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            if (hasFocus && keepScreenOnState.value) assertKeepScreenOn()
        }
        decorView?.viewTreeObserver?.addOnWindowFocusChangeListener(focusListener)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            decorView?.viewTreeObserver?.takeIf { it.isAlive }
                ?.removeOnWindowFocusChangeListener(focusListener)
        }
    }
    LaunchedEffect(keepScreenOn) {
        if (!keepScreenOn) return@LaunchedEffect
        while (true) {
            delay(45_000)
            assertKeepScreenOn()
        }
    }
    // Small page position label in the TV corner while mirroring.
    LaunchedEffect(page, book.pageCount, mirroring) {
        externalDisplay.updatePageIndicator(
            if (mirroring && book.pageCount > 0) "${page + 1} / ${book.pageCount}" else null
        )
    }
    val horizontalAutoScrollTv = isHorizontalAutoScroll && mirroring
    val externalPresentationMode = when {
        horizontalAutoScrollTv -> ExternalPresentationMode.HORIZONTAL_AUTO_SCROLL
        !isVerticalReader -> ExternalPresentationMode.HORIZONTAL
        readerSettings.verticalMirrorMode == VerticalMirrorMode.ROTATED_90 -> ExternalPresentationMode.VERTICAL_ROTATED_90
        else -> ExternalPresentationMode.VERTICAL_UPRIGHT
    }
    val continuousTv = isVerticalReader || horizontalAutoScrollTv
    var tvStrip by remember(key) { mutableStateOf<TvStrip?>(null) }
    // Publish the reading position on every scroll frame so both continuous
    // modes mirror the phone, including partial screens at either edge.
    // Horizontal auto-scroll positions are page units (page + fraction
    // through the page, 1.10.5 band screens); the TV converts them to its
    // own band-screen slots, so page boundaries stay exact on both sides.
    LaunchedEffect(isVerticalReader, horizontalAutoScrollTv, verticalListState, horizontalListState, externalDisplay, imageViewport, readerSettings.direction, book.pageCount, autoScrollEnabled, foreground, showReaderSettingsDialog, touching, readerContentReady, readerSettings.autoScrollSpeedDpPerSecond, phoneScreenLayout, tvScreenLayout) {
        if (!isVerticalReader && !horizontalAutoScrollTv) {
            visiblePhonePageIndices = emptyList()
            visibleTvSlot = -1
            externalDisplay.updateVisibleScroll(emptyList(), imageViewport.width, imageViewport.height)
            externalDisplay.updateHorizontalAutoScroll(0f, book.pageCount, readerSettings.direction == ReadingDirection.RTL, 0f)
            return@LaunchedEffect
        }
        val scrollState = if (isVerticalReader) verticalListState else horizontalListState
        snapshotFlow {
            val layout = scrollState.layoutInfo
            val pages = if (isVerticalReader) {
                layout.visibleItemsInfo
                    .filter { it.offset < layout.viewportEndOffset && it.offset + it.size > layout.viewportStartOffset }
                    .map { item -> PhoneVisiblePage(item.index, item.offset - layout.viewportStartOffset, item.size) }
            } else emptyList()
            val phoneItemWidth = (layout.viewportEndOffset - layout.viewportStartOffset).coerceAtLeast(0)
            val phoneLayout = phoneScreenLayout
            val units = if (horizontalAutoScrollTv && phoneLayout != null && phoneItemWidth > 0) {
                phoneLayout.positionUnits(
                    scrollState.firstVisibleItemIndex,
                    scrollState.firstVisibleItemScrollOffset.toFloat() / phoneItemWidth
                )
            } else 0f
            // I-3 (1.7.5): the TV must not start advancing before its bitmaps
            // exist. Velocity stays 0 until the active strip covers the band
            // screen the scroll position is inside AND the next one. tvStrip
            // is read here, so this flow re-emits when a new strip lands.
            val tvLayout = tvScreenLayout
            val currentTvSlot = if (horizontalAutoScrollTv && tvLayout != null) {
                tvLayout.slotPositionFromUnits(units).toInt()
                    .coerceIn(0, maxOf(tvLayout.totalSlots - 1, 0))
            } else -1
            val stripReady = if (horizontalAutoScrollTv && tvLayout != null && tvLayout.totalSlots > 1) {
                val strip = tvStrip?.takeIf { it.mode == ExternalPresentationMode.HORIZONTAL_AUTO_SCROLL }
                if (strip == null) false else {
                    val lastCovered = strip.anchor + strip.images.size - 1
                    currentTvSlot in strip.anchor..lastCovered &&
                        (currentTvSlot >= tvLayout.totalSlots - 1 || currentTvSlot + 1 <= lastCovered)
                }
            } else false
            // Round 4: the TV no longer estimates the scroll velocity from
            // samples. The phone knows it exactly — it is the user's speed
            // setting — so send it (in page units per millisecond) whenever
            // the auto-scroll loop is actually running, and 0 whenever it is
            // paused, touched, or gated off. One slot is one phone viewport
            // wide; a page holds screensInPage slots, hence the division.
            val velocityPerMs = if (
                horizontalAutoScrollTv && autoScrollEnabled && foreground &&
                !showReaderSettingsDialog && !touching && readerContentReady && stripReady &&
                phoneItemWidth > 0 && phoneLayout != null
            ) {
                val speedPxPerSecond = with(density) { readerSettings.autoScrollSpeedDpPerSecond.dp.toPx() }
                val currentPage = phoneLayout.pageOf(scrollState.firstVisibleItemIndex)
                speedPxPerSecond / 1000f / phoneItemWidth.toFloat() / phoneLayout.screensInPage(currentPage)
            } else 0f
            listOf(pages, units, velocityPerMs, currentTvSlot)
        }.distinctUntilChanged().collect { values ->
            @Suppress("UNCHECKED_CAST")
            val position = values[0] as List<PhoneVisiblePage>
            val units = values[1] as Float
            val velocityPerMs = values[2] as Float
            val currentTvSlot = values[3] as Int
            if (isVerticalReader) {
                externalDisplay.updateVisibleScroll(position, imageViewport.width, imageViewport.height)
                val indices = position.map { it.index }.distinct()
                if (indices != visiblePhonePageIndices) visiblePhonePageIndices = indices
            } else {
                externalDisplay.updateHorizontalAutoScroll(
                    units,
                    book.pageCount,
                    readerSettings.direction == ReadingDirection.RTL,
                    velocityPerMs
                )
                if (currentTvSlot != visibleTvSlot) visibleTvSlot = currentTvSlot
            }
        }
    }
    val tvPageIndices = visiblePhonePageIndices
    val tvPageCache = remember(key, externalPresentationMode, externalSize, imageViewport, tvScreenLayout) {
        ConcurrentHashMap<Int, Bitmap>()
    }
    LaunchedEffect(continuousTv, horizontalAutoScrollTv, tvPageIndices, visibleTvSlot, tvScreenLayout, tvPageCache, externalSize, imageViewport, externalPresentationMode) {
        if (!continuousTv || externalSize.width <= 0 || externalSize.height <= 0) {
            tvStrip = null
            return@LaunchedEffect
        }
        val rotated = externalPresentationMode == ExternalPresentationMode.VERTICAL_ROTATED_90
        val tvContentWidth = if (rotated) externalSize.height else externalSize.width
        // Requested strip items: page indices in vertical mode, band-screen
        // slot indices in horizontal auto-scroll (1.10.5). One slot behind
        // plus three ahead keeps the next screens decoded before they enter
        // (1.7.3/1.7.5 prefetch discipline, now per screen); each bitmap is
        // one TV-viewport composite, so memory stays bounded as before.
        val tvLayout = tvScreenLayout
        val requestedIndices = if (horizontalAutoScrollTv) {
            if (tvLayout == null || visibleTvSlot < 0) emptyList()
            else (visibleTvSlot - 1..visibleTvSlot + 3)
                .filter { it in 0 until tvLayout.totalSlots }
        } else {
            tvPageIndices.filter { it in 0..maxPage }.distinct().sorted()
        }
        if (requestedIndices.isEmpty()) {
            tvStrip = null
            return@LaunchedEffect
        }
        try {
            val images = withContext(Dispatchers.IO) {
                val decoded = requestedIndices.map { index ->
                    ensureActive()
                    // Per-slot guard: one bad slot renders as a placeholder
                    // (anchor math is index-based) and the strip continues.
                    // Failures are not cached, so they retry next window.
                    try {
                    tvPageCache[index] ?: verticalDecodePermits.withPermit {
                        if (horizontalAutoScrollTv && tvLayout != null) {
                            val pageIndex = tvLayout.pageOf(index)
                            val bytes = repository.readPageBytes(book, pageIndex)
                            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                            check(bounds.outWidth > 0 && bounds.outHeight > 0) { "Could not read page dimensions." }
                            // Same band screens as TV manual reading.
                            val plans = planExternalScreens(
                                bounds.outWidth, bounds.outHeight, externalSize.width, externalSize.height
                            )
                            val plan = plans[tvLayout.screenOf(index).coerceIn(0, plans.lastIndex)]
                            decodeReflowPage(bytes, plan, externalSize.width, externalSize.height)
                        } else {
                            val bytes = repository.readPageBytes(book, index)
                            decodeExternalVerticalPage(bytes, maxOf(imageViewport.width, tvContentWidth).coerceAtLeast(1))
                        }
                    }.also { tvPageCache[index] = it }
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { tvPlaceholderBitmap() }
                    catch (_: OutOfMemoryError) { tvPlaceholderBitmap() }
                }
                val keep = requestedIndices.flatMap { listOf(it - 1, it, it + 1) }.toSet()
                tvPageCache.keys.removeAll { it !in keep }
                decoded
            }
            tvStrip = TvStrip(requestedIndices.first(), externalPresentationMode, images)
            externalError = null
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: OutOfMemoryError) { externalError = "Not enough memory to display this page on the TV. Use Next on the phone to skip it." }
        catch (_: Exception) { externalError = "Unable to display this page on the TV. Use Next on the phone to skip it." }
    }
    LaunchedEffect(current, externalSize, externalPresentationMode, isHorizontalAutoScroll, mirroring, continuousTv, sliceIndex) {
        externalPage = null
        externalError = null
        if (continuousTv) return@LaunchedEffect
        if (isHorizontalAutoScroll && !mirroring) return@LaunchedEffect
        val data = current ?: return@LaunchedEffect
        if (externalSize.width <= 0 || externalSize.height <= 0) return@LaunchedEffect
        try {
            val images = withContext(Dispatchers.IO) {
                if (externalPresentationMode == ExternalPresentationMode.HORIZONTAL) {
                    // 1.8.1: the TV shows the same screen (sliceIndex) as the phone,
                    // planned with the TV viewport's own screen grouping.
                    val tvPlans = planExternalScreens(data.plans.first().pageWidth, data.plans.first().pageHeight,
                        externalSize.width, externalSize.height)
                    val tvPlan = tvPlans[sliceIndex.coerceIn(0, tvPlans.lastIndex)]
                    listOf(decodeReflowPage(data.bytes, tvPlan, externalSize.width, externalSize.height))
                } else {
                    val targetWidth = if (externalPresentationMode == ExternalPresentationMode.VERTICAL_ROTATED_90) {
                        externalSize.height
                    } else externalSize.width
                    listOf(decodeVerticalPage(data.bytes, targetWidth))
                }
            }
            externalPage = ExternalPage(data, images, externalPresentationMode)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: OutOfMemoryError) { externalError = "Not enough memory to display all slices. Use Next on the phone to skip this page." }
        catch (_: Exception) { externalError = "Unable to display all slices. Use Next on the phone to skip this page." }
    }
    // Read state during composition, not only inside SideEffect: otherwise completion
    // of the separate TV decode does not invalidate this composition to publish it.
    val activeStrip = if (continuousTv) tvStrip?.takeIf { it.mode == externalPresentationMode } else null
    val externalImages = if (continuousTv) activeStrip?.images.orEmpty()
    else externalPage?.takeIf { it.source === current && it.mode == externalPresentationMode }?.images.orEmpty()
    val externalStatus = externalError ?: error
    SideEffect {
        externalDisplay.update(
            externalImages, externalStatus, externalPresentationMode, activeStrip?.anchor ?: 0,
            screensPerPage = if (horizontalAutoScrollTv) tvScreenLayout?.screensPerPage.orEmpty() else emptyList()
        )
        externalDisplay.updateZoom(zoomScale, zoomOffsetX, zoomOffsetY)
    }

    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .onSizeChanged { viewport = it }
            .pointerInput(key) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    touching = true
                    interactionGeneration++
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                    } while (event.changes.any { it.pressed })
                    touching = false
                }
            }
            .focusRequester(rootFocus).onFocusChanged { rootFocused = it.isFocused }.focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                interactionGeneration++
                when {
                    event.key == Key.Escape || event.key == Key.Back -> { onClose(); true }
                    rootFocused && (event.key == Key.DirectionRight || event.key == Key.DirectionDown) -> {
                        if (event.key == Key.DirectionDown || readerSettings.direction == ReadingDirection.LTR) next() else previous()
                        true
                    }
                    rootFocused && (event.key == Key.DirectionLeft || event.key == Key.DirectionUp) -> {
                        if (event.key == Key.DirectionUp || readerSettings.direction == ReadingDirection.LTR) previous() else next()
                        true
                    }
                    else -> false
                }
            }
    ) {
        Box(
            Modifier.fillMaxSize()
                .pointerInput(key, mirroring, showControls, controlsVisible, viewport) {
                    detectTapGestures(
                        onTap = { offset ->
                            rootFocus.requestFocus()
                            interactionGeneration++
                            controlsVisible = if (!mirroring && controlsVisible) false else true
                        },
                        onDoubleTap = {
                            if (!isVerticalReader && !isHorizontalAutoScroll) {
                                if (zoomed) resetZoom() else zoomScale = 2f
                                interactionGeneration++
                            }
                        }
                    )
                }
                .then(if (isVerticalReader || isHorizontalAutoScroll) Modifier else Modifier.pointerInput(key, page, plan, zoomed) {
                    var distance = 0f
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { _, amount ->
                            if (zoomed) {
                                val maxPan = viewport.width * (zoomScale - 1f) / 2f
                                zoomOffsetX = (zoomOffsetX + amount).coerceIn(-maxPan, maxPan)
                            } else distance += amount
                        },
                        onDragEnd = {
                            if (abs(distance) > 72f) {
                                interactionGeneration++
                                pageForSwipe(distance)
                            }
                            distance = 0f
                        },
                        onDragCancel = { distance = 0f }
                    )
                }),
            contentAlignment = Alignment.Center
        ) {
            Box(Modifier.fillMaxSize()
                .then(if (mirroring) Modifier.padding(top = 72.dp, bottom = 116.dp) else Modifier)
                .onSizeChanged { imageViewport = it }, contentAlignment = Alignment.Center) {
                if (isVerticalReader) {
                    VerticalReaderContent(
                        book = book,
                        repository = repository,
                        listState = verticalListState,
                        initialPage = page,
                        targetWidth = imageViewport.width,
                        onPageReady = { readyPage -> verticalPageReadiness[readyPage] = true },
                        modifier = Modifier.fillMaxSize(),
                        onVisiblePageChange = { visiblePage ->
                            if (visiblePage != page) {
                                interactionGeneration++
                                reportPageChange(visiblePage)
                            }
                        }
                    )
                } else if (isHorizontalAutoScroll) {
                    val layout = phoneScreenLayout
                    if (layout == null) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    } else {
                        HorizontalAutoScrollContent(
                            book = book,
                            repository = repository,
                            listState = horizontalListState,
                            layout = layout,
                            plans = phoneScreenPlans,
                            initialPage = page,
                            initialScreen = sliceIndex,
                            targetWidth = imageViewport.width,
                            targetHeight = imageViewport.height,
                            direction = readerSettings.direction,
                            modifier = Modifier.fillMaxSize(),
                            onSlotReady = { readySlot ->
                                if (readySlot == layout.slotOf(page, sliceIndex)) {
                                    horizontalAutoContentReady = true
                                }
                            },
                            onVisiblePositionChange = { visiblePage, visibleScreen ->
                                if (visiblePage != page) {
                                    interactionGeneration++
                                    reportPageChange(visiblePage)
                                }
                                if (visibleScreen != sliceIndex) onSliceChange(visibleScreen)
                            }
                        )
                    }
                } else {
                    bitmap?.let {
                        Image(it.asImageBitmap(), contentDescription = if (screenCount > 1) {
                            "Page ${page + 1}, screen ${activeSlice + 1} of $screenCount"
                        } else {
                            "Page ${page + 1}, ${plan?.slices?.size ?: 1} bands"
                        },
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().graphicsLayer {
                                scaleX = zoomScale
                                scaleY = zoomScale
                                translationX = zoomOffsetX
                                translationY = zoomOffsetY
                            })
                    }
                }
            }
            val readerError = error
            if (readerError != null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                    Text(readerError, color = MaterialTheme.colorScheme.onSurface)
                }
            } else if (!isVerticalReader && !isHorizontalAutoScroll && bitmap == null) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        }
        if (mirroring) {
            // Mirroring: the manga renders only on the TV. The phone is the
            // controller, so its screen stays black beneath the (always visible)
            // controls; page content keeps composing underneath so scroll state
            // and TV publishing are unaffected. This layer has no pointer input,
            // so tap zones and scroll gestures keep working through it.
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
            Text(
                "Ditampilkan di TV",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.Center)
            )
        }
        if (gestureHintVisible && readerContentReady) {
            Surface(
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp),
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                shadowElevation = 0.dp
            ) {
                Text(
                    if (isVerticalReader || isHorizontalAutoScroll) "Tap to show controls · scroll to read" else "Tap to show controls · swipe to turn pages",
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp).semantics {
                        contentDescription = if (isVerticalReader || isHorizontalAutoScroll) "Reader tip: tap to show controls and scroll to read" else "Reader tip: tap to show controls and swipe to turn pages"
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 12.sp
                )
            }
        }
        // 1.11.5: always-available reader controls, spread to the screen
        // edges instead of piled in one corner. The top and bottom bars
        // hide 3s after the last interaction, but zoom, pan and page-turn
        // must stay reachable without first revealing the bars (Voice
        // Access: tap to reveal, then tap the action, is two commands for
        // every page turn). The bars' own copies serve while they are
        // shown, so the persistent zoom / prev-next copies render only
        // while the bars are hidden — otherwise two buttons would share
        // one Voice Access label ("Next page" twice). The pan buttons
        // have no bar copy, so they render whenever zoomed, exactly as
        // in 1.11.3, except while mirroring (the phone shows only a black
        // "Ditampilkan di TV" screen there, so the user would pan blind);
        // while a bar is shown the top/bottom pan buttons sit 60dp clear
        // of it (bar height is 52dp). Buttons stay 40dp with 32dp overlay
        // circles, as before. One tap still jumps straight to the edge.
        if (readerContentReady && error == null && ((zoomed && pagedHorizontal && !mirroring) || !showControls)) {
            if (zoomed && pagedHorizontal && !mirroring) {
                // Pan up — top-edge center.
                IconButton(
                    onClick = { interactionGeneration++; panToTopEdge() },
                    modifier = Modifier.align(Alignment.TopCenter)
                        .padding(top = if (showControls) 60.dp else 8.dp)
                        .size(40.dp).shrunkOverlayCircle(
                            diameter = 32.dp,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                        ).semantics { contentDescription = "Pan up" }
                ) { Icon(Icons.Default.KeyboardArrowUp, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp)) }
                // Pan down — bottom-edge center.
                IconButton(
                    onClick = { interactionGeneration++; panToBottomEdge() },
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .padding(bottom = if (showControls) 60.dp else 8.dp)
                        .size(40.dp).shrunkOverlayCircle(
                            diameter = 32.dp,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                        ).semantics { contentDescription = "Pan down" }
                ) { Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp)) }
                // Pan left — left-edge center.
                IconButton(
                    onClick = { interactionGeneration++; panToLeftEdge() },
                    modifier = Modifier.align(Alignment.CenterStart)
                        .padding(start = 8.dp)
                        .size(40.dp).shrunkOverlayCircle(
                            diameter = 32.dp,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                        ).semantics { contentDescription = "Pan left" }
                ) { Icon(Icons.Default.KeyboardArrowLeft, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp)) }
                // Pan right — right-edge center.
                IconButton(
                    onClick = { interactionGeneration++; panToRightEdge() },
                    modifier = Modifier.align(Alignment.CenterEnd)
                        .padding(end = 8.dp)
                        .size(40.dp).shrunkOverlayCircle(
                            diameter = 32.dp,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                        ).semantics { contentDescription = "Pan right" }
                ) { Icon(Icons.Default.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp)) }
            }
            if (!showControls) {
                if (pagedHorizontal) {
                    // Zoom in/out — top-right corner.
                    Row(
                        modifier = Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = { interactionGeneration++; zoomOut() },
                            enabled = zoomed,
                            modifier = Modifier.size(40.dp).shrunkOverlayCircle(
                                diameter = 32.dp,
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                            ).semantics { contentDescription = "Zoom out" }
                        ) { Icon(Icons.Default.ZoomOut, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp)) }
                        IconButton(
                            onClick = { interactionGeneration++; zoomIn() },
                            enabled = zoomScale < 4f,
                            modifier = Modifier.size(40.dp).shrunkOverlayCircle(
                                diameter = 32.dp,
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                            ).semantics {
                                contentDescription = "Zoom in"
                                stateDescription = "Zoom ${(zoomScale * 100).roundToInt()} percent"
                            }
                        ) { Icon(Icons.Default.ZoomIn, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp)) }
                    }
                }
                // Previous page — bottom-left corner.
                IconButton(
                    onClick = { previous() },
                    enabled = if (isHorizontalAutoScroll) {
                        (phoneScreenLayout?.slotOf(page, sliceIndex) ?: 0) > 0
                    } else page > 0 || activeSlice > 0,
                    modifier = Modifier.align(Alignment.BottomStart)
                        .padding(start = 8.dp, bottom = 8.dp)
                        .size(40.dp).shrunkOverlayCircle(
                            diameter = 32.dp,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                        ).semantics { contentDescription = "Previous page" }
                ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp)) }
                // Next page — bottom-right corner.
                IconButton(
                    onClick = { next() },
                    enabled = if (isHorizontalAutoScroll) {
                        val layout = phoneScreenLayout
                        layout != null && layout.slotOf(page, sliceIndex) < layout.totalSlots - 1
                    } else page < maxPage || activeSlice < navScreenCount - 1,
                    modifier = Modifier.align(Alignment.BottomEnd)
                        .padding(end = 8.dp, bottom = 8.dp)
                        .size(40.dp).shrunkOverlayCircle(
                            diameter = 32.dp,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                        ).semantics { contentDescription = "Next page" }
                ) { Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp)) }
                // 1.7.4: the auto play/pause button stays available even while the rest of
                // the controls are hidden, so an auto mode can be started or paused
                // without revealing the control bars first. Stacked above the
                // Next page button with the page counter.
                Column(
                    modifier = Modifier.align(Alignment.BottomEnd)
                        .padding(end = 8.dp, bottom = 56.dp),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AutoActionButton(revealControls = false, overlayCircle = true)
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                    ) {
                        Text(
                            "${page + 1} / ${book.pageCount}",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 10.sp,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }
            }
        }
        if (showControls) {
            Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)).padding(start = if (mirroring) 56.dp else 104.dp, end = 8.dp, top = 5.dp, bottom = 5.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(book.displayTitle, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                        Text(listOfNotNull(book.sourceProvider, book.chapter).joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                    if (mirroring) {
                        IconButton(
                            onClick = {
                                interact()
                                backgroundMusic = !backgroundMusic
                                audioPreferences.edit().putBoolean("enabled", backgroundMusic).apply()
                            },
                            modifier = Modifier.size(40.dp).semantics {
                                contentDescription = "Background music: " + if (backgroundMusic) "On" else "Off"
                            }
                        ) {
                            Icon(if (backgroundMusic) Icons.Default.VolumeUp else Icons.Default.VolumeOff, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    AutoActionButton(revealControls = true)
                    if (!isVerticalReader && !isHorizontalAutoScroll) {
                        IconButton(
                            onClick = { interact(); zoomOut() },
                            enabled = zoomed,
                            modifier = Modifier.size(40.dp).semantics { contentDescription = "Zoom out" }
                        ) { Icon(Icons.Default.ZoomOut, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) }
                        IconButton(
                            onClick = { interact(); zoomIn() },
                            enabled = zoomScale < 4f,
                            modifier = Modifier.size(40.dp).semantics {
                                contentDescription = "Zoom in"
                                stateDescription = "Zoom ${(zoomScale * 100).roundToInt()} percent"
                            }
                        ) { Icon(Icons.Default.ZoomIn, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) }
                    }
                    IconButton(
                        onClick = { interact(); showReaderSettingsDialog = true },
                        modifier = Modifier.size(40.dp).semantics { contentDescription = "Reader settings for this title" }
                    ) { Icon(Icons.Default.Settings, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) }
                }
            }
        }
        if (showControls) {
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f))
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .semantics { contentDescription = "Reader control toolbar" },
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { interact(); onChapterBoundary(-1) },
                    enabled = canPreviousChapter,
                    modifier = Modifier.size(40.dp).semantics { contentDescription = "Previous chapter" }
                ) { Icon(Icons.Default.SkipPrevious, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) }
                run {
                    IconButton(
                        onClick = { previous() },
                        enabled = if (isHorizontalAutoScroll) {
                            (phoneScreenLayout?.slotOf(page, sliceIndex) ?: 0) > 0
                        } else page > 0 || activeSlice > 0,
                        modifier = Modifier.size(40.dp).semantics { contentDescription = "Previous page" }
                    ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) }
                }
                Slider(
                    value = page.toFloat(),
                    onValueChange = { goPage(it.roundToInt()) },
                    modifier = Modifier.weight(1f).semantics { contentDescription = "Page slider" },
                    valueRange = 0f..maxPage.coerceAtLeast(1).toFloat(),
                    enabled = maxPage > 0
                )
                val autoScreens = if (isHorizontalAutoScroll) {
                    phoneScreenLayout?.screensInPage(page) ?: 1
                } else 1
                val bandProgress = if (isVerticalReader) "" else if (isHorizontalAutoScroll && autoScreens > 1) {
                    " · Band ${sliceIndex.coerceIn(0, autoScreens - 1) + 1} / $autoScreens"
                } else if (navScreenCount > 1) {
                    " · Band ${minOf(activeSlice, navScreenCount - 1) + 1} / $navScreenCount"
                } else plan?.slices?.takeIf { it.size > 1 }?.let { slices ->
                    " · ${slices.size} bands"
                }.orEmpty()
                Text("${page + 1} / ${book.pageCount}$bandProgress", color = MaterialTheme.colorScheme.onSurface,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    modifier = Modifier.widthIn(min = 52.dp).semantics { contentDescription = "Page ${page + 1} of ${book.pageCount}" },
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1)
                run {
                    IconButton(
                        onClick = { next() },
                        enabled = if (isHorizontalAutoScroll) {
                            val layout = phoneScreenLayout
                            layout != null && layout.slotOf(page, sliceIndex) < layout.totalSlots - 1
                        } else page < maxPage || activeSlice < navScreenCount - 1,
                        modifier = Modifier.size(40.dp).semantics { contentDescription = "Next page" }
                    ) { Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) }
                }
                IconButton(
                    onClick = { interact(); onChapterBoundary(1) },
                    enabled = canNextChapter,
                    modifier = Modifier.size(40.dp).semantics { contentDescription = "Next chapter" }
                ) { Icon(Icons.Default.SkipNext, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) }
            }
        }
        Row(
            modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(
                onClick = {
                    interact()
                    rotationFlipped = !rotationFlipped
                    onRotate180()
                },
                // 1.11.0: visual circle 32dp, touch target stays 40dp.
                modifier = Modifier.size(40.dp).shrunkOverlayCircle(
                    diameter = 32.dp,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                ).semantics { contentDescription = "Rotate reader 180 degrees" }
            ) {
                Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
            }
            if (!mirroring) {
                IconButton(
                    onClick = { interact() },
                    // 1.11.0: visual circle 32dp, touch target stays 40dp.
                    modifier = Modifier.size(40.dp).shrunkOverlayCircle(
                        diameter = 32.dp,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                    ).semantics { contentDescription = "Reveal reader controls" }
                ) {
                    Icon(Icons.Default.Visibility, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
                }
            }
        }
        if (showReaderSettingsDialog) {
            ReaderSettingsDialog(
                settings = readerSettings,
                readerMode = readerMode,
                mirroring = mirroring,
                onDismiss = { showReaderSettingsDialog = false },
                onSave = { updated, updatedMode ->
                    localFeatures.setGlobalReaderMode(updatedMode)
                    localFeatures.setGlobalVerticalMirrorMode(updated.verticalMirrorMode)
                    val horizontalMethodChanged = updated.horizontalAutoMode != readerSettings.horizontalAutoMode
                    if (updatedMode == ReaderMode.HORIZONTAL && horizontalMethodChanged) {
                        if (isHorizontalAutoScroll) horizontalAutoContentReady = false
                        autoScrollEnabled = false
                        autoSwipeEnabled = false
                    }
                    localFeatures.setReaderSettings(
                        titleKey, updated.copy(readerModeOverride = null)
                    )
                    readerMode = updatedMode
                    readerSettings = updated.copy(readerModeOverride = null)
                    if (updatedMode == ReaderMode.VERTICAL_CONTINUOUS) autoSwipeEnabled = false
                    showReaderSettingsDialog = false
                }
            )
        }
    }
}

@Composable
private fun VerticalReaderContent(
    book: MangaBook,
    repository: MangaRepository,
    listState: LazyListState,
    initialPage: Int,
    targetWidth: Int,
    onPageReady: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onVisiblePageChange: (Int) -> Unit
) {
    var positionRestored by remember(listState, targetWidth) { mutableStateOf(false) }
    val restoreTargetPage = remember(listState) {
        initialPage.coerceIn(0, (book.pageCount - 1).coerceAtLeast(0))
    }
    var firstPageReady by remember(listState, targetWidth) { mutableStateOf(false) }
    var restorePageReady by remember(listState, targetWidth) { mutableStateOf(false) }
    LazyColumn(
        state = listState,
        modifier = modifier.semantics {
            contentDescription = "Vertical reader content"
            stateDescription = "Page ${mostVisibleVerticalPage(listState) + 1} of ${book.pageCount}"
        },
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        items(
            count = book.pageCount,
            key = { index -> "vertical-${book.file.absolutePath}-$index" }
        ) { index ->
            VerticalReaderPage(book, repository, index, targetWidth) { readyPage ->
                onPageReady(readyPage)
                if (index == 0) firstPageReady = true
                if (index == restoreTargetPage) restorePageReady = true
            }
        }
    }
    LaunchedEffect(book.file, listState, targetWidth) {
        snapshotFlow { listState.layoutInfo.totalItemsCount >= book.pageCount && firstPageReady }
            .first { ready -> ready }
        listState.scrollToItem(restoreTargetPage)
        snapshotFlow { restorePageReady }.first { ready -> ready }
        withFrameNanos { }
        listState.scrollToItem(restoreTargetPage)
        snapshotFlow { mostVisibleVerticalPage(listState) }
            .first { visiblePage -> visiblePage == restoreTargetPage }
        positionRestored = true
    }
    DisposableEffect(book.file) {
        onDispose { VerticalPageCache.clear() }
    }
    LaunchedEffect(book.file, listState, targetWidth, positionRestored) {
        if (!positionRestored || targetWidth <= 0) return@LaunchedEffect
        // Decode one page ahead of the viewport so the next screen is ready before it scrolls in.
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collectLatest { last ->
                val next = last + 1
                if (last >= 0 && next < book.pageCount &&
                    VerticalPageCache.get(verticalCacheKey(book, next, targetWidth)) == null
                ) {
                    try { loadVerticalPage(repository, book, next, targetWidth) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Throwable) { /* the page itself will report any real failure */ }
                }
            }
    }
    LaunchedEffect(book.file, positionRestored, listState, targetWidth) {
        if (!positionRestored) return@LaunchedEffect
        snapshotFlow { mostVisibleVerticalPage(listState) }
            .distinctUntilChanged()
            .collect(onVisiblePageChange)
    }
}

/**
 * Horizontal auto-scroll strip (1.10.5): one item per manual band screen,
 * each exactly one viewport wide and showing the same composite manual
 * paged reading shows for that screen — page size identical to manual.
 */
@Composable
private fun HorizontalAutoScrollContent(
    book: MangaBook,
    repository: MangaRepository,
    listState: LazyListState,
    layout: ScreenSlotLayout,
    plans: List<List<AdaptivePagePlan>>,
    initialPage: Int,
    initialScreen: Int,
    targetWidth: Int,
    targetHeight: Int,
    direction: ReadingDirection,
    modifier: Modifier = Modifier,
    onSlotReady: (Int) -> Unit,
    onVisiblePositionChange: (Int, Int) -> Unit
) {
    val restoreTargetSlot = remember(listState, book.file, direction, layout) {
        layout.slotOf(initialPage, initialScreen)
    }
    var positionRestored by remember(listState, targetWidth, targetHeight, direction, layout) { mutableStateOf(false) }
    val readySlots = remember(listState, targetWidth, targetHeight, layout) { mutableStateMapOf<Int, Boolean>() }
    LazyRow(
        state = listState,
        reverseLayout = direction == ReadingDirection.RTL,
        modifier = modifier.semantics {
            contentDescription = "Horizontal reader content"
            stateDescription = "Page ${layout.pageOf(mostVisibleHorizontalSlot(listState)) + 1} of ${book.pageCount}"
        },
        horizontalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        items(
            count = layout.totalSlots,
            key = { slot -> "horizontal-${book.file.absolutePath}-$slot" }
        ) { slot ->
            val pageIndex = layout.pageOf(slot)
            val screenIndex = layout.screenOf(slot)
            Box(Modifier.fillParentMaxSize(), contentAlignment = Alignment.Center) {
                HorizontalAutoScrollPage(
                    book, repository, pageIndex, screenIndex,
                    plans.getOrNull(pageIndex)?.getOrNull(screenIndex),
                    targetWidth, targetHeight
                ) {
                    readySlots[slot] = true
                    onSlotReady(slot)
                }
            }
        }
    }
    LaunchedEffect(book.file, listState, targetWidth, targetHeight, direction, layout, restoreTargetSlot) {
        if (targetWidth <= 0 || targetHeight <= 0) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.totalItemsCount >= layout.totalSlots }
            .first { ready -> ready }
        listState.scrollToItem(restoreTargetSlot)
        snapshotFlow { readySlots[restoreTargetSlot] == true }
            .first { ready -> ready }
        withFrameNanos { }
        listState.scrollToItem(restoreTargetSlot)
        snapshotFlow { mostVisibleHorizontalSlot(listState) }
            .first { visibleSlot -> visibleSlot == restoreTargetSlot }
        positionRestored = true
    }
    LaunchedEffect(book.file, positionRestored, listState, targetWidth, targetHeight, layout) {
        if (!positionRestored) return@LaunchedEffect
        snapshotFlow { mostVisibleHorizontalSlot(listState) }
            .distinctUntilChanged()
            .collect { slot -> onVisiblePositionChange(layout.pageOf(slot), layout.screenOf(slot)) }
    }
}

@Composable
private fun HorizontalAutoScrollPage(
    book: MangaBook,
    repository: MangaRepository,
    pageIndex: Int,
    screenIndex: Int,
    plan: AdaptivePagePlan?,
    targetWidth: Int,
    targetHeight: Int,
    onContentReady: () -> Unit
) {
    var bitmap by remember(book.file, pageIndex, screenIndex, targetWidth, targetHeight) { mutableStateOf<Bitmap?>(null) }
    var failure by remember(book.file, pageIndex, screenIndex, targetWidth, targetHeight) { mutableStateOf<String?>(null) }
    LaunchedEffect(book.file, pageIndex, screenIndex, targetWidth, targetHeight) {
        if (targetWidth <= 0 || targetHeight <= 0) return@LaunchedEffect
        if (plan == null) {
            failure = "Could not read page dimensions."
            return@LaunchedEffect
        }
        try {
            bitmap = withContext(Dispatchers.IO) {
                verticalDecodePermits.withPermit {
                    ensureActive()
                    val bytes = repository.readPageBytes(book, pageIndex)
                    decodeReflowPage(bytes, plan, targetWidth, targetHeight)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (problem: Throwable) {
            failure = problem.message ?: "Could not decode this page."
        }
    }
    val image = bitmap
    LaunchedEffect(book.file, pageIndex, screenIndex, targetWidth, targetHeight, image, failure) {
        if (image != null || failure != null) onContentReady()
    }
    when {
        image != null -> Image(
            bitmap = image.asImageBitmap(),
            contentDescription = "Horizontal page ${pageIndex + 1}, screen ${screenIndex + 1}",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )
        failure != null -> Text(
            "Page ${pageIndex + 1}: ${failure.orEmpty()}",
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxSize().padding(18.dp)
        )
        else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
    }
}

private fun mostVisibleHorizontalSlot(listState: LazyListState): Int {
    val layoutInfo = listState.layoutInfo
    return layoutInfo.visibleItemsInfo.maxByOrNull { item ->
        val visibleLeft = maxOf(item.offset, layoutInfo.viewportStartOffset)
        val visibleRight = minOf(item.offset + item.size, layoutInfo.viewportEndOffset)
        (visibleRight - visibleLeft).coerceAtLeast(0)
    }?.index ?: listState.firstVisibleItemIndex
}

private fun mostVisibleVerticalPage(listState: LazyListState): Int {
    val layoutInfo = listState.layoutInfo
    return layoutInfo.visibleItemsInfo.maxByOrNull { item ->
        val visibleTop = maxOf(item.offset, layoutInfo.viewportStartOffset)
        val visibleBottom = minOf(item.offset + item.size, layoutInfo.viewportEndOffset)
        (visibleBottom - visibleTop).coerceAtLeast(0)
    }?.index ?: listState.firstVisibleItemIndex
}

@Composable
private fun VerticalReaderPage(
    book: MangaBook,
    repository: MangaRepository,
    pageIndex: Int,
    targetWidth: Int,
    onContentReady: (Int) -> Unit
) {
    var bitmap by remember(book.file, pageIndex, targetWidth) { mutableStateOf<Bitmap?>(null) }
    var failure by remember(book.file, pageIndex, targetWidth) { mutableStateOf<String?>(null) }
    LaunchedEffect(book.file, pageIndex, targetWidth) {
        if (targetWidth <= 0) return@LaunchedEffect
        try {
            bitmap = loadVerticalPage(repository, book, pageIndex, targetWidth)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (problem: Throwable) {
            failure = problem.message ?: "Could not decode this page."
        }
    }
    val image = bitmap
    LaunchedEffect(book.file, pageIndex, targetWidth, image, failure) {
        if (image != null || failure != null) onContentReady(pageIndex)
    }
    // Do NOT recycle here: Compose/RenderThread may still be drawing this bitmap
    // after the item leaves composition. The GC frees it once nothing references it.
    when {
        image != null -> Image(
            bitmap = image.asImageBitmap(),
            contentDescription = "Vertical page ${pageIndex + 1}",
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxWidth().aspectRatio(image.width.toFloat() / image.height)
        )
        failure != null -> Text(
            "Page ${pageIndex + 1}: ${failure.orEmpty()}",
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth().padding(18.dp)
        )
        else -> Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun ReaderSettingsDialog(
    settings: ReaderSettings,
    readerMode: ReaderMode,
    mirroring: Boolean,
    onDismiss: () -> Unit,
    onSave: (ReaderSettings, ReaderMode) -> Unit
) {
    var direction by remember(settings) { mutableStateOf(settings.direction) }
    var selectedReaderMode by remember(settings, readerMode) { mutableStateOf(readerMode) }
    var verticalMirrorMode by remember(settings) { mutableStateOf(settings.verticalMirrorMode) }
    var horizontalAutoMode by remember(settings) { mutableStateOf(settings.horizontalAutoMode) }
    var autoSwipeIntervalSeconds by remember(settings) {
        mutableIntStateOf(settings.autoAdvanceIntervalSeconds.coerceIn(1, 30))
    }
    var autoScrollSpeed by remember(settings) {
        mutableIntStateOf(settings.autoScrollSpeedDpPerSecond.coerceIn(
            ReaderSettings.MIN_AUTO_SCROLL_SPEED_DP_PER_SECOND,
            ReaderSettings.MAX_AUTO_SCROLL_SPEED_DP_PER_SECOND
        ))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reader settings") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 500.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Reading direction", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    FilterChip(
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer, selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer),
                        selected = direction == ReadingDirection.LTR,
                        onClick = { direction = ReadingDirection.LTR },
                        label = { Text("LTR") },
                        modifier = Modifier.semantics { contentDescription = "Left to right reading" }
                    )
                    FilterChip(
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer, selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer),
                        selected = direction == ReadingDirection.RTL,
                        onClick = { direction = ReadingDirection.RTL },
                        label = { Text("RTL") },
                        modifier = Modifier.semantics { contentDescription = "Right to left reading" }
                    )
                }
                Text("Reading mode", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    FilterChip(
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer, selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer),
                        selected = selectedReaderMode == ReaderMode.HORIZONTAL,
                        onClick = { selectedReaderMode = ReaderMode.HORIZONTAL },
                        label = { Text("Horizontal") },
                        modifier = Modifier.semantics { contentDescription = "Horizontal reader mode" }
                    )
                    FilterChip(
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer, selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer),
                        selected = selectedReaderMode == ReaderMode.VERTICAL_CONTINUOUS,
                        onClick = { selectedReaderMode = ReaderMode.VERTICAL_CONTINUOUS },
                        label = { Text("Vertical") },
                        modifier = Modifier.semantics { contentDescription = "Continuous vertical reader mode" }
                    )
                }
                if (selectedReaderMode == ReaderMode.HORIZONTAL) {
                    Text("Horizontal method", style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        FilterChip(
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer, selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer),
                            selected = horizontalAutoMode == HorizontalAutoMode.AUTO_SCROLL,
                            onClick = { horizontalAutoMode = HorizontalAutoMode.AUTO_SCROLL },
                            label = { Text("Auto-scroll") },
                            modifier = Modifier.semantics { contentDescription = "Horizontal method Auto-scroll" }
                        )
                        FilterChip(
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer, selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer),
                            selected = horizontalAutoMode == HorizontalAutoMode.AUTO_SWIPE,
                            onClick = { horizontalAutoMode = HorizontalAutoMode.AUTO_SWIPE },
                            label = { Text("Auto-swipe") },
                            modifier = Modifier.semantics { contentDescription = "Horizontal method Auto-swipe" }
                        )
                    }
                    if (horizontalAutoMode == HorizontalAutoMode.AUTO_SWIPE) {
                        NumericSettingStepper(
                            label = "Auto-swipe interval",
                            value = autoSwipeIntervalSeconds,
                            displayValue = "$autoSwipeIntervalSeconds seconds",
                            minimum = 1,
                            maximum = 30,
                            step = 1,
                            onValueChange = { autoSwipeIntervalSeconds = it }
                        )
                    }
                }
                if (selectedReaderMode == ReaderMode.VERTICAL_CONTINUOUS && mirroring) {
                    Text("TV layout", style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        FilterChip(
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer, selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer),
                            selected = verticalMirrorMode == VerticalMirrorMode.ROTATED_90,
                            onClick = { verticalMirrorMode = VerticalMirrorMode.ROTATED_90 },
                            label = { Text("Rotate 90°") },
                            modifier = Modifier.semantics { contentDescription = "TV vertical mode rotate 90 degrees" }
                        )
                        FilterChip(
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer, selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer),
                            selected = verticalMirrorMode != VerticalMirrorMode.ROTATED_90,
                            onClick = { verticalMirrorMode = VerticalMirrorMode.UPRIGHT },
                            label = { Text("Absolute Vertical") },
                            modifier = Modifier.semantics { contentDescription = "TV vertical mode upright" }
                        )
                    }
                    Text(
                        "Both modes follow the visible phone screen. Absolute Vertical stays upright; Rotate 90° turns the same segment.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                NumericSettingStepper(
                    label = "Auto-scroll speed",
                    value = autoScrollSpeed,
                    displayValue = "$autoScrollSpeed dp/s",
                    minimum = ReaderSettings.MIN_AUTO_SCROLL_SPEED_DP_PER_SECOND,
                    maximum = ReaderSettings.MAX_AUTO_SCROLL_SPEED_DP_PER_SECOND,
                    step = ReaderSettings.AUTO_SCROLL_SPEED_STEP_DP_PER_SECOND,
                    onValueChange = { autoScrollSpeed = it }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    ReaderSettings(
                        direction = direction,
                        tapZones = settings.tapZones,
                        presetName = settings.presetName,
                        presetFields = settings.presetFields.filterKeys {
                            it !in setOf("schema", "fit", "margin_dp")
                        },
                        autoAdvanceIntervalSeconds = autoSwipeIntervalSeconds,
                        horizontalAutoMode = horizontalAutoMode,
                        verticalMirrorMode = verticalMirrorMode,
                        autoScrollSpeedDpPerSecond = autoScrollSpeed
                    ),
                    selectedReaderMode
                )
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun phoneOrientationPreset(settings: ReaderSettings): String {
    val saved = settings.presetFields["orientation"] ?: return "default"
    return when (saved) {
        "portrait", "system", "default" -> saved
        "landscape" -> if (settings.presetFields["orientation_choice_version"] == "global-mode-default-v1") {
            "landscape"
        } else {
            // Earlier releases wrote landscape as the default even when the user had not chosen an override.
            "default"
        }
        else -> "default"
    }
}

@Composable
private fun NumericSettingStepper(
    label: String,
    value: Int,
    displayValue: String,
    minimum: Int,
    maximum: Int,
    step: Int,
    onValueChange: (Int) -> Unit
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        IconButton(
            enabled = value > minimum,
            onClick = { onValueChange((value - step).coerceAtLeast(minimum)) },
            modifier = Modifier.size(40.dp).semantics { contentDescription = "$label decrease" }
        ) { Text("−", fontSize = 22.sp) }
        Text(
            displayValue,
            modifier = Modifier.widthIn(min = 94.dp).semantics { contentDescription = "$label value: $value" },
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 1
        )
        IconButton(
            enabled = value < maximum,
            onClick = { onValueChange((value + step).coerceAtMost(maximum)) },
            modifier = Modifier.size(40.dp).semantics { contentDescription = "$label increase" }
        ) { Text("+", fontSize = 20.sp) }
    }
}


private tailrec fun Context.findActivityOrNull(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityOrNull()
    else -> null
}
