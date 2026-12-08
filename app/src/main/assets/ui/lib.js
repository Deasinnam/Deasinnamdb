/* 덜누름 펜 — 노트 목록 */
(function () {
  "use strict";
  const $ = (id) => document.getElementById(id);
  const A = window.Android || {
    list: () => JSON.stringify([{ id: "a", title: "물리 필기", kind: "note", pages: 4, modified: Date.now(), thumb: "" }, { id: "b", title: "회의 자료", kind: "pdf", pages: 12, modified: Date.now() - 864e5, thumb: "" }]),
    create: () => "x", open() {}, importPdf() {}, rename: () => true, remove: () => true, exportPdf() {}, version: () => "미리보기", log() {}
  };
  const parse = (s, d) => { try { return JSON.parse(s); } catch (e) { return d; } };
  let notes = [];
  let menuId = null;

  let tt = 0;
  window.toast = (m) => { const t = $("toast"); t.textContent = m; t.classList.add("on"); clearTimeout(tt); tt = setTimeout(() => t.classList.remove("on"), 2600); };

  function when(ms) {
    const d = new Date(ms), now = new Date();
    if (d.toDateString() === now.toDateString()) return `오늘 ${d.getHours()}:${String(d.getMinutes()).padStart(2, "0")}`;
    return `${d.getFullYear()}. ${d.getMonth() + 1}. ${d.getDate()}.`;
  }

  function render() {
    const q = $("q").value.trim().toLowerCase();
    const grid = $("grid");
    grid.textContent = "";
    const shown = notes.filter((n) => !q || n.title.toLowerCase().includes(q));
    for (const n of shown) {
      const card = document.createElement("div");
      card.className = "note";
      card.setAttribute("role", "button");
      card.tabIndex = 0;
      card.dataset.id = n.id;
      const th = document.createElement("span");
      th.className = "thumb" + (n.thumb ? "" : " empty");
      if (n.thumb) th.style.backgroundImage = `url("${n.thumb}")`;
      const t = document.createElement("span"); t.className = "t"; t.textContent = n.title;
      const d = document.createElement("span"); d.className = "d"; d.textContent = `${when(n.modified)} · ${n.pages}쪽`;
      card.append(th, t, d);
      if (n.kind === "pdf") { const b = document.createElement("span"); b.className = "badge"; b.textContent = "PDF"; card.append(b); }
      const dots = document.createElement("button");
      dots.className = "dots"; dots.textContent = "⋯"; dots.setAttribute("aria-label", `${n.title} 메뉴`);
      dots.onclick = (e) => { e.stopPropagation(); openMenu(n); };
      card.append(dots);
      card.onclick = () => A.open(n.id);
      card.onkeydown = (e) => { if (e.key === "Enter") A.open(n.id); };
      grid.append(card);
    }
    $("empty").hidden = notes.length > 0;
  }

  window.refresh = () => { notes = parse(A.list(), []); render(); return notes.length; };

  function openMenu(n) {
    menuId = n.id;
    $("menuTitle").textContent = n.title;
    $("menuDlg").showModal();
  }
  $("mClose").onclick = () => $("menuDlg").close();
  $("mRename").onclick = () => {
    const n = notes.find((x) => x.id === menuId);
    const t = prompt("새 이름", n ? n.title : "");
    if (t && A.rename(menuId, t)) refresh();
    $("menuDlg").close();
  };
  $("mExport").onclick = () => { A.exportPdf(menuId); $("menuDlg").close(); };
  $("mDelete").onclick = () => {
    const n = notes.find((x) => x.id === menuId);
    if (confirm(`"${n ? n.title : ""}" 노트를 지울까요? 되돌릴 수 없어요.`)) { A.remove(menuId); refresh(); }
    $("menuDlg").close();
  };

  // 새 노트
  let paper = "lined", color = "white";
  function pick(groupId, attr, set) {
    $(groupId).querySelectorAll("button").forEach((b) => b.onclick = () => {
      $(groupId).querySelectorAll("button").forEach((x) => x.classList.toggle("on", x === b));
      set(b.dataset[attr]);
    });
  }
  pick("papers", "paper", (v) => { paper = v; });
  pick("colors", "color", (v) => { color = v; });
  $("newBtn").onclick = () => { $("newTitle").value = ""; $("newDlg").showModal(); setTimeout(() => $("newTitle").focus(), 50); };
  $("newCancel").onclick = () => $("newDlg").close();
  $("newForm").onsubmit = (e) => {
    e.preventDefault();
    const id = A.create($("newTitle").value || "새 노트", paper, color);
    $("newDlg").close();
    if (!id) toast("노트를 만들지 못했어요");
    refresh();
  };
  $("pdfBtn").onclick = () => A.importPdf();
  $("q").oninput = render;
  try { $("ver").textContent = "v" + A.version(); } catch (e) {}
  refresh();
})();
