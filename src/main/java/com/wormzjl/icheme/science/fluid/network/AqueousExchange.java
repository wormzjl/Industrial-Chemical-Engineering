package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.aqueous.AqueousLaw;
import com.wormzjl.icheme.science.aqueous.AqueousPlan;
import com.wormzjl.icheme.science.aqueous.AqueousState;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.solver.SparseNewton;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.ToDoubleFunction;

/**
 * The water chemistry of one holdup (batch 2026-12-25-amine-absorption, UNIFIED_AQUEOUS_A2_DESIGN.md): how what it holds of each
 * acid and base stands as its molecule, as ions a tag counts, and bound to an amine, by the one law ({@link AqueousLaw}) with
 * each molecule at its fugacity over all the holdup's phases. The world's vessel ({@link #vessel}) and a sheet's
 * ({@link #answer}) take the same answer.
 *
 * <p>Water, an acid gas and a base are solved together. Ions carry no heat of their own: their move is booked with the
 * difference of two flashes at the holdup's temperature and pressure. A gas bound to an amine is a compound whose enthalpy holds the
 * heat of absorption: the holdup keeps its energy and its temperature follows, so its answer is taken at the temperature it ends at.</p>
 *
 * <p>Where no answer is found (the law does not converge, the water would hold more than {@link #MOST_IONS}, or a vessel closes on no part of its move), the
 * holdup keeps its split until it is asked again, is counted, and is never held: one rule, with an amine or without. An amine on a list that lacks its compound with a gas the holdup
 * holds takes no part, and what it has bound stays.</p>
 */
public final class AqueousExchange {
    /** The change of a home, over the larger of its amounts, below which a holdup that binds a gas keeps every bit; and over the largest total. */
    static final double STEADY = 1e-6, TRACE = 1e-12;
    /** Mol of ions of one sign per kg of water, past which the water is not read: the strong ions, the tags' and one for each bound compound. */
    public static final double MOST_IONS = 100;
    /** The share of its bases above which a gas all molecular, or all ions, makes a vessel pending. */
    private static final double PENDING = 1e-6;
    /** The share of the larger amounts an amount may round below 0 by. */
    private static final double ROUNDING = 1e-12;
    /** The part of the first temperature move its answer is closed to. */
    private static final double CLOSED = 1e-4;
    private static final int TRIALS = 30;
    /** The least share of an answer's move a vessel takes at one start, after six halvings. */
    static final double LEAST_SHARE = 1. / 64;

    private static final ThreadLocal<Water> WORK = ThreadLocal.withInitial(Water::new);

    private AqueousExchange() {}

    /** A holdup's state at a temperature, on other amounts, at its pressure and with its solids. */
    @FunctionalInterface
    public interface Flash {
        FluidThermodynamics.State at(double kelvin, double[] amounts);
    }

    /**
     * A holdup's new split. {@code amounts}, mol on the list; {@code kg} its tags, null where it states none and gets none; {@code toTags} and
     * {@code toBound} the two moves on the list, each null for none; {@code boundFirst} whether the gas an amine gives back is what the tags
     * take. {@code state}: the state at the holdup's temperature and pressure on the new amounts; null where a gas binds, whose
     * holdup closes at its energy plus {@code energy}, the tags' part.
     */
    public record Answer(double[] amounts, double[][] kg, double[] toTags, double[] toBound, boolean boundFirst, FluidThermodynamics.State state, double energy, double pH) {}

    /** What a holdup has of each master, mol: the whole, the part its tag counts and the part bound to each amine. It grows to the largest plan it met. */
    private static final class Stock {
        AqueousPlan plan;
        int n;
        double[] molecule = {}, tagged = {}, bound = {}, total = {};
        /** Of the tagged ions what stands on another carrier than the water, where the closure puts them all. */
        double[] astray = {};
        /** An amine that takes no part: nothing of it is read or written. */
        boolean[] aside = {};
        double greatest;

        void clear(AqueousPlan of) {
            plan = of;
            n = of.size();
            if (total.length < n) { molecule = new double[n]; tagged = new double[n]; bound = new double[n * n]; total = new double[n]; astray = new double[n]; aside = new boolean[n]; }
            Arrays.fill(molecule, 0); Arrays.fill(tagged, 0); Arrays.fill(bound, 0); Arrays.fill(astray, 0); Arrays.fill(aside, false);
        }

