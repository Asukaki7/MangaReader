package app.reader.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect

enum class ReaderHapticType {
    LIGHT,
    MEDIUM,
}

interface ReaderDeviceController {
    fun setKeepScreenOn(enabled: Boolean)
    fun setScreenBrightness(brightness: Float?)
    fun performHaptic(type: ReaderHapticType)
}

@Composable
expect fun rememberReaderDeviceController(): ReaderDeviceController

@Composable
fun ReaderDeviceEffect(
    controller: ReaderDeviceController,
    keepScreenOn: Boolean,
    brightnessOverride: Float?,
) {
    SideEffect {
        controller.setKeepScreenOn(keepScreenOn)
        controller.setScreenBrightness(brightnessOverride)
    }

    DisposableEffect(controller) {
        onDispose {
            controller.setKeepScreenOn(false)
            controller.setScreenBrightness(null)
        }
    }
}
