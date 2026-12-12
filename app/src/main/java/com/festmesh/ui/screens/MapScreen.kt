package com.festmesh.ui.screens

import com.festmesh.ui.components.glassSource
import com.festmesh.ui.components.CrowdSection
import com.festmesh.ui.components.LocalGlassHaze
import androidx.compose.runtime.CompositionLocalProvider
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import com.festmesh.model.SosStatus
import com.festmesh.ui.theme.FmIcons
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.AnimatedContent
import com.festmesh.ui.components.SpotBadge
import com.festmesh.ui.components.PlaceBadge
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.ImageBitmap
import com.festmesh.map.FestivalMap
import com.festmesh.map.Landmark
import com.festmesh.map.MapDebug
import com.festmesh.map.MapSpot
import com.festmesh.map.MapRenderer
import com.festmesh.map.MapSelection
import com.festmesh.map.Venue
import com.festmesh.map.distanceLabel
import com.festmesh.map.distanceMeters
import com.festmesh.map.rememberMapCamera
import com.festmesh.model.Friend
import com.festmesh.model.GeoPoint
import com.festmesh.model.LocationMode
import com.festmesh.state.AppState
import com.festmesh.ui.components.BpCard
import com.festmesh.ui.components.LocalTabBarSpace
import com.festmesh.ui.components.glass
import com.festmesh.ui.theme.ButtonText
import androidx.compose.ui.draw.shadow
import com.festmesh.ui.components.FriendAvatar
import com.festmesh.ui.components.FriendChip
import com.festmesh.ui.components.PillButton
import com.festmesh.ui.components.PillSize
import androidx.compose.foundation.layout.Spacer
import com.festmesh.ui.components.PillVariant
import com.festmesh.ui.components.StatusPill
import com.festmesh.ui.components.Tag
import com.festmesh.ui.model.Nav
import com.festmesh.ui.model.ageLabel
import com.festmesh.ui.model.freshness
import com.festmesh.ui.model.hopsLabel
import com.festmesh.ui.model.rememberNowSeconds
import com.festmesh.ui.theme.Bp
import com.festmesh.ui.theme.BpShapes
import kotlinx.coroutines.launch

/**
 * Home screen: festival map with the crew on it.
 *  - tap a pin / chip -> centre on that friend and show a card (age, hops, battery, distance)
 *  - tap a landmark -> card with name + distance
 *  - DEMO location mode (Mesh tab): tapping empty map moves "me"
 *  - I'M HERE -> sheet with an optional note -> MeshApi.shareHere
 */
@Composable
fun MapScreen() {
    val context = LocalContext.current
    val venue = remember { runCatching { Venue.cached(context) } }
    venue.exceptionOrNull()?.let {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text("Couldn't load venue.json: ${it.message}", color = Bp.Label2)
        }
        return
    }
    MapContent(venue.getOrThrow())
}

