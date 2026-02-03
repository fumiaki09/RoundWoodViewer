package com.ysight.a3dviewer.viewer

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.Handler
import android.os.Looper
import com.ysight.a3dviewer.api.ColorMode
import com.ysight.a3dviewer.data.PointXYZIC
import com.ysight.a3dviewer.model.PointCloud
import com.ysight.a3dviewer.viewer.camera.CameraController
import com.ysight.a3dviewer.viewer.gl.GlProgram
import com.ysight.a3dviewer.viewer.render.OverlayRenderer
import com.ysight.a3dviewer.viewer.render.VolumeRenderState
import com.ysight.a3dviewer.viewer.render.VolumeRenderer
import com.ysight.a3dviewer.viewer.volume.FreeformVolumeCalculator
import com.ysight.a3dviewer.viewer.volume.VolumeCalculator
import com.ysight.a3dviewer.viewer.volume.VolumeComputationRequest
import com.ysight.a3dviewer.viewer.volume.VolumeComputationResult
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class PointCloudRenderer : GLSurfaceView.Renderer {

    enum class InteractionMode { Orbit, MeasureDistance, MeasureArea, MeasureVolume }

    enum class CameraPreset { Top, Bottom, Front, Back, Left, Right, Iso, Bird }

    // OpenGL リソース
    private var programId: Int = 0
    private var lineProgramId: Int = 0
    private var vboId: Int = 0
    private var overlayVboId: Int = 0
    private var pointCount: Int = 0
    private var drawFrameCount = 0 // デバッグ用

    // 行列
    private val projectionMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val inverseMvpMatrix = FloatArray(16)

    private val camera = CameraController()
    private val viewMatrix: FloatArray
        get() = camera.viewMatrix
    private var viewWidth = 1
    private var viewHeight = 1

    // 選択管理
    private val distancePoints = mutableListOf<PointXYZIC>()
    private val areaPoints = mutableListOf<PointXYZIC>()
    private val volumePoints = mutableListOf<PointXYZIC>()
    private var volumeBox: VolumeBox? = null
    private var baseVolumeBox: VolumeBox? = null
    private var volumeTranslation = floatArrayOf(0f, 0f, 0f)
    private var volumeRotationDegrees = floatArrayOf(0f, 0f, 0f)
    private var volumeWidthScaleX = 1f
    private var volumeWidthScaleY = 1f
    private var volumeLengthX = 1f
    private var volumeLengthY = 1f
    private var volumeLengthZ = 1f
    private var currentPointCloud: PointCloud? = null
    private var volumeGroundOffset = 0f
    private var lastComputedGroundOffset = 0f
    private var interactionMode: InteractionMode = InteractionMode.Orbit
    private var colorMode: ColorMode = ColorMode.RGB
    private var intensityMin = 0f
    private var intensityMax = 1f
    private var heightMin = 0f
    private var heightMax = 1f
    private var volumeMaxHeight: Float? = null
    private var volumeBaseZ: Float? = null
    private val volumeRenderState = VolumeRenderState()
    private var showExtractedRegionOnly: Boolean = false
    private var extractedColorMode: ColorMode? = null
    private var extractedRegionSourcePoints: List<PointXYZIC> = emptyList()
    private var extractedFillColor = floatArrayOf(1f, 0f, 0f, 0.95f)
    private var extractedCutColor = floatArrayOf(0.1f, 0.35f, 1f, 0.95f)
    private var lastCutVolume: Float? = null
    private var lastFillVolume: Float? = null
    private var lastMeanHeight: Float? = null
    private var lastVolumeResult: VolumeComputationResult? = null
    private var volumeCalculator: VolumeCalculator = FreeformVolumeCalculator
    @Volatile
    private var dragging = false
    private var activeDragIndex: Int? = null
    private var dragMode: InteractionMode? = null
    private var lastVolumeProgressPercent: Int? = null
    private var followVolumeFocus = false

    // イベント
    private val mainHandler = Handler(Looper.getMainLooper())
    private var eventListener: PointCloudEventListener? = null
    private var lastDistance: Float? = null
    private var lastDistanceScreenPos: Pair<Float, Float>? = null
    private var lastArea: Float? = null
    private var lastAreaScreenPos: Pair<Float, Float>? = null
    private var lastVolume: Float? = null
    private var lastVolumeScreenPos: Pair<Float, Float>? = null
    private var volumeProgress: Float? = null
//    private var useRightHanded: Boolean
//        get() = camera.useRightHanded
//        set(value) {
//            camera.useRightHanded = value
//        }

    // ユニフォームの場所
    private var uMvpLocation = -1
    private var uPointSizeLocation = -1
    private var uColorModeLocation = -1
    private var uIntensityRangeLocation = -1
    private var uHeightRangeLocation = -1
    private var uMvpLocationLines = -1

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        android.util.Log.d("PointCloudRenderer", "onSurfaceCreated開始")
        // 背景色
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)

        // シェーダー作成 & program link
        programId = GlProgram.create(VERTEX_SHADER_SRC, FRAGMENT_SHADER_SRC)
        lineProgramId = GlProgram.create(VERTEX_SHADER_SRC, LINE_FRAGMENT_SHADER_SRC)
        android.util.Log.d("PointCloudRenderer", "programId=$programId, lineProgramId=$lineProgramId")

        // ユニフォーム位置取得
        uMvpLocation = GLES30.glGetUniformLocation(programId, "uMvp")
        uPointSizeLocation = GLES30.glGetUniformLocation(programId, "uPointSize")
        uColorModeLocation = GLES30.glGetUniformLocation(programId, "uColorMode")
        uIntensityRangeLocation = GLES30.glGetUniformLocation(programId, "uIntensityRange")
        uHeightRangeLocation = GLES30.glGetUniformLocation(programId, "uHeightRange")
        uMvpLocationLines = GLES30.glGetUniformLocation(lineProgramId, "uMvp")

        // VBO 生成
        val buffers = IntArray(2)
        GLES30.glGenBuffers(2, buffers, 0)
        vboId = buffers[0]
        overlayVboId = buffers[1]
        android.util.Log.d("PointCloudRenderer", "VBO生成完了: vboId=$vboId, overlayVboId=$overlayVboId")
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewWidth = width
        viewHeight = height
        camera.setViewport(width, height)
        GLES30.glViewport(0, 0, width, height)

        // 透視投影行列
        val aspect = width.toFloat() / height.toFloat()
        Matrix.perspectiveM(projectionMatrix, 0, 45f, aspect, 0.1f, 100f)

        updateViewMatrix()
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        val shouldDrawBasePoints = !(showExtractedRegionOnly && volumeRenderState.extractedRegionVertexCount > 0)

        if (drawFrameCount < 3) {
            android.util.Log.d("PointCloudRenderer", "onDrawFrame: pointCount=$pointCount, programId=$programId, vboId=$vboId, shouldDraw=$shouldDrawBasePoints")
            drawFrameCount++
        }

        if (pointCount > 0 && programId != 0 && vboId != 0 && shouldDrawBasePoints) {
            // 行列計算
            Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, viewMatrix, 0)
            Matrix.invertM(inverseMvpMatrix, 0, mvpMatrix, 0)

            // VBO bind
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)

            val stride = POINT_STRIDE_BYTES

            // attribute: aPosition (location = 0)
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)

            // attribute: aIntensity (location = 1)
            GLES30.glEnableVertexAttribArray(1)
            GLES30.glVertexAttribPointer(1, 1, GLES30.GL_FLOAT, false, stride, 3 * 4)

            // attribute: aColor (location = 2)
            GLES30.glEnableVertexAttribArray(2)
            GLES30.glVertexAttribPointer(2, 4, GLES30.GL_FLOAT, false, stride, 4 * 4)

            GLES30.glUseProgram(programId)

            // MVP 行列
            GLES30.glUniformMatrix4fv(uMvpLocation, 1, false, mvpMatrix, 0)
            GLES30.glUniform1i(uColorModeLocation, colorMode.ordinal)
            GLES30.glUniform2f(uIntensityRangeLocation, intensityMin, intensityMax)
            GLES30.glUniform2f(uHeightRangeLocation, heightMin, heightMax)

            // 点のサイズ（ピクセル）
            GLES30.glUniform1f(uPointSizeLocation, 4.0f)

            // 描画
            GLES30.glDrawArrays(GLES30.GL_POINTS, 0, pointCount)
        }


        // オーバーレイ表示は常に見えるよう深度テストを切って描画
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        val selectedPoints = getSelectedPoints()
        if (selectedPoints.isNotEmpty()) {
            drawSelectedPoints(selectedPoints)
        }
        if (distancePoints.size == 2) {
            drawDistanceLine()
        }
        if (areaPoints.size >= 3) {
            drawAreaFill()
        }
        if (volumePoints.size >= 2) {
            drawVolumeTapConnections()
        }
        if (areaPoints.size >= 2) {
            drawAreaOutline()
        }
        if (showExtractedRegionOnly && volumeRenderState.extractedRegionVertexCount > 0) {
            drawExtractedRegion()
        }
        drawGroundPlaneOverlay()
        drawGroundOutlineOverlay()
        drawVolumeSurfaceOverlay()
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)

        // カメラ操作などで距離ラベルが動くよう、毎フレームスクリーン位置を更新
        if (distancePoints.isNotEmpty()) {
            updateDistanceMeasurement()
        }
        if (areaPoints.isNotEmpty()) {
            updateAreaMeasurement()
        }
        if (volumePoints.isNotEmpty()) {
            updateVolumeOverlay()
        }

        // 後片付け
        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glDisableVertexAttribArray(2)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    /**
     * 点群を更新（View から呼ぶ）
     */
    fun updatePointCloud(pointCloud: PointCloud?) {
        android.util.Log.d("PointCloudRenderer", "updatePointCloud開始: ${pointCloud?.name}, ポイント数=${pointCloud?.points?.size}")
        currentPointCloud = pointCloud
        clearMeasurements()
        notifySelectionChanged()
        notifyDistanceChanged()
        notifyAreaChanged()
        notifyVolumeChanged()
        val points = pointCloud?.points ?: emptyList()
        pointCount = points.size
        if (pointCount == 0) {
            android.util.Log.w("PointCloudRenderer", "ポイント数が0です")
            clearMeasurements()
            lastDistance = null
            lastDistanceScreenPos = null
            notifySelectionChanged()
            notifyDistanceChanged()
            notifyAreaChanged()
            notifyVolumeChanged()
            intensityMin = 0f
            intensityMax = 1f
            heightMin = 0f
            heightMax = 1f
            return
        }
        android.util.Log.d("PointCloudRenderer", "バッファ作成開始: ${pointCount}ポイント")

        val buffer = ByteBuffer.allocateDirect(pointCount * POINT_STRIDE_FLOATS * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()

        intensityMin = Float.POSITIVE_INFINITY
        intensityMax = Float.NEGATIVE_INFINITY

        for (p in points) {
            buffer.put(p.x)
            buffer.put(p.y)
            buffer.put(p.z)
            buffer.put(p.intensity)
            buffer.put(p.r)
            buffer.put(p.g)
            buffer.put(p.b)
            buffer.put(p.a)

            if (p.intensity < intensityMin) intensityMin = p.intensity
            if (p.intensity > intensityMax) intensityMax = p.intensity
        }
        buffer.position(0)
        
        // デバッグ：最初の3点を出力
        if (points.size > 0) {
            android.util.Log.d("PointCloudRenderer", "最初の点: x=${points[0].x}, y=${points[0].y}, z=${points[0].z}, intensity=${points[0].intensity}")
        }
        if (points.size > 1) {
            android.util.Log.d("PointCloudRenderer", "2番目の点: x=${points[1].x}, y=${points[1].y}, z=${points[1].z}")
        }

        if (!intensityMin.isFinite() || !intensityMax.isFinite() || intensityMax <= intensityMin) {
            intensityMin = 0f
            intensityMax = 1f
        }

        // VBO に転送
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glBufferData(
            GLES30.GL_ARRAY_BUFFER,
            buffer.capacity() * 4,
            buffer,
            GLES30.GL_STATIC_DRAW
        )
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)

        android.util.Log.d("PointCloudRenderer", "VBOへの転送完了、カメラ更新開始")
        updateCameraForPointCloud(points)
        android.util.Log.d("PointCloudRenderer", "updatePointCloud完了")
    }

    private fun updateCameraForPointCloud(points: List<PointXYZIC>) {
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY

        for (p in points) {
            if (p.x < minX) minX = p.x
            if (p.x > maxX) maxX = p.x
            if (p.y < minY) minY = p.y
            if (p.y > maxY) maxY = p.y
            if (p.z < minZ) minZ = p.z
            if (p.z > maxZ) maxZ = p.z
        }

        val sizeX = maxX - minX
        val sizeY = maxY - minY
        val sizeZ = maxZ - minZ
        val maxSize = maxOf(sizeX, sizeY, sizeZ, 1f)

        heightMin = minZ
        heightMax = maxZ
        if (!heightMin.isFinite() || !heightMax.isFinite() || heightMax <= heightMin) {
            heightMin = 0f
            heightMax = 1f
        }

        val suggestedDistance = maxSize * 1.5f
        val center = floatArrayOf(
            (minX + maxX) / 2f,
            (minY + maxY) / 2f,
            (minZ + maxZ) / 2f
        )
        camera.apply {
            distance = if (!suggestedDistance.isFinite() || suggestedDistance <= 0f) 5f else suggestedDistance
            yaw = Math.toRadians(45.0).toFloat()
            pitch = Math.toRadians(-50.0).toFloat()
            focusOn(center, adjustDistance = false)
        }
        refreshMeasurementsAfterCameraChange()
        android.util.Log.d("PointCloudRenderer", "カメラ更新: 範囲=[${minX}, ${maxX}] x [${minY}, ${maxY}] x [${minZ}, ${maxZ}]")
        android.util.Log.d("PointCloudRenderer", "中心=${center.joinToString()}, distance=$suggestedDistance")
    }

    private fun updateViewMatrix() {
        camera.updateViewMatrix()
        refreshMeasurementsAfterCameraChange()
    }

    private fun refreshMeasurementsAfterCameraChange() {
        if (distancePoints.isNotEmpty()) {
            updateDistanceMeasurement()
        }
        if (areaPoints.isNotEmpty()) {
            updateAreaMeasurement()
        }
    }

    fun rotateCamera(deltaYawDeg: Float, deltaPitchDeg: Float) {
        camera.rotate(deltaYawDeg, deltaPitchDeg)
        refreshMeasurementsAfterCameraChange()
    }

    fun zoomCamera(scaleFactor: Float) {
        camera.zoom(scaleFactor)
        refreshMeasurementsAfterCameraChange()
    }

    fun panCamera(deltaX: Float, deltaY: Float) {
        camera.pan(deltaX, deltaY)
        refreshMeasurementsAfterCameraChange()
    }

    fun moveCameraLocal(deltaX: Float, deltaY: Float) {
        camera.moveLocal(deltaX, deltaY)
        refreshMeasurementsAfterCameraChange()
    }

    fun focusCameraOnVolumeBox(adjustDistance: Boolean = true) {
        val box = volumeBox ?: baseVolumeBox ?: return
        followVolumeFocus = true
        updateCameraTargetToVolume(box, adjustDistance)
    }

    private fun updateCameraTargetToVolume(box: VolumeBox, adjustDistance: Boolean) {
        val maxExtent = box.halfExtents.maxOrNull()?.coerceAtLeast(0.05f)
        camera.focusOn(box.center, maxExtent, adjustDistance)
        refreshMeasurementsAfterCameraChange()
    }

    fun setEventListener(listener: PointCloudEventListener?) {
        eventListener = listener
    }

    fun setVolumeCalculator(calculator: VolumeCalculator) {
        volumeCalculator = calculator
        resetVolumeComputationState()
    }

    fun resetVolumeCalculator() {
        volumeCalculator = FreeformVolumeCalculator
        resetVolumeComputationState()
    }

    fun setInteractionMode(mode: InteractionMode) {
        endDrag()
        if (mode != InteractionMode.MeasureVolume) {
            followVolumeFocus = false
        }
        interactionMode = mode
        when (mode) {
            InteractionMode.Orbit -> {
                // Keep existing measurements visible when returning to orbit mode.
                notifySelectionChanged()
                notifyDistanceChanged(lastDistance, lastDistanceScreenPos)
                notifyAreaChanged(lastArea, lastAreaScreenPos)
                notifyVolumeChanged(lastVolume, lastVolumeScreenPos)
            }
            InteractionMode.MeasureDistance -> {
                clearDistanceMeasurement()
                clearAreaMeasurement()
                clearVolumeMeasurement()
                notifySelectionChanged()
                notifyDistanceChanged()
                notifyAreaChanged()
                notifyVolumeChanged()
            }
            InteractionMode.MeasureArea -> {
                clearAreaMeasurement()
                clearDistanceMeasurement()
                clearVolumeMeasurement()
                notifySelectionChanged()
                notifyDistanceChanged()
                notifyAreaChanged()
                notifyVolumeChanged()
            }
            InteractionMode.MeasureVolume -> {
                clearVolumeMeasurement()
                clearDistanceMeasurement()
                clearAreaMeasurement()
                notifySelectionChanged()
                notifyDistanceChanged()
                notifyAreaChanged()
                notifyVolumeChanged()
            }
        }
    }

    fun finishMeasurementMode() {
        endDrag()
        followVolumeFocus = false
        when (interactionMode) {
            InteractionMode.MeasureDistance -> clearDistanceMeasurement()
            InteractionMode.MeasureArea -> clearAreaMeasurement()
            InteractionMode.MeasureVolume -> clearVolumeMeasurement()
            InteractionMode.Orbit -> {}
        }
        interactionMode = InteractionMode.Orbit
        notifySelectionChanged()
        notifyDistanceChanged(lastDistance, lastDistanceScreenPos)
        notifyAreaChanged(lastArea, lastAreaScreenPos)
        notifyVolumeChanged(lastVolume, lastVolumeScreenPos)
    }

    fun setColorMode(mode: ColorMode) {
        colorMode = mode
    }

    fun setUseRightHanded(isRightHanded: Boolean) {
        camera.useRightHanded = isRightHanded
        updateViewMatrix()
    }

    fun setShowExtractedRegionOnly(show: Boolean) {
        showExtractedRegionOnly = show
    }

    fun setExtractedColorMode(mode: ColorMode?) {
        extractedColorMode = mode
        rebuildExtractedRegionVertices()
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
        extractedFillColor = floatArrayOf(fillR, fillG, fillB, fillA)
        extractedCutColor = floatArrayOf(cutR, cutG, cutB, cutA)
        rebuildExtractedRegionVertices()
    }

    fun setCameraPreset(preset: CameraPreset) {
        camera.setPreset(preset)
        refreshMeasurementsAfterCameraChange()
    }

    fun onTap(x: Float, y: Float, viewWidth: Int, viewHeight: Int) {
        if (interactionMode == InteractionMode.Orbit) {
            return
        }

        val closestPoint = selectClosestPoint(x, y, viewWidth, viewHeight) ?: return

        when (interactionMode) {
            InteractionMode.MeasureDistance -> handleDistanceSelection(closestPoint)
            InteractionMode.MeasureArea -> handleAreaSelection(closestPoint)
            InteractionMode.MeasureVolume -> handleVolumeSelection(closestPoint)
            InteractionMode.Orbit -> return
            else -> {}
        }
    }

    private fun selectClosestPoint(
        x: Float,
        y: Float,
        viewWidth: Int,
        viewHeight: Int
    ): PointXYZIC? {
        val points = currentPointCloud?.points ?: return null
        if (points.isEmpty()) return null

        Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, viewMatrix, 0)
        Matrix.invertM(inverseMvpMatrix, 0, mvpMatrix, 0)

        val ndcX = (2f * x / viewWidth) - 1f
        val ndcY = 1f - (2f * y / viewHeight)

        val nearPoint = floatArrayOf(ndcX, ndcY, -1f, 1f)
        val farPoint = floatArrayOf(ndcX, ndcY, 1f, 1f)

        val worldNear = FloatArray(4)
        val worldFar = FloatArray(4)
        Matrix.multiplyMV(worldNear, 0, inverseMvpMatrix, 0, nearPoint, 0)
        Matrix.multiplyMV(worldFar, 0, inverseMvpMatrix, 0, farPoint, 0)
        for (arr in arrayOf(worldNear, worldFar)) {
            if (arr[3] != 0f) {
                arr[0] /= arr[3]
                arr[1] /= arr[3]
                arr[2] /= arr[3]
            }
        }

        val rayOrigin = floatArrayOf(worldNear[0], worldNear[1], worldNear[2])
        val rayDir = floatArrayOf(
            worldFar[0] - worldNear[0],
            worldFar[1] - worldNear[1],
            worldFar[2] - worldNear[2]
        )
        normalize(rayDir)

        var minDistance = Float.MAX_VALUE
        var closestPoint: PointXYZIC? = null
        for (p in points) {
            val dist = distancePointToRay(p, rayOrigin, rayDir)
            if (dist < minDistance) {
                minDistance = dist
                closestPoint = p
            }
        }

        if (closestPoint != null && minDistance <= PICK_THRESHOLD) {
            return closestPoint
        }
        return null
    }

    fun onTouchDown(x: Float, y: Float, viewWidth: Int, viewHeight: Int) {
        if (interactionMode != InteractionMode.MeasureArea &&
            interactionMode != InteractionMode.MeasureVolume
        ) return
        if (interactionMode == InteractionMode.MeasureVolume) {
            activeDragIndex = null
            dragging = false
            dragMode = null
            return
        }
        Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, viewMatrix, 0)
        val list = when (interactionMode) {
            InteractionMode.MeasureArea -> areaPoints
            InteractionMode.MeasureVolume -> volumePoints
            else -> emptyList()
        }
        var closestIndex: Int? = null
        var closestDist = Float.MAX_VALUE
        for (i in list.indices) {
            val p = list[i]
            val clip = floatArrayOf(p.x, p.y, p.z, 1f)
            Matrix.multiplyMV(clip, 0, mvpMatrix, 0, clip, 0)
            if (clip[3] == 0f) continue
            val ndcX = clip[0] / clip[3]
            val ndcY = clip[1] / clip[3]
            val screenX = (ndcX + 1f) * 0.5f
            val screenY = (1f - ndcY) * 0.5f
            val dx = screenX - x / viewWidth
            val dy = screenY - y / viewHeight
            val dist = sqrt(dx * dx + dy * dy)
            if (dist < closestDist) {
                closestDist = dist
                closestIndex = i
            }
        }
        if (closestIndex != null && closestDist < DRAG_HIT_THRESHOLD) {
            activeDragIndex = closestIndex
            dragMode = interactionMode
            dragging = true
        }
    }

    fun onDrag(x: Float, y: Float, viewWidth: Int, viewHeight: Int) {
        if (!dragging || activeDragIndex == null) return
        if (dragMode != interactionMode) {
            endDrag()
            return
        }
        val points = currentPointCloud?.points ?: return
        if (points.isEmpty()) return

        Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, viewMatrix, 0)
        Matrix.invertM(inverseMvpMatrix, 0, mvpMatrix, 0)

        val ndcX = (2f * x / viewWidth) - 1f
        val ndcY = 1f - (2f * y / viewHeight)
        val nearPoint = floatArrayOf(ndcX, ndcY, -1f, 1f)
        val farPoint = floatArrayOf(ndcX, ndcY, 1f, 1f)
        val worldNear = FloatArray(4)
        val worldFar = FloatArray(4)
        Matrix.multiplyMV(worldNear, 0, inverseMvpMatrix, 0, nearPoint, 0)
        Matrix.multiplyMV(worldFar, 0, inverseMvpMatrix, 0, farPoint, 0)
        for (arr in arrayOf(worldNear, worldFar)) {
            if (arr[3] != 0f) {
                arr[0] /= arr[3]
                arr[1] /= arr[3]
                arr[2] /= arr[3]
            }
        }

        val rayOrigin = floatArrayOf(worldNear[0], worldNear[1], worldNear[2])
        val rayDir = floatArrayOf(
            worldFar[0] - worldNear[0],
            worldFar[1] - worldNear[1],
            worldFar[2] - worldNear[2]
        )
        normalize(rayDir)

        var minDistance = Float.MAX_VALUE
        var closestPoint: PointXYZIC? = null
        for (p in points) {
            val dist = distancePointToRay(p, rayOrigin, rayDir)
            if (dist < minDistance) {
                minDistance = dist
                closestPoint = p
            }
        }
        if (closestPoint != null && minDistance <= PICK_THRESHOLD) {
            val index = activeDragIndex ?: return
            when (dragMode) {
                InteractionMode.MeasureArea -> {
                    areaPoints[index] = closestPoint
                    updateAreaMeasurement()
                    notifySelectionChanged()
                }
                InteractionMode.MeasureVolume -> {
                    volumePoints[index] = closestPoint
                    volumeBaseZ = volumePoints.minOfOrNull { it.z }
                    val base = volumeBaseZ
                    if (base != null && (volumeMaxHeight == null || volumeMaxHeight!! <= base)) {
                        volumeMaxHeight = base + 0.5f
                    }
                    updateVolumeBoxFromFootprint()
                    volumeRenderState.volumeSurfaceVertices = floatArrayOf()
                    volumeRenderState.volumeSurfaceVertexCount = 0
                    lastVolume = null
                    updateVolumeOverlay(forceNotify = true)
                    notifySelectionChanged()
                }
                else -> {}
            }
        }
    }

    fun endDrag() {
        dragging = false
        activeDragIndex = null
        dragMode = null
    }

    fun isDragging(): Boolean = dragging

    fun setVolumeBoxOffset(offsetX: Float, offsetY: Float, offsetZ: Float) {
        // no-op for compatibility; X/Y offsets are ignored
    }

    fun setVolumeYawDegrees(yaw: Float) {
        setVolumeRotation(volumeRotationDegrees[0], volumeRotationDegrees[1], yaw)
    }

    fun setVolumeWidthScale(scale: Float) {
        setVolumeDimensions(scale, scale, volumeLengthZ)
    }

    fun setVolumeSizeScale(scaleX: Float, scaleY: Float) {
        setVolumeDimensions(scaleX, scaleY, volumeLengthZ)
    }

    fun offsetGround(delta: Float) {
        if (!delta.isFinite()) return
        volumeGroundOffset += delta
        if (volumeGroundOffset.isNaN()) volumeGroundOffset = 0f
        rebuildGroundPlanePreview()
    }

    fun resetGroundOffset() {
        volumeGroundOffset = 0f
        rebuildGroundPlanePreview()
    }

    fun setVolumeDimensions(width: Float, depth: Float, height: Float) {
        volumeLengthZ = height.coerceAtLeast(MIN_VOLUME_DIMENSION)
        volumeMaxHeight = volumeBaseZ?.plus(volumeLengthZ)
        updateVolumeBoxFromFootprint()
        updateVolumeOverlay(forceNotify = true)
    }

    fun setVolumeRotation(degX: Float, degY: Float, degZ: Float) {
        // no-op for compatibility
    }

    private fun applyVolumeTransform() {
        val baseBox = baseVolumeBox ?: return
        val rotation = multiplyMat3(
            baseBox.rotation,
            eulerRotation(volumeRotationDegrees[0], volumeRotationDegrees[1], volumeRotationDegrees[2])
        )
        val center = floatArrayOf(
            baseBox.center[0] + volumeTranslation[0],
            baseBox.center[1] + volumeTranslation[1],
            baseBox.center[2] + volumeTranslation[2] * WORLD_UP[2],
        )
        val halfExtents = floatArrayOf(
            (volumeLengthX / 2f).coerceAtLeast(MIN_VOLUME_HALF_EXTENT),
            (volumeLengthY / 2f).coerceAtLeast(MIN_VOLUME_HALF_EXTENT),
            (volumeLengthZ / 2f).coerceAtLeast(MIN_VOLUME_HALF_EXTENT)
        )
        if (!halfExtents.all { it.isFinite() } || !center.all { it.isFinite() }) return
        volumeBox = VolumeBox(center, halfExtents, rotation)
        volumeBaseZ = center[2] - halfExtents[2]
        volumeMaxHeight = center[2] + halfExtents[2]
        if (followVolumeFocus) {
            updateCameraTargetToVolume(volumeBox!!, adjustDistance = false)
        }
        updateVolumeOverlay(forceNotify = true)
        notifyVolumeBoxChanged()
    }

    fun resetMeasurements() {
        endDrag()
        clearMeasurements()
        notifySelectionChanged()
        notifyDistanceChanged()
        notifyAreaChanged()
        notifyVolumeChanged()
    }

    private fun getVolumeHeightOrNull(): Float? {
        val base = volumeBaseZ ?: return null
        val top = volumeMaxHeight ?: return null
        val height = top - base
        return if (height > 0f && height.isFinite()) height else null
    }

    private fun handleDistanceSelection(point: PointXYZIC) {
        if (distancePoints.size >= 2) {
            distancePoints.removeAt(0)
        }
        distancePoints.add(point)
        updateDistanceMeasurement()
        notifySelectionChanged()
    }

    private fun handleAreaSelection(point: PointXYZIC) {
        areaPoints.add(point)
        updateAreaMeasurement()
        notifySelectionChanged()
    }

    fun undoLastAreaPoint() {
        if (areaPoints.isNotEmpty()) {
            areaPoints.removeAt(areaPoints.lastIndex)
            updateAreaMeasurement()
            notifySelectionChanged()
        }
    }

    private fun handleVolumeSelection(point: PointXYZIC) {
        volumePoints.add(point)
        volumeBaseZ = volumePoints.minOfOrNull { it.z }
        volumeMaxHeight = volumeBaseZ?.plus(volumeLengthZ)
        volumeRenderState.volumeSurfaceVertices = floatArrayOf()
        volumeRenderState.volumeSurfaceVertexCount = 0
        lastVolume = null
        lastVolumeScreenPos = null
        lastVolumeResult = null
        lastComputedGroundOffset = 0f
        volumeRenderState.groundPlaneVertices = floatArrayOf()
        volumeRenderState.groundPlaneVertexCount = 0
        volumeRenderState.groundOutlineVertices = floatArrayOf()
        volumeRenderState.groundOutlineVertexCount = 0
        volumeRenderState.extractedRegionVertices = floatArrayOf()
        volumeRenderState.extractedRegionVertexCount = 0
        extractedRegionSourcePoints = emptyList()
        notifyVolumeChanged(null, null)
        updateVolumeBoxFromFootprint()
        updateVolumeOverlay(forceNotify = true)
        rebuildGroundPlanePreview()
        notifySelectionChanged()
    }

    fun undoLastVolumePoint() {
        if (volumePoints.isNotEmpty()) {
            volumePoints.removeAt(volumePoints.lastIndex)
            volumeBaseZ = volumePoints.minOfOrNull { it.z }
            volumeMaxHeight = volumeBaseZ?.plus(volumeLengthZ)
            volumeRenderState.volumeSurfaceVertices = floatArrayOf()
            volumeRenderState.volumeSurfaceVertexCount = 0
            lastVolume = null
            lastVolumeScreenPos = null
            lastVolumeResult = null
            lastComputedGroundOffset = 0f
            volumeRenderState.groundPlaneVertices = floatArrayOf()
            volumeRenderState.groundPlaneVertexCount = 0
            volumeRenderState.groundOutlineVertices = floatArrayOf()
            volumeRenderState.groundOutlineVertexCount = 0
            volumeRenderState.extractedRegionVertices = floatArrayOf()
            volumeRenderState.extractedRegionVertexCount = 0
            extractedRegionSourcePoints = emptyList()
            notifyVolumeChanged(null, null)
            updateVolumeBoxFromFootprint()
            updateVolumeOverlay(forceNotify = true)
            rebuildGroundPlanePreview()
            notifySelectionChanged()
        }
    }

    private fun updateVolumeBoxFromFootprint() {
        val baseZ = volumeBaseZ
        if (volumePoints.size < 3 || baseZ == null) {
            baseVolumeBox = null
            volumeBox = null
            volumeMaxHeight = baseZ?.plus(volumeLengthZ)
            notifyVolumeBoxChanged()
            return
        }
        val polygon2D = volumePoints.map { it.x to it.y }
        val minX = polygon2D.minOf { it.first }
        val maxX = polygon2D.maxOf { it.first }
        val minY = polygon2D.minOf { it.second }
        val maxY = polygon2D.maxOf { it.second }
        val height = volumeLengthZ.coerceAtLeast(MIN_VOLUME_DIMENSION)

        val centroid = computeCentroid2D(polygon2D)
            ?: floatArrayOf((minX + maxX) / 2f, (minY + maxY) / 2f)
        volumeLengthX = (maxX - minX).coerceAtLeast(MIN_VOLUME_DIMENSION)
        volumeLengthY = (maxY - minY).coerceAtLeast(MIN_VOLUME_DIMENSION)

        val center = floatArrayOf(
            centroid[0],
            centroid[1],
            baseZ + height / 2f
        )
        val halfExtents = floatArrayOf(
            (volumeLengthX / 2f).coerceAtLeast(MIN_VOLUME_HALF_EXTENT),
            (volumeLengthY / 2f).coerceAtLeast(MIN_VOLUME_HALF_EXTENT),
            (height / 2f).coerceAtLeast(MIN_VOLUME_HALF_EXTENT)
        )
        val rotation = floatArrayOf(
            1f, 0f, 0f,
            0f, 1f, 0f,
            0f, 0f, 1f
        )
        baseVolumeBox = VolumeBox(center, halfExtents, rotation)
        volumeBox = baseVolumeBox
        volumeLengthZ = height
        volumeMaxHeight = baseZ + height
        notifyVolumeBoxChanged()
    }

    private fun updateDistanceMeasurement() {
        Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, viewMatrix, 0)
        val distance = if (distancePoints.size == 2) {
            val p0 = distancePoints[0]
            val p1 = distancePoints[1]
            val dx = p0.x - p1.x
            val dy = p0.y - p1.y
            val dz = p0.z - p1.z
            sqrt(dx * dx + dy * dy + dz * dz)
        } else {
            null
        }

        val midpoint = if (distancePoints.size == 2) {
            val p0 = distancePoints[0]
            val p1 = distancePoints[1]
            floatArrayOf(
                (p0.x + p1.x) / 2f,
                (p0.y + p1.y) / 2f,
                (p0.z + p1.z) / 2f,
                1f
            )
        } else null

        var screenPos: Pair<Float, Float>? = null
        if (midpoint != null) {
            val clip = FloatArray(4)
            Matrix.multiplyMV(clip, 0, mvpMatrix, 0, midpoint, 0)
            if (clip[3] != 0f) {
                val ndcX = clip[0] / clip[3]
                val ndcY = clip[1] / clip[3]
                val screenX = (ndcX + 1f) * 0.5f
                val screenY = (1f - ndcY) * 0.5f
                screenPos = Pair(screenX, screenY)
            }
        }

        if (distance != lastDistance || screenPos != lastDistanceScreenPos) {
            lastDistance = distance
            lastDistanceScreenPos = screenPos
            notifyDistanceChanged(distance, screenPos)
        }
    }

    private fun updateAreaMeasurement() {
        Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, viewMatrix, 0)
        val area = computePolygonArea3D(areaPoints)

        val centroid = if (areaPoints.isNotEmpty()) {
            val count = areaPoints.size
            val sum = areaPoints.fold(floatArrayOf(0f, 0f, 0f)) { acc, p ->
                acc[0] += p.x
                acc[1] += p.y
                acc[2] += p.z
                acc
            }
            floatArrayOf(sum[0] / count, sum[1] / count, sum[2] / count, 1f)
        } else null

        var screenPos: Pair<Float, Float>? = null
        if (centroid != null) {
            val clip = FloatArray(4)
            Matrix.multiplyMV(clip, 0, mvpMatrix, 0, centroid, 0)
            if (clip[3] != 0f) {
                val ndcX = clip[0] / clip[3]
                val ndcY = clip[1] / clip[3]
                val screenX = (ndcX + 1f) * 0.5f
                val screenY = (1f - ndcY) * 0.5f
                screenPos = Pair(screenX, screenY)
            }
        }

        if (area != lastArea || screenPos != lastAreaScreenPos) {
            lastArea = area
            lastAreaScreenPos = screenPos
            notifyAreaChanged(area, screenPos)
        }
    }

    /**
     * 現在の volumePoints を使って体積を計算する
     */
    fun computeVolumeForCurrentSelection() {
        if (volumePoints.size < 3) {
            resetVolumeComputationState()
            return
        }

        updateVolumeBoxFromFootprint()

        val points = currentPointCloud?.points ?: emptyList()
        if (points.isEmpty()) {
            resetVolumeComputationState()
            return
        }
        notifyVolumeProgress(0f)

        notifyVolumeProgress(0.15f)
        val request = VolumeComputationRequest(
            footprint = volumePoints.toList(),
            points = points,
            gridResolution = VOLUME_GRID_RES,
            groundOffset = volumeGroundOffset
        )
        val volumeResult = volumeCalculator.compute(
            request,
        ) { progress ->
            notifyVolumeProgress(progress.coerceIn(0f, 1f))
        }
        if (volumeResult == null) {
            resetVolumeComputationState()
            return
        }

        lastVolumeResult = volumeResult
        lastComputedGroundOffset = volumeGroundOffset
        volumeBaseZ = volumeResult.groundMin
        volumeLengthZ = (volumeResult.topMax - volumeResult.groundMin).coerceAtLeast(MIN_VOLUME_DIMENSION)
        volumeMaxHeight = volumeBaseZ?.plus(volumeLengthZ)
        updateVolumeBoxFromFootprint()

        volumeRenderState.volumeSurfaceVertices = floatArrayOf()
        volumeRenderState.volumeSurfaceVertexCount = 0
        buildGroundPlaneOverlayMesh(volumeResult, baseOffset = lastComputedGroundOffset)
        buildGroundOutlineMesh(volumeResult, baseOffset = lastComputedGroundOffset)
        notifyVolumeProgress(0.85f)
        extractedRegionSourcePoints = volumeResult.insidePoints
        rebuildExtractedRegionVertices()

        lastVolume = volumeResult.volume
        lastCutVolume = volumeResult.cutVolume
        lastFillVolume = volumeResult.fillVolume
        lastMeanHeight = volumeResult.meanHeight
        updateVolumeOverlay(forceNotify = true)
        notifyVolumeDetailChanged(lastCutVolume, lastFillVolume, lastMeanHeight, lastVolumeScreenPos)
        notifyVolumeProgress(1f)
        notifyVolumeProgress(null)
    }

    private fun resetVolumeComputationState() {
        lastVolumeResult = null
        lastVolume = null
        lastVolumeScreenPos = null
        volumeRenderState.volumeSurfaceVertexCount = 0
        volumeRenderState.volumeSurfaceVertices = floatArrayOf()
        volumeRenderState.groundPlaneVertexCount = 0
        volumeRenderState.groundPlaneVertices = floatArrayOf()
        volumeRenderState.extractedRegionVertexCount = 0
        volumeRenderState.extractedRegionVertices = floatArrayOf()
        extractedRegionSourcePoints = emptyList()
        lastCutVolume = null
        lastFillVolume = null
        lastMeanHeight = null
        lastComputedGroundOffset = 0f
        notifyVolumeProgress(null)
        notifyVolumeChanged(null, null)
        notifyVolumeDetailChanged(null, null, null, null)
    }

    private fun buildVolumeSurfaceOverlayMesh(
        result: VolumeComputationResult,
    ) {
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
            if (!topZ.isFinite() || !bottomZ.isFinite()) return
            if (topZ <= bottomZ) return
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

            // 上下面
            addFace(t00, t10, t01, t11, color)
            addFace(b10, b00, b11, b01, color)
            // 側面4枚（-y, +x, +y, -x）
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

        volumeRenderState.volumeSurfaceVertices = vertices.toFloatArray()
        volumeRenderState.volumeSurfaceVertexCount = volumeRenderState.volumeSurfaceVertices.size / POINT_STRIDE_FLOATS
    }

    private fun buildGroundMeshesFromSelection(offsetDelta: Float = 0f): Boolean {
        if (volumePoints.size < 3) {
        volumeRenderState.groundPlaneVertices = floatArrayOf()
        volumeRenderState.groundPlaneVertexCount = 0
        volumeRenderState.groundOutlineVertices = floatArrayOf()
        volumeRenderState.groundOutlineVertexCount = 0
        return false
    }
        val fillColor = floatArrayOf(0f, 0.8f, 0.25f, 0.45f)
        val outlineColor = floatArrayOf(0f, 0.8f, 0.2f, 0.9f)
        val vertices = mutableListOf<Float>()
        val anchor = volumePoints.first()
        for (i in 1 until volumePoints.size - 1) {
            val p1 = volumePoints[i]
            val p2 = volumePoints[i + 1]
            val tri = listOf(anchor, p1, p2)
            for (p in tri) {
                vertices.add(p.x)
                vertices.add(p.y)
                vertices.add(p.z + offsetDelta)
                vertices.add(0f)
                vertices.add(fillColor[0])
                vertices.add(fillColor[1])
                vertices.add(fillColor[2])
                vertices.add(fillColor[3])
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
        volumeRenderState.groundPlaneVertices = vertices.toFloatArray()
        volumeRenderState.groundPlaneVertexCount = volumeRenderState.groundPlaneVertices.size / POINT_STRIDE_FLOATS
        volumeRenderState.groundOutlineVertices = outline
        volumeRenderState.groundOutlineVertexCount = volumePoints.size
        return true
    }

    private fun buildGroundPlaneOverlayMesh(
        result: VolumeComputationResult,
        baseOffset: Float = 0f,
    ) {
        if (buildGroundMeshesFromSelection(volumeGroundOffset)) return
        val vertices = mutableListOf<Float>()
        val halfX = result.cellSizeX * 0.5f
        val halfY = result.cellSizeY * 0.5f
        val color = floatArrayOf(0f, 0.8f, 0.25f, 0.45f)
        val offsetDelta = volumeGroundOffset - baseOffset

        for (gx in result.cellInside.indices) {
            for (gy in result.cellInside[gx].indices) {
                if (!result.cellInside[gx][gy]) continue
                val groundZ = result.groundGrid[gx][gy] + offsetDelta
                if (!groundZ.isFinite()) continue
                val cx = result.originX + (gx + 0.5f) * result.cellSizeX
                val cy = result.originY + (gy + 0.5f) * result.cellSizeY
                val x0 = cx - halfX
                val x1 = cx + halfX
                val y0 = cy - halfY
                val y1 = cy + halfY
                val corners = listOf(
                    floatArrayOf(x0, y0, groundZ),
                    floatArrayOf(x1, y0, groundZ),
                    floatArrayOf(x0, y1, groundZ),
                    floatArrayOf(x1, y1, groundZ)
                )
                val triangles = listOf(
                    listOf(corners[0], corners[1], corners[2]),
                    listOf(corners[1], corners[3], corners[2])
                )
                for (tri in triangles) {
                    for (c in tri) {
                        vertices.add(c[0])
                        vertices.add(c[1])
                        vertices.add(c[2])
                        vertices.add(0f)
                        vertices.add(color[0])
                        vertices.add(color[1])
                        vertices.add(color[2])
                        vertices.add(color[3])
                    }
                }
            }
        }
        volumeRenderState.groundPlaneVertices = vertices.toFloatArray()
        volumeRenderState.groundPlaneVertexCount = volumeRenderState.groundPlaneVertices.size / POINT_STRIDE_FLOATS
    }

    private fun rebuildGroundPlanePreview() {
        if (buildGroundMeshesFromSelection(volumeGroundOffset)) return
        volumeRenderState.groundPlaneVertices = floatArrayOf()
        volumeRenderState.groundPlaneVertexCount = 0
        volumeRenderState.groundOutlineVertices = floatArrayOf()
        volumeRenderState.groundOutlineVertexCount = 0
    }

    private fun buildGroundOutlineMesh(
        result: VolumeComputationResult,
        baseOffset: Float = 0f,
    ) {
        if (buildGroundMeshesFromSelection(volumeGroundOffset)) return
        val footprint = result.footprint2d
        if (footprint.size < 2) {
            volumeRenderState.groundOutlineVertices = floatArrayOf()
            volumeRenderState.groundOutlineVertexCount = 0
            return
        }
        val vertices = FloatArray(footprint.size * POINT_STRIDE_FLOATS)
        val color = floatArrayOf(0f, 0.8f, 0.2f, 0.9f)
        for (i in footprint.indices) {
            val (x, y) = footprint[i]
            val base = i * POINT_STRIDE_FLOATS
            val gridX = (((x - result.originX) / result.cellSizeX).toInt())
                .coerceIn(0, result.groundGrid.size - 1)
            val gridY = (((y - result.originY) / result.cellSizeY).toInt())
                .coerceIn(0, result.groundGrid[0].size - 1)
            val gridHeight = result.groundGrid[gridX][gridY]
            val adjusted = if (gridHeight.isFinite()) {
                gridHeight - baseOffset + volumeGroundOffset
            } else {
                groundHeightAt(x, y, result) - baseOffset + volumeGroundOffset
            }
            val z = adjusted
            vertices[base] = x
            vertices[base + 1] = y
            vertices[base + 2] = z
            vertices[base + 3] = 0f
            vertices[base + 4] = color[0]
            vertices[base + 5] = color[1]
            vertices[base + 6] = color[2]
            vertices[base + 7] = color[3]
        }
        volumeRenderState.groundOutlineVertices = vertices
        volumeRenderState.groundOutlineVertexCount = footprint.size
    }

    private fun rebuildExtractedRegionVertices() {
        val points = extractedRegionSourcePoints
        val result = lastVolumeResult
        if (points.isEmpty() || result == null) {
            volumeRenderState.extractedRegionVertices = floatArrayOf()
            volumeRenderState.extractedRegionVertexCount = 0
            return
        }
        val vertexList = FloatArray(points.size * POINT_STRIDE_FLOATS)
        for (i in points.indices) {
            val p = points[i]
            val base = i * POINT_STRIDE_FLOATS
            val ground = groundHeightAt(p.x, p.y, result)
            val diff = p.z - ground
            val isFill = diff >= 0f
            vertexList[base] = p.x
            vertexList[base + 1] = p.y
            vertexList[base + 2] = p.z
            vertexList[base + 3] = p.intensity

            val useCustomColor = extractedColorMode == null
            val (r, g, b, a) = when {
                useCustomColor && isFill -> extractedFillColor
                useCustomColor && !isFill -> extractedCutColor
                else -> floatArrayOf(p.r, p.g, p.b, p.a)
            }
            vertexList[base + 4] = r
            vertexList[base + 5] = g
            vertexList[base + 6] = b
            vertexList[base + 7] = if (useCustomColor) a else 1f
        }
        volumeRenderState.extractedRegionVertices = vertexList
        volumeRenderState.extractedRegionVertexCount = points.size
    }

    private fun groundHeightAt(x: Float, y: Float, result: VolumeComputationResult): Float {
        result.groundPlane?.let { plane ->
            val planeHeight = plane.heightAt(x, y)
            if (planeHeight.isFinite()) {
                return planeHeight
            }
        }
        if (result.groundGrid.isEmpty() || result.groundGrid[0].isEmpty()) {
            return result.groundMin
        }
        if (result.cellSizeX <= 0f || result.cellSizeY <= 0f) {
            return result.groundMin
        }
        val gx = (((x - result.originX) / result.cellSizeX).toInt())
            .coerceIn(0, result.groundGrid.size - 1)
        val gy = (((y - result.originY) / result.cellSizeY).toInt())
            .coerceIn(0, result.groundGrid[0].size - 1)
        val gridHeight = result.groundGrid[gx][gy]
        return if (gridHeight.isFinite()) gridHeight else result.groundMin
    }

    private fun updateVolumeOverlay(forceNotify: Boolean = false) {
        if (volumePoints.size < 3) {
            if (forceNotify || lastVolumeScreenPos != null) {
                lastVolumeScreenPos = null
                notifyVolumeChanged(null, null)
                notifyVolumeDetailChanged(null, null, null, null)
            }
            return
        }

        Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, viewMatrix, 0)

        val centroid = when {
            volumeBox != null -> volumeBox?.let { box -> floatArrayOf(box.center[0], box.center[1], box.center[2], 1f) }
            else -> {
                val baseZ = volumeBaseZ ?: volumePoints.minOf { it.z }
                val count = volumePoints.size
                val sum = volumePoints.fold(floatArrayOf(0f, 0f, 0f)) { acc, p ->
                    acc[0] += p.x
                    acc[1] += p.y
                    acc[2] += baseZ
                    acc
                }
                val height = getVolumeHeightOrNull() ?: volumeLengthZ
                val topZ = baseZ + height
                floatArrayOf(sum[0] / count, sum[1] / count, (baseZ + topZ) * 0.5f, 1f)
            }
        }

        var screenPos: Pair<Float, Float>? = null
        if (centroid != null) {
            val clip = FloatArray(4)
            Matrix.multiplyMV(clip, 0, mvpMatrix, 0, centroid, 0)
            if (clip[3] != 0f) {
                val ndcX = clip[0] / clip[3]
                val ndcY = clip[1] / clip[3]
                val screenX = (ndcX + 1f) * 0.5f
                val screenY = (1f - ndcY) * 0.5f
                screenPos = Pair(screenX, screenY)
            }
        }

        if (forceNotify || screenPos != lastVolumeScreenPos) {
            lastVolumeScreenPos = screenPos
            notifyVolumeChanged(lastVolume, screenPos)
        }
    }

    private fun notifySelectionChanged() {
        val listener = eventListener ?: return
        val selectedCopy = getSelectedPoints()
        mainHandler.post { listener.onPointsSelected(selectedCopy) }
    }

    private fun notifyDistanceChanged(distance: Float? = null, screenPos: Pair<Float, Float>? = null) {
        val listener = eventListener ?: return
        mainHandler.post { listener.onDistanceUpdated(distance, screenPos) }
    }

    private fun notifyAreaChanged(area: Float? = null, screenPos: Pair<Float, Float>? = null) {
        val listener = eventListener ?: return
        mainHandler.post { listener.onAreaUpdated(area, screenPos) }
    }

    private fun notifyVolumeChanged(volume: Float? = null, screenPos: Pair<Float, Float>? = null) {
        val listener = eventListener ?: return
        mainHandler.post { listener.onVolumeUpdated(volume, screenPos) }
    }

    private fun notifyVolumeDetailChanged(
        cutVolume: Float?,
        fillVolume: Float?,
        meanHeight: Float?,
        screenPos: Pair<Float, Float>?
    ) {
        val listener = eventListener ?: return
        mainHandler.post { listener.onVolumeDetailUpdated(cutVolume, fillVolume, meanHeight, screenPos) }
    }

    private fun notifyVolumeProgress(progress: Float?) {
        val listener = eventListener
        if (progress == null) {
            volumeProgress = null
            lastVolumeProgressPercent = null
            if (listener != null) {
                mainHandler.post { listener.onVolumeComputationProgress(null) }
            }
            return
        }

        val clampedPercent = (progress.coerceIn(0f, 1f) * 100f).toInt()
        val previous = lastVolumeProgressPercent
        if (previous != null && clampedPercent <= previous) {
            volumeProgress = clampedPercent / 100f
            if (clampedPercent < previous) {
                if (listener != null) {
                    val value = volumeProgress
                    mainHandler.post { listener.onVolumeComputationProgress(value) }
                }
                lastVolumeProgressPercent = clampedPercent
            }
            return
        }

        val startPercent = (previous?.plus(1)) ?: 0
        for (p in startPercent..clampedPercent) {
            val value = p / 100f
            volumeProgress = value
            if (listener != null) {
                mainHandler.post { listener.onVolumeComputationProgress(value) }
            }
        }
        lastVolumeProgressPercent = clampedPercent
    }

    private fun notifyVolumeBoxChanged() {
        val listener = eventListener ?: return
        val width = volumeLengthX.coerceAtLeast(MIN_VOLUME_DIMENSION)
        val depth = volumeLengthY.coerceAtLeast(MIN_VOLUME_DIMENSION)
        val height = volumeLengthZ.coerceAtLeast(MIN_VOLUME_DIMENSION)
        mainHandler.post { listener.onVolumeBoxChanged(width, depth, height) }
    }

    private fun clearDistanceMeasurement() {
        distancePoints.clear()
        lastDistance = null
        lastDistanceScreenPos = null
    }

    private fun clearAreaMeasurement() {
        areaPoints.clear()
        lastArea = null
        lastAreaScreenPos = null
    }

    private fun clearVolumeMeasurement() {
        volumePoints.clear()
        lastVolume = null
        lastVolumeScreenPos = null
        lastVolumeResult = null
        lastCutVolume = null
        lastFillVolume = null
        lastMeanHeight = null
        volumeMaxHeight = null
        volumeBaseZ = null
        volumeRenderState.volumeSurfaceVertices = floatArrayOf()
        volumeRenderState.volumeSurfaceVertexCount = 0
        volumeRenderState.groundPlaneVertices = floatArrayOf()
        volumeRenderState.groundPlaneVertexCount = 0
        volumeRenderState.groundOutlineVertices = floatArrayOf()
        volumeRenderState.groundOutlineVertexCount = 0
        volumeRenderState.extractedRegionVertices = floatArrayOf()
        volumeRenderState.extractedRegionVertexCount = 0
        extractedRegionSourcePoints = emptyList()
        volumeBox = null
        baseVolumeBox = null
        volumeTranslation = floatArrayOf(0f, 0f, 0f)
        volumeRotationDegrees = floatArrayOf(0f, 0f, 0f)
        volumeWidthScaleX = 1f
        volumeWidthScaleY = 1f
        volumeLengthX = 1f
        volumeLengthY = 1f
        volumeLengthZ = 1f
        followVolumeFocus = false
        showExtractedRegionOnly = false
        volumeGroundOffset = 0f
        lastComputedGroundOffset = 0f
        lastVolumeProgressPercent = null
        notifyVolumeBoxChanged()
    }

    private fun clearMeasurements() {
        clearDistanceMeasurement()
        clearAreaMeasurement()
        clearVolumeMeasurement()
    }

    private fun getSelectedPoints(): List<PointXYZIC> {
        return buildList {
            addAll(distancePoints)
            addAll(areaPoints)
            addAll(volumePoints)
        }
    }

    private fun bindOverlayAttributes() {
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, POINT_STRIDE_BYTES, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 1, GLES30.GL_FLOAT, false, POINT_STRIDE_BYTES, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 4, GLES30.GL_FLOAT, false, POINT_STRIDE_BYTES, 4 * 4)
    }

    private fun applyOverlayColorUniforms() {
        GLES30.glUniform1i(uColorModeLocation, ColorMode.RGB.ordinal)
        GLES30.glUniform2f(uIntensityRangeLocation, 0f, 1f)
        GLES30.glUniform2f(uHeightRangeLocation, 0f, 1f)
    }

    private fun drawSelectedPoints(selectedPoints: List<PointXYZIC>) {
        val data = FloatArray(selectedPoints.size * POINT_STRIDE_FLOATS)
        for (i in selectedPoints.indices) {
            val p = selectedPoints[i]
            val base = i * POINT_STRIDE_FLOATS
            data[base] = p.x
            data[base + 1] = p.y
            data[base + 2] = p.z
            data[base + 3] = p.intensity
            data[base + 4] = 1f
            data[base + 5] = 0.2f
            data[base + 6] = 0.2f
            data[base + 7] = 1f
        }

        val buffer = ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        buffer.put(data)
        buffer.position(0)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, overlayVboId)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, buffer.capacity() * 4, buffer, GLES30.GL_DYNAMIC_DRAW)

        val stride = POINT_STRIDE_BYTES
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 1, GLES30.GL_FLOAT, false, stride, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 4, GLES30.GL_FLOAT, false, stride, 4 * 4)

        GLES30.glUseProgram(programId)
        GLES30.glUniformMatrix4fv(uMvpLocation, 1, false, mvpMatrix, 0)
        applyOverlayColorUniforms()
        GLES30.glUniform1f(uPointSizeLocation, 12f)
        GLES30.glDrawArrays(GLES30.GL_POINTS, 0, selectedPoints.size)
    }

    private fun drawDistanceLine() {
        val p0 = distancePoints[0]
        val p1 = distancePoints[1]
        val data = floatArrayOf(
            p0.x, p0.y, p0.z, p0.intensity, 1f, 0f, 0f, 1f,
            p1.x, p1.y, p1.z, p1.intensity, 1f, 0f, 0f, 1f
        )

        val buffer = ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        buffer.put(data)
        buffer.position(0)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, overlayVboId)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, buffer.capacity() * 4, buffer, GLES30.GL_DYNAMIC_DRAW)

        bindOverlayAttributes()

        GLES30.glUseProgram(lineProgramId)
        GLES30.glUniformMatrix4fv(uMvpLocationLines, 1, false, mvpMatrix, 0)
        GLES30.glLineWidth(3f)
        GLES30.glDrawArrays(GLES30.GL_LINES, 0, 2)
    }

    private fun drawAreaOutline() {
        if (areaPoints.isEmpty()) return
        val data = FloatArray(areaPoints.size * POINT_STRIDE_FLOATS)
        for (i in areaPoints.indices) {
            val p = areaPoints[i]
            val base = i * POINT_STRIDE_FLOATS
            data[base] = p.x
            data[base + 1] = p.y
            data[base + 2] = p.z
            data[base + 3] = p.intensity
            data[base + 4] = 1f
            data[base + 5] = 0.5f
            data[base + 6] = 0.5f
            data[base + 7] = 1f
        }

        val buffer = ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        buffer.put(data)
        buffer.position(0)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, overlayVboId)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, buffer.capacity() * 4, buffer, GLES30.GL_DYNAMIC_DRAW)

        bindOverlayAttributes()

        GLES30.glUseProgram(lineProgramId)
        GLES30.glUniformMatrix4fv(uMvpLocationLines, 1, false, mvpMatrix, 0)
        GLES30.glLineWidth(2.5f)
        GLES30.glDrawArrays(GLES30.GL_LINE_LOOP, 0, areaPoints.size)
    }

    private fun drawAreaFill() {
        if (areaPoints.size < 3) return
        val data = FloatArray(areaPoints.size * POINT_STRIDE_FLOATS)
        for (i in areaPoints.indices) {
            val p = areaPoints[i]
            val base = i * POINT_STRIDE_FLOATS
            data[base] = p.x
            data[base + 1] = p.y
            data[base + 2] = p.z
            data[base + 3] = p.intensity
            data[base + 4] = 1f
            data[base + 5] = 0f
            data[base + 6] = 0f
            data[base + 7] = 0.35f
        }

        val buffer = ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        buffer.put(data)
        buffer.position(0)

        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, overlayVboId)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, buffer.capacity() * 4, buffer, GLES30.GL_DYNAMIC_DRAW)

        bindOverlayAttributes()

        GLES30.glUseProgram(lineProgramId)
        GLES30.glUniformMatrix4fv(uMvpLocationLines, 1, false, mvpMatrix, 0)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_FAN, 0, areaPoints.size)

        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private fun drawVolumeFootprint() {
        if (volumePoints.size < 2) return
        val baseZ = volumeBaseZ ?: volumePoints.minOfOrNull { it.z } ?: return

        val outlineData = FloatArray(volumePoints.size * POINT_STRIDE_FLOATS)
        for (i in volumePoints.indices) {
            val p = volumePoints[i]
            val base = i * POINT_STRIDE_FLOATS
            outlineData[base] = p.x
            outlineData[base + 1] = p.y
            outlineData[base + 2] = baseZ
            outlineData[base + 3] = p.intensity
            outlineData[base + 4] = 0f
            outlineData[base + 5] = 1f
            outlineData[base + 6] = 0f
            outlineData[base + 7] = 1f
        }

        val outlineBuffer = ByteBuffer.allocateDirect(outlineData.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        outlineBuffer.put(outlineData)
        outlineBuffer.position(0)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, overlayVboId)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, outlineBuffer.capacity() * 4, outlineBuffer, GLES30.GL_DYNAMIC_DRAW)

        bindOverlayAttributes()

        GLES30.glUseProgram(lineProgramId)
        GLES30.glUniformMatrix4fv(uMvpLocationLines, 1, false, mvpMatrix, 0)
        GLES30.glLineWidth(2.5f)
        GLES30.glDrawArrays(GLES30.GL_LINE_LOOP, 0, volumePoints.size)

        if (volumePoints.size < 3) return

        val fillData = FloatArray(volumePoints.size * POINT_STRIDE_FLOATS)
        for (i in volumePoints.indices) {
            val p = volumePoints[i]
            val base = i * POINT_STRIDE_FLOATS
            fillData[base] = p.x
            fillData[base + 1] = p.y
            fillData[base + 2] = baseZ
            fillData[base + 3] = p.intensity
            fillData[base + 4] = 0f
            fillData[base + 5] = 0.6f
            fillData[base + 6] = 0f
            fillData[base + 7] = 0.25f
        }

        val fillBuffer = ByteBuffer.allocateDirect(fillData.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        fillBuffer.put(fillData)
        fillBuffer.position(0)

        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, overlayVboId)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, fillBuffer.capacity() * 4, fillBuffer, GLES30.GL_DYNAMIC_DRAW)

        bindOverlayAttributes()

        GLES30.glUseProgram(lineProgramId)
        GLES30.glUniformMatrix4fv(uMvpLocationLines, 1, false, mvpMatrix, 0)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_FAN, 0, volumePoints.size)

        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private fun drawVolumeTapConnections() {
        if (volumePoints.size < 2) return

        val needsClosure = volumePoints.size >= 3
        val vertexCount = volumePoints.size + if (needsClosure) 1 else 0
        val data = FloatArray(vertexCount * POINT_STRIDE_FLOATS)

        fun putPoint(index: Int, point: PointXYZIC) {
            val base = index * POINT_STRIDE_FLOATS
            data[base] = point.x
            data[base + 1] = point.y
            data[base + 2] = point.z
            data[base + 3] = point.intensity
            data[base + 4] = 1f
            data[base + 5] = 0f
            data[base + 6] = 0f
            data[base + 7] = 1f
        }

        for (i in volumePoints.indices) {
            putPoint(i, volumePoints[i])
        }
        if (needsClosure) {
            putPoint(volumePoints.size, volumePoints.first())
        }

        val buffer = ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        buffer.put(data)
        buffer.position(0)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, overlayVboId)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, buffer.capacity() * 4, buffer, GLES30.GL_DYNAMIC_DRAW)

        bindOverlayAttributes()

        GLES30.glUseProgram(lineProgramId)
        GLES30.glUniformMatrix4fv(uMvpLocationLines, 1, false, mvpMatrix, 0)
        GLES30.glLineWidth(4f)
        GLES30.glDrawArrays(GLES30.GL_LINE_STRIP, 0, vertexCount)
    }

    private fun drawVolumePrismFill() {
        if (volumePoints.size < 3) return
        val baseZ = volumeBaseZ ?: volumePoints.minOf { it.z }
        val height = volumeLengthZ.coerceAtLeast(MIN_VOLUME_DIMENSION)
        val topZ = baseZ + height
        val color = floatArrayOf(0f, 1f, 0f, 0.25f)

        val baseCorners = volumePoints.map { floatArrayOf(it.x, it.y, baseZ) }
        val topCorners = volumePoints.map { floatArrayOf(it.x, it.y, topZ) }

        fun drawFan(corners: List<FloatArray>) {
            val data = FloatArray(corners.size * POINT_STRIDE_FLOATS)
            for (i in corners.indices) {
                val c = corners[i]
                val base = i * POINT_STRIDE_FLOATS
                data[base] = c[0]
                data[base + 1] = c[1]
                data[base + 2] = c[2]
                data[base + 3] = 0f
                data[base + 4] = color[0]
                data[base + 5] = color[1]
                data[base + 6] = color[2]
                data[base + 7] = color[3]
            }

            val buffer = ByteBuffer.allocateDirect(data.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
            buffer.put(data)
            buffer.position(0)

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, overlayVboId)
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, buffer.capacity() * 4, buffer, GLES30.GL_DYNAMIC_DRAW)

            bindOverlayAttributes()

            GLES30.glUseProgram(lineProgramId)
            GLES30.glUniformMatrix4fv(uMvpLocationLines, 1, false, mvpMatrix, 0)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_FAN, 0, corners.size)
        }

        fun drawSides() {
            val sideVertices = mutableListOf<Float>()
            for (i in baseCorners.indices) {
                val next = (i + 1) % baseCorners.size
                val b0 = baseCorners[i]
                val b1 = baseCorners[next]
                val t0 = topCorners[i]
                val t1 = topCorners[next]

                val quad = listOf(
                    b0, b1, t0,
                    b1, t1, t0
                )

                for (v in quad) {
                    sideVertices.add(v[0])
                    sideVertices.add(v[1])
                    sideVertices.add(v[2])
                    sideVertices.add(0f)
                    sideVertices.add(color[0])
                    sideVertices.add(color[1])
                    sideVertices.add(color[2])
                    sideVertices.add(color[3])
                }
            }

            val buffer = ByteBuffer.allocateDirect(sideVertices.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
            buffer.put(sideVertices.toFloatArray())
            buffer.position(0)

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, overlayVboId)
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, buffer.capacity() * 4, buffer, GLES30.GL_DYNAMIC_DRAW)

            bindOverlayAttributes()
            GLES30.glUseProgram(lineProgramId)
            GLES30.glUniformMatrix4fv(uMvpLocationLines, 1, false, mvpMatrix, 0)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, sideVertices.size / POINT_STRIDE_FLOATS)
        }

        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        drawFan(baseCorners)
        drawFan(topCorners)
        drawSides()
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private fun drawVolumePrismOutline() {
        if (volumePoints.size < 3) return
        val baseZ = volumeBaseZ ?: volumePoints.minOf { it.z }
        val height = volumeLengthZ.coerceAtLeast(MIN_VOLUME_DIMENSION)
        val topZ = baseZ + height

        val baseCorners = volumePoints.map { floatArrayOf(it.x, it.y, baseZ) }
        val topCorners = volumePoints.map { floatArrayOf(it.x, it.y, topZ) }

        fun drawLoop(corners: List<FloatArray>) {
            val data = FloatArray(corners.size * POINT_STRIDE_FLOATS)
            for (i in corners.indices) {
                val c = corners[i]
                val base = i * POINT_STRIDE_FLOATS
                data[base] = c[0]
                data[base + 1] = c[1]
                data[base + 2] = c[2]
                data[base + 3] = 0f
                data[base + 4] = 1f
                data[base + 5] = 0.4f
                data[base + 6] = 0.4f
                data[base + 7] = 1f
            }

            val buffer = ByteBuffer.allocateDirect(data.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
            buffer.put(data)
            buffer.position(0)

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, overlayVboId)
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, buffer.capacity() * 4, buffer, GLES30.GL_DYNAMIC_DRAW)

            bindOverlayAttributes()

            GLES30.glUseProgram(lineProgramId)
            GLES30.glUniformMatrix4fv(uMvpLocationLines, 1, false, mvpMatrix, 0)
            GLES30.glLineWidth(2.5f)
            GLES30.glDrawArrays(GLES30.GL_LINE_LOOP, 0, corners.size)
        }

        drawLoop(baseCorners)
        drawLoop(topCorners)

        val verticalData = FloatArray(baseCorners.size * 2 * POINT_STRIDE_FLOATS)
        for (i in baseCorners.indices) {
            val bottom = baseCorners[i]
            val top = topCorners[i]
            val base = i * POINT_STRIDE_FLOATS * 2
            verticalData[base] = bottom[0]
            verticalData[base + 1] = bottom[1]
            verticalData[base + 2] = bottom[2]
            verticalData[base + 3] = 0f
            verticalData[base + 4] = 1f
            verticalData[base + 5] = 0.4f
            verticalData[base + 6] = 0.4f
            verticalData[base + 7] = 1f

            verticalData[base + 8] = top[0]
            verticalData[base + 9] = top[1]
            verticalData[base + 10] = top[2]
            verticalData[base + 11] = 0f
            verticalData[base + 12] = 1f
            verticalData[base + 13] = 0.4f
            verticalData[base + 14] = 0.4f
            verticalData[base + 15] = 1f
        }

        val verticalBuffer = ByteBuffer.allocateDirect(verticalData.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        verticalBuffer.put(verticalData)
        verticalBuffer.position(0)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, overlayVboId)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verticalBuffer.capacity() * 4, verticalBuffer, GLES30.GL_DYNAMIC_DRAW)

        bindOverlayAttributes()

        GLES30.glUseProgram(lineProgramId)
        GLES30.glUniformMatrix4fv(uMvpLocationLines, 1, false, mvpMatrix, 0)
        GLES30.glLineWidth(2.5f)
        GLES30.glDrawArrays(GLES30.GL_LINES, 0, baseCorners.size * 2)
    }

    private fun drawVolumeSurfaceOverlay() {
        VolumeRenderer.drawVolumeSurface(
            vertices = volumeRenderState.volumeSurfaceVertices,
            vertexCount = volumeRenderState.volumeSurfaceVertexCount,
            overlayVboId = overlayVboId,
            programId = lineProgramId,
            mvpLocation = uMvpLocationLines,
            mvpMatrix = mvpMatrix,
            strideBytes = POINT_STRIDE_BYTES,
        )
    }

    private fun drawGroundPlaneOverlay() {
        VolumeRenderer.drawGroundPlane(
            vertices = volumeRenderState.groundPlaneVertices,
            vertexCount = volumeRenderState.groundPlaneVertexCount,
            overlayVboId = overlayVboId,
            programId = lineProgramId,
            mvpLocation = uMvpLocationLines,
            mvpMatrix = mvpMatrix,
            strideBytes = POINT_STRIDE_BYTES,
        )
    }

    private fun drawGroundOutlineOverlay() {
        VolumeRenderer.drawGroundOutline(
            vertices = volumeRenderState.groundOutlineVertices,
            vertexCount = volumeRenderState.groundOutlineVertexCount,
            overlayVboId = overlayVboId,
            programId = lineProgramId,
            mvpLocation = uMvpLocationLines,
            mvpMatrix = mvpMatrix,
            strideBytes = POINT_STRIDE_BYTES,
        )
    }

    /**
     * 抽出範囲のみを色付きポイントで描画する
     */
    private fun drawExtractedRegion() {
        VolumeRenderer.drawExtractedRegion(
            vertices = volumeRenderState.extractedRegionVertices,
            vertexCount = volumeRenderState.extractedRegionVertexCount,
            overlayVboId = overlayVboId,
            programId = programId,
            mvpLocation = uMvpLocation,
            pointSizeLocation = uPointSizeLocation,
            colorModeLocation = uColorModeLocation,
            intensityRangeLocation = uIntensityRangeLocation,
            heightRangeLocation = uHeightRangeLocation,
            mvpMatrix = mvpMatrix,
            colorMode = extractedColorMode ?: ColorMode.RGB,
            intensityMin = intensityMin,
            intensityMax = intensityMax,
            heightMin = heightMin,
            heightMax = heightMax,
            strideBytes = POINT_STRIDE_BYTES,
        )
    }

    private fun computePolygonArea3D(points: List<PointXYZIC>): Float? {
        if (points.size < 3) return null
        val origin = points[0]
        var normal: FloatArray? = null
        for (i in 1 until points.size - 1) {
            val a = points[i]
            val b = points[i + 1]
            val ax = a.x - origin.x
            val ay = a.y - origin.y
            val az = a.z - origin.z
            val bx = b.x - origin.x
            val by = b.y - origin.y
            val bz = b.z - origin.z
            val cross = floatArrayOf(
                ay * bz - az * by,
                az * bx - ax * bz,
                ax * by - ay * bx
            )
            if (length(cross) > 1e-4f) {
                normal = cross
                break
            }
        }
        normal ?: return null
        normalize(normal)

        val reference = if (kotlin.math.abs(normal[0]) > 0.9f) floatArrayOf(0f, 1f, 0f) else floatArrayOf(1f, 0f, 0f)
        var uAxis = cross(normal, reference)
        normalize(uAxis)
        var vAxis = cross(normal, uAxis)
        if (length(vAxis) < 1e-6f) {
            uAxis = floatArrayOf(1f, 0f, 0f)
            vAxis = floatArrayOf(0f, 1f, 0f)
        }
        normalize(vAxis)

        val projected = points.map {
            val dx = it.x - origin.x
            val dy = it.y - origin.y
            val dz = it.z - origin.z
            val px = dx * uAxis[0] + dy * uAxis[1] + dz * uAxis[2]
            val py = dx * vAxis[0] + dy * vAxis[1] + dz * vAxis[2]
            Pair(px, py)
        }

        val area = computePolygonAreaOnXY(projected)
        return if (area != null && area.isFinite()) area else null
    }

    private fun computePolygonAreaOnXY(polygon: List<Pair<Float, Float>>): Float? {
        if (polygon.size < 3) return null
        var sum = 0f
        for (i in polygon.indices) {
            val (x0, y0) = polygon[i]
            val (x1, y1) = polygon[(i + 1) % polygon.size]
            sum += (x0 * y1) - (x1 * y0)
        }
        val area = kotlin.math.abs(sum) * 0.5f
        return if (area.isFinite()) area else null
    }

    private fun computeCentroid2D(polygon: List<Pair<Float, Float>>): FloatArray? {
        if (polygon.size < 3) return null
        var signedArea = 0f
        var cx = 0f
        var cy = 0f
        for (i in polygon.indices) {
            val (x0, y0) = polygon[i]
            val (x1, y1) = polygon[(i + 1) % polygon.size]
            val cross = (x0 * y1) - (x1 * y0)
            signedArea += cross
            cx += (x0 + x1) * cross
            cy += (y0 + y1) * cross
        }
        if (kotlin.math.abs(signedArea) < 1e-6f) {
            val avg = polygon.fold(floatArrayOf(0f, 0f)) { acc, p ->
                acc[0] += p.first
                acc[1] += p.second
                acc
            }
            val denom = polygon.size.coerceAtLeast(1)
            return floatArrayOf(avg[0] / denom, avg[1] / denom)
        }
        val centroidScale = 1f / (3f * signedArea)
        val centroidX = cx * centroidScale
        val centroidY = cy * centroidScale
        return if (centroidX.isFinite() && centroidY.isFinite()) floatArrayOf(centroidX, centroidY) else null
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

    private fun distancePointToRay(point: PointXYZIC, rayOrigin: FloatArray, rayDir: FloatArray): Float {
        val px = point.x - rayOrigin[0]
        val py = point.y - rayOrigin[1]
        val pz = point.z - rayOrigin[2]
        val crossX = py * rayDir[2] - pz * rayDir[1]
        val crossY = pz * rayDir[0] - px * rayDir[2]
        val crossZ = px * rayDir[1] - py * rayDir[0]
        return sqrt(crossX * crossX + crossY * crossY + crossZ * crossZ)
    }

    private fun normalize(v: FloatArray) {
        val len = sqrt((v[0] * v[0] + v[1] * v[1] + v[2] * v[2]).toDouble()).toFloat()
        if (len > 1e-6) {
            v[0] /= len
            v[1] /= len
            v[2] /= len
        }
    }

    private fun length(v: FloatArray): Float {
        return sqrt((v[0] * v[0] + v[1] * v[1] + v[2] * v[2]).toDouble()).toFloat()
    }

    private fun dot(a: FloatArray, b: FloatArray): Float {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
    }

    private fun cross(a: FloatArray, b: FloatArray): FloatArray {
        return floatArrayOf(
            a[1] * b[2] - a[2] * b[1],
            a[2] * b[0] - a[0] * b[2],
            a[0] * b[1] - a[1] * b[0]
        )
    }

    private fun eulerRotation(degX: Float, degY: Float, degZ: Float): FloatArray {
        val rx = Math.toRadians(degX.toDouble()).toFloat()
        val ry = Math.toRadians(degY.toDouble()).toFloat()
        val rz = Math.toRadians(degZ.toDouble()).toFloat()

        val cx = cos(rx.toDouble()).toFloat()
        val sx = sin(rx.toDouble()).toFloat()
        val cy = cos(ry.toDouble()).toFloat()
        val sy = sin(ry.toDouble()).toFloat()
        val cz = cos(rz.toDouble()).toFloat()
        val sz = sin(rz.toDouble()).toFloat()

        // Rz * Ry * Rx (intrinsic rotations)
        return floatArrayOf(
            cz * cy,
            cz * sy * sx - sz * cx,
            cz * sy * cx + sz * sx,
            sz * cy,
            sz * sy * sx + cz * cx,
            sz * sy * cx - cz * sx,
            -sy,
            cy * sx,
            cy * cx,
        )
    }

    private fun multiplyMat3(a: FloatArray, b: FloatArray): FloatArray {
        val out = FloatArray(9)
        for (row in 0..2) {
            for (col in 0..2) {
                out[row * 3 + col] =
                    a[row * 3] * b[col] +
                        a[row * 3 + 1] * b[col + 3] +
                        a[row * 3 + 2] * b[col + 6]
            }
        }
        return out
    }

    private fun transposeMat3(m: FloatArray): FloatArray {
        return floatArrayOf(
            m[0], m[3], m[6],
            m[1], m[4], m[7],
            m[2], m[5], m[8]
        )
    }

    private fun rotateVec3(rotation: FloatArray, v: FloatArray): FloatArray {
        return floatArrayOf(
            rotation[0] * v[0] + rotation[1] * v[1] + rotation[2] * v[2],
            rotation[3] * v[0] + rotation[4] * v[1] + rotation[5] * v[2],
            rotation[6] * v[0] + rotation[7] * v[1] + rotation[8] * v[2],
        )
    }

    private fun rotateVec3Transpose(rotation: FloatArray, v: FloatArray): FloatArray {
        return floatArrayOf(
            rotation[0] * v[0] + rotation[3] * v[1] + rotation[6] * v[2],
            rotation[1] * v[0] + rotation[4] * v[1] + rotation[7] * v[2],
            rotation[2] * v[0] + rotation[5] * v[1] + rotation[8] * v[2],
        )
    }

    private fun worldToLocal(box: VolumeBox, world: FloatArray): FloatArray {
        val diff = floatArrayOf(
            world[0] - box.center[0],
            world[1] - box.center[1],
            world[2] - box.center[2],
        )
        return rotateVec3Transpose(box.rotation, diff)
    }

    private fun localToWorld(box: VolumeBox, local: FloatArray): FloatArray {
        val rotated = rotateVec3(box.rotation, local)
        return floatArrayOf(
            rotated[0] + box.center[0],
            rotated[1] + box.center[1],
            rotated[2] + box.center[2],
        )
    }

    companion object {
        private const val VERTEX_SHADER_SRC = """#version 300 es
            layout(location = 0) in vec3 aPosition;
            layout(location = 1) in float aIntensity;
            layout(location = 2) in vec4 aColor;
            uniform mat4 uMvp;
            uniform float uPointSize;
            out vec4 vColor;
            out float vIntensity;
            out float vHeight;
            void main() {
                gl_Position = uMvp * vec4(aPosition, 1.0);
                gl_PointSize = uPointSize;
                vColor = aColor;
                vIntensity = aIntensity;
                vHeight = aPosition.z;
            }
            """
        private const val FRAGMENT_SHADER_SRC = """#version 300 es
            precision mediump float;
            in vec4 vColor;
            in float vIntensity;
            in float vHeight;
            uniform int uColorMode;
            uniform vec2 uIntensityRange;
            uniform vec2 uHeightRange;
            out vec4 outColor;

            float normalizeRange(float value, vec2 range) {
                float denom = max(range.y - range.x, 1e-6);
                return clamp((value - range.x) / denom, 0.0, 1.0);
            }

            vec3 intensityGradient(float t) {
                t = clamp(t, 0.0, 1.0);
                if (t < 0.25) {
                    return mix(vec3(0.0), vec3(0.0, 0.0, 1.0), t / 0.25);
                } else if (t < 0.5) {
                    return mix(vec3(0.0, 0.0, 1.0), vec3(0.0, 1.0, 0.0), (t - 0.25) / 0.25);
                } else if (t < 0.75) {
                    return mix(vec3(0.0, 1.0, 0.0), vec3(1.0, 1.0, 0.0), (t - 0.5) / 0.25);
                }
                return mix(vec3(1.0, 1.0, 0.0), vec3(1.0, 0.0, 0.0), (t - 0.75) / 0.25);
            }

            vec3 heightGradient(float t) {
                if (t < 0.5) {
                    return mix(vec3(0.0, 0.0, 1.0), vec3(0.0, 1.0, 0.0), t * 2.0);
                }
                return mix(vec3(0.0, 1.0, 0.0), vec3(1.0, 0.0, 0.0), (t - 0.5) * 2.0);
            }

            void main() {
                 if (length(gl_PointCoord - vec2(0.5)) > 0.5) {
                     discard;
                 }
                vec4 baseColor = vColor;
                if (uColorMode == 1) {
                    float normalized = normalizeRange(vIntensity, uIntensityRange);
                    baseColor = vec4(intensityGradient(normalized), vColor.a);
                } else if (uColorMode == 2) {
                    float normalizedHeight = normalizeRange(vHeight, uHeightRange);
                    baseColor = vec4(heightGradient(normalizedHeight), vColor.a);
                }
                outColor = baseColor;
            }
            """
        private const val LINE_FRAGMENT_SHADER_SRC = """#version 300 es
            precision mediump float;
            in vec4 vColor;
            out vec4 outColor;
            void main() {
                outColor = vColor;
            }
            """
        private const val PICK_THRESHOLD = 0.05f
        private const val DRAG_HIT_THRESHOLD = 0.05f
        private const val MIN_VOLUME_DIMENSION = 0.1f
        private const val MIN_VOLUME_HALF_EXTENT = MIN_VOLUME_DIMENSION / 2f
        private const val VOLUME_GRID_RES = VolumeComputationRequest.DEFAULT_GRID_RESOLUTION
        private const val VOLUME_GROUND_PERCENTILE = 0.2f
        private val WORLD_UP = floatArrayOf(0f, 0f, 1f)
        private const val POINT_STRIDE_FLOATS = 8
        private const val POINT_STRIDE_BYTES = POINT_STRIDE_FLOATS * 4
    }
}
