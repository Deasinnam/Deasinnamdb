/* 덜누름 AOD — 시계 · 날씨 · 달력
   안드로이드에서는 window.AOD(자바)가 캘린더 · 날씨 · 배터리 · 설정을 줍니다.
   브라우저에서 열면 예시 일정 · 날씨로 보여 줍니다(미리보기용). */
(function () {
  "use strict";
  var N = window.AOD || null;
  var $ = function (id) { return document.getElementById(id); };
  var NAMES = "일월화수목금토";
  var MODE = N ? N.mode() : (location.hash.indexOf("dream") >= 0 ? "dream" : "app");
  document.documentElement.classList.toggle("dream", MODE === "dream");
  var pad = function (n) { return (n < 10 ? "0" : "") + n; };
  var key = function (d) { return d.getFullYear() * 10000 + (d.getMonth() + 1) * 100 + d.getDate(); };
  var sod = function (d) { return new Date(d.getFullYear(), d.getMonth(), d.getDate()); };
  var hm = function (ms) { var d = new Date(ms); return pad(d.getHours()) + ":" + pad(d.getMinutes()); };

  /* ---------- 설정값 ---------- */
  function pref(k, d) { try { var v = N ? N.getPref(k) : localStorage.getItem("aod-" + k); return v == null || v === "" ? d : v; } catch (e) { return d; } }
  function setPref(k, v) { try { if (N) N.setPref(k, v); else localStorage.setItem("aod-" + k, v); } catch (e) {} }

  var selected = sod(new Date()), stamp = key(selected), weekView = pref("week", "0") === "1", evIdx = 0;

  /* ---------- 테마 ---------- */
  function themePref() { try { return (N && N.getTheme()) || localStorage.getItem("aod-theme") || "auto"; } catch (e) { return "auto"; } }
  function applyTheme() {
    var p = themePref(), h = new Date().getHours();
    document.documentElement.classList.toggle("dark", p === "dark" || (p === "auto" && (h >= 19 || h < 7)));
    mark($("themeChips"), "theme", p);
    var sk = pref("skin", "basic");
    document.documentElement.setAttribute("data-skin", sk);
    mark($("skinChips"), "skin", sk);
    var pc = pref("paintColor", "#e0301e");
    if (sk === "paint") document.documentElement.style.setProperty("--accent", pc); else document.documentElement.style.removeProperty("--accent");
    if (document.documentElement.classList.contains("scene") && window.Wall) Wall.show(pref("wall", "none"), document.documentElement.classList.contains("dark"));
    Array.prototype.forEach.call($("palette").children, function (b) { b.setAttribute("aria-pressed", String(b.dataset.c === pc)); });
  }
  function mark(box, attr, v) { Array.prototype.forEach.call(box.children, function (b) { b.setAttribute("aria-pressed", String(b.dataset[attr] === v)); }); }

  /* ---------- 크기: 화면에 꼭 맞게 ---------- */
  function fit() {
    var w = innerWidth, h = innerHeight, L = $("layout");
    document.body.classList.toggle("wide", w / h > 0.8);   // 펼친 화면(거의 정사각형 이상): 시계 | 달력 나란히
    var s = Math.min((w - 24) / L.offsetWidth, (h - 32) / L.offsetHeight, 2.4);
    var m = Math.floor(Date.now() / 60000), dx = 0, dy = 0;
    if (MODE === "dream") { dx = Math.round(Math.sin(m * 2) * 8); dy = Math.round(Math.cos(m) * 10); }   // 번인 방지: 1분마다 조금씩
    L.style.transform = "translate(" + dx + "px," + dy + "px) scale(" + s.toFixed(3) + ")";
  }

  /* ---------- 일정 ---------- */
  var cache = {};
  function sample(y, m) {
    var out = {}, add = function (d, h, mi, t, l) {
      var b = new Date(y, m, d, h, mi).getTime(), k = key(new Date(y, m, d));
      (out[k] = out[k] || []).push({ b: b, e: b + 36e5, t: t, l: l, a: false });
    };
    add(7, 9, 0, "팀 회의", "3층"); add(7, 14, 0, "디자인 리뷰", ""); add(11, 19, 0, "저녁 약속", "성수");
    add(14, 10, 0, "치과", ""); add(14, 16, 0, "통화", ""); add(18, 8, 0, "운동", "헬스장"); add(18, 12, 30, "점심", ""); add(18, 20, 0, "영화", "");
    add(21, 11, 0, "장보기", ""); add(23, 9, 0, "제주 가는 비행기", "2시간"); add(25, 18, 0, "저녁 모임", "집"); add(new Date().getDate(), 18, 30, "가족 저녁", "집");
    return out;
  }
  function monthMap(y, m) {
    var k = y + "-" + m;
    if (cache[k]) return cache[k];
    var map = {};
    if (!N) map = sample(y, m);
    else if (N.hasCal()) {
      try {
        JSON.parse(N.events(new Date(y, m, -7).getTime(), new Date(y, m + 1, 8).getTime())).forEach(function (ev) {
          var tz = function (t) { return ev.a ? t + new Date(t).getTimezoneOffset() * 6e4 : t; };   // 종일 일정은 UTC 자정 기준
          var end = ev.a ? tz(ev.e) - 1 : Math.max(ev.b, ev.e - 1);
          for (var c = sod(new Date(tz(ev.b))), i = 0; c.getTime() <= end && i < 40; c = new Date(c.getFullYear(), c.getMonth(), c.getDate() + 1), i++)
            (map[key(c)] = map[key(c)] || []).push(ev);
        });
      } catch (e) {}
      Object.keys(map).forEach(function (q) { map[q].sort(function (a, b) { return (b.a - a.a) || (a.b - b.b); }); });
    }
    return (cache[k] = map);
  }
  function eventsOn(d) { return monthMap(d.getFullYear(), d.getMonth())[key(d)] || []; }

  /* ---------- 달력 ---------- */
  $("labels").innerHTML = Array.prototype.map.call("월화수목금토일", function (s) { return "<span>" + s + "</span>"; }).join("");
  function render() {
    var d = selected, yr = d.getFullYear(), mo = d.getMonth(), first = new Date(yr, mo, 1, 12), offset = (first.getDay() + 6) % 7,
        idx = d.getDate() + offset - 1, rows = Math.ceil((new Date(yr, mo + 1, 0).getDate() + offset) / 7), w = weekView;
    $("dateTx").textContent = pad(d.getDate());
    $("weekday").textContent = NAMES[d.getDay()] + "요일";
    $("month").textContent = yr + "년 " + (mo + 1) + "월";
    $("thumb").style.transform = "translateX(" + (w ? 0 : 100) + "%)";
    $("week").className = w ? "on" : ""; $("full").className = w ? "" : "on";
    $("week").setAttribute("aria-selected", String(w)); $("full").setAttribute("aria-selected", String(!w));
    $("calendar").style.height = 40 + (w ? 1 : rows) * 40 + "px";
    $("days").style.transform = "translateY(" + (w ? -40 * Math.floor(idx / 7) : 0) + "px)";
    $("cursor").style.transform = "translate(" + (idx % 7 * 44) + "px," + Math.floor(idx / 7) * 40 + "px)";
    var cur = $("cursor"), days = $("days");
    days.textContent = ""; days.appendChild(cur);
    for (var i = 0; i < rows * 7; i++) {
      var t = new Date(yr, mo, 1 - offset + i, 12), b = document.createElement("button"), n = eventsOn(t).length;
      b.type = "button";
      b.className = "day" + (i === idx ? " sel" : t.getMonth() !== mo ? " outside" : key(t) === stamp ? " now" : "");
      b.textContent = t.getDate();
      b.setAttribute("aria-label", (t.getMonth() + 1) + "월 " + t.getDate() + "일" + (n ? ", 일정 " + n + "개" : ""));
      b.tabIndex = w && Math.floor(i / 7) !== Math.floor(idx / 7) ? -1 : 0;
      if (n) { var s = document.createElement("small"); s.textContent = "•".repeat(Math.min(3, n)); b.appendChild(s); }
      b.onclick = (function (tt) { return function () { if (key(tt) === key(selected)) cycle(); else choose(tt); poke(); }; })(t);
      days.appendChild(b);
    }
    paintEvent(false);
    fit();
  }
  function firstUpcoming() {
    var a = eventsOn(selected), now = Date.now();
    if (key(selected) !== stamp) return 0;
    for (var i = 0; i < a.length; i++) if (a[i].a || a[i].e > now) return i;
    return 0;
  }
  function paintEvent(animate) {
    var a = eventsOn(selected), box = $("event"), body = $("evBody");
    if (evIdx >= a.length) evIdx = 0;
    var put = function () {
      box.classList.toggle("empty", !a.length);
      if (!a.length) { body.textContent = N && !N.hasCal() && MODE === "app" ? "캘린더 일정 읽기를 허용해 주세요" : "등록된 일정이 없습니다"; return; }
      var e = a[evIdx];
      body.innerHTML = '<span class="ev-time">' + (e.a ? "종일" : hm(e.b)) + '</span><span class="ev-title"></span>' + (e.l ? '<span class="ev-loc"></span>' : "") +
        (a.length > 1 ? '<span class="ev-more">' + (evIdx + 1) + "/" + a.length + "</span>" : "");
      body.querySelector(".ev-title").textContent = e.t || "(제목 없음)";
      if (e.l) body.querySelector(".ev-loc").textContent = e.l;
    };
    if (!animate) { put(); return; }
    body.classList.add("swap"); setTimeout(function () { put(); body.classList.remove("swap"); }, 150);
  }
  function choose(d) {
    selected = sod(d); evIdx = firstUpcoming(); render();
    if ($("date").animate) $("date").animate([{ opacity: 0, transform: "translateY(8px)" }, { opacity: 1, transform: "none" }], { duration: 340 });
  }
  function change(n) {
    var t = new Date(selected);
    if (weekView) t.setDate(t.getDate() + n * 7);
    else { var day = t.getDate(); t.setDate(1); t.setMonth(t.getMonth() + n); t.setDate(Math.min(day, new Date(t.getFullYear(), t.getMonth() + 1, 0).getDate())); }
    choose(t);
  }
  function cycle() { var n = eventsOn(selected).length; if (n > 1) { evIdx = (evIdx + 1) % n; paintEvent(true); } }

  $("week").onclick = function () { weekView = true; setPref("week", "1"); render(); poke(); };
  $("full").onclick = function () { weekView = false; setPref("week", "0"); render(); poke(); };
  $("today").onclick = function () { choose(new Date()); poke(); };
  var tx = 0, ty = 0;
  $("calendar").addEventListener("pointerdown", function (e) { tx = e.clientX; ty = e.clientY; });
  $("calendar").addEventListener("pointerup", function (e) {
    var dx = e.clientX - tx;
    if (Math.abs(dx) > 38 && Math.abs(dx) > Math.abs(e.clientY - ty)) { change(dx < 0 ? 1 : -1); suppress = Date.now() + 280; poke(); }
  });
  var suppress = 0;
  document.addEventListener("click", function (e) { if (Date.now() < suppress) { e.preventDefault(); e.stopImmediatePropagation(); } }, true);
  $("event").onclick = function () { if (N && !N.hasCal() && MODE === "app") { N.askCal(); return; } cycle(); poke(); };
  $("add").onclick = function () {
    var t = new Date(selected.getFullYear(), selected.getMonth(), selected.getDate(), Math.max(9, new Date().getHours() + 1)).getTime();
    if (N) N.add(t);
  };

  /* ---------- 날씨 (시계 아래) ---------- */
  var PRESETS = [["서울", 37.5665, 126.978], ["부산", 35.1796, 129.0756], ["인천", 37.4563, 126.7052], ["대구", 35.8714, 128.6014], ["대전", 36.3504, 127.3845],
                 ["광주", 35.1595, 126.8526], ["울산", 35.5384, 129.3114], ["수원", 37.2636, 127.0286], ["제주", 33.4996, 126.5312]].map(function (a) { return { name: a[0], lat: a[1], lon: a[2] }; });
  var WX = null;
  function region() { try { return JSON.parse(pref("region", "") || "null"); } catch (e) { return null; } }
  var CL = '<path d="M7 14h10a4 4 0 0 0 .5-8 6 6 0 0 0-11.4 1.6A3.3 3.3 0 0 0 7 14z"/>';
  var ICON = {
    sun: '<circle cx="12" cy="12" r="4"/><path d="M12 3v2M12 19v2M3 12h2M19 12h2M5.6 5.6l1.4 1.4M17 17l1.4 1.4M5.6 18.4 7 17M17 7l1.4-1.4"/>',
    moon: '<path d="M19 14.5A7.5 7.5 0 0 1 9.5 5a7.5 7.5 0 1 0 9.5 9.5z"/>',
    part: '<path d="M8 4v1.5M3.5 8H5M4.8 4.8l1 1M12.2 4.8l-1 1"/><path d="M5.5 11.5a3.5 3.5 0 0 1 6.3-2.6"/><path d="M8 19h9a3.5 3.5 0 0 0 .4-7 5 5 0 0 0-9.6 1.2A3 3 0 0 0 8 19z"/>',
    cloud: '<path d="M7 18h10a4 4 0 0 0 .5-8 6 6 0 0 0-11.4 1.6A3.3 3.3 0 0 0 7 18z"/>',
    fog: '<path d="M4 9h16M6 13h12M4 17h16"/>',
    rain: CL + '<path d="M8 17l-1 3M12 17l-1 3M16 17l-1 3"/>',
    snow: CL + '<path d="M8 18h.01M12 20h.01M16 18h.01M10 21h.01M14 21h.01"/>',
    storm: CL + '<path d="M12.5 14l-2 4h3l-2 4"/>'
  };
  function icOf(c, day) { return c === 0 ? (day === false ? "moon" : "sun") : c <= 2 ? "part" : c === 3 ? "cloud" : c === 45 || c === 48 ? "fog" : c >= 95 ? "storm" : (c >= 71 && c <= 77) || c === 85 || c === 86 ? "snow" : "rain"; }
  function wxName(c) { return c === 0 ? "맑음" : c <= 2 ? "구름 조금" : c === 3 ? "흐림" : c === 45 || c === 48 ? "안개" : c >= 95 ? "뇌우" : (c >= 71 && c <= 77) || c === 85 || c === 86 ? "눈" : "비"; }
  function paintWeather() {
    var el = $("wx"), r = region();
    if (!WX || !r || !WX.current || !WX.daily) { el.hidden = true; fit(); return; }
    var now = new Date(), ymd = now.getFullYear() + "-" + pad(now.getMonth() + 1) + "-" + pad(now.getDate()), i = WX.daily.time.indexOf(ymd);
    var c = WX.current.weather_code, t = Math.round(WX.current.temperature_2m);
    $("wxIc").innerHTML = '<svg viewBox="0 0 24 24">' + ICON[icOf(c, WX.current.is_day === 1)] + "</svg>";
    $("wxT").textContent = t + "°";
    $("wxD").textContent = wxName(c) + (i >= 0 ? "  ·  " + Math.round(WX.daily.temperature_2m_max[i]) + "° / " + Math.round(WX.daily.temperature_2m_min[i]) + "°" : "") + "  ·  " + r.name;
    el.setAttribute("aria-label", r.name + " 지금 " + wxName(c) + " " + t + "도");
    el.hidden = false; fit();
  }
  window.aodWeather = function (json) { try { WX = json ? (typeof json === "string" ? JSON.parse(json) : json) : null; } catch (e) { WX = null; } paintWeather(); };
  function loadWeather() {
    if (N) { window.aodWeather(N.weather()); return; }
    var t = [], mx = [], mn = [], wc = [], d0 = new Date();
    for (var i = 0; i < 7; i++) { var d = new Date(d0.getFullYear(), d0.getMonth(), d0.getDate() + i); t.push(d.getFullYear() + "-" + pad(d.getMonth() + 1) + "-" + pad(d.getDate())); mx.push(5 - i % 3); mn.push(-4 + i % 2); wc.push([0, 2, 3, 61, 71, 0, 1][i]); }
    if (!region()) setPref("region", JSON.stringify(PRESETS[0]));
    window.aodWeather({ current: { temperature_2m: 3.2, weather_code: 0, is_day: 1 }, daily: { time: t, temperature_2m_max: mx, temperature_2m_min: mn, weather_code: wc } });
  }
  function showRegions(list) {
    var r = region();
    $("regionList").innerHTML = list.length ? list.map(function (x, i) { return '<button type="button" data-i="' + i + '" aria-pressed="' + String(!!r && r.name === x.name) + '"></button>'; }).join("") : '<span class="dim">찾은 곳이 없어요</span>';
    Array.prototype.forEach.call($("regionList").querySelectorAll("button"), function (b) {
      var x = list[+b.dataset.i]; b.textContent = x.label || x.name;
      b.onclick = function () {
        setPref("region", JSON.stringify({ name: x.name, lat: x.lat, lon: x.lon }));
        $("regionName").textContent = x.name; showRegions(list);
        WX = null; paintWeather(); if (N) N.refreshWeather(); else loadWeather();
      };
    });
  }
  function findRegion() {
    var q = $("regionQ").value.trim(); if (!q) { showRegions(PRESETS); return; }
    $("regionList").innerHTML = '<span class="dim">찾는 중…</span>';
    if (N) N.geocode(q); else window.aodGeo("[]");
  }
  window.aodGeo = function (json) {
    var a = []; try { a = typeof json === "string" ? JSON.parse(json) : json; } catch (e) {}
    showRegions(a.map(function (g) { return { name: g.name, lat: g.lat, lon: g.lon, label: g.name + (g.area ? " · " + g.area : "") }; }));
  };
  $("regionGo").onclick = findRegion;
  $("regionQ").addEventListener("keydown", function (e) { if (e.key === "Enter") { e.preventDefault(); findRegion(); } });

  /* ---------- 배경화면 (픽셀 레트로 화면) ---------- */
  var sceneIdle = 0;
  function aodView() { return pref("aodView", pref("wall", "none") !== "none" ? "wall" : "calendar"); }
  function sceneOn() {
    var w = pref("wall", "none");
    if (w === "none" || !window.Wall || !$("sheet").hidden) return;
    if (MODE === "dream" && aodView() !== "wall") return;            // AOD 화면을 시계 · 캘린더로 골랐으면 배경화면 안 씀
    document.documentElement.classList.add("scene");
    Wall.show(w, document.documentElement.classList.contains("dark"));
  }
  function sceneOff() { document.documentElement.classList.remove("scene"); if (window.Wall) Wall.hide(); armScene(); }
  function armScene() {
    clearTimeout(sceneIdle);
    if (pref("wall", "none") !== "none" && !(MODE === "dream" && aodView() !== "wall")) sceneIdle = setTimeout(sceneOn, 60000);   // 1분 안 만지면 배경화면으로
  }
  $("wall").addEventListener("click", function (e) { e.stopPropagation(); sceneOff(); });
  document.addEventListener("pointerdown", function () { if (!document.documentElement.classList.contains("scene")) armScene(); }, true);
  $("time").addEventListener("click", function () { if (pref("wall", "none") !== "none") sceneOn(); });
  $("aodChips").onclick = function (e) { var b = e.target.closest("button"); if (!b) return; setPref("aodView", b.dataset.v); mark(this, "v", b.dataset.v); applyAodView(); };
  function applyAodView() { document.documentElement.classList.toggle("aodcal", MODE === "dream" && aodView() === "calendar"); fit(); }
  $("wallChips").onclick = function (e) {
    var b = e.target.closest("button"); if (!b) return;
    setPref("wall", b.dataset.wall); mark(this, "wall", b.dataset.wall); armScene();
  };

  /* ---------- 설정 창 ---------- */
  function openSheet() {
    sceneOff();
    applyTheme();
    mark($("wallChips"), "wall", pref("wall", "none"));
    mark($("aodChips"), "v", aodView());
    mark($("hourChips"), "v", pref("hour12", "0"));
    var c = $("calBtn");
    if (N && N.hasCal()) { c.textContent = "허용됨"; c.className = "pill ok"; } else { c.textContent = "일정 읽기 허용"; c.className = "pill lift"; }
    var r = region(); $("regionName").textContent = r ? r.name : "없음";
    showRegions(PRESETS);
    $("sheet").hidden = false;
  }
  $("settings").onclick = openSheet;
  $("sheetClose").onclick = function () { $("sheet").hidden = true; poke(); armScene(); };
  $("sheet").onclick = function (e) { if (e.target === this) { this.hidden = true; poke(); } };
  $("themeChips").onclick = function (e) {
    var b = e.target.closest("button"); if (!b) return;
    try { localStorage.setItem("aod-theme", b.dataset.theme); } catch (x) {}
    if (N) N.setTheme(b.dataset.theme);
    applyTheme();
  };
  /* 그림판 팔레트: 누르면 강조 색 */
  var PAL = ["#000000", "#7f7f7f", "#880015", "#e0301e", "#ff7f27", "#f5c400", "#22b14c", "#00a2e8", "#3f48cc", "#a349a4",
             "#ffffff", "#c3c3c3", "#b97a57", "#ffaec9", "#ffc90e", "#b5e61d", "#99d9ea", "#7092be", "#c8bfe7", "#ed1c24"];
  $("palette").innerHTML = PAL.map(function (c) { return '<button type="button" data-c="' + c + '" style="background:' + c + '" aria-label="색 ' + c + '"></button>'; }).join("");
  $("palette").onclick = function (e) { var b = e.target.closest("button"); if (!b) return; setPref("paintColor", b.dataset.c); applyTheme(); poke(); };
  $("skinChips").onclick = function (e) { var b = e.target.closest("button"); if (!b) return; setPref("skin", b.dataset.skin); applyTheme(); fit(); };
  $("hourChips").onclick = function (e) { var b = e.target.closest("button"); if (!b) return; setPref("hour12", b.dataset.v); mark(this, "v", b.dataset.v); tick(); };
  $("calBtn").onclick = function () { if (N) N.askCal(); };
  $("dreamBtn").onclick = function () { if (N) N.dreamSettings(); };
  $("previewBtn").onclick = function () {
    $("sheet").hidden = true;
    if (N) { N.preview(); return; }
    location.hash = "dream"; location.reload();          // 브라우저 미리보기: 화면 보호기 모드로 다시 열기
  };

  /* ---------- 시계 ---------- */
  function tick() {
    var d = new Date(), h = d.getHours(), h12 = pref("hour12", "0") === "1", bat = -1, ch = false;
    try { var b = N ? JSON.parse(N.battery()) : { p: 82, c: MODE === "dream" }; bat = b.p; ch = b.c; } catch (e) {}
    $("timeTx").textContent = pad(h12 ? (h % 12 || 12) : h) + ":" + pad(d.getMinutes());
    $("sub").textContent = (h12 ? (h < 12 ? "오전  " : "오후  ") : "") + (d.getMonth() + 1) + "월 " + d.getDate() + "일 " + NAMES[d.getDay()] + "요일" +
      (bat >= 0 ? "　·　" + (ch ? "충전 중 " : "") + bat + "%" : "");
    if (stamp !== key(d)) { var wasToday = key(selected) === stamp; stamp = key(d); cache = {}; if (wasToday) selected = sod(d); render(); }
    applyTheme();
    if (N && d.getMinutes() % 30 === 0) N.refreshWeather();
    paintWeather();
    fit();
  }
  var idle = 0;
  function poke() {
    clearTimeout(idle);
    if (MODE !== "dream") return;
    idle = setTimeout(function () { if (key(selected) !== stamp) choose(new Date()); }, 60000);   // 1분 안 만지면 오늘로
  }

  // 자바가 부름: 캘린더 허용 · 일정 바뀜 · 다시 보임
  window.aodRefresh = function () { cache = {}; loadWeather(); render(); tick(); if (!$("sheet").hidden) openSheet(); };
  window.back = function () { if (!$("sheet").hidden) { $("sheet").hidden = true; armScene(); return true; } return false; };

  /* ---------- 시작 ---------- */
  applyTheme();
  applyAodView();
  loadWeather();
  evIdx = firstUpcoming();
  render();
  tick();
  (function minute() { setTimeout(function () { tick(); minute(); }, 60100 - Date.now() % 60000); })();
  addEventListener("resize", fit);
  if (N && MODE === "app" && !N.hasCal() && pref("seen", "") !== "1") { setPref("seen", "1"); openSheet(); }
  else sceneOn();
  console.log("AOD READY " + MODE);
})();
