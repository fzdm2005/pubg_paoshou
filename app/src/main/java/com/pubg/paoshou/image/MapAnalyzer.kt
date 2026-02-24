package com.pubg.paoshou.image

import android.graphics.Bitmap
import android.graphics.Color
import com.pubg.paoshou.model.DetectedPoint
import com.pubg.paoshou.model.MapAnalysisResult
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * 地图分析：网格识别 + 队友标点/标记点检测。
 * 不依赖 OpenCV，便于在无 native 环境下先跑通逻辑；后续可替换为 OpenCV 实现。
 */
object MapAnalyzer {

    /** 最小网格边长（像素）默认估计，若未识别到网格则用此值估算（仅作 fallback） */
    private const val FALLBACK_GRID_PX = 40f

    /**
     * 分析地图 Bitmap：识别标点。
     *
     * 说明：
     * - 为提速，先将图片缩放到长边不超过 MAX_SIZE，再在小图上做颜色检测与聚类；
     * - 识别出的坐标会按缩放比例映射回原图坐标；
     * - 比例尺改由“交互式标尺”确定，这里不再尝试自动识别网格，scaleMeterPerPx 固定为 1f。
     */
    fun analyze(bitmap: Bitmap): MapAnalysisResult {
        val origW = bitmap.width
        val origH = bitmap.height

        // 下采样以加速计算
        val maxSize = 512
        val scaleDown = minOf(
            maxSize.toFloat() / origW.toFloat(),
            maxSize.toFloat() / origH.toFloat()
        ).coerceAtMost(1f)

        val workBitmap: Bitmap
        val toOrigScale: Float
        if (scaleDown < 1f) {
            val wSmall = (origW * scaleDown).toInt().coerceAtLeast(1)
            val hSmall = (origH * scaleDown).toInt().coerceAtLeast(1)
            workBitmap = Bitmap.createScaledBitmap(bitmap, wSmall, hSmall, true)
            toOrigScale = origW.toFloat() / wSmall.toFloat()
        } else {
            workBitmap = bitmap
            toOrigScale = 1f
        }

        val w = workBitmap.width
        val h = workBitmap.height
        val pixels = IntArray(w * h)
        workBitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        // 比例尺交由“交互式标尺”确定，这里仅返回占位值
        val gridSidePx = FALLBACK_GRID_PX
        val scaleMeterPerPx = 1f

        val allPointsSmall = detectColoredPoints(w, h, pixels)
        // 映射回原图坐标
        val allPoints = allPointsSmall.map {
            DetectedPoint(it.x * toOrigScale, it.y * toOrigScale, it.colorId)
        }
        val teammatePoints = selectTeammatePoints(allPoints)
        val allMarkPoints = allPoints

        return MapAnalysisResult(
            gridSidePx = gridSidePx,
            scaleMeterPerPx = scaleMeterPerPx,
            teammatePoints = teammatePoints,
            allMarkPoints = allMarkPoints
        )
    }

    /**
     * 从所有同色标记点中选出“我的标记点”：与 myColorId 同色，且排除 myPoint，多个时取距离“我”最近的。
     */
    fun selectMyMarkPoint(
        allMarkPoints: List<DetectedPoint>,
        myPoint: DetectedPoint,
        myColorId: Int
    ): DetectedPoint? {
        val sameColor = allMarkPoints.filter {
            it.colorId == myColorId && (it.x != myPoint.x || it.y != myPoint.y)
        }
        if (sameColor.isEmpty()) return null
        if (sameColor.size == 1) return sameColor[0]
        return sameColor.minByOrNull { it.pixelDistanceTo(myPoint) }
    }

    /**
     * 根据两点像素坐标与比例尺计算距离（米）
     */
    fun distanceMeters(
        myPx: Float, myPy: Float,
        markPx: Float, markPy: Float,
        scaleMeterPerPx: Float
    ): Double {
        val dPx = hypot((myPx - markPx).toDouble(), (myPy - markPy).toDouble())
        return dPx * scaleMeterPerPx
    }

