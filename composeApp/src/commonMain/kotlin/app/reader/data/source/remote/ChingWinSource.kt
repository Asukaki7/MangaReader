package app.reader.data.source.remote

import app.reader.data.source.BookSource
import app.reader.data.source.SourceContent
import app.reader.domain.model.CoverRef
import app.reader.domain.model.SourceBook
import app.reader.domain.model.SourceKind
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.encodeURLQueryComponent

private const val CHING_WIN_ORIGIN = "https://www.ching-win.com.tw"
private const val CHING_WIN_SEARCH = "$CHING_WIN_ORIGIN/searchall-products/"
private const val RE_ZERO_DEFAULT_QUERY = "Re:從零開始的異世界生活"
private const val RE_ZERO_OFFICIAL_BOOKS = "https://re-zero.com/books/"

/**
 * 青文出版正版中文轻小说入口。
 *
 * 只抓公开书目/价格/封面并打开正版页面；不下载正文、不绕过电子书平台 DRM。
 */
class ChingWinSource(
    private val client: HttpClient,
) : BookSource {
    override val id: String = "ching-win"
    override val name: String = "青文正版"
    override val kind: SourceKind = SourceKind.NOVEL
    override val supportsImport: Boolean = false

    override suspend fun catalog(): List<SourceBook> = search(RE_ZERO_DEFAULT_QUERY)

    override suspend fun search(query: String): List<SourceBook> {
        val normalizedQuery = query.normalizedLightNovelQuery()
        val html = client.get("$CHING_WIN_SEARCH?keywords=${normalizedQuery.encodeURLQueryComponent()}").bodyAsText()
        val books = parseSearchResults(html)
        return books.ifEmpty { officialFallback(normalizedQuery) }
    }

    override suspend fun fetchContent(book: SourceBook): SourceContent {
        error("《${book.title}》需要在正版页面阅读或购买；如已取得本地文件，可从书架导入。")
    }

    private fun parseSearchResults(html: String): List<SourceBook> =
        PRODUCT_BOX_REGEX.findAll(html)
            .mapNotNull { match ->
                val block = match.groupValues[1]
                val image = PRODUCT_IMAGE_REGEX.find(block)
                val title = PRODUCT_TITLE_REGEX.find(block) ?: return@mapNotNull null
                val price = PRICE_BOX_REGEX.find(block)?.groupValues?.get(1)
                    ?.stripHtml()
                    ?.normalizeSpaces()
                val href = resolveChingWinUrl(title.groupValues[1])
                val productId = href.substringAfterLast('/')
                SourceBook(
                    sourceId = id,
                    id = productId,
                    title = title.groupValues[2].stripHtml().normalizeSpaces(),
                    author = "青文出版",
                    summary = listOfNotNull(
                        price?.takeIf { it.isNotBlank() }?.let { "价格：$it" },
                        "正版中文轻小说页面；可跳转阅读/购买，正文不导入本地。",
                    ).joinToString("；"),
                    cover = image?.groupValues?.get(1)?.let { CoverRef.Remote(it.fixChingWinUrl()) },
                    kind = SourceKind.NOVEL,
                    sourceUrl = href,
                )
            }
            .distinctBy { it.id }
            .take(25)
            .toList()

    private fun officialFallback(query: String): List<SourceBook> =
        if (query.looksLikeReZero()) {
            listOf(
                SourceBook(
                    sourceId = id,
                    id = "rezero-official-books",
                    title = "Re:ゼロから始める異世界生活 原作公式書籍情報",
                    author = "長月達平",
                    summary = "青文暂未返回匹配结果；这里提供原作官方网站书籍信息作为兜底。",
                    kind = SourceKind.NOVEL,
                    sourceUrl = RE_ZERO_OFFICIAL_BOOKS,
                ),
            )
        } else {
            emptyList()
        }
}

private val PRODUCT_BOX_REGEX = Regex(
    pattern = """<div\s+class="productBox"\s*>(.*?)(?=<div\s+class="productBox"\s*>|\z)""",
    options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)
private val PRODUCT_IMAGE_REGEX = Regex(
    pattern = """background-image:\s*url\('([^']+)'\)""",
    options = setOf(RegexOption.IGNORE_CASE),
)
private val PRODUCT_TITLE_REGEX = Regex(
    pattern = """<h3>\s*<a[^>]+href="([^"]+)"[^>]*>(.*?)</a>\s*</h3>""",
    options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)
private val PRICE_BOX_REGEX = Regex(
    pattern = """<div\s+class="pricebox"\s*>(.*?)</div>""",
    options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)

private fun String.normalizedLightNovelQuery(): String {
    val normalized = trim()
    if (normalized.isBlank()) return RE_ZERO_DEFAULT_QUERY
    return if (normalized.looksLikeReZero()) RE_ZERO_DEFAULT_QUERY else normalized
}

private fun String.looksLikeReZero(): Boolean {
    val key = lowercase()
        .replace("：", ":")
        .replace(" ", "")
    return key.contains("re0") ||
        key.contains("re:0") ||
        key.contains("rezero") ||
        key.contains("從零") ||
        key.contains("从零") ||
        key.contains("ゼロ")
}

private fun resolveChingWinUrl(url: String): String =
    if (url.startsWith("http")) url else CHING_WIN_ORIGIN + url

private fun String.fixChingWinUrl(): String = when {
    startsWith("http") -> replace("https://www.ching-win.com.tw//", "$CHING_WIN_ORIGIN/")
    startsWith("//") -> "https:$this"
    startsWith("/") -> CHING_WIN_ORIGIN + this
    else -> "$CHING_WIN_ORIGIN/$this"
}

private fun String.stripHtml(): String =
    replace(Regex("<[^>]+>"), "")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")

private fun String.normalizeSpaces(): String =
    replace(Regex("""\s+"""), " ").trim()
