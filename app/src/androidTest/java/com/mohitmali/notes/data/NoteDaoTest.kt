package com.mohitmali.notes.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.mohitmali.notes.data.local.Note
import com.mohitmali.notes.data.local.NoteDao
import com.mohitmali.notes.data.local.NoteDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented DAO tests, incl. the FTS4 full-text search path (Query.MATCH is not
 * supported by Room's in-memory JVM test mode, so this runs against a real SQLite
 * via an on-device / emulator instrumentation run).
 */
@RunWith(AndroidJUnit4::class)
class NoteDaoTest {

    private lateinit var db: NoteDatabase
    private lateinit var dao: NoteDao

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(context, NoteDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.noteDao()
    }

    @After
    fun closeDb() {
        db.close()
    }

    @Test
    fun insertAndRetrieveNote() = runTest {
        val id = dao.insert(Note(title = "Groceries", content = "Milk, eggs"))
        val note = dao.getById(id)
        assertThat(note?.title).isEqualTo("Groceries")
    }

    @Test
    fun activeNotesExcludeDeletedAndSortPinnedFirst() = runTest {
        dao.insert(Note(title = "Normal", updatedAt = 1))
        dao.insert(Note(title = "Pinned", isPinned = true, updatedAt = 2))
        val deletedId = dao.insert(Note(title = "Gone", updatedAt = 3))
        dao.softDelete(deletedId, deletedAt = System.currentTimeMillis())

        val active = dao.observeActiveNotes().first()

        assertThat(active.map { it.title }).containsExactly("Pinned", "Normal").inOrder()
    }

    @Test
    fun searchMatchesTitleAndContent() = runTest {
        dao.insert(Note(title = "Trip to Paris", content = "Book flights"))
        dao.insert(Note(title = "Groceries", content = "Buy croissants in Paris market"))
        dao.insert(Note(title = "Unrelated", content = "Nothing here"))

        val results = dao.searchActiveNotes("\"paris\"*").first()

        assertThat(results.map { it.title }).containsExactly("Trip to Paris", "Groceries")
    }

    @Test
    fun softDeleteThenRestore() = runTest {
        val id = dao.insert(Note(title = "Restorable"))

        dao.softDelete(id, deletedAt = System.currentTimeMillis())
        assertThat(dao.getById(id)?.isDeleted).isTrue()

        dao.restore(id)
        assertThat(dao.getById(id)?.isDeleted).isFalse()
    }

    @Test
    fun purgeTrashedBeforeCutoffRemovesOnlyOldNotes() = runTest {
        val oldId = dao.insert(Note(title = "Old"))
        val recentId = dao.insert(Note(title = "Recent"))
        val now = System.currentTimeMillis()
        dao.softDelete(oldId, deletedAt = now - 40L * 24 * 60 * 60 * 1000)
        dao.softDelete(recentId, deletedAt = now - 1000)

        dao.purgeTrashedBefore(now - 30L * 24 * 60 * 60 * 1000)

        assertThat(dao.getById(oldId)).isNull()
        assertThat(dao.getById(recentId)).isNotNull()
    }

    @Test
    fun pinAndFavoriteFlagsUpdate() = runTest {
        val id = dao.insert(Note(title = "Flag me"))

        dao.setPinned(id, true, updatedAt = System.currentTimeMillis())
        dao.setFavorite(id, true, updatedAt = System.currentTimeMillis())

        val note = dao.getById(id)
        assertThat(note?.isPinned).isTrue()
        assertThat(note?.isFavorite).isTrue()
    }
}
