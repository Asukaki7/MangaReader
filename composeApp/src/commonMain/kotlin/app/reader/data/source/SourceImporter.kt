package app.reader.data.source

import app.reader.data.importer.ImportOrchestrator
import app.reader.data.importer.ImportResult
import app.reader.data.repository.BookRepository
import app.reader.domain.model.SourceBook

/**
 * 把书源内容对接到既有导入流水线。
 *
 * 复用 [ImportOrchestrator] 的 UUID 生成 / FileVault 落地 / 入库逻辑，
 * 是 Source 域与导入层唯一的耦合面：落地后的书与本地导入完全无差别，
 * 书架 / 历史 / 阅读器无需任何感知。
 */
class SourceImporter(
    private val orchestrator: ImportOrchestrator,
    private val repository: BookRepository,
) {
    data class ResultRef(
        val bookId: String,
        val isExisting: Boolean,
    )

    suspend fun import(
        book: SourceBook,
        fetchContent: suspend () -> SourceContent,
    ): Result<ResultRef> = runCatching {
        val existing = repository.getBookBySourceRef(book.sourceId, book.id)
        if (existing != null) {
            return@runCatching ResultRef(bookId = existing.id, isExisting = true)
        }

        val sourceRef = ImportOrchestrator.SourceRef(
            sourceId = book.sourceId,
            sourceBookId = book.id,
            sourceUrl = book.sourceUrl,
        )
        val importResult = import(fetchContent(), sourceRef).getOrThrow()
        ResultRef(bookId = importResult.bookId, isExisting = false)
    }

    suspend fun import(content: SourceContent): Result<ImportResult> = when (content) {
        is SourceContent.SingleFile -> orchestrator.import(content.fileName, content.bytes)
        is SourceContent.ImagePages -> orchestrator.importImages(content.pages, content.title)
    }

    private suspend fun import(
        content: SourceContent,
        sourceRef: ImportOrchestrator.SourceRef,
    ): Result<ImportResult> = when (content) {
        is SourceContent.SingleFile -> orchestrator.import(content.fileName, content.bytes, sourceRef)
        is SourceContent.ImagePages -> orchestrator.importImages(content.pages, content.title, sourceRef)
    }
}
