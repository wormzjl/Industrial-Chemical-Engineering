package com.wormzjl.icheme.science.plant.column;

import java.util.Optional;
import org.jetbrains.annotations.Nullable;

/**
 * When a running column solves again (batch 2026-10-28-column-operation, plan section 6, bands set by C1): the intensive
 * state it takes has left a band round the table's reference. A throughput change alone never solves (the column's
 * equations are homogeneous in its extensive inputs) except past {@link #THROUGHPUT}, where the trays' pressure drop moves
 * the sump.
 *
 * <p>The table's error against drift is first order (C1 review, section 2): 1 K of feed enthalpy or 0.5 % of composition
 * moves a product by about 1 to 2.5 %. A triggered warm solve costs 0.05 to 0.6 s.
 */
public final class DriftBands {
    /** The feed's composition: the sum of |z - z_ref| over the axis. */
    public static final double COMPOSITION = .005;
    /** The feed's specific enthalpy, in kelvin of its own slope. */
    public static final double ENTHALPY_KELVIN = 1;
    /** A steam inlet's ratio to the feed, relative. */
    public static final double STEAM_RATIO = .02;
    /**
     * A pumparound's duty per mole of feed booked against the one its table was solved at, relative to the larger (batch
     * 2026-11-17-column-cold-feed, L4): a cooler that takes less or more than the table's duty asks a solve nearer what it takes.
     */
    public static final double PUMPAROUND = .05;
    /** The throughput relative to the design rate. */
    public static final double THROUGHPUT = .2;
    /** The closed condenser duty against the solved one, relative. */
    public static final double CLOSURE = .03;
    /** Trace share below which a component the table borrowed a row for does not ask for a solve. */
    public static final double NEW_COMPONENT = 1e-6;

    private DriftBands() {
    }

    /** Why a column solves: the band left, or another cause. */
    public enum Trigger {
        START, SETPOINT, COMPONENT, COMPOSITION, ENTHALPY, STEAM_RATIO, PUMPAROUND, THROUGHPUT, CLOSURE,
        /** An absorber's solvent per mole of gas, its load of acid gas, the profile its last solve left unsettled, and the foam its trays stand on. */
        SOLVENT_RATIO, LOADING, PROFILE, FOAMING
    }

    /** An absorber's solvent per mole of gas, relative: the margin its cycle bridges ({@link SplitTable#CONTACT_MARGIN}). */
    public static final double SOLVENT_RATIO = SplitTable.CONTACT_MARGIN;
    /**
     * The acid gas per mole of amine an absorber's two inlets bring together, 5 % of a rich loading of 0.40 (the band of the
     * composition alone would let 0.58 % of hydrogen sulfide in a gas grow by 70 % unseen).
     */
    public static final double LOADING = .02;
    /** The acid gas per mole of amine the solvent itself brings: this share of it, and at least the second. */
    public static final double LEAN_SHARE = .1, LEAN_LOADING = .002;
    /** The trays' system factor against the one the table was solved with. */
    public static final double SYSTEM_FACTOR = .02;

    /** The strong acid's anion per mole of a solvent's amine off the solved one that asks a new solve: 0.005 leans a regenerator's bottoms by 0.0025 in loading. */
    public static final double STRONG_ANION = 0.005;

    /** A trigger and the value that crossed its band. */
    public record Crossing(Trigger trigger, double value) {
    }

    /**
     * The first band {@code step} leaves round {@code table}'s reference, or empty while it stays inside.
     *
     * @param designDemand the feed's set demand at the design rate over the step, mol (for the throughput)
     */
    public static Optional<Crossing> check(SplitTable table, ColumnCycle.Step step, double designDemand) {
        var state = check(table.reference(), table.held(), step, designDemand);
        if (state.isPresent() || !(step.feedMoles() > 0)) return state;
        if (Math.abs(step.departure()) > CLOSURE) return Optional.of(new Crossing(Trigger.CLOSURE, step.departure()));
        return Optional.empty();
    }

