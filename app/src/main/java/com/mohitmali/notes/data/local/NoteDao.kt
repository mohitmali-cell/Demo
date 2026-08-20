package com.mohitmali.notes.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(note: Note): Long

    @Update
    suspend fun update(note: Note)

    @Delete
    suspend fun deleteForever(note: Note)

    @Query("SELECT * FROM notes WHERE id = :id")
    suspend fun getById(id: Long): Note?

    @Query("SELECT * FROM notes WHERE id = :id")
    fun observeById(id: Long): Flow<Note?>

    @Query(
        "SELECT * FROM notes WHERE is_deleted = 0 " +
            "ORDER BY is_pinned DESC, updated_at DESC"
    )
    fun observeActiveNotes(): Flow<List<Note>>

    @Query(
        "SELECT * FROM notes WHERE is_deleted = 0 AND is_favorite = 1 " +
            "ORDER BY is_pinned DESC, updated_at DESC"
    )
    fun observeFavoriteNotes(): Flow<List<Note>>

    @Query("SELECT * FROM notes WHERE is_deleted = 1 ORDER BY deleted_at DESC")
    fun observeTrashedNotes(): Flow<List<Note>>

    @Query(
        "SELECT notes.* FROM notes " +
            "JOIN notes_fts ON notes.id = notes_fts.rowid " +
            "WHERE notes_fts MATCH :query AND notes.is_deleted = 0 " +
            "ORDER BY notes.is_pinned DESC, notes.updated_at DESC"
    )
    fun searchActiveNotes(query: String): Flow<List<Note>>

    @Query("UPDATE notes SET is_deleted = 1, deleted_at = :deletedAt WHERE id = :id")
    suspend fun softDelete(id: Long, deletedAt: Long)

    @Query("UPDATE notes SET is_deleted = 0, deleted_at = NULL WHERE id = :id")
    suspend fun restore(id: Long)

    @Query("UPDATE notes SET is_pinned = :isPinned, updated_at = :updatedAt WHERE id = :id")
    suspend fun setPinned(id: Long, isPinned: Boolean, updatedAt: Long)

    @Query("UPDATE notes SET is_favorite = :isFavorite, updated_at = :updatedAt WHERE id = :id")
    suspend fun setFavorite(id: Long, isFavorite: Boolean, updatedAt: Long)

    /** Auto-purge notes that have been in the trash for more than 30 days. */
    @Query("DELETE FROM notes WHERE is_deleted = 1 AND deleted_at IS NOT NULL AND deleted_at < :cutoff")
    suspend fun purgeTrashedBefore(cutoff: Long)

    @Query("DELETE FROM notes WHERE is_deleted = 1")
    suspend fun emptyTrash()
}
