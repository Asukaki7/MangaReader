package app.reader.data.source

import androidx.compose.ui.graphics.ImageBitmap
import app.reader.core.FileVault
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import org.jetbrains.compose.resources.decodeToImageBitmap

private const val DEFAULT_MEMORY_CACHE_SIZE = 12
private const val DEFAULT_MAX_CONCURRENT_LOADS = 2
internal const val REMOTE_CACHE_ROOT = "remote-cache"

data class RemoteMangaImageCacheKey(
    val sourceId: String,
    val sourceBookId: String,
    val chapterId: String,
    val pageId: String,
    val fileName: String,
) {
    val relativePath: String
        get() = listOf(
            REMOTE_CACHE_ROOT,
            sourceId.safeCacheSegment(),
            sourceBookId.safeCacheSegment(),
            chapterId.safeCacheSegment(),
            "${pageId.safeCacheSegment()}-${fileName.safeCacheFileName()}",
        ).joinToString("/")
}

class RemoteMangaImageLoader(
    private val client: HttpClient,
    private val fileVault: FileVault,
    private val maxMemoryEntries: Int = DEFAULT_MEMORY_CACHE_SIZE,
    maxConcurrentLoads: Int = DEFAULT_MAX_CONCURRENT_LOADS,
    private val decode: (ByteArray) -> ImageBitmap = { bytes -> bytes.decodeToImageBitmap() },
    private val inFlightScope: CoroutineScope = CoroutineScope(SupervisorJob()),
) {
    private val mutex = Mutex()
    private val semaphore = Semaphore(maxConcurrentLoads.coerceAtLeast(1))
    private val memoryCache = mutableMapOf<String, ImageBitmap>()
    private val memoryOrder = mutableListOf<String>()
    private val inFlight = mutableMapOf<String, Deferred<ImageBitmap?>>()

    suspend fun load(
        key: RemoteMangaImageCacheKey,
        request: RemoteMangaImageRequest,
        forceRefresh: Boolean = false,
    ): ImageBitmap? {
        val cachePath = key.relativePath
        if (!forceRefresh) {
            memoryBitmap(cachePath)?.let { return it }
            diskBitmap(cachePath)?.let { bitmap ->
                rememberBitmap(cachePath, bitmap)
                return bitmap
            }
        }

        val deferred = mutex.withLock {
            inFlight[cachePath] ?: inFlightScope.async {
                loadFromNetwork(cachePath, request)
                    ?: diskBitmap(cachePath)?.also { rememberBitmap(cachePath, it) }
            }.also { created ->
                inFlight[cachePath] = created
                created.invokeOnCompletion {
                    // 去重任务由 loader 自己持有，调用方取消只停止等待，不应取消共享下载。
                    inFlightScope.launch {
                        mutex.withLock {
                            if (inFlight[cachePath] === created) {
                                inFlight.remove(cachePath)
                            }
                        }
                    }
                }
            }
        }
        return deferred.await()
    }

    /** UIKit 从原始缓存文件解码，沿用同一套鉴权请求、并发控制与磁盘缓存。 */
    internal suspend fun loadFilePath(
        key: RemoteMangaImageCacheKey,
        request: RemoteMangaImageRequest,
        forceRefresh: Boolean,
    ): String? {
        val path = key.relativePath
        if (forceRefresh || !fileVault.exists(path)) {
            // 文件可能已被缓存清理，内存位图命中不足以给 UIKit 提供可读路径。
            if (load(key, request, forceRefresh = true) == null || !fileVault.exists(path)) return null
        }
        return fileVault.absolutePath(path)
    }

    suspend fun prefetch(key: RemoteMangaImageCacheKey, request: RemoteMangaImageRequest) {
        load(key, request)
    }

    /**
     * 主动下载单页到离线缓存。只有图片可正常解码时才算成功，避免记录损坏响应。
     */
    suspend fun download(key: RemoteMangaImageCacheKey, request: RemoteMangaImageRequest): Boolean =
        load(key, request) != null

    suspend fun deleteChapter(sourceId: String, sourceBookId: String, chapterId: String) {
        deletePath(
            listOf(
                REMOTE_CACHE_ROOT,
                sourceId.safeCacheSegment(),
                sourceBookId.safeCacheSegment(),
                chapterId.safeCacheSegment(),
            ).joinToString("/"),
        )
    }

    suspend fun deleteBook(sourceId: String, sourceBookId: String) {
        deletePath(
            listOf(
                REMOTE_CACHE_ROOT,
                sourceId.safeCacheSegment(),
                sourceBookId.safeCacheSegment(),
            ).joinToString("/"),
        )
    }

    suspend fun clearCache() {
        val pendingLoads = mutex.withLock {
            val pending = inFlight.values.toList()
            memoryCache.clear()
            memoryOrder.clear()
            inFlight.clear()
            pending
        }
        pendingLoads.forEach { it.cancel() }
        pendingLoads.joinAll()
        fileVault.delete(REMOTE_CACHE_ROOT)
    }

    private suspend fun deletePath(path: String) {
        mutex.withLock {
            memoryCache.keys.filter { it.startsWith("$path/") }.forEach { memoryCache.remove(it) }
            memoryOrder.removeAll { it.startsWith("$path/") }
        }
        fileVault.delete(path)
    }

    private suspend fun loadFromNetwork(
        cachePath: String,
        request: RemoteMangaImageRequest,
    ): ImageBitmap? = try {
        val response = semaphore.withPermit {
            client.get(request.url) {
                request.headers.forEach { (name, value) ->
                    header(name, value)
                }
            }
        }
        if (response.status.value !in 200..299) {
            return null
        }
        val bytes = response.bodyAsBytes()
        fileVault.write(cachePath, bytes)
        decode(bytes).also { rememberBitmap(cachePath, it) }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private suspend fun diskBitmap(cachePath: String): ImageBitmap? =
        try {
            fileVault.read(cachePath)?.let(decode)
        } catch (_: Exception) {
            null
        }

    private suspend fun memoryBitmap(cachePath: String): ImageBitmap? =
        mutex.withLock {
            memoryCache[cachePath]?.also {
                memoryOrder.remove(cachePath)
                memoryOrder += cachePath
            }
        }

    private suspend fun rememberBitmap(cachePath: String, bitmap: ImageBitmap) {
        mutex.withLock {
            memoryCache[cachePath] = bitmap
            memoryOrder.remove(cachePath)
            memoryOrder += cachePath
            while (memoryOrder.size > maxMemoryEntries.coerceAtLeast(1)) {
                val eldest = memoryOrder.removeAt(0)
                memoryCache.remove(eldest)
            }
        }
    }
}

internal fun String.safeCacheSegment(): String =
    replace(Regex("""[\\/:*?"<>|]"""), "_")
        .replace(Regex("""\s+"""), "_")
        .take(80)
        .ifBlank { "unknown" }

private fun String.safeCacheFileName(): String =
    substringBefore('?')
        .substringAfterLast('/')
        .safeCacheSegment()
