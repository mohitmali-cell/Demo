package com.mohitmali.notes.ui.notes

import com.google.common.truth.Truth.assertThat
import com.mohitmali.notes.MainDispatcherRule
import com.mohitmali.notes.data.local.Note
import com.mohitmali.notes.data.repository.FakeNoteRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NotesListViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = FakeNoteRepository()

    private fun viewModel() = NotesListViewModel(repository)

    @Test
    fun `initial state lists active notes pinned first`() = runTest {
        repository.setNotes(
            listOf(
                Note(id = 1, title = "A", updatedAt = 1),
                Note(id = 2, title = "B", isPinned = true, updatedAt = 2),
                Note(id = 3, title = "Deleted", isDeleted = true, updatedAt = 3),
            ),
        )
        val vm = viewModel()
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        assertThat(vm.uiState.value.notes.map { it.id }).containsExactly(2L, 1L).inOrder()

        collectJob.cancel()
    }

    @Test
    fun `search query filters notes after debounce`() = runTest {
        repository.setNotes(
            listOf(
                Note(id = 1, title = "Groceries", updatedAt = 1),
                Note(id = 2, title = "Workout plan", updatedAt = 2),
            ),
        )
        val vm = viewModel()
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        vm.onQueryChange("Groc")
        advanceTimeBy(300)
        advanceUntilIdle()

        assertThat(vm.uiState.value.notes.map { it.id }).containsExactly(1L)

        collectJob.cancel()
    }

    @Test
    fun `onToggleLayout flips between grid and list`() = runTest {
        val vm = viewModel()
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()
        val initial = vm.uiState.value.layout

        vm.onToggleLayout()
        advanceUntilIdle()

        assertThat(vm.uiState.value.layout).isNotEqualTo(initial)

        collectJob.cancel()
    }

    @Test
    fun `onDeleteNote moves the note to trash`() = runTest {
        repository.setNotes(listOf(Note(id = 1, title = "Bye", updatedAt = 1)))
        val vm = viewModel()
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        vm.onDeleteNote(Note(id = 1, title = "Bye"))
        advanceUntilIdle()

        assertThat(vm.uiState.value.notes).isEmpty()

        collectJob.cancel()
    }

    @Test
    fun `onTogglePin and onToggleFavorite update flags`() = runTest {
        repository.setNotes(listOf(Note(id = 1, title = "Note", updatedAt = 1)))
        val vm = viewModel()
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        vm.onTogglePin(Note(id = 1, title = "Note"))
        vm.onToggleFavorite(Note(id = 1, title = "Note"))
        advanceUntilIdle()

        val note = vm.uiState.value.notes.single()
        assertThat(note.isPinned).isTrue()
        assertThat(note.isFavorite).isTrue()

        collectJob.cancel()
    }
}
