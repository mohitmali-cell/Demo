package com.mohitmali.notes.ui.trash

import com.google.common.truth.Truth.assertThat
import com.mohitmali.notes.MainDispatcherRule
import com.mohitmali.notes.data.local.Note
import com.mohitmali.notes.data.repository.FakeNoteRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class TrashViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = FakeNoteRepository()

    @Test
    fun `opening Trash does not auto-purge - MVP scope is manual delete only`() = runTest {
        val old = Note(
            id = 1L,
            title = "Ancient",
            isDeleted = true,
            deletedAt = 0L, // long past any retention window
        )
        repository.setNotes(listOf(old))

        val vm = TrashViewModel(repository)
        val collectJob = launch { vm.uiState.collect {} }
        advanceUntilIdle()

        assertThat(repository.purgeCalls).isEqualTo(0)
        assertThat(vm.uiState.value.notes).containsExactly(old)

        collectJob.cancel()
    }
}
