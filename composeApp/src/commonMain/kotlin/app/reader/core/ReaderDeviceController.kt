package app.reader.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect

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

/**
 * 将常亮 / 亮度偏好下发到设备。
 *
 * 用 LaunchedEffect 仅在 keepScreenOn / brightnessOverride 真正变化时调用平台 API，
 * 而非每次重组都写一次——后者是 iOS 上"未开自定义亮度却把系统亮度锁回快照值、
 * 用户无法用控制中心调节"的根因。离开阅读器时由 onDispose 复位：关闭常亮、放弃自定义亮度。
 */
@Composable
fun ReaderDeviceEffect(
    controller: ReaderDeviceController,
    keepScreenOn: Boolean,
    brightnessOverride: Float?,
) {
    LaunchedEffect(controller, keepScreenOn) {
        controller.setKeepScreenOn(keepScreenOn)
    }

    LaunchedEffect(controller, brightnessOverride) {
        controller.setScreenBrightness(brightnessOverride)
    }

    DisposableEffect(controller) {
        onDispose {
            controller.setKeepScreenOn(false)
            controller.setScreenBrightness(null)
        }
    }
}