        void read(AqueousPlan of, TagModel tags, double[] moles, TagSet held) {
            clear(of);
            for (int m = 0; m < n; m++) molecule[m] = moles[plan.compound(m)];
            for (int m : plan.tagged()) {
                tagged[m] = kilograms(tags, moles, held, plan.tag(m)) / plan.molarMass(m);
                if (held != null) for (int c = 0; c < held.carriers(); c++) if (c != tags.water()) astray[m] += Math.abs(held.get(plan.tag(m), c)) / plan.molarMass(m);
            }
            for (int g = 0; g < n; g++) for (int a = 0; a < n; a++) if (plan.bound(g, a) >= 0) bound[g * n + a] = moles[plan.bound(g, a)];
            sum();
            boolean out = false;
            for (int a = 0; a < n; a++) out |= aside[a] = plan.lacks(total, a);
            if (!out) return;
            for (int a = 0; a < n; a++) if (aside[a]) { molecule[a] = 0; for (int g = 0; g < n; g++) bound[g * n + a] = 0; }
            sum();
        }

        void sum() {
            greatest = 0;
            for (int m = 0; m < n; m++) {
                double sum = molecule[m] + tagged[m];
                for (int k = 0; k < n; k++) sum += bound[m * n + k] + bound[k * n + m];
                total[m] = sum;
                greatest = Math.max(greatest, Math.abs(sum));
            }
        }

        boolean binds() {
            for (int k = 0; k < n * n; k++) if (bound[k] > 0) return true;
            return false;
        }
    }

    /**
     * Mol of the ions of one sign, the larger sum: {@code anions} and {@code cations} that do not react, those the tags count, and one of each
     * sign for a bound compound ({@code [gas * masters + amine]}).
     */
    public static double ions(AqueousPlan plan, double[] tagged, double[] bound, double anions, double cations) {
        int n = plan.size();
        for (int m : plan.tagged()) if (plan.base(m)) cations += Math.abs(tagged[m]); else anions += Math.abs(tagged[m]);
        for (int k = 0; k < n * n; k++) { anions += bound[k]; cations += bound[k]; }
        return Math.max(anions, cations);
    }

    private static double kilograms(TagModel tags, double[] moles, TagSet held, int tag) {
        double kg = 0;
        for (int c = 0; c < moles.length; c++) kg += held != null ? held.get(tag, c) : tags.profileAt(tag, c) * moles[c] * tags.molarMassAt(c);
        return kg;
    }

    /** The charge of the ions that do not react, on the water, mol, into {@code out}: the anions' first, then the cations'. */
    private static void strong(AqueousPlan plan, TagModel tags, double[] moles, TagSet held, double[] out) {
        out[0] = out[1] = 0;
        int water = tags.water();
        for (int i = 0; i < plan.strongIons(); i++) {
            int t = plan.strongTag(i);
            double kg = held != null ? held.get(t, water) : tags.profileAt(t, water) * moles[water] * tags.molarMassAt(water);
            if (kg > 0) out[plan.strongCharge(i) > 0 ? 1 : 0] += kg / plan.strongMolarMass(i);
        }
    }

    /** Whether the holdup's amounts ask for a solve: ions, bound gas or a debt, a base with an acid, one that ionises alone, or ions that do not react beside any. */
    private static boolean asks(Stock s, double[] strong) {
        boolean any = false, acid = false, base = false;
        for (int m = 0; m < s.n; m++) {
            if (s.tagged[m] != 0 && (s.tagged[m] > 0 || s.molecule[m] > 0)) return true;
            if (!(s.total[m] > 0)) continue;
            if (s.plan.ionises(m)) return true;
            any = true; acid |= !s.plan.base(m); base |= s.plan.base(m);
        }
        if (s.binds()) return true;
        return acid && base || any && strong[0] + strong[1] > 0;
    }

    /** One holdup and what the law is asked of it: a thread's workspace, so that a holdup nothing asks of allocates nothing. */
    private static final class Water {
        final AqueousState law = new AqueousState();
        Stock stock = new Stock(), found = new Stock(), trial = new Stock();
        final double[] strong = new double[2];
        double[] totals = {}, capacities = {}, perMole = {}, heat = {};
        /** Mol of each amine that stand in no water: its vapour and what an oil dissolved, which take up no gas. */
        double[] outside = {};
        /** The free water, kg, the last answer's pH and the energy of the holdup's own flash (not a number until it is made). */
        double water, pH, start;
        /** Whether gas binds, or stands bound; whether the last question had no answer; whether the last answer lies outside the data; whether the holdup was asked; whether {@link #found} is its answer. */
        boolean binding, refused, extrapolated, asked, answered;

