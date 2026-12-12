package com.festmesh.ui.screens

import androidx.compose.ui.draw.clip
import com.festmesh.ui.theme.ButtonTextSmall
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.alpha
import com.festmesh.ui.model.Outbox
import androidx.compose.ui.text.style.TextAlign
import com.festmesh.ui.components.PulseDot
import com.festmesh.ui.theme.FmIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.festmesh.map.MapSpot
import com.festmesh.map.Venue
import com.festmesh.mesh.MeshApi
import com.festmesh.model.ChatMessage
import com.festmesh.model.GeoPoint
import com.festmesh.model.MeetPoint
import com.festmesh.notify.Notifier
import com.festmesh.state.AppState
import com.festmesh.ui.components.FriendAvatar
import com.festmesh.ui.components.PillButton
import com.festmesh.ui.components.PillSize
import com.festmesh.ui.components.PillVariant
import com.festmesh.ui.components.SectionLabel
import com.festmesh.ui.components.Tag
import com.festmesh.ui.model.Alerts
import com.festmesh.ui.model.Nav
import com.festmesh.ui.model.ageLabel
import com.festmesh.ui.model.cleanText
import com.festmesh.ui.model.hopsLabel
import com.festmesh.ui.model.nameBytes
import com.festmesh.ui.model.nowSeconds
import com.festmesh.ui.model.rememberNowSeconds
import com.festmesh.ui.theme.Bp
import com.festmesh.ui.theme.BpShapes
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The mesh carries at most 140 characters; we count bytes so emoji / diacritics can't overflow. */
const val CHAT_MAX_BYTES = 140

/** Only the latest lines are drawn; older ones stay in memory until the mesh side prunes them. */
private const val SHOWN_MAX = 300

private val QuickReplies = listOf("On my way", "Where are you?", "At the bar", "Battery low", "Wait for me")

/**
 * Crew chat: one timeline with messages, "meet ASAP" requests (with who's coming) and SOS alerts.
 * Everything is encrypted with the crew key and travels phone to phone; nothing touches a server.
 * Texts and names come from other phones, so everything shown is cleaned (no control characters,
 * length-capped).
 */
