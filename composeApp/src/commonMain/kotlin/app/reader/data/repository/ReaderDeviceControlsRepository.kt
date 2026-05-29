package app.reader.data.repository

import app.reader.core.FileVault
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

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
 * 复用 M3/M4 既有的 FileVault JSON 持久化策略；漫画与小说阅读器注入同一实例，
 * 保证两端设备控制偏好一致，并消除两个 Screen 的重复状态管理。
 */
class ReaderDeviceControlsRepository(
    private val fileVault: FileVault,
) {
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }
    private val mutex = Mutex()
    private val preferencesState = MutableStateFlow(ReaderDeviceControls())
    private var loaded = false

    fun observePreferences(): Flow<ReaderDeviceControls> = flow {
        ensureLoaded()
        emitAll(preferencesState.asStateFlow())
    }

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

    private suspend fun ensureLoaded() {
        if (loaded) return
        mutex.withLock {
            if (loaded) return@withLock
            preferencesState.value = readPreferences()
            loaded = true
        }
    }

    private suspend fun update(
        transform: (ReaderDeviceControls) -> ReaderDeviceControls,
    ) {
        mutex.withLock {
            if (!loaded) {
                preferencesState.value = readPreferences()
                loaded = true
            }
            val next = transform(preferencesState.value)
            fileVault.write(PREFERENCES_PATH, json.encodeToString(next).encodeToByteArray())
            preferencesState.value = next
        }
    }

    private suspend fun readPreferences(): ReaderDeviceControls {
        val bytes = fileVault.read(PREFERENCES_PATH) ?: return ReaderDeviceControls()
        return runCatching {
            json.decodeFromString<ReaderDeviceControls>(bytes.decodeToString())
        }.getOrDefault(ReaderDeviceControls())
    }
}
