package com.wormzjl.icheme.runtime.fluid;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.wormzjl.icheme.science.plant.still.BatchStill;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

/**
 * The item slots of each solid-fired pot and solid-fired boiler (steam generation batch, WP4; batch
 * 2026-12-09-boiler-revision D7), in the same checkpoint as its burning energy: the still's {@link StillUnit#slots}, the
 * boiler's {@link BoilerUnit#slots}. {@link ItemSlots#FUEL} fuel slots, then {@link ItemSlots#ASH} ash slots and the pit's ash
 * under one item ({@link AshPit}).
 *
 * <ul>
 * <li>{@link #slot}: every slot, for the feeder screen's slots (FeederNetwork), the page's readings and a broken unit's drop.</li>
 * <li>{@link #inlet}: the feeder's inlet face (insert only, fuel items only, into the fuel slots).</li>
 * <li>{@link #ashOutlet}: the ash outlet's face (extract only, from the ash slots).</li>
 * </ul>
 * A take ({@link #burn}) burns the first fuel slot that holds fuel: its heat to the fire, its ash split by {@link AshPit}; a take
 * whose ash items the ash slots cannot hold is refused ({@link #blocked}: ASH_FULL).
 */
final class StillFuelInventory {
    /** Where fly ash goes: unit {@code unit}'s {@code kg} up its stack ({@link Releases#ash}). */
    @FunctionalInterface interface Fly {void rise(long unit,double kg);}

    /** A slot's owner: its slots as the unit holds them, and how new slots are written back. */
    private interface Holder {
        ItemSlots slots();
        void put(ItemSlots slots);
    }

    private final FluidWorldAuthority world;
    private Fly fly=(unit,kg)->{};

    StillFuelInventory(FluidWorldAuthority world) {
        this.world = world;
    }

    /** Where fly ash goes (by default nowhere: the books close without it). */
    void fly(Fly value){fly=java.util.Objects.requireNonNull(value);}

    /** Validate saved stacks with the live registry before the first process slice. */
    void restore() {
        for (var saved : world.topology.stills().values()) {
            if (saved.heater() == BatchStill.Heater.SOLID) contents(holder(saved.id()));
        }
        for (long id : world.topology.boilers().keySet()) contents(holder(id));
    }

    /** Unit {@code pot}'s every slot; null for a unit with none. */
    @Nullable IItemHandler slot(long pot) {
        return holder(pot) == null ? null : new PlayerPort(pot);
    }

    /** Unit {@code pot}'s feeder inlet: its fuel slots, insert only; null for a unit with none. */
    @Nullable IItemHandler inlet(long pot) {
        return holder(pot) == null ? null : new Port(pot, 0, ItemSlots.FUEL, FeederRules.Who.AUTOMATION);
    }

    /** Unit {@code pot}'s ash outlet: its ash slots, extract only; null for a unit with none. */
    @Nullable IItemHandler ashOutlet(long pot) {
        return holder(pot) == null ? null : new Port(pot, ItemSlots.FUEL, ItemSlots.ASH, FeederRules.Who.AUTOMATION);
    }

    /** Unit {@code id}'s slots: a solid still's, else a solid boiler's (WP4); null for neither. */
    private @Nullable Holder holder(long id) {
        var still = unit(id);
        if (still != null) return new Holder() {
            public ItemSlots slots() { return still.slots(); }
            public void put(ItemSlots slots) { world.topology.still(world.topology.still(id).withSlots(slots)); }
        };
        var r = world.topology.active().get(id);
        if (!BoilerCut.cut(r) || r.spec().boiler().heater() != com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec.Heater.SOLID || world.boilers == null) return null;
        return new Holder() {
            public ItemSlots slots() { var s = world.boilers.unit(id).slots(); return s == null ? ItemSlots.EMPTY : s; }
            public void put(ItemSlots slots) { world.topology.boiler(world.boilers.unit(id).withSlots(slots)); }
        };
    }

