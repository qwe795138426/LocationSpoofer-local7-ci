package com.vincenthzr.locationspoofer.ui.components.mapless

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.vincenthzr.locationspoofer.maplessui.ManualCoordinateEntry
import com.vincenthzr.locationspoofer.viewmodel.MainViewModel
import com.vincenthzr.locationspoofer.viewmodel.acceptManualWgs84

/** Integration seam; deliberately not mounted in the existing Global screen. */
@Composable
fun ManualCoordinateForMainViewModel(viewModel: MainViewModel, modifier: Modifier = Modifier) {
    ManualCoordinateEntry(onSelect = viewModel::acceptManualWgs84, modifier = modifier)
}
