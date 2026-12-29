package com.vincenthzr.locationspoofer.data.model

/** #123 is an exact Room id; plain input searches names and ids without inspecting geometry. */
internal fun List<SavedRoute>.matchingRoutes(input: String): List<SavedRoute> {
    val query = input.trim()
    if (query.isEmpty()) return this
    val id = if (query.startsWith('#')) query.drop(1).toLongOrNull() else null
    if (id != null) return filter { it.id == id }
    return filter { it.name.contains(query, ignoreCase = true) || it.id?.toString()?.contains(query) == true }
}
