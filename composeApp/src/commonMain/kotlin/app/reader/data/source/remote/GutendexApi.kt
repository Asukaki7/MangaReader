package app.reader.data.source.remote

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.head
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.encodeURLQueryComponent
import io.ktor.http.HttpHeaders
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

private const val GUTENDEX_BOOKS = "https://gutendex.com/books/"
private const val MAX_TEXT_DOWNLOAD_REDIRECTS = 5
private const val GUTENBERG_RANGE_CHUNK_BYTES = 64 * 1024
private const val HTTP_OK = 200
private const val HTTP_PARTIAL_CONTENT = 206

@Serializable
data class GutendexPage(
    val count: Int = 0,
    val next: String? = null,
    val previous: String? = null,
    val results: List<GutendexBook> = emptyList(),
)

@Serializable
data class GutendexBook(
    val id: Int,
    val title: String = "",
    val authors: List<GutendexAuthor> = emptyList(),
    val subjects: List<String> = emptyList(),
    val languages: List<String> = emptyList(),
    @SerialName("download_count") val downloadCount: Int = 0,
    val formats: Map<String, String> = emptyMap(),
)

@Serializable
data class GutendexAuthor(
    val name: String = "",
)

/**
 * Gutendex（Project Gutenberg 的 JSON API）网络访问层。
 *
 * 仅做请求与反序列化，不含业务逻辑；公有领域内容，无需鉴权。
 */
class GutendexApi(
    private val client: HttpClient,
) {
    /** 首页/搜索：[query] 为空则取默认目录（按下载量排序）。 */
    suspend fun books(query: String): GutendexPage {
        val url = if (query.isBlank()) {
            GUTENDEX_BOOKS
        } else {
            "${GUTENDEX_BOOKS}?search=${query.encodeURLQueryComponent()}"
        }
        return client.get(url).body()
    }

    /** 按 next 游标取下一页（Gutendex 返回的是完整 URL）。 */
    suspend fun page(url: String): GutendexPage = client.get(url).body()

    /** 按 id 取单本，导入时用以拿到 formats 下载链接。 */
    suspend fun book(id: String): GutendexBook = client.get("$GUTENDEX_BOOKS$id/").body()

    /**
     * 下载纯文本正文，并在导入前阻断重定向页 / HTML 错误页。
     *
     * Gutenberg 的文本链接偶尔会先返回 30x 或错误页；如果不先校验，下游 TXT importer 会把
     * `302 Found` 这类响应当成小说正文写入书架。
     */
    suspend fun downloadPlainText(url: String): ByteArray {
        var currentUrl = url
        repeat(MAX_TEXT_DOWNLOAD_REDIRECTS) {
            val response = client.head(currentUrl)
            val status = response.status.value
            if (status in 300..399) {
                val location = response.headers[HttpHeaders.Location]
                    ?: error("古登堡下载地址返回 HTTP $status，但没有 Location")
                currentUrl = resolveRedirectUrl(currentUrl, location).forceHttps()
                return@repeat
            }
            if (status !in 200..299) {
                error("古登堡下载失败：HTTP $status")
            }

            val contentLength = response.headers[HttpHeaders.ContentLength]?.toLongOrNull()
            val contentType = response.headers[HttpHeaders.ContentType]
            val bytes = if (currentUrl.isGutenbergUrl() && contentLength != null && contentLength > 0) {
                // iOS URLSession 对 Gutenberg 的大文本整包 GET 会稳定 -1005 断连；Range 小块下载可稳定完成。
                downloadPlainTextByRanges(currentUrl, contentLength)
            } else {
                client.get(currentUrl).bodyAsBytes()
            }
            validatePlainTextDownload(
                bytes = bytes,
                contentType = contentType,
            )
            return bytes
        }
        error("古登堡下载重定向次数过多")
    }

    private suspend fun downloadPlainTextByRanges(url: String, contentLength: Long): ByteArray {
        if (contentLength > Int.MAX_VALUE) {
            error("古登堡文本过大，暂不支持导入")
        }

        val result = ByteArray(contentLength.toInt())
        var offset = 0
        while (offset < result.size) {
            val end = minOf(offset + GUTENBERG_RANGE_CHUNK_BYTES - 1, result.lastIndex)
            val response = client.get(url) {
                header(HttpHeaders.Range, "bytes=$offset-$end")
                header(HttpHeaders.AcceptEncoding, "identity")
            }
            val status = response.status.value
            if (status == HTTP_OK && offset == 0) {
                val bytes = response.bodyAsBytes()
                // 有些 Gutenberg 镜像会忽略 Range，首个请求直接返回整包正文；长度对齐时安全接纳。
                if (bytes.size == result.size) {
                    return bytes
                }
                error("古登堡下载失败：服务器没有返回完整正文，请稍后重试或换一本书")
            }
            if (status != HTTP_PARTIAL_CONTENT) {
                error("古登堡下载失败：服务器分片响应异常（HTTP $status），请稍后重试或换一本书")
            }

            val chunk = response.bodyAsBytes()
            val expectedSize = end - offset + 1
            if (chunk.size != expectedSize) {
                error("古登堡分片下载不完整：期望 $expectedSize 字节，实际 ${chunk.size} 字节")
            }
            chunk.copyInto(result, destinationOffset = offset)
            offset += chunk.size
        }
        return result
    }
}

private fun validatePlainTextDownload(bytes: ByteArray, contentType: String?) {
    if (bytes.isEmpty()) {
        error("古登堡下载内容为空")
    }

    val probe = bytes.copyOfRange(0, minOf(bytes.size, 1024))
        .decodeToString()
        .trimStart()
    val lowerProbe = probe.lowercase()
    val normalizedContentType = contentType.orEmpty().lowercase()
    val looksLikeRedirectText = REDIRECT_TEXT_REGEX.containsMatchIn(probe)
    val looksLikeHtml = lowerProbe.startsWith("<!doctype html") ||
        lowerProbe.startsWith("<html") ||
        lowerProbe.contains("<title>302") ||
        lowerProbe.contains("<title>301")

    if (looksLikeRedirectText || looksLikeHtml) {
        error("古登堡下载地址没有返回纯文本正文，请稍后重试或换一本书")
    }
    if (
        normalizedContentType.isNotBlank() &&
        !normalizedContentType.startsWith("text/plain") &&
        !normalizedContentType.startsWith("application/octet-stream")
    ) {
        error("古登堡下载地址返回了 ${contentType?.substringBefore(';') ?: "未知类型"}，不是纯文本正文")
    }
}

private val REDIRECT_TEXT_REGEX = Regex("""^30[1278]\b""")

private fun resolveRedirectUrl(baseUrl: String, location: String): String = when {
    location.startsWith("http://") || location.startsWith("https://") -> location
    location.startsWith("//") -> baseUrl.substringBefore("://", missingDelimiterValue = "https") + ":$location"
    location.startsWith("/") -> baseUrl.origin() + location
    else -> baseUrl.substringBeforeLast('/', missingDelimiterValue = baseUrl) + "/" + location
}

private fun String.forceHttps(): String =
    if (startsWith("http://")) "https://" + removePrefix("http://") else this

private fun String.isGutenbergUrl(): Boolean =
    startsWith("https://www.gutenberg.org/") || startsWith("https://gutenberg.org/")

private fun String.origin(): String {
    val schemeEnd = indexOf("://")
    if (schemeEnd < 0) return ""
    val pathStart = indexOf('/', startIndex = schemeEnd + 3)
    return if (pathStart < 0) this else substring(0, pathStart)
}
