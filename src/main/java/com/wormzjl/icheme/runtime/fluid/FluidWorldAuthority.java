package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.equipment.TurbineExhaustLayout;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.RackGeometry;
import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.material.*;
import com.wormzjl.icheme.science.plant.column.OperationView;
import com.wormzjl.icheme.science.plant.column.Setpoints;
import com.wormzjl.icheme.science.plant.still.BatchStill;
import com.wormzjl.icheme.science.equipment.ExchangerPlantPorts;
import com.wormzjl.icheme.science.equipment.HeatSides.Side;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import com.wormzjl.icheme.world.level.block.ExchangerPipeConnection;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock;
import com.wormzjl.icheme.world.level.block.LinePlacement;
import com.wormzjl.icheme.world.level.block.LineTarget;
import com.wormzjl.icheme.world.level.block.PipeRackBlock;
import com.wormzjl.icheme.world.level.block.Positions;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.PipeRackBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Server-owned hydraulic authority. Chunk events bind placed devices; engine buckets publish process presentation. */
public final class FluidWorldAuthority implements AutoCloseable {
    private static final Map<MinecraftServer,FluidWorldAuthority> SERVERS=new IdentityHashMap<>();
    private record LoadedChunk(ResourceKey<Level> dimension,long chunk) {}
    /** Server-thread chunk notifications that arrived before ServerStarting installed the authority. */
    private static final Map<MinecraftServer,Set<LoadedChunk>> EARLY_CHUNKS=new IdentityHashMap<>();
    /** A registered device before and after a queued topology edit, null for none. */
    public record DeviceChange(PhysicalFluidTopology.Position position,PhysicalFluidTopology.Device before,PhysicalFluidTopology.Device after) {}
    /** Told of each queued topology edit (batch 2026-10-26-multi-machine-framework: assembly reports revert on it). */
    @FunctionalInterface public interface EditListener{void edited(MinecraftServer server,List<DeviceChange> changes);}
    private static final List<EditListener> LISTENERS=new java.util.concurrent.CopyOnWriteArrayList<>();
    public static void listen(EditListener listener){LISTENERS.add(Objects.requireNonNull(listener));}
    final MinecraftServer server;
    final MaterialCatalog catalog;
    final FluidThermodynamics model;
    private final FluidPropertyReloadGuard propertyReload;
    private String propertyHold;
    final IChemE.FluidOptions options;
    private final List<FluidPresetCatalog.Preset> presetCache;
    final List<String> componentNames;
    /** The menus' static part, constant for the server (its catalog and model are captured at start): the component names
     * and the boxed molecular weights, built once (code base review R4). */
    private final Map<String,MaterialName> materialNames;
    private final List<Double> molecularWeights;
    private final FluidSavedData data;
    final WorldTopologyLedger topology;
    final MinecraftFluidRuntime runtime;
    /** Island ownership, compiler diagnostics and chunk membership of the registered devices, and the event path. */
    final PhysicalRegistry registry;
    /** The running columns (batch 2026-10-28-column-operation): their ports' plans and bookings, and their cycles. */
    private final ColumnOperation columns;
    private final ColumnOperatorQueue columnActions = new ColumnOperatorQueue();
    private final Map<PhysicalFluidTopology.Position, Long> structureInstances = new HashMap<>();
    private record OperatorCompletion(Set<UUID> events, Runnable reply) {}
    private final List<OperatorCompletion> operatorCompletions = new ArrayList<>();
    private final ArrayDeque<Runnable> operatorReplies = new ArrayDeque<>();
    /** The shaft trains (batch 2026-11-03-rotating-machinery W3): their parts' queued events, speeds and the islands' slice inputs. */
    final ShaftTrains shafts;
    /** The powered units' electric stores (W5). */
    final ElectricStores electric;
    final FiredHeaters burners;
    final Flares flares;
    /** The chimneys (batch 2026-11-10-chimney). */
    final Chimneys chimneys;
    /** The batch stills (batch 2026-11-09-batch-distiller, W3 to W5). */
    private long nextWaterCheck;
    final Stills stills;
    private final StillFuelInventory stillFuel = new StillFuelInventory(this);
    private final ReactorCatalyst reactorCatalyst = new ReactorCatalyst(() -> ((FluidWorldAuthority) this).topology, id -> ((FluidWorldAuthority) this).reactors == null ? ((FluidWorldAuthority) this).topology.reactor(id) : ((FluidWorldAuthority) this).reactors.unit(id), id -> ((FluidWorldAuthority) this).reactors == null ? null : ((FluidWorldAuthority) this).reactors.operation().shown(id), this::reactorCatalystChanged);
    /** The adsorber sets' adsorbent (batch 2026-12-25-pressure-swing-adsorption, W1). */
    private final AdsorberCharge adsorberCharge = new AdsorberCharge(() -> ((FluidWorldAuthority) this).topology, id -> ((FluidWorldAuthority) this).purifiers == null ? ((FluidWorldAuthority) this).topology.purifier(id) : ((FluidWorldAuthority) this).purifiers.unit(id), id -> ((FluidWorldAuthority) this).purifiers == null ? null : ((FluidWorldAuthority) this).purifiers.operation().shown(id), this::adsorberSize, this::adsorberChargeChanged);
    private final SavedChunkData chunkData = new SavedChunkData();
    private final SavedEquipment savedEquipment = new SavedEquipment();
    SavedEquipment savedEquipment(){return savedEquipment;}
    /** The steam ejectors' motive slice inputs (batch 2026-11-10-steam-ejector-flow). */
    private final Ejectors ejectors;
    /** The fluid converters (batch 2026-11-12-fluid-conversion, W2): their ports share the port hooks with the columns. */
    final Converters converters;
    /** The cut desalters' accounts and port plans (batch 2026-11-24-test-world-desalter, the island cut). */
    final DesalterCut desalters;
    /** The boiler units' accounts, port plans and cycles (steam generation batch, WP3). */
    final BoilerCut boilers;
    final ReactorCut reactors;
    final PurifierCut purifiers;
    final StorageCut storages;
    /** The boilers' heat sources (steam generation batch, WP4): their stacks' read for the flue display and the noise watch. */
    final BoilerHeaters boilerHeaters;
    /** The cooling towers' makeup and blowdown units (steam generation batch, WP7). */
    final TowerCut towers;
    /** The check valves, each a cut between two networks (batch 2026-12-25-amine-absorption). */
    final CheckCut checks;
    /** The pumps' health (W10b). */
    final MachineHealth health;
    /** The walls of constructed equipment (batch 2026-11-16-fouling-corrosion, WP2). */
    final Integrity integrity;
    /** The reactions at their sites (batch 2026-11-16-solute-reaction-system, WP4r): each island's plan for its tag pass. */
    final Reactions reactions;
    /** The pollution releases (batch 2026-11-15-pollution-system, WP4); null when their hazard standard could not be built. */
    private Releases releases;
    /** The stock readings' axis on the world list (batch 2026-11-16-solute-reaction-system, WP9 P1): a vessel's view reads its contents with it; null when it could not be built. */
    final com.wormzjl.icheme.science.solute.StockContents.Axis contentsAxis;
    /** How long an undeliverable recovery (offline player, full inventory, unloaded chunk) waits for its next attempt. */
    private static final int RECOVERY_RETRY_TICKS=20;
    final Set<Long> unboundBindings=new HashSet<>();
    /** The chunk binding: what a chunk load binds and queues, and the chunks each recorded structure spans (code base review R8). */
    private final ChunkBinding chunks=new ChunkBinding(this);
    /** The nozzles of the recorded structures that are no fluid device, which a pipe's drawn faces meet (NOZZLE_JOIN_REVIEW.md). */
    final StructureNozzles nozzles=new StructureNozzles();
    /** Engine-owned presentation: loaded devices and open menus, updated on their island's bucket only. */
    final FluidPresentation<com.wormzjl.icheme.world.inventory.FluidDeviceMenu> presentation;
    /** Complete immutable snapshots from the last bucket; bounded by loaded/open devices, never player replies. */
    private record PublishedMenu(com.wormzjl.icheme.network.FluidNetwork.MenuData data,long controlTopology) {}
    private final Map<Long,PublishedMenu> publishedMenuData=new HashMap<>();
    /** The islands as the presentation reads last showed them on the world list; an island that publishes, replays or leaves is let go. */
    private final IslandSets.Presented shownIslands=new IslandSets.Presented();
    /** The requested world-space displays, their watchers and what each last published (code base review R8, R9). */
    private final Displays displays=new Displays(this);
    /** What a placed, changed or removed device does to the ledger (code base review R8). */
    private final Placement placement=new Placement(this);
    /** The views and status lines the presentation host reads (code base review R8). */
    private final ViewBuilder views=new ViewBuilder(this);
    /** The far silhouettes' subscriptions (W10): registry facts of the placed structures, read as stored. */
    private final Silhouettes silhouettes=new Silhouettes(this::structuresOf);
    /** The plant's noise levels by chunk, as last published, and the players that ask for them (PROCESS_SOUNDS_REVIEW.md, S2 A). */
    private final Noise.Store noise=new Noise.Store();
    final com.wormzjl.icheme.runtime.instrument.InstrumentService instruments;
    private final com.wormzjl.icheme.runtime.control.ControlFacts controlFacts;
    private com.wormzjl.icheme.runtime.control.ControlService controls;
    /** The control service, built at its first use; its scans at the decision points are wired here (control system, brief 4). */
    public com.wormzjl.icheme.runtime.control.ControlService controls(){owned();if(controls==null){controls=new com.wormzjl.icheme.runtime.control.ControlService(this,controlFacts);
        controls.owners(registry::owner);runtime.coordinator().controlDecisions(controls::decide);}return controls;}
    public com.wormzjl.icheme.runtime.instrument.InstrumentService instruments(){owned();return instruments;}
    boolean closed;
    private long lastDebugChat=Long.MIN_VALUE;
    /** This session's hold lines, the newest {@link HoldReport#HISTORY}, for a hold report; never saved. */
    private final ArrayDeque<String> holdLines=new ArrayDeque<>();
    /** The rate limit of the unsolvable-hold notice in chat (batch 2026-12-01-hold-report); never saved. */
    private final HoldReport.Notice holdNotice=new HoldReport.Notice();
    private MaterialCatalog observedSolidData;
    private String solidPropertyHold;
    private java.util.function.BiConsumer<List<IslandCoordinator.Snapshot>,Map<Long,IslandCoordinator.Metrics>> observer;