    private @Nullable StillUnit unit(long pot) {
        var u = world.topology.still(pot);
        if (u == null || u.heater() != BatchStill.Heater.SOLID) return null;
        if (u.slots() != null) return u;
        // A solid-fired pot without slots (one rebuilt from another heater keeps the none it had) starts empty.
        u = u.withSlots(ItemSlots.EMPTY);
        world.topology.still(u);
        return u;
    }

    private ItemStack decode(String snbt) {
        if (snbt.isEmpty()) return ItemStack.EMPTY;
        try {
            var ops = world.server.registryAccess().createSerializationContext(NbtOps.INSTANCE);
            return ItemStack.CODEC.parse(ops, TagParser.parseTag(snbt)).getOrThrow();
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException("Invalid item in a solid fire's slot", e);
        }
    }

    private ItemStack contents(@Nullable Holder h, int slot) {
        return h == null ? ItemStack.EMPTY : decode(h.slots().stack(slot));
    }

    /** Every slot decoded (a load's check of the saved stacks). */
    private void contents(@Nullable Holder h) {
        if (h == null) return;
        for (int i = 0; i < ItemSlots.FUEL + ItemSlots.ASH; i++) contents(h, i);
    }

    private String encode(ItemStack stack) {
        return stack.isEmpty() ? "" : stack.save(world.server.registryAccess()).toString();
    }

    /** The first fuel slot holding fuel, or -1. */
    private int burning(Holder h) {
        for (int i = 0; i < ItemSlots.FUEL; i++) if (EquipmentShellBlockEntity.fuelEnergy(contents(h, i)) > 0) return i;
        return -1;
    }

    /** The ash items the ash slots take still. */
    private int room(Holder h) {
        int room = 0;
        for (int i = 0; i < ItemSlots.ASH; i++) {
            var stack = contents(h, ItemSlots.FUEL + i);
            if (stack.isEmpty()) room += ash(1).getMaxStackSize();
            else if (stack.is(com.wormzjl.icheme.registry.ModItems.ASH.get())) room += Math.max(0, stack.getMaxStackSize() - stack.getCount());
        }
        return room;
    }

    private static ItemStack ash(int count) {
        return new ItemStack(com.wormzjl.icheme.registry.ModItems.ASH.get(), count);
    }

    /** The split of the next item's ash in unit {@code pot}'s pit, or null where no fuel slot holds fuel. */
    private AshPit.@Nullable Split next(Holder h) {
        int slot = burning(h);
        if (slot < 0) return null;
        var stack = contents(h, slot);
        return AshPit.split(EquipmentShellBlockEntity.fuelAsh(stack, EquipmentShellBlockEntity.fuelEnergy(stack)), h.slots().ashKg(), room(h));
    }

    /**
     * Whether unit {@code pot}'s next take is refused for its ash: a fuel slot holds fuel, and its ash items would overfill the
     * ash slots (ASH_FULL, not NO_FUEL). A read of the facts.
     */
    boolean blocked(long pot) {
        var h = holder(pot);
        if (h == null) return false;
        var split = next(h);
        return split != null && split.blocked();
    }