        void load(FluidThermodynamics model, TagModel tags, double[] moles, TagSet held, FluidThermodynamics.State state) {
            var plan = tags.aqueous();
            stock.read(plan, tags, moles, held);
            strong(plan, tags, moles, held, strong);
            water = SoluteExchange.freeWater(model, state);
            binding = water > 0 && (plan.binding(stock.total) || stock.binds());
            refused = asked = answered = false;
            start = Double.NaN;
            unread();
        }

        /** There is no answer to read a pH of. */
        void unread() { pH = Double.NaN; extrapolated = false; }

        /** The way from the holdup's homes to those found, by {@code share}. */
        Stock between(double share) {
            var out = trial;
            out.clear(stock.plan);
            for (int m = 0; m < stock.n; m++) {
                out.molecule[m] = stock.molecule[m] + share * (found.molecule[m] - stock.molecule[m]);
                out.tagged[m] = stock.tagged[m] + share * (found.tagged[m] - stock.tagged[m]);
            }
            for (int k = 0; k < stock.n * stock.n; k++) out.bound[k] = stock.bound[k] + share * (found.bound[k] - stock.bound[k]);
            out.sum();
            return out;
        }

        /** Whether an ion stands in a holdup without free water: each returns to its molecule, into {@link #found}, and bound gas stays. */
        boolean dries() {
            int n = stock.n;
            found.clear(stock.plan);
            for (int m = 0; m < n; m++) {
                double whole = stock.molecule[m] + stock.tagged[m];
                if (whole > 0) found.molecule[m] = whole; else found.tagged[m] = whole;
            }
            System.arraycopy(stock.bound, 0, found.bound, 0, n * n);
            found.sum();
            return moved(stock, found, false, false);
        }

        /**
         * Whether a home of what {@link #load} read moves past the floor, with the new split in {@link #found}: without free water every ion returns
         * to its molecule and bound gas stays; else by one solve and no flash.
         */
        boolean moves(FluidThermodynamics model, FluidThermodynamics.State state, Approach approach) {
            asked = asks(stock, strong);
            if (!asked) return false;
            if (!(water > 0)) return dries();
            read(model, state);
            if (!solve(state.temperature(), water)) { refused = true; return false; }
            // On the first solve, before any flash: a steady holdup solved again keeps every bit.
            if (!moved(stock, found, binding, true)) return false;
            if (approach != null && approach.ahead(this) && !(solve(state.temperature(), water) && moved(stock, found, binding, true))) {
                approach.plain(this);
                solve(state.temperature(), water);
            }
            return true;
        }

        /** Reads in {@code state} each molecule's fugacity per mole, and of an amine what stands outside the water. */
        void read(FluidThermodynamics model, FluidThermodynamics.State state) {
            int n = stock.n;
            if (totals.length < n) { totals = new double[n]; capacities = new double[n]; perMole = new double[n]; outside = new double[n]; heat = new double[n * n]; }
            var liquid = state.amountsView(state.slot(FluidThermodynamics.AQUEOUS));
            for (int m = 0; m < n; m++) {
                perMole[m] = outside[m] = 0;
                if (!(stock.total[m] > 0)) continue;
                if (stock.plan.binder(m)) outside[m] = Math.max(0, stock.molecule[m] - liquid[stock.plan.compound(m)]);
                else perMole[m] = SoluteExchange.fugacityPerMole(model, state, stock.plan.compound(m));
            }
        }

