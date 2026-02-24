package com.pubg.paoshou.view

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot

/**
 * 可双指缩放、平移的地图视图。用于拍照后手动点选标尺端点、“我”、目标点。
 * 坐标均为原图（Bitmap）像素坐标。
 */
class ZoomableMapView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    enum class TapMode {
        NONE,
        RULER_FIRST,
        RULER_SECOND,
        MY_POINT,
        TARGET_POINT
    }

    var bitmap: Bitmap? = null
        set(value) {
            field = value
            resetZoom()
            invalidate()
        }

    var rulerPoint1: PointF? = null
        set(value) { field = value; invalidate() }
    var rulerPoint2: PointF? = null
        set(value) { field = value; invalidate() }
    var myPoint: PointF? = null
        set(value) { field = value; invalidate() }
    var targetPoint: PointF? = null
        set(value) { field = value; invalidate() }

    var tapMode: TapMode = TapMode.NONE
    var onRulerPointSelected: ((PointF, Int) -> Unit)? = null
    var onMyPointSelected: ((PointF) -> Unit)? = null
    var onTargetPointSelected: ((PointF) -> Unit)? = null

    private val matrix = Matrix()
    private val inverseMatrix = Matrix()
    private var scaleFactor = 1f
    private var translateX = 0f
    private var translateY = 0f
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var lastPointerCount = 0
    private var lastCenterX = 0f
    private var lastCenterY = 0f
    private var lastScaleFactor = 1f
    private var lastPinchDist = 0f

    private val minScale = 0.5f
    private val maxScale = 8f

    private val paintCircle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    private val paintFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        alpha = 120
    }

    private fun resetZoom() {
        scaleFactor = 1f
        translateX = 0f
        translateY = 0f
        updateMatrix()
    }

    private fun updateMatrix() {
        matrix.reset()
        matrix.postScale(scaleFactor, scaleFactor)
        matrix.postTranslate(translateX, translateY)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        super.onSizeChanged(w, h, oldW, oldH)
        val bmp = bitmap ?: return
        val bw = bmp.width.toFloat()
        val bh = bmp.height.toFloat()
        val scale = minOf(w / bw, h / bh).coerceIn(minScale, maxScale)
        scaleFactor = scale
        translateX = (w - bw * scale) / 2f
        translateY = (h - bh * scale) / 2f
        updateMatrix()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bmp = bitmap ?: return
        canvas.save()
        canvas.concat(matrix)

        canvas.drawBitmap(bmp, 0f, 0f, null)

        val r = 14f
        rulerPoint1?.let { p ->
            paintCircle.color = 0xFF00E676.toInt()
            paintCircle.strokeWidth = 4f
            canvas.drawCircle(p.x, p.y, r, paintCircle)
        }
        rulerPoint2?.let { p2 ->
            rulerPoint1?.let { p1 ->
                paintCircle.color = 0xFF00E676.toInt()
                canvas.drawLine(p1.x, p1.y, p2.x, p2.y, paintCircle)
                canvas.drawCircle(p2.x, p2.y, r, paintCircle)
            }
        }
        myPoint?.let { p ->
            paintCircle.color = 0xFFFFFFFF.toInt()
            paintFill.color = 0xFF2196F3.toInt()
            canvas.drawCircle(p.x, p.y, r + 4, paintFill)
            canvas.drawCircle(p.x, p.y, r + 4, paintCircle)
        }
        targetPoint?.let { p ->
            paintCircle.color = 0xFFE65100.toInt()
            paintFill.color = 0xFFE65100.toInt()
            paintFill.alpha = 120
            canvas.drawCircle(p.x, p.y, r + 2, paintFill)
            canvas.drawCircle(p.x, p.y, r + 2, paintCircle)
        }

        canvas.restore()
    }

    /** 将视图坐标转换为原图坐标 */
    fun viewToImage(vx: Float, vy: Float): PointF? {
        if (!matrix.invert(inverseMatrix)) return null
        val pts = floatArrayOf(vx, vy)
        inverseMatrix.mapPoints(pts)
        val bmp = bitmap ?: return null
        val (ix, iy) = pts[0] to pts[1]
        if (ix < 0 || ix > bmp.width || iy < 0 || iy > bmp.height) return null
        return PointF(ix, iy)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val pointerCount = event.pointerCount

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastPointerCount = 1
                lastTouchX = event.x
                lastTouchY = event.y
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (pointerCount == 2) {
                    lastCenterX = (event.getX(0) + event.getX(1)) / 2f
                    lastCenterY = (event.getY(0) + event.getY(1)) / 2f
                    lastScaleFactor = scaleFactor
                    lastPinchDist = hypot(
                        event.getX(0) - event.getX(1),
                        event.getY(0) - event.getY(1)
                    )
                }
                lastPointerCount = pointerCount
            }
            MotionEvent.ACTION_MOVE -> {
                if (pointerCount == 1 && lastPointerCount == 1) {
                    translateX += event.x - lastTouchX
                    translateY += event.y - lastTouchY
                    lastTouchX = event.x
                    lastTouchY = event.y
                    updateMatrix()
                } else if (pointerCount == 2 && lastPinchDist > 0) {
                    val cx = (event.getX(0) + event.getX(1)) / 2f
                    val cy = (event.getY(0) + event.getY(1)) / 2f
                    val curDist = hypot(
                        event.getX(0) - event.getX(1),
                        event.getY(0) - event.getY(1)
                    )
                    val scale = curDist / lastPinchDist
                    val newScale = (lastScaleFactor * scale).coerceIn(minScale, maxScale)
                    // 以当前双指中心为缩放中心：保持 (cx,cy) 下的图像点不动
                    translateX = cx - (cx - translateX) * newScale / scaleFactor
                    translateY = cy - (cy - translateY) * newScale / scaleFactor
                    scaleFactor = newScale
                    lastCenterX = cx
                    lastCenterY = cy
                    lastScaleFactor = scaleFactor
                    lastPinchDist = curDist
                    updateMatrix()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                if (event.actionMasked == MotionEvent.ACTION_UP && pointerCount == 1 && lastPointerCount == 1) {
                    val imagePoint = viewToImage(event.x, event.y) ?: return true
                    when (tapMode) {
                        TapMode.RULER_FIRST -> onRulerPointSelected?.invoke(imagePoint, 1)
                        TapMode.RULER_SECOND -> onRulerPointSelected?.invoke(imagePoint, 2)
                        TapMode.MY_POINT -> onMyPointSelected?.invoke(imagePoint)
                        TapMode.TARGET_POINT -> onTargetPointSelected?.invoke(imagePoint)
                        TapMode.NONE -> {}
                    }
                }
                if (event.actionMasked == MotionEvent.ACTION_POINTER_UP && pointerCount == 2) {
                    val idx = event.actionIndex
                    val other = if (idx == 0) 1 else 0
                    lastTouchX = event.getX(other)
                    lastTouchY = event.getY(other)
                    lastPinchDist = 0f
                }
                lastPointerCount = event.pointerCount
            }
        }
        return true
    }
}
