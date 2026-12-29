package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.reactor.BedTable;
import java.util.*;
import java.util.function.LongFunction;

/**
 * A trickle-bed reactor unit's line side (its accounts, their logs and their plans are {@link LoggedUnitCut}'s). A reactor's vessel is no node of any island: each of its four nozzles ends
 * its line at one fixed boundary node ({@link UnitPorts}), compiled from the reactor's registration, with an account behind it:
 * <ul>
 * <li>FEED and HYDROGEN, inlets: a void at the outlet set plus the bed's pressure drop, whose valve takes what the line gives
 * (no flow set: the flow is set upstream, the pressure downstream, as in a plant), times its account's room;</li>
 * <li>QUENCH, an inlet: a void at the outlet set plus the drop below the first injecting distributor, whose valve takes the
 * sum of the distributors' flow sets, each within its valve's capacity, times its account's room;</li>
 * <li>EFFLUENT, the outlet: the cycle ({@link ReactorOperation}) credits its account; a generator at the outlet set gives it
 * into the downstream line, each cycle's credit flat over the next cycle, in the order they were made.</li>
 * </ul>
 * The inlet ports' pressures follow the bed's drop together, when one of them is off by more than {@link #STEP}
 * ({@link #inletPressure}), given to their nodes with the slice's plan ({@link PortPlan#pressure}): no pipe is touched and no
 * island is compiled. The drop a port stands at is the island's state, its node's pressure over the outlet set; a compile starts
 * at the registration's.
 *
 * <p>An account's log keeps the masses booked into and out of it (state), for the readers that ask a mass as of an earlier
 * tick or a rate. A composition is read from the account itself: no island books past its unit's next cycle (a port island's
 * slices end at the cycle ticks, and a slice starts only once every cycle before it has run), so at a cycle every port island
 * stands at the cycle's tick, and an outlet's plan reads its account at its own slice's start, which only its own island and
 * the cycles before it have written. {@link #ahead()} counts a composition read that found a booking after its tick: 0 in a
 * sound run (the tests assert it).
 */
public final class ReactorCut extends LoggedUnitCut<ReactorCut.Nozzle, ReactorUnit.Entry, ReactorUnit> {
    /** A valved nozzle of a reactor, in its accounts' order: its port class, which of that class, whether an inlet. */
    public enum Nozzle implements UnitPorts.Nozzle {
        FEED(PassiveNetwork.PhasePort.BULK, 0, true), HYDROGEN(PassiveNetwork.PhasePort.BULK, 1, true), QUENCH(PassiveNetwork.PhasePort.BULK, 2, true),
        EFFLUENT(PassiveNetwork.PhasePort.LIQUID, 0, false);
        private final UnitPorts.Place place;

        Nozzle(PassiveNetwork.PhasePort port, int index, boolean inlet) {
            place = new UnitPorts.Place(port, index, inlet);
        }

        @Override public UnitPorts.Place place() {
            return place;
        }

        /** The nozzle of the {@code index}-th declared port of class {@code port}, or null. */
        public static Nozzle of(PassiveNetwork.PhasePort port, int index) {
            return UnitPorts.of(values(), port, index);
        }
    }

    /** How far a port's pressure may stand off its drop before the inlets move, Pa: 0.2 bar. */
    public static final double STEP = 2e4;
    /** Two pressures this near are one, Pa. */
    private static final double SAME = .5;
    /**
     * The most an inlet's valve with no flow set asks, kg/s: the desalter's crude valve's most ({@code MAX_FEED_RATE}). A target
     * above what the line carries leaves the valve fully open and the flow what the line gives.
     */
    static final double MOST_INTAKE = EquipmentShape.MAX_FEED_RATE;
    static final UnitPorts.Kind<Nozzle> KIND = new UnitPorts.Kind<>("reactor", List.of(Nozzle.values()), ReactorCut::cut, ReactorCut::pressure, null);

    /** The compiled node of reactor {@code reactor}'s {@code nozzle}: its line's end ({@code far}). */
    public static long identity(long reactor, Nozzle nozzle, boolean far) {
        return KIND.identity(reactor, nozzle, far);
    }

    /** The port node of reactor {@code reactor}'s {@code nozzle}. */
    public static UnitPorts.Port<Nozzle> port(long reactor, Nozzle nozzle) {
        return KIND.port(reactor, nozzle);
    }

    /** The port node {@code node} names read as a reactor's, or null for a node that is no unit's port (the caller checks the unit is a reactor). */
    public static UnitPorts.Port<Nozzle> port(long node) {
        return KIND.port(node);
    }

