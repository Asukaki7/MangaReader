package app.reader.data.source.remote

import io.ktor.client.HttpClient
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.Parameters
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

data class VomicMhLoginSession(
    val token: String,
    val userName: String? = null,
    val userId: Int? = null,
    val ttl: Int? = null,
)

/**
 * vomic漫+ 登录接口。
 *
 * Tachiyomi 扩展的 `TokenProvider` 使用 `identity/password` 表单换取 Bearer token。
 * 这里同样只把接口返回的 token 交给设置页保存；账号和密码只参与本次请求，不持久化。
 */
class VomicMhAuthenticator(
    private val client: HttpClient,
) {
    suspend fun login(identity: String, password: String): VomicMhLoginSession {
        val safeIdentity = identity.trim()
        if (safeIdentity.isBlank()) {
            error("请输入 vomic漫+ 账号")
        }
        if (password.isBlank()) {
            error("请输入 vomic漫+ 密码")
        }

        val response = vomicAuthJson.decodeFromString<VomicLoginResponse>(
            client.post("$VOMIC_API_ORIGIN/login") {
                header(HttpHeaders.Accept, "application/json")
                header(HttpHeaders.UserAgent, VOMIC_USER_AGENT)
                header("name", "pics")
                header("platform", "android")
                header("showsuccess", "false")
                header("showtoast", "false")
                header("version", "1.0.10")
                setBody(
                    FormDataContent(
                        Parameters.build {
                            append("identity", safeIdentity)
                            append("password", password)
                        },
                    ),
                )
            }.bodyAsText(),
        )
        if (response.code != 200) {
            error(response.message.ifBlank { "vomic漫+ 登录失败：${response.code}" })
        }

        val token = response.token.orEmpty().removeVomicBearerPrefix()
        if (token.isBlank()) {
            error("vomic漫+ 登录成功但没有返回授权凭证")
        }
        return VomicMhLoginSession(
            token = token,
            userName = response.data?.name?.trim()?.takeIf(String::isNotBlank),
            userId = response.data?.id?.takeIf { it > 0 },
            ttl = response.ttl,
        )
    }
}

@Serializable
private data class VomicLoginResponse(
    val code: Int = 0,
    val data: VomicLoginUserDto? = null,
    val token: String? = null,
    val message: String = "",
    val ttl: Int? = null,
)

@Serializable
private data class VomicLoginUserDto(
    val id: Int = 0,
    val name: String = "",
)

private val vomicAuthJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
}
