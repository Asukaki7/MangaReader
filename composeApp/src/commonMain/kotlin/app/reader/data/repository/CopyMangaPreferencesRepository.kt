package app.reader.data.repository

import app.reader.core.FileVault
import kotlinx.serialization.Serializable
import kotlinx.serialization.serializer

private const val COPY_MANGA_PREFERENCES_PATH = "_settings/copymanga_preferences.json"

interface CopyMangaTokenProvider {
    suspend fun currentToken(): String
}

@Serializable
data class CopyMangaPreferences(
    val token: String = "",
    val authorizedAt: Long = 0L,
) {
    val isAuthorized: Boolean
        get() = token.isNotBlank()
}

class CopyMangaPreferencesRepository(
    fileVault: FileVault,
) : JsonPreferencesRepository<CopyMangaPreferences>(
    fileVault = fileVault,
    path = COPY_MANGA_PREFERENCES_PATH,
    serializer = serializer(),
    default = CopyMangaPreferences(),
), CopyMangaTokenProvider {
    override suspend fun currentToken(): String =
        getPreferences().token.trim()

    suspend fun saveToken(token: String, authorizedAt: Long) {
        update { preferences ->
            preferences.copy(
                token = token.trim(),
                authorizedAt = authorizedAt,
            )
        }
    }

    suspend fun clearToken() {
        update { CopyMangaPreferences() }
    }
}
