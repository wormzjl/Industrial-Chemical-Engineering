package com.wormzjl.icheme.world.level.block.entity;

import com.wormzjl.icheme.registry.ModBlockEntities;
import com.wormzjl.icheme.runtime.fluid.*;
import com.wormzjl.icheme.runtime.instrument.InstrumentHosts;
import com.wormzjl.icheme.science.equipment.LineGeometry;
import com.wormzjl.icheme.science.equipment.PipeSizes;
import com.wormzjl.icheme.science.equipment.RackGeometry;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.world.inventory.FluidDeviceMenu;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import com.wormzjl.icheme.world.level.block.ExchangerPipeConnection;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock;
import com.wormzjl.icheme.world.level.block.Positions;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

import java.util.Arrays;

/**
 * Loaded presentation binding only. No nitrogen, fluid amount, energy, or clock is reconstructed from this TE.
 * Loading and identity binding only mark the device for its presentation bucket; the view arrives with that
 * bucket. The block update this entity sends carries its identity and its drawn geometry, nothing else.
 *
 * <p>Drawn geometry (batch 2026-10-15-custom-equipment-rendering, owner request 2026-10-16): the line bore of a pipe or
 * filter, and for each face the outside diameter of the line met there, as {@link PipeSizes#code} values (0: nothing
 * connects). It is static geometry, not process data: the server refreshes it when the block loads, when a neighbour
 * changes and when a topology commit applies an edit (the engine's schedule), and the update tag carries it like a
 * vessel cell's shape.
 */
public final class FluidDeviceBlockEntity extends ModelledBlockEntity implements com.wormzjl.icheme.runtime.instrument.Instrument.Holder, FluidView.Receiver {
    /** Accessed only by the client-thread lifecycle hooks and renderer, including in an integrated server. */
    private static final java.util.Set<FluidDeviceBlockEntity> CLIENT_GLASSES=java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    public net.neoforged.neoforge.energy.IEnergyStorage energy() {
        if(!(level instanceof net.minecraft.server.level.ServerLevel server))return null;
        var world=com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority.find(server.getServer()).orElse(null);
        return world==null?null:world.electric().port(fluidIdentity());
    }
    /**
     * A liquid hopper's Forge tank (batch 2026-11-15-fluid-interfaces, W4), fill only, on every face no line joins (an
     * outlet); null on any other block, on a client and before it registers.
     */
    public net.neoforged.neoforge.fluids.capability.IFluidHandler hopperTank(net.minecraft.core.Direction side) {
        if(!(level instanceof net.minecraft.server.level.ServerLevel server)||!(getBlockState().getBlock() instanceof com.wormzjl.icheme.world.level.block.FluidDeviceBlock block)||!block.hopper())return null;
        if(side!=null&&getBlockState().getValue(com.wormzjl.icheme.world.level.block.FluidDeviceBlock.connection(side)))return null;
        var world=com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority.find(server.getServer()).orElse(null);
        var u=world==null||identity<=0?null:world.converters().unit(identity);
        return u==null||!u.hopper()?null:new ConverterPort(world.converters().tank(identity),true);
    }
    public static java.util.List<FluidDeviceBlockEntity> clientSightGlasses(){return java.util.List.copyOf(CLIENT_GLASSES);}
    /** Client: the pipes with an open end, which the pipe laying tool marks while it is held. Client thread only; weak, as above. */
    private static final java.util.Set<FluidDeviceBlockEntity> CLIENT_OPEN_ENDS=java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    public static java.util.List<FluidDeviceBlockEntity> clientOpenEnds(){return java.util.List.copyOf(CLIENT_OPEN_ENDS);}
    private static final java.util.Set<FluidDeviceBlockEntity> CLIENT_EXCHANGER_PORTS = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    public static java.util.List<FluidDeviceBlockEntity> clientExchangerPorts() { return java.util.List.copyOf(CLIENT_EXCHANGER_PORTS); }

