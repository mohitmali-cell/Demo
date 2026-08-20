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
    fun `deleteNote moves the note to trash`() = runTest {
        val id = repository.saveNote(Note(title = "Bye"))
        val vm = viewModel(noteId = id)
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        vm.deleteNote()

        assertThat(repository.getNote(id)?.isDeleted).isTrue()

        collectJob.cancel()
    }

    @Test
    fun `deleteNote completes as an awaited call, not a fire-and-forget viewModelScope job`() = runTest {
        val id = repository.saveNote(Note(title = "Bye"))
        val vm = viewModel(noteId = id)

        // Deliberately no advanceUntilIdle(): if deleteNote() were internally a
        // viewModelScope.launch, this assertion would fail because nothing pumped it.
        vm.deleteNote()

        assertThat(repository.getNote(id)?.isDeleted).isTrue()
    }

    @Test
    fun `flushPendingSave persists immediately without waiting for debounce`() = runTest {
        val vm = viewModel()
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        vm.onContentChange("Quick note")
        vm.flushPendingSave()

        val id = vm.uiState.value.noteId
        assertThat(id).isNotNull()
        assertThat(repository.getNote(id!!)?.content).isEqualTo("Quick note")

        collectJob.cancel()
    }

    @Test
    fun `flushPendingSave completes as an awaited call, not a fire-and-forget viewModelScope job`() = runTest {
        val vm = viewModel()

        vm.onContentChange("Direct save")
        // Deliberately no advanceUntilIdle(): if flushPendingSave() were internally a
        // viewModelScope.launch, this assertion would fail because nothing pumped it.
        vm.flushPendingSave()

        val id = vm.uiState.value.noteId
        assertThat(id).isNotNull()
        assertThat(repository.getNote(id!!)?.content).isEqualTo("Direct save")
    }

    @Test
    fun `a save queued behind delete does not resurrect the note`() = runTest {
        val id = repository.saveNote(Note(title = "Bye"))
        val vm = viewModel(noteId = id)
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        // Edit (queues a debounced save), then delete before the debounce fires.
        vm.onTitleChange("Edited after delete request")
        vm.deleteNote()
        advanceUntilIdle() // lets the still-pending debounced save run too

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
        // Mirrors NoteEditorScreen: the back-arrow's awaited flush racing the onDispose
        // best-effort flush, both launched independently rather than sequentially awaited.
        val flush1 = launch { vm.flushPendingSave() }
        val flush2 = launch { vm.flushPendingSave() }
        advanceUntilIdle()
        flush1.join()
        flush2.join()

        assertThat(repository.observeActiveNotes().first()).hasSize(1)

        collectJob.cancel()
    }

    @Test
    fun `editing only the title before load resolves preserves the rest of the loaded note`() = runTest {
        val original = Note(
            title = "Original title",
            content = "Original body",
            colorHex = "#FFCDD2",
            isPinned = true,
            isFavorite = true,
        )
        val id = repository.saveNote(original)
        repository.loadDelayMillis = 1_000
        val vm = viewModel(noteId = id)
        val collectJob = launch { vm.uiState.collect {} }

        // User edits only the title before repository.getNote(id) resolves.
        advanceTimeBy(100)
        vm.onTitleChange("Edited before load resolved")
        // The debounce fires at t=500, well before the load resolves at t=1000: persist()
        // joins the load first, so it writes the merged (not pre-load-default) state.
        advanceUntilIdle()

        val saved = repository.getNote(id)
        assertThat(saved?.title).isEqualTo("Edited before load resolved")
        assertThat(saved?.content).isEqualTo("Original body")
        assertThat(saved?.colorHex).isEqualTo("#FFCDD2")
        assertThat(saved?.isPinned).isTrue()
        assertThat(saved?.isFavorite).isTrue()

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

    @Test
    fun `flushPendingSave rethrows and keeps saveError set when the write fails`() = runTest {
        val vm = viewModel()
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        vm.onContentChange("Should not be lost")
        repository.saveNoteError = RuntimeException("boom")

        var threw = false
        try {
            vm.flushPendingSave()
        } catch (e: Exception) {
            threw = true
        }

        // A failed final flush must be visible to the caller (NoteEditorScreen navigates
        // only after flushPendingSave() succeeds) and must not silently drop the edit.
        assertThat(threw).isTrue()
        assertThat(vm.uiState.value.saveError).isTrue()
        assertThat(vm.uiState.value.noteId).isNull()

        // Once the underlying write starts succeeding again (e.g. the user retries), the
        // exact same content is not lost — it's still sitting in uiState, ready to persist.
        repository.saveNoteError = null
        vm.flushPendingSave()
        assertThat(vm.uiState.value.saveError).isFalse()
        val id = vm.uiState.value.noteId
        assertThat(id).isNotNull()
        assertThat(repository.getNote(id!!)?.content).isEqualTo("Should not be lost")

        collectJob.cancel()
    }

    @Test
    fun `a failed initial load blocks persist from writing blank state over the real note`() = runTest {
        val id = repository.saveNote(Note(title = "Original", content = "Original body"))
        repository.getNoteError = RuntimeException("boom")
        val vm = viewModel(noteId = id)
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle() // load throws; Job.join() alone would not surface that to persist()

        assertThat(vm.uiState.value.loadError).isTrue()

        vm.onTitleChange("Typed after load failed")
        advanceTimeBy(500)
        advanceUntilIdle() // debounced autosave fires; must be a no-op, not a blank overwrite

        // flushPendingSave() does not throw here: refusing to write untrustworthy state is
        // a deliberate skip, not a failed write, so it must not trap the user on this screen
        // the way a genuine save failure (see the test above) does.
        vm.flushPendingSave()

        repository.getNoteError = null
        val saved = repository.getNote(id)
        assertThat(saved?.title).isEqualTo("Original")
        assertThat(saved?.content).isEqualTo("Original body")

        collectJob.cancel()
    }

    @Test
    fun `retryLoad recovers from a failed initial load and resumes normal saving`() = runTest {
        val id = repository.saveNote(Note(title = "Original", content = "Original body"))
        repository.getNoteError = RuntimeException("boom")
        val vm = viewModel(noteId = id)
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        assertThat(vm.uiState.value.loadError).isTrue()

        repository.getNoteError = null
        vm.retryLoad()
        advanceUntilIdle()

        // The retry actually re-read the note (not just cleared the flag): real content is
        // now in state, and it's safe to write again.
        assertThat(vm.uiState.value.loadError).isFalse()
        assertThat(vm.uiState.value.title).isEqualTo("Original")
        assertThat(vm.uiState.value.content).isEqualTo("Original body")

        vm.onContentChange("Edited after recovery")
        advanceTimeBy(500)
        advanceUntilIdle()

        assertThat(repository.getNote(id)?.content).isEqualTo("Edited after recovery")

        collectJob.cancel()
    }
}