@Composable
private fun MapContent(venue: Venue) {
    val friendsMap by AppState.friends.collectAsStateWithLifecycle()
    val me by AppState.myPosition.collectAsStateWithLifecycle()
    val stats by AppState.meshStats.collectAsStateWithLifecycle()
    val mode by AppState.locationMode.collectAsStateWithLifecycle()
    val now = rememberNowSeconds(tickMillis = 5_000)
    val friends = friendsMap.values.toList()

    val context = LocalContext.current
    var mapImage by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(venue) { mapImage = MapRenderer.render(context, venue) }

    val camera = rememberMapCamera()
    val mapHaze = remember { HazeState() }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var selection by remember { mutableStateOf<MapSelection?>(null) }
    var finding by remember { mutableStateOf<MapSelection?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var meetUp by rememberSaveable { mutableStateOf(false) }
    var spot by remember { mutableStateOf<MapSpot?>(null) }       // highlighted by "Show on map"
    var findSpot by remember { mutableStateOf<MapSpot?>(null) }
    val meets by AppState.meetPoints.collectAsStateWithLifecycle()
    // Meet points from the last 2 hours stay on the map as small gold pins.
    val meetSpots = remember(meets, now / 60) { meets.filter { now - (it.meetAt ?: it.timestamp) < 7_200 }.map { it.position } }
    var showHere by rememberSaveable { mutableStateOf(false) }
    var showSos by rememberSaveable { mutableStateOf(false) }
    val mySos by AppState.mySos.collectAsStateWithLifecycle()
    var hiddenSos by rememberSaveable { mutableStateOf(0L) } // msgId of an SOS card the user closed
    var lastShareAt by rememberSaveable { mutableLongStateOf(0L) }

    fun focus(geo: GeoPoint) = scope.launch { camera.animateTo(venue.projection.toPixel(geo)) }

    // "Show on map" from a notification or the chat: centre there once the map has its size.
    val focusRequest by Nav.focus.collectAsStateWithLifecycle()
    LaunchedEffect(focusRequest, camera.viewport) {
        val req = focusRequest ?: return@LaunchedEffect
        if (camera.viewport.width == 0f) return@LaunchedEffect
        Nav.focus.value = null
        selection = null
        searching = false
        spot = req
        camera.animateTo(venue.projection.toPixel(req.position))
    }

    // Glass panels over the map blur it (Modifier.glass). Only around the map: sheets are other windows.
    CompositionLocalProvider(LocalGlassHaze provides mapHaze) {
    Box(Modifier.fillMaxSize().background(Bp.Bg)) {
        FestivalMap(
            venue = venue,
            image = mapImage,
            showTapAreas = MapDebug.showTapAreas,
            friends = friends,
            me = me,
            nowSec = now,
            selection = selection,
            camera = camera,
            meetSpots = meetSpots,
            spot = spot,
            onTapFriend = { spot = null; selection = MapSelection.OfFriend(it.senderId) },
            onTapLandmark = { spot = null; selection = MapSelection.OfLandmark(it.id) },
            onTapEmpty = { geo ->
                selection = null
                spot = null
                // CLAUDE.md: in DEMO mode the map screen writes myPosition from taps.
                if (mode == LocationMode.DEMO) AppState.myPosition.value = geo
            },
            modifier = Modifier.fillMaxSize().glassSource(mapHaze),
        )

        // Top: mesh status + demo hint (hidden while the search is open)
        if (!searching) Column(
            Modifier.align(Alignment.TopStart).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val n = stats.neighbours
            StatusPill(
                alive = n > 0,
                text = if (n > 0) "$n nearby · ${friends.size} in crew" else "Looking for phones",
            )
            if (mode == LocationMode.DEMO) Tag("Demo · tap the map to move", color = Bp.Green)
        }

        // Right: jump to me (or the venue centre if there's no position yet), and search.
        // Search is a small round button until tapped, so it never covers the map for nothing.
        if (!searching) Column(
            Modifier.align(Alignment.TopEnd).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ControlCell(onClick = { focus(me ?: venue.center) }) {
                Icon(FmIcons.Locate, contentDescription = "Centre on me", tint = Bp.Green, modifier = Modifier.size(22.dp))
            }
            ControlCell(onClick = { selection = null; searching = true }) {
                Icon(FmIcons.Search, contentDescription = "Search the map", tint = Bp.Label, modifier = Modifier.size(22.dp))
            }
        }

        // SOS: apart from the other controls and red, so it's easy to find and hard to hit by accident
        // (it only opens a sheet; sending needs a 3 s hold).
        if (!searching) Box(
            Modifier.align(Alignment.TopEnd).padding(top = 16.dp + 106.dp + 20.dp, end = 16.dp)
                .size(48.dp).glass(CircleShape, edge = Bp.Red)
                .clickable(role = Role.Button) { showSos = true },
            contentAlignment = Alignment.Center,
        ) {
            Text("SOS", color = Bp.Red, style = MaterialTheme.typography.labelMedium)
        }

        AnimatedVisibility(
            visible = searching,
            enter = fadeIn() + expandHorizontally(expandFrom = Alignment.End),
            exit = fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.End),
            modifier = Modifier.align(Alignment.TopCenter).padding(12.dp),
        ) {
            MapSearchPanel(
                venue = venue,
                me = me,
                friends = friends,
                now = now,
                onPickPlace = { lm -> selection = MapSelection.OfLandmark(lm.id); focus(lm.position) },
                onPickFriend = { f -> selection = MapSelection.OfFriend(f.senderId); focus(f.position) },
                onClose = { searching = false },
            )
        }

        // Bottom: snackbar, selection card, friend chips, I'M HERE
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = LocalTabBarSpace.current + 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SnackbarHost(snackbar, Modifier.padding(horizontal = 16.dp)) { data ->
                Snackbar(data, containerColor = Bp.Glass, contentColor = Bp.Label, shape = BpShapes.Panel)
            }

            // My SOS, live: sent -> staff received -> help coming. Tap for details, x to hide.
            AnimatedVisibility(
                visible = mySos?.let { it.isActive(now) && it.msgId != hiddenSos } == true,
                enter = slideInVertically(tween(220)) { it / 2 } + fadeIn(tween(220)),
                exit = fadeOut(tween(150)),
            ) {
                mySos?.let { s ->
                    Row(
                        Modifier.padding(horizontal = 16.dp).fillMaxWidth()
                            .glass(BpShapes.Panel, edge = if (s.status == SosStatus.COMING) Bp.Green else Bp.Red)
                            .clickable { showSos = true }
                            .padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        SosProgress(s, Modifier.weight(1f))
                        CloseButton(onClick = { hiddenSos = s.msgId })
                    }
                }
            }

            // Cards slide up and fade instead of popping in; switching between two cards cross-fades.
            AnimatedContent(
                targetState = selection ?: spot,
                transitionSpec = {
                    (slideInVertically(tween(220)) { it / 3 } + fadeIn(tween(220))) togetherWith fadeOut(tween(120)) using
                        SizeTransform(clip = false)
                },
                label = "card",
            ) { target ->
                when (target) {
                    is MapSelection.OfFriend -> friendsMap[target.senderId]?.let { f ->
                        FriendCard(f, me, now, onClose = { selection = null }, onFind = { finding = target }, Modifier.padding(horizontal = 16.dp))
                    }
                    is MapSelection.OfLandmark -> venue.landmarks.firstOrNull { it.id == target.id }?.let { lm ->
                        LandmarkCard(lm, me, now, onClose = { selection = null }, onFind = { finding = target }, Modifier.padding(horizontal = 16.dp))
                    }
                    is MapSpot -> SpotCard(target, me, onClose = { spot = null }, onFind = { findSpot = target }, Modifier.padding(horizontal = 16.dp))
                    else -> Box(Modifier.fillMaxWidth())
                }
            }

            if (friends.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // First chip: plan a fair meet-up for the whole crew.
                    item(key = "meetup") {
                        Row(
                            Modifier.height(48.dp)
                                .shadow(8.dp, BpShapes.Pill)
                                .clip(BpShapes.Pill)
                                .background(Bp.Gold)
                                .clickable(role = Role.Button) { meetUp = true }
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(FmIcons.Flag, contentDescription = null, tint = Bp.OnAccent, modifier = Modifier.size(18.dp))
                            Text("Meet up", color = Bp.OnAccent, style = ButtonText)
                        }
                    }
                    // Freshest first: the people you can actually find right now.
                    items(friends.sortedByDescending { it.timestamp }, key = { it.senderId }) { f ->
                        FriendChip(f, now, battery = f.battery, onClick = {
                            selection = MapSelection.OfFriend(f.senderId)
                            focus(f.position)
                        })
                    }
                }
            }

            PillButton(
                "I'm here",
                onClick = { showHere = true },
                icon = FmIcons.Pin,
                size = PillSize.L,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).shadow(12.dp, BpShapes.Pill),
            )
        }
    }
    }

    // Full-screen compass towards the friend / place. Friend positions keep updating while open.
    when (val f = finding) {
        is MapSelection.OfFriend -> friendsMap[f.senderId]?.let { fr ->
            FindScreen(
                FindTarget(
                    name = fr.name,
                    color = Color(fr.colorArgb),
                    position = fr.position,
                    subtitle = listOf((if (fr.isManual) "shared " else "seen ") + ageLabel(now, fr.timestamp), hopsLabel(fr.hops)).joinToString(" · "),
                    freshness = freshness(now, fr.timestamp),
                    accuracyM = fr.accuracyM,
                ),
                me = me,
                onClose = { finding = null },
            )
        } ?: run { finding = null }
        is MapSelection.OfLandmark -> venue.landmarks.firstOrNull { it.id == f.id }?.let { lm ->
            FindScreen(
                FindTarget(
                    name = lm.name,
                    color = lm.color ?: Bp.Magenta,
                    position = lm.position,
                    subtitle = lm.type.label,
                    isPlace = true,
                    landmark = lm,
                ),
                me = me,
                onClose = { finding = null },
            )
        } ?: run { finding = null }
        null -> Unit
    }

    findSpot?.let { sp ->
        FindScreen(
            FindTarget(
                name = sp.title,
                color = spotColor(sp.kind),
                position = sp.position,
                subtitle = sp.subtitle ?: "",
                isPlace = true,
                spotKind = sp.kind,
            ),
            me = me,
            onClose = { findSpot = null },
        )
    }

    if (meetUp) {
        MeetSheet(
            onSent = { name ->
                meetUp = false
                scope.launch { snackbar.showSnackbar("Sent to your crew: meet at $name. See who's coming in the chat.") }
            },
            onDismiss = { meetUp = false },
        )
    }

    if (showSos) {
        SosSheet(venue = venue, me = me, demoMode = mode == LocationMode.DEMO, onDismiss = { showSos = false })
    }

    if (showHere) {
        HereSheet(
            venue = venue,
            me = me,
            demoMode = mode == LocationMode.DEMO,
            lastShareAt = lastShareAt,
            onShared = {
                lastShareAt = it
                showHere = false
                scope.launch { snackbar.showSnackbar("Shared with your crew. Phones pass it on as they come in range.") }
            },
            onDismiss = { showHere = false },
        )
    }
}

