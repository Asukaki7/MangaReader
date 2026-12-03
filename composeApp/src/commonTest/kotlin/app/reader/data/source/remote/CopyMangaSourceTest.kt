package app.reader.data.source.remote

import app.reader.data.repository.CopyMangaTokenProvider
import app.reader.data.source.SourceContent
import app.reader.domain.model.SourceBook
import app.reader.domain.model.SourceKind
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CopyMangaSourceTest {
    @Test
    fun fetchContentRequiresTokenBeforeNetworkRequest() = runTest {
        val source = CopyMangaSource(
            client = mockCopyMangaClient { path, _ -> error("空 token 不应请求网络：$path") },
            tokenProvider = TestTokenProvider(""),
        )

        val error = assertFailsWith<IllegalStateException> {
            source.fetchContent(copyMangaBook())
        }

        assertTrue(error.message.orEmpty().contains("请先登录拷贝漫画"))
    }

    @Test
    fun fetchLatestChapterUsesLastOffsetWithoutLoadingFullChapterList() = runTest {
        val requestedPaths = mutableListOf<String>()
        val source = CopyMangaSource(
            client = mockCopyMangaClient { path, _ -> requestedPaths += path },
            tokenProvider = TestTokenProvider("reader-token"),
        )

        val latest = source.fetchLatestChapter(
            sourceBookId = "demo",
            localLatestChapterId = "default|chapter-1",
        )

        assertEquals("default|chapter-2", latest?.id)
        assertEquals("第二话", latest?.title)
        assertEquals(
            listOf(
                "/api/v3/comic/demo/group/default/chapters",
                "/api/v3/comic/demo/group/default/chapters",
            ),
            requestedPaths,
        )
        assertTrue(requestedPaths.none { it.contains("comic2") || it.contains("chapter2") })
    }

    @Test
    fun fetchLatestChapterSkipsLegacyChapterIdWithoutGroup() = runTest {
        val source = CopyMangaSource(
            client = mockCopyMangaClient { path, _ -> error("无分组章节标识不应请求网络：$path") },
            tokenProvider = TestTokenProvider("reader-token"),
        )

        assertNull(source.fetchLatestChapter("demo", "legacy-chapter"))
    }

    @Test
    fun fetchContentBuildsSnapshotFromDefaultGroupWithoutRequestingImages() = runTest {
        val requestedPaths = mutableListOf<String>()
        val requestedAuthHeaders = mutableListOf<String?>()
        val source = CopyMangaSource(
            client = mockCopyMangaClient { path, headers ->
                requestedPaths += path
                requestedAuthHeaders += headers[HttpHeaders.Authorization]
            },
            tokenProvider = TestTokenProvider("reader-token"),
        )

        val content = source.fetchContent(copyMangaBook())

        assertTrue(content is SourceContent.RemoteMangaSnapshot)
        assertEquals("测试漫画", content.title)
        assertEquals(2, content.chapters.size)
        assertEquals("default|chapter-1", content.chapters[0].id)
        assertEquals("第一话", content.chapters[0].title)
        assertEquals(12, content.chapters[0].pageCountHint)
        assertEquals("default|chapter-2", content.chapters[1].id)
        assertTrue(requestedPaths.contains("/api/v3/comic2/demo"))
        assertTrue(requestedPaths.contains("/api/v3/comic/demo/group/default/chapters"))
        assertTrue(requestedPaths.none { it.contains("/chapter2/") })
        assertTrue(requestedAuthHeaders.filterNotNull().all { it == "Token reader-token" })
    }

    @Test
    fun copyMangaRequestsUseCurrentOfficialHeaderShape() = runTest {
        val requestedHeaders = mutableListOf<Headers>()
        val source = CopyMangaSource(
            client = mockCopyMangaClient { _, headers -> requestedHeaders += headers },
            tokenProvider = TestTokenProvider("reader-token"),
        )

        source.fetchContent(copyMangaBook())

        val headers = requestedHeaders.first()
        assertEquals("Token reader-token", headers[HttpHeaders.Authorization])
        assertEquals("https://www.copy5000.com", headers["Origin"])
        assertEquals("2025.11.21", headers["Version"])
        assertEquals("0", headers["Region"])
        assertEquals("0", headers["Webp"])
        assertEquals("1", headers["platform"])
        assertEquals("document", headers["sec-fetch-dest"])
        assertEquals("navigate", headers["sec-fetch-mode"])
        assertEquals("same-origin", headers["sec-fetch-site"])
        assertEquals("?1", headers["sec-fetch-user"])
        assertEquals("1", headers["upgrade-insecure-requests"])
        assertNull(headers["source"])
        assertNull(headers["umstring"])
    }

    @Test
    fun fetchContentFallsBackToFirstGroupWhenDefaultIsMissing() = runTest {
        val requestedPaths = mutableListOf<String>()
        val source = CopyMangaSource(
            client = mockCopyMangaClient { path, _ -> requestedPaths += path },
            tokenProvider = TestTokenProvider("reader-token"),
        )

        val content = source.fetchContent(copyMangaBook(id = "fallback"))

        assertTrue(content is SourceContent.RemoteMangaSnapshot)
        assertEquals("vol|fallback-chapter", content.chapters.single().id)
        assertTrue(requestedPaths.contains("/api/v3/comic/fallback/group/vol/chapters"))
    }

    @Test
    fun loadRemoteMangaPagesSortsByWordsAndBuildsImageRequests() = runTest {
        var imageRequests = 0
        val source = CopyMangaSource(
            client = mockCopyMangaClient { path, _ ->
                if (path.endsWith(".jpg")) imageRequests += 1
            },
            tokenProvider = TestTokenProvider("reader-token"),
        )

        val pages = source.loadRemoteMangaPages(
            sourceBookId = "demo",
            sourceChapterId = "default|chapter-1",
        )

        assertEquals(2, pages.size)
        assertEquals("chapter-1:1", pages[0].id)
        assertEquals("page_0001.jpg", pages[0].fileName)
        assertEquals(0, imageRequests)
        assertEquals("https://img.example.test/one.jpg", pages[0].request.url)
        assertEquals("https://www.copy5000.com/", pages[0].request.headers[HttpHeaders.Referrer])
        assertEquals(0, imageRequests)
    }

    @Test
    fun restrictedShowAppResponseReturnsFriendlyError() = runTest {
        val source = CopyMangaSource(
            client = mockCopyMangaClient(),
            tokenProvider = TestTokenProvider("reader-token"),
        )

        val error = assertFailsWith<IllegalStateException> {
            source.loadRemoteMangaPages(
                sourceBookId = "demo",
                sourceChapterId = "default|show-app",
            )
        }

        assertTrue(error.message.orEmpty().contains("设置页重新登录"))
    }

    @Test
    fun restrictedApiCodeReturnsFriendlyError() = runTest {
        val source = CopyMangaSource(
            client = mockCopyMangaClient(),
            tokenProvider = TestTokenProvider("reader-token"),
        )

        val error = assertFailsWith<IllegalStateException> {
            source.fetchContent(copyMangaBook(id = "restricted"))
        }

        assertTrue(error.message.orEmpty().contains("服务端返回 210"))
        assertTrue(error.message.orEmpty().contains("等待服务端限制解除"))
    }
}

