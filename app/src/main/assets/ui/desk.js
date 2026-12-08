/* 덜누름 데스크 — 바탕화면 셸 (바탕화면 아이콘, 작업 표시줄, 시작 메뉴, 내부 창) */
(function () {
  "use strict";

  // ---------- 앱(안드로이드)과 주고받기 ----------
  const A = window.DeskAndroid || null;
  let seq = 0;
  const waiting = new Map();
  function call(method, ...args) {
    if (!A) return mock(method, args);
    return new Promise((resolve) => {
      const id = ++seq;
      waiting.set(id, resolve);
      A.postMessage(JSON.stringify({ id, method, args }));
    });
  }
  const log = (m) => { if (A) A.postMessage(JSON.stringify({ log: String(m) })); else console.log(m); };
  if (A) {
    A.onmessage = (ev) => {
      let m;
      try { m = JSON.parse(ev.data); } catch (_) { return; }
      if (m.push) return onPush(m.push, m.data);
      const r = waiting.get(m.id);
      if (r) { waiting.delete(m.id); r(m.result); }
    };
  }
  // 브라우저에서 미리 볼 때 쓰는 가짜 응답
  function mock(method, args) {
    if (method === "apps") {
      const names = ["갤러리", "계산기 앱", "날씨", "메시지", "브라우저", "설정", "시계", "연락처", "음악", "전화", "지도", "카메라", "캘린더", "파일", "Play 스토어", "YouTube"];
      return Promise.resolve(names.map((label, i) => ({ pkg: "demo.app" + i, cls: "Main", label, glyph: label[0], color: i % 4 })));
    }
    if (method === "status") return Promise.resolve({ battery: 82, charging: false, net: "wifi", freeform: true, isDefault: false, wallpaper: 0, version: "미리보기" });
    if (method === "quick") return Promise.resolve({ vol: 7, volMax: 15, bright: 180, canWrite: true, airplane: false, saver: false, hasTorch: true, torch: false });
    if (method === "launch") return Promise.resolve({ ok: true, mode: args[2], freeform: true });
    if (method.startsWith("fs")) { // 내 컴퓨터 미리보기용 가짜 파일
      const H = "/storage/emulated/0", D = H + "/Download", now = Date.now();
      const f = (n, d, s, ago) => ({ n, p: D + "/" + n, d, s, m: now - ago * 3600e3, c: d ? 3 : undefined });
      const files = [f("사진 모음", true, 0, 30), f("회의 자료", true, 0, 50), f("덜누름데스크-1.7.0.apk", false, 5242880, 1), f("견적서.pdf", false, 284000, 3), f("여행.jpg", false, 2300000, 6), f("발표.pptx", false, 1900000, 26), f("노래.mp3", false, 4100000, 70), f("메모.txt", false, 1200, 90), f("자료.zip", false, 9800000, 200)];
      if (method === "fsRoots") return Promise.resolve({ home: H, access: { granted: true, kind: "all" }, places: [["다운로드", "Download", "down"], ["문서", "Documents", "doc"], ["사진", "Pictures", "pic"], ["카메라", "DCIM", "cam"], ["음악", "Music", "music"], ["동영상", "Movies", "video"]].map(([name, d, kind]) => ({ name, path: H + "/" + d, kind })),
        drives: [{ name: "내장 저장공간", path: H, total: 512e9, free: 301e9, removable: false }, { name: "SD 카드", path: "/storage/1A2B-3C4D", total: 128e9, free: 12e9, removable: true }] });
      if (method === "fsList") return Promise.resolve({ path: args[0], items: files, canWrite: true, access: true });
      if (method === "fsRecent") return Promise.resolve({ items: files.filter((x) => !x.d).slice(0, args[0] || 12) });
      if (method === "fsSearch") return Promise.resolve({ items: files.filter((x) => x.n.includes(args[1])) });
      return Promise.resolve(true);
    }
    if (method === "widgetProviders") return Promise.resolve([
      { i: 0, app: "시계", label: "디지털 시계", pkg: "demo.clock", w: 180, h: 80 },
      { i: 1, app: "날씨", label: "오늘 날씨", pkg: "demo.weather", w: 250, h: 110 },
      { i: 2, app: "캘린더", label: "일정", pkg: "demo.cal", w: 250, h: 250 }]);
    if (method === "addWidget") {
      const names = ["디지털 시계", "오늘 날씨", "일정"], sizes = [[180, 80], [250, 110], [250, 250]];
      setTimeout(() => onPush("widget-added", { id: Date.now() % 100000, label: names[args[0]], w: sizes[args[0]][0], h: sizes[args[0]][1] }), 200);
      return Promise.resolve(true);
    }
    return Promise.resolve(true);
  }

  // ---------- 도우미 ----------
  const $ = (id) => document.getElementById(id);
  function h(tag, props, ...kids) {
    const el = document.createElement(tag);
    if (props) for (const k in props) {
      const v = props[k];
      if (v == null || v === false) continue;
      if (k === "class") el.className = v;
      else if (k.startsWith("on")) el.addEventListener(k.slice(2), v);
      else if (k === "text") el.textContent = v;
      else el.setAttribute(k, v);
    }
    for (const kid of kids.flat()) if (kid != null && kid !== false) el.append(kid);
    return el;
  }
  function svg(d, box) {
    const s = document.createElementNS("http://www.w3.org/2000/svg", "svg");
    s.setAttribute("viewBox", box || "0 0 24 24");
    s.setAttribute("fill", "none"); s.setAttribute("stroke", "currentColor");
    s.setAttribute("stroke-width", "2"); s.setAttribute("stroke-linecap", "round"); s.setAttribute("stroke-linejoin", "round");
    for (const part of [].concat(d)) {
      const p = document.createElementNS("http://www.w3.org/2000/svg", "path");
      p.setAttribute("d", part);
      s.append(p);
    }
    return s;
  }
  // 선 그림 아이콘 (직접 그린 것)
  const IC = {
    search: ["M10.5 4a6.5 6.5 0 1 0 0 13 6.5 6.5 0 0 0 0-13z", "M20 20l-4.8-4.8"],
    right: "M4 2l4 4-4 4", left: "M8 2L4 6l4 4", up: "M2 8l4-4 4 4", down: "M2 4l4 4 4-4",
    widgets: ["M4 4h7v7H4z", "M13 4h7v7h-7z", "M4 13h7v7H4z", "M16.5 13v7", "M13 16.5h7"],
    gear: ["M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6z", "M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z"],
    device: ["M7 2h10a1 1 0 0 1 1 1v18a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1V3a1 1 0 0 1 1-1z", "M11 18h2"],
    bt: "M7 7l10 10-5 5V2l5 5L7 17",
    sun: ["M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8z", "M12 2v2", "M12 20v2", "M4.9 4.9l1.4 1.4", "M17.7 17.7l1.4 1.4", "M2 12h2", "M20 12h2", "M4.9 19.1l1.4-1.4", "M17.7 6.3l1.4-1.4"],
    sound: ["M11 5L6 9H2v6h4l5 4V5z", "M15.5 8.5a5 5 0 0 1 0 7", "M19 5a10 10 0 0 1 0 14"],
    mute: ["M11 5L6 9H2v6h4l5 4V5z", "M16 9l6 6", "M22 9l-6 6"],
    batt: ["M3 7h15a1 1 0 0 1 1 1v8a1 1 0 0 1-1 1H3a1 1 0 0 1-1-1V8a1 1 0 0 1 1-1z", "M22 11v2", "M6 10v4", "M9 10v4"],
    cal: ["M4 5h16v15H4z", "M4 10h16", "M8 3v4", "M16 3v4"],
    desktop: ["M3 4h18v12H3z", "M8 20h8", "M12 16v4"],
    taskview: ["M3 5h12v10H3z", "M9 9h12v10H9"],
    power: ["M12 3v8", "M6.3 6.8a8 8 0 1 0 11.4 0"],
    person: ["M12 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8z", "M3.5 22a8.5 8.5 0 0 1 17 0"],
    plane: ["M10.5 3.5a1.5 1.5 0 0 1 3 0V9l8 5v2l-8-2.5V19l2.5 2v1.5L12 21.5l-4 1V21l2.5-2v-5.5l-8 2.5v-2l8-5z"],
    leaf: ["M5 20c0-9 6-15 15-15 0 9-6 15-15 15z", "M5 20l8-8"],
    torch: ["M7 2h10l-1.5 6h-7z", "M8.5 8h7v12a2 2 0 0 1-2 2h-3a2 2 0 0 1-2-2z", "M12 12v3"],
    access: ["M12 2.5a1.8 1.8 0 1 0 0 3.6 1.8 1.8 0 0 0 0-3.6z", "M4 8.5l8 2 8-2", "M12 10.5v5", "M8.5 21.5l3.5-6 3.5 6"],
    pencil: ["M4 20h4L19 9l-4-4L4 16z", "M14 6l4 4"],
    open: ["M14 4h6v6", "M20 4l-9 9", "M18 14v6H4V6h6"],
    pin: ["M9 3h6l-1 6 3 3H7l3-3z", "M12 12v9"],
    unpin: ["M9 3h6l-1 6 3 3H7l3-3z", "M12 12v9", "M3 3l18 18"],
    info: ["M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z", "M12 11v6", "M12 7.5v.01"],
    trash: ["M4 7h16", "M9 7V4h6v3", "M6 7l1 13h10l1-13"],
    win: ["M3 5h18v14H3z", "M3 9h18"],
    halfL: ["M3 5h18v14H3z", "M12 5v14", "M5 8h5"],
    halfR: ["M3 5h18v14H3z", "M12 5v14", "M14 8h5"],
    full: ["M3 3h7", "M3 3v7", "M21 3h-7", "M21 3v7", "M3 21h7", "M3 21v-7", "M21 21h-7", "M21 21v-7"],
    photo: ["M3 5h18v14H3z", "M3 16l5-5 4 4 3-3 6 6", "M15.5 9h.01"],
    refresh: ["M20 11a8 8 0 1 0-2.3 5.7", "M20 4v7h-7"],
    brush: ["M18 3l3 3-9 9-3-3z", "M9 12c-3 0-5 2-5 5 0 1.5-1 2.5-2 3 4 1 9 0 9-5"],
    plus: ["M12 5v14", "M5 12h14"],
    home: ["M3 11l9-8 9 8", "M5 9v12h14V9"],
    close: ["M2.5 2.5l7 7", "M9.5 2.5l-7 7"],
    split: ["M3 4h18v16H3z", "M12 4v16", "M12 12h9"],
  };
  let toastTimer = 0;
  function toast(text) {
    const t = $("toast");
    t.textContent = text; t.hidden = false;
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => { t.hidden = true; }, 2600);
  }

  // ---------- 저장되는 설정 ----------
  const DEFAULTS = { pins: null, desktop: null, openMode: "full", wallpaper: 0, theme: "dark", notes: "", wins: {}, widgets: [], lately: [], tbAlign: "center", tbStyle: "dock", accent: "blue", userName: "사용자" };
  let S = Object.assign({}, DEFAULTS);
  try { Object.assign(S, JSON.parse(localStorage.getItem("desk_state") || "{}")); } catch (_) {}
  if (!Array.isArray(S.widgets)) S.widgets = [];
  // 1.5.1: 앱 띄우기 기본 방식을 전체 화면으로. 예전에 저장된 "창으로 열기"도 한 번만 전체 화면으로 바꿈(그 뒤 설정에서 고른 값은 그대로)
  if (S.modeV !== 2) { S.openMode = "full"; S.modeV = 2; try { localStorage.setItem("desk_state", JSON.stringify(S)); } catch (_) {} }
  if (A) document.documentElement.classList.add("native"); // 앱 안: 배경은 아래 층이 그림
  const save = () => { try { localStorage.setItem("desk_state", JSON.stringify(S)); } catch (_) {} };

  // ---------- 앱 목록 ----------
  // 내부 앱(이 화면 안에서 창으로 열리는 작은 도구)
  const BUILTIN = [
    { key: "in:files", label: "내 컴퓨터", art: "pc" },
    { key: "in:notes", label: "메모", glyph: "메", color: 0 },
    { key: "in:calc", label: "계산기", glyph: "계", color: 1 },
    { key: "in:cal", label: "달력", glyph: "달", color: 2 },
    { key: "in:settings", label: "데스크 설정", glyph: "설", color: 3 },
    { key: "in:arrange", label: "창정리", glyph: "창", color: 2 },
    { key: "in:site", label: "덜누름 앱센터", glyph: "덜", color: 3 }, // 1.7.1: 덜누름 사이트 앱센터 바로가기 (브라우저로 열림)
  ];
  const HIDDEN = [{ key: "in:wlog", label: "위젯 자리 기록", glyph: "기", color: 3 }]; // 목록에는 안 나오는 내부 창
  let apps = [];                 // 설치된 앱 {key, pkg, cls, label}
  const byKey = new Map();
  let status = { battery: -1, charging: false, net: "none", freeform: false, isDefault: false, version: "" };
  const recent = [];             // 이번에 켠 뒤 연 바깥 앱 (작업 표시줄에 점으로 표시)

  function iconOf(app, extra) {
    if (app.art) return fxPcArt("ico art" + (extra ? " " + extra : ""));
    if (app.glyph) return h("span", { class: "ico tile c" + app.color + (extra ? " " + extra : ""), text: app.glyph });
    return h("img", { class: "ico" + (extra ? " " + extra : ""), src: "/appicon/" + app.pkg + "/" + app.cls, alt: "", draggable: "false", loading: "lazy" });
  }

  async function loadApps() {
    const list = (await call("apps")) || [];
    apps = Array.isArray(list) ? list.map((a) => Object.assign({ key: a.pkg + "/" + a.cls }, a)) : [];
    byKey.clear();
    for (const b of BUILTIN.concat(HIDDEN)) byKey.set(b.key, b);
    for (const a of apps) byKey.set(a.key, a);
    if (!S.pins) {
      // 처음 한 번: 흔히 쓰는 앱을 작업 표시줄에 올려 둠
      const want = ["com.android.chrome", "com.sec.android.app.sbrowser", "com.sec.android.app.myfiles", "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.sec.android.gallery3d", "com.android.settings"];
      S.pins = [];
      for (const pkg of want) { const a = apps.find((x) => x.pkg === pkg); if (a && S.pins.length < 5) S.pins.push(a.key); }
      S.pins.push("in:notes");
    }
    if (!S.desktop) S.desktop = BUILTIN.map((b) => b.key);
    // 1.7.0: 내 컴퓨터를 바탕화면 맨 앞과 작업 표시줄에 (한 번만, 그 뒤 빼면 그대로)
    if (!S.fxV) { S.fxV = 1; if (!S.desktop.includes("in:files")) S.desktop.unshift("in:files"); if (!S.pins.includes("in:files")) S.pins.unshift("in:files"); }
    if (!S.arrV) { S.arrV = 1; if (!S.desktop.includes("in:arrange")) S.desktop.push("in:arrange"); } // 1.6: 창정리를 바탕화면에
    // 1.7.1: 덜누름 앱센터 바로가기를 바탕화면에 (한 번만, 그 뒤 빼면 그대로) — 덜누름 앱을 언제든 받을 수 있게
    if (!S.siteV) { S.siteV = 1; if (!S.desktop.includes("in:site")) { const i = S.desktop.indexOf("in:files"); S.desktop.splice(i >= 0 ? i + 1 : 0, 0, "in:site"); } }
    save();
    renderDesk(); renderTaskbar();
    if (!$("start").hidden) renderStart();
  }

  // ---------- 열기 ----------
  async function openApp(key, mode) {
    const app = byKey.get(key);
    if (!app) return toast("앱을 찾지 못했습니다. 제거된 앱일 수 있습니다.");
    closePanels();
    S.lately = [{ k: key, t: Date.now() }].concat(lately().filter((x) => x.k !== key)).slice(0, 12); save();
    if (key.startsWith("in:")) return openBuiltin(key);
    let m = mode || S.openMode, zone = null;
    if (m === "left" || m === "right") m = "zone:" + m;
    if (m.startsWith("zone:")) { zone = ZONES[m.slice(5)]; m = "zone"; }
    const r = await call("launch", app.pkg, app.cls, m, zone, tbSpace());
    if (r && r.error) return toast("열지 못했습니다: " + r.error);
    const i = recent.indexOf(key);
    if (i >= 0) recent.splice(i, 1);
    recent.unshift(key);
    if (recent.length > 8) recent.pop();
    renderTaskbar();
    return r;
  }

  // ---------- 누름 처리: 짧게 누르면 열기, 길게·오른쪽 누르면 메뉴 ----------
  function bindItem(el, key, where) {
    let timer = 0, long = false, sx = 0, sy = 0;
    el.addEventListener("pointerdown", (e) => {
      if (e.button === 2) return;
      long = false; sx = e.clientX; sy = e.clientY;
      clearTimeout(timer);
      timer = setTimeout(() => { long = true; showCtx(key, where, sx, sy); }, 520);
    });
    el.addEventListener("pointermove", (e) => { if (Math.hypot(e.clientX - sx, e.clientY - sy) > 10) clearTimeout(timer); });
    const cancel = () => clearTimeout(timer);
    el.addEventListener("pointerup", cancel); el.addEventListener("pointercancel", cancel); el.addEventListener("pointerleave", cancel);
    el.addEventListener("contextmenu", (e) => { e.preventDefault(); clearTimeout(timer); if (!long) { long = true; showCtx(key, where, e.clientX, e.clientY); } });
    el.addEventListener("click", (e) => {
      if (long) { long = false; e.preventDefault(); return; }
      if (where === "task") return taskClick(key);
      openApp(key);
    });
  }

  function menuItem(label, icon, fn, cls) {
    const c = $("ctx");
    return h("button", { class: cls || null, role: "menuitem", onclick: () => { c.hidden = true; fn(); } }, h("i", null, icon ? svg(icon) : null), h("span", { text: label }));
  }
  function placeMenu(x, y, above) {
    const c = $("ctx");
    c.hidden = false;
    const W = innerWidth, H = innerHeight, r = c.getBoundingClientRect();
    c.style.left = Math.max(6, Math.min(x, W - r.width - 6)) + "px";
    c.style.top = Math.max(6, Math.min(above ? y - r.height - 8 : y, H - r.height - 6)) + "px";
  }
  function togglePin(key) {
    if (S.pins.includes(key)) S.pins = S.pins.filter((k) => k !== key); else S.pins.push(key);
    save(); renderTaskbar(); if (!$("start").hidden) renderStart();
  }
  function showCtx(key, where, x, y) {
    const app = byKey.get(key);
    if (!app) return;
    const c = $("ctx");
    c.textContent = "";
    const item = menuItem;
    c.append(h("div", { class: "ctx-title", text: app.label }));
    const ext = !key.startsWith("in:");
    if (ext) {
      c.append(item("열기", IC.open, () => openApp(key)));
      c.append(item("창으로 열기", IC.win, () => openApp(key, "window")));
      if (splitCap() >= 2) c.append(item("화면 나눠 열기…", IC.split, () => splitOpen(key, { x, y, below: where !== "task" })));
      c.append(item("전체 화면으로 열기", IC.full, () => openApp(key, "full")));
    } else {
      c.append(item("열기", IC.open, () => openApp(key)));
    }
    c.append(h("hr"));
    const pinned = S.pins.includes(key), onDesk = S.desktop.includes(key);
    c.append(item(pinned ? "작업 표시줄에서 고정 해제" : "작업 표시줄에 고정", pinned ? IC.unpin : IC.pin, () => togglePin(key)));
    c.append(item(onDesk ? "바탕화면에서 빼기" : "바탕화면에 추가", IC.desktop, () => {
      if (onDesk) S.desktop = S.desktop.filter((k) => k !== key); else S.desktop.push(key);
      save(); renderDesk();
    }));
    if (where === "task") {
      const w = wins.find((x) => x.key === key);
      if (w) c.append(item("창 닫기", IC.close, () => closeWin(w)));
      else if (!pinned && recent.includes(key)) c.append(item("작업 표시줄에서 지우기", IC.close, () => { recent.splice(recent.indexOf(key), 1); renderTaskbar(); }));
    }
    if (ext) {
      c.append(h("hr"));
      c.append(item("앱 정보", IC.info, () => call("appInfo", app.pkg)));
      c.append(item("제거", IC.trash, () => call("uninstall", app.pkg), "danger"));
    }
    placeMenu(x, y, where === "task");
  }

  // ---------- 바탕화면 ----------
  function renderDesk() {
    const d = $("desk");
    d.textContent = "";
    for (const key of S.desktop || []) {
      const app = byKey.get(key);
      if (!app) continue;
      const el = h("button", { class: "dicon", title: app.label }, iconOf(app), h("span", { text: app.label }));
      bindItem(el, key, "desk");
      d.append(el);
    }
  }

  // ---------- 작업 표시줄 ----------
  function taskKeys() {
    const keys = (S.pins || []).filter((k) => byKey.has(k));
    const extra = [];
    for (const w of wins) if (!keys.includes(w.key) && !extra.includes(w.key)) extra.push(w.key);
    for (const k of recent) if (!keys.includes(k) && !extra.includes(k) && byKey.has(k)) extra.push(k);
    return { keys, extra };
  }
  function renderTaskbar() {
    const box = $("task-items");
    box.textContent = "";
    const { keys, extra } = taskKeys();
    const add = (key) => {
      const app = byKey.get(key);
      const w = wins.find((x) => x.key === key);
      const running = !!w || recent.includes(key);
      const active = !!w && !w.min && w === topWin();
      const el = h("button", { class: "tbtn titem" + (running ? " run" : "") + (active ? " active" : ""), "data-tip": app.label, "aria-label": app.label }, iconOf(app));
      bindItem(el, key, "task");
      box.append(el);
    };
    keys.forEach(add);
    if (extra.length && keys.length) box.append(h("span", { class: "tsep" }));
    extra.forEach(add);
  }
  function taskClick(key) {
    const w = wins.find((x) => x.key === key);
    if (!w) return openApp(key);
    closePanels();
    if (w.min) { w.min = false; w.el.hidden = false; focusWin(w); }
    else if (w === topWin()) { w.min = true; w.el.hidden = true; renderTaskbar(); }
    else focusWin(w);
  }

  const NET_ICON = {
    wifi: ["M2 8.5a15 15 0 0 1 20 0", "M5.5 12.5a10 10 0 0 1 13 0", "M9 16.2a5 5 0 0 1 6 0", "M12 20h.01"],
    cell: ["M4 20v-3", "M9 20v-7", "M14 20v-11", "M19 20V4"],
    wired: ["M4 6h16v9H4z", "M9 20h6", "M12 15v5"],
    other: ["M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z", "M3 12h18"],
    none: ["M2 8.5a15 15 0 0 1 20 0", "M9 16.2a5 5 0 0 1 6 0", "M4 4l16 16"],
  };
  let qs = {};   // 빠른 설정 상태 (음량·밝기·비행기 모드·절전·손전등)
  function renderTray() {
    const n = $("tray-net");
    n.textContent = "";
    n.append(svg(NET_ICON[status.net] || NET_ICON.none));
    const v = $("tray-vol");
    v.textContent = "";
    v.append(svg(qs.vol === 0 ? IC.mute : IC.sound));
    const b = $("tray-batt");
    b.hidden = status.battery < 0;
    b.className = (status.charging ? "chg" : status.battery <= 15 ? "low" : "");
    b.querySelector("i").style.setProperty("--lv", Math.max(6, status.battery) + "%");
    b.querySelector("b").textContent = status.battery + "%";
    $("tray").dataset.tip = ({ wifi: "와이파이 연결됨", cell: "모바일 데이터", wired: "유선 연결", other: "인터넷 연결됨", none: "인터넷 연결 없음" }[status.net] || "") +
      (status.battery >= 0 ? "\n배터리 " + status.battery + "%" + (status.charging ? " 충전 중" : "") : "");
  }
  function tick() {
    const now = new Date(), hh = now.getHours();
    $("clock-time").textContent = (hh < 12 ? "오전 " : "오후 ") + (hh % 12 || 12) + ":" + String(now.getMinutes()).padStart(2, "0");
    $("clock-date").textContent = now.getFullYear() + "-" + String(now.getMonth() + 1).padStart(2, "0") + "-" + String(now.getDate()).padStart(2, "0");
    $("tray-clock").dataset.tip = now.getFullYear() + "년 " + (now.getMonth() + 1) + "월 " + now.getDate() + "일 " + "일월화수목금토"[now.getDay()] + "요일";
  }
  async function refreshQuick() {
    const r = await call("quick");
    if (r && !r.error) { qs = r; renderTray(); }
    return qs;
  }
  // 상태는 여러 번 겹쳐 물을 수 있어, 늦게 도착한 옛 응답이 새 응답을 덮지 않게 합니다 (예: 배경 사진이 방금 생겼는데 "없음"으로 돌아가던 일)
  let statusSeq = 0, statusShown = 0, safeTold = false;
  async function refreshStatus() {
    const my = ++statusSeq;
    const r = await call("status");
    if (my < statusShown) return;
    statusShown = my;
    if (r && !r.error) {
      status = r; renderTray(); $("splitblock").hidden = !status.split;
      if (status.safe && !safeTold) { safeTold = true; toast("안전 모드로 열었어요: 위젯과 창정리 고급 기능은 잠시 쉽니다"); }
    }
    refreshQuick();
  }

  // ---------- 시작 메뉴 ----------
  function gridItem(app, cls) {
    const el = h("button", { class: cls, title: app.label }, iconOf(app), h("span", { text: app.label }));
    bindItem(el, app.key, "start");
    return el;
  }
  // 앱 이름의 첫 소리로 묶기 (ㄱ·ㄴ·… / A·B·… / #)
  const CHO = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ", CHO1 = "ㄱㄱㄴㄷㄷㄹㅁㅂㅂㅅㅅㅇㅈㅈㅊㅋㅌㅍㅎ";
  function letterOf(label) {
    const c = (label || "").trim().charCodeAt(0);
    if (c >= 0xac00 && c <= 0xd7a3) return CHO1[Math.floor((c - 0xac00) / 588)];
    const ch = (label || "").trim().charAt(0).toUpperCase();
    if (/[A-Z]/.test(ch)) return ch;
    if (CHO.includes(ch)) return CHO1[CHO.indexOf(ch)];
    return "#";
  }
  let startView = "home", pinPage = 0;
  const lately = () => (S.lately || []).map((x) => (typeof x === "string" ? { k: x, t: 0 } : x)).filter((x) => byKey.has(x.k));
  function relTime(t) {
    if (!t) return "최근에 연 앱";
    const m = Math.floor((Date.now() - t) / 60000);
    if (m < 1) return "방금";
    if (m < 60) return m + "분 전";
    if (m < 60 * 24 && new Date(t).getDate() === new Date().getDate()) return Math.floor(m / 60) + "시간 전";
    const d = new Date(t), y = new Date(); y.setDate(y.getDate() - 1);
    if (d.toDateString() === y.toDateString()) return "어제 " + (d.getHours() < 12 ? "오전 " : "오후 ") + (d.getHours() % 12 || 12) + ":" + String(d.getMinutes()).padStart(2, "0");
    return (d.getMonth() + 1) + "월 " + d.getDate() + "일";
  }
  function recItem(x) {
    const app = byKey.get(x.k);
    const el = h("button", { class: "ritem", title: app.label }, iconOf(app), h("span", null, h("b", { text: app.label }), h("small", { text: relTime(x.t) })));
    bindItem(el, app.key, "start");
    return el;
  }
  const pinCols = () => (innerWidth <= 380 ? 3 : innerWidth <= 600 ? 4 : 6);
  const kindOf = (a) => (a.key.startsWith("in:") ? "덜누름 데스크 도구" : "앱");
  function detailOf(app) {
    const ext = !app.key.startsWith("in:"), pinned = S.pins.includes(app.key);
    const act = (label, icon, fn) => h("button", { onclick: () => { fn(); } }, svg(icon), h("span", { text: label }));
    return h("div", { class: "sdetail" }, iconOf(app), h("b", { text: app.label }), h("small", { text: kindOf(app) }),
      h("div", { class: "acts" },
        act("열기", IC.open, () => openApp(app.key)),
        ext ? act("창으로 열기", IC.win, () => openApp(app.key, "window")) : null,
        ext && splitCap() >= 2 ? act("화면 나눠 열기…", IC.split, () => { const r = $("start").getBoundingClientRect(); splitOpen(app.key, { x: r.left + r.width / 2, y: r.top + 80, below: true }); }) : null,
        ext ? act("전체 화면으로 열기", IC.full, () => openApp(app.key, "full")) : null,
        act(pinned ? "작업 표시줄에서 고정 해제" : "작업 표시줄에 고정", pinned ? IC.unpin : IC.pin, () => togglePin(app.key)),
        ext ? act("앱 정보", IC.info, () => { closePanels(); call("appInfo", app.pkg); }) : null));
  }
  function renderStart() {
    const body = $("start-body");
    const q = $("search").value.trim().toLowerCase();
    body.textContent = "";
    const all = BUILTIN.concat(apps);
    if (q) {
      const hit = all.filter((a) => a.label.toLowerCase().includes(q))
        .sort((a, b) => (b.label.toLowerCase().startsWith(q) - a.label.toLowerCase().startsWith(q)) || a.label.localeCompare(b.label, "ko"));
      if (!hit.length) return body.append(h("div", { class: "empty", text: "'" + $("search").value.trim() + "'에 맞는 결과가 없습니다." }));
      const first = hit[0];
      const best = h("button", { class: "litem best" }, iconOf(first), h("span", null, h("b", { text: first.label }), h("small", { text: kindOf(first) })));
      bindItem(best, first.key, "start");
      const left = h("div", null, h("h4", { text: "가장 일치하는 항목" }), best);
      const detail = h("div", null, detailOf(first));
      if (hit.length > 1) {
        const list = h("div", { class: "list" });
        for (const a of hit.slice(1)) {
          const el = gridItem(a, "litem");
          el.addEventListener("pointerenter", () => { detail.textContent = ""; detail.append(detailOf(a)); });
          list.append(el);
        }
        left.append(h("h4", { text: "앱" }), list);
      }
      best.addEventListener("pointerenter", () => { detail.textContent = ""; detail.append(detailOf(first)); });
      body.append(h("div", { class: "sres" }, left, detail));
      return;
    }
    if (startView === "all" || startView === "rec") {
      const back = () => { startView = "home"; renderStart(); body.scrollTop = 0; };
      body.append(h("div", { class: "shead" }, h("h3", { text: startView === "all" ? "모든 앱" : "추천" }),
        h("button", { class: "pill back", id: "back-home", onclick: back }, svg(IC.left, "0 0 12 12"), "뒤로")));
      if (startView === "rec") {
        const L = lately();
        body.append(L.length ? h("div", { class: "rec" }, L.map(recItem)) : h("div", { class: "hint", text: "앱을 열면 최근에 연 앱이 여기에 나옵니다." }));
        return;
      }
      if (!apps.length) return body.append(h("div", { class: "empty", text: "앱 목록을 불러오는 중입니다…" }));
      const order = (l) => (l === "#" ? 2 : /[A-Z]/.test(l) ? 1 : 0);
      const sorted = all.slice().sort((a, b) => order(letterOf(a.label)) - order(letterOf(b.label)) || a.label.localeCompare(b.label, "ko"));
      const list = h("div", { class: "list" });
      let cur = null;
      for (const a of sorted) {
        const l = letterOf(a.label);
        if (l !== cur) { cur = l; list.append(h("div", { class: "letter", text: l })); }
        list.append(gridItem(a, "litem"));
      }
      body.append(list);
      return;
    }
    // 처음 화면: 고정됨(쪽마다 6×3) + 추천
    const seen = new Set(), pinned = [];
    for (const k of (S.pins || []).concat(BUILTIN.map((b) => b.key))) { const a = byKey.get(k); if (a && !seen.has(k)) { seen.add(k); pinned.push(a); } }
    const per = pinCols() * 3, pages = Math.max(1, Math.ceil(pinned.length / per));
    pinPage = Math.min(pinPage, pages - 1);
    body.append(h("div", { class: "shead" }, h("h3", { text: "고정됨" }),
      h("button", { class: "pill", id: "all-apps", onclick: () => { startView = "all"; renderStart(); body.scrollTop = 0; } }, "모든 앱", svg(IC.right, "0 0 12 12"))));
    const wrap = h("div", { class: "pinwrap" }, h("div", { class: "grid" }, pinned.slice(pinPage * per, pinPage * per + per).map((a) => gridItem(a, "gitem"))));
    if (pages > 1) {
      wrap.append(h("div", { class: "dots" }, Array.from({ length: pages }, (_, i) => h("button", { class: i === pinPage ? "on" : null, "aria-label": (i + 1) + "쪽", onclick: () => { pinPage = i; renderStart(); } }))));
      let wheelAt = 0;
      wrap.addEventListener("wheel", (e) => { e.preventDefault(); if (Date.now() - wheelAt < 300) return; wheelAt = Date.now(); pinPage = Math.max(0, Math.min(pages - 1, pinPage + (e.deltaY > 0 ? 1 : -1))); renderStart(); }, { passive: false });
      let sy = null;
      wrap.addEventListener("pointerdown", (e) => { sy = e.clientY; });
      wrap.addEventListener("pointerup", (e) => { if (sy != null && Math.abs(e.clientY - sy) > 40) { pinPage = Math.max(0, Math.min(pages - 1, pinPage + (e.clientY < sy ? 1 : -1))); renderStart(); } sy = null; });
    }
    body.append(wrap);
    body.append(h("div", { class: "shead" }, h("h3", { text: "추천" }),
      h("button", { class: "pill", onclick: () => { startView = "rec"; renderStart(); body.scrollTop = 0; } }, "자세히", svg(IC.right, "0 0 12 12"))));
    const L = lately().slice(0, 6);
    if (L.length) body.append(h("div", { class: "rec" }, L.map(recItem)));
    else body.append(h("div", { class: "hint", text: "앱을 열면 최근에 연 앱이 여기에 나옵니다." }));
  }
  function toggleStart(open, focusSearch) {
    const s = $("start");
    const want = open == null ? s.hidden : open;
    closePanels();
    if (!want) return;
    s.hidden = false;
    $("start-btn").classList.add("on");
    $("search").value = "";
    startView = "home"; pinPage = 0;
    $("me-name").textContent = S.userName || "사용자";
    renderStart();
    $("start-body").scrollTop = 0;
    if (focusSearch) setTimeout(() => $("search").focus(), 30);
  }
  function powerMenu() {
    const c = $("ctx");
    c.textContent = "";
    c.append(menuItem("데스크 설정", IC.gear, () => openApp("in:settings")),
      menuItem("기기 설정", IC.device, () => call("openSettings", "all")),
      menuItem("위젯 추가", IC.widgets, openWidgetPicker),
      h("hr"),
      menuItem("홈 앱 설정", IC.home, () => call("openSettings", "home")));
    const r = $("btn-power").getBoundingClientRect();
    placeMenu(r.left - 60, r.top, true);
  }

  // ---------- 빠른 설정 ----------
  let brightAsked = false, volBefore = 0;
  async function toggleQuick() {
    const q = $("quick");
    const want = q.hidden;
    closePanels();
    if (!want) return;
    q.hidden = false;
    $("tray").classList.add("on");
    await refreshQuick();
    if (q.hidden) return;
    drawQuick();
  }
  function drawQuick() {
    const q = $("quick");
    q.textContent = "";
    const netName = { wifi: "와이파이", cell: "모바일 데이터", wired: "유선", other: "연결됨", none: "와이파이" }[status.net] || "와이파이";
    // 타일: 왼쪽 = 켜고 끄기(또는 설정 열기), 오른쪽 ">" = 자세한 설정
    const tile = (icon, label, on, main, more) => h("div", { class: "qtile" + (on ? " on" : "") },
      h("div", { class: "qb" },
        h("button", { "aria-label": label, onclick: main }, svg(icon)),
        more ? h("button", { "aria-label": label + " 자세히", onclick: more }, svg(IC.right, "0 0 12 12")) : null),
      h("span", { text: label }));
    const open = (kind) => () => { closePanels(); call("openSettings", kind); };
    const tiles = [
      tile(NET_ICON[status.net === "none" ? "wifi" : status.net] || NET_ICON.wifi, netName, status.net === "wifi", open("internet"), open("wifi")),
      tile(IC.bt, "블루투스", false, open("bluetooth"), open("bluetooth")),
      tile(IC.plane, "비행기 모드", !!qs.airplane, open("airplane")),
      tile(IC.leaf, "절전 모드", !!qs.saver, open("saver")),
      qs.hasTorch ? tile(IC.torch, "손전등", !!qs.torch, async () => { const r = await call("torch", !qs.torch); if (r && r.error) toast(r.error); else { qs.torch = !qs.torch; drawQuick(); } })
        : tile(IC.desktop, "바탕화면 보기", false, () => { closePanels(); showDesktop(); }),
      tile(IC.access, "접근성", false, open("accessibility")),
    ];
    q.append(h("div", { class: "qgrid" }, tiles));
    const slider = (min, max, val, set) => {
      const r = h("input", { type: "range", min, max, value: val, "aria-label": "막대" });
      const paint = () => r.style.setProperty("--p", ((r.value - min) * 100 / Math.max(1, max - min)) + "%");
      paint();
      let t = 0;
      r.addEventListener("input", () => { paint(); clearTimeout(t); t = setTimeout(() => set(+r.value), 40); });
      return r;
    };
    const bright = slider(1, 255, qs.bright || 128, async (v) => {
      if (!qs.canWrite) {
        if (!brightAsked) { brightAsked = true; toast("밝기를 바꾸려면 다음 화면에서 '시스템 설정 변경'을 허용해 주세요."); call("openSettings", "write"); }
        return;
      }
      await call("setBrightness", v); qs.bright = v;
    });
    const volMax = qs.volMax || 15;
    const vol = slider(0, volMax, qs.vol == null ? 7 : qs.vol, async (v) => { await call("setVolume", v); qs.vol = v; renderTray(); volIcon(); });
    const volBtn = h("button", { "aria-label": "음소거", onclick: async () => {
      const v = qs.vol > 0 ? 0 : (volBefore || Math.round(volMax / 2));
      if (qs.vol > 0) volBefore = qs.vol;
      await call("setVolume", v); qs.vol = v; vol.value = v; vol.dispatchEvent(new Event("input")); renderTray(); volIcon();
    } });
    const volIcon = () => { volBtn.textContent = ""; volBtn.append(svg(qs.vol === 0 ? IC.mute : IC.sound)); };
    volIcon();
    q.append(h("div", { class: "qslide" + (qs.canWrite ? "" : " dim"), title: qs.canWrite ? "밝기" : "누르면 '시스템 설정 변경' 허용 화면이 열립니다" },
      h("button", { "aria-label": "디스플레이 설정", onclick: open("display") }, svg(IC.sun)), bright, h("span", { class: "more" })));
    q.append(h("div", { class: "qslide" }, volBtn, vol,
      h("button", { class: "more", "aria-label": "소리 출력 고르기", onclick: open("volume") }, svg(IC.right, "0 0 12 12"))));
    if (!qs.canWrite) bright.addEventListener("pointerdown", () => { if (!brightAsked) { brightAsked = true; toast("밝기를 바꾸려면 다음 화면에서 '시스템 설정 변경'을 허용해 주세요."); call("openSettings", "write"); } });
    q.append(h("div", { class: "qfoot" },
      h("span", { class: "qbat" }, svg(IC.batt), h("span", { text: status.battery >= 0 ? status.battery + "%" + (status.charging ? " · 충전 중" : "") : "" })),
      h("button", { title: "데스크 설정", "aria-label": "데스크 설정", onclick: () => openApp("in:settings") }, svg(IC.pencil)),
      h("button", { title: "기기 설정", "aria-label": "기기 설정", onclick: open("all") }, svg(IC.gear))));
  }
  function toggleCal() {
    const c = $("calfly");
    const want = c.hidden;
    closePanels();
    if (!want) return;
    c.textContent = "";
    const now = new Date();
    const body = h("div");
    buildCal(body);
    const cal = body.firstChild;
    const nav = cal.querySelectorAll(".cal-head button");
    if (nav.length === 2) { nav[0].textContent = ""; nav[0].append(svg(IC.up, "0 0 12 12")); nav[1].textContent = ""; nav[1].append(svg(IC.down, "0 0 12 12")); }
    const fold = h("button", { class: "tbtn", "aria-label": "달력 접기", onclick: () => { cal.hidden = !cal.hidden; fold.textContent = ""; fold.append(svg(cal.hidden ? IC.up : IC.down, "0 0 12 12")); } }, svg(IC.down, "0 0 12 12"));
    c.append(h("div", { class: "calfly-head" }, h("span", { text: (now.getMonth() + 1) + "월 " + now.getDate() + "일 " + "일월화수목금토"[now.getDay()] + "요일" }), fold), cal);
    c.hidden = false;
    $("tray-clock").classList.add("on");
  }
  function toggleTaskView() {
    const t = $("taskview");
    const want = t.hidden;
    closePanels();
    if (!want) return;
    t.textContent = "";
    const card = (app, onopen, onclose) => {
      const c = h("button", { class: "tv-card", onclick: () => { closePanels(); onopen(); } },
        h("div", { class: "tv-top" }, iconOf(app), h("span", { text: app.label }),
          onclose ? h("i", { "aria-label": "닫기", onclick: (e) => { e.stopPropagation(); onclose(); toggleTaskView(); toggleTaskView(); } }, svg(IC.close, "0 0 12 12")) : null),
        h("div", { class: "tv-shot" }, iconOf(app)));
      return c;
    };
    if (wins.length) {
      t.append(h("div", { class: "tv-head", text: "열린 창" }));
      t.append(h("div", { class: "tv-grid" }, wins.slice().sort((a, b) => b.z - a.z).map((w) => card(byKey.get(w.key), () => { w.min = false; w.el.hidden = false; focusWin(w); }, () => closeWin(w)))));
    }
    const ext = recent.filter((k) => byKey.has(k));
    if (ext.length) {
      t.append(h("div", { class: "tv-head", text: "이번에 연 앱" }));
      t.append(h("div", { class: "tv-grid" }, ext.map((k) => card(byKey.get(k), () => openApp(k)))));
    }
    if (!wins.length && !ext.length) t.append(h("div", { class: "tv-head", text: "열린 창이 없습니다" }));
    t.addEventListener("click", (e) => { if (e.target === t) closePanels(); }, { once: true });
    t.hidden = false;
  }
  function closePanels() {
    $("start").hidden = true; $("quick").hidden = true; $("ctx").hidden = true; $("wpick").hidden = true; $("calfly").hidden = true; $("snapfly").hidden = true; $("taskview").hidden = true; $("assist").hidden = true;
    $("start-btn").classList.remove("on"); $("tray").classList.remove("on"); $("tray-clock").classList.remove("on");
    hideTip();
  }
  // 작업 표시줄 풍선 도움말 (마우스를 잠깐 올려 두면 위에 뜸)
  let tipTimer = 0;
  function hideTip() { clearTimeout(tipTimer); const t = $("tip"); if (t) t.hidden = true; }
  function bindTips() {
    const bar = $("taskbar");
    for (const el of bar.querySelectorAll("[title]")) { el.dataset.tip = el.getAttribute("title"); el.removeAttribute("title"); }
    bar.addEventListener("pointerover", (e) => {
      if (e.pointerType !== "mouse") return;
      const el = e.target.closest("[data-tip]");
      hideTip();
      if (!el || !el.dataset.tip) return;
      tipTimer = setTimeout(() => {
        const t = $("tip"), r = el.getBoundingClientRect();
        t.textContent = el.dataset.tip; t.hidden = false;
        t.style.whiteSpace = "pre";
        const tr = t.getBoundingClientRect();
        t.style.left = Math.max(4, Math.min(r.left + r.width / 2 - tr.width / 2, innerWidth - tr.width - 4)) + "px";
        t.style.top = (r.top - tr.height - 10) + "px";
      }, 550);
    });
    bar.addEventListener("pointerout", hideTip);
    bar.addEventListener("pointerdown", hideTip);
  }
  function showDesktop() {
    for (const w of wins) { w.min = true; w.el.hidden = true; }
    renderTaskbar();
  }

  // ---------- 창 관리 ----------
  const wins = [];
  let z = 10;
  const layer = () => $("windows");
  const topWin = () => wins.filter((w) => !w.min).sort((a, b) => b.z - a.z)[0] || null;
  const area = () => { const r = layer().getBoundingClientRect(); return { w: r.width, h: r.height }; };
  const CTL = { min: "M2 6h8", max: "M2.5 2.5h7v7h-7z", restore: ["M4 4V2.5h5.5V8H8", "M2.5 4H8v5.5H2.5z"], close: ["M2.5 2.5l7 7", "M9.5 2.5l-7 7"] };

  function focusWin(w) {
    w.z = ++z; w.el.style.zIndex = w.z;
    for (const x of wins) x.el.classList.toggle("focus", x === w);
    renderTaskbar();
  }
  function applyRect(w) {
    const a = area();
    if (w.max) { Object.assign(w.el.style, { left: "0px", top: "0px", width: a.w + "px", height: a.h + "px" }); }
    else {
      w.w = Math.max(240, Math.min(w.w, a.w)); w.h = Math.max(180, Math.min(w.h, a.h));
      w.x = Math.max(-w.w + 80, Math.min(w.x, a.w - 80)); w.y = Math.max(0, Math.min(w.y, a.h - 40));
      Object.assign(w.el.style, { left: w.x + "px", top: w.y + "px", width: w.w + "px", height: w.h + "px" });
    }
    w.el.classList.toggle("max", !!w.max);
    w.maxBtn.textContent = ""; w.maxBtn.append(svg(w.max ? CTL.restore : CTL.max, "0 0 12 12"));
    w.maxBtn.setAttribute("aria-label", w.max ? "이전 크기로" : "최대화");
  }
  function remember(w) { S.wins[w.key] = { x: w.x, y: w.y, w: w.w, h: w.h, max: !!w.max }; save(); }
  function closeWin(w) {
    if (w.onclose) w.onclose();
    w.el.remove();
    wins.splice(wins.indexOf(w), 1);
    const t = topWin();
    if (t) focusWin(t); else renderTaskbar();
  }

  function openWindow(key, size, build) {
    const exist = wins.find((x) => x.key === key);
    if (exist) { exist.min = false; exist.el.hidden = false; focusWin(exist); return exist; }
    const app = byKey.get(key);
    const a = area();
    const saved = S.wins[key];
    const n = wins.length % 5;
    const w = { key, min: false, max: false, z: 0, w: size.w, h: size.h, x: 0, y: 0 };
    w.x = Math.max(8, Math.round((a.w - w.w) / 2) + (n - 2) * 26);
    w.y = Math.max(8, Math.round((a.h - w.h) / 3) + n * 22);
    if (saved) Object.assign(w, saved);
    if (a.w < 560) w.max = true; // 좁은 화면(접은 화면)에서는 꽉 채워 엽니다

    const bar = h("div", { class: "win-bar" }, iconOf(app), h("div", { class: "win-title", text: app.label }));
    const minBtn = h("button", { class: "win-ctl", "aria-label": "최소화", onclick: () => { w.min = true; w.el.hidden = true; const t = topWin(); if (t) focusWin(t); else renderTaskbar(); } }, svg(CTL.min, "0 0 12 12"));
    let snapTimer = 0, snapShown = false;
    w.maxBtn = h("button", { class: "win-ctl", onclick: () => { if (snapShown) { snapShown = false; return; } w.max = !w.max; applyRect(w); remember(w); } });
    // 최대화 단추: 마우스를 잠깐 올려 두거나 길게 누르면(오른쪽 누름) 창 배치 고르기
    w.maxBtn.addEventListener("pointerenter", (e) => { if (e.pointerType === "mouse") { clearTimeout(snapTimer); snapTimer = setTimeout(() => showSnap(w), 600); } });
    w.maxBtn.addEventListener("pointerleave", () => clearTimeout(snapTimer));
    w.maxBtn.addEventListener("pointerdown", (e) => { snapShown = false; if (e.pointerType !== "mouse") { clearTimeout(snapTimer); snapTimer = setTimeout(() => { snapShown = true; showSnap(w); }, 450); } });
    w.maxBtn.addEventListener("pointerup", () => { if (!snapShown) clearTimeout(snapTimer); });
    w.maxBtn.addEventListener("contextmenu", (e) => { e.preventDefault(); clearTimeout(snapTimer); snapShown = true; showSnap(w); });
    const closeBtn = h("button", { class: "win-ctl close", "aria-label": "닫기", onclick: () => closeWin(w) }, svg(CTL.close, "0 0 12 12"));
    bar.append(minBtn, w.maxBtn, closeBtn);
    const body = h("div", { class: "win-body" });
    w.el = h("div", { class: "win", role: "dialog", "aria-label": app.label }, bar, body, h("div", { class: "rz r" }), h("div", { class: "rz b" }), h("div", { class: "rz rb" }));
    w.el.addEventListener("pointerdown", () => { if (topWin() !== w) focusWin(w); }, true);
    for (const b of [minBtn, w.maxBtn, closeBtn]) b.addEventListener("pointerdown", (e) => e.stopPropagation());

    // 제목 줄 끌기: 옮기기 + 가장자리에 붙이기(왼쪽·오른쪽 반, 위 = 최대화)
    let drag = null, lastTap = 0;
    const preview = $("snap-preview");
    const snapAt = (e) => {
      const r = layer().getBoundingClientRect();
      const x = e.clientX - r.left, y = e.clientY - r.top;
      const quarter = splitCap() >= 4, cy = r.height * 0.18;
      if (x < 14 || x > r.width - 14) {
        const side = x < 14 ? "l" : "r";
        if (quarter && y < cy) return "t" + side;
        if (quarter && y > r.height - cy) return "b" + side;
        return side === "l" ? "left" : "right";
      }
      if (y < 10) return "max";
      return null;
    };
    bar.addEventListener("pointerdown", (e) => {
      const now = Date.now();
      if (now - lastTap < 320) { w.max = !w.max; applyRect(w); remember(w); lastTap = 0; return; }
      lastTap = now;
      bar.setPointerCapture(e.pointerId);
      drag = { id: e.pointerId, sx: e.clientX, sy: e.clientY, ox: w.x, oy: w.y, moved: false };
    });
    bar.addEventListener("pointermove", (e) => {
      if (!drag || e.pointerId !== drag.id) return;
      const dx = e.clientX - drag.sx, dy = e.clientY - drag.sy;
      if (!drag.moved && Math.hypot(dx, dy) < 6) return;
      if (!drag.moved) {
        drag.moved = true;
        if (w.max) { // 최대화된 창을 끌면 원래 크기로 돌아오며 손가락 아래에 놓임
          const a2 = area();
          w.max = false;
          w.x = Math.round(e.clientX - layer().getBoundingClientRect().left - w.w / 2); w.y = 0;
          drag.ox = w.x; drag.oy = w.y; drag.sx = e.clientX; drag.sy = e.clientY;
          w.x = Math.max(0, Math.min(w.x, a2.w - w.w));
          drag.ox = w.x;
        }
      }
      w.x = drag.ox + (e.clientX - drag.sx); w.y = drag.oy + (e.clientY - drag.sy);
      applyRect(w);
      const s = snapAt(e), a2 = area();
      preview.hidden = !s;
      if (s) { const z = ZONES[s]; Object.assign(preview.style, { left: (a2.w * z[0] + 6) + "px", top: (a2.h * z[1] + 6) + "px", width: (a2.w * (z[2] - z[0]) - 12) + "px", height: (a2.h * (z[3] - z[1]) - 12) + "px" }); }
    });
    const endDrag = (e) => {
      if (!drag || e.pointerId !== drag.id) return;
      const moved = drag.moved;
      drag = null; preview.hidden = true;
      if (!moved) return;
      const s = snapAt(e);
      if (s) snapTo(w, s); else { applyRect(w); remember(w); }
    };
    bar.addEventListener("pointerup", endDrag); bar.addEventListener("pointercancel", endDrag);

    // 크기 바꾸기
    for (const edge of w.el.querySelectorAll(".rz")) {
      let rs = null;
      edge.addEventListener("pointerdown", (e) => { e.stopPropagation(); edge.setPointerCapture(e.pointerId); rs = { id: e.pointerId, sx: e.clientX, sy: e.clientY, w: w.w, h: w.h }; focusWin(w); });
      edge.addEventListener("pointermove", (e) => {
        if (!rs || e.pointerId !== rs.id) return;
        if (!edge.classList.contains("b")) w.w = rs.w + (e.clientX - rs.sx);
        if (!edge.classList.contains("r")) w.h = rs.h + (e.clientY - rs.sy);
        applyRect(w);
      });
      const end = (e) => { if (rs && e.pointerId === rs.id) { rs = null; remember(w); } };
      edge.addEventListener("pointerup", end); edge.addEventListener("pointercancel", end);
    }

    layer().append(w.el);
    wins.push(w);
    build(body, w);
    applyRect(w);
    focusWin(w);
    return w;
  }

  // 창 배치: 화면을 나눠 붙이기 (반·반, ⅔·⅓, ⅓·⅔, 전체)
  // 화면 나누기 자리: [왼, 위, 오른, 아래] 비율 (작업 표시줄 위 넓이 기준)
  const ZONES = {
    max: [0, 0, 1, 1], left: [0, 0, .5, 1], right: [.5, 0, 1, 1], top: [0, 0, 1, .5], bottom: [0, .5, 1, 1],
    left2: [0, 0, 2 / 3, 1], right1: [2 / 3, 0, 1, 1], left1: [0, 0, 1 / 3, 1], right2: [1 / 3, 0, 1, 1],
    tl: [0, 0, .5, .5], tr: [.5, 0, 1, .5], bl: [0, .5, .5, 1], br: [.5, .5, 1, 1],
  };
  const ZONE_NAME = { max: "전체", left: "왼쪽 반", right: "오른쪽 반", top: "위쪽 반", bottom: "아래쪽 반", left2: "왼쪽 넓게", right1: "오른쪽 좁게",
    left1: "왼쪽 좁게", right2: "오른쪽 넓게", tl: "왼쪽 위", tr: "오른쪽 위", bl: "왼쪽 아래", br: "오른쪽 아래" };
  // 배치: 몇 개로 나누는지와 자리들
  const LAYOUTS = {
    L2: ["left", "right"], V2: ["top", "bottom"], T21: ["left2", "right1"], T12: ["left1", "right2"],
    L3: ["left", "tr", "br"], Q4: ["tl", "tr", "bl", "br"], F1: ["max"],
  };
  /** 화면 크기에 따라 나눌 수 있는 최대 개수: 좁으면 1(세로로 길면 위·아래 2), 보통 2, 넓으면 4 */
  function splitCap(a) {
    a = a || area();
    if (a.w >= 800 && a.h >= 560) return 4;
    if (a.w >= 600) return 2;
    return a.h >= 640 ? 2 : 1;
  }
  function layoutsFor(a) {
    a = a || area();
    const cap = splitCap(a), L = [];
    if (cap >= 2 && a.w >= 600) L.push("L2");
    if (cap >= 2 && (a.h > a.w || a.w < 600)) L.push("V2");
    if (cap >= 2 && a.w >= 900) L.push("T21", "T12");
    if (cap >= 4) L.push("L3", "Q4");
    L.push("F1");
    return L;
  }
  function snapTo(w, kind) {
    closePanels();
    if (kind === "max") w.max = true;
    else {
      const a = area(), z = ZONES[kind];
      w.max = false;
      Object.assign(w, { x: Math.round(a.w * z[0]), y: Math.round(a.h * z[1]), w: Math.round(a.w * (z[2] - z[0])), h: Math.round(a.h * (z[3] - z[1])) });
    }
    w.min = false; w.el.hidden = false;
    w.snap = kind;
    applyRect(w); remember(w); focusWin(w);
  }
  /** 윈도우 11식 배치 고르기 판. pick(zoneKey, layoutKey) */
  function showLayouts(anchor, title, pick) {
    const f = $("snapfly");
    f.textContent = "";
    if (title) f.append(h("div", { class: "sl-title", text: title }));
    for (const lk of layoutsFor()) {
      const box = h("div", { class: "sl", "data-layout": lk });
      for (const zk of LAYOUTS[lk]) {
        const z = ZONES[zk];
        const b = h("button", { "aria-label": ZONE_NAME[zk], "data-zone": zk, onclick: (e) => { e.stopPropagation(); f.hidden = true; pick(zk, lk); } });
        Object.assign(b.style, { left: "calc(" + (z[0] * 100) + "% + 2px)", top: "calc(" + (z[1] * 100) + "% + 2px)", width: "calc(" + ((z[2] - z[0]) * 100) + "% - 4px)", height: "calc(" + ((z[3] - z[1]) * 100) + "% - 4px)" });
        box.append(b);
      }
      f.append(box);
    }
    f.hidden = false;
    const r = f.getBoundingClientRect();
    f.style.left = Math.max(6, Math.min(anchor.x - r.width / 2, innerWidth - r.width - 6)) + "px";
    f.style.top = Math.max(6, Math.min(anchor.below ? anchor.y + 6 : anchor.y - r.height - 8, innerHeight - r.height - 6)) + "px";
  }
  function showSnap(w) {
    const b = w.maxBtn.getBoundingClientRect();
    showLayouts({ x: b.left + b.width / 2, y: b.bottom, below: true }, null, (zk) => snapTo(w, zk));
  }
  // 다른 앱을 화면 나누기 자리에 띄우기
  const tbSpace = () => Math.max(0, innerHeight - $("windows").getBoundingClientRect().bottom);
  async function launchZone(key, zk) {
    const app = byKey.get(key);
    if (!app) return null;
    if (key.startsWith("in:")) { const w = openBuiltin(key); if (w) snapTo(w, zk); return { ok: true }; }
    if (zk === "max") return openApp(key, "full");
    const was = recent.includes(key);
    const r = await openApp(key, "zone:" + zk);
    // 안드로이드는 이미 떠 있는 다른 앱 창을 홈 앱이 옮기지 못하게 합니다 → 그 경우 안내
    if (was && r && r.ok) toast("이미 열려 있던 앱은 자리가 바로 바뀌지 않을 수 있습니다. 그럴 땐 그 앱을 닫고 다시 \"화면 나눠 열기\"로 열어 주세요.");
    return r;
  }
  function splitOpen(key, anchor) {
    const app = byKey.get(key);
    if (!app) return;
    if (splitCap() < 2) return toast("화면이 좁아 나눠 열 수 없습니다. 펼친 화면이나 DeX에서 쓸 수 있습니다.");
    showLayouts(anchor, app.label + " — 띄울 자리 고르기", async (zk, lk) => {
      await launchZone(key, zk);
      const rest = LAYOUTS[lk].filter((z) => z !== zk);
      if (rest.length) setTimeout(() => showAssist(rest, [key]), 350);
    });
  }
  /** 남은 자리 채우기: 남은 자리마다 띄울 앱을 고름 (윈도우 11의 "스냅 도우미"처럼) */
  function showAssist(zones, used) {
    const box = $("assist");
    box.textContent = "";
    const a = area();
    const cands = () => {
      const keys = [];
      for (const k of recent.concat(lately().map((x) => x.k), S.pins || [])) if (!keys.includes(k) && !used.includes(k) && byKey.has(k)) keys.push(k);
      for (const b of BUILTIN.concat(apps)) if (keys.length < 16 && !keys.includes(b.key) && !used.includes(b.key)) keys.push(b.key);
      return keys.slice(0, 16);
    };
    const left = new Set(zones);
    const draw = () => {
      box.textContent = "";
      if (!left.size) { box.hidden = true; return; }
      for (const zk of left) {
        const z = ZONES[zk];
        const cell = h("div", { class: "as-zone" },
          h("div", { class: "as-head" }, h("b", { text: ZONE_NAME[zk] + "에 띄울 앱" }),
            h("button", { class: "pill", onclick: () => { left.delete(zk); draw(); } }, "건너뛰기")),
          h("div", { class: "as-grid" }, cands().map((k) => {
            const app = byKey.get(k);
            return h("button", { class: "gitem", title: app.label, onclick: async () => { used.push(k); left.delete(zk); draw(); await launchZone(k, zk); } }, iconOf(app), h("span", { text: app.label }));
          })));
        Object.assign(cell.style, { left: (a.w * z[0] + 6) + "px", top: (a.h * z[1] + 6) + "px", width: (a.w * (z[2] - z[0]) - 12) + "px", height: (a.h * (z[3] - z[1]) - 12) + "px" });
        box.append(cell);
      }
      box.hidden = false;
    };
    draw();
  }

  // ---------- 내 컴퓨터 (파일 탐색기, 1.7.0) ----------
  // 내장 저장공간 · SD 카드 · USB의 폴더와 파일을 윈도우 탐색기처럼 봅니다. 파일 읽기·옮기기는 앱 쪽(Files.java)이 합니다.
  const FX_PC = ":pc", FX_RECENT = ":recent";
  let fxClip = null;            // { paths, move } 잘라내기·복사한 항목
  const fxPrefs = () => (S.fx = Object.assign({ view: "details", sort: "name", desc: false, hidden: false }, S.fx || {}));
  const FX_KINDS = {
    image: ["jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "bmp", "dng", "svg"], video: ["mp4", "mkv", "mov", "avi", "webm", "3gp", "m4v", "ts"],
    audio: ["mp3", "m4a", "wav", "flac", "ogg", "aac", "opus", "amr", "mid"], pdf: ["pdf"], doc: ["doc", "docx", "hwp", "hwpx", "odt", "rtf"],
    sheet: ["xls", "xlsx", "csv", "ods", "cell"], slide: ["ppt", "pptx", "odp", "key", "show"], text: ["txt", "md", "log", "json", "xml", "html", "htm", "js", "css", "java", "py", "ini"],
    zip: ["zip", "rar", "7z", "tar", "gz", "alz", "egg"], apk: ["apk", "apks", "xapk"],
  };
  const FX_COLOR = { image: "#2fa36b", video: "#9b51e0", audio: "#e8801c", pdf: "#e5484d", doc: "#2f6fe0", sheet: "#1d9a50", slide: "#e0662b", text: "#7b8494", zip: "#a87b3f", apk: "#7c6cf0", file: "#7b8494" };
  const fxExt = (n) => { const i = n.lastIndexOf("."); return i > 0 ? n.slice(i + 1).toLowerCase() : ""; };
  function fxKind(it) {
    if (it.d) return "folder";
    const e = fxExt(it.n);
    for (const k in FX_KINDS) if (FX_KINDS[k].includes(e)) return k;
    return "file";
  }
  const fxType = (it) => it.d ? "파일 폴더" : fxExt(it.n) ? fxExt(it.n).toUpperCase() + " 파일" : "파일";
  const fxSize = (b) => b == null || b < 0 ? "" : b < 1024 ? b + "바이트" : b < 1048576 ? Math.ceil(b / 1024).toLocaleString() + "KB" : b < 1073741824 ? (b / 1048576).toFixed(1) + "MB" : (b / 1073741824).toFixed(1) + "GB";
  function fxDate(t) {
    if (!t) return "";
    const d = new Date(t), p = (n) => String(n).padStart(2, "0"), hh = d.getHours();
    return d.getFullYear() + "-" + p(d.getMonth() + 1) + "-" + p(d.getDate()) + " " + (hh < 12 ? "오전 " : "오후 ") + ((hh % 12) || 12) + ":" + p(d.getMinutes());
  }
  const fxThumb = (p) => "/thumb" + p.split("/").map(encodeURIComponent).join("/");
  // 화면 규칙(CSP)상 style 속성 글은 막히므로 색·비율은 CSS 변수로 넣음
  function tint(el, k, v) { el.style.setProperty(k, v); return el; }
  // 내 컴퓨터 아이콘: 직접 그린 모니터 (파란 화면 + 보라 그림자, 받침대)
  const PC_ART = '<svg viewBox="0 0 48 48" aria-hidden="true"><rect x="3" y="7" width="42" height="29" rx="3.5" fill="#262b36"/><rect x="5.5" y="9.5" width="37" height="22" rx="1.8" fill="#3b7bf2"/><path d="M42.5 15.5v14.2a1.8 1.8 0 0 1-1.8 1.8H18z" fill="#7b5cf0" opacity=".75"/><path d="M5.5 25.5L24 9.5h8L5.5 31.5z" fill="#9fe3ff" opacity=".35"/><rect x="20.5" y="36" width="7" height="4.6" fill="#8d96a6"/><rect x="12.5" y="40.2" width="23" height="3.4" rx="1.7" fill="#c5ccd8"/></svg>';
  function fxPcArt(cls) { return fxArt(PC_ART, cls); }
  function fxArt(markup, cls) { const s = h("span", { class: cls }); s.innerHTML = markup; return s; }
  // 직접 그린 폴더·파일 그림 (채운 그림)
  const FX_FOLDER = '<svg viewBox="0 0 48 48" aria-hidden="true"><path d="M4 12a3 3 0 0 1 3-3h11l4 4h19a3 3 0 0 1 3 3v21a3 3 0 0 1-3 3H7a3 3 0 0 1-3-3z" fill="#d9a21b"/><path d="M4 18a3 3 0 0 1 3-3h34a3 3 0 0 1 3 3v19a3 3 0 0 1-3 3H7a3 3 0 0 1-3-3z" fill="#f6c94a"/><path d="M4 18a3 3 0 0 1 3-3h34a3 3 0 0 1 3 3v1H4z" fill="#fbe08f"/></svg>';
  function fxFileArt(kind, ext) {
    const c = FX_COLOR[kind] || FX_COLOR.file, label = (ext || "").slice(0, 4).toUpperCase().replace(/[<>&"]/g, "");
    return '<svg viewBox="0 0 48 48" aria-hidden="true"><path d="M11 4h18l10 10v28a3 3 0 0 1-3 3H11a3 3 0 0 1-3-3V7a3 3 0 0 1 3-3z" fill="#f4f6fa" stroke="#c9d0dc" stroke-width="1"/><path d="M29 4v7a3 3 0 0 0 3 3h7" fill="#dde3ec"/>' +
      '<rect x="5" y="27" width="26" height="12" rx="2.5" fill="' + c + '"/>' +
      (label ? '<text x="18" y="36" text-anchor="middle" font-size="' + (label.length > 3 ? 7 : 8) + '" font-weight="700" font-family="sans-serif" fill="#fff">' + label + "</text>" : "") + "</svg>";
  }
  function fxIcon(it, big) {
    const kind = fxKind(it);
    if (kind === "folder") return fxArt(FX_FOLDER, "fx-ico");
    const box = fxArt(fxFileArt(kind, fxExt(it.n)), "fx-ico");
    if ((kind === "image" || kind === "video") && (big || S.fx.thumbs !== false)) {
      const im = h("img", { class: "fx-thumb" + (kind === "video" ? " vid" : ""), src: fxThumb(it.p), alt: "", loading: "lazy", draggable: "false" });
      im.addEventListener("error", () => im.remove());
      box.append(im);
    }
    return box;
  }
  const FX_DRIVE = '<svg viewBox="0 0 48 48" aria-hidden="true"><rect x="5" y="17" width="38" height="16" rx="3" fill="#8b95a7"/><rect x="5" y="17" width="38" height="8" rx="3" fill="#b4bccb"/><rect x="9" y="27" width="16" height="2.4" rx="1.2" fill="#5e6778"/><circle cx="37" cy="28.2" r="1.8" fill="#7cf29a"/></svg>';
  const FX_CARD = '<svg viewBox="0 0 48 48" aria-hidden="true"><path d="M14 6h16l8 8v26a3 3 0 0 1-3 3H14a3 3 0 0 1-3-3V9a3 3 0 0 1 3-3z" fill="#4a5568"/><path d="M16 6v8M20 6v8M24 6v8M28 6v8" stroke="#e7c35a" stroke-width="2"/><rect x="15" y="26" width="18" height="9" rx="1.5" fill="#6b778c"/></svg>';
  const PLACE_IC = { desk: IC.desktop, down: ["M12 4v11", "M7 10l5 5 5-5", "M5 20h14"], doc: ["M6 3h8l4 4v14H6z", "M14 3v4h4", "M9 12h6", "M9 16h6"],
    pic: IC.photo, cam: ["M4 8h4l2-3h4l2 3h4v12H4z", "M12 11a3 3 0 1 0 0 6 3 3 0 0 0 0-6z"], music: ["M9 18V5l11-2v13", "M6 15a3 3 0 1 0 0 6 3 3 0 0 0 0-6z", "M17 13a3 3 0 1 0 0 6 3 3 0 0 0 0-6z"],
    video: ["M3 6h13v12H3z", "M16 10l5-3v10l-5-3"] };
  const PLACE_COLOR = { desk: "#4aa3ff", down: "#36b37e", doc: "#7b8494", pic: "#3fa9f5", cam: "#8a7cf0", music: "#f08a24", video: "#c157d8" };
  const FXI = {
    back: ["M19 12H5", "M11 6l-6 6 6 6"], fwd: ["M5 12h14", "M13 6l6 6-6 6"], up: ["M12 19V5", "M6 11l6-6 6 6"],
    newdir: ["M3 6h6l2 2h10v11H3z", "M12 11v5", "M9.5 13.5h5"], cut: ["M6 9a3 3 0 1 0 0-6 3 3 0 0 0 0 6z", "M6 21a3 3 0 1 0 0-6 3 3 0 0 0 0 6z", "M20 4L8.1 15.9", "M14.5 14.5L20 20", "M8.1 8.1L12 12"],
    copy: ["M8 8h12v12H8z", "M16 8V4H4v12h4"], paste: ["M9 3h6v3H9z", "M7 4.5H5V21h14V4.5h-2", "M9 12h6", "M9 16h6"],
    share: ["M18 8a3 3 0 1 0 0-6 3 3 0 0 0 0 6z", "M6 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z", "M18 22a3 3 0 1 0 0-6 3 3 0 0 0 0 6z", "M8.6 13.5l6.8 4", "M15.4 6.5l-6.8 4"],
    sort: ["M7 4v16", "M3 16l4 4 4-4", "M14 6h7", "M14 12h5", "M14 18h3"], list: ["M8 6h13", "M8 12h13", "M8 18h13", "M3.5 6h.01", "M3.5 12h.01", "M3.5 18h.01"],
    grid: ["M4 4h7v7H4z", "M13 4h7v7h-7z", "M4 13h7v7H4z", "M13 13h7v7h-7z"], more: ["M5 12h.01", "M12 12h.01", "M19 12h.01"],
    clock: ["M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z", "M12 7v5l3 2"], menu: ["M4 6h16", "M4 12h16", "M4 18h16"], check: "M5 12l5 5 9-10",
    eye: ["M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12z", "M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6z"], folder: ["M3 6h6l2 2h10v11H3z"],
  };

  function buildFiles(body, w) {
    const P = fxPrefs();
    const st = { path: FX_PC, back: [], fwd: [], items: [], sel: new Set(), roots: null, q: "", anchor: -1, view: [], token: 0, ptr: "mouse", where: "", loading: Promise.resolve() };
    const root = h("div", { class: "fx" });
    const cmd = h("div", { class: "fx-cmd" });
    const nb = (ic, label, fn) => { const b = h("button", { class: "fx-nb", "aria-label": label, "data-tip": label, title: label, onclick: fn }, svg(ic)); return b; };
    const backB = nb(FXI.back, "뒤로 (Alt+←)", () => goBack()), fwdB = nb(FXI.fwd, "앞으로", () => goFwd()), upB = nb(FXI.up, "위로 (Alt+↑)", () => goUp()), refB = nb(IC.refresh, "새로 고침", () => load());
    const navT = nb(FXI.menu, "탐색 창", () => root.classList.toggle("nav-open"));
    navT.classList.add("fx-navt");
    const addr = h("div", { class: "fx-addr" });
    const search = h("input", { class: "fx-search", type: "search", placeholder: "검색", autocomplete: "off", autocapitalize: "off", spellcheck: "false" });
    const nav = h("nav", { class: "fx-nav", "aria-label": "탐색 창" });
    const main = h("div", { class: "fx-main", tabindex: "-1" });
    const banner = h("div", { class: "fx-banner", hidden: "" });
    const stat = h("div", { class: "fx-status" });
    const dlg = h("div", { class: "fx-dlg", hidden: "" });
    root.append(cmd, h("div", { class: "fx-bar" }, navT, backB, fwdB, upB, refB, addr, h("label", { class: "fx-sbox" }, svg(IC.search), search)),
      h("div", { class: "fx-split" }, nav, h("div", { class: "fx-right" }, banner, main)), stat, dlg);
    body.append(root);
    if (typeof ResizeObserver === "function") new ResizeObserver(() => {
      const wd = root.clientWidth;
      const was = root.classList.contains("tiny");
      root.classList.toggle("narrow", wd < 640); root.classList.toggle("tiny", wd < 470);
      if (was !== root.classList.contains("tiny")) drawAddr();
    }).observe(root);

    // ---- 이름 붙이기 ----
    const drives = () => (st.roots && st.roots.drives) || [];
    const places = () => (st.roots && st.roots.places) || [];
    const home = () => (st.roots && st.roots.home) || "/storage/emulated/0";
    function nameOf(p) {
      if (p === FX_PC) return "내 컴퓨터";
      if (p === FX_RECENT) return "최근 파일";
      const pl = places().find((x) => x.path === p); if (pl) return pl.name;
      const dr = drives().find((x) => x.path === p); if (dr) return dr.name;
      return p.split("/").pop() || p;
    }
    function crumbs(p) {
      const out = [[FX_PC, "내 컴퓨터"]];
      if (p === FX_PC) return out;
      if (p === FX_RECENT) return out.concat([[FX_RECENT, "최근 파일"]]);
      const dr = drives().slice().sort((a, b) => b.path.length - a.path.length).find((x) => p === x.path || p.startsWith(x.path + "/"));
      if (!dr) { let acc = ""; for (const s of p.split("/").filter(Boolean)) { acc += "/" + s; out.push([acc, s]); } return out; }
      out.push([dr.path, dr.name]);
      let acc = dr.path;
      for (const s of p.slice(dr.path.length).split("/").filter(Boolean)) { acc += "/" + s; out.push([acc, nameOf(acc)]); }
      return out;
    }
    const real = () => st.path !== FX_PC && st.path !== FX_RECENT && !st.q;

    // ---- 주소 표시줄 ----
    function drawAddr() {
      addr.textContent = "";
      const cs = crumbs(st.path);
      const show = root.classList.contains("tiny") ? cs.slice(-2) : cs;
      show.forEach(([p, n], i) => {
        if (i) addr.append(h("i", { class: "fx-sep" }, svg(IC.right, "0 0 12 12")));
        else addr.append(st.path === FX_PC ? fxPcArt("fx-addr-ico") : h("i", { class: "fx-addr-ico2" }, svg(FXI.folder)));
        addr.append(h("button", { class: "fx-crumb", onclick: (e) => { e.stopPropagation(); go(p); } }, n));
      });
      if (st.q) addr.append(h("i", { class: "fx-sep" }, svg(IC.right, "0 0 12 12")), h("span", { class: "fx-crumb", text: "\"" + st.q + "\" 검색 결과" }));
      backB.disabled = !st.back.length; fwdB.disabled = !st.fwd.length; upB.disabled = st.path === FX_PC;
      search.placeholder = (real() || st.q ? nameOf(st.searchBase || st.path) : "내장 저장공간") + " 검색";
      w.el.querySelector(".win-title").textContent = st.q ? "검색 결과" : nameOf(st.path);
    }
    // 주소를 직접 적기: 빈 곳을 누르면 경로 입력
    addr.addEventListener("click", () => {
      if (!real()) return;
      const inp = h("input", { class: "fx-addr-in", value: st.path, spellcheck: "false", autocapitalize: "off" });
      addr.textContent = ""; addr.append(inp); inp.focus(); inp.select();
      const done = (ok) => { if (ok && inp.value.trim()) go(inp.value.trim().replace(/\/+$/, "") || "/"); else drawAddr(); };
      inp.addEventListener("keydown", (e) => { e.stopPropagation(); if (e.key === "Enter") done(true); if (e.key === "Escape") done(false); });
      inp.addEventListener("blur", () => done(false));
    });

    // ---- 탐색 창(왼쪽) ----
    function drawNav() {
      nav.textContent = "";
      const row = (p, label, icon, extra) => {
        const b = h("button", { class: "fx-nitem" + (st.path === p && !st.q ? " on" : "") + (extra || ""), onclick: () => { root.classList.remove("nav-open"); go(p); } }, icon, h("span", { text: label }));
        nav.append(b);
        return b;
      };
      row(FX_RECENT, "최근 파일", tint(h("i", { class: "fx-pi" }, svg(FXI.clock)), "--c", "#6b7a90"));
      nav.append(h("hr"));
      row(FX_PC, "내 컴퓨터", fxPcArt("fx-pi art"));
      for (const pl of places()) row(pl.path, pl.name, tint(h("i", { class: "fx-pi" }, svg(PLACE_IC[pl.kind] || FXI.folder)), "--c", PLACE_COLOR[pl.kind]), " sub");
      for (const d of drives()) row(d.path, d.name, fxArt(d.removable ? FX_CARD : FX_DRIVE, "fx-pi art"), " sub");
    }

    // ---- 불러오기 ----
    function go(p, keep) {
      if (!keep && (p !== st.path || st.q)) { st.back.push(st.path); st.fwd = []; }
      st.path = p; st.q = ""; search.value = "";
      return load();
    }
    function goBack() { if (st.q) { st.q = ""; search.value = ""; return load(); } if (!st.back.length) return; st.fwd.push(st.path); st.path = st.back.pop(); return load(); }
    function goFwd() { if (!st.fwd.length) return; st.back.push(st.path); st.path = st.fwd.pop(); return load(); }
    function goUp() {
      if (st.path === FX_PC) return;
      if (st.path === FX_RECENT || drives().some((d) => d.path === st.path) || !st.path.includes("/", 1)) return go(FX_PC);
      return go(st.path.slice(0, st.path.lastIndexOf("/")) || FX_PC);
    }
    async function roots() {
      const r = await call("fsRoots");
      if (r && !r.error) st.roots = r;
      const acc = st.roots && st.roots.access;
      banner.textContent = "";
      banner.hidden = !acc || acc.granted;
      if (acc && !acc.granted) banner.append(h("span", { text: acc.kind === "all" ? "다운로드·사진·하위 폴더의 모든 파일을 보려면 '모든 파일 접근'을 허용해 주세요." : "기기 안의 파일을 보려면 저장공간 접근을 허용해 주세요." }),
        h("button", { class: "btn primary", onclick: () => call("fsAsk") }, acc.kind === "all" ? "허용하러 가기" : "허용하기"));
      return st.roots;
    }
    function load() {
      const my = ++st.token;
      st.sel.clear(); st.anchor = -1;
      closeDlg();
      main.textContent = ""; main.scrollTop = 0;
      drawAddr(); drawNav();
      stat.textContent = "불러오는 중…";
      st.loading = (async () => {
        if (!st.roots) await roots();
        if (my !== st.token) return;
        drawAddr(); drawNav();
        if (st.path === FX_PC) return drawPc(my);
        let r;
        if (st.q) r = await call("fsSearch", st.searchBase, st.q, 500);
        else if (st.path === FX_RECENT) r = await call("fsRecent", 60);
        else r = await call("fsList", st.path);
        if (my !== st.token) return;
        if (!r || r.error) { st.items = []; main.append(h("div", { class: "fx-empty", text: (r && r.error) || "읽지 못했습니다" })); stat.textContent = ""; return; }
        st.items = r.items || [];
        st.where = st.q || st.path === FX_RECENT ? "loc" : "";
        st.denied = !!r.denied; st.cut = !!r.cut;
        drawItems();
      })().catch((e) => { stat.textContent = "오류: " + e; });
      return st.loading;
    }

    // ---- 내 컴퓨터 첫 화면: 폴더 · 장치와 드라이브 · 최근 파일 ----
    async function drawPc(my) {
      st.items = []; st.view = [];
      const sec = (t) => h("div", { class: "fx-sec" }, h("b", { text: t }));
      const fold = h("div", { class: "fx-tiles" });
      for (const pl of places()) {
        const b = h("button", { class: "fx-tile fx-place", onclick: () => go(pl.path), oncontextmenu: (e) => { e.preventDefault(); pathMenu(pl.path, e.clientX, e.clientY); } },
          h("span", { class: "fx-tico" }, fxArt(FX_FOLDER, "fx-ico"), tint(h("i", { class: "fx-badge" }, svg(PLACE_IC[pl.kind] || FXI.folder)), "--c", PLACE_COLOR[pl.kind])),
          h("span", { class: "fx-tl" }, h("b", { text: pl.name }), h("small", { text: "내장 저장공간" })));
        fold.append(b);
      }
      const drv = h("div", { class: "fx-tiles" });
      for (const d of drives()) {
        const used = d.total ? Math.min(1, (d.total - d.free) / d.total) : 0;
        drv.append(h("button", { class: "fx-tile fx-drive", onclick: () => go(d.path) },
          fxArt(d.removable ? FX_CARD : FX_DRIVE, "fx-ico"),
          h("span", { class: "fx-tl" }, h("b", { text: d.name }),
            tint(h("span", { class: "fx-meter" + (used > .9 ? " full" : "") }), "--u", Math.round(used * 100) + "%"),
            h("small", { text: d.total ? fxSize(d.free) + " 남음 / 전체 " + fxSize(d.total) : "크기를 알 수 없음" }))));
      }
      main.append(sec("폴더 (" + places().length + ")"), fold, sec("장치와 드라이브 (" + drives().length + ")"), drv);
      stat.textContent = "항목 " + (places().length + drives().length) + "개";
      const rb = h("div", { class: "fx-recent" });
      main.append(h("div", { class: "fx-sec" }, h("b", { text: "최근 파일" }), h("button", { class: "pill", onclick: () => go(FX_RECENT) }, "모두 보기")), rb);
      const r = await call("fsRecent", 12);
      if (my !== st.token) return;
      const items = (r && r.items) || [];
      if (!items.length) rb.append(h("div", { class: "fx-empty small", text: st.roots && st.roots.access && !st.roots.access.granted ? "접근을 허용하면 최근에 받은 파일이 여기 보입니다." : "최근 파일이 없습니다." }));
      st.items = items; st.where = "loc";
      st.view = items.slice();
      items.forEach((it, i) => rb.append(rowEl(it, i, true)));
      updateSel();
    }

    // ---- 목록 그리기 ----
    function sorted() {
      const list = st.items.filter((it) => P.hidden || !(it.n.startsWith(".") || it.h));
      const col = (a, b) => a.n.localeCompare(b.n, "ko", { numeric: true, sensitivity: "base" });
      const by = { name: col, date: (a, b) => (a.m - b.m) || col(a, b), size: (a, b) => ((a.s || 0) - (b.s || 0)) || col(a, b), type: (a, b) => fxType(a).localeCompare(fxType(b), "ko") || col(a, b) }[P.sort] || col;
      const dir = P.desc ? -1 : 1;
      if (st.path === FX_RECENT && !st.q && P.sort === "name") return list.sort((a, b) => b.m - a.m);
      return list.sort((a, b) => (a.d !== b.d ? (a.d ? -1 : 1) : dir * by(a, b)));
    }
    function locOf(p) { const parent = p.slice(0, p.lastIndexOf("/")); return crumbs(parent).slice(1).map((x) => x[1]).join(" › ") || parent; }
    function rowEl(it, i, compact) {
      const icons = P.view === "icons" && !compact;
      const el = h("div", { class: icons ? "fx-cell" : "fx-row", role: "option", "data-i": i, title: it.n },
        h("span", { class: "fx-chk" }, svg(FXI.check)),
        fxIcon(it, icons),
        h("span", { class: "fx-n", text: it.n }));
      if (!icons) {
        el.append(h("span", { class: "fx-m", text: fxDate(it.m) }));
        if (st.where === "loc") el.append(h("span", { class: "fx-t fx-loc", text: locOf(it.p) }));
        else el.append(h("span", { class: "fx-t", text: fxType(it) }));
        el.append(h("span", { class: "fx-s", text: it.d ? (it.c >= 0 ? it.c + "개 항목" : "") : fxSize(it.s) }));
      }
      bindRow(el, i);
      return el;
    }
    function drawItems() {
      main.textContent = "";
      st.view = sorted();
      const icons = P.view === "icons";
      if (!icons) {
        const hd = (k, t, cls) => h("button", { class: "fx-hc " + cls + (P.sort === k ? " on" + (P.desc ? " desc" : "") : ""), onclick: () => { if (P.sort === k) P.desc = !P.desc; else { P.sort = k; P.desc = k === "date" || k === "size"; } save(); drawItems(); } }, t);
        main.append(h("div", { class: "fx-head" }, h("span", { class: "fx-chk" }), h("span", { class: "fx-ico" }), hd("name", "이름", "fx-n"), hd("date", "수정한 날짜", "fx-m"),
          st.where === "loc" ? h("span", { class: "fx-hc fx-t", text: "위치" }) : hd("type", "유형", "fx-t"), hd("size", "크기", "fx-s")));
      }
      const box = h("div", { class: icons ? "fx-grid" : "fx-list", role: "listbox", "aria-multiselectable": "true" });
      st.view.forEach((it, i) => box.append(rowEl(it, i)));
      main.append(box);
      if (!st.view.length) main.append(h("div", { class: "fx-empty", text: st.q ? "검색 결과가 없습니다." : st.denied ? "이 폴더는 열어 볼 수 없습니다. 접근 허용이 필요할 수 있습니다." : "이 폴더는 비어 있습니다." }));
      updateSel();
    }

    // ---- 고르기 · 열기 ----
    function updateSel() {
      for (const el of main.querySelectorAll("[data-i]")) el.classList.toggle("sel", st.sel.has(+el.dataset.i));
      root.classList.toggle("picking", st.sel.size > 0 && st.ptr !== "mouse");
      const n = st.view.length, k = st.sel.size;
      if (st.path !== FX_PC || st.q) {
        const hiddenN = st.items.length - n;
        stat.textContent = "항목 " + n + "개" + (k ? " · " + k + "개 선택" + (selItems().every((x) => !x.d) ? " " + fxSize(selItems().reduce((s, x) => s + (x.s || 0), 0)) : "") : "") +
          (hiddenN > 0 && !P.hidden ? " · 숨긴 항목 " + hiddenN + "개" : "") + (st.cut ? " · 너무 많아 일부만 표시" : "");
      }
      drawCmd();
    }
    const selItems = () => [...st.sel].sort((a, b) => a - b).map((i) => st.view[i]).filter(Boolean);
    function pick(i, e) {
      if (e && e.shiftKey && st.anchor >= 0) {
        if (!(e.ctrlKey || e.metaKey)) st.sel.clear();
        const [a, b] = st.anchor < i ? [st.anchor, i] : [i, st.anchor];
        for (let k = a; k <= b; k++) st.sel.add(k);
      } else if (e && (e.ctrlKey || e.metaKey || e.toggle)) { if (st.sel.has(i)) st.sel.delete(i); else st.sel.add(i); st.anchor = i; }
      else { st.sel.clear(); st.sel.add(i); st.anchor = i; }
      updateSel();
    }
    async function openItem(it, choose) {
      if (!it) return;
      if (it.d) return go(it.p);
      const r = await call("fsOpen", it.p, !!choose);
      if (r && r.error) toast(r.error);
    }
    function bindRow(el, i) {
      let timer = 0, long = false, sx = 0, sy = 0;
      el.addEventListener("pointerdown", (e) => {
        st.ptr = e.pointerType || "mouse";
        if (e.button === 2) return;
        long = false; sx = e.clientX; sy = e.clientY;
        clearTimeout(timer);
        if (st.ptr !== "mouse") timer = setTimeout(() => { long = true; if (!st.sel.has(i)) pick(i, { toggle: st.sel.size > 0 }); itemMenu(sx, sy); }, 480);
      });
      el.addEventListener("pointermove", (e) => { if (Math.hypot(e.clientX - sx, e.clientY - sy) > 10) clearTimeout(timer); });
      const cancel = () => clearTimeout(timer);
      el.addEventListener("pointerup", cancel); el.addEventListener("pointercancel", cancel);
      el.addEventListener("click", (e) => {
        if (long) { long = false; return; }
        if (st.ptr === "mouse") return pick(i, e);
        if (st.sel.size) return pick(i, { toggle: true });   // 고르는 중이면 눌러서 더 고르기
        openItem(st.view[i]);                                  // 손가락: 한 번 누르면 열기
      });
      el.addEventListener("dblclick", () => { if (st.ptr === "mouse") openItem(st.view[i]); });
      el.addEventListener("contextmenu", (e) => { e.preventDefault(); clearTimeout(timer); if (long) return; long = st.ptr !== "mouse"; if (!st.sel.has(i)) pick(i); itemMenu(e.clientX, e.clientY); });
    }
    main.addEventListener("click", (e) => { if (e.target === main || e.target.classList.contains("fx-list") || e.target.classList.contains("fx-grid")) { st.sel.clear(); updateSel(); } });
    main.addEventListener("contextmenu", (e) => {
      if (e.target.closest("[data-i], .fx-tile")) return;
      e.preventDefault(); st.sel.clear(); updateSel(); bgMenu(e.clientX, e.clientY);
    });

    // ---- 명령 ----
    const canHere = () => real() && !st.denied;
    function doCopy(move) {
      const s = selItems(); if (!s.length) return;
      fxClip = { paths: s.map((x) => x.p), move };
      toast(s.length + "개 항목을 " + (move ? "잘라 냈습니다" : "복사했습니다") + ". 넣을 폴더에서 '붙여넣기'를 누르세요.");
      drawCmd();
    }
    async function doPaste() {
      if (!fxClip || !canHere()) return;
      stat.textContent = (fxClip.move ? "옮기는 중…" : "붙여 넣는 중…");
      const r = await call("fsPaste", fxClip.paths, st.path, fxClip.move);
      if (r && r.error) return toast(r.error);
      if (fxClip.move) fxClip = null;
      toast((r.ok || 0) + "개 항목을 " + (r.fail ? "넣었고 " + r.fail + "개는 못 했습니다" + (r.reason ? " (" + r.reason + ")" : "") : "넣었습니다"));
      load();
    }
    async function doNewDir() {
      if (!canHere()) return;
      const n = await ask({ title: "새 폴더", value: "새 폴더", ok: "만들기" });
      if (n == null) return;
      const r = await call("fsMkdir", st.path, n);
      if (r && r.error) return toast(r.error);
      await load();
      const i = st.view.findIndex((x) => x.p === r.path); if (i >= 0) pick(i);
    }
    async function doRename() {
      const s = selItems(); if (s.length !== 1) return;
      const it = s[0];
      const n = await ask({ title: "이름 바꾸기", value: it.n, ok: "바꾸기", stem: !it.d });
      if (n == null || n === it.n) return;
      const r = await call("fsRename", it.p, n);
      if (r && r.error) return toast(r.error);
      await load();
      const i = st.view.findIndex((x) => x.p === r.path); if (i >= 0) pick(i);
    }
    async function doDelete() {
      const s = selItems(); if (!s.length) return;
      const ok = await ask({ title: "삭제", text: (s.length === 1 ? "'" + s[0].n + "'" : s.length + "개 항목") + "을(를) 지울까요?\n휴지통 없이 바로 지워지며 되돌릴 수 없습니다.", ok: "삭제", danger: true });
      if (!ok) return;
      const r = await call("fsDelete", s.map((x) => x.p));
      if (r && r.error) return toast(r.error);
      toast((r.ok || 0) + "개 항목을 지웠습니다" + (r.fail ? " (" + r.fail + "개는 못 지움)" : ""));
      load();
    }
    async function doShare() {
      const s = selItems().filter((x) => !x.d); if (!s.length) return toast("공유할 파일을 골라 주세요 (폴더는 공유할 수 없습니다)");
      const r = await call("fsShare", s.map((x) => x.p));
      if (r && r.error) toast(r.error);
    }
    async function doProps(path) {
      const p = path || (selItems()[0] || {}).p || (real() ? st.path : null);
      if (!p) return;
      showDlg(h("b", { class: "fx-dt", text: "속성" }), h("div", { class: "fx-props", text: "계산하는 중…" }));
      const r = await call("fsProps", p);
      const box = dlg.querySelector(".fx-props");
      if (!box) return;
      if (!r || r.error) { box.textContent = (r && r.error) || "읽지 못했습니다"; return; }
      box.textContent = "";
      const line = (k, v) => box.append(h("span", { text: k }), h("b", { text: v }));
      line("이름", r.name || nameOf(r.path)); line("종류", r.dir ? "파일 폴더" : fxType({ n: r.name, d: false }) + (r.mime && r.mime !== "*/*" ? " (" + r.mime + ")" : ""));
      line("위치", r.path.slice(0, r.path.lastIndexOf("/")) || "/");
      line("크기", fxSize(r.size) + (r.size >= 1024 ? " (" + r.size.toLocaleString() + "바이트)" : "") + (r.cut ? " 이상" : ""));
      if (r.dir) line("내용", "파일 " + r.files.toLocaleString() + "개, 폴더 " + r.folders.toLocaleString() + "개");
      line("수정한 날짜", fxDate(r.m)); line("쓰기", r.canWrite ? "가능" : "읽기 전용");
      dlg.querySelector(".fx-dbtns").append(h("button", { class: "btn", onclick: () => { navigator.clipboard && navigator.clipboard.writeText(r.path).then(() => toast("경로를 복사했습니다")).catch(() => {}); } }, "경로 복사"));
    }
    function selectAll() { st.view.forEach((_, i) => st.sel.add(i)); updateSel(); }

    function drawCmd() {
      cmd.textContent = "";
      const s = selItems(), one = s.length === 1, any = s.length > 0, here = canHere();
      const b = (ic, label, fn, on, cls) => { const x = h("button", { class: "fx-cb" + (cls ? " " + cls : ""), title: label, "aria-label": label, onclick: fn }, svg(ic), h("span", { text: label })); x.disabled = !on; return x; };
      cmd.append(
        b(FXI.newdir, "새 폴더", doNewDir, here, "lbl"),
        h("span", { class: "fx-vs" }),
        b(FXI.cut, "잘라내기", () => doCopy(true), any && !st.denied), b(FXI.copy, "복사", () => doCopy(false), any),
        b(FXI.paste, "붙여넣기", doPaste, here && !!fxClip), b(IC.pencil, "이름 바꾸기", doRename, one),
        b(FXI.share, "공유", doShare, any && s.some((x) => !x.d)), b(IC.trash, "삭제", doDelete, any),
        h("span", { class: "fx-vs" }),
        b(FXI.sort, "정렬", (e) => sortMenu(e), true, "lbl"), b(P.view === "icons" ? FXI.grid : FXI.list, "보기", (e) => viewMenu(e), true, "lbl"),
        h("span", { class: "fx-gap" }),
        b(FXI.more, "더 보기", (e) => moreMenu(e), true));
    }
    const at = (e) => { const r = e.currentTarget.getBoundingClientRect(); return [r.left, r.bottom + 4]; };
    const ctxOpen = (title) => { const c = $("ctx"); c.textContent = ""; if (title) c.append(h("div", { class: "ctx-title", text: title })); return c; };
    const mark = (on) => (on ? FXI.check : null);
    function sortMenu(e) {
      const [x, y] = at(e), c = ctxOpen();
      const opt = (k, t) => c.append(menuItem(t, mark(P.sort === k), () => { P.sort = k; save(); drawItems(); }));
      opt("name", "이름"); opt("date", "수정한 날짜"); opt("type", "유형"); opt("size", "크기");
      c.append(h("hr"), menuItem("오름차순", mark(!P.desc), () => { P.desc = false; save(); drawItems(); }), menuItem("내림차순", mark(P.desc), () => { P.desc = true; save(); drawItems(); }));
      placeMenu(x, y);
    }
    function viewMenu(e) {
      const [x, y] = at(e), c = ctxOpen();
      c.append(menuItem("큰 아이콘", P.view === "icons" ? FXI.check : FXI.grid, () => { P.view = "icons"; save(); if (st.path !== FX_PC || st.q) drawItems(); drawCmd(); }),
        menuItem("자세히", P.view !== "icons" ? FXI.check : FXI.list, () => { P.view = "details"; save(); if (st.path !== FX_PC || st.q) drawItems(); drawCmd(); }),
        h("hr"), menuItem("숨긴 항목 보이기", mark(P.hidden), () => { P.hidden = !P.hidden; save(); if (st.path !== FX_PC || st.q) drawItems(); }));
      placeMenu(x, y);
    }
    function moreMenu(e) {
      const [x, y] = at(e), c = ctxOpen();
      c.append(menuItem("모두 선택", FXI.check, selectAll), menuItem("선택 해제", IC.close, () => { st.sel.clear(); updateSel(); }));
      if (st.sel.size || real()) c.append(menuItem("속성", IC.info, () => doProps()));
      if (fxClip) c.append(h("hr"), menuItem("잘라내기·복사 취소 (" + fxClip.paths.length + "개)", IC.close, () => { fxClip = null; drawCmd(); }));
      const acc = st.roots && st.roots.access;
      if (acc && !acc.granted) c.append(h("hr"), menuItem("파일 접근 허용하기", IC.info, () => call("fsAsk")));
      placeMenu(Math.max(6, x - 160), y);
    }
    function itemMenu(x, y) {
      const s = selItems(); if (!s.length) return;
      const c = ctxOpen(s.length === 1 ? s[0].n : s.length + "개 항목");
      const one = s.length === 1, it = s[0];
      if (one) c.append(menuItem("열기", IC.open, () => openItem(it)));
      if (one && !it.d) c.append(menuItem("연결 프로그램…", IC.win, () => openItem(it, true)));
      if (one && st.where === "loc") c.append(menuItem("파일 위치 열기", FXI.folder, async () => { await go(it.p.slice(0, it.p.lastIndexOf("/"))); const i = st.view.findIndex((v) => v.p === it.p); if (i >= 0) pick(i); }));
      c.append(h("hr"), menuItem("잘라내기", FXI.cut, () => doCopy(true)), menuItem("복사", FXI.copy, () => doCopy(false)));
      if (one) c.append(menuItem("이름 바꾸기", IC.pencil, doRename));
      if (s.some((x) => !x.d)) c.append(menuItem("공유", FXI.share, doShare));
      c.append(menuItem("삭제", IC.trash, doDelete, "danger"), h("hr"), menuItem("속성", IC.info, () => doProps(it.p)));
      placeMenu(x, y);
    }
    function bgMenu(x, y) {
      const c = ctxOpen();
      if (canHere()) c.append(menuItem("새 폴더", FXI.newdir, doNewDir));
      if (canHere() && fxClip) c.append(menuItem("붙여넣기 (" + fxClip.paths.length + "개)", FXI.paste, doPaste));
      c.append(menuItem("새로 고침", IC.refresh, () => load()));
      if (st.path !== FX_PC || st.q) c.append(menuItem("모두 선택", FXI.check, selectAll));
      if (real()) c.append(h("hr"), menuItem("속성", IC.info, () => doProps(st.path)));
      placeMenu(x, y);
    }
    function pathMenu(p, x, y) {
      const c = ctxOpen(nameOf(p));
      c.append(menuItem("열기", IC.open, () => go(p)), menuItem("속성", IC.info, () => doProps(p)));
      placeMenu(x, y);
    }

    // ---- 창 안의 묻는 상자 (이름 넣기 · 지우기 확인) ----
    let dlgDone = null;
    function closeDlg(v) { if (!dlg.hidden) { dlg.hidden = true; dlg.textContent = ""; } const d = dlgDone; dlgDone = null; if (d) d(v === undefined ? null : v); }
    function showDlg(...kids) {
      closeDlg();
      const btns = h("div", { class: "fx-dbtns" }, h("button", { class: "btn", onclick: () => closeDlg(null) }, "닫기"));
      dlg.append(h("div", { class: "fx-dcard", role: "dialog" }, ...kids, btns));
      dlg.hidden = false;
      return btns;
    }
    function ask(o) {
      return new Promise((resolve) => {
        const inp = o.value != null ? h("input", { class: "fx-din", value: o.value, spellcheck: "false", autocapitalize: "off" }) : null;
        const kids = [h("b", { class: "fx-dt", text: o.title })];
        if (o.text) kids.push(h("p", { text: o.text }));
        if (inp) kids.push(inp);
        const btns = showDlg(...kids);
        btns.textContent = "";
        const submit = () => { const v = inp ? inp.value.trim() : true; if (inp && !v) return; closeDlg(v); };
        btns.append(h("button", { class: "btn " + (o.danger ? "danger" : "primary"), onclick: submit }, o.ok || "확인"), h("button", { class: "btn", onclick: () => closeDlg(null) }, "취소"));
        dlgDone = resolve;
        if (inp) {
          inp.addEventListener("keydown", (e) => { e.stopPropagation(); if (e.key === "Enter") submit(); if (e.key === "Escape") closeDlg(null); });
          setTimeout(() => { inp.focus(); const dot = o.stem ? inp.value.lastIndexOf(".") : -1; inp.setSelectionRange(0, dot > 0 ? dot : inp.value.length); }, 30);
        } else setTimeout(() => btns.firstChild.focus(), 30);
      });
    }
    dlg.addEventListener("pointerdown", (e) => { if (e.target === dlg) closeDlg(null); });

    // ---- 찾기 ----
    let sTimer = 0;
    function doSearch(q) {
      q = (q || "").trim();
      if (!q) { if (st.q) { st.q = ""; load(); } return st.loading; }
      if (!st.q) st.searchBase = real() ? st.path : home();
      st.q = q;
      return load();
    }
    search.addEventListener("input", () => { clearTimeout(sTimer); sTimer = setTimeout(() => doSearch(search.value), 450); });
    search.addEventListener("keydown", (e) => { e.stopPropagation(); if (e.key === "Enter") { clearTimeout(sTimer); doSearch(search.value); } if (e.key === "Escape") { search.value = ""; doSearch(""); } });

    // ---- 자판 · 뒤로 가기 · 다시 띄움 ----
    w.onkey = (e) => {
      const t = e.target;
      if (t && (t.tagName === "INPUT" || t.tagName === "TEXTAREA")) return false;
      if (!dlg.hidden) { if (e.key === "Escape") { closeDlg(null); return true; } return false; }
      const k = e.key, ctrl = e.ctrlKey;
      if (e.altKey && k === "ArrowLeft") goBack();
      else if (e.altKey && k === "ArrowRight") goFwd();
      else if ((e.altKey && k === "ArrowUp") || k === "Backspace") goUp();
      else if (k === "F5") load();
      else if (k === "F2") doRename();
      else if (k === "Delete") doDelete();
      else if (ctrl && k.toLowerCase() === "a") selectAll();
      else if (ctrl && k.toLowerCase() === "c") doCopy(false);
      else if (ctrl && k.toLowerCase() === "x") doCopy(true);
      else if (ctrl && k.toLowerCase() === "v") doPaste();
      else if (ctrl && k.toLowerCase() === "f") { search.focus(); search.select(); }
      else if (ctrl && e.shiftKey && k.toLowerCase() === "n") doNewDir();
      else if (k === "Enter") { const s = selItems(); if (s.length === 1) openItem(s[0]); else return false; }
      else if (k === "ArrowDown" || k === "ArrowUp" || k === "ArrowRight" || k === "ArrowLeft") {
        if (!st.view.length) return false;
        const cols = P.view === "icons" ? Math.max(1, Math.floor((main.clientWidth - 16) / 104)) : 1;
        const step = k === "ArrowDown" ? cols : k === "ArrowUp" ? -cols : P.view === "icons" ? (k === "ArrowRight" ? 1 : -1) : 0;
        if (!step) return false;
        const i = Math.max(0, Math.min(st.view.length - 1, (st.anchor < 0 ? -step : st.anchor) + step));
        pick(i, { shiftKey: e.shiftKey });
        const el = main.querySelector('[data-i="' + i + '"]'); if (el) el.scrollIntoView({ block: "nearest" });
      } else if (k === "Escape" && st.sel.size) { st.sel.clear(); updateSel(); }
      else return false;
      e.preventDefault();
      return true;
    };
    w.onback = () => {
      if (!dlg.hidden) { closeDlg(null); return true; }
      if (st.sel.size) { st.sel.clear(); updateSel(); return true; }
      if (st.q || st.back.length) { goBack(); return true; }
      return false;
    };
    w.onresume = async () => {
      const was = st.roots && st.roots.access && st.roots.access.granted;
      await roots();
      const now = st.roots && st.roots.access && st.roots.access.granted;
      if (was !== now) { if (now) toast("파일 접근을 허용했습니다"); load(); }
      else drawNav();
    };
    body._fx = { go, search: doSearch, st, ready: () => st.loading, up: goUp, back: goBack };
    go(FX_PC, true);
  }

  // ---------- 내부 앱 ----------
  function openBuiltin(key) {
    if (key === "in:site") { // 창이 아니라 브라우저로 덜누름 앱센터(deolnureum.com/apps/)를 엶
      call("openSite").then((ok) => { if (ok !== true) toast("브라우저를 열 수 없어요. 인터넷 앱(브라우저)이 있는지 확인해 주세요."); });
      return null;
    }
    if (key === "in:notes") return openWindow(key, { w: 420, h: 360 }, (body) => {
      const t = h("textarea", { class: "notes", placeholder: "여기에 적으면 저절로 저장됩니다.", spellcheck: "false" });
      t.value = S.notes || "";
      t.addEventListener("input", () => { S.notes = t.value; save(); });
      body.append(t);
    });
    if (key === "in:files") return openWindow(key, { w: 880, h: 580 }, buildFiles);
    if (key === "in:calc") return openWindow(key, { w: 300, h: 420 }, buildCalc);
    if (key === "in:cal") return openWindow(key, { w: 340, h: 380 }, buildCal);
    if (key === "in:settings") return openWindow(key, { w: 460, h: 520 }, buildSettings);
    if (key === "in:arrange") { const w = openWindow(key, { w: 560, h: 660 }, buildArrange); if (w) w.el.classList.add("win-arrange"); return w; }
    if (key === "in:wlog") return openWindow(key, { w: 560, h: 420 }, (body) => {
      let L = [];
      try { L = JSON.parse(localStorage.getItem("desk_wlog") || "[]"); } catch (_) {}
      const t = h("textarea", { class: "notes mono", readonly: "", spellcheck: "false" });
      const place = "시각 | 일 | 위젯 넓이 | 화면(CSS)@비율 | 위젯 번호:x,y 너비x높이\n" + (L.length ? L.slice().reverse().map((r) => r.join(" | ")).join("\n") : "(기록 없음)");
      t.value = place;
      body.append(t);
      /* 위젯 진단: 아이콘이 안 보이는 위젯이 있으면 이 창을 찍어 보내 달라고 안내 */
      call("widgetDiag").then((list) => {
        if (!Array.isArray(list) || !list.length) return;
        const lines = list.map((d) => "[" + d.id + "] " + d.label + " (" + d.app + ") " + d.size + (d.night ? " 밤" : " 낮")
          + " · 그림 " + d.images + "개 (빈 칸 " + d.empty + ", 투명 " + d.clear + ", 숨김 " + d.hidden + ") · 글자 " + d.texts + "개"
          + (d.tints ? " · 색 " + d.tints.trim() : "") + (d.sample ? " · \"" + d.sample + "\"" : ""));
        t.value = "위젯 진단 (아이콘이 안 보이면 이 화면을 찍어 의견 보내기로 보내 주세요)\n" + lines.join("\n") + "\n\n" + place;
      }).catch(() => {});
    });
  }

  function buildCalc(body) {
    let cur = "0", acc = null, op = null, fresh = true, trail = "";
    const out = h("b", { text: "0" }), hist = h("small");
    const fmt = (n) => {
      if (!isFinite(n)) return "계산할 수 없음";
      const r = Math.round(n * 1e10) / 1e10;
      return String(Math.abs(r) >= 1e15 ? r.toExponential(8) : r);
    };
    const pretty = (t) => {
      if (!/^-?\d+(\.\d*)?$/.test(t)) return t;
      const parts = t.split(".");
      return parts[0].replace(/\B(?=(\d{3})+(?!\d))/g, ",") + (parts.length > 1 ? "." + parts[1] : "");
    };
    const show = () => { out.textContent = pretty(cur); hist.textContent = trail; };
    const calc = (a, b, o) => (o === "+" ? a + b : o === "−" ? a - b : o === "×" ? a * b : b === 0 ? NaN : a / b);
    const press = (k) => {
      if (cur === "계산할 수 없음") { cur = "0"; acc = null; op = null; trail = ""; fresh = true; }
      if (/^\d$/.test(k)) { cur = fresh || cur === "0" ? k : cur.length < 15 ? cur + k : cur; fresh = false; }
      else if (k === ".") { if (fresh) { cur = "0."; fresh = false; } else if (!cur.includes(".")) cur += "."; }
      else if (k === "C") { cur = "0"; acc = null; op = null; trail = ""; fresh = true; }
      else if (k === "⌫") { if (!fresh) cur = cur.length > 1 ? cur.slice(0, -1) : "0"; if (cur === "-") cur = "0"; }
      else if (k === "±") { if (cur !== "0") cur = cur.startsWith("-") ? cur.slice(1) : "-" + cur; }
      else if (k === "%") { cur = fmt(parseFloat(cur) / 100); fresh = true; }
      else if (k === "=") {
        if (op != null && acc != null) { const b = parseFloat(cur); trail = fmt(acc) + " " + op + " " + fmt(b) + " ="; cur = fmt(calc(acc, b, op)); acc = null; op = null; fresh = true; }
      } else { // 연산자
        const v = parseFloat(cur);
        if (op != null && acc != null && !fresh) acc = calc(acc, v, op); else if (acc == null || !fresh) acc = v;
        if (!isFinite(acc)) { cur = "계산할 수 없음"; acc = null; op = null; trail = ""; fresh = true; return show(); }
        op = k; trail = fmt(acc) + " " + op; cur = fmt(acc); fresh = true;
      }
      show();
    };
    const keys = ["C", "⌫", "%", "÷", "7", "8", "9", "×", "4", "5", "6", "−", "1", "2", "3", "+", "±", "0", ".", "="];
    const pad = h("div", { class: "calc-keys" }, keys.map((k) => h("button", { class: "÷×−+".includes(k) ? "op" : k === "=" ? "eq" : null, "data-k": k, onclick: () => press(k) }, k)));
    body.append(h("div", { class: "calc" }, h("div", { class: "calc-out" }, hist, out), pad));
    body._press = press; body._value = () => cur;
  }

  function buildCal(body) {
    const today = new Date();
    let y = today.getFullYear(), m = today.getMonth();
    const title = h("b"), grid = h("div", { class: "cal-grid" });
    const draw = () => {
      title.textContent = y + "년 " + (m + 1) + "월";
      grid.textContent = "";
      "일월화수목금토".split("").forEach((d, i) => grid.append(h("span", { class: "dow" + (i === 0 ? " sun" : ""), text: d })));
      const first = new Date(y, m, 1).getDay(), days = new Date(y, m + 1, 0).getDate(), prevDays = new Date(y, m, 0).getDate();
      for (let i = 0; i < 42; i++) {
        const d = i - first + 1;
        const out = d < 1 || d > days;
        const label = d < 1 ? prevDays + d : d > days ? d - days : d;
        const isToday = !out && y === today.getFullYear() && m === today.getMonth() && d === today.getDate();
        grid.append(h("span", { class: (out ? "out" : "") + (i % 7 === 0 && !out ? " sun" : "") + (isToday ? " today" : ""), text: label }));
      }
    };
    const move = (n) => { m += n; if (m < 0) { m = 11; y--; } if (m > 11) { m = 0; y++; } draw(); };
    body.append(h("div", { class: "cal" },
      h("div", { class: "cal-head" }, h("button", { "aria-label": "이전 달", onclick: () => move(-1) }, "‹"), title, h("button", { "aria-label": "다음 달", onclick: () => move(1) }, "›")),
      grid,
      h("button", { class: "btn", onclick: () => { y = today.getFullYear(); m = today.getMonth(); draw(); } }, "오늘")));
    draw();
  }

  const customUrl = () => 'url("/wallpaper/current.jpg?v=' + (status.wallpaper || 0) + '")';
  function applyLook() {
    const custom = S.wallpaper === "custom" && status.wallpaper > 0;
    const wp = custom ? "wp-custom" : "wp-" + (S.wallpaper === "custom" ? 0 : S.wallpaper | 0);
    document.body.className = wp + (S.theme === "light" ? " light" : "") + (S.accent && S.accent !== "blue" ? " acc-" + S.accent : "");
    $("me-name").textContent = S.userName || "사용자";
    document.documentElement.classList.toggle("tb-left", S.tbAlign === "left");
    document.documentElement.classList.toggle("tb-float", S.tbStyle === "float");
    // 작업 표시줄 모양이 바뀌면 바탕화면 넓이가 달라지므로 창·위젯 자리를 다시 맞춤
    for (const w of wins) applyRect(w);
    layoutWidgets(); renderWidgetShells(); syncNative();
    if (A) call("look", wp, custom ? customUrl() : "");   // 앱 안: 맨 아래 배경 층에 걸기
    else document.body.style.backgroundImage = custom ? customUrl() : "";
  }
  const pickWallpaper = () => { closePanels(); call("pickWallpaper"); };
  function buildSettings(body) {
    const draw = () => {
      body.textContent = "";
      const seg = (cur, options, set) => h("div", { class: "seg" }, options.map(([v, label]) => h("button", { class: cur === v ? "on" : null, onclick: () => { set(v); save(); applyLook(); draw(); } }, label)));
      const sw = h("div", { class: "swatches" }, [0, 1, 2, 3, 4].map((i) => h("button", { class: "wp-" + i + (S.wallpaper === i ? " on" : ""), "aria-label": "배경 " + (i + 1), onclick: () => { S.wallpaper = i; save(); applyLook(); draw(); } })));
      if (status.wallpaper > 0) {
        const mine = h("button", { class: "photo" + (S.wallpaper === "custom" ? " on" : ""), "aria-label": "내 사진 배경", onclick: () => { S.wallpaper = "custom"; save(); applyLook(); draw(); } });
        mine.style.backgroundImage = customUrl();
        sw.append(mine);
      }
      body.append(h("div", { class: "set" },
        h("h4", { text: "앱을 누르면" }),
        seg(S.openMode, [["window", "창으로 열기"], ["full", "전체 화면으로 열기"]], (v) => { S.openMode = v; }),
        h("p", { text: "앱을 길게 누르면(마우스는 오른쪽 누름) 창·화면 나눠 열기·전체 화면을 고를 수 있습니다. 화면 나누기는 이 화면 안에서 다른 앱을 나눠 띄우며, 화면이 넓을수록 많이 나눕니다 (좁은 화면 1~2개, 펼친 화면·DeX 최대 4개). 덜누름 데스크 자체는 화면 나누기에 넣지 않습니다." }),
        status.freeform ? null : h("div", { class: "note" },
          "이 기기는 '자유 창'을 지원한다고 알려 오지 않았습니다. 창으로 열어도 전체 화면으로 뜨면, 개발자 옵션에서 '자유 형식 창 사용'(freeform windows)을 켠 뒤 기기를 다시 시작해 보세요. ",
          h("button", { class: "btn", onclick: () => call("openSettings", "developer") }, "개발자 옵션 열기")),
        h("h4", { text: "배경" }), sw,
        h("div", null,
          h("button", { class: "btn primary", onclick: pickWallpaper }, status.wallpaper > 0 ? "다른 사진으로 바꾸기" : "내 사진으로 배경 바꾸기"),
          status.wallpaper > 0 ? h("button", { class: "btn", onclick: async () => { await call("clearWallpaper"); if (S.wallpaper === "custom") S.wallpaper = 0; save(); await refreshStatus(); applyLook(); draw(); } }, "내 사진 지우기") : null),
        h("p", { text: "고른 사진은 이 기기 안에만 복사해 두며, 화면에 꽉 차게 맞춥니다." }),
        h("h4", { text: "위젯" }),
        h("div", null,
          h("button", { class: "btn primary", onclick: openWidgetPicker }, "위젯 추가"),
          S.widgets.length ? h("button", { class: "btn", onclick: () => enterWidgetEdit() }, "위젯 옮기기·크기 바꾸기") : null),
        h("p", { text: "다른 앱의 위젯(시계·날씨·일정 등)을 바탕화면에 올립니다. 올린 위젯을 길게 누르면(마우스는 오른쪽 누름) 옮기거나 크기를 바꾸고 지울 수 있습니다." }),
        h("h4", { text: "색" }),
        seg(S.theme, [["dark", "어둡게"], ["light", "밝게"]], (v) => { S.theme = v; }),
        h("h4", { text: "강조색" }),
        seg(S.accent || "blue", [["blue", "파랑"], ["purple", "보라"], ["green", "초록"], ["orange", "주황"], ["pink", "분홍"]], (v) => { S.accent = v; }),
        h("h4", { text: "시작 메뉴에 보일 이름" }),
        (() => { const i = h("input", { class: "field", type: "text", maxlength: "20", value: S.userName || "사용자", "aria-label": "이름" }); i.addEventListener("change", () => { S.userName = i.value.trim() || "사용자"; save(); applyLook(); }); return i; })(),
        h("h4", { text: "작업 표시줄" }),
        seg(S.tbAlign, [["center", "아이콘 가운데"], ["left", "아이콘 왼쪽"]], (v) => { S.tbAlign = v; }),
        seg(S.tbStyle, [["dock", "화면 아래에 붙임"], ["float", "떠 있는 둥근 모양"]], (v) => { S.tbStyle = v; }),
        h("h4", { text: "홈 앱" }),
        h("p", { text: status.isDefault ? "덜누름 데스크가 기본 홈 앱입니다. 홈 버튼을 누르면 이 화면으로 옵니다." : "기본 홈 앱으로 정하면 홈 버튼을 누를 때 이 화면이 나옵니다. 언제든 기기 설정에서 원래 홈으로 되돌릴 수 있습니다." }),
        h("div", null,
          status.isDefault ? null : h("button", { class: "btn primary", onclick: () => call("makeDefault") }, "기본 홈 앱으로 정하기"),
          status.isDefault ? h("p", { text: "삼성 DeX는 기본 홈 앱을 DeX 안에서 열지 않아요. DeX에서도 쓰려면 기기 설정에서 다른 홈 앱을 고르세요(덜누름 데스크는 다음에 열 때 홈 등록을 스스로 꺼요)." }) : null,
          h("button", { class: "btn", onclick: () => call("openSettings", "home") }, "홈 앱 설정 열기")),
        h("h4", { text: "정보" }),
        h("p", { text: "덜누름 데스크 " + (status.version || "") + " · 인터넷 권한 없이 기기 안에서만 동작합니다." }),
        S.widgets.length ? h("div", null, h("button", { class: "btn", onclick: () => openBuiltin("in:wlog") }, "위젯 자리 기록 보기")) : null,
        S.widgets.length ? h("p", { text: "위젯이 엉뚱한 자리로 가면, 그 직후 이 기록을 찍어 보내 주세요. 화면 크기와 위젯 자리가 바뀐 때가 적혀 있습니다." }) : null));
    };
    draw();
    body._redraw = draw;
  }


  // ---------- 위젯 ----------
  // 실제 위젯(안드로이드 뷰)은 이 화면 아래 층에 놓입니다. 여기서는 자리(x·y·크기)를 정해 앱에 알려 주고,
  // 위젯을 덮는 것(창·아이콘·메뉴)도 알려 줘서 드러난 곳을 누를 때만 위젯이 받게 합니다.
  let wEdit = false, wSel = null, wDragging = false;
  let lastSync = "", syncQueued = false;
  const wMissing = new Set();
  const wArea = () => { const r = $("wlayer").getBoundingClientRect(); return { w: r.width, h: r.height }; };
  const snap = (v) => Math.round(v / 8) * 8;

  // 위젯 자리는 "화면 크기별로" 따로 기억합니다 (d.pos[화면 크기 구분] = 사용자가 놓은 자리).
  // 화면이 잠깐 작아지거나(키보드, 켜지는 도중) 다른 화면(접은 화면·펼친 화면·DeX)에서 열려도
  // 저장해 둔 자리는 건드리지 않고, 보여 줄 때만 그 화면에 맞춰 계산합니다. 원래 화면으로 돌아오면 원래 자리 그대로입니다.
  const classKey = (a) => Math.round(a.w / 80) + "x" + Math.round(a.h / 80);
  // 너무 작은 화면(창을 내리는 중, 켜지는 도중)에서는 자리를 새로 계산하지 않고 그대로 둡니다
  const tooSmall = (a) => a.w < 160 || a.h < 120;
  function clampRect(r, a) {
    const w = Math.max(56, Math.min(r.w, a.w - 8)), ht = Math.max(40, Math.min(r.h, a.h - 8));
    return { x: Math.max(4, Math.min(r.x, a.w - w - 4)), y: Math.max(4, Math.min(r.y, a.h - ht - 4)), w, h: ht };
  }
  /** 저장해 둔 자리 p(그때 화면 aw×ah)를 지금 화면 a에 맞춤.
   *  가까운 가장자리에서의 거리를 지킵니다 — 오른쪽 위에 놓은 위젯은 화면 너비가 달라져도 오른쪽 위에 남습니다. */
  function fitFrom(p, a) {
    if (p.aw === Math.round(a.w) && p.ah === Math.round(a.h)) return clampRect(p, a);
    const right = p.x + p.w / 2 > p.aw / 2, bottom = p.y + p.h / 2 > p.ah / 2;
    if (Math.abs(p.aw - a.w) <= p.aw * 0.12 && Math.abs(p.ah - a.h) <= p.ah * 0.12) {
      const x = right ? a.w - (p.aw - p.x - p.w) - p.w : p.x;
      const y = bottom ? a.h - (p.ah - p.y - p.h) - p.h : p.y;
      return clampRect({ x, y, w: p.w, h: p.h }, a);
    }
    // 크기가 많이 다른 화면(접은 화면 등): 크기는 유지하고, 가장자리에서 떨어진 비율로 자리를 옮김
    const c = clampRect({ x: 0, y: 0, w: p.w, h: p.h }, a);
    const fx = right ? 1 - Math.min(1, (p.aw - p.x - p.w) / Math.max(1, p.aw - p.w)) : Math.min(1, p.x / Math.max(1, p.aw - p.w));
    const fy = bottom ? 1 - Math.min(1, (p.ah - p.y - p.h) / Math.max(1, p.ah - p.h)) : Math.min(1, p.y / Math.max(1, p.ah - p.h));
    return clampRect({ x: Math.round((a.w - c.w) * fx), y: Math.round((a.h - c.h) * fy), w: c.w, h: c.h }, a);
  }
  function rectFor(d, a) {
    const pos = d.pos || {};
    // 이 화면 크기에서 놓은 자리, 없으면 가장 비슷한 화면에서 놓은 자리를 바탕으로
    let best = pos[classKey(a)] || null, score = best ? Math.abs(best.aw - a.w) + Math.abs(best.ah - a.h) : Infinity;
    for (const k in pos) {
      const sc = Math.abs(pos[k].aw - a.w) + Math.abs(pos[k].ah - a.h);
      if (sc < score) { score = sc; best = pos[k]; }
    }
    if (!best) return clampRect({ x: d.x || 16, y: d.y || 16, w: d.w || 160, h: d.h || 80 }, a);
    return fitFrom(best, a);
  }
  /** 지금 화면에 맞춰 보여 줄 자리를 계산 (저장된 자리는 바꾸지 않음) */
  function layoutWidgets(area, why) {
    const a = area || wArea();
    if (tooSmall(a)) { if (!area && S.widgets.length) wlog("skip-small " + (why || ""), a); return; }
    const before = S.widgets.map((d) => [d.x, d.y, d.w, d.h].join()).join("|");
    for (const d of S.widgets) {
      if (!d.pos || !Object.keys(d.pos).length) { // 예전 버전에서 올린 위젯: 지금 자리를 이 화면의 자리로
        d.pos = {};
        if (!area) d.pos[classKey(a)] = { x: d.x || 16, y: d.y || 16, w: d.w || 160, h: d.h || 80, aw: Math.round(a.w), ah: Math.round(a.h), t: Date.now() };
      }
      Object.assign(d, rectFor(d, a));
    }
    if (!area && S.widgets.length && before !== S.widgets.map((d) => [d.x, d.y, d.w, d.h].join()).join("|")) wlog("layout " + (why || ""), a);
  }
  /** 사용자가 놓은 자리를 지금 화면 크기의 자리로 기억 (옮긴 위젯 하나만) */
  function commitWidget(d) {
    const a = wArea();
    if (tooSmall(a) || !d) return;
    const k = classKey(a), t = Date.now();
    d.pos = d.pos || {};
    d.pos[k] = { x: d.x, y: d.y, w: d.w, h: d.h, aw: Math.round(a.w), ah: Math.round(a.h), t };
    const keys = Object.keys(d.pos);
    if (keys.length > 6) { keys.sort((p, q) => (d.pos[p].t || 0) - (d.pos[q].t || 0)); for (const old of keys.slice(0, keys.length - 6)) delete d.pos[old]; }
    save();
    wlog("commit " + d.id, a);
  }
  // 위젯 자리 기록 (문제가 생기면 설정 > 정보에서 볼 수 있음). 최근 80건만 이 기기에 둡니다.
  function wlog(ev, a) {
    try {
      const L = JSON.parse(localStorage.getItem("desk_wlog") || "[]");
      const t = new Date();
      L.push([String(t.getHours()).padStart(2, "0") + ":" + String(t.getMinutes()).padStart(2, "0") + ":" + String(t.getSeconds()).padStart(2, "0"), ev,
        a ? Math.round(a.w) + "x" + Math.round(a.h) : "", innerWidth + "x" + innerHeight + "@" + devicePixelRatio,
        S.widgets.map((d) => d.id + ":" + Math.round(d.x) + "," + Math.round(d.y) + " " + Math.round(d.w) + "x" + Math.round(d.h)).join(" ")]);
      localStorage.setItem("desk_wlog", JSON.stringify(L.slice(-80)));
    } catch (_) {}
  }
  // 화면 크기가 바뀐 직후에는 크기 값이 늦게 따라오는 기기가 있어, 조금 뒤에 한 번 더 맞춥니다
  let relayoutTimers = [];
  function relayout(why) {
    const run = (w) => { for (const x of wins) applyRect(x); layoutWidgets(null, w); renderWidgetShells(); lastSync = ""; syncNative(); };
    run(why);
    for (const t of relayoutTimers) clearTimeout(t);
    relayoutTimers = [250, 900].map((ms) => setTimeout(() => run(why + "+" + ms), ms));
  }
  let staleTries = 0;
  function syncNative() {
    if (!A || syncQueued) return;
    syncQueued = true;
    requestAnimationFrame(async () => {
      syncQueued = false;
      const layout = S.widgets.map((d) => ({ id: d.id, x: d.x, y: d.y, w: d.w, h: d.h }));
      const blockers = [];
      const add = (el) => {
        if (!el || el.hidden) return;
        const r = el.getBoundingClientRect();
        if (r.width > 0 && r.height > 0) blockers.push([Math.floor(r.left), Math.floor(r.top), Math.ceil(r.right), Math.ceil(r.bottom)]);
      };
      if (layout.length) { document.querySelectorAll(".win, .dicon").forEach(add); add($("taskbar")); add($("toast")); }
      const blockAll = wEdit || !$("start").hidden || !$("quick").hidden || !$("ctx").hidden || !$("wpick").hidden || !$("calfly").hidden || !$("snapfly").hidden || !$("taskview").hidden || !$("assist").hidden;
      const key = JSON.stringify([layout, blockers, innerWidth, innerHeight, devicePixelRatio, blockAll, wDragging]);
      if (key === lastSync) return;
      lastSync = key;
      const r = await call("widgetSync", layout, blockers, innerWidth, blockAll, wDragging, devicePixelRatio, innerHeight);
      if (r && r.stale) {
        // 앱 쪽 화면 크기와 이 화면이 아는 크기가 아직 다름(크기가 바뀌는 중) → 잠시 뒤 다시 계산해서 알려 줌
        wlog("stale view=" + r.view + " " + r.stale);
        if (staleTries++ < 12) setTimeout(() => { layoutWidgets(null, "stale"); renderWidgetShells(); lastSync = ""; syncNative(); }, 200);
      } else if (r) staleTries = 0;
      if (r && Array.isArray(r.missing)) {
        const before = [...wMissing].join();
        wMissing.clear();
        for (const id of r.missing) wMissing.add(id);
        if (before !== [...wMissing].join()) renderWidgetShells();
      }
    });
  }
  const place = (el, d) => Object.assign(el.style, { left: d.x + "px", top: d.y + "px", width: d.w + "px", height: d.h + "px" });

  function renderWidgetShells() {
    const layer = $("wlayer");
    layer.textContent = "";
    layer.classList.toggle("edit", wEdit);
    $("wbar").hidden = !wEdit;
    for (const d of S.widgets) {
      if (!A) { const m = h("div", { class: "wshell mock", text: d.label || "위젯" }); place(m, d); layer.append(m); }
      else if (wMissing.has(d.id)) { const m = h("div", { class: "wshell miss", text: (d.label || "위젯") + " — 불러올 수 없습니다 (앱이 지워졌을 수 있음)" }); place(m, d); layer.append(m); }
      if (wEdit) layer.append(widgetFrame(d));
    }
  }
  function widgetFrame(d) {
    const size = h("span", { class: "wsize", hidden: "" });
    const del = h("button", { class: "wdel", "aria-label": (d.label || "위젯") + " 지우기", onclick: () => removeWidget(d.id) }, "✕");
    const rz = h("div", { class: "wrz", "aria-label": "크기 바꾸기" });
    const f = h("div", { class: "wframe" + (wSel === d.id ? " sel" : "") }, h("span", { class: "wname", text: d.label || "위젯" }), size, del, rz);
    place(f, d);
    del.addEventListener("pointerdown", (e) => e.stopPropagation());
    const track = (el, resize) => {
      let g = null;
      el.addEventListener("pointerdown", (e) => {
        if (e.button === 2) return;
        e.stopPropagation();
        el.setPointerCapture(e.pointerId);
        g = { id: e.pointerId, sx: e.clientX, sy: e.clientY, x: d.x, y: d.y, w: d.w, h: d.h, moved: false };
        wSel = d.id;
        for (const x of $("wlayer").querySelectorAll(".wframe")) x.classList.toggle("sel", x === f);
      });
      el.addEventListener("pointermove", (e) => {
        if (!g || e.pointerId !== g.id) return;
        const dx = e.clientX - g.sx, dy = e.clientY - g.sy, a = wArea();
        if (resize) {
          d.w = Math.max(56, Math.min(snap(g.w + dx), a.w - d.x - 4)); d.h = Math.max(40, Math.min(snap(g.h + dy), a.h - d.y - 4));
          size.hidden = false; size.textContent = Math.round(d.w) + " × " + Math.round(d.h);
        } else {
          d.x = Math.max(4, Math.min(snap(g.x + dx), a.w - d.w - 4)); d.y = Math.max(4, Math.min(snap(g.y + dy), a.h - d.h - 4));
        }
        place(f, d);
        g.moved = true;
        wDragging = true;
        syncNative();
      });
      const end = (e) => {
        if (!g || e.pointerId !== g.id) return;
        const moved = g.moved;
        g = null; size.hidden = true;
        wDragging = false;
        if (moved) commitWidget(d);
        syncNative();
        if (!A) renderWidgetShells();
      };
      el.addEventListener("pointerup", end); el.addEventListener("pointercancel", end);
    };
    track(f, false); track(rz, true);
    return f;
  }
  function enterWidgetEdit(id) {
    if (!S.widgets.length) return openWidgetPicker();
    closePanels();
    for (const w of wins) { w.min = true; w.el.hidden = true; }   // 위젯이 보이게 창은 내려 둠
    renderTaskbar();
    wEdit = true; wSel = id == null ? null : id;
    renderWidgetShells(); syncNative();
  }
  function exitWidgetEdit() {
    if (!wEdit) return;
    wEdit = false; wSel = null; wDragging = false;
    save(); renderWidgetShells(); syncNative();
  }
  function removeWidget(id) {
    S.widgets = S.widgets.filter((d) => d.id !== id);
    wMissing.delete(id);
    save();
    if (!S.widgets.length) wEdit = false;
    renderWidgetShells(); syncNative(); redrawSettings();
  }
  function onWidgetAdded(info) {
    if (info.id == null || S.widgets.some((d) => d.id === info.id)) return;
    const a = wArea();
    // 크기: 위젯이 바라는 칸 수(있으면) 또는 최소 크기에서 시작
    let w = Math.max(info.w || 0, (info.cw || 0) * 76, 120), ht = Math.max(info.h || 0, (info.ch || 0) * 88, 72);
    w = Math.min(snap(w), a.w - 16); ht = Math.min(snap(ht), a.h - 16);
    // 자리: 오른쪽 위부터, 다른 위젯과 겹치지 않는 곳
    const hit = (x, y) => S.widgets.some((d) => x < d.x + d.w + 8 && x + w + 8 > d.x && y < d.y + d.h + 8 && y + ht + 8 > d.y);
    let x = Math.max(8, a.w - w - 16), y = 16, found = false;
    for (let cx = x; cx >= 8 && !found; cx -= 48) for (let cy = 16; cy + ht <= a.h - 8; cy += 16) if (!hit(cx, cy)) { x = cx; y = cy; found = true; break; }
    S.widgets.push({ id: info.id, x: snap(x), y: snap(y), w, h: ht, label: info.label || "", pos: {} });
    Object.assign(S.widgets[S.widgets.length - 1], clampRect(S.widgets[S.widgets.length - 1], a));
    commitWidget(S.widgets[S.widgets.length - 1]);
    renderWidgetShells(); syncNative(); redrawSettings();
    toast("위젯을 올렸습니다. 길게 누르면 옮기거나 크기를 바꿀 수 있습니다.");
  }

  // 위젯 고르기
  let wProviders = [];
  async function openWidgetPicker() {
    closePanels();
    $("wpick").hidden = false;
    $("wsearch").value = "";
    $("wpick-body").textContent = "";
    $("wpick-body").append(h("div", { class: "empty", text: "위젯 목록을 불러오는 중입니다…" }));
    const list = await call("widgetProviders");
    wProviders = Array.isArray(list) ? list : [];
    renderWidgetPicker();
  }
  function renderWidgetPicker() {
    const body = $("wpick-body");
    const q = $("wsearch").value.trim().toLowerCase();
    body.textContent = "";
    const list = q ? wProviders.filter((p) => (p.label + " " + p.app).toLowerCase().includes(q)) : wProviders;
    if (!list.length) return body.append(h("div", { class: "empty", text: wProviders.length ? "찾는 위젯이 없습니다." : "이 기기에 올릴 수 있는 위젯이 없습니다." }));
    let app = null, grid = null;
    for (const p of list) {
      if (p.app !== app) { app = p.app; grid = h("div", { class: "wlist" }); body.append(h("h3", { text: app }), grid); }
      const sizeText = p.cw && p.ch ? p.cw + " × " + p.ch + "칸" : p.w + " × " + p.h;
      grid.append(h("button", { class: "witem", title: p.label, onclick: () => pickWidget(p) },
        A ? h("img", { src: "/widgetpreview/" + p.i, alt: "", loading: "lazy", draggable: "false" }) : h("span", { class: "ico tile c" + (p.i % 4), text: p.label[0] }),
        h("b", { text: p.label }), h("small", { text: sizeText })));
    }
  }
  async function pickWidget(p) {
    $("wpick").hidden = true;
    const r = await call("addWidget", p.i);
    if (r && r.error) toast("올리지 못했습니다: " + r.error);
  }
  // 창을 옮기거나 메뉴가 열리고 닫힐 때마다 위젯을 덮는 것이 달라지므로, 화면이 바뀌면 다시 알려 줍니다
  if (A) new MutationObserver(syncNative).observe(document.body, { subtree: true, childList: true, attributes: true, attributeFilter: ["hidden", "style", "class"] });

  // ---------- 이벤트 ----------
  // ---------- 창정리: 창 배치 저장 · 한 번에 펼치기 ----------
  // 배치 = { id, name, items: [{ key, zone: [왼, 위, 오른, 아래] 비율 }] } — 자리는 작업 표시줄 위 넓이 기준
  const pickPkg = (list) => { for (const p of list) { const a = apps.find((x) => x.pkg === p); if (a) return a.key; } return null; };
  function defaultLayouts() {
    const work = pickPkg(["com.daesinnam.work"]);
    const web = pickPkg(["com.daesinnam.browser", "com.sec.android.app.sbrowser", "com.android.chrome", "com.naver.whale"]);
    const files = pickPkg(["com.sec.android.app.myfiles", "com.google.android.documentsui"]);
    const L = [];
    const doc = [[work || web, ZONES.left], [work ? web : files, ZONES.tr], ["in:notes", ZONES.br]].filter((x) => x[0]);
    L.push({ id: "doc", name: "문서 작업", items: doc.map(([key, zone]) => ({ key, zone })) });
    if (web) L.push({ id: "read", name: "자료 찾기", items: [{ key: web, zone: ZONES.left2 }, { key: "in:notes", zone: ZONES.right1 }] });
    return L;
  }
  function layouts() {
    if (!S.layouts) { S.layouts = defaultLayouts(); save(); }
    return S.layouts;
  }
  let shz = { installed: false, running: false, granted: false };
  const refreshShizuku = () => call("shizuku").then((r) => { if (r && typeof r === "object") shz = r; redrawArrange(); return shz; }).catch(() => shz);
  /** Shizuku가 필요할 때: 창정리 창을 열고 연결 칸을 펼쳐 바로 다음 단계를 진행 */
  async function needShizuku(why) {
    S.arAdvOpen = true; save();
    const w = openBuiltin("in:arrange"); if (w) focusWin(w);
    toast(why + " — 고급 기능(Shizuku) 연결이 필요합니다. " + (!shz.installed ? "Shizuku를 받아 주세요." : !shz.running ? "Shizuku를 켜 주세요." : "허락을 눌러 주세요."));
    if (!shz.running && window.ShizukuGuide) { ShizukuGuide.open("desk", refreshShizuku); return "guide"; } // 아직 켜지 않았으면 그림 안내부터
    const r = await call("shizukuConnect");
    setTimeout(refreshShizuku, 1500);
    return r;
  }
  /** 지금 열린 창을 개수에 맞게 자동으로 나눠 놓기 (2개 반반 · 3개 큰 창+둘 · 4개 4분할 · 5~6개 3×2) */
  async function autoTile() {
    await refreshShizuku();
    if (!shz.granted) return needShizuku("열린 창을 옮기려면");
    toast("열린 창을 찾는 중…");
    const r = await call("windows", tbSpace());
    const list = ((r && r.list) || []).filter((t) => t.visible);
    if (!list.length) return toast("정렬할 창이 없습니다. 앱을 창으로 띄운 뒤 다시 눌러 주세요.");
    list.sort((a, b) => (a.b[0] - b.b[0]) || (a.b[1] - b.b[1])); // 지금 왼쪽에 있는 창이 왼쪽으로
    const n = Math.min(list.length, 6);
    const grid = (c, rows) => { const z = []; for (let y = 0; y < rows; y++) for (let x = 0; x < c; x++) z.push([x / c, y / rows, (x + 1) / c, (y + 1) / rows]); return z; };
    const Z = n === 1 ? [ZONES.max] : n === 2 ? [ZONES.left, ZONES.right] : n === 3 ? [ZONES.left, ZONES.tr, ZONES.br] : n === 4 ? [ZONES.tl, ZONES.tr, ZONES.bl, ZONES.br] : grid(3, 2);
    const items = list.slice(0, n).map((t, i) => ({ pkg: t.pkg, cls: t.cls, zone: Z[i] }));
    const res = await call("arrange", items, tbSpace());
    const stuck = ((res && res.results) || []).filter((x) => x.how === "stuck").length;
    toast(stuck ? "창 " + (n - stuck) + "개를 정렬했습니다. " + stuck + "개는 그 앱이 크기 바꾸기를 막고 있습니다." : "창 " + n + "개를 정렬했습니다" + (list.length > 6 ? " (최대 6개)" : ""));
  }
  function redrawArrange() {
    const w = wins.find((x) => x.key === "in:arrange");
    if (w) { const b = w.el.querySelector(".win-body"); if (b && b._redraw) b._redraw(); }
  }
  /** 작은 미리보기: 자리마다 앱 아이콘 */
  function layoutThumb(items, cls) {
    const box = h("div", { class: "ar-thumb" + (cls ? " " + cls : "") });
    for (const it of items) {
      const z = it.zone, app = byKey.get(it.key);
      const cell = h("div", { class: "ar-cell" + (app ? "" : " gone") }, app ? iconOf(app) : h("span", { text: "?" }));
      Object.assign(cell.style, { left: "calc(" + (z[0] * 100) + "% + 2px)", top: "calc(" + (z[1] * 100) + "% + 2px)", width: "calc(" + ((z[2] - z[0]) * 100) + "% - 4px)", height: "calc(" + ((z[3] - z[1]) * 100) + "% - 4px)" });
      box.append(cell);
    }
    return box;
  }
  /** 배치 펼치기: 내부 창은 이 화면 안에서, 바깥 앱은 안드로이드가 정해진 자리에 */
  async function applyLayout(L) {
    closePanels();
    const outside = [], missing = [];
    for (const it of L.items) {
      const app = byKey.get(it.key);
      if (!app) { missing.push(it.key); continue; }
      if (it.key.startsWith("in:")) {
        const w = openBuiltin(it.key);
        if (w) { const a = area(), z = it.zone; w.max = false; Object.assign(w, { x: Math.round(a.w * z[0]), y: Math.round(a.h * z[1]), w: Math.round(a.w * (z[2] - z[0])), h: Math.round(a.h * (z[3] - z[1])) }); w.min = false; w.el.hidden = false; applyRect(w); remember(w); }
      } else outside.push({ pkg: app.pkg, cls: app.cls, zone: it.zone, key: it.key });
    }
    if (!outside.length) return toast(L.name + " 배치를 펼쳤습니다");
    toast(L.name + " 펼치는 중…");
    const wasOpen = outside.filter((o) => recent.includes(o.key)).length;
    const r = await call("arrange", outside.map(({ pkg, cls, zone }) => ({ pkg, cls, zone })), tbSpace());
    for (const o of outside) { const i = recent.indexOf(o.key); if (i >= 0) recent.splice(i, 1); recent.unshift(o.key); }
    if (recent.length > 8) recent.length = 8;
    renderTaskbar();
    if (r && r.shizuku) {
      const stuck = (r.results || []).filter((x) => x.how === "stuck").length;
      toast(stuck ? stuck + "개 창은 자리를 옮기지 못했습니다. 그 앱이 창 크기 바꾸기를 막고 있을 수 있습니다." : L.name + " 배치를 펼쳤습니다");
    } else if (status.dex) needShizuku("DeX는 앱이 뜰 자리를 스스로 정합니다. 배치대로 맞추려면");
    else toast(wasOpen ? "이미 열려 있던 앱은 자리가 안 바뀔 수 있습니다. 고급 기능(Shizuku)을 연결하면 열린 창도 옮깁니다." : L.name + " 배치를 펼쳤습니다");
    if (missing.length) setTimeout(() => toast("설치돼 있지 않은 앱 " + missing.length + "개는 건너뛰었습니다"), 2600);
  }
  function buildArrange(body) {
    let mode = "list", draft = null, step = 0;
    const draw = () => {
      body.textContent = "";
      const root = h("div", { class: "set ar" });
      if (mode === "list") {
        root.append(h("p", { class: "ar-lead", text: "자주 쓰는 창 배치를 저장하고 한 번에 펼치세요." }),
          h("button", { class: "btn primary wide ar-tile", onclick: autoTile }, "열린 창 자동 정렬"),
          h("p", { class: "ar-sub", text: "지금 열린 창을 개수에 맞게 나눕니다 — 2개 반반 · 3개 큰 창과 둘 · 4개 4분할" + (shz.granted ? "" : " (고급 기능 연결 필요)") }));
        const list = h("div", { class: "ar-list" });
        layouts().forEach((L, idx) => {
          list.append(h("div", { class: "ar-card" },
            layoutThumb(L.items),
            h("div", { class: "ar-info" }, h("b", { text: L.name }), h("span", { text: L.items.map((it) => (byKey.get(it.key) || { label: "없는 앱" }).label).join(" · ") })),
            h("div", { class: "ar-act" },
              h("button", { class: "btn primary", onclick: () => applyLayout(L) }, "펼치기"),
              h("button", { class: "btn", onclick: () => { draft = JSON.parse(JSON.stringify(L)); draft._idx = idx; mode = "edit"; step = 2; draw(); } }, "편집"),
              h("button", { class: "btn", "aria-label": L.name + " 지우기", onclick: () => { if (body._confirm === L.id) { S.layouts.splice(idx, 1); save(); body._confirm = null; } else { body._confirm = L.id; toast("한 번 더 누르면 지웁니다"); } draw(); } }, body._confirm === L.id ? "정말 지우기" : "지우기"))));
        });
        if (!layouts().length) list.append(h("div", { class: "note", text: "저장한 배치가 없습니다. 아래에서 새로 만들어 보세요." }));
        root.append(list,
          h("div", { class: "ar-row" },
            h("button", { class: "btn primary", onclick: () => { draft = { id: "L" + Date.now().toString(36), name: "새 배치 " + (layouts().length + 1), items: [] }; draft._idx = -1; mode = "edit"; step = 1; draw(); } }, "+ 새 배치 만들기"),
            h("button", { class: "btn", disabled: shz.granted ? null : "", onclick: captureNow }, "지금 창 배치 저장")));
        // 고급 기능 (접고 펴기)
        const open = S.arAdvOpen !== false;
        root.append(h("button", { class: "ar-fold" + (open ? " open" : ""), "aria-expanded": open ? "true" : "false", onclick: () => { S.arAdvOpen = !open; save(); draw(); } },
          h("span", { text: "고급 기능 (Shizuku)" }), h("i", { class: "ar-dot" + (shz.granted ? " on" : ""), title: shz.granted ? "연결됨" : "연결 안 됨" }),
          h("span", { class: "ar-chev" })));
        root.lastChild.querySelector(".ar-chev").innerHTML = '<svg viewBox="0 0 12 12"><path d="M3 7.5l3-3 3 3" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"/></svg>';
        if (open) root.append(
          h("div", { class: "note ar-adv" + (shz.granted ? " on" : "") },
            h("b", { text: shz.granted ? "연결됨 — 열려 있는 창도 옮기고, 현재 배치를 저장합니다." : "열려 있는 창을 옮기고, 현재 배치를 저장할 수 있습니다." }),
            shz.granted ? null : h("span", { text: !shz.installed ? "Shizuku(무료 공개 앱)를 설치한 뒤 무선 디버깅으로 한 번 켜 두면 됩니다. 덜누름 게임에서 이미 연결했다면 같은 방법입니다." : !shz.running ? "Shizuku 앱을 열어 '시작'을 누른 뒤 돌아와 주세요." : "Shizuku가 켜져 있습니다. 덜누름 데스크를 허락해 주세요." }),
            shz.granted ? null : h("button", { class: "btn primary", onclick: async () => { const r = await call("shizukuConnect"); if (r === "start") toast("Shizuku에서 '시작'을 누른 뒤 돌아와 주세요"); setTimeout(refreshShizuku, 1200); } }, !shz.installed ? "Shizuku 받으러 가기" : !shz.running ? "Shizuku 열기" : "허락하기")),
            h("button", { class: "btn", onclick: () => window.ShizukuGuide && ShizukuGuide.open("desk", refreshShizuku) }, shz.granted ? "Shizuku 안내 다시 보기" : "설정 방법 (그림)"),
          h("button", { class: "ar-link ar-diag-btn", onclick: async () => { body._diag = await call("arrangeDiag"); mode = "diag"; draw(); } }, "마지막 펼치기 점검 보기"),
          h("p", { class: "ar-foot", text: "고급 기능 없이도 배치 펼치기는 됩니다. 다만 안드로이드는 이미 떠 있는 다른 앱 창을 홈 앱이 옮기지 못하게 해서, 열려 있던 앱은 자리가 그대로일 수 있습니다." }));
      } else if (mode === "diag") {
        const d = body._diag || {};
        const lines = [];
        if (!d.time) lines.push("아직 펼친 기록이 없습니다. 배치를 한 번 펼친 뒤 다시 보세요.");
        else {
          lines.push("시각 " + new Date(d.time).toLocaleString("ko-KR"));
          lines.push("화면 " + d.display + " · DeX " + (d.dex ? "켜짐" : "꺼짐") + " · 데스크 " + (d.deskWindowed ? "창으로 떠 있음" : "화면 전체") + " · 자유 창 " + (d.freeform ? "지원" : "알 수 없음") + " · Shizuku " + (d.shizuku ? "연결됨" : "없음"));
          lines.push("화면 크기 " + d.screen + " · 데스크 창 " + d.desk + " · 자리 넓이 " + d.area);
          lines.push("");
          for (const it of d.items || []) {
            const app = apps.find((x) => x.pkg === it.pkg);
            lines.push((app ? app.label : it.pkg) + (it.wasOpen ? " (열려 있던 앱)" : " (새로 엶)"));
            lines.push("  원한 자리 " + (it.want || "-") + "  →  실제 자리 " + (it.got || (d.shizuku ? "못 읽음" : "Shizuku가 있어야 읽을 수 있음")) + "  · " + ({ moved: "옮김", stuck: "못 옮김", opened: "열기" }[it.how] || it.how || ""));
            if (it.detail) lines.push("  " + it.detail);
          }
          if (d.stack) lines.push("", "창 목록", d.stack);
        }
        const t = h("textarea", { class: "notes mono ar-diag", readonly: "", spellcheck: "false" });
        t.value = lines.join("\n");
        root.append(h("div", { class: "ar-steps" }, h("button", { class: "pill back", onclick: () => { mode = "list"; draw(); } }, "← 목록"), h("span", { text: "마지막 펼치기 점검" })),
          h("p", { text: "창이 제자리에 안 놓이면 이 화면을 찍어 의견 보내기로 보내 주세요." }), t);
      } else {
        // 편집: 1) 모양 고르기 2) 자리마다 앱 고르기 · 이름
        root.append(h("div", { class: "ar-steps" },
          h("button", { class: "pill back", onclick: () => { mode = "list"; draw(); } }, "← 목록"),
          h("span", { text: step === 1 ? "1/2 · 화면 나누는 모양 고르기" : "2/2 · 자리마다 띄울 앱 고르기" })));
        if (step === 1) {
          const grid = h("div", { class: "ar-shapes" });
          const shapes = layoutsFor().filter((lk) => lk !== "F1");
          for (const lk of shapes.length ? shapes : ["L2"]) {
            const items = LAYOUTS[lk].map((zk) => ({ key: "", zone: ZONES[zk] }));
            const b = h("button", { class: "ar-shape", onclick: () => { draft.items = LAYOUTS[lk].map((zk) => ({ key: "", zone: ZONES[zk].slice() })); step = 2; draw(); } }, layoutThumb(items, "big"));
            grid.append(b);
          }
          root.append(grid, h("p", { text: "넓은 화면(펼친 화면 · DeX)일수록 더 많이 나눌 수 있습니다." }));
        } else {
          const name = h("input", { class: "field", type: "text", maxlength: "20", value: draft.name, "aria-label": "배치 이름" });
          name.addEventListener("input", () => { draft.name = name.value.trim() || "이름 없는 배치"; });
          root.append(h("h4", { text: "이름" }), name, h("h4", { text: "자리" }));
          const sel = body._zone || 0, cur = draft.items[Math.min(sel, draft.items.length - 1)];
          const thumb = layoutThumb(draft.items.map((it) => ({ key: it.key, zone: it.zone })), "big pick");
          [...thumb.children].forEach((c, i) => { if (i === sel) c.classList.add("sel"); c.addEventListener("click", () => { body._zone = i; draw(); }); c.setAttribute("role", "button"); });
          root.append(thumb, h("p", { text: "칸을 누른 뒤, 아래에서 앱을 고르세요." }));
          const pool = [];
          const skip = (k) => k === "in:arrange" || k === "in:settings" || pool.includes(k) || !byKey.has(k);
          for (const k of (S.pins || []).concat(recent, lately().map((x) => x.k))) if (!skip(k)) pool.push(k);
          for (const b of BUILTIN.concat(apps)) if (!skip(b.key)) pool.push(b.key);
          root.append(h("div", { class: "as-grid ar-apps" }, pool.slice(0, 40).map((k) => {
            const app = byKey.get(k);
            return h("button", { class: "gitem" + (cur && cur.key === k ? " on" : ""), title: app.label, onclick: () => {
              cur.key = k;
              const next = draft.items.findIndex((it) => !it.key);
              if (next >= 0) body._zone = next;
              draw();
            } }, iconOf(app), h("span", { text: app.label }));
          })));
          const ready = draft.items.every((it) => it.key);
          root.append(h("div", { class: "ar-save" },
            h("button", { class: "btn primary wide", disabled: ready ? null : "", onclick: () => {
              const L = { id: draft.id, name: draft.name, items: draft.items.map((it) => ({ key: it.key, zone: it.zone })) };
              if (draft._idx >= 0) S.layouts[draft._idx] = L; else layouts().push(L);
              save(); mode = "list"; body._zone = 0; toast("\"" + L.name + "\" 배치를 저장했습니다"); draw();
            } }, ready ? "저장하기" : "빈 자리를 채워 주세요"),
            h("button", { class: "ar-link", onclick: () => { step = 1; body._zone = 0; draw(); } }, "모양 다시 고르기")));
        }
      }
      body.append(root);
    };
    async function captureNow() {
      if (!shz.granted) return toast("고급 기능(Shizuku)을 연결하면 지금 배치를 그대로 저장할 수 있습니다");
      const r = await call("windows", tbSpace());
      const list = (r && r.list) || [];
      const items = [];
      for (const t of list) {
        let key = t.pkg + "/" + t.cls;
        if (!byKey.has(key)) { const a = apps.find((x) => x.pkg === t.pkg); if (!a) continue; key = a.key; }
        items.push({ key, zone: t.zone });
      }
      // 이 화면 안의 내부 창도 함께
      const a = area();
      for (const w of wins) if (!w.min && !w.el.hidden && w.key !== "in:arrange" && w.key !== "in:wlog") {
        const z = w.max ? [0, 0, 1, 1] : [w.x / a.w, w.y / a.h, (w.x + w.w) / a.w, (w.y + w.h) / a.h].map((v) => Math.round(Math.max(0, Math.min(1, v)) * 1000) / 1000);
        items.push({ key: w.key, zone: z });
      }
      if (!items.length) return toast("저장할 창이 없습니다. 앱을 창으로 띄운 뒤 다시 눌러 주세요.");
      draft = { id: "L" + Date.now().toString(36), name: "내 배치 " + (layouts().length + 1), items, _idx: -1 };
      mode = "edit"; step = 2; body._zone = 0; draw();
      toast("창 " + items.length + "개의 자리를 담았습니다. 이름을 정하고 저장하세요.");
    }
    body._redraw = draw;
    draw();
    refreshShizuku();
  }

  function redrawSettings() {
    const w = wins.find((x) => x.key === "in:settings");
    if (w) w.el.querySelector(".win-body")._redraw();
  }
  function onPush(what, data) {
    if (what === "apps") { loadApps(); lastSync = ""; syncNative(); }
    else if (what === "layout") relayout("view-size");
    else if (what === "widget-added") onWidgetAdded(data || {});
    else if (what === "widget-failed") toast(data && data.reason === "denied" ? "위젯을 올리려면 확인 창에서 '허용'을 눌러 주세요." : data && data.reason === "canceled" ? "위젯 설정을 마치지 않아 올리지 않았습니다." : "이 위젯은 올리지 못했습니다.");
    else if (what === "widget-edit") enterWidgetEdit(data && data.id);
    else if (what === "wallpaper") {
      S.wallpaper = "custom"; save();
      refreshStatus().then(() => { applyLook(); redrawSettings(); toast("배경을 바꿨습니다"); });
    }
    else if (what === "wallpaper-failed") toast("이 사진은 읽지 못했습니다. 다른 사진을 골라 주세요.");
    else if (what === "shizuku") { refreshShizuku(); toast("고급 기능(Shizuku) 연결을 확인했습니다"); }
    else if (what === "status") refreshStatus().then(() => { applyLook(); redrawSettings(); });
    else if (what === "resume") { relayout("resume"); for (const x of wins) if (x.onresume) x.onresume(); }
    else if (what === "files-access") { for (const x of wins) if (x.onresume) x.onresume(); }
    else if (what === "home") { closePanels(); exitWidgetEdit(); }
    else if (what === "back") {
      if (!$("ctx").hidden) { $("ctx").hidden = true; return; }
      if (!$("wpick").hidden) { $("wpick").hidden = true; return; }
      if (wEdit) return exitWidgetEdit();
      if (!$("snapfly").hidden) { $("snapfly").hidden = true; return; }
      if (!$("taskview").hidden) { $("taskview").hidden = true; return; }
      if (!$("assist").hidden) { $("assist").hidden = true; return; }
      if (!$("start").hidden || !$("quick").hidden || !$("calfly").hidden) return closePanels();
      const t = topWin();
      if (t && t.onback && t.onback()) return; // 내 컴퓨터: 뒤로 가기 = 이전 폴더
      if (t) { t.min = true; t.el.hidden = true; const n = topWin(); if (n) focusWin(n); else renderTaskbar(); }
    }
  }
  $("start-btn").addEventListener("click", () => toggleStart());
  $("tray").addEventListener("click", toggleQuick);
  $("tray-clock").addEventListener("click", toggleCal);
  $("peek").addEventListener("click", () => { closePanels(); showDesktop(); });
  $("search-icon").append(svg(IC.search)); $("wsearch-icon").append(svg(IC.search));
  $("tb-search").querySelector(".sico").append(svg(IC.search));
  $("tb-taskview").append(svg(IC.taskview));
  $("tb-widgets-ico").append(svg(IC.widgets));
  $("btn-power").append(svg(IC.power));
  $("me-ava").append(svg(IC.person));
  $("tb-search").addEventListener("click", () => toggleStart($("start").hidden ? true : false, true));
  $("tb-taskview").addEventListener("click", toggleTaskView);
  $("split-exit").addEventListener("click", () => call("exitSplit"));
  $("tb-widgets").addEventListener("click", () => (S.widgets.length ? enterWidgetEdit() : openWidgetPicker()));
  $("btn-power").addEventListener("click", (e) => { e.stopPropagation(); powerMenu(); });
  $("me").addEventListener("click", () => openApp("in:settings"));
  bindTips();
  $("search").addEventListener("input", renderStart);
  $("search").addEventListener("keydown", (e) => {
    if (e.key === "Enter") { const first = $("start-body").querySelector(".litem, .gitem"); if (first) first.click(); }
    if (e.key === "Escape") closePanels();
  });
  $("btn-desk-settings").addEventListener("click", () => openApp("in:settings"));
  $("btn-widgets").addEventListener("click", openWidgetPicker);
  $("wpick-close").addEventListener("click", () => { $("wpick").hidden = true; });
  $("wsearch").addEventListener("input", renderWidgetPicker);
  $("wbar-add").addEventListener("click", openWidgetPicker);
  $("wbar-done").addEventListener("click", exitWidgetEdit);
  $("btn-sys-settings").addEventListener("click", () => { closePanels(); call("openSettings", "all"); });
  document.addEventListener("pointerdown", (e) => {
    const t = e.target;
    if (!$("ctx").hidden && !$("ctx").contains(t)) $("ctx").hidden = true;
    if (!$("start").hidden && !$("start").contains(t) && !$("start-btn").contains(t) && !$("ctx").contains(t)) { $("start").hidden = true; $("start-btn").classList.remove("on"); }
    if (!$("quick").hidden && !$("quick").contains(t) && !$("tray").contains(t)) { $("quick").hidden = true; $("tray").classList.remove("on"); }
    if (!$("calfly").hidden && !$("calfly").contains(t) && !$("tray-clock").contains(t)) { $("calfly").hidden = true; $("tray-clock").classList.remove("on"); }
    if (!$("snapfly").hidden && !$("snapfly").contains(t)) $("snapfly").hidden = true;
    if (!$("taskview").hidden && !$("taskview").contains(t) && !$("tb-taskview").contains(t)) $("taskview").hidden = true;
    if (!$("assist").hidden && !$("assist").contains(t) && !$("snapfly").contains(t)) $("assist").hidden = true;
    if (!$("wpick").hidden && !$("wpick").contains(t)) $("wpick").hidden = true;
  }, true);
  $("desk").addEventListener("contextmenu", (e) => {
    if (e.target !== $("desk")) return;
    e.preventDefault();
    const c = $("ctx");
    c.textContent = "";
    const item = menuItem;
    c.append(item("위젯 추가", IC.plus, openWidgetPicker));
    if (S.widgets.length) c.append(item("위젯 옮기기·크기 바꾸기", IC.widgets, () => enterWidgetEdit()));
    c.append(item("새로 고침", IC.refresh, () => { loadApps(); relayout("refresh"); }));
    c.append(h("hr"));
    c.append(item("디스플레이 설정", IC.desktop, () => call("openSettings", "display")),
      item("개인 설정", IC.brush, () => openApp("in:settings")),
      item("내 사진으로 배경 바꾸기", IC.photo, pickWallpaper),
      item("다음 배경", IC.right, () => { S.wallpaper = (S.wallpaper === "custom" ? 0 : ((S.wallpaper | 0) + 1) % 5); save(); applyLook(); }));
    c.append(h("hr"));
    c.append(item("모든 창 내리기", IC.taskview, showDesktop));
    placeMenu(e.clientX, e.clientY);
  });
  let metaAlone = false;
  document.addEventListener("keydown", (e) => {
    if (e.key === "Escape" && !$("wpick").hidden) { $("wpick").hidden = true; return; }
    if (e.key === "Escape" && wEdit && $("start").hidden && $("quick").hidden && $("calfly").hidden) return exitWidgetEdit();
    if (e.key === "Meta") { metaAlone = true; return; }
    { // 맨 위 창이 자판을 쓰는 창(내 컴퓨터)이면 먼저 넘겨줌
      const tw = topWin();
      if (tw && tw.onkey && !e.metaKey && $("start").hidden && $("ctx").hidden && $("quick").hidden && tw.onkey(e)) return;
    }
    if (e.metaKey) {
      metaAlone = false;
      const k = e.key.toLowerCase();
      if (k === "d") { e.preventDefault(); closePanels(); showDesktop(); }
      else if (k === "a") { e.preventDefault(); toggleQuick(); }
      else if (k === "n") { e.preventDefault(); toggleCal(); }
      else if (k === "s") { e.preventDefault(); toggleStart(true, true); }
      else if (k === "e") { e.preventDefault(); openApp("in:files"); }
      else if (e.key === "Tab") { e.preventDefault(); toggleTaskView(); }
      else if (e.key === "ArrowLeft" || e.key === "ArrowRight" || e.key === "ArrowUp" || e.key === "ArrowDown") {
        const w = topWin();
        if (!w) return;
        e.preventDefault();
        // 윈도우처럼: 반쪽에 붙인 뒤 ↑/↓ 누르면 그쪽 위·아래 4분의 1 (넓은 화면)
        const now = w.snap || "";
        let next = null;
        if (e.key === "ArrowLeft") next = now === "right" ? null : now === "tr" ? "tl" : now === "br" ? "bl" : "left";
        else if (e.key === "ArrowRight") next = now === "left" ? null : now === "tl" ? "tr" : now === "bl" ? "br" : "right";
        else if (e.key === "ArrowUp") next = splitCap() >= 4 && (now === "left" || now === "right") ? (now === "left" ? "tl" : "tr") : "max";
        else next = splitCap() >= 4 && (now === "left" || now === "right") ? (now === "left" ? "bl" : "br") : (now === "tl" ? "left" : now === "tr" ? "right" : null);
        if (next) { snapTo(w, next); w.snap = next; }
        else { w.max = false; w.snap = ""; Object.assign(w, { x: Math.round(area().w / 4), y: 40, w: Math.round(area().w / 2), h: Math.round(area().h * 0.7) }); applyRect(w); remember(w); }
      }
      return;
    }
    if (e.key === "Escape" && (!$("start").hidden || !$("quick").hidden || !$("calfly").hidden || !$("snapfly").hidden || !$("taskview").hidden || !$("assist").hidden)) { e.preventDefault(); closePanels(); }
  });
  document.addEventListener("keyup", (e) => {
    if (e.key === "Meta" && metaAlone) { metaAlone = false; e.preventDefault(); toggleStart(); }
  });
  addEventListener("resize", () => relayout("resize"));
  document.addEventListener("visibilitychange", () => { if (!document.hidden) relayout("shown"); });

  // ---------- 시작 ----------
  applyLook();
  for (const b of BUILTIN.concat(HIDDEN)) byKey.set(b.key, b);
  if (!S.desktop) S.desktop = BUILTIN.map((b) => b.key);
  renderDesk(); renderTaskbar(); renderTray(); tick();
  layoutWidgets(); renderWidgetShells(); syncNative();
  setInterval(tick, 10000);
  setInterval(refreshStatus, 60000);
  refreshStatus().then(applyLook);
  loadApps().then(selftest);

  // ---------- 자동 점검 (시험용 빌드, ?selftest) ----------
  async function selftest() {
    if (!/[?&]selftest\b/.test(location.search)) return;
    const wait = (ms) => new Promise((r) => setTimeout(r, ms));
    const errors = [];
    addEventListener("error", (e) => errors.push(String(e.message)));
    if (/[?&]selftest=2/.test(location.search)) {
      // 2단계: 앱을 완전히 껐다 켠 뒤 — 위젯이 놓아 둔 자리에 그대로 있는지
      try {
        await wait(3000);
        const was = JSON.parse(localStorage.getItem("desk_test_probe") || "null");
        const probe = await call("widgetProbe");
        const v = Array.isArray(probe) ? probe[0] : null;
        const same = !!(was && v && v.id === was.id && v.sx === was.sx && v.sy === was.sy && v.w === was.w && v.h === was.h && v.shown && v.kids > 0);
        log((same ? "PASS" : "FAIL") + " widget kept place after restart before=" + JSON.stringify(was) + " after=" + JSON.stringify(v));
        // 1.5.2: 위젯 진단이 위젯 안의 글자·그림 칸을 읽는지 (점검 위젯은 글자 칸 1개, "점검 위젯" 또는 "눌림 N번")
        const diag = await call("widgetDiag");
        const dg = Array.isArray(diag) ? diag[0] : null;
        log((dg && dg.texts >= 1 && /점검 위젯|눌림/.test(dg.sample || "") && /^\d+x\d+$/.test(dg.size) ? "PASS" : "FAIL") + " widget diagnostic " + JSON.stringify(dg));
        log("SHOT2");
        await wait(4000);
        if (S.widgets[0]) removeWidget(S.widgets[0].id);
        await wait(1000);
        const left = await call("widgetProbe");
        log((Array.isArray(left) && left.length === 0 && S.widgets.length === 0 ? "PASS" : "FAIL") + " widget removed native=" + JSON.stringify(left));
      } catch (e) {
        log("FAIL exception " + (e && e.stack || e));
      }
      log("errors=" + errors.length + " " + errors.slice(0, 3).join(" | "));
      log("DONE2");
      return;
    }
    log((S.openMode === "full" && S.modeV === 2 ? "PASS" : "FAIL") + " default open mode full (기본 앱 띄우기=전체 화면)");
    if (localStorage.getItem("desk_test_running")) log("FAIL app restarted during selftest (앱이 점검 도중 다시 시작됨)");
    localStorage.setItem("desk_test_running", "1");
    try {
      log("apps count=" + apps.length + " status=" + JSON.stringify(status));
      toggleStart(true);
      await wait(400);
      const pinnedShown = $("start-body").querySelectorAll(".gitem").length;
      $("all-apps").click();
      await wait(400);
      const shown = $("start-body").querySelectorAll(".litem").length - BUILTIN.length;
      log((pinnedShown >= BUILTIN.length && Math.abs(($("start").getBoundingClientRect().left + $("start").getBoundingClientRect().right) / 2 - innerWidth / 2) <= 2 ? "PASS" : "FAIL") + " start home pinned=" + pinnedShown + " centered left=" + Math.round($("start").getBoundingClientRect().left));
      // 목록의 아이콘은 보일 때 읽으므로(lazy), 점검은 첫 앱 아이콘을 직접 읽어 봄
      const iconOk = apps.length > 0 && await new Promise((r) => { const im = new Image(); im.onload = () => r(im.naturalWidth > 0); im.onerror = () => r(false); im.src = "/appicon/" + apps[0].pkg + "/" + apps[0].cls; setTimeout(() => r(false), 6000); });
      log((shown > 0 && shown === apps.length && iconOk ? "PASS" : "FAIL") + " start menu items=" + shown + " iconLoaded=" + iconOk);
      $("search").value = "계산"; renderStart();
      const found = $("start-body").querySelectorAll(".litem").length;
      log((found >= 1 ? "PASS" : "FAIL") + " search '계산' found=" + found);
      closePanels();
      const w = openBuiltin("in:calc");
      const body = w.el.querySelector(".win-body");
      for (const k of ["1", "2", "×", "3", "+", "4", "="]) body._press(k);
      log((body._value() === "40" ? "PASS" : "FAIL") + " calculator 12×3+4=" + body._value());
      w.max = false; Object.assign(w, { x: 20, y: 20, w: 300, h: 400 }); applyRect(w);
      const before = w.el.getBoundingClientRect();
      w.maxBtn.click();
      const after = w.el.getBoundingClientRect();
      log((after.width > before.width && w.max ? "PASS" : "FAIL") + " window maximize " + Math.round(before.width) + "→" + Math.round(after.width));
      w.maxBtn.click();
      openBuiltin("in:notes");
      const tb = $("task-items").querySelectorAll(".titem.run").length;
      log((tb >= 2 && wins.length === 2 ? "PASS" : "FAIL") + " taskbar running=" + tb + " windows=" + wins.length);
      // 윈도우 11식 판: 빠른 설정(타일 6 + 막대 2, 앱 쪽 상태 읽기), 작업 보기(열린 창 카드)
      await toggleQuick();
      const qt = $("quick").querySelectorAll(".qtile").length, qsl = $("quick").querySelectorAll("input[type=range]").length;
      closePanels();
      toggleTaskView();
      const tv = $("taskview").querySelectorAll(".tv-card").length;
      closePanels();
      log((qt === 6 && qsl === 2 && qs.volMax > 0 && tv >= 2 ? "PASS" : "FAIL") + " quick tiles=" + qt + " sliders=" + qsl + " state=" + JSON.stringify(qs) + " taskview=" + tv);
      // 내 사진 배경: 사진 고르기 대신 점검용 그림을 같은 길로 저장 → 화면에 걸리는지
      await call("testWallpaper");
      onPush("wallpaper");
      for (let i = 0; i < 20; i++) { await wait(300); if (!A || String(await call("lookProbe")).includes("/wallpaper/current.jpg")) break; }
      const wpOk = await new Promise((r) => { const im = new Image(); im.onload = () => r(im.naturalWidth === 900); im.onerror = () => r(false); im.src = "/wallpaper/current.jpg?t=" + Date.now(); });
      const bg = A ? String(await call("lookProbe")) : getComputedStyle(document.body).backgroundImage;
      log((wpOk && document.body.classList.contains("wp-custom") && bg.includes("/wallpaper/current.jpg") ? "PASS" : "FAIL") + " custom wallpaper loaded=" + wpOk + " bg=" + bg.slice(0, 80));
      for (const x of wins) { x.max = false; x.min = true; x.el.hidden = true; }
      renderTaskbar();
      // 위젯: 시험용 위젯을 고르기 → 올리기 → 실제 뷰가 놓였는지 → 누르면 위젯이 받는지 → 메뉴가 열려 있으면 받지 않는지
      const provs = await call("widgetProviders");
      const mine = Array.isArray(provs) ? provs.find((p) => p.pkg === status.pkg) : null;
      let wd = null;
      if (!mine) log("FAIL widget: 시험용 위젯이 목록에 없음 (목록 " + (Array.isArray(provs) ? provs.length : provs) + "개)");
      else {
        await call("addWidget", mine.i);
        for (let i = 0; i < 40 && !S.widgets.length; i++) await wait(250);
        await wait(1500);
        let probe = await call("widgetProbe");
        let v = Array.isArray(probe) ? probe[0] : null;
        wd = S.widgets[0] || null;
        const ok = !!(v && wd && v.id === wd.id && v.shown && v.kids > 0 && v.w > 50);
        log((ok ? "PASS" : "FAIL") + " widget added probe=" + JSON.stringify(probe) + " state=" + JSON.stringify(S.widgets) + " providers=" + provs.length);
        if (ok) {
          log("WIDGET-AT " + Math.round(v.sx + v.w / 2) + " " + Math.round(v.sy + v.h / 2));   // 점검 스크립트가 여기를 누름 → 위젯이 받아야 함
          await wait(9000);
          toggleQuick();
          await wait(600);
          log("WIDGET-BLOCKED-AT " + Math.round(v.sx + v.w / 2) + " " + Math.round(v.sy + v.h / 2)); // 메뉴가 열려 있을 때는 위젯이 받지 않아야 함
          await wait(9000);
          closePanels();
          enterWidgetEdit(wd.id);
          const frames = $("wlayer").querySelectorAll(".wframe").length;
          wd.w += 24; wd.x -= 32;
          commitWidget(wd); renderWidgetShells(); syncNative();
          await wait(1000);
          probe = await call("widgetProbe");
          const v2 = Array.isArray(probe) ? probe[0] : null;
          log((frames === 1 && v2 && v2.w > v.w && v2.sx < v.sx ? "PASS" : "FAIL") + " widget edit frames=" + frames + " width " + v.w + "→" + (v2 && v2.w) + " x " + v.sx + "→" + (v2 && v2.sx));
          exitWidgetEdit();
          // 화면이 잠깐 작아져도(키보드·켜지는 도중) 놓아 둔 자리가 바뀌지 않는지
          const a0 = wArea(), keep = { x: wd.x, y: wd.y, w: wd.w, h: wd.h }, saved = JSON.stringify(wd.pos);
          wd.pos[classKey(a0)].y = a0.h - wd.h - 12; layoutWidgets();      // 맨 아래에 놓았다고 치고
          const low = wd.y;
          layoutWidgets({ w: a0.w, h: 220 });                             // 화면 높이가 220으로 줄었다가
          const squeezed = wd.y;
          layoutWidgets();                                                // 원래대로 돌아옴
          const back = wd.y === low && squeezed < low && squeezed + wd.h <= 220;
          wd.pos = JSON.parse(saved); layoutWidgets();
          const restored = wd.x === keep.x && wd.y === keep.y && wd.w === keep.w && wd.h === keep.h;
          log((back && restored ? "PASS" : "FAIL") + " widget place survives small screen low=" + low + " squeezed=" + squeezed + " back=" + wd.y + " restored=" + restored);
          // 오른쪽 위에 놓은 위젯: 화면이 조금 넓어지거나(+70) 많이 좁아져도(접은 화면) 오른쪽에 붙어 있는지
          const gapR = a0.w - wd.x - wd.w;
          layoutWidgets({ w: a0.w + 70, h: a0.h - 30 }); const gapWide = a0.w + 70 - wd.x - wd.w;
          layoutWidgets({ w: Math.round(a0.w * 0.45), h: Math.round(a0.h * 1.6) }); const narrowRight = wd.x + wd.w / 2 > a0.w * 0.45 / 2;
          layoutWidgets();
          log((Math.abs(gapWide - gapR) <= 1 && narrowRight && wd.x === keep.x ? "PASS" : "FAIL") + " widget stays on right edge gap=" + gapR + " wider=" + gapWide + " narrowRight=" + narrowRight);
          save(); renderWidgetShells(); lastSync = ""; syncNative();
          await wait(800);
          // 실제로 화면이 작아졌다가(접은 화면·팝업 창) 다시 커져도 위젯 뷰가 같은 자리에 있는지
          // 점검 스크립트가 RESIZE-n 을 보면 화면 크기를 줄였다가 되돌립니다 (2번째는 다른 앱을 띄운 채로)
          for (const n of [1, 2]) {
            const pb = await call("widgetProbe");
            const vb = Array.isArray(pb) ? pb[0] : null;
            log("RESIZE-" + n);
            await wait(22000);
            const pa = await call("widgetProbe");
            const va = Array.isArray(pa) ? pa[0] : null;
            const same = !!(vb && va && Math.abs(va.sx - vb.sx) <= 2 && Math.abs(va.sy - vb.sy) <= 2 && va.w === vb.w && va.h === vb.h && va.shown);
            log((same ? "PASS" : "FAIL") + " widget kept place after screen shrink " + n + " before=" + JSON.stringify(vb) + " after=" + JSON.stringify(va) + " js=" + JSON.stringify({ x: wd.x, y: wd.y, w: wd.w, h: wd.h, area: wArea(), iw: innerWidth, dpr: devicePixelRatio, pos: wd.pos }));
          }
          const pv = await call("widgetProbe");
          localStorage.setItem("desk_test_probe", JSON.stringify(Array.isArray(pv) ? pv[0] : null));
        }
      }
      await wait(600);
      log("SHOT");            // 여기서 화면을 찍음
      await wait(4000);
      const settings = apps.find((a) => a.pkg === "com.android.settings") || apps[0];
      const r = settings ? await openApp(settings.key, "window") : null;
      log((r && r.ok ? "PASS" : "FAIL") + " launch " + (settings && settings.pkg) + " → " + JSON.stringify(r));
      // 화면 나누기: 넓은 화면은 4분할까지, 왼쪽 위 4분의 1 자리에 띄우면 그 자리 크기로 뜨는지 · 바탕화면 자체는 화면 나누기 아님
      await wait(1500);
      // 아직 열지 않은 앱으로 (이미 떠 있는 앱은 안드로이드가 자리를 옮기지 않음)
      const prefer = ["com.google.android.deskclock", "com.android.deskclock", "com.google.android.contacts", "com.android.contacts", "com.google.android.calculator", "com.android.calculator2"];
      const fresh = prefer.map((p) => apps.find((a) => a.pkg === p)).find(Boolean) || apps.find((a) => !recent.includes(a.key) && a.pkg !== "com.android.settings");
      const z = fresh ? await launchZone(fresh.key, "tl") : null;
      log("SPLIT-PKG " + (fresh && fresh.pkg));
      const bb = String(z && z.bounds || "").split(" ").map(Number), half = Math.round(innerWidth * devicePixelRatio / 2);
      log((z && z.ok && bb[0] === 0 && Math.abs(bb[2] - half) <= 3 && bb[3] < innerHeight * devicePixelRatio * 0.6 && status.split === false && splitCap() === 4 && layoutsFor().includes("Q4") ? "PASS" : "FAIL") +
        " split launch tl app=" + (fresh && fresh.pkg) + " bounds=" + (z && z.bounds) + " half=" + half + " cap=" + splitCap() + " layouts=" + layoutsFor().join() + " deskSplit=" + status.split);
      await wait(2500);
      log("SHOT3");
      // 1.6 창정리: 기본 배치가 보이는지, 새 배치를 펼치면 바깥 앱은 앱 쪽에서 그 자리로 여는지
      await wait(1500);
      const aw = openBuiltin("in:arrange");
      await wait(500);
      const cards = aw.el.querySelectorAll(".ar-card").length;
      log((cards >= 1 && S.layouts && S.layouts[0].name === "문서 작업" && S.desktop.includes("in:arrange") ? "PASS" : "FAIL") + " arrange window cards=" + cards + " first=" + (S.layouts && S.layouts[0] && S.layouts[0].name) + " items=" + JSON.stringify(S.layouts && S.layouts[0] && S.layouts[0].items));
      const fresh2 = apps.find((a) => !recent.includes(a.key) && a.pkg !== "com.android.settings" && a.pkg !== (fresh && fresh.pkg));
      const testL = { id: "t", name: "점검 배치", items: [{ key: "in:notes", zone: ZONES.left1 }].concat(fresh2 ? [{ key: fresh2.key, zone: ZONES.right2 }] : []) };
      for (const x of wins) if (x.key === "in:arrange") { x.min = true; x.el.hidden = true; }
      await applyLayout(testL);
      const nw = wins.find((x) => x.key === "in:notes"), ar = area();
      log((nw && !nw.el.hidden && Math.abs(nw.w - ar.w / 3) <= 2 && nw.x === 0 ? "PASS" : "FAIL") + " arrange inner window left third w=" + (nw && nw.w) + " area=" + Math.round(ar.w));
      log("ARRANGE-PKG " + (fresh2 && fresh2.pkg));
      await wait(2500);
      log("SHOT4");

      // 1.7.0 내 컴퓨터: 첫 화면(폴더·드라이브) → 다운로드 → 하위 폴더 → 위로 → 하위 폴더까지 찾기 → 새 폴더·이름 바꾸기·복사·지우기
      await wait(1500);
      for (const x of wins) { x.min = true; x.el.hidden = true; }
      const seed = await call("fsTestSeed");
      log((S.siteV === 1 && S.desktop.includes("in:site") && [...document.querySelectorAll("#desk .dicon span")].some((e) => e.textContent === "덜누름 앱센터") ? "PASS" : "FAIL") + " desktop has 덜누름 앱센터 shortcut");
      const fw = openBuiltin("in:files");
      const fx = fw.el.querySelector(".win-body")._fx;
      await fx.ready();
      const acc = fx.st.roots && fx.st.roots.access;
      const placeNames = [...fw.el.querySelectorAll(".fx-place b")].map((b) => b.textContent);
      const drv = fw.el.querySelectorAll(".fx-drive").length;
      log((acc && acc.granted && drv >= 1 && placeNames.includes("다운로드") && S.desktop[0] === "in:files" && S.pins.includes("in:files") && fw.el.querySelector(".win-bar .ico.art svg") ? "PASS" : "FAIL") +
        " files home drives=" + drv + " places=" + placeNames.join() + " access=" + JSON.stringify(acc) + " seed=" + JSON.stringify(seed).slice(0, 200));
      const dl = (fx.st.roots.places.find((p) => p.kind === "down") || {}).path;
      await fx.go(dl);
      const names = () => [...fw.el.querySelectorAll(".fx-list .fx-n")].map((e) => e.textContent);
      const crumb = [...fw.el.querySelectorAll(".fx-crumb")].map((e) => e.textContent).join(">");
      log((names().includes("덜누름점검-받은파일.txt") && names().includes("덜누름점검폴더") && crumb.endsWith("다운로드") && fw.el.querySelector(".fx-row") ? "PASS" : "FAIL") + " files list download items=" + names().length + " crumbs=" + crumb);
      await fx.go(dl + "/덜누름점검폴더");
      const inner = names().join();
      await fx.up();
      log((inner === "안쪽" && fx.st.path === dl && fx.st.back.length >= 2 ? "PASS" : "FAIL") + " files subfolder + up inner=" + inner + " path=" + fx.st.path);
      await fx.search("깊은파일");
      const hits = [...fw.el.querySelectorAll(".fx-list .fx-row")].map((r) => r.querySelector(".fx-n").textContent + "@" + r.querySelector(".fx-loc").textContent);
      await fx.back();
      log((hits.length === 1 && hits[0].startsWith("깊은파일.txt@") && hits[0].includes("안쪽") && fx.st.path === dl && !fx.st.q ? "PASS" : "FAIL") + " files search deep hits=" + hits.join());
      const mk = await call("fsMkdir", dl, "점검 새 폴더");
      const rn = mk && mk.path ? await call("fsRename", mk.path, "점검 이름바꿈") : null;
      const cp = rn && rn.path ? await call("fsPaste", [seed.file], rn.path, false) : null;
      const inside = rn && rn.path ? await call("fsList", rn.path) : null;
      const del = rn && rn.path ? await call("fsDelete", [rn.path]) : null;
      await fx.go(dl);
      const gone = !names().includes("점검 이름바꿈") && names().includes("덜누름점검-받은파일.txt");
      log((cp && cp.ok === 1 && inside && inside.items && inside.items.length === 1 && del && del.ok === 1 && gone ? "PASS" : "FAIL") + " files ops mkdir=" + JSON.stringify(mk) + " rename=" + JSON.stringify(rn) + " copy=" + JSON.stringify(cp) + " del=" + JSON.stringify(del) + " gone=" + gone);
      const bad = await call("fsList", "/data/data");
      log((bad && bad.error ? "PASS" : "FAIL") + " files outside storage refused " + JSON.stringify(bad).slice(0, 120));
      fw.max = true; applyRect(fw); focusWin(fw);
      await wait(1500);
      log("SHOT5");
      await wait(3000);

    } catch (e) {
      log("FAIL exception " + (e && e.stack || e));
    }
    log("errors=" + errors.length + " " + errors.slice(0, 3).join(" | "));
    localStorage.removeItem("desk_test_running");
    log("DONE");
  }
})();
