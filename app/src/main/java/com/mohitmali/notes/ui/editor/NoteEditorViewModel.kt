package com.mohitmali.notes.ui.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mohitmali.notes.data.local.Note
import com.mohitmali.notes.data.repository.NoteRepository
import com.mohitmali.notes.ui.navigation.Screen
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    val saveError: Boolean = false,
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

    /**
     * Serializes every write (autosave persist and delete) against this note so a
     * debounced save can never race a delete and resurrect a trashed note, and two
     * overlapping flushes of a brand-new note can never both insert a fresh row.
     */
    private val saveMutex = Mutex()

    /** True once the user has typed or toggled something, so a slow initial load can't clobber it. */
    @Volatile
    private var hasUserEdit = false

    init {
        if (argNoteId != null) {
            viewModelScope.launch {
                val existing = repository.getNote(argNoteId)
                if (hasUserEdit) return@launch // user already started editing before the load resolved
                _uiState.value = if (existing != null) {
                    existing.toUiState()
                } else {
                    _uiState.value.copy(isLoading = false)
                }
            }
        }

        autosaveRequests
            .debounce(AUTOSAVE_DEBOUNCE_MS)
            .onEach {
                try {
                    persist()
                    _uiState.value = _uiState.value.copy(saveError = false)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Keep the collector alive so later edits still get a save attempt,
                    // and keep the unsaved (dirty) title/content in state for a retry.
                    _uiState.value = _uiState.value.copy(saveError = true)
                }
            }
            .launchIn(viewModelScope)
    }

    fun onTitleChange(newTitle: String) {
        hasUserEdit = true
        _uiState.value = _uiState.value.copy(title = newTitle, isLoading = false)
        autosaveRequests.tryEmit(Unit)
    }

    fun onContentChange(newContent: String) {
        hasUserEdit = true
        _uiState.value = _uiState.value.copy(content = newContent, isLoading = false)
        autosaveRequests.tryEmit(Unit)
    }

    fun onColorSelected(colorHex: String?) {
        hasUserEdit = true
        _uiState.value = _uiState.value.copy(colorHex = colorHex)
        autosaveRequests.tryEmit(Unit)
    }

    fun onTogglePin() {
        hasUserEdit = true
        _uiState.value = _uiState.value.copy(isPinned = !_uiState.value.isPinned)
        autosaveRequests.tryEmit(Unit)
    }

    fun onToggleFavorite() {
        hasUserEdit = true
        _uiState.value = _uiState.value.copy(isFavorite = !_uiState.value.isFavorite)
        autosaveRequests.tryEmit(Unit)
    }

    fun onDeleteNote() {
        val id = _uiState.value.noteId
        // Set synchronously (not inside the launch below) so any autosave already queued
        // behind saveMutex sees isDeleted=true once it gets the lock, instead of blindly
        // re-inserting the note and undoing the trash.
        _uiState.value = _uiState.value.copy(isDeleted = true)
        if (id == null) return // never persisted, nothing to trash
        viewModelScope.launch {
            saveMutex.withLock { repository.moveToTrash(id) }
        }
    }

    /** Call when leaving the screen to flush any pending debounced save immediately. */
    fun flushPendingSave() {
        viewModelScope.launch {
            try {
                persist()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(saveError = true)
            }
        }
    }

    /** Retries a save that previously failed; safe to call even if nothing is pending. */
    fun retrySave() {
        autosaveRequests.tryEmit(Unit)
    }

    private suspend fun persist() {
        saveMutex.withLock {
            // Re-read state *after* acquiring the lock: if another save already ran while we
            // were waiting, this picks up its result (e.g. the id it assigned) instead of a
            // stale snapshot, which is what prevented duplicate-inserting a new note.
            val state = _uiState.value
            if (state.isDeleted) return@withLock // deleted while this save was queued; don't resurrect it
            // Only a brand-new, still-unsaved note is worth skipping when blank; an existing
            // note the user cleared out should still have that clear persisted.
            if (state.noteId == null && state.title.isBlank() && state.content.isBlank()) return@withLock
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
