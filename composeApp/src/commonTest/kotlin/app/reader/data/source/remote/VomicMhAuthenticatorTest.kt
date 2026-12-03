package app.reader.data.source.remote

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.http.content.OutgoingContent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class VomicMhAuthenticatorTest {
    @Test
    fun loginPostsCredentialsAndReturnsNormalizedToken() = runTest {
        val requests = mutableListOf<VomicLoginRequest>()
        val authenticator = VomicMhAuthenticator(
            client = mockVomicLoginClient(
                content = VOMIC_LOGIN_SUCCESS_JSON,
                onRequest = { requests += it },
            ),
        )

        val session = authenticator.login(identity = " user@example.com ", password = "secret")

        assertEquals("login-token", session.token)
        assertEquals("测试用户", session.userName)
        assertEquals(42, session.userId)
        assertEquals(3600, session.ttl)
        assertEquals(
            listOf(
                VomicLoginRequest(
                    url = "https://api.vomicmh.com/pics/login",
                    method = HttpMethod.Post,
                    bodyText = "identity=user%40example.com&password=secret",
                    nameHeader = "pics",
                    platformHeader = "android",
                    versionHeader = "1.0.10",
                ),
            ),
            requests,
        )
        assertTrue(requests.single().bodyText.contains("identity=user%40example.com"))
        assertTrue(requests.single().bodyText.contains("password=secret"))
    }

    @Test
    fun loginFailureUsesServerMessage() = runTest {
        val authenticator = VomicMhAuthenticator(
            client = mockVomicLoginClient(content = VOMIC_LOGIN_FAILURE_JSON),
        )

        val error = assertFailsWith<IllegalStateException> {
            authenticator.login(identity = "user@example.com", password = "bad-password")
        }

        assertEquals("密码错误", error.message)
    }

    @Test
    fun loginRequiresTokenInSuccessfulResponse() = runTest {
        val authenticator = VomicMhAuthenticator(
            client = mockVomicLoginClient(content = VOMIC_LOGIN_EMPTY_TOKEN_JSON),
        )

        val error = assertFailsWith<IllegalStateException> {
            authenticator.login(identity = "user@example.com", password = "secret")
        }

        assertEquals("vomic漫+ 登录成功但没有返回授权凭证", error.message)
    }
}

private data class VomicLoginRequest(
    val url: String,
    val method: HttpMethod,
    val bodyText: String,
    val nameHeader: String?,
    val platformHeader: String?,
    val versionHeader: String?,
)

private fun mockVomicLoginClient(
    content: String,
    onRequest: (VomicLoginRequest) -> Unit = {},
): HttpClient = HttpClient(
    MockEngine { request ->
        onRequest(
            VomicLoginRequest(
                url = request.url.toString(),
                method = request.method,
                bodyText = request.body.toBodyText(),
                nameHeader = request.headers["name"],
                platformHeader = request.headers["platform"],
                versionHeader = request.headers["version"],
            ),
        )
        respond(
            content = content,
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, "application/json; charset=utf-8"),
        )
    },
)

private fun OutgoingContent.toBodyText(): String =
    when (this) {
        is OutgoingContent.ByteArrayContent -> bytes().decodeToString()
        is OutgoingContent.ReadChannelContent -> error("测试暂不支持流式请求体")
        is OutgoingContent.WriteChannelContent -> error("测试暂不支持写入式请求体")
        else -> ""
    }

private const val VOMIC_LOGIN_SUCCESS_JSON = """
{
  "code": 200,
  "data": {
    "id": 42,
    "name": " 测试用户 "
  },
  "token": "Bearer login-token",
  "message": "ok",
  "ttl": 3600
}
"""

private const val VOMIC_LOGIN_FAILURE_JSON = """
{
  "code": 401,
  "message": "密码错误"
}
"""

private const val VOMIC_LOGIN_EMPTY_TOKEN_JSON = """
{
  "code": 200,
  "data": {
    "id": 42,
    "name": "测试用户"
  },
  "token": ""
}
"""
