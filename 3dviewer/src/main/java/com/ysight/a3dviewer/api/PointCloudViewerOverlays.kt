package com.ysight.a3dviewer.api

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
fun MeasurementOverlay(
    text: String?,
    position: Pair<Float, Float>?,
    density: Density,
    overlaySize: IntSize,
    onSizeChanged: (IntSize) -> Unit,
    textSize: IntSize,
    backgroundColor: Color,
    textColor: Color = Color.Black,
) {
    if (position != null && text != null) {
        val offset = with(density) {
            val xPx = position.first * overlaySize.width
            val yPx = position.second * overlaySize.height
            IntOffset(
                (xPx - textSize.width / 2f).roundToInt(),
                (yPx - textSize.height / 2f).roundToInt()
            )
        }

        Surface(
            modifier = Modifier
                .onSizeChanged { onSizeChanged(it) }
                .offset { offset },
            color = backgroundColor,
            shape = RoundedCornerShape(4.dp),
            border = BorderStroke(1.dp, Color.Black)
        ) {
            Text(
                text = text,
                color = textColor,
                modifier = Modifier
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}