    private FluidWorldAuthority(MinecraftServer server) {
        this.server=server;owned();catalog=MaterialRuntime.active();
        options=IChemE.fluidOptions();
        // Both stores open before anything starts: one this build cannot read refuses the world with its files as they are.
        var accessories=com.wormzjl.icheme.runtime.instrument.InstrumentService.Store.open(server);
        controlFacts=com.wormzjl.icheme.runtime.control.ControlFacts.open(server);
        com.wormzjl.icheme.world.level.block.LinePieces.watch(server,controlFacts);
        controlFacts.requireSensorIds(accessories.allSensors());
        // The world model (the network package's whole list) first: every island's model is a view of it (V2).
        model=FluidThermodynamics.forNetwork(catalog,com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog.networkPackage(catalog),options.maximumVelocity(),options.traceCutoffMoleFraction(),options.solids(),options.time());
        data=FluidSavedData.open(server,this::model,catalog);
        propertyReload=new FluidPropertyReloadGuard(catalog,com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog.networkPackage(catalog),model);
        presetCache=FluidPresetCatalog.resolve(catalog);componentNames=model.components();
        {var names=new LinkedHashMap<String,MaterialName>();for(String id:componentNames)names.put(id,catalog.name(id));materialNames=Map.copyOf(names);}
        molecularWeights=Arrays.stream(model.molecularWeights()).boxed().toList();
        var savedTopology=data.world().orElseGet(()->WorldTopologyLedger.Snapshot.empty(catalog));savedTopology.basis().requireCurrent(catalog);
        FluidPropertyReloadGuard.validateSolids(catalog.solids(),data.checkpoint(),savedTopology);observedSolidData=catalog;
        topology=new WorldTopologyLedger(savedTopology);
        topology.builds().structures().forEach((origin,structure)->{
            chunks.indexStructure(origin,structure,true);nozzles.index(origin,structure,true);rememberTrim(origin,null,structure);
        });
        presentation=new FluidPresentation<>(new PresentationHost(),topology.onlineTick());
        var settings=new IslandCoordinator.Settings(options.wallBudgetNanos(),options.wallBudgetNanos()*3/4,64,options.adaptiveCadence(),options.initialCadenceTicks(),options.certificates()).withTime(options.time()).withJobLimit(options.jobLimitNanos()).withJobWorkLimit(options.jobWorkLimit());
        // Island clocks read the world's online tick: one epoch increment per tick advances every island.
        runtime=new MinecraftFluidRuntime(server,this::published,settings,topology::onlineTick);
        runtime.coordinator().onReplayed(this::replayed);
        runtime.coordinator().onPhaseHold(this::phaseHeld);runtime.coordinator().onCutOff(this::cutOff);runtime.coordinator().nodeNames(this::deviceLabel);
        registry=new PhysicalRegistry(topology,model,new InlineFilter(options.solids().filterCapacity(),options.solids().filterResistance(),com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY,0),new RegistryHost());
        for(var entry:data.checkpoint().islands())runtime.register(dimension(entry.dimension()),entry.snapshot(),model(entry.key()));
        // Each exchanger's heat in transit is a fact of its sides (plan section 5.2).
        savedTopology.heatTransits().forEach(runtime.coordinator()::transit);
        logLoad();
        registry.flowmeters(accessories.allSensors().stream().filter(s->s.kind()==com.wormzjl.icheme.runtime.instrument.Sensor.Kind.FLOW).map(s->s.key().host()).toList());
        registry.load();data.bindCapture(this::capture);
        columns=new ColumnOperation(topology,registry,runtime.coordinator(),model);runtime.coordinator().ports(columns);
        columns.solves(new ColumnOperation.Solves() {
            @Override public com.wormzjl.icheme.science.column.v3.V3ColumnInput design(ColumnUnit unit){return columnDesign(unit.master());}
            @Override public String undesigned(ColumnUnit unit){return com.wormzjl.icheme.science.plant.column.ColumnPoint.of(SavedEquipment.at(FluidWorldAuthority.this,unit.master())).refusal();}
            @Override public com.wormzjl.icheme.science.equipment.ColumnComponents.Condenser condenser(ColumnUnit unit){return columnCondenser(unit.master());}
            /** The job runs on its feed island's model (V4), taken here on the engine thread; a feed port in no island yet is asked again at the next decision points (R-ST4). */
            @Override public boolean submit(long unit,com.wormzjl.icheme.science.plant.column.ColumnSolve.Job job,java.util.function.Consumer<com.wormzjl.icheme.science.plant.column.ColumnSolve.Outcome> done) {
                var u=topology.column(unit);Long island=columns.feedIsland(u);
                if(island==null)return false;
                var dimension=net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,net.minecraft.resources.ResourceLocation.parse(u.master().dimension()));
                var request=new com.wormzjl.icheme.runtime.ProcessSolveServices.ColumnUnitRequest(com.wormzjl.icheme.runtime.ProcessSolveServices.nextRequestId(),new com.wormzjl.icheme.runtime.ProcessSolveServices.ColumnUnitTarget(dimension,unit),0,done);
                return com.wormzjl.icheme.runtime.ProcessSolveServices.submitColumnUnit(server,request,new com.wormzjl.icheme.runtime.ProcessSolveJobs.ColumnUnitCommand(job,runtime.coordinator().model(island),IChemE.columnV3LiquidSupplyScreenRatio())).accepted();
            }
        });
        instruments=new com.wormzjl.icheme.runtime.instrument.InstrumentService(server,this,accessories);
        runtime.coordinator().controls(g->controls().apply(g));
        instruments.reconcileLegacyValves();
        shafts=new ShaftTrains(topology,registry::owner,runtime.coordinator());runtime.coordinator().shafts(shafts);shafts.host(new ShaftHost());
        electric=new ElectricStores(topology,registry::owner,runtime.coordinator(),()->new ElectricStores.Settings(IChemE.joulesPerFE(),IChemE.machinesNeedPower()));shafts.electric(electric);electric.designs(this::moverInForce);
        electric.supply(id->com.wormzjl.icheme.runtime.power.PowerNetwork.of(server).supplied(shafts.unit(id)));
        // A running column's members draw from their own stores and trains (W5 of batch 2026-11-10-column-failure-modes).
        columns.power(new ColumnPower(topology,electric,shafts));
        // The Create coupling (W6b): its stress rate; a world opened without Create lost its couplings' blocks, so their parts leave.
        shafts.stressPerFE(IChemE::stressPerFE);if(!net.neoforged.fml.ModList.get().isLoaded("create"))shafts.forget(com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.CREATE_COUPLING);
        // The fired heaters' burners (batch 2026-11-09-furnace-fuel-power): the network's heating values in its conserved order.
        burners=new FiredHeaters(topology,runtime.coordinator(),electric,heatingValues(catalog,model),model.molecularWeights(),formulas(catalog,model),model.components());shafts.burners(burners);burners.islands(id->registry.islands(id));electric.moved(burners::powerMoved);
        flares=new Flares(topology,model.components(),heatingValues(catalog,model),model.molecularWeights(),formulas(catalog,model));shafts.flares(flares);
        chimneys=new Chimneys(topology,model.molecularWeights());shafts.chimneys(chimneys);
        contentsAxis=contentsAxis(catalog,model);
        // The pollution releases (batch 2026-11-15-pollution-system, WP4): the hazard standard in the network's conserved order;
        // each island's transfers on its own list are mapped onto it by name. A standard that cannot be built leaves them off.
        try {
            var hazards=hazardColumns(catalog,model);var atoms=formulas(catalog,model);
            releases=new Releases(topology,model.components(),new com.wormzjl.icheme.science.pollution.HazardStandard(hazards[0],hazards[1],hazards[2],hazards[3],hazards[4],hazards[5]),
                    atoms,Releases.so2Reference(hazards[1],atoms),flares,id->runtime.coordinator().model(id).components(),id->runtime.coordinator().model(id).tagModel(),runtime.coordinator()::time,new Releases.Sink(){
                        @Override public void release(PhysicalFluidTopology.Position at,com.wormzjl.icheme.science.pollution.Channel channel,double amount){releasePollution(at,channel,amount);}
                        @Override public void deposit(PhysicalFluidTopology.Position at,double[] amounts,List<com.wormzjl.icheme.science.pollution.GroundField.Compound> compounds){depositPollution(at,amounts,compounds);}});
            shafts.releases(releases);
        } catch(RuntimeException failure) {
            IChemE.LOGGER.error("pollution status=RELEASES_OFF detail={}",String.valueOf(failure));
        }
        // The prime movers (batch 2026-11-10-prime-movers): their fuel's heat; a gas turbine's coil at its structure's FEEDWATER cell.
        var primeMovers = new PrimeMovers(heatingValues(catalog,model),model.molecularWeights());
        primeMovers.localHeating(local -> heatingValues(this.catalog, local));
        shafts.primeMovers(primeMovers, this::exhaustRoute);
        // The batch stills (batch 2026-11-09-batch-distiller): their pots, heads and outlets share the port hooks with the columns.
        stills=new Stills(topology,registry::owner,runtime.coordinator(),runtime.coordinator()::model,electric,model.components(),model.tagModel(),model.molecularWeights(),heatingValues(catalog,model));
        ejectors=new Ejectors(runtime.coordinator()::model);
        converters=new Converters(topology,runtime.coordinator()::model,model.time(),topology::onlineTick,
                id->{var island=registry.owner(id);if(island!=null)runtime.coordinator().portsMoved(island);},com.wormzjl.icheme.science.fluid.conversion.ConversionRuntime::active);
        // A tag rule names the fluid registry's tags (W3), read without the hash.
        converters.tags(FluidWorldAuthority::fluidTags);
        // The cut desalters (batch 2026-11-24-test-world-desalter, the island cut): their port nodes share the port hooks.
        desalters=new DesalterCut(topology,runtime.coordinator(),registry::portOwner,model);
        // The desalter units' tables on the workers (batch 2026-11-26-desalter-unit): the server thread runs no flash.
        desalters.operation().solves((unit,unitModel,job,done)->{
            var at=registrations().get(unit);if(at==null)return false;
            var dimension=net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,net.minecraft.resources.ResourceLocation.parse(at.device().position().dimension()));
            var request=new com.wormzjl.icheme.runtime.ProcessSolveServices.DesalterRequest(com.wormzjl.icheme.runtime.ProcessSolveServices.nextRequestId(),new com.wormzjl.icheme.runtime.ProcessSolveServices.DesalterTarget(dimension,unit),0,done);
            return com.wormzjl.icheme.runtime.ProcessSolveServices.submitDesalter(server,request,new com.wormzjl.icheme.runtime.ProcessSolveJobs.DesalterCommand(job,unitModel)).accepted();
        });
        desalters.operation().electric(electric);
        // The boiler units (steam generation batch, WP3): their port nodes share the port hooks; their steam table on a worker.
        boilers=new BoilerCut(topology,runtime.coordinator(),registry::portOwner,model);
        boilers.operation().tables(boilers.operation().worker());
        // A kettle on a column's pumparound (WP6): its drum takes what the pumparound owes it, and each waits for the other's cycle.
        var kettleHeat=new PumparoundKettleHeat(columns,boilers.operation());
        boilers.operation().columns(kettleHeat,kettleHeat::serves);
        columns.kettles(new ColumnOperation.Kettles() {
            public boolean boiler(long device){return topology.boiler(device)!=null;}
            public long nextCycle(long boiler){return boilers.operation().nextCycle(boiler);}
        });
        // The trickle-bed reactor units: their port nodes share the port hooks.
        reactors=new ReactorCut(topology,runtime.coordinator(),registry::portOwner,model);
        // The catalyst's wear: its year from the config; a load or an unload asks the next cycle's table (no cycle runs from the item handler).
        reactors.operation().catalystYear(IChemE::catalystYearHours);
        reactorCatalyst.changed(reactors.operation()::dropTables);
        // The catalyst a rebuilt reactor has no room for: items at the vessel's node, as a removed reactor's, once its chunk is loaded.
        reactors.operation().catalystDrop((unit,zones)->{
            var at=registrations().get(unit);if(at==null)return false;var position=at.device().position();
            var level=server.getLevel(dimension(position.dimension()));var pos=new net.minecraft.core.BlockPos(position.x(),position.y(),position.z());
            if(level==null||!level.hasChunkAt(pos))return false;
            for(var zone:zones)for(var stack:ReactorCatalyst.stacks(zone))net.minecraft.world.Containers.dropItemStack(level,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5,stack);
            return true;
        });
        // Their tables on the workers: the server thread runs no flash.
        reactors.operation().solves((unit,unitModel,inputs,done)->{
            var at=registrations().get(unit);if(at==null)return false;
            var dimension=net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,net.minecraft.resources.ResourceLocation.parse(at.device().position().dimension()));
            var request=new com.wormzjl.icheme.runtime.ProcessSolveServices.ReactorRequest(com.wormzjl.icheme.runtime.ProcessSolveServices.nextRequestId(),new com.wormzjl.icheme.runtime.ProcessSolveServices.ReactorTarget(dimension,unit),0,done);
            return com.wormzjl.icheme.runtime.ProcessSolveServices.submitReactor(server,request,new com.wormzjl.icheme.runtime.ProcessSolveJobs.ReactorCommand(inputs,unitModel)).accepted();
        });
        // The adsorber sets: their port nodes share the port hooks; their bed cycles on the workers, so the server thread solves none.
        purifiers=new PurifierCut(topology,runtime.coordinator(),registry::portOwner,model);
        purifiers.operation().sizes(this::adsorberSize);
        purifiers.operation().solves((unit,unitModel,job,done)->{
            var at=registrations().get(unit);if(at==null)return false;
            var request=new com.wormzjl.icheme.runtime.ProcessSolveServices.PurifierRequest(com.wormzjl.icheme.runtime.ProcessSolveServices.nextRequestId(),new com.wormzjl.icheme.runtime.ProcessSolveServices.PurifierTarget(dimension(at.device().position().dimension()),unit),0,done);
            return com.wormzjl.icheme.runtime.ProcessSolveServices.submitPurifier(server,request,new com.wormzjl.icheme.runtime.ProcessSolveJobs.PurifierCommand(job,unitModel)).accepted();
        });
        // The storage tanks: their port nodes share the port hooks; their tables on the workers.
        storages=new StorageCut(topology,runtime.coordinator(),registry::portOwner,model);
        storages.operation().solves((unit,unitModel,job,done)->{
            var at=registrations().get(unit);if(at==null)return false;
            var request=new com.wormzjl.icheme.runtime.ProcessSolveServices.StorageRequest(com.wormzjl.icheme.runtime.ProcessSolveServices.nextRequestId(),new com.wormzjl.icheme.runtime.ProcessSolveServices.StorageTarget(dimension(at.device().position().dimension()),unit),0,done);
            return com.wormzjl.icheme.runtime.ProcessSolveServices.submitStorage(server,request,new com.wormzjl.icheme.runtime.ProcessSolveJobs.StorageCommand(job,unitModel)).accepted();
        });
        // What a tank's cycle lets out of the world reaches the air and the ground as an open vessel's vent and spill do.
        storages.operation().losses((tank,spill,out,kilograms)->{if(releases!=null)releases.tank(tank,spill,out.moles(),out.solids().massKg(),model.tagModel(),out.tags());});
        towers=new TowerCut(topology,runtime.coordinator(),registry::owner,model);
        checks=new CheckCut(topology,runtime.coordinator(),registry::portOwner,model);
        stills.refresh();runtime.coordinator().ports(IslandCoordinator.Ports.both(columns,IslandCoordinator.Ports.both(stills,IslandCoordinator.Ports.both(ejectors,IslandCoordinator.Ports.both(converters,IslandCoordinator.Ports.both(desalters,IslandCoordinator.Ports.both(boilers,IslandCoordinator.Ports.both(reactors,IslandCoordinator.Ports.both(purifiers,IslandCoordinator.Ports.both(storages,IslandCoordinator.Ports.both(towers,IslandCoordinator.Ports.both(checks,new Separators(runtime.coordinator())))))))))))));
        stills.solves((pot,island,job,done)->{
            var at=registrations().get(pot);if(at==null)return false;
            var dimension=net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,net.minecraft.resources.ResourceLocation.parse(at.device().position().dimension()));
            var request=new com.wormzjl.icheme.runtime.ProcessSolveServices.StillRequest(com.wormzjl.icheme.runtime.ProcessSolveServices.nextRequestId(),new com.wormzjl.icheme.runtime.ProcessSolveServices.StillTarget(dimension,pot),0,done);
            return com.wormzjl.icheme.runtime.ProcessSolveServices.submitStill(server,request,new com.wormzjl.icheme.runtime.ProcessSolveJobs.StillCommand(job,runtime.coordinator().model(island))).accepted();
        });
        stillFuel.restore();
        stills.fuel(new Stills.Fuel(){
            public double take(long pot){return stillFuel.burn(pot);}
            public boolean blocked(long pot){return stillFuel.blocked(pot);}
        });
        // A solid fire's fly ash rises at its stack's or flue's top (batch 2026-12-09-boiler-revision D7); without releases it leaves the books alone.
        stillFuel.fly((unit,kg)->{var top=releases==null?null:fireTop(unit);if(top!=null)releases.ash(top,kg);});
        // The shell boilers' heaters (steam generation batch, WP4): the solid grate's items from the boiler's slot, the burner's
        // burnt fuel to the releases (its SO2, premise F23), the elements on the electric stores.
        boilerHeaters=new BoilerHeaters(boilers,topology,electric,model,heatingValues(catalog,model));
        boilerHeaters.items(stillFuel::burn,stillFuel::blocked);
        boilerHeaters.releases(releases,formulas(catalog,model),model.tagModel());
        boilers.operation().heat(boilerHeaters);
        // The data network's firing and reflux setpoints (owner decision O1): the control service's last cadence.
        stills.plans(new Stills.Plans(){
            public double firing(long pot){return controls==null?Double.NaN:controls.stillFiring(pot);}
            public double reflux(long pot){return controls==null?Double.NaN:controls.stillReflux(pot);}
        });
        // A control loop's planned column feed (W6.3): the control service's last cadence; the cycle takes it below the set rate.
        columns.feedPlans(unit->controls==null?Double.NaN:controls.columnFeed(unit));
        // A control loop's planned column set points (brief 17): the control service's last cadence, read at the cycle.
        columns.setPlans((unit,saved)->controls==null?null:controls.columnSetpoints(unit,saved));
        // A converter's and a desalter's planned set points (brief 17): the control service's last cadence, read at their steps.
        converters.controlPlans(new Converters.Plans(){
            public double run(long id){return plan(id,com.wormzjl.icheme.runtime.control.ControlOutput.Kind.CONVERTER_RUN);}
            public double rate(long id){var r=registrations().get(id);return r==null?Double.NaN:Converters.plannedRate(plan(id,com.wormzjl.icheme.runtime.control.ControlOutput.Kind.CONVERTER_RATE),com.wormzjl.icheme.science.equipment.EquipmentShape.converterRate(r.spec().volume()));}
        });
        desalters.controlPlans(new DesalterCut.Plans(){
            public double pressure(long id){return plan(id,com.wormzjl.icheme.runtime.control.ControlOutput.Kind.DESALTER_PRESSURE);}
            public double interfaceHeight(long id){return plan(id,com.wormzjl.icheme.runtime.control.ControlOutput.Kind.DESALTER_INTERFACE);}
            public double feed(long id){return plan(id,com.wormzjl.icheme.runtime.control.ControlOutput.Kind.DESALTER_FEED);}
            public double ratio(long id){return plan(id,com.wormzjl.icheme.runtime.control.ControlOutput.Kind.DESALTER_RATIO);}
        });
        // A boiler's planned drum set and blowdown target (steam generation batch, WP8): read at its cycle.
        // A cooling tower's planned blowdown target (WP8 after WP7): read at its cycle.
        towers.controlPlans(id->unitPlan(id,com.wormzjl.icheme.runtime.control.ControlOutput.Kind.TOWER_TDS));
        // A reactor's planned quench sets: the handle's index is the distributor's place from the top, from 1.
        reactors.controlPlans((id,k)->controls==null?Double.NaN:controls.unitPlan(id,com.wormzjl.icheme.runtime.control.ControlOutput.Kind.REACTOR_QUENCH,k+1));
        // An adsorber set's planned step, purge and run: read when a bed cycle's program is built.
        purifiers.controlPlans(new PurifierCut.Plans(){
            public double stepTime(long id){return unitPlan(id,com.wormzjl.icheme.runtime.control.ControlOutput.Kind.ADSORBER_STEP_TIME);}
            public double stepFeed(long id){return unitPlan(id,com.wormzjl.icheme.runtime.control.ControlOutput.Kind.ADSORBER_STEP_FEED);}
            public double purge(long id){return unitPlan(id,com.wormzjl.icheme.runtime.control.ControlOutput.Kind.ADSORBER_PURGE);}
            public double run(long id){return unitPlan(id,com.wormzjl.icheme.runtime.control.ControlOutput.Kind.ADSORBER_RUN);}
        });
        boilers.controlPlans(new BoilerCut.Plans(){
            public double pressure(long id){return unitPlan(id,com.wormzjl.icheme.runtime.control.ControlOutput.Kind.BOILER_PRESSURE);}
            public double tds(long id){return unitPlan(id,com.wormzjl.icheme.runtime.control.ControlOutput.Kind.BOILER_TDS);}
        });
        health=new MachineHealth(topology,registry::owner,runtime.coordinator(),id->MachineHealth.tracked(topology.active().get(id))
                || MachineHealth.turbineFuel(topology.active().get(id)) && shafts.primeMovers().gasTurbineFuel(id),this::moverInForce,IChemE::wearSettings,IChemE::integritySettings);shafts.health(health);
        // The walls of constructed equipment (batch 2026-11-16-fouling-corrosion, WP2): booked at the health's cadence.
        integrity=new Integrity(topology,registry::owner,runtime.coordinator(),health,IChemE::integritySettings,new IntegrityHost(corrosionStandards(catalog,model)));shafts.integrity(integrity);
        desalters.operation().integrity(integrity);
        boilers.operation().integrity(integrity);
        reactors.operation().integrity(integrity);
        // The reactions at their sites (WP4r): their coefficients at the walls' cadence, each island's plan read at its dispatch.
        reactions=new Reactions(topology,registry::owner,runtime.coordinator(),catalog.reactions(),IChemE::integritySettings);integrity.deposits(reactions::depositRate);integrity.booksCoke(reactions::booksCoke);integrity.salts(catalog.reactions());reactions.saltLoads(integrity::saltLoad);shafts.reactions(reactions);runtime.coordinator().tagPlans(reactions::plan);
        // CK-2b: a coked side burns by the combustion mechanism; its island's job computes the term.
        reactions.combustion(catalog);reactions.cokeLoads(integrity::cokeLoad);runtime.coordinator().decokes(reactions::decokes);
        // A running column's trays foul and its wall is lost with the solids it carries (WP8 of batch 2026-11-16-fouling-corrosion).
        columns.wear(IChemE::integritySettings,corrosionStandards(catalog,model));
        // Block entities whose chunks loaded before this authority existed never reported themselves: every device
        // in an already loaded chunk is marked once, and its bucket binds and presents it. Nothing is pushed here.
        registry.forEachChunk((name,chunk,devices)->{var level=server.getLevel(dimension(name));var at=new net.minecraft.world.level.ChunkPos(chunk);
            if(level!=null&&level.hasChunk(at.x,at.z))for(long id:devices)presentation.markDirty(id);});
        // Saved recoveries are first attempted on the first tick, as before, then on their retry deadline.
        if(topology.hasRecoveries())scheduleRecoveryRetry(1);
    }
    /** What the load restored: the checkpoint format, islands, certificates saved and restored (a restored island is
     * materialised and holds only its horizon; it solves nothing at the load), and every discarded certificate. */
    private void logLoad() {
        var loaded=runtime.coordinator().observe();
        long saved=data.checkpoint().islands().stream().filter(e->e.snapshot().certificate().flatMap(IslandCoordinator.Certified::saved).isPresent()).count();
        long restored=loaded.stream().filter(s->s.certificate().isPresent()).count();
        IChemE.LOGGER.info("fluid_world status=LOADED format={} route={} online_tick={} islands={} certificates_saved={} certificates_restored={} awake={}{}",
                FluidCheckpointCodec.VERSION,data.route(),topology.onlineTick(),loaded.size(),saved,restored,loaded.size()-restored,data.reason().isEmpty()?"":" reason="+data.reason());
        for(var s:loaded)if(s.status().startsWith("WAITING: saved "))IChemE.LOGGER.warn("fluid_island={} status=CERTIFICATE_DISCARDED detail={}",s.id(),s.status());
    }
    public static void start(MinecraftServer server) {
        if(SERVERS.containsKey(server))throw new IllegalStateException("Duplicate fluid world authority");
        var world=new FluidWorldAuthority(server);SERVERS.put(server,world);
        // A facts-only restore can drop the queued removal while retaining its intent and the pre-fence stock.
        for(var entry:world.topology.builds().ruptures().entrySet()) {
            var p=entry.getKey();
            world.chunks.indexRupture(p);
            var existing=world.at(p).orElse(null);
            if(existing!=null&&entry.getValue().contains(existing.device().id()))world.placement.remove(existing.device().id(),true);
        }
        var early=EARLY_CHUNKS.remove(server);
        if(early!=null)for(var loaded:early)world.loadedChunk(loaded.dimension(),loaded.chunk());
        world.chunks.holdWithoutLevel();
        world.controls().restoreSavedBindings();
        com.wormzjl.icheme.runtime.assembly.AssemblyService.restoreExchangerLines(server,world);
        world.operate();
    }
    /** Retain early chunk loads as well as normal ones; called only on this server's thread. */
    public static void loadedChunk(MinecraftServer server,ResourceKey<Level> dimension,long chunk) {
        var world=find(server).orElse(null);
        if(world==null)EARLY_CHUNKS.computeIfAbsent(server,k->new LinkedHashSet<>()).add(new LoadedChunk(dimension,chunk));
        else world.loadedChunk(dimension,chunk);
    }
    public static Optional<FluidWorldAuthority> find(MinecraftServer server){if(!server.isSameThread())throw new IllegalStateException("Fluid world lookup requires server thread");return Optional.ofNullable(SERVERS.get(server));}
    public static void tick(MinecraftServer server){find(server).ifPresent(FluidWorldAuthority::tick);}
    /** Also called before between-tick completion routing, so an old worker cannot win a reload race. */
    public static void refreshProperties(MinecraftServer server){find(server).ifPresent(FluidWorldAuthority::refreshProperties);}
    private void refreshProperties() {
        owned();if(closed)return;
        var current=MaterialRuntime.active();String next=propertyReload.inspect(current).orElse(null);
        if(current!=observedSolidData){observedSolidData=current;try{var saved=capture();FluidPropertyReloadGuard.validateSolids(current.solids(),saved.checkpoint(),saved.world());solidPropertyHold=null;}catch(IllegalArgumentException incompatible){solidPropertyHold="HELD: solid property data changed; save and reopen the world to read its solids on the new data";}}
        if(next==null)next=solidPropertyHold;
        if(Objects.equals(next,propertyHold))return;
        propertyHold=next;
        if(next!=null)runtime.coordinator().suspendForPropertyChange(next);
        else runtime.coordinator().resumeQualifiedProperties();
        presentation.markAllLoaded();
        data.setDirty();
    }
    public static void stop(MinecraftServer server){find(server).ifPresent(FluidWorldAuthority::close);}
    public static void forget(MinecraftServer server){EARLY_CHUNKS.remove(server);com.wormzjl.icheme.network.AssemblyNetwork.forget(server);com.wormzjl.icheme.network.MachineNetwork.forget(server);com.wormzjl.icheme.network.SubstationNetwork.forget(server);com.wormzjl.icheme.network.FeederNetwork.forget(server);var world=SERVERS.remove(server);if(world!=null)world.close();}
    void owned(){if(!server.isSameThread())throw new IllegalStateException("Fluid authority requires the logical server thread");}
    /** Every island of this world solves on a model built from the same captured options, so the
     * configured trace cutoff is one value for every worker and every retained solver: a retained
     * solver is replaced whenever its model identity changes, and the model is the cutoff's home. A saved island's key
     * names the network package it was saved on: it runs on the current network package whatever id the save names (the
     * load compares the data by compound ids and identity, batch 2026-11-04-refinery-compounds, W4), on the island's own
     * compound list (V3; {@link FluidThermodynamics#on} refuses a compound the package no longer has, and the load then
     * restates). */
    private FluidThermodynamics model(FluidCheckpointCodec.PackageKey saved) {
        return saved.on(model);
    }
    static ResourceKey<Level> dimension(String name){return ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(name));}
    /** The loaded level of dimension {@code name}, or null (batch 2026-11-15-fluid-interfaces, W9: where an alarm beacon stands). */
    public net.minecraft.server.level.ServerLevel serverLevel(String name){var id=ResourceLocation.tryParse(name);return id==null?null:server.getLevel(ResourceKey.create(Registries.DIMENSION,id));}
    public List<FluidPresetCatalog.Preset> presets(){owned();return presetCache;}
    public List<String> components(){owned();return componentNames;}
    /** The world's network property model; its {@code domain()} is where a state may be evaluated. */
    public FluidThermodynamics model(){owned();return model;}
    /** The server's time factor ({@code fluid.timeScale}), captured at server start: the world model's. */
    public com.wormzjl.icheme.science.fluid.SimulationTime time(){return model.time();}
    public Map<String,MaterialName> materialNames(){owned();return materialNames;}
    /** The world model's molecular weights, boxed for a menu's static part (code base review R4). */
    public List<Double> molecularWeights(){owned();return molecularWeights;}
    public long onlineTick(){owned();return topology.onlineTick();}
    /** Optional read-only diagnostics; all values are immutable and callbacks run on the server thread. */
    public void observe(java.util.function.BiConsumer<List<IslandCoordinator.Snapshot>,Map<Long,IslandCoordinator.Metrics>> observer){owned();this.observer=observer;}
    /** Every island as stored, without materialising certified ones: a diagnostic read that advances no island. The
     * events queued since the last application are applied first, so the islands they create are among them. */
    public List<IslandCoordinator.Snapshot> diagnosticSnapshots(){owned();flush();return runtime.coordinator().observe();}
    /** The model island {@code island} runs on, its own compound list (batch 2026-11-04-refinery-compounds, V2): the axis of
     * its {@link #diagnosticSnapshots} entry, which {@link IslandSets#amounts} maps onto the world list ({@link #model()}) by id. */
    public FluidThermodynamics diagnosticModel(long island){owned();return runtime.coordinator().model(island);}
    /** The counters of island {@code island}'s last job ({@link IslandCoordinator#tally}): read as its result is published, the job's own. */
    public String diagnosticTally(long island){owned();return runtime.coordinator().tally(island);}
    /** Materialises every certified island to now, as a save does; the observer receives the replayed accounting. */
    public void materialiseAll(){owned();flush();runtime.coordinator().snapshots();}
    /** The rest and steady-flow certificate policy captured at server start. */
    public CertificatePolicy certificates(){owned();return options.certificates();}
    /** Why an island's last closed interval did not certify it, or null; diagnostics only. */
    public String certificationRefusal(long island){owned();return runtime.coordinator().certificationRefusal(island);}
    /** What the certificate evidence measured at an island's last usable solved interval, or null; diagnostics only. */
    public IslandCoordinator.Evidence certificationEvidence(long island){owned();return runtime.coordinator().certificationEvidence(island);}
    public Map<Long,WorldTopologyLedger.Registration> registrations(){owned();return registry.registrations();}
    /** The registration at a position (every block-entity load and binding asks). */
    public Optional<WorldTopologyLedger.Registration> at(PhysicalFluidTopology.Position position){owned();return registry.at(position);}
    /** The boiler units (steam generation batch): their cycles' readings and the kettles' heat source are reads. */
    public BoilerCut boilers(){owned();return boilers;}
    /** The trickle-bed reactor units' line side and cycles. */
    public ReactorCut reactors(){owned();return reactors;}
    /** The gas purifier units' line side and cycles. */
    public PurifierCut purifiers(){owned();return purifiers;}
    /** The storage tanks' line side and cycles. */
    public StorageCut storages(){owned();return storages;}
    /** The cooling towers' makeup and blowdown units (WP7). */
    public TowerCut towers(){owned();return towers;}
    /** The check valves. */
    public CheckCut checks(){owned();return checks;}
    /** The island holding device {@code id}'s node, or null for none (a cut unit's vessel has none). */
    public Long islandOf(long id){owned();return registry.owner(id);}
    /** Whether what device {@code id} reads stands with a hold: its network's, or for a cut unit one of its ports' networks'. For display. */
    public boolean readingHeld(long id) {
        owned();Long island=registry.owner(id);
        if(island!=null)return runtime.coordinator().held(island);
        for(var cut:unitCuts())if(cut.operation().nextCycle(id)!=Long.MAX_VALUE)return cut.fedByHeld(id);
        return false;
    }
    private List<LoggedUnitCut<?,?,?>> unitCuts(){return List.of(boilers,reactors,purifiers,storages,desalters);}
    /** The tick of cut unit {@code id}'s last cycle, whose values its page and its channels read; the online tick for a device with no cycle. */
    public long cycleTick(long id) {
        owned();
        for(var cut:unitCuts()){long next=cut.operation().nextCycle(id);if(next!=Long.MAX_VALUE)return Math.max(0,next-UnitCut.CYCLE_TICKS);}
        return topology.onlineTick();
    }
    /** The island holding a cut unit's port node {@code node} (its line's), null for none: the GameTests' read (steam generation batch, WP4). */
    public Long portIslandOf(long node){owned();return registry.portOwner(node);}
    // The build facts (batch 2026-11-03-save-corruption, REGISTRY_FIRST_PLAN.md 3.3 and 3.5): what the registry holds to
    // place a build again. The blocks keep copies for drawing and take them from here when they bind.
    /** The paint the registry holds for line {@code id}, or null for a bare line. */
    public WorldTopologyLedger.LinePaint linePaint(long id){owned();return topology.paint(id);}
    /** Paints line {@code id}; a bare paint clears it. A line the registry no longer has, or is removing, keeps none. */
    public void paint(long id,int primary,int secondary) {
        owned();if(!topology.latest().containsKey(id))return;
        topology.paint(id,new WorldTopologyLedger.LinePaint(primary,secondary));data.setDirty();
    }
    /** The name the registry holds for one-block device {@code id} (N1), empty for none. */
    public String deviceName(long id){owned();return topology.name(id);}
    /** Names one-block device {@code id}; an empty name clears it. A device the registry no longer has, or is removing, keeps none. */
    public void name(long id,String name) {
        owned();if(!topology.latest().containsKey(id))return;
        topology.name(id,name);data.setDirty();
    }
    /** The frame of the rack cell lane {@code id} lies in, as the registry holds it, or null. */
    public WorldTopologyLedger.RackFrame rackFrame(long id){owned();return topology.rack(id);}
    /** Records the frame of the rack cell lane {@code id} lies in. A lane the registry no longer has, or is removing, keeps none. */
    public void rackFrame(long id,WorldTopologyLedger.RackFrame frame) {
        owned();var lane=topology.latest().get(id);if(lane==null||lane.device().position().lane()<=0||lane.device().port())return;
        topology.rack(id,frame);data.setDirty();
    }
    /** The registry's record of the structure whose origin is {@code origin}, or null. */
    public WorldTopologyLedger.Structure structure(PhysicalFluidTopology.Position origin){owned();return topology.structure(origin);}
    /** Server-session identity for delayed requests, independent of chunk loading and metadata edits. */
    public long structureInstance(PhysicalFluidTopology.Position origin) {
        owned();
        return structureInstances.getOrDefault(origin, 0L);
    }
    /** Records the structure whose origin is {@code origin}; null removes it. A load of a chunk of its box queues it for its re-alignment. */
    public void structure(PhysicalFluidTopology.Position origin,WorldTopologyLedger.Structure structure) {
        owned();savedEquipment.invalidate(origin);var old=topology.structure(origin);if(old!=null){chunks.indexStructure(origin,old,false);nozzles.index(origin,old,false);}
        if (structure == null && old != null) structureInstances.merge(origin, 1L, Math::addExact);
        topology.structure(origin,structure);if(structure!=null){chunks.indexStructure(origin,structure,true);nozzles.index(origin,structure,true);}data.setDirty();
        rememberTrim(origin,old,structure);
        var before = old == null ? null : old.shape();
        var after = structure == null ? null : structure.shape();
        if (!Objects.equals(before, after) && (hasRecoveryCoil(before) || hasRecoveryCoil(after))) shafts.exhaustRoutesChanged();
        // The far silhouettes follow the registry (W10): its subscribers see the change at the next presentation bucket.
        if(!Objects.equals(old,structure))silhouettes.changed(origin.dimension());
    }
    /** The registry's structures of {@code dimension}, as stored (W10): each origin once, its shape and paint. */
    private void structuresOf(String dimension,java.util.function.Consumer<Silhouettes.Placement> into) {
        var seen=new HashSet<PhysicalFluidTopology.Position>();
        for(var origins:chunks.structureChunks.getOrDefault(dimension,Map.of()).values())for(var origin:origins) {
            if(!seen.add(origin))continue;
            var s=topology.structure(origin);if(s!=null)into.accept(new Silhouettes.Placement(new BlockPos(origin.x(),origin.y(),origin.z()),s.shape(),s.paint()));
        }
    }
    /** The non-empty names of the registry's structures of {@code dimension} (a plant tag's taken names). */
    public java.util.Set<String> structureNames(String dimension) {
        owned();var out=new HashSet<String>();
        for(var origins:chunks.structureChunks.getOrDefault(dimension,Map.of()).values())for(var origin:origins) {
            var s=topology.structure(origin);if(s!=null&&!s.name().isEmpty())out.add(s.name());
        }
        return out;
    }
    /**
     * A client's far silhouette subscription (W10): within {@code radius} blocks ({@link Silhouettes#MAXIMUM_RADIUS} at most) of
     * where it stands ({@code on}), or none. A subscription is answered at once with the registry's records, as stored, at
     * most once per {@link Silhouettes#REQUEST_TICKS} per player; a request inside that window is answered when it ends.
     */
    public void watchSilhouettes(net.minecraft.server.level.ServerPlayer player,int radius,boolean on) {
        owned();if(closed)return;
        var batch=silhouettes.watch(player.getUUID(),stand(player),radius,on,topology.onlineTick());
        if(batch!=null)com.wormzjl.icheme.network.EquipmentNetwork.sendSilhouettes(player,batch);
    }
    private static Silhouettes.Stand stand(net.minecraft.server.level.ServerPlayer player) {
        return player.hasDisconnected()?null:new Silhouettes.Stand(player.serverLevel().dimension().location().toString(),player.getX(),player.getZ());
    }
    /** The presentation cadence's silhouette differences (W10): to each subscriber whose registry changed or who moved. */
    private void publishSilhouettes() {
        if(silhouettes.idle())return;
        silhouettes.publish(uuid->{var p=server.getPlayerList().getPlayer(uuid);return p==null?null:stand(p);},topology.onlineTick())
                .forEach((uuid,batch)->{var p=server.getPlayerList().getPlayer(uuid);if(p!=null)com.wormzjl.icheme.network.EquipmentNetwork.sendSilhouettes(p,batch);});
    }
    /**
     * A client's noise watch (batch 2026-11-10-custom-shader-system, PROCESS_SOUNDS_REVIEW.md section 2, S2 A): about once a
     * second it asks for the sources within {@link Noise#RANGE} blocks, and is answered at once with the
     * {@link Noise#MAXIMUM_SOURCES} loudest at where it stands, read from the levels last published (no solver run, no
     * process state created). An answer is at most once per {@link Noise#ANSWER_TICKS}; a player that stops asking for
     * {@link Noise#WATCH_TICKS} is no longer a watcher. Before the first publication it is answered with none.
     */
    public void watchNoise(net.minecraft.server.level.ServerPlayer player) {
        owned();if(closed||player.hasDisconnected()||!noise.ask(player.getUUID(),topology.onlineTick()))return;
        com.wormzjl.icheme.network.FluidNetwork.sendNoise(player,new com.wormzjl.icheme.network.FluidNetwork.NoiseSources(
                noise.near(player.serverLevel().dimension().location().toString(),player.getX(),player.getEyeY(),player.getZ())));
    }
    /**
     * The presentation cadence's noise levels (S2 A): only while someone asks. The islands with a device within
     * {@link Noise#RANGE} blocks of a watcher are read once each (as stored), and an island's levels are computed again only
     * when it committed a new interval since; the gearboxes near a watcher are read from their shaft trains, the
     * shell boilers and adsorber sets from their last cycles, here because each is a cut unit and no island's member. A knock
     * and a set's switch are one-shots: each stays one cadence.
     */
    private void publishNoise() {
        long now=topology.onlineTick();var watchers=noise.watchers(now);
        if(watchers.isEmpty()){if(!noise.empty())noise.clear();return;}
        var near=new TreeSet<Long>();var stands=new ArrayList<net.minecraft.server.level.ServerPlayer>();
        int reach=(int)Math.ceil(Noise.RANGE/16);
        for(var uuid:watchers) {
            var p=server.getPlayerList().getPlayer(uuid);if(p==null||p.hasDisconnected()){noise.forget(uuid);continue;}
            stands.add(p);String dimension=p.serverLevel().dimension().location().toString();int cx=p.getBlockX()>>4,cz=p.getBlockZ()>>4;
            for(int i=-reach;i<=reach;i++)for(int j=-reach;j<=reach;j++)for(long id:registry.chunk(dimension,net.minecraft.world.level.ChunkPos.asLong(cx+i,cz+j))){Long owner=registry.owner(id);if(owner!=null)near.add(owner);}
        }
        for(long island:near) {
            // An island's levels stand until it commits a new interval (a knock stands one cadence: Store.current).
            var snapshot=storedIsland(island);long tick=snapshot.clock().committedTick();
            if(noise.current(island,tick))continue;
            var members=registry.members(island);var first=members.isEmpty()?null:registrations().get(members.get(0));
            if(first!=null)noise.put(island,first.device().position().dimension(),tick,islandNoise(island,snapshot));
        }
        noise.retain(near);
        // The gearboxes near a watcher, from their trains' last step, by dimension.
        var gears=new HashMap<String,List<Noise.Source>>();
        for(var unit:shafts.units()) {
            if(unit.kind()!=com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.GEARBOX)continue;
            var p=unit.position();var pos=new BlockPos(p.x(),p.y(),p.z());
            boolean heard=false;for(var s:stands)heard|=s.serverLevel().dimension().location().toString().equals(p.dimension())&&s.position().distanceToSqr(pos.getCenter())<=Noise.RANGE*Noise.RANGE;
            var v=heard?shafts.view(unit.id()):null;if(v==null)continue;
            double share=unit.designSpeed()>0?v.speed()/unit.designSpeed():v.share();
            Noise.add(gears.computeIfAbsent(p.dimension(),d->new ArrayList<>()),pos,Noise.Kind.GEAR,Noise.gear(unit.ratedPower(),share),v.speed()/GEAR_LOOP_RPM);
        }
        // The fired shell boilers near a watcher, from their last cycle (batch 2026-12-11-minor-tasks, item 1): a boiler is a cut
        // unit, in no island's members, so it sounds here as a gearbox does.
        for(long id:topology.boilers().keySet()) {
            var r=registrations().get(id);if(r==null||r.spec().boiler()==null)continue;
            var p=r.device().position();var pos=cell(r);
            boolean heard=false;for(var s:stands)heard|=s.serverLevel().dimension().location().toString().equals(p.dimension())&&s.position().distanceToSqr(pos.getCenter())<=Noise.RANGE*Noise.RANGE;
            if(heard)boilerNoise(gears.computeIfAbsent(p.dimension(),d->new ArrayList<>()),pos,r.spec().boiler().heater(),r.spec().boiler().rating(),boilers.operation().reading(id));
        }
        // The storage tanks near a watcher that vent, from their last cycle: a free jet through their roof, as an open vessel's.
        for(long id:topology.storages().keySet()) {
            var r=registrations().get(id);var vent=storages.operation().vent(id);if(r==null||vent==null)continue;
            var p=r.device().position();var pos=cell(r).above((int)Math.ceil(r.spec().levelHeight()));
            boolean heard=false;for(var s:stands)heard|=s.serverLevel().dimension().location().toString().equals(p.dimension())&&s.position().distanceToSqr(pos.getCenter())<=Noise.RANGE*Noise.RANGE;
            if(heard)Noise.add(gears.computeIfAbsent(p.dimension(),d->new ArrayList<>()),pos,Noise.Kind.VENT,Noise.vent(vent[0],vent[1],r.spec().volume()/r.spec().levelHeight()),.8);
        }
        // The adsorber sets near a watcher (batch 2026-12-25-pressure-swing-adsorption), cut units too: a set whose bed cycle came to
        // another step since the last publication opened a bed to its tail gas header. Without feed the phase stands, and it is silent.
        var steps=new HashMap<Long,Integer>();
        for(var unit:topology.purifiers().values()) {
            var r=registrations().get(unit.id());var swing=unit.state()==null?null:unit.state().swing();if(r==null||swing==null)continue;
            var p=r.device().position();var pos=cell(r);
            boolean heard=false;for(var s:stands)heard|=s.serverLevel().dimension().location().toString().equals(p.dimension())&&s.position().distanceToSqr(pos.getCenter())<=Noise.RANGE*Noise.RANGE;
            if(heard)steps.put(unit.id(),Noise.step(swing.sequencer().phase(),swing.sequencer().program().beds()));
        }
        for(long id:noise.switches(steps)) {
            var r=registrations().get(id);var cycle=topology.purifier(id).state().swing().sequencer();var program=cycle.program();
            Noise.add(gears.computeIfAbsent(r.device().position().dimension(),d->new ArrayList<>()),cell(r),Noise.Kind.ADSORBER_SWITCH,Noise.blowdown(program.equalizations(),cycle.eq(),program.high(),program.low()),1);
        }
        noise.machines(gears);
    }
    /** The gearbox loop's shaft speed, rpm: 30 teeth at 1,500 rpm mesh at its 750 Hz (tools/process-sounds). */
    static final double GEAR_LOOP_RPM=1500;
    /**
     * A fired shell boiler's sources at {@code pos}, its heater {@code h} and its {@code rating}, W, by its last cycle {@code reading}
     * (batch 2026-12-11-minor-tasks, item 1),
     * as a fired heater's: a fuel burner's roar or a solid grate's fire by the heat released ({@link Noise#burner}), and the
     * forced-draught fan by the firing over the rating ({@link Noise#draftFan}); none for an electric boiler, a kettle, no
     * cycle yet or no firing.
     */
    static void boilerNoise(List<Noise.Source> into,BlockPos pos,FluidDeviceSpec.Heater h,double rating,BoilerOperation.Reading reading) {
        if(h!=FluidDeviceSpec.Heater.FUEL&&h!=FluidDeviceSpec.Heater.SOLID||reading==null||!(reading.firing()>0))return;
        double fired=h.drawn(reading.firing()),rated=h.drawn(rating);
        Noise.add(into,pos,h==FluidDeviceSpec.Heater.FUEL?Noise.Kind.BURNER:Noise.Kind.FIRE,Noise.burner(fired),1);
        if(rated>0)Noise.add(into,pos,Noise.Kind.FAN,Noise.draftFan(Math.clamp(fired/rated,0,1)),1);
    }
    /**
     * Island {@code island}'s noise sources from what it last accepted, {@code snapshot} as stored (a read; the review's
     * table 1): its valves passing flow, by their drop, by phase; its open vessels' vents; its air coolers' fans; its
     * towers' fans and falling water; its fired heaters' burners and draught fans; its kettles' boiling pools; and the knocks
     * of its liquid lines stopped since its last publication.
     */
    private List<Noise.Source> islandNoise(long island,IslandCoordinator.Snapshot snapshot) {
        var out=new ArrayList<Noise.Source>();var result=snapshot.lastResult().orElse(null);if(result==null)return out;
        var graph=snapshot.graph();var rows=new HashMap<Long,PassiveStepSolver.PipeObservation>();for(var o:result.observations())rows.put(o.pipe(),o);
        var speeds=new HashMap<Long,Double>();var densities=new HashMap<Long,Double>();
        for(var pipe:graph.pipes()) {
            var row=rows.get(pipe.id());if(row==null||!(row.density()>0))continue;
            boolean gas=row.density()<Noise.GAS_DENSITY;
            // A valve sounds only while it passes flow, its level by its drop alone; its loop by its stream's phase, a liquid's by
            // its cavitation (owner, 2026-11-10: plain, cavitating or flashing by σ, option A).
            if(pipe.control() instanceof FlowControl.PressureValve||pipe.control() instanceof FlowControl.ControlValve) {
                var r=registrations().get(graph.reservoirs().get(pipe.first()).id());
                if(r!=null&&row.flowing()&&row.massFlow()!=0&&Double.isFinite(row.valveDrop()))Noise.add(out,cell(r),gas?Noise.Kind.VALVE_GAS:switch(row.cavitation()){case CAVITATING->Noise.Kind.VALVE_CAVITATING;case FLASHING->Noise.Kind.VALVE_FLASHING;default->Noise.Kind.VALVE_LIQUID;},Noise.valve(row.valveDrop()),1);
            }
            // A steam ejector's motive jet, by the steam its nozzle passes (batch 2026-11-10-steam-ejector-flow), at its suction's cell.
            if(pipe.control() instanceof FlowControl.Ejector) {
                long id=Ejectors.physical(pipe.id());var r=registrations().get(id);var jet=rows.get(PhysicalFluidTopology.motiveIdentity(id));
                if(r!=null&&jet!=null&&jet.flowing())Noise.add(out,cell(r),Noise.Kind.EJECTOR,Noise.ejector(jet.massFlow(),jet.density(),jet.firstPressure(),jet.secondPressure()),1);
            }
            // A liquid line's speed, m/s, against which its stop at the next publication knocks.
            if(!gas&&!pipe.sections().isEmpty()) {
                var g=pipe.sections().get(0);double area=Math.max(1,g.channels())*Math.PI*g.diameter()*g.diameter()/4;
                if(area>0){speeds.put(pipe.id(),row.flowing()?row.massFlow()/(row.density()*area):0);densities.put(pipe.id(),row.density());}
            }
        }
        out.addAll(noise.knocks(island,speeds,densities,pipe->pipeCell(island,pipe)));
        // Open vessels' vents: the gas their VENT boundaries booked over the interval, a free jet through their roof.
        if(result.advancedSeconds()>0) {
            var weights=model.molecularWeights();var mass=new HashMap<Long,Double>();var moles=new HashMap<Long,Double>();
            for(var b:result.boundaries()) {
                if(b.kind()!=ConservativeTransport.BoundaryTransfer.Kind.VENT)continue;
                var n=b.moles();double m=0,mol=0;for(int c=0;c<Math.min(n.length,weights.length);c++){m+=Math.abs(n[c])*weights[c];mol+=Math.abs(n[c]);}
                mass.merge(b.nodeId(),m,Double::sum);moles.merge(b.nodeId(),mol,Double::sum);
            }
            for(var node:graph.reservoirs()) {
                Double m=mass.get(node.id());var r=m==null?null:registrations().get(node.id());var inventory=node.inventory();
                if(r==null||inventory==null||!(inventory.levelHeight()>0)||!(m>0))continue;
                double density=Noise.ventDensity(m/moles.get(node.id()),node.state().temperature());
                Noise.add(out,cell(r).above((int)Math.ceil(inventory.levelHeight())),Noise.Kind.VENT,Noise.vent(m/result.advancedSeconds(),density,inventory.volume()/inventory.levelHeight()),.8);
            }
        }
        // Chimneys' tips (batch 2026-11-10-chimney, plan 3.7): the gas they released, a free jet through their mouth.
        for(var node:graph.reservoirs()) {
            if(node.kind()!=PassiveNetwork.NodeKind.VOID)continue;
            var r=registrations().get(node.id());if(r==null||!r.device().chimney())continue;
            var c=chimneys.view(node.id());double d=r.device().geometry().diameter(),area=Math.PI*d*d/4;
            if(c==null||!(c.exitVelocity()>0)||!(c.massFlow()>0))continue;
            Noise.add(out,cell(r).above(1),Noise.Kind.VENT,Noise.vent(c.massFlow(),c.massFlow()/(c.exitVelocity()*area),area),.8);
        }
        // Waste outfalls (batch 2026-11-18-water-intake-outfall): the liquid they let fall, as a tower's falling water, at the outfall.
        if(result.advancedSeconds()>0) {
            var weights=model.molecularWeights();var fallen=new HashMap<Long,Double>();
            for(var b:result.boundaries()) {
                if(b.kind()!=ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE||!outfall(registrations().get(b.nodeId())))continue;
                var n=b.moles();double m=0;for(int c=0;c<Math.min(n.length,weights.length);c++)if(n[c]<0)m-=n[c]*weights[c];
                fallen.merge(b.nodeId(),m,Double::sum);
            }
            for(var e:fallen.entrySet())Noise.add(out,cell(registrations().get(e.getKey())),Noise.Kind.WATER_FALL,Noise.water(e.getValue()/result.advancedSeconds()),1);
        }
        var heats=new HashMap<Long,Double>();
        if(result.advancedSeconds()>0)for(var b:result.boundaries())if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.HEAT)heats.merge(b.nodeId(),Math.abs(b.totalEnergyJoule())/result.advancedSeconds(),Double::sum);
        for(long id:registry.members(island)) {
            var r=registrations().get(id);if(r==null)continue;var heat=r.device().heat();var pos=cell(r);
            // An air cooler's fans at the share its heat law last ran them (the fan law).
            if(heat!=null&&heat.fans()&&heat.fanCount()>0)for(var pipe:graph.pipes())
                if(pipe.id()==PhysicalFluidTopology.sideIdentity(id)&&pipe.heat() instanceof AirCooled cooled)Noise.add(out,pos,Noise.Kind.FAN,Noise.fans(heat.fanCount(),Noise.COOLER_FAN,cooled.fans()),cooled.fans());
            // A tower: an induced tower's fans at its fill's speed, at the fan deck; falling water at the basin, either draught.
            var tower=r.spec().tower();var rates=tower==null?null:result.towers().get(id);
            if(rates!=null) {
                if(tower.draft()==CoolingTower.Draft.INDUCED)Noise.add(out,pos.above((int)Math.ceil(tower.height())),Noise.Kind.FAN,Noise.fans(tower.cells(),Noise.TOWER_FAN,rates.fill().speed()),rates.fill().speed());
                Noise.add(out,pos,Noise.Kind.WATER_FALL,Noise.water(rates.inletFlow()),1);
            }
            // A fired heater's burners and draught fan, at its radiant coil, by the heat they release.
            if(radiantCoil(r)) {
                long b=burners.burnersOf(id);var flue=b==0?null:burners.flue(b);double design=b==0?0:FiredHeaters.designFired(registrations().get(b));
                if(flue!=null&&flue.fired()>0) {
                    Noise.add(out,pos,Noise.Kind.BURNER,Noise.burner(flue.fired()),1);
                    if(design>0)Noise.add(out,pos,Noise.Kind.FAN,Noise.draftFan(Math.clamp(flue.fired()/design,0,1)),1);
                }
            }
            // A kettle's pool boiling by the heat its tubes give it, muffled by its shell.
            if(heat!=null&&heat.pool()) {
                double q=Math.max(heats.getOrDefault(PhysicalFluidTopology.sideIdentity(id),0.0),heat.partner()==0?0:heats.getOrDefault(PhysicalFluidTopology.sideIdentity(heat.partner()),0.0));
                Noise.add(out,pos,Noise.Kind.KETTLE,Noise.kettle(q),.8);
            }
            // A desalter's transformer on its crown, by the power its field last drew from its store (silent with no field).
            if(r.spec().gridArea()>0) {
                var store=electric.view(id);
                Noise.add(out,pos.above((int)Math.ceil(r.spec().levelHeight())+1),Noise.Kind.TRANSFORMER,Noise.transformer(store==null?0:store.power()),1);
            }
        }
        return out;
    }
    /** A block of island {@code island}'s line {@code pipe}: the pipe block nearest its middle, or null. */
    private BlockPos pipeCell(long island,long pipe) {
        BlockPos best=null;double gap=Double.POSITIVE_INFINITY;
        for(long id:registry.members(island))for(var view:registry.pipeViews(id))if(view.pipeId()==pipe) {
            double d=Double.isFinite(view.tap())?Math.abs(view.tap()-.5):1;var r=registrations().get(id);
            if(r!=null&&d<gap){gap=d;best=cell(r);}
        }
        return best;
    }

    /**
     * The faces the device registered at {@code position} draws joined (batch 2026-11-09-drawn-connections): its
     * as-built joins on the projected registry ({@link PhysicalFluidTopology#builtFaces}), so accepted input shows at once
     * and a block draws what the network joins. -1 where no device without ports stands. Reads no block and loads no
     * chunk: a neighbour in a chunk that is not loaded is known by its registration.
     */
    public int drawnFaces(PhysicalFluidTopology.Position position){owned();return placement.drawnFaces(position);}
    /**
     * The faces a block of {@code kind} placed at {@code position} facing {@code facing} will draw joined once registered:
     * a hand-placed block, every face a joint and no fitting, as {@link #place} registers it.
     */
    public int placedFaces(PhysicalFluidTopology.Position position,TopologyCompiler.Kind kind,PhysicalFluidTopology.Direction facing){owned();return placement.placedFaces(position,kind,facing);}
    /** Applied events that did nothing for the player who asked (a recovery that found no cake or a full inventory), by event, for their reply. Bounded. */
    private final LinkedHashMap<UUID,String> refusedEvents=new LinkedHashMap<>();
    private void refuseEvent(UUID event,String reason){refusedEvents.put(event,reason);if(refusedEvents.size()>WorldTopologyLedger.MAXIMUM_EVENTS)refusedEvents.remove(refusedEvents.keySet().iterator().next());}
    /** Registers a gas intake (batch 2026-11-15-fluid-interfaces, W2): the atmosphere as a generator, on, as one queued event. */
    public WorldTopologyLedger.Registration placeIntake(PhysicalFluidTopology.Position position,PhysicalFluidTopology.Direction facing){return placement.placeIntake(position,facing);}
    /** Registers a liquid hopper (batch 2026-11-15-fluid-interfaces, W4): a converter's fill port on its own, with its facts. */
    public WorldTopologyLedger.Registration placeHopper(PhysicalFluidTopology.Position position,PhysicalFluidTopology.Direction facing){return placement.placeHopper(position,facing);}
    /** Registers a water intake (batch 2026-11-18-water-intake-outfall): the water body as a generator, on when {@code supplying}, as one queued event. */
    public WorldTopologyLedger.Registration placeWaterIntake(PhysicalFluidTopology.Position position,PhysicalFluidTopology.Direction facing,boolean supplying){return placement.placeWaterIntake(position,facing,supplying);}
    /** Registers a waste outfall (batch 2026-11-18-water-intake-outfall): a one-block sink open to the air, as one queued event. */
    public WorldTopologyLedger.Registration placeOutfall(PhysicalFluidTopology.Position position,PhysicalFluidTopology.Direction facing){return placement.placeOutfall(position,facing);}
    /** The status clause of a water intake whose block finds no water body: its boundary is closed until it does. */
    public static final String NO_WATER_BODY="NO WATER BODY";
    /** A water intake's ground clause (batch 2026-11-18-ground-pollution, G5 display): {@code GROUND WATER: name=x;name=x (and n more)}. */
    public static final String GROUND_WATER="GROUND WATER: ";
    /** The most compounds the ground clause names. */
    public static final int GROUND_WATER_NAMED=3;
    /**
     * Whether registration {@code r} stands as the water intake block, not the gas intake block. The one place that tells
     * the two apart (batch 2026-11-18-water-intake-outfall, option A): it reads stored facts only, an ambient generator
     * whose stored contents are water (its water mole fraction above 0.5; the air's is under 4 %, a water intake's 1), and
     * selects a block. It is never physics: both intakes give their spec's own contents at 298.15 K and 101 325 Pa. The
     * block {@code FluidDeviceBlock.stateFor} stands, the NO WATER BODY status clause ({@code ViewBuilder}), the water body
     * edit's target ({@link #waterBody}) and the edit refusal's words all call it.
     */
    public static boolean waterIntake(WorldTopologyLedger.Registration r){
        if(r==null||r.device().kind()!=TopologyCompiler.Kind.GENERATOR||!r.spec().ambient())return false;
        // The network's conserved order ends with water (MaterialAxis).
        var n=r.spec().composition();return n.length>0&&n[n.length-1]>.5;
    }
    /** Whether registration {@code r} is a gas intake: an ambient generator that is not a water intake ({@link #waterIntake}). */
    public static boolean gasIntake(WorldTopologyLedger.Registration r){return r!=null&&r.device().kind()==TopologyCompiler.Kind.GENERATOR&&r.spec().ambient()&&!waterIntake(r);}
    /** Whether registration {@code r} is a waste outfall: a sink that is the world outside. */
    public static boolean outfall(WorldTopologyLedger.Registration r){return r!=null&&r.device().kind()==TopologyCompiler.Kind.VOID&&r.spec().ambient();}
    /**
     * A water intake's block found its water body, or lost it (batch 2026-11-18-water-intake-outfall, {@code WaterBody}): a
     * fact about the world its block counted, queued as an edit of the generator's switch, as a player's input is; its island
     * recompiles on the engine's schedule. Whether an edit was queued: none for an unknown identity, a device that is no water
     * intake, or a switch already so.
     */
    public boolean waterBody(long id,boolean supplying){
        owned();var r=topology.latest().get(id);if(!waterIntake(r)||r.device().generatorEnabled()==supplying||topology.pending(id))return false;
        return placement.edit(id,r.revision(),r.device().withGeneratorEnabled(supplying),r.spec())!=null;
    }
    public WorldTopologyLedger.Registration place(PhysicalFluidTopology.Position position,TopologyCompiler.Kind kind,PhysicalFluidTopology.Direction facing) {
        return placement.place(position,kind,facing,List.of());
    }
    /** Registry reconstruction reads installed cutoff state from the placed block. */
    public WorldTopologyLedger.Registration place(PhysicalFluidTopology.Position position,TopologyCompiler.Kind kind,PhysicalFluidTopology.Direction facing,PhysicalFluidTopology.Cutoff cutoff) {
        return placement.place(position,kind,facing,List.of(),cutoff);
    }
    /** Rebuild installed pressure controls directly from static block state, without an intermediate passive pipe. */
    public WorldTopologyLedger.Registration place(PhysicalFluidTopology.Position position,TopologyCompiler.Kind kind,PhysicalFluidTopology.Direction facing,PhysicalFluidTopology.Cutoff cutoff,boolean pressureValve) {
        return placement.place(position,kind,facing,List.of(),cutoff,pressureValve,false,TopologyCompiler.Kind.PIPE,PhysicalFluidTopology.ALL_FACES);
    }
    public WorldTopologyLedger.Registration place(PhysicalFluidTopology.Position position,TopologyCompiler.Kind kind,PhysicalFluidTopology.Direction facing,PhysicalFluidTopology.Cutoff cutoff,boolean pressureValve,boolean filter){return placement.place(position,kind,facing,List.of(),cutoff,pressureValve,filter,TopologyCompiler.Kind.PIPE,PhysicalFluidTopology.ALL_FACES);}
    public WorldTopologyLedger.Registration place(PhysicalFluidTopology.Position position,TopologyCompiler.Kind kind,PhysicalFluidTopology.Direction facing,PhysicalFluidTopology.Cutoff cutoff,boolean pressureValve,boolean filter,TopologyCompiler.Kind inlineMover){return placement.place(position,kind,facing,List.of(),cutoff,pressureValve,filter,inlineMover,PhysicalFluidTopology.ALL_FACES);}
    /** A placed block the registry holds no registration for, registered from what it holds (a block placed by a command or a template): a laid pipe keeps its joints. */
    public WorldTopologyLedger.Registration place(PhysicalFluidTopology.Position position,TopologyCompiler.Kind kind,PhysicalFluidTopology.Direction facing,PhysicalFluidTopology.Cutoff cutoff,boolean pressureValve,boolean filter,TopologyCompiler.Kind inlineMover,int joints){return placement.place(position,kind,facing,List.of(),cutoff,pressureValve,filter,inlineMover,joints);}
    /** A cell of a laid line: its position (a rack lane's too), its facing (along its run), its joints, and a lane's width in positions and face points (0: a pipe block). */
    public record Laid(PhysicalFluidTopology.Position position,PhysicalFluidTopology.Direction facing,int joints,int slots,long points){}
    /**
     * Registers a laid line as one ledger event (batch 2026-10-26-pipe-laying-system, plan 4.4): a passive pipe of bore
     * {@code diameter} per cell, with its joints, and the new joints of the laid pipes it starts or ends at
     * ({@code hosts}, by identity), each new pipe painted {@code primary} and {@code secondary}. Returns the new pipes'
     * registrations in the order of {@code cells}.
     */
    public List<WorldTopologyLedger.Registration> lay(List<Laid> cells,double diameter,Map<Long,Integer> hosts,int primary,int secondary){owned();return placement.lay(cells,diameter,hosts,primary,secondary);}
    /** A rack lane the registry holds no registration for, registered from its rack's copy: its joints, width, face points and bore. */
    public WorldTopologyLedger.Registration placeLane(PhysicalFluidTopology.Position position,PhysicalFluidTopology.Direction facing,int joints,int slots,long points,double diameter){owned();return placement.placeLane(position,facing,joints,slots,points,diameter);}
    /** One side of a heat-exchanging unit to place: its node (its first inlet's cell), its inlet and outlet ports, its
     * passage and its unit's facts ({@link #placeUnit} names the partners). */
    public record UnitSide(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,PipeResistance.Geometry passage,HeatUnit heat){}
    /** A kettle's shell to place with its tubes (W7): a closed vessel at its pool's node, with its phase ports, its volume,
     * level height and geometry, and its heat unit ({@link HeatUnit#pool}; {@link #placeUnit} names the partner). A kettle in
     * steam service (steam generation batch, WP5) adds its boiler facts ({@link KettleHeat#boiler}): its shell is then a boiler
     * unit off every island ({@link BoilerCut#cut}), its four valves compile it as no node and no pool. */
    public record UnitVessel(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,double volume,double levelHeight,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,HeatUnit heat,
                             @org.jetbrains.annotations.Nullable FluidDeviceSpec.Boiler boiler){
        /** A vessel with no boiler facts: a kettle's shell in reboiler service, a still's pot. */
        public UnitVessel(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,double volume,double levelHeight,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,HeatUnit heat){this(node,ports,volume,levelHeight,geometry,heat,null);}
    }
    /**
     * A fired heater's burners to place with its coils (batch 2026-11-09-furnace-fuel-power): the firebox, a void at the burner
     * tips' back pressure ({@link com.wormzjl.icheme.science.fluid.network.Burners#PRESSURE}) behind the FUEL port, its fuel
     * valve its control ({@link FlowControl.ValveSource#BURNER}); {@link #placeUnit} names the radiant coil its partner.
     */
    public record UnitBurners(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,HeatUnit heat){}
    /** {@link #placeUnit(List,UnitVessel)} of a unit without a vessel. */
    public List<WorldTopologyLedger.Registration> placeUnit(List<UnitSide> sides){return placeUnit(sides,null);}
    public List<WorldTopologyLedger.Registration> placeUnit(List<UnitSide> sides,@org.jetbrains.annotations.Nullable UnitVessel vessel){return placeUnit(sides,vessel,null);}
    /** A fired heater's burners, registered by themselves beside coils placed before they existed, partnered with {@code radiant}. */
    public WorldTopologyLedger.Registration placeBurners(long radiant,UnitBurners burners) {
        owned();var coil=registrations().get(radiant);
        if(coil==null||coil.device().heat()==null||coil.device().heat().side()!=com.wormzjl.icheme.science.equipment.HeatSides.Side.RADIANT)throw new IllegalArgumentException("Burners need their radiant coil");
        long id=topology.nextIdentity();var record=burnerRecord(id,burners,radiant);
        submit(List.of(new WorldTopologyLedger.Edit(id,record)),Math.addExact(id,1));return record;
    }
    /**
     * A flare stack's tip (batch 2026-11-09-flare-stack): a void at its gas inlet's cell with one bulk port, its geometry's
     * diameter its tip's, its tip limit its control ({@link FlowControl.ValveSource#FLARE}).
     */
    public WorldTopologyLedger.Registration placeFlare(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,double tip) {
        owned();long id=topology.nextIdentity();
        var device=PhysicalFluidTopology.Device.builder(id,node,TopologyCompiler.Kind.VOID,PhysicalFluidTopology.Direction.NORTH,
                new PipeResistance.Geometry(1,tip,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),FlowControl.ControlValve.flare()).ports(ports).build();
        var record=new WorldTopologyLedger.Registration(device,new FluidDeviceSpec(1,com.wormzjl.icheme.science.fluid.network.Flare.AMBIENT,101325,FluidDeviceSpec.nitrogen(catalog).composition()),0);
        submit(List.of(new WorldTopologyLedger.Edit(id,record)),Math.addExact(id,1));return record;
    }
    /**
     * A chimney's tip (batch 2026-11-10-chimney): a passive void at the top cell of its stack {@code node}, with its one bulk
     * port at the gas inlet; its geometry is the stack from the inlet up, {@code shape}'s exit diameter across with its entry
     * and exit losses ({@link com.wormzjl.icheme.science.fluid.network.Chimney#STACK_LOSS}), which the run into it carries.
     * Its facing names its form ({@link Chimneys#form}): UP a steel stack, DOWN a brick chimney.
     */
    public WorldTopologyLedger.Registration placeChimney(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,com.wormzjl.icheme.science.equipment.EquipmentShape shape) {
        owned();long id=topology.nextIdentity();
        // From the inlet's centre line, half a block up its port's cell, to the top of the tip's cell.
        double rise=Math.max(1,node.y()-ports.getFirst().cell().y()+.5);
        var facing=shape.kind()==com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.BRICK_CHIMNEY?PhysicalFluidTopology.Direction.DOWN:PhysicalFluidTopology.Direction.UP;
        var device=PhysicalFluidTopology.Device.builder(id,node,TopologyCompiler.Kind.VOID,facing,
                new PipeResistance.Geometry(rise,shape.diameter(),PipeResistance.DEFAULT_ROUGHNESS_METRES,com.wormzjl.icheme.science.fluid.network.Chimney.STACK_LOSS),new FlowControl.Passive()).ports(ports).build();
        var record=new WorldTopologyLedger.Registration(device,new FluidDeviceSpec(1,298.15,com.wormzjl.icheme.science.fluid.solver.PhaseLayout.atmosphere(node.y()),FluidDeviceSpec.nitrogen(catalog).composition()),0);
        submit(List.of(new WorldTopologyLedger.Edit(id,record)),Math.addExact(id,1));return record;
    }
    /**
     * A prime mover's registrations (batch 2026-11-10-prime-movers) as one ledger event: its fuel void at {@code fuel}, a void
     * at its combustor's {@code pressure} (Pa) behind its FUEL port, its fuel valve its control ({@link FlowControl.ValveSource#ENGINE});
     * then a gas turbine's steam coil, a heat side of unit {@code PRIME_MOVER} ({@code coil}, null for none). Returns them in that order.
     */
    public List<WorldTopologyLedger.Registration> placePrimeMover(PhysicalFluidTopology.Position fuel,List<PhysicalFluidTopology.Port> ports,double pressure,@org.jetbrains.annotations.Nullable UnitSide coil) {
        owned();long first=topology.nextIdentity();var edits=new ArrayList<WorldTopologyLedger.Edit>();var placed=new ArrayList<WorldTopologyLedger.Registration>();
        var device=PhysicalFluidTopology.Device.builder(first,fuel,TopologyCompiler.Kind.VOID,PhysicalFluidTopology.Direction.NORTH,
                new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),FlowControl.ControlValve.engine()).ports(ports).build();
        var record=new WorldTopologyLedger.Registration(device,new FluidDeviceSpec(1,298.15,pressure,FluidDeviceSpec.nitrogen(catalog).composition()),0);
        placed.add(record);edits.add(new WorldTopologyLedger.Edit(first,record));
        if(coil!=null) {
            var side=PhysicalFluidTopology.Device.builder(first+1,coil.node(),TopologyCompiler.Kind.HEAT_SIDE,PhysicalFluidTopology.Direction.NORTH,coil.passage(),new FlowControl.Passive())
                    .ports(coil.ports()).heat(coil.heat()).build();
            var r=new WorldTopologyLedger.Registration(side,FluidDeviceSpec.nitrogen(catalog),0);placed.add(r);edits.add(new WorldTopologyLedger.Edit(first+1,r));
        }
        submit(edits,Math.addExact(first,placed.size()));return placed;
    }
    private static boolean hasRecoveryCoil(EquipmentShape shape) {
        return shape != null && TurbineExhaustLayout.recoveryPackage(shape);
    }

    private PrimeMovers.Route exhaustRoute(ShaftUnit unit) {
        if (unit.kind() != com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.GAS_TURBINE) return PrimeMovers.Route.OPEN;
        var structure = topology.structure(unit.position());
        if (structure == null) return new PrimeMovers.Route(false, 0);
        if (!TurbineExhaustLayout.recoveryPackage(structure.shape())) return PrimeMovers.Route.OPEN;
        long coil = coilOf(unit);
        return new PrimeMovers.Route(coil != 0, coil);
    }

    /** Shaft unit {@code u}'s steam coil registration: a gas turbine's at its structure's FEEDWATER cell; 0 for none. */
    private long coilOf(ShaftUnit u) {
        var held=topology.structure(u.position());if(held==null||!held.shape().kind().primeMover())return 0;
        var cells=com.wormzjl.icheme.science.equipment.ShapeRasterizer.fluidCells(held.shape());if(cells.size()<2)return 0;
        return exhaustCoilAt(u.position(), cells.get(1));
    }

    private long exhaustCoilAt(PhysicalFluidTopology.Position p, ShapeRasterizer.Cell c) {
        var r=registry.at(new PhysicalFluidTopology.Position(p.dimension(),p.x()+c.x(),p.y()+c.y(),p.z()+c.z())).orElse(null);
        return r!=null&&r.device().heat()!=null&&r.device().heat().unit()==com.wormzjl.icheme.science.equipment.HeatSides.Unit.PRIME_MOVER?r.device().id():0;
    }
    private WorldTopologyLedger.Registration burnerRecord(long id,UnitBurners burners,long radiant) {
        return bufferedBurner(id,burners.node(),burners.ports(),burners.heat().withPartner(radiant),
                FluidDeviceSpec.nitrogen(catalog).composition(),com.wormzjl.icheme.science.integrity.Metallurgy.CARBON_STEEL,0);
    }

    static WorldTopologyLedger.Registration bufferedBurner(long id,PhysicalFluidTopology.Position node,
            List<PhysicalFluidTopology.Port> ports,HeatUnit unit,double[] composition,
            com.wormzjl.icheme.science.integrity.Metallurgy material,long revision) {
        double rated=com.wormzjl.icheme.science.fluid.network.Burners.fired(
                com.wormzjl.icheme.science.equipment.HeatSides.coilDuty(com.wormzjl.icheme.science.equipment.HeatSides.Side.RADIANT,unit.area(),1));
        var device=PhysicalFluidTopology.Device.builder(id,node,TopologyCompiler.Kind.RESERVOIR,PhysicalFluidTopology.Direction.NORTH,
                com.wormzjl.icheme.science.fluid.network.Burners.fuelBufferOutlet(rated),FlowControl.ControlValve.burner()).ports(ports).heat(unit).build();
        double volume=com.wormzjl.icheme.science.fluid.network.Burners.fuelBufferVolume(rated);
        var spec=new FluidDeviceSpec(volume,com.wormzjl.icheme.science.fluid.network.Burners.RESERVE_FILL_TEMPERATURE,
                com.wormzjl.icheme.science.fluid.network.Burners.RESERVE_FILL_PRESSURE,composition,SlurryFeed.NONE,1,false).withMetallurgy(material);
        return new WorldTopologyLedger.Registration(device,spec,revision);
    }

    /**
     * Registers a heat-exchanging unit's sides as one ledger event (batch 2026-10-27-heat-exchanger-design): each a heat
     * side at its node with its ports and passage, passive; two sides name each other as partners, so the pair is whole
     * from its first event. A kettle's tubes are partnered with its shell instead, a vessel placed empty in the same event
     * after them ({@code vessel}, W7). Returns the registrations in the order of {@code sides}, then the vessel's.
     */
    public List<WorldTopologyLedger.Registration> placeUnit(List<UnitSide> sides,@org.jetbrains.annotations.Nullable UnitVessel vessel,@org.jetbrains.annotations.Nullable UnitBurners burners) {
        owned();
        if(sides.isEmpty()||sides.size()>2||vessel!=null&&sides.size()!=1)throw new IllegalArgumentException("A heat unit has one or two sides, a kettle one and its shell");
        if(burners!=null&&(vessel!=null||sides.size()!=2))throw new IllegalArgumentException("Burners belong to a fired heater's two coils");
        long first=topology.nextIdentity();var edits=new ArrayList<WorldTopologyLedger.Edit>();var placed=new ArrayList<WorldTopologyLedger.Registration>();
        int pair=sides.size()+(vessel==null?0:1),count=pair+(burners==null?0:1);
        for(int i=0;i<sides.size();i++) {
            var side=sides.get(i);long partner=pair==2?first+1-i:0;
            var device=PhysicalFluidTopology.Device.builder(first+i,side.node(),TopologyCompiler.Kind.HEAT_SIDE,PhysicalFluidTopology.Direction.NORTH,side.passage(),new FlowControl.Passive())
                    .ports(side.ports()).heat(side.heat().withPartner(partner)).build();
            var record=new WorldTopologyLedger.Registration(device,FluidDeviceSpec.nitrogen(catalog),0);placed.add(record);edits.add(new WorldTopologyLedger.Edit(first+i,record));
        }
        if(vessel!=null) {
            long id=first+1;
            var device=PhysicalFluidTopology.Device.builder(id,vessel.node(),TopologyCompiler.Kind.RESERVOIR,PhysicalFluidTopology.Direction.NORTH,
                    new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),new FlowControl.Passive()).ports(vessel.ports()).heat(vessel.heat().withPartner(first)).build();
            var spec=new FluidDeviceSpec(vessel.volume(),298.15,com.wormzjl.icheme.science.fluid.solver.PhaseLayout.AMBIENT_PRESSURE,FluidDeviceSpec.nitrogen(catalog).composition(),SlurryFeed.NONE,vessel.levelHeight(),false,vessel.geometry(),null).withBoiler(vessel.boiler());
            var record=new WorldTopologyLedger.Registration(device,spec,0);placed.add(record);edits.add(new WorldTopologyLedger.Edit(id,record));
        }
        if(burners!=null) {
            long radiant=-1;for(int i=0;i<sides.size();i++)if(sides.get(i).heat().side()==com.wormzjl.icheme.science.equipment.HeatSides.Side.RADIANT)radiant=first+i;
            if(radiant<0)throw new IllegalArgumentException("Burners need their radiant coil");
            long id=first+pair;var record=burnerRecord(id,burners,radiant);placed.add(record);edits.add(new WorldTopologyLedger.Edit(id,record));
        }
        submit(edits,Math.addExact(first,count));return placed;
    }
    /** Removes a heat-exchanging unit's sides as one ledger event, so no event leaves half a pair. */
    public void removeUnit(List<Long> ids) {
        owned();var edits=new ArrayList<WorldTopologyLedger.Edit>();
        for(long id:new TreeSet<>(ids)){instruments.recoverHost(id);if(registrations().containsKey(id))edits.add(new WorldTopologyLedger.Edit(id,null));}
        if(!edits.isEmpty())submit(edits,topology.nextIdentity());
    }
    /** The shaft trains (W3): queue their parts' events here; their views are reads. */
    public ShaftTrains shafts(){owned();return shafts;}
    /** The electric stores (W5): the FE ports' side and their views are reads and the FE protocol only. */
    public WorldTopologyLedger powerTopology(){owned();return topology;}
    /**
     * A substation's buffer unit (batch 2026-12-01-control-system, brief 18) at {@code origin}, rated {@code ratedPower} W: the
     * unit at {@code from} (a refresh's old origin, or {@code origin} itself) keeps its identity and moves; with none a new
     * one takes an identity. A fact only: its electric store follows at the stores' next sync, and nothing is solved.
     */
    public long placeBuffer(PhysicalFluidTopology.Position from,PhysicalFluidTopology.Position origin,double ratedPower) {
        owned();var moved=topology.bufferAt(from);var there=topology.bufferAt(origin);
        if(moved!=null&&there!=null&&there.id()!=moved.id())topology.forgetBuffer(there.id());
        var held=moved!=null?moved:there;
        var unit=held!=null?held.at(origin,ratedPower):new BufferUnit(topology.reserve(1),origin,ratedPower);
        topology.buffer(unit);data.setDirty();return unit.id();
    }
    /** Forgets the substation's buffer unit at {@code origin} with its store's fact: its energy is lost with it (brief 18). */
    public void removeBuffer(PhysicalFluidTopology.Position origin) {
        owned();var held=topology.bufferAt(origin);
        // Its data socket and channels leave with it, as a removed shaft unit's do (ShaftHost.removed).
        if(held!=null){topology.forgetBuffer(held.id());controls().removeHost(held.id());data.setDirty();}
    }
    /** A legacy cell's saved facts, including cells outside the active chunk set. */
    public net.minecraft.nbt.CompoundTag savedBlockEntity(String dimension, BlockPos pos) {
        owned();
        var level = serverLevel(dimension);
        return level == null ? null : chunkData.blockEntity(level, pos);
    }
    /** Structure origins whose registered bounds meet the inclusive chunk rectangle. */
    public List<PhysicalFluidTopology.Position> structuresInChunks(String dimension,int firstX,int lastX,int firstZ,int lastZ) {
        owned();
        var index = chunks.structureChunks.getOrDefault(dimension, Map.of());
        var found = new TreeSet<>(Comparator.comparingInt(PhysicalFluidTopology.Position::x)
                .thenComparingInt(PhysicalFluidTopology.Position::y).thenComparingInt(PhysicalFluidTopology.Position::z));
        for (int x = firstX; x <= lastX; x++) for (int z = firstZ; z <= lastZ; z++)
            found.addAll(index.getOrDefault(net.minecraft.world.level.ChunkPos.asLong(x,z), Set.of()));
        return List.copyOf(found);
    }
    public ElectricStores electric(){owned();return electric;}
    /** The fired heaters' burners: their views and alarms are reads. */
    public FiredHeaters burners(){owned();return burners;}
    /** The flare stacks: their views and alarms are reads. */
    public Flares flares(){owned();return flares;}
    public Chimneys chimneys(){owned();return chimneys;}
    /** The batch stills (batch 2026-11-09-batch-distiller). */
    public Stills stills(){owned();return stills;}
    /** The fluid converters (W3 registers them from the equipment structure). */
    public Converters converters(){owned();return converters;}
    /**
     * Queues converter {@code id}'s settings (W4: a page edit, a DCS command), clamped to its rated flow (its vessel's
     * volume through {@code EquipmentShape.converterRate}) and its deadband's bounds; applied at the engine's next tick, its
     * acknowledgement with the next bucket. Returns null, or why not.
     */
    public @org.jetbrains.annotations.Nullable String converterSettings(long id,Converters.Settings settings) {
        return converterSettings(id,settings,ignored->{});
    }

    public @org.jetbrains.annotations.Nullable String converterSettings(long id,Converters.Settings settings,java.util.function.Consumer<String> outcome) {
        return converterSettings(id, settings, null, outcome);
    }

    public @org.jetbrains.annotations.Nullable String converterSettings(long id, Converters.Settings settings,
            @org.jetbrains.annotations.Nullable Converters.Settings baseline, java.util.function.Consumer<String> outcome) {
        owned();if(closed)return "the fluid world is closed";var r=registrations().get(id);
        if(r==null||converters.unit(id)==null)return "no converter";
        if(converters.unit(id).hopper())return "a liquid hopper has no settings";
        double rated = com.wormzjl.icheme.science.equipment.EquipmentShape.converterRate(r.spec().volume());
        var clamped = settings.clamped(rated);
        if (baseline == null) return converters.queue(id, clamped, outcome);
        var basedOn = baseline.clamped(rated);
        return converters.queue(id, previous -> previous.merge(basedOn, clamped), () -> null, outcome);
    }
    /**
     * Converter {@code id}'s process vessel's fill fraction from its last published view ({@link Converters#fill}), NaN
     * while it has none. A read of cached data: no solve.
     */
    public double converterFill(long id) {
        owned();var u=converters.unit(id);var r=registrations().get(id);if(u==null||r==null)return Double.NaN;
        return converterFill(u,r,view(id));
    }
    /** {@link #converterFill(long)} on {@code view}, the vessel's published view. */
    private static double converterFill(ConverterUnit u,WorldTopologyLedger.Registration r,FluidView view) {
        var s=view.state();if(s==null||view.committedTick()<=0)return Double.NaN;
        var v=s.phaseVolumes();double gas=0;for(double n:s.phaseMoles()[2])gas+=n;
        return Converters.fill(u.closed(),s.capacity(),v[0]+v[1]+s.solids().volume(),gas,s.temperature(),r.spec().blanket());
    }
    /**
     * Converter {@code id}'s page (W5), a read of its facts, its queued settings, the engine's state and {@code view}, its
     * vessel's published view: its rule's ranges beside what the last plan drew. Null for no converter.
     */
    FluidView.Converter converterView(long id,FluidView view) {
        var u=converters.unit(id);var r=registrations().get(id);var next=converters.next(id);if(u==null||r==null||next==null)return null;
        double fill=converterFill(u,r,view);var s=view.state();
        double litres=0,kmol=0,kg=0;
        if(s!=null){var v=s.phaseVolumes();litres=Math.max(0,(v[0]+v[1])*1000);for(double n:s.phaseMoles()[2])kmol+=n/1000;kmol=Math.max(0,kmol);kg=Math.max(0,s.mass());}
        var thresholds=new ArrayList<Double>();for(double t:next.thresholds())thresholds.add(Double.isNaN(t)?null:t);
        var status=converters.status(id);var alarms=Converters.alarms(status,u.thresholds(),fill,u.forgeFill()).stream().map(a->a.text).toList();
        var rule=converters.matched(id);var ranges=new ArrayList<FluidView.Range>();boolean reverse=false;
        if(rule!=null&&rule.toForge()!=null&&(converters.direction(id)!=Converters.Direction.TO_ICHEME||rule.toIChemE()==null)) {
            reverse=true;var f=rule.toForge();var drawn=converters.drawn(id);var x=drawn==null?null:drawn.fractions(f.basis());double named=0;
            for(var e:f.components().entrySet()){Double value=x==null?null:x.getOrDefault(e.getKey(),0.);if(value!=null)named+=value;ranges.add(new FluidView.Range(e.getKey(),f.basis().name(),bound(e.getValue().min()),bound(e.getValue().max()),value));}
            ranges.add(new FluidView.Range("others","OTHERS",null,f.othersMax(),x==null?null:Math.max(0,1-named)));
            ranges.add(new FluidView.Range("temperature","TEMPERATURE",bound(f.temperature().min()),bound(f.temperature().max()),drawn==null?null:drawn.temperature()));
            ranges.add(new FluidView.Range("pressure","PRESSURE",bound(f.pressure().min()),bound(f.pressure().max()),drawn==null?null:drawn.pressure()));
        } else if(rule!=null&&rule.toIChemE()!=null) {
            var g=rule.toIChemE();
            for(var e:g.composition().entrySet())ranges.add(new FluidView.Range(e.getKey(),"MOLE",e.getValue(),e.getValue(),e.getValue()));
            ranges.add(new FluidView.Range("temperature","TEMPERATURE",g.temperature(),g.temperature(),g.temperature()));
            ranges.add(new FluidView.Range("pressure","PRESSURE",g.pressure(),g.pressure(),g.pressure()));
        }
        if(ranges.size()>FluidView.Converter.MAXIMUM_RANGES)ranges.subList(FluidView.Converter.MAXIMUM_RANGES,ranges.size()).clear();
        double booked=converters.rate(id).litres();
        double rated=u.hopper()?u.maxRate():com.wormzjl.icheme.science.equipment.EquipmentShape.converterRate(r.spec().volume());
        return new FluidView.Converter(u.closed(),next.mode().name(),next.rate(),rated,next.deadband(),thresholds,converters.queued(id),
                status==null?"":status.name(),converters.direction(id).name(),Double.isFinite(booked)?booked:0,alarms,u.fluid(),u.stored(),u.capacity(),u.forgeFill(),Double.isNaN(fill)?null:fill,litres,kmol,kg,
                rule==null?"":rule.id(),reverse,ranges,u.hopper()?null:converters.heldMode(id),u.hopper()?null:converters.heldRate(id));
    }
    /** A rule's bound, null where it is open. */
    private static Double bound(double value){return Double.isFinite(value)?value:null;}
    /** Converter {@code id}'s active alarms (W4): its status's and its level thresholds', on its published fill. */
    public java.util.Set<EquipmentAlarm> converterAlarms(long id) {
        owned();var u=converters.unit(id);if(u==null||u.hopper())return java.util.Set.of();
        return Converters.alarms(converters.status(id),u.thresholds(),converterFill(id),u.forgeFill());
    }
    /** Shared by hoppers, the still menu, dismantling and the engine's fire. */
    public net.neoforged.neoforge.items.IItemHandler stillFuel(long pot){owned();return stillFuel.slot(pot);}
    /** Reactor {@code reactor}'s zone {@code zone}: its catalyst's input and output slots; null for none. */
    public net.neoforged.neoforge.items.IItemHandler reactorCatalyst(long reactor,int zone){owned();return reactorCatalyst.zone(reactor,zone);}
    /** Reactor {@code reactor}'s zone count, 0 for none. */
    public int reactorZones(long reactor){owned();return reactorCatalyst.zones(reactor);}
    /** The items reactor {@code reactor}'s zone {@code zone} holds, 0 for none. */
    public int reactorCatalystItems(long reactor,int zone){owned();return reactorCatalyst.items(reactor,zone);}
    /** Reactor {@code reactor}'s zone {@code zone}'s capacity in items at the design it holds, 0 for an empty zone. */
    public int reactorCatalystCapacity(long reactor,int zone){owned();return reactorCatalyst.capacity(reactor,zone);}
    /** Whether reactor {@code reactor} runs (its last cycle took feed, hydrogen or quench): its catalyst moves only while it does not. */
    public boolean reactorRunning(long reactor){owned();return reactorCatalyst.running(reactor);}
    /** A removed reactor's catalyst as items, its zones emptied. */
    public List<net.minecraft.world.item.ItemStack> takeReactorCatalyst(long reactor){owned();return reactorCatalyst.takeAll(reactor);}
    /** The beds of adsorber set {@code set}, of the structure recorded at its node; null where none is. */
    private AdsorberCharge.Size adsorberSize(long set) {
        var r=registrations().get(set);
        return r==null?null:AdsorberCharge.Size.of(SavedEquipment.atFluidNode(this,r.device().position()));
    }
    /** Adsorber set {@code set}'s input and output slots for its adsorbent; null for a unit that is no adsorber set. */
    public net.neoforged.neoforge.items.IItemHandler adsorberCharge(long set){owned();return adsorberCharge.handler(set);}
    /** The beds adsorber set {@code set} draws, 0 where its structure is not known. */
    public int adsorberBeds(long set){owned();var size=adsorberSize(set);return size==null?0:size.beds();}
    /** The adsorbent items adsorber set {@code set} holds, 0 for none. */
    public int adsorberChargeItems(long set){owned();return adsorberCharge.items(set);}
    /** The items that fill adsorber set {@code set} of the adsorbent it holds; 0 for an uncharged set. */
    public int adsorberChargeCapacity(long set){owned();return adsorberCharge.capacityItems(set);}
    /** Whether adsorber set {@code set} runs (its last cycle took feed): its adsorbent moves only while it does not. */
    public boolean adsorberRunning(long set){owned();return adsorberCharge.running(set);}
    /** A removed adsorber set's adsorbent as items, the set left uncharged. */
    public List<net.minecraft.world.item.ItemStack> takeAdsorberCharge(long set){owned();return adsorberCharge.takeAll(set);}
    /** A solid fire's ash pit's fill, 0 to 1 (D5: the boiler's Overview), a read of the facts; null for a unit with no slots. */
    public Double stillAshFill(long pot){owned();return stillFuel.pitFill(pot);}
    /** A solid fire's feeder inlet (D7): its fuel slots, insert only, fuel items only; null for a unit with none. */
    public net.neoforged.neoforge.items.IItemHandler stillInlet(long pot){owned();return stillFuel.inlet(pot);}
    /**
     * Solid fire {@code unit}'s feeder readings (batch 2026-12-09-boiler-revision D8): the still's last view or the boiler's last
     * cycle and its slots, cached data only; null for a unit with no slots.
     */
    public FeederView feederView(long unit) {
        owned();
        var still=topology.still(unit);
        if(still!=null&&still.heater()==BatchStill.Heater.SOLID) {
            var v=stills.view(unit);
            return stillFuel.view(unit,v==null?Double.NaN:v.heat(),still.design().rating(),BatchStill.Heater.SOLID.efficiency(),still.burning());
        }
        var r=topology.active().get(unit);
        if(boilers==null||!BoilerCut.cut(r)||r.spec().boiler().heater()!=FluidDeviceSpec.Heater.SOLID)return null;
        var reading=boilers.operation().reading(unit);var u=boilers.unit(unit);
        return stillFuel.view(unit,reading==null?Double.NaN:reading.firing(),r.spec().boiler().rating(),FluidDeviceSpec.Heater.SOLID.efficiency(),u==null?0:u.heatLeft());
    }
    /** A solid fire's ash outlet (D7): its ash slots, extract only; null for a unit with none. */
    public net.neoforged.neoforge.items.IItemHandler stillAsh(long pot){owned();return stillFuel.ashOutlet(pot);}
    /** The shell cell holding unit {@code unit}'s registration where its chunk is loaded; null otherwise (nothing is loaded for it). */
    private com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity fireCell(long unit) {
        var r=registrations().get(unit);if(r==null)return null;
        var p=r.device().position();var level=server.getLevel(dimension(p.dimension()));var pos=new BlockPos(p.x(),p.y(),p.z());
        if(level==null||!level.hasChunkAt(pos))return null;
        return level.getBlockEntity(pos) instanceof com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity shell?shell:null;
    }
    /** Where unit {@code unit}'s fly ash rises: its fire's top where its cell is loaded, else its registration's cell; null for no registration. */
    private PhysicalFluidTopology.Position fireTop(long unit) {
        var r=registrations().get(unit);if(r==null)return null;
        var p=r.device().position();var shell=fireCell(unit);var top=shell==null?null:shell.fireTop();
        return top==null?p:new PhysicalFluidTopology.Position(p.dimension(),top.getX(),top.getY(),top.getZ());
    }
    /**
     * Each loaded solid fire's ash items move into the item handler in front of its ash outlet (a hopper, chest, chute or belt)
     * as far as it takes them (D7), every engine cycle, firing or not: a full pit empties into a container placed later. A
     * move wakes the unit ({@link #stillFuelChanged}). Never loads a chunk.
     */
    private void pushAsh() {
        var units=new ArrayList<Long>();
        for(var u:topology.stills().values())if(u.heater()==com.wormzjl.icheme.science.plant.still.BatchStill.Heater.SOLID)units.add(u.id());
        units.addAll(topology.boilers().keySet());
        for(long unit:units) {
            var shell=fireCell(unit);var shape=shell==null?null:shell.shape();var origin=shell==null?null:shell.origin();
            var port=shape==null?null:com.wormzjl.icheme.science.equipment.ShapeRasterizer.ashOutlet(shape);
            if(port==null||origin==null||!(shell.getLevel() instanceof net.minecraft.server.level.ServerLevel level))continue;
            var target=origin.offset(port.cell().x()+port.dx(),port.cell().y()+port.dy(),port.cell().z()+port.dz());
            if(!level.hasChunkAt(target))continue;
            var handler=level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK,target,net.minecraft.core.Direction.fromDelta(-port.dx(),-port.dy(),-port.dz()));
            if(handler!=null)stillFuel.push(unit,handler);
        }
    }

    /** The pressure a still's DISTILLATE and VENT generators stand at, Pa: a short liquid head over the atmosphere (an owner option, BATCH_STILL_ENGINE.md). */
    public static final double STILL_OUTLET_PRESSURE=150000;
    /**
     * A fluid converter's devices (batch 2026-11-12-fluid-conversion, W3): its process vessel at {@code node} with its nozzles
     * {@code ports}, its volume, level height, opening and geometry, and the two inside contacts its hidden ports meet it
     * through (vessel port cells and faces, each of its phase class): {@code drain} (reverse) and {@code fill} (forward).
     * {@code rate} is its rated flow (L per process second), {@code capacity} its Forge tank's (mB).
     */
    public record ConverterDevices(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,double volume,double levelHeight,boolean closed,
                                   com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,PhysicalFluidTopology.Port drain,PhysicalFluidTopology.Port fill,
                                   double rate,long capacity,double blanket,double relief,PhysicalFluidTopology.Direction reliefFace) {
        /** The vessel's ports: its nozzles, then its drain's and its fill's inside contacts. */
        public List<PhysicalFluidTopology.Port> all(){var all=new ArrayList<>(ports);all.add(drain);all.add(fill);return List.copyOf(all);}
    }
    /** The pressure behind a converter's drain void, Pa: under the vessel it draws from, so its valve regulates the draw. */
    public static final double CONVERTER_DRAIN_PRESSURE=80000;
    /** The pressure of a liquid and of a gas converter's fill generator, Pa: its valve regulates what it gives. */
    public static final double CONVERTER_FILL_LIQUID=500000,CONVERTER_FILL_GAS=1000000;
    /** A converter port's line velocity at its rated flow, m/s: its bore. */
    static final double CONVERTER_LINE_VELOCITY=2;
    /**
     * Registers a fluid converter as one ledger event (W3): its vessel (open, or closed for the gas variant), its drain (a
     * void) and its fill (a generator), each in the port lane of the cell its contact faces, its valve its converter's
     * ({@link FlowControl.ValveSource#CONVERTER}); then its facts, off, rated at {@code rate}. With {@code former} a registered
     * converter's vessel, the refresh of that converter onto {@code d} (decision D7): each device keeps its identity, its
     * controls and what it holds and moves to its new cell; its facts stay. Returns vessel, drain and fill.
     */
    public List<WorldTopologyLedger.Registration> placeConverter(ConverterDevices d,long former) {
        owned();var formerVessel=former>0?registrations().get(former):null;var u=formerVessel==null?null:topology.converter(former);
        var nitrogen=FluidDeviceSpec.nitrogen(catalog).composition();
        if(formerVessel!=null&&formerVessel.device().kind()==TopologyCompiler.Kind.RESERVOIR) {
            // The vessel keeps its identity and what it holds; a port the converter has moves, one it lacks (or a vessel
            // registered without its converter's facts) registers afresh, and the facts follow.
            var edits=new ArrayList<WorldTopologyLedger.Edit>();var placed=new ArrayList<WorldTopologyLedger.Registration>();
            var s=formerVessel.spec();long next=topology.nextIdentity();
            var vessel=new WorldTopologyLedger.Registration(formerVessel.device().withPlacement(d.node(),d.all()),
                    new FluidDeviceSpec(d.volume(),s.temperature(),s.pressure(),s.composition(),s.solids(),d.levelHeight(),!d.closed(),d.geometry(),null,d.blanket(),d.relief(),d.reliefFace(),s.breached(),s.ambient(),s.metallurgy(),s.contents()),Math.addExact(formerVessel.revision(),1));
            placed.add(vessel);edits.add(new WorldTopologyLedger.Edit(former,vessel));
            long[] ids={u==null?0:u.drain(),u==null?0:u.fill()};
            for(int k=0;k<2;k++) {
                var kind=k==0?TopologyCompiler.Kind.VOID:TopologyCompiler.Kind.GENERATOR;var contact=k==0?d.drain():d.fill();
                var r=ids[k]>0?registrations().get(ids[k]):null;
                if(r==null){ids[k]=next++;var fresh=converterPort(ids[k],contact,kind,d.rate(),d.closed(),nitrogen);placed.add(fresh);edits.add(new WorldTopologyLedger.Edit(ids[k],fresh));continue;}
                var fresh=converterPort(ids[k],contact,kind,d.rate(),d.closed(),nitrogen);
                var moved=new WorldTopologyLedger.Registration(r.device().withPlacement(fresh.device().position(),fresh.device().ports()).withGeometry(fresh.device().geometry()),r.spec(),Math.addExact(r.revision(),1));
                placed.add(moved);edits.add(new WorldTopologyLedger.Edit(ids[k],moved));
            }
            submit(edits,next);
            if(u==null)converters.register(ConverterUnit.built(former,ids[0],ids[0],ids[1],ids[1],d.closed(),d.capacity()).withSettings(ConverterUnit.Mode.OFF,d.rate(),ConverterUnit.DEFAULT_DEADBAND));
            else if(u.drain()!=ids[0]||u.fill()!=ids[1]){converters.remove(former);converters.register(new ConverterUnit(former,ids[0],ids[0],ids[1],ids[1],d.closed(),u.mode(),u.maxRate(),u.deadband(),u.thresholds(),u.capacity(),u.fluid(),u.stored(),u.remainder(),u.accountFluid(),u.account()));}
            return placed;
        }
        long next=topology.nextIdentity();long vessel=next++,drain=next++,fill=next++;
        var device=PhysicalFluidTopology.Device.builder(vessel,d.node(),TopologyCompiler.Kind.RESERVOIR,PhysicalFluidTopology.Direction.NORTH,
                new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),new FlowControl.Passive()).ports(d.all()).build();
        var spec=new FluidDeviceSpec(d.volume(),298.15,com.wormzjl.icheme.science.fluid.solver.PhaseLayout.AMBIENT_PRESSURE,nitrogen,SlurryFeed.NONE,d.levelHeight(),!d.closed(),d.geometry(),null,d.blanket(),d.relief(),d.reliefFace());
        var placed=List.of(new WorldTopologyLedger.Registration(device,spec,0),converterPort(drain,d.drain(),TopologyCompiler.Kind.VOID,d.rate(),d.closed(),nitrogen),
                converterPort(fill,d.fill(),TopologyCompiler.Kind.GENERATOR,d.rate(),d.closed(),nitrogen));
        submit(placed.stream().map(r->new WorldTopologyLedger.Edit(r.device().id(),r)).toList(),next);
        converters.register(ConverterUnit.built(vessel,drain,drain,fill,fill,d.closed(),d.capacity()).withSettings(ConverterUnit.Mode.OFF,d.rate(),ConverterUnit.DEFAULT_DEADBAND));
        return placed;
    }
    /** A converter's hidden port {@code id} meeting its vessel through {@code contact}: in the port lane of the next cell, facing back. */
    private static WorldTopologyLedger.Registration converterPort(long id,PhysicalFluidTopology.Port contact,TopologyCompiler.Kind kind,double rate,boolean closed,double[] nitrogen) {
        var back=PhysicalFluidTopology.opposite(contact.face());var cell=contact.cell().offset(contact.face()).withLane(PhysicalFluidTopology.PORT_LANE);
        double bore=Math.max(.05,Math.sqrt(4*rate/1000/(Math.PI*CONVERTER_LINE_VELOCITY)));
        var device=PhysicalFluidTopology.Device.builder(id,cell,kind,back,new PipeResistance.Geometry(1,bore,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),FlowControl.ControlValve.converter())
                .ports(List.of(new PhysicalFluidTopology.Port(cell,back,com.wormzjl.icheme.science.fluid.network.PassiveNetwork.PhasePort.BULK))).build();
        double pressure=kind==TopologyCompiler.Kind.VOID?CONVERTER_DRAIN_PRESSURE:closed?CONVERTER_FILL_GAS:CONVERTER_FILL_LIQUID;
        return new WorldTopologyLedger.Registration(device,new FluidDeviceSpec(1,298.15,pressure,nitrogen),0);
    }
    /** The identities of the converter whose vessel is {@code vessel}: its vessel, drain and fill that are registered. */
    public java.util.Set<Long> converterDevices(long vessel) {
        owned();var u=topology.converter(vessel);if(u==null)return java.util.Set.of();
        var ids=new java.util.HashSet<Long>();for(long id:new long[]{u.id(),u.drain(),u.fill()})if(id>0&&registrations().containsKey(id))ids.add(id);return ids;
    }
    /**
     * A cooling tower's devices (steam generation batch, WP7, mechanism M2): its basin at {@code node} with its nozzles
     * {@code ports} (the MAKEUP and BLOWDOWN nozzles left out: their hidden ports serve them), its volume, level height,
     * geometry and tower; the MAKEUP and BLOWDOWN nozzles ({@code makeup}, {@code blowdown}: a nozzle's cell and outward face,
     * null for none); and the two inside contacts the inner ports meet the basin through, {@code take} (LIQUID, the blowdown's
     * void) and {@code give} (SPRAY, the makeup's generator, its water passing the fill).
     */
    public record TowerDevices(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,double volume,double levelHeight,
                               com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,
                               PhysicalFluidTopology.Port makeup,PhysicalFluidTopology.Port blowdown,PhysicalFluidTopology.Port take,PhysicalFluidTopology.Port give) {
        /** The basin's ports: its nozzles, then the inner ports' inside contacts. */
        public List<PhysicalFluidTopology.Port> all(){var all=new ArrayList<>(ports);all.add(take);all.add(give);return List.copyOf(all);}
        /** Whether it has both nozzles its unit needs. */
        public boolean served(){return makeup!=null&&blowdown!=null;}
    }
    /**
     * Registers a cooling tower as one ledger event (WP7): its basin (open) and, where it has both nozzles, its four hidden
     * ports, each a void or a generator behind a converter's valve in a port lane ({@link TowerCut}), then its unit. With
     * {@code former} a registered basin, the refresh of that tower onto {@code d}: the basin keeps its identity, what it holds,
     * its tower settings and its blowdown target; each port keeps its identity and moves; one it lacks registers afresh.
     * Returns the basin and its ports.
     */
    public List<WorldTopologyLedger.Registration> placeTower(TowerDevices d,long former) {
        owned();var formerBasin=former>0?registrations().get(former):null;
        var nitrogen=FluidDeviceSpec.nitrogen(catalog).composition();
        var edits=new ArrayList<WorldTopologyLedger.Edit>();var placed=new ArrayList<WorldTopologyLedger.Registration>();
        long next=topology.nextIdentity();long basin;
        var ports=d.served()?d.all():d.ports();
        if(formerBasin!=null&&formerBasin.device().kind()==TopologyCompiler.Kind.RESERVOIR) {
            basin=former;var s=formerBasin.spec();
            var spec=new FluidDeviceSpec(d.volume(),s.temperature(),s.pressure(),s.composition(),s.solids(),d.levelHeight(),true,d.geometry(),s.tower()!=null?s.tower():d.tower())
                    .withBreached(s.breached()).withMetallurgy(s.metallurgy()).withContents(s.contents()).withTowerTds(s.towerTds());
            var vessel=new WorldTopologyLedger.Registration(formerBasin.device().withPlacement(d.node(),ports),spec,Math.addExact(formerBasin.revision(),1));
            placed.add(vessel);edits.add(new WorldTopologyLedger.Edit(former,vessel));
        } else {
            basin=next++;
            var device=PhysicalFluidTopology.Device.builder(basin,d.node(),TopologyCompiler.Kind.RESERVOIR,PhysicalFluidTopology.Direction.NORTH,
                    new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),new FlowControl.Passive()).ports(ports).build();
            var spec=new FluidDeviceSpec(d.volume(),298.15,com.wormzjl.icheme.science.fluid.solver.PhaseLayout.AMBIENT_PRESSURE,nitrogen,SlurryFeed.NONE,d.levelHeight(),true,d.geometry(),d.tower());
            var vessel=new WorldTopologyLedger.Registration(device,spec,0);placed.add(vessel);edits.add(new WorldTopologyLedger.Edit(basin,vessel));
        }
        var u=topology.tower(basin);
        if(!d.served()) {
            // A tower drawn without both nozzles has no unit: its ports, if any, leave with it.
            if(u!=null)for(long id:u.ports())if(registrations().containsKey(id))edits.add(new WorldTopologyLedger.Edit(id,null));
            submit(edits,next);
            return placed;
        }
        long[] ids=u==null?new long[4]:new long[]{u.makeupIn(),u.makeupGive(),u.blowdownTake(),u.blowdownOut()};
        var contacts=List.of(d.makeup(),d.give(),d.take(),d.blowdown());
        for(int k=0;k<4;k++) {
            var r=ids[k]>0?registrations().get(ids[k]):null;
            var want=towerPort(r==null?next:ids[k],contacts.get(k),k==1||k==2,k%2==0?TopologyCompiler.Kind.VOID:TopologyCompiler.Kind.GENERATOR,nitrogen);
            if(r==null){ids[k]=next++;placed.add(want);edits.add(new WorldTopologyLedger.Edit(ids[k],want));continue;}
            var moved=new WorldTopologyLedger.Registration(r.device().withPlacement(want.device().position(),want.device().ports()).withGeometry(want.device().geometry()),r.spec(),Math.addExact(r.revision(),1));
            placed.add(moved);edits.add(new WorldTopologyLedger.Edit(ids[k],moved));
        }
        // The unit is staged first: the islands this event compiles end their slices at its cycles from their first schedule.
        var unit=u==null?TowerUnit.empty(basin,ids[0],ids[1],ids[2],ids[3],model.components().size()):u.withPorts(ids[0],ids[1],ids[2],ids[3]);
        towers.stage(unit);
        submit(edits,next);
        towers.install(unit);
        return placed;
    }
    /**
     * A tower's hidden port meeting {@code contact}: an inner port ({@code inside}) in the port lane of the next cell, facing
     * back, as a converter's; an outer one in the port lane of its nozzle's own cell, facing out, so the player's line meets it.
     */
    private static WorldTopologyLedger.Registration towerPort(long id,PhysicalFluidTopology.Port contact,boolean inside,TopologyCompiler.Kind kind,double[] nitrogen) {
        var face=inside?PhysicalFluidTopology.opposite(contact.face()):contact.face();
        var cell=(inside?contact.cell().offset(contact.face()):contact.cell()).withLane(PhysicalFluidTopology.PORT_LANE);
        var device=PhysicalFluidTopology.Device.builder(id,cell,kind,face,new PipeResistance.Geometry(1,.1,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),FlowControl.ControlValve.converter())
                .ports(List.of(new PhysicalFluidTopology.Port(cell,face,com.wormzjl.icheme.science.fluid.network.PassiveNetwork.PhasePort.BULK))).build();
        double pressure=kind==TopologyCompiler.Kind.VOID?TowerCut.VOID_PRESSURE:TowerCut.GENERATOR_PRESSURE;
        return new WorldTopologyLedger.Registration(device,new FluidDeviceSpec(1,298.15,pressure,nitrogen),0);
    }
    /** The identities of the tower whose basin is {@code basin}: its basin and its registered hidden ports. */
    public java.util.Set<Long> towerDevices(long basin) {
        owned();var ids=new java.util.HashSet<Long>();if(registrations().containsKey(basin))ids.add(basin);
        var u=topology.tower(basin);if(u!=null)for(long id:u.ports())if(registrations().containsKey(id))ids.add(id);
        return ids;
    }
    /** A Forge fluid's tags in the fluid registry, without the hash; none for an id that names no fluid. */
    static Set<String> fluidTags(String fluid) {
        var id=net.minecraft.resources.ResourceLocation.tryParse(fluid);if(id==null)return Set.of();
        return net.minecraft.core.registries.BuiltInRegistries.FLUID.getHolder(id).map(h->h.tags().map(t->t.location().toString()).collect(java.util.stream.Collectors.toUnmodifiableSet())).orElse(Set.of());
    }
    /**
     * A batch still's devices to place (batch 2026-11-09-batch-distiller, W3): its pot (a vessel at its node with its phase
     * ports, volume, level height, geometry and heat unit: its heated area), its condenser's water side (null without the
     * built-in condenser), its DISTILLATE and VENT outlets (with the condenser) and its burners (a liquid-fired still), each
     * its one port at its own cell; and its design.
     */
    public record StillDevices(UnitVessel pot,@org.jetbrains.annotations.Nullable UnitSide water,
                               @org.jetbrains.annotations.Nullable PhysicalFluidTopology.Port distillate,@org.jetbrains.annotations.Nullable PhysicalFluidTopology.Port vent,
                               @org.jetbrains.annotations.Nullable PhysicalFluidTopology.Port burners,com.wormzjl.icheme.science.plant.still.BatchStill.Design design) {}
    /**
     * Registers a batch still as one ledger event, and its facts ({@link StillUnit}): the water side first (the lower identity
     * keeps the pair's heat in transit), then the pot, the outlets and the burners. An open pot (the condenser built in) vents
     * through its head. Returns the registrations in that order.
     */
    public List<WorldTopologyLedger.Registration> placeStill(StillDevices d){return placeStill(d,0);}
    /** The identities of the still whose pot is {@code pot}: its pot, water side, outlets and burners that are registered. */
    public java.util.Set<Long> stillDevices(long pot) {
        owned();var u=topology.still(pot);if(u==null)return java.util.Set.of();
        var ids=new java.util.HashSet<Long>();
        for(long id:new long[]{u.id(),u.water(),u.distillate(),u.vent(),u.burners()})if(id>0&&registrations().containsKey(id))ids.add(id);
        return ids;
    }
    /**
     * {@link #placeStill(StillDevices)}, or with {@code former} a registered still's pot, the refresh of that still onto
     * {@code d} as one ledger event (decision D7, owner decision O9): each device the still has keeps its identity, its
     * controls and what it holds, and moves to its new cell with its new ports (the pot also takes its new volume, level
     * height, opening and geometry, the water side its new passage and surface); a device the layout adds registers, one it
     * no longer has leaves. Its facts stay on its pot. Returns the still's registrations: water side, pot, outlets, burners.
     */
    public List<WorldTopologyLedger.Registration> placeStill(StillDevices d,long former) {
        owned();var u=former>0?topology.still(former):null;var formerPot=u==null?null:registrations().get(former);
        if(u!=null&&formerPot!=null&&formerPot.device().stillPot())return moveStill(d,u,formerPot);
        var design=d.design();
        if(design.condenser()!=(d.water()!=null)||design.condenser()!=(d.distillate()!=null)||design.condenser()!=(d.vent()!=null))throw new IllegalArgumentException("A still's condenser has its water side and its outlets, and only it");
        if((d.burners()!=null)!=(design.heater()==com.wormzjl.icheme.science.plant.still.BatchStill.Heater.LIQUID))throw new IllegalArgumentException("A liquid-fired still has its burners, and only it");
        long next=topology.nextIdentity();var edits=new ArrayList<WorldTopologyLedger.Edit>();var placed=new ArrayList<WorldTopologyLedger.Registration>();
        long water=0,distillate=0,vent=0,fired=0;
        if(d.water()!=null)water=next++;
        long pot=next++;
        if(d.water()!=null) {
            var side=d.water();
            var device=PhysicalFluidTopology.Device.builder(water,side.node(),TopologyCompiler.Kind.HEAT_SIDE,PhysicalFluidTopology.Direction.NORTH,side.passage(),new FlowControl.Passive())
                    .ports(side.ports()).heat(side.heat().withPartner(pot)).build();
            var record=new WorldTopologyLedger.Registration(device,FluidDeviceSpec.nitrogen(catalog),0);placed.add(record);edits.add(new WorldTopologyLedger.Edit(water,record));
        }
        var vessel=d.pot();
        var potDevice=PhysicalFluidTopology.Device.builder(pot,vessel.node(),TopologyCompiler.Kind.RESERVOIR,PhysicalFluidTopology.Direction.NORTH,
                new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),new FlowControl.Passive()).ports(vessel.ports()).heat(vessel.heat().withPartner(0)).build();
        var potSpec=new FluidDeviceSpec(vessel.volume(),298.15,com.wormzjl.icheme.science.fluid.solver.PhaseLayout.AMBIENT_PRESSURE,FluidDeviceSpec.nitrogen(catalog).composition(),SlurryFeed.NONE,vessel.levelHeight(),design.condenser(),vessel.geometry(),null);
        var potRecord=new WorldTopologyLedger.Registration(potDevice,potSpec,0);placed.add(potRecord);edits.add(new WorldTopologyLedger.Edit(pot,potRecord));
        for(var port:new PhysicalFluidTopology.Port[]{d.distillate(),d.vent()}) {
            if(port==null)continue;long id=next++;if(port==d.distillate())distillate=id;else vent=id;
            var device=PhysicalFluidTopology.Device.builder(id,port.cell(),TopologyCompiler.Kind.GENERATOR,PhysicalFluidTopology.Direction.NORTH,
                    new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),FlowControl.ControlValve.still()).ports(List.of(port)).build();
            var record=new WorldTopologyLedger.Registration(device,new FluidDeviceSpec(1,298.15,STILL_OUTLET_PRESSURE,FluidDeviceSpec.nitrogen(catalog).composition()),0);placed.add(record);edits.add(new WorldTopologyLedger.Edit(id,record));
        }
        if(d.burners()!=null) {
            fired=next++;var port=d.burners();
            var device=PhysicalFluidTopology.Device.builder(fired,port.cell(),TopologyCompiler.Kind.VOID,PhysicalFluidTopology.Direction.NORTH,
                    new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),FlowControl.ControlValve.still()).ports(List.of(port)).build();
            var record=new WorldTopologyLedger.Registration(device,new FluidDeviceSpec(1,com.wormzjl.icheme.science.fluid.network.Burners.AIR,com.wormzjl.icheme.science.fluid.network.Burners.PRESSURE,FluidDeviceSpec.nitrogen(catalog).composition()),0);
            placed.add(record);edits.add(new WorldTopologyLedger.Edit(fired,record));
        }
        submit(edits,next);
        topology.still(StillUnit.built(pot,water,distillate,vent,fired,design,model.componentCount()));
        stills.refresh();
        return placed;
    }
    /** {@link #placeStill(StillDevices,long)} for registered still {@code u}, its pot {@code potRecord}. */
    private List<WorldTopologyLedger.Registration> moveStill(StillDevices d,StillUnit u,WorldTopologyLedger.Registration potRecord) {
        var design=d.design();
        if(design.condenser()!=(d.water()!=null)||design.condenser()!=(d.distillate()!=null)||design.condenser()!=(d.vent()!=null))throw new IllegalArgumentException("A still's condenser has its water side and its outlets, and only it");
        if((d.burners()!=null)!=(design.heater()==com.wormzjl.icheme.science.plant.still.BatchStill.Heater.LIQUID))throw new IllegalArgumentException("A liquid-fired still has its burners, and only it");
        long pot=u.id(),next=topology.nextIdentity();var edits=new ArrayList<WorldTopologyLedger.Edit>();var placed=new ArrayList<WorldTopologyLedger.Registration>();
        var old=potRecord.spec();var vessel=d.pot();
        var potDevice=potRecord.device().withPlacement(vessel.node(),vessel.ports()).withHeat(potRecord.device().heat().withArea(vessel.heat().area()));
        var potSpec=new FluidDeviceSpec(vessel.volume(),old.temperature(),old.pressure(),old.composition(),old.solids(),vessel.levelHeight(),design.condenser(),vessel.geometry(),old.tower()).withBreached(old.breached()).withMetallurgy(old.metallurgy()).withContents(old.contents());
        // A side, outlet or burner the still has moves; one the layout adds registers; one it no longer has leaves.
        long water=0;WorldTopologyLedger.Registration waterRecord=null;
        var held=u.water()>0?registrations().get(u.water()):null;
        if(d.water()!=null) {
            var side=d.water();
            var device=held!=null?held.device().withPlacement(side.node(),side.ports()).withGeometry(side.passage()).withHeat(held.device().heat().withArea(side.heat().area()))
                    :PhysicalFluidTopology.Device.builder(next,side.node(),TopologyCompiler.Kind.HEAT_SIDE,PhysicalFluidTopology.Direction.NORTH,side.passage(),new FlowControl.Passive())
                            .ports(side.ports()).heat(side.heat().withPartner(pot)).build();
            water=held!=null?held.device().id():next++;
            waterRecord=held!=null&&device.equals(held.device())?held:new WorldTopologyLedger.Registration(device,held!=null?held.spec():FluidDeviceSpec.nitrogen(catalog),held!=null?Math.addExact(held.revision(),1):0);
        }else if(held!=null)edits.add(new WorldTopologyLedger.Edit(held.device().id(),null));
        if(waterRecord!=null){placed.add(waterRecord);if(waterRecord!=held)edits.add(new WorldTopologyLedger.Edit(water,waterRecord));}
        var potNext=new WorldTopologyLedger.Registration(potDevice,potSpec,Math.addExact(potRecord.revision(),1));placed.add(potNext);
        if(!potDevice.equals(potRecord.device())||!potSpec.equals(old))edits.add(new WorldTopologyLedger.Edit(pot,potNext));else placed.set(placed.size()-1,potRecord);
        long[] ids=new long[3];var wanted=new PhysicalFluidTopology.Port[]{d.distillate(),d.vent(),d.burners()};long[] had={u.distillate(),u.vent(),u.burners()};
        for(int k=0;k<3;k++) {
            var port=wanted[k];var record=had[k]>0?registrations().get(had[k]):null;
            if(port==null){if(record!=null)edits.add(new WorldTopologyLedger.Edit(record.device().id(),null));continue;}
            WorldTopologyLedger.Registration moved;
            if(record!=null) {
                var device=record.device().withPlacement(port.cell(),List.of(port));ids[k]=record.device().id();
                moved=device.equals(record.device())?record:new WorldTopologyLedger.Registration(device,record.spec(),Math.addExact(record.revision(),1));
            }else {
                ids[k]=next++;
                var device=PhysicalFluidTopology.Device.builder(ids[k],port.cell(),k<2?TopologyCompiler.Kind.GENERATOR:TopologyCompiler.Kind.VOID,PhysicalFluidTopology.Direction.NORTH,
                        new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),FlowControl.ControlValve.still()).ports(List.of(port)).build();
                moved=k<2?new WorldTopologyLedger.Registration(device,new FluidDeviceSpec(1,298.15,STILL_OUTLET_PRESSURE,FluidDeviceSpec.nitrogen(catalog).composition()),0)
                        :new WorldTopologyLedger.Registration(device,new FluidDeviceSpec(1,com.wormzjl.icheme.science.fluid.network.Burners.AIR,com.wormzjl.icheme.science.fluid.network.Burners.PRESSURE,FluidDeviceSpec.nitrogen(catalog).composition()),0);
            }
            placed.add(moved);if(moved!=record)edits.add(new WorldTopologyLedger.Edit(ids[k],moved));
        }
        if(!edits.isEmpty())submit(edits,next);
        // Its facts kept whole, the head's and the vent's tags with their accounts (before, a refresh dropped the tags).
        topology.still(u.moved(pot,water,ids[0],ids[1],ids[2],design));
        stills.refresh();
        return placed;
    }
    /** The player's settings for the still whose pot is {@code pot} (W5): firing 0 to 1, reflux ratio (+Infinity closed). Null, or why not. */
    public @org.jetbrains.annotations.Nullable String stillSettings(long pot,double firing,double reflux){owned();if(closed)return "the fluid world is closed";return stills.settings(pot,firing,reflux);}
    /** A solid still's slot changed: its pot's island reads the fire again at its next slice (a wake, no solve). */
    void stillFuelChanged(long pot){owned();data.setDirty();Long island=registry.owner(pot);if(island!=null)runtime.coordinator().controlsMoved(List.of(island));}
    /** A reactor zone's catalyst moved: the facts are saved. */
    void reactorCatalystChanged(long reactor){owned();data.setDirty();}
    /** An adsorber set's adsorbent moved: the facts are saved. */
    void adsorberChargeChanged(long set){owned();data.setDirty();}
    /** The network package's formulas (atoms of C, H, N, O, S) in {@code model}'s conserved order, by component name. */
    static double[][] formulas(MaterialCatalog catalog,FluidThermodynamics model){return com.wormzjl.icheme.science.fluid.thermo.StockAxes.formulas(catalog,model);}
    /** The stock readings' axis of {@code model} ({@link com.wormzjl.icheme.science.fluid.thermo.StockAxes#contents}); null where the catalog cannot give them. */
    static com.wormzjl.icheme.science.solute.StockContents.Axis contentsAxis(MaterialCatalog catalog,FluidThermodynamics model) {
        try {
            return com.wormzjl.icheme.science.fluid.thermo.StockAxes.contents(catalog,model);
        } catch(RuntimeException failure) {
            IChemE.LOGGER.error("contents status=AXIS_OFF detail={}",String.valueOf(failure));
            return null;
        }
    }
    /** The network package's lower heating values (J/mol) in {@code model}'s conserved order, by component name. */
    static double[] heatingValues(MaterialCatalog catalog,FluidThermodynamics model) {
        String id=com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog.networkPackage(catalog);
        var values=catalog.heatingValues(id);var names=catalog.conservedComponents(id);
        var out=new double[model.componentCount()];var components=model.components();
        for(int c=0;c<out.length;c++){int i=names.indexOf(components.get(c));out[c]=i<0?0:values[i];}
        return out;
    }
    /**
     * The network package's hazard columns (batch 2026-11-15-pollution-system, WP4) in {@code model}'s conserved order, by
     * component name, in {@code HazardStandard}'s constructor order: toxic and corrosive references, lower flammability limits,
     * critical temperatures, critical pressures and acentric factors. A component the package lacks has no hazard and no
     * critical constants (NaN: its whole liquid counts as volatile).
     */
    static double[][] hazardColumns(MaterialCatalog catalog,FluidThermodynamics model) {
        String id=com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog.networkPackage(catalog);
        var names=catalog.conservedComponents(id);var components=model.components();
        return new double[][]{onModel(catalog.toxicReferences(id),names,components,0),onModel(catalog.corrosiveReferences(id),names,components,0),
                onModel(catalog.lowerFlammabilityLimits(id),names,components,0),onModel(catalog.criticalTemperatures(id),names,components,Double.NaN),
                onModel(catalog.criticalPressures(id),names,components,Double.NaN),onModel(catalog.acentricFactors(id),names,components,Double.NaN)};
    }
    /** {@code values} on the package's conserved list {@code names}, on {@code components} by name; {@code missing} where a component is not on it. */
    private static double[] onModel(double[] values,List<String> names,List<String> components,double missing) {
        var out=new double[components.size()];
        for(int c=0;c<out.length;c++){int i=names.indexOf(components.get(c));out[c]=i<0?missing:values[i];}
        return out;
    }
    /**
     * The corrosion standards of the islands' compound lists (batch 2026-11-16-fouling-corrosion, WP2): the network package's
     * molar masses, formulas, sulfur shares, acid and fouling numbers in {@code model}'s conserved order, by component name,
     * taken by name onto each list ({@link com.wormzjl.icheme.science.integrity.CorrosionStandards#of}, which the process
     * simulator's Materials tab reads too).
     */
    static java.util.function.Function<List<String>,com.wormzjl.icheme.science.integrity.CorrosionStandard> corrosionStandards(MaterialCatalog catalog,FluidThermodynamics model) {
        return com.wormzjl.icheme.science.integrity.CorrosionStandards.of(catalog,com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog.networkPackage(catalog),
                model.components(),model.molecularWeights());
    }
    /** What the walls do to the world (WP2): the queued spec edits, a heat side's release and the corrosive air. */
    private final class IntegrityHost implements Integrity.Host {
        private final java.util.function.Function<List<String>,com.wormzjl.icheme.science.integrity.CorrosionStandard> standards;
        IntegrityHost(java.util.function.Function<List<String>,com.wormzjl.icheme.science.integrity.CorrosionStandard> standards){this.standards=standards;}
        @Override public boolean close(long id){return corrodedThrough(id);}
        @Override public boolean open(long id){return repair(id);}
        @Override public void release(long id){releaseContents(id);}
        @Override public boolean restate(long id){return FluidWorldAuthority.this.restate(id);}
        @Override public double corrosiveAir(PhysicalFluidTopology.Position at) {
            if(!IChemE.pollutionEnabled())return 0;
            var service=com.wormzjl.icheme.runtime.pollution.PollutionService.find(server);
            return service.isEmpty()?0:service.get().measuredIndex(dimension(at.dimension()),new BlockPos(at.x(),at.y(),at.z()),com.wormzjl.icheme.science.pollution.Channel.CORROSIVE);
        }
        @Override public com.wormzjl.icheme.science.integrity.CorrosionStandard standard(List<String> compounds){return standards.apply(compounds);}
        /** A weeping wall (WP4) marks its device's loaded shell cell; the cell sends a change to the clients that track it. Never loads a chunk. */
        @Override public void weeping(long id,boolean on) {
            var r=registrations().get(id);if(r==null)return;var p=r.device().position();var level=server.getLevel(dimension(p.dimension()));if(level==null)return;
            var pos=new BlockPos(p.x(),p.y(),p.z());if(!level.hasChunkAt(pos))return;
            if(level.getBlockEntity(pos) instanceof com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity shell)shell.weeping(id,on);
        }
    }
    /** What the spill law leaves on the ground (batch 2026-11-18-ground-pollution): a deposit on the pollution service's ground, never the air field. */
    /**
     * The ground clause of a water intake (batch 2026-11-18-ground-pollution, G5, display only): the compounds the ground of
     * its chunk column holds, as mole fractions in the column's reference water ({@link com.wormzjl.icheme.science.pollution.GroundField#waterShares}),
     * read from the installed ground; nothing is drawn or delivered. Empty for a clean column, another device, or pollution off.
     */
    String groundWater(WorldTopologyLedger.Registration r){
        if(!waterIntake(r))return "";
        var service=com.wormzjl.icheme.runtime.pollution.PollutionService.find(server);if(service.isEmpty()||!service.get().enabled())return "";
        var p=r.device().position();long column=com.wormzjl.icheme.science.pollution.MapColumns.column(p.x()>>4,p.z()>>4);
        var shares=service.get().ground(dimension(p.dimension())).waterShares(column);if(shares.isEmpty())return "";
        var named=new ArrayList<String>();
        for(int i=0;i<Math.min(GROUND_WATER_NAMED,shares.size());i++)named.add(shares.get(i).name()+"="+String.format(java.util.Locale.ROOT,"%.3g",shares.get(i).fraction()));
        return GROUND_WATER+String.join(";",named)+(shares.size()>GROUND_WATER_NAMED?" (and "+(shares.size()-GROUND_WATER_NAMED)+" more)":"");
    }
    private void depositPollution(PhysicalFluidTopology.Position at,double[] amounts,List<com.wormzjl.icheme.science.pollution.GroundField.Compound> compounds) {
        var service=com.wormzjl.icheme.runtime.pollution.PollutionService.find(server);
        if(service.isPresent())service.get().deposit(dimension(at.dimension()),new BlockPos(at.x(),at.y(),at.z()),amounts,compounds);
    }
    /** A pollution release (WP4) to the pollution service of this server; nothing while the service is off. */
    private void releasePollution(PhysicalFluidTopology.Position at,com.wormzjl.icheme.science.pollution.Channel channel,double amount) {
        var service=com.wormzjl.icheme.runtime.pollution.PollutionService.find(server);
        if(service.isPresent())service.get().release(dimension(at.dimension()),new BlockPos(at.x(),at.y(),at.z()),channel,amount);
    }
    /**
     * The plant's own open flames in chunk {@code (chunkX, chunkZ)} of {@code dimension} (batch 2026-11-15-pollution-system,
     * WP6a): ignition sources of a flammable cloud, each at its registration's cell. Read from the cached views the pages and
     * the noise read; nothing solves and no island materialises: a flare whose last booked span released heat
     * ({@link Flares#view}), a fired heater's radiant coil while its burners fire ({@link FiredHeaters#flue}), a fired batch
     * still (not an electric one) while its fire heats the pot ({@link Stills#view}), and a prime mover's fuel void while its
     * set fires ({@link PrimeMovers#flue}: a combustion engine or a gas turbine).
     */
    public List<BlockPos> flames(String dimension,int chunkX,int chunkZ) {
        owned();var out=new ArrayList<BlockPos>();if(closed)return out;
        for(long id:registry.chunk(dimension,net.minecraft.world.level.ChunkPos.asLong(chunkX,chunkZ))) {
            var r=registrations().get(id);if(r==null)continue;var d=r.device();boolean lit;
            if(d.flare()){var v=flares.view(id);lit=v!=null&&v.heat()>0;}
            else if(d.engineFuel()){var primes=shafts.primeMovers();var f=primes==null?null:primes.flue(id);lit=f!=null&&f.firing()>0;}
            else if(radiantCoil(r)){long b=burners.burnersOf(id);var f=b==0?null:burners.flue(b);lit=f!=null&&f.fired()>0;}
            else{var still=topology.still(id);var v=still==null||still.heater()==com.wormzjl.icheme.science.plant.still.BatchStill.Heater.ELECTRIC?null:stills.view(id);lit=v!=null&&v.heat()>0;}
            if(lit)out.add(cell(r));
        }
        // A wall an oxygen fire burnt through (batch 2026-11-16-fouling-corrosion, plan section 7): a flame for this one pass.
        for(var p:integrity.fires(dimension,chunkX,chunkZ))out.add(new BlockPos(p.x(),p.y(),p.z()));
        return out;
    }
    /**
     * What device {@code id} holds, let into the air because a blast destroyed it (batch 2026-11-15-pollution-system, WP6a,
     * S5); called before its removal. Read from its island as stored on the world list ({@link #storedIsland}: nothing
     * solves or materialises, a held island answers as stored): a vessel's or a junction's inventory, split by its state's
     * phases per compound; a line block, the line's holdup over the block's volume, in the phase split of what the line
     * moved over its last interval (no slip; a line that moved nothing over it releases nothing). The gas goes whole and the
     * liquid by its volatile share ({@link Releases#contents}). One dense fluid (P2 of batch 2026-11-16-supercritical-followups)
     * splits by its liquid-like weight instead of its slot ({@link DenseReadings#split}), and the volatile share of its
     * liquid-like part counts as the gas heard. A generator, a void or a port holds no stock. Nothing is
     * booked here: the removal books a vessel's contents as removed, as before. Returns the masses, or {@link Releases.Spilled#NONE}.
     */
    public Releases.Spilled releaseContents(long id) {
        owned();
        var r=registrations().get(id);
        return r==null?Releases.Spilled.NONE:emit(contents(r,null));
    }

    private record ReleasedStock(PhysicalFluidTopology.Position at,double[] gas,double[] liquid,Releases.Spilled spill) {}

    private Releases.Spilled emit(ReleasedStock stock) {
        if(stock==null)return Releases.Spilled.NONE;
        releases.contents(stock.at(),stock.gas(),stock.liquid());
        return stock.spill();
    }

    private ReleasedStock contents(WorldTopologyLedger.Registration r,PassiveNetwork.Reservoir aligned) {
        if(closed||releases==null)return null;
        long id=r.device().id();
        // A storage tank is no node: what its unit holds, as its last table splits it.
        if(StorageCut.cut(r)){var held=storages.operation().held(id);return released(r,held[0],held[1],new double[model.componentCount()]);}
        Long owner=registry.owner(id);
        var snapshot=aligned!=null||owner==null?null:storedIsland(owner);
        if(aligned==null&&snapshot==null)return null;
        int n=model.componentCount();double[] gas=new double[n],liquid=new double[n],dense=new double[n];
        if(aligned==null) {
            for(var node:snapshot.graph().reservoirs())if(node.id()==id){aligned=node;break;}
        }
        if(aligned!=null) {
            if(aligned.fixed())return null;
            DenseReadings.release(aligned.inventory().moles(),aligned.state(),gas,liquid,dense);
        } else {
            var result=snapshot.lastResult().orElse(null);var g=r.device().geometry();
            double volume=g.length()*Math.max(1,g.channels())*Math.PI*g.diameter()*g.diameter()/4;
            if(result==null||!(volume>0))return null;
            for(var view:registry.pipeViews(id)) {
                PipeTransfer moved=null;for(var t:result.pipeTransfers())if(t.pipeId()==view.pipeId()){moved=t;break;}
                if(moved==null)continue;
                double passed=0;for(var stream:List.of(moved.forward(),moved.reverse()))for(double q:stream.phaseVolumes())passed+=q;
                if(!(passed>0))continue;double scale=volume/passed;
                // Each side of the moved stream takes the state of the node it left (forward from the first end, reverse from
                // the second): one dense fluid pools its three rows and splits them by that node's weight (item 16).
                PassiveNetwork.Pipe pipe=null;for(var p:snapshot.graph().pipes())if(p.id()==view.pipeId()){pipe=p;break;}
                var streams=List.of(moved.forward(),moved.reverse());
                for(int side=0;side<2;side++)DenseReadings.moved(streams.get(side).phaseMoles(),scale,pipe==null?Double.NaN:DenseReadings.weight(snapshot.graph(),side==0?pipe.first():pipe.second()),gas,liquid,dense);
                break;
            }
        }
        return released(r,gas,liquid,dense);
    }
    /** What {@code r} lets go of {@code gas} and {@code liquid}, {@code dense} of it a dense fluid's, on the world list; null for nothing. */
    private ReleasedStock released(WorldTopologyLedger.Registration r,double[] gas,double[] liquid,double[] dense) {
        // A dense fluid's liquid-like part reaches the air by its volatile share, as any spill's does; what reaches the air is
        // what the burst is heard as (dense carbon dioxide flashes whole: gas; a dense heavy cut stays on the ground: liquid).
        // Every other liquid is heard as before (DenseReadings.heard).
        var spilled=DenseReadings.heard(gas,liquid,releases.volatileMoles(dense),model.molecularWeights());
        if(!(spilled.gasKilograms()+spilled.liquidKilograms()>0))return null;
        return new ReleasedStock(r.device().position(),gas,liquid,spilled);
    }
    /** The pumps' health (W10b): a repair kit queues its event here. */
    public MachineHealth health(){owned();return health;}
    /**
     * Breaches vessel {@code id}'s wall (batch 2026-11-15-pollution-system, WP6b, plan section 7 proposal A): its spec is
     * queued again {@link FluidDeviceSpec#withBreached breached}, as a settings change is ({@link #edit}), so the island
     * applies it at its next topology batch, keeps what the vessel holds and stands it open ({@link FluidDeviceSpec#vented}).
     * False, and nothing queued, for a device that is not a breachable vessel ({@link #breachable}) or is breached already.
     * A heat side ({@link #closable}, batch 2026-11-16-fouling-corrosion WP2) takes the same edit: its passage then compiles
     * closed both ways, as a shut fitting's mask closes a line ({@link PhysicalFluidTopology#compile}).
     * Server thread; solves nothing; never throws (a failure is logged {@code pollution status=BREACH_FAILED}).
     */
    public boolean breach(long id){return breached(id,true,false);}
    /**
     * A wall corroded through (WP2): {@link #breach}, and also a kettle's shell, a closed vessel whose wall a blast spares
     * ({@link #breachable}) but corrosion does not: it stands open as a breached vessel does.
     */
    boolean corrodedThrough(long id){return breached(id,true,true);}
    /** Repairs a breached vessel or a closed heat side {@code id} (the structure repair): the same queued edit back to a whole wall. False for one that is not breached. */
    public boolean repair(long id){return breached(id,false,false);}
    /** Whether device {@code id} is a breached vessel or a closed heat side. */
    public boolean isBreached(long id){owned();var r=registrations().get(id);return r!=null&&r.spec().breached();}
    /** The walls of constructed equipment (WP2): the structure repair, the cleaning and the reads for the pages. */
    public Integrity integrity(){owned();return integrity;}
    /**
     * Queues the Equipment Constructor's repair of a structure's devices {@code devices} (batch 2026-11-16-fouling-corrosion,
     * plan section 10; WP4 calls it): an engine event applied at the next tick drain, beside the repair kits. Accepted only
     * when every listed device is idle and every vessel among them empty; then wall loss 0, machine health 1, breach closed,
     * a closed heat side open again. No item. {@code reply} hears the {@link Integrity.Outcome} on the server thread.
     */
    public void queueStructureRepair(List<Long> devices,java.util.function.Consumer<Integrity.Outcome> reply){owned();integrity.queueRepair(devices,reply);}
    /**
     * Queues the Equipment Constructor's repair of the column at {@code master} (WP8, plan section 13.1): an engine event at
     * the next tick drain, accepted only while the column is stopped; then its wall is new. A column that never ran has
     * nothing to repair. {@code reply} hears the outcome on the server thread.
     */
    public void queueColumnRepair(PhysicalFluidTopology.Position master,java.util.function.Consumer<Integrity.Outcome> reply){owned();var u=column(master);if(u==null)reply.accept(Integrity.Outcome.NOTHING_TO_REPAIR);else columns.queueRepair(u.id(),reply);}
    /**
     * Whether a blast can breach registration {@code r}: a vessel (kind {@code RESERVOIR}) built closed, with no heat unit
     * (a still's pot, whose vent goes to its head, and a kettle's shell keep their walls) and held by no running column.
     */
    public static boolean breachable(WorldTopologyLedger.Registration r){return r!=null&&r.device().kind()==TopologyCompiler.Kind.RESERVOIR&&!r.spec().open()&&r.device().heat()==null&&r.device().suspendedBy()==0&&!r.device().port();}
    /**
     * Whether a wall failure closes registration {@code r}'s passage (batch 2026-11-16-fouling-corrosion, WP2): a heat side of
     * constructed equipment (an exchanger's, a kettle's tubes, an air cooler's, a fired coil), held by no running column.
     */
    public static boolean closable(WorldTopologyLedger.Registration r){return r!=null&&r.device().kind()==TopologyCompiler.Kind.HEAT_SIDE&&r.device().heat()!=null&&r.device().suspendedBy()==0&&!r.device().port()&&!r.device().ports().isEmpty();}
    /** A kettle's shell: a closed vessel with the kettle's heat unit (not a still's pot), held by no running column. */
    static boolean kettleShell(WorldTopologyLedger.Registration r){return r!=null&&r.device().kind()==TopologyCompiler.Kind.RESERVOIR&&!r.spec().open()&&r.device().heat()!=null&&!r.device().stillPot()&&r.device().suspendedBy()==0&&!r.device().port();}
    private boolean breached(long id,boolean value,boolean corrosion) {
        try {
            owned();if(closed)return false;
            var r=registrations().get(id);
            // A breach needs a breachable whole vessel or heat side; a repair any breached one.
            if(value?!(breachable(r)||closable(r)||corrosion&&kettleShell(r))||r.spec().breached():r==null||!r.spec().breached())return false;
            return edit(id,r.revision(),r.device(),r.spec().withBreached(value))!=null;
        } catch(RuntimeException failure) {
            IChemE.LOGGER.warn("pollution status=BREACH_FAILED device={} breached={} detail={}",id,value,String.valueOf(failure));
            return false;
        }
    }
    /**
     * A shaft-driven machine (batch 2026-11-03-rotating-machinery W3): a pump or compressor casing on its curve
     * ({@code FlowControl.Machine}), a reciprocating frame ({@code Compressor}) or a steam turbine (kind {@code TURBINE},
     * {@code FlowControl.Turbine}, reading A37), registered at its suction or steam nozzle's cell with its process pair.
     */
    public WorldTopologyLedger.Registration placeMachine(PhysicalFluidTopology.Position suction,TopologyCompiler.Kind kind,List<PhysicalFluidTopology.Port> ports,FlowControl control) {
        owned();
        if(kind!=TopologyCompiler.Kind.PUMP&&kind!=TopologyCompiler.Kind.COMPRESSOR&&kind!=TopologyCompiler.Kind.TURBINE&&kind!=TopologyCompiler.Kind.EJECTOR||ports.isEmpty())throw new IllegalArgumentException("Expected a shaft-driven machine or an ejector");
        long id=topology.nextIdentity();
        var device=PhysicalFluidTopology.Device.builder(id,suction,kind,PhysicalFluidTopology.Direction.NORTH,new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),control).ports(ports).build();
        var record=new WorldTopologyLedger.Registration(device,FluidDeviceSpec.nitrogen(catalog),0);
        submit(List.of(new WorldTopologyLedger.Edit(id,record)),Math.addExact(id,1));return record;
    }
    /** A complete multi-cell mover uses the same controls and geometry as its one-block counterpart. */
    public WorldTopologyLedger.Registration placeMover(PhysicalFluidTopology.Position suction,TopologyCompiler.Kind kind,List<PhysicalFluidTopology.Port> ports){return placement.placeMover(suction,kind,ports);}
    /**
     * Registers a vessel that spans several cells (a drum, batch 2026-10-15-custom-equipment-rendering): its node at
     * {@code node} (its lowest inside cell), its ports, and its design volume and level height. It is placed empty, as a
     * one-block tank is (decision D54), unless its placing names a charge ({@link StartingCharge}).
     */
    public WorldTopologyLedger.Registration placeVessel(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,double volume,double levelHeight) {
        return placeVessel(node,ports,volume,levelHeight,false);
    }
    /** {@link #placeVessel} open to the atmosphere when {@code open}: a floating-roof tank (batch 2026-10-21-floating-roof-tanks). */
    public WorldTopologyLedger.Registration placeVessel(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,double volume,double levelHeight,boolean open) {
        return placeVessel(node,ports,volume,levelHeight,open,com.wormzjl.icheme.science.fluid.network.VesselGeometry.prism(volume,levelHeight));
    }
    public WorldTopologyLedger.Registration placeVessel(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,double volume,double levelHeight,boolean open,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry) {
        return placeVessel(node,ports,volume,levelHeight,open,geometry,null);
    }
    public WorldTopologyLedger.Registration placeVessel(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,double volume,double levelHeight,boolean open,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,com.wormzjl.icheme.science.fluid.network.CoolingTower tower){return placeVessel(node,ports,volume,levelHeight,open,geometry,tower,0);}
    /** {@link #placeVessel} with a desalter's grid plan area {@code gridArea}, m² (WP6 P2; 0: none). */
    public WorldTopologyLedger.Registration placeVessel(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,double volume,double levelHeight,boolean open,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,double gridArea){return placeVessel(node,ports,volume,levelHeight,open,geometry,tower,gridArea,0);}
    /** {@link #placeVessel} with a desalter's shape's operating pressure {@code operatingPressure}, Pa absolute (batch 2026-11-24-test-world-desalter, D1; 0: none). */
    public WorldTopologyLedger.Registration placeVessel(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,double volume,double levelHeight,boolean open,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,double gridArea,double operatingPressure){owned();return placement.placeVessel(node,ports,volume,levelHeight,open,geometry,tower,gridArea,operatingPressure);}
    /** {@link #placeVessel} with a desalter's shape's design feed rate, kg/s, and wash ratio (D7; 0: none). */
    public WorldTopologyLedger.Registration placeVessel(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,double volume,double levelHeight,boolean open,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,double gridArea,double operatingPressure,double designFeed,double designRatio){owned();return placement.placeVessel(node,ports,volume,levelHeight,open,geometry,tower,gridArea,operatingPressure,designFeed,designRatio);}
    /** {@link #placeVessel} holding {@code charge} (owner, 2026-12-28): a closed vessel's alone, refused where the vessel or the property data cannot hold it; null: placed empty. */
    public WorldTopologyLedger.Registration placeVessel(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,double volume,double levelHeight,boolean open,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,com.wormzjl.icheme.science.fluid.network.CoolingTower tower,double gridArea,double operatingPressure,double designFeed,double designRatio,@org.jetbrains.annotations.Nullable StartingCharge charge){owned();return placement.placeVessel(node,ports,volume,levelHeight,open,geometry,tower,gridArea,operatingPressure,designFeed,designRatio,charge);}
    /** A trickle-bed reactor's vessel with its reactor facts {@code reactor}: a reactor unit off every island. */
    public WorldTopologyLedger.Registration placeReactor(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,double volume,double levelHeight,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,FluidDeviceSpec.Reactor reactor){owned();return placement.placeReactor(node,ports,volume,levelHeight,geometry,reactor);}
    /** A gas purifier (an adsorber set) with its purifier facts {@code purifier}: a purifier unit off every island. */
    public WorldTopologyLedger.Registration placePurifier(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,double volume,double levelHeight,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,FluidDeviceSpec.Purifier purifier){owned();return placement.placePurifier(node,ports,volume,levelHeight,geometry,purifier);}
    /** A storage tank placed holding {@code charge} (null: empty): a storage unit off every island. */
    public WorldTopologyLedger.Registration placeStorage(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,double volume,double levelHeight,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,@org.jetbrains.annotations.Nullable StartingCharge charge){owned();return placement.placeStorage(node,ports,volume,levelHeight,geometry,charge);}
    /** A shell boiler's drum with its boiler facts {@code boiler} (steam generation batch, WP4): a boiler unit off every island. */
    public WorldTopologyLedger.Registration placeBoiler(PhysicalFluidTopology.Position node,List<PhysicalFluidTopology.Port> ports,double volume,double levelHeight,com.wormzjl.icheme.science.fluid.network.VesselGeometry geometry,FluidDeviceSpec.Boiler boiler){owned();return placement.placeBoiler(node,ports,volume,levelHeight,geometry,boiler);}
    /**
     * Queues a configuration change as a ledger event and returns it, or null when nothing would change. A fired heater's
     * coils share their burners and set point (batch 2026-10-27-heat-exchanger-design): a coil's new control moves its
     * partner coil in the same event.
     */
    public WorldTopologyLedger.Event edit(long id,long expectedRevision,PhysicalFluidTopology.Device device,FluidDeviceSpec spec){owned();return placement.edit(id,expectedRevision,device,spec);}
    /**
     * Devices {@code ids} are built of {@code material} (batch 2026-11-16-fouling-corrosion: a structure's material of
     * construction, its shape's): one queued ledger event sets it on every listed device whose spec names another, and
     * returns it; null when none does. It changes nothing the solver reads.
     */
    /**
     * Queues device {@code id}'s registration again, unchanged, at its next revision (batch 2026-11-16-fouling-corrosion, WP5):
     * its island compiles again on the engine's schedule, reading what the compile takes from outside the registration (a
     * heat side's deposit level from the walls' facts), as an installed flowmeter's tap is compiled. False when the device is
     * not registered or the world is closed.
     */
    boolean restate(long id) {
        owned();if(closed)return false;
        var r=registrations().get(id);if(r==null)return false;
        submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(r.device(),r.spec(),Math.addExact(r.revision(),1)))),topology.nextIdentity());
        return true;
    }
    public WorldTopologyLedger.Event material(Collection<Long> ids,com.wormzjl.icheme.science.integrity.Metallurgy material) {
        owned();Objects.requireNonNull(material);var edits=new ArrayList<WorldTopologyLedger.Edit>();
        for(long id:new LinkedHashSet<>(ids)){var r=registrations().get(id);if(r==null||r.spec().metallurgy()==material)continue;
            edits.add(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(r.device(),r.spec().withMetallurgy(material),Math.addExact(r.revision(),1))));}
        return edits.isEmpty()?null:submit(edits,topology.nextIdentity());
    }
    /**
     * Fits a closed vessel's gas blanketing valve, its gas inlet {@code port} (role {@code BLANKET}), or removes it
     * ({@code port} null), as one queued ledger event (batch 2026-11-11-gas-blanketing). A fitted valve starts at
     * {@link FluidDeviceSpec#DEFAULT_BLANKET}; a removed one leaves no set pressure. False for a device that takes no valve: one
     * that is not a closed vessel, or whose inlet meets another of its ports.
     */
    public boolean blanketValve(long id,PhysicalFluidTopology.Port port){owned();return placement.blanketValve(id,port);}
    /** Sets a fitted gas blanketing valve's set pressure, Pa absolute, as a queued ledger event; false for a vessel without one or a pressure outside the valve's range. */
    public boolean blanketPressure(long id,double pascal){owned();return placement.blanketPressure(id,pascal);}
    /**
     * Fits a closed vessel's pressure safety valve, its outlet {@code port} (role {@code RELIEF}), or removes it ({@code port}
     * null), as one queued ledger event (batch 2026-11-11-gas-blanketing, the pressure safety valve). A fitted valve starts at
     * {@link FluidDeviceSpec#DEFAULT_RELIEF}, or just above a blanketing valve's vent pressure where that is higher. False for a
     * device that takes no valve: one that is not a closed vessel, or whose outlet meets another of its ports.
     */
    public boolean reliefValve(long id,PhysicalFluidTopology.Port port){owned();return placement.reliefValve(id,port);}
    /**
     * Fits a pressure safety valve on pipe {@code id}, its outlet leaving through {@code face}, or removes it ({@code face}
     * null), as one queued ledger event. The pipe's other faces stay joined as a plain pipe's. False for a device that is no
     * plain pipe: a pipe carrying a fitting, a rack lane, or a pipe with ports.
     */
    public boolean pipeRelief(long id,PhysicalFluidTopology.Direction face){owned();return placement.pipeRelief(id,face);}
    /** Sets a fitted pressure safety valve's set pressure, Pa absolute, as a queued ledger event; false for a device without one or a pressure it does not take ({@link FluidDeviceSpec#reliefTakes}). */
    public boolean reliefPressure(long id,double pascal){owned();return placement.reliefPressure(id,pascal);}
    // ---------------- running columns (batch 2026-10-28-column-operation, C3) ----------------

    /**
     * Where a running column's port stands (plan 4.2): its kind and number, the boundary valve, the cell inside the valve
     * (the column's side of it), the face from that cell to the valve, and the port's pressure (Pa) and temperature (K).
     */
    public record PortSpot(com.wormzjl.icheme.science.plant.column.Port port,int index,long valve,PhysicalFluidTopology.Position cell,
                           PhysicalFluidTopology.Direction toward,double pressure,double temperature) {}
    /**
     * The gas space of a column with no condenser (batch 2026-12-25-amine-absorption, {@code ABSORBER_GAS_SIDE_PLAN.md} section 5): its shell's gas volume, m3, the height between its
     * two gas nozzles, m, and what it is built holding (null: nothing; read only where the vessel is first placed). One vessel stands for its gas inlet's
     * and its treated gas's ports, so the gas passes it as it passes any other vessel of the loop.
     */
    public record GasSpace(double volume,double height,@org.jetbrains.annotations.Nullable StartingCharge charge) {
        public GasSpace{if(!(volume>0)||!Double.isFinite(volume)||!(height>0)||!Double.isFinite(height))throw new IllegalArgumentException("Invalid gas space");}
    }
    /**
     * A Start (plan 4.1): the column's origin, its setpoints, the pipe blocks in front of its nozzles, its ports, and the
     * registrations of a water-cooled condenser's two sides, every shell's (empty for an air cooler): those the column does
     * not hold are its water sides (C6b, S3b); the bare tube of its air condenser's banks, m² (U2: 0 for none); and the
     * registrations of its reboiler's and each pumparound cooler's sides, every unit's (W4): those it does not hold, whose
     * partner it holds, are their utility sides; and its powered members (W5): those it holds draw power while it runs.
     */
    public record ColumnStart(PhysicalFluidTopology.Position master,com.wormzjl.icheme.science.plant.column.Setpoints setpoints,
                              List<PhysicalFluidTopology.Position> nozzles,List<PortSpot> spots,List<Long> condenser,double airSurface,List<Long> reboiler,List<List<Long>> pumparounds,ColumnUnit.Members members,
                              com.wormzjl.icheme.science.integrity.Metallurgy material,@org.jetbrains.annotations.Nullable GasSpace gasSpace) {
        /** Without a gas space: every gas port its own. */
        public ColumnStart(PhysicalFluidTopology.Position master,com.wormzjl.icheme.science.plant.column.Setpoints setpoints,List<PhysicalFluidTopology.Position> nozzles,List<PortSpot> spots,List<Long> condenser,double airSurface,List<Long> reboiler,List<List<Long>> pumparounds,ColumnUnit.Members members,com.wormzjl.icheme.science.integrity.Metallurgy material){this(master,setpoints,nozzles,spots,condenser,airSurface,reboiler,pumparounds,members,material,null);}
        public ColumnStart{Objects.requireNonNull(members);Objects.requireNonNull(material);condenser=List.copyOf(condenser);reboiler=List.copyOf(reboiler);pumparounds=pumparounds.stream().map(List::copyOf).toList();
            if(!(airSurface>=0)||!Double.isFinite(airSurface))throw new IllegalArgumentException("Invalid air condenser surface");}
        /** Of carbon steel (WP8 of batch 2026-11-16-fouling-corrosion: the structure's material, which a Start before it did not carry). */
        public ColumnStart(PhysicalFluidTopology.Position master,com.wormzjl.icheme.science.plant.column.Setpoints setpoints,List<PhysicalFluidTopology.Position> nozzles,List<PortSpot> spots,List<Long> condenser,double airSurface,List<Long> reboiler,List<List<Long>> pumparounds,ColumnUnit.Members members){this(master,setpoints,nozzles,spots,condenser,airSurface,reboiler,pumparounds,members,com.wormzjl.icheme.science.integrity.Metallurgy.CARBON_STEEL);}
        /** Without members: none draws power (W5). */
        public ColumnStart(PhysicalFluidTopology.Position master,com.wormzjl.icheme.science.plant.column.Setpoints setpoints,List<PhysicalFluidTopology.Position> nozzles,List<PortSpot> spots,List<Long> condenser,double airSurface,List<Long> reboiler,List<List<Long>> pumparounds){this(master,setpoints,nozzles,spots,condenser,airSurface,reboiler,pumparounds,ColumnUnit.Members.NONE);}
        public ColumnStart(PhysicalFluidTopology.Position master,com.wormzjl.icheme.science.plant.column.Setpoints setpoints,List<PhysicalFluidTopology.Position> nozzles,List<PortSpot> spots,List<Long> condenser,double airSurface){this(master,setpoints,nozzles,spots,condenser,airSurface,List.of(),List.of());}
        public ColumnStart(PhysicalFluidTopology.Position master,com.wormzjl.icheme.science.plant.column.Setpoints setpoints,List<PhysicalFluidTopology.Position> nozzles,List<PortSpot> spots,List<Long> condenser){this(master,setpoints,nozzles,spots,condenser,0);}
        public ColumnStart(PhysicalFluidTopology.Position master,com.wormzjl.icheme.science.plant.column.Setpoints setpoints,List<PhysicalFluidTopology.Position> nozzles,List<PortSpot> spots){this(master,setpoints,nozzles,spots,List.of());}
    }
    /** The most devices a column holds: its members and the pipes between them. */
    public static final int COLUMN_LIMIT=4096;
    /** The column unit of the column at {@code master}, or null. */
    public @org.jetbrains.annotations.Nullable ColumnUnit column(PhysicalFluidTopology.Position master) {
        owned();for(var u:topology.columns().values())if(u.master().equals(master))return u;
        return null;
    }
    /** What stands on the top of column unit {@code unit}, by its design: which set points its controls may work; a reflux ratio's column where it has none. */
    public com.wormzjl.icheme.science.equipment.Overhead columnOverhead(long unit) {
        var u=columnUnit(unit);var shape=u==null?null:SavedEquipment.at(this,u.master());
        var components=shape==null||shape.trays()==null?null:shape.trays().components();
        return components==null?com.wormzjl.icheme.science.equipment.Overhead.REFLUX_RATIO:components.overhead();
    }
    /** Column unit {@code unit}, or null (control system brief 17: a set point plan's saved set points). */
    public @org.jetbrains.annotations.Nullable ColumnUnit columnUnit(long unit){owned();return topology.column(unit);}
    /** The plan the controllers hold for host {@code host}'s set point of kind {@code kind} at the last cadence (brief 17: a converter's, a desalter's), NaN for none. */
    private double plan(long host,com.wormzjl.icheme.runtime.control.ControlOutput.Kind kind){return controls==null?Double.NaN:controls.setPlan(host,kind);}
    /** A boiler's or a tower's planned set point, read through the host that serves its unit (WP8). */
    private double unitPlan(long unit,com.wormzjl.icheme.runtime.control.ControlOutput.Kind kind){return controls==null?Double.NaN:controls.unitPlan(unit,kind);}
    /**
     * Starts the column {@code request} names (plan 4.1), one queued ledger event: every device inside its boundary valves
     * (reached from its nozzles' pipe blocks without crossing a valve) is held by its column unit, and a port stands inside
     * each valve, a void at an inlet, a generator at an outlet. What the held devices hold stays with them. Returns null,
     * or why the column cannot start; nothing changes then.
     */
    public @org.jetbrains.annotations.Nullable String startColumn(ColumnStart request) {
        owned();if(closed)return com.wormzjl.icheme.science.plant.column.Refusal.CLOSED.text();
        var existing=column(request.master());
        if(existing!=null&&existing.running())return com.wormzjl.icheme.science.plant.column.Refusal.ALREADY_RUNNING.text();
        var valves=new HashSet<Long>();for(var s:request.spots())valves.add(s.valve());
        java.util.function.Function<PhysicalFluidTopology.Position,WorldTopologyLedger.Registration> at=p->registry.at(p).orElse(null);
        var inside=new LinkedHashMap<Long,WorldTopologyLedger.Registration>();var queue=new ArrayDeque<WorldTopologyLedger.Registration>();
        for(var nozzle:request.nozzles()) {
            var r=at.apply(nozzle);if(r==null)return com.wormzjl.icheme.science.plant.column.Refusal.NOZZLE_UNREGISTERED.text();
            if(!valves.contains(r.device().id())&&inside.putIfAbsent(r.device().id(),r)==null)queue.add(r);
        }
        while(!queue.isEmpty()) {
            var r=queue.removeFirst();var d=r.device();
            if(d.fixed())return com.wormzjl.icheme.science.plant.column.Refusal.FIXED_INSIDE.text();
            if(d.suspended()||d.held()||d.port()||topology.pending(d.id()))return com.wormzjl.icheme.science.plant.column.Refusal.HELD_INSIDE.text();
            if(inside.size()>COLUMN_LIMIT)return com.wormzjl.icheme.science.plant.column.Refusal.TOO_MANY_DEVICES.text(COLUMN_LIMIT);
            for(var contact:d.contacts()) {
                var next=PhysicalFluidTopology.across(at,WorldTopologyLedger.Registration::device,d,contact.cell(),contact.direction());
                if(next==null||valves.contains(next.device().id())||!d.joins(next.device(),contact.cell(),contact.direction()))continue;
                if(inside.putIfAbsent(next.device().id(),next)==null)queue.add(next);
            }
        }
        if(sharePlace(request.spots()))return com.wormzjl.icheme.science.plant.column.Refusal.SHARED_PLACE.text();
        for(var s:request.spots()) {
            var valve=registrations().get(s.valve());
            if(valve==null||inside.containsKey(s.valve()))return com.wormzjl.icheme.science.plant.column.Refusal.VALVE_MISSING.text();
            var taken=at.apply(s.cell().withLane(PhysicalFluidTopology.PORT_LANE));
            if(taken!=null&&!(existing!=null&&taken.device().id()==existing.vessel()))return com.wormzjl.icheme.science.plant.column.Refusal.PLACE_TAKEN.text();
        }
        long unit=existing!=null?existing.id():topology.reserve(1);long first=topology.nextIdentity();
        var edits=new ArrayList<WorldTopologyLedger.Edit>();var stations=new ArrayList<ColumnUnit.Station>();
        int m=model.componentCount();var nitrogen=FluidDeviceSpec.nitrogen(catalog).composition();
        for(var r:inside.values())edits.add(new WorldTopologyLedger.Edit(r.device().id(),new WorldTopologyLedger.Registration(r.device().withSuspendedBy(unit),r.spec(),Math.addExact(r.revision(),1))));
        long id=first;
        // The gas inlet and the treated gas of a column with a gas space are its vessel's two nozzles; their stations keep their accounts and have no port of their own.
        PortSpot gas=null,top=null;long vessel=existing==null?0:existing.vessel();
        if(request.gasSpace()!=null)for(var s:request.spots()) {
            if(s.port()==com.wormzjl.icheme.science.plant.column.Port.FEED&&s.index()==0)gas=s;
            if(s.port()==com.wormzjl.icheme.science.plant.column.Port.OFF_GAS&&s.index()==0)top=s;
        }
        if(gas!=null&&top!=null) {
            var kept=vessel==0?null:registrations().get(vessel);if(kept==null)vessel=id++;
            edits.add(new WorldTopologyLedger.Edit(vessel,gasSpace(vessel,request.gasSpace(),gas,top,registrations().get(gas.valve()).device().geometry(),nitrogen,kept)));
        }
        for(var s:request.spots()) {
            if(gas!=null&&top!=null&&(s==gas||s==top)) {
                var kept=existing==null?null:existing.station(s.port(),s.index());
                stations.add(kept==null?new ColumnUnit.Station(s.port(),s.index(),0,s.valve(),com.wormzjl.icheme.science.plant.column.ColumnCycle.Account.empty(m)):new ColumnUnit.Station(s.port(),s.index(),0,s.valve(),kept.account(),kept.solids(),kept.tags()));
                continue;
            }
            var cell=s.cell().withLane(PhysicalFluidTopology.PORT_LANE);var valve=registrations().get(s.valve()).device();
            var kind=s.port().inlet()?TopologyCompiler.Kind.VOID:TopologyCompiler.Kind.GENERATOR;
            var device=PhysicalFluidTopology.Device.builder(id,cell,kind,s.toward(),valve.geometry(),new com.wormzjl.icheme.science.fluid.network.FlowControl.Passive())
                    .ports(List.of(new PhysicalFluidTopology.Port(cell,s.toward(),com.wormzjl.icheme.science.fluid.network.PassiveNetwork.PhasePort.BULK))).build();
            edits.add(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(device,new FluidDeviceSpec(1,s.temperature(),s.pressure(),nitrogen),0)));
            var kept=existing==null?null:existing.station(s.port(),s.index());
            stations.add(kept==null?new ColumnUnit.Station(s.port(),s.index(),id,s.valve(),com.wormzjl.icheme.science.plant.column.ColumnCycle.Account.empty(m)):new ColumnUnit.Station(s.port(),s.index(),id,s.valve(),kept.account(),kept.solids()));
            id++;
        }
        // Stations a stopped column kept and this start no longer has (the design lost a port) keep their accounts, with no port.
        if(existing!=null)stations.addAll(existing.lost(stations));
        // The condenser's water sides: of each shell's two sides, the one outside the column, partnered with one inside (C6b);
        // one a shell in parallel (S3b).
        var water=utilitySides(request.condenser(),inside);
        if(water.size()>ColumnUnit.MAXIMUM_CONDENSERS)return com.wormzjl.icheme.science.plant.column.Refusal.TOO_MANY_SHELLS.text(ColumnUnit.MAXIMUM_CONDENSERS);
        // The reboiler's and each pumparound cooler's utility sides, by the same rule (W4): a duty with none stays free.
        var reboiler=utilitySides(request.reboiler(),inside);var pumparounds=new ArrayList<List<Long>>();
        for(var sides:request.pumparounds())pumparounds.add(utilitySides(sides,inside));
        if(reboiler.size()>ColumnUnit.MAXIMUM_CONDENSERS)return com.wormzjl.icheme.science.plant.column.Refusal.TOO_MANY_UTILITY_UNITS.text("reboiler",ColumnUnit.MAXIMUM_CONDENSERS);
        for(int j=0;j<pumparounds.size();j++)if(pumparounds.get(j).size()>ColumnUnit.MAXIMUM_CONDENSERS)return com.wormzjl.icheme.science.plant.column.Refusal.TOO_MANY_UTILITY_UNITS.text("pumparound "+(j+1)+" cooler",ColumnUnit.MAXIMUM_CONDENSERS);
        var utilities=new ColumnUnit.Utilities(reboiler,pumparounds);
        // A restart keeps the set points the player applied while they fit the design's ports (C7); else the design's.
        var setpoints=existing!=null&&compatible(existing.setpoints(),request.setpoints())?existing.setpoints():request.setpoints();
        // The powered members it holds (W5): a member outside the column is not its own.
        var asked=request.members();
        var products=asked.products().stream().filter(p->!held(p.movers(),inside).isEmpty()).map(p->new ColumnUnit.ProductPump(p.port(),p.index(),held(p.movers(),inside))).toList();
        var members=new ColumnUnit.Members(held(asked.fans(),inside),held(asked.reflux(),inside),asked.pumparounds().stream().map(p->held(p,inside)).toList(),products);
        // While machines need power, a member pump with no driver at all cannot start (W5, stage 4 step 4: the owner may veto it).
        String undriven=electric.settings().needPower()?new ColumnPower(topology,electric,shafts).undriven(members):null;
        if(undriven!=null)return com.wormzjl.icheme.science.plant.column.Refusal.NO_DRIVER.text(undriven);
        var running=new ColumnUnit(unit,request.master(),true,setpoints,stations,existing!=null?existing.totals():ColumnUnit.Totals.empty(m),water,null,false,request.airSurface(),utilities,members,
                existing!=null?existing.trayFouling():0,existing!=null?existing.wallLoss():0,request.material(),vessel);
        var was=existing;topology.column(running);
        try{submit(edits,id);}catch(IllegalArgumentException|IllegalStateException refused){if(was!=null)topology.column(was);else{topology.column(ColumnOperation.explicit(topology.column(unit),model.tagModel()));topology.removeColumn(unit);}return com.wormzjl.icheme.science.plant.column.Refusal.PORTS_DO_NOT_FIT.text(refused.getMessage());}
        columns.refresh();
        IChemE.LOGGER.info("column status=STARTED master={},{},{} unit={} held={} ports={}",request.master().x(),request.master().y(),request.master().z(),unit,inside.size(),stations.size());
        return null;
    }
    /**
     * Of {@code sides} (a member's registered heat sides, every unit's), those outside the column whose heat partner it holds
     * ({@code inside}), once each: a condenser's water sides (C6b, S3b), a reboiler's or pumparound cooler's utility sides (W4).
     */
    private List<Long> utilitySides(List<Long> sides,Map<Long,WorldTopologyLedger.Registration> inside) {
        var out=new ArrayList<Long>();
        for(long side:sides){var r=registrations().get(side);if(r!=null&&!inside.containsKey(side)&&r.device().heat()!=null&&inside.containsKey(r.device().heat().partner())&&!out.contains(side))out.add(side);}
        return out;
    }
    /** Of {@code members}, those the column holds ({@code inside}), once each. */
    private static List<Long> held(List<Long> members,Map<Long,WorldTopologyLedger.Registration> inside) {
        var out=new ArrayList<Long>();for(long id:members)if(inside.containsKey(id)&&!out.contains(id))out.add(id);
        return out;
    }
    /**
     * The registration of gas space {@code id} between the inside cells of its gas valve ({@code gas}) and its treated gas's ({@code top}). What a vessel is placed with is
     * stated once: over {@code kept}, a stopped column's, it keeps what it holds, in the size the column has now.
     */
    static WorldTopologyLedger.Registration gasSpace(long id,GasSpace space,PortSpot gas,PortSpot top,PipeResistance.Geometry nozzle,double[] nitrogen,@org.jetbrains.annotations.Nullable WorldTopologyLedger.Registration kept) {
        var bottom=gas.cell().withLane(PhysicalFluidTopology.PORT_LANE);
        var device=PhysicalFluidTopology.Device.builder(id,bottom,TopologyCompiler.Kind.RESERVOIR,gas.toward(),nozzle,new com.wormzjl.icheme.science.fluid.network.FlowControl.Passive())
                .ports(List.of(new PhysicalFluidTopology.Port(bottom,gas.toward(),com.wormzjl.icheme.science.fluid.network.PassiveNetwork.PhasePort.BULK),
                        new PhysicalFluidTopology.Port(top.cell().withLane(PhysicalFluidTopology.PORT_LANE),top.toward(),com.wormzjl.icheme.science.fluid.network.PassiveNetwork.PhasePort.VAPOR))).build();
        var built=kept==null?new FluidDeviceSpec(1,298.15,com.wormzjl.icheme.science.fluid.solver.PhaseLayout.AMBIENT_PRESSURE,nitrogen):kept.spec();
        var spec=new FluidDeviceSpec(space.volume(),built.temperature(),built.pressure(),built.composition(),built.solids(),space.height(),false);
        return kept==null?new WorldTopologyLedger.Registration(device,spec,0,space.charge()):new WorldTopologyLedger.Registration(device,spec,Math.addExact(kept.revision(),1));
    }
    /** Whether two of {@code spots} stand inside one cell: two boundary valves on one inside cell have one place for a port. */
    static boolean sharePlace(List<PortSpot> spots) {
        var places=new HashSet<PhysicalFluidTopology.Position>();
        for(var s:spots)if(!places.add(s.cell()))return true;
        return false;
    }
    /** Whether set points {@code a} fit the design {@code b} was taken from: its rate and as many steam inlets, draws and pumparounds. */
    static boolean compatible(com.wormzjl.icheme.science.plant.column.Setpoints a,com.wormzjl.icheme.science.plant.column.Setpoints b) {
        return a.designFeedRate()==b.designFeedRate()&&a.steamPerFeed().length==b.steamPerFeed().length&&a.drawsPerFeed().length==b.drawsPerFeed().length
                &&a.pumparoundsPerFeed().length==b.pumparoundsPerFeed().length&&(a.reboilerPerFeed()==0)==(b.reboilerPerFeed()==0)&&a.absorber()==b.absorber();
    }
    /** Whether the unit at this position accepts the proposed setpoints. Reads only its existing design and facts. */
    public boolean columnSetpointsFit(PhysicalFluidTopology.Position master, Setpoints value) {
        owned();
        var unit = column(master);
        return unit == null || compatible(unit.setpoints(), value);
    }
    /**
     * The set points {@code value} for the column at {@code master} (C7, plan section 13): a fact of its unit, the next cycle
     * reads them and a changed ratio solves. A column that never ran gets a stopped unit with no stations on them (W7), whose
     * set points its first Start keeps while they fit. Returns null, or why not: the values do not fit its design. The feed
     * rate stays at most the design rate (owner Q8).
     */
    public @org.jetbrains.annotations.Nullable String editColumn(PhysicalFluidTopology.Position master,com.wormzjl.icheme.science.plant.column.Setpoints value) {
        owned();if(closed)return "the fluid world is closed";
        var u=column(master);
        if(u==null) {
            var stopped=new ColumnUnit(topology.reserve(1),master,false,value,List.of(),ColumnUnit.Totals.empty(model.componentCount()));
            topology.column(stopped);
            IChemE.LOGGER.info("column status=SETPOINTS master={},{},{} unit={} stopped",master.x(),master.y(),master.z(),stopped.id());
            return null;
        }
        if(!compatible(u.setpoints(),value))return "the set points do not fit the column's design";
        topology.column(u.withSetpoints(value));columns.edited(u.id());
        IChemE.LOGGER.info("column status=SETPOINTS master={},{},{} unit={}",master.x(),master.y(),master.z(),u.id());
        return null;
    }
    /** The Operation tab's view of the column at {@code master} (C7): cached cycle data, no solve; null where it has no unit. */
    public com.wormzjl.icheme.science.plant.column.OperationView columnView(PhysicalFluidTopology.Position master) {
        owned();var u=column(master);if(u==null)return null;
        var shape=SavedEquipment.at(this,master);
        var trays=shape==null?null:shape.trays();
        var point=trays==null?null:trays.operating();
        var condensate=trays==null||trays.components()==null?com.wormzjl.icheme.science.equipment.Condensate.PARTED:trays.components().condensate();
        var view=columns.view(u.id(),topology.onlineTick(),point,shape==null?0:shape.diameter());
        if(view!=null)view=view.withCondensate(condensate);
        if(view!=null&&controls!=null)view=view.withHeld(controls.columnHeld(u.id(),u.setpoints()));
        return view==null||contentsAxis==null?view:view.withContents(columns.contents(u.id(),contentsAxis));
    }

    /** The accepted transport across each end of the condenser utility, with parallel flow rates pooled. */
    public List<OperationView.Composition> columnCondenserWater(List<Long> sides) {
        owned();
        var coordinator=runtime.coordinator();
        var inlet=new CondenserEnd(OperationView.CompositionKind.CONDENSER_WATER_IN);
        var outlet=new CondenserEnd(OperationView.CompositionKind.CONDENSER_WATER_OUT);
        if(sides.isEmpty())return List.of(inlet.unavailable(),outlet.unavailable());
        for(long side:sides) {
            Long owner=registry.owner(side);
            if(owner==null)return List.of(inlet.unavailable(),outlet.unavailable());
            var result=coordinator.lastResult(owner).orElse(null);
            if(result==null||!(result.advancedSeconds()>0))return List.of(inlet.unavailable(),outlet.unavailable());
            long passageId=PhysicalFluidTopology.sideIdentity(side);
            var passage=result.graph().pipes().stream().filter(pipe->pipe.id()==passageId).findFirst().orElse(null);
            if(passage==null)return List.of(inlet.unavailable(),outlet.unavailable());
            var flow=ColumnOperation.bookedTransfer(result,passageId,true);
            if(flow==null)return List.of(inlet.unavailable(),outlet.unavailable());
            if(!(flow.massKg()>0))continue;
            var local=coordinator.model(owner);
            inlet.add(result,local,passage.first(),passageId,true);
            outlet.add(result,local,passage.second(),passageId,false);
        }
        return List.of(inlet.reading(),outlet.reading());
    }

    private final class CondenserEnd {
        private final OperationView.CompositionKind kind;
        private final double[][] rates=new double[3][componentNames.size()];
        private boolean sampled,missing;
        private double temperature=Double.NaN,pressure=Double.NaN;

        private CondenserEnd(OperationView.CompositionKind kind) {
            this.kind=kind;
        }

        private void add(PassiveIntervalSolver.Result result,FluidThermodynamics local,int node,long passage,boolean entering) {
            var graph=result.graph();
            var state=graph.reservoirs().get(node).state();
            boolean moved=false;
            for(var pipe:graph.pipes()) {
                if(pipe.id()==passage||pipe.first()!=node&&pipe.second()!=node)continue;
                boolean forward=(pipe.second()==node)==entering;
                var stream=ColumnOperation.bookedTransfer(result,pipe.id(),forward);
                if(stream==null||!(stream.massKg()>0))continue;
                var phases=stream.phaseMoles();
                boolean fluid=false;
                for(int p=0;p<phases.length;p++) {
                    // An island may be on a smaller component axis than the global model.
                    var amounts=IslandSets.amounts(phases[p],local,model);
                    for(int c=0;c<amounts.length;c++) {
                        rates[p][c]+=amounts[c]/result.advancedSeconds();
                        fluid|=amounts[c]>0;
                    }
                }
                if(!fluid)continue;
                moved=true;
                var observation=ColumnOperation.flowingObservation(result,pipe.id(),forward);
                double t=observation==null?Double.NaN:state.temperature();
                double p=observation==null?Double.NaN:state.pressure();
                temperature=!sampled||temperature==t?t:Double.NaN;
                pressure=!sampled||pressure==p?p:Double.NaN;
                sampled=true;
            }
            missing|=!moved;
        }

        private OperationView.Composition reading() {
            if(missing)return unavailable();
            // Parallel sides already contribute mol/s, each from its own accepted interval.
            return ColumnOperation.transferredComposition(kind,0,componentNames,model.molecularWeights(),rates,temperature,pressure,1);
        }

        private OperationView.Composition unavailable() {
            return new OperationView.Composition(kind,0,List.of());
        }
    }

    public record ColumnEjector(OperationView.Ejector reading,OperationView.Composition motive) {}

    /** The installed steam ejector's readings and motive composition from its island's last accepted interval. */
    public @org.jetbrains.annotations.Nullable ColumnEjector columnEjector(long id) {
        owned();
        var coordinator=runtime.coordinator();Long owner=registry.owner(id);
        if(owner==null)return null;
        var result=coordinator.lastResult(owner).orElse(null);
        if(result==null)return null;
        long mover=PhysicalFluidTopology.ejectorIdentity(id),nozzle=PhysicalFluidTopology.motiveIdentity(id);
        double suction=Double.NaN,discharge=Double.NaN,motive=Double.NaN;
        for(var observation:result.observations()) {
            if(observation.pipe()==mover) {
                suction=observation.firstPressure();
                discharge=observation.secondPressure();
            } else if(observation.pipe()==nozzle)motive=observation.firstPressure();
        }
        double massRate=Double.NaN,molarRate=Double.NaN;
        var composition=new OperationView.Composition(OperationView.CompositionKind.EJECTOR_MOTIVE,0,List.of());
        var steam=ColumnOperation.bookedTransfer(result,nozzle,true);
        if(steam!=null&&result.advancedSeconds()>0) {
            var local=coordinator.model(owner);var moles=steam.componentMoles();
            massRate=steam.massKg()/result.advancedSeconds();
            molarRate=Arrays.stream(moles).sum()/result.advancedSeconds();
            var observation=ColumnOperation.flowingObservation(result,nozzle,true);
            composition=ColumnOperation.transferredComposition(OperationView.CompositionKind.EJECTOR_MOTIVE,0,
                    local.components(),local.molecularWeights(),steam.phaseMoles(),
                    observation==null?Double.NaN:observation.temperature(),observation==null?Double.NaN:observation.firstPressure(),
                    result.advancedSeconds());
        }
        return new ColumnEjector(new OperationView.Ejector(suction,discharge,motive,massRate,molarRate),composition);
    }
    /**
     * The column unit a control loop with output {@code output} plans the feed of (W6.3): the unit at {@code master} (the
     * output is that column's host), else the running unit whose feed boundary valve {@code output} is; 0 for none.
     */
    public long columnLoop(long output,@org.jetbrains.annotations.Nullable PhysicalFluidTopology.Position master){
        owned();
        if(master!=null){var u=column(master);return u==null?0:u.id();}
        for(var u:topology.columns().values())if(u.running()){var s=u.station(com.wormzjl.icheme.science.plant.column.Port.FEED,0);if(s!=null&&s.device()!=0&&s.valve()==output)return u.id();}
        return 0;
    }
    /** Whether a running column works shaft unit {@code unit}'s train: a pump of its members turns on it (brief 8). */
    public boolean columnTrain(long unit){
        owned();for(var c:topology.columns().values())if(c.running()){for(long p:c.members().pumps())if(shafts.sameTrain(unit,p))return true;}
        return false;
    }
    /** Whether a running column works {@code valve}: the one before a port of its own. The two gas valves of an absorber stand before its gas space, a vessel, and are the player's. */
    public boolean columnBoundary(long valve){
        owned();for(var u:topology.columns().values())if(u.running())for(var s:u.stations())if(s.device()!=0&&s.valve()==valve)return true;
        return false;
    }
    /** The molar mass column unit {@code unit}'s feed inlet meters by, kg/mol, or NaN (W6.3). */
    public double columnFeedMolarMass(long unit){owned();return columns.feedMolarMass(unit);}
    /** The feed rate to plan so that column unit {@code unit}'s feed valve passes {@code asked} mol/s, or NaN (ColumnOperation.feedPlan). */
    public double columnFeedPlan(long unit,double asked){owned();return columns.feedPlan(unit,asked);}
    /** The feed boundary valve of column unit {@code unit}, or 0 (W6.3). */
    public long columnFeedValve(long unit){owned();var u=topology.column(unit);var s=u==null?null:u.station(com.wormzjl.icheme.science.plant.column.Port.FEED,0);return s==null?0:s.valve();}
    /** The alarms of the column at {@code master} (W6.1): a read of its run's last conditions; none where it does not run. */
    public java.util.Set<EquipmentAlarm> columnAlarms(PhysicalFluidTopology.Position master){owned();var u=column(master);return u==null?java.util.Set.of():EquipmentAlarm.column(columns.conditions(u.id()));}
    public record ColumnInstrument(double value,long tick,com.wormzjl.icheme.runtime.instrument.Instrument.Availability availability) {}
    public ColumnInstrument columnInstrument(PhysicalFluidTopology.Position master,String role,com.wormzjl.icheme.runtime.instrument.Sensor.Kind kind){owned();var u=column(master);var sample=u==null?null:columns.instrument(u.id(),role,kind);return sample==null?null:new ColumnInstrument(sample.value(),sample.tick(),com.wormzjl.icheme.runtime.instrument.Instrument.Availability.AVAILABLE);}
    /** Stops column unit {@code unit} (plan 4.1), one queued ledger event: its held devices are released as they are and its
     * ports leave. Every account stays with the unit. Nothing when it is not running. */
    public void stopColumn(long unit) {
        owned();if(closed)return;columns.stop(unit,false,edits->submit(edits,topology.nextIdentity()));
    }

    /** Admits an authorized operator action for the scheduled column drain. */
    public boolean queueColumnAction(PhysicalFluidTopology.Position master, ColumnOperatorQueue.Action kind, Runnable action) {
        owned();
        return !closed && columnActions.offer(master, kind, action);
    }

    public boolean queueColumnAction(PhysicalFluidTopology.Position master, ColumnOperatorQueue.Action kind, java.util.function.Consumer<Runnable> dispatch) {
        owned();
        return !closed && columnActions.offer(master, kind, dispatch);
    }

    public boolean queueColumnSwitch(PhysicalFluidTopology.Position master, ColumnOperatorQueue.Action kind, ColumnOperatorQueue.RunSwitch request) {
        owned();
        return !closed && columnActions.offerRunSwitch(master, kind, request);
    }

    public <T> boolean queueColumnSettings(PhysicalFluidTopology.Position master, ColumnOperatorQueue.Batch<T> batch, T request) {
        owned();
        return !closed && columnActions.offer(master, ColumnOperatorQueue.Action.APPLY, batch, request);
    }

    public boolean queueDeviceCommand(long device, java.util.function.Consumer<Runnable> dispatch) {
        owned();
        var target = deviceCommandTarget(device);
        return target != null && queueColumnAction(target, ColumnOperatorQueue.Action.APPLY, dispatch);
    }

    public <T> boolean queueDeviceSettings(long device, ColumnOperatorQueue.Batch<T> batch, T request) {
        owned();
        var target = deviceCommandTarget(device);
        return target != null && queueColumnSettings(target, batch, request);
    }

    private PhysicalFluidTopology.Position deviceCommandTarget(long device) {
        var record = registrations().get(device);
        if (record == null) return null;
        var heat = record.device().heat();
        if (heat != null && heat.partner() > 0 && heat.partner() < device) {
            var partner = registrations().get(heat.partner());
            if (partner != null) record = partner;
        }
        return record.device().position();
    }

    public void afterDeviceEvent(@org.jetbrains.annotations.Nullable WorldTopologyLedger.Event event, Runnable reply) {
        owned();
        if (event == null) reply.run();
        else afterOperatorEvents(Set.of(event.id()), reply);
    }

    /** Start and Stop add or remove the station ports. Those ledger events must commit before another action can run. */
    public void afterColumnTransition(PhysicalFluidTopology.Position master, Runnable reply) {
        owned();
        var unit = column(master);
        if (unit == null) {
            reply.run();
            return;
        }
        var ports = new HashSet<Long>();
        for (var station : unit.stations()) if (station.device() != 0) ports.add(station.device());
        if (unit.vessel() != 0) ports.add(unit.vessel());
        var events = new HashSet<UUID>();
        for (var event : topology.events()) {
            if (!Collections.disjoint(event.touched(), ports)) events.add(event.id());
        }
        afterOperatorEvents(events, reply);
    }

    private void afterOperatorEvents(Set<UUID> events, Runnable reply) {
        if (events.isEmpty()) reply.run();
        else operatorCompletions.add(new OperatorCompletion(events, reply));
    }

    private void finishOperatorEvents() {
        if (operatorCompletions.isEmpty()) return;
        var pending = new HashSet<UUID>();
        for (var event : topology.events()) pending.add(event.id());
        var finished = new ArrayList<Runnable>();
        operatorCompletions.removeIf(completion -> {
            if (!Collections.disjoint(completion.events(), pending)) return false;
            finished.add(completion.reply());
            return true;
        });
        finished.forEach(Runnable::run);
    }

    /** Stages process feedback from a completed action for the next scheduled publication. */
    public void publishOperatorReply(Runnable reply) {
        owned();
        operatorReplies.addLast(reply);
    }
    /**
     * The calculator input of the design of the column at {@code master}, as built (its shell's diameter), or null where it
     * has no saved operating point its service runs on. Legacy shell data is read without loading the chunk.
     */
    private com.wormzjl.icheme.science.column.v3.V3ColumnInput columnDesign(PhysicalFluidTopology.Position master) {
        return com.wormzjl.icheme.science.plant.column.ColumnPoint.of(SavedEquipment.at(this,master)).input();
    }
    private com.wormzjl.icheme.science.equipment.ColumnComponents.Condenser columnCondenser(PhysicalFluidTopology.Position master) {
        return SavedEquipment.columnCondenser(SavedEquipment.at(this,master));
    }
    /** The column at {@code master} is gone (plan section 12): it stops, and its accounts leave the world, booked as destroyed. */
    public void columnRemoved(PhysicalFluidTopology.Position master) {
        owned();var u=column(master);if(u==null)return;
        columns.stop(u.id(),true,edits->submit(edits,topology.nextIdentity()));data.setDirty();
    }
    /** The most pipes one pipeline-tool action changes; a longer line is refused whole. */
    public static final int LINE_LIMIT=4096;
    /** A paint request refused before changing any device or rack lane. */
    public static final int PAINT_REFUSED = -2;

    /**
     * Repaints the pipe or rack lane under a tool hit, or the same physical run a line resize follows.
     * A running column can own the flow through a pipe while its finish remains editable.
     * Returns the number selected (including pipes already painted), zero on a miss, -1 above {@link #LINE_LIMIT},
     * or {@link #PAINT_REFUSED} if a target cannot be edited or its loaded copy and registration disagree.
     */
    public int repaintPipe(ServerPlayer player, BlockPos at, Direction face, Vec3 hit, ItemStack tool,
                           boolean wholeLine, int primary, int secondary) {
        owned();
        if (closed || player.server != server || !player.mayBuild() || player.isSpectator()
                || !Paint.line(primary) || !Paint.line(secondary) || !LinePlacement.editable(player, at)
                || !player.mayUseItemAt(at, face, tool)) return PAINT_REFUSED;
        var level = player.serverLevel();
        var local = new Vec3(Math.clamp(hit.x - at.getX(), 0, 1), Math.clamp(hit.y - at.getY(), 0, 1),
                Math.clamp(hit.z - at.getZ(), 0, 1));
        var target = PipeRackBlockEntity.target(level, new LineTarget(null, at, face, local, 0));
        at = target.clicked();
        face = target.face();
        if (!LinePlacement.editable(player, at) || !player.mayUseItemAt(at, face, tool)) return PAINT_REFUSED;
        var position = Positions.of(level, at);
        long identity;
        var clicked = level.getBlockEntity(at);
        if (clicked instanceof FluidDeviceBlockEntity pipe && pipe.getBlockState().getBlock() instanceof FluidDeviceBlock block
                && block.kind() == TopologyCompiler.Kind.PIPE) {
            identity = pipe.fluidIdentity();
        } else if (clicked instanceof PipeRackBlockEntity rack && rack.getBlockState().getBlock() instanceof PipeRackBlock) {
            PipeRackBlockEntity.Lane lane;
            if (target.lane() > 0) {
                lane = rack.lanes().stream().filter(candidate -> candidate.option() + 1 == target.lane()).findFirst().orElse(null);
                if (lane == null) return PAINT_REFUSED;
            } else {
                var pick = rack.pick(local.x, local.y, local.z);
                if (pick.lane() < 0) return 0;
                lane = rack.lanes().get(pick.lane());
            }
            position = new PhysicalFluidTopology.Position(position.dimension(), at.getX(), at.getY(), at.getZ(), lane.option() + 1);
            identity = lane.identity();
        } else return 0;
        var start = topology.latestAt(position);
        if (start == null || start.device().id() != identity || start.device().kind() != TopologyCompiler.Kind.PIPE)
            return PAINT_REFUSED;
        var line = wholeLine ? PhysicalFluidTopology.line(p -> {
            var record = topology.latestAt(p);
            return record == null ? null : record.device();
        }, start.device(), LINE_LIMIT) : List.of(start.device());
        if (line == null) return -1;

        var pipes = new ArrayList<FluidDeviceBlockEntity>();
        var racks = new LinkedHashMap<PipeRackBlockEntity, Set<Long>>();
        for (var device : line) {
            var pos = device.position();
            var cell = new BlockPos(pos.x(), pos.y(), pos.z());
            if (device.held() || !LinePlacement.editable(player, cell)
                    || !player.mayUseItemAt(cell, face, tool)) return PAINT_REFUSED;
            int seam = RackGeometry.seamSide(pos.lane() - 1);
            if (seam >= 0) {
                var flank = cell.relative(Direction.values()[seam]);
                if (!LinePlacement.editable(player, flank) || !player.mayUseItemAt(flank, face, tool))
                    return PAINT_REFUSED;
            }
            var copy = level.getBlockEntity(cell);
            if (copy instanceof FluidDeviceBlockEntity pipe && !pipe.isRemoved() && pipe.fluidIdentity() == device.id()
                    && pipe.getBlockState().getBlock() instanceof FluidDeviceBlock && pipe.standsFor(device)) {
                pipes.add(pipe);
            } else if (copy instanceof PipeRackBlockEntity rack && !rack.isRemoved() && pos.lane() > 0 && !device.port()
                    && rack.getBlockState().getBlock() instanceof PipeRackBlock
                    && rack.lanes().stream().anyMatch(lane -> lane.identity() == device.id() && lane.option() + 1 == pos.lane())) {
                var frame = topology.rack(device.id());
                if (frame != null && !frame.equals(PipeRackBlock.frame(rack.getBlockState()))) return PAINT_REFUSED;
                racks.computeIfAbsent(rack, ignored -> new HashSet<>()).add(device.id());
            } else return PAINT_REFUSED;
        }

        var paint = new WorldTopologyLedger.LinePaint(primary, secondary);
        var saved = paint.bare() ? null : paint;
        boolean changed = false;
        for (var device : line) {
            if (Objects.equals(topology.paint(device.id()), saved)) continue;
            topology.paint(device.id(), saved);
            changed = true;
        }
        if (changed) data.setDirty();
        for (var pipe : pipes) pipe.applyLinePaint(paint);
        racks.forEach((rack, lanes) -> rack.applyLinePaint(lanes, paint));
        return line.size();
    }

    /** Resizes the pipe line through pipe {@code id} as one event: see {@link PhysicalRegistry#resizeLine}. */
    public int resizeLine(long id,double diameter,java.util.function.ToDoubleFunction<PhysicalFluidTopology.Device> largest) {
        return resizeLine(id,diameter,largest,(event,pipes,stepped)->{});
    }

    public int resizeLine(long id,double diameter,java.util.function.ToDoubleFunction<PhysicalFluidTopology.Device> largest,
            PhysicalRegistry.Resized queued) {
        owned();
        return registry.resizeLine(id,diameter,LINE_LIMIT,largest,queued);
    }
    /** Installs against the projected revision, retaining pending diameter/configuration edits. */
    public boolean installPipeCutoff(long id,PhysicalFluidTopology.Direction facing) {
        owned();return registry.installPipeCutoff(id,facing);
    }
    public boolean installPipeValve(long id,PhysicalFluidTopology.Direction facing,PhysicalFluidTopology.Cutoff kind) {
        owned();return registry.installPipeValve(id,facing,kind);
    }
    public boolean installPipeMover(long id,PhysicalFluidTopology.Direction facing,TopologyCompiler.Kind kind){owned();return registry.installPipeMover(id,facing,kind);}
    public boolean installPipeFilter(long id,PhysicalFluidTopology.Direction facing){owned();return registry.installPipeFilter(id,facing);}
    public boolean installPipePressureValve(long id,PhysicalFluidTopology.Direction facing) {
        owned();return registry.installPipePressureValve(id,facing);
    }
    // Batch 2026-11-15-fluid-interfaces, pipe fittings (W6, W7).
    /** A restriction orifice plate of bore ratio {@code beta} on pipe {@code id}: see {@link PhysicalRegistry#installPipeOrifice}. */
    public boolean installPipeOrifice(long id,PhysicalFluidTopology.Direction facing,double beta){owned();return registry.installPipeOrifice(id,facing,beta);}
    /** An automated shutoff valve on pipe {@code id}, open: see {@link PhysicalRegistry#installPipeActuatedValve}. */
    public boolean installPipeActuatedValve(long id,PhysicalFluidTopology.Direction facing){owned();return registry.installPipeActuatedValve(id,facing);}
    /**
     * Opens or closes automated shutoff valve {@code id} by hand, one queued edit; its flow answers at the commit. Null, or
     * the translation key of why not: an enabled loop holds it as its output ({@link com.wormzjl.icheme.runtime.control.ControlFacts#loopHolds}).
     */
    public String toggleActuatedValve(long id){
        owned();if(controlFacts.loopHolds(id))return "message.icheme.automated_shutoff_valve.held";
        return registry.toggleActuatedValve(id)?null:"message.icheme.automated_shutoff_valve.missing";
    }
    /** Whether automated shutoff valve {@code id} stands open by hand, as queued (its mass target above 0). */
    public boolean actuatedValveOpen(long id){owned();var r=registrations().get(id);return r!=null&&r.device().control() instanceof com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve v&&v.onOffValve()&&v.massTarget()>0;}
    /** Marks check valve {@code id} a unit boundary or takes the mark off, one queued edit on what is queued for it ({@link CheckCut#mark}); its event, or null where nothing changes. */
    public WorldTopologyLedger.Event unitBoundary(long id,boolean boundary) {
        owned();var edit=checks.mark(id,boundary);return edit==null?null:submit(List.of(edit),topology.nextIdentity());
    }
    /** Rapid clicks toggle the latest queued value, never the older drawn lever. */
    public void togglePipeCutoff(long id) {
        owned();registry.togglePipeCutoff(id);
    }
    /**
     * Sets diverter valve {@code id} to outlet {@code outlet} (0 straight through, 1 and 2 beside it; batch
     * 2026-11-09-batch-distiller): a fact, one queued edit of its joints; its island recompiles on the engine's schedule.
     * Null, or why not.
     */
    public @org.jetbrains.annotations.Nullable String divert(long id,int outlet) {
        return divert(id, outlet, event -> {});
    }
    public @org.jetbrains.annotations.Nullable String divert(long id,int outlet,java.util.function.Consumer<WorldTopologyLedger.Event> queued) {
        owned();
        return closed ? "the fluid world is closed" : placement.divert(id,outlet,queued);
    }
    /** The open outlet of diverter valve {@code id} (0 to 2), or -1 for none. */
    public int diverterOutlet(long id){owned();return placement.diverterOutlet(id);}
    /** Reading committed static configuration never advances or materialises process state. */
    public Optional<PhysicalFluidTopology.Device> committedDevice(long id){owned();var record=topology.active().get(id);return record==null?Optional.empty():Optional.of(record.device());}
    public void ruptureChunkTicket(String dimension,long chunk,boolean becomingFull) {
        owned();chunks.ruptureTicket(dimension,chunk,becomingFull);
    }
    /** A previously ruptured standalone block still awaiting durable removal from its chunk. */
    public boolean hasRuptureAt(PhysicalFluidTopology.Position position) {
        owned();
        return !topology.rupturesAt(position).isEmpty() && registry.at(position).isEmpty();
    }

    public boolean wasRuptured(PhysicalFluidTopology.Position position,long id) {
        owned();return topology.rupturesAt(position).contains(id);
    }

    /** Remove this exact registered standalone device once. The pending cell removal shares its topology checkpoint. */
    public boolean removeRupturedDevice(PhysicalFluidTopology.Position position,long id) {
        owned();
        var record=registry.at(position).orElse(null);
        if(closed||record==null||record.device().id()!=id||!record.device().position().equals(position)
                ||position.lane()!=0||record.device().port()||!record.device().ports().isEmpty())return false;
        placement.remove(id,true);
        topology.rupture(position,id);
        chunks.indexRupture(position);
        data.setDirty();
        return true;
    }

    public void remove(long id){owned();placement.remove(id);}
    /**
     * Holds registration {@code id}, or releases it (decision S11, REGISTRY_FIRST_PLAN.md 4.1): held, it keeps what it holds
     * and joins nothing. A topology edit at its next revision, so its islands recompile on the engine's schedule. Whether an
     * edit was queued: none for an unknown identity, a column's port, or one already so.
     */
    public boolean hold(long id,boolean held){owned();return placement.hold(id,held);}
    /** Every held part (W5c C5): the held registrations, shaft parts, cables, controllers and consoles. */
    public int heldCount(){owned();return placement.heldCount();}
    /** The held registrations, queued holds included, by identity. */
    public List<WorldTopologyLedger.Registration> held(){owned();return placement.held();}
    /**
     * An operator drops held registration {@code id} (REGISTRY_FIRST_PLAN.md 4.5): it leaves as a broken device does, what
     * it holds booked as removed, but nothing drops (decision S9): its block is not in the world. Its accessories leave the
     * accessory store with it. Whether it was held.
     */
    public boolean drop(long id){owned();return placement.drop(id);}
    /**
     * Queues a filter's solid recovery as a ledger event and returns it, as an edit is queued: nothing is applied or
     * delivered here. The engine applies it with the next batch of events, takes the cake the island holds then and
     * delivers the item; an empty filter or a full inventory at that point refuses it in the menu's next reply.
     */
    public WorldTopologyLedger.Event recoverFilter(long id,long expectedRevision,net.minecraft.server.level.ServerPlayer player){owned();return placement.recoverFilter(id,expectedRevision,player);}
    WorldTopologyLedger.Event submit(List<WorldTopologyLedger.Edit> edits,long nextId){return submit(edits,nextId,null);}
    WorldTopologyLedger.Event submit(List<WorldTopologyLedger.Edit> edits,long nextId,WorldTopologyLedger.Recovery recovery) {
        if(closed)throw new IllegalStateException("Fluid world is closed");
        var changes=LISTENERS.isEmpty()?List.<DeviceChange>of():changes(edits);
        var event=registry.submit(edits,nextId,recovery);data.setDirty();
        for(var listener:LISTENERS)listener.edited(server,changes);
        return event;
    }
    /**
     * An edit the engine makes by itself (a port's package grown). It changes no set of a player's, so
     * the pages open on its devices follow the new revision and what a player has typed there still applies.
     */
    private void engineEdit(List<WorldTopologyLedger.Edit> edits) {
        submit(edits,topology.nextIdentity());
        for(var edit:edits)if(edit.replacement()!=null) {
            long revision=edit.replacement().revision();
            presentation.consumers(edit.id(),menu->menu.changedRevision(revision-1,revision));
        }
    }
    /** Each edit's device before and after it, at each position it stands at; a moved device stands at two. */
    private List<DeviceChange> changes(List<WorldTopologyLedger.Edit> edits) {
        var out=new ArrayList<DeviceChange>();
        for(var edit:edits) {
            var old=registry.registrations().get(edit.id());var before=old==null?null:old.device();var after=edit.replacement()==null?null:edit.replacement().device();
            if(before!=null&&after!=null&&!before.position().equals(after.position())){out.add(new DeviceChange(before.position(),before,null));out.add(new DeviceChange(after.position(),null,after));}
            else if(before!=null||after!=null)out.add(new DeviceChange(before!=null?before.position():after.position(),before,after));
        }
        return out;
    }
    /** Applies the events queued since the last application before a read that must see them. */
    private void flush(){if(!closed&&registry.unapplied()>0)applyPending();}
    /**
     * The per-tick hook does only what is due. The epoch increment advances every island clock at once; the
     * coordinator's tick resets the dispatch budget and pops due deadlines (island slices and retries, round
     * timeouts, the allocator shrink, recovery retries) and pumps only if that would act;
     * queued topology events are tried while any exist - everything queued since the last tick applies here as
     * batches, each compiling only the components it touches - and an island an event created or released is
     * offered to the pump in the same tick. No island or registry is visited otherwise. Last, the
     * presentation bucket of this tick is flushed if one is due (an O(1) check otherwise), after the tick's
     * events, so its replies and views include them.
     */
    private void tick() {
        owned();if(closed)return;refreshProperties();topology.tick();
        chunks.reconcileFullChunks();
        if (topology.onlineTick() >= nextWaterCheck) {
            WaterIntakes.recheck(this);
            nextWaterCheck = topology.onlineTick() + WaterIntakes.RECHECK_TICKS;
        }
        com.wormzjl.icheme.runtime.assembly.AssemblyService.refreshExchangerSignals(server,this,controlFacts.topologyRevision());
        holdValves();
        // Sample electrical supply before this cadence's shaft decisions and presentation, including idle trains.
        if(topology.onlineTick()%ElectricStores.CADENCE==0&&propertyHold==null){electric.cadence();shafts.cadence();}
        // A running column's port whose account holds a compound its island lacks grows that island (V2): one queued edit.
        columns.grow(this::engineEdit);
        // So does a converter's fill whose forward rule names a compound its island lacks (W3).
        converters.grow(this::engineEdit);
        // So does a cut desalter's generator whose account holds a compound its island lacks (the island cut).
        desalters.grow(this::engineEdit);
        boilers.grow(this::engineEdit);
        reactors.grow(this::engineEdit);
        purifiers.grow(this::engineEdit);
        storages.grow(this::engineEdit);
        // So does a tower's generator whose account holds a compound its island lacks (WP7).
        towers.grow(this::engineEdit);
        // So does a check valve that holds a compound its downstream line lacks.
        checks.grow(this::engineEdit);
        // One whose unit boundary mark was taken off joins its two networks once it holds nothing more.
        checks.join(this::engineEdit);
        // So does a vessel holding the ions of an acid or base its island does not list (WP4b-2, Reactions.ions).
        reactions.grow(this::engineEdit);
        // A converter's queued settings (W4), each a fact its island reads at its next slice.
        converters.applyQueued();
        runtime.tick();
        // A column's ports moved to their stage pressures by its run's first table, installed in this tick's cycles (WP8):
        // edits queued in that tick, so a save keeps them.
        columns.move(this::engineEdit);
        if(topology.hasPendingEvents()){applyPending();runtime.coordinator().pumpIfUseful();}
        // Shaft events apply after the devices they name (W3), then their trains recompile and wake what moved.
        if(shafts.hasEvents()&&propertyHold==null){shafts.apply();if(topology.hasPendingEvents())applyPending();runtime.coordinator().pumpIfUseful();}
        // Repair kits (W10b): queued engine events, applied after the devices they name; a repaired failed pump wakes its island.
        // The structure repairs and cleanings (batch 2026-11-16-fouling-corrosion, WP2): queued engine events beside the kits;
        // a breach closed again is a queued topology edit, as the breach was.
        if(integrity.hasEvents()&&propertyHold==null){integrity.apply();if(topology.hasPendingEvents())applyPending();runtime.coordinator().pumpIfUseful();}
        if(health.hasEvents()&&propertyHold==null){health.apply();runtime.coordinator().pumpIfUseful();}
        // A stopped column's repair and cleaning (WP8): queued engine events on its unit's facts; nothing moves an island.
        if(columns.hasEvents()&&propertyHold==null)columns.apply();
        instruments.tick(topology.onlineTick());
        // The solid fires' ash leaves at their ash outlets once a cycle (batch 2026-12-09-boiler-revision D7): an item move, no process state.
        if(topology.onlineTick()%Stills.CYCLE_TICKS==0)pushAsh();
        // Every 100 ticks each loaded motor is bound again (code base review R24, owner option A: kept). The pass does more than
        // a first bind: it puts the motor's data port back on a cell a structure refresh replaced, and refreshes the port after
        // a wiring change (ControlHosts.bindMotor, DataPorts.refresh): binding on chunk load and on unit creation would miss
        // both. It reads the ledger's shaft map (one copy, as before) without ShaftTrains.units()'s second copy, in the same
        // order; only the motors act. A motor-only index belongs with the ledger's shaft accessors (machines lane, B-M1).
        // A creative motor is a data host too (part C of PUMP_SPEED_SHUT_VALVE_REVIEW.md): its socket stands on its block. A
        // motor's structure is reached through its shell at its shaft end (ShaftParts.shell): its origin may be no cell of it.
        // A generator is bound the same way (control system brief 8): its data socket carries its electric power and its run and
        // power handles.
        if(topology.onlineTick()%100==0) for(var motor:topology.shafts().values()) if(motor.kind()==com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.MOTOR||motor.kind()==com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.CREATIVE_MOTOR||motor.kind()==com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.GENERATOR) {
            var motorLevel=server.getLevel(dimension(motor.position().dimension()));
            var pos=new BlockPos(motor.position().x(),motor.position().y(),motor.position().z());
            if(motorLevel==null)continue;
            if(motor.kind()==com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.CREATIVE_MOTOR){if(!motorLevel.hasChunkAt(pos))continue;var state=motorLevel.getBlockState(pos);if(state.getBlock() instanceof com.wormzjl.icheme.world.level.block.CreativeMotorBlock)controls().bindCreativeMotor(motorLevel,pos,state.getValue(com.wormzjl.icheme.world.level.block.CreativeMotorBlock.FACING),motor);}
            else{var cell=com.wormzjl.icheme.world.level.block.ShaftParts.shell(motorLevel,motor);if(cell!=null)controls().bindMotor(cell,motor);}
        }
        // A loaded substation is bound the same way (control system brief 18): its data socket on its buffer unit, through the
        // shell of its power terminal, a cell of its service case.
        if(topology.onlineTick()%100==0) for(var buffer:topology.buffers().values()) {
            var bufferLevel=server.getLevel(dimension(buffer.position().dimension()));var saved=topology.structure(buffer.position());
            var terminal=saved==null?null:com.wormzjl.icheme.science.equipment.ShapeRasterizer.terminal(saved.shape());
            if(bufferLevel==null||terminal==null)continue;
            var pos=new BlockPos(buffer.position().x()+terminal.x(),buffer.position().y()+terminal.y(),buffer.position().z()+terminal.z());
            if(bufferLevel.hasChunkAt(pos)&&bufferLevel.getBlockEntity(pos) instanceof com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity cell)controls().bindSubstation(cell,buffer);
        }
        finishOperatorEvents();
        columnActions.tick(topology.onlineTick(), propertyHold != null);
        if (topology.onlineTick() % com.wormzjl.icheme.runtime.PresentationMailbox.PERIOD == 0) {
            while (!operatorReplies.isEmpty()) operatorReplies.removeFirst().run();
        }
        controls().tick(topology.onlineTick());
        presentation.tick(topology.onlineTick());
        // The watched drivers' states at the presentation cadence (W3): a read of what the trains last decided.
        if(!displays.driverWatchers.isEmpty()&&topology.onlineTick()%100==0)displays.publishDrivers();
        if(!displays.rotationWatchers.isEmpty()&&topology.onlineTick()%100==0)displays.publishRotations();
        // The device displays publish at their device's slot of the 100-tick cadence, as presentation buckets do (code base
        // review R10): flares, stills, towers' plumes, fired heaters' flues and chimneys. Reads only.
        long displayTick=topology.onlineTick();displays.publishDue(displayTick);
        // The far silhouettes and the noise levels (batch 2026-11-10-custom-shader-system), by watcher: reads only.
        if(topology.onlineTick()%100==0){publishSilhouettes();publishNoise();}
        if(topology.onlineTick()%ElectricStores.CADENCE==0&&propertyHold==null){health.cadence();integrity.cadence();reactions.cadence();}
        com.wormzjl.icheme.network.AssemblyNetwork.presentationTick(server, topology.onlineTick());
        // The machine pages' views (W7, reading A85): on the same 100-tick buckets, only to the open pages.
        com.wormzjl.icheme.network.MachineNetwork.presentationTick(server, topology.onlineTick());
        // The substation pages' views (brief 18): the same buckets, after the electric stores' cadence of this tick. Reads only.
        com.wormzjl.icheme.network.SubstationNetwork.presentationTick(server, topology.onlineTick());
        com.wormzjl.icheme.network.FeederNetwork.presentationTick(server, topology.onlineTick());
        data.setDirty();
    }
    /** Attempted when a recovery is queued and on its retry deadline, never polled; delivery stays exactly-once. */
    private void deliverRecoveries(){
        if(!topology.hasRecoveries())return;
        int delivered=0;boolean capped=false;for(var entry:topology.recoveries().entrySet()){
            if(delivered++>=64){capped=true;break;}var pending=entry.getValue();var stack=com.wormzjl.icheme.world.item.RecoveredSolidsItem.create(entry.getKey(),pending);boolean accepted=false;
            if(pending.player()!=null){var player=server.getPlayerList().getPlayer(pending.player());if(player!=null){for(int slot=0;slot<player.getInventory().getContainerSize();slot++)if(com.wormzjl.icheme.world.item.RecoveredSolidsItem.carriesTransfer(player.getInventory().getItem(slot),entry.getKey())){accepted=true;break;}if(!accepted&&player.getInventory().getFreeSlot()>=0)accepted=player.getInventory().add(stack);}}
            else {var position=pending.position();var level=server.getLevel(dimension(position.dimension()));var pos=new net.minecraft.core.BlockPos(position.x(),position.y(),position.z());
                if(level!=null&&level.hasChunkAt(pos))accepted=level.addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(level,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5,stack));}
            if(accepted){topology.deliveredRecovery(entry.getKey());data.setDirty();}
        }
        // An offline player, a full inventory or an unloaded chunk leaves the record queued for a bounded retry;
        // more than one batch continues on the next tick.
        if(topology.hasRecoveries())scheduleRecoveryRetry(capped?1:RECOVERY_RETRY_TICKS);
    }
    private void scheduleRecoveryRetry(int ticks) {
        var coordinator=runtime.coordinator();coordinator.schedule(IslandScheduler.Kind.RECOVERY_RETRY,Math.addExact(coordinator.now(),ticks),()->{if(!closed)deliverRecoveries();});
    }
    private void applyPending() {
        if(propertyHold!=null)return;
        // A newly queued recovery is attempted at once, as the old per-tick attempt after applying events did.
        if(registry.applyPending()) {
            shafts.resetRecoveryOwnership();
            deliverRecoveries();
        }
        operate();
        data.setDirty();
    }
    /**
     * A side's exchanger lines as its assembly last reported them (batch 2026-10-27-heat-exchanger-design, W8, plan section 7):
     * not validated, checked with {@code missing} parts not in place, complete but for the flowmeter its valve regulates by
     * ({@code UNMETERED}: a bare control valve stands open), or complete; {@code valve} is the registration of the valve the
     * side's control works (0 for none); {@code slots}, the report's state of each slot (empty before a check), which the
     * side's screen draws (the heat GUI, fluid-16). State: the assembly store holds the report, and a validation sets it again.
     */
    public record Lines(Status status,int missing,long valve,List<com.wormzjl.icheme.science.assembly.AssemblyReport.SlotReport> slots) {
        public enum Status { NOT_VALIDATED, CHECKED, UNMETERED, COMPLETE }
        public Lines(Status status,int missing,long valve){this(status,missing,valve,List.of());}
        public Lines {Objects.requireNonNull(status);slots=List.copyOf(slots);if(missing<0||valve<0||status==Status.COMPLETE&&valve==0)throw new IllegalArgumentException("Invalid exchanger lines");}
    }
    private final Map<Long,Lines> lines=new HashMap<>();
    private final Map<PhysicalFluidTopology.Position,ExchangerTrim.Owned> ownedTrim=new HashMap<>();
    private final Map<PhysicalFluidTopology.Position,ExchangerTrim.Owned> trimTies=new HashMap<>();
    private final Map<Long,ExchangerTrim> trimBranches=new HashMap<>();
    /** The fitted sides whose bypass operate() found ready (branch available, feed and product tied): engine state, rebuilt each operate(). */
    private final java.util.Set<Long> trimReady=new java.util.HashSet<>();
    private final Map<Long,Integer> exchangerPipeConnections=new HashMap<>();

    /** Owned station terminal markings and paired package pipe restrictions, including incomplete paired layouts. */
    public int exchangerPipeConnection(long pipe) {
        owned();
        return exchangerPipeConnections.getOrDefault(pipe,ExchangerPipeConnection.ORDINARY);
    }

    private void rememberTrim(PhysicalFluidTopology.Position origin,
                              @org.jetbrains.annotations.Nullable WorldTopologyLedger.Structure old,
                              @org.jetbrains.annotations.Nullable WorldTopologyLedger.Structure structure) {
        var owned=structure==null?null:ExchangerTrim.Owned.from(origin,structure);
        if(old!=null&&old.shape().exchangerBypass().fitted())
            old.bypassPipes().forEach(exchangerPipeConnections::remove);
        if(structure!=null&&structure.shape().exchangerBypass().fitted())
            structure.bypassPipes().forEach(pipe->exchangerPipeConnections.put(pipe,ExchangerPipeConnection.INTERNAL));
        if(owned!=null) {
            var side=owned.side().tube()?Side.TUBE:Side.SHELL;
            exchangerPipeConnections.put(owned.pipes().getFirst(),
                    ExchangerPipeConnection.encode(ExchangerPlantPorts.Id.at(side,true),owned.route().feedFace()));
            exchangerPipeConnections.put(owned.pipes().getLast(),
                    ExchangerPipeConnection.encode(ExchangerPlantPorts.Id.at(side,false),owned.route().productFace()));
        }
        var previous=ownedTrim.remove(origin);
        if(previous!=null) {
            trimTies.remove(previous.at(previous.route().feed()),previous);
            trimTies.remove(previous.at(previous.route().product()),previous);
        }
        if(owned!=null) {
            ownedTrim.put(origin,owned);
            trimTies.put(owned.at(owned.route().feed()),owned);
            trimTies.put(owned.at(owned.route().product()),owned);
        }
    }
    /** A fitted exchanger's owned external connection, as read by assembly walks. */
    public record ExchangerTie(PhysicalFluidTopology.Position origin,
                               com.wormzjl.icheme.science.equipment.EquipmentShape shape,
                               com.wormzjl.icheme.science.equipment.EquipmentShape.Role role) {}

    public @org.jetbrains.annotations.Nullable ExchangerTie exchangerTie(PhysicalFluidTopology.Position at,PhysicalFluidTopology.Direction face) {
        owned();
        var branch=trimTies.get(at);
        if(branch==null)return null;
        long tee=branch.tee(at,face);
        var record=tee==0?null:topology.latest().get(tee);
        if(record==null||!record.device().position().equals(at)||record.device().held()||!record.device().mechanicallyConnects(face))return null;
        var shape=structure(branch.origin()).shape();
        boolean feed=tee==branch.pipes().getFirst();
        var side=branch.side().tube()?com.wormzjl.icheme.science.equipment.HeatSides.Side.TUBE:com.wormzjl.icheme.science.equipment.HeatSides.Side.SHELL;
        var role=feed?com.wormzjl.icheme.science.assembly.ExchangerBlueprint.inlet(side)
                :com.wormzjl.icheme.science.assembly.ExchangerBlueprint.outlet(side);
        return new ExchangerTie(branch.origin(),shape,role);
    }
    /** The valves whose lines reverted, with the target each holds, applied as their settings at the next tick. */
    private final Map<Long,Double> holds=new java.util.LinkedHashMap<>();
    /**
     * Sets heat side {@code side}'s lines ({@code value} null: none) and the real valves the coordinator's sides work. Lines
     * that were complete and are no longer leave their valve holding its last target (plan section 7): the target its island
     * planned last becomes the valve's mass flow setting at the next tick.
     */
    public void lines(long side,@org.jetbrains.annotations.Nullable Lines value) {
        owned();
        var before=value==null?lines.remove(side):lines.put(side,value);
        if(before!=null&&before.status()==Lines.Status.COMPLETE&&(value==null||value.status()!=Lines.Status.COMPLETE||value.valve()!=before.valve())) {
            Double target=plannedTarget(before.valve());if(target!=null)holds.put(before.valve(),target);
        }
        operate();
    }
    /** Heat side {@code side}'s lines as last reported, or null for none. */
    public com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Operation exchangerOperation(long side) {
        owned();return runtime.coordinator().operation(PhysicalFluidTopology.sideIdentity(side));
    }
    public @org.jetbrains.annotations.Nullable Lines lines(long side){owned();return lines.get(side);}
    /** The mass flow target the valve at node {@code valve} drives its connection at in its island as last committed, or null. */
    private @org.jetbrains.annotations.Nullable Double plannedTarget(long valve) {
        Long owner=registry.owner(valve);if(owner==null)return null;
        var graph=runtime.coordinator().presentation(owner).graph();
        for(var pipe:graph.pipes())if(pipe.control() instanceof com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve law&&graph.reservoirs().get(pipe.first()).id()==valve)
            return law.source()==com.wormzjl.icheme.science.fluid.network.FlowControl.ValveSource.MASS_FLOW?law.massTarget():null;
        return null;
    }
    /** Applies the held valve targets: each valve's setting becomes a mass flow regulation at the target it held. */
    private void holdValves() {
        if(holds.isEmpty())return;
        var pending=new java.util.LinkedHashMap<>(holds);holds.clear();
        pending.forEach((valve,target)->{
            var r=registrations().get(valve);
            if(r==null||!(r.device().control() instanceof com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve law))return;
            var held=new com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve(com.wormzjl.icheme.science.fluid.network.FlowControl.ValveSource.MASS_FLOW,
                    law.targetPressure(),Math.max(0,target),law.volumeTarget(),law.sensor(),Math.addExact(law.revision(),1));
            edit(valve,r.revision(),r.device().withControl(held),r.spec());
        });
    }
    /**
     * The sides the column units serve (owner, 2026-12-01: "Automatic for columns"): each unit's condenser water, its
     * reboiler's utility and its pumparound coolers' utilities, the network sides its Start found partnered with a member it
     * holds. A unit stays their column while stopped; one leaving the world serves none.
     */
    public java.util.Set<Long> columnServed() {
        var out=new java.util.HashSet<Long>();
        for(var u:topology.columns().values()) {
            if(u.leaving())continue;
            out.addAll(u.condensers());out.addAll(u.utilities().reboiler());
            for(var p:u.utilities().pumparounds())out.addAll(p);
        }
        return out;
    }
    /**
     * The lines side {@code id} asks for: on a side a column serves that can take its flow ({@link HeatUnit#takesColumn}),
     * the feed station the column sets, whatever the player's mode; otherwise its control's ({@link HeatUnit#lines}).
     */
    public com.wormzjl.icheme.science.assembly.ExchangerBlueprint.Lines asked(long id){return asked(id,columnServed());}
    private com.wormzjl.icheme.science.assembly.ExchangerBlueprint.Lines asked(long id,java.util.Set<Long> served) {
        var r=registrations().get(id);var heat=r==null?null:r.device().heat();
        if(heat==null)return com.wormzjl.icheme.science.assembly.ExchangerBlueprint.Lines.NONE;
        return heat.takesColumn()&&served.contains(id)?com.wormzjl.icheme.science.assembly.ExchangerBlueprint.Lines.FEED:heat.lines();
    }
    /** The coordinator's operations: each complete side's valve, as its control registered asks for it. */
    private void operate() {
        var next=new HashMap<Long,com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Operation>();
        var served=columnServed();
        lines.forEach((side,l)->{
            if(l.status()!=Lines.Status.COMPLETE)return;
            var r=registrations().get(side);var heat=r==null?null:r.device().heat();if(heat==null)return;
            switch(asked(side,served)) {
                case BYPASS->next.put(PhysicalFluidTopology.sideIdentity(side),com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Operation.bypass(l.valve()));
                case RATIO->next.put(PhysicalFluidTopology.sideIdentity(side),com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Operation.feed(l.valve(),heat.control().target()));
                // A column condenser's water (U2): the column sets the flow, the water rising its range (COOLER_MODEL_PLAN.md section 8).
                case FEED->next.put(PhysicalFluidTopology.sideIdentity(side),com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Operation.column(l.valve(),com.wormzjl.icheme.science.equipment.HeatSides.WATER_RANGE));
                case NONE->{}
            }
        });
        trimBranches.clear();trimReady.clear();
        for(var built:ownedTrim.values()) {
            var shape=structure(built.origin()).shape();
            for(long id:com.wormzjl.icheme.world.level.block.EquipmentStructure.heatSides(this,built.origin(),shape)) {
                var registered=registrations().get(id);
                var heat=registered==null?null:registered.device().heat();
                if(heat==null||!heat.fittedBypass()||heat.exchangerBypass()!=built.side())continue;
                var branch=built.bind(this,id);
                trimBranches.put(id,branch);
                var owner=registry.owner(id);
                if(owner==null)continue;
                var graph=runtime.coordinator().presentation(owner).graph();
                var feed=ExchangerTrim.tie(branch.feed(),branch.feedFace(),true,graph,registry.pipeViews(branch.feed()));
                var product=ExchangerTrim.tie(branch.product(),branch.productFace(),false,graph,registry.pipeViews(branch.product()));
                boolean ready=branch.available()&&feed!=null&&product!=null;
                if(ready)trimReady.add(id);
                if(feed!=null) {
                    long key=PhysicalFluidTopology.sideIdentity(id);
                    var bypass=new com.wormzjl.icheme.science.fluid.network.ExchangerRelay.PhysicalBypass(branch.valve(),
                            ready?trimControl(id,heat):null,feed.flow(),product==null?null:product.flow(),branch.exchangerValve());
                    next.put(key,com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Operation.withPhysicalBypass(next.get(key),bypass));
                }
            }
        }
        runtime.coordinator().operations(next);
    }
    /** Device {@code id}'s registered control as it stands in force: a controller's order over an in-line mover's (brief 9), else its own. */
    com.wormzjl.icheme.science.fluid.network.FlowControl moverInForce(long id){var r=topology.active().get(id);if(r==null)return null;var order=controls==null?null:controls.moverOrder(id);return order==null?r.device().control():order.over(r.device().control());}
    /** Whether fitted side {@code id}'s bypass was ready at the last operate() (control system brief 9): its trim, or a controller's order, works the valves. */
    public boolean trimReady(long id){owned();return trimReady.contains(id);}
    /** Fitted side {@code id}'s bypass controller: a controller's order where one holds the side (control system brief 9), else its own trim. */
    private com.wormzjl.icheme.science.fluid.network.HeatControl trimControl(long id,HeatUnit heat){var order=controls==null?null:controls.heatOrder(id);return order==null?heat.trimController():order.trim(heat);}
    /** The status a side's lines add (W8), ending in " / ", or nothing for a side without lines. */
    String linesStatus(long id,HeatUnit heat) {
        var asked=asked(id);if(asked==com.wormzjl.icheme.science.assembly.ExchangerBlueprint.Lines.NONE)return "";
        var l=lines.get(id);boolean ratio=asked==com.wormzjl.icheme.science.assembly.ExchangerBlueprint.Lines.RATIO,column=asked==com.wormzjl.icheme.science.assembly.ExchangerBlueprint.Lines.FEED;
        String fallback=ratio?"the ratio holds nothing":column?"the water flows as its line lets it":"the internal bypass controls";
        if(l==null||l.status()==Lines.Status.NOT_VALIDATED)return "LINES NOT CHECKED: "+fallback+" / ";
        if(l.status()==Lines.Status.CHECKED)return "LINES NOT COMPLETE: "+l.missing()+" part"+(l.missing()==1?"":"s")+" not in place; "+fallback+" / ";
        if(l.status()==Lines.Status.UNMETERED)return "LINES NOT COMPLETE: the "+(ratio||column?"feed":"bypass")+" valve needs its flowmeter to regulate; "+fallback+" / ";
        return ratio?"LINES COMPLETE: the feed valve holds the ratio / ":column?"LINES COMPLETE: the column sets the feed valve / ":"LINES COMPLETE: the bypass valve controls / ";
    }
    /**
     * Rebind placed devices, queue missing registrations, then mark their presentation buckets. This also rebuilds an
     * empty authority after a format reset, including equipment spanning chunks. The chunk's registrations, and the
     * structures recorded over it, are queued for their re-alignment (REGISTRY_FIRST_PLAN.md 4.2, 4.4). Never loads a chunk
     * or runs a solve.
     */
    public void loadedChunk(ResourceKey<Level> dimension,long chunk) {
        owned();
        if (closed) return;
        String name = dimension.location().toString();
        savedEquipment.invalidate(name, chunk);
        chunks.loadedChunk(dimension,chunk);
    }
    /**
     * The next registration of {@code dimension} the re-alignment checks, taken off its queue, or 0 when none is queued
     * (registry first, REGISTRY_FIRST_PLAN.md 4.2). Each registration of a loaded chunk is queued once, at the load.
     */
    public long nextRealignment(String dimension){owned();return chunks.nextRealignment(dimension);}
    /** The next shaft part of {@code dimension} the re-alignment checks, taken off its queue, or 0 when none is queued (W5c C1). */
    public long nextShaftRealignment(String dimension){owned();return chunks.nextShaftRealignment(dimension);}
    /** A device's block entity loaded or was bound: marked for its bucket, never presented at once. */
    public void deviceLoaded(long id){owned();if(!closed){presentation.deviceLoaded(id);if(instruments!=null)instruments.bind(instrumentHost(id));}}
    /** A device's block entity unloaded or was removed: publications stop marking it, and its watches end (a client asks again when it loads the device). */
    public void deviceUnloaded(long id){owned();instruments.forget(id);displays.unloaded(id);presentation.deviceUnloaded(id);publishedMenuData.remove(id);lastLines.remove(id);}
    /**
     * A client's watch request for open tanks by their node cells (owner decision FR4, R-B): each new watch of a loaded
     * open tank within {@link com.wormzjl.icheme.network.FluidNetwork#WATCH_RANGE} is answered with the tank's last published display, if it has one (a
     * read of cached data: nothing solves, nothing is marked), and the tank's next buckets send it again. Cells that are
     * no open tank, out of range or over the player's maximum are ignored.
     */
    public void watchTanks(net.minecraft.server.level.ServerPlayer player,List<BlockPos> watch,List<BlockPos> unwatch){owned();if(closed)return;displays.watchTanks(player,watch,unwatch);}
    /** Ends every watch of a player who left. */
    public void forgetWatcher(UUID player){owned();displays.forget(player);silhouettes.forget(player);noise.forget(player);}

    /** Validate a bounded subscription and replay its cached publication. Opening a watch never reads a train's speed. */
    public void watchRotations(net.minecraft.server.level.ServerPlayer player,List<BlockPos> watch,List<BlockPos> unwatch){owned();if(closed)return;displays.watchRotations(player,watch,unwatch);}

    /**
     * A driver sound subscription replays its cached publication; only the presentation cadence reads train state.
     */
    public void watchDrivers(net.minecraft.server.level.ServerPlayer player,List<BlockPos> watch,List<BlockPos> unwatch){owned();if(closed)return;displays.watchDrivers(player,watch,unwatch);}
    /** A sound/animation subscription replays published operating state only; it never reads or advances a process. */
    public void watchMovers(net.minecraft.server.level.ServerPlayer player,List<com.wormzjl.icheme.network.FluidNetwork.Target> watch,List<com.wormzjl.icheme.network.FluidNetwork.Target> unwatch){owned();if(closed)return;displays.watchMovers(player,watch,unwatch);}
    /**
     * A flare's flame subscription (W5): it replays the state last published, or the flare's last booked span (a read), and
     * the presentation cadence keeps it current. It never reads or advances a process.
     */
    public void watchFlares(net.minecraft.server.level.ServerPlayer player,List<com.wormzjl.icheme.network.FluidNetwork.Target> watch,List<com.wormzjl.icheme.network.FluidNetwork.Target> unwatch){owned();if(closed)return;displays.watchFlares(player,watch,unwatch);}
    /** Whether device {@code id} publishes its display at online tick {@code tick}: its slot of the
     * {@value FluidPresentation#BUCKET_TICKS}-tick cadence, by identity, as a presentation bucket (code base review R10). */
    static boolean displayDue(long id,long tick){return Math.floorMod(id,(long)FluidPresentation.BUCKET_TICKS)==Math.floorMod(tick,(long)FluidPresentation.BUCKET_TICKS);}
    /**
     * A batch still's fire subscription (W6), as a flare's: it replays the state last published, or the still's cached view
     * (a read), and the presentation cadence keeps it current. It never reads or advances a process. A still is watched at
     * its pot's cell, where its identity binds.
     */
    public void watchStills(net.minecraft.server.level.ServerPlayer player,List<com.wormzjl.icheme.network.FluidNetwork.Target> watch,List<com.wormzjl.icheme.network.FluidNetwork.Target> unwatch){owned();if(closed)return;displays.watchStills(player,watch,unwatch);}
    /**
     * A cooling tower's plume subscription (batch 2026-11-10-custom-shader-system, W4), as a flare's: watched at its basin's
     * fluid cell within {@link com.wormzjl.icheme.network.FluidNetwork#WATCH_RANGE}; it replays the state last published, or the
     * rates its island last accepted (a read), and the presentation cadence keeps it current. It never reads or advances a process.
     */
    public void watchTowers(net.minecraft.server.level.ServerPlayer player,List<com.wormzjl.icheme.network.FluidNetwork.Target> watch,List<com.wormzjl.icheme.network.FluidNetwork.Target> unwatch){owned();if(closed)return;displays.watchTowers(player,watch,unwatch);}
    /**
     * A fired heater's flue subscription (W5), as a flare's: watched at its fluid cell, where its radiant coil binds; it
     * replays the state last published, or the heater's last booked slices (a read), and the presentation cadence keeps it current.
     */
    public void watchHeaters(net.minecraft.server.level.ServerPlayer player,List<com.wormzjl.icheme.network.FluidNetwork.Target> watch,List<com.wormzjl.icheme.network.FluidNetwork.Target> unwatch){owned();if(closed)return;displays.watchHeaters(player,watch,unwatch);}
    /**
     * A chimney's plume subscription (batch 2026-11-10-chimney), as a heater's: watched at its tip's cell; it replays the state
     * last published, or the chimney's last booked span (a read), and the presentation cadence keeps it current.
     */
    public void watchChimneys(net.minecraft.server.level.ServerPlayer player,List<com.wormzjl.icheme.network.FluidNetwork.Target> watch,List<com.wormzjl.icheme.network.FluidNetwork.Target> unwatch){owned();if(closed)return;displays.watchChimneys(player,watch,unwatch);}
    static boolean radiantCoil(WorldTopologyLedger.Registration record) {
        var heat=record.device().heat();
        return heat!=null&&heat.burners()&&heat.side()==com.wormzjl.icheme.science.equipment.HeatSides.Side.RADIANT;
    }
    /**
     * The dry air a tower's plume leaves with, kg/s, of its fill's {@code dryAirFlow} (batch 2026-11-10-custom-shader-system):
     * the flow up through the fill and out of the stack; 0 below {@code TowerTransfer.NO_AIR} and for a reversed draught
     * (negative: air drawn down the stack and out of the inlets, which leaves no plume over the stack).
     */
    static double plumeAir(double dryAirFlow){return dryAirFlow>com.wormzjl.icheme.science.fluid.network.TowerTransfer.NO_AIR?dryAirFlow:0;}
    /** The mover state last published for device {@code id} (a read), or null. */
    public com.wormzjl.icheme.network.FluidNetwork.MoverState publishedMover(long id){owned();return displays.publishedMover(id);}

    /** Explicit visual requests replay cached appearance only, then keep a future engine bucket scheduled. */
    public void watchSightGlasses(net.minecraft.server.level.ServerPlayer player,List<com.wormzjl.icheme.network.FluidNetwork.Target> watch,List<com.wormzjl.icheme.network.FluidNetwork.Target> unwatch){owned();if(closed)return;displays.watchSightGlasses(player,watch,unwatch);}
    static BlockPos cell(WorldTopologyLedger.Registration record){var p=record.device().position();return new BlockPos(p.x(),p.y(),p.z());}
    /** Marks a device for its next bucket (a test or tool asking for a refresh gets it on the engine's schedule). */
    public com.wormzjl.icheme.runtime.instrument.InstrumentHosts.Host instrumentHost(long id){owned();var r=registrations().get(id);if(r==null)return null;var p=r.device().position();var level=server.getLevel(dimension(p.dimension()));if(level==null)return null;var h=com.wormzjl.icheme.runtime.instrument.InstrumentHosts.at(level,new BlockPos(p.x(),p.y(),p.z()));return h!=null&&h.identity()==id?h:null;}
    public void controlInputsChanged(java.util.Collection<Long> devices){owned();runtime.coordinator().controlsMoved(devices.stream().map(registry::owner).filter(java.util.Objects::nonNull).distinct().toList());
        boolean trim=false;for(long d:devices){if(topology.still(d)!=null)stills.replanned(d);shafts.ordered(d);var r=registrations().get(d);trim|=r!=null&&r.device().heat()!=null&&r.device().heat().fittedBypass();}
        // A fitted bypass's order moved (brief 9): its valves' operation is planned again, which wakes the side's island.
        if(trim)operate();}
    /** Whether a loop's sensor and its output stand on one process: in one network, or in networks that check valves alone join, any number in a row. */
    public boolean controlCoupled(long sensor,long output){owned();var a=registry.owner(sensor);return a!=null&&(a.equals(registry.owner(output))||controlAcross(sensor,output));}
    /** Whether check valves stand between a loop's sensor and its output: the loop then acts at the cadence on what the valves have carried over. */
    public boolean controlAcross(long sensor,long output){owned();return registry.reach(sensor,output)!=null;}
    /** What those valves have under way for a reading of tick {@code tick}, or null inside one network. */
    public CheckPath controlPath(long sensor,long output,long tick){owned();var reach=registry.reach(sensor,output);return reach==null?null:checks.path(reach,tick);}
    public boolean controlReserved(long output){
        owned();var r=registrations().get(output);if(r==null){var u=shafts.unit(output);return u!=null&&(u.held()||columnTrain(output));}
        if(r.device().control() instanceof com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve valve
                &&(valve.source().planned()||com.wormzjl.icheme.science.fluid.network.PortPlan.COLUMN_SENSOR.equals(valve.sensor())))return true;
        var heat=r.device().heat();if(heat!=null&&(heat.control().mode()==HeatUnit.Mode.RATIO||asked(output)==com.wormzjl.icheme.science.assembly.ExchangerBlueprint.Lines.FEED))return true;
        // A running column's members (brief 9): its air condenser's fan sides, whose fan speed it sets, and its reflux and pumparound pumps.
        for(var c:topology.columns().values())if(c.running()&&c.members().reserves(output))return true;
        for(var entry:lines.entrySet())if(entry.getValue().status()==Lines.Status.COMPLETE&&entry.getValue().valve()==output&&asked(entry.getKey())!=com.wormzjl.icheme.science.assembly.ExchangerBlueprint.Lines.NONE)return true;
        return false;
    }
    /** A valve, or a mover (brief 8: a casing's pump), separated from a vessel by a single hydraulic path has an unambiguous inlet/outlet action; one across check valves by the way they point. */
    public com.wormzjl.icheme.runtime.control.ControlSettings.Action controlAction(long sensor,long output){
        owned();var owner=registry.owner(output);if(owner==null)return null;
        var reach=registry.reach(sensor,output);if(reach!=null)return reach.down()?com.wormzjl.icheme.runtime.control.ControlSettings.Action.OUTLET:com.wormzjl.icheme.runtime.control.ControlSettings.Action.INLET;
        var graph=runtime.coordinator().observe(owner).graph();
        int source=-1;for(int n=0;n<graph.reservoirs().size();n++)if(graph.reservoirs().get(n).id()==sensor)source=n;
        if(source<0)return null;
        for(int e=0;e<graph.pipes().size();e++){var p=graph.pipes().get(e);if(!(p.control() instanceof com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve||p.control() instanceof com.wormzjl.icheme.science.fluid.network.FlowControl.Mover)||graph.reservoirs().get(p.first()).id()!=output)continue;
            var seen=new java.util.BitSet();var queue=new java.util.ArrayDeque<Integer>();queue.add(p.first());seen.set(p.first());
            while(!queue.isEmpty()){int n=queue.removeFirst();for(int k=0;k<graph.pipes().size();k++)if(k!=e){var link=graph.pipes().get(k);int next=link.first()==n?link.second():link.second()==n?link.first():-1;if(next>=0&&!seen.get(next)){seen.set(next);queue.addLast(next);}}}
            if(seen.get(p.second()))return null;
            return seen.get(source)?com.wormzjl.icheme.runtime.control.ControlSettings.Action.OUTLET:com.wormzjl.icheme.runtime.control.ControlSettings.Action.INLET;
        }return null;
    }
    public void instrumentObservationChanged(long id){owned();displays.refreshObserved(id);}
    public void forgetFlowmeter(long id){owned();registry.forgetFlowmeter(id);}
    /** Whether a flowmeter is installed on device {@code id} (W8). */
    public boolean flowmeterOn(long id){owned();return registry.flowmeterOn(id);}
    public void flowmeter(long id,boolean installed){owned();registry.flowmeter(id,installed);}
    public boolean removePipeAccessory(long id){owned();return registry.removePipeAccessory(id);}
    /** {@link #removePipeAccessory(long)}, the pipe's minor loss less {@code plate} (an orifice plate's K): see {@link PhysicalRegistry#removePipeAccessory(long,double)}. */
    public boolean removePipeAccessory(long id,double plate){owned();return registry.removePipeAccessory(id,plate);}
    /** A pipe instrument's reading; {@code density}, kg/m³, the fluid's in the observed pipe (NaN where none is known). */
    public record InstrumentReading(double pressure,double temperature,boolean flowing,double massFlow,Double volumeFlow,double density){public InstrumentReading(double pressure,double temperature,boolean flowing){this(pressure,temperature,flowing,0,0.0,Double.NaN);}}
    /** {@link PhysicalRegistry#pipeReading}. */
    public InstrumentReading instrumentPipeReading(long id){owned();return registry.pipeReading(id);}
    /** A valve or a mover {@code id} is read at its own inlet, on the pipe that leaves it: the runs beside it are stated either way. Null where {@code last} moved none. */
    static InstrumentReading atInlet(com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver.Result last,long id) {
        var graph=last.graph();
        for(var pipe:graph.pipes()) {
            var inlet=graph.reservoirs().get(pipe.first());if(inlet.id()!=id||pipe.control() instanceof FlowControl.Passive)continue;
            for(var observed:last.observations())if(observed.pipe()==pipe.id()) {
                boolean dense=observed.density()>0;double flow=observed.massFlow();
                return new InstrumentReading(inlet.state().pressure(),observed.temperature(),observed.flowing(),flow,dense?flow/observed.density():0,dense?observed.density():Double.NaN);
            }
        }
        return null;
    }
    /** {@link PhysicalRegistry#gasPocket}. */
    public com.wormzjl.icheme.science.fluid.network.GasPocket gasPocket(long sensor,long valve,double measured,double set){owned();return registry.gasPocket(sensor,valve,measured,set);}
    /** The volume actuator {@code id}'s controlled pipes carried, as its island booked it, through the tick a view shows; null
     * where none is booked (IslandCoordinator.transported). A read of cached state: it never wakes or advances an island. */
    public IslandCoordinator.Transported transported(long id){owned();Long owner=registry.owner(id);if(owner==null)return null;return runtime.coordinator().transported(owner,id).orElse(null);}
    public InstrumentReading instrumentAt(PhysicalFluidTopology.Position position){owned();var r=at(position).orElse(null);return r==null?null:instrumentPipeReading(r.device().id());}
    /** The accepted mover inlet/outlet, using the same node-to-stream reduction as heat-unit nozzles. */
    public FluidView.Port instrumentMoverPort(long id,boolean outlet){
        owned();Long owner=registry.owner(id);if(owner==null)return null;var snapshot=presentation(owner);var result=snapshot.lastResult().orElse(null);if(result==null)return null;
        var graph=snapshot.graph();for(int i=0;i<graph.pipes().size();i++){var pipe=graph.pipes().get(i);if(graph.reservoirs().get(pipe.first()).id()!=id||!(pipe.control() instanceof FlowControl.Mover||pipe.control() instanceof FlowControl.Turbine))continue;
            var port=HeatPresentation.port(outlet?"outlet":"inlet",graph.reservoirs().get(outlet?pipe.second():pipe.first()),result.averageMassFlows()[i],heatSource(new HashMap<>()));if(outlet)for(var observation:result.observations())if(observation.pipe()==pipe.id())return new FluidView.Port(port.role(),port.temperature(),observation.firstPressure(),port.massFlow(),port.phaseMoles(),port.phaseVolumes(),port.solids(),port.contents());return port;}
        return null;
    }
    /** Accepted inlet/outlet readings for a basin; no inferred temperature or fresh property evaluation. */
    public List<FluidView.Port> instrumentVesselPorts(long id){owned();Long owner=registry.owner(id);if(owner==null)return List.of();var snapshot=presentation(owner);return snapshot.lastResult().isEmpty()?List.of():HeatPresentation.poolPorts(id,snapshot,heatSource(new HashMap<>()));}
    /** Structural ID allocation shares the world's existing identity namespace, without a process edit or solve. */
    public long reserveControlIdentity(){owned();long id=topology.reserve(1);data.setDirty();return id;}
    public void markViewDirty(long id){owned();presentation.markDirty(id);}
    /** An open menu becomes a consumer of its device's bucket. The first delivery comes with that bucket. */
    public void subscribe(com.wormzjl.icheme.world.inventory.FluidDeviceMenu menu){owned();if(!closed)presentation.subscribe(menu,menu.identity());}
    /** Called after openMenu has installed the requested menu and queued its opening packet. */
    public boolean replayOnOpen(com.wormzjl.icheme.world.inventory.FluidDeviceMenu menu){
        owned();return !closed&&presentation.replayOnOpen(menu);
    }
    public void unsubscribe(com.wormzjl.icheme.world.inventory.FluidDeviceMenu menu){owned();presentation.unsubscribe(menu);}
    /**
     * A player input from a menu, already validated and queued as a ledger event (or refused): recorded for the
     * reply its menu receives with its next bucket. Returns nothing to the handler, which sends nothing.
     */
    public void input(com.wormzjl.icheme.world.inventory.FluidDeviceMenu menu,WorldTopologyLedger.Event event,String refusal) {
        input(menu, 0, event, refusal, "");
    }
    public void input(com.wormzjl.icheme.world.inventory.FluidDeviceMenu menu,long command,WorldTopologyLedger.Event event,String refusal,String detail) {
        owned();
        var player = menu.serverPlayer();
        if (command > 0 && (player == null || player.hasDisconnected() || player.containerMenu != menu)) return;
        presentation.input(menu, menu.identity(), new FluidPresentation.Input(topology.onlineTick(), command, refusal,
                event == null ? null : event.id(), event == null ? -1 : event.tick(), detail));
    }
    /** Diagnostics: what one menu has been delivered, bucket by bucket. */
    public List<FluidPresentation.Delivery> deliveries(com.wormzjl.icheme.world.inventory.FluidDeviceMenu menu){owned();return presentation.deliveries(menu);}
    public FluidPresentation.Stats presentationStats(){owned();return presentation.stats();}
    /** Diagnostics: a device's bucket key (its island, or itself without one); its buckets fall at ticks congruent to it modulo 100. */
    public long presentationKey(long device){owned();flush();return bucketKey(device);}
    /** The bucket key as the presentation reads it, with no event applied: marking a device never forces a batch. */
    private long bucketKey(long device){Long owner=registry.owner(device);return owner!=null?owner:device;}
    public boolean viewDirty(long device){owned();return presentation.dirty(device);}
    public FluidSavedData.Capture capture() {
        owned();flush();var islands=new ArrayList<FluidCheckpointCodec.IslandEntry>();
        // Materialised first: a certified side's replay books its heat in transit, which the facts then carry.
        var snapshots=runtime.coordinator().snapshots();
        shafts.settleRecoveryForSave(closed);
        electric.flush();health.flush();integrity.flush();var world=topology.snapshot().withHeatTransits(runtime.coordinator().transits());
        for(var snapshot:snapshots) {
            if(registry.members(snapshot.id()).isEmpty())throw new IllegalStateException("Fluid island "+snapshot.id()+" holds no device; refusing to save it");
            String dimension=world.active().get(registry.members(snapshot.id()).getFirst()).device().position().dimension();
            // Each island's own compound list (V3), named in full, so a compound added to the package moves no island's model.
            islands.add(runtime.coordinator().entry(dimension,com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog.networkPackage(catalog),snapshot));
        }
        return new FluidSavedData.Capture(new FluidCheckpointCodec.Checkpoint(islands),world);
    }
    /** Each pipe's last flowing line reading, for its screen while it stands still. Presentation state: a restart starts it empty. */
    final Map<Long,FluidView.Reading> lastLines=new HashMap<>();
    /** The heat presentation's reads, over this bucket's island cache. */
    HeatPresentation.Source heatSource(Map<Long,IslandCoordinator.Snapshot> islands) {
        return new HeatPresentation.Source() {
            @Override public WorldTopologyLedger.Registration registration(long id){return registrations().get(id);}
            @Override public IslandCoordinator.Snapshot island(long device){Long owner=registry.owner(device);return owner==null?null:islands.computeIfAbsent(owner,FluidWorldAuthority.this::presentation);}
            @Override public Lines lines(long side){return lines.get(side);}
            @Override public com.wormzjl.icheme.science.assembly.ExchangerBlueprint.Lines asked(long side){return FluidWorldAuthority.this.asked(side);}
            @Override public boolean columnServed(long side){var r=registrations().get(side);return r!=null&&r.device().heat()!=null&&r.device().heat().takesColumn()&&FluidWorldAuthority.this.columnServed().contains(side);}
            @Override public ExchangerTrim trim(long side){return trimBranches.get(side);}
            @Override public List<PhysicalFluidTopology.View> pipeViews(long id){return registry.pipeViews(id);}
            @Override public FluidView.Integrity wall(long id){var record=registrations().get(id);return record==null?null:views.wall(id,record);}
            @Override public Double fouling(long id){return integrity.kindOf(id)==Integrity.Kind.HEAT_SIDE?integrity.fouling(id):null;}
            @Override public WorldTopologyLedger.Registration at(PhysicalFluidTopology.Position position){return registry.at(position).orElse(null);}
            @Override public FluidView view(long device){return views.view(device,islands);}
            @Override public FluidView.Contents contents(PassiveNetwork.Reservoir donor,FluidView.Port stream){return contentsAxis==null?null:TankOutlets.leaving(contentsAxis,donor,stream,componentNames);}
            @Override public double[] weights(){return model.molecularWeights();}
            @Override public double portPressure(PassiveNetwork.Reservoir node,PassiveNetwork.PhasePort port){return node.state().pressure()+com.wormzjl.icheme.science.fluid.network.PortStreams.portHead(model,node,port,node.state());}
        };
    }
    /** The status a side's controller adds (W4, plan section 6), ending in " / ", or nothing while it meets its target. */
    static String controlStatus(com.wormzjl.icheme.science.fluid.network.HeatLaw law,HeatUnit unit) {
        var why=law instanceof com.wormzjl.icheme.science.fluid.network.HeatSide side?side.limit():law instanceof com.wormzjl.icheme.science.fluid.network.AirCooled cooled?cooled.limit():com.wormzjl.icheme.science.fluid.network.HeatControl.Limit.NONE;
        boolean fans=law instanceof com.wormzjl.icheme.science.fluid.network.AirCooled;
        return switch(why) {
            case NONE->"";
            case LOWEST->fans?"LIMITED: the louvers are shut / ":"LIMITED: the bypass is fully open / ";
            case HIGHEST->fans?((com.wormzjl.icheme.science.fluid.network.AirCooled)law).fanLimit()<1?"LIMITED: NO POWER, natural draught / ":"LIMITED: the fans run at full speed / ":"LIMITED: the bypass is closed / ";
            case LOW_LIMIT->String.format(java.util.Locale.ROOT,"LOW LIMIT: the outlet is held at %.1f K / ",unit==null?0:unit.control().lowLimit());
        };
    }
    /** The status clause of a held registration beside a device's network: its position, as {@link #heldClause} writes it. */
    public static final String HELD_DEVICE="HELD DEVICE: ";
    public FluidView view(long id){owned();return views.view(id,new HashMap<>());}
    /**
     * {@link #view} for several devices over one shared island map, kept for the life of the returned function: devices of one
     * island build its presentation once (control brief 23: a cadence's reads, an island with N read hosts built N times). A
     * read of one tick's state: made new at each use and never kept across a tick.
     */
    public java.util.function.LongFunction<FluidView> viewer(){owned();var islands=new HashMap<Long,IslandCoordinator.Snapshot>();return id->{owned();return views.view(id,islands);};}
    /** The view last published for device {@code id}'s page (cached at its presentation; brief 13's plant sheet reads its words), or null where none is. Builds nothing. */
    public @org.jetbrains.annotations.Nullable FluidView publishedView(long id){owned();var menu=publishedMenuData.get(id);return menu==null?null:menu.data().view();}
    /** Vessel {@code id}'s state and geometry as {@link #view} shows them, or null where it shows none, without building the view. */
    public @org.jetbrains.annotations.Nullable LevelRead levelRead(long id){owned();return views.levelRead(id);}
    /** As {@link #levelRead(long)}, for a loop on device {@code actuator}: whether that stands on the vessel's oil outlet ({@link LevelRead#overWater()}), behind check valves too. */
    public @org.jetbrains.annotations.Nullable LevelRead levelRead(long id,long actuator){
        var read=levelRead(id);Long owner=registry.owner(id);if(read==null||owner==null||!read.geometry().boot())return read;
        var ends=new java.util.HashSet<Long>();ends.add(actuator);
        var reach=registry.reach(id,actuator);if(reach!=null&&reach.down())for(long valve:reach.steps().getFirst())ends.add(CheckCut.port(valve,true));
        return LevelRead.overWater(presentation(owner).graph(),id,ends)?new LevelRead(read.state(),read.geometry(),true):read;
    }
    /**
     * The liquid-like weight of what device {@code id} shows, on the server's own state ({@link DenseReadings}, P2 of batch
     * 2026-11-16-supercritical-followups): NaN unless it is one dense fluid. Read with {@link #view} by a level's readers
     * ({@link DenseReadings#levelVolume}) and the sight glass; the view carries no such field (no wire change). No solve.
     */
    public double denseWeight(long id){owned();return views.denseWeight(id);}
    /**
     * Machine {@code control}'s status line {@code status} with its health word {@code word} ({@link MachineHealth#status}), for
     * every machine that wears ({@link MachineHealth#worn}: a liquid mover, a dry screw, owner V6 B, code base review M-02, a
     * centrifugal compressor, N2, and a steam turbine, N4): FAILED first while it stands failed, else LIQUID, LOW FLOW,
     * CAVITATION, GAS, WET GAS or WET EXHAUST last (W10b, W10d, owner decision D37); its health and
     * suction have their meters (the view's Pump). A control that does not wear keeps its line.
     */
    static String withHealth(String status,FlowControl control,String word){return withHealth(status,control,word,false);}
    /** {@link #withHealth} for a machine of constructed equipment ({@code constructed}): it is repaired with the Equipment Constructor, not a kit (batch 2026-11-16-fouling-corrosion). */
    static String withHealth(String status,FlowControl control,String word,boolean constructed) {
        if(!MachineHealth.worn(control)||word.isEmpty())return status;
        return word.equals("FAILED")?(constructed?"FAILED: repair with the Equipment Constructor / ":"FAILED: use a repair kit / ")+status:status+" / "+word;
    }
    /** Island {@code island} as it is stored, materialising nothing: what a watch's replay reads (batch 2026-11-10-custom-shader-system). */
    IslandCoordinator.Snapshot storedIsland(long island){return onWorldList(island,runtime.coordinator().observe(island));}
    /** Island {@code island} as a presentation reads it, on the world list (V2 stage 5): every view, display and wire vector
     * stays on the network package's whole list whatever the island carries. */
    IslandCoordinator.Snapshot presentation(long island){return onWorldList(island,runtime.coordinator().presentation(island));}
    /** A device or desalter nozzle's island as last presented, or null where it lies in none: a DCS's plant sheet. */
    public IslandCoordinator.Snapshot presentedIsland(long node){owned();Long owner=sheetIslandOwner(node);return owner==null?null:presentation(owner);}
    /** The committed graph and measurements on the world component list, with no certified preview. */
    public IslandCoordinator.Snapshot acceptedIsland(long node) {
        owned();
        Long owner = sheetIslandOwner(node);
        return owner == null ? null : onWorldList(owner, runtime.coordinator().observe(owner));
    }
    /** A device or desalter nozzle's island as stored, or null where it lies in none: its graph's identities and
     * pipe ends are the presented graph's ({@link #presentedIsland}), with nothing materialised or padded (brief 23: a DCS's
     * plant-sheet key reads only these). */
    public IslandCoordinator.Snapshot islandShape(long node){owned();Long owner=sheetIslandOwner(node);return owner==null?null:runtime.coordinator().observe(owner);}
    private Long sheetIslandOwner(long node){return node<0?registry.portOwner(node):registry.owner(node);}
    /** The compiled topology's neighbor across a connected physical contact. */
    public Long connectedDevice(PhysicalFluidTopology.Device device,PhysicalFluidTopology.Contact contact){
        owned();
        return PhysicalFluidTopology.connectedDevice(topology::activeAt,WorldTopologyLedger.Registration::device,device,contact);
    }
    /** Tank {@code tank}'s compiled pipes and the nozzle cell and outward face each meets it at (brief 13's plant sheet). */
    public Map<Long,PhysicalFluidTopology.Contact> tankContacts(long tank){owned();return registry.tankContacts(tank);}
    /** The compiled pipes device {@code device} lies on (brief 13: where a sensor on a pipe stands on the plant sheet). */
    public List<Long> pipeIds(long device){owned();var out=new ArrayList<Long>();for(var v:registry.pipeViews(device))out.add(v.pipeId());return out;}
    /** Diverter valves folded into a compiled pipe, ordered from the pipe's first node toward the second. */
    public List<PhysicalFluidTopology.DiverterWaypoint> pipeDiverters(long island,long pipe){owned();return registry.pipeDiverters(island,pipe);}
    private IslandCoordinator.Snapshot onWorldList(long island,IslandCoordinator.Snapshot snapshot){return shownIslands.of(snapshot,runtime.coordinator().model(island),model);}
    /** {@code islands} caches island reads, so one bucket reads each island once however many of its devices it presents. */
    /**
     * One presented island's lookups for a bucket's views (code base review R2): its nodes and pipes by identity, each node's
     * pipes in order, the interval's pipe histories by pipe and HEAT bookings by node, and the control constraint sets. Built
     * once per island per bucket; every lookup gives what the scan it replaces found (identities are unique in a graph, and
     * sums run in the same order).
     */
    static final class ViewIndex {
        final IslandCoordinator.Snapshot snapshot;
        final Map<Long,Integer> nodes=new HashMap<>(),pipes=new HashMap<>();
        /** Per node index, the pipes that touch it, in ascending order. */
        final List<List<Integer>> incident;
        final Map<Long,List<PipeTransfer>> transfers=new HashMap<>();
        private final Map<Long,Double> heat=new HashMap<>();
        private Map<Long,PassiveStepSolver.PipeObservation> observations;
        private BitSet dependent,standing;
        ViewIndex(IslandCoordinator.Snapshot snapshot) {
            this.snapshot=snapshot;var graph=snapshot.graph();
            incident=new ArrayList<>(graph.reservoirs().size());
            for(int i=0;i<graph.reservoirs().size();i++){nodes.put(graph.reservoirs().get(i).id(),i);incident.add(new ArrayList<>(2));}
            for(int i=0;i<graph.pipes().size();i++){var p=graph.pipes().get(i);pipes.put(p.id(),i);incident.get(p.first()).add(i);incident.get(p.second()).add(i);}
            snapshot.lastResult().ifPresent(r->{
                for(var t:r.pipeTransfers())transfers.computeIfAbsent(t.pipeId(),k->new ArrayList<>()).add(t);
                // From 0.0, in booking order: the sum the scan made (0.0 + -0.0 is 0.0, as there).
                for(var b:r.boundaries())if(b.kind()==com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer.Kind.HEAT)heat.put(b.nodeId(),heat.getOrDefault(b.nodeId(),0.0)+b.totalEnergyJoule());
            });
        }
        /** The pipes touching node {@code node}, or none for -1 (a device not in the graph). */
        List<Integer> incident(int node){return node<0?List.of():incident.get(node);}
        /** The heat node {@code node}'s HEAT boundaries booked over the interval, J (0 for none). */
        double heat(long node){return heat.getOrDefault(node,0.0);}
        PassiveStepSolver.PipeObservation observation(long pipe) {
            if(observations==null) {
                observations=new HashMap<>();
                snapshot.lastResult().ifPresent(result->result.observations().forEach(row->observations.put(row.pipe(),row)));
            }
            return observations.get(pipe);
        }
        BitSet dependent(){if(dependent==null)dependent=ControlConstraints.dependent(snapshot.graph());return dependent;}
        BitSet standing(){if(standing==null)standing=ControlConstraints.standing(snapshot.graph());return standing;}
    }
    /**
     * Why this connection carries nothing, in the words the solver used, for the device status a
     * player reads. The event integrator names the connection and the two velocities in the reason
     * it records against every closure, and a closure the interval started with is recorded again
     * each interval, so the account stays true for as long as the connection is shut. Nothing else
     * carries it: the blocked mask on the pipe says only that something closed it.
     *
     * <p>The status line is bounded and wraps to three lines on the screen, so this stays to one
     * short clause. A reason with no velocity of its own - a population limit, a stopped filter -
     * is named without one rather than with two zeroes, and an unrecognised or missing record
     * falls back to the bare text the mask alone justifies.
     */
    static String solidClosure(long pipeId,Map<String,Integer> reasons) {
        for(String key:reasons.keySet()) {
            if(!key.startsWith(SOLID_CLOSURE)||!key.contains("; pipe="+pipeId+";"))continue;
            int end=key.indexOf(';',SOLID_CLOSURE.length());if(end<0)break;
            double velocity=closureField(key,"; velocity="),minimum=closureField(key,"; deposition=");
            return SOLID_CLOSURE+key.substring(SOLID_CLOSURE.length(),end)
                    +(minimum>0?" ("+speed(velocity)+" m/s, needs "+speed(minimum)+" m/s)":"");
        }
        return "blocked with solid";
    }
    private static final String SOLID_CLOSURE="blocked with solid: ";
    private static double closureField(String key,String token) {
        int at=key.indexOf(token);if(at<0)return 0;
        int end=key.indexOf(';',at+token.length());
        try{return Double.parseDouble(key.substring(at+token.length(),end<0?key.length():end));}catch(RuntimeException unreadable){return 0;}
    }
    private static String speed(double value) {
        return String.format(java.util.Locale.ROOT,Math.abs(value)>=.01?"%.2f":"%.2e",value);
    }
    /** A node as a status line names it: a device by kind and position, anything else as the pipe junction it is. */
    String deviceLabel(long id) {
        var registration=topology.active().get(id);if(registration==null)return "pipe junction "+id;
        var p=registration.device().position();return registration.device().kind().name().toLowerCase(java.util.Locale.ROOT)+" at "+p.x()+", "+p.y()+", "+p.z();
    }
    /**
     * One WARN per island per phase hold, a phase set the network cannot carry (D21 option C; the coordinator
     * rate-limits repeats of the same island and hold): where, which package, its reason key and state, and what to do
     * about it. Leaving a data range is no hold (owner rule of 2026-10-16).
     */
    private void phaseHeld(long island,com.wormzjl.icheme.science.fluid.thermo.ThermoHold hold,String where,boolean parked) {
        String dimension="unknown";
        var members=registry.members(island);if(!members.isEmpty()){var record=topology.active().get(members.getFirst());if(record!=null)dimension=record.device().position().dimension();}
        Object node=hold.node()==com.wormzjl.icheme.science.fluid.thermo.ThermoHold.NO_NODE?"unknown":hold.node();String device=where.isEmpty()?"unknown":where;
        IChemE.LOGGER.warn("fluid_island={} dimension={} node={} device={} status=PHASE_HOLD code={} package={} temperature={} pressure={} waits_for_inputs={} detail={} action=Change what the island mixes or the conditions it holds: the network carries one hydrocarbon liquid, one vapour, water and the package's crystals",
                island,dimension,node,device,hold.reasonKey().substring(com.wormzjl.icheme.science.fluid.thermo.ThermoHold.REASON_PREFIX.length()),hold.packageId(),hold.temperature(),hold.pressure(),parked,hold.getMessage());
        holdLine(island,runtime.coordinator().observe(island).clock().committedTick(),"PHASE_HOLD device="+device+" waits_for_inputs="+parked+" detail="+hold.getMessage());
    }
    /** One WARN per job cut off at its limit: what it had done and the sets it was dispatched with, which no other record keeps. */
    private void cutOff(long island,IslandClock.Slice slice,String done,String sets) {
        IChemE.LOGGER.warn("fluid_island={} status=CUT_OFF slice={}-{} {} sets={}",island,slice.startTick(),slice.endTick(),done,sets);
        holdLine(island,slice.startTick(),"CUT_OFF slice="+slice.startTick()+"-"+slice.endTick()+" "+done);
    }
    /** One hold line into this session's history (a hold report's last section), the oldest dropped past {@link HoldReport#HISTORY}. */
    private void holdLine(long island,long committed,String status) {
        holdLines.addLast("fluid_island="+island+" committed_tick="+committed+" online_tick="+topology.onlineTick()+" status="+status);
        while(holdLines.size()>HoldReport.HISTORY)holdLines.removeFirst();
    }
    /** Whether {@code player} may run {@code /icheme report} and is told of an unsolvable hold: level 2, or the single-player owner. */
    public static boolean mayReport(net.minecraft.server.level.ServerPlayer player) {
        return player.hasPermissions(2)||player.server.isSingleplayerOwner(player.getGameProfile());
    }
    /**
     * The unsolvable-hold notice (batch 2026-12-01-hold-report, plan 2.1): when a changed island's hold is unsolvable
     * ({@link IslandCoordinator#unsolvable}), one chat line to each player who may report it, at most once per
     * {@link HoldReport#NOTICE_TICKS} online ticks for the whole world (island ids change at every replacement).
     */
    private void noticeUnsolvable(List<IslandCoordinator.Snapshot> changed) {
        var coordinator=runtime.coordinator();
        var held=changed.stream().filter(s->coordinator.unsolvable(s.id())).findFirst().orElse(null);
        if(held==null)return;
        var players=server.getPlayerList().getPlayers().stream().filter(FluidWorldAuthority::mayReport).toList();
        if(players.isEmpty()||!holdNotice.due(topology.onlineTick()))return;
        String status=held.status().length()>120?held.status().substring(0,120)+"...":held.status();
        var command=net.minecraft.network.chat.Component.literal("/icheme report").withStyle(style->style.withUnderlined(true).withColor(net.minecraft.ChatFormatting.AQUA)
                .withClickEvent(new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.SUGGEST_COMMAND,"/icheme report")));
        var text=net.minecraft.network.chat.Component.translatable("message.icheme.hold.notice",held.id(),status,command);
        for(var player:players)player.sendSystemMessage(text);
    }
    /** An eligible player logged in: the next unsolvable hold is announced at once. */
    public void holdNoticeReset(){owned();holdNotice.reset();}
    /**
     * A hold report of the fluid world now (plan 4.2a), prepared on the server thread for {@link HoldReport.Prepared#write}
     * on an IO thread; empty, with nothing captured, when no island's hold is unsolvable. The capture is the save's own
     * ({@link #capture}): it starts no solve and advances no time.
     */
    public Optional<HoldReport.Prepared> report(java.nio.file.Path folder,String name,List<String> environment) {
        owned();var coordinator=runtime.coordinator();
        var unsolvable=new TreeSet<Long>();for(var s:coordinator.observe())if(coordinator.unsolvable(s.id()))unsolvable.add(s.id());
        if(unsolvable.isEmpty())return Optional.empty();
        var captured=capture();
        java.util.function.Function<Long,List<String>> members=id->{var labels=new ArrayList<String>();for(long device:registry.members(id))labels.add(deviceLabel(device));return labels;};
        var text=HoldReport.text(environment,captured,unsolvable,id->{try{return coordinator.metrics(id);}catch(RuntimeException gone){return Optional.empty();}},members,List.copyOf(holdLines));
        return Optional.of(HoldReport.prepare(folder,name,text,captured,this::model));
    }
    /** The world side of {@link FluidPresentation}: ownership, views, loaded block entities and menu delivery. */
    private final class PresentationHost implements FluidPresentation.Host<com.wormzjl.icheme.world.inventory.FluidDeviceMenu> {
        public long key(long device){return bucketKey(device);}
        public long revision(long device){var record=registrations().get(device);return record==null?-1:record.revision();}
        public boolean eventPending(UUID event){for(var queued:topology.events())if(queued.id().equals(event))return true;return false;}
        public String eventRefusal(UUID event){return refusedEvents.remove(event);}
        public boolean open(com.wormzjl.icheme.world.inventory.FluidDeviceMenu menu) {
            var player=menu.serverPlayer();return player!=null&&!player.hasDisconnected()&&player.containerMenu==menu&&menu.stillValid(player);
        }
        public FluidView view(long device,Map<Long,IslandCoordinator.Snapshot> islands){
            var view=views.view(device,islands);
            var record=registrations().get(device);
            if(record!=null&&(record.device().kind()==TopologyCompiler.Kind.PIPE||record.device().filter()||record.device().kind()==TopologyCompiler.Kind.VOID)&&view.pipeInfo()==null)
                view=view.withPipeInfo(FluidView.PipeInfo.empty(componentNames.size()));
            if(record!=null){
                var data=com.wormzjl.icheme.network.FluidNetwork.snapshot(FluidWorldAuthority.this,record,view);
                publishedMenuData.put(device,new PublishedMenu(data,controlFacts.topologyRevision()));
            }
            return view;
        }
        public long replay(com.wormzjl.icheme.world.inventory.FluidDeviceMenu menu,long device){
            var cached=publishedMenuData.get(device);if(cached==null)return -1;
            var data=cached.data();
            // A pending bucket will publish new link information after a cable edit. Replaying the old choices would misstate the wiring.
            if(data.valve()!=null&&data.valve().sensors()!=null&&cached.controlTopology()!=controlFacts.topologyRevision())return -1;
            com.wormzjl.icheme.network.FluidNetwork.deliver(menu,true,data,List.of());
            return data.view().inputRevision();
        }
        /** Binds a loaded block entity that does not yet carry its identity, then hands it the view. Never loads a chunk. */
        public boolean present(long id,java.util.function.Supplier<FluidView> view) {
            var record=registrations().get(id);if(record==null)return false;var p=record.device().position();var level=server.getLevel(dimension(p.dimension()));if(level==null)return false;
            // A rack lane has no screen and no view receiver: its rack draws it from its own copy.
            if(p.lane()!=0)return false;
            var pos=new BlockPos(p.x(),p.y(),p.z());if(!level.hasChunkAt(pos))return false;
            // A drum's node cell carries the identity it was built with; it is never bound here.
            if(!record.device().ports().isEmpty()) {
                if(level.getBlockEntity(pos) instanceof FluidView.Receiver receiver&&receiver.fluidIdentity()==id){unboundBindings.remove(id);var presented=view.get();
                    // The roof glides from the level the node cell saved: read before the cell takes this view (publishTank).
                    if(record.spec().open())displays.publishTank(record,level,pos,presented);
                    receiver.acceptFluidView(presented);instruments.publish(id,presented);
                    var heat=record.device().heat();
                    if(heat!=null&&heat.fans()) {
                        long column=record.device().suspendedBy();
                        var reading=presented.heat();
                        double fans=column!=0?columns.fanSpeed(column,id):reading!=null&&reading.fans()!=null?reading.fans():0;
                        displays.publishFan(record,level,pos,fans);
                    } else displays.publishMover(record,level,pos);
                    return true;}
                if(unboundBindings.add(id))IChemE.LOGGER.warn("fluid_binding={} status=UNBOUND detail=Loaded vessel cell mismatch; saved inventory and topology retained",id);
                return false;
            }
            if(!(level.getBlockState(pos).getBlock() instanceof com.wormzjl.icheme.world.level.block.FluidDeviceBlock block)||block.kind()!=record.device().kind()) {
                if(unboundBindings.add(id))IChemE.LOGGER.warn("fluid_binding={} status=UNBOUND detail=Loaded block mismatch; saved inventory and topology retained",id);
                return false;
            }
            unboundBindings.remove(id);
            if(level.getBlockEntity(pos) instanceof com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity entity&&entity.fluidIdentity()!=id)entity.bindIdentity(id);
            if(!(level.getBlockEntity(pos) instanceof FluidView.Receiver receiver)||receiver.fluidIdentity()!=id)return false;
            var presented=view.get();receiver.acceptFluidView(presented);instruments.publish(id,presented);
            if(com.wormzjl.icheme.world.level.block.FluidDeviceBlock.hasSightGlass(level.getBlockState(pos)))displays.publishSightGlass(record,level,pos,presented);
            else displays.forgetSightGlass(id);
            // An in-line mover's state (W10c, owner 2026-11-04): a pump's crackle and churn for its watchers.
            if(record.device().control() instanceof FlowControl.Mover)displays.publishMover(record,level,pos);
            return true;
        }
        public void failed(long device,RuntimeException failure){IChemE.LOGGER.error("fluid_presentation device={} status=FAILED detail=The view could not be presented at its bucket",device,failure);}
        public void deliver(com.wormzjl.icheme.world.inventory.FluidDeviceMenu menu,long device,boolean withStatic,FluidView view,List<FluidPresentation.Reply> replies) {
            var cached=publishedMenuData.get(device);
            if(cached!=null)com.wormzjl.icheme.network.FluidNetwork.deliver(menu,withStatic,cached.data(),replies);
        }
    }
    /** The world side of {@link PhysicalRegistry}: the runtime's islands, players for recoveries, and what a commit changes here. */
    /** The shaft trains' world side (W3): a governor valve's edit as a queued ledger event, a turbine's speed sensor, a shaft block's size where loaded. */
    private final class ShaftHost implements ShaftTrains.Host {
        @Override public Set<Long> linked(long motor){return controls().connectedHosts(motor);}
        @Override public void removed(long id){controls().removeHost(id);}
        @Override public DriveOrder order(long unit){return controls().order(unit);}
        @Override public void output(PhysicalFluidTopology.Position port,double rpm,double watts) {
            var level=server.getLevel(dimension(port.dimension()));if(level==null)return;
            var pos=new BlockPos(port.x(),port.y(),port.z());if(!level.hasChunkAt(pos))return;
            if(level.getBlockEntity(pos) instanceof com.wormzjl.icheme.world.level.block.ShaftParts.Coupling bridge)bridge.output(rpm,watts);
        }
        @Override public void edit(long device,FlowControl.ControlValve control) {
            var r=registrations().get(device);if(r==null)return;
            FluidWorldAuthority.this.edit(device,r.revision(),r.device().withControl(control),r.spec());
        }
        @Override public UUID speedSensor(long turbine){return instruments.speedSensor(turbine);}
        /** A coupling's block entity takes its impact where its chunk is loaded (W6b); a reloaded one reports again and is sent it again. */
        @Override public void stress(PhysicalFluidTopology.Position coupling,double impact) {
            var level=server.getLevel(dimension(coupling.dimension()));if(level==null)return;
            var pos=new BlockPos(coupling.x(),coupling.y(),coupling.z());if(!level.isLoaded(pos))return;
            if(level.getBlockEntity(pos) instanceof com.wormzjl.icheme.world.level.block.ShaftParts.Coupling c)c.stressImpact(impact);
        }
        @Override public void resize(PhysicalFluidTopology.Position shaft,int pixels) {
            var level=server.getLevel(dimension(shaft.dimension()));if(level==null)return;
            var pos=new BlockPos(shaft.x(),shaft.y(),shaft.z());if(!level.hasChunkAt(pos))return;
            var state=level.getBlockState(pos);
            if(state.getBlock() instanceof com.wormzjl.icheme.world.level.block.ShaftBlock&&state.getValue(com.wormzjl.icheme.world.level.block.ShaftBlock.SIZE)!=pixels)
                level.setBlock(pos,state.setValue(com.wormzjl.icheme.world.level.block.ShaftBlock.SIZE,pixels),net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
            // A creative motor's stub draws its train's machines' size (batch 2026-11-28-engine-equipment-tweaks).
            int stub=Math.max(2,Math.min(8,pixels));
            if(state.getBlock() instanceof com.wormzjl.icheme.world.level.block.CreativeMotorBlock&&state.getValue(com.wormzjl.icheme.world.level.block.CreativeMotorBlock.SIZE)!=stub)
                level.setBlock(pos,state.setValue(com.wormzjl.icheme.world.level.block.CreativeMotorBlock.SIZE,stub),net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        }
        /** A driven machine's drawn shaft size, px: its built shape's driven shaft end (the first end where it has none). */
        @Override public int drawnPixels(ShaftUnit unit) {
            var shape=SavedEquipment.at(FluidWorldAuthority.this,unit.position());if(shape==null)return 0;
            var ends=com.wormzjl.icheme.science.equipment.ShapeRasterizer.shafts(shape);if(ends.isEmpty())return 0;
            for(var end:ends)if(end.role()==com.wormzjl.icheme.science.equipment.EquipmentShape.ShaftEnd.Role.DRIVEN_INPUT)return end.pixels();
            return ends.getFirst().pixels();
        }
    }
    private final class RegistryHost implements PhysicalRegistry.Host {
        @Override public Runnable prepareRupture(WorldTopologyLedger.Registration r,PassiveNetwork.Reservoir stock) {
            var measured=contents(r,stock);
            return ()->{
                var spilled=emit(measured);
                var level=serverLevel(r.device().position().dimension());
                if(level!=null)com.wormzjl.icheme.runtime.pollution.BurstPipes.released(level,cell(r),spilled);
            };
        }
        public IslandCoordinator coordinator(){return runtime.coordinator();}
        public void topology(String name,Set<UUID> events,Set<Long> affected,List<IslandCoordinator.Replacement> replacements,long committed,long online,
                             Map<Long,PassiveNetwork.Reservoir> additions,Set<Long> removals,Map<Long,InlineFilter> releasedFilters,Runnable commit) {
            runtime.topology(dimension(name),events,affected,replacements,model,committed,online,additions,removals,releasedFilters,commit);
            affected.forEach(shownIslands::forget);
        }
        public boolean acceptsRecovery(UUID player){var online=server.getPlayerList().getPlayer(player);return online!=null&&online.getInventory().getFreeSlot()>=0;}
        @Override public boolean fouling(){return IChemE.integritySettings().fouling();}
        @Override public Set<String> portCompounds(long port,java.util.function.LongFunction<WorldTopologyLedger.Registration> registration){
            // A cut unit's port: the unit's kind, as the compile holds its registration, decides, never the slot (batch review F1).
            // A boiler's safety outlet too (D4): a generator of its RELIEF account.
            if(UnitPorts.owner(port)!=0) {
                var unit=registration.apply(UnitPorts.owner(port));
                if(BoilerCut.cut(unit))return boilers==null?Set.of():boilers.compoundsOf(port);
                if(DesalterCut.cut(unit))return desalters==null?Set.of():desalters.compoundsOf(port);
                if(ReactorCut.cut(unit))return reactors==null?Set.of():reactors.compoundsOf(port);
                if(PurifierCut.cut(unit))return purifiers==null?Set.of():purifiers.compoundsOf(port);
                if(StorageCut.cut(unit))return storages==null?Set.of():storages.compoundsOf(port);
                if(CheckCut.valve(unit))return checks==null?Set.of():checks.compounds(port);
                return Set.of();
            }
            var column=columns==null?Set.<String>of():columns.compounds(port);var still=stills==null?Set.<String>of():stills.compounds(port);
            var converter=converters==null?Set.<String>of():converters.compounds(port);
            if(towers!=null&&towers.holds(port))return towers.compounds(port);
            if(still.isEmpty()&&converter.isEmpty())return column;if(column.isEmpty()&&converter.isEmpty())return still;if(column.isEmpty()&&still.isEmpty())return converter;
            var all=new java.util.TreeSet<>(column);all.addAll(still);all.addAll(converter);return all;
        }
        public void refused(UUID event,String reason){refuseEvent(event,reason);}
        public void committed(Set<Long> removed,Set<Long> recompiled) {
            // A removed exchanger takes its heat in transit along (plan section 5.2): its sides leave in one event, keyed by the lower.
            for(long device:removed)topology.removedHeat(runtime.coordinator().removeTransit(PhysicalFluidTopology.sideIdentity(device)));
            unboundBindings.removeAll(removed);publishedMenuData.keySet().removeAll(removed);for(long device:removed)displays.removed(device);
            columns.committed();
            // A batch still whose pot left takes its head's accounts along, booked as destroyed (batch 2026-11-09-batch-distiller).
            // Its accounts' tags by id (WP7b): an account of none stated is made explicit in the facts it leaves with.
            for(long device:removed){var s=topology.still(device);if(s!=null){topology.removeStill(device,Stills.explicit(s,model.tagModel()));stills.removed(device);}}
            // A converter whose vessel left leaves with it (W3); its Forge tank goes with the block. Swept against the registry,
            // not the batch's removals: a converter placed and broken before its registration applied never had an active vessel.
            if(!topology.converters().isEmpty())for(long id:List.copyOf(topology.converters().keySet()))if(!registrations().containsKey(id))converters.remove(id);
            // Every recompiled device's cached snapshot predates the change, and one left in no island (a pipe whose only
            // tank was broken) gets no publication that would mark it: each is marked for its next bucket, which presents
            // its new view (its replacement island, or "no hydraulic boundary"); an opening menu waits for that bucket.
            publishedMenuData.keySet().removeAll(recompiled);displays.recompiled(recompiled);for(long device:recompiled)markDeviceAndExchangerPartner(device);
            // Open menus follow their devices to the replacement islands' buckets.
            presentation.rekey();
            // A committed edit is drawn now: a loaded pipe takes its registered bore, and its neighbours their faces.
            for(long device:recompiled)drawn(device);
        }
        private void drawn(long device) {
            var record=registrations().get(device);if(record==null)return;var p=record.device().position();var level=server.getLevel(dimension(p.dimension()));if(level==null)return;
            var pos=new BlockPos(p.x(),p.y(),p.z());
            if(!level.isLoaded(pos))return;
            if(level.getBlockEntity(pos) instanceof com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity entity)entity.refreshGeometry(record.device().geometry().diameter(),false);
            else if(p.lane()!=0&&level.getBlockEntity(pos) instanceof com.wormzjl.icheme.world.level.block.entity.PipeRackBlockEntity rack)rack.refresh(true);
        }
    }
    /** A certified island's materialisation: only accounting (the diagnostic observer) and the save mark need it.
     * It queues no view refresh of its own. */
    private void replayed(List<IslandCoordinator.Snapshot> changed) {
        for(var island:changed)shownIslands.forget(island.id());
        if(observer!=null){var timings=new HashMap<Long,IslandCoordinator.Metrics>();for(var island:changed)runtime.coordinator().metrics(island.id()).ifPresent(m->timings.put(island.id(),m));observer.accept(changed,Map.copyOf(timings));}
        data.setDirty();
    }
    /** Both nozzle menus use the entire exchanger's accepted view, even while one island is certified. */
    private void markDeviceAndExchangerPartner(long device) {
        presentation.markIfLoaded(device);
        var registered=registrations().get(device);
        var heat=registered==null?null:registered.device().heat();
        if(heat!=null&&heat.partner()>0&&heat.unit()==com.wormzjl.icheme.science.equipment.HeatSides.Unit.EXCHANGER)
            presentation.markIfLoaded(heat.partner());
    }
    private void published(List<IslandCoordinator.Snapshot> changed) {
        for(var island:changed)shownIslands.forget(island.id());
        if(observer!=null){var timings=new HashMap<Long,IslandCoordinator.Metrics>();for(var island:changed)runtime.coordinator().metrics(island.id()).ifPresent(m->timings.put(island.id(),m));observer.accept(changed,Map.copyOf(timings));}
        // A phase hold has its own, rate-limited line with the full detail (phaseHeld); every other hold keeps this one.
        data.setDirty();var ids=new HashSet<Long>();for(var snapshot:changed){ids.add(snapshot.id());if(snapshot.status().startsWith("HELD")&&!snapshot.status().startsWith(com.wormzjl.icheme.runtime.ProcessSolveJobs.PHASE_HOLD)){IChemE.LOGGER.warn("fluid_island={} committed_tick={} status={}",snapshot.id(),snapshot.clock().committedTick(),snapshot.status());
            holdLine(snapshot.id(),snapshot.clock().committedTick(),snapshot.status());}}
        // The controllers' mark only (control system, brief 4): the boxes on these islands scan at the next decision point.
        if(controls!=null)controls.committed(ids);
        noticeUnsolvable(changed);
        // Only loaded devices are marked; their bucket presents them. A publication itself pushes nothing.
        for(long island:ids)for(long physical:registry.members(island))markDeviceAndExchangerPartner(physical);
        // A desalter unit's vessel is no island's member: it is presented with its port islands (batch 2026-11-26-desalter-unit).
        for(long unit:topology.desalters().keySet())for(var nozzle:DesalterCut.Nozzle.values()){Long port=registry.portOwner(DesalterCut.port(unit,nozzle).id());if(port!=null&&ids.contains(port)){presentation.markIfLoaded(unit);break;}}
        for(long unit:topology.boilers().keySet())for(var nozzle:BoilerCut.Nozzle.values()){Long port=registry.portOwner(BoilerCut.identity(unit,nozzle,true));if(port!=null&&ids.contains(port)){presentation.markIfLoaded(unit);break;}}
        for(long unit:topology.purifiers().keySet())for(var nozzle:PurifierCut.Nozzle.values()){Long port=registry.portOwner(PurifierCut.identity(unit,nozzle,true));if(port!=null&&ids.contains(port)){presentation.markIfLoaded(unit);break;}}
        for(long unit:topology.storages().keySet())for(var nozzle:StorageCut.Nozzle.values()){Long port=registry.portOwner(StorageCut.identity(unit,nozzle,true));if(port!=null&&ids.contains(port)){presentation.markIfLoaded(unit);break;}}
        for(long unit:topology.reactors().keySet())for(var nozzle:ReactorCut.Nozzle.values()){Long port=registry.portOwner(ReactorCut.identity(unit,nozzle,true));if(port!=null&&ids.contains(port)){presentation.markIfLoaded(unit);break;}}
        if(options.debugChat()&&(lastDebugChat==Long.MIN_VALUE||topology.onlineTick()-lastDebugChat>=20)) {
            changed.stream().filter(s->s.status().startsWith("HELD")).findFirst().ifPresent(s->{
                lastDebugChat=topology.onlineTick();String message="Fluid network "+s.id()+": "+s.status();if(message.length()>180)message=message.substring(0,180)+" (see log)";
                var text=net.minecraft.network.chat.Component.literal(message);for(var player:server.getPlayerList().getPlayers())player.sendSystemMessage(text);
            });
        }
    }
    @Override public void close(){owned();if(closed)return;closed=true;chunks.clear();publishedMenuData.clear();shownIslands.clear();
        // The tanks' glides and the chimneys' states are not cleared at close (as before R9); no watcher list is.
        displays.clearPublished();
        noise.clear();displays.clearWatches();runtime.close();data.setDirty();}

    /**
     * Which players watch which devices of one {@link Display} (the request path R-B of the engine-owned presentation
     * rule, owner decision FR4): a client asks for each one it has loaded within range; the server replays its last
     * published display at once and sends it again at each of its island's presentation buckets until the client
     * unwatches it, leaves its range or disconnects. Nothing is sent to a player who did not ask. At most
     * {@link com.wormzjl.icheme.network.FluidNetwork#MAXIMUM_WATCHED} of a kind per player.
     */
    static final class Watchers {
        private final Map<Long,Set<UUID>> byDevice=new HashMap<>();
        private final Map<UUID,Set<Long>> byPlayer=new HashMap<>();

        /** Starts {@code player} watching {@code device}; false when it already does or watches its maximum. */
        public boolean watch(UUID player,long device) {
            var devices=byPlayer.computeIfAbsent(player,k->new HashSet<>());
            if(devices.contains(device)||devices.size()>=com.wormzjl.icheme.network.FluidNetwork.MAXIMUM_WATCHED)return false;
            devices.add(device);byDevice.computeIfAbsent(device,k->new HashSet<>()).add(player);
            return true;
        }
        public void unwatch(UUID player,long device) {
            var devices=byPlayer.get(player);if(devices!=null&&devices.remove(device)&&devices.isEmpty())byPlayer.remove(player);
            var players=byDevice.get(device);if(players!=null&&players.remove(player)&&players.isEmpty())byDevice.remove(device);
        }
        /** Ends every subscription of {@code player} (it disconnected). */
        public void forget(UUID player) {
            var devices=byPlayer.remove(player);if(devices==null)return;
            for(long device:devices){var players=byDevice.get(device);if(players!=null&&players.remove(player)&&players.isEmpty())byDevice.remove(device);}
        }
        /** Ends every subscription to {@code device} (it is gone). */
        public void remove(long device) {
            var players=byDevice.remove(device);if(players==null)return;
            for(var player:players){var devices=byPlayer.get(player);if(devices!=null&&devices.remove(device)&&devices.isEmpty())byPlayer.remove(player);}
        }
        /** The players watching {@code device}, a copy (empty for none). */
        public Set<UUID> watchers(long device){var players=byDevice.get(device);return players==null?Set.of():Set.copyOf(players);}
        /** The devices {@code player} watches, a copy (empty for none). */
        public Set<Long> devices(UUID player){var devices=byPlayer.get(player);return devices==null?Set.of():Set.copyOf(devices);}
        public int watched(UUID player){var devices=byPlayer.get(player);return devices==null?0:devices.size();}
        /** Every watched device, a copy. */
        public Set<Long> devices(){return Set.copyOf(byDevice.keySet());}
        /** Whether no device is watched ({@link #devices()} is empty), without a copy. */
        public boolean empty(){return byDevice.isEmpty();}
    }
}
