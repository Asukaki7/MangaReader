package app.reader.data.source.remote

import app.reader.data.source.PagedBookSource
import app.reader.data.source.RemoteMangaImageRequest
import app.reader.data.source.RemoteMangaPage
import app.reader.data.source.RemoteMangaSource
import app.reader.data.source.SourceContent
import app.reader.data.source.SourcePage
import app.reader.domain.model.CoverRef
import app.reader.domain.model.SourceBook
import app.reader.domain.model.SourceKind
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.encodeURLQueryComponent
import io.ktor.http.isSuccess
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

private const val BAOZI_ORIGIN = "https://tw.webmota.com"
private const val BAOZI_STATIC_ORIGIN = "https://static-tw.baozimh.com"
private const val BAOZI_APP_ORIGIN = "https://appgb-vdkr.baozimh.com"
private const val BAOZI_PAGE_SIZE = 36
private const val BAOZI_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:109.0) Gecko/20100101 Firefox/114.0"
private const val BAOZI_APP_USER_AGENT = "baozimh_android/1.0.31/gb/adset"

/**
 * 包子漫画+ 远程漫画源。
 *
 * 参考 `copymanga-copy20` 的 `tachiyomi-zh.baozimanhuaplus`：
 * - 目录：`/api/bzmhq/amp_comic_list`
 * - 详情/章节：网页详情页 `.comics-chapters a[href]`
 * - 图片：章节页 `amp-state` JSON；必要时用 app-bypass header 读取最新章节图片。
 *
 * 公共层保持 KMP，不引入 JVM-only HTML parser，只抽取固定结构中的链接、标题和图片 URL。
 */
class BaoziManhuaSource(
    private val client: HttpClient,
) : PagedBookSource, RemoteMangaSource {
    override val id: String = "baozimanhuaplus"
    override val name: String = "包子漫画+"
    override val kind: SourceKind = SourceKind.MANGA

    override suspend fun catalog(): List<SourceBook> = loadPage("", null).books

    override suspend fun search(query: String): List<SourceBook> = loadPage(query, null).books

    override suspend fun loadPage(query: String, nextToken: String?): SourcePage {
        val page = nextToken?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        return if (query.isBlank()) {
            loadCatalogPage(page)
        } else {
            loadSearchPage(query.trim())
        }
    }

    override suspend fun fetchContent(book: SourceBook): SourceContent {
        val detailHtml = client.baoziGet("$BAOZI_ORIGIN/comic/${book.id}").bodyAsText()
        val chapters = parseBaoziChapters(detailHtml)
        if (chapters.isEmpty()) {
            error("《${book.title}》没有可导入的章节")
        }
        return SourceContent.RemoteMangaSnapshot(
            title = parseBaoziTitle(detailHtml).ifBlank { book.title },
            chapters = chapters.map { chapter ->
                SourceContent.RemoteMangaChapter(
                    id = chapter.path,
                    title = chapter.title,
                    pageCountHint = 0,
                )
            },
        )
    }

    override suspend fun loadRemoteMangaPages(
        sourceBookId: String,
        sourceChapterId: String,
    ): List<RemoteMangaPage> {
        val images = loadChapterImageUrls(sourceChapterId)
        if (images.isEmpty()) {
            error("章节「$sourceChapterId」没有返回图片")
        }
        return images.mapIndexed { index, url ->
            RemoteMangaPage(
                id = "$sourceChapterId:${index + 1}",
                fileName = baoziImageFileName(index, url),
                request = baoziImageRequest(url),
            )
        }
    }

    private suspend fun loadCatalogPage(page: Int): SourcePage {
        val url = "$BAOZI_ORIGIN/api/bzmhq/amp_comic_list" +
            "?type=all&region=all&state=all&filter=*&page=$page&limit=$BAOZI_PAGE_SIZE" +
            "&language=tw&__amp_source_origin=$BAOZI_ORIGIN"
        val response = baoziJson.decodeFromString<BaoziComicListDto>(
            client.baoziGet(url).bodyAsText(),
        )
        return SourcePage(
            books = response.items.mapNotNull { it.toSourceBook() },
            nextToken = (page + 1).takeIf { response.next.isNotBlank() }?.toString(),
        )
    }

    private suspend fun loadSearchPage(query: String): SourcePage {
        val html = client.baoziGet("$BAOZI_ORIGIN/search?q=${query.encodeURLQueryComponent()}").bodyAsText()
        return SourcePage(
            books = parseBaoziSearchBooks(html),
            nextToken = null,
        )
    }

    private suspend fun loadChapterImageUrls(sourceChapterId: String): List<String> {
        val images = mutableListOf<String>()
        val visited = mutableSetOf<String>()
        // 旧书架可能保存了绝对链接，章节路径统一交给当前站点解析。
        var nextPath = sourceChapterId.toBaoziChapterPath().takeIf(String::isNotBlank)
        while (nextPath != null && visited.add(nextPath)) {
            val html = client.baoziGet("$BAOZI_ORIGIN$nextPath").bodyAsText()
            val pageImages = parseBaoziAmpImageUrls(html).ifEmpty {
                val fallbackHtml = client.baoziAppBypassGet(nextPath).bodyAsText()
                parseBaoziDataSrcImageUrls(fallbackHtml)
            }
            images += pageImages
            nextPath = parseBaoziNextPagePath(html)
        }
        return images.distinct()
    }

    private fun BaoziComicItemDto.toSourceBook(): SourceBook? {
        val comicId = comicId.trim()
        val title = name.normalizeBaoziSpaces()
        if (comicId.isBlank() || title.isBlank()) return null
        return SourceBook(
            sourceId = this@BaoziManhuaSource.id,
            id = comicId,
            title = title,
            author = author.normalizeBaoziSpaces().takeIf(String::isNotBlank),
            summary = listOfNotNull(
                typeNames.joinToString("、").normalizeBaoziSpaces().takeIf(String::isNotBlank)?.let { "类型：$it" },
                regionName.normalizeBaoziSpaces().takeIf(String::isNotBlank)?.let { "地区：$it" },
                "在线漫画源；导入后按章节快照保存，阅读时在线加载图片。",
            ).joinToString("；"),
            cover = topicImg.trim().takeIf(String::isNotBlank)?.let { CoverRef.Remote("$BAOZI_STATIC_ORIGIN/cover/$it") },
            kind = SourceKind.MANGA,
            sourceUrl = "$BAOZI_ORIGIN/comic/$comicId",
        )
    }
}

