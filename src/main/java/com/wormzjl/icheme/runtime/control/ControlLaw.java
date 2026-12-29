package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.runtime.fluid.*;
import com.wormzjl.icheme.runtime.instrument.*;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.ProgramCompiler;
import com.wormzjl.icheme.science.control.Scan;
import com.wormzjl.icheme.science.control.Signal;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;

import java.util.*;

/**
 * One local controller's decision at a cadence: the valve law, the heat outlet target, a batch
 * still's firing or reflux, or a diverter valve's outlet it asks for, or the status that says why
 * it asks for none. After the checks every loop takes, the loop runs as a program (batch 2026-12-01-control-system, brief 1):
 * its template ({@link ControlTemplates}) compiled once a settings revision and handle, and scanned once a cadence with the
 * engine's own laws as its regulator ({@link HoldLaws}). A level controller remembers its last inventory sample between
 * cadences and a still's its last correction ({@link HoldLaws.State}); an on/off loop's last switch is its compare's cell in
 * the program's memory. A box with a saved program runs it instead ({@link #run}, brief 3): this class is the plant the
 * run reads ({@link ProgramRun.Plant}), and both forms write a handle by one rule ({@link #write}).
 */
final class ControlLaw implements ProgramRun.Plant {
    /**
     * A controller's result this cadence: its status, and the handle it writes with what it writes there, if anything
     * ({@link HandleWrite}): a valve law, a heat outlet target, a still's firing (0 to 1) or reflux ratio (+Infinity closed),
     * a diverter valve's outlet, or a column's feed rate.
     */
    record Decision(String status, ControlOutput output, HandleWrite write) {
        Decision {
            Objects.requireNonNull(status);
            if (write != null) Objects.requireNonNull(output);
        }

        static Decision noSetpoint(String status) {
            return new Decision(status, null, null);
        }

        static Decision valveLaw(ControlOutput output, FlowControl.ControlValve law) {
            return new Decision("CONTROLLING", output, new HandleWrite.Valve(law));
        }

        static Decision outletTarget(ControlOutput output, double target) {
            return new Decision("CONTROLLING", output, new HandleWrite.Value(target));
        }

        static Decision stillFiring(ControlOutput output, double firing) {
            return new Decision("CONTROLLING", output, new HandleWrite.Value(firing));
        }

        static Decision stillReflux(ControlOutput output, double reflux) {
            return new Decision("CONTROLLING", output, new HandleWrite.Value(reflux));
        }

        static Decision divert(ControlOutput output, int outlet) {
            return new Decision("CONTROLLING", output, new HandleWrite.Outlet(outlet));
        }

        /** An automated shutoff valve's law {@code law}, open or closed (W7): its status says which. */
        static Decision onOff(ControlOutput output, FlowControl.ControlValve law, boolean open) {
            return new Decision(open ? "OPEN" : "CLOSED", output, new HandleWrite.Valve(law));
        }

        /** A column loop's planned feed rate for column unit {@code unit}, mol/s (W6.3). */
        static Decision columnFeed(ControlOutput output, long unit, double feed) {
            return new Decision("CONTROLLING", output, new HandleWrite.Feed(unit, feed));
        }

        /** Whether it asks for a setpoint. */
        boolean sets() {
            return write != null;
        }
    }

    /** A loop's compiled program: the settings revision and handle kind it was built for. State, never saved. */
    private record Compiled(long revision, ControlOutput.Kind kind, ProgramCompiler.Compiled program) {}

    private final FluidWorldAuthority world;
    private final ControlHosts hosts;
    /** The plans in force, a program's last setpoints. */
    private final ControlPlans plans;
    private final HoldLaws.State samples = new HoldLaws.State(new HashMap<>(), new HashMap<>(), new HashMap<>());
    private final Map<UUID, Compiled> programs = new HashMap<>();
    /** Each box program's compiled program, by the box's revision (brief 3). State, never saved. */
    private final Map<UUID, Compiled> saved = new HashMap<>();
    /** The keys of each box program's native pairs' samples ({@link ProgramRun#key}). State, never saved. */
    private final Map<UUID, Set<UUID>> holdKeys = new HashMap<>();
    /**
     * Each loop's program memory (an on/off loop's last switch), and each box program's last memory with its delayed outputs.
     * State, never saved: a program's cells are facts as well ({@link ControlFacts#cells}).
     */
    private final Map<UUID, Scan.Memory> memories = new HashMap<>();
    /** The tick each box program has counted time to ({@link ProgramRun#clock}). State, never saved: after a load the first scan covers 0 s. */
    private final Map<UUID, Long> scannedAt = new HashMap<>();
    /** Each box program's block outputs at its last scan (brief 5), for the operator's view. State, never saved. */
    private final Map<UUID, Map<String, Signal[]>> values = new HashMap<>();
    /** Each box program's alarms raised at its last scan (brief 15). State, never saved; absent where none is raised. */
    private final Map<UUID, List<Scan.Raised>> raised = new HashMap<>();

