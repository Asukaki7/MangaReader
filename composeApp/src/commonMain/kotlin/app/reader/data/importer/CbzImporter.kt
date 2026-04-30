package app.reader.data.importer

import app.reader.core.FileVault
import app.reader.domain.model.BookType

class CbzImporter(private val fileVault: FileVault) : BookImporter {

    private val imageExtensions = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp")

    override fun canHandle(fileName: String): Boolean {
        val ext = fileName.lowercase()
        return ext.endsWith(".cbz") || ext.endsWith(".zip")
    }

    override suspend fun import(bookId: String, fileName: String, data: ByteArray): ImportResult {
        val dir = "$bookId/"
        val archivePath = "${dir}source.cbz"
        fileVault.write(archivePath, data)

        // 解压 ZIP 中的图片文件
        val entries = extractZipEntries(data)
        val imageEntries = entries
            .filter { (name, _) ->
                val ext = name.substringAfterLast('.', "").lowercase()
                ext in imageExtensions && !name.startsWith("__MACOSX")
            }
            .sortedBy { (name, _) -> name.lowercase() }

        var coverPath: String? = null
        imageEntries.forEachIndexed { index, (entryName, entryData) ->
            val ext = entryName.substringAfterLast('.', "jpg")
            val pagePath = "${dir}page_${(index + 1).toString().padStart(4, '0')}.$ext"
            fileVault.write(pagePath, entryData)
            if (index == 0) {
                coverPath = "${dir}cover.$ext"
                fileVault.write(coverPath, entryData)
            }
        }

        val title = fileName
            .removeSuffix(".cbz").removeSuffix(".CBZ")
            .removeSuffix(".zip").removeSuffix(".ZIP")

        return ImportResult(
            bookId = bookId,
            title = title,
            type = BookType.CBZ,
            coverRelativePath = coverPath,
            fileRelativePath = dir,
            totalPages = imageEntries.size,
        )
    }
}

// ZIP 解压：使用纯 Kotlin 实现简单的 ZIP 解析
expect fun extractZipEntries(data: ByteArray): List<Pair<String, ByteArray>>
