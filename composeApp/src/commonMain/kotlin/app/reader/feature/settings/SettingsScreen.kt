package app.reader.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.reader.core.currentPlatform
import app.reader.domain.model.MangaReadingMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: SettingsViewModel) {
    val state by viewModel.state.collectAsState()
    val platform = remember { currentPlatform() }
    Scaffold(
        topBar = { TopAppBar(title = { Text("设置") }) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            ListItem(
                headlineContent = { Text("阅读偏好") },
                supportingContent = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("漫画默认阅读模式")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MangaReadingMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = state.defaultMangaMode == mode,
                                    onClick = { viewModel.setDefaultMangaMode(mode) },
                                    label = { Text(mode.label()) },
                                )
                            }
                        }
                    }
                },
            )
            HorizontalDivider()
            ListItem(
                headlineContent = { Text("数据源") },
                supportingContent = { Text("本地、远程刮削（M6 启用）") },
            )
            HorizontalDivider()
            ListItem(
                headlineContent = { Text("关于") },
                supportingContent = { Text("Reader · ${platform.name}") },
            )
            HorizontalDivider()
            Text(
                text = "M3 漫画阅读器增强开发中",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

private fun MangaReadingMode.label(): String = when (this) {
    MangaReadingMode.HORIZONTAL -> "横向翻页"
    MangaReadingMode.VERTICAL -> "韩漫竖滚"
    MangaReadingMode.DOUBLE_PAGE -> "双页平铺"
}
