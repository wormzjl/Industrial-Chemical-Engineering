package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.ConservativeTransport;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PortPlan;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import com.wormzjl.icheme.science.plant.port.PortAccounts;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.LongFunction;

/**
 * A trickle-bed reactor unit's line side (batch 2026-12-11-catalyst-trickle-bed, W2.2 to W2.4; CATALYST_REACTOR_PLAN.md 6 and
 * T10; the account machinery of {@link DesalterCut}). A reactor's vessel is no node of any island: each of its four nozzles ends
 * its line at one fixed boundary node ({@link UnitPorts}), compiled from the reactor's registration, with an account behind it:
 * <ul>
 * <li>FEED and HYDROGEN, inlets: a void at the outlet set plus the bed's pressure drop, whose valve takes what the line gives
 * (no flow set: the flow is set upstream, the pressure downstream, as in a plant), times its account's room;</li>
 * <li>QUENCH, an inlet: a void at the outlet set plus the drop below the first injecting distributor, whose valve takes the
 * sum of the distributors' flow sets, each within its valve's capacity, times its account's room;</li>
 * <li>EFFLUENT, the outlet: the cycle ({@link ReactorOperation}) credits its account; a generator at the outlet set gives it
 * into the downstream line, each cycle's credit flat over the next cycle.</li>
 * </ul>
 * The inlet ports' pressures move in steps of {@link #STEP} with a hysteresis of half a step (plan T10), each move a
 * registration revision.
 *
 * <p>An account's log keeps the masses booked into and out of it (state), for the readers that ask a mass as of an earlier
 * tick or a rate. A composition is read from the account itself: no island books past its unit's next cycle (a port island's
 * slices end at the cycle ticks, and a slice starts only once every cycle before it has run), so at a cycle every port island
 * stands at the cycle's tick, and an outlet's plan reads its account at its own slice's start, which only its own island and
 * the cycles before it have written. {@link #ahead()} counts a composition read that found a booking after its tick: 0 in a
 * sound run (the tests assert it).
 */
public final class ReactorCut implements IslandCoordinator.Ports {
    /** A valved nozzle of a reactor, in its accounts' order: its port class, which of that class, whether an inlet. */
    public enum Nozzle {
        FEED(PassiveNetwork.PhasePort.BULK, 0, true), HYDROGEN(PassiveNetwork.PhasePort.BULK, 1, true), QUENCH(PassiveNetwork.PhasePort.BULK, 2, true),
        EFFLUENT(PassiveNetwork.PhasePort.LIQUID, 0, false);
        public final PassiveNetwork.PhasePort port;
        public final int index;
        public final boolean inlet;

        Nozzle(PassiveNetwork.PhasePort port, int index, boolean inlet) {
            this.port = port;
            this.index = index;
            this.inlet = inlet;
        }

        /** The nozzle of the {@code index}-th declared port of class {@code port}, or null. */
        public static Nozzle of(PassiveNetwork.PhasePort port, int index) {
            for (var n : values()) if (n.port == port && n.index == index) return n;
            return null;
        }
    }

    /** A port pressure step, Pa: 0.2 bar (plan T10). */
    public static final double STEP = 2e4;
    /**
     * The most an inlet's valve with no flow set asks, kg/s: the desalter's crude valve's most ({@code MAX_FEED_RATE}). A target
     * above what the line carries leaves the valve fully open and the flow what the line gives.
     */
    static final double MOST_INTAKE = com.wormzjl.icheme.science.equipment.EquipmentShape.MAX_FEED_RATE;
    static final long RATE_TICKS = DesalterCut.RATE_TICKS;
    static final double TRACE_KG = DesalterCut.TRACE_KG;
    static final double DEADBAND = DesalterCut.DEADBAND;

    /** The compiled node of reactor {@code reactor}'s {@code nozzle}: its line's end ({@code far}). */
    public static long identity(long reactor, Nozzle nozzle, boolean far) {
        return UnitPorts.identity(reactor, nozzle.ordinal(), far);
    }

    /** A port node: its reactor and its nozzle; {@code far} always true for a unit's node. */
    public record Port(long reactor, Nozzle nozzle, boolean far) {
        /** Whether it gives into its line (the effluent's); else it takes from it (an inlet's). */
        public boolean generator() {
            return far != nozzle.inlet;
        }

        public PassiveNetwork.NodeKind kind() {
            return generator() ? PassiveNetwork.NodeKind.GENERATOR : PassiveNetwork.NodeKind.VOID;
        }

        public long id() {
            return identity(reactor, nozzle, far);
        }
    }

    /** The port node {@code node} names read as a reactor's, or null for a node that is no unit's port (the caller checks the unit is a reactor). */
    public static Port port(long node) {
        int slot = UnitPorts.slot(node);
        return slot >= 0 && slot < Nozzle.values().length ? new Port(UnitPorts.device(node), Nozzle.values()[slot], true) : null;
    }

    /** Whether {@code r} is a reactor unit: a vessel with reactor facts. */
    public static boolean cut(WorldTopologyLedger.Registration r) {
        return r != null && r.device().kind() == TopologyCompiler.Kind.RESERVOIR && r.spec().reactor() != null;
    }

