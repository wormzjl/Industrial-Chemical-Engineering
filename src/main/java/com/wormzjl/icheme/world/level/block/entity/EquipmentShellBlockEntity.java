package com.wormzjl.icheme.world.level.block.entity;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.registry.ModBlockEntities;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.world.inventory.FluidDeviceMenu;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import com.wormzjl.icheme.world.level.block.Positions;
import com.wormzjl.icheme.world.level.block.FloatingRoofs;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import com.wormzjl.icheme.science.equipment.ShapeRepair;
import com.wormzjl.icheme.science.equipment.EquipmentRefresh;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.equipment.NozzleBore;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.PipeSizes;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * One shell cell of a parametric vessel: the vessel's shape, this cell's coordinates inside it, the drawn sizes of the
 * nozzles that reach it, and the vessel's {@link Paint}. Never ticks. The client model turns the cell's
 * {@link ShapeRasterizer.CellKey} into the quads of this cell and tints them with the paint, and the block turns the key
 * into its collision shape, so the cell needs nothing from any other cell or chunk. The nozzle sizes follow the pipes
 * connected to them; the server sets them ({@code EquipmentStructure}).
 *
 * <p>A reservoir or mover's node cell ({@link ShapeRasterizer#fluidCell}) carries the equipment's
 * fluid identity and is its presentation binding, as a device block entity is for a one-block tank. Nothing of the
 * drum's contents is kept here.
 */
public final class EquipmentShellBlockEntity extends ModelledBlockEntity implements com.wormzjl.icheme.runtime.instrument.Instrument.Holder, FluidView.Receiver {
    /** Model data read by the shell model while the chunk is meshed. */
    public static final ModelProperty<ShapeRasterizer.CellKey> CELL = new ModelProperty<>();
    public static final ModelProperty<Integer> NOZZLE_PAINT = new ModelProperty<>();
    public static final int FIRST_NOZZLE_TINT = 2;
    private static final int[] BARE_NOZZLES = {};
    /** A saved cell or box beyond this many cells along any side is corrupt (the largest unit is under 100). */
    private static final int MAX_CELL = 512;
    /** The cell's tag for the layout it was placed by (batch 2026-11-13-codebase-review, E20): {@link ShapeRasterizer#layoutRevision}. */
    private static final String LAYOUT_REVISION = "LayoutRevision";
    /**
     * What a cell's tag holds of its own, apart from its structure's design. A name missing here costs a miss of
     * {@link #DESIGNS}, never a wrong design.
     */
    private static final Set<String> CELL_FIELDS = Set.of("id", "x", "y", "z", "keepPacked", "Cell", "Nozzles", "NozzleFinishes", "Paint", DeviceNames.KEY,
            LAYOUT_REVISION, "Box", "RoofLevel", "FluidIdentity", "Reactor", "Weeping", "PowerPort", "DataPort", "SensorIds", "AccessoryRevision", "Instruments",
            "Sensors", "Fitting", "Relief", "ReliefFace");
    /**
     * The designs read from cell tags, by the tag without {@link #CELL_FIELDS} (batch 2026-12-23-codebase-optimization): the
     * cells of a structure hold one shape, on both sides, and a cell sent again keeps it. {@link #readShape} is a function of
     * its tag alone, so nothing here goes stale. Any thread.
     */
    private static final com.wormzjl.icheme.science.equipment.BoundedCache<CompoundTag, ShapeRepair.Read> DESIGNS = new com.wormzjl.icheme.science.equipment.BoundedCache<>(512);
    /** The placed box of a cell saved before the box existed; never written. */
    private static final int[] NO_BOX = new int[3];
    private @Nullable EquipmentShape shape;
    private int cellX, cellY, cellZ;
    private long nozzles;
    /** Connected line finishes from the update tag, with two channels per local nozzle slot. */
    private int[] nozzleFinishes = BARE_NOZZLES;
    private int nozzlePaintMask;
    /** The vessel's paint, the same on every cell; the client tints the cell's painted parts with it. */
    private Paint paint = Paint.DEFAULT;
    /**
     * The structure's name, the same on every cell, as its paint ({@link com.wormzjl.icheme.science.equipment.DeviceName}, batch
     * 2026-11-02-process-simulator, N1): a fact, saved only when named, so a cell saved before names reads unnamed.
     */
    private String name = com.wormzjl.icheme.science.equipment.DeviceName.NONE;
    private @Nullable ShapeRasterizer.CellKey key;
    /** The cell's collision shape with the key it was built for, from the first query on ({@link #collision}). */
    private @Nullable Solid solid;

    private record Solid(ShapeRasterizer.CellKey key, net.minecraft.world.phys.shapes.VoxelShape shape) {
    }

    /** The equipment's fluid identity, on its node cell only (0 elsewhere and while unregistered). */
    private long identity;
    private final com.wormzjl.icheme.runtime.instrument.Instrument.Metadata instruments=new com.wormzjl.icheme.runtime.instrument.Instrument.Metadata();
    @Override public com.wormzjl.icheme.runtime.instrument.Instrument.Metadata instruments(){return instruments;}
    /**
     * The layout this cell was placed by: its design's {@link ShapeRasterizer#layoutRevision} and its box. A cell read from
     * a save holds its shape's current revision when its cells are the current layout's, else
     * {@link EquipmentRefresh#STALE} (0, which no design declares); so does a cell a blocked refresh wrote. Another value
     * than the current one on load sends the vessel to {@link EquipmentStructure#refreshLater}.
     */
    private int layoutRevision;
    private int[] box = NO_BOX;
    /**
     * The saved kind of a cell whose kind this build no longer has (owner decision D6, batch 2026-10-26-backward-compat):
     * the cell stays unbound, and its load removes its whole structure ({@link EquipmentStructure#removeRetiredLater}).
     */
    private @Nullable String retired;
    /** A retired cell's data as it was saved, written back unchanged until the cell is removed. */
    private @Nullable CompoundTag retiredData;
    /**
     * A built trickle bed's design (batch 2026-12-11-catalyst-trickle-bed, S1.6), kept on its registration cell
     * ({@link com.wormzjl.icheme.science.equipment.ShapeRasterizer#fluidCell}) beside its shape; null on every other cell and
     * on a reactor built with none. Saved under {@code Reactor} ({@link ReactorDesignTags}), never sent to a client.
     */
    private com.wormzjl.icheme.science.reactor.@Nullable ReactorDesign reactor;
    /** A saved {@code Reactor} this build does not read: kept as saved and written back, so no change of code drops it. */
    private @Nullable CompoundTag reactorUnread;
    private @Nullable FluidView lastView;
    /**
     * Server: the devices at this cell whose walls weep (batch 2026-11-16-fouling-corrosion, WP4), as the walls' cadence
     * tells them; presentation state, never saved. Its emptiness rides on the update tag, sent only when it changes. A set
     * of its own only while a wall weeps.
     */
    private Set<Long> weeps = Set.of();
    /** Client: whether a wall of this cell weeps (its drips and weep loop, {@code WallWeeps}). */
    private boolean weeping;
    /**
     * A floating-roof tank's node cell: the liquid's level its last view gave, m, saved with the cell and sent with its
     * data, so the roof stands there ({@link FloatingRoofs}) until the tank's first display after a load.
     */
    private float roofLevel;
    /**
     * Client: the cells holding a moving part's pivot, whose parts the client moves (owner requests 2026-10-16 and
     * 2026-10-18: air cooler fans, pump shafts and motor fans, compressor piston rods). Render thread only; weak, so an
     * unloaded level frees them.
     */
    private static final Set<EquipmentShellBlockEntity> CLIENT_MOVING = Collections.newSetFromMap(new WeakHashMap<>());
    /** Client: the moving parts whose pivots this cell holds, by index ({@link ShapeRasterizer#moving}). */
    private int[] moving = new int[0];
    /**
     * Client: the node cells of floating-roof tanks (batch 2026-10-21-floating-roof-tanks), whose roof, ladder and sight
     * glass the client draws from the tank's display ({@code TankRenderer}). Render thread only; weak, as above.
     */
    private static final Set<EquipmentShellBlockEntity> CLIENT_TANKS = Collections.newSetFromMap(new WeakHashMap<>());
    /**
     * Client: the cells holding a nozzle's flange face, which the pipe laying tool marks while it is held (batch
     * 2026-10-26-pipe-laying-system). Render thread only; weak, as above.
     */
    private static final Set<EquipmentShellBlockEntity> CLIENT_PORTS = Collections.newSetFromMap(new WeakHashMap<>());
    /** Client: the controller cells of named structures, whose nameplates the client draws (N1). Render thread only; weak, as above. */
    private static final Set<EquipmentShellBlockEntity> CLIENT_NAMED = Collections.newSetFromMap(new WeakHashMap<>());
    /** Client: equipment structures with a cell loaded, by level. Render thread only; weak, as above. */
    private static final java.util.Map<Level, LoadedEquipment> CLIENT_STRUCTURES = new WeakHashMap<>();
    /** Client: the structure this cell counts towards, and the level's index it counts in. */
    private LoadedEquipment.@Nullable Structure structure;
    private @Nullable LoadedEquipment structures;

