package app.reader.feature.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items as lazyItems
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.reader.core.PickerFileType
import app.reader.core.rememberDocumentPickerLauncher
import app.reader.core.rememberMultiDocumentPickerLauncher
import app.reader.data.importer.currentTimeMillis
import app.reader.designsystem.BriefSnackbarEffect
import app.reader.domain.model.Book
import app.reader.feature.library.component.BookCoverCard

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onOpenManga: (String) -> Unit,
    onOpenNovel: (String) -> Unit,
    onOpenOfflineDownloads: () -> Unit,
    showTopBar: Boolean = true,
) {
    val books by viewModel.books.collectAsState()
    val importing by viewModel.importing.collectAsState()
    val updatingBookId by viewModel.updatingBookId.collectAsState()
    val downloadSelection by viewModel.downloadSelection.collectAsState()
    val downloadTask by viewModel.downloadTask.collectAsState()
    val updateNotes by viewModel.updateNotes.collectAsState()
    val error by viewModel.error.collectAsState()
    val briefFeedback by viewModel.briefFeedback.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedBook by remember { mutableStateOf<Book?>(null) }
    var showMenu by remember { mutableStateOf(false) }

    // 单文件选择器（PDF/CBZ/TXT/单图）
    val launchPicker = rememberDocumentPickerLauncher(
        types = listOf(PickerFileType.PDF, PickerFileType.CBZ, PickerFileType.IMAGE, PickerFileType.TXT),
    ) { pickedFile ->
        if (pickedFile != null) {
            viewModel.importFile(pickedFile.name, pickedFile.data)
        }
    }

    // 多图片选择器
    val launchMultiPicker = rememberMultiDocumentPickerLauncher(
        types = listOf(PickerFileType.IMAGE),
    ) { files ->
        if (!files.isNullOrEmpty()) {
            viewModel.importImages(files)
        }
    }

    BriefSnackbarEffect(
        message = briefFeedback,
        hostState = snackbarHostState,
        onConsumed = viewModel::consumeBriefFeedback,
    )

    LaunchedEffect(books) {
        if (books.isNotEmpty()) viewModel.onLibraryOpened(books)
    }

    LaunchedEffect(error) {
        error?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearError()
        }
    }

    Scaffold(
        topBar = {
            if (showTopBar) TopAppBar(
                title = { Text("书架") },
                actions = {
                    if (downloadTask?.isRunning == true) {
                        IconButton(onClick = onOpenOfflineDownloads) {
                            Box(contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(
                                    modifier = Modifier.fillMaxSize(0.82f),
                                    strokeWidth = 2.dp,
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Downloading,
                                    contentDescription = "正在后台缓存，点击查看",
                                    modifier = Modifier.padding(8.dp),
                                )
                            }
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            Box {
                FloatingActionButton(onClick = { showMenu = true }) {
                    if (importing) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(Icons.Rounded.Add, contentDescription = "导入")
                    }
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("导入文件") },
                        onClick = {
                            showMenu = false
                            launchPicker()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("导入图片文件夹") },
                        onClick = {
                            showMenu = false
                            launchMultiPicker()
                        },
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        AnimatedVisibility(
            visible = books.isEmpty() && !importing,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            // 空状态
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "书架空空如也",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "点击右下角「+」导入本地漫画或小说",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = books.isNotEmpty(),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                gridItems(books, key = { it.id }) { book ->
                    BookCoverCard(
                        title = book.title,
                        updateNote = updateNotes[book.id]?.let { note ->
                            "最新章节 ${note.latestChapterTitle} · " +
                                "${formatUpdateDetectedTime(note.detectedAt)}发现更新"
                        },
                        coverPath = book.coverPath,
                        loadLocalCover = viewModel::loadCoverBytes,
                        progress = if (book.totalPages > 0) {
                            book.currentPage.toFloat() / book.totalPages
                        } else 0f,
                        modifier = Modifier.combinedClickable(
                            onClick = {
                                if (viewModel.isNovelType(book)) {
                                    onOpenNovel(book.id)
                                } else {
                                    onOpenManga(book.id)
                                }
                            },
                            onLongClick = { selectedBook = book },
                        ),
                    )
                }
            }
        }
    }

    // 长按书籍后的操作弹窗。在线漫画额外提供手动追更入口；定时追更可复用同一套更新逻辑。
    selectedBook?.let { book ->
        val canCheckUpdates = viewModel.canCheckUpdates(book)
        val canDownload = viewModel.canDownload(book)
        val isUpdatingThisBook = updatingBookId == book.id
        AlertDialog(
            onDismissRequest = { selectedBook = null },
            title = { Text("书籍操作") },
            text = {
                Text(
                    if (canCheckUpdates) {
                        "可以检查「${book.title}」的新章节、缓存到本地，或删除书架记录。"
                    } else {
                        "确定要删除「${book.title}」吗？此操作不可撤销。"
                    },
                )
            },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (canCheckUpdates) {
                            TextButton(
                                enabled = !isUpdatingThisBook,
                                onClick = {
                                    viewModel.checkRemoteMangaUpdates(book)
                                    selectedBook = null
                                },
                            ) {
                                Text(if (isUpdatingThisBook) "检查中" else "检查更新")
                            }
                        }
                        if (canDownload) {
                            TextButton(
                                enabled = downloadTask?.isRunning != true,
                                onClick = {
                                    viewModel.prepareOfflineDownload(book)
                                    selectedBook = null
                                },
                            ) {
                                Text("离线缓存")
                            }
                        }
                    }
                    TextButton(
                        enabled = downloadTask?.isRunning != true || downloadTask?.bookId != book.id,
                        onClick = {
                            viewModel.deleteBook(book.id)
                            selectedBook = null
                        },
                    ) {
                        Text("删除", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedBook = null }) {
                    Text("取消")
                }
            },
        )
    }

    downloadSelection?.let { selection ->
        val availableChapterIds = selection.chapters
            .filterNot { it.id in selection.downloadedChapterIds }
            .mapTo(mutableSetOf()) { it.id }
        var selectedChapterIds by remember(selection.book.id) {
            mutableStateOf(emptySet<String>())
        }
        AlertDialog(
            onDismissRequest = viewModel::dismissOfflineDownload,
            title = { Text("缓存《${selection.book.title}》") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "选择要离线阅读的章节，或直接缓存整本。任务开始后会转入后台执行。",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                    ) {
                        lazyItems(selection.chapters, key = { it.id }) { chapter ->
                            val isDownloaded = chapter.id in selection.downloadedChapterIds
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = isDownloaded || chapter.id in selectedChapterIds,
                                    enabled = !isDownloaded,
                                    onCheckedChange = { checked ->
                                        selectedChapterIds = if (checked) {
                                            selectedChapterIds + chapter.id
                                        } else {
                                            selectedChapterIds - chapter.id
                                        }
                                    },
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(chapter.title)
                                    if (isDownloaded) {
                                        Text(
                                            text = "已缓存",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        enabled = selectedChapterIds.isNotEmpty(),
                        onClick = { viewModel.downloadChapters(selection.book, selectedChapterIds) },
                    ) {
                        Text("缓存所选")
                    }
                    TextButton(
                        enabled = availableChapterIds.isNotEmpty(),
                        onClick = {
                            viewModel.downloadChapters(
                                selection.book,
                                availableChapterIds,
                            )
                        },
                    ) {
                        Text(if (availableChapterIds.isEmpty()) "已全部缓存" else "缓存整本")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissOfflineDownload) {
                    Text("取消")
                }
            },
        )
    }
}

private fun formatUpdateDetectedTime(detectedAt: Long): String {
    val elapsed = (currentTimeMillis() - detectedAt).coerceAtLeast(0L)
    val minute = 60_000L
    val hour = 60 * minute
    val day = 24 * hour
    return when {
        elapsed < minute -> "刚刚"
        elapsed < hour -> "${elapsed / minute} 分钟前"
        elapsed < day -> "${elapsed / hour} 小时前"
        else -> "${elapsed / day} 天前"
    }
}
