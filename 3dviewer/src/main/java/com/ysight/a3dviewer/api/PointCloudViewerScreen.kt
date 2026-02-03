package com.ysight.a3dviewer.api

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ysight.a3dviewer.data.PointXYZIC
import com.ysight.a3dviewer.model.PointCloud
import com.ysight.a3dviewer.viewer.PointCloudGLView
import com.ysight.a3dviewer.viewer.PointCloudRenderer

@Composable
fun PointCloudViewerScreen(
    modifier: Modifier = Modifier,
    pointCloud: PointCloud?,
    loadingProgress: Int? = null,
    viewModel: PointCloudViewerViewModel = viewModel(),
) {
    val density = LocalDensity.current
    val isPreview = LocalInspectionMode.current
    val uiState by viewModel.uiState.collectAsState()

    var overlaySize by remember { mutableStateOf(IntSize.Zero) }
    var distanceTextSize by remember { mutableStateOf(IntSize.Zero) }
    var areaTextSize by remember { mutableStateOf(IntSize.Zero) }
    var volumeTextSize by remember { mutableStateOf(IntSize.Zero) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { overlaySize = it }
    ) {
        if (isPreview) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFFE5E5E5)),
                contentAlignment = Alignment.Center
            ) {
                Text(text = pointCloud?.name ?: "Point cloud preview", color = Color.DarkGray)
            }
        } else {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    PointCloudGLView(context).apply {
                        viewModel.setGlView(this)
                        viewModel.setPointCloud(pointCloud)
                    }
                },
                update = { view ->
                    viewModel.setGlView(view)
                    viewModel.setPointCloud(pointCloud)
                }
            )
        }

        MeasurementOverlay(
            text = uiState.distanceText,
            position = uiState.overlayPosition,
            density = density,
            overlaySize = overlaySize,
            onSizeChanged = { distanceTextSize = it },
            textSize = distanceTextSize,
            backgroundColor = Color.White.copy(alpha = 0.92f),
        )

        MeasurementOverlay(
            text = uiState.areaText,
            position = uiState.areaOverlayPosition,
            density = density,
            overlaySize = overlaySize,
            onSizeChanged = { areaTextSize = it },
            textSize = areaTextSize,
            backgroundColor = Color(0xFFF2F2FF).copy(alpha = 0.95f),
        )

        if (uiState.showVolumeOverlay) {
            MeasurementOverlay(
                text = uiState.volumeDetailText ?: uiState.volumeText,
                position = uiState.volumeOverlayPosition,
                density = density,
                overlaySize = overlaySize,
                onSizeChanged = { volumeTextSize = it },
                textSize = volumeTextSize,
                backgroundColor = AccentGreen.copy(alpha = 0.9f),
                textColor = Color.White,
            )
        }

        if (uiState.interactionMode == PointCloudRenderer.InteractionMode.Orbit) {
            MeasurementTopBar(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(
                        top = 10.dp,
                        start = 12.dp,
                        end = 72.dp
                    ),
                interactionMode = uiState.interactionMode,
                onModeSelected = viewModel::onToggleInteractionMode
            )
        }

        if (loadingProgress != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(16.dp),
                color = Color.Black.copy(alpha = 0.6f),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                shadowElevation = 8.dp
            ) {
                Text(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    text = "Loading $loadingProgress%",
                    color = Color.White
                )
            }
        }

        val inMeasurementMode = uiState.interactionMode != PointCloudRenderer.InteractionMode.Orbit
        if (inMeasurementMode) {
            val baseModifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 16.dp)
            MeasurementPanel(
                modifier = baseModifier,
                interactionMode = uiState.interactionMode,
                onUndo = viewModel::onUndoMeasurementPoint,
                onFinish = viewModel::onFinishMeasurement,
                onComputeVolume = viewModel::onComputeVolume,
                onToggleExtracted = viewModel::onToggleExtractedRegion,
                showExtractedRegion = uiState.showExtractedRegion,
                showVolumeOverlay = uiState.showVolumeOverlay,
                onToggleVolumeOverlay = viewModel::onToggleVolumeOverlay,
                volumeProgress = uiState.volumeProgress,
                groundOffsetMeters = uiState.groundOffsetMeters,
                onGroundOffsetUp = { viewModel.onAdjustGroundOffset(0.05f) },
                onGroundOffsetDown = { viewModel.onAdjustGroundOffset(-0.05f) },
                onGroundOffsetReset = viewModel::onResetGroundOffset
            )
        }

        CompactViewMenu(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp),
            useRightHanded = uiState.useRightHanded,
            colorMode = uiState.colorMode,
            extractedColorMode = uiState.extractedColorMode,
            showExtractedColorControls = uiState.showExtractedColorControls,
            onHandednessChanged = viewModel::onHandednessChanged,
            onPresetSelected = viewModel::onCameraPresetSelected,
            onColorModeSelected = viewModel::onColorModeSelected,
            onExtractedColorModeSelected = viewModel::onExtractedColorModeSelected
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun PointCloudViewerScreenPreview() {
    MaterialTheme {
        PointCloudViewerScreen(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFFEAEFFC)),
            pointCloud = samplePointCloud(),
            loadingProgress = 72,
            viewModel = PointCloudViewerViewModel(),
        )
    }
}

private fun samplePointCloud(): PointCloud {
    val points = listOf(
        PointXYZIC(x = 0.1f, y = 0.2f, z = 0.3f, intensity = 220f, r = 0.9f, g = 0.2f, b = 0.2f),
        PointXYZIC(x = -0.4f, y = 0.1f, z = 0.6f, intensity = 140f, r = 0.2f, g = 0.6f, b = 0.9f),
        PointXYZIC(x = 0.7f, y = -0.3f, z = 0.2f, intensity = 40f, r = 0.4f, g = 0.9f, b = 0.3f),
    )
    return PointCloud(points = points, name = "Sample Point Cloud")
}
