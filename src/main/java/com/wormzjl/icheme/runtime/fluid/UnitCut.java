package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.ConservativeTransport;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PassiveStepSolver;
import com.wormzjl.icheme.science.fluid.network.PortPlan;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import com.wormzjl.icheme.science.plant.port.PortAccounts;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.LongFunction;
import java.util.function.Supplier;
import org.jetbrains.annotations.Nullable;

/**
 * The line side of a unit that meets its islands at ports of its own ({@link DesalterCut}, {@link BoilerCut},
 * {@link ReactorCut}, {@link TowerCut}): each port is a fixed boundary node with an account behind it, a void that takes what
 * leaves its island into the account or a generator that gives the account into its island; the unit's cycle moves fluid
 * between the accounts and the unit. This class holds what the four do alike:
 * <ul>
 * <li>the schedule: a port island starts no slice past a cycle that has not run, ends its slices at the cycle ticks and
 * replays to the next cycle at most;</li>
 * <li>the bookings: what an island moved at a port goes into or out of its account exactly, component by component, with its
 * energy, tags and solids ({@link #settle});</li>
 * <li>a generator's plan at a rate the unit's law gives ({@link #give}), and the growth of an island whose list lacks a
 * compound its port would give.</li>
 * </ul>
 * Arithmetic on the server thread; the accounts are facts.
 */
abstract class UnitCut implements IslandCoordinator.Ports {
    public static final int CYCLE_TICKS = PortAccounts.CYCLE_TICKS;
    /** Below this mass an account gives nothing and has room, kg. */
    static final double TRACE_KG = 1e-6;
    /** A value within this share of the one a plan read leaves the plan where it stands (no wake): the valves' own. */
    static final double DEADBAND = PassiveStepSolver.VALVE_DEADBAND;

    /** The least share of its account an outlet gives as its older products ({@link #give}). */
    private static final double LEFT = .05;

    /** The cycles of its credit an outlet's account holds after one, at least and at most ({@link #outflow}). */
    static final double LEAST_HELD = 1.25, MOST_HELD = 2;

    /**
     * How far a unit's level may move a port's head before its node follows, Pa: 2 cm of water. A level that moves by millimetres a cycle would
     * otherwise wake every line on it each time.
     */
    static final double HEAD_STEP = 200;

    /** The pressure port node {@code node} moves to for {@code pascal}, its unit's own there; NaN, where it stands, within {@link #HEAD_STEP} of it. */
    static double stepped(PassiveNetwork.Reservoir node, double pascal) {
        return stepped(node, pascal, HEAD_STEP);
    }

    /** As {@link #stepped(PassiveNetwork.Reservoir, double)}, within {@code bound} Pa. */
    static double stepped(PassiveNetwork.Reservoir node, double pascal, double bound) {
        return Math.abs(node.state().pressure() - pascal) > bound ? pascal : Double.NaN;
    }

    /** Whether {@code now} is past the deadband, and {@code trace} in the value's unit, from the value {@code was} a plan read. */
    static boolean moved(double was, double now, double trace) {
        return Math.abs(now - was) > DEADBAND * Math.max(Math.abs(now), Math.abs(was)) + trace;
    }

    /** Moles on the world list with their energy, inert solids and tags on the world axis (null untagged): what an account holds, or what moved into or out of it. */
    record Contents(double[] moles, double energy, SolidInventory solids, TagSet tags) {
    }

    final WorldTopologyLedger topology;
    final IslandCoordinator coordinator;
    /** A port node's island ({@link PhysicalRegistry#portOwner}), null for none. */
    final LongFunction<Long> owner;
    final SimulationTime time;
    final List<String> axis;
    final double[] weights;
    final TagModel tags;
    /** The unit's name in the log. */
    private final String name;
    /** The devices whose islands must grow before a generator gives (a registration bump, as a column's port's). */
    final Set<Long> growth = new LinkedHashSet<>();
    private long overdrawn, returned;
    private double clamped;

    UnitCut(String name, WorldTopologyLedger topology, IslandCoordinator coordinator, LongFunction<Long> owner, FluidThermodynamics world) {
        this.name = name;
        this.topology = Objects.requireNonNull(topology);
        this.coordinator = Objects.requireNonNull(coordinator);
        this.owner = Objects.requireNonNull(owner);
        this.time = world.time();
        this.axis = List.copyOf(world.components());
        this.weights = world.molecularWeights();
        this.tags = world.tagModel();
    }