    /**
     * Takes one item from unit {@code pot}'s first fuel slot that holds fuel: its heat, J ({@code SolidFuelCatalog.energy}); 0
     * for empty fuel slots, no slots, or a take its ash would overfill the pit with ({@link #blocked}). Its ash: the fly ash
     * rises ({@link Fly}), the rest joins the pit's remainder, and each {@link AshPit#ITEM_KG} becomes an ash item.
     */
    double burn(long pot) {
        var h = holder(pot);
        if (h == null) return 0;
        int slot = burning(h);
        if (slot < 0) return 0;
        var stack = contents(h, slot);
        double energy = EquipmentShellBlockEntity.fuelEnergy(stack);
        var split = AshPit.split(EquipmentShellBlockEntity.fuelAsh(stack, energy), h.slots().ashKg(), room(h));
        if (split.blocked()) return 0;
        var next = stack.getCount() == 1 ? stack.getCraftingRemainingItem() : stack.copyWithCount(stack.getCount() - 1);
        var slots = h.slots().withFuel(slot, encode(next)).withAshKg(split.remainder());
        int left = split.items();
        for (int i = 0; i < ItemSlots.ASH && left > 0; i++) {
            var held = decode(slots.ash().get(i));
            if (!held.isEmpty() && !held.is(com.wormzjl.icheme.registry.ModItems.ASH.get())) continue;
            int count = held.getCount(), add = Math.min(left, ash(1).getMaxStackSize() - count);
            if (add <= 0) continue;
            slots = slots.withAsh(i, encode(ash(count + add)));
            left -= add;
        }
        h.put(slots);
        if (split.fly() > 0) fly.rise(pot, split.fly());
        return energy;
    }

    /**
     * Unit {@code pot}'s feeder readings (D8) at {@code heat} into its water or pot, W (NaN before its first cycle), of
     * {@code rating}, W, at the grate's {@code efficiency}, its burning item holding {@code burning} J still; null for a unit with
     * no slots. A read of the facts.
     */
    /** Unit {@code pot}'s ash pit's fill, 0 to 1 (its feeder's and its Overview's); null for a unit with no slots. */
    @Nullable Double pitFill(long pot) {
        var h = holder(pot);
        return h == null ? null : pit(h);
    }

    /** The ash items' and the remainder's mass over what the ash slots hold. */
    private double pit(Holder h) {
        int items = 0, capacity = 0;
        for (int i = 0; i < ItemSlots.ASH; i++) {
            var stack = contents(h, ItemSlots.FUEL + i);
            if (stack.is(com.wormzjl.icheme.registry.ModItems.ASH.get())) items += stack.getCount();
            capacity += ash(1).getMaxStackSize();
        }
        return (items * AshPit.ITEM_KG + Math.max(0, h.slots().ashKg())) / (capacity * AshPit.ITEM_KG);
    }

    @Nullable FeederView view(long pot, double heat, double rating, double efficiency, double burning) {
        var h = holder(pot);
        if (h == null) return null;
        double stock = Double.isFinite(burning) ? Math.max(0, burning) : 0;
        for (int i = 0; i < ItemSlots.FUEL; i++) {
            var stack = contents(h, i);
            stock += stack.getCount() * EquipmentShellBlockEntity.fuelEnergy(stack);
        }
        int slot = burning(h);
        String item = "";
        Double share = null;
        if (slot >= 0) {
            var stack = contents(h, slot);
            item = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            var record = com.wormzjl.icheme.science.material.MaterialRuntime.current().fuels().of(item, stack.getTags().map(tag -> tag.location().toString()).toList());
            if (record != null) share = record.ashFraction();
        }
        double pit = pit(h);
        Double firing = Double.isFinite(heat) && rating > 0 ? Math.max(0, heat) / rating : null;
        double draw = Double.isFinite(heat) && efficiency > 0 ? Math.max(0, heat) / efficiency : 0;
        return new FeederView(pot, firing, draw > 0 ? stock / draw : null, share, pit, item, slot);
    }

    /**
     * Moves unit {@code pot}'s ash items into {@code target} (the item handler in front of its ash outlet) as far as it takes
     * them; the rest stays. Whether any moved.
     */
    boolean push(long pot, IItemHandler target) {
        if (holder(pot) == null) return false;
        var port = new Port(pot, ItemSlots.FUEL, ItemSlots.ASH, FeederRules.Who.AUTOMATION);
        boolean moved = false;
        for (int i = 0; i < port.getSlots(); i++) {
            var held = port.getStackInSlot(i);
            if (held.isEmpty()) continue;
            var rest = net.neoforged.neoforge.items.ItemHandlerHelper.insertItemStacked(target, held.copy(), true);
            int taken = held.getCount() - rest.getCount();
            if (taken <= 0) continue;
            var out = port.extractItem(i, taken, false);
            var left = net.neoforged.neoforge.items.ItemHandlerHelper.insertItemStacked(target, out, false);
            // A target that took less than it offered keeps the rest in the slot.
            if (!left.isEmpty()) port.insertBack(i, left);
            moved |= out.getCount() > left.getCount();
        }
        return moved;
    }

