package app.reader

import androidx.compose.runtime.Composable
import app.reader.designsystem.ReaderTheme
import app.reader.navigation.RootNav

@Composable
fun MangaReaderApp() {
    ReaderTheme {
        RootNav()
    }
}
