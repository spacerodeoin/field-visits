package com.example.fieldvisits.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Local source of truth. Kept as a plain interface so sync logic can be unit tested with a fake. */
@Dao
interface VisitDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(visit: Visit)

    @Query("SELECT * FROM visits WHERE createdAt >= :since ORDER BY createdAt DESC")
    fun observeSince(since: Long): Flow<List<Visit>>

    /** Everything still worth sending (not synced, not permanently rejected), oldest first. */
    @Query("SELECT * FROM visits WHERE syncState IN ('PENDING', 'FAILED') ORDER BY createdAt ASC")
    suspend fun unsynced(): List<Visit>

    @Query("UPDATE visits SET syncState = 'REJECTED', attempts = attempts + 1, lastError = :reason WHERE id = :id")
    suspend fun markRejected(id: String, reason: String)

    @Query("UPDATE visits SET syncState = 'SYNCED', syncedAt = :at, lastError = NULL WHERE id = :id")
    suspend fun markSynced(id: String, at: Long)

    @Query("UPDATE visits SET syncState = 'FAILED', attempts = attempts + 1, lastError = :error WHERE id = :id")
    suspend fun markFailed(id: String, error: String)
}
