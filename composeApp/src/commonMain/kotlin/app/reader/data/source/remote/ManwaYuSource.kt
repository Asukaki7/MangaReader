package app.reader.data.source.remote

import app.reader.data.source.PagedBookSource
import app.reader.data.source.RankedCatalogSource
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
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.encodeURLQueryComponent
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val MANWAYU_ORIGIN = "https://manwauu.cc"
private const val MANWAYU_PAGE_SIZE = 36
private const val MANWAYU_SEARCH_PAGE_SIZE = 20
private const val MANWAYU_IMAGE_PAGE_SIZE = 9999
private const val MANWAYU_SORT_POPULAR = 3
private const val MANWAYU_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:109.0) Gecko/20100101 Firefox/114.0"

/**
 * 漫蛙2 在线漫画源。
 *
 * 参考本地 `/Users/asukaki/code/Daily/copymanga-copy20` 中 `tachiyomi-zh.manwayuplus`：
 * - 目录：`POST /api/cate`
 * - 搜索：`GET /api/search?type=mh`
 * - 详情：`GET /api/comic/{id}/`
 * - 章节：`GET /api/comic/{id}/chapters`
 * - 图片：`GET /api/comic/image/{chapterId}`
 *
 * 导入时返回延迟图片下载器，由 ImportOrchestrator 按章节逐页写入本地，避免长篇漫画一次性占满内存。
 */