private class TestTokenProvider(
    private val token: String,
) : CopyMangaTokenProvider {
    override suspend fun currentToken(): String = token
}

private fun mockCopyMangaClient(
    onRequest: (path: String, headers: Headers) -> Unit = { _, _ -> },
): HttpClient = HttpClient(
    MockEngine { request ->
        val path = request.url.encodedPath
        if (path.startsWith("/api/")) assertEquals("api.copy5000.com", request.url.host)
        onRequest(path, request.headers)
        val content = when {
            path == "/api/v3/comic/demo/group/default/chapters" &&
                request.url.parameters["limit"] == "1" -> when (request.url.parameters["offset"]) {
                    "0" -> COPY_MANGA_FIRST_CHAPTER_SLICE_JSON
                    "1" -> COPY_MANGA_LATEST_CHAPTER_SLICE_JSON
                    else -> error("未覆盖的章节 offset：${request.url}")
                }
            path == "/api/v3/comic2/demo" -> COPY_MANGA_DETAIL_JSON
            path == "/api/v3/comic/demo/group/default/chapters" -> COPY_MANGA_CHAPTERS_JSON
            path == "/api/v3/comic2/fallback" -> COPY_MANGA_FALLBACK_DETAIL_JSON
            path == "/api/v3/comic/fallback/group/vol/chapters" -> COPY_MANGA_FALLBACK_CHAPTERS_JSON
            path == "/api/v3/comic2/restricted" -> COPY_MANGA_RESTRICTED_JSON
            path == "/api/v3/comic/demo/chapter2/chapter-1" -> COPY_MANGA_PAGES_JSON
            path == "/api/v3/comic/demo/chapter2/show-app" -> COPY_MANGA_SHOW_APP_JSON
            path == "/one.jpg" -> "image-one"
            path == "/two.jpg" -> "image-two"
            else -> error("未覆盖的测试 URL：${request.url}")
        }
        respond(
            content = content,
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, "application/json; charset=utf-8"),
        )
    },
)

