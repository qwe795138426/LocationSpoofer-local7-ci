package caller

import com.vincenthzr.locationspoofer.data.db.ImportResult

import com.vincenthzr.locationspoofer.data.db.readBackupPackage
import com.vincenthzr.locationspoofer.data.model.ImportExportSelection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import org.junit.Assert.*
import org.junit.Test

class BoundaryTest : ImportTest() {
    private val text = """{
        "savedRoutes":[{"name":"a"},{"name":"b"}],
        "savedLocations":[{"name":"B","lat":3,"lng":4}],
        "appCoordinateSystems":{"extra":"X"},
        "settings":{"mapType":"NORMAL","satelliteCount":"20","altitudeVariationM":12,"mockWifi":false},
        "apiKeys":{"amapApiKey":"synthetic"}
    }"""

    @Test fun databaseThrowsCancellation() {
        vm.sql.inserted = { throw CancellationException("synthetic") }
        start(text)
        assertEquals(1, vm.routeAttempts)
        assertEquals(listOf("original"), vm.routes)
        assertEquals(0, vm.writes)
        assertTrue(output.isEmpty())
    }

    @Test fun jobCancelledDuringLastInsert() {
        vm.sql.inserted = { if (vm.routeAttempts == 2) vm.viewModelScope.cancel() }
        start(text)
        assertEquals(2, vm.routeAttempts)
        assertEquals(listOf("original"), vm.routes)
        assertEquals(0, vm.writes)
        assertTrue(output.isEmpty())
    }

    @Test fun jobCancelledJustAfterDatabaseCommit() {
        vm.sql.committed = { vm.viewModelScope.cancel() }
        start(text)
        assertEquals(3, vm.routes.size)
        assertEquals(0, vm.writes)
        assertTrue(output.isEmpty())
    }

    @Test fun jobCancelledWhileStagingPreferences() {
        vm.prefs.onPut = { vm.viewModelScope.cancel() }
        start(text)
        assertEquals(0, vm.writes)
        assertTrue(output.isEmpty())
    }

    @Test fun diskFailureDoesNotReportSuccess() {
        val before = vm.prefs.disk.toMap()
        vm.prefs.persistent = false
        start(text)
        assertEquals(3, vm.routes.size)
        assertEquals(1, vm.prefs.commits)
        assertTrue(before == vm.prefs.disk)
        assertTrue(vm.prefs.memory != vm.prefs.disk)
        assertEquals(ImportResult.PARTIAL, output.single())
    }

    @Test fun synchronousPreferenceErrorIsIncomplete() {
        vm.prefs.throwOnWrite = true
        start(text)
        assertEquals(3, vm.routes.size)
        assertEquals(ImportResult.PARTIAL, output.single())
    }

    @Test fun noSwallowedCancellationDuringRefresh() {
        vm.prefs.onRead = { if (it == "map_type") throw CancellationException("synthetic") }
        start(text)
        assertEquals(1, vm.prefs.commits)
        assertTrue(output.isEmpty())
    }

    @Test fun noEditsForDatabaseOnly() {
        start("""{"savedRoutes":[{"name":"route"}]}""")
        assertEquals(0, vm.writes)
        assertEquals(ImportResult.SUCCESS, output.single())
    }

    @Test fun selectedPreferencesPersistTogether() {
        val pkg = readBackupPackage { text.byteInputStream() }!!
        vm.applyImportPackage(pkg, ImportExportSelection(apiKeys = true)) { output.add(it) }
        assertEquals(ImportResult.SUCCESS, output.single())
        assertEquals(1, vm.keyWrites)
        assertEquals(12, vm.prefs.disk["altitude_variation_m"])
        assertEquals(false, vm.prefs.disk["mock_wifi"])
        assertEquals("20", vm.prefs.disk["satellite_count"])
        assertEquals("NORMAL", vm.prefs.disk["map_type"])
        assertTrue(vm.prefs.disk["amap_api_key"] == "synthetic")
        assertTrue(vm.prefs.disk == vm.prefs.memory)
        assertEquals(1, vm.prefs.commits)
        assertEquals(0, vm.prefs.applies)
    }
}