        /** The split at {@code kelvin} in {@code w} kg of water, into {@link #found}; false, with the last answer kept, where there is none. */
        boolean solve(double kelvin, double w) {
            int n = stock.n;
            var plan = stock.plan;
            for (int m = 0; m < n; m++) {
                // A debt has nothing to ionise: the law takes none of it.
                totals[m] = Math.max(0, stock.total[m] - outside[m]) / w;
                capacities[m] = totals[m] > 0 ? plan.capacity(m, perMole[m], w, kelvin) : AqueousLaw.IN_WATER;
                if (Double.isNaN(capacities[m]) || Double.isInfinite(capacities[m])) return false;
            }
            SolverDiagnostics.count(SolverDiagnostics.speciations);
            AqueousLaw.solve(plan, kelvin, totals, capacities, strong[0] / w, strong[1] / w, law);
            if (!law.converged) return false;
            var out = trial;
            out.clear(plan);
            for (int m = 0; m < n; m++) {
                double whole = stock.total[m];
                if (!(whole > 0)) { out.tagged[m] = whole; continue; }
                out.molecule[m] = law.molecular(m) * w + outside[m];
                if (plan.tag(m) >= 0) out.tagged[m] = law.tagged(m) * w;
                for (int a = 0; a < n; a++) if (plan.bound(m, a) >= 0) out.bound[m * n + a] = law.bound(m, a) * w;
            }
            // The homes add up to the whole: the largest one takes the rounding, so a trace keeps its digits.
            for (int m = 0; m < n; m++) {
                if (!(stock.total[m] > 0)) continue;
                double sum = 0, most = Math.max(out.molecule[m], out.tagged[m]);
                int place = -1;
                for (int k = 0; k < n; k++) {
                    double as = out.bound[m * n + k];
                    sum += as + out.bound[k * n + m];
                    if (as > most) { most = as; place = k; }
                }
                double off = stock.total[m] - (out.molecule[m] + out.tagged[m] + sum);
                // What an amine lacks is always its own compound's: a bound compound counts for two masters.
                if (plan.binder(m) || place < 0 && out.molecule[m] >= out.tagged[m]) out.molecule[m] += off;
                else if (place < 0) out.tagged[m] += off;
                else { out.bound[m * n + place] += off; out.molecule[place] -= off; }
            }
            if (ions(plan, out.tagged, out.bound, strong[0], strong[1]) > MOST_IONS * w) return false;
            out.sum();
            trial = found; found = out; pH = law.pH; extrapolated = law.outsideRange;
            return true;
        }
    }

    /**
     * The way of a holdup to its rest through repeated answers, each on the one before: a sheet's drum has no next interval. At a fixed pressure
     * the fugacity of a mole of gas follows the amount of the gas phase, so near a bubble point each answer leaves up to nine tenths of the last
     * move. From the third answer on the fugacities per mole it is taken at go ahead of those read, by the secant over the last two
     * (Anderson's of depth one, in their logarithms). Whether the holdup rests is always asked at those read.
     */
    public static final class Approach {
        /** The most one answer goes ahead, in ln of a fugacity. */
        private static final double MOST_AHEAD = 1;
        private double[] used, off, read;
        /** Whether the last question had no answer. */
        private boolean refused;

        public boolean refused() { return refused; }

        /** Sets the fugacities the next answer is taken at in {@code w}; whether they differ from those read. */
        private boolean ahead(Water w) {
            int n = w.stock.n;
            var now = new double[n];
            for (int m = 0; m < n; m++) now[m] = w.perMole[m] > 0 ? DeterministicMath.log(w.perMole[m]) : 0;
            double[] last = off, before = read, next = now.clone();
            boolean ahead = false;
            off = null;
            if (used != null) {
                off = less(now, used);
                if (last != null) {
                    double along = 0, square = 0, size = 0, old = 0;
                    for (int m = 0; m < n; m++) { double d = off[m] - last[m]; along += off[m] * d; square += d * d; size += off[m] * off[m]; old += last[m] * last[m]; }
                    if (square > 0 && size < old) for (int m = 0; m < n; m++) {
                        double step = Math.clamp(-along / square * (now[m] - before[m]), -MOST_AHEAD, MOST_AHEAD);
                        if (step != 0) { next[m] += step; w.perMole[m] *= DeterministicMath.exp(step); ahead = true; }
                    }
                }
            }
            read = now; used = next;
            return ahead;
        }

        /** Takes the answer at the fugacities read after all. */
        private void plain(Water w) {
            for (int m = 0; m < w.stock.n; m++) if (w.perMole[m] > 0) w.perMole[m] = DeterministicMath.exp(read[m]);
            used = read;
        }
    }

    /**
     * The split of a holdup of {@code moles} and tags {@code held} (null: their defaults) in {@code state}, or null where nothing moves or no answer is
     * found. {@code energy} is what the holdup keeps while gas binds: its internal energy, or a stream's enthalpy. Without free water every ion returns
     * to its molecule and bound gas stays. {@code approach}: null for a world's vessel, whose next start asks again.
     */
    public static Answer answer(FluidThermodynamics model, TagModel tags, double[] moles, TagSet held, FluidThermodynamics.State state, Flash flash,
                                ToDoubleFunction<FluidThermodynamics.State> energy, Approach approach) {
        if (tags.aqueous() == null) return null;
        var water = WORK.get();
        var answer = split(water, model, tags, moles, held, state, flash, energy, approach);
        if (approach != null) approach.refused = water.refused;
        return answer;
    }

