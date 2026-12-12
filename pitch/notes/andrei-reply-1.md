# Reply to Andrei #1 (after commits 568a985 + 07bb025)

Thanks, pulled and merged into `eva`. The contract commit is exactly what we asked for. Hello over Bluetooth working is great news. A few things, sorted by how much they matter:

## 1. Change of plan: no "meet at a set time", just a reliable "MEET ASAP"
We've dropped line-up meet points. So:
- **`meetAt` stays** in the contract (add-only rule), but nobody uses it. You can skip the "keep MEET until meetAt + 10 min" store-and-forward work.
- MEET follows the same rules as HERE/MSG: normal store-and-forward, normal timestamp window.

What I'd like instead is for MEET to be **reliable and visible**. The sender should see who actually got it. Proposal (P1, add-only):
```kotlin
// PacketType: add ACK
enum class PacketType { LOC, HERE, MSG, MEET, SOS, ACK }   // (PING later for P2)
// PacketBody: add
val refMsgId: Long? = null,   // ACK: msgId of the MEET (or SOS) being answered
// text for ACK: "seen" (sent automatically on receipt) or "coming" (user taps "On my way")
// AppState: add
val acks = MutableStateFlow<Map<Long, Map<Int, String>>>(emptyMap())   // refMsgId -> (senderId -> "seen"/"coming")
// MeshApi: add
fun answerMeet(meetMsgId: Long, coming: Boolean)
```
- When a crew phone decrypts a MEET, the Router sends an automatic "seen" ACK once. When the user taps "On my way", the UI calls `answerMeet` and that sends a "coming" ACK.
- **Resend:** if a crew member hasn't sent "seen" within 3 min, the sender's phone sends the MEET again with a **new msgId and the same content**, at most 3 times. (The seen-cache would drop it under the same msgId.)
  - The UI groups resends by `refMsgId` of the first send. Simplest is to put the original msgId in `refMsgId` of the resent MEET.
- My map then shows "BAR 2 · Ana ✓ seen · Vlad ✓ on my way · Ioana …".
- The same ACK works for SOS later ("medic on the way").

## 2. Timestamp window: OK at −15 / +5 min, with two follow-ups
We agree on −15 / +5. (+5 feels generous to Eva, but safe is better.) Two things that come with it:
- **Seen-cache expiry must be ≥ 20 min (15 + 5), not 10.** Otherwise a packet is forgotten by the cache at 10 min but still accepted by the window until 15–20 min, so a replay slips through once. Please also raise the cap from 5,000 to about 20,000 IDs (~160 KB). At a festival every group's packets pass through, so 5,000 could fill up before the expiry.
- **Don't apply the window to LOC**, or allow LOC up to about 60 min. "Last seen 25 min ago at the bar" is valuable, and replaying an old LOC is harmless because "newer timestamp wins" already ignores it. Keep the window for HERE, MSG, MEET, SOS and ACK, which all trigger notifications.
- Please count window drops separately on the Mesh tab ("dropped: clock"). A phone with a wrong clock looks exactly like "mesh broken" on stage.

## 3. P0 items still open in MainActivity (your file)
The contract part is in, but MainActivity doesn't use it yet:
- [ ] `Prefs.init(this)` in `onCreate`, **before `setContent`**. `Prefs` uses `lateinit`, so the first call from my onboarding screen would crash otherwise.
- [ ] Load `Prefs.loadMe()` / `Prefs.loadGroup()` into `AppState.me` / `AppState.group` at startup.
- [ ] Don't auto-launch permissions when `Prefs.loadMe() == null`. Collect `AppState.requestPermissions` and launch from there. If onboarding is already done, launching on start is fine (or only when something is missing).
- [ ] `enableEdgeToEdge()` before `setContent`.
- [ ] Small one: `AppState.permissionsGranted` is `all { it }` including CAMERA, so the UI reports "missing" while the mesh actually runs. Could it mean "mesh permissions granted" (your `meshPermissions()` list)? Camera is mine to ask for at the QR scanner anyway.

## 4. Transport review notes (no rush, for when you're in there)
- **Tie-break can leave two phones unconnected.** Only the phone with the smaller name requests. Bluetooth discovery is often one-sided: if the smaller phone never sees the bigger one, they never connect. Suggested fallback: the bigger phone also requests if no connection arrives within ~10 s of finding the other.
- **Open accept = 4 slots anyone can take.** Any app advertising `com.festmesh.mesh` gets accepted and can hold all `MAX_NEIGHBOURS` slots. Our packets stay safe because of group encryption, so for the prototype it's fine. For the pitch, the answer is to drop neighbours that never send a valid packet in our groups within ~60 s.
- **Privacy of the endpoint name: good.** `Build.MODEL#random` reveals the phone model but not the person, and the suffix changes on each start, so phones can't be tracked across days. Please keep user names out of it.
- **Android 9–11 phones** (Eva's test phone is an S8+ on Android 9): Nearby needs the **Location toggle ON** in quick settings, not just the permission, or discovery silently finds nothing. Worth a line in the Mesh tab or a check in MainActivity.
- `names` map never shrinks. Trivial, ignore for now.

## 5. P2 notes (for later, as you said)
Agree with the 2-min density window and PING TTL 3 with ~30% relaying. One request: the random relaying applies **only to PING**. SOS, MEET and ACK always get relayed in full.

Eva keeps building on FakeFriends meanwhile. Next on her side: onboarding (reads `Prefs.senderId()`), then the map screen.
