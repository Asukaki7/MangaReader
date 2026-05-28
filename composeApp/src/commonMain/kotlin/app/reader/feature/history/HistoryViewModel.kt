package app.reader.feature.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.reader.data.repository.ReadingExperienceRepository
import app.reader.data.repository.ReadingHistoryItem
import app.reader.domain.model.BookType
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class HistoryUiState(
    val entries: List<ReadingHistoryItem> = emptyList(),
)

class HistoryViewModel(
    private val readingExperienceRepository: ReadingExperienceRepository,
) : ViewModel() {

    val state: StateFlow<HistoryUiState> = readingExperienceRepository.observeRecentHistory()
        .map { entries -> HistoryUiState(entries = entries) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HistoryUiState())

    fun isNovelType(item: ReadingHistoryItem): Boolean =
        item.bookType == BookType.TXT || item.bookType == BookType.EPUB
}
