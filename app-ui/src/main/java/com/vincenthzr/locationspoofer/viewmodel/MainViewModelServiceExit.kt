package com.vincenthzr.locationspoofer.viewmodel

import androidx.lifecycle.viewModelScope
import com.vincenthzr.locationspoofer.data.model.serviceExited
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Keep a retryable stop entry when a previously active local service is destroyed. */
internal fun MainViewModel.observeLocalServiceExit() {
    viewModelScope.launch {
        combine(locationRepository.serviceLifecycle, uiState) { service, state -> service to state }
            .collect { (service, state) ->
                // A replaced instance or newer UI operation must never consume an old observation.
                if (locationRepository.serviceLifecycle.value != service || uiState.value != state) return@collect
                val changed = state.serviceExited(service)
                if (changed === state || !_uiState.compareAndSet(state, changed)) return@collect
                motionController.onStopped()
            }
    }
}
