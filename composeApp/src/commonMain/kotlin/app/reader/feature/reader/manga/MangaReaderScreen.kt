package app.reader.feature.reader.manga

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import app.reader.core.ReaderDeviceEffect
import app.reader.core.ReaderHapticType
import app.reader.core.rememberReaderDeviceController
import app.reader.data.source.RemoteMangaPage
import app.reader.domain.model.MangaReadingMode
import app.reader.feature.reader.component.ReaderRecoveryState
import app.reader.feature.reader.manga.component.ReaderBottomBar
import app.reader.feature.reader.manga.component.ReaderTopBar
import app.reader.feature.reader.manga.component.ZoomableImage
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop

private const val CHROME_AUTO_HIDE_MS = 3000L

private sealed interface PdfPageRenderState {
    data object Loading : PdfPageRenderState
    data object Failed : PdfPageRenderState
    data class Success(val bitmap: ImageBitmap) : PdfPageRenderState
}

private sealed interface RemotePageRenderState {
    data object Loading : RemotePageRenderState
    data object Failed : RemotePageRenderState
    data class Success(val bitmap: ImageBitmap) : RemotePageRenderState
}

@Composable
fun MangaReaderScreen(
    viewModel: MangaReaderViewModel,
    onClose: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val savedPage by viewModel.savedPage.collectAsState()
    val deviceController = rememberReaderDeviceController()
    val deviceControls = state.deviceControls
    val hasChapterList = state.chapterToc.isNotEmpty()
    var chapterListVisible by remember { mutableStateOf(false) }

    ReaderDeviceEffect(
        controller = deviceController,
        keepScreenOn = deviceControls.keepScreenOn,
        brightnessOverride = if (deviceControls.brightnessOverrideEnabled) deviceControls.brightness else null,
    )

    DisposableEffect(viewModel) {
        onDispose { viewModel.flushProgress() }
    }

    if (state.isLoading) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Color.White)
        }
        return
    }

    state.errorMessage?.let { message ->
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            ReaderRecoveryState(
                title = "漫画加载失败",
                message = message,
                contentColor = Color.White,
                onRetry = viewModel::retryLoad,
                onBack = { viewModel.closeReader(onClose) },
            )
        }
        return
    }

    if (state.totalPages == 0) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            ReaderRecoveryState(
                title = "没有可显示的页面",
                message = "文件内容为空或页面文件不可读。",
                contentColor = Color.White,
                onRetry = viewModel::retryLoad,
                onBack = { viewModel.closeReader(onClose) },
            )
        }
        return
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // 翻页是高频阅读动作，不做触感；只保留书签等明确操作的反馈，避免每次切页都震。
        val onPagerPageChanged: (Int) -> Unit = { page ->
            viewModel.onPageChanged(page)
        }

        when (state.readingMode) {
            MangaReadingMode.HORIZONTAL -> HorizontalPageReader(
                viewModel = viewModel,
                state = state,
                savedPage = savedPage,
                onPageChanged = onPagerPageChanged,
                onPreviousChapterBoundary = viewModel::goToPreviousChapterFromPageBoundary,
                onNextChapterBoundary = viewModel::goToNextChapterFromPageBoundary,
            )
            MangaReadingMode.VERTICAL -> VerticalScrollReader(
                viewModel = viewModel,
                state = state,
                savedPage = savedPage,
                onPageChanged = viewModel::onPageChanged,
            )
            MangaReadingMode.DOUBLE_PAGE -> DoublePageReader(
                viewModel = viewModel,
                state = state,
                savedPage = savedPage,
                onPageChanged = onPagerPageChanged,
                onPreviousChapterBoundary = viewModel::goToPreviousChapterFromPageBoundary,
                onNextChapterBoundary = viewModel::goToNextChapterFromPageBoundary,
            )
        }

        // 顶栏
        ReaderTopBar(
            visible = state.isChromeVisible,
            title = state.bookTitle,
            isRtl = state.isRtl,
            readingMode = state.readingMode,
            defaultReadingMode = state.defaultReadingMode,
            hasBookModeOverride = state.hasBookModeOverride,
            isBookmarked = state.isCurrentPageBookmarked,
            hasChapterList = hasChapterList,
            onBack = { viewModel.closeReader(onClose) },
            onToggleBookmark = {
                deviceController.performHaptic(ReaderHapticType.MEDIUM)
                viewModel.toggleBookmark()
            },
            onOpenChapterList = { chapterListVisible = true },
            onToggleDirection = { viewModel.toggleDirection() },
            onSelectReadingMode = { viewModel.selectReadingMode(it) },
            onUseDefaultReadingMode = { viewModel.useDefaultReadingMode() },
        )

        // 底栏
        Box(modifier = Modifier.align(Alignment.BottomCenter)) {
            ReaderBottomBar(
                visible = state.isChromeVisible,
                currentPage = state.currentPage,
                totalPages = state.totalPages,
                chapterTitle = state.currentChapterTitle,
                currentChapterIndex = state.currentChapterIndex,
                chapterCount = state.chapterCount,
                hasChapterList = hasChapterList,
                keepScreenOn = deviceControls.keepScreenOn,
                brightnessOverrideEnabled = deviceControls.brightnessOverrideEnabled,
                brightness = deviceControls.brightness,
                onPageSlide = { page ->
                    viewModel.onPageChanged(page)
                },
                onOpenChapterList = { chapterListVisible = true },
                onPreviousChapter = viewModel::goToPreviousChapter,
                onNextChapter = viewModel::goToNextChapter,
                onKeepScreenOnChange = viewModel::setKeepScreenOn,
                onBrightnessOverrideEnabledChange = viewModel::setBrightnessOverrideEnabled,
                onBrightnessChange = viewModel::setBrightness,
            )
        }
    }

    if (chapterListVisible && hasChapterList) {
        MangaChapterListSheet(
            chapters = state.chapterToc,
            currentChapterIndex = state.currentChapterIndex,
            onDismiss = { chapterListVisible = false },
            onSelectChapter = { chapterIndex ->
                chapterListVisible = false
                viewModel.goToChapter(chapterIndex)
            },
        )
    }

    // Chrome 3 秒自动隐藏
    LaunchedEffect(state.isChromeVisible) {
        if (state.isChromeVisible) {
            delay(CHROME_AUTO_HIDE_MS)
            viewModel.toggleChrome()
        }
    }
}

