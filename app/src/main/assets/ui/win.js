/* 덜누름 PC 런처 — 윈도우 노트북처럼 쓰기
 * 시작 메뉴 · 작업 표시줄(열린 앱 표시 · 미리보기 · 바탕화면 보기) · 바탕화면 자유 배치와 폴더 ·
 * 내 컴퓨터(파일 탐색기) · 빠른 설정 · 알림 센터와 달력 · 작업 보기와 여러 데스크톱 · 키보드 단축키 명령 */
(function () {
  "use strict";
  var D = window.DX;
  // 내 컴퓨터 아이콘: 직접 그린 모니터 (파란 화면 + 보라 그림자, 받침대)
  var PC_SVG = '<svg viewBox="0 0 48 48" aria-hidden="true"><rect x="3" y="7" width="42" height="29" rx="3.5" fill="#262b36"/><rect x="5.5" y="9.5" width="37" height="22" rx="1.8" fill="#3b7bf2"/><path d="M42.5 15.5v14.2a1.8 1.8 0 0 1-1.8 1.8H18z" fill="#7b5cf0" opacity=".75"/><path d="M5.5 25.5L24 9.5h8L5.5 31.5z" fill="#9fe3ff" opacity=".35"/><rect x="20.5" y="36" width="7" height="4.6" fill="#8d96a6"/><rect x="12.5" y="40.2" width="23" height="3.4" rx="1.7" fill="#c5ccd8"/></svg>';
  if (!D) return;
  var A = D.A, $ = D.$, J = D.J, esc = D.esc;
  var WIN = window.WIN = {};
  var CW = 98, CH = 110, PAD = 18;

  function info() { return D.info; }
  function load(k, d) { return D.load(k, d); }
  function save(k, v) { D.save(k, v); }
  function byPkg(p) { return D.apps.filter(function (a) { return a.pkg === p; })[0] || null; }
  function appOfKey(k) { return D.byKey[k] || byPkg(String(k).split("/")[0]); }
  function shz() { var s = info().shizuku; return !!(s && s.granted); }
  function z() { return D.zoom || 1; }
  function hideAll(ids) { ids.forEach(function (id) { var e = $(id); if (e) e.hidden = true; }); }

  /* ───────── 상태 ───────── */
  var recentApps = load("recentApps", []);
  var recentFiles = load("recentFiles", []);
  var desks = load("desks", null) || [{ name: "데스크톱 1", apps: [] }];
  var cur = Math.min(load("curDesk", 0) || 0, desks.length - 1);
  var vis = { list: [], top: null, a11y: false };
  var deskShown = false, restoreList = [];

  function saveDesks() { save("desks", desks); save("curDesk", cur); }
  function refreshVis() { vis = A ? J(A.visibleApps(), vis) : vis; }
  function curApps() { return desks[cur].apps; }
  function track(pkg) {
    if (!pkg || pkg === "com.daesinnam.dex" || !byPkg(pkg)) return;
    var l = curApps(), i = l.indexOf(pkg);
    if (i >= 0) l.splice(i, 1);
    l.push(pkg);
    if (l.length > 16) l.shift();
    saveDesks();
  }

  WIN.onLaunch = function (a) {
    var k = D.key(a);
    recentApps = [k].concat(recentApps.filter(function (x) { return x !== k; })).slice(0, 12);
    save("recentApps", recentApps);
    track(a.pkg);
    deskShown = false;
  };

  /* ───────── 키보드 단축키 · 시스템 신호 ───────── */
  WIN.event = function (e) {
    if (e === "windows") {
      refreshVis();
      if (vis.top) { track(vis.top); deskShown = false; restoreList = vis.list.slice(); }
      markBar();
      if (!$("tv").hidden) renderTV();
      return true;
    }
    if (e === "notis") { notiBadge(); if (!$("nc").hidden) renderNC(); return true; }
    if (e.indexOf("cmd:") === 0) { cmd(e.slice(4)); return true; }
    if (e === "resume") { refreshVis(); markBar(); notiBadge(); if (!$("fx").hidden && (fx.needPerm || fx.mode === "pc")) { fx.roots = null; fxLoad(fx.path); } return false; }
    if (e === "home") { WIN.closeAll(); return false; }
    return false;
  };

  function cmd(c) {
    switch (c) {
      case "start": D.toggleDrawer(); break;
      case "search": D.toggleDrawer(true); break;
      case "desktop": showDesktop(true); break;
      case "files": openFx(); break;
      case "quick": togglePanel("qs"); break;
      case "noti": togglePanel("nc"); break;
      case "setup": D.openSetup(); break;
      case "tasks": openTV(); break;
      case "vd-prev": switchDesk(cur - 1); break;
      case "vd-next": switchDesk(cur + 1); break;
    }
  }

  /* 바탕화면 보기 (윈도우 키+D · 작업 표시줄 오른쪽 끝) : 한 번 더 누르면 창들을 다시 */
  function showDesktop(fromKey) {
    if (deskShown && restoreList.length) {
      var l = restoreList.slice().reverse();
      deskShown = false;
      l.forEach(function (p, i) { setTimeout(function () { var a = byPkg(p); if (a) D.openApp(a); }, i * 350); });
      return;
    }
    refreshVis();
    if (vis.list.length) restoreList = vis.list.slice();
    deskShown = true;
    D.closeAll();
    if (A && !fromKey) A.toFront();
  }

  /* ───────── 작업 표시줄: 열린 앱 표시 · 미리보기 ───────── */
  function openSet() {
    var s = {};
    curApps().forEach(function (p) { s[p] = 1; });
    vis.list.forEach(function (p) { s[p] = 2; });
    return s;
  }
  function markBar() {
    var ul = $("tasks");
    if (!ul) return;
    ul.querySelectorAll("li.extra").forEach(function (li) { li.remove(); });
    var open = openSet(), shown = {};
    ul.querySelectorAll("button[data-k]").forEach(function (b) {
      var p = b.getAttribute("data-k").split("/")[0];
      shown[p] = 1;
      if (b.classList.contains("run")) return; // Shizuku로 정확히 아는 경우
      b.classList.toggle("open", !!open[p]);
      b.classList.toggle("top", vis.top === p);
    });
    Object.keys(open).forEach(function (p) {
      if (shown[p]) return;
      var a = byPkg(p);
      if (!a) return;
      var li = document.createElement("li");
      li.className = "extra";
      li.innerHTML = '<button type="button" class="open' + (vis.top === p ? " top" : "") + '" data-k="' + esc(D.key(a)) + '" data-src="open" aria-label="' + esc(a.label) + ' (열림)"><img src="' + D.icon(a) + '" alt=""></button>';
      ul.appendChild(li);
    });
    var vb = $("vdBtn");
    vb.hidden = desks.length < 2;
    vb.textContent = String(cur + 1);
    vb.title = desks[cur].name + " · 작업 보기";
  }
  WIN.afterBar = markBar;

  var peekT = null;
  $("tasks").addEventListener("mouseover", function (e) {
    var b = e.target.closest("button[data-k]");
    if (!b) return;
    clearTimeout(peekT);
    peekT = setTimeout(function () { peek(b); }, 450);
  });
  $("tasks").addEventListener("mouseleave", function () { clearTimeout(peekT); peekT = setTimeout(function () { if (!$("peek").matches(":hover")) $("peek").hidden = true; }, 300); });
  $("peek").addEventListener("mouseleave", function () { $("peek").hidden = true; });
  function peek(b) {
    var k = b.getAttribute("data-k"), a = appOfKey(k);
    if (!a) return;
    var p = a.pkg, open = openSet()[p], isTop = vis.top === p;
    var task = b.getAttribute("data-task");
    var el = $("peek");
    el.innerHTML = "<b>" + esc(a.label) + '</b><span class="dim">' + (isTop ? "맨 앞에 열려 있음" : open ? "열려 있음" : "고정됨") + "</span>" +
      '<div class="btns"><button type="button" class="btn" data-pk="open">' + (open ? "앞으로" : "열기") + '</button>' +
      (open ? '<button type="button" class="btn" data-pk="close">' + (shz() && task ? "닫기" : "목록에서 빼기") + "</button>" : "") + "</div>";
    var r = b.getBoundingClientRect();
    el.hidden = false;
    el.style.left = Math.max(6, Math.min(r.left / z() - 40, innerWidth / z() - el.offsetWidth - 6)) + "px";
    el.onclick = function (ev) {
      var x = ev.target.closest("[data-pk]");
      if (!x) return;
      el.hidden = true;
      if (x.getAttribute("data-pk") === "open") D.openApp(a);
      else closeApp(p, task ? +task : null);
    };
  }
  function closeApp(p, task) {
    var l = curApps(), i = l.indexOf(p);
    if (i >= 0) l.splice(i, 1);
    saveDesks();
    if (shz()) {
      var t = task;
      if (t == null) D.running.forEach(function (x) { if (x.pkg === p) t = x.task; });
      if (t != null) D.call("taskAction", t, "close", 52).then(function () { D.pollTasks(); });
    } else if (vis.list.indexOf(p) >= 0) {
      D.toast("목록에서 뺐어요 · 앱을 완전히 닫으려면 최근 앱에서 위로 밀어 주세요");
    }
    markBar();
    if (!$("tv").hidden) renderTV();
  }

  /* ───────── 시작 메뉴 ───────── */
  var startPins = load("pinsStart", null);
  function defaultStartPins() {
    var out = [];
    D.pins.bar.concat(D.pins.desk).forEach(function (k) { if (out.indexOf(k) < 0 && D.byKey[k]) out.push(k); });
    D.apps.forEach(function (a) { if (out.length < 18 && out.indexOf(D.key(a)) < 0) out.push(D.key(a)); });
    return out.slice(0, 18);
  }
  function pinsS() { if (!startPins) startPins = defaultStartPins(); return startPins.filter(function (k) { return D.byKey[k]; }); }
  WIN.onStart = function (open) {
    if (!open) return;
    WIN.closeAll();
    $("startHome").hidden = false; $("startAll").hidden = true;
    renderStart();
  };
  function renderStart() {
    $("startPins").innerHTML = pinsS().map(function (k) {
      var a = D.byKey[k];
      return '<li><button type="button" data-k="' + esc(k) + '" data-src="start"><img src="' + D.icon(a) + '" alt=""><span>' + esc(a.label) + "</span></button></li>";
    }).join("");
    var rec = [];
    recentFiles.slice(0, 4).forEach(function (f) {
      rec.push('<li><button type="button" data-file="' + esc(f.path) + '"><span class="fi">' + fileIcon(f.name, false) + "</span><span><b>" + esc(f.name) + "</b><small>" + ago(f.time) + "</small></span></button></li>");
    });
    recentApps.forEach(function (k) {
      var a = D.byKey[k];
      if (!a || rec.length >= 8) return;
      rec.push('<li><button type="button" data-k="' + esc(k) + '" data-src="recent"><img src="' + D.icon(a) + '" alt=""><span><b>' + esc(a.label) + "</b><small>최근에 연 앱</small></span></button></li>");
    });
    $("startRecent").innerHTML = rec.join("") || '<li class="none">앱이나 파일을 열면 여기에 추천해 드려요</li>';
  }
  $("search").addEventListener("input", function () {
    var q = this.value.trim();
    $("startHome").hidden = !!q; $("startAll").hidden = !q;
  });
  $("allAppsBtn").addEventListener("click", function (e) { e.stopPropagation(); $("startHome").hidden = true; $("startAll").hidden = false; D.renderDrawer(); });
  $("backPinsBtn").addEventListener("click", function (e) { e.stopPropagation(); $("startHome").hidden = false; $("startAll").hidden = true; $("search").value = ""; });
  $("startRecent").addEventListener("click", function (e) {
    var b = e.target.closest("[data-file]");
    if (!b) return;
    D.closeAll();
    openFile(b.getAttribute("data-file"));
  });
  $("startFiles").addEventListener("click", function () { D.closeAll(); openFx(); });
  $("powerBtn").addEventListener("click", function (e) {
    e.stopPropagation();
    var r = this.getBoundingClientRect();
    D.menu(r.left, r.top - 200, "전원", [
      { t: "화면 잠금", ic: "🔒", fn: function () { if (!A.global("lock")) needA11y(); } },
      { t: "전원 메뉴 (끄기 · 다시 시작)", ic: "⏻", fn: function () { if (!A.global("power")) needA11y(); } },
      { t: "바로 다시 시작", ic: "↻", off: !shz(), fn: function () { ask({ title: "태블릿을 다시 시작할까요?", ok: "다시 시작" }).then(function (v) { if (v != null) A.reboot(); }); } }
    ]);
  });
  function needA11y() { D.toast("접근성에서 '덜누름 PC 런처 창 막대'를 켜면 쓸 수 있어요 (런처 설정)"); }

  /* 메뉴에 붙는 항목 */
  WIN.extraItems = function (k, src) {
    var out = ["-"];
    var on = pinsS().indexOf(k) >= 0;
    if (D.byKey[k]) out.push({ t: on ? "시작 메뉴에서 고정 해제" : "시작 메뉴에 고정", ic: "★", fn: function () {
      startPins = pinsS();
      var i = startPins.indexOf(k);
      if (i >= 0) startPins.splice(i, 1); else startPins.push(k);
      save("pinsStart", startPins); renderStart();
    } });
    if (D.byKey[k] || appOfKey(k)) out.push({ t: "화면 분할로 열기…", ic: "◫", fn: function () { openSplit(D.byKey[k] ? k : D.key(appOfKey(k))); } });
    if (src === "folder") out.push({ t: "폴더에서 빼서 바탕화면에", ic: "⇱", fn: function () { unfolderApp(k); } });
    if (src === "open") out.push({ t: "열린 앱 목록에서 빼기", ic: "✕", fn: function () { closeApp(k.split("/")[0], null); } });
    return out.length > 1 ? out : [];
  };

  /* ───────── 바탕화면: 자유 배치 · 폴더 ───────── */
  var items = load("deskItems", null);
  if (!items) items = D.pins.desk.map(function (k) { return { t: "a", k: k }; });
  // 0.9.0: 바탕화면에 내 컴퓨터 아이콘 (한 번만 넣고, 빼면 그대로)
  if (!load("pcIconV", 0)) { save("pcIconV", 1); if (!items.some(function (it) { return it.t === "pc"; })) items.unshift({ t: "pc" }); }
  function saveItems() { save("deskItems", items); }
  function allDeskKeys() {
    var s = [];
    items.forEach(function (it) { if (it.t === "a") s.push(it.k); else if (it.items) it.items.forEach(function (k) { s.push(k); }); });
    return s;
  }
  function syncPins() {
    var pd = D.pins.desk, have = allDeskKeys();
    pd.forEach(function (k) { if (have.indexOf(k) < 0) items.push({ t: "a", k: k }); });
    items = items.filter(function (it) { return it.t !== "a" || pd.indexOf(it.k) >= 0; });
    items.forEach(function (it) { if (it.t === "f") it.items = it.items.filter(function (k) { return pd.indexOf(k) >= 0; }); });
  }
  function setPinsDesk() {
    var keys = allDeskKeys(), pd = D.pins.desk;
    pd.length = 0;
    keys.forEach(function (k) { pd.push(k); });
    save("pinsDesk", pd);
  }
  function rows() { return Math.max(1, Math.floor(($("desk").clientHeight - PAD * 2) / CH)); }
  function cols() { return Math.max(1, Math.floor(($("desk").clientWidth - PAD * 2) / CW)); }
  function place() {
    var R = rows(), used = {};
    items.forEach(function (it) {
      if (it.c != null && it.r != null && it.r < R && it.c < cols() && !used[it.c + ":" + it.r]) used[it.c + ":" + it.r] = 1;
      else it.c = it.r = null;
    });
    items.forEach(function (it) {
      if (it.c != null) return;
      for (var n = 0; n < 999; n++) {
        var c = Math.floor(n / R), r = n % R;
        if (!used[c + ":" + r]) { it.c = c; it.r = r; used[c + ":" + r] = 1; break; }
      }
    });
  }
  WIN.renderDesk = function () {
    syncPins(); place(); saveItems();
    var ul = $("icons");
    ul.className = "icons free";
    ul.innerHTML = items.map(function (it, i) {
      var pos = ' style="left:' + (it.c * CW) + "px;top:" + (it.r * CH) + 'px"';
      if (it.t === "pc") return "<li" + pos + ' data-i="' + i + '"><button type="button" class="pcico" data-pc="1" aria-label="내 컴퓨터">' + PC_SVG + "<span>내 컴퓨터</span></button></li>";
      if (it.t === "f") {
        var mini = it.items.slice(0, 4).map(function (k) { var a = D.byKey[k]; return a ? '<img src="' + D.icon(a) + '" alt="">' : ""; }).join("");
        return "<li" + pos + ' data-i="' + i + '"><button type="button" class="fold" data-folder="' + esc(it.id) + '" aria-label="폴더 ' + esc(it.name) + '"><div class="mini">' + mini + "</div><span>" + esc(it.name) + "</span></button></li>";
      }
      var a = D.byKey[it.k];
      if (!a) return "";
      return "<li" + pos + ' data-i="' + i + '"><button type="button" data-k="' + esc(it.k) + '" data-src="desk"><img src="' + D.icon(a) + '" alt=""><span>' + esc(a.label) + "</span></button></li>";
    }).join("");
  };
  WIN.deskItems = function () {
    return [
      { t: "바탕화면에 앱 추가…", ic: "＋", fn: pickToDesk },
      { t: "새 폴더", ic: "📁", fn: function () { items.push({ t: "f", id: "f" + Date.now(), name: "새 폴더", items: [] }); saveItems(); WIN.renderDesk(); } },
      { t: "이름순으로 정렬", ic: "⇅", fn: function () {
        items.sort(function (a, b) { return nameOf(a).localeCompare(nameOf(b), "ko"); });
        items.forEach(function (it) { it.c = it.r = null; });
        saveItems(); WIN.renderDesk();
      } },
      { t: "빈칸 없이 자동 정렬", ic: "▦", fn: function () { items.forEach(function (it) { it.c = it.r = null; }); saveItems(); WIN.renderDesk(); } },
      { t: "내 컴퓨터 열기", ic: "🖥", fn: function () { openFx(); } },
      items.some(function (it) { return it.t === "pc"; }) ? { t: "내 컴퓨터 아이콘 빼기", ic: "✕", fn: function () { items = items.filter(function (it) { return it.t !== "pc"; }); saveItems(); WIN.renderDesk(); } }
        : { t: "내 컴퓨터 아이콘 보이기", ic: "🖥", fn: function () { items.unshift({ t: "pc" }); saveItems(); WIN.renderDesk(); } },
      "-"
    ];
  };
  /** 바탕화면에 올릴 앱 고르기 (여러 개) */
  function pickToDesk() {
    var have = allDeskKeys(), list = D.apps.slice().sort(function (a, b) { return a.label.localeCompare(b.label, "ko"); });
    var el = $("ask");
    el.innerHTML = '<div class="box" role="dialog" style="width:min(560px,94%)"><b>바탕화면에 올릴 앱</b><input id="pickQ" placeholder="찾기" style="margin-bottom:10px"><div id="pickL" style="max-height:52vh;overflow-y:auto;display:grid;grid-template-columns:repeat(auto-fill,minmax(96px,1fr));gap:4px"></div>' +
      '<div class="btns"><button type="button" class="btn" data-a="no">취소</button><button type="button" class="btn primary" data-a="ok">바탕화면에 올리기</button></div></div>';
    var chosen = {};
    function draw() {
      var q = $("pickQ").value.trim().toLowerCase();
      $("pickL").innerHTML = list.filter(function (a) { return !q || a.label.toLowerCase().indexOf(q) >= 0; }).map(function (a) {
        var k = D.key(a), on = chosen[k] || have.indexOf(k) >= 0;
        return '<button type="button" data-pk="' + esc(k) + '" style="display:flex;flex-direction:column;align-items:center;gap:6px;padding:10px 4px;border:none;border-radius:10px;background:' + (on ? "rgba(123,140,255,.35)" : "transparent") + ';font-size:12px"' + (have.indexOf(k) >= 0 ? " disabled" : "") + '><img src="' + D.icon(a) + '" alt="" style="width:40px;height:40px">' + esc(a.label) + (have.indexOf(k) >= 0 ? '<small class="dim">이미 있음</small>' : "") + "</button>";
      }).join("");
    }
    el.hidden = false; draw();
    $("pickQ").oninput = draw;
    el.onkeydown = function (e) { e.stopPropagation(); if (e.key === "Escape") el.hidden = true; };
    el.onclick = function (e) {
      var pb = e.target.closest("[data-pk]");
      if (pb) { var k = pb.getAttribute("data-pk"); chosen[k] = !chosen[k]; draw(); return; }
      var b = e.target.closest("[data-a]");
      if (!b && e.target !== el) return;
      el.hidden = true;
      if (b && b.getAttribute("data-a") === "ok") {
        Object.keys(chosen).forEach(function (k) { if (chosen[k]) items.push({ t: "a", k: k }); });
        setPinsDesk(); saveItems(); WIN.renderDesk();
      }
    };
  }
  function nameOf(it) { if (it.t === "pc") return "내 컴퓨터"; if (it.t === "f") return it.name; var a = D.byKey[it.k]; return a ? a.label : ""; }

  // 끌어서 옮기기 · 겹치면 폴더
  var drag = null, eatClick = 0;
  $("icons").addEventListener("pointerdown", function (e) {
    var li = e.target.closest("li[data-i]");
    if (!li || e.button > 0) return;
    drag = { li: li, i: +li.getAttribute("data-i"), sx: e.clientX, sy: e.clientY, ox: li.offsetLeft, oy: li.offsetTop, on: false, id: e.pointerId };
  });
  document.addEventListener("pointermove", function (e) {
    if (!drag || e.pointerId !== drag.id) return;
    var dx = (e.clientX - drag.sx) / z(), dy = (e.clientY - drag.sy) / z();
    if (!drag.on) {
      if (Math.abs(dx) + Math.abs(dy) < 10) return;
      drag.on = true;
      D.cancelPress();
      drag.li.classList.add("drag");
    }
    drag.li.style.left = (drag.ox + dx) + "px";
    drag.li.style.top = (drag.oy + dy) + "px";
    var c = Math.max(0, Math.min(cols() - 1, Math.round((drag.ox + dx) / CW))), r = Math.max(0, Math.min(rows() - 1, Math.round((drag.oy + dy) / CH)));
    $("icons").querySelectorAll("li.drop").forEach(function (x) { x.classList.remove("drop"); });
    var o = at(c, r, drag.i);
    if (o >= 0) { var ol = $("icons").querySelector('li[data-i="' + o + '"]'); if (ol) ol.classList.add("drop"); }
    drag.c = c; drag.r = r;
  });
  document.addEventListener("pointerup", function () {
    if (!drag) return;
    var d = drag;
    drag = null;
    if (!d.on) return;
    eatClick = Date.now();
    var me = items[d.i], o = at(d.c, d.r, d.i);
    if (o < 0) { me.c = d.c; me.r = d.r; }
    else {
      var other = items[o];
      if (other.t === "f" && me.t === "a") { other.items.push(me.k); items.splice(d.i, 1); }
      else if (other.t === "a" && me.t === "a") {
        items[o] = { t: "f", id: "f" + Date.now(), name: "새 폴더", items: [other.k, me.k], c: other.c, r: other.r };
        items.splice(d.i, 1);
        D.toast("폴더를 만들었어요 · 폴더를 눌러 이름을 바꿀 수 있어요");
      } else { var c = other.c, r = other.r; other.c = me.c; other.r = me.r; me.c = c; me.r = r; }
    }
    saveItems(); WIN.renderDesk();
  });
  document.addEventListener("click", function (e) {
    if (Date.now() - eatClick < 350) { e.stopPropagation(); e.preventDefault(); }
  }, true);
  function at(c, r, except) {
    for (var i = 0; i < items.length; i++) if (i !== except && items[i].c === c && items[i].r === r) return i;
    return -1;
  }

  /* 시작 메뉴 · 앱 목록에서 앱을 끌어 바탕화면(원하는 칸) · 폴더 · 작업 표시줄에 놓기 */
  var pull = null;
  $("drawer").addEventListener("pointerdown", function (e) {
    var b = e.target.closest("button[data-k]");
    if (!b || e.button > 0) return;
    pull = { k: b.getAttribute("data-k"), sx: e.clientX, sy: e.clientY, id: e.pointerId, on: false, t0: Date.now(), touch: e.pointerType !== "mouse" };
  });
  document.addEventListener("pointermove", function (e) {
    var p = pull;
    if (!p || e.pointerId !== p.id) return;
    if (!p.on) {
      if (Math.abs(e.clientX - p.sx) + Math.abs(e.clientY - p.sy) < 12) return;
      if (p.touch && Date.now() - p.t0 < 300) { pull = null; return; }   // 손가락: 잠깐 누른 뒤 끌기 (그냥 밀면 목록 넘기기)
      var a = D.byKey[p.k]; if (!a) { pull = null; return; }
      p.on = true;
      D.cancelPress();
      p.g = document.createElement("img");
      p.g.src = D.icon(a);
      p.g.style.cssText = "position:fixed;z-index:80;width:52px;height:52px;pointer-events:none;filter:drop-shadow(0 8px 16px rgba(0,0,0,.45));transform:scale(1.1)";
      document.body.appendChild(p.g);
      $("drawer").hidden = true; $("drawerBtn").classList.remove("on");
      D.toast("원하는 칸에 놓으세요 · 작업 표시줄에 놓으면 고정");
    }
    p.g.style.left = (e.clientX / z() - 26) + "px";
    p.g.style.top = (e.clientY / z() - 26) + "px";
  });
  document.addEventListener("pointerup", function (e) {
    var p = pull;
    if (!p || e.pointerId !== p.id) return;
    pull = null;
    if (!p.on) return;
    p.g.remove();
    eatClick = Date.now();
    dropApp(p.k, e.clientX, e.clientY);
  });
  document.addEventListener("pointercancel", function () { if (pull && pull.g) pull.g.remove(); pull = null; });
  function dropApp(k, x, y) {
    var under = document.elementFromPoint(x, y);
    if (under && under.closest("#bar")) {
      if (D.pins.bar.indexOf(k) < 0) { D.pins.bar.push(k); save("pinsBar", D.pins.bar); D.renderBar(); D.toast("작업 표시줄에 고정했어요"); }
      return;
    }
    var r = $("icons").getBoundingClientRect();
    var c = Math.max(0, Math.min(cols() - 1, Math.floor((x - r.left) / z() / CW))), rr = Math.max(0, Math.min(rows() - 1, Math.floor((y - r.top) / z() / CH)));
    // 이미 바탕화면에 있으면 자리만 옮김
    items = items.filter(function (it) { return !(it.t === "a" && it.k === k); });
    items.forEach(function (it) { if (it.t === "f") it.items = it.items.filter(function (x2) { return x2 !== k; }); });
    var o = at(c, rr, -1);
    if (o >= 0 && items[o].t === "f") items[o].items.push(k);
    else if (o >= 0 && items[o].t === "a") { var other = items[o]; items[o] = { t: "f", id: "f" + Date.now(), name: "새 폴더", items: [other.k, k], c: other.c, r: other.r }; D.toast("폴더를 만들었어요"); }
    else items.push({ t: "a", k: k, c: c, r: rr });
    setPinsDesk(); saveItems(); WIN.renderDesk();
  }
  WIN.dropApp = dropApp;

  // 폴더 열기
  var openFolderId = null;
  function folderById(id) { return items.filter(function (it) { return it.t === "f" && it.id === id; })[0]; }
  document.addEventListener("click", function (e) {
    var pb = e.target.closest("[data-pc]");
    if (pb) { e.stopPropagation(); openFx(); return; }
    var fb = e.target.closest("[data-folder]");
    if (fb) { e.stopPropagation(); openFolder(fb.getAttribute("data-folder"), fb.getBoundingClientRect()); return; }
    var inPop = e.target.closest("#folderPop");
    if (!inPop || e.target.closest("button[data-k]")) { if (!inPop) $("folderPop").hidden = true; }
    var inP = e.target.closest("#qs, #nc, #qsBtn, #notiBtn, #clock, #menu, #ask");
    if (!inP) { $("qs").hidden = true; $("nc").hidden = true; }
    if (!e.target.closest("#tray, #trayBtn")) { $("tray").hidden = true; $("trayBtn").classList.remove("on"); }
  }, true);
  function openFolder(id, r) {
    var f = folderById(id);
    if (!f) return;
    openFolderId = id;
    var el = $("folderPop");
    el.innerHTML = "<h4><span>" + esc(f.name) + '</span><span><button type="button" class="link" data-fa="rename">이름 바꾸기</button><button type="button" class="link" data-fa="unwrap">폴더 풀기</button></span></h4>' +
      '<ul class="grid">' + (f.items.length ? f.items.map(function (k) {
        var a = D.byKey[k];
        return a ? '<li><button type="button" data-k="' + esc(k) + '" data-src="folder"><img src="' + D.icon(a) + '" alt=""><span>' + esc(a.label) + "</span></button></li>" : "";
      }).join("") : '<li class="dim small" style="grid-column:1/-1;padding:16px">앱 아이콘을 끌어다 이 폴더 위에 놓으면 들어가요</li>') + "</ul>";
    el.hidden = false;
    var x = r.right / z() + 8, y = r.top / z();
    el.style.left = Math.min(x, innerWidth / z() - el.offsetWidth - 10) + "px";
    el.style.top = Math.max(10, Math.min(y, innerHeight / z() - el.offsetHeight - 70)) + "px";
  }
  $("folderPop").addEventListener("click", function (e) {
    var b = e.target.closest("[data-fa]");
    if (!b) return;
    e.stopPropagation();
    var f = folderById(openFolderId);
    if (!f) return;
    if (b.getAttribute("data-fa") === "rename") {
      ask({ title: "폴더 이름", value: f.name, ok: "바꾸기" }).then(function (v) { if (v) { f.name = v.trim() || f.name; saveItems(); WIN.renderDesk(); $("folderPop").hidden = true; } });
    } else {
      var i = items.indexOf(f);
      items.splice(i, 1);
      f.items.forEach(function (k) { items.push({ t: "a", k: k }); });
      saveItems(); WIN.renderDesk(); $("folderPop").hidden = true;
    }
  });
  function unfolderApp(k) {
    items.forEach(function (it) { if (it.t === "f") it.items = it.items.filter(function (x) { return x !== k; }); });
    items.push({ t: "a", k: k });
    saveItems(); WIN.renderDesk(); $("folderPop").hidden = true;
  }
  document.addEventListener("contextmenu", function (e) {
    var fb = e.target.closest("[data-folder]");
    if (!fb) return;
    e.preventDefault(); e.stopPropagation();
    var f = folderById(fb.getAttribute("data-folder"));
    D.menu(e.clientX, e.clientY, "폴더 · " + f.name, [
      { t: "열기", ic: "📂", fn: function () { openFolder(f.id, fb.getBoundingClientRect()); } },
      { t: "이름 바꾸기", ic: "✎", fn: function () { ask({ title: "폴더 이름", value: f.name, ok: "바꾸기" }).then(function (v) { if (v) { f.name = v.trim(); saveItems(); WIN.renderDesk(); } }); } },
      { t: "폴더 풀기", ic: "⇱", fn: function () { var i = items.indexOf(f); items.splice(i, 1); f.items.forEach(function (k) { items.push({ t: "a", k: k }); }); saveItems(); WIN.renderDesk(); } }
    ]);
  }, true);

  /* ───────── 묻기 창 ───────── */
  function ask(o) {
    return new Promise(function (resolve) {
      var el = $("ask");
      el.innerHTML = '<div class="box" role="dialog"><b>' + esc(o.title) + "</b>" + (o.text ? "<p>" + o.text + "</p>" : "") +
        (o.value != null ? '<input id="askIn" value="' + esc(o.value) + '">' : "") +
        '<div class="btns"><button type="button" class="btn" data-a="no">취소</button><button type="button" class="btn primary" data-a="ok">' + esc(o.ok || "확인") + "</button></div></div>";
      el.hidden = false;
      var inp = $("askIn");
      if (inp) { inp.focus(); var d = inp.value.lastIndexOf("."); inp.setSelectionRange(0, o.file && d > 0 ? d : inp.value.length); }
      function done(v) { el.hidden = true; el.onclick = null; resolve(v); }
      el.onclick = function (e) {
        var b = e.target.closest("[data-a]");
        if (b) done(b.getAttribute("data-a") === "ok" ? (inp ? inp.value : "") : null);
        else if (e.target === el) done(null);
      };
      el.onkeydown = function (e) { if (e.key === "Enter") done(inp ? inp.value : ""); if (e.key === "Escape") done(null); e.stopPropagation(); };
    });
  }
  WIN.ask = ask;

  /* ───────── 내 컴퓨터 (파일 탐색기, 0.9.0) ───────── */
  var fx = { path: null, hist: [], fwd: [], items: [], sel: {}, clip: null, view: load("fxView", "list"), find: "", last: -1, needPerm: false, mode: "dir", q: "", sort: load("fxSort", { k: "name", d: false }), roots: null, token: 0 };
  var PC = ":pc", RECENT = ":recent";
  /* 직접 그린 그림: 내 컴퓨터(모니터) · 폴더 · 파일(확장자 띠) · 드라이브 · SD 카드 */
  WIN.PC_SVG = PC_SVG;
  var FOLDER_SVG = '<svg viewBox="0 0 48 48" aria-hidden="true"><path d="M4 12a3 3 0 0 1 3-3h11l4 4h19a3 3 0 0 1 3 3v21a3 3 0 0 1-3 3H7a3 3 0 0 1-3-3z" fill="#d9a21b"/><path d="M4 18a3 3 0 0 1 3-3h34a3 3 0 0 1 3 3v19a3 3 0 0 1-3 3H7a3 3 0 0 1-3-3z" fill="#f6c94a"/><path d="M4 18a3 3 0 0 1 3-3h34a3 3 0 0 1 3 3v1H4z" fill="#fbe08f"/></svg>';
  var DRIVE_SVG = '<svg viewBox="0 0 48 48" aria-hidden="true"><rect x="5" y="17" width="38" height="16" rx="3" fill="#8b95a7"/><rect x="5" y="17" width="38" height="8" rx="3" fill="#b4bccb"/><rect x="9" y="27" width="16" height="2.4" rx="1.2" fill="#5e6778"/><circle cx="37" cy="28.2" r="1.8" fill="#7cf29a"/></svg>';
  var CARD_SVG = '<svg viewBox="0 0 48 48" aria-hidden="true"><path d="M14 6h16l8 8v26a3 3 0 0 1-3 3H14a3 3 0 0 1-3-3V9a3 3 0 0 1 3-3z" fill="#4a5568"/><path d="M16 6v8M20 6v8M24 6v8M28 6v8" stroke="#e7c35a" stroke-width="2"/><rect x="15" y="26" width="18" height="9" rx="1.5" fill="#6b778c"/></svg>';
  var KINDS = { img: /^(jpg|jpeg|png|gif|webp|heic|heif|bmp|svg|dng)$/, vid: /^(mp4|mkv|mov|avi|webm|3gp|m4v)$/, aud: /^(mp3|m4a|wav|flac|ogg|aac|opus|amr)$/, pdf: /^pdf$/,
    doc: /^(doc|docx|hwp|hwpx|odt|rtf)$/, xls: /^(xls|xlsx|csv|ods|cell)$/, ppt: /^(ppt|pptx|odp|show)$/, txt: /^(txt|md|log|json|xml|html|js|css)$/, zip: /^(zip|rar|7z|tar|gz|alz|egg)$/, apk: /^(apk|apks|xapk)$/ };
  var KCOL = { img: "#2fa36b", vid: "#9b51e0", aud: "#e8801c", pdf: "#e5484d", doc: "#2f6fe0", xls: "#1d9a50", ppt: "#e0662b", txt: "#7b8494", zip: "#a87b3f", apk: "#7c6cf0", file: "#7b8494" };
  function extOf(n) { var i = String(n).lastIndexOf("."); return i > 0 ? String(n).slice(i + 1).toLowerCase() : ""; }
  function kindOf(n) { var e = extOf(n); for (var k in KINDS) if (KINDS[k].test(e)) return k; return "file"; }
  function fileIcon(name, dir, path) {
    if (dir) return FOLDER_SVG;
    var k = kindOf(name), lab = extOf(name).slice(0, 4).toUpperCase().replace(/[^A-Z0-9]/g, "");
    var s = '<svg viewBox="0 0 48 48" aria-hidden="true"><path d="M11 4h18l10 10v28a3 3 0 0 1-3 3H11a3 3 0 0 1-3-3V7a3 3 0 0 1 3-3z" fill="#f4f6fa" stroke="#c9d0dc"/><path d="M29 4v7a3 3 0 0 0 3 3h7" fill="#dde3ec"/><rect x="5" y="27" width="26" height="12" rx="2.5" fill="' + KCOL[k] + '"/>' +
      (lab ? '<text x="18" y="36" text-anchor="middle" font-size="' + (lab.length > 3 ? 7 : 8) + '" font-weight="700" font-family="sans-serif" fill="#fff">' + lab + "</text>" : "") + "</svg>";
    if (path && (k === "img" || k === "vid")) s += '<img class="th" loading="lazy" alt="" src="https://dex.local/thumb?p=' + encodeURIComponent(path) + '" onerror="this.remove()">';
    return s;
  }
  function typeOf(it) { return it.dir ? "파일 폴더" : extOf(it.name) ? extOf(it.name).toUpperCase() + " 파일" : "파일"; }
  function size(n) { if (n < 0) return ""; var u = ["B", "KB", "MB", "GB", "TB"], i = 0; while (n >= 1024 && i < 4) { n /= 1024; i++; } return (i ? n.toFixed(n < 10 ? 1 : 0) : n) + " " + u[i]; }
  function when(t) { var d = new Date(t); return d.toLocaleDateString("ko-KR", { year: "2-digit", month: "2-digit", day: "2-digit" }) + " " + d.toLocaleTimeString("ko-KR", { hour: "2-digit", minute: "2-digit", hour12: false }); }
  function ago(t) { var m = Math.round((Date.now() - t) / 60000); return m < 1 ? "방금" : m < 60 ? m + "분 전" : m < 1440 ? Math.round(m / 60) + "시간 전" : Math.round(m / 1440) + "일 전"; }
  var PLACE_IC = { desk: "🖥", down: "⬇", doc: "📄", pic: "🖼", cam: "📷", music: "🎵", vid: "🎬" };
  var PLACE_COL = { desk: "#4aa3ff", down: "#36b37e", doc: "#7b8494", pic: "#3fa9f5", cam: "#8a7cf0", music: "#f08a24", vid: "#c157d8" };

  function openFx(path) {
    D.closeAll();
    $("fx").hidden = false;
    fx.roots = null;
    fxLoad(path || PC, true);
    setTimeout(function () { $("fxList").focus(); }, 50);
    return fx.loading;
  }
  WIN.openFx = openFx;
  $("icons").addEventListener("contextmenu", function (e) {
    if (!e.target.closest("[data-pc]")) return;
    e.preventDefault(); e.stopPropagation();
    D.menu(e.clientX, e.clientY, "내 컴퓨터", [
      { t: "열기", ic: "↗", fn: function () { openFx(); } },
      { t: "바탕화면에서 빼기", ic: "✕", fn: function () { items = items.filter(function (it) { return it.t !== "pc"; }); saveItems(); WIN.renderDesk(); } }]);
  });
  $("pcBtn").addEventListener("click", function (e) { e.stopPropagation(); if ($("fx").hidden) openFx(); else $("fx").hidden = true; });
  function getRoots() {
    if (!fx.roots) fx.roots = A ? J(A.fsRoots(), {}) : { root: "/sdcard", access: true, total: 1.28e11, free: 5e10,
      places: [{ name: "다운로드", path: "/sdcard/Download", icon: "down" }, { name: "문서", path: "/sdcard/Documents", icon: "doc" }, { name: "사진", path: "/sdcard/Pictures", icon: "pic" }, { name: "카메라", path: "/sdcard/DCIM", icon: "cam" }],
      drives: [{ name: "내장 저장공간", path: "/sdcard", total: 1.28e11, free: 5e10 }, { name: "SD 카드", path: "/storage/1A2B-3C4D", total: 6.4e10, free: 2e10, removable: true }] };
    var r = fx.roots;
    if (!r.drives) r.drives = [{ name: "내장 저장공간", path: r.root, total: r.total, free: r.free }];
    if (!r.places) r.places = (r.roots || []).filter(function (x) { return x.icon !== "drive"; });
    fx.root = r.root || (r.drives[0] && r.drives[0].path);
    return r;
  }
  function nameOfPath(p) {
    if (p === PC) return "내 컴퓨터";
    if (p === RECENT) return "최근 파일";
    var r = getRoots(), i;
    for (i = 0; i < r.places.length; i++) if (r.places[i].path === p) return r.places[i].name;
    for (i = 0; i < r.drives.length; i++) if (r.drives[i].path === p) return r.drives[i].name;
    return String(p).split("/").pop() || p;
  }
  function renderSide() {
    var r = getRoots();
    var btn = function (p, ic, label, sub) {
      return '<button type="button" data-go="' + esc(p) + '" class="' + (sub ? "sub" : "") + (fx.path === p && fx.mode !== "find" ? " on" : "") + '"><span class="si">' + ic + "</span>" + esc(label) + "</button>";
    };
    $("fxSide").innerHTML = btn(RECENT, "🕘", "최근 파일") + '<hr>' + btn(PC, PC_SVG, "내 컴퓨터") +
      r.places.map(function (x) { return btn(x.path, '<i class="pi" style="background:' + (PLACE_COL[x.icon] || "#7b8494") + '">' + (PLACE_IC[x.icon] || "📁") + "</i>", x.name, true); }).join("") +
      r.drives.map(function (d) { return btn(d.path, d.removable ? CARD_SVG : DRIVE_SVG, d.name, true); }).join("");
  }
  /** 폴더 · 내 컴퓨터(:pc) · 최근 파일(:recent) 열기. 끝나면 풀리는 약속을 돌려줌(점검용) */
  function fxLoad(path, push, keepFwd) {
    path = path || PC;
    if (push && fx.path && path !== fx.path) { fx.hist.push(fx.path); if (!keepFwd) fx.fwd = []; }
    var my = ++fx.token;
    fx.mode = path === PC ? "pc" : path === RECENT ? "recent" : "dir";
    fx.q = "";
    $("fxFind").value = ""; fx.find = "";
    fx.loading = new Promise(function (done) {
      if (path === PC) { fx.path = PC; fx.items = []; fx.sel = {}; renderSide(); renderCrumbs(); fxHome(my).then(done); return; }
      var p = path === RECENT ? D.call("fsRecent", 60) : A ? D.call("fsList", path) : Promise.resolve({ ok: true, path: path, parent: null, items: [{ name: "보고서.docx", path: path + "/보고서.docx", dir: false, size: 48211, time: Date.now() - 3e6 }, { name: "사진.jpg", path: path + "/사진.jpg", dir: false, size: 2.1e6, time: Date.now() - 9e7 }] });
      p.then(function (r) {
        if (my !== fx.token) return done();
        if (!r) { $("fxList").innerHTML = '<div class="fx-empty">폴더를 열지 못했어요</div>'; return done(); }
        if (r.need === "files") { fx.path = path; renderSide(); renderCrumbs(); needPerm(); return done(); }
        fx.needPerm = false;
        if (r.ok === false) { D.toast("열지 못했어요: " + (r.error || "")); return done(); }
        if (path === RECENT) { r.path = RECENT; r.parent = PC; }
        fxShow(r);
        done();
      });
    });
    return fx.loading;
  }
  function needPerm() {
    fx.needPerm = true;
    $("fxList").innerHTML = '<div class="fx-empty">파일을 보려면 <b>모든 파일 접근</b>을 허용해 주세요.<br>덜누름 PC 런처는 인터넷 권한이 없어 파일을 밖으로 보내지 않아요.<br><br><button type="button" class="btn primary" data-perm="files">허용하러 가기</button></div>';
    $("fxFoot").textContent = "";
  }
  function fxShow(r) {
    fx.path = r.path; fx.parent = r.parent; fx.items = r.items || []; fx.sel = {}; fx.last = -1;
    renderSide(); renderCrumbs(); renderList();
  }
  /* 내 컴퓨터 첫 화면: 폴더 · 장치와 드라이브 · 최근 파일 */
  function fxHome(my) {
    var r = getRoots(), L = $("fxList");
    L.className = "fx-list home";
    var h = '<div class="fx-sec">폴더 (' + r.places.length + ")</div><div class=\"fx-tiles\">" + r.places.map(function (x) {
      return '<button type="button" class="fx-tile fx-place" data-go="' + esc(x.path) + '"><span class="ti">' + FOLDER_SVG + '<i class="pi" style="background:' + (PLACE_COL[x.icon] || "#7b8494") + '">' + (PLACE_IC[x.icon] || "") + "</i></span><span class=\"tl\"><b>" + esc(x.name) + "</b><small>내장 저장공간</small></span></button>";
    }).join("") + '</div><div class="fx-sec">장치와 드라이브 (' + r.drives.length + ')</div><div class="fx-tiles">' + r.drives.map(function (d) {
      var used = d.total ? Math.min(1, (d.total - d.free) / d.total) : 0;
      return '<button type="button" class="fx-tile fx-drive" data-go="' + esc(d.path) + '"><span class="ti">' + (d.removable ? CARD_SVG : DRIVE_SVG) + '</span><span class="tl"><b>' + esc(d.name) + '</b><i class="meter' + (used > .9 ? " full" : "") + '"><b style="width:' + Math.round(used * 100) + '%"></b></i><small>' +
        (d.total ? size(d.free) + " 남음 / 전체 " + size(d.total) : "") + "</small></span></button>";
    }).join("") + '</div><div class="fx-sec">최근 파일 <button type="button" class="btn" data-go="' + RECENT + '">모두 보기</button></div><div id="fxRecentBox"></div>';
    if (r.access === false) h = '<div class="fx-banner">다운로드·사진·하위 폴더의 모든 파일을 보려면 <b>모든 파일 접근</b>을 허용해 주세요. <button type="button" class="btn primary" data-perm="files">허용하러 가기</button></div>' + h;
    L.innerHTML = h;
    $("fxFoot").textContent = "항목 " + (r.places.length + r.drives.length) + "개";
    return (A ? D.call("fsRecent", 12) : Promise.resolve({ items: [] })).then(function (rr) {
      if (my !== fx.token) return;
      fx.items = (rr && rr.items) || [];
      var box = $("fxRecentBox");
      if (box) box.innerHTML = fx.items.length ? fx.items.map(function (it, i) { return rowHtml(it, i, true); }).join("") : '<div class="fx-empty small">' + (r.access === false ? "접근을 허용하면 최근에 받은 파일이 여기 보여요" : "최근 파일이 없어요") + "</div>";
    });
  }
  function renderCrumbs() {
    var r = getRoots(), p = fx.path || PC, html = ['<button type="button" data-go="' + PC + '"><span class="ci">' + PC_SVG + "</span>내 컴퓨터</button>"];
    if (p === RECENT) html.push('<i>›</i><button type="button" data-go="' + RECENT + '">최근 파일</button>');
    else if (p !== PC) {
      var dr = r.drives.slice().sort(function (a, b) { return b.path.length - a.path.length; }).filter(function (d) { return p === d.path || p.indexOf(d.path + "/") === 0; })[0];
      var base = dr ? dr.path : "", acc = base;
      if (dr) html.push('<i>›</i><button type="button" data-go="' + esc(dr.path) + '">' + esc(dr.name) + "</button>");
      p.slice(base.length).split("/").filter(Boolean).forEach(function (x) { acc += "/" + x; html.push('<i>›</i><button type="button" data-go="' + esc(acc) + '">' + esc(nameOfPath(acc)) + "</button>"); });
    }
    if (fx.mode === "find") html.push('<i>›</i><span>"' + esc(fx.q) + '" 검색 결과</span>');
    $("fxPath").innerHTML = html.join("");
    $("fxPath").scrollLeft = 9999;
    $("fxUp").disabled = p === PC && fx.mode !== "find";
    $("fxBack").disabled = !fx.hist.length && fx.mode !== "find";
    $("fxFwd").disabled = !fx.fwd.length;
    $("fxPaste").hidden = !fx.clip;
    $("fxNew").disabled = fx.mode !== "dir";
    $("fxTitle").textContent = fx.mode === "find" ? "검색 결과" : nameOfPath(p);
    $("fxFind").placeholder = (fx.mode === "dir" ? nameOfPath(p) : "내장 저장공간") + " 검색";
    $("fxFind").title = "글자를 넣으면 이 폴더에서 거르고, Enter를 누르면 하위 폴더까지 찾아요";
  }
  function visibleItems() {
    var q = fx.find.toLowerCase(), showHidden = load("fxHidden", false), k = fx.sort.k, dir = fx.sort.d ? -1 : 1;
    var list = fx.items.filter(function (it) { return (showHidden || !it.hidden) && (!q || it.name.toLowerCase().indexOf(q) >= 0); });
    if (fx.mode === "recent") return list;
    var nm = function (a, b) { return a.name.localeCompare(b.name, "ko", { numeric: true, sensitivity: "base" }); };
    return list.sort(function (a, b) {
      if (a.dir !== b.dir) return a.dir ? -1 : 1;
      var v = k === "time" ? a.time - b.time : k === "size" ? a.size - b.size : k === "type" ? typeOf(a).localeCompare(typeOf(b), "ko") : 0;
      return dir * (v || nm(a, b));
    });
  }
  function locOf(p) { var up = p.slice(0, p.lastIndexOf("/")), r = getRoots(), dr = r.drives.filter(function (d) { return up === d.path || up.indexOf(d.path + "/") === 0; })[0]; if (!dr) return up; var rest = up.slice(dr.path.length).split("/").filter(Boolean); return [dr.name].concat(rest.map(function (x, i) { return nameOfPath(dr.path + "/" + rest.slice(0, i + 1).join("/")); })).join(" › "); }
  function rowHtml(it, i, loc) {
    return '<div class="fx-row' + (fx.sel[i] ? " sel" : "") + '" data-n="' + i + '" draggable="true" role="option" aria-selected="' + !!fx.sel[i] + '" title="' + esc(it.name) + '"><span class="ic">' + fileIcon(it.name, it.dir, it.path) + "</span><span>" + esc(it.name) + '</span><span class="m">' + when(it.time) + '</span><span class="m">' +
      (loc ? esc(locOf(it.path)) : typeOf(it)) + '</span><span class="m r">' + (it.dir ? (it.count != null ? it.count + "개" : "") : size(it.size)) + "</span></div>";
  }
  function renderList() {
    var list = visibleItems(), L = $("fxList"), loc = fx.mode === "find" || fx.mode === "recent";
    L.className = "fx-list" + (fx.view === "grid" ? " grid-view" : "");
    var hd = function (k, t) { return '<button type="button" class="hc' + (fx.sort.k === k ? " on" + (fx.sort.d ? " desc" : "") : "") + '" data-sort="' + k + '">' + t + "</button>"; };
    L.innerHTML = '<div class="fx-row head"><span></span>' + hd("name", "이름") + hd("time", "수정한 날짜") + (loc ? "<span>위치</span>" : hd("type", "유형")) + '<span class="r">' + hd("size", "크기") + "</span></div>" +
      (list.length ? list.map(function (it) { return rowHtml(it, fx.items.indexOf(it), loc); }).join("") : '<div class="fx-empty">' + (fx.mode === "find" ? "찾는 항목이 없어요" : fx.find ? "찾는 항목이 없어요 · Enter를 누르면 하위 폴더까지 찾아요" : "빈 폴더예요") + "</div>");
    foot();
  }
  /** 하위 폴더까지 이름으로 찾기 */
  function deepFind(q) {
    q = (q || "").trim();
    if (!q) return Promise.resolve();
    var base = fx.mode === "dir" ? fx.path : fx.mode === "find" ? fx.base : fx.root;
    if (fx.mode !== "find") { fx.hist.push(fx.path); fx.fwd = []; }
    fx.mode = "find"; fx.q = q; fx.base = base; fx.find = "";
    var my = ++fx.token;
    $("fxFoot").textContent = "찾는 중…";
    renderCrumbs();
    fx.loading = (A ? D.call("fsSearch", base, q) : Promise.resolve({ ok: true, items: [{ name: q + ".txt", path: base + "/폴더/" + q + ".txt", dir: false, size: 120, time: Date.now() }] })).then(function (r) {
      if (my !== fx.token) return;
      if (r && r.need === "files") return needPerm();
      fx.items = (r && r.items) || []; fx.sel = {}; fx.last = -1;
      renderSide(); renderCrumbs(); renderList();
      if (r && r.cut) $("fxFoot").textContent += " · 너무 많아 일부만 찾았어요";
    });
    return fx.loading;
  }
  /** 자동 점검 (selftest=1): 내 컴퓨터 첫 화면 → 다운로드 → 하위 폴더 → 위로 → 하위 폴더까지 찾기 → 드라이브 맨 위에서 위로 = 내 컴퓨터 */
  WIN.fxCheck = async function () {
    var ok = function (b, t) { D.log((b ? "FX-PASS " : "FX-FAIL ") + t); };
    var names = function () { return Array.prototype.map.call($("fxList").querySelectorAll(".fx-row[data-n] > span:nth-child(2)"), function (x) { return x.textContent; }); };
    try {
      ok(!!document.querySelector("#icons [data-pc] svg") && !!$("pcBtn"), "desktop+taskbar 내 컴퓨터 icon");
      await openFx();
      var r = getRoots(), dl = (r.places.filter(function (x) { return x.icon === "down"; })[0] || {}).path;
      ok(r.access !== false && document.querySelectorAll("#fxList .fx-drive").length >= 1 && document.querySelectorAll("#fxList .fx-place").length >= 1 && $("fxTitle").textContent === "내 컴퓨터",
        "home drives=" + document.querySelectorAll("#fxList .fx-drive").length + " places=" + r.places.map(function (x) { return x.name; }).join(","));
      await fxLoad(dl, true);
      ok(names().indexOf("덜누름점검폴더") >= 0 && /다운로드$/.test($("fxPath").textContent), "download list=" + names().join(",") + " crumbs=" + $("fxPath").textContent);
      await fxLoad(dl + "/덜누름점검폴더", true);
      var inner = names().join(",");
      await fxUpGo();
      ok(inner === "안쪽" && fx.path === dl, "subfolder+up inner=" + inner + " path=" + fx.path);
      await deepFind("깊은파일");
      var hits = Array.prototype.map.call($("fxList").querySelectorAll(".fx-row[data-n]"), function (x) { return x.textContent; });
      ok(hits.length === 1 && hits[0].indexOf("깊은파일.txt") >= 0 && hits[0].indexOf("안쪽") >= 0, "deep search hits=" + hits.join(" | "));
      await fxBackGo();
      await fxLoad(r.drives[0].path, true);
      await fxUpGo();
      ok(fx.path === PC && fx.mode === "pc", "drive root up -> 내 컴퓨터 path=" + fx.path);
      D.log("SHOT-FX");
      await new Promise(function (res) { setTimeout(res, 2500); });
      $("fx").hidden = true;
    } catch (e) { ok(false, "exception " + e); }
  };
  function fxUpGo() {
    if (fx.mode === "find") return fxBackGo();
    if (fx.mode === "recent" || !fx.parent) return fxLoad(PC, true);
    return fxLoad(fx.parent, true);
  }
  function fxBackGo() {
    if (fx.mode === "find") { var b = fx.hist.pop() || PC; fx.path = null; return fxLoad(b, false); }
    if (!fx.hist.length) return Promise.resolve();
    fx.fwd.push(fx.path);
    return fxLoad(fx.hist.pop(), false);
  }
  function fxFwdGo() { if (!fx.fwd.length) return; var p = fx.fwd.pop(); fxLoad(p, true, true); }
  function selList() { return Object.keys(fx.sel).filter(function (k) { return fx.sel[k]; }).map(function (k) { return fx.items[+k]; }).filter(Boolean); }
  function foot() {
    var s = selList(), total = 0;
    s.forEach(function (it) { if (!it.dir) total += it.size; });
    $("fxFoot").textContent = "항목 " + visibleItems().length + "개" + (s.length ? " · " + s.length + "개 선택" + (total ? " (" + size(total) + ")" : "") : "") + (fx.clip ? " · " + (fx.clip.op === "move" ? "잘라 둠" : "복사해 둠") + " " + fx.clip.paths.length + "개" : "");
  }
  function select(i, e) {
    if (e && (e.ctrlKey || e.metaKey)) fx.sel[i] = !fx.sel[i];
    else if (e && e.shiftKey && fx.last >= 0) {
      var vs = visibleItems().map(function (it) { return fx.items.indexOf(it); }), a = vs.indexOf(fx.last), b = vs.indexOf(i);
      fx.sel = {};
      for (var k = Math.min(a, b); k <= Math.max(a, b); k++) fx.sel[vs[k]] = true;
    } else { fx.sel = {}; fx.sel[i] = true; }
    fx.last = i;
    $("fxList").querySelectorAll(".fx-row[data-n]").forEach(function (r) { var n = +r.getAttribute("data-n"); r.classList.toggle("sel", !!fx.sel[n]); r.setAttribute("aria-selected", !!fx.sel[n]); });
    foot();
  }
  function openItem(it) {
    if (it.dir) { fxLoad(it.path, true); return; }
    openFile(it.path);
  }
  function openFile(path) {
    var name = path.split("/").pop();
    recentFiles = [{ path: path, name: name, time: Date.now() }].concat(recentFiles.filter(function (f) { return f.path !== path; })).slice(0, 10);
    save("recentFiles", recentFiles);
    if (A && !A.fsOpen(path, !!info().freeform)) D.toast("이 파일을 열 앱이 없어요");
  }
  WIN.openFile = openFile;
  var lastPtr = "mouse";
  $("fxList").addEventListener("pointerdown", function (e) { lastPtr = e.pointerType; });
  $("fxList").addEventListener("click", function (e) {
    var p = e.target.closest("[data-perm]");
    if (p) { A.openPanel("files"); return; }
    var g = e.target.closest("[data-go]");
    if (g) { fxLoad(g.getAttribute("data-go"), true); return; }
    var so = e.target.closest("[data-sort]");
    if (so) { var k = so.getAttribute("data-sort"); fx.sort = { k: k, d: fx.sort.k === k ? !fx.sort.d : k === "time" || k === "size" }; save("fxSort", fx.sort); renderList(); return; }
    var r = e.target.closest(".fx-row[data-n]");
    if (!r) { fx.sel = {}; fx.last = -1; $("fxList").querySelectorAll(".fx-row.sel").forEach(function (x) { x.classList.remove("sel"); }); foot(); return; }
    var i = +r.getAttribute("data-n");
    if (lastPtr === "touch" && !e.ctrlKey && !e.shiftKey && !Object.keys(fx.sel).some(function (k) { return fx.sel[k] && +k !== i; })) { openItem(fx.items[i]); return; }
    select(i, e);
  });
  $("fxList").addEventListener("dblclick", function (e) {
    var r = e.target.closest(".fx-row[data-n]");
    if (r) openItem(fx.items[+r.getAttribute("data-n")]);
  });
  $("fxList").addEventListener("contextmenu", function (e) {
    e.preventDefault(); e.stopPropagation();
    var r = e.target.closest(".fx-row[data-n]");
    if (r) { var i = +r.getAttribute("data-n"); if (!fx.sel[i]) select(i); }
    var s = r ? selList() : [];
    var one = s.length === 1 ? s[0] : null, dirMode = fx.mode === "dir";
    if (!s.length && !dirMode) {
      D.menu(e.clientX, e.clientY, nameOfPath(fx.path), [
        { t: "새로 고침", ic: "↻", fn: function () { if (fx.mode === "find") deepFind(fx.q); else { fx.roots = null; fxLoad(fx.path); } } },
        { t: fx.view === "grid" ? "자세히 보기" : "큰 아이콘 보기", ic: "☰", fn: toggleView }]);
      return;
    }
    var items2 = s.length ? [
      { t: "열기", ic: "↗", off: !one, fn: function () { openItem(one); } },
      one && !dirMode ? { t: "파일 위치 열기", ic: "📂", fn: function () { var up = one.path.slice(0, one.path.lastIndexOf("/")); fxLoad(up, true).then(function () { var i = -1; fx.items.forEach(function (x, n) { if (x.path === one.path) i = n; }); if (i >= 0) select(i); }); } } : null,
      one && one.dir ? null : { t: "창으로 열기 / 다른 앱으로", ic: "⧉", off: !one, fn: function () { openFile(one.path); } },
      one && /\.zip$/i.test(one.name) ? { t: "압축 풀기", ic: "🗜", fn: function () { fsOp({ op: "unzip", paths: [one.path] }, "압축을 풀었어요"); } } : null,
      "-",
      { t: "잘라내기", ic: "✂", fn: function () { clip("move"); } },
      { t: "복사", ic: "⧉", fn: function () { clip("copy"); } },
      { t: "붙여넣기", ic: "📋", off: !fx.clip || (!dirMode && !(one && one.dir)), fn: function () { paste(one && one.dir ? one.path : fx.path); } },
      "-",
      { t: "이름 바꾸기", ic: "✎", off: !one, fn: rename },
      { t: "압축하기 (.zip)", ic: "🗜", fn: function () { fsOp({ op: "zip", paths: s.map(function (x) { return x.path; }) }, "압축했어요"); } },
      { t: "보내기 (공유)", ic: "⇪", off: s.some(function (x) { return x.dir; }), fn: function () { A.fsShare(JSON.stringify(s.map(function (x) { return x.path; }))); } },
      { t: "삭제", ic: "🗑", fn: del }
    ] : [
      { t: "새 폴더", ic: "📁", fn: newFolder },
      { t: "붙여넣기", ic: "📋", off: !fx.clip, fn: function () { paste(fx.path); } },
      { t: "새로 고침", ic: "↻", fn: function () { fxLoad(fx.path); } },
      { t: fx.view === "grid" ? "자세히 보기" : "큰 아이콘 보기", ic: "☰", fn: toggleView },
      { t: load("fxHidden", false) ? "숨긴 파일 감추기" : "숨긴 파일 보기", ic: "👁", fn: function () { save("fxHidden", !load("fxHidden", false)); renderList(); } }
    ];
    D.menu(e.clientX, e.clientY, one ? one.name : s.length ? s.length + "개 선택" : "이 폴더", items2.filter(Boolean));
  });
  function clip(op) { var s = selList(); if (!s.length) return; fx.clip = { op: op, paths: s.map(function (x) { return x.path; }) }; renderCrumbs(); foot(); D.toast(s.length + "개 " + (op === "move" ? "잘라 뒀어요" : "복사해 뒀어요") + " · 붙여넣을 폴더에서 Ctrl+V"); }
  function paste(dest) {
    if (!fx.clip) return;
    var c = fx.clip;
    fsOp({ op: c.op, paths: c.paths, dest: dest }, c.op === "move" ? "옮겼어요" : "복사했어요");
    if (c.op === "move") fx.clip = null;
  }
  function fsOp(o, okMsg) {
    $("fxFoot").textContent = "작업 중…";
    D.call("fsOp", JSON.stringify(o)).then(function (r) {
      if (r && r.ok) { D.toast(okMsg + (r.done != null && r.done > 1 ? " (" + r.done + "개)" : "")); }
      else D.toast("하지 못했어요" + (r && r.error ? ": " + r.error : ""));
      if (fx.mode === "find") deepFind(fx.q); else fxLoad(fx.path);
    });
  }
  function rename() {
    var s = selList(); if (s.length !== 1) return;
    ask({ title: "이름 바꾸기", value: s[0].name, ok: "바꾸기", file: !s[0].dir }).then(function (v) { if (v && v !== s[0].name) fsOp({ op: "rename", paths: [s[0].path], name: v }, "이름을 바꿨어요"); });
  }
  function del() {
    var s = selList(); if (!s.length) return;
    ask({ title: s.length === 1 ? "'" + s[0].name + "'을(를) 삭제할까요?" : s.length + "개 항목을 삭제할까요?", text: "휴지통 없이 바로 지워져요. 되돌릴 수 없어요.", ok: "삭제" })
      .then(function (v) { if (v != null) fsOp({ op: "delete", paths: s.map(function (x) { return x.path; }) }, "삭제했어요"); });
  }
  function newFolder() { ask({ title: "새 폴더 이름", value: "새 폴더", ok: "만들기" }).then(function (v) { if (v) fsOp({ op: "mkdir", dest: fx.path, name: v.trim() }, "폴더를 만들었어요"); }); }
  function toggleView() { fx.view = fx.view === "grid" ? "list" : "grid"; save("fxView", fx.view); renderList(); }

  // 끌어다 놓기 (마우스): 폴더 위에 놓으면 옮기기, Ctrl 누르면 복사
  var dragPaths = null;
  $("fxList").addEventListener("dragstart", function (e) {
    var r = e.target.closest(".fx-row[data-n]"); if (!r) return;
    var i = +r.getAttribute("data-n"); if (!fx.sel[i]) select(i);
    dragPaths = selList().map(function (x) { return x.path; });
    e.dataTransfer.setData("text/plain", dragPaths.join("\n"));
    e.dataTransfer.effectAllowed = "copyMove";
  });
  function dropTarget(e) {
    var r = e.target.closest(".fx-row[data-n]");
    if (r) { var it = fx.items[+r.getAttribute("data-n")]; return it && it.dir ? { el: r, path: it.path } : null; }
    var g = e.target.closest("[data-go]");
    return g && g.getAttribute("data-go").charAt(0) !== ":" ? { el: g, path: g.getAttribute("data-go") } : null;
  }
  ["fxList", "fxSide", "fxPath"].forEach(function (id) {
    $(id).addEventListener("dragover", function (e) {
      var t = dropTarget(e);
      document.querySelectorAll(".drop").forEach(function (x) { if (!t || x !== t.el) x.classList.remove("drop"); });
      if (t && dragPaths && dragPaths.indexOf(t.path) < 0) { e.preventDefault(); t.el.classList.add("drop"); e.dataTransfer.dropEffect = e.ctrlKey ? "copy" : "move"; }
    });
    $(id).addEventListener("drop", function (e) {
      var t = dropTarget(e);
      document.querySelectorAll(".drop").forEach(function (x) { x.classList.remove("drop"); });
      if (!t || !dragPaths) return;
      e.preventDefault();
      fsOp({ op: e.ctrlKey ? "copy" : "move", paths: dragPaths, dest: t.path }, e.ctrlKey ? "복사했어요" : "옮겼어요");
      dragPaths = null;
    });
  });

  $("fxSide").addEventListener("click", function (e) { var b = e.target.closest("[data-go]"); if (b) fxLoad(b.getAttribute("data-go"), true); });
  $("fxPath").addEventListener("click", function (e) { var b = e.target.closest("[data-go]"); if (b) fxLoad(b.getAttribute("data-go"), true); });
  $("fxUp").addEventListener("click", function () { fxUpGo(); });
  $("fxBack").addEventListener("click", function () { fxBackGo(); });
  $("fxFwd").addEventListener("click", function () { fxFwdGo(); });
  $("fxNew").addEventListener("click", newFolder);
  $("fxPaste").addEventListener("click", function () { paste(fx.path); });
  $("fxView").addEventListener("click", toggleView);
  $("fxFind").addEventListener("input", function () { if (fx.mode !== "dir" && fx.mode !== "recent") return; fx.find = this.value.trim(); renderList(); });
  $("fxFind").addEventListener("keydown", function (e) {
    if (e.key === "Enter") { e.preventDefault(); deepFind(this.value); }
    if (e.key === "Escape") { this.value = ""; if (fx.mode === "find") fxBackGo(); else { fx.find = ""; renderList(); } }
  });
  $("fxClose").addEventListener("click", function () { $("fx").hidden = true; });
  $("fxMax").addEventListener("click", function () { $("fx").classList.toggle("max"); });
  // 머리 막대를 끌어 창 옮기기 · 두 번 눌러 최대화
  (function () {
    var h = $("fxHead"), d = null;
    h.addEventListener("dblclick", function () { $("fx").classList.toggle("max"); });
    h.addEventListener("pointerdown", function (e) {
      if (e.target.closest("button") || $("fx").classList.contains("max")) return;
      var w = $("fx");
      d = { x: e.clientX, y: e.clientY, l: w.offsetLeft, t: w.offsetTop };
      h.setPointerCapture(e.pointerId);
    });
    h.addEventListener("pointermove", function (e) {
      if (!d) return;
      var w = $("fx");
      w.style.left = Math.max(-w.offsetWidth + 120, d.l + (e.clientX - d.x) / z()) + "px";
      w.style.top = Math.max(0, d.t + (e.clientY - d.y) / z()) + "px";
    });
    h.addEventListener("pointerup", function () { d = null; });
  })();
  document.addEventListener("keydown", function (e) {
    if ($("fx").hidden || !$("ask").hidden) return;
    if (e.target && /INPUT|TEXTAREA/.test(e.target.tagName)) return;
    var s = selList(), k = e.key.toLowerCase(), c = e.ctrlKey || e.metaKey, hit = true;
    if (k === "enter" && s.length === 1) openItem(s[0]);
    else if (k === "backspace" || (e.altKey && k === "arrowup")) fxUpGo();
    else if (e.altKey && k === "arrowleft") fxBackGo();
    else if (e.altKey && k === "arrowright") fxFwdGo();
    else if (k === "delete") del();
    else if (k === "f2") rename();
    else if (k === "f5") { if (fx.mode === "find") deepFind(fx.q); else { fx.roots = null; fxLoad(fx.path); } }
    else if (c && k === "a") { visibleItems().forEach(function (it) { fx.sel[fx.items.indexOf(it)] = true; }); renderList(); }
    else if (c && k === "c") clip("copy");
    else if (c && k === "x") clip("move");
    else if (c && k === "v") { if (fx.mode === "dir") paste(fx.path); }
    else if (c && e.shiftKey && k === "n") { if (fx.mode === "dir") newFolder(); }
    else if (c && k === "f") $("fxFind").focus();
    else if (k === "arrowdown" || k === "arrowup") {
      var vs = visibleItems().map(function (it) { return fx.items.indexOf(it); }), p = vs.indexOf(fx.last);
      var n = vs[Math.max(0, Math.min(vs.length - 1, p + (k === "arrowdown" ? 1 : -1)))];
      if (n != null) { select(n, e.shiftKey ? { shiftKey: true } : null); var row = $("fxList").querySelector('[data-n="' + n + '"]'); if (row) row.scrollIntoView({ block: "nearest" }); }
    } else hit = false;
    if (hit) { e.preventDefault(); e.stopPropagation(); }
  }, true);

  /* ───────── 빠른 설정 · 알림 센터 ───────── */
  function togglePanel(id) {
    var open = $(id).hidden;
    WIN.closeAll(); D.toggleDrawer(false);
    if (!open) return;
    if (id === "qs") renderQS(); else renderNC();
    $(id).hidden = false;
  }
  function batteryLeft(q) {
    if (q.charging && q.chargeLeft > 0) return "완충까지 약 " + hm(q.chargeLeft / 60000);
    if (!q.charging && q.chargeUah > 0 && Math.abs(q.nowUa) > 20000) return "약 " + hm(q.chargeUah / Math.abs(q.nowUa) * 60) + " 남음";
    return q.charging ? "충전 중" : "";
  }
  function hm(min) { min = Math.round(min); var h = Math.floor(min / 60); return (h ? h + "시간 " : "") + (min % 60) + "분"; }
  function renderQS() {
    var q = A ? J(A.quick(), {}) : { vol: 7, volMax: 15, canWrite: false, bright: 120, rotate: true, torch: false, saver: false, battery: 73, charging: false, chargeUah: 4200000, nowUa: -650000 };
    var n = A ? J(A.notis(), {}) : {};
    var kbd = A ? A.getPref("lockOnKbd", false) : false;
    var t = function (id, ic, label, on) { return '<button type="button" class="tile' + (on ? " on" : "") + '" data-q="' + id + '"><i>' + ic + "</i>" + label + "</button>"; };
    $("qs").innerHTML = '<div class="tiles">' +
      t("wifi", "📶", "와이파이", false) + t("bt", "ᛒ", "블루투스", false) + t("dnd", "🌙", "방해 금지", n.dnd) +
      t("torch", "🔦", "손전등", q.torch) + t("rotate", "⟳", "자동 회전", q.rotate) + t("saver", "🍃", "절전 모드", q.saver) +
      t("shot", "📷", "화면 캡처", false) + t("lock", "🔒", "화면 잠금", false) + t("kbd", "⌨", "키보드 떼면 잠금", kbd) + "</div>" +
      (q.canWrite ? '<div class="slider"><span>☀</span><input type="range" min="1" max="255" value="' + (q.bright || 128) + '" id="qsBright" aria-label="밝기"></div>'
        : '<div class="slider"><span>☀</span><button type="button" class="btn" data-q="write" style="flex:1">밝기 · 회전 조절 허용하기</button></div>') +
      '<div class="slider"><span>🔊</span><input type="range" min="0" max="' + (q.volMax || 15) + '" value="' + (q.vol || 0) + '" id="qsVol" aria-label="소리 크기"></div>' +
      '<div class="qs-foot"><span>🔋 ' + (q.battery != null ? q.battery + "%" : "") + (q.charging ? " ⚡" : "") + ' <span class="dim">' + batteryLeft(q) + "</span></span>" +
      '<span><button type="button" class="tb" data-q="battery" title="배터리 · 전원 모드">전원 모드</button><button type="button" class="tb" data-q="settings" title="모든 설정">⚙</button></span></div>';
    var br = $("qsBright"), vo = $("qsVol");
    if (br) br.oninput = function () { A.setBright(+this.value); };
    vo.oninput = function () { A.setVolume(+this.value); };
  }
  $("qs").addEventListener("click", function (e) {
    var b = e.target.closest("[data-q]"); if (!b || !A) return;
    var q = b.getAttribute("data-q");
    if (q === "wifi") A.openPanel("internet");
    else if (q === "bt") A.openPanel("bt");
    else if (q === "saver") A.openPanel("saver");
    else if (q === "battery") A.openPanel("battery");
    else if (q === "settings") A.openSettings();
    else if (q === "write") A.openPanel("write");
    else if (q === "torch") { if (!A.torch()) D.toast("손전등을 켜지 못했어요"); }
    else if (q === "rotate") { var cur0 = J(A.quick(), {}).rotate; if (!A.setRotate(!cur0)) { D.toast("'시스템 설정 수정'을 허용해 주세요"); A.openPanel("write"); } }
    else if (q === "dnd") { var nn = J(A.notis(), {}); if (!nn.access) { D.toast("알림 접근을 허용하면 방해 금지를 켤 수 있어요"); A.openPanel("noti"); } else A.dnd(!nn.dnd); }
    else if (q === "shot") { $("qs").hidden = true; setTimeout(function () { if (!A.global("shot")) needA11y(); }, 300); }
    else if (q === "lock") { if (!A.global("lock")) needA11y(); }
    else if (q === "kbd") { A.setPref("lockOnKbd", !A.getPref("lockOnKbd", false)); if (!info().a11y) needA11y(); }
    setTimeout(renderQS, 400);
  });

  var calMonth = null;
  function renderNC() {
    var n = A ? J(A.notis(), {}) : { access: true, items: [{ key: "1", pkg: "com.google.android.gm", app: "Gmail", title: "새 메일", text: "회의 자료 보내드립니다", time: Date.now() - 6e5, clear: true }] };
    var items0 = n.items || [];
    var html = '<div class="nc-head"><b>알림</b>' + (items0.length ? '<button type="button" class="link" data-n="all">모두 지우기</button>' : "") + "</div>";
    if (!n.access) html += '<div class="noti"><b>알림을 여기서 보려면</b><p>알림 접근에서 \'덜누름 PC 런처 알림 센터\'를 켜 주세요. 알림은 이 화면에 보여 주기만 하고 저장하거나 보내지 않아요.</p><div style="margin-top:8px"><button type="button" class="btn primary" data-n="perm">알림 접근 허용</button></div></div>';
    else if (!items0.length) html += '<div class="dim small" style="padding:10px 4px 4px">새 알림 없음</div>';
    html += items0.map(function (x) {
      var a = byPkg(x.pkg);
      return '<div class="noti" data-key="' + esc(x.key) + '"><div class="app">' + (a ? '<img src="' + D.icon(a) + '" alt="">' : "") + esc(x.app) + " · " + ago(x.time) + "</div><b>" + esc(x.title) + "</b><p>" + esc(x.text) + "</p>" + (x.clear ? '<button type="button" class="xx" data-x="' + esc(x.key) + '" aria-label="지우기">✕</button>' : "") + "</div>";
    }).join("");
    html += calendar();
    $("nc").innerHTML = html;
  }
  function calendar() {
    var now = new Date(), m = calMonth || new Date(now.getFullYear(), now.getMonth(), 1);
    calMonth = m;
    var first = new Date(m.getFullYear(), m.getMonth(), 1), start = new Date(first); start.setDate(1 - first.getDay());
    var cells = ["일", "월", "화", "수", "목", "금", "토"].map(function (d, i) { return '<span class="wd' + (i === 0 ? " sun" : i === 6 ? " sat" : "") + '">' + d + "</span>"; });
    for (var i = 0; i < 42; i++) {
      var d = new Date(start); d.setDate(start.getDate() + i);
      var cls = (d.getMonth() !== m.getMonth() ? "out" : "") + (d.toDateString() === now.toDateString() ? " today" : "") + (d.getDay() === 0 ? " sun" : d.getDay() === 6 ? " sat" : "");
      cells.push('<span class="' + cls + '">' + d.getDate() + "</span>");
    }
    return '<div class="cal"><div class="cal-head"><b>' + now.toLocaleDateString("ko-KR", { month: "long", day: "numeric", weekday: "long" }) + '</b></div><div class="cal-head"><span>' + m.getFullYear() + "년 " + (m.getMonth() + 1) + '월</span><span><button type="button" data-c="-1" aria-label="이전 달">‹</button><button type="button" data-c="0" aria-label="이번 달">•</button><button type="button" data-c="1" aria-label="다음 달">›</button></span></div><div class="cal-grid">' + cells.join("") + '</div><div style="margin-top:8px;text-align:right"><button type="button" class="link" data-n="calapp">캘린더 앱 열기</button></div></div>';
  }
  $("nc").addEventListener("click", function (e) {
    var c = e.target.closest("[data-c]");
    if (c) { var v = +c.getAttribute("data-c"), m = calMonth; calMonth = v === 0 ? null : new Date(m.getFullYear(), m.getMonth() + v, 1); renderNC(); return; }
    var x = e.target.closest("[data-x]");
    if (x) { A.notiDismiss(x.getAttribute("data-x")); x.closest(".noti").remove(); return; }
    var nb = e.target.closest("[data-n]");
    if (nb) {
      var w = nb.getAttribute("data-n");
      if (w === "all") { A.notiDismiss(""); setTimeout(renderNC, 300); }
      else if (w === "perm") A.openPanel("noti");
      else if (w === "calapp") { var a = byPkg("com.google.android.calendar") || byPkg("com.android.calendar") || byPkg("com.samsung.android.calendar"); if (a) D.openApp(a); else D.toast("캘린더 앱이 없어요"); }
      return;
    }
    var it = e.target.closest(".noti[data-key]");
    if (it && A) { A.notiOpen(it.getAttribute("data-key")); WIN.closeAll(); }
  });
  function notiBadge() {
    var n = A ? J(A.notis(), {}) : {}, c = (n.items || []).length, b = $("clock");
    var s = b.querySelector(".badge");
    if (!s) { s = document.createElement("span"); s.className = "badge"; s.style.cssText = "min-width:18px;height:18px;border-radius:9px;background:#4cc2ff;color:#000;font-size:11px;font-weight:600;line-height:18px;text-align:center;padding:0 5px"; b.appendChild(s); }
    s.textContent = c > 99 ? "99+" : String(c);
    s.hidden = !c;
    b.querySelector(".bell").style.display = c ? "none" : "";
  }

  /* ───────── 작업 보기 · 여러 데스크톱 ───────── */
  function openTV() { WIN.closeAll(); D.toggleDrawer(false); renderTV(); $("tv").hidden = false; }
  function renderTV() {
    refreshVis();
    var runs;
    if (shz() && D.running.length) runs = D.running.map(function (t) { return { pkg: t.pkg, task: t.task }; });
    else {
      var ps = vis.list.slice();
      curApps().slice().reverse().forEach(function (p) { if (ps.indexOf(p) < 0) ps.push(p); });
      runs = ps.filter(function (p) { return byPkg(p); }).map(function (p) { return { pkg: p }; });
    }
    var html = '<div class="tv-title"><b>작업 보기</b><span class="dim small">' + esc(desks[cur].name) + " · 열린 앱 " + runs.length + '개</span><span class="grow"></span><button type="button" class="btn" data-t="split">화면 분할</button><button type="button" class="btn" data-t="recents">안드로이드 최근 앱</button><button type="button" class="btn" data-t="close">닫기 (Esc)</button></div>';
    html += '<div class="tv-desks">' + desks.map(function (d, i) {
      return '<button type="button" class="tv-desk' + (i === cur ? " on" : "") + '" data-d="' + i + '"><b>' + esc(d.name) + "</b><small>앱 " + d.apps.length + '개</small><div class="imgs">' +
        d.apps.slice(-6).map(function (p) { var a = byPkg(p); return a ? '<img src="' + D.icon(a) + '" alt="">' : ""; }).join("") + "</div>" +
        (desks.length > 1 ? '<span class="xx" data-dx="' + i + '" role="button" aria-label="데스크톱 지우기">✕</span>' : "") + "</button>";
    }).join("") + '<button type="button" class="tv-desk add" data-d="new" aria-label="새 데스크톱">＋</button></div>';
    html += '<div class="tv-apps">' + (runs.length ? runs.map(function (r) {
      var a = byPkg(r.pkg); if (!a) return "";
      return '<div class="tv-app" data-p="' + esc(r.pkg) + '"' + (r.task != null ? ' data-task="' + r.task + '"' : "") + '><img src="' + D.icon(a) + '" alt=""><span>' + esc(a.label) + "</span><small>" + (vis.top === r.pkg ? "맨 앞" : vis.list.indexOf(r.pkg) >= 0 ? "보이는 중" : "열림") + '</small><button type="button" class="xx" data-close="1" aria-label="닫기">✕</button></div>';
    }).join("") : '<div class="dim">이 데스크톱에서 연 앱이 없어요. 앱을 열면 여기에 모여요.</div>') + "</div>";
    $("tv").innerHTML = html;
  }
  $("tv").addEventListener("click", function (e) {
    var t = e.target.closest("[data-t]");
    if (t) { var tt = t.getAttribute("data-t"); $("tv").hidden = true; if (tt === "recents") { if (!A.global("recents")) A.recents(); } else if (tt === "split") openSplit(); return; }
    var dx = e.target.closest("[data-dx]");
    if (dx) { e.stopPropagation(); removeDesk(+dx.getAttribute("data-dx")); return; }
    var d = e.target.closest("[data-d]");
    if (d) { var v = d.getAttribute("data-d"); if (v === "new") { desks.push({ name: "데스크톱 " + (desks.length + 1), apps: [] }); switchDesk(desks.length - 1); } else switchDesk(+v); renderTV(); return; }
    var app = e.target.closest(".tv-app");
    if (!app) { if (e.target === $("tv")) $("tv").hidden = true; return; }
    var p = app.getAttribute("data-p");
    if (e.target.closest("[data-close]")) { closeApp(p, app.hasAttribute("data-task") ? +app.getAttribute("data-task") : null); return; }
    $("tv").hidden = true;
    var a = byPkg(p); if (a) D.openApp(a);
  });
  function switchDesk(n) {
    if (n < 0 || n >= desks.length || n === cur) return;
    cur = n; saveDesks();
    D.toast(desks[cur].name);
    deskShown = false;
    if (A) A.toFront();
    var l = desks[cur].apps.slice();
    l.forEach(function (p, i) { setTimeout(function () { var a = byPkg(p); if (a) D.openApp(a); }, 500 + i * 350); });
    markBar();
  }
  function removeDesk(i) {
    if (desks.length < 2) return;
    var gone = desks.splice(i, 1)[0], to = Math.max(0, i - 1);
    gone.apps.forEach(function (p) { if (desks[to].apps.indexOf(p) < 0) desks[to].apps.push(p); });
    desks.forEach(function (d, k) { if (/^데스크톱 \d+$/.test(d.name)) d.name = "데스크톱 " + (k + 1); });
    if (cur >= desks.length || cur === i) cur = to; else if (cur > i) cur--;
    saveDesks(); renderTV(); markBar();
  }

  /* ───────── 화면 분할: 2~3개 앱을 한 번에 나란히 ───────── */
  var SPLITS = [
    ["h2", "반반", [[0, 0, .5, 1], [.5, 0, 1, 1]]],
    ["h2a", "⅔ · ⅓", [[0, 0, .6667, 1], [.6667, 0, 1, 1]]],
    ["h2b", "⅓ · ⅔", [[0, 0, .3333, 1], [.3333, 0, 1, 1]]],
    ["h3", "3등분", [[0, 0, .3333, 1], [.3333, 0, .6667, 1], [.6667, 0, 1, 1]]],
    ["l1r2", "왼쪽 크게 + 오른쪽 둘", [[0, 0, .5, 1], [.5, 0, 1, .5], [.5, .5, 1, 1]]],
    ["l2r1", "왼쪽 둘 + 오른쪽 크게", [[0, 0, .5, .5], [0, .5, .5, 1], [.5, 0, 1, 1]]]
  ];
  var split = { lay: null, keys: [], slot: 0 };
  function prev(cells, keys, active) {
    return '<span class="sp-prev">' + cells.map(function (c, i) {
      var a = keys && keys[i] ? D.byKey[keys[i]] : null;
      return '<i style="left:' + c[0] * 100 + "%;top:" + c[1] * 100 + "%;width:" + (c[2] - c[0]) * 100 + "%;height:" + (c[3] - c[1]) * 100 + '%"' + (active === i ? ' class="on"' : "") + (keys ? ' data-slot="' + i + '"' : "") + ">" +
        (a ? '<img src="' + D.icon(a) + '" alt=""><small>' + esc(a.label) + "</small>" : keys ? "<small>" + (i + 1) + "번 앱 고르기</small>" : "") + "</i>";
    }).join("") + "</span>";
  }
  function openSplit(firstKey) {
    WIN.closeAll(); D.toggleDrawer(false);
    if (!info().freeform) {
      ask({ title: "화면 분할을 쓰려면 창 모드가 필요해요", text: "런처 설정 → <b>① 앱을 창으로 띄우기 (자유 창)</b>를 켜고 다시 시작해 주세요.", ok: "런처 설정 열기" }).then(function (v) { if (v != null) D.openSetup(); });
      return;
    }
    split = { lay: null, keys: firstKey ? [firstKey] : [], slot: firstKey ? 1 : 0 };
    renderSplit();
    $("ask").hidden = false;
  }
  WIN.openSplit = openSplit;
  function renderSplit() {
    var el = $("ask"), last = load("lastSplit", null), h;
    if (!split.lay) {
      h = '<div class="box sp" role="dialog"><b>화면 분할 — 배치 고르기</b>' +
        (last && last.keys.every(function (k) { return D.byKey[k]; }) ? '<button type="button" class="sp-last" data-sp="last">' + prev(layOf(last.lay)[2], last.keys) + "<span>지난 분할 다시 열기<br><small>" + last.keys.map(function (k) { return esc(D.byKey[k].label); }).join(" · ") + "</small></span></button>" : "") +
        '<div class="sp-grid">' + SPLITS.map(function (L) { return '<button type="button" data-lay="' + L[0] + '">' + prev(L[2]) + "<small>" + L[1] + " · " + L[2].length + "개</small></button>"; }).join("") + "</div>" +
        '<div class="btns"><button type="button" class="btn" data-sp="no">취소</button></div></div>';
    } else {
      var L = layOf(split.lay), cells = L[2], q = (split.q || "").toLowerCase();
      var open = curApps().slice().reverse().concat(vis.list), seen = {}, list = [];
      open.concat(recentApps.map(function (k) { return k.split("/")[0]; })).forEach(function (p) { var a = byPkg(p); if (a && !seen[p]) { seen[p] = 1; list.push(a); } });
      D.apps.slice().sort(function (a, b) { return a.label.localeCompare(b.label, "ko"); }).forEach(function (a) { if (!seen[a.pkg]) list.push(a); });
      list = list.filter(function (a) { return !q || a.label.toLowerCase().indexOf(q) >= 0; });
      h = '<div class="box sp" role="dialog"><b>' + esc(L[1]) + " — " + (split.slot < cells.length ? (split.slot + 1) + "번 자리에 넣을 앱" : "모두 골랐어요") + "</b>" +
        '<div class="sp-big">' + prev(cells, split.keys.concat(Array(cells.length).fill(null)).slice(0, cells.length), split.slot) + "</div>" +
        '<input id="spQ" placeholder="앱 찾기" value="' + esc(split.q || "") + '">' +
        '<div class="sp-apps">' + list.map(function (a) { var k = D.key(a), used = split.keys.indexOf(k) >= 0; return '<button type="button" data-pick="' + esc(k) + '"' + (used ? ' class="used"' : "") + '><img src="' + D.icon(a) + '" alt="">' + esc(a.label) + "</button>"; }).join("") + "</div>" +
        '<div class="btns"><button type="button" class="btn" data-sp="back">배치 다시 고르기</button><span class="grow"></span><button type="button" class="btn" data-sp="no">취소</button><button type="button" class="btn primary" data-sp="go"' + (split.keys.filter(Boolean).length < cells.length ? " disabled" : "") + ">분할로 열기</button></div></div>";
    }
    el.innerHTML = h;
    var qi = $("spQ");
    if (qi) { qi.oninput = function () { split.q = this.value; var pos = this.selectionStart; renderSplit(); var n = $("spQ"); n.focus(); n.setSelectionRange(pos, pos); }; }
    el.onkeydown = function (e) { e.stopPropagation(); if (e.key === "Escape") el.hidden = true; };
    el.onclick = function (e) {
      var t = e.target;
      if (t === el) { el.hidden = true; return; }
      var ly = t.closest("[data-lay]"); if (ly) { split.lay = ly.getAttribute("data-lay"); split.keys = split.keys.slice(0, layOf(split.lay)[2].length); split.slot = Math.min(split.keys.length, layOf(split.lay)[2].length - 1); renderSplit(); return; }
      var sl = t.closest("[data-slot]"); if (sl) { split.slot = +sl.getAttribute("data-slot"); renderSplit(); return; }
      var pk = t.closest("[data-pick]");
      if (pk) {
        var k = pk.getAttribute("data-pick"), cells = layOf(split.lay)[2], old = split.keys.indexOf(k);
        if (old >= 0 && old !== split.slot) split.keys[old] = null;
        split.keys[split.slot] = k;
        var next = -1; for (var i = 0; i < cells.length; i++) if (!split.keys[i]) { next = i; break; }
        split.slot = next >= 0 ? next : cells.length;
        renderSplit(); return;
      }
      var b = t.closest("[data-sp]"); if (!b) return;
      var w = b.getAttribute("data-sp");
      if (w === "no") el.hidden = true;
      else if (w === "back") { split.lay = null; renderSplit(); }
      else if (w === "last") { var l = load("lastSplit", null); el.hidden = true; runSplit(l.lay, l.keys); }
      else if (w === "go") { el.hidden = true; runSplit(split.lay, split.keys); }
    };
  }
  function layOf(id) { return SPLITS.filter(function (L) { return L[0] === id; })[0] || SPLITS[0]; }
  function runSplit(lay, keys) {
    var cells = layOf(lay)[2];
    save("lastSplit", { lay: lay, keys: keys });
    keys.forEach(function (k, i) {
      setTimeout(function () {
        var a = appOfKey(k); if (!a) return;
        D.openApp(a, "frac:" + cells[i].map(function (v) { return v.toFixed(4); }).join(","));
      }, i * 650);
    });
    D.toast(keys.length + "개 앱을 나란히 여는 중…" + (shz() ? "" : " · 이미 열린 앱은 자리가 안 바뀔 수 있어요 (Shizuku 연결 시 정확히)"));
  }

  /* ───────── 작업 표시줄 단추 바꿔 달기 ───────── */
  function rebind(id, fn) { var o = $(id), n = o.cloneNode(true); o.parentNode.replaceChild(n, o); n.addEventListener("click", function (e) { e.stopPropagation(); fn(e); }); }
  rebind("qsBtn", function () { togglePanel("qs"); });
  rebind("notiBtn", function () { togglePanel("nc"); });
  rebind("recentsBtn", openTV);
  $("splitBtn").addEventListener("click", function (e) { e.stopPropagation(); openSplit(); });
  $("clock").addEventListener("click", function (e) { e.stopPropagation(); togglePanel("nc"); });
  $("searchBtn").addEventListener("click", function (e) { e.stopPropagation(); D.toggleDrawer(true); });
  $("moreRecBtn").addEventListener("click", function (e) { e.stopPropagation(); $("startHome").hidden = true; $("startAll").hidden = false; D.renderDrawer(); });
  $("trayBtn").addEventListener("click", function (e) {
    e.stopPropagation();
    var t = $("tray"), open = t.hidden;
    WIN.closeAll();
    if (!open) return;
    t.hidden = false;
    var r = this.getBoundingClientRect();
    t.style.left = Math.max(6, r.left / z() + 20 - t.offsetWidth / 2) + "px";
    this.classList.add("on");
  });
  $("tray").addEventListener("click", function () { $("tray").hidden = true; $("trayBtn").classList.remove("on"); });
  $("cornerBtn").addEventListener("click", function (e) { e.stopPropagation(); showDesktop(false); });
  $("vdBtn").addEventListener("click", function (e) { e.stopPropagation(); openTV(); });

  WIN.closeAll = function () { hideAll(["qs", "nc", "folderPop", "peek", "tv", "tray"]); var tb = $("trayBtn"); if (tb) tb.classList.remove("on"); };
  WIN.back = function () {
    var order = ["ask", "folderPop", "qs", "nc", "tv", "fx"];
    for (var i = 0; i < order.length; i++) if (!$(order[i]).hidden) { $(order[i]).hidden = true; return true; }
    return false;
  };
  document.addEventListener("keydown", function (e) {
    if (e.key === "Escape" && WIN.back()) { e.preventDefault(); e.stopPropagation(); }
  }, true);

  /* ───────── 런처 설정: 윈도우처럼 쓰기 ───────── */
  WIN.setupCard = function () {
    var i = info(), q = A ? J(A.quick(), {}) : {}, n = A ? J(A.notis(), {}) : {}, f = A ? J(A.fsRoots(), {}) : {};
    var row = function (ok, name, what, btn) {
      return '<tr><td>' + (ok ? '<span class="state ok">켜짐</span>' : '<span class="state no">꺼짐</span>') + "</td><td><b>" + name + '</b><br><span class="small dim">' + what + "</span></td><td>" + (ok ? "" : '<button type="button" class="btn" data-w="' + btn + '">허용</button>') + "</td></tr>";
    };
    var sc = A ? A.getPref("shortcuts", true) : true;
    return '<div class="card" id="winCard"><div class="row"><h3>윈도우 노트북처럼 쓰기</h3></div>' +
      '<table class="keys">' +
      row(i.a11y, "접근성: 덜누름 PC 런처 창 막대", "키보드 단축키 · 앱 창 막대 · 화면 잠금 · 전원 메뉴", "a11y") +
      (!i.a11y && shz() ? '<tr><td></td><td><span class="small dim">접근성 화면에서 \'앱의 액세스가 거부됨\'이 뜨면 이 단추로 켜세요.</span></td><td><button type="button" class="btn primary" data-w="a11yShz">Shizuku로 켜기</button></td></tr>' : "") +
      row(f.access, "모든 파일 접근", "내 컴퓨터 (윈도우 키+E)", "files") +
      row(n.access, "알림 접근", "알림 센터 · 방해 금지", "noti") +
      (!n.access && shz() ? '<tr><td></td><td><span class="small dim">\'제한된 설정으로 제어됨\'이라 못 켜면 이 단추로 켜세요.</span></td><td><button type="button" class="btn primary" data-w="notiShz">Shizuku로 켜기</button></td></tr>' : "") +
      row(q.canWrite, "시스템 설정 수정", "빠른 설정의 밝기 · 자동 회전", "write") + "</table>" +
      '<p style="margin-top:12px"><b>키보드 단축키</b> (블루투스 · USB 키보드)</p><table class="keys">' +
      [["⊞ 윈도우 키", "시작 메뉴"], ["⊞+D", "바탕화면 보기 / 되돌리기"], ["⊞+E", "내 컴퓨터"], ["⊞+A / ⊞+N", "빠른 설정 / 알림 센터"], ["⊞+← → ↑ ↓", "창 왼쪽 · 오른쪽 · 최대 · 최소화 (없으면 나란히 보기)"], ["⊞+Z", "창 배치 고르기 (Shizuku)"], ["⊞+Ctrl+← →", "데스크톱 바꾸기"], ["⊞+Tab · Alt+Tab", "최근 앱"], ["Alt+F4", "창 닫기"], ["Alt (혼자)", "한/영 바꾸기"], ["Enter / Shift+Enter", "카카오톡 보내기 / 줄 바꿈"], ["Ctrl+Shift+Esc", "작업 보기 (열린 앱)"], ["⊞+L", "화면 잠금"], ["⊞+Shift+S · PrtSc", "화면 캡처"], ["⊞+I", "런처 설정"]]
        .map(function (r) { return "<tr><td><kbd>" + r[0] + "</kbd></td><td>" + r[1] + "</td></tr>"; }).join("") + "</table>" +
      '<div class="btns" style="margin-top:10px"><button type="button" class="btn" data-w="sc">' + (sc ? "단축키 끄기" : "단축키 켜기") + "</button></div>" +
      '<p style="margin-top:12px"><b>Alt 키로 한/영 바꾸기</b> ' + (i.altHan !== false ? '<span class="state ok">켜짐</span>' : '<span class="state no">꺼짐</span>') +
        '<br><span class="small dim">Alt만 눌렀다 떼면 한글 ↔ 영어가 바뀌어요 (Alt+Tab · Alt+F4는 그대로). 접근성이 켜져 있어야 하고, 키보드 옆의 한/영 단추를 대신 눌러 줘요' + (shz() ? "." : " — 그 단추를 꺼 두었다면 Shizuku가 필요해요.") + "</span></p>" +
      '<div class="btns"><button type="button" class="btn" data-w="alt">' + (i.altHan !== false ? "Alt 한/영 끄기" : "Alt 한/영 켜기") + "</button></div>" +
      '<p style="margin-top:12px"><b>카카오톡에서 Enter로 보내기</b> ' + (i.enterSend !== false ? '<span class="state ok">켜짐</span>' : '<span class="state no">꺼짐</span>') +
        '<br><span class="small dim">Enter를 누르면 메시지가 바로 가고, 줄을 바꾸려면 Shift+Enter를 누르세요. 접근성이 켜져 있어야 해요.</span></p>' +
      '<div class="btns"><button type="button" class="btn" data-w="enter">' + (i.enterSend !== false ? "Enter로 보내기 끄기" : "Enter로 보내기 켜기") + "</button></div>" +
      '<p style="margin-top:12px"><b>키보드를 붙이면 화면 자판 숨기기</b> ' + (i.kbd ? '<span class="state ok">키보드 연결됨</span>' : '<span class="state no">키보드 없음</span>') +
        '<br><span class="small dim">포고핀 키보드 덮개 · 블루투스 · USB 키보드가 붙어 있으면 모든 앱에서 화면 자판을 띄우지 않아요. 아래에서 \'화면 자판도 보이기\'를 켤 때만 떠요.</span></p>' +
      '<div class="btns">' + (i.imeShow ? '<span class="state no">화면 자판도 보임</span><button type="button" class="btn primary" data-b="imeoff">화면 자판 숨기기</button>'
        : (i.imeHard ? '<span class="state no">아직 화면 자판이 떠요</span>' + (shz() ? '<button type="button" class="btn primary" data-b="imeoff">지금 숨기기</button>' : '<button type="button" class="btn" data-b="hardkbd">키보드 설정 열기</button>')
          : '<span class="state ok">숨김</span>') + '<button type="button" class="btn" data-b="imeon">화면 자판도 보이기</button>') + "</div>" +
      (i.imeHard && !i.imeShow && !shz() && !i.secureOk ? '<p class="small dim">처음 한 번은 Shizuku를 켜거나, 키보드 설정 → <b>물리 키보드</b> → <b>화면 키보드 표시</b>를 직접 꺼 주세요. Shizuku로 한 번 맞추면 그 뒤로는 Shizuku 없이도 자동으로 숨겨요.</p>' : "") +
      '<p style="margin-top:12px"><b>작업 표시줄 정렬</b></p><div class="btns"><button type="button" class="btn' + (load("barAlign", "center") !== "left" ? " primary" : "") + '" data-w="align-center">가운데 (윈도우 11)</button><button type="button" class="btn' + (load("barAlign", "center") === "left" ? " primary" : "") + '" data-w="align-left">왼쪽 (윈도우 10)</button></div>' +
      '<p class="small dim" style="margin-top:10px">안드로이드가 막아 둬서 못 하는 것: 작업 표시줄의 창 미리보기 그림(다른 앱 화면을 찍을 수 없음), 터치패드 세 손가락 제스처, 노트북 덮개 감지 — 대신 이름 · 상태 미리보기, 단축키, \'키보드 떼면 잠금\'을 넣었어요.</p></div>';
  };
  $("setupBody").addEventListener("click", function (e) {
    var b = e.target.closest("[data-w]"); if (!b || !A) return;
    var w = b.getAttribute("data-w");
    if (w === "sc") { A.setPref("shortcuts", !A.getPref("shortcuts", true)); D.renderSetup(); return; }
    if (w === "notiShz") {
      D.call("notiViaShizuku").then(function (r) {
        D.toast(r && r.ok ? "알림 접근을 켰어요" : "켜지 못했어요 · Shizuku가 켜져 있는지 확인해 주세요");
        setTimeout(function () { D.renderSetup(); }, 1500);
      });
      return;
    }
    if (w === "a11yShz") {
      D.call("a11yViaShizuku").then(function (r) {
        D.toast(r && r.ok ? "접근성을 켰어요" : "켜지 못했어요 · Shizuku가 켜져 있는지 확인해 주세요");
        setTimeout(function () { D.renderSetup(); }, 1500);
      });
      return;
    }
    if (w === "enter") { var en = !A.getPref("enterSend", true); A.setPref("enterSend", en); if (en && !info().a11y) needA11y(); D.renderSetup(); return; }
    if (w === "alt") { var on = !A.getPref("altHan", true); A.setPref("altHan", on); if (on && !info().a11y) needA11y(); D.renderSetup(); return; }
    if (w === "align-center" || w === "align-left") { save("barAlign", w.slice(6)); document.body.classList.toggle("bar-left", w === "align-left"); D.renderSetup(); return; }
    A.openPanel(w === "a11y" ? "a11y" : w);
  });

  /* ───────── 시작 ───────── */
  document.body.classList.toggle("bar-left", load("barAlign", "center") === "left");
  refreshVis();
  WIN.renderDesk();
  markBar();
  notiBadge();
  window.addEventListener("resize", function () { WIN.renderDesk(); });
  if (/selftest=1/.test(location.search)) D.log("WIN READY desks=" + desks.length + " items=" + items.length);
})();
