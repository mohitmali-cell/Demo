package com.mohitmali.notes.ui.editor

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.mohitmali.notes.MainDispatcherRule
import com.mohitmali.notes.data.local.Note
import com.mohitmali.notes.data.repository.FakeNoteRepository
import com.mohitmali.notes.ui.navigation.Screen
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class NoteEditorViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = FakeNoteRepository()

    private fun viewModel(noteId: Long? = null): NoteEditorViewModel {
        val handle = SavedStateHandle(
            mapOf(Screen.Editor.ARG_NOTE_ID to (noteId ?: Screen.Editor.NEW_NOTE_ID)),
        )
        return NoteEditorViewModel(repository, handle)
    }

    @Test
    fun `new note is not persisted until content is typed`() = runTest {
        val vm = viewModel()
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        assertThat(vm.uiState.value.noteId).isNull()
        assertThat(repository.getNote(1L)).isNull()

        collectJob.cancel()
    }

    @Test
    fun `typing autosaves after debounce and assigns an id`() = runTest {
        val vm = viewModel()
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        vm.onTitleChange("Shopping list")
        advanceTimeBy(500)
        advanceUntilIdle()

        assertThat(vm.uiState.value.noteId).isNotNull()
        val saved = repository.getNote(vm.uiState.value.noteId!!)
        assertThat(saved?.title).isEqualTo("Shopping list")

        collectJob.cancel()
    }

    @Test
    fun `rapid keystrokes only save once after debounce settles`() = runTest {
        val vm = viewModel()
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        vm.onTitleChange("A")
        advanceTimeBy(100)
        vm.onTitleChange("Ab")
        advanceTimeBy(100)
        vm.onTitleChange("Abc")
        advanceTimeBy(500)
        advanceUntilIdle()

        val id = vm.uiState.value.noteId
        assertThat(id).isNotNull()
        assertThat(repository.getNote(id!!)?.title).isEqualTo("Abc")

        collectJob.cancel()
    }

    @Test
    fun `loads an existing note by id`() = runTest {
        val id = repository.saveNote(Note(title = "Existing", content = "Body"))
        val vm = viewModel(noteId = id)
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        assertThat(vm.uiState.value.title).isEqualTo("Existing")
        assertThat(vm.uiState.value.content).isEqualTo("Body")
        assertThat(vm.uiState.value.isLoading).isFalse()

        collectJob.cancel()
    }

    @Test
    fun `onDeleteNote moves the note to trash`() = runTest {
        val id = repository.saveNote(Note(title = "Bye"))
        val vm = viewModel(noteId = id)
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        vm.onDeleteNote()
        advanceUntilIdle()

        assertThat(repository.getNote(id)?.isDeleted).isTrue()

        collectJob.cancel()
    }

    @Test
    fun `flushPendingSave persists immediately without waiting for debounce`() = runTest {
        val vm = viewModel()
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        vm.onContentChange("Quick note")
        vm.flushPendingSave()
        advanceUntilIdle()

        val id = vm.uiState.value.noteId
        assertThat(id).isNotNull()
        assertThat(repository.getNote(id!!)?.content).isEqualTo("Quick note")

        collectJob.cancel()
    }

    @Test
    fun `a save queued behind delete does not resurrect the note`() = runTest {
        val id = repository.saveNote(Note(title = "Bye"))
        val vm = viewModel(noteId = id)
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        // Edit (queues a debounced save), then delete before the debounce fires.
        vm.onTitleChange("Edited after delete request")
        vm.onDeleteNote()
        advanceUntilIdle() // lets both the delete and the (still-pending) debounced save run

        val saved = repository.getNote(id)
        assertThat(saved?.isDeleted).isTrue()

        collectJob.cancel()
    }

    @Test
    fun `back navigation flush and dispose flush do not insert a new note twice`() = runTest {
        val vm = viewModel()
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        vm.onContentChange("Only once")
        // Mirrors NoteEditorScreen: the back-arrow IconButton flushes, then onDispose flushes too.
        vm.flushPendingSave()
        vm.flushPendingSave()
        advanceUntilIdle()

        assertThat(repository.observeActiveNotes().first()).hasSize(1)

        collectJob.cancel()
    }

    @Test
    fun `clearing an existing note persists the blank content`() = runTest {
        val id = repository.saveNote(Note(title = "Has content", content = "Body"))
        val vm = viewModel(noteId = id)
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        vm.onTitleChange("")
        vm.onContentChange("")
        advanceTimeBy(500)
        advanceUntilIdle()

        val saved = repository.getNote(id)
        assertThat(saved?.title).isEmpty()
        assertThat(saved?.content).isEmpty()

        collectJob.cancel()
    }

    @Test
    fun `a slow initial load does not clobber edits made while it was in flight`() = runTest {
        val id = repository.saveNote(Note(title = "Original", content = "Original body"))
        repository.loadDelayMillis = 1_000
        val vm = viewModel(noteId = id)
        val collectJob = launch { vm.uiState.collect {} }

        // User starts typing before repository.getNote(id) resolves.
        advanceTimeBy(100)
        vm.onTitleChange("Typed while loading")
        advanceUntilIdle()

        assertThat(vm.uiState.value.title).isEqualTo("Typed while loading")

        collectJob.cancel()
    }
}
