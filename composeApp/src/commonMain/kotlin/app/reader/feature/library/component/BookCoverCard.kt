package app.reader.feature.library.component

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import app.reader.designsystem.CoverCard
import coil3.compose.AsyncImage

@Composable
fun BookCoverCard(
    title: String,
    coverPath: String?,
    progress: Float,
    modifier: Modifier = Modifier,
) {
    CoverCard(
        title = title,
        coverBackground = MaterialTheme.colorScheme.surfaceVariant,
        elevation = 2.dp,
        modifier = modifier,
        footer = {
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
        if (coverPath != null) {
            AsyncImage(
                model = coverPath,
                contentDescription = title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
