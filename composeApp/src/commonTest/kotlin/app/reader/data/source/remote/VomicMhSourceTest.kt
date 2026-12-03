package app.reader.data.source.remote

import app.reader.data.repository.SourceTokenProvider
import app.reader.data.source.SourceContent
import app.reader.domain.model.CoverRef
import app.reader.domain.model.SourceBook
import app.reader.domain.model.SourceKind
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VomicMhSourceTest {
    @Test
    fun authorizationReflectsStoredToken() = runTest {
        val source = VomicMhSource(
            client = mockVomicClient(),
            tokenProvider = StaticSourceTokenProvider(token = ""),
        )

        assertFalse(source.isAuthorized())
        assertEquals("vomic漫+ 需要登录授权，请在设置页登录后再导入或阅读。", source.authorizationRequiredMessage)
    }

    @Test
    fun catalogParsesComicsAndKeepsNextPage() = runTest {
        val source = VomicMhSource(
            client = mockVomicClient(),
            tokenProvider = StaticSourceTokenProvider(token = "reader-token"),
        )

        val page = source.loadPage("", null)

        assertEquals("2", page.nextToken)
        assertEquals(11, page.books.size)
        val book = page.books.first()
        assertEquals("vomicmh", book.sourceId)
        assertEquals("100", book.id)
        assertEquals("测试漫画", book.title)
        assertEquals("作者A", book.author)
        assertEquals("https://img.example.test/cover.jpg", (book.cover as CoverRef.Remote).url)
    }

    @Test
    fun fetchContentRequiresBearerTokenAndBuildsSnapshot() = runTest {
        val requestedAuthHeaders = mutableListOf<String?>()
        val source = VomicMhSource(
            client = mockVomicClient { path, authorization ->
                if (path == "/pics/c/getCartoonInfoV1") {
                    requestedAuthHeaders += authorization
                }
            },
            tokenProvider = StaticSourceTokenProvider(token = "Bearer reader-token"),
        )

        val content = source.fetchContent(vomicBook())

        assertTrue(content is SourceContent.RemoteMangaSnapshot)
        assertEquals("测试漫画", content.title)
        assertEquals(2, content.chapters.size)
        assertEquals("301", content.chapters[0].id)
        assertEquals("正篇 · 第一话", content.chapters[0].title)
        assertEquals("101", content.chapters[1].id)
        assertEquals("正篇 · 第三话", content.chapters[1].title)
        assertEquals(listOf<String?>("Bearer reader-token"), requestedAuthHeaders)
    }

    @Test
    fun loadRemoteMangaPagesLoadsRequestedChapterImages() = runTest {
        val source = VomicMhSource(
            client = mockVomicClient(),
            tokenProvider = StaticSourceTokenProvider(token = "reader-token"),
        )

        val pages = source.loadRemoteMangaPages(sourceBookId = "100", sourceChapterId = "301")

        assertEquals(2, pages.size)
        assertEquals("page_0001.jpg", pages[0].fileName)
        assertEquals("https://img.example.test/vomic-one.jpg", pages[0].request.url)
        assertEquals("https://vomicmh.com/", pages[0].request.headers[HttpHeaders.Referrer])
    }
}

private class StaticSourceTokenProvider(private val token: String) : SourceTokenProvider {
    override suspend fun currentToken(sourceId: String): String = token
}

private fun vomicBook(): SourceBook =
    SourceBook(
        sourceId = "vomicmh",
        id = "100",
        title = "测试漫画",
        kind = SourceKind.MANGA,
    )

private fun mockVomicClient(
    onRequest: (path: String, authorization: String?) -> Unit = { _, _ -> },
): HttpClient = HttpClient(
    MockEngine { request ->
        val path = request.url.encodedPath
        if (path.startsWith("/pics/")) {
            assertEquals("https", request.url.protocol.name)
            assertEquals("api.vomicmh.com", request.url.host)
        }
        onRequest(path, request.headers[HttpHeaders.Authorization])
        val content = when {
            path == "/pics/c/getCartoonList" -> VOMIC_CATALOG_JSON
            path == "/pics/c/getCartoonInfoV1" -> VOMIC_DETAIL_JSON
            path == "/pics/c/getChapterInfo" -> VOMIC_CONTENT_JSON
            path.endsWith("/vomic-one.jpg") -> "vomic-image-one"
            path.endsWith("/vomic-two.jpg") -> "vomic-image-two"
            else -> error("未覆盖的测试 URL：${request.url}")
        }
        respond(
            content = content,
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, "application/json; charset=utf-8"),
        )
    },
)

private const val VOMIC_CATALOG_JSON = """
{
  "code": 200,
  "data": [
    {
      "id": 100,
      "name": "测试漫画",
      "cover": "https://img.example.test/cover.jpg",
      "tags": "热血 冒险",
      "intro": "简介",
      "author": "作者A",
      "process": "连载中"
    },
    {
      "id": 101,
      "name": "",
      "cover": "",
      "tags": "",
      "intro": "",
      "author": "",
      "process": ""
    },
    {
      "id": 102,
      "name": "第二本",
      "cover": "",
      "tags": "",
      "intro": "",
      "author": "",
      "process": ""
    },
    {
      "id": 103,
      "name": "第三本",
      "cover": "",
      "tags": "",
      "intro": "",
      "author": "",
      "process": ""
    },
    {
      "id": 104,
      "name": "第四本",
      "cover": "",
      "tags": "",
      "intro": "",
      "author": "",
      "process": ""
    },
    {
      "id": 105,
      "name": "第五本",
      "cover": "",
      "tags": "",
      "intro": "",
      "author": "",
      "process": ""
    },
    {
      "id": 106,
      "name": "第六本",
      "cover": "",
      "tags": "",
      "intro": "",
      "author": "",
      "process": ""
    },
    {
      "id": 107,
      "name": "第七本",
      "cover": "",
      "tags": "",
      "intro": "",
      "author": "",
      "process": ""
    },
    {
      "id": 108,
      "name": "第八本",
      "cover": "",
      "tags": "",
      "intro": "",
      "author": "",
      "process": ""
    },
    {
      "id": 109,
      "name": "第九本",
      "cover": "",
      "tags": "",
      "intro": "",
      "author": "",
      "process": ""
    },
    {
      "id": 110,
      "name": "第十本",
      "cover": "",
      "tags": "",
      "intro": "",
      "author": "",
      "process": ""
    },
    {
      "id": 111,
      "name": "第十一本",
      "cover": "",
      "tags": "",
      "intro": "",
      "author": "",
      "process": ""
    }
  ]
}
"""

private const val VOMIC_DETAIL_JSON = """
{
  "code": 200,
  "data": {
    "id": 100,
    "name": "测试漫画",
    "cover": "https://img.example.test/cover.jpg",
    "intro": "简介",
    "author": "作者A",
    "process": "连载中",
    "tags": "热血",
    "chapter_list": [
      {
        "values": [
          {
            "id": 101,
            "name": "第三话",
            "car_id": 100,
            "group_name": "正篇"
          },
          {
            "id": 301,
            "name": "第一话",
            "car_id": 100,
            "group_name": "正篇"
          }
        ]
      }
    ]
  }
}
"""

private const val VOMIC_CONTENT_JSON = """
{
  "code": 200,
  "data": {
    "id": 301,
    "car_id": 100,
    "img_list": [
      { "url": "https://img.example.test/vomic-one.jpg" },
      { "url": "https://img.example.test/vomic-two.jpg" }
    ]
  }
}
"""
