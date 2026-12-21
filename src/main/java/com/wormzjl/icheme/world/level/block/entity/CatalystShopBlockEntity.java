package com.wormzjl.icheme.world.level.block.entity;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.registry.ModBlockEntities;
import com.wormzjl.icheme.world.inventory.CatalystShopMenu;
import com.wormzjl.icheme.world.inventory.CatalystShopSlots;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * A catalyst shop (batch 2026-12-12-catalyst-item-shop, C1.3; CATALYST_REACTOR_PLAN.md 3.5): the designs the players saved
 * on it ({@link CatalystShopTags}, at most {@link CatalystShopTags#MOST}) and its two slots, {@link #INPUT} (a catalyst to
 * regenerate) and {@link #OUTPUT} (what the shop made or burnt, taken only). Facts, saved in {@code saveAdditional}; no update
 * tag, as the process simulator's block has none: the menu's slots reach the client through the game's container sync, and
 * the designs in the menu's opening data and {@code CatalystShopNetwork.Designs}. It solves nothing and touches no process state.
 */
public class CatalystShopBlockEntity extends BlockEntity implements MenuProvider {
    /** The slots' indices. */
    public static final int INPUT = CatalystShopSlots.INPUT, OUTPUT = CatalystShopSlots.OUTPUT, SLOTS = CatalystShopSlots.COUNT;
    private static final String TAG_DESIGNS = "Designs", TAG_SLOTS = "Slots";

    private List<CatalystShopTags.Entry> designs = List.of();
    private List<CompoundTag> unread = List.of();
    private final CatalystShopSlots slots = new CatalystShopSlots(this::setChanged);

    public CatalystShopBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CATALYST_SHOP.get(), pos, state);
    }

    /** The two slots: the shop's own handler; {@code setStackInSlot} is the shop's way in, past {@code isItemValid}. */
    public CatalystShopSlots slots() {
        return slots;
    }

    /** The designs kept, in the order they were first saved. */
    public List<CatalystShopTags.Entry> designs() {
        return designs;
    }

    /** The saved design named {@code name}, if any. */
    public Optional<CatalystShopTags.Entry> design(String name) {
        return designs.stream().filter(e -> e.name().equals(name)).findFirst();
    }

    /**
     * Keeps {@code entry}: in place of the design of the same name, else after the others. Refused (false) when the shop already
     * keeps {@link CatalystShopTags#MOST} entries, unread ones counted, and none has that name.
     */
    public boolean saveDesign(CatalystShopTags.Entry entry) {
        var next = new ArrayList<>(designs);
        boolean replaced = false;
        for (int k = 0; k < next.size(); k++)
            if (next.get(k).name().equals(entry.name())) {
                next.set(k, entry);
                replaced = true;
            }
        if (!replaced) {
            if (next.size() + unread.size() >= CatalystShopTags.MOST) return false;
            next.add(entry);
        }
        designs = List.copyOf(next);
        setChanged();
        return true;
    }

    /** Removes the design named {@code name}; false when there is none. */
    public boolean deleteDesign(String name) {
        var next = new ArrayList<>(designs);
        if (!next.removeIf(e -> e.name().equals(name))) return false;
        designs = List.copyOf(next);
        setChanged();
        return true;
    }

    /** Drops the slots' items at {@code pos} and empties them: the shop is broken. */
    public void dropSlots(Level level, BlockPos pos) {
        for (int k = 0; k < SLOTS; k++) {
            var stack = slots.getStackInSlot(k);
            if (!stack.isEmpty()) Containers.dropItemStack(level, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, stack.copy());
            slots.setStackInSlot(k, ItemStack.EMPTY);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!designs.isEmpty() || !unread.isEmpty()) tag.put(TAG_DESIGNS, CatalystShopTags.write(designs, unread));
        tag.put(TAG_SLOTS, slots.serializeNBT(registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        var read = CatalystShopTags.read(tag.getList(TAG_DESIGNS, Tag.TAG_COMPOUND));
        designs = List.copyOf(read.designs());
        unread = List.copyOf(read.unread());
        for (var repair : read.repairs()) IChemE.LOGGER.warn("Catalyst shop at {}: {}", worldPosition.toShortString(), repair);
        if (tag.contains(TAG_SLOTS, Tag.TAG_COMPOUND)) slots.deserializeNBT(registries, tag.getCompound(TAG_SLOTS));
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.icheme.catalyst_shop");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        return level == null ? null : new CatalystShopMenu(containerId, inventory, ContainerLevelAccess.create(level, worldPosition), worldPosition, slots);
    }
}
