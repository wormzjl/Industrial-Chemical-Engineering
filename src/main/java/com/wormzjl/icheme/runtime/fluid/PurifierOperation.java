package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.adsorption.Adsorbent;
import com.wormzjl.icheme.science.adsorption.AdsorbentBed;
import com.wormzjl.icheme.science.adsorption.CycleChart;
import com.wormzjl.icheme.science.adsorption.SwingJob;
import com.wormzjl.icheme.science.adsorption.SwingSequencer;
import com.wormzjl.icheme.science.equipment.AdsorberBeds;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.plant.port.PortAccounts;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.LongFunction;
import org.jetbrains.annotations.Nullable;

/**
 * The pressure swing adsorber sets' cycles (batches 2026-12-23-test-world-hydroprocessing, PG, and 2026-12-25-pressure-swing-adsorption,
 * W2). Every {@link #CYCLE_TICKS} of committed online time, once the islands of its nozzles have booked through the cycle's tick, a cycle
 * takes the whole feed account and books a product and a tail gas through the set's {@link SwingSequencer}: arithmetic on the server
 * thread. When the sequencer starts a bed cycle, the unit's cycle waits for it: one cycle of the model bed, solved on a worker
 * ({@link SwingJob}).
 *
 * <p>The model holds the gases the adsorbent has a record of; every other compound of the feed, its solids and its contents leave with the
 * tail gas. What the beds hold is a fact ({@link PurifierUnit.Holdup}). By compound, the feed is the two outlets and what the holdup gained,
 * the tail gas the rest. The product takes its enthalpy at the bed cycle's product temperature, and the tail gas and the holdup share what
 * is left by mole: at a steady state the tail gas carries the feed's energy less the product's.
 *
 * <p>An engine cycle with no feed stops the sequencer: the beds are shut and hold what they hold. A set that cannot run ({@link #shut})
 * takes no feed.
 */
public final class PurifierOperation implements LoggedUnitCut.Cycles {
    public static final int CYCLE_TICKS = PortAccounts.CYCLE_TICKS;
    /** A refused feed is not asked again while its mole shares are within this in sum, and its energy within this, J/mol. */
    private static final double CONTENTS = 1e-4, ENERGY = 1.5;
    /** Where the search for the first feed's temperature starts, K: a guess only. */
    private static final double GUESS = 310;
    /** What a feed weighs before the first came, kg/mol: nitrogen's, over most feeds', so the first cycle's feed, which the first bed cycle is solved on, is what the line brings. */
    private static final double FIRST_WEIGHT = 28.014e-3;
    /** The feed is held at the lifting speed from this share of it on. */
    private static final double LIFTS = .98;
    /** The least charge a set runs on, as a share of the full one. */
    public static final double LEAST_CHARGE = .25;
    /** Compounds the adsorbent does not hold are named over the first share of the feed by mole, each over the second. */
    private static final double NOT_HELD_SHARE = 1e-3, NAMED_SHARE = 1e-4;
    /** What a set can have to say, by name: the page and the control system read the names, the status string its {@code text}. */
    public enum Notice {
        NO_SET("NO SET PRESSURE"), SEQUENCER_STOPPED("STOPPED"), NO_ADSORBENT("NO ADSORBENT"), NO_BEDS("NO BEDS"), ONE_BED("ONE BED"), LOW_CHARGE("LOW CHARGE"), TAIL_PRESSURE("TAIL PRESSURE"),
        CYCLE_REFUSED("CYCLE REFUSED"), NOT_HELD("NOT HELD"), BED_LIFTING("BED LIFTING"), NO_NET_PRODUCT("NO NET PRODUCT"), LONGEST_STEP("LONGEST STEP"), SHORTEST_STEP("SHORTEST STEP");

        public final String text;

        Notice(String text) {
            this.text = text;
        }

        Said of(String detail) {
            return new Said(this, detail);
        }
    }

