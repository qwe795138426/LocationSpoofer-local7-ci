package com.vincenthzr.locationspoofer.ui.screen.tabs.route

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.vincenthzr.locationspoofer.data.model.*
import com.vincenthzr.locationspoofer.ui.R

/** No load, delete or retry callbacks: checking history cannot change the draft or the library. */
@Composable
internal fun RouteSaveCheckDialog(
    attemptedName: String,
    points: List<RoutePoint>,
    saved: List<SavedRoute>,
    onReturn: () -> Unit
) {
    val rows = remember(saved, attemptedName) { saved.forSaveCheck(attemptedName) }
    Dialog(onDismissRequest = onReturn) {
        Card {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Text(stringResource(R.string.route_check_title, attemptedName), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.route_check_hint), style = MaterialTheme.typography.bodyMedium)
                    }
                    if (rows.isEmpty()) item { Text(stringResource(R.string.route_check_empty)) }
                    itemsIndexed(rows, key = { index, row -> row.id ?: "legacy:$index" }) { _, row ->
                        val result = remember(points, row.points) { compareSavedPoints(points, row.points) }
                        Column(Modifier.fillMaxWidth()) {
                            val label = row.id?.let { stringResource(R.string.saved_route_label, row.name, it) } ?: row.name
                            Text(label, style = MaterialTheme.typography.titleSmall)
                            when (result) {
                                RouteComparison.Same -> Text(stringResource(R.string.route_check_same))
                                RouteComparison.Unreadable -> Text(stringResource(R.string.route_check_invalid))
                                RouteComparison.DifferentCount -> Text(stringResource(
                                    R.string.route_check_count, points.size, row.points.size
                                ))
                                is RouteComparison.Different -> {
                                    result.position?.let { Text(stringResource(R.string.route_check_point, it + 1)) }
                                    result.wait?.let { index ->
                                        Text(stringResource(R.string.route_check_wait, index + 1,
                                            waitText(points[index].waitSec), waitText(row.points[index].waitSec)))
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Button(onClick = onReturn, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.route_return_to_draft))
                }
            }
        }
    }
}
