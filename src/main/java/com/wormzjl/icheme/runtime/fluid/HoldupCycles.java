package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.plant.port.PortAccounts;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Consumer;
import org.jetbrains.annotations.Nullable;

/**
 * The cycles of a unit whose contents are one mixed holdup that a worker's table states (batch 2026-12-25-amine-absorption, out of
 * {@link DesalterOperation}; the storage tank's {@link StorageOperation} is the other): every {@link #CYCLE_TICKS} of committed online time, once the
 * islands of the unit's nozzles have booked through the cycle's tick and the table the cycle applies is in, a cycle runs on the server thread,
 * arithmetic only. A table asked at a cycle applies {@link #APPLY_TICKS} later whatever the worker's timing. This class holds the schedule, the asking,
 * the retries and the waiting; what a cycle does and what a table says are the unit's.
 *
 * @param <J> what a table is solved from
 * @param <O> a table's outcome
 * @param <R> a unit's run
 */
abstract class HoldupCycles<J, O, R extends HoldupCycles.Run<J, O>> implements LoggedUnitCut.Cycles {
    /** A cycle each 5 s of online time, the column's (option O-h (h1)). */
    public static final int CYCLE_TICKS = PortAccounts.CYCLE_TICKS;
    /** A table applies at the second cycle after it was asked, as a column's solve does. */
    public static final int APPLY_TICKS = 2 * CYCLE_TICKS;

    /** Where the tables are solved: on a worker, the outcome handed back on the server thread (null: the worker did not finish it). */
    public interface Solves<J, O> {
        /** Submits {@code job} on {@code model} (the contents' own list) for unit {@code unit}; false where the service refuses it now. */
        boolean submit(long unit, FluidThermodynamics model, J job, Consumer<O> done);
    }

    /** A table asked at {@code tick}, applying at {@code applyAt}, on {@code model}, the contents' own list then. */
    static final class Pending<J, O> {
        final long tick, applyAt;
        final FluidThermodynamics model;
        final J job;
        O outcome;
        boolean submitted, retried, answered;

        Pending(long tick, long applyAt, FluidThermodynamics model, J job) {
            this.tick = tick;
            this.applyAt = applyAt;
            this.model = model;
            this.job = job;
        }
    }

    /** One unit's run (state). */
    abstract static class Run<J, O> {
        final long unit;
        long nextCycle;
        final ArrayDeque<Pending<J, O>> pending = new ArrayDeque<>();
        List<String> notices = List.of();

        Run(long unit, long nextCycle) {
            this.unit = unit;
            this.nextCycle = nextCycle;
        }
    }

    private final LoggedUnitCut<?, ?, ?> cut;
    final IslandCoordinator coordinator;
    private final IslandScheduler.Kind kind;
    private Solves<J, O> solves;
    final Map<Long, R> runs = new TreeMap<>();
    /** A port island booked since the last decision point: a cycle may now be through. */
    private boolean booked;
    private boolean cycling;

    HoldupCycles(LoggedUnitCut<?, ?, ?> cut, IslandCoordinator coordinator, IslandScheduler.Kind kind, Solves<J, O> inline) {
        this.cut = cut;
        this.coordinator = coordinator;
        this.kind = kind;
        solves = inline;
    }

    /** Where this world's tables are solved (by default at once, on the calling thread). */
    public void solves(Solves<J, O> value) {
        solves = Objects.requireNonNull(value);
    }

    // ---------------- the unit's own ----------------

    /** Unit {@code unit}'s run, from its saved state where it holds one this world can use. */
    abstract R restore(long unit);

    /** The next cycle of unit {@code unit}'s saved state, or null for none. */
    abstract @Nullable Long savedCycle(long unit);

    /** Installs outcome {@code outcome} of {@code p}, which applies now. */
    abstract void install(R r, Pending<J, O> p, O outcome);

    /** The outcome of a table no worker finished, asked twice. */
    abstract O unfinished();

    /** One cycle at online tick {@code tick}. */
    abstract void cycle(R r, long tick);

    /** A unit's state into the ledger after each cycle, so a save carries it. */
    abstract void save(R r);

    // ---------------- runs ----------------

    /** Unit {@code unit}'s run, made where it has none: from its saved state where it holds one this world can use. */
    @Override public R unit(long unit) {
        var r = runs.get(unit);
        if (r != null) return r;
        r = restore(unit);
        runs.put(unit, r);
        schedule();
        return r;
    }

    /** Whether every cycle of unit {@code unit} at or before {@code tick} has run (a unit not yet seen gets its run). */
    @Override public boolean cycledThrough(long unit, long tick) {
        return unit(unit).nextCycle > tick;
    }

