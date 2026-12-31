package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.science.fluid.network.NetworkReduction;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PortAnswer;
import com.wormzjl.icheme.science.fluid.network.PortPlan;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.plant.port.CheckLaw;
import com.wormzjl.icheme.science.plant.port.PortAccounts;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.LongFunction;
import org.jetbrains.annotations.Nullable;

/**
 * Every check valve its builder marked a unit boundary ({@link PhysicalFluidTopology.UnitBoundary}), as a cut between two networks (batch 2026-12-25-amine-absorption, {@code
 * CHECK_VALVE_CUT_PLAN.md}); one without the mark is a mask in one network and no business of this class. Its pipe is no node: its
 * upstream line ends in a void at the pipe's cell, its downstream line starts at a generator there ({@link PhysicalFluidTopology.Device#parts}), and what
 * passes stands in the valve's stock for one to two cycles on the way ({@link CheckUnit}).
 * <ul>
 * <li>The cycle runs every {@link #CYCLE_TICKS} of committed online time, once both lines have booked through its tick. It is {@link CheckLaw}'s: from what
 * each line told at its port ({@link PortAnswer}) and the stock, the pressure and the most each port shows for the next cycle.</li>
 * <li>A held network at either side is run past at once, as a storage tank's is: a valve that waited for it would hand the hold on. Its line books
 * nothing meanwhile, and what it books late the stock covers, since one line alone takes from it.</li>
 * <li>A line that is not there passes nothing: with no downstream line the void is shut. A valve whose lines have not both told yet stands shut
 * for the rest of that cycle.</li>
 * <li>A line at rest solves no step, so nobody asks it: its last law stands, and the pressure it shows is read off its nodes
 * ({@link PortAnswer#resting}). A replayed interval passes the flow its line last told.</li>
 * <li>A shown pressure stands while the move would change its line's flow by less than the valves' deadband, so that a steady line rests ({@link #bound}).</li>
 * </ul>
 * A valve turned round keeps its stock, which goes on the other way; one removed leaves with it, booked as destroyed. One whose mark is taken off destroys nothing: it takes
 * no more, gives what it holds as one without an upstream line does, and joins its two networks once it holds no more than {@link #TRACE_KG}, under which no plan gives
 * ({@link #join}). That trace stays its stock, a fact: the start of the next one if it is marked again, and gone with the valve if it is taken off. Arithmetic on the server thread; the
 * stock is a fact, the rest state.
 */
public final class CheckCut extends UnitCut {
    /** The share of a line's pressure the pressure shown to it may stand off at most, and the one it may while nothing flows there. */
    private static final double MOST_OFF = 1e-2, STILL_OFF = 1e-4;
    /** The least pressure a line is taken to tell, Pa: a reading under a column can fall below nothing. */
    private static final double LEAST_PASCAL = 1;

    /** What one line passed since the last cycle, kg, and what it last told. */
    private static final class Line {
        double kilograms;
        @Nullable PortAnswer told;
    }

    /** One valve's run (state). */
    private static final class Run {
        final long unit;
        final PhysicalFluidTopology.Direction facing;
        long nextCycle;
        CheckLaw.@Nullable State law;
        final Line up = new Line(), down = new Line();
        /** What came in since the last cycle, and over the one before it; null for nothing, and after a load until the cycle runs. */
        @Nullable Contents came, made;
        /** Whether the cycles ran past the downstream line, which was held, and the tick through which that line, certified again, may replay on the plan it has ({@link #caughtUp}). */
        boolean behind;
        long asked;

        Run(long unit, PhysicalFluidTopology.Direction facing, long nextCycle) {
            this.unit = unit;
            this.facing = facing;
            this.nextCycle = nextCycle;
        }
    }

    private final Map<Long, Run> runs = new TreeMap<>();
    private long crossed;
    /** The valves whose mark was taken off, asked every tick whether they hold nothing more. */
    private final Set<Long> joining = new TreeSet<>();
    /** The speed of water in the valve's pipe, m/s, whose flow is the most it lets in before the line behind it has shown what it takes: under what lines are sized for, so little stands in it where that line takes less. */
    private static final double FIRST = .3;