    public EquipmentShellBlockEntity(BlockPos position, BlockState state) {
        super(ModBlockEntities.EQUIPMENT_SHELL.get(), position, state);
    }

    @Override
    public long fluidIdentity() {
        return identity;
    }

    /** The engine's bucket hands over the drum's view (the authority checked the identity). */
    @Override
    public void acceptFluidView(FluidView view) {
        lastView = view;
        var tank = view.tank();
        if (tank == null || view.state() == null) return;
        float now = (float) tank.level(view.state());
        if (Float.isFinite(now) && Math.abs(now - roofLevel) > 1e-3f) {
            roofLevel = Math.max(0, now);
            setChanged();
        }
    }

    public @Nullable FluidView lastView() {
        return lastView;
    }

    /**
     * Server (WP4): device {@code device}'s wall at this cell weeps, or no longer does. A change of whether any wall here
     * weeps is sent to the clients that track this cell, with its update tag; nothing is saved.
     */
    public void weeping(long device, boolean on) {
        boolean before = !weeps.isEmpty();
        if (on) {
            if (!before) weeps = new java.util.HashSet<>();
            weeps.add(device);
        } else if (before) {
            weeps.remove(device);
            if (weeps.isEmpty()) weeps = Set.of();
        }
        if (before != !weeps.isEmpty() && level instanceof ServerLevel)
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }

    /** Client: whether a wall of this cell weeps. Server: whether one is told to. */
    public boolean weeping() {
        return level != null && level.isClientSide() ? weeping : !weeps.isEmpty();
    }

