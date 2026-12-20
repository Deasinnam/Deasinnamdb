// 2.00 차량 화면 맞춤: 낮고 넓은 차량 화면(카니발 오토캐스트·기아 EV3 등)에서 화면 전체 배율을 낮춰 위아래가 잘리지 않게 하고,
// 가려지는 가장자리만큼 여백을 줌(여백은 앱이 웹뷰 바깥에 줌). 배율은 viewport(width·initial-scale)로 바꿔 글자가 흐려지지 않음
const CarFit=(()=>{
  const R=document.documentElement,M=document.querySelector('meta[name="viewport"]');if(!M)return null;
  const BASE='width=device-width, initial-scale=1, viewport-fit=cover';
  const PRE={carnival:600,ev3:620};   // 프리셋: 이 높이(CSS px)가 화면에 들어오게
  let cur=1,lastKey='';
  const base=()=>({w:Math.round(innerWidth*cur),h:Math.round(innerHeight*cur)});
  const want=(mode,b)=>{
    if(mode==='auto')return b.h<560&&b.w>b.h*1.25&&(devicePixelRatio||1)<2.2?Math.max(0.6,Math.min(1,b.h/600)):1;
    if(PRE[mode])return Math.max(0.55,Math.min(1,b.h/PRE[mode]));
    const n=parseFloat(mode);return n>0&&n<=1?n:1};
  function apply(force){
    const mode=store.get('carFit','auto'),b=base();if(!b.w||!b.h)return;
    const s=Math.round(want(mode,b)*100)/100,key=s+'|'+b.w+'x'+b.h;
    if(!force&&key===lastKey)return;lastKey=key;
    const c=s>=0.995?BASE:'width='+Math.round(b.w/s)+', initial-scale='+s+', minimum-scale='+s+', maximum-scale='+s+', user-scalable=no, viewport-fit=cover';
    if(M.content!==c){cur=s>=0.995?1:s;M.content=c;R.style.setProperty('--carfit',String(cur));R.toggleAttribute('data-carfit',cur<1);
      setTimeout(()=>dispatchEvent(new Event('resize')),60);setTimeout(()=>dispatchEvent(new Event('resize')),400)}
    info()}
  function info(){
    const el=$('#sCarInfo');if(!el)return;let x={};try{x=JSON.parse(NB&&NB.screenInfo?NB.screenInfo():'{}')||{}}catch(e){}
    const b=base();
    el.textContent='이 화면: '+b.w+'×'+b.h+' (밀도 '+(+(devicePixelRatio||1).toFixed(2))+(x.pw?', 실제 '+x.pw+'×'+x.ph+'px':'')+') · 글자 '+Math.round((x.fs||parseFloat(getComputedStyle(R).getPropertyValue('--fs'))||1)*100)+'% · 웹뷰 '+((navigator.userAgent.match(/Chrome\/(\d+)/)||[])[1]||'?')+' · 맞춤 '+Math.round(cur*100)+'% → 보이는 크기 '+innerWidth+'×'+innerHeight}
  // 설정 화면
  const sel=$('#sCarFit');if(sel){sel.value=store.get('carFit','auto');sel.onchange=()=>{store.set('carFit',sel.value);apply(true);toast('화면 맞춤: '+sel.options[sel.selectedIndex].text)}}
  const ins=store.get('carIns',[0,0,0,0]);
  const sendIns=()=>{try{NB&&NB.setCarInsets&&NB.setCarInsets(ins.join(','))}catch(e){}};
  document.querySelectorAll('#sCarIns input').forEach(r=>{const i=+r.dataset.i,em=r.nextElementSibling;r.value=ins[i]||0;em.textContent=r.value;
    r.oninput=()=>{ins[i]=+r.value;em.textContent=r.value;store.set('carIns',ins);clearTimeout(r._t);r._t=setTimeout(()=>{sendIns();setTimeout(()=>apply(true),300)},120)}});
  let rt=0;addEventListener('resize',()=>{clearTimeout(rt);rt=setTimeout(()=>apply(false),250)});
  addEventListener('orientationchange',()=>setTimeout(()=>apply(true),400));
  apply(true);setTimeout(info,1500);
  return {apply,get scale(){return cur},base,want};
})();
window.AmpCarFit=CarFit;
