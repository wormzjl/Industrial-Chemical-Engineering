package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.catalyst.Activity;
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.catalyst.Regeneration;
import com.wormzjl.icheme.science.catalyst.Wear;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.plant.port.PortAccounts;
import com.wormzjl.icheme.science.reaction.Reaction;
import com.wormzjl.icheme.science.reactor.BedBands;
import com.wormzjl.icheme.science.reactor.BedCycle;
import com.wormzjl.icheme.science.reactor.BedSolve;
import com.wormzjl.icheme.science.reactor.BedStream;
import com.wormzjl.icheme.science.reactor.BedTable;
import com.wormzjl.icheme.science.reactor.EngineBedThermo;
import com.wormzjl.icheme.science.reactor.Oxidation;
import com.wormzjl.icheme.science.reactor.ReactorDesign;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.LongFunction;

/**
 * The trickle-bed reactor units' cycles. A reactor holds no fluid: every {@link #CYCLE_TICKS} of committed online time, once the islands of its four nozzles
 * have booked through the cycle's tick, a cycle runs on the server thread, arithmetic
 * only ({@link BedCycle#step}):
 * <ol>
 * <li>it takes the feed and hydrogen accounts whole and the quench account's available share, each times the effluent account's
 * room; on the catalyst the oxygen in them burns their hydrogen, then what else burns ({@link Oxidation}), and the bed works on
 * what that leaves, at the heat it gave;</li>
 * <li>with oil in it ({@link #OIL_SHARE}), catalyst in a zone and a table in force, the bed converts what it took (each distributor's quench at its
 * flow set, within its valve's capacity and what the account holds); gas alone passes, and sulfides or strips the catalyst at
 * the temperature it comes in at ({@link #gassed}), or, with oxygen to spare, burns its coke ({@link #burn}), with no table; else the intake passes
 * unconverted, the quench at its sets, and the reactor says why;</li>
 * <li>it debits the three inlet accounts, credits the effluent account with the moles, tags and energy, and books what the bed
 * made, the heat and the tags consumed ({@link WorldTopologyLedger#converted});</li>
 * <li>it hands the zones' deposits to the wear ({@link #wear}), keeps the readings for the page, and, where it took oil, asks
 * a new table when a band moves ({@link BedBands}); a table applies {@link #APPLY_TICKS} after it was asked, or at the first cycle
 * after it is in where the worker is later than that: the bed runs on the table in force until then, or passes its oil with
 * none. One is in flight at a time.</li>
 * </ol>
 * A table is of the catalyst it was solved on: a load, an unload or a burn drops it ({@link #dropTables}).
 * A compound the table in force does not carry (it first came after the job) passes the bed as it came. Mass, components,
 * tags and energy move between the accounts or are booked as made: exact by construction. The reactor only simulates:
 * nothing here searches for a temperature, a flow or a size.
 */
public final class ReactorOperation implements LoggedUnitCut.Cycles {
    /** A cycle each 5 s of online time, the column's. */
    public static final int CYCLE_TICKS = PortAccounts.CYCLE_TICKS;
    /** A table applies at the second cycle after it was asked, as a desalter's does. */
    public static final int APPLY_TICKS = 2 * CYCLE_TICKS;
    /** The least spacing of two tables where the band is not urgent or the last one was refused, ticks. */
    public static final int SPACING_TICKS = 600;
    /** The notices a unit's status names. */
    public static final String NO_SET = "NO SET PRESSURE", NO_CATALYST = "NO CATALYST", WAITING = "WAITING FOR TABLE",
            TABLE_REFUSED = "TABLE REFUSED", EFFLUENT_FULL = "EFFLUENT FULL", CYCLE_FAILED = "CYCLE FAILED", OXYGEN_BURNS = "OXYGEN BURNS",
            BURNING = "BURNING", BURN_WAITING = "BURN WAITING", DATA_RANGE = "OUTSIDE DATA RANGE";
    /**
     * The share of a cycle's intake by mass from which its petroleum cuts count as oil. Below it (the trace a recycled hydrogen
     * carries) the reactor runs as on gas alone, on no table, and the cuts pass as they came.
     */
    public static final double OIL_SHARE = 1e-4;
    /** The heating by the oxygen burnt in the intake from which the reactor says so ({@code OXYGEN_BURNS}), K. */
    public static final double OXYGEN_RISE = 1;
    /** A petroleum cut's heat capacity where a cycle weighs its inlets' temperatures, J/(kg K): a hot oil's, about. */
    private static final double CUT_CAPACITY = 2600;

    /** Where the tables are solved: on a worker, the outcome handed back on the server thread (null: the worker did not finish it). */
    public interface Solves {
        /** Submits {@code inputs} on {@code model} for unit {@code unit}; false where the service refuses it now. */
        boolean submit(long unit, FluidThermodynamics model, BedSolve.Inputs inputs, Consumer<Answer> done);
    }

    /**
     * A worker's answer: the table, and the bed's outlet state at the table's reference intake (the wall's contents; null where the table was refused or that flash failed) with its water's pH.
     */
    public record Answer(BedSolve.Outcome outcome, @org.jetbrains.annotations.Nullable FluidThermodynamics.State wall, double pH) {
        public Answer {
            Objects.requireNonNull(outcome);
        }
        /** An answer without a wall. */
        Answer(BedSolve.Outcome outcome) { this(outcome, null, Double.NaN); }
    }

    /**
     * A table on {@code model} and, where it is solved, its outlet state: the effluent of the reference intake (feed, hydrogen
     * and every quench the job named, one second's) flashed at the last zone's outlet temperature and the outlet pressure set.
     * The wall reads it. Run off the server thread; a cancellation passes through.
     */
    public static Answer solve(FluidThermodynamics model, BedSolve.Inputs inputs, Runnable checkpoint) {
        var outcome = BedSolve.solve(inputs, new EngineBedThermo(model), checkpoint, BedSolve.BUDGET);
        var wall = outcome instanceof BedSolve.Solved s ? wall(s.table(), inputs, model, checkpoint) : null;
        return wall == null ? new Answer(outcome) : new Answer(outcome, wall, com.wormzjl.icheme.science.fluid.network.WaterReadings.of(wall, wall.totals(), null, model));
    }

    private static FluidThermodynamics.State wall(BedTable table, BedSolve.Inputs in, FluidThermodynamics model, Runnable checkpoint) {
        var a = table.axis();
        var quench = BedStream.empty(a.components().size(), a.tags().size());
        for (var q : in.quench()) quench = quench.plus(q);
        try {
            if (com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.ENABLED) com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.bedWallSteps.increment();
            var result = BedCycle.step(table, new BedCycle.Taken(in.feed(), in.hydrogen(), quench, 1), Double.POSITIVE_INFINITY, in.design());
            var zones = table.zones();
            return model.equilibriumTP(zones.get(zones.size() - 1).outletKelvin(), in.design().sets().outletPascal(), result.effluent().moles(), checkpoint, null);
        } catch (IllegalArgumentException | ArithmeticException | IndexOutOfBoundsException refused) {
            return null;
        }
    }

    /** Solves each table at once on the calling thread: a test world's, or a world with no worker service. */
    public static final Solves INLINE = (unit, model, inputs, done) -> {
        done.accept(solve(model, inputs, () -> { }));
        return true;
    };

    private final ReactorCut cut;
    private final WorldTopologyLedger topology;
    private final IslandCoordinator coordinator;
    private final LongFunction<Long> owner;
    private final FluidThermodynamics world;
    private final List<String> axis;
    private final double[] weights;
    /** Which of the world's components are petroleum cuts. */
    private final boolean[] cuts;
    private final TagModel tags;
    /** The oxygen's law on the world's list, made at its first oxygen. */
    private Oxidation oxidation;
    private final List<Reaction> records;
    private Solves solves = INLINE;
    private Integrity integrity;
    /** The cycles that could not convert ({@link #CYCLE_FAILED}): a table the cycle could not apply, or a result not finite. */
    private long failed;
    /** What each cycle booked, told as it is booked (the tests' closure; none in a world). */
    private Observer observer;
    /** A refused submit is asked again this many ticks later, not at every decision. */
    static final int RESEND_TICKS = 20;

    /** What a cycle booked: what it made (moles on the world list), the heat (J), the tags consumed (kg by id), and the moles its effluent's clamp at 0 minted. */
    interface Observer {
        void booked(long unit, double[] made, double heat, Map<String, Double> consumed, double[] clamped);
    }

    /**
     * A table asked at {@code tick}, applying at {@code applyAt}: its job, the model and the layout it is solved on (the
     * registration's when it was asked, or when restored). Its solve inputs are built when it is handed to the worker, not
     * held while it waits.
     */
    static final class Pending {
        final ReactorUnit.Job job;
        final FluidThermodynamics model;
        final FluidDeviceSpec.Reactor layout;
        /** Of a saved run: the cycle its table applies at waits for it, so a load goes on as if the world had not stopped. */
        final boolean restored;
        BedSolve.Outcome outcome;
        FluidThermodynamics.State wall;
        double pH;
        boolean submitted, retried, answered;
        long nextTry = Long.MIN_VALUE;

        Pending(ReactorUnit.Job job, FluidThermodynamics model, FluidDeviceSpec.Reactor layout, boolean restored) {
            this.job = job;
            this.model = model;
            this.layout = layout;
            this.restored = restored;
        }
    }

    /** The table in force: its job, the layout it was solved on, the table, and each of its components' index on the world list. */
    record InForce(ReactorUnit.Job job, FluidDeviceSpec.Reactor layout, BedTable table, int[] world, FluidThermodynamics model,
                   @org.jetbrains.annotations.Nullable com.wormzjl.icheme.science.fluid.network.PassiveNetwork.Reservoir wall, Wearing wearing) {
        /** What it was solved on. */
        BedTable.Intake intake() {
            return new BedTable.Intake(mass(job.feed()), mass(job.hydrogen()), job.quench().stream().mapToDouble(this::mass).toArray());
        }

        private double mass(ReactorUnit.Flow flow) {
            var axis = table.axis();
            var moles = flow.moles();
            double kg = 0;
            for (int i = 0; i < moles.length; i++) {
                int k = axis.components().indexOf(job.compounds().get(i));
                if (k >= 0) kg += moles[i] * axis.molarMass(k);
            }
            return kg;
        }

        /** Whether each of the world's {@code components} is on the table's axis. */
        boolean[] carried(int components) {
            var out = new boolean[components];
            for (int w : world) if (w >= 0) out[w] = true;
            return out;
        }
    }

    /**
     * What the page and the channels read of a unit's last cycle: its readings, conditions and notices; the intake's mass
     * flows, the quench's by distributor (0 for a mass of at most {@link ReactorCut#TRACE_KG} a cycle: it is booked, and is no
     * flow). The readings are null on a cycle that passed its oil unconverted or took no feed and no hydrogen: the bed holds
     * no heat, so a stopped one has no temperature to read. A cycle on gas alone reads temperatures only.
     */
    public record Shown(long tick, BedCycle.Readings readings, Set<BedCycle.Condition> conditions, Set<BedTable.Notice> table, List<String> notices,
                        double feedKilogramsPerSecond, double hydrogenKilogramsPerSecond, boolean converting, double[] zoneActivity, double[] zoneMouthFill,
                        double hydrogenPerFeed, double[] quenchKilogramsPerSecond) {
        /** Whether the cycle took feed, hydrogen or quench: the reactor is running. */
        public boolean intake() {
            double quench = 0;
            for (double v : quenchKilogramsPerSecond) quench += v;
            return feedKilogramsPerSecond > 0 || hydrogenKilogramsPerSecond > 0 || quench > 0;
        }

        /** No zone readings, no hydrogen use and no quench. */
        public Shown(long tick, BedCycle.Readings readings, Set<BedCycle.Condition> conditions, Set<BedTable.Notice> table, List<String> notices,
                     double feedKilogramsPerSecond, double hydrogenKilogramsPerSecond, boolean converting) {
            this(tick, readings, conditions, table, notices, feedKilogramsPerSecond, hydrogenKilogramsPerSecond, converting, new double[0], new double[0], Double.NaN, new double[0]);
        }
    }

    /** A zone's sulfided share below which the bed raises {@code NOT_SULFIDED}: the share its activity scales with. */
    public static final double SULFIDED_LEVEL = .9;

    /** One unit's run (state). */
    static final class Run {
        final long unit;
        long nextCycle, lastAsked = Long.MIN_VALUE / 2;
        InForce table;
        final ArrayDeque<Pending> pending = new ArrayDeque<>();
        /** Why the last table asked was refused; null once one is in force on the intake again. */
        String refusal;
        Shown shown;
        /** What the bed took when its ports last moved, on the table in force; null before the first cycle on it ({@link #stand}). */
        BedTable.Intake stood;

        Run(long unit, long nextCycle) {
            this.unit = unit;
            this.nextCycle = nextCycle;
        }
    }

    private final Map<Long, Run> runs = new TreeMap<>();
    /**
     * The runs by their next cycle, then unit: the due pass and the schedule read its head, not every run. A
     * run's {@code nextCycle} changes only while it is out of this set.
     */
    private final TreeSet<Run> byCycle = new TreeSet<>(Comparator.<Run>comparingLong(r -> r.nextCycle).thenComparingLong(r -> r.unit));
    /** The cycle's dense tag rows, reused by every unit's cycle on the engine thread: the effluent's and the quench's. */
    private double[][] outWork, quenchWork;
    /** The runs holding a table not yet accepted by the worker: the only ones a decision resends. */
    private final Set<Run> unsent = new LinkedHashSet<>();
    private boolean booked, cycling;

