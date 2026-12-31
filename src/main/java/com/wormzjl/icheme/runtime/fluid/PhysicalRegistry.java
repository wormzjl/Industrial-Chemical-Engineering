package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.equipment.PipeSizes;
import com.wormzjl.icheme.science.equipment.RackGeometry;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel;
import java.util.*;

/**
 * The physical registry's compiled form and its topology events, apart from the server: which island owns each
 * registered device, what the compiler said about each device, which devices sit in which chunk, and the path that
 * queues an edit as a ledger event and later applies it to the islands. {@link FluidWorldAuthority} owns one and
 * supplies the world through {@link Host}; a test supplies an {@link IslandCoordinator} of its own. An event costs time
 * in the part of the registry it touches, never in the size of the world: {@link #submit} walks from the edited
 * position through the devices no island owns and no queued event edits, and stops at the first device an island owns
 * (that island is fenced whole) or a queued event edits (that event orders this one); {@link #applyPending} applies the
 * queued events in batches (every queued event of one tick and one dimension whose owners are aligned), compiling only
 * the connected components of the devices it touched and of the islands it replaces. The compiled form is kept per
 * device, so replacing a component replaces exactly the entries of its devices; an island no event touched is never
 * read, recompiled, materialised or replaced. An edit whose rebuild a fluid state refuses stays queued and holds only the
 * islands it is fenced on ({@link #refuse}; owner decision 2026-12-31).
 */
public final class PhysicalRegistry {
    /** What the registry needs from its world. Called on the owning thread only. */
    public interface Host {
        IslandCoordinator coordinator();
        /** Replaces the affected islands for a batch of events (see {@link IslandCoordinator#topology}); {@code commit}
         * runs inside, once the change is validated. */
        void topology(String dimension,Set<UUID> events,Set<Long> affected,List<IslandCoordinator.Replacement> replacements,long committed,long online,
                      Map<Long,PassiveNetwork.Reservoir> additions,Set<Long> removals,Map<Long,InlineFilter> releasedFilters,Runnable commit);
        /** Whether a recovery's player can take its item now (online, with a free slot). */
        boolean acceptsRecovery(UUID player);
        /** The compounds the running column or still holding port {@code port} may deliver through it (V2: they join its
         * island's compound list before the port gives them), Water named for every outlet (W3b option A); empty for none. */
        default Set<String> portCompounds(long port,java.util.function.LongFunction<WorldTopologyLedger.Registration> registration){return Set.of();}
        /** An applied event did nothing for the player who asked; the reason reaches them with the reply to their input. */
        void refused(UUID event,String reason);
        /** Whether a heat side's fouling deposit acts on its compiled passage (config {@code fouling.enabled}, batch 2026-11-16-fouling-corrosion WP5). */
        default boolean fouling(){return true;}
        /** An application committed; {@code removed} are the devices it took out of the registry, {@code recompiled} the
         * surviving devices of the part it compiled: their island (or the absence of one) may have changed. */
        void committed(Set<Long> removed,Set<Long> recompiled);
        /** Capture the removed stock at its fence; only a successful topology swap publishes the release. */
        default Runnable prepareRupture(WorldTopologyLedger.Registration device,PassiveNetwork.Reservoir stock){return ()->{};}
    }
    private record ChunkKey(String dimension,long chunk) {}
    private final WorldTopologyLedger topology;
    private final FluidThermodynamics model;
    private final double[] weights;
    private final InlineFilter emptyFilter;
    private final Host host;
    private final Map<Long,String> diagnostics=new HashMap<>();
    private final Map<Long,List<PhysicalFluidTopology.View>> pipeViews=new HashMap<>();
    private final Map<Long,Map<Long,PhysicalFluidTopology.Contact>> tankContacts=new HashMap<>();
    /** Per-island contacts survive a recompile of a different island sharing the same fixed boundary. */
    private final Map<Long, Map<PhysicalFluidTopology.BoundaryEnd, PhysicalFluidTopology.Contact>> boundaryContacts = new HashMap<>();
    /** Compiled diverter locations for plant-sheet drawing, by island and pipe. */
    private final Map<Long,Map<Long,List<PhysicalFluidTopology.DiverterWaypoint>>> pipeDiverters=new HashMap<>();
    /** Each owned device's island; for one several islands hold (a generator, a void, a check valve), the lowest of its islands. */
    private final Map<Long,Long> owners=new HashMap<>();
    /** The port node of each cut unit's nozzle and of each check valve's side, the island that holds it. */
    private final Map<Long,Long> portOwners=new HashMap<>();
    /**
     * Every island of each owned fixed boundary. A generator or a void belongs to every island that reaches it (owner
     * decision D17): islands that meet only at one are separate, and an edit near one changes only the islands its walk
     * reaches through devices that are not fixed boundaries. An edit of the boundary itself changes all of them. A check valve
     * (batch 2026-12-25-amine-absorption) is such a device too: it belongs to the network of each of its sides.
     */
    private final Map<Long,TreeSet<Long>> fixedOwners=new HashMap<>();
    /** The state of every applied fixed boundary, the one every island holding it carries (nothing changes it), with the model
     * it is held on (V2: on its spec's model when the registry built it, else on the island model it was read from). */
    private final Map<Long,PassiveNetwork.Reservoir> fixedStates=new HashMap<>();
    private final Map<Long,FluidThermodynamics> fixedModels=new HashMap<>();
    /** The most compounds an island carries besides water (owner decision 2026-11-04); tests lower it. */
    private int compoundCap=IslandSets.MAXIMUM_COMPOUNDS;
    void compoundCap(int cap){if(cap<1)throw new IllegalArgumentException("cap");compoundCap=cap;}
    private final Map<Long,List<Long>> members=new HashMap<>();
    private final Map<ChunkKey,Set<Long>> chunkMembers=new HashMap<>();
    private int unapplied;
    /**
     * The stock a submitted edit's validation built for a respecified boundary (code base review R26, option A), by event
     * and device: the event's apply uses it instead of flashing the same spec again (the registry's model is fixed, so it
     * is the same reservoir). Server-thread memory, never saved: an event restored from a save, or an edit whose
     * registration at apply is not the one validated, is initialised at apply. An event's entries leave when it applies.
     */
    private final Map<UUID,Map<Long,Initialized>> validatedStock=new HashMap<>();
    private record Initialized(WorldTopologyLedger.Registration registration,PassiveNetwork.Reservoir reservoir) {}
    /**
     * The queued events a fluid state refused to rebuild for ({@link #refuse}): how often in a row, 0 for one of several refused
     * together, and the online tick of the next try. Each is applied alone. Never saved: a load tries again at once.
     */
    private record Refused(int times,long retryTick) {}
    private final Map<UUID,Refused> refused=new HashMap<>();
    /** The application under way has its rebuilt networks and is being committed: a failure from here on is a broken rule, not a fluid state. */
    private boolean committing;
    /** Boundary initialisations (a TP flash each, but for an empty vessel or a void) this registry ran. For tests. */
    private long initializations;
    long initializations(){return initializations;}
    /** What placing or respecifying {@code record} makes of it: its spec's node, a vessel placed with a charge holding it. */
    private PassiveNetwork.Reservoir initialize(WorldTopologyLedger.Registration record) {
        initializations++;var node=record.spec().initialize(record.device(),model,()->{});
        return record.charge()==null?node:record.charge().in(node,record,model);
    }

    /** The firebox side of each receiver is a prescribed-pressure sink with no owned stock. */
    static void addBurnerSinks(Collection<WorldTopologyLedger.Registration> records,
                              Map<Long,PassiveNetwork.Reservoir> stock,FluidThermodynamics model) {
        for(var record:records) {
            var device=record.device();
            if(!device.bufferedBurner())continue;
            long sink=PhysicalFluidTopology.burnerSinkIdentity(device.id());
            var state=model.initialNitrogenCharge(1,com.wormzjl.icheme.science.fluid.network.Burners.AIR,
                    com.wormzjl.icheme.science.fluid.network.Burners.PRESSURE,()->{});
            stock.put(sink,new PassiveNetwork.Reservoir(sink,device.position().y(),state,PassiveNetwork.NodeKind.VOID));
        }
    }

