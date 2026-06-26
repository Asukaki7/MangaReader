package app.reader.data.source

import app.reader.data.importer.ImportOrchestrator
import app.reader.data.importer.ImportPhase
import app.reader.data.importer.ImportProgress
import app.reader.data.importer.ImportResult
import app.reader.data.importer.reportImportProgress
import app.reader.data.db.entity.ChapterEntity
import app.reader.data.repository.BookRepository
import app.reader.domain.model.Book
import app.reader.domain.model.BookType
import app.reader.domain.model.CoverRef
import app.reader.domain.model.SourceBook
import app.reader.domain.model.SourceKind

/**
 * 把书源内容对接到既有导入流水线。
 *
 * 复用 [ImportOrchestrator] 的 UUID 生成 / FileVault 落地 / 入库逻辑，
 * 是 Source 域与导入层唯一的耦合面。单文件内容与本地导入一致；
 * 章节化小说/漫画会额外写入 chapters 表，供阅读器按章节恢复进度。
 */
class SourceImporter(
    private val orchestrator: ImportOrchestrator,
    private val repository: BookRepository,
) {
    data class ResultRef(
        val bookId: String,
        val isExisting: Boolean,
    )

    data class UpdateResult(
        val bookId: String,
        val addedChapters: Int,
        val totalChapters: Int,
    )

    suspend fun import(
        book: SourceBook,
        onProgress: (ImportProgress) -> Unit = {},
        fetchContent: suspend () -> SourceContent,
    ): Result<ResultRef> = runCatching {
        val coverPathOverride = book.cover.persistableCoverPath()
        val existing = repository.getBookBySourceRef(book.sourceId, book.id)
        if (existing != null) {
            val hasChapters = repository.getChapters(existing.id).isNotEmpty()
            val shouldUpgradeOldRemoteManga = book.sourceId == MANWAYU_SOURCE_ID &&
                existing.type != BookType.REMOTE_MANGA
            if (!shouldUpgradeOldRemoteManga && (hasChapters || book.sourceId != SFACG_SOURCE_ID)) {
                if (existing.coverPath.isNullOrBlank() && coverPathOverride != null) {
                    repository.updateBookCoverPath(existing.id, coverPathOverride)
                }
                return@runCatching ResultRef(bookId = existing.id, isExisting = true)
            }
        }

        reportImportProgress(
            ImportProgress(
                phase = ImportPhase.FETCHING_CONTENT,
                message = "正在读取《${book.title}》的导入信息",
            ),
            onProgress,
        )
        val sourceRef = ImportOrchestrator.SourceRef(
            sourceId = book.sourceId,
            sourceBookId = book.id,
            sourceUrl = book.sourceUrl,
        )
        val content = fetchContent()
        reportImportProgress(
            ImportProgress(
                phase = ImportPhase.PREPARING,
                message = content.readyMessage(book.title),
                current = 0,
                total = content.importUnitTotal(),
            ),
            onProgress,
        )
        if (existing != null && content.hasChapterTable()) {
            // 早期单本导入曾把远程内容压平；升级为章节化导入时替换旧书，避免来源唯一索引阻断。
            repository.deleteBook(existing.id)
        } else if (existing != null) {
            return@runCatching ResultRef(bookId = existing.id, isExisting = true)
        }
        val importResult = import(content, sourceRef, coverPathOverride, onProgress).getOrThrow()
        reportImportProgress(
            ImportProgress(
                phase = ImportPhase.DONE,
                message = "已完成导入《${importResult.title}》",
                current = importResult.totalPages,
                total = importResult.totalPages,
            ),
            onProgress,
        )
        ResultRef(bookId = importResult.bookId, isExisting = false)
    }

    suspend fun updateRemoteMangaSnapshot(
        book: Book,
        fetchContent: suspend (SourceBook) -> SourceContent,
    ): Result<UpdateResult> = runCatching {
        if (book.type != BookType.REMOTE_MANGA) {
            error("只有在线漫画支持检查更新")
        }
        val sourceId = book.sourceId?.trim().orEmpty()
        val sourceBookId = book.sourceBookId?.trim().orEmpty()
        if (sourceId.isBlank() || sourceBookId.isBlank()) {
            error("这本漫画缺少来源信息，无法检查更新")
        }

        val sourceBook = SourceBook(
            sourceId = sourceId,
            id = sourceBookId,
            title = book.title,
            cover = book.coverPath?.takeIf { it.startsWith("http") }?.let(CoverRef::Remote),
            kind = SourceKind.MANGA,
            sourceUrl = book.sourceUrl,
        )
        val content = fetchContent(sourceBook)
        val snapshot = content as? SourceContent.RemoteMangaSnapshot
            ?: error("当前书源没有返回可追更的漫画章节快照")
        val existingChapters = repository.getChapters(book.id)
        val merge = mergeRemoteMangaSnapshotChapters(
            bookId = book.id,
            existing = existingChapters,
            snapshot = snapshot.chapters,
        )
        if (merge.chapters.isEmpty()) {
            error("更新失败：书源没有返回可用章节")
        }

        repository.insertChapters(merge.chapters)
        repository.updateRemoteSnapshotMetadata(
            id = book.id,
            title = snapshot.title.ifBlank { book.title },
            totalPages = merge.chapters.sumOf { it.pageCount.coerceAtLeast(0) }.coerceAtLeast(1),
            coverPath = book.coverPath,
            sourceUrl = book.sourceUrl,
        )
        UpdateResult(
            bookId = book.id,
            addedChapters = merge.addedChapters,
            totalChapters = merge.chapters.size,
        )
    }

    suspend fun import(
        content: SourceContent,
        onProgress: (ImportProgress) -> Unit = {},
    ): Result<ImportResult> = when (content) {
        is SourceContent.SingleFile -> {
            reportImportProgress(
                ImportProgress(ImportPhase.WRITING, "正在写入本地文件"),
                onProgress,
            )
            orchestrator.import(content.fileName, content.bytes)
        }
        is SourceContent.ChapteredNovel -> orchestrator.importTextChapters(
            title = content.title,
            chapters = content.chapters.map { it.toImporterChapter() },
        )
        is SourceContent.ImagePages -> {
            reportImportProgress(
                ImportProgress(
                    phase = ImportPhase.WRITING,
                    message = "正在写入图片页",
                    current = 0,
                    total = content.pages.size,
                ),
                onProgress,
            )
            orchestrator.importImages(content.pages, content.title)
        }
        is SourceContent.ChapteredImagePages -> orchestrator.importImageChapters(
            title = content.title,
            chapters = content.chapters.map { it.toImporterChapter() },
        )
        is SourceContent.RemoteMangaSnapshot -> Result.failure(
            IllegalArgumentException("远程漫画快照必须带来源信息导入"),
        )
    }

    private suspend fun import(
        content: SourceContent,
        sourceRef: ImportOrchestrator.SourceRef,
        coverPathOverride: String?,
        onProgress: (ImportProgress) -> Unit,
    ): Result<ImportResult> = when (content) {
        is SourceContent.SingleFile -> {
            reportImportProgress(
                ImportProgress(ImportPhase.WRITING, "正在写入本地文件"),
                onProgress,
            )
            orchestrator.import(content.fileName, content.bytes, sourceRef, coverPathOverride)
        }
        is SourceContent.ChapteredNovel -> orchestrator.importTextChapters(
            title = content.title,
            chapters = content.chapters.map { it.toImporterChapter() },
            sourceRef = sourceRef,
            coverPathOverride = coverPathOverride,
        )
        is SourceContent.ImagePages -> {
            reportImportProgress(
                ImportProgress(
                    phase = ImportPhase.WRITING,
                    message = "正在写入图片页",
                    current = 0,
                    total = content.pages.size,
                ),
                onProgress,
            )
            orchestrator.importImages(content.pages, content.title, sourceRef, coverPathOverride)
        }
        is SourceContent.ChapteredImagePages -> orchestrator.importImageChapters(
            title = content.title,
            chapters = content.chapters.map { it.toImporterChapter() },
            sourceRef = sourceRef,
            coverPathOverride = coverPathOverride,
        )
        is SourceContent.RemoteMangaSnapshot -> orchestrator.importRemoteMangaSnapshot(
            title = content.title,
            chapters = content.chapters.map { it.toImporterChapter() },
            sourceRef = sourceRef,
            coverPathOverride = coverPathOverride,
            onProgress = onProgress,
        )
    }

    private fun SourceContent.TextChapter.toImporterChapter(): ImportOrchestrator.TextChapter =
        ImportOrchestrator.TextChapter(
            id = id,
            title = title,
            body = body,
        )

    private fun SourceContent.ImageChapter.toImporterChapter(): ImportOrchestrator.ImageChapter =
        ImportOrchestrator.ImageChapter(
            id = id,
            title = title,
            pages = pages,
        )

    private fun SourceContent.RemoteMangaChapter.toImporterChapter(): ImportOrchestrator.RemoteMangaChapter =
        ImportOrchestrator.RemoteMangaChapter(
            id = id,
            title = title,
            pageCountHint = pageCountHint,
        )

    private fun SourceContent.hasChapterTable(): Boolean =
        this is SourceContent.ChapteredNovel ||
            this is SourceContent.ChapteredImagePages ||
            this is SourceContent.RemoteMangaSnapshot

    private fun SourceContent.importUnitTotal(): Int = when (this) {
        is SourceContent.SingleFile -> 0
        is SourceContent.ChapteredNovel -> chapters.size
        is SourceContent.ImagePages -> pages.size
        is SourceContent.ChapteredImagePages -> chapters.sumOf { it.pages.size }
        is SourceContent.RemoteMangaSnapshot -> chapters.size
    }

    private fun SourceContent.readyMessage(fallbackTitle: String): String = when (this) {
        is SourceContent.SingleFile -> "正在准备写入《$fallbackTitle》"
        is SourceContent.ChapteredNovel -> "已读取 ${chapters.size} 个小说章节"
        is SourceContent.ImagePages -> "已读取 ${pages.size} 张图片"
        is SourceContent.ChapteredImagePages -> "已读取 ${chapters.size} 个漫画章节"
        is SourceContent.RemoteMangaSnapshot -> {
            val pageHint = chapters.sumOf { it.pageCountHint.coerceAtLeast(0) }
            if (pageHint > 0) {
                "已读取 ${chapters.size} 个漫画章节快照，约 $pageHint 页"
            } else {
                "已读取 ${chapters.size} 个漫画章节快照"
            }
        }
    }
}

