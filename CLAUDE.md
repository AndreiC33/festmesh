# FestMesh – rules for AI agents (and humans)

Two people build this app in parallel during a 24h hackathon, each with their own AI agent.
The rules below exist so the two sides NEVER edit the same file at the same time.

## Who am I working for?

Each person creates a git-ignored `CLAUDE.local.md` in the repo root containing one line:
`I am person A (mesh)` or `I am person B (app + pitch)`.
If that file is missing, ASK the human which person they are before editing anything.

## File ownership

Paths are relative to `app/src/main/java/com/festmesh/` unless they start with `app/` or another top-level folder.

| Owner | Files |
| --- | --- |
| **A – mesh** | `mesh/` (except `FakeFriends.kt`), `crypto/`, `location/`, `ui/screens/MeshDebugScreen.kt` (the Mesh tab), `MainActivity.kt`, `app/src/main/AndroidManifest.xml` |
| **B – app + pitch** | `ui/` (except `screens/MeshDebugScreen.kt`), `map/`, `notify/`, `mesh/FakeFriends.kt`, `app/src/main/res/`, `app/src/main/assets/`, `simulator/`, `pitch/` |
| **Shared contract** | `model/`, `state/` (`AppState.kt`, `Prefs.kt`), the signatures in `mesh/MeshApi.kt`, `build.gradle.kts`, `app/build.gradle.kts`, `settings.gradle.kts`, `gradle.properties`, `README.md`, `CLAUDE.md` |

- Only edit files your person owns.
- Need something in the other person's files? Don't edit them. Tell your human what you need, and they ask the teammate.
- Shared contract files: only ADD things (a new field with a default value, a new StateFlow, a new function). Never rename, remove or change the type of anything existing. Before editing one, tell your human; commit that change ALONE in a small commit and push it immediately.
- Never reformat, reorder imports in, or "clean up" files you didn't need to change.
- Never upgrade Gradle, AGP, Kotlin or library versions, and never rename packages or move files.

## How the two sides talk

- Mesh -> UI: A's code writes `AppState` StateFlows (friends, messages, meetPoints, meshStats) and emits one-off `AppState.events` (`MeshEvent`). B's screens and Notifier only collect.
- UI -> mesh: B's code calls `MeshApi` (`sendMessage`, `shareHere`, `dropMeetPoint`, `sendSos`). Never call Router or NearbyTransport from UI code.
- Position: A's `LocationProvider` writes `AppState.myPosition` in GPS mode. In DEMO mode, B's map screen writes it from taps.
- UI work without a second phone: Mesh tab -> "Fake friends".

## Git: two branches + main

- `andrei` = person A's branch, `eva` = person B's branch. Work and commit ONLY on your person's branch.
- `main` = the version that always builds and runs. Nobody commits on `main` directly; it only receives merges.
- Commit small and often on your branch, and push it (`git push`) at least every hour so nothing is lost.
- Commit messages start with the area: `mesh: ...`, `ui: ...`, `map: ...`, `contract: ...`.

Merging your work into main (when a feature works, and at least every 2-3 hours):

1. On your branch: `git fetch origin`, then `git merge origin/main` (bring in the teammate's merged work first).
2. Build (`./gradlew assembleDebug`, or `gradlew.bat assembleDebug` on Windows) and fix anything in YOUR files.
3. `git checkout main`, `git pull`, `git merge <your branch>`, build again, `git push`.
4. `git checkout <your branch>` and keep working.
5. Tell your human to let the teammate know main has new work, so they merge `origin/main` into their branch.

Rules:

- Never merge the teammate's branch directly; their work reaches you only through `main`.
- Shared contract changes (see File ownership): commit them alone, merge to `main` right away (steps 1-4), and tell your human so the teammate picks them up.
- Use merge, not rebase, on pushed branches. Never force-push, never rewrite history.
- Never commit `local.properties`, `.idea/` or `CLAUDE.local.md`.
- If a merge hits a conflict in a file you don't own, stop and tell your human; don't resolve it yourself.

## Project facts

- Kotlin + Jetpack Compose, minSdk 26, Google Nearby Connections (`Strategy.P2P_CLUSTER`) for the offline link.
- Plan and packet format: see README.md and the comments at the top of each file.
- Test the mesh on real phones only: the Android emulator has no real Bluetooth.
