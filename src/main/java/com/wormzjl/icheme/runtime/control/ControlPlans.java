package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.runtime.fluid.*;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.machine.ShaftTrain;

import java.util.*;

/**
 * The setpoints the engine reads: each controlled valve's law, each heat side's order (brief 9) and
 * each batch still's firing and reflux (owner decision O1), from each box's last scan. A slice's graph
 * takes them as immutable inputs; a device without a plan keeps its own settings.
 */
final class ControlPlans {
    private final FluidWorldAuthority world;
    private Map<Long, FlowControl.ControlValve> valvePlans = Map.of();
    /** By heat side (brief 9): the order its last heat handle written gives. */
    private Map<Long, HeatOrder> heatPlans = Map.of();
    /** By still pot: its firing (0 to 1) and its reflux ratio (+Infinity closed). */
    private Map<Long, Double> firingPlans = Map.of(), refluxPlans = Map.of();
    /** By column unit: the feed rate a control loop plans, mol/s (W6.3). */
    private Map<Long, Double> columnFeedPlans = Map.of();
    /** By shaft unit (brief 8): its handles' writes in the order written, and the order they give. */
    private Map<Long, Map<ControlOutput, HandleWrite>> driveWrites = Map.of();
    private Map<Long, DriveOrder> drivePlans = Map.of();
    /** By in-line mover (brief 9): its handles' writes, and the order they give. */
    private Map<Long, Map<ControlOutput, HandleWrite>> moverWrites = Map.of();
    private Map<Long, MoverOrder> moverPlans = Map.of();
    /**
     * The movers whose order went since their island last dispatched: the island keeps the controls its last slice solved with
     * (IslandCoordinator), so {@link #apply} puts each one's registration back once, and the shaft plans close it again where a
     * failure or an empty store holds it.
     */
    /**
     * Each running box's handle writes from its last scan, in the boxes' id order (brief 4): a box scans when it is due, so
     * the plans are the union of every box's last writes, in that order (a later box's write of one handle replaces an
     * earlier's, as one map of every box's writes did).
     */
    private final Map<UUID, Map<ControlOutput, HandleWrite>> boxes = new TreeMap<>(Comparator.comparing(UUID::toString));

    ControlPlans(FluidWorldAuthority world) {
        this.world = world;
    }

    boolean isEmpty() {
        return valvePlans.isEmpty()
                && heatPlans.isEmpty()
                && firingPlans.isEmpty()
                && refluxPlans.isEmpty()
                && columnFeedPlans.isEmpty()
                && drivePlans.isEmpty()
                && moverPlans.isEmpty()
                && boxes.isEmpty();
    }

    /** Box {@code box}'s writes from the scan it just made, in place of its last ones; the plans move at {@link #commit()}. */
    void scanned(UUID box, Map<ControlOutput, HandleWrite> writes) {
        // In the order written: the last of a drive's speed, flow and pressure gives its mode (brief 8).
        boxes.put(box, Collections.unmodifiableMap(new LinkedHashMap<>(writes)));
    }

    /** Drops the writes of every box but the {@code running} ones: a box off, held, removed or a DCS keeps no plan. */
    void retain(Set<UUID> running) {
        boxes.keySet().retainAll(running);
    }

    /** Commits the union of every box's last writes ({@link #commit(Map)}) and returns the hosts whose plan changed. */
    Set<Long> commit() {
        var next = new LinkedHashMap<ControlOutput, HandleWrite>();
        for (var writes : boxes.values()) next.putAll(writes);
        return commit(next);
    }

    /** The valve law the last cadence planned for {@code output}, or null. */
    FlowControl.ControlValve valve(long output) {
        return valvePlans.get(output);
    }

    /** The heat order the last cadence planned for side {@code output}, or null: its own control acts (brief 9). */
    HeatOrder heat(long output) {
        return heatPlans.get(output);
    }

    /** The heat handle an order of {@code target} answers: the key of a heat plan kept as the last setpoint (brief 9). */
    static ControlOutput.Kind heatKind(HeatControl.Target target) {
        return switch (target) {
            case OUTLET_TEMPERATURE -> ControlOutput.Kind.HEAT_OUTLET;
            case DUTY -> ControlOutput.Kind.HEAT_DUTY;
            case MANUAL -> ControlOutput.Kind.HEAT_EFFORT;
        };
    }

