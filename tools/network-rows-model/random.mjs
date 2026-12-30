// node random.mjs <from> <to>: random networks at four fitting volumes, as JSON for merge.mjs.
import {gas,liquid,solve} from './model.mjs';
let s=1;const seed=x=>{s=x*7919+13;},R=()=>{s=(s*1103515245+12345)%2147483648;return s/2147483648;},U=(a,b)=>a+(b-a)*R(),L=(a,b)=>Math.exp(U(Math.log(a),Math.log(b))),pick=a=>a[Math.floor(R()*a.length)];
const from=+process.argv[2]||1,total=+process.argv[3]||300,vols=[0,.05,1,20],stat=Object.fromEntries(vols.map(v=>[v,{ok:0,steps:0,fail:{},its:[],sw:0,two:0,diff:0}]));const t0=Date.now();let done=0;
function build(k){seed(k);const isGas=R()<.5,fl=isGas?gas(pick([.0033,.018,.028])):liquid(U(700,1000),pick([4.5e-5,1e-3,.05]));const n=Math.floor(L(3,40)),N=[],E=[];const base=L(2,120);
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
for(let k=from;k<=total&&Date.now()-t0<40000;k++){done++;for(const v of vols){const {N,E,dt}=build(k),st=stat[v];for(const x of N)x.V=x.fixed?0:v*x.A;
  for(let q=0;q<3;q++){st.steps++;const r=solve(N,E,dt);st.its.push(r.it);st.sw+=r.extra;if(!r.ok){st.fail[r.why]=(st.fail[r.why]||0)+1;(st.seeds??=[]).push([k,q,r.why,N.length,dt]);break;}st.ok++;
    if(q===0&&v>0){const p0=N.map(x=>x.fixed?x.p:x.p*L(.3,3));const r2=solve(N,E,dt,{p0});if(r2.ok){st.two++;const d=Math.max(...r.p.map((x,i)=>Math.abs(x-r2.p[i])/x));if(d>1e-5)st.diff++;}}
    r.p.forEach((p,i)=>{if(!N[i].fixed)N[i].p=p;});}}}
console.log(JSON.stringify({done,stat}));
