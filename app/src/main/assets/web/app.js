(() => {
  const $ = sel => document.querySelector(sel);

  // ---- Localization ----
  const STR = {
    hi: {
      loginTitle: "फ़ोन पर दिख रहा 4-अंकीय PIN लिखें",
      loginSub: "FileSetu ऐप में दिख रहे 4 अंक यहाँ डालें",
      connect: "जुड़ें",
      need4: "कृपया 4 अंकों का PIN लिखें।",
      badPin: "गलत PIN — फ़ोन की स्क्रीन पर लिखा PIN डालें।",
      wait: "कई गलत प्रयास हुए — 1 मिनट बाद कोशिश करें।",
      noContact: "फ़ोन से संपर्क नहीं हो सका।",
      pinAgain: "सत्र समाप्त हो गया — कृपया PIN दोबारा डालें।",
      connected: "जुड़ा: ",
      live: "● लाइव सिंक",
      reconnecting: "● पुनः जुड़ रहा है...",
      sendTitle: "⬆ मोबाइल को भेजें",
      clearDone: "पूर्ण साफ़ करें",
      clearList: "साफ़ करें",
      dropMain: "फ़ाइलें यहाँ खींचकर छोड़ें",
      dropSub: "या यहाँ क्लिक करके चुनें (एक साथ कई फ़ाइलें)",
      fromPhoneTitle: "⬇ मोबाइल से लें",
      dlZip: "सभी ZIP में",
      receivedTitle: "मोबाइल को भेजी जा चुकी",
      notesTitle: "टेक्स्ट / लिंक (दोनों तरफ़)",
      notePlaceholder: "नंबर, लिंक या छोटा नोट लिखें / पेस्ट करें...",
      sendToPhone: "मोबाइल को भेजें",
      ctrlEnter: "Ctrl+Enter से भी भेज सकते हैं",
      noOutbox: "फ़ोन से अभी कोई फ़ाइल नहीं चुनी गई।",
      none: "अभी कोई नहीं।",
      noNotes: "अभी कोई टेक्स्ट नहीं।",
      fromPc: "PC से",
      fromPhoneW: "फ़ोन से",
      copy: "कॉपी",
      copied: "✓ कॉपी हुआ",
      dlBtn: "डाउनलोड",
      dlAgain: "फिर डाउनलोड",
      browserNote: "⚠ फ़ाइल browser को दे दी गई है। अगर वह Downloads में नहीं दिखे, तो browser की download सूची खोलें: Brave, Chrome या Edge कभी-कभी इसे 'असुरक्षित download' कहकर रोक देते हैं। वहाँ 'Keep / रखें' दबाएँ।",
      browserNoteOk: "समझ गया",
      browserNoteNever: "फिर न दिखाएँ",
      dlNow: "⬇ अभी डाउनलोड करें",
      dlWait: "डाउनलोड के लिए तैयार",
      dlProgress: "डाउनलोड हो रहा है",
      dlDone: "✓ डाउनलोड हो गया",
      dlFail: "❌ डाउनलोड विफल",
      recBadge: "✓ फ़ोन में सेव",
      receivingLive: "फ़ोन में सेव हो रही है",
      queued: "कतार में...",
      waitingApprove: "फ़ोन पर अनुमति की प्रतीक्षा (Accept दबाएँ)...",
      rejected: "✕ फ़ोन से अस्वीकार किया गया",
      uploading: "भेजी जा रही है",
      sentOk: "✓ फ़ोन में सेव हो गई",
      uploadFail: "❌ भेजने में त्रुटि",
      cancelled: "रद्द किया गया",
      cancel: "रद्द",
      retry: "फिर प्रयास",
      newFromPhone: n => n === 1 ? "फ़ोन से 1 नई फ़ाइल आई है!" : `फ़ोन से ${n} नई फ़ाइलें आई हैं!`,
      tabAlert: "📥 नई फ़ाइल आई है! — FileSetu",
      mbTitle: "📒 माप-पुस्तिका (MB) लेन-देन रजिस्टर",
      mbPrint: "प्रिंट / PDF",
      mbGivenOnly: "बाहर (मैंने दी)",
      mbAllHist: "पूरा इतिहास",
      mbAllBooks: "सभी MBs",
      mbSearchPh: "MB संख्या, व्यक्ति, पदनाम या कार्य खोजें...",
      mbIssStat: n => `बाहर: ${n}`,
      mbRetStat: n => `मेरे पास: ${n}`,
      mbTotStat: n => `कुल MB: ${n}`,
      mbIssued: "अभी बाहर",
      mbIssuedPast: "दी गई थी (वापस)",
      mbReturned: "वापस मिली",
      mbEmptyIss: "अभी कोई भी MB बाहर नहीं है।",
      mbEmpty: "कोई प्रविष्टि नहीं मिली।",
      mbCols: ["MB क्र. व कार्य", "स्थिति", "व्यक्ति", "तारीख़ व समय", "सत्यापन", "हस्ताक्षर / फ़ोटो", "टिप्पणी"],
      vPin: "PIN सत्यापित",
      vSig: "हस्ताक्षर",
      vPh: "फ़ोटो",
      vMan: "मैनुअल",
      light: "☀ लाइट",
      dark: "🌙 डार्क",
      idle: m => `${m} मिनट निष्क्रिय रहने पर सर्वर अपने आप बंद होगा`,
    },
    en: {
      loginTitle: "Enter the 4-digit PIN shown on phone",
      loginSub: "Type the 4 digits visible inside FileSetu app",
      connect: "Connect",
      need4: "Please enter the 4-digit PIN.",
      badPin: "Wrong PIN — check the PIN shown on your phone.",
      wait: "Too many attempts — wait 1 minute.",
      noContact: "Could not reach the phone.",
      pinAgain: "Session expired — enter PIN again.",
      connected: "Connected: ",
      live: "● Live Sync",
      reconnecting: "● Reconnecting...",
      sendTitle: "⬆ Send to Phone",
      clearDone: "Clear done",
      clearList: "Clear",
      dropMain: "Drag & drop files here",
      dropSub: "Or click to pick one or more files",
      fromPhoneTitle: "⬇ From Phone",
      dlZip: "All as ZIP",
      receivedTitle: "Sent to Phone",
      notesTitle: "Text / Link (both ways)",
      notePlaceholder: "Type or paste a number, link or note...",
      sendToPhone: "Send to Phone",
      ctrlEnter: "Tip: press Ctrl+Enter to send",
      noOutbox: "No files selected on phone yet.",
      none: "None yet.",
      noNotes: "No notes yet.",
      fromPc: "From PC",
      fromPhoneW: "From phone",
      copy: "Copy",
      copied: "✓ Copied",
      dlBtn: "Download",
      dlAgain: "Download again",
      browserNote: "⚠ The file was handed to your browser. If it is not in your Downloads, open the browser's download list: Brave, Chrome or Edge sometimes hold it back as an \"insecure download\". Choose \"Keep\" there.",
      browserNoteOk: "Got it",
      browserNoteNever: "Don't show again",
      dlNow: "⬇ Download Now",
      dlWait: "Ready to download",
      dlProgress: "Downloading",
      dlDone: "✓ Downloaded",
      dlFail: "❌ Download failed",
      recBadge: "✓ Saved on phone",
      receivingLive: "Saving on phone",
      queued: "Queued...",
      waitingApprove: "Waiting for Accept on phone...",
      rejected: "✕ Rejected on phone",
      uploading: "Uploading",
      sentOk: "✓ Saved on phone",
      uploadFail: "❌ Upload failed",
      cancelled: "Cancelled",
      cancel: "Cancel",
      retry: "Retry",
      newFromPhone: n => n === 1 ? "1 new file arrived from phone!" : `${n} new files arrived from phone!`,
      tabAlert: "📥 New file from phone! — FileSetu",
      mbTitle: "📒 Measurement Book (MB) Handover Register",
      mbPrint: "Print / PDF",
      mbGivenOnly: "Given Out",
      mbAllHist: "All History",
      mbAllBooks: "All MBs",
      mbSearchPh: "Search MB number, person, designation or work...",
      mbIssStat: n => `Given Out: ${n}`,
      mbRetStat: n => `With Me: ${n}`,
      mbTotStat: n => `Total MBs: ${n}`,
      mbIssued: "Holding Now",
      mbIssuedPast: "Given (Returned)",
      mbReturned: "Returned",
      mbEmptyIss: "No MBs currently given out.",
      mbEmpty: "No matching records.",
      mbCols: ["MB No. & Work", "Status", "Person", "Date & Time", "Verification", "Signature / Photo", "Remarks"],
      vPin: "PIN Verified",
      vSig: "Signed",
      vPh: "Photo",
      vMan: "Manual",
      light: "☀ Light",
      dark: "🌙 Dark",
      idle: m => `Server auto-stops after ${m} idle minutes`,
    },
  };

  let lang = (() => {
    try { const s = localStorage.getItem("fs-lang"); if (s === "hi" || s === "en") return s; } catch {}
    return (navigator.language || "").toLowerCase().startsWith("hi") ? "hi" : "en";
  })();
  let darkTheme = (() => {
    try { const s = localStorage.getItem("fs-theme"); if (s === "dark" || s === "light") return s === "dark"; } catch {}
    return window.matchMedia && window.matchMedia("(prefers-color-scheme: dark)").matches;
  })();
  let soundMuted = (() => {
    try { return localStorage.getItem("fs-mute") === "1"; } catch { return false; }
  })();

  const T = k => STR[lang][k];
  const esc = s => String(s ?? "").replace(/[&<>"']/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
  const fmt = b => {
    if (b < 0) return "0 B";
    if (b < 1024) return b + " B";
    if (b < 1048576) return (b / 1024).toFixed(1) + " KB";
    if (b < 1073741824) return (b / 1048576).toFixed(1) + " MB";
    return (b / 1073741824).toFixed(2) + " GB";
  };
  const hhmm = ms => new Date(ms).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
  const extTagHtml = name => {
    const s = String(name || "");
    const dot = s.lastIndexOf(".");
    const ext = (dot > 0 && dot < s.length - 1) ? s.slice(dot + 1).trim().toUpperCase().slice(0, 6) : "FILE";
    const cls = ext === "PDF" ? "pdf"
      : (ext === "XLS" || ext === "XLSX" || ext === "CSV") ? "xls"
      : (ext === "JPG" || ext === "JPEG" || ext === "PNG" || ext === "WEBP") ? "img" : "";
    return `<span class="ext-tag ${cls}">${esc(ext)}</span>`;
  };
  const fullDt = ms => new Date(ms).toLocaleString(lang === "hi" ? "hi-IN" : "en-GB", {
    day: "2-digit", month: "short", year: "numeric", hour: "2-digit", minute: "2-digit",
  });

  // ---- App State ----
  let lastState = null;
  let lastMb = null;
  let mbMode = "issued";
  let selectedMb = "";
  let sse = null;
  let reconnectTimer = null;

  const seenOutboxIds = new Set();
  const freshOutboxIds = new Set();
  let hasInitialOutbox = false;
  let titleBlinkTimer = null;
  const dlState = {};

  // Upload Queue State
  let uploadSeq = 1;
  const uploadQueue = [];
  let activeUploadCount = 0;

  // ---- Theme, Sound & Language ----
  function applyTheme() {
    document.documentElement.classList.toggle("dark", darkTheme);
    $("#themeBtn").textContent = darkTheme ? T("light") : T("dark");
  }
  function applySoundIcon() {
    const btn = $("#soundBtn");
    btn.textContent = soundMuted ? "🔕" : "🔔";
    btn.classList.toggle("muted", soundMuted);
  }
  function updateMbExportLinks() {
    const qs = "lang=" + encodeURIComponent(lang) + (selectedMb ? "&mb=" + encodeURIComponent(selectedMb) : "");
    $("#mbCsv").href = "/api/mb/csv?" + qs;
    $("#mbPrint").href = "/api/mb/report?" + qs;
  }
  function applyLang() {
    document.documentElement.lang = lang;
    document.querySelectorAll("[data-t]").forEach(el => { el.textContent = T(el.dataset.t); });
    document.querySelectorAll("[data-tp]").forEach(el => { el.placeholder = T(el.dataset.tp); });
    $("#langBtn").textContent = lang === "en" ? "हिंदी" : "English";
    applyTheme();
    updateMbExportLinks();
    if (lastState) {
      $("#device").textContent = T("connected") + lastState.device;
      updateIncomingBanner(lastState.outbox);
      renderState(lastState);
    }
    if (lastMb) renderMb(lastMb, true);
  }

  $("#themeBtn").onclick = () => {
    darkTheme = !darkTheme;
    try { localStorage.setItem("fs-theme", darkTheme ? "dark" : "light"); } catch {}
    applyTheme();
  };
  $("#soundBtn").onclick = () => {
    soundMuted = !soundMuted;
    try { localStorage.setItem("fs-mute", soundMuted ? "1" : "0"); } catch {}
    applySoundIcon();
  };
  $("#langBtn").onclick = () => {
    lang = lang === "en" ? "hi" : "en";
    try { localStorage.setItem("fs-lang", lang); } catch {}
    applyLang();
  };

  // ---- Chime & Incoming Alert Banner ----
  function playPcChime() {
    if (soundMuted) return;
    try {
      const AC = window.AudioContext || window.webkitAudioContext;
      if (!AC) return;
      const ac = new AC();
      const now = ac.currentTime;
      const note = (freq, start, dur, vol) => {
        const o = ac.createOscillator(), g = ac.createGain();
        o.type = "sine";
        o.frequency.setValueAtTime(freq, start);
        g.gain.setValueAtTime(0.001, start);
        g.gain.exponentialRampToValueAtTime(vol, start + 0.015);
        g.gain.exponentialRampToValueAtTime(0.0001, start + dur);
        o.connect(g); g.connect(ac.destination);
        o.start(start); o.stop(start + dur + 0.02);
      };
      note(587.33, now, 0.22, 0.26);
      note(880.00, now + 0.11, 0.36, 0.30);
      setTimeout(() => ac.close().catch(() => {}), 700);
    } catch {}
  }

  function updateIncomingBanner(outbox) {
    const waiting = (outbox || []).filter(f => freshOutboxIds.has(f.id) && f.downloadedCount === 0 && !dlState[f.id]?.done);
    const banner = $("#incomingBanner");
    if (!waiting.length) {
      banner.classList.add("hidden");
      if (titleBlinkTimer) { clearInterval(titleBlinkTimer); titleBlinkTimer = null; document.title = "FileSetu"; }
      return;
    }
    banner.classList.remove("hidden");
    $("#incomingTitle").textContent = T("newFromPhone")(waiting.length);
    $("#incomingFiles").textContent = waiting.map(f => `${f.name} (${fmt(f.size)})`).join(" · ");
    $("#incomingDlBtn").textContent = T("dlNow");
    if (!titleBlinkTimer) {
      let flip = false;
      titleBlinkTimer = setInterval(() => {
        flip = !flip;
        document.title = flip ? T("tabAlert") : "FileSetu";
      }, 900);
    }
  }

  $("#incomingDlBtn").onclick = () => {
    const waiting = (lastState?.outbox || []).filter(f => freshOutboxIds.has(f.id) && f.downloadedCount === 0 && !dlState[f.id]?.done);
    waiting.forEach(f => { freshOutboxIds.delete(f.id); downloadOutboxFile(f.id); });
    updateIncomingBanner(lastState?.outbox || []);
  };
  $("#incomingDismiss").onclick = () => {
    freshOutboxIds.clear();
    updateIncomingBanner([]);
    if (lastState) renderState(lastState);
  };

  // ---- Auth & Real-Time SSE Connection ----
  function showLogin(msg) {
    closeSse();
    $("#app").classList.add("hidden");
    $("#login").classList.remove("hidden");
    $("#connPill").classList.add("hidden");
    $("#loginMsg").textContent = msg || "";
    $("#pin").value = "";
    $("#pin").focus();
  }
  function showApp() {
    $("#login").classList.add("hidden");
    $("#app").classList.remove("hidden");
  }
  function setConnStatus(online) {
    const pill = $("#connPill");
    pill.classList.remove("hidden");
    pill.classList.toggle("offline", !online);
    pill.textContent = online ? T("live") : T("reconnecting");
  }

  function closeSse() {
    if (sse) { try { sse.close(); } catch {} sse = null; }
    if (reconnectTimer) { clearTimeout(reconnectTimer); reconnectTimer = null; }
  }

  function connectSse() {
    closeSse();
    if (typeof EventSource === "undefined") {
      reconnectTimer = setTimeout(() => fetchStateOnce(true), 2500);
      return;
    }
    const es = new EventSource("/api/events");
    sse = es;
    es.onopen = () => setConnStatus(true);
    es.addEventListener("state", e => {
      setConnStatus(true);
      try { handleStatePayload(JSON.parse(e.data)); } catch {}
    });
    es.addEventListener("mb", e => {
      try {
        const m = JSON.parse(e.data);
        lastMb = m;
        renderMb(m, false);
      } catch {}
    });
    es.onerror = () => {
      setConnStatus(false);
      closeSse();
      reconnectTimer = setTimeout(() => fetchStateOnce(true), 2500);
    };
  }

  async function fetchStateOnce(reconnectAfter) {
    let r;
    try { r = await fetch("/api/state", { cache: "no-store" }); }
    catch {
      setConnStatus(false);
      if ($("#app").classList.contains("hidden")) showLogin(T("noContact"));
      else if (reconnectAfter) reconnectTimer = setTimeout(() => fetchStateOnce(true), 3000);
      return;
    }
    if (r.status === 401) { showLogin(lastState ? T("pinAgain") : ""); return; }
    if (!r.ok) return;
    const s = await r.json();
    handleStatePayload(s);
    if (s.showMbOnPc !== false) fetchMbOnce();
    if (reconnectAfter) connectSse();
  }

  async function fetchMbOnce() {
    try {
      const r = await fetch("/api/mb", { cache: "no-store" });
      if (!r.ok) return;
      const m = await r.json();
      lastMb = m;
      renderMb(m, false);
    } catch {}
  }

  function handleStatePayload(s) {
    // Live updates leave out the notes when they did not change: keep the ones we have
    if (s.notes === undefined) s.notes = (lastState && lastState.notes) || [];
    showApp();
    $("#device").textContent = T("connected") + s.device;
    $("#device").title = T("idle")(s.idleMinutes);
    const prevShowMb = lastState?.showMbOnPc;
    lastState = s;

    const showMb = s.showMbOnPc !== false;
    $("#mbSection").classList.toggle("hidden", !showMb);
    if (showMb && (lastMb === null || prevShowMb === false)) {
      fetchMbOnce();
    }

    // Detect newly arrived files from phone
    const curIds = new Set((s.outbox || []).map(f => f.id));
    for (const id of [...freshOutboxIds]) { if (!curIds.has(id)) freshOutboxIds.delete(id); }
    let gotNew = false;
    for (const f of (s.outbox || [])) {
      if (!seenOutboxIds.has(f.id)) {
        seenOutboxIds.add(f.id);
        if (f.downloadedCount === 0 && !dlState[f.id]?.done) {
          freshOutboxIds.add(f.id);
          if (hasInitialOutbox) gotNew = true;
        }
      }
    }
    hasInitialOutbox = true;
    if (gotNew) playPcChime();
    updateIncomingBanner(s.outbox);
    renderState(s);
  }

  async function login() {
    const pin = $("#pin").value.trim();
    if (pin.length !== 4) { $("#loginMsg").textContent = T("need4"); return; }
    try {
      const r = await fetch("/api/login", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ pin }),
      });
      if (r.ok) {
        showApp();
        await fetchStateOnce(true);
      } else {
        showLogin(r.status === 429 ? T("wait") : T("badPin"));
      }
    } catch {
      $("#loginMsg").textContent = T("noContact");
    }
  }
  $("#go").onclick = login;
  $("#pin").addEventListener("keydown", e => { if (e.key === "Enter") login(); });

  // ---- Non-Destructive Outbox & State Rendering ----
  function renderState(s) {
    renderOutboxInPlace(s.outbox || []);
    $("#zip").classList.toggle("hidden", (s.outbox || []).length < 2);
    // Clear removes only downloaded files, so show it only when there is one
    $("#clearOutboxBtn").classList.toggle("hidden", !(s.outbox || []).some(f => f.downloadedCount > 0 && !f.transferring));
    $("#clearReceivedBtn").classList.toggle("hidden", (s.received || []).length === 0);
    $("#clearNotesBtn").classList.toggle("hidden", (s.notes || []).length === 0);

    // Live incoming upload indicator
    if (s.incoming) {
      const pct = s.incoming.total > 0 ? Math.min(100, (s.incoming.received / s.incoming.total) * 100) : 0;
      $("#liveIncoming").innerHTML = `<div class="row"><div class="row-info">
        <div class="row-name">${esc(s.incoming.name)}</div>
        <div class="bar"><i style="width:${pct.toFixed(1)}%"></i></div>
        <div class="sub" style="color:var(--blue)">${T("receivingLive")} — ${fmt(s.incoming.received)}${s.incoming.total > 0 ? " / " + fmt(s.incoming.total) + " (" + pct.toFixed(0) + "%)" : ""}</div>
      </div></div>`;
    } else {
      $("#liveIncoming").innerHTML = "";
    }

    // Received history
    const recSig = JSON.stringify(s.received || []) + lang;
    if (recSig !== renderState.recSig) {
      renderState.recSig = recSig;
      $("#received").innerHTML = (s.received || []).length
        ? s.received.map(f => `<div class="row">
            <div class="row-info"><div class="row-name" title="${esc(f.name)}">${extTagHtml(f.name)}<span class="row-name-txt">${esc(f.name)}</span></div>
            <div class="sub">${hhmm(f.time)} · <span class="ok">${T("recBadge")}</span></div></div>
            <span class="sub">${fmt(f.size)}</span>
          </div>`).join("")
        : `<div class="empty">${T("none")}</div>`;
    }

    // Two-way Notes
    const noteSig = JSON.stringify(s.notes || []) + lang;
    if (noteSig !== renderState.noteSig) {
      renderState.noteSig = noteSig;
      $("#notes").innerHTML = (s.notes || []).length
        ? s.notes.map(n => `<div class="row">
            <div class="row-info">
              <div class="note-who ${n.fromPc ? "pc" : ""}">${n.fromPc ? T("fromPc") : T("fromPhoneW")} · ${hhmm(n.time)}</div>
              <div class="note-txt">${esc(n.text)}</div>
              ${n.sourcePath ? `<div class="sub">📁 ${esc(n.sourcePath)}</div>` : ""}
            </div>
            <div class="row-actions">
              <button class="btn small ghost" data-copy="${esc(n.id)}" type="button">${T("copy")}</button>
              <button class="btn small ghost" data-del="${esc(n.id)}" type="button">✕</button>
            </div>
          </div>`).join("")
        : `<div class="empty">${T("noNotes")}</div>`;
    }
  }

  function renderOutboxInPlace(outbox) {
    const container = $("#outbox");
    if (!outbox.length) {
      container.innerHTML = `<div class="empty">${T("noOutbox")}</div>`;
      return;
    }
    const emptyEl = container.querySelector(".empty");
    if (emptyEl) emptyEl.remove();

    const validIds = new Set(outbox.map(f => f.id));
    [...container.querySelectorAll("[data-out-id]")].forEach(el => {
      if (!validIds.has(el.dataset.outId)) el.remove();
    });

    outbox.forEach((f, idx) => {
      let row = container.querySelector(`[data-out-id="${CSS.escape(f.id)}"]`);
      if (!row) {
        row = document.createElement("div");
        row.className = "row";
        row.dataset.outId = f.id;
        row.innerHTML = `<div class="row-info">
          <div class="row-head"><div class="row-name"></div><button class="btn small" type="button"></button></div>
          <div class="sub row-path hidden"></div>
          <div class="sub row-status"></div>
          <div class="bar hidden"><i></i></div>
        </div>`;
        container.appendChild(row);
      }
      if (container.children[idx] !== row) {
        container.insertBefore(row, container.children[idx] || null);
      }

      const st = dlState[f.id];
      const srvActive = f.transferring && !st?.active;
      const isDone = (st?.done) || (f.downloadedCount > 0 && !st?.active && !srvActive);
      let pct = 0, statusHtml = "", barColor = "var(--blue)", showBar = false;

      if (st?.active) {
        pct = st.pct || 0;
        showBar = true;
        const spd = st.speed ? ` — ${st.speed}` : "";
        statusHtml = `<span style="color:var(--blue)">${T("dlProgress")} ${pct.toFixed(0)}% (${fmt(st.loaded)} / ${fmt(st.total || f.size)})${spd}</span>`;
      } else if (srvActive) {
        pct = f.size > 0 ? Math.min(100, (f.sentBytes / f.size) * 100) : 0;
        showBar = true;
        statusHtml = `<span style="color:var(--blue)">${T("dlProgress")} ${pct.toFixed(0)}% (${fmt(f.sentBytes)} / ${fmt(f.size)})</span>`;
      } else if (st?.err) {
        statusHtml = `<span class="err">${T("dlFail")}</span>`;
      } else if (isDone) {
        pct = 100; showBar = true; barColor = "var(--ok)";
        const when = f.lastDownloadedAt > 0 ? ` · ${hhmm(f.lastDownloadedAt)}` : "";
        statusHtml = `<span class="ok">${T("dlDone")}${when}</span>`;
      } else {
        statusHtml = `<span class="sub">${T("dlWait")}</span>`;
      }

      const isFresh = freshOutboxIds.has(f.id) && !isDone && !st?.active;
      row.classList.toggle("fresh", isFresh);

      const nameEl = row.querySelector(".row-name");
      nameEl.innerHTML = `${extTagHtml(f.name)}<span class="row-name-txt">${esc(f.name)}</span>`;
      nameEl.title = f.name;
      const pathEl = row.querySelector(".row-path");
      if (f.sourcePath) {
        pathEl.textContent = `📁 ${f.sourcePath}`;
        pathEl.classList.remove("hidden");
      } else {
        pathEl.classList.add("hidden");
      }
      row.querySelector(".row-status").innerHTML = `${fmt(f.size)} · ${statusHtml}`;

      const barWrap = row.querySelector(".bar");
      barWrap.classList.toggle("hidden", !showBar);
      if (showBar) {
        const fill = barWrap.querySelector("i");
        fill.style.width = `${pct.toFixed(1)}%`;
        fill.style.background = barColor;
      }

      const btn = row.querySelector("button");
      btn.dataset.dl = f.id;
      btn.disabled = !!st?.active;
      btn.className = isDone ? "btn small ghost" : "btn small";
      btn.textContent = st?.active ? `${pct.toFixed(0)}%` : (isDone ? T("dlAgain") : T("dlBtn"));
    });
  }

  // After a download finishes, pull one fresh snapshot so a row never stays on the
  // phone's last "transferring" state if a live push was missed.
  let resyncTimer = null;
  function scheduleStateResync() {
    if (resyncTimer) clearTimeout(resyncTimer);
    resyncTimer = setTimeout(async () => {
      resyncTimer = null;
      try {
        const r = await fetch("/api/state", { cache: "no-store" });
        if (r.ok) handleStatePayload(await r.json());
      } catch {}
    }, 700);
  }

  // Browsers may hold back a download from this plain-http page (Brave: "insecure download" → Keep).
  const BROWSER_NOTE_KEY = "filesetu.browserNote.off";
  function showBrowserNote() {
    try { if (localStorage.getItem(BROWSER_NOTE_KEY) === "1") return; } catch {}
    const box = $("#browserNote");
    box.querySelector(".browser-note-txt").textContent = T("browserNote");
    $("#browserNoteOk").textContent = T("browserNoteOk");
    $("#browserNoteNever").textContent = T("browserNoteNever");
    box.classList.remove("hidden");
  }
  $("#zip").addEventListener("click", () => showBrowserNote());
  $("#browserNoteOk").onclick = () => $("#browserNote").classList.add("hidden");
  $("#browserNoteNever").onclick = () => {
    try { localStorage.setItem(BROWSER_NOTE_KEY, "1"); } catch {}
    $("#browserNote").classList.add("hidden");
  };

  function downloadOutboxFile(id) {
    const f = (lastState?.outbox || []).find(x => x.id === id);
    if (!f || dlState[id]?.active) return;
    freshOutboxIds.delete(id);
    updateIncomingBanner(lastState?.outbox || []);
    const url = `/api/file/${encodeURIComponent(f.id)}/${encodeURIComponent(f.name)}`;

    if (f.size > 300 * 1024 * 1024) {
      const a = document.createElement("a");
      a.href = url; a.download = f.name; document.body.appendChild(a); a.click(); a.remove();
      showBrowserNote();
      return;
    }

    const t0 = Date.now();
    dlState[id] = { active: true, pct: 0, loaded: 0, total: f.size, speed: "", done: false, err: false };
    renderOutboxInPlace(lastState?.outbox || []);

    const xhr = new XMLHttpRequest();
    xhr.open("GET", url);
    xhr.responseType = "blob";
    xhr.onprogress = e => {
      const tot = e.lengthComputable ? e.total : (f.size || e.loaded);
      const pct = tot > 0 ? Math.min(100, (e.loaded / tot) * 100) : 0;
      const secs = (Date.now() - t0) / 1000;
      dlState[id] = {
        active: true, pct, loaded: e.loaded, total: tot,
        speed: secs > 0.3 ? `${fmt(e.loaded / secs)}/s` : "",
        done: false, err: false,
      };
      renderOutboxInPlace(lastState?.outbox || []);
    };
    xhr.onload = () => {
      if (xhr.status === 200) {
        const blobUrl = URL.createObjectURL(xhr.response);
        const a = document.createElement("a");
        a.href = blobUrl; a.download = f.name; document.body.appendChild(a); a.click(); a.remove();
        setTimeout(() => URL.revokeObjectURL(blobUrl), 10000);
        showBrowserNote();
        dlState[id] = { active: false, pct: 100, loaded: f.size, total: f.size, speed: "", done: true, err: false };
        renderOutboxInPlace(lastState?.outbox || []);
        scheduleStateResync();
      } else if (xhr.status === 401) {
        delete dlState[id]; showLogin(T("pinAgain"));
      } else {
        dlState[id] = { active: false, pct: 0, loaded: 0, total: f.size, speed: "", done: false, err: true };
        renderOutboxInPlace(lastState?.outbox || []);
      }
    };
    xhr.onerror = () => {
      dlState[id] = { active: false, pct: 0, loaded: 0, total: f.size, speed: "", done: false, err: true };
      renderOutboxInPlace(lastState?.outbox || []);
    };
    xhr.send();
  }

  $("#outbox").addEventListener("click", e => {
    const btn = e.target.closest("[data-dl]");
    if (btn) downloadOutboxFile(btn.dataset.dl);
  });

  $("#clearOutboxBtn").onclick = async () => {
    // Only files already downloaded; files still waiting (or downloading) stay in the list
    const r = await fetch("/api/outbox?done=1", { method: "DELETE" }).catch(() => null);
    if (r && r.status === 401) showLogin(T("pinAgain"));
  };
  $("#clearReceivedBtn").onclick = async () => {
    const r = await fetch("/api/received", { method: "DELETE" }).catch(() => null);
    if (r && r.status === 401) showLogin(T("pinAgain"));
  };
  $("#clearNotesBtn").onclick = async () => {
    const r = await fetch("/api/text", { method: "DELETE" }).catch(() => null);
    if (r && r.status === 401) showLogin(T("pinAgain"));
  };

  // ---- Notes Interactions ----
  $("#notes").addEventListener("click", async e => {
    const c = e.target.closest("[data-copy]");
    const d = e.target.closest("[data-del]");
    if (c) {
      const n = (lastState?.notes || []).find(x => x.id === c.dataset.copy);
      if (!n) return;
      try { await navigator.clipboard.writeText(n.text); }
      catch {
        const ta = document.createElement("textarea"); ta.value = n.text;
        document.body.appendChild(ta); ta.select(); document.execCommand("copy"); ta.remove();
      }
      c.textContent = T("copied");
      setTimeout(() => { c.textContent = T("copy"); }, 1200);
    }
    if (d) {
      await fetch("/api/text/" + encodeURIComponent(d.dataset.del), { method: "DELETE" }).catch(() => {});
    }
  });

  async function sendText() {
    const v = $("#txt").value.trim();
    if (!v) return;
    const r = await fetch("/api/text", {
      method: "POST",
      headers: { "Content-Type": "text/plain; charset=utf-8" },
      body: v,
    }).catch(() => null);
    if (r && r.ok) $("#txt").value = "";
    else if (r && r.status === 401) showLogin(T("pinAgain"));
  }
  $("#sendTxt").onclick = sendText;
  $("#txt").addEventListener("keydown", e => { if (e.key === "Enter" && e.ctrlKey) sendText(); });

  // ---- Upload Queue with Cancel, Retry & Clear Done ----
  const drop = $("#drop");
  drop.onclick = () => $("#picker").click();
  $("#picker").onchange = e => { enqueueFiles(e.target.files); e.target.value = ""; };
  ["dragenter", "dragover"].forEach(t => drop.addEventListener(t, e => { e.preventDefault(); drop.classList.add("over"); }));
  ["dragleave", "drop"].forEach(t => drop.addEventListener(t, e => { e.preventDefault(); drop.classList.remove("over"); }));
  drop.addEventListener("drop", e => enqueueFiles(e.dataTransfer.files));
  window.addEventListener("dragover", e => e.preventDefault());
  window.addEventListener("drop", e => {
    e.preventDefault();
    if (e.target !== drop && !drop.contains(e.target) && e.dataTransfer?.files?.length) {
      enqueueFiles(e.dataTransfer.files);
    }
  });

  function updateClearQueueVisibility() {
    const hasFinished = uploadQueue.some(j => j.status === "done" || j.status === "failed" || j.status === "cancelled");
    $("#clearQueueBtn").classList.toggle("hidden", !hasFinished);
  }
  $("#clearQueueBtn").onclick = () => {
    for (let i = uploadQueue.length - 1; i >= 0; i--) {
      const j = uploadQueue[i];
      if (j.status === "done" || j.status === "failed" || j.status === "cancelled") {
        j.el.remove();
        uploadQueue.splice(i, 1);
      }
    }
    updateClearQueueVisibility();
  };

  function enqueueFiles(fileList) {
    for (const file of fileList) {
      if (file.size === 0 && !file.type) continue;
      const el = document.createElement("div");
      el.className = "row";
      const id = uploadSeq++;
      el.innerHTML = `<div class="row-info">
        <div class="row-name">${esc(file.name)}</div>
        <div class="bar"><i></i></div>
        <div class="sub q-status">${fmt(file.size)} — ${T("queued")}</div>
      </div>
      <div class="row-actions">
        <button class="btn small ghost q-act" type="button">${T("cancel")}</button>
      </div>`;
      $("#queue").prepend(el);
      const job = { id, file, el, status: "queued", xhr: null, abortCtrl: null };
      el.querySelector(".q-act").onclick = () => onJobAction(job);
      uploadQueue.push(job);
    }
    pumpQueue();
  }

  function onJobAction(job) {
    if (job.status === "queued") {
      job.status = "cancelled";
      setJobUi(job, 0, "var(--muted)", T("cancelled"), "retry");
      updateClearQueueVisibility();
    } else if (job.status === "running") {
      job.status = "cancelled";
      try { job.abortCtrl?.abort(); } catch {}
      try { job.xhr?.abort(); } catch {}
      setJobUi(job, 0, "var(--muted)", T("cancelled"), "retry");
      updateClearQueueVisibility();
    } else if (job.status === "failed" || job.status === "cancelled") {
      job.status = "queued";
      setJobUi(job, 0, "var(--blue)", `${fmt(job.file.size)} — ${T("queued")}`, "cancel");
      pumpQueue();
    }
  }

  function setJobUi(job, pct, color, msg, actionMode, statusClass = "") {
    const bar = job.el.querySelector(".bar i");
    const sub = job.el.querySelector(".q-status");
    const btn = job.el.querySelector(".q-act");
    bar.style.width = `${pct.toFixed(1)}%`;
    bar.style.background = color;
    sub.className = "sub q-status" + (statusClass ? " " + statusClass : "");
    sub.textContent = msg;
    if (actionMode === "hide") {
      btn.classList.add("hidden");
    } else if (actionMode === "retry") {
      btn.classList.remove("hidden");
      btn.textContent = T("retry");
    } else {
      btn.classList.remove("hidden");
      btn.textContent = T("cancel");
    }
  }

  let pumpBusy = false;
  async function pumpQueue() {
    if (pumpBusy) return;
    const job = uploadQueue.find(j => j.status === "queued");
    if (!job) return;
    pumpBusy = true;
    activeUploadCount++;
    job.status = "running";

    try {
      // Step 1: Request Accept/Reject approval on phone
      setJobUi(job, 0, "var(--warn)", T("waitingApprove"), "cancel", "warn");
      const ctrl = new AbortController();
      job.abortCtrl = ctrl;
      const reqResp = await fetch("/api/upload-request", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ name: job.file.name, size: job.file.size }),
        signal: ctrl.signal,
      });
      job.abortCtrl = null;
      if (job.status === "cancelled") return;
      if (reqResp.status === 401) {
        job.status = "failed";
        setJobUi(job, 0, "var(--err)", T("pinAgain"), "retry", "err");
        showLogin(T("pinAgain"));
        return;
      }
      const approval = await reqResp.json();
      if (!approval.accepted) {
        job.status = "failed";
        setJobUi(job, 0, "var(--err)", T("rejected"), "retry", "err");
        return;
      }

      // Step 2: Stream file bytes via PUT /api/upload
      await new Promise(resolve => {
        const xhr = new XMLHttpRequest();
        job.xhr = xhr;
        const t0 = Date.now();
        const url = `/api/upload?name=${encodeURIComponent(job.file.name)}&reqId=${encodeURIComponent(approval.reqId)}`;
        xhr.open("PUT", url);
        xhr.setRequestHeader("Content-Type", job.file.type || "application/octet-stream");
        xhr.upload.onprogress = e => {
          if (job.status === "cancelled") return;
          const tot = e.lengthComputable ? e.total : job.file.size;
          const pct = tot > 0 ? Math.min(100, (e.loaded / tot) * 100) : 0;
          const secs = (Date.now() - t0) / 1000;
          const spd = secs > 0.3 ? ` — ${fmt(e.loaded / secs)}/s` : "";
          setJobUi(job, pct, "var(--blue)", `${T("uploading")} ${pct.toFixed(0)}% (${fmt(e.loaded)} / ${fmt(tot)})${spd}`, "cancel");
        };
        xhr.onload = () => {
          job.xhr = null;
          if (job.status === "cancelled") { resolve(); return; }
          if (xhr.status === 200) {
            let finalName = job.file.name;
            try { finalName = JSON.parse(xhr.responseText).name || finalName; } catch {}
            const renamed = finalName !== job.file.name ? ` (${finalName})` : "";
            job.status = "done";
            setJobUi(job, 100, "var(--ok)", `${T("sentOk")}${renamed}`, "hide", "ok");
          } else if (xhr.status === 401) {
            job.status = "failed";
            setJobUi(job, 0, "var(--err)", T("pinAgain"), "retry", "err");
            showLogin(T("pinAgain"));
          } else {
            job.status = "failed";
            setJobUi(job, 0, "var(--err)", T("uploadFail"), "retry", "err");
          }
          resolve();
        };
        xhr.onerror = xhr.onabort = () => {
          job.xhr = null;
          if (job.status !== "cancelled") {
            job.status = "failed";
            setJobUi(job, 0, "var(--err)", T("uploadFail"), "retry", "err");
          }
          resolve();
        };
        xhr.send(job.file);
      });
    } catch {
      if (job.status !== "cancelled") {
        job.status = "failed";
        setJobUi(job, 0, "var(--err)", T("uploadFail"), "retry", "err");
      }
    } finally {
      activeUploadCount = Math.max(0, activeUploadCount - 1);
      pumpBusy = false;
      updateClearQueueVisibility();
      pumpQueue();
    }
  }

  window.addEventListener("beforeunload", e => {
    if (activeUploadCount > 0) { e.preventDefault(); e.returnValue = ""; }
  });

  // ---- MB Register Rendering ----
  function mbVerifyText(r) {
    const p = [];
    if (r.pinVerified) p.push(T("vPin"));
    if (r.signatureFile) p.push(T("vSig"));
    if (r.photoFile) p.push(T("vPh"));
    return p.length ? "✓ " + p.join(" + ") : T("vMan");
  }

  function renderMb(m, force) {
    const sig = JSON.stringify(m) + lang + mbMode + selectedMb + ($("#mbSearch").value || "");
    if (!force && sig === renderMb.lastSig) return;
    renderMb.lastSig = sig;

    $("#mbStatIss").textContent = T("mbIssStat")(m.givenCount || 0);
    $("#mbStatRet").textContent = T("mbRetStat")(m.withMeCount || 0);
    $("#mbStatTot").textContent = T("mbTotStat")(m.totalBooks || 0);
    $("#mbFiltIss").classList.toggle("ghost", mbMode !== "issued");
    $("#mbFiltAll").classList.toggle("ghost", mbMode !== "all");

    const books = m.books || [];
    $("#mbPicker").innerHTML = [`<option value="">${esc(T("mbAllBooks"))} (${books.length})</option>`]
      .concat(books.map(b => `<option value="${esc(b.mbNumber)}"${b.mbNumber === selectedMb ? " selected" : ""}>MB ${esc(b.mbNumber)}${b.workName ? " — " + esc(b.workName) : ""}</option>`))
      .join("");
    updateMbExportLinks();

    const givenSet = new Set(m.givenIds || []);
    const q = ($("#mbSearch").value || "").trim().toLowerCase();
    let list = (m.records || []).filter(r => {
      if (selectedMb && (r.mbNumber || "").toLowerCase() !== selectedMb.toLowerCase()) return false;
      if (!selectedMb && mbMode === "issued" && !givenSet.has(r.id)) return false;
      return true;
    });
    if (q) {
      list = list.filter(r =>
        (r.mbNumber || "").toLowerCase().includes(q) ||
        (r.workName || "").toLowerCase().includes(q) ||
        (r.personName || "").toLowerCase().includes(q) ||
        (r.designation || "").toLowerCase().includes(q) ||
        (r.remarks || "").toLowerCase().includes(q)
      );
    }

    if (!list.length) {
      $("#mbBody").innerHTML = `<div class="empty">${mbMode === "issued" && !selectedMb && !q ? T("mbEmptyIss") : T("mbEmpty")}</div>`;
      return;
    }

    const cols = T("mbCols");
    const rows = list.map(r => {
      const iss = r.action === "ISSUE";
      const activeIss = iss && givenSet.has(r.id);
      const badgeCls = activeIss ? "iss" : (iss ? "past" : "ret");
      const badgeTxt = activeIss ? T("mbIssued") : (iss ? T("mbIssuedPast") : T("mbReturned"));
      const badge = `<span class="badge ${badgeCls}">${badgeTxt}</span>`;
      const person = `<b>${esc(r.personName)}</b>` +
        (r.designation ? `<div class="sub">${esc(r.designation)}</div>` : "") +
        (r.phone ? `<div class="sub">${esc(r.phone)}</div>` : "");
      let proof = "";
      if (r.signatureFile) proof += `<img class="thumb-sig" src="/api/mb/file/${encodeURIComponent(r.signatureFile)}" data-zoom="/api/mb/file/${encodeURIComponent(r.signatureFile)}" alt="sig">`;
      if (r.photoFile) proof += `<img class="thumb-ph" src="/api/mb/file/${encodeURIComponent(r.photoFile)}" data-zoom="/api/mb/file/${encodeURIComponent(r.photoFile)}" alt="photo">`;
      if (!proof) proof = "—";
      return `<tr>
        <td><b>${esc(r.mbNumber)}</b>${r.workName ? `<div class="sub">${esc(r.workName)}</div>` : ""}${r.receiptCode ? `<div class="sub">${esc(r.receiptCode)}</div>` : ""}</td>
        <td>${badge}</td>
        <td>${person}</td>
        <td style="white-space:nowrap">${esc(fullDt(r.timestamp))}</td>
        <td><span class="${r.pinVerified ? "ok" : "sub"}">${esc(mbVerifyText(r))}</span></td>
        <td>${proof}</td>
        <td>${esc(r.remarks || "—")}</td>
      </tr>`;
    }).join("");
    $("#mbBody").innerHTML = `<table class="mb"><thead><tr>${cols.map(c => `<th>${esc(c)}</th>`).join("")}</tr></thead><tbody>${rows}</tbody></table>`;
  }

  $("#mbFiltIss").onclick = () => { mbMode = "issued"; selectedMb = ""; if (lastMb) renderMb(lastMb, true); };
  $("#mbFiltAll").onclick = () => { mbMode = "all"; if (lastMb) renderMb(lastMb, true); };
  $("#mbPicker").onchange = e => { selectedMb = e.target.value; if (selectedMb) mbMode = "all"; if (lastMb) renderMb(lastMb, true); };
  $("#mbSearch").addEventListener("input", () => { if (lastMb) renderMb(lastMb, true); });

  $("#mbBody").addEventListener("click", e => {
    const img = e.target.closest("[data-zoom]");
    if (img) {
      $("#modalImg").src = img.dataset.zoom;
      $("#modal").classList.remove("hidden");
    }
  });
  $("#modal").onclick = () => $("#modal").classList.add("hidden");
  window.addEventListener("keydown", e => { if (e.key === "Escape") $("#modal").classList.add("hidden"); });

  // ---- Boot ----
  applySoundIcon();
  applyLang();
  fetchStateOnce(true);
})();
