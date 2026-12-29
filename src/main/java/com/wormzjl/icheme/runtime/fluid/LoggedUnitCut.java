package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PortPlan;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.plant.port.PortAccounts;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import java.util.function.LongFunction;
import java.util.function.Supplier;
import org.jetbrains.annotations.Nullable;

/**
 * A cut unit's line side ({@link DesalterCut}, {@link BoilerCut}, {@link ReactorCut}, {@link PurifierCut}): its vessel is no node of any island; each
 * of its valved nozzles ends its line at one fixed boundary node ({@link UnitPorts}) with an account behind it, and the unit's
 * cycle takes the inlets' accounts and credits the outlets'. Beyond {@link UnitCut} the three share dated logs: each account
 * keeps what was booked into and out of it (state), so a plan or a cycle reads it as of its own tick, whatever another island
 * has booked since. The rate a plan gave is the island's state ({@link IslandCoordinator#portRead}, keyed by the port node's
 * identity), and after every cycle each port is asked whether it may stand for the plan it would get now ({@link #cycled}).
 *
 * @param <N> the unit's nozzles, in its accounts' order
 * @param <E> a booking as the unit's saved state holds it; the logs hold the same objects
 * @param <U> the unit's facts
 */
abstract class LoggedUnitCut<N extends UnitPorts.Nozzle, E extends LoggedUnitCut.Booking<N>, U extends LoggedUnitCut.Unit<N, E, U>> extends UnitCut {
    /** The window, online ticks, over which an account's arrival and gift rates are read (longer than any slice and four cycles). */
    static final long RATE_TICKS = 400;
    /** How far back a held line's log is kept for its retry, ticks: five minutes of online time. */
    static final long HELD_TICKS = 6000;

    /** A unit's facts as this class reads and changes them. */
    interface Unit<N, E, U> {
        DesalterUnit.Held held(N nozzle);

        U with(N nozzle, DesalterUnit.Held held);

        /** Every place the unit holds material. */
        List<DesalterUnit.Held> holdings();

        /** Its cycle's saved state, or null for a unit that has not run. */
        Object state();

        /** This unit with its state's logs replaced; itself where it has no state. */
        U withLogs(List<E> logs);
    }

    /**
     * One booking of a nozzle's account: an arrival into it or a gift out of it over online ticks {@code start} to {@code end}
     * (one tick, {@code start == end}, for a cycle's take or credit), its mass, and what it moved. A unit whose log keeps
     * masses alone states none of the last four.
     */
    interface Booking<N> {
        N nozzle();

        long start();

        long end();

        boolean arrival();

        double mass();

        /** Its moles on the world list, or null where the log keeps masses alone. */
        default double[] moles() {
            return null;
        }

        default double energy() {
            return 0;
        }

        default SolidInventory solids() {
            return SolidInventory.EMPTY;
        }

        /** Its tags by id; null for none stated. */
        default AccountTags tags() {
            return null;
        }
    }

    /** The unit cycles, as the line side asks them. */
    interface Cycles {
        /** Unit {@code unit}'s run, restored from its saved state at its first use. */
        Object unit(long unit);

        boolean cycledThrough(long unit, long tick);

        /** Unit {@code unit}'s next cycle, read without restoring its run. */
        long cycleDue(long unit);

        /** Unit {@code unit}'s next cycle; {@link Long#MAX_VALUE} for one with no run. */
        long nextCycle(long unit);

        /** An island booked at a port: a cycle that waited for it may run. */
        void booked();

        void decide();

        void forget(long unit);
    }

    /** Where the units' facts stand ({@link WorldTopologyLedger}): one unit or null, a unit put, all of them, one removed as destroyed. */
    record Ledger<U>(LongFunction<U> get, Consumer<U> put, Supplier<Map<Long, U>> all, LongConsumer remove) {
    }

    private final UnitPorts.Kind<N> kind;
    private final Ledger<U> ledger;
    private final Map<UnitPorts.Port<N>, ArrayDeque<E>> logs = new HashMap<>();
    /** Whether the units the world was loaded with run again ({@link #resume}). */
    private boolean resumed;

