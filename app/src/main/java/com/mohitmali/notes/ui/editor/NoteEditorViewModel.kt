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
import kotlinx.coroutines.Job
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
    val deleteError: Boolean = false,
    // Set when the initial load of an existing note throws. `persist()` treats this as
    // permanently unsafe to write: the in-memory state is still the pre-load default
    // (blank) for every field the user hasn't touched, so saving it would overwrite the
    // real note we simply failed to read.
    val loadError: Boolean = false,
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

    // Per-field "the user has touched this" flags. Needed because the initial load is
    // async: if the user edits only the title before `getNote` resolves, applying the
    // loaded note wholesale would blow away that edit, but *skipping* the load wholesale
    // (as a single hasUserEdit flag would) would just as badly blow away every field the
    // user *hasn't* touched yet (e.g. autosave would then write back a blank body).
    // Read from the load coroutine and written from UI callbacks, both of which run on
    // viewModelScope's Main.immediate dispatcher, so no extra synchronization is needed.
    private var titleEdited = false
    private var contentEdited = false
    private var colorEdited = false
    private var pinnedEdited = false
    private var favoriteEdited = false

    /**
     * Null for a brand-new note (nothing to load). For an existing note, [persist] joins this
     * before writing anything: otherwise a debounced autosave that fires *before* the load
     * resolves would write the pre-load default (blank) state for every field the user hasn't
     * touched yet, wiping the note's real content instead of merely losing the load race.
     *
     * A `var`, not a `val`: [retryLoad] reassigns it to retry a failed load. Both the initial
     * assignment and every reassignment happen on viewModelScope's Main.immediate dispatcher,
     * same as everything else here, so no extra synchronization is needed.
     */
    private var initialLoadJob: Job? = null

    private fun loadNote(id: Long) {
        initialLoadJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, loadError = false)
            try {
                val existing = repository.getNote(id)
                val current = _uiState.value
                _uiState.value = if (existing == null) {
                    current.copy(isLoading = false)
                } else {
                    current.copy(
                        noteId = existing.id,
                        title = if (titleEdited) current.title else existing.title,
                        content = if (contentEdited) current.content else existing.content,
                        colorHex = if (colorEdited) current.colorHex else existing.colorHex,
                        isPinned = if (pinnedEdited) current.isPinned else existing.isPinned,
                        isFavorite = if (favoriteEdited) current.isFavorite else existing.isFavorite,
                        isLoading = false,
                        // Once deleted (e.g. the user hit delete before this load resolved),
                        // never let a load result revert that.
                        isDeleted = current.isDeleted || existing.isDeleted,
                        createdAt = existing.createdAt,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // `Job.join()` in `persist()` completes normally even though this coroutine
                // threw — it does not rethrow like `Deferred.await()` would. loadError is
                // what actually blocks `persist()` from writing the still-default state, and
                // (via NoteEditorScreen) disables further editing so nothing typed after this
                // point is silently discarded by a later navigate-away.
                _uiState.value = _uiState.value.copy(isLoading = false, loadError = true)
            }
        }
    }

    /**
     * Retries a failed initial load. NoteEditorScreen disables editing while `loadError` is
     * set and offers this as the only way forward (besides navigating away with nothing
     * saved), so the guard here is defensive rather than load-bearing.
     */
    fun retryLoad() {
        val id = argNoteId ?: return
        if (_uiState.value.loadError) loadNote(id)
    }

    init {
        argNoteId?.let(::loadNote)
        autosaveRequests
            .debounce(AUTOSAVE_DEBOUNCE_MS)
            .onEach { safePersist() }
            .launchIn(viewModelScope)
    }

    fun onTitleChange(newTitle: String) {
        titleEdited = true
        _uiState.value = _uiState.value.copy(title = newTitle, isLoading = false)
        autosaveRequests.tryEmit(Unit)
    }

    fun onContentChange(newContent: String) {
        contentEdited = true
        _uiState.value = _uiState.value.copy(content = newContent, isLoading = false)
        autosaveRequests.tryEmit(Unit)
    }

    fun onColorSelected(colorHex: String?) {
        colorEdited = true
        _uiState.value = _uiState.value.copy(colorHex = colorHex)
        autosaveRequests.tryEmit(Unit)
    }

    fun onTogglePin() {
        pinnedEdited = true
        _uiState.value = _uiState.value.copy(isPinned = !_uiState.value.isPinned)
        autosaveRequests.tryEmit(Unit)
    }

    fun onToggleFavorite() {
        favoriteEdited = true
        _uiState.value = _uiState.value.copy(isFavorite = !_uiState.value.isFavorite)
        autosaveRequests.tryEmit(Unit)
    }

    /**
     * Moves the note to trash and suspends until that write completes (or throws).
     * Deliberately a plain suspend function rather than an internal `viewModelScope.launch`:
     * call it from the caller's own coroutine scope (e.g. the UI's back handler) and await
     * it before navigating away, so the write can't be silently orphaned by the ViewModel
     * being cleared mid-navigation, and a failure isn't hidden behind a navigation that
     * already happened.
     */
    suspend fun deleteNote() {
        val id = _uiState.value.noteId
        // Set synchronously so any autosave already queued behind saveMutex sees
        // isDeleted=true once it gets the lock, instead of re-inserting the note.
        _uiState.value = _uiState.value.copy(isDeleted = true, deleteError = false)
        if (id == null) return // never persisted, nothing to trash
        try {
            saveMutex.withLock { repository.moveToTrash(id) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _uiState.value = _uiState.value.copy(isDeleted = false, deleteError = true)
            throw e
        }
    }

    /**
     * Flushes any pending debounced save and suspends until it's done. Call this from the
     * caller's own coroutine scope before navigating away (see [deleteNote] for why it's a
     * plain suspend function rather than something launched internally).
     *
     * Unlike [safePersist] (used by the autosave collector, which must survive a failure to
     * keep listening for later edits), this rethrows: the caller is about to navigate away,
     * and if the write didn't actually happen, navigating anyway would silently lose the
     * edit. The caller is expected to catch this and stay on screen instead, where
     * `saveError` (set below before rethrowing) drives a retry affordance.
     */
    suspend fun flushPendingSave() {
        try {
            persist()
            _uiState.value = _uiState.value.copy(saveError = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _uiState.value = _uiState.value.copy(saveError = true)
            throw e
        }
    }

    /**
     * Best-effort fallback for exits that don't go through an explicit, awaited call to
     * [flushPendingSave] (e.g. the composable being torn down some other way). Fire-and-forget
     * on viewModelScope, so unlike [flushPendingSave] it is *not* guaranteed to complete.
     */
    fun flushPendingSaveBestEffort() {
        viewModelScope.launch { safePersist() }
    }

    /** Retries a save that previously failed; safe to call even if nothing is pending. */
    fun retrySave() {
        autosaveRequests.tryEmit(Unit)
    }

    private suspend fun safePersist() {
        try {
            persist()
            _uiState.value = _uiState.value.copy(saveError = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Keep the collector/caller alive so later edits still get a save attempt,
            // and keep the unsaved (dirty) title/content in state for a retry.
            _uiState.value = _uiState.value.copy(saveError = true)
        }
    }

    private suspend fun persist() {
        initialLoadJob?.join() // don't write pre-load default state over a real existing note
        saveMutex.withLock {
            // Re-read state *after* acquiring the lock: if another save already ran while we
            // were waiting, this picks up its result (e.g. the id it assigned) instead of a
            // stale snapshot, which is what prevented duplicate-inserting a new note.
            val state = _uiState.value
            if (state.isDeleted) return@withLock // deleted while this save was queued; don't resurrect it
            // The load failed, so title/content/etc. are still the pre-load default (blank)
            // for every untouched field, not the note's real content — writing that would
            // destroy data instead of merely losing a race. Skip, don't throw: this isn't a
            // failed write, it's a deliberate refusal to write untrustworthy state, so it
            // shouldn't block navigation away from the note the way a real save failure does.
            if (state.loadError) return@withLock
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
}