    /** Components given beyond what an account held (logged OVERDRAWN): 0 in a sound run. */
    public long overdrawn() {
        return overdrawn;
    }

    /** Generator bookings that sent moles or solids back into their account (logged RETURNED; credited). */
    public long returned() {
        return returned;
    }

    /** The moles the accounts' clamps at 0 made: 0 in a sound run (the gates assert it). */
    public double clamped() {
        return clamped;
    }

    // ---------------- the unit ----------------

    /** The unit whose port node {@code node} is, or 0 for any other node. */
    abstract long unitAt(long node);

    /** Whether every cycle of unit {@code unit} through {@code tick} has run. */
    abstract boolean cycledThrough(long unit, long tick);

    /** Unit {@code unit}'s next cycle, for a replay's bound. */
    abstract long cycleDue(long unit);

    /** Whether port node {@code node} ends its island's slices at its unit's cycle ticks: every port, unless the unit says otherwise. */
    boolean paced(long node) {
        return unitAt(node) != 0;
    }

    /** The plan of port node {@code node} over {@code slice}. */
    abstract PortPlan plan(long island, PassiveNetwork graph, PassiveNetwork.Reservoir node, IslandClock.Slice slice);

    // ---------------- reads ----------------

    final boolean tagged() {
        return tags.tagCount() > 0;
    }

    final double mass(double[] moles) {
        return PortAccounts.mass(weights, moles);
    }

    final TagSet tagsOf(DesalterUnit.Held h) {
        return h.tags() == null ? tags.defaults(h.account().moles()) : AccountTags.onAxis(h.tags(), tags);
    }

    /** What account {@code h} holds now. */
    final Contents contents(DesalterUnit.Held h) {
        return new Contents(h.account().moles(), h.account().energy(), h.solids(), tagged() ? tagsOf(h) : null);
    }

    // ---------------- the islands' ports ----------------

    @Override public boolean ready(long island, PassiveNetwork graph, long start) {
        boolean ready = true;
        for (var node : graph.reservoirs()) {
            long unit = unitAt(node.id());
            if (unit != 0 && !cycledThrough(unit, start)) ready = false;
        }
        return ready;
    }

    /**
     * A port island's slices end at its unit's cycle ticks: an outlet's then plans on that cycle's credit, and an inlet's takes
     * the plan the cycle made from the cycle's tick on. A slice across a cycle tick (an edit rebuilds the islands on its own
     * tick) once planned an outlet on the leftover alone, 7.8 kg/s from 39 kg on a 29.6 kg/s line, and gave a boiler's feed
     * 0 to 80 ticks late in a 100-tick cycle.
     */
    @Override public long inputThrough(long island, PassiveNetwork graph, long committed) {
        long through = Long.MAX_VALUE;
        for (var node : graph.reservoirs()) if (paced(node.id())) through = Math.min(through, PortAccounts.cycleAfter(committed));
        return through;
    }

    /**
     * A certified port island replays to its unit's next cycle and not past one that has not run: an outlet's account holds what
     * its last cycle credited, so a replay past the next cycle takes what no cycle gave (a save once replayed a brine port 2.4
     * times past what its account held, and the clamp minted the rest).
     */
    @Override public long replayThrough(long island, PassiveNetwork graph, long committed) {
        long through = Long.MAX_VALUE;
        for (var node : graph.reservoirs()) {
            long unit = unitAt(node.id());
            if (unit == 0) continue;
            long next = cycleDue(unit);
            through = Math.min(through, next >= committed ? next : PortAccounts.cycleAfter(committed));
        }
        return through;
    }

    @Override public Map<Long, PortPlan> plans(long island, PassiveNetwork graph, IslandClock.Slice slice) {
        Map<Long, PortPlan> plans = null;
        for (var node : graph.reservoirs()) {
            if (unitAt(node.id()) == 0) continue;
            var plan = plan(island, graph, node, slice);
            if (plans == null) plans = new HashMap<>();
            plans.put(node.id(), plan);
        }
        return plans == null ? Map.of() : plans;
    }

