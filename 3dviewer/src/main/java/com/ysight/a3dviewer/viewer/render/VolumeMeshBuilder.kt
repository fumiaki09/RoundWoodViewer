package com.ysight.a3dviewer.viewer.render

import com.ysight.a3dviewer.data.PointXYZIC
import com.ysight.a3dviewer.viewer.volume.VolumeComputationResult

/**
 * 体積・地盤のメッシュ生成を担うビルダー。
 * PointCloudRenderer からロジックを切り出して再利用しやすくする。
 */
object VolumeMeshBuilder {

    private const val POINT_STRIDE_FLOATS = 8

    fun buildVolumeSurface(result: VolumeComputationResult): Pair<FloatArray, Int> {
        val vertices = mutableListOf<Float>()
        val halfX = result.cellSizeX * 0.5f
        val halfY = result.cellSizeY * 0.5f

        fun addFace(p0: FloatArray, p1: FloatArray, p2: FloatArray, p3: FloatArray, color: FloatArray) {
            val tris = listOf(
                listOf(p0, p1, p2),
                listOf(p1, p3, p2)
            )
            for (tri in tris) {
                for (p in tri) {
                    vertices.add(p[0])
                    vertices.add(p[1])
                    vertices.add(p[2])
                    vertices.add(0f)
                    vertices.add(color[0])
                    vertices.add(color[1])
                    vertices.add(color[2])
                    vertices.add(color[3])
                }
            }
        }

        fun addPrism(cx: Float, cy: Float, topZ: Float, bottomZ: Float, isFill: Boolean) {
            val x0 = cx - halfX
            val x1 = cx + halfX
            val y0 = cy - halfY
            val y1 = cy + halfY
            val color = if (isFill) floatArrayOf(1f, 0f, 0f, 0.45f) else floatArrayOf(0.1f, 0.35f, 1f, 0.55f)

            val t00 = floatArrayOf(x0, y0, topZ)
            val t10 = floatArrayOf(x1, y0, topZ)
            val t01 = floatArrayOf(x0, y1, topZ)
            val t11 = floatArrayOf(x1, y1, topZ)
            val b00 = floatArrayOf(x0, y0, bottomZ)
            val b10 = floatArrayOf(x1, y0, bottomZ)
            val b01 = floatArrayOf(x0, y1, bottomZ)
            val b11 = floatArrayOf(x1, y1, bottomZ)

            addFace(t00, t10, t01, t11, color)
            addFace(b10, b00, b11, b01, color)
            addFace(t00, t10, b00, b10, color)
            addFace(t10, t11, b10, b11, color)
            addFace(t11, t01, b11, b01, color)
            addFace(t01, t00, b01, b00, color)
        }

        for (gx in result.cellInside.indices) {
            for (gy in result.cellInside[gx].indices) {
                if (!result.cellInside[gx][gy]) continue
                if (!result.observedCells[gx][gy]) continue
                val minZ = result.cellMinZ[gx][gy]
                val maxZ = result.cellMaxZ[gx][gy]
                val groundZ = result.groundGrid[gx][gy]
                if (!minZ.isFinite() || !maxZ.isFinite()) continue
                if (!groundZ.isFinite()) continue
                val topDiff = maxZ - groundZ
                val bottomDiff = minZ - groundZ
                val cx = result.originX + (gx + 0.5f) * result.cellSizeX
                val cy = result.originY + (gy + 0.5f) * result.cellSizeY

                if (topDiff > 0f) {
                    addPrism(cx, cy, groundZ + topDiff, groundZ, true)
                }
                if (bottomDiff < 0f) {
                    addPrism(cx, cy, groundZ, groundZ + bottomDiff, false)
                }
            }
        }

        val array = vertices.toFloatArray()
        return array to (array.size / POINT_STRIDE_FLOATS)
    }

    fun buildGroundFromSelection(
        volumePoints: List<PointXYZIC>,
        offsetDelta: Float = 0f,
    ): QuadMesh {
        if (volumePoints.size < 3) return QuadMesh.EMPTY
        val fillColor = floatArrayOf(0f, 0.8f, 0.25f, 0.45f)
        val outlineColor = floatArrayOf(0f, 0.8f, 0.2f, 0.9f)
        val fillVertices = mutableListOf<Float>()
        val anchor = volumePoints.first()
        for (i in 1 until volumePoints.size - 1) {
            val p1 = volumePoints[i]
            val p2 = volumePoints[i + 1]
            val tri = listOf(anchor, p1, p2)
            for (p in tri) {
                fillVertices.add(p.x)
                fillVertices.add(p.y)
                fillVertices.add(p.z + offsetDelta)
                fillVertices.add(0f)
                fillVertices.add(fillColor[0])
                fillVertices.add(fillColor[1])
                fillVertices.add(fillColor[2])
                fillVertices.add(fillColor[3])
            }
        }
        val outline = FloatArray(volumePoints.size * POINT_STRIDE_FLOATS)
        for (i in volumePoints.indices) {
            val p = volumePoints[i]
            val base = i * POINT_STRIDE_FLOATS
            outline[base] = p.x
            outline[base + 1] = p.y
            outline[base + 2] = p.z + offsetDelta
            outline[base + 3] = 0f
            outline[base + 4] = outlineColor[0]
            outline[base + 5] = outlineColor[1]
            outline[base + 6] = outlineColor[2]
            outline[base + 7] = outlineColor[3]
        }
        return QuadMesh(
            groundFill = fillVertices.toFloatArray(),
            groundFillCount = fillVertices.size / POINT_STRIDE_FLOATS,
            groundOutline = outline,
            groundOutlineCount = volumePoints.size
        )
    }

    data class QuadMesh(
        val groundFill: FloatArray,
        val groundFillCount: Int,
        val groundOutline: FloatArray,
        val groundOutlineCount: Int,
    ) {
        companion object {
            val EMPTY = QuadMesh(floatArrayOf(), 0, floatArrayOf(), 0)
        }
    }
}
