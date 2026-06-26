package app.reader.core

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

@Composable
actual fun rememberCopyMangaAuthLauncher(
    onResult: (CopyMangaAuthResult) -> Unit,
): () -> Unit {
    val latestOnResult by rememberUpdatedState(onResult)
    var visible by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var interceptedToken by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(visible, webView) {
        val currentWebView = webView
        if (!visible || currentWebView == null) return@LaunchedEffect
        clearCopyMangaAuthWebData()
        currentWebView.loadUrl(COPY_MANGA_AUTH_URL)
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
                                val headerToken = interceptedToken?.trim()
                                if (currentWebView == null) {
                                    visible = false
                                    latestOnResult(CopyMangaAuthResult.Failure("拷贝漫画登录页尚未加载完成"))
                                    return@Button
                                }
                                if (!headerToken.isNullOrBlank()) {
                                    visible = false
                                    latestOnResult(CopyMangaAuthResult.Success(headerToken))
                                    return@Button
                                }
                                val cookieToken = currentWebView.copyMangaCookieToken()
                                if (!cookieToken.isNullOrBlank()) {
                                    visible = false
                                    latestOnResult(CopyMangaAuthResult.Success(cookieToken))
                                    return@Button
                                }
                                currentWebView.evaluateJavascript(COPY_MANGA_AUTH_TOKEN_SCRIPT) { payload ->
                                    val token = extractCopyMangaTokenFromAuthPayload(payload)
                                    visible = false
                                    latestOnResult(
                                        if (token.isNullOrBlank()) {
                                            CopyMangaAuthResult.Failure("未检测到拷贝漫画登录态，请先在页面完成登录")
                                        } else {
                                            CopyMangaAuthResult.Success(token)
                                        },
                                    )
                                }
                            },
                        ) {
                            Text("完成")
                        }
                    }
                    AndroidView(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        factory = { context ->
                            WebView(context).apply {
                                configureForCopyMangaAuth { token ->
                                    interceptedToken = token
                                }
                                webView = this
                            }
                        },
                    )
                }
            }
        }
        DisposableEffect(Unit) {
            onDispose {
                webView?.destroy()
                webView = null
            }
        }
    }

    return {
        interceptedToken = null
        visible = true
    }
}

actual suspend fun clearCopyMangaAuthWebData(): Boolean {
    val cookieManager = CookieManager.getInstance()
    suspendCancellableCoroutine<Unit> { continuation ->
        cookieManager.removeAllCookies {
            if (continuation.isActive) {
                continuation.resume(Unit)
            }
        }
    }
    cookieManager.flush()
    WebStorage.getInstance().deleteAllData()
    return true
}

@SuppressLint("SetJavaScriptEnabled")
private fun WebView.configureForCopyMangaAuth(onTokenIntercepted: (String) -> Unit) {
    CookieManager.getInstance().apply {
        setAcceptCookie(true)
        setAcceptThirdPartyCookies(this@configureForCopyMangaAuth, true)
    }
    webViewClient = object : WebViewClient() {
        override fun shouldInterceptRequest(
            view: WebView?,
            request: WebResourceRequest?,
        ): WebResourceResponse? {
            val requestUrl = request?.url?.toString().orEmpty()
            if (requestUrl.endsWith("/system/config/2020/1")) {
                val token = extractCopyMangaTokenFromAuthorizationHeader(
                    request?.requestHeaders?.get("Authorization"),
                )
                if (!token.isNullOrBlank()) {
                    post { onTokenIntercepted(token) }
                }
            }
            return super.shouldInterceptRequest(view, request)
        }
    }
    webChromeClient = WebChromeClient()
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
}

private fun WebView.copyMangaCookieToken(): String? {
    val cookieManager = CookieManager.getInstance()
    cookieManager.flush()
    val urls = listOfNotNull(url) + COPY_MANGA_AUTH_URLS
    return urls.firstNotNullOfOrNull { authUrl ->
        extractCopyMangaTokenFromCookieHeader(cookieManager.getCookie(authUrl))
    }
}