    /**
     * A generator's plan: account {@code c} less what stays in it of the last credit {@code made} ({@link Outflow#keep}), at that
     * composition and energy per mole, at {@code out}'s rate and at most what the account covers over the slice of {@code seconds}
     * (less the shared margin, {@link PortAccounts#TAKE_MARGIN}: a valve standing within its deadband above the whole account took
     * 0.088 % more than it held). So a unit's product leaves in the order it was made, {@code keep} of a cycle late. The mix of the
     * whole account left before: a reactor whose oil stopped gave its old oil on and kept three quarters of a cycle's gas back, and
     * the compressor behind it ran dry (batch 2026-12-23-test-world-hydroprocessing, fault 53). A trace gives nothing. A
     * compound the island does not carry first grows it: {@code device} is queued ({@link #grow}), and until then the port gives
     * what {@code carried} says it gave last that the island carries, as far as the account holds that; nothing where it says none. The
     * new compound waits in the account for the grown list. An outlet that stopped for it, two ticks, drew a compressor's suction
     * from 128 to 47 bar, and its reactors ran without hydrogen (batch 2026-12-23-test-world-hydroprocessing, fault 51).
     * {@code asked}: whether the unit asks again after every cycle that the generator may stand ({@link PortPlan#taken}).
     *
     * <p>{@code made} (null for none): what the unit's last cycle credited. Where that makeup is within the deadband of it
     * ({@link PassiveStepSolver#stands(PortPlan, double, PortPlan)}), the port gives the credit's instead. A line at rest gives the
     * makeup it was set to, and what that differs by from the credits adds up in the account: set to the account at its wake, it
     * gave the same difference the other way, and a steady unit's line woke every two to five cycles for good (measured on a
     * desalter's oil: its water swung by 0.15 %). Set to what the unit makes, it stands while the unit does. That plan states the
     * share of what the account covers of the credit's makeup ({@link #share}), for the line's own may stand off it in turn.
     */
    final PortPlan give(long island, PassiveNetwork.Reservoir node, long device, Contents c, @Nullable Contents made, Supplier<@Nullable Contents> carried, double seconds, Outflow out,
                        boolean asked) {
        double whole = mass(c.moles), rate = out.rate;
        if (!(whole > TRACE_KG) || !(seconds > 0)) return PortAccounts.idle(node, node.id());
        var older = made == null || !(out.keep > 0) ? c : less(c, made, out.keep);
        // Hardly anything but the newest left, over a cycle's last ticks: what the line drifted would show in it. The account as it is.
        if (!(mass(older.moles) > LEFT * whole)) older = c;
        if (older != c) older = covered(c, older);
        double m = mass(older.moles);
        double most = m / seconds * PortAccounts.TAKE_MARGIN, target = Math.min(most, rate), taken = asked ? target * seconds / m : 1;
        var plan = makeup(island, node, older, target, most, taken);
        if (plan == null) {
            growth.add(device);
            var last = carried.get();
            var before = last == null ? null : covered(c, last);
            double held = before == null ? 0 : mass(before.moles);
            if (!(held > TRACE_KG)) return PortAccounts.idle(node, node.id());
            most = held / seconds * PortAccounts.TAKE_MARGIN;
            target = Math.min(most, rate);
            return makeup(island, node, before, target, most, asked ? target * seconds / held : 1);
        }
        double credited = made == null ? 0 : mass(made.moles);
        var given = credited > TRACE_KG ? makeup(island, node, made, target, most, asked ? share(target * seconds, credited, older, made) : 1) : null;
        return given != null && PassiveStepSolver.stands(given, credited, plan) ? given : plan;
    }

    /**
     * What an outlet gives from a credit on: {@code rate}, kg/s, and {@code keep}, the share of that credit that stays in the account
     * over its cycle, which is what the older credits' share was: the products leave in their order.
     */
    record Outflow(double rate, double keep) {
    }

    /**
     * What an outlet gives, from the last cycle's credit {@code made}, kg, the one before it, {@code before} kg (0 for none), and the
     * account that credit left, {@code held} kg: the credit over one cycle as long as the account is {@link #LEAST_HELD} to
     * {@link #MOST_HELD} cycles of it. Under that, what brings it back there. Over it the older credits' rest leaves and the new
     * credit's follows in its place: a unit that makes less from one cycle to the next comes down over two, and never above what it
     * gave before, unless half of the account is more. The flow is the unit's own and the account floats: a line that stands within the valves'
     * deadband of it drifts the account by at most a thousandth of a cycle's credit a cycle, so it rests for hundreds of
     * cycles, and what the account keeps covers the replays.
     *
     * <p>Until batch 2026-12-23-desalter-rest an outlet gave its whole account each cycle, so a credit two millionths below the
     * last was already short of what the line's replay would take, and the line solved every cycle (measured). Nor does the rate
     * follow the account inside the bounds, as a boiler's steam did (half of it a cycle): a flow the deadband leaves off the
     * credit would move the account, and the account the flow, past the deadband again and again.
     *
     * <p>Read as of the last credit, every slice of a cycle plans the same rate. With no credit known ({@code made} 0), the
     * account over the longer bound.
     */
    final Outflow outflow(double held, double made, double before) {
        double cycle = time.seconds(CYCLE_TICKS);
        if (!(made > 0)) return new Outflow(held / (MOST_HELD * cycle), 0);
        double keep = Math.clamp(before > 0 ? (held - made) / before : 0, LEAST_HELD - 1, MOST_HELD - 1);
        double gives = held > MOST_HELD * made ? Math.min(held - keep * made, Math.max(held / MOST_HELD, before)) : Math.min(held / LEAST_HELD, made);
        return new Outflow(gives / cycle, Math.min(keep, (held - gives) / made));
    }

