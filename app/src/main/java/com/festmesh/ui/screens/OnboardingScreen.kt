package com.festmesh.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import com.festmesh.ui.theme.FmIcons
import android.content.Context
import android.location.LocationManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.festmesh.state.AppState
import com.festmesh.ui.components.ColorSwatch
import com.festmesh.ui.components.FriendAvatar
import com.festmesh.ui.components.PillButton
import com.festmesh.ui.components.PillSize
import com.festmesh.ui.components.PillVariant
import com.festmesh.ui.components.SectionLabel
import com.festmesh.ui.model.NAME_MAX_BYTES
import com.festmesh.ui.model.Session
import com.festmesh.ui.model.cleanName
import com.festmesh.ui.model.nameBytes
import com.festmesh.ui.theme.Bp
import com.festmesh.ui.theme.BpShapes
import com.festmesh.ui.theme.FriendPalette

private const val STEPS = 3

/**
 * First run: welcome -> name + colour -> permissions explained.
 * Ends by saving Me (Prefs) and putting it in AppState.me, which makes FestMeshApp show the tabs.
 * Creating / joining a crew happens on the Crew tab right after.
 */
@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf("") }
    var colorIndex by rememberSaveable { mutableIntStateOf(0) }
    val granted by AppState.permissionsGranted.collectAsStateWithLifecycle()

    BackHandler(enabled = step > 0) { step-- }

    fun finish() {
        Session.finishOnboarding(name, FriendPalette[colorIndex])
        onDone()
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Bp.Bg)
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
    ) {
        StepDots(step)
        Spacer(Modifier.height(32.dp))

        AnimatedContent(
            targetState = step,
            modifier = Modifier.weight(1f),
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (slideInHorizontally { it * dir / 3 } + fadeIn()) togetherWith
                    (slideOutHorizontally { -it * dir / 3 } + fadeOut())
            },
            label = "onboarding",
        ) { s ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                when (s) {
                    0 -> WelcomeStep()
                    1 -> ProfileStep(name, { name = cleanName(it) }, colorIndex, { colorIndex = it })
                    else -> AccessStep(granted)
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (step) {
                0 -> PillButton("Get started", onClick = { step = 1 }, size = PillSize.L, modifier = Modifier.fillMaxWidth())
                1 -> PillButton(
                    "Continue",
                    onClick = { step = 2 },
                    size = PillSize.L,
                    enabled = name.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                )
                else -> if (granted) {
                    PillButton("Let's go", onClick = ::finish, size = PillSize.L, modifier = Modifier.fillMaxWidth())
                } else {
                    PillButton(
                        "Allow access",
                        onClick = { AppState.requestPermissions.tryEmit(Unit) },
                        size = PillSize.L,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    PillButton(
                        "Not now",
                        onClick = ::finish,
                        variant = PillVariant.QUIET,
                        size = PillSize.M,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun StepDots(step: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(STEPS) { i ->
            val fill by animateFloatAsState(if (i <= step) 1f else 0f, label = "dot")
            Box(
                Modifier
                    .height(4.dp)
                    .weight(1f)
                    .clip(CircleShape)
                    .background(Bp.Surface3),
            ) {
                Box(Modifier.fillMaxWidth(fill).height(4.dp).background(Bp.Green))
            }
        }
    }
}

@Composable
private fun WelcomeStep() {
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        MeshArt(Modifier.align(Alignment.CenterHorizontally))
        SectionLabel("FestMesh")
        Text(
            buildAnnotatedString {
                append("Find your crew.\n")
                withStyle(SpanStyle(color = Bp.Green)) { append("No signal needed.") }
            },
            style = HeroTitle,
            color = Bp.Label,
        )
        Text(
            "When the network dies in the crowd, phones pass small encrypted messages to each other, " +
                "phone to phone, so your crew stays on the map.",
            style = MaterialTheme.typography.bodyLarge,
            color = Bp.Label2,
        )
        Spacer(Modifier.height(4.dp))
        FeatureRow(FmIcons.Pin, "Your crew on the festival map")
        FeatureRow(FmIcons.Chat, "Chat and meet up, fully offline")
        FeatureRow(FmIcons.Lock, "Encrypted. Only your crew can read it")
    }
}

@Composable
private fun ProfileStep(
    name: String,
    onName: (String) -> Unit,
    colorIndex: Int,
    onColor: (Int) -> Unit,
) {
    val focus = LocalFocusManager.current
    val color = Color(FriendPalette[colorIndex])
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Text("Who are you?", style = HeroTitle, color = Bp.Label)
        Text(
            "Your name and colour show up on your friends' maps.",
            style = MaterialTheme.typography.bodyLarge,
            color = Bp.Label2,
        )
        OutlinedTextField(
            value = name,
            onValueChange = onName,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Your name") },
            supportingText = { Text("${nameBytes(name)}/$NAME_MAX_BYTES", color = Bp.Label3) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            textStyle = MaterialTheme.typography.titleLarge,
            shape = BpShapes.Small,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Bp.Label,
                unfocusedTextColor = Bp.Label,
                focusedContainerColor = Bp.Surface2,
                unfocusedContainerColor = Bp.Surface2,
                focusedBorderColor = Bp.Green,
                unfocusedBorderColor = Bp.Edge2,
                focusedLabelColor = Bp.Green,
                unfocusedLabelColor = Bp.Label3,
                cursorColor = Bp.Green,
            ),
        )

        SectionLabel("Your colour")
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FriendPalette.indices.chunked(4).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { i -> ColorSwatch(Color(FriendPalette[i]), selected = i == colorIndex, onClick = { onColor(i) }) }
                }
            }
        }

        SectionLabel("How friends see you")
        Row(
            Modifier
                .fillMaxWidth()
                .clip(BpShapes.Card)
                .background(Bp.Surface2)
                .border(1.dp, Bp.Edge, BpShapes.Card)
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FriendAvatar(name.ifBlank { "?" }, color, size = 48.dp)
            Column {
                Text(name.ifBlank { "Your name" }, style = MaterialTheme.typography.titleMedium, color = if (name.isBlank()) Bp.Label3 else Bp.Label)
                Text("just now · direct", style = MaterialTheme.typography.bodySmall, color = Bp.Label2)
            }
        }
    }
}

