const {run, assert} = require('./lib/harness.cjs');

// 2.02 대신남 AMP(2.03 라디오 되살림): 라디오 · 외부 음악(음악 앱 7개) · 빠른 설정 · 전축/차량 오디오 스킨 · 차량 화면 배치
run('AMP: radio, external music apps, quick settings, new skins, car layout', async ({context, origin, errors}) => {
  const p = await context.newPage();
  p.on('pageerror', e => errors.push('amp: ' + e.message));
  await p.addInitScript(() => { window.__build = 'amp'; window.__opened = [];
    window.AndroidBridge = {buildKind: () => 'amp', extStatus: () => JSON.stringify({notif: false, notifSupported: true, mic: true}), extInfo: () => '{}', openApp: k => window.__opened.push(k), setExternalMode: () => {}, openNotificationAccess: () => { window.__notif = 1; }};
    if (!sessionStorage.getItem('al')) { sessionStorage.setItem('al', '1'); localStorage.clear(); localStorage.setItem('dna_lastSrc', JSON.stringify('radio')); } });
  await p.setViewportSize({width: 412, height: 915});
  await p.goto(origin); await p.waitForTimeout(900);
  // 2.03 라디오 다시 있음(택시 미터기 바꾸기 단추는 없음)
  const vis = s => p.evaluate(s => { const e = document.querySelector(s); return !!e && !e.hidden && getComputedStyle(e).display !== 'none'; }, s);
  for (const s of ['#radioBtn', '#wRadio']) assert.equal(await vis(s), true, s + ' shown in AMP');
  assert.equal(await vis('.rd-taxi'), false, 'no taxi switch in AMP');
  // 외부 음악: 위 [내 음악 | 외부 음악], 앱 7개 바로가기, ⏏ 고르기도 7개
  assert.equal(await vis('#srcSeg'), true);
  assert.equal(await p.locator('#srcSeg [data-src="ext"]').textContent(), '외부 음악');
  await p.click('#srcSeg [data-src="ext"]'); await p.waitForTimeout(400);
  assert.equal(await vis('#wExt'), true, 'external music window');
  assert.deepEqual(await p.evaluate(() => [...document.querySelectorAll('#wExt .amp-app b')].map(b => b.textContent)), ['멜론', '지니', 'FLO', '벅스', 'VIBE', 'YouTube Music', 'Spotify']);
  await p.click('#wExt [data-xstart="com.ktmusic.geniemusic"]');
  assert.deepEqual(await p.evaluate(() => window.__opened), ['com.ktmusic.geniemusic'], 'opens the music app');
  assert.equal(await p.evaluate(() => document.querySelectorAll('#xinPick [data-xin]').length), 7);
  // 빠른 설정: 맨 위, 나머지는 '자세한 설정'으로 접힘
  await p.click('#setBtn'); await p.waitForTimeout(200);
  assert.equal(await vis('#secQuick'), true, 'quick settings');
  assert.equal(await p.evaluate(() => document.getElementById('setMore').open), false, 'details folded');
  assert.equal(await p.evaluate(() => !!document.querySelector('#setMore #secLook') && !!document.querySelector('#setMore #secExtSnd')), true, 'other sections moved into details');
  assert.deepEqual(await p.evaluate(() => [...document.querySelectorAll('#aqSkin .pill')].map(b => b.dataset.v)), ['blue', 'amber', 'base', 'neon', 'ice', 'red', 'wood', 'phono', 'caraudio', 'silver', 'pixel', 'lcdgray', 'chrome', 'classicdark']);
  await p.click('#aqSkin [data-v="phono"]'); await p.waitForTimeout(200);
  assert.equal(await p.evaluate(() => document.documentElement.dataset.skin), 'phono', '전축 skin');
  await p.click('#aqSkin [data-v="caraudio"]'); await p.waitForTimeout(200);
  assert.equal(await p.evaluate(() => document.documentElement.dataset.skin), 'caraudio', '차량 오디오 skin');
  assert.equal(await p.evaluate(() => getComputedStyle(document.documentElement).getPropertyValue('--lcd-text').trim()), '#ff3a1f');
  await p.click('#aqExtBtn'); assert.equal(await p.evaluate(() => window.__notif), 1, 'connect button opens notification access');
  await p.click('#setClose');
  // 차량 화면 배치: 가로로 넓은 화면이면 자동으로 플레이어 | NOW PLAYING (| EQ)이 화면 높이 안에
  const car = async (w, h) => { await p.setViewportSize({width: w, height: h}); await p.waitForTimeout(500);
    return p.evaluate(() => { const r = id => document.getElementById(id).getBoundingClientRect(), m = r('wMain'), v = r('wVis'), e = r('wEq');
      return {car: document.documentElement.getAttribute('data-ampcar') || '', side: Math.abs(m.top - v.top) < 2 && v.left > m.right - 2, eqSide: Math.abs(e.top - m.top) < 2, fit: m.bottom <= innerHeight + 1 && v.bottom <= innerHeight + 1}; }); };
  await p.click('#srcSeg [data-src="local"]');
  let c = await car(1280, 720); assert.deepEqual([c.car, c.side, c.fit], ['2', true, true], '1280×720: ' + JSON.stringify(c));
  c = await car(1920, 720); assert.deepEqual([c.car, c.side, c.eqSide, c.fit], ['3', true, true, true], '1920×720: ' + JSON.stringify(c));
  c = await car(1024, 600); assert.deepEqual([c.car, c.fit], ['2', true], '1024×600: ' + JSON.stringify(c));
  c = await car(412, 915); assert.equal(c.car, '', 'phone portrait: normal layout');
  // 화면 배치를 직접 '1열'로 고르면 차량 배치 끔, '차량 화면'이면 세로 화면에서도 켬
  await p.setViewportSize({width: 1280, height: 720}); await p.waitForTimeout(300);
  await p.selectOption('#layout', '1'); await p.waitForTimeout(300);
  assert.equal(await p.evaluate(() => document.documentElement.getAttribute('data-ampcar')), null);
  await p.selectOption('#layout', 'car'); await p.waitForTimeout(300);
  assert.equal(await p.evaluate(() => document.documentElement.getAttribute('data-ampcar')), '2');
  await p.close();
  // 대신남 원은 그대로(빠른 설정 없음, 라디오 있음)
  const q = await context.newPage();
  q.on('pageerror', e => errors.push('one: ' + e.message));
  await q.addInitScript(() => { window.__build = 'one'; window.AndroidBridge = {buildKind: () => 'one'}; });
  await q.setViewportSize({width: 900, height: 1000}); await q.goto(origin); await q.waitForTimeout(700);
  assert.equal(await q.evaluate(() => !!document.getElementById('secQuick') || document.documentElement.hasAttribute('data-ampcar')), false, 'One app unchanged');
  await q.close();
});

