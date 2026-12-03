package app.reader.feature.reader.manga

import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.reader.core.FileVault
import app.reader.core.PdfPageRenderer
import app.reader.core.createPdfRenderer
import app.reader.data.db.entity.ChapterEntity
import app.reader.data.db.entity.ProgressEntity
import app.reader.data.importer.currentTimeMillis
import app.reader.data.repository.BookRepository
import app.reader.data.repository.MangaReaderPreferencesRepository
import app.reader.data.repository.ReaderDeviceControls
import app.reader.data.repository.ReaderDeviceControlsRepository
import app.reader.data.repository.ReaderBookmark
import app.reader.data.repository.ReadingExperienceRepository
import app.reader.data.source.RemoteMangaImageCacheKey
import app.reader.data.source.RemoteMangaImageLoader
import app.reader.data.source.RemoteMangaManifestKey
import app.reader.data.source.RemoteMangaManifestRepository
import app.reader.data.source.RemoteMangaPage
import app.reader.data.source.RemoteMangaSource
import app.reader.data.source.SourceRegistry
import app.reader.domain.model.Book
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
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PROGRESS_SAVE_DELAY_MS = 500L
private const val LAST_PAGE_REQUEST = Int.MAX_VALUE
private const val NEXT_CHAPTER_WARMUP_DISTANCE = 3

data class MangaChapterTocItem(
    val id: String,
    val title: String,
    val index: Int,
    val pageCount: Int,
)

data class MangaReaderUiState(
    val bookTitle: String = "",
    val currentPage: Int = 0,
    val totalPages: Int = 0,
    val currentChapterId: String? = null,
    val currentChapterTitle: String = "",
    val currentChapterIndex: Int = 0,
    val chapterCount: Int = 1,
    val chapterToc: List<MangaChapterTocItem> = emptyList(),
    val isRtl: Boolean = false,
    val readingMode: MangaReadingMode = MangaReadingMode.HORIZONTAL,
    val defaultReadingMode: MangaReadingMode = MangaReadingMode.HORIZONTAL,
    val hasBookModeOverride: Boolean = false,
    val isCurrentPageBookmarked: Boolean = false,
    val isChromeVisible: Boolean = true,
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val deviceControls: ReaderDeviceControls = ReaderDeviceControls(),
    // IMAGE_FOLDER / CBZ: 绝对路径列表；REMOTE_MANGA: remotePages；PDF: 二者为空，走 renderPdfPage。
    val imagePaths: List<String> = emptyList(),
    val remotePages: List<RemoteMangaPage> = emptyList(),
    val isPdf: Boolean = false,
)

