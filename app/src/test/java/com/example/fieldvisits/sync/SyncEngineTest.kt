package com.example.fieldvisits.sync

import com.example.fieldvisits.data.Outcome
import com.example.fieldvisits.data.SyncState
import com.example.fieldvisits.data.Visit
import com.example.fieldvisits.data.VisitDao
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class SyncEngineTest {
    private val dao = InMemoryDao()
    private val connectivity = FakeConnectivity()
    private val api = RecordingApi(FakeVisitApi(connectivity, latencyMs = 0))
    private val engine = SyncEngine(dao, api, now = { 1_000L })

    @Test
    fun `synced visits are marked synced with a timestamp`() = runTest {
        dao.insert(visit("a"))

        val report = engine.syncPending()

        assertEquals(SyncReport(synced = 1, failed = 0), report)
        val a = dao.get("a")
        assertEquals(SyncState.SYNCED, a.syncState)
        assertEquals(1_000L, a.syncedAt)
        assertNull(a.lastError)
    }

    @Test
    fun `offline failure keeps the visit, records the error and counts the attempt`() = runTest {
        connectivity.online.value = false
        dao.insert(visit("a"))

        val report = engine.syncPending()

        assertEquals(SyncReport(synced = 0, failed = 1), report)
        assertTrue(report.hasFailures)
        val a = dao.get("a")
        assertEquals(SyncState.FAILED, a.syncState)
        assertEquals(1, a.attempts)
        assertEquals("No signal", a.lastError)
    }

    @Test
    fun `failed visit is retried and succeeds once signal returns`() = runTest {
        connectivity.online.value = false
        dao.insert(visit("a"))
        engine.syncPending()
        engine.syncPending()
        assertEquals(2, dao.get("a").attempts)

        connectivity.online.value = true
        val report = engine.syncPending()

        assertEquals(SyncReport(synced = 1, failed = 0), report)
        val a = dao.get("a")
        assertEquals(SyncState.SYNCED, a.syncState)
        assertNull(a.lastError)
    }

    @Test
    fun `one failing visit does not block the rest`() = runTest {
        api.failIds += "b"
        listOf("a", "b", "c").forEach { dao.insert(visit(it, createdAt = it.single().code.toLong())) }

        val report = engine.syncPending()

        assertEquals(SyncReport(synced = 2, failed = 1), report)
        assertEquals(SyncState.SYNCED, dao.get("a").syncState)
        assertEquals(SyncState.FAILED, dao.get("b").syncState)
        assertEquals(SyncState.SYNCED, dao.get("c").syncState)
    }

    @Test
    fun `already synced visits are never sent again`() = runTest {
        dao.insert(visit("a"))
        engine.syncPending()
        engine.syncPending()

        assertEquals(listOf("a"), api.submitted)
    }

    @Test
    fun `a retry re-sends the same id so the server cannot end up with duplicates`() = runTest {
        val server = FakeVisitApi(connectivity, latencyMs = 0)
        // The server stores the visit, but the response is lost: the client sees a failure.
        val lostResponse = object : VisitApi {
            var calls = 0
            override suspend fun submit(visit: Visit) {
                server.submit(visit)
                if (calls++ == 0) throw IOException("connection reset")
            }
        }
        val engine = SyncEngine(dao, lostResponse)
        dao.insert(visit("a"))

        engine.syncPending()
        assertEquals(SyncState.FAILED, dao.get("a").syncState)
        engine.syncPending()

        assertEquals(SyncState.SYNCED, dao.get("a").syncState)
        assertEquals(1, server.receivedCount)
    }

    @Test
    fun `overlapping sync requests do not double-send`() = runTest {
        val slow = RecordingApi(FakeVisitApi(connectivity, latencyMs = 100))
        val engine = SyncEngine(dao, slow)
        dao.insert(visit("a"))

        val first = async { engine.syncPending() }
        val second = async { engine.syncPending() }
        advanceUntilIdle()

        assertEquals(1, first.await().synced + second.await().synced)
        assertEquals(listOf("a"), slow.submitted)
    }

    @Test
    fun `fake server dedupes by id`() = runTest {
        val server = FakeVisitApi(connectivity, latencyMs = 0)
        server.submit(visit("a"))
        server.submit(visit("a"))
        assertEquals(1, server.receivedCount)
    }

    private fun visit(id: String, createdAt: Long = 0L) = Visit(
        id = id,
        shopName = "Shop $id",
        outcome = Outcome.SALE,
        note = "",
        photoPath = null,
        createdAt = createdAt,
    )
}

/** Wraps an API, recording what was submitted and optionally failing specific ids. */
private class RecordingApi(private val delegate: VisitApi) : VisitApi {
    val submitted = mutableListOf<String>()
    val failIds = mutableSetOf<String>()

    override suspend fun submit(visit: Visit) {
        if (visit.id in failIds) throw IOException("boom")
        delegate.submit(visit)
        submitted += visit.id
    }
}

private class InMemoryDao : VisitDao {
    private val rows = MutableStateFlow<Map<String, Visit>>(emptyMap())

    fun get(id: String): Visit = rows.value.getValue(id)

    override suspend fun insert(visit: Visit) {
        rows.value = rows.value + (visit.id to visit)
    }

    override fun observeSince(since: Long): Flow<List<Visit>> =
        rows.map { it.values.filter { v -> v.createdAt >= since }.sortedByDescending { v -> v.createdAt } }

    override suspend fun unsynced(): List<Visit> =
        rows.value.values.filter { it.syncState != SyncState.SYNCED }.sortedBy { it.createdAt }

    override suspend fun markSynced(id: String, at: Long) {
        rows.value = rows.value + (id to get(id).copy(syncState = SyncState.SYNCED, syncedAt = at, lastError = null))
    }

    override suspend fun markFailed(id: String, error: String) {
        val v = get(id)
        rows.value = rows.value + (id to v.copy(syncState = SyncState.FAILED, attempts = v.attempts + 1, lastError = error))
    }
}
