package app.reader.data.source.remote

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class GutendexApiTest {
    @Test
    fun downloadPlainTextByRangesKeepsPartialContentPath() = runTest {
        val body = buildString {
            repeat(70 * 1024) { index ->
                append('a' + (index % 26))
            }
        }.encodeToByteArray()
        val seenRanges = mutableListOf<String?>()
        val client = HttpClient(
            MockEngine { request ->
                when (request.method) {
                    HttpMethod.Head -> headResponse(body)
                    else -> {
                        val range = request.headers[HttpHeaders.Range]
                        seenRanges += range
                        val chunk = body.sliceByRangeHeader(range)
                        respondBytes(
                            bytes = chunk,
                            status = HttpStatusCode.PartialContent,
                            contentLength = chunk.size,
                        )
                    }
                }
            },
        )

        val result = GutendexApi(client).downloadPlainText(GUTENBERG_TEXT_URL)

        assertContentEquals(body, result)
        assertEquals(
            listOf<String?>("bytes=0-65535", "bytes=65536-${body.lastIndex}"),
            seenRanges,
        )
    }

    @Test
    fun downloadPlainTextByRangesAcceptsFullBodyWhenServerIgnoresRange() = runTest {
        val body = "Project Gutenberg server returned full body".encodeToByteArray()
        val seenRanges = mutableListOf<String?>()
        val client = HttpClient(
            MockEngine { request ->
                when (request.method) {
                    HttpMethod.Head -> headResponse(body)
                    else -> {
                        seenRanges += request.headers[HttpHeaders.Range]
                        respondBytes(
                            bytes = body,
                            status = HttpStatusCode.OK,
                            contentLength = body.size,
                        )
                    }
                }
            },
        )

        val result = GutendexApi(client).downloadPlainText(GUTENBERG_TEXT_URL)

        assertContentEquals(body, result)
        assertEquals(listOf<String?>("bytes=0-${body.lastIndex}"), seenRanges)
    }

    @Test
    fun downloadPlainTextByRangesRejectsIncompleteFullBodyFallback() = runTest {
        val body = "Project Gutenberg expected body".encodeToByteArray()
        val incompleteBody = "Project Gutenberg".encodeToByteArray()
        val client = HttpClient(
            MockEngine { request ->
                when (request.method) {
                    HttpMethod.Head -> headResponse(body)
                    else -> respondBytes(
                        bytes = incompleteBody,
                        status = HttpStatusCode.OK,
                        contentLength = incompleteBody.size,
                    )
                }
            },
        )

        val error = assertFailsWith<IllegalStateException> {
            GutendexApi(client).downloadPlainText(GUTENBERG_TEXT_URL)
        }

        assertTrue(error.message.orEmpty().contains("服务器没有返回完整正文"))
    }
}

private const val GUTENBERG_TEXT_URL = "https://www.gutenberg.org/cache/epub/1/pg1.txt"

private fun MockRequestHandleScope.headResponse(body: ByteArray) = respondBytes(
    bytes = ByteArray(0),
    status = HttpStatusCode.OK,
    contentLength = body.size,
)

private fun MockRequestHandleScope.respondBytes(
    bytes: ByteArray,
    status: HttpStatusCode,
    contentLength: Int,
) = respond(
    content = ByteReadChannel(bytes),
    status = status,
    headers = plainTextHeaders(contentLength),
)

private fun plainTextHeaders(contentLength: Int): Headers = Headers.build {
    append(HttpHeaders.ContentLength, contentLength.toString())
    append(HttpHeaders.ContentType, "text/plain; charset=utf-8")
}

private fun ByteArray.sliceByRangeHeader(range: String?): ByteArray {
    val parts = requireNotNull(range)
        .removePrefix("bytes=")
        .split("-")
    val start = parts[0].toInt()
    val endInclusive = parts[1].toInt()
    return copyOfRange(start, endInclusive + 1)
}