    /** Whether {@code r} is a reactor unit: a vessel with reactor facts. */
    public static boolean cut(WorldTopologyLedger.Registration r) {
        return facts(r) != null;
    }

    /** The reactor facts of {@code r} where it is a reactor unit, else null. */
    public static FluidDeviceSpec.@org.jetbrains.annotations.Nullable Reactor facts(@org.jetbrains.annotations.Nullable WorldTopologyLedger.Registration r) {
        return r != null && r.device().kind() == TopologyCompiler.Kind.RESERVOIR ? r.spec().reactor() : null;
    }

    /** Whether unit {@code id} of {@code topology} is a reactor: registered as one, or holding a reactor unit's facts. */
    static boolean reactor(WorldTopologyLedger topology, long id) {
        return cut(topology.active().get(id)) || topology.reactor(id) != null;
    }

    /**
     * The pressure each port node of a reactor with {@code spec} stands at, Pa: the effluent's generator at the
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

    /** The port nodes' states of every reactor unit among {@code records} ({@link UnitPorts.Kind#boundaries}). */
    static void boundaries(Collection<WorldTopologyLedger.Registration> records, Map<Long, PassiveNetwork.Reservoir> stock, FluidThermodynamics model) {
        KIND.boundaries(records, stock, model);
    }

    private final ReactorOperation operation;
    /**
     * Each inlet port's temperature as its island last planned it, K (its node's state: the fluid arriving), read by a cycle on
     * gas alone, which runs no flash. Not saved: a load reads none until the islands plan again.
     */
    private final Map<UnitPorts.Port<Nozzle>, Double> inletKelvin = new HashMap<>();
    private long ahead;

    public ReactorCut(WorldTopologyLedger topology, IslandCoordinator coordinator, LongFunction<Long> owner, FluidThermodynamics world) {
        super(KIND, new Ledger<ReactorUnit>(topology::reactor, topology::reactor, topology::reactors, topology::removeReactor), topology, coordinator, owner, world);
        operation = new ReactorOperation(this, topology, coordinator, owner, world);
    }

    /** The unit cycles. */
    @Override public ReactorOperation operation() {
        return operation;
    }

    /** Composition reads that found a booking after their tick: 0 in a sound run (see the class's note). */
    public long ahead() {
        return ahead;
    }

    // ---------------- the unit ----------------

    @Override boolean holds(long unit) {
        return reactor(topology, unit);
    }

    @Override ReactorUnit empty(long unit) {
        var x = facts(topology.active().get(unit));
        return ReactorUnit.empty(unit, axis.size(), x == null ? 1 : x.zones());
    }

    /** The log keeps masses, for the readers that ask a mass as of an earlier tick or a rate; and the last cycle's credit to the effluent whole, for the credits leave in their order. */
    @Override ReactorUnit.Entry entry(Nozzle nozzle, long start, long end, boolean arrival, Contents c) {
        if (nozzle != Nozzle.EFFLUENT || !arrival) return new ReactorUnit.Entry(nozzle, start, end, arrival, mass(c.moles()));
        return new ReactorUnit.Entry(nozzle, start, end, true, mass(c.moles()), c.moles(), c.energy(), c.solids(), c.tags() == null ? null : AccountTags.of(c.tags(), null, tags));
    }

    /** A mass alone: a reactor keeps its newest product whole, 5 kB with its tags, no more. */
    @Override ReactorUnit.Entry older(ReactorUnit.Entry e) {
        return e.moles() == null ? e : new ReactorUnit.Entry(e.nozzle(), e.start(), e.end(), e.arrival(), e.mass());
    }

    /** The compounds a bed makes whatever it is fed. */
    @Override Collection<String> always() {
        return products(axis);
    }

    /** The compounds a bed makes whatever it is fed ({@link BedTable#COMPOUNDS}) that list {@code axis} carries. */
    static List<String> products(List<String> axis) {
        return BedTable.COMPOUNDS.stream().filter(axis::contains).toList();
    }

    /** What unit {@code u}'s effluent may deliver: the compounds its accounts hold (on {@code axis}) and the {@link #products}. */
    static Set<String> delivers(ReactorUnit u, List<String> axis) {
        return delivers(products(axis), u.holdings(), axis);
    }

    // ---------------- reads ----------------

