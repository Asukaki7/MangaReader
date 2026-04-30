package app.reader.data.importer

import app.reader.domain.model.BookType

// 导入结果
data class ImportResult(
    val bookId: String,
    val title: String,
    val type: BookType,
    val coverRelativePath: String?,
    val fileRelativePath: String,
    val totalPages: Int,
)

// 各格式导入器的统一接口
interface BookImporter {
    fun canHandle(fileName: String): Boolean
    suspend fun import(bookId: String, fileName: String, data: ByteArray): ImportResult
}
