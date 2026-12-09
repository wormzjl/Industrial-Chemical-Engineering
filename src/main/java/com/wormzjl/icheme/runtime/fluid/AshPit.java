package com.wormzjl.icheme.runtime.fluid;

/**
 * A solid fire's ash (batch 2026-12-09-boiler-revision, plan section 2.3 and D7): the arithmetic of one item's ash, with no
 * game types. Of the ash an item leaves, {@link #FLY_SHARE} rises with the flue gas as fly ash (particulate at the stack's
 * top); the rest falls to the pit, where it joins the remainder under one item (kg, a fact) and each {@link #ITEM_KG}
 * becomes an {@code icheme:ash} item in the ash slots. Mass is exact: ash = fly + 80 kg per item + the remainder's rise.
 * A take whose items the ash slots cannot hold is blocked: the item stays in its slot and the fire raises ASH_FULL.
 */
public final class AshPit {
    /** One ash item, kg: coal bottom ash at 720 kg/m³ loose and the fuels' 9 items per m³ [cand]. */
    public static final double ITEM_KG = 80;
    /** The fly ash's share of the ash, for the stoker boiler and the still's grate (AP-42 1.1: 7 to 12 % for coal stokers) [cand]. */
    public static final double FLY_SHARE = .1;

    private AshPit() {}

    /**
     * One item's ash in the pit: its {@code ash} (kg), the fly ash (kg), the items made, the pit's new remainder (kg) and
     * whether the take was blocked (then nothing moves: no fly ash, no items, the remainder as it was).
     */
    public record Split(double ash, double fly, int items, double remainder, boolean blocked) {}

    /**
     * One item's {@code ash} (kg) into a pit holding {@code remainder} kg under one item, whose ash slots have room for
     * {@code room} more items.
     */
    public static Split split(double ash, double remainder, int room) {
        if (!(ash >= 0) || !Double.isFinite(ash)) ash = 0;
        if (!(remainder >= 0) || !Double.isFinite(remainder)) remainder = 0;
        double fly = ash * FLY_SHARE, held = remainder + (ash - fly);
        int items = (int) Math.floor(held / ITEM_KG);
        double rest = held - items * ITEM_KG;
        // The quotient may round up to a whole number just over the remainder's kilograms: keep the rest at 0 to under one item.
        if (rest < 0) {items--;rest += ITEM_KG;}
        if (items > Math.max(0, room)) return new Split(ash, 0, 0, remainder, true);
        return new Split(ash, fly, items, Math.min(rest, Math.nextDown(ITEM_KG)), false);
    }
}
