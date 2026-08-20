package com.mohitmali.notes.ui.trash

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mohitmali.notes.data.local.Note
import com.mohitmali.notes.data.repository.NoteRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TrashUiState(
    val notes: List<Note> = emptyList(),
    val isLoading: Boolean = true,
)

@HiltViewModel
class TrashViewModel @Inject constructor(
    private val repository: NoteRepository,
) : ViewModel() {

    // Retention-window auto-purge is intentionally not wired up here: the approved MVP
    // scope for AACD-1 is manual delete/restore only. A scheduled (WorkManager) purge is
    // deferred to a follow-up ticket; `repository.purgeExpiredTrash()` stays available for it.

    val uiState: StateFlow<TrashUiState> = repository.observeTrashedNotes()
        .map { TrashUiState(notes = it, isLoading = false) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = TrashUiState(),
        )

    fun onRestore(note: Note) {
        viewModelScope.launch { repository.restoreFromTrash(note.id) }
    }

    fun onDeleteForever(note: Note) {
        viewModelScope.launch { repository.deleteForever(note) }
    }

    fun onEmptyTrash() {
        viewModelScope.launch { repository.emptyTrash() }
    }
}
