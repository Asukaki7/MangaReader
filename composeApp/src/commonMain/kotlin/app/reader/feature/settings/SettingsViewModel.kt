package app.reader.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.reader.core.clearCopyMangaAuthWebData
import app.reader.data.importer.currentTimeMillis
import app.reader.data.repository.CopyMangaPreferences
import app.reader.data.repository.CopyMangaPreferencesRepository
import app.reader.data.repository.MangaReaderPreferencesRepository
import app.reader.data.repository.NovelReaderPreferences
import app.reader.data.repository.NovelReaderPreferencesRepository
import app.reader.data.repository.OpdsPreferences
import app.reader.data.repository.OpdsPreferencesRepository
import app.reader.domain.model.MangaReadingMode
import app.reader.domain.model.NovelReaderTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val defaultMangaMode: MangaReadingMode = MangaReadingMode.HORIZONTAL,
    val novelPreferences: NovelReaderPreferences = NovelReaderPreferences(),
    val opdsPreferences: OpdsPreferences = OpdsPreferences(),
    val copyMangaPreferences: CopyMangaPreferences = CopyMangaPreferences(),
    val copyMangaAuthMessage: String? = null,
)

class SettingsViewModel(
    private val mangaPreferencesRepository: MangaReaderPreferencesRepository,
    private val novelPreferencesRepository: NovelReaderPreferencesRepository,
    private val opdsPreferencesRepository: OpdsPreferencesRepository,
    private val copyMangaPreferencesRepository: CopyMangaPreferencesRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            mangaPreferencesRepository.observePreferences().collect { preferences ->
                _state.update { it.copy(defaultMangaMode = preferences.defaultMode) }
            }
        }
        viewModelScope.launch {
            novelPreferencesRepository.observePreferences().collect { preferences ->
                _state.update { it.copy(novelPreferences = preferences) }
            }
        }
        viewModelScope.launch {
            opdsPreferencesRepository.observePreferences().collect { preferences ->
                _state.update { it.copy(opdsPreferences = preferences) }
            }
        }
        viewModelScope.launch {
            copyMangaPreferencesRepository.observePreferences().collect { preferences ->
                _state.update { it.copy(copyMangaPreferences = preferences) }
            }
        }
    }

    fun setDefaultMangaMode(mode: MangaReadingMode) {
        viewModelScope.launch {
            mangaPreferencesRepository.setDefaultMode(mode)
        }
    }

    fun increaseNovelFontSize() {
        viewModelScope.launch {
            novelPreferencesRepository.setFontSize(_state.value.novelPreferences.fontSizeSp + 1)
        }
    }

    fun decreaseNovelFontSize() {
        viewModelScope.launch {
            novelPreferencesRepository.setFontSize(_state.value.novelPreferences.fontSizeSp - 1)
        }
    }

    fun increaseNovelLineHeight() {
        viewModelScope.launch {
            novelPreferencesRepository.setLineHeight(_state.value.novelPreferences.lineHeightMultiplier + 0.1f)
        }
    }

    fun decreaseNovelLineHeight() {
        viewModelScope.launch {
            novelPreferencesRepository.setLineHeight(_state.value.novelPreferences.lineHeightMultiplier - 0.1f)
        }
    }

    fun setNovelTheme(theme: NovelReaderTheme) {
        viewModelScope.launch {
            novelPreferencesRepository.setTheme(theme)
        }
    }

    fun setOpdsFeedUrl(url: String) {
        viewModelScope.launch {
            opdsPreferencesRepository.setFeedUrl(url)
        }
    }

    fun saveCopyMangaToken(token: String) {
        val safeToken = token.trim()
        if (safeToken.isBlank()) {
            setCopyMangaAuthMessage("未检测到拷贝漫画登录态，请先完成登录")
            return
        }
        viewModelScope.launch {
            copyMangaPreferencesRepository.saveToken(
                token = safeToken,
                authorizedAt = currentTimeMillis(),
            )
            _state.update { it.copy(copyMangaAuthMessage = "拷贝漫画授权已保存") }
        }
    }

    fun clearCopyMangaAuthorization() {
        viewModelScope.launch {
            copyMangaPreferencesRepository.clearToken()
            val clearedWebData = clearCopyMangaAuthWebData()
            val message = if (clearedWebData) {
                "已清除拷贝漫画授权和网页登录态"
            } else {
                "已清除拷贝漫画授权；网页登录态可能已为空"
            }
            _state.update { it.copy(copyMangaAuthMessage = message) }
        }
    }

    fun setCopyMangaAuthMessage(message: String) {
        _state.update { it.copy(copyMangaAuthMessage = message) }
    }

    fun clearCopyMangaAuthMessage() {
        _state.update { it.copy(copyMangaAuthMessage = null) }
    }
}
