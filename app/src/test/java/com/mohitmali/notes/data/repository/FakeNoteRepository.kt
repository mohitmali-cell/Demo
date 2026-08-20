package com.mohitmali.notes.data.repository

import com.mohitmali.notes.data.local.Note
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map

/** In-memory fake for ViewModel tests; avoids standing up Room/Hilt in unit tests. */
class FakeNoteRepository : NoteRepository {
    private val state = MutableStateFlow<List<Note>>(emptyList())
    private var nextId = 1L
    var purgeCalls = 0
        private set

    /** Simulates a slow `getNote` lookup, e.g. to test races with in-flight edits. */
    var loadDelayMillis = 0L

    /** When set, the next `getNote` call throws this instead of returning a result. */
    var getNoteError: Exception? = null

    /** When set, the next `saveNote` call throws this instead of writing. */
    var saveNoteError: Exception? = null

    fun setNotes(notes: List<Note>) {
        state.value = notes
    }

    override fun observeActiveNotes(): Flow<List<Note>> =
        state.asStateFlow().map { list ->
            list.filter { !it.isDeleted }.sortedWith(pinnedThenRecentComparator)
        }

    override fun observeFavoriteNotes(): Flow<List<Note>> =
        state.asStateFlow().map { list ->
            list.filter { !it.isDeleted && it.isFavorite }.sortedWith(pinnedThenRecentComparator)
        }

    override fun observeTrashedNotes(): Flow<List<Note>> =
        state.asStateFlow().map { list -> list.filter { it.isDeleted } }

    override fun observeNote(id: Long): Flow<Note?> =
        state.asStateFlow().map { list -> list.find { it.id == id } }

    override fun searchActiveNotes(query: String): Flow<List<Note>> =
        state.asStateFlow().map { list ->
            list.filter { !it.isDeleted && (it.title.contains(query, true) || it.content.contains(query, true)) }
                .sortedWith(pinnedThenRecentComparator)
        }

    override suspend fun getNote(id: Long): Note? {
        if (loadDelayMillis > 0) delay(loadDelayMillis)
        getNoteError?.let { throw it }
        return state.value.find { it.id == id }
    }

    override suspend fun saveNote(note: Note): Long {
        saveNoteError?.let { throw it }
        val id = if (note.id == 0L) nextId++ else note.id
        val toSave = note.copy(id = id)
        state.value = state.value.filterNot { it.id == id } + toSave
        return id
    }

    override suspend fun moveToTrash(id: Long) {
        state.value = state.value.map { if (it.id == id) it.copy(isDeleted = true, deletedAt = System.currentTimeMillis()) else it }
    }

    override suspend fun restoreFromTrash(id: Long) {
        state.value = state.value.map { if (it.id == id) it.copy(isDeleted = false, deletedAt = null) else it }
    }

    override suspend fun deleteForever(note: Note) {
        state.value = state.value.filterNot { it.id == note.id }
    }

    override suspend fun emptyTrash() {
        state.value = state.value.filterNot { it.isDeleted }
    }

    override suspend fun setPinned(id: Long, isPinned: Boolean) {
        state.value = state.value.map { if (it.id == id) it.copy(isPinned = isPinned) else it }
    }

    override suspend fun setFavorite(id: Long, isFavorite: Boolean) {
        state.value = state.value.map { if (it.id == id) it.copy(isFavorite = isFavorite) else it }
    }

    override suspend fun purgeExpiredTrash() {
        purgeCalls++
    }

    companion object {
        /** Mirrors NoteDao's `ORDER BY is_pinned DESC, updated_at DESC`. */
        private val pinnedThenRecentComparator =
            compareByDescending<Note> { it.isPinned }.thenByDescending { it.updatedAt }
    }
}
