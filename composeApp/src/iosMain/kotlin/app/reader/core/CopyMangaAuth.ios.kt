package app.reader.core

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.interop.UIKitView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSDate
import platform.Foundation.NSError
import platform.Foundation.NSHTTPCookie
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.Foundation.NSURLRequestReloadIgnoringLocalCacheData
import platform.WebKit.WKNavigation
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKWebView
import platform.WebKit.WKWebsiteDataStore
import platform.darwin.NSObject
import kotlin.coroutines.resume

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun rememberCopyMangaAuthLauncher(
    onResult: (CopyMangaAuthResult) -> Unit,
): () -> Unit {
    val latestOnResult by rememberUpdatedState(onResult)
    var visible by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WKWebView?>(null) }
    var navigationDelegate by remember { mutableStateOf<WKNavigationDelegateProtocol?>(null) }
    var authUrlIndex by remember { mutableStateOf(0) }
    var reloadGeneration by remember { mutableStateOf(0) }
    var loadFailureMessage by remember { mutableStateOf<String?>(null) }
    var isLoadingAuthPage by remember { mutableStateOf(false) }

    val currentAuthUrl = COPY_MANGA_AUTH_URLS[authUrlIndex.coerceIn(COPY_MANGA_AUTH_URLS.indices)]
    val currentAuthHost = copyMangaAuthHost(currentAuthUrl)
    val latestAuthUrl by rememberUpdatedState(currentAuthUrl)

    LaunchedEffect(visible, currentAuthUrl, reloadGeneration, webView) {
        val currentWebView = webView
        if (!visible || currentWebView == null) return@LaunchedEffect
        loadFailureMessage = null
        isLoadingAuthPage = true
        clearCopyMangaAuthWebData()
        currentWebView.loadCopyMangaAuthUrl(currentAuthUrl)
    }

    if (visible) {
        Dialog(
            onDismissRequest = {
                visible = false
                latestOnResult(CopyMangaAuthResult.Cancelled)
            },
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.92f),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "登录拷贝漫画",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = {
                                visible = false
                                latestOnResult(CopyMangaAuthResult.Cancelled)
                            },
                        ) {
                            Text("取消")
                        }
                        Button(
                            onClick = {
                                val currentWebView = webView
                                if (currentWebView == null) {
                                    visible = false
                                    latestOnResult(CopyMangaAuthResult.Failure("拷贝漫画登录页尚未加载完成"))
                                    return@Button
                                }
                                currentWebView.readCopyMangaAuthToken { result ->
                                    visible = false
                                    latestOnResult(result)
                                }
                            },
                        ) {
                            Text("完成")
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        UIKitView(
                            modifier = Modifier.fillMaxSize(),
                            factory = {
                                val delegate = CopyMangaAuthNavigationDelegate(
                                    currentUrl = { latestAuthUrl },
                                    onLoadFailed = { url, error ->
                                        isLoadingAuthPage = false
                                        loadFailureMessage = error.copyMangaAuthFailureMessage(url)
                                    },
                                    onLoadFinished = {
                                        isLoadingAuthPage = false
                                        loadFailureMessage = null
                                    },
                                )
                                navigationDelegate = delegate
                                WKWebView().apply {
                                    this.navigationDelegate = delegate
                                    webView = this
                                }
                            },
                        )
                        CopyMangaAuthStatusOverlay(
                            host = currentAuthHost,
                            failureMessage = loadFailureMessage,
                            isLoading = isLoadingAuthPage,
                            canSwitchUrl = COPY_MANGA_AUTH_URLS.size > 1,
                            onRetry = { reloadGeneration += 1 },
                            onSwitchUrl = {
                                authUrlIndex = (authUrlIndex + 1) % COPY_MANGA_AUTH_URLS.size
                                reloadGeneration += 1
                            },
                        )
                    }
                }
            }
        }
        DisposableEffect(Unit) {
            onDispose {
                webView?.navigationDelegate = null
                webView?.stopLoading()
                navigationDelegate = null
                webView = null
                isLoadingAuthPage = false
                loadFailureMessage = null
            }
        }
    }

    return {
        authUrlIndex = 0
        reloadGeneration += 1
        loadFailureMessage = null
        visible = true
    }
}

actual suspend fun clearCopyMangaAuthWebData(): Boolean {
    val websiteDataStore = WKWebsiteDataStore.defaultDataStore()
    suspendCancellableCoroutine<Unit> { continuation ->
        websiteDataStore.removeDataOfTypes(
            dataTypes = WKWebsiteDataStore.allWebsiteDataTypes(),
            modifiedSince = NSDate(timeIntervalSinceReferenceDate = 0.0),
            completionHandler = {
                if (continuation.isActive) {
                    continuation.resume(Unit)
                }
            },
        )
    }
    return true
}

@Composable
private fun CopyMangaAuthStatusOverlay(
    host: String,
    failureMessage: String?,
    isLoading: Boolean,
    canSwitchUrl: Boolean,
    onRetry: () -> Unit,
    onSwitchUrl: () -> Unit,
) {
    val message = failureMessage ?: if (isLoading) "正在打开拷贝漫画入口：$host" else null
    if (message == null) return

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp,
        shadowElevation = 4.dp,
        shape = MaterialTheme.shapes.small,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = if (failureMessage == null) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                },
            )
            if (failureMessage != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onRetry) {
                        Text("重试")
                    }
                    if (canSwitchUrl) {
                        OutlinedButton(onClick = onSwitchUrl) {
                            Text("换入口")
                        }
                    }
                }
            }
        }
    }
}

