package com.wormzjl.icheme.science.aqueous;

import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.thermo.water.Iapws97Region1;
import com.wormzjl.icheme.science.thermo.water.WagnerPruss;
import java.util.Arrays;

/**
 * The equilibrium of a water with the acids and bases it holds (batch 2026-12-25-amine-absorption,
 * UNIFIED_AQUEOUS_MODEL_PLAN.md section 2): Deshmukh and Mather's model for any set of {@link AqueousRecords}, picked by an
 * {@link AqueousPlan}. Its reference is {@code tools/amine-absorption/aqueous-law.mjs}.
 *
 * <p>Units: mol per kg of water, Pa, K. A species has the activity {@code K a_w^w prod(a_M^nu) / a_H^p}; each master the balance
 * {@code T = c a + sum nu m}; the charges and the strong ions sum to 0. Activity coefficients: extended Debye-Hückel plus pair
 * terms, {@code ln g_i = -2.303 A z^2 sqrt(I) / (1 + B a_i sqrt(I)) + 2 sum_j beta_ij m_j}; water's activity is its mole
 * fraction.</p>
 *
 * <p>The capacity {@code c}, mol of the molecule per kg of water at the activity 1, is the link to the other phases. On a tray
 * the molecule stands in the water alone, {@link #IN_WATER}: {@code c = 1/g}, or 0 for a strong acid. In a vessel a gas is in
 * every phase: {@code c = H / (F W)} with its Henry constant, its fugacity per mole in the vessel and the kg of water
 * ({@link AqueousPlan#capacity}).</p>
 *
 * <p>The solve. For given activity coefficients and hydrogen ion {@code h = m(H+)} each part of the plan gives its molalities by
 * its {@link AqueousPlan.Algebra}. The charge balance is solved as {@code ln(positive / negative) = 0}, nearly linear in
 * {@code ln h}: Newton with the analytic slope inside a kept bracket, a step that leaves it replaced by the bracket's middle.
 * The outer passes repeat the activity coefficients until no molality moves by {@link #TOLERANCE}. Each coefficient takes a
 * whole step until it swings: where a pass would take it back by {@code r} of the distance before, more than {@link #SWING}, its
 * step is divided by {@code 1 + r}, which ends a steady swing at once and is half for an even one; where it goes on the same way
 * the step grows again. An acid whose gas stands over little water needs it: its molality goes as {@code 1 / g}, and above 4 mol/kg a
 * whole step passes the answer by more than it was off.</p>
 */
public final class AqueousLaw {
    /** A capacity that says the molecule stands in the water alone; any value below 0 does. */
    public static final double IN_WATER = -1;
    /** The largest relative change of a molality between two passes at which a solve has converged. */
    static final double TOLERANCE = 1e-13;
    /** The cap on the activity passes; the swing, of the move before, that shortens a coefficient's step; its least step, of a whole one. */
    static final int PASSES = 200;
    private static final double SWING = .5, LEAST_PACE = .05;
    public static final double ATMOSPHERE = 101_325;

    /** Newton's cap and the step in ln h below which its next iterate is exact to rounding (the error falls as its square). */
    private static final int ROOT_STEPS = 100;
    private static final double LAST_STEP = 1e-9;
    /** The bracket and the start of the hydrogen ion's molality. */
    private static final double H_LOW = 1e-18, H_HIGH = 1e4, H_START = 1e-9;
    /** The caps of the inner solves and of a step's halvings; the longest step in the logarithm of a free amount. */
    private static final int INNER_STEPS = 100, HALVINGS = 60;
    private static final double LONGEST_STEP = 8;
    /** The relative step after which a hub's next iterate is exact to rounding: the error is below its square. */
    private static final double LAST_INNER_STEP = 1e-8;
    private static final double WATER_KG_PER_MOL = .0180153;
    /** Water's triple point, critical temperature (K) and critical pressure (Pa) of the Wagner-Pruss equation. */
    private static final double TRIPLE_POINT = 273.16, CRITICAL_KELVIN = 647.096, CRITICAL_PASCAL = 22.064e6;

    private AqueousLaw() {}

