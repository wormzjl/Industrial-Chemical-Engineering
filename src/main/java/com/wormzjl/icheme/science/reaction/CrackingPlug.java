package com.wormzjl.icheme.science.reaction;

import com.wormzjl.icheme.science.math.StiffMarch;
import java.util.List;

/**
 * The hot coil's plug (batch 2026-11-16-solute-reaction-system, T3 stage 2): the thermal cracking law marched along a
 * passage's residence time with the stream's temperature, where one pass cracks enough that the heat it takes moves the
 * temperature it cracks at. Pure: no Minecraft type, no property call.
 *
 * <p>The unknowns are {@code X_c} per reacting carrier and the temperature {@code T}, along the residence time {@code t}:
 * <pre>
 *   dX_c/dt = k_c(T) (1 - X_c)
 *   dT/dt   = (wall(t, T) - sum_c w_c heat_c k_c(T) (1 - X_c)) / cp
 * </pre>
 * {@code w_c} the carrier's reacting mass per kg of stream (its flow less its spent tags), {@code heat_c} the J taken per kg
 * cracked and {@code k_c} the rate ({@link Cracking.Table}), {@code cp} the stream's mean J/kg K over the pass (the caller's,
 * from its own enthalpy curve). The wall's heat per kg of stream is piecewise even over the residence time
 * ({@link Segment}): a fired coil's is even, {@code Q / tau} (the owner's S1); an exchanger side's is each cell's heat
 * against its wall over its share of the residence time, the cells as the side's own march gives them. With {@code cp}
 * constant the march's energy is exact: {@code cp (T_out - T_in) = Q + q}, {@code q = -sum_c w_c heat_c X_c}.</p>
 *
 * <p>The march is {@link StiffMarch} on the state {@code (X_c..., T / T_in)}, every entry of order one: backward Euler with
 * step doubling and Richardson, a numerical guard a rejected step. A march that does not complete returns no result
 * ({@link Result#complete} false): the caller keeps its warm form for the slice.</p>
 */
public final class CrackingPlug {
    private CrackingPlug() {
    }

    /** The march's error per step, of each entry (the shares and {@code T / T_in}). */
    public static final double TOLERANCE = 1e-6;
    /** The hold's secant: its rounds, and the residual of {@code Q - D - q(Q)} it accepts, of {@code max(|D|, cp K)}. */
    public static final int ROUNDS = 30;
    public static final double HOLD_TOLERANCE = 1e-9;

    /**
     * {@code seconds} of the residence time over which the wall gives {@code power} W per kg of stream: a fired coil's
     * {@code (tau, Q / tau)}, an exchanger cell's {@code (tau_k, Q_k / tau_k)}.
     */
    public record Segment(double seconds, double power) {
        public Segment {
            if (!(seconds >= 0) || !Double.isFinite(seconds) || !Double.isFinite(power)) throw new IllegalArgumentException("Invalid plug segment");
        }
    }

    /**
     * The reacting carriers: per term, its reactant index in {@code table} and its reacting mass per kg of stream
     * {@code w} (kg/kg, at or above 0).
     */
    public record Feed(Cracking.Table table, int[] reactants, double[] w) {
        public Feed {
            if (table == null || reactants.length != w.length) throw new IllegalArgumentException("Invalid plug feed");
            for (int i = 0; i < w.length; i++) if (!(w[i] >= 0) || !Double.isFinite(w[i]) || reactants[i] < 0 || reactants[i] >= table.reactantCount())
                throw new IllegalArgumentException("Invalid plug feed term " + i);
            reactants = reactants.clone(); w = w.clone();
        }
        public int size() { return w.length; }
        /** J taken per kg of stream at the shares {@code x}: {@code sum w_c heat_c x_c}, at or above 0. */
        public double taken(double[] x) {
            double sum = 0;
            for (int i = 0; i < w.length; i++) sum += w[i] * table.heatPerKg(reactants[i]) * x[i];
            return sum;
        }
    }

    /**
     * A pass: the shares cracked {@code x} (by the feed's terms), the reaction heat {@code heat} (J per kg of stream, at or
     * below 0), the outlet temperature {@code outlet} (K), the march's steps tried and whether it completed.
     */
    public record Result(double[] x, double heat, double outlet, int steps, boolean complete) {
        /** The largest share. */
        public double largest() { double m = 0; for (double v : x) m = Math.max(m, v); return m; }
    }

