package com.vincenthzr.locationspoofer.ui.screen.tabs.route

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.vincenthzr.locationspoofer.data.model.*
import com.vincenthzr.locationspoofer.ui.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun draftSummary(state: AppState): String? {
    val points = state.routePoints
    if (points.isEmpty() || state.routeInProgress) return null
    var timing by remember(points) { mutableStateOf<RouteTiming?>(null) }
    LaunchedEffect(points) { timing = withContext(Dispatchers.Default) { measureDraft(points) } }
    val measured = timing ?: return null
    val distance = if (measured.meters < 1000) stringResource(R.string.draft_meters, measured.meters)
        else stringResource(R.string.draft_km, measured.meters / 1000)
    val speed = state.routeDisplaySpeedMs
    val duration = measured.totalSeconds(speed)?.let { draftDuration(it) } ?: "—"
    val speedLabel = if (speed.isFinite() && speed > 0) stringResource(R.string.draft_speed, speed) else "—"
    return stringResource(R.string.draft_summary, distance, duration, measured.waitSeconds, speedLabel)
}

@Composable
internal fun DraftWaitBar(summary: String, editable: Boolean, onEdit: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, tonalElevation = 3.dp) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(summary, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onEdit, enabled = editable) { Text(stringResource(R.string.edit_wait)) }
        }
    }
}

@Composable
internal fun WaitEditor(draft: RouteWaitDraft, onDismiss: () -> Unit, onApply: (Int, Double) -> Unit) {
    val points = draft.points
    val number by draft.number.collectAsState()
    val value by draft.value.collectAsState()
    val index = number.toIntOrNull()?.takeIf { it in 1..points.size }?.minus(1)
    val seconds = parseWaitSeconds(value)
    val waitFocus = remember(draft) { FocusRequester() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_wait)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.draft_wait_hint), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(value = number, onValueChange = draft::updateNumber, singleLine = true,
                    isError = index == null, label = { Text(stringResource(R.string.draft_point_number, points.size)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = {
                        if (index != null && draft.index == index) waitFocus.requestFocus()
                    }))
                OutlinedTextField(value = value, onValueChange = { draft.updateValue(it, index) }, singleLine = true,
                    modifier = Modifier.focusRequester(waitFocus),
                    enabled = index != null, isError = index != null && seconds == null,
                    label = { Text(stringResource(R.string.draft_wait_seconds)) },
                    // Done hides the keyboard; only the explicit confirmation below applies the wait.
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done))
            }
        },
        confirmButton = {
            TextButton(enabled = index != null && seconds != null, onClick = {
                if (index != null && seconds != null) draft.confirm(index, seconds, onApply)
            }) { Text(stringResource(R.string.confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
