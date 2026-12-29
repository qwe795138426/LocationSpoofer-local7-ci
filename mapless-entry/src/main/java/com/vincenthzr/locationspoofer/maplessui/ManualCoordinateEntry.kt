package com.vincenthzr.locationspoofer.maplessui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vincenthzr.locationspoofer.mapless.ManualCoordinateSelection

/** A coordinate form, not a map. Selection never starts a session. */
@Composable
fun ManualCoordinateEntry(
    onSelect: (ManualCoordinateSelection) -> Boolean,
    modifier: Modifier = Modifier,
    model: ManualCoordinateViewModel = viewModel(),
) {
    Column(modifier = modifier.padding(16.dp)) {
        Text(stringResource(R.string.mapless_description))
        OutlinedTextField(
            value = model.latitude, onValueChange = model::editLatitude,
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(stringResource(R.string.mapless_latitude)) },
        )
        OutlinedTextField(
            value = model.longitude, onValueChange = model::editLongitude,
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(stringResource(R.string.mapless_longitude)) },
        )
        when (model.error) {
            ManualCoordinateViewModel.Error.INVALID -> Text(stringResource(R.string.mapless_invalid))
            ManualCoordinateViewModel.Error.BUSY -> Text(stringResource(R.string.mapless_busy))
            null -> Unit
        }
        Button(onClick = { model.applyTo(onSelect) }) {
            Text(stringResource(R.string.mapless_apply))
        }
    }
}
