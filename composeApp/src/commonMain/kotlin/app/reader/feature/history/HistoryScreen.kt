package app.reader.feature.history

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.reader.data.importer.currentTimeMillis
import app.reader.data.repository.ReadingHistoryItem
import app.reader.domain.model.BookType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    viewModel: HistoryViewModel,
    onOpenManga: (String) -> Unit,
    onOpenNovel: (String) -> Unit,
) {
    val state by viewModel.state.collectAsState()

    Scaffold(
        topBar = { TopAppBar(title = { Text("历史") }) },
    ) { padding ->
        if (state.entries.isEmpty()) {
            EmptyHistory(modifier = Modifier.fillMaxSize().padding(padding))
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
            ) {
                items(state.entries, key = { it.id }) { item ->
                    HistoryRow(
                        item = item,
                        onClick = {
                            if (viewModel.isNovelType(item)) {
                                onOpenNovel(item.bookId)
                            } else {
                                onOpenManga(item.bookId)
                            }
                        },
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun EmptyHistory(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "暂无阅读记录",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HistoryRow(
    item: ReadingHistoryItem,
    onClick: () -> Unit,
) {
    ListItem(
        headlineContent = {
            Text(
                text = item.bookTitle,
                maxLines = 1,
            )
        },
        supportingContent = {
            Column {
                Text(formatPageRange(item.startPage, item.endPage))
                Text(formatRelativeTime(item.endedAt))
            }
        },
        trailingContent = {
            Text(
                text = item.bookType.label(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

private fun formatPageRange(startPage: Int, endPage: Int): String {
    val safeStart = startPage.coerceAtLeast(0) + 1
    val safeEnd = endPage.coerceAtLeast(0) + 1
    return if (safeStart == safeEnd) {
        "读到第 $safeEnd 页"
    } else {
        "阅读第 $safeStart - $safeEnd 页"
    }
}

private fun formatRelativeTime(endedAt: Long): String {
    val delta = (currentTimeMillis() - endedAt).coerceAtLeast(0L)
    val minute = 60L * 1000L
    val hour = 60L * minute
    val day = 24L * hour
    return when {
        delta < minute -> "刚刚"
        delta < hour -> "${delta / minute} 分钟前"
        delta < day -> "${delta / hour} 小时前"
        else -> "${delta / day} 天前"
    }
}

private fun BookType.label(): String = when (this) {
    BookType.PDF -> "PDF"
    BookType.CBZ -> "CBZ"
    BookType.IMAGE_FOLDER -> "图片"
    BookType.REMOTE_MANGA -> "在线漫画"
    BookType.TXT -> "TXT"
    BookType.EPUB -> "EPUB"
}
