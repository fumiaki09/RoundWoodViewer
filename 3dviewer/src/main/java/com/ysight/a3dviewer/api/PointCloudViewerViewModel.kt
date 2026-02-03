package com.ysight.a3dviewer.api

import androidx.lifecycle.ViewModel
import com.ysight.a3dviewer.data.PointXYZIC
import com.ysight.a3dviewer.model.PointCloud
import com.ysight.a3dviewer.viewer.PointCloudEventListener
import com.ysight.a3dviewer.viewer.PointCloudGLView
import com.ysight.a3dviewer.viewer.PointCloudRenderer
import com.ysight.a3dviewer.viewer.volume.FreeformVolumeCalculator
import com.ysight.a3dviewer.viewer.volume.VolumeCalculator
import com.ysight.a3dviewer.viewer.volume.VoxelVolumeCalculator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

// UIの状態を表現するデータクラス
// （現在は Compose 側でほとんどの状態を持っているため最小限の内容のみ保持）
data class PointCloudViewerState(
    val distanceText: String? = null,
    val areaText: String? = null,
    val volumeText: String? = null,
    val volumeDetailText: String? = null,
    val overlayPosition: Pair<Float, Float>? = null,
    val areaOverlayPosition: Pair<Float, Float>? = null,
    val volumeOverlayPosition: Pair<Float, Float>? = null,
    val showVolumeOverlay: Boolean = true,
    val interactionMode: PointCloudRenderer.InteractionMode = PointCloudRenderer.InteractionMode.Orbit,
    val colorMode: ColorMode = ColorMode.RGB,
    val useRightHanded: Boolean = true,
    val showExtractedRegion: Boolean = false,
    val showExtractedColorControls: Boolean = false,
    val extractedColorMode: ColorMode? = null,
    val volumeProgress: Float? = null,
    val groundOffsetMeters: Float = 0f,
)

class PointCloudViewerViewModel : ViewModel(), PointCloudEventListener {

    private val _uiState = MutableStateFlow(PointCloudViewerState())
    val uiState: StateFlow<PointCloudViewerState> = _uiState.asStateFlow()

    private var glView: PointCloudGLView? = null
    private var customVolumeCalculator: VolumeCalculator? = VoxelVolumeCalculator
    //private var customVolumeCalculator: VolumeCalculator? = FreeformVolumeCalculator
    private var currentPointCloud: PointCloud? = null
    private val defaultFillColor = floatArrayOf(1f, 0f, 0f, 0.95f)
    private val defaultCutColor = floatArrayOf(0.1f, 0.35f, 1f, 0.95f)

    fun setGlView(view: PointCloudGLView) {
        glView = view
        view.setEventListener(this)

        _uiState.value.let { state ->
            view.setInteractionMode(state.interactionMode)
            view.setColorMode(state.colorMode)
            view.setUseRightHanded(state.useRightHanded)
            view.setShowExtractedRegionOnly(state.showExtractedRegion)
            view.setExtractedRegionColors(
                defaultFillColor[0], defaultFillColor[1], defaultFillColor[2], defaultFillColor[3],
                defaultCutColor[0], defaultCutColor[1], defaultCutColor[2], defaultCutColor[3]
            )
            glView?.setExtractedColorMode(state.extractedColorMode)
        }
        customVolumeCalculator?.let { view.setVolumeCalculator(it) }
        currentPointCloud?.let { view.setPointCloud(it) }
    }

    fun setPointCloud(pointCloud: PointCloud?) {
        android.util.Log.d("ViewerViewModel", "setPointCloud呼び出し: ${pointCloud?.name}, ポイント数=${pointCloud?.points?.size}, glView=${glView != null}")
        currentPointCloud = pointCloud
        glView?.setPointCloud(pointCloud)
    }

    fun setVolumeCalculator(calculator: VolumeCalculator) {
        customVolumeCalculator = calculator
        glView?.setVolumeCalculator(calculator)
    }

    fun resetVolumeCalculator() {
        customVolumeCalculator = null
        glView?.resetVolumeCalculator()
    }

    fun onColorModeSelected(mode: ColorMode) {
        _uiState.update { it.copy(colorMode = mode) }
        glView?.setColorMode(mode)
    }

    fun onToggleInteractionMode(mode: PointCloudRenderer.InteractionMode) {
        val currentMode = _uiState.value.interactionMode
        val wasExtractedVisible = _uiState.value.showExtractedRegion
        val newMode = if (currentMode == mode) {
            glView?.finishMeasurementMode()
            PointCloudRenderer.InteractionMode.Orbit
        } else {
            glView?.setInteractionMode(mode)
            mode
        }
        _uiState.update {
            it.copy(
                interactionMode = newMode,
                showExtractedColorControls = newMode == PointCloudRenderer.InteractionMode.MeasureVolume && wasExtractedVisible
            )
        }
    }

