package app.reader.feature.discovery.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.reader.designsystem.CoverCard
import app.reader.domain.model.CoverRef

/**
 * 发现页书目卡片。
 *
 * 复用 [CoverCard] 骨架，封面交给 [SourceCover]：远程图 / 打包图 / 首字 monogram。
 * 导入后阅读器封面走本地 vault 路径，与此处发现页封面互不影响。
 */
@Composable
fun SourceBookCard(
    title: String,
    author: String?,
    cover: CoverRef?,
    rank: Int? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CoverCard(
        title = title,
        coverBackground = MaterialTheme.colorScheme.surfaceVariant,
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
        SourceCover(
            title = title,
            cover = cover,
            modifier = Modifier.fillMaxSize(),
        )
        rank?.let {
            Text(
                text = "#$it",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .background(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                        shape = RoundedCornerShape(6.dp),
                    )
                    .padding(horizontal = 6.dp, vertical = 3.dp),
            )
        }
    }
}
