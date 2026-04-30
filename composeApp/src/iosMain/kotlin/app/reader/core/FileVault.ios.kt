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

actual fun createFileVault(): FileVault = IosFileVault()

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class IosFileVault : FileVault {

    private val booksDir: String by lazy {
        val paths = NSFileManager.defaultManager.URLsForDirectory(
            NSDocumentDirectory,
            NSUserDomainMask,
        )
        val documentsUrl = paths.first() as NSURL
        val base = documentsUrl.path + "/books"
        NSFileManager.defaultManager.createDirectoryAtPath(base, true, null, null)
        base
    }

    override suspend fun write(relativePath: String, data: ByteArray) {
        withContext(Dispatchers.IO) {
            val path = resolve(relativePath)
            val parent = path.substringBeforeLast('/')
            NSFileManager.defaultManager.createDirectoryAtPath(parent, true, null, null)
            val nsData = data.usePinned { pinned ->
                NSData.create(bytes = pinned.addressOf(0), length = data.size.toULong())
            }
            nsData.writeToFile(path, true)
        }
    }

    override suspend fun read(relativePath: String): ByteArray? {
        return withContext(Dispatchers.IO) {
            val path = resolve(relativePath)
            val nsData = NSData.dataWithContentsOfFile(path) ?: return@withContext null
            val size = nsData.length.toInt()
            if (size == 0) return@withContext ByteArray(0)
            ByteArray(size).also { bytes ->
                bytes.usePinned { pinned ->
                    memcpy(pinned.addressOf(0), nsData.bytes, nsData.length)
                }
            }
        }
    }

    override suspend fun delete(relativePath: String): Boolean {
        return withContext(Dispatchers.IO) {
            val path = resolve(relativePath)
            NSFileManager.defaultManager.removeItemAtPath(path, null)
        }
    }

    override suspend fun list(directory: String): List<String> {
        return withContext(Dispatchers.IO) {
            val path = resolve(directory)
            @Suppress("UNCHECKED_CAST")
            (NSFileManager.defaultManager.contentsOfDirectoryAtPath(path, null) as? List<String>)
                ?: emptyList()
        }
    }

    override fun absolutePath(relativePath: String): String = resolve(relativePath)

    override suspend fun exists(relativePath: String): Boolean {
        return withContext(Dispatchers.IO) {
            NSFileManager.defaultManager.fileExistsAtPath(resolve(relativePath))
        }
    }

    private fun resolve(relativePath: String): String = "$booksDir/$relativePath"
}
