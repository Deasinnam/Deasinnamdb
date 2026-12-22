'use strict';
const $ = id => document.getElementById(id);
// 숫자를 짧게: 1,250만 · 1.2억
const short = n => n >= 1e8 ? +(n / 1e8).toFixed(1) + '억' : n >= 1e4 ? Math.round(n / 1e4).toLocaleString('ko-KR') + '만' : String(n);
const SELFTEST = location.search.includes('selftest');
const CATS = ['카드·입출금', '택배', '일반', '광고', '인증번호'];
const PERIODS = [['today', '오늘'], ['week', '7일'], ['month', '이번 달'], ['last', '지난달'], ['year', '올해'], ['all', '전체'], ['custom', '직접 고르기']];
const PAGE = 50;

let st = { period: 'month', off: ['광고', '인증번호'], sent: false, tab: 'msg' };
try { Object.assign(st, JSON.parse(localStorage.getItem('st') || '{}')); } catch (e) { /* 처음 상태로 */ }
if (st.period === 'custom') st.period = 'month';
let bankRows = [], account = '', unit = '', dayLimit = 30;
let allowed = false, limit = PAGE, busy = false, loadedOnce = false, total = 0;

const keep = () => localStorage.setItem('st', JSON.stringify(st));
const won = n => n.toLocaleString('ko-KR') + '원';
const day = (y, m, d) => new Date(y, m, d).getTime();

function range() {
  const n = new Date(), y = n.getFullYear(), m = n.getMonth(), d = n.getDate(), end = day(y, m, d + 1);
  switch (st.period) {
    case 'today': return [day(y, m, d), end];
    case 'week': return [day(y, m, d - 6), end];
    case 'last': return [day(y, m - 1, 1), day(y, m, 1)];
    case 'year': return [day(y, 0, 1), end];
    case 'all': return [0, end];
    case 'custom': {
      const p = v => v.split('-').map(Number), a = $('from').value, b = $('to').value;
      if (!a || !b) return null;
      let [f, t] = a <= b ? [p(a), p(b)] : [p(b), p(a)];
      return [day(f[0], f[1] - 1, f[2]), day(t[0], t[1] - 1, t[2] + 1)];
    }
    default: return [day(y, m, 1), end];
  }
}

function el(tag, cls, text) {
  const e = document.createElement(tag);
  if (cls) e.className = cls;
  if (text != null) e.textContent = text;
  return e;
}

// 오래된 WebView(안드로이드 8)에는 replaceChildren 이 없음
function fill(e, ...kids) { e.textContent = ''; e.append(...kids); }

function periods() {
  fill($('periods'), ...PERIODS.map(([id, name]) => {
    const b = el('button', 'chip', name);
    b.setAttribute('aria-pressed', st.period === id);
    b.onclick = () => {
      st.period = id; keep(); periods();
      if (id === 'custom' && !$('from').value) {
        const iso = t => { const d = new Date(t); return [d.getFullYear(), String(d.getMonth() + 1).padStart(2, '0'), String(d.getDate()).padStart(2, '0')].join('-'); };
        const n = new Date();
        $('from').value = iso(day(n.getFullYear(), n.getMonth() - 1, n.getDate())); $('to').value = iso(n);
      }
      load();
    };
    return b;
  }));
  $('custom').hidden = st.period !== 'custom';
}

function cats(counts) {
  fill($('cats'), ...CATS.map(c => {
    const on = !st.off.includes(c), b = el('button', 'chip', c + ' ' + (counts[c] || 0).toLocaleString('ko-KR'));
    b.setAttribute('aria-pressed', on);
    b.onclick = () => { st.off = on ? st.off.concat(c) : st.off.filter(x => x !== c); keep(); limit = PAGE; filter(); };
    return b;
  }));
}

function saveButton(text, ok) { $('save').textContent = text; $('save').disabled = !ok; }

function load() {
  if (!allowed) return;
  const r = range();
  if (!r) return;
  busy = true; limit = PAGE; dayLimit = 30; unit = '';
  saveButton('문자를 읽는 중', false);
  App.load(String(r[0]), String(r[1]));
}

function filter() {
  if (busy) return;
  if (st.tab === 'bank') App.bank($('word').value, account);
  else App.filter(JSON.stringify({ off: st.off, sent: st.sent, word: $('word').value }), limit);
}

function tab(name) {
  st.tab = name; keep();
  const bank = name === 'bank';
  $('tabMsg').setAttribute('aria-selected', !bank); $('tabBank').setAttribute('aria-selected', bank);
  $('bank').hidden = !bank;
  $('cats').hidden = $('sent').parentNode.hidden = bank;
  $('list').hidden = $('sums').hidden = $('more').hidden = $('empty').hidden = true;
  limit = PAGE; dayLimit = 30;
  if (loadedOnce) filter();
}
$('tabMsg').onclick = () => tab('msg');
$('tabBank').onclick = () => tab('bank');

