package app.reader.data.source.remote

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
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class BaoziManhuaSourceTest {
    @Test
    fun catalogParsesAmpComicList() = runTest {
        val source = BaoziManhuaSource(mockBaoziClient())

        val page = source.loadPage("", null)

        assertEquals("2", page.nextToken)
        assertEquals(1, page.books.size)
        val book = page.books.first()
        assertEquals("baozimanhuaplus", book.sourceId)
        assertEquals("baozi-100", book.id)
        assertEquals("包子测试", book.title)
        assertEquals("作者B", book.author)
        assertEquals("https://static-tw.baozimh.com/cover/cover.jpg", (book.cover as CoverRef.Remote).url)
    }

    @Test
    fun fetchContentParsesDetailChaptersInReadingOrder() = runTest {
        val source = BaoziManhuaSource(mockBaoziClient())

        val content = source.fetchContent(baoziBook())

        assertTrue(content is SourceContent.RemoteMangaSnapshot)
        assertEquals("包子测试", content.title)
        assertEquals(3, content.chapters.size)
        assertEquals("/comic/chapter/baozi-100/1_1.html", content.chapters[0].id)
        assertEquals("第 1 话", content.chapters[0].title)
        assertEquals("/comic/chapter/baozi-100/1_2.html", content.chapters[1].id)
        assertEquals("第 2 话", content.chapters[1].title)
        assertEquals("/comic/chapter/baozi-100/2_1.html", content.chapters[2].id)
        assertEquals("第二卷 第 1 话", content.chapters[2].title)
    }

    @Test
    fun searchParsesHtmlCards() = runTest {
        val source = BaoziManhuaSource(mockBaoziClient())

        val books = source.search("包子")

        assertEquals(1, books.size)
        assertEquals("baozi-100", books[0].id)
        assertEquals("包子测试", books[0].title)
        assertEquals("https://static-tw.baozimh.com/cover/cover.jpg", (books[0].cover as CoverRef.Remote).url)
    }

    @Test
    fun catalogReportsHttpRejectionInsteadOfEmptyResults() = runTest {
        val client = HttpClient(MockEngine {
            respond(
                content = """{"error":"challenge_required","challenge_url":"/verify"}""",
                status = HttpStatusCode.Forbidden,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        })
        val source = BaoziManhuaSource(client)

        val error = assertFailsWith<IllegalStateException> { source.catalog() }

        assertTrue(error.message.orEmpty().contains("HTTP 403"))
    }

    @Test
    fun loadRemoteMangaPagesRestoresLegacyUrlAndFollowsPagination() = runTest {
        val source = BaoziManhuaSource(mockBaoziClient())

        val pages = source.loadRemoteMangaPages(
            sourceBookId = "baozi-100",
            sourceChapterId = "https://www.baozimh.com/comic/chapter/baozi-100/1_1.html",
        )

        assertEquals(3, pages.size)
        assertEquals("https://img.example.test/baozi-three.jpg", pages.last().request.url)
        assertEquals("page_0001.jpg", pages[0].fileName)
        assertEquals("https://img.example.test/baozi-one.jpg", pages[0].request.url)
        assertEquals("https://tw.webmota.com/", pages[0].request.headers[HttpHeaders.Referrer])
    }

    @Test
    fun loadRemoteMangaPagesFallsBackToAppBypassImages() = runTest {
        val requestedPaths = mutableListOf<String>()
        val source = BaoziManhuaSource(
            mockBaoziClient { path ->
                requestedPaths += path
            },
        )

        val pages = source.loadRemoteMangaPages(
            sourceBookId = "baozi-100",
            sourceChapterId = "/comic/chapter/baozi-100/1_2.html",
        )

        assertEquals(1, pages.size)
        assertEquals("page_0001.jpg", pages[0].fileName)
        assertTrue(requestedPaths.any { it == "/baozimhapp/comic/chapter/baozi-100/1_2.html" })
        assertEquals("https://img.example.test/baozi-three.jpg", pages[0].request.url)
        assertEquals("https://tw.webmota.com/", pages[0].request.headers[HttpHeaders.Referrer])
    }
}

private fun baoziBook(): SourceBook =
    SourceBook(
        sourceId = "baozimanhuaplus",
        id = "baozi-100",
        title = "包子测试",
        kind = SourceKind.MANGA,
    )

private fun mockBaoziClient(
    onRequest: (path: String) -> Unit = {},
): HttpClient = HttpClient(
    MockEngine { request ->
        val path = request.url.encodedPath
        if (path.startsWith("/comic/")) assertEquals("tw.webmota.com", request.url.host)
        onRequest(path)
        val content = when {
            path == "/api/bzmhq/amp_comic_list" -> BAOZI_CATALOG_JSON
            path == "/search" -> BAOZI_SEARCH_HTML
            path == "/comic/baozi-100" -> BAOZI_DETAIL_HTML
            path == "/comic/chapter/baozi-100/1_1.html" -> BAOZI_CHAPTER_ONE_HTML
            path == "/comic/chapter/baozi-100/1_1_2.html" -> BAOZI_CHAPTER_NEXT_PAGE_HTML
            path == "/comic/chapter/baozi-100/1_2.html" -> BAOZI_CHAPTER_TWO_HTML
            path == "/baozimhapp/comic/chapter/baozi-100/1_2.html" -> BAOZI_APP_CHAPTER_TWO_HTML
            path.endsWith("/baozi-one.jpg") -> "baozi-image-one"
            path.endsWith("/baozi-two.jpg") -> "baozi-image-two"
            path.endsWith("/baozi-three.jpg") -> "baozi-image-three"
            else -> error("未覆盖的测试 URL：${request.url}")
        }
        respond(
            content = content,
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, "text/html; charset=utf-8"),
        )
    },
)

