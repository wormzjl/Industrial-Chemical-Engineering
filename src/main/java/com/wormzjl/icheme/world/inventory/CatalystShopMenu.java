package com.wormzjl.icheme.world.inventory;

import com.wormzjl.icheme.network.CatalystShopNetwork.Answer;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModMenus;
import com.wormzjl.icheme.world.level.block.entity.CatalystShopBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.SlotItemHandler;
import org.jetbrains.annotations.Nullable;

/**
 * The catalyst shop's menu (batch 2026-12-12-catalyst-item-shop, C1.4): the shop's input slot (a catalyst that carries its
 * design and state) and output slot (taken only), then the player's 36, at {@link CatalystShopGeometry}'s places. On the server
 * the slots are the block entity's own handler; the game's container sync shows the client the items. Nothing here touches a
 * process: the shop's actions are {@code CatalystShopNetwork}'s, gated on this menu.
 */
public final class CatalystShopMenu extends AbstractContainerMenu {
    public static final int SHOP_SLOTS = CatalystShopBlockEntity.SLOTS, PLAYER_SLOTS = 36;

    private final ContainerLevelAccess access;
    private final BlockPos position;

    /** The client's menu: a stand-in for the shop's slots, which the game's container sync fills. */
    public CatalystShopMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        this(id, inventory, ContainerLevelAccess.NULL, buffer.readBlockPos(), new CatalystShopSlots(() -> {
        }));
    }

    /** The menu of the shop at {@code position} over its {@code slots}. */
    public CatalystShopMenu(int id, Inventory inventory, ContainerLevelAccess access, BlockPos position, CatalystShopSlots slots) {
        super(ModMenus.CATALYST_SHOP.get(), id);
        this.access = access;
        this.position = position.immutable();
        addSlot(new ShopSlot(slots, CatalystShopSlots.INPUT));
        addSlot(new ShopSlot(slots, CatalystShopSlots.OUTPUT));
        for (int i = 0; i < 27; i++)
            addSlot(new Slot(inventory, 9 + i, CatalystShopGeometry.x(SHOP_SLOTS + i) + 1, CatalystShopGeometry.y(SHOP_SLOTS + i) + 1));
        for (int i = 0; i < 9; i++)
            addSlot(new Slot(inventory, i, CatalystShopGeometry.x(SHOP_SLOTS + 27 + i) + 1, CatalystShopGeometry.y(SHOP_SLOTS + 27 + i) + 1));
    }

    /**
     * A shop slot: places by the slots' own rule (a whole catalyst into the input, nothing into the output); a click's change in
     * place of the stack marks the shop changed, so the save keeps it.
     */
    private static final class ShopSlot extends SlotItemHandler {
        private final CatalystShopSlots slots;

        ShopSlot(CatalystShopSlots slots, int index) {
            super(slots, index, CatalystShopGeometry.x(index) + 1, CatalystShopGeometry.y(index) + 1);
            this.slots = slots;
        }

        @Override
        public void setChanged() {
            super.setChanged();
            slots.changed(getSlotIndex());
        }
    }

    private @Nullable Answer answer;

    /** Client: the last answer the server sent this screen, or null before the first; C2's screen clears its waiting flag on it. */
    public @Nullable Answer answer() {
        return answer;
    }

    public void answered(Answer value) {
        answer = value;
    }

    public BlockPos position() {
        return position;
    }

    /** The shop this menu is open on, on the server; null on the client or when the block is gone. */
    public @Nullable CatalystShopBlockEntity shop(Player player) {
        return player.level().getBlockEntity(position) instanceof CatalystShopBlockEntity shop ? shop : null;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, ModBlocks.CATALYST_SHOP.get());
    }

    /**
     * A shift-click, in {@link FeederMenu}'s three branches: a shop slot's items to the player's inventory (hotbar last); a
     * player's whole catalyst into the input slot; anything else between the inventory and the hotbar.
     */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        var slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        var stack = slot.getItem();
        var before = stack.copy();
        int inventory = SHOP_SLOTS, hotbar = SHOP_SLOTS + 27, end = SHOP_SLOTS + PLAYER_SLOTS;
        if (index < SHOP_SLOTS) {
            if (!slot.mayPickup(player) || !moveItemStackTo(stack, inventory, end, true)) return ItemStack.EMPTY;
        } else if (slots.get(CatalystShopBlockEntity.INPUT).mayPlace(stack)) {
            if (!moveItemStackTo(stack, CatalystShopBlockEntity.INPUT, CatalystShopBlockEntity.INPUT + 1, false)) return ItemStack.EMPTY;
        } else if (index < hotbar) {
            if (!moveItemStackTo(stack, hotbar, end, false)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack, inventory, hotbar, false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        if (stack.getCount() == before.getCount()) return ItemStack.EMPTY;
        slot.onTake(player, stack);
        return before;
    }
}