    /** A notice with what it says of this unit. */
    public record Said(Notice notice, String detail) {
        @Override
        public String toString() {
            return notice.text + ": " + detail;
        }
    }

    /** {@link Notice#NO_SET}'s words. */
    public static final String NO_SET = Notice.NO_SET.text;
    /** A bed cycle whose product is under this share of its feed has none. */
    private static final double NO_PRODUCT = 1e-9;

    /** Where the bed cycles are solved: on a worker, the outcome handed back on the server thread (null: the worker did not finish it). */
    public interface Solves {
        /** Submits {@code job} on {@code model} for unit {@code unit}; false where the service refuses it now. */
        boolean submit(long unit, FluidThermodynamics model, SwingJob.Job job, Consumer<SwingJob.Outcome> done);
    }

    /** Solves each bed cycle at once on the calling thread: a test world's. */
    public static final Solves INLINE = (unit, model, job, done) -> {
        done.accept(SwingJob.solve(model, job, () -> {
        }));
        return true;
    };

    /**
     * What a reader sees of a unit's last cycle: its feed, product and tail gas, kg/s; the product's temperature, K (NaN without product);
     * the hydrogen in the product and in the tail gas, mol/s; the hydrogen sulfide's mole share in the feed and in the product; what it says ({@code said});
     * and its bed cycle, null before the first.
     */
    public record Shown(double feed, double product, double offGas, double temperature, double hydrogen, double hydrogenLost, double sulfideIn, double sulfideOut, List<Said> said, @Nullable Bed bed) {
        static final Shown IDLE = idle(List.of(), null);

        static Shown idle(List<Said> said, @Nullable Bed bed) {
            return new Shown(0, 0, 0, Double.NaN, 0, 0, 0, 0, List.copyOf(said), bed);
        }

        /** What the unit says, in the status string's words. */
        public List<String> notices() {
            return said.stream().map(Said::toString).toList();
        }
    }

    /**
     * The bed cycle in force. Readings are of its solved cycle; one without its gas is NaN.
     *
     * @param program         the sequencer's settings in force, and {@code pending} those that start with the next bed cycle (null: none)
     * @param phase           the place in the bed cycle, 0 to 1
     * @param seconds         the bed cycle, s
     * @param purity          the light gas's share of the product
     * @param recovery        the light gas in the product per light gas fed
     * @param speed           the gas's speed over a bed on feed at the last cycle's feed, m/s, and {@code lift} the speed that lifts the pellets
     * @param drop            the pressure drop over a bed on feed, Pa
     * @param hottest         the highest bed temperature, K
     * @param tailTemperature the tail gas's temperature as the last cycle booked it, K; NaN without tail gas
     * @param holdup          what the beds hold, mol
     */
    public record Bed(SwingSequencer.Program program, SwingSequencer.@Nullable Program pending, double phase, double seconds, double purity, double recovery, double speed, double lift, double drop,
                      double hottest, double tailTemperature, double holdup) {
    }

    /** What a set stands with at a cycle: its beds and its program, or the notice why it is shut. */
    private record Standing(@Nullable Said shut, @Nullable Adsorbent adsorbent, PurifierUnit.@Nullable Basis basis, SwingSequencer.@Nullable Program program) {
        static Standing shut(Notice notice, String text) {
            return new Standing(notice.of(text), null, null, null);
        }
    }

    /** One unit's bed cycles on one basis (state). */
    private static final class Swing {
        final PurifierUnit.Basis basis;
        final SwingSequencer sequencer;
        /** The held gases' places on the world list. */
        final int[] places;
        SwingJob.@Nullable Profile profile;
        SwingJob.@Nullable Readings readings;
        /** The product's share of the feed by the table in force, by mass, and the feed's mass per mole of held gas, kg, of the last cycle. */
        double share, kilograms;
        /** The product's molar enthalpy, J/mol, of the bed cycle before: an engine cycle that spans two books each part at its own. */
        double endedEnthalpy;

