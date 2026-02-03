package com.ysight.a3dviewer.viewer.volume

import com.ysight.a3dviewer.data.PointXYZIC
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * フリーフォームな盛土領域の体積を推定するユーティリティ。
 * 地盤面はユーザーのタップ位置（footprint）を基準に生成し、外れ値を排除して補完する。
 */
object FreeformVolumeCalculator : VolumeCalculator {

    override fun compute(
        request: VolumeComputationRequest,
        progressCallback: ((Float) -> Unit)?
    ): VolumeComputationResult? {
        val footprint = request.footprint
        val points = request.points
        val gridRes = request.gridResolution
        val groundOffset = request.groundOffset

        if (footprint.size < 3 || gridRes <= 0 || points.isEmpty()) return null
        val report: (Float) -> Unit = { progressCallback?.invoke(it) }

        val hull = computeConvexHull(footprint.map { it.x to it.y })
        if (hull.size < 3) return null

        val minX = hull.minOf { it.first }
        val maxX = hull.maxOf { it.first }
        val minY = hull.minOf { it.second }
        val maxY = hull.maxOf { it.second }
        val spanX = (maxX - minX).coerceAtLeast(1e-6f)
        val spanY = (maxY - minY).coerceAtLeast(1e-6f)

        val cellSizeX = spanX / gridRes
        val cellSizeY = spanY / gridRes
        val cellArea = cellSizeX * cellSizeY

        val cellInside = Array(gridRes) { BooleanArray(gridRes) }
        for (gx in 0 until gridRes) {
            val cx = minX + (gx + 0.5f) * cellSizeX
            for (gy in 0 until gridRes) {
                val cy = minY + (gy + 0.5f) * cellSizeY
                cellInside[gx][gy] = isPointInPolygon(cx, cy, hull)
            }
        }
        report(0.2f)

        val cellMinZ = Array(gridRes) { FloatArray(gridRes) { Float.NaN } }
        val cellMaxZ = Array(gridRes) { FloatArray(gridRes) { Float.NaN } }
        val insidePoints = mutableListOf<PointXYZIC>()
        val observedCells = Array(gridRes) { BooleanArray(gridRes) }

        points.forEach { p ->
            val inFootprint = isPointInPolygon(p.x, p.y, hull)
            if (inFootprint) {
                val expectedGround = if (footprint.isNotEmpty()) {
                    interpolateGroundHeight(footprint, p.x, p.y)
                } else {
                    p.z
                }
                val belowGroundOutlier = expectedGround.isFinite() &&
                        p.z < expectedGround - GROUND_OUTLIER_TOLERANCE
                if (belowGroundOutlier) return@forEach

                insidePoints.add(p)
                val gx = (((p.x - minX) / spanX) * gridRes).toInt().coerceIn(0, gridRes - 1)
                val gy = (((p.y - minY) / spanY) * gridRes).toInt().coerceIn(0, gridRes - 1)
                cellMinZ[gx][gy] = updateMin(cellMinZ[gx][gy], p.z)
                cellMaxZ[gx][gy] = updateMax(cellMaxZ[gx][gy], p.z)
                observedCells[gx][gy] = true
            }

        }

        if (insidePoints.isEmpty()) return null
        report(0.25f)

        inpaintMissing(cellMinZ, cellInside, HEIGHT_INPAINT_ITERATIONS)
        inpaintMissing(cellMaxZ, cellInside, HEIGHT_INPAINT_ITERATIONS)
        report(0.3f)

        val groundSamples = if (footprint.isNotEmpty()) footprint else insidePoints
        if (groundSamples.isEmpty()) return null
        val groundGrid = Array(gridRes) { FloatArray(gridRes) { Float.NaN } }
        var groundMin = Float.POSITIVE_INFINITY
        var groundMax = Float.NEGATIVE_INFINITY

        for (gx in 0 until gridRes) {
            for (gy in 0 until gridRes) {
                if (!cellInside[gx][gy]) continue
                val cx = minX + (gx + 0.5f) * cellSizeX
                val cy = minY + (gy + 0.5f) * cellSizeY
                val baseHeight = interpolateGroundHeight(groundSamples, cx, cy)
                val height = (baseHeight + groundOffset).takeIf { it.isFinite() } ?: continue
                groundGrid[gx][gy] = height
                groundMin = min(groundMin, height)
                groundMax = max(groundMax, height)
            }
        }
        report(0.4f)

        val idwSurface = insidePoints.distinctBy { Pair(it.x, it.y) }

        fillMissingHeightsWithIdw(
            cellMinZ,
            cellMaxZ,
            cellInside,
            observedCells,
            groundGrid,
            idwSurface,
            minX,
            minY,
            cellSizeX,
            cellSizeY
        )
        for (gx in 0 until gridRes) {
            for (gy in 0 until gridRes) {
                if (!cellInside[gx][gy]) continue
                val ground = groundGrid[gx][gy]
                if (ground.isFinite()) {
                    cellMinZ[gx][gy] = max(cellMinZ[gx][gy], ground)
                }
                if (!cellMinZ[gx][gy].isFinite()) {
                    cellMinZ[gx][gy] = if (ground.isFinite()) ground else 0f
                }
                if (!cellMaxZ[gx][gy].isFinite()) {
                    cellMaxZ[gx][gy] = cellMinZ[gx][gy]
                }
                if (ground.isFinite() && cellMaxZ[gx][gy] < ground) {
                    cellMaxZ[gx][gy] = ground
                }
            }
        }
        report(0.55f)

        val interpolatedPoints = mutableListOf<PointXYZIC>()
        for (gx in 0 until gridRes) {
            for (gy in 0 until gridRes) {
                if (!cellInside[gx][gy]) continue
                if (observedCells[gx][gy]) continue
                val z = cellMaxZ[gx][gy]
                if (!z.isFinite()) continue
                val cx = minX + (gx + 0.5f) * cellSizeX
                val cy = minY + (gy + 0.5f) * cellSizeY
                interpolatedPoints.add(
                    PointXYZIC(
                        x = cx,
                        y = cy,
                        z = z,
                        intensity = 0f,
                        r = 1f,
                        g = 0.55f,
                        b = 0f,
                        a = 1f
                    )
                )
            }
        }

        var topMax = Float.NEGATIVE_INFINITY
        for (gx in 0 until gridRes) {
            for (gy in 0 until gridRes) {
                if (!cellInside[gx][gy]) continue
                val cellTop = cellMaxZ[gx][gy]
                if (cellTop.isFinite()) {
                    topMax = max(topMax, cellTop)
                }
            }
        }

        var cutVolume = 0f
        var fillVolume = 0f
        var totalVolume = 0f
        var meanHeightSum = 0f
        var meanHeightCount = 0
        val cellHeights = Array(gridRes) { FloatArray(gridRes) { Float.NaN } }

        for (gx in 0 until gridRes) {
            for (gy in 0 until gridRes) {
                if (!cellInside[gx][gy]) continue
                val ground = groundGrid[gx][gy]
                val minZ = cellMinZ[gx][gy]
                val maxZ = cellMaxZ[gx][gy]
                if (!ground.isFinite() || !minZ.isFinite() || !maxZ.isFinite()) continue
                val topDiff = maxZ - ground
                val bottomDiff = minZ - ground

                if (topDiff > 0f) fillVolume += topDiff * cellArea
                if (bottomDiff < 0f) cutVolume += (-bottomDiff) * cellArea
                if (topDiff > 0f) totalVolume += topDiff * cellArea
                if (bottomDiff < 0f) totalVolume += (-bottomDiff) * cellArea
                meanHeightSum += (topDiff + bottomDiff) * 0.5f
                meanHeightCount++
                cellHeights[gx][gy] = topDiff
            }
        }
        report(0.6f)

        if (!groundMin.isFinite() || !groundMax.isFinite()) return null
        if (!topMax.isFinite()) return null

        val meanHeight = if (meanHeightCount > 0) meanHeightSum / meanHeightCount else null
        if (!totalVolume.isFinite()) return null

        val calculatedPolygon = buildCoveragePolygon(cellInside, minX, minY, cellSizeX, cellSizeY)
        val interpolatedMask = Array(gridRes) { gx ->
            BooleanArray(gridRes) { gy ->
                cellInside[gx][gy] && !observedCells[gx][gy]
            }
        }
        val interpolatedPolygon = buildCoveragePolygon(interpolatedMask, minX, minY, cellSizeX, cellSizeY)

        return VolumeComputationResult(
            volume = totalVolume,
            cutVolume = cutVolume.takeIf { it.isFinite() },
            fillVolume = fillVolume.takeIf { it.isFinite() } ?: totalVolume,
            meanHeight = meanHeight,
            cellHeights = cellHeights,
            cellInside = cellInside,
            observedCells = observedCells,
            cellMinZ = cellMinZ,
            cellMaxZ = cellMaxZ,
            groundGrid = groundGrid,
            cellArea = cellArea,
            originX = minX,
            originY = minY,
            cellSizeX = cellSizeX,
            cellSizeY = cellSizeY,
            footprint2d = hull,
            calculatedPolygon = calculatedPolygon,
            interpolatedPolygon = interpolatedPolygon,
            groundPlane = null,
            groundMin = groundMin,
            groundMax = groundMax,
            topMax = topMax,
            insidePoints = insidePoints,
            interpolatedPoints = interpolatedPoints
        )
    }

