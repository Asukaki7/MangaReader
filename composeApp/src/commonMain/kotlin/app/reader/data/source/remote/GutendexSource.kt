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
        val bytes = downloadFirstPlainText(
            title = book.title,
            urls = full.plainTextUrlCandidates(),
        )
        return SourceContent.SingleFile(
            fileName = "${book.title}.txt",
            bytes = stripGutenbergBoilerplate(bytes),
        )
    }

    private suspend fun downloadFirstPlainText(title: String, urls: List<String>): ByteArray {
        if (urls.isEmpty()) {
            error("这本书没有可用的纯文本格式")
        }

        var lastError: Throwable? = null
        urls.forEach { url ->
            val result = runCatching { api.downloadPlainText(forceHttps(url)) }
            result.onSuccess { return it }
            lastError = result.exceptionOrNull()
        }
        error("《$title》没有可下载的纯文本正文：${lastError?.message ?: "所有候选地址都不可用"}")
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

/**
 * 优先 Gutendex 明示的 utf-8 纯文本；同时追加 Project Gutenberg cache 兜底。
 *
 * Gutendex 当前可能返回 `/ebooks/{id}.txt.utf-8`，真实响应会 302 到 `http://.../cache/...`；
 * 下载层会把重定向后的 http 升级为 https，这里保留 cache 直达地址作为第二候选，减少源站差异带来的导入失败。
 */
private fun GutendexBook.plainTextUrlCandidates(): List<String> {
    val textEntries = formats.entries.filter {
        it.key.startsWith("text/plain") && !it.value.endsWith(".zip")
    }
    val formatUrls = textEntries
        .sortedWith(
            compareByDescending<Map.Entry<String, String>> { it.value.contains("/files/") }
                .thenByDescending { it.key.contains("utf-8", ignoreCase = true) },
        )
        .map { it.value }
    val cacheUrl = "https://www.gutenberg.org/cache/epub/$id/pg$id.txt"
    return (formatUrls + cacheUrl).distinct()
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
