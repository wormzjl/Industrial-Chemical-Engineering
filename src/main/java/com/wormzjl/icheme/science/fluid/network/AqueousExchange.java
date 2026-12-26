package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.aqueous.AqueousLaw;
import com.wormzjl.icheme.science.aqueous.AqueousPlan;
import com.wormzjl.icheme.science.aqueous.AqueousState;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.solver.SparseNewton;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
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
 * <p>Where no answer is found (the law does not converge, or the water would hold more than {@link #MOST_IONS}), the holdup keeps
 * its split until it is asked again, is counted, and is never held.</p>
 */
public final class AqueousExchange {
    /** The change of a home, over the larger of its amounts, below which a holdup that binds a gas keeps every bit; and over the largest total. */
    static final double STEADY = 1e-6, TRACE = 1e-12;
    /** Mol of ions per kg of water, of all tags and bound compounds, past which the water is not read. */
    public static final double MOST_IONS = 100;
    /** The share of its bases above which a gas all molecular, or all ions, makes a vessel pending. */
    private static final double PENDING = 1e-6;
    /** The share of the larger amounts an amount may round below 0 by. */
    private static final double ROUNDING = 1e-12;
    /** The part of the first temperature move its answer is closed to, and the least move that is closed, K. */
    private static final double CLOSED = 1e-4, LEAST_KELVIN = 1e-3;
    private static final int TRIALS = 30;

    private static final ThreadLocal<AqueousState> LAW = ThreadLocal.withInitial(AqueousState::new);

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

    /** What a holdup has of each master, mol: the whole, the part its tag counts and the part bound to each amine. */
    private static final class Stock {
        final AqueousPlan plan;
        final int n;
        final double[] molecule, tagged, bound, total;
        double greatest;

        Stock(AqueousPlan plan) {
            this.plan = plan;
            n = plan.size();
            molecule = new double[n]; tagged = new double[n]; bound = new double[n * n]; total = new double[n];
        }

        static Stock of(AqueousPlan plan, TagModel tags, double[] moles, TagSet held) {
            var s = new Stock(plan);
            for (int m = 0; m < s.n; m++) s.molecule[m] = moles[plan.compound(m)];
            for (int m : plan.tagged()) s.tagged[m] = kilograms(tags, moles, held, plan.tag(m)) / plan.molarMass(m);
            for (int g = 0; g < s.n; g++) for (int a = 0; a < s.n; a++) if (plan.bound(g, a) >= 0) s.bound[g * s.n + a] = moles[plan.bound(g, a)];
            s.sum();
            return s;
        }

        void sum() {
            for (int m = 0; m < n; m++) {
                double sum = molecule[m] + tagged[m];
                for (int k = 0; k < n; k++) sum += bound[m * n + k] + bound[k * n + m];
                total[m] = sum;
                greatest = Math.max(greatest, Math.abs(sum));
            }
        }

        /** Mol of ions that the tags and the bound compounds count. */
        double ions() {
            double sum = 0;
            for (double v : tagged) sum += Math.abs(v);
            for (double v : bound) sum += v;
            return sum;
        }
    }

    private static double kilograms(TagModel tags, double[] moles, TagSet held, int tag) {
        double kg = 0;
        for (int c = 0; c < moles.length; c++) kg += held != null ? held.get(tag, c) : tags.profileAt(tag, c) * moles[c] * tags.molarMassAt(c);
        return kg;
    }

    /** The charge of the ions that do not react, on the water, mol: the anions' first, then the cations'. */
    private static double[] strong(AqueousPlan plan, TagModel tags, double[] moles, TagSet held) {
        double[] out = new double[2];
        int water = tags.water();
        for (int i = 0; i < plan.strongIons(); i++) {
            int t = plan.strongTag(i);
            double kg = held != null ? held.get(t, water) : tags.profileAt(t, water) * moles[water] * tags.molarMassAt(water);
            if (kg > 0) out[plan.strongCharge(i) > 0 ? 1 : 0] += kg / plan.strongMolarMass(i);
        }
        return out;
    }

    /** Whether the holdup's amounts ask for a solve: ions, bound gas or a debt, a base with an acid, a strong acid, or ions that do not react beside any. */
    private static boolean asks(Stock s, double[] strong) {
        boolean any = false, acid = false, base = false;
        for (int m = 0; m < s.n; m++) {
            if (s.tagged[m] != 0 && (s.tagged[m] > 0 || s.molecule[m] > 0)) return true;
            if (!(s.total[m] > 0)) continue;
            if (s.plan.strong(m)) return true;
            any = true; acid |= !s.plan.base(m); base |= s.plan.base(m);
        }
        for (double v : s.bound) if (v > 0) return true;
        return acid && base || any && strong[0] + strong[1] > 0;
    }

    /** One holdup: what the law is asked of it. */
    private static final class Water {
        final AqueousPlan plan;
        final Stock stock;
        final double[] strong;
        final AqueousState law = LAW.get();
        final double[] totals, capacities, perMole;
        /** Mol of each amine that stand in no water: its vapour and what an oil dissolved, which take up no gas. */
        final double[] outside;
        /** The last answer. */
        Stock found;
        double pH;

        Water(AqueousPlan plan, Stock stock, double[] strong) {
            this.plan = plan; this.stock = stock; this.strong = strong;
            totals = new double[stock.n]; capacities = new double[stock.n]; perMole = new double[stock.n];
            outside = new double[stock.n];
        }

        /** Reads in {@code state} each molecule's fugacity per mole, and of an amine what stands outside the water. */
        void read(FluidThermodynamics model, FluidThermodynamics.State state) {
            var liquid = state.amountsView(state.slot(FluidThermodynamics.AQUEOUS));
            for (int m = 0; m < stock.n; m++) {
                if (!(stock.total[m] > 0)) continue;
                if (plan.binder(m)) outside[m] = Math.max(0, stock.molecule[m] - liquid[plan.compound(m)]);
                else perMole[m] = SoluteExchange.fugacityPerMole(model, state, plan.compound(m));
            }
        }

        /** The split at {@code kelvin} in {@code w} kg of water, into {@link #found}; false, with the last answer kept, where there is none. */
        boolean solve(double kelvin, double w) {
            int n = stock.n;
            for (int m = 0; m < n; m++) {
                // A debt has nothing to ionise: the law takes none of it.
                totals[m] = Math.max(0, stock.total[m] - outside[m]) / w;
                capacities[m] = totals[m] > 0 ? plan.capacity(m, perMole[m], w, kelvin) : AqueousLaw.IN_WATER;
                if (Double.isNaN(capacities[m]) || Double.isInfinite(capacities[m])) return false;
            }
            SolverDiagnostics.count(SolverDiagnostics.speciations);
            AqueousLaw.solve(plan, kelvin, totals, capacities, strong[0] / w, strong[1] / w, law);
            if (!law.converged) return false;
            var out = new Stock(plan);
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
            if (out.ions() > MOST_IONS * w) return false;
            out.sum();
            found = out; pH = law.pH;
            return true;
        }
    }

    /**
     * The split of a holdup of {@code moles} and tags {@code held} (null: their defaults) in {@code state}, or null where nothing moves or no answer is
     * found: also for a list that lacks the compound of a gas and an amine it holds, whose island grows first. {@code energy} is what the
     * holdup keeps while gas binds: its internal energy, or a stream's enthalpy. Without free water every ion returns to its molecule
     * and bound gas stays.
     */
    public static Answer answer(FluidThermodynamics model, TagModel tags, double[] moles, TagSet held, FluidThermodynamics.State state, Flash flash,
                                ToDoubleFunction<FluidThermodynamics.State> energy) {
        var plan = tags.aqueous();
        if (plan == null) return null;
        var stock = Stock.of(plan, tags, moles, held);
        double[] strong = strong(plan, tags, moles, held);
        if (!asks(stock, strong)) return null;
        double w = SoluteExchange.freeWater(model, state);
        if (!(w > 0)) {
            var dry = new Stock(plan);
            for (int m = 0; m < stock.n; m++) {
                double whole = stock.molecule[m] + stock.tagged[m];
                if (whole > 0) dry.molecule[m] = whole; else dry.tagged[m] = whole;
            }
            System.arraycopy(stock.bound, 0, dry.bound, 0, dry.bound.length);
            dry.sum();
            if (!moved(stock, dry, false)) return null;
            double[] amounts = amounts(stock, dry, moles);
            return new Answer(amounts, tags(tags, moles, held, dry, false), less(amounts, moles), null, false, flash.at(state.temperature(), amounts), 0, Double.NaN);
        }
        if (plan.binding(stock.total, true)) return null;
        boolean binding = plan.binding(stock.total, false);
        var water = new Water(plan, stock, strong);
        water.read(model, state);
        if (!water.solve(state.temperature(), w)) return none();
        // On the first solve, before any flash: a steady holdup solved again keeps every bit.
        if (!moved(stock, water.found, binding)) return null;
        if (binding) return bind(water, tags, moles, held, state, w, flash, energy);
        double[] amounts = amounts(stock, water.found, moles);
        if (amounts == null) return none();
        var restated = flash.at(state.temperature(), amounts);
        boolean again = false;
        for (int m = 0; m < stock.n; m++) again |= Math.abs(water.found.molecule[m] - stock.molecule[m]) > SoluteExchange.SECOND_SOLVE * Math.abs(stock.total[m]);
        if (again) {
            water.read(model, restated);
            double left = SoluteExchange.freeWater(model, restated);
            if (!(left > 0) || !water.solve(state.temperature(), left)) return none();
            if (!moved(stock, water.found, false)) return null;
            amounts = amounts(stock, water.found, moles);
            if (amounts == null) return none();
            restated = flash.at(state.temperature(), amounts);
        }
        return new Answer(amounts, tags(tags, moles, held, water.found, true), less(amounts, moles), null, false, restated, 0, water.pH);
    }

    private static Answer none() {
        SolverDiagnostics.count(SolverDiagnostics.aqueousSkips);
        return null;
    }

    /**
     * The answer of a holdup that binds gas. The end temperature is the root of {@code T + sum q d(T') / C = T'}, with {@code q} the heat that a
     * mole of a gas binding to an amine frees and {@code C} the holdup's heat capacity, both of flashes at its state, and {@code d(T')} what the law
     * binds at T': binding heats the water, and a warmer one holds less, so an answer at the first temperature overshoots and the next
     * would take it back. Near boiling C holds the latent heat of the water a kelvin boils off, which a rigid vessel does not boil: the
     * correction then fades, and the next answers take the rest. Both only set how far one answer goes: a holdup on its balance stays,
     * whatever they are. The fugacities per mole are those of the start, and what the ions' heat adds waits for the next.
     */
    private static Answer bind(Water water, TagModel tags, double[] moles, TagSet held, FluidThermodynamics.State state, double w, Flash flash,
                               ToDoubleFunction<FluidThermodynamics.State> energy) {
        var plan = water.plan;
        var stock = water.stock;
        int n = stock.n;
        double t = state.temperature(), start = energy.applyAsDouble(flash.at(t, moles)), first = 0;
        double[] kelvin = new double[n * n];
        double capacity = Double.NaN, kept = start;
        // What leaves an amine goes first: another gas may need the amine it frees.
        var trial = moles.clone();
        for (boolean leaves : new boolean[] {true, false}) for (int g = 0; g < n; g++) for (int a = 0; a < n; a++) {
            int c = plan.bound(g, a), k = g * n + a;
            double d = c < 0 ? 0 : water.found.bound[k] - stock.bound[k];
            if (d == 0 || d < 0 != leaves) continue;
            // As much of it as the amounts can make: a gas that comes back from its ions is not there yet.
            double made = leaves ? Math.max(d, -trial[c]) : Math.min(d, Math.min(trial[plan.compound(g)], trial[plan.compound(a)]));
            if (made == 0) continue;
            if (Double.isNaN(capacity)) capacity = energy.applyAsDouble(flash.at(t + 1, moles)) - start;
            trial[c] += made; trial[plan.compound(g)] -= made; trial[plan.compound(a)] -= made;
            for (int i : new int[] {c, plan.compound(g), plan.compound(a)}) trial[i] = Math.max(0, trial[i]);
            double after = energy.applyAsDouble(flash.at(t, trial));
            kelvin[k] = capacity > 0 ? (kept - after) / capacity / made : 0;
            first += kelvin[k] * d;
            kept = after;
        }
        // The root lies between no move of the temperature and the first answer's; a trial keeps within half and twice the holdup's own. The
        // secant (Illinois); each residual is the move an answer makes less the one it was taken at. A trial the law has no answer at is
        // halved toward the side that has; the last answer found stands.
        double a = 0, fa = first, b = Math.clamp(first, -.5 * t, t), before = 0, last = 0;
        boolean far = false;
        for (int pass = 0; pass < TRIALS && Math.abs(first) > LEAST_KELVIN; pass++) {
            if (!water.solve(t + b, w)) { if (far) break; b *= .5; continue; }
            double fb = -b;
            for (int k = 0; k < kelvin.length; k++) fb += kelvin[k] * (water.found.bound[k] - stock.bound[k]);
            if (Math.abs(fb) <= CLOSED * Math.abs(first) || !far && fb > 0 == first > 0) break;
            double x = b, fx = fb;
            // On the same side as the last answer, that one gives way and the far end counts half; else the last answer is the far end.
            if (far) { if (fb > 0 != last > 0) { a = before; fa = last; } else fa *= .5; }
            far = true; before = x; last = fx;
            b = x - fx * (x - a) / (fx - fa);
        }
        double[] amounts = amounts(stock, water.found, moles);
        if (amounts == null) return none();
        double[] toTags = ions(stock, water.found, moles.length), toBound = new double[moles.length];
        for (int c = 0; c < toBound.length; c++) toBound[c] = amounts[c] - moles[c] - (toTags == null ? 0 : toTags[c]);
        boolean boundFirst = false;
        double heat = 0;
        if (toTags != null) {
            boundFirst = !covers(moles, toTags) && covers(moles, toBound);
            double[] from = moles.clone(), to = new double[from.length];
            // Neither move alone need be there whole, where the tags give one gas and take another: what is short is lent to both flashes.
            for (int c = 0; c < from.length; c++) { if (boundFirst) from[c] = Math.max(0, from[c] + toBound[c]); from[c] = Math.max(from[c], -toTags[c]); to[c] = Math.max(0, from[c] + toTags[c]); }
            heat = energy.applyAsDouble(flash.at(t, to)) - (Arrays.equals(from, moles) ? start : energy.applyAsDouble(flash.at(t, from)));
        }
        double[][] kg = held == null && toTags == null ? null : tags(tags, moles, held, water.found, true);
        return new Answer(amounts, kg, toTags, toBound, boundFirst, null, heat, water.pH);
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

    /** Whether a home moves past the floor: a molecule by {@link SoluteExchange#THRESHOLD} of its total, or where gas binds a tag or a bound compound by {@link #STEADY} of its amount. */
    private static boolean moved(Stock from, Stock to, boolean binding) {
        for (int m = 0; m < from.n; m++) {
            if (binding ? off(from.tagged[m], to.tagged[m], from.greatest) : Math.abs(to.molecule[m] - from.molecule[m]) > SoluteExchange.THRESHOLD * Math.abs(from.total[m])) return true;
        }
        if (binding) for (int k = 0; k < from.bound.length; k++) if (off(from.bound[k], to.bound[k], from.greatest)) return true;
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
            double left = to.molecule[m];
            if (left < -ROUNDING * from.greatest) return null;
            out[plan.compound(m)] = Math.max(0, left);
            for (int a = 0; a < from.n; a++) if (plan.bound(m, a) >= 0) out[plan.bound(m, a)] = to.bound[m * from.n + a];
        }
        return out;
    }

    /** The compounds' change as their ions come and go, on a list of {@code size}; null where no tag moves. */
    private static double[] ions(Stock from, Stock to, int size) {
        double[] out = null;
        for (int m : from.plan.tagged()) {
            double d = from.tagged[m] - to.tagged[m];
            if (d == 0) continue;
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
     * Vessel {@code node}'s water chemistry at an interval's start, or null where it keeps every bit: two {@code SOLUTE} transfers of the one answer,
     * molecules to tags with their energy and molecules with free amine to bound compounds at 0 J, each only where it moves something. A
     * rigid vessel closes at its volume; one that is not and binds gas keeps its internal energy, so the ambient's work on its changed
     * volume, 3 to 4 % of the heat of absorption, is not applied.
     */
    static SoluteExchange.Exchanged vessel(PassiveNetwork.Reservoir node, FluidThermodynamics model, TagModel tags, Runnable checkpoint) {
        var inventory = node.inventory();
        var moles = inventory.moles();
        var state = node.state();
        Flash flash = (kelvin, amounts) -> {
            var at = model.flashTP(kelvin, state.pressure(), amounts, checkpoint);
            return state.solids().empty() ? at : at.withSolids(state.solids());
        };
        // Where gas binds, a flash or a closure without an answer leaves the vessel as it is, as the law's own does.
        boolean binding = SoluteExchange.freeWater(model, state) > 0 && tags.aqueous().binding(Stock.of(tags.aqueous(), tags, moles, inventory.tags()).total, false);
        if (!binding) {
            var answer = answer(model, tags, moles, inventory.tags(), state, flash, FluidThermodynamics.State::internalEnergy);
            if (answer == null) return null;
            double energy = answer.state().internalEnergy() - flash.at(state.temperature(), moles).internalEnergy();
            var held = inventory.with(answer.amounts(), inventory.internalEnergy() + energy, inventory.solids()).withTags(tags.set(answer.kg()));
            return new SoluteExchange.Exchanged(new PassiveNetwork.Reservoir(node.id(), node.elevation(), SoluteExchange.stated(model, state, held, answer.state(), checkpoint), node.kind(), held),
                    List.of(booked(node.id(), answer.toTags(), energy)));
        }
        try {
            var answer = answer(model, tags, moles, inventory.tags(), state, flash, FluidThermodynamics.State::internalEnergy);
            if (answer == null) return null;
            var held = inventory.with(answer.amounts(), inventory.internalEnergy() + answer.energy(), inventory.solids());
            if (answer.kg() != null) held = held.withTags(tags.set(answer.kg()));
            var closed = InventoryEquilibrium.solve(model, state, held, Double.NaN, checkpoint);
            var parts = new ArrayList<ConservativeTransport.BoundaryTransfer>();
            if (answer.toTags() != null) parts.add(booked(node.id(), answer.toTags(), answer.energy()));
            if (tags.aqueous().binds(answer.toBound())) parts.add(answer.boundFirst() ? 0 : parts.size(), booked(node.id(), answer.toBound(), 0));
            return new SoluteExchange.Exchanged(new PassiveNetwork.Reservoir(node.id(), node.elevation(), closed, node.kind(), held), parts);
        } catch (SparseNewton.Nonconvergence | IllegalArgumentException unanswered) {
            // A flash or the closure of the moved stock has no answer; a thermo hold is an IllegalArgumentException too.
            none();
            return null;
        }
    }

    private static ConservativeTransport.BoundaryTransfer booked(long node, double[] change, double energy) {
        return new ConservativeTransport.BoundaryTransfer(node, change, energy, SolidInventory.EMPTY, 0, ConservativeTransport.BoundaryTransfer.Kind.SOLUTE);
    }

    /**
     * Whether vessel {@code node}'s amounts alone show that its water is off its balance: ions off the water, or in a vessel without any; or a weak
     * acid beside a base that is all molecule, or all ions and bound gas, which no balance is. A vessel an interval has exchanged holds both, so
     * a certified one is judged by its interval's own exchange and drift. No solve of the law and no flash: a certificate asks on the
     * server thread. False for a wet vessel the law gives no answer for: one with a list that lacks a home, or with more ions, or more of both
     * an acid and a base, than {@link #MOST_IONS}; its island must be able to rest.
     */
    static boolean pending(PassiveNetwork.Reservoir node, FluidThermodynamics model, TagModel tags) {
        var plan = tags.aqueous();
        var moles = node.inventory().moles();
        var held = node.inventory().tags();
        double w = SoluteExchange.freeWater(model, node.state());
        int water = tags.water();
        if (!(w > 0)) {
            if (held != null) for (int m : plan.tagged()) for (int c = 0; c < held.carriers(); c++) if (held.get(plan.tag(m), c) != 0) return true;
            return false;
        }
        var stock = Stock.of(plan, tags, moles, held);
        double[] strong = strong(plan, tags, moles, held);
        double acids = strong[0], bases = strong[1], free = strong[1];
        for (int m = 0; m < stock.n; m++) {
            if (!(stock.total[m] > 0)) continue;
            if (plan.base(m)) { bases += stock.total[m]; free += stock.molecule[m]; } else acids += stock.total[m];
        }
        if (stock.ions() > MOST_IONS * w || Math.min(acids, bases) > MOST_IONS * w || plan.binding(stock.total, true)) return false;
        if (held != null) for (int m : plan.tagged()) for (int c = 0; c < held.carriers(); c++) if (c != water && held.get(plan.tag(m), c) != 0) return true;
        if (!(free > PENDING * bases)) return false;
        for (int m = 0; m < stock.n; m++) {
            if (plan.base(m) || plan.strong(m) || !(stock.total[m] > 0)) continue;
            if (stock.total[m] > PENDING * bases && (stock.molecule[m] == 0 || stock.tagged[m] == 0 && none(stock, m))) return true;
        }
        return false;
    }

    private static boolean none(Stock stock, int gas) {
        for (int a = 0; a < stock.n; a++) if (stock.bound[gas * stock.n + a] != 0) return false;
        return true;
    }
}
