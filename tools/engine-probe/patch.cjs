// patch.cjs: a scratch copy of PassiveStepSolver with the surrogate's two hooks (bytes kept, CRLF or LF as found)
const fs=require('fs');const from='src/main/java/com/wormzjl/icheme/science/fluid/network/PassiveStepSolver.java',to='tmp/engine-probe/patch/com/wormzjl/icheme/science/fluid/network/PassiveStepSolver.java';
let s=fs.readFileSync(from,'utf8');const nl=s.includes('\r\n')?'\r\n':'\n';
function before(mark,line){const i=s.indexOf(mark);if(i<0||s.indexOf(mark,i+1)>=0)throw new Error('mark not unique: '+mark);const start=s.lastIndexOf(nl,i)+nl.length;s=s.slice(0,start)+line+nl+s.slice(start);}
before('// A mover the previous point left on its suction limit opens there where this step','        if(!rateOnly)Surrogate.before(this,model,graph,modes,dt,carry.flows());');
before('// The retained last solve keeps its equations and point, not their per-node decode caches','            if(!rateOnly)Surrogate.after(graph,flows,acceptedModes,dt);');
fs.writeFileSync(to,s);console.log('patched',nl==='\r\n'?'CRLF':'LF');
// The start point takes the model's flows and regulating heads on a step's first pass (-Dsur.flows)
{const from2='src/main/java/com/wormzjl/icheme/science/fluid/network/StartSeeds.java',to2='tmp/engine-probe/patch/com/wormzjl/icheme/science/fluid/network/StartSeeds.java';
let t=fs.readFileSync(from2,'utf8');const a='flows[i]=boundaryAllowed(graph,pipe,solver.carry.lawFlows()[i])?solver.carry.lawFlows()[i]:0;heads[i]=solver.carry.heads()[i]/1e5;headSet[i]=true;';
if(t.split(a).length!==2)throw new Error('start point line not unique');
t=t.replace(a,'{double handed=Surrogate.startFlow(i,solver.carry.lawFlows()[i]);flows[i]=boundaryAllowed(graph,pipe,handed)?handed:0;heads[i]=Surrogate.startHead(i,solver.carry.heads()[i])/1e5;headSet[i]=true;}');
fs.writeFileSync(to2,t);console.log('patched StartSeeds');}
