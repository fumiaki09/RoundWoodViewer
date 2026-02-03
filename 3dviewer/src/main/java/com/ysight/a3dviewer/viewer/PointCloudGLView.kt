package com.ysight.a3dviewer.viewer

import android.content.Context
import android.graphics.Rect
import android.opengl.GLSurfaceView
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.util.AttributeSet
import androidx.core.view.ViewCompat
import com.ysight.a3dviewer.model.PointCloud
import com.ysight.a3dviewer.api.ColorMode
import com.ysight.a3dviewer.viewer.volume.VolumeCalculator
import kotlin.jvm.Volatile

class PointCloudGLView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : GLSurfaceView(context, attrs) {

    private val renderer = PointCloudRenderer()
    private val gestureDetector = GestureDetector(context, GestureListener())
    private val scaleGestureDetector = ScaleGestureDetector(context, ScaleListener())
    @Volatile
    private var currentInteractionMode: PointCloudRenderer.InteractionMode = PointCloudRenderer.InteractionMode.Orbit

    init {
        // OpenGL ES 3.0 を使用
        setEGLContextClientVersion(3)
        setRenderer(renderer)

        // 点群が更新されたタイミングだけ描画したいなら WHEN_DIRTY
        // 常に回転アニメーションしたいなら CONTINUOUSLY に
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun setPointCloud(pointCloud: PointCloud?) {
        android.util.Log.d("PointCloudGLView", "setPointCloud呼び出し: ${pointCloud?.name}, ポイント数=${pointCloud?.points?.size}")
        queueEvent {
            renderer.updatePointCloud(pointCloud)
        }
        requestRender()
    }

    fun setEventListener(listener: PointCloudEventListener?) {
        queueEvent {
            renderer.setEventListener(listener)
        }
    }

    fun setVolumeCalculator(calculator: VolumeCalculator) {
        queueEvent { renderer.setVolumeCalculator(calculator) }
        requestRender()
    }

    fun resetVolumeCalculator() {
        queueEvent { renderer.resetVolumeCalculator() }
        requestRender()
    }

    fun setInteractionMode(mode: PointCloudRenderer.InteractionMode) {
        currentInteractionMode = mode
        queueEvent { renderer.setInteractionMode(mode) }
        requestRender()
    }

    fun finishMeasurementMode() {
        currentInteractionMode = PointCloudRenderer.InteractionMode.Orbit
        queueEvent { renderer.finishMeasurementMode() }
        requestRender()
    }

    fun computeVolume() {
        queueEvent { renderer.computeVolumeForCurrentSelection() }
        requestRender()
    }

    fun computeVolume(onComplete: (() -> Unit)? = null) {
        queueEvent {
            renderer.computeVolumeForCurrentSelection()
            onComplete?.let { post(it) }
        }
        requestRender()
    }

    fun setShowExtractedRegionOnly(show: Boolean) {
        queueEvent { renderer.setShowExtractedRegionOnly(show) }
        requestRender()
    }

    fun setExtractedRegionColors(
        fillR: Float,
        fillG: Float,
        fillB: Float,
        fillA: Float,
        cutR: Float,
        cutG: Float,
        cutB: Float,
        cutA: Float
    ) {
        queueEvent {
            renderer.setExtractedRegionColors(fillR, fillG, fillB, fillA, cutR, cutG, cutB, cutA)
        }
        requestRender()
    }

    fun setExtractedColorMode(mode: ColorMode?) {
        queueEvent { renderer.setExtractedColorMode(mode) }
        requestRender()
    }

    fun setVolumeBoxOffset(offsetX: Float, offsetY: Float, offsetZ: Float) {
        queueEvent { renderer.setVolumeBoxOffset(offsetX, offsetY, offsetZ) }
        requestRender()
    }

    fun setVolumeYawDegrees(yaw: Float) {
        queueEvent { renderer.setVolumeYawDegrees(yaw) }
        requestRender()
    }

    fun setVolumeWidthScale(scale: Float) {
        queueEvent { renderer.setVolumeWidthScale(scale) }
        requestRender()
    }

    fun setVolumeSizeScale(scaleX: Float, scaleY: Float) {
        queueEvent { renderer.setVolumeSizeScale(scaleX, scaleY) }
        requestRender()
    }

    fun setVolumeDimensions(width: Float, depth: Float, height: Float) {
        queueEvent { renderer.setVolumeDimensions(width, depth, height) }
        requestRender()
    }

    fun setVolumeRotation(degX: Float, degY: Float, degZ: Float) {
        queueEvent { renderer.setVolumeRotation(degX, degY, degZ) }
        requestRender()
    }

    fun offsetGround(delta: Float) {
        queueEvent { renderer.offsetGround(delta) }
        requestRender()
    }

    fun resetGroundOffset() {
        queueEvent { renderer.resetGroundOffset() }
        requestRender()
    }

    fun undoLastAreaPoint() {
        queueEvent { renderer.undoLastAreaPoint() }
        requestRender()
    }

    fun undoLastVolumePoint() {
        queueEvent { renderer.undoLastVolumePoint() }
        requestRender()
    }

    fun rotateCamera(deltaYawDeg: Float, deltaPitchDeg: Float) {
        queueEvent { renderer.rotateCamera(deltaYawDeg, deltaPitchDeg) }
        requestRender()
    }

    fun moveCameraLocal(deltaX: Float, deltaY: Float) {
        queueEvent { renderer.moveCameraLocal(deltaX, deltaY) }
        requestRender()
    }

    fun focusCameraOnVolumeBox(adjustDistance: Boolean = true) {
        queueEvent { renderer.focusCameraOnVolumeBox(adjustDistance) }
        requestRender()
    }

    fun resetMeasurements() {
        queueEvent { renderer.resetMeasurements() }
        requestRender()
    }

    fun setCameraPreset(preset: PointCloudRenderer.CameraPreset) {
        queueEvent { renderer.setCameraPreset(preset) }
        requestRender()
    }

    fun setColorMode(colorMode: ColorMode) {
        queueEvent { renderer.setColorMode(colorMode) }
        requestRender()
    }

    fun setUseRightHanded(isRightHanded: Boolean) {
        queueEvent { renderer.setUseRightHanded(isRightHanded) }
        requestRender()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        ViewCompat.setSystemGestureExclusionRects(this, listOf(Rect(0, 0, w, h)))
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // ★ 親(ViewGroup / ComposeView)に「このタッチは横取りするな」と通知
        if (event.pointerCount >= 2) {
            parent?.requestDisallowInterceptTouchEvent(true)
        }

        if (event.action == MotionEvent.ACTION_DOWN) {
            queueEvent { renderer.onTouchDown(event.x, event.y, width, height) }
        }

        var handled = scaleGestureDetector.onTouchEvent(event)
        handled = gestureDetector.onTouchEvent(event) || handled

        if (event.action == MotionEvent.ACTION_UP || event.action == MotionEvent.ACTION_CANCEL) {
            queueEvent { renderer.endDrag() }
        }

        // ここは「自分で処理したら true を返しておく」
        return handled || super.onTouchEvent(event)
    }

    private inner class GestureListener : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true

        override fun onScroll(
            e1: MotionEvent?,
            e2: MotionEvent,
            distanceX: Float,
            distanceY: Float
        ): Boolean {
            if (scaleGestureDetector.isInProgress) return false

            // ★ 2本指スクロール時は確実に親に禁止を出す
            if (e2.pointerCount >= 2) {
                parent?.requestDisallowInterceptTouchEvent(true)
            }

            // 異常値ガード
            if (!distanceX.isFinite() || !distanceY.isFinite()) return true
            if (kotlin.math.abs(distanceX) > 200 || kotlin.math.abs(distanceY) > 200) return true

            if (renderer.isDragging()) {
                queueEvent { renderer.onDrag(e2.x, e2.y, width, height) }
                requestRender()
                return true
            }

            if (e2.pointerCount >= 2) {
                // 2本指スワイプの方向と平行移動方向を一致させるため、X/Y を反転して渡す
                queueEvent { renderer.panCamera(-distanceX, -distanceY) }
                requestRender()
                return true
            }

            val (deltaYaw, deltaPitch) = calculateArcballDeltas(distanceX, distanceY)
            var handled = false
            if (deltaYaw != 0f || deltaPitch != 0f) {
                queueEvent { renderer.rotateCamera(deltaYaw, deltaPitch) }
                handled = true
            }
            if (handled) {
                requestRender()
            }
            return true
        }

        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            parent?.requestDisallowInterceptTouchEvent(true)
            queueEvent {
                renderer.onTap(e.x, e.y, width, height)
            }
            requestRender()
            return true
        }
    }

    private inner class ScaleListener : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val scale = detector.scaleFactor
            queueEvent { renderer.zoomCamera(scale) }
            requestRender()
            return true
        }
    }

    private fun calculateArcballDeltas(distanceX: Float, distanceY: Float): Pair<Float, Float> {
        val absX = kotlin.math.abs(distanceX)
        val absY = kotlin.math.abs(distanceY)
        if (absX < MIN_DRAG_THRESHOLD && absY < MIN_DRAG_THRESHOLD) return 0f to 0f

        // 左右スワイプ方向と回転方向を一致させる
        val yawDelta = distanceX * ROTATE_SENSITIVITY
        val pitchDelta = -distanceY * ROTATE_SENSITIVITY

        return when {
            absX > absY * AXIS_DOMINANCE_RATIO -> yawDelta to 0f
            absY > absX * AXIS_DOMINANCE_RATIO -> 0f to pitchDelta
            else -> yawDelta to pitchDelta
        }
    }

    companion object {
        private const val ROTATE_SENSITIVITY = 0.5f
        private const val MIN_DRAG_THRESHOLD = 0.25f
        private const val AXIS_DOMINANCE_RATIO = 1.3f
    }
}