@Composable
private fun FriendCard(f: Friend, me: GeoPoint?, now: Long, onClose: () -> Unit, onFind: () -> Unit, modifier: Modifier = Modifier) {
    BpCard(modifier.fillMaxWidth(), floating = true) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            FriendAvatar(f.name, Color(f.colorArgb), size = 44.dp, fresh = freshness(now, f.timestamp))
            Column(Modifier.weight(1f)) {
                Text(f.name, style = MaterialTheme.typography.titleLarge, color = Bp.Label)
                val parts = listOfNotNull(
                    (if (f.isManual) "shared " else "seen ") + ageLabel(now, f.timestamp),
                    hopsLabel(f.hops),
                    f.battery?.let { "$it% battery" },
                )
                Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Bp.Label2)
            }
            CloseButton(onClose)
        }
        f.note?.let {
            Text("“$it”", style = MaterialTheme.typography.bodyLarge, fontStyle = FontStyle.Italic, color = Bp.Magenta)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (me != null) Tag("${distanceLabel(distanceMeters(me, f.position))} from you")
            Spacer(Modifier.weight(1f))
            PillButton("Find ${f.name}", onClick = onFind, size = PillSize.S, icon = FmIcons.Navigate)
        }
    }
}

@Composable
private fun LandmarkCard(lm: Landmark, me: GeoPoint?, now: Long, onClose: () -> Unit, onFind: () -> Unit, modifier: Modifier = Modifier) {
    BpCard(modifier.fillMaxWidth(), floating = true) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            // Same bubble as on the map ("A", "12" in purple / pink), so the card and the map match.
            PlaceBadge(lm, size = 44.dp)
            Column(Modifier.weight(1f)) {
                Text(lm.name, style = MaterialTheme.typography.headlineSmall, color = Bp.Label)
                val parts = listOfNotNull(lm.type.label, me?.let { "${distanceLabel(distanceMeters(it, lm.position))} from you" })
                Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Bp.Label2)
            }
            CloseButton(onClose)
        }
        // How busy it is there right now (anonymous counts from the mesh, model/Crowd.kt).
        CrowdSection(lm, now)
        Row {
            Spacer(Modifier.weight(1f))
            PillButton("Take me there", onClick = onFind, size = PillSize.S, variant = PillVariant.QUIET, icon = FmIcons.Navigate)
        }
    }
}

