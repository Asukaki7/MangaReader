package app.reader.data.importer

import app.reader.core.FileVault
import app.reader.data.db.entity.BookEntity
import app.reader.data.db.entity.ChapterEntity
import app.reader.data.repository.BookRepository
import app.reader.domain.model.BookType
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

class ImportOrchestrator(
    private val importers: List<BookImporter>,
    private val imageFolderImporter: ImageFolderImporter,
    private val repository: BookRepository,
    private val fileVault: FileVault,
) {
    data class SourceRef(
        val sourceId: String,
        val sourceBookId: String,
        val sourceUrl: String? = null,
    )

    data class TextChapter(
        val id: String,
        val title: String,
        val body: String,
    )

    data class ImageChapter(
        val id: String,
        val title: String,
        val pages: List<Pair<String, ByteArray>>,
    )

    data class RemoteMangaChapter(
        val id: String,
        val title: String,
        val pageCountHint: Int = 0,
    )

    @OptIn(ExperimentalUuidApi::class)
    suspend fun import(
        fileName: String,
        data: ByteArray,
        sourceRef: SourceRef? = null,
        coverPathOverride: String? = null,
    ): Result<ImportResult> {
        currentCoroutineContext().ensureActive()

        val importer = importers.firstOrNull { it.canHandle(fileName) }
            ?: return Result.failure(IllegalArgumentException("不支持的文件格式: $fileName"))

        val bookId = Uuid.random().toString()
        return try {
            val result = importer.import(bookId, fileName, data)
            saveBook(result, sourceRef, coverPathOverride)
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
        coverPathOverride: String? = null,
    ): Result<ImportResult> {
        currentCoroutineContext().ensureActive()

        val bookId = Uuid.random().toString()
        return try {
            val result = imageFolderImporter.importMultiple(bookId, folderName, files)
            saveBook(result, sourceRef, coverPathOverride)
            Result.success(result)
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            Result.failure(e)
        }
    }

    /**
     * 导入远程书源的章节化小说。
     *
     * 本地 TXT 仍走 [TxtImporter] 的单文件路径；远程站点通常已经有稳定目录，
     * 直接拆章落库能让阅读器按章节恢复进度、分页和书签。
     */
    @OptIn(ExperimentalUuidApi::class)
    suspend fun importTextChapters(
        title: String,
        chapters: List<TextChapter>,
        sourceRef: SourceRef? = null,
        coverPathOverride: String? = null,
    ): Result<ImportResult> {
        currentCoroutineContext().ensureActive()
        val validChapters = chapters.filter { it.title.isNotBlank() && it.body.isNotBlank() }
        if (validChapters.isEmpty()) {
            return Result.failure(IllegalArgumentException("没有可导入的小说章节"))
        }

        val bookId = Uuid.random().toString()
        return try {
            val chapterEntities = validChapters.mapIndexed { index, chapter ->
                currentCoroutineContext().ensureActive()
                val filePath = "$bookId/chapters/${chapterFileName(index, chapter)}"
                fileVault.write(filePath, chapter.body.encodeToByteArray())
                ChapterEntity(
                    id = "$bookId:$index:${chapter.id.ifBlank { chapter.title }.safePathSegment()}",
                    bookId = bookId,
                    title = chapter.title,
                    index = index,
                    filePath = filePath,
                    pageCount = estimateTextPages(chapter.body),
                )
            }
            val totalPages = chapterEntities.sumOf { it.pageCount }.coerceAtLeast(1)
            val result = ImportResult(
                bookId = bookId,
                title = title.ifBlank { "未命名小说" },
                type = BookType.TXT,
                coverRelativePath = null,
                fileRelativePath = chapterEntities.first().filePath,
                totalPages = totalPages,
            )
            saveBook(result, sourceRef, coverPathOverride)
            repository.insertChapters(chapterEntities)
            Result.success(result)
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            Result.failure(e)
        }
    }

    /**
     * 导入远程书源的章节化漫画。
     *
     * 每章独立成目录，阅读器按章节目录列举 page_* 图片；这样目录、进度、书签都能按章节隔离。
     */
    @OptIn(ExperimentalUuidApi::class)
    suspend fun importImageChapters(
        title: String,
        chapters: List<ImageChapter>,
        sourceRef: SourceRef? = null,
        coverPathOverride: String? = null,
    ): Result<ImportResult> {
        currentCoroutineContext().ensureActive()
        val validChapters = chapters.filter { it.title.isNotBlank() && it.pages.isNotEmpty() }
        if (validChapters.isEmpty()) {
            return Result.failure(IllegalArgumentException("没有可导入的漫画章节"))
        }

        val bookId = Uuid.random().toString()
        return try {
            var coverPath: String? = null
            val chapterEntities = validChapters.mapIndexed { chapterIndex, chapter ->
                currentCoroutineContext().ensureActive()
                val chapterDir = "$bookId/chapters/${chapterDirectoryName(chapterIndex, chapter)}"
                val sortedPages = chapter.pages.sortedBy { it.first.lowercase() }
                sortedPages.forEachIndexed { pageIndex, (name, data) ->
                    currentCoroutineContext().ensureActive()
                    val ext = name.substringAfterLast('.', "jpg").lowercase()
                    val pagePath = "$chapterDir/page_${(pageIndex + 1).toString().padStart(4, '0')}.$ext"
                    fileVault.write(pagePath, data)
                    if (coverPath == null) {
                        val resolvedCoverPath = "$bookId/cover.$ext"
                        coverPath = resolvedCoverPath
                        fileVault.write(resolvedCoverPath, data)
                    }
                }
                ChapterEntity(
                    id = "$bookId:$chapterIndex:${chapter.id.ifBlank { chapter.title }.safePathSegment()}",
                    bookId = bookId,
                    title = chapter.title,
                    index = chapterIndex,
                    filePath = chapterDir,
                    pageCount = sortedPages.size,
                )
            }
            val totalPages = chapterEntities.sumOf { it.pageCount }.coerceAtLeast(1)
            val result = ImportResult(
                bookId = bookId,
                title = title.ifBlank { "未命名漫画" },
                type = BookType.IMAGE_FOLDER,
                coverRelativePath = coverPath,
                fileRelativePath = chapterEntities.first().filePath,
                totalPages = totalPages,
            )
            saveBook(result, sourceRef, coverPathOverride)
            repository.insertChapters(chapterEntities)
            Result.success(result)
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            Result.failure(e)
        }
    }

    /** 导入远程漫画快照：只保存书籍和章节索引，不在导入阶段请求任何图片资源。 */
    @OptIn(ExperimentalUuidApi::class)
    suspend fun importRemoteMangaSnapshot(
        title: String,
        chapters: List<RemoteMangaChapter>,
        sourceRef: SourceRef,
        coverPathOverride: String? = null,
        onProgress: (ImportProgress) -> Unit = {},
    ): Result<ImportResult> {
        currentCoroutineContext().ensureActive()
        val validChapters = chapters.filter { it.title.isNotBlank() && it.id.isNotBlank() }
        if (validChapters.isEmpty()) {
            return Result.failure(IllegalArgumentException("没有可导入的漫画章节"))
        }

        val bookId = Uuid.random().toString()
        return try {
            val hintedPageCount = validChapters.sumOf { it.pageCountHint.coerceAtLeast(0) }.coerceAtLeast(1)
            reportImportProgress(
                ImportProgress(
                    phase = ImportPhase.PREPARING,
                    message = "正在保存《${title.ifBlank { "未命名漫画" }}》的章节快照",
                    current = 0,
                    total = validChapters.size,
                ),
                onProgress,
            )

            val chapterEntities = validChapters.mapIndexed { index, chapter ->
                currentCoroutineContext().ensureActive()
                reportImportProgress(
                    ImportProgress(
                        phase = ImportPhase.WRITING,
                        message = "正在写入章节快照 ${index + 1}/${validChapters.size}",
                        current = index,
                        total = validChapters.size,
                    ),
                    onProgress,
                )
                ChapterEntity(
                    id = "$bookId:$index:${chapter.id.safePathSegment()}",
                    bookId = bookId,
                    title = chapter.title,
                    index = index,
                    // 对远程漫画，filePath 是源站章节 id；阅读器用它按章请求图片列表。
                    filePath = chapter.id,
                    pageCount = chapter.pageCountHint.coerceAtLeast(0),
                )
            }
            val result = ImportResult(
                bookId = bookId,
                title = title.ifBlank { "未命名漫画" },
                type = BookType.REMOTE_MANGA,
                coverRelativePath = null,
                fileRelativePath = "remote://${sourceRef.sourceId}/${sourceRef.sourceBookId}",
                totalPages = hintedPageCount,
            )
            reportImportProgress(
                ImportProgress(
                    phase = ImportPhase.SAVING,
                    message = "正在写入书架记录",
                    current = validChapters.size,
                    total = validChapters.size,
                ),
                onProgress,
            )
            saveBook(result, sourceRef, coverPathOverride)
            repository.insertChapters(chapterEntities)
            reportImportProgress(
                ImportProgress(
                    phase = ImportPhase.DONE,
                    message = "已完成导入《${result.title}》",
                    current = validChapters.size,
                    total = validChapters.size,
                ),
                onProgress,
            )
            Result.success(result)
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            Result.failure(e)
        }
    }

    private suspend fun saveBook(
        result: ImportResult,
        sourceRef: SourceRef?,
        coverPathOverride: String? = null,
    ) {
        val now = currentTimeMillis()
        val entity = BookEntity(
            id = result.bookId,
            title = result.title,
            type = result.type.name,
            // 本地导入优先使用已写入 FileVault 的封面；远程章节/快照没有本地封面时保留源站封面 URL。
            coverPath = result.coverRelativePath ?: coverPathOverride,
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

private fun chapterFileName(index: Int, chapter: ImportOrchestrator.TextChapter): String {
    val ordinal = (index + 1).toString().padStart(4, '0')
    val suffix = chapter.id.ifBlank { chapter.title }.safePathSegment()
    return "$ordinal-$suffix.txt"
}

private fun chapterDirectoryName(index: Int, chapter: ImportOrchestrator.ImageChapter): String =
    chapterDirectoryName(index, chapter.id, chapter.title)

private fun chapterDirectoryName(index: Int, chapterId: String, chapterTitle: String): String {
    val ordinal = (index + 1).toString().padStart(4, '0')
    val suffix = chapterId.ifBlank { chapterTitle }.safePathSegment()
    return "$ordinal-$suffix"
}

private fun estimateTextPages(text: String): Int =
    maxOf(1, (text.length + 1999) / 2000)

private fun String.safePathSegment(): String =
    replace(Regex("""[\\/:*?"<>|]"""), "_")
        .replace(Regex("""\s+"""), "_")
        .take(48)
        .ifBlank { "chapter" }
