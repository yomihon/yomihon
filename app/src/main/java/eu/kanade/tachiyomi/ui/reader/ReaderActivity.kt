package eu.kanade.tachiyomi.ui.reader

import android.annotation.SuppressLint
import android.app.assist.AssistContent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.View.LAYER_TYPE_HARDWARE
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import androidx.core.graphics.Insets
import androidx.core.net.toUri
import androidx.core.transition.doOnEnd
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import com.google.android.material.transition.platform.MaterialContainerTransform
import com.hippo.unifile.UniFile
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.Inject
import eu.kanade.domain.base.BasePreferences
import eu.kanade.domain.dictionary.DictionaryPreferences
import eu.kanade.domain.dictionary.OcrResultPresentation
import eu.kanade.presentation.reader.DisplayRefreshHost
import eu.kanade.presentation.reader.OcrLoadingIndicator
import eu.kanade.presentation.reader.OcrResultOverlay
import eu.kanade.presentation.reader.OcrResultPopupSettings
import eu.kanade.presentation.reader.OcrSelectionOverlay
import eu.kanade.presentation.reader.OrientationSelectDialog
import eu.kanade.presentation.reader.ReaderContentOverlay
import eu.kanade.presentation.reader.ReaderPageActionsDialog
import eu.kanade.presentation.reader.ReaderPageIndicator
import eu.kanade.presentation.reader.ReadingModeSelectDialog
import eu.kanade.presentation.reader.appbars.ReaderAppBars
import eu.kanade.presentation.reader.components.ChapterNavigatorType
import eu.kanade.presentation.reader.settings.ReaderSettingsDialog
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.coil.ImageDecoder
import eu.kanade.tachiyomi.data.notification.NotificationReceiver
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.data.saver.Image
import eu.kanade.tachiyomi.data.saver.ImageSaver
import eu.kanade.tachiyomi.databinding.ReaderActivityBinding
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.ui.base.activity.BaseActivity
import eu.kanade.tachiyomi.ui.dictionary.DictionarySearchViewModel
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.ui.reader.ReaderViewModel.SetAsCoverResult.AddToLibraryFirst
import eu.kanade.tachiyomi.ui.reader.ReaderViewModel.SetAsCoverResult.Error
import eu.kanade.tachiyomi.ui.reader.ReaderViewModel.SetAsCoverResult.Success
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.model.ViewerChapters
import eu.kanade.tachiyomi.ui.reader.setting.ReaderOrientation
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import eu.kanade.tachiyomi.ui.reader.setting.ReaderSettingsViewModel
import eu.kanade.tachiyomi.ui.reader.setting.ReadingMode
import eu.kanade.tachiyomi.ui.reader.viewer.ReaderActiveOcrOverlay
import eu.kanade.tachiyomi.ui.reader.viewer.ReaderOcrRegionSelection
import eu.kanade.tachiyomi.ui.reader.viewer.ReaderProgressIndicator
import eu.kanade.tachiyomi.ui.reader.viewer.ReaderSelectionCapture
import eu.kanade.tachiyomi.ui.reader.viewer.ReaderSelectionRegion
import eu.kanade.tachiyomi.ui.reader.viewer.ocrPageIdentity
import eu.kanade.tachiyomi.ui.reader.viewer.pager.R2LPagerViewer
import eu.kanade.tachiyomi.ui.reader.viewer.queryRangeToDisplayRange
import eu.kanade.tachiyomi.ui.reader.viewer.searchTextForOffset
import eu.kanade.tachiyomi.ui.webview.WebViewActivity
import eu.kanade.tachiyomi.util.system.openInBrowser
import eu.kanade.tachiyomi.util.system.readerBackgroundColor
import eu.kanade.tachiyomi.util.system.toShareIntent
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.tachiyomi.util.view.setComposeContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.app.di.AppGraph
import mihon.core.metro.metroGraph
import mihon.domain.dictionary.model.DictionaryTerm
import mihon.domain.dictionary.model.MangaSource
import tachiyomi.core.common.Constants
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.ankidroid.service.AnkiDroidPreferences
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.util.collectAsState
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.time.Duration.Companion.seconds

class ReaderActivity : BaseActivity() {

    private val graph: AppGraph by lazy { metroGraph() }