private class CopyMangaAuthNavigationDelegate(
    private val currentUrl: () -> String,
    private val onLoadFailed: (String, NSError) -> Unit,
    private val onLoadFinished: () -> Unit,
) : NSObject(), WKNavigationDelegateProtocol {
    override fun webView(webView: WKWebView, didFinishNavigation: WKNavigation?) {
        onLoadFinished()
    }

    @ObjCSignatureOverride
    override fun webView(
        webView: WKWebView,
        didFailProvisionalNavigation: WKNavigation?,
        withError: NSError,
    ) {
        onLoadFailed(webView.URL?.absoluteString ?: currentUrl(), withError)
    }

    @ObjCSignatureOverride
    override fun webView(
        webView: WKWebView,
        didFailNavigation: WKNavigation?,
        withError: NSError,
    ) {
        onLoadFailed(webView.URL?.absoluteString ?: currentUrl(), withError)
    }
}

private fun WKWebView.loadCopyMangaAuthUrl(url: String) {
    NSURL.URLWithString(url)?.let { nsUrl ->
        loadRequest(
            NSURLRequest.requestWithURL(
                URL = nsUrl,
                cachePolicy = NSURLRequestReloadIgnoringLocalCacheData,
                timeoutInterval = COPY_MANGA_AUTH_TIMEOUT_SECONDS,
            ),
        )
    }
}

internal fun WKWebView.readCopyMangaAuthToken(
    allowedHosts: Set<String>? = null,
    onResult: (CopyMangaAuthResult) -> Unit,
) {
    fun isAllowedPage(): Boolean =
        allowedHosts == null || (URL?.scheme == "https" && URL?.host in allowedHosts)

    if (!isAllowedPage()) {
        onResult(CopyMangaAuthResult.Failure("请在拷贝漫画的登录页面完成授权"))
        return
    }
    configuration.websiteDataStore.httpCookieStore.getAllCookies { cookies ->
        if (!isAllowedPage()) {
            onResult(CopyMangaAuthResult.Failure("请在拷贝漫画的登录页面完成授权"))
            return@getAllCookies
        }
        val cookieToken = cookies
            ?.filterIsInstance<NSHTTPCookie>()
            ?.firstNotNullOfOrNull { cookie ->
                if (!cookie.name.equals("token", ignoreCase = true)) return@firstNotNullOfOrNull null
                val domain = cookie.domain.trimStart('.')
                if (allowedHosts != null && allowedHosts.none { it == domain || it.endsWith(".$domain") }) {
                    return@firstNotNullOfOrNull null
                }
                extractCopyMangaTokenFromAuthPayload(cookie.value)
            }
        if (!cookieToken.isNullOrBlank()) {
            onResult(CopyMangaAuthResult.Success(cookieToken))
            return@getAllCookies
        }

        evaluateJavaScript(COPY_MANGA_AUTH_TOKEN_SCRIPT) { payload, error ->
            val result = if (!isAllowedPage()) {
                CopyMangaAuthResult.Failure("请在拷贝漫画的登录页面完成授权")
            } else if (error != null) {
                CopyMangaAuthResult.Failure("读取拷贝漫画登录态失败，请重试")
            } else {
                val token = extractCopyMangaTokenFromAuthPayload(payload?.toString())
                if (token.isNullOrBlank()) {
                    CopyMangaAuthResult.Failure("未检测到拷贝漫画登录态，请先在页面完成登录")
                } else {
                    CopyMangaAuthResult.Success(token)
                }
            }
            onResult(result)
        }
    }
}

private fun NSError.copyMangaAuthFailureMessage(url: String): String {
    val host = copyMangaAuthHost(url)
    val reason = when (code) {
        NS_URL_ERROR_SECURE_CONNECTION_FAILED ->
            "HTTPS 安全连接校验失败，通常是站点证书、TLS 配置或当前网络拦截导致。"
        NS_URL_ERROR_TIMED_OUT ->
            "连接超时，可能是当前网络无法访问该入口。"
        NS_URL_ERROR_CANNOT_FIND_HOST ->
            "DNS 解析失败，当前入口可能已经失效。"
        NS_URL_ERROR_CANNOT_CONNECT_TO_HOST ->
            "无法连接到服务器，当前入口可能不可用。"
        NS_URL_ERROR_APP_TRANSPORT_SECURITY_REQUIRES_SECURE_CONNECTION ->
            "App Transport Security 拦截了非安全连接。"
        else ->
            localizedDescription
    }
    return "加载 $host 失败：$reason（$domain $code）"
}

private const val COPY_MANGA_AUTH_TIMEOUT_SECONDS = 20.0
private const val NS_URL_ERROR_TIMED_OUT = -1001L
private const val NS_URL_ERROR_CANNOT_FIND_HOST = -1003L
private const val NS_URL_ERROR_CANNOT_CONNECT_TO_HOST = -1004L
private const val NS_URL_ERROR_APP_TRANSPORT_SECURITY_REQUIRES_SECURE_CONNECTION = -1022L
private const val NS_URL_ERROR_SECURE_CONNECTION_FAILED = -1200L