        Swing(PurifierUnit.Basis basis, SwingSequencer sequencer, int[] places) {
            this.basis = basis;
            this.sequencer = sequencer;
            this.places = places;
        }

        PurifierUnit.@Nullable Swing saved() {
            return sequencer.table() == null ? null : new PurifierUnit.Swing(basis, sequencer.saved(), profile, readings, share, kilograms, endedEnthalpy);
        }
    }

    /** A bed cycle asked: on what, and for which feed. */
    private record Asked(PurifierUnit.Basis basis, SwingSequencer.Program program, UnitCut.Contents feed, FluidThermodynamics model, SwingJob.Job job) {
    }

    /** One unit's run (state). */
    private static final class Run {
        final long unit;
        long nextCycle;
        @Nullable Swing swing;
        /** The bed cycle a load brought, until the set stands with its basis. */
        PurifierUnit.@Nullable Swing restored;
        /** The bed cycle the next cycle waits for, and whether the service took it. */
        @Nullable Asked asked;
        boolean submitted, retried;
        /** The last cycle whose bed cycle got a refusal and none in force to go on with: it takes nothing and asks no more. */
        long refused = Long.MIN_VALUE;
        /** The one refused last, with the reason, until one is solved: with none in force, one like it is refused with no new solve. */
        @Nullable Asked refusal;
        @Nullable String reason;
        /** What the last feed weighed, kg/mol. */
        double weight = FIRST_WEIGHT;
        Shown shown;

        Run(long unit, long nextCycle) {
            this.unit = unit;
            this.nextCycle = nextCycle;
        }
    }

    private final PurifierCut cut;
    private final WorldTopologyLedger topology;
    private final IslandCoordinator coordinator;
    private final LongFunction<Long> owner;
    private final FluidThermodynamics world;
    private final List<String> axis;
    private final TagModel tags;
    private final int hydrogen, sulfide;
    private final Map<Long, Run> runs = new TreeMap<>();
    private Solves solves = INLINE;
    private LongFunction<AdsorberCharge.Size> sizes = unit -> null;
    private boolean booked, cycling;
    private long solved;

    PurifierOperation(PurifierCut cut, WorldTopologyLedger topology, IslandCoordinator coordinator, LongFunction<Long> owner, FluidThermodynamics world) {
        this.cut = cut;
        this.topology = topology;
        this.coordinator = coordinator;
        this.owner = owner;
        this.world = world;
        axis = List.copyOf(world.components());
        tags = world.tagModel();
        hydrogen = axis.indexOf("Hydrogen");
        sulfide = axis.indexOf("HydrogenSulfide");
    }

    /** Where this world's bed cycles are solved (by default at once, on the calling thread). */
    public void solves(Solves value) {
        solves = Objects.requireNonNull(value);
    }

    /** Where the units' beds are read: a set's by its identity, null where its structure is not known. */
    void sizes(LongFunction<AdsorberCharge.Size> value) {
        sizes = Objects.requireNonNull(value);
    }

    /** The bed cycles asked and answered since this world was made (a counter for the tests). */
    long solved() {
        return solved;
    }

    /** What unit {@code unit}'s run keeps between two cycles, for the memory gate. */
    Object kept(long unit) {
        return runs.get(unit);
    }

    /** Unit {@code unit}'s last cycle, or null before its first. */
    public @Nullable Shown shown(long unit) {
        var r = runs.get(unit);
        return r == null ? null : r.shown;
    }

    // ---------------- runs ----------------

    @Override public Object unit(long unit) {
        return run(unit);
    }

    private Run run(long unit) {
        var r = runs.get(unit);
        if (r != null) return r;
        var u = topology.purifier(unit);
        var s = u == null ? null : u.state();
        if (s == null) r = new Run(unit, PortAccounts.cycleAfter(coordinator.now()));
        else {
            r = new Run(unit, PortAccounts.cycleAt(s.nextCycle()));
            r.restored = s.swing();
            cut.restore(unit, s.logs());
        }
        runs.put(unit, r);
        schedule();
        return r;
    }