    ControlLaw(FluidWorldAuthority world, ControlHosts hosts, ControlPlans plans) {
        this.world = world;
        this.hosts = hosts;
        this.plans = plans;
    }

    /**
     * Whether a loop regulates on a reading of {@code kind}; else it answers {@code SELECT A MEASUREMENT}. An alarm is read and
     * shown, never regulated on (batch 2026-11-09-furnace-fuel-power); so is a pollution index (batch
     * 2026-11-15-pollution-system, WP10: a gas interlock is a later batch's) and a power (control system, brief 2).
     */
    static boolean regulated(Sensor.Kind kind) {
        return switch (kind) {
            case PRESSURE, TEMPERATURE, FLOW, LEVEL, SPEED -> true;
            // A composition channel (brief 6) is read by a program, never regulated on by the simple form.
            case ALARM, ANALYSER, POWER, COMPOSITION -> false;
        };
    }

    /**
     * Forgets a controller's samples, its program and its program's memory: its sensor, output, action or switch changed,
     * or it was removed.
     */
    void forget(UUID panel) {
        samples.levels().remove(panel);
        samples.levelDecisions().remove(panel);
        samples.stills().remove(panel);
        programs.remove(panel);
        memories.remove(panel);
        scannedAt.remove(panel);
        values.remove(panel);
        raised.remove(panel);
        saved.remove(panel);
        var keys = holdKeys.remove(panel);
        if (keys != null)
            for (var key : keys) {
                samples.levels().remove(key);
                samples.levelDecisions().remove(key);
                samples.stills().remove(key);
            }
    }

    /**
     * Box {@code panel}'s saved program at this cadence ({@link ProgramRun}): compiled once a revision, scanned on its saved
     * {@code cells} over its last scan's memory.
     */
    ProgramRun.Result run(ControlFacts.Panel panel, Map<UUID, ControlInput> sensors, Map<UUID, Sensor.Reading> readings,
                          Map<String, double[]> cells) {
        var cached = saved.get(panel.id());
        ProgramCompiler.Compiled compiled;
        if (cached != null && cached.revision() == panel.revision()) compiled = cached.program();
        else {
            compiled = panel.program().compile();
            saved.put(panel.id(), new Compiled(panel.revision(), null, compiled));
        }
        var keys = holdKeys.computeIfAbsent(panel.id(), k -> new HashSet<>());
        for (var block : panel.program().program().blocks())
            if (block instanceof Block.Hold) keys.add(ProgramRun.key(panel.id(), block.id()));
        var memory = ProgramRun.memory(cells, memories.getOrDefault(panel.id(), Scan.Memory.EMPTY));
        // The scan covers the process time its readings moved on since the box's last: its timers, ramps and totalizers count that.
        long clock = ProgramRun.clock(this, panel.id(), panel.program(), sensors, readings, world.onlineTick());
        Long last = scannedAt.get(panel.id());
        double seconds = last == null || clock <= last ? 0 : world.time().seconds(clock - last);
        if (last == null || clock > last) scannedAt.put(panel.id(), clock);
        var result = ProgramRun.run(this, panel.id(), panel.revision(), panel.program(), compiled, sensors, readings, memory, seconds);
        memories.put(panel.id(), result.memory());
        values.put(panel.id(), result.values());
        keepRaised(panel.id(), result.alarms());
        return result;
    }

    /** Box {@code panel}'s alarms raised at its program's scan, {@code alarms}: kept until its next scan (brief 15). */
    void keepRaised(UUID panel, List<Scan.Raised> alarms) {
        if (alarms.isEmpty()) raised.remove(panel);
        else raised.put(panel, alarms);
    }

    /**
     * Box {@code panel}'s alarms raised at its program's last scan (brief 15); empty where none is, or it does not run (a box
     * that stops running drops them, {@link #retainRaised}). A program held at OUTPUT CONFLICT or INVALID SETTINGS ({@link
     * #hold}) does not scan: its last scan's alarms stand while it is held, as its last setpoint does.
     */
    List<Scan.Raised> raised(UUID panel) {
        return raised.getOrDefault(panel, List.of());
    }

    /** Drops the raised alarms of every box {@code running} does not hold: a box that does not run raises nothing (brief 15). */
    void retainRaised(Set<UUID> running) {
        raised.keySet().retainAll(running);
    }

    /** Box {@code panel}'s block outputs at its program's last scan, by block id; null before its first (brief 5). */
    Map<String, Signal[]> values(UUID panel) {
        return values.get(panel);
    }

