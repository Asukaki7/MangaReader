package app.reader.data.source

import app.reader.data.repository.CopyMangaTokenProvider
import app.reader.data.repository.SourceTokenProvider
import app.reader.data.source.remote.BaoziManhuaSource
import app.reader.data.source.remote.ChingWinSource
import app.reader.data.source.remote.CopyMangaSource
import app.reader.data.source.remote.ManwaYuSource
import app.reader.data.source.remote.VomicMhSource
import app.reader.domain.model.SourceBook
import app.reader.domain.model.SourceKind
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class SourceCapabilityTest {
    @Test
    fun copyMangaCapabilitiesDescribePagedRemoteMangaWithAuth() = runTest {
        val source = CopyMangaSource(
            client = mockHttpClient(),
            tokenProvider = StaticTokenProvider(token = ""),
        )

        assertEquals(
            setOf(
                SourceCapability.IMPORT,
                SourceCapability.PAGED_CATALOG,
                SourceCapability.REMOTE_MANGA,
                SourceCapability.AUTH_REQUIRED,
                SourceCapability.RANKED_CATALOG,
                SourceCapability.LIGHTWEIGHT_UPDATE_CHECK,
            ),
            source.sourceCapabilities(),
        )
        assertFalse(source.isAuthorized())
        assertEquals("拷贝漫画需要登录或官方 App 授权，请在设置页重新登录。", source.authorizationRequiredMessage)
    }

    @Test
    fun manwaYuCapabilitiesDescribePagedRemoteMangaWithoutAuth() {
        val source = ManwaYuSource(mockHttpClient())

        assertEquals(
            setOf(
                SourceCapability.IMPORT,
                SourceCapability.PAGED_CATALOG,
                SourceCapability.REMOTE_MANGA,
                SourceCapability.RANKED_CATALOG,
            ),
            source.sourceCapabilities(),
        )
    }

    @Test
    fun vomicCapabilitiesDescribePagedRemoteMangaWithAuth() = runTest {
        val source = VomicMhSource(
            client = mockHttpClient(),
            tokenProvider = StaticSourceTokenProvider(token = ""),
        )

        assertEquals(
            setOf(
                SourceCapability.IMPORT,
                SourceCapability.PAGED_CATALOG,
                SourceCapability.REMOTE_MANGA,
                SourceCapability.AUTH_REQUIRED,
                SourceCapability.RANKED_CATALOG,
            ),
            source.sourceCapabilities(),
        )
        assertFalse(source.isAuthorized())
        assertEquals("vomic漫+ 需要登录授权，请在设置页登录后再导入或阅读。", source.authorizationRequiredMessage)
    }

    @Test
    fun baoziCapabilitiesDescribePagedRemoteMangaWithoutAuth() {
        val source = BaoziManhuaSource(mockHttpClient())

        assertEquals(
            setOf(
                SourceCapability.IMPORT,
                SourceCapability.PAGED_CATALOG,
                SourceCapability.REMOTE_MANGA,
            ),
            source.sourceCapabilities(),
        )
    }

    @Test
    fun chingWinCapabilitiesDescribeExternalLinkOnlySource() {
        val source = ChingWinSource(mockHttpClient())

        assertEquals(
            setOf(SourceCapability.EXTERNAL_LINK_ONLY),
            source.sourceCapabilities(),
        )
    }

    @Test
    fun plainSingleFileSourceOnlySupportsImport() {
        val source = PlainSingleFileSource()

        assertEquals(setOf(SourceCapability.IMPORT), source.sourceCapabilities())
    }

    @Test
    fun authenticatableSourceReportsCurrentAuthorizationState() = runTest {
        val authorized = FakeAuthenticatableSource(isAuthorized = true)
        val unauthorized = FakeAuthenticatableSource(isAuthorized = false)

        assertTrue(authorized.isAuthorized())
        assertFalse(unauthorized.isAuthorized())
        assertEquals("请先完成源授权。", unauthorized.authorizationRequiredMessage)
        assertTrue(SourceCapability.AUTH_REQUIRED in unauthorized.sourceCapabilities())
    }
}

private class StaticTokenProvider(private val token: String) : CopyMangaTokenProvider {
    override suspend fun currentToken(): String = token
}

private class StaticSourceTokenProvider(private val token: String) : SourceTokenProvider {
    override suspend fun currentToken(sourceId: String): String = token
}

private class PlainSingleFileSource : BookSource {
    override val id: String = "plain"
    override val name: String = "普通文件源"
    override val kind: SourceKind = SourceKind.NOVEL

    override suspend fun catalog(): List<SourceBook> = emptyList()

    override suspend fun search(query: String): List<SourceBook> = emptyList()

    override suspend fun fetchContent(book: SourceBook): SourceContent =
        SourceContent.SingleFile(fileName = "plain.txt", bytes = ByteArray(0))
}

private class FakeAuthenticatableSource(
    private val isAuthorized: Boolean,
) : AuthenticatableSource {
    override val id: String = "auth"
    override val name: String = "授权源"
    override val kind: SourceKind = SourceKind.MANGA
    override val authorizationRequiredMessage: String = "请先完成源授权。"

    override suspend fun isAuthorized(): Boolean = isAuthorized

    override suspend fun catalog(): List<SourceBook> = emptyList()

    override suspend fun search(query: String): List<SourceBook> = emptyList()

    override suspend fun fetchContent(book: SourceBook): SourceContent =
        SourceContent.RemoteMangaSnapshot(title = book.title, chapters = emptyList())
}

private fun mockHttpClient(): HttpClient =
    HttpClient(MockEngine { respond(content = "{}", status = HttpStatusCode.OK) })
