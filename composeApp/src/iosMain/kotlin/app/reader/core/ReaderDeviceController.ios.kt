package app.reader.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import platform.UIKit.UIApplication
import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle
import platform.UIKit.UIScreen

@Composable
actual fun rememberReaderDeviceController(): ReaderDeviceController =
    remember { IosReaderDeviceController() }

private class IosReaderDeviceController : ReaderDeviceController {
    // 仅在自定义亮度生效期间持有"进入前的系统亮度"，用于关闭时恢复一次。
    // 未开启自定义亮度时为 null，表示完全不干预系统亮度。
    private var savedBrightness: Double? = null

    override fun setKeepScreenOn(enabled: Boolean) {
        UIApplication.sharedApplication.idleTimerDisabled = enabled
    }

    override fun setScreenBrightness(brightness: Float?) {
        if (brightness != null) {
            // 首次开启自定义亮度时记录当前系统亮度，以便关闭后恢复。
            if (savedBrightness == null) {
                savedBrightness = UIScreen.mainScreen.brightness
            }
            UIScreen.mainScreen.brightness = brightness.coerceIn(0.05f, 1f).toDouble()
        } else {
            // 关闭自定义亮度：仅在曾覆盖过时恢复一次，之后不再写 UIScreen.brightness，
            // 让用户可以正常通过控制中心 / 自动亮度调节屏幕（修复 iOS 亮度被锁死问题）。
            savedBrightness?.let {
                UIScreen.mainScreen.brightness = it
                savedBrightness = null
            }
        }
    }

    override fun performHaptic(type: ReaderHapticType) {
        val style = when (type) {
            ReaderHapticType.LIGHT -> UIImpactFeedbackStyle.UIImpactFeedbackStyleLight
            ReaderHapticType.MEDIUM -> UIImpactFeedbackStyle.UIImpactFeedbackStyleMedium
        }
        UIImpactFeedbackGenerator(style = style).apply {
            prepare()
            impactOccurred()
        }
    }
}
