package app.reader

import androidx.compose.ui.window.ComposeUIViewController
import app.reader.di.initKoin

// 所有场景从 UIKit 主线程进入，共用一套 Repository 和数据库连接。
internal fun startIosReader() {
    if (!koinStarted) {
        initKoin()
        koinStarted = true
    }
}

private var koinStarted = false

@Suppress("FunctionName", "unused")
fun MainViewController() = ComposeUIViewController(
    configure = { startIosReader() },
) { MangaReaderApp() }