    /**
     * The equilibrium at {@code kelvin} into {@code state}. Allocates nothing once the plan has met the set of masters present
     * and the state a plan as large. Refuses only an input that is negative or not finite; a temperature outside the data
     * extrapolates.
     *
     * @param totals by the plan's masters: the total in all forms, mol per kg of water; 0 for one that is absent
     * @param capacities by the plan's masters: the capacity of the molecule, below 0 for {@link #IN_WATER}, not read where the
     *        total is 0; null for all in water
     * @param strongAnion the charge of the anions that do not react, mol per kg of water; {@code strongCation} the cations'
     */
    public static void solve(AqueousPlan plan, double kelvin, double[] totals, double[] capacities, double strongAnion, double strongCation, AqueousState state) {
        if (!(kelvin > 0) || Double.isInfinite(kelvin)) throw new IllegalArgumentException("kelvin: must be finite and above 0, got " + kelvin);
        requireAmount("strong anion", strongAnion); requireAmount("strong cation", strongCation);
        state.fit(plan);
        int n = plan.size(), mask = 0;
        boolean above = false;
        for (int m = 0; m < n; m++) {
            double total = totals[m];
            if (!(total >= 0) || Double.isInfinite(total)) throw new IllegalArgumentException(plan.master(m) + ": must be finite and not negative, got " + total);
            if (total > 0 && capacities != null && !(capacities[m] < Double.POSITIVE_INFINITY)) throw new IllegalArgumentException(plan.master(m) + ": capacity must be finite, got " + capacities[m]);
            double cap = plan.masters.get(m).pairCap();
            if (total > 0) mask |= 1 << m;
            state.total[m] = total > 0 ? total : 0;
            state.scale[m] = total > cap ? cap / total : 1;
            above |= total > cap;
            state.free[m] = 0; state.masterActivity[m] = 0;
        }
        var active = plan.active(mask);
        state.outsideRange = above || kelvin < active.minimumKelvin || kelvin > active.maximumKelvin;
        state.strong = strongCation - strongAnion;

        double logKelvin = DeterministicMath.log(kelvin);
        for (int k = 0; k < plan.constants.length; k++) state.logConstant[k] = plan.constants[k].logarithm(kelvin, logKelvin);
        for (int i : active.species) {
            double sum = 0;
            for (int k = 0; k < plan.constant[i].length; k++) sum += plan.power[i][k] * state.logConstant[plan.constant[i][k]];
            state.logProduct[i] = sum;
        }
        // Debye-Hückel's A and B from water's density (g/cm3) and dielectric constant.
        double root = Math.sqrt(waterDensity(kelvin, state.water)), et = dielectric(kelvin) * kelvin, rootEt = Math.sqrt(et);
        double debyeA = 1.8248e6 * root / (et * rootEt), debyeB = 50.29 * root / rootEt;

        int places = plan.places();
        double[] m = state.molality, ln = state.logActivity, next = state.next, last = state.last, pace = state.pace, off = state.off;
        for (int s = 0; s < places; s++) { m[s] = 0; ln[s] = 0; next[s] = 0; last[s] = 0; pace[s] = 1; off[s] = 0; }
        double logWater = 0, h = H_START;
        state.passes = 0; state.evaluations = 0; state.innerSteps = 0; state.converged = false;
        while (state.passes < PASSES) {
            state.passes++;
            for (int i : active.species) {
                double sum = state.logProduct[i] + plan.waters[i] * logWater - plan.protons[i] * ln[plan.hydrogen] - ln[n + i];
                for (int k = 0; k < plan.member[i].length; k++) sum += plan.count[i][k] * ln[plan.member[i][k]];
                state.factor[i] = DeterministicMath.exp(sum);
            }
            for (int j : active.masters) {
                boolean dissolves = plan.masters.get(j).dissolves();
                double given = capacities == null ? IN_WATER : capacities[j];
                state.capacity[j] = given < 0 ? dissolves ? 1 : 0 : dissolves ? given * DeterministicMath.exp(ln[j]) : given;
            }
            h = root(plan, active, h, state);

            double moved = 0;
            for (int j : active.masters) m[j] = plan.masters.get(j).dissolves() ? state.free[j] : 0;
            for (int s = 0; s < places; s++) {
                if (m[s] != 0) moved = Math.max(moved, Math.abs(m[s] - last[s]) / m[s]);
                last[s] = m[s];
            }
            double nextWater = activities(plan, active, debyeA, debyeB, strongAnion + strongCation, state);
            if (Double.isNaN(moved) || moved < TOLERANCE) {
                state.converged = moved < TOLERANCE && state.closed;
                logWater = nextWater;
                for (int s = 0; s < places; s++) ln[s] = next[s];
                break;
            }
            for (int s = 0; s < places; s++) {
                double now = next[s] - ln[s], swing = off[s] == 0 ? 0 : now / off[s];
                // A coefficient's next distance is 1 - pace (1 - slope) of this one: the pace that would have ended it here.
                if (swing < -SWING) pace[s] = Math.max(pace[s] / (1 - swing), LEAST_PACE);
                else if (swing > 0) pace[s] = Math.min(pace[s] / Math.max(1 - swing, .5), 1);
                off[s] = now;
                ln[s] += pace[s] * now;
            }
            logWater = nextWater;
        }
        for (int i : active.species) state.outsideRange |= m[n + i] > plan.species.get(i).pairRange();

        for (int s = 0; s < places; s++) state.activity[s] = DeterministicMath.exp(ln[s]);
        state.waterActivity = DeterministicMath.exp(logWater);
        state.pH = -DeterministicMath.log10(state.activity[plan.hydrogen] * m[plan.hydrogen]);
        for (int j = 0; j < n; j++) {
            double activity = state.masterActivity[j] = state.free[j] * state.activity[j];
            state.pressure[j] = !plan.masters.get(j).dissolves() ? activity * ATMOSPHERE
                    : plan.henry[j] < 0 ? 0 : activity * DeterministicMath.exp(state.logConstant[plan.henry[j]]);
        }
        homes(plan, active, strongCation, state);
    }