    /** The plug from {@code inlet} K with the mean heat capacity {@code cp} (J/kg K) over {@code segments}, in order. */
    public static Result run(Feed feed, double inlet, double cp, List<Segment> segments) {
        if (!(inlet > 0) || !Double.isFinite(inlet) || !(cp > 0) || !Double.isFinite(cp)) throw new IllegalArgumentException("Invalid plug inlet");
        int n = feed.size(), m = n + 1;
        var table = feed.table();
        double[] heat = new double[n];
        for (int i = 0; i < n; i++) heat[i] = table.heatPerKg(feed.reactants()[i]);
        double[] y = new double[m]; y[n] = 1;
        int steps = 0;
        for (var s : segments) {
            if (s.seconds() == 0) continue;
            double tau = s.seconds();
            // The march's variable is the segment's share of its time, 0 to 1: the field is the time derivative times tau.
            StiffMarch.Field field = (z, out) -> {
                double t = z[n] * inlet;
                if (!(t > 0) || !Double.isFinite(t)) { java.util.Arrays.fill(out, Double.NaN); return; }
                double taken = 0;
                for (int i = 0; i < n; i++) {
                    double r = feed.w()[i] > 0 ? table.rate(feed.reactants()[i], t) * (1 - z[i]) : 0;
                    out[i] = tau * r;
                    taken += feed.w()[i] * heat[i] * r;
                }
                out[n] = tau * (s.power() - taken) / (cp * inlet);
            };
            var outcome = StiffMarch.march(field, y, 1, TOLERANCE, 1, null);
            steps += outcome.steps();
            if (!outcome.complete()) return new Result(y.clone(), 0, inlet, steps, false);
            y = outcome.y();
        }
        double[] x = new double[n];
        for (int i = 0; i < n; i++) x[i] = Math.min(1, y[i]);
        return new Result(x, -feed.taken(x), y[n] * inlet, steps, true);
    }

    /** A fired coil's pass at the wall heat {@code wall} J/kg, even over {@code seconds} (S1). */
    public static Result fired(Feed feed, double inlet, double cp, double seconds, double wall) {
        return run(feed, inlet, cp, List.of(new Segment(seconds, seconds > 0 ? wall / seconds : 0)));
    }

    /**
     * A fired coil held at its set point: its wall heat {@code wall} (J per kg of stream), the pass at it, whether the duty
     * caps it, the secant's rounds (each a pass) and the steps every round's march tried.
     */
    public record Held(double wall, Result pass, boolean capped, int rounds, int steps) {}

    /**
     * The wall heat that holds a fired coil's set point, and the pass at it: {@code Q = D - q(Q)} (the coil's demand, S2),
     * {@code D = h_set - h_in} J/kg, at most {@code cap} J/kg (the duty at its limit over the mass flow; infinite for none).
     * A secant on {@code Q} from {@code Q_0 = D} and {@code Q_1 = D - q(Q_0)}; a round whose pass does not complete ends it
     * with no result. {@code D} at or below 0 fires nothing: the pass at no wall heat.
     */
    public static Held hold(Feed feed, double inlet, double cp, double seconds, double demand, double cap) {
        if (!(demand > 0) || !(cap > 0)) { var none = fired(feed, inlet, cp, seconds, 0); return new Held(0, none, false, 1, none.steps()); }
        double scale = Math.max(demand, cp), q0 = Math.min(demand, cap);
        var r0 = fired(feed, inlet, cp, seconds, q0);
        int steps = r0.steps();
        if (!r0.complete()) return new Held(q0, r0, false, 1, steps);
        double g0 = q0 - demand + r0.heat();
        if (q0 == cap && g0 <= 0) return new Held(q0, r0, true, 1, steps);
        if (Math.abs(g0) <= HOLD_TOLERANCE * scale) return new Held(q0, r0, false, 1, steps);
        double q1 = Math.min(cap, demand - r0.heat());
        int rounds = 1;
        while (true) {
            var r1 = fired(feed, inlet, cp, seconds, q1);
            rounds++; steps += r1.steps();
            if (!r1.complete()) return new Held(q1, r1, false, rounds, steps);
            double g1 = q1 - demand + r1.heat();
            if (q1 == cap && g1 <= 0) return new Held(q1, r1, true, rounds, steps);
            if (Math.abs(g1) <= HOLD_TOLERANCE * scale || rounds >= ROUNDS || g1 == g0) return new Held(q1, r1, false, rounds, steps);
            double next = Math.min(cap, Math.max(0, q1 - g1 * (q1 - q0) / (g1 - g0)));
            q0 = q1; g0 = g1; q1 = next;
        }
    }
}