    public CheckCut(WorldTopologyLedger topology, IslandCoordinator coordinator, LongFunction<Long> owner, FluidThermodynamics world) {
        super("check", topology, coordinator, owner, world);
        for (var r : topology.latest().values()) if (joining(r)) joining.add(r.device().id());
    }

    /** Whether {@code r} is a pipe with a check valve, marked or not. */
    public static boolean fitted(WorldTopologyLedger.@Nullable Registration r) {
        return r != null && r.device().cutoff() == PhysicalFluidTopology.Cutoff.CHECK;
    }

    private static boolean joining(WorldTopologyLedger.@Nullable Registration r) {
        return r != null && r.device().unitBoundary() == PhysicalFluidTopology.UnitBoundary.JOINING;
    }

    /** Whether {@code r} is a pipe with a check valve that parts its line. */
    public static boolean valve(WorldTopologyLedger.@Nullable Registration r) {
        return r != null && r.device().parts();
    }

    /** The node valve {@code id}'s upstream line ends in, a void, or the one its downstream line starts at, a generator. */
    public static long port(long id, boolean inlet) {
        return UnitPorts.identity(id, inlet ? UnitPorts.CHECK_INLET : UnitPorts.CHECK_OUTLET, true);
    }

    /** Whether port node {@code node} is a check valve's void. */
    private static boolean inlet(long node) {
        return UnitPorts.slot(node) == UnitPorts.CHECK_INLET;
    }

    /**
     * The port nodes' states of every check valve among {@code records}, put in {@code stock} under their identities, at the pressures its law shows ({@code
     * units}); the ambient's for one that shows none yet. A pressure and never a fluid, as a unit's ({@link UnitPorts.Kind#boundaries}).
     */
    static void boundaries(Collection<WorldTopologyLedger.Registration> records, Map<Long, CheckUnit> units, Map<Long, PassiveNetwork.Reservoir> stock, FluidThermodynamics model) {
        for (var r : records) {
            if (!valve(r)) continue;
            long id = r.device().id();
            var u = units.get(id);
            var law = u == null || u.state() == null || u.state().facing() != r.device().facing() ? null : u.state().law();
            for (boolean in : new boolean[] {true, false}) {
                long node = port(id, in);
                double pascal = law == null ? PhaseLayout.AMBIENT_PRESSURE : in ? law.offer().voidPressure() : law.offer().givePressure();
                stock.put(node, new PassiveNetwork.Reservoir(node, r.device().position().y(), NetworkReduction.ambient(model, pascal), in ? PassiveNetwork.NodeKind.VOID : PassiveNetwork.NodeKind.GENERATOR));
            }
        }
    }

    // ---------------- reads ----------------

    /** A valve as its page shows it: what it holds, kg; whether it passed anything in its last cycle; and whether that flow has come to rest. */
    public record Shown(double kilograms, boolean passes, boolean settled) {
    }

    /** What valve {@code id}'s page shows, as its last cycle left it. */
    public Shown shown(long id) {
        var law = law(id);
        var u = topology.check(id);
        return new Shown(u == null ? 0 : mass(u.stock().account().moles()), law != null && law.swings().last() > 0, law == null || law.settled());
    }

    /** Valve {@code id}'s law as its last cycle left it, or null before both its lines have told. */
    public CheckLaw.@Nullable State law(long id) {
        var r = runs.get(id);
        if (r != null) return r.law;
        var u = topology.check(id);
        return u == null || u.state() == null ? null : u.state().law();
    }

    /** What the valves of {@code reach} have under way between a loop's sensor and its output, for a reading of tick {@code tick} ({@link CheckPath}). */
    CheckPath path(PhysicalRegistry.Reach reach, long tick) {
        var steps = reach.steps();
        double step = 0, stock = 0;
        for (var beside : steps) {
            double weighed = 0, plain = 0, flows = 0;
            for (long id : beside) {
                var up = told(id, true);
                var down = told(id, false);
                double drop = up == null || down == null ? 0 : shows(up) - shows(down), flow = up == null || down == null ? 0 : up.flow() + down.flow();
                weighed += drop * flow;
                plain += drop;
                flows += flow;
                stock += stock(id, tick);
            }
            step += flows > 0 ? weighed / flows : plain / beside.size();
        }
        return new CheckPath(steps.size(), reach.down(), passes(steps.getFirst(), reach.down()) - passes(steps.getLast(), !reach.down()), step, stock);
    }

