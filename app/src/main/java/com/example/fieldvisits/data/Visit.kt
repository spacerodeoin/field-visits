package com.example.fieldvisits.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class Outcome(val label: String) {
    SALE("Sale"),
    FOLLOW_UP("Follow-up"),
    NOT_INTERESTED("Not interested"),
    SHOP_CLOSED("Shop closed"),
}

/**
 * PENDING: never attempted. FAILED: last attempt hit a transient error, will be retried.
 * SYNCED: server accepted it. REJECTED: server permanently refused it; never retried.
 * (Stored as text, so adding REJECTED needed no schema migration.)
 */
enum class SyncState { PENDING, FAILED, SYNCED, REJECTED }

/**
 * One logged shop visit.
 *
 * [id] is generated on the phone and doubles as the idempotency key for the server, so a retry
 * after a lost response can never create a duplicate.
 */
@Entity(tableName = "visits", indices = [Index("createdAt")])
data class Visit(
    @PrimaryKey val id: String,
    val shopName: String,
    val outcome: Outcome,
    val note: String,
    val photoPath: String?,
    val createdAt: Long,
    val syncState: SyncState = SyncState.PENDING,
    val attempts: Int = 0,
    val lastError: String? = null,
    val syncedAt: Long? = null,
)
