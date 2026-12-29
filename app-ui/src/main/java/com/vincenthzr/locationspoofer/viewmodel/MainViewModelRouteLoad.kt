package com.vincenthzr.locationspoofer.viewmodel

import com.vincenthzr.locationspoofer.data.model.LoadDecision
import com.vincenthzr.locationspoofer.data.model.RouteLoad
import com.vincenthzr.locationspoofer.data.model.RouteSource
import com.vincenthzr.locationspoofer.data.model.RoutePoint
import com.vincenthzr.locationspoofer.data.model.reverseWaypoints
import kotlinx.coroutines.flow.update

internal fun MainViewModel.reverseRouteDraft(displayed: List<RoutePoint>) {
    _uiState.update { it.reverseWaypoints(displayed) }
}

/** Both initial click and explicit replacement pass through the same live checks. */
internal fun MainViewModel.loadRoute(request: RouteLoad, confirmed: Boolean): LoadDecision {
    val collected = request.source as? RouteSource.Collected
    while (true) {
        val current = _uiState.value
        val record = collected?.let { target ->
            collectionRoutes.value.firstOrNull { it.route.id == target.record.id }?.route
        }
        val decision = request.decision(current, record, confirmed)
        if (decision != LoadDecision.LOAD) return decision
        if (!_uiState.compareAndSet(current, request.loaded(current))) continue
        if (collected != null && !current.isSpoofingActive) {
            pinnedLocationRecordId = null
            evaluateMockCapabilities()
        }
        return LoadDecision.LOAD
    }
}