    LoggedUnitCut(UnitPorts.Kind<N> kind, Ledger<U> ledger, WorldTopologyLedger topology, IslandCoordinator coordinator, LongFunction<Long> owner, FluidThermodynamics world) {
        super(kind.name(), topology, coordinator, owner, world);
        this.kind = kind;
        this.ledger = ledger;
    }

    // ---------------- the unit ----------------

    /** The unit cycles. */
    abstract Cycles operation();

    /** Whether port nodes of unit {@code unit} are this kind's: the nodes of every kind share one identity range. */
    abstract boolean holds(long unit);

    /** A unit whose accounts are empty. */
    abstract U empty(long unit);

    /** A booking of {@code c} as the unit's state holds it. */
    abstract E entry(N nozzle, long start, long end, boolean arrival, Contents c);

    /** What the log keeps of booking {@code e} once a newer credit stands in it. */
    E older(E e) {
        return e;
    }

    /** What inlet {@code p}'s valve takes, kg/s, as its unit's last cycle, at tick {@code cycle}, left the accounts. */
    abstract double intake(UnitPorts.Port<N> p, WorldTopologyLedger.Registration r, long cycle);

    /** The compounds an outlet's island carries whatever the unit holds. */
    abstract Collection<String> always();

    /** Told what outlet {@code p} gave ({@code out}), its account already less it. */
    void given(UnitPorts.Port<N> p, Contents out) {
    }

    /**
     * Whether island {@code island} at one of the unit's ports has booked all its cycle at {@code tick} waits for
     * ({@link IslandCoordinator#through}): a held network that is still retried is waited for.
     */
    boolean through(long island, long tick) {
        return coordinator.through(island, tick);
    }

    /** Told where an island stood as it booked {@code moved} at its ports. */
    void arriving(PassiveNetwork graph, List<Transfer> moved) {
    }

    final U unit(long unit) {
        var u = ledger.get.apply(unit);
        return u != null ? u : empty(unit);
    }

    final UnitPorts.Port<N> portOf(long unit, N nozzle) {
        return kind.port(unit, nozzle);
    }

    /** The port of a unit of this kind that node {@code node} names, or null for any other node. */
    final UnitPorts.Port<N> mine(long node) {
        var p = kind.port(node);
        return p != null && holds(p.unit()) ? p : null;
    }

    @Override final long unitAt(long node) {
        var p = mine(node);
        return p == null ? 0 : p.unit();
    }

    @Override final boolean cycledThrough(long unit, long tick) {
        return operation().cycledThrough(unit, tick);
    }

    @Override final long cycleDue(long unit) {
        return operation().cycleDue(unit);
    }

    // ---------------- reads ----------------

    /** The log of {@code unit}'s {@code nozzle}, or null for none. */
    final ArrayDeque<E> log(long unit, N nozzle) {
        return logs.get(portOf(unit, nozzle));
    }

    /** The share of {@code e} that lies after {@code t}: a span by time, a one-tick booking whole or not at all. */
    static double after(Booking<?> e, long t) {
        return e.end() <= t ? 0 : e.start() >= t ? 1 : (e.end() - t) / (double) (e.end() - e.start());
    }

    /**
     * Account {@code nozzle} of {@code unit} as of tick {@code t}: what it holds now, less every arrival booked after {@code t}
     * and plus every gift booked after it, a span across {@code t} shared by time. A cycle's take or credit at {@code t} is in it.
     */
    Contents asOf(long unit, N nozzle, long t) {
        var h = unit(unit).held(nozzle);
        var moles = h.account().moles();
        double energy = h.account().energy();
        var solids = h.solids();
        var held = tagged() ? tagsOf(h) : null;
        var log = log(unit, nozzle);
        if (log != null) for (var e : log) {
            double f = after(e, t);
            if (f == 0) continue;
            double sign = e.arrival() ? -1 : 1;
            var n = e.moles();
            for (int i = 0; i < moles.length; i++) moles[i] = Math.max(0, moles[i] + sign * f * n[i]);
            energy += sign * f * e.energy();
            if (!e.solids().empty()) solids = e.arrival() ? solids.less(e.solids().scale(f)) : solids.plus(e.solids().scale(f));
            if (held != null && e.tags() != null) {
                var moved = times(AccountTags.onAxis(e.tags(), tags), f);
                held = e.arrival() ? less(held, moved) : held.plus(moved);
            }
        }
        return new Contents(moles, energy, solids, held);
    }