    /** Whether unit {@code id} of {@code topology} is a reactor: registered as one, or holding a reactor unit's facts. */
    static boolean reactor(WorldTopologyLedger topology, long id) {
        return cut(topology.active().get(id)) || topology.reactor(id) != null;
    }

    /**
     * The pressure each port node of a reactor with {@code spec} stands at, Pa (plan T10): the effluent's generator at the
     * outlet set; the feed's and hydrogen's voids at the set plus the inlet step; the quench's at the set plus its step; the
     * ambient for every one while the reactor has no outlet set (it then takes nothing).
     */
    static double pressure(FluidDeviceSpec spec, Nozzle nozzle) {
        var x = spec.reactor();
        if (x == null || !(x.outletSet() > 0)) return DesalterCut.NO_SET;
        return switch (nozzle) {
            case EFFLUENT -> x.outletSet();
            case FEED, HYDROGEN -> x.outletSet() + x.inletStep();
            case QUENCH -> x.outletSet() + x.quenchStep();
        };
    }

    /**
     * The step a pressure drop {@code drop} stands at, Pa, from the step {@code held} in force (plan T10): {@code held} while the
     * drop lies within one step of it (the rounding's half step and a hysteresis of half a step), else the drop rounded to the
     * nearest step.
     */
    static double step(double drop, double held) {
        if (!(drop >= 0) || !Double.isFinite(drop)) return held;
        if (Math.abs(drop - held) <= STEP) return held;
        return Math.rint(drop / STEP) * STEP;
    }

    /**
     * The port nodes' states of every reactor unit among {@code records}, put in {@code stock} under their identities, as a
     * desalter's are ({@link DesalterCut#boundaries}): the ambient at the node's pressure at the elevation of its nozzle's cell.
     */
    static void boundaries(Collection<WorldTopologyLedger.Registration> records, Map<Long, PassiveNetwork.Reservoir> stock, FluidThermodynamics model) {
        for (var r : records) {
            if (!cut(r)) continue;
            var d = r.device();
            var seen = new EnumMap<PassiveNetwork.PhasePort, Integer>(PassiveNetwork.PhasePort.class);
            for (var port : d.ports()) {
                int index = seen.merge(port.port(), 1, Integer::sum) - 1;
                var nozzle = Nozzle.of(port.port(), index);
                if (nozzle == null) continue;
                var p = new Port(d.id(), nozzle, true);
                var state = com.wormzjl.icheme.science.fluid.network.NetworkReduction.ambient(model, pressure(r.spec(), nozzle));
                stock.put(p.id(), new PassiveNetwork.Reservoir(p.id(), port.cell().y(), state, p.kind()));
            }
        }
    }

    private final WorldTopologyLedger topology;
    private final IslandCoordinator coordinator;
    private final LongFunction<Long> owner;
    private final SimulationTime time;
    private final List<String> axis;
    private final double[] weights;
    private final TagModel tags;
    private final ReactorOperation operation;

    /** A booking at a nozzle (state): an arrival into its account or a gift out of it, by its mass; the saved state holds the same objects. */
    private static ReactorUnit.Entry entry(Key key, long start, long end, boolean arrival, double mass) {
        return new ReactorUnit.Entry(key.nozzle, start, end, arrival, mass);
    }

    private record Key(long reactor, Nozzle nozzle) {
    }

    private final Map<Key, ArrayDeque<ReactorUnit.Entry>> logs = new HashMap<>();
    private final Map<Key, Long> checked = new HashMap<>();
    /**
     * Each inlet port's temperature as its island last planned it, K (its node's state: the fluid arriving), read by a burn
     * (W3.5), which runs no flash. Not saved: a load reads none until the islands plan again.
     */
    private final Map<Key, Double> inletKelvin = new HashMap<>();
    /** Each island's latest slice start that read a reactor port: the floor its logs keep. */
    private final Map<Long, Long> asked = new HashMap<>();
    /** The tick the next look for retired reactors is due: once a cycle period, not at every decision (review W2R-05). */
    private long nextRetire = Long.MIN_VALUE;
    private final Set<Long> growth = new LinkedHashSet<>();
    private long overdrawn, returned, ahead;
    private final Map<Key, Double> clamped = new LinkedHashMap<>();

    public ReactorCut(WorldTopologyLedger topology, IslandCoordinator coordinator, LongFunction<Long> owner, FluidThermodynamics world) {
        this.topology = Objects.requireNonNull(topology);
        this.coordinator = Objects.requireNonNull(coordinator);
        this.owner = Objects.requireNonNull(owner);
        this.time = world.time();
        this.axis = List.copyOf(world.components());
        this.weights = world.molecularWeights();
        this.tags = world.tagModel();
        operation = new ReactorOperation(this, topology, coordinator, owner, world);
    }

    /** The unit cycles. */
    public ReactorOperation operation() {
        return operation;
    }

    /** Components given beyond what an account held: 0 in a sound run. */
    public long overdrawn() {
        return overdrawn;
    }

    /** Generator bookings that sent moles or solids back into their account. */
    public long returned() {
        return returned;
    }