    private static void requireAmount(String name, double value) {
        if (!(value >= 0) || Double.isInfinite(value)) throw new IllegalArgumentException(name + ": must be finite and not negative, got " + value);
    }

    /**
     * The hydrogen ion's molality that balances the charges at the state's factors, from {@code h}; leaves the molalities at it,
     * and whether they are closed: not where the balance lies outside the bracket.
     */
    private static double root(AqueousPlan plan, AqueousPlan.Active active, double h, AqueousState state) {
        double low = H_LOW, high = H_HIGH;
        state.closed = true;
        for (int i = 0; i < ROOT_STEPS; i++) {
            double value = charge(plan, active, h, state);
            if (value == 0) return h;
            if (value > 0) high = h; else low = h;
            double move = -value / state.chargeSlope, trial = h * DeterministicMath.exp(move);
            if (Math.abs(move) < LAST_STEP) {
                charge(plan, active, trial, state);
                return trial;
            }
            h = trial > low && trial < high ? trial : Math.sqrt(low * high);
        }
        charge(plan, active, h, state);
        state.closed = false;
        return h;
    }

    /**
     * {@code ln(positive / negative)} of the charge balance at the hydrogen ion's molality {@code h}, whose sign rises with
     * {@code h}; fills the free amounts, the species' molalities and the slope in ln h.
     *
     * <p>The balance is counted from each total's main form (its level, the charge a mole of the master has there): the totals'
     * charges in those forms and the strong ions add up first, and every other form enters with its difference from them. Where
     * a strong ion equals a total (sodium with bisulfide, chloride with a protonated amine) the large numbers then cancel
     * exactly.</p>
     */
    private static double charge(AqueousPlan plan, AqueousPlan.Active active, double h, AqueousState state) {
        state.evaluations++;
        double[] r = state.ratio, m = state.molality, free = state.free, slope = state.slope, level = state.level;
        int n = plan.size();
        for (int i : active.species) r[i] = switch (plan.protons[i]) {
            case 1 -> state.factor[i] / h;
            case -1 -> state.factor[i] * h;
            case 2 -> state.factor[i] / (h * h);
            default -> state.factor[i] * DeterministicMath.pow(h, -plan.protons[i]);
        };
        for (var part : active.parts) switch (part.algebra()) {
            case ALONE -> alone(plan, part, state);
            case PAIR, STAR -> star(plan, part, state);
            case GENERAL -> general(plan, part, state);
        }
        for (int i : active.species) {
            double v = r[i];
            for (int k = 0; k < plan.member[i].length; k++) for (int c = 0; c < plan.count[i][k]; c++) v *= free[plan.member[i][k]];
            m[n + i] = v;
        }

        double net = state.strong;
        for (var part : active.parts) for (int k = 0; k < part.masters().length; k++) {
            int j = part.masters()[k];
            double most = state.capacity[j] * free[j];
            level[j] = 0;
            for (int i : part.own()[k]) {
                int count = plan.count[i][0];
                if (count * m[n + i] > most) { most = count * m[n + i]; level[j] = (double) plan.charge[n + i] / count; }
            }
            net += level[j] * state.total[j];
        }
        double positive = Math.max(net, 0), negative = Math.max(-net, 0), positiveSlope = 0, negativeSlope = 0;
        for (int j : active.masters) {
            double held = level[j] * state.capacity[j] * free[j];
            if (held < 0) { positive -= held; positiveSlope -= held * slope[j]; }
            else { negative += held; negativeSlope += held * slope[j]; }
        }
        for (int i : active.species) {
            double each = plan.charge[n + i], change = -plan.protons[i];
            for (int k = 0; k < plan.member[i].length; k++) {
                each -= plan.count[i][k] * level[plan.member[i][k]];
                change += plan.count[i][k] * slope[plan.member[i][k]];
            }
            double held = each * m[n + i];
            if (held > 0) { positive += held; positiveSlope += held * change; }
            else { negative -= held; negativeSlope -= held * change; }
        }
        state.chargeSlope = positiveSlope / positive - negativeSlope / negative;
        return DeterministicMath.log(positive / negative);
    }