    private static Answer split(Water water, FluidThermodynamics model, TagModel tags, double[] moles, TagSet held, FluidThermodynamics.State state, Flash flash,
                                ToDoubleFunction<FluidThermodynamics.State> energy, Approach approach) {
        water.load(model, tags, moles, held, state);
        if (!water.moves(model, state, approach)) return water.refused ? none() : null;
        water.answered = true;
        if (water.binding) warm(water, moles, state, flash, energy);
        var stock = water.stock;
        var whole = made(water, 1, tags, moles, held, state, flash, energy);
        if (water.binding || !(water.water > 0) || approach != null) return whole;
        boolean again = false;
        for (int m = 0; m < stock.n; m++) again |= Math.abs(water.found.molecule[m] - stock.molecule[m]) > SoluteExchange.SECOND_SOLVE * Math.abs(stock.total[m]);
        if (!again) return whole;
        double left = SoluteExchange.freeWater(model, whole.state());
        // An answer that boils the last water off, or leaves too little for the law, stands as it is: the next start reads what the vessel closed to.
        if (!(left > 0)) { water.unread(); return whole; }
        water.read(model, whole.state());
        if (!water.solve(state.temperature(), left)) return whole;
        return moved(stock, water.found, false, true) ? made(water, 1, tags, moles, held, state, flash, energy) : null;
    }

    private static Answer none() {
        SolverDiagnostics.count(SolverDiagnostics.aqueousSkips);
        WORK.get().refused = true;
        WORK.get().unread();
        return null;
    }

    /**
     * Sets the answer of a holdup that binds gas to its end temperature. That is the root of {@code T + sum q d(T') / C = T'}, with {@code q} the heat that a
     * mole of a gas binding to an amine frees and {@code C} the holdup's heat capacity, both of flashes at its state, and {@code d(T')} what the law
     * binds at T': binding heats the water, and a warmer one holds less, so an answer at the first temperature overshoots and the next
     * would take it back. Near boiling C holds the latent heat of the water a kelvin boils off, which a rigid vessel does not boil: the
     * correction then fades, and the next answers take the rest. Both only set how far one answer goes: a holdup on its balance stays,
     * whatever they are, so where one of those flashes has no answer the answer stands without the correction. The fugacities per mole are those of the
     * start, and what the ions' heat adds waits for the next.
     */
    private static void warm(Water water, double[] moles, FluidThermodynamics.State state, Flash flash, ToDoubleFunction<FluidThermodynamics.State> energy) {
        var plan = water.stock.plan;
        var stock = water.stock;
        int n = stock.n;
        double t = state.temperature(), first = 0;
        double w = water.water;
        var kelvin = water.heat;
        Arrays.fill(kelvin, 0);
        try {
            water.start = energy.applyAsDouble(flash.at(t, moles));
            double capacity = Double.NaN, kept = water.start;
            // What leaves an amine goes first: another gas may need the amine it frees.
            var trial = moles.clone();
            for (boolean leaves : new boolean[] {true, false}) for (int g = 0; g < n; g++) for (int a = 0; a < n; a++) {
                int c = plan.bound(g, a), k = g * n + a;
                double d = c < 0 ? 0 : water.found.bound[k] - stock.bound[k];
                if (d == 0 || d < 0 != leaves) continue;
                // As much of it as the amounts can make: a gas that comes back from its ions is not there yet.
                double made = leaves ? Math.max(d, -trial[c]) : Math.min(d, Math.min(trial[plan.compound(g)], trial[plan.compound(a)]));
                if (made == 0) continue;
                if (Double.isNaN(capacity)) capacity = energy.applyAsDouble(flash.at(t + 1, moles)) - water.start;
                trial[c] += made; trial[plan.compound(g)] -= made; trial[plan.compound(a)] -= made;
                for (int i : new int[] {c, plan.compound(g), plan.compound(a)}) trial[i] = Math.max(0, trial[i]);
                double after = energy.applyAsDouble(flash.at(t, trial));
                kelvin[k] = capacity > 0 ? (kept - after) / capacity / made : 0;
                first += kelvin[k] * d;
                kept = after;
            }
        } catch (SparseNewton.Nonconvergence | IllegalArgumentException unestimated) {
            return;
        }
        // The root lies between no move of the temperature and the first answer's; a trial keeps within half and twice the holdup's own. The
        // secant (Illinois); each residual is the move an answer makes less the one it was taken at. A trial the law has no answer at is
        // halved toward the side that has; the last answer found stands. However small the move, it is closed: left alone it overshoots by up to
        // half and grows from start to start, and a vessel then never rests.
        double a = 0, fa = first, b = Math.clamp(first, -.5 * t, t), before = 0, last = 0;
        boolean far = false;
        for (int pass = 0; pass < TRIALS && Math.abs(first) > ROUNDING * t; pass++) {
            if (!water.solve(t + b, w)) { if (far) break; b *= .5; continue; }
            double fb = -b;
            for (int k = 0; k < n * n; k++) fb += kelvin[k] * (water.found.bound[k] - stock.bound[k]);
            if (Math.abs(fb) <= CLOSED * Math.abs(first) || !far && fb > 0 == first > 0) break;
            double x = b, fx = fb;
            // On the same side as the last answer, that one gives way and the far end counts half; else the last answer is the far end.
            if (far) { if (fb > 0 != last > 0) { a = before; fa = last; } else fa *= .5; }
            far = true; before = x; last = fx;
            b = x - fx * (x - a) / (fx - fa);
        }
    }

