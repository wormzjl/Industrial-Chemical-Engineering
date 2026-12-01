package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.ProcessSolveJobs;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Scratch (tools/load-hold, never committed under src): the column test world's line behind the desalter on motors fed with FE
 * (batch 2026-12-01-fouling-step-cold-restart, MOTOR_FEED_HOLD_REVIEW.md). Loads the held save's data folder from
 * tmp/motor-hold/data, reloads it as FluidWorldAuthority starts (EventPathWorld, one synchronous worker, factor 4, the
 * separators and electric stores wired), runs ticks until island ISLAND dispatches, prints that job's inputs (node states,
 * pipe controls, port plans, reads), its outcome on the real wall budget with the worker's time, and the same job solved
 * under residual-evaluation caps on a fresh solver with the solver counters. Prints, asserts nothing.
 */
class MotorHoldScratchTest {
    static final long ISLAND=Long.getLong("motorhold.island",1597);
    private static void out(String s){System.out.println("SCRATCH "+s);}
    private static String f(double v){return String.format(Locale.ROOT,"%.4g",v);}
    private static final String[] SHOWN={"activeSetPasses","implicitSolves","newtonSolves","newtonIterations","newtonBacktracks","residualEvaluations","jacobianBuilds","luFactorizations","stateCalls","flashCalls","phaseSeeds","phaseRefusals","stepAttempts","stepAttemptsAccepted","equationGateRejections","restIntervals"};
    private static Map<String,Long> sample(){return SolverDiagnostics.sample().counters();}
    private static String diff(Map<String,Long> a,Map<String,Long> b){var t=new StringBuilder();for(var k:SHOWN){Long x=a.get(k),y=b.get(k);if(x==null||y==null)continue;long d=y-x;if(d!=0)t.append(' ').append(k).append('=').append(d);}return t.toString();}

    static void graph(String label,PassiveNetwork g,PassiveIntervalSolver.Result r) {
        for(int n=0;n<g.reservoirs().size();n++){var v=g.reservoirs().get(n);var st=v.state();
            out(label+" node "+n+" id="+v.id()+" "+v.kind()+" z="+f(v.elevation())+" P="+f(st.pressure()/1e3)+"kPa T="+f(st.temperature())+"K m="+f(st.mass())+"kg V="+f(st.volume())+" Vvap="+f(st.vaporVolume())+" Vliq="+f(st.liquidSlotVolume())+" Vaq="+f(st.aqueousSlotVolume()));}
        for(int p=0;p<g.pipes().size();p++){var q=g.pipes().get(p);
            out(label+" pipe "+p+" "+q.first()+"->"+q.second()+" "+q.control()+(q.heat()==null?"":" heat="+q.heat().getClass().getSimpleName())+(r==null?"":" flow="+f(r.averageMassFlows()[p])+" mode="+r.endpointModes().get(p)));}
    }

