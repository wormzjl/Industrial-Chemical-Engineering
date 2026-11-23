const fs=require('fs');
for(const run of process.argv.slice(2)){
 const L=fs.readFileSync(`tmp/drum-hold/run-${run}.log`,'utf8').split(/\r?\n/).filter(l=>l.startsWith('cost_probe slice'));
 const rows=L.map((l,i)=>{const g=k=>{const m=l.match(new RegExp(k+'=([^ ]+)'));return m?m[1]:'';};return {i,att:+g('attempts'),acc:+g('accepted'),it:+g('newton_iterations'),ms:+g('ms_total'),end:g('end'),sec:g('seconds')};});
 const sum=k=>rows.reduce((a,r)=>a+r[k],0);
 console.log(`run ${run}: ${rows.length} slices, attempts ${sum('att')}, iterations ${sum('it')}, ms ${sum('ms')}; not FULL: ${rows.filter(r=>r.end!=='FULL').map(r=>r.i+':'+r.end).join(' ')}`);
 console.log('  dearest: '+rows.slice().sort((a,b)=>b.ms-a.ms).slice(0,8).map(r=>`#${r.i} ${r.ms}ms att${r.att} it${r.it} ${r.end} ${r.sec}s`).join(' | '));
}
