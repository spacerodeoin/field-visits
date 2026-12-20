package com.example.fieldvisits.data

import com.example.fieldvisits.sync.SyncScheduler
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

class VisitRepository(
    private val dao: VisitDao,
    private val scheduler: SyncScheduler,
    private val now: () -> Long = System::currentTimeMillis,
) {
    fun observeToday(): Flow<List<Visit>> {
        val startOfDay = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return dao.observeSince(startOfDay)
    }

    /**
     * Writes the visit to disk first, and only then asks for a sync. If the process dies right
     * after this returns, the visit is still stored and will be sent on the next sync.
     */
    suspend fun save(shopName: String, outcome: Outcome, note: String, photoPath: String?) {
        dao.insert(
            Visit(
                id = UUID.randomUUID().toString(),
                shopName = shopName.trim(),
                outcome = outcome,
                note = note.trim(),
                photoPath = photoPath,
                createdAt = now(),
            ),
        )
        scheduler.requestSync()
    }

    fun requestSync() = scheduler.requestSync()
}
