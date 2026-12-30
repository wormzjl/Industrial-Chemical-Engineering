// anatomy.mjs <res file>: one row per job and the totals of the probe's ANATOMY lines
import fs from 'fs';
const jobs={};
for(const line of fs.readFileSync(process.argv[2],'utf8').split(/\r?\n/)){
  const m=line.match(/^(\S+) (\S+): PROBE (job|RESULT)(.*)$/);if(!m)continue;const j=jobs[m[2]]??={kind:m[1]};
  if(m[3]==='job'){j.nodes=+m[4].match(/nodes=(\d+)/)[1];j.valves=+m[4].match(/valves=(\d+)/)[1];j.movers=+m[4].match(/movers=(\d+)/)[1];j.junctions=+m[4].match(/junctions=(\d+)/)[1];}
  else{j.solved=/SOLVED/.test(m[4]);const a=m[4].match(/ANATOMY passes=(\d+) stateCalls=(\d+).*?newtonIterations=(\d+) failed=(\d+)\/(\d+) struck=(\d+)\/(\d+) refusedStep=(\d+)\/(\d+) acceptedEarlier=(\d+)\/(\d+) acceptedLast=(\d+)\/(\d+) acceptedSteps=(\d+)/);
    if(a)Object.assign(j,{passes:+a[1],calls:+a[2],iter:+a[3],fP:+a[4],fC:+a[5],sP:+a[6],sC:+a[7],rP:+a[8],rC:+a[9],eP:+a[10],eC:+a[11],lP:+a[12],lC:+a[13],steps:+a[14]});}
}
const seen=new Set();const t={passes:0,calls:0,fC:0,sC:0,rC:0,eC:0,lC:0,fP:0,sP:0,rP:0,eP:0,lP:0,steps:0};
console.log('job nodes valves passes steps calls failed% struck% refused% earlier% last% calls/pass/node');
for(const [name,j] of Object.entries(jobs).sort((a,b)=>(a[1].nodes??0)-(b[1].nodes??0))){
  if(!j.calls)continue;const key=[j.nodes,j.passes,j.calls].join();if(seen.has(key))continue;seen.add(key);
  const p=x=>(100*x/j.calls).toFixed(0);
  console.log(name.replace(/^an-/,''),j.nodes,j.valves,j.passes,j.steps,j.calls,p(j.fC),p(j.sC),p(j.rC),p(j.eC),p(j.lC),(j.calls/j.passes/j.nodes).toFixed(0),j.solved?'':'FAILED');
  for(const k in t)t[k]+=j[k];
}
const q=x=>(100*x/t.calls).toFixed(1)+'%';
console.log('TOTAL distinct jobs',seen.size,'passes',t.passes,'accepted steps',t.steps,'calls',t.calls,'failed',q(t.fC),'struck',q(t.sC),'refused',q(t.rC),'earlier',q(t.eC),'last',q(t.lC));
console.log('passes: failed',t.fP,'struck',t.sP,'refusedStep',t.rP,'acceptedEarlier',t.eP,'acceptedLast',t.lP);
