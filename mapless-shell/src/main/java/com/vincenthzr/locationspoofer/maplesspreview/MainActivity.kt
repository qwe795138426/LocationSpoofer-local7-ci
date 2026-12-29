package com.vincenthzr.locationspoofer.maplesspreview

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.vincenthzr.locationspoofer.maplessui.ManualCoordinateEntry

/** Review shell only. It has no location or service permissions and starts no session. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                var selected by remember { mutableStateOf(false) }
                Column {
                    ManualCoordinateEntry(onSelect = { selected = true; true })
                    if (selected) Text(stringResource(R.string.preview_selected))
                }
            }
        }
    }
}
