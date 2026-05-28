package app.reader.data.repository

import app.reader.core.FileVault
import app.reader.domain.model.NovelReaderTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val NOVEL_PREFERENCES_PATH = "_settings/novel_reader_preferences.json"
private const val MIN_FONT_SIZE_SP = 12
private const val MAX_FONT_SIZE_SP = 28
private const val MIN_LINE_HEIGHT = 1.2f
private const val MAX_LINE_HEIGHT = 2.2f

@Serializable
data class NovelReaderPreferences(
    val fontSizeSp: Int = 18,
    val lineHeightMultiplier: Float = 1.55f,
    val theme: NovelReaderTheme = NovelReaderTheme.PAPER,
)

class NovelReaderPreferencesRepository(
    private val fileVault: FileVault,
) {
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }
    private val mutex = Mutex()
    private val preferencesState = MutableStateFlow(NovelReaderPreferences())
    private var loaded = false

    fun observePreferences(): Flow<NovelReaderPreferences> = flow {
        ensureLoaded()
        emitAll(preferencesState.asStateFlow())
    }

    suspend fun setFontSize(sizeSp: Int) {
        update { preferences ->
            preferences.copy(fontSizeSp = sizeSp.coerceIn(MIN_FONT_SIZE_SP, MAX_FONT_SIZE_SP))
        }
    }

    suspend fun setLineHeight(multiplier: Float) {
        update { preferences ->
            preferences.copy(lineHeightMultiplier = multiplier.coerceIn(MIN_LINE_HEIGHT, MAX_LINE_HEIGHT))
        }
    }

    suspend fun setTheme(theme: NovelReaderTheme) {
        update { preferences -> preferences.copy(theme = theme) }
    }

    private suspend fun ensureLoaded() {
        if (loaded) return
        mutex.withLock {
            if (loaded) return@withLock
            preferencesState.value = readPreferences()
            loaded = true
        }
    }

    private suspend fun update(
        transform: (NovelReaderPreferences) -> NovelReaderPreferences,
    ) {
        mutex.withLock {
            if (!loaded) {
                preferencesState.value = readPreferences()
                loaded = true
            }
            val next = transform(preferencesState.value)
            fileVault.write(NOVEL_PREFERENCES_PATH, json.encodeToString(next).encodeToByteArray())
            preferencesState.value = next
        }
    }

    private suspend fun readPreferences(): NovelReaderPreferences {
        val bytes = fileVault.read(NOVEL_PREFERENCES_PATH) ?: return NovelReaderPreferences()
        return runCatching {
            json.decodeFromString<NovelReaderPreferences>(bytes.decodeToString())
        }.getOrDefault(NovelReaderPreferences())
    }
}
