package app.reader.data.source.remote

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

class ChingWinSourceTest {
    @Test
    fun searchParsesChingWinProductCards() = runTest {
        val source = ChingWinSource(mockClient(CHING_WIN_SEARCH_HTML))

        val books = source.search("re0")

        assertFalse(source.supportsImport)
        assertEquals(2, books.size)
        assertEquals("40107239B", books[0].id)
        assertEquals("輕小說 Re:從零開始的異世界生活(39)限定版", books[0].title)
        assertEquals("https://www.ching-win.com.tw/product-detail/40107239B", books[0].sourceUrl)
        assertEquals(
            "https://www.ching-win.com.tw/upload_files/fonlego-rwd/prodpic/L_40107239B.jpg",
            (books[0].cover as CoverRef.Remote).url,
        )
        assertTrue(books[0].summary.orEmpty().contains("价格：NT$270 90折 NT$243"))
    }

    @Test
    fun searchFallsBackToOfficialBooksPageForReZeroAlias() = runTest {
        val source = ChingWinSource(mockClient("<html></html>"))

        val books = source.search("Re:0")

        assertEquals(1, books.size)
        assertEquals("rezero-official-books", books[0].id)
        assertEquals("https://re-zero.com/books/", books[0].sourceUrl)
    }
}

private fun mockClient(html: String): HttpClient = HttpClient(
    MockEngine {
        respond(
            content = html,
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, "text/html; charset=utf-8"),
        )
    },
)

private const val CHING_WIN_SEARCH_HTML = """
<div class="productBox">
    <div class="heightbox"></div>
    <div class="wrapper">
        <a class="productImg" href="/product-detail/40107239B" style="background-image: url('https://www.ching-win.com.tw//upload_files/fonlego-rwd/prodpic/L_40107239B.jpg')"></a>
        <div class="productTitle">
            <h3><a alt="" class="title" href="/product-detail/40107239B">輕小說 Re:從零開始的異世界生活(39)限定版</a></h3>
            <div class="pricebox">
                <span class="font-delete"> NT$270</span>
                <span class="font-red">90折 NT$<span class="font-big">243</span></span>
            </div>
        </div>
    </div>
</div>
<div class="productBox">
    <div class="heightbox"></div>
    <div class="wrapper">
        <a class="productImg" href="/product-detail/40107239" style="background-image: url('https://www.ching-win.com.tw//upload_files/fonlego-rwd/prodpic/L_40107239.jpg')"></a>
        <div class="productTitle">
            <h3><a alt="" class="title" href="/product-detail/40107239">輕小說 Re:從零開始的異世界生活(39)</a></h3>
            <div class="pricebox">
                <span class="font-delete"> NT$220</span>
                <span class="font-red">90折 NT$<span class="font-big">198</span></span>
            </div>
        </div>
    </div>
</div>
"""