    /** One master: {@code f (c + sum r) = T}. */
    private static void alone(AqueousPlan plan, AqueousPlan.Part part, AqueousState state) {
        int j = part.masters()[0];
        double sum = state.capacity[j], protons = 0;
        for (int i : part.own()[0]) { sum += state.ratio[i]; protons += plan.protons[i] * state.ratio[i]; }
        state.free[j] = state.total[j] / sum;
        state.slope[j] = protons / sum;
    }

    /**
     * A hub {@code x} with its leaves. A leaf's balance gives {@code f = T / (a + q x)}, {@code a} the sum of its own forms and
     * {@code q} of its links to the hub; the hub's is {@code x c + sum q x f = X}. With one leaf that is
     * {@code a q f^2 + (a c + q (X - T)) f - c T = 0}. The slopes in ln h follow from the balances' derivatives.
     */
    private static void star(AqueousPlan plan, AqueousPlan.Part part, AqueousState state) {
        int hub = part.masters()[0], leaves = part.masters().length;
        double[] a = state.own, q = state.link, aP = state.ownProtons, qP = state.linkProtons, free = state.free, r = state.ratio;
        for (int k = 0; k < leaves; k++) {
            a[k] = state.capacity[part.masters()[k]]; aP[k] = 0; q[k] = 0; qP[k] = 0;
            for (int i : part.own()[k]) { a[k] += r[i]; aP[k] += plan.protons[i] * r[i]; }
            for (int i : part.links()[k]) { q[k] += r[i]; qP[k] += plan.protons[i] * r[i]; }
        }
        double c = a[0], whole = state.total[hub];
        if (leaves == 2) {
            int leaf = part.masters()[1];
            double total = state.total[leaf], b = a[1] * c + q[1] * (whole - total), root = Math.sqrt(b * b + 4 * a[1] * q[1] * total * c);
            // The form of the positive root that subtracts nothing.
            free[leaf] = b >= 0 ? 2 * total * c / (b + root) : (root - b) / (2 * a[1] * q[1]);
            free[hub] = whole / (c + q[1] * free[leaf]);
        } else {
            double x = free[hub] = hub(part, whole, free[hub], state);
            for (int k = 1; k < leaves; k++) free[part.masters()[k]] = state.total[part.masters()[k]] / (a[k] + q[k] * x);
        }
        // The balances' derivatives: an arrow, whose leaves go first. Every sum is of terms of one sign.
        double x = free[hub], down = c * x, side = aP[0] * x;
        for (int k = 1; k < leaves; k++) {
            double f = free[part.masters()[k]], own = a[k] * f, link = q[k] * f * x, share = link / (own + link);
            down += share * own;
            side += qP[k] * f * x - share * (aP[k] * f + qP[k] * f * x);
        }
        state.slope[hub] = side / down;
        for (int k = 1; k < leaves; k++) {
            double f = free[part.masters()[k]], own = a[k] * f, link = q[k] * f * x;
            state.slope[part.masters()[k]] = (aP[k] * f + qP[k] * f * x - link * state.slope[hub]) / (own + link);
        }
    }