class MangaReaderViewModel(
    private val bookId: String,
    private val repository: BookRepository,
    private val fileVault: FileVault,
    private val sourceRegistry: SourceRegistry,
    private val remoteImageLoader: RemoteMangaImageLoader,
    private val remoteManifestRepository: RemoteMangaManifestRepository,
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
    private var chapterEntities: List<ChapterEntity> = emptyList()
    private var latestBookmarks: List<ReaderBookmark> = emptyList()
    private var currentBook: Book? = null
    private var remotePrefetchJob: Job? = null
    private var chapterLoadJob: Job? = null
    private val warmedNextChapterKeys = mutableSetOf<String>()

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
                latestBookmarks = bookmarks
                updateBookmarkState()
            }
        }
    }

    private fun loadBook() {
        viewModelScope.launch {
            chapterLoadJob?.cancel()
            remotePrefetchJob?.cancel()
            warmedNextChapterKeys.clear()
            chapterEntities = emptyList()
            _state.update {
                it.copy(
                    isLoading = true,
                    errorMessage = null,
                    totalPages = 0,
                    currentChapterId = null,
                    currentChapterTitle = "",
                    currentChapterIndex = 0,
                    chapterCount = 1,
                    chapterToc = emptyList(),
                    imagePaths = emptyList(),
                    remotePages = emptyList(),
                    isPdf = false,
                )
            }
            val book = repository.getBook(bookId) ?: run {
                showLoadError("找不到这本书")
                return@launch
            }

            try {
                currentBook = book
                _state.update { it.copy(bookTitle = book.title) }

                // 恢复阅读进度
                val progress = repository.observeProgress(bookId).first()
                val savedCurrentPage = progress?.currentPage ?: 0
                chapterEntities = repository.getChapters(bookId)
                if (chapterEntities.isNotEmpty() && book.type != BookType.PDF) {
                    val savedChapterId = progress?.chapterId
                    val savedChapterIndex = savedChapterId
                        ?.let { chapterId -> chapterEntities.indexOfFirst { it.id == chapterId } }
                        ?.takeIf { it >= 0 }
                        ?: 0
                    val savedPage = if (chapterEntities.getOrNull(savedChapterIndex)?.id == savedChapterId) {
                        savedCurrentPage
                    } else {
                        0
                    }
                    loadChapterImages(
                        book = book,
                        chapterIndex = savedChapterIndex,
                        initialPage = savedPage,
                    )
                    return@launch
                }

                when (book.type) {
                    BookType.PDF -> loadPdf(savedCurrentPage)
                    BookType.IMAGE_FOLDER, BookType.CBZ -> loadImages(savedCurrentPage)
                    BookType.REMOTE_MANGA -> showLoadError("远程漫画缺少章节目录")
                    else -> showLoadError("当前文件不是漫画格式")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showLoadError(e.message ?: "漫画加载失败，请重试")
            }
        }
    }

    private suspend fun loadChapterImages(
        book: Book,
        chapterIndex: Int,
        initialPage: Int,
    ) {
        val chapter = chapterEntities.getOrNull(chapterIndex)
            ?: error("找不到漫画章节")

        val remotePages = if (book.type == BookType.REMOTE_MANGA) {
            loadRemoteChapterPages(book, chapter)
        } else {
            emptyList()
        }
        val files = if (book.type == BookType.REMOTE_MANGA) {
            emptyList()
        } else {
            chapterImagePaths(chapter.filePath)
        }
        val pageCount = if (book.type == BookType.REMOTE_MANGA) remotePages.size else files.size
        if (pageCount <= 0) {
            error("章节没有可显示的图片页面")
        }

        val startPage = initialPage.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
        _savedPage.value = startPage
        _state.update {
            it.copy(
                bookTitle = book.title,
                imagePaths = files,
                remotePages = remotePages,
                totalPages = pageCount,
                currentPage = startPage,
                currentChapterId = chapter.id,
                currentChapterTitle = chapter.title,
                currentChapterIndex = chapterIndex,
                chapterCount = chapterEntities.size.coerceAtLeast(1),
                chapterToc = chapterEntities.toTocItems(),
                isCurrentPageBookmarked = startPage in bookmarkedPages.value,
                isPdf = false,
                isLoading = false,
                errorMessage = null,
            )
        }
        updateBookmarkState()
        if (book.type == BookType.REMOTE_MANGA) {
            scheduleRemotePrefetch(startPage)
            scheduleNextChapterWarmupIfNeeded(startPage)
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
                remotePages = emptyList(),
                totalPages = files.size,
                currentPage = startPage,
                currentChapterId = null,
                currentChapterTitle = "",
                currentChapterIndex = 0,
                chapterCount = 1,
                chapterToc = emptyList(),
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
                currentChapterId = null,
                currentChapterTitle = "",
                currentChapterIndex = 0,
                chapterCount = 1,
                chapterToc = emptyList(),
                imagePaths = emptyList(),
                remotePages = emptyList(),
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
                currentChapterId = null,
                currentChapterTitle = "",
                currentChapterIndex = 0,
                chapterCount = 1,
                chapterToc = emptyList(),
                imagePaths = emptyList(),
                remotePages = emptyList(),
                isPdf = false,
            )
        }
    }

    private suspend fun chapterImagePaths(directory: String): List<String> =
        fileVault.list(directory)
            .filter { it.contains("page_") }
            .sorted()
            .map { fileVault.absolutePath("$directory/$it") }

    private suspend fun loadRemoteChapterPages(book: Book, chapter: ChapterEntity): List<RemoteMangaPage> {
        val manifestKey = remoteManifestKey(book, chapter)
        val cachedPages = remoteManifestRepository.read(manifestKey)
        if (cachedPages != null) {
            refreshRemoteChapterManifest(book, chapter, manifestKey)
            return cachedPages
        }
        return remoteManifestRepository.refresh(manifestKey) {
            fetchRemoteChapterPages(book, chapter)
        }
    }

    private suspend fun fetchRemoteChapterPages(book: Book, chapter: ChapterEntity): List<RemoteMangaPage> {
        val sourceId = book.sourceId ?: error("远程漫画缺少来源信息")
        val sourceBookId = book.sourceBookId ?: error("远程漫画缺少源站书籍标识")
        val source = sourceRegistry.byId(sourceId) as? RemoteMangaSource
            ?: error("当前版本未注册远程漫画源：$sourceId")
        return source.loadRemoteMangaPages(
            sourceBookId = sourceBookId,
            sourceChapterId = chapter.filePath,
        )
    }

    private fun refreshRemoteChapterManifest(
        book: Book,
        chapter: ChapterEntity,
        manifestKey: RemoteMangaManifestKey,
    ) {
        chapterLoadJob?.cancel()
        chapterLoadJob = viewModelScope.launch {
            val pages = try {
                remoteManifestRepository.refresh(manifestKey) {
                    fetchRemoteChapterPages(book, chapter)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                warmedNextChapterKeys.remove(manifestKey.relativePath)
                return@launch
            }
            _state.update { state ->
                if (state.currentChapterId != chapter.id || pages.isEmpty()) {
                    state
                } else {
                    val safePage = state.currentPage.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
                    state.copy(
                        remotePages = pages,
                        totalPages = pages.size,
                        currentPage = safePage,
                        isCurrentPageBookmarked = safePage in bookmarkedPages.value,
                    )
                }
            }
            scheduleRemotePrefetch(_state.value.currentPage)
        }
    }

    suspend fun loadRemotePage(pageIndex: Int): ImageBitmap? {
        val (key, page) = resolveRemotePage(pageIndex) ?: return null
        return remoteImageLoader.load(key, page.request)
    }

    internal suspend fun loadRemotePageFile(pageIndex: Int, forceRefresh: Boolean): String? {
        val (key, page) = resolveRemotePage(pageIndex) ?: return null
        return remoteImageLoader.loadFilePath(key, page.request, forceRefresh)
    }

    private fun resolveRemotePage(pageIndex: Int): Pair<RemoteMangaImageCacheKey, RemoteMangaPage>? {
        val currentState = _state.value
        val book = currentBook ?: return null
        val chapter = currentRemoteChapter(currentState) ?: return null
        val page = currentState.remotePages.getOrNull(pageIndex) ?: return null
        val key = remoteImageCacheKey(book, chapter, page) ?: return null
        return key to page
    }

    private fun remoteImageCacheKey(
        book: Book,
        chapter: ChapterEntity,
        page: RemoteMangaPage,
    ): RemoteMangaImageCacheKey? {
        val sourceId = book.sourceId?.takeIf { it.isNotBlank() } ?: return null
        val sourceBookId = book.sourceBookId?.takeIf { it.isNotBlank() } ?: return null
        val chapterId = chapter.filePath.takeIf { it.isNotBlank() } ?: chapter.id
        return RemoteMangaImageCacheKey(
            sourceId = sourceId,
            sourceBookId = sourceBookId,
            chapterId = chapterId,
            pageId = page.id,
            fileName = page.fileName,
        )
    }

    private fun remoteManifestKey(book: Book, chapter: ChapterEntity): RemoteMangaManifestKey =
        remoteManifestKeyOrNull(book, chapter) ?: error("远程漫画缺少缓存键")

    private fun remoteManifestKeyOrNull(book: Book, chapter: ChapterEntity): RemoteMangaManifestKey? {
        val sourceId = book.sourceId?.takeIf { it.isNotBlank() } ?: return null
        val sourceBookId = book.sourceBookId?.takeIf { it.isNotBlank() } ?: return null
        val chapterId = chapter.filePath.takeIf { it.isNotBlank() } ?: return null
        return RemoteMangaManifestKey(
            sourceId = sourceId,
            sourceBookId = sourceBookId,
            chapterId = chapterId,
        )
    }

    private fun currentRemoteChapter(state: MangaReaderUiState): ChapterEntity? =
        chapterEntities
            .getOrNull(state.currentChapterIndex)
            ?.takeIf { it.id == state.currentChapterId }

    private fun scheduleRemotePrefetch(page: Int) {
        val snapshot = _state.value
        val book = currentBook ?: return
        val chapter = currentRemoteChapter(snapshot) ?: return
        if (snapshot.remotePages.isEmpty()) return

        val indexes = remotePrefetchPageIndexes(
            currentPage = page,
            totalPages = snapshot.totalPages,
            readingMode = snapshot.readingMode,
        )
        if (indexes.isEmpty()) return

        remotePrefetchJob?.cancel()
        remotePrefetchJob = viewModelScope.launch {
            indexes.mapNotNull { index ->
                val remotePage = snapshot.remotePages.getOrNull(index) ?: return@mapNotNull null
                val cacheKey = remoteImageCacheKey(book, chapter, remotePage) ?: return@mapNotNull null
                launch {
                    try {
                        remoteImageLoader.prefetch(cacheKey, remotePage.request)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // 预取失败不打断当前阅读，真实展示页仍会按需重试。
                    }
                }
            }.joinAll()
        }
    }

    private fun scheduleNextChapterWarmupIfNeeded(page: Int) {
        val snapshot = _state.value
        if (
            snapshot.remotePages.isEmpty() ||
            !shouldWarmNextRemoteChapter(page, snapshot.totalPages)
        ) {
            return
        }

        val book = currentBook ?: return
        val nextChapter = chapterEntities.getOrNull(snapshot.currentChapterIndex + 1) ?: return
        val manifestKey = remoteManifestKeyOrNull(book, nextChapter) ?: return
        if (!warmedNextChapterKeys.add(manifestKey.relativePath)) return

        viewModelScope.launch {
            val pages = remoteManifestRepository.read(manifestKey) ?: try {
                remoteManifestRepository.refresh(manifestKey) {
                    fetchRemoteChapterPages(book, nextChapter)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return@launch
            }

            pages.take(2).mapNotNull { remotePage ->
                val cacheKey = remoteImageCacheKey(book, nextChapter, remotePage) ?: return@mapNotNull null
                launch {
                    try {
                        remoteImageLoader.prefetch(cacheKey, remotePage.request)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // 下一章预热失败时仍保留按需加载路径。
                    }
                }
            }.joinAll()
        }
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

        chapterLoadJob?.cancel()
        chapterLoadJob = viewModelScope.launch {
            val previousPage = _state.value.currentPage
            val book = currentBook ?: run {
                showLoadError("找不到这本书")
                return@launch
            }
            saveJob?.cancel()
            remotePrefetchJob?.cancel()
            runCatching { persistReadingPosition(previousPage) }
            _state.update { state ->
                if (book.type == BookType.REMOTE_MANGA) {
                    // 远程章节切换时保留当前边界页，等新章节 manifest 就绪后再整体替换页面列表。
                    state.copy(errorMessage = null)
                } else {
                    state.copy(
                        isLoading = true,
                        errorMessage = null,
                        totalPages = 0,
                        currentPage = initialPage.coerceAtLeast(0),
                        imagePaths = emptyList(),
                        remotePages = emptyList(),
                        isPdf = false,
                    )
                }
            }
            try {
                loadChapterImages(
                    book = book,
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
        scheduleRemotePrefetch(safePage)
        scheduleNextChapterWarmupIfNeeded(safePage)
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
        chapterLoadJob?.cancel()
        remotePrefetchJob?.cancel()
        super.onCleared()
        pdfRenderer?.close()
        pdfRenderer = null
    }
}

private fun List<ChapterEntity>.toTocItems(): List<MangaChapterTocItem> =
    mapIndexed { index, chapter ->
        MangaChapterTocItem(
            id = chapter.id,
            title = chapter.title.ifBlank { "第 ${index + 1} 章" },
            index = index,
            pageCount = chapter.pageCount,
        )
    }

internal fun remotePrefetchPageIndexes(
    currentPage: Int,
    totalPages: Int,
    readingMode: MangaReadingMode,
): List<Int> {
    if (totalPages <= 0) return emptyList()
    val candidates = when (readingMode) {
        MangaReadingMode.HORIZONTAL -> listOf(currentPage + 1, currentPage + 2, currentPage - 1)
        MangaReadingMode.VERTICAL -> listOf(currentPage + 1, currentPage + 2, currentPage + 3, currentPage - 1)
        MangaReadingMode.DOUBLE_PAGE -> {
            val nextSpreadStart = ((currentPage / 2) + 1) * 2
            listOf(nextSpreadStart, nextSpreadStart + 1, currentPage - 1)
        }
    }
    return candidates
        .filter { it in 0 until totalPages && it != currentPage }
        .distinct()
}

internal fun shouldWarmNextRemoteChapter(currentPage: Int, totalPages: Int): Boolean =
    totalPages > 0 && currentPage >= (totalPages - NEXT_CHAPTER_WARMUP_DISTANCE).coerceAtLeast(0)