class ManwaYuSource(
    private val client: HttpClient,
) : PagedBookSource, RemoteMangaSource, RankedCatalogSource {
    override val id: String = "manwayu"
    override val name: String = "漫蛙2"
    override val kind: SourceKind = SourceKind.MANGA
    override val rankingLabel: String = "人气榜"

    override suspend fun catalog(): List<SourceBook> = loadPage("", null).books

    override suspend fun search(query: String): List<SourceBook> = loadPage(query, null).books

    override suspend fun loadPage(query: String, nextToken: String?): SourcePage {
        val page = nextToken?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        return if (query.isBlank()) {
            loadCatalogPage(page)
        } else {
            loadSearchPage(query.trim(), page)
        }
    }

    override suspend fun fetchContent(book: SourceBook): SourceContent {
        val comicId = book.id.toIntOrNull()
            ?: error("漫蛙2书籍标识异常：${book.id}")
        val detail = loadDetail(comicId)
        val chapters = loadChapters(comicId)
            .filter { chapter -> !chapter.isVip && chapter.coin <= 0 && chapter.picCount > 0 }
            .sortedBy { it.sortId }
        if (chapters.isEmpty()) {
            error("《${book.title}》没有可导入的免费章节，请换一本漫画或稍后重试。")
        }

        return SourceContent.RemoteMangaSnapshot(
            title = detail.title.ifBlank { book.title },
            chapters = chapters.map { chapter ->
                SourceContent.RemoteMangaChapter(
                    id = chapter.id.toString(),
                    title = chapter.title.ifBlank { "第 ${chapter.sortId.toInt()} 话" },
                    pageCountHint = chapter.picCount,
                )
            },
        )
    }

    override suspend fun loadRemoteMangaPages(
        sourceBookId: String,
        sourceChapterId: String,
    ): List<RemoteMangaPage> {
        val comicId = sourceBookId.toIntOrNull()
            ?: error("漫蛙2书籍标识异常：$sourceBookId")
        val chapterId = sourceChapterId.toIntOrNull()
            ?: error("漫蛙2章节标识异常：$sourceChapterId")
        return loadRemotePages(comicId = comicId, chapterId = chapterId, chapterTitle = sourceChapterId)
    }

    private suspend fun loadCatalogPage(page: Int): SourcePage {
        val payload = ManwaCategoryPayload(
            page = ManwaPagePayload(page = page, pageSize = MANWAYU_PAGE_SIZE),
            sort = MANWAYU_SORT_POPULAR,
            comic = ManwaComicFilterPayload(),
        )
        val response = manwaJson.decodeFromString<ManwaApiResponse<ManwaListPayload<ManwaComicDto>>>(
            client.manwaPost("$MANWAYU_ORIGIN/api/cate", manwaJson.encodeToString(payload)).bodyAsText(),
        )
        val data = response.requireData()
        return SourcePage(
            books = data.list.mapNotNull { it.toSourceBook() },
            nextToken = nextPageToken(page, MANWAYU_PAGE_SIZE, data.total),
        )
    }

    private suspend fun loadSearchPage(query: String, page: Int): SourcePage {
        val url = "$MANWAYU_ORIGIN/api/search?type=mh&page=$page&pageSize=$MANWAYU_SEARCH_PAGE_SIZE" +
            "&keyword=${query.encodeURLQueryComponent()}"
        val response = manwaJson.decodeFromString<ManwaApiResponse<ManwaListPayload<ManwaComicDto>>>(
            client.manwaGet(url).bodyAsText(),
        )
        val data = response.requireData()
        return SourcePage(
            books = data.list.mapNotNull { it.toSourceBook() },
            nextToken = nextPageToken(page, MANWAYU_SEARCH_PAGE_SIZE, data.total),
        )
    }

    private suspend fun loadDetail(comicId: Int): ManwaDetailDto {
        val response = manwaJson.decodeFromString<ManwaApiResponse<ManwaDetailDto>>(
            client.manwaGet("$MANWAYU_ORIGIN/api/comic/$comicId/").bodyAsText(),
        )
        return response.requireData()
    }

    private suspend fun loadChapters(comicId: Int): List<ManwaChapterDto> {
        val response = manwaJson.decodeFromString<ManwaApiResponse<ManwaChapterListPayload>>(
            client.manwaGet("$MANWAYU_ORIGIN/api/comic/$comicId/chapters").bodyAsText(),
        )
        return response.requireData().list
    }

    private suspend fun loadRemotePages(
        comicId: Int,
        chapterId: Int,
        chapterTitle: String,
    ): List<RemoteMangaPage> {
        val response = manwaJson.decodeFromString<ManwaApiResponse<ManwaImageListPayload>>(
            client.manwaGet(
                "$MANWAYU_ORIGIN/api/comic/image/$chapterId?page=1&page_size=$MANWAYU_IMAGE_PAGE_SIZE",
            ).bodyAsText(),
        )
        val images = response.requireData().images
        if (images.isEmpty()) {
            error("章节「$chapterTitle」没有返回图片")
        }
        return images.mapIndexedNotNull { index, image ->
            val url = image.url.trim()
            if (url.isBlank()) return@mapIndexedNotNull null
            RemoteMangaPage(
                id = "$chapterId:${index + 1}",
                fileName = imageFileName(index, url),
                request = manwaImageRequest(url, referer = "$MANWAYU_ORIGIN/comic/$comicId"),
            )
        }
    }

    private fun ManwaComicDto.toSourceBook(): SourceBook? {
        val comicId = id ?: url.comicIdFromPath()
        val title = title.trim()
        if (comicId == null || title.isBlank()) return null
        val coverUrl = listOfNotNull(cover, pic).firstOrNull { it.isNotBlank() }
        val introText = listOfNotNull(description, intro).firstOrNull { it.isNotBlank() }
        return SourceBook(
            sourceId = this@ManwaYuSource.id,
            id = comicId.toString(),
            title = title,
            author = author.trim().takeIf(String::isNotBlank),
            summary = listOfNotNull(
                tags?.trim()?.takeIf(String::isNotBlank)?.let { "标签：$it" },
                status?.let { "状态：${it.displayStatus()}" },
                collection?.takeIf { it > 0 }?.let { "收藏：$it" },
                introText?.trim(),
                "在线漫画源；导入后按章节保存到本地书架。",
            ).joinToString("；"),
            cover = coverUrl?.trim()?.let(CoverRef::Remote),
            kind = SourceKind.MANGA,
            sourceUrl = "$MANWAYU_ORIGIN/comic/$comicId",
        )
    }
}

