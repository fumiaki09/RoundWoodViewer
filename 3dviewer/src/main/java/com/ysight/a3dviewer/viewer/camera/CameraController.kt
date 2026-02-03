package com.ysight.a3dviewer.viewer.camera

import android.opengl.Matrix
import com.ysight.a3dviewer.viewer.PointCloudRenderer
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * カメラの姿勢・移動を管理するコントローラ。
 */
class CameraController(
    private val worldUp: FloatArray = floatArrayOf(0f, 0f, 1f),
) {

    var useRightHanded: Boolean = true
    var viewportWidth: Int = 1
    var viewportHeight: Int = 1

    var distance: Float = 5f
    var yaw: Float = 0f
    var pitch: Float = 0f

    private val target = floatArrayOf(0f, 0f, 0f)
    private val forward = FloatArray(3)
    private val right = FloatArray(3)
    private val up = FloatArray(3)
    private val viewMatrixInternal = FloatArray(16)

    val viewMatrix: FloatArray get() = viewMatrixInternal
    val targetPosition: FloatArray get() = target
    val forwardVector: FloatArray get() = forward
    val rightVector: FloatArray get() = right
    val upVector: FloatArray get() = up

    fun setViewport(width: Int, height: Int) {
        viewportWidth = width.coerceAtLeast(1)
        viewportHeight = height.coerceAtLeast(1)
    }

    fun setTarget(x: Float, y: Float, z: Float) {
        target[0] = x
        target[1] = y
        target[2] = z
        updateViewMatrix()
    }

    fun focusOn(center: FloatArray, halfExtent: Float? = null, adjustDistance: Boolean = true) {
        setTarget(center[0], center[1], center[2])
        if (adjustDistance && halfExtent != null) {
            val recommended = (halfExtent * 4f).coerceAtLeast(1f)
            if (!recommended.isNaN()) {
                distance = max(distance, recommended)
            }
        }
        updateViewMatrix()
    }

    fun updateViewMatrix() {
        val sinYaw = sin(yaw.toDouble()).toFloat()
        val cosYaw = cos(yaw.toDouble()).toFloat()
        val sinPitch = sin(pitch.toDouble()).toFloat()
        val cosPitch = cos(pitch.toDouble()).toFloat()

        var dir = floatArrayOf(
            cosPitch * cosYaw,
            cosPitch * sinYaw,
            sinPitch
        )
        if (length(dir) < 1e-6f || !dir.all { it.isFinite() }) {
            dir = floatArrayOf(0f, 0f, if (useRightHanded) -1f else 1f)
        } else {
            normalize(dir)
        }

        val eyeX = target[0] - dir[0] * distance
        val eyeY = target[1] - dir[1] * distance
        val eyeZ = target[2] - dir[2] * distance

        val fallbackUp = floatArrayOf(1f, 0f, 0f)
        var rightVec = if (useRightHanded) cross(dir, worldUp) else cross(worldUp, dir)
        if (length(rightVec) < 1e-6f || !rightVec.all { it.isFinite() }) {
            rightVec = if (useRightHanded) cross(dir, fallbackUp) else cross(fallbackUp, dir)
        }
        normalize(rightVec)

        var upVec = if (useRightHanded) cross(rightVec, dir) else cross(dir, rightVec)
        if (length(upVec) < 1e-6f || !upVec.all { it.isFinite() }) {
            upVec = worldUp.copyOf()
        }
        normalize(upVec)

        Matrix.setLookAtM(
            viewMatrixInternal, 0,
            eyeX, eyeY, eyeZ,
            target[0], target[1], target[2],
            upVec[0], upVec[1], upVec[2]
        )

        System.arraycopy(dir, 0, forward, 0, 3)
        System.arraycopy(rightVec, 0, right, 0, 3)
        System.arraycopy(upVec, 0, up, 0, 3)
    }

    fun rotate(deltaYawDeg: Float, deltaPitchDeg: Float) {
        yaw += Math.toRadians(deltaYawDeg.toDouble()).toFloat()
        pitch += Math.toRadians(deltaPitchDeg.toDouble()).toFloat()

        val twoPi = (Math.PI * 2).toFloat()
        yaw = when {
            !yaw.isFinite() -> 0f
            else -> ((yaw % twoPi) + twoPi) % twoPi
        }

        if (!pitch.isFinite()) {
            pitch = 0f
        }
        val maxPitch = Math.toRadians(89.9).toFloat()
        if (pitch > maxPitch) pitch = maxPitch
        if (pitch < -maxPitch) pitch = -maxPitch

        updateViewMatrix()
    }

    fun zoom(scaleFactor: Float) {
        distance /= scaleFactor
        distance = distance.coerceIn(0.5f, 1000f)
        updateViewMatrix()
    }

    fun pan(deltaX: Float, deltaY: Float) {
        if (!deltaX.isFinite() || !deltaY.isFinite()) return

        val verticalFov = Math.toRadians(45.0).toFloat()
        val worldPerPixelY = (2f * tan((verticalFov / 2f).toDouble()) * distance / viewportHeight).toFloat()
        val worldPerPixelX = worldPerPixelY * viewportWidth / viewportHeight
        if (!worldPerPixelX.isFinite() || !worldPerPixelY.isFinite()) return

        val moveRight = worldPerPixelX * deltaX
        val moveUp = worldPerPixelY * deltaY
        if (!moveRight.isFinite() || !moveUp.isFinite()) return
        if (right.any { !it.isFinite() } || up.any { !it.isFinite() }) return

        target[0] += right[0] * -moveRight + up[0] * moveUp
        target[1] += right[1] * -moveRight + up[1] * moveUp
        target[2] += right[2] * -moveRight + up[2] * moveUp

        updateViewMatrix()
    }

    fun moveLocal(deltaX: Float, deltaY: Float) {
        val forwardFlat = floatArrayOf(forward[0], 0f, forward[2])
        normalize(forwardFlat)

        val stepSize = (distance * 0.02f).coerceIn(0.001f, 50f)
        val strafe = deltaX * stepSize
        val advance = deltaY * stepSize

        target[0] += right[0] * strafe + forwardFlat[0] * -advance
        target[1] += right[1] * strafe + forwardFlat[1] * -advance
        target[2] += right[2] * strafe + forwardFlat[2] * -advance

        updateViewMatrix()
    }

    fun setPreset(preset: PointCloudRenderer.CameraPreset) {
        when (preset) {
            PointCloudRenderer.CameraPreset.Front -> {
                yaw = 0f
                pitch = 0f
            }
            PointCloudRenderer.CameraPreset.Back -> {
                yaw = Math.toRadians(180.0).toFloat()
                pitch = 0f
            }
            PointCloudRenderer.CameraPreset.Left -> {
                yaw = Math.toRadians(-90.0).toFloat()
                pitch = 0f
            }
            PointCloudRenderer.CameraPreset.Right -> {
                yaw = Math.toRadians(90.0).toFloat()
                pitch = 0f
            }
            PointCloudRenderer.CameraPreset.Top -> {
                yaw = 0f
                pitch = Math.toRadians(-90.0).toFloat()
            }
            PointCloudRenderer.CameraPreset.Bottom -> {
                yaw = 0f
                pitch = Math.toRadians(90.0).toFloat()
            }
            PointCloudRenderer.CameraPreset.Iso -> {
                yaw = Math.toRadians(45.0).toFloat()
                pitch = Math.toRadians(-35.0).toFloat()
            }
            PointCloudRenderer.CameraPreset.Bird -> {
                yaw = Math.toRadians(45.0).toFloat()
                pitch = Math.toRadians(-55.0).toFloat()
            }
        }
        updateViewMatrix()
    }

    private fun length(v: FloatArray): Float = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])

    private fun normalize(v: FloatArray) {
        val len = length(v)
        if (len < 1e-6f || !len.isFinite()) return
        v[0] /= len
        v[1] /= len
        v[2] /= len
    }

    private fun cross(a: FloatArray, b: FloatArray): FloatArray = floatArrayOf(
        a[1] * b[2] - a[2] * b[1],
        a[2] * b[0] - a[0] * b[2],
        a[0] * b[1] - a[1] * b[0],
    )
}
