// cases-compare.mjs <reference label> <label>...: runs of cases.sh. Each case's outcome, its state calls against the reference, and how far its end stands from the
// reference's: vessels (pressure, amount), end flows (against the case's largest), fittings (pressure, temperature). ROWS=0 prints the totals only.
import fs from 'node:fs';
const read=l=>{const cases={};let pipes=[],nodes=[];for(const line of fs.readFileSync(`tmp/replay-cases/out/all-${l}.txt`,'utf8').split(/\r?\n/)){
  let m;if((m=line.match(/^  pipe (\d+) .* mean=(\S+) end=(\S+) kg\/s (\S+)/)))pipes.push({mean:+m[2],end:+m[3],mode:m[4]});
  else if((m=line.match(/^  node (\d+) id=\S+ (\S+) P=(\S+) bar \(from \S+\) T=(\S+) K m=(\S+) kg/)))nodes.push({kind:m[2],p:+m[3],t:+m[4],m:+m[5]});
  else if((m=line.match(/^SOLVE (\S+)\.json (solved (\d+)\/(\d+) steps|FAILED (.*?)), (\d+) passes, (\d+) iterations, (\d+) calls/))){cases[m[1]]={ok:!!m[3],steps:m[3]?`${m[3]}/${m[4]}`:'-',why:m[5]||'',passes:+m[6],calls:+m[8],pipes,nodes};pipes=[];nodes=[];}}
  return cases;};
const [ref,...labels]=process.argv.slice(2);const base=read(ref);
for(const l of labels){const run=read(l);let solved=0,both=0,sumRef=0,sumRun=0,overP=0,overQ=0,overT=0;const rows=[];
  for(const name of Object.keys(base)){const a=base[name],b=run[name];if(!b){rows.push(`${name}: missing`);continue;}if(b.ok)solved++;
    if(!a.ok||!b.ok){rows.push(`${name}: ref ${a.ok?'solved '+a.calls:'FAILED'} | ${b.ok?'solved '+b.steps+' '+b.calls:'FAILED '+b.why.slice(0,70)}`);continue;}
    both++;sumRef+=a.calls;sumRun+=b.calls;let big=0;for(const p of a.pipes)big=Math.max(big,Math.abs(p.end));
    let dq=0,dp=0,dm=0,dt=0,dpj=0;a.pipes.forEach((p,i)=>{dq=Math.max(dq,Math.abs(p.end-b.pipes[i].end)/Math.max(big,1e-9));});
    a.nodes.forEach((n,i)=>{const o=b.nodes[i];if(n.kind==='JUNCTION'){dt=Math.max(dt,Math.abs(n.t-o.t));dpj=Math.max(dpj,Math.abs(n.p-o.p)/Math.max(n.p,1e-9));}else{dp=Math.max(dp,Math.abs(n.p-o.p)/Math.max(n.p,1e-9));dm=Math.max(dm,Math.abs(n.m-o.m)/Math.max(n.m,1e-9));}});
    if(dp>0.01||dm>0.01)overP++;if(dq>0.06)overQ++;if(dt>2)overT++;
    rows.push(`${name}: steps ${a.steps}>${b.steps} calls x${(b.calls/a.calls).toFixed(2)} (${b.calls}) | vessel P ${(100*dp).toFixed(2)}% m ${(100*dm).toFixed(2)}% | end flow ${(100*dq).toFixed(1)}% | fitting P ${(100*dpj).toFixed(1)}% T ${dt.toFixed(1)}K`);}
  console.log(`== ${l} against ${ref}: solved ${solved} of ${Object.keys(base).length}; calls x${(sumRun/sumRef).toFixed(2)} over ${both} both solve; vessels over 1%: ${overP}; end flows over 6%: ${overQ}; fittings over 2 K: ${overT}`);
  if(process.env.ROWS!=='0')for(const r of rows)console.log('  '+r);}
