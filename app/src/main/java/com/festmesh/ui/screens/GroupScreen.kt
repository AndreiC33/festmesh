package com.festmesh.ui.screens

import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import com.festmesh.mesh.MeshApi
import androidx.compose.material3.HorizontalDivider
import com.festmesh.ui.theme.FmIcons
import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.festmesh.model.Friend
import com.festmesh.model.Group
import com.festmesh.model.LiveSharing
import com.festmesh.state.AppState
import com.festmesh.ui.components.BpCard
import com.festmesh.ui.components.DisplayTitle
import com.festmesh.ui.components.FriendAvatar
import com.festmesh.ui.components.HoldToConfirmButton
import com.festmesh.ui.components.PillButton
import com.festmesh.ui.components.PillSize
import com.festmesh.ui.components.PillVariant
import com.festmesh.ui.components.SectionLabel
import com.festmesh.ui.components.SegmentedPill
import com.festmesh.ui.components.Tag
import com.festmesh.ui.model.Crew
import com.festmesh.ui.model.Freshness
import com.festmesh.ui.model.ageLabel
import com.festmesh.ui.model.freshness
import com.festmesh.ui.model.hopsLabel
import com.festmesh.ui.model.rememberNowSeconds
import com.festmesh.ui.theme.Bp
import com.festmesh.ui.theme.BpShapes
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.journeyapps.barcodescanner.BarcodeView
import com.journeyapps.barcodescanner.DefaultDecoderFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Crew tab, presented like a friends list:
 *  - "Show my code": a QR that lets a friend join your crew. Hides itself after 60 s, because
 *    the code IS the crew key: anyone who photographs it can read the crew.
 *  - "Scan a code": camera built into the screen. Scanning a friend's code = joining their crew
 *    (asks first if you'd leave people behind).
 *  - Location sharing On / 1 hour / Off, the people in the crew, and "hold to leave".
 */
@Composable
fun GroupScreen() {
    val group by AppState.group.collectAsStateWithLifecycle()
    val me by AppState.me.collectAsStateWithLifecycle()
    val friends by AppState.friends.collectAsStateWithLifecycle()
    val sharing by AppState.liveSharing.collectAsStateWithLifecycle()
    val sharingUntil by AppState.liveSharingUntil.collectAsStateWithLifecycle()
    val now = rememberNowSeconds(5_000)

    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    fun toast(text: String) = scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(text) }

    var showCode by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var pendingJoin by remember { mutableStateOf<Group?>(null) }
    var pendingStaff by remember { mutableStateOf<String?>(null) } // scanned staff QR, waiting for "yes"
    val staffMode by AppState.staffMode.collectAsStateWithLifecycle()

    // A solo crew exists from the start, so "show my code" always works.
    LaunchedEffect(me) { if (me != null) Crew.ensure() }

    fun onScanned(text: String) {
        scanning = false
        // The same scanner reads the festival staff QR (festmesh://staff?k=...). Never switch
        // silently: being a staff phone means receiving everyone's SOS, so ask first.
        if (text.startsWith("festmesh://staff")) {
            if (staffMode) toast("This phone is already a staff phone") else pendingStaff = text
            return
        }
        val g = Crew.parse(text)
        when {
            g == null -> toast("That's not a FestMesh crew code")
            Crew.isCurrent(g) -> toast("You're already in ${g.name}")
            friends.isNotEmpty() -> pendingJoin = g // you'd leave people behind: ask first
            else -> { Crew.join(g); toast("You joined ${g.name}") }
        }
    }

    Box(Modifier.fillMaxSize().background(Bp.Bg)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Header
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SectionLabel("Your crew")
                DisplayTitle((group?.name ?: "…").uppercase())
                val n = friends.size + 1
                Text(
                    if (n == 1) "Just you so far. Add the friends you came with." else "$n people · works with no signal",
                    color = Bp.Label2, style = MaterialTheme.typography.bodyMedium,
                )
            }

            // Add people
            BpCard(Modifier.fillMaxWidth()) {
                SectionLabel("Add people")
                AnimatedVisibility(showCode) {
                    CrewCode(onExpired = { showCode = false })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton(
                        if (showCode) "Hide" else "My code",
                        onClick = { showCode = !showCode },
                        modifier = Modifier.weight(1f),
                        variant = if (showCode) PillVariant.QUIET else PillVariant.PRIMARY,
                        icon = FmIcons.Qr,
                    )
                    PillButton(
                        "Scan",
                        onClick = { showCode = false; scanning = true },
                        modifier = Modifier.weight(1f),
                        variant = if (showCode) PillVariant.PRIMARY else PillVariant.QUIET,
                        icon = FmIcons.Scan,
                    )
                }
                Text(
                    "Only show your code to people you trust: it lets them see the crew.",
                    color = Bp.Label3, style = MaterialTheme.typography.bodySmall,
                )
            }

            // Location sharing
            BpCard(Modifier.fillMaxWidth()) {
                SectionLabel("Share my location")
                SegmentedPill(
                    options = listOf(LiveSharing.ON, LiveSharing.ONE_HOUR, LiveSharing.OFF),
                    selected = sharing,
                    onSelect = { AppState.liveSharing.value = it; AppState.liveSharingUntil.value = null },
                    label = { when (it) { LiveSharing.ON -> "On"; LiveSharing.ONE_HOUR -> "1 hour"; LiveSharing.OFF -> "Off" } },
                    fill = true,
                )
                Text(
                    when (sharing) {
                        LiveSharing.ON -> "Your crew sees you move."
                        LiveSharing.ONE_HOUR -> sharingUntil?.let { "Sharing until ${clock(it)}, then it switches off." } ?: "Sharing for the next hour."
                        LiveSharing.OFF -> "Hidden. Only \"I'm here\" pins are shared."
                    },
                    color = Bp.Label2, style = MaterialTheme.typography.bodySmall,
                )
            }

            // People: one grouped list, like a contacts list.
            SectionLabel("In your crew")
            Column(Modifier.fillMaxWidth().background(Bp.Surface2, BpShapes.Card).border(1.dp, Bp.Edge, BpShapes.Card)) {
                me?.let { m ->
                    MemberRow(
                        name = "${m.name} (you)", color = Color(m.colorArgb), fresh = Freshness.FRESH,
                        detail = if (sharing == LiveSharing.OFF) "Location hidden" else "Sharing location",
                    )
                }
                friends.values.sortedByDescending { it.timestamp }.forEach { f ->
                    HorizontalDivider(color = Bp.Edge, modifier = Modifier.padding(start = 70.dp))
                    FriendRow(f, now)
                }
            }
            if (friends.isEmpty()) {
                Text(
                    "Friends appear here when their phone reaches yours, directly or through other people.",
                    color = Bp.Label3, style = MaterialTheme.typography.bodySmall,
                )
            }

            Spacer(Modifier.height(8.dp))
            HoldToConfirmButton(
                "Hold to leave crew",
                onConfirmed = { val g = Crew.leave(); toast("You left. New crew: ${g.name}") },
            )
            Text(
                "Leaving gives you a new code; the old one stops working for you.",
                color = Bp.Label3, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            )

            // Festival staff: same scanner, staff QR from the control room.
            if (!staffMode) Row(
                Modifier.fillMaxWidth().clip(BpShapes.Card).clickable(role = Role.Button) { showCode = false; scanning = true }
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(FmIcons.Shield, contentDescription = null, tint = Bp.Label3, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Festival staff? Scan your staff code", color = Bp.Label3, style = MaterialTheme.typography.labelMedium)
            }
        }

        if (scanning) Scanner(onResult = ::onScanned, onClose = { scanning = false })

        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(16.dp))
    }

    pendingJoin?.let { g ->
        AlertDialog(
            onDismissRequest = { pendingJoin = null },
            containerColor = Bp.Surface2,
            title = { Text("Join ${g.name}?", color = Bp.Label, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "You'll leave ${group?.name ?: "your crew"} and stop seeing its ${friends.size} " +
                        (if (friends.size == 1) "person" else "people") + " on the map.",
                    color = Bp.Label2,
                )
            },
            confirmButton = {
                TextButton(onClick = { Crew.join(g); pendingJoin = null; toast("You joined ${g.name}") }) {
                    Text("JOIN", color = Bp.Green, fontWeight = FontWeight.ExtraBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingJoin = null }) { Text("CANCEL", color = Bp.Label2) }
            },
        )
    }

    pendingStaff?.let { qr ->
        AlertDialog(
            onDismissRequest = { pendingStaff = null },
            containerColor = Bp.Surface2,
            title = { Text("Use as a staff phone?", color = Bp.Label, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "This phone will receive SOS calls from everyone at the festival and open a control-room link on its Wi-Fi. " +
                        "Your crew stays the same.",
                    color = Bp.Label2,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingStaff = null
                    if (!MeshApi.joinStaff(qr)) toast("That staff code isn't valid")
                }) { Text("YES", color = Bp.Green, fontWeight = FontWeight.ExtraBold) }
            },
            dismissButton = {
                TextButton(onClick = { pendingStaff = null }) { Text("CANCEL", color = Bp.Label2) }
            },
        )
    }
}