    /**
     * An operator's press of push block {@code block} of box {@code panel}'s program (brief 5): pending in the box's memory until
     * its next scan; whether the program holds such a block.
     */
    boolean press(ControlFacts.Panel panel, String block) {
        var next = ProgramRun.press(panel.program(), memories.getOrDefault(panel.id(), Scan.Memory.EMPTY), block);
        if (next == null) return false;
        memories.put(panel.id(), next);
        return true;
    }

    /** Box {@code panel}'s program held at status {@code status} this cadence: no scan, its handles' plans in force put again. */
    ProgramRun.Result hold(ControlFacts.Panel panel, String status) {
        return ProgramRun.hold(this, panel.program(), status, memories.getOrDefault(panel.id(), Scan.Memory.EMPTY));
    }

    // ---- the plant a program reads (ProgramRun.Plant) -----------------------------------------------------------------------

    @Override
    public boolean wired(UUID panel, long host) {
        return hosts.wired(panel, host);
    }

    @Override
    public PhysicalFluidTopology.Device device(long host) {
        var record = world.registrations().get(host);
        return record == null ? null : record.device();
    }

    /** Host {@code host}'s shaft unit where it is one and no registration (brief 8), else null. */
    @Override
    public ShaftUnit shaft(long host) {
        return world.registrations().containsKey(host) ? null : world.shafts().unit(host);
    }

    /**
     * A drive loop's checks before its law (brief 8), the valve's order without the valve's: its sensor, a reserved unit, the
     * data links, the reading, the unit. The coupling is the law's, on the regulated casing. Null where it may act.
     */
    private String driveChecks(ControlFacts.Panel panel, ControlInput sensor, Sensor.Reading reading) {
        var s = panel.settings();
        if (sensor == null) return ProgramRun.MISSING_DEVICE;
        if (world.controlReserved(s.output())) return ProgramRun.OUTPUT_RESERVED;
        if (!hosts.wired(panel.id(), sensor.key().host()) || !hosts.wired(panel.id(), s.output())) return ProgramRun.NO_DATA_LINK;
        if (reading == null || reading.availability() != Instrument.Availability.AVAILABLE) return ProgramRun.NO_SIGNAL;
        if (sensor.physical() == null && s.unit() == Sensor.Unit.CUBIC_METRE_PER_SECOND && !BuiltInInputs.volumeAvailable(sensor))
            return ProgramRun.UNIT_UNAVAILABLE;
        if (s.unit() != reading.unit() && reading.secondaryUnit().filter(u -> u == s.unit()).isEmpty()) return "UNIT MISMATCH";
        return null;
    }

    /**
     * Whether heat side {@code host}'s fitted bypass cannot act now (brief 9): its trim's published status is UNAVAILABLE, the
     * word the exchanger's page shows ("Bypass control unavailable"). False for a side with no fitted bypass.
     */
    @Override
    public boolean trimUnavailable(long host) {
        var record = world.registrations().get(host);
        if (record == null || record.device().heat() == null || !record.device().heat().fittedBypass()) return false;
        // The fact operate() keeps (the branch available, feed and product tied), not the view's word.
        return !world.trimReady(host);
    }

    @Override
    public long columnLoop(long host) {
        return world.columnLoop(host, hosts.columnMaster(host));
    }

    @Override
    public boolean reserved(long host) {
        return world.controlReserved(host);
    }

    @Override
    public List<ControlOutput> channels(long host) {
        return ControlOutputs.channels(world, hosts, host);
    }

    @Override
    public boolean coupled(long source, long host) {
        return world.controlCoupled(source, host);
    }

    @Override
    public ControlSettings.Action action(long sensorHost, long host) {
        return world.controlAction(sensorHost, host);
    }

    @Override
    public ControlSettings.Action gasAction(long sensorSource, long host) {
        var pocket = world.gasPocket(sensorSource, host, 0, 0);
        return pocket == null || !pocket.feeds() && !pocket.behind() ? null : pocket.behind() ? ControlSettings.Action.OUTLET : ControlSettings.Action.INLET;
    }

    @Override
    public Scan.Regulator nativeLaw(UUID key, ControlSettings settings, ControlInput sensor, Sensor.Reading reading,
                                    ControlOutput output, long unit) {
        return new HoldLaws(world, samples, key, settings, sensor, reading, output, unit);
    }

    @Override
    public double density(long host) {
        var reading = world.instrumentPipeReading(host);
        return reading == null ? Double.NaN : reading.density();
    }

