package com.ysight.a3dviewer.loader

/**
 * 座標系の入れ替えを一元管理するヘルパー。
 */
internal object AxisMapper {

    fun mapAxes(rawX: Float, rawY: Float, rawZ: Float): Triple<Float, Float, Float> =
        when (AXIS_MAPPING) {
            AxisMapping.Standard -> Triple(rawX, rawY, rawZ)
            AxisMapping.LivoxSwapped -> Triple(-rawY, rawX, rawZ)
        }

    /**
     * Standard: x->x, y->y, z->z（高さは z）
     * LivoxSwapped: worldX=-rawY, worldY=rawX, worldZ=rawZ（raw の z を高さに保ちつつ右手系整合）
     */
    private val AXIS_MAPPING = AxisMapping.LivoxSwapped

    private enum class AxisMapping { Standard, LivoxSwapped }
}
