package com.vincenthzr.locationspoofer.data.model

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Room saved_routes.pointsJson only; the live configuration has a separate format. */
object SavedRouteJson {
    fun encode(points: List<RoutePoint>): String {
        val array = JSONArray()
        for (point in points) {
            require(point.waitSec.isFinite() && point.waitSec >= 0.0)
            array.put(JSONObject().apply {
                put("lat", point.lat)
                put("lng", point.lng)
                if (point.waitSec != 0.0) put("waitSec", point.waitSec)
            })
        }
        return array.toString()
    }

    // Old rows omit waitSec. A malformed row must not appear as a valid truncated route.
    fun decode(json: String): List<RoutePoint> = try {
        val array = JSONArray(json)
        List(array.length()) { index ->
            val point = array.getJSONObject(index)
            RoutePoint(point.getDouble("lat"), point.getDouble("lng"),
                if (point.has("waitSec")) point.getDouble("waitSec") else 0.0)
        }
    } catch (_: JSONException) {
        emptyList()
    }
}
