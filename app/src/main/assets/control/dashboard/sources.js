/*
 * FestMesh organiser dashboard: data sources. Both give the same snapshots (see analytics.js).
 *  - mesh: the staff phone's GET ../history (one snapshot a minute, 24 h) with the pair code,
 *          re-read every 30 s for new minutes.
 *  - sim:  FestCrowdModel.festivalDay() (../crowd-model.js), replayed from 21:00, 1 s = 1 min.
 * Rule (dashboard plan): mesh while it counts 100+ people; back to sim only after 2 min under 80.
 * ?sim or ?mesh in the address forces one.
 */
(function (g) {
  "use strict";
  const params = new URLSearchParams(location.search);
  const FORCED = params.has("sim") ? "sim" : params.has("mesh") ? "mesh" : null;

  function lineupFromJson(list) {                 // "HH:MM" -> unix s today (after-midnight sets: tomorrow)
    const day = new Date(); day.setHours(0, 0, 0, 0);
    const base = Math.floor(day / 1000);
    const t = (hhmm) => { const [h, m] = hhmm.split(":").map(Number); let v = base + h * 3600 + m * 60; if (h < 12) v += 86400; return v; };
    return list.map((s) => ({ ...s, startT: t(s.start), endT: t(s.end) }));
  }

  class Sources {
    constructor(onUpdate) {
      this.onUpdate = onUpdate;
      this.mode = FORCED || "sim";
      this.forced = FORCED;
      this.mesh = { snaps: [], lastT: 0, ok: false, error: null, below80Since: null };
      this.sim = { day: null, i: 0, speed: 1, playing: true };
      this.lineupJson = [];
      this.code = sessionStorage.getItem("fm-code") || "";
    }

    async start() {
      try { this.lineupJson = lineupFromJson(await (await fetch("lineup.json", { cache: "no-store" })).json()); } catch (e) { this.lineupJson = []; }
      await this.startSim();
      if (this.forced !== "sim") { this.pollMesh(); setInterval(() => this.pollMesh(), 30000); }
      setInterval(() => this.tick(), 1000);
      this.emit();
    }

    async startSim() {
      if (!g.FestCrowdModel) await new Promise((res) => { const s = document.createElement("script"); s.src = "../crowd-model.js"; s.onload = res; s.onerror = res; document.head.appendChild(s); });
      if (!g.FestCrowdModel) return;
      this.sim.day = g.FestCrowdModel.festivalDay({ attendance: 40000 });
      this.sim.i = Math.max(0, this.sim.day.snapshots.findIndex((x) => new Date(x.t * 1000).getHours() === 21));
    }

    setCode(c) { this.code = c; sessionStorage.setItem("fm-code", c); this.mesh.snaps = []; this.mesh.lastT = 0; this.pollMesh(); }

    async pollMesh() {
      if (!this.code) { this.mesh.error = "code"; this.emit(); return; }
      try {
        const since = this.mesh.lastT ? this.mesh.lastT + 1 : Math.floor(Date.now() / 1000) - 24 * 3600;
        const r = await fetch("../history?since=" + since, { headers: { "X-Pair-Code": this.code }, cache: "no-store" });
        if (r.status === 401) { this.mesh.error = "code"; this.code = ""; sessionStorage.removeItem("fm-code"); this.emit(); return; }
        if (!r.ok) throw new Error("HTTP " + r.status);
        const add = await r.json();
        for (const s of add) if (s.t > this.mesh.lastT) { this.mesh.snaps.push(s); this.mesh.lastT = s.t; }
        this.mesh.ok = true; this.mesh.error = null;
      } catch (e) {
        this.mesh.ok = false; this.mesh.error = "offline";
      }
      this.decide();
      this.emit();
    }

    decide() {
      if (this.forced) { this.mode = this.forced; return; }
      const last = this.mesh.snaps[this.mesh.snaps.length - 1], total = last?.siteTotal || 0;
      if (this.mode === "sim" && this.mesh.ok && total >= 100) { this.mode = "mesh"; this.mesh.below80Since = null; }
      else if (this.mode === "mesh") {
        if (!this.mesh.ok || total < 80) {
          this.mesh.below80Since = this.mesh.below80Since || Date.now();
          if (Date.now() - this.mesh.below80Since > 120000) this.mode = "sim";
        } else this.mesh.below80Since = null;
      }
    }

    tick() {
      if (this.mode !== "sim" || !this.sim.day || !this.sim.playing) return;
      this.sim.i = Math.min(this.sim.day.snapshots.length - 1, this.sim.i + this.sim.speed);
      if (this.sim.i >= this.sim.day.snapshots.length - 1) this.sim.playing = false;
      this.emit();
    }

    seek(i) { if (this.sim.day) { this.sim.i = Math.max(0, Math.min(this.sim.day.snapshots.length - 1, i)); this.emit(); } }

    /** What the screens show now. */
    view() {
      if (this.mode === "mesh") return { mode: "mesh", snaps: this.mesh.snaps, lineup: this.lineupJson, error: this.mesh.error };
      const d = this.sim.day;
      return { mode: "sim", snaps: d ? d.snapshots.slice(0, this.sim.i + 1) : [], lineup: d ? d.lineup : [], day: d, i: this.sim.i,
        error: this.forced === "sim" ? null : this.mesh.error, meshCount: this.mesh.snaps[this.mesh.snaps.length - 1]?.siteTotal ?? null };
    }

    emit() { this.onUpdate(this.view()); }
  }

  g.FestSources = Sources;
})(window);
