package app.reader.data.repository

import app.reader.core.FileVault
import kotlinx.serialization.Serializable
import kotlinx.serialization.serializer

private const val OPDS_PREFERENCES_PATH = "_settings/opds_preferences.json"

@Serializable
data class OpdsPreferences(
    val feedUrl: String = "",
)

class OpdsPreferencesRepository(
    fileVault: FileVault,
) : JsonPreferencesRepository<OpdsPreferences>(
    fileVault = fileVault,
    path = OPDS_PREFERENCES_PATH,
    serializer = serializer(),
    default = OpdsPreferences(),
) {
    suspend fun setFeedUrl(url: String) {
        update { preferences -> preferences.copy(feedUrl = url.trim()) }
    }
}
