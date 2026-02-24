package com.pubg.paoshou.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.util.AttributeSet
import android.view.View
import com.pubg.paoshou.model.DetectedPoint
import kotlin.math.hypot

/**
 * 在地图照片上绘制检测到的点，并处理点击以选择“我”。
 * 坐标为原图像素，通过 scale/offset 与视图对应。
 */
class MapOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    enum class TapMode {
        NONE,
        RULER_FIRST,
        RULER_SECOND,
        SELECT_ME
    }

    var imageWidth: Int = 0
        set(value) { field = value; invalidate() }
    var imageHeight: Int = 0
        set(value) { field = value; invalidate() }

    var teammatePoints: List<DetectedPoint> = emptyList()
        set(value) { field = value; invalidate() }
    var myPoint: DetectedPoint? = null
        set(value) { field = value; invalidate() }
    var myMarkPoint: DetectedPoint? = null
        set(value) { field = value; invalidate() }

    /** 交互式标尺两个端点（原图坐标） */
    var rulerPoint1: PointF? = null
        set(value) { field = value; invalidate() }
    var rulerPoint2: PointF? = null
        set(value) { field = value; invalidate() }

    /** 当前点击模式：选标尺端点或选“我” */
    var tapMode: TapMode = TapMode.NONE

    var onRulerPointSelected: ((PointF, Int) -> Unit)? = null
    var onMeSelected: ((DetectedPoint) -> Unit)? = null

    private val paintCircle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    private val paintFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val colors = intArrayOf(
        0xFFFBC02D.toInt(),  // 1 黄
        0xFF4CAF50.toInt(),  // 2 绿
        0xFF2196F3.toInt(),  // 3 蓝
        0xFFFF9800.toInt()   // 4 橙
    )
    private val touchRadiusPx = 50f

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (imageWidth <= 0 || imageHeight <= 0) return
        val scale = scaleToFit()
        val (ox, oy) = offsetToFit(scale)
        fun toView(x: Float, y: Float): PointF {
            return PointF(ox + x * scale, oy + y * scale)
        }
        val r = 12f
        // 标尺端点与连线
        val rp1 = rulerPoint1
        val rp2 = rulerPoint2
        if (rp1 != null) {
            val pt1 = toView(rp1.x, rp1.y)
            paintCircle.color = 0xFF00E676.toInt()
            paintCircle.strokeWidth = 3f
            canvas.drawCircle(pt1.x, pt1.y, r.toFloat(), paintCircle)
        }
        if (rp1 != null && rp2 != null) {
            val pt1 = toView(rp1.x, rp1.y)
            val pt2 = toView(rp2.x, rp2.y)
            paintCircle.color = 0xFF00E676.toInt()
            paintCircle.strokeWidth = 3f
            canvas.drawLine(pt1.x, pt1.y, pt2.x, pt2.y, paintCircle)
        }

        // 队友标点
        teammatePoints.forEach { p ->
            val pt = toView(p.x, p.y)
            paintCircle.color = colors.getOrElse(p.colorId - 1) { 0xFF888888.toInt() }
            paintFill.color = paintCircle.color
            paintFill.alpha = 80
            canvas.drawCircle(pt.x, pt.y, r + 4, paintFill)
            canvas.drawCircle(pt.x, pt.y, r + 4, paintCircle)
        }
        // “我”的点高亮
        myPoint?.let { p ->
            val pt = toView(p.x, p.y)
            paintCircle.color = 0xFFFFFFFF.toInt()
            paintCircle.strokeWidth = 6f
            canvas.drawCircle(pt.x, pt.y, r + 6, paintCircle)
            paintCircle.strokeWidth = 4f
        }
        // “我的标记点”高亮
        myMarkPoint?.let { p ->
            val pt = toView(p.x, p.y)
            paintCircle.color = 0xFFE65100.toInt()
            paintCircle.strokeWidth = 5f
            canvas.drawCircle(pt.x, pt.y, r + 2, paintCircle)
            paintCircle.strokeWidth = 4f
        }
    }

    private fun scaleToFit(): Float {
        if (imageWidth <= 0 || imageHeight <= 0 || width <= 0 || height <= 0) return 1f
        return minOf(width.toFloat() / imageWidth, height.toFloat() / imageHeight)
    }

    private fun offsetToFit(scale: Float): Pair<Float, Float> {
        val w = imageWidth * scale
        val h = imageHeight * scale
        val ox = (width - w) / 2f
        val oy = (height - h) / 2f
        return ox to oy
    }

    fun viewToImage(x: Float, y: Float): PointF? {
        if (imageWidth <= 0 || imageHeight <= 0) return null
        val scale = scaleToFit()
        val (ox, oy) = offsetToFit(scale)
        val ix = (x - ox) / scale
        val iy = (y - oy) / scale
        if (ix < 0 || ix > imageWidth || iy < 0 || iy > imageHeight) return null
        return PointF(ix, iy)
    }

    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        if (event.action != android.view.MotionEvent.ACTION_UP) return true
        val imagePoint = viewToImage(event.x, event.y) ?: return true

        when (tapMode) {
            TapMode.RULER_FIRST -> {
                onRulerPointSelected?.invoke(imagePoint, 1)
                return true
            }
            TapMode.RULER_SECOND -> {
                onRulerPointSelected?.invoke(imagePoint, 2)
                return true
            }
            TapMode.SELECT_ME -> {
                val scale = scaleToFit()
                val (ox, oy) = offsetToFit(scale)
                for (t in teammatePoints) {
                    val vx = ox + t.x * scale
                    val vy = oy + t.y * scale
                    if (hypot(event.x - vx, event.y - vy) <= touchRadiusPx) {
                        onMeSelected?.invoke(t)
                        return true
                    }
                }
            }
            TapMode.NONE -> {
                // do nothing
            }
        }
        return true
    }
}
