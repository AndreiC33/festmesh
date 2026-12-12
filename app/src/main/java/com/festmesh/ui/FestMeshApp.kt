package com.festmesh.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import com.festmesh.ui.theme.FmIcons
import com.festmesh.ui.theme.BpShapes
import com.festmesh.ui.model.Badges
import androidx.core.view.WindowCompat
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
    MAP("Map", FmIcons.Map),
    CHAT("Chat", FmIcons.Chat),
    GROUP("Crew", FmIcons.Crew),
    MESH("Mesh", FmIcons.Mesh),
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
        context.findActivity()?.window?.let { w ->
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            // Dark app: light status-bar icons, and a navigation bar that matches the tab bar
            // instead of the system's grey strip.
            @Suppress("DEPRECATION")
            w.navigationBarColor = Bp.Surface.toArgb()
            WindowCompat.getInsetsController(w, w.decorView).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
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

    val unread by Badges.unreadChat.collectAsStateWithLifecycle()
    LaunchedEffect(tab) { if (tab == Tab.CHAT) Badges.unreadChat.value = 0 }

    Scaffold(
        containerColor = Bp.Bg,
        bottomBar = { TabBar(tab, onSelect = { tab = it }, chatBadge = unread) },
    ) { padding ->
        // Quick cross-fade between tabs instead of a hard cut.
        Crossfade(tab, Modifier.padding(padding).fillMaxSize(), animationSpec = tween(180), label = "tab") { t ->
            Box(Modifier.fillMaxSize()) {
                when (t) {
                    Tab.MAP -> MapScreen()
                    Tab.CHAT -> ChatScreen()
                    Tab.GROUP -> GroupScreen()
                    Tab.MESH -> MeshDebugScreen()
                }
            }
        }
    }
}

/**
 * Compact tab bar: line icons, a small green pill behind the active one, and a dot on Chat when
 * messages arrived while you were elsewhere.
 */
@Composable
private fun TabBar(tab: Tab, onSelect: (Tab) -> Unit, chatBadge: Int) {
    Column(Modifier.fillMaxWidth().background(Bp.Surface).navigationBarsPadding()) {
        HorizontalDivider(color = Bp.Edge)
        Row(Modifier.fillMaxWidth().height(64.dp), verticalAlignment = Alignment.CenterVertically) {
            Tab.entries.forEach { t ->
                val on = t == tab
                val pill by animateColorAsState(if (on) Bp.Green else Color.Transparent, tween(180), label = "pill")
                val fg by animateColorAsState(if (on) Bp.OnAccent else Bp.Label3, tween(180), label = "fg")
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { onSelect(t) }
                        .semantics { contentDescription = t.label },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box {
                        Box(
                            Modifier.size(width = 52.dp, height = 30.dp).clip(BpShapes.Pill).background(pill),
                            contentAlignment = Alignment.Center,
                        ) { Icon(t.icon, contentDescription = null, tint = fg, modifier = Modifier.size(21.dp)) }
                        if (t == Tab.CHAT && chatBadge > 0 && !on) {
                            Box(
                                Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 10.dp).size(9.dp)
                                    .background(Bp.Green, CircleShape).border(1.5.dp, Bp.Surface, CircleShape),
                            )
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        t.label,
                        color = if (on) Bp.Label else Bp.Label3,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }
}