@Composable
fun ChatScreen() {
    val messages by AppState.messages.collectAsStateWithLifecycle()
    val meets by AppState.meetPoints.collectAsStateWithLifecycle()
    val acks by AppState.acks.collectAsStateWithLifecycle()
    val sos by Alerts.sos.collectAsStateWithLifecycle()
    val unsent by Outbox.unsent.collectAsStateWithLifecycle()
    val friends by AppState.friends.collectAsStateWithLifecycle()
    val me by AppState.me.collectAsStateWithLifecycle()
    val group by AppState.group.collectAsStateWithLifecycle()
    val stats by AppState.meshStats.collectAsStateWithLifecycle()
    val myPos by AppState.myPosition.collectAsStateWithLifecycle()
    val now = rememberNowSeconds(15_000)
    val myId = me?.senderId
    var meetUp by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val venue = remember { runCatching { Venue.cached(context) }.getOrNull() }

    // While the chat is on screen: no message notifications, and clear the one already shown.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) { Nav.chatVisible = true; Notifier.clearChat() }
            if (e == Lifecycle.Event.ON_PAUSE) Nav.chatVisible = false
        }
        lifecycle.addObserver(obs)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) { Nav.chatVisible = true; Notifier.clearChat() }
        onDispose { lifecycle.removeObserver(obs); Nav.chatVisible = false }
    }

    val items = remember(messages, meets, sos) {
        (messages.map { Item.Msg(it) } + meets.map { Item.Meet(it) } + sos.map { Item.Sos(it) })
            .sortedBy { it.time }
            .takeLast(SHOWN_MAX)
    }
    val list = rememberLazyListState()
    // Keyed on the newest item, not the count: once the list is capped at SHOWN_MAX the count stops changing.
    LaunchedEffect(items.lastOrNull()?.key) { if (items.isNotEmpty()) list.animateScrollToItem(items.lastIndex) }

    fun nameOf(id: Int): String = when (id) {
        myId -> "You"
        else -> friends[id]?.name ?: "Friend"
    }
    fun colorOf(id: Int): Color = when (id) {
        myId -> me?.colorArgb?.let { Color(it) } ?: Bp.Green
        else -> friends[id]?.colorArgb?.let { Color(it) } ?: fallbackColor(id)
    }

    Column(Modifier.fillMaxSize().background(Bp.Bg).imePadding()) {
        // Header: crew name, the crew's faces, and whether anything is in range right now.
        Row(
            Modifier.padding(12.dp).fillMaxWidth()
                .background(Bp.GlassFill, BpShapes.Card).border(1.dp, Bp.GlassEdge, BpShapes.Card)
                .padding(start = 18.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    cleanText(group?.name ?: "No crew yet", 32),
                    color = Bp.Label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, maxLines = 1,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PulseDot(alive = stats.neighbours > 0, modifier = Modifier.size(8.dp))
                    Text(
                        when (stats.neighbours) {
                            0 -> "No one in range · messages wait"
                            1 -> "1 phone in range"
                            else -> "${stats.neighbours} phones in range"
                        },
                        color = if (stats.neighbours == 0) Bp.Gold else Bp.Label2, style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            // Up to 4 overlapping avatars of the crew.
            Box {
                friends.values.sortedByDescending { it.timestamp }.take(4).forEachIndexed { i, f ->
                    FriendAvatar(
                        f.name, Color(f.colorArgb), size = 30.dp,
                        modifier = Modifier.padding(start = (i * 20).dp).border(2.dp, Bp.Surface2, CircleShape),
                    )
                }
            }
        }
        LazyColumn(
            state = list,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (items.isEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().padding(top = 64.dp, start = 32.dp, end = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(64.dp).background(Bp.GlassFill, CircleShape).border(1.dp, Bp.GlassEdge, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(FmIcons.Chat, contentDescription = null, tint = Bp.Green, modifier = Modifier.size(28.dp))
                        }
                        Spacer(Modifier.size(14.dp))
                        Text("No messages yet", color = Bp.Label, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.size(6.dp))
                        Text(
                            "Write to your crew even with zero signal. Only your crew can read it.",
                            color = Bp.Label3, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            items(items, key = { it.key }) { item ->
                Box(Modifier.animateItem()) { when (item) {
                    is Item.Msg -> MessageBubble(
                        item.m, mine = item.m.senderId == myId, color = colorOf(item.m.senderId), now = now,
                        unsent = unsent[item.m.msgId], onRetry = { Outbox.retry(item.m) },
                    )
                    is Item.Meet -> MeetCard(
                        p = item.p,
                        fromName = nameOf(item.p.senderId),
                        color = colorOf(item.p.senderId),
                        mine = item.p.senderId == myId,
                        answers = acks[item.p.msgId].orEmpty(),
                        myId = myId,
                        crewSize = friends.size,
                        nameOf = ::nameOf,
                        now = now,
                    )
                    is Item.Sos -> SosCard(item.s, now)
                } }
            }
        }

        Composer(
            canMeet = myPos != null,
            onSend = { Outbox.send(it) },
            onMeet = { myPos?.let { pos -> MeshApi.dropMeetPoint(pos, meetLabel(venue, pos)) } },
            onMeetUp = { meetUp = true },
        )
    }
    if (meetUp) MeetSheet(onSent = { meetUp = false }, onDismiss = { meetUp = false })
}

// ---------------------------------------------------------------------------------------------

private sealed interface Item {
    val time: Long
    val key: String

    data class Msg(val m: ChatMessage) : Item {
        override val time get() = m.timestamp
        override val key get() = "m${m.msgId}"
    }
    data class Meet(val p: MeetPoint) : Item {
        override val time get() = p.timestamp
        override val key get() = "p${p.msgId}"
    }
    data class Sos(val s: Alerts.Sos) : Item {
        override val time get() = s.receivedAt
        override val key get() = "s${s.receivedAt}${s.fromName}"
    }
}

@Composable
private fun MessageBubble(m: ChatMessage, mine: Boolean, color: Color, now: Long, unsent: String? = null, onRetry: () -> Unit = {}) {
    val text = cleanText(m.text, 400)
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom,
    ) {
        if (!mine) {
            FriendAvatar(cleanText(m.senderName, 20), color, size = 30.dp)
            Spacer(Modifier.size(8.dp))
        }
        Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
            Column(
                Modifier
                    .widthIn(max = 280.dp)
                    .then(if (unsent != null) Modifier.alpha(0.55f).clickable(role = Role.Button, onClick = onRetry) else Modifier)
                    .background(
                        if (mine) Bp.Green else Bp.Surface2,
                        RoundedCornerShape(20.dp, 20.dp, if (mine) 6.dp else 20.dp, if (mine) 20.dp else 6.dp),
                    )
                    .padding(horizontal = 15.dp, vertical = 10.dp),
            ) {
                if (!mine) Text(cleanText(m.senderName, 20), color = color, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Text(text, color = if (mine) Color.Black else Bp.Label, style = MaterialTheme.typography.bodyLarge)
            }
            Text(
                when {
                    unsent != null -> "Not sent · $unsent · tap to retry"
                    mine -> ageLabel(now, m.timestamp)
                    else -> "${ageLabel(now, m.timestamp)} · ${hopsLabel(m.hops)}"
                },
                color = if (unsent != null) Bp.Red else Bp.Label3, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun MeetCard(
    p: MeetPoint,
    fromName: String,
    color: Color,
    mine: Boolean,
    answers: Map<Int, String>,
    myId: Int?,
    crewSize: Int,
    nameOf: (Int) -> String,
    now: Long,
) {
    val others = answers.filterKeys { it != p.senderId }
    val coming = others.filterValues { it == "coming" }.keys
    val received = others.keys - coming
    val iAmComing = myId != null && answers[myId] == "coming"

    Column(
        Modifier.fillMaxWidth()
            .background(Bp.Gold.copy(alpha = 0.08f), BpShapes.Card)
            .border(1.dp, Bp.Gold.copy(alpha = 0.35f), BpShapes.Card)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FriendAvatar(if (mine) AppState.me.value?.name ?: fromName else fromName, color, size = 30.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    if (mine) "You asked to meet" else "$fromName wants to meet",
                    color = Bp.Label2, style = MaterialTheme.typography.labelMedium,
                )
                Text(cleanText(p.label, 60), color = Bp.Label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Tag(p.meetAt?.let { "at ${clock(it)}" } ?: "ASAP", color = Bp.Gold)
        }
        val status = buildList {
            if (coming.isNotEmpty()) add("${coming.joinToString { nameOf(it) }} on the way")
            if (received.isNotEmpty()) add("${received.size} got it")
            if (isEmpty()) add(if (mine) "Waiting for the crew to get it" else "Sent ${ageLabel(now, p.timestamp)}")
        }.joinToString(" · ")
        Text(
            if (mine && crewSize > 0) "$status  (${others.size}/$crewSize answered)" else status,
            color = if (coming.isNotEmpty()) Bp.Green else Bp.Label2, style = MaterialTheme.typography.bodySmall,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!mine) {
                PillButton(
                    if (iAmComing) "You're coming" else "On my way",
                    onClick = { MeshApi.answerMeet(p.msgId, coming = true) },
                    variant = PillVariant.GOLD, size = PillSize.S, enabled = !iAmComing,
                )
            }
            PillButton(
                "Show on map",
                onClick = {
                    Nav.showOnMap(
                        p.position, cleanText(p.label, 60),
                        (if (mine) "You asked" else "$fromName asked") + " · " + (p.meetAt?.let { "at ${clock(it)}" } ?: "ASAP"),
                        MapSpot.Kind.MEET,
                    )
                },
                variant = PillVariant.QUIET, size = PillSize.S,
            )
        }
    }
}

@Composable
private fun SosCard(s: Alerts.Sos, now: Long) {
    Column(
        Modifier.fillMaxWidth()
            .background(Bp.Red.copy(alpha = 0.14f), BpShapes.Card)
            .border(1.dp, Bp.Red, BpShapes.Card)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("SOS · ${cleanText(s.fromName, 20)} needs help", color = Bp.Red, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
        Text("Received ${ageLabel(now, s.receivedAt)}. Go there or tell festival staff.", color = Bp.Label2, style = MaterialTheme.typography.bodySmall)
        PillButton(
            "Show on map",
            onClick = { Nav.showOnMap(s.position, "SOS · ${cleanText(s.fromName, 20)}", "Needs help · ${ageLabel(nowSeconds(), s.receivedAt)}", MapSpot.Kind.SOS) },
            variant = PillVariant.DANGER, size = PillSize.S,
        )
    }
}

@Composable
private fun Composer(canMeet: Boolean, onSend: (String) -> Unit, onMeet: () -> Unit, onMeetUp: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    fun send(t: String) {
        val clean = cleanText(t, CHAT_MAX_BYTES).trim()
        if (clean.isNotEmpty()) onSend(clean)
    }

    Column(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuickChip("Meet up", Bp.Gold, onClick = onMeetUp)
            QuickChip("Meet at my spot", Bp.Label2, enabled = canMeet, onClick = onMeet)
            QuickReplies.forEach { q -> QuickChip(q, Bp.Label2, onClick = { send(q) }) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = cleanText(it, CHAT_MAX_BYTES) },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Message your crew") },
                supportingText = if (text.isNotEmpty()) { { Text("${nameBytes(text)}/$CHAT_MAX_BYTES", color = Bp.Label3) } } else null,
                maxLines = 4,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send(text); text = "" }),
                shape = BpShapes.Pill,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Bp.Label,
                    unfocusedTextColor = Bp.Label,
                    focusedContainerColor = Bp.GlassFill,
                    unfocusedContainerColor = Bp.GlassFill,
                    focusedBorderColor = Bp.Green,
                    unfocusedBorderColor = Bp.Edge2,
                    focusedPlaceholderColor = Bp.Label3,
                    unfocusedPlaceholderColor = Bp.Label3,
                    cursorColor = Bp.Green,
                ),
            )
            val canSend = text.isNotBlank()
            Box(
                Modifier.size(52.dp)
                    .background(if (canSend) Bp.Green else Bp.GlassFill, CircleShape)
                    .clickable(enabled = canSend) { send(text); text = "" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(FmIcons.Send, contentDescription = "Send", tint = if (canSend) Color.Black else Bp.Label3, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun QuickChip(text: String, color: Color, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        text,
        color = if (enabled) color else Bp.Label3,
        style = ButtonTextSmall,
        modifier = Modifier
            .clip(BpShapes.Pill)
            .background(Bp.GlassFill)
            .border(1.dp, if (enabled && color == Bp.Gold) color.copy(alpha = 0.6f) else Bp.Edge2, BpShapes.Pill)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

/** "Meet at Bar Central Stage" when a named place is within ~40 m, else "Meet at my spot". */
private fun meetLabel(venue: Venue?, pos: GeoPoint): String {
    val near = venue?.landmarks
        ?.map { it to distanceM(it.position, pos) }
        ?.filter { it.second <= 40f }
        ?.minByOrNull { it.second }
        ?.first
    return near?.let { cleanText("Meet at ${it.name}", 60) } ?: "Meet at my spot"
}

private fun distanceM(a: GeoPoint, b: GeoPoint): Float {
    val out = FloatArray(1)
    android.location.Location.distanceBetween(a.lat, a.lon, b.lat, b.lon, out)
    return out[0]
}

private fun clock(unixSec: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(unixSec * 1000))

/** Stable colour for someone we have no position (and so no colour) for yet. */
private fun fallbackColor(id: Int): Color {
    val palette = listOf(0xFFE24CF8, 0xFF4CC9F0, 0xFFFFC94D, 0xFFFF7A59, 0xFF7CFF6B)
    return Color(palette[Math.floorMod(id, palette.size)])
}
