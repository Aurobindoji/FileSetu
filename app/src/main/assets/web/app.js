"use strict";
(() => {
  const $ = id => document.getElementById(id);

  // ------------------------------------------------------------------ texts

  const TEXTS = {
    loginTitle: ["फ़ोन पर दिख रहा 4 अंकों का PIN लिखें", "Enter the 4-digit PIN shown on the phone"],
    loginSub: ["PIN FileSetu ऐप की स्क्रीन पर है।", "The PIN is on the FileSetu app's screen."],
    connect: ["जुड़ें", "Connect"],
    need4: ["कृपया 4 अंकों का PIN लिखें।", "Please enter 4 digits."],
    badPin: ["गलत PIN। फ़ोन की स्क्रीन पर लिखा PIN डालें।", "Wrong PIN. Check the PIN on the phone."],
    wait: ["कई बार गलत PIN डाला गया। {0} सेकंड बाद कोशिश करें।", "Too many wrong PINs. Try again in {0} seconds."],
    noContact: ["फ़ोन से संपर्क नहीं हो सका। क्या ऐप में सर्वर चालू है?", "Could not reach the phone. Is the server on in the app?"],
    pinAgain: ["PIN दोबारा डालें।", "Please enter the PIN again."],
    connected: ["जुड़ा: {0}", "Connected: {0}"],
    idle: ["{0} मिनट काम न होने पर सर्वर अपने आप बंद होगा", "The server stops by itself after {0} idle minutes"],
    live: ["● जुड़ा हुआ", "● Connected"],
    offline: ["● फिर जुड़ रहा है...", "● Reconnecting..."],
    sound: ["नई फ़ाइल की आवाज़", "Sound for new files"],
    light: ["☀ लाइट", "☀ Light"],
    dark: ["🌙 डार्क", "🌙 Dark"],
    close: ["बंद करें", "Close"],
    sendTitle: ["⬆ मोबाइल को भेजें", "⬆ Send to phone"],
    dropMain: ["फ़ाइलें या folder यहाँ खींचकर छोड़ें", "Drop files or folders here"],
    dropSub: ["या यहाँ click करके चुनें। Ctrl+V से screenshot भी भेज सकते हैं।", "or click to choose. Ctrl+V sends a screenshot."],
    clearDone: ["पूरी हुई हटाएँ", "Clear finished"],
    clear: ["साफ़ करें", "Clear"],
    clearGot: ["ली हुई हटाएँ", "Clear downloaded"],
    receivedTitle: ["मोबाइल को भेजी जा चुकी", "Sent to phone"],
    none: ["अभी कोई नहीं।", "None yet."],
    onPhone: ["✓ फ़ोन में सेव", "✓ Saved on phone"],
    otherPc: ["फ़ोन में आ रही हैं", "Arriving on the phone"],
    asking: ["फ़ोन पर “स्वीकार करें” दबाएँ...", "Press “Accept” on the phone..."],
    queued: ["कतार में", "Queued"],
    sending: ["भेजी जा रही है", "Sending"],
    resuming: ["संपर्क टूटा। {0} से आगे भेजी जाएगी...", "Connection lost. Going on from {0}..."],
    refused: ["✕ फ़ोन पर अस्वीकार हुई", "✕ Refused on the phone"],
    noSpace: ["✕ फ़ोन में जगह कम है: {0} चाहिए, {1} खाली है", "✕ Not enough space on the phone: {0} needed, {1} free"],
    failed: ["✕ नहीं भेजी जा सकी", "✕ Could not be sent"],
    cancelled: ["रद्द", "Cancelled"],
    cancel: ["रद्द करें", "Cancel"],
    retry: ["फिर भेजें", "Retry"],
    emptyFolder: ["इसमें कोई फ़ाइल नहीं मिली।", "No files found in it."],
    tooMany: ["एक बार में 2000 फ़ाइलें तक भेजें।", "Send at most 2000 files at a time."],
    fromPhone: ["⬇ मोबाइल से लें", "⬇ From phone"],
    zip: ["सभी ZIP में", "All as ZIP"],
    noOutbox: ["फ़ोन पर अभी कोई फ़ाइल नहीं चुनी गई।", "No files chosen on the phone yet."],
    ready: ["तैयार", "Ready"],
    getting: ["आ रही है", "Downloading"],
    got: ["✓ ले ली गई", "✓ Downloaded"],
    missing: ["✕ फ़ोन पर यह फ़ाइल अब नहीं खुलती। उसे ऐप में दोबारा जोड़ें।", "✕ The phone cannot open this file any more. Add it again in the app."],
    get: ["डाउनलोड", "Download"],
    getAgain: ["फिर डाउनलोड", "Again"],
    dlNow: ["⬇ अभी डाउनलोड करें", "⬇ Download now"],
    newFiles: ["फ़ोन से {0} नई फ़ाइल आई", "{0} new file(s) from the phone"],
    hint: ["फ़ाइल browser को दे दी गई है। Downloads में न दिखे तो browser की download सूची खोलें और “Keep / रखें” चुनें; browser कभी-कभी http की फ़ाइलें रोक लेता है।",
      "The file was handed to your browser. If it is not in Downloads, open the browser's download list and choose “Keep”; browsers sometimes hold back files sent over http."],
    gotIt: ["समझ गया", "Got it"],
    never: ["फिर न दिखाएँ", "Don't show again"],
    notesTitle: ["टेक्स्ट / लिंक (दोनों तरफ़)", "Text / links (both ways)"],
    notePh: ["नंबर, लिंक या छोटा नोट लिखें...", "A number, link or short note..."],
    sendNote: ["मोबाइल को भेजें", "Send to phone"],
    ctrlEnter: ["Ctrl+Enter से भी", "or Ctrl+Enter"],
    noNotes: ["अभी कोई टेक्स्ट नहीं।", "No text yet."],
    byPc: ["PC से", "From PC"],
    byPhone: ["फ़ोन से", "From phone"],
    copy: ["कॉपी", "Copy"],
    copied: ["✓ कॉपी हुआ", "✓ Copied"],
    remove: ["हटाएँ", "Remove"],
    mbTitle: ["📒 माप-पुस्तिका (MB) रजिस्टर", "📒 Measurement Book (MB) register"],
    mbPrint: ["🖨 प्रिंट / PDF", "🖨 Print / PDF"],
    mbNow: ["अभी बाहर", "Out now"],
    mbHist: ["पूरा इतिहास", "Full history"],
    mbFind: ["MB संख्या, व्यक्ति या कार्य खोजें...", "Search MB number, person or work..."],
    mbOut: ["बाहर: {0}", "Out: {0}"],
    mbIn: ["मेरे पास: {0}", "With me: {0}"],
    mbAll: ["कुल MB: {0}", "Total MBs: {0}"],
    mbEvery: ["सभी MB ({0})", "All MBs ({0})"],
    mbNoneOut: ["अभी कोई MB बाहर नहीं है।", "No MB is out now."],
    mbNone: ["कोई प्रविष्टि नहीं मिली।", "No entries found."],
    cNo: ["MB संख्या व कार्य", "MB No. & work"], cState: ["स्थिति", "Status"], cWho: ["व्यक्ति", "Person"],
    cWhen: ["दिनांक व समय", "Date & time"], cProof: ["सत्यापन", "Verification"], cPic: ["हस्ताक्षर / फ़ोटो", "Signature / photo"], cNote: ["टिप्पणी", "Remarks"],
    given: ["दी गई थी (वापस)", "Given (returned)"],
    returned: ["वापस मिली", "Returned"],
    vPin: ["PIN", "PIN"], vSig: ["हस्ताक्षर", "Signature"], vPhoto: ["फ़ोटो", "Photo"], vNone: ["मैनुअल", "Manual"],
    edited: ["✏ बाद में बदली गई", "✏ Changed later"],
  };

  // ------------------------------------------------------------ preferences

  const pref = {
    get(k) { try { return localStorage.getItem(k); } catch { return null; } },
    set(k, v) { try { localStorage.setItem(k, v); } catch { /* private window */ } },
  };
  let lang = pref.get("fs-lang") || ((navigator.language || "").startsWith("hi") ? "hi" : "en");
  let dark = pref.get("fs-theme") ? pref.get("fs-theme") === "dark" : matchMedia("(prefers-color-scheme: dark)").matches;
  let mute = pref.get("fs-mute") === "1";

  const t = (key, ...args) =>
    TEXTS[key][lang === "en" ? 1 : 0].replace(/\{(\d)\}/g, (_, i) => args[i]);

  // --------------------------------------------------------------- helpers

  /** Builds an element. Texts go in as text nodes, so nothing in a file name can become HTML. */
  function el(tag, props = {}, ...children) {
    const e = document.createElement(tag);
    for (const [k, v] of Object.entries(props)) {
      if (k === "class") e.className = v;
      else if (k.startsWith("on")) e.addEventListener(k.slice(2), v);
      else if (v !== undefined && v !== false) e.setAttribute(k, v === true ? "" : v);
    }
    e.append(...children.flat().filter(c => c !== null && c !== undefined && c !== ""));
    return e;
  }
  const show = (e, on) => { e.hidden = !on; };

  function size(n) {
    if (!(n > 0)) return "0 B";
    const i = Math.min(3, Math.floor(Math.log2(n) / 10));
    return i === 0 ? `${n} B` : `${(n / 2 ** (10 * i)).toFixed(i === 3 ? 2 : 1)} ${["", "KB", "MB", "GB"][i]}`;
  }
  const clock = ms => new Date(ms).toLocaleTimeString("en-GB", { hour: "2-digit", minute: "2-digit" });
  const dateTime = ms => new Date(ms).toLocaleString("en-GB", { day: "2-digit", month: "short", year: "numeric", hour: "2-digit", minute: "2-digit" });
  const percent = (part, all) => (all > 0 ? Math.min(100, (part / all) * 100) : 0);
  const sleep = ms => new Promise(r => setTimeout(r, ms));

  function nameEl(name) {
    const m = /\.([^.]{1,6})$/.exec(name);
    const ext = m ? m[1].toUpperCase() : "FILE";
    const kind = ext === "PDF" ? " pdf" : /^(XLSX?|CSV|ODS)$/.test(ext) ? " xls" : /^(JPE?G|PNG|WEBP|HEIC|GIF)$/.test(ext) ? " img" : "";
    return el("div", { class: "name", title: name }, el("span", { class: "ext" + kind }, ext), el("span", {}, name));
  }
  function barEl(pct, done) {
    const i = el("i");
    i.style.width = `${pct}%`;
    return el("div", { class: done ? "bar done" : "bar" }, i);
  }

  let toastTimer = 0;
  function toast(text) {
    $("toast").textContent = text;
    show($("toast"), true);
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => show($("toast"), false), 4000);
  }

  // --------------------------------------------------------------- session

  let state = null;
  let register = null;
  let live = null;
  let timer = 0;
  let failures = 0;

  function showLogin(message = "") {
    disconnect();
    show($("app"), false);
    show($("conn"), false);
    show($("login"), true);
    $("loginMsg").textContent = message;
    $("pin").value = "";
    $("pin").focus();
  }

  function online(on) {
    show($("conn"), true);
    $("conn").classList.toggle("off", !on);
    $("conn").textContent = t(on ? "live" : "offline");
  }

  function disconnect() {
    if (live) live.close();
    live = null;
    clearTimeout(timer);
  }

  /** Every call to the phone. A lost session leads to the PIN, wherever it is noticed. */
  async function api(path, options = {}) {
    const r = await fetch(path, { cache: "no-store", ...options });
    if (r.status === 401 && path !== "/api/login") showLogin(state ? t("pinAgain") : "");
    return r;
  }

  /** Gets the state and then listens for changes. Whatever goes wrong, it tries again. */
  async function connect() {
    disconnect();
    try {
      const r = await api("/api/state");
      if (r.status === 401) return;
      if (!r.ok) throw new Error(r.status);
      onState(await r.json());
      failures = 0;
    } catch {
      if (!state) showLogin(t("noContact"));
      else later();
      return;
    }
    live = new EventSource("/api/events");
    live.onopen = () => online(true);
    live.addEventListener("state", e => onState(JSON.parse(e.data)));
    live.addEventListener("mb", e => { register = JSON.parse(e.data); drawRegister(); });
    live.onerror = later;
  }

  function later() {
    online(false);
    disconnect();
    timer = setTimeout(connect, Math.min(15000, 1000 * 2 ** failures++));
  }

  $("loginForm").addEventListener("submit", async e => {
    e.preventDefault();
    const pin = $("pin").value.trim();
    if (pin.length !== 4) { $("loginMsg").textContent = t("need4"); return; }
    try {
      const r = await api("/api/login", { method: "POST", body: JSON.stringify({ pin }) });
      if (r.ok) { state = null; await connect(); }
      else if (r.status === 429) showLogin(t("wait", (await r.json()).wait));
      else showLogin(t("badPin"));
    } catch { $("loginMsg").textContent = t("noContact"); }
  });

  const known = new Set();
  const fresh = new Set();
  let firstState = true;

  function onState(s) {
    // Live updates leave out the texts when they did not change.
    if (!s.notes) s.notes = state ? state.notes : [];
    const hadMb = state && state.showMbOnPc;
    state = s;
    show($("login"), false);
    show($("app"), true);
    online(true);

    let news = false;
    for (const f of s.outbox) {
      if (!known.has(f.id) && f.downloadedCount === 0) {
        fresh.add(f.id);
        news = !firstState;
      }
      known.add(f.id);
    }
    firstState = false;
    if (news) chime();
    draw();
    if (s.showMbOnPc && !hadMb) loadRegister();
  }

  // --------------------------------------------------------------- drawing

  /** Draws a list again only when what it shows has changed, so clicks and scrolling are not disturbed. */
  const drawn = {};
  function list(id, items, make, empty) {
    const sign = lang + JSON.stringify(items);
    if (drawn[id] === sign) return;
    drawn[id] = sign;
    const rows = items.map(make);
    $(id).replaceChildren(...(rows.length || !empty ? rows : [el("div", { class: "empty" }, t(empty))]));
  }

  function draw() {
    const s = state;
    $("device").textContent = t("connected", s.device);
    $("device").title = t("idle", s.idleMinutes);
    list("outbox", s.outbox, outboxRow, "noOutbox");
    show($("zip"), s.outbox.length > 1);
    show($("clearOutbox"), s.outbox.some(f => f.downloadedCount > 0 && !f.transferring));
    // Files from this page are shown in the queue already; this is for a second PC.
    const others = s.incoming && !jobs.some(j => j.state === "sending") ? [s.incoming] : [];
    list("incoming", others, f => el("div", { class: "row" }, el("div", { class: "grow" },
      el("div", {}, `${t("otherPc")}: ${f.name}${f.files > 1 ? ` (+${f.files - 1})` : ""}`),
      barEl(percent(f.received, f.total)))));
    list("received", s.received, f => el("div", { class: "row" },
      el("div", { class: "grow" }, nameEl(f.name),
        el("div", { class: "sub" }, `${clock(f.time)} · `, el("span", { class: "ok" }, t("onPhone")))),
      el("span", { class: "sub" }, size(f.size))), "none");
    show($("clearReceived"), s.received.length > 0);
    list("notes", s.notes, noteRow, "noNotes");
    show($("clearNotes"), s.notes.length > 0);
    show($("mb"), s.showMbOnPc);
    drawBanner();
  }

  function outboxRow(f) {
    const pct = percent(f.sentBytes, f.size);
    const done = f.downloadedCount > 0 && !f.transferring;
    let status = el("span", {}, t("ready"));
    if (f.missing) status = el("span", { class: "err" }, t("missing"));
    else if (f.transferring) status = el("span", { class: "info" }, `${t("getting")} ${f.size > 0 ? pct.toFixed(0) + "% · " : ""}${size(f.sentBytes)}`);
    else if (done) status = el("span", { class: "ok" }, `${t("got")} · ${clock(f.lastDownloadedAt)}`);
    const isNew = fresh.has(f.id) && !done && !f.transferring;
    return el("div", { class: isNew ? "row fresh" : "row" },
      el("div", { class: "grow" }, nameEl(f.name),
        f.sourcePath ? el("div", { class: "sub path" }, `📁 ${f.sourcePath}`) : null,
        el("div", { class: "sub state" }, f.size > 0 ? `${size(f.size)} · ` : "", status),
        f.transferring || done ? barEl(done ? 100 : pct, done) : null),
      el("a", {
        class: done ? "btn small ghost" : "btn small", download: f.name,
        href: `/api/file/${encodeURIComponent(f.id)}/${encodeURIComponent(f.name)}`,
        onclick: () => taken([f.id]),
      }, t(done ? "getAgain" : "get")));
  }

  function noteRow(n) {
    // Links can be clicked; only http and https, never "javascript:".
    const parts = n.text.split(/(https?:\/\/[^\s<>"']+)/gi).map((p, i) =>
      i % 2 ? el("a", { href: p, target: "_blank", rel: "noopener noreferrer" }, p) : p);
    return el("div", { class: "row" },
      el("div", { class: "grow" },
        el("div", { class: n.fromPc ? "sub info" : "sub" }, `${t(n.fromPc ? "byPc" : "byPhone")} · ${clock(n.time)}`),
        el("div", { class: "text" }, parts),
        n.sourcePath ? el("div", { class: "sub path" }, `📁 ${n.sourcePath}`) : null),
      el("button", { class: "btn small ghost", type: "button", onclick: e => copy(n.text, e.currentTarget) }, t("copy")),
      el("button", { class: "btn small ghost", type: "button", "aria-label": t("remove"), title: t("remove"), onclick: () => del(`/api/text/${encodeURIComponent(n.id)}`) }, "✕"));
  }

  async function copy(text, button) {
    try { await navigator.clipboard.writeText(text); }
    catch { // the clipboard interface is not there on http pages
      const a = el("textarea", { readonly: true });
      a.value = text;
      document.body.append(a);
      a.select();
      document.execCommand("copy");
      a.remove();
    }
    button.textContent = t("copied");
    setTimeout(() => { button.textContent = t("copy"); }, 1500);
  }

  const del = path => api(path, { method: "DELETE" }).catch(() => toast(t("noContact")));
  $("clearOutbox").onclick = () => del("/api/outbox");
  $("clearReceived").onclick = () => del("/api/received");
  $("clearNotes").onclick = () => del("/api/text");

  // --------------------------------------------------------- phone -> PC

  let blink = 0;
  const waiting = () => state.outbox.filter(f => fresh.has(f.id) && f.downloadedCount === 0 && !f.transferring && !f.missing);

  function drawBanner() {
    const files = state ? waiting() : [];
    show($("banner"), files.length > 0);
    clearInterval(blink);
    document.title = "FileSetu";
    if (!files.length) return;
    $("bannerTitle").textContent = t("newFiles", files.length);
    $("bannerFiles").textContent = files.slice(0, 5).map(f => f.name).join(" · ") + (files.length > 5 ? " ..." : "");
    if (!document.hasFocus()) {
      let on = false;
      blink = setInterval(() => { on = !on; document.title = on ? `📥 ${t("newFiles", files.length)}` : "FileSetu"; }, 900);
    }
  }
  window.addEventListener("focus", drawBanner);

  /** The browser itself downloads: it shows the progress, can pause, and goes on after a break. */
  function taken(ids) {
    ids.forEach(id => fresh.delete(id));
    drawn.outbox = "";
    setTimeout(draw);
    if (pref.get("fs-hint") !== "off") show($("hint"), true);
  }
  $("bannerGet").onclick = async () => {
    const files = waiting();
    taken(files.map(f => f.id));
    for (const f of files) {
      const a = el("a", { href: `/api/file/${encodeURIComponent(f.id)}/${encodeURIComponent(f.name)}`, download: f.name });
      document.body.append(a);
      a.click();
      a.remove();
      await sleep(400); // browsers drop downloads that start in the same moment
    }
  };
  $("bannerClose").onclick = () => { fresh.clear(); drawn.outbox = ""; draw(); };
  $("zip").addEventListener("click", () => taken([...fresh]));
  $("hintOk").onclick = () => show($("hint"), false);
  $("hintNever").onclick = () => { pref.set("fs-hint", "off"); show($("hint"), false); };

  let audio = null;
  function chime() {
    if (mute) return;
    try {
      audio = audio || new AudioContext();
      [[587.33, 0, 0.22], [880, 0.11, 0.36]].forEach(([hz, at, len]) => {
        const o = audio.createOscillator(), g = audio.createGain(), start = audio.currentTime + at;
        o.frequency.value = hz;
        g.gain.setValueAtTime(0.001, start);
        g.gain.exponentialRampToValueAtTime(0.28, start + 0.015);
        g.gain.exponentialRampToValueAtTime(0.0001, start + len);
        o.connect(g).connect(audio.destination);
        o.start(start);
        o.stop(start + len);
      });
    } catch { /* no sound before the first click on the page */ }
  }

  // --------------------------------------------------------- PC -> phone

  const jobs = [];
  const PARALLEL = 2;
  const finished = j => ["done", "failed", "cancelled"].includes(j.state);

  function addJobs(files) {
    if (!files.length) { toast(t("emptyFolder")); return; }
    if (files.length > 2000) { toast(t("tooMany")); return; }
    const batch = files.map(file => {
      const job = { file, state: "asking", sent: 0, ticket: null, message: null, xhr: null };
      job.info = el("div", { class: "sub state" });
      job.bar = barEl(0);
      job.button = el("button", { class: "btn small ghost", type: "button", onclick: () => (finished(job) ? again(job) : cancel(job)) });
      job.row = el("div", { class: "row" }, el("div", { class: "grow" }, nameEl(file.name), job.bar, job.info), job.button);
      jobs.push(job);
      return job;
    });
    $("queue").prepend(...batch.map(j => j.row));
    ask(batch);
  }

  function update(job, change) {
    Object.assign(job, change);
    const pct = job.state === "done" ? 100 : percent(job.sent, job.file.size);
    job.bar.firstChild.style.width = `${pct}%`;
    job.bar.classList.toggle("done", job.state === "done");
    const message = job.message ? job.message() : ""; // a function, so that it follows the language
    const words = {
      asking: t("asking"), queued: `${size(job.file.size)} · ${t("queued")}`,
      sending: message || `${t("sending")} ${pct.toFixed(0)}% · ${size(job.sent)} / ${size(job.file.size)}${job.speed ? ` · ${size(job.speed)}/s` : ""}`,
      done: t("onPhone") + (message ? ` (${message})` : ""),
      failed: message || t("failed"), cancelled: t("cancelled"),
    };
    job.info.textContent = words[job.state];
    job.info.className = "sub state " + ({ asking: "warn", sending: "info", done: "ok", failed: "err" }[job.state] || "");
    show(job.button, job.state !== "done");
    job.button.textContent = t(finished(job) ? "retry" : "cancel");
    show($("clearQueue"), jobs.some(finished));
  }

  /** One question on the phone for the whole drop. */
  async function ask(batch) {
    const control = new AbortController();
    batch.forEach(j => { j.question = { control, batch }; update(j, { state: "asking", sent: 0, message: null, ticket: null }); });
    let message = null, tickets = null;
    try {
      const r = await api("/api/upload-request", {
        method: "POST", signal: control.signal,
        body: JSON.stringify({ files: batch.map(j => ({ name: j.file.name, size: j.file.size })) }),
      });
      const a = r.status === 401 ? {} : await r.json().catch(() => ({}));
      if (r.status === 507) message = () => t("noSpace", size(a.need), size(a.free));
      else if (r.ok && a.accepted) tickets = a.tickets;
      else if (r.ok) message = () => t("refused");
    } catch { /* cancelled, or no contact */ }
    batch.forEach((j, i) => {
      if (j.state === "cancelled") { if (tickets) del(`/api/upload/${tickets[i]}`); }
      else if (tickets) update(j, { state: "queued", ticket: tickets[i] });
      else update(j, { state: "failed", message });
    });
    pump();
  }

  function pump() {
    const busy = jobs.filter(j => j.state === "sending").length;
    jobs.filter(j => j.state === "queued").slice(0, Math.max(0, PARALLEL - busy)).forEach(send);
  }

  async function send(job) {
    update(job, { state: "sending", message: null, speed: 0 });
    for (let tries = 0; job.state === "sending"; tries++) {
      const before = job.sent;
      const r = await put(job);
      if (job.state !== "sending") break;
      if (r.status === 200) {
        const name = JSON.parse(r.body).name;
        update(job, { state: "done", message: name === job.file.name ? null : () => name });
      } else if ([400, 401, 403, 507].includes(r.status)) {
        update(job, { state: "failed", ticket: null, message: null });
      } else {
        // The connection broke. The phone keeps what it has: ask how much and go on from there.
        if (job.sent > before) tries = 0;
        if (tries >= 10) { update(job, { state: "failed", message: null }); break; }
        update(job, { message: () => t("resuming", size(job.sent)) });
        await sleep(Math.min(15000, 500 * 2 ** tries));
        try {
          const p = await api(`/api/upload/${job.ticket}`);
          if (p.ok) job.sent = (await p.json()).received;
          else if (p.status === 404 || p.status === 401) update(job, { state: "failed", ticket: null, message: null });
        } catch { /* still away */ }
      }
    }
    pump();
  }

  /** Sends the rest of the file. XMLHttpRequest, because fetch cannot tell how much has gone out. */
  function put(job) {
    return new Promise(resolve => {
      const xhr = job.xhr = new XMLHttpRequest();
      const from = job.sent, start = performance.now();
      xhr.open("PUT", `/api/upload/${job.ticket}?offset=${from}`);
      xhr.upload.onprogress = e => {
        if (job.state !== "sending") return;
        const secs = (performance.now() - start) / 1000;
        update(job, { sent: from + e.loaded, message: null, speed: secs > 0.5 ? e.loaded / secs : 0 });
      };
      xhr.onloadend = () => resolve({ status: xhr.status, body: xhr.responseText });
      xhr.send(from ? job.file.slice(from) : job.file);
    });
  }

  function cancel(job) {
    const asked = job.state === "asking" ? job.question : null;
    update(job, { state: "cancelled" });
    if (asked && asked.batch.every(j => j.state === "cancelled")) asked.control.abort();
    if (job.xhr) job.xhr.abort();
    if (job.ticket) { del(`/api/upload/${job.ticket}`); job.ticket = null; }
  }

  function again(job) {
    if (job.ticket) { update(job, { state: "queued" }); pump(); } // the phone may still have a part
    else ask([job]);
  }

  $("clearQueue").onclick = () => {
    jobs.filter(finished).forEach(j => { j.row.remove(); jobs.splice(jobs.indexOf(j), 1); });
    show($("clearQueue"), false);
  };
  window.addEventListener("beforeunload", e => { if (jobs.some(j => !finished(j))) e.preventDefault(); });

  // Files can be chosen, dropped (also whole folders) or pasted.
  $("drop").onclick = () => $("picker").click();
  $("picker").onchange = () => { addJobs([...$("picker").files]); $("picker").value = ""; };

  /** All files in a dropped folder, at any depth. */
  async function filesIn(entry) {
    if (entry.isFile) return [await new Promise((ok, no) => entry.file(ok, no))];
    const reader = entry.createReader(), all = [];
    for (;;) { // the browser hands out at most 100 entries at a time
      const some = await new Promise((ok, no) => reader.readEntries(ok, no));
      if (!some.length) return all;
      for (const e of some) all.push(...await filesIn(e));
    }
  }
  const hasFiles = e => e.dataTransfer && [...e.dataTransfer.types].includes("Files");
  const over = on => document.body.classList.toggle("over", on);
  addEventListener("dragover", e => { if (hasFiles(e)) { e.preventDefault(); over(true); } });
  addEventListener("dragleave", e => { if (!e.relatedTarget) over(false); });
  addEventListener("drop", async e => {
    if (!hasFiles(e)) return;
    e.preventDefault();
    over(false);
    if (!state || $("app").hidden) return;
    // Taken now: the browser empties the list as soon as this function waits.
    const plain = [...e.dataTransfer.files];
    const entries = [...e.dataTransfer.items].filter(i => i.kind === "file").map(i => i.webkitGetAsEntry && i.webkitGetAsEntry());
    try {
      const files = entries.every(Boolean) ? (await Promise.all(entries.map(filesIn))).flat() : plain;
      addJobs(files);
    } catch { addJobs(plain); }
  });
  addEventListener("paste", e => {
    const files = [...e.clipboardData.files];
    if (!files.length || !state || $("app").hidden) return;
    e.preventDefault();
    const stamp = new Date().toLocaleString("sv").replace(/[-:]/g, "").replace(" ", "_");
    // Every pasted screenshot is called "image.png"; give it a name of its own.
    addJobs(files.map(f => (/^image\.\w+$/.test(f.name) ? new File([f], f.name.replace("image", `paste_${stamp}`), { type: f.type }) : f)));
  });

  // ------------------------------------------------------------------- text

  async function sendText() {
    const text = $("text").value.trim();
    if (!text) return;
    try {
      const r = await api("/api/text", { method: "POST", body: text });
      if (r.ok) $("text").value = "";
      else if (r.status !== 401) toast(t("failed"));
    } catch { toast(t("noContact")); }
  }
  $("sendText").onclick = sendText;
  $("text").addEventListener("keydown", e => { if (e.key === "Enter" && e.ctrlKey) sendText(); });

  // ------------------------------------------------------------ MB register

  let mbOnlyOut = true;

  async function loadRegister() {
    try {
      const r = await api("/api/mb");
      if (r.ok) { register = await r.json(); drawRegister(); }
    } catch { /* the live connection brings it */ }
  }

  function drawRegister() {
    const m = register;
    if (!m) return;
    const out = new Set(m.givenIds);
    $("mbOut").textContent = t("mbOut", m.givenCount);
    $("mbIn").textContent = t("mbIn", m.withMeCount);
    $("mbAll").textContent = t("mbAll", m.totalBooks);

    const picked = m.books.some(b => b.mbNumber === $("mbPick").value) ? $("mbPick").value : "";
    list("mbPick", [{ mbNumber: "", workName: "", n: m.books.length }, ...m.books], b =>
      el("option", { value: b.mbNumber }, b.mbNumber ? `MB ${b.mbNumber}${b.workName ? " — " + b.workName : ""}` : t("mbEvery", b.n)));
    $("mbPick").value = picked;
    const query = new URLSearchParams({ lang, ...(picked && { mb: picked }) });
    $("mbCsv").href = `/api/mb/csv?${query}`;
    $("mbPrint").href = `/api/mb/report?${query}`;

    const outOnly = mbOnlyOut && !picked;
    $("mbNow").classList.toggle("ghost", !outOnly);
    $("mbHist").classList.toggle("ghost", outOnly);
    const words = $("mbFind").value.trim().toLowerCase();
    const same = (a, b) => a.trim().toLowerCase() === b.trim().toLowerCase();
    const rows = m.records.filter(r =>
      (picked ? same(r.mbNumber, picked) : !outOnly || out.has(r.id)) &&
      (!words || [r.mbNumber, r.workName, r.personName, r.designation, r.phone, r.remarks].some(x => x.toLowerCase().includes(words))));
    if (!rows.length) {
      $("mbTable").replaceChildren(el("div", { class: "empty" }, t(outOnly && !words ? "mbNoneOut" : "mbNone")));
      return;
    }
    const picture = name => name && el("button", {
      class: "thumb", type: "button", "aria-label": t("cPic"),
      onclick: () => { $("zoomImg").src = `/api/mb/file/${encodeURIComponent(name)}`; show($("zoom"), true); },
    }, el("img", { src: `/api/mb/file/${encodeURIComponent(name)}`, alt: "", loading: "lazy" }));
    $("mbTable").replaceChildren(el("table", {},
      el("thead", {}, el("tr", {}, ["cNo", "cState", "cWho", "cWhen", "cProof", "cPic", "cNote"].map(c => el("th", {}, t(c))))),
      el("tbody", {}, rows.map(r => {
        const [word, cls] = out.has(r.id) ? ["mbNow", "warn"] : r.action === "ISSUE" ? ["given", "past"] : ["returned", "ok"];
        const proof = [r.pinVerified && t("vPin"), r.signatureFile && t("vSig"), r.photoFile && t("vPhoto")].filter(Boolean);
        const pictures = [picture(r.signatureFile), picture(r.photoFile)].filter(Boolean);
        return el("tr", {},
          el("td", {}, el("b", {}, r.mbNumber), el("div", { class: "sub" }, r.workName), el("div", { class: "sub" }, r.receiptCode)),
          el("td", {}, el("span", { class: `tag nowrap ${cls}` }, t(word))),
          el("td", {}, el("b", {}, r.personName), el("div", { class: "sub" }, [r.designation, r.phone].filter(Boolean).join(" · "))),
          el("td", { class: "nowrap" }, dateTime(r.timestamp)),
          el("td", {}, proof.length ? el("b", { class: "ok" }, "✓ " + proof.join(" + ")) : t("vNone"), r.edited ? el("div", { class: "sub warn" }, t("edited")) : null),
          el("td", { class: "nowrap" }, pictures.length ? pictures : "—"),
          el("td", {}, r.remarks || "—"));
      }))));
  }
  $("mbNow").onclick = () => { mbOnlyOut = true; $("mbPick").value = ""; drawRegister(); };
  $("mbHist").onclick = () => { mbOnlyOut = false; drawRegister(); };
  $("mbPick").onchange = drawRegister;
  $("mbFind").oninput = drawRegister;
  const unzoom = () => show($("zoom"), false);
  $("zoom").onclick = unzoom;
  addEventListener("keydown", e => { if (e.key === "Escape") unzoom(); });

  // -------------------------------------------------------- looks and language

  function applyLook() {
    document.documentElement.lang = lang;
    document.documentElement.classList.toggle("dark", dark);
    document.querySelectorAll("[data-t]").forEach(e => { e.textContent = t(e.dataset.t); });
    document.querySelectorAll("[data-ph]").forEach(e => { e.placeholder = t(e.dataset.ph); });
    document.querySelectorAll("[data-label]").forEach(e => { e.setAttribute("aria-label", t(e.dataset.label)); });
    $("langBtn").textContent = lang === "en" ? "हिंदी" : "English";
    $("themeBtn").textContent = t(dark ? "light" : "dark");
    $("soundBtn").textContent = mute ? "🔕" : "🔔";
    $("soundBtn").title = t("sound");
    $("soundBtn").setAttribute("aria-label", t("sound"));
    $("soundBtn").setAttribute("aria-pressed", String(!mute));
    if (state && !$("app").hidden) { draw(); online(!!live); drawRegister(); }
    jobs.forEach(j => update(j, {}));
  }
  $("langBtn").onclick = () => { lang = lang === "en" ? "hi" : "en"; pref.set("fs-lang", lang); applyLook(); };
  $("themeBtn").onclick = () => { dark = !dark; pref.set("fs-theme", dark ? "dark" : "light"); applyLook(); };
  $("soundBtn").onclick = () => { mute = !mute; pref.set("fs-mute", mute ? "1" : "0"); applyLook(); };

  applyLook();
  connect();
})();
