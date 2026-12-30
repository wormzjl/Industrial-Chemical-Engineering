package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.ProcessSolveJobs;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.network.ExchangerRelay;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PipeTransfer;
import com.wormzjl.icheme.science.fluid.network.PortPlan;
import com.wormzjl.icheme.science.fluid.network.SolveTally;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Scratch of the 2026-12-30 engine structure review (second look), never committed under src. Loads a saved world's data folder
 * as the reference harness does (tmp/p1-check/harness/Check.java of worktree amine-law-d11efc), takes the first job island
 * ISLAND dispatches, and runs it through today's solver with a sampler on the job's checkpoint:
 * probe=anatomy  one solve, state calls and passes by what became of them;
 * probe=copies   the same job as K disjoint copies in one network (copies=K);
 * probe=steps    one step of each size in sizes=4,1,0.25,...: whether it exists, its cost, its flows.
 * Prints, asserts nothing.
 */
public class Probe {
    static final long ISLAND=Long.getLong("island",0);
    static void out(String s){System.out.println("PROBE "+s);}
    static String f(double v){return String.format(Locale.ROOT,"%.4g",v);}
    static final class Taken extends RuntimeException{Taken(){super(null,null,false,false);}}
    record Job(ProcessSolveJobs.FluidIslandCommand c,List<PassiveIntervalSolver.Result> committed){}

    static Job load() throws Exception {
        var time=SimulationTime.of(4);EventPathWorld.time=time;
        var model=FluidTestSupport.networkModel().withTime(time);
        var folder=Path.of(System.getProperty("data"));
        var store=FluidCheckpointStore.directory(folder,Runnable::run,false);
        var loaded=FluidSavedData.read(store,key->key.on(model)).orElseThrow();
        var saved=loaded.checkpoint().islands().stream().filter(e->e.snapshot().id()==ISLAND).findFirst().orElseThrow().snapshot();
        out("saved island "+ISLAND+" nodes="+saved.graph().reservoirs().size()+" pipes="+saved.graph().pipes().size()+" status="+String.valueOf(saved.status()).replaceAll("[\\r\\n]"," ").replaceAll("(.{200}).*","$1"));
        var w=new EventPathWorld(10000,loaded.world().orElseThrow(),loaded.checkpoint().islands());
        w.separators(ElectricStores.Settings.DEFAULT);w.boilers();w.reactors();w.purifiers();w.storages();
        loaded.world().orElseThrow().heatTransits().forEach(w.coordinator::transit);
        var ops=new ColumnOperation(w.ledger,w.registry,w.coordinator,w.model);ops.solves(new ColumnOperation.Solves(){
            public com.wormzjl.icheme.science.column.v3.V3ColumnInput design(ColumnUnit unit){return null;}
            public boolean submit(long unit,com.wormzjl.icheme.science.plant.column.ColumnSolve.Job job,java.util.function.Consumer<com.wormzjl.icheme.science.plant.column.ColumnSolve.Outcome> done){return false;}});
        w.coordinator.ports(IslandCoordinator.Ports.both(ops,w.units()));ops.refresh();
        // The control boxes' last word: each valve on the law its saved graph has, each quench on its saved total.
        var laws=new HashMap<Long,FlowControl>();var quench=new HashMap<Long,Double>();
        for(var e:loaded.checkpoint().islands()){var g=e.snapshot().graph();for(var q:g.pipes()){if(q.control() instanceof FlowControl.ControlValve v){
            var port=ReactorCut.port(g.reservoirs().get(q.second()).id());
            if(port!=null&&port.nozzle()==ReactorCut.Nozzle.QUENCH)quench.put(port.unit(),v.massTarget());
            if(!PortPlan.COLUMN_SENSOR.equals(v.sensor()))laws.put(q.id(),v);}else if(q.control() instanceof FlowControl.Mover m&&m.targetVolumeFlow()>0)laws.put(q.id(),m);}}
        w.reactors.controlPlans((id,k)->{var total=quench.get(id);var x=ReactorCut.facts(w.registry.registrations().get(id));if(total==null||x==null)return Double.NaN;int n=x.quenchAtSets().length;return n==0?Double.NaN:total/n;});
        w.coordinator.controls(g->{var p=new ArrayList<>(g.pipes());for(int i=0;i<p.size();i++){var v=laws.get(p.get(i).id());if(v!=null&&!(p.get(i).control() instanceof FlowControl.Passive))p.set(i,p.get(i).withControl(v));}return new PassiveNetwork(g.reservoirs(),p,g.scheduledTransfers());});
        var first=new ArrayList<ProcessSolveJobs.FluidIslandCommand>();var committed=new ArrayList<PassiveIntervalSolver.Result>();
        w.beforeSolves=()->{for(var a:w.attempts.entrySet())if(a.getValue().islandId()==ISLAND&&first.isEmpty()&&w.ledger.onlineTick()>=1){
            first.add(w.commands.get(a.getKey()));
            w.coordinator.snapshots().stream().filter(s->s.id()==ISLAND).findFirst().flatMap(IslandCoordinator.Snapshot::lastResult).ifPresent(committed::add);
            throw new Taken();}};
        w.lag=1<<30;
        long start=w.ledger.onlineTick();
        while(first.isEmpty()&&w.ledger.onlineTick()<Math.max(start,1)+400)try{w.tick();}catch(Taken t){break;}
        if(first.isEmpty()){out("no job of island "+ISLAND);System.exit(0);}
        return new Job(first.getFirst(),committed);
    }

