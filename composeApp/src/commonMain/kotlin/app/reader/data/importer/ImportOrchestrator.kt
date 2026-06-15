package app.reader.data.importer

import app.reader.data.db.entity.BookEntity
import app.reader.data.repository.BookRepository
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

class ImportOrchestrator(
    private val importers: List<BookImporter>,
    private val imageFolderImporter: ImageFolderImporter,
    private val repository: BookRepository,
) {
    data class SourceRef(
        val sourceId: String,
        val sourceBookId: String,
        val sourceUrl: String? = null,
    )

    @OptIn(ExperimentalUuidApi::class)
    suspend fun import(
        fileName: String,
        data: ByteArray,
        sourceRef: SourceRef? = null,
    ): Result<ImportResult> {
        currentCoroutineContext().ensureActive()

        val importer = importers.firstOrNull { it.canHandle(fileName) }
            ?: return Result.failure(IllegalArgumentException("不支持的文件格式: $fileName"))

        val bookId = Uuid.random().toString()
        return try {
            val result = importer.import(bookId, fileName, data)
            saveBook(result, sourceRef)
            Result.success(result)
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            Result.failure(e)
        }
    }

    /** 批量导入多张图片为一本漫画 */
    @OptIn(ExperimentalUuidApi::class)
    suspend fun importImages(
        files: List<Pair<String, ByteArray>>,
        folderName: String,
        sourceRef: SourceRef? = null,
    ): Result<ImportResult> {
        currentCoroutineContext().ensureActive()

        val bookId = Uuid.random().toString()
        return try {
            val result = imageFolderImporter.importMultiple(bookId, folderName, files)
            saveBook(result, sourceRef)
            Result.success(result)
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            Result.failure(e)
        }
    }

    private suspend fun saveBook(result: ImportResult, sourceRef: SourceRef?) {
        val now = currentTimeMillis()
        val entity = BookEntity(
            id = result.bookId,
            title = result.title,
            type = result.type.name,
            coverPath = result.coverRelativePath,
            filePath = result.fileRelativePath,
            totalPages = result.totalPages,
            addedAt = now,
            lastReadAt = 0L,
            sourceId = sourceRef?.sourceId,
            sourceBookId = sourceRef?.sourceBookId,
            sourceUrl = sourceRef?.sourceUrl,
        )
        repository.insertBook(entity)
    }
}

expect fun currentTimeMillis(): Long