    /**
     * Account {@code nozzle} of {@code reactor} as a composition read at tick {@code t} sees it: the account itself (see the
     * class's note); a booking found after {@code t} is counted in {@link #ahead()} and logged.
     */
    @Override Contents asOf(long reactor, Nozzle nozzle, long t) {
        var log = log(reactor, nozzle);
        if (log != null) for (var e : log)
            if (e.end() > t) {
                ahead++;
                IChemE.LOGGER.error("reactor status=AHEAD unit={} nozzle={} read={} booked={}", reactor, nozzle, t, e.end());
                break;
            }
        return contents(unit(reactor).held(nozzle));
    }

    /** Account {@code nozzle} of {@code reactor}'s mass as of tick {@code t}, kg: what it holds less what its log booked after {@code t}. */
    @Override double massAsOf(long reactor, Nozzle nozzle, long t) {
        double m = mass(unit(reactor).held(nozzle).account().moles());
        var log = log(reactor, nozzle);
        if (log != null) for (var e : log) {
            double f = after(e, t);
            if (f != 0) m += (e.arrival() ? -1 : 1) * f * e.mass();
        }
        return Math.max(0, m);
    }

    /** The logs the line side keeps of {@code reactor}'s accounts (the memory test's read). */
    List<Object> kept(long reactor) {
        var out = new ArrayList<Object>();
        for (var n : Nozzle.values()) {
            var log = log(reactor, n);
            if (log != null) out.add(log);
        }
        return out;
    }

    /** Inlet {@code nozzle}'s temperature as its island last planned it, K; NaN for none yet. */
    double inletKelvin(long reactor, Nozzle nozzle) {
        Double k = inletKelvin.get(port(reactor, nozzle));
        return k == null ? Double.NaN : k;
    }

    // ---------------- the quench sets ----------------

    /** A control loop's planned quench set: distributor {@code k}'s (from the top, from 0) flow, kg/s; NaN for none. */
    public interface Plans { double quench(long id, int k); }

    private static final Plans NO_PLANS = (id, k) -> Double.NaN;
    private Plans controlPlans = NO_PLANS;

    /** The control service's planned quench sets, read at each plan and cycle (as the desalter's). */
    public void controlPlans(Plans plans) { controlPlans = plans == null ? NO_PLANS : plans; }

    /** The flow set a control plan holds distributor {@code k}'s (from the top, from 0) valve of reactor {@code id} at, kg/s (0 at least); NaN for no plan. */
    double held(long id, int k) {
        double p = controlPlans.quench(id, k);
        return Double.isFinite(p) ? Math.max(0, p) : Double.NaN;
    }

    /**
     * {@code x} of reactor {@code id} with the control plans in force: a plan replaces its valve's stored set (a plan of 0 is a
     * plan; NaN is none). The facts keep the stored sets.
     */
    FluidDeviceSpec.Reactor planned(long id, FluidDeviceSpec.Reactor x) {
        double[] sets = x.quenchSets();
        boolean moved = false;
        for (int k = 0; k < sets.length; k++) {
            double p = held(id, k);
            if (!Double.isNaN(p) && p != sets[k]) {
                sets[k] = p;
                moved = true;
            }
        }
        return moved ? x.withSets(x.outletSet(), sets) : x;
    }

    /** Reactor {@code id}'s quench port's set, kg/s, its control plans in force ({@link #quenchPlan(FluidDeviceSpec.Reactor)}). */
    double quenchPlan(long id, WorldTopologyLedger.Registration r) {
        var x = facts(r);
        return x == null ? 0 : quenchPlan(planned(id, x));
    }

    /** The quench port's set, kg/s: the sum of each injecting distributor's flow set within its valve's capacity; 0 with no outlet set. */
    static double quenchPlan(FluidDeviceSpec.Reactor x) {
        if (!(x.outletSet() > 0)) return 0;
        double sum = 0;
        for (double set : x.quenchAtSets()) sum += set;
        return sum;
    }

    // ---------------- the islands' ports ----------------

