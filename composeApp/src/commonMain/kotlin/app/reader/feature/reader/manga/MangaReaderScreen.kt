package app.reader.feature.reader.manga

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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

@Composable
fun MangaReaderScreen(
    viewModel: MangaReaderViewModel,
    onClose: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val savedPage by viewModel.savedPage.collectAsState()
    val deviceController = rememberReaderDeviceController()
    var keepScreenOn by rememberSaveable { mutableStateOf(true) }
    var brightnessOverrideEnabled by rememberSaveable { mutableStateOf(false) }
    var brightness by rememberSaveable { mutableStateOf(0.75f) }

    ReaderDeviceEffect(
        controller = deviceController,
        keepScreenOn = keepScreenOn,
        brightnessOverride = if (brightnessOverrideEnabled) brightness else null,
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
        val onReaderPageChanged: (Int) -> Unit = { page ->
            deviceController.performHaptic(ReaderHapticType.LIGHT)
            viewModel.onPageChanged(page)
        }

        when (state.readingMode) {
            MangaReadingMode.HORIZONTAL -> HorizontalPageReader(
                viewModel = viewModel,
                state = state,
                savedPage = savedPage,
                onPageChanged = onReaderPageChanged,
            )
            MangaReadingMode.VERTICAL -> VerticalScrollReader(
                viewModel = viewModel,
                state = state,
                savedPage = savedPage,
                onPageChanged = onReaderPageChanged,
            )
            MangaReadingMode.DOUBLE_PAGE -> DoublePageReader(
                viewModel = viewModel,
                state = state,
                savedPage = savedPage,
                onPageChanged = onReaderPageChanged,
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
            onBack = { viewModel.closeReader(onClose) },
            onToggleBookmark = {
                deviceController.performHaptic(ReaderHapticType.MEDIUM)
                viewModel.toggleBookmark()
            },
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
                keepScreenOn = keepScreenOn,
                brightnessOverrideEnabled = brightnessOverrideEnabled,
                brightness = brightness,
                onPageSlide = { page ->
                    viewModel.onPageChanged(page)
                },
                onKeepScreenOnChange = { keepScreenOn = it },
                onBrightnessOverrideEnabledChange = { brightnessOverrideEnabled = it },
                onBrightnessChange = {
                    brightness = it
                    brightnessOverrideEnabled = true
                },
            )
        }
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
) {
    val initialPage = savedPage.coerceIn(0, (state.totalPages - 1).coerceAtLeast(0))
    val pagerState = rememberPagerState(initialPage = initialPage) { state.totalPages }

    // 首次恢复到保存的页码
    var pageRestored by remember { mutableStateOf(false) }
    LaunchedEffect(savedPage) {
        if (!pageRestored && initialPage > 0) {
            pagerState.scrollToPage(initialPage)
            pageRestored = true
        }
    }

    // 监听翻页，通知 ViewModel
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .drop(1)
            .collectLatest { page -> onPageChanged(page) }
    }

    // Slider 拖动时同步 Pager
    LaunchedEffect(state.currentPage) {
        if (pagerState.currentPage != state.currentPage && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(state.currentPage)
        }
    }

    HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize(),
        reverseLayout = state.isRtl,
        beyondViewportPageCount = 1,
        key = { it },
    ) { page ->
        ZoomableImage(onTap = { viewModel.toggleChrome() }) {
            MangaPage(
                viewModel = viewModel,
                state = state,
                pageIndex = page,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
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
) {
    val spreadCount = ((state.totalPages + 1) / 2).coerceAtLeast(1)
    val initialSpread = (savedPage.coerceIn(0, (state.totalPages - 1).coerceAtLeast(0)) / 2)
        .coerceIn(0, spreadCount - 1)
    val pagerState = rememberPagerState(initialPage = initialSpread) { spreadCount }

    var pageRestored by remember { mutableStateOf(false) }
    LaunchedEffect(savedPage) {
        if (!pageRestored && initialSpread > 0) {
            pagerState.scrollToPage(initialSpread)
            pageRestored = true
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .drop(1)
            .collectLatest { spread -> onPageChanged(spread * 2) }
    }

    LaunchedEffect(state.currentPage) {
        val targetSpread = (state.currentPage / 2).coerceIn(0, spreadCount - 1)
        if (pagerState.currentPage != targetSpread && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(targetSpread)
        }
    }

    HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize(),
        reverseLayout = state.isRtl,
        beyondViewportPageCount = 1,
        key = { it },
    ) { spread ->
        ZoomableImage(onTap = { viewModel.toggleChrome() }) {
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

private fun spreadPages(spread: Int, totalPages: Int, isRtl: Boolean): List<Int> {
    val pages = listOf(spread * 2, spread * 2 + 1)
        .filter { it in 0 until totalPages }
    return if (isRtl) pages.reversed() else pages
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

    if (state.isPdf) {
        PdfPage(
            viewModel = viewModel,
            pageIndex = pageIndex,
            modifier = modifier,
            contentScale = contentScale,
        )
    } else {
        AsyncImage(
            model = state.imagePaths.getOrNull(pageIndex),
            contentDescription = "第 ${pageIndex + 1} 页",
            modifier = modifier.background(Color.Black),
            contentScale = contentScale,
        )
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