    @Override
    public double standing(ControlOutput output) {
        return switch (output.kind()) {
            case VALVE_MASS_FLOW, VALVE_VOLUME_FLOW, VALVE_PRESSURE -> {
                var reading = world.instrumentPipeReading(output.host());
                if (reading == null) yield Double.NaN;
                yield switch (output.kind()) {
                    case VALVE_MASS_FLOW -> Math.max(0, reading.massFlow());
                    case VALVE_VOLUME_FLOW -> reading.volumeFlow() == null ? Double.NaN : Math.max(0, reading.volumeFlow());
                    default -> reading.pressure();
                };
            }
            default -> {
                var put = inForce(output);
                // A heat side's order may be of its other handle, in another unit: then nothing is known.
                if (put != null && !put.key().equals(output)) yield Double.NaN;
                yield put == null ? own(output) : switch (put.write()) {
                    case HandleWrite.Value held -> held.value();
                    case HandleWrite.Setpoint held -> held.value();
                    case HandleWrite.Valve v -> Double.NaN;
                    case HandleWrite.Outlet o -> Double.NaN;
                    case HandleWrite.Feed feed -> feed.molPerSecond();
                };
            }
        };
    }

    /** The device's own set value of handle {@code output}, which acts while no plan is in force; NaN where it holds none, or it is not read here. */
    private double own(ControlOutput output) {
        var record = world.registrations().get(output.host());
        var device = record == null ? null : record.device();
        return switch (output.kind()) {
            case HEAT_OUTLET, HEAT_EFFORT -> {
                if (device == null || device.heat() == null) yield Double.NaN;
                var own = device.heat().fittedBypass() ? device.heat().trim() : device.heat().control();
                // A side with a temperature to hold finds its effort by itself.
                boolean holds = own.mode() == com.wormzjl.icheme.runtime.fluid.HeatUnit.Mode.OUTLET_TEMPERATURE;
                if (output.kind() == ControlOutput.Kind.HEAT_EFFORT) // The effort is the duty's: a bypass's or a kettle's tubes' share is what goes round.
                    yield holds ? Double.NaN : device.heat().fans() ? own.share() : 1 - own.share();
                yield holds || own.mode() == com.wormzjl.icheme.runtime.fluid.HeatUnit.Mode.FIRING ? own.target() : Double.NaN;
            }
            case REACTOR_QUENCH -> {
                var reactor = record == null ? null : record.spec().reactor();
                var sets = reactor == null ? new double[0] : reactor.quenchSets();
                yield output.index() >= 1 && output.index() <= sets.length ? sets[output.index() - 1] : Double.NaN;
            }
            case ADSORBER_STEP_TIME, ADSORBER_STEP_FEED, ADSORBER_PURGE -> {
                var set = record == null ? null : record.spec().purifier();
                yield set == null ? Double.NaN : output.kind() == ControlOutput.Kind.ADSORBER_STEP_TIME ? set.adsorptionSeconds()
                        : output.kind() == ControlOutput.Kind.ADSORBER_STEP_FEED ? set.feedVolumes() : set.purge();
            }
            case MOVER_FLOW -> device != null && device.control() instanceof FlowControl.Mover mover ? mover.targetVolumeFlow() : Double.NaN;
            case COLUMN_CONDENSER, COLUMN_REFLUX, COLUMN_REBOILER, COLUMN_STEAM, COLUMN_DRAW, COLUMN_PUMPAROUND -> {
                long unit = columnLoop(output.host());
                yield unit == 0 ? Double.NaN : plans.saved(unit, output);
            }
            default -> Double.NaN;
        };
    }

