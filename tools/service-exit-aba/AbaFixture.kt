package com.vincenthzr.locationspoofer.viewmodel

import com.vincenthzr.locationspoofer.data.model.*
import com.vincenthzr.locationspoofer.data.repository.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class FakeRepository(val serviceLifecycle: StateFlow<ServiceSnapshot>)
class FakeMotion { var stops = 0; fun onStopped() { stops++ } }

class MainViewModel(val scope: CoroutineScope, val locationRepository: FakeRepository, initial: AppState) {
    val _uiState = MutableStateFlow(initial)
    var injectAbaOnRead = false
    var injected = false
    val uiState: StateFlow<AppState> = object : StateFlow<AppState> by _uiState {
        override val value: AppState get() {
            if (injectAbaOnRead) {
                injectAbaOnRead = false
                val a = _uiState.value
                _uiState.value = a.copy(latitudeInput = a.latitudeInput + "1") // B
                val again = a.copy() // A': equals A, distinct reference
                _uiState.value = again
                check(_uiState.value == a && _uiState.value !== a)
                injected = true
            }
            return _uiState.value
        }
    }
    val motionController = FakeMotion()
}

fun main() = runBlocking {
    val lifetime = ServiceLifetime()
    val id = lifetime.created()
    val active = AppState(isInitializing = false, isSpoofingActive = true,
        routePlanStage = RoutePlanStage.RUNNING, routePoints = listOf(RoutePoint(1.0, 2.0)))
    val vm = MainViewModel(this, FakeRepository(lifetime.snapshots), active)
    vm.observeLocalServiceExit()
    repeat(10) { yield() }
    vm.injectAbaOnRead = true
    lifetime.destroyed(id)
    repeat(20) { yield() }
    check(vm.injected) { "ABA injection was not reached" }
    val after = vm._uiState.value
    check(!after.isSpoofingActive && after.fixedAction == FixedAction.UNCONFIRMED) {
        "service exit lost after A -> B -> equal A'"
    }
    check(after.canStopFixed && !after.canStartFixed && after.routePoints == active.routePoints)
    check(vm.motionController.stops == 1)
    println("PASS: A -> B -> equal distinct A'; service loss observed, stop available, motion stopped once")
    val next = lifetime.created()
    vm._uiState.value = active
    repeat(10) { yield() }
    lifetime.destroyed(id)
    repeat(10) { yield() }
    check(vm._uiState.value.isSpoofingActive && vm.motionController.stops == 1)
    check(lifetime.snapshots.value == ServiceSnapshot(next, true))
    println("PASS: old generation destruction cannot affect active replacement")
    coroutineContext.cancelChildren()
}