    /**
     * The hub's free amount from {@code start}, the last hydrogen ion's (0 for none). Its balance rises and is concave: a
     * tangent's root never lies above the root, so Newton's steps rise to it from the better of the tangents at 0 and at the start.
     */
    private static double hub(AqueousPlan.Part part, double whole, double start, AqueousState state) {
        double high = whole / state.own[0], from = start > 0 ? start : high;
        double x = tangent(part, whole, 0, state);
        if (from < Double.POSITIVE_INFINITY) x = Math.max(x, tangent(part, whole, from, state));
        x = Math.min(x, high);
        for (int i = 0; i < INNER_STEPS; i++) {
            double next = tangent(part, whole, x, state);
            if (!(next > x)) return x;
            if (next - x < LAST_INNER_STEP * x) return next;
            x = next;
        }
        return x;
    }

    /** The root of the tangent to the hub's balance at {@code x}. */
    private static double tangent(AqueousPlan.Part part, double whole, double x, AqueousState state) {
        state.innerSteps++;
        double value = x * state.own[0] - whole, slope = state.own[0];
        for (int k = 1; k < part.masters().length; k++) {
            double sum = state.own[k] + state.link[k] * x, link = state.link[k] * state.total[part.masters()[k]] / sum;
            value += link * x;
            slope += link * state.own[k] / sum;
        }
        return x - value / slope;
    }

    /**
     * Any part: Newton in the logarithms of the free amounts. The balances {@code c f + sum nu m - T} are the gradient of a
     * convex function, whose second derivative is {@code diag(c f) + sum m nu nu^T}: a step descends, and is halved until the
     * slope along it is no longer clearly upward.
     */
    private static void general(AqueousPlan plan, AqueousPlan.Part part, AqueousState state) {
        int[] masters = part.masters();
        int n = masters.length;
        double[] at = state.trial, step = state.step, free = state.free;
        for (int k = 0; k < n; k++) {
            int j = masters[k];
            state.local[j] = k;
            if (free[j] > 0) continue;
            double sum = state.capacity[j];
            for (int i : part.own()[k]) if (plan.count[i][0] == 1) sum += state.ratio[i];
            free[j] = sum > 0 ? state.total[j] / sum : state.total[j];
        }
        balances(plan, part, free, state);
        double before = Double.POSITIVE_INFINITY;
        for (int i = 0; i < INNER_STEPS; i++) {
            double upward = 0, longest = 0;
            for (int k = 0; k < n; k++) step[k] = -state.gradient[k];
            eliminate(n, state.matrix, step);
            for (int k = 0; k < n; k++) { upward += state.gradient[k] * step[k]; longest = Math.max(longest, Math.abs(step[k])); }
            // The error falls as the step's square; a small step that no longer falls has met rounding.
            boolean end = longest < LAST_STEP || longest < 1e-5 && longest > .5 * before;
            before = longest;
            double share = Math.min(1, LONGEST_STEP / longest);
            for (int halving = 0; ; halving++) {
                for (int k = 0; k < n; k++) at[masters[k]] = free[masters[k]] * DeterministicMath.exp(share * step[k]);
                balances(plan, part, at, state);
                double there = 0;
                for (int k = 0; k < n; k++) there += state.gradient[k] * step[k];
                if (end || there <= .5 * Math.abs(upward) || halving == HALVINGS) break;
                share *= .5;
            }
            for (int j : masters) free[j] = at[j];
            if (end) break;
        }
        // The slopes in ln h: the same matrix on the species' protons.
        Arrays.fill(step, 0, n, 0);
        for (int i : part.species()) {
            double held = state.ratio[i];
            for (int k = 0; k < plan.member[i].length; k++) for (int c = 0; c < plan.count[i][k]; c++) held *= free[plan.member[i][k]];
            for (int k = 0; k < plan.member[i].length; k++) step[state.local[plan.member[i][k]]] += plan.count[i][k] * plan.protons[i] * held;
        }
        eliminate(n, state.matrix, step);
        for (int k = 0; k < n; k++) state.slope[masters[k]] = step[k];
    }

