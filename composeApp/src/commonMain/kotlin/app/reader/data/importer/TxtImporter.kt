package app.reader.data.importer

import app.reader.core.FileVault
import app.reader.core.decodeNovelText
import app.reader.domain.model.BookType

class TxtImporter(private val fileVault: FileVault) : BookImporter {

    override fun canHandle(fileName: String): Boolean =
        fileName.lowercase().endsWith(".txt")

    override suspend fun import(bookId: String, fileName: String, data: ByteArray): ImportResult {
        val dir = "$bookId/"
        val filePath = "${dir}source.txt"
        fileVault.write(filePath, data)

        val title = fileName.removeSuffix(".txt").removeSuffix(".TXT")
        return ImportResult(
            bookId = bookId,
            title = title,
            type = BookType.TXT,
            coverRelativePath = null,
            fileRelativePath = filePath,
            totalPages = estimatePages(data),
        )
    }

    // 粗略估算页数：每 2000 字符算一页
    private fun estimatePages(data: ByteArray): Int {
        val charCount = decodeNovelText(data).text.length
        return maxOf(1, (charCount + 1999) / 2000)
    }
}
