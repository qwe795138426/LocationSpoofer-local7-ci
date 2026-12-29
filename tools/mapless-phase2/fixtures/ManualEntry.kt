package com.vincenthzr.locationspoofer.maplessui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.vincenthzr.locationspoofer.mapless.ManualCoordinateSelection

var capturedSelection: ((ManualCoordinateSelection) -> Boolean)? = null

@Composable
fun ManualCoordinateEntry(onSelect: (ManualCoordinateSelection) -> Boolean, modifier: Modifier = Modifier) {
    capturedSelection = onSelect
}
