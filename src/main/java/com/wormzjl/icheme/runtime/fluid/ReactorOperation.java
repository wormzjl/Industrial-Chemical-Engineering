package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.catalyst.CatalystState;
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
import com.wormzjl.icheme.science.reactor.ReactorDesign;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.LongFunction;

/**
 * The trickle-bed reactor units' cycles (batch 2026-12-11-catalyst-trickle-bed, W2.5 to W2.7; CATALYST_REACTOR_PLAN.md 5.3, 5.4
 * and 6). A reactor holds no fluid: every {@link #CYCLE_TICKS} of committed online time, once the islands of its four nozzles
 * have booked through the cycle's tick and the table the cycle applies is in, a cycle runs on the server thread, arithmetic
 * only ({@link BedCycle#step}):
 * <ol>
 * <li>it takes the feed and hydrogen accounts whole and the quench account's available share, each times the effluent account's
 * room;</li>
 * <li>with a table in force, a design sent and catalyst in a zone, the bed converts what it took (each distributor's quench at
 * its flow set, within its valve's capacity and what the account holds); else it passes its intake unconverted, the quench
 * at its sets, and says why;</li>
 * <li>it debits the three inlet accounts, credits the effluent account with the moles, tags and energy, and books what the bed
 * made, the heat and the tags consumed ({@link WorldTopologyLedger#converted});</li>
 * <li>it hands the zones' deposits to the wear ({@link #wear}, W3), keeps the readings for the page, and asks a new table when a
 * band moves ({@link BedBands}); a table applies {@link #APPLY_TICKS} after it was asked, whatever the worker's timing.</li>
 * </ol>
 * A compound the table in force does not carry (it first came after the job) passes the bed as it came. Mass, components,
 * tags and energy move between the accounts or are booked as made: exact by construction. The reactor only simulates:
 * nothing here searches for a temperature, a flow or a size.
 */
public final class ReactorOperation {
    /** A cycle each 5 s of online time, the column's. */
    public static final int CYCLE_TICKS = PortAccounts.CYCLE_TICKS;
    /** A table applies at the second cycle after it was asked, as a desalter's does. */
    public static final int APPLY_TICKS = 2 * CYCLE_TICKS;
    /** The least spacing of two tables a band asks that is not urgent, ticks (plan 5.4). */
    public static final int SPACING_TICKS = 600;
    /** The notices a unit's status names. */
    public static final String NO_SET = "NO SET PRESSURE", NO_DESIGN = "NO DESIGN RECEIVED", NO_CATALYST = "NO CATALYST", WAITING = "WAITING FOR TABLE",
            TABLE_REFUSED = "TABLE REFUSED", EFFLUENT_FULL = "EFFLUENT FULL", CYCLE_FAILED = "CYCLE FAILED";
    /** The compounds a bed makes or consumes whatever it is fed, where the world's list has them. */
    static final List<String> PRODUCTS = List.of("Hydrogen", "HydrogenSulfide", "Ammonia", "N-butane", "N-pentane");

    /** Where the tables are solved: on a worker, the outcome handed back on the server thread (null: the worker did not finish it). */
    public interface Solves {
        /** Submits {@code inputs} on {@code model} for unit {@code unit}; false where the service refuses it now. */
        boolean submit(long unit, FluidThermodynamics model, BedSolve.Inputs inputs, Consumer<BedSolve.Outcome> done);
    }

    /** Solves each table at once on the calling thread: a test world's, or a world with no worker service. */
    public static final Solves INLINE = (unit, model, inputs, done) -> {
        done.accept(BedSolve.solve(inputs, new EngineBedThermo(model), () -> { }));
        return true;
    };

    private final ReactorCut cut;
    private final WorldTopologyLedger topology;
    private final IslandCoordinator coordinator;
    private final LongFunction<Long> owner;
    private final FluidThermodynamics world;
    private final List<String> axis;
    private final double[] weights;
    private final TagModel tags;
    private final List<Reaction> records;
    private Solves solves = INLINE;
    private Integrity integrity;
    /** The port pressure steps a table asked, by unit: {inlet, quench}, Pa, to be submitted ({@link ReactorCut#grow}). */
    private final Map<Long, double[]> steps = new LinkedHashMap<>();
    private long stepEdits;
    /** The moles an effluent's clamp at 0 dropped (a cycle's rounding): 0 in a sound run. */
    private double negative;
    /** The cycles a table could not be applied on ({@link #CYCLE_FAILED}). */
    private long failed;
    /** What every unit's cycles booked as converted ({@link WorldTopologyLedger#converted}): moles on the world list, J, tag kg by id; the tests' closure. */
    private final double[] madeTotal;
    private double heatTotal;
    private final Map<String, Double> consumedTotal = new TreeMap<>();

