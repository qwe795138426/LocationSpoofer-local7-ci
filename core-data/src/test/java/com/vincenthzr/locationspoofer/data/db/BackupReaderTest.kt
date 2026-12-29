package com.vincenthzr.locationspoofer.data.db

import org.junit.Assert.*
import org.junit.Test

class BackupReaderTest {
    @Test fun currentBackupOpensOnce() {
        var opens = 0
        val data = """ {"version":2,"savedLocations":[{"name":"家","lat":1.0,"lng":2.0}]}"""
        val pkg = readBackupPackage { opens++; data.byteInputStream() }
        assertEquals("家", pkg!!.savedLocations.single().name)
        assertEquals(1, opens)
    }

    @Test fun recognizesLegacyFavorites() {
        val pkg = readBackupPackage { """[{"name":"旧收藏","lat":12.0,"lng":13.0}]""".byteInputStream() }
        assertEquals("旧收藏", pkg!!.savedLocations.single().name)
    }

    @Test fun invalidFavoriteDoesNotDiscardOtherRows() {
        val data = """{"savedLocations":[{"name":"A","lat":1,"lng":2},{"name":"B","lat":90.1,"lng":3}]}"""
        val pkg = readBackupPackage { data.byteInputStream() }!!
        assertEquals("A", pkg.savedLocations.single().name)
        assertEquals(1, pkg.skippedRecords)
    }

    @Test fun malformedCategoryAndRecordsDoNotDiscardOtherSections() {
        val data = """{"locations":{},"savedLocations":[null,{"name":"A","lat":1,"lng":2}],
            "savedRoutes":[{"name":"bad","pointsJson":"[{\"lat\":91,\"lng\":0}]"},{"name":"ok"}]}"""
        val pkg = readBackupPackage { data.byteInputStream() }!!
        assertEquals("A", pkg.savedLocations.single().name)
        assertEquals("ok", pkg.savedRoutes.single().name)
        assertEquals(3, pkg.skippedRecords)
    }

    @Test fun damagedSamplePreservesSiblingsAndRoute() {
        val data = """{"collectionRoutes":[{"route":{"name":"loop"},"samples":[
            null,{"location":{"lat":0,"lng":2}},{"location":{"lat":91,"lng":0}}]}]}"""
        val pkg = readBackupPackage { data.byteInputStream() }!!
        assertEquals(2, pkg.skippedRecords)
        assertEquals(0.0, pkg.collectionRoutes.single().samples.single().location.lat, 0.0)
    }

    @Test fun invalidLongitudeRejectsLegacyFavorites() {
        val data = """[{"name":"A","lat":0,"lng":-180.1}]"""
        assertNull(readBackupPackage { data.byteInputStream() })
    }

    @Test fun favoriteCoordinateBoundsAreInclusive() {
        val data = """[{"name":"A","lat":-90,"lng":180},{"name":"B","lat":90,"lng":-180}]"""
        for (text in listOf(data, """{"savedLocations":$data}""")) {
            val pkg = readBackupPackage { text.byteInputStream() }
            assertEquals(listOf(-90.0 to 180.0, 90.0 to -180.0), pkg!!.savedLocations.map { it.lat to it.lng })
        }
    }

    @Test fun unrelatedOrEmptyDocumentsHaveNothingToImport() {
        for (text in listOf("", "  ", "[]", "{}", """{"unexpected":true}""")) {
            assertNull(readBackupPackage { text.byteInputStream() })
        }
    }
}
