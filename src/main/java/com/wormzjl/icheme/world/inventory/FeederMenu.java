package com.wormzjl.icheme.world.inventory;

import com.wormzjl.icheme.client.gui.common.FeederLayout;
import com.wormzjl.icheme.registry.ModMenus;
import com.wormzjl.icheme.runtime.fluid.FeederRules;
import com.wormzjl.icheme.runtime.fluid.FeederView;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.ItemSlots;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import org.jetbrains.annotations.Nullable;

/**
 * A solid fire's feeder (batch 2026-12-09-boiler-revision D8): its three fuel slots and two ash slots beside the player's
 * inventory, at {@link FeederLayout}'s places. On the server the slots are the unit's own, through the engine
 * ({@code FluidWorldAuthority#stillFuel}): a move acts at once, as a hopper's does, and wakes the unit; the game's container
 * sync shows the client the items. {@link FeederRules} says what goes where: fuel items into the fuel slots, ash out only.
 * The readings are a session of the feeder pages' presentation ({@code FeederNetwork}): opening replays the last published
 * view, the engine's cadence brings the next. Nothing here forces a process update.
 */
public final class FeederMenu extends AbstractContainerMenu {
    /** The menu's slots: the unit's ({@link ItemSlots#FUEL} fuel, then {@link ItemSlots#ASH} ash), then the player's 36. */
    public static final int UNIT_SLOTS = ItemSlots.FUEL + ItemSlots.ASH, PLAYER_SLOTS = 36;

    private final BlockPos origin;
    private final double reach;
    private final long unit;
    private final @Nullable ServerPlayer serverPlayer;
    private @Nullable FeederView view;