    /** A table asked at {@code tick}, applying at {@code applyAt}: its job, and its inputs until the worker answered. */
    static final class Pending {
        final ReactorUnit.Job job;
        final FluidThermodynamics model;
        BedSolve.Inputs inputs;
        BedSolve.Outcome outcome;
        boolean submitted, retried, answered;

        Pending(ReactorUnit.Job job, FluidThermodynamics model, BedSolve.Inputs inputs) {
            this.job = job;
            this.model = model;
            this.inputs = inputs;
        }
    }

    /** The table in force: its job, the table, and each of its components' index on the world list. */
    record InForce(ReactorUnit.Job job, BedTable table, int[] world) {
    }

    /** What the page and the channels read of a unit's last cycle (W2.12): its readings, conditions and notices; the intake's mass flow. */
    public record Shown(long tick, BedCycle.Readings readings, Set<BedCycle.Condition> conditions, Set<BedTable.Notice> table, List<String> notices,
                        double feedKilogramsPerSecond, double hydrogenKilogramsPerSecond, boolean converting) {
    }

    /** One unit's run (state). */
    static final class Run {
        final long unit;
        long nextCycle, lastAsked = Long.MIN_VALUE / 2;
        InForce table;
        final ArrayDeque<Pending> pending = new ArrayDeque<>();
        List<String> notices = List.of();
        Shown shown;

        Run(long unit, long nextCycle) {
            this.unit = unit;
            this.nextCycle = nextCycle;
        }
    }

    private final Map<Long, Run> runs = new TreeMap<>();
    private boolean booked, cycling;

    ReactorOperation(ReactorCut cut, WorldTopologyLedger topology, IslandCoordinator coordinator, LongFunction<Long> owner, FluidThermodynamics world) {
        this.cut = cut;
        this.topology = topology;
        this.coordinator = coordinator;
        this.owner = owner;
        this.world = world;
        axis = List.copyOf(world.components());
        weights = world.molecularWeights();
        tags = world.tagModel();
        madeTotal = new double[axis.size()];
        records = world.catalog().reactions().stream().filter(r -> r.law() instanceof Reaction.Catalytic).toList();
    }

    /** Where this world's tables are solved (by default at once, on the calling thread). */
    public void solves(Solves value) {
        solves = Objects.requireNonNull(value);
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

    /** The registration edits that moved a reactor's port pressure step: a count for the tests. */
    public long stepEdits() {
        return stepEdits;
    }

    // ---------------- runs ----------------

    /** Unit {@code reactor}'s run, made where it has none: from its saved state where it holds one this world can use. */
    Run unit(long reactor) {
        var r = runs.get(reactor);
        if (r != null) return r;
        r = restore(reactor);
        runs.put(reactor, r);
        schedule();
        return r;
    }

    boolean cycledThrough(long reactor, long tick) {
        return unit(reactor).nextCycle > tick;
    }

    long nextCycle(long reactor) {
        var r = runs.get(reactor);
        return r == null ? Long.MAX_VALUE : r.nextCycle;
    }

    /** Unit {@code reactor}'s next cycle for a replay's bound, read without restoring its run (as {@link DesalterOperation#cycleDue}). */
    long cycleDue(long reactor) {
        var r = runs.get(reactor);
        if (r != null) return r.nextCycle;
        var u = topology.reactor(reactor);
        var s = u == null ? null : u.state();
        return s == null ? Long.MAX_VALUE : s.nextCycle();
    }

    void forget(long reactor) {
        runs.remove(reactor);
        steps.remove(reactor);
    }

    private long firstCycle(long unit) {
        return cycleAfter(unit, coordinator.now());
    }

    /** Unit {@code unit}'s first cycle tick after {@code tick}: one grid every {@link #CYCLE_TICKS}, its offset staggered by identity. */
    static long cycleAfter(long unit, long tick) {
        long offset = Math.floorMod(unit * 37, CYCLE_TICKS);
        long base = Math.floorDiv(tick, CYCLE_TICKS) * CYCLE_TICKS + offset;
        return base > tick ? base : base + CYCLE_TICKS;
    }

    /** The run of a unit from its saved state: its next cycle, its logs, and each table it had asked, asked again to apply at its tick. */
    private Run restore(long reactor) {
        var u = topology.reactor(reactor);
        var s = u == null ? null : u.state();
        if (s == null) return new Run(reactor, firstCycle(reactor));
        var r = new Run(reactor, s.nextCycle());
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
        }
        return r;
    }

