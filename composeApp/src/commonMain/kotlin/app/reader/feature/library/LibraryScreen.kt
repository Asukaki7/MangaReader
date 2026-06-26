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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
import app.reader.domain.model.Book
import app.reader.feature.library.component.BookCoverCard

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onOpenManga: (String) -> Unit,
    onOpenNovel: (String) -> Unit,
) {
    val books by viewModel.books.collectAsState()
    val importing by viewModel.importing.collectAsState()
    val updatingBookId by viewModel.updatingBookId.collectAsState()
    val error by viewModel.error.collectAsState()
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

    // 显示错误
    LaunchedEffect(error) {
        error?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearError()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("书架") })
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
                items(books, key = { it.id }) { book ->
                    BookCoverCard(
                        title = book.title,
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
        val isUpdatingThisBook = updatingBookId == book.id
        AlertDialog(
            onDismissRequest = { selectedBook = null },
            title = { Text("书籍操作") },
            text = {
                Text(
                    if (canCheckUpdates) {
                        "可以检查「${book.title}」是否有新章节，也可以删除本地书架记录。"
                    } else {
                        "确定要删除「${book.title}」吗？此操作不可撤销。"
                    },
                )
            },
            confirmButton = {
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
                    TextButton(onClick = {
                        viewModel.deleteBook(book.id)
                        selectedBook = null
                    }) {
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
}
