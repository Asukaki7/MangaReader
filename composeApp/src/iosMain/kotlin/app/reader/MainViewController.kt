package app.reader

import androidx.compose.ui.window.ComposeUIViewController
import app.reader.di.initKoin

private var koinStarted = false

@Suppress("FunctionName", "unused")
fun MainViewController() = ComposeUIViewController(
    configure = {
        if (!koinStarted) {
            initKoin()
            koinStarted = true
        }
    },
) { MangaReaderApp() }
