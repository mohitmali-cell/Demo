package com.mohitmali.notes.data.repository

import com.mohitmali.notes.data.local.Note
import com.mohitmali.notes.data.local.NoteDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject

const val TRASH_RETENTION_MILLIS: Long = 30L * 24 * 60 * 60 * 1000 // 30 days

class NoteRepositoryImpl @Inject constructor(
    private val noteDao: NoteDao,
) : NoteRepository {

    override fun observeActiveNotes(): Flow<List<Note>> = noteDao.observeActiveNotes()

    override fun observeFavoriteNotes(): Flow<List<Note>> = noteDao.observeFavoriteNotes()

    override fun observeTrashedNotes(): Flow<List<Note>> = noteDao.observeTrashedNotes()

    override fun observeNote(id: Long): Flow<Note?> = noteDao.observeById(id)

    override fun searchActiveNotes(query: String): Flow<List<Note>> {
        val ftsQuery = toFtsMatchQuery(query) ?: return flowOf(emptyList())
        return noteDao.searchActiveNotes(ftsQuery)
    }

    override suspend fun getNote(id: Long): Note? = noteDao.getById(id)

    override suspend fun saveNote(note: Note): Long {
        val toSave = note.copy(updatedAt = System.currentTimeMillis())
        return noteDao.insert(toSave)
    }

    override suspend fun moveToTrash(id: Long) {
        noteDao.softDelete(id, deletedAt = System.currentTimeMillis())
    }

    override suspend fun restoreFromTrash(id: Long) {
        noteDao.restore(id)
    }

    override suspend fun deleteForever(note: Note) {
        noteDao.deleteForever(note)
    }

    override suspend fun emptyTrash() {
        noteDao.emptyTrash()
    }

    override suspend fun setPinned(id: Long, isPinned: Boolean) {
        noteDao.setPinned(id, isPinned, updatedAt = System.currentTimeMillis())
    }

    override suspend fun setFavorite(id: Long, isFavorite: Boolean) {
        noteDao.setFavorite(id, isFavorite, updatedAt = System.currentTimeMillis())
    }

    override suspend fun purgeExpiredTrash() {
        noteDao.purgeTrashedBefore(System.currentTimeMillis() - TRASH_RETENTION_MILLIS)
    }
}

/**
 * Turns free-form user input into a safe FTS4 MATCH expression: each token is
 * quoted (to neutralize FTS operator syntax) and suffixed with `*` for prefix
 * matching, then joined with implicit AND. Returns null for blank input.
 */
internal fun toFtsMatchQuery(rawQuery: String): String? {
    val tokens = rawQuery
        .trim()
        .split(Regex("\\s+"))
        .filter { it.isNotBlank() }
    if (tokens.isEmpty()) return null
    return tokens.joinToString(" ") { token ->
        val escaped = token.replace("\"", "\"\"")
        "\"$escaped\"*"
    }
}
