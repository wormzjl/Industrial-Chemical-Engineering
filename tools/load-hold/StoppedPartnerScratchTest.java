package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.ProcessSolveJobs;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.ExchangerRelay;
import com.wormzjl.icheme.science.fluid.network.PassiveStepSolver;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.GZIPInputStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import org.junit.jupiter.api.Test;

/** SCRATCH (stopped-partner review): never committed. */
class StoppedPartnerScratchTest {
    private static final Map<Object,com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver.Result> COMMITTED=new IdentityHashMap<>();
    private static void out(String s){System.out.println("SCRATCH "+s);}
    private static InputStream resource(String path){return Objects.requireNonNull(StoppedPartnerScratchTest.class.getResourceAsStream(path),path);}

    @Test void run() throws Exception {
        var time=SimulationTime.of(4);EventPathWorld.time=time;
        try{go(time);}finally{EventPathWorld.time=SimulationTime.ONLINE;PassiveStepSolver.STALL_DEBUG=false;}
    }
    private static void go(SimulationTime time) throws Exception {
        var model=EventPathWorld.timed(FluidTestSupport.networkModel());
        CompoundTag core;
        try(var in=resource("/fluid/held/run1-1808/icheme_fluid_core.dat")){core=NbtIo.readCompressed(in,NbtAccounter.unlimitedHeap()).getCompound("data");}
        var packs=new HashMap<Long,byte[]>();
        for(long pack:core.getLongArray("Packs"))try(var in=new GZIPInputStream(resource("/fluid/held/run1-1808/icheme_fluid/fluid-"+pack+".pack.gz"))){packs.put(pack,in.readAllBytes());}
        var loaded=FluidCheckpointStore.memory(new FluidCheckpointCodec.Image(core,packs)).load(core,key->key.on(model));
        out("capture route="+loaded.route()+" islands="+loaded.checkpoint().islands().stream().map(e->e.snapshot().id()).toList());
        // Case A: the capture as is (1796 present).
        var a=new EventPathWorld(1,loaded.world().orElseThrow(),loaded.checkpoint().islands());a.separators(ElectricStores.Settings.DEFAULT);
        var held=a.coordinator.observe(1808);long retry=held.clock().retryAtTick();
        out("A at "+a.ledger.onlineTick()+" 1808 status="+held.status()+" retry="+retry+" committed="+held.clock().committedTick());
        // The cut without 1796, taken now (the writer's code with islands={1808}).
        var world=a.ledger.snapshot();
        var members=new TreeSet<Long>(a.registry.members(1808));
        for(long id:a.registry.members(1808)){var r=world.active().get(id);if(r!=null&&r.device().heat()!=null)out("heat side "+id+" partner "+r.device().heat().partner()+" in islands "+a.registry.islands(r.device().heat().partner()));}
        var entries=a.entries().stream().filter(e->e.snapshot().id()==1808).toList();
        for(var e:entries)for(var node:e.snapshot().graph().reservoirs()){var port=DesalterCut.port(node.id());if(port!=null)members.add(port.desalter());}
        Map<Long,WorldTopologyLedger.Registration> active=new HashMap<>();world.active().forEach((id,r)->{if(members.contains(id))active.put(id,r);});
        var events=world.events().stream().filter(e->members.containsAll(e.touched())).toList();
        var desalters=new HashMap<Long,DesalterUnit>();
        for(var d:keep(world.desalters(),members).values())desalters.put(d.id(),new DesalterUnit(d.id(),d.accounts(),d.contents(),
                new DesalterUnit.State(d.state().nextCycle(),d.state().inForce(),d.state().pending(),d.state().sample(),a.cut.logs(d.id()))));
        var cut=new WorldTopologyLedger.Snapshot(world.onlineTick(),world.nextIdentity(),active,events,world.constructed(),world.destroyed(),world.basis(),Map.of(),world.restated(),
                keep(world.columns(),members),keep(world.shafts(),members),keep(world.stores(),members),keep(world.health(),members),world.builds(),keep(world.stills(),members),
                keep(world.converters(),members),keep(world.integrity(),members),desalters,keep(world.buffers(),members));
        var dir=Path.of(System.getProperty("user.dir")).resolve("tmp/stopped-partner/cut-1808");
        if(Files.exists(dir))try(var walk=Files.walk(dir)){for(var p:walk.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}
        var writer=FluidCheckpointStore.directory(dir,Runnable::run,false);
        writer.commit(writer.prepare(new FluidCheckpointCodec.Checkpoint(entries),Optional.of(cut),cut.onlineTick(),key->key.on(model)));
        // A: run to the retry, keeping 1808's command.
        var cmdA=runToRetry(a,1808,retry,"A");
        // B: the cut, reloaded, run to the retry.
        var again=FluidSavedData.read(FluidCheckpointStore.directory(dir,Runnable::run,false),key->key.on(model)).orElseThrow();
        out("B route="+again.route()+" islands="+again.checkpoint().islands().stream().map(e->e.snapshot().id()).toList());
        var b=new EventPathWorld(1,again.world().orElseThrow(),again.checkpoint().islands());b.separators(ElectricStores.Settings.DEFAULT);
        var cmdB=runToRetry(b,1808,retry,"B");
        if(cmdA==null||cmdB==null){out("missing command");return;}
        // Re-solves with the stall report on.
        PassiveStepSolver.STALL_DEBUG=true;
        solve("A-again",cmdA,cmdA.reads());
        solve("B-again",cmdB,cmdB.reads());
        // A's job with each coupled read varied, the rest as A.
        for(var e:cmdA.reads().entrySet()){
            var r=e.getValue();if(r.partner()==null||r.ceiling()>0)continue;
            var p=r.partner();var zero=new ExchangerRelay.Partner(p.donor(),p.port(),p.volume(),0,p.law(),p.bath(),p.model(),0,p.particles());
            var still=new ExchangerRelay.Read(zero,false,r.transitDue(),r.partnerSeconds(),r.sitOut(),r.operation(),r.heatRate());
            var stopped=new ExchangerRelay.Read(p,true,r.transitDue(),r.partnerSeconds(),r.sitOut(),r.operation(),r.heatRate());
            var none=new ExchangerRelay.Read(null,true,r.transitDue(),0,0,r.operation(),r.heatRate());
            var noneNoDue=new ExchangerRelay.Read(null,true,0,0,0,r.operation(),r.heatRate());
            var bRead=cmdB.reads().get(e.getKey());
            out("VARY pipe "+e.getKey()+" A read: stopped="+r.stopped()+" due="+r.transitDue()+" m="+p.massFlow()+" | B read: "+(bRead==null?"absent":"partner="+(bRead.partner()!=null)+" stopped="+bRead.stopped()+" due="+bRead.transitDue()+" op="+bRead.operation()));
            for(var v:List.of(Map.entry("still",still),Map.entry("stopped",stopped),Map.entry("none",none),Map.entry("noneNoDue",noneNoDue))){
                var reads=new HashMap<>(cmdA.reads());reads.put(e.getKey(),v.getValue());
                solve("A-"+v.getKey()+"-"+e.getKey(),cmdA,reads);
            }
        }
    }
    private static ProcessSolveJobs.FluidIslandCommand runToRetry(EventPathWorld w,long island,long retry,String label) {
        var first=new ArrayList<ProcessSolveJobs.FluidIslandCommand>();var committed=new ArrayList<com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver.Result>();
        w.beforeSolves=()->{for(var at:w.attempts.entrySet())if(at.getValue().islandId()==island&&first.isEmpty()){
            var c=w.commands.get(at.getKey());first.add(c);
            w.coordinator.observe(island).lastResult().ifPresent(committed::add);
            out(label+" dispatch t="+w.ledger.onlineTick()+" slice="+at.getValue().slice()+" seconds="+c.durationSeconds()+" budget_ms="+c.wallBudgetNanos()/1_000_000);
            for(var e:c.reads().entrySet())out(label+" read "+e.getKey()+" "+String.valueOf(e.getValue()).substring(0,Math.min(400,String.valueOf(e.getValue()).length())));}};
        long base=w.coordinator.observe(island).clock().committedTick();
        while(w.ledger.onlineTick()<=retry+1&&w.held.stream().noneMatch(h->h.island()==island)&&w.coordinator.observe(island).clock().committedTick()==base)w.tick();
        var after=w.coordinator.observe(island);
        out(label+" after t="+w.ledger.onlineTick()+" committed="+after.clock().committedTick()+" status="+after.status()+" held="+w.held.stream().filter(h->h.island()==island).toList());
        after.lastResult().ifPresent(r->out(label+" result substeps "+r.acceptedSubsteps()+"/"+r.rejectedSubsteps()+" advanced "+r.advancedSeconds()+" reasons "+r.rejectionReasons()));
        w.beforeSolves=null;
        if(first.isEmpty())return null;
        var c=first.getFirst();
        if(!committed.isEmpty())COMMITTED.put(c,committed.getFirst());
        return c;
    }
    private static void solve(String label,ProcessSolveJobs.FluidIslandCommand c,Map<Long,ExchangerRelay.Read> reads) {
        out("==== "+label);
        var fresh=new RetainedSolver();var last=COMMITTED.get(c);if(last!=null)fresh.committed(last);
        var cmd=new ProcessSolveJobs.FluidIslandCommand(c.model(),c.snapshot(),c.durationSeconds(),c.settings(),45_000_000_000L,fresh,reads,c.ports(),c.plan(),c.decokes());
        var r=(ProcessSolveJobs.FluidIslandSolveResult)cmd.solve(FluidTestSupport.NEVER);
        out(label+" detail="+r.detail()+" candidate="+r.candidate().isPresent()+r.candidate().map(x->" substeps "+x.acceptedSubsteps()+"/"+x.rejectedSubsteps()+" advanced "+x.advancedSeconds()+" reasons "+x.rejectionReasons()).orElse(""));
    }
    private static <V> Map<Long,V> keep(Map<Long,V> map,Set<Long> members){var kept=new HashMap<Long,V>();map.forEach((k,v)->{if(members.contains(k))kept.put(k,v);});return kept;}
}