    /** Composition reads that found a booking after their tick: 0 in a sound run (see the class's note). */
    public long ahead() {
        return ahead;
    }

    /** The moles the accounts' clamps at 0 made: 0 in a sound run. */
    public double clamped() {
        double sum = 0;
        for (double c : clamped.values()) sum += c;
        return sum;
    }

    private void clamp(Key key, double moles) {
        if (moles > 0) clamped.merge(key, moles, Double::sum);
    }

    // ---------------- reads ----------------

    private boolean tagged() {
        return tags.tagCount() > 0;
    }

    /**
     * Account {@code h}'s tags after {@code tag} arrived into it or was given from it: only the rows the move touches are
     * computed, on the account's own sparse rows (review W2R-04), with the dense arithmetic's rule (a gift clamps a row that is
     * no account at 0; a row of all zeros leaves). An untagged account takes its defaults first, as the dense path did.
     */
    private AccountTags movedTags(DesalterUnit.Held h, TagSet tag, boolean arrival) {
        if (h.tags() == null) {
            var kept = tagsOf(h);
            if (tag != null) kept = arrival ? kept.plus(tag) : less(kept, tag);
            return AccountTags.of(kept, null, tags);
        }
        if (tag == null) return h.tags();
        var rows = h.tags().byId();
        var accounts = tags.accounts();
        int n = tag.carriers();
        for (int q = 0; q < tag.tags(); q++) {
            boolean any = false;
            for (int c = 0; c < n && !any; c++) any = tag.get(q, c) != 0;
            if (!any) continue;
            String id = tags.tags().get(q).id();
            var row = rows.get(id);
            if (row == null) row = new double[n];
            boolean zero = true;
            for (int c = 0; c < n; c++) {
                double d = arrival ? row[c] + tag.get(q, c) : row[c] - tag.get(q, c);
                row[c] = arrival || accounts[q] ? d : Math.max(0, d);
                zero &= row[c] == 0;
            }
            if (zero) rows.remove(id);
            else rows.put(id, row);
        }
        return new AccountTags(rows);
    }

    private TagSet less(TagSet a, TagSet b) {
        return tags.set(tags.less(a.kg(), b.kg()));
    }

    private TagSet none() {
        return tags.set(new double[tags.tagCount()][axis.size()]);
    }

    private double mass(double[] moles) {
        return PortAccounts.mass(weights, moles);
    }

    ReactorUnit unit(long reactor) {
        var u = topology.reactor(reactor);
        if (u != null) return u;
        var r = topology.active().get(reactor);
        return ReactorUnit.empty(reactor, axis.size(), cut(r) ? r.spec().reactor().zones() : 1);
    }

    TagSet tagsOf(DesalterUnit.Held h) {
        return h.tags() == null ? tags.defaults(h.account().moles()) : AccountTags.onAxis(h.tags(), tags);
    }

    /** An account's contents: moles on the world list, energy, inert solids and tags on the world axis (null untagged). */
    record Held(double[] moles, double energy, SolidInventory solids, TagSet tags) {
    }

    private static double after(ReactorUnit.Entry e, long t) {
        return e.end() <= t ? 0 : e.start() >= t ? 1 : (e.end() - t) / (double) (e.end() - e.start());
    }

    /**
     * Account {@code nozzle} of {@code reactor} as a composition read at tick {@code t} sees it: the account itself (see the
     * class's note); a booking found after {@code t} is counted in {@link #ahead()} and logged.
     */
    Held held(long reactor, Nozzle nozzle, long t) {
        var key = new Key(reactor, nozzle);
        var log = logs.get(key);
        if (log != null) for (var e : log)
            if (e.end() > t) {
                ahead++;
                IChemE.LOGGER.error("reactor status=AHEAD unit={} nozzle={} read={} booked={}", reactor, nozzle, t, e.end());
                break;
            }
        var h = unit(reactor).held(nozzle);
        return new Held(h.account().moles(), h.account().energy(), h.solids(), tagged() ? tagsOf(h) : null);
    }

    /** Account {@code nozzle} of {@code reactor}'s mass as of tick {@code t}, kg: what it holds less what its log booked after {@code t}. */
    double massAsOf(long reactor, Nozzle nozzle, long t) {
        var key = new Key(reactor, nozzle);
        double m = mass(unit(reactor).held(nozzle).account().moles());
        var log = logs.get(key);
        if (log != null) for (var e : log) {
            double f = after(e, t);
            if (f == 0) continue;
            m += (e.arrival() ? -1 : 1) * f * e.mass();
        }
        return Math.max(0, m);
    }

