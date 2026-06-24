package app.reader.core

import androidx.compose.runtime.Composable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

const val COPY_MANGA_AUTH_URL = "https://www.copy20.com"

/**
 * 在官方页面同源环境中读取登录态。
 *
 * 这里仅返回 token 字符串，不把 localStorage 的完整用户对象带回业务层，
 * 避免 UI、日志或错误信息意外暴露账号信息。
 */
const val COPY_MANGA_AUTH_TOKEN_SCRIPT: String = """
(function() {
  try {
    var user = localStorage.getItem('user');
    if (!user) return '';
    var parsed = JSON.parse(user);
    return parsed && parsed.token ? parsed.token : '';
  } catch (e) {
    return '';
  }
})();
"""

sealed interface CopyMangaAuthResult {
    data class Success(val token: String) : CopyMangaAuthResult
    data class Failure(val message: String) : CopyMangaAuthResult
    data object Cancelled : CopyMangaAuthResult
}

@Composable
expect fun rememberCopyMangaAuthLauncher(
    onResult: (CopyMangaAuthResult) -> Unit,
): () -> Unit

fun extractCopyMangaTokenFromAuthPayload(raw: String?): String? {
    val normalized = raw
        ?.trim()
        ?.takeIf { it.isNotBlank() && it != "null" }
        ?.let(::decodeWebViewString)
        ?.trim()
        ?.takeIf { it.isNotBlank() && it != "null" }
        ?: return null

    val token = if (normalized.startsWith("{")) {
        runCatching {
            (authJson.parseToJsonElement(normalized) as? JsonObject)
                ?.get("token")
                ?.jsonPrimitive
                ?.content
        }.getOrNull()
    } else {
        normalized
    }

    return token
        ?.removePrefix("Token ")
        ?.trim()
        ?.takeIf { it.isNotBlank() }
}

private fun decodeWebViewString(value: String): String =
    runCatching { authJson.decodeFromString<String>(value) }
        .getOrElse {
            value.trim('"')
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
        }

private val authJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
}
