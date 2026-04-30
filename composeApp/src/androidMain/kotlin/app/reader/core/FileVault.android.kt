package app.reader.core

import android.content.Context
import app.reader.data.db.appContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

actual fun createFileVault(): FileVault = AndroidFileVault(appContext)

class AndroidFileVault(context: Context) : FileVault {

    private val booksDir = File(context.filesDir, "books").also { it.mkdirs() }

    override suspend fun write(relativePath: String, data: ByteArray) {
        withContext(Dispatchers.IO) {
            val file = resolve(relativePath)
            file.parentFile?.mkdirs()
            file.writeBytes(data)
        }
    }

    override suspend fun read(relativePath: String): ByteArray? {
        return withContext(Dispatchers.IO) {
            val file = resolve(relativePath)
            if (file.exists()) file.readBytes() else null
        }
    }

    override suspend fun delete(relativePath: String): Boolean {
        return withContext(Dispatchers.IO) {
            val file = resolve(relativePath)
            if (file.isDirectory) file.deleteRecursively() else file.delete()
        }
    }

    override suspend fun list(directory: String): List<String> {
        return withContext(Dispatchers.IO) {
            val dir = resolve(directory)
            dir.listFiles()?.map { it.name } ?: emptyList()
        }
    }

    override fun absolutePath(relativePath: String): String = resolve(relativePath).absolutePath

    override suspend fun exists(relativePath: String): Boolean {
        return withContext(Dispatchers.IO) { resolve(relativePath).exists() }
    }

    private fun resolve(relativePath: String) = File(booksDir, relativePath)
}