    /** Unit {@code unit}'s next cycle's tick, or {@link Long#MAX_VALUE} for none. */
    @Override public long nextCycle(long unit) {
        var r = runs.get(unit);
        return r == null ? Long.MAX_VALUE : r.nextCycle;
    }

    /**
     * Unit {@code unit}'s next cycle's tick for a replay's bound ({@link UnitCut#replayThrough}), read without restoring its
     * run: the run's, else its saved state's (what a restore gives), else none. A certified port island has one of them (a
     * slice restores the run first), and the value moves only at a cycle, which re-weighs the port islands.
     */
    @Override public long cycleDue(long unit) {
        var r = runs.get(unit);
        if (r != null) return r.nextCycle;
        var next = savedCycle(unit);
        return next == null ? Long.MAX_VALUE : next;
    }

    /** A unit gone: its run forgotten. */
    @Override public void forget(long unit) {
        runs.remove(unit);
    }

    // ---------------- the schedule ----------------

    /** The next cycle deadline: the earliest cycle still ahead; one already due waits for its ports' bookings or its table. */
    private void schedule() {
        long now = coordinator.now(), next = Long.MAX_VALUE;
        for (var r : runs.values()) next = Math.min(next, r.nextCycle > now ? r.nextCycle : now + CYCLE_TICKS);
        coordinator.schedule(kind, next, this::due);
    }

    /** A port island booked: at the next decision point a cycle may be through. */
    @Override public void booked() {
        booked = true;
    }

    /** The decision point: the tables the service refused are asked again; a cycle a booking let through runs. */
    @Override public void decide() {
        if (cycling) return;
        resend();
        if (booked) {
            booked = false;
            due();
        }
    }

    /** Runs every cycle that is due, whose ports have booked through its tick and whose table is in, then schedules the next. */
    private void due() {
        if (cycling) return;
        cycling = true;
        try {
            long now = coordinator.now();
            for (var r : List.copyOf(runs.values())) {
                if (runs.get(r.unit) != r) continue;
                while (r.nextCycle <= now && cut.portsThrough(r.unit, r.nextCycle) && applied(r, r.nextCycle)) {
                    long tick = r.nextCycle;
                    cycle(r, tick);
                    r.nextCycle += CYCLE_TICKS;
                    save(r);
                    cut.cycled(r.unit, tick);
                }
            }
        } finally {
            cycling = false;
        }
        schedule();
    }

    /** Whether the cycle at {@code tick} may run: no table applies there, or its outcome is in. Each outcome applying at or before the tick is installed in order. */
    private boolean applied(R r, long tick) {
        while (!r.pending.isEmpty() && r.pending.peekFirst().applyAt <= tick) {
            var p = r.pending.peekFirst();
            if (!p.submitted) submit(r, p);
            if (!p.answered) return false;
            r.pending.removeFirst();
            install(r, p, p.outcome);
        }
        return true;
    }

    /** Asks the table of {@code job} at {@code tick}: it applies {@link #APPLY_TICKS} later. */
    final void ask(R r, long tick, FluidThermodynamics model, J job) {
        var p = new Pending<J, O>(tick, tick + APPLY_TICKS, model, job);
        r.pending.addLast(p);
        submit(r, p);
    }

    private void submit(R r, Pending<J, O> p) {
        p.submitted = solves.submit(r.unit, p.model, p.job, outcome -> done(r, p, outcome));
    }

    /** Asks again for each table the service refused (R-ST4), until it is taken. */
    private void resend() {
        for (var r : List.copyOf(runs.values())) for (var p : List.copyOf(r.pending)) if (!p.submitted) submit(r, p);
    }

    /**
     * A table's outcome, on the server thread. One the worker did not finish is asked once more; a second is a refusal, so
     * the table in force stays. A cycle that waits for it runs now.
     */
    private void done(R r, Pending<J, O> p, @Nullable O outcome) {
        if (runs.get(r.unit) != r || p.answered) return;
        if (outcome == null && !p.retried) {
            p.retried = true;
            p.submitted = false;
            return;
        }
        p.outcome = outcome == null ? unfinished() : outcome;
        p.answered = true;
        if (!cycling && r.nextCycle <= coordinator.now() && r.nextCycle >= p.applyAt) due();
    }

    static List<String> with(List<String> notices, String word, String notice) {
        var out = new ArrayList<>(without(notices, word));
        out.add(notice);
        return List.copyOf(out);
    }

    static List<String> without(List<String> notices, String word) {
        return notices.stream().filter(n -> !n.startsWith(word)).toList();
    }
}