    @Override public boolean cycledThrough(long unit, long tick) {
        return run(unit).nextCycle > tick;
    }

    @Override public long nextCycle(long unit) {
        var r = runs.get(unit);
        return r == null ? Long.MAX_VALUE : r.nextCycle;
    }

    @Override public long cycleDue(long unit) {
        var r = runs.get(unit);
        if (r != null) return r.nextCycle;
        var u = topology.purifier(unit);
        return u == null || u.state() == null ? Long.MAX_VALUE : u.state().nextCycle();
    }

    @Override public void forget(long unit) {
        runs.remove(unit);
    }

    // ---------------- the schedule ----------------

    /** The next cycle deadline: the earliest cycle still ahead; one already due waits for its ports' bookings or its bed cycle. */
    private void schedule() {
        long now = coordinator.now(), next = Long.MAX_VALUE;
        for (var r : runs.values()) next = Math.min(next, r.nextCycle > now ? r.nextCycle : now + CYCLE_TICKS);
        coordinator.schedule(IslandScheduler.Kind.PURIFIER_CYCLE, next, this::due);
    }

    @Override public void booked() {
        booked = true;
    }

    /** The decision point: a bed cycle the service refused is asked again; a cycle a booking let through runs. */
    @Override public void decide() {
        if (cycling) return;
        for (var r : List.copyOf(runs.values())) if (r.asked != null && !r.submitted) submit(r);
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
            for (var r : List.copyOf(runs.values())) {
                while (runs.get(r.unit) == r && r.nextCycle <= now && portsThrough(r) && ready(r)) {
                    long tick = r.nextCycle;
                    var holdup = cycle(r, tick);
                    r.nextCycle += CYCLE_TICKS;
                    // One write, on the unit as the cycle's bookings left it: the holdup is of the same cycle as the accounts.
                    topology.purifier(cut.unit(r.unit).withHoldup(holdup).withState(new PurifierUnit.State(r.nextCycle, r.swing == null ? r.restored : r.swing.saved(), cut.logs(r.unit))));
                    cut.cycled(r.unit, tick);
                }
            }
        } finally {
            cycling = false;
        }
        schedule();
    }

    private boolean portsThrough(Run r) {
        for (var n : PurifierCut.Nozzle.values()) {
            Long island = owner.apply(PurifierCut.identity(r.unit, n, true));
            if (island != null && !coordinator.through(island, r.nextCycle)) return false;
        }
        return true;
    }

    // ---------------- the set ----------------

    /** What unit {@code unit} stands with now. */
    private Standing standing(long unit) {
        var reg = topology.active().get(unit);
        if (!PurifierCut.cut(reg)) return Standing.shut(Notice.NO_SET, "no adsorber set");
        var spec = cut.planned(unit, reg.spec().purifier());
        var charge = cut.unit(unit).charge();
        if (!(spec.productSet() > 0)) return Standing.shut(Notice.NO_SET, "the set takes nothing until its product has a set pressure");
        if (!spec.run()) return Standing.shut(Notice.SEQUENCER_STOPPED, "the sequencer is off");
        if (!charge.holds()) return Standing.shut(Notice.NO_ADSORBENT, "the set takes nothing until its beds are charged");
        var adsorbent = MaterialRuntime.active().adsorbents().adsorbents().get(charge.adsorbent());
        if (adsorbent == null) return Standing.shut(Notice.NO_ADSORBENT, "no record of " + charge.adsorbent());
        var held = axis.stream().filter(adsorbent.gases()::containsKey).toList();
        if (held.isEmpty()) return Standing.shut(Notice.NO_ADSORBENT, "it holds no gas of this world");
        var size = sizes.apply(unit);
        if (size == null) return Standing.shut(Notice.NO_BEDS, "the set's structure is not known");
        if (size.beds() < 2) return Standing.shut(Notice.ONE_BED, "a swing needs two beds");
        double area = size.beds() * Math.PI / 4 * size.diameter() * size.diameter(), full = AdsorberBeds.depth(size.diameter()), height = Math.min(full, charge.kilograms() / (area * adsorbent.bulkDensity()));
        if (height < LEAST_CHARGE * full) return Standing.shut(Notice.LOW_CHARGE, "the set takes nothing under a quarter of its full charge");
        double high = spec.productSet() + AdsorbentBed.PRESSURE_DROP;
        if (!(spec.tailSet() < high)) return Standing.shut(Notice.TAIL_PRESSURE, "the tail gas is set at the beds' pressure or over it");
        int most = CycleChart.mostEqualizations(size.beds()), equalizations = spec.equalizations() == FluidDeviceSpec.Purifier.MOST_EQUALIZATIONS ? most : Math.min(most, spec.equalizations());
        var mode = switch (spec.stepMode()) {
            case TIME -> SwingSequencer.StepMode.TIME;
            case FEED_VOLUME -> SwingSequencer.StepMode.FEED_VOLUME;
        };
        return new Standing(null, adsorbent, new PurifierUnit.Basis(adsorbent.id(), adsorbent.revision(), size.beds(), size.diameter(), height, held),
                new SwingSequencer.Program(size.beds(), equalizations, mode, spec.adsorptionSeconds(), spec.feedVolumes(), spec.purge(), high, spec.tailSet()));
    }

    /** Whether unit {@code unit} takes feed when it comes. */
    boolean runs(long unit) {
        return standing(unit).shut == null;
    }

    /** The product's share, by mass, of unit {@code unit}'s feed by the bed cycle in force; 1 before its first. It stands while the unit takes nothing. */
    double productShare(long unit) {
        var r = runs.get(unit);
        return r == null ? 1 : r.swing != null && r.swing.readings != null ? r.swing.share : r.swing == null && r.restored != null ? r.restored.share() : 1;
    }

    /** What unit {@code unit}'s last feed weighed, kg/mol; {@link #FIRST_WEIGHT} before its first. */
    double feedWeight(long unit) {
        var r = runs.get(unit);
        return r == null ? FIRST_WEIGHT : r.weight;
    }

    /** The feed, kg/s, at which the gas in unit {@code unit}'s bed on feed lifts the pellets; no limit before its first bed cycle. */
    double liftingFeed(long unit) {
        var r = runs.get(unit);
        var read = r == null ? null : r.swing != null ? r.swing.readings : r.restored != null ? r.restored.readings() : null;
        double kilograms = read == null ? 0 : r.swing != null ? r.swing.kilograms : r.restored.kilograms();
        return kilograms > 0 && read.speed() > 0 ? read.flow() * (read.lift() / read.speed()) * kilograms : Double.POSITIVE_INFINITY;
    }

    // ---------------- the bed cycle ----------------

    /**
     * Whether the next cycle can run: the unit takes nothing, no bed cycle is due, or the one that is has its answer. Else it is asked. A
     * bed cycle of another basis (the charge, the beds, the list or the record has changed) is dropped here: the next one starts on a new
     * model bed and on what the unit holds.
     */
    private boolean ready(Run r) {
        if (r.asked != null) return false;
        var set = standing(r.unit);
        if (set.shut != null) return true;
        if (r.swing != null && !r.swing.basis.equals(set.basis)) {
            r.swing = null;
            r.refusal = null;
            r.reason = null;
        }
        if (r.restored != null) {
            if (r.swing == null && r.restored.basis().equals(set.basis)) {
                var from = r.restored;
                r.swing = swing(r.unit, set, places -> SwingSequencer.restore(set.basis.volume(), places, from.sequencer()));
                r.swing.profile = from.profile();
                r.swing.readings = from.readings();
                r.swing.share = from.share();
                r.swing.kilograms = from.kilograms();
                r.swing.endedEnthalpy = from.endedEnthalpy();
            }
            r.restored = null;
        }
        if (r.swing == null) r.swing = swing(r.unit, set, holdup -> new SwingSequencer(set.program, set.basis.volume(), holdup));
        var s = r.swing;
        s.sequencer.program(set.program);
        var feed = feed(r, r.nextCycle);
        if (feed == null) return true;
        if (s.readings == null) {
            var stands = cut.unit(r.unit).holdup();
            s.sequencer.starts(stands.energy() - total(stands.moles()) * (feed.energy() / total(feed.moles())));
        }
        if (r.refused == r.nextCycle) return true;
        double[] f = held(s, feed.moles());
        double seconds = coordinator.time().seconds(CYCLE_TICKS);
        if (!(total(f) > 0) || !s.sequencer.due(f, seconds)) return true;
        if (s.readings == null && r.refusal != null && r.refusal.basis.equals(set.basis) && r.refusal.program.equals(set.program) && like(r.refusal.feed, feed)) {
            r.refused = r.nextCycle;
            return true;
        }
        var compounds = new ArrayList<>(set.basis.held());
        double[] n = feed.moles();
        for (int i = 0; i < n.length; i++) if (n[i] > 0 && !compounds.contains(axis.get(i))) compounds.add(axis.get(i));
        compounds.remove(CubicPhaseEvaluator.WATER);
        var model = world.on(compounds);
        double kelvin = s.readings == null ? GUESS : s.readings.feedKelvin();
        r.asked = new Asked(set.basis, set.program, feed, model, new SwingJob.Job(set.adsorbent, set.basis.held(), set.basis.diameter(), set.basis.height(),
                s.sequencer.request(f, seconds, kelvin), s.profile, PortAccounts.onIsland(model.components(), axis, n), feed.energy(), feed.solids(), set.program.high() - AdsorbentBed.PRESSURE_DROP));
        r.retried = false;
        submit(r);
        return r.asked == null;
    }

    /** The bed cycles of {@code unit} on {@code set}, the sequencer made on what the unit holds of its gases. */
    private Swing swing(long unit, Standing set, java.util.function.Function<double[], SwingSequencer> sequencer) {
        int[] places = set.basis.held().stream().mapToInt(axis::indexOf).toArray();
        double[] all = cut.unit(unit).holdup().moles(), holdup = new double[places.length];
        for (int i = 0; i < places.length && all.length > 0; i++) holdup[i] = all[places[i]];
        return new Swing(set.basis, sequencer.apply(holdup), places);
    }

    private static double[] held(Swing s, double[] moles) {
        double[] f = new double[s.places.length];
        for (int i = 0; i < f.length; i++) f[i] = moles[s.places[i]];
        return f;
    }

    /** What the cycle at {@code tick} takes: the whole feed account; null for a trace. */
    private UnitCut.@Nullable Contents feed(Run r, long tick) {
        var feed = cut.asOf(r.unit, PurifierCut.Nozzle.FEED, tick);
        return cut.mass(feed.moles()) > UnitCut.TRACE_KG ? feed : null;
    }

    /** Whether {@code now} is {@code before}'s gas within {@link #CONTENTS} and {@link #ENERGY}. */
    private static boolean like(UnitCut.Contents before, UnitCut.Contents now) {
        double[] a = now.moles(), b = before.moles();
        double total = total(a), was = total(b), apart = 0;
        for (int i = 0; i < a.length; i++) apart += Math.abs(a[i] / total - b[i] / was);
        return apart <= CONTENTS && Math.abs(now.energy() / total - before.energy() / was) <= ENERGY;
    }

    private void submit(Run r) {
        var asked = r.asked;
        r.submitted = true;
        boolean taken = solves.submit(r.unit, asked.model, asked.job, outcome -> answered(r, asked, outcome));
        if (!taken && r.asked == asked) r.submitted = false;
    }

    /**
     * A bed cycle's outcome, on the server thread. One the worker did not finish is asked once more; a second is a refusal. One whose basis
     * no longer stands is dropped. A refusal runs the bed cycle in force once more; with none, the cycle takes nothing.
     */
    private void answered(Run r, Asked asked, SwingJob.@Nullable Outcome outcome) {
        if (runs.get(r.unit) != r || r.asked != asked) return;
        if (outcome == null && !r.retried) {
            r.retried = true;
            r.submitted = false;
            return;
        }
        r.asked = null;
        solved++;
        var s = r.swing;
        var set = standing(r.unit);
        if (set.shut == null && set.basis.equals(asked.basis)) {
            if (outcome instanceof SwingJob.Solved cycle) {
                s.sequencer.start(cycle.result());
                s.endedEnthalpy = s.readings == null ? 0 : s.readings.productEnthalpy();
                s.profile = cycle.profile();
                s.readings = cycle.readings();
                r.refusal = null;
                r.reason = null;
            } else {
                r.refusal = asked;
                r.reason = outcome instanceof SwingJob.Refused why ? why.reason() : "the solve did not end";
                if (s.readings != null) {
                    s.sequencer.again();
                    s.endedEnthalpy = s.readings.productEnthalpy();
                } else r.refused = r.nextCycle;
            }
        }
        due();
    }

    // ---------------- the cycle ----------------

    /** Books unit {@code r}'s cycle at {@code tick} and gives what its beds then hold. */
    private PurifierUnit.Holdup cycle(Run r, long tick) {
        var before = cut.unit(r.unit).holdup();
        var set = standing(r.unit);
        var feed = set.shut == null ? feed(r, tick) : null;
        var s = r.swing;
        var notices = new ArrayList<Said>();
        if (set.shut != null) notices.add(set.shut);
        else if (r.reason != null) notices.add(Notice.CYCLE_REFUSED.of((s.readings == null ? "the set takes nothing" : "the last bed cycle runs once more") + " (" + r.reason + ")"));
        double[] in = feed == null ? null : feed.moles(), f = feed == null ? null : held(s, in);
        double fed = feed == null ? 0 : total(f), seconds = coordinator.time().seconds(CYCLE_TICKS);
        if (feed != null) r.weight = cut.weight(in);
        if (feed == null || fed > 0 && s.readings == null) {
            r.shown = Shown.idle(notices, bed(s, total(before.moles()), 0, Double.NaN));
            return before;
        }
        int n = in.length;
        // Held by no bed of this adsorbent: what the feed has of it, and what another charge left in the holdup.
        double[] holds = before.moles().length == 0 ? new double[n] : before.moles(), product = new double[n], tail = new double[n], left = new double[n];
        for (int c = 0; c < n; c++) tail[c] = in[c] + holds[c];
        double[] made = new double[f.length], rest = new double[f.length];
        if (fed > 0) s.sequencer.book(f, seconds, s.readings.feedKelvin(), made, rest);
        double[] now = s.sequencer.holdup();
        for (int i = 0; i < f.length; i++) {
            int c = s.places[i];
            product[c] = made[i];
            tail[c] = rest[i];
            left[c] = now[i];
        }
        double gas = total(product), gone = total(tail), kept = total(left), pool = before.energy() + feed.energy();
        // A repeated bed cycle's product leaves with the feed's heat. With nothing left to share it, the product takes the whole.
        double old = s.sequencer.endedProduct(), fresh = feed.energy() / total(in);
        double ended = s.sequencer.endedProductAtFeed() ? fresh : s.endedEnthalpy, inForce = s.sequencer.productAtFeed() || s.readings == null ? fresh : s.readings.productEnthalpy();
        double energy = gone + kept > 0 ? gas * (old * ended + (1 - old) * inForce) : pool;
        pool -= energy;
        // The tail gas and the held gas share one molar enthalpy; what the beds store beside their gas stays.
        double out = gone + kept > 0 ? kept > 0 ? (pool - s.sequencer.reservoir()) * (gone / (gone + kept)) : pool : 0;
        TagSet none = feed.tags() == null ? null : tags.adopt(new double[tags.tagCount()][n]);
        cut.moved(r.unit, PurifierCut.Nozzle.FEED, tick, false, in, feed.energy(), feed.solids(), feed.tags());
        cut.moved(r.unit, PurifierCut.Nozzle.PRODUCT, tick, true, product, energy, SolidInventory.EMPTY, none);
        cut.moved(r.unit, PurifierCut.Nozzle.REGENERATION_OUTLET, tick, true, tail, out, feed.solids(), feed.tags());

        if (fed > 0) {
            double[] table = new double[n], yield = s.sequencer.table().yield();
            for (int i = 0; i < f.length; i++) table[s.places[i]] = yield[i] * fed;
            s.share = Math.min(1, cut.mass(table) / cut.mass(in));
            s.kilograms = cut.mass(in) / fed;
            if (!(total(yield) > NO_PRODUCT)) notices.add(Notice.NO_NET_PRODUCT.of("the beds keep all of this bed cycle's product"));
        }
        notHeld(in, fed, s, notices);
        if (cut.mass(in) / seconds > LIFTS * liftingFeed(r.unit)) notices.add(Notice.BED_LIFTING.of("the feed is held at the speed that lifts the pellets"));
        if (s.sequencer.longest()) notices.add(Notice.LONGEST_STEP.of("the feed is too small for the set feed per step"));
        if (s.sequencer.shortest()) notices.add(Notice.SHORTEST_STEP.of("the feed is too large for the set feed per step"));
        double tailKelvin = gone > 0 && s.readings != null ? s.readings.tailKelvin(out / gone) : Double.NaN;
        r.shown = new Shown(cut.mass(in) / seconds, cut.mass(product) / seconds, cut.mass(tail) / seconds, gas > 0 ? s.sequencer.productKelvin() : Double.NaN, hydrogen < 0 ? 0 : product[hydrogen] / seconds,
                hydrogen < 0 ? 0 : tail[hydrogen] / seconds, sulfide < 0 ? 0 : in[sulfide] / total(in), sulfide < 0 || !(gas > 0) ? 0 : product[sulfide] / gas, List.copyOf(notices), bed(s, kept, fed / seconds, tailKelvin));
        return new PurifierUnit.Holdup(left, kept > 0 ? pool - out : 0);
    }

    /** The bed cycle in force as a reader sees it at {@code flow} mol/s of held gas; null before the first. */
    private static @Nullable Bed bed(@Nullable Swing s, double holdup, double flow, double tailKelvin) {
        if (s == null || s.readings == null) return null;
        var x = s.readings;
        return new Bed(s.sequencer.program(), s.sequencer.pending(), s.sequencer.phase(), s.sequencer.cycleSeconds(), x.purity(), x.recovery(), x.speed() * flow / x.flow(), x.lift(), x.drop(),
                x.hottest(), tailKelvin, holdup);
    }

    /** The notice of the compounds in {@code in} that the adsorbent does not hold, {@code fed} mol of it held. */
    private void notHeld(double[] in, double fed, Swing s, List<Said> notices) {
        double all = total(in);
        if (!(all - fed > NOT_HELD_SHARE * all)) return;
        var names = new ArrayList<String>();
        for (int c = 0; c < in.length; c++) if (in[c] > NAMED_SHARE * all && !s.basis.held().contains(axis.get(c))) names.add(axis.get(c));
        notices.add(Notice.NOT_HELD.of(String.join(", ", names) + " leave with the tail gas"));
    }

    private static double total(double[] n) {
        double sum = 0;
        for (double x : n) sum += x;
        return sum;
    }
}
