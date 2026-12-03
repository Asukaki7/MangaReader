package app.reader.nativeui

import app.reader.core.FileVault
import app.reader.domain.model.MangaReadingMode
import app.reader.domain.model.NovelReaderTheme
import app.reader.feature.reader.manga.MangaReaderUiState
import app.reader.feature.reader.manga.MangaReaderViewModel
import app.reader.feature.reader.novel.NovelReaderUiState
import app.reader.feature.reader.novel.NovelReaderViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.koin.core.parameter.parametersOf
import org.koin.mp.KoinPlatform
import platform.Foundation.NSURL

class NativeMangaSession(private val bookId: String) {
    private val lifetime = nativeViewModel<MangaReaderViewModel> { parametersOf(bookId) }
    private val model = lifetime.viewModel
    private val vault: FileVault = KoinPlatform.getKoin().get()

    val pdfUrl: NSURL get() = NSURL.fileURLWithPath(vault.absolutePath("$bookId/source.pdf"))

    fun observe(callback: (MangaReaderUiState) -> Unit) = lifetime.observe(model.state, callback)
    fun retry() = model.retryLoad()
    fun setPage(index: Int) = model.onPageChanged(index)
    fun setChapter(index: Int) = model.goToChapter(index)
    fun previousChapter() = model.goToPreviousChapterFromPageBoundary()
    fun nextChapter() = model.goToNextChapterFromPageBoundary()
    fun bookmark() = model.toggleBookmark()
    fun setMode(mode: MangaReadingMode) = model.selectReadingMode(mode)
    fun resetMode() = model.useDefaultReadingMode()
    fun toggleDirection() = model.toggleDirection()
    fun setKeepAwake(enabled: Boolean) = model.setKeepScreenOn(enabled)
    fun setBrightness(value: Float) = model.setBrightness(value)
    fun resetBrightness() = model.setBrightnessOverrideEnabled(false)
    fun flush() = model.flushProgress()

    fun pageUrl(index: Int, refresh: Boolean, onResult: (NSURL?) -> Unit): NativeReaderObservation =
        NativeReaderObservation(lifetime.scope.launch {
            val path = try {
                model.state.value.imagePaths.getOrNull(index)
                    ?: model.loadRemotePageFile(index, refresh)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                null
            }
            onResult(path?.let { NSURL.fileURLWithPath(it) })
        })

    fun finish(completion: () -> Unit) = model.closeReader(completion)
    fun close() = lifetime.close()
}

class NativeNovelSession(bookId: String) {
    private val lifetime = nativeViewModel<NovelReaderViewModel> { parametersOf(bookId) }
    private val model = lifetime.viewModel

    fun observe(callback: (NovelReaderUiState) -> Unit) = lifetime.observe(model.state, callback)
    fun retry() = model.retryLoad()
    fun setPageCount(count: Int) = model.onPageCountChanged(count)
    fun setPage(index: Int, characterOffset: Int) = model.onPageChanged(index, characterOffset)
    fun setChapter(index: Int) = model.goToChapter(index)
    fun previousChapter() = model.goToPreviousChapterFromPageBoundary()
    fun nextChapter() = model.goToNextChapterFromPageBoundary()
    fun bookmark() = model.toggleBookmark()
    fun changeFont(increase: Boolean) = if (increase) model.increaseFontSize() else model.decreaseFontSize()
    fun changeSpacing(increase: Boolean) = if (increase) model.increaseLineHeight() else model.decreaseLineHeight()
    fun setTheme(theme: NovelReaderTheme) = model.setTheme(theme)
    fun setKeepAwake(enabled: Boolean) = model.setKeepScreenOn(enabled)
    fun setBrightness(value: Float) = model.setBrightness(value)
    fun resetBrightness() = model.setBrightnessOverrideEnabled(false)
    fun flush() = model.flushProgress()
    fun finish(completion: () -> Unit) = model.closeReader(completion)
    fun close() = lifetime.close()
}
