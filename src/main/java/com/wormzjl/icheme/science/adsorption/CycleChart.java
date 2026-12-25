package com.wormzjl.icheme.science.adsorption;

import java.util.ArrayList;
import java.util.List;

/**
 * The step chart of a set of beds: how many take feed at once and how long each step of a bed's cycle is. The time shares are
 * Batta's for four beds (adsorption 6, an equalization 1, the purge gas 4, blowdown 1, purge 4 and filling 5 of 24), kept for
 * every count: every step after the adsorption is a whole number of one time unit.
 */
public final class CycleChart {
    private CycleChart() {
    }

    /** What a bed does in a step of its cycle. */
    public enum Phase {
        /** Takes feed; the product leaves once the bed is at the high pressure. */
        ADSORPTION,
        /** Gives gas from its product end to a bed that is being filled. */
        EQUALIZATION_GIVEN,
        /** Gives gas from its product end that purges another bed. */
        PROVIDE_PURGE,
        /** Lets itself down to the tail pressure from the feed end. */
        BLOWDOWN,
        /** Is swept at the tail pressure from the product end. */
        PURGE,
        /** Is filled from the product end with the gas another bed gives. */
        EQUALIZATION_RECEIVED,
        /** Is filled with product to the high pressure. */
        FINAL_FILL
    }

    /** A step of a bed's cycle: {@code index} counts the equalizations from 0 (0 in the other phases); times in s. */
    public record Step(Phase phase, int index, double start, double seconds) {
    }

    /** The beds that take feed at once. */
    public static int adsorbing(int beds) {
        return beds <= 5 ? 1 : beds <= 9 ? 2 : 3;
    }

    /** The most equalizations a set of {@code beds} can run. */
    public static int mostEqualizations(int beds) {
        return beds <= 3 ? 1 : Math.min(4, beds - adsorbing(beds) - 1);
    }

    /** The chart's time unit, s, for an adsorption step of {@code adsorption} seconds. */
    public static double unit(int beds, int equalizations, double adsorption) {
        return beds >= 3 ? ((double) beds / adsorbing(beds) - 1) * adsorption / (2 * equalizations + 14) : adsorption / 5;
    }

    /** An equalization, given or received, s. */
    static double equalization(double unit) {
        return unit;
    }

    /** The step that gives purge gas, s. */
    static double provide(double unit) {
        return 4 * unit;
    }

    /** The blowdown, s. */
    static double blowdown(double unit) {
        return unit;
    }

    /** The purge, s. */
    static double purge(double unit) {
        return 4 * unit;
    }

    /** The final fill with product, s. */
    static double fill(double unit) {
        return 5 * unit;
    }

    /** A bed's whole cycle, s. */
    public static double cycleSeconds(int beds, int equalizations, double adsorption) {
        return beds >= 3 ? beds * adsorption / adsorbing(beds) : 2 * (adsorption + equalizations * equalization(unit(beds, equalizations, adsorption)));
    }

    /** The largest time step of the bed model in a cycle with this adsorption time, s. */
    public static double largestStep(double adsorption) {
        return Math.min(1, adsorption / 120);
    }

    /**
     * A bed's steps in order, from the start of its adsorption. The purge gas is given after the first equalization, or first
     * when there is none; the equalizations are received the last given first. Two beds purge with product and are filled by
     * the feed: they give no purge gas and have no final fill.
     */
    public static List<Step> steps(int beds, int equalizations, double adsorption) {
        double unit = unit(beds, equalizations, adsorption);
        var out = new ArrayList<Step>();
        double t = add(out, Phase.ADSORPTION, 0, 0, adsorption);
        if (beds >= 3 && equalizations == 0) t = add(out, Phase.PROVIDE_PURGE, 0, t, provide(unit));
        for (int k = 0; k < equalizations; k++) {
            t = add(out, Phase.EQUALIZATION_GIVEN, k, t, equalization(unit));
            if (beds >= 3 && k == 0) t = add(out, Phase.PROVIDE_PURGE, 0, t, provide(unit));
        }
        t = add(out, Phase.BLOWDOWN, 0, t, blowdown(unit));
        t = add(out, Phase.PURGE, 0, t, purge(unit));
        for (int k = equalizations - 1; k >= 0; k--) t = add(out, Phase.EQUALIZATION_RECEIVED, k, t, equalization(unit));
        if (beds >= 3) add(out, Phase.FINAL_FILL, 0, t, fill(unit));
        return List.copyOf(out);
    }

    private static double add(List<Step> out, Phase phase, int index, double start, double seconds) {
        out.add(new Step(phase, index, start, seconds));
        return start + seconds;
    }
}
