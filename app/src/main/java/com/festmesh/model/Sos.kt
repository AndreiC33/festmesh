package com.festmesh.model

/**
 * SOS to festival staff + staff mode. Shared contract (agreed A + B, Dec 12): add-only.
 *
 * How it works (A builds the mesh side):
 *  - MeshApi.sendSos() still alerts my crew (MeshEvent.SosReceived, as before) AND sends a staff SOS.
 *  - The staff SOS is encrypted to the festival staff PUBLIC key built into the app
 *    (ECDH P-256 + HKDF-SHA256 + AES-GCM, one-time key per SOS). Every phone relays it,
 *    whatever crew it is in; only staff phones (private key from the staff QR) can read it.
 *  - The first staff phone that reads it sends back DELIVERED automatically; when staff tap
 *    "coming" (MeshApi.answerSos) it sends COMING. Receipts are encrypted with the same
 *    shared secret, so nobody else can fake "help is coming".
 */

/** Shared values for AppState.acks (answers to a MEET). */
object AckStatus {
    const val SEEN = "seen"
    const val COMING = "coming"
}

/** Where an SOS stands. Same enum on the sender side (AppState.mySos) and staff side (AppState.sosAlerts). */
enum class SosStatus { SENT, DELIVERED, COMING }

/** An SOS received by a staff phone (only while AppState.staffMode is true). */
data class SosAlert(
    val msgId: Long,
    val fromName: String,
    val position: GeoPoint,
    val timestamp: Long,      // unix seconds, when it was sent
    val hops: Int,            // as shown to the user (1 = direct neighbour)
    val status: SosStatus,    // DELIVERED when it arrives, COMING after answerSos()
    val accuracyM: Int? = null,
    val battery: Int? = null,
)

/** My own latest SOS (sender side): SENT -> DELIVERED (staff got it) -> COMING (staff on the way). */
data class MySos(
    val msgId: Long,
    val position: GeoPoint,
    val timestamp: Long,
    val status: SosStatus,
)

/**
 * Staff phone web server (A builds it; B builds the page). Runs only while staffMode is true,
 * on the phone's Wi-Fi address, port 8080. The laptop must be on the same Wi-Fi / hotspot.
 * No CORS headers: the phone serves the page itself.
 *
 *  GET  /                    -> app/src/main/assets/control/index.html (and /<file> -> assets/control/<file>)
 *  GET  /state               -> JSON below.                      Header required: X-Pair-Code: <code>
 *  POST /sos/<msgId>/coming  -> same as MeshApi.answerSos(msgId). Header required: X-Pair-Code: <code>
 *  Wrong or missing code -> 401.
 *
 *  /state JSON:
 *  { "now": 1765560000,                                   // unix seconds
 *    "staff": { "name": "Gate B", "lat": 44.1, "lon": 28.6 | null, "neighbours": 3 },
 *    "mesh":  { "sent": 12, "relayed": 40, "dropped": 2 },
 *    "sos":   [ { "msgId": "123456789", "fromName": "Ana", "lat": 44.1, "lon": 28.6,
 *                 "accuracyM": 12, "battery": 41, "timestamp": 1765559900, "hops": 3,
 *                 "status": "DELIVERED" } ] }             // msgId is a string (JS can't hold 64-bit ints)
 *  Added for the organiser dashboard (add-only): each sos entry also has "placeId" (or null),
 *  "sentAt", "receivedAt", "comingAt" (unix s, or null); top level has "siteTotal" (or null) and
 *  "crowd": [ { "placeId", "name", "phones", "updatedAt" } ].
 *  GET /history?since=<unix s> (pair code): the day's snapshots, one a minute, as a JSON array in
 *  the dashboard plan's snapshot shape (see mesh/History.kt). Kept 24 h, survives app restarts.
 */
data class StaffServer(
    val url: String?,        // e.g. "http://192.168.43.12:8080"; null = no Wi-Fi address yet
    val pairCode: String,    // 6 digits, shown on the staff screen, typed into the control page
)
