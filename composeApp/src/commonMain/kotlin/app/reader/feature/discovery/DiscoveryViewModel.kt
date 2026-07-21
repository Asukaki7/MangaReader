package app.reader.feature.discovery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.reader.data.importer.ImportPhase
import app.reader.data.importer.ImportProgress
import app.reader.data.source.AuthenticatableSource
import app.reader.data.source.BookSource
import app.reader.data.source.PagedBookSource
import app.reader.data.source.RankedCatalogSource
import app.reader.data.source.SourceImporter
import app.reader.data.source.SourcePage
import app.reader.data.source.SourceRegistry
import app.reader.data.source.SourceCapability
import app.reader.data.source.sourceCapabilities
import app.reader.domain.model.SourceBook
import app.reader.domain.model.SourceKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val SEARCH_DEBOUNCE_MS = 350L

/** 发现页顶部的源切换项。 */
data class SourceTab(
    val id: String,
    val name: String,
    val kind: SourceKind,
    val supportsImport: Boolean,
    val capabilities: Set<SourceCapability>,
    val rankingLabel: String?,
)

enum class DiscoverySort {
    SOURCE_ORDER,
    TITLE,
}

/** 刚导入成功的本地书引用，供「立即阅读」按正确类型跳转阅读器。 */
data class ImportedRef(
    val bookId: String,
    val kind: SourceKind,
)

/**
 * 一次性导入反馈事件。
 *
 * [seq] 单调递增，确保即使两次反馈文案完全相同（如都「导入失败」）也能被 UI 重新消费；
 * [imported] 为 null 表示导入失败（无「立即阅读」）。把反馈收敛为单一事件，
 * 避免 message 与 justImported 分离管理时「立即阅读」跳到与提示不一致的书。
 */
data class ImportFeedback(
    val seq: Long,
    val message: String,
    val imported: ImportedRef?,
)

data class DiscoveryUiState(
    val sources: List<SourceTab> = emptyList(),
    val selectedSourceId: String? = null,
    val query: String = "",
    val books: List<SourceBook> = emptyList(),
    val sort: DiscoverySort = DiscoverySort.SOURCE_ORDER,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val errorMessage: String? = null,
    val importingBookId: String? = null,
    val importProgress: ImportProgress? = null,
    val pendingFeedback: ImportFeedback? = null,
)

/**
 * 「发现」页状态持有者。
 *
 * 从 [SourceRegistry] 读取源与目录（纯内存/内置资源，无网络），
 * 一键导入经 [SourceImporter] 复用既有导入流水线落地为本地书。
 */