// ---------------------------------------------------------------------------------------------

private const val CODE_SECONDS = 60

/** The crew QR: black on white (scanners need contrast), screen at full brightness, gone after 60 s. */
@Composable
private fun CrewCode(onExpired: () -> Unit) {
    val text = remember { Crew.qrText() }
    val bitmap = remember(text) { qrBitmap(text) }
    var left by remember { mutableIntStateOf(CODE_SECONDS) }
    val expired by rememberUpdatedState(onExpired)

    LaunchedEffect(text) {
        while (left > 0) { delay(1000); left-- }
        expired()
    }

    // Full brightness while the code is on screen: much easier to scan in sunlight or at night.
    val context = LocalContext.current
    DisposableEffect(Unit) {
        val window = context.findActivity()?.window
        val before = window?.attributes?.screenBrightness
        window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL } }
        onDispose { window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = before ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE } } }
    }

    Column(
        Modifier.fillMaxWidth().padding(bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth(0.82f)
                .aspectRatio(1f)
                .background(Color.White, RoundedCornerShape(20.dp))
                .padding(14.dp),
        ) {
            Image(
                bitmap.asImageBitmap(), contentDescription = "Crew QR code",
                modifier = Modifier.fillMaxSize(), filterQuality = FilterQuality.None,
            )
        }
        LinearProgressIndicator(
            progress = { left / CODE_SECONDS.toFloat() },
            modifier = Modifier.fillMaxWidth(0.82f).height(4.dp),
            color = Bp.Green, trackColor = Bp.Surface3,
        )
        Text("Hides in $left s", color = Bp.Label2, style = MaterialTheme.typography.labelMedium)
    }
}