    private final Set<Long> flowmeters=new HashSet<>();
    /** The installed flowmeters a load compiles taps for: set before {@link #load()}. */
    public void flowmeters(Collection<Long> hosts){flowmeters.clear();flowmeters.addAll(hosts);}
    /**
     * A flowmeter installed on or removed from {@code host}. Its island compiles another tap, but no fact of the device
     * changes: the host's registration is queued again at its next revision, so the island recompiles on the engine's
     * schedule like any edit.
     */
    public void flowmeter(long host,boolean installed) {
        if(!(installed?flowmeters.add(host):flowmeters.remove(host)))return;
        var record=registrations().get(host);
        if(record!=null)submit(List.of(new WorldTopologyLedger.Edit(host,new WorldTopologyLedger.Registration(record.device(),record.spec(),Math.addExact(record.revision(),1)))),topology.nextIdentity(),null);
    }
    /** Whether a flowmeter is installed on {@code host} (W8: the assembly walk reads a metered pipe as a flowmeter). */
    public boolean flowmeterOn(long host){return flowmeters.contains(host);}
    /** A flowmeter whose host is going: forgotten without a recompile, as the host's own removal recompiles its island. */
    public void forgetFlowmeter(long host){flowmeters.remove(host);}
    /** {@code emptyFilter} is a new filter's cake: the configured capacity and resistance, nothing captured. */
    public PhysicalRegistry(WorldTopologyLedger topology,FluidThermodynamics model,InlineFilter emptyFilter,Host host) {
        this.topology=Objects.requireNonNull(topology);this.model=Objects.requireNonNull(model);weights=model.molecularWeights();
        this.emptyFilter=Objects.requireNonNull(emptyFilter);this.host=Objects.requireNonNull(host);
    }
    /** Every pressure safety valve among {@code records} (batch 2026-11-11-gas-blanketing): its set pressure, and on a pipe its outlet face. */
    static Map<Long,PhysicalFluidTopology.Relief> reliefs(Collection<WorldTopologyLedger.Registration> records) {
        var reliefs=new HashMap<Long,PhysicalFluidTopology.Relief>();
        // A boiler unit's valve gives what its cycle relieves (batch 2026-12-09-boiler-revision, D4): a generator.
        for(var r:records)if(r.spec().relief()>0)reliefs.put(r.device().id(),new PhysicalFluidTopology.Relief(r.spec().relief(),r.spec().reliefFace(),BoilerCut.cut(r)));
        return reliefs;
    }
    /**
     * Every vessel's built-in valves among {@code records}: each desalter unit's ({@link DesalterCut#cut}; batch
     * 2026-11-26-desalter-unit) four nozzles, its desalted-crude outlet ({@code BOOT_HC}), its brine outlet
     * ({@code BOOT_WATER}), its crude inlet (its first {@code BULK} port) and its wash water inlet (its second). Each line ends
     * at its nozzle's port node, on the port valve the unit plans ({@link FlowControl.ControlValve#port}).
     */
    static Map<Long,List<PhysicalFluidTopology.OutletValve>> outlets(Collection<WorldTopologyLedger.Registration> records) {
        var outlets=new HashMap<Long,List<PhysicalFluidTopology.OutletValve>>();
        // A boiler unit's four (steam generation batch, WP3): feedwater and fuel inward, steam and blowdown outward, each on its
        // nozzle's class and index (BoilerCut.Nozzle) at its slot.
        for(var r:records)if(BoilerCut.cut(r)){var list=new ArrayList<PhysicalFluidTopology.OutletValve>();
            for(var n:BoilerCut.Nozzle.values())if(n.declared())list.add(new PhysicalFluidTopology.OutletValve(n.port(),n.index(),FlowControl.ControlValve.port(),n.inlet(),n.ordinal()));
            outlets.put(r.device().id(),List.copyOf(list));}
        // A trickle-bed reactor's four (batch 2026-12-11-catalyst-trickle-bed, W2.2): feed, hydrogen and quench inward, the
        // effluent outward, each on its nozzle's class and index (ReactorCut.Nozzle) at its slot.
        for(var r:records)if(ReactorCut.cut(r)){var list=new ArrayList<PhysicalFluidTopology.OutletValve>();
            for(var n:ReactorCut.Nozzle.values())list.add(new PhysicalFluidTopology.OutletValve(n.port(),n.index(),FlowControl.ControlValve.port(),n.inlet(),n.ordinal()));
            outlets.put(r.device().id(),List.copyOf(list));}
        // A gas purifier's three: its feed inward, its product and its off gas outward (PurifierCut.Nozzle).
        for(var r:records)if(PurifierCut.cut(r)){var list=new ArrayList<PhysicalFluidTopology.OutletValve>();
            for(var n:PurifierCut.Nozzle.values())list.add(new PhysicalFluidTopology.OutletValve(n.port(),n.index(),FlowControl.ControlValve.port(),n.inlet(),n.ordinal()));
            outlets.put(r.device().id(),List.copyOf(list));}
        // A storage tank's: its inlets inward, its outlets and its overflow outward (StorageCut.Nozzle); a small tank has no port for some. Their valves stand wide open.
        for(var r:records)if(StorageCut.cut(r)){var list=new ArrayList<PhysicalFluidTopology.OutletValve>();
            for(var n:StorageCut.Nozzle.values())list.add(new PhysicalFluidTopology.OutletValve(n.port(),n.index(),FlowControl.ControlValve.port(),n.inlet(),n.ordinal()));
            outlets.put(r.device().id(),List.copyOf(list));}
        for(var r:records)if(DesalterCut.cut(r))
            outlets.put(r.device().id(),List.of(new PhysicalFluidTopology.OutletValve(PassiveNetwork.PhasePort.BOOT_HC,FlowControl.ControlValve.port()),
                    new PhysicalFluidTopology.OutletValve(PassiveNetwork.PhasePort.BOOT_WATER,FlowControl.ControlValve.port()),
                    new PhysicalFluidTopology.OutletValve(PassiveNetwork.PhasePort.BULK,0,FlowControl.ControlValve.port(),true),
                    new PhysicalFluidTopology.OutletValve(PassiveNetwork.PhasePort.BULK,1,FlowControl.ControlValve.port(),true)));
        return outlets;
    }
    /** Every heat side among {@code records} whose wall failed (batch 2026-11-16-fouling-corrosion, WP2: its spec breached): its passage compiles closed. */
    static Set<Long> closedSides(Collection<WorldTopologyLedger.Registration> records) {
        var closed=new HashSet<Long>();
        for(var r:records)if(r.spec().breached()&&r.device().kind()==com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.HEAT_SIDE)closed.add(r.device().id());
        return closed;
    }
    /**
     * Each fouled heat side among {@code records} (batch 2026-11-16-fouling-corrosion, WP5): its deposit in whole steps
     * ({@link com.wormzjl.icheme.science.integrity.FoulingLaw#level}), read from the walls' facts in the ledger, so a restore
     * compiles the graph the save had before the walls' first cadence. A heat side of constructed equipment only
     * ({@link Integrity#kind}); empty with fouling off ({@link Host#fouling}).
     */
    Map<Long,Integer> fouling(Collection<WorldTopologyLedger.Registration> records) {
        var facts=topology.integrity();
        if(facts.isEmpty()||!host.fouling())return Map.of();
        var levels=new HashMap<Long,Integer>();
        for(var r:records) {
            var f=facts.get(r.device().id());
            if(f==null||f.fouling()==0&&f.saltLoad()==0&&f.cokeLoad()==0||Integrity.kind(r)!=Integrity.Kind.HEAT_SIDE)continue;
            // WP4d-3: the wall's salt joins its deposit, at the catalog's salt density.
            double salt=f.saltLoad()>0?com.wormzjl.icheme.science.integrity.FoulingLaw.saltResistance(f.saltLoad(),Integrity.saltDensity(MaterialRuntime.active().reactions())):0;
            // WPK-1: and its coke's.
            int level=com.wormzjl.icheme.science.integrity.FoulingLaw.level(f.fouling()+com.wormzjl.icheme.science.integrity.FoulingLaw.cokeResistance(f.cokeLoad())+salt);
            if(level>0)levels.put(r.device().id(),level);
        }
        return levels;
    }
    /** Compiles the loaded registry once and binds every device to the island a checkpoint restored for it. */
    public void load() {
        // The islands as stored, not materialised: a load books no replay before the units' ports stand (they are installed
        // after this read), so a certified port island saved at its unit's pending cycle stays there (batch
        // 2026-12-10-test-world-utilities, D17). Only the islands' structure and stored contents are read here.
        var islands=host.coordinator().observe();
        // A saved island is found again by what only it holds: its connections (compiled pipe identities, filters included),
        // its tanks, and for an island with no connection its one boundary. A generator or a void may be in several islands.
        var stock=new HashMap<Long,PassiveNetwork.Reservoir>();var stockModels=new HashMap<Long,FluidThermodynamics>();var cakes=new HashMap<Long,InlineFilter>();var byPipe=new HashMap<Long,Long>();var byTank=new HashMap<Long,Long>();var byLone=new HashMap<Long,Long>();
        for(var island:islands) {
            var islandModel=host.coordinator().model(island.id());
            for(var node:island.graph().reservoirs())if(!node.junction()&&node.id()>0) {
                stock.put(node.id(),node);stockModels.put(node.id(),islandModel);if(node.kind()==PassiveNetwork.NodeKind.RESERVOIR)byTank.put(node.id(),island.id());
                if(island.graph().pipes().isEmpty())byLone.put(node.id(),island.id());
            }
            for(var pipe:island.graph().pipes()){byPipe.put(pipe.id(),island.id());if(pipe.filter()!=null)cakes.put(pipe.id()-Long.MIN_VALUE,pipe.filter());}
        }
        for(var r:topology.latest().values())if(r.device().filter())cakes.putIfAbsent(r.device().id(),emptyFilter);
        var active=topology.active();
        for(var entry:stock.entrySet()){var r=active.get(entry.getKey());if(r!=null&&r.device().fixed()){fixedStates.put(entry.getKey(),entry.getValue());fixedModels.put(entry.getKey(),stockModels.get(entry.getKey()));}}
        addBurnerSinks(active.values(),stock,model);DesalterCut.boundaries(active.values(),stock,model);BoilerCut.boundaries(active.values(),stock,model);ReactorCut.boundaries(active.values(),stock,model);PurifierCut.boundaries(active.values(),stock,model);StorageCut.boundaries(active.values(),stock,model);CheckCut.boundaries(active.values(),topology.checks(),stock,model);
        var devices=active.values().stream().map(WorldTopologyLedger.Registration::device).toList();
        // A disconnected filter's ports stand at the ambient (NetworkReduction.ambient), as an empty vessel does.
        var ambient=com.wormzjl.icheme.science.fluid.network.NetworkReduction.ambient(model);
        var reliefs=reliefs(active.values());var closed=closedSides(active.values());var deposits=fouling(active.values());var outlets=outlets(active.values());
        var compiled=PhysicalFluidTopology.compile(devices,stock,cakes,ambient,flowmeters,reliefs,closed,deposits,outlets);
        diagnostics.putAll(compiled.diagnostics());pipeViews.putAll(compiled.pipeViews());tankContacts.putAll(compiled.tankContacts());
        for(var island:compiled.islands()) {
            var graph=island.graph();
            var ids=java.util.stream.Stream.concat(java.util.stream.Stream.concat(graph.pipes().stream().map(p->byPipe.get(p.id())),
                    graph.reservoirs().stream().filter(n->n.kind()==PassiveNetwork.NodeKind.RESERVOIR).map(n->byTank.get(n.id()))),
                    graph.pipes().isEmpty()?graph.reservoirs().stream().filter(n->!n.junction()&&n.id()>0).map(n->byLone.get(n.id())):java.util.stream.Stream.<Long>empty())
                    .filter(Objects::nonNull).distinct().toList();
            if(ids.size()!=1)throw new IllegalStateException("Saved topology and hydraulic ownership disagree");
            long saved=ids.getFirst();if(members.containsKey(saved))throw new IllegalStateException("Saved topology and hydraulic ownership disagree");
            if (!island.boundaryContacts().isEmpty()) boundaryContacts.put(saved, island.boundaryContacts());
            if(!island.pipeDiverters().isEmpty())pipeDiverters.put(saved,island.pipeDiverters());
            var membersOfIsland=island.physicalIds().stream().sorted().toList();members.put(saved,membersOfIsland);for(long id:membersOfIsland)bind(id,saved);
            for(var node:graph.reservoirs())if(UnitPorts.owner(node.id())!=0)portOwners.put(node.id(),saved);unreached();
            // A checkpoint carries neither the flowmeter taps nor the lines' highest points: the restored island takes the ones compiled here.
            host.coordinator().attachLines(saved,graph);
        }
        // Every island the checkpoint restored holds a device: one that compiles to none would be saved again with nothing
        // to name it by (D32, the island of one a join left behind).
        for(var island:islands)if(!members.containsKey(island.id()))throw new IllegalStateException("Saved island "+island.id()+" holds no device");
        var registered=new HashSet<Long>();for(var r:active.values())if(r.device().kind()==TopologyCompiler.Kind.RESERVOIR&&!Placement.cutUnit(r))registered.add(r.device().id());
        var owned=new HashSet<Long>();for(var s:islands)for(var n:s.graph().reservoirs())if(n.kind()==PassiveNetwork.NodeKind.RESERVOIR)owned.add(n.id());
        if(!registered.equals(owned))throw new IllegalStateException("Physical registry would lose or duplicate saved reservoir ownership");
        for(var r:active.values())chunkAdd(r);
    }

    // ---- reads ----