    /** Account {@code nozzle} of {@code unit}'s mass as of {@code t}, kg. */
    double massAsOf(long unit, N nozzle, long t) {
        return mass(asOf(unit, nozzle, t).moles());
    }

    /**
     * Account {@code p}'s arrival (or gift) rate as of {@code t}, kg/s: what was booked over the window before {@code t}, a span
     * by its share inside it, a one-tick booking whole where its tick is inside it.
     */
    final double rate(UnitPorts.Port<N> p, long t, boolean arrival) {
        var log = logs.get(p);
        if (log == null) return 0;
        long from = t - RATE_TICKS;
        double kg = 0;
        for (var e : log) {
            if (e.arrival() != arrival) continue;
            if (e.end() == e.start()) {
                if (e.end() > from && e.end() <= t) kg += e.mass();
                continue;
            }
            long overlap = Math.min(e.end(), t) - Math.max(e.start(), from);
            if (overlap > 0) kg += e.mass() * overlap / (double) (e.end() - e.start());
        }
        return kg / time.seconds(RATE_TICKS);
    }

    /**
     * The room of account {@code nozzle} of {@code unit} as of {@code t}, 0 to 1 (back-pressure by room): 1 while it holds a
     * trace; 0 while it holds more and nothing came or went over the window; else {@code clamp(2 − m / (r T), 0, 1)}, {@code r}
     * the larger of its arrival and gift rates and {@code T} two cycles (a cycle and a slice of its line). Read at a cycle's
     * tick: an inlet the cycle empties leaves nothing, and an outlet between its bounds ({@link #outflow}) at most one
     * cycle's credit, so a reader that takes all it plans leaves room 1; one that stops taking lets its account fill, and the
     * room closes.
     */
    final double room(long unit, N nozzle, long t) {
        var p = portOf(unit, nozzle);
        double m = massAsOf(unit, nozzle, t);
        if (!(m > TRACE_KG)) return 1;
        double r = Math.max(rate(p, t, false), rate(p, t, true));
        if (!(r > 0)) return 0;
        return Math.max(0, Math.min(1, 2 - m / (r * 2 * time.seconds(CYCLE_TICKS))));
    }

    /**
     * What the last cycle at or before {@code t} credited to outlet {@code p}, or null where it credited nothing or the log does
     * not say. A credit of an earlier cycle is not the last cycle's: read as that, a blowdown its boiler had stopped went on
     * leaving at its old rate, and its account was overdrawn (batch 2026-12-23-test-world-hydroprocessing, fault 15).
     */
    final E lastCredit(UnitPorts.Port<N> p, long t) {
        var log = logs.get(p);
        if (log == null) return null;
        E last = null;
        for (var e : log) if (e.arrival() && e.start() == e.end() && e.end() <= t) last = e;
        return last != null && last.end() > t - CYCLE_TICKS ? last : null;
    }

    // ---------------- the cycle's bookings ----------------

    /**
     * Books a cycle's move at {@code tick} on account {@code nozzle} of {@code unit}: an arrival (a credit to an outlet) or a
     * gift (a take from an inlet) of these moles, energy, inert solids and tags (null: none). The account is a fact, changed
     * at once; the one-tick entry is in its log for the plans that read it as of an earlier tick.
     */
    final void moved(long unit, N nozzle, long tick, boolean arrival, double[] moles, double energy, SolidInventory solids, TagSet tag) {
        var p = portOf(unit, nozzle);
        var u = unit(unit);
        var c = new Contents(moles, energy, solids, tag);
        var held = shifted(unit, nozzle, u.held(nozzle), arrival, c);
        ledger.put.accept(u.with(nozzle, held));
        var log = logs.computeIfAbsent(p, k -> new ArrayDeque<>());
        if (arrival) for (int k = log.size(); k > 0; k--) log.addLast(older(log.removeFirst()));
        log.addLast(entry(nozzle, tick, tick, arrival, c));
    }

