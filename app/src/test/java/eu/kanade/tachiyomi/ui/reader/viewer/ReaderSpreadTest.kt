package eu.kanade.tachiyomi.ui.reader.viewer

import eu.kanade.tachiyomi.ui.reader.model.InsertPage
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import mihon.domain.ocr.model.OcrBoundingBox
import mihon.domain.ocr.model.OcrModel
import mihon.domain.ocr.model.OcrPageResult
import mihon.domain.ocr.model.OcrRegion
import mihon.domain.ocr.model.OcrTextOrientation
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter

class ReaderSpreadTest {
    @Test
    fun splitHalvesHaveDistinctOverlayIdentities() {
        val parent = ReaderPage(3).apply { chapter = ReaderChapter(Chapter.create()) }
        val inserted = InsertPage(parent)
        assertEquals(parent.index, inserted.index)
        assertNotEquals(parent.ocrPageIdentity(), inserted.ocrPageIdentity())
    }

    private val spread = OcrPageResult(
        1L,
        0,
        OcrModel.FAST,
        9,
        4,
        listOf(
            OcrRegion(0, "left", OcrBoundingBox(0f, 0f, 2f / 9, 0.5f), OcrTextOrientation.Vertical),
            OcrRegion(1, "right", OcrBoundingBox(7f / 9, 0.5f, 1f, 1f), OcrTextOrientation.Vertical),
        ),
    )

    @Test
    fun splitPagerUsesTheVisibleHalf() {
        val left = ReaderSpread.Left.mapOcr(spread)
        val right = ReaderSpread.Right.mapOcr(spread)
        assertEquals(4, right.imageWidth)
        assertEquals(listOf("left"), left.regions.map { it.text })
        assertEquals(listOf("right"), right.regions.map { it.text })
        assertEquals("left", left.findRegionAt(1f, 1f)?.text)
        assertEquals("right", right.findRegionAt(3f, 3f)?.text)
    }

    @Test
    fun stackedWebtoonUsesReadingOrder() {
        val leftFirst = ReaderSpread.LeftAboveRight.mapOcr(spread)
        val rightFirst = ReaderSpread.RightAboveLeft.mapOcr(spread)
        assertEquals(8, rightFirst.imageHeight)
        assertEquals("left", leftFirst.findRegionAt(1f, 1f)?.text)
        assertEquals("right", leftFirst.findRegionAt(3f, 7f)?.text)
        assertEquals("right", rightFirst.findRegionAt(3f, 3f)?.text)
        assertEquals("left", rightFirst.findRegionAt(1f, 5f)?.text)
    }

    @Test
    fun rotationSwapsAxes() {
        assertEquals("left", ReaderSpread.Clockwise.mapOcr(spread).findRegionAt(3f, 1f)?.text)
        assertEquals("left", ReaderSpread.Counterclockwise.mapOcr(spread).findRegionAt(1f, 8f)?.text)
    }
}