    @Override
    public ProgramRun.Put inForce(ControlOutput output) {
        long host = output.host();
        return switch (output.kind()) {
            case VALVE_MASS_FLOW, VALVE_VOLUME_FLOW, VALVE_PRESSURE, VALVE_SWITCH -> {
                var held = plans.valve(host);
                yield held == null ? null
                        : new ProgramRun.Put(ControlOutput.of(host, ControlOutputs.valveKind(held)), new HandleWrite.Valve(held));
            }
            // A side's order (brief 9): the handle its target answers, one claim of the three.
            case HEAT_OUTLET, HEAT_EFFORT -> {
                var order = plans.heat(host);
                yield order == null ? null : new ProgramRun.Put(ControlOutput.of(host, ControlPlans.heatKind(order.target())),
                        new HandleWrite.Value(order.value()));
            }
            case STILL_FIRING -> value(output, plans.firing(host));
            case STILL_REFLUX -> value(output, plans.reflux(host));
            // A diverter stays where it was set; a column without a plan runs at its own set rate.
            case DIVERTER_OUTLET, COLUMN_FEED -> null;
            // A shaft unit's handles: the write its order came from.
            case DRIVE_RUN, DRIVE_SPEED, DRIVE_FLOW, DRIVE_PRESSURE, GENERATOR_RUN, GENERATOR_POWER -> {
                var write = plans.driveWrites(host).get(output);
                yield write == null ? null : new ProgramRun.Put(output, write);
            }
            // A column's set point (brief 17): the plan in force on its column unit, which the band rule may hold short of the
            // last write.
            case COLUMN_CONDENSER, COLUMN_REFLUX, COLUMN_REBOILER, COLUMN_STEAM, COLUMN_DRAW, COLUMN_PUMPAROUND -> {
                long unit = columnLoop(host);
                var value = unit == 0 ? null : plans.setPlan(ControlPlans.columnKey(unit, output));
                yield value == null ? null : new ProgramRun.Put(output, new HandleWrite.Setpoint(unit, value));
            }
            // A converter's, a desalter's, a boiler's, a tower's, a reactor's or an adsorber set's set point (brief 17; W4.1): its plan in force,
            // a reactor's quench under its own index.
            case CONVERTER_RUN, CONVERTER_RATE, DESALTER_PRESSURE, DESALTER_INTERFACE, DESALTER_FEED, DESALTER_RATIO,
                 BOILER_PRESSURE, BOILER_TDS, TOWER_TDS, REACTOR_QUENCH,
                 ADSORBER_STEP_TIME, ADSORBER_STEP_FEED, ADSORBER_PURGE, ADSORBER_RUN ->
                    value(output, plans.setPlan(output));
            // An in-line mover's handles (brief 9): the write its order came from.
            case MOVER_RUN, MOVER_FLOW -> {
                var write = plans.moverWrites(host).get(output);
                yield write == null ? null : new ProgramRun.Put(output, write);
            }
        };
    }

    private static ProgramRun.Put value(ControlOutput output, Double value) {
        return value == null ? null : new ProgramRun.Put(output, new HandleWrite.Value(value));
    }

    /** Panel {@code panel}'s held hand value at a scan (brief 15): {@link #hand(ProgramRun.Plant, ControlFacts.Panel)} on this plant. */
    Decision hand(ControlFacts.Panel panel) {
        return hand(this, panel);
    }

    /**
     * Panel {@code panel}'s held hand value (brief 15), a value no law computed: the handle its settings' output and hand kind
     * name, closed as a program's handle is ({@link ProgramRun#closure}: its word), else written by the one rule a program's
     * write takes ({@link ProgramRun#write}: {@code INVALID SETTINGS} where refused), status {@code HAND}.
     */
    static Decision hand(ProgramRun.Plant plant, ControlFacts.Panel panel) {
        var s = panel.settings();
        var output = ControlOutput.of(s.output(), s.hand().kind());
        var closed = ProgramRun.closure(plant, panel.id(), output);
        if (closed != null) return Decision.noSetpoint(closed);
        var write = ProgramRun.write(plant, output, s.hand().value(), output.dimension(), output.id(), panel.revision());
        return write == null ? Decision.noSetpoint(ProgramRun.INVALID_SETTINGS) : new Decision(HAND, output, write);
    }

    /** A held hand value's status (brief 15). */
    static final String HAND = "HAND";

    /** Level controller {@code panel}'s last decision, or null. */
    ControlService.LevelDecision levelDecision(UUID panel) {
        return samples.levelDecisions().get(panel);
    }

