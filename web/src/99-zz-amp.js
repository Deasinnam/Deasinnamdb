/* 2.02 대신남 AMP 정리(APP==='amp'일 때만, 사용자 요청):
 *  ① 라디오 빼기 — 99-zz-dist가 noRadio로 처리(버튼·창·레일·자동 재생 음원), 위 라디오 버튼 자리는 없앰
 *  ② 외부 음악 연동 — 위 [내 음악 | 외부 음악] 늘 보임, 외부 음악 창에 국내외 음악 앱 7개 바로가기(멜론·지니·FLO·벅스·VIBE·YouTube Music·Spotify),
 *     어떤 앱이든 알림 접근으로 곡 정보·재생 조작(네이티브 MediaListener). 상표 그림 없이 이름만
 *  ③ 쉬운 설정 — 설정 맨 위 '빠른 설정'(스킨·화면 배치·화면 크기·외부 음악 연결), 나머지는 '자세한 설정'으로 접음
 *  ④ 차량 화면(가로로 넓은 화면) — 자동으로 위는 한 줄, 아래는 플레이어 | NOW PLAYING (| EQ) 를 화면 높이에 꽉 맞춤(data-ampcar)
 *     아주 낮은 화면은 98-carfit 배율이 함께 줄여 줌 */
const AmpLite=(()=>{
  if(APP!=='amp')return null;
  const R=document.documentElement;
  /* ---------- ② 외부 음악 ---------- */
  const APPS=[['com.iloen.melon','멜론','#16c142'],['com.ktmusic.geniemusic','지니','#1d6af0'],['skplanet.musicmate','FLO','#3f3fff'],['com.neowiz.android.bugs','벅스','#ff3c3c'],
    ['com.naver.vibe','VIBE','#a14cff'],['com.google.android.apps.youtube.music','YouTube Music','#ff2a2a'],['com.spotify.music','Spotify','#1ed760']];
  try{for(const [p,n] of APPS)if(window.AmpExt&&!AmpExt.NAME[p])AmpExt.NAME[p]=n}catch(e){}
  const seg=$('#srcSeg');
  if(seg){seg.hidden=false;const eb=seg.querySelector('[data-src="ext"]');if(eb)eb.textContent='외부 음악';
    // 웹 미리보기처럼 외부 앱 연결이 없는 곳: 누르면 안내만
    if(!HAS_EXT&&eb)eb.addEventListener('click',e=>{e.stopImmediatePropagation();toast('외부 음악(멜론·지니·YouTube Music 등) 연결은 안드로이드 앱에서 동작해요.')},true)}
  const rb=$('#radioBtn');if(rb)rb.hidden=true; // 라디오 자리 없앰(CSS로도 숨김)
  {const xp=$('#xinPick');if(xp)xp.innerHTML=APPS.map(([p,n])=>'<button class="pill" data-xin="'+p+'">'+n+'</button>').join('')} // [⏏] 외부 입력 고르기도 7개
  const ex=$('#wExt');
  if(ex){const t=ex.querySelector('.bar .t');if(t)t.textContent='External Music';
    const ln=ex.querySelector('.launch');
    if(ln){ln.classList.add('amp-apps');ln.innerHTML=APPS.map(([p,n,c])=>'<button class="tb xl amp-app" data-xstart="'+p+'" style="--ac:'+c+'"><i aria-hidden="true"></i><b>'+n+'</b><span class="xl-open">열기 ↗</span></button>').join('');
      ln.querySelectorAll('[data-xstart]').forEach(b=>b.onclick=()=>{try{AmpExt.start(b.dataset.xstart);AmpExt.render($('#xPick'))}catch(e){}})}
    const now=ex.querySelector('.now small');if(now)now.textContent='지금 소리를 내는 음악 앱';
    if(!ex.querySelector('.amp-xhow')){const p=document.createElement('p');p.className='amp-xhow';
      p.innerHTML='<b>쓰는 방법</b> ① 아래에서 음악 앱을 눌러 곡을 고르고 ② 이 앱으로 돌아오면 재생·정지·곡 넘김·EQ를 여기서 해요. 처음 한 번은 <b>[외부 음악 연결]</b>(알림 접근 허용)이 필요해요.';
      const body=ex.querySelector('.body');if(body&&ln)body.insertBefore(p,ln)}}
  setTimeout(()=>{const e=document.querySelector('#npEmpty span');if(e)e.textContent='음악을 추가하거나, 위 [외부 음악]에서 멜론·지니·YouTube Music 같은 음악 앱을 틀어 보세요.'},0);
  {const nr=$('#npRadio');if(nr){nr.textContent='외부 음악';nr.onclick=()=>{const eb=seg&&seg.querySelector('[data-src="ext"]');if(eb)eb.click()}}}
  /* ---------- ③ 빠른 설정 ---------- */
  const card=$('#settings .set-card');
  function quick(){if(!card||$('#secQuick'))return;
    const s=document.createElement('section');s.id='secQuick';
    s.innerHTML='<h3>빠른 설정</h3>'
      +'<div class="aq-row"><b>스킨</b><div class="aq-chips" id="aqSkin"></div></div>'
      +'<div class="aq-row"><b>화면 배치</b><div class="aq-chips" id="aqLay"></div><small>차량 화면은 가로로 넓은 차량 모니터에 맞춰 플레이어와 NOW PLAYING을 한 화면에 보여 줘요. 자동이면 화면 모양을 보고 알아서 골라요.</small></div>'
      +'<div class="aq-row"><b>화면 크기</b><div class="aq-chips" id="aqFit"></div><small>글자·버튼이 화면에 다 안 들어오면 줄여요. 자동은 낮은 차량 화면(800×480 등)에서만 줄여요.</small></div>'
      +'<div class="aq-row"><b>외부 음악 연결</b><div class="aq-ext"><span id="aqExtSt">확인 중</span><button class="pill on" type="button" id="aqExtBtn">외부 음악 연결</button></div><small>멜론·지니·FLO·벅스·VIBE·YouTube Music·Spotify 곡 정보를 보고 이 앱에서 조작하려면 알림 접근을 한 번 허용해 주세요.</small></div>';
    const head=card.querySelector('.set-head');head.after(s);
    // 나머지 설정은 접어 둠
    const more=document.createElement('details');more.className='set-more';more.id='setMore';more.innerHTML='<summary>자세한 설정</summary>';
    [...card.children].filter(el=>el!==head&&el!==s&&el.tagName!=='SCRIPT').forEach(el=>more.appendChild(el));card.appendChild(more);
    chips()}
  const chip=(box,items,cur,on)=>{box.innerHTML='';for(const [v,t] of items){const b=document.createElement('button');b.type='button';b.className='pill'+(String(v)===String(cur)?' on':'');b.textContent=t;b.dataset.v=v;
    b.onclick=()=>{on(v);chips()};box.appendChild(b)}};
  function chips(){if(!$('#secQuick'))return;
    chip($('#aqSkin'),SKIN_LIST,skinPref||skin,v=>{const s=$('#skin');s.value=v;s.dispatchEvent(new Event('change'))});
    chip($('#aqLay'),[['auto','자동'],['1','휴대폰(세로)'],['car','차량 화면'],['3','가로 한 줄']],layoutMode,v=>{const s=$('#layout');s.value=v;s.dispatchEvent(new Event('change'))});
    const fs=$('#sCarFit');chip($('#aqFit'),[['auto','자동'],['1','원래 크기'],['0.9','90%'],['0.8','80%'],['0.7','70%']],store.get('carFit','auto'),v=>{if(fs){fs.value=v;fs.dispatchEvent(new Event('change'))}else{store.set('carFit',v);try{AmpCarFit.apply(true)}catch(e){}}});
    extSt()}
  function extSt(){const st=$('#aqExtSt'),b=$('#aqExtBtn');if(!st)return;const n=$('#xNotif'),ok=!!(n&&n.classList.contains('ok'));
    st.textContent=!HAS_EXT?'안드로이드 앱에서 연결해요':ok?'연결됨 · 곡 정보와 조작을 쓸 수 있어요':'아직 연결 안 됨';st.classList.toggle('ok',ok);b.hidden=ok||!HAS_EXT}
  if(card){quick();
    $('#aqExtBtn').onclick=()=>{const n=$('#xNotif');if(n)n.click();else try{NB.openNotificationAccess()}catch(e){}};
    const so=$('#setBtn');if(so)so.addEventListener('click',()=>setTimeout(chips,30));
    setInterval(()=>{if(!$('#settings').hidden)extSt()},1500)}
  /* ---------- ④ 차량 화면 배치 ---------- */
  const lay=$('#layout');if(lay&&!lay.querySelector('option[value="car"]')){const o=document.createElement('option');o.value='car';o.textContent='차량 화면';lay.insertBefore(o,lay.options[1]||null);lay.value=layoutMode;const ss=$('#sLayoutSel');if(ss){ss.innerHTML=lay.innerHTML;ss.value=layoutMode}}
  const hdr=$('header.top');
  function carMode(){const w=innerWidth,h=innerHeight;
    const on=layoutMode==='car'||(layoutMode==='auto'&&w>=700&&w>=h*1.4&&h<=900);
    const v=on?(w>=h*2.05&&w>=1050?'3':'2'):'';
    if((R.getAttribute('data-ampcar')||'')!==v){if(v)R.setAttribute('data-ampcar',v);else R.removeAttribute('data-ampcar');setTimeout(()=>dispatchEvent(new Event('resize')),30)}
    if(v&&hdr)R.style.setProperty('--acHdr',Math.ceil(hdr.getBoundingClientRect().height)+'px')}
  let t=0;addEventListener('resize',()=>{clearTimeout(t);t=setTimeout(carMode,60)});
  if(lay)lay.addEventListener('change',()=>setTimeout(carMode,0));
  if(hdr&&window.ResizeObserver)new ResizeObserver(()=>{if(R.hasAttribute('data-ampcar'))R.style.setProperty('--acHdr',Math.ceil(hdr.getBoundingClientRect().height)+'px')}).observe(hdr);
  carMode();
  return {APPS,chips,carMode,get car(){return R.getAttribute('data-ampcar')||''}};
})();
window.AmpLite=AmpLite;
