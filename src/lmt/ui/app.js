// Live Meeting Transcriber — browser client. No build step, no external assets.
const ICONS = {
  "audio-lines": '<path d="M2 10v3"/><path d="M6 6v11"/><path d="M10 3v18"/><path d="M14 8v7"/><path d="M18 5v13"/><path d="M22 10v3"/>',
  mic: '<path d="M12 2a3 3 0 0 0-3 3v7a3 3 0 0 0 6 0V5a3 3 0 0 0-3-3Z"/><path d="M19 10v2a7 7 0 0 1-14 0v-2"/><line x1="12" x2="12" y1="19" y2="22"/>',
  volume: '<path d="M11 4.7a.7.7 0 0 0-1.2-.5L6.4 7.6A1.4 1.4 0 0 1 5.4 8H3a1 1 0 0 0-1 1v6a1 1 0 0 0 1 1h2.4a1.4 1.4 0 0 1 1 .4l3.4 3.4a.7.7 0 0 0 1.2-.5z"/><path d="M16 9a5 5 0 0 1 0 6"/><path d="M19.4 18.4a9 9 0 0 0 0-12.8"/>',
  search: '<circle cx="11" cy="11" r="8"/><path d="m21 21-4.3-4.3"/>',
  download: '<path d="M12 15V3"/><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><path d="m7 10 5 5 5-5"/>',
  sun: '<circle cx="12" cy="12" r="4"/><path d="M12 2v2"/><path d="M12 20v2"/><path d="m4.9 4.9 1.4 1.4"/><path d="m17.7 17.7 1.4 1.4"/><path d="M2 12h2"/><path d="M20 12h2"/><path d="m6.3 17.7-1.4 1.4"/><path d="m19.1 4.9-1.4 1.4"/>',
  moon: '<path d="M12 3a6 6 0 0 0 9 9 9 9 0 1 1-9-9Z"/>',
  "chevrons-down": '<path d="m7 6 5 5 5-5"/><path d="m7 13 5 5 5-5"/>',
  "panel-right": '<rect width="18" height="18" x="3" y="3" rx="2"/><path d="M15 3v18"/>',
  "chevron-down": '<path d="m6 9 6 6 6-6"/>',
  pip: '<path d="M21 9V6a2 2 0 0 0-2-2H5a2 2 0 0 0-2 2v10a2 2 0 0 0 2 2h4"/><rect width="10" height="7" x="12" y="13" rx="1"/>',
  sliders: '<path d="M4 6h9"/><path d="M17 6h3"/><circle cx="15" cy="6" r="2"/><path d="M4 12h3"/><path d="M11 12h9"/><circle cx="9" cy="12" r="2"/><path d="M4 18h11"/><path d="M19 18h1"/><circle cx="17" cy="18" r="2"/>',
  x: '<path d="M18 6 6 18"/><path d="m6 6 12 12"/>',
};
const svg = (name) => `<svg viewBox="0 0 24 24" aria-hidden="true">${ICONS[name] || ""}</svg>`;
const paintIcons = (root = ROOT) => root.querySelectorAll("i[data-icon]").forEach((el) => { el.innerHTML = svg(el.dataset.icon); });

let ROOT = document;
const $ = (s, el = ROOT) => el.querySelector(s);
const esc = (s) => s.replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
const clock = (sec) => { sec = Math.max(0, Math.floor(sec)); const h = (sec / 3600) | 0, m = ((sec % 3600) / 60) | 0, s = sec % 60;
  return (h ? h + ":" + String(m).padStart(2, "0") : String(m).padStart(2, "0")) + ":" + String(s).padStart(2, "0"); };

// ───────── State ─────────
const S = {
  ws: null, online: false, engine: { status: "stopped", model: "en", language: "en-US", models: {}, error: "" },
  devices: { mics: [], monitors: [], default_mic: "", default_monitor: "" }, demo: false, gpu: null,
  recording: false, title: "", segments: [], speakers: [], names: {}, partial: { mic: "", sys: "" },
  follow: true, query: "", match: 0, matches: 0, elapsed: 0, lag: 0,
};
const CJK = /[\u3040-\u30ff\u3400-\u9fff\u3000-\u303f\uff00-\uffef]/;
const joinText = (a, b) => (CJK.test(a.slice(-1)) || CJK.test(b[0] || "") ? a + b : a + " " + b);
const PAUSE_GAP = 2; // seconds of silence that start a new line (keep in sync with transcript.PAUSE_GAP)
const SP_COLORS = ["--sp-1", "--sp-2", "--sp-3", "--sp-4", "--sp-5", "--sp-6", "--sp-7"];
const spColor = (key) => key === "you" ? "var(--sp-you)" : key === "others" ? "var(--sp-1)"
  : `var(${SP_COLORS[(parseInt(key.split(":")[1] || "1", 10) - 1) % SP_COLORS.length]})`;
