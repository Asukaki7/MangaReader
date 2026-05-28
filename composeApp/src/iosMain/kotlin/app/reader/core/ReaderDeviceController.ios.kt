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
    private val originalBrightness = UIScreen.mainScreen.brightness

    override fun setKeepScreenOn(enabled: Boolean) {
        UIApplication.sharedApplication.idleTimerDisabled = enabled
    }

    override fun setScreenBrightness(brightness: Float?) {
        UIScreen.mainScreen.brightness = brightness
            ?.coerceIn(0.05f, 1f)
            ?.toDouble()
            ?: originalBrightness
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