window.onPermission = p => {
  if (p.sms === allowed && allowed) return;
  allowed = p.sms;
  $('perm').hidden = allowed; $('app').hidden = $('bar').hidden = !allowed;
  if (p.refused) $('blocked').hidden = false;
  $('stepMore').hidden = p.sdk < 33;
  if (allowed) load();
};
window.onProgress = p => { if (busy) saveButton('긴 문자 읽는 중 ' + p.done.toLocaleString('ko-KR') + ' / ' + p.total.toLocaleString('ko-KR'), false); };
window.onLoaded = () => { busy = false; loadedOnce = true; filter(); };
window.onLoadFailed = p => { busy = false; saveButton('문자를 읽지 못했어요', false); fill($('list')); $('empty').hidden = false; $('empty').textContent = '문자를 읽지 못했습니다. 앱을 닫았다가 다시 열어 주세요. (' + p.why + ')'; };

window.onList = p => {
  if (busy || st.tab === 'bank') return;
  total = p.total;
  cats(p.counts);
  const s = [['카드 사용', p.card], ['입금', p.in], ['출금', p.out]].filter(x => x[1]);
  $('sums').hidden = !s.length;
  fill($('sums'), ...s.map(([k, v]) => { const e = el('span', '', k + ' '); e.append(el('b', '', won(v))); return e; }));
  const now = new Date().getFullYear();
  fill($('list'), ...p.list.map(m => {
    const d = new Date(m.t), b = el('button', 'msg'), top = el('span', 'top');
    b.setAttribute('aria-expanded', 'false');
    top.append(el('span', 'who', (m.sent ? '나 → ' : '') + (m.who || '번호 없음')),
      el('span', 'when', (d.getFullYear() === now ? '' : d.getFullYear() + '. ') + (d.getMonth() + 1) + '. ' + d.getDate() + '. ' + d.toLocaleTimeString('ko-KR', { hour: '2-digit', minute: '2-digit', hour12: false })));
    b.append(top);
    if (m.type) b.append(el('span', 'kind', [m.type, m.amount != null ? won(m.amount) : m.foreign, m.place].filter(Boolean).join(' · ')));
    b.append(el('span', 'body', m.body));
    b.onclick = () => b.setAttribute('aria-expanded', b.getAttribute('aria-expanded') !== 'true');
    return b;
  }));
  $('list').hidden = !p.list.length;
  $('more').hidden = p.list.length >= p.total;
  $('empty').hidden = p.total > 0;
  $('empty').textContent = Object.keys(p.counts).length ? '고른 종류에 맞는 문자가 없어요. 위에서 종류를 켜 보세요.' : '이 기간에는 문자가 없어요. 기간을 넓혀 보세요.';
  saveButton(p.total ? '엑셀로 저장 (' + p.total.toLocaleString('ko-KR') + '건)' : '저장할 문자가 없어요', p.total > 0);
  if (SELFTEST) selftest(p);
};

// ---- 입출금 · 그래프 ----
window.onBank = p => {
  if (busy || st.tab !== 'bank') return;
  bankRows = p.rows; total = p.rows.length;
  if (account && !p.accounts.includes(account)) { account = ''; filter(); return; }
  const sel = $('account');
  sel.hidden = p.accounts.length < 2;
  fill(sel, ...[''].concat(p.accounts).map(a => { const o = el('option', '', a || '모든 계좌'); o.value = a; return o; }));
  sel.value = account;
  let i = 0, o = 0;
  bankRows.forEach(r => { if (r.in) i += r.amount; else o += r.amount; });
  const tile = (id, n) => { $(id).textContent = won(n); };
  tile('sumOut', o); tile('sumIn', i); tile('sumDiff', i - o);
  $('empty').hidden = total > 0;
  $('empty').textContent = $('word').value ? '찾는 말이 들어간 입금 · 출금 문자가 없어요.' : '이 기간에는 입금 · 출금 문자가 없어요. 기간을 넓혀 보세요.';
  document.querySelector('.tiles').hidden = $('chartCard').hidden = !total;
  if (!unit) unit = new Set(bankRows.map(r => dayKey(r.t))).size > 62 ? 'month' : 'day';
  draw(); book();
  saveButton(total ? '입출금만 엑셀로 저장 (' + total.toLocaleString('ko-KR') + '건)' : '저장할 내역이 없어요', total > 0);
  if (SELFTEST) selftest({ total });
};
const two = n => String(n).padStart(2, '0');
const dayKey = t => { const d = new Date(t); return d.getFullYear() + '-' + two(d.getMonth() + 1) + '-' + two(d.getDate()); };
const WEEK = '일월화수목금토';
function dayName(k) { const a = k.split('-').map(Number); return a[1] + '월 ' + a[2] + '일 (' + WEEK[new Date(a[0], a[1] - 1, a[2]).getDay()] + ')'; }

