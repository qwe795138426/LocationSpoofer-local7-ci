package com.vincenthzr.locationspoofer.mapless

import java.util.concurrent.atomic.AtomicLong

/** A new query, cancellation, or screen exit invalidates every earlier result. */
class SearchRequestGate {
    private val generation = AtomicLong()
    fun start(): Long = generation.incrementAndGet()
    fun invalidate() { generation.incrementAndGet() }
    fun accepts(token: Long): Boolean = generation.get() == token
}