@Serializable
private data class BaoziComicListDto(
    val next: String = "",
    val items: List<BaoziComicItemDto> = emptyList(),
)

@Serializable
private data class BaoziComicItemDto(
    @SerialName("comic_id") val comicId: String = "",
    @SerialName("type_names") val typeNames: List<String> = emptyList(),
    val author: String = "",
    val name: String = "",
    @SerialName("topic_img") val topicImg: String = "",
    @SerialName("region_name") val regionName: String = "",
    val region: String = "",
)

private data class BaoziChapterDraft(
    val path: String,
    val title: String,
)

private val baoziJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

private suspend fun HttpClient.baoziGet(url: String) = get(url) {
    header(HttpHeaders.Accept, "text/html,application/json;q=0.9,*/*;q=0.8")
    header(HttpHeaders.UserAgent, BAOZI_USER_AGENT)
    header(HttpHeaders.Referrer, "$BAOZI_ORIGIN/")
}.also { response ->
    // 源站的 JSON 拒绝响应没有 items，否则会被解析成空目录。
    check(response.status.isSuccess()) { "包子漫画+ 源站请求失败（HTTP ${response.status.value}）" }
}

private suspend fun HttpClient.baoziAppBypassGet(path: String) = get("$BAOZI_APP_ORIGIN/baozimhapp$path") {
    header(HttpHeaders.Accept, "text/html,application/json;q=0.9,*/*;q=0.8")
    header(HttpHeaders.AcceptEncoding, "gzip")
    header(HttpHeaders.Referrer, "https://app.baozimh.com/")
    header(HttpHeaders.UserAgent, BAOZI_APP_USER_AGENT)
    header("app-id", "cn.sts.xiaoyun.ordermeals")
    header("app-version", "1.0.31")
    header("device-code", "2c712c6ba4e95a9f4157f94e1794a86c")
    header("device-id", "BE2A.250530.026.F3")
}

private fun baoziImageRequest(url: String): RemoteMangaImageRequest =
    RemoteMangaImageRequest(
        url = normalizeBaoziUrl(url),
        headers = mapOf(
            HttpHeaders.Accept to "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8",
            HttpHeaders.UserAgent to BAOZI_USER_AGENT,
            HttpHeaders.Referrer to "$BAOZI_ORIGIN/",
        ),
    )

