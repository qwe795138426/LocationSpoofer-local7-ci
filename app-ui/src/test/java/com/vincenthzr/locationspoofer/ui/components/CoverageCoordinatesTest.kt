package com.vincenthzr.locationspoofer.ui.components

import com.vincenthzr.locationspoofer.data.db.CompleteLocation
import com.vincenthzr.locationspoofer.data.db.LocationRecord
import com.vincenthzr.locationspoofer.data.db.LocationConnectedWifi
import org.junit.Assert.*
import org.junit.Test

class CoverageCoordinatesTest {
    private val original = listOf(
        CompleteLocation(LocationRecord(id = 1, lat = 1.0, lng = 2.0, timestamp = 0)),
        CompleteLocation(LocationRecord(id = 2, lat = 3.0, lng = 4.0, timestamp = 0))
    )

    @Test fun unrelatedMetadataKeepsBackgroundKey() {
        val changed = original.map {
            it.copy(location = it.location.copy(remark = "changed", timestamp = 42),
                connectedWifi = LocationConnectedWifi(bssid = "synthetic"))
        }
        assertEquals(coverageCoordinates(original), coverageCoordinates(changed))
    }

    @Test fun geometryOrderAdditionAndDeletionInvalidateBackground() {
        val key = coverageCoordinates(original)
        assertNotEquals(key, coverageCoordinates(original.reversed()))
        assertNotEquals(key, coverageCoordinates(original.drop(1)))
        assertNotEquals(key, coverageCoordinates(original + original.first()))
        assertNotEquals(key, coverageCoordinates(original.mapIndexed { i, v ->
            if (i == 0) v.copy(location = v.location.copy(lat = 10.0)) else v
        }))
        assertEquals(emptyList<Pair<Double, Double>>(), coverageCoordinates(emptyList()))
    }
}
