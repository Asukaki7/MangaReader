package app.reader.data.source.remote

import app.reader.data.repository.SourceTokenProvider
import app.reader.data.source.AuthenticatableSource
import app.reader.data.source.PagedBookSource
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
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.encodeURLQueryComponent
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

const val VOMIC_MH_SOURCE_ID = "vomicmh"
const val VOMIC_MH_SOURCE_NAME = "vomic漫+"
internal const val VOMIC_API_ORIGIN = "http://43.143.245.32/pics"
private const val VOMIC_WEB_ORIGIN = "https://vomicmh.com"
private const val VOMIC_PAGE_SIZE = 12
private const val VOMIC_SEARCH_PAGE_SIZE = 10
internal const val VOMIC_USER_AGENT = "Dart/3.7 (dart:io)"
const val VOMIC_AUTH_REQUIRED_MESSAGE =
    "vomic漫+ 需要登录授权，请在设置页登录后再导入或阅读。"

/**
 * vomic漫+ 远程漫画源。
 *
 * 参考 `copymanga-copy20` 的 `tachiyomi-zh.vomicmh` 扩展：
 * - 目录：`/c/getCartoonList`
 * - 搜索：`/c/getCartoonList?keyword=...`
 * - 详情：`/c/getCartoonInfoV1`
 * - 图片：`/c/getChapterInfo`
 *
 * 该源的内容接口需要 `Authorization: Bearer <token>`，所以导入和阅读前都走
 * [AuthenticatableSource] 预检。token 只通过 [SourceTokenProvider] 读取，源本身不保存账号密码。
 */
class VomicMhSource(
    private val client: HttpClient,
    private val tokenProvider: SourceTokenProvider,
) : PagedBookSource, RemoteMangaSource, AuthenticatableSource {
    override val id: String = VOMIC_MH_SOURCE_ID
    override val name: String = VOMIC_MH_SOURCE_NAME
    override val kind: SourceKind = SourceKind.MANGA
    override val authorizationRequiredMessage: String = VOMIC_AUTH_REQUIRED_MESSAGE

    override suspend fun catalog(): List<SourceBook> = loadPage("", null).books

    override suspend fun search(query: String): List<SourceBook> = loadPage(query, null).books

    override suspend fun isAuthorized(): Boolean =
        tokenProvider.currentToken(id).trim().isNotBlank()

    override suspend fun loadPage(query: String, nextToken: String?): SourcePage {
        val page = nextToken?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        return if (query.isBlank()) {
            loadCatalogPage(page)
        } else {
            loadSearchPage(query.trim(), page)
        }
    }

    override suspend fun fetchContent(book: SourceBook): SourceContent {
        val token = requireVomicToken()
        val comicId = book.id.toIntOrNull()
            ?: error("vomic漫+ 书籍标识异常：${book.id}")
        val detail = loadDetail(comicId, token)
        val chapters = detail.chapterList
            .flatMap { it.values }
            .filter { it.id > 0 }
            .distinctBy { it.id }
            .sortedBy { it.id }
        if (chapters.isEmpty()) {
            error("《${book.title}》没有可导入的章节")
        }

        return SourceContent.RemoteMangaSnapshot(
            title = detail.name.trim().ifBlank { book.title },
            chapters = chapters.map { chapter ->
                SourceContent.RemoteMangaChapter(
                    id = chapter.id.toString(),
                    title = listOf(chapter.groupName, chapter.name)
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                        .distinct()
                        .joinToString(" · ")
                        .ifBlank { "未命名章节" },
                    pageCountHint = 0,
                )
            },
        )
    }

    override suspend fun loadRemoteMangaPages(
        sourceBookId: String,
        sourceChapterId: String,
    ): List<RemoteMangaPage> {
        val token = requireVomicToken()
        val chapterId = sourceChapterId.toIntOrNull()
            ?: error("vomic漫+ 章节标识异常：$sourceChapterId")
        val response = vomicJson.decodeFromString<VomicApiResponse<VomicContentDto>>(
            client.vomicApiGet(
                "$VOMIC_API_ORIGIN/c/getChapterInfo?c_id=$chapterId&clarity=gq",
                token = token,
            ).bodyAsText(),
        )
        val content = response.requireData()
        val images = content.imgList.mapNotNull { it.url.trim().takeIf(String::isNotBlank) }
        if (images.isEmpty()) {
            error("章节「$sourceChapterId」没有返回图片")
        }

        return images.mapIndexed { index, url ->
            RemoteMangaPage(
                id = "$chapterId:${index + 1}",
                fileName = vomicImageFileName(index, url),
                load = {
                    client.vomicImageGet(url).bodyAsBytes()
                },
            )
        }
    }

    private suspend fun loadCatalogPage(page: Int): SourcePage {
        val url = "$VOMIC_API_ORIGIN/c/getCartoonList?cat_id=0&page=$page&limit=$VOMIC_PAGE_SIZE" +
            "&sort=hot_value&sex=&process=&creativity=%E5%85%A8%E9%83%A8"
        val response = vomicJson.decodeFromString<VomicApiResponse<List<VomicComicDto>>>(
            client.vomicApiGet(url).bodyAsText(),
        )
        val comics = response.requireData()
        return SourcePage(
            books = comics.mapNotNull { it.toSourceBook() },
            nextToken = (page + 1).takeIf { comics.size >= VOMIC_PAGE_SIZE }?.toString(),
        )
    }

    private suspend fun loadSearchPage(query: String, page: Int): SourcePage {
        val url = "$VOMIC_API_ORIGIN/c/getCartoonList?keyword=${query.encodeURLQueryComponent()}" +
            "&page=$page&limit=$VOMIC_SEARCH_PAGE_SIZE"
        val response = vomicJson.decodeFromString<VomicApiResponse<List<VomicComicDto>>>(
            client.vomicApiGet(url).bodyAsText(),
        )
        val comics = response.requireData()
        return SourcePage(
            books = comics.mapNotNull { it.toSourceBook() },
            nextToken = (page + 1).takeIf { comics.size >= VOMIC_SEARCH_PAGE_SIZE }?.toString(),
        )
    }

    private suspend fun loadDetail(comicId: Int, token: String): VomicDetailDto {
        val response = vomicJson.decodeFromString<VomicApiResponse<VomicDetailDto>>(
            client.vomicApiGet(
                "$VOMIC_API_ORIGIN/c/getCartoonInfoV1?car_id=$comicId&comment_id",
                token = token,
            ).bodyAsText(),
        )
        return response.requireData()
    }

    private suspend fun requireVomicToken(): String {
        val token = tokenProvider.currentToken(id).trim().removeVomicBearerPrefix()
        if (token.isBlank()) {
            error(VOMIC_AUTH_REQUIRED_MESSAGE)
        }
        return token
    }

    private fun VomicComicDto.toSourceBook(): SourceBook? {
        val title = name.trim()
        if (id <= 0 || title.isBlank()) return null
        return SourceBook(
            sourceId = this@VomicMhSource.id,
            id = id.toString(),
            title = title,
            author = author.trim().takeIf(String::isNotBlank),
            summary = listOfNotNull(
                tags.trim().takeIf(String::isNotBlank)?.let { "标签：${it.replace(" ", "、")}" },
                process.trim().takeIf(String::isNotBlank)?.let { "状态：$it" },
                intro.trim().takeIf(String::isNotBlank),
                "需要登录授权；导入后按章节快照保存，阅读时在线加载图片。",
            ).joinToString("；"),
            cover = cover.trim().takeIf(String::isNotBlank)?.let(CoverRef::Remote),
            kind = SourceKind.MANGA,
            sourceUrl = "$VOMIC_WEB_ORIGIN/detail/$id",
        )
    }
}

