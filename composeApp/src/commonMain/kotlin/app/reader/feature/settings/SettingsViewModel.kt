package app.reader.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.reader.data.repository.MangaReaderPreferencesRepository
import app.reader.domain.model.MangaReadingMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val defaultMangaMode: MangaReadingMode = MangaReadingMode.HORIZONTAL,
)

class SettingsViewModel(
    private val preferencesRepository: MangaReaderPreferencesRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            preferencesRepository.observePreferences().collect { preferences ->
                _state.update { it.copy(defaultMangaMode = preferences.defaultMode) }
            }
        }
    }

    fun setDefaultMangaMode(mode: MangaReadingMode) {
        viewModelScope.launch {
            preferencesRepository.setDefaultMode(mode)
        }
    }
}