    ReactorOperation(ReactorCut cut, WorldTopologyLedger topology, IslandCoordinator coordinator, LongFunction<Long> owner, FluidThermodynamics world) {
        this.cut = cut;
        this.topology = topology;
        this.coordinator = coordinator;
        this.owner = owner;
        this.world = world;
        axis = List.copyOf(world.components());
        weights = world.molecularWeights();
        cuts = new boolean[axis.size()];
        for (int i = 0; i < cuts.length; i++) cuts[i] = !axis.get(i).equals(CubicPhaseEvaluator.WATER) && "petroleum_fraction".equals(world.catalog().name(axis.get(i)).kind());
        tags = world.tagModel();
        records = world.catalog().bedReactions();
    }

    /** Where this world's tables are solved (by default at once, on the calling thread). */
    public void solves(Solves value) {
        solves = Objects.requireNonNull(value);
    }

    /**
     * Process hours in one catalyst year: a zone ages {@code 8760 / }this many process hours in each process hour,
     * as a wall does in a corrosion year. The world sets it from {@code catalyst.yearProcessHours}.
     */
    public static final double YEAR_PROCESS_HOURS = 500;
    private java.util.function.DoubleSupplier yearHours = () -> YEAR_PROCESS_HOURS;

    void catalystYear(java.util.function.DoubleSupplier value) {
        yearHours = Objects.requireNonNull(value);
    }

    /**
     * The catalyst of {@code reactor} is no longer the one its tables were solved on (a load or an unload,
     * {@link ReactorCatalyst#changed}; a burn; a layout's zones): the table in force and the one in flight go, from its run and
     * from its saved state, and its next cycle that takes oil asks one. Runs no cycle.
     */
    void dropTables(long reactor) {
        var r = runs.get(reactor);
        if (r != null) {
            r.table = null;
            r.stood = null;
            r.refusal = null;
            r.pending.clear();
            unsent.remove(r);
        }
        var u = topology.reactor(reactor);
        var s = u == null ? null : u.state();
        if (s != null && (s.inForce() != null || !s.pending().isEmpty()))
            topology.reactor(u.withState(new ReactorUnit.State(s.nextCycle(), null, List.of(), s.lastAsked(), s.logs())));
    }

    /** Where the catalyst a changed layout has no room for goes ({@link #fit}). */
    interface CatalystDrop {
        /** Gives {@code zones} (each a whole number of items) out of reactor {@code reactor} as items; false where it cannot now, and they stay. */
        boolean drop(long reactor, List<ReactorUnit.Zone> zones);
    }

    private CatalystDrop catalystDrop = (reactor, zones) -> false;

    void catalystDrop(CatalystDrop value) {
        catalystDrop = Objects.requireNonNull(value);
    }

    /** What each cycle books is told to {@code value} (the tests' closure); null: to nothing. */
    void observe(Observer value) {
        observer = value;
    }

    /** Where the units' walls wear; null: they do not. */
    void integrity(Integrity value) {
        integrity = value;
    }

    private SimulationTime time() {
        return coordinator.time();
    }

    private boolean tagged() {
        return tags.tagCount() > 0;
    }

    // ---------------- runs ----------------

    /** Unit {@code reactor}'s run, made where it has none: from its saved state where it holds one this world can use. */
    @Override public Run unit(long reactor) {
        var r = runs.get(reactor);
        if (r != null) return r;
        r = restore(reactor);
        runs.put(reactor, r);
        byCycle.add(r);
        schedule();
        return r;
    }

    @Override public boolean cycledThrough(long reactor, long tick) {
        return unit(reactor).nextCycle > tick;
    }

    @Override public long nextCycle(long reactor) {
        var r = runs.get(reactor);
        return r == null ? Long.MAX_VALUE : r.nextCycle;
    }

    /** Unit {@code reactor}'s next cycle for a replay's bound, read without restoring its run (as {@link DesalterOperation#cycleDue}). */
    @Override public long cycleDue(long reactor) {
        var r = runs.get(reactor);
        if (r != null) return r.nextCycle;
        var u = topology.reactor(reactor);
        var s = u == null ? null : u.state();
        return s == null ? Long.MAX_VALUE : s.nextCycle();
    }

    @Override public void forget(long reactor) {
        var r = runs.remove(reactor);
        if (r != null) {
            unsent.remove(r);
            byCycle.remove(r);
        }
        fitted.remove(reactor);
    }

    /** The run of a unit from its saved state: its next cycle, its logs, and each table it had asked, asked again to apply at its tick. */
    private Run restore(long reactor) {
        var u = topology.reactor(reactor);
        var s = u == null ? null : u.state();
        if (s == null) return new Run(reactor, PortAccounts.cycleAfter(coordinator.now()));
        var r = new Run(reactor, PortAccounts.cycleAt(s.nextCycle()));
        r.lastAsked = s.lastAsked();
        cut.restore(reactor, s.logs());
        var reg = topology.active().get(reactor);
        if (ReactorCut.cut(reg)) {
            var saved = new ArrayList<ReactorUnit.Job>();
            if (s.inForce() != null) saved.add(s.inForce());
            saved.addAll(s.pending());
            for (var job : saved) {
                var p = pending(job, reg);
                if (p != null) r.pending.addLast(p);
            }
            if (!r.pending.isEmpty()) unsent.add(r);
        }
        return r;
    }

    /**
     * A job's pending table on this world, solved on the registration's layout; null where its compounds are no longer this
     * world's or its zones and distributors are not the registration's (a layout changed while the world was away: the job is
     * dropped and the next cycle asks a table from the current facts). Nothing escapes it.
     */
    private Pending pending(ReactorUnit.Job job, WorldTopologyLedger.Registration reg) {
        try {
            var x = reg.spec().reactor();
            if (job.zones().size() != x.zones() || job.quenchSets().length != x.zones() - 1) return null;
            var model = model(job.compounds());
            if (!model.components().equals(job.compounds())) return null;
            return new Pending(job, model, x, true);
        } catch (RuntimeException refused) {
            return null;
        }
    }

    /**
     * Whether a table solved on layout {@code a} is one on {@code b}: diameter, zones and their heights, distributors and valves,
     * thermowells. The zones' capacities do not enter: a table reads the catalyst a zone holds.
     */
    static boolean sameLayout(FluidDeviceSpec.Reactor a, FluidDeviceSpec.Reactor b) {
        return a.diameter() == b.diameter() && Arrays.equals(a.zoneHeights(), b.zoneHeights())
                && a.quenchMask() == b.quenchMask() && Arrays.equals(a.valveCapacities(), b.valveCapacities()) && Arrays.equals(a.wellZones(), b.wellZones())
                && Arrays.equals(a.wellDepths(), b.wellDepths());
    }

    private FluidThermodynamics model(List<String> compounds) {
        boolean water = compounds.contains(CubicPhaseEvaluator.WATER);
        return world.on(compounds.stream().filter(c -> !c.equals(CubicPhaseEvaluator.WATER)).toList(), water);
    }

    /** A unit's state into the ledger after each cycle, so a save carries it. */
    private void save(Run r) {
        var pending = new ArrayList<ReactorUnit.Job>();
        for (var p : r.pending) pending.add(p.job);
        topology.reactor(cut.unit(r.unit).withState(new ReactorUnit.State(r.nextCycle, r.table == null ? null : r.table.job, pending, r.lastAsked, cut.logs(r.unit))));
    }

    // ---------------- the schedule ----------------

    private void schedule() {
        long now = coordinator.now(), next = Long.MAX_VALUE;
        // A run that is due and waits (its ports, its table) is asked again a cycle from now; the earliest later one at its own.
        if (!byCycle.isEmpty() && byCycle.first().nextCycle <= now) next = now + CYCLE_TICKS;
        for (var r : byCycle) {
            if (r.nextCycle <= now) continue;
            next = Math.min(next, r.nextCycle);
            break;
        }
        coordinator.schedule(IslandScheduler.Kind.REACTOR_CYCLE, next, this::due);
    }

    @Override public void booked() {
        booked = true;
    }

    @Override public void decide() {
        if (cycling) return;
        resend();
        if (booked) {
            booked = false;
            due();
        }
    }

    private void due() {
        if (cycling) return;
        cycling = true;
        try {
            long now = coordinator.now();
            // The due runs, in unit order as before the index.
            var due = new ArrayList<Run>();
            for (var r : byCycle) {
                if (r.nextCycle > now) break;
                due.add(r);
            }
            due.sort(Comparator.comparingLong(r -> r.unit));
            for (var r : due) {
                if (runs.get(r.unit) != r) continue;
                while (r.nextCycle <= now && portsThrough(r, r.nextCycle) && applied(r, r.nextCycle)) {
                    boolean counting = com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.ENABLED;
                    long bytes = counting ? com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.allocatedBytes() : 0;
                    cycle(r, r.nextCycle);
                    if (counting) {
                        com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.reactorCycles.increment();
                        com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.reactorCycleBytes.add(com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.allocatedBytes() - bytes);
                    }
                    byCycle.remove(r);
                    long tick = r.nextCycle;
                    r.nextCycle += CYCLE_TICKS;
                    // a run the cycle forgot (its unit gone) stays out of the index
                    if (runs.get(r.unit) != r) break;
                    byCycle.add(r);
                    save(r);
                    cut.cycled(r.unit, tick);
                }
            }
        } finally {
            cycling = false;
        }
        schedule();
    }

    private boolean portsThrough(Run r, long tick) {
        for (var n : ReactorCut.Nozzle.values()) {
            Long island = owner.apply(ReactorCut.identity(r.unit, n, true));
            if (island != null && !coordinator.through(island, tick)) return false;
        }
        return true;
    }

    /**
     * Installs each outcome applying at or before {@code tick} that is in, in order (a refused one keeps the table in force).
     * False where the cycle at {@code tick} must wait: for a table of a saved run. A table that is late on the worker holds
     * no cycle: it is installed at the first one after it is in.
     */
    private boolean applied(Run r, long tick) {
        while (!r.pending.isEmpty() && r.pending.peekFirst().job.applyAt() <= tick) {
            var p = r.pending.peekFirst();
            if (!p.submitted) submit(r, p);
            if (!p.answered) return !p.restored;
            r.pending.removeFirst();
            switch (p.outcome) {
                case BedSolve.Solved solved when solved.table().zones().size() == p.layout.zones() -> {
                    r.stood = null;
                    r.table = new InForce(p.job, p.layout, solved.table(), worldIndex(solved.table().axis().components()), p.model, wall(r.unit, p),
                            wearing(p, solved));
                    r.refusal = null;
                }
                case BedSolve.Solved solved -> r.refusal = "the table has " + solved.table().zones().size() + " zones and its layout " + p.layout.zones();
                case BedSolve.Refused refused -> r.refusal = refused.reason();
            }
        }
        return true;
    }

    private int[] worldIndex(List<String> components) {
        var out = new int[components.size()];
        for (int k = 0; k < out.length; k++) out[k] = axis.indexOf(components.get(k));
        return out;
    }

    /**
     * Hands {@code p} to the worker, its inputs built now; a refusal (the queue full, the unit's job busy) is
     * asked again {@link #RESEND_TICKS} later. Inputs that cannot be built are the job's refusal.
     */
    private void submit(Run r, Pending p) {
        BedSolve.Inputs inputs;
        try {
            inputs = inputs(p.job, p.model, p.layout);
        } catch (RuntimeException refused) {
            answer(r, p, new Answer(new BedSolve.Refused("its inputs: " + refused.getMessage())));
            return;
        }
        p.submitted = solves.submit(r.unit, p.model, inputs, answer -> done(r, p, answer));
        if (!p.submitted) {
            p.nextTry = coordinator.now() + RESEND_TICKS;
            unsent.add(r);
        }
    }

    /** Each run holding a table the worker has not accepted, asked again where its spacing has passed. */
    private void resend() {
        if (unsent.isEmpty()) return;
        long now = coordinator.now();
        for (var r : List.copyOf(unsent)) {
            boolean waiting = false;
            if (runs.get(r.unit) == r) for (var p : List.copyOf(r.pending))
                if (!p.submitted && !p.answered) {
                    if (p.nextTry <= now) submit(r, p);
                    waiting |= !p.submitted;
                }
            if (!waiting) unsent.remove(r);
        }
    }

