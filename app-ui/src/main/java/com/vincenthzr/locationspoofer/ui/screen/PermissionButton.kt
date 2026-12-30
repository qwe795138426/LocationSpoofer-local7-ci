package com.vincenthzr.locationspoofer.ui.screen

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.vincenthzr.locationspoofer.ui.R

@Composable
internal fun BluetoothPermissionButton() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        PermissionButton(
            R.string.collection_bluetooth_permission,
            listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        )
    }
}

@Composable
internal fun PermissionButton(label: Int, permissions: List<String>) {
    // The localized LocalContext may wrap the Activity. MainActivity supplies this owner.
    val activity = LocalActivityResultRegistryOwner.current as? Activity ?: return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    fun missingNow() = permissions.filter { activity.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
    var missing by remember(activity, permissions) { mutableStateOf(missingNow()) }
    var denied by rememberSaveable(label) { mutableStateOf(arrayListOf<String>()) }
    var pending by rememberSaveable(label) { mutableStateOf(false) }
    fun refresh() {
        missing = missingNow()
        denied = ArrayList(denied.filter { it in missing })
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        pending = false
        // Empty or absent results are not evidence of a refusal.
        denied = ArrayList(permissions.filter { result[it] == false || (it !in result && it in denied) })
        refresh()
    }
    DisposableEffect(lifecycle, activity, permissions) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    if (missing.isEmpty()) return
    // A false rationale alone also means first use. Only offer Settings after a named denial.
    val settings = missing.any { it in denied && !activity.shouldShowRequestPermissionRationale(it) }
    OutlinedButton(enabled = !pending, onClick = {
        if (!pending && missingNow() == missing) {
            if (settings) {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${activity.packageName}"))
                if (intent.resolveActivity(activity.packageManager) != null) activity.startActivity(intent)
            } else {
                pending = true
                // Precise and approximate location must be requested together on Android 12+.
                val request = if (Manifest.permission.ACCESS_FINE_LOCATION in missing) permissions else missing
                launcher.launch(request.toTypedArray())
            }
        } else refresh()
    }) {
        val title = stringResource(label)
        Text(if (settings) stringResource(R.string.permission_open_settings, title) else title)
    }
}