    /** The logs of {@code unit}'s accounts as saved state. */
    final List<E> logs(long unit) {
        var out = new ArrayList<E>();
        for (var n : kind.nozzles()) {
            var log = log(unit, n);
            if (log != null) out.addAll(log);
        }
        return out;
    }

    /** Restores {@code unit}'s logs from saved state: those on the world list (another list: none). */
    final void restore(long unit, List<E> saved) {
        for (var n : kind.nozzles()) logs.remove(portOf(unit, n));
        for (var e : saved) {
            var moles = e.moles();
            if (moles == null || moles.length == axis.size()) logs.computeIfAbsent(portOf(unit, e.nozzle()), k -> new ArrayDeque<>()).addLast(e);
        }
    }

    // ---------------- the islands' ports ----------------

    /**
     * After unit {@code unit}'s cycle at {@code tick}, its next one set: each port's island whose plan the cycle moved solves
     * against it from the tick ({@link IslandCoordinator#portPlanned}); the outlets' islands that lack a compound grow; each
     * certified one is weighed again, since its replay may now reach the next cycle; and the logs are pruned.
     */
    final void cycled(long unit, long tick) {
        double seconds = time.seconds(CYCLE_TICKS);
        for (var n : kind.nozzles()) {
            var p = portOf(unit, n);
            Long island = owner.apply(p.id());
            coordinator.portPlanned(island, p.id(), false, tick, node -> planned(island, node, p, tick, seconds));
        }
        coordinator.flushPortWakes();
        growOutlets(unit);
        for (var n : kind.nozzles()) {
            Long island = owner.apply(portOf(unit, n).id());
            if (island != null && coordinator.certified(island)) coordinator.reconsiderShaftInput(island);
            prune(portOf(unit, n));
        }
    }

    @Override final PortPlan plan(long island, PassiveNetwork graph, PassiveNetwork.Reservoir node, IslandClock.Slice slice) {
        var p = mine(node.id());
        long start = slice.startTick();
        double seconds = slice.seconds(time);
        operation().unit(p.unit());
        var plan = planned(island, node, p, start, seconds);
        coordinator.portRead(island, p.id(), plan.massTarget());
        return plan;
    }

    /** The pressure inlet {@code p}'s node moves to, Pa; NaN where it stands: a unit whose inlets follow a pressure drop says so. */
    double inletPressure(UnitPorts.Port<N> p, WorldTopologyLedger.Registration r, PassiveNetwork.Reservoir node) {
        return Double.NaN;
    }

    /** Port {@code p}'s plan over {@code seconds} from {@code start}, its unit's cycles run through there. */
    private PortPlan planned(long island, PassiveNetwork.Reservoir node, UnitPorts.Port<N> p, long start, double seconds) {
        var r = topology.active().get(p.unit());
        if (!p.generator()) {
            // As of the slice's own start where that is before the last cycle: a held line's, whose unit went on meanwhile. Its account then
            // moved nothing, which closes the valve ({@link #room}), and the retry was of a plant with every inlet shut, a harder solve
            // than the one that was held (fault 59 of batch 2026-12-23-test-world-hydroprocessing).
            double target = intake(p, r, Math.min(operation().nextCycle(p.unit()), PortAccounts.cycleAfter(start)) - CYCLE_TICKS);
            return new PortPlan(node.id(), node.id(), Double.isFinite(target) ? Math.max(0, target) : 0, 0, null).at(inletPressure(p, r, node));
        }
        if (!kind.cut().test(r)) return PortAccounts.idle(node, node.id());
        return gives(island, node, p, start, seconds);
    }

    /** Outlet {@code p}'s plan over {@code seconds} from {@code start}: what its unit's law gives of its account. */
    PortPlan gives(long island, PassiveNetwork.Reservoir node, UnitPorts.Port<N> p, long start, double seconds) {
        return give(island, node, p.unit(), asOf(p.unit(), p.nozzle(), start), made(p, start), () -> carried(island, p, start), seconds, outflow(p, start), true);
    }