    @Test void motorHold() throws Exception {
        var time=SimulationTime.of(4);EventPathWorld.time=time;
        var model=FluidTestSupport.networkModel().withTime(time);
        var folder=Path.of(System.getProperty("user.dir"),"tmp","motor-hold","data");
        var store=FluidCheckpointStore.directory(folder,Runnable::run,false);
        var loaded=FluidSavedData.read(store,key->key.on(model)).orElseThrow();
        out("route="+loaded.route()+" reason="+loaded.reason()+" islands="+loaded.checkpoint().islands().size());
        var saved=loaded.checkpoint().islands().stream().filter(e->e.snapshot().id()==ISLAND).findFirst().orElseThrow().snapshot();
        out("saved island "+ISLAND+" clock="+saved.clock()+" status="+saved.status());
        saved.lastResult().ifPresent(r->out("saved last result: advanced "+f(r.advancedSeconds())+" s, substeps "+r.acceptedSubsteps()+"/"+r.rejectedSubsteps()+" reasons "+r.rejectionReasons()));
        graph("saved",saved.graph(),saved.lastResult().orElse(null));

        var w=new EventPathWorld(1,loaded.world().orElseThrow(),loaded.checkpoint().islands());
        w.separators(ElectricStores.Settings.DEFAULT);
        out("reloaded at online tick "+w.ledger.onlineTick());
        var first=new ArrayList<ProcessSolveJobs.FluidIslandCommand>();var committed=new ArrayList<PassiveIntervalSolver.Result>();
        w.beforeSolves=()->{for(var a:w.attempts.entrySet())if(a.getValue().islandId()==ISLAND&&first.isEmpty()){
            first.add(w.commands.get(a.getKey()));
            w.coordinator.snapshots().stream().filter(s->s.id()==ISLAND).findFirst().flatMap(IslandCoordinator.Snapshot::lastResult).ifPresent(committed::add);
            out("dispatch at t="+w.ledger.onlineTick()+" slice "+a.getValue().slice());}};
        SolverDiagnostics.reset();SolverDiagnostics.ENABLED=true;
        long start=w.ledger.onlineTick();
        while(first.isEmpty()&&w.ledger.onlineTick()<start+400)w.tick();
        // The world's own run of that job, on the real wall budget, completed in the tick it was dispatched.
        var after=w.coordinator.snapshots().stream().filter(s->s.id()==ISLAND).findFirst().orElseThrow();
        out("world run: t="+w.ledger.onlineTick()+" committed="+after.clock().committedTick()+" status="+after.status());
        w.coordinator.metrics(ISLAND).ifPresent(m->out("world run metrics "+m));
        for(var h:w.held)out("  HELD "+h);
        if(first.isEmpty()){out("no job of island "+ISLAND);return;}
        var c=first.getFirst();
        out("job: slice "+f(c.durationSeconds())+" s, wall budget "+c.wallBudgetNanos()/1_000_000+" ms, settings "+c.settings());
        out("job reads "+c.reads());
        for(var p:c.ports().entrySet()){var v=p.getValue();
            out("job port "+p.getKey()+" node="+v.node()+" valve="+v.valve()+" massTarget="+f(v.massTarget())+" T="+f(v.temperature())+" moles="+f(Arrays.stream(v.moles()).sum())+" enthalpy="+f(v.enthalpy())+" most="+f(v.most()));}
        out("job plan "+c.plan()+" decokes "+c.decokes());
        graph("job",c.snapshot(),null);

        // The job again on the real budget (the worker's own clock), then under counter caps with no wall clock.
        {var cmd=new ProcessSolveJobs.FluidIslandCommand(c.model(),c.snapshot(),c.durationSeconds(),c.settings(),c.wallBudgetNanos(),freshFrom(committed),c.reads(),c.ports(),c.plan(),c.decokes());
            SolverDiagnostics.reset();var before=sample();
            var r=(ProcessSolveJobs.FluidIslandSolveResult)cmd.solve(FluidTestSupport.NEVER);
            out("real budget: detail="+r.detail()+" worker_ms="+r.workerNanos()/1_000_000+" cpu_ms="+r.workerCpuNanos()/1_000_000+" candidate="+r.candidate().isPresent()+" |"+diff(before,sample()));
            var attempts=SolverDiagnostics.attempts();
            out("  step attempts "+attempts.size()+(attempts.isEmpty()?"":" first "+attempts.subList(0,Math.min(6,attempts.size()))+" last "+attempts.subList(Math.max(0,attempts.size()-6),attempts.size())));}
        // The capped solves (-Dmotorhold.caps=true): the job without a wall clock, at its slice and at one tick.
        if(Boolean.getBoolean("motorhold.caps"))for(double seconds:new double[]{c.durationSeconds(),time.factor()/20.0})for(long cap:new long[]{2_000_000,20_000_000}) {
            var solver=freshFrom(committed);
            SolverDiagnostics.reset();var before=sample();
            Runnable hard=()->{if(SolverDiagnostics.residualEvaluations.sum()>cap)throw new IllegalStateException("residual-evaluation cap "+cap);};
            String label="fresh "+f(seconds)+" s cap "+cap;long t0=System.nanoTime();
            try{var r=solver.solve(c.model(),c.snapshot(),seconds,c.settings(),hard,c.reads(),c.ports(),c.plan(),c.decokes());
                out("  "+label+": ok substeps "+r.acceptedSubsteps()+"/"+r.rejectedSubsteps()+" reasons "+r.rejectionReasons()+" worker_ms="+(System.nanoTime()-t0)/1_000_000+" |"+diff(before,sample()));
                graph("  end",r.graph(),r);}
            catch(RuntimeException e){out("  "+label+": FAILED "+e.getClass().getSimpleName()+" "+String.valueOf(e.getMessage()).replaceAll("(.{400}).*","$1")+" worker_ms="+(System.nanoTime()-t0)/1_000_000+" |"+diff(before,sample()));}
            var attempts=SolverDiagnostics.attempts();
            out("    step attempts "+attempts.size()+(attempts.isEmpty()?"":" first "+attempts.subList(0,Math.min(8,attempts.size()))+" last "+attempts.subList(Math.max(0,attempts.size()-8),attempts.size())));
            if(cap>2_000_000&&seconds!=c.durationSeconds())break;
        }
        // The same job with the desalter's first credit scaled (the account, its rate and its bound together), on the real budget:
        // the passing creative-motor run's first credit was 1698.8 mol at 18.967 kg/s on a 5.6 s slice.
        SolverDiagnostics.ENABLED=false;
        for(double k:new double[]{0.25,1698.8/4008.0,0.6,0.8,1.0})for(double seconds:new double[]{c.durationSeconds(),5.6}) {
            var ports=new java.util.HashMap<Long,com.wormzjl.icheme.science.fluid.network.PortPlan>();
            for(var e:c.ports().entrySet()){var v=e.getValue();
                if(v.node()<0&&v.moles()!=null){var m=v.moles().clone();for(int i=0;i<m.length;i++)m[i]*=k;
                    double most=v.most()*k*c.durationSeconds()/seconds;
                    ports.put(e.getKey(),new com.wormzjl.icheme.science.fluid.network.PortPlan(v.node(),v.valve(),Math.min(v.massTarget()*k,most),v.temperature(),m,v.solids(),v.enthalpy(),v.tags(),most));}
                else ports.put(e.getKey(),v);}
            var cmd=new ProcessSolveJobs.FluidIslandCommand(c.model(),c.snapshot(),seconds,c.settings(),c.wallBudgetNanos(),freshFrom(committed),c.reads(),Map.copyOf(ports),c.plan(),c.decokes());
            var r=(ProcessSolveJobs.FluidIslandSolveResult)cmd.solve(FluidTestSupport.NEVER);
            var gen=ports.values().stream().filter(v->v.node()<0).findFirst().orElseThrow();
            out("credit x"+f(k)+" ("+f(Arrays.stream(gen.moles()).sum())+" mol, target "+f(gen.massTarget())+" kg/s) slice "+f(seconds)+" s: detail="+r.detail()+" worker_ms="+r.workerNanos()/1_000_000+" cpu_ms="+r.workerCpuNanos()/1_000_000+" candidate="+r.candidate().isPresent()
                    +r.candidate().map(x->" substeps "+x.acceptedSubsteps()+"/"+x.rejectedSubsteps()+" valve flow "+f(x.averageMassFlows()[0])+" feed flow "+f(x.averageMassFlows()[10])).orElse(""));
        }
    }
    private static RetainedSolver freshFrom(List<PassiveIntervalSolver.Result> committed){var s=new RetainedSolver();if(!committed.isEmpty())s.committed(committed.getFirst());return s;}
}
