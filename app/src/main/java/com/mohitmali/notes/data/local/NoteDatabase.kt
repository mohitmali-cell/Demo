package com.mohitmali.notes.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [Note::class, NoteFts::class],
    version = 1,
    exportSchema = true,
)
abstract class NoteDatabase : RoomDatabase() {
    abstract fun noteDao(): NoteDao

    companion object {
        const val DATABASE_NAME = "notes.db"
    }
}
