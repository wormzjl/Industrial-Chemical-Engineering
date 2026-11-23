const fs=require('fs');const L=fs.readFileSync('tmp/drum-hold/run-'+process.argv[2]+'.log','utf8').split(/\r?\n/);
let main=[],extra=[],ref=0;
for(const l of L){let m;if(l.startsWith('P2TIME main')){m=l.match(/P=([\d.E+-]+) T=([\d.]+)\.\.([\d.]+) startT=([\d.]+) ms=([\d.E+-]+)/);if(m)main.push({P:+m[1],lo:+m[2],hi:+m[3],T:+m[4],ms:+m[5]});}
 else if(l.startsWith('P2TIME extra REFUSED'))ref++;
 else if(l.startsWith('P2TIME extra')){m=l.match(/P0=([\d.E+-]+) Tset=([\d.]+) below_ms=([\d.E+-]+) above_ms=([\d.E+-]+)/);if(m)extra.push({P:+m[1],b:+m[3],a:+m[4]});}}
const sum=(a,f)=>a.reduce((x,r)=>x+f(r),0);
console.log(`main samples ${main.length}, total ${sum(main,r=>r.ms).toFixed(0)} ms, worst ${Math.max(...main.map(r=>r.ms)).toFixed(0)} ms`);
console.log(`extra pairs ${extra.length}, total ${sum(extra,r=>r.a+r.b).toFixed(0)} ms, worst pair ${Math.max(...extra.map(r=>r.a+r.b)).toFixed(0)} ms, refused ${ref}`);
const band=(lo,hi)=>{const e=extra.filter(r=>r.P>=lo&&r.P<hi),m=main.filter(r=>r.P>=lo&&r.P<hi);console.log(`  P0 ${lo/1e3}-${hi/1e3} kPa: main n=${m.length} mean ${(sum(m,r=>r.ms)/Math.max(1,m.length)).toFixed(1)} ms; extra n=${e.length} mean below ${(sum(e,r=>r.b)/Math.max(1,e.length)).toFixed(1)} above ${(sum(e,r=>r.a)/Math.max(1,e.length)).toFixed(1)} ms`);};
band(0,400e3);band(400e3,650e3);band(650e3,2e6);
console.log('slowest main:',main.slice().sort((a,b)=>b.ms-a.ms).slice(0,5).map(r=>`${r.ms.toFixed(0)}ms P=${(r.P/1e3).toFixed(0)} T=${r.lo.toFixed(0)}..${r.hi.toFixed(0)} start=${r.T.toFixed(1)}`).join(' | '));
console.log('slowest extra:',extra.slice().sort((a,b)=>(b.a+b.b)-(a.a+a.b)).slice(0,5).map(r=>`${(r.a+r.b).toFixed(0)}ms P0=${(r.P/1e3).toFixed(0)} below=${r.b.toFixed(0)} above=${r.a.toFixed(0)}`).join(' | '));