private fun copyMangaBook(id: String = "demo"): SourceBook = SourceBook(
    sourceId = "copymanga",
    id = id,
    title = "测试漫画",
    kind = SourceKind.MANGA,
)

private const val COPY_MANGA_DETAIL_JSON = """
{
  "code": 200,
  "message": "success",
  "results": {
    "comic": {
      "name": "测试漫画",
      "path_word": "demo",
      "cover": "https://img.example.test/cover.jpg",
      "author": [{ "name": "作者" }]
    },
    "groups": {
      "special": { "name": "番外", "path_word": "special" },
      "default": { "name": "默认", "path_word": "default" }
    }
  }
}
"""

private const val COPY_MANGA_CHAPTERS_JSON = """
{
  "code": 200,
  "message": "success",
  "results": {
    "total": 2,
    "limit": 500,
    "offset": 0,
    "list": [
      { "uuid": "chapter-2", "name": "第二话", "size": 10 },
      { "uuid": "chapter-1", "name": "第一话", "size": 12 }
    ]
  }
}
"""

private const val COPY_MANGA_FIRST_CHAPTER_SLICE_JSON = """
{
  "code": 200,
  "message": "success",
  "results": {
    "total": 2,
    "limit": 1,
    "offset": 0,
    "list": [
      { "uuid": "chapter-1", "name": "第一话", "size": 12 }
    ]
  }
}
"""

private const val COPY_MANGA_LATEST_CHAPTER_SLICE_JSON = """
{
  "code": 200,
  "message": "success",
  "results": {
    "total": 2,
    "limit": 1,
    "offset": 1,
    "list": [
      { "uuid": "chapter-2", "name": "第二话", "size": 10 }
    ]
  }
}
"""

private const val COPY_MANGA_FALLBACK_DETAIL_JSON = """
{
  "code": 200,
  "message": "success",
  "results": {
    "comic": {
      "name": "分组漫画",
      "path_word": "fallback"
    },
    "groups": {
      "tankobon": { "name": "单行本", "path_word": "vol" }
    }
  }
}
"""

private const val COPY_MANGA_FALLBACK_CHAPTERS_JSON = """
{
  "code": 200,
  "message": "success",
  "results": {
    "total": 1,
    "limit": 500,
    "offset": 0,
    "list": [
      { "uuid": "fallback-chapter", "name": "单行本第一册", "size": 8 }
    ]
  }
}
"""

private const val COPY_MANGA_PAGES_JSON = """
{
  "code": 200,
  "message": "success",
  "results": {
    "show_app": false,
    "chapter": {
      "uuid": "chapter-1",
      "contents": [
        { "url": "https://img.example.test/two.jpg" },
        { "url": "https://img.example.test/one.jpg" }
      ],
      "words": [2, 1]
    }
  }
}
"""

private const val COPY_MANGA_SHOW_APP_JSON = """
{
  "code": 200,
  "message": "success",
  "results": {
    "show_app": true,
    "chapter": {
      "uuid": "show-app",
      "contents": [],
      "words": []
    }
  }
}
"""

private const val COPY_MANGA_RESTRICTED_JSON = """
{
  "code": 210,
  "message": "请使用官方 App 阅读",
  "results": null
}
"""
