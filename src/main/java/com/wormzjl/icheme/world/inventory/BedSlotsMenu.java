package com.wormzjl.icheme.world.inventory;

import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import net.neoforged.neoforge.items.wrapper.EmptyItemHandler;
import org.jetbrains.annotations.Nullable;

/**
 * A menu that fills and empties a vessel's bed as items: a reactor's catalyst ({@link ReactorCatalystMenu}) and an adsorber
 * set's adsorbent ({@link AdsorberChargeMenu}). It has the bed's input and output slot beside the player's 36
 * ({@link ReactorCatalystGeometry}). On the server the slots are the bed's own, through the engine: a move acts at once, as a
 * hopper's does, and writes the bed's facts before the menu answers. The bed takes what it has room for and what may enter now;
 * what it does not take stays in the input slot, and returns to the player when the menu closes. The output slot shows the
 * bed's items as one stack. Nothing here forces a process update.
 *
 * <p><b>How a click reaches the two slots</b> (vanilla's {@code doClick}, every {@code ClickType}). The output's stack is a
 * picture of the bed, so an item leaves it only through {@link OutputSlot#remove}, which takes it from the bed; nothing is
 * placed in it ({@code mayPlace} is false).
 * <ul>
 * <li>PICKUP, THROW, PICKUP_ALL: vanilla takes through {@code tryRemove} or {@code safeTake}, so through {@code remove}.</li>
 * <li>QUICK_MOVE: {@link #quickMoveStack}, through {@code remove}.</li>
 * <li>SWAP (a number key, F): vanilla would hand over the shown stack and clear the slot, which clears nothing here.
 * {@link #clicked} routes it: the bed's items move to the pressed slot where that is empty, through {@code remove};
 * otherwise nothing moves.</li>
 * <li>QUICK_CRAFT (a drag): places only, so never the output.</li>
 * <li>CLONE (a creative player's middle click): copies onto the cursor as from any slot; nothing leaves the bed.</li>
 * </ul>
 * The input is an ordinary one-slot container: every type is vanilla's, and what it holds is offered to the bed as it is set
 * and at every broadcast after, so items that waited for the vessel to stop go in by themselves.
 */
public abstract class BedSlotsMenu extends OwnSlotsMenu {
    /** The menu's slots: the bed's input and output, then the player's 36. */
    public static final int INPUT = 0, OUTPUT = 1, UNIT_SLOTS = 2;

    private final BlockPos origin;
    private final double reach;
    private final long unit;
    private final @Nullable ServerPlayer serverPlayer;
    private final SimpleContainer input = new SimpleContainer(1);
    private final Predicate<ItemStack> placed;
    private final Bed bed;

    /**
     * A menu of vessel {@code unit}, its structure at {@code origin}, valid within {@code reach}, over the slots {@code handler}
     * gives (null on the client: stand-ins the game's container sync fills; a null answer: the bed is gone). The input takes
     * what {@code placed} allows.
     */
    BedSlotsMenu(MenuType<?> type, int id, Inventory inventory, BlockPos origin, double reach, long unit, @Nullable Supplier<IItemHandler> handler, ContainerData data, Predicate<ItemStack> placed) {
        super(type, id, UNIT_SLOTS, 1);
        this.origin = origin.immutable();
        this.reach = reach;
        this.unit = unit;
        this.placed = placed;
        serverPlayer = inventory.player instanceof ServerPlayer p ? p : null;
        bed = new Bed(handler);
        // Each slot's item 1 px inside its well.
        addSlot(new InputSlot(ReactorCatalystGeometry.x(INPUT) + 1, ReactorCatalystGeometry.y(INPUT) + 1));
        addSlot(new OutputSlot(bed, ReactorCatalystGeometry.x(OUTPUT) + 1, ReactorCatalystGeometry.y(OUTPUT) + 1));
        addPlayerSlots(inventory, ReactorCatalystGeometry::x, ReactorCatalystGeometry::y, Slot::new);
        addDataSlots(data);
    }

    /** What the opening packet carries, read back by the client's constructor. */
    public static void write(RegistryFriendlyByteBuf buffer, BlockPos origin, double reach, long unit) {
        buffer.writeBlockPos(origin);
        buffer.writeDouble(reach);
        buffer.writeLong(unit);
    }

    /** Whether the vessel still has its bed: the menu closes without it. */
    abstract boolean stands(FluidWorldAuthority world);

