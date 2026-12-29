package caller

import com.vincenthzr.locationspoofer.data.db.ImportResult

import android.net.Uri
import com.vincenthzr.locationspoofer.data.model.ImportExportSelection
import com.vincenthzr.locationspoofer.data.model.SavedLocation
import org.junit.Assert.*
import org.junit.Test

class CallerTest : ImportTest() {
    private val valid = """{
        "savedRoutes":[{"id":9,"name":"one"},{"id":10,"name":"two"}],
        "savedLocations":[{"name":"original","lat":1,"lng":2},
                          {"name":"new","lat":3,"lng":4},{"name":"new","lat":3,"lng":4}],
        "appCoordinateSystems":{"existing":"B"},"apiKeys":{"amapApiKey":"synthetic"}
    }"""
    private val multiTable = valid.replaceFirst("{", """{"collectionRoutes":[{"route":{"id":5,"name":"batch"}}],""")

    @Test fun mixedInvalidKeepsValidRows() {
        val current = valid.replace("\"lng\":4", "\"lng\":181")
        val legacy = """[{"name":"A","lat":0,"lng":1},{"name":"B","lat":-91,"lng":2}]"""
        start(current)
        assertEquals(ImportResult.PARTIAL, output.single())
        assertEquals(listOf("original", "one", "two"), vm.routes)
        assertEquals(vm.before, vm.favorites)
        output.clear()
        start(legacy)
        assertEquals(ImportResult.PARTIAL, output.single())
        assertEquals("A", vm.favorites.last().name)
    }

    private fun assertDamagedLocalDataPreserved(key: String, raw: String) {
        vm.prefs.memory[key] = raw
        vm.prefs.disk[key] = raw
        val before = vm.prefs.disk.toMap()
        start(multiTable)
        assertTrue("local data overwritten", before[key] == vm.prefs.disk[key] && before[key] == vm.prefs.memory[key])
        assertEquals(1, vm.sql.batches)
        assertEquals(ImportResult.PARTIAL, output.single())
    }

    @Test fun damagedFavoriteAfterValidPrefixBlocksImport() {
        assertDamagedLocalDataPreserved("saved_locations", """[{"name":"A","lat":1,"lng":2},null]""")
    }

    @Test fun missingLocalCoordinateIsNotSilentlyReplacedWithZero() {
        assertDamagedLocalDataPreserved("saved_locations", """[{"name":"B","lat":1}]""")
    }

    @Test fun outOfRangeLocalFavoriteBlocksImport() {
        assertDamagedLocalDataPreserved("saved_locations", """[{"name":"B","lat":1,"lng":181}]""")
    }

    @Test fun truncatedLocalMapBlocksImport() {
        assertDamagedLocalDataPreserved("app_coordinate_systems", """{"existing":"A","kept":""")
    }

    @Test fun favoritesOnlyDoesNotReadUnrelatedMap() {
        vm.prefs.onRead = { if (it == "app_coordinate_systems") error("unexpected read") }
        start("""[{"name":"new","lat":3,"lng":4}]""")
        assertEquals(ImportResult.SUCCESS, output.single())
        assertEquals(vm.before + SavedLocation("new", 3.0, 4.0), vm.favorites)
    }

    @Test fun editDuringDatabaseWriteIsNotLost() {
        val changed = """[{"name":"concurrent","lat":5,"lng":6}]"""
        vm.sql.committed = {
            vm.prefs.memory["saved_locations"] = changed
            vm.prefs.disk["saved_locations"] = changed
        }
        start(valid)
        assertEquals(ImportResult.SUCCESS, output.single())
        assertEquals("concurrent", vm.favorites.first().name)
    }

    @Test fun damageDuringDatabaseWriteIsNotOverwritten() {
        vm.sql.committed = {
            vm.prefs.memory["app_coordinate_systems"] = "{"
            vm.prefs.disk["app_coordinate_systems"] = "{"
        }
        start(valid)
        assertEquals(ImportResult.PARTIAL, output.single())
        assertEquals(1, vm.writes)
        assertEquals(listOf("original", "one", "two"), vm.routes)
        assertTrue(vm.prefs.disk["app_coordinate_systems"] == "{")
    }

    @Test fun failurePreservesRouteSnapshot() {
        vm.sql.failSecond()
        start(valid)
        assertEquals(ImportResult.FAILURE, output.single())
        assertEquals(2, vm.routeAttempts)
        assertEquals(listOf("original"), vm.routes)
    }

    @Test fun failurePreservesPreferences() {
        vm.sql.failSecond()
        start(valid)
        assertEquals(ImportResult.FAILURE, output.single())
        assertEquals(2, vm.routeAttempts)
        assertEquals(vm.before, vm.favorites)
        assertEquals(mapOf("existing" to "A", "kept" to "C"), vm.coords)
        assertEquals(0, vm.keyWrites)
    }

    @Test fun normalImportMergesAndSkipsKeys() {
        start(valid)
        assertEquals(ImportResult.SUCCESS, output.single())
        assertEquals(vm.before + SavedLocation("new", 3.0, 4.0), vm.favorites)
        assertEquals(listOf("original", "one", "two"), vm.routes)
        assertEquals(mapOf("existing" to "B", "kept" to "C"), vm.coords)
        assertEquals(0, vm.keyWrites)
        assertEquals(vm.favorites, vm._uiState.value.savedLocations)
    }

    @Test fun lateErrorRollsBackBothTables() {
        vm.sql.failSecond()
        start(multiTable)
        assertEquals(ImportResult.FAILURE, output.single())
        assertEquals(2, vm.routeAttempts)
        assertEquals(listOf("seed"), vm.sql.collections())
        assertEquals(listOf("original"), vm.routes)
        assertEquals(0, vm.writes)
    }

    @Test fun successAppendsToBothTables() {
        start(multiTable)
        assertEquals(ImportResult.SUCCESS, output.single())
        assertEquals(listOf("seed", "batch"), vm.sql.collections())
        assertEquals(listOf("original", "one", "two"), vm.routes)
    }

    @Test fun selectiveImportOnlyFavorites() {
        val selection = ImportExportSelection(
            locations = false, savedRoutes = false, appCoordinateSystems = false, settings = false
        )
        vm.parseImportPackage(Uri(multiTable)) { pkg ->
            assertEquals(0, vm.writes)
            vm.applyImportPackage(pkg!!, selection) { output.add(it) }
        }
        assertEquals(ImportResult.SUCCESS, output.single())
        assertEquals(1, vm.writes)
        assertEquals(0, vm.sql.batches)
        assertEquals(0, vm.routeAttempts + vm.keyWrites)
        assertEquals(vm.before + SavedLocation("new", 3.0, 4.0), vm.favorites)
    }
}
