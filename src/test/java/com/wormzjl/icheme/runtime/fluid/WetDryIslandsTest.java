package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator;
import java.util.*;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.NORTH;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A wet island (its list carries water, W3b option A) and a dry one (a list without water) joined and parted, and an edit
 * that keeps an island's lines (it carries the island's junction states onto the replacement's list): the crash of a
 * 0.43.0 world, "Water in a phase of a list without water" thrown from {@code TopologyChange.topology}'s carry, needs a
 * replacement on a dry list carrying states that hold water.
 */
class WetDryIslandsTest {
    private static final String METHANE="Methane",N2=FluidMaterialCatalog.NITROGEN,WATER=CubicPhaseEvaluator.WATER;

    private static FluidDeviceSpec water(double pressure){return new FluidDeviceSpec(1,300,pressure,FluidDeviceSpec.water(EventPathWorld.CATALOG).composition());}
    private static FluidDeviceSpec methane(EventPathWorld w,double pressure) {
        var n=new double[w.model.componentCount()];n[w.model.components().indexOf(N2)]=.5;n[w.model.components().indexOf(METHANE)]=.5;
        return new FluidDeviceSpec(1,300,pressure,n);
    }
    /** Line GPPPRPPR along x at row {@code z}, the generator of {@code feed}; returns the generator. The first tank is at x 4. */
    private static long line(EventPathWorld w,int z,FluidDeviceSpec feed) {
        long generator=w.place(0,0,z,Kind.GENERATOR,NORTH,feed,.05);
        for(int x=1;x<=3;x++)w.place(x,0,z,Kind.PIPE,NORTH,.05);
        w.place(4,0,z,Kind.RESERVOIR,NORTH,.05);for(int x=5;x<=6;x++)w.place(x,0,z,Kind.PIPE,NORTH,.05);w.place(7,0,z,Kind.RESERVOIR,NORTH,.05);
        return generator;
    }
    private static long tank(EventPathWorld w,int z){return w.registry.at(new PhysicalFluidTopology.Position(EventPathWorld.DIM,4,0,z)).orElseThrow().device().id();}
    private static Set<String> list(EventPathWorld w,long device) {
        var model=w.coordinator.model(w.registry.owner(device));var out=new HashSet<>(model.compounds());if(model.wet())out.add(WATER);return out;
    }
    private static Map<Long,PassiveNetwork.Inventory> stock(EventPathWorld w) {
        var out=new TreeMap<Long,PassiveNetwork.Inventory>();
        for(var s:w.coordinator.observe())for(var n:w.onWorld(s).graph().reservoirs())if(n.kind()==PassiveNetwork.NodeKind.RESERVOIR)assertNull(out.put(n.id(),n.inventory()));
        return out;
    }
    /** Whether the island of {@code device} holds water in a vessel (its stock, by its inventory). */
    private static boolean stockHoldsWater(EventPathWorld w,long device) {
        var s=w.onWorld(w.coordinator.observe(w.registry.owner(device)));int water=w.model.componentCount()-1;
        for(var n:s.graph().reservoirs())if(n.kind()==PassiveNetwork.NodeKind.RESERVOIR&&n.inventory().moles()[water]!=0)return true;
        return false;
    }
    /** Whether the island of {@code device} holds water in a junction (its states, by id). */
    private static boolean junctionsHoldWater(EventPathWorld w,long device) {
        var s=w.onWorld(w.coordinator.observe(w.registry.owner(device)));int water=w.model.componentCount()-1;
        for(var n:s.graph().reservoirs())if(n.junction()&&n.state().totals()[water]!=0)return true;
        return false;
    }
    /** The queued edits applied, as the world's tick applies them once their islands have aligned (at most 100 ticks). */
    private static void applied(EventPathWorld w) {
        long limit=w.ledger.onlineTick()+100;
        while(!w.ledger.events().isEmpty()&&w.ledger.onlineTick()<limit)w.tick();
        assertTrue(w.ledger.events().isEmpty(),"every edit applied");
    }
    /** Runs until every island holds a rest certificate (at most {@code ticks} more), then applies the queued edits at once:
     * an island at rest aligns where it stands, so no vessel moves between the edit and the stock read after it. */
    private static void appliedAtRest(EventPathWorld w,long ticks) {
        rest(w,ticks);w.registry.applyPending();assertTrue(w.ledger.events().isEmpty(),"every edit applied");
    }
    private static void rest(EventPathWorld w,long ticks) {
        long limit=w.ledger.onlineTick()+ticks;
        while(w.ledger.onlineTick()<limit&&!w.coordinator.observe().stream().allMatch(s->s.certificate().isPresent()))w.tick();
        for(var s:w.coordinator.observe())assertTrue(s.certificate().isPresent(),"island "+s.id()+" rests: "+s.status());
    }
    private static void remove(EventPathWorld w,long device){w.registry.submit(List.of(new WorldTopologyLedger.Edit(device,null)),w.ledger.nextIdentity(),null);}
    /** A generator's spec edited, as its screen edits it: the island's lines stay, so the replacement carries its states. */
    private static void respecify(EventPathWorld w,long generator,FluidDeviceSpec spec) {
        var r=w.registry.registrations().get(generator);
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(generator,new WorldTopologyLedger.Registration(r.device(),spec,r.revision()+1))),w.ledger.nextIdentity(),null);
    }

    /**
     * The owner's check: a wet rest line (water charged into its tanks) and a dry one (nitrogen and methane) joined by a run
     * and parted again. The join takes the union with water; the parts each keep the water their stock holds; no vessel
     * gains or loses a mole or a joule; every island runs on.
     */
    @Test void aWetIslandAndADryIslandJoinAndPartMovingNoMole() {
        var w=new EventPathWorld();
        long g0=line(w,0,methane(w,3e5)),g4=line(w,4,water(3e5));
        w.runTo(400);remove(w,g0);remove(w,g4);w.runTo(2_400);w.assertKeptUp("the charged lines");rest(w,20_000);
        long a=tank(w,0),b=tank(w,4);
        assertEquals(Set.of(N2,METHANE),list(w,a),"the methane line is dry");
        assertTrue(list(w,b).contains(WATER),"the water line is wet: "+list(w,b));
        var held=stock(w);
        long[] joint=new long[3];for(int z=1;z<=3;z++)joint[z-1]=w.place(2,0,z,Kind.PIPE,NORTH,.05);
        appliedAtRest(w,0);
        assertEquals(w.registry.owner(a),w.registry.owner(b),"one island");
        var union=new HashSet<>(list(w,a));
        assertTrue(union.containsAll(Set.of(N2,METHANE,WATER)),"the join takes the union with water: "+union);
        assertEquals(held,stock(w),"the join moves no mole and no joule of any vessel");
        w.runTo(w.ledger.onlineTick()+400);w.assertKeptUp("the joined lines");rest(w,20_000);
        var joined=stock(w);
        remove(w,joint[1]);appliedAtRest(w,0);
        assertNotEquals(w.registry.owner(a),w.registry.owner(b),"two islands again");
        assertEquals(joined,stock(w),"the parting moves no mole and no joule of any vessel");
        for(long t:List.of(a,b))assertEquals(stockHoldsWater(w,t),list(w,t).contains(WATER),"a part is wet exactly where its stock holds water: "+list(w,t));
        w.runTo(w.ledger.onlineTick()+400);w.assertKeptUp("the parted lines");
    }

    /**
     * Two flowing lines, water and methane, joined while they flow (water reaches the methane side's junctions), parted, and
     * each generator then edited (its screen's edit: the lines stay, the replacement carries the junction states). Every
     * replacement's list holds what its carried states hold.
     */
    @Test void flowingLinesJoinedPartedAndEditedCarryOnlyOntoListsThatHoldThem() {
        var w=new EventPathWorld();
        long[] generators=new long[2];long[] voids=new long[2];
        for(int k=0;k<2;k++) {
            int z=4*k;generators[k]=w.place(0,0,z,Kind.GENERATOR,NORTH,k==0?methane(w,3e5):water(3e5),.05);
            for(int x=1;x<=5;x++)w.place(x,0,z,Kind.PIPE,NORTH,.05);voids[k]=w.place(6,0,z,Kind.VOID,NORTH,.05);
            w.place(3,0,z+1,Kind.PIPE,NORTH,.05);w.place(3,0,z+2,Kind.RESERVOIR,NORTH,.05);
        }
        w.runTo(800);w.assertKeptUp("the flowing lines");
        long[] joint=new long[3];for(int z=1;z<=3;z++)joint[z-1]=w.place(5,0,z,Kind.PIPE,NORTH,.05);
        applied(w);w.runTo(w.ledger.onlineTick()+800);w.assertKeptUp("the joined flowing lines");
        respecify(w,generators[0],methane(w,3.2e5));applied(w);w.runTo(w.ledger.onlineTick()+200);w.assertKeptUp("the joined lines, the methane feed edited");
        remove(w,joint[1]);applied(w);w.runTo(w.ledger.onlineTick()+400);w.assertKeptUp("the parted flowing lines");
        // Same lines: each part carries its junction states onto the list its replacement takes.
        respecify(w,generators[0],methane(w,3e5));applied(w);
        respecify(w,generators[1],methane(w,3e5));applied(w);
        w.runTo(w.ledger.onlineTick()+400);w.assertKeptUp("the parted lines, both feeds methane");
    }

    /**
     * The 0.43.0 crash: a lone generator (water, a placed generator's default) with nothing piped to it, solved once, its
     * spec edited to methane. Its island owns no device but the generator, and the edit keeps its lines, so the replacement
     * carries the generator's old water state: it keeps the old list, water included, and runs on.
     */
    @Test void aLoneWaterGeneratorEditedToMethaneKeepsItsWater() {
        var w=new EventPathWorld();long generator=w.place(0,0,0,Kind.GENERATOR,NORTH,water(2e5),.05);
        w.runTo(60);w.assertKeptUp("the lone generator");
        assertTrue(list(w,generator).contains(WATER),"a water generator's island is wet");
        assertTrue(w.coordinator.observe(w.registry.owner(generator)).lastResult().isPresent(),"solved once: the edit carries its result and states");
        respecify(w,generator,methane(w,2e5));applied(w);
        assertTrue(list(w,generator).containsAll(Set.of(N2,METHANE,WATER)),"the edit keeps the old list and adds the new feed: "+list(w,generator));
        w.runTo(w.ledger.onlineTick()+200);w.assertKeptUp("the lone generator, now methane");
    }

    /** The same edit the other way (a methane generator edited to water): the old state holds methane, so methane stays. */
    @Test void aLoneMethaneGeneratorEditedToWaterKeepsItsMethane() {
        var w=new EventPathWorld();long generator=w.place(0,0,0,Kind.GENERATOR,NORTH,methane(w,2e5),.05);
        w.runTo(60);w.assertKeptUp("the lone generator");
        assertEquals(Set.of(N2,METHANE),list(w,generator),"a methane generator's island is dry");
        assertTrue(w.coordinator.observe(w.registry.owner(generator)).lastResult().isPresent(),"solved once: the edit carries its result and states");
        respecify(w,generator,water(2e5));applied(w);
        assertTrue(list(w,generator).containsAll(Set.of(N2,METHANE,WATER)),"the edit keeps the old list and adds water: "+list(w,generator));
        w.runTo(w.ledger.onlineTick()+200);w.assertKeptUp("the lone generator, now water");
    }

    /**
     * Random builds, breaks and generator edits (water or methane, 2 to 4 bar) on a 6 by 4 grid, 40 seeds of 50 steps, 1 to
     * 200 ticks after each: no topology change throws. Before the fix 71 of 150 such seeds crashed on a lone generator's edit
     * (water onto a list without water, or methane onto a list without methane).
     */
    @Test void randomBuildsBreaksAndGeneratorEditsNeverThrow() {
        for(int seed=1;seed<=40;seed++) {
            var r=new Random(seed);var w=new EventPathWorld();var placed=new LinkedHashMap<Long,int[]>();var generators=new ArrayList<Long>();
            var log=new ArrayList<String>();var taken=new HashSet<String>();
            try {
                for(int step=0;step<50;step++) {
                    int a=r.nextInt(100);
                    if(a<45||placed.size()<4) {
                        int x=r.nextInt(6),z=r.nextInt(4);if(!taken.add(x+","+z))continue;
                        int k=r.nextInt(100);Kind kind=k<60?Kind.PIPE:k<72?Kind.RESERVOIR:k<88?Kind.GENERATOR:Kind.VOID;
                        FluidDeviceSpec spec=kind==Kind.GENERATOR?(r.nextBoolean()?water(2e5+r.nextInt(3)*1e5):methane(w,2e5+r.nextInt(3)*1e5)):null;
                        long id=w.place(x,0,z,kind,NORTH,EventPathWorld.defaultControl(kind),spec,.05);
                        placed.put(id,new int[]{x,z});if(kind==Kind.GENERATOR)generators.add(id);
                        log.add("t"+w.ledger.onlineTick()+" place "+kind+" at "+x+","+z+" id "+id);
                    } else if(a<70) {
                        var ids=new ArrayList<>(placed.keySet());long id=ids.get(r.nextInt(ids.size()));var at=placed.remove(id);taken.remove(at[0]+","+at[1]);generators.remove(id);
                        remove(w,id);log.add("t"+w.ledger.onlineTick()+" remove id "+id);
                    } else if(!generators.isEmpty()) {
                        long id=generators.get(r.nextInt(generators.size()));if(w.registry.registrations().get(id)==null)continue;
                        boolean wet=r.nextBoolean();respecify(w,id,wet?water(2e5+r.nextInt(3)*1e5):methane(w,2e5+r.nextInt(3)*1e5));
                        log.add("t"+w.ledger.onlineTick()+" edit generator id "+id+" to "+(wet?"water":"methane"));
                    }
                    int ticks=1+r.nextInt(r.nextInt(4)==0?200:20);
                    for(int t=0;t<ticks;t++)w.tick();
                }
            } catch(RuntimeException e) {
                throw new AssertionError("seed "+seed+" threw after:\n  "+String.join("\n  ",log),e);
            }
        }
    }

    /**
     * A water line whose water flows through its junctions to voids, no vessel on it: the water is only in the generator and
     * the junctions. The generator edited to methane keeps the lines, so the replacement carries junctions holding water.
     */
    @Test void aWaterLineEditedToMethaneCarriesItsWetJunctions() {
        var w=new EventPathWorld();
        long generator=w.place(0,0,0,Kind.GENERATOR,NORTH,water(3e5),.05);
        for(int x=1;x<=5;x++)w.place(x,0,0,Kind.PIPE,NORTH,.05);w.place(6,0,0,Kind.VOID,NORTH,.05);
        w.place(3,0,1,Kind.PIPE,NORTH,.05);w.place(3,0,2,Kind.VOID,NORTH,.05);
        w.runTo(800);w.assertKeptUp("the water line");
        assertTrue(junctionsHoldWater(w,generator),"water in the junctions");
        respecify(w,generator,methane(w,3e5));applied(w);
        assertTrue(list(w,generator).contains(WATER)||!junctionsHoldWater(w,generator),"a carried junction holding water is on a wet list: "+list(w,generator));
        w.runTo(w.ledger.onlineTick()+400);w.assertKeptUp("the line edited to methane");
    }
}
