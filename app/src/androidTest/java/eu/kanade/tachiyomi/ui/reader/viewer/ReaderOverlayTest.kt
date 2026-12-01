package eu.kanade.tachiyomi.ui.reader.viewer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.widget.FrameLayout
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import eu.kanade.tachiyomi.data.ocr.OcrPageInput
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import kotlinx.coroutines.runBlocking
import mihon.app.di.appGraph
import mihon.domain.ocr.model.OcrBoundingBox
import mihon.domain.ocr.model.OcrModel
import mihon.domain.ocr.model.OcrPageResult
import mihon.domain.ocr.model.OcrRegion
import mihon.domain.ocr.model.OcrTextOrientation
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ReaderOverlayTest {
    @Test
    fun croppedSplitPager() = checkTap(ReaderSpread.Right, webtoon = false)

    @Test
    fun croppedStackedWebtoon() = checkTap(ReaderSpread.RightAboveLeft, webtoon = true)

    @Test
    fun selectionRetainsRenderedPixelsAfterRecycle() {
        lateinit var capture: ReaderSelectionCapture
        val bitmap = Bitmap.createBitmap(9, 4, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        Canvas(bitmap).drawRect(5f, 0f, 9f, 4f, Paint().apply { color = Color.BLACK })
        val source = Buffer()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, source.outputStream())
        bitmap.recycle()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val view = ReaderPageImageView(activity)
                view.setImage(ReaderSpread.Right.render(source), false, ReaderPageImageView.Config(0))
                capture = ReaderSelectionCapture(ReaderPage(0), Rect(0, 0, 4, 4), RectF(), view.selectionPageInput())
                view.recycle()
            }
        }
        val crop = requireNotNull(runBlocking { capture.decodeBitmap() })
        try {
            assertEquals(4, crop.width)
            assertTrue(Color.red(crop.getPixel(0, 0)) < 8)
        } finally {
            crop.recycle()
        }
    }

    @Test
    fun stitchesZoomedPagesUsingOneScale() = runBlocking {
        val page = ReaderPage(0).apply { chapter = ReaderChapter(Chapter.create()) }
        fun capture(top: Float, color: Int): ReaderSelectionCapture {
            val input = OcrPageInput(0, { null }) {
                Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
            }
            return ReaderSelectionCapture(page, Rect(0, 0, 10, 10), RectF(0f, top, 5f, top + 5f), input)
        }
        val graph = InstrumentationRegistry.getInstrumentation().targetContext.appGraph
        val result = requireNotNull(
            graph.readerSelectionCropper.cropSelectionBitmap(
                Manga.create(),
                listOf(capture(0f, Color.WHITE), capture(5f, Color.BLACK)),
            ),
        )
        try {
            assertEquals(20, result.height)
            assertEquals(Color.WHITE, result.getPixel(5, 9))
            assertEquals(Color.BLACK, result.getPixel(5, 10))
        } finally {
            result.recycle()
        }
    }

    @Test
    fun normalPager() = checkTap(ReaderSpread.Original, false, .75f, .5f, false)

    @Test
    fun clockwisePager() = checkTap(ReaderSpread.Clockwise, false, .5f, .75f, false)

    @Test
    fun counterclockwiseWebtoon() = checkTap(ReaderSpread.Counterclockwise, true, .5f, .25f, false)

    @Test
    fun reusedWebtoonShowsOnlyTheNewRequest() {
        fun image(color: Int): Buffer {
            val bitmap = Bitmap.createBitmap(200, 400, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(color)
            val bytes = Buffer()
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes.outputStream())
            bitmap.recycle()
            return bytes
        }
        val oldImage = image(Color.RED)
        val newImage = image(Color.BLUE)
        val loaded = CountDownLatch(1)
        var loads = 0
        lateinit var view: ReaderPageImageView
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                view = ReaderPageImageView(activity, isWebtoon = true)
                activity.setContentView(FrameLayout(activity).apply { addView(view, 400, 800) })
                view.onImageLoaded = {
                    loads++
                    loaded.countDown()
                }
                view.setImage(oldImage, false, ReaderPageImageView.Config(0))
                view.recycle()
                view.setImage(newImage, false, ReaderPageImageView.Config(0))
            }
            assertTrue(loaded.await(30, TimeUnit.SECONDS))
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity {
                assertEquals(1, loads)
                val rendered = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(rendered))
                assertEquals(Color.BLUE, rendered.getPixel(view.width / 2, view.height / 2))
                rendered.recycle()
                view.recycle()
            }
        }
    }

    private fun checkTap(
        spread: ReaderSpread,
        webtoon: Boolean,
        xFraction: Float = .5f,
        yFraction: Float = if (webtoon) .25f else .5f,
        crop: Boolean = true,
    ) {
        val bitmap = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val paint = Paint().apply { color = Color.BLACK }
        canvas.drawRect(15f, 15f, 85f, 85f, paint)
        canvas.drawRect(115f, 15f, 185f, 85f, paint)
        val bytes = Buffer()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes.outputStream())
        bitmap.recycle()
        val source = spread.render(bytes)
        val result = OcrPageResult(
            1,
            0,
            OcrModel.FAST,
            200,
            100,
            listOf(OcrRegion(1, "right", OcrBoundingBox(.65f, .3f, .85f, .7f), OcrTextOrientation.Vertical)),
        )
        val loaded = CountDownLatch(1)
        lateinit var view: ReaderPageImageView
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                view = ReaderPageImageView(activity, isWebtoon = webtoon)
                val container = FrameLayout(activity)
                container.addView(view, FrameLayout.LayoutParams(400, if (webtoon) -2 else 400))
                activity.setContentView(container)
                view.onImageLoaded = loaded::countDown
                view.setCachedOcrResult(spread.mapOcr(result))
                if (crop && !webtoon) view.setFileCropRect(ImageUtil.detectBorderCrop(source))
                view.setImage(source, false, ReaderPageImageView.Config(0, cropBorders = crop))
            }
            assertTrue("Page failed to load", loaded.await(30, TimeUnit.SECONDS))
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity {
                var selected: ReaderPageOcrRegionTap? = null
                view.onOcrRegionClicked = { selected = it }
                val x = view.width * xFraction
                val y = view.height * yFraction
                assertTrue(view.tryConsumeOcrTapLocal(x, y))
                assertEquals("right", selected?.displayText)
                assertTrue(selected?.anchorRectOnScreen?.isEmpty == false)
                val tap = requireNotNull(selected)
                view.setActiveOcrOverlay(
                    ReaderActiveOcrOverlay(
                        ReaderOcrPageIdentity(1, 0, false),
                        tap.regionOrder,
                        tap.displayText,
                        tap.queryText,
                        tap.boundingBox,
                        tap.textOrientation,
                    ),
                )
                assertTrue(view.tryConsumeActiveOcrOverlayTapLocal(x, y) != null)
                view.recycle()
            }
        }
    }
}
