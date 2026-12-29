package com.vincenthzr.locationspoofer.viewmodel

import kotlinx.coroutines.CompletableDeferred

/** Synthetic records only, with a controllable suspended read for race tests. */
data class FakeLocation(val lat: Double, val lng: Double, val remark: String = "", val placeName: String = "")
data class FakeCompleteLocation(val location: FakeLocation)
class FakeEnvironmentDao {
    val records = mutableMapOf<Long, FakeCompleteLocation>()
    val gates = mutableMapOf<Long, CompletableDeferred<Unit>>()
    val started = mutableMapOf<Long, CompletableDeferred<Unit>>()
    val failures = mutableSetOf<Long>()
    suspend fun getCompleteLocationById(id: Long): FakeCompleteLocation? {
        started[id]?.complete(Unit)
        gates[id]?.await()
        if (id in failures) error("synthetic storage failure")
        return records[id]
    }
}
