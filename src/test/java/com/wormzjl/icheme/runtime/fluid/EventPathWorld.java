package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.BoundedCpuSolveService;
import com.wormzjl.icheme.runtime.ProcessSolveJobs;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import com.wormzjl.icheme.science.fluid.thermo.TestPhases;

/**
 * A world on the event path for the hold-class gates (phase-ports batch, "Hold class ..." sections of
 * PHASE_PORTS_REVIEW.md): the real {@link PhysicalRegistry} and {@link IslandCoordinator} with one synchronous worker, run
 * tick by tick as {@code FluidWorldAuthority.tick} runs, blocks placed through {@link PhysicalRegistry#submit} as
 * {@code FluidWorldAuthority.place} places them, with the control, spec and bore a player set at placement. The same world
 * as the placement-sequence fuzz ({@code tools/phase-ports-probes/hold-fuzz/}), which found the classes.
 */
class EventPathWorld {
    static final String DIM="minecraft:overworld";
    static final MaterialCatalog CATALOG=MaterialCatalog.bundled();
    record Held(long tick,long island,long committed,String status) {}

    /** The world's material catalog: the bundled one, or another catalog's network package (a cold world). */
    final MaterialCatalog catalog;
    final FluidThermodynamics model;
    final WorldTopologyLedger ledger;
    final Map<Long,IslandCoordinator.Attempt> attempts=new LinkedHashMap<>();
    final Map<Long,ProcessSolveJobs.FluidIslandCommand> commands=new HashMap<>();
    final int workers;long requests;
    /** Every published HELD status, with the online tick it was published at. */
    final List<Held> held=new ArrayList<>();
    final IslandCoordinator coordinator;
    final PhysicalRegistry registry;
    /** The removals of every committed topology batch, in order. */
    final List<Set<Long>> committedRemovals=new ArrayList<>();
    /** Run in each tick between the topology events and the solves, where a placed island is installed and not yet solved. */
    Runnable beforeSolves=()->{};
    /** Online ticks a job takes to complete: 0, within the tick it was dispatched in (a worker timing, batch 2026-10-28-column-operation). */
    int lag;
    private final Map<Long,Long> submitted=new HashMap<>();

