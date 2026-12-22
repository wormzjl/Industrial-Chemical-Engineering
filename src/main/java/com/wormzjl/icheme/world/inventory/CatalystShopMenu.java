package com.wormzjl.icheme.world.inventory;

import com.wormzjl.icheme.network.CatalystShopNetwork.Answer;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModMenus;
import com.wormzjl.icheme.world.level.block.entity.CatalystShopBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.CatalystShopTags;
import java.util.List;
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
        designs = com.wormzjl.icheme.network.CatalystShopNetwork.readEntries(buffer);
    }

    /** Writes the menu's opening data: the shop's position and its designs. */
    public static void open(net.minecraft.network.FriendlyByteBuf buffer, BlockPos position, List<CatalystShopTags.Entry> designs) {
        buffer.writeBlockPos(position);
        com.wormzjl.icheme.network.CatalystShopNetwork.writeEntries(buffer, designs);
    }

    /** Client: the shop's designs, from the opening data and each {@code Designs} since, with a count of the lists received. */
    private List<CatalystShopTags.Entry> designs = List.of();
    private int designsReceived;

    public List<CatalystShopTags.Entry> designs() {
        return designs;
    }

    /** How many lists reached the menu since it opened: a screen sees a new list by it. */
    public int designsReceived() {
        return designsReceived;
    }

    public void designs(List<CatalystShopTags.Entry> value) {
        designs = List.copyOf(value);
        designsReceived++;
    }

    /** The menu of the shop at {@code position} over its {@code slots}. */
    public CatalystShopMenu(int id, Inventory inventory, ContainerLevelAccess access, BlockPos position, CatalystShopSlots slots) {
        super(ModMenus.CATALYST_SHOP.get(), id);
        this.access = access;
        this.position = position.immutable();
        addSlot(new ShopSlot(this, slots, CatalystShopSlots.INPUT));
        addSlot(new ShopSlot(this, slots, CatalystShopSlots.OUTPUT));
        for (int i = 0; i < 27; i++)
            addSlot(new PageSlot(this, inventory, 9 + i, CatalystShopGeometry.x(SHOP_SLOTS + i) + 1, CatalystShopGeometry.y(SHOP_SLOTS + i) + 1));
        for (int i = 0; i < 9; i++)
            addSlot(new PageSlot(this, inventory, i, CatalystShopGeometry.x(SHOP_SLOTS + 27 + i) + 1, CatalystShopGeometry.y(SHOP_SLOTS + 27 + i) + 1));
    }

    /**
     * Client: whether the screen's page shows the slots (Make and Regenerate, C2.4). A slot the page does not show is not
     * active, so it is neither drawn nor clicked; the server's slots are always active.
     */
    private boolean slotsShown = true;

    public void showSlots(boolean shown) {
        slotsShown = shown;
    }

    /** A player's slot shown only on the pages with slots. */
    private static final class PageSlot extends Slot {
        private final CatalystShopMenu menu;

        PageSlot(CatalystShopMenu menu, net.minecraft.world.Container container, int index, int x, int y) {
            super(container, index, x, y);
            this.menu = menu;
        }

        @Override
        public boolean isActive() {
            return menu.slotsShown;
        }
    }

    /**
     * A shop slot: places by the slots' own rule (a whole catalyst into the input, nothing into the output); a click's change in
     * place of the stack marks the shop changed, so the save keeps it.
     */
    private static final class ShopSlot extends SlotItemHandler {
        private final CatalystShopMenu menu;
        private final CatalystShopSlots slots;

        ShopSlot(CatalystShopMenu menu, CatalystShopSlots slots, int index) {
            super(slots, index, CatalystShopGeometry.x(index) + 1, CatalystShopGeometry.y(index) + 1);
            this.menu = menu;
            this.slots = slots;
        }

        @Override
        public boolean isActive() {
            return menu.slotsShown;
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