    fun onRotateCamera(dx: Float, dy: Float) {
        glView?.rotateCamera(dx, dy)
    }

    fun onPanCamera(dx: Float, dy: Float) {
        glView?.moveCameraLocal(dx, dy)
    }

    fun onUndoMeasurementPoint() {
        when (_uiState.value.interactionMode) {
            PointCloudRenderer.InteractionMode.MeasureArea -> glView?.undoLastAreaPoint()
            PointCloudRenderer.InteractionMode.MeasureVolume -> glView?.undoLastVolumePoint()
            else -> {}
        }
    }

    fun onComputeVolume() {
        glView?.computeVolume()
    }

    fun onAdjustGroundOffset(deltaMeters: Float) {
        val newOffset = _uiState.value.groundOffsetMeters + deltaMeters
        _uiState.update { it.copy(groundOffsetMeters = newOffset) }
        glView?.offsetGround(deltaMeters)
    }

    fun onResetGroundOffset() {
        _uiState.update { it.copy(groundOffsetMeters = 0f) }
        glView?.resetGroundOffset()
    }

    fun onToggleVolumeOverlay() {
        _uiState.update { it.copy(showVolumeOverlay = !it.showVolumeOverlay) }
    }

    fun onToggleExtractedRegion() {
        val newValue = !_uiState.value.showExtractedRegion
        val mode = _uiState.value.interactionMode
        _uiState.update {
            it.copy(
                showExtractedRegion = newValue,
                showExtractedColorControls = newValue && mode == PointCloudRenderer.InteractionMode.MeasureVolume
            )
        }
        glView?.setShowExtractedRegionOnly(newValue)
    }

    fun onExtractedColorModeSelected(mode: ColorMode?) {
        _uiState.update { it.copy(extractedColorMode = mode) }
        glView?.setExtractedColorMode(mode)
    }

    fun onFinishMeasurement() {
        onFinishMeasurementMode()
    }

    private fun onFinishMeasurementMode() {
        val newShowExtracted = false
        _uiState.update {
            it.copy(
                interactionMode = PointCloudRenderer.InteractionMode.Orbit,
                showExtractedRegion = newShowExtracted,
                showExtractedColorControls = false,
                groundOffsetMeters = 0f
            )
        }
        glView?.finishMeasurementMode()
        glView?.setShowExtractedRegionOnly(newShowExtracted)
        glView?.resetGroundOffset()
    }

    fun onHandednessChanged(isRightHanded: Boolean) {
        _uiState.update { it.copy(useRightHanded = isRightHanded) }
        glView?.setUseRightHanded(isRightHanded)
    }

    fun onCameraPresetSelected(preset: PointCloudRenderer.CameraPreset) {
        glView?.setCameraPreset(preset)
    }

    // --- PointCloudEventListenerの実装 ---
    override fun onPointsSelected(points: List<PointXYZIC>) {
        // No-op
    }

    override fun onDistanceUpdated(distance: Float?, screenPosition: Pair<Float, Float>?) {
        _uiState.update {
            it.copy(
                distanceText = distance?.let { d -> String.format("%.2f m", d) },
                overlayPosition = screenPosition
            )
        }
    }

    override fun onAreaUpdated(area: Float?, screenPosition: Pair<Float, Float>?) {
        _uiState.update {
            it.copy(
                areaText = area?.let { a -> String.format("%.2f m²", a) },
                areaOverlayPosition = screenPosition
            )
        }
    }

    override fun onVolumeUpdated(volume: Float?, screenPosition: Pair<Float, Float>?) {
        _uiState.update {
            it.copy(
                volumeText = volume?.let { v -> String.format("%.2f m³", v) },
                volumeOverlayPosition = screenPosition
            )
        }
    }

    override fun onVolumeDetailUpdated(
        cutVolume: Float?,
        fillVolume: Float?,
        meanHeight: Float?,
        screenPosition: Pair<Float, Float>?
    ) {
        _uiState.update {
            it.copy(
                // 体積は立方メートルのみ表示するため詳細は空にする
                volumeDetailText = null,
                volumeOverlayPosition = screenPosition
            )
        }
    }

    override fun onVolumeBoxChanged(width: Float, depth: Float, height: Float) {
        // No-op for now; kept for interface completeness.
    }

    override fun onVolumeComputationProgress(progress: Float?) {
        _uiState.update { it.copy(volumeProgress = progress) }
    }

}
