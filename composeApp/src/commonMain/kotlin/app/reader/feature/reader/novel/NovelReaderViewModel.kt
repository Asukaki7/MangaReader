package app.reader.feature.reader.novel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.reader.core.FileVault
import app.reader.core.decodeNovelText
import app.reader.data.db.entity.ProgressEntity
import app.reader.data.importer.currentTimeMillis
import app.reader.data.repository.BookRepository
import app.reader.data.repository.NovelReaderPreferences
import app.reader.data.repository.NovelReaderPreferencesRepository
import app.reader.data.repository.ReaderDeviceControls
import app.reader.data.repository.ReaderDeviceControlsRepository
import app.reader.data.repository.ReadingExperienceRepository
import app.reader.domain.model.BookType
import app.reader.domain.model.NovelReaderTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val PROGRESS_SAVE_DELAY_MS = 500L
private const val FONT_STEP_SP = 1
private const val LINE_HEIGHT_STEP = 0.1f

data class NovelReaderUiState(
    val bookTitle: String = "",
    val text: String = "",
    val currentPage: Int = 0,
    val currentCharacterOffset: Int = 0,
    val hasKnownCharacterOffset: Boolean = false,
    val totalPages: Int = 0,
    val preferences: NovelReaderPreferences = NovelReaderPreferences(),
    val isCurrentPageBookmarked: Boolean = false,
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val deviceControls: ReaderDeviceControls = ReaderDeviceControls(),
)

class NovelReaderViewModel(
    private val bookId: String,
    private val repository: BookRepository,
    private val fileVault: FileVault,
    private val preferencesRepository: NovelReaderPreferencesRepository,
    private val readingExperienceRepository: ReadingExperienceRepository,
    private val deviceControlsRepository: ReaderDeviceControlsRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(NovelReaderUiState())
    val state: StateFlow<NovelReaderUiState> = _state.asStateFlow()

    private var saveJob: Job? = null
    private val bookmarkedPages = MutableStateFlow<Set<Int>>(emptySet())
    private var hasPendingProgressSave = false

    init {
        observePreferences()
        observeDeviceControls()
        observeBookmarks()
        loadBook()
    }

    private fun observePreferences() {
        viewModelScope.launch {
            preferencesRepository.observePreferences().collect { preferences ->
                _state.update { it.copy(preferences = preferences) }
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
                    text = "",
                    totalPages = 0,
                )
            }

            try {
                val book = repository.getBook(bookId) ?: run {
                    showLoadError("找不到这本书")
                    return@launch
                }
                if (book.type != BookType.TXT && book.type != BookType.EPUB) {
                    showLoadError("当前文件不是小说格式")
                    return@launch
                }

                val bytes = fileVault.read(book.filePath) ?: run {
                    showLoadError("找不到小说正文文件")
                    return@launch
                }
                val savedPage = repository.observeProgress(bookId).first()?.currentPage ?: 0
                val decodedText = decodeNovelText(bytes).text.normalizeNovelText()
                if (decodedText.isBlank()) {
                    showLoadError("没有可显示的正文")
                    return@launch
                }
                _state.update {
                    it.copy(
                        bookTitle = book.title,
                        text = decodedText,
                        currentPage = savedPage,
                        isCurrentPageBookmarked = savedPage in bookmarkedPages.value,
                        hasKnownCharacterOffset = false,
                        isLoading = false,
                        errorMessage = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showLoadError(e.message ?: "小说加载失败，请重试")
            }
        }
    }

    fun retryLoad() {
        loadBook()
    }

    private fun showLoadError(message: String) {
        _state.update {
            it.copy(
                isLoading = false,
                errorMessage = message,
                text = "",
                totalPages = 0,
            )
        }
    }

    fun onPageCountChanged(totalPages: Int) {
        val pageCount = totalPages.coerceAtLeast(0)
        _state.update { state ->
            val safePage = state.currentPage.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
            state.copy(
                totalPages = pageCount,
                currentPage = safePage,
                isCurrentPageBookmarked = safePage in bookmarkedPages.value,
            )
        }
    }

    fun onPageChanged(page: Int, characterOffset: Int? = null) {
        val totalPages = _state.value.totalPages
        val safePage = page.coerceIn(0, (totalPages - 1).coerceAtLeast(0))
        val safeOffset = characterOffset?.coerceIn(0, _state.value.text.length)
        _state.update {
            it.copy(
                currentPage = safePage,
                currentCharacterOffset = safeOffset ?: it.currentCharacterOffset,
                hasKnownCharacterOffset = safeOffset != null,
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

    fun increaseFontSize() {
        val next = _state.value.preferences.fontSizeSp + FONT_STEP_SP
        viewModelScope.launch { preferencesRepository.setFontSize(next) }
    }

    fun decreaseFontSize() {
        val next = _state.value.preferences.fontSizeSp - FONT_STEP_SP
        viewModelScope.launch { preferencesRepository.setFontSize(next) }
    }

    fun increaseLineHeight() {
        val next = _state.value.preferences.lineHeightMultiplier + LINE_HEIGHT_STEP
        viewModelScope.launch { preferencesRepository.setLineHeight(next) }
    }

    fun decreaseLineHeight() {
        val next = _state.value.preferences.lineHeightMultiplier - LINE_HEIGHT_STEP
        viewModelScope.launch { preferencesRepository.setLineHeight(next) }
    }

    fun setTheme(theme: NovelReaderTheme) {
        viewModelScope.launch { preferencesRepository.setTheme(theme) }
    }

    override fun onCleared() {
        flushProgress()
        super.onCleared()
    }
}

private fun String.normalizeNovelText(): String =
    replace("\r\n", "\n")
        .replace('\r', '\n')
        .removePrefix("\uFEFF")
        .trim()