    /**
     * The wall's node for an answered job: its outlet state on the job's compounds, the inventory that state's moles
     * and energy in the registered vessel, its tags the reference effluent's where the job's model carries the table's tags.
     * Null with no state, or with the unit gone.
     */
    private com.wormzjl.icheme.science.fluid.network.PassiveNetwork.Reservoir wall(long unit, Pending p) {
        var reg = topology.active().get(unit);
        if (p.wall == null || reg == null) return null;
        var spec = reg.spec();
        var geometry = spec.geometry();
        var state = p.wall;
        var moles = new double[state.componentCount()];
        for (int i = 0; i < moles.length; i++) moles[i] = state.vaporAmountsView()[i] + state.liquidAmountsView()[i] + state.aqueousAmountsView()[i];
        var inventory = new com.wormzjl.icheme.science.fluid.network.PassiveNetwork.Inventory(geometry.capacity(), moles, state.internalEnergy(), SolidInventory.EMPTY,
                spec.levelHeight(), false, geometry, null, null, false);
        return new com.wormzjl.icheme.science.fluid.network.PassiveNetwork.Reservoir(unit, reg.device().position().y(), state,
                com.wormzjl.icheme.science.fluid.network.PassiveNetwork.NodeKind.RESERVOIR, inventory).withPH(p.pH);
    }

    /**
     * A table's outcome, on the server thread. The solve is bounded by its own step budget ({@link BedSolve#BUDGET}), the
     * same on every machine; a null comes only from a service that stopped or cancelled it, and is asked once
     * more, then refused.
     */
    private void done(Run r, Pending p, Answer answer) {
        if (runs.get(r.unit) != r || p.answered) return;
        if (answer == null && !p.retried) {
            p.retried = true;
            p.submitted = false;
            p.nextTry = coordinator.now();
            unsent.add(r);
            return;
        }
        answer(r, p, answer == null ? new Answer(new BedSolve.Refused("the worker service stopped it")) : answer);
    }

    private void answer(Run r, Pending p, Answer answer) {
        p.outcome = answer.outcome();
        p.wall = answer.wall();
        p.pH = answer.pH();
        p.answered = true;
        p.submitted = true;
        if (!cycling && r.nextCycle <= coordinator.now() && r.nextCycle >= p.job.applyAt()) due();
    }

    // ---------------- the port pressures ----------------

    /**
     * The pressure drop, Pa, between unit {@code reactor}'s inlet ports and its outlet by the table in force: the whole bed's
     * for the feed and the hydrogen, for the {@code quench} what lies below the first distributor that injects (0 for none).
     * NaN with no table, or before the first cycle on it.
     *
     * <p>It is the bed's own law at what its cycles take ({@link BedTable#dropBelow(int, BedTable.Intake, BedTable.Intake)}), not the
     * table's own number: a bed that takes nothing has none. A bed stopped on the drop of an oil surge kept its inlet above the reactor
     * before it, and since only oil asks a table, nothing ever flowed again (batch 2026-12-25-amine-absorption).
     */
    double drop(long reactor, boolean quench, FluidDeviceSpec.Reactor x) {
        var r = runs.get(reactor);
        if (r == null || r.table == null || r.stood == null) return Double.NaN;
        int first = -1;
        if (quench) {
            first = 0;
            while (first < x.zones() - 1 && !x.injects(first)) first++;
            if (first >= x.zones() - 1) return 0;
        }
        return r.table.table().dropBelow(first, r.table.intake(), r.stood);
    }

    /**
     * After a cycle of {@code r} that took {@code now}: its ports stand on that flow from here on where the bed's drop moved by more than {@link ReactorCut#STEP}, where nothing flows any
     * more, and on a new table. One flow for all of a bed's inlets, so they move together.
     */
    private static void stand(Run r, BedTable.Intake now) {
        if (r.table == null) return;
        double drop = r.table.table().dropBelow(-1, r.table.intake(), now);
        if (r.stood == null || drop == 0 || Math.abs(drop - r.table.table().dropBelow(-1, r.table.intake(), r.stood)) > ReactorCut.STEP) r.stood = now;
    }

    // ---------------- the cycle ----------------

    /** What an account gave a cycle: moles on the world list, energy, inert solids and tags (null untagged). */
    private record Take(double[] moles, double energy, SolidInventory solids, TagSet tags) {
        static Take of(UnitCut.Contents h, double share, TagModel model) {
            return new Take(h.moles(), h.energy(), h.solids(), h.tags()).times(share, model);
        }

        Take times(double share, TagModel model) {
            var m = moles.clone();
            for (int i = 0; i < m.length; i++) m[i] *= share;
            return new Take(m, energy * share, share == 1 ? solids : solids.scale(share), tags == null || share == 1 ? tags : times(tags, share, model));
        }

        static TagSet times(TagSet set, double share, TagModel model) {
            var kg = set.kg();
            for (var row : kg) for (int c = 0; c < row.length; c++) row[c] *= share;
            return model.adopt(kg);
        }
    }

    /** One cycle at online tick {@code tick}. */
    private void cycle(Run r, long tick) {
        var reg = topology.active().get(r.unit);
        if (!ReactorCut.cut(reg)) return;
        // the control loops' planned quench sets replace the stored ones for the cycle and the tables it asks
        var x = cut.planned(r.unit, reg.spec().reactor());
        fit(r.unit, reg.spec().reactor());
        double C = time().seconds(CYCLE_TICKS);
        var notices = new ArrayList<String>();
        var conditions = EnumSet.noneOf(BedCycle.Condition.class);
        var unit = cut.unit(r.unit);
        boolean catalyst = unit.zones().stream().anyMatch(ReactorUnit.Zone::holds);
        if (!(x.outletSet() > 0)) {
            notices.add(NO_SET + ": the reactor takes nothing until it has an outlet pressure set");
            conditions.add(BedCycle.Condition.NO_SET_PRESSURE);
            if (!catalyst) empty(notices, conditions);
            refusal(r, notices, conditions);
            r.shown = new Shown(tick, null, BedTable.enums(conditions, BedCycle.Condition.class), Set.of(), List.copyOf(notices), 0, 0, false);
            return;
        }
        double share = cut.room(r.unit, ReactorCut.Nozzle.EFFLUENT, tick);
        if (share < 1) notices.add(EFFLUENT_FULL + ": the effluent line takes less than the bed gives; its account fills");
        var feed = Take.of(cut.asOf(r.unit, ReactorCut.Nozzle.FEED, tick), share, tags);
        var hydrogen = Take.of(cut.asOf(r.unit, ReactorCut.Nozzle.HYDROGEN, tick), share, tags);
        var quenchHeld = Take.of(cut.asOf(r.unit, ReactorCut.Nozzle.QUENCH, tick), share, tags);

        double feedMass = PortAccounts.mass(weights, feed.moles()), hydrogenMass = PortAccounts.mass(weights, hydrogen.moles());
        double quenchShare = quenchShare(x, quenchHeld, C);
        // The oxygen in the intake burns on the catalyst; the bed works on what that leaves. The accounts are debited what they gave.
        var given = List.of(feed, hydrogen, quenchHeld);
        var fired = catalyst ? fired(r.unit, unit, feed, hydrogen, quenchHeld, quenchShare, C) : null;
        if (fired != null) {
            feed = fired.feed();
            hydrogen = fired.hydrogen();
            quenchHeld = fired.quench();
        }
        double carried = cuts(hydrogen.moles()), oilMass = cuts(feed.moles()) + carried;
        double intakeMass = feedMass + hydrogenMass + quenchShare * PortAccounts.mass(weights, quenchHeld.moles());
        boolean flowing = feedMass + hydrogenMass > ReactorCut.TRACE_KG, oil = oilMass > ReactorCut.TRACE_KG && oilMass >= OIL_SHARE * intakeMass;
        // Oxygen with nothing left to burn it in the intake burns the catalyst's coke and sulfide, on no table.
        int oxygen = axis.indexOf("Oxygen");
        boolean burning = catalyst && spareOxygen(feed, hydrogen, quenchHeld, quenchShare) > ReactorCut.TRACE_KG;
        if (!catalyst) empty(notices, conditions);
        else if (!burning && oil && r.table == null && r.refusal == null) {
            notices.add(WAITING + ": the bed's table is being solved; the intake passes unconverted");
            conditions.add(BedCycle.Condition.TABLE_WAITING);
        }
        // Oil converts on the bed's table; gas alone sulfides or strips the catalyst, on no table.
        boolean working = catalyst && !burning, converts = working && oil && r.table != null, gassing = working && !oil && flowing;

        // The whole cycle is computed first; the accounts are booked only after every number is checked finite.
        Booking b = null;
        BedCycle.CycleResult result = null;
        Worn worn = null;
        if (converts) {
            String failure = null;
            try {
                var t = r.table;
                int tagCount = t.table().axis().tags().size();
                var onFeed = onAxis(feed, t.world, tagCount);
                var onHydrogen = onAxis(hydrogen, t.world, tagCount);
                var onQuench = onAxis(quenchHeld, t.world, tagCount);
                long bed = com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.ENABLED ? com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.allocatedBytes() : 0;
                result = BedCycle.step(t.table(), new BedCycle.Taken(onFeed, onHydrogen, onQuench, C), Double.POSITIVE_INFINITY, design(x, unit, null));
                if (com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.ENABLED)
                    com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.reactorBedBytes.add(com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.allocatedBytes() - bed);
                b = converted(t, result, feed, hydrogen, quenchHeld, onFeed, onHydrogen, onQuench);
                // the catalyst's wear over the cycle, its sulfiding's gases folded into the one booking
                var bedAxis = t.table().axis();
                worn = wear(t, unit, BedCycle.oil(bedAxis.molarMass(), bedAxis.cutIndices(), onFeed, onHydrogen), C, b.moles());
                if (worn != null) b = b.worn(worn).coked(worn.coked(), cuts, tags.tags());
                String bad = b.notFinite();
                if (bad == null && worn != null) bad = worn.notFinite();
                else if (bad != null && worn != null && worn.notFinite() != null) bad = worn.notFinite();
                if (bad != null) failure = bad + " not finite";
            } catch (RuntimeException e) {
                failure = e.toString();
                // the server log gets the trace once, as the failure starts
                var last = shown(r.unit);
                if (last == null || last.notices().stream().noneMatch(n -> n.startsWith(CYCLE_FAILED)))
                    com.wormzjl.icheme.IChemE.LOGGER.warn("reactor status=CYCLE_FAILED unit={}", r.unit, e);
            }
            if (failure != null) {
                // A cycle the bed cannot convert passes its intake unconverted, exactly, and says why; its next cycle comes as
                // any other's, and nothing throws on the server thread.
                failed++;
                notices.add(CYCLE_FAILED + ": " + failure + "; the intake passes unconverted");
                conditions.add(BedCycle.Condition.CYCLE_FAILED);
                result = null;
                b = null;
                worn = null;
                converts = false;
            }
        }
        if (b == null) b = passed(x, feed, hydrogen, quenchHeld, C);
        Take quenchGiven = b.quench();
        double firedHeat = 0;
        if (fired != null) {
            // the quench the cycle took, as its account gave it
            double held = PortAccounts.mass(weights, quenchHeld.moles()), f = held > 0 ? PortAccounts.mass(weights, b.quench().moles()) / held : 0;
            quenchGiven = given.get(2).times(f, tags);
            b = b.fired(fired, f);
            firedHeat = fired.heat() + f * fired.quenchHeat();
            if (!burning && fired.quenchSpare()) b = foot(b, fired.conversion());
            if (fired.rise() >= OXYGEN_RISE) {
                notices.add(OXYGEN_BURNS + ": the oxygen in the intake burns what it meets on the catalyst and heats it");
                conditions.add(BedCycle.Condition.OXYGEN_BURNS);
            }
        }
        // The burn, or the sulfiding, in the gas the cycle passes: what it makes, its heat and the zones after it fold into the
        // one booking, and the zones' temperatures are the cycle's readings.
        Heated heated = null;
        if (burning || gassing) {
            var inlets = burning ? burnInlets(r.unit, unit.zones().size(), feed, hydrogen, b.quench(), firedHeat, b.moles()) : gasInlets(r.unit, unit.zones().size(), feed, hydrogen, b.quench(), b.valves(), fired);
            if (inlets == null) {
                if (burning) notices.add(BURN_WAITING + ": the inlet's temperature is not read yet; the gas passes unconverted");
            } else {
                try {
                    var at = new Heated(inlets);
                    var outside = new TreeSet<String>();
                    worn = burning ? burn(unit, b.moles(), x.outletSet(), C, outside, at) : gassed(unit, b.moles(), C, at);
                    if (!outside.isEmpty()) notices.add(DATA_RANGE + ": the heat capacity of " + String.join(", ", outside) + " is held at the end of its data in the burn");
                    if (worn != null) {
                        var after = b.worn(worn);
                        String bad = after.notFinite();
                        if (bad == null) bad = worn.notFinite();
                        if (bad != null) throw new IllegalArgumentException(bad + " not finite");
                        b = after;
                        // a bed below its light-off takes a trace: booked, but not called burning
                        if (burning && -worn.made()[oxygen] * weights[oxygen] > ReactorCut.TRACE_KG) {
                            conditions.add(BedCycle.Condition.BURNING);
                            notices.add(BURNING + ": the catalyst's coke and sulfide burn in the oxygen fed");
                            dropTables(r.unit);
                        }
                    }
                    heated = at;
                } catch (RuntimeException e) {
                    failed++;
                    worn = null;
                    notices.add(CYCLE_FAILED + (burning ? ": the burn: " : ": the gas on the catalyst: ") + e + "; the gas passes unconverted");
                    conditions.add(BedCycle.Condition.CYCLE_FAILED);
                }
            }
        }
        // Oil the bed passes unconverted heats nowhere in it: its wells read what goes by.
        if (heated == null && result == null && working && oil) {
            var inlets = gasInlets(r.unit, unit.zones().size(), feed, hydrogen, b.quench(), b.valves(), fired);
            if (inlets != null) heated = new Heated(inlets);
        }

        // The inlet accounts debited by what the cycle took; the effluent credited with what left the bed; what the bed made booked.
        var solids = feed.solids().plus(hydrogen.solids()).plus(b.quench().solids());
        for (var take : List.of(Map.entry(ReactorCut.Nozzle.FEED, given.get(0)), Map.entry(ReactorCut.Nozzle.HYDROGEN, given.get(1)), Map.entry(ReactorCut.Nozzle.QUENCH, quenchGiven))) {
            var v = take.getValue();
            if (!(PortAccounts.mass(weights, v.moles()) > 0) && v.solids().empty()) continue;
            cut.moved(r.unit, take.getKey(), tick, false, v.moles(), v.energy(), v.solids(), v.tags());
        }
        // A component the bed's rounding leaves below 0 in the effluent is raised to 0, and those moles are booked as minted
        // (as ReactorCut.moved books its own clamp), so the totals stay exact.
        double[] outMoles = b.moles(), minted = new double[outMoles.length];
        boolean mint = false;
        for (int i = 0; i < outMoles.length; i++)
            if (outMoles[i] < 0) {
                minted[i] = -outMoles[i];
                outMoles[i] = 0;
                mint = true;
            }
        if (mint) topology.minted(minted);
        // Its tags likewise.
        var consumed = b.tags() == null ? b.consumed() : raised(b.tags(), tags, b.consumed());
        if (PortAccounts.mass(weights, outMoles) > 0 || !solids.empty())
            cut.moved(r.unit, ReactorCut.Nozzle.EFFLUENT, tick, true, outMoles, b.energy(), solids, b.tags() == null ? null : tags.set(b.tags()));
        if (b.made() != null) topology.converted(b.made(), b.heat(), consumed);
        if (observer != null) observer.booked(r.unit, b.made() == null ? new double[axis.size()] : b.made(), b.heat(), consumed, minted);
        // The wall reads the bed's outlet state as the table states it, on a cycle that took a feed: a
        // value, never a solve (as the desalter's).
        // A burn cycle books no wall wear: the burn gas's own attack on the wall is not modelled, and the table's is the oil's.
        if (integrity != null && r.table != null && r.table.wall() != null && b.made() != null && !(burning && worn != null)) integrity.unitBooked(r.unit, r.table.wall(), r.table.model(), tick, 0);
        // The zones' wear: their states are facts; their mass is the oxide's and does not move.
        if (worn != null) topology.reactor(cut.unit(r.unit).withZones(worn.zones()));
        int plugged = r.table != null && catalyst ? plugged(r.table, cut.unit(r.unit)) : 0;
        if (plugged > 0) notices.add("CATALYST PLUGGED: a zone's pore mouths are closed to the oil's metal carriers; " + (plugged > 1 ? "a burn does not open them: change it" : "burn it or change it"));
        // (none while the bed burns: it takes the sulfide off)
        boolean unsulfided = false;
        if (!burning) for (var zone : cut.unit(r.unit).zones()) unsulfided |= zone.holds() && zone.state().sulfided() < SULFIDED_LEVEL;
        if (unsulfided) notices.add("CATALYST NOT SULFIDED: a zone's sulfided share is under " + (int) (SULFIDED_LEVEL * 100) + " %; sulfide it on hydrogen with hydrogen sulfide");
        if (result != null) {
            if (result.conditions().contains(BedCycle.Condition.HYDROGEN_SHORT)) notices.add("HYDROGEN SHORT: the conversions are scaled to the hydrogen held");
            if (result.conditions().contains(BedCycle.Condition.QUENCH_SHORT)) notices.add("QUENCH SHORT: a quench valve passes less than its set");
            if (result.conditions().contains(BedCycle.Condition.SHIFT_BOUNDED))
                notices.add("INLET SHIFT BOUNDED: a zone's inlet is more than " + (int) BedCycle.SHIFT_BOUND + " K off its table; its rates take the bound until a new table");
        }
        var quench = b.quench();
        // a trace is booked and is no flow: the reactor that takes only traces is stopped
        var valves = PortAccounts.mass(weights, quench.moles()) > ReactorCut.TRACE_KG ? b.valves() : new double[b.valves().length];
        double feedFlow = feedMass > ReactorCut.TRACE_KG ? feedMass / C : 0, hydrogenFlow = hydrogenMass > ReactorCut.TRACE_KG ? hydrogenMass / C : 0;
        refusal(r, notices, conditions);
        if (result != null) conditions.addAll(result.conditions());
        if (share < 1) conditions.add(BedCycle.Condition.EFFLUENT_FULL);
        if (plugged > 0) conditions.add(BedCycle.Condition.CATALYST_PLUGGED);
        if (unsulfided) conditions.add(BedCycle.Condition.NOT_SULFIDED);
        double[][] zoneRead = r.table == null ? new double[][]{new double[0], new double[0]} : zoneReadings(r.table, cut.unit(r.unit));
        double perFeed = result != null ? result.hydrogen().consumed() / (feedMass + carried) : Double.NaN;
        var readings = result != null ? result.readings() : heated != null ? heated.readings(x, unit, b.valves()) : null;
        var took = new BedTable.Intake(feedFlow, hydrogenFlow, valves);
        stand(r, took);
        if (readings != null && r.table != null) readings = readings.withPressureDrop(r.table.table().dropBelow(-1, r.table.intake(), took));
        // A well stands in the catalyst, not in the stream: with nothing let in at the top it reads the last temperature its bed had.
        if (readings == null && catalyst && !flowing && r.shown != null && r.shown.readings() != null
                && r.shown.readings().wellKelvin().length == x.wellZones().length) readings = r.shown.readings().still(valves);
        Set<BedTable.Notice> table = result != null ? result.notices() : heated != null && heated.excursion ? EnumSet.of(BedTable.Notice.EXCURSION) : Set.of();
        r.shown = new Shown(tick, readings, BedTable.enums(conditions, BedCycle.Condition.class), BedTable.enums(table, BedTable.Notice.class), List.copyOf(notices), feedFlow,
                hydrogenFlow, converts, zoneRead[0], zoneRead[1], perFeed, valves);

        // The next table, when a band moved, on what the cycle took: the oil's alone, so gas asks none and keeps it.
        if (working && oil) request(r, tick, x, unit, feed, hydrogen, quench, valves, C, result);
    }

