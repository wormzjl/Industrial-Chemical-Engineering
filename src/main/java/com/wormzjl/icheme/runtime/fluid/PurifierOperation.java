package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.plant.port.PortAccounts;
import com.wormzjl.icheme.science.purifier.GasPurifier;
import com.wormzjl.icheme.science.purifier.PurifierTable;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.LongFunction;
import org.jetbrains.annotations.Nullable;

/**
 * The gas purifier units' cycles (batch 2026-12-23-test-world-hydroprocessing, PG). Every {@link #CYCLE_TICKS} of committed online time,
 * once the islands of its nozzles have booked through the cycle's tick, a cycle takes the whole feed account and credits the two outlets'
 * by {@link GasPurifier}'s shares: arithmetic on the server thread. What it needs of the thermodynamics is a {@link PurifierTable}: the
 * cycle waits for the table of its own feed, asked on a worker, and the table then serves every later cycle whose gas is within
 * {@link #CONTENTS} and {@link #ENERGY} of it, so a unit at rest runs no flash. Component by component, the two outlets are the feed; their
 * energies sum to the feed's; its solids and tags leave with the off gas.
 */
public final class PurifierOperation implements LoggedUnitCut.Cycles {
    public static final int CYCLE_TICKS = PortAccounts.CYCLE_TICKS;
    /** A table serves a feed whose mole shares differ from its own by at most this in sum, and its energy by at most this, J/mol: what 0.05 K is to a gas. */
    static final double CONTENTS = 1e-4, ENERGY = 1.5;
    /** The temperature a first table's search starts from, K: a guess only. */
    private static final double GUESS = 310;
    /** The notices a unit's status names. */
    public static final String NO_SET = "NO SET PRESSURE", TABLE_REFUSED = "TABLE REFUSED";

    /** Where the tables are solved: on a worker, the outcome handed back on the server thread (null: the worker did not finish it). */
    public interface Solves {
        /** Submits {@code job} on {@code model} for unit {@code unit}; false where the service refuses it now. */
        boolean submit(long unit, FluidThermodynamics model, PurifierTable.Job job, Consumer<PurifierTable.Outcome> done);
    }

    /** Solves each table at once on the calling thread: a test world's. */
    public static final Solves INLINE = (unit, model, job, done) -> {
        done.accept(PurifierTable.solve(model, job, () -> {
        }));
        return true;
    };

    /**
     * What a reader sees of a unit's last cycle: its feed, product and off gas, kg/s; the temperature both leave at, K (NaN where none was
     * solved); the hydrogen in the product and in the off gas, mol/s; the hydrogen sulfide's mole share in the feed and in the product; and
     * its notices.
     */
    public record Shown(double feed, double product, double offGas, double temperature, double hydrogen, double hydrogenLost, double sulfideIn, double sulfideOut, List<String> notices) {
        static final Shown IDLE = new Shown(0, 0, 0, Double.NaN, 0, 0, 0, 0, List.of());
    }

    /** A table with the feed it was asked on. */
    private record Priced(PurifierUnit.Saved job, PurifierTable.Table table) {
    }

    /** One unit's run (state). */
    private static final class Run {
        final long unit;
        long nextCycle;
        /** The table in force; the saved job of the one that was, asked again before the first cycle after a load. */
        @Nullable Priced table;
        PurifierUnit.@Nullable Saved restored;
        /** The job the next cycle waits for, whether the service took it, and whether it is the one a load asks again. */
        PurifierUnit.@Nullable Saved asked;
        boolean submitted, retried, reload;
        /** The last cycle whose own feed got an answer: it runs on that, a table or not, and asks no more. The last whose table was refused: it runs on the table before it. */
        long answered = Long.MIN_VALUE, refused = Long.MIN_VALUE;
        /** The feed the solve refused last: one like it is refused with no new solve. */
        PurifierUnit.@Nullable Saved refusal;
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
    private final double[] weights;
    private final TagModel tags;
    private final int hydrogen, sulfide;
    private final Map<Long, Run> runs = new TreeMap<>();
    private Solves solves = INLINE;
    private boolean booked, cycling;
    private long solved;