    /** The order heat handle {@code kind} written {@code value} gives (brief 9); the record refuses a value out of its range. */
    static HeatOrder heatOrder(ControlOutput.Kind kind, double value) {
        return new HeatOrder(switch (kind) {
            case HEAT_OUTLET -> HeatControl.Target.OUTLET_TEMPERATURE;
            case HEAT_DUTY -> HeatControl.Target.DUTY;
            case HEAT_EFFORT -> HeatControl.Target.MANUAL;
            default -> throw new IllegalArgumentException("No heat order for " + kind);
        }, value);
    }

    /**
     * The controller side {@code base}'s own heat law takes for the slice under {@code order} (null for none): the side's own
     * ({@link HeatUnit#controller}) without one, or on an exchanger side, whose order acts on its fitted bypass's valves
     * instead ({@link HeatOrder#trim}, FluidWorldAuthority#operate; owner decision of 2026-12-02); else the order over the side's
     * own path ({@link HeatOrder#over}: a kettle's tubes, an air cooler).
     */
    static HeatControl heatControl(HeatUnit base, HeatOrder order) {
        return order == null || base.physicalBypassOnly() ? base.controller() : order.over(base);
    }

    /** The firing the last cadence planned for still {@code pot}, or null. */
    Double firing(long pot) {
        return firingPlans.get(pot);
    }

    /** The reflux ratio the last cadence planned for still {@code pot}, or null. */
    Double reflux(long pot) {
        return refluxPlans.get(pot);
    }

    /** The order the last cadence planned for shaft unit {@code unit}, or null: its own settings act (brief 8). */
    DriveOrder drive(long unit) {
        return drivePlans.get(unit);
    }

    /** The handle writes shaft unit {@code unit}'s order came from, in the order written; empty for none. */
    Map<ControlOutput, HandleWrite> driveWrites(long unit) {
        return driveWrites.getOrDefault(unit, Map.of());
    }

    /**
     * The order a shaft unit's handle writes give (brief 8): its run where one is written (not 0: run); the last of its speed,
     * flow and pressure written gives the mode and the target; a generator's power its target. A value that is not finite
     * orders nothing.
     */
    static DriveOrder order(Map<ControlOutput, HandleWrite> writes) {
        Boolean running = null;
        ShaftTrain.Mode mode = null;
        double target = Double.NaN;
        for (var e : writes.entrySet()) {
            double v = ((HandleWrite.Value) e.getValue()).value();
            if (!Double.isFinite(v)) continue;
            switch (e.getKey().kind()) {
                case DRIVE_RUN, GENERATOR_RUN -> running = v != 0;
                case DRIVE_SPEED -> { mode = ShaftTrain.Mode.SPEED; target = v; }
                case DRIVE_FLOW -> { mode = ShaftTrain.Mode.REGULATE_FLOW; target = v; }
                case DRIVE_PRESSURE -> { mode = ShaftTrain.Mode.REGULATE_PRESSURE; target = v; }
                case GENERATOR_POWER -> target = v;
                default -> throw new IllegalArgumentException("No drive order for " + e.getKey());
            }
        }
        return new DriveOrder(running, mode, target);
    }

    /** The order the last cadence planned for in-line mover {@code device}, or null: its own settings act (brief 9). */
    MoverOrder mover(long device) {
        return moverPlans.get(device);
    }

    /** The handle writes in-line mover {@code device}'s order came from; empty for none. */
    Map<ControlOutput, HandleWrite> moverWrites(long device) {
        return moverWrites.getOrDefault(device, Map.of());
    }

    /** The order an in-line mover's handle writes give (brief 9): its run where one is written (not 0: on), its set flow. */
    static MoverOrder moverOrder(Map<ControlOutput, HandleWrite> writes) {
        Boolean enabled = null;
        double flow = Double.NaN;
        for (var e : writes.entrySet()) {
            double v = ((HandleWrite.Value) e.getValue()).value();
            if (!Double.isFinite(v)) continue;
            switch (e.getKey().kind()) {
                case MOVER_RUN -> enabled = v != 0;
                case MOVER_FLOW -> flow = v;
                default -> throw new IllegalArgumentException("No mover order for " + e.getKey());
            }
        }
        return new MoverOrder(enabled, flow);
    }

