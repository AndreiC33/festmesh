/*
 * FestMesh control room: live crowd layer (person A). Loaded by index.html after its own script.
 *
 * Only anonymous counts per place (/state "crowd", from the phones' HyperLogLog sketches) and the
 * site total: never a person's position. On the map, a bubble per place, sized by people and
 * coloured by how full it is (green < 50 % < gold < 85 % < red); in the side panel, the busiest
 * places; in the header, people on site.
 *
 * Reads index.html's globals: state, venue, proj, view, draw (wrapped so the bubbles redraw with it).
 *
 * ?sim in the address: the crowd is a SIMULATED festival day from crowd-model.js (festivalDay),
 * replayed 1 s = 1 min from 21:00 (looping 20:00-02:00) and clearly labelled; SOS calls and the staff phone stay real.
 */
(() => {
  "use strict";
  const CAPACITY = { stage: 2500, camping: 1500, music: 600, entrance: 400, bar: 300, chill: 300, experience: 200,
    food: 100, cafe: 100, sport: 100, partner: 100, toilets: 60, fashion: 60, shop: 60, service: 50, other: 50, medic: 30 };
  const SIM = new URLSearchParams(location.search).has("sim");
  let sim = null;                                   // { day, i } while ?sim
  const live = () => (typeof state !== "undefined" ? state : null);
  // The crowd numbers to show: the simulated minute, or the real /state.
  const S = () => {
    if (!sim) return live();
    const snap = sim.day.snapshots[sim.i];
    return { crowd: snap.places.map((p) => ({ placeId: p.placeId, phones: p.people, updatedAt: p.updatedAt })), siteTotal: snap.siteTotal };
  };
  const V = () => (typeof venue !== "undefined" ? venue : null);
  const fillOf = (c, l) => c.phones / (CAPACITY[l.type] || 100);
  const colour = (f) => (f >= 0.85 ? [255, 69, 58] : f >= 0.5 ? [255, 201, 77] : [0, 255, 0]);

  document.head.appendChild(Object.assign(document.createElement("style"), { textContent: `
    .cr-sec { margin-top: 26px; padding-bottom: 80px; }
    .cr-row { display: grid; grid-template-columns: 1fr auto; gap: 4px 10px; align-items: center; margin: 9px 0; font-size: 14px; }
    .cr-row .n { font-variant-numeric: tabular-nums; font-weight: 700; }
    .cr-bar { grid-column: 1 / -1; height: 5px; border-radius: 3px; background: var(--surface3); overflow: hidden; }
    .cr-bar i { display: block; height: 100%; border-radius: 3px; }
    .cr-empty { color: var(--label3); font-size: 13px; }
  ` }));

  // Header: people on site, before "Phones in range".
  const nb = document.getElementById("sNb");
  let siteEl = null;
  if (nb && nb.parentNode) {
    const stat = document.createElement("div");
    stat.className = "stat";
    stat.innerHTML = '<span class="label">On site</span><span class="v" id="crSite">–</span>';
    nb.parentNode.parentNode.insertBefore(stat, nb.parentNode);
    siteEl = stat.querySelector("#crSite");
  }

  // Side panel: busiest places.
  const aside = document.querySelector("aside");
  const sec = document.createElement("div");
  sec.className = "cr-sec";
  sec.innerHTML = '<div class="section"><h2 class="display" style="font-size:22px">Busiest places</h2><span class="label">people · % full</span></div><div id="crList"></div>';
  if (aside) aside.appendChild(sec);

  function renderPanel() {
    const s = S(), v = V();
    if (siteEl) siteEl.textContent = s && s.siteTotal != null ? s.siteTotal.toLocaleString("en-US") : "–";
    const list = document.getElementById("crList");
    if (!list) return;
    const rows = (s?.crowd || []).map((c) => ({ c, l: v?.landmarks.find((x) => x.id === c.placeId) })).filter((r) => r.l)
      .sort((a, b) => b.c.phones - a.c.phones).slice(0, 8);
    list.textContent = "";
    if (!rows.length) {
      list.append(Object.assign(document.createElement("div"), { className: "cr-empty", textContent: "No crowd data yet. Phones count themselves into the place they're at." }));
      return;
    }
    for (const { c, l } of rows) {
      const f = fillOf(c, l), [r, g, b] = colour(f);
      const row = document.createElement("div"); row.className = "cr-row";
      const num = (l.id.match(/-(\d+)$/) || [, "1"])[1];                 // "Bar" x 21 on the map: number them like the dashboard
      const name = document.createElement("span"); name.textContent = l.name === "Bar" || l.name === "Toalete" ? `${l.name} ${num}` : l.name;
      const n = document.createElement("span"); n.className = "n"; n.textContent = `${c.phones.toLocaleString("en-US")} · ${Math.round(f * 100)}%`;
      const bar = document.createElement("div"); bar.className = "cr-bar";
      const i = document.createElement("i"); i.style.width = Math.min(100, f * 100) + "%"; i.style.background = `rgb(${r},${g},${b})`;
      bar.append(i); row.append(name, n, bar); list.append(row);
    }
  }

  // Map: bubbles drawn on top of index.html's map after each of its redraws.
  function drawBubbles() {
    const s = S(), v = V();
    if (!s?.crowd?.length || !v || typeof proj !== "function" || typeof view === "undefined") return;
    const cv = document.getElementById("map"), ctx = cv.getContext("2d");
    const font = getComputedStyle(document.body).fontFamily;
    // Only the places that matter: the 40 busiest, above 3 % of the busiest one; numbers on the bigger ones.
    const sorted = [...s.crowd].sort((a, b) => b.phones - a.phones);
    const max = sorted[0]?.phones || 1;
    for (const c of sorted.filter((x) => x.phones >= Math.max(2, max * 0.03)).slice(0, 40)) {
      const l = v.landmarks.find((x) => x.id === c.placeId);
      if (!l || !l._pos) continue;
      const p = proj(l._pos.lat, l._pos.lon), x = view.x + p.x * view.s, y = view.y + p.y * view.s;
      const f = fillOf(c, l), [r, g, b] = colour(f);
      const rad = Math.max(12, Math.min(70, 6 + Math.sqrt(c.phones) * 1.6)) * Math.max(0.7, Math.min(1.6, view.s / 0.5));
      ctx.beginPath(); ctx.arc(x, y, rad, 0, 7);
      ctx.fillStyle = `rgba(${r},${g},${b},0.28)`; ctx.fill();
      ctx.lineWidth = 2; ctx.strokeStyle = `rgba(${r},${g},${b},0.9)`; ctx.stroke();
      if (c.phones < max * 0.08 && max > 50) continue;    // small bubble: no number, keeps the map readable
      ctx.font = `800 ${rad > 22 ? 13 : 11}px ${font}`; ctx.textAlign = "center"; ctx.textBaseline = "middle";
      ctx.fillStyle = "#fff"; ctx.strokeStyle = "rgba(0,0,0,.85)"; ctx.lineWidth = 3;
      const label = c.phones >= 1000 ? (c.phones / 1000).toFixed(1) + "k" : String(c.phones);
      ctx.strokeText(label, x, y); ctx.fillText(label, x, y);
    }
  }

  if (SIM) {
    const pill = document.createElement("div");
    pill.className = "link";
    pill.style.cssText = "border-color: var(--gold); color: var(--gold); margin-left: 10px";
    pill.textContent = "Simulated crowd";
    const link = document.querySelector(".link");
    if (link) link.after(pill);
    const s = document.createElement("script");
    s.src = "crowd-model.js";
    s.onload = () => {
      const day = window.FestCrowdModel.festivalDay({ attendance: 40000 });
      // Replay only the busy part of the day, 20:00 -> 02:00, then loop (the dashboard has the whole day).
      const hourIdx = (h) => day.snapshots.findIndex((x) => new Date(x.t * 1000).getHours() === h);
      const from = Math.max(0, hourIdx(20)), to = hourIdx(2) > from ? hourIdx(2) : day.snapshots.length - 1;
      sim = { day, i: Math.max(from, hourIdx(21)), from, to };
      window.festSim = sim;                         // for other scripts (offers.js Suggest)
      setInterval(() => {
        sim.i = sim.i + 1 > sim.to ? sim.from : sim.i + 1;
        const t = new Date(day.snapshots[sim.i].t * 1000);
        pill.textContent = "Simulated crowd · " + t.toTimeString().slice(0, 5);
        renderPanel(); if (typeof draw === "function") draw();
      }, 1000);
    };
    document.head.appendChild(s);
    // Let the rest of the page (offers.js Suggest, before/after) see the simulated counts too.
    if (typeof render === "function") {
      const baseRender = render;
      // eslint-disable-next-line no-global-assign
      render = function () { const st = live(), c = S(); if (st && sim) { st.crowd = c.crowd; st.siteTotal = c.siteTotal; } baseRender(); };
    }
  }

  if (typeof draw === "function") {
    const base = draw;
    // eslint-disable-next-line no-global-assign
    draw = function () { base(); drawBubbles(); };
  }
  setInterval(() => { renderPanel(); if (typeof draw === "function") draw(); }, 2000);
  renderPanel();
})();
