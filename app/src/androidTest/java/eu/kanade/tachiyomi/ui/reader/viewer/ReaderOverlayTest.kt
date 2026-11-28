package eu.kanade.tachiyomi.ui.reader.viewer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.widget.FrameLayout
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import eu.kanade.tachiyomi.ui.main.MainActivity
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ReaderOverlayTest {
    @Test
    fun croppedSplitPager() = checkTap(ReaderSpread.Right, webtoon = false)

    @Test
    fun croppedStackedWebtoon() = checkTap(ReaderSpread.RightAboveLeft, webtoon = true)

    private fun checkTap(spread: ReaderSpread, webtoon: Boolean) {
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
                if (!webtoon) view.setFileCropRect(ImageUtil.detectBorderCrop(source))
                view.setImage(source, false, ReaderPageImageView.Config(0, cropBorders = true))
            }
            assertTrue("Page failed to load", loaded.await(30, TimeUnit.SECONDS))
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity {
                var selected: ReaderPageOcrRegionTap? = null
                view.onOcrRegionClicked = { selected = it }
                val y = view.height * if (webtoon) .25f else .5f
                assertTrue(view.tryConsumeOcrTapLocal(view.width * .5f, y))
                assertEquals("right", selected?.displayText)
                assertTrue(selected?.anchorRectOnScreen?.isEmpty == false)
                view.recycle()
            }
        }
    }
}
