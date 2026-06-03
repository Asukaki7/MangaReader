package app.reader.feature.discovery.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.reader.designsystem.CoverCard
import app.reader.domain.model.SourceKind

/**
 * 发现页书目卡片。
 *
 * 复用 [CoverCard] 骨架，封面用类别图标占位（漫画/小说），不加载真实图片，
 * 避免依赖 Coil 对 Compose Resource URI 的支持；导入后阅读器封面走本地 vault 路径，
 * 二者互不影响。
 */
@Composable
fun SourceBookCard(
    title: String,
    author: String?,
    kind: SourceKind,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CoverCard(
        title = title,
        coverBackground = MaterialTheme.colorScheme.secondaryContainer,
        elevation = 1.dp,
        modifier = modifier.clickable(onClick = onClick),
        footer = author?.let {
            {
                Text(
                    text = it,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(horizontal = 8.dp)
                        .padding(bottom = 8.dp),
                )
            }
        },
    ) {
        Icon(
            imageVector = if (kind == SourceKind.MANGA) Icons.Rounded.Image else Icons.AutoMirrored.Rounded.MenuBook,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(40.dp),
        )
    }
}