    /**
     * The holdup moved by {@code share} of the way to the answer found: every total is kept and no home falls below 0, as none does at either end. A flash without
     * an answer is thrown on.
     */
    private static Answer made(Water water, double share, TagModel tags, double[] moles, TagSet held, FluidThermodynamics.State state, Flash flash,
                               ToDoubleFunction<FluidThermodynamics.State> energy) {
        var stock = water.stock;
        var to = share < 1 ? water.between(share) : water.found;
        double t = state.temperature(), pH = share < 1 ? Double.NaN : water.pH;
        double[] amounts = amounts(stock, to, moles);
        if (amounts == null) throw new IllegalArgumentException("A home of the water's answer falls below 0");
        if (!water.binding) return new Answer(amounts, tags(tags, moles, held, to, water.water > 0), less(amounts, moles), null, false, flash.at(t, amounts), 0, pH);
        double[] toTags = ions(stock, to, moles.length), toBound = new double[moles.length];
        for (int c = 0; c < toBound.length; c++) toBound[c] = amounts[c] - moles[c] - (toTags == null ? 0 : toTags[c]);
        boolean boundFirst = false;
        double heat = 0;
        if (toTags != null) {
            boundFirst = !covers(moles, toTags) && covers(moles, toBound);
            double[] from = moles.clone(), end = new double[from.length];
            // Neither move alone need be there whole, where the tags give one gas and take another: what is short is lent to both flashes.
            for (int c = 0; c < from.length; c++) { if (boundFirst) from[c] = Math.max(0, from[c] + toBound[c]); from[c] = Math.max(from[c], -toTags[c]); end[c] = Math.max(0, from[c] + toTags[c]); }
            heat = energy.applyAsDouble(flash.at(t, end)) - (Arrays.equals(from, moles) && !Double.isNaN(water.start) ? water.start : energy.applyAsDouble(flash.at(t, from)));
        }
        double[][] kg = held == null && toTags == null ? null : tags(tags, moles, held, to, true);
        return new Answer(amounts, kg, toTags, toBound, boundFirst, null, heat, pH);
    }

    private static double[] less(double[] a, double[] b) {
        var out = new double[a.length];
        for (int c = 0; c < out.length; c++) out[c] = a[c] - b[c];
        return out;
    }

    private static boolean covers(double[] moles, double[] change) {
        for (int c = 0; c < moles.length; c++) if (moles[c] + change[c] < -ROUNDING * Math.max(moles[c], Math.abs(change[c]))) return false;
        return true;
    }

    /** Whether a home moves past the floor, or ions of more than it stand on another carrier than the free water: a molecule by {@link SoluteExchange#THRESHOLD} of its total, or where gas binds a tag or a bound compound by {@link #STEADY} of its amount. */
    private static boolean moved(Stock from, Stock to, boolean binding, boolean wet) {
        for (int m = 0; m < from.n; m++) {
            if (from.aside[m]) continue;
            if (wet && from.astray[m] > (binding ? Math.max(STEADY * Math.abs(from.tagged[m]), TRACE * from.greatest) : SoluteExchange.THRESHOLD * Math.abs(from.total[m]))) return true;
            if (binding ? off(from.tagged[m], to.tagged[m], from.greatest) : Math.abs(to.molecule[m] - from.molecule[m]) > SoluteExchange.THRESHOLD * Math.abs(from.total[m])) return true;
        }
        if (binding) for (int k = 0; k < from.n * from.n; k++) if (off(from.bound[k], to.bound[k], from.greatest)) return true;
        return false;
    }

