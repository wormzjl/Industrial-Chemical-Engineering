package com.wormzjl.icheme.world.inventory;

import com.wormzjl.icheme.registry.ModMenus;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.world.item.CatalystItem;
import java.util.function.IntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import org.jetbrains.annotations.Nullable;

/**
 * A trickle-bed reactor's catalyst (batch 2026-12-11-catalyst-trickle-bed, W3.2; work plan 9.2), in the form of
 * {@link FeederMenu}: the selected zone's input and output slot beside the player's 36. On the server the slots are the
 * zone's own, through the engine ({@code FluidWorldAuthority#reactorCatalyst}): a move acts at once, as a hopper's does,
 * and writes the zone's facts before the menu answers. A player puts whole catalyst items in the input slot; the zone takes
 * what it has room for and what may enter now, and what it does not take stays in the slot for the player (and returns to
 * the player when the menu closes). The output slot shows the zone's items as one stack. A menu button selects the zone.
 * The data slots carry the selected zone, the zone count, the zone's items and why a move is refused now (0 none, else
 * the {@code ReactorCatalyst.Refusal}'s ordinal + 1: running, hot, pressure), for the page that opens it (W4.6). Nothing here
 * forces a process update.
 *
 * <p><b>How a click reaches the two slots</b> (final review FR-01; vanilla's {@code doClick}, every {@code ClickType}). The
 * output's stack is a picture of the zone, so an item leaves it only through {@link OutputSlot#remove}, which takes it from
 * the zone; nothing is placed in it ({@code mayPlace} is false).
 * <ul>
 * <li>PICKUP, THROW, PICKUP_ALL: vanilla takes through {@code tryRemove} or {@code safeTake}, so through {@code remove}.</li>
 * <li>QUICK_MOVE: {@link #quickMoveStack}, through {@code remove}.</li>
 * <li>SWAP (a number key, F): vanilla would hand over the shown stack and clear the slot, which clears nothing here.
 * {@link #clicked} routes it: the zone's items move to the pressed slot where that is empty, through {@code remove};
 * otherwise nothing moves.</li>
 * <li>QUICK_CRAFT (a drag): places only, so never the output.</li>
 * <li>CLONE (a creative player's middle click): copies onto the cursor as from any slot; nothing leaves the zone.</li>
 * </ul>
 * The input is an ordinary one-slot container: every type is vanilla's, and what is set in it is offered to the zone.
 */
public final class ReactorCatalystMenu extends AbstractContainerMenu {
    /** The menu's slots: the zone's input and output, then the player's 36. */
    public static final int INPUT = 0, OUTPUT = 1, UNIT_SLOTS = 2, PLAYER_SLOTS = 36;
    /**
     * The data slots: the selected zone, the zone count, the selected zone's items, the refusal (0 none, else 1 running, 2
     * hot, 3 pressure), and the selected zone's capacity in items at the design it holds (0 for an empty zone).
     */
    public static final int DATA_ZONE = 0, DATA_ZONES = 1, DATA_ITEMS = 2, DATA_REFUSAL = 3, DATA_CAPACITY = 4, DATA = 5;
    /** The refusals in the data slot's order (after 0, none): the names {@code FluidWorldAuthority#reactorCatalystRefusal} gives. */
    public static final String[] REFUSALS = {"running", "hot", "pressure"};

    private final BlockPos origin;
    private final double reach;
    private final long unit;
    private final @Nullable ServerPlayer serverPlayer;
    private final SimpleContainer input = new SimpleContainer(1);
    private final ContainerData data;
    private final @Nullable IntFunction<IItemHandler> zones;
    private final Selected selected;

