package com.vincenthzr.locationspoofer.viewmodel

import com.vincenthzr.locationspoofer.data.model.*
import com.vincenthzr.locationspoofer.mapless.CollectedCoordinateEdit
import com.vincenthzr.locationspoofer.mapless.ManualCoordinateSelection
import com.vincenthzr.locationspoofer.mapless.SearchRequestGate
import com.vincenthzr.locationspoofer.utils.CoordinateUtils
import java.nio.file.Files
import kotlinx.coroutines.*

/** Synthetic JVM tests; Room, Compose, Android lifecycle and actual services are not involved. */
fun main() = runBlocking {
    withTimeout(8_000) {
        val original = CoordinateUtils.wgs84ToGcj02(39.9, 116.4)
        val edit = CollectedCoordinateEdit(original.lat, original.lng, true)
        check(edit.parse(edit.initialLatitude, edit.initialLongitude) == original)
        val next = requireNotNull(ManualCoordinateSelection.parse("31.2", "121.5"))
        check(edit.parse("31.2", "121.5") == CoordinateUtils.LatLng(next.gcjLatitude, next.gcjLongitude))
        check(edit.parse("NaN", "121") == null && edit.parse("91", "0") == null && edit.parse("", "0") == null)
        val mapped = CollectedCoordinateEdit(10.123456789, 20.987654321, false)
        check(mapped.parse(mapped.initialLatitude, mapped.initialLongitude) == CoordinateUtils.LatLng(10.123456789, 20.987654321))
        check(mapped.parse("Infinity", "0") == null)

        val gate = SearchRequestGate()
        val old = gate.start(); val newer = gate.start()
        check(!gate.accepts(old) && gate.accepts(newer))
        gate.invalidate() // input changed / back / tab exit
        check(!gate.accepts(newer))
        val refreshed = gate.start()
        check(gate.accepts(refreshed) && !gate.accepts(newer))
        gate.invalidate(); check(!gate.accepts(refreshed))

        val selected = AppState(pinnedCollectedLocationId = 7, latitudeInput = "1", longitudeInput = "2", mapConfirmedPoint = 1.0 to 2.0)
        check(selected.canRefreshEditedRecord(selected.copy(), 7))
        check(!selected.canRefreshEditedRecord(selected.copy(latitudeInput = "3"), 7))
        check(!selected.canRefreshEditedRecord(selected.copy(mapConfirmedPoint = 1.0 to 2.0), 7))
        check(!selected.canRefreshEditedRecord(selected.copy(isContinuousScanning = true), 7))
        check(!selected.canRefreshEditedRecord(selected.copy(pinnedCollectedLocationId = 8), 7))
        check(!selected.canRefreshEditedRecord(selected, 8))

        val favorites = MainViewModel()
        favorites.settingsRepository.addSavedLocation(SavedLocation("linked", 1.0, 2.0, wifiJson = "synthetic-wifi", sourceLocationId = 7))
        favorites.settingsRepository.addSavedLocation(SavedLocation("legacy", 1.0, 2.0))
        favorites.syncFavoriteCoordinateIfExists(7, 3.0, 4.0)
        val updatedFavorites = favorites.settingsRepository.getSavedLocations()
        check(favorites.settingsRepository.listWrites == 1 && updatedFavorites.size == 2)
        check(updatedFavorites[0].lat == 3.0 && updatedFavorites[0].wifiJson == "synthetic-wifi")
        check(updatedFavorites[1].lat == 1.0 && updatedFavorites[1].sourceLocationId == null)
        favorites.syncFavoriteCoordinateIfExists(7, 3.0, 4.0)
        check(favorites.settingsRepository.listWrites == 1)

        suspend fun metadata(rows: Int, fail: Boolean): Boolean {
            val owner = ManageDataViewModel()
            owner.environmentDao.rows = rows; owner.environmentDao.fail = fail
            val done = CompletableDeferred<Boolean>()
            owner.updateManageDataMetadata(7, 1.0, 2.0, "new", "remark", "chosen-wifi", null, "chosen-cell",
                true, false, true, 3.0, 4.0, "old", "remark", "old-wifi", "old-bluetooth", null) { result ->
                if (result) check(owner.environmentDao.committed)
                done.complete(result)
            }
            owner.environmentDao.started.await()
            check(owner.environmentDao.selectionArguments == listOf("chosen-wifi", null, "chosen-cell",
                true, false, true, "old-wifi", "old-bluetooth", null))
            check(!done.isCompleted)
            owner.environmentDao.gate.complete(Unit)
            return done.await()
        }
        check(metadata(1, false))
        check(!metadata(0, false))
        check(!metadata(1, true))

        val probe = RouteSaveSession()
        probe.open(listOf(RoutePoint(0.0, 0.0)))
        val probeRequest = requireNotNull(probe.state.value).request
        probe.updateName(probeRequest, "rendered")
        val displayedStatus = probeRequest.state.value
        probe.updateName(probeRequest, "")
        var staleWrites = 0
        probe.submit(probeRequest, displayedStatus) { _, _ -> staleWrites++ }
        check(staleWrites == 0 && probeRequest.state.value == RouteSaveStatus.EDITING)
        probe.updateName(probeRequest, "cancelled")
        check(probe.close(probeRequest))
        probe.open(listOf(RoutePoint(0.0, 0.01)))
        probe.submit(probeRequest, displayedStatus) { _, _ -> staleWrites++ }
        check(staleWrites == 0)

        val session = RouteSaveSession()
        val syntheticDraftPoints = mutableListOf(RoutePoint(0.0, 0.0), RoutePoint(0.0, 0.01))
        session.open(syntheticDraftPoints)
        val retainedRequest = requireNotNull(session.state.value).request
        syntheticDraftPoints.clear()
        session.updateName(retainedRequest, "synthetic draft")
        val insertionStarted = CompletableDeferred<Unit>()
        val retainedJob = launch(start = CoroutineStart.UNDISPATCHED) {
            session.submit(retainedRequest, RouteSaveStatus.EDITING) { _, _ -> insertionStarted.complete(Unit); awaitCancellation() }
        }
        insertionStarted.await()
        // A new UI observer / repeated open must keep the same in-flight request.
        session.open(listOf(RoutePoint(0.0, 0.02)))
        val reattached = requireNotNull(session.state.value)
        check(reattached.request === retainedRequest && reattached.name == "synthetic draft")
        check(reattached.request.points == listOf(RoutePoint(0.0, 0.0), RoutePoint(0.0, 0.01)))
        check(!session.close(retainedRequest))
        session.updateName(retainedRequest, "must not change while saving")
        check(session.state.value?.name == "synthetic draft")
        retainedJob.cancelAndJoin()
        check(retainedRequest.state.value == RouteSaveStatus.UNCERTAIN)
        check(session.state.value?.request === retainedRequest)
        session.checkSaved(retainedRequest)
        check(session.state.value?.checkingName == "synthetic draft" && !session.close(retainedRequest))
        session.returnToDraft(retainedRequest)
        check(session.state.value == reattached && retainedRequest.state.value == RouteSaveStatus.UNCERTAIN)
        var duplicateWrites = 0
        retainedRequest.submit("synthetic draft") { _, _ -> duplicateWrites++ }
        check(duplicateWrites == 0 && session.close(retainedRequest))
        session.open(listOf(RoutePoint(0.0, 0.03)))
        val nextRequest = requireNotNull(session.state.value).request
        check(nextRequest !== retainedRequest && !session.close(retainedRequest))
        session.updateName(retainedRequest, "stale callback")
        check(session.state.value?.name == "")
        nextRequest.submit("completed") { _, _ -> }
        check(nextRequest.state.value == RouteSaveStatus.SAVED && session.close(nextRequest))
        check(session.state.value == null)
        session.open(listOf(RoutePoint(0.0, 0.04)))
        val failedRequest = requireNotNull(session.state.value).request
        session.updateName(failedRequest, "inspect before retry")
        session.submit(failedRequest, RouteSaveStatus.EDITING) { _, _ -> throw IllegalStateException("synthetic failure") }
        session.open(listOf(RoutePoint(0.0, 0.05)))
        check(session.state.value?.request === failedRequest && failedRequest.state.value == RouteSaveStatus.FAILED)
        check(session.state.value?.name == "inspect before retry")
        // A delayed Done from the first attempt is not a deliberate retry.
        session.submit(failedRequest, RouteSaveStatus.EDITING) { _, _ -> staleWrites++ }
        check(staleWrites == 0)
        session.updateName(failedRequest, "revised")
        session.checkSaved(failedRequest)
        val checking = requireNotNull(session.state.value)
        check(checking.checkingName == "inspect before retry" && checking.name == "revised")
        session.updateName(failedRequest, "late edit")
        session.submit(failedRequest, RouteSaveStatus.FAILED) { _, _ -> staleWrites++ }
        session.returnToDraft(retainedRequest) // dismissal from another request
        check(staleWrites == 0 && !session.close(failedRequest) && session.state.value === checking)
        session.returnToDraft(failedRequest)
        check(session.state.value == checking.copy(checkingName = null))
        check(failedRequest.state.value == RouteSaveStatus.FAILED)
        session.submit(failedRequest, RouteSaveStatus.FAILED) { _, _ -> error("retry failed") }
        session.checkSaved(failedRequest)
        check(session.state.value?.checkingName == "revised")
        session.returnToDraft(failedRequest)
        session.submit(failedRequest, RouteSaveStatus.FAILED) { name, saved ->
            check(name == "revised" && saved == listOf(RoutePoint(0.0, 0.04)))
        }
        check(failedRequest.state.value == RouteSaveStatus.SAVED && session.close(failedRequest))

        val path = Files.createTempFile("mapless-route-synthetic-", ".json")
        try {
            val points = mutableListOf(RoutePoint(1.0, 2.0), RoutePoint(3.0, 4.0, 5.0))
            val request = RouteSave(points)
            points.clear() // save owns its original draft
            request.submit("synthetic") { _, saved -> Files.writeString(path, SavedRouteJson.encode(saved)) }
            check(request.state.value == RouteSaveStatus.SAVED)
            check(SavedRouteJson.decode(Files.readString(path)) == listOf(RoutePoint(1.0, 2.0), RoutePoint(3.0, 4.0, 5.0)))
            check(SavedRouteJson.decode("[{\"lat\":1,\"lng\":2}]") == listOf(RoutePoint(1.0, 2.0)))
            val pending = RouteSave(listOf(RoutePoint(7.0, 8.0)))
            val started = CompletableDeferred<Unit>()
            val job = launch(start = CoroutineStart.UNDISPATCHED) {
                pending.submit("not committed") { _, _ -> started.complete(Unit); awaitCancellation() }
            }
            started.await()
            var overlappingWrite = false
            pending.submit("duplicate") { _, _ -> overlappingWrite = true }
            check(!overlappingWrite && pending.state.value == RouteSaveStatus.SAVING)
            job.cancelAndJoin()
            // Once the insertion callback has started, cancellation alone cannot
            // tell whether storage committed before the exception reached us.
            check(pending.state.value == RouteSaveStatus.UNCERTAIN)
            check(!pending.state.value.editable && pending.state.value.dismissible)
            check(RouteSaveStatus.EDITING.editable && RouteSaveStatus.FAILED.editable)
            check(!RouteSaveStatus.SAVING.dismissible && !RouteSaveStatus.SAVED.dismissible)
            pending.submit("must not duplicate") { _, _ -> overlappingWrite = true }
            check(!overlappingWrite)
            check(SavedRouteJson.decode(Files.readString(path)).size == 2)

            val uncertain = RouteSave(listOf(RoutePoint(8.0, 9.0)))
            var uncertainWrites = 0
            val cancelledAfterCommit = runCatching {
                uncertain.submit("uncertain") { _, draft ->
                    Files.writeString(path, SavedRouteJson.encode(draft))
                    uncertainWrites++
                    throw CancellationException("synthetic return handoff")
                }
            }.exceptionOrNull()
            check(cancelledAfterCommit is CancellationException)
            check(SavedRouteJson.decode(Files.readString(path)) == listOf(RoutePoint(8.0, 9.0)))
            check(uncertain.state.value == RouteSaveStatus.UNCERTAIN)
            uncertain.submit("must not duplicate") { _, _ -> uncertainWrites++ }
            check(uncertainWrites == 1)

            val beforeStart = RouteSave(listOf(RoutePoint(6.0, 7.0)))
            var beforeStartWrites = 0
            val alreadyCancelled = launch(start = CoroutineStart.UNDISPATCHED) {
                currentCoroutineContext().cancel()
                beforeStart.submit("pre-cancelled") { _, _ -> beforeStartWrites++ }
            }
            alreadyCancelled.join()
            check(beforeStartWrites == 0 && beforeStart.state.value == RouteSaveStatus.EDITING)

            val retry = RouteSave(listOf(RoutePoint(5.0, 6.0)))
            retry.submit("failed") { _, _ -> throw IllegalStateException("synthetic failure") }
            check(retry.state.value == RouteSaveStatus.FAILED)
            retry.submit("retry") { _, _ -> }
            check(retry.state.value == RouteSaveStatus.SAVED)

            val failedAfterWrite = RouteSave(listOf(RoutePoint(8.5, 9.5)))
            failedAfterWrite.submit("possible commit") { _, draft ->
                Files.writeString(path, SavedRouteJson.encode(draft))
                throw IllegalStateException("synthetic post-write error")
            }
            check(failedAfterWrite.state.value == RouteSaveStatus.FAILED)
            check(failedAfterWrite.state.value.editable && failedAfterWrite.state.value.dismissible)
            check(SavedRouteJson.decode(Files.readString(path)) == listOf(RoutePoint(8.5, 9.5)))

            // An insert which returned normally has committed, even if its coroutine
            // was cancelled immediately after that write. Avoid reporting an editable
            // draft that would permit a duplicate insert.
            val completed = RouteSave(listOf(RoutePoint(9.0, 10.0)))
            var writes = 0
            val cancelledAfterWrite = launch(start = CoroutineStart.UNDISPATCHED) {
                completed.submit("committed") { _, draft ->
                    Files.writeString(path, SavedRouteJson.encode(draft))
                    writes++
                    currentCoroutineContext().cancel()
                }
            }
            cancelledAfterWrite.join()
            check(cancelledAfterWrite.isCancelled && writes == 1)
            check(SavedRouteJson.decode(Files.readString(path)) == listOf(RoutePoint(9.0, 10.0)))
            check(completed.state.value == RouteSaveStatus.SAVED)
            completed.submit("duplicate") { _, _ -> writes++ }
            check(writes == 1)
        } finally { Files.deleteIfExists(path) }
    }
    println("PASS: synthetic coordinate edit, search generation/exit, metadata commit ordering and route JSON save/reopen/cancel")
}