    /** The feed rate the last cadence planned for column unit {@code unit}, mol/s, or null (W6.3). */
    Double columnFeed(long unit) {
        return columnFeedPlans.get(unit);
    }

    /**
     * Takes this cadence's handle writes and returns the outputs whose setpoint changed: each valve's law, heat outlet target
     * and still firing and reflux by host, and each column's feed rate by unit, the lowest where two loops plan one column
     * (W6.3; the column's cycle reads them at its own cadence: no island wakes, and they are not in the changed set), and each
     * shaft unit's order (brief 8: the world marks its train fresh). A diverter's outlet is an engine edit made at its
     * decision, no plan.
     */
    Set<Long> commit(Map<ControlOutput, HandleWrite> next) {
        var nextValves = new HashMap<Long, FlowControl.ControlValve>();
        var nextHeat = new HashMap<Long, HeatOrder>();
        var nextFiring = new HashMap<Long, Double>();
        var nextReflux = new HashMap<Long, Double>();
        var nextColumnFeed = new HashMap<Long, Double>();
        var nextDrive = new LinkedHashMap<Long, Map<ControlOutput, HandleWrite>>();
        var nextMover = new LinkedHashMap<Long, Map<ControlOutput, HandleWrite>>();
        for (var e : next.entrySet()) {
            long host = e.getKey().host();
            switch (e.getValue()) {
                case HandleWrite.Valve valve -> nextValves.put(host, valve.law());
                case HandleWrite.Value value -> {
                    switch (e.getKey().kind()) {
                        // The last of a side's outlet, duty and effort written in a scan is its order (one claim a side).
                        case HEAT_OUTLET, HEAT_DUTY, HEAT_EFFORT -> nextHeat.put(host, heatOrder(e.getKey().kind(), value.value()));
                        case STILL_FIRING -> nextFiring.put(host, value.value());
                        case STILL_REFLUX -> nextReflux.put(host, value.value());
                        case DRIVE_RUN, DRIVE_SPEED, DRIVE_FLOW, DRIVE_PRESSURE, GENERATOR_RUN, GENERATOR_POWER ->
                                nextDrive.computeIfAbsent(host, h -> new LinkedHashMap<>()).put(e.getKey(), value);
                        case MOVER_RUN, MOVER_FLOW -> nextMover.computeIfAbsent(host, h -> new LinkedHashMap<>()).put(e.getKey(), value);
                        default -> throw new IllegalArgumentException("No value plan for " + e.getKey());
                    }
                }
                case HandleWrite.Outlet outlet -> {}
                case HandleWrite.Feed feed -> nextColumnFeed.merge(feed.unit(), feed.molPerSecond(), Math::min);
            }
        }
        var changed = changed(valvePlans, nextValves);
        changed.addAll(changed(heatPlans, nextHeat));
        changed.addAll(changed(firingPlans, nextFiring));
        changed.addAll(changed(refluxPlans, nextReflux));
        var nextOrders = new HashMap<Long, DriveOrder>();
        nextDrive.forEach((unit, writes) -> nextOrders.put(unit, order(writes)));
        changed.addAll(changed(drivePlans, nextOrders));
        drivePlans = Map.copyOf(nextOrders);
        var writes = new HashMap<Long, Map<ControlOutput, HandleWrite>>();
        nextDrive.forEach((unit, w) -> writes.put(unit, Collections.unmodifiableMap(w)));
        driveWrites = Map.copyOf(writes);
        var nextMovers = new HashMap<Long, MoverOrder>();
        nextMover.forEach((device, w) -> nextMovers.put(device, moverOrder(w)));
        changed.addAll(changed(moverPlans, nextMovers));
        moverPlans = Map.copyOf(nextMovers);
        var moverWritten = new HashMap<Long, Map<ControlOutput, HandleWrite>>();
        nextMover.forEach((device, w) -> moverWritten.put(device, Collections.unmodifiableMap(w)));
        moverWrites = Map.copyOf(moverWritten);
        valvePlans = Map.copyOf(nextValves);
        heatPlans = Map.copyOf(nextHeat);
        firingPlans = Map.copyOf(nextFiring);
        refluxPlans = Map.copyOf(nextReflux);
        columnFeedPlans = Map.copyOf(nextColumnFeed);
        return changed;
    }