    /** No zone holds catalyst: the notice and the condition. */
    private static void empty(List<String> notices, Set<BedCycle.Condition> conditions) {
        notices.add(NO_CATALYST + ": no zone holds catalyst; nothing converts");
        conditions.add(BedCycle.Condition.NO_CATALYST);
    }

    /** The last table asked was refused, where it was: the notice, with the reason, and the condition. */
    private static void refusal(Run r, List<String> notices, Set<BedCycle.Condition> conditions) {
        if (r.refusal == null) return;
        notices.add(TABLE_REFUSED + ": " + r.refusal + (r.table == null ? "; no table yet, the intake passes unconverted" : "; the last table kept"));
        conditions.add(BedCycle.Condition.TABLE_REFUSED);
    }

    /** The petroleum cuts' mass in {@code moles}, kg: the oil, which the catalytic records act on. */
    private double cuts(double[] moles) {
        double kg = 0;
        for (int i = 0; i < moles.length; i++) if (cuts[i]) kg += moles[i] * weights[i];
        return kg;
    }

    /** By unit, the layout its zones were last fitted to ({@link #fit}): the registration's own facts, by reference. */
    private final Map<Long, FluidDeviceSpec.Reactor> fitted = new HashMap<>();

    /**
     * Unit {@code reactor}'s zones and tables on its registration's layout {@code x}, at each of its cycles and, for
     * one that has no line and so no cycle, at {@link ReactorCut}'s pass over the units. A table, in force or in flight, solved on
     * another zone count is dropped, once: the cycle asks one on {@code x}. A zone {@code x} adds is an empty one. A zone it no longer
     * has, and the whole items a shortened zone has no room for, leave as items ({@link CatalystDrop}); where they cannot now
     * (the vessel's chunk is not loaded), they stay the unit's and the next call asks again.
     */
    void fit(long reactor, FluidDeviceSpec.Reactor x) {
        if (fitted.get(reactor) == x) return;
        var r = runs.get(reactor);
        if (r != null && (r.table != null && r.table.table().zones().size() != x.zones() || r.pending.stream().anyMatch(p -> p.layout.zones() != x.zones()))) dropTables(reactor);
        var unit = cut.unit(reactor);
        var zones = new ArrayList<>(unit.zones());
        var out = new ArrayList<ReactorUnit.Zone>();
        if (zones.size() < x.zones()) {
            while (zones.size() < x.zones()) zones.add(ReactorUnit.Zone.EMPTY);
            unit = unit.withZones(zones);
            topology.reactor(unit);
        }
        while (zones.size() > x.zones()) {
            var lost = zones.removeLast();
            if (ReactorCatalyst.items(lost) > 0) out.add(lost);
        }
        for (int z = 0; z < zones.size(); z++) {
            var zone = zones.get(z);
            if (!zone.holds()) continue;
            int over = ReactorCatalyst.items(zone) - room(x, z, zone.design());
            if (over <= 0) continue;
            double kg = over * com.wormzjl.icheme.world.item.CatalystItem.KILOGRAMS, left = zone.catalystKilograms() - kg;
            out.add(new ReactorUnit.Zone(kg, zone.design(), zone.state()));
            zones.set(z, left > 0 ? new ReactorUnit.Zone(left, zone.design(), zone.state()) : ReactorUnit.Zone.EMPTY);
        }
        if (!out.isEmpty() && !catalystDrop.drop(reactor, out)) return;
        if (!zones.equals(unit.zones())) {
            topology.reactor(unit.withZones(zones));
            dropTables(reactor);
        }
        fitted.put(reactor, x);
    }

    /** The items zone {@code z} of {@code x} has room for ({@link ReactorCatalyst#capacity}); no bound for a design the catalog refuses, whose bulk is not known. */
    private int room(FluidDeviceSpec.Reactor x, int z, CatalystDesign design) {
        try {
            Pellet.of(design, world.catalog().catalysts());
        } catch (IllegalArgumentException refused) {
            return Integer.MAX_VALUE;
        }
        return ReactorCatalyst.capacity(x, z, design);
    }

    /** The unit's zones a table on {@code count} zones is asked on: those of the layout, whatever a lost zone still holds ({@link #fit}). */
    private static List<ReactorUnit.Zone> laidOut(ReactorUnit unit, int count) {
        return unit.zones().size() <= count ? unit.zones() : unit.zones().subList(0, count);
    }

    /** The quench each injecting distributor took, kg/s: {@code total} shared by each one's set within its valve. */
    private static double[] quenchTakes(FluidDeviceSpec.Reactor x, double total) {
        var out = x.quenchAtSets();
        double sum = ReactorCut.quenchPlan(x);
        for (int k = 0; k < out.length; k++) out[k] = sum > 0 ? total * out[k] / sum : 0;
        return out;
    }

    /** A cycle's bookings, computed before any is made: the quench taken, each valve's take (kg/s), the effluent's moles, energy and tags, and what the bed made (null: nothing converted). */
    private record Booking(Take quench, double[] valves, double[] moles, double energy, double[][] tags, double[] made, double heat, Map<String, Double> consumed) {
        /** This booking with a cycle's wear or burn: what it made in the effluent and in what was made, its heat in the effluent's energy and the heat booked. */
        Booking worn(Worn w) {
            var m = moles.clone();
            var d = made == null ? new double[m.length] : made.clone();
            for (int i = 0; i < m.length; i++) {
                m[i] += w.made()[i];
                d[i] += w.made()[i];
            }
            return new Booking(quench, valves, m, energy + w.heat(), tags, d, heat + w.heat(), consumed);
        }

        /** This booking whose effluent's cuts leave {@code share} of the tags they carry in the bed's coke; {@code ids} the tags', {@code cuts} which components are cuts. Its tag rows are changed in place. */
        Booking coked(double share, boolean[] cuts, List<com.wormzjl.icheme.science.solute.TagKind> ids) {
            if (!(share > 0) || tags == null) return this;
            var spent = new TreeMap<>(consumed);
            for (int g = 0; g < tags.length; g++) {
                double sum = 0;
                for (int i = 0; i < cuts.length; i++) {
                    if (!cuts[i] || tags[g][i] == 0) continue;
                    double kg = tags[g][i] * share;
                    tags[g][i] -= kg;
                    sum += kg;
                }
                if (sum != 0) spent.merge(ids.get(g).id(), sum, Double::sum);
            }
            return new Booking(quench, valves, moles, energy, tags, made, heat, spent);
        }

        /** This booking on an intake that {@code f}'s burn left (its quench's at the share {@code taken} of the account): what the burn made, its heat and the tags it took are booked. */
        Booking fired(Fired f, double taken) {
            var d = made == null ? new double[moles.length] : made.clone();
            for (int i = 0; i < d.length; i++) d[i] += f.made()[i] + taken * f.quenchMade()[i];
            var spent = new TreeMap<>(consumed);
            f.consumed().forEach((tag, kg) -> spent.merge(tag, kg, Double::sum));
            f.quenchConsumed().forEach((tag, kg) -> spent.merge(tag, taken * kg, Double::sum));
            return new Booking(quench, valves, moles, energy, tags, d, heat + f.heat() + taken * f.quenchHeat(), spent);
        }

