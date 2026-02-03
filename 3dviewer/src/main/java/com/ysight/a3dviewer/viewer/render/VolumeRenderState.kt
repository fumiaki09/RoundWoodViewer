package com.ysight.a3dviewer.viewer.render

/**
 * 体積・地盤描画に必要な頂点データを保持するシンプルなコンテナ。
 */
data class VolumeRenderState(
    var volumeSurfaceVertices: FloatArray = floatArrayOf(),
    var volumeSurfaceVertexCount: Int = 0,
    var groundPlaneVertices: FloatArray = floatArrayOf(),
    var groundPlaneVertexCount: Int = 0,
    var groundOutlineVertices: FloatArray = floatArrayOf(),
    var groundOutlineVertexCount: Int = 0,
    var extractedRegionVertices: FloatArray = floatArrayOf(),
    var extractedRegionVertexCount: Int = 0,
)