    private static <T> Set<Long> changed(Map<Long, T> before, Map<Long, T> after) {
        var changed = new HashSet<Long>(before.keySet());
        changed.addAll(after.keySet());
        changed.removeIf(id -> Objects.equals(before.get(id), after.get(id)));
        return changed;
    }

    /**
     * Immutable slice inputs. The original device settings remain facts and resume when the
     * controller is off.
     */
    /**
     * An in-line mover's record at a dispatch (brief 9): its registration's own record {@code own}, with order {@code order} over it
     * where one is in force. A function of the two alone: the kept graph's record never decides it.
     */
    static FlowControl moverStands(FlowControl own, MoverOrder order) {
        return order == null ? own : order.over(own);
    }

    PassiveNetwork apply(PassiveNetwork graph) {
        List<PassiveNetwork.Pipe> changed = null;
        var registered = world.registrations();
        for (int e = 0; e < graph.pipes().size(); e++) {
            var pipe = graph.pipes().get(e);
            long host = graph.reservoirs().get(pipe.first()).id();
            var record = registered.get(host);
            var next = pipe;
            if (record != null
                    && record.device().control() instanceof FlowControl.ControlValve base
                    && pipe.control() instanceof FlowControl.ControlValve) {
                // The cadence's plan (a wired loop's), else the valve's own law where it has its signal, else bare: open.
                var law = ValveSignal.slice(world, host, base, valvePlans.get(host));
                if (!pipe.control().equals(law)) next = next.withControl(law);
            }
            // An in-line mover (a pipe carrying a pump or a compressor, no ports): its record from its registration at every
            // dispatch, with a controller's order over it (brief 9), as a valve's above; nothing is consumed, so a dispatch that
            // is not kept loses nothing. The shaft plans follow (a failed or an unpowered pump closed): they win over the order.
            if (record != null && record.device().ports().isEmpty()
                    && (pipe.control() instanceof FlowControl.Pump || pipe.control() instanceof FlowControl.Compressor)) {
                var stands = moverStands(record.device().control(), moverPlans.get(host));
                if (!stands.equals(pipe.control())) next = next.withControl(stands);
            }
            if (pipe.heat() != null) {
                long physical = pipe.id() - Long.MIN_VALUE / 2;
                var heatRecord = registered.get(physical);
                if (heatRecord != null && heatRecord.device().heat() != null) {
                    var base = heatRecord.device().heat();
                    HeatControl control = heatControl(base, heatPlans.get(physical));
                    var law = pipe.heat();
                    if (law instanceof HeatSide side && !Objects.equals(side.control(), control))
                        next =
                                next.withHeat(
                                        new HeatSide(
                                                side.area(),
                                                side.films(),
                                                side.wall(),
                                                control == null && side.control() != null
                                                        ? base.control().share()
                                                        : side.bypass(),
                                                side.giveBack(),
                                                side.partner(),
                                                side.active(),
                                                control,
                                                side.limit(),
                                                side.routing()));
                    else if (law instanceof AirCooled air
                            && !Objects.equals(air.control(), control))
                        next =
                                next.withHeat(
                                        new AirCooled(
                                                air.area(),
                                                air.air(),
                                                control == null && air.control() != null
                                                        ? base.control().share()
                                                        : air.draught(),
                                                control,
                                                air.limit(),
                                                air.fanLimit()));
                }
            }
            if (next != pipe) {
                if (changed == null) changed = new ArrayList<>(graph.pipes());
                changed.set(e, next);
            }
        }
        return changed == null
                ? graph
                : new PassiveNetwork(graph.reservoirs(), changed, graph.scheduledTransfers());
    }
}
