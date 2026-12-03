package app.reader.nativeui

import app.reader.data.repository.BookRepository
import app.reader.data.repository.DownloadedMangaBook
import app.reader.data.repository.MangaDownloadTaskState
import app.reader.domain.model.Book
import app.reader.feature.library.LibraryViewModel
import app.reader.feature.settings.OfflineDownloadsViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.koin.mp.KoinPlatform

class NativeDownloadSelection internal constructor(
    val title: String,
    val chapters: List<app.reader.data.db.entity.ChapterEntity>,
    val cachedIds: Set<String>,
)

class NativeLibraryActionState internal constructor(
    val selection: NativeDownloadSelection?,
    val checkingBookId: String?,
    val message: String?,
)

class NativeLibrarySession {
    private val lifetime = nativeViewModel<LibraryViewModel>()
    private val model = lifetime.viewModel
    private val books: BookRepository = KoinPlatform.getKoin().get()
    private val requestError = MutableStateFlow<String?>(null)

    fun observe(callback: (NativeLibraryActionState) -> Unit) =
        lifetime.observe(
            combine(
                model.downloadSelection, model.updatingBookId, model.briefFeedback, model.error, requestError,
            ) { choice, checking, feedback, error, unavailable ->
                NativeLibraryActionState(
                    choice?.let { NativeDownloadSelection(it.book.title, it.chapters, it.downloadedChapterIds) },
                    checking,
                    error ?: unavailable ?: feedback,
                )
            },
            callback,
        )

    fun prepareDownloads(bookId: String) = withBook(bookId, model::prepareOfflineDownload)

    fun download(chapterIds: Set<String>) {
        model.downloadSelection.value?.book?.let { model.downloadChapters(it, chapterIds) }
    }

    fun dismissDownloads() = model.dismissOfflineDownload()

    fun checkUpdates(bookId: String) = withBook(bookId, model::checkRemoteMangaUpdates)
    fun delete(bookId: String) = model.deleteBook(bookId)

    fun clearMessage() {
        requestError.value = null
        model.clearError()
        model.consumeBriefFeedback()
    }

    private fun withBook(bookId: String, action: (Book) -> Unit) {
        lifetime.scope.launch {
            try {
                val book = books.getBook(bookId)
                if (book == null) requestError.value = "找不到这本作品"
                else action(book)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                requestError.value = error.message ?: "读取作品失败"
            }
        }
    }

    fun close() = lifetime.close()
}

class NativeDownloadsState internal constructor(
    val books: List<DownloadedMangaBook>,
    val task: MangaDownloadTaskState?,
    val deleting: Boolean,
    val message: String?,
)

class NativeDownloadsSession {
    private val lifetime = nativeViewModel<OfflineDownloadsViewModel>()
    private val model = lifetime.viewModel

    fun observe(callback: (NativeDownloadsState) -> Unit) = lifetime.observe(
        combine(model.downloads, model.downloadTask, model.deleting, model.feedback, ::NativeDownloadsState),
        callback,
    )

    fun deleteBook(bookId: String) = model.deleteBook(bookId)
    fun deleteChapter(bookId: String, chapterId: String) = model.deleteChapter(bookId, chapterId)
    fun clearMessage() = model.consumeFeedback()
    fun close() = lifetime.close()
}
