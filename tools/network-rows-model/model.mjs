// Isothermal model of a backward-Euler network step. Unknowns: node pressures p (bar), edge flows q (kg/s).
// Node row: (m(p)-m0)/dt = sum in - sum out, m(p)=V*rho(p); V=0 gives today's algebraic fitting.
// Edge row: ONE row per device, no modes: r = max(min(limit - q, open(pa,pb) - q), -q) and its kin.
const RT=8.314*300/1e5;                       // bar m3 / mol
export const gas=M=>({rho:p=>Math.max(p,1e-6)*M/RT,d:()=>M/RT});
export const liquid=(r0,k=4.5e-5)=>({rho:p=>r0*(1+k*(p-1)),d:()=>r0*k});   // k per bar
// friction: dp = K q|q|/rho + eps q ; returns q(dp) and dq/d(dp)
function line(dp,rho,K,eps=1e-5){const a=K/rho,s=Math.sign(dp),x=Math.abs(dp);const q=(-eps+Math.sqrt(eps*eps+4*a*x))/(2*a);return [s*q,1/(2*a*q+eps)];}
// open law of an edge: [q, dq/dpa, dq/dpb]; donor density frozen at the iterate's donor (its slope left out: Newton is inexact there)
function open(e,pa,pb,N){
  const dp=pa-pb-(e.rgz||0);const donor=N[dp>=0?e.a:e.b];const [q,d]=line(dp,donor.fluid.rho(dp>=0?pa:pb),e.K);return [q,d,-d];}
// mover: q = Q*rho_s*(1-(dp/rise)^+)^(1/2)-like falling curve, volume flow at the suction, never backward
function mover(e,pa,pb,N){const rho=N[e.a].fluid.rho(pa),dr=N[e.a].fluid.d(pa);const rise=e.ratio?(e.ratio-1)*pa:e.rise,dR=e.ratio?e.ratio-1:0;
  const h=(pb-pa+(e.rgz||0))/rise;const s=1-Math.max(h,0)**4,ds=h>0?-4*h**3:0;    // s<0 past shut-off
  const dha=(-1-h*dR)/rise,dhb=1/rise;return [e.Q*rho*s,e.Q*(dr*s+rho*ds*dha),e.Q*rho*ds*dhb];}
// row and gradient [r, dq, dpa, dpb]
export function row(e,q,pa,pb,N){
  let A;if(e.kind==='mover'){const o=mover(e,pa,pb,N);A=[o[0]-q,-1,o[1],o[2]];}
  else{const rho=N[q>=0?e.a:e.b].fluid.rho(q>=0?pa:pb),a=e.K/rho,c=1/(2*a*e.scale+1e-5);A=[(pa-pb-(e.rgz||0)-a*q*Math.abs(q)-1e-5*q)*c,-(2*a*Math.abs(q)+1e-5)*c,c,-c];}
  if(e.kind==='pipe')return A;
  const min=(x,y)=>x[0]<=y[0]?x:y,max=(x,y)=>x[0]>=y[0]?x:y,shut=[-q,-1,0,0];
  const lim=e.kind==='back'?e.set:e.kind==='mover'?e.npsh:0;if(lim&&N[e.a].fixed)return pa>=lim?max(A,shut):shut;
  if(e.kind==='check'||e.kind==='mover'&&!e.npsh)return max(A,shut);
  if(e.kind==='mover')return max(min(A,[(pa-e.npsh)*e.g,0,e.g,0]),shut);
  if(e.kind==='flow')return max(min(A,[e.set-q,-1,0,0]),shut);
  if(e.kind==='back')return max(min(A,[(pa-e.set)*e.g,0,e.g,0]),shut);            // holds its inlet at set
}
function lu(A){const n=A.length,P=[...Array(n).keys()],C=P.map(j=>A.reduce((m,r)=>Math.max(m,Math.abs(r[j])),0));for(let k=0;k<n;k++){let p=k;for(let i=k+1;i<n;i++)if(Math.abs(A[i][k])>Math.abs(A[p][k]))p=i;if(!(Math.abs(A[p][k])> 1e-14*C[k]))return null;[A[k],A[p]]=[A[p],A[k]];[P[k],P[p]]=[P[p],P[k]];
  for(let i=k+1;i<n;i++){const f=A[i][k]/=A[k][k];if(f!==0)for(let j=k+1;j<n;j++)A[i][j]-=f*A[k][j];}}
  return r=>{const b=P.map(i=>r[i]);for(let i=0;i<n;i++)for(let j=0;j<i;j++)b[i]-=A[i][j]*b[j];for(let i=n-1;i>=0;i--){for(let j=i+1;j<n;j++)b[i]-=A[i][j]*b[j];b[i]/=A[i][i];}return b;};}
