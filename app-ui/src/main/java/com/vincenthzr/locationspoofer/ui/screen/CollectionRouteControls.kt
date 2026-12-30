package com.vincenthzr.locationspoofer.ui.screen

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vincenthzr.locationspoofer.data.model.AppState
import com.vincenthzr.locationspoofer.ui.R
import com.vincenthzr.locationspoofer.ui.components.AppMapController
import com.vincenthzr.locationspoofer.ui.components.supportsMapSurface
import com.vincenthzr.locationspoofer.mapless.ManualCoordinateSelection
import com.vincenthzr.locationspoofer.ui.theme.AccentGreen
import com.vincenthzr.locationspoofer.viewmodel.*

@Composable
fun CollectionRouteControls(viewModel: MainViewModel, state: AppState, map: AppMapController?, modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val busy = state.isContinuousScanning || state.isStoppingCollection
    var showCoordinateDialog by remember { mutableStateOf(false) }
    LaunchedEffect(state.isRouteCollection, state.isDrawingCollectionRoute, busy) {
        if (!state.isRouteCollection || !state.isDrawingCollectionRoute || busy) showCoordinateDialog = false
    }
    Surface(modifier = modifier.fillMaxWidth(0.92f), shape = RoundedCornerShape(20.dp), tonalElevation = 6.dp) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!busy) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !state.isRouteCollection, onClick = { viewModel.setRouteCollection(false) },
                        label = { Text(stringResource(R.string.collection_point_mode)) }, modifier = Modifier.weight(1f))
                    FilterChip(selected = state.isRouteCollection, onClick = { viewModel.setRouteCollection(true) },
                        label = { Text(stringResource(R.string.collection_route_mode)) }, modifier = Modifier.weight(1f))
                }
            }
            if (state.isRouteCollection) {
                Text(stringResource(if (state.isDrawingCollectionRoute) R.string.collection_route_draw_hint else R.string.collection_route_collect_hint), style = MaterialTheme.typography.bodySmall)
                if (state.isDrawingCollectionRoute) {
                    Text(stringResource(R.string.selected_waypoints_count, state.collectionRoutePoints.size), style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(enabled = state.collectionRoutePoints.isNotEmpty(), onClick = viewModel::undoCollectionRoutePoint) {
                            Text(stringResource(R.string.collection_route_undo))
                        }
                        Button(modifier = Modifier.weight(1f), onClick = {
                            if (!supportsMapSurface) {
                                showCoordinateDialog = true
                            } else {
                                val lat = map?.cameraTargetLat
                                val lng = map?.cameraTargetLng
                                if (lat != null && lng != null) {
                                    when (viewModel.addCollectionRoutePoint(lat, lng)) {
                                        CollectionPointResult.ADDED -> Unit
                                        CollectionPointResult.TOO_CLOSE -> android.widget.Toast.makeText(context, R.string.mapless_collection_too_close, android.widget.Toast.LENGTH_SHORT).show()
                                        CollectionPointResult.BUSY -> android.widget.Toast.makeText(context, R.string.map_pick_busy, android.widget.Toast.LENGTH_SHORT).show()
                                        CollectionPointResult.INVALID -> android.widget.Toast.makeText(context, R.string.map_pick_invalid, android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                } else {
                                    android.widget.Toast.makeText(context, R.string.map_pick_invalid, android.widget.Toast.LENGTH_SHORT).show()
                                }
                            }
                        }) { Text(stringResource(R.string.collection_route_add_point)) }
                        TextButton(enabled = state.collectionRoutePoints.size >= 2, onClick = viewModel::finishCollectionRouteDrawing) {
                            Text(stringResource(R.string.collection_route_done))
                        }
                    }
                } else if (!busy) {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.selected_waypoints_count, state.collectionRoutePoints.size), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = viewModel::drawCollectionRoute, contentPadding = PaddingValues(0.dp)) {
                            Text(stringResource(R.string.collection_route_edit_drawing))
                        }
                    }
                }
            }
            if (!state.isRouteCollection || !state.isDrawingCollectionRoute) {
                if (!busy) BluetoothPermissionButton()
                Button(
                    enabled = !state.isStoppingCollection,
                    onClick = viewModel::toggleContinuousScanning,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = if (state.isContinuousScanning) MaterialTheme.colorScheme.error else AccentGreen)
                ) {
                    Text(stringResource(when {
                        state.isStoppingCollection -> R.string.collection_stopping
                        state.isContinuousScanning -> R.string.stop_collection
                        state.isRouteCollection -> R.string.collection_route_start
                        else -> R.string.start_collection
                    }))
                }
            }
        }
    }
    if (showCoordinateDialog && state.isRouteCollection && state.isDrawingCollectionRoute && !busy) {
        CollectionCoordinateDialog(
            onDismiss = { showCoordinateDialog = false },
            onAdd = viewModel::addCollectionRoutePoint
        )
    }
}

@Composable
private fun CollectionCoordinateDialog(onDismiss: () -> Unit, onAdd: (Double, Double) -> CollectionPointResult) {
    var latitude by remember { mutableStateOf("") }
    var longitude by remember { mutableStateOf("") }
    var error by remember { mutableIntStateOf(0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.manual_wgs84_entry)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = latitude, onValueChange = { latitude = it; error = 0 },
                    label = { Text(stringResource(R.string.mapless_latitude_label)) }, singleLine = true)
                OutlinedTextField(value = longitude, onValueChange = { longitude = it; error = 0 },
                    label = { Text(stringResource(R.string.mapless_longitude_label)) }, singleLine = true)
                if (error != 0) Text(stringResource(error), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val selected = ManualCoordinateSelection.parse(latitude, longitude)
                if (selected == null) error = R.string.mapless_coordinates_invalid
                else when (onAdd(selected.gcjLatitude, selected.gcjLongitude)) {
                    CollectionPointResult.ADDED -> onDismiss()
                    CollectionPointResult.TOO_CLOSE -> error = R.string.mapless_collection_too_close
                    CollectionPointResult.BUSY -> error = R.string.map_pick_busy
                    CollectionPointResult.INVALID -> error = R.string.mapless_coordinates_invalid
                }
            }) { Text(stringResource(R.string.collection_route_add_point)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } }
    )
}