class DiscoveryViewModel(
    private val registry: SourceRegistry,
    private val importer: SourceImporter,
) : ViewModel() {

    private val _state = MutableStateFlow(DiscoveryUiState())
    val state: StateFlow<DiscoveryUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var loadMoreJob: Job? = null
    private var queryJob: Job? = null
    private var nextToken: String? = null
    private var feedbackSeq = 0L
    private var sourceOrderBooks: List<SourceBook> = emptyList()

    init {
        val tabs = registry.all().map { source ->
            val capabilities = source.sourceCapabilities()
            SourceTab(
                id = source.id,
                name = source.name,
                kind = source.kind,
                supportsImport = SourceCapability.IMPORT in capabilities,
                capabilities = capabilities,
                rankingLabel = (source as? RankedCatalogSource)?.rankingLabel,
            )
        }
        _state.update {
            it.copy(sources = tabs, selectedSourceId = tabs.firstOrNull()?.id)
        }
        refresh()
    }

    fun selectSource(sourceId: String) {
        if (sourceId == _state.value.selectedSourceId) return
        queryJob?.cancel()
        sourceOrderBooks = emptyList()
        _state.update {
            it.copy(
                selectedSourceId = sourceId,
                query = "",
                sort = DiscoverySort.SOURCE_ORDER,
                books = emptyList(),
            )
        }
        refresh()
    }

    fun selectSort(sort: DiscoverySort) {
        if (sort == _state.value.sort) return
        _state.update { it.copy(sort = sort, books = sortDiscoveryBooks(sourceOrderBooks, sort)) }
    }

    fun onQueryChange(query: String) {
        _state.update { it.copy(query = query) }
        // 防抖：避免每次按键都打一次网络请求。
        queryJob?.cancel()
        queryJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            refresh()
        }
    }

    /** 重新加载当前源目录，错误态「重试」调用。 */
    fun retry() = refresh()

    private fun refresh() {
        val source = currentSource() ?: return
        val query = _state.value.query
        loadMoreJob?.cancel()
        loadJob?.cancel()
        nextToken = null
        loadJob = viewModelScope.launch {
            _state.update { it.copy(isLoading = true, isLoadingMore = false, errorMessage = null) }
            val outcome = runCatching { loadFirstPage(source, query) }
            outcome.fold(
                onSuccess = { page ->
                    nextToken = page.nextToken
                    sourceOrderBooks = page.books
                    _state.update {
                        it.copy(
                            books = sortDiscoveryBooks(sourceOrderBooks, it.sort),
                            isLoading = false,
                            errorMessage = null,
                        )
                    }
                },
                onFailure = { error ->
                    // 取消属正常控制流（切源/连续输入会 cancel 旧任务），不当作错误展示。
                    if (error is CancellationException) throw error
                    sourceOrderBooks = emptyList()
                    _state.update {
                        it.copy(books = emptyList(), isLoading = false, errorMessage = friendlyError(error))
                    }
                },
            )
        }
    }

    /** 滚动到底部时由 Screen 调用；非分页源或无更多页时静默 no-op。 */
    fun loadMore() {
        val source = currentSource() as? PagedBookSource ?: return
        val token = nextToken ?: return
        if (loadMoreJob?.isActive == true || _state.value.isLoading) return
        val query = _state.value.query
        loadMoreJob = viewModelScope.launch {
            _state.update { it.copy(isLoadingMore = true) }
            val outcome = runCatching { source.loadPage(query, token) }
            outcome.fold(
                onSuccess = { page ->
                    nextToken = page.nextToken
                    sourceOrderBooks += page.books
                    _state.update {
                        it.copy(
                            books = sortDiscoveryBooks(sourceOrderBooks, it.sort),
                            isLoadingMore = false,
                        )
                    }
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    // 加载更多失败：保留已加载内容，仅停转圈。
                    _state.update { it.copy(isLoadingMore = false) }
                },
            )
        }
    }

    private suspend fun loadFirstPage(source: BookSource, query: String): SourcePage =
        if (source is PagedBookSource) {
            source.loadPage(query, null)
        } else {
            val books = if (query.isBlank()) source.catalog() else source.search(query)
            SourcePage(books)
        }

    fun importBook(book: SourceBook) {
        if (_state.value.importingBookId != null) return
        val source = registry.byId(book.sourceId) ?: return
        if (!source.supportsImport) {
            _state.update {
                it.copy(
                    pendingFeedback = ImportFeedback(
                        seq = feedbackSeq++,
                        message = "这本书需要在正版页面阅读或购买",
                        imported = null,
                    ),
                )
            }
            return
        }
        viewModelScope.launch {
            val authSource = source as? AuthenticatableSource
            if (authSource != null && !authSource.isAuthorized()) {
                _state.update {
                    it.copy(
                        pendingFeedback = ImportFeedback(
                            seq = feedbackSeq++,
                            message = authSource.authorizationRequiredMessage,
                            imported = null,
                        ),
                    )
                }
                return@launch
            }

            _state.update {
                it.copy(
                    importingBookId = book.id,
                    importProgress = ImportProgress(
                        phase = ImportPhase.PREPARING,
                        message = "正在准备导入《${book.title}》",
                    ),
                )
            }
            val outcome = runCatching {
                importer.import(
                    book = book,
                    onProgress = { progress ->
                        _state.update { current ->
                            if (current.importingBookId == book.id) {
                                current.copy(importProgress = progress)
                            } else {
                                current
                            }
                        }
                    },
                    fetchContent = { source.fetchContent(book) },
                ).getOrThrow()
            }
            val feedback = outcome.fold(
                onSuccess = { resultRef ->
                    ImportFeedback(
                        seq = feedbackSeq++,
                        message = if (resultRef.isExisting) {
                            "《${book.title}》已在书架中"
                        } else {
                            "已导入《${book.title}》"
                        },
                        imported = ImportedRef(resultRef.bookId, book.kind),
                    )
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    // 自定义错误（如"没有可用的纯文本格式"）直接透传；网络等异常给友好文案。
                    val msg = (error as? IllegalStateException)?.message ?: "导入失败，请检查网络后重试"
                    ImportFeedback(
                        seq = feedbackSeq++,
                        message = msg,
                        imported = null,
                    )
                },
            )
            _state.update {
                it.copy(
                    importingBookId = null,
                    importProgress = null,
                    pendingFeedback = feedback,
                )
            }
        }
    }

    fun consumeFeedback() {
        _state.update { it.copy(pendingFeedback = null) }
    }

    private fun currentSource(): BookSource? =
        _state.value.selectedSourceId?.let { registry.byId(it) }

    private fun friendlyError(error: Throwable): String =
        (error as? IllegalStateException)?.message ?: "网络请求失败，请检查网络后重试"
}

internal fun sortDiscoveryBooks(
    books: List<SourceBook>,
    sort: DiscoverySort,
): List<SourceBook> = when (sort) {
    DiscoverySort.SOURCE_ORDER -> books
    DiscoverySort.TITLE -> books.sortedWith(
        compareBy<SourceBook> { it.title.lowercase() }
            .thenBy { it.id },
    )
}
