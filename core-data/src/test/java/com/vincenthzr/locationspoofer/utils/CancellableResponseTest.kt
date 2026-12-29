package com.vincenthzr.locationspoofer.utils

import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*
import okhttp3.Call
import org.junit.Assert.*
import org.junit.Test

class CancellableResponseTest {
    @Test fun cancellingPreparationCancelsInFlightRequestWithoutANetwork() = runBlocking {
        val dispatched = AtomicBoolean()
        val cancelled = AtomicBoolean()
        val call = Proxy.newProxyInstance(Call::class.java.classLoader, arrayOf(Call::class.java)) { _, method, _ ->
            when (method.name) {
                "enqueue" -> dispatched.set(true)
                "cancel" -> cancelled.set(true)
                else -> error(method.name)
            }
        } as Call
        val job = launch(start = CoroutineStart.UNDISPATCHED) { call.readSuccessfulBody(); fail() }
        assertTrue(dispatched.get())
        job.cancelAndJoin()
        assertTrue(cancelled.get())
    }
}