    // ---------- 简单网格检测：基于灰度投影找近似等间距线 ----------
    private fun detectGridSidePx(width: Int, height: Int, pixels: IntArray): Float? {
        val gray = FloatArray(pixels.size)
        for (i in pixels.indices) {
            gray[i] = (Color.red(pixels[i]) + Color.green(pixels[i]) + Color.blue(pixels[i])) / 3f
        }
        val horizontal = FloatArray(height)
        for (y in 0 until height) {
            var sum = 0f
            for (x in 0 until width) sum += gray[y * width + x]
            horizontal[y] = sum / width
        }
        val vertical = FloatArray(width)
        for (x in 0 until width) {
            var sum = 0f
            for (y in 0 until height) sum += gray[y * width + x]
            vertical[x] = sum / height
        }
        val dy = findDominantSpacing(horizontal) ?: return null
        val dx = findDominantSpacing(vertical) ?: return null
        val spacing = if (dy in 5f..500f && dx in 5f..500f) (dy + dx) / 2f else null
        return spacing
    }

    private fun findDominantSpacing(arr: FloatArray): Float? {
        val edges = mutableListOf<Int>()
        val threshold = arr.maxOrNull()?.let { it * 0.7f } ?: return null
        var inEdge = false
        for (i in arr.indices) {
            val isEdge = arr[i] < threshold
            if (!inEdge && isEdge) {
                inEdge = true
                edges.add(i)
            } else if (inEdge && !isEdge) {
                inEdge = false
            }
        }
        if (edges.size < 2) return null
        val spacings = edges.zipWithNext { a, b -> (b - a).toFloat() }
        val median = spacings.sorted()[spacings.size / 2]
        return if (median in 5f..500f) median else null
    }

    // ---------- 标点检测：按典型 PUBG 颜色（黄/绿/蓝/橙）做阈值 + 聚类中心 ----------
    private data class ColorRange(val id: Int, val hMin: Float, val hMax: Float, val sMin: Float, val vMin: Float)

    private val colorRanges = listOf(
        ColorRange(1, 40f, 80f, 0.3f, 0.4f),   // 黄
        ColorRange(2, 90f, 150f, 0.3f, 0.4f),  // 绿
        ColorRange(3, 190f, 260f, 0.3f, 0.4f), // 蓝
        ColorRange(4, 5f, 25f, 0.4f, 0.4f)     // 橙/红
    )

    private fun detectColoredPoints(width: Int, height: Int, pixels: IntArray): List<DetectedPoint> {
        val pointsByColor = (1..4).associateWith { mutableListOf<Pair<Int, Int>>() }

        // 步长采样，减少像素遍历，提高速度
        val step = 2
        val hsv = FloatArray(3)
        for (y in 2 until height - 2 step step) {
            for (x in 2 until width - 2 step step) {
                val c = pixels[y * width + x]

                // 简单 RGB 预筛选：太暗的区域直接跳过
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                if (r < 40 && g < 40 && b < 40) continue

                Color.colorToHSV(c, hsv)
                val h = hsv[0]; val s = hsv[1]; val v = hsv[2]
                for (range in colorRanges) {
                    val hOk = (range.hMin <= h && h <= range.hMax) ||
                        (range.hMin > range.hMax && (h >= range.hMin || h <= range.hMax))
                    if (hOk && s >= range.sMin && v >= range.vMin) { // s,v 已为 0~1
                        pointsByColor[range.id]?.add(x to y)
                        break
                    }
                }
            }
        }
        val result = mutableListOf<DetectedPoint>()
        for ((id, list) in pointsByColor) {
            val clusters = clusterPoints(list, width, height)
            result.addAll(clusters.map { (cx, cy) -> DetectedPoint(cx.toFloat(), cy.toFloat(), id) })
        }
        return result
    }

    private fun clusterPoints(points: List<Pair<Int, Int>>, w: Int, h: Int, minDist: Int = 25): List<Pair<Int, Int>> {
        if (points.isEmpty()) return emptyList()
        val used = BooleanArray(points.size)
        val out = mutableListOf<Pair<Int, Int>>()
        for (i in points.indices) {
            if (used[i]) continue
            val (x, y) = points[i]
            var sumX = x; var sumY = y; var count = 1
            used[i] = true
            for (j in points.indices) {
                if (used[j]) continue
                val (a, b) = points[j]
                if (hypot((a - x).toDouble(), (b - y).toDouble()) < minDist) {
                    sumX += a; sumY += b; count++; used[j] = true
                }
            }
            out.add(sumX / count to sumY / count)
        }
        return out
    }

    private fun selectTeammatePoints(all: List<DetectedPoint>): List<DetectedPoint> {
        val byColor = all.groupBy { it.colorId }
        return (1..4).mapNotNull { id -> byColor[id]?.minByOrNull { hypot(it.x.toDouble(), it.y.toDouble()) } }.sortedBy { it.x + it.y }
    }
}
