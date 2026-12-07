package com.wormzjl.icheme.world.level.block.entity;

import com.wormzjl.icheme.registry.ModBlockEntities;
import com.wormzjl.icheme.runtime.control.DataBus;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.science.equipment.ConduitGeometry;
import com.wormzjl.icheme.world.level.block.ConduitBlock;
import com.wormzjl.icheme.world.level.block.LinePieces;

import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.*;

import java.util.*;

/**
 * Chunk model copy of cable facts. The registered control store remains authoritative across chunk
 * unloading.
 */
public final class ConduitBlockEntity extends ModelledBlockEntity implements LinePieces.Copy {
    private List<LinePieces.Piece> pieces = List.of();

    public List<LinePieces.Piece> linePieces() {
        return pieces;
    }

    public void linePieces(List<LinePieces.Piece> value) {
        if (pieces.equals(value)) return;
        pieces = List.copyOf(value);
        setChanged();
        LinePieces.clientCopy(this, pieces);
        if (level != null && !level.isClientSide())
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }

    /** Client-thread loaded geometry index; never scans or loads world chunks for tool marks. */
    private static final Set<ConduitBlockEntity> CLIENT_CABLES =
            Collections.newSetFromMap(new WeakHashMap<>());

    public static List<ConduitBlockEntity> clientCables() {
        return List.copyOf(CLIENT_CABLES);
    }

    public static final ModelProperty<ConduitGeometry.Key> GEOMETRY = new ModelProperty<>();
    public static final ModelProperty<Boolean> MARKED = new ModelProperty<>();
    /** The socket leads this cell draws in its chunk model (a conduit's or a rack's): absent where it hosts none. */
    public static final ModelProperty<List<Lead>> LEADS = new ModelProperty<>();

    /**
     * A socket lead as its host cell's chunk model draws it (batch 2026-12-04-test-world-pump-control, bench F2): the lead's
     * look (the way it leaves the socket, its cable point less its port centre, its medium) and its port centre less the host
     * cell's lower corner. A lead belongs to the cable cell it enters ({@link LinePieces.Piece}), so its host is that cell.
     */
    public record Lead(Direction outward, net.minecraft.world.phys.Vec3 end, com.wormzjl.icheme.science.equipment.CableMedium medium,
                       net.minecraft.world.phys.Vec3 offset) {
        public static Lead of(com.wormzjl.icheme.runtime.control.DataPort port, BlockPos host) {
            return new Lead(port.face().getOpposite(), port.cablePoint().subtract(port.centre()), port.kind().medium(),
                    port.centre().subtract(host.getX(), host.getY(), host.getZ()));
        }

        /** The leads of {@code pieces} hosted at {@code host}, in their order. */
        public static List<Lead> of(List<LinePieces.Piece> pieces, BlockPos host) {
            if (pieces.isEmpty()) return List.of();
            var out = new ArrayList<Lead>(pieces.size());
            for (var piece : pieces) out.add(of(piece.port(), host));
            return List.copyOf(out);
        }
    }
    private ConduitGeometry.Key geometry;
    private Map<Direction, UUID> endpoints = Map.of();

