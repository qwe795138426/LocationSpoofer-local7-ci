package com.vincenthzr.locationspoofer.data.db

import com.vincenthzr.locationspoofer.data.model.RoutePoint
import com.vincenthzr.locationspoofer.data.model.SavedLocation
import java.io.InputStream
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.*

private val backupJson = Json { ignoreUnknownKeys = true; isLenient = true }

enum class ImportResult { SUCCESS, PARTIAL, FAILURE }

private fun valid(lat: Double, lng: Double) = lat in -90.0..90.0 && lng in -180.0..180.0
internal fun List<SavedLocation>.hasValidCoordinates() = all { valid(it.lat, it.lng) }

private fun validGeometry(json: String): Boolean = try {
    backupJson.decodeFromString<List<RoutePoint>>(json).all { valid(it.lat, it.lng) && it.waitSec.isFinite() }
} catch (_: IllegalArgumentException) { false }

private fun LocationSpooferDataPackage.checked(): LocationSpooferDataPackage? {
    var skipped = skippedRecords
    fun <T> List<T>.keep(predicate: (T) -> Boolean): List<T> = filter(predicate).also { skipped += size - it.size }
    val points = locations.keep { valid(it.location.lat, it.location.lng) }
    val routes = collectionRoutes.keep { validGeometry(it.route.pointsJson) }.map { group ->
        group.copy(samples = group.samples.keep { valid(it.location.lat, it.location.lng) })
    }
    val favorites = savedLocations.keep { valid(it.lat, it.lng) }
    val paths = savedRoutes.keep { validGeometry(it.pointsJson) }
    if (points.isEmpty() && routes.isEmpty() && favorites.isEmpty() && paths.isEmpty() &&
        appCoordinateSystems.isEmpty() && settings == null && apiKeys == null) return null
    return copy(locations = points, collectionRoutes = routes, savedLocations = favorites,
        savedRoutes = paths, skippedRecords = skipped)
}

// Only structurally incompatible documents need a second, tree-based pass. Never salvage broken JSON.
private class Salvage {
    var skipped = 0
    inline fun <reified T> decode(value: JsonElement): T? = try {
        backupJson.decodeFromJsonElement<T>(value)
    } catch (_: IllegalArgumentException) { skipped++; null }

    inline fun <reified T> rows(obj: JsonObject, key: String): List<T> {
        val array = obj[key] ?: return emptyList()
        if (array !is JsonArray) { skipped++; return emptyList() }
        return array.mapNotNull { decode<T>(it) }
    }

    fun read(root: JsonElement): LocationSpooferDataPackage? {
        if (root is JsonArray) {
            val locations = mutableListOf<CompleteLocation>()
            val saved = mutableListOf<SavedLocation>()
            for (row in root) {
                if (row is JsonObject && "location" in row) decode<CompleteLocation>(row)?.let(locations::add)
                else decode<SavedLocation>(row)?.let(saved::add)
            }
            return LocationSpooferDataPackage(locations = locations, savedLocations = saved, skippedRecords = skipped)
        }
        val obj = root as? JsonObject ?: return null
        val coords = mutableMapOf<String, String>()
        when (val map = obj["appCoordinateSystems"]) {
            null -> Unit
            is JsonObject -> map.forEach { (key, value) ->
                if (value is JsonPrimitive && value.isString) coords[key] = value.content else skipped++
            }
            else -> skipped++
        }
        return LocationSpooferDataPackage(
            locations = rows(obj, "locations"),
            collectionRoutes = rows<JsonObject>(obj, "collectionRoutes").mapNotNull { group ->
                val route = group["route"] ?: run { skipped++; return@mapNotNull null }
                val record = decode<CollectionRouteRecord>(route) ?: return@mapNotNull null
                CompleteCollectionRoute(record, rows(group, "samples"))
            },
            savedLocations = rows(obj, "savedLocations"), savedRoutes = rows(obj, "savedRoutes"),
            appCoordinateSystems = coords,
            settings = obj["settings"]?.takeUnless { it is JsonNull }?.let { decode<ExportedSettings>(it) },
            apiKeys = obj["apiKeys"]?.takeUnless { it is JsonNull }?.let { decode<ExportedApiKeys>(it) },
            skippedRecords = skipped
        )
    }
}

@OptIn(ExperimentalSerializationApi::class)
fun readBackupPackage(openStream: () -> InputStream?): LocationSpooferDataPackage? {
    openStream()?.buffered()?.use { input ->
        var first: Int
        do {
            input.mark(1)
            first = input.read()
        } while (first == 32 || first == 9 || first == 10 || first == 13)
        input.reset()
        try {
            return when (first) {
                '{'.code -> backupJson.decodeFromStream<LocationSpooferDataPackage>(input).checked()
                '['.code -> LocationSpooferDataPackage(locations = backupJson.decodeFromStream<List<CompleteLocation>>(input)).checked()
                else -> null
            }
        } catch (_: SerializationException) {
            // Retry by record, including the legacy favorites array.
        }
    } ?: return null
    return openStream()?.use { Salvage().read(backupJson.decodeFromStream<JsonElement>(it))?.checked() }
}