private fun CoverRef?.persistableCoverPath(): String? =
    (this as? CoverRef.Remote)
        ?.url
        ?.trim()
        ?.takeIf { it.isNotBlank() }

internal data class RemoteMangaChapterMerge(
    val chapters: List<ChapterEntity>,
    val addedChapters: Int,
)

internal fun mergeRemoteMangaSnapshotChapters(
    bookId: String,
    existing: List<ChapterEntity>,
    snapshot: List<SourceContent.RemoteMangaChapter>,
): RemoteMangaChapterMerge {
    val validSnapshot = snapshot.filter { it.id.isNotBlank() && it.title.isNotBlank() }
    val existingBySourceChapterId = existing.associateBy { it.filePath }
    var addedChapters = 0
    val currentSourceIds = validSnapshot.map { it.id }.toSet()
    val mergedCurrent = validSnapshot.mapIndexed { index, chapter ->
        val existingChapter = existingBySourceChapterId[chapter.id]
        if (existingChapter == null) {
            addedChapters += 1
        }
        existingChapter?.copy(
            title = chapter.title,
            index = index,
            pageCount = chapter.pageCountHint.coerceAtLeast(0),
        ) ?: ChapterEntity(
            id = "$bookId:$index:${chapter.id.safePathSegment()}",
            bookId = bookId,
            title = chapter.title,
            index = index,
            filePath = chapter.id,
            pageCount = chapter.pageCountHint.coerceAtLeast(0),
        )
    }
    val retainedOld = existing
        .filter { it.filePath !in currentSourceIds }
        .mapIndexed { offset, chapter ->
            chapter.copy(index = mergedCurrent.size + offset)
        }
    return RemoteMangaChapterMerge(
        chapters = mergedCurrent + retainedOld,
        addedChapters = addedChapters,
    )
}

private fun String.safePathSegment(): String =
    replace(Regex("""[\\/:*?"<>|]"""), "_")
        .replace(Regex("""\s+"""), "_")
        .take(48)
        .ifBlank { "chapter" }

private const val SFACG_SOURCE_ID = "sfacg"
private const val MANWAYU_SOURCE_ID = "manwayu"
