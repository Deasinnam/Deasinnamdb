/* 2.01 대신남 라이트(flavor carlite, distFlags 'carlite') — 차량 화면용 가벼운 판(개인용)
 *  - 화면은 스피드미터(gps) · 라디오(radio) · 음악(vis) 셋만. 다른 보기·바로가기는 숨기고, 가려던 곳은 스피드미터로
 *  - 음악은 외부 앱 연동만(YouTube Music·Spotify 등 다른 앱 재생을 조작) — 내 음악 파일 재생은 뺌
 *  - 처음 켤 때 한 번: 절전 모드 켬, 비행 장면 품질 '균형', PFD 음악 효과 끔(설정에서 다시 바꿀 수 있음) */
(function(){
  if(!/carlite/.test(DISTF))return;
  const R=document.documentElement,OK=['gps','radio','vis'];
  R.setAttribute('data-lite','');
  // 보기 셋만
  try{const ck0=ckFocus;ckFocus=function(f,q){return ck0(OK.includes(f)?f:'gps',q)}}catch(e){}
  document.querySelectorAll('#ckRail button').forEach(b=>{if(!(b.dataset.f&&OK.includes(b.dataset.f)))b.hidden=true});
  // 음악: 외부 앱만
  try{const sm0=setMode;setMode=function(m,boot){return sm0('ext',boot)};if(mode!=='ext')sm0('ext',true)}catch(e){}
  try{if(store.get('lastSrc','')==='local')store.set('lastSrc','ext')}catch(e){}
  document.querySelectorAll('#sCarSrc option[value="local"]').forEach(o=>o.remove());
  {const e=document.querySelector('#npEmpty span');if(e)e.textContent='YouTube Music·Spotify 같은 음악 앱을 틀면 여기서 조작할 수 있어요.'}
  // 처음 한 번: 가볍게
  if(!store.get('liteInit',false)){store.set('liteInit',true);
    store.set('pwrMode','on');try{pwrApply()}catch(e){}
    const ps=store.get('pfdSet',{})||{};ps.sceneQuality='balanced';store.set('pfdSet',ps);try{window.AmpPfd&&AmpPfd.panel&&AmpPfd.panel.setSettings({sceneQuality:'balanced'})}catch(e){}
    store.set('ckFocus','gps')}
  try{const t=document.querySelector('.brand');if(t)t.setAttribute('aria-label','대신남 라이트')}catch(e){}
  setTimeout(()=>{try{ckFocus(OK.includes(store.get('ckFocus','gps'))?store.get('ckFocus','gps'):'gps',true)}catch(e){}},300);
  window.AmpLite={views:OK};
})();
