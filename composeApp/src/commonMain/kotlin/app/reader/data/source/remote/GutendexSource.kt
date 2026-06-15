package app.reader.data.source.remote

import app.reader.data.source.BookSource
import app.reader.data.source.PagedBookSource
import app.reader.data.source.SourceContent
import app.reader.data.source.SourcePage
import app.reader.domain.model.CoverRef
import app.reader.domain.model.SourceBook
import app.reader.domain.model.SourceKind

/**
 * Project Gutenberg 公有领域小说源（经 Gutendex API）。
 *
 * M7 首个真实远程源，验证 [BookSource] 插件化架构对网络源端到端可用：
 * 浏览/搜索经 [GutendexApi] 拉取元数据，导入时按 id 重取以拿到下载链接、
 * 下载纯文本字节并去除 Gutenberg 协议头尾，交给既有导入流水线落地为 TXT。
 */
class GutendexSource(
    private val api: GutendexApi,
) : PagedBookSource {
    override val id: String = "gutendex"
    override val name: String = "古登堡"
    override val kind: SourceKind = SourceKind.NOVEL

    override suspend fun catalog(): List<SourceBook> = loadPage("", null).books

    override suspend fun search(query: String): List<SourceBook> = loadPage(query, null).books

    override suspend fun loadPage(query: String, nextToken: String?): SourcePage {
        val page = if (nextToken != null) api.page(nextToken) else api.books(query)
        return SourcePage(
            books = page.results.map { it.toSourceBook() },
            nextToken = page.next?.let(::forceHttps),
        )
    }

    override suspend fun fetchContent(book: SourceBook): SourceContent {
        // SourceBook 不携带 formats，导入时按 id 重取以拿到下载链接（导入是显式动作，可接受一次额外请求）。
        val full = api.book(book.id)
        val textUrl = full.formats.pickPlainTextUrl()
            ?: error("这本书没有可用的纯文本格式")
        val bytes = api.downloadPlainText(forceHttps(textUrl))
        return SourceContent.SingleFile(
            fileName = "${book.title}.txt",
            bytes = stripGutenbergBoilerplate(bytes),
        )
    }

    private fun GutendexBook.toSourceBook(): SourceBook = SourceBook(
        sourceId = this@GutendexSource.id,
        id = id.toString(),
        title = title,
        author = authors.firstOrNull()?.name,
        summary = subjects.take(3).joinToString("；").ifBlank { null },
        cover = formats.pickCoverUrl()?.let { CoverRef.Remote(forceHttps(it)) },
        kind = SourceKind.NOVEL,
        sourceUrl = "https://www.gutenberg.org/ebooks/$id",
    )
}

/** http→https：Gutendex 下载链接可能是明文 http，会被 Android 明文策略 / iOS ATS 拦截。 */
private fun forceHttps(url: String): String =
    if (url.startsWith("http://")) "https://" + url.removePrefix("http://") else url

/** 优先 utf-8 纯文本，其次任意 text/plain；排除 .zip 打包格式。 */
private fun Map<String, String>.pickPlainTextUrl(): String? {
    val textEntries = entries.filter {
        it.key.startsWith("text/plain") && !it.value.endsWith(".zip")
    }
    return (textEntries.firstOrNull { it.key.contains("utf-8", ignoreCase = true) }
        ?: textEntries.firstOrNull())?.value
}

/** 取任意图片格式作封面。 */
private fun Map<String, String>.pickCoverUrl(): String? =
    entries.firstOrNull { it.key.startsWith("image/") }?.value

/**
 * 去除 Project Gutenberg 正文前后的协议声明与许可证文本，只保留正文。
 * 标记形如 `*** START OF THE PROJECT GUTENBERG EBOOK …` / `*** END OF …`。
 * 找不到标记时原样返回（交给下游 decodeNovelText 处理编码）。
 */
private fun stripGutenbergBoilerplate(bytes: ByteArray): ByteArray {
    val text = bytes.decodeToString()
    val startIdx = text.indexOf("*** START OF TH")
    if (startIdx < 0) return bytes
    val bodyStart = text.indexOf('\n', startIdx).let { if (it < 0) startIdx else it + 1 }
    val endIdx = text.indexOf("*** END OF TH", bodyStart)
    val bodyEnd = if (endIdx > bodyStart) endIdx else text.length
    val body = text.substring(bodyStart, bodyEnd).trim()
    return (if (body.isBlank()) text else body).encodeToByteArray()
}
