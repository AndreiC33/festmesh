package com.festmesh.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.festmesh.map.MapSpot
import com.festmesh.map.Venue
import com.festmesh.map.distanceMeters
import com.festmesh.model.OfferKind
import com.festmesh.model.SosStatus
import com.festmesh.state.AppState
import com.festmesh.ui.model.Nav
import com.festmesh.ui.theme.Bp
import com.festmesh.ui.theme.BpShapes
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * The newest signed festival offer or notice (AppState.offers, model/Offer.kt) as a card at the top
 * of the screen: gold for offers, red for safety notices. "Show on map" centres the map on the place.
 * Closing hides that one; expired ones disappear by themselves. On a staff phone an open SOS banner
 * takes the spot instead.
 */
/** Offers closed on this phone. Shared by every tab (each tab draws its own banner). */
private val closedOffers = MutableStateFlow<Set<Long>>(emptySet())

@Composable
fun BoxScope.OfferBanner() {
    val offers by AppState.offers.collectAsStateWithLifecycle()
    val staff by AppState.staffMode.collectAsStateWithLifecycle()
    val sos by AppState.sosAlerts.collectAsStateWithLifecycle()
    val me by AppState.myPosition.collectAsStateWithLifecycle()
    val hidden by closedOffers.collectAsStateWithLifecycle()
    var now by remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
    LaunchedEffect(Unit) { while (true) { delay(15_000); now = System.currentTimeMillis() / 1000 } }

    if (staff && sos.any { it.status != SosStatus.COMING }) return       // StaffSosBanner is showing
    val o = offers.firstOrNull { it.validUntil > now && it.id !in hidden } ?: return
    val notice = o.kind == OfferKind.NOTICE
    val accent = if (notice) Bp.Red else Bp.Gold

    val context = LocalContext.current
    val place = remember(o.placeId) {
        o.placeId?.let { id -> runCatching { Venue.cached(context) }.getOrNull()?.landmarks?.firstOrNull { it.id == id } }
    }
    val where = place?.let { lm ->
        val d = me?.let { distanceMeters(it, lm.position).toInt() }
        if (d == null) lm.name else "${lm.name} · $d m"
    }
    val left = ((o.validUntil - now + 59) / 60).coerceAtLeast(1)
    val meta = listOfNotNull(where, "$left min left", o.sponsor?.let { "presented by $it" }).joinToString(" · ")

    Column(
        Modifier
            .align(Alignment.TopCenter)
            .statusBarsPadding()
            .padding(12.dp)
            .fillMaxWidth()
            .clip(BpShapes.Card)
            .background(Bp.Surface2)
            .border(1.5.dp, accent, BpShapes.Card)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (notice) "FESTIVAL NOTICE" else "FESTIVAL OFFER",
                color = accent,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Black,
                modifier = Modifier.weight(1f),
            )
            Text(
                "✕",
                color = Bp.Label2,
                modifier = Modifier.clip(CircleShape).clickable { closedOffers.update { it + o.id } }.padding(6.dp),
            )
        }
        Text(o.title, color = Bp.Label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (o.text.isNotBlank()) Text(o.text, color = Bp.Label2, style = MaterialTheme.typography.bodyMedium)
        Text(meta, color = Bp.Label3, style = MaterialTheme.typography.bodySmall)
        if (place != null) {
            Box(
                Modifier.fillMaxWidth().clip(BpShapes.Pill).background(accent)
                    .clickable { Nav.showOnMap(place.position, place.name, o.title, MapSpot.Kind.MEET) }
                    .padding(vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) { Text("SHOW ON MAP", color = if (notice) Bp.Label else Bp.OnAccent, fontWeight = FontWeight.Black) }
        }
    }
}