    /**
     * The first band of the state {@code step} took (component, composition, enthalpy, steam ratio, pumparound, throughput) it leaves round
     * {@code reference}, whose solve held the components {@code held}; empty while it stays inside. The closure is the table's,
     * not the state's: W2 asks this of a refused state.
     */
    public static Optional<Crossing> check(SplitTable.Reference reference, boolean[] held, ColumnCycle.Step step, double designDemand) {
        double fed = step.feedMoles();
        if (!(fed > 0)) return Optional.empty();
        double[] feed = step.feed().moles();
        double[] z = reference.feedFractions();
        double l1 = 0;
        for (int i = 0; i < feed.length; i++) {
            double share = feed[i] / fed;
            if (!held[i] && share > NEW_COMPONENT) return Optional.of(new Crossing(Trigger.COMPONENT, share));
            l1 += Math.abs(share - z[i]);
        }
        for (int j = 0; j < step.steam().size(); j++) {
            double s = step.steam().get(j).total();
            for (int i = 0; i < feed.length; i++) {
                double n = step.steam().get(j).moles()[i];
                if (!held[i] && n > NEW_COMPONENT * Math.max(s, fed)) return Optional.of(new Crossing(Trigger.COMPONENT, n / Math.max(s, fed)));
            }
        }
        if (l1 > COMPOSITION) return Optional.of(new Crossing(Trigger.COMPOSITION, l1));
        double h = step.feed().energy() / fed;
        double slope = Math.abs(reference.enthalpySlope());
        if (slope > 0 && Math.abs(h - reference.feedEnthalpy()) > ENTHALPY_KELVIN * slope)
            return Optional.of(new Crossing(Trigger.ENTHALPY, (h - reference.feedEnthalpy()) / slope));
        double[] ratios = reference.steamRatios();
        double[] set = reference.setpoints().steamPerFeed();
        for (int j = 0; j < step.steam().size() && j < ratios.length; j++) {
            double ratio = step.steam().get(j).total() / fed;
            // Against the larger of the solved and the set ratio: steam that comes where the table solved none (a start before the
            // steam line filled) or goes where it solved some is a crossing too.
            double scale = Math.max(ratios[j], j < set.length ? set[j] : 0);
            if (scale > 0 && Math.abs(ratio - ratios[j]) / scale > STEAM_RATIO) return Optional.of(new Crossing(Trigger.STEAM_RATIO, (ratio - ratios[j]) / scale));
        }
        // Each pumparound's duty booked per mole of feed against the state's (L4): a state with no duties known has no band.
        double[] duties = reference.pumparounds(), booked = step.pumparounds();
        for (int j = 0; j < booked.length && j < duties.length; j++) {
            double q = booked[j] / fed, scale = Math.max(Math.abs(q), Math.abs(duties[j]));
            if (scale > 0 && Math.abs(q - duties[j]) > PUMPAROUND * scale) return Optional.of(new Crossing(Trigger.PUMPAROUND, (q - duties[j]) / scale));
        }
        if (reference.solvent() != null) {
            var crossing = solvent(reference, held, step);
            if (crossing != null) return Optional.of(crossing);
        }
        double alpha = designDemand > 0 ? fed / designDemand : 0;
        if (Math.abs(alpha - reference.alpha()) > THROUGHPUT) return Optional.of(new Crossing(Trigger.THROUGHPUT, alpha));
        return Optional.empty();
    }

