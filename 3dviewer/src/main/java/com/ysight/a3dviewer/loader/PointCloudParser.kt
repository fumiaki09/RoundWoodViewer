package com.ysight.a3dviewer.loader

import com.ysight.a3dviewer.model.PointCloud

interface PointCloudParser {
    fun parse(fileName: String, data: ByteArray): PointCloud
}