    fun compute(
        footprint: List<PointXYZIC>,
        points: List<PointXYZIC>,
        gridRes: Int = VolumeComputationRequest.DEFAULT_GRID_RESOLUTION,
        groundOffset: Float = 0f,
        progressCallback: ((Float) -> Unit)? = null,
    ): VolumeComputationResult? {
        val request = VolumeComputationRequest(
            footprint = footprint,
            points = points,
            gridResolution = gridRes,
            groundOffset = groundOffset
        )
        return compute(request, progressCallback)
    }

    private fun interpolateGroundHeight(samples: List<PointXYZIC>, x: Float, y: Float): Float {
        if (samples.isEmpty()) return Float.NaN
        val neighbors = samples
            .map { sample ->
                val dx = sample.x - x
                val dy = sample.y - y
                val dist2 = dx * dx + dy * dy
                dist2 to sample
            }
            .sortedBy { it.first }
            .take(IDW_NEIGHBOR_COUNT)
        var weightedSum = 0f
        var weightTotal = 0f
        for ((dist2, sample) in neighbors) {
            if (dist2 < 1e-9f) return sample.z
            val dist = sqrt(dist2)
            val w = 1f / dist.pow(IDW_POWER)
            weightedSum += w * sample.z
            weightTotal += w
        }
        return if (weightTotal > 0f) weightedSum / weightTotal else samples.first().z
    }