    companion object {
        fun newIntent(context: Context, mangaId: Long?, chapterId: Long?): Intent {
            return Intent(context, ReaderActivity::class.java).apply {
                putExtra("manga", mangaId)
                putExtra("chapter", chapterId)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
        }
    }

    @Inject private lateinit var readerPreferences: ReaderPreferences

    @Inject private lateinit var preferences: BasePreferences

    @Inject private lateinit var dictionaryPreferences: DictionaryPreferences

    @Inject private lateinit var ankiDroidPreferences: AnkiDroidPreferences

    @Inject private lateinit var imageSaver: ImageSaver

    private val selectionBitmapCropper by lazy { graph.readerSelectionCropper }
    private val dictionarySearchViewModel by viewModels<DictionarySearchViewModel> { graph.viewModelFactory }

    lateinit var binding: ReaderActivityBinding

    val viewModel by viewModels<ReaderViewModel> { graph.viewModelFactory }
    private var assistUrl: String? = null

    /**
     * Configuration at reader level, like background color or forced orientation.
     */
    private var config: ReaderConfig? = null

    private var menuToggleToast: Toast? = null
    private var readingModeToast: Toast? = null
    private val displayRefreshHost = DisplayRefreshHost()

    private val windowInsetsController by lazy { WindowInsetsControllerCompat(window, window.decorView) }

    private var loadingIndicator: ReaderProgressIndicator? = null

    /**
     * The most recent touch event seen by the activity.
     */
    private var lastTouchEvent: MotionEvent? = null

    private var ocrDragStart by mutableStateOf<Offset?>(null)
    private var ocrDragEnd by mutableStateOf<Offset?>(null)
    private var activeOcrOverlaySession by mutableStateOf<ActiveOcrOverlaySession?>(null)
    private var selectionAction: SelectionAction = SelectionAction.ProcessOcr
    private var isTapExitEnabled = false

    private data class ActiveOcrOverlaySession(
        val selection: ReaderOcrRegionSelection,
        val anchorRectInDialogRoot: android.graphics.RectF,
        val highlightRange: Pair<Int, Int>? = null,
    ) {
        val overlay: ReaderActiveOcrOverlay
            get() = ReaderActiveOcrOverlay(
                page = selection.page,
                regionOrder = selection.regionOrder,
                displayText = selection.displayText,
                queryText = selection.queryText,
                boundingBox = selection.boundingBox,
                textOrientation = selection.textOrientation,
                highlightRange = highlightRange,
            )

        fun matches(selection: ReaderOcrRegionSelection): Boolean {
            return this.selection.page == selection.page &&
                this.selection.regionOrder == selection.regionOrder
        }
    }

    private sealed interface SelectionAction {
        data object ProcessOcr : SelectionAction

        data class ExportImageToAnki(
            val terms: List<DictionaryTerm>,
            val mangaSource: MangaSource?,
        ) : SelectionAction
    }

    private fun resetOcrDrag() {
        ocrDragStart = null
        ocrDragEnd = null
        isTapExitEnabled = false
    }

    private fun screenRectToDialogRootRect(rect: android.graphics.RectF): android.graphics.RectF {
        val location = IntArray(2)
        binding.root.getLocationOnScreen(location)
        return android.graphics.RectF(
            rect.left - location[0],
            rect.top - location[1],
            rect.right - location[0],
            rect.bottom - location[1],
        )
    }

    private fun dialogRootRectToScreenRect(rect: android.graphics.RectF): android.graphics.RectF {
        val location = IntArray(2)
        binding.root.getLocationOnScreen(location)
        return android.graphics.RectF(
            rect.left + location[0],
            rect.top + location[1],
            rect.right + location[0],
            rect.bottom + location[1],
        )
    }

    var isScrollingThroughPages = false
        private set

    /**
     * Called when the activity is created. Initializes the presenter and configuration.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        graph.inject(this)
        registerSecureActivity(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(
                OVERRIDE_TRANSITION_OPEN,
                R.anim.shared_axis_x_push_enter,
                R.anim.shared_axis_x_push_exit,
            )
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.shared_axis_x_push_enter, R.anim.shared_axis_x_push_exit)
        }

        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        windowInsetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        super.onCreate(savedInstanceState)

        binding = ReaderActivityBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.setComposeOverlay()

        if (!viewModel.hasValidArgs) {
            finish()
            return
        }

        NotificationReceiver.dismissNotification(
            this,
            viewModel.mangaId.hashCode(),
            Notifications.ID_NEW_CHAPTERS,
        )

        config = ReaderConfig()
        setMenuVisibility(viewModel.state.value.menuVisible)

        // Finish when incognito mode is disabled
        preferences.incognitoMode.changes()
            .drop(1)
            .onEach { if (!it) finish() }
            .launchIn(lifecycleScope)

        viewModel.state
            .map { it.initError }
            .distinctUntilChanged()
            .filterNotNull()
            .onEach(::setInitialChapterError)
            .launchIn(lifecycleScope)

        viewModel.state
            .map { it.isLoadingAdjacentChapter }
            .distinctUntilChanged()
            .onEach(::setProgressDialog)
            .launchIn(lifecycleScope)

        viewModel.state
            .map { it.manga }
            .distinctUntilChanged()
            .filterNotNull()
            .onEach { updateViewer() }
            .launchIn(lifecycleScope)

        viewModel.state
            .map { it.viewerChapters }
            .distinctUntilChanged()
            .filterNotNull()
            .onEach(::setChapters)
            .launchIn(lifecycleScope)

        viewModel.eventFlow
            .onEach { event ->
                when (event) {
                    ReaderViewModel.Event.ReloadViewerChapters -> {
                        viewModel.state.value.viewerChapters?.let(::setChapters)
                    }
                    ReaderViewModel.Event.PageChanged -> {
                        displayRefreshHost.flash()
                    }
                    is ReaderViewModel.Event.SetOrientation -> {
                        setOrientation(event.orientation)
                    }
                    is ReaderViewModel.Event.SavedImage -> {
                        onSaveImageResult(event.result)
                    }
                    is ReaderViewModel.Event.ShareImage -> {
                        onShareImageResult(event.uri, event.page)
                    }
                    is ReaderViewModel.Event.CopyImage -> {
                        onCopyImageResult(event.uri)
                    }
                    is ReaderViewModel.Event.SetCoverResult -> {
                        onSetAsCoverResult(event.result)
                    }
                    ReaderViewModel.Event.OcrNoTextFound -> {
                        clearActiveOcrOverlaySession()
                        toast(MR.strings.no_results_found)
                    }
                    ReaderViewModel.Event.OcrMemoryError -> {
                        clearActiveOcrOverlaySession()
                        toast(MR.strings.ocr_memory_error)
                    }
                    ReaderViewModel.Event.OcrInitializationError -> {
                        clearActiveOcrOverlaySession()
                        toast(MR.strings.ocr_initialization_error)
                    }
                    ReaderViewModel.Event.OcrError -> {
                        clearActiveOcrOverlaySession()
                        toast(MR.strings.error_unknown)
                    }
                }
            }
            .launchIn(lifecycleScope)
    }

    private fun ReaderActivityBinding.setComposeOverlay(): Unit = composeOverlay.setComposeContent {
        val state by viewModel.state.collectAsState()
        val showPageNumber by readerPreferences.showPageNumber.collectAsState()
        val dimOcrBackground by dictionaryPreferences.ocrResultDimBackground().collectAsState()
        val ocrResultPresentation by dictionaryPreferences.ocrResultPresentation().collectAsState()
        val ocrPopupWidthDp by dictionaryPreferences.ocrResultPopupWidthDp().collectAsState()
        val ocrPopupHeightDp by dictionaryPreferences.ocrResultPopupHeightDp().collectAsState()
        val ocrPopupScalePercent by dictionaryPreferences.ocrResultPopupScalePercent().collectAsState()

        val settingsViewModel = remember {
            ReaderSettingsViewModel(
                readerState = viewModel.state,
                onChangeReadingMode = viewModel::setMangaReadingMode,
                onChangeOrientation = viewModel::setMangaOrientationType,
                preferences = readerPreferences,
            )
        }

        // Initialize dictionary search model
        LaunchedEffect(Unit) {
            dictionarySearchViewModel.refreshDictionaries()
        }

        LaunchedEffect(Unit) {
            dictionarySearchViewModel.events.collectLatest { event ->
                when (event) {
                    is DictionarySearchViewModel.Event.ShowError -> {
                        when (val payload = event.message) {
                            is DictionarySearchViewModel.UiMessage.Resource -> {
                                toast(payload.value)
                            }
                            is DictionarySearchViewModel.UiMessage.Text -> {
                                toast(payload.value)
                            }
                        }
                    }
                    is DictionarySearchViewModel.Event.ShowMessage -> {
                        when (val payload = event.message) {
                            is DictionarySearchViewModel.UiMessage.Resource -> {
                                toast(payload.value)
                            }
                            is DictionarySearchViewModel.UiMessage.Text -> {
                                toast(payload.value)
                            }
                        }
                    }
                }
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            if (!state.menuVisible && showPageNumber) {
                ReaderPageIndicator(
                    currentPage = state.currentPage,
                    totalPages = state.totalPages,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding(),
                )
            }

            ContentOverlay(state = state)

            AppBars(state = state)

            // OCR selection overlay
            if (state.ocrSelectionMode) {
                OcrSelectionOverlay(
                    onCancel = ::exitOcrMode,
                    instructionText = when (selectionAction) {
                        SelectionAction.ProcessOcr -> AnnotatedString(stringResource(MR.strings.ocr_select_region))
                        is SelectionAction.ExportImageToAnki -> AnnotatedString(
                            stringResource(MR.strings.anki_select_image_region),
                        )
                    },
                    startPoint = ocrDragStart,
                    endPoint = ocrDragEnd,
                )
            }

            // OCR loading bar at bottom of screen
            OcrLoadingIndicator(
                visible = state.isProcessingOcr,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        val onDismissRequest = viewModel::closeDialog
        val onDismissOcrResult = ::dismissActiveOcrOverlaySession
        when (val dialog = state.dialog) {
            is ReaderViewModel.Dialog.Loading -> {
                AlertDialog(
                    onDismissRequest = {},
                    confirmButton = {},
                    text = {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator()
                            Text(stringResource(MR.strings.loading))
                        }
                    },
                )
            }
            is ReaderViewModel.Dialog.Settings -> {
                ReaderSettingsDialog(
                    onDismissRequest = onDismissRequest,
                    onShowMenus = { setMenuVisibility(true) },
                    onHideMenus = { setMenuVisibility(false) },
                    viewModel = settingsViewModel,
                )
            }
            is ReaderViewModel.Dialog.ReadingModeSelect -> {
                ReadingModeSelectDialog(
                    onDismissRequest = onDismissRequest,
                    viewModel = settingsViewModel,
                    onChange = { stringRes ->
                        menuToggleToast?.cancel()
                        if (!readerPreferences.showReadingMode.get()) {
                            menuToggleToast = toast(stringRes)
                        }
                    },
                )
            }
            is ReaderViewModel.Dialog.OrientationModeSelect -> {
                OrientationSelectDialog(
                    onDismissRequest = onDismissRequest,
                    viewModel = settingsViewModel,
                    onChange = { stringRes ->
                        menuToggleToast?.cancel()
                        menuToggleToast = toast(stringRes)
                    },
                )
            }
            is ReaderViewModel.Dialog.PageActions -> {
                ReaderPageActionsDialog(
                    onDismissRequest = onDismissRequest,
                    onSetAsCover = viewModel::setAsCover,
                    onShare = viewModel::shareImage,
                    onSave = viewModel::saveImage,
                )
            }
            is ReaderViewModel.Dialog.OcrResult -> {
                val searchState by dictionarySearchViewModel.state.collectAsState()
                LaunchedEffect(activeOcrOverlaySession?.selection, searchState.results?.highlightRange) {
                    updateActiveOcrOverlayHighlight(
                        activeOcrOverlaySession?.selection?.displayText?.let {
                            queryRangeToDisplayRange(it, searchState.results?.highlightRange)
                        },
                    )
                }
                OcrResultOverlay(
                    onDismissRequest = onDismissOcrResult,
                    presentation = when (dialog.origin) {
                        ReaderViewModel.OcrResultOrigin.CachedPageTap -> ocrResultPresentation
                        ReaderViewModel.OcrResultOrigin.ManualSelection -> OcrResultPresentation.SHEET
                    },
                    popupSettings = OcrResultPopupSettings(
                        widthDp = ocrPopupWidthDp,
                        heightDp = ocrPopupHeightDp,
                        contentScale = ocrPopupScalePercent / 100f,
                    ),
                    dimBackground = dimOcrBackground,
                    queryText = dialog.queryText,
                    initialSearchText = dialog.initialSearchText,
                    anchorRect = activeOcrOverlaySession?.anchorRectInDialogRoot,
                    onCopyText = {
                        val clipboard = getSystemService<ClipboardManager>()
                        clipboard?.setPrimaryClip(
                            ClipData.newPlainText(null, searchState.query),
                        )
                        toast(MR.strings.action_copy_to_clipboard)
                    },
                    searchState = searchState,
                    onQueryChange = dictionarySearchViewModel::updateQuery,
                    onSearch = dictionarySearchViewModel::search,
                    onTermGroupClick = { terms ->
                        lifecycleScope.launch(Dispatchers.IO) {
                            if (
                                ankiDroidPreferences.croppedImageExport().get() &&
                                viewModel.state.value.dialog is ReaderViewModel.Dialog.OcrResult
                            ) {
                                withContext(Dispatchers.Main) {
                                    dismissActiveOcrOverlaySession()
                                    enterImageExportSelectionMode(terms, dialog.mangaSource)
                                }
                            } else {
                                val uri = viewModel.getCurrentPageUri()
                                dictionarySearchViewModel.addGroupToAnki(terms, uri, dialog.mangaSource)
                            }
                        }
                    },
                    onPlayAudioClick = dictionarySearchViewModel::fetchAndPlayAudio,
                )
            }
            null -> {}
        }
    }

    /**
     * Called when the activity is destroyed. Cleans up the viewer, configuration and any view.
     */
    override fun onDestroy() {
        super.onDestroy()
        viewModel.state.value.viewer?.destroy()
        config = null
        menuToggleToast?.cancel()
        readingModeToast?.cancel()
    }

    override fun onPause() {
        viewModel.saveHistory()
        super.onPause()
    }

    /**
     * Set menu visibility again on activity resume to apply immersive mode again if needed.
     * Helps with rotations.
     */
    override fun onResume() {
        super.onResume()
        viewModel.restartReadTimer()
        setMenuVisibility(viewModel.state.value.menuVisible)
    }

    /**
     * Called when the window focus changes. It sets the menu visibility to the last known state
     * to apply immersive mode again if needed.
     */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            setMenuVisibility(viewModel.state.value.menuVisible)
        }
    }

    override fun onProvideAssistContent(outContent: AssistContent) {
        super.onProvideAssistContent(outContent)
        assistUrl?.let { outContent.webUri = it.toUri() }
    }

    /**
     * Called when the user clicks the back key or the button on the toolbar. The call is
     * delegated to the presenter.
     */
    override fun finish() {
        viewModel.onActivityFinish()
        super.finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(
                OVERRIDE_TRANSITION_CLOSE,
                R.anim.shared_axis_x_pop_enter,
                R.anim.shared_axis_x_pop_exit,
            )
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.shared_axis_x_pop_enter, R.anim.shared_axis_x_pop_exit)
        }
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_N) {
            loadNextChapter()
            return true
        } else if (keyCode == KeyEvent.KEYCODE_P) {
            loadPreviousChapter()
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    /**
     * Dispatches a key event. If the viewer doesn't handle it, call the default implementation.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val handled = viewModel.state.value.viewer?.handleKeyEvent(event) ?: false
        return handled || super.dispatchKeyEvent(event)
    }

    /**
     * Dispatches a generic motion event. If the viewer doesn't handle it, call the default
     * implementation.
     */
    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        val handled = viewModel.state.value.viewer?.handleGenericMotionEvent(event) ?: false
        return handled || super.dispatchGenericMotionEvent(event)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        lastTouchEvent?.recycle()
        lastTouchEvent = MotionEvent.obtain(ev)

        if (::binding.isInitialized && viewModel.state.value.ocrSelectionMode) {
            val loc = IntArray(2)
            binding.root.getLocationOnScreen(loc)
            val x = ev.rawX - loc[0]
            val y = ev.rawY - loc[1]

            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    isTapExitEnabled = true
                    ocrDragStart = Offset(x, y)
                    ocrDragEnd = Offset(x, y)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (ocrDragStart == null) {
                        ocrDragStart = Offset(x, y)
                    }
                    ocrDragEnd = Offset(x, y)
                }
                MotionEvent.ACTION_UP -> {
                    val start = ocrDragStart
                    val end = ocrDragEnd ?: Offset(x, y)
                    if (start != null) {
                        val left = min(start.x, end.x)
                        val top = min(start.y, end.y)
                        val right = max(start.x, end.x)
                        val bottom = max(start.y, end.y)

                        if (abs(right - left) > 20 && abs(bottom - top) > 20) {
                            handleSelectedRegion(
                                rect = android.graphics.RectF(left, top, right, bottom),
                            )
                            resetOcrDrag()
                            return true
                        } else if (isTapExitEnabled) {
                            exitOcrMode()
                        }
                    }
                    resetOcrDrag()
                }
                MotionEvent.ACTION_CANCEL -> {
                    resetOcrDrag()
                    exitOcrMode()
                }
            }

            return true
        }
        return super.dispatchTouchEvent(ev)
    }

    @Composable
    private fun ContentOverlay(state: ReaderViewModel.State) {
        val flashOnPageChange by readerPreferences.flashOnPageChange.collectAsState()

        val colorOverlayEnabled by readerPreferences.colorFilter.collectAsState()
        val colorOverlay by readerPreferences.colorFilterValue.collectAsState()
        val colorOverlayMode by readerPreferences.colorFilterMode.collectAsState()
        val colorOverlayBlendMode = remember(colorOverlayMode) {
            ReaderPreferences.ColorFilterMode.getOrNull(colorOverlayMode)?.second
        }

        ReaderContentOverlay(
            brightness = state.brightnessOverlayValue,
            color = colorOverlay.takeIf { colorOverlayEnabled },
            colorBlendMode = colorOverlayBlendMode,
        )

        if (flashOnPageChange) {
            DisplayRefreshHost(hostState = displayRefreshHost)
        }
    }

    @Composable
    fun AppBars(state: ReaderViewModel.State) {
        val isHttpSource = state.source is HttpSource

        val cropBorderPaged by readerPreferences.cropBorders.collectAsState()
        val cropBorderWebtoon by readerPreferences.cropBordersWebtoon.collectAsState()
        val isPagerType = ReadingMode.isPagerType(viewModel.getMangaReadingMode())
        val cropEnabled = if (isPagerType) cropBorderPaged else cropBorderWebtoon

        val verticalNavigatorModes by readerPreferences.verticalNavigator.collectAsState()
        val verticalNavigator = verticalNavigatorModes.contains(
            ReadingMode.fromPreference(viewModel.getMangaReadingMode()),
        )
        val verticalNavigatorOnLeft by readerPreferences.verticalNavigatorOnLeft.collectAsState()
        val verticalNavigatorHeight by readerPreferences.verticalNavigatorHeight.collectAsState()

        ReaderAppBars(
            visible = state.menuVisible,

            mangaTitle = state.manga?.title,
            chapterTitle = state.currentChapter?.chapter?.name,
            navigateUp = onBackPressedDispatcher::onBackPressed,
            onClickTopAppBar = ::openMangaScreen,
            bookmarked = state.bookmarked,
            onToggleBookmarked = viewModel::toggleChapterBookmark,
            onOpenInWebView = ::openChapterInWebView.takeIf { isHttpSource },
            onOpenInBrowser = ::openChapterInBrowser.takeIf { isHttpSource },
            onShare = ::shareChapter.takeIf { isHttpSource },

            chapterNavigatorType = if (!verticalNavigator) {
                if (state.viewer is R2LPagerViewer) {
                    ChapterNavigatorType.HORIZONTAL_RTL
                } else {
                    ChapterNavigatorType.HORIZONTAL_LTR
                }
            } else {
                if (verticalNavigatorOnLeft) {
                    ChapterNavigatorType.VERTICAL_LEFT
                } else {
                    ChapterNavigatorType.VERTICAL_RIGHT
                }
            },
            verticalNavigatorHeight = verticalNavigatorHeight / 100f,
            onNextChapter = ::loadNextChapter,
            enabledNext = state.viewerChapters?.nextChapter != null,
            onPreviousChapter = ::loadPreviousChapter,
            enabledPrevious = state.viewerChapters?.prevChapter != null,
            currentPage = state.currentPage,
            totalPages = state.totalPages,
            onPageIndexChange = {
                isScrollingThroughPages = true
                moveToPageIndex(it)
            },
            onPageIndexChangeFinished = {
                isScrollingThroughPages = false
            },

            readingMode = ReadingMode.fromPreference(
                viewModel.getMangaReadingMode(resolveDefault = false),
            ),
            onClickReadingMode = viewModel::openReadingModeSelectDialog,
            orientation = ReaderOrientation.fromPreference(
                viewModel.getMangaOrientation(resolveDefault = false),
            ),
            onClickOrientation = viewModel::openOrientationModeSelectDialog,
            cropEnabled = cropEnabled,
            onClickCropBorder = {
                val enabled = viewModel.toggleCropBorders()
                menuToggleToast?.cancel()
                menuToggleToast = toast(if (enabled) MR.strings.on else MR.strings.off)
            },
            onClickSettings = viewModel::openSettingsDialog,
            onClickOcr = ::enterOcrMode,
        )
    }

    /**
     * Sets the visibility of the menu according to [visible].
     */
    private fun setMenuVisibility(visible: Boolean) {
        viewModel.showMenus(visible)
        if (visible) {
            windowInsetsController.show(WindowInsetsCompat.Type.systemBars())
        } else if (readerPreferences.fullscreen.get()) {
            windowInsetsController.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    /**
     * Called from the presenter when a manga is ready. Used to instantiate the appropriate viewer.
     */
    private fun updateViewer() {
        val prevViewer = viewModel.state.value.viewer
        val newViewer = ReadingMode.toViewer(viewModel.getMangaReadingMode(), this)

        if (window.sharedElementEnterTransition is MaterialContainerTransform) {
            // Wait until transition is complete to avoid crash on API 26
            window.sharedElementEnterTransition.doOnEnd {
                setOrientation(viewModel.getMangaOrientation())
            }
        } else {
            setOrientation(viewModel.getMangaOrientation())
        }

        // Destroy previous viewer if there was one
        if (prevViewer != null) {
            prevViewer.destroy()
            binding.viewerContainer.removeAllViews()
        }
        viewModel.onViewerLoaded(newViewer)
        updateViewerInset(readerPreferences.fullscreen.get(), readerPreferences.drawUnderCutout.get())
        binding.viewerContainer.addView(newViewer.getView())

        if (readerPreferences.showReadingMode.get()) {
            showReadingModeToast(viewModel.getMangaReadingMode())
        }

        loadingIndicator = ReaderProgressIndicator(this)
        binding.readerContainer.addView(loadingIndicator)

        startPostponedEnterTransition()
    }

    private fun openMangaScreen() {
        viewModel.manga?.id?.let { id ->
            startActivity(
                Intent(this, MainActivity::class.java).apply {
                    action = Constants.SHORTCUT_MANGA
                    putExtra(Constants.MANGA_EXTRA, id)
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                },
            )
        }
    }

    private fun openChapterInWebView() {
        val manga = viewModel.manga ?: return
        val source = viewModel.getSource() ?: return
        assistUrl?.let {
            val intent = WebViewActivity.newIntent(this@ReaderActivity, it, source.id, manga.title)
            startActivity(intent)
        }
    }

    private fun openChapterInBrowser() {
        assistUrl?.let {
            openInBrowser(it.toUri(), forceDefaultBrowser = false)
        }
    }

    private fun shareChapter() {
        assistUrl?.let {
            val intent = it.toUri().toShareIntent(this, type = "text/plain")
            startActivity(intent)
        }
    }

    private fun showReadingModeToast(mode: Int) {
        try {
            readingModeToast?.cancel()
            readingModeToast = toast(ReadingMode.fromPreference(mode).stringRes)
        } catch (_: ArrayIndexOutOfBoundsException) {
            logcat(LogPriority.ERROR) { "Unknown reading mode: $mode" }
        }
    }

    /**
     * Called from the presenter whenever a new [viewerChapters] have been set. It delegates the
     * method to the current viewer, but also set the subtitle on the toolbar, and
     * hides or disables the reader prev/next buttons if there's a prev or next chapter
     */
    @SuppressLint("RestrictedApi")
    private fun setChapters(viewerChapters: ViewerChapters) {
        binding.readerContainer.removeView(loadingIndicator)
        viewModel.state.value.viewer?.setChapters(viewerChapters)

        lifecycleScope.launch(Dispatchers.IO) {
            viewModel.getChapterUrl()?.let { url ->
                assistUrl = url
            }
        }
    }

    /**
     * Called from the presenter if the initial load couldn't load the pages of the chapter. In
     * this case the activity is closed and a toast is shown to the user.
     */
    private fun setInitialChapterError(error: Throwable) {
        logcat(LogPriority.ERROR, error)
        finish()
        toast(error.message)
    }

    /**
     * Called from the presenter whenever it's loading the next or previous chapter. It shows or
     * dismisses a non-cancellable dialog to prevent user interaction according to the value of
     * [show]. This is only used when the next/previous buttons on the toolbar are clicked; the
     * other cases are handled with chapter transitions on the viewers and chapter preloading.
     */
    private fun setProgressDialog(show: Boolean) {
        if (show) {
            viewModel.showLoadingDialog()
        } else {
            viewModel.closeDialog()
        }
    }

    /**
     * Moves the viewer to the given page [index]. It does nothing if the viewer is null or the
     * page is not found.
     */
    private fun moveToPageIndex(index: Int) {
        val viewer = viewModel.state.value.viewer ?: return
        val currentChapter = viewModel.state.value.currentChapter ?: return
        val page = currentChapter.pages?.getOrNull(index) ?: return
        viewer.moveToPage(page)
    }

    /**
     * Tells the presenter to load the next chapter and mark it as active. The progress dialog
     * should be automatically shown.
     */
    private fun loadNextChapter() {
        lifecycleScope.launch {
            viewModel.loadNextChapter()
            moveToPageIndex(0)
        }
    }

    /**
     * Tells the presenter to load the previous chapter and mark it as active. The progress dialog
     * should be automatically shown.
     */
    private fun loadPreviousChapter() {
        lifecycleScope.launch {
            viewModel.loadPreviousChapter()
            moveToPageIndex(0)
        }
    }

    /**
     * Called from the viewer whenever a [page] is marked as active. It updates the values of the
     * bottom menu and delegates the change to the presenter.
     */
    fun onPageSelected(page: ReaderPage) {
        if (activeOcrOverlaySession?.selection?.page?.let { it != page.ocrPageIdentity() } == true) {
            dismissActiveOcrOverlaySession()
        }
        viewModel.onPageSelected(page)
    }

    /**
     * Called from the viewer whenever a [page] is long clicked. A bottom sheet with a list of
     * actions to perform is shown.
     */
    fun onPageLongTap(page: ReaderPage) {
        viewModel.openPageDialog(page)
    }

    private fun handleSelectedRegion(
        rect: android.graphics.RectF,
    ) {
        when (val action = selectionAction) {
            SelectionAction.ProcessOcr -> captureRegionForOcr(rect)
            is SelectionAction.ExportImageToAnki -> captureRegionForAnkiExport(rect, action)
        }
    }

    private fun captureRegionForAnkiExport(
        rect: android.graphics.RectF,
        action: SelectionAction.ExportImageToAnki,
    ) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val croppedBitmap = requireCurrentSelectionBitmap(
                    captures = resolveSelectionCaptures(rect),
                    failureLogMessage = "Selected reader region unavailable for Anki export",
                    failureMessageRes = MR.strings.error_anki_image_fail,
                ) ?: return@launch

                try {
                    val uri = imageSaver.save(
                        Image.Cover(
                            bitmap = croppedBitmap,
                            name = "anki_export_${System.currentTimeMillis()}",
                            location = eu.kanade.tachiyomi.data.saver.Location.Cache,
                        ),
                    )
                    dictionarySearchViewModel.addGroupToAnki(action.terms, uri, action.mangaSource)
                } finally {
                    if (!croppedBitmap.isRecycled) {
                        croppedBitmap.recycle()
                    }
                }
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Failed to capture selected reader region for Anki export" }
                withContext(Dispatchers.Main) {
                    exitOcrMode()
                    toast(MR.strings.error_anki_image_fail)
                }
            }
        }
    }

    private fun captureRegionForOcr(
        rect: android.graphics.RectF,
    ) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val captures = resolveSelectionCaptures(rect)
                val chapterId = captures.map { it.page.chapter.chapter.id }.distinct().singleOrNull()
                val croppedBitmap = requireCurrentSelectionBitmap(
                    captures = captures,
                    failureLogMessage = "Selected reader region unavailable for OCR",
                    failureMessageRes = MR.strings.warn_ocr_image_decode,
                ) ?: return@launch

                // The ViewModel takes ownership of the bitmap for OCR processing.
                viewModel.processOcrRegion(croppedBitmap, chapterId)
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Failed to capture selected reader region for OCR" }
                withContext(Dispatchers.Main) {
                    exitOcrMode()
                    toast(MR.strings.error_ocr_image_fail)
                }
            }
        }
    }

    private suspend fun requireCurrentSelectionBitmap(
        captures: List<ReaderSelectionCapture>,
        failureLogMessage: String,
        failureMessageRes: StringResource,
    ): Bitmap? {
        val manga = viewModel.manga ?: throw IllegalStateException("Manga unavailable")
        val croppedBitmap = selectionBitmapCropper.cropSelectionBitmap(manga, captures)
        if (croppedBitmap != null) {
            return croppedBitmap
        }

        logcat(LogPriority.WARN) { failureLogMessage }
        withContext(Dispatchers.Main) {
            exitOcrMode()
            toast(failureMessageRes)
        }
        return null
    }

    private suspend fun resolveSelectionCaptures(
        rect: android.graphics.RectF,
    ): List<ReaderSelectionCapture> {
        val screenRect = dialogRootRectToScreenRect(rect)
        val captures = withContext(Dispatchers.Main) {
            val resolvedCaptures = viewModel.state.value.viewer?.resolveSelectionCaptures(
                ReaderSelectionRegion(screenRect = screenRect),
            )
            if (!resolvedCaptures.isNullOrEmpty()) {
                exitOcrMode()
            }
            resolvedCaptures
        }
            .orEmpty()
            .takeIf { it.isNotEmpty() }
            ?: throw IllegalStateException("Failed to resolve current page region")

        logcat(LogPriority.DEBUG) {
            "Selection resolved ${captures.size} capture(s) for screenRect=" +
                "${screenRect.left},${screenRect.top},${screenRect.right},${screenRect.bottom}"
        }
        return captures
    }

    fun showOcrResult(selection: ReaderOcrRegionSelection) {
        if (!shouldHandleCachedOcrRegionTaps()) {
            return
        }

        if (shouldOpenCachedOcrResultInPopup()) {
            if (!openCachedOcrOverlaySession(selection)) {
                return
            }
        } else {
            clearActiveOcrOverlaySession()
        }

        viewModel.showOcrResult(
            queryText = selection.queryText,
            origin = ReaderViewModel.OcrResultOrigin.CachedPageTap,
            chapterId = selection.page.chapterId,
            initialSearchText = searchTextForOffset(selection.queryText, selection.initialSelectionOffset),
        )
    }

    private fun shouldOpenCachedOcrResultInPopup(): Boolean {
        return dictionaryPreferences.ocrResultPresentation().get() == OcrResultPresentation.POPUP
    }

    private fun openCachedOcrOverlaySession(selection: ReaderOcrRegionSelection): Boolean {
        val anchorRect = selection.anchorRectOnScreen?.let(::screenRectToDialogRootRect) ?: return false
        if (activeOcrOverlaySession?.matches(selection) == true) {
            dismissActiveOcrOverlaySession()
            return false
        }

        activeOcrOverlaySession = ActiveOcrOverlaySession(
            selection = selection,
            anchorRectInDialogRoot = anchorRect,
        )
        return syncActiveOcrOverlay()
    }

    fun shouldHandleCachedOcrRegionTaps(): Boolean {
        return true
    }

    fun hasActiveOcrOverlaySession(): Boolean {
        return activeOcrOverlaySession != null
    }

    fun searchActiveOcrOverlay(offset: Int) {
        val session = activeOcrOverlaySession ?: return
        val text = session.selection.queryText
        activeOcrOverlaySession = session.copy(highlightRange = null)
        syncActiveOcrOverlay()
        dictionarySearchViewModel.updateQuery(text)
        dictionarySearchViewModel.search(searchTextForOffset(text, offset))
    }

    fun syncActiveOcrOverlay(): Boolean {
        val overlay = activeOcrOverlaySession?.overlay
        val applied = viewModel.state.value.viewer?.setActiveOcrOverlay(overlay) ?: (overlay == null)
        if (overlay != null && !applied) {
            dismissActiveOcrOverlaySession()
        }
        return applied
    }

    fun dismissActiveOcrOverlaySession() {
        clearActiveOcrOverlaySession()
        if (viewModel.state.value.dialog is ReaderViewModel.Dialog.OcrResult) {
            viewModel.closeDialog()
        }
    }

    private fun clearActiveOcrOverlaySession() {
        activeOcrOverlaySession = null
        viewModel.state.value.viewer?.setActiveOcrOverlay(null)
    }

    private fun updateActiveOcrOverlayHighlight(highlightRange: Pair<Int, Int>?) {
        val session = activeOcrOverlaySession ?: return
        if (session.highlightRange == highlightRange) return
        activeOcrOverlaySession = session.copy(highlightRange = highlightRange)
        syncActiveOcrOverlay()
    }

    /**
     * Called from the viewer when the given [chapter] should be preloaded. It should be called when
     * the viewer is reaching the beginning or end of a chapter or the transition page is active.
     */
    fun requestPreloadChapter(chapter: ReaderChapter) {
        lifecycleScope.launch(Dispatchers.IO) { viewModel.preload(chapter) }
    }

    /**
     * Called from the viewer to toggle the visibility of the menu. It's implemented on the
     * viewer because each one implements its own touch and key events.
     */
    fun toggleMenu() {
        setMenuVisibility(!viewModel.state.value.menuVisible)
    }

    /**
     * Called from the viewer to show the menu.
     */
    fun showMenu() {
        if (!viewModel.state.value.menuVisible) {
            setMenuVisibility(true)
        }
    }

    /**
     * Called from the viewer to hide the menu.
     */
    fun hideMenu() {
        if (viewModel.state.value.menuVisible) {
            setMenuVisibility(false)
        }
    }

    /**
     * Enters OCR selection with hidden system bars to prevent system gestures from interfering with region selection.
     * Temporarily applies fullscreen insets to prevent layout shift in non-fullscreen mode.
     */
    fun enterOcrMode() {
        selectionAction = SelectionAction.ProcessOcr
        enterSelectionMode()
    }

    private fun enterImageExportSelectionMode(terms: List<DictionaryTerm>, mangaSource: MangaSource?) {
        selectionAction = SelectionAction.ExportImageToAnki(terms, mangaSource)
        enterSelectionMode()
    }

    private fun enterSelectionMode() {
        resetOcrDrag()
        dismissActiveOcrOverlaySession()
        if (!readerPreferences.fullscreen.get()) {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            updateViewerInset(fullscreen = true)
        }
        windowInsetsController.hide(WindowInsetsCompat.Type.systemBars())
        windowInsetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        viewModel.enterOcrMode()

        val last = lastTouchEvent
        if (last != null && last.actionMasked != MotionEvent.ACTION_UP &&
            last.actionMasked != MotionEvent.ACTION_CANCEL
        ) {
            val loc = IntArray(2)
            binding.root.getLocationOnScreen(loc)
            val x = last.rawX - loc[0]
            val y = last.rawY - loc[1]
            ocrDragStart = Offset(x, y)
            ocrDragEnd = Offset(x, y)
        }
    }

    /**
     * Exits OCR selection mode and restores system bar visibility and insets.
     */
    fun exitOcrMode() {
        resetOcrDrag()
        selectionAction = SelectionAction.ProcessOcr
        viewModel.exitOcrMode()
        if (!readerPreferences.fullscreen.get()) {
            WindowCompat.setDecorFitsSystemWindows(window, true)
            updateViewerInset(fullscreen = false)
            windowInsetsController.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    /**
     * Called from the presenter when a page is ready to be shared. It shows Android's default
     * sharing tool.
     */
    private fun onShareImageResult(uri: Uri, page: ReaderPage) {
        val manga = viewModel.manga ?: return
        val chapter = page.chapter.chapter

        val intent = uri.toShareIntent(
            context = applicationContext,
            message = stringResource(MR.strings.share_page_info, manga.title, chapter.name, page.number),
        )
        startActivity(intent)
    }

    private fun onCopyImageResult(uri: Uri) {
        val clipboardManager = applicationContext.getSystemService<ClipboardManager>() ?: return
        val clipData = ClipData.newUri(applicationContext.contentResolver, "", uri)
        clipboardManager.setPrimaryClip(clipData)
    }

    /**
     * Called from the presenter when a page is saved or fails. It shows a message or logs the
     * event depending on the [result].
     */
    private fun onSaveImageResult(result: ReaderViewModel.SaveImageResult) {
        when (result) {
            is ReaderViewModel.SaveImageResult.Success -> {
                toast(MR.strings.picture_saved)
            }
            is ReaderViewModel.SaveImageResult.Error -> {
                logcat(LogPriority.ERROR, result.error)
            }
        }
    }

    /**
     * Called from the presenter when a page is set as cover or fails. It shows a different message
     * depending on the [result].
     */
    private fun onSetAsCoverResult(result: ReaderViewModel.SetAsCoverResult) {
        toast(
            when (result) {
                Success -> MR.strings.cover_updated
                AddToLibraryFirst -> MR.strings.notification_first_add_to_library
                Error -> MR.strings.notification_cover_update_failed
            },
        )
    }

    /**
     * Forces the user preferred [orientation] on the activity.
     */
    private fun setOrientation(orientation: Int) {
        val newOrientation = ReaderOrientation.fromPreference(orientation)
        if (newOrientation.flag != requestedOrientation) {
            requestedOrientation = newOrientation.flag
        }
    }

    /**
     * Updates viewer inset depending on fullscreen reader preferences.
     */
    private fun updateViewerInset(
        fullscreen: Boolean = readerPreferences.fullscreen.get(),
        drawUnderCutout: Boolean = readerPreferences.drawUnderCutout.get(),
    ) {
        if (!::binding.isInitialized) return
        val view = binding.viewerContainer

        view.applyInsetsPadding(ViewCompat.getRootWindowInsets(view), fullscreen, drawUnderCutout)
        ViewCompat.setOnApplyWindowInsetsListener(view) { view, windowInsets ->
            view.applyInsetsPadding(windowInsets, fullscreen, drawUnderCutout)
            windowInsets
        }
    }

    private fun View.applyInsetsPadding(
        windowInsets: WindowInsetsCompat?,
        fullscreen: Boolean,
        drawUnderCutout: Boolean,
    ) {
        val insets = when {
            !fullscreen -> windowInsets?.getInsets(WindowInsetsCompat.Type.systemBars())
            !drawUnderCutout -> windowInsets?.getInsets(WindowInsetsCompat.Type.displayCutout())
            else -> null
        }
            ?: Insets.NONE

        setPadding(insets.left, insets.top, insets.right, insets.bottom)
    }

    /**
     * Class that handles the user preferences of the reader.
     */
    private inner class ReaderConfig {

        private fun getCombinedPaint(grayscale: Boolean, invertedColors: Boolean): Paint {
            return Paint().apply {
                colorFilter = ColorMatrixColorFilter(
                    ColorMatrix().apply {
                        if (grayscale) {
                            setSaturation(0f)
                        }
                        if (invertedColors) {
                            postConcat(
                                ColorMatrix(
                                    floatArrayOf(
                                        -1f, 0f, 0f, 0f, 255f,
                                        0f, -1f, 0f, 0f, 255f,
                                        0f, 0f, -1f, 0f, 255f,
                                        0f, 0f, 0f, 1f, 0f,
                                    ),
                                ),
                            )
                        }
                    },
                )
            }
        }

        /*
         * Initializes the reader subscriptions.
         */
        init {
            readerPreferences.readerTheme.changes()
                .onEach { theme ->
                    binding.readerContainer.setBackgroundColor(baseContext.readerBackgroundColor(theme))
                }
                .launchIn(lifecycleScope)

            preferences.displayProfile.changes()
                .onEach { setDisplayProfile(it) }
                .launchIn(lifecycleScope)

            readerPreferences.keepScreenOn.changes()
                .onEach(::setKeepScreenOn)
                .launchIn(lifecycleScope)

            readerPreferences.customBrightness.changes()
                .onEach(::setCustomBrightness)
                .launchIn(lifecycleScope)

            combine(
                readerPreferences.grayscale.changes(),
                readerPreferences.invertedColors.changes(),
            ) { grayscale, invertedColors -> grayscale to invertedColors }
                .onEach { (grayscale, invertedColors) ->
                    setLayerPaint(grayscale, invertedColors)
                }
                .launchIn(lifecycleScope)

            combine(
                readerPreferences.fullscreen.changes(),
                readerPreferences.drawUnderCutout.changes(),
            ) { fullscreen, drawUnderCutout -> fullscreen to drawUnderCutout }
                .onEach { (fullscreen, drawUnderCutout) ->
                    updateViewerInset(fullscreen, drawUnderCutout)
                }
                .launchIn(lifecycleScope)
        }

        /**
         * Sets the display profile to [path].
         */
        private fun setDisplayProfile(path: String) {
            val file = UniFile.fromUri(baseContext, path.toUri())
            if (file != null && file.exists()) {
                val inputStream = file.openInputStream()
                val outputStream = ByteArrayOutputStream()
                inputStream.use { input ->
                    outputStream.use { output ->
                        input.copyTo(output)
                    }
                }
                val data = outputStream.toByteArray()
                SubsamplingScaleImageView.setDisplayProfile(data)
                ImageDecoder.displayProfile = data
            }
        }

        /**
         * Sets the keep screen on mode according to [enabled].
         */
        private fun setKeepScreenOn(enabled: Boolean) {
            if (enabled) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }

        /**
         * Sets the custom brightness overlay according to [enabled].
         */
        private fun setCustomBrightness(enabled: Boolean) {
            if (enabled) {
                readerPreferences.customBrightnessValue.changes()
                    .sample(0.1.seconds)
                    .onEach(::setCustomBrightnessValue)
                    .launchIn(lifecycleScope)
            } else {
                setCustomBrightnessValue(0)
            }
        }

        /**
         * Sets the brightness of the screen. Range is [-75, 100].
         * From -75 to -1 a semi-transparent black view is overlaid with the minimum brightness.
         * From 1 to 100 it sets that value as brightness.
         * 0 sets system brightness and hides the overlay.
         */
        private fun setCustomBrightnessValue(value: Int) {
            // Calculate and set reader brightness.
            val readerBrightness = when {
                value > 0 -> {
                    value / 100f
                }
                value < 0 -> {
                    0.01f
                }
                else -> WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
            window.attributes = window.attributes.apply { screenBrightness = readerBrightness }

            viewModel.setBrightnessOverlayValue(value)
        }
        private fun setLayerPaint(grayscale: Boolean, invertedColors: Boolean) {
            val paint = if (grayscale || invertedColors) getCombinedPaint(grayscale, invertedColors) else null
            binding.viewerContainer.setLayerType(LAYER_TYPE_HARDWARE, paint)
        }
    }
}
