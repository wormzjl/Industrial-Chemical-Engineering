package com.wormzjl.icheme.world.level.block.entity;

import com.wormzjl.icheme.registry.ModBlockEntities;
import com.wormzjl.icheme.runtime.control.DataPort;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.science.control.WallShapes;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Objects;
import java.util.UUID;

/**
 * One display panel (control system brief 20): what it shows, set by the server's wall rules ({@code DisplayWalls}): the wall
 * record it belongs to (null for none), the state of its component ({@link WallShapes.State}), its column and row in the
 * record's rectangle (-1 outside it) with the rectangle's size, and the wall's socket where it stands on this panel. All of
 * it is display state the rules compute again; the facts are the control store's.
 */
public final class DisplayPanelBlockEntity extends BlockEntity implements DataPort.Owner {
    private UUID wall;
    private WallShapes.State state = WallShapes.State.TOO_SMALL;
    private int col = -1, row = -1, cols = 1, rows = 1;
    private DataPort port;

    public DisplayPanelBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.DISPLAY_PANEL.get(), pos, state);
    }

    /** The wall record it belongs to, null for none. */
    public UUID wall() {
        return wall;
    }

    public WallShapes.State state() {
        return state;
    }

    public int col() {
        return col;
    }

    public int row() {
        return row;
    }

    public int cols() {
        return cols;
    }

    public int rows() {
        return rows;
    }

    /** Whether it is its formed wall's origin, the panel whose renderer draws the whole face. */
    public boolean origin() {
        return wall != null && state == WallShapes.State.WALL && col == 0 && row == 0;
    }

    @Override
    public DataPort dataPort() {
        return port;
    }

    /** What the wall rules set: record, state, place, size and socket. */
    public void show(UUID wall, WallShapes.State state, int col, int row, int cols, int rows, DataPort port) {
        if (Objects.equals(this.wall, wall) && this.state == state && this.col == col && this.row == row && this.cols == cols
                && this.rows == rows && Objects.equals(this.port, port)) return;
        this.wall = wall;
        this.state = Objects.requireNonNull(state);
        this.col = col;
        this.row = row;
        this.cols = cols;
        this.rows = rows;
        this.port = port;
        changed();
    }

    /** Its record, place, size and socket as the facts hold them at a load; its state stays until the wall's check. */
    public void bound(UUID wall, int col, int row, int cols, int rows, DataPort port) {
        show(wall, state, col, row, cols, rows, port);
    }

    private void changed() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server)
            FluidWorldAuthority.find(server.getServer()).ifPresent(w -> w.controls().wallLoaded(this));
        else if (level != null) {
            com.wormzjl.icheme.ClientHooks.client().socketLoaded(this);
            com.wormzjl.icheme.ClientHooks.client().wallPanelLoaded(this);
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level != null && level.isClientSide()) {
            com.wormzjl.icheme.ClientHooks.client().socketUnloaded(this);
            com.wormzjl.icheme.ClientHooks.client().wallPanelUnloaded(this);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        if (wall != null) tag.putUUID("Wall", wall);
        tag.putString("State", state.name());
        tag.putInt("Col", col);
        tag.putInt("Row", row);
        tag.putInt("Cols", cols);
        tag.putInt("Rows", rows);
        if (port != null) tag.put("DataPort", port.save());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        wall = tag.hasUUID("Wall") ? tag.getUUID("Wall") : null;
        try {
            state = WallShapes.State.valueOf(tag.getString("State"));
        } catch (IllegalArgumentException unknown) {
            state = WallShapes.State.TOO_SMALL;
        }
        col = tag.contains("Col") ? tag.getInt("Col") : -1;
        row = tag.contains("Row") ? tag.getInt("Row") : -1;
        cols = Math.max(1, tag.getInt("Cols"));
        rows = Math.max(1, tag.getInt("Rows"));
        try {
            port = tag.contains("DataPort", 10) ? DataPort.load(tag.getCompound("DataPort")) : null;
        } catch (IllegalArgumentException invalid) {
            port = null;
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider provider) {
        return saveWithoutMetadata(provider);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider provider) {
        loadAdditional(tag, provider);
        if (level != null) {
            com.wormzjl.icheme.ClientHooks.client().socketLoaded(this);
            com.wormzjl.icheme.ClientHooks.client().wallPanelLoaded(this);
        }
    }
}
