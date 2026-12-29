package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.runtime.control.ControlFacts;
import com.wormzjl.icheme.runtime.fluid.IslandCoordinator;
import com.wormzjl.icheme.runtime.fluid.ShaftTrains;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.testworld.HydroUnitRig;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.regex.Pattern;

/** What the reviews of a unit of the reaction test world read and count on its rig, and the switch of an oil pump's box: nothing the game itself asks for. */
final class RigWatch {
    /** A solve that took a worker 5 s or more: its network and its nodes, the tick it solved to, its time, s, whether it was accepted, and then its steps taken and refused (-1 where it was not). */
    record Slow(long network, int nodes, long tick, double seconds, boolean accepted, int taken, int refused) {
    }

    private static final long SLOW = 5_000_000_000L;

    private final HydroUnitRig rig;
    /** By network, what the engine did since a caller cleared it: solves, accepted and rejected substeps, and the advances that took no solve. */
    final Map<Long, long[]> work = new TreeMap<>();
    final List<Slow> slow = new ArrayList<>();
    private final Map<Long, Long> counted = new HashMap<>();

    /** The accepted job of a network that took its worker the longest: its nodes, the tick it solved to, its time, s, and its counters ({@link com.wormzjl.icheme.science.fluid.network.SolveTally#line}). */
    record Job(int nodes, long tick, double seconds, String counters) {
    }

    /** By network, its accepted jobs, and the longest of them. */
    final Map<Long, Integer> accepted = new TreeMap<>();
    final Map<Long, Job> longest = new TreeMap<>();
    /** By network and by thousand ticks of the world, what its solves cost, refused ones with them: solves, passes, state calls. */
    private final Map<Long, TreeMap<Long, long[]>> cost = new TreeMap<>();
    private static final Pattern TALLY = Pattern.compile("^passes=(\\d+) .*?state_calls=(\\d+) ");

    RigWatch(HydroUnitRig rig) {
        this.rig = rig;
    }

    /** Books the networks' last intervals ({@link HydroUnitRig#book}) and counts their solves: called every tick. The world has one listener, the rig's. */
    void book() {
        rig.book(this::count);
    }

    private void count(List<IslandCoordinator.Snapshot> snapshots, Map<Long, IslandCoordinator.Metrics> metrics) {
        for (var s : snapshots) {
            var m = metrics.get(s.id());
            if (m == null || Objects.equals(counted.put(s.id(), m.sequence()), m.sequence())) continue;
            var n = work.computeIfAbsent(s.id(), id -> new long[4]);
            if (m.advance() != IslandCoordinator.Advance.SOLVED) {
                n[3]++;
                continue;
            }
            n[0]++;
            var tally = TALLY.matcher(String.valueOf(rig.plant.world.diagnosticTally(s.id())));
            if (tally.find()) {
                var spent = cost.computeIfAbsent(s.id(), id -> new TreeMap<>()).computeIfAbsent(rig.plant.world.onlineTick() / 1000, k -> new long[3]);
                spent[0]++;
                spent[1] += Long.parseLong(tally.group(1));
                spent[2] += Long.parseLong(tally.group(2));
            }
            int taken = -1, refused = -1;
            if (m.accepted() && s.lastResult().isPresent()) {
                n[1] += taken = s.lastResult().get().acceptedSubsteps();
                n[2] += refused = s.lastResult().get().rejectedSubsteps();
                accepted.merge(s.id(), 1, Integer::sum);
                var job = longest.get(s.id());
                if (job == null || m.workerNanos() / 1e9 > job.seconds()) longest.put(s.id(), new Job(s.graph().reservoirs().size(), m.endTick(), m.workerNanos() / 1e9, rig.plant.world.diagnosticTally(s.id())));
            }
            if (m.workerNanos() >= SLOW) slow.add(new Slow(s.id(), s.graph().reservoirs().size(), m.endTick(), m.workerNanos() / 1e9, m.accepted(), taken, refused));
        }
    }

    /** A line a network: what its solves cost in each thousand ticks, as "from tick: solves/passes/state calls". */
    List<String> costs() {
        var out = new ArrayList<String>();
        cost.forEach((id, spent) -> {
            var line = new StringBuilder("island=" + id + " per_1000_ticks solves/passes/state_calls");
            spent.forEach((k, n) -> line.append(' ').append(1000 * k).append(':').append(n[0]).append('/').append(n[1]).append('/').append(n[2]));
            out.add(line.toString());
        });
        return out;
    }

    /** Whether the pipe {@code host} gives no reading: its network has not solved since it was built. A vessel always has one here. */
    boolean lost(long host) {
        var r = rig.plant.world.registrations().get(host);
        return r != null && r.device().kind() == TopologyCompiler.Kind.PIPE && rig.plant.world.instrumentPipeReading(host) == null;
    }