    /** Of {@code c}, the part whose compounds island {@code island} carries, at its share of the energy by mass; null for none: what an outlet gives until its island's list has grown. */
    final @Nullable Contents listed(long island, Contents c) {
        var model = coordinator.model(island);
        var list = model.components();
        // Water that a dry island's list names is not one it takes (PortAccounts.onIsland).
        int dry = model.wet() ? -1 : axis.indexOf(com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator.WATER);
        var moles = c.moles().clone();
        var off = new boolean[moles.length];
        for (int i = 0; i < moles.length; i++)
            if (moles[i] > 0 && (i == dry || !list.contains(axis.get(i)))) {
                off[i] = true;
                moles[i] = 0;
            }
        double all = mass(c.moles()), left = mass(moles);
        if (!(left > 0)) return null;
        var tag = c.tags();
        if (tag != null) {
            var kg = tag.kg();
            for (var row : kg) for (int i = 0; i < row.length; i++) if (off[i]) row[i] = 0;
            tag = tags.adopt(kg);
        }
        return new Contents(moles, c.energy() * left / all, c.solids(), tag);
    }

    /** How often account {@code c} holds {@code part}, compound by compound; what rounds away in it aside ({@link PortPlan#DUST}). */
    private static double covers(Contents c, Contents part) {
        double times = Double.POSITIVE_INFINITY, dust = 0;
        for (double n : part.moles) dust += PortPlan.DUST * n;
        for (int i = 0; i < c.moles.length; i++) if (part.moles[i] > dust) times = Math.min(times, c.moles[i] / part.moles[i]);
        return Double.isFinite(times) ? times : 0;
    }

    /**
     * The share {@code kg} are of what {@code older} covers of the makeup {@code made}, whose mass is {@code credited}, part by part, moles
     * and tags; 1 at most, which lets no line stand off that makeup. A trace may stand off by as much as the account has to spare
     * ({@link PassiveStepSolver#stands}), and the makeup off the account's is one such step, the line off the makeup a second: read
     * against the older products' own share, a line gave 7.6 % more of a trace than the account held (batch
     * 2026-12-23-test-world-hydroprocessing, fault 103).
     */
    static double share(double kg, double credited, Contents older, Contents made) {
        double times = covers(older, made);
        if (made.tags != null && older.tags != null) {
            var part = made.tags.kg();
            var holds = older.tags.kg();
            for (int q = 0; q < part.length; q++) for (int i = 0; i < part[q].length; i++) if (Math.abs(part[q][i]) > PortPlan.DUST * credited) times = Math.min(times, holds[q][i] / part[q][i]);
        }
        return times > 0 ? Math.min(1, kg / (times * credited)) : 1;
    }

    /**
     * The most of {@code part} that account {@code c} covers ({@link #covers}), and of no compound or tag more than it holds: the dust the count
     * leaves aside is given as far as it is there. A plan states this amount, so its {@link PortPlan#taken} is a share of what the port may give.
     */
    private Contents covered(Contents c, Contents part) {
        double times = covers(c, part);
        var moles = part.moles.clone();
        for (int i = 0; i < moles.length; i++) moles[i] = Math.min(times * moles[i], c.moles[i]);
        TagSet with = part.tags;
        if (with != null && c.tags != null) {
            var kg = with.kg();
            var holds = c.tags.kg();
            for (int q = 0; q < kg.length; q++) for (int i = 0; i < kg[q].length; i++) kg[q][i] = tags.accountAt(q) ? times * kg[q][i] : Math.min(times * kg[q][i], holds[q][i]);
            with = tags.adopt(kg);
        }
        return new Contents(moles, times * part.energy, part.solids.scale(times), with);
    }

