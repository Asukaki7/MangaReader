package app.reader.feature.library.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.reader.designsystem.CoverCard
import app.reader.feature.library.LibraryCover
import app.reader.feature.library.toLibraryCover
import coil3.compose.AsyncImage
import org.jetbrains.compose.resources.decodeToImageBitmap

@Composable
fun BookCoverCard(
    title: String,
    updateNote: String? = null,
    coverPath: String?,
    loadLocalCover: suspend (String) -> ByteArray?,
    progress: Float,
    modifier: Modifier = Modifier,
) {
    CoverCard(
        title = title,
        coverBackground = MaterialTheme.colorScheme.surfaceVariant,
        elevation = 2.dp,
        modifier = modifier,
        footer = {
            if (updateNote != null) {
                Text(
                    text = updateNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            if (progress > 0f) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .padding(bottom = 6.dp),
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            }
        },
    ) {
        ShelfCover(
            title = title,
            cover = coverPath.toLibraryCover(),
            loadLocalCover = loadLocalCover,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun ShelfCover(
    title: String,
    cover: LibraryCover?,
    loadLocalCover: suspend (String) -> ByteArray?,
    modifier: Modifier,
) {
    when (cover) {
        is LibraryCover.Remote -> AsyncImage(
            model = cover.url,
            contentDescription = title,
            modifier = modifier,
            contentScale = ContentScale.Crop,
        )
        is LibraryCover.Local -> LocalCover(
            title = title,
            relativePath = cover.relativePath,
            loadLocalCover = loadLocalCover,
            modifier = modifier,
        )
        null -> CoverPlaceholder()
    }
}

@Composable
private fun LocalCover(
    title: String,
    relativePath: String,
    loadLocalCover: suspend (String) -> ByteArray?,
    modifier: Modifier,
) {
    val bitmap by produceState<ImageBitmap?>(null, relativePath) {
        value = runCatching {
            loadLocalCover(relativePath)?.decodeToImageBitmap()
        }.getOrNull()
    }
    val resolvedBitmap = bitmap
    if (resolvedBitmap != null) {
        Image(
            bitmap = resolvedBitmap,
            contentDescription = title,
            modifier = modifier,
            contentScale = ContentScale.Crop,
        )
    } else {
        CoverPlaceholder()
    }
}

@Composable
private fun CoverPlaceholder() {
    Icon(
        imageVector = Icons.AutoMirrored.Rounded.MenuBook,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
