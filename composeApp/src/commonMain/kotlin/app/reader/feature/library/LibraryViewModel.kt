package app.reader.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.reader.core.FileVault
import app.reader.core.PickedFile
import app.reader.data.importer.ImportOrchestrator
import app.reader.data.repository.BookRepository
import app.reader.data.repository.MangaDownloadEnqueueResult
import app.reader.data.repository.MangaDownloadTaskState
import app.reader.data.repository.RemoteMangaDownloadRepository
import app.reader.data.repository.RemoteMangaUpdateRepository
import app.reader.data.db.entity.ChapterEntity
import app.reader.data.source.RemoteMangaSource
import app.reader.data.source.SourceImporter
import app.reader.data.source.SourceRegistry
import app.reader.domain.model.Book
import app.reader.domain.model.BookType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LibraryViewModel(
    private val repository: BookRepository,
    private val orchestrator: ImportOrchestrator,
    private val sourceRegistry: SourceRegistry,
    private val sourceImporter: SourceImporter,
    private val fileVault: FileVault,
    private val downloadRepository: RemoteMangaDownloadRepository,
    private val updateRepository: RemoteMangaUpdateRepository,
) : ViewModel() {

    val books: StateFlow<List<Book>> = repository.observeAllBooks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 0), emptyList())

    private val _importing = MutableStateFlow(false)
    val importing: StateFlow<Boolean> = _importing

    private val _updatingBookId = MutableStateFlow<String?>(null)
    val updatingBookId: StateFlow<String?> = _updatingBookId

    private val _downloadSelection = MutableStateFlow<RemoteMangaDownloadSelection?>(null)
    val downloadSelection: StateFlow<RemoteMangaDownloadSelection?> = _downloadSelection

    val downloadTask: StateFlow<MangaDownloadTaskState?> = downloadRepository.taskState

    val updateNotes = updateRepository.notes

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private val _briefFeedback = MutableStateFlow<String?>(null)
    val briefFeedback: StateFlow<String?> = _briefFeedback

    fun importFile(fileName: String, data: ByteArray) {
        viewModelScope.launch {
            _importing.value = true
            _error.value = null
            val result = orchestrator.import(fileName, data)
            result.onFailure { e ->
                _error.value = e.message ?: "导入失败"
            }
            _importing.value = false
        }
    }

    /** 批量导入多张图片为一本漫画 */
    fun importImages(files: List<PickedFile>) {
        if (files.isEmpty()) return
        viewModelScope.launch {
            _importing.value = true
            _error.value = null
            val pairs = files.map { it.name to it.data }
            // 用文件名的共同前缀作为书名，无共同前缀则用「未命名漫画」
            val folderName = deriveTitle(files.map { it.name })
            val result = orchestrator.importImages(pairs, folderName)
            result.onFailure { e ->
                _error.value = e.message ?: "导入失败"
            }
            _importing.value = false
        }
    }

    fun deleteBook(bookId: String) {
        val task = downloadTask.value
        if (task?.isRunning == true && task.bookId == bookId) {
            _error.value = "《${task.bookTitle}》正在后台缓存，请完成后再删除"
            return
        }
        viewModelScope.launch {
            // 删除文件和数据库记录
            downloadRepository.deleteBook(bookId)
            updateRepository.clear(bookId)
            fileVault.delete(bookId)
            repository.deleteBook(bookId)
        }
    }

    fun prepareOfflineDownload(book: Book) {
        if (!canDownload(book)) {
            _error.value = "本地导入和章节化小说已保存在设备，无需额外缓存"
            return
        }
        viewModelScope.launch {
            val chapters = repository.getChapters(book.id).sortedBy { it.index }
            if (chapters.isEmpty()) {
                _error.value = "当前作品没有可缓存章节"
            } else {
                _downloadSelection.value = RemoteMangaDownloadSelection(
                    book = book,
                    chapters = chapters,
                    downloadedChapterIds = downloadRepository.downloadedChapterIds(book.id),
                )
            }
        }
    }

    fun dismissOfflineDownload() {
        _downloadSelection.value = null
    }

    fun downloadChapters(book: Book, chapterIds: Set<String>) {
        val selection = _downloadSelection.value
        val chapters = selection?.chapters
            ?.filter { it.id in chapterIds && it.id !in selection.downloadedChapterIds }
            .orEmpty()
        if (chapters.isEmpty()) {
            _error.value = "请选择尚未缓存的章节"
            return
        }
        _downloadSelection.value = null
        _briefFeedback.value = when (downloadRepository.enqueueDownload(book, chapters)) {
            MangaDownloadEnqueueResult.STARTED -> "《${book.title}》已加入后台缓存"
            MangaDownloadEnqueueResult.ALREADY_RUNNING -> "已有漫画正在后台缓存，请稍后再试"
            MangaDownloadEnqueueResult.NO_CHAPTERS -> "请至少选择一个章节"
        }
    }

    fun checkRemoteMangaUpdates(book: Book) {
        if (!canCheckUpdates(book)) {
            _error.value = "只有在线漫画支持检查更新"
            return
        }
        if (_updatingBookId.value != null) return
        val source = sourceRegistry.byId(book.sourceId.orEmpty()) as? RemoteMangaSource
        if (source == null) {
            _error.value = "当前版本未注册这个在线漫画源"
            return
        }

        viewModelScope.launch {
            _updatingBookId.value = book.id
            _error.value = null
            val result = sourceImporter.updateRemoteMangaSnapshot(
                book = book,
                fetchContent = { sourceBook -> source.fetchContent(sourceBook) },
            )
            result.fold(
                onSuccess = { update ->
                    updateRepository.clear(book.id)
                    _error.value = if (update.addedChapters > 0) {
                        "《${book.title}》已追加 ${update.addedChapters} 个新章节"
                    } else {
                        "《${book.title}》暂无新章节"
                    }
                },
                onFailure = { error ->
                    _error.value = error.message ?: "检查更新失败，请稍后重试"
                },
            )
            _updatingBookId.value = null
        }
    }

    fun canCheckUpdates(book: Book): Boolean =
        book.type == BookType.REMOTE_MANGA &&
            !book.sourceId.isNullOrBlank() &&
            !book.sourceBookId.isNullOrBlank()

    fun canDownload(book: Book): Boolean = canCheckUpdates(book)

    /** 页面首帧只消费本地 books；Repository 会延迟后在应用级后台 Scope 中探测。 */
    fun onLibraryOpened(books: List<Book>) {
        updateRepository.enqueueCheck(books)
    }

    fun clearError() {
        _error.value = null
    }

    fun consumeBriefFeedback() {
        _briefFeedback.value = null
    }

    // 根据书籍类型判断打开方式
    fun isNovelType(book: Book): Boolean =
        book.type == BookType.TXT || book.type == BookType.EPUB

    suspend fun loadCoverBytes(relativePath: String): ByteArray? =
        fileVault.read(relativePath)
}

data class RemoteMangaDownloadSelection(
    val book: Book,
    val chapters: List<ChapterEntity>,
    val downloadedChapterIds: Set<String>,
)

/** 从文件名列表中提取共同前缀作为书名 */
private fun deriveTitle(names: List<String>): String {
    if (names.size == 1) return names.first().substringBeforeLast('.')
    val basenames = names.map { it.substringBeforeLast('.') }
    val prefix = basenames.reduce { acc, s -> acc.commonPrefixWith(s) }
    // 去除尾部的数字和分隔符
    val cleaned = prefix.trimEnd { it.isDigit() || it == '_' || it == '-' || it == ' ' }
    return cleaned.ifBlank { "未命名漫画" }
}
