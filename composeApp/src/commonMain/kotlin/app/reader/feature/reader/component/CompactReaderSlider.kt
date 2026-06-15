package app.reader.feature.reader.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * 阅读器沉浸式蒙层专用的紧凑滑块。
 *
 * Material 默认 Slider 会保留较大的触控与视觉高度，放在阅读页底栏会把蒙层撑得过高；
 * 这里保留点击 / 横向拖动能力，用更细的轨道和更小的圆形 thumb 降低视觉占用。
 */
@Composable
fun CompactReaderSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    activeColor: Color,
    inactiveColor: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    thumbColor: Color = activeColor,
) {
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val safeValue = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val span = valueRange.endInclusive - valueRange.start
    val progress = if (span <= 0f) {
        0f
    } else {
        ((safeValue - valueRange.start) / span).coerceIn(0f, 1f)
    }
    val resolvedActiveColor = if (enabled) activeColor else activeColor.copy(alpha = 0.35f)
    val resolvedInactiveColor = if (enabled) inactiveColor else inactiveColor.copy(alpha = 0.18f)
    val resolvedThumbColor = if (enabled) thumbColor else thumbColor.copy(alpha = 0.42f)
    val thumbRadiusPx = with(LocalDensity.current) { 6.dp.toPx() }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .pointerInput(enabled, valueRange.start, valueRange.endInclusive, thumbRadiusPx) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    latestOnValueChange(
                        down.position.x.toSliderValue(size.width.toFloat(), thumbRadiusPx, valueRange),
                    )
                    horizontalDrag(down.id) { change ->
                        change.consume()
                        latestOnValueChange(
                            change.position.x.toSliderValue(size.width.toFloat(), thumbRadiusPx, valueRange),
                        )
                    }
                }
            },
    ) {
        val thumbRadius = thumbRadiusPx
        val trackHeight = 4.dp.toPx()
        val centerY = size.height / 2f
        val trackStart = thumbRadius.coerceAtMost(size.width / 2f)
        val trackEnd = (size.width - thumbRadius).coerceAtLeast(trackStart)
        val trackWidth = (trackEnd - trackStart).coerceAtLeast(0f)
        val activeWidth = trackWidth * progress
        val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)

        drawRoundRect(
            color = resolvedInactiveColor,
            topLeft = Offset(trackStart, centerY - trackHeight / 2f),
            size = Size(trackWidth, trackHeight),
            cornerRadius = corner,
        )
        drawRoundRect(
            color = resolvedActiveColor,
            topLeft = Offset(trackStart, centerY - trackHeight / 2f),
            size = Size(activeWidth, trackHeight),
            cornerRadius = corner,
        )
        drawCircle(
            color = resolvedThumbColor,
            radius = thumbRadius,
            center = Offset(trackStart + activeWidth, centerY),
        )
    }
}

private fun Float.toSliderValue(
    width: Float,
    thumbRadius: Float,
    range: ClosedFloatingPointRange<Float>,
): Float {
    val min = range.start
    val max = range.endInclusive
    if (width <= 0f || max <= min) return min

    val trackStart = thumbRadius.coerceAtMost(width / 2f)
    val trackEnd = (width - thumbRadius).coerceAtLeast(trackStart)
    val trackWidth = (trackEnd - trackStart).coerceAtLeast(1f)
    val progress = ((coerceIn(trackStart, trackEnd) - trackStart) / trackWidth).coerceIn(0f, 1f)
    return min + (max - min) * progress
}
