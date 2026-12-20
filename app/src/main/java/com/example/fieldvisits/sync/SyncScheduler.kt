package com.example.fieldvisits.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.fieldvisits.FieldVisitsApp
import java.util.concurrent.TimeUnit

fun interface SyncScheduler {
    fun requestSync()
}

/**
 * WorkManager gives us what a field app needs: work survives process death and reboots, only runs
 * with a connection, and retries with exponential backoff for as long as it takes.
 */
class WorkManagerSyncScheduler(context: Context) : SyncScheduler {
    private val workManager = WorkManager.getInstance(context)

    override fun requestSync() {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .build()
        // REPLACE: a new visit or a manual "Sync now" should try immediately and reset the backoff.
        // Re-sending something already in flight is safe because the server dedupes on visit id.
        workManager.enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    private companion object {
        const val UNIQUE_NAME = "visit-sync"
        const val BACKOFF_SECONDS = 10L
    }
}

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val engine = (applicationContext as FieldVisitsApp).container.syncEngine
        return if (engine.syncPending().hasFailures) Result.retry() else Result.success()
    }
}
