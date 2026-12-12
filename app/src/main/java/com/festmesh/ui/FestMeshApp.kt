package com.festmesh.ui

import com.festmesh.ui.components.glassSource
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.festmesh.ui.components.LocalTabBarSpace
import com.festmesh.ui.components.glass
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import com.festmesh.ui.theme.ButtonTextSmall
import com.festmesh.model.SosStatus
import com.festmesh.ui.screens.StaffScreen
import com.festmesh.ui.components.StaffSosBanner
import com.festmesh.ui.components.OfferBanner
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.animation.core.tween
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
    STAFF("Staff", FmIcons.Shield), // only shown while this is a staff phone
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
            "staff" -> Nav.open.value = Nav.Target.STAFF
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
            Nav.Target.STAFF -> if (AppState.staffMode.value) tab = Tab.STAFF
            null -> {}
        }
        Nav.open.value = null
    }

    if (me == null) {
        // After onboarding, go straight to the Crew tab if there's no crew yet.
        OnboardingScreen(onDone = { tab = if (AppState.group.value == null) Tab.GROUP else Tab.MAP })
        return
    }

    // Staff mode: the Staff tab appears; open it when the phone becomes staff, leave it when it stops.
    val staff by AppState.staffMode.collectAsStateWithLifecycle()
    var wasStaff by rememberSaveable { mutableStateOf(staff) }
    LaunchedEffect(staff) {
        if (staff && !wasStaff) tab = Tab.STAFF
        if (!staff && tab == Tab.STAFF) tab = Tab.GROUP
        wasStaff = staff
    }
    val openSos by AppState.sosAlerts.collectAsStateWithLifecycle()
    val staffBadge = if (staff) openSos.count { it.status != SosStatus.COMING } else 0
    val tabs = Tab.entries.filter { it != Tab.STAFF || staff }

    val unread by Badges.unreadChat.collectAsStateWithLifecycle()
    LaunchedEffect(tab) { if (tab == Tab.CHAT) Badges.unreadChat.value = 0 }

    Scaffold(containerColor = Bp.Bg) { padding ->
        // Night Glass: the tab bar floats over the content as a rounded glass strip. The map runs
        // underneath it; every other tab stops just above it.
        val navBar = padding.calculateBottomPadding()
        val barSpace = navBar + TabBarGap + TabBarHeight + TabBarGap
        val behindBar = remember { HazeState() } // the tab bar blurs whatever scrolls under it
        Box(Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalTabBarSpace provides barSpace) {
                // Quick cross-fade between tabs instead of a hard cut.
                Crossfade(tab, Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize().glassSource(behindBar), animationSpec = tween(180), label = "tab") { t ->
                    val below = PaddingValues(bottom = if (t == Tab.MAP) 0.dp else barSpace)
                    // consumeWindowInsets: the keyboard padding inside a screen (chat) only adds what
                    // the bar's space doesn't already cover.
                    Box(Modifier.fillMaxSize().padding(below).consumeWindowInsets(below)) {
                        when (t) {
                            Tab.MAP -> MapScreen()
                            Tab.CHAT -> ChatScreen()
                            Tab.GROUP -> GroupScreen()
                            Tab.MESH -> MeshDebugScreen()
                            Tab.STAFF -> StaffScreen()
                        }
                        // Staff phone: open SOS on top of every other tab, with "On my way" on it.
                        if (t != Tab.STAFF) StaffSosBanner(onOpenDesk = { tab = Tab.STAFF })
                        // Signed festival offers / notices (model/Offer.kt); yields to an open SOS banner.
                        if (t != Tab.STAFF) OfferBanner()
                    }
                }
            }
            TabBar(
                tabs, tab, onSelect = { tab = it }, chatBadge = unread, staffBadge = staffBadge, haze = behindBar,
                modifier = Modifier.align(Alignment.BottomCenter).padding(start = 14.dp, end = 14.dp, bottom = navBar + TabBarGap),
            )
        }
    }
}

private val TabBarHeight = 64.dp
private val TabBarGap = 12.dp

/**
 * Floating glass tab bar: the active tab is a green capsule with its icon and name, the others
 * are a line icon with a small label. A dot on Chat when messages arrived while you were
 * elsewhere, a red count on Staff for open SOS calls.
 */
@Composable
private fun TabBar(tabs: List<Tab>, tab: Tab, onSelect: (Tab) -> Unit, chatBadge: Int, staffBadge: Int, haze: HazeState, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().height(TabBarHeight)
            .glass(RoundedCornerShape(32.dp), elevation = 16.dp, haze = haze)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        tabs.forEach { t ->
            val on = t == tab
            // The active tab widens to fit its capsule; the others share the rest.
            val weight by animateFloatAsState(if (on) 1.9f else 1f, spring(dampingRatio = 0.8f, stiffness = 500f), label = "tabWeight")
            Box(
                Modifier.weight(weight).fillMaxHeight()
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { onSelect(t) }
                    .semantics { contentDescription = t.label },
                contentAlignment = Alignment.Center,
            ) {
                Crossfade(on, animationSpec = tween(160), label = "tabState") { active ->
                    if (active) {
                        Row(
                            Modifier.height(44.dp).clip(BpShapes.Pill).background(Bp.Green).padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Icon(t.icon, contentDescription = null, tint = Bp.OnAccent, modifier = Modifier.size(20.dp))
                            Text(t.label, color = Bp.OnAccent, style = ButtonTextSmall, maxLines = 1)
                            if (t == Tab.STAFF && staffBadge > 0) StaffCount(staffBadge)
                        }
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Box {
                                Icon(t.icon, contentDescription = null, tint = Bp.Label2, modifier = Modifier.padding(horizontal = 6.dp).size(21.dp))
                                if (t == Tab.CHAT && chatBadge > 0) {
                                    Box(
                                        Modifier.align(Alignment.TopEnd).size(9.dp)
                                            .background(Bp.Green, CircleShape).border(1.5.dp, Bp.Surface, CircleShape),
                                    )
                                }
                                // Open SOS calls: red count, shown on the active tab too.
                                if (t == Tab.STAFF && staffBadge > 0) StaffCount(staffBadge, Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-4).dp))
                            }
                            Text(t.label, color = Bp.Label2, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StaffCount(n: Int, modifier: Modifier = Modifier) {
    Text(
        if (n > 9) "9+" else "$n",
        color = Color.White, style = MaterialTheme.typography.labelSmall,
        modifier = modifier.background(Bp.Red, CircleShape).border(1.5.dp, Bp.Surface, CircleShape).padding(horizontal = 5.dp),
    )
}
