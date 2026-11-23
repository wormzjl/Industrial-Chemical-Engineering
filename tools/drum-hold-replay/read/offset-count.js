const {execSync}=require('child_process');
for(const run of process.argv.slice(2)){
 const rows=execSync(`node tmp/drum-hold/furnace-table.js tmp/drum-hold/run-${run}.log`,{maxBuffer:1e8}).toString().split('\n').filter(l=>/^\d+ \|/.test(l)).map(l=>l.split('|').map(x=>x.trim()));
 let n=0,off=[];for(const r of rows){if(!(+r[1]>1))continue;n++;const t=+r[4].split(' ')[1];if(Math.abs(t-638.15)>0.05)off.push(r[0]+':'+t.toFixed(2)+'('+r[2].split(' ')[3]+'MW)');}
 console.log(`run ${run}: first coil's outlet off by more than 0.05 K in ${off.length} of ${n} flowing slices: ${off.slice(0,14).join(' ')}`);
}
