package com.festmesh.model

/**
 * Festival offers and notices, signed by the organisers. Shared contract (A + B, Dec 13): add-only.
 *
 * Why: the dashboard sees a bar standing empty while another has a queue. The control room sends
 * "Bar 7: 2-for-1 for 15 min" (or a safety notice: "Arena full, use Gate C") to every phone over the
 * mesh. It sells capacity that would sit idle, spreads the crowd, sponsors can buy the slots, and the
 * dashboard proves the effect from the anonymous crowd counts at that place before and after.
 *
 * How (A builds the mesh side, mesh/Offers.kt):
 *  - Sent from the control-room phone (a staff phone that scanned the control-room QR, which also
 *    holds the organiser key): POST /offer on its web server, or MeshApi.sendOffer.
 *  - Signed with the organiser key (ECDSA P-256, crypto/OrganiserCrypto.kt), not encrypted: every
 *    phone checks the signature against the public key in the app, relays it and keeps it for late
 *    arrivals. Forged offers are dropped and not relayed.
 *  - With an area (placeId + radiusM), phones further away than radiusM from that place relay it
 *    but don't show it. Phones with no position yet show it.
 *  - AppState.offers holds the valid ones this phone should show, newest first; expired ones are
 *    removed by the mesh within a minute. B shows them (card, notification); no MeshEvent subtype.
 *
 * Web server (staff phone, X-Pair-Code header like /state):
 *  POST /offer  body JSON: { "kind": "OFFER"|"NOTICE", "title": "...", "text": "...",
 *                            "placeId": "bar-7" | null, "radiusM": 150 | null,
 *                            "sponsor": "Jägermeister" | null, "minutes": 15 }
 *               -> 200 {"ok":true,"id":"<offer id>"} | 403 not the control-room phone | 400 bad input
 *               | 429 at most one every 30 s
 *  GET /state   adds "organiser": true|false (this phone can send) and
 *               "offers": [ { "id", "kind", "title", "text", "placeId", "radiusM", "sponsor",
 *                             "sentAt", "validUntil" } ]  (every offer this phone sent or received
 *               in the last 24 h, for the dashboard's before/after footfall)
 */
enum class OfferKind { OFFER, NOTICE }

data class FestivalOffer(
    val id: Long,              // msgId of the first send; stable, use as list key
    val kind: OfferKind,
    val title: String,         // max 40 characters
    val text: String,          // max 140 characters
    val placeId: String?,      // Landmark.id the offer is about / centred on, or null = whole festival
    val radiusM: Int?,         // with placeId: only phones within this distance show it
    val sponsor: String?,      // "presented by", max 30 characters
    val sentAt: Long,          // unix seconds
    val validUntil: Long,      // unix seconds
)
