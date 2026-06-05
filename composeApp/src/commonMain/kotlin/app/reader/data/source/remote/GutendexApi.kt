package app.reader.data.source.remote

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.encodeURLQueryComponent
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

private const val GUTENDEX_BOOKS = "https://gutendex.com/books"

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
            "$GUTENDEX_BOOKS?search=${query.encodeURLQueryComponent()}"
        }
        return client.get(url).body()
    }

    /** 按 next 游标取下一页（Gutendex 返回的是完整 URL）。 */
    suspend fun page(url: String): GutendexPage = client.get(url).body()

    /** 按 id 取单本，导入时用以拿到 formats 下载链接。 */
    suspend fun book(id: String): GutendexBook = client.get("$GUTENDEX_BOOKS/$id").body()

    /** 下载任意 URL 的原始字节（正文 .txt），不经内容协商。 */
    suspend fun download(url: String): ByteArray = client.get(url).bodyAsBytes()
}
