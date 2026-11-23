const {execSync}=require('child_process');
for(const run of process.argv.slice(2)){
 const out=execSync(`node tmp/drum-hold/furnace-table.js tmp/drum-hold/run-${run}.log`,{maxBuffer:1e8}).toString().split('\n');
 const rows=out.filter(l=>/^\d+ \|/.test(l)).map(l=>l.split('|').map(x=>x.trim()));
 const stat=(f,name)=>{let lo=1e9,hi=-1e9,wl,wh,n=0,dev=0;for(const r of rows){if(!f(r))continue;const t1=+r[4].split(' ')[1];const e21=r[6].split(' ');const t2=+e21[e21.length-1];for(const [t,w] of [[t1,'e19'],[t2,'e21']]){if(!(t>0))continue;n++;dev=Math.max(dev,Math.abs(t-638.15));if(t<lo){lo=t;wl=r[0]+w;}if(t>hi){hi=t;wh=r[0]+w;}}}console.log(`run ${run} ${name}: n=${n} min ${lo} (${wl}) max ${hi} (${wh}) worst |T-638.15| ${dev.toFixed(2)}`);};
 stat(r=>+r[1]>1,'port flowing');
 stat(r=>+r[1]>100,'port above 100 kg/s');
 const flowing=rows.filter(r=>+r[1]>1);console.log(`run ${run}: port flows in slices ${flowing[0]&&flowing[0][0]}..${flowing.length&&flowing[flowing.length-1][0]} (${flowing.length} slices)`);
}