    /** The client's menu: stand-ins the game's container sync fills. */
    public ReactorCatalystMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        this(id, inventory, buffer.readBlockPos(), buffer.readDouble(), buffer.readLong(), null, new SimpleContainerData(DATA));
    }

    /** The server's menu of reactor {@code unit}, its structure at {@code origin}, valid within {@code reach}, over the zones {@code zones} gives. */
    public ReactorCatalystMenu(int id, Inventory inventory, BlockPos origin, double reach, long unit, @Nullable IntFunction<IItemHandler> zones, ContainerData data) {
        super(ModMenus.REACTOR_CATALYST.get(), id);
        this.origin = origin.immutable();
        this.reach = reach;
        this.unit = unit;
        this.zones = zones;
        this.data = data;
        serverPlayer = inventory.player instanceof ServerPlayer p ? p : null;
        selected = new Selected();
        // Each slot's item 1 px inside its well ({@link ReactorCatalystGeometry}).
        addSlot(new InputSlot(ReactorCatalystGeometry.x(INPUT) + 1, ReactorCatalystGeometry.y(INPUT) + 1));
        addSlot(new OutputSlot(selected, ReactorCatalystGeometry.x(OUTPUT) + 1, ReactorCatalystGeometry.y(OUTPUT) + 1));
        for (int i = 0; i < 27; i++) addSlot(new Slot(inventory, 9 + i, ReactorCatalystGeometry.x(UNIT_SLOTS + i) + 1, ReactorCatalystGeometry.y(UNIT_SLOTS + i) + 1));
        for (int i = 0; i < 9; i++) addSlot(new Slot(inventory, i, ReactorCatalystGeometry.x(UNIT_SLOTS + 27 + i) + 1, ReactorCatalystGeometry.y(UNIT_SLOTS + 27 + i) + 1));
        addDataSlots(data);
    }

    /**
     * The server's menu of reactor {@code unit} in {@code world}, its data read from the engine at each broadcast (the zone's
     * items, the refusal), its slots the selected zone's.
     */
    public static ReactorCatalystMenu of(int id, Inventory inventory, BlockPos origin, double reach, long unit, FluidWorldAuthority world) {
        int[] zone = {0};
        var data = new ContainerData() {
            @Override public int get(int index) {
                return switch (index) {
                    case DATA_ZONE -> zone[0];
                    case DATA_ZONES -> world.reactorZones(unit);
                    case DATA_ITEMS -> world.reactorCatalystItems(unit, zone[0]);
                    case DATA_CAPACITY -> world.reactorCatalystCapacity(unit, zone[0]);
                    case DATA_REFUSAL -> {
                        String r = world.reactorCatalystRefusal(unit);
                        int code = 0;
                        for (int i = 0; i < REFUSALS.length; i++) if (REFUSALS[i].equals(r)) code = i + 1;
                        yield code;
                    }
                    default -> 0;
                };
            }

            @Override public void set(int index, int value) {
                if (index == DATA_ZONE && value >= 0 && value < world.reactorZones(unit)) zone[0] = value;
            }

            @Override public int getCount() {
                return DATA;
            }
        };
        return new ReactorCatalystMenu(id, inventory, origin, reach, unit, z -> world.reactorCatalyst(unit, z), data);
    }

    /** What the opening packet carries, read back by the client's constructor. */
    public static void write(RegistryFriendlyByteBuf buffer, BlockPos origin, double reach, long unit) {
        buffer.writeBlockPos(origin);
        buffer.writeDouble(reach);
        buffer.writeLong(unit);
    }

    /** A number-key or F swap on the output takes the zone's items into the pressed slot, if that is empty; every other click is vanilla's. */
    @Override public void clicked(int slotId, int button, net.minecraft.world.inventory.ClickType type, Player player) {
        if (slotId != OUTPUT || type != net.minecraft.world.inventory.ClickType.SWAP) {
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
     * The selected zone's handler on the server, one that holds and takes nothing where the zone is gone (its reactor
     * removed with the menu open), so the input's items stay the player's; the client's stand-in otherwise.
     */
    private final class Selected {
        private final ItemStackHandler standIn = new ItemStackHandler(UNIT_SLOTS);

        IItemHandler handler() {
            if (zones == null) return standIn;
            var h = zones.apply(data.get(DATA_ZONE));
            return h == null ? net.neoforged.neoforge.items.wrapper.EmptyItemHandler.INSTANCE : h;
        }
    }

    /** The input: a player's catalyst items; each change offers them to the zone, and what it does not take stays. */
    private final class InputSlot extends Slot {
        InputSlot(int x, int y) {
            super(input, 0, x, y);
        }

        @Override public boolean mayPlace(ItemStack stack) {
            return CatalystItem.whole(stack);
        }

        @Override public void setChanged() {
            super.setChanged();
            offer();
        }
    }

    /** The input slot's items to the selected zone (the server only); the rest stays. */
    private void offer() {
        if (zones == null) return;
        var stack = input.getItem(0);
        if (stack.isEmpty()) return;
        var left = selected.handler().insertItem(INPUT, stack, false);
        if (left.getCount() != stack.getCount()) input.setItem(0, left);
    }

    /** The output: the zone's items as one stack; taken only, from the zone. */
    private static final class OutputSlot extends SlotItemHandler {
        private final Selected selected;

        OutputSlot(Selected selected, int x, int y) {
            super(selected.handler(), OUTPUT, x, y);
            this.selected = selected;
        }

        @Override public IItemHandler getItemHandler() {
            return selected.handler();
        }

        @Override public ItemStack getItem() {
            return selected.handler().getStackInSlot(OUTPUT);
        }

        @Override public boolean mayPlace(ItemStack stack) {
            return false;
        }

        @Override public boolean mayPickup(Player player) {
            return !selected.handler().extractItem(OUTPUT, 1, true).isEmpty();
        }

        @Override public ItemStack remove(int amount) {
            return selected.handler().extractItem(OUTPUT, amount, false);
        }

        /** The client's stand-in takes what the container sync sends; the server's zone changes only by {@link #remove}. */
        @Override public void set(ItemStack stack) {
            if (selected.handler() instanceof ItemStackHandler standIn) standIn.setStackInSlot(OUTPUT, stack.copy());
        }

        @Override public void initialize(ItemStack stack) {
            set(stack);
        }
    }

    /** A button selects zone {@code id} (from 0). */
    @Override public boolean clickMenuButton(Player player, int id) {
        if (id < 0 || id >= data.get(DATA_ZONES)) return false;
        data.set(DATA_ZONE, id);
        return true;
    }

    public BlockPos origin() {
        return origin;
    }

    public long unit() {
        return unit;
    }

    /** The selected zone, the zone count, its items, and why a move is refused now (null for none): the page's reads. */
    public int zone() {
        return data.get(DATA_ZONE);
    }

    public int zones() {
        return data.get(DATA_ZONES);
    }

    public int items() {
        return data.get(DATA_ITEMS);
    }

    /** The selected zone's capacity in items at the design it holds; 0 for an empty zone (its capacity follows the first design loaded). */
    public int capacity() {
        return data.get(DATA_CAPACITY);
    }

    public @Nullable String refusal() {
        int code = data.get(DATA_REFUSAL);
        return code <= 0 || code > REFUSALS.length ? null : REFUSALS[code - 1];
    }

    @Override public boolean stillValid(Player player) {
        var level = player.level();
        if (!level.hasChunkAt(origin) || player.distanceToSqr(origin.getCenter()) > reach * reach) return false;
        if (!(player instanceof ServerPlayer server)) return true;
        return FluidWorldAuthority.find(server.server).map(world -> world.reactorZones(unit) > 0).orElse(false);
    }

    /** A shift-click: the zone's items to the player's inventory; a player's catalyst into the input; else between inventory and hotbar. */
    @Override public ItemStack quickMoveStack(Player player, int index) {
        var slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        int inventory = UNIT_SLOTS, hotbar = UNIT_SLOTS + 27, end = UNIT_SLOTS + PLAYER_SLOTS;
        if (index == OUTPUT) {
            var offered = slot.getItem().copy();
            if (offered.isEmpty() || !slot.mayPickup(player)) return ItemStack.EMPTY;
            var probe = offered.copy();
            if (!moveItemStackTo(probe, inventory, end, true)) return ItemStack.EMPTY;
            int moved = offered.getCount() - probe.getCount();
            // The probe placed the items in the inventory; the zone now gives up the same count.
            var given = slot.remove(moved);
            if (given.getCount() != moved) throw new IllegalStateException("The reactor zone gave " + given.getCount() + " of " + moved);
            return ItemStack.EMPTY;
        }
        var stack = slot.getItem();
        var before = stack.copy();
        if (index == INPUT) {
            if (!moveItemStackTo(stack, inventory, end, true)) return ItemStack.EMPTY;
        } else if (CatalystItem.whole(stack)) {
            if (!moveItemStackTo(stack, INPUT, INPUT + 1, false)) return ItemStack.EMPTY;
        } else if (index < hotbar) {
            if (!moveItemStackTo(stack, hotbar, end, false)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack, inventory, hotbar, false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        if (stack.getCount() == before.getCount()) return ItemStack.EMPTY;
        slot.onTake(player, stack);
        return before;
    }

    /** What the input slot still holds goes back to the player. */
    @Override public void removed(Player player) {
        super.removed(player);
        if (serverPlayer != null) clearContainer(player, input);
    }
}
