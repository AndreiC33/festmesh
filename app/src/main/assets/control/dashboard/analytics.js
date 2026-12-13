/*
 * FestMesh organiser dashboard: analytics. Pure functions over snapshots, no DOM.
 * A snapshot is the staff phone's /history shape (mesh/History.kt) or festivalDay()'s:
 *   { t, source, siteTotal, places: [{ placeId, people, updatedAt }], sos: [...], offers: [...], mesh: {...} }
 * Counts are anonymous (HyperLogLog sketches, about ±13 %): "people" means phones with FestMesh,
 * and one person = one phone for the demo.
 */
(function (g) {
  "use strict";
  const CAPACITY = { stage: 2500, camping: 1500, music: 600, entrance: 400, bar: 300, chill: 300, experience: 200,
    food: 100, cafe: 100, sport: 100, partner: 100, toilets: 60, fashion: 60, shop: 60, service: 50, other: 50, medic: 30 };
  const ZONE_RADIUS_M = { stage: 45, camping: 40, music: 25, chill: 20, sport: 18, experience: 15, entrance: 15, fashion: 15,
    bar: 10, medic: 10, partner: 10, other: 10, toilets: 8, shop: 8, service: 8, food: 7, cafe: 7 };
  // Little's law: wait = people queueing / served per minute. Rough guesses per type until real figures.
  const SERVE_PER_MIN = { bar: 6, food: 3, cafe: 4, toilets: 5 };
  const QUEUE_SHARE = 0.4;                      // share of the people at a counter who are queueing

  const median = (a) => { if (!a.length) return null; const s = [...a].sort((x, y) => x - y); const m = s.length >> 1; return s.length % 2 ? s[m] : (s[m - 1] + s[m]) / 2; };
  const mean = (a) => (a.length ? a.reduce((s, x) => s + x, 0) / a.length : 0);
  const std = (a) => { const m = mean(a); return Math.sqrt(mean(a.map((x) => (x - m) ** 2))); };
  const hhmm = (t) => new Date(t * 1000).toTimeString().slice(0, 5);

  /** placeId -> { id, name, type, cap, areaM2, x, y } from venue.json */
  function placeMeta(venue) {
    const m = new Map();
    for (const l of venue.landmarks) {
      const r = ZONE_RADIUS_M[l.type] || 10;
      // Generic names repeat on the map ("Bar" x 21): number them by their venue.json id (bar-7 -> "Bar 7").
      const num = (l.id.match(/-(\d+)$/) || [, "1"])[1];
      const name = l.name === "Bar" || l.name === "Toalete" ? `${l.name} ${l.label || num}` : l.name;
      m.set(l.id, { id: l.id, name, type: l.type, label: l.label, cap: CAPACITY[l.type] || 100, areaM2: Math.PI * r * r, x: l.x, y: l.y });
    }
    return m;
  }

  /** placeId -> [[t, people], ...] over the snapshots (0 when a place isn't listed) */
  function series(snaps, placeId) {
    return snaps.map((s) => [s.t, s.places.find((p) => p.placeId === placeId)?.people || 0]);
  }
  const at = (snap, id) => snap?.places.find((p) => p.placeId === id)?.people || 0;

  /** Places now: people, % full, density, 15-min trend, queue minutes. */
  function placesNow(snaps, meta) {
    const now = snaps[snaps.length - 1];
    if (!now) return [];
    const ago = snaps[Math.max(0, snaps.length - 16)];
    return now.places.map((p) => {
      const m = meta.get(p.placeId) || { name: p.placeId, type: "other", cap: 100, areaM2: 300 };
      const before = at(ago, p.placeId);
      const serve = SERVE_PER_MIN[m.type];
      return {
        id: p.placeId, name: m.name, type: m.type, people: p.people, cap: m.cap,
        fill: p.people / m.cap, density: p.people / m.areaM2,
        trend: before > 0 ? (p.people - before) / before : null,
        waitMin: serve ? (p.people * QUEUE_SHARE) / serve : null,
        ageS: now.t - (p.updatedAt || now.t),
      };
    }).sort((a, b) => b.people - a.people);
  }

  /** Data point 3: crush risk. Red at 95 % full or 3.5 people/m², amber at 85 % or 2.5/m². */
  const CROWD_RISK_TYPES = new Set(["stage", "music", "bar", "food", "cafe", "toilets", "entrance", "experience", "chill", "camping"]);
  function crushAlerts(rows) {
    // Only where a packed crowd is a safety or service problem, at least 50 people, fullest first, 8 at most.
    return rows.filter((r) => CROWD_RISK_TYPES.has(r.type) && r.people >= 50 && (r.fill >= 0.9 || r.density >= 2.5))
      .sort((a, b) => b.fill - a.fill).slice(0, 8).map((r) => ({
      level: r.fill >= 1 || r.density >= 3.5 ? "red" : "amber",
      kind: "crowd", placeId: r.id,
      text: alertText(r),
    }));
  }
  // Counters (toilets, bars, food, cafes) show the wait and what to do; open areas show density.
  const COUNTER_ACTION = { toilets: "send cleaning crew / open extra cabins", bar: "add staff at the bar", food: "add a second till", cafe: "add a second till" };
  function alertText(r) {
    const full = r.fill >= 1 ? "full" : `${Math.round(r.fill * 100)}% full`;
    if (r.waitMin != null) return `${r.name}: ${full} · ~${Math.max(1, Math.round(r.waitMin))} min queue → ${COUNTER_ACTION[r.type]}`;
    return `${r.name}: ${Math.round(r.fill * 100)}% full · ${r.density.toFixed(1)} people/m²`;
  }

  /** Data point 8: unusual crowds, count far above its own last 30 minutes (z-score > 3). */
  function unusual(snaps, meta) {
    if (snaps.length < 20) return [];
    const now = snaps[snaps.length - 1], win = snaps.slice(-31, -1), out = [];
    for (const p of now.places) {
      if (p.people < 50) continue;
      const hist = win.map((s) => at(s, p.placeId)), sd = std(hist), m = mean(hist);
      const z = sd > 0 ? (p.people - m) / sd : 0;
      if (z > 3 && p.people > m * 1.3) out.push({ level: "amber", kind: "unusual", placeId: p.placeId,
        text: `${meta.get(p.placeId)?.name || p.placeId}: ${p.people} people, usually ~${Math.round(m)} (z ${z.toFixed(1)})` });
    }
    return out;
  }

  /** Data point 7: dark zones, places whose newest count is over 5 minutes old (weak mesh there). */
  function darkZones(rows) {
    return rows.filter((r) => r.ageS > 300 && r.people >= 5).map((r) => ({ level: "grey", kind: "dark", placeId: r.id,
      text: `${r.name}: no fresh count for ${Math.round(r.ageS / 60)} min (thin mesh there)` }));
  }

  /** Profit 1: promo now. A bar/food place under 30 % while one of the same type is over 85 %. */
  function promoNow(rows) {
    const out = [];
    for (const type of ["bar", "food"]) {
      const ofType = rows.filter((r) => r.type === type);
      if (ofType.length < 2) continue;
      const hi = ofType.reduce((a, b) => (b.fill > a.fill ? b : a));
      const lo = ofType.reduce((a, b) => (b.fill < a.fill ? b : a));
      if (hi.fill > 0.85 && lo.fill < 0.3) out.push({ level: "gold", kind: "promo", placeId: lo.id, type,
        text: `${lo.name} ${Math.round(lo.fill * 100)}% · ${hi.name} ${Math.round(hi.fill * 100)}%: run a happy hour at ${lo.name}`,
        title: `Happy hour at ${lo.name}`.slice(0, 40) });
    }
    return out;
  }

  /** Every offer seen in the snapshots (an offer is listed while it's active). */
  function offersOf(snaps) {
    const m = new Map();
    for (const s of snaps) for (const o of s.offers || []) if (!m.has(o.id)) m.set(o.id, o);
    return [...m.values()].sort((a, b) => a.sentAt - b.sentAt);
  }

  /** Profit 2: offer lift. People at the place: 15 min before vs during vs 15 min after. */
  function offerLift(snaps, meta) {
    return offersOf(snaps).map((o) => {
      const avg = (t1, t2) => { const v = snaps.filter((s) => s.t >= t1 && s.t < t2).map((s) => at(s, o.placeId)); return v.length ? mean(v) : null; };
      const before = avg(o.sentAt - 900, o.sentAt), during = avg(o.sentAt, o.validUntil), after = avg(o.validUntil, o.validUntil + 900);
      const pct = (x) => (before > 0 && x != null ? (x - before) / before : null);
      return { ...o, place: meta.get(o.placeId)?.name || (o.placeId ? o.placeId : "Whole festival"), before, during, after, liftDuring: pct(during), liftAfter: pct(after) };
    });
  }

  /** Profit 3: sponsor stands (partner, fashion): visits per hour, peak, visit-minutes. */
  function sponsors(snaps, meta) {
    const ids = [...meta.values()].filter((m) => m.type === "partner" || m.type === "fashion").map((m) => m.id);
    return ids.map((id) => {
      const s = series(snaps, id), vals = s.map(([, v]) => v);
      const byHour = new Map();
      for (const [t, v] of s) { const h = new Date(t * 1000).getHours(); byHour.set(h, (byHour.get(h) || 0) + v); }
      const peakI = vals.indexOf(Math.max(...vals, 0));
      return { id, name: meta.get(id).name, type: meta.get(id).type, visitMinutes: vals.reduce((a, b) => a + b, 0),
        avg: mean(vals), peak: vals[peakI] || 0, peakAt: s[peakI]?.[0], byHour: [...byHour] };
    }).filter((r) => r.visitMinutes > 0).sort((a, b) => b.visitMinutes - a.visitMinutes);
  }

  /** Data points 4 + 10: set curves and crowd draw per artist. */
  function setDraw(snaps, lineup) {
    return (lineup || []).map((set) => {
      const during = snaps.filter((s) => s.t >= set.startT && s.t < set.endT).map((s) => at(s, set.placeId));
      if (!during.length) return { ...set, peak: null, avg: null, halfMin: null };
      const peak = Math.max(...during);
      const after = snaps.filter((s) => s.t >= set.endT);
      const half = after.find((s) => at(s, set.placeId) <= peak / 2);
      return { ...set, peak, avg: mean(during), halfMin: half ? Math.round((half.t - set.endT) / 60) : null };
    });
  }

  /** "What's trending": places rising fastest over the last 15 minutes (at least 30 people). */
  function trending(rows) {
    return rows.filter((r) => r.trend != null && r.people >= 30).sort((a, b) => b.trend - a.trend).slice(0, 5);
  }

  /** Data point 6: SOS stats. */
  function sosStats(snaps, meta) {
    const m = new Map();
    for (const s of snaps) for (const a of s.sos || []) m.set(a.msgId, a);       // later snapshots have the times filled in
    const all = [...m.values()];
    const rec = all.filter((a) => a.receivedAt).map((a) => a.receivedAt - a.sentAt);
    const com = all.filter((a) => a.comingAt && a.receivedAt).map((a) => a.comingAt - a.receivedAt);
    const byPlace = new Map();
    for (const a of all) { const n = meta.get(a.placeId)?.name || "Between places"; byPlace.set(n, (byPlace.get(n) || 0) + 1); }
    return { count: all.length, open: all.filter((a) => !a.comingAt).length, medianReceivedS: median(rec), medianComingS: median(com),
      avgHops: all.length ? mean(all.map((a) => a.hops || 0)) : null, byPlace: [...byPlace].sort((a, b) => b[1] - a[1]), list: all };
  }

  /** Data point 11: the summary handed to the end-of-day AI report. Counts only. */
  function summary(snaps, meta, lineup) {
    const byHour = new Map();
    for (const s of snaps) { const h = new Date(s.t * 1000).getHours(); const e = byHour.get(h) || { max: 0, sum: 0, n: 0 }; e.max = Math.max(e.max, s.siteTotal || 0); e.sum += s.siteTotal || 0; e.n++; byHour.set(h, e); }
    const peak = snaps.reduce((a, b) => ((b.siteTotal || 0) > (a?.siteTotal || 0) ? b : a), null);
    const placePeak = new Map();
    for (const s of snaps) for (const p of s.places) if (p.people > (placePeak.get(p.placeId)?.people || 0)) placePeak.set(p.placeId, { people: p.people, t: s.t });
    const top = [...placePeak].sort((a, b) => b[1].people - a[1].people).slice(0, 10).map(([id, v]) => ({
      place: meta.get(id)?.name || id, type: meta.get(id)?.type, peakPeople: v.people, peakAt: hhmm(v.t), capacity: meta.get(id)?.cap,
      peakFullPct: Math.round(v.people / (meta.get(id)?.cap || 100) * 100) }));
    const sos = sosStats(snaps, meta);
    return {
      festival: "Nibiru 2026 (venue.json)", source: snaps[0]?.source, from: snaps[0] && hhmm(snaps[0].t), to: snaps.length ? hhmm(snaps[snaps.length - 1].t) : null,
      note: "Anonymous counts from FestMesh phones (HyperLogLog, about ±13%). One person = one phone. No names or positions.",
      peakOnSite: peak ? { people: peak.siteTotal, at: hhmm(peak.t) } : null,
      onSiteByHour: [...byHour].map(([h, e]) => ({ hour: `${String(h).padStart(2, "0")}:00`, avg: Math.round(e.sum / e.n), max: e.max })),
      topPlaces: top,
      offers: offerLift(snaps, meta).map((o) => ({ title: o.title, kind: o.kind, place: o.place, at: hhmm(o.sentAt),
        before: o.before && Math.round(o.before), during: o.during && Math.round(o.during), after: o.after && Math.round(o.after),
        liftDuringPct: o.liftDuring == null ? null : Math.round(o.liftDuring * 100) })),
      sponsors: sponsors(snaps, meta).slice(0, 15).map((s) => ({ stand: s.name, visitMinutes: s.visitMinutes, peak: s.peak, peakAt: s.peakAt && hhmm(s.peakAt) })),
      sets: setDraw(snaps, lineup).map((s) => ({ set: s.name, stage: meta.get(s.placeId)?.name, start: s.start, end: s.end,
        peak: s.peak, avg: s.avg && Math.round(s.avg), minutesToHalfAfter: s.halfMin })),
      sos: { count: sos.count, medianSecondsToStaff: sos.medianReceivedS, medianSecondsToOnTheWay: sos.medianComingS,
        avgHops: sos.avgHops && +sos.avgHops.toFixed(1), byPlace: sos.byPlace.slice(0, 10) },
    };
  }

  g.FestAnalytics = { CAPACITY, ZONE_RADIUS_M, placeMeta, series, placesNow, crushAlerts, unusual, darkZones, promoNow,
    offersOf, offerLift, sponsors, setDraw, trending, sosStats, summary, hhmm, median, mean };
})(window);
