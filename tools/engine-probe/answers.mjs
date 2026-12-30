// answers.mjs count <label>: per answer, how often it is given on the cases and the jobs, and in how many of them.
// answers.mjs compare <base> <label>...: solved, steps and refused, state calls against <base>'s, model steps stood and refused; each case and job that changed.
import fs from 'fs';
const R='tmp/replay-cases/out/',W='tmp/engine-probe/',what=process.argv[2],labels=process.argv.slice(3);
const jobs=fs.readFileSync('tools/engine-probe/jobs.txt','utf8').trim().split(/\r?\n/).map(l=>l.split(' ')[2]);
/** name -> {answers:{},solved,taken,refused,calls} of one label's cases or jobs; a case's lines stand before its SOLVE line. */
function read(label,kind) {
  const all={};
  if(kind==='cases') {
    let a={};if(!fs.existsSync(R+`all-${label}.txt`))return all;
    for(const l of fs.readFileSync(R+`all-${label}.txt`,'utf8').split(/\r?\n/)) {
      let m=l.match(/^ANSWER (\S+)/);if(m){a[m[1]]=(a[m[1]]??0)+1;continue;}
      m=l.match(/^SOLVE (\S+)\.json (.*)$/);if(!m)continue;
      const s=m[2].match(/solved (\d+)\/(\d+) steps/),c=m[2].match(/(\d+) calls/);all[m[1]]={answers:a,solved:!!s,taken:s?+s[1]:0,refused:s?+s[2]:0,calls:c?+c[1]:0,said:m[2]};a={};
    }
  } else for(const j of jobs) {
    const f=W+`out/${label}-${j}.txt`;if(!fs.existsSync(f))continue;const a={},t=fs.readFileSync(f,'utf8');
    for(const m of t.matchAll(/^ANSWER (\S+)/gm))a[m[1]]=(a[m[1]]??0)+1;
    const r=(t.match(/PROBE RESULT.*/)??[''])[0],s=r.match(/steps=(\d+) refused=(\d+)/),c=r.match(/stateCalls=(\d+)/);
    all[j]={answers:a,solved:!!s&&/: SOLVED /.test(r),taken:s?+s[1]:0,refused:s?+s[2]:0,calls:c?+c[1]:0,said:r.slice(0,160)};
  }
  return all;
}
const NAMES=['startedPumps','shutReversed','openForLevel','liftForLevel','cavitates','flashes','runsDry','openStarved','foldedIterate','openPumping','drainedSeeds','bubbleFlashes','stalled','openFailedRegulators','unstruck','refuted','throttle','failedPass','secondStart','secondStartSolved','model','modelStood','modelRefused'];
if(what==='count')for(const label of labels) {
  const c=read(label,'cases'),j=read(label,'jobs');console.log(`${label}: ${Object.keys(c).length} cases, ${Object.keys(j).length} jobs`);console.log('| Answer | On the cases | In how many | On the jobs | In how many | Where |\n|---|---|---|---|---|---|');
  const of=(a,n)=>[Object.values(a).reduce((s,x)=>s+(x.answers[n]??0),0),Object.entries(a).filter(([,x])=>x.answers[n]).map(([k])=>k)];
  for(const n of NAMES){const [a,ac]=of(c,n),[b,bj]=of(j,n);console.log(`| ${n} | ${a} | ${ac.length} | ${b} | ${bj.length} | ${ac.length+bj.length<=6?[...ac,...bj].join(', '):''} |`);}
}
if(what==='compare') {
  const [base,...rest]=labels;
  for(const kind of ['cases','jobs']) {
    const b=read(base,kind);
    for(const l of rest) {
      const x=read(l,kind),k=Object.keys(x),sum=(a,f)=>k.reduce((s,n)=>s+(f(a[n])??0),0);
      const all=Object.values(b).reduce((s,v)=>s+v.calls,0),now=all+sum(x,v=>v.calls)-sum(b,v=>v.calls);
      console.log(`${l} ${kind}: solved ${k.filter(n=>x[n].solved).length} of ${k.length} run; steps ${sum(b,v=>v.taken)}/${sum(b,v=>v.refused)} > ${sum(x,v=>v.taken)}/${sum(x,v=>v.refused)}; calls over all ${now} (x${(now/all).toFixed(4)}); model stood ${sum(b,v=>v.answers.modelStood)} > ${sum(x,v=>v.answers.modelStood)}, refused ${sum(b,v=>v.answers.modelRefused)} > ${sum(x,v=>v.answers.modelRefused)}`);
      for(const n of k)if(x[n].calls!==b[n].calls||x[n].taken!==b[n].taken||x[n].refused!==b[n].refused||x[n].solved!==b[n].solved)console.log(`   ${n}: ${b[n].taken}/${b[n].refused} > ${x[n].solved?x[n].taken+'/'+x[n].refused:'NOT SOLVED '+x[n].said.slice(0,120)}, calls ${b[n].calls} > ${x[n].calls} (x${(x[n].calls/b[n].calls).toFixed(2)}), model ${b[n].answers.modelStood??0}+${b[n].answers.modelRefused??0} > ${x[n].answers.modelStood??0}+${x[n].answers.modelRefused??0}`);
    }
  }
}