@Composable
private fun AccessStep(granted: Boolean) {
    val context = LocalContext.current
    var locationOn by remember { mutableStateOf(true) }
    // Re-check every time the user comes back (e.g. after flipping the Location toggle).
    LifecycleResumeEffect(Unit) {
        locationOn = isLocationOn(context)
        onPauseOrDispose { }
    }

    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Text(
            buildAnnotatedString {
                append("Switch on\n")
                withStyle(SpanStyle(color = Bp.Green)) { append("the mesh") }
            },
            style = HeroTitle,
            color = Bp.Label,
        )
        Text(
            "FestMesh needs a few permissions to reach the phones around you. Nothing goes to a server. There isn't one.",
            style = MaterialTheme.typography.bodyLarge,
            color = Bp.Label2,
        )
        AccessRow(FmIcons.Mesh, "Nearby devices", "Bluetooth and Wi-Fi find phones around you and pass messages along.")
        AccessRow(FmIcons.Locate, "Location", "Puts you on the map. Android also needs it to scan for nearby phones.")
        AccessRow(FmIcons.Bell, "Notifications", "Know when your crew shares a spot or needs help.")
        AccessRow(FmIcons.Scan, "Camera", "Only to scan a crew QR code. We'll ask when you do.")

        if (granted) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(FmIcons.Check, contentDescription = null, tint = Bp.Green)
                Text("Access granted", style = MaterialTheme.typography.titleSmall, color = Bp.Green)
            }
        }
        if (!locationOn) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(BpShapes.Card)
                    .background(Bp.Surface2)
                    .border(1.dp, Bp.Edge2, BpShapes.Card)
                    .padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(FmIcons.Sos, contentDescription = null, tint = Bp.Label)
                Text(
                    "Location is switched off. Turn it on in quick settings, or nearby phones can't be found.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Bp.Label,
                )
            }
        }
    }
}

@Composable
private fun FeatureRow(icon: ImageVector, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBubble(icon)
        Text(text, style = MaterialTheme.typography.titleMedium, color = Bp.Label)
    }
}

@Composable
private fun AccessRow(icon: ImageVector, title: String, why: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        IconBubble(icon)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Bp.Label)
            Text(why, style = MaterialTheme.typography.bodyMedium, color = Bp.Label2)
        }
    }
}

@Composable
private fun IconBubble(icon: ImageVector) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Bp.Green.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Bp.Green, modifier = Modifier.size(22.dp))
    }
}

/** Night Glass onboarding headline: big, extra-bold, sentence case. */
private val HeroTitle
    @Composable get() = MaterialTheme.typography.headlineLarge.copy(fontSize = 38.sp, lineHeight = 42.sp, letterSpacing = (-0.5).sp)

/** Phones as pins, passing messages along dashed links: what "mesh" means, in one picture. */
@Composable
private fun MeshArt(modifier: Modifier = Modifier) {
    val nodes = listOf(
        Offset(60f, 70f) to Bp.Green, Offset(170f, 30f) to Color(0xFF35D0FF), Offset(280f, 80f) to Color(0xFFFF9F43),
        Offset(120f, 150f) to Color(0xFFA78BFA), Offset(240f, 160f) to Bp.Green,
    )
    val links = listOf(0 to 1, 1 to 2, 0 to 3, 1 to 3, 3 to 4, 2 to 4, 1 to 4)
    Canvas(modifier.size(width = 300.dp, height = 168.dp).semantics { contentDescription = "Phones passing messages to each other" }) {
        val k = size.width / 340f // drawn on a 340 x 190 grid
        links.forEach { (a, b) ->
            drawLine(Color.White.copy(alpha = 0.22f), nodes[a].first * k, nodes[b].first * k, strokeWidth = 1.5f * k, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f * k, 5f * k)))
        }
        nodes.forEachIndexed { i, (p, c) ->
            val r = (if (i == 0) 18f else 14f) * k
            drawCircle(Color.Black, r, p * k)
            drawCircle(c, r, p * k, style = Stroke(width = 3.5f * k))
            if (i == 0) drawCircle(c, 6f * k, p * k)
        }
    }
}

private fun isLocationOn(context: Context): Boolean {
    val lm = context.getSystemService(LocationManager::class.java) ?: return false
    return LocationManagerCompat.isLocationEnabled(lm)
}