    /** Account {@code c} less {@code share} of {@code part}, which came into it, no part below none. */
    final Contents less(Contents c, Contents part, double share) {
        var moles = c.moles.clone();
        for (int i = 0; i < moles.length; i++) moles[i] = Math.max(0, moles[i] - share * part.moles[i]);
        return new Contents(moles, c.energy - share * part.energy, c.solids.less(part.solids.scale(share)), c.tags == null || part.tags == null ? c.tags : less(c.tags, times(part.tags, share)));
    }

    /** The two together. */
    static Contents plus(Contents a, Contents b) {
        var moles = a.moles.clone();
        for (int i = 0; i < moles.length; i++) moles[i] += b.moles[i];
        return new Contents(moles, a.energy + b.energy, a.solids.plus(b.solids), a.tags == null || b.tags == null ? null : a.tags.plus(b.tags));
    }

    final TagSet times(TagSet set, double share) {
        var kg = set.kg();
        for (var row : kg) for (int c = 0; c < row.length; c++) row[c] *= share;
        return tags.adopt(kg);
    }

    /** The plan of an outlet that gives {@code c}'s makeup, or null where the island lacks a compound of it. */
    private @Nullable PortPlan makeup(long island, PassiveNetwork.Reservoir node, Contents c, double target, double most, double taken) {
        var model = coordinator.model(island);
        var mine = PortAccounts.onIsland(model, axis, c.moles);
        if (mine == null) return null;
        double total = 0;
        for (double n : c.moles) total += n;
        double h = c.energy / total;
        var planned = c.tags == null ? null : PortAccounts.tagsOnIsland(model.components(), axis, c.tags, model.tagModel());
        return new PortPlan(node.id(), node.id(), target, node.state().temperature(), mine, c.solids, Double.isFinite(h) ? h : Double.NaN, planned, most, taken);
    }

    /** Queues, through {@code submit}, a new revision of each device in {@link #growth}, which recompiles its islands with what its ports may give. */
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

    // ---------------- the bookings ----------------

    /**
     * What an island moved at port node {@code node}: moles on the world list and energy (above 0 into the island), and its
     * solids and tags by direction ({@link PortAccounts#solids}, {@link PortAccounts#tagsMoved}; tags null for none).
     */
    record Transfer(long node, double[] moles, double energy, SolidInventory[] solids, TagSet[] tags) {
    }

