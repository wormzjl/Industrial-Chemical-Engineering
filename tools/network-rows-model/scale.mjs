// node scale.mjs <fittings> <networks>: Newton iterations and device changes against network size.
import {gas,liquid,solve} from './model.mjs';
const SIZE=+process.argv[2],COUNT=+process.argv[3];let s=1;const seed=x=>{s=x*7919+13;},R=()=>{s=(s*1103515245+12345)%2147483648;return s/2147483648;},U=(a,b)=>a+(b-a)*R(),L=(a,b)=>Math.exp(U(Math.log(a),Math.log(b))),pick=a=>a[Math.floor(R()*a.length)];
function build(k){seed(k);const isGas=R()<.5,fl=isGas?gas(pick([.0033,.018,.028])):liquid(U(700,1000),pick([4.5e-5,1e-3,.05]));const n=SIZE,N=[],E=[];const base=L(2,120);
  for(let i=0;i<n;i++)N.push({fluid:fl,p:base*U(.5,1.5),A:Math.PI*L(.05,.4)**2/4});
  const srcs=2+Math.floor(R()*4);for(let i=0;i<srcs;i++)N.push({fluid:fl,p:base*L(.2,3),fixed:true,A:0});
  const add=(a,b)=>{const x=R(),A=Math.min(N[a].A||1,N[b].A||1),K=1e-5*U(3,60)/(A*A)/2,scale=Math.sqrt(fl.rho(base)*base*.1/K);const e={a,b,K,scale};
    if(x<.4)e.kind='pipe';else if(x<.55)e.kind='check';else if(x<.75){e.kind='flow';e.set=R()<.1?0:scale*L(.05,3);}else if(x<.85){e.kind='back';e.set=base*U(.6,1.6);e.g=scale/base*10;}
    else{e.kind='mover';e.Q=scale/fl.rho(base)*U(.3,2);if(isGas)e.ratio=U(1.2,3);else{e.rise=base*U(.2,2);{e.npsh=base*U(.05,.4);e.g=scale/base*10;}}}
    E.push(e);};
  for(let i=1;i<n;i++){const j=Math.floor(R()*i);R()<.5?add(i,j):add(j,i);}
  for(let i=0;i<srcs;i++){const j=Math.floor(R()*n);R()<.5?add(n+i,j):add(j,n+i);}
  for(let i=0;i<n/5;i++){const a=Math.floor(R()*n),b=Math.floor(R()*n);if(a!==b)add(a,b);}
  return {N,E,dt:pick([.01,.25,4,20])};}
const mode=(e,q,p)=>e.kind==='pipe'?0:q<=1e-7*e.scale?1:e.kind==='flow'&&q>=e.set*(1-1e-7)?2:e.kind==='back'&&p[e.a]<=e.set*(1+1e-7)?2:e.kind==='mover'&&e.npsh&&p[e.a]<=e.npsh*(1+1e-7)?2:0;
const med=a=>a.sort((x,y)=>x-y)[Math.floor(a.length/2)],p95=a=>a[Math.min(a.length-1,Math.floor(.95*a.length))];
const its=[],sw=[],ch=[];let ok=0,steps=0,swept=0;const t0=Date.now();let nets=0;
for(let k=1;k<=COUNT&&Date.now()-t0<45000;k++){nets++;const {N,E,dt}=build(k);for(const x of N)x.V=x.fixed?0:x.A;let last=null;
 for(let q=0;q<4;q++){steps++;const r=solve(N,E,dt);if(!r.ok)break;ok++;its.push(r.it);sw.push(r.extra);if(r.extra)swept++;const now=E.map((e,j)=>mode(e,r.q[j],r.p));if(last)ch.push(now.filter((m,j)=>m!==last[j]).length);last=now;r.p.forEach((p,i)=>{if(!N[i].fixed)N[i].p=p;});}}
its.sort((a,b)=>a-b);ch.sort((a,b)=>a-b);
console.log(SIZE+' fittings: '+nets+' networks, solved '+ok+'/'+steps+', Newton iterations a step median '+med(its)+' p95 '+p95(its)+' max '+its.at(-1)+', steps that needed extra storage '+swept+', devices that changed state between two steps median '+med(ch)+' p95 '+p95(ch)+' max '+ch.at(-1));