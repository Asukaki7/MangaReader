package app.reader

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import app.reader.data.db.appContext
import app.reader.di.initKoin
import org.koin.android.ext.koin.androidContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        appContext = applicationContext
        initKoin {
            androidContext(applicationContext)
        }
        setContent { MangaReaderApp() }
    }
}

@Preview
@Composable
fun AppAndroidPreview() {
    MangaReaderApp()
}