private fun parseBaoziSearchBooks(html: String): List<SourceBook> =
    BAOZI_CARD_ANCHOR_REGEX.findAll(html)
        .mapNotNull { match ->
            val anchor = match.value
            val href = anchor.htmlAttribute("href")
            val comicId = href.substringAfter("/comic/", "").substringBefore('/').substringBefore('?')
            val title = (
                anchor.htmlAttribute("title").ifBlank {
                    BAOZI_CARD_TITLE_REGEX.find(anchor)?.groupValues?.get(1).orEmpty().stripBaoziHtml()
                }
                ).normalizeBaoziSpaces()
            if (comicId.isBlank() || title.isBlank()) return@mapNotNull null
            val cover = BAOZI_AMP_IMG_REGEX.find(anchor)
                ?.groupValues
                ?.get(1)
                ?.trim()
                ?.takeIf(String::isNotBlank)
            SourceBook(
                sourceId = "baozimanhuaplus",
                id = comicId,
                title = title,
                author = null,
                summary = "搜索结果；导入后按章节快照保存，阅读时在线加载图片。",
                cover = cover?.let { CoverRef.Remote(normalizeBaoziUrl(it)) },
                kind = SourceKind.MANGA,
                sourceUrl = "$BAOZI_ORIGIN/comic/$comicId",
            )
        }
        .distinctBy { it.id }
        .toList()

private fun parseBaoziTitle(html: String): String =
    BAOZI_TITLE_REGEX.find(html)
        ?.groupValues
        ?.get(1)
        ?.stripBaoziHtml()
        ?.normalizeBaoziSpaces()
        .orEmpty()

private fun parseBaoziChapters(html: String): List<BaoziChapterDraft> {
    val chapters = BAOZI_CHAPTER_ANCHOR_REGEX.findAll(html)
        .mapNotNull { match ->
            val anchor = match.value
            val href = anchor.htmlAttribute("href")
            val path = href.toBaoziChapterPath()
            val title = anchor.stripBaoziHtml().normalizeBaoziSpaces()
            if (path.isBlank() || title.isBlank()) return@mapNotNull null
            BaoziChapterDraft(path = path, title = title)
        }
        .distinctBy { it.path }
        .toList()
    return chapters.sortedWith(
        compareBy<BaoziChapterDraft> { it.chapterSlotForSort().section }
            .thenBy { it.chapterSlotForSort().chapter }
            .thenBy { it.path },
    )
}

private fun parseBaoziAmpImageUrls(html: String): List<String> =
    BAOZI_AMP_STATE_REGEX.findAll(html)
        .flatMap { state ->
            BAOZI_JSON_URL_REGEX.findAll(state.groupValues[1]).map { it.groupValues[1].unescapeBaoziJsonUrl() }
        }
        .map { normalizeBaoziUrl(it) }
        .filter { it.isNotBlank() }
        .toList()

private fun parseBaoziDataSrcImageUrls(html: String): List<String> =
    BAOZI_DATA_SRC_REGEX.findAll(html)
        .map { normalizeBaoziUrl(it.groupValues[1]) }
        .filter { it.isNotBlank() }
        .toList()

private fun parseBaoziNextPagePath(html: String): String? =
    BAOZI_NEXT_PAGE_REGEX.find(html)
        ?.groupValues
        ?.get(1)
        ?.decodeBaoziHtmlEntities()
        ?.toBaoziChapterPath()
        ?.takeIf(String::isNotBlank)

private fun String.toBaoziChapterPath(): String {
    val href = trim()
    val comicId = href.queryParameter("comic_id")
    val sectionSlot = href.queryParameter("section_slot")
    val chapterSlot = href.queryParameter("chapter_slot")
    if (!comicId.isNullOrBlank() && !sectionSlot.isNullOrBlank() && !chapterSlot.isNullOrBlank()) {
        return "/comic/chapter/$comicId/${sectionSlot}_$chapterSlot.html"
    }
    return baoziPathFromUrl(href).takeIf { it.startsWith("/comic/chapter/") }.orEmpty()
}

private fun BaoziChapterDraft.chapterSlotForSort(): BaoziChapterSlot {
    val fileName = path.substringAfterLast('/').substringBefore(".html")
    return BaoziChapterSlot(
        section = fileName.substringBefore('_', "").toIntOrNull() ?: Int.MAX_VALUE,
        chapter = fileName.substringAfter('_', "").toIntOrNull() ?: Int.MAX_VALUE,
    )
}

private data class BaoziChapterSlot(
    val section: Int,
    val chapter: Int,
)

private fun String.queryParameter(name: String): String? =
    substringAfter('?', "")
        .substringBefore('#')
        .split('&')
        .firstNotNullOfOrNull { part ->
            val separator = part.indexOf('=')
            if (separator <= 0) return@firstNotNullOfOrNull null
            val key = part.substring(0, separator)
            if (key == name) part.substring(separator + 1) else null
        }

