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
    var h = 330 + rows * 41 + ($("notifs").hidden ? 0 : 44);            // 카드 높이(u): 위 줄 · 큰 날짜 · 달력 · 아래 줄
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
    var set0 = set; set = function () { set0(); paintWeather(); };
    clearTimeout(heroTimer);
    if (!animate) { set(); return; }
    var hero = document.querySelector(".hero");
    hero.classList.add("fade");
    heroTimer = setTimeout(function () { set(); hero.classList.remove("fade"); }, 180);
  }
  function paintEvent(animate) {
    if (nfSel) { paintNotifPill(animate); return; }
    $("event").classList.remove("is-notif");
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
    if (nfSel) { if (N) N.openNotif(nfSel.k); nfSel = null; markNotifs(); paintEvent(true); return; }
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
    var nb = $("notifBtn");
    if (N && N.notifAccess()) { nb.textContent = "허용됨"; nb.className = "pill-btn ok"; } else { nb.textContent = "알림 접근 허용"; nb.className = "pill-btn"; }
    var ns = pref("nshow", "0");
    Array.prototype.forEach.call($("notifShow").children, function (b) { b.setAttribute("aria-pressed", String(b.dataset.v === ns)); });
    var r = region(); $("regionName").textContent = r ? r.name : "없음";
    showRegions(PRESETS);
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
    if (N && now.getMinutes() % 30 === 0) N.refreshWeather();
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
  window.aodRefresh = function () { evCache = {}; shown = null; loadNotifs(); loadWeather(); select(sel, false); if (!$("sheet").hidden) openSheet(); };


  /* ---------- 설정값 ---------- */
  function pref(k, d) { try { var v = N ? N.getPref(k) : localStorage.getItem("aod-" + k); return v == null || v === "" ? d : v; } catch (e) { return d; } }
  function setPref(k, v) { try { if (N) N.setPref(k, v); else localStorage.setItem("aod-" + k, v); } catch (e) {} }

  /* ---------- 날씨 ---------- */
  var PRESETS = [["서울", 37.5665, 126.978], ["부산", 35.1796, 129.0756], ["인천", 37.4563, 126.7052], ["대구", 35.8714, 128.6014], ["대전", 36.3504, 127.3845],
                 ["광주", 35.1595, 126.8526], ["울산", 35.5384, 129.3114], ["수원", 37.2636, 127.0286], ["제주", 33.4996, 126.5312]].map(function (a) { return { name: a[0], lat: a[1], lon: a[2] }; });
  var WX = null;
  function region() { try { return JSON.parse(pref("region", "") || "null"); } catch (e) { return null; } }
  var ICON = {
    sun: '<svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="4"/><path d="M12 3v2M12 19v2M3 12h2M19 12h2M5.6 5.6l1.4 1.4M17 17l1.4 1.4M5.6 18.4 7 17M17 7l1.4-1.4"/></svg>',
    moon: '<svg viewBox="0 0 24 24"><path d="M19 14.5A7.5 7.5 0 0 1 9.5 5a7.5 7.5 0 1 0 9.5 9.5z"/></svg>',
    part: '<svg viewBox="0 0 24 24"><path d="M8 4v1.5M3.5 8H5M4.8 4.8l1 1M12.2 4.8l-1 1"/><path d="M5.5 11.5a3.5 3.5 0 0 1 6.3-2.6"/><path d="M8 19h9a3.5 3.5 0 0 0 .4-7 5 5 0 0 0-9.6 1.2A3 3 0 0 0 8 19z"/></svg>',
    cloud: '<svg viewBox="0 0 24 24"><path d="M7 18h10a4 4 0 0 0 .5-8 6 6 0 0 0-11.4 1.6A3.3 3.3 0 0 0 7 18z"/></svg>',
    fog: '<svg viewBox="0 0 24 24"><path d="M4 9h16M6 13h12M4 17h16"/></svg>',
    rain: '<svg viewBox="0 0 24 24"><path d="M7 14h10a4 4 0 0 0 .5-8 6 6 0 0 0-11.4 1.6A3.3 3.3 0 0 0 7 14z"/><path d="M8 17l-1 3M12 17l-1 3M16 17l-1 3"/></svg>',
    snow: '<svg viewBox="0 0 24 24"><path d="M7 14h10a4 4 0 0 0 .5-8 6 6 0 0 0-11.4 1.6A3.3 3.3 0 0 0 7 14z"/><path d="M8 18h.01M12 20h.01M16 18h.01M10 21h.01M14 21h.01"/></svg>',
    storm: '<svg viewBox="0 0 24 24"><path d="M7 14h10a4 4 0 0 0 .5-8 6 6 0 0 0-11.4 1.6A3.3 3.3 0 0 0 7 14z"/><path d="M12.5 14l-2 4h3l-2 4"/></svg>'
  };
  function icOf(code, day) {
    if (code === 0) return day === false ? "moon" : "sun";
    if (code <= 2) return "part";
    if (code === 3) return "cloud";
    if (code === 45 || code === 48) return "fog";
    if (code >= 95) return "storm";
    if ((code >= 71 && code <= 77) || code === 85 || code === 86) return "snow";
    return "rain";
  }
  var WXNAME = function (c) { return c === 0 ? "맑음" : c <= 2 ? "구름 조금" : c === 3 ? "흐림" : c === 45 || c === 48 ? "안개" : c >= 95 ? "뇌우" : (c >= 71 && c <= 77) || c === 85 || c === 86 ? "눈" : "비"; };
  function paintWeather() {
    var el = $("wx"), r = region();
    if (!WX || !r || !WX.daily) { el.hidden = true; return; }
    var ymd = sel.getFullYear() + "-" + pad(sel.getMonth() + 1) + "-" + pad(sel.getDate());
    var i = WX.daily.time.indexOf(ymd);
    if (i < 0) { el.hidden = true; return; }
    var hi = Math.round(WX.daily.temperature_2m_max[i]), lo = Math.round(WX.daily.temperature_2m_min[i]);
    if (same(sel, today) && WX.current) {
      $("wxIc").innerHTML = ICON[icOf(WX.current.weather_code, WX.current.is_day === 1)];
      $("wxT").textContent = Math.round(WX.current.temperature_2m) + "°";
      $("wxR").textContent = hi + "° / " + lo + "° · " + r.name;
      el.setAttribute("aria-label", r.name + " 지금 " + WXNAME(WX.current.weather_code) + " " + Math.round(WX.current.temperature_2m) + "도, 최고 " + hi + "도 최저 " + lo + "도");
    } else {
      $("wxIc").innerHTML = ICON[icOf(WX.daily.weather_code[i], true)];
      $("wxT").textContent = hi + "°";
      $("wxR").textContent = lo + "° · " + r.name;
      el.setAttribute("aria-label", r.name + " " + WXNAME(WX.daily.weather_code[i]) + ", 최고 " + hi + "도 최저 " + lo + "도");
    }
    el.hidden = false;
  }
  window.aodWeather = function (json) { try { WX = json ? (typeof json === "string" ? JSON.parse(json) : json) : null; } catch (e) { WX = null; } paintWeather(); };
  function loadWeather() {
    if (N) { window.aodWeather(N.weather()); return; }
    // 브라우저 미리보기용 예시
    var t = [], mx = [], mn = [], wc = [];
    for (var i = 0; i < 7; i++) { var d = new Date(today.getFullYear(), today.getMonth(), today.getDate() + i); t.push(d.getFullYear() + "-" + pad(d.getMonth() + 1) + "-" + pad(d.getDate())); mx.push(5 - i % 3); mn.push(-4 + i % 2); wc.push([0, 2, 3, 61, 71, 0, 1][i]); }
    if (!region()) setPref("region", JSON.stringify(PRESETS[0]));
    window.aodWeather({ current: { temperature_2m: 3.2, weather_code: 0, is_day: 1 }, daily: { time: t, temperature_2m_max: mx, temperature_2m_min: mn, weather_code: wc } });
  }
  function showRegions(list) {
    var r = region();
    $("regionList").innerHTML = list.map(function (x, i) { return '<button type="button" data-i="' + i + '" aria-pressed="' + String(!!r && r.name === x.name) + '"></button>'; }).join("") || '<span class="muted small">찾은 곳이 없어요</span>';
    Array.prototype.forEach.call($("regionList").querySelectorAll("button"), function (b) {
      var x = list[+b.dataset.i]; b.textContent = x.label || x.name;
      b.addEventListener("click", function () {
        setPref("region", JSON.stringify({ name: x.name, lat: x.lat, lon: x.lon }));
        $("regionName").textContent = x.name; showRegions(list);
        WX = null; paintWeather(); if (N) N.refreshWeather(); else loadWeather();
      });
    });
  }
  function findRegion() {
    var q = $("regionQ").value.trim(); if (!q) { showRegions(PRESETS); return; }
    $("regionList").innerHTML = '<span class="muted small">찾는 중…</span>';
    if (N) N.geocode(q); else window.aodGeo("[]");
  }
  window.aodGeo = function (json) {
    var a = []; try { a = typeof json === "string" ? JSON.parse(json) : json; } catch (e) {}
    showRegions(a.map(function (g) { return { name: g.name, lat: g.lat, lon: g.lon, label: g.name + (g.area ? " · " + g.area : "") }; }));
  };
  $("regionGo").addEventListener("click", findRegion);
  $("regionQ").addEventListener("keydown", function (e) { if (e.key === "Enter") { e.preventDefault(); findRegion(); } });

  /* ---------- 알림 ---------- */
  var NF = [], nfSel = null, nfTimer = 0;
  function loadNotifs() {
    var on = N ? N.notifAccess() : true;
    try { NF = on ? (N ? JSON.parse(N.notifs()) : [
      { k: "a", app: "메시지", ic: "", t: "엄마", x: "저녁 먹고 가니?", n: 2 },
      { k: "b", app: "캘린더", ic: "", t: "크리스마스 저녁", x: "오후 6:00 · 집", n: 1 }]) : []; } catch (e) { NF = []; }
    var box = $("notifs"), was = box.hidden;
    box.hidden = !NF.length;
    var max = 8;
    box.innerHTML = NF.slice(0, max).map(function (f, i) {
      return '<button type="button" class="nf" data-i="' + i + '" aria-label="' + f.app.replace(/"/g, "") + " 알림 " + f.n + '개">' +
        (f.ic ? '<img alt="" src="' + f.ic + '">' : '<svg viewBox="0 0 24 24" style="width:55%;height:55%"><path d="M6 16V11a6 6 0 0 1 12 0v5l1.5 2h-15z"/><path d="M10 20a2 2 0 0 0 4 0"/></svg>') +
        (f.n > 1 ? "<b>" + f.n + "</b>" : "") + "</button>";
    }).join("") + (NF.length > max ? '<span class="nf-more">+' + (NF.length - max) + "</span>" : "");
    if (nfSel && !NF.some(function (f) { return f.k === nfSel.k; })) nfSel = null;
    markNotifs();
    if (was !== box.hidden) fit();
    paintEvent(false);
  }
  function markNotifs() { Array.prototype.forEach.call($("notifs").querySelectorAll(".nf"), function (b) { b.classList.toggle("on", !!nfSel && NF[+b.dataset.i] && NF[+b.dataset.i].k === nfSel.k); }); }
  function paintNotifPill(animate) {
    var box = $("event"), body = $("evBody"), f = nfSel, show = pref("nshow", "0") === "1";
    var put = function () {
      box.classList.remove("empty"); box.classList.add("is-notif");
      body.innerHTML = '<span class="ev-app"></span><span class="ev-title"></span>' + (show && f.x ? '<span class="ev-loc"></span>' : "") + '<span class="ev-more">열기 ›</span>';
      body.querySelector(".ev-app").textContent = f.app;
      body.querySelector(".ev-title").textContent = show ? (f.t || "새 알림") : "알림 " + f.n + "개";
      if (show && f.x) body.querySelector(".ev-loc").textContent = f.x;
    };
    if (!animate) { put(); return; }
    body.classList.add("swap"); setTimeout(function () { put(); body.classList.remove("swap"); }, 160);
  }
  $("notifs").addEventListener("click", function (e) {
    var b = e.target.closest(".nf"); if (!b) return;
    var f = NF[+b.dataset.i];
    nfSel = nfSel && nfSel.k === f.k ? null : f;
    markNotifs(); paintEvent(true); poke();
    clearTimeout(nfTimer);
    if (nfSel) nfTimer = setTimeout(function () { nfSel = null; markNotifs(); paintEvent(true); }, 10000);
  });
  $("notifBtn").addEventListener("click", function () { if (N) N.notifSettings(); });
  $("notifShow").addEventListener("click", function (e) {
    var b = e.target.closest("button"); if (!b) return;
    setPref("nshow", b.dataset.v);
    Array.prototype.forEach.call(this.children, function (x) { x.setAttribute("aria-pressed", String(x === b)); });
    if (nfSel) paintEvent(false);
  });
  window.aodNotifs = loadNotifs;

  /* ---------- 시작 ---------- */
  try { view = localStorage.getItem("aod-view") || "month"; } catch (e) {}
  applyTheme();
  loadWeather();
  loadNotifs();
  select(today, false);
  setView(view);
  tick();
  setTimeout(function () { tick(); setInterval(tick, 60000); }, (60 - new Date().getSeconds()) * 1000 + 50);
  window.addEventListener("resize", fit);
  if (N && MODE === "app" && !N.hasCal() && !localStorage.getItem("aod-seen")) { localStorage.setItem("aod-seen", "1"); openSheet(); }
  console.log("AOD READY " + MODE);
})();