    /**
     * The outlet set plus the drop between the port and the outlet, once any inlet of the reactor stands off its own by more than
     * {@link #STEP}; until then where it stands. All inlets move by one cycle's table, so the quench, which enters below the first
     * bed, never stands above the feed. While each port kept a step of its own, the quench's could stay a step up where the feed's
     * had come down, and the quench ended for good (fault 52 of batch 2026-12-23-test-world-hydroprocessing).
     *
     * <p>The ports are of several islands, planned one after the other on the same cycle. One that has moved already stands at
     * its drop, which tells the others to follow, so the order of the plans changes nothing.
     */
    @Override double inletPressure(UnitPorts.Port<Nozzle> p, WorldTopologyLedger.Registration r, PassiveNetwork.Reservoir node) {
        var x = facts(r);
        if (x == null || !(x.outletSet() > 0)) return Double.NaN;
        double own = standing(p, x), stands = node.state().pressure();
        if (!Double.isFinite(own) || Math.abs(stands - own) <= SAME) return Double.NaN;
        // One that took nothing stands at the outlet set at once: a step's worth of drop left on it shuts a line that has no more to give.
        boolean move = Math.abs(stands - own) > STEP || own == x.outletSet();
        for (var n : Nozzle.values()) {
            if (move) break;
            if (n == Nozzle.EFFLUENT || n == p.nozzle()) continue;
            var other = portOf(p.unit(), n);
            double drop = standing(other, x), at = pressure(other);
            // A quench no distributor injects has no drop and stands at the outlet set for ever: it says nothing.
            if (!(drop > x.outletSet()) || !Double.isFinite(at)) continue;
            double off = Math.abs(at - drop);
            move = off > STEP || off <= SAME;
        }
        return move ? own : Double.NaN;
    }

    /** The pressure inlet {@code p} stands at by the table in force, Pa: the outlet set plus its drop; NaN with no table. */
    private double standing(UnitPorts.Port<Nozzle> p, FluidDeviceSpec.Reactor x) {
        double drop = operation.drop(p.unit(), p.nozzle() == Nozzle.QUENCH, x);
        return drop >= 0 ? x.outletSet() + drop : Double.NaN;
    }

    /** The pressure port {@code p}'s node stands at in its island, Pa; NaN where no island holds it. */
    private double pressure(UnitPorts.Port<Nozzle> p) {
        Long owner = this.owner.apply(p.id());
        var island = owner == null ? null : coordinator.islands.get(owner);
        if (island != null) for (var node : island.graph.reservoirs()) if (node.id() == p.id()) return node.state().pressure();
        return Double.NaN;
    }

    /** The quench's sets, or what the line gives, times the account's room; an account whose room closes takes what it took. */
    @Override double intake(UnitPorts.Port<Nozzle> p, WorldTopologyLedger.Registration r, long cycle) {
        var x = facts(r);
        if (x == null || !(x.outletSet() > 0)) return 0;
        double room = room(p.unit(), p.nozzle(), cycle);
        if (p.nozzle() == Nozzle.QUENCH) return quenchPlan(p.unit(), r) * room;
        return room >= 1 ? MOST_INTAKE : room * rate(p, cycle, true);
    }

    /**
     * Each inlet port's arriving temperature, read where the island's interval left it: the state of the node at the far end
     * of the pipe that reaches the port (the port node's own state is a stand-in). A port with no such node keeps its last.
     */
    @Override void arriving(PassiveNetwork graph, List<Transfer> moved) {
        var nodes = graph.reservoirs();
        for (int k = 0; k < nodes.size(); k++) {
            long id = nodes.get(k).id();
            if (moved.stream().noneMatch(t -> t.node() == id)) continue;
            var p = mine(id);
            if (p == null || p.generator()) continue;
            for (var pipe : graph.pipes()) {
                int far = pipe.first() == k ? pipe.second() : pipe.second() == k ? pipe.first() : -1;
                if (far < 0) continue;
                double kelvin = nodes.get(far).state().temperature();
                if (Double.isFinite(kelvin) && kelvin > 0) inletKelvin.put(p, kelvin);
                break;
            }
        }
    }

    // ---------------- the decisions ----------------

    /** The next decision at or after which gone reactors are looked for. */
    private long nextLook = Long.MIN_VALUE;

    @Override public void decide() {
        resume();
        operation.decide();
        long now = coordinator.now();
        if (now < nextLook) return;
        nextLook = now + CYCLE_TICKS;
        retire();
    }

    /**
     * A reactor no longer registered as a unit leaves with its accounts, booked as destroyed; looked for once a cycle period
     * (a removed unit has no registration, so it neither cycles nor plans meanwhile). One that stands keeps its zones on its
     * registration's layout ({@link ReactorOperation#fit}), with a line or none.
     */
    @Override void retire() {
        for (long id : List.copyOf(topology.reactors().keySet())) {
            var x = facts(topology.active().get(id));
            if (x != null) {
                operation.fit(id, x);
                continue;
            }
            // a removed structure dropped its catalyst as items first; what a held reactor's drop takes with it is named
            double kg = 0;
            for (var zone : topology.reactor(id).zones()) kg += zone.catalystKilograms();
            if (kg > 0) IChemE.LOGGER.info("reactor status=REMOVED unit={} catalyst_kg={}", id, kg);
            remove(id);
            inletKelvin.keySet().removeIf(p -> p.unit() == id);
        }
    }
}
