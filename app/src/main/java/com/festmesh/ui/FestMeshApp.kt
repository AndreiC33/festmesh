package com.festmesh.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.festmesh.state.AppState
import com.festmesh.ui.model.Session
import com.festmesh.ui.screens.ChatScreen
import com.festmesh.ui.screens.DesignGalleryScreen
import com.festmesh.ui.screens.GroupScreen
import com.festmesh.ui.screens.MapScreen
import com.festmesh.ui.screens.MeshDebugScreen
import com.festmesh.ui.screens.OnboardingScreen
import com.festmesh.ui.theme.Bp
import com.festmesh.ui.theme.BpTheme

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Entry point used by MainActivity. Keep this name: it delegates to the BP design system. */
@Composable
fun FestMeshTheme(content: @Composable () -> Unit) {
    BpTheme(content)
}

enum class Tab(val label: String, val icon: ImageVector) {
    MAP("Map", Icons.Filled.Place),
    CHAT("Chat", Icons.Filled.Email),
    GROUP("Crew", Icons.Filled.Person),
    MESH("Mesh", Icons.Filled.Settings),
    DESIGN("Design", Icons.Filled.Star), // TODO (app): temporary review tab, remove before the demo
}

@Composable
fun FestMeshApp() {
    var tab by rememberSaveable { mutableStateOf(Tab.MAP) }

    // Load saved identity + crew before the first frame, so returning users skip onboarding.
    val context = LocalContext.current
    remember { Session.load(context.applicationContext) }
    val me by AppState.me.collectAsStateWithLifecycle()

    // Shrink the window when the keyboard opens, so buttons under a text field stay visible.
    // Same effect as android:windowSoftInputMode="adjustResize" in the manifest (person A's file),
    // done from our side so the two of us never edit the same file.
    LaunchedEffect(Unit) {
        context.findActivity()?.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }

    if (me == null) {
        // After onboarding, go straight to the Crew tab if there's no crew yet.
        OnboardingScreen(onDone = { tab = if (AppState.group.value == null) Tab.GROUP else Tab.MAP })
        return
    }

    Scaffold(
        containerColor = Bp.Bg,
        bottomBar = {
            Box {
                NavigationBar(containerColor = Bp.Surface, contentColor = Bp.Label2) {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { tab = t },
                            icon = { Icon(t.icon, contentDescription = t.label) },
                            label = { Text(t.label.uppercase(), style = MaterialTheme.typography.labelSmall) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Bp.OnAccent,
                                selectedTextColor = Bp.Label,
                                indicatorColor = Bp.Green,
                                unselectedIconColor = Bp.Label3,
                                unselectedTextColor = Bp.Label3,
                            ),
                        )
                    }
                }
                HorizontalDivider(color = Bp.Edge)
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (tab) {
                Tab.MAP -> MapScreen()
                Tab.CHAT -> ChatScreen()
                Tab.GROUP -> GroupScreen()
                Tab.MESH -> MeshDebugScreen()
                Tab.DESIGN -> DesignGalleryScreen()
            }
        }
    }
}
