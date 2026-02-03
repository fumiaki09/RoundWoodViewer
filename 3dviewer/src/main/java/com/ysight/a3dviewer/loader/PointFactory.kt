package com.ysight.a3dviewer.loader

import com.ysight.a3dviewer.data.PointXYZIC

internal object PointFactory {

    fun buildPoint(
        x: Float,
        y: Float,
        z: Float,
        intensity: Float?,
        r: Float?,
        g: Float?,
        b: Float?,
    ): PointXYZIC {
        val safeIntensity = intensity ?: 0f
        val (resolvedR, resolvedG, resolvedB) = resolveColor(safeIntensity, r, g, b)
        return PointXYZIC(
            x = x,
            y = y,
            z = z,
            intensity = safeIntensity,
            r = resolvedR,
            g = resolvedG,
            b = resolvedB,
        )
    }

    private fun resolveColor(
        intensity: Float,
        r: Float?,
        g: Float?,
        b: Float?
    ): Triple<Float, Float, Float> {
        // 直接カラーが指定されている場合はそれを優先
        if (r != null && g != null && b != null) {
            return Triple(r, g, b)
        }

        // intensity: 0〜255 → 0〜1 に正規化してクランプ
        val t = (intensity / 255f).coerceIn(0f, 1f)

        val colorStops = listOf(
            0.0f  to Triple(0f, 0f, 0f),   // Black
            0.25f to Triple(0f, 0f, 1f),   // Blue
            0.5f  to Triple(0f, 1f, 0f),   // Green
            0.75f to Triple(1f, 1f, 0f),   // Yellow
            1.0f  to Triple(1f, 0f, 0f),   // Red
        )

        // t が属する区間（lower〜upper）を探す
        val (lower, upper) = colorStops.zipWithNext()
            .firstOrNull { (start, end) ->
                t >= start.first && t <= end.first
            }
        // もし見つからなかった場合（浮動小数点誤差など）は最後の区間に寄せる
            ?: (colorStops[colorStops.size - 2] to colorStops.last())

        val range = upper.first - lower.first
        val localT = if (range > 0f) (t - lower.first) / range else 0f

        val (lr, lg, lb) = lower.second
        val (ur, ug, ub) = upper.second

        val rInterp = lr + (ur - lr) * localT
        val gInterp = lg + (ug - lg) * localT
        val bInterp = lb + (ub - lb) * localT

        return Triple(rInterp, gInterp, bInterp)
    }
}
