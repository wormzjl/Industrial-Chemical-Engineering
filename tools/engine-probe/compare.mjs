// compare.mjs <base label> <label>...: passes and state calls per distinct job, one column pair per label
import fs from 'fs';
const labels=process.argv.slice(2),data={};
for(const l of labels)for(const line of fs.readFileSync(`tmp/engine-probe/res/${l}.txt`,'utf8').split(/\r?\n/)){
  const m=line.match(/^\S+ [a-z0-9]+-(\S+): PROBE RESULT.*?(SOLVED|FAILED)/);if(!m)continue;const a=line.match(/passes=(\d+) stateCalls=(\d+)/),b=line.match(/ failed=(\d+)\//);
  (data[m[1]]??={})[l]={ok:m[2]==='SOLVED',passes:a?+a[1]:0,calls:a?+a[2]:0,failed:b?+b[1]:0};
}
const seen=new Set(),tot=Object.fromEntries(labels.map(l=>[l,{passes:0,calls:0,failed:0}]));
console.log('job | '+labels.map(l=>`${l} passes/failed/calls`).join(' | '));
for(const [job,d] of Object.entries(data).sort()){
  const b=d[labels[0]];if(!b||!b.ok)continue;const key=job.replace(/^[^_]*_/,'')+','+b.passes+','+b.calls;if(seen.has(key))continue;seen.add(key);
  console.log(job+' | '+labels.map(l=>d[l]?`${d[l].ok?'':'FAILED '}${d[l].passes}/${d[l].failed}/${d[l].calls}`:'-').join(' | '));
  for(const l of labels)if(d[l]){tot[l].passes+=d[l].passes;tot[l].calls+=d[l].calls;tot[l].failed+=d[l].failed;}
}
console.log('TOTAL '+seen.size+' jobs | '+labels.map(l=>`${tot[l].passes}/${tot[l].failed}/${tot[l].calls}`).join(' | '));