    PurifierOperation(PurifierCut cut, WorldTopologyLedger topology, IslandCoordinator coordinator, LongFunction<Long> owner, FluidThermodynamics world) {
        this.cut = cut;
        this.topology = topology;
        this.coordinator = coordinator;
        this.owner = owner;
        this.world = world;
        axis = List.copyOf(world.components());
        weights = world.molecularWeights();
        tags = world.tagModel();
        hydrogen = axis.indexOf("Hydrogen");
        sulfide = axis.indexOf("HydrogenSulfide");
    }

    /** Where this world's tables are solved (by default at once, on the calling thread). */
    public void solves(Solves value) {
        solves = Objects.requireNonNull(value);
    }

    /** The tables asked since this world was made (a counter for the tests). */
    long solved() {
        return solved;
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
            r.restored = s.inForce();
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

    /** The next cycle deadline: the earliest cycle still ahead; one already due waits for its ports' bookings or its table. */
    private void schedule() {
        long now = coordinator.now(), next = Long.MAX_VALUE;
        for (var r : runs.values()) next = Math.min(next, r.nextCycle > now ? r.nextCycle : now + CYCLE_TICKS);
        coordinator.schedule(IslandScheduler.Kind.PURIFIER_CYCLE, next, this::due);
    }

    @Override public void booked() {
        booked = true;
    }

    /** The decision point: a table the service refused is asked again; a cycle a booking let through runs. */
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
                while (runs.get(r.unit) == r && r.nextCycle <= now && portsThrough(r) && priced(r)) {
                    long tick = r.nextCycle;
                    cycle(r, tick);
                    r.nextCycle += CYCLE_TICKS;
                    topology.purifier(cut.unit(r.unit).withState(new PurifierUnit.State(r.nextCycle, r.table == null ? r.restored : r.table.job, cut.logs(r.unit))));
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

    // ---------------- the table ----------------

    /** Whether the next cycle can run: it takes nothing, a table serves its feed, or its feed got an answer. Else its table is asked. */
    private boolean priced(Run r) {
        if (r.asked != null) return false;
        if (r.restored != null) {
            var before = r.restored;
            r.restored = null;
            if (before.moles().length == axis.size()) ask(r, before, true);
            if (r.asked != null) return false;
        }
        var feed = feed(r, r.nextCycle);
        if (feed == null || r.answered == r.nextCycle || serves(r, feed)) return true;
        if (r.refusal != null && r.refusal.pressure() == set(r) && like(r.refusal, feed)) {
            r.refused = r.nextCycle;
            return true;
        }
        ask(r, new PurifierUnit.Saved(feed.moles(), feed.energy(), feed.solids(), set(r), r.table == null ? GUESS : r.table.table.temperature()), false);
        return r.asked == null;
    }

    private double set(Run r) {
        var reg = topology.active().get(r.unit);
        return PurifierCut.cut(reg) ? reg.spec().purifier().productSet() : 0;
    }

    /** What the cycle at {@code tick} takes: the whole feed account; null for a trace, or for a unit with no set pressure. */
    private UnitCut.@Nullable Contents feed(Run r, long tick) {
        if (!(set(r) > 0)) return null;
        var feed = cut.asOf(r.unit, PurifierCut.Nozzle.FEED, tick);
        return cut.mass(feed.moles()) > UnitCut.TRACE_KG ? feed : null;
    }

    /** The product's share, by mass, of the feed unit {@code unit} last had priced; 1 before its first. It stands while the unit takes nothing. */
    double productShare(long unit) {
        var r = runs.get(unit);
        var job = r == null ? null : r.table != null ? r.table.job : r.restored != null ? r.restored : r.asked;
        if (job == null || job.moles().length != axis.size()) return 1;
        double product = cut.mass(GasPurifier.product(job.moles(), hydrogen));
        return product > 0 ? Math.min(1, product / cut.mass(job.moles())) : 1;
    }

    private boolean serves(Run r, UnitCut.Contents feed) {
        var t = r.table;
        return t != null && t.job.pressure() == set(r) && like(t.job, feed);
    }

    /** Whether {@code feed} is {@code job}'s within {@link #CONTENTS} and {@link #ENERGY}. */
    private static boolean like(PurifierUnit.Saved job, UnitCut.Contents feed) {
        double[] now = feed.moles(), was = job.moles();
        double total = total(now), before = total(was), apart = 0;
        for (int i = 0; i < now.length; i++) apart += Math.abs(now[i] / total - was[i] / before);
        return apart <= CONTENTS && Math.abs(feed.energy() / total - job.energy() / before) <= ENERGY;
    }

    private void ask(Run r, PurifierUnit.Saved job, boolean reload) {
        r.asked = job;
        r.reload = reload;
        r.retried = false;
        submit(r);
    }

    private void submit(Run r) {
        var job = r.asked;
        double[] n = job.moles();
        var compounds = new ArrayList<String>();
        for (int i = 0; i < n.length; i++) if (n[i] > 0 && !axis.get(i).equals(CubicPhaseEvaluator.WATER)) compounds.add(axis.get(i));
        var model = world.on(compounds);
        var moles = PortAccounts.onIsland(model.components(), axis, n);
        if (moles == null) {
            answered(r, job, new PurifierTable.Refused("a compound off the package's list"));
            return;
        }
        r.submitted = true;
        boolean taken = solves.submit(r.unit, model, new PurifierTable.Job(moles, job.energy(), job.solids(), job.pressure(), job.guess()), outcome -> answered(r, job, outcome));
        if (r.asked == job) r.submitted = taken;
    }

    /** A table's outcome, on the server thread. One the worker did not finish is asked once more; a second is a refusal. */
    private void answered(Run r, PurifierUnit.Saved job, PurifierTable.@Nullable Outcome outcome) {
        if (runs.get(r.unit) != r || r.asked != job) return;
        if (outcome == null && !r.retried) {
            r.retried = true;
            r.submitted = false;
            return;
        }
        r.asked = null;
        solved++;
        if (!r.reload) r.answered = r.nextCycle;
        if (outcome instanceof PurifierTable.Table table) r.table = new Priced(job, table);
        else if (!r.reload) {
            r.refused = r.nextCycle;
            r.refusal = outcome == null ? null : job;
        }
        due();
    }

    // ---------------- the cycle ----------------

    private void cycle(Run r, long tick) {
        if (!PurifierCut.cut(topology.active().get(r.unit))) return;
        var feed = feed(r, tick);
        var notices = new ArrayList<String>();
        if (!(set(r) > 0)) notices.add(NO_SET + ": the purifier takes nothing until its product has a set pressure");
        if (r.refused == tick) notices.add(TABLE_REFUSED + (r.table == null ? ": the purifier takes nothing" : ": the last table kept"));
        if (feed == null || r.table == null) {
            r.shown = notices.isEmpty() ? Shown.IDLE : new Shown(0, 0, 0, Double.NaN, 0, 0, 0, 0, List.copyOf(notices));
            return;
        }
        double[] in = feed.moles(), product = GasPurifier.product(in, hydrogen), offGas = new double[in.length];
        for (int i = 0; i < in.length; i++) offGas[i] = in[i] - product[i];
        double made = total(product), rest = total(offGas), energy = r.table.table.productEnergy(made, rest, feed.energy()), seconds = coordinator.time().seconds(CYCLE_TICKS);
        TagSet none = feed.tags() == null ? null : tags.adopt(new double[tags.tagCount()][in.length]);
        cut.moved(r.unit, PurifierCut.Nozzle.FEED, tick, false, in, feed.energy(), feed.solids(), feed.tags());
        cut.moved(r.unit, PurifierCut.Nozzle.PRODUCT, tick, true, product, energy, SolidInventory.EMPTY, none);
        cut.moved(r.unit, PurifierCut.Nozzle.REGENERATION_OUTLET, tick, true, offGas, feed.energy() - energy, feed.solids(), feed.tags());
        r.shown = new Shown(cut.mass(in) / seconds, cut.mass(product) / seconds, cut.mass(offGas) / seconds, r.table.table.temperature(made, rest, feed.energy()),
                hydrogen < 0 ? 0 : product[hydrogen] / seconds, hydrogen < 0 ? 0 : offGas[hydrogen] / seconds, sulfide < 0 ? 0 : in[sulfide] / total(in),
                sulfide < 0 ? 0 : product[sulfide] / made, List.copyOf(notices));
    }

    private static double total(double[] n) {
        double sum = 0;
        for (double x : n) sum += x;
        return sum;
    }
}