    /** Samples the counters at each pass's start; the job's own cap on state calls. */
    static final class Sampler implements Runnable {
        final SolveTally tally;final long cap,before=com.wormzjl.icheme.science.fluid.diagnostics.SolveWork.now();long last=-1;final List<long[]> rows=new ArrayList<>();
        Sampler(SolveTally tally,long cap){this.tally=tally;this.cap=cap;}
        long[] now(){return new long[]{SolverDiagnostics.stepAttempts.sum(),SolverDiagnostics.stateCalls.sum(),tally.failedPasses(),SolverDiagnostics.newtonIterations.sum(),SolverDiagnostics.phasesLeft.sum(),SolverDiagnostics.implicitSolves.sum()};}
        @Override public void run() {
            if(SolverDiagnostics.stateCalls.sum()>cap)throw new IllegalStateException("state-call cap "+cap);
            long p=SolverDiagnostics.activeSetPasses.sum();if(p!=last){last=p;rows.add(now());}
        }
        /** What became of each pass's state calls. */
        String anatomy() {
            rows.add(now());var attempts=SolverDiagnostics.attempts();
            long[] calls=new long[5];int[] count=new int[5];long iterations=0;
            var perAccepted=new ArrayList<Integer>();int inAttempt=0;long before=-1;
            int n=rows.size()-1;int[] kind=new int[n];
            for(int i=0;i<n;i++) {
                long[] a=rows.get(i),b=rows.get(i+1);int attempt=(int)a[0];
                boolean failed=b[2]>a[2],struck=b[4]>a[4],accepted=attempt<attempts.size()&&attempts.get(attempt).accepted();
                boolean lastOfAttempt=i==n-1||rows.get(i+1)[0]!=a[0];
                kind[i]=failed?0:struck?1:!accepted?2:lastOfAttempt?4:3;
                calls[kind[i]]+=b[1]-a[1];count[kind[i]]++;iterations+=b[3]-a[3];
                if(a[0]!=before){if(before>=0&&before<attempts.size()&&attempts.get((int)before).accepted())perAccepted.add(inAttempt);inAttempt=0;before=a[0];}
                inAttempt++;
            }
            if(before>=0&&before<attempts.size()&&attempts.get((int)before).accepted())perAccepted.add(inAttempt);
            long total=0;for(long c:calls)total+=c;long head=rows.isEmpty()?0:rows.get(0)[1];
            String[] names={"failed","struck","refusedStep","acceptedEarlier","acceptedLast"};var t=new StringBuilder("ANATOMY passes="+n+" stateCalls="+total+" beforeFirstPass="+head+" newtonIterations="+iterations);
            for(int k=0;k<5;k++)t.append(' ').append(names[k]).append('=').append(count[k]).append('/').append(calls[k]);
            perAccepted.sort(null);int m=perAccepted.size();
            t.append(" acceptedSteps=").append(m).append(" passesPerAcceptedStep(median,max)=").append(m==0?"-":perAccepted.get(m/2)+","+perAccepted.get(m-1));
            return t.toString();
        }
    }