    /** The part's balances and their second derivatives at the free amounts {@code at} into the state's gradient and matrix. */
    private static void balances(AqueousPlan plan, AqueousPlan.Part part, double[] at, AqueousState state) {
        state.innerSteps++;
        int n = part.masters().length;
        double[] g = state.gradient, matrix = state.matrix;
        Arrays.fill(matrix, 0, n * n, 0);
        for (int k = 0; k < n; k++) {
            int j = part.masters()[k];
            double held = state.capacity[j] * at[j];
            g[k] = held - state.total[j];
            matrix[k * n + k] = held;
        }
        for (int i : part.species()) {
            int[] member = plan.member[i], count = plan.count[i];
            double held = state.ratio[i];
            for (int k = 0; k < member.length; k++) for (int c = 0; c < count[k]; c++) held *= at[member[k]];
            for (int k = 0; k < member.length; k++) {
                int row = state.local[member[k]];
                g[row] += count[k] * held;
                for (int l = 0; l < member.length; l++) matrix[row * n + state.local[member[l]]] += count[k] * count[l] * held;
            }
        }
    }

    /** Solves the symmetric positive system of {@code matrix}, which it uses up, on {@code x}. */
    private static void eliminate(int n, double[] matrix, double[] x) {
        for (int a = 0; a < n; a++) for (int b = a + 1; b < n; b++) {
            double f = matrix[b * n + a] / matrix[a * n + a];
            if (f == 0) continue;
            for (int k = a + 1; k < n; k++) matrix[b * n + k] -= f * matrix[a * n + k];
            x[b] -= f * x[a];
        }
        for (int a = n - 1; a >= 0; a--) {
            for (int k = a + 1; k < n; k++) x[a] -= matrix[a * n + k] * x[k];
            x[a] /= matrix[a * n + a];
        }
    }

    /** The logarithms of the activity coefficients at the state's molalities into its {@code next}, and the ionic strength; returns the logarithm of water's activity. */
    private static double activities(AqueousPlan plan, AqueousPlan.Active active, double debyeA, double debyeB, double strongIons, AqueousState state) {
        double[] m = state.molality, next = state.next;
        double ionic = .5 * strongIons, solutes = strongIons;
        int n = plan.size();
        for (int j : active.masters) { solutes += m[j]; next[j] = 0; }
        for (int i : active.species) { int z = plan.charge[n + i]; ionic += .5 * m[n + i] * (z * z); solutes += m[n + i]; }
        state.ionicStrength = ionic;
        double root = Math.sqrt(ionic);
        for (int i : active.species) {
            int z = plan.charge[n + i];
            next[n + i] = -2.303 * debyeA * (z * z) * root / (1 + debyeB * plan.size[n + i] * root);
        }
        for (int k = 0; k < active.first.length; k++) {
            int i = active.first[k], j = active.second[k];
            double scale = 1;
            if (active.firstCap[k] >= 0) scale = state.scale[active.firstCap[k]];
            if (active.secondCap[k] >= 0) scale = Math.min(scale, state.scale[active.secondCap[k]]);
            next[i] += active.twiceBeta[k] * (scale * m[j]);
            if (i != j) next[j] += active.twiceBeta[k] * (scale * m[i]);
        }
        return -DeterministicMath.log(1 + WATER_KG_PER_MOL * solutes);
    }

