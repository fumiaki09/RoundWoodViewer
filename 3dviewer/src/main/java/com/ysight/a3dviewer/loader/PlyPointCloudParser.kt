package com.ysight.a3dviewer.loader

import com.ysight.a3dviewer.model.PointCloud
import java.nio.ByteBuffer
import java.nio.ByteOrder

private data class PlyHeader(
    val isAscii: Boolean,
    val byteOrder: ByteOrder,
    val vertexCount: Int,
    val properties: List<PlyProperty>,
    val dataOffset: Int,
)

private data class PlyProperty(val type: String, val name: String)

class PlyPointCloudParser : PointCloudParser {

    override fun parse(fileName: String, data: ByteArray): PointCloud {
        val header = parseHeader(data)
        val points = if (header.isAscii) {
            parseAsciiPoints(header, data)
        } else {
            parseBinaryPoints(header, data)
        }
        return PointCloud(points = points, name = fileName)
    }

    private fun parseHeader(data: ByteArray): PlyHeader {
        val endMarker = "end_header".toByteArray()
        val markerIndex = data.indexOfSequence(endMarker)
        require(markerIndex >= 0) { "PLY header not found" }

        var offset = markerIndex + endMarker.size
        while (offset < data.size && (data[offset] == '\n'.code.toByte() || data[offset] == '\r'.code.toByte())) {
            offset++
        }

        val headerText = data.copyOfRange(0, markerIndex)
            .toString(Charsets.UTF_8)
        val lines = headerText.lines()

        require(lines.firstOrNull()?.trim() == "ply") { "Invalid PLY signature" }

        val formatLine = lines.firstOrNull { it.startsWith("format") }
            ?: error("PLY format line missing")
        val (isAscii, byteOrder) = when {
            formatLine.contains("ascii") -> true to ByteOrder.LITTLE_ENDIAN
            formatLine.contains("binary_little_endian") -> false to ByteOrder.LITTLE_ENDIAN
            formatLine.contains("binary_big_endian") -> false to ByteOrder.BIG_ENDIAN
            else -> error("Unsupported PLY format")
        }

        val vertexLine = lines.firstOrNull { it.startsWith("element vertex") }
            ?: error("PLY vertex element missing")
        val vertexCount = vertexLine.split(Regex("\\s+")).getOrNull(2)?.toInt()
            ?: error("PLY vertex count missing")

        val vertexLineIndex = lines.indexOf(vertexLine)
        val properties = lines
            .drop(vertexLineIndex + 1)
            .takeWhile { line -> !line.startsWith("element") && !line.startsWith("end_header") }
            .mapNotNull { line ->
                if (!line.startsWith("property")) return@mapNotNull null
                val parts = line.split(Regex("\\s+")).filter { it.isNotBlank() }
                if (parts.getOrNull(1) == "list") return@mapNotNull null
                if (parts.size >= 3) PlyProperty(parts[1], parts[2]) else null
            }

        return PlyHeader(
            isAscii = isAscii,
            byteOrder = byteOrder,
            vertexCount = vertexCount,
            properties = properties,
            dataOffset = offset,
        )
    }

    private fun parseAsciiPoints(header: PlyHeader, data: ByteArray): List<com.ysight.a3dviewer.data.PointXYZIC> {
        val text = data.copyOfRange(header.dataOffset, data.size).toString(Charsets.UTF_8)
        val lines = text.lineSequence().filter { it.isNotBlank() }.take(header.vertexCount)
        return lines.map { line ->
            val tokens = line.trim().split(Regex("\\s+"))
            readPointFromTokens(header.properties, tokens)
        }.toList()
    }

    private fun parseBinaryPoints(header: PlyHeader, data: ByteArray): List<com.ysight.a3dviewer.data.PointXYZIC> {
        val buffer = ByteBuffer.wrap(data, header.dataOffset, data.size - header.dataOffset)
            .order(header.byteOrder)

        return buildList {
            repeat(header.vertexCount) {
                var x = 0f
                var y = 0f
                var z = 0f
                var intensity: Float? = null
                var r: Float? = null
                var g: Float? = null
                var b: Float? = null

                header.properties.forEach { property ->
                    val name = property.name.lowercase()
                    val raw = readProperty(buffer, property.type)

                    when {
                        name == "x" -> x = raw.toFloat()
                        name == "y" -> y = raw.toFloat()
                        name == "z" -> z = raw.toFloat()

                        // ★ "scalar_intensity" など文字列に intensity を含むもの全部を拾う
                        "intensity" in name || name == "i" -> intensity = raw.toFloat()

                        name == "r" || name == "red" -> r = normalizeColor(raw)
                        name == "g" || name == "green" -> g = normalizeColor(raw)
                        name == "b" || name == "blue" -> b = normalizeColor(raw)
                    }
                }

                val (worldX, worldY, worldZ) = AxisMapper.mapAxes(x, y, z)
                add(PointFactory.buildPoint(worldX, worldY, worldZ, intensity, r, g, b))
            }
        }
    }

    private fun readPointFromTokens(properties: List<PlyProperty>, tokens: List<String>): com.ysight.a3dviewer.data.PointXYZIC {
        var x = 0f
        var y = 0f
        var z = 0f
        var intensity: Float? = null
        var r: Float? = null
        var g: Float? = null
        var b: Float? = null

        properties.forEachIndexed { index, property ->
            val value = tokens.getOrNull(index) ?: return@forEachIndexed
            val name = property.name.lowercase()

            when {
                name == "x" -> x = value.toFloat()
                name == "y" -> y = value.toFloat()
                name == "z" -> z = value.toFloat()

                // ★ "scalar_intensity" なども拾う
                "intensity" in name || name == "i" -> intensity = value.toFloat()

                name == "r" || name == "red" -> r = normalizeColor(value)
                name == "g" || name == "green" -> g = normalizeColor(value)
                name == "b" || name == "blue" -> b = normalizeColor(value)
            }
        }
        val (worldX, worldY, worldZ) = AxisMapper.mapAxes(x, y, z)

        return PointFactory.buildPoint(worldX, worldY, worldZ, intensity, r, g, b)
    }

    private fun readProperty(buffer: ByteBuffer, type: String): Double =
        when (type.lowercase()) {
            "float", "float32" -> buffer.float.toDouble()
            "double", "float64" -> buffer.double
            "uchar", "uint8" -> (buffer.get().toInt() and 0xFF).toDouble()
            "char", "int8" -> buffer.get().toDouble()
            "ushort", "uint16" -> (buffer.short.toInt() and 0xFFFF).toDouble()
            "short", "int16" -> buffer.short.toDouble()
            "uint", "uint32" -> (buffer.int and 0xFFFFFFFF.toInt()).toDouble()
            "int", "int32" -> buffer.int.toDouble()
            else -> {
                buffer.position(buffer.position() + sizeOf(type))
                0.0
            }
        }

    private fun sizeOf(type: String): Int = when (type.lowercase()) {
        "float", "float32", "int", "int32", "uint", "uint32" -> 4
        "double", "float64" -> 8
        "short", "int16", "ushort", "uint16" -> 2
        else -> 1
    }

    private fun normalizeColor(raw: Any): Float {
        val value = when (raw) {
            is Number -> raw.toFloat()
            is String -> raw.toFloat()
            else -> 0f
        }
        return if (value > 1f) value / 255f else value
    }

}
