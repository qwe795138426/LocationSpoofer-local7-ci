package com.vincenthzr.locationspoofer.viewmodel

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** Exercises production asynchronous selection with synthetic DAO and ViewModel owners. */
fun main() = runBlocking {
    withTimeout(5_000) {
        val host = MainViewModel()
        host.environmentDao.records[21] = FakeCompleteLocation(FakeLocation(30.0, 100.0, remark = "synthetic"))
        val accepted = CompletableDeferred<Boolean>()
        host.selectCollectedLocation(21) { accepted.complete(it) }
        check(accepted.await())
        val picked = host._uiState.value
        check(picked.latitudeInput == "30.0" && picked.longitudeInput == "100.0")
        check(picked.pinnedCollectedLocationId == 21L && picked.pinnedLocationName == "synthetic")
        check(picked.selectedCollectionRouteId == null && host.calls == 1)
        check(picked.collectedWifiJson == "[]" && picked.collectedCellJson == "[]" && picked.collectedBluetoothJson == "[]")
        val samePoint = CompletableDeferred<Boolean>()
        host.selectCollectedLocation(21) { samePoint.complete(it) }
        check(samePoint.await() && host.capabilityRefreshes == 1)

        val busyHost = MainViewModel()
        val busy = busyHost._uiState.value.copy(isContinuousScanning = true)
        busyHost._uiState.value = busy
        var busyResult: Boolean? = null
        busyHost.selectCollectedLocation(21) { busyResult = it }
        check(busyResult == false && busyHost._uiState.value === busy && busyHost.calls == 0)

        val failedHost = MainViewModel()
        failedHost.environmentDao.failures.add(99)
        val failed = CompletableDeferred<Boolean>()
        failedHost.selectCollectedLocation(99) { failed.complete(it) }
        check(!failed.await() && failedHost.calls == 0)
        val missing = CompletableDeferred<Boolean>()
        failedHost.selectCollectedLocation(98) { missing.complete(it) }
        check(!missing.await() && failedHost.calls == 0)

        val staleHost = MainViewModel()
        val started = CompletableDeferred<Unit>(); val gate = CompletableDeferred<Unit>()
        staleHost.environmentDao.records[22] = FakeCompleteLocation(FakeLocation(31.0, 101.0))
        staleHost.environmentDao.started[22] = started; staleHost.environmentDao.gates[22] = gate
        val staleResult = CompletableDeferred<Boolean>()
        staleHost.selectCollectedLocation(22) { staleResult.complete(it) }
        started.await()
        staleHost._uiState.value = staleHost._uiState.value.copy(latitudeInput = "77")
        gate.complete(Unit)
        check(!staleResult.await() && staleHost._uiState.value.latitudeInput == "77" && staleHost.calls == 0)

        val replacedHost = MainViewModel()
        val started2 = CompletableDeferred<Unit>(); val gate2 = CompletableDeferred<Unit>()
        replacedHost.environmentDao.records[23] = FakeCompleteLocation(FakeLocation(32.0, 102.0))
        replacedHost.environmentDao.started[23] = started2; replacedHost.environmentDao.gates[23] = gate2
        var obsoleteCallback = false
        replacedHost.selectCollectedLocation(23) { obsoleteCallback = true }
        started2.await()
        val pending = requireNotNull(replacedHost.collectedSelectionJob)
        check(replacedHost.confirmMapPoint(10.0, 20.0))
        gate2.complete(Unit); pending.join()
        check(!obsoleteCallback && replacedHost._uiState.value.latitudeInput == "10.0")

        val activeHost = MainViewModel()
        activeHost._uiState.value = activeHost._uiState.value.copy(isSpoofingActive = true)
        activeHost.environmentDao.records[24] = FakeCompleteLocation(FakeLocation(33.0, 103.0))
        val activeResult = CompletableDeferred<Boolean>()
        activeHost.selectCollectedLocation(24) { activeResult.complete(it) }
        check(activeResult.await() && activeHost.liveUpdates == 1 && activeHost._uiState.value.mapUndo == null)
    }
    println("PASS: actual collected-point lookup, busy/stale guards, supersession and active-session delegation (fixture owner/DAO)")
}
