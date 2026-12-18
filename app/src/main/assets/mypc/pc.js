/* 덜누름 내 컴퓨터 — PC 런처 안에 넣은 판 (PC 런처 0.8.5): 원본(deolnureum-desk 가지 pc/)에 압축(ZIP) 만들기 · 풀기를 더함
 * 0.8.7: 첫 화면 맨 위 빠른 찾기(자주 찾는 곳: 카메라 · 스크린샷 · 다운로드 · 카카오톡 · 화면 녹화 · 메신저 / 종류별: 이미지 · 동영상 · 오디오 · 문서 · 앱 설치 파일 · 압축) — 데스크 쪽은 아직 없음
 * 탐색기 본체(buildFiles)는 덜누름 데스크 1.7.0 desk.js의 "내 컴퓨터"와 같은 코드입니다. 고칠 때 두 곳을 함께 고칩니다. */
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
    if (method === "ready") return Promise.resolve({ dark: matchMedia("(prefers-color-scheme: dark)").matches, version: "미리보기" });
    if (method.startsWith("fs")) {
      const H = "/storage/emulated/0", D = H + "/Download", now = Date.now();
      const f = (n, d, s, ago) => ({ n, p: D + "/" + n, d, s, m: now - ago * 3600e3, c: d ? 3 : undefined });
      const files = [f("사진 모음", true, 0, 30), f("회의 자료", true, 0, 50), f("덜누름데스크-1.7.0.apk", false, 5242880, 1), f("견적서.pdf", false, 284000, 3), f("여행.jpg", false, 2300000, 6), f("발표.pptx", false, 1900000, 26), f("노래.mp3", false, 4100000, 70), f("메모.txt", false, 1200, 90), f("자료.zip", false, 9800000, 200)];
      if (method === "fsRoots") return Promise.resolve({ home: H, access: { granted: true, kind: "all" }, places: [["다운로드", "Download", "down"], ["문서", "Documents", "doc"], ["사진", "Pictures", "pic"], ["카메라", "DCIM", "cam"], ["음악", "Music", "music"], ["동영상", "Movies", "video"]].map(([name, d, kind]) => ({ name, path: H + "/" + d, kind })),
        drives: [{ name: "내장 저장공간", path: H, total: 512e9, free: 301e9, removable: false }, { name: "SD 카드", path: "/storage/1A2B-3C4D", total: 128e9, free: 12e9, removable: true }] });
      if (method === "fsList") return Promise.resolve({ path: args[0], items: files, canWrite: true, access: true });
      if (method === "fsRecent") return Promise.resolve({ items: files.filter((x) => !x.d).slice(0, args[0] || 12) });
      if (method === "fsQuick") return Promise.resolve({ access: true, cats: [["image", 2841], ["video", 312], ["audio", 96], ["doc", 58], ["apk", 7], ["zip", 12]].map(([key, count]) => ({ key, name: QK[key][0], count })),
        spots: [["camera", 2210, 2], ["shot", 418, 5], ["down", 134, 1], ["kakao", 527, 3], ["rec", 21, 72]].map(([key, count, ago]) => ({ key, name: { camera: "카메라", shot: "스크린샷", down: "다운로드", kakao: "카카오톡 받은 파일", rec: "화면 녹화" }[key], count, m: now - ago * 3600e3, path: key === "down" ? D : undefined })) });
      if (method === "fsCategory") return Promise.resolve({ items: files.filter((x) => !x.d) });
      if (method === "fsSearch") return Promise.resolve({ items: files.filter((x) => x.n.includes(args[1])) });
    }
    return Promise.resolve(true);
  }

  // ---------- 도우미 (데스크와 같음) ----------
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

  // ---------- 저장되는 설정 (보기 방식 · 정렬 · 숨긴 항목) ----------
  const S = {};
  try { Object.assign(S, JSON.parse(localStorage.getItem("pc_state") || "{}")); } catch (_) {}
  const save = () => { try { localStorage.setItem("pc_state", JSON.stringify(S)); } catch (_) {} };

  // ---------- 내 컴퓨터 (파일 탐색기, 1.7.0) ----------
  // 내장 저장공간 · SD 카드 · USB의 폴더와 파일을 윈도우 탐색기처럼 봅니다. 파일 읽기·옮기기는 앱 쪽(Files.java)이 합니다.
  const FX_PC = ":pc", FX_RECENT = ":recent", FX_CAT = ":cat:";
  // 빠른 찾기(0.8.7): 구글 파일 앱처럼 종류별 · 자주 쓰는 곳을 맨 위에
  const QK = {
    image: ["이미지", "#2fa36b", ["M4 5h16v14H4z", "M4 16l5-5 4 4 3-3 4 4", "M15.5 8.5h.01"]],
    video: ["동영상", "#9b51e0", ["M3 6h13v12H3z", "M16 10l5-3v10l-5-3"]],
    audio: ["오디오", "#e8801c", ["M9 18V5l11-2v13", "M6 15a3 3 0 1 0 0 6 3 3 0 0 0 0-6z", "M17 13a3 3 0 1 0 0 6 3 3 0 0 0 0-6z"]],
    doc: ["문서", "#2f6fe0", ["M6 3h8l4 4v14H6z", "M14 3v4h4", "M9 12h6", "M9 16h6"]],
    apk: ["앱 설치 파일", "#7c6cf0", ["M5 9h14v10H5z", "M8 9V7a4 4 0 0 1 8 0v2", "M9 13.5h.01", "M15 13.5h.01"]],
    zip: ["압축 파일", "#a87b3f", ["M6 3h9l4 4v14H6z", "M11 3v2h2v2h-2v2h2v2h-2", "M10.5 14h3v4h-3z"]],
    camera: ["카메라", "#3f7ff0", ["M4 8h4l2-3h4l2 3h4v12H4z", "M12 11a3 3 0 1 0 0 6 3 3 0 0 0 0-6z"]],
    shot: ["스크린샷", "#0ea5a4", ["M4 8V4h4", "M16 4h4v4", "M20 16v4h-4", "M8 20H4v-4", "M9 9h6v6H9z"]],
    down: ["다운로드", "#36b37e", ["M12 4v11", "M7 10l5 5 5-5", "M5 20h14"]],
    kakao: ["카카오톡 받은 파일", "#f2c200", ["M12 4C7 4 3 7.1 3 11c0 2.5 1.7 4.7 4.3 6L6.5 20.5l4-2.6c.5.1 1 .1 1.5.1 5 0 9-3.1 9-7s-4-7-9-7z"]],
    rec: ["화면 녹화", "#e5484d", ["M3 5h18v12H3z", "M8 21h8", "M12 17v4", "M12 8.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5z"]],
    messenger: ["메신저 받은 파일", "#2aa3e0", ["M21 4L3 11l6 2 2 6 3-4 5 4z", "M9 13l12-9"]],
  };
  const QK_GRID = ["image", "video", "camera", "shot", "kakao", "rec", "messenger"]; // 사진 · 영상처럼 큰 그림으로 보는 곳
  const qkKey = (p) => p.slice(FX_CAT.length);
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
  function fxAgo(t) {
    const m = Math.round((Date.now() - t) / 60000);
    if (m < 1) return "방금 새 파일"; if (m < 60) return m + "분 전 새 파일"; if (m < 1440) return Math.round(m / 60) + "시간 전 새 파일";
    const d = Math.round(m / 1440); return d < 30 ? d + "일 전 새 파일" : "";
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
    zip: ["M6 3h9l4 4v14H6z", "M11 3v2h2v2h-2v2h2v2h-2", "M10.5 14h3v4h-3z"],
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
      if (p.startsWith(FX_CAT)) return (QK[qkKey(p)] || ["파일"])[0];
      const pl = places().find((x) => x.path === p); if (pl) return pl.name;
      const dr = drives().find((x) => x.path === p); if (dr) return dr.name;
      return p.split("/").pop() || p;
    }
    function crumbs(p) {
      const out = [[FX_PC, "내 컴퓨터"]];
      if (p === FX_PC) return out;
      if (p === FX_RECENT) return out.concat([[FX_RECENT, "최근 파일"]]);
      if (p.startsWith(FX_CAT)) return out.concat([[p, nameOf(p)]]);
      const dr = drives().slice().sort((a, b) => b.path.length - a.path.length).find((x) => p === x.path || p.startsWith(x.path + "/"));
      if (!dr) { let acc = ""; for (const s of p.split("/").filter(Boolean)) { acc += "/" + s; out.push([acc, s]); } return out; }
      out.push([dr.path, dr.name]);
      let acc = dr.path;
      for (const s of p.slice(dr.path.length).split("/").filter(Boolean)) { acc += "/" + s; out.push([acc, nameOf(acc)]); }
      return out;
    }
    const real = () => st.path !== FX_PC && st.path !== FX_RECENT && !st.path.startsWith(FX_CAT) && !st.q;
    const virt = () => st.path === FX_RECENT || st.path.startsWith(FX_CAT);
    const bigView = () => P.view === "icons" || (!st.q && st.path.startsWith(FX_CAT) && QK_GRID.includes(qkKey(st.path)) && P.catIcons !== false);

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
      const qk = st.quick || { cats: [], spots: [] };
      if (qk.spots.length || qk.cats.length) nav.append(h("small", { class: "fx-nhead", text: "빠른 찾기" }));
      for (const sp of qk.spots) row(sp.path && sp.key === "down" ? sp.path : FX_CAT + sp.key, sp.name, tint(h("i", { class: "fx-pi" }, svg(QK[sp.key][2])), "--c", QK[sp.key][1]), " sub");
      for (const ct of qk.cats) row(FX_CAT + ct.key, ct.name, tint(h("i", { class: "fx-pi" }, svg(QK[ct.key][2])), "--c", QK[ct.key][1]), " sub");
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
      if (virt() || drives().some((d) => d.path === st.path) || !st.path.includes("/", 1)) return go(FX_PC);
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
        if (!st.quick || st.path === FX_PC) { const q = await call("fsQuick"); if (q && !q.error) st.quick = q; }
        if (my !== st.token) return;
        drawAddr(); drawNav();
        if (st.path === FX_PC) return drawPc(my);
        let r;
        if (st.q) r = await call("fsSearch", st.searchBase, st.q, 500);
        else if (st.path === FX_RECENT) r = await call("fsRecent", 60);
        else if (st.path.startsWith(FX_CAT)) r = await call("fsCategory", qkKey(st.path), 800);
        else r = await call("fsList", st.path);
        if (my !== st.token) return;
        if (!r || r.error) { st.items = []; main.append(h("div", { class: "fx-empty", text: (r && r.error) || "읽지 못했습니다" })); stat.textContent = ""; return; }
        st.items = r.items || [];
        st.where = st.q || virt() ? "loc" : "";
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
      // 빠른 찾기: 자주 쓰는 곳(카메라 · 스크린샷 · 다운로드 · 카카오톡 …)과 종류별(이미지 · 동영상 …)을 맨 위에
      const qk = st.quick || { cats: [], spots: [] };
      const qcard = (key, name, count, sub, target) => h("button", { class: "fx-qk", onclick: () => go(target), "data-key": key, title: name },
        tint(h("i", { class: "fx-qi" }, svg(QK[key][2])), "--c", QK[key][1]),
        h("span", { class: "fx-ql" }, h("b", { text: name }), h("small", { text: sub })));
      const cnt = (n) => n > 0 ? n.toLocaleString() + "개" : n === 0 ? "비어 있음" : "";
      if (qk.spots.length) {
        const box = h("div", { class: "fx-qks spots" });
        for (const sp of qk.spots) box.append(qcard(sp.key, sp.name, sp.count, sp.m ? cnt(sp.count) + " · " + fxAgo(sp.m) : cnt(sp.count), sp.key === "down" && sp.path ? sp.path : FX_CAT + sp.key));
        main.append(sec("자주 찾는 곳"), box);
      }
      if (qk.cats.length) {
        const box = h("div", { class: "fx-qks cats" });
        for (const ct of qk.cats) box.append(qcard(ct.key, ct.name, ct.count, cnt(ct.count), FX_CAT + ct.key));
        main.append(sec("종류별로 보기"), box);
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
      if (virt() && !st.q && P.sort === "name") return list.sort((a, b) => b.m - a.m);
      return list.sort((a, b) => (a.d !== b.d ? (a.d ? -1 : 1) : dir * by(a, b)));
    }
    function locOf(p) { const parent = p.slice(0, p.lastIndexOf("/")); return crumbs(parent).slice(1).map((x) => x[1]).join(" › ") || parent; }
    function rowEl(it, i, compact) {
      const icons = bigView() && !compact;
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
      const icons = bigView();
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
    const isZip = (it) => it && !it.d && /\.zip$/i.test(it.n);
    async function openItem(it, choose) {
      if (!it) return;
      if (it.d) return go(it.p);
      if (!choose && isZip(it)) { // ZIP을 열면: 풀기를 먼저 물음 (다른 앱으로는 '연결 프로그램…')
        const ok = await ask({ title: "압축 풀기", text: "'" + it.n + "'을(를) 같은 이름의 폴더에 풀까요?\n다른 앱으로 열려면 오른쪽 클릭(길게 누르기) → 연결 프로그램을 고르세요.", ok: "압축 풀기" });
        if (ok) doUnzip(it, false);
        return;
      }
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
    // ---- 압축 (ZIP) ----
    const dirOf = (p) => p.slice(0, p.lastIndexOf("/"));
    async function doZip() {
      const s = selItems(); if (!s.length) return;
      const dest = real() ? st.path : dirOf(s[0].p);
      const def = s.length === 1 ? s[0].n.replace(/\.[^.\/]+$/, (m) => (s[0].d ? m : "")) : "압축";
      const n = await ask({ title: "압축하기 (ZIP)", value: def, ok: "압축", stem: true });
      if (n == null) return;
      stat.textContent = "압축하는 중…";
      const r = await call("fsZip", s.map((x) => x.p), dest, n);
      if (!r || r.error) { await load(); return toast((r && r.error) || "압축하지 못했습니다"); }
      toast("'" + r.name + "' 만들었습니다 · 파일 " + r.count + "개, " + fxSize(r.size));
      if (real() && st.path === dest) { await load(); const i = st.view.findIndex((x) => x.p === r.path); if (i >= 0) pick(i); }
      else go(dest);
    }
    async function doUnzip(it, here) {
      it = it || selItems()[0]; if (!isZip(it)) return;
      stat.textContent = "압축을 푸는 중…";
      const r = await call("fsUnzip", it.p, dirOf(it.p), !!here);
      if (!r || r.error) { await load(); return toast((r && r.error) || "압축을 풀지 못했습니다"); }
      toast("파일 " + r.count + "개를 풀었습니다" + (r.skipped ? " (" + r.skipped + "개는 안전하지 않은 위치라 건너뜀)" : ""));
      if (here) { if (real()) load(); else go(dirOf(it.p)); }
      else go(r.path);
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
        one && isZip(s[0]) ? b(FXI.zip, "압축 풀기", () => doUnzip(s[0], false), true, "lbl") : b(FXI.zip, "압축", doZip, any && !st.denied, "lbl"),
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
      c.append(h("hr"), menuItem("압축하기 (ZIP)", FXI.zip, doZip));
      if (one && isZip(it)) c.append(menuItem("압축 풀기 (새 폴더에)", FXI.zip, () => doUnzip(it, false)), menuItem("여기에 압축 풀기", FXI.zip, () => doUnzip(it, true)));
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


  // ---------- 앱 화면 ----------
  // 탐색기가 창(w) 안에 있다고 여기도록 작은 틀을 줌: 제목은 문서 제목으로, 자판 · 뒤로 가기 · 다시 띄움은 아래에서 넘겨줌
  const titleEl = h("span", { class: "win-title", hidden: "" });
  const w = { el: h("div", { class: "pc-win" }, titleEl), onkey: null, onback: null, onresume: null };
  const body = h("div", { class: "win-body" });
  w.el.append(body);
  document.body.prepend(w.el);
  new MutationObserver(() => { document.title = titleEl.textContent ? titleEl.textContent + " - 덜누름 내 컴퓨터" : "덜누름 내 컴퓨터"; }).observe(titleEl, { childList: true, characterData: true, subtree: true });

  const params = new URLSearchParams(location.search);
  function theme(dark) { document.body.classList.toggle("light", !dark); }
  const mq = matchMedia("(prefers-color-scheme: dark)");
  theme(mq.matches);
  if (mq.addEventListener) mq.addEventListener("change", () => theme(mq.matches));

  buildFiles(body, w);
  const fx = body._fx;
  async function openTo(to) {
    await fx.ready();
    if (to === "recent") return fx.go(":recent");
    if (to === "down") { const d = fx.st.roots && (fx.st.roots.places || []).find((p) => p.kind === "down"); if (d) return fx.go(d.path); }
  }

  function onPush(what, data) {
    if (what === "back") {
      if (!$("ctx").hidden) { $("ctx").hidden = true; return; }
      if (w.onback && w.onback()) return;
      call("exit");
    } else if (what === "resume") { if (w.onresume) w.onresume(); }
    else if (what === "theme") theme(mq.matches);
    else if (what === "open" && data) openTo(data.to);
  }

  document.addEventListener("keydown", (e) => {
    if (!$("ctx").hidden && e.key === "Escape") { $("ctx").hidden = true; e.preventDefault(); return; }
    if (w.onkey && w.onkey(e)) return;
  });
  document.addEventListener("pointerdown", (e) => { const c = $("ctx"); if (!c.hidden && !c.contains(e.target)) c.hidden = true; }, true);
  addEventListener("resize", () => { $("ctx").hidden = true; });
  document.addEventListener("contextmenu", (e) => { if (!e.defaultPrevented && !e.target.closest("input")) e.preventDefault(); });

  const errors = [];
  addEventListener("error", (e) => { errors.push(String(e.message)); log("오류 " + e.message + " @" + e.lineno); });

  call("ready").then((r) => {
    if (r && typeof r.dark === "boolean") theme(r.dark);
    if (params.get("open")) openTo(params.get("open"));
    if (params.has("selftest")) selftest();
  });

  // ---------- 자동 점검 (시험용 빌드에서만 앱이 ?selftest로 엶) ----------
  const wait = (ms) => new Promise((r) => setTimeout(r, ms));
  async function selftest() {
    try {
      const seed = await call("fsTestSeed");
      await fx.ready();
      const acc = fx.st.roots && fx.st.roots.access;
      const placeNames = [...document.querySelectorAll(".fx-place b")].map((b) => b.textContent);
      const drv = document.querySelectorAll(".fx-drive").length;
      log((acc && acc.granted && drv >= 1 && placeNames.includes("다운로드") && document.title.startsWith("내 컴퓨터") && document.querySelector(".fx-nav .fx-nitem.on") ? "PASS" : "FAIL") +
        " pc home drives=" + drv + " places=" + placeNames.join() + " title=" + document.title + " access=" + JSON.stringify(acc) + " seed=" + JSON.stringify(seed).slice(0, 160));
      const qks = [...document.querySelectorAll(".fx-qk")].map((b) => b.dataset.key);
      log((qks.includes("down") && qks.includes("image") && qks.includes("video") ? "PASS" : "FAIL") + " quick=" + qks.join());
      await wait(1200);
      log("SHOT-HOME");
      await wait(2500);
      const dl = (fx.st.roots.places.find((p) => p.kind === "down") || {}).path;
      await fx.go(dl);
      const names = () => [...document.querySelectorAll(".fx-list .fx-n")].map((e) => e.textContent);
      const crumb = [...document.querySelectorAll(".fx-crumb")].map((e) => e.textContent).join(">");
      log((names().includes("덜누름점검-받은파일.txt") && names().includes("덜누름점검폴더") && /(^|>)내장 저장공간>다운로드$/.test(crumb) ? "PASS" : "FAIL") + " pc list download items=" + names().length + " crumbs=" + crumb);
      await fx.go(dl + "/덜누름점검폴더");
      const inner = names().join();
      await fx.up();
      log((inner === "안쪽" && fx.st.path === dl && fx.st.back.length >= 2 ? "PASS" : "FAIL") + " pc subfolder + up inner=" + inner + " path=" + fx.st.path);
      await fx.search("깊은파일");
      const hits = [...document.querySelectorAll(".fx-list .fx-row")].map((r) => r.querySelector(".fx-n").textContent + "@" + r.querySelector(".fx-loc").textContent);
      log((hits.length === 1 && hits[0].startsWith("깊은파일.txt@") && hits[0].includes("안쪽") ? "PASS" : "FAIL") + " pc search deep hits=" + hits.join());
      // 뒤로 가기 단추(안드로이드): 찾기 → 다운로드 → 하위 폴더 순으로 되돌아가고, 앱은 닫히지 않음
      onPush("back");
      await fx.ready();
      log((fx.st.path === dl && !fx.st.q ? "PASS" : "FAIL") + " pc back button leaves search path=" + fx.st.path);
      const mk = await call("fsMkdir", dl, "점검 새 폴더");
      const rn = mk && mk.path ? await call("fsRename", mk.path, "점검 이름바꿈") : null;
      const cp = rn && rn.path ? await call("fsPaste", [seed.file], rn.path, false) : null;
      const inside = rn && rn.path ? await call("fsList", rn.path) : null;
      const del = rn && rn.path ? await call("fsDelete", [rn.path]) : null;
      await fx.go(dl);
      const gone = !names().includes("점검 이름바꿈") && names().includes("덜누름점검-받은파일.txt");
      log((cp && cp.ok === 1 && inside && inside.items && inside.items.length === 1 && del && del.ok === 1 && gone ? "PASS" : "FAIL") + " pc ops mkdir=" + JSON.stringify(mk) + " rename=" + JSON.stringify(rn) + " copy=" + JSON.stringify(cp) + " del=" + JSON.stringify(del) + " gone=" + gone);
      // 압축: 폴더 + 파일 → ZIP, 새 폴더에 풀기, 여기에 풀기(같은 이름이면 (2)), 한글 윈도우(CP949) ZIP, 폴더 밖으로 나가는 이름은 막기
      const z = await call("fsZip", [dl + "/덜누름점검폴더", seed.file], dl, "점검 압축");
      const uz = z && z.path ? await call("fsUnzip", z.path, dl, false) : null;
      const inUz = uz && uz.path ? await call("fsList", uz.path) : null;
      const deep = uz && uz.path ? await call("fsList", uz.path + "/덜누름점검폴더/안쪽") : null;
      const uz2 = z && z.path ? await call("fsUnzip", z.path, dl, false) : null;
      log((z && z.ok && z.count === 2 && /점검 압축\.zip$/.test(z.path) && uz && uz.count === 2 && inUz && inUz.items.length === 2 && deep && deep.items.length === 1 && deep.items[0].n === "깊은파일.txt"
        && uz2 && /점검 압축 \(2\)$/.test(uz2.path) ? "PASS" : "FAIL") + " pc zip + unzip zip=" + JSON.stringify(z) + " unzip=" + JSON.stringify(uz) + " again=" + JSON.stringify(uz2 && uz2.path));
      const cp9 = seed.cp949 ? await call("fsUnzip", seed.cp949, dl, false) : null;
      const cpIn = cp9 && cp9.path ? await call("fsList", cp9.path + "/한글폴더") : null;
      log((cp9 && cp9.count === 1 && cpIn && cpIn.items && cpIn.items.length === 1 && cpIn.items[0].n === "문서.txt" ? "PASS" : "FAIL") + " pc unzip windows korean names " + JSON.stringify(cp9) + " " + JSON.stringify(cpIn && cpIn.items && cpIn.items.map((x) => x.n)));
      const ev = seed.evil ? await call("fsUnzip", seed.evil, dl, false) : null;
      const escaped = await call("fsList", dl.slice(0, dl.lastIndexOf("/")));
      log((ev && ev.count === 1 && ev.skipped === 1 && escaped && !(escaped.items || []).some((x) => x.n === "밖으로.txt") ? "PASS" : "FAIL") + " pc unzip blocks ../ " + JSON.stringify(ev));
      const bad = await call("fsList", "/data/data");
      log((bad && bad.error ? "PASS" : "FAIL") + " pc outside storage refused " + JSON.stringify(bad).slice(0, 120));
      // 오른쪽 누름 메뉴가 화면 안에 열리는지
      await fx.go(dl);
      const row = document.querySelector(".fx-list .fx-row");
      row.dispatchEvent(new MouseEvent("contextmenu", { bubbles: true, cancelable: true, clientX: 200, clientY: 200 }));
      const c = $("ctx"), cr = c.getBoundingClientRect();
      const items = [...c.querySelectorAll("button span")].map((s) => s.textContent);
      log((!c.hidden && cr.width > 100 && cr.right <= innerWidth && items.includes("삭제") && items.includes("이름 바꾸기") && items.includes("압축하기 (ZIP)") ? "PASS" : "FAIL") + " pc context menu items=" + items.join());
      c.hidden = true;
      await wait(1200);
      log("SHOT-LIST");
      await wait(2500);
    } catch (e) {
      log("FAIL exception " + (e && e.stack || e));
    }
    log("errors=" + errors.length + " " + errors.slice(0, 3).join(" | "));
    log("DONE");
  }
})();
