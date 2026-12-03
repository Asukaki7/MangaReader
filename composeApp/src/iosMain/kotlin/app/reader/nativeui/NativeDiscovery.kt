package app.reader.nativeui

import app.reader.domain.model.CoverRef
import app.reader.domain.model.SourceKind
import app.reader.domain.model.SourceBook
import app.reader.feature.discovery.SourceTab
import app.reader.feature.discovery.ImportFeedback
import app.reader.feature.discovery.DiscoverySort
import app.reader.feature.discovery.DiscoveryViewModel
import kotlinx.coroutines.flow.map
import mangareader.composeapp.generated.resources.Res
import org.jetbrains.compose.resources.ExperimentalResourceApi
import platform.Foundation.NSURL

data class NativeSourceBook internal constructor(
    internal val book: SourceBook,
    val rank: Int,
) {
    val title get() = book.title
    val author get() = book.author
    val summary get() = book.summary
    val isNovel get() = book.kind == SourceKind.NOVEL
    val sourceUrl get() = book.sourceUrl?.let { NSURL.URLWithString(it) }

    @OptIn(ExperimentalResourceApi::class)
    val coverUrl: NSURL?
        get() = when (val cover = book.cover) {
            is CoverRef.Remote -> NSURL.URLWithString(cover.url)?.takeIf { it.scheme in listOf("http", "https") }
            is CoverRef.Bundled -> runCatching { NSURL.URLWithString(Res.getUri(cover.path)) }.getOrNull()
            null -> null
        }
}

class NativeDiscoveryState internal constructor(
    val sources: List<SourceTab>,
    val sourceId: String?,
    val books: List<NativeSourceBook>,
    val sortByTitle: Boolean,
    val sourceSortLabel: String,
    val loading: Boolean,
    val loadingMore: Boolean,
    val error: String?,
    val importing: Boolean,
    val importMessage: String?,
    val feedback: ImportFeedback?,
)

class NativeDiscoverySession {
    private val lifetime = nativeViewModel<DiscoveryViewModel>()
    private val model = lifetime.viewModel

    fun observe(callback: (NativeDiscoveryState) -> Unit) = lifetime.observe(
        model.state.map { state ->
            val source = state.sources.firstOrNull { it.id == state.selectedSourceId }
            val ranked = state.sort == DiscoverySort.SOURCE_ORDER &&
                state.query.isBlank() && source?.rankingLabel != null
            NativeDiscoveryState(
                sources = state.sources,
                sourceId = source?.id,
                books = state.books.mapIndexed { index, book -> NativeSourceBook(book, if (ranked) index + 1 else 0) },
                sortByTitle = state.sort == DiscoverySort.TITLE,
                sourceSortLabel = if (state.query.isNotBlank()) "源站相关度" else source?.rankingLabel ?: "源站顺序",
                loading = state.isLoading,
                loadingMore = state.isLoadingMore,
                error = state.errorMessage,
                importing = state.importingBookId != null,
                importMessage = state.importProgress?.message,
                feedback = state.pendingFeedback,
            )
        },
        callback,
    )

    fun selectSource(id: String) = model.selectSource(id)
    fun search(query: String) = model.onQueryChange(query)
    fun sortByTitle(enabled: Boolean) = model.selectSort(if (enabled) DiscoverySort.TITLE else DiscoverySort.SOURCE_ORDER)
    fun retry() = model.retry()
    fun loadMore() = model.loadMore()
    fun importBook(item: NativeSourceBook) = model.importBook(item.book)
    fun consumeFeedback() = model.consumeFeedback()
    fun close() = lifetime.close()
}
