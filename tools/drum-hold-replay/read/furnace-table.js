// Tabulates furnace_probe lines: node tmp/drum-hold/furnace-table.js <log> [from] [to]
const fs=require('fs');const log=fs.readFileSync(process.argv[2],'latin1').split(/\r?\n/);const from=+(process.argv[3]||0),to=+(process.argv[4]||1e9);
console.log('slice | qport | e19: q firing limit heatMW capMW | inT | out P(kPa) T | out_start P T | e21: q firing heatMW outP outT | n12 P T | n9 P T | pump speed | valve target');
for(const l of log){if(!l.startsWith('furnace_probe'))continue;const s=+/slice=(\d+)/.exec(l)[1];if(s<from||s>to)continue;
  const parts=l.split(' | ');const coil=(tag)=>{const p=parts.find(x=>x.startsWith(tag+' FiredCoil'));if(!p)return null;
    const f=+/firing=([0-9.eE+-]+)/.exec(p)[1],lim=+/limit=([0-9.eE+-]+)/.exec(p)[1],duty=+/duty=([0-9.eE+-]+)/.exec(p)[1],q=+/ q=([0-9.eE+-]+)/.exec(p)[1],h=+/heat_W=([0-9.eE+-]+)/.exec(p)[1];
    const st=(name)=>{const m=new RegExp(name+'[[] P=([0-9.eE+-]+) T=([0-9.eE+-]+)').exec(p);return [(+m[1]/1000).toFixed(1),(+m[2]).toFixed(2)];};
    return {f,lim,duty,q,h,i:st(' in'),o:st(' out'),o0:st('out_start')};};
  const a=coil('e19'),b=coil('e21');const node=(n)=>{const p=parts.find(x=>x.startsWith('n'+n+' '));const m=/P=([0-9.eE+-]+) T=([0-9.eE+-]+)/.exec(p);return (m[1]/1000).toFixed(1)+' '+(+m[2]).toFixed(2);};
  const tail=parts[parts.length-1];const qp=+/q_port=([0-9.eE+-]+)/.exec(tail)[1],sp=+/speed=([0-9.eE+-]+)/.exec(tail)[1],mt=/massTarget=([0-9.eE+-]+)/.exec(tail),src=/valve=ControlValve\[source=([A-Z_]+)/.exec(tail);
  console.log(s+' | '+qp.toFixed(1)+' | '+a.q.toFixed(1)+' '+a.f.toFixed(3)+' '+a.lim.toFixed(3)+' '+(a.h/1e6).toFixed(2)+' '+(a.duty*a.lim/1e6).toFixed(2)+' | '+a.i[1]+' | '+a.o[0]+' '+a.o[1]+' | '+a.o0[0]+' '+a.o0[1]+' | '+b.q.toFixed(1)+' '+b.f.toFixed(3)+' '+(b.h/1e6).toFixed(2)+' '+b.o[0]+' '+b.o[1]+' | '+node(12)+' | '+node(9)+' | '+sp.toFixed(3)+' | '+(src?src[1]:'?')+' '+(mt?(+mt[1]).toFixed(1):''));}
