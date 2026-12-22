package com.wormzjl.icheme.world.inventory;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * A menu of a block's or a unit's own slots before the player's 36: the feeder's, the catalyst shop's and the reactor's
 * catalyst menu. It places the player's slots and moves a shift-clicked stack; what may go into an own slot is that slot's rule.
 */
abstract class OwnSlotsMenu extends AbstractContainerMenu {
    public static final int PLAYER_SLOTS = 36;

    private final int own, inputs;

    /** A menu of {@code own} slots before the player's, the first {@code inputs} of them those a shift-click fills. */
    OwnSlotsMenu(MenuType<?> type, int id, int own, int inputs) {
        super(type, id);
        this.own = own;
        this.inputs = inputs;
    }

    /** Where a menu slot's well stands, px. */
    interface Place {
        int at(int index);
    }

    /** Makes a player's slot: container, its index there, x, y. */
    interface Maker {
        Slot slot(Inventory inventory, int index, int x, int y);
    }

    /** The player's 27 and then the hotbar's 9, each item 1 px inside its well. */
    final void addPlayerSlots(Inventory inventory, Place x, Place y, Maker maker) {
        for (int i = 0; i < PLAYER_SLOTS; i++)
            addSlot(maker.slot(inventory, i < 27 ? 9 + i : i - 27, x.at(own + i) + 1, y.at(own + i) + 1));
    }

    /**
     * A shift-click: an own slot's items to the player's inventory (hotbar last, as a furnace's); a player's stack the first
     * own slot places into the inputs; anything else between the inventory and the hotbar.
     */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        var slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        var stack = slot.getItem();
        var before = stack.copy();
        int hotbar = own + 27, end = own + PLAYER_SLOTS;
        if (index < own) {
            if (!slot.mayPickup(player) || !moveItemStackTo(stack, own, end, true)) return ItemStack.EMPTY;
        } else if (slots.getFirst().mayPlace(stack)) {
            if (!moveItemStackTo(stack, 0, inputs, false)) return ItemStack.EMPTY;
        } else if (index < hotbar) {
            if (!moveItemStackTo(stack, hotbar, end, false)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack, own, hotbar, false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        if (stack.getCount() == before.getCount()) return ItemStack.EMPTY;
        slot.onTake(player, stack);
        return before;
    }
}
