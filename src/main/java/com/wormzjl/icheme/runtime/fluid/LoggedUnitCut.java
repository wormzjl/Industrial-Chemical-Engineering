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

/**
 * A cut unit's line side ({@link DesalterCut}, {@link BoilerCut}, {@link ReactorCut}): its vessel is no node of any island; each
 * of its valved nozzles ends its line at one fixed boundary node ({@link UnitPorts}) with an account behind it, and the unit's
 * cycle takes the inlets' accounts and credits the outlets'. Beyond {@link UnitCut} the three share dated logs: each account
 * keeps what was booked into and out of it (state), so a plan or a cycle reads it as of its own tick, whatever another island
 * has booked since. What a plan read is the island's state ({@link IslandCoordinator#portRead}, keyed by the port node's
 * identity), and a booking or a cycle that moves it past the deadband dates a wake for that island.
 *
 * @param <N> the unit's nozzles, in its accounts' order
 * @param <E> a booking as the unit's saved state holds it; the logs hold the same objects
 * @param <U> the unit's facts
 */
abstract class LoggedUnitCut<N extends UnitPorts.Nozzle, E extends LoggedUnitCut.Booking<N>, U extends LoggedUnitCut.Unit<N, E, U>> extends UnitCut {
    /** The window, online ticks, over which an account's arrival and gift rates are read (longer than any slice and four cycles). */
    static final long RATE_TICKS = 400;
    /** The most entries a log keeps. */
    private static final int MOST_ENTRIES = 4096;

    /** A unit's facts as this class reads and changes them. */
    interface Unit<N, E, U> {
        DesalterUnit.Held held(N nozzle);

        U with(N nozzle, DesalterUnit.Held held);

        /** Every place the unit holds material. */
        List<DesalterUnit.Held> holdings();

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
    /** Per outlet account, the last cycle tick its readers were compared at ({@link #compare}); memory only. */
    private final Map<UnitPorts.Port<N>, Long> checked = new HashMap<>();
    /** Per island, the last slice start it planned a port at: the floor the logs keep. */
    private final Map<Long, Long> asked = new HashMap<>();
    private long nextSweep = Long.MIN_VALUE;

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

    /** What inlet {@code p}'s valve takes over a slice from {@code start} of {@code seconds}, kg/s; its reads are booked here. */
    abstract double intake(long island, UnitPorts.Port<N> p, WorldTopologyLedger.Registration r, long start, double seconds);

    /** What outlet {@code p}'s generator gives, its account at {@code m} kg as of {@code start}: the outlet law, which is its bound too. */
    Rate law(long island, UnitPorts.Port<N> p, long start, double m, double cap) {
        // An outlet that takes its whole account over a cycle is bound at its own rate, so no valve target standing within the
        // deadband above it (0.12 % measured) takes more than the account a certified island replays.
        double rate = outletRate(p, start, m, cap);
        return new Rate(rate, rate);
    }

    /** Whether the plans that read {@code nozzle}'s account read its mass (else a value of the cycle's own). */
    boolean readsMass(N nozzle) {
        return true;
    }

    /** The nozzles whose islands' plans read {@code nozzle}'s account. */
    List<N> readers(N nozzle) {
        return List.of(nozzle);
    }

    /** The compounds an outlet's island carries whatever the unit holds. */
    abstract Collection<String> always();

    /** Told where an island stood as it booked {@code moved} at its ports. */
    void arriving(PassiveNetwork graph, List<Transfer> moved) {
    }

