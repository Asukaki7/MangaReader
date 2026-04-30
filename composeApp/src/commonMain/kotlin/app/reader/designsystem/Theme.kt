package app.reader.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

@Composable
fun ReaderTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkReaderColors else LightReaderColors
    MaterialTheme(
        colorScheme = colorScheme,
        typography = ReaderTypography,
        content = content,
    )
}
