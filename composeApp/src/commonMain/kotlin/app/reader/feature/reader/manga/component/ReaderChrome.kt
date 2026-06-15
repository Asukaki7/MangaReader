package app.reader.feature.reader.manga.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.reader.domain.model.MangaReadingMode
import app.reader.feature.reader.component.CompactReaderSlider
import app.reader.feature.reader.component.ReadingDeviceControls
import kotlin.math.roundToInt

private val ChromeBackground = Color.Black.copy(alpha = 0.54f)
private const val CHROME_ANIM_DURATION = 220

@Composable
fun ReaderTopBar(
    visible: Boolean,
    title: String,
    isRtl: Boolean,
    readingMode: MangaReadingMode,
    defaultReadingMode: MangaReadingMode,
    hasBookModeOverride: Boolean,
    isBookmarked: Boolean,
    onBack: () -> Unit,
    onToggleBookmark: () -> Unit,
    onToggleDirection: () -> Unit,
    onSelectReadingMode: (MangaReadingMode) -> Unit,
    onUseDefaultReadingMode: () -> Unit,
) {
    var showModeMenu by remember { mutableStateOf(false) }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(ChromeBackground)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 4.dp, vertical = 8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回",
                        tint = Color.White,
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                )
                IconButton(onClick = onToggleBookmark) {
                    Icon(
                        imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = if (isBookmarked) "移除书签" else "添加书签",
                        tint = Color.White,
                    )
                }
                Box {
                    IconButton(onClick = { showModeMenu = true }) {
                        Icon(
                            Icons.Rounded.Settings,
                            contentDescription = "阅读模式：${readingMode.label()}",
                            tint = Color.White,
                        )
                    }
                    DropdownMenu(
                        expanded = showModeMenu,
                        onDismissRequest = { showModeMenu = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("跟随全局（${defaultReadingMode.label()}）") },
                            onClick = {
                                showModeMenu = false
                                onUseDefaultReadingMode()
                            },
                            enabled = hasBookModeOverride,
                        )
                        MangaReadingMode.entries.forEach { mode ->
                            DropdownMenuItem(
                                text = { Text(mode.label()) },
                                onClick = {
                                    showModeMenu = false
                                    onSelectReadingMode(mode)
                                },
                                leadingIcon = {
                                    if (readingMode == mode && hasBookModeOverride) {
                                        Icon(Icons.Rounded.Check, contentDescription = null)
                                    }
                                },
                            )
                        }
                    }
                }
                IconButton(onClick = onToggleDirection) {
                    Icon(
                        Icons.Rounded.SwapHoriz,
                        contentDescription = if (isRtl) "切换为 LTR" else "切换为 RTL",
                        tint = Color.White,
                    )
                }
            }
        }
    }
}

private fun MangaReadingMode.label(): String = when (this) {
    MangaReadingMode.HORIZONTAL -> "横向翻页"
    MangaReadingMode.VERTICAL -> "韩漫竖滚"
    MangaReadingMode.DOUBLE_PAGE -> "双页平铺"
}

@Composable
fun ReaderBottomBar(
    visible: Boolean,
    currentPage: Int,
    totalPages: Int,
    keepScreenOn: Boolean,
    brightnessOverrideEnabled: Boolean,
    brightness: Float,
    onPageSlide: (Int) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onBrightnessOverrideEnabledChange: (Boolean) -> Unit,
    onBrightnessChange: (Float) -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(ChromeBackground)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 14.dp, vertical = 6.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ReadingDeviceControls(
                    keepScreenOn = keepScreenOn,
                    brightnessOverrideEnabled = brightnessOverrideEnabled,
                    brightness = brightness,
                    contentColor = Color.White,
                    onKeepScreenOnChange = onKeepScreenOnChange,
                    onBrightnessOverrideEnabledChange = onBrightnessOverrideEnabledChange,
                    onBrightnessChange = onBrightnessChange,
                    compact = true,
                )
                if (totalPages > 1) {
                    PageSliderRow(
                        currentPage = currentPage,
                        totalPages = totalPages,
                        onPageSlide = onPageSlide,
                    )
                }
            }
        }
    }
}

@Composable
private fun PageSliderRow(
    currentPage: Int,
    totalPages: Int,
    onPageSlide: (Int) -> Unit,
) {
    val safeTotal = totalPages.coerceAtLeast(1)
    val safeCurrent = currentPage.coerceIn(0, safeTotal - 1)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "${safeCurrent + 1} / $safeTotal",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.86f),
            modifier = Modifier.widthIn(min = 46.dp),
        )
        CompactReaderSlider(
            value = safeCurrent.toFloat(),
            onValueChange = { onPageSlide(it.roundToInt().coerceIn(0, safeTotal - 1)) },
            valueRange = 0f..(safeTotal - 1).toFloat(),
            activeColor = Color.White,
            inactiveColor = Color.White.copy(alpha = 0.28f),
            modifier = Modifier.weight(1f),
        )
    }
}