    /** Wakes the islands whose plans used a set a controller has moved, at a decision. */
    void setsMoved() {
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

    private TagSet times(TagSet set, double share) {
        var kg = set.kg();
        for (var row : kg) for (int c = 0; c < row.length; c++) row[c] *= share;
        return tags.adopt(kg);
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
     * the larger of its arrival and gift rates and {@code T} one cycle plus {@code slice} seconds. An account the cycle empties
     * or fills each cycle holds at most {@code r (C + slice)} at a reading, so a reader that takes all it plans leaves room 1;
     * one that stops taking lets its account fill, and the room closes.
     */
    final double room(long unit, N nozzle, long t, double slice) {
        var p = portOf(unit, nozzle);
        double m = massAsOf(unit, nozzle, t);
        if (!(m > TRACE_KG)) return 1;
        double r = Math.max(rate(p, t, false), rate(p, t, true));
        if (!(r > 0)) return 0;
        return Math.max(0, Math.min(1, 2 - m / (r * span(slice))));
    }

    private double span(double slice) {
        return time.seconds(CYCLE_TICKS) + Math.max(0, slice);
    }

    /** {@link #room(long, UnitPorts.Nozzle, long, double)} for island {@code island}'s plan: the mass it read, and the mass past which its own arrivals close it. */
    final double room(long island, UnitPorts.Port<N> p, long t, double slice) {
        read(island, p, massAsOf(p.unit(), p.nozzle(), t));
        double room = room(p.unit(), p.nozzle(), t, slice);
        // The room stays 1 while the account holds at most r T (above a trace); where it is already below 1 every move counts.
        double r = Math.max(rate(p, t, false), rate(p, t, true));
        bound(island, p, room < 1 || !(r > 0) ? 0 : Math.max(TRACE_KG, r * span(slice)));
        return room;
    }

    /** The last cycle's credit to outlet {@code p} at or before {@code t}, or null for none in the log. */
    final E lastCredit(UnitPorts.Port<N> p, long t) {
        var log = logs.get(p);
        if (log == null) return null;
        E last = null;
        for (var e : log) if (e.arrival() && e.start() == e.end() && e.end() <= t) last = e;
        return last;
    }

    // ---------------- what a plan read, and its wakes ----------------

    /** What island {@code island}'s plan read of account {@code p}: its mass, or the cycle's value ({@link #readsMass}). */
    final void read(long island, UnitPorts.Port<N> p, double value) {
        coordinator.portRead(island, p.id(), value);
    }

    /** A plan's bound on its own account, kg (on the near port's identity): an outlet's take over one cycle, an inlet's room threshold. */
    final void bound(long island, UnitPorts.Port<N> p, double kg) {
        coordinator.portRead(island, kind.identity(p.unit(), p.nozzle(), false), kg);
    }

    /** The set inlet {@code p}'s plan used, on its port identity with bit 62 flipped, which no port identity has: a controller's plan moves it with no booking. */
    final void readSet(long island, UnitPorts.Port<N> p, double set) {
        coordinator.portRead(island, p.id() ^ 1L << 62, set);
    }

    /** Each island whose plan of inlet {@code p} used another set than {@code set} solves against it from {@code tick}. */
    final void setMoved(UnitPorts.Port<N> p, double set, long tick) {
        for (var read : coordinator.portReaders(p.id() ^ 1L << 62).entrySet()) {
            double was = read.getValue();
            if (Math.abs(set - was) > DEADBAND * Math.max(Math.abs(set), Math.abs(was))) coordinator.portWake(read.getKey(), tick);
        }
    }

    /**
     * Every island but {@code except} (0: none) whose last plan read {@code p} at a value {@code now} moves past the deadband
     * solves against it from {@code tick}.
     */
    final void woken(UnitPorts.Port<N> p, double now, long tick, long except) {
        var bounds = coordinator.portReaders(kind.identity(p.unit(), p.nozzle(), false));
        for (var read : coordinator.portReaders(p.id()).entrySet()) {
            long island = read.getKey();
            double was = read.getValue();
            Double bound = bounds.get(island);
            // The booking island's own move is what its plan gave, not a new input: it is compared for the others only.
            boolean moved = island != except && Math.abs(now - was) > DEADBAND * Math.max(now, was) + TRACE_KG;
            // Each plan's bound on its own account: an outlet's take over a cycle, which the account must cover (a certified
            // island replays it); an inlet's room threshold, past which its own arrivals close the room it planned with.
            boolean bounded = bound != null && (p.nozzle().inlet() ? now > bound : island != except && now < bound);
            if (moved || bounded) coordinator.portWake(island, tick);
        }
    }

    // ---------------- the cycle's bookings ----------------

    /**
     * Books a cycle's move at {@code tick} on account {@code nozzle} of {@code unit}: an arrival (a credit to an outlet) or a
     * gift (a take from an inlet) of these moles, energy, inert solids and tags (null: none). The account is a fact, changed
     * at once; the one-tick entry is in its log for the plans that read it as of an earlier tick; each island whose last plan
     * read the account at a mass this moves past the deadband solves against it from {@code tick}.
     */
    final void moved(long unit, N nozzle, long tick, boolean arrival, double[] moles, double energy, SolidInventory solids, TagSet tag) {
        var p = portOf(unit, nozzle);
        var u = unit(unit);
        var c = new Contents(moles, energy, solids, tag);
        var held = shifted(unit, nozzle, u.held(nozzle), arrival, c);
        ledger.put.accept(u.with(nozzle, held));
        logs.computeIfAbsent(p, k -> new ArrayDeque<>()).addLast(entry(nozzle, tick, tick, arrival, c));
        if (readsMass(nozzle)) woken(p, mass(held.account().moles()), tick, 0);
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

    /** After unit {@code unit}'s cycle, each of its port islands is re-weighed: its replay may now reach the next cycle. */
    final void reweigh(long unit) {
        for (var n : kind.nozzles()) {
            Long island = owner.apply(kind.identity(unit, n, true));
            if (island != null && coordinator.certified(island)) coordinator.reconsiderShaftInput(island);
        }
    }

    @Override final PortPlan plan(long island, PassiveNetwork graph, PassiveNetwork.Reservoir node, IslandClock.Slice slice) {
        var p = mine(node.id());
        long start = slice.startTick();
        double seconds = slice.seconds(time);
        asked.merge(island, start, Math::max);
        operation().unit(p.unit());
        var r = topology.active().get(p.unit());
        if (!p.generator()) {
            double target = intake(island, p, r, start, seconds);
            return new PortPlan(node.id(), node.id(), Double.isFinite(target) ? Math.max(0, target) : 0, 0, null);
        }
        if (!kind.cut().test(r)) return PortAccounts.idle(node, node.id());
        var held = asOf(p.unit(), p.nozzle(), start);
        double m = mass(held.moles());
        read(island, p, m);
        bound(island, p, 0);
        return give(island, node, p.unit(), held, seconds, cap -> {
            var rate = law(island, p, start, m, cap);
            bound(island, p, rate.kilogramsPerSecond() * time.seconds(CYCLE_TICKS));
            return rate;
        });
    }

    /**
     * The outlet law (the column's {@code outletPlan} form): the last cycle's credit over one cycle, the produced rate, times
     * {@code clamp(m_c / aim, 0, 2)} with {@code m_c} the account as of that credit and the aim one cycle's production
     * ({@link PortAccounts#outletRate}): at steady state each credit leaves flat over the next cycle, and an account the line
     * could not empty gives up to twice that until it has. Never above {@code cap}. With no credit in the log (a load's first
     * slices), the account over one cycle. The shared margin ({@link PortAccounts#TAKE_MARGIN}) stays under the whole account:
     * a certified island replays its interval's take each cycle, and a credit a rounding smaller would otherwise be overdrawn.
     */
    private double outletRate(UnitPorts.Port<N> p, long start, double m, double cap) {
        double cycle = time.seconds(CYCLE_TICKS);
        var credit = lastCredit(p, start);
        if (credit == null || !(credit.mass() > 0)) return Math.min(cap, PortAccounts.TAKE_MARGIN * m / cycle);
        double produced = credit.mass() / cycle, held = massAsOf(p.unit(), p.nozzle(), credit.end());
        // An account its line did not empty drains over two cycles at least, whatever the credits since (measured: the first full
        // cycle's 88.6 kg met an oil island that could not yet take pentane, its room shut the next take, the next credit was
        // 0.007 kg, and the law gave 0.003 kg/s on an open line). At steady state the account at a slice's start is at most one
        // credit, so m / 2C stays at or below half the law and never sets the rate.
        return Math.min(cap, PortAccounts.TAKE_MARGIN * Math.max(PortAccounts.outletRate(produced, held, produced * cycle, cap), m / (2 * cycle)));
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

    /** Books one node's transfer into its nozzle's account, logs it, and dates a wake for each reader whose plan it moves. */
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
        // The booking island's own move is what its plan gave: only the other readers are compared. Its plan's inputs move at the
        // cycle ({@link #moved}, {@link #compare}).
        if (readsMass(p.nozzle())) woken(p, mass(s.held().account().moles()), end, island);
    }

    // ---------------- the decisions ----------------

    /**
     * Outlet {@code p}'s readers compared with its account as its last cycle left it: a cycle that credited nothing books no
     * move ({@link #moved}), and a certified island would otherwise replay a plan whose account no longer refills until it
     * overdrew. {@code first}: whether one seen for the first time (a load) is compared too; else it is from its next cycle,
     * since the saving world had compared it at the same tick.
     */
    final void compare(UnitPorts.Port<N> p, boolean first) {
        long next = operation().nextCycle(p.unit());
        if (next == Long.MAX_VALUE) return;
        long last = next - CYCLE_TICKS;
        Long was = checked.put(p, last);
        if (was == null ? first : last > was) woken(p, massAsOf(p.unit(), p.nozzle(), last), last, 0);
    }

    @Override public void decide() {
        operation().decide();
        setsMoved();
        for (var p : List.copyOf(logs.keySet())) if (!p.nozzle().inlet()) compare(p, false);
        flushWakes();
        for (var p : logs.keySet()) prune(p);
        sweep();
        retire();
    }

    /** The dated wakes: each island acts on its new plan as of the wake's tick ({@link IslandCoordinator#movedAt}). */
    final void flushWakes() {
        coordinator.flushPortWakes();
    }

    /**
     * Drops the entries of {@code p}'s log no reader can ask for again: before its readers' lowest planned start and its unit's
     * next cycle, less the rate window.
     */
    final void prune(UnitPorts.Port<N> p) {
        var log = logs.get(p);
        if (log == null) return;
        long floor = operation().nextCycle(p.unit());
        boolean known = true;
        for (var n : readers(p.nozzle())) {
            Long island = owner.apply(kind.identity(p.unit(), n, true));
            if (island == null) continue;
            Long a = asked.get(island);
            if (a == null) {
                known = false;
                break;
            }
            floor = Math.min(floor, a);
        }
        if (known && floor != Long.MAX_VALUE) PortAccounts.keep(log, E::end, floor - RATE_TICKS - CYCLE_TICKS);
        while (log.size() > MOST_ENTRIES) log.removeFirst();
    }

    /** Once a cycle period: the islands gone leave what is kept by island. Whether it was due. */
    final boolean sweep() {
        long now = coordinator.now();
        if (now < nextSweep) return false;
        nextSweep = now + CYCLE_TICKS;
        swept(island -> !coordinator.islands.containsKey(island));
        return true;
    }

    void swept(java.util.function.Predicate<Long> gone) {
        asked.keySet().removeIf(gone);
    }

    /** A unit no longer registered as one leaves with its accounts and contents, booked as destroyed. */
    void retire() {
        for (long id : List.copyOf(ledger.all.get().keySet())) if (!kind.cut().test(topology.active().get(id))) remove(id);
    }

    void remove(long unit) {
        ledger.remove.accept(unit);
        logs.keySet().removeIf(p -> p.unit() == unit);
        checked.keySet().removeIf(p -> p.unit() == unit);
        operation().forget(unit);
    }
}
