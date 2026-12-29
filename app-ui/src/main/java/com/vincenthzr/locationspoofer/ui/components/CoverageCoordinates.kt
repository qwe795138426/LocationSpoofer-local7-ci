package com.vincenthzr.locationspoofer.ui.components

import com.vincenthzr.locationspoofer.data.db.CompleteLocation

/** Coverage selection and circles depend on coordinates and their order, not device or label data. */
internal fun coverageCoordinates(records: List<CompleteLocation>): List<Pair<Double, Double>> =
    records.map { it.location.lat to it.location.lng }
