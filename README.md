# FestMesh

Find your friends at a festival with no phone signal. Phones relay small encrypted packets to each other over Bluetooth/Wi-Fi (Google Nearby Connections), so your group can see each other on the festival map, share "I'm here", and chat offline.

## Team split (2 people)

**Full rules for both people and their AI agents are in [CLAUDE.md](CLAUDE.md).** In short:

| Person | Owns | Folders / files |
| --- | --- | --- |
| **A – mesh** | Nearby link, relay rules, encryption, GPS, foreground service, permissions, simulator page | `mesh/` (not `FakeFriends.kt`), `crypto/`, `location/`, `ui/screens/MeshDebugScreen.kt`, `MainActivity.kt`, `AndroidManifest.xml`, `simulator/` |
| **B – app + pitch** | Map, chat, group/QR, notifications, slides | `ui/` (not `MeshDebugScreen.kt`), `map/`, `notify/`, `mesh/FakeFriends.kt`, `res/`, `assets/`, `pitch/` |
| Shared contract | Changed only by adding, after both agree, in its own small commit | `model/`, `state/AppState.kt`, `mesh/MeshApi.kt` signatures, Gradle files, `README.md`, `CLAUDE.md` |

UI → mesh goes through `MeshApi`; mesh → UI goes through `AppState` (StateFlows + `events`). Person B can build every screen before the mesh works: turn on **Mesh tab → Fake friends**.

## Order of work

1. **A:** two phones exchange "hello" over Nearby in airplane mode (by hour 4, the riskiest part). If it fails, write a UDP-over-local-Wi-Fi transport behind the same `MeshTransport` interface.
2. **B:** festival map on a Canvas, GPS → pixel via `MapProjection`, pins from fake friends.
3. **A:** packets + AES-GCM + `Router`. **B:** group QR + chat.
4. Tap-to-share "I'm here" + notifications, meeting points, live-sharing toggle.
5. Simulator, polish, backup demo video, rehearse.

## Setup

1. Open this folder in **Android Studio** (File → Open → `festmesh`). Let Gradle sync; accept any suggested SDK installs.
2. On each test phone: enable Developer options → USB debugging. You need at least 3 Android phones for the multi-hop demo.
3. Run the `app` configuration. Grant **all** permissions when asked (the Mesh tab shows if any are missing).
4. Simulator: open `simulator/index.html` in a browser.

Festival map: save it as `app/src/main/assets/festival_map.png` and set 3 reference points in `map/MapProjection.kt`.

## Git workflow

- `andrei` (mesh) and `eva` (app + pitch) branches; `main` only receives merges and always builds.
- Merge your branch into `main` when a feature works (at least every 2-3 hours), after first merging `origin/main` into your branch. Full steps in [CLAUDE.md](CLAUDE.md).

## Project map

```
app/src/main/java/com/festmesh/
  MainActivity.kt         permissions + app entry
  model/                  Packet format, shared data classes   (shared contract)
  state/AppState.kt       StateFlows: mesh writes, UI reads     (shared contract)
  mesh/                   MeshTransport, NearbyTransport, Router, MeshService, FakeFriends
  crypto/GroupCrypto.kt   AES-GCM, group key, QR string
  location/               GPS / demo-mode position
  map/MapProjection.kt    GPS <-> map pixels (3 reference points)
  notify/Notifier.kt      local "I'm here" / meet / SOS notifications
  ui/                     Compose screens: Map, Chat, Group, Mesh debug
simulator/index.html      crowd-scale flooding simulator + organiser heatmap
```
