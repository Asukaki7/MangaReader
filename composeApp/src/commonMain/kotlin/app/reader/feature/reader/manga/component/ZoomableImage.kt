package app.reader.feature.reader.manga.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch

private const val MIN_SCALE = 1f
private const val MAX_SCALE = 5f
private const val DOUBLE_TAP_SCALE = 2.5f

@Composable
fun ZoomableImage(
    onTap: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val scope = rememberCoroutineScope()
    val scaleAnimatable = remember { Animatable(1f) }
    val offsetAnimatable = remember { Animatable(Offset.Zero, Offset.VectorConverter) }

    val transformableState = rememberTransformableState { zoomChange, panChange, _ ->
        val newScale = (scale * zoomChange).coerceIn(MIN_SCALE, MAX_SCALE)
        val newOffset = if (newScale > 1f) offset + panChange else Offset.Zero
        scale = newScale
        offset = newOffset
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { if (scale <= 1.01f) onTap() },
                    onDoubleTap = {
                        scope.launch {
                            val targetScale = if (scale > 1.01f) MIN_SCALE else DOUBLE_TAP_SCALE
                            val targetOffset = if (targetScale == MIN_SCALE) Offset.Zero else offset
                            launch { scaleAnimatable.snapTo(scale); scaleAnimatable.animateTo(targetScale) }
                            launch { offsetAnimatable.snapTo(offset); offsetAnimatable.animateTo(targetOffset) }
                            scale = targetScale
                            offset = targetOffset
                        }
                    },
                )
            }
            .transformable(
                state = transformableState,
                canPan = { scale > 1.01f },
            )
            .graphicsLayer {
                val displayScale = if (scaleAnimatable.isRunning) scaleAnimatable.value else scale
                val displayOffset = if (offsetAnimatable.isRunning) offsetAnimatable.value else offset
                scaleX = displayScale
                scaleY = displayScale
                translationX = displayOffset.x
                translationY = displayOffset.y
            },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