    /**
     * Where the masters are kept (plan section 2.5). An ion of a gas and an amine that bind stands in their compound. A gas's other
     * anions are shared over the cations by charge: an amine's part to its compound with the gas, the rest to the gas's tag. Anions
     * beyond the cations stand with the hydrogen ion, as the acid itself, and count as its molecule: so an amine's compounds never
     * hold more than the amine. A master without a tag keeps the ions no compound holds in its own compound.
     */
    private static void homes(AqueousPlan plan, AqueousPlan.Active active, double strongCation, AqueousState state) {
        int n = plan.size();
        double[] m = state.molality, molecular = state.molecular, tagged = state.tagged, bound = state.bound, cations = state.own, shared = state.link;
        Arrays.fill(bound, 0, n * n, 0);
        for (int j = 0; j < n; j++) { molecular[j] = 0; tagged[j] = 0; cations[j] = 0; shared[j] = 0; }
        double others = strongCation;
        for (int i : active.species) {
            int[] member = plan.member[i];
            double held = m[n + i];
            int z = plan.charge[n + i];
            if (z > 0) {
                if (member.length == 1 && plan.binder[member[0]]) cations[member[0]] += z * held;
                else if (member.length > 0) others += z * held;
            }
            for (int k = 0; k < member.length; k++) {
                int j = member[k], amine = -1;
                if (plan.binder[j]) continue;
                for (int l : member) if (l != j && plan.binds(j, l)) amine = l;
                double amount = plan.count[i][k] * held;
                if (amine >= 0) bound[j * n + amine] += amount;
                else if (z < 0 && plan.shares[j]) shared[j] += amount;
                else tagged[j] += amount;
            }
        }
        double pairing = others, anions = 0;
        for (int j : active.masters) { pairing += cations[j]; anions += shared[j]; }
        double whole = Math.max(pairing, anions);
        for (int j : active.masters) {
            molecular[j] += state.capacity[j] * state.free[j];
            if (!(shared[j] > 0)) continue;
            double rest = others;
            for (int a : active.masters) {
                if (plan.binds(j, a)) bound[j * n + a] += shared[j] * (cations[a] / whole);
                else rest += cations[a];
            }
            tagged[j] += shared[j] * (rest / whole);
            molecular[j] += shared[j] * ((whole - pairing) / whole);
        }
        for (int a : active.masters) if (plan.binder[a]) {
            double held = state.total[a];
            for (int j : active.masters) held -= bound[j * n + a];
            molecular[a] = Math.max(held, 0);
        }
        for (int j : active.masters) if (plan.masters.get(j).ionTag() == null) { molecular[j] += tagged[j]; tagged[j] = 0; }
    }

    /**
     * The saturated liquid's density, g/cm3: the water module's Region 1 at the Wagner-Pruss pressure, continued below the
     * triple point and held above Region 1's 623.15 K, where water has all but reached its critical point.
     */
    static double waterDensity(double kelvin, Iapws97Region1.Liquid water) {
        double liquid = Math.min(kelvin, Iapws97Region1.MAXIMUM_TEMPERATURE), saturated = Math.max(liquid, TRIPLE_POINT);
        // The Wagner-Pruss coefficients of the catalog's water record.
        double pressure = CRITICAL_PASCAL * DeterministicMath.exp(CRITICAL_KELVIN / saturated * WagnerPruss.polynomial(
                -7.85951783, 1.84408259, -11.7866497, 22.6807411, -15.9618719, 1.80122502, 1 - saturated / CRITICAL_KELVIN));
        Iapws97Region1.liquid(TRIPLE_POINT, liquid, pressure, water);
        return 1e-3 / water.specificVolume();
    }

    /**
     * Water's dielectric constant: Akerlof and Oshry, J. Am. Chem. Soc. 72 (1950) 2844, the source Edwards 1978 names. Held
     * above 623.15 K, as the density: the polynomial falls through 0 near 700 K.
     */
    private static double dielectric(double kelvin) {
        double t = Math.min(kelvin, Iapws97Region1.MAXIMUM_TEMPERATURE);
        return 5321 / t + 233.76 - .9297 * t + .1417e-2 * t * t - .8292e-6 * t * t * t;
    }
}
