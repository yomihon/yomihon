package eu.kanade.tachiyomi.ui.reader.viewer.pager

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.view.LayoutInflater
import androidx.core.view.isVisible
import eu.kanade.presentation.util.formattedMessage
import eu.kanade.tachiyomi.data.ocr.decodeImageDecoderBitmap
import eu.kanade.tachiyomi.data.ocr.decodeImageDecoderBounds
import eu.kanade.tachiyomi.databinding.ReaderErrorBinding
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.reader.model.InsertPage
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.viewer.ReaderOcrPageIdentity
import eu.kanade.tachiyomi.ui.reader.viewer.ReaderOcrRegionSelection
import eu.kanade.tachiyomi.ui.reader.viewer.ReaderPageImageView
import eu.kanade.tachiyomi.ui.reader.viewer.ReaderProgressIndicator
import eu.kanade.tachiyomi.ui.webview.WebViewActivity
import eu.kanade.tachiyomi.util.view.isVisibleOnScreen
import eu.kanade.tachiyomi.widget.ViewPagerAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.domain.ocr.repository.OcrRepository
import mihon.domain.panel.interactor.DetectPanels
import okio.Buffer
import okio.BufferedSource
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.core.common.util.system.logcat
import tachiyomi.core.common.util.system.Panel
import tachiyomi.core.common.util.system.ReadingDirection
import tachiyomi.i18n.MR
import uy.kohesive.injekt.api.get
import uy.kohesive.injekt.injectLazy
import uy.kohesive.injekt.Injekt

/**
 * View of the ViewPager that contains a page of a chapter.
 */
