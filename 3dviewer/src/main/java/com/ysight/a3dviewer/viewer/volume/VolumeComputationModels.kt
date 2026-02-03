package com.ysight.a3dviewer.viewer.volume

import com.ysight.a3dviewer.data.PointXYZIC

/**
 * 体積計算の入力を一元化するリクエストモデル。
 */
data class VolumeComputationRequest(
    val footprint: List<PointXYZIC>,
    val points: List<PointXYZIC>,
    val gridResolution: Int = DEFAULT_GRID_RESOLUTION,
    val groundOffset: Float = 0f,
) {
    companion object {
        const val DEFAULT_GRID_RESOLUTION: Int = 64
    }
}

/**
 * 体積計算の結果を共通フォーマットで保持するレスポンスモデル。
 */
data class VolumeComputationResult(
    val volume: Float,
    val cutVolume: Float?,
    val fillVolume: Float?,
    val meanHeight: Float?,
    val cellHeights: Array<FloatArray>,
    val cellInside: Array<BooleanArray>,
    val observedCells: Array<BooleanArray>,
    val cellMinZ: Array<FloatArray>,
    val cellMaxZ: Array<FloatArray>,
    val groundGrid: Array<FloatArray>,
    val cellArea: Float,
    val originX: Float,
    val originY: Float,
    val cellSizeX: Float,
    val cellSizeY: Float,
    val footprint2d: List<Pair<Float, Float>>,
    val calculatedPolygon: List<Pair<Float, Float>>,
    val interpolatedPolygon: List<Pair<Float, Float>>,
    val groundPlane: VolumeGroundPlane?,
    val groundMin: Float,
    val groundMax: Float,
    val topMax: Float,
    val insidePoints: List<PointXYZIC>,
    val interpolatedPoints: List<PointXYZIC>,
)

/**
 * 地盤平面の方程式を表現する簡易モデル。
 */
data class VolumeGroundPlane(val a: Float, val b: Float, val c: Float) {
    fun heightAt(x: Float, y: Float): Float = a * x + b * y + c
}

/**
 * 体積計算処理を差し替え可能にするためのファンクショナルインターフェース。
 * SAM 変換を利用すればラムダでも実装できる。
 */
fun interface VolumeCalculator {
    fun compute(
        request: VolumeComputationRequest,
        progressCallback: ((Float) -> Unit)?,
    ): VolumeComputationResult?
}