    private static boolean off(double from, double to, double greatest) {
        return Math.abs(to - from) > Math.max(STEADY * Math.max(Math.abs(from), Math.abs(to)), TRACE * greatest);
    }

    /** {@code moles} with the split {@code to}; null where an amount would fall below 0 by more than rounding: a clamp would make what it cuts off. */
    private static double[] amounts(Stock from, Stock to, double[] moles) {
        var plan = from.plan;
        var out = moles.clone();
        for (int m = 0; m < from.n; m++) {
            if (from.aside[m]) continue;
            double left = to.molecule[m];
            if (left < -ROUNDING * from.greatest) return null;
            out[plan.compound(m)] = Math.max(0, left);
            for (int a = 0; a < from.n; a++) if (plan.bound(m, a) >= 0 && !from.aside[a]) out[plan.bound(m, a)] = to.bound[m * from.n + a];
        }
        return out;
    }

    /** The compounds' change as their ions come and go, on a list of {@code size}: 0 where ions only find the water; null where no tag moves. */
    private static double[] ions(Stock from, Stock to, int size) {
        double[] out = null;
        for (int m : from.plan.tagged()) {
            double d = from.tagged[m] - to.tagged[m];
            if (d == 0 && from.astray[m] == 0) continue;
            if (out == null) out = new double[size];
            out[from.plan.compound(m)] = d;
        }
        return out;
    }

    /**
     * The tags of a holdup split as {@code to}: the ions on the water. A debt stays the account's, on the water where the holdup holds free water,
     * else on its carriers in proportion.
     */
    private static double[][] tags(TagModel tags, double[] moles, TagSet held, Stock to, boolean wet) {
        var plan = to.plan;
        var kg = held != null ? held.kg() : tags.defaults(moles).kg();
        for (int m : plan.tagged()) {
            var row = kg[plan.tag(m)];
            double now = to.tagged[m] * plan.molarMass(m), sum = 0;
            for (double v : row) sum += v;
            if (now < 0 && !wet && sum != 0) { for (int c = 0; c < row.length; c++) row[c] *= now / sum; continue; }
            Arrays.fill(row, 0);
            row[tags.water()] = now;
        }
        return kg;
    }

    /**
     * Vessel {@code node}'s water chemistry at an interval's start, or null where it keeps every bit: two {@code AQUEOUS} transfers of the one answer,
     * molecules to tags with their energy and molecules with free amine to bound compounds at 0 J, each only where it moves something. A
     * rigid vessel closes at its volume; one that is not and binds gas keeps its internal energy, so the ambient's work on its changed
     * volume, 3 to 4 % of the heat of absorption, is not applied. A move whose flash or closure has no answer is a rejected trial: half of it is tried, down to
     * {@link #LEAST_SHARE}, then the vessel keeps its split. {@code readings[i]}: its water by the last solve, whether that moved anything or not,
     * none where nothing was asked, where there was no answer and where a part of one was taken; and whether it was asked, keeps its split and still shows itself off its
     * balance ({@link #pending}).
     */
    static SoluteExchange.Exchanged vessel(PassiveNetwork.Reservoir node, FluidThermodynamics model, TagModel tags, Runnable checkpoint, WaterReadings.Reading[] readings, int i) {
        var exchanged = vessel(node, model, tags, checkpoint);
        var water = WORK.get();
        readings[i] = WaterReadings.Reading.of(water.pH, water.extrapolated, exchanged == null && water.asked && shows(water));
        return exchanged;
    }

    static SoluteExchange.Exchanged vessel(PassiveNetwork.Reservoir node, FluidThermodynamics model, TagModel tags, Runnable checkpoint) {
        var inventory = node.inventory();
        var moles = inventory.molesView();
        var state = node.state();
        Flash flash = (kelvin, amounts) -> {
            var at = model.flashTP(kelvin, state.pressure(), amounts, checkpoint);
            return state.solids().empty() ? at : at.withSolids(state.solids());
        };
        var water = WORK.get();
        for (double share = 1; share >= LEAST_SHARE; share *= .5) try {
            var answer = share == 1 ? answer(model, tags, moles, inventory.tags(), state, flash, FluidThermodynamics.State::internalEnergy, null)
                    : made(water, share, tags, moles, inventory.tags(), state, flash, FluidThermodynamics.State::internalEnergy);
            if (answer == null) return null;
            var exchanged = closed(node, model, tags, answer, flash, checkpoint);
            if (share < 1) water.unread();
            return exchanged;
        } catch (SparseNewton.Nonconvergence | IllegalArgumentException unanswered) {
            // A thermo hold is an IllegalArgumentException too: the split the vessel has is a state, whatever the moved stock's would be.
            if (!water.answered) break;
        }
        none();
        return null;
    }