@Composable
private fun HorizontalPageReader(
    viewModel: MangaReaderViewModel,
    state: MangaReaderUiState,
    savedPage: Int,
    onPageChanged: (Int) -> Unit,
    onPreviousChapterBoundary: () -> Unit,
    onNextChapterBoundary: () -> Unit,
) {
    val hasPreviousBoundaryPage = state.chapterToc.isNotEmpty() && state.currentChapterIndex > 0
    val hasNextBoundaryPage = state.chapterToc.isNotEmpty() && state.currentChapterIndex < state.chapterCount - 1
    val leadingBoundaryPageCount = if (hasPreviousBoundaryPage) 1 else 0
    val pagerPageCount = state.totalPages + leadingBoundaryPageCount + if (hasNextBoundaryPage) 1 else 0
    val initialPage = savedPage.coerceIn(0, (state.totalPages - 1).coerceAtLeast(0))
    val initialPagerPage = initialPage + leadingBoundaryPageCount
    val pagerState = rememberPagerState(initialPage = initialPagerPage) { pagerPageCount }
    val latestOnPreviousChapterBoundary by rememberUpdatedState(onPreviousChapterBoundary)
    val latestOnNextChapterBoundary by rememberUpdatedState(onNextChapterBoundary)

    // 首次恢复到保存的页码
    var pageRestored by remember { mutableStateOf(false) }
    LaunchedEffect(savedPage, leadingBoundaryPageCount) {
        if (!pageRestored && initialPagerPage > 0) {
            pagerState.scrollToPage(initialPagerPage)
            pageRestored = true
        }
    }

    // 监听翻页，通知 ViewModel
    LaunchedEffect(
        pagerState,
        hasPreviousBoundaryPage,
        hasNextBoundaryPage,
        pagerPageCount,
        leadingBoundaryPageCount,
        state.totalPages,
    ) {
        var hasSeenInitialPage = false
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collectLatest { pagerPage ->
                if (hasPreviousBoundaryPage && pagerPage == 0) {
                    latestOnPreviousChapterBoundary()
                    return@collectLatest
                }
                if (hasNextBoundaryPage && pagerPage == pagerPageCount - 1) {
                    latestOnNextChapterBoundary()
                    return@collectLatest
                }
                if (!hasSeenInitialPage) {
                    hasSeenInitialPage = true
                    return@collectLatest
                }
                onPageChanged((pagerPage - leadingBoundaryPageCount).coerceIn(0, state.totalPages - 1))
            }
    }

    // Slider 拖动时同步 Pager
    LaunchedEffect(state.currentPage, leadingBoundaryPageCount) {
        val targetPage = state.currentPage + leadingBoundaryPageCount
        if (pagerState.currentPage != targetPage && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(targetPage)
        }
    }

    HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize(),
        reverseLayout = state.isRtl,
        beyondViewportPageCount = 1,
        key = { it },
    ) { pagerPage ->
        val isPreviousBoundaryPage = hasPreviousBoundaryPage && pagerPage == 0
        val isNextBoundaryPage = hasNextBoundaryPage && pagerPage == pagerPageCount - 1
        val page = pagerPage - leadingBoundaryPageCount
        ZoomableImage(onTap = { viewModel.toggleChrome() }) {
            when {
                isPreviousBoundaryPage -> MangaChapterBoundaryPage("正在进入上一章")
                isNextBoundaryPage -> MangaChapterBoundaryPage("正在进入下一章")
                else -> MangaPage(
                    viewModel = viewModel,
                    state = state,
                    pageIndex = page,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                )
            }
        }
    }
}

