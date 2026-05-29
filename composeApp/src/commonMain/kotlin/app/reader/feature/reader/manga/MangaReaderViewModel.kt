package app.reader.feature.reader.manga

import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.reader.core.FileVault
import app.reader.core.PdfPageRenderer
import app.reader.core.createPdfRenderer
import app.reader.data.db.entity.ProgressEntity
import app.reader.data.importer.currentTimeMillis
import app.reader.data.repository.BookRepository
import app.reader.data.repository.MangaReaderPreferencesRepository
import app.reader.data.repository.ReaderDeviceControls
import app.reader.data.repository.ReaderDeviceControlsRepository
import app.reader.data.repository.ReadingExperienceRepository
import app.reader.domain.model.BookType
import app.reader.domain.model.MangaReadingMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PROGRESS_SAVE_DELAY_MS = 500L

data class MangaReaderUiState(
    val bookTitle: String = "",
    val currentPage: Int = 0,
    val totalPages: Int = 0,
    val isRtl: Boolean = false,
    val readingMode: MangaReadingMode = MangaReadingMode.HORIZONTAL,
    val defaultReadingMode: MangaReadingMode = MangaReadingMode.HORIZONTAL,
    val hasBookModeOverride: Boolean = false,
    val isCurrentPageBookmarked: Boolean = false,
    val isChromeVisible: Boolean = true,
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val deviceControls: ReaderDeviceControls = ReaderDeviceControls(),
    // IMAGE_FOLDER / CBZ: 绝对路径列表；PDF: 为空，走 renderPdfPage
    val imagePaths: List<String> = emptyList(),
    val isPdf: Boolean = false,
)