function group(byMonth) {
  const m = new Map();
  bankRows.forEach(r => {
    const k = byMonth ? dayKey(r.t).slice(0, 7) : dayKey(r.t);
    if (!m.has(k)) m.set(k, { k, in: 0, out: 0, rows: [] });
    const g = m.get(k); g[r.in ? 'in' : 'out'] += r.amount; g.rows.push(r);
  });
  return Array.from(m.values());
}

function svg(tag, at, text) {
  const e = document.createElementNS('http://www.w3.org/2000/svg', tag);
  Object.keys(at).forEach(k => e.setAttribute(k, at[k]));
  if (text != null) e.textContent = text;
  return e;
}

// 눈금은 1 · 2 · 5 단위로 서너 줄
function steps(max) {
  const raw = max / 3, p = Math.pow(10, Math.floor(Math.log10(raw))), s = [1, 2, 5, 10].find(x => x * p >= raw) * p, r = [];
  for (let v = 0; v < max + s; v += s) { r.push(v); if (v >= max) break; }
  return r;
}

function draw() {
  const month = unit === 'month', g = group(month).reverse();
  $('byDay').setAttribute('aria-pressed', !month); $('byMonth').setAttribute('aria-pressed', month);
  if (!g.length) { fill($('chart')); fill($('axis')); return; }
  const H = 190, top = 10, base = H - 24, ticks = steps(Math.max(...g.map(x => Math.max(x.in, x.out)))), max = ticks[ticks.length - 1];
  const y = v => base - v / max * (base - top), room = Math.max(200, $('scroll').clientWidth);
  const slot = Math.max(month ? 52 : 26, Math.min(96, room / g.length)), W = Math.max(room, slot * g.length), bar = Math.min(20, (slot - 8) / 2);
  const root = svg('svg', { width: W, height: H, role: 'img', 'aria-label': (month ? '월별' : '일별') + ' 출금과 입금 막대그래프. 같은 숫자가 아래 목록에 있습니다.' });
  const ax = svg('svg', { width: 46, height: H, 'aria-hidden': 'true' });
  const lines = svg('g', {});
  ticks.forEach(v => {
    lines.append(svg('line', { x1: 0, x2: W, y1: y(v), y2: y(v), stroke: v ? '#e3e7f0' : '#b8c0d4' }));
    ax.append(svg('text', { x: 40, y: y(v) + 4, 'text-anchor': 'end' }, short(v)));
  });
  const every = Math.ceil(34 / slot), left = (W - slot * g.length) / 2, hits = [];
  const pick = i => {
    hits.forEach((h, k) => h.setAttribute('class', k === i ? 'hit on' : 'hit'));
    const x = g[i], name = month ? x.k.slice(0, 4) + '년 ' + Number(x.k.slice(5)) + '월' : dayName(x.k);
    fill($('tip'), el('b', '', name), el('br'), '출금 ' + won(x.out) + ' · 입금 ' + won(x.in));
  };
  const bars = svg('g', {}), front = svg('g', {});
  g.forEach((x, i) => {
    const cx = left + slot * i + slot / 2;
    const h = svg('rect', { x: cx - slot / 2, y: 0, width: slot, height: H, class: 'hit' });
    hits.push(h); bars.append(h);
    [['out', cx - bar - 1], ['in', cx + 1]].forEach(([k, px]) => {
      if (!x[k]) return;
      const t = Math.min(y(x[k]), base - 2), r = Math.min(4, bar / 2, base - t);
      front.append(svg('path', { class: k, d: `M${px} ${base}V${t + r}Q${px} ${t} ${px + r} ${t}H${px + bar - r}Q${px + bar} ${t} ${px + bar} ${t + r}V${base}Z` }));
    });
    if ((g.length - 1 - i) % every === 0) front.append(svg('text', { x: cx, y: H - 7, 'text-anchor': 'middle' }, month ? (Number(x.k.slice(5)) === 1 || i === 0 ? x.k.slice(2, 4) + '.' : '') + Number(x.k.slice(5)) + '월' : Number(x.k.slice(5, 7)) + '/' + Number(x.k.slice(8))));
  });
  root.append(bars, lines, front);
  root.onclick = root.onmousemove = e => { const i = Math.floor((e.clientX - root.getBoundingClientRect().left - left) / slot); if (i >= 0 && i < g.length) pick(i); };
  fill($('chart'), root); fill($('axis'), ax);
  pick(g.length - 1);
  $('scroll').scrollLeft = W;
}
$('byDay').onclick = () => { unit = 'day'; draw(); };
$('byMonth').onclick = () => { unit = 'month'; draw(); };
$('account').onchange = () => { account = $('account').value; dayLimit = 30; filter(); };
let turned;
window.addEventListener('resize', () => { clearTimeout(turned); turned = setTimeout(() => { if (st.tab === 'bank' && bankRows.length) draw(); }, 150); });

