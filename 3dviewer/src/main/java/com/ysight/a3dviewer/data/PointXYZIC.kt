package com.ysight.a3dviewer.data

data class PointXYZIC(
    val x: Float,
    val y: Float,
    val z: Float,
    val intensity: Float = 0f,
    val r: Float,
    val g: Float,
    val b: Float,
    val a: Float = 1f
)