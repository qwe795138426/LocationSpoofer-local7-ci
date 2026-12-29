package com.vincenthzr.locationspoofer.data.model

import com.vincenthzr.locationspoofer.data.repository.ServiceSnapshot

/** Local destruction is evidence of service loss, not evidence that remote configuration stopped. */
internal fun AppState.serviceExited(snapshot: ServiceSnapshot): AppState {
    if (snapshot.generation == 0L || snapshot.alive || isInitializing || !isSpoofingActive ||
        fixedAction != FixedAction.IDLE || routePlanStage == RoutePlanStage.STARTING) return this
    return copy(isSpoofingActive = false, fixedAction = FixedAction.UNCONFIRMED)
}
