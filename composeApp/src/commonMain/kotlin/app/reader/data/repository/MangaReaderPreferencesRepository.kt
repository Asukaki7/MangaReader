package app.reader.data.repository

import app.reader.core.FileVault
import app.reader.domain.model.MangaReadingMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.serializer

private const val PREFERENCES_PATH = "_settings/manga_reader_preferences.json"

@Serializable
data class MangaReaderPreferences(
    val defaultMode: MangaReadingMode = MangaReadingMode.HORIZONTAL,
    val bookModes: Map<String, MangaReadingMode> = emptyMap(),
) {
    fun modeFor(bookId: String): MangaReadingMode = bookModes[bookId] ?: defaultMode
}

class MangaReaderPreferencesRepository(
    fileVault: FileVault,
) : JsonPreferencesRepository<MangaReaderPreferences>(
    fileVault = fileVault,
    path = PREFERENCES_PATH,
    serializer = serializer(),
    default = MangaReaderPreferences(),
) {
    suspend fun setDefaultMode(mode: MangaReadingMode) {
        update { preferences -> preferences.copy(defaultMode = mode) }
    }

    suspend fun setBookMode(bookId: String, mode: MangaReadingMode) {
        update { preferences ->
            preferences.copy(bookModes = preferences.bookModes + (bookId to mode))
        }
    }

    suspend fun clearBookMode(bookId: String) {
        update { preferences ->
            preferences.copy(bookModes = preferences.bookModes - bookId)
        }
    }
}
