package app.reader.data.source.remote

import app.reader.data.source.PagedBookSource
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
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

private const val COPY_MANGA_API_ORIGIN = "https://api.copy3000.com"
private const val COPY_MANGA_WEB_ORIGIN = "https://www.copy3000.com"
private const val COPY_MANGA_PAGE_SIZE = 21
private const val COPY_MANGA_RECOMMEND_POS = "3200102"
private const val COPY_MANGA_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:109.0) Gecko/20100101 Firefox/114.0"

/**
 * CopyManga 发现入口。
 *
 * 本地参考 `/Users/asukaki/code/Daily/copymanga-copy20` 的 Tachiyomi 扩展可确认：
 * 推荐/搜索元数据来自 `/api/v3/recs`、`/api/v3/search/comic`，正文图片接口会在未授权环境
 * 返回 `code=210` 的官方 App 限制提示。因此这里仅做漫画发现和正版页面跳转，不抓取正文图片。
 */
class CopyMangaSource(
    private val client: HttpClient,
) : PagedBookSource {
    override val id: String = "copymanga"
    override val name: String = "拷贝漫画"
    override val kind: SourceKind = SourceKind.MANGA
    override val supportsImport: Boolean = false

    override suspend fun catalog(): List<SourceBook> = loadPage("", null).books

    override suspend fun search(query: String): List<SourceBook> = loadPage(query, null).books

    override suspend fun loadPage(query: String, nextToken: String?): SourcePage {
        val offset = nextToken?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        return if (query.isBlank()) {
            loadRecommendPage(offset)
        } else {
            loadSearchPage(query.trim(), offset)
        }
    }

    override suspend fun fetchContent(book: SourceBook): SourceContent {
        error("《${book.title}》需要在拷贝漫画正版页面或官方 App 阅读；本应用不抓取受限制的漫画图片。")
    }

    private suspend fun loadRecommendPage(offset: Int): SourcePage {
        val url = "$COPY_MANGA_API_ORIGIN/api/v3/recs?pos=$COPY_MANGA_RECOMMEND_POS" +
            "&limit=$COPY_MANGA_PAGE_SIZE&offset=$offset"
        val response = copyMangaJson.decodeFromString<CopyMangaApiResponse<CopyMangaRecommendResult>>(
            client.copyMangaGet(url).bodyAsText(),
        )
        val results = response.requireResults()
        return SourcePage(
            books = results.list.mapNotNull { it.comic?.toSourceBook() },
            nextToken = results.nextToken(),
        )
    }

    private suspend fun loadSearchPage(query: String, offset: Int): SourcePage {
        val url = "$COPY_MANGA_API_ORIGIN/api/v3/search/comic?limit=$COPY_MANGA_PAGE_SIZE" +
            "&offset=$offset&q=${query.encodeURLQueryComponent()}&q_type=name&_update=true"
        val response = copyMangaJson.decodeFromString<CopyMangaApiResponse<CopyMangaSearchResult>>(
            client.copyMangaGet(url).bodyAsText(),
        )
        val results = response.requireResults()
        return SourcePage(
            books = results.list.mapNotNull { it.toSourceBook() },
            nextToken = results.nextToken(),
        )
    }

    private fun CopyMangaComic.toSourceBook(): SourceBook? {
        val path = pathWord?.trim().orEmpty()
        val title = name.trim()
        if (path.isBlank() || title.isBlank()) return null
        val authorText = author
            .mapNotNull { it.name.trim().takeIf(String::isNotBlank) }
            .distinct()
            .joinToString("、")
            .ifBlank { authorAlias?.trim().orEmpty() }
            .takeIf(String::isNotBlank)
        return SourceBook(
            sourceId = id,
            id = path,
            title = title,
            author = authorText,
            summary = listOfNotNull(
                popular.takeIf { it > 0 }?.let { "热度：$it" },
                "正版漫画页面；可跳转阅读，正文图片不导入本地。",
            ).joinToString("；"),
            cover = cover.trim().takeIf(String::isNotBlank)?.let(CoverRef::Remote),
            kind = SourceKind.MANGA,
            sourceUrl = "$COPY_MANGA_WEB_ORIGIN/comic/$path",
        )
    }
}

@Serializable
private data class CopyMangaApiResponse<T>(
    val code: Int = 0,
    val message: String = "",
    val results: T? = null,
) {
    fun requireResults(): T {
        if (code != 200) {
            error(message.ifBlank { "拷贝漫画接口返回异常：$code" })
        }
        return results ?: error("拷贝漫画接口没有返回结果")
    }
}

@Serializable
private data class CopyMangaRecommendResult(
    val list: List<CopyMangaRecommendation> = emptyList(),
    val total: Int = 0,
    val limit: Int = COPY_MANGA_PAGE_SIZE,
    val offset: Int = 0,
) {
    fun nextToken(): String? = nextOffset(total, limit, offset)
}

@Serializable
private data class CopyMangaRecommendation(
    val comic: CopyMangaComic? = null,
)

@Serializable
private data class CopyMangaSearchResult(
    val list: List<CopyMangaComic> = emptyList(),
    val total: Int = 0,
    val limit: Int = COPY_MANGA_PAGE_SIZE,
    val offset: Int = 0,
) {
    fun nextToken(): String? = nextOffset(total, limit, offset)
}

@Serializable
private data class CopyMangaComic(
    val name: String = "",
    @SerialName("path_word") val pathWord: String? = null,
    val cover: String = "",
    val popular: Int = 0,
    val author: List<CopyMangaAuthor> = emptyList(),
    @SerialName("author_alias") val authorAlias: String? = null,
)

@Serializable
private data class CopyMangaAuthor(
    val name: String = "",
)

private val copyMangaJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

private suspend fun HttpClient.copyMangaGet(url: String) = get(url) {
    header(HttpHeaders.Accept, "application/json")
    header(HttpHeaders.AcceptLanguage, "en-US,en;q=0.9,zh-TW;q=0.8,zh;q=0.7")
    header(HttpHeaders.UserAgent, COPY_MANGA_USER_AGENT)
    header("Origin", "https://2025copy.com")
    header("Version", "2025.11.21")
    header("Region", "0")
    header("Webp", "0")
}

private fun nextOffset(total: Int, limit: Int, offset: Int): String? {
    val safeLimit = limit.takeIf { it > 0 } ?: COPY_MANGA_PAGE_SIZE
    val next = offset + safeLimit
    return next.takeIf { it < total }?.toString()
}
