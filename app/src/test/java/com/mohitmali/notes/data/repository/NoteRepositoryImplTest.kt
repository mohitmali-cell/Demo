package com.mohitmali.notes.data.repository

import com.google.common.truth.Truth.assertThat
import com.mohitmali.notes.data.local.Note
import com.mohitmali.notes.data.local.NoteDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

/** Minimal hand-rolled fake; keeps this test free of a mocking framework dependency. */
private class FakeNoteDao : NoteDao {
    val notes = mutableListOf<Note>()
    var nextId = 1L
    var lastSoftDeleteId: Long? = null
    var lastPurgeCutoff: Long? = null

    override suspend fun insert(note: Note): Long {
        val id = if (note.id == 0L) nextId++ else note.id
        notes.removeAll { it.id == id }
        notes.add(note.copy(id = id))
        return id
    }

    override suspend fun update(note: Note) {
        val idx = notes.indexOfFirst { it.id == note.id }
        if (idx >= 0) notes[idx] = note
    }

    override suspend fun deleteForever(note: Note) {
        notes.removeAll { it.id == note.id }
    }

    override suspend fun getById(id: Long): Note? = notes.find { it.id == id }

    override fun observeById(id: Long): Flow<Note?> = MutableStateFlow(notes.find { it.id == id })

    override fun observeActiveNotes(): Flow<List<Note>> =
        MutableStateFlow(notes.filter { !it.isDeleted })

    override fun observeFavoriteNotes(): Flow<List<Note>> =
        MutableStateFlow(notes.filter { !it.isDeleted && it.isFavorite })

    override fun observeTrashedNotes(): Flow<List<Note>> =
        MutableStateFlow(notes.filter { it.isDeleted })

    override fun searchActiveNotes(query: String): Flow<List<Note>> =
        MutableStateFlow(notes.filter { !it.isDeleted })

    override suspend fun softDelete(id: Long, deletedAt: Long) {
        lastSoftDeleteId = id
        val idx = notes.indexOfFirst { it.id == id }
        if (idx >= 0) notes[idx] = notes[idx].copy(isDeleted = true, deletedAt = deletedAt)
    }

    override suspend fun restore(id: Long) {
        val idx = notes.indexOfFirst { it.id == id }
        if (idx >= 0) notes[idx] = notes[idx].copy(isDeleted = false, deletedAt = null)
    }

    override suspend fun setPinned(id: Long, isPinned: Boolean, updatedAt: Long) {
        val idx = notes.indexOfFirst { it.id == id }
        if (idx >= 0) notes[idx] = notes[idx].copy(isPinned = isPinned, updatedAt = updatedAt)
    }

    override suspend fun setFavorite(id: Long, isFavorite: Boolean, updatedAt: Long) {
        val idx = notes.indexOfFirst { it.id == id }
        if (idx >= 0) notes[idx] = notes[idx].copy(isFavorite = isFavorite, updatedAt = updatedAt)
    }

    override suspend fun purgeTrashedBefore(cutoff: Long) {
        lastPurgeCutoff = cutoff
        notes.removeAll { it.isDeleted && it.deletedAt != null && it.deletedAt!! < cutoff }
    }

    override suspend fun emptyTrash() {
        notes.removeAll { it.isDeleted }
    }
}

class NoteRepositoryImplTest {

    private lateinit var dao: FakeNoteDao
    private lateinit var repository: NoteRepositoryImpl

    @Before
    fun setUp() {
        dao = FakeNoteDao()
        repository = NoteRepositoryImpl(dao)
    }

    @Test
    fun `saveNote inserts a new note and returns its id`() = runTest {
        val id = repository.saveNote(Note(title = "Hello", content = "World"))

        assertThat(id).isEqualTo(1L)
        assertThat(dao.notes.single().title).isEqualTo("Hello")
    }

    @Test
    fun `saveNote stamps updatedAt on every call`() = runTest {
        val id = repository.saveNote(Note(title = "A", updatedAt = 0L))
        val savedFirst = dao.getById(id)!!.updatedAt

        repository.saveNote(Note(id = id, title = "A edited", updatedAt = 0L))
        val savedSecond = dao.getById(id)!!.updatedAt

        assertThat(savedFirst).isGreaterThan(0L)
        assertThat(savedSecond).isAtLeast(savedFirst)
    }

    @Test
    fun `moveToTrash soft deletes the note`() = runTest {
        val id = repository.saveNote(Note(title = "Bye"))

        repository.moveToTrash(id)

        assertThat(dao.lastSoftDeleteId).isEqualTo(id)
        assertThat(dao.getById(id)!!.isDeleted).isTrue()
    }

    @Test
    fun `restoreFromTrash clears the deleted flag`() = runTest {
        val id = repository.saveNote(Note(title = "Bye"))
        repository.moveToTrash(id)

        repository.restoreFromTrash(id)

        assertThat(dao.getById(id)!!.isDeleted).isFalse()
    }

    @Test
    fun `setPinned and setFavorite toggle flags`() = runTest {
        val id = repository.saveNote(Note(title = "Pin me"))

        repository.setPinned(id, true)
        repository.setFavorite(id, true)

        val saved = dao.getById(id)!!
        assertThat(saved.isPinned).isTrue()
        assertThat(saved.isFavorite).isTrue()
    }

    @Test
    fun `purgeExpiredTrash uses a 30-day cutoff`() = runTest {
        repository.purgeExpiredTrash()

        val cutoff = dao.lastPurgeCutoff!!
        val expectedApprox = System.currentTimeMillis() - TRASH_RETENTION_MILLIS
        assertThat(cutoff).isWithin(5000).of(expectedApprox)
    }

    @Test
    fun `searchActiveNotes with blank query emits empty list without hitting the dao`() = runTest {
        repository.saveNote(Note(title = "Something"))

        val results = repository.searchActiveNotes("   ")

        // toFtsMatchQuery returns null for blank input, short-circuiting to flowOf(emptyList())
        var emitted: List<Note>? = null
        results.collect { emitted = it }
        assertThat(emitted).isEmpty()
    }
}
