/* 덜누름 사과 런처 — iPadOS 느낌 홈 화면
 * 홈 화면 페이지(위젯 · 앱 · 폴더) · 독(최근 앱) · 앱 보관함 · Spotlight · 제어 센터 · 알림 센터 ·
 * 편집(흔들기 · 옮기기 · 폴더 만들기) · 설정(iPad 설정 앱 모양). 기기 일은 Android.* (MainActivity.Bridge). */
(function () {
  "use strict";
  var A = window.Android || null;
  var $ = function (id) { return document.getElementById(id); };
  var SELFTEST = /selftest=1/.test(location.search);
  function log(s) { if (A) A.log(s); else console.log(s); }
  function J(s, d) { try { var v = JSON.parse(s); return v == null ? d : v; } catch (e) { return d; } }
  function esc(s) { return String(s == null ? "" : s).replace(/[&<>"]/g, function (c) { return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c]; }); }
  function icon(a) { return "https://dex.local/icon?p=" + encodeURIComponent(a.pkg) + "&c=" + encodeURIComponent(a.cls || ""); }
  function key(a) { return a.pkg + "/" + a.cls; }
  function load(k, d) { var v = A ? A.load(k) : localStorage.getItem(k); return v ? J(v, d) : d; }
  function save(k, v) { var s = JSON.stringify(v); if (A) A.save(k, s); else localStorage.setItem(k, s); }
  function toast(t) { var e = $("toast"); e.textContent = t; e.hidden = false; clearTimeout(toast.t); toast.t = setTimeout(function () { e.hidden = true; }, 2600); }

  window.Dex = window.Dex || {};
  var waits = {}, seq = 0;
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

  /* ───────── 화면 크기 (덜누름 덱스와 같은 최적화: 기본 0.8, vw · vh 보정) ───────── */
  var zoom = +load("zoom2", 0.8) || 0.8;
  function applyZoom() {
    var r = document.documentElement;
    r.style.zoom = zoom === 1 ? "" : String(zoom);
    r.style.setProperty("--vw", (innerWidth / zoom / 100) + "px");
    r.style.setProperty("--vh", (innerHeight / zoom / 100) + "px");
  }
  function W() { return innerWidth / zoom; }
  function H() { return innerHeight / zoom; }

  /* ───────── 앱 목록 ───────── */
  var info = {}, apps = [], byKey = {}, vis = { list: [], top: null }, notiCount = {};
  function byPkg(p) { for (var i = 0; i < apps.length; i++) if (apps[i].pkg === p) return apps[i]; return null; }
  function appOf(k) { return byKey[k] || byPkg(String(k).split("/")[0]); }
  var PREFER = [
    ["com.android.chrome", "com.daesinnam.browser", "org.mozilla.firefox", "com.sec.android.app.sbrowser"],
    ["com.google.android.gm"], ["com.google.android.apps.messaging", "com.android.mms"],
    ["com.google.android.apps.photos", "com.android.gallery3d", "com.miui.gallery"],
    ["com.google.android.calendar", "com.android.calendar"], ["com.google.android.keep", "com.daesinnam.work"],
    ["com.google.android.documentsui", "com.google.android.apps.nbu.files"], ["com.android.settings"],
    ["com.google.android.youtube"], ["com.google.android.apps.maps"], ["com.android.vending"], ["com.daesinnam.localai"]
  ];
  function preferred(n) {
    var out = [];
    PREFER.forEach(function (g) { for (var i = 0; i < g.length; i++) { var a = byPkg(g[i]); if (a) { out.push(key(a)); break; } } });
    apps.forEach(function (a) { if (out.length < n && out.indexOf(key(a)) < 0) out.push(key(a)); });
    return out.slice(0, n);
  }

  /* ───────── 홈 화면 배치: pages = [[item]] · item = {t:'a',k} | {t:'f',id,name,items} | {t:'w',kind,w,h} ───────── */
  var pages = null, dock = null, recent = load("recentApps", []), page = 0;
  function allHomeKeys() {
    var s = {};
    pages.forEach(function (p) { p.forEach(function (it) { if (it.t === "a") s[it.k] = 1; if (it.t === "f") it.items.forEach(function (k) { s[k] = 1; }); }); });
    return s;
  }
  function initLayout() {
    pages = load("pages", null);
    dock = load("dock", null) || preferred(6);
    if (!pages) {
      var first = [{ t: "w", kind: "clock", w: 2, h: 2 }, { t: "w", kind: "cal", w: 2, h: 2 }];
      preferred(12).forEach(function (k) { if (dock.indexOf(k) < 0) first.push({ t: "a", k: k }); });
      pages = [first];
      var have = allHomeKeys(), rest = [];
      apps.forEach(function (a) { var k = key(a); if (!have[k] && dock.indexOf(k) < 0) rest.push({ t: "a", k: k }); });
      var per = Math.max(12, grid().c * grid().r);
      for (var i = 0; i < rest.length; i += per) pages.push(rest.slice(i, i + per));
      if (pages.length === 1) pages.push([]);
      save("pages", pages);
    }
    sync();
  }
  /** 지워진 앱 빼기 · 새 앱 넣기 */
  function sync() {
    pages.forEach(function (p, i) {
      pages[i] = p.filter(function (it) {
        if (it.t === "a") return !!byKey[it.k];
        if (it.t === "f") { it.items = it.items.filter(function (k) { return byKey[k]; }); return it.items.length > 0; }
        return true;
      });
    });
    dock = dock.filter(function (k) { return byKey[k]; });
    var known = load("knownApps", null), have = allHomeKeys(), now = apps.map(key);
    if (known && load("newToHome", true)) {
      now.forEach(function (k) {
        if (known.indexOf(k) < 0 && !have[k] && dock.indexOf(k) < 0) {
          var last = pages[pages.length - 1];
          if (last.length >= grid().c * grid().r) { last = []; pages.push(last); }
          last.push({ t: "a", k: k });
        }
      });
    }
    save("knownApps", now);
    while (pages.length > 1 && !pages[pages.length - 1].length) pages.pop();
    save("pages", pages); save("dock", dock);
  }
  function grid() {
    var cw = 116, ch = 116, padX = 40, w = W() - padX * 2, h = H() - (92 + 44) - 28 - 12;
    var c = Math.max(4, Math.min(10, Math.floor(w / cw))), r = Math.max(3, Math.min(7, Math.floor(h / ch)));
    var gx = (w - c * cw) / Math.max(1, c - 1), gy = (h - r * ch) / Math.max(1, r - 1);
    return { c: c, r: r, cw: cw, ch: ch, gx: Math.max(0, Math.min(gx, 60)), gy: Math.max(0, Math.min(gy, 40)), padX: padX, w: w };
  }
  /** 차례대로 빈칸에 넣기 (위젯은 2×2 · 4×2) */
  function layoutPage(items) {
    var g = grid(), used = {}, pos = [];
    function free(c, r, w, h) {
      if (c + w > g.c || r + h > g.r) return false;
      for (var x = c; x < c + w; x++) for (var y = r; y < r + h; y++) if (used[x + ":" + y]) return false;
      return true;
    }
    items.forEach(function (it) {
      var w = it.t === "w" ? it.w : 1, h = it.t === "w" ? it.h : 1, done = false;
      for (var r = 0; r < g.r && !done; r++) for (var c = 0; c < g.c && !done; c++) {
        if (free(c, r, w, h)) {
          for (var x = c; x < c + w; x++) for (var y = r; y < r + h; y++) used[x + ":" + y] = 1;
          pos.push({ c: c, r: r, w: w, h: h }); done = true;
        }
      }
      if (!done) pos.push(null);
    });
    return pos;
  }
  function cellXY(c, r) { var g = grid(); return { x: g.padX + c * (g.cw + g.gx), y: 28 + r * (g.ch + g.gy) }; }

  /* ───────── 그리기 ───────── */
  function appHtml(a, extra) {
    var n = notiCount[a.pkg] || 0;
    return '<button type="button" class="app" data-k="' + esc(key(a)) + '"' + (extra || "") + '><span class="ic"><img src="' + icon(a) + '" alt="" loading="lazy"></span><span class="nm">' + esc(a.label) + "</span>" +
      (n ? '<span class="badge">' + (n > 99 ? "99+" : n) + "</span>" : "") + "</button>";
  }
  function folderHtml(f, pi, ii) {
    var mini = f.items.slice(0, 9).map(function (k) { var a = byKey[k]; return a ? '<img src="' + icon(a) + '" alt="">' : ""; }).join("");
    return '<button type="button" class="app" data-f="' + pi + ":" + ii + '"><span class="ic fold">' + mini + '</span><span class="nm">' + esc(f.name) + "</span></button>";
  }
  function render() {
    var g = grid();
    var html = pages.map(function (p, pi) {
      var pos = layoutPage(p);
      return '<section class="page" data-p="' + pi + '">' + p.map(function (it, ii) {
        var q = pos[ii];
        if (!q) return "";
        var xy = cellXY(q.c, q.r);
        var st = ' style="left:' + xy.x + "px;top:" + xy.y + "px";
        if (it.t === "w") {
          var ww = q.w * g.cw + (q.w - 1) * g.gx - 16, hh = q.h * g.ch + (q.h - 1) * g.gy - 16;
          return '<div class="widget w-' + it.kind + '" data-w="' + pi + ":" + ii + '"' + st + ";width:" + ww + "px;height:" + hh + 'px;margin:8px">' + widgetHtml(it) + '<span class="minus" data-rm="w">−</span></div>';
        }
        var inner = it.t === "f" ? folderHtml(it, pi, ii) : (byKey[it.k] ? appHtml(byKey[it.k]) : "");
        return '<div class="cell" data-i="' + pi + ":" + ii + '"' + st + '">' + inner + '<span class="minus" data-rm="' + it.t + '">−</span></div>';
      }).join("") + "</section>";
    }).join("") + '<section class="page lib" data-p="lib">' + libHtml() + "</section>";
    $("pages").innerHTML = html;
    if (libQuery) { var li = $("libIn"); if (li) { li.value = libQuery; li.focus(); } }
    goPage(Math.min(page, pages.length), true);
    renderDock();
  }
  function goPage(n, instant) {
    page = Math.max(0, Math.min(n, pages.length));
    var el = $("pages");
    if (instant) el.classList.add("drag");
    el.style.transform = "translateX(" + (-page * W()) + "px)";
    if (instant) { void el.offsetWidth; el.classList.remove("drag"); }
    $("dots").innerHTML = pages.map(function (_, i) { return "<i" + (i === page ? ' class="on"' : "") + "></i>"; }).join("") + '<i class="lib' + (page === pages.length ? " on" : "") + '"></i>';
  }
  function renderDock() {
    var showRecent = load("dockRecent", true);
    var rec = showRecent ? recent.filter(function (k) { return dock.indexOf(k) < 0 && byKey[k]; }).slice(0, 3) : [];
    var run = {};
    vis.list.forEach(function (p) { run[p] = 1; });
    function d(k, i, isRec) {
      var a = byKey[k]; if (!a) return "";
      return appHtml(a, ' data-dock="' + (isRec ? "r" : i) + '"').replace("</button>", (run[a.pkg] ? '<span class="run"></span>' : "") + '<span class="tip">' + esc(a.label) + '</span><span class="minus" data-rm="dock">−</span></button>');
    }
    var lib = apps.slice(0, 4).map(function (a) { return '<img src="' + icon(a) + '" alt="">'; }).join("");
    $("dock").innerHTML = dock.map(function (k, i) { return d(k, i, false); }).join("") +
      (rec.length ? '<span class="sep"></span>' + rec.map(function (k) { return d(k, -1, true); }).join("") : "") +
      '<span class="sep"></span><button type="button" class="app libbtn" id="libBtn" aria-label="앱 보관함"><span class="ic">' + lib + "</span></button>";
  }

  /* 위젯 */
  function widgetHtml(it) {
    var now = new Date();
    if (it.kind === "clock") {
      return '<div class="d">' + now.toLocaleDateString("ko-KR", { weekday: "long" }) + '</div><div class="t">' + now.toLocaleTimeString("ko-KR", { hour: "2-digit", minute: "2-digit", hour12: false }) + '</div><div class="s">' + now.toLocaleDateString("ko-KR", { month: "long", day: "numeric" }) + "</div>";
    }
    if (it.kind === "cal") {
      var m = new Date(now.getFullYear(), now.getMonth(), 1), cells = ["일", "월", "화", "수", "목", "금", "토"].map(function (d) { return '<span class="wd">' + d + "</span>"; });
      for (var i = 0; i < m.getDay(); i++) cells.push('<span class="o">.</span>');
      var days = new Date(now.getFullYear(), now.getMonth() + 1, 0).getDate();
      for (var d = 1; d <= days; d++) cells.push("<span" + (d === now.getDate() ? ' class="to"' : "") + ">" + d + "</span>");
      return '<div class="mo">' + (now.getMonth() + 1) + '월</div><div class="g">' + cells.join("") + "</div>";
    }
    if (it.kind === "bat") {
      var s = A ? J(A.status(), {}) : { battery: 82, charging: false }, p = Math.max(0, s.battery || 0), deg = p * 3.6;
      return '<div class="row"><svg class="ring" viewBox="0 0 80 80"><circle cx="40" cy="40" r="34" fill="none" stroke="rgba(120,120,128,.25)" stroke-width="8"/><circle cx="40" cy="40" r="34" fill="none" stroke="' + (p <= 20 ? "#ff3b30" : "#34c759") + '" stroke-width="8" stroke-linecap="round" stroke-dasharray="' + (2 * Math.PI * 34 * p / 100) + ' 999" transform="rotate(-90 40 40)"/><text x="40" y="47" text-anchor="middle" font-size="20">' + (s.charging ? "⚡" : "🔋") + '</text></svg><div><b>' + p + "%</b><br><small>" + (s.charging ? "충전 중" : "이 태블릿") + "</small></div></div>";
    }
    if (it.kind === "sugg") {
      var ks = recent.filter(function (k) { return byKey[k]; }).slice(0, 4);
      if (ks.length < 4) preferred(8).forEach(function (k) { if (ks.length < 4 && ks.indexOf(k) < 0) ks.push(k); });
      return '<div class="lbl">추천 앱</div><div class="row">' + ks.map(function (k) { return appHtml(byKey[k]); }).join("") + "</div>";
    }
    return "";
  }
  setInterval(function () {
    document.querySelectorAll(".w-clock").forEach(function (w) { w.innerHTML = widgetHtml({ kind: "clock" }) + '<span class="minus" data-rm="w">−</span>'; });
  }, 15000);

  /* ───────── 앱 보관함 ───────── */
  var CATS = [[0, "게임"], [7, "생산성 및 금융"], [4, "소셜"], [3, "사진 및 비디오"], [2, "엔터테인먼트"], [1, "음악 및 오디오"], [5, "정보 및 독서"], [6, "여행"], [8, "유틸리티"]];
  var libQuery = "";
  function libGroups() {
    var g = [];
    var sug = recent.filter(function (k) { return byKey[k]; }).slice(0, 8);
    if (sug.length) g.push({ name: "제안", keys: sug });
    var added = apps.slice().sort(function (a, b) { return (b.installed || 0) - (a.installed || 0); }).slice(0, 8).map(key);
    g.push({ name: "최근 추가된 항목", keys: added });
    CATS.forEach(function (c) {
      var ks = apps.filter(function (a) { return a.cat === c[0] || (c[0] === 8 && (a.cat == null || a.cat < 0) && a.sys); }).map(key);
      if (ks.length) g.push({ name: c[1], keys: ks });
    });
    var other = apps.filter(function (a) { return (a.cat == null || a.cat < 0) && !a.sys; }).map(key);
    if (other.length) g.push({ name: "기타", keys: other });
    return g;
  }
  function libHtml() {
    var head = '<div class="lib-search"><svg viewBox="0 0 24 24"><circle cx="10.5" cy="10.5" r="6.5" fill="none" stroke="currentColor" stroke-width="2"/><path d="m15.5 15.5 4.5 4.5" stroke="currentColor" stroke-width="2" stroke-linecap="round"/></svg><input id="libIn" type="search" placeholder="앱 보관함" autocomplete="off" aria-label="앱 보관함 검색"></div>';
    if (libQuery) {
      var q = libQuery.toLowerCase(), list = apps.filter(function (a) { return match(a.label, q) || a.pkg.indexOf(q) >= 0; });
      return head + '<div class="lib-list">' + (list.length ? list.map(rowHtml).join("") : '<div class="h">결과 없음</div>') + "</div>";
    }
    return head + '<div class="lib-grid">' + libGroups().map(function (g, gi) {
      var big = g.keys.length > 4 ? g.keys.slice(0, 3) : g.keys.slice(0, 4), rest = g.keys.length > 4 ? g.keys.slice(3, 7) : [];
      return '<div class="lib-tile"><div class="box">' + big.map(function (k) { return appHtml(byKey[k]); }).join("") +
        (rest.length ? '<button type="button" class="mini" data-cat="' + gi + '" aria-label="' + esc(g.name) + ' 모두 보기">' + rest.map(function (k) { return '<img src="' + icon(byKey[k]) + '" alt="">'; }).join("") + "</button>" : "") +
        "</div><b>" + esc(g.name) + "</b></div>";
    }).join("") + "</div>";
  }
  function rowHtml(a) { return '<button type="button" class="lrow" data-k="' + esc(key(a)) + '"><img src="' + icon(a) + '" alt="">' + esc(a.label) + "</button>"; }
  function openCat(gi) {
    var g = libGroups()[gi]; if (!g) return;
    var el = $("libCat");
    el.innerHTML = '<div class="lib-list"><div class="h">' + esc(g.name) + "</div>" + g.keys.map(function (k) { return rowHtml(byKey[k]); }).join("") + "</div>";
    el.hidden = false;
  }
  // 한글 초성 검색 (ㄱㅅ → 계산기 …)
  var CHO = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ";
  function cho(s) { return String(s).replace(/[가-힣]/g, function (c) { return CHO[Math.floor((c.charCodeAt(0) - 0xac00) / 588)]; }); }
  function match(label, q) { label = String(label).toLowerCase(); return label.indexOf(q) >= 0 || (/^[ㄱ-ㅎ]+$/.test(q) && cho(label).indexOf(q) >= 0); }

  /* ───────── 앱 열기 ───────── */
  var lastLaunch = {};
  function stage() { return load("stage", null) == null ? !!info.freeform : load("stage", false); }
  function openApp(a, mode, where) {
    if (!a) return;
    mode = mode || (stage() && info.freeform ? "window" : "full");
    var r = A ? J(A.launch(a.pkg, a.cls, mode, where || "here", 24), {}) : { ok: true };
    log("LAUNCH " + a.pkg + " " + JSON.stringify(r));
    if (mode === "window" && (!where || where === "here")) lastLaunch = r || {};
    if (r && r.ok === false) { toast("열지 못했어요: " + a.label); return; }
    var k = key(a);
    recent = [k].concat(recent.filter(function (x) { return x !== k; })).slice(0, 12);
    save("recentApps", recent);
    closeOverlays();
    setTimeout(renderDock, 600);
  }

  /* ───────── 덮개 화면 ───────── */
  var OV = ["alert", "ctx", "folder", "libCat", "spot", "cc", "nc", "settings"];
  function closeOverlays() { OV.forEach(function (id) { $(id).hidden = true; }); }
  function topOverlay() { for (var i = 0; i < OV.length; i++) if (!$(OV[i]).hidden) return OV[i]; return null; }
  Dex.back = function () {
    var t = topOverlay();
    if (t) { $(t).hidden = true; return; }
    if (document.body.classList.contains("edit")) { setEdit(false); return; }
    if (libQuery) { libQuery = ""; render(); return; }
    goPage(0);
  };

  /* 확인 창 · 이름 입력 */
  function alertBox(o) {
    return new Promise(function (resolve) {
      var el = $("alert");
      el.innerHTML = '<div class="alert-box" role="alertdialog"><div class="tx"><b>' + esc(o.title) + "</b>" + (o.text ? "<p>" + o.text + "</p>" : "") +
        (o.input != null ? '<input id="alertIn" value="' + esc(o.input) + '">' : "") + "</div>" +
        o.buttons.map(function (b, i) { return '<button type="button" data-a="' + i + '" class="' + (b.red ? "red " : "") + (b.bold ? "b" : "") + '">' + esc(b.t) + "</button>"; }).join("") + "</div>";
      el.hidden = false;
      var inp = $("alertIn"); if (inp) { inp.focus(); inp.select(); }
      el.onclick = function (e) {
        var b = e.target.closest("[data-a]");
        if (!b && e.target !== el) return;
        el.hidden = true;
        var i = b ? +b.getAttribute("data-a") : -1, btn = o.buttons[i];
        resolve(btn && !btn.cancel ? { i: i, v: inp ? inp.value : null } : null);
      };
    });
  }
  /* 길게 누르기 메뉴 */
  function ctxMenu(anchor, items) {
    var el = $("ctx"), box = $("ctxBox");
    box.innerHTML = items.map(function (it, i) {
      if (it === "-") return '<div class="sepg"></div>';
      return '<button type="button" data-c="' + i + '"' + (it.red ? ' class="red"' : "") + "><span>" + esc(it.t) + "</span><span>" + (it.ic || "") + "</span></button>";
    }).join("");
    el.hidden = false;
    var r = anchor.getBoundingClientRect(), x = r.left / zoom, y = r.bottom / zoom + 8;
    if (y + box.offsetHeight > H() - 10) y = r.top / zoom - box.offsetHeight - 8;
    box.style.left = Math.max(10, Math.min(x, W() - 260)) + "px";
    box.style.top = Math.max(10, y) + "px";
    el.onclick = function (e) {
      var b = e.target.closest("[data-c]");
      el.hidden = true;
      if (b) { var it = items[+b.getAttribute("data-c")]; if (it && it.fn) it.fn(); }
    };
  }

  /* ───────── 편집 (흔들기) ───────── */
  function setEdit(on) {
    document.body.classList.toggle("edit", on);
    $("editBar").hidden = !on;
    if (!on) { save("pages", pages); save("dock", dock); while (pages.length > 1 && !pages[pages.length - 1].length) pages.pop(); render(); }
  }
  $("doneBtn").addEventListener("click", function () { setEdit(false); });
  $("addWidgetBtn").addEventListener("click", function () {
    var list = [["clock", "시계", 2, 2], ["cal", "캘린더", 2, 2], ["bat", "배터리", 2, 2], ["sugg", "추천 앱", 4, 2]];
    ctxMenu(this, list.map(function (w) {
      return { t: w[1] + " 위젯 (" + w[2] + "×" + w[3] + ")", ic: "＋", fn: function () {
        var p = pages[Math.min(page, pages.length - 1)];
        p.unshift({ t: "w", kind: w[0], w: w[2], h: w[3] });
        save("pages", pages); render();
      } };
    }));
  });
  function itemAt(s) { var p = s.split(":"); return { pi: +p[0], ii: +p[1], it: pages[+p[0]][+p[1]] }; }
  function removeFromHome(pi, ii) { pages[pi].splice(ii, 1); save("pages", pages); render(); }
  function askRemoveApp(a, pi, ii) {
    alertBox({ title: "'" + a.label + "'을(를) 제거하겠습니까?", text: "앱을 삭제하면 데이터도 지워집니다. 홈 화면에서만 제거하면 앱 보관함에 남아 있어요.", buttons: [
      { t: "앱 삭제", red: true }, { t: "홈 화면에서 제거", bold: true }, { t: "취소", cancel: true }] })
      .then(function (r) {
        if (!r) return;
        if (r.i === 0) { if (A) A.uninstall(a.pkg); }
        else if (pi != null) removeFromHome(pi, ii);
      });
  }

  /* ───────── 누르기 · 길게 누르기 · 끌기 ───────── */
  var press = null;
  $("home").addEventListener("pointerdown", onDown);
  $("dock").addEventListener("pointerdown", onDown);
  function onDown(e) {
    if (e.button > 0) return;
    var t = e.target;
    press = { x: e.clientX / zoom, y: e.clientY / zoom, t: t, id: e.pointerId, time: Date.now(), moved: false, long: false, mode: null,
      cell: t.closest(".cell, .widget"), dockBtn: t.closest("[data-dock]"), fromDock: !!t.closest("#dock") };
    clearTimeout(press.timer);
    var p = press;
    p.timer = setTimeout(function () { if (press === p && !p.moved) longPress(p); }, 520);
  }
  document.addEventListener("pointermove", function (e) {
    var p = press;
    if (!p || e.pointerId !== p.id) return;
    var x = e.clientX / zoom, y = e.clientY / zoom, dx = x - p.x, dy = y - p.y;
    if (!p.moved && Math.abs(dx) + Math.abs(dy) > 10) {
      p.moved = true;
      clearTimeout(p.timer);
      if (document.body.classList.contains("edit") && (p.cell || p.dockBtn) && !p.long) p.mode = "drag";
      else if (p.long && (p.cell || p.dockBtn)) { setEdit(true); p.mode = "drag"; }
      else if (!p.fromDock && Math.abs(dx) > Math.abs(dy)) p.mode = "swipe";
      else if (!p.fromDock && dy > 0 && p.y < 46) p.mode = p.x > W() * 0.6 ? "cc" : "nc";
      else if (!p.fromDock && dy > 0 && !p.t.closest(".lib")) p.mode = "spot";
      else p.mode = "none";
      if (p.mode === "drag") startDrag(p);
    }
    if (p.mode === "swipe") { $("pages").classList.add("drag"); $("pages").style.transform = "translateX(" + (-page * W() + dx) + "px)"; }
    if (p.mode === "drag") moveDrag(p, x, y);
  });
  document.addEventListener("pointerup", function (e) {
    var p = press;
    if (!p || e.pointerId !== p.id) return;
    press = null;
    clearTimeout(p.timer);
    var dx = e.clientX / zoom - p.x, dy = e.clientY / zoom - p.y;
    if (p.mode === "swipe") { $("pages").classList.remove("drag"); goPage(dx < -60 ? page + 1 : dx > 60 ? page - 1 : page); return; }
    if (p.mode === "spot" && dy > 60) { openSpot(); return; }
    if (p.mode === "cc" && dy > 40) { openCC(); return; }
    if (p.mode === "nc" && dy > 40) { openNC(); return; }
    if (p.mode === "drag") { endDrag(p); return; }
    if (p.moved || p.long) return;
    tap(p.t);
  });
  document.addEventListener("pointercancel", function () { if (press) { clearTimeout(press.timer); if (press.mode === "drag") endDrag(press); press = null; $("pages").classList.remove("drag"); goPage(page); } });

  function tap(t) {
    var rm = t.closest("[data-rm]");
    if (rm && document.body.classList.contains("edit")) {
      var kind = rm.getAttribute("data-rm");
      if (kind === "dock") { var b = rm.closest("[data-dock]"), di = b.getAttribute("data-dock"); if (di !== "r") { dock.splice(+di, 1); save("dock", dock); renderDock(); } return; }
      var holder = rm.closest("[data-i], [data-w]"), at = itemAt(holder.getAttribute("data-i") || holder.getAttribute("data-w"));
      if (kind === "a") askRemoveApp(byKey[at.it.k], at.pi, at.ii);
      else if (kind === "w") removeFromHome(at.pi, at.ii);
      else if (kind === "f") alertBox({ title: "'" + at.it.name + "' 폴더를 제거할까요?", text: "폴더 안의 앱은 앱 보관함에 그대로 있어요.", buttons: [{ t: "폴더 제거", red: true }, { t: "취소", cancel: true }] }).then(function (r) { if (r) removeFromHome(at.pi, at.ii); });
      return;
    }
    if (t.closest("#libBtn")) { goPage(pages.length); return; }
    var mini = t.closest("[data-cat]"); if (mini) { openCat(+mini.getAttribute("data-cat")); return; }
    var f = t.closest("[data-f]"); if (f) { openFolder(f.getAttribute("data-f")); return; }
    var b = t.closest("[data-k]");
    if (b) { if (document.body.classList.contains("edit")) return; openApp(appOf(b.getAttribute("data-k"))); return; }
    if (document.body.classList.contains("edit") && !t.closest(".widget")) setEdit(false);
  }
  function longPress(p) {
    p.long = true;
    var t = p.t;
    if (document.body.classList.contains("edit")) return;
    var b = t.closest("[data-k]"), f = t.closest("[data-f]"), w = t.closest(".widget");
    if (b && !w) {
      var a = appOf(b.getAttribute("data-k")); if (!a) return;
      var holder = b.closest(".cell"), at = holder ? itemAt(holder.getAttribute("data-i")) : null, inDock = b.hasAttribute("data-dock");
      var items = [
        { t: "열기", ic: "↗", fn: function () { openApp(a); } },
        info.freeform ? { t: "창으로 열기", ic: "▢", fn: function () { openApp(a, "window"); } } : null,
        info.freeform ? { t: "전체 화면으로 열기", ic: "⛶", fn: function () { openApp(a, "full"); } } : null,
        others().length ? { t: info.monitor ? "태블릿 화면에서 열기" : "모니터에서 열기", ic: "⇱", fn: function () { openApp(a, info.freeform ? "max" : "full", "other"); } } : null,
        "-",
        inDock ? { t: "독에서 제거", ic: "−", fn: function () { var i = dock.indexOf(key(a)); if (i >= 0) { dock.splice(i, 1); save("dock", dock); renderDock(); } } }
          : dock.indexOf(key(a)) < 0 && dock.length < 10 ? { t: "독에 추가", ic: "＋", fn: function () { dock.push(key(a)); save("dock", dock); renderDock(); } } : null,
        !at && !inDock && !allHomeKeys()[key(a)] ? { t: "홈 화면에 추가", ic: "＋", fn: function () { pages[pages.length - 1].push({ t: "a", k: key(a) }); save("pages", pages); render(); } } : null,
        { t: "홈 화면 편집", ic: "✎", fn: function () { setEdit(true); } },
        { t: "앱 정보", ic: "ⓘ", fn: function () { if (A) A.appInfo(a.pkg); } },
        "-",
        { t: "앱 제거", ic: "⊖", red: true, fn: function () { askRemoveApp(a, at ? at.pi : null, at ? at.ii : null); } }
      ].filter(Boolean);
      ctxMenu(b, items);
    } else if (f) {
      var fa = itemAt(f.getAttribute("data-f"));
      ctxMenu(f, [
        { t: "이름 변경", ic: "✎", fn: function () { alertBox({ title: "폴더 이름", input: fa.it.name, buttons: [{ t: "취소", cancel: true }, { t: "완료", bold: true }] }).then(function (r) { if (r && r.v != null) { fa.it.name = r.v.trim() || fa.it.name; save("pages", pages); render(); } }); } },
        { t: "홈 화면 편집", ic: "✎", fn: function () { setEdit(true); } }
      ]);
    } else if (w) {
      var wa = itemAt(w.getAttribute("data-w"));
      ctxMenu(w, [{ t: "홈 화면 편집", ic: "✎", fn: function () { setEdit(true); } }, { t: "위젯 제거", ic: "⊖", red: true, fn: function () { removeFromHome(wa.pi, wa.ii); } }]);
    } else if (!t.closest("#dock") && !t.closest(".lib")) {
      setEdit(true);
    }
  }

  /* 끌어서 옮기기 · 겹치면 폴더 · 페이지 끝으로 끌면 다음 페이지 · 독으로 */
  var drag = null;
  function startDrag(p) {
    var el = p.cell || p.dockBtn;
    if (!el) return;
    var r = el.getBoundingClientRect();
    var src = p.cell ? itemAt(p.cell.getAttribute("data-i") || p.cell.getAttribute("data-w")) : null;
    if (p.dockBtn && p.dockBtn.getAttribute("data-dock") === "r") { p.mode = "none"; return; }
    var ghost = el.cloneNode(true);
    ghost.classList.add("cell", "dragging");
    ghost.style.position = "fixed"; ghost.style.margin = "0"; ghost.style.zIndex = 60;
    ghost.style.width = r.width / zoom + "px"; ghost.style.height = r.height / zoom + "px";
    document.body.appendChild(ghost);
    el.style.opacity = ".25";
    drag = { el: el, ghost: ghost, ox: p.x - r.left / zoom, oy: p.y - r.top / zoom, src: src, dockIdx: p.dockBtn ? +p.dockBtn.getAttribute("data-dock") : null, over: null, overT: 0, edgeT: 0 };
  }
  function moveDrag(p, x, y) {
    if (!drag) return;
    drag.ghost.style.left = (x - drag.ox) + "px"; drag.ghost.style.top = (y - drag.oy) + "px";
    drag.x = x; drag.y = y;
    // 페이지 끝
    if (x < 30 || x > W() - 30) {
      if (!drag.edgeT) drag.edgeT = Date.now();
      else if (Date.now() - drag.edgeT > 650) { drag.edgeT = 0; if (x < 30 && page > 0) goPage(page - 1); else if (x > W() - 30 && page < pages.length - 1) goPage(page + 1); else if (x > W() - 30 && drag.src && drag.src.it.t !== "w") { pages.push([]); render(); goPage(pages.length - 1); drag.el = document.createElement("div"); } }
    } else drag.edgeT = 0;
    // 다른 앱 위에 머무르면 폴더 준비
    var under = document.elementsFromPoint(x * zoom, y * zoom).filter(function (n) { return n.classList && n.classList.contains("cell") && !n.classList.contains("dragging") && n !== drag.el; })[0];
    document.querySelectorAll(".cell.over").forEach(function (c) { if (c !== under) c.classList.remove("over"); });
    if (under !== drag.over) { drag.over = under; drag.overT = Date.now(); }
    if (under && Date.now() - drag.overT > 450) under.classList.add("over");
  }
  function endDrag(p) {
    if (!drag) return;
    var d = drag; drag = null;
    d.ghost.remove();
    d.el.style.opacity = "";
    var overEl = d.over && d.over.classList.contains("over") ? d.over : null;
    document.querySelectorAll(".cell.over").forEach(function (c) { c.classList.remove("over"); });
    var item = d.src ? d.src.it : { t: "a", k: dock[d.dockIdx] };
    if (!d.x) { render(); return; }
    var dockTop = H() - 14 - 92;
    // 1) 독에 놓기
    if (d.y > dockTop - 10 && item.t === "a") {
      if (d.dockIdx == null && dock.indexOf(item.k) < 0) {
        if (dock.length >= 10) { toast("독이 가득 찼어요"); render(); return; }
        dock.push(item.k);
        pages[d.src.pi].splice(d.src.ii, 1);
      }
      save("dock", dock); save("pages", pages); render(); return;
    }
    // 2) 폴더 만들기 / 넣기
    if (overEl && item.t === "a") {
      var tgt = itemAt(overEl.getAttribute("data-i"));
      if (removeSrc(d, item)) {
        if (tgt.pi === (d.src && d.src.pi) && d.src && d.src.ii < tgt.ii) tgt.ii--;
        var t = pages[tgt.pi][tgt.ii];
        if (t && t.t === "a") pages[tgt.pi][tgt.ii] = { t: "f", id: "f" + Date.now(), name: folderName(t.k, item.k), items: [t.k, item.k] };
        else if (t && t.t === "f") t.items.push(item.k);
        save("pages", pages); save("dock", dock); render();
      }
      return;
    }
    // 3) 자리 바꾸기: 가장 가까운 칸 차례로
    var pg = pages[page] ? page : pages.length - 1, pos = layoutPage(pages[pg]), best = pages[pg].length, bd = 1e9;
    pos.forEach(function (q, i) { if (!q) return; var xy = cellXY(q.c, q.r), cx = xy.x + 58, cy = xy.y + 58, dd = Math.pow(cx - d.x, 2) + Math.pow(cy - d.y, 2); if (dd < bd) { bd = dd; best = d.x > cx && i === pos.length - 1 ? i + 1 : i; } });
    if (removeSrc(d, item)) {
      if (d.src && d.src.pi === pg && d.src.ii < best) best--;
      pages[pg].splice(Math.max(0, best), 0, item);
      save("pages", pages); save("dock", dock);
    }
    render();
  }
  function removeSrc(d, item) {
    if (d.src) { pages[d.src.pi].splice(d.src.ii, 1); return true; }
    if (d.dockIdx != null) { dock.splice(d.dockIdx, 1); return true; }
    return false;
  }
  function folderName(k1, k2) {
    var a = byKey[k1], b = byKey[k2];
    if (a && b && a.cat === b.cat && a.cat >= 0) { for (var i = 0; i < CATS.length; i++) if (CATS[i][0] === a.cat) return CATS[i][1]; }
    return "새로운 폴더";
  }

  /* 폴더 */
  var openF = null;
  function openFolder(s) {
    var at = itemAt(s); openF = at;
    var n = $("folderName");
    n.value = at.it.name;
    n.readOnly = !document.body.classList.contains("edit");
    $("folderGrid").innerHTML = at.it.items.map(function (k) { return byKey[k] ? "<li>" + appHtml(byKey[k]) + "</li>" : ""; }).join("");
    $("folder").hidden = false;
  }
  $("folderName").addEventListener("change", function () { if (openF) { openF.it.name = this.value.trim() || openF.it.name; save("pages", pages); render(); } });
  $("folder").addEventListener("click", function (e) {
    var b = e.target.closest("[data-k]");
    if (b) { openApp(appOf(b.getAttribute("data-k"))); return; }
    if (!e.target.closest(".folder-box")) $("folder").hidden = true;
  });
  $("folder").addEventListener("contextmenu", function (e) {
    var b = e.target.closest("[data-k]"); if (!b || !openF) return;
    e.preventDefault();
    var k = b.getAttribute("data-k");
    ctxMenu(b, [{ t: "폴더에서 빼기", ic: "⇱", fn: function () {
      openF.it.items = openF.it.items.filter(function (x) { return x !== k; });
      pages[openF.pi].push({ t: "a", k: k });
      if (!openF.it.items.length) pages[openF.pi].splice(openF.ii, 1);
      $("folder").hidden = true; save("pages", pages); render();
    } }, { t: "앱 정보", ic: "ⓘ", fn: function () { if (A) A.appInfo(k.split("/")[0]); } }]);
  });
  document.addEventListener("contextmenu", function (e) {
    if (e.target.closest("#folder")) return;
    e.preventDefault();
    if (e.target.closest("#home, #dock")) longPress({ t: e.target });
  });

  /* 앱 보관함 · 카테고리 */
  document.addEventListener("input", function (e) {
    if (e.target.id === "libIn") { libQuery = e.target.value.trim(); var p = document.querySelector(".page.lib"); p.innerHTML = libHtml(); var li = $("libIn"); li.value = libQuery; li.focus(); }
  });
  $("libCat").addEventListener("click", function (e) {
    var b = e.target.closest("[data-k]");
    if (b) { openApp(appOf(b.getAttribute("data-k"))); return; }
    if (!e.target.closest(".lib-list")) $("libCat").hidden = true;
  });
  $("home").addEventListener("wheel", function (e) {
    if (topOverlay()) return;
    var lib = e.target.closest(".lib"), horiz = Math.abs(e.deltaX) > Math.abs(e.deltaY);
    // 앱 보관함: 위아래 휠은 목록 넘기기, 맨 위에서 위로 굴리거나 옆으로 밀면 앞 페이지로
    if (lib && !horiz && !(e.deltaY < 0 && lib.scrollTop <= 0)) return;
    var d = horiz ? e.deltaX : e.deltaY;
    if (Math.abs(d) < 30 || wheelLock) return;
    wheelLock = true; setTimeout(function () { wheelLock = false; }, 450);
    goPage(page + (d > 0 ? 1 : -1));
  }, { passive: true });
  var wheelLock = false;
  $("dots").addEventListener("click", function (e) {
    var i = Array.prototype.indexOf.call(this.children, e.target);
    if (i >= 0) goPage(i);
    else { var r = this.getBoundingClientRect(); goPage(e.clientX < r.left + r.width / 2 ? page - 1 : page + 1); }
  });

  /* ───────── Spotlight ───────── */
  var SET_ITEMS = [["배경화면", "wall"], ["홈 화면 및 앱 보관함", "home"], ["디스플레이 및 해상도", "display"], ["멀티태스킹 및 제스처", "multi"], ["키보드 단축키", "keys"], ["개인정보 보호 및 권한", "perm"], ["디스플레이 연결 · TV", "conn"], ["일반", "general"]];
  var spotSel = 0, spotItems = [];
  function openSpot() {
    closeOverlays();
    $("spot").hidden = false;
    $("spotIn").value = "";
    renderSpot();
    setTimeout(function () { $("spotIn").focus(); }, 60);
  }
  function renderSpot() {
    var q = $("spotIn").value.trim().toLowerCase(), html = "";
    spotItems = []; spotSel = 0;
    if (!q) {
      var ks = recent.filter(function (k) { return byKey[k]; }).slice(0, 7);
      if (ks.length < 7) preferred(10).forEach(function (k) { if (ks.length < 7 && ks.indexOf(k) < 0) ks.push(k); });
      html = '<div class="h">Siri 제안 대신 · 자주 쓰는 앱</div><div class="sugg">' + ks.map(function (k) { return appHtml(byKey[k]); }).join("") + "</div>";
    } else {
      var hits = apps.filter(function (a) { return match(a.label, q) || a.pkg.toLowerCase().indexOf(q) >= 0; }).slice(0, 12);
      var sets = SET_ITEMS.filter(function (s) { return match(s[0], q) || match("설정", q); });
      hits.forEach(function (a) { spotItems.push({ app: a }); });
      sets.forEach(function (s) { spotItems.push({ set: s }); });
      if (hits.length) html += '<div class="h">' + (hits.length === 1 ? "상위 히트" : "앱") + "</div>" + hits.map(function (a, i) { return '<button type="button" class="lrow' + (i === 0 ? " sel" : "") + '" data-s="' + i + '"><img src="' + icon(a) + '" alt="">' + esc(a.label) + "<small>앱</small></button>"; }).join("");
      if (sets.length) html += '<div class="h">설정</div>' + sets.map(function (s, j) { var i = hits.length + j; return '<button type="button" class="lrow' + (i === 0 ? " sel" : "") + '" data-s="' + i + '"><span style="width:40px;text-align:center">⚙︎</span>' + esc(s[0]) + "<small>덜누름 사과 런처</small></button>"; }).join("");
      if (!spotItems.length) html = '<div class="h">\'' + esc(q) + "'에 대한 결과 없음</div>";
    }
    $("spotRes").innerHTML = html;
  }
  function pickSpot(i) {
    var it = spotItems[i]; if (!it) return;
    if (it.app) openApp(it.app); else { closeOverlays(); openSettings(it.set[1]); }
  }
  $("spotIn").addEventListener("input", renderSpot);
  $("spotIn").addEventListener("keydown", function (e) {
    if (e.key === "Enter") { pickSpot(spotSel); e.preventDefault(); }
    else if (e.key === "ArrowDown" || e.key === "ArrowUp") {
      spotSel = Math.max(0, Math.min(spotItems.length - 1, spotSel + (e.key === "ArrowDown" ? 1 : -1)));
      document.querySelectorAll("#spotRes .lrow").forEach(function (r) { r.classList.toggle("sel", +r.getAttribute("data-s") === spotSel); });
      e.preventDefault();
    } else if (e.key === "Escape") $("spot").hidden = true;
  });
  $("spot").addEventListener("click", function (e) {
    var r = e.target.closest("[data-s]"); if (r) { pickSpot(+r.getAttribute("data-s")); return; }
    var b = e.target.closest("[data-k]"); if (b) { openApp(appOf(b.getAttribute("data-k"))); return; }
    if (!e.target.closest(".spot-box")) $("spot").hidden = true;
  });

  /* ───────── 제어 센터 ───────── */
  function openCC() { closeOverlays(); renderCC(); $("cc").hidden = false; }
  function renderCC() {
    var q = A ? J(A.quick(), {}) : { vol: 7, volMax: 15, canWrite: true, bright: 160, rotate: true, torch: false, saver: false };
    var n = A ? J(A.notis(), {}) : {}, s = A ? J(A.status(), {}) : { wifi: true };
    var vp = q.volMax ? q.vol / q.volMax : 0, bp = (q.bright || 128) / 255;
    var m = function (id, e, label, on, cls) { return '<button type="button" class="m' + (on ? " on" : "") + (cls ? " " + cls : "") + '" data-q="' + id + '" aria-label="' + label + '"><span class="e">' + e + "</span><small>" + label + "</small></button>"; };
    $("ccGrid").innerHTML =
      '<div class="m big"><button type="button" class="c' + (s.wifi ? " on" : "") + '" data-q="wifi" aria-label="Wi-Fi">📶</button><button type="button" class="c" data-q="bt" aria-label="블루투스">ᛒ</button>' +
      '<button type="button" class="c" data-q="cast" aria-label="화면 미러링">📺</button><button type="button" class="c' + (q.saver ? " on o" : "") + '" data-q="saver" aria-label="저전력 모드">🔋</button></div>' +
      '<div class="m slider" data-sl="bright" aria-label="밝기"><div class="fill" style="height:' + Math.round(bp * 100) + '%"></div><span class="e">☀︎</span></div>' +
      '<div class="m slider" data-sl="vol" aria-label="음량"><div class="fill" style="height:' + Math.round(vp * 100) + '%"></div><span class="e">🔊</span></div>' +
      '<button type="button" class="m wide' + (n.dnd ? " on" : "") + '" data-q="dnd"><span class="c">🌙</span>' + (n.dnd ? "방해 금지 켜짐" : "집중 모드") + "</button>" +
      m("rotate", q.rotate ? "🔓" : "🔒", q.rotate ? "자동 회전" : "회전 잠금", !q.rotate) +
      m("stage", "▣", "스테이지 매니저", stage()) +
      m("torch", "🔦", "손전등", q.torch) + m("shot", "📷", "화면 캡처") + m("timer", "⏱", "시계") + m("calc", "🧮", "계산기") +
      m("lock", "🔒", "화면 잠금") + m("setup", "⚙︎", "설정");
    // 밝기 · 음량 끌기
    document.querySelectorAll("#ccGrid [data-sl]").forEach(function (sl) {
      function set(e) {
        var r = sl.getBoundingClientRect(), v = Math.max(0, Math.min(1, (r.bottom - e.clientY) / r.height));
        sl.querySelector(".fill").style.height = Math.round(v * 100) + "%";
        if (!A) return;
        if (sl.getAttribute("data-sl") === "vol") A.setVolume(Math.round(v * (q.volMax || 15)));
        else if (!A.setBright(Math.max(1, Math.round(v * 255)))) { $("cc").hidden = true; toast("'시스템 설정 수정'을 허용하면 밝기를 바꿀 수 있어요"); A.openPanel("write"); }
      }
      sl.onpointerdown = function (e) { e.stopPropagation(); sl.setPointerCapture(e.pointerId); set(e); sl.onpointermove = set; };
      sl.onpointerup = function () { sl.onpointermove = null; };
    });
  }
  $("cc").addEventListener("click", function (e) {
    var b = e.target.closest("[data-q]");
    if (!b) { if (!e.target.closest(".cc-grid")) $("cc").hidden = true; return; }
    var q = b.getAttribute("data-q");
    if (!A) return;
    if (q === "wifi") A.openPanel("internet");
    else if (q === "bt") A.openPanel("bt");
    else if (q === "cast") A.castSettings();
    else if (q === "saver") A.openPanel("saver");
    else if (q === "dnd") { var n = J(A.notis(), {}); if (!n.access) { toast("알림 접근을 허용하면 집중 모드를 켤 수 있어요"); A.openPanel("noti"); } else A.dnd(!n.dnd); }
    else if (q === "rotate") { if (!A.setRotate(!J(A.quick(), {}).rotate)) { toast("'시스템 설정 수정'을 허용해 주세요"); A.openPanel("write"); } }
    else if (q === "stage") { if (!info.freeform) { toast("먼저 설정 → 멀티태스킹에서 자유 창을 켜 주세요"); } else { save("stage", !stage()); toast(stage() ? "스테이지 매니저 켬 · 앱이 창으로 열려요" : "스테이지 매니저 끔 · 앱이 전체 화면으로 열려요"); } }
    else if (q === "torch") A.torch();
    else if (q === "shot") { $("cc").hidden = true; setTimeout(function () { if (!A.global("shot")) toast("화면 캡처는 접근성 연결이 필요해요"); }, 350); return; }
    else if (q === "timer") { openApp(byPkg("com.google.android.deskclock") || byPkg("com.android.deskclock")); return; }
    else if (q === "calc") { openApp(byPkg("com.google.android.calculator") || byPkg("com.android.calculator2") || byPkg("com.miui.calculator")); return; }
    else if (q === "lock") { if (!A.global("lock")) toast("화면 잠금은 접근성 연결이 필요해요"); }
    else if (q === "setup") { $("cc").hidden = true; openSettings(); return; }
    setTimeout(renderCC, 350);
  });

  /* ───────── 알림 센터 ───────── */
  function openNC() { closeOverlays(); renderNC(); $("nc").hidden = false; }
  function renderNC() {
    var now = new Date(), n = A ? J(A.notis(), {}) : { access: true, items: [{ key: "a", pkg: "com.google.android.gm", app: "Gmail", title: "김대리", text: "회의 자료 첨부했습니다.", time: Date.now() - 3e5, clear: true }] };
    var items = n.items || [];
    var html = '<div class="nc-time"><div class="d">' + now.toLocaleDateString("ko-KR", { month: "long", day: "numeric", weekday: "long" }) + '</div><div class="t">' + now.toLocaleTimeString("ko-KR", { hour: "numeric", minute: "2-digit", hour12: false }) + '</div></div><div class="nc-list"><div class="nc-h"><span>알림 센터</span>' + (items.length ? '<button type="button" data-n="all" aria-label="모두 지우기">✕</button>' : "") + "</div>";
    if (!n.access) html += '<button type="button" class="ncard" data-n="perm"><div class="tx"><b>알림을 여기서 보려면</b><p>알림 접근에서 \'덜누름 사과 런처 알림 센터\'를 켜 주세요. 보여 주기만 하고 저장 · 전송하지 않아요.</p></div></button>';
    else if (!items.length) html += '<div class="nc-empty">알림 없음</div>';
    html += items.map(function (x) {
      var a = byPkg(x.pkg), m = Math.round((Date.now() - x.time) / 60000);
      return '<div class="ncard" data-key="' + esc(x.key) + '">' + (a ? '<img src="' + icon(a) + '" alt="">' : "") + '<div class="tx"><b>' + esc(x.title || x.app) + "</b><p>" + esc(x.text) + '</p></div><span class="tm">' + (m < 1 ? "지금" : m < 60 ? m + "분 전" : Math.round(m / 60) + "시간 전") + "</span>" + (x.clear ? '<button type="button" class="x" data-x="' + esc(x.key) + '" aria-label="지우기">✕</button>' : "") + "</div>";
    }).join("") + "</div>";
    $("nc").innerHTML = html;
  }
  $("nc").addEventListener("click", function (e) {
    var x = e.target.closest("[data-x]"); if (x) { A.notiDismiss(x.getAttribute("data-x")); x.closest(".ncard").remove(); return; }
    var nb = e.target.closest("[data-n]");
    if (nb) { if (nb.getAttribute("data-n") === "all") { A.notiDismiss(""); setTimeout(renderNC, 300); } else A.openPanel("noti"); return; }
    var c = e.target.closest(".ncard[data-key]"); if (c && A) { A.notiOpen(c.getAttribute("data-key")); closeOverlays(); return; }
    if (!e.target.closest(".nc-list")) $("nc").hidden = true;
  });
  function refreshBadges() {
    var n = A ? J(A.notis(), {}) : {}, c = {};
    (n.items || []).forEach(function (x) { c[x.pkg] = (c[x.pkg] || 0) + 1; });
    var changed = JSON.stringify(c) !== JSON.stringify(notiCount);
    notiCount = c;
    return changed;
  }

  /* ───────── 설정 (iPad 설정 앱 모양) ───────── */
  var SET = [
    ["general", "일반", "#8e8e93", "⚙︎"], ["home", "홈 화면 및 앱 보관함", "#5856d6", "▦"], ["wall", "배경화면", "#32ade6", "❀"],
    ["display", "디스플레이 및 해상도", "#0a84ff", "☀︎"], ["multi", "멀티태스킹 및 제스처", "#636366", "▣"], ["keys", "키보드 단축키", "#8e8e93", "⌘"],
    ["perm", "개인정보 보호 및 권한", "#0a84ff", "✋"], ["conn", "디스플레이 연결 · TV", "#34c759", "📺"]
  ];
  var setCur = "general", dens = null;
  var SETTING_RESTART = load("pendingRestart", {});
  function openSettings(sec) {
    closeOverlays();
    info = A ? J(A.info(), info) : info;
    setCur = sec || setCur;
    $("settings").hidden = false;
    renderSettings();
    if (info.shizuku && info.shizuku.granted && !dens) call("densityInfo").then(function (d) { if (d) { dens = d; if (setCur === "display") renderSettings(); } });
  }
  function sw(on, id) { return '<button type="button" class="sw' + (on ? " on" : "") + '" data-sw="' + id + '" role="switch" aria-checked="' + !!on + '"></button>'; }
  function row(label, right, sub, attrs) { return '<div class="sr"' + (attrs || "") + '><span class="grow">' + label + (sub ? '<span class="sub">' + sub + "</span>" : "") + "</span>" + (right || "") + "</div>"; }
  function grp(h, rows, f) { return (h ? '<div class="sg-h">' + h + "</div>" : "") + '<div class="sg">' + rows.join("") + "</div>" + (f ? '<div class="sg-f">' + f + "</div>" : ""); }
  function act(label, id, red) { return '<div class="sr btn' + (red ? " red" : "") + '" data-act="' + id + '" role="button">' + label + "</div>"; }
  function stat(ok, okT, noT) { return '<span class="' + (ok ? "ok" : "no") + '">' + (ok ? okT || "켜짐" : noT || "꺼짐") + "</span>"; }
  function renderSettings() {
    $("setSide").innerHTML = '<h2>설정</h2><div class="grp">' + SET.map(function (s) { return '<button type="button" data-sec="' + s[0] + '"' + (s[0] === setCur ? ' class="on"' : "") + '><span class="sq" style="background:' + s[2] + '">' + s[3] + "</span>" + s[1] + "</button>"; }).join("") + "</div>";
    var sec = SET.filter(function (s) { return s[0] === setCur; })[0];
    $("setTitle").textContent = sec ? sec[1] : "설정";
    var s = info.settings || {}, sh = info.shizuku || {}, can = !!sh.granted, h = "";
    var q = A ? J(A.quick(), {}) : {}, nn = A ? J(A.notis(), {}) : {}, f = A ? J(A.fsRoots(), {}) : {};
    switch (setCur) {
      case "general":
        h = grp("", [row("이름", '<span class="v">덜누름 사과 런처</span>'), row("버전", '<span class="v">' + esc(info.version || "") + "</span>"), row("기기", '<span class="v">' + esc(info.model || "") + "</span>"), row("안드로이드", '<span class="v">' + esc(info.android || "") + "</span>")]) +
          grp("홈 앱", [row("덜누름 사과 런처를 홈 앱으로", stat(info.defaultHome, "사용 중", "아님"), "홈 단추를 누르면 이 화면이 나와요"), info.defaultHome ? "" : act("홈 앱 고르기", "home")], "원래 홈으로 돌아가려면 같은 곳에서 다시 고르면 돼요.") +
          grp("", [act("안드로이드 설정 열기", "android")], "덜누름 사과 런처는 인터넷 권한이 없어요. 홈 화면 배치 · 설정은 이 기기 안에만 저장돼요.");
        break;
      case "home":
        h = grp("화면 크기", ['<div class="sr"><div class="seg grow">' + [["아주 작게", .65], ["작게", .8], ["보통", .9], ["크게", 1]].map(function (z) { return '<button type="button" data-zoom="' + z[1] + '"' + (zoom === z[1] ? ' class="on"' : "") + ">" + z[0] + "</button>"; }).join("") + "</div></div>"], "아이콘 · 글자 · 독 크기를 함께 바꿔요. 기본은 '작게'예요.") +
          grp("새로 설치한 앱", [row("홈 화면에 추가", sw(load("newToHome", true), "newToHome"), "끄면 앱 보관함에만 들어가요")]) +
          grp("독", [row("독에 제안 앱 및 최근 사용한 앱 보기", sw(load("dockRecent", true), "dockRecent"))]) +
          grp("", [act("홈 화면 편집", "edit"), act("홈 화면 배치 초기화", "reset", true)]);
        break;
      case "wall":
        var w = wall, hasP = A ? A.hasWallPhoto() : !!w.v;
        h = grp("배경화면", ['<div class="walls">' + [["w1", "새벽"], ["w2", "노을"], ["w3", "바다"], ["w4", "밤"]].map(function (x) { return '<button type="button" class="' + x[0] + (w.kind === x[0] ? " on" : "") + '" data-wall="' + x[0] + '"><span>' + x[1] + "</span></button>"; }).join("") +
          (hasP ? '<button type="button" class="photo' + (w.kind === "photo" ? " on" : "") + '" data-wall="photo"><span>내 사진</span></button>' : "") +
          '<button type="button" class="system' + (w.kind === "system" ? " on" : "") + '" data-wall="system"><span>안드로이드</span></button></div>', act(hasP ? "다른 사진 고르기" : "사진 고르기", "pick")]) +
          (w.kind === "photo" ? grp("사진 맞춤", ['<div class="sr"><div class="seg grow"><button type="button" data-fit="0"' + (!w.fit ? ' class="on"' : "") + '>화면 채우기</button><button type="button" data-fit="1"' + (w.fit ? ' class="on"' : "") + ">사진 전체</button></div></div>"]) : "") +
          grp("어둡게", ['<div class="sr"><div class="seg grow">' + [[0, "없음"], [.2, "조금"], [.4, "많이"]].map(function (d) { return '<button type="button" data-dim="' + d[0] + '"' + ((w.dim || 0) === d[0] ? ' class="on"' : "") + ">" + d[1] + "</button>"; }).join("") + "</div></div>"], "아이콘 이름이 잘 보이게 배경을 어둡게 해요.");
        break;
      case "display":
        var cur = (dens && dens.current) || info.dpi, base = (dens && dens.physical) || info.dpiBase || cur || 320;
        h = grp("해상도 (모든 앱)", can ? [["기본", 1], ["넓게", .85], ["더 넓게", .75], ["가장 넓게", .65]].map(function (r) { var dpi = Math.round(base * r[1] / 4) * 4; return row(r[0] + ' <span class="v">· ' + dpi + " dpi</span>", Math.abs(cur - dpi) <= 4 ? '<span class="ok">✓</span>' : '<button type="button" class="lk" data-res="' + (r[1] === 1 ? 0 : dpi) + '">사용</button>'); })
          : [row("지금 " + cur + " dpi", '<span class="no">Shizuku 필요</span>', "설정 → 디스플레이 → 화면 크기를 가장 작게, 또는 개발자 옵션 → 최소 너비를 키우면 돼요")], "넓힐수록 글자 · 아이콘이 작아지고 한 화면에 더 많이 보여요. 다시 시작하지 않아도 바로 바뀌어요.") +
          grp("", [row("밝기 · 자동 회전 바꾸기", stat(q.canWrite, "허용됨", "허용 안 됨"), "제어 센터의 밝기 · 회전 잠금"), q.canWrite ? "" : act("허용하기", "write")]);
        break;
      case "multi":
        var ff = !!info.freeform, ffSet = s.enable_freeform_support === 1;
        h = grp("멀티태스킹 단추 (•••)", [row("앱 위 멀티태스킹 단추", stat(info.a11y && info.windowBars !== false), "앱 위 가운데 ••• → 전체 화면 · Split View · 창 · 홈 · 닫기. 키보드 단축키도 이걸로 받아요"),
          info.a11y || info.overlay ? row("단추 보이기", sw(info.windowBars !== false, "windowBars")) : "",
          info.a11y ? "" : row("간단히: 다른 앱 위에 표시", stat(info.overlay, "허용됨", "허용 안 됨"), "접근성 없이도 홈에서 연 앱 위에 ••• (홈 · 창으로 · 내리기)"),
          info.a11y || info.overlay ? "" : act("다른 앱 위에 표시 허용", "overlay"),
          info.a11y ? "" : row("사용 정보 접근 (선택)", stat(info.usage, "허용됨", "허용 안 됨"), "맨 앞 앱 이름을 정확히 알기"),
          info.a11y || info.usage ? "" : act("사용 정보 접근 허용", "usage"),
          info.a11y ? "" : act("모든 기능: 접근성 설정 열기 → '덜누름 사과 런처 멀티태스킹' 켜기", "a11y"),
          info.a11y ? "" : act("'제한된 설정'으로 막히면: 앱 정보 열기 → ⋮ → 제한된 설정 허용", "appinfo")],
          "창 위치 · 앱 이름만 확인하고 화면 내용은 읽지 않아요. 접근성이 없으면 ✕는 '내리기'로 동작해요.") +
          grp("스테이지 매니저 (창으로 쓰기)", [row("앱을 창으로 띄우기 (자유 창)", ff ? stat(true) : stat(false, "", ffSet || SETTING_RESTART.ff ? "다시 시작 필요" : "꺼짐")),
            can ? act(ffSet ? "자유 창 다시 켜기" : "자유 창 켜기", "ff-on") : act("개발자 옵션 열기", "dev"),
            row("스테이지 매니저", sw(stage(), "stage"), "켜면 홈에서 연 앱이 창으로 열려요")],
          can ? "켠 뒤 태블릿을 다시 시작하면 적용돼요." : "개발자 옵션 → <b>자유 형식 창 사용</b> · <b>앱 크기 조정 강제 허용</b> 켜기 → 다시 시작") +
          grp("Shizuku", [row("Shizuku 연결", sh.granted ? stat(true, "연결됨") : '<span class="no">' + (sh.running ? "허락 필요" : sh.installed ? "꺼져 있음" : "설치 안 됨") + "</span>", "창 끌어 옮기기 · 크기 손잡이 · 바로 닫기 · 해상도 · 숨은 설정 켜기"), sh.granted ? "" : act(sh.running ? "덜누름 사과 런처 허락하기" : "Shizuku 열기 · 설치", "shizuku"),
            can ? act(info.sysCaption ? "안드로이드 자체 창 막대 끄기" : "안드로이드 자체 창 막대 켜기 시도 (14 이상)", "sys") : "",
            can && !info.a11y && !info.overlay ? act("접근성 없이: 다른 앱 위에 표시 허용", "overlay") : ""]) +
          (SETTING_RESTART.ff || (ffSet && !ff) ? grp("", [can ? act("지금 다시 시작", "reboot", true) : row("태블릿을 다시 시작하면 적용돼요", "")]) : "");
        break;
      case "keys":
        h = grp("", [row("키보드 단축키 사용", sw(A ? A.getPref("shortcuts", true) : true, "shortcuts"), info.a11y ? "" : "접근성의 '덜누름 사과 런처 멀티태스킹'을 켜야 동작해요")]) +
          grp("화면 자판", [row("실물 키보드", stat(kbd, "연결됨", "없음")),
            (info.shizuku || {}).granted ? row("키보드 연결 시 화면 자판 숨기기 (모든 앱)", sw(!info.imeHard, "imeHide")) : act("키보드 설정 열기 → 물리 키보드 → 화면 키보드 표시 끄기", "hardkbd")],
            "덜누름 사과 런처 안의 검색창은 키보드가 연결돼 있으면 화면 자판을 띄우지 않아요.") +
          '<div class="sg-h">⌘ = 키보드의 윈도우(⊞) · 메타 키</div><div class="sg"><table class="keys">' +
          [["⌘ + 스페이스", "Spotlight 검색"], ["⌘ + H", "홈 화면"], ["⌘ + Tab", "앱 전환기"], ["⌘ + Q", "앱 닫기"], ["⌘ + ← →", "Split View 왼쪽 · 오른쪽"], ["⌘ + ↑", "창 크게"], ["⌘ + ↓", "홈으로"],
           ["⌘ + Shift + A", "앱 보관함"], ["⌘ + Shift + C", "제어 센터"], ["⌘ + Shift + N", "알림 센터"], ["⌘ + Shift + 3 / 4", "화면 캡처"], ["⌘ + L", "화면 잠금"], ["⌘ + ,", "설정"]]
            .map(function (r) { return "<tr><td><kbd>" + r[0] + "</kbd></td><td>" + r[1] + "</td></tr>"; }).join("") + "</table></div>";
        break;
      case "perm":
        h = grp("", [row("알림 접근", stat(nn.access, "허용됨", "허용 안 됨"), "알림 센터 · 앱 아이콘 숫자 배지 · 집중 모드"), nn.access ? "" : act("허용하기", "noti"),
          row("시스템 설정 수정", stat(q.canWrite, "허용됨", "허용 안 됨"), "밝기 · 회전 잠금"), q.canWrite ? "" : act("허용하기", "write"),
          row("접근성: 멀티태스킹", stat(info.a11y, "켜짐", "꺼짐"), "••• 단추 · 단축키 · 화면 잠금 · 캡처"), info.a11y ? "" : act("켜기", "a11y")]) +
          grp("노트북처럼", [row("키보드를 떼면 화면 잠그기", sw(A ? A.getPref("lockOnKbd", false) : false, "lockOnKbd"))], "덜누름 사과 런처는 인터넷 권한이 없어 어떤 정보도 밖으로 보내지 않아요.");
        break;
      case "conn":
        var tvd = (info.displays || []).filter(function (d) { return d.tv; })[0], mon = s.force_desktop_mode_on_external_displays === 1;
        h = grp("TV에 무선 연결 (AirPlay 대신 Miracast)", [row("연결 상태", tvd ? stat(true, "연결됨 · " + tvd.w + "×" + tvd.h) : stat(false, "", "연결 안 됨"), "TV에서 화면 미러링(삼성: 소스 → 화면 미러링 · LG: Screen Share)을 켜고 같은 와이파이에서"), act(tvd ? "연결 끊기 · 다른 TV" : "TV 찾기", "cast")]) +
          grp("외부 모니터 · TV에 따로 홈 화면", [row("외부 화면 데스크톱 모드", mon ? stat(true) : stat(false)), can ? act(mon ? "다시 켜기" : "켜기", "mon-on") : act("개발자 옵션 열기", "dev")], "켜고 다시 시작하면 USB-C 모니터 · 무선 TV에 덜누름 사과 런처 홈 화면이 따로 떠요.") +
          grp("연결된 화면", (info.displays || []).map(function (d) { return row(d.main ? "태블릿" : d.tv ? "무선 TV" : "화면 #" + d.id, '<span class="v">' + d.w + "×" + d.h + (d.here ? " · 지금 여기" : "") + "</span>"); }));
        break;
    }
    $("setBody").innerHTML = h;
  }
  $("settings").addEventListener("click", async function (e) {
    if (e.target === $("settings")) { $("settings").hidden = true; return; }
    var sb = e.target.closest("[data-sec]"); if (sb) { setCur = sb.getAttribute("data-sec"); renderSettings(); $("setBody").scrollTop = 0; return; }
    var z = e.target.closest("[data-zoom]"); if (z) { zoom = +z.getAttribute("data-zoom"); save("zoom2", zoom); applyZoom(); render(); renderSettings(); return; }
    var wb = e.target.closest("[data-wall]"); if (wb) { setWall({ kind: wb.getAttribute("data-wall") }); renderSettings(); return; }
    var fb = e.target.closest("[data-fit]"); if (fb) { setWall({ fit: fb.getAttribute("data-fit") === "1" }); renderSettings(); return; }
    var db = e.target.closest("[data-dim]"); if (db) { setWall({ dim: +db.getAttribute("data-dim") }); renderSettings(); return; }
    var rb = e.target.closest("[data-res]");
    if (rb && A) { toast("해상도를 바꾸는 중…"); var d = await call("density", +rb.getAttribute("data-res")); if (d) { dens = d; toast(d.ok ? d.current + " dpi로 바꿨어요" : "바꾸지 못했어요"); } renderSettings(); return; }
    var swb = e.target.closest("[data-sw]");
    if (swb) {
      var id = swb.getAttribute("data-sw"), on = !swb.classList.contains("on");
      if (id === "newToHome" || id === "dockRecent") { save(id, on); renderDock(); }
      else if (id === "stage") { if (on && !info.freeform) { toast("먼저 자유 창을 켜 주세요"); return; } save("stage", on); }
      else if (id === "windowBars" && A) A.windowBars(on);
      else if (id === "imeHide") { var ri = await call("imeHard", !on); toast(ri && ri.ok ? (on ? "키보드를 연결하면 화면 자판이 안 떠요" : "화면 자판도 같이 떠요") : "바꾸지 못했어요"); }
      else if ((id === "shortcuts" || id === "lockOnKbd") && A) A.setPref(id, on);
      info = A ? J(A.info(), info) : info; renderSettings(); return;
    }
    var ab = e.target.closest("[data-act]"); if (!ab) return;
    var a = ab.getAttribute("data-act");
    if (a === "edit") { closeOverlays(); setEdit(true); return; }
    if (a === "reset") { alertBox({ title: "홈 화면 배치를 초기화할까요?", text: "앱은 지워지지 않아요. 위젯 · 폴더 · 아이콘 자리가 처음처럼 돌아가요.", buttons: [{ t: "초기화", red: true }, { t: "취소", cancel: true }] }).then(function (r) { if (r) { save("pages", null); save("dock", null); initLayout(); render(); toast("처음 배치로 돌렸어요"); } }); return; }
    if (a === "pick") { if (A) { toast("배경화면으로 쓸 사진을 골라 주세요"); A.pickWallpaper(); } return; }
    if (!A) return;
    if (a === "home") A.openHomeSettings();
    else if (a === "android") A.openSettings();
    else if (a === "write" || a === "noti") A.openPanel(a);
    else if (a === "a11y") A.openA11y();
    else if (a === "dev") A.openDevOptions();
    else if (a === "overlay") A.requestOverlay();
    else if (a === "usage") A.requestUsage();
    else if (a === "appinfo") A.appDetails();
    else if (a === "hardkbd") A.openPanel("hardkbd");
    else if (a === "shizuku") A.requestShizuku();
    else if (a === "cast") A.castSettings();
    else if (a === "reboot") { alertBox({ title: "다시 시작할까요?", buttons: [{ t: "다시 시작", red: true }, { t: "취소", cancel: true }] }).then(function (r) { if (r) A.reboot(); }); return; }
    else if (a === "sys") { var r1 = await call("systemCaption", !info.sysCaption); toast(r1 && r1.ok ? "바꿨어요 · 다시 시작하면 적용돼요" : "바꾸지 못했어요"); }
    else if (a === "ff-on") {
      var ok = true, keys = ["enable_freeform_support", "force_resizable_activities"].concat(info.sdk >= 31 ? ["enable_non_resizable_multi_window"] : []);
      for (var i = 0; i < keys.length; i++) { var r2 = await call("setting", keys[i], true); ok = ok && r2 && r2.ok; }
      SETTING_RESTART.ff = true; save("pendingRestart", SETTING_RESTART);
      toast(ok ? "자유 창을 켰어요 · 다시 시작하면 적용돼요" : "바꾸지 못했어요");
    } else if (a === "mon-on") {
      var r3 = await call("setting", "force_desktop_mode_on_external_displays", true);
      toast(r3 && r3.ok ? "켰어요 · 다시 시작하면 적용돼요" : "바꾸지 못했어요");
    }
    info = J(A.info(), info); renderSettings();
  });
  $("setClose").addEventListener("click", function () { $("settings").hidden = true; });

  /* ───────── 배경화면 ───────── */
  var wall = (function () { var w = load("wall", null); return w && typeof w === "object" ? w : { kind: "w1", fit: false, dim: 0, v: 0 }; })();
  function applyWall() {
    var k = wall.kind;
    if (k === "photo" && !(A ? A.hasWallPhoto() : wall.v)) k = wall.kind = "w1";
    $("wall").className = (k === "w1" ? "" : k) + (k === "photo" && wall.fit ? " fit" : "");
    document.documentElement.style.setProperty("--wallimg", 'url("https://dex.local/wall?v=' + (wall.v || 0) + '")');
    $("wall").style.setProperty("--dim", String(wall.dim || 0));
    if (A && A.systemWallpaper) A.systemWallpaper(k === "system");
  }
  function setWall(p) { for (var x in p) wall[x] = p[x]; save("wall", wall); applyWall(); }

  /* ───────── 기기 신호 ───────── */
  function others() { return (info.displays || []).filter(function (d) { return !d.here; }); }
  function loadAll() {
    info = A ? J(A.info(), {}) : { version: "0.1.0", sdk: 34, android: "14", model: "태블릿", displays: [{ id: 0, main: true, here: true, w: 2560, h: 1600 }], freeform: true, settings: {}, shizuku: {}, a11y: false };
    apps = A ? J(A.apps(), []) : [];
    byKey = {}; apps.forEach(function (a) { byKey[key(a)] = a; });
    vis = A && A.visibleApps ? J(A.visibleApps(), vis) : vis;
    refreshBadges();
  }
  Dex.event = function (e) {
    if (e === "kbd") { applyKbd(); if (!$("settings").hidden) renderSettings(); return; }
    if (e === "wall:ok") { setWall({ kind: "photo", v: Date.now() }); toast("배경화면을 바꿨어요"); if (!$("settings").hidden) renderSettings(); return; }
    if (e === "wall:fail") { toast("사진을 불러오지 못했어요"); return; }
    if (e === "cast:none") { toast("이 태블릿에서 무선 디스플레이를 찾지 못했어요"); return; }
    if (e.indexOf("cmd:") === 0) {
      var c = e.slice(4);
      if (c === "search" || c === "start") { if (!$("spot").hidden) $("spot").hidden = true; else openSpot(); }
      else if (c === "home" || c === "desktop") { closeOverlays(); setEdit(false); goPage(0); }
      else if (c === "control" || c === "quick") { if ($("cc").hidden) openCC(); else $("cc").hidden = true; }
      else if (c === "noti") { if ($("nc").hidden) openNC(); else $("nc").hidden = true; }
      else if (c === "library") { closeOverlays(); goPage(pages.length); }
      else if (c === "setup") openSettings();
      else if (c === "files") openApp(byPkg("com.google.android.documentsui") || byPkg("com.google.android.apps.nbu.files"));
      return;
    }
    if (e === "home") { if (topOverlay()) closeOverlays(); else if (document.body.classList.contains("edit")) setEdit(false); else goPage(0); return; }
    if (e === "apps") { loadAll(); sync(); render(); return; }
    if (e === "windows") { vis = A ? J(A.visibleApps(), vis) : vis; renderDock(); return; }
    if (e === "notis") { if (refreshBadges()) render(); if (!$("nc").hidden) renderNC(); return; }
    if (e === "displays" || e === "resume" || e === "setup") {
      info = A ? J(A.info(), info) : info;
      if (info.freeform) { SETTING_RESTART.ff = false; save("pendingRestart", SETTING_RESTART); }
      if (!$("settings").hidden) renderSettings();
      if (e === "resume") { if (refreshBadges()) render(); renderDock(); }
    }
  };
  document.addEventListener("keydown", function (e) {
    if (e.key === "Escape") { Dex.back(); e.preventDefault(); return; }
    if (topOverlay() || /INPUT/.test(e.target.tagName)) return;
    if (e.key === "ArrowRight") goPage(page + 1);
    else if (e.key === "ArrowLeft") goPage(page - 1);
    else if (e.key.length === 1 && !e.ctrlKey && !e.altKey && !e.metaKey && page < pages.length) { openSpot(); }
  });
  window.addEventListener("resize", function () { applyZoom(); render(); });

  // 처음: 홈 앱 · 멀티태스킹 안내 (한 번)
  function firstRun() {
    if (load("welcomed", false) || SELFTEST) return;
    save("welcomed", true);
    alertBox({ title: "덜누름 사과 런처에 오신 것을 환영해요", text: "홈 앱으로 고르고, 접근성에서 '덜누름 사과 런처 멀티태스킹'을 켜면 앱 위 ••• 단추와 ⌘ 단축키를 쓸 수 있어요. 화면 위에서 아래로 쓸면 알림 센터(왼쪽) · 제어 센터(오른쪽), 가운데를 아래로 쓸면 검색이에요.",
      buttons: [{ t: "설정 열기", bold: true }, { t: "나중에", cancel: true }] }).then(function (r) { if (r) openSettings("multi"); });
  }

  document.addEventListener("dragstart", function (e) { e.preventDefault(); });

  /* 실물 키보드가 연결돼 있으면 화면 자판을 띄우지 않음 */
  var kbd = false;
  function applyKbd() {
    kbd = !!(A && A.hardKeyboard ? A.hardKeyboard() : info.kbd);
    document.querySelectorAll("input").forEach(function (i) { if (kbd) i.setAttribute("inputmode", "none"); else i.removeAttribute("inputmode"); });
  }
  new MutationObserver(function () { if (kbd) document.querySelectorAll("input:not([inputmode])").forEach(function (i) { i.setAttribute("inputmode", "none"); }); })
    .observe(document.body, { childList: true, subtree: true });

  /* 마우스를 쓰면 올렸을 때 커지는 효과 켜기 (손가락으로 누를 땐 끔) */
  document.addEventListener("pointermove", function (e) { document.body.classList.toggle("mouse", e.pointerType === "mouse"); }, { passive: true });
  /* 독 확대 (맥처럼 가까운 아이콘일수록 크게) */
  var dockEl = $("dock");
  dockEl.addEventListener("pointermove", function (e) {
    if (e.pointerType !== "mouse" || document.body.classList.contains("edit")) return;
    dockEl.classList.add("mag");
    var x = e.clientX;
    dockEl.querySelectorAll(".app .ic").forEach(function (ic) {
      var r = ic.getBoundingClientRect(), c = r.left + r.width / 2, d = (x - c) / (110 * zoom);
      ic.parentNode.style.setProperty("--s", (1 + 0.55 * Math.exp(-d * d)).toFixed(3));
    });
  });
  dockEl.addEventListener("pointerleave", function () {
    dockEl.classList.remove("mag");
    dockEl.querySelectorAll(".app").forEach(function (a) { a.style.removeProperty("--s"); });
  });
  /* ───────── 시작 ───────── */
  applyZoom();
  loadAll();
  applyWall();
  applyKbd();
  initLayout();
  render();
  setInterval(function () { document.querySelectorAll(".w-bat").forEach(function (w) { w.innerHTML = widgetHtml({ kind: "bat" }) + '<span class="minus" data-rm="w">−</span>'; }); }, 60000);
  setTimeout(firstRun, 800);

  if (SELFTEST) {
    log("READY " + JSON.stringify(info) + " apps=" + apps.length);
    setTimeout(function () {
      log("SHOT-DESK");
      setTimeout(function () {
        goPage(pages.length); log("SHOT-DRAWER");
        setTimeout(function () {
          goPage(0); openSettings("multi"); log("SHOT-SETUP");
          setTimeout(function () {
            $("settings").hidden = true;
            var b = document.querySelector(".cell [data-k]"); if (b) { longPress({ t: b }); log("SHOT-MENU"); }
            setTimeout(function () {
              closeOverlays();
              var pick = ["com.google.android.deskclock", "com.android.deskclock", "com.google.android.contacts", "com.android.contacts", "com.google.android.calendar", "com.android.settings"];
              var st0 = null; for (var i = 0; i < pick.length && !st0; i++) st0 = byPkg(pick[i]);
              st0 = st0 || apps[0];
              if (st0) openApp(st0, "window");
              setTimeout(async function () {
                var o = others()[0], cal = apps.filter(function (a) { return a.pkg !== (st0 && st0.pkg); })[0];
                if (o && cal) openApp(cal, "max", "other");
                log("SHOT-WINDOW");
                if (A && A.barTest && lastLaunch.bounds) {
                  var bb = lastLaunch.bounds.split(" ").map(Number), sh = Math.max(0, Math.min(330, screen.width * devicePixelRatio - bb[2] - 10));
                  A.barTest([bb[0] + sh, bb[1], bb[2] + sh, bb[3]].join(" "));
                }
                var t = await call("tasks"); log("TASKS " + JSON.stringify(t));
                setTimeout(function () { log("DONE"); }, 3000);
              }, 4000);
            }, 2500);
          }, 2500);
        }, 2500);
      }, 1500);
    }, 1500);
  }
})();
