package com.festmesh.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.festmesh.map.Landmark
import com.festmesh.map.PlaceSearch
import com.festmesh.map.Venue
import com.festmesh.map.distanceLabel
import com.festmesh.map.distanceMeters
import com.festmesh.model.Friend
import com.festmesh.model.GeoPoint
import com.festmesh.ui.components.FriendAvatar
import com.festmesh.ui.components.Tag
import com.festmesh.ui.model.ageLabel
import com.festmesh.ui.model.freshness
import com.festmesh.ui.theme.Bp
import com.festmesh.ui.theme.BpShapes

/**
 * Expanded search: a pill field across the top plus a short results panel (at most ~5 rows
 * visible, scrolls for more). Before typing it offers quick categories (nearest first).
 * Collapses on back, on the arrow, or when a result is picked. Friends match by name too.
 */
@Composable
fun MapSearchPanel(
    venue: Venue,
    me: GeoPoint?,
    friends: List<Friend>,
    now: Long,
    onPickPlace: (Landmark) -> Unit,
    onPickFriend: (Friend) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onClose)
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<PlaceSearch.Category?>(null) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { focus.requestFocus() }

    val placeHits = remember(query, category, me) {
        when {
            query.isNotBlank() -> PlaceSearch.search(venue, query, me, limit = 12)
            category != null -> PlaceSearch.byCategory(venue, category!!, me, limit = 12)
            else -> emptyList()
        }
    }
    val friendHits = remember(query, friends) {
        val q = PlaceSearch.norm(query)
        if (q.isEmpty()) emptyList() else friends.filter { PlaceSearch.norm(it.name).split(' ').any { w -> w.startsWith(q) } }
    }

    fun done(action: () -> Unit) {
        keyboard?.hide()
        action()
        onClose()
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // The field
        Row(
            Modifier.fillMaxWidth().background(Bp.Surface, BpShapes.Pill).border(1.dp, Bp.Green.copy(alpha = 0.7f), BpShapes.Pill)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconCircle(onClick = { keyboard?.hide(); onClose() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close search", tint = Bp.Label)
            }
            Box(Modifier.weight(1f).padding(horizontal = 6.dp), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(category?.let { "${it.title}, nearest first" } ?: "Search places or friends", color = Bp.Label3, style = MaterialTheme.typography.bodyLarge)
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it.take(40); if (it.isNotEmpty()) category = null },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Bp.Label),
                    cursorBrush = SolidColor(Bp.Green),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        val first = friendHits.firstOrNull()
                        when {
                            first != null -> done { onPickFriend(first) }
                            placeHits.isNotEmpty() -> done { onPickPlace(placeHits.first().landmark) }
                            else -> keyboard?.hide()
                        }
                    }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            if (query.isNotEmpty() || category != null) {
                IconCircle(onClick = { query = ""; category = null; focus.requestFocus() }) {
                    Icon(Icons.Filled.Close, contentDescription = "Clear", tint = Bp.Label2, modifier = Modifier.size(18.dp))
                }
            }
        }

        // Quick categories (always one tap away, also after typing)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlaceSearch.Category.entries.forEach { c ->
                val on = c == category && query.isEmpty()
                Text(
                    c.title,
                    color = if (on) Color.Black else Bp.Label,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier
                        .background(if (on) Bp.Green else Bp.Surface.copy(alpha = 0.95f), BpShapes.Pill)
                        .border(1.dp, if (on) Bp.Green else Bp.Edge2, BpShapes.Pill)
                        .clickable { query = ""; category = if (on) null else c; keyboard?.hide() }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }

        // Results
        val any = friendHits.isNotEmpty() || placeHits.isNotEmpty()
        if (any || query.isNotBlank()) {
            Box(Modifier.fillMaxWidth().background(Bp.Surface.copy(alpha = 0.97f), RoundedCornerShape(18.dp)).border(1.dp, Bp.Edge, RoundedCornerShape(18.dp))) {
                if (!any) {
                    Text(
                        "Nothing called \"${query.trim()}\". Try a number from the map (12), a letter (A) or a word like toilets.",
                        color = Bp.Label2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp),
                    )
                } else {
                    LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        items(friendHits, key = { "f${it.senderId}" }) { f ->
                            ResultRow(
                                leading = { FriendAvatar(f.name, Color(f.colorArgb), size = 36.dp, fresh = freshness(now, f.timestamp)) },
                                title = f.name,
                                detail = listOfNotNull("Friend", "seen ${ageLabel(now, f.timestamp)}", me?.let { distanceLabel(distanceMeters(it, f.position)) }).joinToString(" · "),
                                onClick = { done { onPickFriend(f) } },
                            )
                        }
                        items(placeHits, key = { "p${it.landmark.id}" }) { h ->
                            ResultRow(
                                leading = { PlaceBubble(h.landmark) },
                                title = h.landmark.name,
                                detail = listOfNotNull(h.landmark.type.label, h.distanceM?.let { distanceLabel(it) }).joinToString(" · "),
                                tag = if (h.nearest) "Nearest" else null,
                                onClick = { done { onPickPlace(h.landmark) } },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultRow(leading: @Composable () -> Unit, title: String, detail: String, onClick: () -> Unit, tag: String? = null) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        leading()
        Column(Modifier.weight(1f)) {
            Text(title, color = Bp.Label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, color = Bp.Label2, style = MaterialTheme.typography.bodySmall, maxLines = 1)
        }
        tag?.let { Tag(it, color = Bp.Green) }
    }
}

/** Same look as the bubble on the map ("12" on purple, "A" on pink). */
@Composable
private fun PlaceBubble(lm: Landmark) {
    val color = lm.color
    if (color != null && (lm.label != null || lm.icon != null)) {
        Box(Modifier.size(36.dp).background(color, CircleShape), contentAlignment = Alignment.Center) {
            Text(
                lm.label ?: lm.type.glyph, color = Color.White, fontWeight = FontWeight.Black,
                fontSize = if ((lm.label?.length ?: 1) >= 2) 13.sp else 16.sp,
            )
        }
    } else {
        Box(Modifier.size(36.dp).background(Bp.Surface3, CircleShape), contentAlignment = Alignment.Center) {
            Text(lm.type.glyph, fontSize = 18.sp)
        }
    }
}

@Composable
private fun IconCircle(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) { content() }
}
