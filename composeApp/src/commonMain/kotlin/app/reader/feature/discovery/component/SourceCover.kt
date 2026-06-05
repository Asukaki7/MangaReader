package app.reader.feature.discovery.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.reader.domain.model.CoverRef
import coil3.compose.AsyncImage
import mangareader.composeapp.generated.resources.Res
import org.jetbrains.compose.resources.decodeToImageBitmap

// 无封面书目的首字封面底色，按标题哈希取色，保证同名书每次同色。
private val monogramColors = listOf(
    Color(0xFFC0392B), // 朱砂红
    Color(0xFF2C7873), // 青
    Color(0xFF6C5B7B), // 紫
    Color(0xFF355C7D), // 蓝
    Color(0xFFB07D3C), // 赭
    Color(0xFF4A6B4A), // 橄榄
)

/**
 * 发现页封面：
 * - [CoverRef.Remote]：Coil 加载远程图片（背景透出底色作占位）。
 * - [CoverRef.Bundled]：解码打包资源渲染。
 * - null：按标题生成"首字 + 渐变底"的 monogram 封面。
 */
@Composable
fun SourceCover(
    title: String,
    cover: CoverRef?,
    modifier: Modifier = Modifier,
) {
    when (cover) {
        is CoverRef.Remote -> AsyncImage(
            model = cover.url,
            contentDescription = title,
            modifier = modifier,
            contentScale = ContentScale.Crop,
        )
        is CoverRef.Bundled -> BundledCover(title = title, path = cover.path, modifier = modifier)
        null -> MonogramCover(title = title, modifier = modifier)
    }
}

@Composable
private fun BundledCover(title: String, path: String, modifier: Modifier) {
    val bitmap by produceState<ImageBitmap?>(null, path) {
        value = runCatching { Res.readBytes(path).decodeToImageBitmap() }.getOrNull()
    }
    val bmp = bitmap
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = title,
            modifier = modifier,
            contentScale = ContentScale.Crop,
        )
    } else {
        // 解码中：纯色占位，避免闪一下再切到图片。
        Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant))
    }
}

@Composable
private fun MonogramCover(title: String, modifier: Modifier = Modifier) {
    val base = monogramColors[title.hashCode().mod(monogramColors.size)]
    Box(
        modifier = modifier.background(
            Brush.verticalGradient(listOf(base, base.copy(alpha = 0.72f))),
        ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title.take(1),
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            fontSize = 44.sp,
        )
    }
}
