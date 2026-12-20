package com.example.fieldvisits.data

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [Visit::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun visitDao(): VisitDao
}