    /** The client's menu: a stand-in for the unit's slots, which the game's container sync fills. */
    public FeederMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        this(id, inventory, buffer.readBlockPos(), buffer.readDouble(), buffer.readLong(), new ItemStackHandler(UNIT_SLOTS));
    }

    /** The menu of unit {@code unit}, its structure at {@code origin}, valid within {@code reach}, over {@code slots}. */
    public FeederMenu(int id, Inventory inventory, BlockPos origin, double reach, long unit, IItemHandler slots) {
        super(ModMenus.FEEDER.get(), id);
        this.origin = origin.immutable();
        this.reach = reach;
        this.unit = unit;
        serverPlayer = inventory.player instanceof ServerPlayer p ? p : null;
        for (int i = 0; i < UNIT_SLOTS; i++) {
            var r = i < ItemSlots.FUEL ? FeederLayout.fuel(i) : FeederLayout.ash(i - ItemSlots.FUEL);
            addSlot(new UnitSlot(slots, i, r.x() + 1, r.y() + 1));
        }
        for (int i = 0; i < 27; i++) {
            var r = FeederLayout.inventory(i);
            addSlot(new Slot(inventory, 9 + i, r.x() + 1, r.y() + 1));
        }
        for (int i = 0; i < 9; i++) {
            var r = FeederLayout.hotbar(i);
            addSlot(new Slot(inventory, i, r.x() + 1, r.y() + 1));
        }
    }

    /** What the opening packet carries, read back by the client's constructor. */
    public static void write(RegistryFriendlyByteBuf buffer, BlockPos origin, double reach, long unit) {
        buffer.writeBlockPos(origin);
        buffer.writeDouble(reach);
        buffer.writeLong(unit);
    }

    /**
     * Whether an item is a fuel, as the client can tell: it burns in a furnace. The server's slots decide by the fuel's heat
     * ({@code EquipmentShellBlockEntity.fuelEnergy}): its record's, else its burn time's.
     */
    static boolean burns(ItemStack stack) {
        return !stack.isEmpty() && stack.getBurnTime(RecipeType.SMELTING) > 0;
    }

    /**
     * A unit slot: a player puts in and takes out by {@link FeederRules}; the server's handler checks again. The game's clicks
     * change the stack {@link #getItem} returns and then call {@link #setChanged}; the unit's handler hands out a copy of its
     * stack, so the slot keeps the stack it handed out until the unit's own changes, and writes it back on {@link #setChanged}.
     */
    static final class UnitSlot extends SlotItemHandler {
        private ItemStack shown = ItemStack.EMPTY, seen = ItemStack.EMPTY;

        UnitSlot(IItemHandler handler, int index, int x, int y) {
            super(handler, index, x, y);
        }

        /** A fuel item into a fuel slot: on the server as the unit's slots count fuel, on the client as a furnace does. */
        @Override
        public boolean mayPlace(ItemStack stack) {
            if (stack.isEmpty()) return false;
            boolean fuel = getItemHandler() instanceof ItemStackHandler ? burns(stack) : getItemHandler().isItemValid(getSlotIndex(), stack);
            return FeederRules.mayInsert(getSlotIndex(), fuel, FeederRules.Who.PLAYER);
        }

        @Override
        public boolean mayPickup(Player player) {
            return FeederRules.mayExtract(getSlotIndex(), FeederRules.Who.PLAYER);
        }

        @Override
        public ItemStack getItem() {
            var now = getItemHandler().getStackInSlot(getSlotIndex());
            if (!ItemStack.matches(now, seen)) {
                seen = now.copy();
                shown = now.copy();
            }
            return shown;
        }

        @Override
        public void set(ItemStack stack) {
            write(stack);
        }

        @Override
        public void initialize(ItemStack stack) {
            write(stack);
        }

        /** Writes back what a click did to the stack {@link #getItem} handed out. */
        @Override
        public void setChanged() {
            if (!ItemStack.matches(shown, seen)) write(shown);
        }

        @Override
        public ItemStack remove(int amount) {
            var out = getItemHandler().extractItem(getSlotIndex(), amount, false);
            getItem();
            return out;
        }

        private void write(ItemStack stack) {
            ((net.neoforged.neoforge.items.IItemHandlerModifiable) getItemHandler()).setStackInSlot(getSlotIndex(), stack.copy());
            shown = stack;
            seen = stack.copy();
        }
    }

    public BlockPos origin() {
        return origin;
    }

    public long unit() {
        return unit;
    }

    public @Nullable ServerPlayer serverPlayer() {
        return serverPlayer;
    }

    /** Client: the last readings delivered, or null before the first publication. */
    public @Nullable FeederView view() {
        return view;
    }

    public void accept(FeederView value) {
        view = value;
    }

    @Override
    public boolean stillValid(Player player) {
        var level = player.level();
        if (!level.hasChunkAt(origin) || player.distanceToSqr(origin.getCenter()) > reach * reach) return false;
        if (!(player instanceof ServerPlayer server)) return true;
        // The fire still stands with its slots: a broken structure ends its feeder.
        return FluidWorldAuthority.find(server.server).map(world -> world.stillFuel(unit) != null).orElse(false);
    }

    /**
     * A shift-click: a unit slot's items to the player's inventory (hotbar last, as a furnace's); a player's fuel item into
     * the fuel slots; anything else between the inventory and the hotbar.
     */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        var slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        var stack = slot.getItem();
        var before = stack.copy();
        int inventory = UNIT_SLOTS, hotbar = UNIT_SLOTS + 27, end = UNIT_SLOTS + PLAYER_SLOTS;
        if (index < UNIT_SLOTS) {
            if (!slot.mayPickup(player) || !moveItemStackTo(stack, inventory, end, true)) return ItemStack.EMPTY;
        } else if (slots.get(0).mayPlace(stack)) {
            if (!moveItemStackTo(stack, 0, ItemSlots.FUEL, false)) return ItemStack.EMPTY;
        } else if (index < hotbar) {
            if (!moveItemStackTo(stack, hotbar, end, false)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack, inventory, hotbar, false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        if (stack.getCount() == before.getCount()) return ItemStack.EMPTY;
        slot.onTake(player, stack);
        return before;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (serverPlayer != null) com.wormzjl.icheme.network.FeederNetwork.closed(this);
    }
}