    /** The first band an absorber's solvent leaves round the one that entered at {@code reference}, or null. */
    private static @Nullable Crossing solvent(SplitTable.Reference reference, boolean[] held, ColumnCycle.Step step) {
        var entered = reference.solvent();
        double[] gas = step.feed().moles(), lean = step.solvent().moles(), was = entered.fractions();
        double taken = step.solvent().total(), ratio = taken / step.feedMoles(), l1 = 0;
        // Without a solvent there is nothing to solve; what stands serves again when it comes back.
        if (!(taken > 0)) return null;
        if (Math.abs(ratio - entered.ratio()) > SOLVENT_RATIO * entered.ratio()) return new Crossing(Trigger.SOLVENT_RATIO, ratio);
        for (int i = 0; i < lean.length; i++) {
            if (!held[i] && lean[i] > NEW_COMPONENT * taken) return new Crossing(Trigger.COMPONENT, lean[i] / taken);
            l1 += Math.abs(lean[i] / taken - was[i]);
        }
        if (l1 > COMPOSITION) return new Crossing(Trigger.COMPOSITION, l1);
        if (entered.service() != null) {
            double[] z = reference.feedFractions();
            for (int i = 0; i < z.length; i++) {
                z[i] += entered.ratio() * was[i];
                gas[i] += lean[i];
            }
            double own = entered.service().loading(lean), solvedOwn = entered.service().loading(was);
            if (Math.abs(own - solvedOwn) > Math.max(LEAN_LOADING, LEAN_SHARE * solvedOwn)) return new Crossing(Trigger.LOADING, own);
            double load = entered.service().loading(gas);
            if (Math.abs(load - entered.service().loading(z)) > LOADING) return new Crossing(Trigger.LOADING, load);
        }
        double h = step.solvent().energy() / taken, slope = Math.abs(entered.slope());
        return slope > 0 && Math.abs(h - entered.enthalpy()) > ENTHALPY_KELVIN * slope ? new Crossing(Trigger.ENTHALPY, (h - entered.enthalpy()) / slope) : null;
    }

    /**
     * What an absorber's step took of its solvent as a reference beside its gas; {@code like} the table's, whose slope and service it
     * keeps, or null where none is known. Null for a step without a solvent.
     */
    private static @Nullable SplitTable.Reference.Entering entering(ColumnCycle.Step step, @Nullable SplitTable.Reference like) {
        double taken = step.solvent().total(), gas = step.feedMoles();
        if (!(taken > 0) || !(gas > 0)) return null;
        double[] z = step.solvent().moles();
        for (int i = 0; i < z.length; i++) z[i] /= taken;
        var known = like == null ? null : like.solvent();
        return new SplitTable.Reference.Entering(taken / gas, z, step.solvent().energy() / taken, known == null ? 0 : known.slope(), Double.NaN, known == null ? null : known.service());
    }

    /** {@link #reference(ColumnCycle.Step, double, Setpoints, double)} of an absorber's step beside the table's own reference {@code like}, whose slopes it keeps. */
    public static SplitTable.Reference reference(ColumnCycle.Step step, double designDemand, Setpoints setpoints, SplitTable.Reference like) {
        var gas = reference(step, designDemand, setpoints, like.enthalpySlope());
        return new SplitTable.Reference(gas.feedFractions(), gas.feedEnthalpy(), gas.enthalpySlope(), gas.steamRatios(), gas.alpha(), setpoints, Double.NaN,
                gas.steamTemperatures(), gas.pumparounds(), entering(step, like));
    }

    /**
     * The state {@code step} took as a reference for {@link #check(SplitTable.Reference, boolean[], ColumnCycle.Step, double)}
     * (W2: a refused state): its feed's shares and specific enthalpy, each steam's ratio, its throughput against
     * {@code designDemand}, at set points {@code setpoints}; {@code enthalpySlope} is the feed's, J/(mol K) (0: unknown, no
     * enthalpy band), each pumparound's duty it booked per mole of feed (none where it booked none: a trip's or a pass's state).
     * Its temperatures are unknown.
     */
    public static SplitTable.Reference reference(ColumnCycle.Step step, double designDemand, Setpoints setpoints, double enthalpySlope) {
        double fed = step.feedMoles();
        double[] z = step.feed().moles();
        for (int i = 0; i < z.length; i++) z[i] = fed > 0 ? z[i] / fed : 0;
        double[] ratios = new double[step.steam().size()];
        for (int j = 0; j < ratios.length; j++) ratios[j] = fed > 0 ? step.steam().get(j).total() / fed : 0;
        double[] duties = fed > 0 ? step.pumparounds().clone() : new double[0];
        for (int j = 0; j < duties.length; j++) duties[j] /= fed;
        return new SplitTable.Reference(z, fed > 0 ? step.feed().energy() / fed : 0, enthalpySlope, ratios, designDemand > 0 ? fed / designDemand : 0, setpoints,
                Double.NaN, new double[ratios.length], duties);
    }
}
