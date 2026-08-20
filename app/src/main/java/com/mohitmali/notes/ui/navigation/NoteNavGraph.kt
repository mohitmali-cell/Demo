package com.mohitmali.notes.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.mohitmali.notes.ui.editor.NoteEditorScreen
import com.mohitmali.notes.ui.notes.NotesListScreen
import com.mohitmali.notes.ui.trash.TrashScreen

@Composable
fun NoteNavGraph(navController: NavHostController = rememberNavController()) {
    NavHost(navController = navController, startDestination = Screen.NotesList.route) {
        composable(Screen.NotesList.route) {
            NotesListScreen(
                onNoteClick = { noteId -> navController.navigate(Screen.Editor.routeForNote(noteId)) },
                onAddNote = { navController.navigate(Screen.Editor.routeForNote(null)) },
                onOpenTrash = { navController.navigate(Screen.Trash.route) },
            )
        }
        composable(
            route = Screen.Editor.route,
            arguments = listOf(
                navArgument(Screen.Editor.ARG_NOTE_ID) {
                    type = NavType.LongType
                    defaultValue = Screen.Editor.NEW_NOTE_ID
                },
            ),
        ) {
            NoteEditorScreen(
                onBack = { navController.popBackStack() },
            )
        }
        composable(Screen.Trash.route) {
            TrashScreen(onBack = { navController.popBackStack() })
        }
    }
}