    private void trackOpenEnds() {
        if (level == null || !level.isClientSide()) return;
        com.wormzjl.icheme.ClientHooks.client().moverTracked(this);
        if (openEnds() != 0) CLIENT_OPEN_ENDS.add(this); else CLIENT_OPEN_ENDS.remove(this);
        if (clientExchangerConnection > 0) CLIENT_EXCHANGER_PORTS.add(this); else CLIENT_EXCHANGER_PORTS.remove(this);
        if (!name.isEmpty() && nameable()) CLIENT_NAMED.add(this); else CLIENT_NAMED.remove(this);
    }
    /** Client: the named devices, whose tags the client draws (N1). Client thread only; weak, as above. */
    private static final java.util.Set<FluidDeviceBlockEntity> CLIENT_NAMED=java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    public static java.util.List<FluidDeviceBlockEntity> clientNamed(){return java.util.List.copyOf(CLIENT_NAMED);}
    /**
     * The faces where this pipe's line ends open: the blind-flanged end of a dead end (straight on from its one
     * connection, or both ends along its facing when it has none), and a laid pipe's joints that nothing meets any more.
     * A line laid to such a face joins it (plan 4.2). 0 for every other device.
     */
    public int openEnds() {
        if(!(getBlockState().getBlock() instanceof FluidDeviceBlock block)||block.kind()!=TopologyCompiler.Kind.PIPE)return 0;
        if (exchangerConnection() != ExchangerPipeConnection.ORDINARY) return 0;
        int connected=FluidDeviceBlock.connectionMask(getBlockState());
        int dangling=joints==PhysicalFluidTopology.ALL_FACES?0:joints&~connected;
        int dead=connected==0?3<<(getBlockState().getValue(FluidDeviceBlock.FACING).ordinal()&~1):Integer.bitCount(connected)==1?1<<(Integer.numberOfTrailingZeros(connected)^1):0;
        return dangling|dead;
    }
    @Override public void setBlockState(BlockState state) {
        boolean before=FluidDeviceBlock.hasSightGlass(getBlockState());super.setBlockState(state);
        com.wormzjl.icheme.runtime.power.PowerNetwork.loaded(this);
        if(level!=null&&!level.isClientSide())level.invalidateCapabilities(worldPosition);
        if(level!=null&&level.isClientSide()) {
            if(FluidDeviceBlock.hasSightGlass(state))CLIENT_GLASSES.add(this);else CLIENT_GLASSES.remove(this);
            if(before&&!FluidDeviceBlock.hasSightGlass(state))com.wormzjl.icheme.ClientHooks.client().sightGlassForgotten(worldPosition);
            trackOpenEnds();
        }
    }
    /** Model data read while the chunk is meshed. */
    public static final ModelProperty<Drawn> DRAWN = new ModelProperty<>();
    /**
     * What the model needs beyond the block state: the bore, the line met at each face (seven bits each), the faces whose
     * joint is flanged (a bit each: a line meeting equipment or a vessel nozzle), whether this pipe ends a spool, and where
     * the line met at each face leaves the face's centre ({@link LineGeometry.Key#offsets}; a transition pipe's), and the
     * line's primary paint (its pipe) and secondary paint (its flanges), each
     * {@link com.wormzjl.icheme.science.equipment.Paint#BARE} when it has none, and the exposed exchanger
     * terminal's role and outward face, if any.
     */
    public record Drawn(double bore, long faces, int flanged, boolean spool, long offsets, int paint, int secondary,
                        int stationFaces, boolean stationFoot, int exchangerTerminal) {
        public int face(Direction direction) {
            return (int) (faces >>> (7 * direction.ordinal()) & 127);
        }

        public boolean flanged(Direction direction) {
            return (flanged >> direction.ordinal() & 1) != 0;
        }
    }
    /** Bit of a face byte marking a flanged joint; the low seven bits hold the size code. */
    private static final int FLANGED = 128;
    private long identity;
    /** Only a received update tag carries this copy. The world registry owns the pipe membership. */
    private int clientExchangerConnection;
    private int serverExchangerConnection = Integer.MIN_VALUE;

    public int exchangerConnection() {
        return exchangerConnectionCode();
    }

    private int exchangerConnectionCode() {
        if (joints == PhysicalFluidTopology.ALL_FACES || kind() != TopologyCompiler.Kind.PIPE) return ExchangerPipeConnection.ORDINARY;
        if (!(level instanceof ServerLevel server)) return clientExchangerConnection;
        if (identity == 0) return ExchangerPipeConnection.ORDINARY;
        if (serverExchangerConnection == Integer.MIN_VALUE && server.getServer().isSameThread()) {
            var world = FluidWorldAuthority.find(server.getServer()).orElse(null);
            if (world != null) serverExchangerConnection = world.exchangerPipeConnection(identity);
        }
        return serverExchangerConnection == Integer.MIN_VALUE ? ExchangerPipeConnection.ORDINARY : serverExchangerConnection;
    }

