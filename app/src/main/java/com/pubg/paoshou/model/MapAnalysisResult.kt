package com.pubg.paoshou.model

import android.graphics.PointF

/**
 * 地图分析结果
 */
data class MapAnalysisResult(
    /** 最小网格边长（像素），一格 = 100m */
    val gridSidePx: Float,
    /** 比例尺：米/像素 */
    val scaleMeterPerPx: Float,
    /** 检测到的队友标点（4 个），含坐标与颜色 ID */
    val teammatePoints: List<DetectedPoint>,
    /** 检测到的所有标记点（含队友位置 + 放置的标记），含坐标与颜色 ID */
    val allMarkPoints: List<DetectedPoint>
)

/**
 * 检测到的一个点（队友或标记）
 */
data class DetectedPoint(
    val x: Float,
    val y: Float,
    /** 颜色 ID：1~4 对应四种队友色，用于“我的颜色”与“我的标记点”筛选 */
    val colorId: Int
) {
    fun toPointF() = PointF(x, y)
    fun pixelDistanceTo(other: DetectedPoint): Double =
        kotlin.math.hypot((x - other.x).toDouble(), (y - other.y).toDouble())
}