@SuppressLint("ViewConstructor")
class PagerPageHolder(
    readerThemedContext: Context,
    val viewer: PagerViewer,
    val page: ReaderPage,
) : ReaderPageImageView(readerThemedContext), ViewPagerAdapter.PositionableView {

    private val ocrRepository: OcrRepository by injectLazy()
    private val detectPanels: DetectPanels by lazy { Injekt.get() }

    private var panels: List<Panel> = emptyList()
    private var currentPanelIndex = -1
    private var panelDetectionJob: Job? = null
    private var panelDetectionGeneration = 0
    private var pendingBackwardNavigation = false

    /**
     * Item that identifies this view. Needed by the adapter to not recreate views.
     */
    override val item
        get() = page

    /**
     * Loading progress bar to indicate the current progress.
     */
    private var progressIndicator: ReaderProgressIndicator? = null // = ReaderProgressIndicator(readerThemedContext)

    /**
     * Error layout to show when the image fails to load.
     */
    private var errorLayout: ReaderErrorBinding? = null

    private val scope = MainScope()

    /**
     * Job for loading the page and processing changes to the page's status.
     */
    private var loadJob: Job? = null

    init {
        setOcrPageIdentity(page.chapter.chapter.id, page.index)
        onOcrRegionClicked = regionTap@{ tap ->
            val chapterId = page.chapter.chapter.id
            viewer.activity.showOcrResult(
                ReaderOcrRegionSelection(
                    page = ReaderOcrPageIdentity(chapterId, page.index),
                    regionOrder = tap.regionOrder,
                    displayText = tap.displayText,
                    queryText = tap.queryText,
                    boundingBox = tap.boundingBox,
                    textOrientation = tap.textOrientation,
                    anchorRectOnScreen = tap.anchorRectOnScreen,
                    initialSelectionOffset = tap.initialSelectionOffset,
                ),
            )
        }
        loadJob = scope.launch { loadPageAndProcessStatus() }
    }

    /**
     * Called when this view is detached from the window. Unsubscribes any active subscription.
     */
    @SuppressLint("ClickableViewAccessibility")
    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        loadJob?.cancel()
        loadJob = null
        clearOcrPageIdentity()
        panelDetectionJob?.cancel()
        panelDetectionJob = null
    }

    private fun initProgressIndicator() {
        if (progressIndicator == null) {
            progressIndicator = ReaderProgressIndicator(context)
            addView(progressIndicator)
        }
    }

    /**
     * Loads the page and processes changes to the page's status.
     *
     * Returns immediately if the page has no PageLoader.
     * Otherwise, this function does not return. It will continue to process status changes until
     * the Job is cancelled.
     */
    private suspend fun loadPageAndProcessStatus() {
        val loader = page.chapter.pageLoader ?: return

        supervisorScope {
            launch(Dispatchers.IO) {
                loader.loadPage(page)
            }
            page.statusFlow.collectLatest { state ->
                when (state) {
                    Page.State.Queue -> setQueued()
                    Page.State.LoadPage -> setLoading()
                    Page.State.DownloadImage -> {
                        setDownloading()
                        page.progressFlow.collectLatest { value ->
                            progressIndicator?.setProgress(value)
                        }
                    }
                    Page.State.Ready -> setImage()
                    is Page.State.Error -> setError(state.error)
                }
            }
        }
    }

    /**
     * Called when the page is queued.
     */
    private fun setQueued() {
        initProgressIndicator()
        progressIndicator?.show()
        removeErrorLayout()
        setFileCropRect(null)
        clearCachedOcrResult()
    }

    /**
     * Called when the page is loading.
     */
    private fun setLoading() {
        initProgressIndicator()
        progressIndicator?.show()
        removeErrorLayout()
        setFileCropRect(null)
        clearCachedOcrResult()
    }

    /**
     * Called when the page is downloading.
     */
    private fun setDownloading() {
        initProgressIndicator()
        progressIndicator?.show()
        removeErrorLayout()
        setFileCropRect(null)
        clearCachedOcrResult()
    }

    /**
     * Called when the page is ready.
     */
    private suspend fun setImage() {
        progressIndicator?.setProgress(0)
        panels = emptyList()
        setPanelDebugDetections(emptyList())
        currentPanelIndex = -1
        pendingBackwardNavigation = false

        panelDetectionJob?.cancel()
        panelDetectionGeneration++

        val streamFn = page.stream ?: return

        try {
            val buffer = withContext(Dispatchers.IO) { streamFn().use { Buffer().readFrom(it) } }
            // Splitting, merging and sampling the background decode the image, which is CPU work
            val loadResult = withContext(Dispatchers.Default) {
                val source = process(item, buffer)
                val isAnimated = ImageUtil.isAnimatedAndSupported(source)
                val cropRect = if (!isAnimated && viewer.config.imageCropBorders) {
                    ImageUtil.detectBorderCrop(source)
                } else {
                    null
                }
                val background = if (!isAnimated && viewer.config.automaticBackground) {
                    ImageUtil.chooseBackground(context, source.peek().inputStream())
                } else {
                    null
                }
                val panelBitmap = if (!isAnimated && viewer.config.panelNavigation) {
                    decodePanelBitmap(source)
                } else {
                    null
                }
                LoadResult(source, isAnimated, background, panelBitmap, cropRect)
            }
            withContext(Dispatchers.Main) {
                setFileCropRect(loadResult.cropRect)
                setImage(
                    loadResult.source,
                    loadResult.isAnimated,
                    Config(
                        zoomDuration = viewer.config.doubleTapAnimDuration,
                        minimumScaleType = viewer.config.imageScaleType,
                        cropBorders = viewer.config.imageCropBorders,
                        zoomStartPosition = viewer.config.imageZoomType,
                        landscapeZoom = viewer.config.landscapeZoom,
                    ),
                )
                if (!loadResult.isAnimated) {
                    pageBackground = loadResult.background
                }
                removeErrorLayout()
                loadCachedOcrResult()
                maybeStartPanelDetection(loadResult)
            }
        } catch (e: Throwable) {
            logcat(LogPriority.ERROR, e)
            withContext(Dispatchers.Main) {
                setError(e)
            }
        }
    }

    private fun maybeStartPanelDetection(loadResult: LoadResult) {
        if (!viewer.config.panelNavigation || loadResult.isAnimated) {
            loadResult.panelBitmap?.bitmap?.recycle()
            setPanelDebugDetections(emptyList())
            logcat(LogPriority.VERBOSE) {
                "Panel nav detection skipped index=${page.index} enabled=${viewer.config.panelNavigation} animated=${loadResult.isAnimated}"
            }
            return
        }

        val generation = panelDetectionGeneration
        val cacheKey = panelDetectionCacheKey()
        val decoded = loadResult.panelBitmap
        if (decoded == null) {
            logcat(LogPriority.VERBOSE) { "Panel nav detection skipped index=${page.index}: no processed panel bitmap" }
            return
        }

        panelDetectionJob = scope.launch(Dispatchers.IO) {
            val result = try {
                detectPanels.await(
                    cacheKey = cacheKey,
                    image = decoded.bitmap,
                    originalWidth = decoded.originalWidth,
                    originalHeight = decoded.originalHeight,
                    direction = readingDirection(),
                )
            } finally {
                decoded.bitmap.recycle()
            }

            withContext(Dispatchers.Main) {
                if (generation != panelDetectionGeneration) return@withContext

                panels = result.panels
                if (eu.kanade.tachiyomi.BuildConfig.DEBUG) {
                    setPanelDebugDetections(result.debugPanels, result.debugBubbles)
                }
                currentPanelIndex = if (pendingBackwardNavigation && panels.isNotEmpty()) {
                    panels.size
                } else {
                    -1
                }
                pendingBackwardNavigation = false
                logcat(LogPriority.VERBOSE) {
                    "Panel nav detection assigned index=${page.index} panels=${panels.size} " +
                        "ordered=${panels.joinToString { it.rect.flattenToString() }} " +
                        "debug=${result.debugPanels.joinToString {
                            "${"%.2f".format(it.confidence)}@${it.rect.flattenToString()}"
                        }}"
                }
            }
        }
    }

    private fun decodePanelBitmap(source: BufferedSource): DecodedPanelBitmap? {
        val bounds = source.peek().inputStream().use(::decodeImageDecoderBounds)
        if (bounds == null) {
            logcat(LogPriority.VERBOSE) { "Panel nav decodeBitmap failed: bounds unavailable" }
            return null
        }

        val largestDimension = maxOf(bounds.width, bounds.height)
        if (largestDimension <= 0) {
            logcat(LogPriority.VERBOSE) { "Panel nav decodeBitmap failed: dimensions <= 0" }
            return null
        }

        val sampleSize = generateSequence(1) { it * 2 }
            .first { largestDimension / it <= 800 }

        val bitmap = source.peek().inputStream().use {
            decodeImageDecoderBitmap(it, sampleSize)
        }

        if (bitmap == null) {
            logcat(LogPriority.VERBOSE) {
                "Panel nav decodeBitmap failed: bitmap null after decode with sampleSize=$sampleSize"
            }
            return null
        }

        logcat(LogPriority.VERBOSE) {
            "Panel nav decodeBitmap success sampleSize=$sampleSize " +
                "bitmapSize=${bitmap.width}x${bitmap.height} " +
                "originalSize=${bounds.width}x${bounds.height} " +
                "config=${bitmap.config}"
        }

        return DecodedPanelBitmap(
            bitmap = bitmap,
            originalWidth = bounds.width,
            originalHeight = bounds.height,
        )
    }

    private fun readingDirection(): ReadingDirection {
        return when (viewer) {
            is R2LPagerViewer -> ReadingDirection.RTL
            is VerticalPagerViewer -> ReadingDirection.VERTICAL
            else -> ReadingDirection.LTR
        }
    }

    fun hasPanels(): Boolean = panels.isNotEmpty()

    fun hasNextPanel(): Boolean = hasPanels() && currentPanelIndex < panels.lastIndex

    fun hasPreviousPanel(): Boolean = hasPanels() && currentPanelIndex > 0

    fun zoomToNextPanel(): Boolean {
        var nextIndex = currentPanelIndex + 1
        while (nextIndex <= panels.lastIndex) {
            logcat(LogPriority.VERBOSE) {
                "Panel nav next attempt index=${page.index} currentPanelIndex=$currentPanelIndex nextIndex=$nextIndex rect=${panels[nextIndex].rect.flattenToString()}"
            }
            if (zoomToPanel(panels[nextIndex])) {
                currentPanelIndex = nextIndex
                logcat(LogPriority.VERBOSE) {
                    "Panel nav next result index=${page.index} zoomed=true currentPanelIndex=$currentPanelIndex"
                }
                return true
            }
            // Zoom was too small, skip to next
            nextIndex++
        }
        logcat(LogPriority.VERBOSE) {
            "Panel nav next unavailable index=${page.index} currentPanelIndex=$currentPanelIndex panelCount=${panels.size}"
        }
        return false
    }

    fun zoomToPreviousPanel(): Boolean {
        var previousIndex = currentPanelIndex - 1
        while (previousIndex >= 0) {
            logcat(LogPriority.VERBOSE) {
                "Panel nav previous attempt index=${page.index} currentPanelIndex=$currentPanelIndex previousIndex=$previousIndex rect=${panels[previousIndex].rect.flattenToString()}"
            }
            if (zoomToPanel(panels[previousIndex])) {
                currentPanelIndex = previousIndex
                logcat(LogPriority.VERBOSE) {
                    "Panel nav previous result index=${page.index} zoomed=true currentPanelIndex=$currentPanelIndex"
                }
                return true
            }
            // Zoom was too small, skip to previous
            previousIndex--
        }
        logcat(LogPriority.VERBOSE) {
            "Panel nav previous unavailable index=${page.index} currentPanelIndex=$currentPanelIndex panelCount=${panels.size}"
        }
        return false
    }

    protected override fun onPageReady(forward: Boolean) {
        logcat(LogPriority.VERBOSE) {
            "Panel nav onPageReady index=${page.index} forward=$forward panelCount=${panels.size} visible=${isVisibleOnScreen()}"
        }
        super.onPageReady(forward)
    }

    override fun onPageSelected(forward: Boolean) {
        super.onPageSelected(forward)
        // When navigating backward into a page, position after the last panel
        // so the first backward tap zooms to the last panel
        if (!forward) {
            if (hasPanels()) {
                currentPanelIndex = panels.size
            } else {
                pendingBackwardNavigation = true
            }
        }
        logcat(LogPriority.VERBOSE) {
            "Panel nav onPageSelected index=${page.index} forward=$forward panelCount=${panels.size} currentPanelIndex=$currentPanelIndex"
        }
    }

    private fun panelDetectionCacheKey(): String {
        val pageType = if (page is InsertPage) "insert" else "page"
        return buildString {
            append(page.chapter.chapter.id)
            append(':')
            append(page.index)
            append(':')
            append(pageType)
            append(':')
            append(page.url)
            append(':')
            append(page.imageUrl ?: "")
        }
    }

    private fun process(page: ReaderPage, imageSource: BufferedSource): BufferedSource {
        if (viewer.config.dualPageRotateToFit) {
            return rotateDualPage(imageSource)
        }

        if (!viewer.config.dualPageSplit) {
            return imageSource
        }

        if (page is InsertPage) {
            return splitInHalf(imageSource)
        }

        val isDoublePage = ImageUtil.isWideImage(imageSource)
        if (!isDoublePage) {
            return imageSource
        }

        onPageSplit(page)

        return splitInHalf(imageSource)
    }

    private fun rotateDualPage(imageSource: BufferedSource): BufferedSource {
        val isDoublePage = ImageUtil.isWideImage(imageSource)
        return if (isDoublePage) {
            val rotation = if (viewer.config.dualPageRotateToFitInvert) -90f else 90f
            ImageUtil.rotateImage(imageSource, rotation)
        } else {
            imageSource
        }
    }

    private fun splitInHalf(imageSource: BufferedSource): BufferedSource {
        var side = when {
            viewer is L2RPagerViewer && page is InsertPage -> ImageUtil.Side.RIGHT
            viewer !is L2RPagerViewer && page is InsertPage -> ImageUtil.Side.LEFT
            viewer is L2RPagerViewer && page !is InsertPage -> ImageUtil.Side.LEFT
            viewer !is L2RPagerViewer && page !is InsertPage -> ImageUtil.Side.RIGHT
            else -> error("We should choose a side!")
        }

        if (viewer.config.dualPageInvert) {
            side = when (side) {
                ImageUtil.Side.RIGHT -> ImageUtil.Side.LEFT
                ImageUtil.Side.LEFT -> ImageUtil.Side.RIGHT
            }
        }

        return ImageUtil.splitInHalf(imageSource, side)
    }

    private fun onPageSplit(page: ReaderPage) {
        val newPage = InsertPage(page)
        viewer.onPageSplit(page, newPage)
    }

    /**
     * Called when the page has an error.
     */
    private fun setError(error: Throwable?) {
        progressIndicator?.hide()
        showErrorLayout(error)
        setFileCropRect(null)
        clearCachedOcrResult()
    }

    override fun onImageLoaded() {
        super.onImageLoaded()
        progressIndicator?.hide()
    }

    /**
     * Called when an image fails to decode.
     */
    override fun onImageLoadError(error: Throwable?) {
        super.onImageLoadError(error)
        setError(error)
    }

    private fun loadCachedOcrResult() {
        val chapterId = page.chapter.chapter.id
        scope.launch(Dispatchers.IO) {
            val cachedResult = ocrRepository.getCachedPage(chapterId, page.index)
            withContext(Dispatchers.Main) {
                setCachedOcrResult(cachedResult)
                viewer.activity.syncActiveOcrOverlay()
            }
        }
    }

    /**
     * Called when an image is zoomed in/out.
     */
    override fun onScaleChanged(newScale: Float) {
        super.onScaleChanged(newScale)
        viewer.activity.hideMenu()
    }

    private fun showErrorLayout(error: Throwable?): ReaderErrorBinding {
        if (errorLayout == null) {
            errorLayout = ReaderErrorBinding.inflate(LayoutInflater.from(context), this, true)
            errorLayout?.actionRetry?.viewer = viewer
            errorLayout?.actionRetry?.setOnClickListener {
                page.chapter.pageLoader?.retryPage(page)
            }
        }

        val imageUrl = page.imageUrl
        errorLayout?.actionOpenInWebView?.isVisible = imageUrl != null
        if (imageUrl != null) {
            if (imageUrl.startsWith("http", true)) {
                errorLayout?.actionOpenInWebView?.viewer = viewer
                errorLayout?.actionOpenInWebView?.setOnClickListener {
                    val sourceId = viewer.activity.viewModel.manga?.source

                    val intent = WebViewActivity.newIntent(context, imageUrl, sourceId)
                    context.startActivity(intent)
                }
            }
        }

        errorLayout?.errorMessage?.text = with(context) { error?.formattedMessage }
            ?: context.stringResource(MR.strings.decode_image_error)

        errorLayout?.root?.isVisible = true
        return errorLayout!!
    }

    /**
     * Removes the decode error layout from the holder, if found.
     */
    private fun removeErrorLayout() {
        errorLayout?.root?.isVisible = false
        errorLayout = null
    }
}

private data class LoadResult(
    val source: BufferedSource,
    val isAnimated: Boolean,
    val background: Drawable?,
    val panelBitmap: DecodedPanelBitmap?,
    val cropRect: android.graphics.Rect?,
)

private data class DecodedPanelBitmap(
    val bitmap: Bitmap,
    val originalWidth: Int,
    val originalHeight: Int,
)