        /** The first booked value that is not finite, by name; null where all are. */
        String notFinite() {
            if (!Double.isFinite(energy)) return "the effluent's energy";
            if (!Double.isFinite(heat)) return "the heat released";
            if (!Double.isFinite(quench.energy())) return "the quench's energy";
            for (double v : moles) if (!Double.isFinite(v)) return "the effluent's moles";
            for (double v : quench.moles()) if (!Double.isFinite(v)) return "the quench's moles";
            for (double v : valves) if (!Double.isFinite(v)) return "a quench valve's take";
            if (made != null) for (double v : made) if (!Double.isFinite(v)) return "the moles made";
            if (tags != null) for (var row : tags) for (double v : row) if (!Double.isFinite(v)) return "the effluent's tags";
            for (double v : consumed.values()) if (!Double.isFinite(v)) return "a tag consumed";
            return null;
        }
    }

    /**
     * Raises to 0, in {@code rows} (kg by tag and carrier), what the bed's rounding left below it; an account's debt stands. What
     * a tag is raised by is that much less consumed: returned, {@code consumed} with it, so the totals stay exact.
     */
    static Map<String, Double> raised(double[][] rows, TagModel tags, Map<String, Double> consumed) {
        Map<String, Double> out = consumed;
        for (int t = 0; t < rows.length; t++) for (int c = 0; c < rows[t].length; c++) {
            if (!(rows[t][c] < 0) || tags.accountAt(t)) continue;
            if (out == consumed) out = new TreeMap<>(consumed);
            out.merge(tags.tags().get(t).id(), rows[t][c], Double::sum);
            rows[t][c] = 0;
        }
        return out;
    }

    /** A workspace's rows zeroed, made on first use. */
    private double[][] cleared(double[][] work) {
        if (work == null) return new double[tags.tagCount()][axis.size()];
        for (var row : work) Arrays.fill(row, 0);
        return work;
    }

    /** The share of the quench account's {@code held} a cycle of {@code C} seconds takes: the distributors' sets, each within its valve, and what is held. */
    private double quenchShare(FluidDeviceSpec.Reactor x, Take held, double C) {
        double mass = PortAccounts.mass(weights, held.moles());
        return mass > 0 ? Math.min(1, ReactorCut.quenchPlan(x) * C / mass) : 0;
    }

    /** The intake passing as it came; each injecting distributor's quench at its set, within its valve and the account. */
    private Booking passed(FluidDeviceSpec.Reactor x, Take feed, Take hydrogen, Take quenchHeld, double C) {
        var quench = quenchHeld.times(quenchShare(x, quenchHeld, C), tags);
        var valves = quenchTakes(x, PortAccounts.mass(weights, quench.moles()) / C);
        var out = new double[axis.size()];
        for (int i = 0; i < out.length; i++) out[i] = feed.moles()[i] + hydrogen.moles()[i] + quench.moles()[i];
        double[][] outTags = null;
        if (tagged()) {
            outTags = outWork = cleared(outWork);
            addTags(addTags(addTags(outTags, feed.tags()), hydrogen.tags()), quench.tags());
        }
        return new Booking(quench, valves, out, feed.energy() + hydrogen.energy() + quench.energy(), outTags, null, 0, Map.of());
    }

    /**
     * The intake after the oxygen in it burnt on the catalyst ({@link Oxidation}): the feed and the hydrogen as one stream at the
     * bed's top, what it made in the hydrogen's; the whole quench account on its own fuel, where its distributor lets it in. What
     * each made (signed), its heat and the tags it took, the quench's for the whole account; the share converted; the heating of
     * the top's stream and of the quench, K; whether the quench brings more oxygen than its own fuel takes.
     */
    private record Fired(Take feed, Take hydrogen, Take quench, double[] made, double heat, Map<String, Double> consumed, double[] quenchMade, double quenchHeat,
                         Map<String, Double> quenchConsumed, double conversion, double topRise, double quenchRise, boolean quenchSpare) {
        double rise() {
            return Math.max(topRise, quenchRise);
        }
    }

    private Oxidation oxidation() {
        if (oxidation == null) oxidation = Oxidation.of(world);
        return oxidation;
    }

    /** The mass of the oxygen in the intake beyond what everything in it that burns needs, kg; 0 for none. */
    private double spareOxygen(Take feed, Take hydrogen, Take quench, double quenchShare) {
        int o2 = axis.indexOf("Oxygen");
        if (o2 < 0 || !(feed.moles()[o2] + hydrogen.moles()[o2] + quenchShare * quench.moles()[o2] > 0)) return 0;
        var all = stream(feed).plus(stream(hydrogen)).plus(stream(quench).times(quenchShare));
        return Math.max(0, oxidation().spare(all.moles(), all.tags())) * weights[o2];
    }

    /** {@code feed}, {@code hydrogen} and the {@code quench} account (taken at {@code quenchShare}) after their oxygen burnt over the unit's catalyst; null where none does. */
    private Fired fired(long reactor, ReactorUnit unit, Take feed, Take hydrogen, Take quench, double quenchShare, double C) {
        int o2 = axis.indexOf("Oxygen");
        if (o2 < 0 || !(feed.moles()[o2] + hydrogen.moles()[o2] + quenchShare * quench.moles()[o2] > 0)) return null;
        var law = oxidation();
        // the quench joins the stream at the top's temperature, about; alone, it brings its own
        double kelvin = inletKelvin(reactor, Map.of(ReactorCut.Nozzle.FEED, feed, ReactorCut.Nozzle.HYDROGEN, hydrogen));
        if (moles(feed) + moles(hydrogen) == 0) kelvin = inletKelvin(reactor, Map.of(ReactorCut.Nozzle.QUENCH, quench));
        double volume = 0;
        for (var zone : unit.zones()) {
            if (!zone.holds()) continue;
            try {
                volume += zone.catalystKilograms() / Pellet.of(zone.design(), world.catalog().catalysts()).bulkDensity();
            } catch (IllegalArgumentException refused) {
                // a design the catalog refuses: its catalyst burns nothing here, and the cycle says why where it runs on it
            }
        }
        double conversion = law.conversion(kelvin, volume, (law.gas(feed.moles()) + law.gas(hydrogen.moles()) + quenchShare * law.gas(quench.moles())) / C);
        // a quench its valves let none of in burns nothing: its account stands as it is
        var cold = quenchShare > 0 ? stream(quench) : BedStream.empty(axis.size(), tags.tagCount());
        var burnt = law.fire(stream(feed), stream(hydrogen), cold, conversion);
        if (burnt == null) return null;
        var top = burnt.feed().plus(burnt.hydrogen());
        double topCapacity = burnt.topHeat() == 0 ? 0 : heatCapacity(top.moles(), kelvin, null), coldCapacity = burnt.quenchHeat() == 0 ? 0 : heatCapacity(burnt.quench().moles(), kelvin, null);
        return new Fired(take(burnt.feed(), feed), take(burnt.hydrogen(), hydrogen), quenchShare > 0 ? take(burnt.quench(), quench) : quench,
                made(stream(feed).plus(stream(hydrogen)), top), burnt.topHeat(), consumed(stream(feed).plus(stream(hydrogen)), top),
                made(cold, burnt.quench()), burnt.quenchHeat(), consumed(cold, burnt.quench()), conversion,
                topCapacity > 0 ? burnt.topHeat() / topCapacity : 0, coldCapacity > 0 ? burnt.quenchHeat() / coldCapacity : 0, burnt.spare());
    }

    /** {@code take} as a stream on the world's list: its moles, its tags (zeros for none) and its energy. */
    private BedStream stream(Take take) {
        return new BedStream(take.moles(), take.tags() == null ? new double[tags.tagCount()][axis.size()] : take.tags().kg(), take.energy());
    }

    /** {@code stream} as a take in {@code of}'s place: its solids, and no tags where it states none. */
    private Take take(BedStream stream, Take of) {
        return new Take(stream.moles(), stream.enthalpy(), of.solids(), of.tags() == null ? null : tags.set(stream.tags()));
    }

    /** The moles a stream gained from {@code before} to {@code after}, signed. */
    private static double[] made(BedStream before, BedStream after) {
        var out = new double[before.moles().length];
        for (int i = 0; i < out.length; i++) out[i] = after.moles()[i] - before.moles()[i];
        return out;
    }

    /** The kilograms of each tag a stream lost from {@code before} to {@code after}, by id. */
    private Map<String, Double> consumed(BedStream before, BedStream after) {
        var out = new TreeMap<String, Double>();
        for (int g = 0; g < before.tags().length; g++) {
            double sum = before.tag(g) - after.tag(g);
            if (sum != 0) out.put(tags.tags().get(g).id(), sum);
        }
        return out;
    }

    /** What oxygen a quench brought beyond its own fuel burns of the bed's stream, at the bed's foot: in the booking's effluent. */
    private Booking foot(Booking b, double conversion) {
        var before = new BedStream(b.moles(), b.tags() == null ? new double[tags.tagCount()][axis.size()] : b.tags(), b.energy());
        var after = oxidation().foot(before, conversion);
        if (after == before) return b;
        var made = made(before, after);
        if (b.made() != null) for (int i = 0; i < made.length; i++) made[i] += b.made()[i];
        var spent = new TreeMap<>(b.consumed());
        consumed(before, after).forEach((tag, kg) -> spent.merge(tag, kg, Double::sum));
        return new Booking(b.quench(), b.valves(), after.moles(), after.enthalpy(), b.tags() == null ? null : after.tags(), made, b.heat() + after.enthalpy() - before.enthalpy(), spent);
    }

    /** The bed's cycle on the world's list: what it converted on the table's axis, and what is off the axis passing as it came. */
    private Booking converted(InForce t, BedCycle.CycleResult result, Take feed, Take hydrogen, Take quenchHeld, BedStream onFeed, BedStream onHydrogen, BedStream onQuench) {
        var table = t.table();
        int n = table.axis().components().size(), tagCount = table.axis().tags().size(), N = axis.size();
        // The quench taken: the bed's share of what was available, on the axis and off it alike.
        double availableMass = onQuench.mass(table.axis().molarMass());
        double f = availableMass > 0 ? result.quench().mass(table.axis().molarMass()) / availableMass : 0;
        // What is off the table's axis passes as it came (the quench's at the bed's share): summed straight onto the world's
        // list, in the order the sums of whole arrays took, with no array of the off-axis parts made.
        var carried = t.carried(N);
        var quenchMoles = new double[N];
        var out = new double[N];
        for (int i = 0; i < N; i++)
            if (!carried[i]) {
                quenchMoles[i] = quenchHeld.moles()[i] * f;
                out[i] = feed.moles()[i] + (hydrogen.moles()[i] + quenchMoles[i]);
            }
        for (int k = 0; k < n; k++)
            if (t.world[k] >= 0) {
                quenchMoles[t.world[k]] += result.quench().moles()[k];
                out[t.world[k]] += result.effluent().moles()[k];
            }
        double offQuenchEnergy = quenchHeld.energy() - onQuench.enthalpy();
        var quenchTags = tagged() ? quenchWork = cleared(quenchWork) : null;
        double[][] outTags = tagged() ? outWork = cleared(outWork) : null;
        if (tagged()) {
            for (int g = 0; g < quenchTags.length; g++)
                for (int i = 0; i < N; i++)
                    if (!carried[i]) {
                        double q = quenchHeld.tags() == null ? 0 : quenchHeld.tags().get(g, i) * f;
                        quenchTags[g][i] = q;
                        outTags[g][i] = (feed.tags() == null ? 0 : feed.tags().get(g, i)) + (q + (hydrogen.tags() == null ? 0 : hydrogen.tags().get(g, i)));
                    }
            for (int g = 0; g < quenchTags.length && g < tagCount; g++)
                for (int k = 0; k < n; k++)
                    if (t.world[k] >= 0) {
                        quenchTags[g][t.world[k]] += result.quench().tags()[g][k];
                        outTags[g][t.world[k]] += result.effluent().tags()[g][k];
                    }
        }
        var quench = new Take(quenchMoles, result.quench().enthalpy() + offQuenchEnergy * f, quenchHeld.solids().scale(f), tagged() ? tags.set(quenchTags) : null);
        double energy = result.effluent().enthalpy() + (feed.energy() - onFeed.enthalpy()) + (hydrogen.energy() - onHydrogen.enthalpy()) + offQuenchEnergy * f;
        var spent = new TreeMap<String, Double>();
        for (int g = 0; g < tagCount; g++) {
            double sum = 0;
            for (int k = 0; k < n; k++) sum += result.tagsMade()[g][k];
            if (sum != 0) spent.merge(table.axis().tags().get(g), -sum, Double::sum);
        }
        return new Booking(quench, result.readings().quenchKilogramsPerSecond(), out, energy, outTags, onWorld(result.made(), t.world), result.heat(), spent);
    }

    // ---------------- the catalyst's wear ----------------