    /** Vessel {@code node} with {@code answer}, closed at its volume and energy. */
    private static SoluteExchange.Exchanged closed(PassiveNetwork.Reservoir node, FluidThermodynamics model, TagModel tags, Answer answer, Flash flash, Runnable checkpoint) {
        var inventory = node.inventory();
        var state = node.state();
        if (answer.state() != null) {
            double energy = answer.state().internalEnergy() - flash.at(state.temperature(), inventory.molesView()).internalEnergy();
            var held = inventory.with(answer.amounts(), inventory.internalEnergy() + energy, inventory.solids()).withTags(tags.set(answer.kg()));
            return new SoluteExchange.Exchanged(new PassiveNetwork.Reservoir(node.id(), node.elevation(), SoluteExchange.stated(model, state, held, answer.state(), checkpoint), node.kind(), held),
                    List.of(booked(node.id(), answer.toTags(), energy)));
        }
        var held = inventory.with(answer.amounts(), inventory.internalEnergy() + answer.energy(), inventory.solids());
        if (answer.kg() != null) held = held.withTags(tags.set(answer.kg()));
        var closed = InventoryEquilibrium.solve(model, state, held, Double.NaN, checkpoint);
        var parts = new ArrayList<ConservativeTransport.BoundaryTransfer>();
        if (answer.toTags() != null) parts.add(booked(node.id(), answer.toTags(), answer.energy()));
        if (tags.aqueous().binds(answer.toBound())) parts.add(answer.boundFirst() ? 0 : parts.size(), booked(node.id(), answer.toBound(), 0));
        return new SoluteExchange.Exchanged(new PassiveNetwork.Reservoir(node.id(), node.elevation(), closed, node.kind(), held), parts);
    }

    private static ConservativeTransport.BoundaryTransfer booked(long node, double[] change, double energy) {
        return new ConservativeTransport.BoundaryTransfer(node, change, energy, SolidInventory.EMPTY, 0, ConservativeTransport.BoundaryTransfer.Kind.AQUEOUS);
    }

    /**
     * Whether vessel {@code node}'s water shows itself off its balance and no interval has asked it: ions off the water, or in a vessel without any; or a weak acid
     * beside a base that is all molecule, or all ions and bound gas, or one that ionises alone and is all molecule, which no balance is. What the last interval's
     * start asked and could not or need not move is its outcome, kept with the node ({@link WaterReadings.Reading#kept}): it is asked again where the
     * next interval starts, and until then nothing is due. A vessel an interval has exchanged holds both homes, so a certified one is judged by its
     * interval's own exchange and drift. No flash and no solve: a certificate asks on the server thread.
     */
    static boolean pending(PassiveNetwork.Reservoir node, FluidThermodynamics model, TagModel tags) {
        if (node.water().kept()) return false;
        var water = WORK.get();
        water.load(model, tags, node.inventory().molesView(), node.inventory().tags(), node.state());
        return asks(water.stock, water.strong) && shows(water);
    }

    private static boolean shows(Water water) {
        var stock = water.stock;
        var plan = stock.plan;
        if (!(water.water > 0)) return water.dries();
        for (int m : plan.tagged()) if (stock.astray[m] > 0) return true;
        double bases = water.strong[1], free = water.strong[1];
        for (int m = 0; m < stock.n; m++) if (plan.base(m) && stock.total[m] > 0) { bases += stock.total[m]; free += stock.molecule[m]; }
        for (int m = 0; m < stock.n; m++) {
            if (plan.base(m) || !(stock.total[m] > 0)) continue;
            boolean whole = stock.tagged[m] == 0 && none(stock, m);
            // A strong acid that is all ions stands on its balance.
            if (whole && plan.ionises(m) || free > PENDING * bases && stock.total[m] > PENDING * bases && (whole || stock.molecule[m] == 0 && !plan.strong(m))) return true;
        }
        return false;
    }

    private static boolean none(Stock stock, int gas) {
        for (int a = 0; a < stock.n; a++) if (stock.bound[gas * stock.n + a] != 0) return false;
        return true;
    }
}
