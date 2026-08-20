package com.mohitmali.notes.ui.navigation

sealed class Screen(val route: String) {
    object NotesList : Screen("notes_list")
    object Trash : Screen("trash")

    object Editor : Screen("editor?noteId={noteId}") {
        const val ARG_NOTE_ID = "noteId"
        const val NEW_NOTE_ID = -1L

        fun routeForNote(noteId: Long?): String =
            "editor?noteId=${noteId ?: NEW_NOTE_ID}"
    }
}
