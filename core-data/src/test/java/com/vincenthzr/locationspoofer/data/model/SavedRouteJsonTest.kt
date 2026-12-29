package com.vincenthzr.locationspoofer.data.model

import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class SavedRouteJsonTest {
    private val visits = listOf(RoutePoint(1.0, 2.0, 15.0), RoutePoint(3.0, 4.0),
        RoutePoint(1.0, 2.0, 2.5))

    @Test fun historicalRowsWithoutWaitRemainReadable() {
        val old = """[{"lat":0,"lng":0},{"lat":"1.5","lng":"-2","extra":1}]"""
        assertEquals(listOf(RoutePoint(0.0, 0.0), RoutePoint(1.5, -2.0)), SavedRouteJson.decode(old))
        assertEquals(emptyList<RoutePoint>(), SavedRouteJson.decode("[]"))
    }

    @Test fun waitStaysWithEachVisitAndZeroUsesLegacyShape() {
        val json = SavedRouteJson.encode(visits)
        val array = JSONArray(json)
        assertEquals(15.0, array.getJSONObject(0).getDouble("waitSec"), 0.0)
        assertFalse(array.getJSONObject(1).has("waitSec"))
        assertEquals(visits, SavedRouteJson.decode(json))
        assertEquals(visits, Json.decodeFromString<List<RoutePoint>>(json))
    }

    @Test fun reverseEditAndResaveDoNotModifyOriginal() {
        val original = SavedRouteJson.encode(visits)
        val edited = SavedRouteJson.decode(original).reversed() + RoutePoint(5.0, 6.0)
        val restored = SavedRouteJson.decode(SavedRouteJson.encode(edited))
        assertEquals(listOf(2.5, 0.0, 15.0, 0.0), restored.map { it.waitSec })
        assertEquals(edited, restored)
        assertEquals(visits, SavedRouteJson.decode(original))
    }

    @Test fun malformedSecondPointDoesNotExposePartialRoute() {
        for (bad in listOf("null", "\"invalid\"", "{}")) {
            val json = """[{"lat":1,"lng":2},{"lat":3,"lng":4,"waitSec":$bad}]"""
            assertTrue(SavedRouteJson.decode(json).isEmpty())
        }
    }

    @Test fun invalidWaitCannotBeSaved() {
        for (wait in listOf(-1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertThrows(IllegalArgumentException::class.java) {
                SavedRouteJson.encode(listOf(RoutePoint(1.0, 2.0, wait)))
            }
        }
    }
}