    /** A job's pending table on this world, or null where its compounds are no longer this world's. */
    private Pending pending(ReactorUnit.Job job, WorldTopologyLedger.Registration reg) {
        try {
            var model = model(job.compounds());
            if (!model.components().equals(job.compounds())) return null;
            return new Pending(job, model, inputs(job, model, reg.spec().reactor()));
        } catch (IllegalArgumentException refused) {
            return null;
        }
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
        for (var r : runs.values()) next = Math.min(next, r.nextCycle > now ? r.nextCycle : now + CYCLE_TICKS);
        coordinator.schedule(IslandScheduler.Kind.REACTOR_CYCLE, next, this::due);
    }

    void booked() {
        booked = true;
    }

    void decide() {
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
            for (var r : List.copyOf(runs.values())) {
                if (runs.get(r.unit) != r) continue;
                while (r.nextCycle <= now && portsThrough(r, r.nextCycle) && applied(r, r.nextCycle)) {
                    cycle(r, r.nextCycle);
                    r.nextCycle += CYCLE_TICKS;
                    save(r);
                    cut.flushWakes();
                    cut.growOutlets(r.unit);
                    cut.reweigh(r.unit);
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

    /** Whether the cycle at {@code tick} may run: each outcome applying at or before it is in and installed, in order (a refused one keeps the table in force). */
    private boolean applied(Run r, long tick) {
        while (!r.pending.isEmpty() && r.pending.peekFirst().job.applyAt() <= tick) {
            var p = r.pending.peekFirst();
            if (!p.submitted) submit(r, p);
            if (!p.answered) return false;
            r.pending.removeFirst();
            switch (p.outcome) {
                case BedSolve.Solved solved -> {
                    r.table = new InForce(p.job, solved.table(), worldIndex(solved.table().axis().components()));
                    r.notices = without(r.notices, TABLE_REFUSED);
                    stepped(r.unit, solved.table());
                }
                case BedSolve.Refused refused -> r.notices = with(r.notices, TABLE_REFUSED, TABLE_REFUSED + ": " + refused.reason() + "; the last table kept");
            }
        }
        return true;
    }

    private int[] worldIndex(List<String> components) {
        var out = new int[components.size()];
        for (int k = 0; k < out.length; k++) out[k] = axis.indexOf(components.get(k));
        return out;
    }

    private void submit(Run r, Pending p) {
        p.submitted = solves.submit(r.unit, p.model, p.inputs, outcome -> done(r, p, outcome));
    }

    private void resend() {
        for (var r : List.copyOf(runs.values())) for (var p : List.copyOf(r.pending)) if (!p.submitted) submit(r, p);
    }

    /** A table's outcome, on the server thread: one the worker did not finish is asked once more; a second is a refusal. */
    private void done(Run r, Pending p, BedSolve.Outcome outcome) {
        if (runs.get(r.unit) != r || p.answered) return;
        if (outcome == null && !p.retried) {
            p.retried = true;
            p.submitted = false;
            return;
        }
        p.outcome = outcome == null ? new BedSolve.Refused("worker did not finish") : outcome;
        p.answered = true;
        p.inputs = null;
        if (!cycling && r.nextCycle <= coordinator.now() && r.nextCycle >= p.job.applyAt()) due();
    }

    private static List<String> with(List<String> notices, String word, String notice) {
        var out = new ArrayList<>(without(notices, word));
        out.add(notice);
        return List.copyOf(out);
    }

    private static List<String> without(List<String> notices, String word) {
        return notices.stream().filter(n -> !n.startsWith(word)).toList();
    }

    // ---------------- the port pressure steps (plan T10) ----------------

    /** The steps table {@code t} asks of unit {@code reactor}'s inlet ports, queued where they move ({@link ReactorCut#step}). */
    private void stepped(long reactor, BedTable t) {
        var reg = topology.active().get(reactor);
        if (!ReactorCut.cut(reg)) return;
        var x = reg.spec().reactor();
        int zones = t.zones().size();
        double whole = 0;
        for (var z : t.zones()) whole += z.pressureDrop();
        int first = -1;
        for (int k = 0; k < x.zones() - 1; k++)
            if (x.injects(k)) {
                first = k;
                break;
            }
        double below = 0;
        if (first >= 0) for (int z = first + 1; z < zones; z++) below += t.zones().get(z).pressureDrop();
        double inlet = ReactorCut.step(whole, x.inletStep()), quench = first < 0 ? 0 : ReactorCut.step(below, x.quenchStep());
        if (inlet != x.inletStep() || quench != x.quenchStep()) steps.put(reactor, new double[]{inlet, quench});
    }

    /** Submits, through {@code submit}, each queued step as a registration revision (as a boiler's set change is). */
    void submitSteps(Consumer<List<WorldTopologyLedger.Edit>> submit) {
        if (steps.isEmpty()) return;
        var waiting = new LinkedHashMap<>(steps);
        steps.clear();
        for (var e : waiting.entrySet()) {
            var r = topology.latest().get(e.getKey());
            if (r == null || !ReactorCut.cut(r) || topology.pending(e.getKey())) {
                if (r != null && ReactorCut.cut(r)) steps.put(e.getKey(), e.getValue());
                continue;
            }
            var x = r.spec().reactor();
            var moved = x.withSteps(e.getValue()[0], e.getValue()[1]);
            if (moved.equals(x)) continue;
            stepEdits++;
            submit.accept(List.of(new WorldTopologyLedger.Edit(e.getKey(), new WorldTopologyLedger.Registration(r.device(), r.spec().withReactor(moved), Math.addExact(r.revision(), 1)))));
        }
    }

    // ---------------- the cycle ----------------

    /** What an account gave a cycle: moles on the world list, energy, inert solids and tags (null untagged). */
    private record Take(double[] moles, double energy, SolidInventory solids, TagSet tags) {
        static Take of(ReactorCut.Held h, double share, TagModel model) {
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
            return model.set(kg);
        }
    }

    /** One cycle at online tick {@code tick}. */
    private void cycle(Run r, long tick) {
        var reg = topology.active().get(r.unit);
        if (!ReactorCut.cut(reg)) return;
        var x = reg.spec().reactor();
        double C = time().seconds(CYCLE_TICKS);
        var notices = new ArrayList<String>();
        for (var n : r.notices) if (n.startsWith(TABLE_REFUSED)) notices.add(n);
        if (!(x.outletSet() > 0)) {
            notices.add(NO_SET + ": the reactor takes nothing until it has an outlet pressure set");
            r.notices = List.copyOf(notices);
            r.shown = new Shown(tick, null, Set.of(), Set.of(), r.notices, 0, 0, false);
            return;
        }
        Long effluent = owner.apply(ReactorCut.identity(r.unit, ReactorCut.Nozzle.EFFLUENT, true));
        double share = Math.max(0, Math.min(1, cut.room(r.unit, ReactorCut.Nozzle.EFFLUENT, tick, effluent == null ? 0 : sliceSeconds(effluent))));
        if (share < 1) notices.add(EFFLUENT_FULL + ": the effluent line takes less than the bed gives; its account fills");
        var feed = Take.of(cut.held(r.unit, ReactorCut.Nozzle.FEED, tick), share, tags);
        var hydrogen = Take.of(cut.held(r.unit, ReactorCut.Nozzle.HYDROGEN, tick), share, tags);
        var quenchHeld = Take.of(cut.held(r.unit, ReactorCut.Nozzle.QUENCH, tick), share, tags);
        var unit = cut.unit(r.unit);
        boolean catalyst = unit.zones().stream().anyMatch(ReactorUnit.Zone::holds);
        boolean converts = r.table != null && x.designed() && catalyst;
        if (!x.designed()) notices.add(NO_DESIGN + ": no design came with the reactor; it passes its intake unconverted");
        else if (!catalyst) notices.add(NO_CATALYST + ": no zone holds catalyst; the reactor passes its intake unconverted");
        else if (r.table == null) notices.add(WAITING + ": the first table is being solved; the intake passes unconverted");

        Take quench;
        double[] valves;
        BedCycle.CycleResult result = null;
        double[] made = null;
        double heat = 0;
        Map<String, Double> consumed = Map.of();
        double[] outMoles;
        double outEnergy;
        double[][] outTags = null;
        if (!converts) {
            // The intake passes as it came; each injecting distributor's quench at its set, within its valve and the account.
            double want = ReactorCut.quenchPlan(reg) * C, held = PortAccounts.mass(weights, quenchHeld.moles());
            double f = held > 0 ? Math.min(1, want / held) : 0;
            quench = quenchHeld.times(f, tags);
            valves = quenchTakes(x, PortAccounts.mass(weights, quench.moles()) / C);
            outMoles = new double[axis.size()];
            for (int i = 0; i < outMoles.length; i++) outMoles[i] = feed.moles()[i] + hydrogen.moles()[i] + quench.moles()[i];
            outEnergy = feed.energy() + hydrogen.energy() + quench.energy();
            if (tagged()) outTags = sum(feed.tags(), hydrogen.tags(), quench.tags());
        } else {
            var t = r.table;
            var table = t.table();
            int n = table.axis().components().size(), tagCount = table.axis().tags().size();
            var onFeed = onAxis(feed, t.world, tagCount);
            var onHydrogen = onAxis(hydrogen, t.world, tagCount);
            var onQuench = onAxis(quenchHeld, t.world, tagCount);
            try {
                result = BedCycle.step(table, new BedCycle.Taken(onFeed, onHydrogen, onQuench, C), Double.POSITIVE_INFINITY, design(x, unit, null));
            } catch (RuntimeException e) {
                // A table the cycle cannot apply stops the unit, not the tick: nothing is taken or booked this cycle, the inlets
                // fill and their lines stop, and the status says why. A table is checked where it is born (the solve refuses
                // what its records need and the axis lacks), so this is a backstop; the unit stays stopped on that table.
                failed++;
                notices.add(CYCLE_FAILED + ": " + e + "; the reactor takes nothing");
                r.notices = List.copyOf(notices);
                r.shown = new Shown(tick, null, EnumSet.noneOf(BedCycle.Condition.class), Set.of(), r.notices, 0, 0, false);
                return;
            }
            // The quench taken: the bed's share of what was available, on the axis and off it alike.
            double availableMass = onQuench.mass(table.axis().molarMass());
            double f = availableMass > 0 ? result.quench().mass(table.axis().molarMass()) / availableMass : 0;
            var offQuench = offAxis(quenchHeld, onQuench, t.world);
            quench = new Take(plus(onWorld(result.quench().moles(), t.world), scaled(offQuench.moles(), f)), result.quench().enthalpy() + offQuench.energy() * f,
                    quenchHeld.solids().scale(f), tagged() ? tags.set(addTags(onWorldTags(result.quench().tags(), t.world), scaledTags(offQuench.tags(), f))) : null);
            valves = result.readings().quenchKilogramsPerSecond();
            var offFeed = offAxis(feed, onFeed, t.world);
            var offHydrogen = offAxis(hydrogen, onHydrogen, t.world);
            outMoles = plus(plus(onWorld(result.effluent().moles(), t.world), offFeed.moles()), plus(offHydrogen.moles(), scaled(offQuench.moles(), f)));
            outEnergy = result.effluent().enthalpy() + offFeed.energy() + offHydrogen.energy() + offQuench.energy() * f;
            if (tagged()) outTags = addTags(addTags(onWorldTags(result.effluent().tags(), t.world), offFeed.tags()), addTags(scaledTags(offQuench.tags(), f), offHydrogen.tags()));
            made = onWorld(result.made(), t.world);
            heat = result.heat();
            var spent = new TreeMap<String, Double>();
            for (int g = 0; g < tagCount; g++) {
                double sum = 0;
                for (int k = 0; k < n; k++) sum += result.tagsMade()[g][k];
                if (sum != 0) spent.merge(table.axis().tags().get(g), -sum, Double::sum);
            }
            consumed = spent;
            wear(r.unit, result.deposits(), C);
            if (result.conditions().contains(BedCycle.Condition.HYDROGEN_SHORT)) notices.add("HYDROGEN SHORT: the conversions are scaled to the hydrogen held");
            if (result.conditions().contains(BedCycle.Condition.QUENCH_SHORT)) notices.add("QUENCH SHORT: a quench valve passes less than its set");
            if (result.conditions().contains(BedCycle.Condition.SHIFT_BOUNDED))
                notices.add("INLET SHIFT BOUNDED: a zone's inlet is more than " + (int) BedCycle.SHIFT_BOUND + " K off its table; its rates take the bound until a new table");
        }

        // The inlet accounts debited by what the cycle took; the effluent credited with what left the bed.
        var solids = feed.solids().plus(hydrogen.solids()).plus(quench.solids());
        for (var take : List.of(Map.entry(ReactorCut.Nozzle.FEED, feed), Map.entry(ReactorCut.Nozzle.HYDROGEN, hydrogen), Map.entry(ReactorCut.Nozzle.QUENCH, quench))) {
            var v = take.getValue();
            if (!(PortAccounts.mass(weights, v.moles()) > 0) && v.solids().empty()) continue;
            cut.moved(r.unit, take.getKey(), tick, false, v.moles(), v.energy(), v.solids(), v.tags());
        }
        for (int i = 0; i < outMoles.length; i++)
            if (outMoles[i] < 0) {
                negative += -outMoles[i];
                outMoles[i] = 0;
            }
        if (PortAccounts.mass(weights, outMoles) > 0 || !solids.empty())
            cut.moved(r.unit, ReactorCut.Nozzle.EFFLUENT, tick, true, outMoles, outEnergy, solids, outTags == null ? null : tags.set(outTags));
        if (made != null) {
            topology.converted(made, heat, consumed);
            for (int i = 0; i < made.length; i++) madeTotal[i] += made[i];
            heatTotal += heat;
            consumed.forEach((tag, kg) -> consumedTotal.merge(tag, kg, Double::sum));
        }

        double feedFlow = PortAccounts.mass(weights, feed.moles()) / C, hydrogenFlow = PortAccounts.mass(weights, hydrogen.moles()) / C;
        r.notices = List.copyOf(notices);
        var conditions = EnumSet.noneOf(BedCycle.Condition.class);
        if (result != null) conditions.addAll(result.conditions());
        if (share < 1) conditions.add(BedCycle.Condition.EFFLUENT_FULL);
        r.shown = new Shown(tick, result == null ? null : result.readings(), BedTable.enums(conditions, BedCycle.Condition.class),
                result == null ? Set.of() : BedTable.enums(result.notices(), BedTable.Notice.class), r.notices, feedFlow, hydrogenFlow, converts);

        // The next table, when a band moved (plan 5.4), on what the cycle took.
        if (x.designed() && catalyst && feedFlow + hydrogenFlow > 0) request(r, tick, x, unit, feed, hydrogen, quench, valves, C, result);
    }

    /** The quench each injecting distributor took, kg/s: {@code total} shared by each one's set within its valve. */
    private static double[] quenchTakes(FluidDeviceSpec.Reactor x, double total) {
        var out = new double[x.zones() - 1];
        double sum = 0;
        var sets = x.quenchSets();
        var valves = x.valveCapacities();
        for (int k = 0; k < out.length; k++) if (x.injects(k)) sum += Math.min(sets[k], valves[k]);
        for (int k = 0; k < out.length; k++) if (x.injects(k) && sum > 0) out[k] = total * Math.min(sets[k], valves[k]) / sum;
        return out;
    }

    /**
     * W3's seam: the metals each zone laid this cycle ({@code deposits[zone][class]}, kg) over {@code seconds} of process time.
     * The wear's pace, the coke and the sulfiding are W3's; nothing to do yet.
     */
    void wear(long reactor, double[][] deposits, double seconds) {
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
            var kg = take.tags().kg();
            for (int g = 0; g < tagCount && g < kg.length; g++) for (int k = 0; k < n; k++) if (world[k] >= 0) tg[g][k] = kg[g][world[k]];
        }
        return new BedStream(moles, tg, all > 0 ? take.energy() * on / all : 0);
    }

    /** What of {@code take} is off the table's axis: the moles and tags of the world components it does not carry, and the rest of the energy. */
    private Take offAxis(Take take, BedStream on, int[] world) {
        var moles = take.moles().clone();
        for (int w : world) if (w >= 0) moles[w] = 0;
        TagSet tg = null;
        if (take.tags() != null) {
            var kg = take.tags().kg();
            for (var row : kg) for (int w : world) if (w >= 0) row[w] = 0;
            tg = tags.set(kg);
        }
        return new Take(moles, take.energy() - on.enthalpy(), SolidInventory.EMPTY, tg);
    }

    private double[] onWorld(double[] onAxis, int[] world) {
        var out = new double[axis.size()];
        for (int k = 0; k < world.length; k++) if (world[k] >= 0) out[world[k]] += onAxis[k];
        return out;
    }

    private double[][] onWorldTags(double[][] onAxis, int[] world) {
        var out = new double[tags.tagCount()][axis.size()];
        for (int g = 0; g < out.length && g < onAxis.length; g++) for (int k = 0; k < world.length; k++) if (world[k] >= 0) out[g][world[k]] += onAxis[g][k];
        return out;
    }

    private static double[] plus(double[] a, double[] b) {
        var out = a.clone();
        for (int i = 0; i < out.length; i++) out[i] += b[i];
        return out;
    }

    private static double[] scaled(double[] a, double f) {
        var out = a.clone();
        for (int i = 0; i < out.length; i++) out[i] *= f;
        return out;
    }

    private double[][] scaledTags(TagSet set, double f) {
        var out = set == null ? new double[tags.tagCount()][axis.size()] : set.kg();
        for (var row : out) for (int c = 0; c < row.length; c++) row[c] *= f;
        return out;
    }

    private double[][] addTags(double[][] a, TagSet b) {
        return b == null ? a : addTags(a, b.kg());
    }

    private static double[][] addTags(double[][] a, double[][] b) {
        for (int g = 0; g < a.length; g++) for (int c = 0; c < a[g].length; c++) a[g][c] += b[g][c];
        return a;
    }

    private double[][] sum(TagSet a, TagSet b, TagSet c) {
        var out = new double[tags.tagCount()][axis.size()];
        for (var s : new TagSet[]{a, b, c}) if (s != null) addTags(out, s.kg());
        return out;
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
        var valves = x.valveCapacities();
        for (int k = 0; k < x.zones() - 1; k++) distributors.add(new ReactorDesign.Distributor(x.injects(k) && valves[k] > 0, x.injects(k) ? valves[k] : 0));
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
        var catalog = world.catalog();
        var out = new ArrayList<String>();
        for (int i = 0; i < axis.size(); i++) {
            String id = axis.get(i);
            boolean held = false;
            for (var t : takes) held |= t.moles()[i] > 0;
            boolean cut = !id.equals(CubicPhaseEvaluator.WATER) && "petroleum_fraction".equals(catalog.name(id).kind());
            if (held || PRODUCTS.contains(id) || cut) out.add(id);
        }
        return model(out).components();
    }

    /** Asks the next table where none is in force, or where a band moved (plan 5.4): urgent reasons at once, the others 600 ticks apart, one pending. */
    private void request(Run r, long tick, FluidDeviceSpec.Reactor x, ReactorUnit unit, Take feed, Take hydrogen, Take quench, double[] valves, double C,
                         BedCycle.CycleResult result) {
        String reason;
        boolean urgent;
        if (r.table == null) {
            // A refused first table is asked again only after the spacing (its inputs moved or not).
            if (!r.pending.isEmpty() || r.notices.stream().anyMatch(n -> n.startsWith(TABLE_REFUSED)) && tick - r.lastAsked < SPACING_TICKS) return;
            reason = "the first table";
            urgent = true;
        } else {
            var t = r.table;
            var ref = t.table().reference();
            var job = t.job;
            boolean setChanged = job.outletSet() != x.outletSet() || !Arrays.equals(job.quenchSets(), x.quenchSets());
            boolean loaded = loaded(job.zones(), unit.zones());
            var bedAxis = t.table().axis();
            var mass = bedAxis.molarMass();
            var onFeed = onAxis(feed, t.world, bedAxis.tags().size());
            var onHydrogen = onAxis(hydrogen, t.world, bedAxis.tags().size());
            double feedMass = onFeed.mass(mass);
            var shares = new double[mass.length];
            for (int k = 0; k < shares.length; k++) shares[k] = feedMass > 0 ? onFeed.moles()[k] * mass[k] / feedMass : 0;
            var present = new TreeSet<String>();
            for (int i = 0; i < axis.size(); i++) if (feed.moles()[i] + hydrogen.moles()[i] + quench.moles()[i] > 0) present.add(axis.get(i));
            // The inlet's temperature as the cycle read it (its top zone's shift, at one composition: review K3R-05).
            var shifts = result == null ? null : result.readings().zoneShift();
            double kelvin = ref.inletKelvin() + (shifts == null || shifts.length == 0 ? 0 : shifts[0]);
            // The hydrogen's partial pressure moves with the outlet set and the hydrogen fed per kg of oil (the cycle runs no flash).
            double perKgNow = feedMass > 0 && bedAxis.hydrogen() >= 0 ? onHydrogen.moles()[bedAxis.hydrogen()] / feedMass : 0;
            double perKgRef = ref.feedKilogramsPerSecond() > 0 ? ref.hydrogenMolesPerSecond() / ref.feedKilogramsPerSecond() : 0;
            double pascal = perKgRef > 0 ? ref.hydrogenPascal() * (x.outletSet() / job.outletSet()) * (perKgNow / perKgRef) : ref.hydrogenPascal();
            var quenchFlows = new ArrayList<Double>();
            for (double v : valves) quenchFlows.add(v);
            var now = new BedBands.Now(present, shares, pascal, kelvin, feedMass / C, quenchFlows, ref.zoneActivity(), setChanged, loaded);
            var moved = BedBands.check(ref, now);
            boolean bounded = result != null && result.conditions().contains(BedCycle.Condition.SHIFT_BOUNDED);
            if (moved.isEmpty() && !bounded) return;
            reason = moved.orElse("a zone's inlet left the table's by more than " + (int) BedCycle.SHIFT_BOUND + " K");
            urgent = setChanged || loaded || bounded || reason.startsWith("a new component");
            if (urgent ? r.pending.size() >= 2 : !r.pending.isEmpty() || tick - r.lastAsked < SPACING_TICKS) return;
        }
        var compounds = compounds(feed, hydrogen, quench);
        FluidThermodynamics model;
        try {
            model = model(compounds);
        } catch (IllegalArgumentException refused) {
            r.notices = with(r.notices, TABLE_REFUSED, TABLE_REFUSED + ": " + refused.getMessage() + "; the last table kept");
            return;
        }
        var quenchFlows = new ArrayList<ReactorUnit.Flow>();
        double valveTotal = 0;
        for (double v : valves) valveTotal += v;
        for (int k = 0; k < x.zones() - 1; k++) {
            double f = valveTotal > 0 ? valves[k] / valveTotal : 0;
            quenchFlows.add(flow(quench.times(f, tags), compounds, C));
        }
        try {
            var job = new ReactorUnit.Job(tick, tick + APPLY_TICKS, compounds, flow(feed, compounds, C), flow(hydrogen, compounds, C), quenchFlows, unit.zones(), x.outletSet(), x.quenchSets(), C / 3600);
            var p = new Pending(job, model, inputs(job, model, x));
            r.pending.addLast(p);
            r.lastAsked = tick;
            submit(r, p);
        } catch (IllegalArgumentException refused) {
            r.lastAsked = tick;
            r.notices = with(r.notices, TABLE_REFUSED, TABLE_REFUSED + ": " + refused.getMessage() + "; the last table kept");
        }
    }

    /** Whether a zone's catalyst was loaded or taken out since {@code was}: its mass or its design moved (its state is the activity band's). */
    private static boolean loaded(List<ReactorUnit.Zone> was, List<ReactorUnit.Zone> now) {
        if (was.size() != now.size()) return true;
        for (int z = 0; z < was.size(); z++)
            if (was.get(z).catalystKilograms() != now.get(z).catalystKilograms() || was.get(z).design() != now.get(z).design()) return true;
        return false;
    }

    private double sliceSeconds(long island) {
        var i = coordinator.islands.get(island);
        return i == null ? 0 : time().seconds(i.clock.snapshot().cadenceTicks());
    }

    // ---------------- reads ----------------

    /** The moles the effluent's clamp at 0 dropped: 0 in a sound run. */
    /** The cycles a table could not be applied on. */
    long failed() {
        return failed;
    }

    double negative() {
        return negative;
    }

    /** The moles every cycle booked as made, on the world list (the tests' closure). */
    double[] made() {
        return madeTotal.clone();
    }

    /** The heat every cycle booked, J. */
    double heat() {
        return heatTotal;
    }

    /** The tag kilograms every cycle booked as consumed, by id. */
    Map<String, Double> consumed() {
        return Map.copyOf(consumedTotal);
    }

    /** Unit {@code unit}'s last cycle as the page reads it, or null for a unit with no run. */
    public Shown shown(long unit) {
        var r = runs.get(unit);
        return r == null ? null : r.shown;
    }

    /** The table in force of unit {@code unit}, or null (the tests' read). */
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
