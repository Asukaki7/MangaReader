package app.reader.feature.discovery

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.reader.domain.model.SourceBook
import app.reader.domain.model.SourceKind
import app.reader.feature.discovery.component.SourceBookCard
import app.reader.feature.discovery.component.SourceCover
import app.reader.feature.reader.component.ReaderRecoveryState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoveryScreen(
    viewModel: DiscoveryViewModel,
    onOpenManga: (String) -> Unit,
    onOpenNovel: (String) -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedBook by remember { mutableStateOf<SourceBook?>(null) }
    val sheetState = rememberModalBottomSheetState()

    // 导入完成：关闭详情弹层，弹出反馈 Snackbar；成功时提供「立即阅读」跳转。
    // pendingFeedback 是带 seq 的一次性事件，feedback.imported 自带目标书引用，
    // 不会与挂起期间发生的后续导入错配，且相同文案也能凭 seq 重新触发。
    LaunchedEffect(state.pendingFeedback) {
        val feedback = state.pendingFeedback ?: return@LaunchedEffect
        selectedBook = null
        val result = snackbarHostState.showSnackbar(
            message = feedback.message,
            actionLabel = if (feedback.imported != null) "立即阅读" else null,
            duration = SnackbarDuration.Short,
        )
        if (result == SnackbarResult.ActionPerformed) {
            feedback.imported?.let { ref ->
                when (ref.kind) {
                    SourceKind.MANGA -> onOpenManga(ref.bookId)
                    SourceKind.NOVEL -> onOpenNovel(ref.bookId)
                }
            }
        }
        viewModel.consumeFeedback()
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("发现") }) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            // 源切换
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.sources.forEach { tab ->
                    FilterChip(
                        selected = tab.id == state.selectedSourceId,
                        onClick = { viewModel.selectSource(tab.id) },
                        label = { Text(tab.name) },
                    )
                }
            }

            // 搜索框
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::onQueryChange,
                placeholder = { Text("搜索书名 / 作者") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            )

            // 目录
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when {
                    state.isLoading -> CircularProgressIndicator()
                    state.errorMessage != null -> ReaderRecoveryState(
                        title = "加载失败",
                        message = state.errorMessage.orEmpty(),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        onRetry = viewModel::retry,
                    )
                    state.books.isEmpty() -> Text(
                        text = "该源暂无内容",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    else -> {
                        val gridState = rememberLazyGridState()
                        // 滚动接近底部时加载下一页（仅分页源生效，loadMore 内部自守卫）。
                        val shouldLoadMore by remember {
                            derivedStateOf {
                                val info = gridState.layoutInfo
                                info.totalItemsCount > 0 &&
                                    (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 4
                            }
                        }
                        LaunchedEffect(shouldLoadMore) {
                            if (shouldLoadMore) viewModel.loadMore()
                        }
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(3),
                            contentPadding = PaddingValues(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(state.books, key = { "${it.sourceId}:${it.id}" }) { book ->
                                SourceBookCard(
                                    title = book.title,
                                    author = book.author,
                                    cover = book.cover,
                                    onClick = { selectedBook = book },
                                )
                            }
                            if (state.isLoadingMore) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CircularProgressIndicator()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // 详情 + 导入弹层
    val detail = selectedBook
    if (detail != null) {
        ModalBottomSheet(
            onDismissRequest = { selectedBook = null },
            sheetState = sheetState,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    SourceCover(
                        title = detail.title,
                        cover = detail.cover,
                        modifier = Modifier
                            .width(96.dp)
                            .aspectRatio(0.7f)
                            .clip(RoundedCornerShape(8.dp)),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(detail.title, style = MaterialTheme.typography.titleLarge)
                        detail.author?.let {
                            Text(
                                text = "作者：$it",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                detail.summary?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium)
                }
                Button(
                    onClick = { viewModel.importBook(detail) },
                    enabled = state.importingBookId == null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (state.importingBookId == detail.id) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Text("导入到书架")
                    }
                }
            }
        }
    }
}
