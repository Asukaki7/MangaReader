package app.reader.data.repository

import app.reader.core.FileVault
import kotlinx.serialization.Serializable
import kotlinx.serialization.serializer

private const val SOURCE_AUTH_PREFERENCES_PATH = "_settings/source_auth_preferences.json"

interface SourceTokenProvider {
    suspend fun currentToken(sourceId: String): String
}

@Serializable
data class SourceAuthorization(
    val token: String = "",
    val authorizedAt: Long = 0L,
) {
    val isAuthorized: Boolean
        get() = token.isNotBlank()
}

@Serializable
data class SourceAuthPreferences(
    val authorizations: Map<String, SourceAuthorization> = emptyMap(),
) {
    fun authorization(sourceId: String): SourceAuthorization =
        authorizations[sourceId] ?: SourceAuthorization()

    fun isAuthorized(sourceId: String): Boolean =
        authorization(sourceId).isAuthorized
}

class SourceAuthPreferencesRepository(
    fileVault: FileVault,
) : JsonPreferencesRepository<SourceAuthPreferences>(
    fileVault = fileVault,
    path = SOURCE_AUTH_PREFERENCES_PATH,
    serializer = serializer(),
    default = SourceAuthPreferences(),
), SourceTokenProvider {
    override suspend fun currentToken(sourceId: String): String =
        getPreferences().authorization(sourceId).token.trim()

    suspend fun saveToken(sourceId: String, token: String, authorizedAt: Long) {
        update { preferences ->
            val authorization = sourceId to SourceAuthorization(
                token = token.trim(),
                authorizedAt = authorizedAt,
            )
            preferences.copy(
                authorizations = preferences.authorizations + authorization,
            )
        }
    }

    suspend fun clearToken(sourceId: String) {
        update { preferences ->
            preferences.copy(authorizations = preferences.authorizations - sourceId)
        }
    }
}