const nameOf = (key) => S.names[key] || (key === "you" ? "You" : key === "others" ? "Others" : "Speaker " + key.split(":")[1]);
const initials = (name) => { const m = /^Speaker (\d+)$/.exec(name); if (m) return "S" + m[1];
  const p = name.trim().split(/\s+/); return ((p[0]?.[0] || "?") + (p.length > 1 ? p[p.length - 1][0] : "")).toUpperCase(); };

// ───────── Theme ─────────
const setTheme = (t) => { ROOT.documentElement.dataset.theme = t; localStorage.setItem("lmt-theme", t);
  $("#btn-theme").innerHTML = `<i data-icon="${t === "dark" ? "sun" : "moon"}"></i>`; paintIcons($("#btn-theme")); };
setTheme(localStorage.getItem("lmt-theme") || (matchMedia("(prefers-color-scheme: light)").matches ? "light" : "dark"));

// ───────── Socket ─────────
function connect() {
  const ws = new WebSocket(`ws://${location.host}/ws`);
  S.ws = ws;
  ws.onopen = () => { S.online = true; renderChrome(); };
  ws.onclose = () => { S.online = false; renderChrome(); setTimeout(connect, 1000); };
  ws.onmessage = (e) => onMessage(JSON.parse(e.data));
}
const send = (o) => S.ws?.readyState === 1 && S.ws.send(JSON.stringify(o));

function loadSession(sess) {
  if (!sess) return;
  S.segments = sess.segments; S.names = sess.names || {}; S.speakers = sess.speakers || [];
  if (ROOT.activeElement !== $("#title")) { S.title = sess.title; $("#title").value = sess.title; }
}

function onMessage(m) {
  switch (m.type) {
    case "state":
      S.engine = m.engine; S.devices = m.devices; S.demo = m.demo; S.gpu = m.gpu; S.recording = m.recording;
      loadSession(m.session); renderAll(); break;
    case "recording":
      S.recording = m.recording; loadSession(m.session);
      S.partial = { mic: "", sys: "" };
      if (m.recording) { S.follow = true; S.elapsed = 0; }
      renderAll(); break;
    case "gpu": S.gpu = m.gpu; renderPanel(); break;
    case "partial": S.partial[m.channel] = m.text; scheduleRender(); break;
    case "final":
      for (const s of m.segments) { S.segments.push(s); }
      S.segments.sort((a, b) => a.start - b.start || a.id - b.id);
      S.speakers = m.speakers; S.names = Object.fromEntries(m.speakers.map((x) => [x.key, x.name]));
      scheduleRender(); renderPanel(); break;
    case "speakers":
      S.speakers = m.speakers; S.names = Object.fromEntries(m.speakers.map((x) => [x.key, x.name]));
      scheduleRender(); renderPanel(); break;
    case "title": S.title = m.title; if (ROOT.activeElement !== $("#title")) $("#title").value = m.title; break;
    case "levels":
      S.elapsed = m.elapsed; S.lag = m.lag; setMeter("mic", m.mic); setMeter("sys", m.sys);
      $("#timer").textContent = clock(S.elapsed);
      $("#chip-lag .chip-text").textContent = (m.lag < 0.05 ? "live" : m.lag < 1 ? Math.round(m.lag * 1000) + " ms lag" : m.lag.toFixed(1) + " s lag"); break;
    case "warn": toast(m.message, true, "warn"); break;
    case "error": toast(m.message, true); break;
  }
}

function setMeter(ch, v) {
  const s = `scaleX(${Math.min(1, v)})`;
  $("#lv-" + ch).style.transform = s; $("#meter-" + ch).style.transform = s;
}

// ───────── Rendering ─────────
let raf = 0;
const scheduleRender = () => { if (!raf) raf = requestAnimationFrame(() => { raf = 0; renderTranscript(); }); };

function renderAll() { renderChrome(); renderPanel(); renderTranscript(); }

