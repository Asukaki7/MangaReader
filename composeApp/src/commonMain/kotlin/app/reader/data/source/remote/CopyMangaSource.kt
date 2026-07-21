package app.reader.data.source.remote

import app.reader.data.repository.CopyMangaTokenProvider
import app.reader.data.source.RemoteMangaImageRequest
import app.reader.data.source.AuthenticatableSource
import app.reader.data.source.LightweightRemoteMangaUpdateSource
import app.reader.data.source.PagedBookSource
import app.reader.data.source.RankedCatalogSource
import app.reader.data.source.RemoteMangaLatestChapter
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
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

private const val COPY_MANGA_API_ORIGIN = "https://api.copy3000.com"
private const val COPY_MANGA_WEB_ORIGIN = "https://www.copy3000.com"
private const val COPY_MANGA_API_ORIGIN_HEADER = "https://2025copy.com"
private const val COPY_MANGA_PLATFORM = "1"
private const val COPY_MANGA_PAGE_SIZE = 21
private const val COPY_MANGA_CHAPTER_PAGE_SIZE = 500
private const val COPY_MANGA_RECOMMEND_POS = "3200102"
private const val COPY_MANGA_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:109.0) Gecko/20100101 Firefox/114.0"

/**
 * CopyManga 内容源。
 *
 * 目录和搜索不要求授权；导入/阅读前必须使用设置页的官方 WebView 登录态授权。
 * 导入阶段只保存作品与章节快照，图片列表在阅读器打开章节时读取，具体图片字节继续按页懒加载。
 */