@Composable
private fun VerticalScrollReader(
    viewModel: MangaReaderViewModel,
    state: MangaReaderUiState,
    savedPage: Int,
    onPageChanged: (Int) -> Unit,
) {
    val initialPage = savedPage.coerceIn(0, (state.totalPages - 1).coerceAtLeast(0))
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialPage)

    // 竖滚以首个可见页作为阅读进度，滚动停止后仍由 ViewModel 做 500ms 防抖写库。
    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .drop(1)
            .collectLatest { page -> onPageChanged(page) }
    }

    LaunchedEffect(state.currentPage) {
        if (listState.firstVisibleItemIndex != state.currentPage && !listState.isScrollInProgress) {
            listState.animateScrollToItem(state.currentPage)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items(
            count = state.totalPages,
            key = { it },
        ) { page ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { viewModel.toggleChrome() })
                    },
            ) {
                MangaPage(
                    viewModel = viewModel,
                    state = state,
                    pageIndex = page,
                    modifier = Modifier.fillMaxWidth(),
                    contentScale = ContentScale.FillWidth,
                )
            }
        }
    }
}

@Composable
private fun DoublePageReader(
    viewModel: MangaReaderViewModel,
    state: MangaReaderUiState,
    savedPage: Int,
    onPageChanged: (Int) -> Unit,
    onPreviousChapterBoundary: () -> Unit,
    onNextChapterBoundary: () -> Unit,
) {
    val spreadCount = ((state.totalPages + 1) / 2).coerceAtLeast(1)
    val hasPreviousBoundarySpread = state.chapterToc.isNotEmpty() && state.currentChapterIndex > 0
    val hasNextBoundarySpread = state.chapterToc.isNotEmpty() && state.currentChapterIndex < state.chapterCount - 1
    val leadingBoundarySpreadCount = if (hasPreviousBoundarySpread) 1 else 0
    val pagerSpreadCount = spreadCount + leadingBoundarySpreadCount + if (hasNextBoundarySpread) 1 else 0
    val initialSpread = (savedPage.coerceIn(0, (state.totalPages - 1).coerceAtLeast(0)) / 2)
        .coerceIn(0, spreadCount - 1)
    val initialPagerSpread = initialSpread + leadingBoundarySpreadCount
    val pagerState = rememberPagerState(initialPage = initialPagerSpread) { pagerSpreadCount }
    val latestOnPreviousChapterBoundary by rememberUpdatedState(onPreviousChapterBoundary)
    val latestOnNextChapterBoundary by rememberUpdatedState(onNextChapterBoundary)

    var pageRestored by remember { mutableStateOf(false) }
    LaunchedEffect(savedPage, leadingBoundarySpreadCount) {
        if (!pageRestored && initialPagerSpread > 0) {
            pagerState.scrollToPage(initialPagerSpread)
            pageRestored = true
        }
    }

    LaunchedEffect(
        pagerState,
        hasPreviousBoundarySpread,
        hasNextBoundarySpread,
        pagerSpreadCount,
        leadingBoundarySpreadCount,
        spreadCount,
    ) {
        var hasSeenInitialSpread = false
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collectLatest { pagerSpread ->
                if (hasPreviousBoundarySpread && pagerSpread == 0) {
                    latestOnPreviousChapterBoundary()
                    return@collectLatest
                }
                if (hasNextBoundarySpread && pagerSpread == pagerSpreadCount - 1) {
                    latestOnNextChapterBoundary()
                    return@collectLatest
                }
                if (!hasSeenInitialSpread) {
                    hasSeenInitialSpread = true
                    return@collectLatest
                }
                val spread = (pagerSpread - leadingBoundarySpreadCount).coerceIn(0, spreadCount - 1)
                onPageChanged(spread * 2)
            }
    }

    LaunchedEffect(state.currentPage, leadingBoundarySpreadCount) {
        val targetSpread = (state.currentPage / 2).coerceIn(0, spreadCount - 1)
        val targetPagerSpread = targetSpread + leadingBoundarySpreadCount
        if (pagerState.currentPage != targetPagerSpread && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(targetPagerSpread)
        }
    }

    HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize(),
        reverseLayout = state.isRtl,
        beyondViewportPageCount = 1,
        key = { it },
    ) { pagerSpread ->
        val isPreviousBoundarySpread = hasPreviousBoundarySpread && pagerSpread == 0
        val isNextBoundarySpread = hasNextBoundarySpread && pagerSpread == pagerSpreadCount - 1
        val spread = pagerSpread - leadingBoundarySpreadCount
        ZoomableImage(onTap = { viewModel.toggleChrome() }) {
            when {
                isPreviousBoundarySpread -> MangaChapterBoundaryPage("正在进入上一章")
                isNextBoundarySpread -> MangaChapterBoundaryPage("正在进入下一章")
                else -> {
                    val pages = spreadPages(spread, state.totalPages, state.isRtl)
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        pages.forEach { page ->
                            MangaPage(
                                viewModel = viewModel,
                                state = state,
                                pageIndex = page,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                contentScale = ContentScale.Fit,
                            )
                        }
                        if (pages.size == 1 && state.totalPages > 1) {
                            Spacer(modifier = Modifier.weight(1f).fillMaxHeight())
                        }
                    }
                }
            }
        }
    }
}

