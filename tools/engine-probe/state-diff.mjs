// state-diff.mjs <label a> <label b>: the end states of two batches run with -Dstate=true, job by job (tmp/engine-probe/out/<label>-<job>.txt)
import fs from 'fs';
const [a,b]=process.argv.slice(2),dir='tmp/engine-probe/out/';
const read=f=>{const nodes=new Map(),pipes=new Map();if(!fs.existsSync(f))return null;
  for(const l of fs.readFileSync(f,'utf8').split(/\r?\n/)){let m=l.match(/^PROBE NODE \S+ (\S+) (\S+) (\S+) (\S+) (\S+) (\S+)/);if(m)nodes.set(m[1],{kind:m[2],p:+m[3],t:+m[4],n:+m[5],u:+m[6]});
    m=l.match(/^PROBE PIPE \S+ (\S+) (\S+)/);if(m)pipes.set(m[1],+m[2]);}
  return nodes.size?{nodes,pipes}:null;};
const pct=x=>(100*x).toFixed(x<0.001?3:2)+'%';
console.log('job | vessels: pressure max, amount max, temperature max K | fittings: pressure median, max, temperature max K | flows weighted');
const all={vp:[],vn:[],fp:[],q:[]};
for(const f of fs.readdirSync(dir).filter(f=>f.startsWith(a+'-')&&f.endsWith('.txt')).sort()){
  const job=f.slice(a.length+1,-4),x=read(dir+f),y=read(dir+b+'-'+job+'.txt');if(!x||!y){console.log(job+' | no state in '+(x?b:a));continue;}
  let vp=0,vn=0,vt=0,ft=0;const fp=[];
  for(const [id,n] of x.nodes){const m=y.nodes.get(id);if(!m)continue;const dp=Math.abs(n.p-m.p)/Math.max(n.p,1),dt=Math.abs(n.t-m.t);
    if(n.kind==='vessel'){vp=Math.max(vp,dp);vt=Math.max(vt,dt);if(n.n>0)vn=Math.max(vn,Math.abs(n.n-m.n)/n.n);}else if(n.kind==='fitting'){fp.push(dp);ft=Math.max(ft,dt);}}
  fp.sort((p,q)=>p-q);let d=0,w=0;for(const [id,q] of x.pipes){const r=y.pipes.get(id);if(r===undefined)continue;const s=Math.max(Math.abs(q),Math.abs(r));if(s<1e-6)continue;d+=Math.abs(q-r);w+=s;}
  const fmed=fp.length?fp[fp.length>>1]:0,fmax=fp.length?fp[fp.length-1]:0,qd=w?d/w:0;
  all.vp.push(vp);all.vn.push(vn);all.fp.push(fmed);all.q.push(qd);
  console.log(`${job} | ${pct(vp)}, ${pct(vn)}, ${vt.toFixed(2)} | ${pct(fmed)}, ${pct(fmax)}, ${ft.toFixed(2)} | ${pct(qd)}`);
}
const med=v=>{const s=[...v].sort((p,q)=>p-q);return s.length?s[s.length>>1]:0;},max=v=>Math.max(0,...v);
console.log(`MEDIAN over ${all.q.length} jobs | vessel pressure ${pct(med(all.vp))}, amount ${pct(med(all.vn))} | fitting pressure ${pct(med(all.fp))} | flows ${pct(med(all.q))}`);
console.log(`WORST | vessel pressure ${pct(max(all.vp))}, amount ${pct(max(all.vn))} | fitting pressure (median of a job) ${pct(max(all.fp))} | flows ${pct(max(all.q))}`);
