package app.reader.data.source.remote

import app.reader.data.source.SourceContent
import app.reader.domain.model.CoverRef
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

class SfacgSourceTest {
    @Test
    fun searchParsesSfacgMobileApiResults() = runTest {
        val source = SfacgSource(mockClient())

        val books = source.search("魔女")

        assertEquals(1, books.size)
        assertEquals("sfacg", books[0].sourceId)
        assertEquals("292551", books[0].id)
        assertEquals("在充满怪谈的世界里成为魔女", books[0].title)
        assertEquals("吃土的书语", books[0].author)
        assertEquals("https://m.sfacg.com/b/292551/", books[0].sourceUrl)
        assertEquals(
            "https://rs.sfacg.com/web/novel/images/NovelCover/Big/2025/12/demo.jpg",
            (books[0].cover as CoverRef.Remote).url,
        )
        assertTrue(books[0].summary.orEmpty().contains("导入公开免费章节"))
    }

    @Test
    fun fetchContentImportsPublicChaptersAndSkipsLockedChapters() = runTest {
        val source = SfacgSource(mockClient())
        val book = source.search("魔女").first()

        val content = source.fetchContent(book)

        assertTrue(content is SourceContent.ChapteredNovel)
        val novel = content
        assertEquals("在充满怪谈的世界里成为魔女", novel.title)
        assertEquals(3, novel.chapters.size)
        assertEquals("作品相关 · 作品相关", novel.chapters[0].title)
        assertEquals("第一卷 · 第一章 病人", novel.chapters[1].title)
        assertEquals("第一章第一段\n\n第一章第二段&后续", novel.chapters[1].body)
        assertEquals("第一卷 · 第二章 兔先生", novel.chapters[2].title)
        assertFalse(novel.chapters.any { it.title.contains("锁章标题") })
        assertFalse(novel.chapters.any { it.body.contains("锁章正文") })
    }
}

private fun mockClient(): HttpClient = HttpClient(
    MockEngine { request ->
        val path = request.url.encodedPath
        val content = when {
            path.endsWith("/API/HTML5.ashx") -> SFACG_SEARCH_JSON
            path == "/i/292551/" -> SFACG_TOC_HTML
            path == "/c/1000/" -> SFACG_EXTRA_CHAPTER_HTML
            path == "/c/1001/" -> SFACG_CHAPTER_ONE_HTML
            path == "/c/1003/" -> SFACG_CHAPTER_TWO_HTML
            path == "/c/1002/" -> error("测试不应该请求锁章正文")
            else -> error("未覆盖的测试 URL：${request.url}")
        }
        respond(
            content = content,
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, "text/html; charset=utf-8"),
        )
    },
)

private const val SFACG_SEARCH_JSON = """
{
  "Status": 200,
  "Novels": [
    {
      "NovelName": "在充满怪谈的世界里成为魔女",
      "AuthorName": "吃土的书语",
      "TypeName": "魔幻",
      "Point": 9.2,
      "NovelCover": "2025/12/demo.jpg",
      "NovelID": 292551
    }
  ]
}
"""

private const val SFACG_TOC_HTML = """
<div class="mulu">作品相关</div>
<div class="Content_Frame">
  <ul class="mulu_list">
    <a href="/c/1000/"><li>作品相关</li></a>
  </ul>
</div>
<div class="mulu">第一卷</div>
<div class="Content_Frame">
  <ul class="mulu_list">
    <a href="/c/1001/"><li>第一章 病人</li></a>
    <a href="/c/1002/"><li><span>锁章标题</span><span class="icon-lock2"></span></li></a>
    <a href="/c/1003/"><li>第二章 兔先生</li></a>
  </ul>
</div>
"""

private const val SFACG_CHAPTER_ONE_HTML = """
<div class="yuedu Content_Frame">
  <div style="text-indent: 2em;">
    第一章第一段<p>第一章第二段&amp;后续</p><br>
  </div>
</div>
"""

private const val SFACG_EXTRA_CHAPTER_HTML = """
<div class="yuedu Content_Frame">
  <div style="text-indent: 2em;">
    <p>公开作品相关</p>
  </div>
</div>
"""

private const val SFACG_CHAPTER_TWO_HTML = """
<div class="yuedu Content_Frame">
  <div style="text-indent: 2em;">
    <p>第二章正文</p>
  </div>
</div>
"""
