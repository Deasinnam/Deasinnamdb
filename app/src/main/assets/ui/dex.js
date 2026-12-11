/* 덜누름 PC 런처 화면: 바탕화면 아이콘 · 작업 표시줄 · 앱 서랍 · 메뉴 · 런처 설정.
 * 기기 일(앱 띄우기 · 창 목록 · 시스템 설정)은 Android.* (MainActivity.Bridge) 가 맡습니다. */
(function () {
  "use strict";
  var A = window.Android || null;
  var $ = function (id) { return document.getElementById(id); };
  var BAR0 = 48;                                 // 작업 표시줄 높이(CSS 픽셀) — 창 자리 계산에 씀
  var SELFTEST = /selftest=1/.test(location.search);
  function log(s) { if (A) A.log(s); else console.log(s); }
  function J(s, d) { try { return JSON.parse(s); } catch (e) { return d; } }
  function esc(s) { return String(s == null ? "" : s).replace(/[&<>"]/g, function (c) { return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c]; }); }
  function icon(a) { return "https://dex.local/icon?p=" + encodeURIComponent(a.pkg) + "&c=" + encodeURIComponent(a.cls || ""); }
  function key(a) { return a.pkg + "/" + a.cls; }
  function load(k, d) { var v = A ? A.load(k) : localStorage.getItem(k); return v ? J(v, d) : d; }
  function save(k, v) { var s = JSON.stringify(v); if (A) A.save(k, s); else localStorage.setItem(k, s); }

  window.Dex = window.Dex || {};
  var waits = {}, seq = 0;
  /** 뒤에서 끝나는 일(Shizuku 명령)을 기다림 */
  function call(fn) {
    var args = Array.prototype.slice.call(arguments, 1);
    return new Promise(function (resolve) {
      if (!A) { resolve(null); return; }
      var id = "r" + (++seq);
      waits[id] = resolve;
      A[fn].apply(A, [id].concat(args));
      setTimeout(function () { if (waits[id]) { delete waits[id]; resolve(null); } }, 8000);
    });
  }
  Dex.reply = function (id, json) { var w = waits[id]; delete waits[id]; if (w) w(J(json, null)); };

  var info = {}, apps = [], byKey = {}, running = [];
  var pins = { bar: null, desk: null };
  // 바탕화면: kind = w1~w4(기본 색) · photo(내 사진) · system(안드로이드 배경화면), fit = 사진 맞춤, dim = 어둡게
  var wall = (function () { var w = load("wall", "w1"); return typeof w === "string" ? { kind: w, fit: false, dim: 0, v: 0 } : w; })();
  // 런처 화면 크기 (Shizuku 없이). 기본은 PC처럼 촘촘하게 0.8
  var zoom = +load("zoom2", 0.8) || 0.8;
  var dens = null;                                // 화면 해상도 정보 (Shizuku)
  function barPx() { return Math.round(BAR0 * zoom); }
  // CSS zoom을 쓰면 vw · vh가 화면과 어긋나서, 실제 화면 크기를 --vw · --vh로 직접 넣음
  function applyZoom() {
    var r = document.documentElement;
    r.style.zoom = zoom === 1 ? "" : String(zoom);
    r.style.setProperty("--vw", (innerWidth / zoom / 100) + "px");
    r.style.setProperty("--vh", (innerHeight / zoom / 100) + "px");
  }
  window.addEventListener("resize", function () { applyZoom(); });

  function toast(t) { var e = $("toast"); e.textContent = t; e.hidden = false; clearTimeout(toast.t); toast.t = setTimeout(function () { e.hidden = true; }, 2800); }

  /* ───────── 처음 고정할 앱 (있는 것만) ───────── */
  var PREFER = [
    ["com.android.settings"],
    ["com.android.chrome", "com.daesinnam.browser", "org.mozilla.firefox", "com.microsoft.emmx", "com.sec.android.app.sbrowser", "com.android.browser"],
    ["com.google.android.documentsui", "com.google.android.apps.nbu.files", "com.android.fileexplorer", "com.mi.android.globalFileexplorer", "com.coloros.filemanager", "com.huawei.filemanager", "com.lenovo.FileBrowser2"],
    ["com.google.android.apps.photos", "com.android.gallery3d", "com.miui.gallery", "com.coloros.gallery3d"],
    ["com.google.android.youtube"], ["com.google.android.gm"], ["com.google.android.calendar", "com.android.calendar"],
    ["com.daesinnam.work"], ["com.daesinnam.localai"], ["com.daesinnam.game"]
  ];
  function defaults(n) {
    var out = [];
    PREFER.forEach(function (group) {
      for (var i = 0; i < group.length; i++) {
        var a = apps.filter(function (x) { return x.pkg === group[i]; })[0];
        if (a) { out.push(key(a)); break; }
      }
    });
    for (var i = 0; out.length < n && i < apps.length; i++) if (out.indexOf(key(apps[i])) < 0) out.push(key(apps[i]));
    return out.slice(0, n);
  }

  /* ───────── 그리기 ───────── */
  function loadAll() {
    info = A ? J(A.info(), {}) : { display: 0, displays: [{ id: 0, main: true, here: true, w: 2560, h: 1600 }], freeform: false, settings: {}, shizuku: {}, sdk: 34 };
    apps = A ? J(A.apps(), []) : [];
    byKey = {}; apps.forEach(function (a) { byKey[key(a)] = a; });
    pins.bar = load("pinsBar", null) || defaults(6);
    // 내 컴퓨터를 작업 표시줄 맨 앞에 한 번 넣음 (빼면 다시 안 생김)
    var myk = A && A.myPcKey ? A.myPcKey() : null;
    if (myk && byKey[myk] && !load("mypcBar", false)) { if (pins.bar.indexOf(myk) < 0) pins.bar.unshift(myk); save("pinsBar", pins.bar); save("mypcBar", true); }
    pins.desk = load("pinsDesk", null) || defaults(10);
    pins.bar = pins.bar.filter(function (k) { return byKey[k]; });
    pins.desk = pins.desk.filter(function (k) { return byKey[k]; });
    applyWall();
    renderDesk(); renderBar(); renderDrawer(); renderMonitor(); renderHint(); status();
  }
  function renderDesk() {
    if (window.WIN && WIN.renderDesk) { WIN.renderDesk(); return; }
    $("icons").innerHTML = pins.desk.map(function (k, i) {
      var a = byKey[k];
      return '<li><button type="button" data-k="' + esc(k) + '" data-src="desk"><img src="' + icon(a) + '" alt=""><span>' + esc(a.label) + "</span></button></li>";
    }).join("");
  }
  function renderBar() {
    var html = [];
    var runKeys = {};
    running.forEach(function (t) { runKeys[t.pkg] = t; });
    pins.bar.forEach(function (k) {
      var a = byKey[k], t = runKeys[a.pkg];
      html.push('<li><button type="button" class="' + (t ? "run" + (t.visible ? " front" : "") : "") + '" data-k="' + esc(k) + '" data-src="bar"' + (t ? ' data-task="' + t.task + '"' : "") + ' aria-label="' + esc(a.label) + (t ? " (열림)" : "") + '"><img src="' + icon(a) + '" alt=""></button></li>');
    });
    running.forEach(function (t) {
      if (pins.bar.some(function (k) { return byKey[k] && byKey[k].pkg === t.pkg; })) return;
      var a = { pkg: t.pkg, cls: t.cls, label: t.label };
      html.push('<li><button type="button" class="run' + (t.visible ? " front" : "") + '" data-k="' + esc(key(a)) + '" data-src="task" data-task="' + t.task + '" aria-label="' + esc(t.label) + ' (열림)"><img src="' + icon(a) + '" alt=""></button></li>');
    });
    $("tasks").innerHTML = html.join("");
    if (window.WIN && WIN.afterBar) WIN.afterBar();
  }
  function renderDrawer() {
    var q = $("search").value.trim().toLowerCase();
    var list = apps.filter(function (a) { return !q || a.label.toLowerCase().indexOf(q) >= 0 || a.pkg.indexOf(q) >= 0; });
    $("appGrid").innerHTML = list.map(function (a) {
      return '<li><button type="button" data-k="' + esc(key(a)) + '" data-src="drawer"><img src="' + icon(a) + '" alt="" loading="lazy"><span>' + esc(a.label) + "</span></button></li>";
    }).join("");
    $("appCount").textContent = "앱 " + list.length + "개" + (q ? " · '" + q + "' 검색" : "");
  }
  function others() { return (info.displays || []).filter(function (d) { return !d.here; }); }
  function renderMonitor() {
    var o = others();
    $("monitorBtn").hidden = !o.length;
    var tv = o.some(function (d) { return d.tv; }) || (info.displays || []).some(function (d) { return d.here && d.tv; });
    $("monitorLabel").textContent = tv ? (info.monitor ? "TV 화면" : "TV 연결됨") : info.monitor ? "모니터 화면" : "모니터 연결됨";
    $("tvBtn").classList.toggle("on", tv);
  }
  function renderHint() {
    var h = $("hint");
    var noBar = !info.a11y && !info.overlay;
    var need = noBar || !info.freeform || (!info.monitor && !info.defaultHome);
    if (!need || load("hintOff", false) || info.monitor) { h.hidden = true; return; }
    h.hidden = false;
    h.innerHTML = '<button type="button" class="hint-x" data-act="hintOff" aria-label="닫기">✕</button><b>PC 런처를 켜 볼까요?</b><br>' + (!info.freeform ? "이 태블릿은 아직 앱을 <b>창</b>으로 띄울 수 없어요. " : "") +
      (noBar ? "전체 화면 앱 위에 <b>최소화 · 창으로 · 닫기 막대</b>를 띄우려면 <b>다른 앱 위에 표시</b>를 허용해 주세요. " : "") +
      (!info.defaultHome ? "덜누름 PC 런처를 <b>홈 앱</b>으로 고르면 홈 단추를 눌렀을 때 바로 이 화면이 나와요. " : "") +
      '<div class="btns" style="margin-top:10px">' + (noBar ? '<button type="button" class="btn primary" data-act="overlay">창 막대 켜기</button>' : "") +
      '<button type="button" class="btn' + (noBar ? "" : " primary") + '" data-act="setup">런처 설정 열기</button><button type="button" class="btn" data-act="hintOff">다음에</button></div>';
  }
  function clock() {
    var d = new Date();
    $("time").textContent = d.toLocaleTimeString("ko-KR", { hour: "numeric", minute: "2-digit" });
    $("date").textContent = d.toLocaleDateString("ko-KR", { month: "long", day: "numeric", weekday: "short" });
  }
  function status() {
    var s = A ? J(A.status(), {}) : { battery: 76, wifi: true, online: true };
    var p = s.battery == null ? -1 : s.battery;
    $("batIcon").innerHTML = '<i style="width:' + Math.max(0, Math.min(100, p)) * 0.17 + 'px"></i>';
    $("batIcon").className = "bat" + (s.charging ? " chg" : "");
    $("batText").textContent = p >= 0 ? p + "%" : "";
    $("netIcon").innerHTML = s.wifi ? '<svg viewBox="0 0 24 24"><path d="M2 9a15 15 0 0 1 20 0M5 12.5a10 10 0 0 1 14 0M8.5 16a5 5 0 0 1 7 0" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"/><circle cx="12" cy="19" r="1.4" fill="currentColor"/></svg>'
      : s.online ? '<svg viewBox="0 0 24 24"><path d="M4 20h3v-4H4zM10 20h3v-8h-3zM16 20h3V8h-3z" fill="currentColor"/></svg>'
      : '<svg viewBox="0 0 24 24"><path d="M4 4l16 16M2 9a15 15 0 0 1 6-3.3M22 9a15 15 0 0 0-9.5-3.9" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"/></svg>';
  }

  /* ───────── 열린 창 (Shizuku가 허락됐을 때) ───────── */
  var polling = false, lastLaunch = {};
  async function pollTasks() {
    if (polling || !(info.shizuku && info.shizuku.granted) || document.hidden) return;
    polling = true;
    var t = await call("tasks");
    polling = false;
    if (t) { running = t; renderBar(); }
  }

  /* ───────── 앱 열기 ───────── */
  function openApp(a, mode, where) {
    mode = mode || (info.freeform ? "window" : "full");
    var r = A ? J(A.launch(a.pkg, a.cls, mode, where || "here", barPx()), {}) : { ok: true };
    log("LAUNCH " + a.pkg + " " + JSON.stringify(r));
    if (window.WIN && WIN.onLaunch && r && r.ok !== false) WIN.onLaunch(a, mode);
    if (mode === "window" && (!where || where === "here")) lastLaunch = r || {};
    if (r && r.ok === false) toast("열지 못했어요: " + a.label);
    else if (mode !== "full" && r && !r.freeform && !load("ffWarned", false)) {
      toast("창 모드가 꺼져 있어 전체 화면으로 열었어요 · 런처 설정에서 켤 수 있어요");
      save("ffWarned", true);
    }
    closeAll();
    setTimeout(pollTasks, 1200);
  }

  /* ───────── 메뉴 ───────── */
  function menu(x, y, title, items) {
    var m = $("menu");
    m.innerHTML = (title ? '<div class="mt">' + esc(title) + "</div>" : "") + items.map(function (it, i) {
      if (it === "-") return "<hr>";
      return '<button type="button" role="menuitem" data-i="' + i + '"' + (it.off ? " disabled" : "") + "><i>" + (it.ic || "") + "</i>" + esc(it.t) + "</button>";
    }).join("");
    m.hidden = false;
    var w = m.offsetWidth, h = m.offsetHeight;
    // 화면 크기(zoom)를 줄였으면 좌표도 그만큼 나눠서
    var zx = x / zoom, zy = y / zoom, W = innerWidth / zoom, H = innerHeight / zoom;
    m.style.left = Math.max(6, Math.min(zx, W - w - 6)) + "px";
    m.style.top = Math.max(6, Math.min(zy, H - h - 6)) + "px";
    m.onclick = function (e) {
      var b = e.target.closest("button[data-i]"); if (!b) return;
      var it = items[+b.getAttribute("data-i")]; m.hidden = true; if (it && it.fn) it.fn();
    };
    var f = m.querySelector("button:not([disabled])"); if (f) f.focus();
  }
  function appMenu(k, src, x, y, task) {
    var a = byKey[k] || (function () { var p = k.split("/"); return { pkg: p[0], cls: p[1], label: p[0] }; })();
    var onBar = pins.bar.indexOf(k) >= 0, onDesk = pins.desk.indexOf(k) >= 0, other = others()[0];
    var ff = info.freeform;
    var items = [
      { t: "창으로 열기", ic: "▢", off: !ff, fn: function () { openApp(a, "window"); } },
      { t: "전체 화면으로 열기", ic: "⛶", fn: function () { openApp(a, "full"); } },
      { t: "왼쪽 절반에", ic: "◧", off: !ff, fn: function () { openApp(a, "left"); } },
      { t: "오른쪽 절반에", ic: "◨", off: !ff, fn: function () { openApp(a, "right"); } }
    ];
    if (other) items.push({ t: info.monitor ? "태블릿 화면에서 열기" : "모니터에서 열기", ic: "⇱", fn: function () { openApp(a, ff ? "max" : "full", "other"); } });
    if (task != null && info.shizuku && info.shizuku.granted) {
      items.push("-");
      items.push({ t: "이 창: 왼쪽 절반", ic: "◧", fn: function () { taskDo(task, "left"); } });
      items.push({ t: "이 창: 오른쪽 절반", ic: "◨", fn: function () { taskDo(task, "right"); } });
      items.push({ t: "이 창: 꽉 채우기", ic: "□", fn: function () { taskDo(task, "max"); } });
      items.push({ t: "이 창: 크게", ic: "▣", fn: function () { taskDo(task, "big"); } });
      items.push({ t: "이 창: 보통 (가운데)", ic: "▢", fn: function () { taskDo(task, "center"); } });
      items.push({ t: "이 창: 작게", ic: "▫", fn: function () { taskDo(task, "small"); } });
      items.push({ t: "이 창 닫기", ic: "✕", fn: function () { taskDo(task, "close"); } });
    }
    if (byKey[k]) {
      items.push("-");
      items.push({ t: onBar ? "작업 표시줄에서 고정 해제" : "작업 표시줄에 고정", ic: "•", fn: function () { toggle("bar", k); } });
      items.push({ t: onDesk ? "바탕화면에서 빼기" : "바탕화면에 추가", ic: "•", fn: function () { toggle("desk", k); } });
      items.push({ t: "앱 정보", ic: "i", fn: function () { if (A) A.appInfo(a.pkg); } });
      if (!a.sys) items.push({ t: "제거", ic: "⌫", fn: function () { if (A) A.uninstall(a.pkg); } });
    }
    if (window.WIN && WIN.extraItems) items = items.concat(WIN.extraItems(k, src, a, task));
    menu(x, y, a.label, items);
  }
  /** 작업 표시줄에서 앞에 떠 있는 창을 누르면: 창 위치 · 크기 바꾸기 */
  function windowMenu(task, k, x, y) {
    var a = byKey[k] || { label: k.split("/")[0] };
    menu(x, y, a.label + " 창 조정", [
      { t: "왼쪽 절반", ic: "◧", fn: function () { taskDo(task, "left"); } },
      { t: "오른쪽 절반", ic: "◨", fn: function () { taskDo(task, "right"); } },
      { t: "꽉 채우기", ic: "□", fn: function () { taskDo(task, "max"); } },
      { t: "크게", ic: "▣", fn: function () { taskDo(task, "big"); } },
      { t: "보통 (가운데)", ic: "▢", fn: function () { taskDo(task, "center"); } },
      { t: "작게", ic: "▫", fn: function () { taskDo(task, "small"); } },
      "-",
      { t: "창 닫기", ic: "✕", fn: function () { taskDo(task, "close"); } }
    ]);
  }
  async function taskDo(task, action) {
    var r = await call("taskAction", task, action, barPx());
    if (!r || !r.ok) toast("창을 옮기지 못했어요" + (r && r.need === "shizuku" ? " · Shizuku 연결이 필요해요" : ""));
    setTimeout(pollTasks, 600);
  }
  function toggle(where, k) {
    var list = pins[where], i = list.indexOf(k);
    if (i >= 0) list.splice(i, 1); else list.push(k);
    save(where === "bar" ? "pinsBar" : "pinsDesk", list);
    renderDesk(); renderBar();
  }
  function deskMenu(x, y) {
    menu(x, y, "바탕화면", (window.WIN && WIN.deskItems ? WIN.deskItems() : []).concat([
      { t: "내 사진으로 바탕화면 바꾸기", ic: "🖼", fn: pickPhoto },
      { t: "안드로이드 배경화면 쓰기", ic: wall.kind === "system" ? "✓" : "", fn: function () { setWall({ kind: "system" }); } },
      { t: "배경: 남색", ic: wall.kind === "w1" ? "✓" : "", fn: function () { setWall({ kind: "w1" }); } },
      { t: "배경: 노을", ic: wall.kind === "w2" ? "✓" : "", fn: function () { setWall({ kind: "w2" }); } },
      { t: "배경: 숲", ic: wall.kind === "w3" ? "✓" : "", fn: function () { setWall({ kind: "w3" }); } },
      { t: "배경: 회색", ic: wall.kind === "w4" ? "✓" : "", fn: function () { setWall({ kind: "w4" }); } },
      { t: "바탕화면 꾸미기…", ic: "✎", fn: openSetup },
      "-",
      { t: "런처 설정", ic: "⚙", fn: openSetup },
      { t: "안드로이드 설정", ic: "⚙", fn: function () { if (A) A.openSettings(); } }
    ]));
  }
  function applyWall() {
    var k = wall.kind;
    if (k === "photo" && !(A ? A.hasWallPhoto() : wall.v)) k = wall.kind = "w1";
    var el = $("wall");
    el.className = (k === "w1" ? "" : k) + (k === "photo" && wall.fit ? " fit" : "");
    document.documentElement.style.setProperty("--wallimg", 'url("https://dex.local/wall?v=' + (wall.v || 0) + '")');
    el.style.setProperty("--dim", String(wall.dim || 0));
    if (A && A.systemWallpaper) A.systemWallpaper(k === "system");
  }
  function setWall(patch) {
    for (var x in patch) wall[x] = patch[x];
    save("wall", wall); applyWall();
    if (!$("setup").hidden) renderSetup();
  }
  function pickPhoto() { if (A) { toast("바탕화면으로 쓸 사진을 골라 주세요"); A.pickWallpaper(); } }
  function barCard(canCmd) {
    var on = info.windowBars !== false;
    var ok = on && (info.a11y || info.overlay);
    var h = '<div class="card" id="barCard"><div class="row"><h3>앱 창 막대 (닫기 · 최소화 · 창 조절)</h3>' + st(ok) + "</div>" +
      "<p>앱을 열면 화면 맨 위(창이면 창 바로 위)에 막대가 생겨요: <b>— 최소화 · ◧ 나란히 보기 · ▢ 창으로 / □ 전체 화면 · ✕ 닫기</b>.</p>";
    if (!info.a11y) {
      h += "<p><b>① 가장 쉬운 방법: 다른 앱 위에 표시</b> " + (info.overlay ? '<span class="state ok">허용됨</span>' : "") + "<br>런처에서 연 앱 위에 막대가 떠요. 맨 앞 앱 이름까지 정확히 보려면 <b>사용 정보 접근</b>도 허용하세요. 이 방법에선 ✕가 '내리기'로 동작해요(완전히 닫기는 최근 앱에서).</p>" +
        '<div class="btns">' + (info.overlay ? "" : '<button type="button" class="btn primary" data-b="overlay">다른 앱 위에 표시 허용</button>') +
        (info.usage ? '<span class="state ok">사용 정보 허용됨</span>' : '<button type="button" class="btn" data-b="usage">사용 정보 접근 허용</button>') + "</div>" +
        "<p style=\"margin-top:12px\"><b>② 모든 기능: 접근성</b> — 바로 닫기 · 나란히 보기 · 키보드 단축키까지</p><ol><li><b>[접근성 설정 열기]</b> → 설치된 앱 → <b>덜누름 PC 런처 창 막대</b> → 켜기</li><li>'제한된 설정'이라며 회색으로 막혀 있으면: <b>[앱 정보 열기]</b> → 오른쪽 위 ⋮ → <b>제한된 설정 허용</b> → 다시 1번</li></ol>" +
        '<div class="btns"><button type="button" class="btn" data-b="a11y">접근성 설정 열기</button><button type="button" class="btn" data-b="appinfo">앱 정보 열기</button></div>' +
        '<p class="small">창 위치와 앱 이름만 확인해요. 화면 내용 · 입력한 글자는 읽지 않고, 인터넷 권한이 없어 어디로도 보내지 않아요.</p>';
      if (info.overlay) h += '<div class="btns"><button type="button" class="btn' + (on ? "" : " primary") + '" data-b="' + (on ? "off" : "on") + '">' + (on ? "막대 끄기" : "막대 켜기") + "</button></div>";
    } else {
      h += '<div class="btns"><button type="button" class="btn' + (on ? "" : " primary") + '" data-b="' + (on ? "off" : "on") + '">' + (on ? "막대 끄기" : "막대 켜기") + "</button></div>";
    }
    h += '<p style="margin-top:12px"><b>Shizuku까지 연결하면</b> 막대를 끌어 창 옮기기 · 오른쪽 아래 손잡이로 크기 바꾸기 · ◧ ◨ 절반 · ✕ 바로 닫기도 돼요.' +
      (canCmd ? " ✓ 연결됨" : "") + "</p>";
    if (canCmd) h += '<p style="margin-top:12px"><b>안드로이드 자체 창 막대 (안드로이드 14 이상, 시도)</b> — 기기가 지원하면 다시 시작 후 창마다 안드로이드 막대가 생겨요.</p><div class="btns"><button type="button" class="btn" data-b="sys">' + (info.sysCaption ? "자체 막대 끄기" : "자체 막대 켜기 시도") + "</button></div>";
    return h + "</div>";
  }
  function tvCard() {
    var tvd = (info.displays || []).filter(function (d) { return d.tv; })[0];
    var mon = (info.settings || {}).force_desktop_mode_on_external_displays === 1;
    return '<div class="card" id="tvCard"><div class="row"><h3>TV에 무선 연결</h3>' + (tvd ? '<span class="state ok">연결됨 · ' + tvd.w + "×" + tvd.h + "</span>" : '<span class="state no">연결 안 됨</span>') + "</div>" +
      "<p>케이블 없이 스마트 TV에 런처 화면을 띄워요. TV와 태블릿이 <b>같은 와이파이</b>에 있어야 하고, 태블릿이 <b>무선 디스플레이(Miracast)</b>를 지원해야 해요.</p>" +
      "<ol><li>TV에서 화면 미러링 켜기 — 삼성: 소스 → <b>화면 미러링</b> · LG: <b>Screen Share</b> · 그 밖: Miracast / 무선 디스플레이</li>" +
      "<li>아래 <b>[TV 찾기]</b> → 목록에서 TV 고르기 (안 보이면 오른쪽 위 ⋮ → <b>무선 디스플레이 사용</b> 켜기)</li>" +
      "<li>TV에 따로 런처 바탕화면이 뜨게 하려면 위 <b>② 외부 모니터 데스크톱</b>을 켜고 한 번 다시 시작" + (mon ? " ✓ 켜져 있음" : "") + "</li>" +
      "<li>블루투스 키보드 · 마우스를 연결하면 PC처럼 쓸 수 있어요</li></ol>" +
      '<div class="btns"><button type="button" class="btn primary" data-b="cast">' + (tvd ? "연결 끊기 · 다른 TV" : "TV 찾기") + "</button></div>" +
      '<p class="small">크롬캐스트 · 구글 TV는 화면 그대로 보내기(미러링)만 돼요. 무선 연결은 화면이 조금 늦게 따라올 수 있어요.</p>' + resSection() + "</div>";
  }

  /* ───────── 송출 해상도: 무선 TV(따로 데스크톱) 또는 태블릿 화면(미러링)을 TV에 맞추기 ───────── */
  var RES_P = [["720p", 1280, 720], ["1080p", 1920, 1080], ["1440p", 2560, 1440], ["4K", 3840, 2160]];
  var resInfo = {}, resTarget = null;
  function resTargets() {
    var out = [];
    (info.displays || []).forEach(function (d) { if (!d.main) out.push({ id: d.id, name: d.tv ? "무선 TV 화면" : "외부 화면 #" + d.id, tv: d.tv }); });
    out.push({ id: 0, name: "태블릿 화면 (미러링으로 보낼 때)", main: true });
    return out;
  }
  function resDpi(h) { return Math.max(120, Math.round(h / 1080 * 200 / 4) * 4); } // 1080p → 200 dpi, 4K → 400 dpi
  function resSection() {
    var can = !!(info.shizuku && info.shizuku.granted), ts = resTargets();
    if (resTarget == null || !ts.some(function (t) { return t.id === resTarget; })) resTarget = ts[0].id;
    var t = ts.filter(function (x) { return x.id === resTarget; })[0], ri = resInfo[t.id] || {}, saved = load("tvRes", null);
    var cw = ri.ow || ri.pw, ch = ri.oh || ri.ph;
    var h = '<div class="res"><p style="margin-top:14px"><b>송출 해상도</b> — 무선으로 보내는 화면을 TV 해상도 · 비율에 맞춰요</p>';
    if (!can) return h + '<p class="small">해상도 바꾸기는 <b>Shizuku 연결</b>이 필요해요 (위 Shizuku 카드). 삼성 Smart View로 미러링할 땐 Smart View 설정의 <b>화면 비율</b> 항목을 \'연결된 기기에서 전체 화면\'으로 바꾸면 TV를 꽉 채울 수 있어요.</p></div>';
    h += '<div class="btns">' + ts.map(function (x) { return '<button type="button" class="btn' + (x.id === t.id ? " primary" : "") + '" data-res-t="' + x.id + '">' + esc(x.name) + "</button>"; }).join("") + "</div>";
    h += '<p class="small">지금: ' + (cw ? cw + "×" + ch + (ri.ow ? " (바꾼 값 · 원래 " + ri.pw + "×" + ri.ph + ")" : " (원래 값)") : "읽는 중…") + (ri.od || ri.pd ? " · " + (ri.od || ri.pd) + " dpi" : "") + "</p>";
    if (t.main) {
      // wm size는 기기의 기본 방향 기준: 기본이 세로인 기기는 가로 · 세로를 바꿔서
      var land = (ri.pw || 0) >= (ri.ph || 0), L = Math.max(ri.pw || 0, ri.ph || 0), S = Math.round(L * 9 / 16 / 2) * 2;
      var r16 = land ? L + "x" + S : S + "x" + L, r1080 = land ? "1920x1080" : "1080x1920";
      h += '<div class="btns"><button type="button" class="btn" data-res="' + r16 + '">TV 비율 16:9로 맞추기' + (L ? " (" + L + "×" + S + ")" : "") + '</button><button type="button" class="btn" data-res="' + r1080 + '">1080p</button><button type="button" class="btn" data-res="0">원래대로</button></div>' +
        '<p class="small">미러링은 태블릿 화면을 그대로 보내서, 태블릿(16:10)과 TV(16:9) 비율이 달라 양옆 · 위아래에 검은 띠가 생겨요. 16:9로 맞추면 TV를 꽉 채우고, 태블릿 쪽에 얇은 띠가 생겨요. 송출을 끝내면 [원래대로]를 눌러 주세요.</p>';
    } else {
      h += '<div class="btns">' + RES_P.map(function (r) { var on = cw === r[1] && ch === r[2]; return '<button type="button" class="btn' + (on ? " primary" : "") + '" data-res="' + r[1] + "x" + r[2] + '">' + r[0] + " · " + r[1] + "×" + r[2] + "</button>"; }).join("") +
        '<button type="button" class="btn" data-res="0">원래대로</button></div>' +
        '<p class="small">TV가 받는 해상도보다 높이면 글자가 작고 선명하지 않을 수 있어요. 글자 크기(dpi)는 해상도에 맞춰 함께 바꿔요.</p>' +
        '<label class="small" style="display:flex;gap:8px;align-items:center;margin-top:6px"><input type="checkbox" data-res-keep' + (saved ? " checked" : "") + '> TV를 연결할 때마다 ' + (saved ? saved.w + "×" + saved.h : "마지막에 고른 해상도") + "로 자동 맞추기</label>";
    }
    h += '<div class="btns" style="margin-top:6px"><input id="resW" type="number" placeholder="가로" style="width:90px" class="resin"><span>×</span><input id="resH" type="number" placeholder="세로" style="width:90px" class="resin"><button type="button" class="btn" data-res="custom">직접 입력 적용</button></div>';
    if (!resInfo[t.id]) loadRes(t.id);
    return h + "</div>";
  }
  function loadRes(id) {
    call("displayRes", id).then(function (r) { if (r) { resInfo[id] = r; if (!$("setup").hidden) renderSetup(); } });
  }
  async function applyRes(id, w, h, quiet) {
    var r = await call("setDisplayRes", id, w, h, w ? resDpi(Math.min(w, h)) : 0);
    if (!quiet) toast(r && r.ok ? (w ? w + "×" + h + "로 바꿨어요" : "원래 해상도로 돌렸어요") : "바꾸지 못했어요" + (r && r.need ? " · Shizuku가 필요해요" : ""));
    delete resInfo[id];
    return r && r.ok;
  }
  // TV가 새로 연결되면 저장해 둔 해상도로 자동 맞추기
  var resApplied = {};
  function autoRes() {
    var saved = load("tvRes", null);
    if (!saved || !(info.shizuku && info.shizuku.granted)) return;
    (info.displays || []).forEach(function (d) {
      if (d.tv && !resApplied[d.id]) { resApplied[d.id] = 1; applyRes(d.id, saved.w, saved.h, true).then(function (ok) { if (ok) toast("TV를 " + saved.w + "×" + saved.h + "로 맞췄어요"); }); }
    });
  }
  function wallCard() {
    var sw = [["w1", "남색"], ["w2", "노을"], ["w3", "숲"], ["w4", "회색"]];
    var hasPhoto = A ? A.hasWallPhoto() : !!wall.v;
    var h = '<div class="card"><div class="row"><h3>바탕화면</h3></div><p>기본 색을 고르거나, 내 사진 또는 안드로이드에 설정한 배경화면을 쓸 수 있어요.</p><div class="swatches">' +
      sw.map(function (x) { return '<button type="button" class="sw ' + x[0] + (wall.kind === x[0] ? " on" : "") + '" data-wall="' + x[0] + '"><span>' + x[1] + "</span></button>"; }).join("") +
      (hasPhoto ? '<button type="button" class="sw photo' + (wall.kind === "photo" ? " on" : "") + '" data-wall="photo"><span>내 사진</span></button>' : "") +
      '<button type="button" class="sw system' + (wall.kind === "system" ? " on" : "") + '" data-wall="system"><span>안드로이드</span></button></div>' +
      '<div class="btns"><button type="button" class="btn primary" data-wall="pick">' + (hasPhoto ? "다른 사진 고르기" : "내 사진 고르기") + "</button></div>";
    if (wall.kind === "photo") h += '<p style="margin-top:12px"><b>사진 맞춤</b></p><div class="btns"><button type="button" class="btn' + (!wall.fit ? " primary" : "") + '" data-fit="0">화면 꽉 채우기</button><button type="button" class="btn' + (wall.fit ? " primary" : "") + '" data-fit="1">사진 전체 보이기</button></div>';
    h += '<p style="margin-top:12px"><b>어둡게</b> — 아이콘 글자가 잘 보이게</p><div class="btns">' +
      [[0, "없음"], [0.2, "조금"], [0.4, "많이"]].map(function (d) { return '<button type="button" class="btn' + ((wall.dim || 0) === d[0] ? " primary" : "") + '" data-dim="' + d[0] + '">' + d[1] + "</button>"; }).join("") + "</div></div>";
    return h;
  }

  /* ───────── 패널 열고 닫기 ───────── */
  function closeAll() { $("drawer").hidden = true; $("menu").hidden = true; $("drawerBtn").classList.remove("on"); if (window.WIN && WIN.closeAll) WIN.closeAll(); }
  function toggleDrawer(force) {
    var open = force != null ? force : $("drawer").hidden;
    $("menu").hidden = true;
    $("drawer").hidden = !open;
    $("drawerBtn").classList.toggle("on", open);
    if (open) { $("search").value = ""; renderDrawer(); if (kbd) setTimeout(function () { $("search").focus(); }, 50); }
    if (window.WIN && WIN.onStart) WIN.onStart(open);
  }
  Dex.back = function () {
    if (!$("menu").hidden) { $("menu").hidden = true; return; }
    if (window.WIN && WIN.back && WIN.back()) return;
    if (!$("setup").hidden) { $("setup").hidden = true; return; }
    closeAll();
  };
  Dex.event = function (e) {
    if (e === "kbd") { applyKbd(); return; }
    if (window.WIN && WIN.event && WIN.event(e)) return;
    if (e === "wall:ok") { setWall({ kind: "photo", v: Date.now() }); toast("바탕화면을 바꿨어요"); return; }
    if (e === "wall:fail") { toast("사진을 불러오지 못했어요"); return; }
    if (e === "wall:cancel") return;
    if (e === "cast:none") { toast("이 태블릿에서 무선 디스플레이 화면을 찾지 못했어요 · 빠른 설정의 '스크린 캐스트/전송'을 써 보세요"); return; }
    if (e === "key:meta") toggleDrawer();
    else if (e === "home") { closeAll(); $("setup").hidden = true; }
    else if (e === "apps") loadAll();
    else if (e === "displays" || e === "resume" || e === "setup") {
      if (e === "displays") setTimeout(function () { info = A ? J(A.info(), info) : info; autoRes(); }, 1500);
      var keepSetup = !$("setup").hidden;
      info = A ? J(A.info(), info) : info;
      renderMonitor(); renderHint(); status();
      if (keepSetup) renderSetup();
      pollTasks();
    }
  };

  /* ───────── 누르기 · 길게 누르기 · 오른쪽 클릭 ───────── */
  var pressT = null, longFired = false;
  function target(e) { return e.target.closest("button[data-k]"); }
  document.addEventListener("pointerdown", function (e) {
    var b = target(e); longFired = false;
    if (!b || e.pointerType === "mouse") return;
    pressT = setTimeout(function () {
      longFired = true;
      var r = b.getBoundingClientRect();
      appMenu(b.getAttribute("data-k"), b.getAttribute("data-src"), r.left, r.top - 8 - 260 < 0 ? r.bottom : r.top - 260, b.getAttribute("data-task") ? +b.getAttribute("data-task") : null);
    }, 480);
  });
  ["pointerup", "pointercancel", "pointermove"].forEach(function (ev) {
    document.addEventListener(ev, function (e) { if (ev !== "pointermove" || Math.abs(e.movementX) + Math.abs(e.movementY) > 6) clearTimeout(pressT); });
  });
  document.addEventListener("contextmenu", function (e) {
    e.preventDefault();
    var b = target(e);
    if (b) appMenu(b.getAttribute("data-k"), b.getAttribute("data-src"), e.clientX, e.clientY, b.getAttribute("data-task") ? +b.getAttribute("data-task") : null);
    else if (e.target.closest("#desk")) deskMenu(e.clientX, e.clientY);
  });
  document.addEventListener("click", function (e) {
    if (longFired) { longFired = false; return; }
    if (!e.target.closest("#menu")) $("menu").hidden = true;
    var act = e.target.closest("[data-act]");
    if (act) {
      var a0 = act.getAttribute("data-act");
      if (a0 === "setup") openSetup();
      else if (a0 === "hintOff") { save("hintOff", true); renderHint(); }
      else if (a0 === "overlay" && A) { A.requestOverlay(); toast("목록에서 덜누름 PC 런처를 켜고 돌아오세요"); }
      return;
    }
    var b = target(e);
    if (b && b.classList.contains("front") && b.getAttribute("data-task")) {
      var rr = b.getBoundingClientRect();
      windowMenu(+b.getAttribute("data-task"), b.getAttribute("data-k"), rr.left, rr.top - 300);
      return;
    }
    if (b) {
      var k = b.getAttribute("data-k"), a = byKey[k];
      if (!a) { var p = k.split("/"); a = { pkg: p[0], cls: p[1], label: p[0] }; }
      openApp(a);
      return;
    }
    if (!e.target.closest("#drawer") && !e.target.closest("#drawerBtn")) toggleDrawer(false);
  });
  document.addEventListener("keydown", function (e) {
    if (e.key === "Escape") Dex.back();
    if (e.key === "Enter" && !$("drawer").hidden) { var f = $("appGrid").querySelector("button"); if (f) f.click(); }
  });
  $("drawerBtn").addEventListener("click", function (e) { e.stopPropagation(); toggleDrawer(); });
  $("search").addEventListener("input", renderDrawer);
  $("recentsBtn").addEventListener("click", function () {
    if (info.shizuku && info.shizuku.granted) A.recents(); else toast("최근 앱 단추는 Shizuku 연결이 필요해요 (런처 설정)");
  });
  $("notiBtn").addEventListener("click", function () { if (A) A.notifications(); });
  $("qsBtn").addEventListener("click", function () { if (A) A.quickSettings(); });
  $("setupBtn").addEventListener("click", openSetup);
  $("drawerSetup").addEventListener("click", function () { closeAll(); openSetup(); });
  $("drawerSettings").addEventListener("click", function () { closeAll(); if (A) A.openSettings(); });
  $("monitorBtn").addEventListener("click", function () {
    var o = others()[0];
    toast(o ? (info.monitor ? "태블릿 화면이 따로 있어요 · 앱 메뉴에서 '태블릿 화면에서 열기'" : "모니터 " + o.w + "×" + o.h + " 연결됨 · 앱 메뉴에서 '모니터에서 열기'") : "연결된 모니터 없음");
  });
  $("tvBtn").addEventListener("click", function (e) {
    e.stopPropagation();
    var r = $("tvBtn").getBoundingClientRect();
    var tv = (info.displays || []).some(function (d) { return d.tv; });
    menu(r.left - 160, r.top - 190, tv ? "TV 연결됨" : "TV에 무선 연결", [
      { t: tv ? "연결 끊기 · 다른 TV" : "TV 찾아 연결하기", ic: "📺", fn: function () { if (A) A.castSettings(); } },
      { t: "송출 해상도 · 연결 방법", ic: "⚙", fn: function () { openSetup("tvCard"); } }
    ]);
  });
  $("setupClose").addEventListener("click", function () { $("setup").hidden = true; });

  /* ───────── 런처 설정 ───────── */
  function openSetup(scrollTo) {
    closeAll();
    $("setup").hidden = false;
    try { info = A ? J(A.info(), info) : info; renderSetup(); }
    catch (err) { log("SETUP-ERR " + err); $("setupBody").innerHTML = '<div class="card"><p>설정을 다 그리지 못했어요: ' + esc(String(err)) + "</p></div>"; }
    if (typeof scrollTo === "string") setTimeout(function () { var c = $(scrollTo); if (c) c.scrollIntoView({ block: "start", behavior: "smooth" }); }, 60);
    if (info.shizuku && info.shizuku.granted) call("densityInfo").then(function (d) { if (d) { dens = d; renderSetup(); } });
  }
  function densBase() { return (dens && dens.physical) || info.dpiBase || (dens && dens.current) || info.dpi || 320; }
  var RES = [["기본", 1], ["넓게", 0.85], ["더 넓게", 0.75], ["가장 넓게", 0.65]];
  function resCard(canCmd) {
    var cur = (dens && dens.current) || info.dpi, base = densBase();
    var zs = [["아주 작게", 0.65], ["작게", 0.8], ["보통", 0.9], ["크게", 1]];
    var h = '<div class="card"><div class="row"><h3>해상도 · 화면 크기</h3><span class="state ok">' + cur + ' dpi</span></div>' +
      "<p><b>화면 해상도</b>를 넓히면 PC처럼 글자와 아이콘이 작아지고 한 화면에 창을 더 많이 띄울 수 있어요. 모든 앱에 적용되고, 다시 시작하지 않아도 바로 바뀌어요.</p>";
    if (canCmd) {
      h += '<div class="btns">' + RES.map(function (r) {
        var dpi = Math.round(base * r[1] / 4) * 4, on = Math.abs(cur - dpi) <= 4;
        return '<button type="button" class="btn' + (on ? " primary" : "") + '" data-res="' + (r[1] === 1 ? 0 : dpi) + '">' + r[0] + " · " + dpi + "</button>";
      }).join("") + "</div>" + (others().length ? '<p class="small">지금 보고 있는 화면(' + (info.monitor ? "모니터" : "태블릿") + ")에만 적용돼요. 모니터는 모니터 화면의 런처 설정에서 따로 바꿔요.</p>" : "");
    } else {
      h += "<ol><li>설정 → 디스플레이 → <b>화면 크기</b>(디스플레이 크기)를 가장 작게</li><li>더 넓게 쓰려면 개발자 옵션 → <b>최소 너비</b> 값을 키우기 (예: 800 → 1100)</li></ol>" +
        '<p class="small">Shizuku를 연결하면 이 카드에서 단추 하나로 바꿀 수 있어요.</p>';
    }
    h += '<p style="margin-top:12px"><b>런처 화면 크기</b> — 바탕화면 · 작업 표시줄만 키우거나 줄여요 (Shizuku 없이도 됨)</p><div class="btns">' +
      zs.map(function (z) { return '<button type="button" class="btn' + (zoom === z[1] ? " primary" : "") + '" data-zoom="' + z[1] + '">' + z[0] + "</button>"; }).join("") + "</div></div>";
    return h;
  }
  function st(ok, wait) { return '<span class="state ' + (ok ? "ok" : wait ? "wait" : "no") + '">' + (ok ? "켜짐" : wait ? "다시 시작 필요" : "꺼짐") + "</span>"; }
  var pendingRestart = load("pendingRestart", {});
  /* ───────── Shizuku 연결 도우미: 지금 어디까지 됐는지 보고, 다음 할 일만 크게 ───────── */
  function shizukuGuide() {
    var z = A && A.shizukuSteps ? J(A.shizukuSteps(), {}) : {};
    var tab = z.samsung ? "태블릿 정보" : "휴대전화(태블릿) 정보";
    if (z.sdk && z.sdk < 30) return '<div class="zguide"><p><b>이 기기(안드로이드 10 이하)는 무선 디버깅이 없어서 PC가 한 번 필요해요.</b><br>' +
      'Shizuku 앱의 \'컴퓨터로 시작\' 안내대로 USB로 PC에 연결해 명령 한 줄을 넣으면 돼요. 그 뒤로는 다시 켤 때마다 같은 일을 해야 해요.</p></div>';
    var steps = [
      { done: !!z.installed, t: "Shizuku 설치", d: "Play 스토어에서 무료 앱 'Shizuku'를 설치해요.", b: [["store", "Shizuku 설치하기"]] },
      { done: !!z.dev, t: "개발자 옵션 켜기", d: "설정 → <b>" + tab + "</b> → <b>소프트웨어 정보</b> → <b>빌드번호</b>를 7번 빠르게 눌러요. 잠금 번호를 물으면 넣어요. '개발자 모드를 켰습니다'가 나오면 돼요.", b: [["about", tab + " 열기"]] },
      { done: !!z.wifi, t: "와이파이 연결", d: "무선 디버깅은 <b>와이파이에 연결</b>돼 있어야 켜져요. 집 · 회사 와이파이면 돼요.", b: [["wifi", "와이파이 설정"]] },
      { done: !!z.running, t: "Shizuku와 짝 맺기 (처음 한 번)", d:
        "<ol class='zsub'><li>[Shizuku 열기] → <b>무선 디버깅으로 시작</b> 칸의 <b>[페어링]</b>을 눌러요. 알림 허용을 물으면 <b>허용</b>해요.</li>" +
        "<li>[개발자 옵션 열기] → 아래쪽 <b>무선 디버깅</b>을 켜고(글자를 누르면 안쪽 화면) → <b>페어링 코드로 기기 페어링</b>을 눌러요.</li>" +
        "<li>숫자 6자리가 보이면, 화면 위에서 알림을 끌어 내려 Shizuku 알림의 <b>[페어링 코드 입력]</b>에 그 숫자를 넣어요.</li>" +
        "<li>'페어링 성공'이 뜨면 Shizuku로 돌아가 <b>[시작]</b>을 눌러요. '실행 중'이 보이면 끝이에요.</li></ol>",
        b: [["app", "Shizuku 열기"], ["dev", "개발자 옵션 열기"], ["notif", "Shizuku 알림 켜기"]] },
      { done: !!z.granted, t: "덜누름 PC 런처 허락", d: "아래 단추를 누르고 뜨는 창에서 <b>[항상 허용]</b>을 골라요.", b: [["grant", "허락하기"]] }
    ];
    var cur = -1;
    for (var i = 0; i < steps.length; i++) if (!steps[i].done) { cur = i; break; }
    var h = '<div class="zguide"><p style="margin:10px 0 6px"><b>처음이라면 이 순서대로 따라 하세요</b> <span class="small">(각 단계를 마치고 돌아오면 자동으로 체크돼요)</span></p>';
    steps.forEach(function (st, i) {
      var on = i === cur;
      h += '<div class="zstep' + (st.done ? " done" : "") + (on ? " now" : "") + '"><span class="znum">' + (st.done ? "✓" : i + 1) + '</span><div class="zbody"><b>' + st.t + "</b>" +
        (on ? '<div class="small zdesc">' + st.d + '</div><div class="btns">' + st.b.map(function (x, k) {
          return '<button type="button" class="btn' + (k === 0 ? " primary" : "") + '" data-z="' + x[0] + '">' + x[1] + "</button>";
        }).join("") + "</div>" : "") + "</div></div>";
    });
    h += '<p class="small" style="margin-top:8px">태블릿을 껐다 켜면 Shizuku도 꺼져요. 그때는 와이파이에 연결한 뒤 Shizuku에서 <b>[시작]</b>만 다시 누르면 돼요 (짝 맺기는 다시 안 해도 돼요). ' +
      '무선 디버깅이 자꾸 꺼지면 와이파이를 다시 연결해 보세요.</p></div>';
    return h;
  }
  function renderSetup() {
    var s = info.settings || {}, sh = info.shizuku || {}, canCmd = !!sh.granted;
    $("setupSub").textContent = (info.model || "") + " · 안드로이드 " + (info.android || "") + " · " + (info.monitor ? "모니터 화면 #" + info.display : "태블릿 화면");
    var ff = !!info.freeform, ffSet = s.enable_freeform_support === 1;
    var mon = s.force_desktop_mode_on_external_displays === 1;
    var html = [];
    html.push(barCard(canCmd));
    html.push('<div class="card"><div class="row"><h3>Shizuku 연결</h3>' + (sh.granted ? st(true) : '<span class="state no">' + (sh.running ? "허락 필요" : sh.installed ? "꺼져 있음" : "설치 안 됨") + "</span>") + "</div>" +
      "<p>Shizuku는 무료 공개 앱입니다. 무선 디버깅으로 한 번 켜 두면 덜누름 PC 런처가 숨은 창 설정을 켜고, <b>열린 창의 위치 · 크기를 바꾸고</b>(작업 표시줄에서 열린 앱 누르기), 최근 앱 · 알림을 열 수 있어요. 이 태블릿처럼 창에 조절 막대가 안 나오는 기기에서는 꼭 필요해요. 루팅은 필요 없어요.</p>" +
      (sh.granted ? "" : '<div class="btns"><button type="button" class="btn primary" data-s="shizuku">' + (sh.running ? "덜누름 PC 런처 허락하기" : sh.installed ? "Shizuku 열기" : "Shizuku 설치하기") + "</button></div>") +
      (sh.granted ? "" : shizukuGuide()) + "</div>");
    html.push(tvCard());
    html.push(wallCard());
    html.push(resCard(canCmd));
    html.push('<div class="card"><div class="row"><h3>① 앱을 창으로 띄우기 (자유 창)</h3>' + st(ff, ffSet && !ff || pendingRestart.ff) + "</div>" +
      "<p>PC처럼 앱을 크기 조절되는 창으로 띄우고, 왼쪽 · 오른쪽 절반에 나란히 놓을 수 있어요.</p>" +
      (canCmd ? '<div class="btns"><button type="button" class="btn primary" data-s="ff-on">' + (ffSet ? "다시 켜기" : "켜기") + '</button>' + (ffSet ? '<button type="button" class="btn" data-s="ff-off">끄기</button>' : "") + "</div>"
        : "<ol><li>설정 → 휴대전화(태블릿) 정보 → <b>빌드 번호</b>를 일곱 번 눌러 개발자 옵션 켜기</li><li>개발자 옵션 → <b>자유 형식 창 사용</b>(Enable freeform windows) 켜기</li><li>개발자 옵션 → <b>앱 크기 조정 강제 허용</b>(Force activities to be resizable) 켜기</li><li>태블릿 다시 시작</li></ol>" +
          '<div class="btns"><button type="button" class="btn" data-s="dev">개발자 옵션 열기</button></div>') + "</div>");
    html.push('<div class="card"><div class="row"><h3>② 외부 모니터를 따로 쓰는 데스크톱</h3>' + st(mon && !pendingRestart.mon, pendingRestart.mon) + "</div>" +
      "<p>USB-C 케이블로 모니터를 연결하면 태블릿 화면은 그대로 두고 모니터에 덜누름 PC 런처 데스크톱이 따로 떠요. 키보드 · 마우스를 연결해 PC처럼 쓰세요. <b>태블릿이 USB-C 영상 출력(DP Alt 모드)을 지원해야</b> 합니다.</p>" +
      (canCmd ? '<div class="btns"><button type="button" class="btn primary" data-s="mon-on">' + (mon ? "다시 켜기" : "켜기") + '</button>' + (mon ? '<button type="button" class="btn" data-s="mon-off">끄기</button>' : "") + "</div>"
        : "<ol><li>개발자 옵션 → <b>보조 디스플레이에서 데스크톱 모드 강제 사용</b>(Force desktop mode) 켜기</li><li>태블릿 다시 시작 → 모니터 연결</li><li>모니터에 '홈 앱 고르기'가 뜨면 덜누름 PC 런처 고르기</li></ol>" +
          '<div class="btns"><button type="button" class="btn" data-s="dev">개발자 옵션 열기</button></div>') + "</div>");
    if (pendingRestart.ff || pendingRestart.mon || (ffSet && !ff)) {
      html.push('<div class="card"><div class="row"><h3>다시 시작하면 적용돼요</h3></div><p>창 설정은 태블릿을 다시 시작해야 켜지는 경우가 많아요.</p><div class="btns">' +
        (canCmd ? '<button type="button" class="btn primary" data-s="reboot">지금 다시 시작</button>' : "") + "</div></div>");
    }
    html.push('<div class="card"><div class="row"><h3>③ 홈 앱으로 쓰기</h3>' + st(!!info.defaultHome) + "</div><p>홈 단추를 누르면 덜누름 PC 런처 바탕화면이 나와요. 원래 홈으로 돌아가려면 같은 곳에서 다시 고르면 돼요.</p>" +
      (info.defaultHome ? "" : '<div class="btns"><button type="button" class="btn" data-s="home">홈 앱 고르기</button></div>') + "</div>");
    html.push('<div class="card"><div class="row"><h3>연결된 화면</h3></div><div class="displays">' + (info.displays || []).map(function (d) {
      return '<span class="disp">' + (d.main ? "태블릿" : "화면 #" + d.id) + " · " + d.w + "×" + d.h + (d.here ? " · <b>지금 여기</b>" : "") + "</span>";
    }).join("") + "</div><p class=\"small\">덜누름 PC 런처 " + esc(info.version || "") + " · 인터넷 권한 없음 · 설정은 이 기기 안에만 저장</p></div>");
    if (window.WIN && WIN.setupCard) { try { html.splice(1, 0, WIN.setupCard()); } catch (err) { log("WINCARD-ERR " + err); } }
    $("setupBody").innerHTML = html.join("");
  }
  $("setupBody").addEventListener("click", async function (e) {
    var rt = e.target.closest("[data-res-t]");
    if (rt) { resTarget = +rt.getAttribute("data-res-t"); renderSetup(); return; }
    var rk = e.target.closest("[data-res-keep]");
    if (rk) { if (rk.checked) { var ri0 = resInfo[resTarget] || {}; save("tvRes", ri0.ow ? { w: ri0.ow, h: ri0.oh } : { w: 1920, h: 1080 }); } else save("tvRes", null); return; }
    var rb0 = e.target.closest("[data-res]");
    if (rb0 && rb0.closest(".res")) {
      var v = rb0.getAttribute("data-res"), w = 0, h = 0;
      if (v === "custom") { w = +($("resW").value || 0); h = +($("resH").value || 0); if (!w || !h) { toast("가로 · 세로를 넣어 주세요"); return; } }
      else if (v !== "0") { var wh = v.split("x"); w = +wh[0]; h = +wh[1]; }
      if (await applyRes(resTarget, w, h) && w && load("tvRes", null) && resTarget !== 0) save("tvRes", { w: w, h: h });
      renderSetup(); return;
    }
    var bb = e.target.closest("[data-b]");
    if (bb && A) {
      var bk = bb.getAttribute("data-b");
      if (bk === "overlay") A.requestOverlay();
      else if (bk === "a11y") A.openA11y();
      else if (bk === "usage") A.requestUsage();
      else if (bk === "appinfo") A.appDetails();
      else if (bk === "imeoff" || bk === "imeon") { var ri = await call("imeHard", bk === "imeon"); if (ri && ri.ok) toast(bk === "imeon" ? "키보드를 붙여도 화면 자판이 떠요" : "키보드를 붙이면 화면 자판이 안 떠요 (모든 앱)"); else { toast(bk === "imeon" ? "설정은 바꿨어요 · 키보드 설정에서 화면 키보드 표시를 켜 주세요" : "설정은 바꿨어요 · 키보드 설정에서 화면 키보드 표시를 꺼 주세요"); A.openPanel("hardkbd"); } info = J(A.info(), info); renderSetup(); }
      else if (bk === "hardkbd") A.openPanel("hardkbd");
      else if (bk === "on" || bk === "off") { A.windowBars(bk === "on"); toast(bk === "on" ? "창 조절 막대를 켰어요 · 창을 하나 띄워 보세요" : "창 조절 막대를 껐어요"); }
      else if (bk === "cast") A.castSettings();
      else if (bk === "sys") {
        var on = !info.sysCaption, r = await call("systemCaption", on);
        toast(r && r.ok ? (on ? "켰어요 · 다시 시작하면 적용돼요 (기기가 지원할 때)" : "껐어요 · 다시 시작하면 적용돼요") : "바꾸지 못했어요");
        if (on && r && r.ok) { pendingRestart.ff = true; save("pendingRestart", pendingRestart); }
      }
      info = J(A.info(), info); renderSetup(); return;
    }
    var wb = e.target.closest("[data-wall]");
    if (wb) { var wk = wb.getAttribute("data-wall"); if (wk === "pick") pickPhoto(); else setWall({ kind: wk }); return; }
    var fb = e.target.closest("[data-fit]"); if (fb) { setWall({ fit: fb.getAttribute("data-fit") === "1" }); return; }
    var db = e.target.closest("[data-dim]"); if (db) { setWall({ dim: +db.getAttribute("data-dim") }); return; }
    var z = e.target.closest("[data-zoom]");
    if (z) { zoom = +z.getAttribute("data-zoom"); save("zoom2", zoom); applyZoom(); renderSetup(); return; }
    var rb = e.target.closest("[data-res]");
    if (rb && A) {
      toast("해상도를 바꾸는 중…");
      var d = await call("density", +rb.getAttribute("data-res"));
      if (d) { dens = d; toast(d.ok ? "해상도를 " + d.current + " dpi로 바꿨어요" : "해상도를 바꾸지 못했어요"); }
      renderSetup(); return;
    }
    var zb = e.target.closest("[data-z]");
    if (zb && A) { A.shizukuOpen(zb.getAttribute("data-z")); return; }
    var b = e.target.closest("[data-s]"); if (!b || !A) return;
    var s = b.getAttribute("data-s");
    if (s === "shizuku") A.requestShizuku();
    else if (s === "dev") A.openDevOptions();
    else if (s === "home") A.openHomeSettings();
    else if (s === "reboot") { toast("다시 시작합니다"); A.reboot(); }
    else if (s === "ff-on" || s === "ff-off") {
      var on = s === "ff-on", ok = true;
      var keys = ["enable_freeform_support", "force_resizable_activities"].concat(info.sdk >= 31 ? ["enable_non_resizable_multi_window"] : []);
      for (var i = 0; i < keys.length; i++) { var r = await call("setting", keys[i], on); ok = ok && r && r.ok; }
      pendingRestart.ff = true; save("pendingRestart", pendingRestart);
      toast(ok ? (on ? "자유 창을 켰어요 · 다시 시작하면 적용돼요" : "자유 창을 껐어요") : "설정을 바꾸지 못했어요");
    } else if (s === "mon-on" || s === "mon-off") {
      var r2 = await call("setting", "force_desktop_mode_on_external_displays", s === "mon-on");
      pendingRestart.mon = true; save("pendingRestart", pendingRestart);
      toast(r2 && r2.ok ? "모니터 데스크톱 모드를 바꿨어요 · 다시 시작하면 적용돼요" : "설정을 바꾸지 못했어요");
    }
    info = J(A.info(), info); renderSetup();
  });

  /* ───────── win.js(윈도우처럼)에 내부 기능 열어 주기 ───────── */
  window.DX = {
    A: A, $: $, J: J, esc: esc, icon: icon, key: key, load: load, save: save, call: call, toast: toast, menu: menu, log: log,
    openApp: openApp, appMenu: appMenu, barPx: barPx, renderDesk: renderDesk, renderBar: renderBar, renderDrawer: renderDrawer, toggleDrawer: toggleDrawer,
    closeAll: closeAll, openSetup: openSetup, renderSetup: function () { if (A) info = J(A.info(), info); renderSetup(); }, setWall: setWall, pickPhoto: pickPhoto, pollTasks: pollTasks, others: others,
    get info() { return info; }, get apps() { return apps; }, get byKey() { return byKey; }, get pins() { return pins; }, get running() { return running; },
    get zoom() { return zoom; }, get wall() { return wall; },
    cancelPress: function () { clearTimeout(pressT); longFired = false; }
  };

  /* ───────── 실물 키보드가 있으면 화면 자판을 띄우지 않음 (inputmode=none) ───────── */
  var kbd = false;
  function applyKbd() {
    kbd = !!(A && A.hardKeyboard ? A.hardKeyboard() : info.kbd);
    document.querySelectorAll("input").forEach(function (i) { if (kbd) i.setAttribute("inputmode", "none"); else i.removeAttribute("inputmode"); });
  }
  new MutationObserver(function () { if (kbd) document.querySelectorAll("input:not([inputmode])").forEach(function (i) { i.setAttribute("inputmode", "none"); }); })
    .observe(document.body, { childList: true, subtree: true });
  window.addEventListener("error", function (e) { log("JS-ERR " + e.message + " @" + e.lineno); });

  /* ───────── 시작 ───────── */
  // 다시 시작해서 설정이 실제로 켜졌으면 "다시 시작 필요" 표시를 지움
  applyZoom();
  loadAll();
  applyKbd();
  if (info.freeform) { pendingRestart.ff = false; }
  if ((info.settings || {}).force_desktop_mode_on_external_displays === 1 && others().length && info.monitor) pendingRestart.mon = false;
  save("pendingRestart", pendingRestart);
  clock(); setInterval(clock, 15000);
  setInterval(status, 30000);
  setInterval(pollTasks, 2500);
  document.addEventListener("visibilitychange", function () { if (!document.hidden) { status(); pollTasks(); } });

  if (SELFTEST) {
    log("READY " + JSON.stringify(info) + " apps=" + apps.length);
    setTimeout(function () {
      log("SHOT-DESK");
      setTimeout(function () {
        toggleDrawer(true); log("SHOT-DRAWER");
        setTimeout(function () {
          closeAll(); openSetup(); log("SHOT-SETUP");
          setTimeout(function () {
            $("setup").hidden = true;
            // 설정 앱은 보안상 다른 앱 위 그림(창 막대)을 가리므로 시계 · 연락처로 점검
            var pick = ["com.google.android.deskclock", "com.android.deskclock", "com.google.android.contacts", "com.android.contacts", "com.google.android.calendar", "com.android.settings"];
            var st0 = null; for (var pi = 0; pi < pick.length && !st0; pi++) st0 = apps.filter(function (a) { return a.pkg === pick[pi]; })[0];
            st0 = st0 || apps[0];
            var b = document.querySelector('#icons button'); if (b) { var r = b.getBoundingClientRect(); appMenu(b.getAttribute("data-k"), "desk", r.right, r.top, null); log("SHOT-MENU"); }
            setTimeout(function () {
              $("menu").hidden = true;
              if (st0) openApp(st0, "window");
              setTimeout(async function () {
                var o = others()[0];
                var cal = apps.filter(function (a) { return a.pkg !== (st0 && st0.pkg) && a.cls.indexOf(".MyPcActivity") < 0; })[0]; // 내 컴퓨터는 따로 점검
                if (o && cal) openApp(cal, "max", "other");
                log("SHOT-WINDOW");
                if (A && A.barTest && lastLaunch.bounds) {
                  // 왼쪽 위는 에뮬레이터 가짜 모니터 창이 덮으므로 오른쪽으로 옮겨 그려 봄
                  var bb = lastLaunch.bounds.split(" ").map(Number), sh = Math.max(0, Math.min(330, screen.width * devicePixelRatio - bb[2] - 10));
                  A.barTest([bb[0] + sh, bb[1], bb[2] + sh, bb[3]].join(" "));
                }
                var t = await call("tasks"); log("TASKS " + JSON.stringify(t));
                var myk = A && A.myPcKey ? A.myPcKey() : "";
                log((myk && byKey[myk] && pins.bar.indexOf(myk) >= 0 && document.querySelector('#icons [data-k="' + myk + '"]') ? "PASS" : "FAIL") + " mypc pinned key=" + myk + " bar=" + pins.bar.slice(0, 3).join());
                setTimeout(function () { log("DONE"); }, 3000);
              }, 4000);
            }, 2500);
          }, 2500);
        }, 2500);
      }, 1500);
    }, 1500);
  }
})();
