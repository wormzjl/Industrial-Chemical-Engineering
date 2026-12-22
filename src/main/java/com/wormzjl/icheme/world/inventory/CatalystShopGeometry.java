package com.wormzjl.icheme.world.inventory;

/**
 * Where the catalyst shop's slots stand on its screen (batch 2026-12-12-catalyst-item-shop, C1.4, moved by C2.4), in screen
 * px from its top left: the menu places its slots here on both sides, and the screen draws their wells from it on its Make
 * and Regenerate pages. A container slot keeps the place its menu gave it, so the slots stand in one block at the left under
 * the tabs, which fits the smallest screen ({@code CatalystShopColumn.LEAST_WIDTH} by {@code LEAST_HEIGHT}): the Input and
 * Output groups, then the player's inventory and hotbar. No Minecraft class.
 */
public final class CatalystShopGeometry {
    private CatalystShopGeometry() {
    }

    public static final int SLOT = FeederGeometry.SLOT;
    /** The groups' top, under the tabs. */
    public static final int TOP = 52;
    /** The Input group's frame (x, width, height, its top {@link #TOP}) and the Output group's beside it. */
    public static final int INPUT_X = 10, OUTPUT_X = 64, GROUP_WIDTH = 48, GROUP_HEIGHT = FeederGeometry.GROUP_HEIGHT;
    /** The inventory's label line under the groups; its grid starts {@link FeederGeometry#LABEL} px under it. */
    public static final int INVENTORY = TOP + GROUP_HEIGHT + 3;
    /** The inventory's right edge. */
    public static final int INVENTORY_RIGHT = 10 + 9 * SLOT;
    /** The hotbar's bottom edge: the block's lowest px. */
    public static final int BOTTOM = INVENTORY + FeederGeometry.LABEL + 4 * SLOT + FeederGeometry.HOTBAR_GAP;
    /** The shop's own slots before the player's. */
    public static final int SHOP = 2;

    /** The well of the menu's slot {@code index}: x. Slots: input, output, the inventory's 27, the hotbar's 9. */
    public static int x(int index) {
        if (index == 0) return INPUT_X + FeederGeometry.IN_X;
        if (index == 1) return OUTPUT_X + FeederGeometry.IN_X;
        int i = index - SHOP;
        return 10 + (i < 27 ? i % 9 : i - 27) * SLOT;
    }

    /** The well of the menu's slot {@code index}: y. */
    public static int y(int index) {
        if (index < SHOP) return TOP + FeederGeometry.IN_Y;
        int i = index - SHOP;
        int top = INVENTORY + FeederGeometry.LABEL;
        return i < 27 ? top + (i / 9) * SLOT : top + 3 * SLOT + FeederGeometry.HOTBAR_GAP;
    }
}