    Decision decide(ControlFacts.Panel panel, ControlInput sensor, Sensor.Reading reading) {
        var s = panel.settings();
        // A column loop (W6.3): its output is a column's host or a running column's feed boundary valve. It plans the feed
        // rate at the cadence (its sensor may stand on another island), before the valve's own checks.
        long unit = world.columnLoop(s.output(), hosts.columnMaster(s.output()));
        PhysicalFluidTopology.Device device = null;
        // A shaft unit's loop (brief 8): branched on the host's kind first, no valve's branch reads a device it has not.
        var shaft = unit == 0 ? shaft(s.output()) : null;
        if (shaft != null) {
            var refused = driveChecks(panel, sensor, reading);
            if (refused != null) return Decision.noSetpoint(refused);
        } else if (unit != 0) {
            if (sensor == null) return Decision.noSetpoint("MISSING DEVICE");
            if (!hosts.wired(panel.id(), sensor.key().host()) || !hosts.wired(panel.id(), s.output()))
                return Decision.noSetpoint("NO DATA LINK");
            if (reading == null || reading.availability() != Instrument.Availability.AVAILABLE)
                return Decision.noSetpoint("NO SIGNAL");
            if (sensor.kind() != Sensor.Kind.FLOW && sensor.kind() != Sensor.Kind.LEVEL)
                return Decision.noSetpoint("SELECT FLOW OR LEVEL");
            if (s.unit() != reading.unit() && reading.secondaryUnit().filter(u -> u == s.unit()).isEmpty())
                return Decision.noSetpoint("UNIT MISMATCH");
        } else {
            var record = world.registrations().get(s.output());
            if (sensor == null || record == null) return Decision.noSetpoint("MISSING DEVICE");
            if (world.controlReserved(s.output())) return Decision.noSetpoint("OUTPUT RESERVED");
            if (!hosts.wired(panel.id(), sensor.key().host()) || !hosts.wired(panel.id(), s.output()))
                return Decision.noSetpoint("NO DATA LINK");
            // A still's firing and reflux and a diverter valve's outlet (batch 2026-11-09-batch-distiller,
            // owner decisions O1 and O2) act on the reading at the cadence, not inside the solve: their
            // sensor may be on another island (a cut's head temperature switches its line's diverter).
            device = record.device();
            // An automated shutoff valve's loop (batch 2026-11-15-fluid-interfaces, W7, decision D4) switches at the cadence too.
            boolean onOff = device.control() instanceof FlowControl.ControlValve valve && valve.onOffValve();
            boolean cadenced =
                    device.stillPot() || device.kind() == TopologyCompiler.Kind.DIVERTER_VALVE || onOff;
            if (!cadenced && !world.controlCoupled(sensor.source(), s.output()))
                return Decision.noSetpoint("NOT SAME PROCESS");
            if (reading == null || reading.availability() != Instrument.Availability.AVAILABLE)
                return Decision.noSetpoint("NO SIGNAL");
            if (!regulated(sensor.kind()))
                return Decision.noSetpoint("SELECT A MEASUREMENT");
            if (sensor.physical() == null
                    && s.unit() == Sensor.Unit.CUBIC_METRE_PER_SECOND
                    && !BuiltInInputs.volumeAvailable(sensor))
                return Decision.noSetpoint("UNIT UNAVAILABLE");
            if (s.unit() != reading.unit()
                    && reading.secondaryUnit().filter(u -> u == s.unit()).isEmpty())
                return Decision.noSetpoint("UNIT MISMATCH");
        }
        // The handle the settings mean; where there is none, the status the law gave there.
        var output = shaft != null ? ControlOutputs.drive(s, sensor, shaft) : ControlOutputs.resolve(s, sensor, device, unit);
        if (output == null)
            return Decision.noSetpoint(shaft != null ? "SELECT A MEASUREMENT" : unit == 0 && ControlOutputs.noBypass(device) ? ProgramRun.NO_BYPASS_FITTED
                    : sensor.kind() == Sensor.Kind.TEMPERATURE ? "SELECT HEAT OUTLET"
                    : unit == 0 && (BuiltInHosts.heat(device.heat()) || BuiltInHosts.mover(device.control(), !device.ports().isEmpty(), false)) ? "SELECT A MEASUREMENT"
                    : !(device.control() instanceof FlowControl.ControlValve) ? "SELECT CONTROL VALVE" : "READ ONLY SENSOR");
        // A fitted bypass whose valves or ties are not in place says what the trim shows there (brief 9).
        if (output.kind().heat() && trimUnavailable(output.host())) return Decision.noSetpoint(ProgramRun.BYPASS_CONTROL_UNAVAILABLE);
        var compiled = program(panel, output, sensor);
        var memory = memories.getOrDefault(panel.id(), Scan.Memory.EMPTY);
        // An on/off loop's first decision, or one after the loop was forgotten (applyEdits forgets it when its output
        // changes), starts from the valve's own position, the one saved with it.
        if (output.kind() == ControlOutput.Kind.VALVE_SWITCH && memory.cells(ControlTemplates.COMPARE) == null)
            memory = ControlTemplates.switched(memory, s, ((FlowControl.ControlValve) device.control()).massTarget() > 0);
        var laws = new HoldLaws(world, samples, panel.id(), s, sensor, reading, output, unit);
        var pv = Signal.of(measured(s, reading), ControlTemplates.dimension(s.unit()));
        var result = Scan.run(compiled, new Scan.Inputs() {
            @Override
            public Signal tag(UUID tag, Dimension asked) {
                return tag.equals(sensor.instance()) ? pv : null;
            }

            @Override
            public Scan.Regulator regulator() {
                return laws;
            }
        }, memory, world.time().seconds(ControlService.CADENCE));
        // The cells of blocks this program does not hold stay (an on/off loop's switch while its output is another valve).
        memories.put(panel.id(), result.memory().over(memory));
        var signal = result.handles().get(output.id());
        if (signal == null) return Decision.noSetpoint(result.status());
        double value;
        if (signal.good()) value = signal.value();
        else {
            // A law's answer that is not finite. A still's reflux and a column's feed fail to +Infinity (the reflux valve
            // closed; no plan below the column's set rate), as the law answered. A valve's (a target near the top of the
            // double range) builds no law: the valve's own check refuses it, as before.
            var handle = handle(compiled);
            if (handle.fail() == Block.Handle.Fail.VALUE) value = handle.failValue();
            else if (output.kind() == ControlOutput.Kind.VALVE_MASS_FLOW || output.kind() == ControlOutput.Kind.VALVE_VOLUME_FLOW
                    || output.kind() == ControlOutput.Kind.VALVE_PRESSURE)
                value = Double.NaN;
            else return Decision.noSetpoint("NO SIGNAL");
        }
        // The law's answer carries its source: a flow target corrected for the series line is a mass flow.
        return write(output, value, signal.dimension(), device, sensor.instance(), panel.revision(), unit);
    }

