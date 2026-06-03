package app.reader.data.repository

import app.reader.core.FileVault
import kotlinx.serialization.Serializable
import kotlinx.serialization.serializer

private const val PREFERENCES_PATH = "_settings/reader_device_controls.json"

/** 阅读器设备控制偏好：屏幕常亮与自定义亮度。漫画与小说阅读器共享同一份。 */
@Serializable
data class ReaderDeviceControls(
    val keepScreenOn: Boolean = true,
    val brightnessOverrideEnabled: Boolean = false,
    val brightness: Float = 0.75f,
)

/**
 * 设备控制偏好仓库。
 *
 * 将常亮 / 自定义亮度从 Screen 层的临时状态提升为跨会话持久化偏好，
 * 漫画与小说阅读器注入同一实例，保证两端设备控制偏好一致。
 */
class ReaderDeviceControlsRepository(
    fileVault: FileVault,
) : JsonPreferencesRepository<ReaderDeviceControls>(
    fileVault = fileVault,
    path = PREFERENCES_PATH,
    serializer = serializer(),
    default = ReaderDeviceControls(),
) {
    suspend fun setKeepScreenOn(enabled: Boolean) {
        update { it.copy(keepScreenOn = enabled) }
    }

    suspend fun setBrightnessOverrideEnabled(enabled: Boolean) {
        update { it.copy(brightnessOverrideEnabled = enabled) }
    }

    /** 调整亮度时自动开启自定义亮度，与底栏 Slider 的交互预期一致。 */
    suspend fun setBrightness(value: Float) {
        update {
            it.copy(
                brightness = value.coerceIn(0.05f, 1f),
                brightnessOverrideEnabled = true,
            )
        }
    }
}
