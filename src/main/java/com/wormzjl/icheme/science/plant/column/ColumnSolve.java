package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.science.column.v3.V3ColumnCalculator;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ColumnOutcome;
import com.wormzjl.icheme.science.column.v3.V3ColumnProblemResolver;
import com.wormzjl.icheme.science.column.v3.V3ColumnSpecification;
import com.wormzjl.icheme.science.column.v3.V3ComponentBasis;
import com.wormzjl.icheme.science.column.v3.V3DrumAsSolved;
import com.wormzjl.icheme.science.column.v3.V3InitializationOptions;
import com.wormzjl.icheme.science.column.v3.V3NeuralRegistry;
import com.wormzjl.icheme.science.column.v3.V3NeuralSeed;
import com.wormzjl.icheme.science.column.v3.V3PumparoundSpec;
import com.wormzjl.icheme.science.column.v3.V3RatedTrays;
import com.wormzjl.icheme.science.column.v3.V3SideDrawSpec;
import com.wormzjl.icheme.science.column.v3.V3SolveStrategy;
import com.wormzjl.icheme.science.column.v3.V3SteamFeedSpec;
import com.wormzjl.icheme.science.column.v3.thermo.V3PengRobinsonThermo;
import com.wormzjl.icheme.science.column.v3.thermo.V3WaterProperties;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.fluid.network.HeatCurve;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * A running column's solve (batch 2026-10-28-column-operation, plan sections 6 and 11): the design's trays and setpoints
 * at the state the column actually took, solved by V3 on the network's package, and the split table of the answer with
 * each product's specific enthalpy on the network's basis. Runs on a worker; reads no world.
 *
 * <p>The solve runs on its feed island's compound list (batch 2026-11-04-refinery-compounds, V4): the model is that island's,
 * a view of the network package on its list ({@link FluidThermodynamics#on}), and V3 reads the same view, so the column's
 * public basis is the island's compounds, at most 64 whatever the network package holds. What the column took and what it
 * gives stay on the world list (the accounts'), mapped by compound id. A compound the list does not carry (a steam inlet's
 * hydrocarbon from another island) has no feed in the solve and takes the row of the nearest boiling solved compound, as
 * every compound without feed does ({@link SplitTable#of}), and its product's specific enthalpy.
 *
 * <p>The table's condenser duty per feed is the closure on the network's basis at the solved state, not V3's own duty:
 * the cycle closes its energy with the network's enthalpies, and V3's package differs from them by a few tenths of a
 * percent of the throughput's enthalpy (C1 review, limits), which is several percent of a small condenser. The closure
 * band then measures drift, not the basis. V3's duty is kept beside it for the status line.
 *
 * <p>Where the heavier liquid of the feed is water, the trays hold water (stage A3 of batch 2026-12-25-amine-absorption): the solve runs
 * on the feed's apparent components ({@link SolventFeed}, {@link WaterTrays}), with water on the axis, whatever the design was made for.
 */
public final class ColumnSolve {
    /** V3's superheat rule for a steam feed, K above saturation at its stage. */
    public static final double SUPERHEAT = 5;
    private static final int TEMPERATURE_ITERATIONS = 40;

    private ColumnSolve() {
    }

    /**
     * A steam inlet's water taken, mol/s, and its specific enthalpy, J/mol on the network's basis; NaN at a start, which
     * takes {@code temperature} (K), otherwise the guess the enthalpy is inverted from.
     */
    public record Steam(double rate, double temperature, double enthalpy) {
    }

    /**
     * What the column took, as rates.
     *
     * @param feed         mol/s on the world list (the network package's compounds, water last); the steam ports' hydrocarbons are feed (plan 11)
     * @param feedEnthalpy J/mol on the network's basis; NaN at a start, which solves at the design's feed temperature
     * @param steam        one per steam inlet of the design
     * @param strongAnion  mol/s of a strong acid's anion in the feed, which holds as much of a solvent's amine, or of a water's ammonia
     * @param strongCation mol/s of caustic's cation in the feed, which sets as much amine and ammonia free
     * @param dirt         kg/s of what foams the solvent beside its oil; read where the trays hold water
     * @param solvent      an absorber's solvent, which holds the anion and the dirt, its feed the gas; null for a column with one feed
     */
    public record Taken(double[] feed, double feedEnthalpy, List<Steam> steam, double strongAnion, double strongCation, SolventFoaming.Dirt dirt, @org.jetbrains.annotations.Nullable Solvent solvent,
                        double @org.jetbrains.annotations.Nullable [] ions) {
        /** An absorber's solvent as rates: mol/s on the world list and J/mol on the network's basis. */
        public record Solvent(double[] moles, double enthalpy) {
            public Solvent {
                moles = moles.clone();
                if (!Double.isFinite(enthalpy)) throw new IllegalArgumentException("Invalid solvent enthalpy " + enthalpy);
            }
        }

        public Taken {
            Objects.requireNonNull(dirt, "dirt");
            feed = feed.clone();
            steam = List.copyOf(steam);
            ions = ions == null ? null : ions.clone();
            if (!(strongAnion >= 0) || !Double.isFinite(strongAnion)) throw new IllegalArgumentException("Invalid strong anion " + strongAnion);
            if (!(strongCation >= 0) || !Double.isFinite(strongCation)) throw new IllegalArgumentException("Invalid strong cation " + strongCation);
        }

        /** What was taken where it holds no ions, or they are counted as gases already. */
        public Taken(double[] feed, double feedEnthalpy, List<Steam> steam, double strongAnion, double strongCation, SolventFoaming.Dirt dirt, @org.jetbrains.annotations.Nullable Solvent solvent) {
            this(feed, feedEnthalpy, steam, strongAnion, strongCation, dirt, solvent, null);
        }

        /** A feed without caustic. */
        public Taken(double[] feed, double feedEnthalpy, List<Steam> steam, double strongAnion, SolventFoaming.Dirt dirt, @org.jetbrains.annotations.Nullable Solvent solvent) {
            this(feed, feedEnthalpy, steam, strongAnion, 0, dirt, solvent);
        }

        /** A feed whose solvent, if it is one, is clean. */
        public Taken(double[] feed, double feedEnthalpy, List<Steam> steam, double strongAnion) {
            this(feed, feedEnthalpy, steam, strongAnion, SolventFoaming.Dirt.NONE, null);
        }

        /** A feed without a strong acid. */
        public Taken(double[] feed, double feedEnthalpy, List<Steam> steam) {
            this(feed, feedEnthalpy, steam, 0);
        }

        @Override
        public double[] feed() {
            return feed.clone();
        }

        public double feedRate() {
            return Arrays.stream(feed).sum();
        }
    }

    /**
     * One solve: why, the design's calculator input, the setpoints, the state taken, the last accepted seed (null: cold), the
     * design's condenser, which says what share of its duty the cooling water takes, and each pumparound's duty per mole of
     * feed to solve at, J (column sign; batch 2026-11-17-column-cold-feed, L4): the set points' at a start or an edit, else
     * the engine's relaxed duties, which follow the coolers. {@code feedPressure} and {@code steamPressures} (one per design
     * steam), Pa, are where the feed and each steam enter: their taken enthalpy becomes a temperature there (WP8 of batch
     * 2026-11-27-port-lines-and-desalter-unit: a taken state's at its port's registered pressure, a start's at the design's
     * stage pressure, {@link #stagePressure}). {@code fallbacks} are the pumparound duties to try in order where those fail,
     * before the set points' and their {@link #PUMPAROUND_SHARES}: the engine's half-way step, the set points' and the duties
     * of the table in force (batch 2026-12-22-test-world-vacuum-unit); none at a start or an edit. {@code draws} is the share of
     * the set points' side draws the table in force was solved at ({@link #lowered}), 1 without one. {@code solventPressure}, Pa, is where
     * an absorber's solvent enters and {@code lagged} what its last accepted solve left the next, in place of the seed; both unread by
     * a column with a condenser. {@code water} is the liquid the trays hold as the solve is asked, water or oil: what it brings may turn it
     * ({@link WaterTrays#heavier}). Null where none stands on them, as at a start: then the heavier liquid of what comes is theirs.
     */
    public record Job(DriftBands.Trigger trigger, V3ColumnInput design, Setpoints setpoints, Taken taken, V3NeuralSeed seed, ColumnComponents.Condenser condenser,
                      double[] pumparounds, double feedPressure, double[] steamPressures, List<double[]> fallbacks, double draws,
                      double solventPressure, com.wormzjl.icheme.science.column.v3.V3AbsorberRun.@org.jetbrains.annotations.Nullable Lagged lagged, @org.jetbrains.annotations.Nullable Boolean water) {
        /** A solve on the liquid the design's trays hold; a start's stand empty. */
        public Job(DriftBands.Trigger trigger, V3ColumnInput design, Setpoints setpoints, Taken taken, V3NeuralSeed seed, ColumnComponents.Condenser condenser,
                   double[] pumparounds, double feedPressure, double[] steamPressures, List<double[]> fallbacks, double draws,
                   double solventPressure, com.wormzjl.icheme.science.column.v3.V3AbsorberRun.@org.jetbrains.annotations.Nullable Lagged lagged) {
            this(trigger, design, setpoints, taken, seed, condenser, pumparounds, feedPressure, steamPressures, fallbacks, draws, solventPressure, lagged, trigger == DriftBands.Trigger.START ? null : design.chemistry() != null);
        }

        /** This solve for a column whose trays hold water ({@code value}) or oil now; null: neither yet. */
        public Job standing(@org.jetbrains.annotations.Nullable Boolean value) {
            return new Job(trigger, design, setpoints, taken, seed, condenser, pumparounds, feedPressure, steamPressures, fallbacks, draws, solventPressure, lagged, value);
        }

        private Job with(Taken value) {
            return new Job(trigger, design, setpoints, value, seed, condenser, pumparounds, feedPressure, steamPressures, fallbacks, draws, solventPressure, lagged, water);
        }

        /** A column with a condenser. */
        public Job(DriftBands.Trigger trigger, V3ColumnInput design, Setpoints setpoints, Taken taken, V3NeuralSeed seed, ColumnComponents.Condenser condenser,
                   double[] pumparounds, double feedPressure, double[] steamPressures, List<double[]> fallbacks, double draws) {
            this(trigger, design, setpoints, taken, seed, condenser, pumparounds, feedPressure, steamPressures, fallbacks, draws, design.topPressurePascal(), null);
        }

        /** An absorber's solve of what it took, its gas and its solvent at their ports' pressures. */
        public static Job absorber(DriftBands.Trigger trigger, V3ColumnInput design, Setpoints setpoints, Taken taken, double gasPressure, double solventPressure,
                                   com.wormzjl.icheme.science.column.v3.V3AbsorberRun.@org.jetbrains.annotations.Nullable Lagged lagged) {
            return new Job(trigger, design, setpoints, taken, null, ColumnComponents.Condenser.NONE, new double[0], gasPressure, new double[0], List.of(), 1, solventPressure, lagged);
        }

        public Job {
            if (design.absorber() != (taken.solvent() != null)) throw new IllegalArgumentException("An absorber takes a gas and a solvent, every other column one feed");
            if (!(solventPressure > 0) || !Double.isFinite(solventPressure)) throw new IllegalArgumentException("Invalid solvent pressure " + solventPressure);
            Objects.requireNonNull(trigger, "trigger");
            Objects.requireNonNull(design, "design");
            Objects.requireNonNull(setpoints, "setpoints");
            Objects.requireNonNull(taken, "taken");
            Objects.requireNonNull(condenser, "condenser");
            pumparounds = pumparounds.clone();
            if (pumparounds.length != setpoints.pumparoundsPerFeed().length) throw new IllegalArgumentException("One duty per pumparound set point");
            for (double q : pumparounds) if (!Double.isFinite(q)) throw new IllegalArgumentException("Invalid pumparound duty " + q);
            steamPressures = steamPressures.clone();
            if (steamPressures.length != design.steamFeeds().size()) throw new IllegalArgumentException("One pressure per design steam");
            if (!(feedPressure > 0) || !Double.isFinite(feedPressure)) throw new IllegalArgumentException("Invalid feed pressure " + feedPressure);
            for (double p : steamPressures) if (!(p > 0) || !Double.isFinite(p)) throw new IllegalArgumentException("Invalid steam pressure " + p);
            fallbacks = fallbacks.stream().map(double[]::clone).toList();
            for (double[] duties : fallbacks) if (duties.length != pumparounds.length) throw new IllegalArgumentException("One fallback duty per pumparound");
            if (!(draws > 0 && draws <= 1)) throw new IllegalArgumentException("Invalid share of the side draws " + draws);
        }

        /** A solve on no table with lowered draws. */
        public Job(DriftBands.Trigger trigger, V3ColumnInput design, Setpoints setpoints, Taken taken, V3NeuralSeed seed, ColumnComponents.Condenser condenser,
                   double[] pumparounds, double feedPressure, double[] steamPressures, List<double[]> fallbacks) {
            this(trigger, design, setpoints, taken, seed, condenser, pumparounds, feedPressure, steamPressures, fallbacks, 1);
        }

        /** A solve with no duties to try before the set points'. */
        public Job(DriftBands.Trigger trigger, V3ColumnInput design, Setpoints setpoints, Taken taken, V3NeuralSeed seed, ColumnComponents.Condenser condenser,
                   double[] pumparounds, double feedPressure, double[] steamPressures) {
            this(trigger, design, setpoints, taken, seed, condenser, pumparounds, feedPressure, steamPressures, List.of());
        }

        /** A solve at the set duties {@code pumparounds}, its feed and steam at the design's stage pressures ({@link #stagePressure}). */
        public Job(DriftBands.Trigger trigger, V3ColumnInput design, Setpoints setpoints, Taken taken, V3NeuralSeed seed, ColumnComponents.Condenser condenser,
                   double[] pumparounds) {
            this(trigger, design, setpoints, taken, seed, condenser, pumparounds, stagePressure(design, design.feedStageNumber()), steamPressures(design));
        }

        /** A solve at the set points' pumparound duties. */
        public Job(DriftBands.Trigger trigger, V3ColumnInput design, Setpoints setpoints, Taken taken, V3NeuralSeed seed, ColumnComponents.Condenser condenser) {
            this(trigger, design, setpoints, taken, seed, condenser, setpoints.pumparoundsPerFeed());
        }

        @Override
        public double[] pumparounds() {
            return pumparounds.clone();
        }

        @Override
        public double[] steamPressures() {
            return steamPressures.clone();
        }

        /** The design's pressure at stage {@code j}, Pa: V3's rule on its authored drop ({@link PortConditions#stage}). */
        public static double stagePressure(V3ColumnInput design, int j) {
            return PortConditions.stage(design.topPressurePascal(), design.stagePressureDropPascal(), design.stageCount(), j);
        }

        /** Each design steam's stage pressure, Pa ({@link #stagePressure}). */
        public static double[] steamPressures(V3ColumnInput design) {
            var steam = design.steamFeeds();
            double[] out = new double[steam.size()];
            for (int j = 0; j < out.length; j++) out[j] = stagePressure(design, steam.get(j).stageNumber());
            return out;
        }

        /** A solve of a water-cooled condenser's column. */
        public Job(DriftBands.Trigger trigger, V3ColumnInput design, Setpoints setpoints, Taken taken, V3NeuralSeed seed) {
            this(trigger, design, setpoints, taken, seed, ColumnComponents.Condenser.EXCHANGER);
        }
    }

    /** A solve's answer. */
    public sealed interface Outcome permits Solved, Failed, Frozen {
    }

    /**
     * A solve whose product or coldest tray holds a crystal at its solved state (section 13 of the 2026-11-16 fouling and
     * corrosion plan, owner D6; the tray of batch 2026-11-18-co2-column-input): {@code solid} forms at {@code node} (a
     * product port's name in lower case, or "tray n") at {@code temperature}, K. The column cannot carry a solid on its trays
     * (a capability limit), so the solve gives no table.
     */
    public record Frozen(String node, Solid solid, double temperature) implements Outcome {
        public Frozen {
            Objects.requireNonNull(node, "node");
            Objects.requireNonNull(solid, "solid");
        }

        /** The compound that solidifies. */
        public String compound() {
            return solid.compound();
        }

        /** The finding in words, for the running column's status line. */
        public String text() {
            return String.format(java.util.Locale.ROOT, "%s solidifies in this column at its %s at %.1f K (crystal %s)", solid.compound(), node, temperature, solid.crystal());
        }
    }

    /** A compound that solidifies, by its id on the model's list, and the record id of the crystal it forms. */
    public record Solid(String compound, String crystal) {
        public Solid {
            Objects.requireNonNull(compound, "compound");
            Objects.requireNonNull(crystal, "crystal");
        }
    }

    /**
     * The compound that solidifies in a product of moles {@code moles} (on {@code model}'s list, water last) at its solved
     * temperature {@code t} and pressure {@code p}, whose fluid flash holds enthalpy {@code enthalpy} (J), or null where none
     * does. A TP flash never books a crystal (owner decision D23), so where the package's crystals compete there
     * ({@link FluidThermodynamics#crystalsCompete}) the product's crystal equilibrium at that enthalpy and pressure decides: a
     * crystal phase in it is the finding. The temperature only selects whether the test runs; the stop comes from the
     * equilibrium. An equilibrium the engine cannot answer is no finding: the product's fluid flash stands.
     */
    public static Solid frozen(FluidThermodynamics model, double t, double p, double[] moles, double enthalpy, Runnable checkpoint) {
        if (!model.crystalsCompete(t, moles)) return null;
        FluidThermodynamics.CrystalAnswer answer;
        try {
            answer = model.crystalsAtPressure(moles.clone(), enthalpy, p, true, checkpoint);
        } catch (IllegalArgumentException | IllegalStateException noAnswer) {
            return null;
        }
        double[] crystals = answer.crystalMoles();
        var all = model.crystalSolids().all();
        for (int k = 0; k < crystals.length; k++)
            if (crystals[k] > 0) return new Solid(model.components().get(all.get(k).component()), all.get(k).material().id());
        return null;
    }

    /**
     * The coldest tray's finding (batch 2026-11-18-co2-column-input): the products are tested where they leave
     * ({@link #frozen}); a tray colder than every product tested (a cold side feed, a pumparound return) is tested too, on
     * its liquid at its solved temperature and pressure. One tray at most: the coldest of {@code inspection}'s nodes, where it
     * is colder than {@code products}, the coldest product tested (K). Null where it is not, holds no liquid or no crystal.
     */
    public static Frozen coldestTray(FluidThermodynamics model, com.wormzjl.icheme.science.column.v3.V3ColumnInspection inspection, double products,
                                     Runnable checkpoint) {
        var nodes = inspection.nodes();
        int coldest = 0;
        for (int n = 1; n < nodes.size(); n++) if (nodes.get(n).temperatureKelvin() < nodes.get(coldest).temperatureKelvin()) coldest = n;
        var tray = nodes.get(coldest);
        double t = tray.temperatureKelvin();
        if (!(t < products) || !(tray.liquidMolPerSecond() > 0)) return null;
        var axis = model.components();
        var basis = inspection.input().componentBasis();
        double[] liquid = new double[axis.size()];
        for (int c = 0; c < basis.componentCount(); c++) {
            int i = axis.indexOf(basis.componentId(c));
            if (i >= 0) liquid[i] += tray.liquidMolPerSecond() * tray.liquidFractions().get(c);
        }
        if (!model.crystalsCompete(t, liquid)) return null;
        double h;
        try {
            h = model.flashTP(t, tray.pressurePascal(), liquid.clone(), checkpoint).enthalpy();
        } catch (IllegalArgumentException | IllegalStateException noAnswer) {
            return null;
        }
        var solid = frozen(model, t, tray.pressurePascal(), liquid, h, checkpoint);
        return solid == null ? null : new Frozen("tray " + coldest, solid, t);
    }

    /**
     * An accepted solve.
     *
     * @param enthalpy        each product's prices on the world list, J/mol, network basis: its enthalpy per mass at its solved
     *                        temperature, pressure and composition times each compound's molar mass (one flash per product; C2 of
     *                        the 2026-11-13 simplifications). A product of moles n holds the energy sum n_i h_i, exact at its
     *                        solved composition; beside it the price is out by the compounds' differences in enthalpy per mass,
     *                        measured in {@code ColumnSolveTest} at the composition band's edge ({@link DriftBands#COMPOSITION});
     *                        the cycle books the difference at the outlets
     * @param solvedCondenser V3's own condenser duty, W (column sign)
     * @param route           V3's solve path
     * @param note            what the input left out (feed water too cold to enter as steam), the liquids that would settle
     *                        into two with water on the axis (W5 D5), or empty
     * @param advisories      V3's bounded advisory texts of the accepted solve, at most {@link #MAX_ADVISORIES} (W3, step 5)
     * @param drawCurves      each pumparound's draw liquid as a heat curve from 300 K to its draw tray's temperature at the tray's
     *                        pressure, on default films (L5 of batch 2026-11-17-column-cold-feed): the stream its cooler meets; one
     *                        per pumparound, null where the solve gave no liquid there, empty without an inspection. Memory only (D6)
     * @param lagged          an absorber's, for its next solve; null for a column with a condenser. Memory only
     * @param settled         whether that next solve of the same streams would give the same
     */
    public record Solved(SplitTable table, double[][] enthalpy, V3NeuralSeed seed, double solvedCondenser, String route, String note, com.wormzjl.icheme.science.column.v3.V3ColumnInspection inspection,
                         List<String> advisories, List<HeatCurve> drawCurves, com.wormzjl.icheme.science.column.v3.V3AbsorberRun.@org.jetbrains.annotations.Nullable Lagged lagged, boolean settled) implements Outcome {
        /** A column with a condenser. */
        public Solved(SplitTable table, double[][] enthalpy, V3NeuralSeed seed, double solvedCondenser, String route, String note, com.wormzjl.icheme.science.column.v3.V3ColumnInspection inspection,
                      List<String> advisories, List<HeatCurve> drawCurves) {
            this(table, enthalpy, seed, solvedCondenser, route, note, inspection, advisories, drawCurves, null, true);
        }
        /** The most advisories a solve carries to the column's conditions, its warnings before the rest. */
        public static final int MAX_ADVISORIES = 4;
        public Solved(SplitTable table,double[][] enthalpy,V3NeuralSeed seed,double duty,String route,String note){this(table,enthalpy,seed,duty,route,note,null);}
        public Solved(SplitTable table,double[][] enthalpy,V3NeuralSeed seed,double duty,String route,String note,com.wormzjl.icheme.science.column.v3.V3ColumnInspection inspection){this(table,enthalpy,seed,duty,route,note,inspection,List.of());}
        public Solved(SplitTable table,double[][] enthalpy,V3NeuralSeed seed,double duty,String route,String note,com.wormzjl.icheme.science.column.v3.V3ColumnInspection inspection,List<String> advisories){this(table,enthalpy,seed,duty,route,note,inspection,advisories,List.of());}
        public Solved {
            Objects.requireNonNull(table, "table");
            drawCurves = java.util.Collections.unmodifiableList(new ArrayList<>(drawCurves));
            advisories = advisories.stream().sorted(java.util.Comparator.comparing(line -> !line.startsWith("Warning:"))).limit(MAX_ADVISORIES).toList();
            enthalpy = copy(enthalpy);
            if (enthalpy.length != table.products().size()) throw new IllegalArgumentException("One enthalpy row per product");
            for (double[] row : enthalpy) if (row.length != table.axis().size()) throw new IllegalArgumentException("A partial enthalpy per axis component");
        }

        @Override
        public double[][] enthalpy() {
            return copy(enthalpy);
        }
    }

    /**
     * A refused or failed solve, and why; {@code transientFailure} where the worker did not finish it (a deadline, a full
     * queue, a worker failure, a shutdown): it says nothing of the state, which is asked once more (W2). {@code unboiled}: where the
     * trays hold water, the column whose reboiler heats a liquid it cannot boil ({@link SplitTable#unboiled}, with the enthalpy per mole
     * of feed that would boil it), else null. {@code gasless}: it holds nothing to strip, so that table is the column's answer and no failure.
     */
    public record Failed(String reason, boolean transientFailure, @org.jetbrains.annotations.Nullable SplitTable unboiled, boolean gasless) implements Outcome {
        /** A refusal with no column to stand in for it. */
        public Failed(String reason, boolean transientFailure) {
            this(reason, transientFailure, null, false);
        }

        /** The solve refused the state. */
        public Failed(String reason) {
            this(reason, false);
        }
    }

    /**
     * Solves {@code job} on {@code model}, its feed island's model (a view of the network package, or the whole package),
     * taken on the engine thread; {@code screen} is V3's liquid-supply screen ratio. The steam and the products' water are
     * states of the island list's view with water (W3b option A) whether or not the feed island holds water; the axis is the
     * same, water last. V3 solves on that view's catalog where the shared rule puts water on its axis ({@link ColumnWater#onAxis},
     * W5 D3 of batch 2026-11-11-aqueous-solvents), else on the view without water, so a crude column's kernel stays classical.
     */
    public static Outcome run(Job job, FluidThermodynamics model, double screen, Runnable checkpoint) {
        String packageId = model.domain().packageId();
        try {
            var world = model.whole().components();
            var found = trays(job, model, packageId, checkpoint);
            if (job.taken().solvent() != null) return absorber(job, model, packageId, world, found.water, found.kelvin, checkpoint);
            if (found.water) {
                // A draw's rate is per mole of the network's feed, the column's of apparent moles, so none is taken.
                if (Arrays.stream(job.setpoints().drawsPerFeed()).anyMatch(draw -> draw > 0)) return new Failed(WaterTrays.NO_DRAWS);
                for (int j = 0; j < job.taken().steam().size(); j++)
                    if (job.taken().steam().get(j).rate() > 0 && job.design().steamFeeds().get(j).stageNumber() <= job.design().stageCount()) return new Failed(WaterTrays.NO_STEAM);
                // The list carries all that an amine binds, and the gases of the ions, whether or not the feed island does.
                var own = own(model, world, job.taken().feed(), job.taken().ions());
                var asked = joined(job, own, world, found.kelvin);
                return MaterialRuntime.with(own.catalog(), packageId, () -> solve(asked, own, packageId, screen, checkpoint, true, own.catalog(), true, Double.NaN));
            }
            var wet = model.on(model.compounds(), true);
            boolean onAxis = ColumnWater.onAxis(model.whole().catalog(), packageId, world, job.taken().feed());
            var catalog = onAxis ? wet.catalog() : model.on(model.compounds(), false).catalog();
            return MaterialRuntime.with(catalog, packageId, () -> solve(job, wet, packageId, screen, checkpoint, onAxis, catalog, false, found.kelvin));
        } catch (IllegalArgumentException | com.wormzjl.icheme.science.column.v3.thermo.V3ThermoException refused) {
            return new Failed(refused.getMessage());
        }
    }

    /**
     * Water that no tray splits, for {@code reason}: the feed at {@code h} J/mol and {@code t} K leaves at the bottoms with the sump's heat, up to its
     * boiling point. A sump that does not boil it gives that column until it does; one of water without a gas (S52) until a gas comes.
     */
    private static Failed through(String reason, boolean gasless, Job job, SolventFeed solvent, FluidThermodynamics model, List<String> world, int[] at, double[] worldFeed, double h, double t, double slope,
                                  double[] steamRatios, double[] steamT) {
        var design = job.design();
        var set = job.setpoints();
        double boiling = solvent.boiling(design.packageId(), t, h), rate = Arrays.stream(worldFeed).sum();
        var trays = WaterTrays.on(model.whole().catalog(), world);
        double[] z = Arrays.stream(worldFeed).map(n -> n / rate).toArray(), duties = job.pumparounds();
        var reference = new SplitTable.Reference(z, h, slope, steamRatios, rate / set.designFeedRate(), set, t, steamT, duties);
        double heated = Double.isNaN(boiling) ? t : steamRatios.length > 0 ? solvent.warmed(boiling, h, set.reboilerPerFeed(), t, slope) : t + Math.min(set.reboilerPerFeed(), Math.max(0, boiling - h)) / slope;
        return new Failed(reason, false, SplitTable.unboiled(world, reference, set.reboilerPerFeed(), trays, solvent.strong(), solvent.arriving(t, trays, at), boiling, heated, design.topPressurePascal(), Job.stagePressure(design, design.stageCount())), gasless);
    }

    /** Which liquid the trays hold, and the temperature, K, of the feed whose flash said so: NaN where none was asked. */
    private record Trays(boolean water, double kelvin) {
    }

    /**
     * What the trays of {@code job}'s column hold (UNIFIED_AQUEOUS_A3_DESIGN.md section 4.1): the heavier liquid of what it takes, an absorber's of its
     * solvent, by one flash as it enters. A feed that names no water, or an alcohol's that nothing ionises, is on oil trays without one. A start whose feed is
     * a gas whole asks it at the condenser's temperature; any other keeps the liquid it stood on. What the design was solved on says nothing here.
     */
    private static Trays trays(Job job, FluidThermodynamics model, String packageId, Runnable checkpoint) {
        var taken = job.taken();
        var solvent = taken.solvent();
        var whole = model.whole();
        double[] world = solvent == null ? taken.feed() : solvent.moles();
        if (!WaterTrays.may(whole.catalog(), packageId, whole.components(), world)) return new Trays(false, Double.NaN);
        var wet = solvent == null ? model.on(model.compounds(), true) : own(model, whole.components(), world, null);
        var list = wet.components();
        double[] moles = new double[list.size()];
        for (int i = 0; i < moles.length; i++) moles[i] = world[whole.components().indexOf(list.get(i))];
        double h = solvent == null ? taken.feedEnthalpy() : solvent.enthalpy(), p = solvent == null ? job.feedPressure() : job.solventPressure(), design = job.design().feedTemperatureKelvin();
        boolean asked = job.water() == null ? job.design().chemistry() != null : job.water();
        if (!(Arrays.stream(moles).sum() > 0)) return new Trays(asked, Double.NaN);
        double t = Double.isNaN(h) ? design : temperature(kelvin -> specific(wet, kelvin, p, moles, checkpoint), h, design);
        if (Double.isNaN(t)) return new Trays(asked, Double.NaN);
        double[] liquids = WaterTrays.liquids(wet, wet.flashTP(t, p, moles.clone(), checkpoint));
        if (!(liquids[0] + liquids[1] > 0) && solvent == null && job.trigger() == DriftBands.Trigger.START)
            liquids = WaterTrays.liquids(wet, wet.flashTP(Math.min(t, job.setpoints().condenserTemperature()), p, moles.clone(), checkpoint));
        return new Trays(WaterTrays.heavier(liquids[0], liquids[1], job.water()), t);
    }

    /** The network's model on what {@code model}'s island and {@code moles} of {@code world} hold, all that their amines bind and the gases of {@code ions}. */
    private static FluidThermodynamics own(FluidThermodynamics model, List<String> world, double[] moles, double @org.jetbrains.annotations.Nullable [] ions) {
        double[] held = moles.clone();
        if (ions != null) for (int i = 0; i < held.length; i++) held[i] += ions[i];
        var compounds = new java.util.TreeSet<>(model.compounds());
        compounds.addAll(WaterTrays.carried(model.whole().catalog(), world, held));
        return model.whole().on(compounds, true);
    }

    /** {@code job} with the ions of the liquid it takes as their gases in it, dissolved in {@code own}'s water at {@code kelvin}: a table on oil trays leaves them beside the feed. */
    private static Job joined(Job job, FluidThermodynamics own, List<String> world, double kelvin) {
        var taken = job.taken();
        double[] ions = taken.ions();
        if (ions == null || Arrays.stream(ions).noneMatch(n -> n > 0)) return job;
        var solvent = taken.solvent();
        double[] moles = solvent == null ? taken.feed() : solvent.moles();
        double enthalpy = solvent == null ? taken.feedEnthalpy() : solvent.enthalpy(), rate = Arrays.stream(moles).sum(), more = 0;
        var list = own.components();
        double[] in = new double[list.size()];
        for (int i = 0; i < in.length; i++) in[i] = moles[world.indexOf(list.get(i))];
        double[] at = new double[list.size()];
        for (int i = 0; i < at.length; i++) at[i] = ions[world.indexOf(list.get(i))];
        double watts = WaterTrays.on(own.catalog(), list).dissolved(own, new WaterTrays.Freed(at, new double[0][]), in, kelvin, solvent == null ? job.feedPressure() : job.solventPressure());
        for (int i = 0; i < moles.length; i++) {
            moles[i] += ions[i];
            more += ions[i];
        }
        double h = (enthalpy * rate + watts) / (rate + more);
        return job.with(solvent == null ? new Taken(moles, h, taken.steam(), taken.strongAnion(), taken.strongCation(), taken.dirt(), null)
                : new Taken(taken.feed(), taken.feedEnthalpy(), taken.steam(), taken.strongAnion(), taken.strongCation(), taken.dirt(), new Taken.Solvent(moles, h)));
    }

    /**
     * One V3 solve of a column's input, for the running column ({@link #run}) and the process simulator's column block and its
     * sizing trials alike (C5 of the 2026-11-13 simplifications), so a design the sheet solves is one the world solves: V3's
     * repeat-request strategy {@link V3SolveStrategy#AGGRESSIVE}, warm from {@code seed} where {@link #warm} keeps it (a short
     * warm pass at the strict closure), on {@code catalog} for the input's package. {@code screen} is V3's liquid-supply
     * screen ratio: the server's setting in the world, its default on the sheet, which runs on the client. What a solve
     * with no seed, or one whose warm pass does not answer, starts from is {@code cold}, the one thing the two callers
     * still choose.
     *
     * @param seed the last accepted seed, or null: cold
     */
    public static V3ColumnOutcome calculate(V3ColumnInput input, V3NeuralSeed seed, MaterialCatalog catalog, double screen, ColdStart cold, Runnable checkpoint) {
        var warm = warm(seed, input.componentBasis());
        return MaterialRuntime.with(catalog, input.packageId(), () -> V3DrumAsSolved.within(warm, () -> V3RatedTrays.solve(input, warm, (asked, from) -> {
            if (cold == ColdStart.CLASSICAL) return V3ColumnCalculator.calculateWithStrategy(asked, checkpoint::run, V3SolveStrategy.AGGRESSIVE, from, screen);
            var outcome = from == null ? null : V3ColumnCalculator.calculateWithStrategy(asked, checkpoint::run, V3SolveStrategy.AGGRESSIVE, from, screen);
            if (!(outcome instanceof V3ColumnOutcome.Success)) outcome = V3ColumnCalculator.calculate(asked, checkpoint::run, 0, 0, LEARNED_START, V3NeuralRegistry.bundled().bind(catalog, asked), screen);
            return outcome;
        }), outcome -> outcome, (first, late) -> late));
    }

    /**
     * How a column solve with no usable seed starts ({@link #calculate}).
     * <ul>
     * <li>{@code CLASSICAL}: V3's fast first solve, the classical chain at the gameplay closure, and V3's own cold chain after
     * a warm pass that does not answer: the running column's.</li>
     * <li>{@code LEARNED}: the learned start at the strict closure, also after a warm pass that does not answer: the process
     * simulator's, which solves a cold column in a sixth to a ninth of the classical chain's checkpoints (B1 of the
     * 2026-11-13 review).</li>
     * </ul>
     * One choice for both (the learned start where a model binds) is decision 16 of that review's plan; it moves the running
     * column's published states from the gameplay closure to the strict one, so it is taken with its own measurement.
     */
    public enum ColdStart { CLASSICAL, LEARNED }

    /** The learned start, on the budget the game ships with. */
    private static final V3InitializationOptions LEARNED_START = new V3InitializationOptions(V3InitializationOptions.Mode.LNN_FIRST,
            V3InitializationOptions.WetStart.AUTO, 16, V3InitializationOptions.DEFAULT_BUDGET_POLLS, V3InitializationOptions.Correction.PROGRESS);

    /**
     * The shares of the set points' pumparound duties a solve tries, in order, after a failure {@link #retried} (package 6 of
     * batch 2026-11-17-column-cold-feed), after the job's fallbacks and the set duties themselves. On the default crude
     * at the set draws: half solves every feed from 470 to 580 K, a quarter from 530 K, a tenth from 565 K, 1 % none of them.
     * The duties a column holds at one feed temperature are a window: more than its heat allows above, too little liquid for
     * its draws below. On the vacuum unit of batch 2026-12-22-test-world-vacuum-unit that is 55 to 65 % at 608 K and 65 to 95 %
     * at 643 K, so 65 % runs it between the feeds that half (to 605 K) and all of the duty (from 645 K) do.
     */
    static final double[] PUMPAROUND_SHARES = {.5, .65, .25, .1};

    /** Whether a failed solve is tried again at a share of its pumparounds: V3's cooling bound, a nonconvergence, or the singular step one ends on. */
    static boolean retried(V3ColumnOutcome.Failure failure) {
        return failure.coolingBound() || failure.code() == com.wormzjl.icheme.science.column.v3.V3SolverFailureCode.NONCONVERGENCE
                || failure.code() == com.wormzjl.icheme.science.column.v3.V3SolverFailureCode.LINEAR_SOLVE_FAILURE;
    }

    /**
     * The shares of the set points' side draws a solve tries, in order, after its duties and the rise in pressure all failed with
     * its draws standing ({@link #lowered}): a tray gives no more liquid than arrives on it, and a dry one gives nothing. U-500's T-501 (batch
     * 2026-12-23-test-world-hydroprocessing) on oil three tenths converted, half of what its draws are set for, solves from four
     * fifths of them down, on oil a tenth converted from three fifths. The default crude at 480 K solves at half of them.
     */
    static final double[] DRAW_SHARES = {.75, .5, .25, .1};
    private static final double LEAST_DRAWS = DRAW_SHARES[DRAW_SHARES.length - 1];

    /**
     * The part of the liquid its draw trays hold without draws ({@link #supply}) that a share of the draws is tried up to. What a
     * draw takes boils no more under its tray and does not come back as reflux, so a column gives less than it holds: on a hundred
     * feeds of T-501, raw to half converted, 230 to 350 °C over half its steam and all of it, no share over .63 of it solved, and
     * one that does not solve costs up to thirty times what the column without draws does.
     */
    static final double DRAW_SUPPLY = 2. / 3;

    /** A solve, the pumparound duties, J/mol, it was asked at, and the last duties that failed with the side draws standing ({@link V3ColumnOutcome.Failure#drawBound}), or null. */
    record AtDuties(V3ColumnOutcome outcome, double[] duties, double[] drawn) {}

    /** A solve, its pumparound duties, J/mol, and its share of the set points' side draws. */
    record AtDraws(V3ColumnOutcome outcome, double[] duties, double draws) {}

    /** V3 at pumparound duties, J/mol, and a share of the set points' side draws, 0 for none. */
    interface DrawSolve {
        V3ColumnOutcome at(double[] duties, double draws);
    }

    /**
     * The share of side draws {@code draws} the trays of a column solved at {@code solvedShare} of them hold the liquid for: from the top down, each
     * draw tray's liquid over what is drawn from it and from the trays above, the least of them, with what it gives already.
     */
    static double supply(V3ColumnOutcome.Success solved, double solvedShare, List<V3SideDrawSpec> draws) {
        var nodes = solved.result().inspection().orElseThrow().nodes();
        double share = Double.POSITIVE_INFINITY, drawn = 0;
        for (var draw : draws.stream().sorted(java.util.Comparator.comparingInt(V3SideDrawSpec::trayNumber)).toList()) {
            drawn += draw.molarFlowMolPerSecond();
            share = Math.min(share, nodes.get(draw.trayNumber()).liquidMolPerSecond() / drawn);
        }
        return solvedShare + share;
    }

    /** {@link #supply} of a solve at a share of the draws. */
    interface DrawSupply {
        double of(V3ColumnOutcome.Success solved, double share);
    }

    /**
     * The solve at the set points' side draws, {@code whole} as it always ran; where that fails with its draws standing, the column without
     * them, at the last duties that failed so, or at the least share where that does not solve; where neither does, no share is tried and the
     * first failure stands. It says what the draw trays hold: of {@link #DRAW_SHARES}, those within {@link #DRAW_SUPPLY} of its {@code supply}
     * are tried in order, the first that solves; where none does, the column runs as it was solved, its trays dry for the draws or all but
     * (batch 2026-12-25-amine-absorption). A solve that succeeds without all this is untouched.
     *
     * <p>{@code cold}: a running column's solve from nothing, which fails on its draws at ten to thirty times the work of the column without
     * them, more than the solve's time allows. There the column without draws goes first, and the set draws are not tried where they are over
     * what its trays hold; the next solve starts from this one's answer and begins with them.
     *
     * <p>With a table in force at lowered draws, {@code standing} under 1, the set
     * points' draws are asked once at the {@code asked} duties, so a feed that brings the liquid again gets them back at the next solve;
     * then the standing share at {@code fallbacks}, whose last solved there; then the shares under it. A table without draws asks as one
     * with all of them.
     */
    static AtDraws lowered(double[] asked, List<double[]> fallbacks, double standing, boolean cold, java.util.function.Supplier<AtDuties> whole,
                           DrawSolve solve, DrawSupply supply) {
        AtDuties full;
        double[] duties;
        V3ColumnOutcome undrawn = cold && standing == 1 ? solve.at(asked, 0) : null;
        if (undrawn instanceof V3ColumnOutcome.Success solved && DRAW_SUPPLY * supply.of(solved, 0) < 1) {
            full = null;
            duties = asked;
        } else if (standing < 1) {
            full = descend(asked, List.of(), q -> solve.at(q, 1), (q, failure) -> false, q -> null);
            if (full.outcome() instanceof V3ColumnOutcome.Success) return new AtDraws(full.outcome(), full.duties(), 1);
            var kept = descend(asked, fallbacks, q -> solve.at(q, standing), (q, failure) -> false, q -> null);
            if (kept.outcome() instanceof V3ColumnOutcome.Success) return new AtDraws(kept.outcome(), kept.duties(), standing);
            duties = kept.drawn();
        } else {
            full = whole.get();
            duties = full.drawn();
        }
        if (duties != null && (full == null || !(full.outcome() instanceof V3ColumnOutcome.Success))) {
            double least = 0;
            var base = undrawn != null && Arrays.equals(duties, asked) ? undrawn : solve.at(duties, least);
            if (!(base instanceof V3ColumnOutcome.Success) && LEAST_DRAWS < standing) base = solve.at(duties, least = LEAST_DRAWS);
            if (base instanceof V3ColumnOutcome.Success solved) {
                double most = DRAW_SUPPLY * supply.of(solved, least);
                for (double share : DRAW_SHARES) {
                    if (share >= standing || share > most || share <= least) continue;
                    var tried = solve.at(duties, share);
                    if (tried instanceof V3ColumnOutcome.Success) return new AtDraws(tried, duties, share);
                }
                return new AtDraws(base, duties, least);
            }
        }
        return new AtDraws(full.outcome(), full.duties(), 1);
    }

    /**
     * The solve at {@code asked} duties; after a failure {@link #retried}, at each of {@code ladder} in order, the first that
     * solves. Where none does, the rise in pressure, a whole cold chain and its legs more, runs once: at the first duties
     * whose failure {@code mayRise}, the asked ones except where the column's heat bounds them (fault 47 of batch
     * 2026-12-23-test-world-hydroprocessing). Where that fails too, the first failure stands.
     */
    static AtDuties descend(double[] asked, List<double[]> ladder, java.util.function.Function<double[], V3ColumnOutcome> solve,
            java.util.function.BiPredicate<double[], V3ColumnOutcome.Failure> mayRise, java.util.function.Function<double[], V3ColumnOutcome> rise) {
        var first = solve.apply(asked);
        if (!(first instanceof V3ColumnOutcome.Failure failure)) return new AtDuties(first, asked, null);
        double[] rising = mayRise.test(asked, failure) ? asked : null, drawn = failure.drawBound() ? asked : null;
        if (retried(failure)) {
            var failed = new ArrayList<double[]>(List.of(asked));
            for (double[] duties : ladder) {
                if (failed.stream().anyMatch(q -> Arrays.equals(q, duties))) continue;
                failed.add(duties);
                var tried = solve.apply(duties);
                if (!(tried instanceof V3ColumnOutcome.Failure next)) return new AtDuties(tried, duties, drawn);
                if (next.drawBound()) drawn = duties;
                if (rising == null && mayRise.test(duties, next)) rising = duties;
            }
        }
        var risen = rising == null ? null : rise.apply(rising);
        return risen instanceof V3ColumnOutcome.Success ? new AtDuties(risen, rising, drawn) : new AtDuties(first, asked, drawn);
    }

    /** {@code note} with {@code more} after it. */
    private static String with(String note, String more) {
        return note.isEmpty() ? more : note + "; " + more;
    }

    /** {@code design}'s side draws at {@code ratios} times {@code rate}, mol/s; none at a rate of 0. */
    private static List<V3SideDrawSpec> draws(V3ColumnInput design, double[] ratios, double rate) {
        var out = new ArrayList<V3SideDrawSpec>();
        if (rate > 0) for (int j = 0; j < design.sideDraws().size(); j++) out.add(new V3SideDrawSpec(design.sideDraws().get(j).trayNumber(), ratios[j] * rate));
        return out;
    }

    /** {@code design}'s pumparounds at the duties per mole {@code ratios} (J/mol, column sign) at the feed {@code rate}, mol/s. */
    private static List<V3PumparoundSpec> pumparounds(V3ColumnInput design, double[] ratios, double rate) {
        var out = new ArrayList<V3PumparoundSpec>();
        for (int j = 0; j < design.pumparounds().size(); j++) {
            var p = design.pumparounds().get(j);
            out.add(new V3PumparoundSpec(p.returnTray(), p.drawTray(), ratios[j] * rate, p.split()));
        }
        return out;
    }

    /**
     * A column's condenser duty, W (column sign: removed is negative), as the closure of its energy on one basis (C5 of the
     * 2026-11-13 simplifications): what leaves ({@code out}) less what enters ({@code in}), the reboiler's duty and the
     * pumparounds' (each W, column sign). The running column closes on the network's enthalpies of the feed it took and the
     * products it prices; the simulator's column block on its streams, which are the same network flashes, so the sheet's heat
     * balance closes on the duty the block reports. V3's own duty differs from it by the two property packages' basis gap and
     * stays beside it ({@code Solved.solvedCondenser}, the block's display).
     */
    public static double closure(double out, double in, double reboiler, double pumparounds) {
        return out - in - reboiler - pumparounds;
    }

    /**
     * {@code seed} where the warm route can take it, else null. A seed with modelled free water is refused by the warm route and
     * sends a seeded solve down the strict cold chain (C1 review, section 3): such an input solves with no seed, the fast first
     * solve. A seed on another compound list (the feed island grew since, or the sheet's feed crossed the water rule) is dropped
     * too: it is state, and the warm route needs the same basis.
     */
    static V3NeuralSeed warm(V3NeuralSeed seed, V3ComponentBasis basis) {
        if (seed == null || !seed.input().componentBasis().equals(basis)) return null;
        for (boolean wet : seed.wetTrays()) if (wet) return null;
        return seed;
    }

    /**
     * Whether feed water at {@code t} K enters as a steam feed at the feed tray (Q9; C4 of batch 2026-11-13-codebase-review):
     * V3's own steam admission ({@code V3ColumnProblemResolver}), on its curve (Wagner-Pruss) at its injection pressure on
     * the nominal profile, inside the water data, at least {@link #SUPERHEAT} above saturation. Above the critical pressure,
     * or below the triple point's, nothing saturates and V3 admits no steam. So the decision and V3's check never disagree.
     */
    static boolean steamAtFeedTray(MaterialCatalog.Water water, V3ColumnInput design, double t) {
        if (!(t >= water.triplePoint() && t <= water.maximumTemperature())) return false;
        int tray = Math.min(design.feedStageNumber(), design.stageCount());
        double injection = design.topPressurePascal() + Math.max(0, tray - 1) * design.stagePressureDropPascal();
        try {
            return !(t < V3WaterProperties.saturationTemperatureKelvin(water, injection) + SUPERHEAT);
        } catch (IllegalArgumentException noSaturation) {
            return false;
        }
    }

    /** The refusal of a start whose feed island does not carry the design's compounds {@code lacking} (F): their count and the first three. */
    static String lacking(List<String> lacking) {
        var named = String.join(", ", lacking.subList(0, Math.min(3, lacking.size())));
        return String.format(java.util.Locale.ROOT, "the feed line does not carry %d of the design's compounds yet (%s%s)", lacking.size(), named, lacking.size() > 3 ? ", ..." : "");
    }

    /** An absorber's solve ({@link AbsorberColumn}) on trays of {@code water}, else with both streams on the package's own model. */
    private static Outcome absorber(Job asked, FluidThermodynamics model, String packageId, List<String> world, boolean water, double kelvin, Runnable checkpoint) {
        var job = water ? joined(asked, own(model, world, asked.taken().solvent().moles(), asked.taken().ions()), world, kelvin) : asked;
        var taken = job.taken();
        double[] gas = taken.feed(), solvent = taken.solvent().moles();
        var compounds = new java.util.TreeSet<>(model.compounds());
        for (int i = 0; i < world.size(); i++) if (gas[i] + solvent[i] > 0 && !world.get(i).equals(SplitTable.WATER)) compounds.add(world.get(i));
        if (water) for (double[] stream : List.of(gas, solvent)) compounds.addAll(WaterTrays.carried(model.whole().catalog(), world, stream));
        var wet = model.whole().on(compounds, true);
        var catalog = water ? wet.catalog() : model.whole().on(compounds, false).catalog();
        return MaterialRuntime.with(wet.catalog(), packageId, () -> {
            var axis = wet.components();
            int[] at = axis.stream().mapToInt(world::indexOf).toArray();
            double[] own = Arrays.stream(at).mapToDouble(i -> gas[i]).toArray(), lean = Arrays.stream(at).mapToDouble(i -> solvent[i]).toArray();
            double rate = Arrays.stream(own).sum(), solventRate = Arrays.stream(lean).sum();
            var design = job.design();
            var answer = AbsorberColumn.solve(wet, catalog, world, at, design, job.setpoints(),
                    new AbsorberColumn.Inlet(own, taken.feedEnthalpy() * rate, job.feedPressure(), design.furtherFeeds().getFirst().temperatureKelvin()),
                    new AbsorberColumn.Inlet(lean, taken.solvent().enthalpy() * solventRate, job.solventPressure(), design.feedTemperatureKelvin()),
                    water, taken.strongAnion(), taken.strongCation(), taken.dirt(), job.lagged(), checkpoint);
            if (!(answer.outcome() instanceof V3ColumnOutcome.Success success)) {
                var failure = (V3ColumnOutcome.Failure) answer.outcome();
                return new Failed(failure.code().name() + ": " + failure.summary());
            }
            var table = answer.table();
            var met = table.meet(gas, solvent);
            double coldest = Double.POSITIVE_INFINITY;
            for (int k = 0; k < 2; k++) {
                var product = table.products().get(k);
                double[] all = product.port() == Port.OFF_GAS ? met.top() : met.bottom(), moles = Arrays.stream(at).mapToDouble(i -> all[i]).toArray();
                double watts = 0;
                for (int i = 0; i < all.length; i++) watts += answer.enthalpy()[k][i] * all[i];
                coldest = Math.min(coldest, product.temperature());
                var solid = frozen(wet, product.temperature(), product.pressure(), moles, watts, checkpoint);
                if (solid != null) return new Frozen(product.port().name().toLowerCase(java.util.Locale.ROOT), solid, product.temperature());
            }
            var inspection = success.result().inspection().orElse(null);
            var cold = inspection == null ? null : coldestTray(wet, inspection, coldest, checkpoint);
            if (cold != null) return cold;
            var advisories = new ArrayList<>(success.result().acceptanceAudit().advisoryEvidence());
            if (answer.notice() != null) advisories.addFirst(answer.notice());
            return new Solved(table, answer.enthalpy(), null, 0, success.diagnostics().solvePath(), "", inspection, advisories, List.of(), answer.next(), answer.settled());
        });
    }

    private static Outcome solve(Job job, FluidThermodynamics model, String packageId, double screen, Runnable checkpoint, boolean onAxis,
                                 MaterialCatalog catalog, boolean wet, double known) {
        var design = job.design();
        // The model's list (the feed island's compounds, water last) and the world list the accounts are on.
        var axis = model.components();
        var world = model.whole().components();
        int m = axis.size(), water = axis.indexOf(SplitTable.WATER);
        int[] at = new int[m];
        for (int i = 0; i < m; i++) at[i] = world.indexOf(axis.get(i));
        var taken = job.taken();
        double[] worldFeed = taken.feed();
        if (worldFeed.length != world.size()) throw new IllegalArgumentException("The feed taken is on the world list");
        double[] feed = new double[m];
        for (int i = 0; i < m; i++) feed[i] = worldFeed[at[i]];
        double rate = taken.feedRate();
        if (!(rate > 0)) return new Failed("no feed");
        // A start solves the design's feed (F of batch 2026-11-27-port-lines-and-desalter-unit): a compound of it the feed
        // island does not carry would drop out of the solve, so the start is refused, naming them, until the island carries
        // them (the column grows it, ColumnOperation.compounds). Before, an island carrying none of them gave an empty feed.
        if (job.trigger() == DriftBands.Trigger.START) {
            var lacking = new ArrayList<String>();
            for (int i = 0; i < worldFeed.length; i++) if (worldFeed[i] > 0 && !axis.contains(world.get(i))) lacking.add(world.get(i));
            if (!lacking.isEmpty()) return new Failed(lacking(lacking));
        }
        double feedPressure = job.feedPressure();
        // The feed's temperature: its taken enthalpy where it enters (the job's pressure).
        SolventFeed solvent = null;
        boolean gasless = false;
        java.util.function.DoubleUnaryOperator specific = kelvin -> specific(model, kelvin, feedPressure, feed, checkpoint);
        if (wet) {
            double network = Double.isNaN(taken.feedEnthalpy()) ? design.feedTemperatureKelvin() : temperature(specific, taken.feedEnthalpy(), design.feedTemperatureKelvin());
            if (Double.isNaN(network)) return new Failed("the feed's enthalpy has no temperature");
            var on = WaterTrays.on(axis);
            solvent = new SolventFeed(model, packageId, design, on, feed, taken.strongAnion(), taken.strongCation(), feedPressure, network, checkpoint);
            gasless = solvent.gasless();
            specific = solvent::specific;
        }
        double h = Double.isNaN(taken.feedEnthalpy()) ? specific.applyAsDouble(design.feedTemperatureKelvin()) : taken.feedEnthalpy();
        // The flash that found the trays' liquid stands at the same temperature.
        double t = Double.isNaN(known) || Double.isNaN(taken.feedEnthalpy()) ? temperature(specific, h, design.feedTemperatureKelvin()) : known;
        if (Double.isNaN(t)) return new Failed("the feed's enthalpy has no temperature");
        double feedSlope = specific.applyAsDouble(t + .5) - specific.applyAsDouble(t - .5);
        // The V3 input: the network's package on the model's list, the feed by component id, the design's trays and ratios at the taken rate.
        var basis = solvent != null ? solvent.basis() : V3PengRobinsonThermo.fromRegisteredPackage(packageId).componentBasis();
        double[] flows = solvent != null ? solvent.flows() : new double[basis.componentCount()];
        if (solvent == null) for (int c = 0; c < flows.length; c++) {
            int i = axis.indexOf(basis.componentId(c));
            if (i >= 0 && (i != water || onAxis)) flows[c] = feed[i];
        }
        // On the axis a steam row with a flow is refused (W5 D2, owner choice 2 a): steam would model that water a second time. Water
        // trays take it as a feed of the axis itself (V3ColumnInput.withSteamOnAxis).
        if (onAxis && !wet) for (var s : job.taken().steam()) if (s.rate() > 0) return new Failed(V3ColumnProblemResolver.STEAM_WITH_WATER_ON_AXIS);
        var steamFeeds = new ArrayList<V3SteamFeedSpec>();
        double[] steamRatios = new double[taken.steam().size()];
        var designSteam = design.steamFeeds();
        if (taken.steam().size() != designSteam.size()) throw new IllegalArgumentException("One steam taken per design steam");
        double[] steamT = new double[designSteam.size()];
        for (int j = 0; j < designSteam.size(); j++) {
            var s = taken.steam().get(j);
            steamRatios[j] = s.rate() / rate;
            if (!(s.rate() > 0) || water < 0) continue;
            double[] steam = new double[m];
            steam[water] = s.rate();
            double p = job.steamPressures()[j];
            steamT[j] = Double.isNaN(s.enthalpy()) ? s.temperature() : temperature(model, steam, p, s.enthalpy(), s.temperature(), checkpoint);
            if (Double.isNaN(steamT[j])) return new Failed("the steam's enthalpy has no temperature");
            steamFeeds.add(new V3SteamFeedSpec(designSteam.get(j).stageNumber(), s.rate(), steamT[j]));
            if (wet) solvent.steam(s.rate(), steamT[j], Double.isNaN(s.enthalpy()) ? model.flashTP(steamT[j], p, steam, checkpoint).enthalpy() : s.enthalpy() * s.rate());
        }
        // Clean water, as a stripper gets before its sour water comes: all that rises condenses and comes back, so the feed is what leaves.
        if (gasless) return through(WaterTrays.NO_GAS, true, job, solvent, model, world, at, worldFeed, h, t, feedSlope, steamRatios, steamT);
        // Feed water enters as a steam feed at the feed tray (Q9) where it is superheated there; else it borrows its row.
        String note = "";
        if (!onAxis && water >= 0 && feed[water] > 0) {
            boolean superheated = steamAtFeedTray(catalog.requirePackage(packageId).water(), design, t);
            if (superheated && steamFeeds.size() < V3ColumnInput.MAX_STEAM_FEEDS)
                steamFeeds.add(new V3SteamFeedSpec(design.feedStageNumber(), feed[water], t));
            else note = superheated ? "feed water: no steam feed left, it follows the distillate" : "feed water below steam at the feed tray: it follows the distillate";
        }
        var setpoints = job.setpoints();
        double[] drawRatios = setpoints.drawsPerFeed();
        // At the duties the job asks (L4): the set points' at a start or an edit, the relaxed ones that follow the coolers otherwise.
        double[] paRatios = job.pumparounds();
        var chemistry = solvent == null ? null : solvent.chemistry();
        // F1b: what foams the solvent stands in the solved flood, where the trays are rated.
        var foaming = solvent == null || !(design.columnDiameterMetres() > 0) ? null : solvent.foaming(packageId, taken.dirt());
        // All of the condensate goes back where the column is built so. Oil trays keep no water that condenses with it.
        boolean returned = design.specifications().stream().anyMatch(V3ColumnSpecification.TotalReflux.class::isInstance);
        if (returned && !onAxis && water >= 0 && (feed[water] > DriftBands.NEW_COMPONENT * rate || Arrays.stream(steamRatios).anyMatch(ratio -> ratio > 0))) return new Failed(WaterTrays.NO_OUTLET);
        V3ColumnSpecification reflux = returned ? new V3ColumnSpecification.TotalReflux() : new V3ColumnSpecification.OrganicRefluxRatio(setpoints.refluxRatio());
        java.util.function.BiFunction<double[], Double, V3ColumnInput> inputAt = (duties, share) -> new V3ColumnInput(design.schemaVersion(), packageId, design.assayId(), basis, flows, t, design.stageCount(), design.feedStageNumber(),
                design.topPressurePascal(), design.stagePressureDropPascal(),
                List.of(new V3ColumnSpecification.CondenserOutletTemperature(setpoints.condenserTemperature()),
                        reflux,
                        new V3ColumnSpecification.ReboilerDuty(setpoints.reboilerPerFeed() * rate)),
                draws(design, drawRatios, share * rate), steamFeeds, pumparounds(design, duties, rate), design.columnDiameterMetres()).withChemistry(chemistry).withSteamOnAxis().withFoaming(foaming == null ? null : foaming.request());
        var warm = warm(job.seed(), basis);
        // Every solve of the ladder is on the rate law's trays, as a column's without pumparounds and as its sheet's.
        DrawSolve solve = (duties, share) -> MaterialRuntime.with(catalog, packageId, () -> V3RatedTrays.solve(inputAt.apply(duties, share), warm,
                (asked, from) -> V3ColumnCalculator.calculateWithoutPressureRise(asked, checkpoint::run, V3SolveStrategy.AGGRESSIVE, from, screen)));
        double[] askedDuties = paRatios;
        java.util.function.Supplier<AtDuties> atSetDraws;
        if (design.pumparounds().isEmpty()) atSetDraws = () -> {
            var first = calculate(inputAt.apply(askedDuties, 1.0), job.seed(), catalog, screen, ColdStart.CLASSICAL, checkpoint);
            return new AtDuties(first, askedDuties, first instanceof V3ColumnOutcome.Failure failure && failure.drawBound() ? askedDuties : null);
        };
        else {
            // Pumparounds over what a cold feed's column holds (package 6 of batch 2026-11-17-column-cold-feed): a feed that brings
            // less vapour than they ask stops V3 on the bound of the cooling against the column's heat, or does not converge (on
            // the default crude at 470 to 530 K: a draw tray's liquid). First the job's fallbacks, the last of them the duties of
            // the table in force: a duty that climbs back to its set point ends at the last that solves, not at a share below it.
            // Then the set points': asked duties under them were cut for a colder feed, or follow a short cooler (L4), and a
            // column that passes its feed books no duty, so nothing raises them again. Then the shares. The vacuum unit of
            // batch 2026-12-22-test-world-vacuum-unit, cut to half at 600 K, solved at 650 K at its set duties and at no lower
            // share, and passed its feed for good.
            double[] set = setpoints.pumparoundsPerFeed();
            var ladder = new ArrayList<double[]>(job.fallbacks());
            ladder.add(set);
            for (double share : PUMPAROUND_SHARES) ladder.add(Arrays.stream(set).map(q -> q * share).toArray());
            atSetDraws = () -> descend(askedDuties, ladder, duties -> solve.at(duties, 1),
                    (duties, failure) -> V3ColumnCalculator.mayRiseInPressure(inputAt.apply(duties, 1.0), failure),
                    duties -> MaterialRuntime.with(catalog, packageId, () -> V3RatedTrays.solve(inputAt.apply(duties, 1.0), warm,
                            (asked, from) -> V3ColumnCalculator.calculatePressureRise(asked, checkpoint::run, V3SolveStrategy.AGGRESSIVE, from, screen))));
        }
        boolean fromNothing = warm == null && job.trigger() != DriftBands.Trigger.START && !design.sideDraws().isEmpty() && design.pumparounds().isEmpty();
        // The whole ladder first with the drum's phase checked and a reflux; only what none of it solves stands otherwise.
        var answered = V3DrumAsSolved.within(warm, () -> lowered(askedDuties, job.fallbacks(), job.draws(), fromNothing, atSetDraws, solve, (solved, share) -> supply(solved, share, draws(design, drawRatios, rate))),
                AtDraws::outcome, (first, late) -> new AtDraws(late, first.duties(), first.draws()));
        var outcome = answered.outcome();
        if (!Arrays.equals(askedDuties, answered.duties())) {
            paRatios = answered.duties();
            double[] set = setpoints.pumparoundsPerFeed();
            double share = 1;
            for (int j = 0; j < set.length; j++) if (set[j] != 0) share = Math.min(share, paRatios[j] / set[j]);
            if (share < 1) note = with(note, String.format(java.util.Locale.ROOT, "pumparounds at %.0f %% of their duty: the column's heat", 100 * share));
        }
        if (answered.draws() == 0) note = with(note, "no side draws: their trays are dry");
        else if (answered.draws() < 1) note = with(note, String.format(java.util.Locale.ROOT, "side draws at %.0f %% of their set points: their trays' liquid", 100 * answered.draws()));
        var input = inputAt.apply(paRatios, answered.draws());
        double boiling = solvent == null ? Double.NaN : solvent.boiling(packageId, t, h);
        // The table on the world list, its reference the state taken.
        int worldWater = world.indexOf(SplitTable.WATER);
        double[] z = new double[world.size()];
        for (int i = 0; i < z.length; i++) z[i] = worldFeed[i] / rate;
        var reference = new SplitTable.Reference(z, h, feedSlope, steamRatios, rate / setpoints.designFeedRate(), setpoints, t, steamT, paRatios);
        if (outcome instanceof V3ColumnOutcome.Failure failure) {
            String reason = failure.code().name() + ": " + failure.summary();
            if (!failure.diagnostics().solvePath().equals(V3ColumnOutcome.SUMP_BOILING_PATH) || Double.isNaN(boiling)) return new Failed(reason);
            return through(reason, false, job, solvent, model, world, at, worldFeed, h, t, feedSlope, steamRatios, steamT);
        }
        var success = (V3ColumnOutcome.Success) outcome;
        // A liquid that would settle into two is a notice, never a failure (W5 D5).
        if (onAxis && solvent == null) {
            var settling = ColumnWater.settling(catalog, model, success.result(), checkpoint);
            String two = (settling.trays().isEmpty() ? "" : "two liquids on trays " + settling.trayList())
                    + (settling.distillate() ? (settling.trays().isEmpty() ? "" : "; ") + "the distillate would settle into two liquids" : "");
            if (!two.isEmpty()) note = with(note, two);
        }
        var solved = SplitTable.of(world, boilingPoints(model.whole().catalog(), packageId, world), input, success.result(), reference);
        // On water trays the solve's streams are apparent moles: the table takes the network's apart and binds them again.
        if (solvent != null) solved = solvent.table(solved, at, boiling, t);
        if (foaming != null) solved = solved.withSolvent(solved.solvent().withFoaming(foaming));
        // Each product's partial molar enthalpies and the closure on the network's basis.
        double[] pooled = worldFeed.clone();
        double in = h * rate;
        for (int j = 0; j < designSteam.size(); j++) {
            var s = taken.steam().get(j);
            if (!(s.rate() > 0) || water < 0) continue;
            double[] steam = new double[m];
            steam[water] = s.rate();
            pooled[worldWater] += s.rate();
            double p = job.steamPressures()[j];
            in += Double.isNaN(s.enthalpy()) ? model.flashTP(steamT[j], p, steam, checkpoint).enthalpy() : s.enthalpy() * s.rate();
        }
        double[][] split = solved.split(pooled);
        double[][] enthalpy = new double[split.length][];
        double out = 0, tested = Double.POSITIVE_INFINITY;
        var sump = SplitTable.Sump.NONE;
        int bottoms = solved.product(Port.BOTTOMS, 0);
        for (int k = 0; k < split.length; k++) {
            var product = solved.products().get(k);
            double n = Arrays.stream(split[k]).sum();
            double[] moles = n > 0 ? split[k] : pooled, own = new double[m];
            for (int i = 0; i < m; i++) own[i] = moles[at[i]];
            // One flash per product (C2): its enthalpy per mass at its solved state prices each compound by its molar mass,
            // exact at the solved composition. A compound off the list takes the product's enthalpy per mole.
            double held = 0, mass = 0;
            for (int i = 0; i < m; i++) {
                held += own[i];
                mass += own[i] * model.molecularWeight(i);
            }
            var flashed = solvent == null ? model.flashTP(product.temperature(), product.pressure(), own.clone(), checkpoint) : null;
            var priced = solvent == null ? null : solvent.price(product, own, t);
            double whole = solvent == null ? flashed.enthalpy() : priced.enthalpy();
            // The sump (WP7d): the normal level's volume over the solve's cross-section, and the bottoms' liquid volume per
            // mole from this flash. None at a prescribed drop (no diameter) or with no liquid.
            if (k == bottoms && n > 0 && input.columnDiameterMetres() > 0) {
                double liquid = solvent == null ? FluidThermodynamics.liquidStreamVolume(flashed) : priced.liquidVolume();
                if (liquid > 0) sump = new SplitTable.Sump(com.wormzjl.icheme.science.equipment.ColumnTrays.sumpVolume(input.columnDiameterMetres()), liquid / held);
            }
            // A product that holds a crystal at its solved state: a compound solidifies in the column (owner D6), no table.
            if (n > 0) tested = Math.min(tested, product.temperature());
            var solid = n > 0 ? frozen(model, product.temperature(), product.pressure(), own, whole, checkpoint) : null;
            if (solid != null) return new Frozen(product.port().name().toLowerCase(java.util.Locale.ROOT), solid, product.temperature());
            enthalpy[k] = new double[world.size()];
            Arrays.fill(enthalpy[k], whole / held);
            for (int i = 0; i < m; i++) enthalpy[k][at[i]] = whole / mass * model.molecularWeight(i);
            for (int i = 0; i < world.size(); i++) out += enthalpy[k][i] * split[k][i];
        }
        var solvedInspection = success.result().inspection().orElse(null);
        var cold = solvedInspection == null ? null : coldestTray(model, solvedInspection, tested, checkpoint);
        if (cold != null) return cold;
        double[] pa = solved.pumparoundPerFeed();
        double paTotal = 0;
        for (double q : pa) paTotal += q * rate;
        double condenser = closure(out, in, solved.reboilerPerFeed() * rate, paTotal) / rate;
        var record = solved.solvent();
        // A condenser that condenses nothing takes no duty: what the two property packages differ by goes to the bottoms' heat. On oil trays the superheat
        // a condenser just above the dew point takes, of 1 K or so, goes there too: a duty that small closes no balance.
        if (record != null ? solved.condenserPerFeed() == 0 || condenser >= 0 : solved.product(Port.DISTILLATE, 0) < 0) {
            double bottomsEnergy = 0;
            for (int i = 0; i < world.size(); i++) bottomsEnergy += enthalpy[bottoms][i] * split[bottoms][i];
            double factor = (bottomsEnergy - condenser * rate) / bottomsEnergy;
            for (int i = 0; i < world.size(); i++) enthalpy[bottoms][i] *= factor;
            condenser = 0;
            if (record != null) record = record.withIdle(true);
        }
        double cooled = switch (job.condenser()) {
            case EXCHANGER -> condenser;
            case AIR_COOLER -> 0;
            case AIR_THEN_WATER -> trim(model, success.result().inspection().orElseThrow(), basis, axis, setpoints.condenserTemperature(), condenser * rate, checkpoint) / rate;
            case NONE -> throw new IllegalArgumentException("A column without a condenser is an absorber");
        };
        // An outlet's booking difference is the water's below this temperature, the air's at or above it (the owner's "divide by temperature").
        double waterBelow = switch (job.condenser()) {
            case EXCHANGER -> SplitTable.WATER_ALWAYS;
            case AIR_COOLER, NONE -> SplitTable.WATER_NEVER;
            case AIR_THEN_WATER -> HeatSides.AIR_SPLIT_TEMPERATURE;
        };
        // The air's surface per feed at each fan step (U2): an air cooler's from the top to the receiver, air then water's to the split.
        double[] air = job.condenser() == ColumnComponents.Condenser.EXCHANGER ? new double[0]
                : airArea(model, success.result().inspection().orElseThrow(), basis, axis, setpoints.condenserTemperature(), job.condenser() == ColumnComponents.Condenser.AIR_THEN_WATER, rate, checkpoint);
        // The worst tray's flood per mol/s of feed and the solved drop's split (W3.1, W3.3): none at a prescribed drop.
        var hydraulics = success.result().trayHydraulics().orElse(null);
        var flood = hydraulics == null ? SplitTable.Flood.NONE : new SplitTable.Flood(hydraulics.maximumFloodFraction() / rate, hydraulics.maximumFloodTray(),
                hydraulics.vaporLimited(), hydraulics.totalDryPascal(), hydraulics.totalLiquidPascal());
        // Each pumparound's draw tray as solved (W4): its cooler's utility leaves the approach below it. Node n is tray n.
        var inspection = success.result().inspection().orElse(null);
        double[] drawTemperatures = new double[inspection == null ? 0 : input.pumparounds().size()];
        for (int j = 0; j < drawTemperatures.length; j++) drawTemperatures[j] = inspection.nodes().get(input.pumparounds().get(j).drawTray()).temperatureKelvin();
        var table = new SplitTable(solved.axis(), solved.products(), solved.reboilerPerFeed(), pa, condenser, reference, solved.held(), cooled, waterBelow, air, flood, drawTemperatures, sump, record);
        var curves = new ArrayList<HeatCurve>();
        for (int j = 0; j < drawTemperatures.length; j++) curves.add(drawCurve(model, inspection.nodes().get(input.pumparounds().get(j).drawTray()), basis, axis, solvent != null, checkpoint));
        var advisories = success.result().acceptanceAudit().advisoryEvidence();
        String said = solvent != null ? solvent.notice() : WaterTrays.holdsAmine(world, worldFeed) ? WaterTrays.CARRIED : null;
        if (said != null) {
            advisories = new ArrayList<>(advisories);
            advisories.addFirst(said);
        }
        return new Solved(table, enthalpy, success.result().warmSeed().orElse(null), solved.condenserPerFeed() * rate,
                success.diagnostics().solvePath(), note, success.result().inspection().orElse(null), advisories, curves);
    }

    /**
     * The duty an air-then-water condenser's water trim takes, W (column sign, removed: negative), of the whole
     * {@code condenser} duty ({@code COOLER_MODEL_PLAN.md} section 6): the overhead, the top tray's vapour with its water
     * vapour, cooled at the condenser's pressure from the split ({@link HeatSides#airSplit}) to the receiver. None where the
     * split is the receiver, the whole where it is the top vapour, never beyond the whole. The air takes the rest. The simulator's
     * column block reads its condenser's water share here too ({@code ColumnUnit}), so the sheet and the world split alike.
     */
    public static double trim(FluidThermodynamics model, com.wormzjl.icheme.science.column.v3.V3ColumnInspection inspection, com.wormzjl.icheme.science.column.v3.V3ComponentBasis basis,
                       List<String> axis, double receiver, double condenser, Runnable checkpoint) {
        double[] overhead = overhead(inspection, basis, axis);
        double p = inspection.nodes().getFirst().pressurePascal();
        return trim(inspection.nodes().get(1).temperatureKelvin(), receiver, condenser, t -> model.flashTP(t, p, overhead.clone(), checkpoint).enthalpy());
    }

    /** The coldest a pumparound's draw liquid is sampled at, K: a cooler's water rarely enters colder (L5). */
    static final double DRAW_CURVE_LOW = 300;

    /**
     * A pumparound's draw liquid as its cooler meets it (L5 of batch 2026-11-17-column-cold-feed): the draw tray's oil liquid
     * (V3's inspection node, as {@link #airArea} reads the overhead) at the tray's pressure, from {@link #DRAW_CURVE_LOW} (or
     * 10 K under the tray where it stands colder) to the tray's temperature, on default films. Null where the tray holds no
     * oil liquid or the curve does not sample; where the trays hold water ({@code solvent}) all of its liquid. On the worker, with the solve.
     */
    static HeatCurve drawCurve(FluidThermodynamics model, com.wormzjl.icheme.science.column.v3.V3ColumnInspection.Node tray, com.wormzjl.icheme.science.column.v3.V3ComponentBasis basis,
                               List<String> axis, boolean solvent, Runnable checkpoint) {
        int water = solvent ? -1 : axis.indexOf(SplitTable.WATER);
        double[] liquid = new double[axis.size()];
        double total = 0;
        var x = tray.liquidFractions();
        for (int c = 0; c < basis.componentCount(); c++) {
            int i = axis.indexOf(basis.componentId(c));
            if (i >= 0 && i != water) {
                liquid[i] += x.get(c);
                total += x.get(c);
            }
        }
        double top = tray.temperatureKelvin();
        if (!(total > 0) || !(top > 0)) return null;
        try {
            return HeatCurve.sample(model, liquid, tray.pressurePascal(), Math.min(DRAW_CURVE_LOW, top - 10), top, HeatCurve.Films.DEFAULT, model.defaultParticles(), checkpoint);
        } catch (IllegalArgumentException | IllegalStateException none) {
            return null;
        }
    }

    /**
     * The overhead, mol/s on the axis: the top tray's vapour (V3's inspection node 1) with its water vapour. Where the trays hold water it
     * is on the column's axis, so it is in the tray's own vapour.
     */
    static double[] overhead(com.wormzjl.icheme.science.column.v3.V3ColumnInspection inspection, com.wormzjl.icheme.science.column.v3.V3ComponentBasis basis, List<String> axis) {
        var top = inspection.nodes().get(1);
        int water = axis.indexOf(SplitTable.WATER);
        double[] overhead = new double[axis.size()];
        var y = top.vaporFractions();
        for (int c = 0; c < basis.componentCount(); c++) {
            int i = axis.indexOf(basis.componentId(c));
            if (i >= 0 && (i != water || inspection.input().chemistry() != null)) overhead[i] += top.vaporMolPerSecond() * y.get(c);
        }
        if (water >= 0) overhead[water] += top.waterVaporMolPerSecond();
        return overhead;
    }

    /**
     * An air condenser's bare tube per mol/s of feed, m², at each fan step of {@link SplitTable#airArea} (U2, {@code COOLER_MODEL_PLAN.md}
     * section 8): the overhead marched at the condenser's pressure from the top tray down to the air's outlet against 25 °C air, with the
     * films of the world's air coolers at that speed ({@link HeatSides#airFilms}), every tube row meeting fresh air. The outlet is the
     * receiver, or the split of an air-then-water condenser ({@code trimmed}); none where the overhead arrives there already; the most
     * a double holds where the air cannot reach it.
     */
    static double[] airArea(FluidThermodynamics model, com.wormzjl.icheme.science.column.v3.V3ColumnInspection inspection, com.wormzjl.icheme.science.column.v3.V3ComponentBasis basis,
                            List<String> axis, double receiver, boolean trimmed, double rate, Runnable checkpoint) {
        double[] overhead = overhead(inspection, basis, axis), area = new double[SplitTable.FAN_STEPS + 1];
        double top = inspection.nodes().get(1).temperatureKelvin(), outlet = trimmed ? HeatSides.airSplit(top, receiver) : receiver;
        if (outlet >= top || !(rate > 0)) return area;
        if (outlet <= HeatSides.AIR_TEMPERATURE) {
            Arrays.fill(area, Double.MAX_VALUE);
            return area;
        }
        double[] weights = model.molecularWeights();
        double mass = 0;
        for (int i = 0; i < overhead.length; i++) mass += overhead[i] * weights[i];
        var curve = HeatCurve.sample(model, overhead, inspection.nodes().getFirst().pressurePascal(), outlet, top, HeatSides.airFilms(1), model.defaultParticles(), checkpoint);
        double in = curve.enthalpy(curve.knots() - 1), out = curve.enthalpy(0);
        for (int k = 0; k <= SplitTable.FAN_STEPS; k++)
            area[k] = exposure(curve.withFilms(HeatSides.airFilms(k / (double) SplitTable.FAN_STEPS)), in, out) * mass / rate;
        return area;
    }

    /** The bare tube per kg/s, m² s/kg, that brings a stream on {@code curve} from {@code in} down to {@code out} (J/kg) against 25 °C air: a bisection of the march. */
    static double exposure(HeatCurve curve, double in, double out) {
        double low = 0, high = 1;
        while (curve.march(in, 1, high, HeatSides.AIR_TEMPERATURE) > out) {
            low = high;
            high *= 2;
            if (high > 1e12) return Double.MAX_VALUE;
        }
        for (int i = 0; i < 60 && high - low > 1e-9 * high; i++) {
            double middle = (low + high) / 2;
            if (curve.march(in, 1, middle, HeatSides.AIR_TEMPERATURE) > out) low = middle;
            else high = middle;
        }
        return high;
    }

    /**
     * The trim's duty, W (column sign), from the top vapour's and the receiver's temperatures, the whole {@code condenser}
     * duty and the overhead's enthalpy at a temperature, W: the overhead from the split to the receiver, bounded by the whole.
     */
    static double trim(double top, double receiver, double condenser, java.util.function.DoubleUnaryOperator enthalpy) {
        if (!(condenser < 0)) return 0;
        double split = HeatSides.airSplit(top, receiver);
        if (split <= receiver) return 0;
        if (split >= top) return condenser;
        return Math.max(condenser, Math.min(0, enthalpy.applyAsDouble(receiver) - enthalpy.applyAsDouble(split)));
    }

    /** The temperature at which {@code moles} at {@code p} has the specific enthalpy {@code h}, from {@code guess}: a secant on the model; NaN where none. */
    static double temperature(FluidThermodynamics model, double[] moles, double p, double h, double guess, Runnable checkpoint) {
        return temperature(kelvin -> specific(model, kelvin, p, moles, checkpoint), h, guess);
    }

    /** The temperature at which {@code specific} is {@code h}, J/mol, from {@code guess}: a secant; NaN where none. */
    static double temperature(java.util.function.DoubleUnaryOperator specific, double h, double guess) {
        double t = guess, h0 = specific.applyAsDouble(t);
        double slope = specific.applyAsDouble(t + 1) - h0;
        for (int i = 0; i < TEMPERATURE_ITERATIONS && Math.abs(h - h0) > 1e-9 * Math.max(1, Math.abs(h)); i++) {
            if (!(slope > 0) || !Double.isFinite(slope)) return Double.NaN;
            double next = Math.max(t * .5, Math.min(t * 1.5, t + (h - h0) / slope));
            double hn = specific.applyAsDouble(next);
            if (next != t) slope = (hn - h0) / (next - t);
            t = next;
            h0 = hn;
        }
        return Math.abs(h - h0) > 1e-6 * Math.max(1, Math.abs(h)) ? Double.NaN : t;
    }

    public static double[][] copy(double[][] rows) {
        double[][] out = new double[rows.length][];
        for (int k = 0; k < rows.length; k++) out[k] = rows[k].clone();
        return out;
    }

    /** The model's specific enthalpy of {@code moles} at {@code t}, {@code p}, J/mol. */
    private static double specific(FluidThermodynamics model, double t, double p, double[] moles, Runnable checkpoint) {
        return model.flashTP(t, p, moles.clone(), checkpoint).enthalpy() / Arrays.stream(moles).sum();
    }

    /** The axis components' normal boiling points, K: the package's records, water at 373.15 K. */
    static double[] boilingPoints(MaterialCatalog catalog, String packageId, List<String> axis) {
        double[] tb = new double[axis.size()];
        Arrays.fill(tb, Double.NaN);
        for (var p : catalog.requirePackage(packageId).properties()) {
            int i = axis.indexOf(p.component());
            if (i >= 0) tb[i] = p.normalBoilingPoint();
        }
        int water = axis.indexOf(SplitTable.WATER);
        if (water >= 0) tb[water] = 373.15;
        for (int i = 0; i < tb.length; i++) if (Double.isNaN(tb[i])) throw new IllegalArgumentException("No boiling point for " + axis.get(i));
        return tb;
    }
}
