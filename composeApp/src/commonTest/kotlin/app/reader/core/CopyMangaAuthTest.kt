package app.reader.core

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CopyMangaAuthTest {
    @Test
    fun usesCopy5000AsPrimaryAuthEntryWithFallbacks() {
        assertEquals("https://www.copy5000.com/h5", COPY_MANGA_AUTH_URL)
        assertContentEquals(
            listOf(
                "https://www.copy5000.com/h5",
                "https://www.copy3000.com/h5",
                "https://www.2025copy.com/h5",
                "https://www.2026copy.com/h5",
                "https://www.copy20.com/h5",
                "https://www.mangacopy.com/h5",
            ),
            COPY_MANGA_AUTH_URLS,
        )
    }

    @Test
    fun extractsHostFromAuthUrl() {
        assertEquals("www.copy5000.com", copyMangaAuthHost("https://www.copy5000.com/h5"))
        assertEquals("www.copy20.com", copyMangaAuthHost("https://www.copy20.com"))
    }

    @Test
    fun extractsTokenFromLocalStorageUserJson() {
        val payload = """{"token":"abc123"}"""

        assertEquals("abc123", extractCopyMangaTokenFromAuthPayload(payload))
    }

    @Test
    fun extractsTokenFromAuthorizationJson() {
        val payload = """{"authorization":"Token auth-token"}"""

        assertEquals("auth-token", extractCopyMangaTokenFromAuthPayload(payload))
    }

    @Test
    fun extractsTokenFromWebViewQuotedJson() {
        val payload = """"{\"token\":\"quoted-token\"}""""

        assertEquals("quoted-token", extractCopyMangaTokenFromAuthPayload(payload))
    }

    @Test
    fun trimsAuthorizationPrefixAndDirectTokenValue() {
        assertEquals("abc123", extractCopyMangaTokenFromAuthPayload("Token abc123"))
        assertEquals("abc123", extractCopyMangaTokenFromAuthPayload(" abc123 "))
    }

    @Test
    fun extractsTokenFromCookieHeader() {
        val cookies = "theme=dark; token=Token cookie-token; locale=zh-CN"

        assertEquals("cookie-token", extractCopyMangaTokenFromCookieHeader(cookies))
    }

    @Test
    fun extractsTokenFromAuthorizationHeader() {
        assertEquals("header-token", extractCopyMangaTokenFromAuthorizationHeader("Token header-token"))
        assertNull(extractCopyMangaTokenFromAuthorizationHeader("Bearer header-token"))
        assertNull(extractCopyMangaTokenFromAuthorizationHeader(null))
    }

    @Test
    fun rejectsCookieHeaderWithoutToken() {
        assertNull(extractCopyMangaTokenFromCookieHeader(null))
        assertNull(extractCopyMangaTokenFromCookieHeader(""))
        assertNull(extractCopyMangaTokenFromCookieHeader("theme=dark; locale=zh-CN"))
    }

    @Test
    fun rejectsMissingOrBlankTokenPayload() {
        assertNull(extractCopyMangaTokenFromAuthPayload(null))
        assertNull(extractCopyMangaTokenFromAuthPayload(""))
        assertNull(extractCopyMangaTokenFromAuthPayload("null"))
        assertNull(extractCopyMangaTokenFromAuthPayload("{}"))
        assertNull(extractCopyMangaTokenFromAuthPayload("""{"token":""}"""))
    }
}
