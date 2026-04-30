package app.reader.data.importer

import app.reader.core.FileVault
import app.reader.core.PdfPageRenderer
import app.reader.core.createPdfRenderer
import app.reader.domain.model.BookType

class PdfImporter(private val fileVault: FileVault) : BookImporter {

    override fun canHandle(fileName: String): Boolean =
        fileName.lowercase().endsWith(".pdf")

    override suspend fun import(bookId: String, fileName: String, data: ByteArray): ImportResult {
        val dir = "$bookId/"
        val filePath = "${dir}source.pdf"
        fileVault.write(filePath, data)

        // 提取封面和页数
        var coverPath: String? = null
        var pageCount = 0
        val renderer: PdfPageRenderer? = createPdfRenderer(data)
        if (renderer != null) {
            pageCount = renderer.pageCount
            val coverBitmap = renderer.renderPage(0, 300)
            if (coverBitmap != null) {
                coverPath = "${dir}cover.png"
                val coverBytes = encodeBitmapToPng(coverBitmap)
                if (coverBytes != null) {
                    fileVault.write(coverPath, coverBytes)
                } else {
                    coverPath = null
                }
            }
            renderer.close()
        }

        val title = fileName.removeSuffix(".pdf").removeSuffix(".PDF")
        return ImportResult(
            bookId = bookId,
            title = title,
            type = BookType.PDF,
            coverRelativePath = coverPath,
            fileRelativePath = filePath,
            totalPages = pageCount,
        )
    }
}