    /** What valve {@code id}'s line told last, or null. */
    private @Nullable PortAnswer told(long id, boolean inlet) {
        var r = runs.get(id);
        if (r != null) return (inlet ? r.up : r.down).told;
        var u = topology.check(id);
        return u == null || u.state() == null ? null : inlet ? u.state().up() : u.state().down();
    }

    /** The line's own pressure at the valve: at its flow, or without one. */
    private static double shows(PortAnswer told) {
        return told.flow() > 0 ? told.pressure() : told.still();
    }

    /** What valves side by side pass at one of their ends, kg/s. */
    private double passes(Collection<Long> valves, boolean inlet) {
        double flow = 0;
        for (long id : valves) {
            var told = told(id, inlet);
            if (told != null) flow += told.flow();
        }
        return flow;
    }

    /** What stands in valve {@code id} at tick {@code tick}, kg: a line at rest goes on at the flow it told, a held one passes nothing. NaN where a line stands at another tick. */
    private double stock(long id, long tick) {
        double kg = mass(unit(id).stock().account().moles());
        for (boolean in : new boolean[] {true, false}) {
            Long island = owner.apply(port(id, in));
            if (island == null || coordinator.held(island)) continue;
            long through = coordinator.committedTick(island);
            if (through == tick) continue;
            if (through > tick || !coordinator.certified(island)) return Double.NaN;
            var told = told(id, in);
            if (told != null) kg += (in ? 1 : -1) * told.flow() * time.seconds(tick - through);
        }
        return Math.max(0, kg);
    }

    /** Bookings of a line that ended past a cycle that had not run: 0. */
    public long crossed() {
        return crossed;
    }

    private CheckUnit unit(long id) {
        var u = topology.check(id);
        return u != null ? u : CheckUnit.empty(id, axis.size());
    }

    /**
     * The compounds valve node {@code node} may give, for its island's list: what the valve holds, and what its upstream line carries, so a compound that comes
     * through finds the downstream list ready. None for a void.
     */
    public Set<String> compounds(long node) {
        if (inlet(node)) return Set.of();
        long id = UnitPorts.device(node);
        var found = new TreeSet<String>();
        var held = unit(id).stock().account().moles();
        for (int i = 0; i < held.length; i++) if (held[i] > 0) found.add(axis.get(i));
        Long above = owner.apply(port(id, true));
        if (above != null) found.addAll(coordinator.model(above).components());
        return found;
    }

    // ---------------- the mark ----------------

    /**
     * Marks check valve {@code id} a unit boundary, or takes the mark off, on what is queued for it: the edit to submit, or null where nothing changes. A marked valve
     * parts its line as a newly fitted one; one that loses its mark goes on parting it until it holds nothing ({@link #join}).
     */
    public WorldTopologyLedger.@Nullable Edit mark(long id, boolean boundary) {
        var r = topology.latest().get(id);
        if (!fitted(r)) return null;
        var now = r.device().unitBoundary();
        var next = boundary ? PhysicalFluidTopology.UnitBoundary.MARKED : now == PhysicalFluidTopology.UnitBoundary.NONE ? now : PhysicalFluidTopology.UnitBoundary.JOINING;
        if (next == now) return null;
        if (!boundary) joining.add(id);
        return marked(r, next);
    }

    private static WorldTopologyLedger.Edit marked(WorldTopologyLedger.Registration r, PhysicalFluidTopology.UnitBoundary next) {
        return new WorldTopologyLedger.Edit(r.device().id(), new WorldTopologyLedger.Registration(r.device().withUnitBoundary(next), r.spec(), Math.addExact(r.revision(), 1)));
    }

    /** Submits the edit that joins the networks of each valve whose mark is off and which holds nothing more. */
    public void join(Consumer<List<WorldTopologyLedger.Edit>> submit) {
        for (long id : List.copyOf(joining)) {
            var r = topology.latest().get(id);
            if (!joining(r)) joining.remove(id);
            else if (!topology.pending(id) && !(mass(unit(id).stock().account().moles()) > TRACE_KG)) submit.accept(List.of(marked(r, PhysicalFluidTopology.UnitBoundary.NONE)));
        }
    }

    // ---------------- runs ----------------

