package com.ysight.a3dviewer.api

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.ChangeHistory
import androidx.compose.material.icons.filled.RemoveRedEye
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.ElevatedFilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ysight.a3dviewer.viewer.PointCloudRenderer

@Composable
fun ColorModeChips(
    modifier: Modifier = Modifier,
    selected: ColorMode,
    onSelected: (ColorMode) -> Unit,
) {
    val items = listOf(
        ColorMode.RGB to "RGB",
        ColorMode.INTENSITY to "反射",
        ColorMode.HEIGHT to "高さ",
    )

    Surface(
        modifier = modifier,
        color = Color(0xDD0F172A),
        shape = RoundedCornerShape(18.dp),
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, Color(0x33FFFFFF))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { (mode, label) ->
                ElevatedFilterChip(
                    modifier = Modifier.height(28.dp),
                    selected = selected == mode,
                    onClick = { onSelected(mode) },
                    label = {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AccentGreen,
                        selectedLabelColor = Color.White,
                        containerColor = Color.Transparent,
                        labelColor = Color.White
                    )
                )
            }
        }
    }
}

@Composable
fun MeasurementTopBar(
    modifier: Modifier = Modifier,
    interactionMode: PointCloudRenderer.InteractionMode,
    onModeSelected: (PointCloudRenderer.InteractionMode) -> Unit,
) {
    val scrollState = rememberScrollState()

    Surface(
        modifier = modifier.wrapContentSize(),
        color = Color(0xCC0C1624),
        shape = RoundedCornerShape(14.dp),
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, Color(0x33FFFFFF))
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "計測",
                color = Color.White,
                style = MaterialTheme.typography.labelSmall
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(scrollState),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(
                        Triple(PointCloudRenderer.InteractionMode.MeasureDistance, Icons.Default.Straighten, "距離"),
                        Triple(PointCloudRenderer.InteractionMode.MeasureArea, Icons.Default.ChangeHistory, "面積"),
                        Triple(PointCloudRenderer.InteractionMode.MeasureVolume, Icons.Default.ViewInAr, "体積"),
                    ).forEach { (mode, icon, label) ->
                        ToolbarIconButton(
                            active = interactionMode == mode,
                            onClick = { onModeSelected(mode) },
                            icon = icon,
                            label = label
                        )
                    }
                }

                val canScrollForward = scrollState.value < scrollState.maxValue
                if (canScrollForward) {
                    Box(modifier = Modifier.matchParentSize()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .width(20.dp)
                                .background(
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            Color(0xCC0C1624)
                                        )
                                    )
                                )
                        )
                        Icon(
                            imageVector = Icons.Default.ArrowForward,
                            contentDescription = "スクロール",
                            tint = Color.White.copy(alpha = 0.8f),
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 4.dp)
                                .size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun MeasurementPanel(
    modifier: Modifier = Modifier,
    interactionMode: PointCloudRenderer.InteractionMode,
    onUndo: () -> Unit,
    onFinish: () -> Unit,
    onComputeVolume: (() -> Unit)? = null,
    onToggleExtracted: (() -> Unit)? = null,
    showExtractedRegion: Boolean = false,
    showVolumeOverlay: Boolean = true,
    onToggleVolumeOverlay: (() -> Unit)? = null,
    volumeProgress: Float? = null,
    groundOffsetMeters: Float = 0f,
    onGroundOffsetUp: (() -> Unit)? = null,
    onGroundOffsetDown: (() -> Unit)? = null,
    onGroundOffsetReset: (() -> Unit)? = null,
) {
    Surface(
        modifier = modifier,
        color = Color(0xF0121B2B),
        shape = RoundedCornerShape(14.dp),
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, Color(0x55FFFFFF))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val label = when (interactionMode) {
                    PointCloudRenderer.InteractionMode.MeasureDistance -> "距離測定中"
                    PointCloudRenderer.InteractionMode.MeasureArea -> "面積測定中"
                    PointCloudRenderer.InteractionMode.MeasureVolume -> "体積測定中"
                    else -> ""
                }

                Text(
                    text = label,
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.weight(1f)
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (interactionMode == PointCloudRenderer.InteractionMode.MeasureArea ||
                        interactionMode == PointCloudRenderer.InteractionMode.MeasureVolume
                    ) {
                        OutlinedButton(
                            onClick = onUndo,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                            border = BorderStroke(1.dp, Color(0x66FFFFFF)),
                            modifier = Modifier.heightIn(min = 32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ArrowBack,
                                contentDescription = "戻る",
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "戻る",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(start = 4.dp)
                            )
                        }
                    }

                    if (interactionMode == PointCloudRenderer.InteractionMode.MeasureVolume && onComputeVolume != null) {
                        OutlinedButton(
                            onClick = onComputeVolume,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            border = BorderStroke(1.dp, AccentGreen),
                            modifier = Modifier.heightIn(min = 32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ViewInAr,
                                contentDescription = "体積計算",
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "体積計算",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(start = 4.dp)
                            )
                        }
                    }

                    if (interactionMode == PointCloudRenderer.InteractionMode.MeasureVolume && onToggleExtracted != null) {
                        OutlinedButton(
                            onClick = onToggleExtracted,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            border = BorderStroke(1.dp, Color(0x66FFFFFF)),
                            modifier = Modifier.heightIn(min = 32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.RemoveRedEye,
                                contentDescription = "抽出表示",
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (showExtractedRegion) "元の表示" else "抽出表示",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(start = 4.dp)
                            )
                        }
                    }

                    if (interactionMode == PointCloudRenderer.InteractionMode.MeasureVolume && onToggleVolumeOverlay != null) {
                        OutlinedButton(
                            onClick = onToggleVolumeOverlay,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            border = BorderStroke(1.dp, Color(0x66FFFFFF)),
                            modifier = Modifier.heightIn(min = 32.dp)
                        ) {
                            Icon(
                                imageVector = if (showVolumeOverlay) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = "結果表示",
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (showVolumeOverlay) "結果OFF" else "結果ON",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(start = 4.dp)
                            )
                        }
                    }


                    OutlinedButton(
                        onClick = onFinish,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        border = BorderStroke(1.dp, Color(0x99FFFFFF)),
                        modifier = Modifier.heightIn(min = 32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ArrowForward,
                            contentDescription = "終了",
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "終了",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }
                }
            }

            if (interactionMode == PointCloudRenderer.InteractionMode.MeasureVolume && volumeProgress != null) {
                val percent = (volumeProgress * 100f).coerceIn(0f, 100f)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        progress = percent / 100f,
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 3.dp
                    )
                    Text(
                        text = "体積計算中 ${"%.0f".format(percent)}%",
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            if (interactionMode == PointCloudRenderer.InteractionMode.MeasureVolume) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "地面オフセット: ${"%.2f".format(groundOffsetMeters)} m",
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = { onGroundOffsetDown?.invoke() },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            border = BorderStroke(1.dp, Color(0x66FFFFFF)),
                            modifier = Modifier.heightIn(min = 32.dp)
                        ) {
                            Text(text = "地面↓", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = { onGroundOffsetUp?.invoke() },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            border = BorderStroke(1.dp, Color(0x66FFFFFF)),
                            modifier = Modifier.heightIn(min = 32.dp)
                        ) {
                            Text(text = "地面↑", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = { onGroundOffsetReset?.invoke() },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            border = BorderStroke(1.dp, Color(0x66FFFFFF)),
                            modifier = Modifier.heightIn(min = 32.dp)
                        ) {
                            Text(text = "リセット", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ToolbarIconButton(
    active: Boolean,
    onClick: () -> Unit,
    icon: ImageVector,
    label: String
) {
    val containerColor = if (active) AccentGreen else Color(0x33222D3A)
    val contentColor = if (active) Color.White else Color(0xFFDEE2EB)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(1.dp, if (active) AccentGreen.copy(alpha = 0.8f) else Color(0x44FFFFFF)),
        modifier = Modifier
            .width(60.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 1.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(2.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                color = contentColor,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
fun CompactViewMenu(
    modifier: Modifier = Modifier,
    useRightHanded: Boolean,
    colorMode: ColorMode,
    extractedColorMode: ColorMode?,
    showExtractedColorControls: Boolean,
    onHandednessChanged: (Boolean) -> Unit,
    onPresetSelected: (PointCloudRenderer.CameraPreset) -> Unit,
    onColorModeSelected: (ColorMode) -> Unit,
    onExtractedColorModeSelected: (ColorMode?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.End
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0x33000000),
            border = BorderStroke(1.dp, Color(0x33FFFFFF)),
        ) {
            IconButton(onClick = { expanded = !expanded }) {
                Icon(imageVector = Icons.Default.Settings, contentDescription = "settings", tint = Color.White)
            }
        }

        AnimatedVisibility(visible = expanded) {
            ViewOptionsPanel(
                useRightHanded = useRightHanded,
                colorMode = colorMode,
                extractedColorMode = extractedColorMode,
                showExtractedColorControls = showExtractedColorControls,
                onHandednessChanged = onHandednessChanged,
                onPresetSelected = onPresetSelected,
                onColorModeSelected = onColorModeSelected,
                onExtractedColorModeSelected = onExtractedColorModeSelected,
            )
        }
    }
}

@Composable
fun ViewOptionsPanel(
    modifier: Modifier = Modifier,
    useRightHanded: Boolean,
    colorMode: ColorMode,
    extractedColorMode: ColorMode?,
    showExtractedColorControls: Boolean,
    onHandednessChanged: (Boolean) -> Unit,
    onPresetSelected: (PointCloudRenderer.CameraPreset) -> Unit,
    onColorModeSelected: (ColorMode) -> Unit,
    onExtractedColorModeSelected: (ColorMode?) -> Unit,
) {
    Surface(
        modifier = modifier,
        color = Color(0xF00B1220),
        shape = RoundedCornerShape(14.dp),
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, Color(0x33FFFFFF))
    ) {
        var activePreset by remember { mutableStateOf<PointCloudRenderer.CameraPreset?>(null) }

        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "座標系",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        ElevatedFilterChip(
                            modifier = Modifier.height(26.dp),
                            selected = useRightHanded,
                            onClick = { onHandednessChanged(true) },
                            label = {
                                Text("右手", style = MaterialTheme.typography.labelSmall)
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentGreen,
                                selectedLabelColor = Color.White,
                                containerColor = Color.Transparent,
                                labelColor = Color.White
                            )
                        )
                        ElevatedFilterChip(
                            modifier = Modifier.height(26.dp),
                            selected = !useRightHanded,
                            onClick = { onHandednessChanged(false) },
                            label = {
                                Text("左手", style = MaterialTheme.typography.labelSmall)
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentGreen,
                                selectedLabelColor = Color.White,
                                containerColor = Color.Transparent,
                                labelColor = Color.White
                            )
                        )
                    }
                }

                if (!showExtractedColorControls) {
                    Column(
                        modifier = Modifier.weight(1.2f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "カラー",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                        ColorModeChips(
                            selected = colorMode,
                            onSelected = onColorModeSelected,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "視点",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White
                )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(
                    PointCloudRenderer.CameraPreset.Iso   to "Iso",
                    PointCloudRenderer.CameraPreset.Bird  to "俯瞰",
                    PointCloudRenderer.CameraPreset.Front to "前",
                    PointCloudRenderer.CameraPreset.Back  to "後",
                    PointCloudRenderer.CameraPreset.Top   to "上",
                    PointCloudRenderer.CameraPreset.Bottom to "下",
                    PointCloudRenderer.CameraPreset.Left  to "左",
                    PointCloudRenderer.CameraPreset.Right to "右",
                ).forEach { (preset, label) ->
                    PresetChipCompact(
                        label = label,
                        active = activePreset == preset,
                        onClick = {
                            activePreset = preset
                            onPresetSelected(preset)
                        }
                    )
                }
            }
        }

        if (showExtractedColorControls) {
            Spacer(modifier = Modifier.height(6.dp))

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "抽出表示カラー",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ElevatedFilterChip(
                        modifier = Modifier.height(26.dp),
                        selected = extractedColorMode == null,
                        onClick = { onExtractedColorModeSelected(null) },
                        label = { Text("カスタム", style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentGreen,
                            selectedLabelColor = Color.White,
                            containerColor = Color.Transparent,
                            labelColor = Color.White
                        )
                    )
                    ElevatedFilterChip(
                        modifier = Modifier.height(26.dp),
                        selected = extractedColorMode == ColorMode.RGB,
                        onClick = { onExtractedColorModeSelected(ColorMode.RGB) },
                        label = { Text("RGB", style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentGreen,
                            selectedLabelColor = Color.White,
                            containerColor = Color.Transparent,
                            labelColor = Color.White
                        )
                    )
                    ElevatedFilterChip(
                        modifier = Modifier.height(26.dp),
                        selected = extractedColorMode == ColorMode.INTENSITY,
                        onClick = { onExtractedColorModeSelected(ColorMode.INTENSITY) },
                        label = { Text("反射", style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentGreen,
                            selectedLabelColor = Color.White,
                            containerColor = Color.Transparent,
                            labelColor = Color.White
                        )
                    )
                    ElevatedFilterChip(
                        modifier = Modifier.height(26.dp),
                        selected = extractedColorMode == ColorMode.HEIGHT,
                        onClick = { onExtractedColorModeSelected(ColorMode.HEIGHT) },
                        label = { Text("高さ", style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentGreen,
                            selectedLabelColor = Color.White,
                            containerColor = Color.Transparent,
                            labelColor = Color.White
                        )
                    )
                }
            }
        }
    }
}
}

@Composable
fun PresetChipCompact(
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = if (active) AccentGreen else Color.Transparent,
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, Color(0x55FFFFFF))
    ) {
        Text(
            text = label,
            modifier = Modifier
                .widthIn(min = 35.dp)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            color = Color.White,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelSmall
        )
    }
}