export function flow(e,pa,pb,N){
  if(e.kind==='mover'){let q=Math.max(0,mover(e,pa,pb,N)[0]);if(e.npsh)q=pa<e.npsh?0:q;return q;}
  const q=open(e,pa,pb,N)[0];return e.kind==='pipe'?q:e.kind==='check'?Math.max(0,q):e.kind==='flow'?Math.max(0,Math.min(q,e.set)):pa<e.set?0:Math.max(0,q);}
// One step; where Newton fails, again from the last pressures with much extra storage at every node, taken away tenfold at a time.
export function solve(N,E,dt,opt={}){let r=step(N,E,dt,opt),it=r.it,extra=0;if(r.ok||N.every(x=>!x.V))return {...r,it,extra};
  let pk=N.map((x,i)=>x.fixed?x.p:(opt.p0?.[i]??x.p)),q0=E.map(e=>flow(e,pk[e.a],pk[e.b],N)),s=10;
  for(let k=0;k<60;k++){extra++;const x=step(N,E,dt,{...opt,p0:pk,q0,s,pk,max:25});it+=x.it;if(!x.ok){s*=8;if(s>1e9)break;continue;}const move=Math.max(...x.p.map((v,i)=>Math.abs(v/pk[i]-1)));pk=x.p;q0=x.q;s/=10;
    if(s<1e-3||move<1e-6){r=step(N,E,dt,{...opt,p0:pk,q0});it+=r.it;if(r.ok)break;s=Math.max(s,1e-3);}}
  return {...r,it,extra};}
// one step. nodes: {fluid,V,p,fixed}; returns {ok,why,it,p,q}
export function step(N,E,dt,opt={}){
  const free=N.map((n,i)=>n.fixed?-1:i).filter(i=>i>=0),ix=new Map(free.map((v,i)=>[v,i])),n=free.length,m=E.length;
  let p=N.map((x,i)=>opt.p0?opt.p0[i]:x.p),q=E.map((e,i)=>opt.q0?opt.q0[i]:0);
  const m0=N.map(x=>x.V*x.fluid.rho(x.p));
  // rows scaled: node rows by the flow scale of their edges
  const qs=N.map((x,i)=>Math.max(1e-3,...E.filter(e=>e.a===i||e.b===i).map(e=>e.scale)));
  const F=(p,q,J)=>{const f=new Array(n+m).fill(0);
    for(const i of free){const r=ix.get(i);f[r]=N[i].V*N[i].fluid.rho(p[i])/dt-m0[i]/dt+(opt.s?opt.s*qs[i]*(p[i]/opt.pk[i]-1):0);if(J&&opt.s)J[r][r]+=opt.s/opt.pk[i];if(J)J[r][r]+=N[i].V*N[i].fluid.d(p[i])/dt/qs[i];}
    E.forEach((e,j)=>{if(ix.has(e.a)){f[ix.get(e.a)]+=q[j];if(J)J[ix.get(e.a)][n+j]+=1/qs[e.a];}if(ix.has(e.b)){f[ix.get(e.b)]-=q[j];if(J)J[ix.get(e.b)][n+j]-=1/qs[e.b];}
      const r=row(e,q[j],p[e.a],p[e.b],N);f[n+j]=r[0]/e.scale;if(J){J[n+j][n+j]+=r[1]/e.scale;if(ix.has(e.a))J[n+j][ix.get(e.a)]+=r[2]/e.scale;if(ix.has(e.b))J[n+j][ix.get(e.b)]+=r[3]/e.scale;}});
    for(const i of free)f[ix.get(i)]/=qs[i];return f;};
  const norm=f=>f.reduce((s,x)=>Math.max(s,Math.abs(x)),0);let f=F(p,q),best=norm(f),it=0,backs=0;
  for(;it<(opt.max||80);it++){if(best<1e-9)return {ok:true,it,backs,p,q};
    const J=Array.from({length:n+m},()=>new Array(n+m).fill(0));f=F(p,q,J);const S=lu(J);if(!S)return {ok:false,why:'singular',it,backs,p,q};
    const d=S(f.map(x=>-x)),len=v=>Math.sqrt(v.reduce((a,x,i)=>a+(i<n?(x/Math.max(1,p[free[i]]))**2:(x/E[i-n].scale)**2),0)),L0=len(d);let t=1;for(const i of free){const dp=d[ix.get(i)];if(p[i]+dp<=0.05*p[i])t=Math.min(t,-0.95*p[i]/dp);}
    let done=false;for(let b=0;b<24;b++,t/=2){const p1=p.slice(),q1=q.map((x,j)=>x+t*d[n+j]);for(const i of free)p1[i]+=t*d[ix.get(i)];const f1=F(p1,q1),v=norm(f1);if(v<1e-9||len(S(f1.map(x=>-x)))<=(1-t/4)*L0){p=p1;q=q1;f=f1;best=v;done=true;break;}backs++;}
    if(!done)return {ok:false,why:'stall',it,backs,p,q,best};}
  return {ok:false,why:'limit',it,backs,p,q,best};}
