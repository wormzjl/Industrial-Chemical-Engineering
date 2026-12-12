package com.wormzjl.icheme.world.inventory;

/**
 * Where the catalyst shop's slots stand on its plain door (batch 2026-12-12-catalyst-item-shop, C1.4), in door px from its
 * top left, in the form of {@link FeederGeometry}: the menu places its slots here on both sides and the plain screen draws
 * their wells from it. The door is the feeder's size. C2's screen may move them; the menu then reads its new places. No
 * Minecraft class.
 */
public final class CatalystShopGeometry {
    private CatalystShopGeometry() {
    }

    public static final int WIDTH = FeederGeometry.WIDTH, HEIGHT = FeederGeometry.HEIGHT, SLOT = FeederGeometry.SLOT, TOP = FeederGeometry.TOP;
    /** The Input group's frame (x, width, height, its top {@link #TOP}) and the Output group's beside it. */
    public static final int INPUT_X = 10, OUTPUT_X = 64, GROUP_WIDTH = 48, GROUP_HEIGHT = FeederGeometry.GROUP_HEIGHT;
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
        int top = FeederGeometry.INVENTORY + FeederGeometry.LABEL;
        return i < 27 ? top + (i / 9) * SLOT : top + 3 * SLOT + FeederGeometry.HOTBAR_GAP;
    }
}
