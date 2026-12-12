package com.festmesh

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.festmesh.mesh.MeshLog
import com.festmesh.mesh.MeshService
import com.festmesh.mesh.Staff
import com.festmesh.state.AppState
import com.festmesh.state.Prefs
import com.festmesh.ui.FestMeshApp
import com.festmesh.ui.FestMeshTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            val missing = meshPermissions().filter { result[it] != true }
            // "Granted" = what the mesh needs. Camera (QR) and notifications are asked for where used.
            AppState.permissionsGranted.value = missing.isEmpty()
            if (missing.isEmpty()) {
                ContextCompat.startForegroundService(this, Intent(this, MeshService::class.java))
            } else {
                MeshLog.add("mesh NOT started, missing: ${missing.joinToString { it.substringAfterLast('.') }}")
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Restore who I am and my group, so the crew doesn't re-scan the QR after a restart.
        Prefs.init(this)
        if (AppState.me.value == null) AppState.me.value = Prefs.loadMe()
        if (AppState.group.value == null) AppState.group.value = Prefs.loadGroup()
        Staff.loadSaved()

        // Onboarding already done -> ask right away (no dialog if already granted).
        // Otherwise onboarding explains the permissions first and then emits requestPermissions.
        if (savedInstanceState == null && AppState.me.value != null) {
            permissionLauncher.launch(requiredPermissions())
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                AppState.requestPermissions.collect { permissionLauncher.launch(requiredPermissions()) }
            }
        }

        setContent {
            FestMeshTheme {
                FestMeshApp()
            }
        }
    }

    /** Missing permissions are the #1 reason Nearby silently finds nobody. */
    private fun requiredPermissions(): Array<String> = buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        add(Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(Manifest.permission.BLUETOOTH_SCAN)
            add(Manifest.permission.BLUETOOTH_ADVERTISE)
            add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.NEARBY_WIFI_DEVICES)
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
    }.toTypedArray()

    /** The subset the mesh can't run without (camera / notifications are optional for it). */
    private fun meshPermissions(): List<String> = requiredPermissions().filter {
        it != Manifest.permission.CAMERA && it != Manifest.permission.POST_NOTIFICATIONS
    }
}
