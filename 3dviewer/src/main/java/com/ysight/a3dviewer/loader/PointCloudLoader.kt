package com.ysight.a3dviewer.loader

import com.ysight.a3dviewer.model.PointCloud
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.Locale
import kotlin.io.DEFAULT_BUFFER_SIZE

class PointCloudLoader(
    private val parsers: Map<String, PointCloudParser> = defaultParsers()
) {

    fun load(fileName: String, inputStream: InputStream): PointCloud {
        return loadWithProgress(fileName, inputStream)
    }

    fun loadWithProgress(
        fileName: String,
        inputStream: InputStream,
        onProgress: (Int) -> Unit = {},
    ): PointCloud {
        val extension = fileName.substringAfterLast('.', "").lowercase(Locale.getDefault())
        val parser = parsers[extension]
            ?: error("Unsupported point cloud format: $extension")

        var estimatedTotal = inputStream.available().takeIf { it > 0 }
        val buffer = ByteArrayOutputStream()
        val temp = ByteArray(DEFAULT_BUFFER_SIZE)
        var totalRead = 0
        var lastProgress = -1
        var chunkCount = 0

        onProgress(0)
        var read = inputStream.read(temp)
        while (read != -1) {
            buffer.write(temp, 0, read)
            totalRead += read
            chunkCount++

            if (estimatedTotal != null) {
                val total = estimatedTotal!!
                // available() が過小な場合は推定を捨てて擬似進捗に切り替える
                if (totalRead > total * 2) {
                    estimatedTotal = null
                } else {
                    val percent = ((totalRead.coerceAtMost(total) / total.toFloat()) * 100f)
                        .toInt()
                        .coerceIn(0, 99)
                    if (percent > lastProgress) {
                        lastProgress = percent
                        onProgress(percent)
                    }
                }
            }

            if (estimatedTotal == null) {
                val percent = (lastProgress + 1).coerceAtMost(95)
                if (percent > lastProgress) {
                    lastProgress = percent
                    onProgress(percent)
                }
            }
            read = inputStream.read(temp)
        }
        if (lastProgress < 100) onProgress(100)

        val data = buffer.toByteArray()
        return parser.parse(fileName, data)
    }

    companion object {
        private fun defaultParsers(): Map<String, PointCloudParser> = mapOf(
            "las" to LasPointCloudParser(),
            "pcd" to PcdPointCloudParser(),
            "ply" to PlyPointCloudParser(),
        )
    }
}