    /** The time factor of a world built with no model: factor 1, which a tool's factor sweep sets (tools/minecraft-time-delta/worlds/). */
    static com.wormzjl.icheme.science.fluid.SimulationTime time=com.wormzjl.icheme.science.fluid.SimulationTime.ONLINE;
    /** {@code model} at that factor: itself at factor 1. */
    static FluidThermodynamics timed(FluidThermodynamics model){return time==com.wormzjl.icheme.science.fluid.SimulationTime.ONLINE?model:model.withTime(time);}
    /** A world with one synchronous worker. */
    EventPathWorld(){this(1);}
    /** A world whose worker pool has {@code workers} slots: 0 (no solve) or 1 (a synchronous worker). */
    EventPathWorld(int workers){this(workers,WorldTopologyLedger.Snapshot.empty(CATALOG),List.of());}
    /** The checkpoint entries of this world's islands, each on its own compound list (what FluidWorldAuthority saves). */
    List<FluidCheckpointCodec.IslandEntry> entries(){return coordinator.snapshots().stream().map(s->coordinator.entry(DIM,FluidPresetCatalog.NETWORK_PACKAGE,s)).toList();}
    /** Snapshot {@code s} of a live island on the world list, its amounts mapped by compound id (zero compounds are inert), as the presentation reads it. */
    IslandCoordinator.Snapshot onWorld(IslandCoordinator.Snapshot s){return presented.of(s,coordinator.model(s.id()),model);}
    private final IslandSets.Presented presented=new IslandSets.Presented();
    /** The graph of live island {@code s} evaluated on the world list, to solve on the world model (a state zero outside the island's compounds evaluates bit for bit alike). */
    PassiveNetwork worldGraph(IslandCoordinator.Snapshot s){return IslandSets.graph(s.graph(),coordinator.model(s.id()),model);}
    /** Snapshots built on the whole network package's axis as checkpoint entries. */
    static List<FluidCheckpointCodec.IslandEntry> whole(List<IslandCoordinator.Snapshot> islands){return islands.stream().map(s->new FluidCheckpointCodec.IslandEntry(DIM,FluidPresetCatalog.NETWORK_PACKAGE,s)).toList();}
    /** The world {@code saved} ({@code world.ledger.snapshot()}) and {@code islands} ({@code world.entries()})
     * reload to, as {@code FluidWorldAuthority} starts: the ledger, every saved island registered, then the registry loaded. */
    EventPathWorld(int workers,WorldTopologyLedger.Snapshot saved,List<FluidCheckpointCodec.IslandEntry> islands) {
        this(workers,saved,islands,List.of());
    }
    /** That reload with the flowmeters the accessory store holds on {@code flowmeters}, given to the registry before it loads. */
    EventPathWorld(int workers,WorldTopologyLedger.Snapshot saved,List<FluidCheckpointCodec.IslandEntry> islands,Collection<Long> flowmeters) {
        this(workers,saved,islands,CATALOG,timed(FluidTestSupport.networkModel()),flowmeters);
    }
    /** A world with one synchronous worker on {@code catalog}, whose network model is {@code model}
     * ({@code FluidThermodynamics.forNetwork} of its network package): built and run inside that catalog's
     * {@code MaterialRuntime} context, as the cold placement fuzz runs a seed. A block placed without a spec holds a 1 m3
     * nitrogen charge of that catalog. */
    EventPathWorld(MaterialCatalog catalog,FluidThermodynamics model){this(1,WorldTopologyLedger.Snapshot.empty(catalog),List.of(),catalog,model,List.of());}
    /** A reload on {@code catalog}, inside its runtime context as above. */
    EventPathWorld(int workers,WorldTopologyLedger.Snapshot saved,List<FluidCheckpointCodec.IslandEntry> islands,MaterialCatalog catalog,FluidThermodynamics model,Collection<Long> flowmeters) {
        this.workers=workers;this.catalog=catalog;this.model=model;ledger=new WorldTopologyLedger(saved);
        coordinator=new IslandCoordinator(new IslandCoordinator.Dispatcher() {
            public int availableWorkers(){return workers-attempts.size();}
            public long nextRequestId(){return ++requests;}
            public boolean submit(IslandCoordinator.Attempt attempt,ProcessSolveJobs.FluidIslandCommand command){attempts.put(attempt.slice().requestId(),attempt);submitted.put(attempt.slice().requestId(),ledger.onlineTick());commands.put(attempt.slice().requestId(),command);return true;}
            public void cancel(long request){}
        },changed->{for(var s:changed)if(s.status().startsWith("HELD"))held.add(new Held(ledger.onlineTick(),s.id(),s.clock().committedTick(),s.status()));},
                ()->0L,new IslandCoordinator.Settings(IslandCoordinator.Settings.DEFAULT_HARD_BUDGET_NANOS,IslandCoordinator.Settings.DEFAULT_SOFT_BUDGET_NANOS,64,false,100,CertificatePolicy.defaults()).withTime(model.time()),ledger::onlineTick);
        registry=new PhysicalRegistry(ledger,model,InlineFilter.empty(),new PhysicalRegistry.Host() {
            public IslandCoordinator coordinator(){return coordinator;}
            public void topology(String dimension,Set<UUID> events,Set<Long> affected,List<IslandCoordinator.Replacement> replacements,long committed,long online,
                                 Map<Long,PassiveNetwork.Reservoir> additions,Set<Long> removals,Map<Long,InlineFilter> releasedFilters,Runnable commit) {
                assertEquals(DIM,dimension);coordinator.topology(events,affected,replacements,model,committed,online,additions,removals,releasedFilters,commit);
            }
            public boolean acceptsRecovery(UUID player){return true;}
            // W3b option A: a running column's outlet names its compounds and Water (as FluidWorldAuthority's host does).
            public Set<String> portCompounds(long port,java.util.function.LongFunction<WorldTopologyLedger.Registration> registration) {
                // A cut unit's port or a boiler's safety outlet (D4), by its unit's kind (as FluidWorldAuthority's host does).
                if(UnitPorts.owner(port)!=0) {
                    var unit=registration.apply(UnitPorts.owner(port));
                    if(BoilerCut.cut(unit))return boilers==null?Set.of():boilers.compoundsOf(port);
                    if(DesalterCut.cut(unit))return cut==null?Set.of():cut.compoundsOf(port);
                    if(ReactorCut.cut(unit))return reactors==null?Set.of():reactors.compoundsOf(port);
                    if(PurifierCut.cut(unit))return purifiers==null?Set.of():purifiers.compoundsOf(port);
                    if(StorageCut.cut(unit))return storages==null?Set.of():storages.compoundsOf(port);
                    if(CheckCut.valve(unit))return checks==null?Set.of():checks.compounds(port);
                    return Set.of();
                }
                var column=columns==null?Set.<String>of():columns.compounds(port);var converter=converters==null?Set.<String>of():converters.compounds(port);
                if(converter.isEmpty())return column;var all=new java.util.TreeSet<>(column);all.addAll(converter);return all;
            }
            public void refused(UUID event,String reason){}
            public void committed(Set<Long> removed,Set<Long> recompiled){committedRemovals.add(removed);if(columns!=null)columns.committed();}
        });
        for(var island:islands)coordinator.register(island.snapshot(),island.key().on(model));
        registry.flowmeters(flowmeters);registry.load();
        // The cut desalters (the island cut) and the check valves, wired as FluidWorldAuthority wires them; a test that sets its own ports replaces them.
        cut=new DesalterCut(ledger,coordinator,registry::portOwner,model);checks=new CheckCut(ledger,coordinator,registry::portOwner,model);coordinator.ports(units());
    }
    /** The check valves (batch 2026-12-25-amine-absorption). */
    CheckCut checks;
    /** Every cut this world runs: the desalters, the check valves and those a test asked for. */
    IslandCoordinator.Ports units() {
        IslandCoordinator.Ports all=IslandCoordinator.Ports.both(cut,checks);
        for(var more:new IslandCoordinator.Ports[]{boilers,reactors,purifiers,storages})if(more!=null)all=IslandCoordinator.Ports.both(all,more);
        return all;
    }
    /** The cut desalters' accounts and port plans (batch 2026-11-24-test-world-desalter). */
    DesalterCut cut;
    /** The boiler units, where a test runs them ({@link #boilers()}; steam generation batch, WP3). */
    BoilerCut boilers;
    /** Runs the boiler units beside the desalters, as FluidWorldAuthority wires them, their steam table built at once. */
    BoilerCut boilers() {
        boilers=new BoilerCut(ledger,coordinator,registry::portOwner,model);
        coordinator.ports(units());
        return boilers;
    }
    /** The trickle-bed reactor units, where a test runs them ({@link #reactors()}; batch 2026-12-11-catalyst-trickle-bed, W2). */
    ReactorCut reactors;
    /** Runs the reactor units beside the desalters (and the boilers, where a test runs them), as FluidWorldAuthority wires them; tables solved at once. */
    ReactorCut reactors() {
        reactors=new ReactorCut(ledger,coordinator,registry::portOwner,model);
        coordinator.ports(units());
        return reactors;
    }
    /** The gas purifier units, where a test runs them ({@link #purifiers()}; batch 2026-12-23-test-world-hydroprocessing, PG). */
    PurifierCut purifiers;
    /** The adsorber sets' beds by identity: what the structure's shape gives in a world. A set with none is shut. */
    final Map<Long,AdsorberCharge.Size> beds=new HashMap<>();
    /** Runs the purifier units beside the desalters, as FluidWorldAuthority wires them; bed cycles solved at once. */
    PurifierCut purifiers() {
        purifiers=new PurifierCut(ledger,coordinator,registry::portOwner,model);
        purifiers.operation().sizes(beds::get);
        coordinator.ports(units());
        return purifiers;
    }
    /** The storage tanks, where a test runs them ({@link #storages()}; batch 2026-12-25-amine-absorption). */
    StorageCut storages;
    /** Runs the storage tanks beside the desalters, as FluidWorldAuthority wires them; their tables solved at once. */
    StorageCut storages() {
        storages=new StorageCut(ledger,coordinator,registry::portOwner,model);
        coordinator.ports(units());
        return storages;
    }
    /** A storage tank as a structure registers it: a marked open vessel of {@code geometry} with its ports, holding {@code charge} (null: nothing). */
    long placeStorage(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,StartingCharge charge) {
        long id=ledger.nextIdentity();
        var device=PhysicalFluidTopology.Device.builder(id,node,Kind.RESERVOIR,PhysicalFluidTopology.Direction.NORTH,new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),new FlowControl.Passive()).ports(ports).build();
        var spec=new FluidDeviceSpec(geometry.capacity(),298.15,101325,FluidDeviceSpec.nitrogen(catalog).composition(),SlurryFeed.NONE,geometry.height(),true,geometry,null).withStorage(true);
        registry.submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(device,spec,0,charge))),id+1,null);
        return id;
    }
    /** An adsorber set as a structure registers it: an empty reservoir of {@code geometry} with its ports and its product's set pressure, Pa. It is uncharged. */
    long placePurifier(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,double set) {
        return placePurifier(node,ports,geometry,new FluidDeviceSpec.Purifier(set));
    }
    /** {@link #placePurifier(PhysicalFluidTopology.Position,List,com.wormzjl.icheme.science.fluid.network.VesselGeometry,double)} with every setting of {@code settings}. */
    long placePurifier(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,FluidDeviceSpec.Purifier settings) {
        long id=ledger.nextIdentity();
        var device=PhysicalFluidTopology.Device.builder(id,node,Kind.RESERVOIR,PhysicalFluidTopology.Direction.NORTH,new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),new FlowControl.Passive()).ports(ports).build();
        var spec=new FluidDeviceSpec(geometry.capacity(),298.15,101325,FluidDeviceSpec.nitrogen(catalog).composition(),SlurryFeed.NONE,geometry.height(),false,geometry,null).withPurifier(settings);
        registry.submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(device,spec,0))),id+1,null);
        return id;
    }
    /** A trickle-bed reactor as a structure registers it (W2.1): an empty reservoir of {@code geometry} with its ports and its reactor facts. */
    long placeReactor(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,FluidDeviceSpec.Reactor reactor) {
        long id=ledger.nextIdentity();
        var device=PhysicalFluidTopology.Device.builder(id,node,Kind.RESERVOIR,PhysicalFluidTopology.Direction.NORTH,new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),new FlowControl.Passive()).ports(ports).build();
        // a hot hydrotreater's wall is chrome steel (9Cr-1Mo): carbon steel suffers hydrogen attack at the bed's 350 °C and 50 bar
        var spec=new FluidDeviceSpec(geometry.capacity(),298.15,101325,FluidDeviceSpec.nitrogen(catalog).composition(),SlurryFeed.NONE,geometry.height(),false,geometry,null)
                .withMetallurgy(com.wormzjl.icheme.science.integrity.Metallurgy.CHROME_STEEL).withReactor(reactor);
        registry.submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(device,spec,0))),id+1,null);
        return id;
    }
    /** A boiler as a structure registers it (WP3): an empty reservoir of {@code geometry} with its ports and its boiler facts. */
    long placeBoiler(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,FluidDeviceSpec.Boiler boiler) {
        long id=ledger.nextIdentity();
        var device=PhysicalFluidTopology.Device.builder(id,node,Kind.RESERVOIR,PhysicalFluidTopology.Direction.NORTH,new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),new FlowControl.Passive()).ports(ports).build();
        var spec=new FluidDeviceSpec(geometry.capacity(),298.15,101325,FluidDeviceSpec.nitrogen(catalog).composition(),SlurryFeed.NONE,geometry.height(),false,geometry,null).withBoiler(boiler);
        registry.submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(device,spec,0))),id+1,null);
        return id;
    }
    /** Online ticks more that one island's jobs take: a slow island beside quick ones. */
    final Map<Long,Integer> lags=new HashMap<>();

    /** The islands whose jobs fail, as a worker's failure does: they hold. */
    final Set<Long> failing=new HashSet<>();
    /** What a failing island's worker says of its failure (null: nothing, as before the worker's message reached the status). */
    String failure;
    /** The running columns the events' commits report to, where a test runs one. */
    ColumnOperation columns;
    /** The fluid converters whose fill ports name their rules' compounds, where a test runs them ({@link #grow}). */
    Converters converters;
    /** Queues the converters' fill ports whose islands must grow (as FluidWorldAuthority.tick does), for a test's {@link #beforeSolves}. */
    void grow(){if(converters!=null)converters.grow(edits->registry.submit(edits,ledger.nextIdentity(),null));}
    /** The world's default control of a device kind (FluidWorldAuthority.place). */
    static FlowControl defaultControl(Kind kind) {
        return switch(kind){case PUMP->new FlowControl.Pump(.01,500000);case COMPRESSOR->new FlowControl.Compressor(.05,3.0);case VALVE->new FlowControl.PressureValve(200000);default->new FlowControl.Passive();};
    }
    /** A 1 m3 nitrogen charge at 298.15 K and 1 atm: a tank's or a void's default. */
    static FluidDeviceSpec nitrogen(){return FluidDeviceSpec.nitrogen(CATALOG);}
    /** The compounds of the network before batch 2026-11-04-refinery-compounds (W6), water last: the axis of the minimized fuzz worlds' recorded specs. */
    private static List<String> legacyAxis(){var ids=new ArrayList<>(CATALOG.requirePackage("icheme:tjl20_methane_nitrogen").components());ids.add("Water");return ids;}
    /** {@code amounts}, recorded on that axis, on the world list by compound id. */
    static double[] legacy(double[] amounts) {
        var legacy=legacyAxis();if(amounts.length!=legacy.size())throw new IllegalArgumentException("A legacy composition has "+legacy.size()+" entries");
        var ids=CATALOG.conservedComponents(CATALOG.presets().network().packageId());
        double[] n=new double[ids.size()];for(int i=0;i<amounts.length;i++)n[ids.indexOf(legacy.get(i))]=amounts[i];return n;
    }
    /** One mole of the compound at {@code index} of that axis, on the world list. */
    static double[] legacy(int index){double[] n=new double[legacyAxis().size()];n[index]=1;return legacy(n);}
    /** A generator's spec: one component at a temperature and pressure. */
    static FluidDeviceSpec pure(int component,double temperature,double pressure) {
        double[] n=new double[FluidDeviceSpec.nitrogen(CATALOG).composition().length];n[component]=1;return new FluidDeviceSpec(1,temperature,pressure,n);
    }
    /**
     * Places one block at the current online tick; returns its identity. A {@code PUMP} or {@code COMPRESSOR} is an in-line
     * mover, a pipe of {@code bore} carrying {@code control} (the one-block movers are gone, batch 2026-10-28-old-mover-removal).
     */
    long place(int x,int y,int z,Kind kind,PhysicalFluidTopology.Direction facing,FlowControl control,FluidDeviceSpec spec,double bore) {
        long id=ledger.nextIdentity();
        var device=PhysicalFluidTopology.Device.builder(id,new PhysicalFluidTopology.Position(DIM,x,y,z),FluidTestSupport.mechanical(kind),facing,new PipeResistance.Geometry(1,bore,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),control).build();
        registry.submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(device,spec!=null?spec:FluidDeviceSpec.nitrogen(catalog),0))),id+1,null);
        return id;
    }
    /** A laid pipe: it connects only through {@code joints} (a bit per direction ordinal). */
    long placeLaid(int x,int y,int z,PhysicalFluidTopology.Direction facing,double bore,int joints) {
        long id=ledger.nextIdentity();
        var device=PhysicalFluidTopology.Device.builder(id,new PhysicalFluidTopology.Position(DIM,x,y,z),Kind.PIPE,facing,new PipeResistance.Geometry(1,bore,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),
                new FlowControl.Passive()).joints(joints).build();
        registry.submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(device,FluidDeviceSpec.nitrogen(catalog),0))),id+1,null);
        return id;
    }
    /** A rack lane: a laid pipe on option {@code lane - 1} of a rack cell, {@code slots} positions wide, meeting its neighbours at {@code points} (PhysicalFluidTopology.Device). */
    long placeLane(int x,int y,int z,int lane,int slots,long points,PhysicalFluidTopology.Direction facing,double bore,int joints) {
        long id=ledger.nextIdentity();
        var device=PhysicalFluidTopology.Device.builder(id,new PhysicalFluidTopology.Position(DIM,x,y,z,lane),Kind.PIPE,facing,new PipeResistance.Geometry(1,bore,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),
                new FlowControl.Passive()).joints(joints).slots(slots).points(points).build();
        registry.submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(device,FluidDeviceSpec.nitrogen(catalog),0))),id+1,null);
        return id;
    }
    /** A block with its kind's default control and a nitrogen spec (boundaries: a 1 m3 charge at 298.15 K, 1 atm). */
    long place(int x,int y,int z,Kind kind,PhysicalFluidTopology.Direction facing,double bore){return place(x,y,z,kind,facing,defaultControl(kind),null,bore);}
    /** A block with its kind's default control and a player's spec and bore set at placement. */
    long place(int x,int y,int z,Kind kind,PhysicalFluidTopology.Direction facing,FluidDeviceSpec spec,double bore){return place(x,y,z,kind,facing,defaultControl(kind),spec,bore);}
    /** A block as FluidWorldAuthority.place places it: its kind's default control, a 1 m block of 0.05 m bore, water for a
     * generator and a 1 m3 nitrogen charge at 298.15 K and 1 atm for everything else. */
    long place(int x,int y,int z,Kind kind,PhysicalFluidTopology.Direction facing){return place(x,y,z,kind,facing,kind==Kind.GENERATOR?FluidDeviceSpec.water(catalog):FluidDeviceSpec.nitrogen(catalog),.05);}
    /** A drum as FluidWorldAuthority.placeVessel registers it: an empty reservoir at its node cell with its ports, volume and level height. */
    long placeVessel(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,double volume,double levelHeight) {
        return placeVessel(node,ports,volume,levelHeight,false);
    }
    /** {@link #placeVessel} open to the atmosphere when {@code open} (a floating-roof tank). */
    long placeVessel(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,double volume,double levelHeight,boolean open) {
        long id=ledger.nextIdentity();
        var device=PhysicalFluidTopology.Device.builder(id,node,Kind.RESERVOIR,PhysicalFluidTopology.Direction.NORTH,new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),new FlowControl.Passive()).ports(ports).build();
        var spec=new FluidDeviceSpec(volume,298.15,101325,FluidDeviceSpec.nitrogen(catalog).composition(),SlurryFeed.NONE,levelHeight,open);
        registry.submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(device,spec,0))),id+1,null);
        return id;
    }
    /** A closed drum placed holding {@code charge} ({@link StartingCharge}). */
    long placeCharged(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,double volume,double levelHeight,boolean open,StartingCharge charge) {
        long id=ledger.nextIdentity();
        var device=PhysicalFluidTopology.Device.builder(id,node,Kind.RESERVOIR,PhysicalFluidTopology.Direction.NORTH,new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),new FlowControl.Passive()).ports(ports).build();
        var spec=new FluidDeviceSpec(volume,298.15,101325,FluidDeviceSpec.nitrogen(catalog).composition(),SlurryFeed.NONE,levelHeight,open);
        registry.submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(device,spec,0,charge))),id+1,null);
        return id;
    }
    /** A desalter as FluidWorldAuthority.placeVessel registers it (WP6 P2): an empty reservoir of {@code geometry} with its grids' plan area. */
    long placeDesalter(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,double gridArea) {
        return placeDesalter(node,ports,geometry,gridArea,0);
    }
    /** A desalter whose shape runs at {@code operatingPressure} Pa absolute (batch 2026-11-24-test-world-desalter): its built-in valves at their defaults; 0 for none. */
    long placeDesalter(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,double gridArea,double operatingPressure) {
        return placeDesalter(node,ports,geometry,gridArea,operatingPressure,0,0);
    }
    /** As {@link #placeDesalter(PhysicalFluidTopology.Position,List,com.wormzjl.icheme.science.fluid.network.VesselGeometry,double,double)}, its crude valve set to {@code feedRate} kg/s and its wash valve to {@code washRatio} (D7; 0: the defaults). */
    long placeDesalter(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,double gridArea,double operatingPressure,double feedRate,double washRatio) {
        return placeDesalter(node,ports,geometry,gridArea,operatingPressure,feedRate,washRatio,FluidDeviceSpec.nitrogen(catalog).composition());
    }
    /** As the overload before, the vessel first holding {@code initial} (mole fractions on the model's axis) at 1 atm and 298.15 K. */
    long placeDesalter(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,double gridArea,double operatingPressure,double feedRate,double washRatio,double[] initial) {
        long id=ledger.nextIdentity();
        var device=PhysicalFluidTopology.Device.builder(id,node,Kind.RESERVOIR,PhysicalFluidTopology.Direction.NORTH,new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),new FlowControl.Passive()).ports(ports).build();
        var spec=new FluidDeviceSpec(geometry.capacity(),298.15,101325,initial,SlurryFeed.NONE,geometry.height(),false,geometry,null).withGridArea(gridArea).withDesalter(operatingPressure,0,0).withDesalterFeed(0,0,feedRate,washRatio);
        registry.submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(device,spec,0))),id+1,null);
        return id;
    }
    /** The electric stores and the separators' slice inputs, where a test runs them (WP6 P2): booked at each commit, their cadence on its ticks. */
    ElectricStores electric;
    /** Runs the separators' port and the electric stores under {@code settings}, as FluidWorldAuthority wires them. */
    ElectricStores separators(ElectricStores.Settings settings) {
        electric=new ElectricStores(ledger,registry::owner,coordinator,()->settings);
        coordinator.ports(IslandCoordinator.Ports.both(units(),new Separators(coordinator)));
        // The desalter units' field books on the stores, as FluidWorldAuthority wires it (batch 2026-11-26-desalter-unit).
        cut.operation().electric(electric);
        return electric;
    }
    /** One online tick as FluidWorldAuthority.tick runs it, with the worker's jobs run to completion in the tick. */
    void tick() {
        // A cut desalter's generator whose account holds a compound its island lacks grows it (as FluidWorldAuthority.tick does).
        if(cut!=null)cut.grow(edits->registry.submit(edits,ledger.nextIdentity(),null));
        if(boilers!=null)boilers.grow(edits->registry.submit(edits,ledger.nextIdentity(),null));
        if(reactors!=null)reactors.grow(edits->registry.submit(edits,ledger.nextIdentity(),null));
        if(purifiers!=null)purifiers.grow(edits->registry.submit(edits,ledger.nextIdentity(),null));
        if(storages!=null)storages.grow(edits->registry.submit(edits,ledger.nextIdentity(),null));
        if(checks!=null){checks.grow(edits->registry.submit(edits,ledger.nextIdentity(),null));checks.join(edits->registry.submit(edits,ledger.nextIdentity(),null));}
        if(electric!=null&&ledger.onlineTick()%ElectricStores.CADENCE==0)electric.cadence();
        ledger.tick();coordinator.tick();
        if(ledger.hasPendingEvents()){registry.applyPending();coordinator.pumpIfUseful();}
        beforeSolves.run();
        for(long request:List.copyOf(attempts.keySet())) {
            if(ledger.onlineTick()-submitted.getOrDefault(request,0L)<lag+lags.getOrDefault(attempts.get(request).islandId(),0))continue;submitted.remove(request);
            var attempt=attempts.remove(request);var command=commands.remove(request);

            if(failing.contains(attempt.islandId())){coordinator.completed(attempt,Optional.empty(),failure);continue;}
            var result=(ProcessSolveJobs.FluidIslandSolveResult)command.solve(FluidTestSupport.NEVER);
            coordinator.completed(attempt,Optional.of(result));
        }
        coordinator.pump();
    }
    /** Marks check valve {@code id} a unit boundary or takes the mark off, as FluidWorldAuthority.unitBoundary does; whether it queued an edit. */
    boolean unitBoundary(long id,boolean on){var edit=checks.mark(id,on);if(edit!=null)registry.submit(List.of(edit),ledger.nextIdentity(),null);return edit!=null;}
    void runTo(long tick){while(ledger.onlineTick()<tick)tick();}
    /** The island's committed tick, status, nodes and pipes, one per line. */
    String describe(long island) {
        var s=coordinator.observe(island);var b=new StringBuilder("island "+island+" committed="+s.clock().committedTick()+" status="+s.status()+"\n");
        var g=s.graph();
        for(int i=0;i<g.reservoirs().size();i++){var n=g.reservoirs().get(i);var st=n.state();
            b.append("  node ").append(i).append(" id=").append(n.id()).append(' ').append(n.kind()).append(" z=").append(n.elevation()).append(" P=").append(st.pressure()).append(" T=").append(st.temperature()).append(" m=").append(st.mass()).append('\n');}
        for(int i=0;i<g.pipes().size();i++){var p=g.pipes().get(i);
            b.append("  pipe ").append(i).append(' ').append(p.first()).append("->").append(p.second()).append(' ').append(p.control()).append(" blocked=").append(p.blockedDirections()).append(" filter=").append(p.filter()!=null).append('\n');}
        return b.toString();
    }
    /** No hold, every placement applied, and every island within one cadence of the online tick: a slice due at this very tick is still in work. */
    void assertKeptUp(String label) {
        for(var h:held)System.out.println("EVENT_PATH_HELD "+label+" "+h);
        if(!held.isEmpty())for(var s:coordinator.snapshots()) {
            System.out.println("EVENT_PATH_ISLAND "+s.id()+" "+s.status()+" flows="+s.lastResult().map(r->java.util.Arrays.toString(r.averageMassFlows())).orElse("-"));
            for(var node:s.graph().reservoirs())System.out.println("  node "+node.id()+" "+node.kind()+" z="+node.elevation()+" empty="+node.empty()+" P="+node.state().pressure()
                    +" T="+node.state().temperature()+" m="+node.state().mass()+" liq="+TestPhases.liquidVolume(node.state())+" water="+TestPhases.waterVolume(node.state())+" vap="+node.state().vaporVolume());
            for(var pipe:s.graph().pipes())System.out.println("  pipe "+pipe.first()+"->"+pipe.second()+" "+pipe.control()+" ports="+pipe.firstPort()+"/"+pipe.secondPort());
        }
        assertTrue(held.isEmpty(),label+": holds "+held);
        assertTrue(ledger.events().isEmpty(),label+": every placement applied");
        for(var s:coordinator.snapshots())assertTrue(ledger.onlineTick()-s.clock().committedTick()<=s.clock().cadenceTicks(),label+": island "+s.id()+" keeps up: committed "+s.clock().committedTick()+" at "+ledger.onlineTick()+", "+s.status());
    }
}