    /** A number-key or F swap on the output takes the bed's items into the pressed slot, if that is empty; every other click is vanilla's. */
    @Override public void clicked(int slotId, int button, ClickType type, Player player) {
        if (slotId != OUTPUT || type != ClickType.SWAP) {
            super.clicked(slotId, button, type, player);
            return;
        }
        var inventory = player.getInventory();
        var slot = slots.get(OUTPUT);
        if (!Inventory.isHotbarSlot(button) && button != Inventory.SLOT_OFFHAND || !inventory.getItem(button).isEmpty() || !slot.mayPickup(player)) return;
        var taken = slot.remove(slot.getItem().getCount());
        if (taken.isEmpty()) return;
        inventory.setItem(button, taken);
        slot.onTake(player, taken);
    }

    /**
     * The bed's handler on the server, one that holds and takes nothing where the bed is gone (its vessel removed with the
     * menu open), so the input's items stay the player's; the client's stand-in otherwise.
     */
    private static final class Bed {
        private final @Nullable Supplier<IItemHandler> server;
        private final ItemStackHandler standIn = new ItemStackHandler(UNIT_SLOTS);

        Bed(@Nullable Supplier<IItemHandler> server) {
            this.server = server;
        }

        IItemHandler handler() {
            if (server == null) return standIn;
            var h = server.get();
            return h == null ? EmptyItemHandler.INSTANCE : h;
        }
    }

    /** The input: a player's items; each change offers them to the bed, and what it does not take stays. */
    private final class InputSlot extends Slot {
        InputSlot(int x, int y) {
            super(input, 0, x, y);
        }

        @Override public boolean mayPlace(ItemStack stack) {
            return placed.test(stack);
        }

        @Override public void setChanged() {
            super.setChanged();
            offer();
        }
    }

    /** The input slot's items to the bed (the server only); the rest stays. */
    private void offer() {
        if (bed.server == null) return;
        var stack = input.getItem(0);
        if (stack.isEmpty()) return;
        var left = bed.handler().insertItem(INPUT, stack, false);
        if (left.getCount() != stack.getCount()) input.setItem(0, left);
    }

    /** What waits in the input goes into the bed as soon as it can. */
    @Override public void broadcastChanges() {
        offer();
        super.broadcastChanges();
    }

    /** The output: the bed's items as one stack; taken only, from the bed. */
    private static final class OutputSlot extends SlotItemHandler {
        private final Bed bed;

        OutputSlot(Bed bed, int x, int y) {
            super(bed.handler(), OUTPUT, x, y);
            this.bed = bed;
        }

        @Override public IItemHandler getItemHandler() {
            return bed.handler();
        }

        @Override public ItemStack getItem() {
            return bed.handler().getStackInSlot(OUTPUT);
        }

        @Override public boolean mayPlace(ItemStack stack) {
            return false;
        }

        @Override public boolean mayPickup(Player player) {
            return !bed.handler().extractItem(OUTPUT, 1, true).isEmpty();
        }

        @Override public ItemStack remove(int amount) {
            return bed.handler().extractItem(OUTPUT, amount, false);
        }

        /** The client's stand-in takes what the container sync sends; the server's bed changes only by {@link #remove}. */
        @Override public void set(ItemStack stack) {
            if (bed.handler() instanceof ItemStackHandler standIn) standIn.setStackInSlot(OUTPUT, stack.copy());
        }

        @Override public void initialize(ItemStack stack) {
            set(stack);
        }
    }

    public BlockPos origin() {
        return origin;
    }

    public long unit() {
        return unit;
    }

    @Override public boolean stillValid(Player player) {
        var level = player.level();
        if (!level.hasChunkAt(origin) || player.distanceToSqr(origin.getCenter()) > reach * reach) return false;
        if (!(player instanceof ServerPlayer server)) return true;
        return FluidWorldAuthority.find(server.server).map(this::stands).orElse(false);
    }

    /**
     * A shift-click on the output: the bed gives up what the player's inventory has room for (its shown stack is a picture, so
     * the items leave through {@link OutputSlot#remove}); every other slot as {@link OwnSlotsMenu} moves it.
     */
    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (index != OUTPUT) return super.quickMoveStack(player, index);
        var slot = slots.get(OUTPUT);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        var offered = slot.getItem().copy();
        var probe = offered.copy();
        if (!moveItemStackTo(probe, UNIT_SLOTS, UNIT_SLOTS + PLAYER_SLOTS, true)) return ItemStack.EMPTY;
        int moved = offered.getCount() - probe.getCount();
        // The probe placed the items in the inventory; the bed now gives up the same count.
        var given = slot.remove(moved);
        if (given.getCount() != moved) throw new IllegalStateException("The bed gave " + given.getCount() + " of " + moved);
        return ItemStack.EMPTY;
    }

    /** What the input slot still holds goes back to the player. */
    @Override public void removed(Player player) {
        super.removed(player);
        if (serverPlayer != null) clearContainer(player, input);
    }
}
