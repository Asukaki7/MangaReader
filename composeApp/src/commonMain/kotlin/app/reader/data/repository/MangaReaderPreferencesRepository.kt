package app.reader.data.repository

import app.reader.core.FileVault
import app.reader.domain.model.MangaReadingMode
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

private const val PREFERENCES_PATH = "_settings/manga_reader_preferences.json"

@Serializable
data class MangaReaderPreferences(
    val defaultMode: MangaReadingMode = MangaReadingMode.HORIZONTAL,
    val bookModes: Map<String, MangaReadingMode> = emptyMap(),
) {
    fun modeFor(bookId: String): MangaReadingMode = bookModes[bookId] ?: defaultMode
}

class MangaReaderPreferencesRepository(
    private val fileVault: FileVault,
) {
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }
    private val mutex = Mutex()
    private val preferencesState = MutableStateFlow(MangaReaderPreferences())
    private var loaded = false

    fun observePreferences(): Flow<MangaReaderPreferences> = flow {
        ensureLoaded()
        emitAll(preferencesState.asStateFlow())
    }

    suspend fun getPreferences(): MangaReaderPreferences {
        ensureLoaded()
        return preferencesState.value
    }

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

    private suspend fun ensureLoaded() {
        if (loaded) return
        mutex.withLock {
            if (loaded) return@withLock
            preferencesState.value = readPreferences()
            loaded = true
        }
    }

    private suspend fun update(
        transform: (MangaReaderPreferences) -> MangaReaderPreferences,
    ) {
        mutex.withLock {
            if (!loaded) {
                preferencesState.value = readPreferences()
                loaded = true
            }
            val next = transform(preferencesState.value)
            fileVault.write(PREFERENCES_PATH, json.encodeToString(next).encodeToByteArray())
            preferencesState.value = next
        }
    }

    private suspend fun readPreferences(): MangaReaderPreferences {
        val bytes = fileVault.read(PREFERENCES_PATH) ?: return MangaReaderPreferences()
        return runCatching {
            json.decodeFromString<MangaReaderPreferences>(bytes.decodeToString())
        }.getOrDefault(MangaReaderPreferences())
    }
}
