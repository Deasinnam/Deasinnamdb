/* 덜누름 AOD — 달력 화면
   안드로이드에서는 window.AOD(자바)가 캘린더 · 배터리 · 설정을 줍니다.
   브라우저에서 열면 예시 일정으로 보여 줍니다(미리보기용). */
(function () {
  "use strict";
  var N = window.AOD || null;
  var $ = function (id) { return document.getElementById(id); };
  var WD = ["일요일", "월요일", "화요일", "수요일", "목요일", "금요일", "토요일"];
  var DOW = ["월", "화", "수", "목", "금", "토", "일"];
  var MODE = N ? N.mode() : (location.hash.indexOf("dream") >= 0 ? "dream" : "app");
  document.documentElement.classList.toggle("dream", MODE === "dream");

  var today = startOfDay(new Date());
  var sel = new Date(today);
  var view = "month";
  var shown = null;            // 지금 그려진 달(1일)
  var evCache = {};            // "YYYY-M" → { "YYYYMMDD": [ev…] }
  var evIdx = 0;

  function startOfDay(d) { return new Date(d.getFullYear(), d.getMonth(), d.getDate()); }
  function key(d) { return d.getFullYear() * 10000 + (d.getMonth() + 1) * 100 + d.getDate(); }
  function same(a, b) { return key(a) === key(b); }
  function pad(n) { return (n < 10 ? "0" : "") + n; }
  function hm(ms) { var d = new Date(ms); return pad(d.getHours()) + ":" + pad(d.getMinutes()); }

  /* ---------- 크기: 카드가 화면에 꼭 맞게 ---------- */
  function fit() {
    var rows = view === "week" ? 1 : rowsOf(sel);
    var h = 330 + rows * 41;            // 카드 높이(u): 위 줄 · 큰 날짜 · 달력 · 아래 줄
    var u = Math.min(window.innerWidth * 0.9 / 340, window.innerHeight * 0.9 / h, 2.6);
    document.documentElement.style.setProperty("--u", u.toFixed(3) + "px");
  }

  /* ---------- 테마 ---------- */
  function themePref() { try { return (N && N.getTheme()) || localStorage.getItem("aod-theme") || "auto"; } catch (e) { return "auto"; } }
  function applyTheme() {
    var p = themePref(), h = new Date().getHours();
    var dark = p === "dark" || (p === "auto" && (h >= 19 || h < 7));
    document.documentElement.classList.toggle("dark", dark);
    Array.prototype.forEach.call($("themeChips").children, function (b) { b.setAttribute("aria-pressed", String(b.dataset.theme === p)); });
  }
  $("themeChips").addEventListener("click", function (e) {
    var b = e.target.closest("button"); if (!b) return;
    try { localStorage.setItem("aod-theme", b.dataset.theme); } catch (x) {}
    if (N) N.setTheme(b.dataset.theme);
    applyTheme();
  });

  /* ---------- 일정 ---------- */
  function sample(y, m) {
    // 브라우저 미리보기용 예시 (녹화 영상과 비슷하게)
    var out = {}, add = function (d, h, mi, t, l) {
      var b = new Date(y, m, d, h, mi).getTime();
      (out[key(new Date(y, m, d))] = out[key(new Date(y, m, d))] || []).push({ b: b, e: b + 36e5, t: t, l: l, a: false });
    };
    add(7, 9, 0, "팀 회의", "3층"); add(7, 14, 0, "디자인 리뷰", "");
    add(11, 19, 0, "저녁 약속", "성수");
    add(14, 10, 0, "치과", ""); add(14, 16, 0, "통화", "");
    add(18, 8, 0, "운동", "헬스장"); add(18, 12, 30, "점심", ""); add(18, 20, 0, "영화", "");
    add(21, 11, 0, "장보기", ""); add(22, 10, 0, "회의", "");
    add(23, 9, 0, "제주 가는 비행기", "2시간"); add(23, 18, 0, "숙소 체크인", "");
    add(25, 18, 0, "크리스마스 저녁", "집");
    add(28, 15, 0, "정리", ""); add(30, 13, 0, "점심", ""); add(31, 23, 30, "새해 전야", "옥상");
    return out;
  }
  function monthEvents(d) {
    var y = d.getFullYear(), m = d.getMonth(), k = y + "-" + m;
    if (evCache[k]) return evCache[k];
    var map = {};
    if (!N) map = sample(y, m);
    else if (N.hasCal()) {
      // 앞뒤 달 칸까지 보이므로 한 주씩 여유
      var from = new Date(y, m, 1 - 7).getTime(), to = new Date(y, m + 1, 8).getTime();
      try {
        JSON.parse(N.events(from, to)).forEach(function (ev) {
          // 여러 날 일정은 걸친 날마다
          var d0 = startOfDay(new Date(ev.a ? ev.b + new Date(ev.b).getTimezoneOffset() * 6e4 : ev.b));
          var end = ev.a ? ev.e + new Date(ev.e).getTimezoneOffset() * 6e4 - 1 : Math.max(ev.b, ev.e - 1);
          for (var c = d0, i = 0; c.getTime() <= end && i < 40; c = new Date(c.getFullYear(), c.getMonth(), c.getDate() + 1), i++) {
            (map[key(c)] = map[key(c)] || []).push(ev);
          }
        });
      } catch (e) {}
      Object.keys(map).forEach(function (k2) { map[k2].sort(function (a, b) { return (b.a - a.a) || (a.b - b.b); }); });
    }
    evCache[k] = map;
    return map;
  }
  function eventsOn(d) {
    var a = monthEvents(d)[key(d)] || [];
    // 앞뒤 달 칸에 보이는 날은 그 달 캐시에도 있음
    return a;
  }

  /* ---------- 달력 ---------- */
  function firstCell(d) { var f = new Date(d.getFullYear(), d.getMonth(), 1); var off = (f.getDay() + 6) % 7; return new Date(f.getFullYear(), f.getMonth(), 1 - off); }
  function rowsOf(d) { var f = firstCell(d), last = new Date(d.getFullYear(), d.getMonth() + 1, 0); return Math.ceil(((last - f) / 864e5 + 1) / 7); }

  $("dow").innerHTML = DOW.map(function (s, i) { return '<span' + (i >= 5 ? ' class="we"' : "") + ">" + s + "</span>"; }).join("");

  function buildGrid() {
    var m1 = new Date(sel.getFullYear(), sel.getMonth(), 1);
    shown = m1;
    var f = firstCell(sel), rows = rowsOf(sel), ev = monthEvents(sel), html = "";
    for (var i = 0; i < rows * 7; i++) {
      var d = new Date(f.getFullYear(), f.getMonth(), f.getDate() + i);
      var cls = "day" + (d.getMonth() !== sel.getMonth() ? " out" : "") + (same(d, today) ? " today" : "");
      var n = (ev[key(d)] || []).length, dots = "";
      for (var j = 0; j < Math.min(n, 3); j++) dots += "<i></i>";
      html += '<button type="button" class="' + cls + '" data-k="' + key(d) + '" aria-label="' + (d.getMonth() + 1) + "월 " + d.getDate() + "일" + (n ? ", 일정 " + n + "개" : "") + '"><span class="n">' + d.getDate() + '</span><span class="dots">' + dots + "</span></button>";
    }
    $("grid").innerHTML = html;
    $("clip").style.setProperty("--rows", view === "week" ? 1 : rows);
  }
  function markSel() {
    Array.prototype.forEach.call($("grid").children, function (b) { b.classList.toggle("sel", +b.dataset.k === key(sel)); });
    var f = firstCell(sel), row = Math.floor((sel - f) / 864e5 / 7);
    $("grid").style.transform = view === "week" ? "translateY(calc(" + (-row * 41) + " * var(--u)))" : "none";
    $("clip").style.setProperty("--rows", view === "week" ? 1 : rowsOf(sel));
  }

  /* ---------- 큰 날짜 · 일정 줄 ---------- */
  var heroTimer = 0;
  function paintHero(animate) {
    var set = function () {
      $("bigNum").textContent = sel.getDate();
      $("weekday").textContent = WD[sel.getDay()];
      $("monthYear").textContent = sel.getFullYear() + "년 " + (sel.getMonth() + 1) + "월";
    };
    clearTimeout(heroTimer);
    if (!animate) { set(); return; }
    var hero = document.querySelector(".hero");
    hero.classList.add("fade");
    heroTimer = setTimeout(function () { set(); hero.classList.remove("fade"); }, 180);
  }
  function paintEvent(animate) {
    var list = eventsOn(sel), box = $("event"), body = $("evBody");
    if (evIdx >= list.length) evIdx = 0;
    var put = function () {
      box.classList.toggle("empty", !list.length);
      if (!list.length) { body.innerHTML = '<span class="ev-empty">' + (N && !N.hasCal() && MODE === "app" ? "캘린더 일정 읽기를 허용해 주세요" : "일정 없음") + "</span>"; return; }
      var e = list[evIdx];
      body.innerHTML = '<span class="ev-time">' + (e.a ? "종일" : hm(e.b)) + '</span><span class="ev-title"></span>' + (e.l ? '<span class="ev-loc"></span>' : "") +
        (list.length > 1 ? '<span class="ev-more">' + (evIdx + 1) + "/" + list.length + "</span>" : "");
      body.querySelector(".ev-title").textContent = e.t || "(제목 없음)";
      if (e.l) body.querySelector(".ev-loc").textContent = e.l;
    };
    if (!animate) { put(); return; }
    body.classList.add("swap");
    setTimeout(function () { put(); body.classList.remove("swap"); }, 160);
  }
  function firstUpcoming() {
    var list = eventsOn(sel), now = Date.now();
    if (!same(sel, today)) return 0;
    for (var i = 0; i < list.length; i++) if (list[i].a || list[i].e > now) return i;
    return 0;
  }

  /* ---------- 고르기 ---------- */
  function select(d, animate) {
    var monthChanged = !shown || d.getMonth() !== shown.getMonth() || d.getFullYear() !== shown.getFullYear();
    sel = startOfDay(d);
    if (monthChanged) buildGrid();
    markSel();
    evIdx = firstUpcoming();
    paintHero(animate);
    paintEvent(animate);
    fit();
  }
  function setView(v) {
    view = v;
    var seg = document.querySelector(".seg");
    seg.classList.toggle("is-month", v === "month");
    Array.prototype.forEach.call(seg.querySelectorAll("button"), function (b) { b.setAttribute("aria-selected", String(b.dataset.view === v)); });
    markSel(); fit();
    try { localStorage.setItem("aod-view", v); } catch (e) {}
  }

  $("grid").addEventListener("click", function (e) {
    var b = e.target.closest(".day"); if (!b) return;
    var k = +b.dataset.k, d = new Date(Math.floor(k / 10000), Math.floor(k / 100) % 100 - 1, k % 100);
    if (same(d, sel)) { cycle(); return; }
    select(d, true); poke();
  });
  document.querySelector(".seg").addEventListener("click", function (e) { var b = e.target.closest("button"); if (b) { setView(b.dataset.view); poke(); } });
  function cycle() { var n = eventsOn(sel).length; if (n > 1) { evIdx = (evIdx + 1) % n; paintEvent(true); } }
  $("event").addEventListener("click", function () {
    if (N && !N.hasCal() && MODE === "app") { N.askCal(); return; }
    cycle(); poke();
  });
  $("addBtn").addEventListener("click", function () {
    var t = new Date(sel.getFullYear(), sel.getMonth(), sel.getDate(), Math.max(9, new Date().getHours() + 1)).getTime();
    if (N) N.add(t); poke();
  });

  // 좌우로 밀면 다음/이전 달(주간 보기에서는 주)
  var sx = 0, sy = 0, st = 0;
  $("well").addEventListener("touchstart", function (e) { sx = e.touches[0].clientX; sy = e.touches[0].clientY; st = Date.now(); }, { passive: true });
  $("well").addEventListener("touchend", function (e) {
    var dx = e.changedTouches[0].clientX - sx, dy = e.changedTouches[0].clientY - sy;
    if (Math.abs(dx) < 50 || Math.abs(dx) < Math.abs(dy) * 1.5 || Date.now() - st > 600) return;
    var s = dx < 0 ? 1 : -1;
    select(view === "week" ? new Date(sel.getFullYear(), sel.getMonth(), sel.getDate() + 7 * s)
                           : new Date(sel.getFullYear(), sel.getMonth() + s, Math.min(sel.getDate(), new Date(sel.getFullYear(), sel.getMonth() + s + 1, 0).getDate())), true);
    poke();
  }, { passive: true });

  /* ---------- 설정 창 ---------- */
  function openSheet() {
    applyTheme();
    var c = $("calBtn");
    if (N && N.hasCal()) { c.textContent = "허용됨"; c.className = "pill-btn ok"; } else { c.textContent = "일정 읽기 허용"; c.className = "pill-btn"; }
    $("sheet").hidden = false;
  }
  $("menuBtn").addEventListener("click", openSheet);
  $("sheetClose").addEventListener("click", function () { $("sheet").hidden = true; });
  $("sheet").addEventListener("click", function (e) { if (e.target === this) this.hidden = true; });
  $("calBtn").addEventListener("click", function () { if (N) N.askCal(); });
  $("dreamBtn").addEventListener("click", function () { if (N) N.dreamSettings(); });

  /* ---------- 시계 · 배터리 · 번인 방지 ---------- */
  function tick() {
    var now = new Date();
    $("clockTime").textContent = pad(now.getHours()) + ":" + pad(now.getMinutes());
    var bt = $("battery");
    try {
      var b = N ? JSON.parse(N.battery()) : { p: 82, c: MODE === "dream" };
      bt.textContent = b.p >= 0 ? (b.c ? "충전 중 " : "") + b.p + "%" : "";
      bt.classList.toggle("charging", !!b.c);
    } catch (e) { bt.textContent = ""; }
    if (!same(startOfDay(now), today)) {          // 자정이 지나면 오늘로
      today = startOfDay(now); evCache = {}; shown = null; select(today, true);
    }
    applyTheme();
    if (MODE === "dream") {                        // 화면 보호기: 1분마다 몇 픽셀씩 옮겨 번인 방지
      var m = now.getMinutes();
      $("stage").style.transform = "translate(" + ((m * 7) % 13 - 6) + "px," + ((m * 5) % 11 - 5) + "px)";
    }
  }
  var idle = 0;
  function poke() {
    clearTimeout(idle);
    if (MODE !== "dream") return;
    idle = setTimeout(function () { if (!same(sel, today)) select(today, true); }, 60000);  // 1분 동안 안 만지면 오늘로
  }

  // 자바가 부름: 캘린더 허용 · 일정이 바뀜 · 화면이 다시 켜짐
  window.aodRefresh = function () { evCache = {}; shown = null; select(sel, false); if (!$("sheet").hidden) openSheet(); };

  /* ---------- 시작 ---------- */
  try { view = localStorage.getItem("aod-view") || "month"; } catch (e) {}
  applyTheme();
  select(today, false);
  setView(view);
  tick();
  setTimeout(function () { tick(); setInterval(tick, 60000); }, (60 - new Date().getSeconds()) * 1000 + 50);
  window.addEventListener("resize", fit);
  if (N && MODE === "app" && !N.hasCal() && !localStorage.getItem("aod-seen")) { localStorage.setItem("aod-seen", "1"); openSheet(); }
  console.log("AOD READY " + MODE);
})();
