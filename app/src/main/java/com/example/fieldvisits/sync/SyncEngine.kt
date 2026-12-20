package com.example.fieldvisits.sync

import com.example.fieldvisits.data.VisitDao
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** [failed] are transient failures worth retrying; [rejected] are permanent and are not. */
data class SyncReport(val synced: Int, val failed: Int, val rejected: Int = 0) {
    /** True when another run could still make progress, i.e. the scheduler should retry. */
    val hasFailures: Boolean get() = failed > 0
}

/**
 * Pushes every un-synced visit to the server, one at a time, oldest first.
 *
 * - A failure on one visit never blocks the others.
 * - Failed visits stay in the database as FAILED and are picked up again on the next run; *when*
 *   that next run happens (backoff, network constraint) is the scheduler's job, not the engine's.
 * - Concurrent calls are serialized, so a "sync now" tap and a background worker can't double-send.
 */
class SyncEngine(
    private val dao: VisitDao,
    private val api: VisitApi,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val lock = Mutex()

    suspend fun syncPending(): SyncReport = lock.withLock {
        var synced = 0
        var failed = 0
        var rejected = 0
        for (visit in dao.unsynced()) {
            try {
                api.submit(visit)
                dao.markSynced(visit.id, now())
                synced++
            } catch (e: CancellationException) {
                throw e
            } catch (e: PermanentSyncException) {
                dao.markRejected(visit.id, e.message ?: "Rejected by server")
                rejected++
            } catch (e: Exception) {
                dao.markFailed(visit.id, e.message ?: e::class.java.simpleName)
                failed++
            }
        }
        SyncReport(synced, failed, rejected)
    }
}
