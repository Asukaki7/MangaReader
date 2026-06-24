package app.reader.data.source.remote

import app.reader.data.source.BookSource
import app.reader.data.source.SourceContent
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

private const val SFACG_MOBILE_ORIGIN = "https://m.sfacg.com"
private const val SFACG_COVER_ORIGIN = "https://rs.sfacg.com/web/novel/images/NovelCover/Big"
private const val SFACG_DEFAULT_QUERY = "魔女"
private const val SFACG_USER_AGENT =
    "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 Mobile/15E148"

/**
 * SF 轻小说公开章节源。
 *
 * 参考 Light-Novel-Yuedu-Source 的 SF 轻小说(m)规则：
 * - 搜索：`/API/HTML5.ashx?op=search&keyword=...`
 * - 目录：`/i/{NovelID}/`
 * - 正文：`/c/{chapterId}/` 中 `text-indent: 2em` 容器
 *
 * 这里严格只导入页面直接公开的免费章节，并跳过目录中带锁的 VIP 章节。
 * 导入结果按章节落地，不再把所有正文合并成一个大 TXT。
 */
class SfacgSource(
    private val client: HttpClient,
) : BookSource {
    override val id: String = "sfacg"
    override val name: String = "SF轻小说"
    override val kind: SourceKind = SourceKind.NOVEL

    override suspend fun catalog(): List<SourceBook> = search(SFACG_DEFAULT_QUERY)

    override suspend fun search(query: String): List<SourceBook> {
        val keyword = query.trim().ifBlank { SFACG_DEFAULT_QUERY }
        val body = client.sfacgGet(
            "$SFACG_MOBILE_ORIGIN/API/HTML5.ashx?op=search&keyword=${keyword.encodeURLQueryComponent()}",
        ).bodyAsText()
        val response = SFACG_JSON.decodeFromString<SfacgSearchResponse>(body)
        if (response.status != 200) return emptyList()
        return response.novels
            .mapNotNull { it.toSourceBook() }
            .distinctBy { it.id }
            .take(25)
    }

    override suspend fun fetchContent(book: SourceBook): SourceContent {
        val novelId = book.id.toIntOrNull()
            ?: error("SF轻小说书籍标识异常：${book.id}")
        val tocUrl = "$SFACG_MOBILE_ORIGIN/i/$novelId/"
        val tocHtml = client.sfacgGet(tocUrl).bodyAsText()
        val chapters = parseTableOfContents(tocHtml)
        val publicChapters = chapters.filterNot { it.locked }
        if (publicChapters.isEmpty()) {
            error("《${book.title}》没有可导入的公开免费章节，请换一本书或稍后重试。")
        }

        val imported = mutableListOf<SfacgImportedChapter>()
        publicChapters.forEachIndexed { index, chapter ->
            val chapterHtml = runCatching {
                client.sfacgGet(
                    url = "$SFACG_MOBILE_ORIGIN/c/${chapter.id}/",
                    referer = tocUrl,
                ).bodyAsText()
            }.getOrElse { error ->
                error("《${book.title}》第 ${index + 1} 个公开章节「${chapter.title}」下载失败：${error.message ?: "请稍后重试"}")
            }
            val body = parseChapterContent(chapterHtml)
            if (body.isNotBlank()) {
                imported += SfacgImportedChapter(chapter, body)
            }
        }

        if (imported.isEmpty()) {
            error("《${book.title}》没有返回可导入的公开正文，请稍后重试或换一本书。")
        }

        return SourceContent.ChapteredNovel(
            title = book.title,
            chapters = imported.map { importedChapter ->
                SourceContent.TextChapter(
                    id = importedChapter.chapter.id,
                    title = importedChapter.chapter.displayTitle(),
                    body = importedChapter.body,
                )
            },
        )
    }

    private fun SfacgNovel.toSourceBook(): SourceBook? {
        val novelId = novelId ?: return null
        val title = name.normalizeSpaces()
        if (title.isBlank()) return null
        val type = typeName.normalizeSpaces().takeIf { it.isNotBlank() }
        val score = point?.let { "评分：$it" }
        return SourceBook(
            sourceId = id,
            id = novelId.toString(),
            title = title,
            author = author.normalizeSpaces().takeIf { it.isNotBlank() },
            summary = listOfNotNull(
                type?.let { "类型：$it" },
                score,
                "导入公开免费章节，VIP/锁章会跳过。",
            ).joinToString("；"),
            cover = coverPath
                .normalizeSpaces()
                .takeIf { it.isNotBlank() }
                ?.let { CoverRef.Remote("$SFACG_COVER_ORIGIN/${it.trimStart('/')}") },
            kind = SourceKind.NOVEL,
            sourceUrl = "$SFACG_MOBILE_ORIGIN/b/$novelId/",
        )
    }
}