    /**
     * What a table's solve hands the wear, by zone (null where the zone held no catalyst when it was solved): the design, its
     * pellet, the zone's deposit pass and its conditions (made for the solve's step hours), the sulfur a fully sulfided catalyst
     * holds by role, and its solids' heats; the metal classes; the free metal carriers' diameter (the plug's).
     */
    record Wearing(List<CatalystDesign> designs, List<Pellet> pellets, List<Wear.Pass> passes, List<Wear.Conditions> conditions,
                   List<Wear.SulfurHeld> held, List<Regeneration.SolidHeats> solids, List<Wear.MetalClass> classes, double freeCarrier) {
        /** Whether {@code zone}, the unit's {@code z}-th from the top (from 0), holds the design the table was solved on there. */
        boolean matches(ReactorUnit.Zone zone, int z) {
            return z < pellets.size() && pellets.get(z) != null && zone.holds() && Objects.equals(zone.design(), designs.get(z));
        }
    }

    /** {@code solved}'s wear inputs on the job's design: its zones that held catalyst, in order, take the solve's passes in order (as {@code BedSolve} made them). */
    private Wearing wearing(Pending p, BedSolve.Solved solved) {
        var design = design(p.layout, null, p.job);
        var catalog = world.catalog().catalysts();
        int n = design.zones().size();
        var designs = new ArrayList<CatalystDesign>(n);
        var pellets = new ArrayList<Pellet>(n);
        var passes = new ArrayList<Wear.Pass>(n);
        var conditions = new ArrayList<Wear.Conditions>(n);
        var held = new ArrayList<Wear.SulfurHeld>(n);
        var solids = new ArrayList<Regeneration.SolidHeats>(n);
        int k = 0;
        for (var zone : design.zones()) {
            var d = zone.catalyst().orElse(null);
            boolean solvedZone = d != null && zone.catalystKilograms() != 0 && k < solved.passes().size();
            designs.add(solvedZone ? d : null);
            pellets.add(solvedZone ? Pellet.of(d, catalog) : null);
            // of the pass only what Wear.lay reads, by class: a reactor keeps scalars, the solve's activity is the solve's
            passes.add(solvedZone ? new Wear.Pass(solved.passes().get(k).removed(), solved.passes().get(k).effectiveness(), Double.NaN, null) : null);
            conditions.add(solvedZone ? solved.conditions().get(k) : null);
            held.add(solvedZone ? Wear.sulfurByRole(d, catalog) : null);
            solids.add(solvedZone ? Regeneration.solidHeats(d, catalog) : null);
            if (solvedZone) k++;
        }
        return new Wearing(Collections.unmodifiableList(designs), Collections.unmodifiableList(pellets), Collections.unmodifiableList(passes),
                Collections.unmodifiableList(conditions), Collections.unmodifiableList(held), Collections.unmodifiableList(solids), solved.classes(),
                Regeneration.freeCarrier(records));
    }

    /**
     * A cycle's wear or burn: the zones after it (their catalyst's mass, on the oxide's basis, stays: the coke, sulfur and oxygen
     * it holds are the state's), the moles it made (mol on the world list, signed: a conversion), its heat, J (released above 0),
     * and the share of the oil's cuts it took as coke ({@link #coked}; below 0 where the bed gave coke back).
     */
    private record Worn(List<ReactorUnit.Zone> zones, double[] made, double heat, double coked) {
        Worn(List<ReactorUnit.Zone> zones, double[] made, double heat) {
            this(zones, made, heat, 0);
        }

        /** The first of the wear's values that is not finite, by name; null where all are. */
        String notFinite() {
            if (!Double.isFinite(heat)) return "the sulfiding's heat";
            for (double v : made) if (!Double.isFinite(v)) return "the sulfiding's gases";
            return null;
        }
    }

    /**
     * Each zone's wear over the cycle, on the table's passes: {@link Wear#zoneStep} for the cycle's process
     * hours times {@code 8760 / yearProcessHours}, the oil scaled by the {@code feedKilograms} of oil taken over the
     * table's reference, so a cycle at half the oil lays half the metals; its gas sulfides the bed or strips it
     * ({@link SulfidingGas}). Null with nothing to wear.
     */
    private Worn wear(InForce t, ReactorUnit unit, double feedKilograms, double C, double[] out) {
        var w = t.wearing();
        var ref = t.table().reference();
        double flow = ref.feedKilogramsPerSecond() > 0 ? Math.max(0, feedKilograms) / (ref.feedKilogramsPerSecond() * C) : 0;
        double hours = hours(C);
        var gas = new SulfidingGas(out);
        var zones = new ArrayList<>(unit.zones());
        boolean any = false;
        for (int z = 0; z < zones.size(); z++) {
            var zone = zones.get(z);
            if (!w.matches(zone, z)) continue;
            var pass = w.passes().get(z);
            var c = w.conditions().get(z);
            // the solve's conditions over the cycle's hours, at the cycle's oil; no oil lays and hardens no coke
            var at = new Wear.Conditions(c.kelvin(), c.viscosity(), c.wet(), c.residence(), c.oil() * flow * (hours / c.hours()), hours,
                    flow > 0 ? c.cokeLevel() : zone.state().coke(), flow > 0 ? c.hardening() : 0,
                    c.vanadium(), c.nickel(), c.asphaltenes(), c.clusterDiameter());
            double kg = zone.catalystKilograms();
            var held = w.held().get(z);
            var pellet = w.pellets().get(z);
            var step = Wear.zoneStep(pellet, zone.state(), w.classes(), pass, at, hours, gas.sour, held, kg);
            var state = gas.step(kg, held, w.solids().get(z), zone.state(), step.state(), step.sulfiding(),
                    () -> Wear.sinter(pellet, Wear.lay(pellet, zone.state(), w.classes(), pass, at), at.kelvin(), hours));
            zones.set(z, new ReactorUnit.Zone(kg, zone.design(), state));
            any = true;
        }
        return any ? coked(unit, zones, gas, out) : null;
    }

    /**
     * The wear with the coke's mass taken from the oil in {@code out}: each cut gives the same share of its moles and of the tags
     * it carries, whole into the coke, so a burn's products are what the oil once held. The coke counts as elements, as in the
     * burn ({@link Regeneration#burnStep}), so laying it takes the cuts' formation enthalpies and the two sum to the oil's
     * combustion. Never more than the oil there is: the zones then lay that share of it. Where a bed's coke falls to a lower
     * level, the oil gets that mass back.
     */
    private Worn coked(ReactorUnit before, List<ReactorUnit.Zone> zones, SulfidingGas gas, double[] out) {
        double laid = 0, oil = cuts(out);
        for (int z = 0; z < zones.size(); z++) if (zones.get(z).holds()) laid += (zones.get(z).state().coke() - before.zones().get(z).state().coke()) * zones.get(z).catalystKilograms();
        if (laid == 0) return new Worn(zones, gas.made, gas.heat);
        double share = laid > 0 ? Math.min(1, oil / laid) : oil > 0 ? 1 : 0;
        if (share < 1) {
            for (int z = 0; z < zones.size(); z++) {
                var zone = zones.get(z);
                if (!zone.holds()) continue;
                var s = zone.state();
                double was = before.zones().get(z).state().coke();
                zones.set(z, new ReactorUnit.Zone(zone.catalystKilograms(), zone.design(), new CatalystState(was + share * (s.coke() - was), s.nickel(), s.vanadium(), s.mouthMetal(),
                        s.mouthShare(), s.sintered(), s.sulfided(), s.processHours(), s.reduced(), s.hardened())));
            }
            laid *= share;
        }
        double taken = oil > 0 ? laid / oil : 0, heat = gas.heat;
        for (int i = 0; i < out.length; i++) {
            if (!cuts[i] || !(out[i] > 0)) continue;
            gas.made[i] -= taken * out[i];
            heat += taken * out[i] * formation(axis.get(i));
        }
        return new Worn(zones, gas.made, heat, taken);
    }

    /**
     * The gas a cycle's sulfiding works in, zone by zone down the bed: a step takes its hydrogen sulfide and hydrogen from what
     * is left of it. Where it holds less than the step asks, that share of the zone sulfides and the rest waits (conservation:
     * the catalyst's clock runs faster than the gas flows). A compound of the sulfiding's missing from the world's list holds
     * the share.
     */
    private final class SulfidingGas {
        private final double[] left, made = new double[axis.size()];
        /** Whether it brought hydrogen sulfide: a zone sulfides in it, and is stripped without. */
        final boolean sour;
        private double heat;

        SulfidingGas(double[] moles) {
            left = moles.clone();
            int sulfide = axis.indexOf("HydrogenSulfide");
            sour = sulfide >= 0 && moles[sulfide] > 0;
        }

        /**
         * A zone of {@code kg} moved from {@code from} to {@code to} by {@code conversion}, as far as the gas allows: its state
         * after it, the share the gas does not reach left {@code waiting}. What it made and its heat are summed.
         */
        CatalystState step(double kg, Wear.SulfurHeld held, Regeneration.SolidHeats solids, CatalystState from, CatalystState to, Wear.Conversion conversion,
                           java.util.function.Supplier<CatalystState> waiting) {
            double released = Regeneration.sulfidingHeat(held, from, to.sulfided(), kg, ReactorOperation.this::formation, solids), allowed = 1;
            for (var e : conversion.made().entrySet()) {
                int i = axis.indexOf(e.getKey());
                if (i < 0) allowed = 0;
                else if (e.getValue() < 0) allowed = Math.min(allowed, Math.max(0, left[i]) / -e.getValue());
            }
            if (allowed > 0) for (var e : conversion.made().entrySet()) {
                int i = axis.indexOf(e.getKey());
                double moles = Math.max(e.getValue() * allowed, -Math.max(0, left[i]));
                left[i] += moles;
                made[i] += moles;
            }
            heat += released * allowed;
            return allowed < 1 ? CatalystState.mean(List.of(waiting.get(), to), new double[]{1 - allowed, allowed}) : to;
        }
    }

    /**
     * The catalyst in a gas with no oil and no oxygen ({@code gas}, the moles the cycle passes): each zone sulfides on its hydrogen
     * sulfide or is stripped in its hydrogen ({@link SulfidingGas}), and sinters, at the temperature the gas comes to it at
     * ({@code at}), over the cycle's catalyst hours. It needs no table, so a fresh bed sulfides from the first cycle. No metal and
     * no coke is laid, and the hours on stream, which are the oil's, do not count. Null with no catalyst.
     */
    private Worn gassed(ReactorUnit unit, double[] gas, double C, Heated at) {
        var catalog = world.catalog().catalysts();
        double hours = hours(C);
        var sulfiding = new SulfidingGas(gas);
        var zones = new ArrayList<>(unit.zones());
        boolean any = false;
        for (int z = 0; z < zones.size(); z++) {
            var zone = zones.get(z);
            if (!zone.holds()) continue;
            var pellet = Pellet.of(zone.design(), catalog);
            var held = Wear.sulfurByRole(zone.design(), catalog);
            double kg = zone.catalystKilograms(), kelvin = at.zone[z];
            at.excursion |= kelvin > pellet.limitKelvin();
            var sintered = Wear.sinter(pellet, zone.state(), kelvin, hours);
            var moved = Wear.sulfide(sintered, held.total(), sulfiding.sour, kelvin, hours).state();
            var state = sulfiding.step(kg, held, Regeneration.solidHeats(zone.design(), catalog), sintered, moved, Wear.sulfiding(held, sintered, moved.sulfided(), kg), () -> sintered);
            zones.set(z, new ReactorUnit.Zone(kg, zone.design(), state));
            any = true;
        }
        return any ? new Worn(zones, sulfiding.made, sulfiding.heat) : null;
    }

    /**
     * The zones of a cycle on gas alone, or on oil it passes unconverted: the temperature each one's gas comes in at ({@code inlet}) and the one its catalyst
     * stands at ({@code zone}), K, and whether one stands above its catalyst's limit.
     */
    private static final class Heated {
        final double[] inlet, zone;
        boolean excursion;

        Heated(double[] inlet) {
            this.inlet = inlet;
            zone = inlet.clone();
        }

        /**
         * What the page and the channels read of it on layout {@code x}: a thermowell reads its zone's temperature, and so does the
         * zone's mean; its rise is over its inlet; the bed's mean weights the zones by their catalyst. No pressure drop and no
         * share removed is known without a table and oil.
         */
        BedCycle.Readings readings(FluidDeviceSpec.Reactor x, ReactorUnit unit, double[] quench) {
            int n = x.zones(), w = 0;
            var wellZones = x.wellZones();
            double[] wells = new double[wellZones.length], rise = new double[n];
            double sum = 0, kilograms = 0, plain = 0;
            for (int z = 0; z < n; z++) {
                rise[z] = zone[z] - inlet[z];
                for (int k : wellZones) if (k == z) wells[w++] = zone[z];
                double kg = unit.zones().get(z).catalystKilograms();
                sum += kg * zone[z];
                kilograms += kg;
                plain += zone[z];
            }
            return new BedCycle.Readings(wells, rise, kilograms > 0 ? sum / kilograms : plain / n, Double.NaN, quench, Double.NaN, Double.NaN, Arrays.copyOf(inlet, n), Arrays.copyOf(zone, n));
        }
    }