    /** The oil pumps, which run by a box of their own: the box is called by its pump. */
    List<String> pumps() {
        return rig.motors.keySet().stream().filter(tag -> box(tag) != null).toList();
    }

    private ControlFacts.@Nullable Panel box(String pump) {
        for (var panel : rig.plant.world.controls().facts().panels()) if (panel.program() != null && panel.settings().name().startsWith(pump + " ")) return panel;
        return null;
    }

    /** Pump {@code pump}'s box switched off, as an operator stops the pump (its page has it stand), or on again. */
    void permitted(String pump, boolean on) {
        var box = Objects.requireNonNull(box(pump), pump);
        rig.plant.world.controls().facts().panel(box.edit(box.settings(), box.program().enabled(on)));
    }

    /** The compressors: the machines whose suction has a flowmeter. */
    List<String> compressors() {
        return rig.motors.keySet().stream().filter(tag -> rig.readings.containsKey(tag + " flow")).toList();
    }

    /** The pressure at compressor {@code tag}'s suction meter, Pa, NaN before a reading. */
    double suctionPressure(String tag) {
        var meter = rig.readings.get(tag + " flow");
        for (var sensor : rig.plant.world.instruments().allSensors()) {
            if (!sensor.instance().equals(meter)) continue;
            var reading = rig.plant.world.instrumentPipeReading(sensor.key().host());
            return reading == null ? Double.NaN : reading.pressure();
        }
        return Double.NaN;
    }

    /** {@code tag}'s drive as its page shows it, or null while it has none. */
    ShaftTrains.@Nullable View drive(String tag) {
        var driver = rig.plant.world.shafts().driverOf(rig.tools.fluidId(rig.unit(tag)));
        return driver == null ? null : rig.plant.world.shafts().view(driver.id());
    }

    /** The most holds a run keeps, and the networks held at the last look. */
    private static final int KEPT = 12;
    private final java.util.Set<String> met = new java.util.HashSet<>();
    private int kept;

    /** The world's save as a network of {@code stuck} goes held, for a replay of its solve: the folder {@code holds/} of the run's own. */
    void keep(String run, long now, List<String> stuck) {
        // By the network alone: a hold's words change with every try.
        var networks = stuck.stream().map(s -> s.replaceAll(" HELD.*", "")).toList();
        boolean fresh = !met.containsAll(networks);
        met.clear();
        met.addAll(networks);
        if (!fresh || kept == KEPT) return;
        kept++;
        save(run, now, stuck.toString());
    }

    /** The world's save now, into the folder {@code holds/} of the run's own, and {@code why}. */
    void save(String run, long now, String why) {
        var folder = java.nio.file.Path.of("holds", run + "-" + now).toAbsolutePath();
        // An earlier run's save at the same tick stays as it is.
        for (int n = 2; java.nio.file.Files.exists(folder); n++) folder = java.nio.file.Path.of("holds", run + "-" + now + "-" + n).toAbsolutePath();
        try {
            java.nio.file.Files.createDirectories(folder);
            var world = rig.plant.world;
            var capture = world.capture();
            var store = com.wormzjl.icheme.runtime.fluid.FluidCheckpointStore.directory(folder.resolve("data"), Runnable::run, true);
            store.commit(store.prepare(capture.checkpoint(), java.util.Optional.of(capture.world()), capture.world().onlineTick(), key -> key.on(world.model())));
            com.wormzjl.icheme.IChemE.LOGGER.info("unit_run {} t={} save kept in {} of {}", run, now, folder, why);
            networks(rig, run);
        } catch (RuntimeException | java.io.IOException e) {
            com.wormzjl.icheme.IChemE.LOGGER.warn("unit_run {} t={} no save of the hold", run, now, e);
        }
    }

    /** Every network of {@code rig} in the log, as it stood when a run was given up: each connection with its ends' pressures, bar, and what works it. */
    private static void networks(HydroUnitRig rig, String run) {
        for (var s : rig.plant.world.diagnosticSnapshots()) {
            var nodes = s.graph().reservoirs();
            var out = new StringBuilder();
            var last = s.lastResult().orElse(null);
            for (int k = 0; k < s.graph().pipes().size(); k++) {
                var pipe = s.graph().pipes().get(k);
                var a = nodes.get(pipe.first());
                var b = nodes.get(pipe.second());
                out.append(String.format(java.util.Locale.ROOT, "%n  %d %s %d %.3f %.0fK > %s %d %.3f %.0fK %s %.5f kg/s %s blocked=%d forbidden=%d", pipe.id(), end(a, pipe.firstPort()), a.id(), a.state().pressure() / 1e5, a.state().temperature(), end(b, pipe.secondPort()),
                        b.id(), b.state().pressure() / 1e5, b.state().temperature(), last == null || k >= last.endpointModes().size() ? "?" : last.endpointModes().get(k),
                        last == null || k >= last.endpointFlows().length ? Double.NaN : last.endpointFlows()[k], pipe.control(), pipe.blockedDirections(), pipe.forbiddenDirections()));
            }
            com.wormzjl.icheme.IChemE.LOGGER.info("unit_run {} network island={} status={}{}", run, s.id(), s.status(), out);
        }
    }

