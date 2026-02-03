package com.ysight.a3dviewer.loader

import com.ysight.a3dviewer.model.PointCloud
import java.nio.ByteBuffer
import java.nio.ByteOrder

private data class PcdHeader(
    val fields: List<String>,
    val sizes: List<Int>,
    val types: List<Char>,
    val count: Int,
    val dataType: String,
    val dataOffset: Int,
    val pointStep: Int,
)

class PcdPointCloudParser : PointCloudParser {

    override fun parse(fileName: String, data: ByteArray): PointCloud {
        android.util.Log.d("PcdParser", "PCD解析開始: $fileName, サイズ: ${data.size} bytes")
        val header = parseHeader(data)
        android.util.Log.d("PcdParser", "ヘッダー解析完了: FIELDS=${header.fields}, POINTS=${header.count}, DATA=${header.dataType}")
        val points = if (header.dataType == "ascii") {
            parseAsciiPoints(header, data)
        } else {
            parseBinaryPoints(header, data)
        }
        android.util.Log.d("PcdParser", "ポイント解析完了: ${points.size} points")
        return PointCloud(points = points, name = fileName)
    }

    private fun parseHeader(data: ByteArray): PcdHeader {
        val text = data.toString(Charsets.UTF_8)
        val lines = text.lineSequence()
            .takeWhile { !it.startsWith("DATA") }
            .toList()

        val fields = lines.find { it.startsWith("FIELDS") }?.split(Regex("\\s+")).orEmpty().drop(1)
        val sizes = lines.find { it.startsWith("SIZE") }?.split(Regex("\\s+")).orEmpty().drop(1).mapNotNull { it.toIntOrNull() }
        val types = lines.find { it.startsWith("TYPE") }?.split(Regex("\\s+")).orEmpty().drop(1).map { it.first() }
        val width = lines.find { it.startsWith("WIDTH") }?.split(Regex("\\s+")).orEmpty().getOrNull(1)?.toIntOrNull() ?: 0
        val height = lines.find { it.startsWith("HEIGHT") }?.split(Regex("\\s+")).orEmpty().getOrNull(1)?.toIntOrNull() ?: 1
        val count = lines.find { it.startsWith("POINTS") }?.split(Regex("\\s+")).orEmpty().getOrNull(1)?.toIntOrNull()
            ?: width * height

        val dataLineIndex = text.lineSequence().indexOfFirst { it.startsWith("DATA") }
        require(dataLineIndex >= 0) { "PCD DATA line missing" }

        val dataLines = text.lineSequence().toList()
        val dataType = dataLines[dataLineIndex].removePrefix("DATA").trim().lowercase()

        val markerIndex = data.indexOfSequence("DATA".toByteArray())
        require(markerIndex >= 0) { "PCD DATA marker missing" }
        var headerByteLength = markerIndex + "DATA".length
        while (headerByteLength < data.size && data[headerByteLength] != '\n'.code.toByte() && data[headerByteLength] != '\r'.code.toByte()) {
            headerByteLength++
        }
        while (headerByteLength < data.size && (data[headerByteLength] == '\n'.code.toByte() || data[headerByteLength] == '\r'.code.toByte())) {
            headerByteLength++
        }
        val pointStep = lines.find { it.startsWith("POINT_STEP") }?.split(Regex("\\s+")).orEmpty().getOrNull(1)?.toIntOrNull()
            ?: sizes.sum()

        android.util.Log.d("PcdParser", "ヘッダー: dataType=$dataType, dataOffset=$headerByteLength, pointStep=$pointStep")

        return PcdHeader(
            fields = fields,
            sizes = sizes,
            types = types,
            count = count,
            dataType = dataType,
            dataOffset = headerByteLength,
            pointStep = pointStep,
        )
    }

    private fun parseAsciiPoints(header: PcdHeader, data: ByteArray): List<com.ysight.a3dviewer.data.PointXYZIC> {
        val text = data.toString(Charsets.UTF_8)
        val dataLines = text.lineSequence().dropWhile { !it.startsWith("DATA") }.drop(1)
        return dataLines
            .filter { it.isNotBlank() }
            .map { line ->
                val tokens = line.trim().split(Regex("\\s+"))
                readPointFromTokens(header, tokens)
            }
            .toList()
    }

    private fun readPointFromTokens(header: PcdHeader, tokens: List<String>): com.ysight.a3dviewer.data.PointXYZIC {
        var x = 0f
        var y = 0f
        var z = 0f
        var intensity: Float? = null
        var r: Float? = null
        var g: Float? = null
        var b: Float? = null

        header.fields.forEachIndexed { index, field ->
            val value = tokens.getOrNull(index) ?: return@forEachIndexed
            val name = field.lowercase()
            when {
                name == "x" -> x = value.toFloat()
                name == "y" -> y = value.toFloat()
                name == "z" -> z = value.toFloat()
                "intensity" in name || name == "i" -> intensity = value.toFloat()
                name == "r" || name == "red" -> r = normalizeColor(value)
                name == "g" || name == "green" -> g = normalizeColor(value)
                name == "b" || name == "blue" -> b = normalizeColor(value)
                name == "rgb" -> parsePackedRgb(value.toFloat()).also {
                    r = it.first
                    g = it.second
                    b = it.third
                }
            }
        }

        val (worldX, worldY, worldZ) = AxisMapper.mapAxes(x, y, z)
        return PointFactory.buildPoint(worldX, worldY, worldZ, intensity, r, g, b)
    }

