package app.reader.feature.discovery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.reader.data.source.BookSource
import app.reader.data.source.SourceImporter
import app.reader.data.source.SourceRegistry
import app.reader.domain.model.SourceBook
import app.reader.domain.model.SourceKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 发现页顶部的源切换项。 */
data class SourceTab(
    val id: String,
    val name: String,
    val kind: SourceKind,
)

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
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val importingBookId: String? = null,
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
    private var feedbackSeq = 0L

    init {
        val tabs = registry.all().map { SourceTab(it.id, it.name, it.kind) }
        _state.update {
            it.copy(sources = tabs, selectedSourceId = tabs.firstOrNull()?.id)
        }
        refresh()
    }

    fun selectSource(sourceId: String) {
        if (sourceId == _state.value.selectedSourceId) return
        _state.update { it.copy(selectedSourceId = sourceId, query = "") }
        refresh()
    }

    fun onQueryChange(query: String) {
        _state.update { it.copy(query = query) }
        refresh()
    }

    /** 重新加载当前源目录，错误态「重试」调用。 */
    fun retry() = refresh()

    private fun refresh() {
        val source = currentSource() ?: return
        val query = _state.value.query
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            val outcome = runCatching {
                if (query.isBlank()) source.catalog() else source.search(query)
            }
            outcome.fold(
                onSuccess = { result ->
                    _state.update { it.copy(books = result, isLoading = false, errorMessage = null) }
                },
                onFailure = { error ->
                    // 取消属正常控制流（切源/连续输入会 cancel 旧任务），不当作错误展示。
                    if (error is CancellationException) throw error
                    _state.update {
                        it.copy(
                            books = emptyList(),
                            isLoading = false,
                            errorMessage = error.message ?: "加载失败，请重试",
                        )
                    }
                },
            )
        }
    }

    fun importBook(book: SourceBook) {
        if (_state.value.importingBookId != null) return
        val source = registry.byId(book.sourceId) ?: return
        _state.update { it.copy(importingBookId = book.id) }
        viewModelScope.launch {
            val outcome = runCatching {
                val content = source.fetchContent(book)
                importer.import(content).getOrThrow()
            }
            val feedback = outcome.fold(
                onSuccess = { result ->
                    ImportFeedback(
                        seq = feedbackSeq++,
                        message = "已导入《${book.title}》",
                        imported = ImportedRef(result.bookId, book.kind),
                    )
                },
                onFailure = { error ->
                    ImportFeedback(
                        seq = feedbackSeq++,
                        message = error.message ?: "导入失败",
                        imported = null,
                    )
                },
            )
            _state.update { it.copy(importingBookId = null, pendingFeedback = feedback) }
        }
    }

    fun consumeFeedback() {
        _state.update { it.copy(pendingFeedback = null) }
    }

    private fun currentSource(): BookSource? =
        _state.value.selectedSourceId?.let { registry.byId(it) }
}
