package com.vincenthzr.locationspoofer.utils

import java.io.IOException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response

/** Covers body reads as well as connection setup. No Response escapes the callback. */
internal suspend fun Call.readSuccessfulBody(): String? = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            continuation.resumeWith(Result.failure(e))
        }

        override fun onResponse(call: Call, response: Response) {
            val result = try {
                Result.success(response.use { if (it.isSuccessful) it.body?.string() else null })
            } catch (e: Exception) {
                Result.failure(e)
            }
            continuation.resumeWith(result)
        }
    })
}
