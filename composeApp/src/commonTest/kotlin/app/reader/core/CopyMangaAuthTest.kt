package app.reader.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CopyMangaAuthTest {
    @Test
    fun extractsTokenFromLocalStorageUserJson() {
        val payload = """{"token":"abc123"}"""

        assertEquals("abc123", extractCopyMangaTokenFromAuthPayload(payload))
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
    fun rejectsMissingOrBlankTokenPayload() {
        assertNull(extractCopyMangaTokenFromAuthPayload(null))
        assertNull(extractCopyMangaTokenFromAuthPayload(""))
        assertNull(extractCopyMangaTokenFromAuthPayload("null"))
        assertNull(extractCopyMangaTokenFromAuthPayload("{}"))
        assertNull(extractCopyMangaTokenFromAuthPayload("""{"token":""}"""))
    }
}
