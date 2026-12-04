package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.ProcessSolveJobs;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Scratch (tools/load-hold, never committed under src): the owner's client save where an island held on a round deadline
 * for ever (batch 2026-12-04-test-world-pump-control, FEED_STOP_REVIEW.md). Loads a copy of the save's data folder from
 * tmp/feed-stop/owner-save/data, names every saved island that reads HELD, reloads the world (EventPathWorld, one synchronous
 * worker, factor 4), runs ticks until the held island (or -Downerhold.island) dispatches, and solves that job again with no
 * practical wall limit (60 s) on its slice and on one tick, printing the worker's wall and CPU time, the substeps and the
 * solver counters. Prints, asserts nothing.
 */
class OwnerHoldScratchTest {
    private static void out(String s){System.out.println("SCRATCH "+s);}
    private static String f(double v){return String.format(Locale.ROOT,"%.4g",v);}
    private static final String[] SHOWN={"newtonSolves","newtonIterations","newtonBacktracks","residualEvaluations","jacobianBuilds","luFactorizations","stateCalls","flashCalls","stepAttempts","stepAttemptsAccepted"};
    private static Map<String,Long> sample(){return SolverDiagnostics.sample().counters();}
    private static String diff(Map<String,Long> a,Map<String,Long> b){var t=new StringBuilder();for(var k:SHOWN){Long x=a.get(k),y=b.get(k);if(x==null||y==null)continue;long d=y-x;if(d!=0)t.append(' ').append(k).append('=').append(d);}return t.toString();}

    @Test void ownerHold() throws Exception {
        var time=SimulationTime.of(4);EventPathWorld.time=time;
        var model=FluidTestSupport.networkModel().withTime(time);
        var folder=Path.of(System.getProperty("user.dir"),"tmp","feed-stop","owner-save","data");
        var store=FluidCheckpointStore.directory(folder,Runnable::run,false);
        var loaded=FluidSavedData.read(store,key->key.on(model)).orElseThrow();
        out("route="+loaded.route()+" reason="+loaded.reason()+" islands="+loaded.checkpoint().islands().size());
        long island=Long.getLong("ownerhold.island",-1);
        for(var e:loaded.checkpoint().islands()){var s=e.snapshot();
            if(s.status().startsWith("HELD")||s.id()==island){
                out("saved island "+s.id()+" reservoirs="+s.graph().reservoirs().size()+" pipes="+s.graph().pipes().size()+" clock="+s.clock()+" status="+s.status()+" carried="+s.lastResult().isPresent());
                if(island<0)island=s.id();}}
        if(island<0){out("no held island in the save");return;}
        final long target=island;
        var w=new EventPathWorld(1,loaded.world().orElseThrow(),loaded.checkpoint().islands());
        w.separators(ElectricStores.Settings.DEFAULT);
        out("reloaded at online tick "+w.ledger.onlineTick()+", target island "+target);
        var first=new ArrayList<ProcessSolveJobs.FluidIslandCommand>();var committed=new ArrayList<PassiveIntervalSolver.Result>();
        w.beforeSolves=()->{for(var a:w.attempts.entrySet())if(a.getValue().islandId()==target&&first.isEmpty()){
            first.add(w.commands.get(a.getKey()));
            w.coordinator.snapshots().stream().filter(s->s.id()==target).findFirst().flatMap(IslandCoordinator.Snapshot::lastResult).ifPresent(committed::add);
            out("dispatch at t="+w.ledger.onlineTick()+" slice "+a.getValue().slice());}};
        long start=w.ledger.onlineTick();
        while(first.isEmpty()&&w.ledger.onlineTick()<start+4000)w.tick();
        if(first.isEmpty()){out("no job of island "+target+" in 4000 ticks");return;}
        var after=w.coordinator.snapshots().stream().filter(s->s.id()==target).findFirst().orElseThrow();
        out("world run: committed="+after.clock().committedTick()+" status="+after.status());
        w.coordinator.metrics(target).ifPresent(m->out("world run metrics "+m));
        var c=first.getFirst();
        out("job: slice "+f(c.durationSeconds())+" s, budget "+c.wallBudgetNanos()/1_000_000+" ms, committed interval "+!committed.isEmpty());
        SolverDiagnostics.reset();SolverDiagnostics.ENABLED=true;
        for(double seconds:new double[]{c.durationSeconds(),time.factor()/20.0})for(int rep=0;rep<2;rep++) {
            var solver=new RetainedSolver();if(!committed.isEmpty())solver.committed(committed.getFirst());
            var cmd=new ProcessSolveJobs.FluidIslandCommand(c.model(),c.snapshot(),seconds,c.settings(),60_000_000_000L,solver,c.reads(),c.ports(),c.plan(),c.decokes());
            var before=sample();
            var r=(ProcessSolveJobs.FluidIslandSolveResult)cmd.solve(FluidTestSupport.NEVER);
            out("solve "+f(seconds)+" s (run "+rep+"): detail="+r.detail()+" worker_ms="+r.workerNanos()/1_000_000+" cpu_ms="+r.workerCpuNanos()/1_000_000+" candidate="+r.candidate().isPresent()
                    +r.candidate().map(x->" substeps "+x.acceptedSubsteps()+"/"+x.rejectedSubsteps()+" reasons "+x.rejectionReasons()).orElse("")+" |"+diff(before,sample()));
        }
    }
}