    /** Server: the drum registered with this cell as its node takes its identity; its presentation follows the engine's buckets. */
    public void bindIdentity(long id) {
        if (id <= 0) throw new IllegalStateException("Invalid fluid identity");
        identity = id;com.wormzjl.icheme.runtime.instrument.InstrumentHosts.loaded(this);
        setChanged();
        if (level instanceof ServerLevel serverLevel) {
            FluidWorldAuthority.find(serverLevel.getServer()).ifPresent(world -> world.deviceLoaded(id));
            level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),2);
            // A solid fire's item ports answer from its unit (D7): cached item handlers look again.
            invalidateItemPorts();
        }
    }

    /** This cell's position in the fluid topology. */
    public PhysicalFluidTopology.Position fluidPosition() {
        return Positions.of(level, worldPosition);
    }

    /** Client: the cells holding a moving part's pivot in the client's level. */
    public static List<EquipmentShellBlockEntity> clientMovingCells() {
        return List.copyOf(CLIENT_MOVING);
    }

    public int[] moving() {
        return moving;
    }

    /** Client: the node cells of the floating-roof tanks in the client's level. */
    public static List<EquipmentShellBlockEntity> clientTankCells() {
        return List.copyOf(CLIENT_TANKS);
    }

    /** Client: equipment structures of {@code level} with a cell loaded. */
    public static java.util.Collection<LoadedEquipment.Structure> clientStructures(Level level) {
        var index = CLIENT_STRUCTURES.get(level);
        return index == null ? List.of() : index.all();
    }

    /** Client: the structure this cell counts towards; null while the cell is not tracked. */
    public LoadedEquipment.@Nullable Structure structure() {
        return structure;
    }

    private void leaveStructure() {
        if (structure != null) structures.remove(structure);
        structure = null;
    }

    /** Client: the cells holding a nozzle's flange face in the client's level. */
    public static List<EquipmentShellBlockEntity> clientPortCells() {
        return List.copyOf(CLIENT_PORTS);
    }

    /** Client: the controller cells of the named structures in the client's level. */
    public static List<EquipmentShellBlockEntity> clientNamedCells() {
        return List.copyOf(CLIENT_NAMED);
    }

    /**
     * Client: lists the moving parts whose pivots lie in this cell ({@link ShapeRasterizer#moving}) for the client that moves
     * them, a floating-roof tank's node cell for the client that draws its roof, and a nozzle's cell for the laying tool.
     */
    private void trackMoving() {
        if(level!=null&&level.isClientSide())com.wormzjl.icheme.ClientHooks.client().moverTracked(this);
        if(level!=null&&level.isClientSide())com.wormzjl.icheme.ClientHooks.client().shellTracked(this);
        moving = new int[0];
        CLIENT_MOVING.remove(this);
        CLIENT_TANKS.remove(this);
        CLIENT_PORTS.remove(this);
        CLIENT_NAMED.remove(this);
        leaveStructure();
        if (shape == null || level == null || !level.isClientSide) return;
        // A liquid converter's level gauge reads the open tanks' display too (batch 2026-11-12-fluid-conversion, W3).
        if ((shape.kind() == EquipmentShape.Kind.TANK || shape.kind().coolingTower() || shape.kind() == EquipmentShape.Kind.FLUID_CONVERTER) && cell().equals(ShapeRasterizer.fluidCell(shape))) CLIENT_TANKS.add(this);
        if (!name.isEmpty() && cell().equals(ShapeRasterizer.layout(shape).controller())) CLIENT_NAMED.add(this);
        {
            structures = CLIENT_STRUCTURES.computeIfAbsent(level, k -> new LoadedEquipment());
            structure = structures.add(origin(), shape, paint);
        }
        for (var port : ShapeRasterizer.ports(shape))
            if (port.cell().equals(cell())) {
                CLIENT_PORTS.add(this);
                break;
            }
        if (!shape.unit() || !UnitDesign.of(shape.kind()).moves()) return;
        var parts = ShapeRasterizer.moving(shape);
        var here = new ArrayList<Integer>();
        for (int k = 0; k < parts.size(); k++) {
            var p = parts.get(k).motion().pivot();
            if (Math.floor(p[0]) == cellX && Math.floor(p[1]) == cellY && Math.floor(p[2]) == cellZ) here.add(k);
        }
        if (here.isEmpty()) return;
        moving = here.stream().mapToInt(Integer::intValue).toArray();
        CLIENT_MOVING.add(this);
    }

    /**
     * A floating-roof tank's node cell enters its level's roof index (both sides), which its world collides with and
     * rides; any other cell leaves it.
     */
    private void trackRoof() {
        com.wormzjl.icheme.runtime.instrument.InstrumentHosts.loaded(this);
        if (level == null) return;
        var roofs = FloatingRoofs.of(level);
        if (shape != null && shape.floatingRoof() && cell().equals(ShapeRasterizer.fluidCell(shape)))
            roofs.add(worldPosition, origin(), shape, () -> roofLevel);
        else roofs.remove(worldPosition);
    }

    /** Server: a node binds its saved registration without creating process state; the client lists moving parts. */
    @Override
    public void onLoad() {
        super.onLoad();com.wormzjl.icheme.runtime.instrument.InstrumentHosts.loaded(this);
        trackRoof();
        if (level != null && level.isClientSide) trackMoving();
        if (level instanceof ServerLevel serverLevel && retired != null) {
            EquipmentStructure.removeRetiredLater(serverLevel, worldPosition.offset(-cellX, -cellY, -cellZ), retired, box, worldPosition);
            return;
        }
        if (!(level instanceof ServerLevel serverLevel) || shape == null) return;
        if (stale()) EquipmentStructure.refreshLater(serverLevel, origin(), shape, box, worldPosition);
        else if (cell().equals(ShapeRasterizer.layout(shape).controller())) {
            com.wormzjl.icheme.runtime.assembly.AssemblyService.controllerLoaded(serverLevel, worldPosition, shape);
            if(shape.kind()==EquipmentShape.Kind.COLUMN)FluidWorldAuthority.find(serverLevel.getServer()).ifPresent(w->w.controls().bindColumn(this));
            EquipmentStructure.restateLater(serverLevel, origin(), shape);
        }
        var here = fluidPosition();
        FluidWorldAuthority.find(serverLevel.getServer()).ifPresent(world -> EquipmentStructure.heldAt(world, here)
                .ifPresent(record -> {
                    if (identity != record.device().id()) bindIdentity(record.device().id());
                    else world.deviceLoaded(identity);
                }));
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        released();
    }

    @Override
    public void setRemoved() {
        super.setRemoved();com.wormzjl.icheme.runtime.instrument.InstrumentHosts.unloaded(this);if(level!=null&&level.isClientSide())com.wormzjl.icheme.ClientHooks.client().instrumentsForgotten(worldPosition);
        released();
    }

    /** Unloaded or removed: publications stop marking the drum; the client stops moving its parts. */
    private void released() {
        com.wormzjl.icheme.runtime.instrument.InstrumentHosts.unloaded(this);
        if(level!=null&&level.isClientSide())com.wormzjl.icheme.ClientHooks.client().instrumentsForgotten(worldPosition);
        if(level!=null&&level.isClientSide())com.wormzjl.icheme.ClientHooks.client().moverForgotten(this);
        if(level!=null&&level.isClientSide())com.wormzjl.icheme.ClientHooks.client().shellForgotten(this);
        CLIENT_MOVING.remove(this);
        CLIENT_TANKS.remove(this);
        CLIENT_PORTS.remove(this);
        CLIENT_NAMED.remove(this);
        leaveStructure();
        if (level != null && level.isClientSide()) com.wormzjl.icheme.ClientHooks.client().weepsForgotten(this);
        if (level != null) FloatingRoofs.of(level).remove(worldPosition);
        if (identity != 0 && level instanceof ServerLevel serverLevel && serverLevel.getServer().isSameThread())
            FluidWorldAuthority.find(serverLevel.getServer()).ifPresent(world -> world.deviceUnloaded(identity));
    }

    /** Opens equipment controls; the player may stand within reach of the whole structure, not only this cell. */
    public void open(ServerPlayer player, boolean debug) {
        if (identity == 0 || shape == null) {
            player.displayClientMessage(Component.translatable("gui.icheme.fluid.waiting_identity"), true);
            return;
        }
        double near = FluidDeviceMenu.REACH + Math.max(shape.sizeX(), Math.max(shape.sizeY(), shape.sizeZ()));
        // One reach rule (brief 14, 6.1): its own reach, or 8 blocks from where the player stands (a page opened from a console).
        double reach = FluidDeviceMenu.reach(near, player, worldPosition);
        Component unit = Component.translatable("gui.icheme.vessel.title." + shape.kind().name().toLowerCase(Locale.ROOT));
        // A unit's heat side names its side (batch 2026-10-27-heat-exchanger-design).
        var heat = FluidWorldAuthority.find(player.server).map(world -> world.registrations().get(identity)).map(record -> record.device().heat()).orElse(null);
        Component title = heat == null || heat.side() == HeatSides.Side.CONVECTION || heat.side() == HeatSides.Side.RADIANT ? unit : Component.translatable("gui.icheme.heat_side.title", unit, Component.translatable("gui.icheme.heat_side." + heat.side().name().toLowerCase(Locale.ROOT)));
        player.openMenu(new MenuProvider() {
            public Component getDisplayName() {
                return title;
            }

            public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
                return new FluidDeviceMenu(containerId, inventory, worldPosition, identity, debug, reach, near);
            }
        }, buffer -> {
            buffer.writeBlockPos(worldPosition);
            buffer.writeLong(identity);
            buffer.writeBoolean(debug);
            buffer.writeDouble(reach);
        });
        // Replay only after the opening packet and server menu exist, preserving packet order.
        if (player.containerMenu instanceof FluidDeviceMenu menu && menu.identity() == identity)
            FluidWorldAuthority.find(player.server).ifPresent(world -> world.replayOnOpen(menu));
    }

    public void bind(EquipmentShape shape, ShapeRasterizer.Cell cell, Paint paint, String name) {
        assign(shape, cell, 0);
        this.paint = paint;
        this.name = com.wormzjl.icheme.science.equipment.DeviceName.clean(name);
        layoutRevision = ShapeRasterizer.layoutRevision(shape);
        box = new int[]{shape.sizeX(), shape.sizeY(), shape.sizeZ()};
        setChanged();
        trackRoof();
        // The cell may have become (or stopped being) a terminal box (W5): cached FE ports look again.
        if (level != null && !level.isClientSide()) level.invalidateCapabilities(worldPosition);
        com.wormzjl.icheme.runtime.instrument.InstrumentHosts.loaded(this);
    }

    /**
     * This cell's FE port (batch 2026-11-03-rotating-machinery W5, readings A56, A57): on every face of its structure's
     * terminal cell, receive-only for a consumer, extract-only for a generator; null on any other cell and on the client.
     */
    public net.neoforged.neoforge.energy.@Nullable IEnergyStorage energy() {
        if (shape == null || !(level instanceof ServerLevel server)) return null;
        if (cell() == null || !cell().equals(ShapeRasterizer.terminal(shape))) return null;
        return new TerminalEnergy(server, this);
    }

    /**
     * A fluid converter's Forge fluid port (batch 2026-11-12-fluid-conversion, W3): its Forge tank, on its port cell and only
     * through that cell's port face; null on every other cell, face and shape, on a client and before the converter registers.
     */
    public net.neoforged.neoforge.fluids.capability.@Nullable IFluidHandler forgeTank(@Nullable net.minecraft.core.Direction side) {
        if (shape == null || !shape.kind().converter() || side == null || !(level instanceof ServerLevel server)) return null;
        var port = ShapeRasterizer.forgePort(shape);
        if (port == null || !port.cell().equals(cell()) || side.getStepX() != port.dx() || side.getStepY() != port.dy() || side.getStepZ() != port.dz()) return null;
        var at = origin();var node = ShapeRasterizer.fluidCell(shape);
        if (at == null || node == null) return null;
        var world = com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority.find(server.getServer()).orElse(null);
        if (world == null) return null;
        var p = at.offset(node.x(), node.y(), node.z());
        var vessel = world.at(Positions.of(server, p)).orElse(null);
        if (vessel == null || world.converters().unit(vessel.device().id()) == null) return null;
        return new ConverterPort(world.converters().tank(vessel.device().id()));
    }

    /** Server: the vessel's paint as the registry holds it (registry first, batch 2026-11-03-save-corruption); redraws on a change. */
    public void repaint(Paint paint) {
        if (this.paint.equals(paint)) return;
        this.paint = paint;
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }

    /**
     * A solid fire's item ports (batch 2026-12-09-boiler-revision D7; a solid still's and a solid shell boiler's): on the
     * feeder inlet's cell, through its open face only, the fuel slots (insert only, fuel items only); on the ash outlet's cell,
     * through its open face only, the ash slots (extract only). Null on every other cell and face, on a null side, on a client
     * and before the unit registers.
     */
    public net.neoforged.neoforge.items.@Nullable IItemHandler items(@Nullable net.minecraft.core.Direction side) {
        // Only a solid fire has item ports: every other equipment cell answers before any geometry.
        if (shape == null || side == null || !solidFire(shape) || !(level instanceof ServerLevel server)) return null;
        boolean inlet = faces(ShapeRasterizer.itemInlet(shape), side);
        if (!inlet && !faces(ShapeRasterizer.ashOutlet(shape), side)) return null;
        var world = FluidWorldAuthority.find(server.getServer()).orElse(null);
        long unit = fireUnit(world);
        if (unit <= 0) return null;
        return inlet ? world.stillInlet(unit) : world.stillAsh(unit);
    }

    /** Whether {@code side} of this cell is {@code port}'s open face. */
    private boolean faces(ShapeRasterizer.@Nullable ItemPort port, net.minecraft.core.Direction side) {
        return port != null && port.cell().equals(cell()) && side.getStepX() == port.dx() && side.getStepY() == port.dy() && side.getStepZ() == port.dz();
    }

    /** The solid fire's unit of this cell's structure: the device registered at its fluid cell; 0 for none. */
    private long fireUnit(@Nullable FluidWorldAuthority world) {
        if (world == null || shape == null || !(level instanceof ServerLevel server) || !solidFire(shape)) return 0;
        var pot = ShapeRasterizer.fluidCell(shape);
        var origin = origin();
        if (pot == null || origin == null) return 0;
        var held = world.at(com.wormzjl.icheme.world.level.block.Positions.of(server, origin.offset(pot.x(), pot.y(), pot.z()))).orElse(null);
        return held == null ? 0 : held.device().id();
    }

    /** Whether {@code shape} burns solid fuel: a solid still or a solid shell boiler. */
    public static boolean solidFire(EquipmentShape shape) {
        return shape.kind() == EquipmentShape.Kind.BATCH_STILL && shape.still().heater() == com.wormzjl.icheme.science.equipment.BatchStillOptions.Heater.SOLID
                || shape.kind() == EquipmentShape.Kind.SHELL_BOILER && shape.boilerHeater() == EquipmentShape.BoilerHeater.SOLID;
    }

    /** Server: the structure's item port cells look their capabilities up again (a registration or a bind changed them). */
    public void invalidateItemPorts() {
        if (shape == null || level == null || level.isClientSide() || !solidFire(shape)) return;
        var origin = origin();
        if (origin == null) return;
        for (var port : new ShapeRasterizer.ItemPort[]{ShapeRasterizer.itemInlet(shape), ShapeRasterizer.ashOutlet(shape)})
            if (port != null) level.invalidateCapabilities(origin.offset(port.cell().x(), port.cell().y(), port.cell().z()));
    }

    /**
     * Server: where a solid fire's fly ash rises (D7): above the top of its {@code flue_top} mark (a still's flue), else of its
     * first {@code stack_top} mark, else above the structure's box over this cell; null before the cell is bound.
     */
    public @Nullable BlockPos fireTop() {
        if (shape == null) return null;
        var origin = origin();
        if (origin == null) return null;
        var marks = ShapeRasterizer.marks(shape);
        double[] b = marks.get("flue_top");
        if (b == null) for (var e : new java.util.TreeMap<>(marks).entrySet()) if (e.getKey().startsWith("stack_top")) {b = e.getValue();break;}
        if (b == null) return new BlockPos(worldPosition.getX(), origin.getY() + shape.sizeY(), worldPosition.getZ());
        return BlockPos.containing(origin.getX() + (b[0] + b[3]) / 2, origin.getY() + b[4], origin.getZ() + (b[2] + b[5]) / 2);
    }

    /** The ash one {@code stack} item leaves, kg ({@code SolidFuelCatalog.ash}): its record's, else the wood rate per J of {@code energy}. */
    public static double fuelAsh(net.minecraft.world.item.ItemStack stack, double energy) {
        if (stack.isEmpty()) return 0;
        var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        var tags = stack.getTags().map(tag -> tag.location().toString()).toList();
        return com.wormzjl.icheme.science.material.MaterialRuntime.current().fuels().ash(id, tags, energy);
    }

    /** The heat of one {@code stack} item in a still's fire, J: its fuel record's, else its furnace burn time times the configured joules per burn tick. */
    public static double fuelEnergy(net.minecraft.world.item.ItemStack stack) {
        if (stack.isEmpty()) return 0;
        var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        var tags = stack.getTags().map(tag -> tag.location().toString()).toList();
        return com.wormzjl.icheme.science.material.MaterialRuntime.current().fuels().energy(id, tags, stack.getBurnTime(net.minecraft.world.item.crafting.RecipeType.SMELTING), IChemE.joulesPerBurnTick());
    }

    /**
     * The vessel's layout stands incomplete: a refresh left cells of it out where other blocks stand. The cell holds
     * {@link EquipmentRefresh#STALE}, the revision no design declares, so the next load refreshes the vessel again and
     * places what the player has cleared since (batch 2026-10-26-backward-compat).
     */
    public void layoutIncomplete() {
        layoutRevision = EquipmentRefresh.STALE;
        setChanged();
    }

    /** A cell inside the vessel's box takes its key; one a smaller layout left outside draws nothing until its vessel is refreshed. */
    private void assign(EquipmentShape shape, ShapeRasterizer.Cell cell, long nozzles) {
        this.shape = shape;
        cellX = cell.x();
        cellY = cell.y();
        cellZ = cell.z();
        this.nozzles = nozzles;
        boolean inside = cellX < shape.sizeX() && cellY < shape.sizeY() && cellZ < shape.sizeZ();
        key = inside ? ShapeRasterizer.key(shape, cellX, cellY, cellZ, nozzles) : null;
    }

    /** Whether this cell was placed by another layout than the one the code draws for its shape (server, after load). */
    public boolean stale() {
        return shape != null && (key == null || layoutRevision != ShapeRasterizer.layoutRevision(shape));
    }

    /** The box of the layout this cell was placed by (zeros when it was saved before the box existed). */
    public int[] placedBox() {
        return box.clone();
    }

    /** The saved kind name of a cell whose kind this build no longer has, or null. */
    public @Nullable String retired() {
        return retired;
    }

    /** The origin a retired cell was placed from (its saved cell coordinates), or null for any other cell. */
    public @Nullable BlockPos retiredOrigin() {
        return retired == null ? null : worldPosition.offset(-cellX, -cellY, -cellZ);
    }

    /** Server: a refreshed drum's node moved elsewhere; this cell no longer stands for its fluid identity. */
    public void releaseIdentity() {
        if (identity == 0) return;
        released();
        identity = 0;
        setChanged();
        if(level instanceof ServerLevel)level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),2);
    }

    public @Nullable EquipmentShape shape() {
        return shape;
    }

    public Paint paint() {
        return paint;
    }

    public int nozzleFinish(int index) {
        return index >= 0 && index < nozzleFinishes.length ? nozzleFinishes[index] : Paint.BARE;
    }

    /** Which nozzle channels use the painted sprite rather than the default finish. */
    public int nozzlePaintMask() {
        return nozzlePaintMask;
    }

    /** The structure's name, empty when it has none. */
    public String name() {
        return name;
    }

    /** Server: names this cell's structure {@code next} (cleaned) and sends the cell to the clients, as paint: a drawing fact, not process state. */
    public void rename(String next) {
        String cleaned = com.wormzjl.icheme.science.equipment.DeviceName.clean(next);
        if (shape == null || cleaned.equals(name)) return;
        name = cleaned;
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }

    public @Nullable ShapeRasterizer.CellKey key() {
        return key;
    }

    /** Collision and outline shape of this cell ({@link EquipmentStructure#collision}); a full block while unbound. Any thread. */
    public net.minecraft.world.phys.shapes.VoxelShape collision() {
        var now = key;
        if (now == null) return net.minecraft.world.phys.shapes.Shapes.block();
        var held = solid;
        if (held == null || held.key() != now) solid = held = new Solid(now, EquipmentStructure.collision(now));
        return held.shape();
    }

    public ShapeRasterizer.Cell cell() {
        return new ShapeRasterizer.Cell(cellX, cellY, cellZ);
    }

    public long nozzles() {
        return nozzles;
    }

    /** Server: draw this cell's nozzles at new sizes; syncs when its key changes. */
    public void nozzles(long nozzles) {
        if (shape == null || nozzles == this.nozzles) return;
        var before = key;
        assign(shape, cell(), nozzles);
        setChanged();
        if (!key.equals(before) && level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }

    /** The vessel's origin cell (its lower north-west corner), or null while unbound. */
    public @Nullable BlockPos origin() {
        return shape == null ? null : worldPosition.offset(-cellX, -cellY, -cellZ);
    }

    /** The nozzle whose flange face this cell holds, facing {@code outward}, or null. */
    public EquipmentShape.@Nullable Nozzle nozzleFacing(Direction outward) {
        var port = port(outward);
        return port == null ? null : shape.nozzles().get(port.nozzle());
    }

    /** The largest bore of a pipe on the nozzle facing {@code outward} ({@link NozzleBore}); a line's largest where there is none. */
    public double largestBore(Direction outward) {
        var port = port(outward);
        return port == null ? PipeSizes.MAX_LINE_BORE : NozzleBore.largest(shape, port.nozzle());
    }

    /**
     * The largest bore a pipe at {@code pipe} may take: the least {@link #largestBore} of the nozzles beside it that it
     * joins (a bit per {@link Direction} in {@code joints}); a line's largest beside none.
     */
    public static double largestBoreBeside(Level level, BlockPos pipe, int joints) {
        double largest = PipeSizes.MAX_LINE_BORE;
        for (var direction : Direction.values()) {
            var next = pipe.relative(direction);
            if ((joints >> direction.ordinal() & 1) != 0 && level.isLoaded(next) && level.getBlockEntity(next) instanceof EquipmentShellBlockEntity shell)
                largest = Math.min(largest, shell.largestBore(direction.getOpposite()));
        }
        return largest;
    }

    /** The port this cell offers towards {@code outward}, or null. */
    public ShapeRasterizer.@Nullable Port port(Direction outward) {
        if (shape == null) return null;
        return com.wormzjl.icheme.science.equipment.NozzlePorts.at(shape, cellX, cellY, cellZ, outward.getStepX(), outward.getStepY(), outward.getStepZ());
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);instruments.write(tag);
        write(tag);
        if (identity != 0) tag.putLong("FluidIdentity", identity);
        if (reactor != null) tag.put("Reactor", ReactorDesignTags.write(reactor));
        else if (reactorUnread != null) tag.put("Reactor", reactorUnread.copy());
    }

    /**
     * The design of the trickle bed this cell registers (S1.6): what the player imported and built, its zones' catalysts, distributors,
     * thermowells and sets. Empty on every other cell, on a reactor built by hand or by the test world, and where the saved design does
     * not read (kept as saved).
     */
    public java.util.Optional<com.wormzjl.icheme.science.reactor.ReactorDesign> reactorDesign() {
        return java.util.Optional.ofNullable(reactor);
    }

    /** Keeps {@code design} as the design of the trickle bed this cell registers (S1.6; null: none). */
    public void keepReactor(com.wormzjl.icheme.science.reactor.@Nullable ReactorDesign design) {
        reactor = design;
        reactorUnread = null;
        setChanged();
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);instruments.read(tag);
        weeping = tag.getBoolean("Weeping");
        reactor = null;
        reactorUnread = null;
        if (tag.contains("Reactor"))
            try {
                if (!tag.contains("Reactor", net.minecraft.nbt.Tag.TAG_COMPOUND)) throw new IllegalArgumentException("not a compound");
                reactor = ReactorDesignTags.read(tag.getCompound("Reactor"));
            } catch (IllegalArgumentException invalid) {
                reactorUnread = tag.get("Reactor") instanceof CompoundTag saved ? saved.copy() : null;
                IChemE.LOGGER.warn("equipment_compat at={} reactor design kept unread: {}", worldPosition.toShortString(), invalid.getMessage());
            }
        shape = null;
        key = null;
        paint = Paint.DEFAULT;
        nozzleFinishes = tag.contains("NozzleFinishes", net.minecraft.nbt.Tag.TAG_INT_ARRAY)
                ? tag.getIntArray("NozzleFinishes") : BARE_NOZZLES;
        nozzlePaintMask = 0;
        for (int i = 0; i < nozzleFinishes.length; i++)
            if (nozzleFinishes[i] != Paint.BARE) nozzlePaintMask |= 1 << i;
        name = DeviceNames.read(tag, "equipment_compat at=" + worldPosition.toShortString());
        layoutRevision = EquipmentRefresh.STALE;
        box = NO_BOX;
        identity = tag.getLong("FluidIdentity");
        lastView = null;
        roofLevel = tag.getFloat("RoofLevel");
        if (!Float.isFinite(roofLevel) || roofLevel < 0) {
            IChemE.LOGGER.warn("Equipment shell at {} has an invalid roof level {}; the roof lands", worldPosition, roofLevel);
            roofLevel = 0;
        }
        retired = null;
        retiredData = null;
        if (!tag.contains("Diameter")) return;
        try {
            // A cell outside the box of the current layout stays bound until its vessel is refreshed (it was placed by
            // a larger one); the box it was placed by, when saved, bounds it.
            int[] cell = tag.getIntArray("Cell"), placed = tag.contains("Box") ? tag.getIntArray("Box") : NO_BOX;
            if (cell.length != 3 || !validSavedCell(cell[0], cell[1], cell[2]))
                throw new IllegalArgumentException("Cell outside any vessel");
            if (placed.length != 3 || placed[0] < 0 || placed[1] < 0 || placed[2] < 0 || placed[0] > MAX_CELL || placed[1] > MAX_CELL || placed[2] > MAX_CELL)
                throw new IllegalArgumentException("Invalid placed box");
            cellX = cell[0];
            cellY = cell[1];
            cellZ = cell[2];
            box = placed;
            // A cell saved below shape fields 18 (decision D1, batch 2026-11-24-obsolete-compat-review): removed whole, as
            // a retired kind is, its kind named with the first field it lacks.
            var below = !tag.contains("Box", net.minecraft.nbt.Tag.TAG_INT_ARRAY) ? "Box"
                    : !tag.contains(LAYOUT_REVISION, net.minecraft.nbt.Tag.TAG_INT) ? LAYOUT_REVISION : null;
            var read = below == null ? design(tag) : belowBaseline(tag, below);
            if (read.retired() != null) {
                // Kept as saved until its structure is removed, so a save before then loses nothing of it.
                retired = read.retired();
                retiredData = tag.copy();
                return;
            }
            for (var repair : read.repairs())
                IChemE.LOGGER.warn("equipment_compat kind={} at={} repair={}", read.shape().kind().name().toLowerCase(Locale.ROOT), worldPosition.toShortString(), repair);
            Paint painted;
            try {
                painted = Paint.decode(tag.getIntArray("Paint"));
            } catch (IllegalArgumentException invalid) {
                painted = Paint.DEFAULT;
                IChemE.LOGGER.warn("equipment_compat at={} repair=paint ({}) -> default", worldPosition.toShortString(), invalid.getMessage());
            }
            assign(read.shape(), new ShapeRasterizer.Cell(cell[0], cell[1], cell[2]), tag.getLong("Nozzles"));
            paint = painted;
            layoutRevision = EquipmentRefresh.placedRevision(read.shape(), !read.repairs().isEmpty(), tag.getInt(LAYOUT_REVISION));
        } catch (IllegalArgumentException invalid) {
            IChemE.LOGGER.warn("Equipment shell at {} has invalid data and stays unbound: {}", worldPosition, invalid.getMessage());
        }
    }

    /** Valid bounds for the local cell coordinates stored in a shell tag. */
    public static boolean validSavedCell(int x, int y, int z) {
        return x >= 0 && x < MAX_CELL && y >= 0 && y < MAX_CELL && z >= 0 && z < MAX_CELL;
    }

    private void write(CompoundTag tag) {
        if (retiredData != null) {
            for (var name : retiredData.getAllKeys()) if (!tag.contains(name)) tag.put(name, retiredData.get(name).copy());
            return;
        }
        if (shape == null) return;
        writeShape(tag, shape);
        tag.putIntArray("Cell", new int[]{cellX, cellY, cellZ});
        tag.putLong("Nozzles", nozzles);
        tag.putIntArray("Paint", paint.encode());
        DeviceNames.write(tag, name);
        tag.putInt(LAYOUT_REVISION, layoutRevision);
        tag.putIntArray("Box", box);
        if (roofLevel > 0) tag.putFloat("RoofLevel", roofLevel);
    }

    /**
     * A shape's NBT: kind, diameter, tangent length, orientation, front, support, a column's trays and its component
     * design (shape fields 2, batch 2026-10-26-multi-machine-framework) and its turned nozzles (shape fields 3, finding
     * F3), a drum's side connections and whether it has a
     * boot, an air cooler's bank; a drum's and a designed shape's bottom outlet turns (a column's leaves to the front).
     */
    public static void writeShape(CompoundTag tag, EquipmentShape shape) {
        if (shape.kind() == EquipmentShape.Kind.EXCHANGER) tag.putString("ExchangerType", shape.exchangerType().name());
        if (shape.kind() == EquipmentShape.Kind.EXCHANGER)
            tag.putString("ExchangerBypass", shape.exchangerBypass().name());
        tag.putString("Kind", shape.kind().name().toLowerCase(Locale.ROOT));
        tag.putDouble("Diameter", shape.diameter());
        tag.putDouble("TangentLength", shape.tangentLength());
        tag.putString("Orientation", shape.orientation().name().toLowerCase(Locale.ROOT));
        tag.putString("Front", shape.front().name().toLowerCase(Locale.ROOT));
        tag.putInt("Support", shape.support());
        if (shape.trays() != null) {
            tag.putIntArray("Trays", shape.trays().encode());
            if (shape.trays().components() != null) tag.put("Components", ColumnDesignTags.writeComponents(shape.trays().components()));
            if (!shape.trays().turns().isEmpty()) tag.put("Turns", ColumnDesignTags.writeTurns(shape.trays().turns()));
            if (shape.trays().operating() != null) tag.put("Operating", ColumnDesignTags.writeOperating(shape.trays().operating()));
            ColumnDesignTags.writeSpecs(tag, shape.trays().designSpecs());
        } else {
            if (shape.drum()) {
                tag.putIntArray("Connections", EquipmentShape.Connection.encode(shape.connections()));
                tag.putBoolean("Boot", shape.boot());
            }
            tag.putInt("Outlet", shape.outlet());
        }
        if (shape.kind() == EquipmentShape.Kind.AIR_COOLER) tag.putIntArray("Bank", shape.bank().encode());
        if(shape.kind()==EquipmentShape.Kind.INDUCED_DRAFT_COOLING_TOWER)tag.putIntArray("TowerBank",shape.towerBank().encode());
        if (shape.kind() == EquipmentShape.Kind.BATCH_STILL) {
            // A batch still's options (shape fields 11, batch 2026-11-09-batch-distiller): enums by name.
            var still = new CompoundTag();
            still.putString("Heater", shape.still().heater().key());
            still.putString("Condenser", shape.still().condenser().key());
            still.putInt("Stages", shape.still().stages());
            tag.put("Still", still);
        }
        if (shape.designed() && com.wormzjl.icheme.science.equipment.UnitDesign.of(shape.kind()).hasDuty()) tag.put("Duty", writeDuty(shape.duty()));
        // The material of construction (shape fields 13, batch 2026-11-16-fouling-corrosion) by name, only when it is not
        // carbon steel: absent reads carbon steel, so a carbon steel structure's image stays as before the field.
        if (shape.material() != com.wormzjl.icheme.science.integrity.Metallurgy.CARBON_STEEL) tag.putString("Material", shape.material().name());
        // A drum's demister (shape fields 14, batch 2026-11-17-three-phase-separator), only when it has one: absent reads
        // none, so a drum without a pad keeps the image it had before the field.
        if (shape.demister()) tag.putBoolean("Demister", true);
        // A desalter's operating pressure (shape fields 19, batch 2026-11-24-test-world-desalter, D0), Pa absolute, only
        // when it has one: absent reads none, so a desalter without keeps the image it had before the field.
        if (shape.operatingPressure() > 0) tag.putDouble("OperatingPressure", shape.operatingPressure());
        // Its design feed rate, kg/s, and wash ratio (D7), each only when it has one.
        if (shape.feedRate() > 0) tag.putDouble("FeedRate", shape.feedRate());
        if (shape.washRatio() > 0) tag.putDouble("WashRatio", shape.washRatio());
        // A kettle's service (shape fields 20, steam generation batch, WP5) by name, only when it is not a reboiler: absent
        // reads a reboiler, so every shape keeps the image it had before the field.
        if (shape.service() != EquipmentShape.Service.REBOILER) tag.putString("Service", shape.service().name());
        // A shell boiler's heater (shape fields 20, steam generation batch, WP4) by name, only when it is not the solid grate:
        // absent reads the solid grate, so every other shape keeps its image.
        if (shape.boilerHeater() != EquipmentShape.BoilerHeater.SOLID) tag.putString("BoilerHeater", shape.boilerHeater().name());
        // A trickle-bed reactor's stated zones, m top first, its thermowells, m over the bottom tangent line, and its quench mask
        // (shape fields 21, batch 2026-12-12-reactor-shape-fields, W1.2), each only when stated: absent reads the computed
        // beds, three thermowells a bed and every distributor injecting, so every other shape keeps its image.
        if (!shape.zoneHeights().isEmpty()) tag.put("ZoneHeights", doubles(shape.zoneHeights()));
        if (!shape.thermowells().isEmpty()) tag.put("Thermowells", doubles(shape.thermowells()));
        if (shape.quenchMask() != EquipmentShape.ALL_QUENCH) tag.putInt("QuenchMask", shape.quenchMask());
    }

    /** {@code values} as a list tag of doubles. */
    private static net.minecraft.nbt.ListTag doubles(List<Double> values) {
        var list = new net.minecraft.nbt.ListTag();
        for (double v : values) list.add(net.minecraft.nbt.DoubleTag.valueOf(v));
        return list;
    }

    /** A list tag of doubles {@code name} as values; {@code null} where it holds anything else. */
    private static @org.jetbrains.annotations.Nullable List<Double> doubles(CompoundTag tag, String name) {
        if (tag.getTagType(name) != net.minecraft.nbt.Tag.TAG_LIST) return null;
        var list = (net.minecraft.nbt.ListTag) tag.get(name);
        if (!list.isEmpty() && list.getElementType() != net.minecraft.nbt.Tag.TAG_DOUBLE) return null;
        var out = new java.util.ArrayList<Double>();
        for (int i = 0; i < list.size(); i++) out.add(list.getDouble(i));
        return out;
    }

    /**
     * {@code shape} with its stated reactor fields read from {@code tag} (shape fields 21, W1.2), in the order the next one
     * is checked against: the zones, the quench mask, then the thermowells inside the tangent length those give. Absent is
     * the default with no repair; a field that is damaged, out of range or on a structure that is no trickle-bed reactor is
     * dropped, a named repair.
     */
    private static ShapeRepair.Read reactorFields(CompoundTag tag, ShapeRepair.Read read, int savedSupport) {
        var shape = read.shape();
        var repairs = new java.util.ArrayList<>(read.repairs());
        String kind = shape.kind().name().toLowerCase(Locale.ROOT);
        boolean reactor = shape.kind() == EquipmentShape.Kind.TRICKLE_BED_REACTOR;
        // The skirt first: the saved one where the saved zones allow it, one under their least raised to it, so they are kept
        // (ShapeRepair.reactorSupport). A skirt the read itself repaired (past the largest) is taken as repaired.
        var saved = tag.contains("ZoneHeights") ? doubles(tag, "ZoneHeights") : null;
        int savedMask = tag.contains("QuenchMask") ? tag.getInt("QuenchMask") : EquipmentShape.ALL_QUENCH;
        int support = reactor && saved != null ? ShapeRepair.reactorSupport(shape, Math.min(savedSupport, shape.support()), saved, savedMask, repairs) : shape.support();
        if (tag.contains("ZoneHeights")) {
            // Zones and mask together, so neither is checked against the other's default; the mask alone where it is refused.
            int mask = reactor && saved != null && stated(shape, support, saved, List.of(), savedMask) ? savedMask : EquipmentShape.ALL_QUENCH;
            if (reactor && saved != null && stated(shape, support, saved, List.of(), mask)) shape = shape.withStated(support, saved, mask);
            else {
                repairs.add("zone heights " + (saved == null ? "damaged" : saved) + " on a " + kind + " -> computed");
                // Read on the computed beds' least (readShape): a lower saved skirt rose with the zones dropped.
                if (reactor && shape.support() > savedSupport) repairs.add("support " + savedSupport + " -> " + shape.support());
            }
        }
        if (tag.contains("QuenchMask") && shape.quenchMask() != savedMask) {
            if (reactor && stated(shape, shape.zoneHeights(), List.of(), savedMask)) shape = shape.withQuench(savedMask);
            else repairs.add("quench mask " + savedMask + " on a " + kind + " -> every distributor");
        }
        if (tag.contains("Thermowells")) {
            var wells = doubles(tag, "Thermowells");
            if (reactor && wells != null && stated(shape, shape.zoneHeights(), wells, shape.quenchMask())) shape = shape.withThermowells(wells);
            else repairs.add("thermowells " + (wells == null ? "damaged" : wells) + " on a " + kind + " -> three a bed");
        }
        return new ShapeRepair.Read(shape, read.retired(), repairs);
    }

    /** Whether a trickle-bed reactor {@code shape} may state these fields (they are checked before the shape is made). */
    private static boolean stated(EquipmentShape shape, List<Double> zones, List<Double> wells, int mask) {
        return stated(shape, shape.support(), zones, wells, mask);
    }

    /** {@link #stated(EquipmentShape, List, List, int)} on a skirt {@code support} m high. */
    private static boolean stated(EquipmentShape shape, int support, List<Double> zones, List<Double> wells, int mask) {
        try {
            com.wormzjl.icheme.science.equipment.ShapeRepair.checkReactor(shape, support, zones, wells, mask);
            return true;
        } catch (IllegalArgumentException refused) {
            return false;
        }
    }

    /** A cell tag's design as {@link #readShape} reads it, one instance for every cell of the same design ({@link #DESIGNS}). */
    static ShapeRepair.Read design(CompoundTag tag) {
        var fields = new CompoundTag();
        for (var name : tag.getAllKeys()) if (!CELL_FIELDS.contains(name)) fields.put(name, tag.get(name));
        var read = DESIGNS.get(fields);
        // The kept key is a copy: the tag stays its caller's.
        return read != null ? read : DESIGNS.computeIfAbsent(fields.copy(), EquipmentShellBlockEntity::readShape);
    }

    /**
     * A saved shape read onto the current rules ({@link ShapeRepair}): every field by name, a refused one repaired, a kind
     * this build no longer has named as retired, and so is a shape saved below shape fields 18 ({@link #belowShapeFields}).
     * Throws for unsupported column and exchanger facts.
     */
    public static ShapeRepair.Read readShape(CompoundTag tag) {
        var below = belowShapeFields(tag);
        if (below != null) return belowBaseline(tag, below);
        var fields = saved(tag);
        if (EquipmentShape.Kind.GAS_TURBINE.name().equalsIgnoreCase(fields.kind())) {
            var design = com.wormzjl.icheme.science.equipment.UnitDesign.of(EquipmentShape.Kind.GAS_TURBINE);
            if (fields.length() != design.minLength(fields.diameter()) && fields.length() != design.maxLength(fields.diameter()))
                throw new IllegalArgumentException("Obsolete gas turbine shape");
        }
        ShapeRepair.kind(fields.kind()).ifPresent(kind -> UnitDesign.requireCatalogLength(kind, fields.diameter(), fields.length()));
        // A trickle bed's stated zones may allow a lower skirt than its computed beds (shape fields 21): its shape is read on
        // the computed least, and the zones then take the skirt as saved (reactorFields).
        int savedSupport = fields.support();
        boolean stated = tag.contains("ZoneHeights") && EquipmentShape.Kind.TRICKLE_BED_REACTOR.name().equalsIgnoreCase(fields.kind());
        var read = ShapeRepair.read(stated ? ShapeRepair.computedSkirt(fields) : fields);
        if (read.shape() != null && read.shape().column()) {
            var shape = read.shape();
            var trays = shape.trays().withDesignSpecs(ColumnDesignTags.readSpecs(tag));
            read = new ShapeRepair.Read(EquipmentShape.column(shape.diameter(), trays, shape.front(), shape.support()), read.retired(), read.repairs());
        }
        if (read.shape() != null && tag.contains("Material")) {
            // Shape fields 13: absent is carbon steel with no repair; a name this build does not have reads carbon steel, a repair.
            var repairs = new java.util.ArrayList<>(read.repairs());
            var material = ShapeRepair.material("material", tag.getString("Material"), repairs::add);
            read = new ShapeRepair.Read(read.shape().withMaterial(material), read.retired(), repairs);
        }
        if (read.shape() != null && tag.getBoolean("Demister")) {
            // Shape fields 14: absent is no demister with no repair; one saved on a structure that is no drum is dropped, a repair.
            if (read.shape().drum()) read = new ShapeRepair.Read(read.shape().withDemister(true), read.retired(), read.repairs());
            else {
                var repairs = new java.util.ArrayList<>(read.repairs());
                repairs.add("demister on a " + read.shape().kind().name().toLowerCase(Locale.ROOT) + " -> none");
                read = new ShapeRepair.Read(read.shape(), read.retired(), repairs);
            }
        }
        if (read.shape() != null && tag.contains("OperatingPressure")) {
            // Shape fields 19: absent is none with no repair; one out of range, or on a structure that is no desalter, is
            // dropped, a repair.
            double pressure = tag.getDouble("OperatingPressure");
            if (read.shape().kind() == EquipmentShape.Kind.DESALTER && pressure >= EquipmentShape.MIN_OPERATING_PRESSURE && pressure <= EquipmentShape.MAX_OPERATING_PRESSURE)
                read = new ShapeRepair.Read(read.shape().withOperatingPressure(pressure), read.retired(), read.repairs());
            else {
                var repairs = new java.util.ArrayList<>(read.repairs());
                repairs.add("operating pressure " + pressure + " Pa on a " + read.shape().kind().name().toLowerCase(Locale.ROOT) + " -> none");
                read = new ShapeRepair.Read(read.shape(), read.retired(), repairs);
            }
        }
        if (read.shape() != null && (tag.contains("FeedRate") || tag.contains("WashRatio"))) {
            // Shape fields 19 (D7): as the operating pressure, absent is none; out of range or on no desalter, dropped, a repair.
            double feed = tag.getDouble("FeedRate"), ratio = tag.getDouble("WashRatio");
            if (read.shape().kind() == EquipmentShape.Kind.DESALTER && feed >= 0 && feed <= EquipmentShape.MAX_FEED_RATE && ratio >= 0 && ratio <= EquipmentShape.MAX_WASH_RATIO)
                read = new ShapeRepair.Read(read.shape().withOperatingPoint(feed, ratio), read.retired(), read.repairs());
            else {
                var repairs = new java.util.ArrayList<>(read.repairs());
                repairs.add("feed rate " + feed + " kg/s and wash ratio " + ratio + " on a " + read.shape().kind().name().toLowerCase(Locale.ROOT) + " -> none");
                read = new ShapeRepair.Read(read.shape(), read.retired(), repairs);
            }
        }
        if (read.shape() != null && tag.contains("Service")) {
            // Shape fields 20: absent is a reboiler with no repair; a name this build does not have, or a service on a structure
            // that is no kettle, reads a reboiler, a repair.
            var name = tag.getString("Service");
            var service = java.util.Arrays.stream(EquipmentShape.Service.values()).filter(v -> v.name().equals(name)).findFirst().orElse(null);
            if (service != null && (service == EquipmentShape.Service.REBOILER || read.shape().kind() == EquipmentShape.Kind.KETTLE))
                read = new ShapeRepair.Read(read.shape().withService(service), read.retired(), read.repairs());
            else {
                var repairs = new java.util.ArrayList<>(read.repairs());
                repairs.add("service " + name + " on a " + read.shape().kind().name().toLowerCase(Locale.ROOT) + " -> reboiler");
                read = new ShapeRepair.Read(read.shape(), read.retired(), repairs);
            }
        }
        if (read.shape() != null && tag.contains("BoilerHeater")) {
            // Shape fields 20 (WP4): absent is the solid grate with no repair; a name this build does not have, or a heater on a
            // structure that is no shell boiler, reads the solid grate, a repair.
            var name = tag.getString("BoilerHeater");
            var heater = java.util.Arrays.stream(EquipmentShape.BoilerHeater.values()).filter(v -> v.name().equals(name)).findFirst().orElse(null);
            if (heater != null && (heater == EquipmentShape.BoilerHeater.SOLID || read.shape().kind() == EquipmentShape.Kind.SHELL_BOILER))
                read = new ShapeRepair.Read(read.shape().withBoilerHeater(heater), read.retired(), read.repairs());
            else {
                var repairs = new java.util.ArrayList<>(read.repairs());
                repairs.add("boiler heater " + name + " on a " + read.shape().kind().name().toLowerCase(Locale.ROOT) + " -> solid");
                read = new ShapeRepair.Read(read.shape(), read.retired(), repairs);
            }
        }
        if (read.shape() != null && (tag.contains("ZoneHeights") || tag.contains("Thermowells") || tag.contains("QuenchMask")))
            read = reactorFields(tag, read, stated ? savedSupport : read.shape().support());
        if(read.shape()!=null && read.shape().kind()==EquipmentShape.Kind.EXCHANGER) {
            // An exchanger's type by name: a name this build does not have reads standard, a repair.
            var repairs = new java.util.ArrayList<>(read.repairs());
            var type = ShapeRepair.exchangerType("exchanger type", tag.getString("ExchangerType"), repairs::add);
            read = new ShapeRepair.Read(read.shape().withExchangerType(type), read.retired(), repairs);
        }
        if (read.shape() != null && read.shape().kind() == EquipmentShape.Kind.EXCHANGER) {
            var bypass = EquipmentShape.ExchangerBypass.valueOf(tag.getString("ExchangerBypass"));
            read = new ShapeRepair.Read(read.shape().withExchangerBypass(bypass), read.retired(), read.repairs());
        }
        if (read.shape() != null && read.shape().kind() == EquipmentShape.Kind.BATCH_STILL) {
            // A batch still's options by name: a refused field is repaired to its default.
            var still = tag.getCompound("Still");
            var repairs = new java.util.ArrayList<>(read.repairs());
            var options = com.wormzjl.icheme.science.equipment.BatchStillOptions.read(still.getString("Heater"), still.getString("Condenser"), still.getInt("Stages"), repairs);
            return new ShapeRepair.Read(read.shape().withStill(options), read.retired(), repairs);
        }
        if(read.shape()==null||read.shape().kind()!=EquipmentShape.Kind.INDUCED_DRAFT_COOLING_TOWER)return read;
        try{return new ShapeRepair.Read(read.shape().withTowerBank(com.wormzjl.icheme.science.equipment.TowerBank.decode(tag.getIntArray("TowerBank"))),null,read.repairs());}
        catch(IllegalArgumentException invalid){var repairs=new java.util.ArrayList<>(read.repairs());repairs.add("structure bank -> one cell: "+invalid.getMessage());return new ShapeRepair.Read(read.shape(),null,repairs);}
    }

    /**
     * The first field shape fields 18 requires that {@code tag} lacks, or null (decision D1, batch
     * 2026-11-24-obsolete-compat-review): what {@link #writeShape} always writes for the saved kind, a component design's
     * counts and exchanger types among them. A kind this build does not have is checked for the common fields only: it is
     * retired by its kind.
     */
    public static @Nullable String belowShapeFields(CompoundTag tag) {
        for (var key : java.util.List.of("Kind", "Diameter", "TangentLength", "Orientation", "Front", "Support")) if (!tag.contains(key)) return key;
        var kind = ShapeRepair.kind(tag.getString("Kind")).orElse(null);
        if (kind == null) return null;
        var keys = new java.util.ArrayList<String>();
        if (kind == EquipmentShape.Kind.COLUMN) keys.addAll(java.util.List.of("Trays", "DesignerSpecs"));
        else {
            if (kind == EquipmentShape.Kind.DRUM) keys.addAll(java.util.List.of("Connections", "Boot"));
            keys.add("Outlet");
        }
        if (kind == EquipmentShape.Kind.AIR_COOLER) keys.add("Bank");
        if (kind == EquipmentShape.Kind.INDUCED_DRAFT_COOLING_TOWER) keys.add("TowerBank");
        if (kind == EquipmentShape.Kind.EXCHANGER) keys.addAll(java.util.List.of("ExchangerType", "ExchangerBypass"));
        for (var key : keys) if (!tag.contains(key)) return key;
        if (kind == EquipmentShape.Kind.BATCH_STILL) {
            var missing = missing(tag, "Still", "Heater", "Condenser", "Stages");
            if (missing != null) return missing;
        }
        if (kind.designed() && UnitDesign.of(kind).hasDuty()) {
            var missing = missing(tag, "Duty", "Flow", "Head", "PolytropicHead", "Power", "Poles", "Drive", "Exhaust", "BaseSpeed");
            if (missing != null) return missing;
        }
        if (kind == EquipmentShape.Kind.COLUMN && tag.contains("Components", net.minecraft.nbt.Tag.TAG_COMPOUND))
            return missing(tag, "Components", "CondenserUnits", "KettleUnits", "CoolerUnits", "TrimUnits", "Exchangers");
        return null;
    }

    /** The record {@code key} of {@code tag}, or the first of its {@code fields} it lacks, named {@code key.field}; null when whole. */
    static @Nullable String missing(CompoundTag tag, String key, String... fields) {
        if (!tag.contains(key, net.minecraft.nbt.Tag.TAG_COMPOUND)) return key;
        var record = tag.getCompound(key);
        for (var field : fields) if (!record.contains(field)) return key + "." + field;
        return null;
    }

    /** A shape saved below shape fields 18, read as retired: its saved kind with the first field it lacks (decision D1). */
    private static ShapeRepair.Read belowBaseline(CompoundTag tag, String field) {
        return new ShapeRepair.Read(null, tag.getString("Kind") + " saved below shape fields 18 (no " + field + ")", java.util.List.of());
    }

    /**
     * A machine's design point (shape fields 8, batch 2026-11-03-rotating-machinery): its numbers, its drive and its steam
     * class by name (the steam class only where it has one).
     */
    public static CompoundTag writeDuty(com.wormzjl.icheme.science.equipment.MachineDuty duty) {
        var tag = new CompoundTag();
        tag.putDouble("Flow", duty.flow());
        tag.putDouble("Head", duty.head());
        tag.putDouble("PolytropicHead", duty.polytropicHead());
        tag.putDouble("Power", duty.power());
        tag.putInt("Poles", duty.poles());
        tag.putString("Drive", duty.drive().name());
        if (duty.steam() != null) tag.putString("Steam", duty.steam().name());
        tag.putDouble("Exhaust", duty.exhaust());
        tag.putDouble("BaseSpeed", duty.baseSpeed());
        return tag;
    }

    /** A design point as saved, or null where the shape has none (a field that is not a compound, or a draft of a form without one). */
    public static ShapeRepair.@org.jetbrains.annotations.Nullable SavedDuty savedDuty(CompoundTag tag) {
        if (!tag.contains("Duty", net.minecraft.nbt.Tag.TAG_COMPOUND)) return null;
        var d = tag.getCompound("Duty");
        return new ShapeRepair.SavedDuty(d.getDouble("Flow"), d.getDouble("Head"), d.getDouble("PolytropicHead"), d.getDouble("Power"), d.getInt("Poles"),
                d.contains("Drive") ? d.getString("Drive") : null, d.contains("Steam") ? d.getString("Steam") : null, d.getDouble("Exhaust"),d.getDouble("BaseSpeed"));
    }

    /** The shape fields of {@code tag} as written, before any rule reads them. */
    public static ShapeRepair.Saved saved(CompoundTag tag) {
        return new ShapeRepair.Saved(tag.getString("Kind"), tag.getString("Front"), tag.contains("Orientation") ? tag.getString("Orientation") : null,
                tag.getDouble("Diameter"), tag.getDouble("TangentLength"), tag.getInt("Support"), tag.contains("Trays") ? tag.getIntArray("Trays") : null,
                tag.contains("Connections") ? tag.getIntArray("Connections") : null, tag.getBoolean("Boot"), tag.getInt("Outlet"),
                tag.contains("Bank") ? tag.getIntArray("Bank") : null, ColumnDesignTags.saved(tag, "Components"), ColumnDesignTags.savedTurns(tag, "Turns"),
                ColumnDesignTags.savedOperating(tag, "Operating"), savedDuty(tag));
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        var tag = new CompoundTag();instruments.write(tag);
        write(tag);
        if (level instanceof ServerLevel server) {
            var finishes = EquipmentStructure.nozzleFinishes(server, this);
            if (finishes.length != 0) tag.putIntArray("NozzleFinishes", finishes);
        }
        if(identity!=0)tag.putLong("FluidIdentity",identity);
        // A weeping wall (batch 2026-11-16-fouling-corrosion, WP4): presentation only, never saved.
        if (!weeps.isEmpty()) tag.putBoolean("Weeping", true);
        return tag;
    }

    @Override
    protected void clientGeometryChanged() {
        trackMoving();
        trackRoof();
        if (level != null && level.isClientSide()) {
            if (weeping) com.wormzjl.icheme.ClientHooks.client().weepsTracked(this);
            else com.wormzjl.icheme.ClientHooks.client().weepsForgotten(this);
        }
    }

    @Override
    public ModelData getModelData() {
        if (key == null) return ModelData.EMPTY;
        if (nozzlePaintMask == 0) return ModelData.of(CELL, key);
        return ModelData.builder().with(CELL, key).with(NOZZLE_PAINT, nozzlePaintMask).build();
    }
}
