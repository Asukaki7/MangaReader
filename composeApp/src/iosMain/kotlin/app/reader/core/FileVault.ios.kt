package app.reader.core

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.Foundation.NSData
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile
import platform.posix.memcpy

/**
 * iOS 宿主实现的文件操作。调用方在 IO dispatcher 执行，目录和字节格式继续沿用旧版。
 */
interface NativeFileBackend {
    fun write(path: String, data: NSData): Boolean
    fun read(path: String): NSData?
    fun delete(path: String): Boolean
    fun list(path: String): List<String>
    fun exists(path: String): Boolean
    fun absolutePath(path: String): String?
}

private var nativeFileBackend: NativeFileBackend? = null

// 由 AppDelegate 在启动 Koin 前安装。Kotlin 独立测试仍可直接创建文件仓库。
fun installNativeFileBackend(backend: NativeFileBackend) {
    nativeFileBackend = backend
}

actual fun createFileVault(): FileVault = IosFileVault(nativeFileBackend ?: KotlinFoundationFileBackend())

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private class IosFileVault(private val backend: NativeFileBackend) : FileVault {

    override suspend fun write(relativePath: String, data: ByteArray) {
        withContext(Dispatchers.IO) {
            val nativeData = if (data.isEmpty()) {
                NSData()
            } else {
                data.usePinned { pinned -> NSData.create(bytes = pinned.addressOf(0), length = data.size.toULong()) }
            }
            check(backend.write(relativePath, nativeData)) { "写入书籍文件失败" }
        }
    }

    override suspend fun read(relativePath: String): ByteArray? =
        withContext(Dispatchers.IO) { backend.read(relativePath)?.toReaderByteArray() }

    override suspend fun delete(relativePath: String): Boolean =
        withContext(Dispatchers.IO) { backend.delete(relativePath) }

    override suspend fun list(directory: String): List<String> =
        withContext(Dispatchers.IO) { backend.list(directory) }

    override fun absolutePath(relativePath: String): String =
        requireNotNull(backend.absolutePath(relativePath)) { "书籍文件路径无效" }

    override suspend fun exists(relativePath: String): Boolean =
        withContext(Dispatchers.IO) { backend.exists(relativePath) }
}

@OptIn(ExperimentalForeignApi::class)
internal fun NSData.toReaderByteArray(): ByteArray =
    ByteArray(length.toInt()).also { bytes ->
        if (bytes.isNotEmpty()) {
            bytes.usePinned { pinned -> memcpy(pinned.addressOf(0), this.bytes, length) }
        }
    }

@OptIn(ExperimentalForeignApi::class)
private class KotlinFoundationFileBackend : NativeFileBackend {
    private val manager = NSFileManager.defaultManager
    private val booksDir: String by lazy {
        val documents = manager.URLsForDirectory(NSDocumentDirectory, NSUserDomainMask).first() as NSURL
        val directory = requireNotNull(documents.path) + "/books"
        manager.createDirectoryAtPath(directory, true, null, null)
        directory
    }

    override fun write(path: String, data: NSData): Boolean {
        val destination = absolutePath(path)
        val parent = destination.substringBeforeLast('/')
        return manager.createDirectoryAtPath(parent, true, null, null) && data.writeToFile(destination, true)
    }

    override fun read(path: String): NSData? = NSData.dataWithContentsOfFile(absolutePath(path))
    override fun delete(path: String): Boolean = manager.removeItemAtPath(absolutePath(path), null)

    @Suppress("UNCHECKED_CAST")
    override fun list(path: String): List<String> =
        manager.contentsOfDirectoryAtPath(absolutePath(path), null) as? List<String> ?: emptyList()

    override fun absolutePath(path: String): String = "$booksDir/$path"
    override fun exists(path: String): Boolean = manager.fileExistsAtPath(absolutePath(path))
}