    /** A just-built package acquires registry ownership after its pipes get their identities. */
    public void refreshExchangerConnection() {
        serverExchangerConnection = Integer.MIN_VALUE;
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }
    private final com.wormzjl.icheme.runtime.instrument.Instrument.Metadata instruments=new com.wormzjl.icheme.runtime.instrument.Instrument.Metadata();
    @Override public com.wormzjl.icheme.runtime.instrument.Instrument.Metadata instruments(){return instruments;}
    private FluidView lastView;
    private double bore = .05;
    private BlockState drawnState;
    private final byte[] faces = new byte[6];
    /** Drawn state beside {@link #faces}: the off-centre point of the line met at each face, as {@link LineGeometry.Key#offsets}. */
    private long offsets;
    /**
     * The faces this pipe may connect through (batch 2026-10-26-pipe-laying-system), a copy of its registration's joints:
     * drawing reads it, and a block the registry holds no registration for (one placed by a command) registers with it. Saved only
     * when it is not every face, so a hand-placed pipe saves as before.
     */
    private int joints = PhysicalFluidTopology.ALL_FACES;
    /**
     * The paint of a laid line (batch 2026-10-26-pipe-laying-system), 0xRRGGBB, or bare steel: a fact the player chose
     * with the laying tool. The registry holds it; the block keeps a copy to draw, taken at bind ({@link #restatePaint}).
     * Saved only when painted, so a pipe saved before paint existed reads bare, as it looked. This is the primary paint,
     * the pipe's.
     */
    private int paint = com.wormzjl.icheme.science.equipment.Paint.BARE;
    /**
     * The secondary paint, the flanges' (owner request 2026-10-26: primary and secondary, as a vessel has). Saved only when
     * it differs from {@link #paint}, so a pipe saved before it existed reads with its flanges in its paint, as it looked.
     */
    private int secondary = com.wormzjl.icheme.science.equipment.Paint.BARE;
    /**
     * The device's name (batch 2026-11-02-process-simulator, N1), a fact the player chose, kept beside its paint: saved
     * only when named, so a device saved before names reads unnamed. Only a device that opens a screen takes one.
     */
    private String name = com.wormzjl.icheme.science.equipment.DeviceName.NONE;
    public FluidDeviceBlockEntity(BlockPos pos,BlockState state){super(ModBlockEntities.FLUID_DEVICE.get(),pos,state);}
    /** The line's primary paint, its pipe's: 0xRRGGBB, or {@link com.wormzjl.icheme.science.equipment.Paint#BARE}. */
    public int paint(){return paint;}
    /** The line's secondary paint, its flanges': 0xRRGGBB, or {@link com.wormzjl.icheme.science.equipment.Paint#BARE}. */
    public int secondary(){return secondary;}
    /** The device's name, empty when it has none. */
    public String name(){return name;}
    /** Whether this device opens a screen, and so takes a name: a pressure valve, a filter or a mover on a pipe, a pipe with sensors, every other kind. */
    public boolean nameable(){var state=getBlockState();return kind()!=TopologyCompiler.Kind.PIPE||FluidDeviceBlock.hasPressureValve(state)||FluidDeviceBlock.hasFilter(state)||FluidDeviceBlock.hasMover(state)||!instruments.sensors().isEmpty();}
    /**
     * Server: names this device {@code next} (cleaned) and sends it to the clients, as its paint: a fact the registry holds
     * (registry first, W5c C4), which this block keeps a copy of to draw.
     */
    public void rename(String next) {
        String cleaned=com.wormzjl.icheme.science.equipment.DeviceName.clean(next);if(cleaned.equals(name))return;name=cleaned;
        if(identity!=0&&level instanceof ServerLevel server)FluidWorldAuthority.find(server.getServer()).ifPresent(w->w.name(identity,cleaned));
        sync();
    }
    /**
     * Server: the device's name as the registry holds it, as {@link #restatePaint} does for paint. A named block whose
     * device the registry holds unnamed teaches it its name: a world saved before the registry held names. Whether the
     * copy changed.
     */
    private boolean restateName(FluidWorldAuthority world,long id) {
        var held=world.deviceName(id);
        if(held.isEmpty()){if(!name.isEmpty())world.name(id,name);return false;}
        if(held.equals(name))return false;
        name=held;return true;
    }
    /** On bind, the block takes the registry's paint; a painted block teaches the registry its paint only where the registry has none. */
    private boolean restatePaint(FluidWorldAuthority world,long id) {
        var held=world.linePaint(id);
        if(held==null){if(paint!=com.wormzjl.icheme.science.equipment.Paint.BARE||secondary!=com.wormzjl.icheme.science.equipment.Paint.BARE)world.paint(id,paint,secondary);return false;}
        return copyPaint(held);
    }

