package app.reader.feature.reader.novel

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.reader.core.ReaderDeviceEffect
import app.reader.core.ReaderHapticType
import app.reader.core.rememberReaderDeviceController
import app.reader.data.repository.NovelReaderPreferences
import app.reader.domain.model.NovelReaderTheme
import app.reader.domain.model.label
import app.reader.feature.reader.component.CompactReaderSlider
import app.reader.feature.reader.component.ReadingDeviceControls
import app.reader.feature.reader.component.ReaderRecoveryState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.ceil
import kotlin.math.roundToInt

private const val NOVEL_CHROME_AUTO_HIDE_MS = 3500L
private const val PAGINATION_CHUNK_SIZE = 1800
private const val NOVEL_PAGE_CACHE_AHEAD = 20

@Composable
fun NovelReaderScreen(
    viewModel: NovelReaderViewModel,
    onClose: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val textMeasurer = rememberTextMeasurer()
    val palette = state.preferences.theme.palette()
    var chromeVisible by remember { mutableStateOf(true) }
    var settingsVisible by remember { mutableStateOf(false) }
    var chapterListVisible by remember { mutableStateOf(false) }
    var currentChapterTitle by remember { mutableStateOf("") }
    var percentText by remember { mutableStateOf("0%") }
    val displayChapterTitle = state.currentChapterTitle.ifBlank { currentChapterTitle }
    val deviceController = rememberReaderDeviceController()
    val deviceControls = state.deviceControls
    val hasReadableContent = !state.isLoading && state.errorMessage == null && state.text.isNotBlank()
    val hasChapterList = state.chapterToc.isNotEmpty()

    ReaderDeviceEffect(
        controller = deviceController,
        keepScreenOn = deviceControls.keepScreenOn,
        brightnessOverride = if (deviceControls.brightnessOverrideEnabled) deviceControls.brightness else null,
    )

    DisposableEffect(viewModel) {
        onDispose { viewModel.flushProgress() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background),
    ) {
        when {
            state.isLoading -> {
                CircularProgressIndicator(
                    color = palette.accent,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            state.errorMessage != null -> {
                ReaderRecoveryState(
                    title = "小说加载失败",
                    message = state.errorMessage.orEmpty(),
                    contentColor = palette.content,
                    onRetry = viewModel::retryLoad,
                    onBack = { viewModel.closeReader(onClose) },
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            state.text.isBlank() -> {
                ReaderRecoveryState(
                    title = "没有可显示的正文",
                    message = "文件内容为空或无法解析为正文。",
                    contentColor = palette.content,
                    onRetry = viewModel::retryLoad,
                    onBack = { viewModel.closeReader(onClose) },
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            else -> {
                NovelPagedContent(
                    state = state,
                    palette = palette,
                    textMeasurer = textMeasurer,
                    onTap = { chromeVisible = !chromeVisible },
                    onPageCountChanged = viewModel::onPageCountChanged,
                    onPageChanged = { page, offset -> viewModel.onPageChanged(page, offset) },
                    onUserPageChanged = { page, offset -> viewModel.onPageChanged(page, offset) },
                    onPreviousChapterBoundary = viewModel::goToPreviousChapterFromPageBoundary,
                    onNextChapterBoundary = viewModel::goToNextChapterFromPageBoundary,
                    onReadingMetaChanged = { chapterTitle, percent ->
                        currentChapterTitle = chapterTitle
                        percentText = percent
                    },
                )
            }
        }

        if (hasReadableContent) {
            NovelTopBar(
                visible = chromeVisible,
                title = state.bookTitle,
                chapterTitle = displayChapterTitle,
                isBookmarked = state.isCurrentPageBookmarked,
                hasChapterList = hasChapterList,
                palette = palette,
                onBack = { viewModel.closeReader(onClose) },
                onOpenChapterList = { chapterListVisible = true },
                onToggleBookmark = {
                    deviceController.performHaptic(ReaderHapticType.MEDIUM)
                    viewModel.toggleBookmark()
                },
            )

            NovelBottomBar(
                visible = chromeVisible,
                settingsVisible = settingsVisible,
                currentPage = state.currentPage,
                totalPages = state.totalPages,
                percentText = percentText,
                chapterTitle = displayChapterTitle,
                currentChapterIndex = state.currentChapterIndex,
                chapterCount = state.chapterCount,
                hasChapterList = hasChapterList,
                preferences = state.preferences,
                palette = palette,
                keepScreenOn = deviceControls.keepScreenOn,
                brightnessOverrideEnabled = deviceControls.brightnessOverrideEnabled,
                brightness = deviceControls.brightness,
                onToggleSettings = { settingsVisible = !settingsVisible },
                onPageSlide = viewModel::onPageChanged,
                onOpenChapterList = { chapterListVisible = true },
                onPreviousChapter = viewModel::goToPreviousChapter,
                onNextChapter = viewModel::goToNextChapter,
                onIncreaseFontSize = viewModel::increaseFontSize,
                onDecreaseFontSize = viewModel::decreaseFontSize,
                onIncreaseLineHeight = viewModel::increaseLineHeight,
                onDecreaseLineHeight = viewModel::decreaseLineHeight,
                onSelectTheme = viewModel::setTheme,
                onKeepScreenOnChange = viewModel::setKeepScreenOn,
                onBrightnessOverrideEnabledChange = viewModel::setBrightnessOverrideEnabled,
                onBrightnessChange = viewModel::setBrightness,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    if (chapterListVisible && hasChapterList) {
        NovelChapterListSheet(
            chapters = state.chapterToc,
            currentChapterIndex = state.currentChapterIndex,
            palette = palette,
            onDismiss = { chapterListVisible = false },
            onSelectChapter = { chapterIndex ->
                chapterListVisible = false
                viewModel.goToChapter(chapterIndex)
            },
        )
    }

    LaunchedEffect(hasReadableContent, chromeVisible, settingsVisible, chapterListVisible) {
        if (hasReadableContent && chromeVisible && !settingsVisible && !chapterListVisible) {
            delay(NOVEL_CHROME_AUTO_HIDE_MS)
            chromeVisible = false
        }
    }
}

@Composable
private fun NovelPagedContent(
    state: NovelReaderUiState,
    palette: NovelPalette,
    textMeasurer: TextMeasurer,
    onTap: () -> Unit,
    onPageCountChanged: (Int) -> Unit,
    onPageChanged: (Int, Int) -> Unit,
    onUserPageChanged: (Int, Int) -> Unit,
    onPreviousChapterBoundary: () -> Unit,
    onNextChapterBoundary: () -> Unit,
    onReadingMetaChanged: (String, String) -> Unit,
) {
    val textStyle = TextStyle(
        color = palette.content,
        fontSize = state.preferences.fontSizeSp.sp,
        lineHeight = (state.preferences.fontSizeSp * state.preferences.lineHeightMultiplier).sp,
        fontFamily = FontFamily.Serif,
    )
    val latestOnPreviousChapterBoundary by rememberUpdatedState(onPreviousChapterBoundary)
    val latestOnNextChapterBoundary by rememberUpdatedState(onNextChapterBoundary)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 68.dp),
    ) {
        val widthPx = constraints.maxWidth
        val heightPx = constraints.maxHeight
        val pagination = remember(
            state.text,
            widthPx,
            heightPx,
            state.preferences.fontSizeSp,
            state.preferences.lineHeightMultiplier,
        ) {
            NovelPaginationCache(
                text = state.text,
                textMeasurer = textMeasurer,
                textStyle = textStyle,
                widthPx = widthPx,
                heightPx = heightPx,
            )
        }
        val contentPageCount = pagination.displayPageCount()
        val hasPreviousBoundaryPage = state.chapterToc.isNotEmpty() && state.currentChapterIndex > 0
        val hasNextBoundaryPage = state.chapterToc.isNotEmpty() &&
            state.currentChapterIndex < state.chapterCount - 1 &&
            pagination.isComplete
        val leadingBoundaryPageCount = if (hasPreviousBoundaryPage) 1 else 0
        val pagerPageCount = contentPageCount + leadingBoundaryPageCount + if (hasNextBoundaryPage) 1 else 0
        val requestedInitialPage = state.currentPage.coerceAtLeast(0)
        val initialPage = requestedInitialPage.coerceIn(0, contentPageCount - 1) + leadingBoundaryPageCount
        val pagerState = rememberPagerState(initialPage = initialPage) { pagerPageCount }

        LaunchedEffect(pagination, requestedInitialPage) {
            pagination.ensureWindow(requestedInitialPage)
            onPageCountChanged(pagination.displayPageCount())
        }

        LaunchedEffect(contentPageCount, pagerPageCount, pagination.isComplete) {
            val displayPageCount = pagination.displayPageCount()
            onPageCountChanged(displayPageCount)
            if (pagerState.currentPage >= pagerPageCount) {
                pagerState.scrollToPage(pagerPageCount - 1)
            }
        }

        LaunchedEffect(state.shouldOpenAtChapterEnd, pagination) {
            if (state.shouldOpenAtChapterEnd) {
                pagination.ensureComplete()
                val targetPage = pagination.lastKnownPageIndex()
                val page = pagination.pageAt(targetPage)
                if (page != null) {
                    onPageCountChanged(pagination.displayPageCount())
                    onPageChanged(targetPage, page.start)
                }
            }
        }

        LaunchedEffect(state.currentPage, pagination.knownPageCount, pagination.isComplete, state.text) {
            if (state.shouldOpenAtChapterEnd) {
                return@LaunchedEffect
            }
            pagination.ensureWindow(state.currentPage)
            val page = pagination.pageAt(state.currentPage.coerceIn(0, pagination.lastKnownPageIndex()))
            val percent = if (page != null && state.text.isNotEmpty()) {
                "${(page.end.toFloat() / state.text.length.toFloat() * 100f).coerceIn(0f, 100f).roundToInt()}%"
            } else {
                "0%"
            }
            onReadingMetaChanged(page?.chapterTitle.orEmpty(), percent)
            onPageCountChanged(pagination.displayPageCount())
        }

        LaunchedEffect(
            state.currentPage,
            state.currentCharacterOffset,
            state.hasKnownCharacterOffset,
            state.shouldOpenAtChapterEnd,
            pagination,
        ) {
            if (state.shouldOpenAtChapterEnd) {
                return@LaunchedEffect
            }
            val targetPage = if (state.hasKnownCharacterOffset) {
                pagination.pageIndexForOffset(state.currentCharacterOffset)
            } else {
                state.currentPage.coerceAtLeast(0)
            }
            pagination.ensureWindow(targetPage)
            val safeTarget = targetPage.coerceIn(0, pagination.lastKnownPageIndex())
            val safePagerTarget = safeTarget + leadingBoundaryPageCount
            if (pagerState.currentPage != safePagerTarget && !pagerState.isScrollInProgress) {
                pagerState.scrollToPage(safePagerTarget)
            }
            val page = pagination.pageAt(safeTarget)
            if (page != null && (
                    state.currentPage != safeTarget ||
                        state.currentCharacterOffset != page.start ||
                        !state.hasKnownCharacterOffset
                )
            ) {
                onPageChanged(safeTarget, page.start)
            }
        }

        LaunchedEffect(
            pagerState,
            pagination,
            hasPreviousBoundaryPage,
            hasNextBoundaryPage,
            pagerPageCount,
            leadingBoundaryPageCount,
            state.shouldOpenAtChapterEnd,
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
                    if (!hasSeenInitialPage || state.shouldOpenAtChapterEnd) {
                        hasSeenInitialPage = true
                        return@collectLatest
                    }

                    val contentPage = pagerPage - leadingBoundaryPageCount
                    pagination.ensureWindow(contentPage)
                    val safePage = contentPage.coerceIn(0, pagination.lastKnownPageIndex())
                    val pageData = pagination.pageAt(safePage)
                    if (pageData != null) {
                        onUserPageChanged(safePage, pageData.start)
                        onPageCountChanged(pagination.displayPageCount())
                    }
                }
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { onTap() })
                },
            key = { it },
        ) { pagerPage ->
            val isPreviousBoundaryPage = hasPreviousBoundaryPage && pagerPage == 0
            val isNextBoundaryPage = hasNextBoundaryPage && pagerPage == pagerPageCount - 1
            val contentPage = pagerPage - leadingBoundaryPageCount

            LaunchedEffect(contentPage, pagination, isPreviousBoundaryPage, isNextBoundaryPage) {
                if (!isPreviousBoundaryPage && !isNextBoundaryPage) {
                    pagination.ensureWindow(contentPage)
                    onPageCountChanged(pagination.displayPageCount())
                }
            }

            when {
                isPreviousBoundaryPage -> NovelChapterBoundaryPage(
                    text = "正在进入上一章",
                    palette = palette,
                )
                isNextBoundaryPage -> NovelChapterBoundaryPage(
                    text = "正在进入下一章",
                    palette = palette,
                )
                else -> {
                    val pageData = pagination.pageAt(contentPage)
                    if (pageData == null) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = palette.accent)
                        }
                    } else {
                        Text(
                            text = pageData.text,
                            style = textStyle,
                            overflow = TextOverflow.Clip,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NovelChapterBoundaryPage(
    text: String,
    palette: NovelPalette,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.content.copy(alpha = 0.68f),
        )
    }
}

@Composable
private fun NovelTopBar(
    visible: Boolean,
    title: String,
    chapterTitle: String,
    isBookmarked: Boolean,
    hasChapterList: Boolean,
    palette: NovelPalette,
    onBack: () -> Unit,
    onOpenChapterList: () -> Unit,
    onToggleBookmark: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.chrome)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    tint = palette.chromeContent,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.chromeContent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (chapterTitle.isNotBlank()) {
                    Text(
                        text = chapterTitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.chromeContent.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (hasChapterList) {
                IconButton(onClick = onOpenChapterList) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.FormatListBulleted,
                        contentDescription = "打开章节目录",
                        tint = palette.chromeContent,
                    )
                }
            }
            IconButton(onClick = onToggleBookmark) {
                Icon(
                    imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                    contentDescription = if (isBookmarked) "移除书签" else "添加书签",
                    tint = palette.chromeContent,
                )
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun NovelChapterListSheet(
    chapters: List<NovelChapterTocItem>,
    currentChapterIndex: Int,
    palette: NovelPalette,
    onDismiss: () -> Unit,
    onSelectChapter: (Int) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState()
    val initialIndex = currentChapterIndex.coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.background,
        contentColor = palette.content,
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
                    color = palette.content,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${chapters.size} 章",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.content.copy(alpha = 0.64f),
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
                                    palette.accent.copy(alpha = 0.16f)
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
                            color = palette.content.copy(alpha = 0.56f),
                            modifier = Modifier.widthIn(min = 34.dp),
                        )
                        Text(
                            text = chapter.title,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.content,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "当前章节",
                                tint = palette.accent,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NovelBottomBar(
    visible: Boolean,
    settingsVisible: Boolean,
    currentPage: Int,
    totalPages: Int,
    percentText: String,
    chapterTitle: String,
    currentChapterIndex: Int,
    chapterCount: Int,
    hasChapterList: Boolean,
    preferences: NovelReaderPreferences,
    palette: NovelPalette,
    keepScreenOn: Boolean,
    brightnessOverrideEnabled: Boolean,
    brightness: Float,
    onToggleSettings: () -> Unit,
    onPageSlide: (Int) -> Unit,
    onOpenChapterList: () -> Unit,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onIncreaseFontSize: () -> Unit,
    onDecreaseFontSize: () -> Unit,
    onIncreaseLineHeight: () -> Unit,
    onDecreaseLineHeight: () -> Unit,
    onSelectTheme: (NovelReaderTheme) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onBrightnessOverrideEnabledChange: (Boolean) -> Unit,
    onBrightnessChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val safeTotalPages = totalPages.coerceAtLeast(1)
    val safeCurrentPage = currentPage.coerceIn(0, safeTotalPages - 1)

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .background(palette.chrome)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (chapterCount > 1) {
                NovelChapterNavigationRow(
                    chapterTitle = chapterTitle,
                    currentChapterIndex = currentChapterIndex,
                    chapterCount = chapterCount,
                    hasChapterList = hasChapterList,
                    palette = palette,
                    onOpenChapterList = onOpenChapterList,
                    onPreviousChapter = onPreviousChapter,
                    onNextChapter = onNextChapter,
                )
            }
            NovelPageProgressRow(
                currentPage = safeCurrentPage,
                totalPages = safeTotalPages,
                percentText = percentText,
                palette = palette,
                onPageSlide = onPageSlide,
                onToggleSettings = onToggleSettings,
            )
            AnimatedVisibility(visible = settingsVisible) {
                NovelReaderSettingsPanel(
                    preferences = preferences,
                    palette = palette,
                    onIncreaseFontSize = onIncreaseFontSize,
                    onDecreaseFontSize = onDecreaseFontSize,
                    onIncreaseLineHeight = onIncreaseLineHeight,
                    onDecreaseLineHeight = onDecreaseLineHeight,
                    onSelectTheme = onSelectTheme,
                    keepScreenOn = keepScreenOn,
                    brightnessOverrideEnabled = brightnessOverrideEnabled,
                    brightness = brightness,
                    onKeepScreenOnChange = onKeepScreenOnChange,
                    onBrightnessOverrideEnabledChange = onBrightnessOverrideEnabledChange,
                    onBrightnessChange = onBrightnessChange,
                )
            }
        }
    }
}

@Composable
private fun NovelChapterNavigationRow(
    chapterTitle: String,
    currentChapterIndex: Int,
    chapterCount: Int,
    hasChapterList: Boolean,
    palette: NovelPalette,
    onOpenChapterList: () -> Unit,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
) {
    val safeIndex = currentChapterIndex.coerceIn(0, chapterCount - 1)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CompactChromeIconButton(
            contentDescription = "上一章",
            onClick = onPreviousChapter,
            enabled = safeIndex > 0,
        ) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = null, tint = palette.chromeContent)
        }
        CompactChromeIconButton(
            contentDescription = "打开章节目录",
            onClick = onOpenChapterList,
            enabled = hasChapterList,
        ) {
            Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, contentDescription = null, tint = palette.chromeContent)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${safeIndex + 1} / $chapterCount",
                style = MaterialTheme.typography.labelSmall,
                color = palette.chromeContent.copy(alpha = 0.72f),
                maxLines = 1,
            )
            Text(
                text = chapterTitle.ifBlank { "当前章节" },
                style = MaterialTheme.typography.labelMedium,
                color = palette.chromeContent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        CompactChromeIconButton(
            contentDescription = "下一章",
            onClick = onNextChapter,
            enabled = safeIndex < chapterCount - 1,
        ) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = palette.chromeContent)
        }
    }
}

@Composable
private fun NovelPageProgressRow(
    currentPage: Int,
    totalPages: Int,
    percentText: String,
    palette: NovelPalette,
    onPageSlide: (Int) -> Unit,
    onToggleSettings: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "${currentPage + 1} / $totalPages",
            style = MaterialTheme.typography.labelSmall,
            color = palette.chromeContent.copy(alpha = 0.88f),
            modifier = Modifier.widthIn(min = 48.dp),
        )
        if (totalPages > 1) {
            CompactReaderSlider(
                value = currentPage.toFloat(),
                onValueChange = { onPageSlide(it.roundToInt().coerceIn(0, totalPages - 1)) },
                valueRange = 0f..(totalPages - 1).toFloat(),
                activeColor = palette.chromeContent,
                inactiveColor = palette.chromeContent.copy(alpha = 0.26f),
                modifier = Modifier.weight(1f),
            )
        } else {
            Box(modifier = Modifier.weight(1f))
        }
        Text(
            text = percentText,
            style = MaterialTheme.typography.labelSmall,
            color = palette.chromeContent.copy(alpha = 0.72f),
            modifier = Modifier.widthIn(min = 34.dp),
        )
        CompactChromeIconButton(
            contentDescription = "阅读设置",
            onClick = onToggleSettings,
        ) {
            Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = null,
                tint = palette.chromeContent,
            )
        }
    }
}

