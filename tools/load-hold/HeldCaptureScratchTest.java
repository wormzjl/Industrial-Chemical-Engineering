package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import org.junit.jupiter.api.Test;

/**
 * Tool (tools/load-hold; run as a test, never committed under src): writes a hold gate's capture for
 * {@code HeldIslandCapturesTest} from a copy of a save's {@code data/} folder (a player's hold report unzipped is one).
 *
 * <p>For each case: loads the save, reloads its whole world as a server starts (one synchronous worker, factor 4, separators
 * wired) and runs it to the online tick before the held island's retry, so the other islands have left the inputs the retry
 * reads as they stand then. It keeps the held island, the islands that hold its exchangers' partner sides (their state is the
 * read the retry takes), and the cut desalter of any port node among them (its vessel's registration, its unit's accounts and
 * its live nozzle logs, which its outlet plan reads back to the island's committed tick). The world facts are cut to those
 * islands' devices. It writes that with the save's codec to {@code tmp/hold-gates/fixtures/<name>/} (the core record, and
 * each pack gzipped), runs the whole world through the retry, reloads the capture as the gate does, replays it, and prints
 * both retries' dispatched port plans, exchanger reads, flows and outcome: the capture serves when they agree.
 *
 * <p>Copy it into {@code src/test/java/com/wormzjl/icheme/runtime/fluid/}, edit {@code ALL} or the {@code capture.only}
 * default (the {@code test} task passes no {@code -D}), run {@code ./gradlew test --tests
 * com.wormzjl.icheme.runtime.fluid.HeldCaptureScratchTest --max-workers=4}, read the {@code SCRATCH} lines in
 * {@code build/test-results/test/}, remove the copy, and copy the folder to {@code src/test/resources/fluid/held/<name>/}.
 */
class HeldCaptureScratchTest {
    private static void out(String s){System.out.println("SCRATCH "+s);}
    record Case(String name,String folder,long island){}
    private static final Case[] ALL={new Case("owner-1801","tmp/feed-stop/owner-save/data",1801),new Case("run1-1808","tmp/feed-stop/world-run1/data",1808),
            new Case("report-2056","tmp/hold-2056/data",2056)};
    private static final Case[] CASES=Arrays.stream(ALL).filter(c->System.getProperty("capture.only","owner-1801,run1-1808,report-2056").contains(c.name)).toArray(Case[]::new);