    /** {@code g} as {@code k} disjoint copies in one network: copy j's ids moved by j times {@code off}. */
    static PassiveNetwork times(PassiveNetwork g,int k,long off) {
        if(!g.scheduledTransfers().isEmpty())throw new IllegalStateException("scheduled transfers: not copied");
        var nodes=new ArrayList<PassiveNetwork.Reservoir>();var pipes=new ArrayList<PassiveNetwork.Pipe>();int n=g.reservoirs().size();
        for(int j=0;j<k;j++) {
            for(var r:g.reservoirs())nodes.add(j==0?r:new PassiveNetwork.Reservoir(r.id()+j*off,r.elevation(),r.state(),r.kind(),r.inventory(),r.water()));
            for(var p:g.pipes())pipes.add(j==0?p:new PassiveNetwork.Pipe(p.id()+j*off,p.first()+j*n,p.second()+j*n,p.sections(),p.control(),p.blockedDirections(),p.filter(),p.firstPort(),p.secondPort(),p.forbiddenDirections(),p.observationPoints(),p.actuatorArea(),p.heat(),p.reactionHeat(),p.crest(),p.nozzle()));
        }
        var ids=new HashSet<Long>();for(var r:nodes)if(!ids.add(r.id()))throw new IllegalStateException("node id twice");
        ids.clear();for(var p:pipes)if(!ids.add(p.id()))throw new IllegalStateException("pipe id twice");
        return new PassiveNetwork(nodes,pipes,List.of());
    }
    static double[] times(double[] a,int k){var b=new double[a.length*k];for(int j=0;j<k;j++)System.arraycopy(a,0,b,j*a.length,a.length);return b;}
    static <T> List<T> times(List<T> a,int k){var b=new ArrayList<T>();for(int j=0;j<k;j++)b.addAll(a);return b;}
    static PassiveIntervalSolver.Result times(PassiveIntervalSolver.Result r,int k,long off) {
        var transfers=new ArrayList<PipeTransfer>();for(int j=0;j<k;j++)for(var t:r.pipeTransfers())transfers.add(new PipeTransfer(t.pipeId()+j*off,t.forward(),t.reverse()));
        return new PassiveIntervalSolver.Result(times(r.graph(),k,off),r.advancedSeconds(),times(r.averageMassFlows(),k),r.acceptedSubsteps(),r.rejectedSubsteps(),r.pumpWorkJoule(),List.of(),r.rejectionReasons(),
                times(r.endpointModes(),k),times(r.endpointHeads(),k),times(r.endpointFlows(),k),transfers,List.of(),Map.of(),List.of());
    }

