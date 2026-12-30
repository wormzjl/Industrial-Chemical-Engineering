package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.ProcessSolveJobs;
import com.wormzjl.icheme.science.combustion.Decoke;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.network.CrackingCoil;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PortPlan;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Tool (tools/held-job-cases, never committed under src): cuts one solver job out of a save as a text case for
 * {@code HeldJobCasesTest}. It loads the save's {@code data/} folder, starts its world as a server does (factor 4, separators,
 * electric stores, columns and every cut unit wired, every valve, quench and drive on the set its saved network has), takes
 * the job of the named network at its first dispatch, writes it ({@link SolverJobText}), reads the text back and solves both.
 * The case serves only where the two agree to the bit: flows, end states, steps and Newton iterations.
 *
 * <p>Arguments: the {@code data/} folder, the island, the case's file, what it is (one line of text). {@code -Dcap}: the most state
 * calls of a solve. {@code -Dports=<port>=<kg/s>,...}: plans to set in place of the reloaded units'.
 * A plan that reloads as 0, for a unit's logs are not saved, takes its valve's last set in the saved network ({@code PLAN} lines). Prints one {@code CASE} line; exit code 1 where the two solves differ.
 */
public class CutJob {
    /** A cut unit's port nodes have their identities below this; every other node's lie above. */
    private static final long UNIT_PORTS=-(1L<<50);
    private static final class Taken extends RuntimeException {Taken(){super(null,null,false,false);}}
    private static final class Capped extends RuntimeException {Capped(){super("state-call cap",null,false,false);}}

