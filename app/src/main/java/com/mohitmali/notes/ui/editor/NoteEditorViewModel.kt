package com.mohitmali.notes.ui.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mohitmali.notes.data.local.Note
import com.mohitmali.notes.data.repository.NoteRepository
import com.mohitmali.notes.ui.navigation.Screen
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Debounce window for autosave-on-keystroke, per the SRS capture requirement. */
private const val AUTOSAVE_DEBOUNCE_MS = 400L

data class NoteEditorUiState(
    val noteId: Long? = null,
    val title: String = "",
    val content: String = "",
    val colorHex: String? = null,
    val isPinned: Boolean = false,
    val isFavorite: Boolean = false,
    val isLoading: Boolean = true,
    val isDeleted: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class NoteEditorViewModel @Inject constructor(
    private val repository: NoteRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val argNoteId: Long? = savedStateHandle.get<Long>(Screen.Editor.ARG_NOTE_ID)
        ?.takeIf { it != Screen.Editor.NEW_NOTE_ID }

    private val _uiState = MutableStateFlow(NoteEditorUiState(noteId = argNoteId, isLoading = argNoteId != null))
    val uiState: StateFlow<NoteEditorUiState> = _uiState.asStateFlow()

    private val autosaveRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    init {
        if (argNoteId != null) {
            viewModelScope.launch {
                val existing = repository.getNote(argNoteId)
                if (existing != null) {
                    _uiState.value = existing.toUiState()
                } else {
                    _uiState.value = _uiState.value.copy(isLoading = false)
                }
            }
        }

        autosaveRequests
            .debounce(AUTOSAVE_DEBOUNCE_MS)
            .onEach { persist() }
            .launchIn(viewModelScope)
    }

    fun onTitleChange(newTitle: String) {
        _uiState.value = _uiState.value.copy(title = newTitle)
        autosaveRequests.tryEmit(Unit)
    }

    fun onContentChange(newContent: String) {
        _uiState.value = _uiState.value.copy(content = newContent)
        autosaveRequests.tryEmit(Unit)
    }

    fun onColorSelected(colorHex: String?) {
        _uiState.value = _uiState.value.copy(colorHex = colorHex)
        autosaveRequests.tryEmit(Unit)
    }

    fun onTogglePin() {
        _uiState.value = _uiState.value.copy(isPinned = !_uiState.value.isPinned)
        autosaveRequests.tryEmit(Unit)
    }

    fun onToggleFavorite() {
        _uiState.value = _uiState.value.copy(isFavorite = !_uiState.value.isFavorite)
        autosaveRequests.tryEmit(Unit)
    }

    fun onDeleteNote() {
        val id = _uiState.value.noteId ?: return
        viewModelScope.launch { repository.moveToTrash(id) }
    }

    /** Call when leaving the screen to flush any pending debounced save immediately. */
    fun flushPendingSave() {
        viewModelScope.launch { persist() }
    }

    private suspend fun persist() {
        val state = _uiState.value
        if (state.title.isBlank() && state.content.isBlank()) return // nothing worth saving
        val note = Note(
            id = state.noteId ?: 0L,
            title = state.title,
            content = state.content,
            colorHex = state.colorHex,
            isPinned = state.isPinned,
            isFavorite = state.isFavorite,
            createdAt = state.createdAt,
        )
        val savedId = repository.saveNote(note)
        if (state.noteId == null) {
            _uiState.value = _uiState.value.copy(noteId = savedId)
        }
    }

    private fun Note.toUiState() = NoteEditorUiState(
        noteId = id,
        title = title,
        content = content,
        colorHex = colorHex,
        isPinned = isPinned,
        isFavorite = isFavorite,
        isLoading = false,
        isDeleted = isDeleted,
        createdAt = createdAt,
    )
}
