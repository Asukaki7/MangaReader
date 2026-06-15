package app.reader.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
)

class SettingsViewModel(
    private val mangaPreferencesRepository: MangaReaderPreferencesRepository,
    private val novelPreferencesRepository: NovelReaderPreferencesRepository,
    private val opdsPreferencesRepository: OpdsPreferencesRepository,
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
}
