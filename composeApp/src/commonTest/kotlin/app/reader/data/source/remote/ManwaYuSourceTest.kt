package app.reader.data.source.remote

import app.reader.data.source.SourceContent
import app.reader.domain.model.CoverRef
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ManwaYuSourceTest {
    @Test
    fun catalogParsesPopularComicsAndKeepsNextPage() = runTest {
        val source = ManwaYuSource(mockManwaClient())

        val page = source.loadPage("", null)

        assertEquals("2", page.nextToken)
        assertEquals(1, page.books.size)
        val book = page.books.first()
        assertEquals("manwayu", book.sourceId)
        assertEquals("699", book.id)
        assertEquals("错撩", book.title)
        assertEquals("绿绿绿酱", book.author)
        assertEquals("https://manwauu.cc/comic/699", book.sourceUrl)
        assertEquals("https://example.test/cover.jpg", (book.cover as CoverRef.Remote).url)
        assertTrue(book.summary.orEmpty().contains("在线漫画源"))
    }

    @Test
    fun fetchContentBuildsRemoteMangaSnapshotAndSkipsVipChapters() = runTest {
        val requestedPaths = mutableListOf<String>()
        val source = ManwaYuSource(mockManwaClient(onRequest = { requestedPaths += it }))
        val book = source.search("一人之下").first()

        val content = source.fetchContent(book)

        assertTrue(content is SourceContent.RemoteMangaSnapshot)
        assertEquals("一人之下", content.title)
        assertEquals(1, content.chapters.size)
        assertEquals("95277", content.chapters[0].id)
        assertEquals("1.姐姐1", content.chapters[0].title)
        assertEquals(2, content.chapters[0].pageCountHint)
        assertTrue(requestedPaths.none { it.startsWith("/api/comic/image/") })
    }

    @Test
    fun loadRemoteMangaPagesBuildsImageRequestsWithoutDownloadingBytes() = runTest {
        val source = ManwaYuSource(mockManwaClient())

        val pages = source.loadRemoteMangaPages(sourceBookId = "1728", sourceChapterId = "95277")

        assertEquals(2, pages.size)
        assertEquals("page_0001.jpg", pages[0].fileName)
        assertEquals("https://img.example.test/one.jpg", pages[0].request.url)
        assertEquals("https://manwauu.cc/comic/1728", pages[0].request.headers[HttpHeaders.Referrer])
    }
}

private fun mockManwaClient(onRequest: (String) -> Unit = {}): HttpClient = HttpClient(
    MockEngine { request ->
        val path = request.url.encodedPath
        if (path.startsWith("/api/")) assertEquals("manwauu.cc", request.url.host)
        onRequest(path)
        val content = when {
            request.method == HttpMethod.Post && path == "/api/cate" -> MANWA_CATEGORY_JSON
            path == "/api/search" -> MANWA_SEARCH_JSON
            path == "/api/comic/1728/" -> MANWA_DETAIL_JSON
            path == "/api/comic/1728/chapters" -> MANWA_CHAPTERS_JSON
            path == "/api/comic/image/95277" -> MANWA_IMAGES_JSON
            path.endsWith("/one.jpg") -> "image-one"
            path.endsWith("/two.jpg") -> "image-two"
            else -> error("未覆盖的测试 URL：${request.url}")
        }
        respond(
            content = content,
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, "application/json; charset=utf-8"),
        )
    },
)

private const val MANWA_CATEGORY_JSON = """
{
  "code": 200,
  "msg": "Success",
  "data": {
    "total": 40,
    "list": [
      {
        "title": "错撩",
        "pic": "https://example.test/cover.jpg",
        "author": "绿绿绿酱",
        "intro": "财经美女记者郑书意的故事",
        "tags": "恋爱",
        "status": 1,
        "url": "/comic/699"
      }
    ]
  }
}
"""

private const val MANWA_SEARCH_JSON = """
{
  "code": 200,
  "msg": "success",
  "data": {
    "total": 1,
    "list": [
      {
        "id": 1728,
        "title": "一人之下",
        "author": "米二",
        "cover": "https://example.test/yirenzhixia.jpg",
        "description": "异人之旅",
        "tags": "玄幻,格斗",
        "status": 1,
        "url": "/comic/1728"
      }
    ]
  }
}
"""

private const val MANWA_DETAIL_JSON = """
{
  "code": 200,
  "msg": "success",
  "data": {
    "id": 1728,
    "title": "一人之下",
    "cover": "https://example.test/yirenzhixia.jpg",
    "author": "米二",
    "tags": "玄幻,格斗",
    "intro": "异人之旅"
  }
}
"""

private const val MANWA_CHAPTERS_JSON = """
{
  "code": 200,
  "msg": "获取成功",
  "data": {
    "list": [
      {
        "id": 95277,
        "title": "1.姐姐1",
        "comicId": 1728,
        "isVip": false,
        "coin": 0,
        "sortId": 1.0,
        "picCount": 2
      },
      {
        "id": 95278,
        "title": "VIP章",
        "comicId": 1728,
        "isVip": true,
        "coin": 1,
        "sortId": 2.0,
        "picCount": 3
      }
    ]
  }
}
"""

private const val MANWA_IMAGES_JSON = """
{
  "code": 200,
  "msg": "success",
  "data": {
    "images": [
      { "url": "https://img.example.test/one.jpg" },
      { "url": "https://img.example.test/two.jpg" }
    ]
  }
}
"""
