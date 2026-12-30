// work-fit.mjs <label>... [--of a,b,c] [--top n]: the fewest counters whose weighted sum predicts every case's time. Reads the TIME lines of `cases.sh time`: the time of a case is the
// median over the labels. For one, two and three counters: the sums with the smallest worst relative error (weights not negative, Lawson's iteration for the minimax fit).
// --of: that sum alone, case by case. --counts <label>: the counters of that run (a build that counts more) with the times of the others. --weights 1,1,40: with --of, these weights and the length of their unit. Times in ms, weights in ns a count.
import fs from 'fs';
const args=process.argv.slice(2),opt=n=>{const i=args.indexOf('--'+n);if(i<0)return null;return args.splice(i,2)[1];},of=opt('of'),counts=opt('counts'),weights=opt('weights')?.split(',').map(Number),top=+(opt('top')??6);
const read=l=>Object.fromEntries(fs.readFileSync(`tmp/replay-cases/out/time-${l}.txt`,'utf8').split(/\r?\n/).filter(x=>x.startsWith('TIME ')).map(x=>{const w=x.split(' ');return [w[1],Object.fromEntries(w.slice(2).map(p=>{const [k,v]=p.split('=');return [k,+v];}))];}));
const runs=args.map(read);
const names=Object.keys(runs[0]),counted=counts?read(counts):runs[0],mid=a=>[...a].sort((x,y)=>x-y)[a.length>>1],time=names.map(n=>mid(runs.map(r=>r[n].ms)));
const all=[...new Set(names.flatMap(n=>Object.keys(counted[n])))].filter(k=>k!=='ms'&&k!=='solves');
if(!counts)for(const r of runs)for(const n of names)for(const k of all)if((r[n][k]??0)!==(counted[n][k]??0))console.log(`${n} ${k} differs between runs: ${counted[n][k]} ${r[n][k]}`);
/** The share of each case's time a count takes at 1 ns each. */
const row=k=>names.map((n,i)=>(counted[n][k]??0)/1e6/time[i]);
function solve(A,b){const n=b.length;A=A.map((r,i)=>[...r,b[i]]);for(let c=0;c<n;c++){let p=c;for(let r=c+1;r<n;r++)if(Math.abs(A[r][c])>Math.abs(A[p][c]))p=r;[A[c],A[p]]=[A[p],A[c]];if(Math.abs(A[c][c])<1e-300)return null;for(let r=0;r<n;r++)if(r!==c){const f=A[r][c]/A[c][c];for(let k=c;k<=n;k++)A[r][k]-=f*A[c][k];}}return A.map((r,i)=>r[n]/r[i]);}
function fit(cols,rounds=60) {
  const m=time.length;let w=new Array(m).fill(1/m),best=null;
  for(let it=0;it<rounds;it++) {
    const A=cols.map(a=>cols.map(b=>{let s=0;for(let i=0;i<m;i++)s+=w[i]*a[i]*b[i];return s;})),y=cols.map(a=>{let s=0;for(let i=0;i<m;i++)s+=w[i]*a[i];return s;});
    const x=solve(A,y);if(!x)return best;const e=time.map((_,i)=>Math.abs(cols.reduce((s,c,k)=>s+x[k]*c[i],0)-1)),worst=Math.max(...e);
    if(x.every(v=>v>=0)&&(!best||worst<best.worst))best={x,worst};
    let total=0;w=w.map((v,i)=>{const q=v*e[i];total+=q;return q;});if(!(total>0))break;w=w.map(v=>v/total);
  }
  return best;
}
/** The sum with the stated weights, in the unit whose length (ns) leaves the smallest worst error. */
function scaled(ks){const q=time.map((_,i)=>ks.reduce((s,k,j)=>s+weights[j]*R[k][i],0)),lo=Math.min(...q),hi=Math.max(...q),u=2/(lo+hi);console.log(`one unit: ${u.toFixed(1)} ns`);return {x:weights.map(w=>w*u),worst:1-lo*u};}
const R=Object.fromEntries(all.map(k=>[k,row(k)]));
if(of) {
  const ks=of.split(','),f=weights?scaled(ks):fit(ks.map(k=>R[k]),4000);console.log(ks.map((k,i)=>`${k} ${f.x[i].toFixed(1)} ns`).join(' + ')+`, worst ${(100*f.worst).toFixed(1)} %`);
  console.log(`| Case | Time, ms (least to most) | ${ks.join(' | ')} | Predicted, ms | Off |\n|---|---|${ks.map(()=>'---|').join('')}---|---|`);
  names.forEach((n,i)=>{const p=ks.reduce((s,k,j)=>s+f.x[j]*(counted[n][k]??0)/1e6,0);console.log(`| ${n} | ${time[i].toFixed(1)} (${Math.min(...runs.map(r=>r[n].ms)).toFixed(1)} to ${Math.max(...runs.map(r=>r[n].ms)).toFixed(1)}) | ${ks.map(k=>counted[n][k]??0).join(' | ')} | ${p.toFixed(1)} | ${(100*(p/time[i]-1)).toFixed(0)} % |`);});
} else for(let size=1;size<=3;size++) {
  const found=[],pick=(from,ks)=>{if(ks.length===size){const f=fit(ks.map(k=>R[k]));if(f)found.push({ks,...f});return;}for(let i=from;i<all.length;i++)pick(i+1,[...ks,all[i]]);};pick(0,[]);
  found.sort((a,b)=>a.worst-b.worst);console.log(`${size} counter${size>1?'s':''}: ${found.length} sums`);for(const f of found.slice(0,top))console.log(`  worst ${(100*f.worst).toFixed(1)} %: ${f.ks.map((k,i)=>`${k} ${f.x[i].toPrecision(4)} ns`).join(' + ')}`);
  if(size===1)console.log(`  stateCalls: worst ${(100*fit([R.stateCalls]).worst).toFixed(1)} %`);
}
