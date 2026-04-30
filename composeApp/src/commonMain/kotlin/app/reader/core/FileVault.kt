package app.reader.core

// 文件保险库：管理书籍文件的存储
// 所有路径均为相对路径，实际存储在平台特定的 books/ 目录下
interface FileVault {
    suspend fun write(relativePath: String, data: ByteArray)
    suspend fun read(relativePath: String): ByteArray?
    suspend fun delete(relativePath: String): Boolean
    suspend fun list(directory: String): List<String>
    fun absolutePath(relativePath: String): String
    suspend fun exists(relativePath: String): Boolean
}

expect fun createFileVault(): FileVault
