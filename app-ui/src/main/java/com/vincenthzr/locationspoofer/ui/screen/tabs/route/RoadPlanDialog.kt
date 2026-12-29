package com.vincenthzr.locationspoofer.ui.screen.tabs.route

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vincenthzr.locationspoofer.data.model.RoadPlan
import com.vincenthzr.locationspoofer.data.model.RoadPlanChoice
import com.vincenthzr.locationspoofer.data.model.RoadPlanFailure
import com.vincenthzr.locationspoofer.ui.R

@Composable
internal fun RoadPlanDialog(plan: RoadPlan, onChoice: (RoadPlanChoice) -> Unit) {
    val cancel = { onChoice(RoadPlanChoice.CANCEL) }
    val failure = plan.failure
    if (failure == null) {
        AlertDialog(
            onDismissRequest = cancel,
            text = {
                Text(stringResource(R.string.road_plan_ready))
            },
            dismissButton = { TextButton(onClick = cancel) { Text(stringResource(R.string.cancel)) } },
            confirmButton = {
                Button(onClick = { onChoice(RoadPlanChoice.START) }) {
                    Text(stringResource(R.string.start_route_simulation))
                }
            }
        )
        return
    }

    val reason = when (failure) {
        RoadPlanFailure.INCOMPLETE -> R.string.road_plan_incomplete
        RoadPlanFailure.REQUEST -> R.string.road_plan_request_failed
        RoadPlanFailure.QUOTA -> R.string.road_plan_quota
    }
    AlertDialog(
        onDismissRequest = cancel,
        title = { Text(stringResource(R.string.road_plan_not_started)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(stringResource(reason))
                Text(stringResource(R.string.road_plan_choices))
                OutlinedButton(onClick = { onChoice(RoadPlanChoice.EDIT) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.road_plan_edit))
                }
                OutlinedButton(onClick = { onChoice(RoadPlanChoice.STRAIGHT) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.road_plan_straight))
                }
            }
        },
        dismissButton = { TextButton(onClick = cancel) { Text(stringResource(R.string.cancel)) } },
        confirmButton = {
            Button(onClick = { onChoice(RoadPlanChoice.RETRY) }) {
                Text(stringResource(R.string.road_plan_retry))
            }
        }
    )
}
