package com.mohitmali.notes.data.local

import androidx.room.Entity
import androidx.room.Fts4

/**
 * FTS4 shadow table over [Note] for full-text search across title and content,
 * per the SRS search requirement (<300ms over 5k notes).
 */
@Fts4(contentEntity = Note::class)
@Entity(tableName = "notes_fts")
data class NoteFts(
    val title: String,
    val content: String,
)