    /** What {@code result} booked at each port node of a unit on island {@code island}, in the nodes' order; empty for none. */
    final List<Transfer> transfers(long island, PassiveIntervalSolver.Result result) {
        Map<Long, double[]> moles = null;
        Map<Long, Double> energy = null;
        Map<Long, SolidInventory[]> solids = null;
        var own = coordinator.model(island).components();
        for (var b : result.boundaries()) {
            if (b.kind() != ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE || unitAt(b.nodeId()) == 0) continue;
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
        if (moles == null) return List.of();
        Map<Long, TagSet[]> moved = tagged() ? PortAccounts.tagsMoved(island, own, axis, tags, result, moles) : Map.of();
        var out = new ArrayList<Transfer>(moles.size());
        for (var e : moles.entrySet()) out.add(new Transfer(e.getKey(), e.getValue(), energy.get(e.getKey()), solids.get(e.getKey()), moved.get(e.getKey())));
        return out;
    }

    /** An account after a booking, and what the booking moved into it and out of it (each null for none). */
    record Settled(DesalterUnit.Held held, Contents in, Contents out) {
    }

    /**
     * Books transfer {@code t} on account {@code h}, unit {@code unit}'s {@code port}.
     * <p>A void takes: the booking is what left the island, and its crystals melt into the account (as a column inlet's). What
     * went the other way, moles or solids, no account gave: it is logged REVERSED and booked as minted.
     * <p>A generator gives exactly what the island booked, component by component, and exactly its energy; what flowed back
     * returns into its account ({@link PortAccounts#give}). The gift carries the booking's whole energy; the return (its
     * moles with its crystals melted in, its inert solids, and the tags booked into the port, which may come without moles)
     * its crystals' melting energy.
     */
    final Settled settle(long unit, Object port, boolean generator, DesalterUnit.Held h, Transfer t) {
        var held = h.account().moles();
        double energy = h.account().energy();
        var stock = h.solids();
        var kept = tagged() ? tagsOf(h) : null;
        Contents in = null, out = null;
        if (!generator) {
            var arrived = PortAccounts.returned(t.moles);
            var back = PortAccounts.back(t.moles);
            double reversed = 0;
            for (double n : back) reversed += n;
            if (reversed > 1e-12 || !t.solids[0].empty())
                IChemE.LOGGER.error("{} status=REVERSED unit={} nozzle={} side=void mol={} solidsKg={}", name, unit, port, reversed, t.solids[0].massKg());
            if (reversed > 0) topology.minted(back);
            var melted = PortAccounts.melt(t.solids[1], axis, weights, arrived);
            in = new Contents(arrived, -t.energy + melted.energy(), melted.inert(), kept == null ? null : PortAccounts.arrived(tags, t.tags, axis.size()));
            for (int i = 0; i < held.length; i++) held[i] += arrived[i];
            energy += in.energy;
            stock = stock.plus(in.solids);
            if (kept != null) kept = kept.plus(in.tags);
        } else {
            var minted = new double[t.moles.length];
            TagSet gave = t.tags == null ? null : t.tags[0], came = t.tags == null ? null : t.tags[1];
            var gift = PortAccounts.give(held, energy, kept, stock, t.moles, t.energy, t.solids, gave, came, tags, axis, weights, (i, was, g) -> {
                overdrawn++;
                IChemE.LOGGER.error("{} status=OVERDRAWN unit={} nozzle={} component={} held={} given={}", name, unit, port, i, was, g);
            }, minted);
            clamped += gift.clamped();
            topology.minted(minted);
            if (gift.back() > 1e-12 || !gift.returnedSolids().empty()) {
                returned++;
                IChemE.LOGGER.warn("{} status=RETURNED unit={} nozzle={} side=generator mol={}", name, unit, port, gift.back());
            }
            energy = gift.energy();
            kept = gift.tags();
            stock = gift.stock();
            out = new Contents(gift.given(), t.energy, t.solids[0], gave);
            if (gift.returnedAny() || kept != null && came != null && !came.zero())
                in = new Contents(gift.returned(), gift.returnedEnergy(), gift.returnedSolids(), kept == null ? null : came);
        }
        return new Settled(new DesalterUnit.Held(new Account(held, energy), stock, kept == null ? null : AccountTags.of(kept, h.tags(), tags)), in, out);
    }

    /**
     * Account {@code h} after a cycle moved {@code c} into it ({@code arrival}) or out of it. A clamp at 0 makes moles no
     * account gave: it is logged OVERDRAWN past the rounding and booked as minted, as a booking's is.
     */
    final DesalterUnit.Held shifted(long unit, Object port, DesalterUnit.Held h, boolean arrival, Contents c) {
        var held = h.account().moles();
        double sign = arrival ? 1 : -1;
        var minted = new double[held.length];
        for (int i = 0; i < held.length; i++) {
            held[i] += sign * c.moles[i];
            if (held[i] < 0) {
                if (held[i] < -1e-12 * Math.max(1, c.moles[i])) {
                    overdrawn++;
                    IChemE.LOGGER.error("{} status=OVERDRAWN unit={} nozzle={} component={} short={}", name, unit, port, i, -held[i]);
                }
                clamped -= held[i];
                minted[i] -= held[i];
                held[i] = 0;
            }
        }
        topology.minted(minted);
        return new DesalterUnit.Held(new Account(held, h.account().energy() + sign * c.energy), arrival ? h.solids().plus(c.solids) : h.solids().less(c.solids),
                tagged() ? shiftedTags(h, c.tags, arrival) : null);
    }

    /**
     * Account {@code h}'s tags after {@code tag} (null: none) arrived into it or was given from it: only the rows the move
     * touches are computed, on the account's own sparse rows, by the dense arithmetic's rule ({@link TagModel#less}: a gift
     * clamps a row that is no account at 0; a row of all zeros leaves). An untagged account takes its defaults first.
     */
    private AccountTags shiftedTags(DesalterUnit.Held h, TagSet tag, boolean arrival) {
        if (h.tags() == null) {
            var kept = tagsOf(h);
            if (tag != null) kept = arrival ? kept.plus(tag) : less(kept, tag);
            return AccountTags.of(kept, null, tags);
        }
        if (tag == null) return h.tags();
        var rows = h.tags().byId();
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
                row[c] = arrival || tags.accountAt(q) ? d : Math.max(0, d);
                zero &= row[c] == 0;
            }
            if (zero) rows.remove(id);
            else rows.put(id, row);
        }
        return new AccountTags(rows);
    }

    final TagSet less(TagSet a, TagSet b) {
        return tags.adopt(tags.less(a.kg(), b.kg()));
    }
}
