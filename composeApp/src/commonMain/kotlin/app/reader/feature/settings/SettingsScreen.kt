package app.reader.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.reader.core.CopyMangaAuthResult
import app.reader.core.currentPlatform
import app.reader.core.rememberCopyMangaAuthLauncher
import app.reader.data.source.remote.VOMIC_MH_SOURCE_ID
import app.reader.data.source.remote.VOMIC_MH_SOURCE_NAME
import app.reader.domain.model.MangaReadingMode
import app.reader.domain.model.NovelReaderTheme
import app.reader.domain.model.label
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onOpenOfflineDownloads: () -> Unit,
    showTopBar: Boolean = true,
) {
    val state by viewModel.state.collectAsState()
    val platform = remember { currentPlatform() }
    var vomicIdentity by remember { mutableStateOf("") }
    var vomicPassword by remember { mutableStateOf("") }
    val launchCopyMangaAuth = rememberCopyMangaAuthLauncher { result ->
        when (result) {
            is CopyMangaAuthResult.Success -> viewModel.saveCopyMangaToken(result.token)
            is CopyMangaAuthResult.Failure -> viewModel.setCopyMangaAuthMessage(result.message)
            CopyMangaAuthResult.Cancelled -> viewModel.setCopyMangaAuthMessage("已取消拷贝漫画登录")
        }
    }
    Scaffold(
        topBar = { if (showTopBar) TopAppBar(title = { Text("设置") }) },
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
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
                        Text("小说默认排版")
                        SettingStepper(
                            title = "字号",
                            value = "${state.novelPreferences.fontSizeSp}sp",
                            onDecrease = viewModel::decreaseNovelFontSize,
                            onIncrease = viewModel::increaseNovelFontSize,
                        )
                        SettingStepper(
                            title = "行距",
                            value = "${(state.novelPreferences.lineHeightMultiplier * 10).roundToInt() / 10f}x",
                            onDecrease = viewModel::decreaseNovelLineHeight,
                            onIncrease = viewModel::increaseNovelLineHeight,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            NovelReaderTheme.entries.forEach { theme ->
                                FilterChip(
                                    selected = state.novelPreferences.theme == theme,
                                    onClick = { viewModel.setNovelTheme(theme) },
                                    label = { Text(theme.label()) },
                                    leadingIcon = {
                                        if (state.novelPreferences.theme == theme) {
                                            Icon(Icons.Rounded.Check, contentDescription = null)
                                        }
                                    },
                                )
                            }
                        }
                    }
                },
            )
            HorizontalDivider()
            ListItem(
                headlineContent = { Text("数据源") },
                supportingContent = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("OPDS Feed URL（Komga / Kavita）")
                        OutlinedTextField(
                            value = state.opdsPreferences.feedUrl,
                            onValueChange = viewModel::setOpdsFeedUrl,
                            placeholder = { Text("https://<host>/opds/v1.2/catalog") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = "常见格式：Komga 使用 https://<host>/opds/v1.2/catalog；Kavita 使用 https://<host>/api/opds/<api-key>。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        Text("拷贝漫画授权")
                        Text(
                            text = if (state.copyMangaPreferences.isAuthorized) {
                                "已授权，可导入拷贝漫画章节快照并在阅读时在线加载图片。"
                            } else {
                                "未授权时可浏览和搜索；导入或阅读拷贝漫画内容需要先登录。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (state.copyMangaPreferences.isAuthorized) {
                                OutlinedButton(onClick = launchCopyMangaAuth) {
                                    Text("重新登录")
                                }
                                OutlinedButton(onClick = viewModel::clearCopyMangaAuthorization) {
                                    Text("清除授权")
                                }
                            } else {
                                Button(onClick = launchCopyMangaAuth) {
                                    Text("登录拷贝漫画")
                                }
                            }
                        }
                        state.copyMangaAuthMessage?.let { message ->
                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        Text("vomic漫+ 授权")
                        Text(
                            text = if (state.sourceAuthPreferences.isAuthorized(VOMIC_MH_SOURCE_ID)) {
                                "已授权，可导入 vomic漫+ 章节快照并在阅读时在线加载图片。"
                            } else {
                                "导入或阅读 vomic漫+ 内容需要先登录。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = vomicIdentity,
                            onValueChange = { vomicIdentity = it },
                            placeholder = { Text("账号 / 邮箱") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = vomicPassword,
                            onValueChange = { vomicPassword = it },
                            placeholder = { Text("密码") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = {
                                    viewModel.loginVomicMh(vomicIdentity, vomicPassword)
                                    vomicPassword = ""
                                },
                                enabled = vomicIdentity.isNotBlank() &&
                                    vomicPassword.isNotBlank() &&
                                    !state.sourceAuthInProgress,
                            ) {
                                Text(if (state.sourceAuthInProgress) "登录中" else "登录")
                            }
                            if (state.sourceAuthPreferences.isAuthorized(VOMIC_MH_SOURCE_ID)) {
                                OutlinedButton(
                                    onClick = {
                                        viewModel.clearSourceAuthorization(VOMIC_MH_SOURCE_ID, VOMIC_MH_SOURCE_NAME)
                                    },
                                    enabled = !state.sourceAuthInProgress,
                                ) {
                                    Text("清除授权")
                                }
                            }
                        }
                        state.sourceAuthMessage?.let { message ->
                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                },
            )
            HorizontalDivider()
            ListItem(
                headlineContent = { Text("缓存") },
                supportingContent = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "管理主动下载的远程漫画章节，或清理全部图片与章节列表缓存；不会删除书架、阅读进度或授权信息。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(onClick = onOpenOfflineDownloads) {
                            Text("管理离线下载")
                        }
                        OutlinedButton(
                            enabled = !state.remoteMangaDownloadInProgress,
                            onClick = viewModel::clearRemoteMangaCache,
                        ) {
                            Text("清理全部漫画缓存")
                        }
                        state.remoteMangaCacheMessage?.let { message ->
                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                },
            )
            HorizontalDivider()
            ListItem(
                headlineContent = { Text("关于") },
                supportingContent = { Text("Reader · ${platform.name}") },
            )
            HorizontalDivider()
            Text(
                text = "M4 小说阅读器开发中",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

@Composable
private fun SettingStepper(
    title: String,
    value: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = title, modifier = Modifier.weight(1f))
        IconButton(onClick = onDecrease) {
            Icon(Icons.Rounded.Remove, contentDescription = "减小$title")
        }
        Text(value)
        IconButton(onClick = onIncrease) {
            Icon(Icons.Rounded.Add, contentDescription = "增大$title")
        }
    }
}

private fun MangaReadingMode.label(): String = when (this) {
    MangaReadingMode.HORIZONTAL -> "横向翻页"
    MangaReadingMode.VERTICAL -> "韩漫竖滚"
    MangaReadingMode.DOUBLE_PAGE -> "双页平铺"
}