function renderChrome() {
  const e = S.engine, chip = $("#chip-engine");
  const state = !S.online ? "offline" : e.status;
  chip.dataset.state = state;
  $(".chip-text", chip).textContent = S.recording && state === "ready" ? "Live" : { offline: "Reconnecting", ready: "Ready", starting: "Loading model", error: "Engine error", stopped: "Stopped" }[state];
  $("#chip-lag").hidden = !S.recording;
  const rec = $("#btn-rec"), ready = e.status === "ready" && S.online;
  rec.classList.toggle("on", S.recording);
  $(".rec-label", rec).textContent = S.recording ? "Stop" : "Start";
  rec.setAttribute("aria-label", S.recording ? "Stop captions" : "Start captions");
  rec.disabled = !S.recording && !ready;
  
  $("#timer").textContent = clock(S.recording ? S.elapsed : 0);
  $("#btn-follow").setAttribute("aria-pressed", S.follow);
  $("#jump").hidden = S.follow || !S.recording;
  const title = $("#empty-title"), note = $("#empty-note");
  if (e.status === "error") { title.textContent = "The speech engine didn’t start"; note.textContent = e.error; }
  else if (e.status === "starting" || !S.online) { title.textContent = e.detail?.startsWith("First run") ? "Setting up (first run only)" : "Loading the speech model"; note.textContent = e.detail?.startsWith("First run") ? e.detail + ". This can take several minutes on a slow connection." : "This takes about 10 seconds after launch."; }
  else { title.textContent = "No captions yet"; note.textContent = S.demo ? "Demo mode: a recorded council meeting plays as the meeting audio." : ""; }
}

function fillSelect(sel, items, current, extra = []) {
  const opts = [...extra, ...items.map((d) => [d.name, d.description])];
  const prev = sel.value || current;
  sel.innerHTML = opts.map(([v, l]) => `<option value="${esc(v)}">${esc(l)}</option>`).join("");
  sel.value = opts.some(([v]) => v === prev) ? prev : (opts.some(([v]) => v === current) ? current : opts[0]?.[0] ?? "");
}

function renderPanel() {
  const d = S.devices, e = S.engine;
  fillSelect($("#sel-mic"), d.mics, d.default_mic, [["", "Off"]]);
  fillSelect($("#sel-sys"), d.monitors, d.default_monitor, [["", "Off"]]);
  $("#sel-mic").disabled = $("#sel-sys").disabled = S.recording || S.demo;
  if (S.demo) $("#audio-hint").textContent = "Demo mode — a recorded meeting file replaces live audio capture.";
  const models = Object.entries(e.models || {});
  $("#sel-model").innerHTML = models.map(([k, v]) => `<option value="${k}">${esc(v.label)}</option>`).join("");
  $("#sel-model").value = e.model; $("#sel-model").disabled = S.recording || e.status === "starting";
  const langs = e.models?.[e.model]?.languages || ["en-US"];
  const LN = { "en-US": "English", "ja-JP": "日本語 (Japanese)", auto: "Auto-detect", mix: "Indonesia + 日本語 (mixed)" };
  $("#sel-lang").innerHTML = langs.map((l) => `<option value="${l}">${LN[l] || l}</option>`).join("");
  $("#sel-lang").value = langs.includes(e.language) ? e.language : langs[0];
  $("#sel-lang").disabled = S.recording || langs.length < 2;
  const g = S.gpu; $("#gpu").hidden = !g;
  if (g) { $("#gpu-name").textContent = g.name.replace("NVIDIA GeForce ", ""); $("#gpu-val").textContent = `${(g.used_mib / 1024).toFixed(1)} / ${(g.total_mib / 1024).toFixed(1)} GB`;
    $("#gpu-bar").style.width = (100 * g.used_mib / g.total_mib).toFixed(0) + "%"; }

  const list = $("#speakers"); $("#speakers-empty").hidden = S.speakers.length > 0;
  if (list.contains(ROOT.activeElement) && ROOT.activeElement.tagName === "INPUT") return; // don't clobber a rename in progress
  list.innerHTML = S.speakers.map((s) => `
    <li class="sp-row" style="--sp:${spColor(s.key)}" data-key="${esc(s.key)}">
      <button class="sp-name" title="Rename">${esc(s.name)}</button>
      <span class="sp-meta mono">${s.words} words</span>
      <span class="sp-bar"><span style="width:${(s.share * 100).toFixed(0)}%"></span></span>
    </li>`).join("");
}