@Serializable
private data class VomicApiResponse<T>(
    val code: Int = 0,
    val data: T? = null,
) {
    fun requireData(): T {
        if (code != 200) {
            error(
                if (code == 401) {
                    VOMIC_AUTH_REQUIRED_MESSAGE
                } else {
                    "vomic漫+ 接口返回异常：$code"
                },
            )
        }
        return data ?: error("vomic漫+ 接口没有返回结果")
    }
}

@Serializable
private data class VomicComicDto(
    val id: Int = 0,
    val name: String = "",
    val cover: String = "",
    val tags: String = "",
    val intro: String = "",
    val author: String = "",
    val process: String = "",
    @SerialName("score_num") val scoreNum: Int = 0,
    @SerialName("collect_num") val collectNum: Int = 0,
    @SerialName("view_num") val viewNum: Int = 0,
    val score: String = "?",
)

@Serializable
private data class VomicDetailDto(
    val id: Int = 0,
    val name: String = "",
    val cover: String = "",
    val intro: String = "",
    val author: String = "",
    val process: String = "",
    val tags: String = "",
    @SerialName("chapter_list") val chapterList: List<VomicChapterGroupDto> = emptyList(),
)

@Serializable
private data class VomicChapterGroupDto(
    val values: List<VomicChapterDto> = emptyList(),
)

@Serializable
private data class VomicChapterDto(
    val id: Int = 0,
    val name: String = "",
    @SerialName("car_id") val carId: Int = 0,
    @SerialName("group_name") val groupName: String = "",
)

@Serializable
private data class VomicContentDto(
    val id: Int = 0,
    @SerialName("car_id") val carId: Int = 0,
    @SerialName("img_list") val imgList: List<VomicImageDto> = emptyList(),
)

@Serializable
private data class VomicImageDto(
    val url: String = "",
)

private val vomicJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

private suspend fun HttpClient.vomicApiGet(url: String, token: String? = null) = get(url) {
    header(HttpHeaders.Accept, "application/json")
    header(HttpHeaders.UserAgent, VOMIC_USER_AGENT)
    header("name", "pics")
    header("platform", "android")
    header("showsuccess", "false")
    header("showtoast", "false")
    header("version", "1.0.10")
    if (!token.isNullOrBlank()) {
        header(HttpHeaders.Authorization, "Bearer $token")
    }
}

private suspend fun HttpClient.vomicImageGet(url: String) = get(url) {
    header(HttpHeaders.Accept, "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8")
    header(HttpHeaders.UserAgent, VOMIC_USER_AGENT)
    header(HttpHeaders.Referrer, "$VOMIC_WEB_ORIGIN/")
}

private fun vomicImageFileName(index: Int, url: String): String {
    val extension = url
        .substringBefore('?')
        .substringAfterLast('/')
        .substringAfterLast('.', "jpg")
        .lowercase()
        .takeIf { it in setOf("jpg", "jpeg", "png", "webp", "gif") }
        ?: "jpg"
    return "page_${(index + 1).toString().padStart(4, '0')}.$extension"
}

internal fun String.removeVomicBearerPrefix(): String =
    replace(Regex("^Bearer\\s+", RegexOption.IGNORE_CASE), "").trim()
