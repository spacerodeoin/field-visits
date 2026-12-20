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

/**
 * The server understood the visit and refused it (HTTP 4xx other than 408/429): retrying the same
 * payload can never succeed. Anything else thrown from [VisitApi.submit] (IOException, timeouts,
 * 5xx, 408, 429) is treated as transient and retried.
 */
class PermanentSyncException(message: String) : Exception(message)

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
        // Stand-in for server-side validation (a real server would answer 422).
        if (visit.shopName.length > MAX_SHOP_NAME) {
            throw PermanentSyncException("Shop name longer than $MAX_SHOP_NAME characters")
        }
        received.putIfAbsent(visit.id, visit)
    }

    companion object {
        const val MAX_SHOP_NAME = 60
    }
}
