package com.ysight.a3dviewer.viewer

/**
 * Represents an oriented volume box in world space.
 * - [center]: world position of the box center.
 * - [halfExtents]: half sizes along the local X/Y/Z axes.
 * - [rotation]: 3x3 rotation matrix (row-major) describing the box orientation.
 */
data class VolumeBox(
    val center: FloatArray,
    val halfExtents: FloatArray,
    val rotation: FloatArray,
)

internal fun identityRotation3(): FloatArray = floatArrayOf(
    1f, 0f, 0f,
    0f, 1f, 0f,
    0f, 0f, 1f,
)