@Serializable
private data class SfacgSearchResponse(
    @SerialName("Status") val status: Int = 0,
    @SerialName("Novels") val novels: List<SfacgNovel> = emptyList(),
)

@Serializable
private data class SfacgNovel(
    @SerialName("NovelName") val name: String = "",
    @SerialName("AuthorName") val author: String = "",
    @SerialName("TypeName") val typeName: String = "",
    @SerialName("Point") val point: Double? = null,
    @SerialName("NovelCover") val coverPath: String = "",
    @SerialName("NovelID") val novelId: Int? = null,
)

private data class SfacgChapter(
    val id: String,
    val title: String,
    val volume: String?,
    val locked: Boolean,
)

private data class SfacgImportedChapter(
    val chapter: SfacgChapter,
    val body: String,
)

private val SFACG_JSON = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

private suspend fun HttpClient.sfacgGet(url: String, referer: String? = null) = get(url) {
    header(HttpHeaders.UserAgent, SFACG_USER_AGENT)
    header(HttpHeaders.Accept, "text/html,application/json;q=0.9,*/*;q=0.8")
    if (referer != null) {
        header("Referer", referer)
    }
}

private fun parseTableOfContents(html: String): List<SfacgChapter> {
    val chapters = mutableListOf<SfacgChapter>()
    var currentVolume: String? = null
    TOC_TOKEN_REGEX.findAll(html).forEach { match ->
        val volume = match.groupValues[1].stripHtml().normalizeSpaces()
        if (volume.isNotBlank()) {
            currentVolume = volume
            return@forEach
        }

        val chapterId = match.groupValues[2]
        val rawTitle = match.groupValues[3]
        val title = rawTitle.stripHtml().normalizeSpaces()
        if (chapterId.isNotBlank() && title.isNotBlank()) {
            chapters += SfacgChapter(
                id = chapterId,
                title = title,
                volume = currentVolume,
                locked = rawTitle.contains("icon-lock", ignoreCase = true),
            )
        }
    }
    return chapters
}

private fun parseChapterContent(html: String): String {
    val block = CHAPTER_BODY_REGEX.find(html)?.groupValues?.get(1).orEmpty()
    return block.htmlToPlainParagraphs()
}

private fun SfacgChapter.displayTitle(): String =
    if (volume.isNullOrBlank()) title else "$volume · $title"

private val TOC_TOKEN_REGEX = Regex(
    pattern = """<div\s+class=["']mulu["'][^>]*>(.*?)</div>|<a\s+href=["']/c/(\d+)/["'][^>]*>\s*<li[^>]*>(.*?)</li>\s*</a>""",
    options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)

private val CHAPTER_BODY_REGEX = Regex(
    pattern = """<div\s+style=["'][^"']*text-indent:\s*2em;?[^"']*["'][^>]*>(.*?)</div>""",
    options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)

private fun String.htmlToPlainParagraphs(): String =
    replace(Regex("""(?i)<\s*p\s*>"""), "\n")
        .replace(Regex("""(?i)<\s*/\s*p\s*>"""), "\n")
        .replace(Regex("""(?i)<\s*br\s*/?\s*>"""), "\n")
        .stripHtml()
        .lines()
        .map { it.normalizeSpaces() }
        .filter { it.isNotBlank() }
        .joinToString("\n\n")

private fun String.stripHtml(): String =
    replace(Regex("<[^>]+>"), "")
        .decodeHtmlEntities()

private fun String.decodeHtmlEntities(): String =
    replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace(NUMERIC_ENTITY_REGEX) { match ->
            val token = match.groupValues[1]
            token.toIntOrNull()?.toChar()?.toString().orEmpty()
        }
        .replace(HEX_ENTITY_REGEX) { match ->
            val token = match.groupValues[1]
            token.toIntOrNull(radix = 16)?.toChar()?.toString().orEmpty()
        }

private fun String.normalizeSpaces(): String =
    replace(Regex("""\s+"""), " ").trim()

private val NUMERIC_ENTITY_REGEX = Regex("""&#(\d+);""")
private val HEX_ENTITY_REGEX = Regex("""&#x([0-9a-fA-F]+);""")