    /** Valve {@code id}'s run: the one it has, else from its saved state, else a new one; a new one too where it was turned round, on the same cycles. */
    private Run run(long id) {
        var facing = topology.active().get(id).device().facing();
        var r = runs.get(id);
        if (r != null && r.facing == facing) return r;
        long next = r == null ? PortAccounts.cycleAfter(coordinator.now()) : r.nextCycle;
        var u = topology.check(id);
        var s = u == null ? null : u.state();
        boolean saved = r == null && s != null;
        r = new Run(id, facing, saved ? PortAccounts.cycleAt(s.nextCycle()) : next);
        if (saved && s.facing() == facing) {
            r.law = s.law();
            r.up.kilograms = s.taken();
            r.up.told = s.up();
            r.down.kilograms = s.given();
            r.down.told = s.down();
        }
        if (saved) r.behind = behind(r, r.nextCycle - CYCLE_TICKS);
        runs.put(id, r);
        return r;
    }

    private void save(Run r) {
        topology.check(unit(r.unit).withState(new CheckUnit.State(r.nextCycle, r.facing, r.law, r.up.kilograms, r.down.kilograms, r.up.told, r.down.told)));
    }

    // ---------------- the islands' ports ----------------

    @Override long unitAt(long node) {
        int slot = UnitPorts.slot(node);
        if (slot != UnitPorts.CHECK_INLET && slot != UnitPorts.CHECK_OUTLET) return 0;
        long id = UnitPorts.device(node);
        return valve(topology.active().get(id)) ? id : 0;
    }

    @Override boolean cycledThrough(long unit, long tick) {
        return run(unit).nextCycle > tick;
    }

    @Override long cycleDue(long unit) {
        return run(unit).nextCycle;
    }

    /** A certified downstream line that the valve's cycles ran past replays no further than {@link #caughtUp} has asked: one held for thirty cycles once replayed them all on one plan, 210 kg out of 10. */
    @Override public long replayThrough(long island, PassiveNetwork graph, long committed) {
        long through = super.replayThrough(island, graph, committed);
        for (var node : graph.reservoirs()) {
            long id = unitAt(node.id());
            if (id != 0 && !inlet(node.id()) && run(id).behind) through = Math.min(through, Math.max(committed, run(id).asked));
        }
        return through;
    }

    @Override PortPlan plan(long island, PassiveNetwork graph, PassiveNetwork.Reservoir node, IslandClock.Slice slice) {
        var plan = planned(island, node, slice.seconds(time));
        coordinator.portRead(island, node.id(), plan.massTarget());
        return plan;
    }

    /** The plan of port {@code node} over {@code seconds}, its valve's cycles run through there. */
    private PortPlan planned(long island, PassiveNetwork.Reservoir node, double seconds) {
        long id = UnitPorts.device(node.id());
        var r = run(id);
        var offer = r.law == null ? null : r.law.offer();
        boolean joining = joining(topology.active().get(id));
        if (inlet(node.id())) {
            // A valve with no line behind it lets nothing in, nor does one whose mark is off.
            double most = joining || offer == null || owner.apply(port(id, false)) == null ? 0 : Math.min(ReactorCut.MOST_INTAKE, offer.voidFlow());
            return new PortPlan(node.id(), node.id(), most, 0, null).at(offer == null ? Double.NaN : stepped(node, offer.voidPressure(), bound(node, r.up, r.law.upR()))).asking();
        }
        // The stock as the last cycle left it, whichever of the two lines has booked since. The cycle asks whether the downstream line may rest on that stock ({@link #moved}); a plan that held what had come
        // in meanwhile as well gave another makeup, the line stood on it, and was woken again at every cycle for good: 50 solves in 60 cycles behind a pump, at a flow that never moved.
        var c = contents(unit(id).stock());
        if (r.came != null) c = less(c, r.came, 1);
        var held = c;
        // What a joining valve still holds stands against its source, as it will once the two are one line.
        double shown = offer == null ? Double.NaN : joining && r.up.told != null ? Math.max(offer.givePressure(), r.up.told.still()) : offer.givePressure();
        double kg = mass(c.moles()), pascal = offer == null ? Double.NaN : stepped(node, shown, bound(node, r.down, r.law.downR()));
        if (offer == null || !(offer.giveFlow() > 0) || !(kg > TRACE_KG)) return PortAccounts.idle(node, node.id()).at(pascal).asking();
        double rate = Math.min(Math.min(ReactorCut.MOST_INTAKE, offer.giveFlow()), CheckLaw.OFFERED * kg / seconds);
        return give(island, node, id, held, r.made, () -> listed(island, held), seconds, new Outflow(rate, 0), true).at(pascal).asking();
    }