/** QR as a 1-pixel-per-module bitmap; drawn with FilterQuality.None so edges stay razor sharp. */
private fun qrBitmap(text: String): Bitmap {
    val hints = mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M)
    val m = MultiFormatWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints)
    val px = IntArray(m.width * m.height) { i -> if (m.get(i % m.width, i / m.width)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
    return Bitmap.createBitmap(px, m.width, m.height, Bitmap.Config.ARGB_8888)
}

/** Full-screen camera inside the app (portrait, our own frame), asks for the camera if needed. */
@Composable
private fun Scanner(onResult: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.CAMERA) }
    val result by rememberUpdatedState(onResult)

    Box(Modifier.fillMaxSize().background(Color.Black).clickable(enabled = false) {}) {
        if (granted) {
            val lifecycle = LocalLifecycleOwner.current.lifecycle
            val view = remember {
                BarcodeView(context).apply {
                    decoderFactory = DefaultDecoderFactory(listOf(BarcodeFormat.QR_CODE))
                    decodeSingle { r -> r.text?.let { result(it) } }
                }
            }
            DisposableEffect(lifecycle) {
                val obs = LifecycleEventObserver { _, e ->
                    when (e) {
                        Lifecycle.Event.ON_RESUME -> view.resume()
                        Lifecycle.Event.ON_PAUSE -> view.pause()
                        else -> {}
                    }
                }
                lifecycle.addObserver(obs)
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) view.resume()
                onDispose { lifecycle.removeObserver(obs); view.pause() }
            }
            AndroidView({ view }, Modifier.fillMaxSize())
            // Our frame on top: a green rounded square to aim with.
            Box(
                Modifier.align(Alignment.Center).fillMaxWidth(0.7f).aspectRatio(1f)
                    .border(3.dp, Bp.Green, RoundedCornerShape(24.dp)),
            )
            Text(
                "Point at your friend's crew code",
                color = Bp.Label, style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 96.dp)
                    .background(Color.Black.copy(alpha = 0.6f), BpShapes.Pill).padding(horizontal = 16.dp, vertical = 8.dp),
            )
        } else {
            Column(
                Modifier.align(Alignment.Center).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text("Camera needed to scan", color = Bp.Label, style = MaterialTheme.typography.titleLarge)
                Text(
                    "FestMesh only uses the camera here, to read your friend's code. Nothing is recorded.",
                    color = Bp.Label2, textAlign = TextAlign.Center,
                )
                PillButton("Allow camera", onClick = { ask.launch(Manifest.permission.CAMERA) }, size = PillSize.M)
            }
        }
        Box(
            Modifier.align(Alignment.TopEnd).padding(16.dp).size(48.dp)
                .background(Color.Black.copy(alpha = 0.6f), CircleShape).clickable(onClick = onClose),
            contentAlignment = Alignment.Center,
        ) { Icon(FmIcons.Close, contentDescription = "Close scanner", tint = Bp.Label) }
    }
}

@Composable
private fun FriendRow(f: Friend, now: Long) {
    val parts = listOfNotNull("Seen ${ageLabel(now, f.timestamp)}", hopsLabel(f.hops), f.battery?.let { "$it%" })
    MemberRow(f.name, Color(f.colorArgb), freshness(now, f.timestamp), parts.joinToString(" · "), lowBattery = (f.battery ?: 100) <= 15)
}

@Composable
private fun MemberRow(name: String, color: Color, fresh: Freshness, detail: String, lowBattery: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FriendAvatar(name, color, size = 42.dp, fresh = fresh)
        Column(Modifier.weight(1f)) {
            Text(name, color = Bp.Label, style = MaterialTheme.typography.titleSmall)
            Text(detail, color = Bp.Label2, style = MaterialTheme.typography.bodySmall)
        }
        if (lowBattery) Tag("Low battery", color = Bp.Red)
        else if (fresh == Freshness.STALE) Tag("Lost signal", color = Bp.Label3)
    }
}

private fun clock(unixSec: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(unixSec * 1000))

private tailrec fun android.content.Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}