    /** The catalyst's hours in {@code C} seconds of process: {@code 8760 / yearProcessHours} times the gas's. */
    private double hours(double C) {
        return C / 3600 * 8760 / yearHours.getAsDouble();
    }

    /**
     * Compound {@code id}'s formation enthalpy at 298.15 K, J/mol: its record's in the network package ({@code thermochemistry}),
     * else the catalog's ideal-gas record. Neither: the cycle fails, naming the compound.
     */
    private double formation(String id) {
        if (formations == null) {
            var catalog = world.catalog();
            String pack = world.domain().packageId();
            var names = catalog.conservedComponents(pack);
            var values = catalog.formationEnthalpies(pack);
            var map = new HashMap<String, Double>();
            for (int k = 0; k < names.size(); k++) if (Double.isFinite(values[k])) map.put(names.get(k), values[k]);
            formations = Map.copyOf(map);
        }
        Double value = formations.get(id);
        if (value == null) value = world.catalog().idealGasThermo(id).map(com.wormzjl.icheme.science.material.IdealGasThermo::formationEnthalpy).orElse(null);
        if (value == null || !Double.isFinite(value)) throw new IllegalArgumentException("no formation enthalpy for " + id);
        return value;
    }

    /** The network package's formation enthalpies by compound, read once. */
    private Map<String, Double> formations;

    // ---------------- the burn ----------------

    private static double moles(Take take) {
        double sum = 0;
        for (double v : take.moles()) sum += v;
        return sum;
    }

    /** The temperature of {@code takes} together, K: the inlets' as their islands last planned them, weighted by the heat capacity each brings; NaN where one that brings any is not read yet. */
    private double inletKelvin(long reactor, Map<ReactorCut.Nozzle, Take> takes) {
        double sum = 0, capacity = 0;
        for (var n : ReactorCut.Nozzle.values()) {
            if (!takes.containsKey(n) || !(moles(takes.get(n)) > 0)) continue;
            double k = cut.inletKelvin(reactor, n);
            if (!Double.isFinite(k)) return Double.NaN;
            double c = heatCapacity(takes.get(n).moles(), k, null);
            sum += c * k;
            capacity += c;
        }
        return capacity > 0 ? sum / capacity : Double.NaN;
    }

    /** The burn's inlets on {@code zones} zones, K: the whole intake's temperature at the top, heated by what its oxygen burnt first ({@code firedHeat}, J, in {@code gas}; {@link #burn} moves them down the bed); null where it is not read yet. */
    private double[] burnInlets(long reactor, int zones, Take feed, Take hydrogen, Take quench, double firedHeat, double[] gas) {
        double kelvin = inletKelvin(reactor, Map.of(ReactorCut.Nozzle.FEED, feed, ReactorCut.Nozzle.HYDROGEN, hydrogen, ReactorCut.Nozzle.QUENCH, quench));
        if (!Double.isFinite(kelvin)) return null;
        if (firedHeat != 0) kelvin += firedHeat / heatCapacity(gas, kelvin, null);
        var out = new double[zones];
        Arrays.fill(out, kelvin);
        return out;
    }

    /**
     * Each of {@code zones} zones' inlet temperature in a stream that heats nowhere in the bed, K: the feed's and the hydrogen's together
     * at the top, and under each distributor the quench it passes ({@code valves}, kg/s) mixed in, by moles, each heated by what
     * its oxygen burnt ({@code fired}, null for none); null where an inlet that brings any is not read yet.
     */
    private double[] gasInlets(long reactor, int zones, Take feed, Take hydrogen, Take quench, double[] valves, Fired fired) {
        double kelvin = inletKelvin(reactor, Map.of(ReactorCut.Nozzle.FEED, feed, ReactorCut.Nozzle.HYDROGEN, hydrogen)), moles = moles(feed) + moles(hydrogen);
        double brought = moles(quench), cold = brought > 0 ? cut.inletKelvin(reactor, ReactorCut.Nozzle.QUENCH) : 0, total = 0;
        if (!Double.isFinite(kelvin) || !Double.isFinite(cold)) return null;
        if (fired != null) {
            kelvin += fired.topRise();
            cold += fired.quenchRise();
        }
        for (double v : valves) total += v;
        var out = new double[zones];
        for (int z = 0; z < zones; z++) {
            if (z > 0 && z <= valves.length && valves[z - 1] > 0) {
                double q = brought * valves[z - 1] / total;
                kelvin = (moles * kelvin + q * cold) / (moles + q);
                moles += q;
            }
            out[z] = kelvin;
        }
        return out;
    }

    /**
     * The heat capacity of {@code moles} as ideal gases at {@code kelvin}, J/K, a petroleum cut at {@link #CUT_CAPACITY}; another
     * compound with no ideal-gas record (a trace in a burn's gas) counts none; one outside its data takes the data's end
     * ({@code IdealGasThermo#cp}) and is named in {@code outside} (null: not asked).
     */
    private double heatCapacity(double[] moles, double kelvin, Set<String> outside) {
        var catalog = world.catalog();
        double sum = 0;
        for (int i = 0; i < moles.length; i++) {
            if (!(moles[i] > 0)) continue;
            if (cuts[i]) {
                sum += moles[i] * weights[i] * CUT_CAPACITY;
                continue;
            }
            var thermo = catalog.idealGasThermo(axis.get(i));
            if (thermo.isEmpty()) continue;
            if (outside != null && thermo.get().outside(kelvin)) outside.add(axis.get(i));
            sum += moles[i] * thermo.get().cp(kelvin);
        }
        return sum;
    }

    /**
     * The burn of the cycle's gas {@code gas}, zone by zone down the bed from the gas's temperature at the top
     * ({@code at}, whose zones it moves), at {@code pascal}. Each zone that holds coke, sulfide or reduced metal burns in the gas it receives: its coke's carbon at the rate of the
     * combustion mechanism's carbon oxidation surface steps (the {@code carbon_oxidation} record, as {@code Decoke} runs them
     * on a wall: first order in the oxygen's pressure on the pellets' outer surface, the CO/CO2 split its branch ratio) over
     * the cycle's catalyst hours, so a cold bed does not light off; its hydrogen to water, its sulfur and the sulfide's to
     * sulfur dioxide ({@link Regeneration#burnStep}; a sulfide or a reduced metal with no coke burns at once). Never more than the oxygen the gas
     * still holds: short of it, the share of the zone it reaches burns and the rest keeps its coke and sulfide, so the burn
     * moves down the bed as a front. The zone's temperature
     * is its inlet's plus what its burn released over the gas's heat capacity; the zone sinters at it, and the next zone's
     * inlet is it. The zone's mass is the oxide's and does not move: the coke (the oil's, {@link #coked}), the sulfur and the oxygen are the state's. A zone
     * burnt to its end is the burnt catalyst ({@link Regeneration#burn}: a chelated preparation is standard again). A compound the
     * burn makes that the world's list lacks fails the burn, by name; one outside its heat capacity's data is named in
     * {@code outside}. Null with nothing burnt.
     */
    private Worn burn(ReactorUnit unit, double[] gas, double pascal, double C, Set<String> outside, Heated at) {
        double kelvin = at.inlet[0];
        int oxygen = axis.indexOf("Oxygen");
        double hours = hours(C);
        var catalog = world.catalog().catalysts();
        var made = new double[axis.size()];
        var left = gas.clone();
        double heat = 0;
        var zones = new ArrayList<>(unit.zones());
        boolean any = false;
        for (int z = 0; z < zones.size(); z++) {
            at.inlet[z] = at.zone[z] = kelvin;
            var zone = zones.get(z);
            if (!zone.holds()) continue;
            var s = zone.state();
            var pellet = Pellet.of(zone.design(), catalog);
            at.excursion |= kelvin > pellet.limitKelvin();
            if (!(left[oxygen] * weights[oxygen] > ReactorCut.TRACE_KG) || !(s.coke() > 0 || s.sulfided() > 0 || s.reduced() > 0)) continue;
            var held = Wear.sulfurByRole(zone.design(), catalog);
            var solids = Regeneration.solidHeats(zone.design(), catalog);
            double kg = zone.catalystKilograms();
            double[] carbon = carbonBurn(left, kelvin, pascal, kg / (pellet.pelletDensity() * pellet.length()), hours * 3600);
            // the whole zone at the rate the gas asks (burnStep ends a zone asked for more than it holds), then the share of the
            // zone the oxygen reaches
            var whole = Regeneration.burnStep(pellet, s, kg, carbon[1], carbon[0], kelvin, hours, held, this::formation, solids);
            double need = -whole.conversion().made().getOrDefault("Oxygen", 0.0);
            if (!(need > 0)) continue;
            double share = Math.min(1, left[oxygen] / need), reached = kg * share, capacity = heatCapacity(left, kelvin, outside);
            // the zone sinters at its own temperature; what burns and the heat do not depend on it
            double hot = kelvin + (capacity > 0 ? whole.heat() * share / capacity : 0);
            var step = Regeneration.burnStep(pellet, s, reached, share * carbon[1], share * carbon[0], hot, hours, held, this::formation, solids);
            var next = share < 1 ? CatalystState.mean(List.of(step.state(), Wear.sinter(pellet, s, hot, hours)), new double[]{share, 1 - share}) : step.state();
            for (var e : step.conversion().made().entrySet()) {
                int i = axis.indexOf(e.getKey());
                if (i < 0) throw new IllegalArgumentException(e.getKey() + " is not on the world's list");
                made[i] += e.getValue();
                left[i] += e.getValue();
            }
            // the oxygen's share takes the gas's oxygen exactly: the rounding of the share's arithmetic is not left as a debit
            if (share < 1) {
                made[oxygen] -= left[oxygen];
                left[oxygen] = 0;
            }
            heat += step.heat();
            at.zone[z] = kelvin = hot;
            at.excursion |= hot > pellet.limitKelvin();
            var design = next.coke() == 0 && next.sulfided() == 0 && next.reduced() == 0 ? CatalystDesigns.intern(Regeneration.burn(pellet, next, hot, 0).design()) : zone.design();
            zones.set(z, new ReactorUnit.Zone(kg, design, next));
            any = true;
        }
        return any ? new Worn(zones, made, heat) : null;
    }

    /** The combustion mechanism, read once: the carbon oxidation surface steps the burn runs. */
    private com.wormzjl.icheme.science.combustion.Mechanism combustion;

    /**
     * The carbon the oxidation surface steps burn over {@code seconds} in gas {@code gas} (moles on the world's list) at
     * {@code kelvin} and {@code pascal} on {@code surface} m² of coked outer surface: {@code [monoxide, dioxide]}, mol. Only
     * the steps that take oxygen (the gasification steps by carbon dioxide, steam and hydrogen are left out: their products
     * are not the burn's, and at a burn's temperature they are slow).
     */
    private double[] carbonBurn(double[] gas, double kelvin, double pascal, double surface, double seconds) {
        if (combustion == null) combustion = com.wormzjl.icheme.science.combustion.Mechanism.of(world.catalog());
        var m = combustion;
        var species = m.species();
        var amounts = new double[species.size()];
        double total = 0, inside = 0;
        for (double v : gas) total += Math.max(0, v);
        for (int k = 0; k < species.size(); k++) {
            int i = axis.indexOf(species.get(k));
            amounts[k] = i < 0 ? 0 : Math.max(0, gas[i]);
            inside += amounts[k];
        }
        int o2 = m.index("Oxygen"), co = m.index("CarbonMonoxide"), co2 = m.index("CarbonDioxide");
        var out = new double[m.steps().size()];
        m.rates(amounts, Math.max(0, total - inside), kelvin, pascal, 1, surface, out, new com.wormzjl.icheme.science.combustion.Mechanism.Tally());
        double monoxide = 0, dioxide = 0;
        for (int j = 0; j < out.length; j++) {
            var step = m.steps().get(j);
            var nu = step.coefficients();
            if (!step.surface() || o2 < 0 || !(nu[o2] < 0) || !(out[j] > 0)) continue;
            if (co >= 0 && nu[co] > 0) monoxide += out[j] * seconds;
            else if (co2 >= 0 && nu[co2] > 0) dioxide += out[j] * seconds;
        }
        return new double[]{monoxide, dioxide};
    }

    /**
     * Whether a zone of {@code t}'s is plugged to the free metal carriers ({@link Regeneration#plugged}) as its state now stands: 0
     * for none, 1 where a burn opens each plugged zone, 2 where one stays plugged after a burn ({@link Regeneration#spent}).
     */
    private static int plugged(InForce t, ReactorUnit unit) {
        var w = t.wearing();
        int out = 0;
        for (int z = 0; z < unit.zones().size(); z++) {
            var zone = unit.zones().get(z);
            if (w.matches(zone, z) && Regeneration.plugged(w.pellets().get(z), zone.state(), w.freeCarrier()))
                out = Math.max(out, Regeneration.spent(w.pellets().get(z), zone.state(), w.freeCarrier()) ? 2 : 1);
        }
        return out;
    }

    // ---------------- the table's axis ----------------

