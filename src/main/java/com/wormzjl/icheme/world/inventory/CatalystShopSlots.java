package com.wormzjl.icheme.world.inventory;

import com.wormzjl.icheme.world.item.CatalystItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * The catalyst shop's two slots (batch 2026-12-12-catalyst-item-shop, C1.3, C1.4): {@link #INPUT} takes from a player only a
 * catalyst that carries its design and state; {@link #OUTPUT} takes nothing from a player. The shop fills them through
 * {@link #setStackInSlot}, past {@link #isItemValid}. Every change, a click's change in place of a stack included
 * ({@link #changed}), calls {@code onChange}: the block entity's {@code setChanged}, nothing on the client.
 */
public final class CatalystShopSlots extends ItemStackHandler {
    public static final int INPUT = 0, OUTPUT = 1, COUNT = 2;
    private final Runnable onChange;

    public CatalystShopSlots(Runnable onChange) {
        super(COUNT);
        this.onChange = onChange;
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        return slot == INPUT && CatalystItem.whole(stack);
    }

    /** A slot's stack changed in place (a click grew or shrank it). */
    public void changed(int slot) {
        onContentsChanged(slot);
    }

    @Override
    protected void onContentsChanged(int slot) {
        onChange.run();
    }
}