function book() {
  const days = group(false), year = new Date().getFullYear();
  fill($('book'), ...days.slice(0, dayLimit).map(d => {
    const box = el('div', 'day'), h = el('h3', '', (Number(d.k.slice(0, 4)) === year ? '' : d.k.slice(0, 4) + '년 ') + dayName(d.k));
    h.append(el('span', '', [d.out ? '출금 ' + won(d.out) : '', d.in ? '입금 ' + won(d.in) : ''].filter(Boolean).join(' · ')));
    box.append(h, ...d.rows.map(r => {
      const row = el('div', 'row'), a = el('div', '', r.place || '내역 없음'), b = el('div', '', (r.in ? '입금 ' : '출금 ') + won(r.amount)), t = new Date(r.t);
      a.append(el('small', '', two(t.getHours()) + ':' + two(t.getMinutes()) + '  ' + r.account));
      if (r.balance != null) b.append(el('small', '', '잔액 ' + won(r.balance)));
      row.append(a, b); return row;
    }));
    return box;
  }));
  $('more').hidden = days.length <= dayLimit;
}

function saving(on) { saveButton(on ? '엑셀 만드는 중' : (st.tab === 'bank' ? '입출금만 ' : '') + '엑셀로 저장 (' + total.toLocaleString('ko-KR') + '건)', !on); }
window.onSaved = p => {
  saving(false);
  $('doneTitle').textContent = p.count.toLocaleString('ko-KR') + '건을 엑셀로 저장했어요';
  $('doneWhere').textContent = p.where; $('doneNote').hidden = true;
  $('shade').hidden = false; $('open').focus();
  if (SELFTEST && step === 2) setTimeout(() => { $('shade').hidden = true; tab('bank'); }, 5000);
};
window.onSaveCancelled = () => saving(false);
window.onSaveFailed = p => { saveButton('저장하지 못했어요. 다시 누르기', true); console.error('저장 실패 ' + p.why); };
window.onNoViewer = () => { $('doneNote').hidden = false; $('doneNote').textContent = '엑셀 파일을 여는 앱이 없어요. Microsoft Excel, 구글 스프레드시트, 한셀 중 하나를 설치하거나, 보내기로 PC에 보내세요.'; };
// 뒤로 가기 대신 바깥을 눌러도 닫힘
$('shade').onclick = e => { if (e.target === $('shade')) $('shade').hidden = true; };
$('close').onclick = () => { $('shade').hidden = true; };
$('open').onclick = () => App.open();
$('share').onclick = () => App.share();
$('ask').onclick = () => App.ask();
$('settings').onclick = () => App.settings();
$('save').onclick = () => { saving(true); App.save(st.tab === 'bank'); };
$('more').onclick = () => { if (st.tab === 'bank') { dayLimit += 60; book(); } else { limit += PAGE * 2; filter(); } };
$('sent').checked = st.sent;
$('sent').onchange = () => { st.sent = $('sent').checked; keep(); limit = PAGE; filter(); };
$('from').onchange = $('to').onchange = load;
let wait;
$('word').oninput = () => { clearTimeout(wait); wait = setTimeout(() => { limit = PAGE; dayLimit = 30; filter(); }, 200); };

// 시험용 빌드에서만: 전체 기간 · 모든 종류를 저장하고, 입출금 화면으로 가서 그것도 저장
let step = 0;
function selftest(p) {
  if (step === 0) { step = 1; st.off = []; st.sent = true; filter(); }
  else if (step === 1) { step = 2; console.log('LIST ' + p.total); $('save').click(); }
  else if (step === 2 && st.tab === 'bank') { step = 3; console.log('BANK ' + p.total + ' BARS ' + document.querySelectorAll('#chart path').length); setTimeout(() => $('save').click(), 6000); }
}
if (SELFTEST) { st.period = 'all'; st.tab = 'msg'; }

periods(); cats({}); tab(st.tab);
// 화면을 켜 둔 채 새 문자가 왔을 수 있으니, 돌아오면 다시 읽음
document.addEventListener('visibilitychange', () => { if (!document.hidden && loadedOnce && !busy && $('shade').hidden) load(); });
if (window.App) App.check();