    private fun computeConvexHull(points: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        if (points.size < 3) return emptyList()
        val sorted = points.distinct().sortedWith(compareBy<Pair<Float, Float>> { it.first }.thenBy { it.second })
        if (sorted.size < 3) return emptyList()

        fun cross(o: Pair<Float, Float>, a: Pair<Float, Float>, b: Pair<Float, Float>): Float {
            return (a.first - o.first) * (b.second - o.second) - (a.second - o.second) * (b.first - o.first)
        }

        val lower = mutableListOf<Pair<Float, Float>>()
        for (p in sorted) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower.last(), p) <= 0f) {
                lower.removeAt(lower.lastIndex)
            }
            lower.add(p)
        }

        val upper = mutableListOf<Pair<Float, Float>>()
        for (i in sorted.size - 1 downTo 0) {
            val p = sorted[i]
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper.last(), p) <= 0f) {
                upper.removeAt(upper.lastIndex)
            }
            upper.add(p)
        }

        val hull = lower.dropLast(1) + upper.dropLast(1)
        return if (hull.size >= 3) hull else emptyList()
    }

    private fun isPointInPolygon(x: Float, y: Float, polygon: List<Pair<Float, Float>>): Boolean {
        var inside = false
        var j = polygon.lastIndex
        for (i in polygon.indices) {
            val (xi, yi) = polygon[i]
            val (xj, yj) = polygon[j]
            val intersect = ((yi > y) != (yj > y)) &&
                (x < (xj - xi) * (y - yi) / (yj - yi + 1e-6f) + xi)
            if (intersect) inside = !inside
            j = i
        }
        return inside
    }

    private fun buildCoveragePolygon(
        mask: Array<BooleanArray>,
        originX: Float,
        originY: Float,
        cellSizeX: Float,
        cellSizeY: Float
    ): List<Pair<Float, Float>> {
        val corners = mutableListOf<Pair<Float, Float>>()
        for (gx in mask.indices) {
            for (gy in mask[gx].indices) {
                if (!mask[gx][gy]) continue
                val x0 = originX + gx * cellSizeX
                val x1 = x0 + cellSizeX
                val y0 = originY + gy * cellSizeY
                val y1 = y0 + cellSizeY
                corners.add(Pair(x0, y0))
                corners.add(Pair(x1, y0))
                corners.add(Pair(x1, y1))
                corners.add(Pair(x0, y1))
            }
        }
        return computeConvexHull(corners)
    }

    private fun fillMissingHeightsWithIdw(
        cellMinZ: Array<FloatArray>,
        cellMaxZ: Array<FloatArray>,
        cellInside: Array<BooleanArray>,
        observedCells: Array<BooleanArray>,
        groundGrid: Array<FloatArray>,
        candidates: List<PointXYZIC>,
        originX: Float,
        originY: Float,
        cellSizeX: Float,
        cellSizeY: Float,
    ) {
        if (candidates.isEmpty()) return
        val sample = candidates

        val neighborCount = IDW_NEIGHBOR_COUNT

        fun estimateSurface(cx: Float, cy: Float): Float? {
            val dists = FloatArray(neighborCount) { Float.POSITIVE_INFINITY }
            val heights = FloatArray(neighborCount)
            for (p in sample) {
                var distSq = (p.x - cx) * (p.x - cx) + (p.y - cy) * (p.y - cy)
                if (distSq < 1e-6f) distSq = 1e-6f
                var worstIdx = 0
                for (i in 1 until neighborCount) {
                    if (dists[i] > dists[worstIdx]) worstIdx = i
                }
                if (distSq < dists[worstIdx]) {
                    dists[worstIdx] = distSq
                    heights[worstIdx] = p.z
                }
            }
            var weighted = 0f
            var weightSum = 0f
            for (i in 0 until neighborCount) {
                val distSq = dists[i]
                if (!distSq.isFinite()) continue

                val w = 1f / distSq.toDouble().pow(IDW_POWER.toDouble()).toFloat()
                weighted += heights[i] * w
                weightSum += w
            }
            if (weightSum <= 1e-6f) return null
            return weighted / weightSum
        }

        fun nearestSurface(cx: Float, cy: Float): Float? {
            var bestDist = Float.POSITIVE_INFINITY
            var bestZ = Float.NaN
            for (p in sample) {
                val dx = p.x - cx
                val dy = p.y - cy
                val dist = dx * dx + dy * dy
                if (dist < bestDist) {
                    bestDist = dist
                    bestZ = p.z
                }
            }
            return if (bestZ.isFinite()) bestZ else null
        }

        for (gx in cellInside.indices) {
            for (gy in cellInside[gx].indices) {
                if (!cellInside[gx][gy]) continue
                val observed = observedCells[gx][gy]
                val ground = groundGrid[gx][gy]
                // 観測セルは実測上面を維持しつつ地盤面以下に落とさない
                val cx = originX + (gx + 0.5f) * cellSizeX
                val cy = originY + (gy + 0.5f) * cellSizeY
                val estimated = estimateSurface(cx, cy) ?: nearestSurface(cx, cy)
                val fallbackGround = when {
                    ground.isFinite() -> ground
                    estimated?.isFinite() == true -> estimated
                    else -> 0f
                }

                if (observed) {
                    val currentMin = cellMinZ[gx][gy]
                    val safeMin = if (currentMin.isFinite() && ground.isFinite()) min(currentMin, ground) else (currentMin.takeIf { it.isFinite() } ?: fallbackGround)
                    cellMinZ[gx][gy] = safeMin
                    val currentMax = cellMaxZ[gx][gy]
                    if (!currentMax.isFinite()) {
                        val top = (estimated ?: safeMin).takeIf { it.isFinite() } ?: safeMin
                        cellMaxZ[gx][gy] = max(top, safeMin)
                    } else if (currentMax < safeMin) {
                        cellMaxZ[gx][gy] = safeMin
                    }
                    continue
                }

                // 未観測セルは地盤とIDW補間で上下を補完
                val bottom = if (ground.isFinite()) ground else fallbackGround
                cellMinZ[gx][gy] = bottom
                val surface = estimated?.takeIf { it.isFinite() } ?: bottom
                val targetTop = max(surface, bottom)
                cellMaxZ[gx][gy] = targetTop
            }
        }
    }

    private fun updateMin(current: Float, value: Float): Float {
        return if (current.isNaN()) value else min(current, value)
    }

    private fun updateMax(current: Float, value: Float): Float {
        return if (current.isNaN()) value else max(current, value)
    }

    private fun inpaintMissing(values: Array<FloatArray>, mask: Array<BooleanArray>, iterations: Int) {
        repeat(iterations) {
            var changed = false
            val snapshot = Array(values.size) { values[it].clone() }
            for (x in values.indices) {
                for (y in values[x].indices) {
                    if (!mask[x][y]) continue
                    if (snapshot[x][y].isFinite()) continue
                    var sum = 0f
                    var count = 0
                    for (dx in -1..1) {
                        for (dy in -1..1) {
                            if (dx == 0 && dy == 0) continue
                            val nx = x + dx
                            val ny = y + dy
                            if (nx !in values.indices || ny !in values[x].indices) continue
                            val v = values[nx][ny]
                            if (v.isFinite()) {
                                sum += v
                                count++
                            }
                        }
                    }
                    if (count > 0) {
                        snapshot[x][y] = sum / count
                        changed = true
                    }
                }
            }
            for (x in values.indices) {
                for (y in values[x].indices) {
                    values[x][y] = snapshot[x][y]
                }
            }
            if (!changed) return
        }
    }

    private const val HEIGHT_INPAINT_ITERATIONS = 3
    private const val IDW_NEIGHBOR_COUNT = 16
    private const val IDW_POWER = 0.9f
    private const val GROUND_OUTLIER_TOLERANCE = 0.15f
}
