package app.reader.feature.reader.novel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.reader.core.FileVault
import app.reader.core.decodeNovelText
import app.reader.data.db.entity.ChapterEntity
import app.reader.data.db.entity.ProgressEntity
import app.reader.data.importer.currentTimeMillis
import app.reader.data.repository.BookRepository
import app.reader.data.repository.NovelReaderPreferences
import app.reader.data.repository.NovelReaderPreferencesRepository
import app.reader.data.repository.ReaderDeviceControls
import app.reader.data.repository.ReaderDeviceControlsRepository
import app.reader.data.repository.ReaderBookmark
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
private const val LAST_PAGE_REQUEST = Int.MAX_VALUE

data class NovelChapterTocItem(
    val id: String,
    val title: String,
    val index: Int,
)

data class NovelReaderUiState(
    val bookTitle: String = "",
    val text: String = "",
    val currentPage: Int = 0,
    val currentCharacterOffset: Int = 0,
    val hasKnownCharacterOffset: Boolean = false,
    val totalPages: Int = 0,
    val currentChapterId: String? = null,
    val currentChapterTitle: String = "",
    val currentChapterIndex: Int = 0,
    val chapterCount: Int = 1,
    val chapterToc: List<NovelChapterTocItem> = emptyList(),
    val shouldOpenAtChapterEnd: Boolean = false,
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
    private var chapterEntities: List<ChapterEntity> = emptyList()
    private var latestBookmarks: List<ReaderBookmark> = emptyList()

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
                latestBookmarks = bookmarks
                updateBookmarkState()
            }
        }
    }

    private fun loadBook() {
        viewModelScope.launch {
            chapterEntities = emptyList()
            _state.update {
                it.copy(
                    isLoading = true,
                    errorMessage = null,
                    text = "",
                    totalPages = 0,
                    currentChapterId = null,
                    currentChapterTitle = "",
                    currentChapterIndex = 0,
                    chapterCount = 1,
                    chapterToc = emptyList(),
                    shouldOpenAtChapterEnd = false,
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

                val savedProgress = repository.observeProgress(bookId).first()
                chapterEntities = repository.getChapters(bookId)
                if (chapterEntities.isNotEmpty()) {
                    val savedChapterId = savedProgress?.chapterId
                    val savedChapterIndex = savedChapterId
                        ?.let { chapterId -> chapterEntities.indexOfFirst { it.id == chapterId } }
                        ?.takeIf { it >= 0 }
                        ?: 0
                    val savedPage = if (chapterEntities.getOrNull(savedChapterIndex)?.id == savedChapterId) {
                        savedProgress?.currentPage ?: 0
                    } else {
                        0
                    }
                    loadChapterText(
                        bookTitle = book.title,
                        chapterIndex = savedChapterIndex,
                        initialPage = savedPage,
                    )
                    return@launch
                }

                val savedPage = savedProgress?.currentPage ?: 0
                val decodedText = readNovelText(book.filePath, "找不到小说正文文件")
                if (decodedText.isBlank()) {
                    showLoadError("没有可显示的正文")
                    return@launch
                }
                _state.update {
                    it.copy(
                        bookTitle = book.title,
                        text = decodedText,
                        currentPage = savedPage,
                        currentChapterId = null,
                        currentChapterTitle = "",
                        currentChapterIndex = 0,
                        chapterCount = 1,
                        chapterToc = emptyList(),
                        shouldOpenAtChapterEnd = false,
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

    private suspend fun loadChapterText(
        bookTitle: String,
        chapterIndex: Int,
        initialPage: Int,
    ) {
        val chapter = chapterEntities.getOrNull(chapterIndex)
            ?: error("找不到小说章节")
        val decodedText = readNovelText(chapter.filePath, "找不到章节正文文件")
        if (decodedText.isBlank()) {
            error("章节正文为空")
        }

        val shouldOpenAtChapterEnd = initialPage == LAST_PAGE_REQUEST
        val startPage = if (shouldOpenAtChapterEnd) 0 else initialPage.coerceAtLeast(0)
        _state.update {
            it.copy(
                bookTitle = bookTitle,
                text = decodedText,
                currentPage = startPage,
                currentCharacterOffset = 0,
                hasKnownCharacterOffset = false,
                totalPages = 0,
                currentChapterId = chapter.id,
                currentChapterTitle = chapter.title,
                currentChapterIndex = chapterIndex,
                chapterCount = chapterEntities.size.coerceAtLeast(1),
                chapterToc = chapterEntities.toTocItems(),
                shouldOpenAtChapterEnd = shouldOpenAtChapterEnd,
                isLoading = false,
                errorMessage = null,
            )
        }
        updateBookmarkState()
    }

    private suspend fun readNovelText(path: String, missingMessage: String): String {
        val bytes = fileVault.read(path) ?: error(missingMessage)
        return decodeNovelText(bytes).text.normalizeNovelText()
    }

    private fun switchChapterBy(delta: Int, initialPage: Int = 0) {
        switchChapterTo(
            targetIndex = _state.value.currentChapterIndex + delta,
            initialPage = initialPage,
        )
    }

    private fun switchChapterTo(targetIndex: Int, initialPage: Int) {
        if (targetIndex !in chapterEntities.indices) return
        if (targetIndex == _state.value.currentChapterIndex) return

        viewModelScope.launch {
            val previousPage = _state.value.currentPage
            val bookTitle = _state.value.bookTitle
            saveJob?.cancel()
            runCatching { persistReadingPosition(previousPage) }
            _state.update {
                it.copy(
                    isLoading = true,
                    errorMessage = null,
                    text = "",
                    totalPages = 0,
                    currentPage = if (initialPage == LAST_PAGE_REQUEST) 0 else initialPage.coerceAtLeast(0),
                    currentCharacterOffset = 0,
                    hasKnownCharacterOffset = false,
                    shouldOpenAtChapterEnd = initialPage == LAST_PAGE_REQUEST,
                )
            }
            try {
                loadChapterText(
                    bookTitle = bookTitle,
                    chapterIndex = targetIndex,
                    initialPage = initialPage,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showLoadError(e.message ?: "章节加载失败，请重试")
            }
        }
    }

    private fun updateBookmarkState() {
        val currentState = _state.value
        val pages = latestBookmarks
            .filter { it.chapterId == currentState.currentChapterId }
            .map { it.page }
            .toSet()
        bookmarkedPages.value = pages
        _state.update { state ->
            state.copy(isCurrentPageBookmarked = state.currentPage in pages)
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
                shouldOpenAtChapterEnd = false,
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
                shouldOpenAtChapterEnd = false,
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
                chapterId = _state.value.currentChapterId,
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
        val currentState = _state.value
        val page = currentState.currentPage
        val chapterTitle = currentState.currentChapterTitle
        viewModelScope.launch {
            readingExperienceRepository.toggleBookmark(
                bookId = bookId,
                chapterId = currentState.currentChapterId,
                page = page,
                note = if (chapterTitle.isBlank()) {
                    "第 ${page + 1} 页"
                } else {
                    "$chapterTitle · 第 ${page + 1} 页"
                },
                createdAt = currentTimeMillis(),
            )
        }
    }

    fun goToPreviousChapter() {
        switchChapterBy(-1)
    }

    fun goToNextChapter() {
        switchChapterBy(1)
    }

    fun goToPreviousChapterFromPageBoundary() {
        switchChapterBy(-1, initialPage = LAST_PAGE_REQUEST)
    }

    fun goToNextChapterFromPageBoundary() {
        switchChapterBy(1)
    }

    fun goToChapter(index: Int) {
        switchChapterTo(targetIndex = index, initialPage = 0)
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

private fun List<ChapterEntity>.toTocItems(): List<NovelChapterTocItem> =
    mapIndexed { index, chapter ->
        NovelChapterTocItem(
            id = chapter.id,
            title = chapter.title.ifBlank { "第 ${index + 1} 章" },
            index = index,
        )
    }
