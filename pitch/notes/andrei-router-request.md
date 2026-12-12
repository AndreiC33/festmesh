# To Andrei: what the UI side needs from the mesh side

Hi! Here's everything my side (app + pitch) needs from yours, sorted by priority. All contract changes are **add-only** (new fields with defaults, new flows, new enum values), so nothing you've written breaks. Pick who commits each contract change; whoever does it commits it alone and merges to main straight away, as CLAUDE.md says.

We've agreed 3 extra features: **smart meet point** (all on my side), **meet points tied to the line-up** (needs `meetAt`), and an **organiser/staff mode** (SOS to medics + anonymous crowd heatmap, which needs your Router to handle 2 groups). Eva also wants to review the protocol and security as we go, so please keep the comment at the top of each file up to date with the real wire format and crypto decisions, and push small commits.

---

## P0: needed for the basic demo

### 1. Saving across restarts (contract, new file)
Right now the group key, name and colour vanish when the app restarts, so the crew has to re-scan the QR. Proposal: a new `state/Prefs.kt` (shared contract) wrapping SharedPreferences:

```kotlin
object Prefs {
    fun init(context: Context)            // call from MainActivity.onCreate
    fun saveMe(me: Me); fun loadMe(): Me?
    fun saveGroup(g: Group?); fun loadGroup(): Group?   // key stored Base64
}
```
MainActivity loads both into `AppState` at startup. My Group screen calls `save*` when they change.
Security note: the key sits in app-private storage. That's fine for the prototype; EncryptedSharedPreferences would add a dependency, so skip it.

**Who picks `senderId`?** It must be random and stable per install (`SecureRandom().nextInt()`), created once and saved. I'll create it in onboarding unless you'd rather do it.

### 2. Model fields (contract, `model/Models.kt`)
```kotlin
// Friend: PacketBody already carries these, please copy them across in the Router
val battery: Int? = null,
val accuracyM: Int? = null,

// ChatMessage + MeetPoint: stable id for list keys, delete and expiry
val msgId: Long = 0,
```

### 3. Chat notifications (contract, `model/MeshEvent.kt`)
```kotlin
data class MessageReceived(val message: ChatMessage) : MeshEvent
```
Emit it for MSG packets that aren't from me. (My `when` blocks use `else`, so the new subtype won't break them.)

### 4. Permissions flow (your `MainActivity.kt`)
Right now permissions are requested the moment the app opens, with no explanation. I'm building an onboarding screen that explains why each one is needed. Could you:
- not launch the request in `onCreate` when onboarding isn't finished (`Prefs.loadMe() == null`);
- add `AppState.requestPermissions = MutableSharedFlow<Unit>(extraBufferCapacity = 1)` (contract). My onboarding emits on it, you collect it in MainActivity and call `permissionLauncher.launch(...)`. `AppState.permissionsGranted` stays as it is.

### 5. Edge-to-edge (your `MainActivity.kt`)
Please call `enableEdgeToEdge()` before `setContent`, so the black theme runs under the status and nav bars. I'll handle the insets in Compose.

### 6. Delivery details I rely on
- `AppState.friends`: newer `timestamp` wins, and `hops` = hops of the packet that delivered the newest position.
- `AppState.messages`: append, sorted by `timestamp`, no duplicates (`msgId`).
- `MeshApi.sendMessage` / `dropMeetPoint` keep adding the local copy immediately (as now), so the UI updates without waiting for the mesh.
- `MeshStats.neighbours` updated live: I show it in the map's status pill ("MESH · 3 nearby").

---

## P1: meet points tied to the line-up

### 7. Meet time travels in the packet (contract)
```kotlin
// PacketBody
val meetAt: Long? = null,      // unix seconds; null = "now"
// MeetPoint
val meetAt: Long? = null,
// MeshApi: new overload, the old signature stays
fun dropMeetPoint(position: GeoPoint, label: String, meetAt: Long?)
```
Please keep MEET packets in the store-and-forward queue until `meetAt + 10 min` (not just 10 min after sending), so someone who walks into range later still gets the meet point.

### 8. Live sharing for 1 hour (contract, `AppState`)
```kotlin
val liveSharingUntil = MutableStateFlow<Long?>(null)   // unix seconds, set when ONE_HOUR is picked
```
LocationProvider stops sending LOC after that time and sets `liveSharing` back to OFF. I show the countdown.

---