    /**
     * How far the pressure a line is shown may stand off the law's, Pa. On its own law, P = E ∓ r q², a move of dP changes its flow by dP / 2 r q² of itself:
     * it stands while that is under the valves' deadband, and under {@link #MOST_OFF} of the pressure for a line that does not answer. A line without a flow
     * has no such measure, and stands within {@link #STILL_OFF}: what starts to pass on the wrong side of it is measured at once, and stopped.
     */
    private static double bound(PassiveNetwork.Reservoir node, Line line, double r) {
        double p = node.state().pressure(), q = line.told == null ? 0 : line.told.flow();
        return q > 0 && r >= 0 ? Math.min(MOST_OFF * p, 2 * DEADBAND * r * q * q) : STILL_OFF * p;
    }

    /** What the lines took and gave over {@code start} to {@code end}, and what each told of itself. */
    @Override public void booked(long island, PassiveNetwork graph, long start, long end, PassiveIntervalSolver.Result result) {
        if (end <= start) return;
        boolean any = false;
        for (var node : graph.reservoirs()) any |= unitAt(node.id()) != 0;
        if (!any) return;
        var moved = new HashSet<Long>();
        for (var t : transfers(island, result)) if (credit(t) > 0) moved.add(t.node());
        for (var node : graph.reservoirs()) {
            long id = unitAt(node.id());
            if (id == 0) continue;
            var r = run(id);
            if (end > r.nextCycle) {
                crossed++;
                IChemE.LOGGER.error("check status=CROSSED unit={} island={} start={} end={} cycle={}", id, island, start, end, r.nextCycle);
            }
            var line = inlet(node.id()) ? r.up : r.down;
            var told = result.portAnswers().get(node.id());
            // Nothing passed: what the line stands at, whatever a step that moved nothing left in its flows. A replay of a flow tells nothing new.
            if (!moved.contains(node.id()) || told == null && line.told == null) {
                var still = PortAnswer.resting(coordinator.model(island), result.graph(), node.id());
                if (still != null) line.told = still;
            } else if (told != null) line.told = told;
            save(r);
        }
    }

    /** Books one line's transfer into the stock or out of it; the mass that passed, kg. */
    private double credit(Transfer t) {
        long id = UnitPorts.device(t.node());
        boolean in = inlet(t.node());
        var u = unit(id);
        var s = settle(id, in ? "inlet" : "outlet", !in, u.stock(), t);
        topology.check(u.withStock(s.held()));
        double kg = in ? mass(s.in().moles()) : mass(s.out().moles()) - (s.in() == null ? 0 : mass(s.in().moles()));
        var r = run(id);
        (in ? r.up : r.down).kilograms += Math.max(0, kg);
        if (in && s.in() != null) r.came = r.came == null ? s.in() : plus(r.came, s.in());
        return kg;
    }

    // ---------------- the cycle ----------------

    /** Each valve's cycles that are due, once both its lines have booked through them. One taken off its pipe, or gone with it, leaves first, its stock booked as destroyed; one that joined its networks keeps its trace alone. */
    @Override public void decide() {
        long now = coordinator.now();
        for (long id : new ArrayList<>(topology.checks().keySet())) {
            var r = topology.active().get(id);
            if (valve(r)) continue;
            var u = topology.check(id);
            if (!fitted(r) || u.stock().empty()) topology.removeCheck(id);
            else if (u.state() != null) topology.check(u.withState(null));
        }
        runs.keySet().removeIf(id -> !valve(topology.active().get(id)));
        for (var each : List.copyOf(runs.values())) {
            var r = run(each.unit);
            while (r.nextCycle <= now && through(r.unit, r.nextCycle)) {
                long tick = r.nextCycle;
                cycle(r);
                r.nextCycle += CYCLE_TICKS;
                save(r);
                r.behind |= behind(r, tick);
                moved(r, tick);
            }
        }
        coordinator.flushPortWakes();
    }