    /** A retained capability always looks up the current unit, including after it was dismantled. */
    private class Port implements IItemHandler {
        private final long pot;
        private final int from, count;
        private final FeederRules.Who who;
        Port(long pot, int from, int count, FeederRules.Who who) {
            this.pot = pot;this.from = from;this.count = count;this.who = who;
        }

        @Override public int getSlots() { return count; }
        @Override public int getSlotLimit(int slot) { return net.minecraft.world.item.Item.ABSOLUTE_MAX_STACK_SIZE; }
        /** Fuel slots take fuel items only; ash slots take nothing ({@link FeederRules#mayInsert}). */
        @Override public boolean isItemValid(int slot, ItemStack stack) {
            return slot >= 0 && slot < count && FeederRules.mayInsert(from + slot, EquipmentShellBlockEntity.fuelEnergy(stack) > 0, who);
        }
        @Override public ItemStack getStackInSlot(int slot) {
            return slot >= 0 && slot < count ? contents(holder(pot), from + slot) : ItemStack.EMPTY;
        }
        @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            var h = holder(pot);
            if (h == null || !isItemValid(slot, stack)) return stack;
            var inventory = new net.neoforged.neoforge.items.ItemStackHandler(1);
            inventory.setStackInSlot(0, contents(h, from + slot));
            var rest = inventory.insertItem(0, stack, simulate);
            if (!simulate && rest.getCount() < stack.getCount()) commit(h, slot, inventory.getStackInSlot(0));
            return rest;
        }
        @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
            var h = holder(pot);
            if (slot < 0 || slot >= count || !FeederRules.mayExtract(from + slot, who) || amount <= 0 || h == null) return ItemStack.EMPTY;
            var inventory = new net.neoforged.neoforge.items.ItemStackHandler(1);
            inventory.setStackInSlot(0, contents(h, from + slot));
            var result = inventory.extractItem(0, amount, simulate);
            if (!simulate && !result.isEmpty()) commit(h, slot, inventory.getStackInSlot(0));
            return result;
        }
        /** Puts back what a push's target refused into the slot it came from (the slot held it a moment ago). */
        void insertBack(int slot, ItemStack stack) {
            var h = holder(pot);
            if (h == null) return;
            var held = contents(h, from + slot);
            commit(h, slot, held.isEmpty() ? stack : held.copyWithCount(held.getCount() + stack.getCount()));
        }
        private void commit(Holder h, int slot, ItemStack stack) {
            h.put(h.slots().withStack(from + slot, encode(stack)));
            world.stillFuelChanged(pot);
        }
    }

    /**
     * Every slot for the player's feeder screen ({@link FeederRules.Who#PLAYER}): the menu's slots write back a stack they
     * hold whole ({@link #setStackInSlot}), as the game's slot clicks do; inserts and takes follow {@link FeederRules}.
     */
    private final class PlayerPort extends Port implements net.neoforged.neoforge.items.IItemHandlerModifiable {
        private final long unit;
        PlayerPort(long pot) {
            super(pot, 0, ItemSlots.FUEL + ItemSlots.ASH, FeederRules.Who.PLAYER);
            unit = pot;
        }

        @Override public void setStackInSlot(int slot, ItemStack stack) {
            var h = holder(unit);
            if (h == null || slot < 0 || slot >= ItemSlots.FUEL + ItemSlots.ASH) return;
            h.put(h.slots().withStack(slot, encode(stack)));
            world.stillFuelChanged(unit);
        }
    }
}
