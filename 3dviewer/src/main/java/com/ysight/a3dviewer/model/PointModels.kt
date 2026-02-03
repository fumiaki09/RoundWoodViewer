package com.ysight.a3dviewer.model

import com.ysight.a3dviewer.data.PointXYZIC

/**
 * 点群全体をまとめたモデル
 */
data class PointCloud(
    val points: List<PointXYZIC>,
    val name: String? = null
)