    /** Every registration with the queued events applied: what the world has been told, applied or not. A live view. */
    public Map<Long,WorldTopologyLedger.Registration> registrations(){return topology.latest();}
    /** Queue a new cutoff on the latest pipe revision, preserving its pending geometry and spec. */
    public boolean installPipeCutoff(long id,PhysicalFluidTopology.Direction axis) {
        return installPipeValve(id,axis,PhysicalFluidTopology.Cutoff.OPEN);
    }
    public boolean installPipeValve(long id,PhysicalFluidTopology.Direction axis,PhysicalFluidTopology.Cutoff kind) {
        if(kind!=PhysicalFluidTopology.Cutoff.OPEN&&kind!=PhysicalFluidTopology.Cutoff.CHECK)throw new IllegalArgumentException("Invalid installed pipe valve");
        var record=registrations().get(id);
        if(!canInstallFitting(record,axis))return false;
        queueCutoff(record,axis,kind);return true;
    }
    /** Uses the existing pressure-valve control on the same host pipe and projected revision. */
    public boolean installPipePressureValve(long id,PhysicalFluidTopology.Direction axis) {
        var record=registrations().get(id);if(!canInstallFitting(record,axis))return false;
        var d=record.device();var device=PhysicalFluidTopology.Device.builder(d.id(),d.position(),d.kind(),axis,d.geometry(),FlowControl.ControlValve.unconfigured()).ports(d.ports()).generatorEnabled(d.generatorEnabled()).cutoff(d.cutoff()).joints(d.joints()).build();
        submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(device,record.spec(),Math.addExact(record.revision(),1)))),topology.nextIdentity(),null);
        return true;
    }
    /** Reuses the existing mover actuator on a horizontal, axis-locked mechanical pipe. */
    public boolean installPipeMover(long id,PhysicalFluidTopology.Direction axis,TopologyCompiler.Kind kind){
        var record=registrations().get(id);
        if(record==null)return false;
        var control=com.wormzjl.icheme.science.fluid.network.InlineMovers.design(record.device().geometry().diameter(),kind==TopologyCompiler.Kind.PUMP);
        if(axis==null||axis.y!=0||!canInstallFitting(record,axis))return false;
        var d=record.device();var replacement=PhysicalFluidTopology.Device.builder(d.id(),d.position(),d.kind(),axis,d.geometry(),control).ports(d.ports()).generatorEnabled(d.generatorEnabled()).cutoff(d.cutoff()).inlineFilter(d.inlineFilter()).joints(d.joints()).build();
        submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(replacement,record.spec(),Math.addExact(record.revision(),1)))),topology.nextIdentity(),null);return true;
    }
    public boolean installPipeFilter(long id,PhysicalFluidTopology.Direction axis) {
        var r=registrations().get(id);if(!canInstallFitting(r,axis))return false;
        var d=r.device().withInlineFilter(axis,true);
        submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(d,r.spec(),Math.addExact(r.revision(),1)))),topology.nextIdentity(),null);return true;
    }
    /** {@link #resizeLine}: a rack lane on the line is too narrow for the new bore; nothing is queued. */
    public static final int LANE_TOO_NARROW=-2;
    /** What a line resize queued: its event, the line's pipes, and how many of them took less than the bore asked, beside a smaller nozzle. */
    @FunctionalInterface
    public interface Resized {
        void queued(WorldTopologyLedger.Event event,int pipes,int stepped);
    }

    /**
     * Resizes the pipe line through pipe {@code id} ({@link PhysicalFluidTopology#line}) to bore {@code diameter} as one
     * event, each pipe keeping its length, roughness, fittings and spec. A pipe that {@code largest} (the largest bore the
     * world lets it take: the nozzles beside it, {@code NozzleBore}) holds under the bore takes that largest instead, and
     * the reducer to it is drawn in the larger pipe (owner 2026-11-28, option C; it was refused whole before). Returns the
     * line's length in pipes (those already at their bore included), 0 when {@code id} is not a pipe, and, with nothing
     * queued, -1 when it is longer than {@code limit} or {@link #LANE_TOO_NARROW} when a rack lane on it is narrower than
     * the bore's pipe (a lane's width follows the drawn outside diameter it was laid for, {@code RackGeometry.width}).
     */
    public int resizeLine(long id,double diameter,int limit,java.util.function.ToDoubleFunction<PhysicalFluidTopology.Device> largest) {
        return resizeLine(id,diameter,limit,largest,(event,pipes,stepped)->{});
    }

    public int resizeLine(long id,double diameter,int limit,java.util.function.ToDoubleFunction<PhysicalFluidTopology.Device> largest,
            Resized queued) {
        var start=registrations().get(id);if(start==null||start.device().kind()!=TopologyCompiler.Kind.PIPE)return 0;
        var line=PhysicalFluidTopology.line(p->{var r=topology.latestAt(p);return r==null?null:r.device();},start.device(),limit);
        if(line==null)return -1;
        int width=RackGeometry.width(PipeSizes.drawn(diameter));
        for(var pipe:line)if(pipe.slots()>0&&pipe.slots()<width)return LANE_TOO_NARROW;
        var edits=new ArrayList<WorldTopologyLedger.Edit>();int stepped=0;
        for(var pipe:line) {
            double bore=Math.min(diameter,largest.applyAsDouble(pipe));if(bore<diameter-1e-9)stepped++;
            var g=pipe.geometry();if(g.diameter()==bore)continue;
            var frame = topology.rack(pipe.id());
            if (frame != null && frame.shape() == WorldTopologyLedger.RackShape.GRID) {
                // A resize may only release clearance, and must keep the original face joints and support footprint.
                int size = PipeSizes.code(PipeSizes.outside(bore));
                int slots = RackGeometry.width(PipeSizes.outsideOf(size));
                if (bore > g.diameter() || slots != pipe.slots()) return LANE_TOO_NARROW;
                var grid = new RackGeometry.Rack(RackGeometry.GRID_FACING, RackGeometry.GRID);
                var lane = new RackGeometry.Lane(pipe.position().lane() - 1, slots,
                        RackGeometry.arms(pipe.joints(), pipe.facing().ordinal()), pipe.joints(), size);
                if (RackGeometry.points(grid, lane) != pipe.points()) return LANE_TOO_NARROW;
            }
            var r=registrations().get(pipe.id());var resized=pipe.withGeometry(new PipeResistance.Geometry(g.length(),bore,g.roughness(),g.minorLoss(),g.channels()));
            edits.add(new WorldTopologyLedger.Edit(pipe.id(),new WorldTopologyLedger.Registration(resized,r.spec(),Math.addExact(r.revision(),1))));
        }
        if(!edits.isEmpty())queued.queued(submit(edits,topology.nextIdentity(),null),line.size(),stepped);
        return line.size();
    }
    /**
     * A restriction orifice plate of bore ratio {@code beta} on pipe {@code id} (batch 2026-11-15-fluid-interfaces, W6): the
     * pipe's geometry with its minor loss plus the plate's K ({@link com.wormzjl.icheme.science.fluid.network.Orifice#loss}),
     * one queued edit; its control, joints, lane and spec kept. The plate is no device: the pipe stays a passive pipe.
     */
    public boolean installPipeOrifice(long id,PhysicalFluidTopology.Direction axis,double beta) {
        var r=registrations().get(id);if(!canInstallFitting(r,axis))return false;
        var g=r.device().geometry();double k=com.wormzjl.icheme.science.fluid.network.Orifice.loss(beta);
        var d=r.device().withGeometry(new PipeResistance.Geometry(g.length(),g.diameter(),g.roughness(),g.minorLoss()+k,g.channels())).withFacing(axis);
        submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(d,r.spec(),Math.addExact(r.revision(),1)))),topology.nextIdentity(),null);return true;
    }
    /**
     * An automated shutoff valve on pipe {@code id} (batch 2026-11-15-fluid-interfaces, W7): as {@link #installPipePressureValve},
     * its control {@link FlowControl.ControlValve#onOff}, open.
     */
    public boolean installPipeActuatedValve(long id,PhysicalFluidTopology.Direction axis) {
        var record=registrations().get(id);if(!canInstallFitting(record,axis))return false;
        var d=record.device();var device=PhysicalFluidTopology.Device.builder(d.id(),d.position(),d.kind(),axis,d.geometry(),FlowControl.ControlValve.onOff()).ports(d.ports()).generatorEnabled(d.generatorEnabled()).cutoff(d.cutoff()).joints(d.joints()).build();
        submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(device,record.spec(),Math.addExact(record.revision(),1)))),topology.nextIdentity(),null);
        return true;
    }
    /**
     * Turns automated shutoff valve {@code id} open or closed by hand (W7): its mass target 1 or 0, one queued edit composed
     * on the pending state, as {@link #togglePipeCutoff}. False where {@code id} is no such valve.
     */
    public boolean toggleActuatedValve(long id) {
        var r=registrations().get(id);
        if(r==null||!(r.device().control() instanceof FlowControl.ControlValve law)||!law.onOffValve())return false;
        var next=new FlowControl.ControlValve(law.source(),law.targetPressure(),law.massTarget()>0?0:1,law.volumeTarget(),law.sensor(),Math.addExact(law.revision(),1));
        submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(r.device().withControl(next),r.spec(),Math.addExact(r.revision(),1)))),topology.nextIdentity(),null);
        return true;
    }
    /** Removal composes with the latest projected geometry, controls and spec. */
    public boolean removePipeAccessory(long id){return removePipeAccessory(id,0);}
    /**
     * {@link #removePipeAccessory(long)}, the pipe's minor loss less {@code plate}: the loss coefficient the fitting added
     * (an orifice plate's K, else 0), never below 0.
     */
    public boolean removePipeAccessory(long id,double plate) {
        var r=registrations().get(id);if(r==null||r.device().kind()!=TopologyCompiler.Kind.PIPE)return false;
        var d=r.device();if(plate==0&&!d.inlineFilter()&&d.cutoff()==PhysicalFluidTopology.Cutoff.NONE&&d.control() instanceof FlowControl.Passive)return true;
        var g=d.geometry();var geometry=plate==0?g:new PipeResistance.Geometry(g.length(),g.diameter(),g.roughness(),Math.max(0,g.minorLoss()-plate),g.channels());
        var device=PhysicalFluidTopology.Device.builder(d.id(),d.position(),d.kind(),d.facing(),geometry,new FlowControl.Passive()).ports(d.ports()).generatorEnabled(d.generatorEnabled()).joints(d.joints()).build();
        submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(device,r.spec(),Math.addExact(r.revision(),1)))),topology.nextIdentity(),d.inlineFilter()?new WorldTopologyLedger.Recovery(id,null):null);return true;
    }
    private boolean canInstallFitting(WorldTopologyLedger.Registration record,PhysicalFluidTopology.Direction axis) {
        Objects.requireNonNull(axis);
        if(record==null||record.device().kind()!=TopologyCompiler.Kind.PIPE||record.device().inlineFilter()||record.device().cutoff()!=PhysicalFluidTopology.Cutoff.NONE||!(record.device().control() instanceof FlowControl.Passive))return false;
        // Check projected physical neighbours too: chunk loading or an unapplied branch must not hide a junction.
        for(var direction:PhysicalFluidTopology.Direction.values()) {
            var next=record.device().position().offset(direction);var neighbour=topology.latestAt(next);
            if(neighbour!=null&&record.device().jointAt(direction)&&neighbour.device().mechanicallyMeets(next,PhysicalFluidTopology.opposite(direction))
                    &&direction.x*axis.x+direction.y*axis.y+direction.z*axis.z==0)return false;
        }
        return true;
    }
    /** Clicks compose on pending state instead of all toggling the last published lever. */
    public void togglePipeCutoff(long id) {
        var record=registrations().get(id);
        if(record==null||record.device().cutoff()==PhysicalFluidTopology.Cutoff.NONE)return;
        var facing=record.device().facing();
        queueCutoff(record,record.device().cutoff()==PhysicalFluidTopology.Cutoff.CHECK?PhysicalFluidTopology.opposite(facing):facing,record.device().cutoff().toggled());
    }
    private void queueCutoff(WorldTopologyLedger.Registration record,PhysicalFluidTopology.Direction axis,PhysicalFluidTopology.Cutoff cutoff) {
        var device=record.device().withCutoff(axis,cutoff);
        submit(List.of(new WorldTopologyLedger.Edit(device.id(),new WorldTopologyLedger.Registration(device,record.spec(),Math.addExact(record.revision(),1)))),topology.nextIdentity(),null);
    }
    /** The registration at a position, queued events applied. */
    public Optional<WorldTopologyLedger.Registration> at(PhysicalFluidTopology.Position position){return Optional.ofNullable(topology.latestAt(position));}
    /** The island that owns a device, or null; for a generator or a void in several islands, the lowest of them; for a check valve, its upstream line's, or the downstream one's where it has no other. */
    public Long owner(long device) {
        Long own=owners.get(device);if(own==null||!fixedOwners.containsKey(device))return own;
        return portOwners.getOrDefault(CheckCut.port(device,true),own);
    }
    /**
     * How two networks that check valves alone join stand to each other: whether the second is downstream of the first, and the valves from the first to the
     * second, step by step, those side by side in one step together.
     */
    record Reach(boolean down,List<List<Long>> steps) {}
    /** The check valves out of each network, by the network behind them; null until asked for. With {@link #reaches} it stands until a batch changes the networks. */
    private Map<Long,Map<Long,List<Long>>> behind;
    private final Map<List<Long>,Optional<Reach>> reaches=new HashMap<>();
    private void unreached(){behind=null;reaches.clear();}
    /**
     * The check valves between the networks of devices {@code from} and {@code to}, or null where they stand in one network, or where not check valves alone,
     * all pointing one way, lead from the one to the other. Where they lead both ways round, the shorter way.
     */
    Reach reach(long from,long to) {
        Long a=owner(from),b=owner(to);
        return a==null||b==null||a.equals(b)?null:reaches.computeIfAbsent(List.of(a,b),k->{
            var down=steps(a,b);var up=steps(b,a);
            if(down==null&&up==null)return Optional.empty();
            return Optional.of(down!=null&&(up==null||down.size()<=up.size())?new Reach(true,down):new Reach(false,up.reversed()));
        }).orElse(null);
    }
    /** The fewest steps with the flow from network {@code from} to {@code to}; null where there is no way. */
    private List<List<Long>> steps(long from,long to) {
        if(behind==null) {
            behind=new HashMap<>();
            for(long node:new TreeSet<>(portOwners.keySet()))if(UnitPorts.slot(node)==UnitPorts.CHECK_INLET&&partedDevice(UnitPorts.device(node))) {
                long valve=UnitPorts.device(node);Long below=portOwners.get(CheckCut.port(valve,false));
                if(below!=null)behind.computeIfAbsent(portOwners.get(node),k->new TreeMap<>()).computeIfAbsent(below,k->new ArrayList<>()).add(valve);
            }
        }
        var before=new HashMap<Long,Long>();var next=new ArrayDeque<Long>();next.add(from);before.put(from,from);
        while(!next.isEmpty()&&!before.containsKey(to)){long at=next.remove();for(long below:behind.getOrDefault(at,Map.of()).keySet())if(before.putIfAbsent(below,at)==null)next.add(below);}
        if(!before.containsKey(to))return null;
        var steps=new ArrayList<List<Long>>();for(long at=to;at!=from;at=before.get(at))steps.add(behind.get(before.get(at)).get(at));
        return List.copyOf(steps.reversed());
    }
    /** The island that holds the port node of a cut unit's nozzle, of its safety outlet, or of a check valve's side; or null. */
    public Long portOwner(long node){return portOwners.get(node);}
    /** Every island that holds a port node of cut unit {@code unit}. */
    private Set<Long> portIslands(long unit) {
        var found=new TreeSet<Long>();for(var port:portOwners.entrySet())if(UnitPorts.owner(port.getKey())==unit)found.add(port.getValue());
        return found;
    }
    /**
     * Whether {@code record} divides the networks at it: a generator or a void (owner decision D17), or a cut unit (a desalter, a
     * boiler, a reactor, a gas purifier, a storage tank) or a check valve ({@link CheckCut}), whose lines end at port nodes of their own. An edit that does not edit it ends there, and
     * the networks beyond keep their results; an edit of it changes every network at it (owner, 2026-12-24: such equipment divides
     * a plant's networks).
     */
    private static boolean divides(WorldTopologyLedger.Registration record){return record.device().fixed()||record.device().parts()||Placement.cutUnit(record);}
    /** Every island a device belongs to (several only for a generator or a void, owner decision D17, and for a check valve), in identity order. */
    public Set<Long> islands(long device){return Collections.unmodifiableSet(new TreeSet<>(islandsOf(device)));}
    /** The devices an island owns, in identity order. */
    public List<Long> members(long island){return members.getOrDefault(island,List.of());}
    /** What the compiler said about a device (a dead end, no boundary, an invalid pump), or null. */
    public String diagnostic(long device){return diagnostics.get(device);}
    /** Each held device and, for a held pipe, the devices it would meet were its block placed. */
    Map<Long,List<Long>> heldBeside(Collection<WorldTopologyLedger.Registration> held) {
        var devices=new HashMap<Long,List<Long>>();
        for(var record:held) {
            var d=record.device();
            devices.computeIfAbsent(d.id(),k->new ArrayList<>()).add(d.id());
            if(d.kind()!=TopologyCompiler.Kind.PIPE)continue;
            var placed=d.withHeld(false);var beside=new TreeSet<Long>();
            for(var contact:d.contacts()) {
                var neighbour=PhysicalFluidTopology.across(topology::activeAt,WorldTopologyLedger.Registration::device,d,contact.cell(),contact.direction());
                if(neighbour!=null&&!neighbour.device().held()&&placed.mechanicallyJoins(neighbour.device(),contact.cell(),contact.direction()))beside.add(neighbour.device().id());
            }
            for(long id:beside)devices.computeIfAbsent(id,k->new ArrayList<>()).add(d.id());
        }
        return devices;
    }
    /** The compiled connections a device's view reports. */
    public List<PhysicalFluidTopology.View> pipeViews(long device){return pipeViews.getOrDefault(device,List.of());}
    /** By new island, the last intervals of the {@code affected} ones its devices come from ({@link IslandCoordinator.Before}); one replaced again before it solved hands on what it had. */
    private Map<Long,List<IslandCoordinator.Before>> samples(Set<Long> affected,Map<Long,List<Long>> replacementMembers,IslandCoordinator coordinator) {
        var held=new HashMap<Long,List<IslandCoordinator.Before>>();
        for(long island:affected) {
            var last=coordinator.lastResult(island).orElse(null);
            if(last==null){held.put(island,coordinator.before(island));continue;}
            var views=new HashMap<Long,List<PhysicalFluidTopology.View>>();
            for(long device:members.getOrDefault(island,List.of())){var seen=pipeViews.get(device);if(seen!=null)views.put(device,seen);}
            held.put(island,List.of(new IslandCoordinator.Before(last,views)));
        }
        var out=new HashMap<Long,List<IslandCoordinator.Before>>();
        replacementMembers.forEach((island,devices)->{
            var from=new LinkedHashSet<Long>();for(long device:devices){Long owner=owners.get(device);if(owner!=null&&held.containsKey(owner))from.add(owner);}
            var samples=new ArrayList<IslandCoordinator.Before>();for(long owner:from)samples.addAll(held.get(owner));
            if(!samples.isEmpty())out.put(island,samples);
        });
        return out;
    }
    /**
     * A pipe's instrument reading: its observations in its island's last solved interval, which carry no compound amounts, so
     * they are read as stored, with no island snapshot, preview or world-list padding (code base review R1). An island that has
     * not solved since a topology change made it reads the last sample of the one before ({@link IslandCoordinator.Before}).
     */
    FluidWorldAuthority.InstrumentReading pipeReading(long id) {
        Long owner=owner(id);var r=owner==null?null:topology.active().get(id);if(r==null)return null;
        var last=host.coordinator().lastResult(owner);if(last.isPresent())return pipeReading(last.get(),pipeViews(id),r.device());
        for(var before:host.coordinator().before(owner)){var reading=pipeReading(before.last(),before.views().getOrDefault(id,List.of()),r.device());if(reading!=null)return reading;}
        return null;
    }
    private static FluidWorldAuthority.InstrumentReading pipeReading(com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver.Result last,List<PhysicalFluidTopology.View> views,PhysicalFluidTopology.Device device) {
        for(var observed:last.observations())for(var sample:observed.flowSamples())if(sample.host()==device.id())
            return new FluidWorldAuthority.InstrumentReading(sample.pressure(),observed.temperature(),observed.flowing(),sample.massFlow(),sample.volumeFlow(),observed.density()>0?observed.density():Double.NaN);
        if(device.actuator()){var own=FluidWorldAuthority.atInlet(last,device.id());if(own!=null)return own;}
        for(var mapping:views) {
            if(!Double.isFinite(mapping.tap()))continue;
            for(var observed:last.observations())if(observed.pipe()==mapping.pipeId()) {
                int way=mapping.positive()?1:-1;boolean dense=observed.density()>0;
                return new FluidWorldAuthority.InstrumentReading(observed.pressure(mapping.tap(),device.position().y(),!mapping.forward()),observed.temperature(),observed.flowing(),
                        observed.massFlow()*way,dense?observed.massFlow()/observed.density()*way:0,dense?observed.density():Double.NaN);
            }
        }
        return null;
    }
    /**
     * The gas valve {@code valve} fills as device {@code sensor} reads its pressure, {@code measured} Pa now and {@code set} Pa wanted ({@link com.wormzjl.icheme.science.fluid.network.GasPocket#read}),
     * on the network a reading shows; null where there is none. A read of cached state: it wakes and advances nothing. A valve before the check valve that
     * feeds the sensor's network fills it through that check valve's port.
     */
    com.wormzjl.icheme.science.fluid.network.GasPocket gasPocket(long sensor,long valve,double measured,double set) {
        Long owner=owner(valve);if(owner==null)return null;
        double makeup=Double.NaN;var reach=reach(sensor,valve);
        if(reach!=null) {
            if(reach.down())return null;
            makeup=com.wormzjl.icheme.science.fluid.network.GasPocket.makeup(host.coordinator().presentation(owner).graph(),host.coordinator().model(owner),valve);
            owner=owner(sensor);valve=CheckCut.port(reach.steps().getFirst().getFirst(),false);
        }
        long line=0;for(var view:pipeViews(sensor))if(Double.isFinite(view.tap()))line=view.pipeId();
        // What each machine passed in the last solved interval, at its suction.
        var last=host.coordinator().lastResult(owner).orElse(null);
        return com.wormzjl.icheme.science.fluid.network.GasPocket.read(host.coordinator().presentation(owner).graph(),host.coordinator().model(owner),sensor,line,valve,measured,set,makeup,pipe->{
            if(last!=null)for(var seen:last.observations())if(seen.pipe()==pipe.id())return seen.density()>0?Math.max(0,seen.massFlow())/seen.density():0;
            return 0;
        });
    }
    /** The exact reservoir contact of each pipe, from the same compile as the island. */
    Map<Long,PhysicalFluidTopology.Contact> tankContacts(long tank){return tankContacts.getOrDefault(tank,Map.of());}
    public Map<Long,PhysicalFluidTopology.Direction> tankFaces(long tank){return PhysicalFluidTopology.faces(tankContacts(tank));}

    PhysicalFluidTopology.Contact boundaryContact(long island, long device, long pipe) {
        return boundaryContacts.getOrDefault(island, Map.of()).get(new PhysicalFluidTopology.BoundaryEnd(device, pipe));
    }

    List<PhysicalFluidTopology.DiverterWaypoint> pipeDiverters(long island,long pipe) {
        return pipeDiverters.getOrDefault(island,Map.of()).getOrDefault(pipe,List.of());
    }

    /** A fitted pipe may be shut or may stop at a dead end before reaching a compiled connection. */
    boolean nozzleAttached(PhysicalFluidTopology.Device device, PhysicalFluidTopology.Contact contact) {
        var neighbour = PhysicalFluidTopology.across(topology::activeAt, WorldTopologyLedger.Registration::device,
                device, contact.cell(), contact.direction());
        return neighbour != null && device.mechanicallyJoins(neighbour.device(), contact.cell(), contact.direction());
    }
    /** The applied devices in one chunk. */
    public Collection<Long> chunk(String dimension,long chunk){var ids=chunkMembers.get(new ChunkKey(dimension,chunk));return ids==null?List.of():Collections.unmodifiableSet(ids);}
    @FunctionalInterface public interface ChunkVisitor{void visit(String dimension,long chunk,Collection<Long> devices);}
    /** Every chunk that holds an applied device, with its devices. */
    public void forEachChunk(ChunkVisitor visitor){chunkMembers.forEach((key,ids)->visitor.visit(key.dimension(),key.chunk(),Collections.unmodifiableSet(ids)));}
    /** A filter's captured solids: its island's, or an empty cake for a registered filter no island holds yet; null otherwise. */
    public InlineFilter cake(long filter) {
        Long island=owners.get(filter);
        if(island!=null)for(var pipe:host.coordinator().snapshot(island).graph().pipes())if(pipe.filter()!=null&&pipe.id()==PhysicalFluidTopology.filterIdentity(filter))return pipe.filter();
        var record=topology.latest().get(filter);return record!=null&&record.device().filter()?emptyFilter:null;
    }
    /** Events queued since the last {@link #applyPending()}. */
    public int unapplied(){return unapplied;}

    // ---- events ----

    /**
     * Queues edits as one ledger event and fences it on the islands it touches; {@link #applyPending()} applies it. The
     * touched set is the edited devices, every device joined to an edited position before or after the edit, and every
     * device reached from them through applied devices that no island owns and no queued event edits. An owned device
     * stands for its island, which the fence covers whole, and a queued device for the event that edits it; the walk
     * stops at both. A divider ({@link #divides}) the event does not edit stops the walk and stands for none of its islands; one
     * the event edits stands for all of them.
     */
    public WorldTopologyLedger.Event submit(List<WorldTopologyLedger.Edit> edits,long nextId,WorldTopologyLedger.Recovery recovery) {
        var latest=topology.latest();var proposed=new HashMap<Long,Optional<WorldTopologyLedger.Registration>>();var proposedAt=new HashMap<PhysicalFluidTopology.Position,WorldTopologyLedger.Registration>();
        var starts=new LinkedHashSet<PhysicalFluidTopology.Position>();var touched=new HashSet<Long>();var built=new HashMap<Long,Initialized>();
        for(var edit:edits) {
            var change=proposed.get(edit.id());var old=change!=null?change.orElse(null):latest.get(edit.id());
            if(old!=null){starts.add(old.device().position());for(var cell:old.device().cells())proposedAt.remove(cell,old);}
            touched.add(edit.id());
            if(edit.replacement()==null)proposed.put(edit.id(),Optional.empty());
            else {
                var record=edit.replacement();starts.add(record.device().position());proposed.put(edit.id(),Optional.of(record));for(var cell:record.device().cells())proposedAt.put(cell,record);
                if(record.charge()!=null&&old!=null)throw new IllegalArgumentException("A vessel takes a starting charge only where it is placed");
                if(record.device().boundary()&&(old==null||!record.spec().equals(old.spec()))){var node=initialize(record);node.inventory().solids().validate(MaterialRuntime.active().solids());built.put(edit.id(),new Initialized(record,node));}
            }
        }
        // The registry this event proposes: the queued one with these edits on top.
        java.util.function.Function<PhysicalFluidTopology.Position,WorldTopologyLedger.Registration> at=p->{
            var mine=proposedAt.get(p);if(mine!=null)return mine;var record=topology.latestAt(p);return record==null||proposed.containsKey(record.device().id())?null:record;
        };
        var queue=new ArrayDeque<PhysicalFluidTopology.Position>(starts);var seen=new HashSet<Long>();
        // Both sides of a removed link are visited, then connections are followed in the proposed registry. A neighbour
        // the edited device joins neither before nor after the edit is not touched: it shares no flow path with the
        // edit, and fencing its island would make the event wait on an unrelated network (a held one, for good). A device
        // is met through its contacts: its faces, or a vessel's ports in other cells.
        for(var start:starts) {
            var before=topology.latestAt(start);
            if(before!=null)for(var contact:before.device().contacts()){var next=PhysicalFluidTopology.across(topology::latestAt,WorldTopologyLedger.Registration::device,before.device(),contact.cell(),contact.direction());if(joined(before,next,contact))queue.add(next.device().position());}
            var after=at.apply(start);
            if(after!=null)for(var contact:after.device().contacts()){var next=PhysicalFluidTopology.across(at,WorldTopologyLedger.Registration::device,after.device(),contact.cell(),contact.direction());if(joined(after,next,contact))queue.add(next.device().position());}
        }
        while(!queue.isEmpty()) {
            var position=queue.removeFirst();var record=at.apply(position);if(record==null)continue;long id=record.device().id();if(!seen.add(id))continue;touched.add(id);
            // A divider the event does not edit is never walked through: what lies beyond it is another island.
            if(!starts.contains(record.device().position())&&(divides(record)||standsForItsComponent(id)||topology.pending(id)))continue;
            for(var contact:record.device().contacts()) {
                var neighbor=PhysicalFluidTopology.across(at,WorldTopologyLedger.Registration::device,record.device(),contact.cell(),contact.direction());if(neighbor!=null&&record.device().joins(neighbor.device(),contact.cell(),contact.direction()))queue.add(neighbor.device().position());
            }
        }
        var edited=new HashSet<Long>();for(var edit:edits)edited.add(edit.id());
        var prepared=topology.queue(edits,touched,nextId,recovery);var affected=new HashSet<Long>();for(long id:touched)affected.addAll(standsFor(id,edited));
        host.coordinator().fence(prepared.event().id(),prepared.event().tick(),affected);topology.commit(prepared);unapplied++;
        if(!built.isEmpty())validatedStock.put(prepared.event().id(),built);
        return prepared.event();
    }
    private static boolean joined(WorldTopologyLedger.Registration a,WorldTopologyLedger.Registration b,PhysicalFluidTopology.Contact contact){return a!=null&&b!=null&&a.device().joins(b.device(),contact.cell(),contact.direction());}
    /** Applies what is ready, at most sixteen batches (see the class comment); returns whether one queued a solid recovery. */
    public boolean applyPending() {
        unapplied=0;boolean queuedRecovery=false;
        for(int count=0;count<16&&topology.hasPendingEvents();count++) {
            var batch=nextBatch();if(batch==null)break;
            committing=false;
            try{queuedRecovery|=apply(batch);for(var event:batch.events())refused.remove(event.id());}
            // What a solver's worker takes as a hold of its network (ProcessSolveJobs), and the kernel's two refusals that are no argument's.
            catch(IllegalArgumentException|PengRobinsonKernel.NoPhysicalRoot|PengRobinsonKernel.RootCoalescence state){if(committing)throw state;refuse(batch,state);}
        }
        return queuedRecovery;
    }
    /**
     * A fluid state refused to rebuild the networks of {@code batch}, before anything was committed: the edit stays queued, its islands are held at its
     * tick with the reason on their status lines, and it is tried again on a hold's ladder ({@link IslandCoordinator#refused}); the rest of the plant runs
     * on (owner decision 2026-12-31, documentation/2026-12-30-reactor-world-crash). Of several edits applied together each is first tried alone, so only the
     * failing one waits.
     */
    private void refuse(Batch batch,RuntimeException state) {
        if(batch.events().size()>1){for(var event:batch.events())refused.put(event.id(),new Refused(0,0));return;}
        var event=batch.events().getFirst();var before=refused.get(event.id());int times=before==null?1:before.times()+1;
        long wait=host.coordinator().refused(batch.affected(),times,String.valueOf(state.getMessage()));
        refused.put(event.id(),new Refused(times,Math.addExact(topology.onlineTick(),wait)));
        com.wormzjl.icheme.IChemE.LOGGER.warn("fluid_edit={} status=REFUSED times={} retry_in_ticks={} devices={} islands={} detail={}",event.id(),times,wait,edited(event),batch.affected(),String.valueOf(state));
    }
    private record Batch(List<WorldTopologyLedger.Event> events,Set<Long> affected,String dimension,long tick) {}
    /**
     * The next batch, or null: in queue order, every event of the first applicable tick and dimension that meets no
     * earlier event left out and whose owners (the islands fenced for it, and the owners of what it touches) are
     * aligned at its tick. A filter recovery and an event refused before are applied alone, the latter not before its next try.
     * No island snapshot is built here.
     */
    private Batch nextBatch() {
        var coordinator=host.coordinator();var taken=new ArrayList<WorldTopologyLedger.Event>();var affected=new HashSet<Long>();String dimension=null;long tick=-1;
        var blockedIds=new HashSet<Long>();var blockedPositions=new HashSet<PhysicalFluidTopology.Position>();
        for(var footprint:topology.footprints()) {
            var event=footprint.event();if(tick>=0&&event.tick()>tick)break;
            String eventDimension=footprint.positions().iterator().next().dimension();
            var before=refused.get(event.id());boolean alone=event.recovery()!=null||before!=null;
            boolean take=!footprint.meets(blockedIds,blockedPositions)&&(dimension==null||dimension.equals(eventDimension))&&(!alone||taken.isEmpty())&&(before==null||before.retryTick()<=topology.onlineTick());
            Set<Long> owners=take?owners(event):Set.of();
            if(take)take=coordinator.aligned(event.id(),owners);
            if(!take){blockedIds.addAll(footprint.ids());blockedPositions.addAll(footprint.positions());continue;}
            taken.add(event);affected.addAll(owners);dimension=eventDimension;tick=event.tick();
            if(alone)break;
        }
        return taken.isEmpty()?null:new Batch(List.copyOf(taken),Set.copyOf(affected),dimension,tick);
    }
    /** An event's owners: islands already fenced for it (the coordinator's fence index) and the current owners of the
     * identities it touches; a missing fence is installed. */
    private Set<Long> owners(WorldTopologyLedger.Event event) {
        var coordinator=host.coordinator();var affected=new HashSet<Long>(coordinator.fencedIslands(event.id()));
        var edited=edited(event);for(long id:event.touched())affected.addAll(standsFor(id,edited));
        for(long id:affected)if(!coordinator.hasFence(id,event.id()))coordinator.fence(event.id(),event.tick(),List.of(id));
        return affected;
    }
    private static WorldTopologyLedger.Registration current(Map<Long,Optional<WorldTopologyLedger.Registration>> changed,Map<Long,WorldTopologyLedger.Registration> active,long id) {
        var change=changed.get(id);return change!=null?change.orElse(null):active.get(id);
    }
    /** Applies one batch; returns whether it queued a solid recovery. */
    private boolean apply(Batch batch) {
        var coordinator=host.coordinator();var events=batch.events();var affected=batch.affected();var active=topology.active();
        // What the affected islands hold - boundary stock and filter cakes - read once each, already aligned.
        // Each node is held on its island's model (V2: an island carries its own compound list); {@code models} says which.
        var stock=new HashMap<Long,PassiveNetwork.Reservoir>();var models=new HashMap<Long,FluidThermodynamics>();var cakes=new HashMap<Long,InlineFilter>();
        // Each affected island's graph: a replacement on the same lines carries its states (TopologyChange), so it keeps its list.
        var originalGraphs=new HashMap<Long,PassiveNetwork>();
        // A junction's buffer is not inventory (owner decision D46): the junctions of an island the batch replaces leave
        // with it and the recompile mints new ones, and the ledger books neither. A junction's composition therefore
        // resets at a topology edit, to the balance on the laws it last ran ({@link RanPlans}).
        for(long island:affected) {
            var graph=coordinator.snapshot(island).graph();var islandModel=coordinator.model(island);originalGraphs.put(island,graph);
            for(var node:graph.reservoirs())if(!node.junction()&&node.id()>0){stock.put(node.id(),node);models.put(node.id(),islandModel);}
            for(var pipe:graph.pipes())if(pipe.filter()!=null)cakes.put(pipe.id()-Long.MIN_VALUE,pipe.filter());
        }
        WorldTopologyLedger.RecoveredSolid recovered=null;InlineFilter released=null;long recoveredFilter=0;
        for(var event:events)if(event.recovery()!=null) {
            var request=event.recovery();var cake=cakes.get(request.filterId());var record=active.get(request.filterId());
            if(record!=null&&cake!=null&&!cake.captured().empty()&&(request.player()==null||host.acceptsRecovery(request.player()))){
                recovered=new WorldTopologyLedger.RecoveredSolid(record.device().position(),request.player(),cake.captured(),cake.energyJoule());released=cake;recoveredFilter=request.filterId();cakes.put(request.filterId(),cake.cleared());
            // The event still applies (its revision is spent); the refusal reaches the player with the reply to
            // the recovery input on its menu's next bucket, never as a message pushed from here.
            }else if(request.player()!=null)host.refused(event.id(),"Filter unchanged: inventory full or no captured solids");
        }
        // The registry after the batch, as changes over the applied one. The ledger books every construction and
        // destruction in order; the islands see only the net change (a tank placed and broken in one batch is neither).
        var changed=new LinkedHashMap<Long,Optional<WorldTopologyLedger.Registration>>();
        var additions=new LinkedHashMap<Long,PassiveNetwork.Reservoir>();var removed=new LinkedHashMap<Long,PassiveNetwork.Reservoir>();
        var constructed=new ArrayList<PassiveNetwork.Reservoir>();var destroyed=new ArrayList<PassiveNetwork.Reservoir>();
        // The vessels placed with a charge: it is booked at them, a record of their island's first interval, and not as constructed.
        var charged=new HashSet<Long>();
        // The storage tanks placed with one: it is their unit's, and booked where the batch is committed.
        var startingFills=new LinkedHashMap<Long,PassiveNetwork.Reservoir>();
        var ruptures=new ArrayList<Runnable>();
        for(var event:events)for(var edit:event.edits()) {
            var old=current(changed,active,edit.id());var replacement=edit.replacement();
            if(replacement==null) {
                changed.put(edit.id(),Optional.empty());startingFills.remove(edit.id());var previous=stock.remove(edit.id());
                if(edit.rupture()&&old!=null)ruptures.add(host.prepareRupture(old,previous==null?null:IslandSets.paddedNode(previous,models.get(edit.id()),model)));
                if(previous!=null&&previous.kind()==PassiveNetwork.NodeKind.RESERVOIR){destroyed.add(IslandSets.paddedNode(previous,models.get(edit.id()),model));if(additions.remove(edit.id())==null)removed.put(edit.id(),previous);
                    // Placed with its charge and gone again in one batch: no island books it.
                    else if(charged.remove(edit.id()))constructed.add(destroyed.getLast());}
            } else {
                changed.put(edit.id(),Optional.of(replacement));
                // A desalter unit's vessel is no node: its contents are the unit's (DesalterUnit), whatever its edit.
                if(Placement.cutUnit(replacement)||Placement.cutUnit(old)) {
                    if(replacement.charge()!=null)startingFills.put(edit.id(),initialize(replacement));
                    continue;
                }
                boolean moved=old!=null&&!old.device().position().equals(replacement.device().position()),respecified=old==null||!old.spec().equals(replacement.spec());
                if(old!=null&&old.device().kind()==com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.RESERVOIR) {
                    // A vessel rebuilt where it now stands or to another size (a layout refresh, batch
                    // 2026-10-26-backward-compat) keeps what it holds: its moles, energy and solids, in its new geometry.
                    // No stream carries potential energy (D37, S1), so a move books nothing; the island's next interval
                    // start closes its state to the new capacity (InventoryEquilibrium.refresh), never this tick.
                    var node=stock.get(edit.id());if(node==null)throw new IllegalStateException("Topology event reached vessel "+edit.id()+" outside the islands it fenced");
                    if(moved||respecified) {
                        var spec=replacement.spec();var held=node.inventory();
                        // A breach or its repair (batch 2026-11-15-pollution-system, WP6b) is such an edit: the vessel stands open while
                        // its spec is vented (FluidDeviceSpec.vented), never rigid and with no gas blanket, and keeps what it holds, its tags too.
                        var inventory=respecified?new PassiveNetwork.Inventory(spec.volume(),held.moles(),held.internalEnergy(),held.solids(),spec.levelHeight(),spec.vented(),spec.geometry(),null,spec.tower(),held.rigid()&&!spec.vented()).withBlanket(spec.ventedBlanket()).withTags(held.tags()):held;
                        var rebuilt=new PassiveNetwork.Reservoir(node.id(),replacement.device().position().y(),node.state(),node.kind(),inventory);
                        stock.put(edit.id(),rebuilt);if(additions.containsKey(edit.id()))additions.put(edit.id(),rebuilt);
                    }
                } else if(moved&&replacement.device().boundary()&&!respecified&&stock.containsKey(edit.id())){var node=stock.get(edit.id());stock.put(edit.id(),new PassiveNetwork.Reservoir(node.id(),replacement.device().position().y(),node.state(),node.kind(),node.inventory()));}
                else if(replacement.device().boundary()&&respecified) {
                    // The reservoir the submit validated, where it validated this registration; otherwise a flash here.
                    var validated=validatedStock.containsKey(event.id())?validatedStock.get(event.id()).remove(edit.id()):null;
                    var initialized=validated!=null&&validated.registration().equals(replacement)?validated.reservoir():initialize(replacement);stock.put(edit.id(),initialized);models.put(edit.id(),model);
                    if(initialized.kind()==PassiveNetwork.NodeKind.RESERVOIR){if(replacement.charge()==null)constructed.add(initialized);else charged.add(edit.id());additions.put(edit.id(),initialized);}
                }
            }
        }
        for(var event:events)validatedStock.remove(event.id());
        var changedAt=new HashMap<PhysicalFluidTopology.Position,WorldTopologyLedger.Registration>();for(var change:changed.values())change.ifPresent(r->{for(var cell:r.device().cells())changedAt.put(cell,r);});
        java.util.function.Function<PhysicalFluidTopology.Position,WorldTopologyLedger.Registration> at=p->{
            var mine=changedAt.get(p);if(mine!=null)return mine;var record=topology.activeAt(p);return record==null||changed.containsKey(record.device().id())?null:record;
        };
        // The connected components, after the batch, of every device the events touched and every device of the islands
        // they replace: the only part of the registry the batch can change. A divider the batch does not edit ends the
        // walk (it is a leaf of what is compiled): beyond it lie other islands, which the batch does not change.
        var editedIds=new HashSet<Long>();for(var event:events)editedIds.addAll(edited(event));
        var selected=new HashSet<Long>();for(var event:events)selected.addAll(event.touched());for(long island:affected)selected.addAll(members(island));
        var component=new LinkedHashMap<Long,WorldTopologyLedger.Registration>();var queue=new ArrayDeque<WorldTopologyLedger.Registration>();
        for(long id:selected){var record=current(changed,active,id);if(record!=null&&component.putIfAbsent(id,record)==null)queue.add(record);}
        while(!queue.isEmpty()) {
            var record=queue.removeFirst();if(divides(record)&&!editedIds.contains(record.device().id()))continue;
            for(var contact:record.device().contacts()) {
                var neighbor=PhysicalFluidTopology.across(at,WorldTopologyLedger.Registration::device,record.device(),contact.cell(),contact.direction());
                if(neighbor!=null&&record.device().joins(neighbor.device(),contact.cell(),contact.direction())&&component.putIfAbsent(neighbor.device().id(),neighbor)==null)queue.add(neighbor);
            }
        }
        // The compile reads every boundary on the world model's list (each node evaluated there from its own amounts), so the
        // junctions it seeds from one are on it too; each replacement then takes its own list (V2), every node read from
        // {@code origins}, the stock as it was held.
        var componentStock=new HashMap<Long,PassiveNetwork.Reservoir>();var componentCakes=new HashMap<Long,InlineFilter>();var origins=new HashMap<Long,IslandSets.Origin>();
        for(var record:component.values()) {
            long id=record.device().id();
            if(record.device().boundary()&&!Placement.cutUnit(record)) {
                // A fixed boundary's state is the same in every island that holds it and nothing changes it: one met at the
                // edge of the walk, whose islands the batch does not replace, is read from the registry's copy.
                var state=stock.get(id);var on=models.get(id);if(state==null&&record.device().fixed()){state=fixedStates.get(id);on=fixedModels.get(id);}
                if(state==null)throw new IllegalStateException("Topology event reached boundary "+id+" outside the islands it fenced");
                origins.put(id,new IslandSets.Origin(state,on));componentStock.put(id,IslandSets.node(state,on,model));
            }
            if(record.device().filter()) {
                var cake=cakes.get(id);
                // A filter on a dead-end branch (owner decision D18) sits in a dormant island of its own, which the walk may
                // reach beyond the islands the batch replaces without the event touching it: its cake is read from there, and
                // it must come out of this compile dormant again (checked below), so that island stays as it is.
                if(cake==null&&active.containsKey(id)&&dormantFilter(id)&&!affected.contains(owners.get(id)))cake=dormantCake(id);
                if(cake==null){if(active.containsKey(id)&&active.get(id).device().filter())throw new IllegalStateException("Topology event reached filter "+id+" outside the islands it fenced");cake=emptyFilter;}
                componentCakes.put(id,cake);
            }
        }
        addBurnerSinks(component.values(),componentStock,model);DesalterCut.boundaries(component.values(),componentStock,model);BoilerCut.boundaries(component.values(),componentStock,model);ReactorCut.boundaries(component.values(),componentStock,model);PurifierCut.boundaries(component.values(),componentStock,model);StorageCut.boundaries(component.values(),componentStock,model);CheckCut.boundaries(component.values(),topology.checks(),componentStock,model);
        var compiled=PhysicalFluidTopology.compile(component.values().stream().map(WorldTopologyLedger.Registration::device).toList(),componentStock,componentCakes,
                com.wormzjl.icheme.science.fluid.network.NetworkReduction.ambient(model),flowmeters,reliefs(component.values()),closedSides(component.values()),fouling(component.values()),outlets(component.values()));
        FluidRuntimeDiagnostics.count(FluidRuntimeDiagnostics.topologyBatches);FluidRuntimeDiagnostics.count(FluidRuntimeDiagnostics.topologyEvents,events.size());
        FluidRuntimeDiagnostics.count(FluidRuntimeDiagnostics.compiledDevices,component.size());
        // The islands this batch splits: an original whose devices land in two or more of the new islands (owner decision
        // 2026-11-04: only a split's parts drop the compounds that are exactly zero everywhere in them).
        var partsOf=new HashMap<Long,Set<Integer>>();
        for(int k=0;k<compiled.islands().size();k++) {
            var island=compiled.islands().get(k);if(island.physicalIds().stream().noneMatch(selected::contains))continue;
            for(long device:island.physicalIds()){if(shared(device))continue;Long holder=owners.get(device);if(holder!=null&&affected.contains(holder))partsOf.computeIfAbsent(holder,x->new HashSet<>()).add(k);}
        }
        var split=new HashSet<Long>();partsOf.forEach((holder,parts)->{if(parts.size()>1)split.add(holder);});
        // The heat sides this batch restates (queued again unchanged at a deposit step, Integrity.flushAndRestate), by their
        // passages' pipe ids: each keeps its line in its replacement, its bore and its law's coefficients aside (batch
        // 2026-12-01-fouling-step-cold-restart). A placement, a removal, a move or any other edit is not a restate.
        var restated=new HashSet<Long>();
        for(var entry:changed.entrySet()) {
            var before=active.get(entry.getKey());var after=entry.getValue().orElse(null);
            if(before!=null&&after!=null&&after.device().equals(before.device())&&after.spec().equals(before.spec())&&Integrity.kind(after)==Integrity.Kind.HEAT_SIDE)
                restated.add(PhysicalFluidTopology.sideIdentity(entry.getKey()));
        }
        var replacements=new ArrayList<IslandCoordinator.Replacement>();var replacementMembers=new LinkedHashMap<Long,List<Long>>();long nextId=topology.nextIdentity();
        var replacementContacts = new HashMap<Long, Map<PhysicalFluidTopology.BoundaryEnd, PhysicalFluidTopology.Contact>>();
        var replacementDiverters=new HashMap<Long,Map<Long,List<PhysicalFluidTopology.DiverterWaypoint>>>();
        var replacementPorts=new HashMap<Long,Long>();
        var ran=new ArrayList<RanPlans.Ran>();for(var original:originalGraphs.entrySet())ran.add(new RanPlans.Ran(original.getValue(),coordinator.model(original.getKey())));
        // What the lines held, and by new island the fittings it has of them ({@link LineCarry}); a fitting no new island has is booked by the first that holds a device of its island.
        var lines=new ArrayList<LineCarry.Held>();for(var original:originalGraphs.entrySet())lines.addAll(LineCarry.fittings(original.getKey(),original.getValue(),coordinator.model(original.getKey())));
        var carries=new IdentityHashMap<PhysicalFluidTopology.Island,Map<Integer,LineCarry.Held>>();Set<LineCarry.Held> gone=Collections.newSetFromMap(new IdentityHashMap<>());gone.addAll(lines);
        // Each device on the law it last ran: a compile states a valve on its own page and the network runs it on its control box, which is no other line.
        var lastLaws=new IdentityHashMap<PhysicalFluidTopology.Island,PassiveNetwork>();var graphs=new IdentityHashMap<PhysicalFluidTopology.Island,PassiveNetwork>();
        for(var island:compiled.islands())if(island.physicalIds().stream().anyMatch(selected::contains)) {
            var graph=LineCarry.named(island.graph(),originalGraphs.values());graphs.put(island,graph);
            var asRan=RanPlans.lawsAsRan(graph,ran,changed.keySet());var carry=LineCarry.kept(asRan,lines,restated);
            lastLaws.put(island,asRan);carries.put(island,carry);carry.values().forEach(gone::remove);
        }
        for(var island:compiled.islands())if(island.physicalIds().stream().anyMatch(selected::contains)) {
            // A fixed boundary the compile left alone (no connection in the part it compiled) keeps any island of it the
            // batch does not replace, and gets no island of its own; one with no such island is an island of one, as ever.
            if(island.graph().pipes().isEmpty()&&island.physicalIds().size()==1) {
                long only=island.physicalIds().iterator().next();
                if(fixedDevice(only)&&islandsOf(only).stream().anyMatch(other->!affected.contains(other)))continue;
            }
            for(long device:island.physicalIds()){Long holder=owners.get(device);if(holder!=null&&!affected.contains(holder)&&!shared(device))
                throw new IllegalStateException("Topology event reached device "+device+" outside the islands it fenced");}
            var restatedHere=new HashSet<Long>();if(!restated.isEmpty())for(var pipe:island.graph().pipes())if(restated.contains(pipe.id()))restatedHere.add(pipe.id());
            // The originals whose lines it has: TopologyChange carries their last interval onto it.
            var asRan=lastLaws.get(island);
            var kept=new HashSet<Long>();for(var original:originalGraphs.entrySet())if(PassiveNetwork.sameLines(original.getValue(),asRan,restatedHere))kept.add(original.getKey());
            var carry=carries.get(island);var lost=new ArrayList<LineCarry.Held>();
            for(long device:island.physicalIds()){Long holder=partedDevice(device)?null:owners.get(device);if(holder!=null)for(var line:lines)if(line.island()==holder&&gone.remove(line))lost.add(line);}
            // The island's own compound list (V2) and its graph on it; the recompile's junctions are minted there (start state,
            // decision D37, and buffer size, D25), and each fill is booked at its fitting (LineCarry).
            var compounds=compounds(island,affected,split,kept,origins,id->current(changed,active,id),carry.values(),lost);
            int carried=(int)compounds.stream().filter(c->!c.equals(com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator.WATER)).count();
            String held=carried>compoundCap?"an island carries at most "+compoundCap+" compounds and water; joined, this one would carry "+carried
                    +": separate its parts to run it":null;
            var own=model.island(compounds);
            var filled=RanPlans.mint(LineCarry.onto(IslandSets.onto(graphs.get(island),model,own,origins),own,carry),own,ran,changed.keySet());
            long id=nextId++;replacements.add(new IslandCoordinator.Replacement(id,filled,own,held,restatedHere,kept,LineCarry.booked(filled,own,carry,lost,charged)));replacementMembers.put(id,island.physicalIds().stream().sorted().toList());
            for(var node:island.graph().reservoirs())if(UnitPorts.owner(node.id())!=0)replacementPorts.put(node.id(),id);
            if (!island.boundaryContacts().isEmpty()) replacementContacts.put(id, island.boundaryContacts());
            if(!island.pipeDiverters().isEmpty())replacementDiverters.put(id,island.pipeDiverters());
        }
        committing=true;
        var eventIds=new LinkedHashSet<UUID>();for(var event:events)eventIds.add(event.id());
        var preparation=topology.applyBatch(List.copyOf(eventIds),constructed,destroyed,weights,model.tagModel(),nextId);
        var prepared=recovered==null?preparation:topology.withRecovery(preparation,recovered);
        var removedDevices=new HashSet<Long>();var removedRecords=new ArrayList<WorldTopologyLedger.Registration>();var addedRecords=new ArrayList<WorldTopologyLedger.Registration>();
        // The chunk index follows a moved device (a layout refresh, decision D7): out of its old chunk, into its new one.
        for(var entry:changed.entrySet()){var before=active.get(entry.getKey());if(entry.getValue().isEmpty()){if(before!=null){removedDevices.add(entry.getKey());removedRecords.add(before);}}else{var after=entry.getValue().orElseThrow();if(before==null)addedRecords.add(after);else if(!before.device().position().equals(after.device().position())){removedRecords.add(before);addedRecords.add(after);}}}
        var samples=samples(affected,replacementMembers,coordinator);
        // A check valve the batch does not edit, at the edge of its walk, keeps what it shows of the network beyond it.
        var beyond=new HashMap<Long,List<PhysicalFluidTopology.View>>();var replaced=new HashSet<Long>();
        for(var graph:originalGraphs.values())for(var pipe:graph.pipes())replaced.add(pipe.id());
        for(var record:component.values())if(record.device().parts()&&!editedIds.contains(record.device().id())) {
            var stays=pipeViews(record.device().id()).stream().filter(view->!replaced.contains(view.pipeId())).toList();
            if(!stays.isEmpty())beyond.put(record.device().id(),stays);
        }
        host.topology(batch.dimension(),eventIds,affected,replacements,batch.tick(),topology.onlineTick(),additions,removed.keySet(),recovered==null?Map.of():Map.of(PhysicalFluidTopology.filterIdentity(recoveredFilter),released),()->{
            topology.commit(prepared);
            for(var entry:startingFills.entrySet()) {
                var unit=StorageUnit.placed(entry.getValue(),model.tagModel());topology.storage(unit);topology.minted(unit.contents());
            }
            for(long id:component.keySet()){diagnostics.remove(id);pipeViews.remove(id);tankContacts.remove(id);}
            for(long id:removedDevices){diagnostics.remove(id);pipeViews.remove(id);tankContacts.remove(id);owners.remove(id);fixedOwners.remove(id);fixedStates.remove(id);fixedModels.remove(id);}
            diagnostics.putAll(compiled.diagnostics());pipeViews.putAll(compiled.pipeViews());tankContacts.putAll(compiled.tankContacts());
            beyond.forEach((id,stays)->{diagnostics.remove(id);pipeViews.merge(id,stays,(made,old)->java.util.stream.Stream.concat(made.stream(),old.stream()).toList());});
            for(var entry:origins.entrySet())if(fixedDevice(entry.getKey())){fixedStates.put(entry.getKey(),entry.getValue().node());fixedModels.put(entry.getKey(),entry.getValue().model());}
            for(long island:affected){var devices=members.remove(island);if(devices!=null)for(long device:devices)unbind(device,island);}
            replacementMembers.forEach((island,devices)->{members.put(island,devices);for(long device:devices)bind(device,island);});
            portOwners.values().removeIf(affected::contains);portOwners.putAll(replacementPorts);unreached();
            affected.forEach(boundaryContacts::remove);
            boundaryContacts.putAll(replacementContacts);
            affected.forEach(pipeDiverters::remove);
            pipeDiverters.putAll(replacementDiverters);
            for(var record:removedRecords)chunkRemove(record);for(var record:addedRecords)chunkAdd(record);
            var recompiled=new HashSet<>(component.keySet());recompiled.removeAll(removedDevices);
            host.committed(Set.copyOf(removedDevices),Set.copyOf(recompiled));
        });
        samples.forEach(coordinator::before);
        // A queued event that reaches a replacement island is fenced on it now: it will change that island. It reaches it
        // through a device the island owns, or through devices no island owns: submit's walk stopped at a device a queued
        // event placed, and this batch may have left that device owned by no island (a dead-end pipe), so the island
        // beyond it was never fenced for the later event, whose own component walk will reach it.
        if(!replacements.isEmpty()) {
            var fresh=new HashSet<Long>();for(var replacement:replacements)fresh.add(replacement.id());
            for(var future:topology.events())for(long owner:reached(future,component.keySet()))
                if(fresh.contains(owner)&&!coordinator.hasFence(owner,future.id()))coordinator.fence(future.id(),future.tick(),List.of(owner));
            // An edit refused on a network this batch made anew is tried on the new one at once.
            refused.replaceAll((id,r)->Collections.disjoint(coordinator.fencedIslands(id),fresh)?r:new Refused(r.times(),0));
        }
        ruptures.forEach(Runnable::run);
        return recovered!=null;
    }
    /**
     * A new island's compound list (batch 2026-11-04-refinery-compounds, V2; owner decisions 2026-11-04): nitrogen (the
     * ambient and the junction placeholder), every compound its stock holds (a vessel's or a boundary's amounts, a crystal's
     * compound, a filter cake's crystals), every compound a running column's port in it may deliver, and the whole list of
     * every island it takes a device from, unless the batch splits that island: a list only grows while its island lives.
     * An island on the same lines as an original ({@code kept}) carries that original's states and result
     * (TopologyChange), so it takes that original's whole list, water included, whatever owns its devices: an island of a
     * lone generator or void owns none, and its edited spec would otherwise leave the old state on a list without it.
     * {@code carried} and {@code lost}: the fittings it has of the originals', and those whose contents its fills book ({@link LineCarry}): what they hold is on the list.
     * Water is on every list. In any order; the model puts it in the package's.
     */
    private List<String> compounds(PhysicalFluidTopology.Island island,Set<Long> affected,Set<Long> split,Set<Long> kept,Map<Long,IslandSets.Origin> origins,
                                   java.util.function.LongFunction<WorldTopologyLedger.Registration> registration,Collection<LineCarry.Held> carried,Collection<LineCarry.Held> lost) {
        var set=IslandSets.held(island.graph(),model,origins);
        // What its lines keep, and what the records of its fills state.
        // A water that holds a gas as ions alone brings the gas they come back to.
        for(var lines:List.of(carried,lost))for(var held:lines){IslandSets.amounts(held.node(),held.model(),set);IslandSets.ions(held.node().inventory(),held.model(),set);}
        for(long original:kept)keep(host.coordinator().model(original),set);
        // A cut desalter's generator delivers what its accounts hold (DesalterCut.compounds), as a column outlet does.
        // Its unit's kind is the registration this compile holds (batch review F1): the unit's own batch included.
        for(var node:island.graph().reservoirs())if(UnitPorts.owner(node.id())!=0)set.addAll(host.portCompounds(node.id(),registration));
        for(long device:island.physicalIds()) {
            // W3b option A: a column or still outlet names Water whatever its account holds now, so its island is wet.
            if(fixedDevice(device)){set.addAll(host.portCompounds(device,registration));continue;}
            // A check valve is of both its networks: neither's list is the other's, but for what its port may give (above).
            Long holder=partedDevice(device)?null:owners.get(device);
            if(holder!=null&&affected.contains(holder)&&!split.contains(holder))keep(host.coordinator().model(holder),set);
        }
        IslandSets.boundGas(set,model);
        return new ArrayList<>(set);
    }
    /** An island's whole list into {@code set}: its compounds, and water where its model carries water. */
    private static void keep(FluidThermodynamics island,Set<String> set) {
        set.addAll(island.compounds());
        if(island.wet())set.add(com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator.WATER);
    }
    /**
     * The owners of the applied devices reached from an event's touched devices (those of them in {@code within}, a union
     * of connected components of the applied registry): an owned device stands for its island, and the walk goes on through
     * devices no island owns, following connections as {@link #apply} compiles them. A divider stands for its
     * islands only when the event edits it, and is never walked through.
     */
    private Set<Long> reached(WorldTopologyLedger.Event event,Set<Long> within) {
        var found=new HashSet<Long>();var seen=new HashSet<Long>();var queue=new ArrayDeque<WorldTopologyLedger.Registration>();var edited=edited(event);
        for(long id:event.touched())if(within.contains(id)&&seen.add(id)){var record=topology.active().get(id);if(record!=null)queue.add(record);}
        while(!queue.isEmpty()) {
            var record=queue.removeFirst();long id=record.device().id();
            found.addAll(standsFor(id,edited));if(divides(record)||standsForItsComponent(id))continue;
            for(var contact:record.device().contacts()) {
                var neighbor=PhysicalFluidTopology.across(topology::activeAt,WorldTopologyLedger.Registration::device,record.device(),contact.cell(),contact.direction());
                if(neighbor!=null&&record.device().joins(neighbor.device(),contact.cell(),contact.direction())&&seen.add(neighbor.device().id()))queue.add(neighbor);
            }
        }
        return found;
    }
    /**
     * Whether a device's island stands for everything connected to it, so a walk may stop there: it is owned, and not a
     * filter in a dormant island of its own (the compiler gives each filter of a component with no boundary, and each filter
     * on a dead-end branch, its own island, so a chain of such filters is one component and several islands).
     */
    private boolean standsForItsComponent(long id) {
        return owners.containsKey(id)&&!dormantFilter(id);
    }
    /** Whether an applied filter sits in a dormant island of its own (no destination on its branch, or no boundary at all). */
    private boolean dormantFilter(long filter) {
        Long owner=owners.get(filter);var record=topology.active().get(filter);
        return owner!=null&&record!=null&&record.device().filter()&&members.getOrDefault(owner,List.of()).size()==1;
    }
    /** A dormant filter's cake, as its island holds it (read without materialising: nothing moves it there). */
    private InlineFilter dormantCake(long filter) {
        long identity=PhysicalFluidTopology.filterIdentity(filter);
        for(var pipe:host.coordinator().observe(owners.get(filter)).graph().pipes())if(pipe.id()==identity)return pipe.filter();
        return null;
    }
    /** Whether a registered device (applied, else queued) is a fixed boundary: a generator or a void. */
    private boolean fixedDevice(long id) {
        var record=topology.active().get(id);if(record==null)record=topology.latest().get(id);
        return record!=null&&record.device().fixed();
    }
    /** Whether a registered device (applied, else queued) is a check valve, or was one before the batch at hand, and so belongs to the network of each of its sides. */
    private boolean partedDevice(long id) {
        var now=topology.active().get(id);var next=topology.latest().get(id);
        return CheckCut.valve(now)||CheckCut.valve(next);
    }
    /** Whether several islands may hold {@code id}: a fixed boundary or a check valve. */
    private boolean shared(long id){return fixedDevice(id)||partedDevice(id);}
    /** Every island a device belongs to: all of a fixed boundary's or a check valve's, the one of any other owned device, none otherwise. */
    private Set<Long> islandsOf(long device) {
        var shared=fixedOwners.get(device);if(shared!=null)return shared;
        Long owner=owners.get(device);return owner==null?Set.of():Set.of(owner);
    }
    /**
     * The islands an event's touched device stands for: every island of a device the event edits (a cut unit's are those of its ports), the island of any
     * other owned device, and none for a fixed boundary or a check valve it only passes (islands that share a generator or a void are
     * independent of each other, owner decision D17, as a check valve's two are). A lone boundary is the exception: an edit that touches it joins it,
     * and the batch that puts it into the joined island ends its island of one, so that island is fenced and replaced
     * with the rest (D32).
     */
    private Set<Long> standsFor(long device,Set<Long> edited) {
        if(edited.contains(device)){var record=topology.active().get(device);return record!=null&&Placement.cutUnit(record)?portIslands(device):islandsOf(device);}
        if(CheckCut.valve(topology.active().get(device)))return Set.of();
        if(!fixedDevice(device))return islandsOf(device);
        Long lone=loneIsland(device);return lone==null?Set.of():Set.of(lone);
    }
    /** The island of one of a fixed boundary no connection reaches (its only member), or null. */
    private Long loneIsland(long device) {
        for(long island:islandsOf(device))if(members.getOrDefault(island,List.of()).equals(List.of(device)))return island;
        return null;
    }
    private static Set<Long> edited(WorldTopologyLedger.Event event){var ids=new HashSet<Long>();for(var edit:event.edits())ids.add(edit.id());return ids;}
    private void bind(long device,long island) {
        if(fixedDevice(device)||CheckCut.valve(topology.active().get(device))){var set=fixedOwners.computeIfAbsent(device,ignored->new TreeSet<>());set.add(island);owners.put(device,set.first());}
        else owners.put(device,island);
    }
    private void unbind(long device,long island) {
        var set=fixedOwners.get(device);
        // By what it was bound as: a pipe that took a check valve, or lost it, is unbound under its old kind.
        if(set!=null){set.remove(island);if(set.isEmpty()){fixedOwners.remove(device);owners.remove(device);}else owners.put(device,set.first());}
        else owners.remove(device,island);
    }
    private void chunkAdd(WorldTopologyLedger.Registration record){var p=record.device().position();chunkMembers.computeIfAbsent(new ChunkKey(p.dimension(),chunkOf(p)),ignored->new LinkedHashSet<>()).add(record.device().id());}
    private void chunkRemove(WorldTopologyLedger.Registration record){var p=record.device().position();var key=new ChunkKey(p.dimension(),chunkOf(p));var ids=chunkMembers.get(key);if(ids!=null&&ids.remove(record.device().id())&&ids.isEmpty())chunkMembers.remove(key);}
    /** The packed chunk position of a block position (Minecraft's {@code ChunkPos.asLong}). */
    static long chunkOf(PhysicalFluidTopology.Position p){return (long)(p.x()>>4)&4294967295L|((long)(p.z()>>4)&4294967295L)<<32;}
}
