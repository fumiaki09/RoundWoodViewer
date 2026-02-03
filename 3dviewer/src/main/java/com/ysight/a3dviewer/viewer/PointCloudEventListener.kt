package com.ysight.a3dviewer.viewer

import com.ysight.a3dviewer.data.PointXYZIC

interface PointCloudEventListener {
    fun onPointsSelected(points: List<PointXYZIC>)
    fun onDistanceUpdated(distance: Float?, screenPosition: Pair<Float, Float>?)
    fun onAreaUpdated(area: Float?, screenPosition: Pair<Float, Float>?)
    fun onVolumeUpdated(volume: Float?, screenPosition: Pair<Float, Float>?)
    fun onVolumeDetailUpdated(
        cutVolume: Float?,
        fillVolume: Float?,
        meanHeight: Float?,
        screenPosition: Pair<Float, Float>?
    )
    fun onVolumeBoxChanged(width: Float, depth: Float, height: Float)
    fun onVolumeComputationProgress(progress: Float?)
}
