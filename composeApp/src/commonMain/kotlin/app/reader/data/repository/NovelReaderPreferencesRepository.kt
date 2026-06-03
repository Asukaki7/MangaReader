package app.reader.data.repository

import app.reader.core.FileVault
import app.reader.domain.model.NovelReaderTheme
import kotlinx.serialization.Serializable
import kotlinx.serialization.serializer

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
    fileVault: FileVault,
) : JsonPreferencesRepository<NovelReaderPreferences>(
    fileVault = fileVault,
    path = NOVEL_PREFERENCES_PATH,
    serializer = serializer(),
    default = NovelReaderPreferences(),
) {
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
}