    /**
     * The write of {@code value} to handle {@code output}, the one rule a box's loop and its program share (brief 3): a control
     * valve's law, its source the one dimension {@code dimension} names (pressure, volume flow, else mass flow), its other two
     * targets from {@code device}'s own law, its sensor {@code identity} and its revision {@code revision}; an automated
     * shutoff valve open (not 0) or closed; a diverter's straight outlet (0) or first side; a heat outlet's temperature, a
     * still's firing or reflux ratio; column unit {@code unit}'s feed rate. A law the valve's record refuses throws.
     */
    static Decision write(ControlOutput output, double value, Dimension dimension, PhysicalFluidTopology.Device device,
                          UUID identity, long revision, long unit) {
        return switch (output.kind()) {
            case VALVE_MASS_FLOW, VALVE_VOLUME_FLOW, VALVE_PRESSURE -> {
                var law = (FlowControl.ControlValve) device.control();
                var source = dimension == Dimension.PRESSURE ? FlowControl.ValveSource.PRESSURE
                        : dimension == Dimension.VOLUME_FLOW ? FlowControl.ValveSource.VOLUME_FLOW
                        : FlowControl.ValveSource.MASS_FLOW;
                double target = value;
                double p = source == FlowControl.ValveSource.PRESSURE ? target : law.targetPressure();
                double m = source == FlowControl.ValveSource.MASS_FLOW ? target : law.massTarget(),
                        v = source == FlowControl.ValveSource.VOLUME_FLOW ? target : law.volumeTarget();
                yield Decision.valveLaw(output,
                        new FlowControl.ControlValve(source, p, m, v, identity, revision));
            }
            case VALVE_SWITCH -> {
                boolean open = value != 0;
                yield Decision.onOff(output, ((FlowControl.ControlValve) device.control()).withMassTarget(open ? 1 : 0), open);
            }
            // A diverter valve: its straight outlet while the reading stands below the target, its first
            // side outlet at or above it. Two in a line give three cuts.
            case DIVERTER_OUTLET -> Decision.divert(output, value != 0 ? 1 : 0);
            // A heat side's order (brief 9): an effort clamped to 0 to 1 before the order is built; an
            // outlet temperature that is not above 0 K, or a value that is not finite, the order refuses (a status, never a throw
            // in the engine's slice).
            case HEAT_OUTLET, HEAT_EFFORT -> {
                double held = output.kind() == ControlOutput.Kind.HEAT_EFFORT ? Math.clamp(value, 0, 1) : value;
                yield Decision.outletTarget(output, ControlPlans.heatOrder(output.kind(), held).value());
            }
            case STILL_FIRING -> Decision.stillFiring(output, value);
            case STILL_REFLUX -> Decision.stillReflux(output, value);
            case COLUMN_FEED -> Decision.columnFeed(output, unit, value);
            // A shaft unit's handle: an order (brief 8), a run 1 or 0.
            case DRIVE_RUN, GENERATOR_RUN -> new Decision("CONTROLLING", output, new HandleWrite.Value(value != 0 ? 1 : 0));
            case DRIVE_SPEED, DRIVE_FLOW, DRIVE_PRESSURE, GENERATOR_POWER -> new Decision("CONTROLLING", output, new HandleWrite.Value(value));
            // A set flow inside what the mover's own page admits (brief 9); one that is not finite orders nothing.
            case MOVER_FLOW -> {
                if (Double.isNaN(value)) throw new IllegalArgumentException("Invalid mover flow");
                yield new Decision("CONTROLLING", output, new HandleWrite.Value(MoverOrder.admitted(value)));
            }
            case MOVER_RUN -> new Decision("CONTROLLING", output, new HandleWrite.Value(value != 0 ? 1 : 0));
            // A column's set point (brief 17) on column unit {@code unit}, in its Setpoints basis: a reflux and a steam ratio
            // 0 or more; a condenser above 0 K, a draw above 0 and a pumparound other than 0, else refused. Its sign and the
            // whole set the column's own set points check at its read (ColumnOperation.setpoints).
            case COLUMN_CONDENSER, COLUMN_REFLUX, COLUMN_REBOILER, COLUMN_STEAM, COLUMN_DRAW, COLUMN_PUMPAROUND -> {
                if (unit == 0 || !Double.isFinite(value)) throw new IllegalArgumentException("No column set point");
                double held = switch (output.kind()) {
                    case COLUMN_REFLUX, COLUMN_STEAM -> Math.max(0, value);
                    case COLUMN_CONDENSER, COLUMN_DRAW -> {
                        if (!(value > 0)) throw new IllegalArgumentException("A condenser temperature and a draw above 0");
                        yield value;
                    }
                    case COLUMN_PUMPAROUND -> {
                        if (value == 0) throw new IllegalArgumentException("A pumparound duty other than 0");
                        yield value;
                    }
                    default -> value;
                };
                yield new Decision("CONTROLLING", output, new HandleWrite.Setpoint(unit, held));
            }
            // A converter's run (its saved mode, or off) and rate 0 or more; a desalter's feed 0 or more and wash ratio 0 to 1,
            // its pressure and interface above 0. Their bounds on the equipment (a safety valve's set, the vessel's height,
            // the page's most rate) are checked at their read (brief 17, 4.2).
            case CONVERTER_RUN, ADSORBER_RUN -> new Decision("CONTROLLING", output, new HandleWrite.Value(value != 0 ? 1 : 0));
            // A boiler's drum set and a boiler's or a tower's blowdown target above 0 (steam generation,
            // plan 3.9); their bounds on the unit (the least set, the stored set, the target's range) at their read. A
            // reactor's quench flow set 0 or more (W4.1: 0 closes the valve); its valve's capacity bounds it at the read. An adsorber
            // set's step and purge 0 or more; each setting's range bounds it at the read.
            case CONVERTER_RATE, DESALTER_PRESSURE, DESALTER_INTERFACE, DESALTER_FEED, DESALTER_RATIO,
                 BOILER_PRESSURE, BOILER_TDS, TOWER_TDS, REACTOR_QUENCH,
                 ADSORBER_STEP_TIME, ADSORBER_STEP_FEED, ADSORBER_PURGE -> {
                if (!Double.isFinite(value)) throw new IllegalArgumentException("Invalid set point");
                double held = switch (output.kind()) {
                    case DESALTER_RATIO -> Math.clamp(value, 0, 1);
                    case BOILER_PRESSURE, BOILER_TDS, TOWER_TDS -> {
                        if (!(value > 0)) throw new IllegalArgumentException("A drum set and a blowdown target above 0");
                        yield value;
                    }
                    case DESALTER_PRESSURE, DESALTER_INTERFACE -> {
                        if (!(value > 0)) throw new IllegalArgumentException("A pressure and an interface height above 0");
                        yield value;
                    }
                    default -> Math.max(0, value);
                };
                yield new Decision("CONTROLLING", output, new HandleWrite.Value(held));
            }
        };
    }