function turns() {
  const out = [];
  for (const s of S.segments) {
    const last = out[out.length - 1];
    const run = { text: s.text, lang: s.lang || "", ruby: Array.isArray(s.ruby) ? s.ruby : [] };
    if (last && last.speaker === s.speaker && s.start - last.end <= PAUSE_GAP) {
      const gap = CJK.test(last.text.slice(-1)) || CJK.test(s.text[0] || "") ? "" : " ";
      last.text = last.text + gap + s.text;
      last.romaji = (last.romaji + " " + (s.romaji || "")).trim();
      last.end = s.end;
      last.runs.push({ ...run, gap });
    } else {
      out.push({ speaker: s.speaker, text: s.text, romaji: s.romaji || "", start: s.start, end: s.end, runs: [{ ...run, gap: "" }] });
    }
  }
  return out;
}

function renderRunsHtml(runs) {
  return runs.map((r) => {
    const inner = r.ruby && r.ruby.length
      ? r.ruby.map(([surf, rd]) => (rd ? `<ruby>${esc(surf)}<rt>${esc(rd)}</rt></ruby>` : esc(surf))).join("")
      : esc(r.text);
    const body = r.lang ? `<span class="seg" data-lang="${esc(r.lang)}">${inner}</span>` : inner;
    return (r.gap || "") + body;
  }).join("");
}

function highlight(text, q, state) {
  if (!q) return esc(text);
  const re = new RegExp(q.replace(/[.*+?^${}()|[\]\\]/g, "\\$&"), "gi");
  let out = "", i = 0, m;
  while ((m = re.exec(text))) {
    out += esc(text.slice(i, m.index));
    out += `<mark class="${state.n === S.match ? "cur" : ""}" data-n="${state.n}">${esc(m[0])}</mark>`;
    state.n++; i = m.index + m[0].length;
    if (!m[0].length) re.lastIndex++;
  }
  return out + esc(text.slice(i));
}

function turnEl(cls = "turn") {
  const el = document.createElement("article"); el.className = cls;
  el.innerHTML = '<div class="meta"><span class="who"></span><span class="ts"></span></div><p class="text" lang="ja"></p><p class="romaji" hidden></p>';
  return el;
}
// Update a node's text without replacing it when the new text only extends the old one,
// so a selection inside a growing line survives.
function setText(node, text) {
  const old = node.textContent;
  if (old === text) return;
  if (old && text.startsWith(old) && node.lastChild?.nodeType === 3) node.appendChild(document.createTextNode(text.slice(old.length)));
  else node.textContent = text;
}
function fillTurn(el, x, text, romaji, ts, runs = null) {
  el.style.setProperty("--sp", spColor(x));
  setText($(".who", el), nameOf(x)); setText($(".ts", el), clock(ts));
  const p = $(".text", el);
  if (runs !== null) {
    const html = renderRunsHtml(runs);
    if (p.dataset.html !== html) { p.innerHTML = html; p.dataset.html = html; }
  } else if (text !== null) {
    delete p.dataset.html;
    setText(p, text);
  }
  const r = $(".romaji", el); r.hidden = !romaji; setText(r, romaji || "");
}

function renderTranscript() {
  const root = $("#transcript"), live = $("#live"), q = S.query.trim(), t = turns();
  if (q) {                                   // searching: rebuild with highlights (only while a query is typed)
    const st = { n: 0 };
    root.innerHTML = "";
    t.forEach((x) => { const el = turnEl(); fillTurn(el, x.speaker, null, x.romaji, x.start); $(".text", el).innerHTML = highlight(x.text, q, st); root.appendChild(el); });
    S.matches = st.n; const qc = $("#q-count"); qc.hidden = false; qc.textContent = st.n ? `${Math.min(S.match + 1, st.n)}/${st.n}` : "0";
  } else {
    $("#q-count").hidden = true;
    if (root.dataset.mode === "search") root.innerHTML = "";
    t.forEach((x, i) => {
      let el = root.children[i];
      if (!el) { el = turnEl("turn" + (i >= 1 ? " enter" : "")); root.appendChild(el); }
      fillTurn(el, x.speaker, null, x.romaji, x.start, x.runs);
    });
    while (root.children.length > t.length) root.lastChild.remove();
  }
  root.dataset.mode = q ? "search" : "";
  // in-progress speech lives in its own container: it is rewritten constantly and is hidden from screen readers
  const rows = [];
  for (const ch of ["sys", "mic"]) {
    const p = S.partial[ch]; if (!p) continue;
    rows.push([ch === "mic" ? "you" : ([...S.segments].reverse().find((s) => s.channel === "sys")?.speaker || "others"), p]);
  }
  while (live.children.length > rows.length) live.lastChild.remove();
  rows.forEach(([key, p], i) => {
    let el = live.children[i]; if (!el) { el = turnEl("turn live"); live.appendChild(el); }
    fillTurn(el, key, p, "", S.elapsed);
  });
  $("#app").classList.toggle("has-content", t.length > 0 || rows.length > 0 || S.recording);
  if (S.follow) { const sc = $("#scroller"); programmatic = true; sc.scrollTop = sc.scrollHeight; requestAnimationFrame(() => (programmatic = false)); }
}

