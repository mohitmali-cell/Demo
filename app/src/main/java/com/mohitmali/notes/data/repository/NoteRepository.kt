package com.mohitmali.notes.data.repository

import com.mohitmali.notes.data.local.Note
import kotlinx.coroutines.flow.Flow

/**
 * Single source of truth for notes. Local-only (Room) for this MVP; cloud sync is
 * out of scope for AACD-1 and will sit behind this interface in a follow-up.
 */
interface NoteRepository {
    fun observeActiveNotes(): Flow<List<Note>>
    fun observeFavoriteNotes(): Flow<List<Note>>
    fun observeTrashedNotes(): Flow<List<Note>>
    fun observeNote(id: Long): Flow<Note?>
    fun searchActiveNotes(query: String): Flow<List<Note>>

    suspend fun getNote(id: Long): Note?
    suspend fun saveNote(note: Note): Long
    suspend fun moveToTrash(id: Long)
    suspend fun restoreFromTrash(id: Long)
    suspend fun deleteForever(note: Note)
    suspend fun emptyTrash()
    suspend fun setPinned(id: Long, isPinned: Boolean)
    suspend fun setFavorite(id: Long, isFavorite: Boolean)
    suspend fun purgeExpiredTrash()
}
