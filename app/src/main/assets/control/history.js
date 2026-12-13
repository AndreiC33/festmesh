/*
 * FestMesh control room: "Day log" button (person A). Downloads GET /history (one snapshot a
 * minute from the staff phone, see mesh/History.kt) as festmesh-day-<date>.json, for the
 * dashboard and the end-of-day report. Uses index.html's global `code` (the pair code).
 */
(() => {
  "use strict";
  const lock = document.getElementById("lock");
  if (!lock) return;
  const btn = document.createElement("button");
  btn.className = "ghost";
  btn.textContent = "Day log ↓";
  btn.title = "Download today's crowd counts, SOS calls and offers (one snapshot a minute)";
  btn.style.marginRight = "8px";
  lock.parentNode.insertBefore(btn, lock);
  // Link to the organiser dashboard (dashboard/), keeping ?sim if it's on.
  const dash = Object.assign(document.createElement("a"), { className: "ghost", textContent: "Dashboard", href: "dashboard/" + location.search });
  dash.style.marginRight = "8px"; dash.style.textDecoration = "none";
  lock.parentNode.insertBefore(dash, btn);
  btn.onclick = async () => {
    const old = btn.textContent;
    btn.textContent = "…";
    try {
      const since = Math.floor(Date.now() / 1000) - 24 * 3600;
      const r = await fetch("/history?since=" + since, { headers: { "X-Pair-Code": code }, cache: "no-store" });
      if (!r.ok) throw new Error("HTTP " + r.status);
      const data = await r.json();
      const blob = new Blob([JSON.stringify(data, null, 1)], { type: "application/json" });
      const a = Object.assign(document.createElement("a"), {
        href: URL.createObjectURL(blob),
        download: "festmesh-day-" + new Date().toISOString().slice(0, 10) + ".json",
      });
      document.body.appendChild(a); a.click(); a.remove();
      setTimeout(() => URL.revokeObjectURL(a.href), 5000);
      btn.textContent = data.length + " min ✓";
    } catch (e) {
      btn.textContent = "No log yet";
    }
    setTimeout(() => (btn.textContent = old), 2500);
  };
})();
