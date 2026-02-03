package com.ysight.a3dviewer.viewer.volume

import com.ysight.a3dviewer.data.PointXYZIC
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeformVolumeCalculatorTest {

    @Test
    fun `compute returns volume for valid footprint`() {
        val footprint = listOf(
            PointXYZIC(0f, 0f, 0f, r = 1f, g = 0f, b = 0f),
            PointXYZIC(1f, 0f, 0f, r = 0f, g = 1f, b = 0f),
            PointXYZIC(1f, 1f, 0f, r = 0f, g = 0f, b = 1f),
            PointXYZIC(0f, 1f, 0f, r = 1f, g = 1f, b = 1f),
        )
        val cloudPoints = buildList {
            add(PointXYZIC(0.25f, 0.25f, 1f, r = 1f, g = 1f, b = 1f))
            add(PointXYZIC(0.75f, 0.75f, 2f, r = 1f, g = 1f, b = 1f))
            add(PointXYZIC(0.50f, 0.25f, 0.5f, r = 1f, g = 1f, b = 1f))
        }

        val result = FreeformVolumeCalculator.compute(footprint, cloudPoints, 8)

        assertNotNull(result)
        assertTrue(result!!.volume > 0f)
        val hasHeight = result.cellHeights.any { row -> row.any { it.isFinite() && it > 0f } }
        assertTrue(hasHeight)
    }

    @Test
    fun `compute returns null when footprint invalid`() {
        val footprint = listOf(
            PointXYZIC(0f, 0f, 0f, r = 1f, g = 0f, b = 0f),
            PointXYZIC(1f, 0f, 0f, r = 0f, g = 1f, b = 0f),
        )
        val cloudPoints = emptyList<PointXYZIC>()

        val result = FreeformVolumeCalculator.compute(footprint, cloudPoints, 4)

        assertNull(result)
    }

    @Test
    fun `compute normalizes footprint with convex hull`() {
        val footprint = listOf(
            PointXYZIC(0f, 0f, 0f, r = 1f, g = 0f, b = 0f),
            PointXYZIC(1f, 1f, 0f, r = 0f, g = 1f, b = 0f),
            PointXYZIC(0f, 1f, 0f, r = 0f, g = 0f, b = 1f),
            PointXYZIC(1f, 0f, 0f, r = 1f, g = 1f, b = 1f),
        )
        val cloudPoints = listOf(
            PointXYZIC(0.5f, 0.5f, 2f, r = 1f, g = 1f, b = 1f)
        )

        val result = FreeformVolumeCalculator.compute(footprint, cloudPoints, 4)

        assertNotNull(result)
        assertTrue(result!!.footprint2d.size >= 3)
        assertTrue(result.volume > 0f)
    }
}
