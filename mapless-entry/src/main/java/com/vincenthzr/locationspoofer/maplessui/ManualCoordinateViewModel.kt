package com.vincenthzr.locationspoofer.maplessui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.vincenthzr.locationspoofer.mapless.ManualCoordinateSelection

class ManualCoordinateViewModel : ViewModel() {
    var latitude by mutableStateOf("")
        private set
    var longitude by mutableStateOf("")
        private set
    var error by mutableStateOf<Error?>(null)
        private set

    enum class Error { INVALID, BUSY }

    fun editLatitude(value: String) { latitude = value; error = null }
    fun editLongitude(value: String) { longitude = value; error = null }

    /** Validation and selection only. The receiver decides if it can accept the coordinate. */
    fun applyTo(receiver: (ManualCoordinateSelection) -> Boolean): Boolean {
        val selection = ManualCoordinateSelection.parse(latitude, longitude)
        if (selection == null) { error = Error.INVALID; return false }
        if (!receiver(selection)) { error = Error.BUSY; return false }
        error = null
        return true
    }
}