    /** What the last cycle at or before {@code t} credited to outlet {@code p}; null for none in the log, or one saved as a mass alone. */
    private @Nullable Contents made(UnitPorts.Port<N> p, long t) {
        var credit = lastCredit(p, t);
        return credit == null || credit.moles() == null ? null : credited(credit);
    }

    /** The newest credit to outlet {@code p} by {@code t} of compounds island {@code island} all carries, of those the log keeps (its last four cycles); null for none. */
    private @Nullable Contents carried(long island, UnitPorts.Port<N> p, long t) {
        var log = logs.get(p);
        if (log == null) return null;
        var model = coordinator.model(island);
        E last = null;
        for (var e : log) if (e.arrival() && e.start() == e.end() && e.end() <= t && e.moles() != null && PortAccounts.onIsland(model, axis, e.moles()) != null) last = e;
        return last == null ? null : credited(last);
    }

    private Contents credited(E credit) {
        return new Contents(credit.moles(), credit.energy(), credit.solids(), credit.tags() == null ? null : AccountTags.onAxis(credit.tags(), tags));
    }

    /** What outlet {@code p} gives from {@code t} ({@link #outflow(double, double, double)}); with no credit of the last cycle's, on the account as that cycle left it. */
    final Outflow outflow(UnitPorts.Port<N> p, long t) {
        var credit = lastCredit(p, t);
        if (credit == null) return outflow(massAsOf(p.unit(), p.nozzle(), PortAccounts.cycleAfter(t) - CYCLE_TICKS), 0, 0);
        var before = lastCredit(p, credit.end() - 1);
        return outflow(massAsOf(p.unit(), p.nozzle(), credit.end()), credit.mass(), before == null ? 0 : before.mass());
    }

    /**
     * Queues the growth of each outlet's island of {@code unit} whose list lacks a compound the unit holds anywhere, so the first
     * credit to that outlet finds its island able to take it (a cycle's call).
     */
    final void growOutlets(long unit) {
        var u = ledger.get.apply(unit);
        if (u == null || growth.contains(unit)) return;
        for (var n : kind.nozzles()) {
            if (n.inlet()) continue;
            Long island = owner.apply(kind.identity(unit, n, true));
            if (island == null) continue;
            var list = coordinator.model(island).components();
            for (var h : u.holdings()) {
                var m = h.account().moles();
                for (int i = 0; i < m.length; i++)
                    if (m[i] > 0 && !list.contains(axis.get(i))) {
                        growth.add(unit);
                        return;
                    }
            }
        }
    }

    /**
     * The compounds port node {@code node} may give, for its island's list: those every outlet of this kind may ({@link #always})
     * and those the unit holds anywhere (what enters may leave by any outlet), so the first growth grows every outlet's island
     * at once. For a unit the caller knows is of this kind: a compile reads the kind from the registrations it holds, before
     * the ledger has the unit, and never from the slot number.
     */
    public final Set<String> compoundsOf(long node) {
        var p = kind.port(node);
        if (p == null || !p.generator()) return Set.of();
        var u = ledger.get.apply(p.unit());
        return u == null ? new TreeSet<>(always()) : delivers(always(), u.holdings(), axis);
    }

    /** The compounds {@code always} and those {@code holdings} hold (moles on {@code axis}). */
    static Set<String> delivers(Collection<String> always, List<DesalterUnit.Held> holdings, List<String> axis) {
        var found = new TreeSet<>(always);
        for (var h : holdings) {
            var held = h.account().moles();
            for (int i = 0; i < held.length && i < axis.size(); i++) if (held[i] > 0) found.add(axis.get(i));
        }
        return found;
    }

    /** Whether island {@code graph} meets a unit of this kind. */
    final boolean meets(PassiveNetwork graph) {
        for (var node : graph.reservoirs()) if (mine(node.id()) != null) return true;
        return false;
    }

