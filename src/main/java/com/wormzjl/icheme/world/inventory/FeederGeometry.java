package com.wormzjl.icheme.world.inventory;

/**
 * Where the feeder's slots stand on its fixed door (batch 2026-12-09-boiler-revision D8), in door px from its top left: the
 * menu places its slots here on both sides, and the client's {@code FeederLayout} draws its wells and groups from it. The door
 * is fixed because a slot's place is fixed when the menu is built; it fits the smallest window (320 by 240) less 8 px. No
 * Minecraft class.
 */
public final class FeederGeometry {
    private FeederGeometry() {
    }

    public static final int WIDTH = 290, HEIGHT = 232;
    /** A slot's well: 18 px, its item 16 px drawn 1 px in. */
    public static final int SLOT = 18;
    /** The groups' top, under the title strip. */
    public static final int TOP = 30;
    /** The inventory's label line; its grid starts {@link #LABEL} px under it, the hotbar {@link #HOTBAR_GAP} px under the grid. */
    public static final int INVENTORY = 139, LABEL = 11, HOTBAR_GAP = 4;
    /** The Fuel group's frame (x, y, width, height) and the Ash group's beside it. */
    public static final int FUEL_X = 10, ASH_X = 80, GROUP_WIDTH_FUEL = 66, GROUP_WIDTH_ASH = 48, GROUP_HEIGHT = 40;
    /** A slot's place inside its group's frame. */
    public static final int IN_X = 6, IN_Y = 17;
    public static final int FUEL = 3, ASH = 2;

    /** The well of the menu's slot {@code index}: x. Slots: the fuel slots, the ash slots, the inventory's 27, the hotbar's 9. */
    public static int x(int index) {
        if (index < FUEL) return FUEL_X + IN_X + index * SLOT;
        if (index < FUEL + ASH) return ASH_X + IN_X + (index - FUEL) * SLOT;
        return playerX(index - FUEL - ASH);
    }

    /** The well of the menu's slot {@code index}: y. */
    public static int y(int index) {
        if (index < FUEL + ASH) return TOP + IN_Y;
        return playerY(index - FUEL - ASH, INVENTORY);
    }

    /** The well of the player's slot {@code i} (the inventory's 27, then the hotbar's 9): x. */
    static int playerX(int i) {
        return 10 + (i < 27 ? i % 9 : i - 27) * SLOT;
    }

    /** The well of the player's slot {@code i}, the inventory's label line at {@code inventory}: y. */
    static int playerY(int i, int inventory) {
        return inventory + LABEL + (i < 27 ? i / 9 * SLOT : 3 * SLOT + HOTBAR_GAP);
    }
}