@Composable
private fun NovelReaderSettingsPanel(
    preferences: NovelReaderPreferences,
    palette: NovelPalette,
    onIncreaseFontSize: () -> Unit,
    onDecreaseFontSize: () -> Unit,
    onIncreaseLineHeight: () -> Unit,
    onDecreaseLineHeight: () -> Unit,
    onSelectTheme: (NovelReaderTheme) -> Unit,
    keepScreenOn: Boolean,
    brightnessOverrideEnabled: Boolean,
    brightness: Float,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onBrightnessOverrideEnabledChange: (Boolean) -> Unit,
    onBrightnessChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ReadingDeviceControls(
            keepScreenOn = keepScreenOn,
            brightnessOverrideEnabled = brightnessOverrideEnabled,
            brightness = brightness,
            contentColor = palette.chromeContent,
            onKeepScreenOnChange = onKeepScreenOnChange,
            onBrightnessOverrideEnabledChange = onBrightnessOverrideEnabledChange,
            onBrightnessChange = onBrightnessChange,
            compact = true,
        )
        ReaderSettingStepper(
            title = "字号",
            value = "${preferences.fontSizeSp}sp",
            palette = palette,
            onDecrease = onDecreaseFontSize,
            onIncrease = onIncreaseFontSize,
        )
        ReaderSettingStepper(
            title = "行距",
            value = "${(preferences.lineHeightMultiplier * 10).roundToInt() / 10f}x",
            palette = palette,
            onDecrease = onDecreaseLineHeight,
            onIncrease = onIncreaseLineHeight,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            NovelReaderTheme.entries.forEach { theme ->
                FilterChip(
                    selected = preferences.theme == theme,
                    onClick = { onSelectTheme(theme) },
                    label = { Text(theme.label()) },
                    leadingIcon = {
                        if (preferences.theme == theme) {
                            Icon(Icons.Rounded.Check, contentDescription = null)
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun ReaderSettingStepper(
    title: String,
    value: String,
    palette: NovelPalette,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.chromeContent,
            modifier = Modifier.weight(1f),
        )
        CompactChromeIconButton(
            contentDescription = "减小$title",
            onClick = onDecrease,
        ) {
            Icon(Icons.Rounded.Remove, contentDescription = null, tint = palette.chromeContent)
        }
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.chromeContent,
            modifier = Modifier.widthIn(min = 44.dp),
        )
        CompactChromeIconButton(
            contentDescription = "增大$title",
            onClick = onIncrease,
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, tint = palette.chromeContent)
        }
    }
}

@Composable
private fun CompactChromeIconButton(
    contentDescription: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    icon: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clickable(
                enabled = enabled,
                onClickLabel = contentDescription,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        icon()
    }
}

private data class NovelPage(
    val text: String,
    val start: Int,
    val end: Int,
    val chapterTitle: String,
)

private data class NovelChapterMarker(
    val offset: Int,
    val title: String,
)

private data class NovelPalette(
    val background: Color,
    val content: Color,
    val chrome: Color,
    val chromeContent: Color,
    val accent: Color,
)

private class NovelPaginationCache(
    private val text: String,
    private val textMeasurer: TextMeasurer,
    private val textStyle: TextStyle,
    private val widthPx: Int,
    private val heightPx: Int,
) {
    private val chapters = detectChapterMarkers(text)
    private val pages = mutableStateListOf<NovelPage>()
    var isComplete by mutableStateOf(false)
        private set

    val knownPageCount: Int
        get() = pages.size

    fun pageAt(index: Int): NovelPage? = pages.getOrNull(index)

    fun lastKnownPageIndex(): Int = (pages.size - 1).coerceAtLeast(0)

    fun displayPageCount(): Int {
        if (pages.isEmpty()) return 1
        if (isComplete) return pages.size.coerceAtLeast(1)

        val samplePages = pages.takeLast(minOf(8, pages.size))
        val averageChars = samplePages
            .map { (it.end - it.start).coerceAtLeast(1) }
            .average()
            .coerceAtLeast(1.0)
        val estimated = ceil(text.length / averageChars).toInt()
        return maxOf(pages.size + 1, estimated, 1)
    }

    fun ensureWindow(page: Int, ahead: Int = NOVEL_PAGE_CACHE_AHEAD) {
        val targetPage = if (page > Int.MAX_VALUE - ahead) {
            Int.MAX_VALUE
        } else {
            page + ahead
        }
        ensurePage(targetPage.coerceAtLeast(0))
    }

    fun ensureComplete() {
        ensurePage(Int.MAX_VALUE)
    }

    fun pageIndexForOffset(offset: Int): Int {
        val safeOffset = offset.coerceIn(0, text.length)
        ensurePage(0)
        while (!isComplete && pages.lastOrNull()?.end?.let { it <= safeOffset } == true) {
            appendNextPage()
        }
        val index = pages.indexOfLast { it.start <= safeOffset }
        return index.coerceAtLeast(0)
    }

    private fun ensurePage(page: Int) {
        while (!isComplete && pages.size <= page) {
            appendNextPage()
        }
    }

    private fun appendNextPage() {
        if (text.isBlank() || widthPx <= 0 || heightPx <= 0) {
            isComplete = true
            return
        }

        var start = pages.lastOrNull()?.end ?: 0
        while (start < text.length && text[start].isWhitespace()) {
            start++
        }
        if (start >= text.length) {
            isComplete = true
            return
        }

        val end = findPageEnd(
            text = text,
            start = start,
            textMeasurer = textMeasurer,
            textStyle = textStyle,
            widthPx = widthPx,
            heightPx = heightPx,
        )
        val safeEnd = end.coerceIn(start + 1, text.length)
        pages += NovelPage(
            text = text.substring(start, safeEnd).trim(),
            start = start,
            end = safeEnd,
            chapterTitle = chapters.chapterFor(start),
        )
        if (safeEnd >= text.length) {
            isComplete = true
        }
    }
}

private fun findPageEnd(
    text: String,
    start: Int,
    textMeasurer: TextMeasurer,
    textStyle: TextStyle,
    widthPx: Int,
    heightPx: Int,
): Int {
    fun fits(endExclusive: Int): Boolean {
        val layout = textMeasurer.measure(
            text = AnnotatedString(text.substring(start, endExclusive).trimEnd()),
            style = textStyle,
            overflow = TextOverflow.Clip,
            softWrap = true,
            constraints = Constraints(maxWidth = widthPx),
        )
        return layout.size.height <= heightPx
    }

    var high = minOf(text.length, start + PAGINATION_CHUNK_SIZE)
    var low = start + 1
    while (high < text.length && fits(high)) {
        low = high
        high = minOf(text.length, high + PAGINATION_CHUNK_SIZE)
    }
    if (high == text.length && fits(high)) {
        return text.length
    }

    var left = low
    var right = high
    while (left < right) {
        val mid = (left + right + 1) / 2
        if (fits(mid)) {
            left = mid
        } else {
            right = mid - 1
        }
    }
    return findNaturalBreak(text, start, left)
}

private fun findNaturalBreak(text: String, start: Int, candidate: Int): Int {
    if (candidate >= text.length) return text.length
    val lowerBound = start + ((candidate - start) * 0.7f).roundToInt()
    for (index in candidate downTo lowerBound.coerceAtLeast(start + 1)) {
        val char = text.getOrNull(index - 1) ?: continue
        if (char.isNaturalBreak()) return index
    }
    return candidate
}

private fun detectChapterMarkers(text: String): List<NovelChapterMarker> {
    val pattern = Regex(
        pattern = """^(第[一二三四五六七八九十百千万零〇0-9]+[章节回卷集部].*|Chapter\s+[0-9]+.*)$""",
        option = RegexOption.IGNORE_CASE,
    )
    val markers = mutableListOf<NovelChapterMarker>()
    var offset = 0
    text.lineSequence().forEach { line ->
        val title = line.trim()
        if (title.length in 2..80 && pattern.matches(title)) {
            markers += NovelChapterMarker(offset = offset, title = title)
        }
        offset += line.length + 1
    }
    return markers
}

private fun List<NovelChapterMarker>.chapterFor(offset: Int): String =
    lastOrNull { it.offset <= offset }?.title.orEmpty()

private fun NovelReaderTheme.palette(): NovelPalette = when (this) {
    NovelReaderTheme.PAPER -> NovelPalette(
        background = Color(0xFFF7F5EE),
        content = Color(0xFF14141A),
        chrome = Color(0xE6F7F5EE),
        chromeContent = Color(0xFF14141A),
        accent = Color(0xFFC0392B),
    )
    NovelReaderTheme.NIGHT -> NovelPalette(
        background = Color(0xFF1C1B19),
        content = Color(0xFFE8E0D2),
        chrome = Color(0xE61C1B19),
        chromeContent = Color(0xFFE8E0D2),
        accent = Color(0xFFD66B5D),
    )
    NovelReaderTheme.OLED -> NovelPalette(
        background = Color.Black,
        content = Color(0xFFECECEC),
        chrome = Color(0xE6000000),
        chromeContent = Color(0xFFECECEC),
        accent = Color(0xFFB8D8FF),
    )
    NovelReaderTheme.GREEN -> NovelPalette(
        background = Color(0xFFEAF5E5),
        content = Color(0xFF19361E),
        chrome = Color(0xE6EAF5E5),
        chromeContent = Color(0xFF19361E),
        accent = Color(0xFF3D7A4B),
    )
}

private fun Char.isNaturalBreak(): Boolean =
    isWhitespace() || this in setOf('。', '！', '？', '；', '，', '.', '!', '?', ';', ',')