private fun spreadPages(spread: Int, totalPages: Int, isRtl: Boolean): List<Int> {
    val pages = listOf(spread * 2, spread * 2 + 1)
        .filter { it in 0 until totalPages }
    return if (isRtl) pages.reversed() else pages
}

@Composable
private fun MangaChapterBoundaryPage(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.72f),
        )
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun MangaChapterListSheet(
    chapters: List<MangaChapterTocItem>,
    currentChapterIndex: Int,
    onDismiss: () -> Unit,
    onSelectChapter: (Int) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState()
    val initialIndex = currentChapterIndex.coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF141414),
        contentColor = Color.White,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "章节目录",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${chapters.size} 章",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.64f),
                )
            }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                itemsIndexed(
                    items = chapters,
                    key = { _, chapter -> chapter.id },
                ) { _, chapter ->
                    val selected = chapter.index == currentChapterIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                color = if (selected) {
                                    Color.White.copy(alpha = 0.14f)
                                } else {
                                    Color.Transparent
                                },
                                shape = RoundedCornerShape(8.dp),
                            )
                            .clickable(
                                onClickLabel = "跳转到${chapter.title}",
                                onClick = { onSelectChapter(chapter.index) },
                            )
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "${chapter.index + 1}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.56f),
                            modifier = Modifier.widthIn(min = 34.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = chapter.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White,
                                maxLines = 2,
                            )
                            Text(
                                text = "${chapter.pageCount.coerceAtLeast(0)} 页",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.52f),
                                maxLines = 1,
                            )
                        }
                        if (selected) {
                            Text(
                                text = "当前",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.86f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MangaPage(
    viewModel: MangaReaderViewModel,
    state: MangaReaderUiState,
    pageIndex: Int,
    modifier: Modifier,
    contentScale: ContentScale,
) {
    if (pageIndex !in 0 until state.totalPages) {
        Box(modifier = modifier.background(Color.Black))
        return
    }

    when {
        state.isPdf -> PdfPage(
            viewModel = viewModel,
            pageIndex = pageIndex,
            modifier = modifier,
            contentScale = contentScale,
        )
        state.remotePages.isNotEmpty() -> RemoteImagePage(
            viewModel = viewModel,
            pageIndex = pageIndex,
            pageIdentity = state.currentChapterId to state.remotePages.getOrNull(pageIndex),
            modifier = modifier,
            contentScale = contentScale,
        )
        else -> {
            AsyncImage(
                model = state.imagePaths.getOrNull(pageIndex),
                contentDescription = "第 ${pageIndex + 1} 页",
                modifier = modifier.background(Color.Black),
                contentScale = contentScale,
            )
        }
    }
}

/** 远程漫画页面：进入当前 Composable 时才请求这一页图片字节。 */
@Composable
private fun RemoteImagePage(
    viewModel: MangaReaderViewModel,
    pageIndex: Int,
    pageIdentity: Pair<String?, RemoteMangaPage?>,
    modifier: Modifier,
    contentScale: ContentScale,
) {
    var renderAttempt by remember(pageIndex, pageIdentity) { mutableStateOf(0) }
    val renderState by produceState<RemotePageRenderState>(
        RemotePageRenderState.Loading,
        pageIndex,
        pageIdentity,
        renderAttempt,
    ) {
        value = RemotePageRenderState.Loading
        val bitmap = viewModel.loadRemotePage(pageIndex)
        value = if (bitmap != null) {
            RemotePageRenderState.Success(bitmap)
        } else {
            RemotePageRenderState.Failed
        }
    }

    Box(
        modifier = modifier.background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        when (val state = renderState) {
            RemotePageRenderState.Loading -> CircularProgressIndicator(color = Color.White)
            RemotePageRenderState.Failed -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "图片加载失败",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Button(onClick = { renderAttempt++ }) {
                        Text("重试")
                    }
                }
            }
            is RemotePageRenderState.Success -> {
                val imageModifier = if (contentScale == ContentScale.FillWidth) {
                    Modifier.fillMaxWidth()
                } else {
                    Modifier.fillMaxSize()
                }
                Image(
                    bitmap = state.bitmap,
                    contentDescription = "第 ${pageIndex + 1} 页",
                    modifier = imageModifier,
                    contentScale = contentScale,
                )
            }
        }
    }
}

