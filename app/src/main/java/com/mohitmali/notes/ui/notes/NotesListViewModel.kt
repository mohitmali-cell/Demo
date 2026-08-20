package com.mohitmali.notes.ui.notes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mohitmali.notes.data.local.Note
import com.mohitmali.notes.data.repository.NoteRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class NoteLayout { LIST, GRID }

data class NotesListUiState(
    val notes: List<Note> = emptyList(),
    val query: String = "",
    val layout: NoteLayout = NoteLayout.GRID,
    val isLoading: Boolean = true,
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class NotesListViewModel @Inject constructor(
    private val repository: NoteRepository,
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val layout = MutableStateFlow(NoteLayout.GRID)
    private val isLoading = MutableStateFlow(true)

    private val notesFlow = query
        .debounce(250)
        .distinctUntilChanged()
        .flatMapLatest { q ->
            if (q.isBlank()) repository.observeActiveNotes() else repository.searchActiveNotes(q)
        }

    val uiState: StateFlow<NotesListUiState> = combine(
        notesFlow,
        query,
        layout,
    ) { notes, q, l ->
        isLoading.value = false
        NotesListUiState(notes = notes, query = q, layout = l, isLoading = false)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = NotesListUiState(),
    )

    fun onQueryChange(newQuery: String) {
        query.value = newQuery
    }

    fun onToggleLayout() {
        layout.value = if (layout.value == NoteLayout.GRID) NoteLayout.LIST else NoteLayout.GRID
    }

    fun onTogglePin(note: Note) {
        viewModelScope.launch { repository.setPinned(note.id, !note.isPinned) }
    }

    fun onToggleFavorite(note: Note) {
        viewModelScope.launch { repository.setFavorite(note.id, !note.isFavorite) }
    }

    fun onDeleteNote(note: Note) {
        viewModelScope.launch { repository.moveToTrash(note.id) }
    }
}