    private fun parseBinaryPoints(header: PcdHeader, data: ByteArray): List<com.ysight.a3dviewer.data.PointXYZIC> {
        // バッファ全体をラップし、position=dataOffsetに設定
        val buffer = ByteBuffer.wrap(data)
            .order(ByteOrder.LITTLE_ENDIAN)
        
        android.util.Log.d("PcdParser", "バイナリ解析: dataOffset=${header.dataOffset}, bufferSize=${buffer.capacity()}, pointStep=${header.pointStep}")
        
        return buildList {
            repeat(header.count) { pointIndex ->
                // バッファ内の絶対offset（dataOffsetからの相対位置 + dataOffset）
                val base = header.dataOffset + pointIndex * header.pointStep
                var offset = 0 // フィールド内での相対offset
                var x = 0f
                var y = 0f
                var z = 0f
                var intensity: Float? = null
                var r: Float? = null
                var g: Float? = null
                var b: Float? = null

                header.fields.forEachIndexed { index, field ->
                    val size = header.sizes.getOrElse(index) { 0 }
                    val type = header.types.getOrElse(index) { 'F' }
                    val name = field.lowercase()
                    val absoluteOffset = base + offset // バッファ内の絶対位置
                    
                    when {
                        name == "x" -> {
                            x = readNumeric(buffer, absoluteOffset, size, type).toFloat()
                            if (pointIndex == 0) android.util.Log.d("PcdParser", "Point[0] X=$x at offset=$absoluteOffset")
                        }
                        name == "y" -> {
                            y = readNumeric(buffer, absoluteOffset, size, type).toFloat()
                            if (pointIndex == 0) android.util.Log.d("PcdParser", "Point[0] Y=$y at offset=$absoluteOffset")
                        }
                        name == "z" -> {
                            z = readNumeric(buffer, absoluteOffset, size, type).toFloat()
                            if (pointIndex == 0) android.util.Log.d("PcdParser", "Point[0] Z=$z at offset=$absoluteOffset")
                        }
                        "intensity" in name || name == "i" -> {
                            intensity = readNumeric(buffer, absoluteOffset, size, type).toFloat()
                            if (pointIndex == 0) android.util.Log.d("PcdParser", "Point[0] Intensity=$intensity at offset=$absoluteOffset")
                        }
                        name == "r" || name == "red" -> r = normalizeColor(readNumeric(buffer, absoluteOffset, size, type))
                        name == "g" || name == "green" -> g = normalizeColor(readNumeric(buffer, absoluteOffset, size, type))
                        name == "b" || name == "blue" -> b = normalizeColor(readNumeric(buffer, absoluteOffset, size, type))
                        name == "rgb" -> parsePackedRgb(readNumeric(buffer, absoluteOffset, size, type).toFloat()).also {
                            r = it.first
                            g = it.second
                            b = it.third
                        }
                    }
                    offset += size
                }

                val (worldX, worldY, worldZ) = AxisMapper.mapAxes(x, y, z)
                add(PointFactory.buildPoint(worldX, worldY, worldZ, intensity, r, g, b))
            }
        }
    }

    private fun readNumeric(buffer: ByteBuffer, offset: Int, size: Int, type: Char): Double {
        return when (type) {
            'F', 'f' -> if (size == 4) buffer.getFloat(offset).toDouble() else buffer.getDouble(offset)
            'I', 'i' -> when (size) {
                1 -> buffer.get(offset).toDouble()
                2 -> buffer.getShort(offset).toDouble()
                else -> buffer.getInt(offset).toDouble()
            }
            'U', 'u' -> when (size) {
                1 -> (buffer.get(offset).toInt() and 0xFF).toDouble()
                2 -> (buffer.getShort(offset).toInt() and 0xFFFF).toDouble()
                else -> (buffer.getInt(offset) and 0xFFFFFFFF.toInt()).toDouble()
            }
            else -> 0.0
        }
    }

    private fun normalizeColor(raw: Any): Float {
        val value = when (raw) {
            is Number -> raw.toFloat()
            is String -> raw.toFloat()
            else -> 0f
        }
        return if (value > 1f) value / 255f else value
    }

    private fun parsePackedRgb(value: Float): Triple<Float, Float, Float> {
        val bits = java.lang.Float.floatToIntBits(value)
        val r = (bits shr 16) and 0xFF
        val g = (bits shr 8) and 0xFF
        val b = bits and 0xFF
        return Triple(r / 255f, g / 255f, b / 255f)
    }
}
