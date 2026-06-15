package app.reader.data.source.remote

import app.reader.data.repository.OpdsPreferencesRepository
import app.reader.data.source.PagedBookSource
import app.reader.data.source.SourceContent
import app.reader.data.source.SourcePage
import app.reader.domain.model.CoverRef
import app.reader.domain.model.SourceBook
import app.reader.domain.model.SourceKind
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText

private const val OPDS_FEED_URL_HINT =
    "请先在设置中填写 OPDS Feed URL。Komga 常见格式：https://<host>/opds/v1.2/catalog；Kavita 常见格式：https://<host>/api/opds/<api-key>"

/**
 * OPDS 1.x/Atom 漫画源，用于自建 Komga/Kavita 等合规漫画库。
 *
 * commonMain 暂无内置 XML parser，当前 parser 只覆盖 OPDS 目录页的基础子集：
 * entry/title/author/summary/link、next 分页、image 封面和 acquisition 下载链接。
 */
class OpdsSource(
    private val client: HttpClient,
    private val preferencesRepository: OpdsPreferencesRepository,
) : PagedBookSource {
    override val id: String = "opds"
    override val name: String = "OPDS"
    override val kind: SourceKind = SourceKind.MANGA

    override suspend fun catalog(): List<SourceBook> = loadPage("", null).books

    override suspend fun search(query: String): List<SourceBook> = loadPage(query, null).books

    override suspend fun loadPage(query: String, nextToken: String?): SourcePage {
        val feedUrl = configuredFeedUrl()
        val url = nextToken ?: feedUrl
        val feed = parseFeed(baseUrl = url, xml = client.get(url).bodyAsText())
        val books = if (query.isBlank()) {
            feed.books
        } else {
            feed.books.filter { book ->
                book.title.contains(query, ignoreCase = true) ||
                    book.author.orEmpty().contains(query, ignoreCase = true)
            }
        }
        return SourcePage(
            books = books,
            nextToken = feed.nextUrl,
        )
    }

    override suspend fun fetchContent(book: SourceBook): SourceContent {
        val acquisition = book.contentUrl
            ?: error("《${book.title}》没有可下载的 OPDS acquisition 链接")
        val bytes = client.get(acquisition).bodyAsBytes()
        return SourceContent.SingleFile(
            fileName = "${book.title}.${fileExtension(book.contentType, acquisition)}",
            bytes = bytes,
        )
    }

    private suspend fun configuredFeedUrl(): String {
        val url = preferencesRepository.getPreferences().feedUrl
        if (url.isBlank()) {
            error(OPDS_FEED_URL_HINT)
        }
        return url
    }

    private fun parseFeed(baseUrl: String, xml: String): OpdsFeed {
        val entries = ENTRY_REGEX.findAll(xml).map { match ->
            parseEntry(baseUrl, match.groupValues[1])
        }.toList()
        val nextUrl = LINK_REGEX.findAll(xml)
            .map { it.groupValues[1].parseAttributes() }
            .firstOrNull { it["rel"] == "next" }
            ?.get("href")
            ?.let { resolveUrl(baseUrl, it) }
        return OpdsFeed(
            entries = entries,
            books = entries.map { it.book },
            nextUrl = nextUrl,
        )
    }

    private fun parseEntry(baseUrl: String, block: String): OpdsEntry {
        val links = LINK_REGEX.findAll(block)
            .map { it.groupValues[1].parseAttributes() }
            .toList()
        val title = block.tagText("title").ifBlank { "未命名漫画" }
        val rawId = block.tagText("id").ifBlank {
            links.firstNotNullOfOrNull { it["href"] }.orEmpty()
        }
        val sourceBookId = rawId.ifBlank { title }
        val acquisition = links.firstAcquisitionUrl(baseUrl)
        val detailUrl = links.firstDetailUrl(baseUrl) ?: acquisition
        val coverUrl = links.firstCoverUrl(baseUrl)
        val mediaType = links.firstAcquisitionType()
        return OpdsEntry(
            book = SourceBook(
                sourceId = id,
                id = sourceBookId,
                title = title,
                author = block.tagText("name").ifBlank { null },
                summary = block.tagText("summary")
                    .ifBlank { block.tagText("content") }
                    .ifBlank { null },
                cover = coverUrl?.let { CoverRef.Remote(it) },
                kind = SourceKind.MANGA,
                sourceUrl = detailUrl,
                contentUrl = acquisition,
                contentType = mediaType,
            ),
            acquisitionUrl = acquisition,
            acquisitionType = mediaType,
        )
    }
}