// 2.04 사이트 배포용 AMP(ampdist = noradio): 라디오 없음, 택시 미터기도 없음, 나머지(외부 음악·스킨)는 그대로
run('AMP site build: no radio and no taxi meter', async ({context, origin, errors}) => {
  const p = await context.newPage();
  p.on('pageerror', e => errors.push('ampdist: ' + e.message));
  await p.addInitScript(() => { window.__build = 'amp'; window.__dist = 'noradio';
    window.AndroidBridge = {buildKind: () => 'amp', distFlags: () => 'noradio', extStatus: () => JSON.stringify({notif: true, notifSupported: true, mic: true}), extInfo: () => '{}', openApp: () => {}, setExternalMode: () => {}};
    if (!sessionStorage.getItem('ad')) { sessionStorage.setItem('ad', '1'); localStorage.clear(); localStorage.setItem('dna_lastSrc', JSON.stringify('radio')); } });
  await p.setViewportSize({width: 412, height: 915});
  await p.goto(origin); await p.waitForTimeout(900);
  const vis = s => p.evaluate(s => { const e = document.querySelector(s); return !!e && !e.hidden && getComputedStyle(e).display !== 'none'; }, s);
  for (const s of ['#radioBtn', '#wRadio', '#bSwap', '#npRadio']) assert.equal(await vis(s), false, s + ' hidden');
  assert.equal(await p.evaluate(() => document.documentElement.hasAttribute('data-taxi')), false, 'no taxi meter in AMP');
  assert.equal(await p.evaluate(() => JSON.parse(localStorage.getItem('dna_lastSrc'))), 'local', 'radio source not resumed');
  assert.equal(await vis('#srcSeg'), true, 'external music stays');
  assert.equal(await p.evaluate(() => document.querySelectorAll('#aqSkin .pill, #skin option').length > 0), true);
  await p.close();
});
