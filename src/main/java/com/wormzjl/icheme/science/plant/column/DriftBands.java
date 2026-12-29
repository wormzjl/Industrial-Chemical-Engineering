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
        SOLVENT_RATIO, LOADING, PROFILE, FOAMING,
        /** The pressure an absorber stands at. */
        PRESSURE
    }

    /** The pressure in an absorber's gas space against its table's, relative: what its solvent takes goes with the acid gas's own pressure. */
    public static final double PRESSURE_BAND = .05;

    /** An absorber's solvent per mole of gas, relative: the margin its cycle bridges ({@link SplitTable#CONTACT_MARGIN}). */
    public static final double SOLVENT_RATIO = SplitTable.CONTACT_MARGIN;
    /**
     * The cycles an absorber's state stands past a band of its table before it asks a solve: past any band and toward a heavier load (less
     * solvent per gas, more gas, or more acid gas in either), where the table reads the gas cleaner than it is, and toward a lighter load,
     * where it reads dirtier. Its gas passes in seconds and has no vessel before it, so a surge, a load that swings round the table's or an
     * inlet that fills is no new state. A first solve waits as a heavier load does, for both streams.
     */
    public static final int HEAVIER_STANDING = 6, LIGHTER_STANDING = 60;
    /**
     * The acid gas per mole of amine an absorber's two inlets bring together at the solved ratio, 5 % of a rich loading of 0.40 (the band of the
     * composition alone would let 0.58 % of hydrogen sulfide in a gas grow by 70 % unseen).
     */
    public static final double LOADING = .02;
    /** The acid gas per mole of amine the solvent itself brings: this share of it, and at least the second. */
    public static final double LEAN_SHARE = .1, LEAN_LOADING = .002;
    /** The trays' system factor against the one the table was solved with. */
    public static final double SYSTEM_FACTOR = .02;

    /** The strong acid's anion per mole of a solvent's amine off the solved one that asks a new solve: 0.005 leans a regenerator's bottoms by 0.0025 in loading. */
    public static final double STRONG_ANION = 0.005;

    /** The same per kg of the water beside it, and of caustic's cation ({@link WaterTrays#strongBand}): as much ammonia stays with an anion, 34 mg/kg. */
    public static final double STRONG_IONS = .002;
    /** What a feed's water holds of the gases it ionises, off the solved, as a share of them and of the amine that binds them: in a sour water it is 1 % of the feed's moles, so the band of the composition alone would let it double unseen. */
    public static final double SOUR_GAS = .1;

    /** A trigger, the value that crossed its band, and the cycles in a row the band has to stay crossed before it asks a solve: 0 for all but an absorber's, and for its new component. */
    public record Crossing(Trigger trigger, double value, int standing) {
        public Crossing(Trigger trigger, double value) {
            this(trigger, value, 0);
        }
    }

    /**
     * How long an absorber's state has stood: the cycles in a row it has been past a band of the table in force, toward each side, and those
     * in which its streams came as the cycle before. Memory only: a reload counts again.
     */
    public static final class Standing {
        private SplitTable.@Nullable Reference of;
        private ColumnCycle.@Nullable Step before;
        private int met, past, lighter, open, still;

        /** Counts {@code step} on the table of {@code reference}: what stood past another's bands has not stood past these. */
        private void take(SplitTable.Reference reference, ColumnCycle.Step step, double designDemand) {
            if (of != reference) past = lighter = open = 0;
            of = reference;
            still = before != null && alike(before, step, designDemand) ? still + 1 : 1;
            before = step;
        }

        /**
         * Whether a state that has been past its band for {@code cycles} asks: after {@code standing} of them once its streams have come alike
         * for {@link #HEAVIER_STANDING}, and as many cycles later at the latest, for a state that keeps moving.
         */
        private boolean stood(int cycles, int standing) {
            return cycles > 0 && (cycles >= standing && still >= HEAVIER_STANDING || cycles >= Math.max(standing, HEAVIER_STANDING) + HEAVIER_STANDING);
        }
    }

    /** Whether {@code now}'s gas and solvent came as {@code before}'s did: within the bands of the throughput, the solvent per gas and each composition. */
    private static boolean alike(ColumnCycle.Step before, ColumnCycle.Step now, double designDemand) {
        double was = before.feedMoles(), gas = now.feedMoles(), had = before.solvent().total(), solvent = now.solvent().total();
        return was > 0 && gas > 0 && had > 0 && solvent > 0 && Math.abs(gas - was) <= THROUGHPUT * designDemand
                && Math.abs(solvent / gas - had / was) <= SOLVENT_RATIO * had / was
                && apart(before.feed().moles(), was, now.feed().moles(), gas) <= COMPOSITION && apart(before.solvent().moles(), had, now.solvent().moles(), solvent) <= COMPOSITION;
    }

    /** The sum of the differences between the shares of {@code a}, {@code of} mol, and of {@code b}, {@code in} mol. */
    private static double apart(double[] a, double of, double[] b, double in) {
        double l1 = 0;
        for (int i = 0; i < a.length; i++) l1 += Math.abs(b[i] / in - a[i] / of);
        return l1;
    }

    /** The band an absorber's load has left, and to which side. */
    private record Load(Crossing crossing, boolean heavier) {
    }

    /**
     * What asks a solve of the state {@code step} took: the first band it leaves round {@code table}'s reference, else {@code beside}, what else
     * its column has to say (null: nothing). An absorber asks it of a state that has stood on {@code standing}, which counts this cycle; only a
     * component its table did not hold asks at once. One that waits for its first solve asks it once it has taken its gas and its solvent for
     * {@link #HEAVIER_STANDING} cycles in a row: a line that still fills is no state to solve.
     */
    public static Optional<Crossing> asks(SplitTable table, ColumnCycle.Step step, double designDemand, Standing standing, @Nullable Trigger beside) {
        var reference = table.reference();
        if (!table.absorber()) return check(table, step, designDemand).or(() -> Optional.ofNullable(beside).map(trigger -> new Crossing(trigger, 0)));
        standing.take(reference, step, designDemand);
        if (table.untreated()) {
            standing.met = step.feedMoles() > 0 && step.solvent().total() > 0 ? standing.met + 1 : 0;
            return standing.met >= HEAVIER_STANDING ? Optional.of(new Crossing(Trigger.START, 0, HEAVIER_STANDING)) : Optional.empty();
        }
        var load = load(reference, step, designDemand);
        var now = state(reference, table.held(), step, designDemand)
                .or(() -> Optional.ofNullable(beside == Trigger.PROFILE ? null : beside).map(trigger -> new Crossing(trigger, 0, HEAVIER_STANDING)))
                .or(() -> Optional.ofNullable(load).filter(Load::heavier).map(Load::crossing));
        standing.past = now.isPresent() ? standing.past + 1 : 0;
        standing.lighter = load != null && !load.heavier ? standing.lighter + 1 : 0;
        standing.open = beside == Trigger.PROFILE ? standing.open + 1 : 0;
        if (now.isPresent() && (now.get().standing() == 0 || standing.stood(standing.past, now.get().standing()))) return now;
        if (load != null && standing.stood(standing.lighter, LIGHTER_STANDING)) return Optional.of(load.crossing);
        // What the last solve left open is of the state it took: the next one is of a state that stands.
        return standing.stood(standing.open, 0) ? Optional.of(new Crossing(Trigger.PROFILE, 0)) : Optional.empty();
    }

    /**
     * The first band {@code step} leaves round {@code table}'s reference, stood or not, or empty while it stays inside.
     *
     * @param designDemand the feed's set demand at the design rate over the step, mol (for the throughput)
     */
    public static Optional<Crossing> check(SplitTable table, ColumnCycle.Step step, double designDemand) {
        var state = check(table.reference(), table.held(), step, designDemand);
        return state.isPresent() ? state : closure(step);
    }

    private static Optional<Crossing> closure(ColumnCycle.Step step) {
        return step.feedMoles() > 0 && Math.abs(step.departure()) > CLOSURE ? Optional.of(new Crossing(Trigger.CLOSURE, step.departure())) : Optional.empty();
    }

    /**
     * The first band of the state {@code step} took (component, composition, enthalpy, steam ratio, pumparound, throughput) it leaves round
     * {@code reference}, whose solve held the components {@code held}; empty while it stays inside. The closure is the table's,
     * not the state's: W2 asks this of a refused state.
     */
    public static Optional<Crossing> check(SplitTable.Reference reference, boolean[] held, ColumnCycle.Step step, double designDemand) {
        return state(reference, held, step, designDemand).or(() -> Optional.ofNullable(load(reference, step, designDemand)).map(Load::crossing));
    }

    /** The first band left but an absorber's {@link #load}: it asks at once, and an absorber's once it has stood, but for a component its table did not hold. */
    private static Optional<Crossing> state(SplitTable.Reference reference, boolean[] held, ColumnCycle.Step step, double designDemand) {
        if (!(step.feedMoles() > 0)) return Optional.empty();
        var component = component(held, step);
        if (component.isPresent()) return component;
        var band = band(reference, step, designDemand);
        return reference.solvent() == null ? band : band.map(left -> new Crossing(left.trigger, left.value, HEAVIER_STANDING));
    }

    /** A component the table borrowed a row for, in what {@code step} took of the feed, a steam or a solvent. */
    private static Optional<Crossing> component(boolean[] held, ColumnCycle.Step step) {
        double fed = step.feedMoles(), taken = step.solvent().total();
        double[] feed = step.feed().moles(), lean = step.solvent().moles();
        for (int i = 0; i < feed.length; i++) if (!held[i] && feed[i] / fed > NEW_COMPONENT) return Optional.of(new Crossing(Trigger.COMPONENT, feed[i] / fed));
        for (var steam : step.steam()) {
            double most = Math.max(steam.total(), fed);
            double[] n = steam.moles();
            for (int i = 0; i < n.length; i++) if (!held[i] && n[i] > NEW_COMPONENT * most) return Optional.of(new Crossing(Trigger.COMPONENT, n[i] / most));
        }
        for (int i = 0; i < lean.length; i++) if (!held[i] && lean[i] > NEW_COMPONENT * taken) return Optional.of(new Crossing(Trigger.COMPONENT, lean[i] / taken));
        return Optional.empty();
    }

    /** The first band of the feed's state {@code step} leaves, else of an absorber's solvent, else of the throughput. */
    private static Optional<Crossing> band(SplitTable.Reference reference, ColumnCycle.Step step, double designDemand) {
        double fed = step.feedMoles(), l1 = 0;
        double[] feed = step.feed().moles();
        double[] z = reference.feedFractions();
        for (int i = 0; i < feed.length; i++) l1 += Math.abs(feed[i] / fed - z[i]);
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
        if (reference.solvent() != null) return Optional.ofNullable(solvent(reference, step));
        double alpha = designDemand > 0 ? fed / designDemand : 0;
        return Math.abs(alpha - reference.alpha()) > THROUGHPUT ? Optional.of(new Crossing(Trigger.THROUGHPUT, alpha)) : Optional.empty();
    }

    /**
     * The band an absorber's load has left, or null; null for every other column and without a solvent. Its solvent per gas, its
     * throughput, the acid gas the solvent brings, and the acid gas both bring at the solved ratio, for the ratio has a band of its own: the
     * first that is heavier than the table's, else the first that is lighter.
     */
    private static @Nullable Load load(SplitTable.Reference reference, ColumnCycle.Step step, double designDemand) {
        double gas = step.feedMoles(), taken = step.solvent().total();
        var entered = reference.solvent();
        if (entered == null || !(gas > 0) || !(taken > 0)) return null;
        double ratio = taken / gas, alpha = designDemand > 0 ? gas / designDemand : 0;
        var left = new java.util.ArrayList<Load>();
        left.add(past(Trigger.SOLVENT_RATIO, ratio, entered.ratio() - ratio, SOLVENT_RATIO * entered.ratio()));
        left.add(past(Trigger.THROUGHPUT, alpha, alpha - reference.alpha(), THROUGHPUT));
        if (entered.trays() != null) {
            double[] lean = step.solvent().moles(), was = entered.fractions(), now = step.feed().moles(), then = reference.feedFractions();
            for (int i = 0; i < now.length; i++) {
                now[i] = now[i] / gas + entered.ratio() * lean[i] / taken;
                then[i] += entered.ratio() * was[i];
            }
            var trays = entered.trays();
            double own = trays.loading(lean), solved = trays.loading(was), both = trays.loading(now);
            left.add(past(Trigger.LOADING, own, own - solved, Math.max(LEAN_LOADING, LEAN_SHARE * solved)));
            left.add(past(Trigger.LOADING, both, both - trays.loading(then), LOADING));
        }
        Load lighter = null;
        for (var one : left) {
            if (one == null) continue;
            if (one.heavier) return one;
            if (lighter == null) lighter = one;
        }
        return lighter;
    }

    /** The crossing of a load that stands {@code heavier} than the table's, below 0 lighter, where that is past {@code band}; null inside it. */
    private static @Nullable Load past(Trigger trigger, double value, double heavier, double band) {
        return Math.abs(heavier) > band ? new Load(new Crossing(trigger, value, heavier > 0 ? HEAVIER_STANDING : LIGHTER_STANDING), heavier > 0) : null;
    }

    /** The first band beside the {@link #load}'s an absorber's solvent leaves round the one that entered at {@code reference}, or null. */
    private static @Nullable Crossing solvent(SplitTable.Reference reference, ColumnCycle.Step step) {
        var entered = reference.solvent();
        double[] lean = step.solvent().moles(), was = entered.fractions();
        double taken = step.solvent().total(), l1 = 0;
        // Without a solvent there is nothing to solve; what stands serves again when it comes back.
        if (!(taken > 0)) return null;
        for (int i = 0; i < lean.length; i++) l1 += Math.abs(lean[i] / taken - was[i]);
        if (l1 > COMPOSITION) return new Crossing(Trigger.COMPOSITION, l1);
        double h = step.solvent().energy() / taken, slope = Math.abs(entered.slope());
        return slope > 0 && Math.abs(h - entered.enthalpy()) > ENTHALPY_KELVIN * slope ? new Crossing(Trigger.ENTHALPY, (h - entered.enthalpy()) / slope) : null;
    }

    /**
     * What an absorber's step took of its solvent as a reference beside its gas; {@code like} the table's, whose slope and trays it
     * keeps, or null where none is known. Null for a step without a solvent.
     */
    private static @Nullable SplitTable.Reference.Entering entering(ColumnCycle.Step step, @Nullable SplitTable.Reference like) {
        double taken = step.solvent().total(), gas = step.feedMoles();
        if (!(taken > 0) || !(gas > 0)) return null;
        double[] z = step.solvent().moles();
        for (int i = 0; i < z.length; i++) z[i] /= taken;
        var known = like == null ? null : like.solvent();
        return new SplitTable.Reference.Entering(taken / gas, z, step.solvent().energy() / taken, known == null ? 0 : known.slope(), Double.NaN, known == null ? null : known.trays(), known == null ? 0 : known.limit());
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
