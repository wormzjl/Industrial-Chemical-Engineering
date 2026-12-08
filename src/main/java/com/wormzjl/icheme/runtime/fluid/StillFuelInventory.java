package com.wormzjl.icheme.runtime.fluid;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.wormzjl.icheme.science.plant.still.BatchStill;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * The single item slot belonging to each solid-fired pot or solid-fired boiler (steam generation batch, WP4), in the same
 * checkpoint as its burning energy: the still's {@link StillUnit#fuelStack}, the boiler's {@link BoilerUnit#fuelStack}.
 */
final class StillFuelInventory {
    /** A slot's owner: its stack as SNBT ("" empty) and how a new stack is written back. */
    private interface Holder {
        String stack();
        void put(String stack);
    }

    private final FluidWorldAuthority world;

    StillFuelInventory(FluidWorldAuthority world) {
        this.world = world;
    }

    /** Validate saved stacks with the live registry before the first process slice. */
    void restore() {
        for (var saved : world.topology.stills().values()) {
            if (saved.heater() == BatchStill.Heater.SOLID) contents(holder(saved.id()));
        }
        for (long id : world.topology.boilers().keySet()) contents(holder(id));
    }

    @Nullable IItemHandler slot(long pot) {
        return holder(pot) == null ? null : new Port(pot);
    }

    /** Unit {@code id}'s slot: a solid still's, else a solid boiler's (WP4); null for neither. */
    private @Nullable Holder holder(long id) {
        var still = unit(id);
        if (still != null) return new Holder() {
            public String stack() { return still.fuelStack(); }
            public void put(String stack) { world.topology.still(world.topology.still(id).withFuelStack(stack)); }
        };
        var r = world.topology.active().get(id);
        if (!BoilerCut.cut(r) || r.spec().boiler().heater() != com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec.Heater.SOLID || world.boilers == null) return null;
        return new Holder() {
            public String stack() { var s = world.boilers.unit(id).fuelStack(); return s == null ? "" : s; }
            public void put(String stack) { world.topology.boiler(world.boilers.unit(id).withFuelStack(stack)); }
        };
    }



    private @Nullable StillUnit unit(long pot) {
        var u = world.topology.still(pot);
        if (u == null || u.heater() != BatchStill.Heater.SOLID) return null;
        if (u.fuelStack() != null) return u;
        // A solid-fired pot without a stack (one rebuilt from another heater keeps the none it had) starts empty.
        u = u.withFuelStack("");
        world.topology.still(u);
        return u;
    }

    private ItemStack decode(CompoundTag tag) {
        var ops = world.server.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        return ItemStack.CODEC.parse(ops, tag).getOrThrow();
    }

    private ItemStack contents(Holder h) {
        if (h == null || h.stack().isEmpty()) return ItemStack.EMPTY;
        try {
            return decode(TagParser.parseTag(h.stack()));
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException("Invalid fuel item in a fuel slot", e);
        }
    }

    private String encode(ItemStack stack) {
        return stack.isEmpty() ? "" : stack.save(world.server.registryAccess()).toString();
    }

    /** Takes one item from unit {@code pot}'s slot: its heat, J ({@code SolidFuelCatalog.energy}); 0 for an empty slot or none. */
    double burn(long pot) {
        var h = holder(pot);
        var stack = contents(h);
        double energy = EquipmentShellBlockEntity.fuelEnergy(stack);
        if (!(energy > 0)) return 0;
        var next = stack.getCount() == 1 ? stack.getCraftingRemainingItem() : stack.copyWithCount(stack.getCount() - 1);
        h.put(encode(next));
        return energy;
    }

    /** A retained hopper capability always looks up the current pot, including after it was dismantled. */
    private final class Port implements IItemHandler {
        private final long pot;
        Port(long pot) { this.pot = pot; }

        @Override public int getSlots() { return 1; }
        @Override public int getSlotLimit(int slot) { return net.minecraft.world.item.Item.ABSOLUTE_MAX_STACK_SIZE; }
        @Override public boolean isItemValid(int slot, ItemStack stack) {
            return slot == 0 && EquipmentShellBlockEntity.fuelEnergy(stack) > 0;
        }
        @Override public ItemStack getStackInSlot(int slot) {
            return slot == 0 ? contents(holder(pot)) : ItemStack.EMPTY;
        }
        @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            var h = holder(pot);
            if (h == null || !isItemValid(slot, stack)) return stack;
            var inventory = new ItemStackHandler(1);
            inventory.setStackInSlot(0, contents(h));
            var rest = inventory.insertItem(0, stack, simulate);
            if (!simulate && rest.getCount() < stack.getCount()) commit(h, inventory);
            return rest;
        }
        @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
            var h = holder(pot);
            if (slot != 0 || amount <= 0 || h == null) return ItemStack.EMPTY;
            var inventory = new ItemStackHandler(1);
            inventory.setStackInSlot(0, contents(h));
            var result = inventory.extractItem(0, amount, simulate);
            if (!simulate && !result.isEmpty()) commit(h, inventory);
            return result;
        }
        private void commit(Holder h, ItemStackHandler inventory) {
            h.put(encode(inventory.getStackInSlot(0)));
            world.stillFuelChanged(pot);
        }
    }
}