    /** Account {@code key}'s arrival (or gift) rate as of {@code t}, kg/s, over the window before {@code t} (as {@link DesalterCut}'s). */
    private double rate(Key key, long t, boolean arrival) {
        var log = logs.get(key);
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
     * The room of account {@code nozzle} of {@code reactor} as of {@code t}, 0 to 1 ({@link DesalterCut#room}'s law): 1 while
     * it holds a trace; 0 while it holds more and nothing came or went over the window; else {@code clamp(2 − m / (r T), 0, 1)}.
     */
    double room(long reactor, Nozzle nozzle, long t, double slice) {
        var key = new Key(reactor, nozzle);
        double m = massAsOf(reactor, nozzle, t);
        if (!(m > TRACE_KG)) return 1;
        double r = Math.max(rate(key, t, false), rate(key, t, true));
        if (!(r > 0)) return 0;
        double span = time.seconds(ReactorOperation.CYCLE_TICKS) + Math.max(0, slice);
        return Math.max(0, Math.min(1, 2 - m / (r * span)));
    }

    private double room(long island, Key key, long t, double slice) {
        double m = massAsOf(key.reactor, key.nozzle, t);
        read(island, key, m);
        double room = room(key.reactor, key.nozzle, t, slice);
        double r = Math.max(rate(key, t, false), rate(key, t, true)), span = time.seconds(ReactorOperation.CYCLE_TICKS) + Math.max(0, slice);
        take(island, key, room < 1 || !(r > 0) ? 0 : Math.max(TRACE_KG, r * span));
        return room;
    }

    /** Account {@code key}'s arrival rate as of {@code t}, kg/s: what an inlet's line gave. */
    double arriving(long reactor, Nozzle nozzle, long t) {
        return rate(new Key(reactor, nozzle), t, true);
    }

    private ReactorUnit.Entry lastCredit(Key key, long t) {
        var log = logs.get(key);
        if (log == null) return null;
        ReactorUnit.Entry last = null;
        for (var e : log) if (e.arrival() && e.start() == e.end() && e.end() <= t) last = e;
        return last;
    }

    // ---------------- the cycle's bookings ----------------

    /**
     * Books a cycle's move at {@code tick} on account {@code nozzle} of {@code reactor}: an arrival (a credit to the effluent)
     * or a gift (a take from an inlet) of these moles, energy, inert solids and tags (null: none), as {@link DesalterCut#moved}.
     */
    void moved(long reactor, Nozzle nozzle, long tick, boolean arrival, double[] moles, double energy, SolidInventory solids, TagSet tag) {
        var key = new Key(reactor, nozzle);
        var u = unit(reactor);
        var h = u.held(nozzle);
        var held = h.account().moles().clone();
        double heldEnergy = h.account().energy();
        var stock = h.solids();
        double sign = arrival ? 1 : -1;
        var minted = new double[held.length];
        for (int i = 0; i < held.length; i++) {
            held[i] += sign * moles[i];
            if (held[i] < 0) {
                if (held[i] < -1e-12 * Math.max(1, moles[i])) {
                    overdrawn++;
                    IChemE.LOGGER.error("reactor status=OVERDRAWN unit={} nozzle={} component={} short={}", reactor, nozzle, i, -held[i]);
                }
                clamp(key, -held[i]);
                minted[i] -= held[i];
                held[i] = 0;
            }
        }
        topology.minted(minted);
        heldEnergy += sign * energy;
        stock = arrival ? stock.plus(solids) : stock.less(solids);
        topology.reactor(u.with(nozzle, new DesalterUnit.Held(new Account(held, heldEnergy), stock, tagged() ? movedTags(h, tag, arrival) : null)));
        logs.computeIfAbsent(key, k -> new ArrayDeque<>()).addLast(entry(key, tick, tick, arrival, mass(moles)));
        woken(key, mass(held), tick, 0);
    }

    /** Every island but {@code except} (0: none) whose last plan read {@code key} at a mass {@code now} moves past the deadband solves against it from {@code tick} (as {@link DesalterCut}'s). */
    private void woken(Key key, double now, long tick, long except) {
        var bounds = coordinator.portReaders(identity(key.reactor, key.nozzle, false));
        for (var read : coordinator.portReaders(identity(key.reactor, key.nozzle, true)).entrySet()) {
            long island = read.getKey();
            double was = read.getValue();
            Double bound = bounds.get(island);
            boolean moved = island != except && Math.abs(now - was) > DEADBAND * Math.max(now, was) + TRACE_KG;
            boolean bounded = bound != null && (key.nozzle.inlet ? now > bound : island != except && now < bound);
            if (moved || bounded) coordinator.portWake(island, tick);
        }
    }

    private void read(long island, Key key, double value) {
        coordinator.portRead(island, identity(key.reactor, key.nozzle, true), value);
    }

    private void take(long island, Key key, double kg) {
        coordinator.portRead(island, identity(key.reactor, key.nozzle, false), kg);
    }

    /** The read key of an inlet plan's set: its port identity with bit 62 flipped, which no port identity has. */
    private static long setKey(long reactor, Nozzle nozzle) {
        return identity(reactor, nozzle, true) ^ (1L << 62);
    }

    /** A control loop's planned quench set (W4.3): distributor {@code k}'s (from the top, from 0) flow, kg/s; NaN for none. */
    public interface Plans { double quench(long id, int k); }

    private static final Plans NO_PLANS = (id, k) -> Double.NaN;
    private Plans controlPlans = NO_PLANS;

    /** The control service's planned quench sets, read at each plan and cycle (as the desalter's). */
    public void controlPlans(Plans plans) { controlPlans = plans == null ? NO_PLANS : plans; }

    /**
     * {@code x} of reactor {@code id} with the control plans in force: a plan replaces its valve's stored set (a plan of 0 is a
     * plan; NaN is none). The facts keep the stored sets.
     */
    FluidDeviceSpec.Reactor planned(long id, FluidDeviceSpec.Reactor x) {
        double[] sets = x.quenchSets();
        boolean moved = false;
        for (int k = 0; k < sets.length; k++) {
            double p = controlPlans.quench(id, k);
            if (Double.isNaN(p) || Double.isInfinite(p)) continue;
            p = Math.max(0, p);
            if (p != sets[k]) {
                sets[k] = p;
                moved = true;
            }
        }
        return moved ? x.withSets(x.outletSet(), sets) : x;
    }

    /** A cycle's quench plan (its valves' sets or their control plans moved): each island whose plan read another set solves against the new one. */
    void replanned(long reactor, long tick) {
        var r = topology.active().get(reactor);
        if (r == null) return;
        double set = quenchPlan(reactor, r);
        for (var read : coordinator.portReaders(setKey(reactor, Nozzle.QUENCH)).entrySet())
            if (Math.abs(set - read.getValue()) > DEADBAND * Math.max(Math.abs(set), Math.abs(read.getValue()))) coordinator.portWake(read.getKey(), tick);
    }

    /** The logs the line side keeps of {@code reactor}'s accounts (the memory test's read). */
    List<Object> kept(long reactor) {
        var out = new ArrayList<Object>();
        for (var n : Nozzle.values()) {
            var log = logs.get(new Key(reactor, n));
            if (log != null) out.add(log);
        }
        return out;
    }

    /** The logs of {@code reactor}'s accounts as saved state. */
    List<ReactorUnit.Entry> logs(long reactor) {
        var out = new ArrayList<ReactorUnit.Entry>();
        for (var n : Nozzle.values()) {
            var log = logs.get(new Key(reactor, n));
            if (log == null) continue;
            out.addAll(log);
        }
        return out;
    }

    /** Inlet {@code nozzle}'s temperature as its island last planned it, K; NaN for none yet. */
    double inletKelvin(long reactor, Nozzle nozzle) {
        Double k = inletKelvin.get(new Key(reactor, nozzle));
        return k == null ? Double.NaN : k;
    }

    /** Restores {@code reactor}'s logs from saved state. */
    void restore(long reactor, List<ReactorUnit.Entry> saved) {
        for (var n : Nozzle.values()) logs.remove(new Key(reactor, n));
        for (var e : saved) logs.computeIfAbsent(new Key(reactor, e.nozzle()), k -> new ArrayDeque<>()).addLast(e);
    }

    // ---------------- the islands' ports ----------------

    /** The reactor port node {@code node} names, or null for a node that is no reactor's port. */
    private Port mine(long node) {
        var p = port(node);
        return p != null && reactor(topology, p.reactor) ? p : null;
    }

    @Override public boolean ready(long island, PassiveNetwork graph, long start) {
        boolean ready = true;
        for (var node : graph.reservoirs()) {
            var p = mine(node.id());
            if (p != null && !operation.cycledThrough(p.reactor, start)) ready = false;
        }
        return ready;
    }

    /** Every port island's slices end at its unit's cycle ticks (as a boiler's): an outlet's then plans on that cycle's credit. */
    @Override public long inputThrough(long island, PassiveNetwork graph, long committed) {
        long through = Long.MAX_VALUE;
        for (var node : graph.reservoirs()) {
            var p = mine(node.id());
            if (p != null) through = Math.min(through, ReactorOperation.cycleAfter(p.reactor, committed));
        }
        return through;
    }

    /** A certified port island replays to its reactor's next cycle and not past one that has not run (DesalterCut#replayThrough). */
    @Override public long replayThrough(long island, PassiveNetwork graph, long committed) {
        long through = Long.MAX_VALUE;
        for (var node : graph.reservoirs()) {
            var p = mine(node.id());
            if (p != null) {
                long next = operation.cycleDue(p.reactor);
                through = Math.min(through, next >= committed ? next : ReactorOperation.cycleAfter(p.reactor, committed));
            }
        }
        return through;
    }

    /** After unit {@code reactor}'s cycle, each of its port islands is re-weighed: its replay may now reach the next cycle. */
    void reweigh(long reactor) {
        for (var n : Nozzle.values()) {
            Long island = owner.apply(identity(reactor, n, true));
            if (island != null && coordinator.certified(island)) coordinator.reconsiderShaftInput(island);
        }
    }

    @Override public Map<Long, PortPlan> plans(long island, PassiveNetwork graph, IslandClock.Slice slice) {
        Map<Long, PortPlan> plans = null;
        for (var node : graph.reservoirs()) {
            var p = mine(node.id());
            if (p == null) continue;
            asked.merge(island, slice.startTick(), Math::max);
            var plan = plan(island, node, p, topology.active().get(p.reactor), slice);
            if (plan != null) {
                if (plans == null) plans = new HashMap<>();
                plans.put(node.id(), plan);
            }
        }
        return plans == null ? Map.of() : plans;
    }

    /** Reactor {@code id}'s quench port's set, kg/s, its control plans in force ({@link #quenchPlan(FluidDeviceSpec.Reactor)}). */
    double quenchPlan(long id, WorldTopologyLedger.Registration r) {
        return cut(r) ? quenchPlan(planned(id, r.spec().reactor())) : 0;
    }

    /** The quench port's set, kg/s: the sum of each injecting distributor's flow set within its valve's capacity; 0 with no outlet set. */
    static double quenchPlan(FluidDeviceSpec.Reactor x) {
        if (!(x.outletSet() > 0)) return 0;
        double sum = 0;
        var sets = x.quenchSets();
        var valves = x.valveCapacities();
        for (int k = 0; k < sets.length; k++) if (x.injects(k)) sum += Math.min(sets[k], valves[k]);
        return sum;
    }

    private PortPlan plan(long island, PassiveNetwork.Reservoir node, Port p, WorldTopologyLedger.Registration r, IslandClock.Slice slice) {
        long s = slice.startTick();
        long d = p.reactor;
        double dt = slice.seconds(time);
        operation.unit(d);
        if (!p.generator()) {
            double target = 0;
            if (cut(r) && r.spec().reactor().outletSet() > 0) {
                var key = new Key(d, p.nozzle);
                double room = room(island, key, s, dt);
                if (p.nozzle == Nozzle.QUENCH) {
                    double set = quenchPlan(d, r);
                    coordinator.portRead(island, setKey(d, Nozzle.QUENCH), set);
                    target = set * room;
                } else target = room >= 1 ? MOST_INTAKE : room * rate(key, s, true);
            }
            return new PortPlan(node.id(), node.id(), Double.isFinite(target) ? Math.max(0, target) : 0, 0, null);
        }
        if (!cut(r)) return PortAccounts.idle(node, node.id());
        return give(island, node, new Key(d, p.nozzle), s, dt);
    }

    /** The effluent's plan: its account at its composition and energy per mole, at the outlet law ({@link DesalterCut}'s form), never more than it holds over the slice. */
    private PortPlan give(long island, PassiveNetwork.Reservoir node, Key key, long s, double dt) {
        var held = held(key.reactor, key.nozzle, s);
        double total = 0;
        for (double n : held.moles) total += n;
        double m = mass(held.moles);
        read(island, key, m);
        take(island, key, 0);
        if (!(m > TRACE_KG) || !(total > 0) || !(dt > 0)) return PortAccounts.idle(node, node.id());
        var model = coordinator.model(island);
        var mine = PortAccounts.onIsland(model, axis, held.moles);
        if (mine == null) {
            growth.add(key.reactor);
            return PortAccounts.idle(node, node.id());
        }
        double cap = m / dt * PortAccounts.TAKE_MARGIN, rate = outletRate(key, s, m, cap);
        take(island, key, rate * time.seconds(ReactorOperation.CYCLE_TICKS));
        var planned = held.tags == null ? null : PortAccounts.tagsOnIsland(model.components(), axis, held.tags, model.tagModel());
        double h = held.energy / total;
        return new PortPlan(node.id(), node.id(), rate, node.state().temperature(), mine, held.solids, Double.isFinite(h) ? h : Double.NaN, planned, rate);
    }

    /** The outlet law of {@link DesalterCut} (the column's {@code outletPlan} form). */
    private double outletRate(Key key, long s, double m, double cap) {
        double cycle = time.seconds(ReactorOperation.CYCLE_TICKS);
        var credit = lastCredit(key, s);
        if (credit == null || !(credit.mass() > 0)) return Math.min(cap, PortAccounts.TAKE_MARGIN * m / cycle);
        double produced = credit.mass() / cycle, held = massAsOf(key.reactor, key.nozzle, credit.end());
        return Math.min(cap, PortAccounts.TAKE_MARGIN * Math.max(PortAccounts.outletRate(produced, held, produced * cycle, cap), m / (2 * cycle)));
    }

    /** Queues the growth of the effluent's island where its list lacks a compound the unit's effluent account holds (a cycle's call). */
    void growOutlets(long reactor) {
        var u = topology.reactor(reactor);
        if (u == null || growth.contains(reactor)) return;
        Long island = owner.apply(identity(reactor, Nozzle.EFFLUENT, true));
        if (island == null) return;
        var list = coordinator.model(island).components();
        for (var h : u.holdings()) {
            var m = h.account().moles();
            for (int i = 0; i < m.length; i++)
                if (m[i] > 0 && !list.contains(axis.get(i))) {
                    growth.add(reactor);
                    return;
                }
        }
    }

    /** Queues, through {@code submit}, an edit of every reactor whose accounts hold a compound its effluent's island does not carry. */
    public void grow(Consumer<List<WorldTopologyLedger.Edit>> submit) {
        if (growth.isEmpty()) return;
        var waiting = List.copyOf(growth);
        growth.clear();
        for (long device : waiting) {
            var r = topology.latest().get(device);
            if (r == null || topology.pending(device)) continue;
            submit.accept(List.of(new WorldTopologyLedger.Edit(device, new WorldTopologyLedger.Registration(r.device(), r.spec(), Math.addExact(r.revision(), 1)))));
        }
    }

    /**
     * The compounds port node {@code node} may give, for its island's list: those its reactor's accounts hold (what enters may
     * leave by the effluent, and what the bed makes is first booked there). For a unit the caller knows is a reactor.
     */
    public Set<String> compoundsOf(long node) {
        var p = port(node);
        if (p == null || !p.generator()) return Set.of();
        var u = topology.reactor(p.reactor);
        return u == null ? new TreeSet<>(products(axis)) : delivers(u, axis);
    }

    /** The compounds a bed makes whatever it is fed ({@link ReactorOperation#PRODUCTS}) that list {@code axis} carries. */
    static List<String> products(List<String> axis) {
        return ReactorOperation.PRODUCTS.stream().filter(axis::contains).toList();
    }

    /** What unit {@code u}'s effluent may deliver: the compounds its accounts hold (on {@code axis}) and the {@link #products}. */
    static Set<String> delivers(ReactorUnit u, List<String> axis) {
        var found = new TreeSet<>(products(axis));
        for (var h : u.holdings()) {
            var held = h.account().moles();
            for (int i = 0; i < held.length && i < axis.size(); i++) if (held[i] > 0) found.add(axis.get(i));
        }
        return found;
    }

    /** What the island's port nodes took and gave over {@code start} to {@code end}: an arrival into an account, a gift out of it. */
    @Override public void booked(long island, PassiveNetwork graph, long start, long end, PassiveIntervalSolver.Result result) {
        if (end <= start) return;
        boolean holds = false;
        for (var node : graph.reservoirs())
            if (mine(node.id()) != null) {
                holds = true;
                break;
            }
        if (!holds) return;
        Map<Long, double[]> moles = null;
        Map<Long, Double> energy = null;
        Map<Long, SolidInventory[]> solids = null;
        var own = coordinator.model(island).components();
        for (var b : result.boundaries()) {
            if (b.kind() != ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE || mine(b.nodeId()) == null) continue;
            if (moles == null) {
                moles = new TreeMap<>();
                energy = new HashMap<>();
                solids = new HashMap<>();
            }
            var sum = moles.computeIfAbsent(b.nodeId(), id -> new double[axis.size()]);
            var n = PortAccounts.onWorld(island, own, axis, b.moles());
            for (int i = 0; i < n.length; i++) sum[i] += n[i];
            energy.merge(b.nodeId(), b.totalEnergyJoule(), Double::sum);
            PortAccounts.solids(solids, b);
        }
        if (moles == null) return;
        arriving(graph, moles.keySet());
        Map<Long, TagSet[]> moved = tagged() ? PortAccounts.tagsMoved(island, own, axis, tags, result, moles) : Map.of();
        for (var e : moles.entrySet()) credit(island, mine(e.getKey()), e.getValue(), energy.get(e.getKey()), solids.get(e.getKey()), moved.get(e.getKey()), start, end);
        operation.booked();
    }

    /**
     * Each inlet port's arriving temperature, read where the island's interval left it: the state of the node at the far end
     * of the pipe that reaches the port (the port node's own state is a stand-in). A port with no such node keeps its last.
     */
    private void arriving(PassiveNetwork graph, java.util.Set<Long> booked) {
        var nodes = graph.reservoirs();
        for (int k = 0; k < nodes.size(); k++) {
            var port = nodes.get(k);
            if (!booked.contains(port.id())) continue;
            var p = mine(port.id());
            if (p == null || p.generator()) continue;
            for (var pipe : graph.pipes()) {
                int far = pipe.first() == k ? pipe.second() : pipe.second() == k ? pipe.first() : -1;
                if (far < 0) continue;
                double kelvin = nodes.get(far).state().temperature();
                if (Double.isFinite(kelvin) && kelvin > 0) inletKelvin.put(new Key(p.reactor, p.nozzle), kelvin);
                break;
            }
        }
    }

    /** Books one node's transfer into its nozzle's account, logs its mass, and dates a wake for each reader whose plan it moves. */
    private void credit(long island, Port p, double[] n, double joule, SolidInventory[] solid, TagSet[] tag, long start, long end) {
        var key = new Key(p.reactor, p.nozzle);
        var u = unit(p.reactor);
        var h = u.held(p.nozzle);
        var held = h.account().moles();
        double energy = h.account().energy();
        var stock = h.solids();
        var kept = tagged() ? tagsOf(h) : null;
        var entries = new ArrayList<ReactorUnit.Entry>(2);
        if (!p.generator()) {
            var arrived = new double[n.length];
            double back = 0;
            for (int i = 0; i < n.length; i++) {
                arrived[i] = Math.max(0, -n[i]);
                back += Math.max(0, n[i]);
            }
            if (back > 1e-12 || !solid[0].empty()) IChemE.LOGGER.error("reactor status=REVERSED unit={} nozzle={} side=void mol={} solidsKg={}", p.reactor, p.nozzle, back, solid[0].massKg());
            if (back > 0) topology.minted(PortAccounts.back(n));
            var melted = PortAccounts.melt(solid[1], axis, weights, arrived);
            double came = -joule + melted.energy();
            var inert = melted.inert();
            var taken = kept == null ? null : PortAccounts.arrived(tags, tag, axis.size());
            for (int i = 0; i < held.length; i++) held[i] += arrived[i];
            energy += came;
            stock = stock.plus(inert);
            if (kept != null) kept = kept.plus(taken);
            entries.add(entry(key, start, end, true, mass(arrived)));
        } else {
            var minted = new double[n.length];
            var gift = PortAccounts.give(held, energy, kept, stock, n, joule, solid, tag == null ? null : tag[0], tag == null ? null : tag[1], tags, axis, weights, (i, was, g) -> {
                overdrawn++;
                IChemE.LOGGER.error("reactor status=OVERDRAWN unit={} nozzle={} component={} held={} given={}", p.reactor, p.nozzle, i, was, g);
            }, minted);
            clamp(key, gift.clamped());
            topology.minted(minted);
            if (gift.back() > 1e-12 || !gift.returnedSolids().empty()) {
                returned++;
                IChemE.LOGGER.warn("reactor status=RETURNED unit={} nozzle={} side=generator mol={}", p.reactor, p.nozzle, gift.back());
            }
            energy = gift.energy();
            kept = gift.tags();
            stock = gift.stock();
            entries.add(entry(key, start, end, false, mass(gift.given())));
            if (gift.returnedAny()) entries.add(entry(key, start, end, true, mass(gift.returned())));
        }
        topology.reactor(u.with(p.nozzle, new DesalterUnit.Held(new Account(held, energy), stock, kept == null ? null : AccountTags.of(kept, h.tags(), tags))));
        logs.computeIfAbsent(key, k -> new ArrayDeque<>()).addAll(entries);
        // The saved state's logs follow every booking, as the desalter's (DesalterCut#credit).
        var v = unit(p.reactor);
        var st = v.state();
        if (st != null) topology.reactor(v.withState(new ReactorUnit.State(st.nextCycle(), st.inForce(), st.pending(), st.lastAsked(), logs(p.reactor))));
        woken(key, mass(held), end, island);
    }

    /**
     * After unit {@code reactor}'s cycle: its effluent account's readers compared with the account as the cycle left it (as
     * {@link DesalterCut}'s), and its logs pruned. Called once a cycle for that unit only, so a decision scans no unit (review
     * W2R-05).
     */
    void cycled(long reactor) {
        var key = new Key(reactor, Nozzle.EFFLUENT);
        long next = operation.nextCycle(reactor);
        if (next != Long.MAX_VALUE) {
            long last = next - ReactorOperation.CYCLE_TICKS;
            Long was = checked.put(key, last);
            if (was == null || last > was) woken(key, massAsOf(reactor, Nozzle.EFFLUENT, last), last, 0);
        }
        for (var n : Nozzle.values()) prune(new Key(reactor, n));
    }

    @Override public void decide() {
        operation.decide();
        flushWakes();
        retire();
    }

    /** The dated wakes: each island acts on its new plan as of the wake's tick. */
    void flushWakes() {
        coordinator.flushPortWakes();
    }

    /** Drops the entries of {@code key}'s log no reader can ask for again (as {@link DesalterCut}'s). */
    private void prune(Key key) {
        var log = logs.get(key);
        if (log == null) return;
        long floor = operation.nextCycle(key.reactor);
        boolean known = true;
        Long island = owner.apply(identity(key.reactor, key.nozzle, true));
        if (island != null) {
            Long a = asked.get(island);
            if (a == null) known = false;
            else floor = Math.min(floor, a);
        }
        if (known && floor != Long.MAX_VALUE) PortAccounts.keep(log, ReactorUnit.Entry::end, floor - RATE_TICKS - ReactorOperation.CYCLE_TICKS);
        while (log.size() > 4096) log.removeFirst();
    }

    /**
     * A reactor no longer registered as a unit leaves with its accounts, booked as destroyed; looked for once a cycle period
     * (a removed unit has no registration, so it neither cycles nor plans meanwhile). One that stands keeps its zones on its
     * registration's layout ({@link ReactorOperation#fit}), with a line or none. The islands gone leave the slice floors.
     */
    private void retire() {
        long now = coordinator.now();
        if (now < nextRetire) return;
        nextRetire = now + ReactorOperation.CYCLE_TICKS;
        asked.keySet().removeIf(island -> !coordinator.islands.containsKey(island));
        if (topology.reactors().isEmpty()) return;
        for (long id : List.copyOf(topology.reactors().keySet())) {
            var registration = topology.active().get(id);
            if (cut(registration)) operation.fit(id, registration.spec().reactor());
            else {
                // a removed structure dropped its catalyst as items first; what a held reactor's drop takes with it is named (review FR-13)
                double kg = 0;
                for (var zone : topology.reactor(id).zones()) kg += zone.catalystKilograms();
                if (kg > 0) com.wormzjl.icheme.IChemE.LOGGER.info("reactor status=REMOVED unit={} catalyst_kg={}", id, kg);
                topology.removeReactor(id);
                logs.keySet().removeIf(k -> k.reactor == id);
                checked.keySet().removeIf(k -> k.reactor == id);
                inletKelvin.keySet().removeIf(k -> k.reactor == id);
                operation.forget(id);
            }
        }
    }
}
