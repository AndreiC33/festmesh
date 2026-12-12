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
import com.festmesh.model.GeoPoint
import com.festmesh.ui.model.Nav
import com.festmesh.ui.model.cleanText
import com.festmesh.map.MapSpot
import com.festmesh.notify.Notifier
import com.festmesh.ui.screens.ChatScreen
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

    // Notification taps: "open the chat" / "show this spot on the map". The intent carries the
    // request; Nav carries it to the screens. Read once per intent, then cleared.
    val activity = remember(context) { context.findActivity() }
    LaunchedEffect(activity?.intent) {
        val i = activity?.intent ?: return@LaunchedEffect
        when (i.getStringExtra(Notifier.EXTRA_OPEN)) {
            "chat" -> Nav.open.value = Nav.Target.CHAT
            "map" -> {
                if (i.hasExtra(Notifier.EXTRA_LAT)) {
                    // Our own PendingIntent (immutable), but still treat the strings as display text only.
                    Nav.showOnMap(
                        GeoPoint(i.getDoubleExtra(Notifier.EXTRA_LAT, 0.0), i.getDoubleExtra(Notifier.EXTRA_LON, 0.0)),
                        cleanText(i.getStringExtra(Notifier.EXTRA_TITLE) ?: "Shared spot", 60),
                        i.getStringExtra(Notifier.EXTRA_SUB)?.let { cleanText(it, 80) },
                        MapSpot.Kind.entries.firstOrNull { it.name == i.getStringExtra(Notifier.EXTRA_KIND) } ?: MapSpot.Kind.MEET,
                    )
                } else {
                    Nav.open.value = Nav.Target.MAP
                }
            }
        }
        i.removeExtra(Notifier.EXTRA_OPEN)
    }
    val navRequest by Nav.open.collectAsStateWithLifecycle()
    LaunchedEffect(navRequest) {
        when (navRequest) {
            Nav.Target.CHAT -> tab = Tab.CHAT
            Nav.Target.MAP -> tab = Tab.MAP
            null -> {}
        }
        Nav.open.value = null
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
            }
        }
    }
}