private const val BAOZI_CATALOG_JSON = """
{
  "next": "2",
  "items": [
    {
      "comic_id": "baozi-100",
      "type_names": ["热血", "冒险"],
      "author": "作者B",
      "name": "包子测试",
      "topic_img": "cover.jpg",
      "region_name": "日本",
      "region": "jp"
    }
  ]
}
"""

private const val BAOZI_SEARCH_HTML = """
<html>
  <body>
    <a class="comics-card__poster" href="/comic/baozi-100" title="包子测试">
      <amp-img src="https://static-tw.baozimh.com/cover/cover.jpg"></amp-img>
    </a>
  </body>
</html>
"""

private const val BAOZI_DETAIL_HTML = """
<html>
  <body>
    <h1 class="comics-detail__title">包子测试</h1>
    <div class="comics-chapters">
      <a href="/comic/chapter/baozi-100/2_1.html">第二卷 第 1 话</a>
      <a href="/comic/chapter/baozi-100/1_2.html">第 2 话</a>
      <a href="/user/page_direct?comic_id=baozi-100&amp;section_slot=1&amp;chapter_slot=1">第 1 话</a>
      <a href="/user/operation_v2?op=set_bookmark&amp;comic_id=baozi-100&amp;chapter_slot=0">加入收藏</a>
    </div>
  </body>
</html>
"""

private const val BAOZI_CHAPTER_ONE_HTML = """
<html>
  <body>
    <amp-state id="chapter0Src">
      <script type="application/json">{"url":"https:\/\/img.example.test\/baozi-one.jpg"}</script>
    </amp-state>
    <amp-state id="chapter1Src">
      <script type="application/json">{"url":"https:\/\/img.example.test\/baozi-two.jpg"}</script>
    </amp-state>
    <div class="next_chapter">
      <a href="https://cn.webmota.com/comic/chapter/baozi-100/1_1_2.html">点击进入下一页</a>
    </div>
  </body>
</html>
"""

private const val BAOZI_CHAPTER_NEXT_PAGE_HTML = """
<amp-state id="chapter2Src">
  <script type="application/json">{"url":"https://img.example.test/baozi-three.jpg"}</script>
</amp-state>
"""

private const val BAOZI_CHAPTER_TWO_HTML = """
<html>
  <body>
    <div class="chapter-img"></div>
  </body>
</html>
"""

private const val BAOZI_APP_CHAPTER_TWO_HTML = """
<html>
  <body>
    <div class="chapter-img">
      <img class="comic-contain__item" data-src="https://img.example.test/baozi-three.jpg" />
    </div>
  </body>
</html>
"""