    /** Takes the finish already written by the server to the registry, including a deliberate return to bare steel. */
    public void applyLinePaint(WorldTopologyLedger.LinePaint finish) {
        if (level instanceof ServerLevel && copyPaint(finish)) sync();
    }

    /** The one place the drawn copy changes: the joined nozzles take their finish from it, so they are told here. */
    private boolean copyPaint(WorldTopologyLedger.LinePaint finish) {
        if (finish.primary() == paint && finish.secondary() == secondary) return false;
        paint = finish.primary();
        secondary = finish.secondary();
        if (level instanceof ServerLevel) EquipmentStructure.refreshNozzleFinishesBeside(level, worldPosition);
        return true;
    }
    /**
     * Server: binds registered device {@code d} at this block, or marks it loaded when already bound; either way the block
     * takes its build facts. A device this block does not stand for, of another kind or not of one block, is not bound:
     * the re-alignment sets the block the registry holds (REGISTRY_FIRST_PLAN.md 4.3). Whether it is bound.
     */
    public boolean bind(FluidWorldAuthority world,PhysicalFluidTopology.Device d) {
        if(!standsFor(d))return false;
        long id=d.id();
        if(identity!=id){bindIdentity(id);return true;}
        world.deviceLoaded(id);if(restatePaint(world,id)|restateName(world,id))sync();
        return true;
    }
    /** Whether this block is the one {@code d} stands as: one block of {@code d}'s kind. */
    public boolean standsFor(PhysicalFluidTopology.Device d){return d.kind()==kind()&&d.ports().isEmpty()&&d.position().lane()==0;}
    @Override public long fluidIdentity(){return identity;}
    public TopologyCompiler.Kind kind(){return ((FluidDeviceBlock)getBlockState().getBlock()).kind();}
    /** The bore the line has at this block: a pipe's or filter's own, else that of a pipe it meets (0 when none). */
    public double bore(){return bore;}
    /** The faces this pipe may connect through; every face for a hand-placed pipe and every other device. */
    public int joints(){return joints;}
    public void bindIdentity(long id) {
        if(id<=0)throw new IllegalStateException("Invalid fluid identity");
        if(level instanceof ServerLevel serverLevel) {
            var world=FluidWorldAuthority.find(serverLevel.getServer()).orElseThrow();
            var p=Positions.of(level,worldPosition);
            var record=world.at(p).orElseThrow();
            if(record.device().id()!=id)throw new IllegalStateException("Fluid identity belongs to a different position");
            if(!standsFor(record.device()))throw new IllegalStateException("Fluid identity belongs to another kind of device");
            bore=record.device().geometry().diameter();joints=record.device().joints();
            restatePaint(world,id);restateName(world,id);computeFaces();
        }
        if (identity != id) serverExchangerConnection = Integer.MIN_VALUE;
        identity=id;com.wormzjl.icheme.runtime.instrument.InstrumentHosts.loaded(this);setChanged();
        if(level instanceof ServerLevel serverLevel){FluidWorldAuthority.find(serverLevel.getServer()).ifPresent(w->w.deviceLoaded(id));level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),2);}
    }
    @Override public void onLoad() {
        super.onLoad();com.wormzjl.icheme.runtime.instrument.InstrumentHosts.loaded(this);
        if(level!=null&&level.isClientSide()&&FluidDeviceBlock.hasSightGlass(getBlockState())){com.wormzjl.icheme.ClientHooks.client().sightGlassForgotten(worldPosition);CLIENT_GLASSES.add(this);}
        trackOpenEnds();
        if(!(level instanceof ServerLevel serverLevel))return;
        FluidWorldAuthority.find(serverLevel.getServer()).ifPresent(world->{
            var p=Positions.of(level,worldPosition);
            world.at(p).ifPresent(record->{
                if(!bind(world,record.device()))return;
                // Drawn geometry: onLoad runs once the chunk is in the level (Level.tickBlockEntities), so its loaded
                // neighbours are readable; a neighbour loaded before this block drew no line here, so both sides refresh.
                // The joints come from the registry, which knows a neighbour in a chunk that is not loaded
                // (FluidDeviceBlock.connectedState); only the sizes drawn at a face read the loaded neighbours.
                refreshGeometry(record.device().geometry().diameter(),true);
            });
        });
    }
    /**
     * Server: the registered bore after a topology commit (or a load), and the faces it changes here and next door. Each
     * neighbour's faces depend on this block's bore only, so the refresh stops one block away.
     */
    public void refreshGeometry(double registeredBore,boolean neighbours) {
        if(!(level instanceof ServerLevel serverLevel))return;
        // Attachment presence follows accepted player input immediately. Lever state still follows commits.
        var world=FluidWorldAuthority.find(serverLevel.getServer()).orElse(null);
        var projected=world==null?null:world.registrations().get(identity);
        var committed=world==null?null:world.committedDevice(identity).orElse(null);
        boolean jointsChanged=false;
        if(projected!=null){
            var d=projected.device();var state=getBlockState();var updated=state;
            if(d.kind()==TopologyCompiler.Kind.PIPE){
                // The joints follow accepted player input at once, as a fitting does.
                if(joints!=d.joints()){joints=d.joints();jointsChanged=true;neighbours=true;}
                // The fitting as the engine classifies it (batch 2026-11-09-drawn-connections): an in-line machine draws
                // as the pump or compressor it is, whatever law it runs.
                updated=FluidDeviceBlock.fitted(updated,d);
                // A lever follows the commit; until there is one it stays as it is drawn.
                if(d.cutoff()!=PhysicalFluidTopology.Cutoff.NONE)
                    updated=updated.setValue(FluidDeviceBlock.FITTING,FluidDeviceBlock.Fitting.of(committed!=null&&committed.cutoff()!=PhysicalFluidTopology.Cutoff.NONE?committed.cutoff():FluidDeviceBlock.cutoff(state)));
                if(d.inlineFilter()||d.control() instanceof com.wormzjl.icheme.science.fluid.network.FlowControl.Mover||d.control() instanceof com.wormzjl.icheme.science.fluid.network.FlowControl.Valve||d.cutoff()!=PhysicalFluidTopology.Cutoff.NONE)
                    updated=updated.setValue(FluidDeviceBlock.FACING,Direction.valueOf((d.cutoff()!=PhysicalFluidTopology.Cutoff.NONE&&committed!=null&&committed.cutoff()!=PhysicalFluidTopology.Cutoff.NONE?committed:d).facing().name()));
            }
            // Every device, a pipe or not, draws the faces the network joins it through.
            updated=FluidDeviceBlock.connectedState(updated,level,worldPosition);
            if(updated!=state){level.setBlock(worldPosition,updated,net.minecraft.world.level.block.Block.UPDATE_ALL);neighbours=true;}
        }
        boolean changed=bore!=registeredBore;bore=registeredBore;
        boolean appearanceChanged=drawnState!=getBlockState();drawnState=getBlockState();
        // Static fitting changes need a model-data refresh even on an isolated pipe with unchanged bore/faces.
        if(refreshFaces()||changed||appearanceChanged||jointsChanged)sync();
        if(changed||neighbours)for(var direction:Direction.values()) {
            var at=worldPosition.relative(direction);
            if(!level.isLoaded(at))continue;
            if(level.getBlockEntity(at) instanceof FluidDeviceBlockEntity neighbour){if(neighbour.refreshFaces())neighbour.sync();}
            else if(level.getBlockEntity(at) instanceof PipeRackBlockEntity rack)rack.redraw();
            else EquipmentStructure.refreshNozzlesAt(level,at);
        }
    }
    /** Server: recompute the faces from the neighbours; true when they changed. */
    public boolean refreshFaces(){var before=faces.clone();long offsetsBefore=offsets;computeFaces();return !Arrays.equals(before,faces)||offsets!=offsetsBefore;}
    /** A transition pipe (plan 6): a line met off a face's centre. Its run is not straight, so it takes no fitting or gauge. */
    public boolean transition(){return offsets!=0;}
    public void refreshFacesAndSync(){if(refreshFaces())sync();}
    private void sync(){setChanged();if(level!=null)level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),2);}
    private void computeFaces() {
        if(level==null)return;
        boolean pipe=kind()==TopologyCompiler.Kind.PIPE;
        var stationFace = ExchangerPipeConnection.face(exchangerConnection());
        offsets=0;
        for(var direction:Direction.values()) {
            int code=0;boolean flanged=false;
            if(getBlockState().getValue(FluidDeviceBlock.connection(direction))&&level.isLoaded(worldPosition.relative(direction))) {
                var opposite = direction.getOpposite();
                var cell = worldPosition.relative(direction);
                var neighbour = level.getBlockEntity(cell);
                var valve = pipe && (neighbour == null
                        || neighbour instanceof FluidDeviceBlockEntity other && other.instruments().reliefFace() == opposite
                        || neighbour instanceof EquipmentShellBlockEntity shell && shell.nozzleFacing(opposite) == null)
                        ? InstrumentHosts.valvePort(level, cell, opposite) : null;
                if (valve != null) {
                    code = PipeSizes.code(PipeSizes.outside(bore));
                    flanged = true;
                    var point = RackGeometry.steps(valve.point());
                    offsets |= LineGeometry.Key.offsets(direction.ordinal(), point[0], point[1]);
                } else if(neighbour instanceof FluidDeviceBlockEntity other) {
                    boolean otherPipe=other.kind()==TopologyCompiler.Kind.PIPE;
                    // A pipe meets the next pipe's size (for its reducer), welded except at accessory fittings. At equipment both sides flange at the
                    // pipe's size, whatever it is (owner request 2026-10-21: nozzles and their flanges follow the pipe
                    // everywhere); two devices bolt together at the larger of their sizes.
                    if (pipe && otherPipe) {
                        code = PipeSizes.code(PipeSizes.outside(other.bore));
                        flanged = direction == stationFace
                                || direction.getOpposite() == ExchangerPipeConnection.face(other.exchangerConnection())
                                || FluidDeviceBlock.hasBoundaryFitting(getBlockState(), bore)
                                || FluidDeviceBlock.hasBoundaryFitting(other.getBlockState(), other.bore);
                    }
                    else{code=PipeSizes.code(PipeSizes.outside(pipe?bore:otherPipe?other.bore:Math.max(bore,other.bore)));flanged=true;}
                } else if(pipe&&neighbour instanceof PipeRackBlockEntity rack) {
                    // A lane is welded to the pipe that continues it, at the lane's size (plan 5.2: no flanges at racks).
                    var lane=rack.laneTowards(direction.getOpposite());
                    if(lane!=null){
                        code=PipeSizes.code(PipeSizes.outside(lane.bore()));
                        // The pipe meets the lane at the lane's point on the shared face, whose in-plane axes are this face's too.
                        var at=com.wormzjl.icheme.science.equipment.RackGeometry.steps(rack.point(lane,direction.getOpposite().ordinal()));
                        offsets|=LineGeometry.Key.offsets(direction.ordinal(),at[0],at[1]);
                    }
                } else if(pipe&&neighbour instanceof EquipmentShellBlockEntity shell) {
                    var nozzle=shell.nozzleFacing(direction.getOpposite());
                    // The vessel's flange is the pipe's size, its neck too (owner decision 2026-10-21: a 1 m pipe has a 1 m root): the pipe's flange matches it.
                    // A nozzle takes at most PipeSizes.MAX_BORE (owner 2026-11-28): a larger line reduces to it at the face.
                    if(nozzle!=null){
                        code=PipeSizes.code(PipeSizes.outside(Math.min(bore,PipeSizes.MAX_BORE)));flanged=true;
                    }
                }
            }
            faces[direction.ordinal()]=(byte)(code|(flanged?FLANGED:0));
        }
    }
    @Override public void onChunkUnloaded(){super.onChunkUnloaded();released();}
    @Override public void setRemoved(){super.setRemoved();released();}
    /** Unloaded or removed: publications stop marking this device. */
    private void released() {
        com.wormzjl.icheme.runtime.instrument.InstrumentHosts.unloaded(this);
        if (level != null && level.isClientSide()) {
            CLIENT_GLASSES.remove(this);
            CLIENT_OPEN_ENDS.remove(this);
            CLIENT_EXCHANGER_PORTS.remove(this);
            CLIENT_NAMED.remove(this);
            com.wormzjl.icheme.ClientHooks.client().instrumentsForgotten(worldPosition);
            com.wormzjl.icheme.ClientHooks.client().sightGlassForgotten(worldPosition);
            com.wormzjl.icheme.ClientHooks.client().moverForgotten(this);
        }
        if(identity!=0&&level instanceof ServerLevel serverLevel&&serverLevel.getServer().isSameThread())FluidWorldAuthority.find(serverLevel.getServer()).ifPresent(world->world.deviceUnloaded(identity));
    }
    /** The engine's bucket hands over this device's view (the authority checked the identity); the block entity keeps it for server-side readers. */
    @Override public void acceptFluidView(FluidView view){lastView=view;}
    public FluidView lastView(){return lastView;}
    public void open(ServerPlayer player,boolean debug) {
        if(identity==0){player.displayClientMessage(Component.translatable("gui.icheme.fluid.waiting_identity"),true);return;}
        // One reach rule (brief 14, 6.1): its own reach, or 8 blocks from where the player stands (a page opened from a console).
        double reach=FluidDeviceMenu.reach(FluidDeviceMenu.REACH,player,worldPosition);
        player.openMenu(new MenuProvider() {
            public Component getDisplayName(){return Component.translatable(FluidDeviceBlock.hasPump(getBlockState())?"item.icheme.fluid_pump":FluidDeviceBlock.hasCompressor(getBlockState())?"item.icheme.fluid_compressor":FluidDeviceBlock.hasFilter(getBlockState())?"item.icheme.inline_filter":FluidDeviceBlock.hasPressureValve(getBlockState())?"item.icheme.pressure_control_valve":getBlockState().getBlock().getDescriptionId());}
            public AbstractContainerMenu createMenu(int containerId,Inventory inventory,Player player){return new FluidDeviceMenu(containerId,inventory,worldPosition,identity,debug,reach,FluidDeviceMenu.REACH);}
        },buffer->{buffer.writeBlockPos(worldPosition);buffer.writeLong(identity);buffer.writeBoolean(debug);buffer.writeDouble(reach);});
        // Replay only after the opening packet and server menu exist, preserving packet order.
        if(player.containerMenu instanceof FluidDeviceMenu menu&&menu.identity()==identity)
            FluidWorldAuthority.find(player.server).ifPresent(world->world.replayOnOpen(menu));
    }
    @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider registries){super.saveAdditional(tag,registries);instruments.write(tag);tag.putLong("FluidIdentity",identity);writeLine(joints,paint,secondary,tag);DeviceNames.write(tag,name);}
    /** Writes a pipe's line facts: its joints when not every face, its paint when painted, its secondary paint when it differs. */
    public static CompoundTag writeLine(int joints,int paint,int secondary,CompoundTag tag){
        if(joints!=PhysicalFluidTopology.ALL_FACES)tag.putByte("Joints",(byte)joints);
        return writePaints(paint,secondary,tag);
    }
    /** Writes a line's paints, as a pipe and a rack lane save them: its paint when painted, its secondary paint when it differs. */
    public static CompoundTag writePaints(int paint,int secondary,CompoundTag tag){
        if(paint!=com.wormzjl.icheme.science.equipment.Paint.BARE)tag.putInt("Paint",paint);
        if(secondary!=paint)tag.putInt("Secondary",secondary);
        return tag;
    }
    /** A pipe's saved joints. Absent: every face, as every pipe connected before joints existed. A value past the six faces is not a joint set. */
    public static int readJoints(CompoundTag tag){int saved=tag.contains("Joints")?tag.getByte("Joints")&255:PhysicalFluidTopology.ALL_FACES;return (saved&~PhysicalFluidTopology.ALL_FACES)==0?saved:PhysicalFluidTopology.ALL_FACES;}
    /** A pipe's saved paint. Absent: bare, as every pipe looked before paint existed. A value that is no colour is repaired to bare and logged. */
    public static int readPaint(CompoundTag tag){return readPaint(tag,"pipe_compat");}
    /** {@link #readPaint(CompoundTag)}, a repair logged under {@code log}: a pipe's and a rack lane's paint read alike. */
    public static int readPaint(CompoundTag tag,String log){
        if(!tag.contains("Paint"))return com.wormzjl.icheme.science.equipment.Paint.BARE;
        int saved=tag.contains("Paint",net.minecraft.nbt.Tag.TAG_INT)?tag.getInt("Paint"):Integer.MIN_VALUE;
        if((saved&~0xFFFFFF)==0)return saved;
        com.wormzjl.icheme.IChemE.LOGGER.warn("{} repair=paint ({}) -> bare",log,tag.get("Paint"));
        return com.wormzjl.icheme.science.equipment.Paint.BARE;
    }
    /**
     * A pipe's saved secondary paint. Absent: {@code paint}, as the flanges looked before the secondary paint existed. A
     * value that is neither a colour nor bare is repaired to {@code paint} and logged.
     */
    public static int readSecondary(CompoundTag tag,int paint){return readSecondary(tag,paint,"pipe_compat");}
    /** {@link #readSecondary(CompoundTag, int)}, a repair logged under {@code log}. */
    public static int readSecondary(CompoundTag tag,int paint,String log){
        if(!tag.contains("Secondary"))return paint;
        int saved=tag.contains("Secondary",net.minecraft.nbt.Tag.TAG_INT)?tag.getInt("Secondary"):Integer.MIN_VALUE;
        if(com.wormzjl.icheme.science.equipment.Paint.line(saved))return saved;
        com.wormzjl.icheme.IChemE.LOGGER.warn("{} repair=secondary ({}) -> paint",log,tag.get("Secondary"));
        return paint;
    }
    @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider registries){
        super.loadAdditional(tag,registries);instruments.read(tag);identity=tag.getLong("FluidIdentity");lastView=null;
        serverExchangerConnection = Integer.MIN_VALUE;
        joints=readJoints(tag);paint=readPaint(tag);secondary=readSecondary(tag,paint);name=DeviceNames.read(tag,"pipe_compat at="+worldPosition.toShortString());
        if(tag.contains("Bore")){double read=tag.getDouble("Bore");if(read>0&&read<=com.wormzjl.icheme.science.equipment.PipeSizes.MAX_LINE_BORE)bore=read;}
        if(tag.contains("Faces")){var read=tag.getByteArray("Faces");if(read.length==6)for(int i=0;i<6;i++){int v=read[i]&255;faces[i]=(byte)(Math.min(64,v&127)|v&FLANGED);}}
        // Drawn state from the update tag only: ten bits a face, the bits past the six faces cleared.
        offsets=tag.getLong("Offsets")&(1L<<60)-1;
        clientExchangerConnection = tag.getByte("PairedExchangerPort");
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries){var tag=new CompoundTag();instruments.write(tag);tag.putLong("FluidIdentity",identity);tag.putDouble("Bore",bore);tag.putByteArray("Faces",faces.clone());if(offsets!=0)tag.putLong("Offsets",offsets);int station=exchangerConnectionCode();if(station!=0)tag.putByte("PairedExchangerPort",(byte)station);writeLine(joints,paint,secondary,tag);DeviceNames.write(tag,name);return tag;}
    @Override protected void clientGeometryChanged(){com.wormzjl.icheme.runtime.instrument.InstrumentHosts.loaded(this);trackOpenEnds();}
    public long lineOffsets(){return offsets;}
    /**
     * Model data: whether a hand is turning this valve (the client's {@code ValveTurns}), so the model leaves
     * its lever or actuator out of the chunk mesh and the turn draws it per frame. Client only; absent at rest.
     */
    public static final ModelProperty<Boolean> APART = new ModelProperty<>();
    @Override public ModelData getModelData() {
        long packed=0;int flanged=0;
        for(int i=0;i<6;i++){packed|=(long)(faces[i]&127)<<(7*i);if((faces[i]&FLANGED)!=0)flanged|=1<<i;}
        var face = ExchangerPipeConnection.face(clientExchangerConnection);
        int terminalFaces = face == null ? 0 : 1 << face.ordinal();
        boolean pairedTerminal = face != null;
        boolean stationFoot = pairedTerminal || clientExchangerConnection == ExchangerPipeConnection.INTERNAL
                && FluidDeviceBlock.hasPressureValve(getBlockState());
        // The exposed arm remains visible before a plant line is laid.
        int endFlanges = pairedTerminal ? terminalFaces : terminalFaces & ~FluidDeviceBlock.connectionMask(getBlockState());
        var drawn=new Drawn(bore,packed,flanged | endFlanges,spoolEnd(),offsets,paint,secondary,terminalFaces,stationFoot,clientExchangerConnection);
        if(level!=null&&level.isClientSide()&&com.wormzjl.icheme.ClientHooks.client().valveApart(worldPosition))
            return ModelData.builder().with(DRAWN,drawn).with(APART,true).build();
        return ModelData.of(DRAWN,drawn);
    }
    /** A straight pipe whose coordinate along its run is a multiple of {@link LineGeometry#SPOOL}: it carries the flange pair between spools. */
    private boolean spoolEnd() {
        var state=getBlockState();if(!(state.getBlock() instanceof FluidDeviceBlock block)||block.kind()!=TopologyCompiler.Kind.PIPE)return false;
        for(var axis:Direction.Axis.values()) {
            var negative=Direction.fromAxisAndDirection(axis,Direction.AxisDirection.NEGATIVE);
            if(state.getValue(FluidDeviceBlock.connection(negative))&&state.getValue(FluidDeviceBlock.connection(negative.getOpposite())))
                return Math.floorMod(worldPosition.get(axis),LineGeometry.SPOOL)==0;
        }
        return false;
    }
}
