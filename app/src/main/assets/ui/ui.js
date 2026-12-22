'use strict';
const $ = id => document.getElementById(id);
const SELFTEST = location.search.includes('selftest');
const CATS = ['카드·입출금', '택배', '일반', '광고', '인증번호'];
const PERIODS = [['today', '오늘'], ['week', '7일'], ['month', '이번 달'], ['last', '지난달'], ['year', '올해'], ['all', '전체'], ['custom', '직접 고르기']];
const PAGE = 50;

let st = { period: 'month', off: ['광고', '인증번호'], sent: false };
try { Object.assign(st, JSON.parse(localStorage.getItem('st') || '{}')); } catch (e) { /* 처음 상태로 */ }
if (st.period === 'custom') st.period = 'month';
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
  busy = true; limit = PAGE;
  saveButton('문자를 읽는 중', false);
  App.load(String(r[0]), String(r[1]));
}

function filter() { if (!busy) App.filter(JSON.stringify({ off: st.off, sent: st.sent, word: $('word').value }), limit); }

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
  if (busy) return;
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

function saving(on) { saveButton(on ? '엑셀 만드는 중' : '엑셀로 저장 (' + total.toLocaleString('ko-KR') + '건)', !on); }
window.onSaved = p => {
  saving(false);
  $('doneTitle').textContent = p.count.toLocaleString('ko-KR') + '건을 엑셀로 저장했어요';
  $('doneWhere').textContent = p.where; $('doneNote').hidden = true;
  $('shade').hidden = false; $('open').focus();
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
$('save').onclick = () => { saving(true); App.save(); };
$('more').onclick = () => { limit += PAGE * 2; filter(); };
$('sent').checked = st.sent;
$('sent').onchange = () => { st.sent = $('sent').checked; keep(); limit = PAGE; filter(); };
$('from').onchange = $('to').onchange = load;
let wait;
$('word').oninput = () => { clearTimeout(wait); wait = setTimeout(() => { limit = PAGE; filter(); }, 200); };

// 시험용 빌드에서만: 전체 기간 · 모든 종류를 골라 저장까지 자동으로
let step = 0;
function selftest(p) { if (step++ === 0) { st.off = []; st.sent = true; filter(); } else if (step === 2) { console.log('LIST ' + p.total); $('save').click(); } }
if (SELFTEST) st.period = 'all';

periods(); cats({});
// 화면을 켜 둔 채 새 문자가 왔을 수 있으니, 돌아오면 다시 읽음
document.addEventListener('visibilitychange', () => { if (!document.hidden && loadedOnce && !busy && $('shade').hidden) load(); });
if (window.App) App.check();
