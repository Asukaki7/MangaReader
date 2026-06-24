package app.reader.core

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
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

@Composable
actual fun rememberCopyMangaAuthLauncher(
    onResult: (CopyMangaAuthResult) -> Unit,
): () -> Unit {
    val latestOnResult by rememberUpdatedState(onResult)
    var visible by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }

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
                                configureForCopyMangaAuth()
                                webView = this
                                loadUrl(COPY_MANGA_AUTH_URL)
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

    return { visible = true }
}

@SuppressLint("SetJavaScriptEnabled")
private fun WebView.configureForCopyMangaAuth() {
    webViewClient = WebViewClient()
    webChromeClient = WebChromeClient()
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
}