@Serializable
private data class ManwaApiResponse<T>(
    val code: Int = 0,
    val msg: String = "",
    val data: T? = null,
) {
    fun requireData(): T {
        if (code != 200) {
            error(msg.ifBlank { "漫蛙2接口返回异常：$code" })
        }
        return data ?: error("漫蛙2接口没有返回结果")
    }
}

@Serializable
private data class ManwaCategoryPayload(
    val page: ManwaPagePayload,
    val sort: Int,
    val comic: ManwaComicFilterPayload,
)

@Serializable
private data class ManwaPagePayload(
    val page: Int,
    val pageSize: Int,
)

@Serializable
private data class ManwaComicFilterPayload(
    val status: Int = 0,
    val region: Int = 0,
    val type: Int = 0,
    val level: Int = 0,
)

@Serializable
private data class ManwaListPayload<T>(
    val list: List<T> = emptyList(),
    val total: Int = 0,
)

@Serializable
private data class ManwaComicDto(
    val id: Int? = null,
    val title: String = "",
    val author: String = "",
    val cover: String? = null,
    val pic: String? = null,
    val description: String? = null,
    val intro: String? = null,
    val tags: String? = null,
    val status: Int? = null,
    val collection: Int? = null,
    val url: String = "",
)

@Serializable
private data class ManwaDetailDto(
    val id: Int = 0,
    val title: String = "",
    val cover: String = "",
    val author: String = "",
    val tags: String = "",
    val intro: String = "",
    @SerialName("isCopyright") val isCopyright: Boolean = false,
    val locks: Boolean = false,
)

@Serializable
private data class ManwaChapterListPayload(
    val list: List<ManwaChapterDto> = emptyList(),
)

@Serializable
private data class ManwaChapterDto(
    val id: Int = 0,
    val title: String = "",
    val comicId: Int = 0,
    val isVip: Boolean = false,
    val coin: Int = 0,
    val sortId: Double = 0.0,
    val picCount: Int = 0,
)

@Serializable
private data class ManwaImageListPayload(
    val images: List<ManwaImageDto> = emptyList(),
)

@Serializable
private data class ManwaImageDto(
    val url: String = "",
)

private val manwaJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

private suspend fun HttpClient.manwaGet(url: String) = get(url) {
    header(HttpHeaders.Accept, "application/json")
    header(HttpHeaders.UserAgent, MANWAYU_USER_AGENT)
    header(HttpHeaders.Referrer, "$MANWAYU_ORIGIN/cate/")
    header("Origin", MANWAYU_ORIGIN)
}

private suspend fun HttpClient.manwaPost(url: String, body: String) = post(url) {
    header(HttpHeaders.Accept, "application/json")
    header(HttpHeaders.UserAgent, MANWAYU_USER_AGENT)
    header(HttpHeaders.Referrer, "$MANWAYU_ORIGIN/cate/")
    header("Origin", MANWAYU_ORIGIN)
    contentType(ContentType.Application.Json)
    setBody(body)
}

private fun manwaImageRequest(url: String, referer: String): RemoteMangaImageRequest =
    RemoteMangaImageRequest(
        url = url,
        headers = mapOf(
            HttpHeaders.Accept to "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8",
            HttpHeaders.UserAgent to MANWAYU_USER_AGENT,
            HttpHeaders.Referrer to referer,
        ),
    )

private fun nextPageToken(page: Int, pageSize: Int, total: Int): String? =
    (page + 1).takeIf { page * pageSize < total }?.toString()

private fun String.comicIdFromPath(): Int? =
    trimEnd('/').substringAfterLast('/').toIntOrNull()

private fun Int.displayStatus(): String = when (this) {
    1 -> "连载"
    2 -> "完结"
    else -> "未知"
}

private fun imageFileName(index: Int, url: String): String {
    val extension = url
        .substringBefore('?')
        .substringAfterLast('/')
        .substringAfterLast('.', "jpg")
        .lowercase()
        .takeIf { it in setOf("jpg", "jpeg", "png", "webp", "gif") }
        ?: "jpg"
    return "page_${(index + 1).toString().padStart(4, '0')}.$extension"
}
