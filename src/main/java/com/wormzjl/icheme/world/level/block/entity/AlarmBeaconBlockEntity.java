package com.wormzjl.icheme.world.level.block.entity;

import com.wormzjl.icheme.registry.ModBlockEntities;
import com.wormzjl.icheme.runtime.control.AlarmSound;
import com.wormzjl.icheme.runtime.control.DataPort;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;

import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.UUID;

/**
 * An alarm beacon (batch 2026-11-15-fluid-interfaces, W9): its control identity and its data socket, as a controller's.
 * Its settings are control facts; its lamp and horn are its block state, which the control service sets at its cadence.
 * It ticks nothing. Its horn's sound (owner jobs, 2026-12-04) is display data: the control service copies the beacon's fact into it at
 * its cadence ({@link #show}), and the update tag carries it to the clients ({@code Sound}, by name); it is never saved here.
 */
public final class AlarmBeaconBlockEntity extends BlockEntity implements DataPort.Owner {
    private UUID identity = UUID.randomUUID();
    private DataPort port;
    /** The horn's sound as the control facts last named it: display data, never saved (the fact is the control store's). */
    private AlarmSound sound = AlarmSound.DEFAULT;

    public AlarmBeaconBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.ALARM_BEACON.get(), pos, state);
    }

    public UUID identity() {
        return identity;
    }

    @Override
    public DataPort dataPort() {
        return port;
    }

    /** The sound this beacon's horn plays (the client's copy, from the update tag). */
    public AlarmSound sound() {
        return sound;
    }

    /** The control service names the horn's sound (server, at its cadence): a change goes to the clients with the update tag. */
    public void show(AlarmSound next) {
        if (next == null || next == sound) return;
        sound = next;
        if (level != null && !level.isClientSide()) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    public void bind(UUID id, DataPort port) {
        identity = id;
        this.port = port;
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server)
            FluidWorldAuthority.find(server.getServer()).ifPresent(w -> w.controls().loaded(this));
        else if (level != null) {
            com.wormzjl.icheme.ClientHooks.client().socketLoaded(this);
            com.wormzjl.icheme.ClientHooks.client().beaconTracked(this);
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level != null && level.isClientSide()) {
            com.wormzjl.icheme.ClientHooks.client().socketUnloaded(this);
            com.wormzjl.icheme.ClientHooks.client().beaconForgotten(this);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        tag.putUUID("ControlIdentity", identity);
        if (port != null) tag.put("DataPort", port.save());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        if (tag.hasUUID("ControlIdentity")) identity = tag.getUUID("ControlIdentity");
        try {
            port = tag.contains("DataPort", 10) ? DataPort.load(tag.getCompound("DataPort")) : null;
        } catch (IllegalArgumentException invalid) {
            port = null;
        }
        // Only an update tag carries the sound; a saved tag has none and reads the default until the control service shows it.
        sound = AlarmSound.named(tag.contains("Sound", 8) ? tag.getString("Sound") : null);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider provider) {
        var tag = saveWithoutMetadata(provider);
        tag.putString("Sound", sound.name());
        return tag;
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
            com.wormzjl.icheme.ClientHooks.client().beaconTracked(this);
        }
    }
}