    /**
     * Whether both of valve {@code id}'s lines have booked through {@code tick}: a held one is run past. A downstream line that catches up is asked even where the upstream one is late: it
     * goes no further than each valve on it has asked, and the late one may be waiting for it through another of them (batch 2026-12-31-hold-17039: the plant stood still for good).
     */
    private boolean through(long id, long tick) {
        Long up = owner.apply(port(id, true)), down = owner.apply(port(id, false));
        var r = run(id);
        boolean above = up == null || coordinator.held(up) || coordinator.through(up, tick);
        if (!above && !r.behind) return false;
        return (down == null || coordinator.held(down) || caughtUp(r, down, tick)) && above;
    }

    /** Whether {@code r}'s downstream line has not come to {@code tick}. */
    private boolean behind(Run r, long tick) {
        Long island = owner.apply(port(r.unit, false));
        return island != null && coordinator.committedTick(island) < tick;
    }

    /**
     * Whether valve {@code r}'s downstream line {@code island} has booked through {@code tick}. The account did not wait for one that the valve's cycles ran past while it was held: certified, it goes
     * a cycle at a time and is asked at each whether its plan still stands, as after a cycle that runs ({@link #moved}).
     */
    private boolean caughtUp(Run r, long island, long tick) {
        double seconds = time.seconds(CYCLE_TICKS);
        while (r.behind && coordinator.certified(island)) {
            long at = coordinator.committedTick(island);
            if (at >= tick) break;
            coordinator.portPlanned(island, port(r.unit, false), false, at, n -> planned(island, n, seconds));
            coordinator.flushPortWakes();
            r.asked = Math.min(tick, PortAccounts.cycleAfter(at));
            if (!coordinator.through(island, r.asked)) return false;
            if (coordinator.committedTick(island) <= at) return true;
        }
        if (!coordinator.through(island, tick)) return false;
        r.behind = coordinator.committedTick(island) < tick;
        return true;
    }

    private void cycle(Run r) {
        boolean above = owner.apply(port(r.unit, true)) != null, below = owner.apply(port(r.unit, false)) != null;
        if (below && r.down.told != null && (r.law != null || above && r.up.told != null)) {
            // An upstream line that is gone tells no pressure at all: the stock leaves at its own. So it does from a valve whose mark is off.
            var up = above && r.up.told != null && !joining(topology.active().get(r.unit)) ? side(r.up) : new CheckLaw.Side(0, 0, LEAST_PASCAL, 0, Double.NaN);
            var down = side(r.down);
            r.law = r.law == null ? CheckLaw.State.start(side(r.up).still(), down.still(), first(r.unit))
                    : CheckLaw.cycle(r.law, time.seconds(CYCLE_TICKS), mass(unit(r.unit).stock().account().moles()), up, down, first(r.unit));
        }
        r.up.kilograms = r.down.kilograms = 0;
        r.made = r.came;
        r.came = null;
    }

    /** The most valve {@code id} lets in before the line behind it has shown what it takes, kg/s: what its pipe carries of water at {@link #FIRST} m/s. */
    private double first(long id) {
        double bore = topology.active().get(id).device().geometry().diameter();
        return FIRST * 1000 * Math.PI / 4 * bore * bore;
    }

    private static CheckLaw.Side side(Line line) {
        var told = line.told;
        return new CheckLaw.Side(line.kilograms, told.flow(), Math.max(LEAST_PASCAL, told.pressure()), Math.max(0, told.still()), told.slope());
    }

    /** After the cycle at {@code tick}: each line whose plan it moved solves against it from there, the others go on replaying ({@link IslandCoordinator#portPlanned}). */
    private void moved(Run r, long tick) {
        double seconds = time.seconds(CYCLE_TICKS);
        for (boolean in : new boolean[] {true, false}) {
            long node = port(r.unit, in);
            Long island = owner.apply(node);
            coordinator.portPlanned(island, node, false, tick, n -> planned(island, n, seconds));
        }
        // Before the next cycle's wait, which materialises a certified line through its tick: on its old plan otherwise.
        coordinator.flushPortWakes();
        for (boolean in : new boolean[] {true, false}) {
            Long island = owner.apply(port(r.unit, in));
            if (island != null) coordinator.reconsiderShaftInput(island);
        }
    }
}
