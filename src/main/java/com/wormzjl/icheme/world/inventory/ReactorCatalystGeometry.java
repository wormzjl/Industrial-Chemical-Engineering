package com.wormzjl.icheme.world.inventory;

/**
 * Where the reactor catalyst screen's slots stand (batch 2026-12-11-catalyst-trickle-bed, W3.2 and its screen), in door px
 * from its top left: the menu places its slots here on both sides, and the screen draws their wells from it. The door is
 * the feeder's size ({@link FeederGeometry}) and fits the smallest window: the Load and Unload groups under the title strip,
 * then the player's inventory and hotbar. No Minecraft class.
 */
public final class ReactorCatalystGeometry {
    private ReactorCatalystGeometry() {
    }

    public static final int WIDTH = FeederGeometry.WIDTH, HEIGHT = FeederGeometry.HEIGHT, SLOT = FeederGeometry.SLOT;
    /** The groups' top, under the title strip. */
    public static final int TOP = FeederGeometry.TOP;
    /** The Load group's frame (x, width, height, its top {@link #TOP}) and the Unload group's beside it. */
    public static final int LOAD_X = 10, UNLOAD_X = 64, GROUP_WIDTH = 48, GROUP_HEIGHT = FeederGeometry.GROUP_HEIGHT;
    /** The inventory's label line; its grid starts {@link FeederGeometry#LABEL} px under it. */
    public static final int INVENTORY = FeederGeometry.INVENTORY;
    /** The menu's own slots (input, output) before the player's 36. */
    public static final int UNIT = 2;

    /** The well of the menu's slot {@code index}: x. Slots: input, output, the inventory's 27, the hotbar's 9. */
    public static int x(int index) {
        if (index == 0) return LOAD_X + FeederGeometry.IN_X;
        if (index == 1) return UNLOAD_X + FeederGeometry.IN_X;
        int i = index - UNIT;
        return 10 + (i < 27 ? i % 9 : i - 27) * SLOT;
    }

    /** The well of the menu's slot {@code index}: y. */
    public static int y(int index) {
        if (index < UNIT) return TOP + FeederGeometry.IN_Y;
        int i = index - UNIT;
        int top = INVENTORY + FeederGeometry.LABEL;
        return i < 27 ? top + (i / 9) * SLOT : top + 3 * SLOT + FeederGeometry.HOTBAR_GAP;
    }
}
