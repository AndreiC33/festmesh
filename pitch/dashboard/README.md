# FestMesh organiser dashboard: plan

A web dashboard for festival organisers that shows how many people are where, over the day, and
hands an AI agent the day's data at closing time so it can write a report with recommendations.
It runs in a laptop browser, connected to a FestMesh staff phone over the staff Wi-Fi, so it needs
no internet during the festival.

Status: plan, agreed between Eva and Andrei before building. Nothing here is built yet.

## Privacy: what the data is

Phones never send who they are or where they are. Each phone only says "one more phone is at
this place right now", using an anonymous ID that changes every 10 minutes, merged into small
counters (HyperLogLog sketches) that the mesh passes along. See `model/Crowd.kt` in the app.

So the dashboard gets **counts per place over time**, never a person's path. Every "flow" below is
worked out from how counts change. This is also what we promise in the pitch.

## Assumptions for the demo

- **One person = one phone, and every phone has FestMesh.** Phone counts are shown as people,
  with no correction factor.
- Counting error is about ±13% (64-register sketches).
- A phone counts towards the nearest place whose zone circle contains it (`Venue.zoneOf` in the
  app; circles go from 45 m for a stage down to 7 m for a food stall). Phones between places only
  count towards the site total.
- Place capacities are rough figures per type of place (stage 2,500, bar 300, food 100, toilets
  60...; `Crowds.capacity` in the app) until we have real ones.

## Data points

| # | Data point | How it's worked out | Limits |
|---|---|---|---|
| 1 | People per place and per area, % full | counts from the mesh; % against the place's capacity | ±13% |
| 2 | Total people on site | a site-wide counter every phone adds itself to | needs Andrei's site counter |
| 3 | Crush risk alert | % full plus people per m² in the zone circle, against crowd-safety density levels | the most important safety signal |
| 4 | Stage set curves | per set: build-up, peak, minutes until the crowd halves after the set ends | needs set times (`lineup.json`) |
| 5 | Queue estimates (bars, food, toilets) | people at the place ÷ how many it serves per minute (Little's law) | service rate per type is a guess |
| 6 | SOS stats | count per place and hour; time to "staff received" and to "on the way"; hops | data the staff phones already have |
| 7 | Data freshness ("dark zones") | how old each place's latest count is | old data = poor mesh coverage there |
| 8 | Unusual crowds | count far above the place's own last 30 minutes (z-score) | can flag an incident early |
| 9 | Sponsor stand visitors | counts at partner and fashion stands, per hour | IDs change every 10 min, so it's visits, not unique people; a sellable report |
| 10 | Crowd draw per artist | peak and average at the stage during each set | needs `lineup.json` |
| 11 | End-of-day report | an AI agent reads the day's summary and writes findings and recommendations (e.g. "add toilets near the Arena from 22:00") | needs internet at the end of the day only |

Left out on purpose: a crowd forecast, and filling/emptying rates as a separate data point.

## Where the data comes from: mesh or simulator

Both sources produce the **same snapshot**, so switching from simulated to real data changes
nothing else in the dashboard.

```json
{
  "t": 1783000000,
  "source": "mesh",
  "siteTotal": 41200,
  "places": [ { "placeId": "loc-B", "people": 1800, "updatedAt": 1782999970 } ],
  "sos": [ { "msgId": "-4611686018427387905", "placeId": "loc-B", "sentAt": 1782999000,
             "receivedAt": 1782999012, "comingAt": 1782999100, "hops": 4 } ],
  "mesh": { "staffPhones": 3, "neighbours": 4, "oldestPlaceAgeS": 90 }
}
```

`placeId` is the landmark `id` from `venue.json`. `msgId` is a string, because JavaScript can't
hold 64-bit numbers.

- **Mesh:** the dashboard polls the staff phone's `/state` every 30 s (same pair code as the control
  page) and turns it into a snapshot.
- **Simulator:** the dashboard runs the simulator's crowd model (the one in `simulator/index.html`)
  on the set times from `lineup.json`, mapping simulated people to places with the same zone rule
  as the app.
- **Rule:** use the mesh while it counts **100 or more people**; otherwise simulate. To stop it
  flipping back and forth, it only goes back to simulated after 2 minutes below 80. The page always
  shows **LIVE · MESH** or **SIMULATED**.

## How it's built

- **Served by the staff phone** from `app/src/main/assets/control/dashboard/`, at
  `http://<staff phone>:8080/dashboard/index.html`. The phone's server sends no CORS headers, so
  the page has to come from the phone itself. For development, open it locally with `?sim`.
- **Plain HTML + JavaScript**, no build step, like the control page.
- **Files:**
  - `index.html`: the screens (venue heat map, places table, alerts, per-place timeline with set
    times, SOS panel)
  - `sources.js`: the mesh source, the simulator source and the 100-people switch
  - `crowd-model.js`: copy of the simulator's crowd model (like `venue.json` is copied into `control/`)
  - `analytics.js`: pure functions for every data point above, shared by the screens and the export
  - `store.js`: one snapshot a minute, saved in the laptop browser (IndexedDB); export the day as
    `snapshots.jsonl`, `places.csv` and `summary.json`
  - `lineup.json`: stages and set times
- **End-of-day AI report:** a small script, run once on a laptop with internet, that sends
  `summary.json` (not the raw snapshots) to Claude and saves the report. Only counts go out, no
  personal data, because there is none.

## Who does what

**Andrei (mesh):**
- the crowd counting on the phones (`model/Crowd.kt`; in progress)
- a site-wide counter for data point 2
- add to `/state` (add-only): `crowd` (per place: `placeId`, `phones`, `updatedAt`) and `siteTotal`
- record `receivedAt` and `comingAt` on each SOS on staff phones, and send them in `/state`
- move the simulator's crowd model into its own file, `simulator/crowd-model.js`, that both the
  simulator page and the dashboard can use

**Eva (app + pitch):**
- the dashboard screens
- `analytics.js` (data points 1 to 10)
- the mesh and simulator sources and the switch
- storage and export
- `lineup.json`
- the end-of-day AI report (data point 11)

## Open questions

- **Which festival?** `venue.json` is the **Nibiru 2026** map (stages: Nibiru Central Stage, Nibiru
  Arena, The Fool Stand-up Comedy). If the pitch is about Beach, Please!, we need its map and
  stages; otherwise the dashboard uses Nibiru.
- **Set times:** we have no line-up data yet. `lineup.json` starts with clearly marked placeholder
  sets, to be filled in from the official schedule.
- **Real capacities** per place, if the organisers can give them.
