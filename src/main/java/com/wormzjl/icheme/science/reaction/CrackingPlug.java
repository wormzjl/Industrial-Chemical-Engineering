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
 * <p>T4: the light compounds' gas steps ({@link Gas}: ethane, propane and the butanes, first order, the dehydrogenations
 * reversible) march in the same state, as their extents {@code xi_j} (mol per kg of stream): the species' gas amounts are
 * {@code n_i = n_i0 + sum_c w_c X_c Y_ci + sum_j nu_ij xi_j} ({@code Y_ci} the moles of species {@code i} a cut's cracking
 * makes per kg, so the butane, propane and ethane the cuts make crack further in the same march), a step's rate {@code r_j}
 * the caller's ({@link Rates}, at the march's temperature and the inlet's pressure, the other gas inert), and {@code dT/dt}
 * takes {@code sum_j r_j H_j} beside the cuts' heat, {@code H_j} the step's standard heat. With {@code cp} constant:
 * {@code cp (T_out - T_in) = Q + q}, {@code q = -sum_c w_c heat_c X_c - sum_j xi_j H_j}.</p>
 *
 * <p>The march is {@link StiffMarch} on the state {@code (X_c..., (xi_j + room_j) / s..., T / T_in)}, every entry of order one
 * ({@code s} the reacting gas per kg the pass can hold; {@code room_j}, for a reversible step, the most of its products the
 * atoms the pass holds can make, the cuts' at full conversion: a bound on its reverse extent, so every entry stays at or
 * above 0; 0 for an irreversible step): backward Euler with step doubling and Richardson, a
 * numerical guard a rejected step, each implicit step's Newton on the field's own slopes ({@link #field}). A march that
 * does not complete returns no result ({@link Result#complete} false): the caller keeps its warm form for the slice.</p>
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

    /** The gas steps' rates, mol/s per kg of stream, at the species' gas amounts (mol/kg) beside {@code inert} mol/kg of other gas (T4). */
    public interface Rates {
        void apply(double[] amounts, double inert, double kelvin, double pascal, double[] out);
        /**
         * The rates into {@code rates}, as {@link #apply} gives them, and their slopes by the amounts
         * {@code slopes[j][i] = d r_j / d n_i} (1/s), the right-hand slope where an amount is at or below 0.
         */
        void slopes(double[] amounts, double inert, double kelvin, double pascal, double[] rates, double[][] slopes);
    }

    /**
     * The light compounds' gas steps of a pass (T4), per kg of stream: {@code nu} the steps' changes {@code [step][species]},
     * {@code heat} each step's standard heat (J per mole of the step, taken from the stream), {@code amounts} the species' gas
     * amounts at the inlet and {@code inert} the other gas (mol/kg), {@code pascal} the inlet's pressure, {@code rates} the
     * steps' rates, {@code made} per feed term the species' moles its cracking makes per kg cracked (mol/kg; the feed's terms'
     * order), {@code reversible} the steps that run back, {@code atoms} each species' atoms by element {@code [species][element]}.
     */
    public record Gas(Rates rates, double[][] nu, double[] heat, double[] amounts, double inert, double pascal, double[][] made, boolean[] reversible, double[][] atoms) {
        public Gas {
            if (rates == null || nu.length != heat.length || !(inert >= 0) || !Double.isFinite(inert) || !(pascal > 0) || !Double.isFinite(pascal)) throw new IllegalArgumentException("Invalid plug gas");
            for (var row : nu) if (row.length != amounts.length) throw new IllegalArgumentException("Invalid plug gas step");
            for (double a : amounts) if (!(a >= 0) || !Double.isFinite(a)) throw new IllegalArgumentException("Invalid plug gas amount");
            for (var row : made) { if (row.length != amounts.length) throw new IllegalArgumentException("Invalid plug gas yield"); for (double v : row) if (!(v >= 0) || !Double.isFinite(v)) throw new IllegalArgumentException("Invalid plug gas yield"); }
            if (reversible.length != heat.length || atoms.length != amounts.length) throw new IllegalArgumentException("Invalid plug gas steps or atoms");
            nu = copy(nu); heat = heat.clone(); amounts = amounts.clone(); made = copy(made); reversible = reversible.clone(); atoms = copy(atoms);
        }
        private static double[][] copy(double[][] a) { var out = new double[a.length][]; for (int j = 0; j < a.length; j++) out[j] = a[j].clone(); return out; }
        @Override public double[][] nu() { return copy(nu); }
        @Override public double[][] made() { return copy(made); }
        @Override public double[] heat() { return heat.clone(); }
        @Override public double[] amounts() { return amounts.clone(); }
        public int steps() { return heat.length; }
        /** J per kg the extents {@code xi} took: {@code sum_j xi_j heat_j}. */
        public double taken(double[] xi) { double s = 0; for (int j = 0; j < xi.length; j++) s += xi[j] * heat[j]; return s; }
    }

    /**
     * The reacting carriers: per term, its reactant index in {@code table} and its reacting mass per kg of stream
     * {@code w} (kg/kg, at or above 0); {@code gas} the light compounds' gas steps (T4), null for none.
     */
    public record Feed(Cracking.Table table, int[] reactants, double[] w, Gas gas) {
        public Feed(Cracking.Table table, int[] reactants, double[] w) { this(table, reactants, w, null); }
        public Feed {
            if (table == null || reactants.length != w.length || gas != null && gas.made.length != w.length) throw new IllegalArgumentException("Invalid plug feed");
            for (int i = 0; i < w.length; i++) if (!(w[i] >= 0) || !Double.isFinite(w[i]) || reactants[i] < 0 || reactants[i] >= table.reactantCount())
                throw new IllegalArgumentException("Invalid plug feed term " + i);
            reactants = reactants.clone(); w = w.clone();
        }
        /** The species' gas amounts the pass can hold, mol/kg: the inlet's and what the cuts make at full conversion. */
        double[] held() {
            var out = gas.amounts.clone();
            for (int i = 0; i < w.length; i++) for (int k = 0; k < out.length; k++) out[k] += w[i] * gas.made[i][k];
            return out;
        }
        /** The gas steps that march: none without gas or reacting gas. */
        int gasSteps() {
            if (gas == null) return 0;
            double s = 0; for (double v : held()) s += v;
            return s > 0 ? gas.steps() : 0;
        }
        /**
         * Step {@code j}'s room on the amounts {@code held}, mol/kg: for a reversible step the largest reverse extent the held
         * atoms allow (each product at most the moles its scarcest element makes; the steps conserve each element), 0 for an
         * irreversible step (its rate is at or above 0).
         */
        double room(int j, double[] held) {
            if (!gas.reversible[j]) return 0;
            int elements = gas.atoms.length == 0 ? 0 : gas.atoms[0].length;
            var total = new double[elements];
            for (int k = 0; k < held.length; k++) for (int e = 0; e < elements; e++) total[e] += held[k] * gas.atoms[k][e];
            double room = Double.POSITIVE_INFINITY;
            for (int k = 0; k < held.length; k++) {
                if (!(gas.nu[j][k] > 0)) continue;
                double most = Double.POSITIVE_INFINITY;
                for (int e = 0; e < elements; e++) if (gas.atoms[k][e] > 0) most = Math.min(most, total[e] / gas.atoms[k][e]);
                room = Math.min(room, most / gas.nu[j][k]);
            }
            return Double.isFinite(room) ? room : 0;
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
     * A pass: the shares cracked {@code x} (by the feed's terms), the reaction heat {@code heat} (J per kg of stream:
     * the cuts', at or below 0, and the gas steps', above 0 where they run back), the outlet temperature {@code outlet} (K), the march's steps tried, whether it
     * completed, the gas steps' extents {@code extents} (mol per kg of stream, T4; empty without gas steps) and the march's
     * field evaluations {@code evaluations} (each call of the field, its slopes' temperature difference one more).
     */
    public record Result(double[] x, double heat, double outlet, int steps, boolean complete, double[] extents, long evaluations) {
        public Result(double[] x, double heat, double outlet, int steps, boolean complete) { this(x, heat, outlet, steps, complete, new double[0], 0); }
        public Result(double[] x, double heat, double outlet, int steps, boolean complete, double[] extents) { this(x, heat, outlet, steps, complete, extents, 0); }
        public Result { x = x.clone(); extents = extents.clone(); }
        @Override public double[] x() { return x.clone(); }
        @Override public double[] extents() { return extents.clone(); }
        /** The largest share. */
        public double largest() { double m = 0; for (double v : x) m = Math.max(m, v); return m; }
    }

    /** The plug from {@code inlet} K with the mean heat capacity {@code cp} (J/kg K) over {@code segments}, in order. */
    public static Result run(Feed feed, double inlet, double cp, List<Segment> segments) {
        if (!(inlet > 0) || !Double.isFinite(inlet) || !(cp > 0) || !Double.isFinite(cp)) throw new IllegalArgumentException("Invalid plug inlet");
        int n = feed.size(), g = feed.gasSteps(), m = n + g + 1, last = m - 1;
        double[] most = g > 0 ? feed.held() : new double[0];
        double sum = 0;
        for (double v : most) sum += v;
        final double scale = g > 0 ? sum : 1;
        double[] room = new double[g];
        double[] h = g > 0 ? feed.gas().heat() : new double[0];
        double[] y = new double[m]; y[last] = 1;
        for (int j = 0; j < g; j++) { room[j] = feed.room(j, most); y[n + j] = room[j] / scale; }
        int steps = 0;
        long[] evaluations = new long[1];
        for (var s : segments) {
            if (s.seconds() == 0) continue;
            var outcome = StiffMarch.march(field(feed, inlet, cp, s, scale, room, evaluations), y, 1, TOLERANCE, 1, null);
            steps += outcome.steps();
            if (!outcome.complete()) return new Result(java.util.Arrays.copyOf(y, n), 0, inlet, steps, false, new double[0], evaluations[0]);
            y = outcome.y();
        }
        double[] x = new double[n];
        for (int i = 0; i < n; i++) x[i] = Math.min(1, y[i]);
        double[] xi = new double[g];
        for (int j = 0; j < g; j++) xi[j] = y[n + j] * scale - room[j];
        double gasHeat = 0;
        for (int j = 0; j < g; j++) gasHeat += xi[j] * h[j];
        return new Result(x, -feed.taken(x) - gasHeat, y[last] * inlet, steps, true, xi, evaluations[0]);
    }

    /**
     * Segment {@code s}'s field on the state {@code (X_c..., (xi_j + room_j) / scale..., T / T_in)}, with its slopes
     * ({@code room.length} the gas steps that march; {@code evaluations[0]} counts each call of the field). The march's
     * variable is the segment's share of its time, 0 to 1: the field is the time derivative times {@code tau}.
     *
     * <p>Its slopes are exact by the shares and the extents ({@code d a_k / d X_c = w_c Y_ck} below full conversion, 0 at and
     * above it; {@code d a_k / d G_j = nu_jk scale}; the rates' own slopes, {@link Rates#slopes}): a forward difference there
     * steps far past a trace amount (hydrogen at 1e-11 of the gas against a step of 1e-6) and gives a wrong slope, so the
     * Newton misses its tolerance (batch 2026-11-23-cracking-still-pipe). By the temperature the column is one forward
     * difference of the whole field, the march's own step: it carries the Arrhenius terms, {@code K_c(T)} and the gas volume,
     * and no trace amount stands in it.</p>
     */
    static StiffMarch.Sloped field(Feed feed, double inlet, double cp, Segment s, double scale, double[] room, long[] evaluations) {
        int n = feed.size(), g = room.length, m = n + g + 1, last = m - 1;
        var table = feed.table();
        double[] w = feed.w();
        int[] reactants = feed.reactants();
        double[] heat = new double[n];
        for (int i = 0; i < n; i++) heat[i] = table.heatPerKg(reactants[i]);
        var gas = feed.gas();
        double[] a0 = g > 0 ? gas.amounts() : new double[0], h = g > 0 ? gas.heat() : new double[0];
        double[][] nu = g > 0 ? gas.nu() : new double[0][], made = g > 0 ? gas.made() : new double[0][];
        int species = a0.length;
        double tau = s.seconds(), power = s.power();
        // The field's scratch, and the slopes' own (the temperature difference overwrites the field's).
        double[] amounts = new double[species], rates = new double[g];
        double[] at = new double[species], change = new double[species], atRates = new double[g], shifted = new double[m], moved = new double[m];
        double[][] rateSlopes = new double[g][species];
        return new StiffMarch.Sloped() {
            @Override public void apply(double[] z, double[] out) {
                evaluations[0]++;
                double t = z[last] * inlet;
                if (!(t > 0) || !Double.isFinite(t)) { java.util.Arrays.fill(out, Double.NaN); return; }
                double taken = 0;
                for (int i = 0; i < n; i++) {
                    double r = w[i] > 0 ? table.rate(reactants[i], t) * (1 - z[i]) : 0;
                    out[i] = tau * r;
                    taken += w[i] * heat[i] * r;
                }
                if (g > 0) {
                    System.arraycopy(a0, 0, amounts, 0, species);
                    for (int i = 0; i < n; i++) { double x = w[i] * Math.min(1, z[i]); if (x > 0) for (int k = 0; k < species; k++) amounts[k] += x * made[i][k]; }
                    for (int j = 0; j < g; j++) {
                        double xi = z[n + j] * scale - room[j];
                        for (int k = 0; k < species; k++) amounts[k] += nu[j][k] * xi;
                    }
                    gas.rates().apply(amounts, gas.inert(), t, gas.pascal(), rates);
                    for (int j = 0; j < g; j++) { out[n + j] = tau * rates[j] / scale; taken += rates[j] * h[j]; }
                }
                out[last] = tau * (power - taken) / (cp * inlet);
            }

            @Override public void slopes(double[] z, double[] f, double[] jacobian) {
                java.util.Arrays.fill(jacobian, 0);
                double t = z[last] * inlet;
                if (!(t > 0) || !Double.isFinite(t)) { java.util.Arrays.fill(jacobian, Double.NaN); return; }
                double c = tau / (cp * inlet);
                for (int i = 0; i < n; i++) {
                    double k = w[i] > 0 ? table.rate(reactants[i], t) : 0;
                    jacobian[i * m + i] = -tau * k;
                    jacobian[last * m + i] += c * w[i] * heat[i] * k;
                }
                if (g > 0) {
                    System.arraycopy(a0, 0, at, 0, species);
                    for (int i = 0; i < n; i++) { double x = w[i] * Math.min(1, z[i]); if (x > 0) for (int k = 0; k < species; k++) at[k] += x * made[i][k]; }
                    for (int j = 0; j < g; j++) {
                        double xi = z[n + j] * scale - room[j];
                        for (int k = 0; k < species; k++) at[k] += nu[j][k] * xi;
                    }
                    gas.rates().slopes(at, gas.inert(), t, gas.pascal(), atRates, rateSlopes);
                    for (int col = 0; col < n + g; col++) {
                        // d a_k / d z_col: a share's yield below full conversion (the right-hand slope at 0), a step's change.
                        if (col < n) {
                            if (!(w[col] > 0) || !(z[col] < 1)) continue;
                            for (int k = 0; k < species; k++) change[k] = w[col] * made[col][k];
                        } else for (int k = 0; k < species; k++) change[k] = nu[col - n][k] * scale;
                        for (int j = 0; j < g; j++) {
                            double slope = 0;
                            for (int k = 0; k < species; k++) slope += rateSlopes[j][k] * change[k];
                            jacobian[(n + j) * m + col] += tau * slope / scale;
                            jacobian[last * m + col] -= c * h[j] * slope;
                        }
                    }
                }
                // The temperature column: one forward difference of the whole field, the march's own step at scale 1.
                double e = Math.max(1e-11, Math.abs(z[last]) * 1e-6);
                System.arraycopy(z, 0, shifted, 0, m); shifted[last] += e;
                apply(shifted, moved);
                for (int i = 0; i < m; i++) jacobian[i * m + last] = (moved[i] - f[i]) / e;
            }
        };
    }

    /** A fired coil's pass at the wall heat {@code wall} J/kg, even over {@code seconds} (S1). */
    public static Result fired(Feed feed, double inlet, double cp, double seconds, double wall) {
        return run(feed, inlet, cp, List.of(new Segment(seconds, seconds > 0 ? wall / seconds : 0)));
    }

    /**
     * A fired coil held at its set point: its wall heat {@code wall} (J per kg of stream), the pass at it, whether the duty
     * caps it, the secant's rounds (each a pass), the steps every round's march tried and the field evaluations of every
     * round's march.
     */
    public record Held(double wall, Result pass, boolean capped, int rounds, int steps, long evaluations) {}

    /**
     * The wall heat that holds a fired coil's set point, and the pass at it: {@code Q = D - q(Q)} (the coil's demand, S2),
     * {@code D = h_set - h_in} J/kg, at most {@code cap} J/kg (the duty at its limit over the mass flow; infinite for none).
     * A secant on {@code Q} from {@code Q_0 = D} and {@code Q_1 = D - q(Q_0)}; a round whose pass does not complete ends it
     * with no result. {@code D} at or below 0 fires nothing: the pass at no wall heat. So does a stream whose own reactions heat it past the set point: a coil never cools.
     */
    public static Held hold(Feed feed, double inlet, double cp, double seconds, double demand, double cap) {
        if (!(demand > 0) || !(cap > 0)) { var none = fired(feed, inlet, cp, seconds, 0); return new Held(0, none, false, 1, none.steps(), none.evaluations()); }
        double scale = Math.max(demand, cp), q0 = Math.min(demand, cap);
        var r0 = fired(feed, inlet, cp, seconds, q0);
        int steps = r0.steps();
        long evaluations = r0.evaluations();
        if (!r0.complete()) return new Held(q0, r0, false, 1, steps, evaluations);
        double g0 = q0 - demand + r0.heat();
        if (q0 == cap && g0 <= 0) return new Held(q0, r0, true, 1, steps, evaluations);
        if (Math.abs(g0) <= HOLD_TOLERANCE * scale) return new Held(q0, r0, false, 1, steps, evaluations);
        double q1 = Math.min(cap, Math.max(0, demand - r0.heat()));
        int rounds = 1;
        while (true) {
            var r1 = fired(feed, inlet, cp, seconds, q1);
            rounds++; steps += r1.steps(); evaluations += r1.evaluations();
            if (!r1.complete()) return new Held(q1, r1, false, rounds, steps, evaluations);
            double g1 = q1 - demand + r1.heat();
            if (q1 == cap && g1 <= 0) return new Held(q1, r1, true, rounds, steps, evaluations);
            if (q1 == 0 && g1 >= 0) return new Held(0, r1, false, rounds, steps, evaluations);
            if (Math.abs(g1) <= HOLD_TOLERANCE * scale || rounds >= ROUNDS || g1 == g0) return new Held(q1, r1, false, rounds, steps, evaluations);
            double next = Math.min(cap, Math.max(0, q1 - g1 * (q1 - q0) / (g1 - g0)));
            q0 = q1; g0 = g1; q1 = next;
        }
    }
}
