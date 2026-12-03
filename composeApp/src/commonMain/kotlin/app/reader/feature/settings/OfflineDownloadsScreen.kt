package app.reader.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.reader.data.repository.DownloadedMangaBook
import app.reader.data.repository.MangaDownloadStatus
import app.reader.designsystem.BriefSnackbarEffect

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineDownloadsScreen(
    viewModel: OfflineDownloadsViewModel,
    onBack: () -> Unit,
    showTopBar: Boolean = true,
) {
    val downloads by viewModel.downloads.collectAsState()
    val deleting by viewModel.deleting.collectAsState()
    val downloadTask by viewModel.downloadTask.collectAsState()
    val feedback by viewModel.feedback.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var deleteBook by remember { mutableStateOf<DownloadedMangaBook?>(null) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (showTopBar) TopAppBar(
                title = { Text("离线下载") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        val visibleTask = downloadTask?.takeUnless { it.status == MangaDownloadStatus.SUCCEEDED }
        if (downloads.isEmpty() && visibleTask == null) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("还没有主动下载的漫画", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "在书架长按在线漫画，选择「离线缓存」。本地导入与章节化小说本身已可离线阅读。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
                downloadTask?.takeIf { it.isRunning }?.let { task ->
                    item(key = "active-download") {
                        ListItem(
                            headlineContent = { Text("正在后台缓存《${task.bookTitle}》") },
                            supportingContent = {
                                Text(
                                    buildString {
                                        append("章节 ${task.completedChapters}/${task.totalChapters}")
                                        task.currentChapterTitle?.let { append(" · $it") }
                                        if (task.totalPages > 0) {
                                            append(" · ${task.completedPages}/${task.totalPages} 页")
                                        }
                                    },
                                )
                            },
                            trailingContent = {
                                if (task.totalPages > 0) {
                                    CircularProgressIndicator(
                                        progress = {
                                            task.completedPages.toFloat() / task.totalPages
                                        },
                                    )
                                } else {
                                    CircularProgressIndicator()
                                }
                            },
                        )
                        HorizontalDivider()
                    }
                }
                downloadTask?.takeIf { it.status == MangaDownloadStatus.FAILED }?.let { task ->
                    item(key = "failed-download") {
                        ListItem(
                            headlineContent = { Text("《${task.bookTitle}》缓存失败") },
                            supportingContent = {
                                Text(task.errorMessage ?: "请返回书架后重试")
                            },
                        )
                        HorizontalDivider()
                    }
                }
                downloads.forEach { book ->
                    item(key = "book-${book.bookId}") {
                        ListItem(
                            headlineContent = { Text(book.title) },
                            supportingContent = { Text("已下载 ${book.chapters.size} 个章节") },
                            trailingContent = {
                                TextButton(
                                    enabled = !deleting && downloadTask?.isRunning != true,
                                    onClick = { deleteBook = book },
                                ) {
                                    Text("删除整本", color = MaterialTheme.colorScheme.error)
                                }
                            },
                        )
                    }
                    items(book.chapters, key = { "${book.bookId}-${it.chapterId}" }) { chapter ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(chapter.title, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "${chapter.pageCount} 页",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(
                                enabled = !deleting && downloadTask?.isRunning != true,
                                onClick = { viewModel.deleteChapter(book.bookId, chapter.chapterId) },
                            ) {
                                Text("删除")
                            }
                        }
                    }
                    item(key = "divider-${book.bookId}") { HorizontalDivider() }
                }
            }
        }
    }

    BriefSnackbarEffect(
        message = feedback,
        hostState = snackbarHostState,
        onConsumed = viewModel::consumeFeedback,
    )

    deleteBook?.let { book ->
        AlertDialog(
            onDismissRequest = { if (!deleting) deleteBook = null },
            title = { Text("删除整本离线内容") },
            text = { Text("将删除《${book.title}》已下载的全部章节，但不会移除书架记录和阅读进度。") },
            confirmButton = {
                TextButton(
                    enabled = !deleting,
                    onClick = {
                        viewModel.deleteBook(book.bookId)
                        deleteBook = null
                    },
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(enabled = !deleting, onClick = { deleteBook = null }) { Text("取消") }
            },
        )
    }
}
