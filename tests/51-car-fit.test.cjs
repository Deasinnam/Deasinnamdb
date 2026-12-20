const {run, assert} = require('./lib/harness.cjs');

// 2.00 차량 화면 맞춤: 낮고 넓은 차량 화면(카니발 오토캐스트 800×480, 기아 EV3 1280×480)에서 자동으로 화면 배율을 낮춤,
// '원래 크기'는 그대로, 휴대폰(밀도 높음)은 손대지 않음, 택시 미터기는 넓은 화면에서 간판을 옆에, 라디오 판은 택시 모드 전환
run('Car display fit: auto scale, EV3 side banner, radio/taxi switch', async ({context, origin, errors}) => {
  const br = context.browser();
  async function open(w, h, dpr, dist, ls) {
    const c = await br.newContext({viewport: {width: w, height: h}, deviceScaleFactor: dpr, isMobile: true, hasTouch: true});
    await c.route('**/*', r => r.request().url().startsWith(origin) ? r.continue() : r.abort());
    await c.addInitScript(([d, ls]) => { window.__build = 'special'; window.__dist = d;
      if (!sessionStorage.getItem('x')) { sessionStorage.setItem('x', 1); localStorage.clear(); localStorage.setItem('dna_guideSeen', 'true'); localStorage.setItem('dna_guideHint', 'true'); localStorage.setItem('dna_taxiAck', 'true');
        for (const [k, v] of Object.entries(ls || {})) localStorage.setItem('dna_' + k, JSON.stringify(v)); } }, [dist, ls]);
    const p = await c.newPage(); p.on('pageerror', e => errors.push(e.message));
    await p.goto(origin); await p.waitForTimeout(1600); return [c, p];
  }
  const size = p => p.evaluate(() => [innerWidth, innerHeight, AmpCarFit.scale]);
  // 카니발 오토캐스트 크기: 자동으로 80% → 1000×600으로 보임
  let [c, p] = await open(800, 480, 1.5, 'noradio,airline,dsp');
  assert.deepEqual(await size(p), [1000, 600, 0.8], 'auto fit on a low car screen');
  await p.click('#ckRail [data-f="vis"]'); await p.waitForTimeout(900);
  const ov = await p.evaluate(() => { const m = document.querySelector('#npMerge'), cv = m.querySelector('.cover').getBoundingClientRect(), sk = document.querySelector('#wMain .seek').getBoundingClientRect(); return [cv.bottom <= sk.top + 1, m.scrollHeight <= m.clientHeight + 2]; });
  assert.deepEqual(ov, [true, true], 'album art does not cover the seek bar');
  // 설정에서 원래 크기
  await p.evaluate(() => { const s = document.querySelector('#sCarFit'); s.value = '1'; s.dispatchEvent(new Event('change')); }); await p.waitForTimeout(600);
  assert.deepEqual(await size(p), [800, 480, 1], 'manual 100%');
  await c.close();
  // 휴대폰 가로(밀도 3)는 그대로
  [c, p] = await open(915, 412, 3, 'noradio,airline,dsp');
  assert.deepEqual(await size(p), [915, 412, 1], 'phones are left alone');
  await c.close();
  // 기아 EV3 와이드: 택시 미터기 옆에 간판
  [c, p] = await open(1280, 480, 1.5, 'noradio,airline,dsp');
  assert.deepEqual(await size(p), [1600, 600, 0.8]);
  await p.click('#ckRail [data-f="radio"]'); await p.waitForTimeout(1200);
  const tx = await p.evaluate(() => { const W = document.querySelector('#wRadio'), d = W.querySelector('.tx-dev').getBoundingClientRect(), b = W.querySelector('.tx-88').getBoundingClientRect(), rl = document.querySelector('#ckRail').getBoundingClientRect();
    return {side: W.dataset.tx88, beside: b.left >= d.right - 1 && b.width > 300, big: d.height > 250, railLast: rl.top >= d.bottom}; });
  assert.deepEqual(tx, {side: 'side', beside: true, big: true, railLast: true}, 'meter and banner side by side');
  await c.close();
  // 라디오가 있는 판: 라디오 창의 🚕로 택시 모드, 미터기의 📻로 되돌림
  [c, p] = await open(1280, 760, 1, 'airline,dsp');
  assert.equal(await p.evaluate(() => !!window.AmpTaxi), false, 'radio by default');
  assert.equal(await p.locator('#wRadio .rd-taxi').count(), 1);
  await Promise.all([p.waitForEvent('load', {timeout: 15000}), p.evaluate(() => document.querySelector('#wRadio .rd-taxi').click())]); await p.waitForFunction(() => 'AmpTaxi' in window, null, {timeout: 15000}); await p.waitForTimeout(300);
  assert.equal(await p.evaluate(() => !!window.AmpTaxi && JSON.parse(localStorage.dna_taxiMode)), true, 'taxi mode after the switch');
  assert.equal(await p.locator('#wRadio .tx-toradio').count(), 1);
  await Promise.all([p.waitForEvent('load', {timeout: 15000}), p.evaluate(() => document.querySelector('#wRadio .tx-toradio').click())]); await p.waitForFunction(() => 'AmpTaxi' in window, null, {timeout: 15000}); await p.waitForTimeout(300);
  assert.equal(await p.evaluate(() => !!window.AmpTaxi), false, 'back to radio');
  await c.close();
});
