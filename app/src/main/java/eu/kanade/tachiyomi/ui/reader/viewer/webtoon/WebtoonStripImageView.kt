package eu.kanade.tachiyomi.ui.reader.viewer.webtoon

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import eu.kanade.tachiyomi.data.coil.ImageDecoder
import kotlin.math.roundToInt

/**
 * Draws a webtoon page as a stack of strips, so a very tall page never becomes one huge GPU texture.
 *
 * Ignores all touch events, because the webtoon viewer handles all the gestures.
 */
class WebtoonStripImageView(context: Context) : View(context) {

    private var strips: List<Bitmap> = emptyList()
    private val fileBounds = Rect()
    private var imageWidth = 0
    private var imageHeight = 0

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val clipRect = Rect()
    private val dstRect = Rect()

    /** Decodes the page again after its strips were freed off screen. */
    var onReload: (() -> Unit)? = null

    private var isReleasedOffScreen = false

    fun setImage(image: ImageDecoder.StripsImage) {
        releaseStrips()
        isReleasedOffScreen = false
        strips = image.strips
        fileBounds.set(image.fileBounds)
        imageWidth = image.width
        imageHeight = image.height
        requestLayout()
        invalidate()
    }

    fun recycle() {
        releaseStrips()
        isReleasedOffScreen = false
        onReload = null
        fileBounds.setEmpty()
        imageWidth = 0
        imageHeight = 0
        requestLayout()
    }

    fun displayedImageBounds(): RectF? {
        if (strips.isEmpty() || width <= 0 || height <= 0) return null
        return RectF(0f, 0f, width.toFloat(), height.toFloat())
    }

    fun viewToFilePoint(x: Float, y: Float): PointF? {
        val display = displayedImageBounds() ?: return null
        if (x !in display.left..display.right || y !in display.top..display.bottom) return null
        return PointF(
            fileBounds.left + x / display.width() * fileBounds.width(),
            fileBounds.top + y / display.height() * fileBounds.height(),
        )
    }

    fun fileToViewRect(rect: RectF): RectF? {
        val display = displayedImageBounds() ?: return null
        val scaleX = display.width() / fileBounds.width()
        val scaleY = display.height() / fileBounds.height()
        return RectF(
            (rect.left - fileBounds.left) * scaleX,
            (rect.top - fileBounds.top) * scaleY,
            (rect.right - fileBounds.left) * scaleX,
            (rect.bottom - fileBounds.top) * scaleY,
        )
    }

    // The viewer keeps a few pages off screen without recycling them, which adds up for huge pages.
    // The size stays, so the layout doesn't move while the page decodes again.
    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        if (strips.sumOf { it.allocationByteCount.toLong() } > LARGE_PAGE_BYTES) {
            releaseStrips()
            isReleasedOffScreen = true
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (isReleasedOffScreen) {
            isReleasedOffScreen = false
            onReload?.invoke()
        }
    }

    // A page's strips can be hundreds of MB, which would otherwise wait for a garbage collection to be freed
    private fun releaseStrips() {
        val released = strips
        strips = emptyList()
        released.forEach(Bitmap::recycle)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = if (imageWidth > 0) (width.toLong() * imageHeight / imageWidth).toInt() else 0
        setMeasuredDimension(width, height)
    }

    override fun onDraw(canvas: Canvas) {
        if (imageWidth <= 0) return
        canvas.getClipBounds(clipRect)

        val scale = width.toFloat() / imageWidth
        var srcTop = 0
        for (strip in strips) {
            val top = (srcTop * scale).roundToInt()
            srcTop += strip.height
            val bottom = (srcTop * scale).roundToInt()
            if (bottom <= clipRect.top) continue
            if (top >= clipRect.bottom) break
            dstRect.set(0, top, width, bottom)
            canvas.drawBitmap(strip, null, dstRect, paint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean = false
}

private const val LARGE_PAGE_BYTES = 64L * 1024 * 1024
