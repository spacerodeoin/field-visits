package com.example.fieldvisits

import android.app.Application
import android.content.Context
import androidx.room.Room
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import com.example.fieldvisits.data.AppDatabase
import com.example.fieldvisits.data.VisitRepository
import com.example.fieldvisits.sync.FakeConnectivity
import com.example.fieldvisits.sync.FakeVisitApi
import com.example.fieldvisits.sync.SyncEngine
import com.example.fieldvisits.sync.WorkManagerSyncScheduler

/** Hand-rolled DI: small enough that a framework would be more code than it saves. */
class AppContainer(context: Context) {
    private val db = Room.databaseBuilder(context, AppDatabase::class.java, "visits.db").build()
    private val dao = db.visitDao()

    // The demo "no signal" switch is remembered across restarts so offline persistence can be shown.
    private val demoPrefs = context.getSharedPreferences("demo", Context.MODE_PRIVATE)
    val connectivity = FakeConnectivity(demoPrefs.getBoolean("online", true))
    private val api = FakeVisitApi(connectivity)
    val syncEngine = SyncEngine(dao, api)
    val repository = VisitRepository(dao, WorkManagerSyncScheduler(context))

    init {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            connectivity.online.drop(1).collect { demoPrefs.edit().putBoolean("online", it).apply() }
        }
    }
}

class FieldVisitsApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Anything saved before the last app/process death but never acknowledged gets retried now.
        container.repository.requestSync()
    }
}