/** PDF 页面：异步渲染为 ImageBitmap */
@Composable
private fun PdfPage(
    viewModel: MangaReaderViewModel,
    pageIndex: Int,
    modifier: Modifier,
    contentScale: ContentScale,
) {
    var widthPx by remember { mutableStateOf(1080) }
    var renderAttempt by remember(pageIndex, widthPx) { mutableStateOf(0) }

    val renderState by produceState<PdfPageRenderState>(
        PdfPageRenderState.Loading,
        pageIndex,
        widthPx,
        renderAttempt,
    ) {
        value = PdfPageRenderState.Loading
        val bitmap = viewModel.renderPdfPage(pageIndex, widthPx)
        value = if (bitmap != null) {
            PdfPageRenderState.Success(bitmap)
        } else {
            PdfPageRenderState.Failed
        }
    }

    Box(
        modifier = modifier
            .background(Color.Black)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) },
        contentAlignment = Alignment.Center,
    ) {
        when (val state = renderState) {
            PdfPageRenderState.Loading -> CircularProgressIndicator(color = Color.White)
            PdfPageRenderState.Failed -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "页面渲染失败",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Button(onClick = { renderAttempt++ }) {
                        Text("重试")
                    }
                }
            }
            is PdfPageRenderState.Success -> {
                val imageModifier = if (contentScale == ContentScale.FillWidth) {
                    Modifier.fillMaxWidth()
                } else {
                    Modifier.fillMaxSize()
                }
                Image(
                    bitmap = state.bitmap,
                    contentDescription = "第 ${pageIndex + 1} 页",
                    modifier = imageModifier,
                    contentScale = contentScale,
                )
            }
        }
    }
}
