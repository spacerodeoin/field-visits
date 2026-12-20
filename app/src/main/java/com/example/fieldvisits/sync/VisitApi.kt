package com.example.fieldvisits.sync

import com.example.fieldvisits.data.Visit
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * The backend contract. [submit] must be idempotent on [Visit.id] and throws on any failure
 * (no signal, timeout, 5xx). Swap [FakeVisitApi] for a Retrofit/Ktor implementation to go live.
 */
interface VisitApi {
    suspend fun submit(visit: Visit)
}

/** Lets the demo UI flip the fake endpoint between "has signal" and "no signal". */
class FakeConnectivity(initiallyOnline: Boolean = true) {
    val online = MutableStateFlow(initiallyOnline)
}

/** In-process stand-in for the server: slow, can be "offline", and dedupes by visit id like a real one should. */
class FakeVisitApi(
    private val connectivity: FakeConnectivity,
    private val latencyMs: Long = 800,
) : VisitApi {
    private val received = ConcurrentHashMap<String, Visit>()

    val receivedCount: Int get() = received.size

    override suspend fun submit(visit: Visit) {
        delay(latencyMs)
        if (!connectivity.online.value) throw IOException("No signal")
        received.putIfAbsent(visit.id, visit)
    }
}
