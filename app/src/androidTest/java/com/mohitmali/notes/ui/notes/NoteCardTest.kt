package com.mohitmali.notes.ui.notes

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mohitmali.notes.data.local.Note
import com.mohitmali.notes.ui.theme.NoteAppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Smoke test: NoteCard renders its title and body text. */
@RunWith(AndroidJUnit4::class)
class NoteCardTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun rendersTitleAndContent() {
        composeTestRule.setContent {
            NoteAppTheme {
                NoteCard(
                    note = Note(id = 1, title = "Shopping list", content = "Milk, eggs, bread"),
                    onClick = {},
                    onTogglePin = {},
                    onToggleFavorite = {},
                    onDelete = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Shopping list").assertExists()
        composeTestRule.onNodeWithText("Milk, eggs, bread").assertExists()
    }
}
