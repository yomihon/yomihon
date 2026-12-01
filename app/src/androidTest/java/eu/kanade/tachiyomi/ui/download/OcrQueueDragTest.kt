package eu.kanade.tachiyomi.ui.download

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import eu.kanade.tachiyomi.data.ocr.OcrScanQueueEntry
import eu.kanade.tachiyomi.ui.main.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.atomic.AtomicReference

class OcrQueueDragTest {
    @Test
    fun progressDoesNotResetProvisionalOrder() {
        val instrument = InstrumentationRegistry.getInstrumentation()
        val progress = mutableIntStateOf(0)
        val submitted = AtomicReference<List<Long>>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var host: ComposeView
            scenario.onActivity { activity ->
                host = ComposeView(activity)
                activity.setContentView(host)
                host.setContent {
                    MaterialTheme {
                        val rows = (1L..4L).map { id ->
                            val scanning = id == 1L
                            OcrQueueChapterItem(
                                id,
                                "Series $id",
                                "Chapter $id",
                                if (scanning) progress.intValue else 0,
                                10,
                                if (scanning) OcrScanQueueEntry.State.SCANNING else OcrScanQueueEntry.State.QUEUED,
                                null,
                            )
                        }
                        OcrQueueList(rows, submitted::set) { _, _ -> }
                    }
                }
            }
            instrument.waitForIdleSync()
            fun title(id: Long): Rect {
                var bounds: Rect? = null
                val deadline = SystemClock.uptimeMillis() + 5000
                while (bounds == null && SystemClock.uptimeMillis() < deadline) {
                    scenario.onActivity {
                        val root = host.getChildAt(0) as? RootForTest
                        bounds = root?.semanticsOwner?.getAllSemanticsNodes(false)?.firstOrNull { node ->
                            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Series $id" } == true
                        }?.boundsInRoot
                    }
                    if (bounds == null) SystemClock.sleep(30)
                }
                return requireNotNull(bounds) { "Missing queue row $id" }
            }
            val start = title(4)
            val end = title(2)
            val x = start.left / 2f
            val rowOffset = (start.top - end.top) / 4f
            val startY = start.top + rowOffset
            val down = SystemClock.uptimeMillis()
            fun touch(action: Int, y: Float) {
                val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                try {
                    scenario.onActivity { host.dispatchTouchEvent(event) }
                } finally {
                    event.recycle()
                }
            }
            touch(MotionEvent.ACTION_DOWN, startY)
            for (step in 1..12) {
                touch(MotionEvent.ACTION_MOVE, startY + (end.top - start.top) * step / 12f)
                if (step == 8) scenario.onActivity { progress.intValue++ }
                SystemClock.sleep(35)
            }
            touch(MotionEvent.ACTION_UP, end.top + rowOffset)
            instrument.waitForIdleSync()
            assertEquals(listOf(1L, 4L, 2L, 3L), submitted.get())
        }
    }
}