class CopyMangaSource(
    private val client: HttpClient,
    private val tokenProvider: CopyMangaTokenProvider,
) : PagedBookSource, LightweightRemoteMangaUpdateSource, AuthenticatableSource, RankedCatalogSource {
    override val id: String = "copymanga"
    override val name: String = "拷贝漫画"
    override val kind: SourceKind = SourceKind.MANGA
    override val supportsImport: Boolean = true
    override val authorizationRequiredMessage: String = COPY_MANGA_AUTH_REQUIRED_MESSAGE
    override val rankingLabel: String = "推荐榜"

    override suspend fun catalog(): List<SourceBook> = loadPage("", null).books

    override suspend fun search(query: String): List<SourceBook> = loadPage(query, null).books

    override suspend fun isAuthorized(): Boolean =
        tokenProvider.currentToken().trim().isNotBlank()

    override suspend fun fetchLatestChapter(
        sourceBookId: String,
        localLatestChapterId: String,
    ): RemoteMangaLatestChapter? {
        val groupPath = localLatestChapterId.substringBefore('|').trim()
        if (groupPath.isBlank() || groupPath == localLatestChapterId) return null
        val token = requireCopyMangaToken()
        val firstPage = loadChapterSlice(
            pathWord = sourceBookId,
            groupPath = groupPath,
            token = token,
            limit = 1,
            offset = 0,
        )
        if (firstPage.total <= 0) return null

        // CopyManga 的 offset 从第一章开始。先用单条请求读取 total，再定位最后一个 offset，
        // 仍然只传输至多两条章节元数据，不拉取完整目录。
        val latestPage = if (firstPage.total == 1) {
            firstPage
        } else {
            loadChapterSlice(
                pathWord = sourceBookId,
                groupPath = groupPath,
                token = token,
                limit = 1,
                offset = firstPage.total - 1,
            )
        }
        val chapter = latestPage.list.firstOrNull { it.uuid.isNotBlank() } ?: return null
        return RemoteMangaLatestChapter(
            id = "$groupPath|${chapter.uuid}",
            title = chapter.name.trim().ifBlank { "未命名章节" },
        )
    }

    override suspend fun loadPage(query: String, nextToken: String?): SourcePage {
        val offset = nextToken?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        return if (query.isBlank()) {
            loadRecommendPage(offset)
        } else {
            loadSearchPage(query.trim(), offset)
        }
    }

    override suspend fun fetchContent(book: SourceBook): SourceContent {
        val token = requireCopyMangaToken()
        val detail = loadDetail(pathWord = book.id, token = token)
        val selectedGroup = detail.selectReadableGroup()
            ?: error("《${book.title}》没有可导入的章节分组")
        val chapters = loadAllChapters(
            pathWord = book.id,
            groupPath = selectedGroup.pathWord,
            token = token,
        )
        if (chapters.isEmpty()) {
            error("《${book.title}》没有可导入的章节")
        }

        return SourceContent.RemoteMangaSnapshot(
            title = detail.comic?.name?.trim()?.takeIf(String::isNotBlank) ?: book.title,
            chapters = chapters.asReversed().map { chapter ->
                SourceContent.RemoteMangaChapter(
                    id = "${selectedGroup.pathWord}|${chapter.uuid}",
                    title = chapter.name.trim().ifBlank { "未命名章节" },
                    pageCountHint = chapter.size.coerceAtLeast(0),
                )
            },
        )
    }

    override suspend fun loadRemoteMangaPages(
        sourceBookId: String,
        sourceChapterId: String,
    ): List<RemoteMangaPage> {
        val token = requireCopyMangaToken()
        val chapterUuid = sourceChapterId.substringAfter('|').trim()
        if (chapterUuid.isBlank()) {
            error("拷贝漫画章节标识异常：$sourceChapterId")
        }

        val response = copyMangaJson.decodeFromString<CopyMangaApiResponse<CopyMangaPageListResult>>(
            client.copyMangaGet(
                "$COPY_MANGA_API_ORIGIN/api/v3/comic/$sourceBookId/chapter2/$chapterUuid",
                token = token,
            ).bodyAsText(),
        )
        val result = response.requireResults()
        if (result.showApp) {
            error(COPY_MANGA_AUTH_REQUIRED_MESSAGE)
        }
        val chapter = result.chapter ?: error("拷贝漫画章节没有返回图片列表")
        val pages = chapter.contents.mapIndexedNotNull { index, content ->
            val url = content.url.trim()
            if (url.isBlank()) return@mapIndexedNotNull null
            if (url.contains("tachiyomi", ignoreCase = true)) {
                error("拷贝漫画返回了受限占位图片，请在设置页重新登录后再试。")
            }
            CopyMangaRemotePageDraft(
                index = index,
                order = chapter.words.getOrNull(index) ?: (index + 1),
                url = url,
            )
        }.sortedWith(compareBy<CopyMangaRemotePageDraft> { it.order }.thenBy { it.index })

        if (pages.isEmpty()) {
            error("章节「$chapterUuid」没有返回图片")
        }

        return pages.mapIndexed { sortedIndex, page ->
            RemoteMangaPage(
                id = "$chapterUuid:${page.order}",
                fileName = imageFileName(sortedIndex, page.url),
                request = copyMangaImageRequest(page.url),
            )
        }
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

    private suspend fun loadDetail(pathWord: String, token: String): CopyMangaDetailResult {
        val response = copyMangaJson.decodeFromString<CopyMangaApiResponse<CopyMangaDetailResult>>(
            client.copyMangaGet(
                "$COPY_MANGA_API_ORIGIN/api/v3/comic2/$pathWord",
                token = token,
            ).bodyAsText(),
        )
        return response.requireResults()
    }

    private suspend fun loadAllChapters(
        pathWord: String,
        groupPath: String,
        token: String,
    ): List<CopyMangaChapterDto> {
        val chapters = mutableListOf<CopyMangaChapterDto>()
        var offset = 0
        while (true) {
            val response = copyMangaJson.decodeFromString<CopyMangaApiResponse<CopyMangaChapterListResult>>(
                client.copyMangaGet(
                    "$COPY_MANGA_API_ORIGIN/api/v3/comic/$pathWord/group/$groupPath/chapters" +
                        "?limit=$COPY_MANGA_CHAPTER_PAGE_SIZE&offset=$offset",
                    token = token,
                ).bodyAsText(),
            )
            val results = response.requireResults()
            chapters += results.list.filter { it.uuid.isNotBlank() }
            offset = results.nextOffset() ?: break
        }
        return chapters
    }

    private suspend fun loadChapterSlice(
        pathWord: String,
        groupPath: String,
        token: String,
        limit: Int,
        offset: Int,
    ): CopyMangaChapterListResult {
        val response = copyMangaJson.decodeFromString<CopyMangaApiResponse<CopyMangaChapterListResult>>(
            client.copyMangaGet(
                "$COPY_MANGA_API_ORIGIN/api/v3/comic/$pathWord/group/$groupPath/chapters" +
                    "?limit=$limit&offset=$offset",
                token = token,
            ).bodyAsText(),
        )
        return response.requireResults()
    }

    private suspend fun requireCopyMangaToken(): String {
        val token = tokenProvider.currentToken().trim()
        if (token.isBlank()) {
            error("请先登录拷贝漫画：前往设置页完成授权后再导入或阅读。")
        }
        return token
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
                "正版漫画页面；授权后可导入章节快照，阅读时在线加载图片。",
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
            error(copyMangaApiErrorMessage(code, message))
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
private data class CopyMangaDetailResult(
    val comic: CopyMangaComic? = null,
    val groups: Map<String, CopyMangaGroupDto> = emptyMap(),
) {
    fun selectReadableGroup(): CopyMangaSelectedGroup? {
        val entry = groups.entries.firstOrNull { it.key == "default" }
            ?: groups.entries.firstOrNull()
            ?: return null
        val pathWord = entry.value.pathWord.trim().ifBlank { entry.key }
        return pathWord.takeIf(String::isNotBlank)?.let {
            CopyMangaSelectedGroup(
                name = entry.value.name.trim().ifBlank { entry.key },
                pathWord = it,
            )
        }
    }
}

private data class CopyMangaSelectedGroup(
    val name: String,
    val pathWord: String,
)

@Serializable
private data class CopyMangaGroupDto(
    val name: String = "",
    @SerialName("path_word") val pathWord: String = "",
)

@Serializable
private data class CopyMangaChapterListResult(
    val list: List<CopyMangaChapterDto> = emptyList(),
    val total: Int = 0,
    val limit: Int = COPY_MANGA_CHAPTER_PAGE_SIZE,
    val offset: Int = 0,
) {
    fun nextOffset(): Int? = nextOffset(total, limit, offset)?.toIntOrNull()
}

@Serializable
private data class CopyMangaChapterDto(
    val uuid: String = "",
    val name: String = "",
    val size: Int = 0,
)

@Serializable
private data class CopyMangaPageListResult(
    val chapter: CopyMangaPageChapterDto? = null,
    @SerialName("show_app") val showApp: Boolean = false,
)

@Serializable
private data class CopyMangaPageChapterDto(
    val uuid: String = "",
    val contents: List<CopyMangaUrlDto> = emptyList(),
    val words: List<Int> = emptyList(),
)

@Serializable
private data class CopyMangaUrlDto(
    val url: String = "",
)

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

private data class CopyMangaRemotePageDraft(
    val index: Int,
    val order: Int,
    val url: String,
)

private val copyMangaJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

private suspend fun HttpClient.copyMangaGet(url: String, token: String? = null) = get(url) {
    header(HttpHeaders.Accept, "application/json")
    header(HttpHeaders.AcceptLanguage, "en-US,en;q=0.9,zh-TW;q=0.8,zh;q=0.7")
    header(HttpHeaders.UserAgent, COPY_MANGA_USER_AGENT)
    header("Origin", COPY_MANGA_API_ORIGIN_HEADER)
    header("Version", "2025.11.21")
    header("Region", "0")
    header("Webp", "0")
    header("platform", COPY_MANGA_PLATFORM)
    header("sec-fetch-dest", "document")
    header("sec-fetch-mode", "navigate")
    header("sec-fetch-site", "same-origin")
    header("sec-fetch-user", "?1")
    header("upgrade-insecure-requests", "1")
    if (!token.isNullOrBlank()) {
        header("Authorization", "Token $token")
    }
}

private fun copyMangaImageRequest(url: String): RemoteMangaImageRequest =
    RemoteMangaImageRequest(
        url = url,
        headers = mapOf(
            HttpHeaders.Accept to "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8",
            HttpHeaders.UserAgent to COPY_MANGA_USER_AGENT,
            HttpHeaders.Referrer to "$COPY_MANGA_WEB_ORIGIN/",
        ),
    )

private fun nextOffset(total: Int, limit: Int, offset: Int): String? {
    val safeLimit = limit.takeIf { it > 0 } ?: COPY_MANGA_PAGE_SIZE
    val next = offset + safeLimit
    return next.takeIf { it < total }?.toString()
}

private fun copyMangaApiErrorMessage(code: Int, message: String): String {
    val text = message.ifBlank { "拷贝漫画接口返回异常：$code" }
    return when {
        code == 210 -> copyMangaRiskControlMessage(text)
        text.requiresCopyMangaAuthorization() -> COPY_MANGA_AUTH_REQUIRED_MESSAGE
        else -> text
    }
}

private fun copyMangaRiskControlMessage(message: String): String =
    "拷贝漫画服务端返回 210，当前授权来源被拒绝：$message。" +
        "请先在官方页面确认账号状态，清除本应用里的授权后通过 copy3000 官方入口重新登录；" +
        "如果仍提示盗版或异常来源，短时间内不要反复授权，等待服务端限制解除。"

private fun String.requiresCopyMangaAuthorization(): Boolean =
    contains("show_app", ignoreCase = true) ||
        contains("官方", ignoreCase = true) ||
        contains("App", ignoreCase = true) ||
        contains("登录", ignoreCase = true) ||
        contains("授權", ignoreCase = true) ||
        contains("授权", ignoreCase = true)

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

private const val COPY_MANGA_AUTH_REQUIRED_MESSAGE =
    "拷贝漫画需要登录或官方 App 授权，请在设置页重新登录。"