## P2: organiser / staff mode (pitch feature, the jury is the festival)

Idea: staff and medic phones run the same app in "staff mode" (they scan a staff QR). They act as relays, receive every SOS, and see an anonymous crowd-density heatmap.

### 9. Router handles 2 groups
- `AppState.staffGroup = MutableStateFlow<Group?>(null)` (contract).
- The Router accepts packets whose `groupTag` matches **either** my crew group **or** the staff group (decrypt with the matching key).
- A built-in **"festival" key** (hard-coded constant, see security note below) is used to *send* SOS and PING. Every phone can encrypt with it, but only staff-mode phones show what they decrypt.

### 10. SOS goes to the crew AND to medics
`MeshApi.sendSos()` sends **two** packets: one with the crew key (as now) and one with the festival key. Staff phones collect them into:
```kotlin
// contract
data class SosAlert(val msgId: Long, val fromName: String, val position: GeoPoint, val timestamp: Long, val hops: Int)
val sosAlerts = MutableStateFlow<List<SosAlert>>(emptyList())   // also filled for crew SOS
val staffMode = MutableStateFlow(false)
```
Also nice to have: `MeshApi.ackSos(msgId)` → staff reply "medic on the way", shown to the sender. Only if there's time.

### 11. Anonymous density PING
```kotlin
// contract: new enum value
enum class PacketType { LOC, HERE, MSG, MEET, SOS, PING }
// PacketBody for PING: only lat/lon rounded to a ~25 m grid cell; senderId = 0, no name
// AppState
val density = MutableStateFlow<Map<Long, Int>>(emptyMap())   // cellId -> phones seen in last 5 min
```
- Every phone sends a PING every 2 min, TTL 6, encrypted with the festival key.
- Staff phones count distinct PING `msgId`s per cell over a 5 min window and write `density`.
- To keep the traffic down: the store-and-forward queue keeps only the latest PING per cell, never a backlog.
- I draw the heatmap and also show it at crowd scale in the web simulator, so if P2 runs late, the pitch still has it.

---

## Security questions Eva wants to go through with you

1. **Header as AAD:** please pass `version | msgId | groupTag` as GCM associated data. Then a relay can't move a body under another header without breaking the tag. (`ttl`/`hops` change on every hop, so they can't be AAD. A relay can fake `hops`, which is acceptable.)
2. **Replays:** the seen-cache expires after 10 min, so an old packet could be replayed after that. Please drop HERE/SOS/MSG whose body `timestamp` is older than 15 min, or more than 2 min in the future.
3. **Nonce:** random 12 bytes per packet with a 128-bit key is fine at our volume. Just confirm it's never reused or derived from a counter that resets.
4. **Group tag:** 4 bytes of SHA-256(key) lets outsiders tell that two packets belong to the same group, but not who is in it. Fine for the prototype; we'll mention it in the pitch.
5. **Festival key in the APK:** anyone who unpacks the app can read SOS/PING packets sent with it. Prototype: acceptable, and PING carries no identity. Better version for the pitch: staff hold a **P-256 key pair**, the app ships only the public key, and SOS is encrypted with ECDH + AES-GCM, so only staff can read it (available on API 26 via `KeyAgreement`). Only if there's time.
6. **QR join link:** `festmesh://join?k=...` contains the key. Anyone who photographs the QR is in the group. I'll add a "Show QR" that hides after 60 s plus a warning in the UI.

---

## Summary checklist

| # | What | Type | Priority |
|---|---|---|---|
| 1 | `state/Prefs.kt` + load at startup | contract + MainActivity | P0 |
| 2 | `battery`, `accuracyM`, `msgId` fields | contract | P0 |
| 3 | `MeshEvent.MessageReceived` | contract | P0 |
| 4 | `requestPermissions` flow, no auto-request | contract + MainActivity | P0 |
| 5 | `enableEdgeToEdge()` | MainActivity | P0 |
| 6 | Router fills friends/messages/stats as described | mesh | P0 |
| 7 | `meetAt` + overload + longer store-and-forward | contract + mesh | P1 |
| 8 | `liveSharingUntil` | contract + location | P1 |
| 9–11 | staff group, SOS twice, PING + density | contract + mesh | P2 |
| S1–S2 | AAD + timestamp window | crypto/mesh | P0 (small) |

Until these land, I'll build everything against fake data (`FakeFriends`), so nothing on my side is blocked. Tell me if you'd rather change any names or signatures before you start.
