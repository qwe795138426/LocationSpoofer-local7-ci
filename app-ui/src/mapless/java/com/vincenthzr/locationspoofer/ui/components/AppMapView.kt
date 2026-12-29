package com.vincenthzr.locationspoofer.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vincenthzr.locationspoofer.data.model.MapEngine
import com.vincenthzr.locationspoofer.ui.R

internal const val supportsMapSurface = false

/** No fake map controller is provided: consumers retain their existing null-controller paths. */
@Composable
fun AppMapView(mapEngine: MapEngine, isDomestic: Boolean, modifier: Modifier = Modifier, onMapReady: (AppMapController) -> Unit) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(stringResource(R.string.mapless_map_unavailable), modifier = Modifier.padding(32.dp),
            color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center)
    }
}