    /** {@code take} on the table's axis ({@code world[k]}: its component {@code k}'s index on the world list): its moles and tags, and the energy of its moles' share. */
    private BedStream onAxis(Take take, int[] world, int tagCount) {
        int n = world.length;
        var moles = new double[n];
        double on = 0, all = 0;
        for (double m : take.moles()) all += m;
        for (int k = 0; k < n; k++) if (world[k] >= 0) on += moles[k] = take.moles()[world[k]];
        var tg = new double[tagCount][n];
        if (take.tags() != null) {
            var t = take.tags();
            for (int g = 0; g < tagCount && g < t.tags(); g++) for (int k = 0; k < n; k++) if (world[k] >= 0) tg[g][k] = t.get(g, world[k]);
        }
        return new BedStream(moles, tg, all > 0 ? take.energy() * on / all : 0);
    }

    private double[] onWorld(double[] onAxis, int[] world) {
        var out = new double[axis.size()];
        for (int k = 0; k < world.length; k++) if (world[k] >= 0) out[world[k]] += onAxis[k];
        return out;
    }

    private double[][] addTags(double[][] a, TagSet b) {
        if (b != null) for (int g = 0; g < a.length; g++) for (int c = 0; c < a[g].length; c++) a[g][c] += b.get(g, c);
        return a;
    }

    // ---------------- the jobs ----------------

    /** The setup a table is solved on: the vessel's layout and valves, the job's catalysts and sets. */
    static ReactorDesign design(FluidDeviceSpec.Reactor x, ReactorUnit unit, ReactorUnit.Job job) {
        var zones = new ArrayList<ReactorDesign.Zone>();
        var heights = x.zoneHeights();
        var held = job == null ? unit.zones() : job.zones();
        for (int z = 0; z < x.zones(); z++) {
            var zone = z < held.size() ? held.get(z) : ReactorUnit.Zone.EMPTY;
            zones.add(new ReactorDesign.Zone(heights[z], Optional.ofNullable(zone.holds() ? zone.design() : null), zone.holds() ? zone.catalystKilograms() : 0));
        }
        var distributors = new ArrayList<ReactorDesign.Distributor>();
        for (int k = 0; k < x.zones() - 1; k++) distributors.add(new ReactorDesign.Distributor(x.injects(k), x.valveCapacity(k)));
        var wells = new ArrayList<ReactorDesign.Thermowell>();
        var wz = x.wellZones();
        var wd = x.wellDepths();
        for (int w = 0; w < wz.length; w++) wells.add(new ReactorDesign.Thermowell(wz[w], wd[w]));
        var sets = job == null ? x.quenchSets() : job.quenchSets();
        for (int k = 0; k < sets.length; k++) if (!distributors.get(k).quench()) sets[k] = 0;
        return new ReactorDesign(x.diameter(), zones, distributors, wells, new ReactorDesign.Sets(job == null ? x.outletSet() : job.outletSet(), sets));
    }

    /** A job's solve inputs on {@code model} (its compounds): arithmetic on the server, no flash. */
    private BedSolve.Inputs inputs(ReactorUnit.Job job, FluidThermodynamics model, FluidDeviceSpec.Reactor x) {
        var thermo = new EngineBedThermo(model);
        var bedAxis = thermo.axis(tags.tags());
        var design = design(x, null, job);
        var catalog = world.catalog();
        var catalysts = BedSolve.Catalysts.of(design, catalog.catalysts());
        var cuts = BedSolve.Cuts.of(catalog, world.domain().packageId(), bedAxis);
        var states = new ArrayList<CatalystState>();
        for (int z = 0; z < x.zones(); z++) {
            var zone = z < job.zones().size() ? job.zones().get(z) : ReactorUnit.Zone.EMPTY;
            states.add(zone.holds() ? zone.state() : CatalystState.fresh(0));
        }
        var quench = new ArrayList<BedStream>();
        for (var q : job.quench()) quench.add(stream(q, bedAxis));
        return new BedSolve.Inputs(design, catalysts, records, bedAxis, cuts, states, stream(job.feed(), bedAxis), stream(job.hydrogen(), bedAxis), quench, job.stepHours());
    }

    /** A flow as a bed stream on {@code bedAxis} (its compounds in the flow's order). */
    private static BedStream stream(ReactorUnit.Flow flow, BedTable.Axis bedAxis) {
        int n = bedAxis.components().size();
        var tg = new double[bedAxis.tags().size()][n];
        if (flow.tags() != null) for (var e : flow.tags().byId().entrySet()) {
            int g = bedAxis.tag(e.getKey());
            if (g >= 0) System.arraycopy(e.getValue(), 0, tg[g], 0, Math.min(n, e.getValue().length));
        }
        return new BedStream(flow.moles(), tg, flow.energy());
    }

    /** {@code take} over {@code seconds} as a flow on {@code compounds}. */
    private ReactorUnit.Flow flow(Take take, List<String> compounds, double seconds) {
        int m = compounds.size();
        var moles = new double[m];
        var index = new int[m];
        for (int k = 0; k < m; k++) {
            index[k] = axis.indexOf(compounds.get(k));
            moles[k] = index[k] < 0 ? 0 : take.moles()[index[k]] / seconds;
        }
        AccountTags held = null;
        if (take.tags() != null) {
            var kg = take.tags().kg();
            var byId = new TreeMap<String, double[]>();
            for (int g = 0; g < kg.length; g++) {
                var row = new double[m];
                boolean any = false;
                for (int k = 0; k < m; k++)
                    if (index[k] >= 0) {
                        row[k] = kg[g][index[k]] / seconds;
                        any |= row[k] != 0;
                    }
                if (any) byId.put(tags.tags().get(g).id(), row);
            }
            held = new AccountTags(byId);
        }
        return new ReactorUnit.Flow(moles, held, take.energy() / seconds);
    }

    /** The compounds a job is solved on: those the intake holds, the products a bed makes, and every cut of the world's list. */
    private List<String> compounds(Take... takes) {
        var out = new ArrayList<String>();
        for (int i = 0; i < axis.size(); i++) {
            boolean held = false;
            for (var t : takes) held |= t.moles()[i] > 0;
            if (held || BedTable.COMPOUNDS.contains(axis.get(i)) || cuts[i]) out.add(axis.get(i));
        }
        return model(out).components();
    }

    /**
     * Asks the next table, on a cycle that took oil: where none is in force, or where a band moved against the one in
     * force. One is in flight at a time, so what moves meanwhile is read against the one that comes. A band that is not urgent,
     * and any reason after a refusal, waits {@link #SPACING_TICKS} from the last asked; a table refused is forgotten once the
     * intake is back inside the bands of the one in force.
     */
    private void request(Run r, long tick, FluidDeviceSpec.Reactor x, ReactorUnit unit, Take feed, Take hydrogen, Take quench, double[] valves, double C,
                         BedCycle.CycleResult result) {
        if (!r.pending.isEmpty()) return;
        boolean urgent = true;
        if (r.table != null) {
            var t = r.table;
            var ref = t.table().reference();
            var job = t.job;
            // a quench set (stored or planned) moves the quench flows, which the bands read; it asks no table at once, so a loop
            // moving its plan each cadence does not ask a table each cycle
            boolean setChanged = job.outletSet() != x.outletSet() || !sameLayout(t.layout, x);
            var bedAxis = t.table().axis();
            var mass = bedAxis.molarMass();
            var onFeed = onAxis(feed, t.world, tags.tagCount());
            var onHydrogen = onAxis(hydrogen, t.world, tags.tagCount());
            double feedMass = onFeed.mass(mass);
            var shares = new double[mass.length];
            for (int k = 0; k < shares.length; k++) shares[k] = feedMass > 0 ? onFeed.moles()[k] * mass[k] / feedMass : 0;
            var present = new TreeSet<String>();
            for (int i = 0; i < axis.size(); i++) if (feed.moles()[i] + hydrogen.moles()[i] + quench.moles()[i] > 0) present.add(axis.get(i));
            // The inlet's temperature as the cycle read it (its top zone's shift, at one composition).
            double kelvin = result == null ? ref.inletKelvin() : result.readings().zoneInletKelvin()[0];
            double oil = BedCycle.oil(mass, bedAxis.cutIndices(), onFeed, onHydrogen);
            double perKilogram = oil > 0 && bedAxis.hydrogen() >= 0 ? (onFeed.moles()[bedAxis.hydrogen()] + onHydrogen.moles()[bedAxis.hydrogen()]) / oil : 0;
            var quenchFlows = new ArrayList<Double>();
            for (double v : valves) quenchFlows.add(v);
            var now = new BedBands.Now(present, shares, shares(onHydrogen.moles()), perKilogram, kelvin, oil / C, quenchFlows, activity(t, unit), BedBands.sites(t.table(), records, onFeed, onHydrogen),
                    BedBands.sulfur(t.table(), records, onFeed, onHydrogen), setChanged);
            // the streams the table was solved on are its job's, on the table's own list
            BedStream wasFeed = stream(job.feed(), bedAxis), wasHydrogen = stream(job.hydrogen(), bedAxis);
            var moved = BedBands.check(ref, shares(job.hydrogen().moles()), BedBands.sites(t.table(), records, wasFeed, wasHydrogen), BedBands.sulfur(t.table(), records, wasFeed, wasHydrogen), now);
            boolean bounded = result != null && result.conditions().contains(BedCycle.Condition.SHIFT_BOUNDED);
            if (moved.isEmpty() && !bounded) {
                r.refusal = null;
                return;
            }
            urgent = setChanged || bounded || moved.orElse("").startsWith("a new component");
        }
        if ((!urgent || r.refusal != null) && tick - r.lastAsked < SPACING_TICKS) return;
        r.lastAsked = tick;
        try {
            var compounds = compounds(feed, hydrogen, quench);
            var quenchFlows = new ArrayList<ReactorUnit.Flow>();
            double valveTotal = 0;
            for (double v : valves) valveTotal += v;
            for (int k = 0; k < x.zones() - 1; k++) {
                double f = valveTotal > 0 ? valves[k] / valveTotal : 0;
                quenchFlows.add(flow(quench.times(f, tags), compounds, C));
            }
            var model = model(compounds);
            var job = new ReactorUnit.Job(tick, tick + APPLY_TICKS, compounds, flow(feed, compounds, C), flow(hydrogen, compounds, C), quenchFlows, laidOut(unit, x.zones()), x.outletSet(), x.quenchSets(), C / 3600);
            var p = new Pending(job, model, x, false);
            r.pending.addLast(p);
            submit(r, p);
        } catch (IllegalArgumentException refused) {
            r.refusal = refused.getMessage();
        }
    }

    /** {@code moles} as shares of their sum; all 0 where they sum to 0. */
    private static double[] shares(double[] moles) {
        double sum = 0;
        for (double v : moles) sum += v;
        var out = new double[moles.length];
        if (sum > 0) for (int i = 0; i < out.length; i++) out[i] = moles[i] / sum;
        return out;
    }

    /**
     * Each zone's activity ({@link Activity#sites}) and its pore mouths' fill by metals ({@link Activity#mouthFill}) as its state
     * now stands, on the table's pellets; NaN for a zone that holds none of the table's catalyst. Per-zone scalars for the page.
     */
    private static double[][] zoneReadings(InForce t, ReactorUnit unit) {
        int n = unit.zones().size();
        var sites = new double[n];
        var fill = new double[n];
        Arrays.fill(sites, Double.NaN);
        Arrays.fill(fill, Double.NaN);
        var w = t.wearing();
        for (int z = 0; z < n; z++) {
            var zone = unit.zones().get(z);
            if (!w.matches(zone, z)) continue;
            var a = Activity.of(w.pellets().get(z), zone.state());
            sites[z] = a.sites();
            fill[z] = a.mouthFill();
        }
        return new double[][]{sites, fill};
    }

    /**
     * Each zone's activity now (the activity band): its sites ({@link Activity#sites}) at its state, on the table's pellet,
     * as the solve counts them; the table's own where the zone's catalyst is not the table's.
     */
    private static double[] activity(InForce t, ReactorUnit unit) {
        var out = t.table().reference().zoneActivity().clone();
        var w = t.wearing();
        for (int z = 0; z < out.length && z < unit.zones().size(); z++) {
            var zone = unit.zones().get(z);
            if (w.matches(zone, z))
                out[z] = Activity.of(w.pellets().get(z), zone.state()).sites();
        }
        return out;
    }

    // ---------------- reads ----------------

    /** The cycles that could not convert. */
    long failed() {
        return failed;
    }

    /** Unit {@code unit}'s last cycle as the page reads it, or null for a unit with no run. */
    public Shown shown(long unit) {
        var r = runs.get(unit);
        return r == null ? null : r.shown;
    }

    /** The wall's node of unit {@code unit}'s table in force, or null. */
    com.wormzjl.icheme.science.fluid.network.PassiveNetwork.Reservoir wall(long unit) {
        var r = runs.get(unit);
        return r == null || r.table == null ? null : r.table.wall();
    }

    /** The table in force of unit {@code unit}, or null (the tests' and the page's read). */
    BedTable table(long unit) {
        var r = runs.get(unit);
        return r == null || r.table == null ? null : r.table.table();
    }

    /** What the engine keeps of unit {@code unit} between two cycles beside its facts: its run (the memory test's read; null for none). */
    Object kept(long unit) {
        return runs.get(unit);
    }

    /** The tables in flight of unit {@code unit} (the tests' read). */
    int pending(long unit) {
        var r = runs.get(unit);
        return r == null ? 0 : r.pending.size();
    }
}
