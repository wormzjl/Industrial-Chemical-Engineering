package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WorldTopologyLedgerTest {
    /** The models a decoded topology reads its pending recoveries with: none of these ledgers has one. */
    private static final java.util.function.Function<FluidCheckpointCodec.PackageKey,FluidThermodynamics> NO_RECOVERIES=key->{throw new AssertionError("no pending recovery to read");};
    /** The queued events a batch may take, in queue order: those that meet no earlier queued event (identities and
     * positions), as PhysicalRegistry decides from the footprints. */
    private static List<WorldTopologyLedger.Event> ready(WorldTopologyLedger ledger) {
        var earlierIds=new HashSet<Long>();var earlierPositions=new HashSet<PhysicalFluidTopology.Position>();var ready=new ArrayList<WorldTopologyLedger.Event>();
        for(var footprint:ledger.footprints()) {
            if(!footprint.meets(earlierIds,earlierPositions))ready.add(footprint.event());
            earlierIds.addAll(footprint.ids());earlierPositions.addAll(footprint.positions());
        }
        return ready;
    }
    /** Stages the first queued event alone. */
    private static WorldTopologyLedger.Prepared applyFirst(WorldTopologyLedger ledger,Collection<PassiveNetwork.Reservoir> additions,Collection<PassiveNetwork.Reservoir> removals,double[] weights,long nextIdentity) {
        return ledger.applyBatch(List.of(ledger.events().getFirst().id()),additions,removals,weights,nextIdentity);
    }
    private WorldTopologyLedger.Registration at(long id,int x) {
        var old=record(id,Kind.PIPE);var d=old.device();return new WorldTopologyLedger.Registration(PhysicalFluidTopology.Device.builder(id,new PhysicalFluidTopology.Position("minecraft:overworld",x,12,0),d.kind(),d.facing(),d.geometry(),d.control()).build(),old.spec(),0);
    }
    @Test void independentLaterEventCanCommitWithoutAdvancingTheBlockedEventsTimestamp() {
        var ledger=new WorldTopologyLedger(WorldTopologyLedger.Snapshot.empty());ledger.tick();
        var first=ledger.queue(List.of(new WorldTopologyLedger.Edit(1,at(1,0))),Set.of(1L),2);ledger.commit(first);ledger.tick();
        var second=ledger.queue(List.of(new WorldTopologyLedger.Edit(2,at(2,20))),Set.of(2L),3);ledger.commit(second);
        assertEquals(List.of(first.event(),second.event()),ready(ledger));
        var applied=ledger.applyBatch(List.of(second.event().id()),List.of(),List.of(),new double[com.wormzjl.icheme.science.material.MaterialTestBasis.NETWORK+1],3);ledger.commit(applied);
        assertEquals(Set.of(2L),ledger.active().keySet());assertEquals(List.of(first.event()),ledger.snapshot().events());assertEquals(1,ledger.snapshot().events().getFirst().tick());
        var saved=ledger.snapshot();var restored=new WorldTopologyLedger(FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(saved),saved.onlineTick(),NO_RECOVERIES));
        assertEquals(Set.of(1L,2L),restored.latest().keySet());restored.commit(applyFirst(restored,List.of(),List.of(),new double[com.wormzjl.icheme.science.material.MaterialTestBasis.NETWORK+1],3));assertEquals(Set.of(1L,2L),restored.active().keySet());
        assertThrows(IllegalStateException.class,()->ledger.commit(applied));
    }
    /** The version moves with the registrations alone, so what a reader derived from them stands through queued events and bookings (batch 2026-12-23-codebase-optimization). */
    @Test void theVersionMovesOnlyWhenAnEventIsApplied() {
        var ledger=new WorldTopologyLedger(WorldTopologyLedger.Snapshot.empty());ledger.tick();long version=ledger.version();
        double[] weights=new double[com.wormzjl.icheme.science.material.MaterialTestBasis.NETWORK+1];
        ledger.commit(ledger.queue(List.of(new WorldTopologyLedger.Edit(1,at(1,0))),Set.of(1L),2));ledger.reserve(1);
        double[] minted=new double[ledger.snapshot().constructed().moles().length];minted[0]=1;ledger.minted(minted);
        assertTrue(ledger.active().isEmpty());assertEquals(version,ledger.version());
        ledger.commit(applyFirst(ledger,List.of(),List.of(),weights,3));
        assertEquals(Set.of(1L),ledger.active().keySet());assertNotEquals(version,ledger.version());
    }
    @Test void sharedIslandDependenciesAndRemovalReplacementPositionsCannotBeReordered() {
        var ledger=new WorldTopologyLedger(new WorldTopologyLedger.Snapshot(0,3,Map.of(1L,at(1,0),2L,at(2,20)),List.of(),WorldTopologyLedger.MaterialTotal.empty(),WorldTopologyLedger.MaterialTotal.empty(),current()));
        var remove=ledger.queue(List.of(new WorldTopologyLedger.Edit(1,null)),Set.of(1L),3);ledger.commit(remove);
        var replacement=ledger.queue(List.of(new WorldTopologyLedger.Edit(3,at(3,0))),Set.of(3L),4);ledger.commit(replacement);
        assertEquals(List.of(remove.event()),ready(ledger));assertThrows(IllegalStateException.class,()->ledger.applyBatch(List.of(replacement.event().id()),List.of(),List.of(),new double[com.wormzjl.icheme.science.material.MaterialTestBasis.NETWORK+1],4));
        ledger.commit(applyFirst(ledger,List.of(),List.of(),new double[com.wormzjl.icheme.science.material.MaterialTestBasis.NETWORK+1],4));assertEquals(List.of(replacement.event()),ready(ledger));ledger.commit(applyFirst(ledger,List.of(),List.of(),new double[com.wormzjl.icheme.science.material.MaterialTestBasis.NETWORK+1],4));
        var a=ledger.queue(List.of(new WorldTopologyLedger.Edit(2,null)),Set.of(2L,3L),4);ledger.commit(a);
        var b=ledger.queue(List.of(new WorldTopologyLedger.Edit(3,null)),Set.of(3L),4);ledger.commit(b);
        assertEquals(List.of(a.event()),ready(ledger));assertThrows(IllegalStateException.class,()->ledger.applyBatch(List.of(b.event().id()),List.of(),List.of(),new double[com.wormzjl.icheme.science.material.MaterialTestBasis.NETWORK+1],4));
    }
    private WorldTopologyLedger.Registration record(long id,Kind kind) {
        var device=PhysicalFluidTopology.Device.builder(id,new PhysicalFluidTopology.Position("minecraft:overworld",0,12,0),com.wormzjl.icheme.fluid.support.FluidTestSupport.mechanical(kind),PhysicalFluidTopology.Direction.EAST,new PipeResistance.Geometry(1,.05,.000045,0),kind==Kind.PUMP?new FlowControl.Pump(.01,500000):new FlowControl.Passive()).build();
        return new WorldTopologyLedger.Registration(device,FluidDeviceSpec.nitrogen(),0);
    }
    @Test void pendingPhysicalEventsRoundTripWithControlSettingsAndTheirOriginalTimestamps() {
        var ledger=new WorldTopologyLedger(WorldTopologyLedger.Snapshot.empty());for(int i=0;i<40;i++)ledger.tick();
        var registration=record(1,Kind.PUMP);var edit=ledger.queue(List.of(new WorldTopologyLedger.Edit(1,registration)),Set.of(1L),2);ledger.commit(edit);
        for(int i=0;i<10;i++)ledger.tick();var saved=ledger.snapshot();var restored=new WorldTopologyLedger(FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(saved),saved.onlineTick(),NO_RECOVERIES));
        assertEquals(50,restored.onlineTick());assertEquals(40,restored.snapshot().events().getFirst().tick());assertEquals(registration,restored.latest().get(1L));assertTrue(restored.snapshot().active().isEmpty());
    }
    @Test void constructionAndDestructionCountOnceAndNeverReuseTheOldIdentity() {
        var ledger=new WorldTopologyLedger(WorldTopologyLedger.Snapshot.empty());var registration=record(1,Kind.RESERVOIR);
        ledger.commit(ledger.queue(List.of(new WorldTopologyLedger.Edit(1,registration)),Set.of(1L),2));
        var model=FluidTestSupport.networkModel();var charge=com.wormzjl.icheme.fluid.support.FluidTestSupport.chargedBoundary(registration.spec(),registration.device(),model);
        double[] w=new double[com.wormzjl.icheme.science.material.MaterialTestBasis.NETWORK+1];for(int c=0;c<com.wormzjl.icheme.science.material.MaterialTestBasis.NETWORK+1;c++)w[c]=c==com.wormzjl.icheme.science.material.MaterialTestBasis.NETWORK?model.waterMolecularWeight:model.hydrocarbon.molecularWeight(c);
        var created=applyFirst(ledger,List.of(charge),List.of(),w,3);var stale=applyFirst(ledger,List.of(charge),List.of(),w,3);ledger.commit(created);
        assertThrows(IllegalStateException.class,()->ledger.commit(stale));assertArrayEquals(charge.inventory().moles(),ledger.snapshot().constructed().moles());
        ledger.commit(ledger.queue(List.of(new WorldTopologyLedger.Edit(1,null)),Set.of(1L),3));ledger.commit(applyFirst(ledger,List.of(),List.of(charge),w,3));
        assertTrue(ledger.snapshot().active().isEmpty());assertArrayEquals(ledger.snapshot().constructed().moles(),ledger.snapshot().destroyed().moles());assertEquals(ledger.snapshot().constructed().totalEnergy(),ledger.snapshot().destroyed().totalEnergy());
        assertThrows(IllegalStateException.class,()->ledger.queue(List.of(new WorldTopologyLedger.Edit(1,registration)),Set.of(1L),3));
    }
    @Test void finiteReservoirInitializationCannotBeReappliedAsASettingsEdit() {
        var registration=record(1,Kind.RESERVOIR);var snapshot=new WorldTopologyLedger.Snapshot(0,2,Map.of(1L,registration),List.of(),WorldTopologyLedger.MaterialTotal.empty(),WorldTopologyLedger.MaterialTotal.empty(),current());
        var ledger=new WorldTopologyLedger(snapshot);var changed=new WorldTopologyLedger.Registration(registration.device(),new FluidDeviceSpec(1,298.15,200000,registration.spec().composition()),1);
        assertThrows(IllegalStateException.class,()->ledger.queue(List.of(new WorldTopologyLedger.Edit(1,changed)),Set.of(1L),2));assertSame(snapshot,ledger.snapshot());
    }
    /**
     * Build facts (batch 2026-11-03-save-corruption) cost a save nothing while they stand still. An edit leaves the
     * registry's parts shared, so a snapshot copies no registration, and an unchanged ledger gives the same snapshot. The
     * facts round-trip through the topology unit, and a bare line keeps no entry.
     */
    @Test void buildFactsShareTheRegistryAndRoundTripThroughTheTopologyUnit() {
        var registration=record(1,Kind.PIPE);
        var ledger=new WorldTopologyLedger(new WorldTopologyLedger.Snapshot(0,2,Map.of(1L,registration),List.of(),WorldTopologyLedger.MaterialTotal.empty(),WorldTopologyLedger.MaterialTotal.empty(),current()));
        var before=ledger.snapshot();
        ledger.paint(1,new WorldTopologyLedger.LinePaint(0x2271B3,com.wormzjl.icheme.science.equipment.Paint.BARE));
        var origin=new PhysicalFluidTopology.Position("minecraft:overworld",40,64,-8);
        var drum=com.wormzjl.icheme.science.equipment.EquipmentShape.drum(2,6,com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation.HORIZONTAL,
                com.wormzjl.icheme.science.equipment.EquipmentShape.Heading.EAST,com.wormzjl.icheme.science.equipment.EquipmentShape.defaultSupport(2,com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation.HORIZONTAL));
        ledger.structure(origin,WorldTopologyLedger.Structure.of(drum,new com.wormzjl.icheme.science.equipment.Paint(0x587246,0x383E42)));
        var after=ledger.snapshot();
        assertSame(before.active(),after.active(),"a build edit copies no registration");assertNotSame(before.builds(),after.builds());
        assertFalse(FluidCheckpointCodec.sameWorldBody(before,after),"a build edit rewrites the topology unit");
        assertSame(after,ledger.snapshot(),"an unchanged ledger shares its snapshot");
        var restored=FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(after),after.onlineTick(),NO_RECOVERIES);
        assertEquals(after.builds(),restored.builds());assertEquals(drum,restored.builds().structures().get(origin).shape());
        ledger.paint(1,new WorldTopologyLedger.LinePaint(com.wormzjl.icheme.science.equipment.Paint.BARE,com.wormzjl.icheme.science.equipment.Paint.BARE));
        assertTrue(ledger.snapshot().builds().paints().isEmpty(),"a bare line keeps no entry");
        assertThrows(IllegalArgumentException.class,()->ledger.paint(9,new WorldTopologyLedger.LinePaint(0x2271B3,0x2271B3)),"only a registered identity is painted");
    }
    /**
     * Holding is state (decision S11, REGISTRY_FIRST_PLAN.md 4.1): the topology unit's state section carries a hold, queued
     * or applied, through an exact load, and its facts never carry one, so a load from facts releases every hold.
     */
    @Test void aHoldIsStateTheTopologyUnitCarriesAndItsFactsNever() {
        var ledger=new WorldTopologyLedger(new WorldTopologyLedger.Snapshot(0,3,Map.of(1L,at(1,0),2L,at(2,20)),List.of(),WorldTopologyLedger.MaterialTotal.empty(),WorldTopologyLedger.MaterialTotal.empty(),current()));
        var held=new WorldTopologyLedger.Registration(at(1,0).device().withHeld(true),at(1,0).spec(),1);
        ledger.commit(ledger.queue(List.of(new WorldTopologyLedger.Edit(1,held)),Set.of(1L),3));
        var queued=ledger.snapshot();
        var restored=FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(queued),queued.onlineTick(),NO_RECOVERIES);
        assertEquals(held,restored.events().getFirst().edits().getFirst().replacement(),"a queued hold survives the state");
        assertFalse(restored.active().get(1L).device().held(),"until it applies");
        ledger.commit(applyFirst(ledger,List.of(),List.of(),new double[com.wormzjl.icheme.science.material.MaterialTestBasis.NETWORK+1],3));
        var applied=ledger.snapshot();assertTrue(applied.active().get(1L).device().held());
        var exact=FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(applied),applied.onlineTick(),NO_RECOVERIES);
        assertEquals(applied.active(),exact.active(),"an applied hold survives an exact load");
        var unheld=new HashMap<>(applied.active());unheld.put(1L,new WorldTopologyLedger.Registration(at(1,0).device(),at(1,0).spec(),1));
        var released=SnapshotBuilder.of(applied.onlineTick(),applied.nextIdentity(),unheld,List.of(),applied.constructed(),applied.destroyed(),applied.basis())
                .recoveries(applied.recoveries()).restated(applied.restated()).columns(applied.columns()).shafts(applied.shafts()).stores(applied.stores())
                .health(applied.health()).builds(applied.builds()).build();
        assertArrayEquals(FluidFacts.world(released),FluidFacts.world(applied),"a registration's facts never carry its hold");
    }
    /**
     * A held shaft part (W5c C1) is state too: the topology unit carries it beside the held devices, by identity, through
     * an exact load, and the facts never carry it.
     */
    /**
     * M-09: the shaft units are a read-only live view (no copy a read) and an index by cell follows every write: a put, a
     * part rebuilt at another cell under its identity, a removal; a second part at a taken cell is refused.
     */
    @Test void theShaftUnitsAreALiveViewWithAnIndexByCell() {
        var ledger=new WorldTopologyLedger(new WorldTopologyLedger.Snapshot(0,3,Map.of(1L,at(1,0),2L,at(2,20)),List.of(),WorldTopologyLedger.MaterialTotal.empty(),WorldTopologyLedger.MaterialTotal.empty(),current()));
        String dim=at(1,0).device().position().dimension();
        var a=new PhysicalFluidTopology.Position(dim,5,70,5);var b=new PhysicalFluidTopology.Position(dim,6,70,5);var c=new PhysicalFluidTopology.Position(dim,7,70,5);
        var view=ledger.shafts();
        assertSame(view,ledger.shafts(),"one view, no copy a read");
        assertThrows(UnsupportedOperationException.class,()->view.put(9L,ShaftUnit.shaft(9,a,0)));
        long first=ledger.reserve(1),second=ledger.reserve(1);
        ledger.shaft(ShaftUnit.shaft(first,a,0));ledger.shaft(ShaftUnit.shaft(second,b,0));
        assertEquals(Set.of(first,second),view.keySet(),"the view sees later writes");
        assertEquals(first,ledger.shaftAt(a).id());assertEquals(second,ledger.shaftAt(b).id());assertNull(ledger.shaftAt(c));
        assertThrows(IllegalArgumentException.class,()->ledger.shaft(ShaftUnit.shaft(second,a,0)),"a taken cell");
        ledger.shaft(ShaftUnit.shaft(first,c,0));
        assertNull(ledger.shaftAt(a),"rebuilt elsewhere, its old cell is free");assertEquals(first,ledger.shaftAt(c).id());
        ledger.shaft(ShaftUnit.shaft(second,a,0));
        assertEquals(second,ledger.shaftAt(a).id());assertNull(ledger.shaftAt(b));
        ledger.removeShaft(first);
        assertNull(ledger.shaftAt(c));assertEquals(Set.of(second),view.keySet());
        var reloaded=new WorldTopologyLedger(ledger.snapshot());
        assertEquals(second,reloaded.shaftAt(a).id(),"a load builds the index");assertNull(reloaded.shaftAt(c));
    }

    @Test void aHeldShaftPartIsStateTheTopologyUnitCarries() {
        var ledger=new WorldTopologyLedger(new WorldTopologyLedger.Snapshot(0,3,Map.of(1L,at(1,0),2L,at(2,20)),List.of(),WorldTopologyLedger.MaterialTotal.empty(),WorldTopologyLedger.MaterialTotal.empty(),current()));
        var cell=new PhysicalFluidTopology.Position(at(1,0).device().position().dimension(),5,70,5);
        long free=ledger.reserve(1),held=ledger.reserve(1);
        ledger.shaft(ShaftUnit.shaft(free,cell,0));ledger.shaft(ShaftUnit.shaft(held,new PhysicalFluidTopology.Position(cell.dimension(),6,70,5),0).withHeld(true));
        var saved=ledger.snapshot();
        var exact=FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(saved),saved.onlineTick(),NO_RECOVERIES);
        assertTrue(exact.shafts().get(held).held(),"a held part survives an exact load");
        assertFalse(exact.shafts().get(free).held(),"a free part stays free");
        var shafts=new HashMap<>(saved.shafts());shafts.put(held,shafts.get(held).withHeld(false));
        var released=SnapshotBuilder.of(saved.onlineTick(),saved.nextIdentity(),saved.active(),List.of(),saved.constructed(),saved.destroyed(),saved.basis())
                .recoveries(saved.recoveries()).restated(saved.restated()).columns(saved.columns()).shafts(Map.copyOf(shafts)).stores(saved.stores())
                .health(saved.health()).builds(saved.builds()).build();
        assertArrayEquals(FluidFacts.world(released),FluidFacts.world(saved),"a part's facts never carry its hold");
    }
    /**
     * A line's paint leaves with its identity when the removal applies, whatever removed it (REGISTRY_FIRST_PLAN.md 3.3).
     * A queued removal keeps it: a removal that never applies leaves the line, painted.
     */
    @Test void aLinesPaintLeavesWhenItsRemovalApplies() {
        var ledger=new WorldTopologyLedger(new WorldTopologyLedger.Snapshot(0,3,Map.of(1L,at(1,0),2L,at(2,20)),List.of(),WorldTopologyLedger.MaterialTotal.empty(),WorldTopologyLedger.MaterialTotal.empty(),current()));
        var red=new WorldTopologyLedger.LinePaint(0xE25303,0xE25303);ledger.paint(1,red);ledger.paint(2,red);
        ledger.commit(ledger.queue(List.of(new WorldTopologyLedger.Edit(1,null)),Set.of(1L),3));
        assertEquals(red,ledger.paint(1),"a queued removal keeps the paint");
        assertThrows(IllegalArgumentException.class,()->ledger.paint(1,red),"a line being removed takes no paint");
        var before=ledger.snapshot();
        ledger.commit(applyFirst(ledger,List.of(),List.of(),new double[com.wormzjl.icheme.science.material.MaterialTestBasis.NETWORK+1],3));
        assertNull(ledger.paint(1),"the applied removal took the paint");assertEquals(red,ledger.paint(2));
        assertEquals(Map.of(2L,red),ledger.snapshot().builds().paints());assertNotSame(before.builds(),ledger.snapshot().builds());
    }
    /**
     * Schema 9: a rack lane's rack frame is a build fact of its identity. Only a rack lane takes one; it survives a save,
     * and it leaves with its lane when the removal applies, as a line's paint does.
     */
    @Test void aRackFrameIsALanesAndLeavesWhenItsRemovalApplies() {
        var along=1<<PhysicalFluidTopology.Direction.WEST.ordinal()|1<<PhysicalFluidTopology.Direction.EAST.ordinal();
        var old=at(2,20);
        var lane=new WorldTopologyLedger.Registration(PhysicalFluidTopology.Device.builder(1,new PhysicalFluidTopology.Position("minecraft:overworld",0,12,0,3),Kind.PIPE,PhysicalFluidTopology.Direction.EAST,
                old.device().geometry(),old.device().control()).joints(along).slots(2).build(),old.spec(),0);
        var ledger=new WorldTopologyLedger(new WorldTopologyLedger.Snapshot(0,3,Map.of(1L,lane,2L,old),List.of(),WorldTopologyLedger.MaterialTotal.empty(),WorldTopologyLedger.MaterialTotal.empty(),current()));
        var tee=new WorldTopologyLedger.RackFrame(PhysicalFluidTopology.Direction.NORTH,WorldTopologyLedger.RackShape.TEE);
        assertThrows(IllegalArgumentException.class,()->ledger.rack(2,tee),"a block takes no rack frame");
        assertThrows(IllegalArgumentException.class,()->new WorldTopologyLedger.RackFrame(PhysicalFluidTopology.Direction.UP,WorldTopologyLedger.RackShape.STRAIGHT),"a rack faces a horizontal direction");
        var before=ledger.snapshot();ledger.rack(1,tee);
        assertEquals(tee,ledger.rack(1));assertNotSame(before.builds(),ledger.snapshot().builds());
        var saved=ledger.snapshot();var restored=new WorldTopologyLedger(FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(saved),saved.onlineTick(),NO_RECOVERIES));
        assertEquals(Map.of(1L,tee),restored.snapshot().builds().racks(),"the frame survives a save");
        ledger.commit(ledger.queue(List.of(new WorldTopologyLedger.Edit(1,null)),Set.of(1L),3));
        assertEquals(tee,ledger.rack(1),"a queued removal keeps the frame");
        ledger.commit(applyFirst(ledger,List.of(),List.of(),new double[com.wormzjl.icheme.science.material.MaterialTestBasis.NETWORK+1],3));
        assertNull(ledger.rack(1),"the applied removal took the frame");assertTrue(ledger.snapshot().builds().racks().isEmpty());
    }
    /**
     * A crystal is its component in another phase (owner decision D23): a pilot tank placed holding CO2 in N2 below its
     * frost point and broken after its refresh deposited CO2-I books the same component moles and total energy destroyed
     * as constructed. The dry ice enters the destroyed totals as CO2 moles with its true energy (its stored sensible part
     * plus its energy offset times its mass), never as a solid's mass.
     */
    @Test void aTankBrokenHoldingDryIceBooksItsCrystalAsItsComponent() {
        var catalog=com.wormzjl.icheme.science.material.PilotCryogenicTestCatalog.catalog();
        var pilot=FluidTestSupport.model(catalog,com.wormzjl.icheme.science.material.PilotCryogenicTestCatalog.PACKAGE_ID);
        // 10 % CO2 in N2 at 170 K and 1 MPa (frost point 192.75 K), 0.1 m3 at 12 m: placed as gas, its first refresh deposits CO2-I.
        double[] z={.9,0,0,.1,0};var unit=pilot.flashTP(170,1e6,z,()->{});double[] n=z.clone();for(int i=0;i<n.length;i++)n[i]*=.1/unit.volume();
        var placed=new PassiveNetwork.Reservoir(1,12,pilot.flashTP(170,1e6,n,()->{}));
        var broken=new PassiveIntervalSolver(pilot).solve(new PassiveNetwork(List.of(placed),List.of()),5,PassiveIntervalSolver.Settings.defaults(),()->{}).graph().reservoirs().getFirst();
        var crystals=broken.inventory().solids().crystals();assertEquals(1,crystals.size(),"the refresh deposited CO2-I: "+broken.inventory().solids());
        var ledger=new WorldTopologyLedger(WorldTopologyLedger.Snapshot.empty(catalog));var weights=pilot.molecularWeights();
        var device=PhysicalFluidTopology.Device.builder(1,new PhysicalFluidTopology.Position("minecraft:overworld",0,12,0),Kind.RESERVOIR,PhysicalFluidTopology.Direction.EAST,new PipeResistance.Geometry(1,.05,.000045,0),new FlowControl.Passive()).build();
        ledger.commit(ledger.queue(List.of(new WorldTopologyLedger.Edit(1,new WorldTopologyLedger.Registration(device,new FluidDeviceSpec(.1,170,1e6,z),0))),Set.of(1L),2));
        ledger.commit(applyFirst(ledger,List.of(placed),List.of(),weights,2));
        ledger.commit(ledger.queue(List.of(new WorldTopologyLedger.Edit(1,null)),Set.of(1L),2));ledger.commit(applyFirst(ledger,List.of(),List.of(broken),weights,2));
        var constructed=ledger.snapshot().constructed();var destroyed=ledger.snapshot().destroyed();
        double kg=crystals.getFirst().massKg(),offset=kg*crystals.getFirst().material().crystal().energyOffset();
        System.out.println("dry ice "+kg+" kg, u0 m "+offset+" J; constructed "+Arrays.toString(constructed.moles())+" mol, "+constructed.totalEnergy()+" J; destroyed "
                +Arrays.toString(destroyed.moles())+" mol, "+destroyed.totalEnergy()+" J");
        for(int c=0;c<weights.length;c++)assertEquals(constructed.moles()[c],destroyed.moles()[c],1e-12*Math.max(1,constructed.moles()[c]),pilot.components().get(c)+": what was placed as gas leaves as gas and dry ice");
        assertEquals(constructed.totalEnergy(),destroyed.totalEnergy(),1e-9*Math.abs(offset),"the true energy, the dry ice's offset included");
        assertTrue(destroyed.solidMasses().isEmpty(),"the crystal is booked as CO2, not as a solid's mass: "+destroyed.solidMasses());
    }
    // The fluid basis (merged from FluidBasisTest).
    /** The basis of the materials published now, as a ledger opened now records it. */
    private static WorldTopologyLedger.FluidBasis current(){return WorldTopologyLedger.FluidBasis.capture(com.wormzjl.icheme.science.material.MaterialRuntime.current());}
    @org.junit.jupiter.api.AfterEach void resetMaterials(){com.wormzjl.icheme.science.material.MaterialRuntime.reset();}
    private static MaterialCatalog reordered() {
        // The network package's own compound list, reversed: each compound keeps its dataset in the package.
        var resources=new HashMap<>(MaterialCatalog.bundled().resources());String path="data/icheme/materials/packages/refinery.json";
        var record=com.google.gson.JsonParser.parseString(resources.get(path)).getAsJsonObject();record.remove("extends");
        var ids=new ArrayList<>(MaterialCatalog.bundled().requirePackage("icheme:refinery").components());
        Collections.reverse(ids);record.add("components",FluidFactsCompatTest.entries(MaterialCatalog.bundled().requirePackage("icheme:refinery"),ids));resources.put(path,record.toString());
        return MaterialCatalog.parse(resources);
    }
    /**
     * A load that names the current package on the same compounds ({@code withBasis}) keeps every fact. Main 0.23.4 kept
     * only the column units: such a load dropped the shaft units, the electric stores and the pumps' health.
     */
    @Test void aNewNameForTheBasisKeepsEveryFact() {
        var empty=WorldTopologyLedger.Snapshot.empty(MaterialCatalog.bundled());
        var shaft=ShaftUnit.shaft(1,new PhysicalFluidTopology.Position("minecraft:overworld",0,64,0),0);
        var saved=SnapshotBuilder.of(empty.onlineTick(),10,empty.active(),empty.events(),empty.constructed(),empty.destroyed(),empty.basis()).recoveries(empty.recoveries())
                .restated(empty.restated()).columns(empty.columns()).shafts(Map.of(1L,shaft)).stores(Map.of(1L,new com.wormzjl.icheme.science.machine.ElectricStore.Facts(5,true))).health(Map.of(2L,.5))
                .builds(new WorldTopologyLedger.Builds(Map.of(3L,new WorldTopologyLedger.LinePaint(0x2271B3,0xA72920)),Map.of(),Map.of())).build();
        var renamed=saved.withBasis(WorldTopologyLedger.FluidBasis.capture(FluidFactsCompatTest.renamed()));
        assertNotEquals(saved.basis(),renamed.basis());
        assertEquals(saved.shafts(),renamed.shafts(),"shaft units");assertEquals(saved.stores(),renamed.stores(),"electric stores");
        assertEquals(saved.health(),renamed.health(),"pump health");assertEquals(saved.builds(),renamed.builds(),"build facts");
    }
    @Test void topologyWithoutAnyIslandStillRejectsAChangedIdentityAxis() {
        var original=MaterialCatalog.bundled();var saved=WorldTopologyLedger.Snapshot.empty(original);
        var decoded=FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(saved),saved.onlineTick(),NO_RECOVERIES);assertEquals(saved.basis(),decoded.basis());
        decoded.basis().requireCurrent(original);
        assertThrows(IllegalArgumentException.class,()->decoded.basis().requireCurrent(reordered()));
        // By compound ids and identity, not by package id (batch 2026-11-04-refinery-compounds, W4).
        var renamed=FluidFactsCompatTest.renamed();decoded.basis().requireCurrent(renamed);
        assertTrue(decoded.basis().sameAs(WorldTopologyLedger.FluidBasis.capture(renamed)));assertNotEquals(decoded.basis(),WorldTopologyLedger.FluidBasis.capture(renamed));
        assertThrows(IllegalArgumentException.class,()->decoded.basis().requireCurrent(FluidFactsCompatTest.lacking("Propane")));
        assertThrows(IllegalArgumentException.class,()->saved.withBasis(WorldTopologyLedger.FluidBasis.capture(reordered())),"another basis is a restatement, not a new name");
        assertEquals(WorldTopologyLedger.FluidBasis.capture(renamed),saved.withBasis(WorldTopologyLedger.FluidBasis.capture(renamed)).basis());
        // The basis lies near the end of the topology: one cut short of it is refused, never read without it.
        var bytes=FluidCheckpointCodec.encodeTopology(saved);
        assertThrows(IllegalArgumentException.class,()->FluidCheckpointCodec.decodeTopology(Arrays.copyOf(bytes,bytes.length-2),0,NO_RECOVERIES));
    }
    @Test void capturedAccountingAndSerializationNeverReadTheReloadedGlobalAxis() {
        var basis=new WorldTopologyLedger.FluidBasis("test:nitrogen",List.of("Nitrogen","Water"),"test:nitrogen@r1");
        var ledger=new WorldTopologyLedger(new WorldTopologyLedger.Snapshot(0,1,Map.of(),List.of(),WorldTopologyLedger.MaterialTotal.empty(2),WorldTopologyLedger.MaterialTotal.empty(2),basis));
        com.wormzjl.icheme.science.material.MaterialRuntime.publish(reordered());ledger.tick();
        var saved=ledger.snapshot();assertEquals(basis,saved.basis());assertEquals(2,saved.constructed().moles().length);
        var next=saved.constructed().plus(List.of(),saved.basis().components(),new double[saved.basis().components().size()]);
        assertArrayEquals(saved.constructed().moles(),next.moles());
        var decoded=FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(saved),saved.onlineTick(),NO_RECOVERIES);assertEquals(saved.basis(),decoded.basis());
    }
    /**
     * A substation's buffer unit (batch 2026-12-01-control-system, brief 18): an identity of its own, one unit per origin, its
     * identity kept when it moves; its facts and its store's fact round-trip the topology unit; forgotten, its store's fact
     * goes with it (the energy is lost with the broken structure).
     */
    @Test void aBufferUnitIsAFactOfItsOwnAndLeavesWithItsStore() {
        var basis=new WorldTopologyLedger.FluidBasis("test:nitrogen",List.of("Nitrogen","Water"),"test:nitrogen@r1");
        var ledger=new WorldTopologyLedger(new WorldTopologyLedger.Snapshot(0,1,Map.of(),List.of(),WorldTopologyLedger.MaterialTotal.empty(2),WorldTopologyLedger.MaterialTotal.empty(2),basis));
        var at=new PhysicalFluidTopology.Position("minecraft:overworld",4,64,-2);var moved=new PhysicalFluidTopology.Position("minecraft:overworld",5,64,-2);
        long id=ledger.reserve(1);ledger.buffer(new BufferUnit(id,at,1e6));
        assertEquals(id,ledger.bufferAt(at).id());
        assertThrows(IllegalArgumentException.class,()->ledger.buffer(new BufferUnit(id+1,moved,1e6)),"an identity never given");
        long other=ledger.reserve(1);
        assertThrows(IllegalArgumentException.class,()->ledger.buffer(new BufferUnit(other,at,2.5e6)),"two units at one origin");
        ledger.stores(Map.of(id,new com.wormzjl.icheme.science.machine.ElectricStore.Facts(3e8,true)));
        var saved=ledger.snapshot();
        var decoded=FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(saved),saved.onlineTick(),NO_RECOVERIES);
        assertEquals(saved.buffers(),decoded.buffers());assertEquals(saved.stores(),decoded.stores());
        ledger.buffer(ledger.buffer(id).at(moved,1e6));
        assertNull(ledger.bufferAt(at));assertEquals(id,ledger.bufferAt(moved).id());
        ledger.forgetBuffer(id);
        assertTrue(ledger.buffers().isEmpty());assertFalse(ledger.stores().containsKey(id),"its energy leaves with it");
    }
    /** A default plant tag (batch 2026-11-18-default-equipment-names) of every kind is a name the registry's record accepts. */
    @Test void everyPlantTagIsAValidStructureName() {
        var drum=com.wormzjl.icheme.science.equipment.EquipmentShape.drum(3,3,com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation.VERTICAL,com.wormzjl.icheme.science.equipment.EquipmentShape.Heading.NORTH,0);
        for(var kind:com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.values()) {
            var tag=com.wormzjl.icheme.science.equipment.PlantTag.tag(kind,Set.of());
            assertTrue(WorldTopologyLedger.named(tag),tag);
            assertEquals(tag,new WorldTopologyLedger.Structure(drum,com.wormzjl.icheme.science.equipment.Paint.DEFAULT,"",tag).name());
        }
    }
}
