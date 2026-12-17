package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [NoteEntity::class],
    version = 1,
    exportSchema = false
)
abstract class VoxNoteDatabase : RoomDatabase() {
    abstract fun noteDao(): NoteDao

    companion object {
        private const val DB_NAME = "voxnote_database"

        @Volatile
        private var instance: VoxNoteDatabase? = null

        fun getInstance(context: Context): VoxNoteDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    VoxNoteDatabase::class.java,
                    DB_NAME
                ).build().also { instance = it }
            }
        }
    }
}
