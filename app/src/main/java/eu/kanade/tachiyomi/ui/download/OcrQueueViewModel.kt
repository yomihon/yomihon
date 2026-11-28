package eu.kanade.tachiyomi.ui.download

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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import mihon.domain.ocr.service.OcrPreferences
import tachiyomi.domain.chapter.interactor.GetChapter
import tachiyomi.domain.manga.interactor.GetManga

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class)
internal class OcrQueueViewModel(
    private val ocrScanManager: OcrScanManager,
    private val getChapter: GetChapter,
    private val getManga: GetManga,
    private val ocrQueueActions: OcrQueueActions,
    val ocrPreferences: OcrPreferences,
) : ViewModel() {

    internal val items = ocrScanManager.queueState
        .mapLatest(::queueItems)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )

    private val ocrChapterMetadataCache = mutableMapOf<Long, OcrQueueChapterMetadata>()

    fun reorder(chapterIds: List<Long>) {
        viewModelScope.launch { ocrScanManager.reorderQueue(chapterIds) }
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

    private suspend fun queueItems(queueState: OcrScanQueueState): List<OcrQueueChapterItem> {
        ocrChapterMetadataCache.keys.retainAll(queueState.entries.map { it.chapterId }.toSet())
        return queueState.entries.map { entry ->
            val progress = queueState.activeProgress?.takeIf { it.chapterId == entry.chapterId }
            val chapterMetadata = resolveOcrQueueChapter(entry.chapterId)
            OcrQueueChapterItem(
                chapterId = entry.chapterId,
                mangaTitle = progress?.mangaTitle ?: chapterMetadata.mangaTitle,
                chapterName = progress?.chapterName ?: chapterMetadata.chapterName,
                processedPages = progress?.processedPages ?: 0,
                totalPages = progress?.totalPages,
                state = entry.state,
                lastError = entry.lastError,
            )
        }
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
                mangaTitle = mangaTitle,
                chapterName = chapterName,
            ).also {
                ocrChapterMetadataCache[chapterId] = it
            }
        }
    }

    fun handleOcrAction(
        chapterId: Long,
        action: OcrQueueAction,
    ) {
        viewModelScope.launch {
            ocrQueueActions.await(chapterId, action)
        }
    }
}

internal data class OcrQueueChapterItem(
    val chapterId: Long,
    val mangaTitle: String,
    val chapterName: String,
    val processedPages: Int,
    val totalPages: Int?,
    val state: OcrScanQueueEntry.State,
    val lastError: String?,
)

private data class OcrQueueChapterMetadata(
    val mangaTitle: String,
    val chapterName: String,
)
