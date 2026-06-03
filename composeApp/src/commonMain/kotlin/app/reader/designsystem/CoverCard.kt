package app.reader.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 书架 / 发现页共用的封面网格卡片骨架。
 *
 * 统一卡片圆角(8dp)、封面比例(0.7)、标题排版(bodySmall · 2 行省略)与间距，
 * 把封面内容与底部信息分别交给 [cover] / [footer] 槽自定义，
 * 避免书架封面卡与发现页卡各维护一份视觉规格而逐渐漂移。
 */
@Composable
fun CoverCard(
    title: String,
    coverBackground: Color,
    modifier: Modifier = Modifier,
    elevation: Dp = 0.dp,
    footer: (@Composable () -> Unit)? = null,
    cover: @Composable BoxScope.() -> Unit,
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = elevation),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.7f)
                    .background(coverBackground),
                contentAlignment = Alignment.Center,
                content = cover,
            )
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
            footer?.invoke()
        }
    }
}
