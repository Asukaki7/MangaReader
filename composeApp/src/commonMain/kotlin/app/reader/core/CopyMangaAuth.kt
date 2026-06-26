package app.reader.core

import androidx.compose.runtime.Composable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 拷贝漫画 Web 域名切换比较频繁。
 *
 * 第一性原理上，登录页必须先通过系统 TLS 校验，后续 JavaScript 才有机会读取同源
 * localStorage 中的登录态。`copy20` 在 iOS 上可能因证书/连接问题失败，因此优先使用
 * 当前可通过 TLS 校验的 `copy3000`，并保留旧入口用于用户手动兜底。
 */
val COPY_MANGA_AUTH_URLS: List<String> = listOf(
    "https://www.copy3000.com/h5",
    "https://www.2025copy.com/h5",
    "https://www.2026copy.com/h5",
    "https://www.copy20.com/h5",
    "https://www.mangacopy.com/h5",
)

val COPY_MANGA_AUTH_URL: String = COPY_MANGA_AUTH_URLS.first()

fun copyMangaAuthHost(url: String): String =
    url.substringAfter("://", url)
        .substringBefore("/")
        .ifBlank { url }

/**
 * 在官方页面同源环境中读取登录态。
 *
 * 这里仅返回 token 字符串，不把 localStorage 的完整用户对象带回业务层，
 * 避免 UI、日志或错误信息意外暴露账号信息。
 */
const val COPY_MANGA_AUTH_TOKEN_SCRIPT: String = """
(function() {
  function readStorage(storage, key) {
    try {
      return storage ? (storage.getItem(key) || '') : '';
    } catch (e) {
      return '';
    }
  }
  function readUserToken(storage) {
    var user = readStorage(storage, 'user');
    if (!user) return '';
    try {
      var parsed = JSON.parse(user);
      return parsed ? (parsed.token || parsed.authorization || '') : '';
    } catch (e) {
      return '';
    }
  }
  function readCookieToken() {
    try {
      var cookies = document.cookie ? document.cookie.split(';') : [];
      for (var i = 0; i < cookies.length; i++) {
        var item = cookies[i].trim();
        var eq = item.indexOf('=');
        if (eq <= 0) continue;
        var name = item.substring(0, eq).trim();
        if (name !== 'token') continue;
        return decodeURIComponent(item.substring(eq + 1).trim());
      }
      return '';
    } catch (e) {
      return '';
    }
  }
  function firstToken(values) {
    for (var i = 0; i < values.length; i++) {
      var token = values[i];
      if (token && token.trim()) return token.trim();
    }
    return '';
  }
  try {
    return firstToken([
      readStorage(localStorage, 'token'),
      readStorage(sessionStorage, 'token'),
      readUserToken(localStorage),
      readUserToken(sessionStorage),
      readCookieToken()
    ]);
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

/**
 * 清除授权 WebView 持久化的网站数据。
 *
 * 第一性原理上，App 保存的 token 和 WebView 保存的 cookie/localStorage 是两份状态；
 * 只删除 token 不会退出网页账号，下一次授权仍可能自动使用旧账号。
 */
expect suspend fun clearCopyMangaAuthWebData(): Boolean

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
            val json = authJson.parseToJsonElement(normalized) as? JsonObject
            json?.get("token")?.jsonPrimitive?.content
                ?: json?.get("authorization")?.jsonPrimitive?.content
        }.getOrNull()
    } else {
        normalized
    }

    return normalizeCopyMangaToken(token)
}

fun extractCopyMangaTokenFromCookieHeader(cookieHeader: String?): String? {
    return cookieHeader
        ?.split(';')
        ?.firstNotNullOfOrNull { item ->
            val cookie = item.trim()
            val separator = cookie.indexOf('=')
            if (separator <= 0) return@firstNotNullOfOrNull null
            val name = cookie.substring(0, separator).trim()
            if (!name.equals("token", ignoreCase = true)) return@firstNotNullOfOrNull null
            normalizeCopyMangaToken(cookie.substring(separator + 1))
        }
}

fun extractCopyMangaTokenFromAuthorizationHeader(header: String?): String? {
    val value = header?.trim()?.takeIf { it.startsWith("Token ", ignoreCase = true) }
        ?: return null
    return extractCopyMangaTokenFromAuthPayload(value)
}

private fun normalizeCopyMangaToken(value: String?): String? {
    val token = value
        ?.trim()
        ?.takeIf { it.isNotBlank() && it != "null" }
        ?.replace(copyMangaTokenPrefixRegex, "")
        ?.trim()
    return token.takeIf { !it.isNullOrBlank() }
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

private val copyMangaTokenPrefixRegex = Regex("^Token\\s+", RegexOption.IGNORE_CASE)
