package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.solute.StockContents;
import com.wormzjl.icheme.science.solute.TagUnits;

/**
 * A desalter's status clause (batch 2026-11-16-solute-reaction-system, WP6 P4, the owner's order): said once, first of the
 * device's status, from its view's {@link FluidView.Desalter}. {@code NO FIELD} where its store holds no power (it replaces
 * the store's {@code NO POWER}); else {@code GASSING} where gas between its grids shorts them; else {@code NO WASH WATER}
 * where the wash water is known and under {@link #WASH_FLOOR} of the oil by mass; else none (it runs). Each clause carries its
 * reason and remedy after the word: the status line's hover reads them. No Minecraft class.
 */
public final class DesalterStatus {
    public static final String NO_FIELD = "NO FIELD", GASSING = "GASSING", NO_WASH_WATER = "NO WASH WATER";
    /** The wash water share of the oil by mass under which a desalter says {@link #NO_WASH_WATER}: 0.5 %. */
    public static final double WASH_FLOOR = .005;

    private DesalterStatus() {
    }

    /**
     * A desalter's readings from the salt law's {@code salt} over the last slice (P4b): the wash water ratio, the salt in and out
     * with the oil in mg of sodium chloride per kg of oil as the Contents' salt row states it (the chlorine of {@code salt} and
     * {@code hydrolysable_chloride} on the oil that entered, {@link TagUnits#salt}), and the share of that chlorine removed; out is in times one less the
     * share. All four null where no oil entered or no chloride came with it: empty meters, never 0 %.
     */
    public static FluidView.Desalter readings(boolean powered, boolean gas, com.wormzjl.icheme.science.fluid.network.SaltEntry.Reading salt, @org.jetbrains.annotations.Nullable StockContents.Axis axis) {
        double chlorine = salt.saltIn() + salt.hydrolysableIn();
        double in = axis == null ? Double.NaN : TagUnits.salt(chlorine, StockContents.oilKg(axis, salt.oilIn()));
        if (!(chlorine > 0) || !(in > 0) || !Double.isFinite(in)) return new FluidView.Desalter(powered, gas, null, null, null, null);
        double removed = Math.min(1, Math.max(0, (salt.saltRemoved() + salt.hydrolysableRemoved()) / chlorine));
        return new FluidView.Desalter(powered, gas, salt.wash(), in, in * (1 - removed), removed);
    }

    /** The clause for {@code d} (empty where it runs), its word first. */
    public static String clause(FluidView.Desalter d) {
        if (d == null) return "";
        if (!d.powered()) return NO_FIELD + ": the field's store holds no power; power it";
        if (d.gas()) return GASSING + ": gas between the grids shorts them; raise the pressure or lower the temperature";
        if (d.wash() != null && d.wash() < WASH_FLOOR) return NO_WASH_WATER + ": wash water under 0.5 % of the oil; add water to the feed";
        return "";
    }

    /** The word a clause starts with, of the three (null for none): the client's words and hover key. */
    public static String word(String clause) {
        for (var w : new String[]{NO_WASH_WATER, NO_FIELD, GASSING}) if (clause.startsWith(w)) return w;
        return null;
    }
}