private fun normalizeBaoziUrl(url: String): String {
    val value = url.trim().ifBlank { return "" }
    return when {
        value.startsWith("//") -> "https:$value"
        value.startsWith("http://") || value.startsWith("https://") -> value
        value.startsWith("/") -> "$BAOZI_ORIGIN$value"
        else -> "$BAOZI_ORIGIN/$value"
    }
}

private fun baoziPathFromUrl(url: String): String {
    val normalized = normalizeBaoziUrl(url)
    val withoutScheme = normalized.substringAfter("://", normalized)
    val pathWithQuery = withoutScheme.substringAfter('/', "")
    return "/$pathWithQuery"
}

private fun String.htmlAttribute(name: String): String {
    val pattern = Regex("""\b${Regex.escape(name)}\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
    return pattern.find(this)?.groupValues?.get(1)?.decodeBaoziHtmlEntities().orEmpty()
}

private fun String.stripBaoziHtml(): String =
    replace(Regex("<[^>]+>"), " ")
        .decodeBaoziHtmlEntities()

private fun String.decodeBaoziHtmlEntities(): String =
    replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace(BAOZI_NUMERIC_ENTITY_REGEX) { match ->
            match.groupValues[1].toIntOrNull()?.toChar()?.toString().orEmpty()
        }
        .replace(BAOZI_HEX_ENTITY_REGEX) { match ->
            match.groupValues[1].toIntOrNull(radix = 16)?.toChar()?.toString().orEmpty()
        }

private fun String.normalizeBaoziSpaces(): String =
    replace(Regex("""\s+"""), " ").trim()

private fun String.unescapeBaoziJsonUrl(): String =
    replace("\\/", "/")
        .replace("\\u0026", "&")
        .replace("\\\\", "\\")
        .trim()

private fun baoziImageFileName(index: Int, url: String): String {
    val extension = url
        .substringBefore('?')
        .substringAfterLast('/')
        .substringAfterLast('.', "jpg")
        .lowercase()
        .takeIf { it in setOf("jpg", "jpeg", "png", "webp", "gif") }
        ?: "jpg"
    return "page_${(index + 1).toString().padStart(4, '0')}.$extension"
}

private val BAOZI_CARD_ANCHOR_REGEX = Regex(
    """<a\b(?=[^>]*\bclass=["'][^"']*comics-card__poster[^"']*["'])[^>]*>.*?</a>""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)
private val BAOZI_CARD_TITLE_REGEX = Regex(
    """<span\b[^>]*class=["'][^"']*comics-card__title[^"']*["'][^>]*>(.*?)</span>""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)
private val BAOZI_AMP_IMG_REGEX = Regex(
    """<amp-img\b[^>]*\bsrc=["']([^"']+)["']""",
    RegexOption.IGNORE_CASE,
)
private val BAOZI_TITLE_REGEX = Regex(
    """<h1\b[^>]*class=["'][^"']*comics-detail__title[^"']*["'][^>]*>(.*?)</h1>""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)
private val BAOZI_CHAPTER_ANCHOR_REGEX = Regex(
    """<a\b(?=[^>]*\bhref=["'][^"']*(?:/comic/chapter/|comic_id=)[^"']*["'])[^>]*>.*?</a>""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)
private val BAOZI_AMP_STATE_REGEX = Regex(
    """<amp-state\b[^>]*id=["']chapter[^"']*Src["'][^>]*>.*?<script\b[^>]*type=["']application/json["'][^>]*>(.*?)</script>.*?</amp-state>""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)
private val BAOZI_JSON_URL_REGEX = Regex(
    """"url"\s*:\s*"([^"]+)"""",
    RegexOption.IGNORE_CASE,
)
private val BAOZI_DATA_SRC_REGEX = Regex(
    """<img\b[^>]*class=["'][^"']*comic-contain__item[^"']*["'][^>]*\bdata-src=["']([^"']+)["']""",
    RegexOption.IGNORE_CASE,
)
private val BAOZI_NEXT_PAGE_REGEX = Regex(
    """<div\b[^>]*class=["'][^"']*next_chapter[^"']*["'][^>]*>.*?<a\b[^>]*href=["']([^"']+)["'][^>]*>.*?(?:下一页|下一頁).*?</a>""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)
private val BAOZI_NUMERIC_ENTITY_REGEX = Regex("""&#(\d+);""")
private val BAOZI_HEX_ENTITY_REGEX = Regex("""&#x([0-9a-fA-F]+);""")