class MangaReaderViewModel(
    private val bookId: String,
    private val repository: BookRepository,
    private val fileVault: FileVault,
    private val preferencesRepository: MangaReaderPreferencesRepository,
    private val readingExperienceRepository: ReadingExperienceRepository,
    private val deviceControlsRepository: ReaderDeviceControlsRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(MangaReaderUiState())
    val state: StateFlow<MangaReaderUiState> = _state.asStateFlow()

    private var pdfRenderer: PdfPageRenderer? = null
    private var saveJob: Job? = null
    private val bookmarkedPages = MutableStateFlow<Set<Int>>(emptySet())
    private var hasPendingProgressSave = false

    // 记录需要恢复的初始页码，供 Screen 层读取一次
    private val _savedPage = MutableStateFlow(0)
    val savedPage: StateFlow<Int> = _savedPage.asStateFlow()

    init {
        observeReaderPreferences()
        observeDeviceControls()
        observeBookmarks()
        loadBook()
    }

    private fun observeReaderPreferences() {
        viewModelScope.launch {
            preferencesRepository.observePreferences().collect { preferences ->
                _state.update {
                    it.copy(
                        readingMode = preferences.modeFor(bookId),
                        defaultReadingMode = preferences.defaultMode,
                        hasBookModeOverride = preferences.bookModes.containsKey(bookId),
                    )
                }
            }
        }
    }

    private fun observeDeviceControls() {
        viewModelScope.launch {
            deviceControlsRepository.observePreferences().collect { controls ->
                _state.update { it.copy(deviceControls = controls) }
            }
        }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch { deviceControlsRepository.setKeepScreenOn(enabled) }
    }

    fun setBrightnessOverrideEnabled(enabled: Boolean) {
        viewModelScope.launch { deviceControlsRepository.setBrightnessOverrideEnabled(enabled) }
    }

    fun setBrightness(value: Float) {
        viewModelScope.launch { deviceControlsRepository.setBrightness(value) }
    }

    private fun observeBookmarks() {
        viewModelScope.launch {
            readingExperienceRepository.observeBookmarks(bookId).collect { bookmarks ->
                val pages = bookmarks.map { it.page }.toSet()
                bookmarkedPages.value = pages
                _state.update { state ->
                    state.copy(isCurrentPageBookmarked = state.currentPage in pages)
                }
            }
        }
    }

    private fun loadBook() {
        viewModelScope.launch {
            _state.update {
                it.copy(
                    isLoading = true,
                    errorMessage = null,
                    totalPages = 0,
                    imagePaths = emptyList(),
                    isPdf = false,
                )
            }
            val book = repository.getBook(bookId) ?: run {
                showLoadError("找不到这本书")
                return@launch
            }

            try {
                _state.update { it.copy(bookTitle = book.title) }

                // 恢复阅读进度
                val progress = repository.observeProgress(bookId).first()
                val savedCurrentPage = progress?.currentPage ?: 0

                when (book.type) {
                    BookType.PDF -> loadPdf(savedCurrentPage)
                    BookType.IMAGE_FOLDER, BookType.CBZ -> loadImages(savedCurrentPage)
                    else -> showLoadError("当前文件不是漫画格式")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showLoadError(e.message ?: "漫画加载失败，请重试")
            }
        }
    }

    private suspend fun loadImages(savedCurrentPage: Int) {
        val files = fileVault.list(bookId)
            .filter { it.contains("page_") }
            .sorted()
            .map { fileVault.absolutePath("$bookId/$it") }

        if (files.isEmpty()) {
            showLoadError("找不到可显示的图片页面")
            return
        }

        val startPage = savedCurrentPage.coerceIn(0, (files.size - 1).coerceAtLeast(0))
        _savedPage.value = startPage
        _state.update {
            it.copy(
                imagePaths = files,
                totalPages = files.size,
                currentPage = startPage,
                isCurrentPageBookmarked = startPage in bookmarkedPages.value,
                isPdf = false,
                isLoading = false,
                errorMessage = null,
            )
        }
    }

    private suspend fun loadPdf(savedCurrentPage: Int) {
        val data = withContext(Dispatchers.Default) {
            fileVault.read("$bookId/source.pdf")
        } ?: run {
            showLoadError("找不到 PDF 源文件")
            return
        }

        val renderer = withContext(Dispatchers.Default) {
            createPdfRenderer(data)
        } ?: run {
            showLoadError("PDF 文件无法打开")
            return
        }

        pdfRenderer = renderer
        val pageCount = renderer.pageCount
        if (pageCount <= 0) {
            renderer.close()
            pdfRenderer = null
            showLoadError("PDF 没有可显示的页面")
            return
        }
        val startPage = savedCurrentPage.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
        _savedPage.value = startPage
        _state.update {
            it.copy(
                totalPages = pageCount,
                currentPage = startPage,
                isCurrentPageBookmarked = startPage in bookmarkedPages.value,
                isPdf = true,
                isLoading = false,
                errorMessage = null,
            )
        }
    }

    /** 按需渲染 PDF 单页，由 Composable 层调用 */
    suspend fun renderPdfPage(pageIndex: Int, width: Int): ImageBitmap? =
        withContext(Dispatchers.Default) {
            try {
                pdfRenderer?.renderPage(pageIndex, width)
            } catch (_: Exception) {
                null
            }
        }

    fun retryLoad() {
        pdfRenderer?.close()
        pdfRenderer = null
        loadBook()
    }

    private fun showLoadError(message: String) {
        _state.update {
            it.copy(
                isLoading = false,
                errorMessage = message,
                totalPages = 0,
                imagePaths = emptyList(),
                isPdf = false,
            )
        }
    }

    /** Pager 翻页回调，防抖 500ms 写入进度 */
    fun onPageChanged(page: Int) {
        val safePage = page.coerceIn(0, (_state.value.totalPages - 1).coerceAtLeast(0))
        _state.update {
            it.copy(
                currentPage = safePage,
                isCurrentPageBookmarked = safePage in bookmarkedPages.value,
            )
        }
        hasPendingProgressSave = true
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(PROGRESS_SAVE_DELAY_MS)
            persistReadingPosition(safePage)
        }
    }

    fun flushProgress() {
        if (!hasPendingProgressSave) return
        val page = _state.value.currentPage
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            persistReadingPosition(page)
        }
    }

    fun closeReader(onClosed: () -> Unit) {
        if (!hasPendingProgressSave) {
            onClosed()
            return
        }

        val page = _state.value.currentPage
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            runCatching { persistReadingPosition(page) }
            onClosed()
        }
    }

    private suspend fun persistReadingPosition(page: Int) {
        val totalPages = _state.value.totalPages
        if (totalPages <= 0) return

        val safePage = page.coerceIn(0, (totalPages - 1).coerceAtLeast(0))
        val timestamp = currentTimeMillis()
        repository.updateProgress(
            ProgressEntity(
                bookId = bookId,
                currentPage = safePage,
                totalPages = totalPages,
                lastReadAt = timestamp,
            )
        )
        readingExperienceRepository.recordReadingPosition(
            bookId = bookId,
            page = safePage,
            timestamp = timestamp,
        )
        hasPendingProgressSave = false
    }

    fun toggleBookmark() {
        val page = _state.value.currentPage
        viewModelScope.launch {
            readingExperienceRepository.toggleBookmark(
                bookId = bookId,
                page = page,
                note = "第 ${page + 1} 页",
                createdAt = currentTimeMillis(),
            )
        }
    }

    fun toggleChrome() {
        _state.update { it.copy(isChromeVisible = !it.isChromeVisible) }
    }

    fun toggleDirection() {
        _state.update { it.copy(isRtl = !it.isRtl) }
    }

    fun selectReadingMode(mode: MangaReadingMode) {
        viewModelScope.launch {
            preferencesRepository.setBookMode(bookId, mode)
        }
    }

    fun useDefaultReadingMode() {
        viewModelScope.launch {
            preferencesRepository.clearBookMode(bookId)
        }
    }

    override fun onCleared() {
        flushProgress()
        super.onCleared()
        pdfRenderer?.close()
        pdfRenderer = null
    }
}