    public ConduitBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.DATA_CABLE.get(), pos, state);
        geometry = new ConduitGeometry.Key(0, 0, ((ConduitBlock) state.getBlock()).medium());
    }

    public net.neoforged.neoforge.energy.IEnergyStorage energy() {
        return geometry.medium() == com.wormzjl.icheme.science.equipment.CableMedium.POWER
                        && level instanceof ServerLevel server
                ? com.wormzjl.icheme.runtime.power.PowerNetwork.of(server.getServer())
                        .capability(cable().site())
                : null;
    }

    public ConduitGeometry.Key geometry() {
        return geometry;
    }

    public DataBus.Cable cable() {
        if (level == null) throw new IllegalStateException("Cable has no level");
        return new DataBus.Cable(
                new DataBus.Site(level.dimension().location().toString(), worldPosition, 0),
                geometry,
                0,
                endpoints);
    }

    public void configure(DataBus.Cable cable) {
        if (!cable.site().cell().equals(worldPosition)
                || cable.site().lane() != 0
                || level == null
                || !cable.site().dimension().equals(level.dimension().location().toString()))
            throw new IllegalArgumentException("Cable belongs to another cell");
        if (cable.geometry().medium() != ((ConduitBlock) getBlockState().getBlock()).medium())
            throw new IllegalArgumentException("Cable medium differs from its block");
        geometry = cable.geometry();
        endpoints = cable.endpoints();
        setChanged();
        if (level instanceof ServerLevel server) {
            var state = getBlockState();
            for (var face : Direction.values())
                state =
                        state.setValue(
                                ConduitBlock.connection(face),
                                (geometry.joints() & (1 << face.ordinal())) != 0);
            level.setBlock(worldPosition, state, Block.UPDATE_CLIENTS);
            FluidWorldAuthority.find(server.getServer()).ifPresent(w -> w.controls().cable(cable));
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        } else refreshModelData();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        LinePieces.clientCopy(this, pieces);
        if (level != null && level.isClientSide()) CLIENT_CABLES.add(this);
        if (level instanceof ServerLevel server)
            FluidWorldAuthority.find(server.getServer()).ifPresent(w -> w.controls().loaded(this));
    }

    /** The key the cells around were last re-meshed for, on the client: a packet that leaves the key as it was re-meshes nothing. */
    private ConduitGeometry.Key meshed;

    @Override
    protected void clientGeometryChanged() {
        if (level == null || !level.isClientSide()) return;
        CLIENT_CABLES.add(this);
        if (geometry.equals(meshed)) return;
        meshed = geometry;
        remeshAround();
    }

    /** Set while the chunk unloads: its cells leave together, and their neighbours keep their look until it reloads. */
    private boolean unloading;

    @Override
    public void setRemoved() {
        LinePieces.unloaded(this);
        super.setRemoved();
        if (level != null && level.isClientSide()) {
            CLIENT_CABLES.remove(this);
            if (!unloading) remeshAround();
        }
    }

    /**
     * A cable cell's drawn bends read the cable keys of the cells up to two away ({@code ConduitModel.BENDS}), so when this
     * cell's key changes or it goes, the loaded cable cells within two cells (taxicab: every cell its old or new joints and
     * its neighbours' far joints reach) refresh their model data and re-mesh; their sections may lie across a border.
     */
    private void remeshAround() {
        var cursor = new BlockPos.MutableBlockPos();
        for (int dx = -2; dx <= 2; dx++)
            for (int dy = -2; dy <= 2; dy++)
                for (int dz = -2; dz <= 2; dz++) {
                    int steps = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
                    if (steps == 0 || steps > 2) continue;
                    cursor.setWithOffset(worldPosition, dx, dy, dz);
                    if (!level.isLoaded(cursor)) continue;
                    if (level.getBlockEntity(cursor) instanceof ConduitBlockEntity cable && !cable.isRemoved()) {
                        cable.requestModelDataUpdate();
                        var state = cable.getBlockState();
                        level.sendBlockUpdated(cable.getBlockPos(), state, state, 0);
                    }
                }
    }

    @Override
    public void onChunkUnloaded() {
        unloading = true;
        LinePieces.unloaded(this);
        super.onChunkUnloaded();
        if (level != null && level.isClientSide()) CLIENT_CABLES.remove(this);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        tag.put("LinePieces", LinePieces.save(pieces));
        tag.putString("Medium", geometry.medium().name());
        tag.putInt("Joints", geometry.joints());
        tag.putLong("Offsets", geometry.offsets());
        tag.put("Endpoints", DataBus.saveEndpoints(endpoints));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        pieces = LinePieces.load(tag);
        LinePieces.clientCopy(this, pieces);
        try {
            geometry =
                    new ConduitGeometry.Key(
                            tag.getInt("Joints"),
                            tag.getLong("Offsets"),
                            ((ConduitBlock) getBlockState().getBlock()).medium());
        } catch (IllegalArgumentException invalid) {
            geometry =
                    new ConduitGeometry.Key(
                            0, 0, ((ConduitBlock) getBlockState().getBlock()).medium());
        }
        try {
            endpoints = DataBus.loadEndpoints(tag.getList("Endpoints", 10));
        } catch (IllegalArgumentException invalid) {
            endpoints = Map.of();
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider provider) {
        return saveWithoutMetadata(provider);
    }

    @Override
    public ModelData getModelData() {
        var data = ModelData.builder()
                .with(GEOMETRY, geometry)
                .with(
                        MARKED,
                        ConduitGeometry.markedAt(
                                worldPosition.getX(), worldPosition.getY(), worldPosition.getZ()));
        if (!pieces.isEmpty()) data.with(LEADS, Lead.of(pieces, worldPosition));
        return data.build();
    }
}
