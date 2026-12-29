package com.vincenthzr.locationspoofer.ui.components.mapless

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.vincenthzr.locationspoofer.mapless.ManualCoordinateSelection
import com.vincenthzr.locationspoofer.maplessui.ManualCoordinateEntry
import com.vincenthzr.locationspoofer.viewmodel.MainViewModel
import com.vincenthzr.locationspoofer.viewmodel.acceptManualWgs84

/** Selection goes through the same host path as a confirmed map point. */
@Composable
fun ManualCoordinateForMainViewModel(
    viewModel: MainViewModel,
    enabled: Boolean,
    onSelected: (ManualCoordinateSelection) -> Unit,
    modifier: Modifier = Modifier,
) {
    ManualCoordinateEntry(
        onSelect = { selection ->
            if (!enabled || !viewModel.acceptManualWgs84(selection)) false
            else { onSelected(selection); true }
        },
        modifier = modifier,
    )
}
