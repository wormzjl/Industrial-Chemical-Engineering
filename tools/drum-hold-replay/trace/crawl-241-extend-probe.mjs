// Extends the 0.38.1 hold-trace probe in a scratch worktree for the bundled 241 crawl:
// a line per step attempt (the trace water in tank n2, the flows of the dead-end pipes), the per-iteration lines of
// slow converged solves, and the harness's wall budget forwarded from Gradle properties.
// usage: node extend-probe.mjs <scratch worktree root>
import fs from 'node:fs';
const root=process.argv[2];
const hook=root+'/tools/unified-thermo-port-forms/hold-fuzz-bundled/src/NetworkTraceHook.java';
let s=fs.readFileSync(hook,'utf8');
const must=(ok,what)=>{if(!ok)throw new Error('anchor not found: '+what);};
const a1='public static void install(){';
must(s.includes(a1),a1);
s=s.replace(a1,a1+'PassiveIntervalSolver.PROBE_STEP=a->{if(!ARMED||out==null)return;var b=new StringBuilder("  STEP #"+a[0]+" dt="+a[1]+" ok="+a[2]+" "+a[3]+" change="+a[4]);'
  +'if(a[6] instanceof PassiveStepSolver.Result r){var f=r.massFlows();b.append(" flows=").append(java.util.Arrays.toString(f));'
  +'for(int i=0;i<r.inventories().size();i++){var m=r.inventories().get(i).moles();if(m.length>20&&m[20]!=0&&m[20]<1)b.append(" n"+i+"c20="+m[20]);}}'
  +'else if(a[6] instanceof Throwable t)b.append(" ").append(String.valueOf(t.getMessage()),0,Math.min(110,String.valueOf(t.getMessage()).length()));out.println(b);};');
const a2='out.println(String.format(Locale.ROOT,"  CONVERGED dt=%s it=%d norm=%.6e top:",e.dt,iterations,norm)+rows(e,f,5)+watched(e,f));';
must(s.includes(a2),'converged line');
s=s.replace(a2,a2+'if(iterations>=10&&slow++<12){var start=SparseNewton.TRACE_START.get();if(start!=null&&start.length==f.length)out.println(String.format(Locale.ROOT,"    SLOW_START norm=%.6e top:",e.residualNorm(start))+rows(e,start,5));var iters=SparseNewton.TRACE_ITERS.get();if(iters!=null)for(var l:iters)out.println(l);}');
const a3='public static void interval(){';
must(s.includes(a3),a3);
s=s.replace(a3,'static int slow;'+a3+'slow=0;');
fs.writeFileSync(hook,s);
const init=root+'/tools/unified-thermo-port-forms/hold-fuzz-bundled/hold-fuzz.init.gradle';
let g=fs.readFileSync(init,'utf8');
const a4='["holdFuzzTrace":"holdFuzz.trace",';
must(g.includes(a4),a4);
g=g.replace(a4,a4+'"holdFuzzWallNanos":"holdFuzz.wallNanos","holdFuzzSoftNanos":"holdFuzz.softNanos",');
fs.writeFileSync(init,g);
console.log('probe extended');
