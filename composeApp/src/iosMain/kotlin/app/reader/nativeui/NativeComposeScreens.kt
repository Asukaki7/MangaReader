package app.reader.nativeui

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.ComposeUIViewController
import app.reader.designsystem.ReaderTheme
import app.reader.feature.discovery.DiscoveryScreen
import app.reader.feature.discovery.DiscoveryViewModel
import app.reader.feature.library.LibraryScreen
import app.reader.feature.library.LibraryViewModel
import app.reader.feature.reader.manga.MangaReaderScreen
import app.reader.feature.reader.manga.MangaReaderViewModel
import app.reader.feature.reader.novel.NovelReaderScreen
import app.reader.feature.reader.novel.NovelReaderViewModel
import app.reader.feature.settings.OfflineDownloadsScreen
import app.reader.feature.settings.OfflineDownloadsViewModel
import app.reader.feature.settings.SettingsScreen
import app.reader.feature.settings.SettingsViewModel
import app.reader.startIosReader
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import platform.UIKit.UIViewController

/** 每个旧页面独立嵌入。跨页面跳转由 UIKit 维护，页面功能随迁移逐项替换。 */
object NativeComposeScreens {
    fun discovery(onOpenManga: (String) -> Unit, onOpenNovel: (String) -> Unit): UIViewController =
        composeScreen {
            DiscoveryScreen(
                koinViewModel<DiscoveryViewModel>(),
                onOpenManga,
                onOpenNovel,
                showTopBar = false,
            )
        }

    fun settings(onOpenDownloads: () -> Unit): UIViewController = composeScreen {
        SettingsScreen(koinViewModel<SettingsViewModel>(), onOpenDownloads, showTopBar = false)
    }

    fun downloads(): UIViewController = composeScreen {
        OfflineDownloadsScreen(koinViewModel<OfflineDownloadsViewModel>(), onBack = {}, showTopBar = false)
    }

    fun manageShelf(
        onOpenManga: (String) -> Unit,
        onOpenNovel: (String) -> Unit,
        onOpenDownloads: () -> Unit,
    ): UIViewController = composeScreen {
        LibraryScreen(
            koinViewModel<LibraryViewModel>(),
            onOpenManga,
            onOpenNovel,
            onOpenDownloads,
            showTopBar = false,
        )
    }

    fun manga(bookId: String, onClose: () -> Unit): UIViewController = composeScreen {
        val viewModel = koinViewModel<MangaReaderViewModel> { parametersOf(bookId) }
        MangaReaderScreen(viewModel, onClose)
    }

    fun novel(bookId: String, onClose: () -> Unit): UIViewController = composeScreen {
        val viewModel = koinViewModel<NovelReaderViewModel> { parametersOf(bookId) }
        NovelReaderScreen(viewModel, onClose)
    }
}

private fun composeScreen(content: @Composable () -> Unit): UIViewController = ComposeUIViewController(
    configure = { startIosReader() },
) { ReaderTheme(content = content) }
