package app.reader.data.importer

import app.reader.core.FileVault
import app.reader.domain.model.BookType

class ImageFolderImporter(private val fileVault: FileVault) : BookImporter {

    private val imageExtensions = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp")

    override fun canHandle(fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return ext in imageExtensions
    }

    override suspend fun import(bookId: String, fileName: String, data: ByteArray): ImportResult {
        val dir = "$bookId/"
        val ext = fileName.substringAfterLast('.', "png").lowercase()
        val filePath = "${dir}page_001.$ext"
        fileVault.write(filePath, data)

        val coverPath = "${dir}cover.$ext"
        fileVault.write(coverPath, data)

        val title = fileName.substringBeforeLast('.')
        return ImportResult(
            bookId = bookId,
            title = title,
            type = BookType.IMAGE_FOLDER,
            coverRelativePath = coverPath,
            fileRelativePath = dir,
            totalPages = 1,
        )
    }

    /**
     * 批量导入多张图片为一本漫画。
     * @param files 文件名 → 字节数据，按文件名排序后写入 page_0001.ext ... page_NNNN.ext
     */
    suspend fun importMultiple(
        bookId: String,
        title: String,
        files: List<Pair<String, ByteArray>>,
    ): ImportResult {
        require(files.isNotEmpty()) { "至少需要一张图片" }

        val dir = "$bookId/"
        val sorted = files.sortedBy { it.first.lowercase() }

        // 首图作为封面
        val firstExt = sorted.first().first.substringAfterLast('.', "png").lowercase()
        val coverPath = "${dir}cover.$firstExt"
        fileVault.write(coverPath, sorted.first().second)

        // 按序写入每一页
        sorted.forEachIndexed { index, (name, data) ->
            val ext = name.substringAfterLast('.', "png").lowercase()
            val pagePath = "${dir}page_${(index + 1).toString().padStart(4, '0')}.$ext"
            fileVault.write(pagePath, data)
        }

        return ImportResult(
            bookId = bookId,
            title = title,
            type = BookType.IMAGE_FOLDER,
            coverRelativePath = coverPath,
            fileRelativePath = dir,
            totalPages = sorted.size,
        )
    }
}
