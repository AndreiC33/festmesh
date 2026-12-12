/*
 * FestMesh control room: festival offers (model/Offer.kt). Owned by person A, loaded by index.html.
 *
 * - A "Send offer" panel, shown when /state says this staff phone is the control room
 *   ("organiser": true). POST /offer with the pair code; the phone signs it and floods it.
 * - "Suggest" fills in a happy hour at the emptiest bar or food stand while others are busy.
 * - Sent offers with their effect: people at the place when it was sent vs now (anonymous counts).
 *
 * Reads index.html's globals: code (pair code), state (last /state), venue (venue.json).
 */
(() => {
  "use strict";
  const CAPACITY = { stage: 2500, music: 600, entrance: 400, bar: 300, experience: 200, food: 100, cafe: 100,
    sport: 100, partner: 100, toilets: 60, fashion: 60, service: 50, medic: 30 };
  const PLACE_TYPES = ["bar", "food", "cafe", "partner", "fashion", "stage", "music", "experience", "sport", "entrance", "toilets"];
  const DEMO = new URLSearchParams(location.search).has("demo");

  const css = `
  .of-btn { position: fixed; left: 18px; bottom: 18px; z-index: 50; background: var(--gold); color: #000; border: 0;
    border-radius: 999px; padding: 12px 20px; font: 400 18px/1 var(--display); letter-spacing: .04em; text-transform: uppercase;
    box-shadow: 0 6px 24px rgba(0,0,0,.5); display: none; }
  .of-btn.show { display: block; }
  .of-panel { position: fixed; left: 18px; bottom: 74px; z-index: 50; width: 380px; max-height: calc(100vh - 120px); overflow-y: auto;
    background: var(--surface); border: 1px solid var(--edge2); border-radius: 18px; padding: 18px; display: none;
    box-shadow: 0 12px 40px rgba(0,0,0,.6); }
  .of-panel.show { display: block; }
  .of-panel h3 { margin: 0 0 12px; font: 400 24px/1 var(--display); text-transform: uppercase; }
  .of-row { display: flex; gap: 8px; margin: 8px 0; }
  .of-panel label { display: block; font-size: 11px; font-weight: 700; letter-spacing: .08em; text-transform: uppercase; color: var(--label3); margin: 10px 0 4px; }
  .of-panel input, .of-panel select, .of-panel textarea { width: 100%; box-sizing: border-box; background: var(--surface2); color: var(--label);
    border: 1px solid var(--edge2); border-radius: 10px; padding: 9px 10px; font: inherit; }
  .of-panel textarea { resize: vertical; min-height: 54px; }
  .of-kind button { flex: 1; background: var(--surface2); color: var(--label2); border: 1px solid var(--edge2); border-radius: 999px; padding: 8px; font-weight: 700; }
  .of-kind button.on { background: var(--gold); color: #000; border-color: var(--gold); }
  .of-kind button.on.notice { background: var(--red); color: #fff; border-color: var(--red); }
  .of-send { width: 100%; margin-top: 14px; background: var(--green); color: #000; border: 0; border-radius: 999px; padding: 12px; font-weight: 800; letter-spacing: .04em; text-transform: uppercase; }
  .of-send:disabled { opacity: .5; }
  .of-msg { font-size: 13px; margin-top: 8px; min-height: 18px; color: var(--label2); }
  .of-msg.err { color: var(--red); }
  .of-list { margin-top: 18px; border-top: 1px solid var(--edge); padding-top: 12px; }
  .of-item { background: var(--surface2); border: 1px solid var(--edge); border-radius: 12px; padding: 10px 12px; margin: 8px 0; font-size: 13px; }
  .of-item b { font-size: 14px; } .of-item .meta { color: var(--label3); margin-top: 2px; }
  .of-lift { margin-top: 6px; font-weight: 700; } .of-lift.up { color: var(--green); } .of-lift.down { color: var(--red); }
  .of-suggest { background: none; border: 1px solid var(--gold); color: var(--gold); border-radius: 999px; padding: 6px 12px; font-weight: 700; font-size: 12px; }
  `;
  document.head.appendChild(Object.assign(document.createElement("style"), { textContent: css }));

  const btn = Object.assign(document.createElement("button"), { className: "of-btn", textContent: "Send offer" });
  const panel = Object.assign(document.createElement("div"), { className: "of-panel" });
  panel.innerHTML = `
    <div style="display:flex;justify-content:space-between;align-items:center">
      <h3>Festival offer</h3><button class="of-suggest" id="ofSuggest" title="Happy hour at the emptiest bar or food stand">Suggest</button>
    </div>
    <div class="of-row of-kind"><button data-k="OFFER" class="on">Offer</button><button data-k="NOTICE" class="notice">Safety notice</button></div>
    <label for="ofTitle">Title (max 40)</label><input id="ofTitle" maxlength="40" placeholder="2-for-1 at Bar 7">
    <label for="ofText">Text (max 140)</label><textarea id="ofText" maxlength="140" placeholder="Next 15 minutes. Show this screen at the bar."></textarea>
    <label for="ofPlace">Place</label><select id="ofPlace"><option value="">Whole festival</option></select>
    <div class="of-row">
      <div style="flex:1"><label for="ofRadius">Show within (m)</label><input id="ofRadius" type="number" min="20" max="1000" value="200"></div>
      <div style="flex:1"><label for="ofMinutes">Valid (min)</label><input id="ofMinutes" type="number" min="1" max="120" value="15"></div>
    </div>
    <label for="ofSponsor">Presented by (optional)</label><input id="ofSponsor" maxlength="30" placeholder="Sponsor name">
    <button class="of-send" id="ofSend">Send to every phone</button>
    <div class="of-msg" id="ofMsg"></div>
    <div class="of-list" id="ofList"></div>`;
  document.body.append(btn, panel);
  const $ = (id) => document.getElementById(id);
  let kind = "OFFER";
  btn.onclick = () => { panel.classList.toggle("show"); fillPlaces(); render(); };
  panel.querySelectorAll(".of-kind button").forEach((b) => b.onclick = () => {
    kind = b.dataset.k;
    panel.querySelectorAll(".of-kind button").forEach((x) => x.classList.toggle("on", x === b));
  });

  // Places from venue.json (index.html loads it into `venue`).
  let placesFilled = false;
  function places() { return (typeof venue !== "undefined" && venue) ? venue.landmarks.filter((l) => PLACE_TYPES.includes(l.type)) : []; }
  function fillPlaces() {
    if (placesFilled) return;
    const list = places().slice().sort((a, b) => a.name.localeCompare(b.name));
    if (!list.length) return;
    for (const l of list) $("ofPlace").append(new Option(`${l.name} · ${l.type}`, l.id));
    placesFilled = true;
  }
  const placeName = (id) => places().find((l) => l.id === id)?.name || id;
  const peopleAt = (id) => (curState()?.crowd || []).find((c) => c.placeId === id)?.phones ?? 0;
  const curState = () => (typeof state !== "undefined" ? state : null);

  // Suggest: the emptiest bar / food stand (% of capacity) while the busiest one of that type is over 50 %.
  $("ofSuggest").onclick = () => {
    fillPlaces();
    const counts = new Map((curState()?.crowd || []).map((c) => [c.placeId, c.phones]));
    let best = null;
    for (const type of ["bar", "food"]) {
      const ofType = places().filter((l) => l.type === type);
      if (!ofType.length) continue;
      const fill = ofType.map((l) => ({ l, f: (counts.get(l.id) || 0) / CAPACITY[type] }));
      const busiest = Math.max(...fill.map((x) => x.f));
      const emptiest = fill.reduce((a, b) => (b.f < a.f ? b : a));
      const gap = busiest - emptiest.f;
      if (!best || gap > best.gap) best = { ...emptiest, gap, busiest, type };
    }
    if (!best) { msg("No crowd data yet.", true); return; }
    $("ofPlace").value = best.l.id;
    $("ofTitle").value = `Happy hour at ${best.l.name}`.slice(0, 40);
    $("ofText").value = (best.type === "bar" ? "2-for-1 drinks" : "20% off") + " for the next 15 minutes. Show this screen.";
    $("ofRadius").value = 250; $("ofMinutes").value = 15;
    msg(best.busiest > 0.5
      ? `${best.l.name} is at ${Math.round(best.f * 100)}% while the busiest ${best.type} is at ${Math.round(best.busiest * 100)}%.`
      : `Quiet everywhere: ${best.l.name} is the emptiest ${best.type}.`);
  };

  // Send.
  const baseline = JSON.parse(sessionStorage.getItem("fm-offer-base") || "{}");   // offer id -> people at send time
  $("ofSend").onclick = async () => {
    const body = {
      kind, title: $("ofTitle").value.trim(), text: $("ofText").value.trim(),
      placeId: $("ofPlace").value || null,
      radiusM: $("ofPlace").value ? +$("ofRadius").value || null : null,
      sponsor: $("ofSponsor").value.trim() || null,
      minutes: +$("ofMinutes").value || 15,
    };
    if (!body.title) { msg("Give it a title.", true); return; }
    $("ofSend").disabled = true;
    try {
      let id;
      if (DEMO) id = String(Date.now());
      else {
        const r = await fetch("/offer", { method: "POST", headers: { "X-Pair-Code": code, "Content-Type": "application/json" }, body: JSON.stringify(body) });
        const j = await r.json().catch(() => ({}));
        if (!r.ok) { msg(j.error || "HTTP " + r.status, true); return; }
        id = j.id;
      }
      if (body.placeId) { baseline[id] = peopleAt(body.placeId); sessionStorage.setItem("fm-offer-base", JSON.stringify(baseline)); }
      msg(`Sent. Phones get it as the mesh carries it (seconds near the control room, longer further out).`);
      $("ofTitle").value = ""; $("ofText").value = "";
    } catch (e) {
      msg("Couldn't reach the staff phone.", true);
    } finally {
      setTimeout(() => ($("ofSend").disabled = false), 1500);
    }
  };
  function msg(t, err) { $("ofMsg").textContent = t; $("ofMsg").className = "of-msg" + (err ? " err" : ""); }

  // Sent offers and their effect.
  function render() {
    const s = curState();
    btn.classList.toggle("show", !!(s && (s.organiser || DEMO)));
    if (!panel.classList.contains("show")) return;
    const now = s?.now || Date.now() / 1000;
    const offers = (s?.offers || []).slice(0, 8);
    $("ofList").innerHTML = offers.length ? '<div class="label">Sent today</div>' : "";
    for (const o of offers) {
      const left = Math.round((o.validUntil - now) / 60);
      const div = document.createElement("div");
      div.className = "of-item";
      const head = document.createElement("b"); head.textContent = (o.kind === "NOTICE" ? "⚠ " : "") + o.title;
      const meta = document.createElement("div"); meta.className = "meta";
      meta.textContent = [o.placeId ? placeName(o.placeId) : "Whole festival", o.sponsor, left > 0 ? `${left} min left` : "ended"].filter(Boolean).join(" · ");
      div.append(head, meta);
      if (o.placeId && baseline[o.id] !== undefined) {
        const before = baseline[o.id], nowN = peopleAt(o.placeId);
        const pct = before > 0 ? Math.round((nowN - before) / before * 100) : null;
        const lift = document.createElement("div");
        lift.className = "of-lift " + (nowN >= before ? "up" : "down");
        lift.textContent = `${before} → ${nowN} people` + (pct !== null ? ` (${pct >= 0 ? "+" : ""}${pct}%)` : "");
        div.append(lift);
      }
      $("ofList").append(div);
    }
  }
  setInterval(render, 2000);
})();