    /** Panel {@code panel}'s compiled loop on {@code output}: the cached one while its settings revision and handle kind hold. */
    private ProgramCompiler.Compiled program(ControlFacts.Panel panel, ControlOutput output, ControlInput sensor) {
        var cached = programs.get(panel.id());
        if (cached != null && cached.revision() == panel.revision() && cached.kind() == output.kind()) return cached.program();
        var s = panel.settings();
        var compiled = ProgramCompiler.compile(ControlTemplates.of(output, s, sensor), ControlTemplates.catalog(output, s, sensor));
        programs.put(panel.id(), new Compiled(panel.revision(), output.kind(), compiled));
        return compiled;
    }

    /** A template's handle block. */
    private static Block.Handle handle(ProgramCompiler.Compiled compiled) {
        for (var block : compiled.program().blocks())
            if (block instanceof Block.Handle handle) return handle;
        throw new IllegalStateException("A loop's program writes a handle");
    }

    /**
     * A pipe reading's density, kg/m³, from its mass and volume flow; NaN where nothing flows. The magnitudes: a reading's
     * sign is its pipe run's compiled sense.
     */
    static double feedDensity(double massFlow, double volumeFlow) {
        double v = Math.abs(volumeFlow), m = Math.abs(massFlow);
        return v > 1e-12 && m > 1e-12 ? m / v : Double.NaN;
    }

    /** A mass flow on a column's feed, kg/s, in mol/s: over the feed's molar mass, kg/mol (W6.3). */
    static double flowFeed(double massTarget, double molarMass) {
        return Math.max(0, massTarget) / molarMass;
    }

    /** The reading in the settings' unit: its primary value, or its secondary one. */
    private static double measured(ControlSettings s, Sensor.Reading reading) {
        return s.unit() == reading.unit() ? reading.value() : reading.secondary();
    }
}