    public static void main(String[] args) throws Exception {
        long island=Long.parseLong(args[1]);var time=SimulationTime.of(4);EventPathWorld.time=time;
        var network=FluidTestSupport.networkModel();var model=network.withTime(time);
        var loaded=FluidSavedData.read(FluidCheckpointStore.directory(Path.of(args[0]),Runnable::run,false),key->key.on(model)).orElseThrow();
        if(loaded.route()!=FluidCheckpointStore.Route.EXACT){System.out.println("CASE "+args[2]+" REFUSED: the save loads "+loaded.route()+": "+loaded.reason());System.exit(2);}
        var committed=new ArrayList<PassiveIntervalSolver.Result>();var job=take(loaded,model,island,committed);
        if(job==null){System.out.println("CASE "+args[2]+" REFUSED: no job of island "+island);System.exit(2);}
        var last=committed.isEmpty()?null:committed.getFirst();
        var ports=new HashMap<>(job.ports());int restored=0;
        // A unit's port without a plan is a unit this tool does not run: its supply would stand still and the job would be another one.
        var unplanned=job.snapshot().reservoirs().stream().map(PassiveNetwork.Reservoir::id).filter(id->id<UNIT_PORTS&&!ports.containsKey(id)).toList();
        if(!unplanned.isEmpty()){System.out.println("CASE "+args[2]+" REFUSED: no plan for unit ports "+unplanned+": wire their unit in take()");System.exit(2);}
        // A unit's logs are not saved, so its plan may come back as 0: the port then takes the set its valve last had in the saved network.
        var was=loaded.checkpoint().islands().stream().map(FluidCheckpointCodec.IslandEntry::snapshot).filter(s->s.id()==island).findFirst().orElseThrow().graph();
        for(var e:job.ports().entrySet())if(e.getValue().massTarget()==0)for(var q:was.pipes())
            if((was.reservoirs().get(q.first()).id()==e.getValue().node()||was.reservoirs().get(q.second()).id()==e.getValue().node())
                    &&q.control() instanceof FlowControl.ControlValve v&&PortPlan.COLUMN_SENSOR.equals(v.sensor())&&v.massTarget()>0) {
                ports.put(e.getKey(),asked(e.getValue(),v.massTarget()));restored++;System.out.println("PLAN port "+e.getKey()+" 0 -> "+v.massTarget()+" kg/s, its valve's last set");
            }
        for(var set:System.getProperty("ports","").split(","))if(!set.isEmpty()){var kv=set.split("=");ports.compute(Long.parseLong(kv[0]),(id,p)->{if(p==null)throw new IllegalArgumentException("No plan of port "+id);
            return asked(p,Double.parseDouble(kv[1]));});}
        // What RetainedSolver does ahead of the solve: a burning side's and a cracking coil's heat go onto their pipes.
        var burnt=Decoke.apply(job.model(),last,job.snapshot(),job.plan(),job.decokes());var graph=CrackingCoil.apply(job.model(),last,burnt.snapshot(),burnt.plan(),()->{}).snapshot();
        var notes=new LinkedHashMap<String,String>();notes.put("what",args[3]);notes.put("from",Path.of(args[0]).toAbsolutePath().normalize().toString().replace('\\','/').replaceAll(".*/worktrees/","").replaceAll("/data$","")+", island "+island);
        var text=SolverJobText.write(new SolverJobText.Job(job.model(),graph,job.durationSeconds(),job.settings(),last,job.reads(),ports),notes);
        var file=Path.of(args[2]);Files.createDirectories(file.toAbsolutePath().getParent());Files.writeString(file,text);
        var original=solve(()->{var s=new RetainedSolver();s.committed(last);return s.solve(job.model(),job.snapshot(),job.durationSeconds(),job.settings(),CutJob::cap,job.reads(),ports,job.plan(),job.decokes());});
        var c=SolverJobText.read(text,network);
        var again=solve(()->{var s=new RetainedSolver();s.committed(c.committed());return s.solve(c.model(),c.network(),c.seconds(),c.settings(),CutJob::cap,c.reads(),c.ports());});
        String differ=differ(original,again);
        System.out.println("CASE "+file.getFileName()+" nodes "+graph.reservoirs().size()+" "+text.length()/1000+" kB, reactions "+(job.plan().empty()?"none":"left out")+", plans restored "+restored+" | "+(differ==null?"SAME":"DIFFERS "+differ)+" | "+original+" | "+again);
        System.exit(differ==null?0:1);
    }
    private static PortPlan asked(PortPlan p,double kgPerSecond) {
        return new PortPlan(p.node(),p.valve(),kgPerSecond,p.temperature(),p.moles(),p.solids(),p.enthalpy(),p.tags(),p.most(),p.taken(),p.pressure(),p.asked());
    }
    private static void cap(){if(SolverDiagnostics.stateCalls.sum()>Long.getLong("cap",3_000_000L))throw new Capped();}
    private interface Solve{PassiveIntervalSolver.Result run();}
    private record Outcome(PassiveIntervalSolver.Result result,String failure,long calls,long iterations) {
        @Override public String toString(){return (result==null?"FAILED "+failure:result.acceptedSubsteps()+"/"+result.rejectedSubsteps()+" steps")+" "+iterations+" iterations "+calls+" calls";}
    }
    private static Outcome solve(Solve solve) {
        SolverDiagnostics.reset();SolverDiagnostics.ENABLED=true;
        try{var r=solve.run();return new Outcome(r,null,SolverDiagnostics.stateCalls.sum(),iterations());}
        catch(RuntimeException e){return new Outcome(null,String.valueOf(e.getMessage()).replaceAll("(.{160}).*","$1"),SolverDiagnostics.stateCalls.sum(),iterations());}
    }
    private static long iterations(){return SolverDiagnostics.sample().counters().get("newtonIterations");}
    /** What differs, null for nothing. */
    private static String differ(Outcome a,Outcome b) {
        if(a.result==null||b.result==null)return a.result==b.result&&a.failure.equals(b.failure)&&a.iterations==b.iterations?null:"outcome";
        // Not the state calls: they count what a cache already held (0.5 % apart between two solves of one job).
        if(a.iterations!=b.iterations||a.result.acceptedSubsteps()!=b.result.acceptedSubsteps()||a.result.rejectedSubsteps()!=b.result.rejectedSubsteps())return "steps or iterations";
        if(!Arrays.equals(a.result.averageMassFlows(),b.result.averageMassFlows())||!Arrays.equals(a.result.endpointFlows(),b.result.endpointFlows()))return "flows";
        for(int n=0;n<a.result.graph().reservoirs().size();n++) {
            var x=a.result.graph().reservoirs().get(n);var y=b.result.graph().reservoirs().get(n);
            if(x.state().pressure()!=y.state().pressure()||x.state().temperature()!=y.state().temperature()||!Arrays.equals(x.inventory().moles(),y.inventory().moles()))return "node "+n;
        }
        return null;
    }
    /** The first job of {@code island} in the reloaded world, null for none within 400 ticks. The other islands' jobs are left in flight. */
    private static ProcessSolveJobs.FluidIslandCommand take(FluidSavedData loaded,com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics model,long island,List<PassiveIntervalSolver.Result> committed) {
        var w=new EventPathWorld(10000,loaded.world().orElseThrow(),loaded.checkpoint().islands());
        w.separators(ElectricStores.Settings.DEFAULT);w.boilers();w.reactors();w.purifiers();w.storages();loaded.world().orElseThrow().heatTransits().forEach(w.coordinator::transit);
        var columns=new ColumnOperation(w.ledger,w.registry,w.coordinator,w.model);
        columns.solves(new ColumnOperation.Solves(){
            public com.wormzjl.icheme.science.column.v3.V3ColumnInput design(ColumnUnit unit){return null;}
            public boolean submit(long unit,com.wormzjl.icheme.science.plant.column.ColumnSolve.Job job,java.util.function.Consumer<com.wormzjl.icheme.science.plant.column.ColumnSolve.Outcome> done){return false;}});
        w.coordinator.ports(IslandCoordinator.Ports.both(columns,w.units()));columns.refresh();
        // The control boxes are not reloaded: each valve and drive keeps the law its saved network has, each quench its saved total.
        var laws=new HashMap<Long,FlowControl>();var quench=new HashMap<Long,Double>();
        for(var e:loaded.checkpoint().islands()){var g=e.snapshot().graph();for(var q:g.pipes()) {
            if(q.control() instanceof FlowControl.ControlValve v) {
                var port=ReactorCut.port(g.reservoirs().get(q.second()).id());if(port!=null&&port.nozzle()==ReactorCut.Nozzle.QUENCH)quench.put(port.unit(),v.massTarget());
                if(!PortPlan.COLUMN_SENSOR.equals(v.sensor()))laws.put(q.id(),v);
            } else if(q.control() instanceof FlowControl.Mover m&&m.targetVolumeFlow()>0)laws.put(q.id(),m);
        }}
        w.reactors.controlPlans((id,k)->{var total=quench.get(id);var x=ReactorCut.facts(w.registry.registrations().get(id));if(total==null||x==null)return Double.NaN;int n=x.quenchAtSets().length;return n==0?Double.NaN:total/n;});
        w.coordinator.controls(g->{var p=new ArrayList<>(g.pipes());for(int i=0;i<p.size();i++){var v=laws.get(p.get(i).id());if(v!=null&&!(p.get(i).control() instanceof FlowControl.Passive))p.set(i,p.get(i).withControl(v));}return new PassiveNetwork(g.reservoirs(),p,g.scheduledTransfers());});
        var taken=new ArrayList<ProcessSolveJobs.FluidIslandCommand>();w.lag=Boolean.getBoolean("others")?0:1<<30;
        w.beforeSolves=()->{for(var a:w.attempts.entrySet())if(a.getValue().islandId()==island) {
            taken.add(w.commands.get(a.getKey()));w.coordinator.snapshots().stream().filter(s->s.id()==island).findFirst().flatMap(IslandCoordinator.Snapshot::lastResult).ifPresent(committed::add);throw new Taken();}};
        long end=w.ledger.onlineTick()+Long.getLong("ticks",400);
        try{while(w.ledger.onlineTick()<end)w.tick();}catch(Taken t){return taken.getFirst();}
        return null;
    }
}