// ───────── Interactions ─────────
let programmatic = false;
$("#scroller").addEventListener("scroll", () => {
  if (programmatic) return;
  const sc = $("#scroller"), near = sc.scrollHeight - sc.scrollTop - sc.clientHeight < 80;
  if (near !== S.follow && S.recording) { S.follow = near; renderChrome(); }
});
const setFollow = (v) => { S.follow = v; renderChrome(); if (v) scheduleRender(); };
$("#btn-follow").onclick = () => setFollow(!S.follow);
$("#jump").onclick = () => setFollow(true);

const toggleRec = () => {
  if (S.recording) return send({ type: "stop" });
  if (S.engine.status !== "ready") return;
  send({ type: "start", mic: $("#sel-mic").value || null, sys: $("#sel-sys").value || null,
    language: $("#sel-lang").value, title: $("#title").value });
};
$("#btn-rec").onclick = toggleRec;


$("#btn-theme").onclick = () => setTheme(ROOT.documentElement.dataset.theme === "dark" ? "light" : "dark");
const setSheet = (open) => { $("#panel").hidden = !open; $("#btn-panel").setAttribute("aria-expanded", String(open)); if (open) renderPanel(); };
$("#btn-panel").onclick = () => setSheet($("#panel").hidden);
$("#btn-panel-close").onclick = () => setSheet(false);

// Float on top: Document Picture-in-Picture gives a real always-on-top window (Chromium 116+).
const pipBtn = $("#btn-pip");
if ("documentPictureInPicture" in window) pipBtn.hidden = false;
pipBtn.onclick = async () => {
  if (window.documentPictureInPicture.window) { window.documentPictureInPicture.window.close(); return; }
  const w = await window.documentPictureInPicture.requestWindow({ width: 420, height: 620 });
  const app = $("#app"), home = app.parentNode, doc = w.document;
  const css = doc.createElement("link"); css.rel = "stylesheet"; css.href = "/static/app.css"; doc.head.appendChild(css);
  doc.documentElement.dataset.theme = document.documentElement.dataset.theme;
  doc.body.appendChild(app); ROOT = doc;
  $("#empty-note").textContent = "";
  doc.addEventListener("keydown", onKey);
  w.addEventListener("pagehide", () => { home.insertBefore(app, home.querySelector("script")); ROOT = document; setTheme(localStorage.getItem("lmt-theme") || "dark"); renderAll(); });
  scheduleRender();
};

let tt; $("#title").addEventListener("input", (e) => { clearTimeout(tt); tt = setTimeout(() => send({ type: "title", title: e.target.value }), 400); });
$("#title").addEventListener("keydown", (e) => { if (e.key === "Enter") e.target.blur(); });

$("#sel-model").onchange = (e) => send({ type: "engine", model: e.target.value });
$("#sel-lang").onchange = (e) => { S.engine.language = e.target.value; };

$("#speakers").addEventListener("click", (e) => {
  const btn = e.target.closest(".sp-name"); if (!btn || btn.tagName === "INPUT") return;
  const key = btn.closest(".sp-row").dataset.key, input = document.createElement("input");
  input.className = "sp-name"; input.value = S.names[key] || nameOf(key); input.maxLength = 40; btn.replaceWith(input); input.focus(); input.select();
  const done = (ok) => { if (!input.isConnected) return; if (ok) send({ type: "rename", key, name: input.value }); renderPanel(); };
  input.onkeydown = (ev) => { if (ev.key === "Enter") done(true); if (ev.key === "Escape") done(false); };
  input.onblur = () => done(true);
});

