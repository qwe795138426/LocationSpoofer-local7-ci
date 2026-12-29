package com.vincenthzr.locationspoofer.ui.components

import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.vincenthzr.locationspoofer.data.model.AppState
import com.vincenthzr.locationspoofer.data.model.LoadDecision
import com.vincenthzr.locationspoofer.data.model.RouteLoad
import com.vincenthzr.locationspoofer.data.model.RouteSource
import com.vincenthzr.locationspoofer.ui.R
import com.vincenthzr.locationspoofer.viewmodel.MainViewModel
import com.vincenthzr.locationspoofer.viewmodel.loadRoute

/** Pending replacement is local to this picker. Dismissal never changes the draft. */
@Composable
internal fun routeLoadAction(
    viewModel: MainViewModel,
    displayed: AppState,
    onLoaded: (RouteSource) -> Unit
): (RouteSource) -> Unit {
    val context = LocalContext.current
    var pending by remember(viewModel) { mutableStateOf<RouteLoad?>(null) }

    fun submit(request: RouteLoad, confirmed: Boolean) {
        val message = when (viewModel.loadRoute(request, confirmed)) {
            LoadDecision.LOAD -> return onLoaded(request.source)
            LoadDecision.CONFIRM -> {
                pending = request
                return
            }
            LoadDecision.BUSY -> R.string.route_load_busy
            LoadDecision.INVALID -> R.string.route_load_invalid
            LoadDecision.STALE -> R.string.route_load_changed
        }
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    pending?.let { request ->
        val cancel = { if (pending === request) pending = null }
        val source = request.source
        val id = when (source) {
            is RouteSource.Saved -> source.route.id
            is RouteSource.Collected -> source.record.id
        }
        val label = if (id == null) source.name else stringResource(R.string.saved_route_label, source.name, id)
        AlertDialog(
            onDismissRequest = cancel,
            title = { Text(stringResource(R.string.replace_route_draft)) },
            text = { Text(stringResource(R.string.replace_route_text, request.draftSize, label)) },
            dismissButton = { TextButton(onClick = cancel) { Text(stringResource(R.string.cancel)) } },
            confirmButton = {
                TextButton(onClick = {
                    if (pending === request) {
                        pending = null
                        submit(request, true)
                    }
                }) { Text(stringResource(R.string.replace_route_action)) }
            }
        )
    }
    return { source -> if (pending == null) submit(RouteLoad(displayed, source), false) }
}
