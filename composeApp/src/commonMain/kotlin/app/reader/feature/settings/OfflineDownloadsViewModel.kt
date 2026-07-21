package app.reader.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.reader.data.repository.DownloadedMangaBook
import app.reader.data.repository.RemoteMangaDownloadRepository
import app.reader.data.repository.MangaDownloadTaskState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class OfflineDownloadsViewModel(
    private val repository: RemoteMangaDownloadRepository,
) : ViewModel() {
    val downloads: StateFlow<List<DownloadedMangaBook>> = repository.observeDownloads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 0), emptyList())

    private val _deleting = MutableStateFlow(false)
    val deleting: StateFlow<Boolean> = _deleting

    private val _feedback = MutableStateFlow<String?>(null)
    val feedback: StateFlow<String?> = _feedback.asStateFlow()

    val downloadTask: StateFlow<MangaDownloadTaskState?> = repository.taskState

    fun deleteChapter(bookId: String, chapterId: String) {
        performDelete(
            successMessage = "已删除章节缓存",
            failureMessage = "删除章节缓存失败",
        ) {
            repository.deleteChapter(bookId, chapterId)
        }
    }

    fun deleteBook(bookId: String) {
        performDelete(
            successMessage = "已删除整本缓存",
            failureMessage = "删除整本缓存失败",
        ) {
            repository.deleteBook(bookId)
        }
    }

    private fun performDelete(
        successMessage: String,
        failureMessage: String,
        delete: suspend () -> Unit,
    ) {
        if (_deleting.value) return
        viewModelScope.launch {
            _deleting.value = true
            try {
                delete()
                _feedback.value = successMessage
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _feedback.value = e.message ?: failureMessage
            } finally {
                _deleting.value = false
            }
        }
    }

    fun consumeFeedback() {
        _feedback.value = null
    }
}
