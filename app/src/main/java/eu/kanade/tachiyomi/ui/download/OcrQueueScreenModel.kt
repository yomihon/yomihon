package eu.kanade.tachiyomi.ui.download

import android.view.MenuItem
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import eu.kanade.tachiyomi.data.ocr.OcrQueueAction
import eu.kanade.tachiyomi.data.ocr.OcrQueueActions
import eu.kanade.tachiyomi.data.ocr.OcrScanManager
import eu.kanade.tachiyomi.data.ocr.OcrScanQueueEntry
import eu.kanade.tachiyomi.data.ocr.OcrScanQueueState
import eu.kanade.tachiyomi.R
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tachiyomi.domain.chapter.interactor.GetChapter
import tachiyomi.domain.manga.interactor.GetManga

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class)
internal class OcrQueueScreenModel(
    private val ocrScanManager: OcrScanManager,
    private val getChapter: GetChapter,
    private val getManga: GetManga,
    private val ocrQueueActions: OcrQueueActions,
) : ViewModel() {

    internal val state = ocrScanManager.queueState
        .mapLatest(::buildOcrQueueUiState)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = OcrQueueUiState(),
        )

    private val ocrChapterMetadataCache = mutableMapOf<Long, OcrQueueChapterMetadata>()

    internal var adapter: OcrAdapter? = null

    internal val listener = object : OcrAdapter.OcrItemListener {
        override fun onItemReleased(position: Int) {
            val adapter = adapter ?: return
            val items = adapter.currentItems.filterIsInstance<OcrItem>().map { it.ocrQueueItem.chapterId }
            viewModelScope.launch {
                ocrScanManager.reorderQueue(items)
            }
        }

        override fun onMenuItemClick(position: Int, menuItem: MenuItem) {
            val item = adapter?.getItem(position) ?: return
            if (item is OcrItem) {
                when (menuItem.itemId) {
                    R.id.move_to_top -> handleOcrAction(item.ocrQueueItem.chapterId, OcrQueueAction.MoveToTop)
                    R.id.move_to_bottom -> handleOcrAction(item.ocrQueueItem.chapterId, OcrQueueAction.MoveToBottom)
                    R.id.move_to_top_series -> handleOcrAction(
                        item.ocrQueueItem.chapterId,
                        OcrQueueAction.MoveSeriesToTop,
                    )
                    R.id.move_to_bottom_series -> handleOcrAction(
                        item.ocrQueueItem.chapterId,
                        OcrQueueAction.MoveSeriesToBottom,
                    )
                    R.id.cancel_download -> handleOcrAction(item.ocrQueueItem.chapterId, OcrQueueAction.Cancel)
                    R.id.cancel_series -> handleOcrAction(item.ocrQueueItem.chapterId, OcrQueueAction.CancelSeries)
                }
            }
        }
    }

    val isQueueRunning = ocrScanManager.isScannerRunning
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    fun resumeQueue() {
        viewModelScope.launch {
            ocrScanManager.resume()
        }
    }

    fun pauseQueue() {
        viewModelScope.launch {
            ocrScanManager.pause()
        }
    }

    fun clearQueue() {
        viewModelScope.launch {
            ocrScanManager.clearQueue()
        }
    }

    private suspend fun buildOcrQueueUiState(queueState: OcrScanQueueState): OcrQueueUiState {
        if (!queueState.isActive) {
            return OcrQueueUiState(isPaused = queueState.isPaused)
        }

        val items = queueState.entries.map { entry ->
            val progress = queueState.activeProgress?.takeIf { it.chapterId == entry.chapterId }
            val chapterMetadata = resolveOcrQueueChapter(entry.chapterId)
            OcrItem(
                OcrQueueChapterItem(
                    chapterId = entry.chapterId,
                    mangaId = chapterMetadata.mangaId,
                    mangaTitle = progress?.mangaTitle ?: chapterMetadata.mangaTitle,
                    chapterName = progress?.chapterName ?: chapterMetadata.chapterName,
                    chapterNumber = chapterMetadata.chapterNumber,
                    processedPages = progress?.processedPages ?: 0,
                    totalPages = progress?.totalPages,
                    state = entry.state.toUiState(),
                    lastError = entry.lastError,
                ),
            )
        }

        return OcrQueueUiState(
            items = items,
            isPaused = queueState.isPaused,
        )
    }

    private suspend fun resolveOcrQueueChapter(chapterId: Long): OcrQueueChapterMetadata {
        return ocrChapterMetadataCache[chapterId] ?: run {
            val chapter = getChapter.await(chapterId)
            val manga = chapter?.let { getManga.await(it.mangaId) }
            val mangaTitle = manga?.title.orEmpty()
            val chapterName = chapter
                ?.name
                ?.takeIf(String::isNotBlank)
                ?: chapterId.toString()

            OcrQueueChapterMetadata(
                mangaId = chapter?.mangaId,
                mangaTitle = mangaTitle,
                chapterName = chapterName,
                chapterNumber = chapter?.chapterNumber ?: -1.0,
            ).also {
                ocrChapterMetadataCache[chapterId] = it
            }
        }
    }

    private fun handleOcrAction(
        chapterId: Long,
        action: OcrQueueAction,
    ) {
        viewModelScope.launch {
            ocrQueueActions.await(chapterId, action)
        }
    }

    override fun onCleared() {
        ocrChapterMetadataCache.clear()
        adapter = null
    }
}

internal data class OcrQueueUiState(
    val items: List<OcrItem> = emptyList(),
    val isPaused: Boolean = false,
) {
    val totalCount: Int
        get() = items.size
}

internal data class OcrQueueChapterItem(
    val chapterId: Long,
    val mangaId: Long?,
    val mangaTitle: String,
    val chapterName: String,
    val chapterNumber: Double,
    val processedPages: Int,
    val totalPages: Int?,
    val state: OcrQueueItemState,
    val lastError: String?,
)

internal enum class OcrQueueItemState {
    Queued,
    Scanning,
    Error,
}

private data class OcrQueueChapterMetadata(
    val mangaId: Long?,
    val mangaTitle: String,
    val chapterName: String,
    val chapterNumber: Double,
)

private fun OcrScanQueueEntry.State.toUiState(): OcrQueueItemState {
    return when (this) {
        OcrScanQueueEntry.State.QUEUED -> OcrQueueItemState.Queued
        OcrScanQueueEntry.State.SCANNING -> OcrQueueItemState.Scanning
        OcrScanQueueEntry.State.ERROR -> OcrQueueItemState.Error
    }
}