    /** What the island's port nodes took and gave over {@code start} to {@code end}: an arrival into an account, a gift out of it. */
    @Override public void booked(long island, PassiveNetwork graph, long start, long end, PassiveIntervalSolver.Result result) {
        if (end <= start || !meets(graph)) return;
        var moved = transfers(island, result);
        if (moved.isEmpty()) return;
        arriving(graph, moved);
        for (var t : moved) credit(island, mine(t.node()), t, start, end);
        operation().booked();
    }

    /** Books one node's transfer into its nozzle's account, and logs it. */
    private void credit(long island, UnitPorts.Port<N> p, Transfer t, long start, long end) {
        var u = unit(p.unit());
        var s = settle(p.unit(), p.nozzle(), p.generator(), u.held(p.nozzle()), t);
        var log = logs.computeIfAbsent(p, k -> new ArrayDeque<>());
        if (s.out() != null) log.addLast(entry(p.nozzle(), start, end, false, s.out()));
        if (s.in() != null) {
            var in = entry(p.nozzle(), start, end, true, s.in());
            // A log of masses keeps no arrival of tags alone.
            if (in.mass() > 0 || in.moles() != null) log.addLast(in);
        }
        // The saved state's logs follow every booking, not only the cycle's save: a save between two cycles carries what the
        // islands booked since the last one, which the account already holds.
        ledger.put.accept(u.with(p.nozzle(), s.held()).withLogs(logs(p.unit())));
        if (s.out() != null) given(p, s.out());
    }

    // ---------------- the decisions ----------------

    /**
     * At the first decision, each unit loaded with its cycle's state runs on from it. A plan restores a run too, but a unit
     * whose lines were all saved at rest gets none: they replay to its next cycle and wait there for it.
     */
    final void resume() {
        if (resumed) return;
        resumed = true;
        for (var u : List.copyOf(ledger.all.get().entrySet())) if (u.getValue().state() != null) operation().unit(u.getKey());
    }

    @Override public void decide() {
        resume();
        operation().decide();
        retire();
    }

    /**
     * Drops the entries of {@code p}'s log no plan can ask for again: a cycle runs once every port has booked through its tick,
     * so every later plan reads the accounts as of the last cycle or after it, and their rates over the window before that. A
     * line at rest plans nothing, so what it last planned says nothing of what may go. The cycles run on past a line stopped for good
     * ({@link IslandCoordinator#through}), and its retry plans from where it stands: its entries stay as far back as that, {@link #HELD_TICKS} at most.
     */
    final void prune(UnitPorts.Port<N> p) {
        var log = logs.get(p);
        long next = operation().nextCycle(p.unit());
        if (log == null || next == Long.MAX_VALUE) return;
        Long island = owner.apply(p.id());
        long read = next - CYCLE_TICKS, held = island == null ? Long.MAX_VALUE : coordinator.heldFrom(island);
        if (held < read) read = Math.max(PortAccounts.cycleAfter(held) - CYCLE_TICKS, read - HELD_TICKS);
        PortAccounts.keep(log, E::end, read - RATE_TICKS);
    }

    /** Whether every port island of {@code unit} has booked through {@code tick} (inlets and outlets alike: a fence of 0). */
    final boolean portsThrough(long unit, long tick) {
        for (var n : kind.nozzles()) {
            Long island = owner.apply(kind.identity(unit, n, true));
            if (island != null && !through(island, tick)) return false;
        }
        return true;
    }

    /** Whether a network at one of unit {@code unit}'s ports is held: what the unit reads may stand with it. */
    final boolean fedByHeld(long unit) {
        for (var n : kind.nozzles()) {
            Long island = owner.apply(kind.identity(unit, n, true));
            if (island != null && coordinator.held(island)) return true;
        }
        return false;
    }

    /** A unit no longer registered as one leaves with its accounts and contents, booked as destroyed. */
    void retire() {
        for (long id : List.copyOf(ledger.all.get().keySet())) if (!kind.cut().test(topology.active().get(id))) remove(id);
    }

    void remove(long unit) {
        ledger.remove.accept(unit);
        logs.keySet().removeIf(p -> p.unit() == unit);
        operation().forget(unit);
    }
}