private data class OpdsFeed(
    val entries: List<OpdsEntry>,
    val books: List<SourceBook>,
    val nextUrl: String?,
)

private data class OpdsEntry(
    val book: SourceBook,
    val acquisitionUrl: String?,
    val acquisitionType: String?,
)

private fun fileExtension(contentType: String?, url: String): String = when {
    contentType.orEmpty().contains("pdf", ignoreCase = true) -> "pdf"
    contentType.orEmpty().contains("epub", ignoreCase = true) -> "epub"
    contentType.orEmpty().contains("zip", ignoreCase = true) -> "zip"
    contentType.orEmpty().contains("cbz", ignoreCase = true) -> "cbz"
    url.endsWith(".pdf", ignoreCase = true) -> "pdf"
    url.endsWith(".epub", ignoreCase = true) -> "epub"
    url.endsWith(".zip", ignoreCase = true) -> "zip"
    else -> "cbz"
}

private val ENTRY_REGEX = Regex(
    pattern = """<entry\b[^>]*>(.*?)</entry>""",
    options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)
private val LINK_REGEX = Regex(
    pattern = """<link\b([^>]*)/?>""",
    options = setOf(RegexOption.IGNORE_CASE),
)

private fun String.tagText(tag: String): String {
    val regex = Regex(
        pattern = """<$tag\b[^>]*>(.*?)</$tag>""",
        options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    return regex.find(this)?.groupValues?.get(1).orEmpty()
        .replace(Regex("<[^>]+>"), "")
        .xmlUnescape()
        .trim()
}

private fun String.parseAttributes(): Map<String, String> {
    val attrRegex = Regex("""([A-Za-z_:][-A-Za-z0-9_:.]*)\s*=\s*["']([^"']*)["']""")
    return attrRegex.findAll(this).associate { match ->
        match.groupValues[1].lowercase() to match.groupValues[2].xmlUnescape()
    }
}

private fun List<Map<String, String>>.firstAcquisitionUrl(baseUrl: String): String? =
    firstOrNull { attrs ->
        attrs["href"] != null && attrs["rel"].orEmpty().contains("acquisition", ignoreCase = true)
    }?.get("href")?.let { resolveUrl(baseUrl, it) }

private fun List<Map<String, String>>.firstAcquisitionType(): String? =
    firstOrNull { attrs ->
        attrs["href"] != null && attrs["rel"].orEmpty().contains("acquisition", ignoreCase = true)
    }?.get("type")

private fun List<Map<String, String>>.firstCoverUrl(baseUrl: String): String? =
    firstOrNull { attrs ->
        attrs["href"] != null &&
            (attrs["rel"].orEmpty().contains("image", ignoreCase = true) ||
                attrs["type"].orEmpty().startsWith("image/", ignoreCase = true))
    }?.get("href")?.let { resolveUrl(baseUrl, it) }

private fun List<Map<String, String>>.firstDetailUrl(baseUrl: String): String? =
    firstOrNull { attrs ->
        attrs["href"] != null && attrs["rel"].orEmpty().ifBlank { "alternate" } == "alternate"
    }?.get("href")?.let { resolveUrl(baseUrl, it) }

private fun resolveUrl(baseUrl: String, href: String): String = when {
    href.startsWith("http://") || href.startsWith("https://") -> href
    href.startsWith("/") -> baseUrl.origin() + href
    else -> baseUrl.substringBeforeLast('/', missingDelimiterValue = baseUrl) + "/" + href
}

private fun String.origin(): String {
    val schemeEnd = indexOf("://")
    if (schemeEnd < 0) return ""
    val pathStart = indexOf('/', startIndex = schemeEnd + 3)
    return if (pathStart < 0) this else substring(0, pathStart)
}

private fun String.xmlUnescape(): String =
    replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
