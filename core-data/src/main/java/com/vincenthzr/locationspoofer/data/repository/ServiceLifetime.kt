package com.vincenthzr.locationspoofer.data.repository

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull

data class ServiceSnapshot(val generation: Long, val alive: Boolean)

/** In-process service lifecycle only. Lifecycle callbacks are serialized on Android's main thread. */
class ServiceLifetime {
    private val current = MutableStateFlow(ServiceSnapshot(0, false))
    val snapshots: StateFlow<ServiceSnapshot> = current.asStateFlow()

    fun created(): Long {
        val next = ServiceSnapshot(current.value.generation + 1, true)
        current.value = next
        return next.generation
    }

    fun destroyed(generation: Long) {
        current.update { if (it.generation == generation) it.copy(alive = false) else it }
    }

    /** stopService(true) only acknowledges a request. Never start a service to stop it. */
    suspend fun stop(timeoutMs: Long = 4_000, request: () -> Boolean) {
        val before = current.value
        val accepted = request()
        if (!before.alive && !accepted && current.value == before) return
        check(before.alive) { "No matching service instance to confirm stop" }
        val after = withTimeoutOrNull(timeoutMs) {
            current.first { !it.alive || it.generation != before.generation }
        }
        val observed = after ?: current.value
        check(!observed.alive && observed.generation == before.generation && current.value == observed) {
            "Service stop was not confirmed"
        }
    }
}
