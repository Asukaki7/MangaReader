package app.reader.data.repository

import app.reader.core.FileVault
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/**
 * 基于 FileVault JSON 的偏好仓库基类。
 *
 * 收敛常亮/亮度、漫画阅读模式、小说排版三处偏好共用的持久化模板：
 * 单文件 JSON、Mutex 串行写、StateFlow 响应式读、首次访问懒加载。
 * 子类只需提供文件路径、序列化器与默认值，并暴露各自的 setXxx（内部调用 [update]）。
 */
abstract class JsonPreferencesRepository<T : Any>(
    private val fileVault: FileVault,
    private val path: String,
    private val serializer: KSerializer<T>,
    private val default: T,
) {
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }
    private val mutex = Mutex()
    private val preferencesState = MutableStateFlow(default)
    private var loaded = false

    fun observePreferences(): Flow<T> = flow {
        ensureLoaded()
        emitAll(preferencesState.asStateFlow())
    }

    suspend fun getPreferences(): T {
        ensureLoaded()
        return preferencesState.value
    }

    /** 在串行锁内读取-变换-写盘-更新内存，供子类的 setXxx 调用。 */
    protected suspend fun update(transform: (T) -> T) {
        mutex.withLock {
            if (!loaded) {
                preferencesState.value = readPreferences()
                loaded = true
            }
            val next = transform(preferencesState.value)
            fileVault.write(path, json.encodeToString(serializer, next).encodeToByteArray())
            preferencesState.value = next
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

    private suspend fun readPreferences(): T {
        val bytes = fileVault.read(path) ?: return default
        return runCatching {
            json.decodeFromString(serializer, bytes.decodeToString())
        }.getOrDefault(default)
    }
}
