package app.reader.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.reader.data.repository.DownloadedMangaBook
import app.reader.data.repository.RemoteMangaDownloadRepository
import app.reader.data.repository.MangaDownloadTaskState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class OfflineDownloadsViewModel(
    private val repository: RemoteMangaDownloadRepository,
) : ViewModel() {
    val downloads: StateFlow<List<DownloadedMangaBook>> = repository.observeDownloads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 0), emptyList())

    private val _deleting = MutableStateFlow(false)
    val deleting: StateFlow<Boolean> = _deleting

    val downloadTask: StateFlow<MangaDownloadTaskState?> = repository.taskState

    fun deleteChapter(bookId: String, chapterId: String) {
        if (_deleting.value) return
        viewModelScope.launch {
            _deleting.value = true
            repository.deleteChapter(bookId, chapterId)
            _deleting.value = false
        }
    }

    fun deleteBook(bookId: String) {
        if (_deleting.value) return
        viewModelScope.launch {
            _deleting.value = true
            repository.deleteBook(bookId)
            _deleting.value = false
        }
    }
}
