package app.reader.data.source

import app.reader.data.importer.ImportOrchestrator
import app.reader.data.importer.ImportResult

/**
 * 把书源内容对接到既有导入流水线。
 *
 * 复用 [ImportOrchestrator] 的 UUID 生成 / FileVault 落地 / 入库逻辑，
 * 是 Source 域与导入层唯一的耦合面：落地后的书与本地导入完全无差别，
 * 书架 / 历史 / 阅读器无需任何感知。
 */
class SourceImporter(
    private val orchestrator: ImportOrchestrator,
) {
    suspend fun import(content: SourceContent): Result<ImportResult> = when (content) {
        is SourceContent.SingleFile -> orchestrator.import(content.fileName, content.bytes)
        is SourceContent.ImagePages -> orchestrator.importImages(content.pages, content.title)
    }
}
