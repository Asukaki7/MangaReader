package app.reader.core

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@Composable
actual fun rememberReaderDeviceController(): ReaderDeviceController {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    return remember(activity) { AndroidReaderDeviceController(activity) }
}

private class AndroidReaderDeviceController(
    private val activity: Activity?,
) : ReaderDeviceController {

    override fun setKeepScreenOn(enabled: Boolean) {
        val window = activity?.window ?: return
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    override fun setScreenBrightness(brightness: Float?) {
        val window = activity?.window ?: return
        val attributes = window.attributes
        attributes.screenBrightness = brightness
            ?.coerceIn(0.05f, 1f)
            ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window.attributes = attributes
    }

    override fun performHaptic(type: ReaderHapticType) {
        val view = activity?.window?.decorView ?: return
        val feedbackConstant = when (type) {
            ReaderHapticType.LIGHT -> HapticFeedbackConstants.KEYBOARD_TAP
            ReaderHapticType.MEDIUM -> HapticFeedbackConstants.LONG_PRESS
        }
        view.performHapticFeedback(feedbackConstant)
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