    /** What a connection's end is: its node's kind, the port it draws from, the height it stands at and the density of what the node holds, kg/m3. */
    private static String end(com.wormzjl.icheme.science.fluid.network.PassiveNetwork.Reservoir node, com.wormzjl.icheme.science.fluid.network.PassiveNetwork.PhasePort port) {
        return String.format(java.util.Locale.ROOT, "%s %s y%.1f %.1fkg/m3", node.kind(), port, node.elevation(), node.state().mass() / node.state().volume());
    }

    /** The supply {@code stream} of {@code rig} opened or shut. */
    static void supply(HydroUnitRig rig, String stream, boolean on) {
        rig.tools.supply(rig.ends.get(stream), on);
    }

    /** The supply {@code stream} of {@code rig} at {@code pascal}, its contents as they are: a header that lost its pump, whose line stands open. */
    static void header(HydroUnitRig rig, String stream, double pascal) {
        var world = rig.plant.world;
        var r = world.registrations().get(rig.tools.id(rig.ends.get(stream)));
        world.edit(r.device().id(), r.revision(), r.device(), new com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec(r.spec().volume(), r.spec().temperature(), pascal, r.spec().composition()));
    }

    /** The share of {@code compound}, by mass, in what crossed the boundary {@code stream} over its network's last interval; 0 where nothing did. */
    static double share(HydroUnitRig rig, String stream, String compound) {
        long end = rig.tools.id(rig.ends.get(stream));
        for (var snapshot : rig.plant.world.diagnosticSnapshots()) {
            var result = snapshot.lastResult().orElse(null);
            if (result == null) continue;
            var model = rig.plant.world.diagnosticModel(snapshot.id());
            var mass = model.molecularWeights();
            int at = model.components().indexOf(compound);
            double part = 0, all = 0;
            for (var b : result.boundaries()) if (b.nodeId() == end) for (int c = 0; c < mass.length; c++) {
                double kilograms = Math.abs(b.moles()[c]) * mass[c];
                all += kilograms;
                if (c == at) part += kilograms;
            }
            if (all > 0) return part / all;
        }
        return 0;
    }

    /** What the lines' junctions of {@code rig} hold, kg: no stock, filled and dropped by an edit unbooked (owner's decision D46). */
    static double inLines(HydroUnitRig rig) {
        double sum = 0;
        for (var snapshot : rig.plant.world.diagnosticSnapshots()) {
            var mass = rig.plant.world.diagnosticModel(snapshot.id()).molecularWeights();
            for (var node : snapshot.graph().reservoirs()) if (node.junction()) for (int c = 0; c < mass.length; c++) sum += node.inventory().moles()[c] * mass[c];
        }
        return sum;
    }

    /** The sulfur bound in what the lines' junctions of {@code rig} hold, kg. */
    static double sulfurInLines(HydroUnitRig rig) {
        double sum = 0;
        for (var snapshot : rig.plant.world.diagnosticSnapshots()) {
            var tags = rig.plant.world.diagnosticModel(snapshot.id()).tagModel();
            for (var node : snapshot.graph().reservoirs())
                if (node.junction()) sum += (node.inventory().tags() != null ? node.inventory().tags() : tags.defaults(node.inventory().moles())).total(tags.indexOf("sulfur"));
        }
        return sum;
    }

    /** The ground the equipment, pipes and fittings of {@code rig} take, from the base: west, east, north, south, and its height. */
    static String footprint(HydroUnitRig rig) {
        int west = Integer.MAX_VALUE, east = Integer.MIN_VALUE, north = Integer.MAX_VALUE, south = Integer.MIN_VALUE, top = 0;
        var cells = new ArrayList<BlockPos>(rig.plant.devices);
        for (var unit : rig.plant.structures) for (var c : ShapeRasterizer.layout(unit.shape()).shell()) cells.add(unit.origin().offset(c.x(), c.y(), c.z()));
        for (var cell : cells) {
            var at = cell.subtract(rig.plant.base);
            west = Math.min(west, at.getX());
            east = Math.max(east, at.getX());
            north = Math.min(north, at.getZ());
            south = Math.max(south, at.getZ());
            top = Math.max(top, at.getY());
        }
        return "x " + west + ".." + east + " z " + north + ".." + south + " height " + top;
    }
}
