package com.wormzjl.icheme.science.combustion;

import com.wormzjl.icheme.science.math.StiffMarch;
import com.wormzjl.icheme.science.material.IdealGasThermo;
import java.util.Map;

/**
 * A test-side reference model (moved from {@code src/main} in the tooling cleanup of batch 2026-11-16-solute-reaction-system:
 * the game reaches no stirred zone).
 * A stirred zone (CK-1): its volume is {@code residenceSeconds N R T / P} at its own state; its steady state is where
 * {@code F(state) = feed - state + (the step changes, the surface rates)} is 0. A zone may have more than one steady state:
 * the one returned is defined by the march of {@code d state / d theta = F} from the start until {@code |F|} is at rest
 * ({@link #REST} of the feed's moles); no direct Newton solve.
 */
public final class Stirred {
    private Stirred() {
    }

    /** The march's start: the feed itself, or lit (its atoms as complete products as far as the oxygen lasts). */
    public enum Start { FEED, LIT }

    /** At rest when {@code |F|₂} is below this fraction of the feed's moles. */
    public static final double REST = 1e-9;
    /** The march's length, residence times, and its tolerance. */
    static final double LENGTH = 1e9, TOLERANCE = 1e-3;

    public static Result run(Mechanism mechanism, Feed feed, double pascal, double residenceSeconds, double surface, Energy energy, Start start) {
        if (!(residenceSeconds > 0) || Double.isInfinite(residenceSeconds)) throw new IllegalArgumentException("residence: above 0 and finite, got " + residenceSeconds);
        if (!(surface >= 0) || Double.isInfinite(surface)) throw new IllegalArgumentException("surface: at or above 0 and finite, got " + surface);
        var reactor = new Reactor(mechanism, feed, pascal, energy);
        double scale = feed.totalMoles();
        int m = reactor.size();
        var in = reactor.feedState(); var change = new double[m];
        StiffMarch.Field residual = (y, out) -> {
            double volume = residenceSeconds * gasMoles(reactor, y) * IdealGasThermo.R * reactor.temperature(y) / pascal;
            reactor.change(y, volume, surface, change);
            for (int i = 0; i < m; i++) out[i] = in[i] - y[i] + change[i];
        };
        var f = new double[m];
        var outcome = StiffMarch.march(residual, start == Start.LIT ? lit(mechanism, reactor) : in, LENGTH, TOLERANCE, scale, y -> {
            residual.apply(y, f);
            double s = 0; for (double v : f) s += v * v;
            return Math.sqrt(s) < REST * scale;
        });
        return reactor.result(outcome.y(), outcome, outcome.stopped());
    }

    /**
     * The lit start: the feed's carbon, hydrogen and oxygen atoms as complete products as far as the oxygen lasts, in this
     * order: the carbon to monoxide, the hydrogen to water, the monoxide to dioxide, any oxygen left as oxygen; the feed
     * itself if the oxygen does not cover the first.
     */
    static double[] lit(Mechanism mechanism, Reactor reactor) {
        var start = reactor.feedState(); var in = reactor.feed.amounts();
        double c = 0, h = 0, o = 0;
        for (int i = 0; i < in.length; i++) {
            var f = mechanism.formula(i);
            c += in[i] * f.getOrDefault("C", 0.0); h += in[i] * f.getOrDefault("H", 0.0); o += in[i] * f.getOrDefault("O", 0.0);
        }
        if (o < c) return start;
        int co = find(mechanism, Map.of("C", 1.0, "O", 1.0)), water = find(mechanism, Map.of("H", 2.0, "O", 1.0)), co2 = find(mechanism, Map.of("C", 1.0, "O", 2.0)),
                h2 = find(mechanism, Map.of("H", 2.0)), o2 = find(mechanism, Map.of("O", 2.0));
        o -= c;
        double steam = Math.min(h / 2, o); o -= steam;
        double burnt = Math.min(c, o); o -= burnt;
        java.util.Arrays.fill(start, 0, in.length, 0);
        start[co] = c - burnt; start[co2] = burnt; start[water] = steam; start[h2] = h / 2 - steam; start[o2] = o / 2;
        return start;
    }

    /** The total gas moles of {@code state}: the species and the inerts, not the carbon. */
    private static double gasMoles(Reactor reactor, double[] state) {
        double n = reactor.inert;
        for (int i = 0; i < reactor.species; i++) n += state[i];
        return n;
    }

    private static int find(Mechanism mechanism, Map<String, Double> formula) {
        for (int i = 0; i < mechanism.species().size(); i++) {
            var f = mechanism.formula(i);
            boolean same = true;
            for (var e : f.entrySet()) if (e.getValue() != 0 && !e.getValue().equals(formula.get(e.getKey()))) same = false;
            for (var e : formula.entrySet()) if (!e.getValue().equals(f.get(e.getKey()))) same = false;
            if (same) return i;
        }
        throw new IllegalArgumentException("the lit start needs a species of formula " + formula);
    }
}
