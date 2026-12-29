package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.state.ParticleSize;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.SolidMaterialCatalog.SolidMaterial;
import net.minecraft.nbt.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** The checkpoint of one island: round trip, field refusals, a changed basis, energy datum or velocity limit, and
 * solids read back as their records (crystals beside custom solids). */
class FluidCheckpointCodecTest {
    private static final String PACKAGE="icheme:tjl20_methane_nitrogen";
    private final FluidThermodynamics model=FluidThermodynamics.forNetwork(MaterialCatalog.bundled(),PACKAGE);
    private FluidCheckpointCodec.Checkpoint fixture() {
        var graph=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,model.initialNitrogenCharge(1,298.15,101325,()->{}))),List.of());
        var full=new PassiveIntervalSolver(model).solve(graph,5,PassiveIntervalSolver.Settings.defaults(),()->{});
        var state=new IslandCoordinator.Snapshot(1,4,full.graph(),new IslandClock.Snapshot(350,200,400,100),Optional.of(full),"FULL",Map.of(UUID.randomUUID(),300L));
        return new FluidCheckpointCodec.Checkpoint(List.of(new FluidCheckpointCodec.IslandEntry("minecraft:overworld",PACKAGE,state)));
    }
    private static CompoundTag islands(CompoundTag core){return core.getCompound("Islands");}

    @Test void turbineAdmissionTargetRoundTripsAsComputedState() {
        var gas=model.initialNitrogenCharge(1,298.15,101325,()->{});
        var control=new FlowControl.Turbine(com.wormzjl.icheme.science.machine.SteamTurbine.rated(1e6),.125);
        var graph=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,gas),new PassiveNetwork.Reservoir(2,0,gas)),
                List.of(new PassiveNetwork.Pipe(3,0,1,new PipeResistance.Geometry(1,.1,1e-5,0),control)));
        var snapshot=new IslandCoordinator.Snapshot(1,0,graph,new IslandClock.Snapshot(0,0,0,100),Optional.empty(),"READY");
        var before=new FluidCheckpointCodec.Checkpoint(List.of(new FluidCheckpointCodec.IslandEntry("minecraft:overworld",PACKAGE,snapshot)));
        var image=FluidCheckpointCodec.encode(before,key->model);
        var after=FluidCheckpointCodec.decode(image,key->model);
        assertEquals(control,after.islands().getFirst().snapshot().graph().pipes().getFirst().control());
    }

    static void assertSameImage(FluidCheckpointCodec.Image a,FluidCheckpointCodec.Image b,String what) {
        assertEquals(a.core(),b.core(),what+": core record");assertEquals(a.packs().keySet(),b.packs().keySet(),what+": packs");
        for(var pack:a.packs().keySet())assertArrayEquals(a.packs().get(pack),b.packs().get(pack),what+": pack "+pack);
    }
    private static FluidCheckpointCodec.Image copy(FluidCheckpointCodec.Image image){return new FluidCheckpointCodec.Image(image.core().copy(),image.packs());}

    @Test void roundTripRetainsStockDebtAndFences() {
        var before=fixture();var image=FluidCheckpointCodec.encode(before,key->key.on(model));
        assertEquals(FluidCheckpointCodec.ENVELOPE,image.core().getInt("Envelope"));assertEquals(FluidCheckpointCodec.VERSION,image.core().getInt("StateFormat"));assertEquals(350,FluidCheckpointCodec.epoch(image.core()),"epoch of a core-only checkpoint: its most advanced island");
        var loaded=FluidCheckpointCodec.decode(image,key->key.on(model));var a=before.islands().getFirst().snapshot();var b=loaded.islands().getFirst().snapshot();
        assertEquals(a.graph().reservoirs().getFirst().inventory(),b.graph().reservoirs().getFirst().inventory());assertEquals(a.clock(),b.clock());assertEquals(a.fences(),b.fences());
        assertEquals(a.revision(),b.revision());assertEquals(a.status(),b.status());
        assertSameImage(image,FluidCheckpointCodec.encode(loaded,key->key.on(model)),"a reloaded checkpoint re-encodes to the same bytes");
    }
    /** Format 12: a drum's level height (batch 2026-10-15-custom-equipment-rendering) is the vessel's identity and comes back. */
    @Test void aVesselsLevelHeightRoundTrips() {
        var charge=new PassiveNetwork.Reservoir(1,0,model.initialNitrogenCharge(2,298.15,101325,()->{}));var i=charge.inventory();
        var tall=new PassiveNetwork.Reservoir(1,0,charge.state(),charge.kind(),new PassiveNetwork.Inventory(i.volume(),i.moles(),i.internalEnergy(),i.solids(),4));
        var full=new PassiveIntervalSolver(model).solve(new PassiveNetwork(List.of(tall),List.of()),5,PassiveIntervalSolver.Settings.defaults(),()->{});
        var state=new IslandCoordinator.Snapshot(1,4,full.graph(),new IslandClock.Snapshot(350,200,400,100),Optional.of(full),"FULL");
        var before=new FluidCheckpointCodec.Checkpoint(List.of(new FluidCheckpointCodec.IslandEntry("minecraft:overworld",PACKAGE,state)));
        var image=FluidCheckpointCodec.encode(before,key->key.on(model));var loaded=FluidCheckpointCodec.decode(image,key->key.on(model));
        var inventory=loaded.islands().getFirst().snapshot().graph().reservoirs().getFirst().inventory();
        assertEquals(4,inventory.levelHeight());assertEquals(full.graph().reservoirs().getFirst().inventory(),inventory);
        assertSameImage(image,FluidCheckpointCodec.encode(loaded,key->key.on(model)),"a reloaded checkpoint re-encodes to the same bytes");
    }
    /**
     * Batch 2026-11-23-drum-island-hold (T1): an empty vessel's state is only the pressure outside its wall, state the engine
     * computes again. A checkpoint written before an empty open vessel showed its surface's pressure (C1 B) holds 101 325 Pa
     * for it; it comes back at its surface's pressure, as the facts route restates it. The owner's tank (y -60, fill height
     * 12) came back at 101 325 Pa under a surface at 102 614.9 Pa, and its first fill failed at eleven step sizes. A closed
     * empty vessel keeps 101 325 Pa, and a vessel that holds something comes back as saved.
     */
    @Test void anEmptyOpenVesselComesBackAtItsSurfacePressure() {
        var placed=PassiveNetwork.emptyVessel(1,-60,50,12,true,model);var closed=PassiveNetwork.emptyVessel(2,-58,50,4,false,model);
        var charged=new PassiveNetwork.Reservoir(3,0,model.initialNitrogenCharge(2,298.15,101325,()->{}));
        var before0=com.wormzjl.icheme.science.fluid.network.NetworkReduction.ambient(model);
        assertEquals(101325,before0.pressure(),0);assertEquals(102614.9,placed.state().pressure(),.05);
        // The tank as a checkpoint of before held it: empty, its state the placeholder at 101 325 Pa.
        var old=new PassiveNetwork.Reservoir(1,-60,before0,placed.kind(),placed.inventory());
        var snapshot=new IslandCoordinator.Snapshot(1,0,new PassiveNetwork(List.of(old,closed,charged),List.of()),new IslandClock.Snapshot(0,0,0,100),Optional.empty(),"READY");
        var image=FluidCheckpointCodec.encode(new FluidCheckpointCodec.Checkpoint(List.of(new FluidCheckpointCodec.IslandEntry("minecraft:overworld",PACKAGE,snapshot))),key->model);
        var nodes=FluidCheckpointCodec.decode(image,key->model).islands().getFirst().snapshot().graph().reservoirs();
        var tank=nodes.get(0);
        assertTrue(tank.empty());assertEquals(placed.inventory(),tank.inventory(),"its facts are as saved");
        assertEquals(tank.inventory().ambient(),tank.state().pressure(),0,"the empty tank shows its surface's pressure");
        assertEquals(placed.state().pressure(),tank.state().pressure(),0);assertEquals(placed.state().temperature(),tank.state().temperature(),0);
        assertEquals(101325,nodes.get(1).state().pressure(),0,"a closed empty vessel keeps 101 325 Pa");
        assertEquals(charged.state().pressure(),nodes.get(2).state().pressure(),0,"a vessel that holds something is as saved");
        assertEquals(charged.inventory(),nodes.get(2).inventory());
    }
    /** Format 24: a connection's heat side (batch 2026-10-27-heat-exchanger-design, W5) comes back with its facts and its
     * slice inputs, so a restored island moves the heat its graph did; a plain connection comes back without one. Format 27
     * (W4): with its controller and planned limit, and an air cooler's side with its air, fans and controller. Format 28
     * (W7): a vessel's kettle pool with its facts and slice inputs (here as the slice planned it without a read of its tubes:
     * idle at the vessel's temperature). */
    @Test void aHeatSideRoundTrips() {
        var charge=model.initialNitrogenCharge(1,298.15,101325,()->{});
        // D16 of the same batch: the side's films record their deposit, and the side carries the unit's UA as last planned.
        var side=new HeatSide(57,new HeatCurve.Films(430,487,85).fouled(3e-4),new double[]{298.15,300.5},.25,-12.5,0,1,
                new HeatControl(HeatControl.Target.OUTLET_TEMPERATURE,320,280,.75),HeatControl.Limit.HIGHEST)
                .withConductance(new com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Conductance(12_345.5,23_456.25));
        // State format 52 (batch 2026-11-16-fouling-corrosion, WP5): the cooler's tubes behind a deposit, so its process films
        // are not the default ones and must come back as saved.
        var cooled=new AirCooled(90,com.wormzjl.icheme.science.equipment.HeatSides.AIR.fouled(.0012),.4,new HeatControl(HeatControl.Target.MANUAL,0,0,1),HeatControl.Limit.LOWEST);
        var pool=new Pool(PhysicalFluidTopology.sideIdentity(21),PhysicalFluidTopology.sideIdentity(20),56,.15,.5,new double[]{340,338,336,334,332,330,328,326},12.5,.5);
        var heated=new PassiveNetwork.Reservoir(4,0,charge,PassiveNetwork.NodeKind.RESERVOIR,new PassiveNetwork.Reservoir(4,0,charge).inventory().withPool(pool));
        var graph=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,charge),new PassiveNetwork.Reservoir(2,0,charge),new PassiveNetwork.Reservoir(3,0,charge),heated),
                List.of(new PassiveNetwork.Pipe(9,0,1,new PipeResistance.Geometry(12,.0212,1.5e-6,1.5,174)).withHeat(side),new PassiveNetwork.Pipe(10,1,2,new PipeResistance.Geometry(1,.05,4.5e-5,0)),
                        new PassiveNetwork.Pipe(11,0,2,new PipeResistance.Geometry(12,.0212,1.5e-6,1.5,174)).withHeat(side.withGiveBack(-12.5,290)),
                        new PassiveNetwork.Pipe(12,2,3,new PipeResistance.Geometry(6,.0212,1.5e-6,1.5,174)).withHeat(cooled)));
        var full=new PassiveIntervalSolver(model).solve(graph,5,PassiveIntervalSolver.Settings.defaults(),()->{});
        var state=new IslandCoordinator.Snapshot(1,4,full.graph(),new IslandClock.Snapshot(350,200,400,100),Optional.of(full),"FULL");
        var image=FluidCheckpointCodec.encode(new FluidCheckpointCodec.Checkpoint(List.of(new FluidCheckpointCodec.IslandEntry("minecraft:overworld",PACKAGE,state))),key->key.on(model));
        var loaded=FluidCheckpointCodec.decode(image,key->key.on(model));var pipes=loaded.islands().getFirst().snapshot().graph().pipes();
        assertEquals(side,pipes.getFirst().heat());assertNull(pipes.get(1).heat());
        assertEquals(side.withGiveBack(-12.5,290),pipes.get(2).heat(),"the bound of the heat it gives back (fault 98 of batch 2026-12-23-test-world-hydroprocessing)");
        assertEquals(side.conductance(),((HeatSide)pipes.getFirst().heat()).conductance(),"the UA as last planned");
        assertEquals(3e-4,((HeatSide)pipes.getFirst().heat()).films().deposit(),"the deposit the films hold");
        assertEquals(full.graph().pipes().getLast().heat(),pipes.getLast().heat());
        assertEquals(HeatCurve.Films.DEFAULT.fouled(.0012),((AirCooled)pipes.getLast().heat()).air().process(),"the deposit's films, as saved");
        assertEquals(.0012,((AirCooled)pipes.getLast().heat()).air().process().deposit());
        assertNull(((AirCooled)pipes.getLast().heat()).conductance(),"a step with no flow plans no UA");
        assertEquals(.4,((AirCooled)pipes.getLast().heat()).draught(),"no flow, the louvers and fans stand");
        assertEquals(174,pipes.getFirst().sections().getFirst().channels());
        var planned=full.graph().reservoirs().getLast().inventory().pool();
        assertEquals(pool.shape(),planned.shape());assertEquals(0,planned.active(),"no read of its tubes: the pool moves no heat");
        assertEquals(planned,loaded.islands().getFirst().snapshot().graph().reservoirs().getLast().inventory().pool(),"the pool comes back");
        assertNull(loaded.islands().getFirst().snapshot().graph().reservoirs().getFirst().inventory().pool());
        assertSameImage(image,FluidCheckpointCodec.encode(loaded,key->key.on(model)),"a reloaded checkpoint re-encodes to the same bytes");
    }
    @Test void missingClocksMistypedStampsCorruptionUnknownVersionsAndChangedPropertiesAreRejected() {
        var image=FluidCheckpointCodec.encode(fixture(),key->key.on(model));
        var missing=copy(image);islands(missing.core()).remove("Committed");
        assertTrue(assertThrows(IllegalArgumentException.class,()->FluidCheckpointCodec.decode(missing,key->key.on(model))).getMessage().contains("field Committed"));
        var mistyped=copy(image);islands(mistyped.core()).putDouble("Revision",1.5);
        assertTrue(assertThrows(IllegalArgumentException.class,()->FluidCheckpointCodec.decode(mistyped,key->key.on(model))).getMessage().contains("field Revision"));
        var corrupt=copy(image);islands(corrupt.core()).getLongArray("Committed")[0]=250;
        assertTrue(assertThrows(IllegalArgumentException.class,()->FluidCheckpointCodec.decode(corrupt,key->key.on(model))).getMessage().contains("checksum"),"an unsealed change is caught by the envelope digest");
        var packs=new HashMap<>(image.packs());var bytes=packs.get(1L).clone();bytes[bytes.length/2]^=1;packs.put(1L,bytes);
        assertTrue(assertThrows(IllegalArgumentException.class,()->FluidCheckpointCodec.decode(new FluidCheckpointCodec.Image(image.core(),packs),key->key.on(model))).getMessage().contains("checksum"),"a flipped unit byte");
        // A newer build's envelope or facts schema: unreadable, so the world is refused with its files kept.
        var envelope=copy(image);envelope.core().putInt("Envelope",2);
        assertTrue(assertThrows(FluidCheckpointCodec.Unreadable.class,()->FluidCheckpointCodec.decode(envelope,key->key.on(model))).getMessage().contains("envelope 2"));
        var schema=copy(image);schema.core().putInt("FactsSchema",999);CheckpointImages.reseal(schema.core());
        assertTrue(assertThrows(FluidCheckpointCodec.Unreadable.class,()->FluidCheckpointCodec.decode(schema,key->key.on(model))).getMessage().contains("facts schema 999"));
        // Another state format rebuilds from facts, which an image of islands alone does not carry (FluidFactsCompatTest
        // rebuilds a world image).
        var state=copy(image);state.core().putInt("StateFormat",FluidCheckpointCodec.VERSION+1);CheckpointImages.reseal(state.core());
        assertTrue(assertThrows(IllegalArgumentException.class,()->FluidCheckpointCodec.decode(state,key->key.on(model))).getMessage().contains("no topology unit"));
    }
    /** A changed thermodynamic basis restates the world from its facts (FluidFactsCompatTest); an image of islands alone
     * has no registry to rebuild them from, so it is refused, and its stock is never read on the new basis. */
    @Test void aChangedThermodynamicBasisRebuildsFromFactsAndNeverReinterpretsStock() {
        var image=FluidCheckpointCodec.encode(fixture(),key->key.on(model));
        var retired=copy(image);
        ((ListTag)retired.core().get("Packages")).getCompound(0).putString("PropertyRevision","fluid-trbdf2-r1:fluid-nitrogen-r1:7781afaaad17de4926015ebf321c0b106766dd5c131668f54962a8825ed25bd5:fluid-shared-k-v1:nist-liquid-calibration-20260915:k=0x1.12e0be826d695p-30:cb6773ed32b52aefb268f9c5610e288c8cecdbc6c682522b54d0be703c92b533:log-liquid-wilke-v1:dwsim-conditional-solute-v1");
        CheckpointImages.reseal(retired.core());
        var refusal=assertThrows(IllegalArgumentException.class,()->FluidCheckpointCodec.decode(retired,key->key.on(model)));
        assertTrue(refusal.getMessage().contains("property data of package "+PACKAGE+" changed")&&refusal.getMessage().contains("no topology unit"),refusal.getMessage());
        for(String field:List.of("ideal_gas_cp","viscosity")) {
            var resources=new HashMap<>(MaterialCatalog.bundled().resources());
            String path="data/icheme/materials/properties/crude_pc04.json";
            var property=com.google.gson.JsonParser.parseString(resources.get(path)).getAsJsonObject();
            var correlation=property.getAsJsonObject(field);
            if(field.equals("viscosity"))correlation=correlation.getAsJsonObject("liquid");
            var coefficients=correlation.getAsJsonArray("coefficients");
            coefficients.set(0,new com.google.gson.JsonPrimitive(coefficients.get(0).getAsDouble()*1.001));
            // Nothing is hashed (owner decisions 2026-10-26): the edit declares itself with the revision of what it changes,
            // the viscosity's own or the property record's.
            var declared=field.equals("viscosity")?correlation:property;
            declared.addProperty("revision",declared.get("revision").getAsString()+"-edited");
            resources.put(path,property.toString());
            var overridden=FluidThermodynamics.forNetwork(MaterialCatalog.parse(resources),PACKAGE);
            assertTrue(assertThrows(IllegalArgumentException.class,()->FluidCheckpointCodec.decode(image,key->overridden),field).getMessage().contains("property data of package"),field);
        }
    }
    /** An energy datum change is a basis change: the saved energies are on another reference, so they are never read. */
    @Test void anEnergyDatumChangeRestatesAndNeverReadsTheSavedEnergy() {
        var image=FluidCheckpointCodec.encode(fixture(),key->key.on(model));
        var revision=copy(image);var entry=((ListTag)revision.core().get("Packages")).getCompound(0);entry.putString("EnergyRevision",entry.getString("EnergyRevision")+"-offset");CheckpointImages.reseal(revision.core());
        assertTrue(assertThrows(IllegalArgumentException.class,()->FluidCheckpointCodec.decode(revision,key->key.on(model))).getMessage().contains("property data of package"));
        var components=copy(image);((ListTag)((ListTag)components.core().get("Packages")).getCompound(0).get("EnergyComponents")).remove(0);CheckpointImages.reseal(components.core());
        assertTrue(assertThrows(IllegalArgumentException.class,()->FluidCheckpointCodec.decode(components,key->key.on(model))).getMessage().contains("property data of package"));
    }
    /** The topology unit: every field of the world ledger comes back exactly and re-encodes to the same bytes. */
    @Test void aTopologyRoundTripsEveryFieldExactlyAndRefusesAMalformedUnit() {
        var empty=com.wormzjl.icheme.runtime.fluid.WorldTopologyLedger.Snapshot.empty(MaterialCatalog.bundled());int count=empty.basis().components().size();
        var nitrogen=new double[count];nitrogen[com.wormzjl.icheme.science.material.MaterialTestBasis.NITROGEN]=1;
        var mixed=new double[count];for(int c=0;c<count;c++)mixed[c]=c+1;
        var slurry=new SlurryFeed(.1,List.of(new SlurryFeed.Grade("icheme:demo_particle",com.wormzjl.icheme.science.fluid.state.ParticleSize.micrometres("100"),1)));
        var block=new PipeResistance.Geometry(1,.05,.000045,0);var wide=new PipeResistance.Geometry(2,.1,.0001,.5);
        java.util.function.Function<Object[],WorldTopologyLedger.Registration> device=a->new WorldTopologyLedger.Registration(PhysicalFluidTopology.Device.builder((long)a[0],
                new PhysicalFluidTopology.Position((String)a[1],(int)a[2],64,-3),(com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind)a[3],PhysicalFluidTopology.Direction.EAST,(PipeResistance.Geometry)a[4],(FlowControl)a[5]).build(),
                (FluidDeviceSpec)a[6],(long)a[7]);
        var kinds=com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.class.getEnumConstants();
        var reservoir=device.apply(new Object[]{1L,"minecraft:overworld",0,kinds[0],block,new FlowControl.Passive(),new FluidDeviceSpec(2,300,150000,nitrogen),0L});
        var pump=device.apply(new Object[]{2L,"minecraft:overworld",1,com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.PIPE,block,new FlowControl.Pump(.01,500000),new FluidDeviceSpec(1,298.15,101325,nitrogen),0L});
        var valve=device.apply(new Object[]{3L,"minecraft:overworld",2,com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.VALVE,wide,new FlowControl.PressureValve(120000),new FluidDeviceSpec(1,298.15,101325,nitrogen),0L});
        var pipe=device.apply(new Object[]{4L,"minecraft:the_nether",5,com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.PIPE,wide,new FlowControl.Passive(),new FluidDeviceSpec(1,298.15,101325,mixed),0L});
        var generator=device.apply(new Object[]{5L,"minecraft:overworld",7,com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.GENERATOR,block,new FlowControl.Passive(),new FluidDeviceSpec(1,320,180000,mixed,slurry),0L});
        var retuned=device.apply(new Object[]{3L,"minecraft:overworld",2,com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.VALVE,wide,new FlowControl.PressureValve(130000),new FluidDeviceSpec(1,298.15,101325,nitrogen),1L});
        var player=UUID.randomUUID();
        var events=List.of(new WorldTopologyLedger.Event(UUID.randomUUID(),10,List.of(new WorldTopologyLedger.Edit(3,retuned),new WorldTopologyLedger.Edit(4,null)),Set.of(2L,3L,4L)),
                new WorldTopologyLedger.Event(UUID.randomUUID(),12,List.of(new WorldTopologyLedger.Edit(2,null)),Set.of(2L),new WorldTopologyLedger.Recovery(2,player)));
        // A recovery's solids are read back as records of the basis package, so its particles are the catalog's.
        var particle=MaterialCatalog.bundled().solids().require("icheme:demo_particle");
        var solids=new com.wormzjl.icheme.science.fluid.state.SolidInventory(List.of(new com.wormzjl.icheme.science.fluid.state.SolidInventory.Population(particle,com.wormzjl.icheme.science.fluid.state.ParticleSize.micrometres("100"),.25)));
        var recoveries=Map.of(UUID.randomUUID(),new WorldTopologyLedger.RecoveredSolid(new PhysicalFluidTopology.Position("minecraft:overworld",3,65,-3),player,solids,12.5),
                UUID.randomUUID(),new WorldTopologyLedger.RecoveredSolid(new PhysicalFluidTopology.Position("minecraft:the_nether",9,70,1),null,solids,-4));
        var moles=new double[count];moles[0]=3.5;moles[count-1]=-0.0+1e-9;
        var constructed=new WorldTopologyLedger.MaterialTotal(moles,4.25e6,Map.of("icheme:demo_particle",.75));
        var world=SnapshotBuilder.of(12,9,Map.of(1L,reservoir,2L,pump,3L,valve,4L,pipe,5L,generator),events,constructed,WorldTopologyLedger.MaterialTotal.empty(count),empty.basis()).recoveries(recoveries).build();
        var bytes=FluidCheckpointCodec.encodeTopology(world);var decoded=FluidCheckpointCodec.decodeTopology(bytes,77,key->key.on(model));
        assertEquals(77,decoded.onlineTick());assertEquals(9,decoded.nextIdentity());
        assertEquals(world.active(),decoded.active(),"devices, positions, kinds, geometries, controls, specs, slurries, revisions");
        assertEquals(world.events(),decoded.events(),"events: edits, removals, touched sets, recovery");
        assertArrayEquals(world.constructed().moles(),decoded.constructed().moles());assertEquals(world.constructed().totalEnergy(),decoded.constructed().totalEnergy());
        assertEquals(world.constructed().solidMasses(),decoded.constructed().solidMasses());assertArrayEquals(world.destroyed().moles(),decoded.destroyed().moles());
        assertEquals(world.basis(),decoded.basis());assertEquals(world.recoveries(),decoded.recoveries());
        assertArrayEquals(bytes,FluidCheckpointCodec.encodeTopology(decoded),"a decoded topology re-encodes to the same bytes");
        // The basis (its identity, a package's composed revisions, about 7.8 KB of ASCII on the 45-entry list, and its compound
        // ids) is stored once per world, and the fixture's two compositions hold every entry of the list (8 bytes each): both
        // grow with the world list, the rest does not. The budget is the 2,500 bytes beside the identity the 21-entry list had,
        // less its 21 ids (189 characters) and the two compositions' 21 entries (336 bytes): the same budget at that list.
        int basis=world.basis().revision().length();for(String id:world.basis().components())basis+=id.length();
        int perDevice=bytes.length-basis-2*Double.BYTES*count;
        // Fluid facts schema 23 (batch 2026-11-11-gas-blanketing): a pressure safety valve's set pressure (8 bytes) and its outlet's
        // face list (1 byte, empty) on each spec, 45 bytes for the five devices. Schema 26 (batch 2026-11-15-pollution-system,
        // WP6b): a spec's breached flag (1 byte), 5 bytes for the five. The rare gases (batch 2026-11-15-fluid-interfaces,
        // W1): the 52-entry list, 2,017 bytes at 47 entries and 2,040 at 52, each id's text-table length and index (3 bytes)
        // and a seventh mask byte on each of the eight sparse compositions; the list grows them, not the devices. Fluid facts
        // schema 27 (the same batch, W2): a spec's ambient flag (1 byte) on each of the five specs and one more field count.
        // Schema 29 (batch 2026-11-16-fouling-corrosion, WP2): a spec's material of construction by name, 29 bytes for the
        // five carbon steel devices (2,085 at 52 entries). Schema 30 (batch 2026-11-17-three-phase-separator): a vessel
        // geometry's demister flag (1 byte) on each spec, 2,091 at 52 entries. Schema 37 (batch 2026-11-16-solute-reaction-system,
        // WP2c): a spec's stated contents, a total's tag masses and the restated totals' removed tags, each an empty list (1 byte):
        // 9 bytes for the six specs, the two totals and the restated record; its hydrogen chloride (WP4b) is the 53rd entry of
        // the list (3 bytes): 2,103 at 53 entries. WP6 P2, in schema 37: a spec's grid plan area (8 bytes), 48 bytes for the
        // six specs: 2,151. Batch 2026-12-11-catalyst-trickle-bed, W2.8 and W2.9: the reactor units' list on the facts' root
        // record and on the topology's state, empty here (1 byte each): 2,161 with the sections added since. Batch 2026-12-25-amine-absorption,
        // K1: 2,199 at 62 entries, nine more ids in the text table and an eighth mask byte on each sparse composition. The same batch: 2,203, the
        // storage tanks' and the check valves' lists on the facts' root record and on the topology's state, empty here (1 byte each).
        assertTrue(perDevice<2_207,"the facts and events of five devices: "+bytes.length+" bytes with the basis, "+perDevice+" without the basis and the two full compositions, "+count+" entries");
        assertTrue(assertThrows(IllegalArgumentException.class,()->FluidCheckpointCodec.decodeTopology(Arrays.copyOf(bytes,bytes.length+1),0,key->key.on(model))).getMessage().contains("trailing bytes"));
        assertThrows(IllegalArgumentException.class,()->FluidCheckpointCodec.decodeTopology(Arrays.copyOf(bytes,bytes.length/2),0,key->key.on(model)));
    }
    /** A saved island stays readable under another velocity limit: the limit is in the model's revision (a certificate
     * issued under the old one is not kept, FluidCheckpointFormatTest) but not in its thermodynamic one, which the
     * package table holds. Restated without the approximation anchor (owner decision D37, S2). */
    @Test void changingVelocityLimitPreservesSavedStockAndClocks() {
        var before=fixture();var image=FluidCheckpointCodec.encode(before,key->key.on(model));
        var loaded=FluidCheckpointCodec.decode(image,key->FluidThermodynamics.forNetwork(MaterialCatalog.bundled(),PACKAGE,10, FluidThermodynamics.DEFAULT_TRACE_CUTOFF_MOLE_FRACTION));
        var a=before.islands().getFirst().snapshot();var b=loaded.islands().getFirst().snapshot();
        assertEquals(a.graph().reservoirs().getFirst().inventory(),b.graph().reservoirs().getFirst().inventory());assertEquals(a.clock(),b.clock());assertEquals(a.fences(),b.fences());
    }
    /** A certificate's replay field (codebase review H-R11): the declared revision round trips in its 32 bytes; a field that
     * holds no token reads back as its 64 hexadecimal digits, never the declared revision. */
    @Test void theReplayFieldHoldsTheDeclaredRevisionAndReadsAnyOtherFieldAsItsHex() {
        var field=FluidCheckpointCodec.replayField(IslandCertificate.REPLAY_REVISION);
        assertEquals(FluidCheckpointCodec.REPLAY_FIELD,field.length);
        assertEquals(IslandCertificate.REPLAY_REVISION,FluidCheckpointCodec.replayRevision(field));
        String digest="e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";
        var old=HexFormat.of().parseHex(digest);
        assertEquals(digest,FluidCheckpointCodec.replayRevision(old),"a field without a token reads back as its hexadecimal digits");
        assertNotEquals(IslandCertificate.REPLAY_REVISION,FluidCheckpointCodec.replayRevision(old));
        assertThrows(IllegalArgumentException.class,()->FluidCheckpointCodec.replayField("r".repeat(33)),"longer than the field");
        assertThrows(IllegalArgumentException.class,()->new IslandCertificate.Signature("revision","policy","replay 1"),"not a token");
    }

    // ---------------- format 6: pipe ports and the compressor (phase-ports WP5, plan 4.4) ----------------

    private int component(String name){int i=model.components().indexOf(name);assertTrue(i>=0,name);return i;}
    /** W3b: on the refinery network, whose cubic holds water (this class's package holds none). */
    private final FluidThermodynamics wet=com.wormzjl.icheme.fluid.support.FluidTestSupport.networkModel();
    private static final String WET="icheme:refinery";
    private FluidThermodynamics.State waterUnderNitrogen(double waterVolume,double pressure) {
        double t=298.15;double[] mw=wet.molecularWeights();double[] n=new double[mw.length];int water=wet.components().indexOf("Water");
        n[water]=waterVolume*997/mw[water];n[wet.components().indexOf("Nitrogen")]=pressure*(1-waterVolume)/(FluidThermodynamics.R*t);
        var unit=wet.flashTP(t,pressure,n,()->{});for(int c=0;c<n.length;c++)n[c]/=unit.volume();
        return wet.flashTP(t,pressure,n,()->{});
    }
    /**
     * An island whose pipes have every port kind and a compressor fed the bulk of a half-water tank, solved for one
     * interval: graph, ports, controls, the last interval's endpoint modes come back exactly, and the reloaded checkpoint
     * re-encodes to the same bytes. Restated for request 11 (batch 2026-11-03-rotating-machinery, owner decisions D19 and
     * D20): the compressor was refused there ({@code INLET_WRONG_PHASE}); liquid at a compressor is no refusal now, so it
     * runs on its law and its committed mode is the one that round-trips.
     */
    @Test void portsACompressorAndItsModeRoundTripExactly() {
        var block=new PipeResistance.Geometry(1,.05,.000045,0);
        var model=wet;
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,waterUnderNitrogen(.5,150000)),new PassiveNetwork.Reservoir(2,0,model.initialNitrogenCharge(1,298.15,150000,()->{}),PassiveNetwork.NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(3,0,model.initialNitrogenCharge(1,298.15,101325,()->{}),PassiveNetwork.NodeKind.VOID));
        var pipes=List.of(new PassiveNetwork.Pipe(10,0,2,List.of(block),new FlowControl.Passive(),0,null,PassiveNetwork.PhasePort.LIQUID,PassiveNetwork.PhasePort.BULK),
                new PassiveNetwork.Pipe(11,0,1,List.of(block),new FlowControl.Passive(),0,null,PassiveNetwork.PhasePort.BULK,PassiveNetwork.PhasePort.BULK),
                new PassiveNetwork.Pipe(12,1,2,List.of(block),new FlowControl.Compressor(.01,2.5),0,null,PassiveNetwork.PhasePort.BULK,PassiveNetwork.PhasePort.BULK),
                new PassiveNetwork.Pipe(13,0,2,List.of(block),new FlowControl.Passive(),0,null,PassiveNetwork.PhasePort.VAPOR,PassiveNetwork.PhasePort.BULK));
        var full=new PassiveIntervalSolver(model).solve(new PassiveNetwork(nodes,pipes),5,PassiveIntervalSolver.Settings.defaults(),()->{});
        assertNotEquals(FlowControl.Mode.INLET_WRONG_PHASE,full.endpointModes().get(2),"the compressor on the tank's bulk is not refused");
        var state=new IslandCoordinator.Snapshot(1,4,full.graph(),new IslandClock.Snapshot(350,200,400,100),Optional.of(full),"FULL");
        var before=new FluidCheckpointCodec.Checkpoint(List.of(new FluidCheckpointCodec.IslandEntry("minecraft:overworld",WET,state)));
        var image=FluidCheckpointCodec.encode(before,key->key.on(model));assertEquals(FluidCheckpointCodec.VERSION,image.core().getInt("StateFormat"));
        var after=FluidCheckpointCodec.decode(image,key->key.on(model)).islands().getFirst().snapshot();
        assertEquals(full.graph().pipes(),after.graph().pipes(),"ends, sections, controls, blocked masks and the ports of every pipe");
        assertEquals(PassiveNetwork.PhasePort.LIQUID,after.graph().pipes().get(0).firstPort());assertEquals(PassiveNetwork.PhasePort.VAPOR,after.graph().pipes().get(3).firstPort());
        assertEquals(new FlowControl.Compressor(.01,2.5),after.graph().pipes().get(2).control());
        assertEquals(full.endpointModes(),after.lastResult().orElseThrow().endpointModes(),"the movers' committed modes, the carry input of the next slice (A38)");
        assertArrayEquals(full.averageMassFlows(),after.lastResult().orElseThrow().averageMassFlows());
        // Since format 7: the end flows the island's next job starts from round-trip bit for bit.
        assertArrayEquals(full.endpointFlows(),after.lastResult().orElseThrow().endpointFlows(),"the committed end flows (format 7)");
        assertSameImage(image,FluidCheckpointCodec.encode(FluidCheckpointCodec.decode(image,key->key.on(model)),key->key.on(model)),"a reloaded checkpoint re-encodes to the same bytes");
    }
    /** Format 50 (batch 2026-11-11-aqueous-solvents, FINAL_LANE_REVIEW.md): an island that holds no water runs on its list
     * without water, and its saved key says so. A nitrogen tank's island comes back on the same model, the one its
     * certificate's revision names; the list with water is another model with another revision. A whole list has no form
     * without water. */
    @Test void anIslandWithoutWaterComesBackOnItsOwnModel() {
        var dry=wet.island(List.of("Nitrogen"));var watered=wet.on(List.of("Nitrogen"));
        assertFalse(dry.wet());assertTrue(watered.wet());assertNotEquals(dry.revision(),watered.revision(),"the two models of one list are told apart by their revisions");
        var graph=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,dry.initialNitrogenCharge(1,298.15,150000,()->{}))),List.of());
        var state=new IslandCoordinator.Snapshot(1,4,graph,new IslandClock.Snapshot(350,200,400,100),Optional.empty(),"READY");
        var entry=new FluidCheckpointCodec.IslandEntry("minecraft:overworld",WET,dry.compounds(),dry.wet(),state);
        assertSame(dry,entry.key().on(wet));assertSame(watered,new FluidCheckpointCodec.PackageKey(WET,dry.compounds()).on(wet));
        var image=FluidCheckpointCodec.encode(new FluidCheckpointCodec.Checkpoint(List.of(entry)),key->key.on(wet));
        var loaded=FluidCheckpointCodec.decode(image,key->key.on(wet));var after=loaded.islands().getFirst();
        assertFalse(after.wet(),"the island's water choice round-trips");assertEquals(entry.key(),after.key());
        assertSame(dry,after.key().on(wet),"the reloaded island runs on the model it was saved on");
        var tank=after.snapshot().graph().reservoirs().getFirst();
        assertArrayEquals(graph.reservoirs().getFirst().inventory().moles(),tank.inventory().moles());assertEquals(graph.reservoirs().getFirst().state().internalEnergy(),tank.state().internalEnergy());
        assertSameImage(image,FluidCheckpointCodec.encode(loaded,key->key.on(wet)),"a reloaded checkpoint re-encodes to the same bytes");
        assertTrue(new FluidCheckpointCodec.PackageKey(WET,null,false).wet(),"a whole list always carries water");
    }
    /** Format 31 (batch 2026-11-03-rotating-machinery, W2): machines on their curves, control tag 5. A pump's and a
     * compressor's law (rated flow, head and efficiency, and since format 33 a pump's rated speed), speed and switch come back exactly, and the reloaded checkpoint
     * re-encodes to the same bytes. */
    @Test void machinesOnTheirCurvesRoundTripExactly() {
        var block=new PipeResistance.Geometry(1,.05,.000045,0);
        var nodes=new ArrayList<PassiveNetwork.Reservoir>();for(long id=1;id<=3;id++)nodes.add(new PassiveNetwork.Reservoir(id,0,model.initialNitrogenCharge(1,298.15,150000,()->{})));
        var pump=new FlowControl.Machine(new com.wormzjl.icheme.science.machine.CentrifugalPump(.01,50,.7,1475),.85,true);
        var compressor=new FlowControl.Machine(new com.wormzjl.icheme.science.machine.CentrifugalCompressor(.02,24400,.78),1,false);
        var pipes=List.of(new PassiveNetwork.Pipe(10,0,1,List.of(block),pump,0,null,PassiveNetwork.PhasePort.BULK,PassiveNetwork.PhasePort.BULK),
                new PassiveNetwork.Pipe(11,1,2,List.of(block),compressor,0,null,PassiveNetwork.PhasePort.BULK,PassiveNetwork.PhasePort.BULK));
        var state=new IslandCoordinator.Snapshot(1,4,new PassiveNetwork(nodes,pipes),new IslandClock.Snapshot(350,200,400,100),Optional.empty(),"FULL");
        var image=FluidCheckpointCodec.encode(new FluidCheckpointCodec.Checkpoint(List.of(new FluidCheckpointCodec.IslandEntry("minecraft:overworld",PACKAGE,state))),key->model);
        var after=FluidCheckpointCodec.decode(image,key->model).islands().getFirst().snapshot();
        assertEquals(pump,after.graph().pipes().get(0).control());assertEquals(compressor,after.graph().pipes().get(1).control());
        assertSameImage(image,FluidCheckpointCodec.encode(FluidCheckpointCodec.decode(image,key->model),key->model),"a reloaded checkpoint re-encodes to the same bytes");
    }
    /** Format 51 (batch 2026-11-15-supercritical-fluids, S8): a plunger pump casing, control tag 9, comes back a plunger pump
     * (its displacement, relief rise and rated speed, speed, switch and set points), not the centrifugal pump the generic
     * tag 5 would make of a liquid law. */
    @Test void aPlungerPumpRoundTripsAsItsOwnLaw() {
        var block=new PipeResistance.Geometry(1,.05,.000045,0);
        var nodes=new ArrayList<PassiveNetwork.Reservoir>();for(long id=1;id<=2;id++)nodes.add(new PassiveNetwork.Reservoir(id,0,model.initialNitrogenCharge(1,298.15,150000,()->{})));
        var plunger=new FlowControl.Machine(com.wormzjl.icheme.science.machine.PlungerPump.of(com.wormzjl.icheme.science.machine.PlungerPump.model(2)),.7,true,.002,0);
        var pipes=List.of(new PassiveNetwork.Pipe(10,0,1,List.of(block),plunger,0,null,PassiveNetwork.PhasePort.BULK,PassiveNetwork.PhasePort.BULK));
        var state=new IslandCoordinator.Snapshot(1,4,new PassiveNetwork(nodes,pipes),new IslandClock.Snapshot(350,200,400,100),Optional.empty(),"FULL");
        var image=FluidCheckpointCodec.encode(new FluidCheckpointCodec.Checkpoint(List.of(new FluidCheckpointCodec.IslandEntry("minecraft:overworld",PACKAGE,state))),key->model);
        var after=FluidCheckpointCodec.decode(image,key->model).islands().getFirst().snapshot();
        assertEquals(plunger,after.graph().pipes().getFirst().control());
        assertSameImage(image,FluidCheckpointCodec.encode(FluidCheckpointCodec.decode(image,key->model),key->model),"a reloaded checkpoint re-encodes to the same bytes");
    }
    /** The world ledger's compressor registration comes back exactly; an unknown control kind is refused. */
    @Test void aCompressorRegistrationRoundTripsInTheTopologyUnit() {
        var empty=WorldTopologyLedger.Snapshot.empty(MaterialCatalog.bundled());int count=empty.basis().components().size();
        var nitrogen=new double[count];nitrogen[com.wormzjl.icheme.science.material.MaterialTestBasis.NITROGEN]=1;
        var device=PhysicalFluidTopology.Device.builder(4,new PhysicalFluidTopology.Position("minecraft:overworld",3,64,-3),com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.PIPE,
                PhysicalFluidTopology.Direction.EAST,new PipeResistance.Geometry(1,.05,.000045,0),new FlowControl.Compressor(.05,3)).build();
        var world=new WorldTopologyLedger.Snapshot(12,9,Map.of(4L,new WorldTopologyLedger.Registration(device,new FluidDeviceSpec(1,298.15,101325,nitrogen),2)),List.of(),
                WorldTopologyLedger.MaterialTotal.empty(count),WorldTopologyLedger.MaterialTotal.empty(count),empty.basis());
        var bytes=FluidCheckpointCodec.encodeTopology(world);var decoded=FluidCheckpointCodec.decodeTopology(bytes,12,key->key.on(model));
        assertEquals(world.active(),decoded.active());assertArrayEquals(bytes,FluidCheckpointCodec.encodeTopology(decoded));
        // The control is saved by its kind's name: a name this build does not know is refused.
        var corrupt=CheckpointImages.renamed(bytes,"compressor","compressar");
        assertTrue(assertThrows(IllegalArgumentException.class,()->FluidCheckpointCodec.decodeTopology(corrupt,12,key->key.on(model))).getMessage().contains("unknown control compressar"),"an unknown control kind is refused");
    }

    // ---------------- solids name their records: crystals beside custom solids (D23, milestone M4) ----------------

    private static final String PILOT="icheme:pilot_cryogenic";
    /** One pilot vessel, 0.1 m3 of 10 % CO2 in N2 at 170 K and 1 MPa (below its 192.75 K frost point) with 1 kg of the
     * demo particle, after one 5 s interval: its refresh has deposited CO2-I beside the particles. */
    private static PassiveNetwork depositedVessel(FluidThermodynamics pilot) {
        double[] z={.9,0,0,.1,0};var unit=pilot.flashTP(170,1e6,z,()->{});double[] n=z.clone();for(int i=0;i<n.length;i++)n[i]*=.1/unit.volume();
        var particles=new SolidInventory(List.of(new SolidInventory.Population(pilot.solids.require("icheme:demo_particle"),ParticleSize.micrometres("100"),1)));
        var vessel=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(101,0,pilot.flashTP(170,1e6,n,()->{}).withSolids(particles))),List.of());
        return new PassiveIntervalSolver(pilot).solve(vessel,5,PassiveIntervalSolver.Settings.defaults(),()->{}).graph();
    }
    /** {@code graph} with its vessel holding {@code solids}: a stock the codec writes as it is given. */
    private static PassiveNetwork holding(PassiveNetwork graph,SolidInventory solids) {
        var node=graph.reservoirs().getFirst();var inventory=node.inventory();
        return new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(node.id(),node.elevation(),node.state().withSolids(solids),node.kind(),
                new PassiveNetwork.Inventory(inventory.volume(),inventory.moles(),inventory.internalEnergy(),solids))),graph.pipes());
    }
    private static SolidInventory replaced(SolidInventory solids,SolidMaterial from,SolidMaterial to) {
        return new SolidInventory(solids.populations().stream().map(p->p.material().equals(from)?new SolidInventory.Population(to,p.size(),p.massKg()):p).toList());
    }
    private static FluidCheckpointCodec.Checkpoint island(PassiveNetwork graph) {
        var state=new IslandCoordinator.Snapshot(1,4,graph,new IslandClock.Snapshot(350,200,400,100),Optional.empty(),"READY");
        return new FluidCheckpointCodec.Checkpoint(List.of(new FluidCheckpointCodec.IslandEntry("minecraft:overworld",PILOT,state)));
    }
    /**
     * Crystals ride the solids encoding (owner decision D23): a population's id names its record in the island's package,
     * a crystal it admits or a custom solid. An id naming no record of the package, or saved constants that are not the
     * record's, are refused with the fresh-world instruction; a deposited CO2-I comes back as the package's crystal
     * record (component and energy offset included) beside the custom particles, bit for bit, and re-encodes to the same
     * bytes. A crystal record and a custom solid never share an id, so an id names one record.
     */
    @Test void aCrystalIsReadBackAsItsRecordBesideACustomSolidAndAnIdNamingNoRecordIsRefused() {
        var pilot=FluidTestSupport.model(com.wormzjl.icheme.science.material.PilotCryogenicTestCatalog.withPilot(),PILOT);
        var graph=depositedVessel(pilot);var solids=graph.reservoirs().getFirst().inventory().solids();
        assertEquals(1,solids.crystals().size(),"the refresh deposited CO2-I: "+solids);assertEquals(2,solids.populations().size(),"beside the particles: "+solids);
        var crystal=solids.crystals().getFirst().material();assertEquals("icheme:crystal_carbon_dioxide_i",crystal.id());
        var foreign=new SolidMaterial("icheme:crystal_methane_i",crystal.revision(),crystal.density(),crystal.heatCapacity(),new SolidMaterial.Crystal("Methane",crystal.crystal().energyOffset()));
        var unknown=FluidCheckpointCodec.encode(island(holding(graph,replaced(solids,crystal,foreign))),key->pilot);
        var refusal=assertThrows(IllegalArgumentException.class,()->FluidCheckpointCodec.decode(unknown,key->pilot)).getMessage();
        assertTrue(refusal.contains("icheme:crystal_methane_i")&&refusal.contains(PILOT)&&refusal.contains("this data does not have"),refusal);
        var denser=new SolidMaterial(crystal.id(),crystal.revision(),crystal.density()*1.001,crystal.heatCapacity(),crystal.crystal());
        var changed=FluidCheckpointCodec.encode(island(holding(graph,replaced(solids,crystal,denser))),key->pilot);
        refusal=assertThrows(IllegalArgumentException.class,()->FluidCheckpointCodec.decode(changed,key->pilot)).getMessage();
        assertTrue(refusal.contains("Saved solid properties differ")&&refusal.contains(crystal.id()),refusal);
        var image=FluidCheckpointCodec.encode(island(graph),key->pilot);var loaded=FluidCheckpointCodec.decode(image,key->pilot);
        var back=loaded.islands().getFirst().snapshot().graph().reservoirs().getFirst().inventory();
        assertEquals(graph.reservoirs().getFirst().inventory(),back,"the vessel's stock, crystal and particles, bit for bit");
        assertEquals(crystal.crystal(),back.solids().crystals().getFirst().material().crystal(),"the crystal's component and energy offset");
        assertSameImage(image,FluidCheckpointCodec.encode(loaded,key->pilot),"a reloaded crystal checkpoint re-encodes to the same bytes");
        var resources=new HashMap<>(MaterialCatalog.bundled().resources());
        resources.put("data/icheme/materials/solids/dry_ice.json","{\"schema_version\":1,\"id\":\""+crystal.id()+"\",\"revision\":\"r1\",\"density_kg_per_m3\":1562,\"heat_capacity_j_per_kg_kelvin\":1200}");
        assertTrue(assertThrows(IllegalArgumentException.class,()->MaterialCatalog.parse(resources)).getMessage().contains("a solid id names one record"));
    }

    // ---------------- tags (batch 2026-11-16-solute-reaction-system, WP2c: state format 54) ----------------

    private static final FluidThermodynamics REFINERY=FluidTestSupport.model(MaterialCatalog.bundled(),"icheme:refinery");
    /** An island of the refinery package on nitrogen, two crude cuts and the water. */
    private static final FluidThermodynamics LINE=REFINERY.on(List.of("Nitrogen","crude_pc05","crude_pc11"));
    private static final PipeResistance.Geometry TEN_METRES=new PipeResistance.Geometry(10,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final long LINE_GENERATOR=1,LINE_TANK=2;

    /** {@code volume} m3 of nitrogen with 1 mol % of crude_pc05, a vapour at 400 K, at {@code p}. */
    private static FluidThermodynamics.State lineGas(double p,double volume) {
        var ids=LINE.components();var n=new double[ids.size()];n[ids.indexOf("Nitrogen")]=.99;n[ids.indexOf("crude_pc05")]=.01;
        var unit=LINE.flashTP(400,p,n,()->{});for(int c=0;c<n.length;c++)n[c]*=volume/unit.volume();
        return LINE.flashTP(400,p,n,()->{});
    }
    /** {@code node} holding its default contents times {@code factor}, explicitly. */
    private static PassiveNetwork.Reservoir stating(PassiveNetwork.Reservoir node,double factor) {
        var moles=node.inventory().moles();var kg=LINE.tagModel().defaults(moles).kg();
        for(var row:kg)for(int c=0;c<row.length;c++)row[c]*=factor;
        return new PassiveNetwork.Reservoir(node.id(),node.elevation(),node.state(),node.kind(),node.inventory().withTags(com.wormzjl.icheme.science.solute.TagSet.of(kg,moles.length)));
    }
    /**
     * A 1.5 bar generator stating three times its default contents, a 1 m3 tank stating twice its own, a junction, a second
     * tank and a 1 atm void in a line, every pipe 10 m of 5 cm (TagLedgerTest's line).
     */
    private static PassiveNetwork taggedLine() {
        var generator=stating(new PassiveNetwork.Reservoir(LINE_GENERATOR,0,lineGas(1.5e5,1),PassiveNetwork.NodeKind.GENERATOR),3);
        var a=stating(new PassiveNetwork.Reservoir(LINE_TANK,0,lineGas(1.3e5,1)),2);
        var junction=new PassiveNetwork.Reservoir(3,0,lineGas(1.2e5,1),PassiveNetwork.NodeKind.JUNCTION);
        var b=new PassiveNetwork.Reservoir(4,0,lineGas(1.1e5,1));
        var sink=new PassiveNetwork.Reservoir(5,0,lineGas(101325,1),PassiveNetwork.NodeKind.VOID);
        return PassiveNetwork.mintJunctions(new PassiveNetwork(List.of(generator,a,junction,b,sink),List.of(new PassiveNetwork.Pipe(11,0,1,TEN_METRES),
                new PassiveNetwork.Pipe(12,1,2,TEN_METRES),new PassiveNetwork.Pipe(13,2,3,TEN_METRES),new PassiveNetwork.Pipe(14,3,4,TEN_METRES))),LINE);
    }
    private static FluidCheckpointCodec.IslandEntry lineEntry(IslandCoordinator.Snapshot snapshot) {
        return new FluidCheckpointCodec.IslandEntry("minecraft:overworld","icheme:refinery",LINE.compounds(),true,snapshot);
    }
    private static Map<Long,com.wormzjl.icheme.science.solute.TagSet> tagsById(PassiveNetwork graph) {
        var out=new TreeMap<Long,com.wormzjl.icheme.science.solute.TagSet>();
        for(var n:graph.reservoirs())out.put(n.id(),n.inventory().tags());
        return out;
    }

    /**
     * State format 54: a node's tags, the generator's, a vessel's and a junction's, come back bit for bit, a node without
     * them without them, and the last interval's tag bookings with them; the reloaded checkpoint re-encodes to the same bytes.
     */
    @Test void tagsOnAVesselAJunctionAndAGeneratorRoundTripBitForBitWithTheIntervalsBookings() {
        var solved=new PassiveIntervalSolver(LINE).solve(taggedLine(),5,PassiveIntervalSolver.Settings.defaults(),()->{});
        assertFalse(solved.tagBoundaries().isEmpty(),"the interval booked what crossed its boundary");
        var graph=solved.graph();
        for(var kind:List.of(PassiveNetwork.NodeKind.GENERATOR,PassiveNetwork.NodeKind.RESERVOIR,PassiveNetwork.NodeKind.JUNCTION))
            assertTrue(graph.reservoirs().stream().anyMatch(n->n.kind()==kind&&n.inventory().tags()!=null),kind+" holds tags");
        var state=new IslandCoordinator.Snapshot(1,4,graph,new IslandClock.Snapshot(350,200,400,100),Optional.of(solved),"FULL");
        var image=FluidCheckpointCodec.encode(new FluidCheckpointCodec.Checkpoint(List.of(lineEntry(state))),key->key.on(REFINERY));
        var loaded=FluidCheckpointCodec.decode(image,key->key.on(REFINERY));var after=loaded.islands().getFirst().snapshot();
        assertEquals(tagsById(graph),tagsById(after.graph()),"every node's tags, bit for bit, none where none were");
        assertEquals(solved.tagBoundaries(),after.lastResult().orElseThrow().tagBoundaries(),"the interval's tag bookings");
        assertSameImage(image,FluidCheckpointCodec.encode(loaded,key->key.on(REFINERY)),"a reloaded checkpoint re-encodes to the same bytes");
    }

    /**
     * State format 55 (batch 2026-11-27-port-lines-and-desalter-unit, WP2, option (z4) of batch 2026-11-24-test-world-desalter):
     * a junction's placeholder mark, bit 1 of the node's flag byte beside its tags' bit 0, comes back; every other node
     * comes back without one.
     */
    @Test void aJunctionsPlaceholderMarkRoundTrips() {
        var solved=new PassiveIntervalSolver(LINE).solve(taggedLine(),5,PassiveIntervalSolver.Settings.defaults(),()->{});
        var nodes=new ArrayList<>(solved.graph().reservoirs());int junction=-1;
        for(int i=0;i<nodes.size();i++)if(nodes.get(i).junction()){junction=i;var n=nodes.get(i);nodes.set(i,new PassiveNetwork.Reservoir(n.id(),n.elevation(),n.state(),n.kind(),n.inventory().withPlaceholder(true)));}
        assertTrue(junction>=0&&nodes.get(junction).inventory().tags()!=null,"the line's junction holds tags, so both bits are set");
        var graph=new PassiveNetwork(nodes,solved.graph().pipes(),solved.graph().scheduledTransfers());
        var state=new IslandCoordinator.Snapshot(1,4,graph,new IslandClock.Snapshot(350,200,400,100),Optional.of(solved),"FULL");
        var image=FluidCheckpointCodec.encode(new FluidCheckpointCodec.Checkpoint(List.of(lineEntry(state))),key->key.on(REFINERY));
        var after=FluidCheckpointCodec.decode(image,key->key.on(REFINERY)).islands().getFirst().snapshot().graph();
        for(int i=0;i<nodes.size();i++)assertEquals(i==junction,after.reservoirs().get(i).inventory().placeholder(),"node "+nodes.get(i).id()+"'s mark");
        assertEquals(tagsById(graph),tagsById(after),"the tags beside the mark, bit for bit");
    }

    /**
     * WP4d-1: a debt on an account (acid_chloride below 0 on the tank's light cut) round-trips bit for bit; a negative amount
     * on any other tag (salt) fails the state.
     */
    @Test void aDebtOnAnAccountRoundTripsAndANegativeOnAnotherTagFailsTheState() {
        var graph=taggedLine();var axis=LINE.tagModel();int acid=-1,salt=-1;
        for(int t=0;t<axis.tagCount();t++){var id=axis.tags().get(t).id();if(id.equals("acid_chloride"))acid=t;if(id.equals("salt"))salt=t;}
        var nodes=new ArrayList<>(graph.reservoirs());var tank=nodes.get(1);var kg=tank.inventory().tags().kg();kg[acid][LINE.components().indexOf("crude_pc05")]=-2.5e-5;
        nodes.set(1,new PassiveNetwork.Reservoir(tank.id(),tank.elevation(),tank.state(),tank.kind(),tank.inventory().withTags(axis.set(kg))));
        var debt=new PassiveNetwork(nodes,graph.pipes(),graph.scheduledTransfers());
        var state=new IslandCoordinator.Snapshot(1,4,debt,new IslandClock.Snapshot(350,200,400,100),Optional.empty(),"FULL");
        var image=FluidCheckpointCodec.encode(new FluidCheckpointCodec.Checkpoint(List.of(lineEntry(state))),key->key.on(REFINERY));
        var after=FluidCheckpointCodec.decode(image,key->key.on(REFINERY)).islands().getFirst().snapshot();
        assertEquals(tagsById(debt),tagsById(after.graph()),"the debt, bit for bit");
        assertEquals(-2.5e-5,after.graph().reservoirs().get(1).inventory().tags().get(acid,LINE.components().indexOf("crude_pc05")));
        // A negative salt, written through a mask that accepts it, is refused on the island's axis.
        var mask=new boolean[axis.tagCount()];java.util.Arrays.fill(mask,true);var bad=tank.inventory().tags().kg();bad[salt][LINE.components().indexOf("crude_pc05")]=-1e-9;
        nodes.set(1,new PassiveNetwork.Reservoir(tank.id(),tank.elevation(),tank.state(),tank.kind(),tank.inventory().withTags(com.wormzjl.icheme.science.solute.TagSet.of(bad,bad[0].length,mask))));
        var wrong=new IslandCoordinator.Snapshot(1,4,new PassiveNetwork(nodes,graph.pipes(),graph.scheduledTransfers()),new IslandClock.Snapshot(350,200,400,100),Optional.empty(),"FULL");
        var badImage=FluidCheckpointCodec.encode(new FluidCheckpointCodec.Checkpoint(List.of(lineEntry(wrong))),key->key.on(REFINERY));
        var refused=assertThrows(RuntimeException.class,()->FluidCheckpointCodec.decode(badImage,key->key.on(REFINERY)));
        assertTrue(String.valueOf(refused.getMessage()).contains("not negative"),refused.getMessage());
    }

    /**
     * A certified island whose base holds tags, saved three intervals past its base: it reloads exactly, its certificate
     * restored on the island's model, and the graph the load materialises at the committed tick holds the tags the island
     * held before the save, bit for bit (WP2 decision D-j: a load and a materialisation agree).
     */
    @Test void aCertifiedIslandWithATaggedBaseReloadsExactlyWithItsTagsAtTheCommittedTick() {
        var rig=new CertifyingRig(new CertificatePolicy(true,1e-6,1e-3,5,2,0),LINE,0);
        rig.register(1,taggedLine());
        for(int i=0;i<40_000&&rig.stored(1).certificate().isEmpty();i++)rig.tick();
        var saved=rig.stored(1).certificate().orElseThrow().saved().orElseThrow();
        assertTrue(saved.interval().result().graph().reservoirs().stream().anyMatch(n->n.id()==LINE_TANK&&n.inventory().tags()!=null),"the base holds tags");
        long duration=saved.interval().endTick()-saved.interval().startTick();
        rig.run(saved.baseTick()+3*duration-rig.epoch[0]);
        var before=rig.read(1);
        assertEquals(saved.baseTick()+3*duration,before.clock().committedTick());assertTrue(before.certificate().isPresent(),"still certified");
        var store=FluidCheckpointStore.memory();
        store.commit(store.prepare(new FluidCheckpointCodec.Checkpoint(List.of(lineEntry(before))),Optional.of(CertifyingRig.Islands.world(rig.epoch[0])),rig.epoch[0],key->key.on(REFINERY)));
        var image=store.image();
        var loaded=FluidCheckpointStore.memory(image).load(image.core(),key->key.on(REFINERY),MaterialCatalog.bundled());
        assertEquals(FluidCheckpointStore.Route.EXACT,loaded.route(),loaded.reason());
        var after=loaded.checkpoint().islands().getFirst().snapshot();
        assertTrue(after.certificate().isPresent(),"the certificate is restored");
        assertEquals(before.clock().committedTick(),after.clock().committedTick());
        assertNotNull(tagsById(after.graph()).get(LINE_TANK));
        assertEquals(tagsById(before.graph()),tagsById(after.graph()),"graphAt(committed) of the restored certificate holds the tags held before the save");
    }

    /**
     * State format 57 (batch 2026-12-04-steam-generation, WP1): the state names its tags. Data that gained a tag loads the
     * state exactly, the new tag 0 and every other by id; data that lost a tag the state lists refuses the state, and the
     * load rebuilds the world from its facts, where the tags are kept by id.
     */
    @Test void aStateNamesItsTagsSoAnAddedTagLoadsExactlyAndARemovedOneSendsTheLoadToTheFacts() {
        var world=new EventPathWorld();var catalog=EventPathWorld.CATALOG;
        long generator=world.place(0,64,0,com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.GENERATOR,PhysicalFluidTopology.Direction.EAST,
                new FluidDeviceSpec(1,298.15,150000,FluidDeviceSpec.water(catalog).composition()).withContents(Map.of("salt",Map.of("Water",1e-3))),.05);
        world.place(1,64,0,com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.PIPE,PhysicalFluidTopology.Direction.EAST,.05);
        long tank=world.place(2,64,0,com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.RESERVOIR,PhysicalFluidTopology.Direction.EAST,new FluidDeviceSpec(1,298.15,101325,FluidDeviceSpec.nitrogen(catalog).composition()),.05);
        world.runTo(200);
        var network=FluidTestSupport.networkModel();
        var store=FluidCheckpointStore.memory();store.commit(store.prepare(new FluidCheckpointCodec.Checkpoint(world.entries()),Optional.of(world.ledger.snapshot()),world.ledger.onlineTick(),key->key.on(network)));
        var image=store.image();
        assertEquals(FluidCheckpointStore.Route.EXACT,FluidCheckpointStore.memory(image).load(image.core(),key->key.on(network),catalog).route());
        // The same data with one more tag, a copy of salt under another id.
        var resources=new HashMap<>(catalog.resources());
        var salt=com.google.gson.JsonParser.parseString(resources.get("data/icheme/materials/solutes/salt.json")).getAsJsonObject();
        salt.addProperty("id","zz_trace");salt.addProperty("revision","zz_trace-r1");resources.put("data/icheme/materials/solutes/zz_trace.json",salt.toString());
        var wider=MaterialCatalog.parse(resources);var widerModel=FluidThermodynamics.forNetwork(wider,com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog.networkPackage(wider));
        assertEquals(network.tagModel().tagCount()+1,widerModel.tagModel().tagCount());
        var widened=FluidCheckpointStore.memory(image).load(image.core(),key->key.on(widerModel),wider);
        assertEquals(FluidCheckpointStore.Route.EXACT,widened.route(),"an added tag keeps the state: "+widened.reason());
        double savedSalt=heldTag(world.entries(),tank,network,"salt");assertTrue(savedSalt>0,"the tank holds salt");
        assertEquals(savedSalt,heldTag(widened.checkpoint().islands(),tank,widerModel,"salt"),"its salt by id, bit for bit");
        assertEquals(0,heldTag(widened.checkpoint().islands(),tank,widerModel,"zz_trace"),"none of the added tag");
        // The same data less a tag the state lists (hardness, which no preset names), and less the records that name it: the
        // catalogue refuses a reaction or a water chemistry naming an absent tag, so a data set drops a tag with its records (as withoutLightCracking does).
        var fewer=new HashMap<>(catalog.resources());assertNotNull(fewer.remove("data/icheme/materials/solutes/hardness.json"));
        assertNotNull(fewer.remove("data/icheme/materials/reactions/hardness_in_water.json"));
        assertNotNull(fewer.remove("data/icheme/materials/aqueous/hardness.json"));
        var narrower=MaterialCatalog.parse(fewer);var narrowerModel=FluidThermodynamics.forNetwork(narrower,com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog.networkPackage(narrower));
        assertEquals(network.tagModel().tagCount()-1,narrowerModel.tagModel().tagCount());
        var loaded=FluidCheckpointStore.memory(image).load(image.core(),key->key.on(narrowerModel),narrower);
        assertEquals(FluidCheckpointStore.Route.FACTS,loaded.route());
        assertTrue(loaded.reason().contains("holds tag hardness, which the island model lacks"),loaded.reason());
        // The facts keep the vessel's salt by id, on the narrower axis.
        assertEquals(savedSalt,heldTag(loaded.checkpoint().islands(),tank,narrowerModel,"salt"),"the tank is rebuilt with its salt");
        assertTrue(world.ledger.active().containsKey(generator));
    }
    /** The kg of tag {@code id} node {@code node} of {@code entries} holds, on {@code model}'s axis; NaN where the node is absent or holds no tags. */
    private static double heldTag(List<FluidCheckpointCodec.IslandEntry> entries,long node,FluidThermodynamics model,String id) {
        int t=FluidFacts.tagIds(model).indexOf(id);
        for(var entry:entries)for(var n:entry.snapshot().graph().reservoirs())if(n.id()==node)return n.inventory().tags()==null?Double.NaN:n.inventory().tags().total(t);
        return Double.NaN;
    }
}