    @Test void capture() throws Exception {
        var time=SimulationTime.of(4);EventPathWorld.time=time;
        try{for(var c:CASES)capture(c,time);}finally{EventPathWorld.time=SimulationTime.ONLINE;}
    }
    private static void capture(Case c,SimulationTime time) throws Exception {
        var model=FluidTestSupport.networkModel().withTime(time);
        var root=Path.of(System.getProperty("user.dir"));
        var loaded=FluidSavedData.read(FluidCheckpointStore.directory(root.resolve(c.folder),Runnable::run,false),key->key.on(model)).orElseThrow();
        var saved=loaded.world().orElseThrow();
        out("== "+c.name+" route="+loaded.route()+" islands="+loaded.checkpoint().islands().size()+" registrations="+saved.active().size()+" desalters="+saved.desalters().keySet());
        var held=loaded.checkpoint().islands().stream().filter(e->e.snapshot().id()==c.island).findFirst().orElseThrow().snapshot();
        out("saved island "+c.island+" clock="+held.clock()+" status="+held.status()+" carried="+held.lastResult().isPresent());
        // The whole world to the tick before the retry.
        var full=new EventPathWorld(1,saved,loaded.checkpoint().islands());full.separators(ElectricStores.Settings.DEFAULT);
        long retry=held.clock().retryAtTick();
        while(full.ledger.onlineTick()<retry-1)full.tick();
        var world=full.ledger.snapshot();
        // The islands kept: the held one and those that hold its exchangers' partner sides.
        var islands=new TreeSet<Long>(List.of(c.island));
        for(long id:full.registry.members(c.island)){var r=world.active().get(id);if(r==null||r.device().heat()==null)continue;
            var partner=full.registry.islands(r.device().heat().partner());
            out("heat side "+id+" partner "+r.device().heat().partner()+" in islands "+partner);islands.addAll(partner);}
        var members=new TreeSet<Long>();for(long i:islands)members.addAll(full.registry.members(i));
        var entries=full.entries().stream().filter(e->islands.contains(e.snapshot().id())).toList();
        for(var e:entries)for(var node:e.snapshot().graph().reservoirs()){var port=DesalterCut.port(node.id());
            if(port!=null&&members.add(port.desalter()))out("desalter "+port.desalter()+" for port node "+node.id()+" ("+port.nozzle()+") of island "+e.snapshot().id());}
        for(var e:entries)out("island "+e.snapshot().id()+" clock="+e.snapshot().clock()+" status="+e.snapshot().status()+" nodes="+e.snapshot().graph().reservoirs().size());
        Map<Long,WorldTopologyLedger.Registration> active=new HashMap<>();world.active().forEach((id,r)->{if(members.contains(id))active.put(id,r);});
        var events=world.events().stream().filter(e->members.containsAll(e.touched())).toList();
        // A cut desalter's nozzle logs as the cut holds them now (the ledger's copy is written at each cycle).
        var desalters=new HashMap<Long,DesalterUnit>();
        for(var d:keep(world.desalters(),members).values())desalters.put(d.id(),new DesalterUnit(d.id(),d.accounts(),d.contents(),
                new DesalterUnit.State(d.state().nextCycle(),d.state().inForce(),d.state().pending(),d.state().sample(),full.cut.logs(d.id()))));
        var cut=new WorldTopologyLedger.Snapshot(world.onlineTick(),world.nextIdentity(),active,events,world.constructed(),world.destroyed(),world.basis(),Map.of(),world.restated(),
                keep(world.columns(),members),keep(world.shafts(),members),keep(world.stores(),members),keep(world.health(),members),world.builds(),keep(world.stills(),members),
                keep(world.converters(),members),keep(world.integrity(),members),desalters,keep(world.buffers(),members));
        out("kept islands "+islands+", registrations "+active.size()+" of "+world.active().size()+", events "+events.size()+" of "+world.events().size()
                +", kinds "+active.values().stream().collect(Collectors.groupingBy(r->r.device().kind(),TreeMap::new,Collectors.counting()))
                +desalters.values().stream().map(d->", desalter "+d.id()+" logs "+d.state().logs().size()).collect(Collectors.joining()));
        var dir=root.resolve("tmp/hold-gates/fixtures/"+c.name);
        if(Files.exists(dir))try(var walk=Files.walk(dir)){for(var p:walk.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}
        var writer=FluidCheckpointStore.directory(dir,Runnable::run,false);
        writer.commit(writer.prepare(new FluidCheckpointCodec.Checkpoint(entries),Optional.of(cut),cut.onlineTick(),key->key.on(model)));
        try(var walk=Files.walk(dir.resolve("icheme_fluid"))){for(var p:walk.filter(f->f.toString().endsWith(".pack")).toList()) {
            var bytes=new ByteArrayOutputStream();try(var gz=new GZIPOutputStream(bytes)){gz.write(Files.readAllBytes(p));}
            out("pack "+p.getFileName()+" "+Files.size(p)+" B, gzipped "+bytes.size()+" B");
            Files.write(Path.of(p+".gz"),bytes.toByteArray());Files.delete(p);}}
        out("core "+Files.size(dir.resolve("icheme_fluid_core.dat"))+" B");
        // The whole world through the retry.
        hook(full,c.island,"FULL");
        while(full.ledger.onlineTick()<retry+2&&full.held.stream().noneMatch(h->h.island()==c.island)&&full.coordinator.observe(c.island).clock().committedTick()==held.clock().committedTick())full.tick();
        var fullFlows=report(full,c.island,"FULL");
        // The capture, reloaded as the gate reads it.
        var core=NbtIo.readCompressed(dir.resolve("icheme_fluid_core.dat"),NbtAccounter.unlimitedHeap()).getCompound("data");
        var packs=new HashMap<Long,byte[]>();
        for(long p:core.getLongArray("Packs"))try(var in=new GZIPInputStream(Files.newInputStream(dir.resolve("icheme_fluid/fluid-"+p+".pack.gz")))){packs.put(p,in.readAllBytes());}
        var again=FluidCheckpointStore.memory(new FluidCheckpointCodec.Image(core,packs)).load(core,key->key.on(model));
        out("reloaded route="+again.route()+" reason="+again.reason()+" islands="+again.checkpoint().islands().stream().map(e->e.snapshot().id()).toList());
        var w=new EventPathWorld(1,again.world().orElseThrow(),again.checkpoint().islands());w.separators(ElectricStores.Settings.DEFAULT);
        hook(w,c.island,"CUT");
        while(w.ledger.onlineTick()<retry+2&&w.held.stream().noneMatch(h->h.island()==c.island)&&w.coordinator.observe(c.island).clock().committedTick()==held.clock().committedTick())w.tick();
        var cutFlows=report(w,c.island,"CUT");
        out("SAME "+c.name+" flows="+Arrays.equals(fullFlows,cutFlows));
    }
    private static double[] report(EventPathWorld w,long island,String label) {
        var after=w.coordinator.observe(island);
        out(label+" retry at "+w.ledger.onlineTick()+": committed="+after.clock().committedTick()+" status="+after.status()+" held="+w.held.stream().filter(h->h.island()==island).toList());
        w.coordinator.metrics(island).ifPresent(m->out(label+" metrics accepted="+m.accepted()+" advance="+m.advance()));
        var flows=after.lastResult().map(r->r.averageMassFlows()).orElse(new double[0]);
        after.lastResult().ifPresent(r->out(label+" result substeps "+r.acceptedSubsteps()+"/"+r.rejectedSubsteps()+" advanced "+r.advancedSeconds()+" s flows "+Arrays.toString(flows)));
        var g=after.graph();
        for(int i=0;i<g.reservoirs().size();i++){var n=g.reservoirs().get(i);var st=n.state();
            out(String.format(Locale.ROOT,"%s node %d id=%d %s z=%.2f T=%.3f P=%.1f mass=%.6g vapour=%.6g liquid=%.6g aqueous=%.6g placeholder=%b",label,i,n.id(),n.kind(),n.elevation(),st.temperature(),st.pressure(),st.mass(),
                    Arrays.stream(st.vaporAmountsView()).sum(),Arrays.stream(st.liquidAmountsView()).sum(),Arrays.stream(st.aqueousAmountsView()).sum(),n.inventory().placeholder()));}
        return flows;
    }
    private static void hook(EventPathWorld w,long island,String label) {
        boolean[] done={false};
        w.beforeSolves=()->{for(var a:w.attempts.entrySet())if(a.getValue().islandId()==island&&!done[0]){done[0]=true;var c=w.commands.get(a.getKey());
            out(label+" dispatch t="+w.ledger.onlineTick()+" slice="+a.getValue().slice()+" seconds="+c.durationSeconds()+" plan="+c.plan()+" decokes="+c.decokes());
            for(var e:c.ports().entrySet()){var t=e.getValue().toString();out(label+" port "+e.getKey()+" "+(t.length()>300?t.substring(0,300):t));}
            for(var e:c.reads().entrySet()){var t=String.valueOf(e.getValue());out(label+" read "+e.getKey()+" "+(t.length()>300?t.substring(0,300):t));}
        }};
    }
    private static <V> Map<Long,V> keep(Map<Long,V> map,Set<Long> members){var kept=new HashMap<Long,V>();map.forEach((k,v)->{if(members.contains(k))kept.put(k,v);});return kept;}
}
