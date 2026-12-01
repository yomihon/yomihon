package eu.kanade.tachiyomi.ui.reader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import eu.kanade.tachiyomi.data.ocr.OcrPageInput
import eu.kanade.tachiyomi.data.ocr.OcrPageSourceResolver
import eu.kanade.tachiyomi.data.ocr.ResolvedOcrPages
import eu.kanade.tachiyomi.data.ocr.openCroppedBitmap
import eu.kanade.tachiyomi.ui.reader.viewer.ReaderSelectionCapture
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import kotlin.math.ceil

internal class ReaderSelectionCropper(
    private val ocrPageSourceResolver: OcrPageSourceResolver,
) {
    suspend fun cropSelectionBitmap(
        manga: Manga,
        captures: List<ReaderSelectionCapture>,
    ): Bitmap? {
        val resolvedPagesByChapter = mutableMapOf<Chapter, ResolvedOcrPages>()
        try {
            if (captures.size == 1) {
                return cropPageBitmap(manga, captures.first(), resolvedPagesByChapter)
            }

            logcat(LogPriority.DEBUG) {
                "Selection crop stitching ${captures.size} page segments"
            }

            val parts = captures.mapNotNull { capture ->
                cropPageBitmap(manga, capture, resolvedPagesByChapter)?.let { bitmap ->
                    CroppedSelectionPart(
                        bitmap = bitmap,
                        screenRect = capture.screenRect,
                    )
                }
            }

            if (parts.isEmpty()) {
                logcat(LogPriority.WARN) {
                    "Selection crop unavailable for all ${captures.size} page segments"
                }
                return null
            }

            try {
                val bounds = RectF(parts.first().screenRect)
                parts.forEach { bounds.union(it.screenRect) }
                val scale = parts.minOf { part ->
                    minOf(part.bitmap.width / part.screenRect.width(), part.bitmap.height / part.screenRect.height())
                }
                val mergedBitmap = createBitmap(
                    ceil(bounds.width() * scale).toInt().coerceAtLeast(1),
                    ceil(bounds.height() * scale).toInt().coerceAtLeast(1),
                )
                val canvas = Canvas(mergedBitmap)
                canvas.scale(scale, scale)
                canvas.translate(-bounds.left, -bounds.top)
                val paint = Paint(Paint.FILTER_BITMAP_FLAG)
                parts.forEach { canvas.drawBitmap(it.bitmap, null, it.screenRect, paint) }

                logcat(LogPriority.DEBUG) {
                    "Selection crop stitched bitmap size=${mergedBitmap.width}x${mergedBitmap.height}"
                }
                return mergedBitmap
            } finally {
                parts.forEach { part ->
                    if (!part.bitmap.isRecycled) {
                        part.bitmap.recycle()
                    }
                }
            }
        } finally {
            resolvedPagesByChapter.values.forEach(ResolvedOcrPages::close)
        }
    }

    private suspend fun cropPageBitmap(
        manga: Manga,
        capture: ReaderSelectionCapture,
        resolvedPagesByChapter: MutableMap<Chapter, ResolvedOcrPages>,
    ): Bitmap? {
        val page = capture.page
        val sourceRect = capture.sourceRect
        val chapter = page.chapter.chapter

        // A rendered spread has its own coordinate system. Its rectangle cannot be applied to the original file.
        if (capture.pageInput != null) return capture.decodeBitmap()

        val pageInput = getPageInput(
            manga = manga,
            chapter = chapter,
            pageIndex = page.index,
            resolvedPagesByChapter = resolvedPagesByChapter,
        )

        pageInput.openCroppedBitmap(sourceRect)?.let { bitmap ->
            logcat(LogPriority.DEBUG) {
                "Selection crop page=${page.index} via OCR source size=${bitmap.width}x${bitmap.height}"
            }
            return bitmap
        }

        logcat(LogPriority.WARN) {
            "Selection crop page=${page.index} unavailable"
        }
        return null
    }

    private suspend fun getPageInput(
        manga: Manga,
        chapter: Chapter,
        pageIndex: Int,
        resolvedPagesByChapter: MutableMap<Chapter, ResolvedOcrPages>,
    ): OcrPageInput {
        val resolvedPages = resolvedPagesByChapter[chapter]
            ?: ocrPageSourceResolver.resolve(manga, chapter).also { resolvedPagesByChapter[chapter] = it }
        return resolvedPages.getPageInput(pageIndex)
            ?: throw IllegalStateException("Page unavailable for crop")
    }
}

private data class CroppedSelectionPart(
    val bitmap: Bitmap,
    val screenRect: RectF,
)
