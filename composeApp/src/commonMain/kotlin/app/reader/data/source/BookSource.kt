package app.reader.data.source

import app.reader.domain.model.SourceBook
import app.reader.domain.model.SourceKind

/**
 * 可落地为本地书籍的内容字节，按 **payload 形态** 建模（而非阅读类别）。
 *
 * 阅读类别（漫画/小说）已由 [SourceBook.kind] 表达；此处只关心"怎么落地"：
 * - [SingleFile]：单个文件（txt/epub/pdf/cbz 等，由 [app.reader.data.importer.ImportOrchestrator]
 *   按扩展名分发到对应 importer）。
 * - [ImagePages]：有序图片页集合（漫画图片夹）。
 *
 * 这样未来接 EPUB 小说、PDF 漫画都落入 [SingleFile]，无需新增分支。
 */
sealed interface SourceContent {
    /** 单文件内容；[fileName] 的扩展名决定 importer 路由（如 .txt → TxtImporter）。 */
    data class SingleFile(val fileName: String, val bytes: ByteArray) : SourceContent

    /** 有序图片页；[pages] 为 (文件名, 字节)，文件名建议 page_01.png 零填充以保证页序。 */
    data class ImagePages(val title: String, val pages: List<Pair<String, ByteArray>>) : SourceContent
}

/**
 * 统一书源接口。
 *
 * M6 骨架阶段仅有 Mock 实现，数据全部来自内存/内置资源，不涉及网络；
 * M7 起接入真实远程源（如 Gutendex），由各源实现本接口并注册到 [SourceRegistry]。
 */
interface BookSource {
    val id: String
    val name: String
    val kind: SourceKind

    /** 源的全部书目，发现页默认展示。 */
    suspend fun catalog(): List<SourceBook>

    /** 按关键词搜索；Mock 实现可在 catalog 上做本地包含匹配。 */
    suspend fun search(query: String): List<SourceBook>

    /** 拉取某本书的可落地内容；Mock 走内置资源 / 程序生成，远程源走网络下载。 */
    suspend fun fetchContent(book: SourceBook): SourceContent
}

/** 一页书目结果 + 下一页游标（[nextToken] 为 null 表示没有更多）。 */
data class SourcePage(
    val books: List<SourceBook>,
    val nextToken: String? = null,
)

/**
 * 支持分页的书源（可选能力）。
 *
 * 发现页检测到此能力时启用"下拉加载更多"，否则按 [BookSource.catalog]/[BookSource.search] 单页展示。
 */
interface PagedBookSource : BookSource {
    /** 加载一页；[query] 为空表示目录浏览；[nextToken] 为上一页返回的游标，null 表示首页。 */
    suspend fun loadPage(query: String, nextToken: String?): SourcePage
}
