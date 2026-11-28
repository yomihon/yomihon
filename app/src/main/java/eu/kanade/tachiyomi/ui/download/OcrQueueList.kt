package eu.kanade.tachiyomi.ui.download

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.download.QueueItemMenu
import eu.kanade.tachiyomi.data.ocr.OcrQueueAction
import eu.kanade.tachiyomi.data.ocr.OcrScanQueueEntry
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.DragHandle
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
internal fun OcrQueueList(
    items: List<OcrQueueChapterItem>,
    onReorder: (List<Long>) -> Unit,
    onAction: (Long, OcrQueueAction) -> Unit,
) {
    val listState = rememberLazyListState()
    val byId = remember(items) { items.associateBy { it.chapterId } }
    // Progress updates keep the drag alive. A changed queue invalidates its provisional order.
    var dragOrder by remember(items.map { it.chapterId }) { mutableStateOf<List<Long>?>(null) }
    val rows = dragOrder?.mapNotNull(byId::get) ?: items
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        val fromIndex = rows.indexOfFirst { it.chapterId == from.key }
        val toIndex = rows.indexOfFirst { it.chapterId == to.key }
        if (fromIndex >= 0 && toIndex >= 0) {
            dragOrder = rows.map { it.chapterId }.toMutableList().apply {
                add(toIndex, removeAt(fromIndex))
            }
        }
    }
    LazyColumn(state = listState) {
        items(rows, key = { it.chapterId }) { item ->
            val scanning = item.state == OcrScanQueueEntry.State.SCANNING
            ReorderableItem(reorderState, key = item.chapterId, enabled = !scanning) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = MaterialSymbols.Rounded.DragHandle,
                        contentDescription = null,
                        modifier = Modifier.draggableHandle(
                            enabled = !scanning,
                            onDragStopped = {
                                dragOrder?.let(onReorder)
                                dragOrder = null
                            },
                        ).padding(8.dp),
                    )
                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                        Text(item.mangaTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(item.chapterName, style = MaterialTheme.typography.bodySmall)
                        val total = item.totalPages ?: 0
                        val label = when (item.state) {
                            OcrScanQueueEntry.State.QUEUED -> stringResource(MR.strings.ocr_preprocess_queued)
                            OcrScanQueueEntry.State.ERROR ->
                                item.lastError
                                    ?: stringResource(MR.strings.ocr_preprocess_failed, item.chapterName)
                            OcrScanQueueEntry.State.SCANNING -> if (total > 0) "${item.processedPages}/$total" else ""
                        }
                        if (label.isNotEmpty()) Text(label, style = MaterialTheme.typography.bodySmall)
                        if (scanning && total > 0) {
                            LinearProgressIndicator(
                                progress = { item.processedPages.toFloat() / total },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    QueueItemMenu(
                        canMoveToTop = item != rows.first(),
                        canMoveToBottom = item != rows.last(),
                        onMove = { top ->
                            onAction(item.chapterId, if (top) OcrQueueAction.MoveToTop else OcrQueueAction.MoveToBottom)
                        },
                        onMoveSeries = { top ->
                            val action = if (top) OcrQueueAction.MoveSeriesToTop else OcrQueueAction.MoveSeriesToBottom
                            onAction(item.chapterId, action)
                        },
                        onCancel = { onAction(item.chapterId, OcrQueueAction.Cancel) },
                        onCancelSeries = { onAction(item.chapterId, OcrQueueAction.CancelSeries) },
                    )
                }
            }
        }
    }
}