// export menu
const menu = $("#menu-export"), exBtn = $("#btn-export");
const closeMenu = () => { menu.hidden = true; exBtn.setAttribute("aria-expanded", "false"); };
exBtn.onclick = (e) => { e.stopPropagation(); menu.hidden = !menu.hidden; exBtn.setAttribute("aria-expanded", String(!menu.hidden)); };
document.addEventListener("click", closeMenu);

// search
const searchBox = $("#search"), q = $("#q");
const openSearch = () => { searchBox.classList.add("open"); q.focus(); };
$("#btn-search").onclick = () => (searchBox.classList.contains("open") && !q.value ? searchBox.classList.remove("open") : openSearch());
q.addEventListener("input", () => { S.query = q.value; S.match = 0; S.follow = false; renderChrome(); renderTranscript(); jumpToMatch(); });
q.addEventListener("keydown", (e) => {
  if (e.key === "Enter" && S.matches) { S.match = (S.match + (e.shiftKey ? S.matches - 1 : 1)) % S.matches; renderTranscript(); jumpToMatch(); }
  if (e.key === "Escape") { q.value = ""; S.query = ""; searchBox.classList.remove("open"); q.blur(); renderTranscript(); }
});
const jumpToMatch = () => $(`mark[data-n="${S.match}"]`)?.scrollIntoView({ block: "center" });

function onKey(e) {
  const typing = /INPUT|SELECT|TEXTAREA/.test(ROOT.activeElement.tagName);
  if (e.key === "Escape") { closeMenu(); setSheet(false); }
  if (typing || e.metaKey || e.ctrlKey || e.altKey) return;
  if (e.key === " ") { e.preventDefault(); toggleRec(); }
  else if (e.key === "/") { e.preventDefault(); openSearch(); }
  else if (e.key.toLowerCase() === "f") setFollow(!S.follow);
  else if (e.key.toLowerCase() === "t") $("#btn-theme").click();
}
document.addEventListener("keydown", onKey);

function toast(msg, isErr, key) {
  const box = $("#toasts");
  if (key && box.querySelector(`[data-k="${key}"]`)) return;      // de-dupe repeating warnings
  const el = document.createElement("div"); el.className = "toast" + (isErr ? " err" : ""); el.textContent = msg; if (key) el.dataset.k = key;
  box.appendChild(el); setTimeout(() => el.remove(), 6000);
}

paintIcons(); renderChrome(); connect();

// ───────── Pair phone ─────────
const pairState = { timer: null };
async function loadDevices() {
  try {
    const { devices } = await (await fetch("/api/devices")).json();
    const ul = $("#pair-devices");
    ul.innerHTML = devices.map((d) => `<li class="pair-dev"><span>${esc(d.name)} <small>last seen ${new Date(d.last_seen * 1000).toLocaleString()}</small></span>
      <button class="btn" data-revoke="${esc(d.id)}" type="button">Revoke</button></li>`).join("");
    ul.querySelectorAll("[data-revoke]").forEach((b) => { b.onclick = async () => { await fetch("/api/devices/" + b.dataset.revoke, { method: "DELETE" }); loadDevices(); }; });
  } catch { /* offline: the connection chip already says so */ }
}
$("#btn-pair").onclick = async () => {
  try {
    const r = await (await fetch("/api/pair/new", { method: "POST" })).json();
    $("#pair-code").textContent = r.code;
    $("#pair-qr").hidden = !r.lan;
    if (r.lan) $("#pair-qr").src = "/api/pair/qr.svg?code=" + encodeURIComponent(r.code) + "&t=" + Date.now();
    const fp = r.fingerprint ? r.fingerprint.replace(/(.{4})(?=.)/g, "$1 ") : "";
    $("#pair-meta").textContent = (r.urls.length ? "Address: " + r.urls.join(", ") + ". " : "") + (fp ? "Certificate fingerprint (SHA-256), shown on the phone too when you type the code: " + fp + ". " : "") + (r.warning || "");
    $("#pair-box").hidden = false;
    clearTimeout(pairState.timer);
    pairState.timer = setTimeout(() => { $("#pair-box").hidden = true; }, r.expires_in * 1000);
  } catch { toast("Could not create a pairing code", true, "pair"); }
};
$("#btn-panel").addEventListener("click", () => { if (!$("#panel").hidden) loadDevices(); });
