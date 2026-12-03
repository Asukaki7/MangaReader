package app.reader.nativeui

import app.reader.core.COPY_MANGA_AUTH_URLS
import app.reader.core.CopyMangaAuthResult
import app.reader.core.readCopyMangaAuthToken
import app.reader.data.source.remote.VOMIC_MH_SOURCE_ID
import app.reader.data.source.remote.VOMIC_MH_SOURCE_NAME
import app.reader.domain.model.MangaReadingMode
import app.reader.domain.model.NovelReaderTheme
import app.reader.feature.settings.SettingsViewModel
import kotlinx.coroutines.flow.map
import platform.Foundation.NSURL
import platform.WebKit.WKWebView

class NativeSettingsState internal constructor(
    val mangaMode: MangaReadingMode,
    val novelTheme: NovelReaderTheme,
    val novelSize: Int,
    val novelLineHeight: Float,
    val opdsUrl: String,
    val copyMangaAuthorized: Boolean,
    val vomicAuthorized: Boolean,
    val vomicSigningIn: Boolean,
    val downloading: Boolean,
    val message: String?,
)

class NativeSettingsSession {
    private val lifetime = nativeViewModel<SettingsViewModel>()
    private val model = lifetime.viewModel
    val copyMangaUrls: List<NSURL> get() = COPY_MANGA_AUTH_URLS.mapNotNull { NSURL.URLWithString(it) }

    fun observe(callback: (NativeSettingsState) -> Unit) = lifetime.observe(
        model.state.map { state ->
            NativeSettingsState(
                mangaMode = state.defaultMangaMode,
                novelTheme = state.novelPreferences.theme,
                novelSize = state.novelPreferences.fontSizeSp,
                novelLineHeight = state.novelPreferences.lineHeightMultiplier,
                opdsUrl = state.opdsPreferences.feedUrl,
                copyMangaAuthorized = state.copyMangaPreferences.isAuthorized,
                vomicAuthorized = state.sourceAuthPreferences.isAuthorized(VOMIC_MH_SOURCE_ID),
                vomicSigningIn = state.sourceAuthInProgress,
                downloading = state.remoteMangaDownloadInProgress,
                message = state.copyMangaAuthMessage ?: state.sourceAuthMessage ?: state.remoteMangaCacheMessage,
            )
        },
        callback,
    )

    fun setMangaMode(mode: MangaReadingMode) = model.setDefaultMangaMode(mode)
    fun setNovelTheme(theme: NovelReaderTheme) = model.setNovelTheme(theme)
    fun changeNovelSize(increase: Boolean) = if (increase) model.increaseNovelFontSize() else model.decreaseNovelFontSize()
    fun changeNovelLineHeight(increase: Boolean) = if (increase) model.increaseNovelLineHeight() else model.decreaseNovelLineHeight()
    fun setOpdsUrl(url: String) = model.setOpdsFeedUrl(url)
    fun loginVomic(identity: String, password: String) = model.loginVomicMh(identity, password)
    fun clearVomic() = model.clearSourceAuthorization(VOMIC_MH_SOURCE_ID, VOMIC_MH_SOURCE_NAME)
    fun clearCopyManga() = model.clearCopyMangaAuthorization()
    fun clearCache() = model.clearRemoteMangaCache()

    fun finishCopyManga(webView: WKWebView, completion: (String?) -> Unit) {
        webView.readCopyMangaAuthToken(copyMangaUrls.mapNotNull { it.host }.toSet()) { result ->
            when (result) {
                is CopyMangaAuthResult.Success -> {
                    model.saveCopyMangaToken(result.token)
                    completion(null)
                }
                is CopyMangaAuthResult.Failure -> completion(result.message)
                CopyMangaAuthResult.Cancelled -> completion("已取消登录")
            }
        }
    }

    fun clearMessage() = model.clearMessages()

    fun close() = lifetime.close()
}