    public static void main(String[] args) throws Exception {
        var job=load();var c=job.c();var g=c.snapshot();
        int valves=0,movers=0,checks=0,junctions=0,vessels=0;
        for(var p:g.pipes()){if(p.control() instanceof FlowControl.Valve)valves++;else if(p.control() instanceof FlowControl.Mover)movers++;if(p.forbiddenDirections()!=0)checks++;}
        for(var r:g.reservoirs()){if(r.junction())junctions++;else if(r.kind()==PassiveNetwork.NodeKind.RESERVOIR)vessels++;}
        out("job: slice "+f(c.durationSeconds())+" s nodes="+g.reservoirs().size()+" pipes="+g.pipes().size()+" junctions="+junctions+" vessels="+vessels+" valves="+valves+" movers="+movers+" oneWay="+checks
                +" ports="+c.ports().size()+" reads="+c.reads().size()+" planEmpty="+c.plan().empty()+" decokes="+c.decokes().list().size()+" committed="+!job.committed().isEmpty()+" settings "+c.settings());
        String probe=System.getProperty("probe","anatomy");long cap=Long.getLong("cap",6_000_000L);
        double seconds=Double.parseDouble(System.getProperty("seconds",""+c.durationSeconds()));
        SolverDiagnostics.ENABLED=true;
        if(probe.equals("anatomy")||probe.equals("copies")) {
            int k=probe.equals("copies")?Integer.getInteger("copies",2):1;long off=1_000_000_007L;
            var net=k==1?g:times(g,k,off);
            var reads=new HashMap<Long,ExchangerRelay.Read>();var ports=new HashMap<Long,PortPlan>();
            for(int j=0;j<k;j++){long d=j*off;for(var e:c.reads().entrySet())reads.put(e.getKey()+d,e.getValue());
                for(var e:c.ports().entrySet()){var v=e.getValue();ports.put(e.getKey()+d,j==0?v:new PortPlan(v.node()+d,v.valve()+d,v.massTarget(),v.temperature(),v.moles(),v.solids(),v.enthalpy(),v.tags(),v.most(),v.taken(),v.pressure(),v.asked()));}}
            if(k>1&&(!c.plan().empty()||!c.decokes().empty())){out("RESULT copies="+k+": SKIPPED plan or decokes not empty");System.exit(0);}
            var solver=new RetainedSolver();
            if(!job.committed().isEmpty()&&!Boolean.getBoolean("fresh"))solver.committed(k==1?job.committed().getFirst():times(job.committed().getFirst(),k,off));
            run("copies="+k,solver,c,net,seconds,settings(c),cap,reads,ports,k);
        } else if(probe.equals("steps")) {
            double[] reference=null;
            for(var size:System.getProperty("sizes","4,1,0.25,0.0625,0.015625,0.001").split(",")) {
                double dt=Double.parseDouble(size);var solver=new RetainedSolver();
                if(!job.committed().isEmpty()&&!Boolean.getBoolean("fresh"))solver.committed(job.committed().getFirst());
                var r=run("dt="+size,solver,c,g,dt,new PassiveIntervalSolver.Settings(dt,Math.max(dt,c.settings().maximumStep()),1),cap,c.reads(),c.ports(),1);
                if(r==null)continue;
                double[] q=r.endpointFlows();
                if(reference==null){reference=q;continue;}
                // The flows of this size against the first size that passed, weighted by the larger flow.
                double worst=0,sum=0,weight=0;int at=-1;
                for(int e=0;e<q.length;e++){double scale=Math.max(Math.abs(q[e]),Math.abs(reference[e]));if(scale<1e-6)continue;double d=Math.abs(q[e]-reference[e]);sum+=d;weight+=scale;if(d/scale>worst&&scale>1e-3){worst=d/scale;at=e;}}
                out("FLOWS dt="+size+" against first: weighted difference "+f(weight==0?0:sum/weight)+" worst "+f(worst)+" at pipe "+at+(at<0?"":" ("+f(reference[at])+" -> "+f(q[at])+" kg/s)"));
            }
        }
        System.exit(0);
    }
    static PassiveIntervalSolver.Settings settings(ProcessSolveJobs.FluidIslandCommand c) {
        var h=System.getProperty("step");var s=c.settings();
        return h==null?s:new PassiveIntervalSolver.Settings(Math.min(Double.parseDouble(h),s.initialStep()),Double.parseDouble(h),20000);
    }
    static PassiveIntervalSolver.Result run(String label,RetainedSolver solver,ProcessSolveJobs.FluidIslandCommand c,PassiveNetwork net,double seconds,PassiveIntervalSolver.Settings settings,long cap,
                                            Map<Long,ExchangerRelay.Read> reads,Map<Long,PortPlan> ports,int k) {
        SolverDiagnostics.reset();SolverDiagnostics.ENABLED=true;
        var sampler=new Sampler(solver.tally(),cap);long t0=System.nanoTime();
        try {
            var r=solver.solve(c.model(),net,seconds,settings,sampler,reads,ports,c.plan(),c.decokes());
            out("RESULT "+label+": SOLVED "+f(seconds)+" s steps="+r.acceptedSubsteps()+" refused="+r.rejectedSubsteps()+" ms="+(System.nanoTime()-t0)/1_000_000+" work="+(com.wormzjl.icheme.science.fluid.diagnostics.SolveWork.now()-sampler.before)+" "+sampler.anatomy()+" reasons "+r.rejectionReasons());
            if(k>1) {
                // Each copy against the first: they are the same network and should end the same.
                int n=net.reservoirs().size()/k;double worst=0;
                for(int j=1;j<k;j++)for(int i=0;i<n;i++){double a=r.graph().reservoirs().get(i).state().pressure(),b=r.graph().reservoirs().get(j*n+i).state().pressure();worst=Math.max(worst,Math.abs(a-b)/Math.max(a,1));}
                out("COPIES end pressures differ by at most "+f(worst));
            }
            if(Boolean.getBoolean("state")) {
                // The end state as lines, for state-diff.mjs: each node's pressure, temperature, stored amount and energy; each connection's end flow.
                for(var node:r.graph().reservoirs()){double moles=0;for(double m:node.inventory().moles())moles+=m;
                    out("NODE "+label+" "+node.id()+" "+(node.junction()?"fitting":node.fixed()?"fixed":"vessel")+" "+node.state().pressure()+" "+node.state().temperature()+" "+moles+" "+node.inventory().internalEnergy());}
                double[] q=r.endpointFlows();for(int e=0;e<q.length;e++){var p=net.pipes().get(e);out("PIPE "+label+" "+p.id()+" "+q[e]+" "+net.reservoirs().get(p.first()).id()+" "+net.reservoirs().get(p.second()).id()+" "+p.control().getClass().getSimpleName()+(p.heat()==null?"":" heat:"+p.heat().getClass().getSimpleName())+(p.firstPort()==PassiveNetwork.PhasePort.BULK&&p.secondPort()==PassiveNetwork.PhasePort.BULK?"":" ports:"+p.firstPort()+","+p.secondPort()));}
            }
            return r;
        } catch(RuntimeException e) {
            out("RESULT "+label+": FAILED "+e.getClass().getSimpleName()+" "+String.valueOf(e.getMessage()).replaceAll("[\\r\\n]"," ").replaceAll("(.{300}).*","$1")+" ms="+(System.nanoTime()-t0)/1_000_000+" work="+(com.wormzjl.icheme.science.fluid.diagnostics.SolveWork.now()-sampler.before)+" "+sampler.anatomy());
            return null;
        }
    }
}