private fun spotColor(k: MapSpot.Kind): Color = when (k) {
    MapSpot.Kind.MEET -> Bp.Gold
    MapSpot.Kind.SOS -> Bp.Red
    MapSpot.Kind.HERE -> Bp.Magenta
}

/** Card for a spot opened from the chat or a notification: what it is, how far, and the way there. */
@Composable
private fun SpotCard(sp: MapSpot, me: GeoPoint?, onClose: () -> Unit, onFind: () -> Unit, modifier: Modifier = Modifier) {
    val color = spotColor(sp.kind)
    BpCard(modifier.fillMaxWidth(), floating = true) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            SpotBadge(sp.kind, size = 44.dp)
            Column(Modifier.weight(1f)) {
                Text(sp.title, style = MaterialTheme.typography.titleLarge, color = Bp.Label)
                val parts = listOfNotNull(sp.subtitle, me?.let { "${distanceLabel(distanceMeters(it, sp.position))} from you" })
                if (parts.isNotEmpty()) Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Bp.Label2)
            }
            CloseButton(onClose)
        }
        Row {
            Spacer(Modifier.weight(1f))
            PillButton(
                "Take me there", onClick = onFind, size = PillSize.S, icon = FmIcons.Navigate,
                variant = if (sp.kind == MapSpot.Kind.SOS) PillVariant.DANGER else PillVariant.PRIMARY,
            )
        }
    }
}

@Composable
private fun CloseButton(onClick: () -> Unit) {
    Box(
        Modifier.size(36.dp).clip(CircleShape).background(Color(0x1FFFFFFF)).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(FmIcons.Close, contentDescription = "Close", tint = Bp.Label2, modifier = Modifier.size(18.dp)) }
}

@Composable
private fun ControlCell(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.size(48.dp).glass(CircleShape).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun RoundButton(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Bp.Surface.copy(alpha = 0.9f))
            .border(1.dp, Bp.Edge2, CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}
