package com.ysight.a3dviewer.loader

import com.ysight.a3dviewer.model.PointCloud
import java.nio.ByteBuffer
import java.nio.ByteOrder

private data class LasHeader(
    val offsetToPointData: Int,
    val pointDataFormat: Int,
    val recordLength: Int,
    val pointCount: Long,
    val scaleX: Double,
    val scaleY: Double,
    val scaleZ: Double,
    val offsetX: Double,
    val offsetY: Double,
    val offsetZ: Double,
)

class LasPointCloudParser : PointCloudParser {

    override fun parse(fileName: String, data: ByteArray): PointCloud {
        val buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val header = parseHeader(buffer)

        buffer.position(header.offsetToPointData)
        val points = buildList {
            repeat(header.pointCount.toInt()) {
                val start = buffer.position()
                val x = buffer.int * header.scaleX + header.offsetX
                val y = buffer.int * header.scaleY + header.offsetY
                val z = buffer.int * header.scaleZ + header.offsetZ

                val intensityRaw = buffer.short.toInt() and 0xFFFF
                val intensity = intensityRaw / 65535f

                val bytesBeforeColor = when (header.pointDataFormat) {
                    0, 2 -> 6 // return flags, classification, scan angle, user data, point source id
                    1, 3 -> 14 // above + gps time (8 bytes)
                    else -> 6
                }
                skipBytes(buffer, bytesBeforeColor)

                val color = readColor(buffer, header.pointDataFormat)
                val (worldX, worldY, worldZ) = AxisMapper.mapAxes(x.toFloat(), y.toFloat(), z.toFloat())
                val point = PointFactory.buildPoint(
                    x = worldX,
                    y = worldY,
                    z = worldZ,
                    intensity = intensity,
                    r = color?.first,
                    g = color?.second,
                    b = color?.third,
                )
                add(point)

                val consumed = buffer.position() - start
                val remaining = header.recordLength - consumed
                if (remaining > 0) {
                    skipBytes(buffer, remaining)
                }
            }
        }

        return PointCloud(points = points, name = fileName)
    }

    private fun parseHeader(buffer: ByteBuffer): LasHeader {
        val signature = ByteArray(4)
        buffer.get(signature)
        require(String(signature) == "LASF") { "Invalid LAS signature" }

        buffer.position(94)
        val headerSize = buffer.short.toInt() and 0xFFFF
        val offsetToPointData = buffer.int
        val pointDataFormat = buffer.get().toInt() and 0xFF
        val recordLength = buffer.short.toInt() and 0xFFFF
        val pointCount = buffer.int.toLong() and 0xFFFFFFFFL

        buffer.position(131)
        val scaleX = buffer.double
        val scaleY = buffer.double
        val scaleZ = buffer.double
        val offsetX = buffer.double
        val offsetY = buffer.double
        val offsetZ = buffer.double

        buffer.position(headerSize)

        return LasHeader(
            offsetToPointData = offsetToPointData,
            pointDataFormat = pointDataFormat,
            recordLength = recordLength,
            pointCount = pointCount,
            scaleX = scaleX,
            scaleY = scaleY,
            scaleZ = scaleZ,
            offsetX = offsetX,
            offsetY = offsetY,
            offsetZ = offsetZ,
        )
    }

    private fun readColor(buffer: ByteBuffer, format: Int): Triple<Float, Float, Float>? {
        val supportsColor = format == 2 || format == 3
        if (!supportsColor) return null

        val r = buffer.short.toInt() and 0xFFFF
        val g = buffer.short.toInt() and 0xFFFF
        val b = buffer.short.toInt() and 0xFFFF
        val maxValue = 65535f
        return Triple(r / maxValue, g / maxValue, b / maxValue)
    }

    private fun skipBytes(buffer: ByteBuffer, count: Int) {
        buffer.position(buffer.position() + count)
    }
}
