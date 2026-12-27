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
     * Each running box's handle writes from its last scan, in the boxes' id order (brief 4): a box scans when it is due, so
     * the plans are the union of every box's last writes, in that order (a later box's write of one handle replaces an
     * earlier's, as one map of every box's writes did).
     */
    private final Map<UUID, Map<ControlOutput, HandleWrite>> boxes = new TreeMap<>(IdOrder.UUIDS);
    /**
     * By handle (control system brief 17): each set point's plan in force over its saved fact; a column's keyed on its column
     * unit ({@link #columnKey}), a converter's and a desalter's on its vessel, the handle's own host.
     */
    private Map<ControlOutput, Double> setPlans = Map.of();
    /** By column unit: the online tick of its last change of plan (the band rule, 4.3). Engine state, never saved. */
    private final Map<Long, Long> setChanged = new HashMap<>();
    /** A running column unit's saved set points, null for none: what a first write is compared with. */
    private final java.util.function.LongFunction<com.wormzjl.icheme.science.plant.column.Setpoints> saved;
    /** The online tick. */
    private final java.util.function.LongSupplier now;

    ControlPlans(FluidWorldAuthority world) {
        this(world, unit -> null, () -> world == null ? 0 : world.onlineTick());
    }

    /** The plans, with {@code saved} answering a running column unit's saved set points and {@code now} the online tick (brief 17). */
    ControlPlans(FluidWorldAuthority world, java.util.function.LongFunction<com.wormzjl.icheme.science.plant.column.Setpoints> saved,
                 java.util.function.LongSupplier now) {
        this.world = world;
        this.saved = Objects.requireNonNull(saved);
        this.now = Objects.requireNonNull(now);
    }

    boolean isEmpty() {
        return valvePlans.isEmpty()
                && heatPlans.isEmpty()
                && firingPlans.isEmpty()
                && refluxPlans.isEmpty()
                && columnFeedPlans.isEmpty()
                && drivePlans.isEmpty()
                && moverPlans.isEmpty()
                && setPlans.isEmpty()
                && boxes.isEmpty();
    }

    /** Box {@code box}'s writes from the scan it just made, in place of its last ones; the plans move at {@link #commit()}. */
    void scanned(UUID box, Map<ControlOutput, HandleWrite> writes) {
        // In the order written: the last of a drive's speed, flow and pressure gives its mode (brief 8).
        boxes.put(box, Collections.unmodifiableMap(new LinkedHashMap<>(writes)));
    }

    /** Box {@code box}'s writes from its last scan, in the order written; null where it kept none (brief 15: a switch to Hand keeps them). */
    Map<ControlOutput, HandleWrite> last(UUID box) {
        return boxes.get(box);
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
            case MANUAL -> ControlOutput.Kind.HEAT_EFFORT;
        };
    }

    /** The order heat handle {@code kind} written {@code value} gives (brief 9); the record refuses a value out of its range. */
    static HeatOrder heatOrder(ControlOutput.Kind kind, double value) {
        return new HeatOrder(switch (kind) {
            case HEAT_OUTLET -> HeatControl.Target.OUTLET_TEMPERATURE;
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
     * The set point plan in force for {@code key} (brief 17), or null: its saved fact acts. A column's key is {@link #columnKey}, a
     * converter's or a desalter's its handle.
     */
    Double setPlan(ControlOutput key) {
        return setPlans.get(key);
    }

    /** Column unit {@code unit}'s set point plans in force, by key ({@link #columnKey}); empty for none. Immutable. */
    Map<ControlOutput, Double> columnPlans(long unit) {
        // A unit with no plan allocates nothing: the map is made at the first plan found (brief 23).
        HashMap<ControlOutput, Double> out = null;
        for (var e : setPlans.entrySet())
            if (e.getKey().kind().column() && e.getKey().host() == unit) {
                if (out == null) out = new HashMap<>();
                out.put(e.getKey(), e.getValue());
            }
        return out == null ? Map.of() : Map.copyOf(out);
    }

    /** The key a column's set point handle {@code output} is planned under: its kind and index on column unit {@code unit}. */
    static ControlOutput columnKey(long unit, ControlOutput output) {
        return ControlOutput.of(unit, output.kind(), output.index());
    }

    /**
     * {@code saved} with each of a column's plans {@code plans} in place (brief 17, 4.2), by key ({@link #columnKey}). Throws
     * {@link IllegalArgumentException} where the set points refuse a planned value: one they do not hold, or one {@code Setpoints}
     * refuses, or a pumparound's duty of the other sign than its saved one (a cooler never turns heater).
     */
    static com.wormzjl.icheme.science.plant.column.Setpoints planned(com.wormzjl.icheme.science.plant.column.Setpoints saved, Map<ControlOutput, Double> plans) {
        var out = saved;
        for (var e : plans.entrySet()) {
            int j = e.getKey().index() - 1;
            double v = e.getValue();
            out = switch (e.getKey().kind()) {
                case COLUMN_CONDENSER -> out.withCondenserTemperature(v);
                case COLUMN_REFLUX -> out.withRefluxRatio(v);
                case COLUMN_REBOILER -> out.withReboilerPerFeed(v);
                case COLUMN_STEAM -> out.withSteamPerFeed(j, v);
                case COLUMN_DRAW -> out.withDrawPerFeed(j, v);
                case COLUMN_PUMPAROUND -> {
                    if (j >= 0 && j < saved.pumparoundsPerFeed().length && Math.signum(v) != Math.signum(saved.pumparoundsPerFeed()[j]))
                        throw new IllegalArgumentException("pumparound " + (j + 1) + " planned at the other sign of its saved duty");
                    yield out.withPumparoundPerFeed(j, v);
                }
                default -> throw new IllegalArgumentException("No column set point " + e.getKey().kind());
            };
        }
        return out;
    }

    /**
     * The Operation entry's key of a column's set point {@code key} (brief 17: the page's line "Controller:"), as
     * {@code OperationColumn.fields} names it: {@code condenser}, {@code reflux}, {@code reboiler}, {@code steam:j},
     * {@code draw:j}, {@code pumparound:j}, j the index less 1.
     */
    static String entryKey(ControlOutput key) {
        int j = key.index() - 1;
        return switch (key.kind()) {
            case COLUMN_CONDENSER -> "condenser";
            case COLUMN_REFLUX -> "reflux";
            case COLUMN_REBOILER -> "reboiler";
            case COLUMN_STEAM -> "steam:" + j;
            case COLUMN_DRAW -> "draw:" + j;
            case COLUMN_PUMPAROUND -> "pumparound:" + j;
            default -> throw new IllegalArgumentException("No column set point " + key.kind());
        };
    }

    /** A condenser temperature's band, K (brief 17 section 2, item 1: the owner's 1 K). */
    static final double CONDENSER_BAND = 1;
    /** A reflux ratio's, a reboiler duty's and a side draw's band, a share of the value in force (section 2, item 1: 2 %). */
    static final double RATIO_BAND = .02;
    /** A steam ratio's band, a share of the value in force: the column's own drift band for it ({@code DriftBands.STEAM_RATIO}, 2 %). */
    static final double STEAM_BAND = com.wormzjl.icheme.science.plant.column.DriftBands.STEAM_RATIO;
    /** A pumparound duty's band, a share of the value in force: the column's own drift band for it ({@code DriftBands.PUMPAROUND}, 5 %). */
    static final double PUMPAROUND_BAND = com.wormzjl.icheme.science.plant.column.DriftBands.PUMPAROUND;

    /** Whether {@code value} of a column's set point of kind {@code kind} differs from {@code inForce} by more than its band. */
    static boolean outsideBand(ControlOutput.Kind kind, double value, double inForce) {
        double gap = Math.abs(value - inForce);
        return switch (kind) {
            case COLUMN_CONDENSER -> gap > CONDENSER_BAND;
            case COLUMN_REFLUX, COLUMN_REBOILER, COLUMN_DRAW -> gap > RATIO_BAND * Math.abs(inForce);
            case COLUMN_STEAM -> gap > STEAM_BAND * Math.abs(inForce);
            case COLUMN_PUMPAROUND -> gap > PUMPAROUND_BAND * Math.abs(inForce);
            default -> throw new IllegalArgumentException("No band for " + kind);
        };
    }

    /** Set point {@code key}'s saved value on column unit {@code unit}, NaN where it holds none. */
    double saved(long unit, ControlOutput key) {
        return savedValue(saved.apply(unit), key);
    }

    /** Set point {@code key}'s saved value in {@code s} (its kind and index), or NaN where the set points hold none. */
    static double savedValue(com.wormzjl.icheme.science.plant.column.Setpoints s, ControlOutput key) {
        if (s == null) return Double.NaN;
        int j = key.index() - 1;
        return switch (key.kind()) {
            case COLUMN_CONDENSER -> s.condenserTemperature();
            case COLUMN_REFLUX -> s.refluxRatio();
            case COLUMN_REBOILER -> s.reboilerPerFeed();
            case COLUMN_STEAM -> j < s.steamPerFeed().length ? s.steamPerFeed()[j] : Double.NaN;
            case COLUMN_DRAW -> j < s.drawsPerFeed().length ? s.drawsPerFeed()[j] : Double.NaN;
            case COLUMN_PUMPAROUND -> j < s.pumparoundsPerFeed().length ? s.pumparoundsPerFeed()[j] : Double.NaN;
            default -> throw new IllegalArgumentException("No column set point " + key.kind());
        };
    }

    /**
     * Column unit {@code unit}'s plans after this cadence's writes {@code written} (brief 17, 4.3), from {@code inForce}: a
     * written set point its saved set points do not hold plans nothing. A written value replaces the plan in force (the saved
     * value where none is) only where it lies outside its band; and those of one cadence are one change, taken only where
     * the unit's last change is at least one column cycle old. A set point no longer written leaves at once (its holder let
     * go). Returns null where nothing changes.
     */
    private Map<ControlOutput, Double> columnPlans(long unit, Map<ControlOutput, Double> written, Map<ControlOutput, Double> inForce, long tick) {
        var s = saved.apply(unit);
        var next = new HashMap<ControlOutput, Double>();
        boolean moves = false;
        for (var e : written.entrySet()) {
            double reference = inForce.containsKey(e.getKey()) ? inForce.get(e.getKey()) : savedValue(s, e.getKey());
            if (!Double.isFinite(reference)) continue;
            if (inForce.containsKey(e.getKey())) next.put(e.getKey(), reference);
            if (outsideBand(e.getKey().kind(), e.getValue(), reference)) moves = true;
        }
        Long last = setChanged.get(unit);
        boolean due = last == null || tick - last >= com.wormzjl.icheme.runtime.fluid.ColumnOperation.CYCLE_TICKS;
        if (moves && due)
            for (var e : written.entrySet()) {
                double reference = next.containsKey(e.getKey()) ? next.get(e.getKey()) : savedValue(s, e.getKey());
                if (Double.isFinite(reference) && outsideBand(e.getKey().kind(), e.getValue(), reference)) next.put(e.getKey(), e.getValue());
            }
        if (next.equals(inForce)) return null;
        // A change: a write outside its band at a due cycle, or a plan whose holder let go.
        setChanged.put(unit, tick);
        return next;
    }

    /**
     * Takes this cadence's handle writes and returns the outputs whose setpoint changed: each valve's law, heat outlet target
     * and still firing and reflux by host, and each column's feed rate by unit, the lowest where two loops plan one column
     * (W6.3; the column's cycle reads them at its own cadence: no island wakes, and they are not in the changed set), and each
     * shaft unit's order (brief 8: the world marks its train fresh). A diverter's outlet is an engine edit made at its
     * decision, no plan. A converter's and a desalter's set points by host; a column's set points by its band rule
     * ({@link #columnPlans(long, Map, Map, long)}, brief 17), read at its own cycle as its feed is: not in the changed set.
     */
    Set<Long> commit(Map<ControlOutput, HandleWrite> next) {
        var nextValves = new HashMap<Long, FlowControl.ControlValve>();
        var nextHeat = new HashMap<Long, HeatOrder>();
        var nextFiring = new HashMap<Long, Double>();
        var nextReflux = new HashMap<Long, Double>();
        var nextColumnFeed = new HashMap<Long, Double>();
        var nextDrive = new LinkedHashMap<Long, Map<ControlOutput, HandleWrite>>();
        var nextMover = new LinkedHashMap<Long, Map<ControlOutput, HandleWrite>>();
        var nextSet = new HashMap<ControlOutput, Double>();
        var nextColumnSet = new TreeMap<Long, Map<ControlOutput, Double>>();
        for (var e : next.entrySet()) {
            long host = e.getKey().host();
            switch (e.getValue()) {
                case HandleWrite.Valve valve -> nextValves.put(host, valve.law());
                case HandleWrite.Value value -> {
                    switch (e.getKey().kind()) {
                        // The last of a side's outlet and effort written in a scan is its order (one claim a side).
                        case HEAT_OUTLET, HEAT_EFFORT -> nextHeat.put(host, heatOrder(e.getKey().kind(), value.value()));
                        case STILL_FIRING -> nextFiring.put(host, value.value());
                        case STILL_REFLUX -> nextReflux.put(host, value.value());
                        case DRIVE_RUN, DRIVE_SPEED, DRIVE_FLOW, DRIVE_PRESSURE, GENERATOR_RUN, GENERATOR_POWER ->
                                nextDrive.computeIfAbsent(host, h -> new LinkedHashMap<>()).put(e.getKey(), value);
                        case MOVER_RUN, MOVER_FLOW -> nextMover.computeIfAbsent(host, h -> new LinkedHashMap<>()).put(e.getKey(), value);
                        // A converter's, a desalter's, a boiler's, a tower's and a reactor's set points (brief 17; steam generation,
                        // plan 3.9; W4.1): no band; a reactor's quench keyed with its index, one plan for each distributor.
                        case CONVERTER_RUN, CONVERTER_RATE, DESALTER_PRESSURE, DESALTER_INTERFACE, DESALTER_FEED, DESALTER_RATIO,
                             BOILER_PRESSURE, BOILER_TDS, TOWER_TDS, REACTOR_QUENCH,
                             ADSORBER_STEP_TIME, ADSORBER_STEP_FEED, ADSORBER_PURGE, ADSORBER_RUN ->
                                nextSet.put(e.getKey(), value.value());
                        default -> throw new IllegalArgumentException("No value plan for " + e.getKey());
                    }
                }
                case HandleWrite.Outlet outlet -> {}
                case HandleWrite.Feed feed -> nextColumnFeed.merge(feed.unit(), feed.molPerSecond(), Math::min);
                case HandleWrite.Setpoint set -> nextColumnSet.computeIfAbsent(set.unit(), u -> new HashMap<>()).put(columnKey(set.unit(), e.getKey()), set.value());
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
        for (var key : union(setPlans.keySet(), nextSet.keySet()))
            if (!key.kind().column() && !Objects.equals(setPlans.get(key), nextSet.get(key))) changed.add(key.host());
        setPlans = setPlans(nextSet, nextColumnSet, now.getAsLong());
        return changed;
    }

    /**
     * The set point plans after a cadence (brief 17): the converters' and desalters' as written ({@code written}); each column's
     * by its band rule from its plans in force, for every column written ({@code columns}, by unit) or holding a plan, at online
     * tick {@code tick}. Immutable.
     */
    private Map<ControlOutput, Double> setPlans(Map<ControlOutput, Double> written, Map<Long, Map<ControlOutput, Double>> columns, long tick) {
        var out = new HashMap<>(written);
        var units = new TreeSet<>(columns.keySet());
        for (var key : setPlans.keySet()) if (key.kind().column()) units.add(key.host());
        for (long unit : units) {
            var inForce = columnPlans(unit);
            var next = columnPlans(unit, columns.getOrDefault(unit, Map.of()), inForce, tick);
            out.putAll(next == null ? inForce : next);
        }
        // A column that holds no plan and runs no cycle soon forgets its last change.
        setChanged.keySet().removeIf(unit -> !units.contains(unit) && tick - setChanged.get(unit) >= com.wormzjl.icheme.runtime.fluid.ColumnOperation.CYCLE_TICKS);
        return Map.copyOf(out);
    }

    private static <T> Set<T> union(Set<T> a, Set<T> b) {
        var out = new HashSet<>(a);
        out.addAll(b);
        return out;
    }

    private static <T> Set<Long> changed(Map<Long, T> before, Map<Long, T> after) {
        var changed = new HashSet<Long>(before.keySet());
        changed.addAll(after.keySet());
        changed.removeIf(id -> Objects.equals(before.get(id), after.get(id)));
        return changed;
    }

    /**
     * An in-line mover's record at a dispatch (brief 9): its registration's own record {@code own}, with order {@code order} over it
     * where one is in force. A function of the two alone: the kept graph's record never decides it.
     */
    static FlowControl moverStands(FlowControl own, MoverOrder order) {
        return order == null ? own : order.over(own);
    }

    /**
     * Immutable slice inputs. The original device settings remain facts and resume when the
     * controller is off.
     */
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
                                                side.routing(),
                                                null,
                                                side.bound()));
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
