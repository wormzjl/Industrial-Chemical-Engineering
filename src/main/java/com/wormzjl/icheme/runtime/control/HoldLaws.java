package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.runtime.fluid.*;
import com.wormzjl.icheme.runtime.instrument.*;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.Scan;
import com.wormzjl.icheme.science.control.Signal;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.math.DeterministicMath;

import java.util.*;

/**
 * The engine's own laws for a control box's {@link Block.Hold} (batch 2026-12-01-control-system, brief 1 step 3;
 * CONTROL_SYSTEM_PLAN.md section 5, the native and balance laws), moved from {@code ControlLaw.decide} with every operation
 * and its order: a control valve's flow (the series correction), pressure (the intervening line's loss) and level (the
 * inventory balance, {@link InventoryControl}), and the pressure of a gas space a valve feeds (the same balance on its gas, S49);
 * a heat outlet's target; a still's firing or reflux; a column's feed. One
 * per decision: it holds the key and settings, sensor, reading and handle it answers for. Each law answers the setpoint, or
 * as a refusal the status the law gave there. The level and still samples are {@link State}, which {@code ControlLaw} keeps
 * between cadences by key (a hold's cells cannot hold them); the hold's limits are infinite and none of these laws reads
 * them. A box's one loop is keyed by the box's id and runs on its settings; a native pair of a box's program (brief 3,
 * {@link ProgramRun}) by a key derived from the box's and the hold block's ids, on the settings the pair stands for.
 * <p>
 * <p>
 * Where check valves stand between the sensor and the output ({@link CheckPath}, batch 2026-12-25-amine-absorption) the two are in networks solved apart, and what
 * the output does shows at the sensor a cadence or more later. Each law then reads each network's part in that network: what the valves pass before and
 * behind them, their two pressures, what stands in them. So a flow and a pressure loop do not answer their own move a second time, with the same
 * gain; a level, which sums up what comes and goes, takes the part of its error back that an answer so late allows ({@link #SHARE},
 * {@link #ROUND_SHARE}). Inside one network nothing of this applies.
 * <p>
 * The pv and sp the hold gets are the reading in the settings' unit and the target, the same doubles the laws read before.
 * A control valve's answer carries the valve source in its dimension: the flow law's series correction turns a volume
 * target into a mass flow one.
 */
final class HoldLaws implements Scan.Regulator {
    /**
     * A level controller's last sample: its sensor and output, the reading's tick and inventory, what the island booked
     * through the actuator at that tick (null where none is), and the flow it asked for (the output in force). The inventory
     * and the flow are a volume, or a mass where {@code mass} holds (a column's feed, a gas pocket); a sample of the other is no history.
     * A gas pocket's ({@link #fill}) is what it stood over its set {@code set}, by its vessels {@code pocket} ({@link GasPocket#members}), with {@code drawn} kg/s its machines would have drawn more at the set; a level's are 0.
     * {@code stock}: what stood in the check valves between the two, kg; NaN inside one network.
     */
    record LevelSample(UUID sensor, long output, boolean mass, long pocket, double set, long tick, double inventory, double drawn, double taken, IslandCoordinator.Transported booked, double requested, double stock) {}

    /** A still controller's last correction: its pot, handle and target, the reading's tick and the setpoint. */
    record StillSample(long output, boolean firing, double target, long tick, double value) {}

    /** The laws' samples by key, kept between cadences: state, never saved. */
    record State(Map<UUID, LevelSample> levels, Map<UUID, ControlService.LevelDecision> levelDecisions, Map<UUID, StillSample> stills) {}

    /** What a valve's pressure law and the inventory balance ask of the world: {@link FluidWorldAuthority}'s own answers, or a network's alone. */
    interface Process {
        /** The action the lines give a valve on a sensor's host, or null. */
        ControlSettings.Action action(long sensorHost, long valve);

        FluidWorldAuthority.InstrumentReading reading(long device);

        GasPocket gas(long sensorSource, long valve, double measured, double set);

        IslandCoordinator.Transported transported(long actuator);

        long onlineTick();

        com.wormzjl.icheme.science.fluid.SimulationTime time();

        /** What the check valves between a sensor and an output have under way for a reading of tick {@code tick}; null inside one network. */
        default CheckPath path(long sensorSource, long output, long tick) { return null; }

        /** What a level's loop on device {@code actuator} counts, or null. */
        default LevelRead level(long vessel, long actuator) { return null; }

        /** {@link FluidWorldAuthority#denseWeight}. */
        default double denseWeight(long vessel) { return Double.NaN; }

        /** The machine a driver regulates, or null. */
        default ShaftTrains.Machine machine(long driver) { return null; }

        /** Whether a sensor and an output stand on one process. */
        default boolean coupled(long sensorSource, long output) { return true; }

        static Process of(FluidWorldAuthority world) {
            return world == null ? null : new Process() {
                public ControlSettings.Action action(long sensorHost, long valve) { return world.controlAction(sensorHost, valve); }
                public FluidWorldAuthority.InstrumentReading reading(long device) { return world.instrumentPipeReading(device); }
                public GasPocket gas(long sensorSource, long valve, double measured, double set) { return world.gasPocket(sensorSource, valve, measured, set); }
                public IslandCoordinator.Transported transported(long actuator) { return world.transported(actuator); }
                public long onlineTick() { return world.onlineTick(); }
                public com.wormzjl.icheme.science.fluid.SimulationTime time() { return world.time(); }
                public CheckPath path(long sensorSource, long output, long tick) { return world.controlPath(sensorSource, output, tick); }
                public LevelRead level(long vessel, long actuator) { return world.levelRead(vessel, actuator); }
                public double denseWeight(long vessel) { return world.denseWeight(vessel); }
                public ShaftTrains.Machine machine(long driver) { return world.shafts().machine(driver); }
                public boolean coupled(long sensorSource, long output) { return world.controlCoupled(sensorSource, output); }
            };
        }
    }

    /** Below this, kg/s, a still is taken to give no distillate. */
    private static final double FLOWING = 1e-9;

    private final FluidWorldAuthority world;
    private final Process process;
    private final State state;
    private final UUID key;
    private final ControlSettings settings;
    private final ControlInput sensor;
    private final Sensor.Reading reading;
    private final ControlOutput output;
    private final long unit;

    /**
     * The laws of the decision keyed {@code key} on {@code settings} (unit, action, output), on {@code sensor}'s
     * {@code reading} for handle {@code output}; {@code unit} the column unit of a column loop, else 0.
     */
    HoldLaws(FluidWorldAuthority world, State state, UUID key, ControlSettings settings, ControlInput sensor,
             Sensor.Reading reading, ControlOutput output, long unit) {
        this(world, Process.of(world), state, key, settings, sensor, reading, output, unit);
    }

    /** The laws on {@code process}; without a {@code world} a still's, a column's and an in-line mover's laws have nothing to read. */
    HoldLaws(FluidWorldAuthority world, Process process, State state, UUID key, ControlSettings settings, ControlInput sensor,
             Sensor.Reading reading, ControlOutput output, long unit) {
        this.world = world;
        this.process = process;
        this.state = state;
        this.key = key;
        this.settings = settings;
        this.sensor = sensor;
        this.reading = reading;
        this.output = output;
        this.unit = unit;
    }

    @Override
    public Scan.Regulated hold(Block.Hold block, Signal pv, Signal sp, double[] cells, double seconds) {
        return switch (output.kind()) {
            // Native outlet control already solves bypass/fans/firing against the finite heat curves.
            case HEAT_OUTLET -> Scan.Regulated.of(Signal.of(sp.value(), Dimension.TEMPERATURE));
            case MOVER_FLOW -> mover(pv.value(), sp.value());
            case STILL_FIRING, STILL_REFLUX -> still(pv.value(), sp.value());
            case COLUMN_FEED -> column(sp.value());
            case VALVE_MASS_FLOW, VALVE_VOLUME_FLOW, VALVE_PRESSURE -> valve(block, pv.value(), sp.value());
            case DRIVE_SPEED, DRIVE_FLOW, DRIVE_PRESSURE, GENERATOR_POWER -> drive(pv.value(), sp.value());
            // A run takes a program's state wire only (brief 8).
            // An effort is held by the search law in a program (no native pair resolves to it).
            // A set point (brief 17) is held by the search law in a program: ControlOutputs.resolve names none, so no native
            // pair resolves to it.
            case VALVE_SWITCH, DIVERTER_OUTLET, DRIVE_RUN, GENERATOR_RUN, HEAT_EFFORT, MOVER_RUN,
                 COLUMN_CONDENSER, COLUMN_REFLUX, COLUMN_REBOILER, COLUMN_STEAM, COLUMN_DRAW, COLUMN_PUMPAROUND,
                 CONVERTER_RUN, CONVERTER_RATE, DESALTER_PRESSURE, DESALTER_INTERFACE, DESALTER_FEED, DESALTER_RATIO,
                 BOILER_PRESSURE, BOILER_TDS, TOWER_TDS, REACTOR_QUENCH,
                 ADSORBER_STEP_TIME, ADSORBER_STEP_FEED, ADSORBER_PURGE, ADSORBER_RUN ->
                    throw new IllegalStateException("No hold acts on " + output.kind());
        };
    }

    private Scan.Regulated refusal(String status) {
        return Scan.Regulated.refusal(status, output.dimension());
    }

    /**
     * A control valve's law on its sensor: FLOW its target, corrected for the series line where both flow; PRESSURE the
     * upstream node's pressure that holds the sensor's, or on a valve that lets gas in ({@link #fill}) the mass flow that does; LEVEL the balancing volume flow. {@code measured} is the reading in
     * the settings' unit, {@code goal} the target.
     */
    private Scan.Regulated valve(Block.Hold block, double measured, double goal) {
        var s = settings;
        if (sensor.kind() == Sensor.Kind.LEVEL || sensor.kind() == Sensor.Kind.PRESSURE) {
            var action = process.action(sensor.key().host(), s.output());
            if (action != null && action != s.action())
                return refusal("CHECK FLOW DIRECTION");
        }
        var source = FlowControl.ValveSource.MASS_FLOW;
        double target = goal;
        switch (sensor.kind()) {
            case FLOW -> {
                source =
                        s.unit() == Sensor.Unit.CUBIC_METRE_PER_SECOND
                                ? FlowControl.ValveSource.VOLUME_FLOW
                                : FlowControl.ValveSource.MASS_FLOW;
                var output = process.reading(s.output());
                if (reading.value() < -1e-10) return refusal("REVERSE FLOW");
                var path = path(s.output());
                if (path != null) {
                    if (output != null && reading.value() > 1e-10 && measured > 1e-12) {
                        source = FlowControl.ValveSource.MASS_FLOW;
                        target = across(goal * reading.value() / measured, reading.value(), Math.max(0, output.massFlow()), path);
                    }
                } else if (output != null && reading.value() > 1e-10 && output.massFlow() > 1e-10) {
                    if (measured > 1e-12) {
                        source = FlowControl.ValveSource.MASS_FLOW;
                        target = goal * output.massFlow() / measured;
                    }
                }
            }
            case PRESSURE -> {
                if (s.action() == ControlSettings.Action.INLET) return fill(block, measured, goal);
                var local = process.reading(s.output());
                if (local == null) return refusal("NO SIGNAL");
                var path = path(s.output());
                source = FlowControl.ValveSource.PRESSURE;
                // The native valve holds its upstream node. Correct the intervening line's measured
                // pressure loss, each network's part in that network.
                target = Math.max(1, (path == null ? local.pressure() : local.pressure() + path.step()) + goal - measured);
            }
            case LEVEL -> {
                var output = process.reading(s.output());
                return level(goal, s.output(), output == null || output.volumeFlow() == null ? Double.NaN : output.volumeFlow(), s.action() == ControlSettings.Action.OUTLET);
            }
            default -> {
                return refusal("READ ONLY SENSOR");
            }
        }
        var dimension = switch (source) {
            case PRESSURE -> Dimension.PRESSURE;
            case VOLUME_FLOW -> Dimension.VOLUME_FLOW;
            default -> Dimension.MASS_FLOW;
        };
        return Scan.Regulated.of(Signal.of(target, dimension));
    }

    /** What the check valves between the sensor and output {@code output} have under way at the reading, or null inside one network. */
    private CheckPath path(long output) {
        return process.path(sensor.source(), output, reading.tick());
    }

    /**
     * The mass flow, kg/s, an output behind or before check valves passes to bring its meter to {@code goal}, where the meter reads {@code metered} and the output passes {@code flow}
     * now. What the meter reads over what the valves pass on its side is the take of the branches there, and so between the valves and the output on the other: the goal less
     * both. On one plain line that is the goal itself, whatever is still on its way; at rest it is the output's flow and all the meter is off by.
     */
    static double across(double goal, double metered, double flow, CheckPath path) {
        return Math.max(0, goal - metered + path.carried() + flow);
    }

    /**
     * The mass flow through a valve that lets gas into the space the sensor reads which brings its pressure from {@code measured} to {@code set} Pa (S49 of batch
     * 2026-12-25-amine-absorption): the level's balance ({@link #level}) on the gas of the pocket the space belongs to ({@link GasPocket}). What the
     * pocket takes that the valve does not actuate (a reaction, a solution, a purge) shows in that balance, so the flow comes out equal to it. Loops that fill
     * one pocket share what it is off by. Within the hold's limits; below 0 there is none, for a valve takes nothing back.
     *
     * <p>A machine that draws from the space takes a volume, so at the set it takes more mass than the balance has seen: that is added. On lines alone, a
     * recycle compressor's suction, it is all there is to correct by, and with the machine standing nothing takes the gas and none is asked. What a machine draws
     * more comes round again where it works on a loop, and would then be asked for twice: so a change of the draw is carried on a reading ahead, which
     * asks less while it grows. Without that a loop swings for good (MAKEUP_PRESSURE_REVIEW.md section 6).</p>
     */
    private Scan.Regulated fill(Block.Hold block, double measured, double set) {
        var pocket = process.gas(sensor.source(), settings.output(), measured, set);
        if (pocket == null || !pocket.room()) return refusal("NO GAS BALANCE");
        if (pocket.behind()) return refusal("CHECK FLOW DIRECTION");
        var valve = process.reading(settings.output());
        double flow = valve == null ? 0 : Math.max(0, valve.massFlow());
        // What came in since the last sample less what the pocket took: how much less it is below the set of then.
        var before = state.levels().get(key);
        var then = before == null || before.pocket() == 0 || before.set() == set ? pocket : process.gas(sensor.source(), settings.output(), measured, before.set());
        double gained = before == null || before.pocket() != pocket.members() || then == null ? 0 : -then.below() - before.inventory();
        // What the machines lack by the next reading, their draw's change carried on: it comes round again where they work on a loop.
        double drawn = pocket.drawn() + (before == null || before.pocket() != pocket.members() || then == null ? 0 : then.drawn() - before.drawn());
        if (!pocket.draws() && !(pocket.below() != 0 || pocket.held() > 0)) {
            state.levels().remove(key);
            return Scan.Regulated.of(Signal.of(0, Dimension.MASS_FLOW));
        }
        var path = path(settings.output());
        double asked = level(settings.output(), pocket.held(), Math.max(0, pocket.held() + (pocket.round() || path != null && path.row() > 1 ? ROUND_SHARE : SHARE) * pocket.lack()), flow, false, true,
                new Filled(pocket.members(), set, -pocket.below(), gained, pocket.drawn(), pocket.round() ? 0 : SHARE * drawn, pocket.round()));
        // The hold's limits are in its output's unit; on a pressure's there is none for a flow.
        double each = block.out() == Dimension.MASS_FLOW ? 1 : block.out() == Dimension.VOLUME_FLOW && valve != null ? valve.density() : Double.NaN;
        if (each > 0) asked = Math.max(0, Math.clamp(asked, block.low() * each, block.high() * each));
        return Scan.Regulated.of(Signal.of(asked, Dimension.MASS_FLOW));
    }

    /** The gas pocket a balance is on: its vessels, its set, Pa, the gas it stands over that and has gained since the loop's last sample, kg; what its machines would draw more at the set, and what is asked for that, kg/s; whether the valve's gas comes to it only by going round ({@link GasPocket#round}). */
    private record Filled(long pocket, double set, double over, double gained, double drawn, double more, boolean round) {}

    /**
     * The part of the gas a pocket lacks that one decision brings. A valve's flow acts up to a cadence after the reading it was asked on: with the whole
     * lack each time the loop would answer its own correction for good (its poles at that delay are those of z² - z + share). A quarter is the most that does not
     * overshoot there: an error halves in a cadence, z = ½ twice; with no delay it falls to three quarters. A level loop across one check valve, whose answer comes as late, takes the
     * same part of its error, and one across two or more {@link #ROUND_SHARE}: with all of it the loop swings for good (CHECK_VALVE_CUT_PLAN.md section 15).
     */
    static final double SHARE = .25;
    /** The part of its correction a drive on its discharge pressure takes in a cadence across two check valves in a row (CHECK_VALVE_CUT_PLAN.md section 15). */
    static final double TWO_PART = .5;
    /**
     * The same for a valve whose gas goes round before it is read ({@link GasPocket#round}: a make-up behind the recycle compressor, that a reactor takes first), and the part of its estimate of what
     * the pocket takes that one cadence renews. Such gas comes some cadences late, so a balance over one would answer the loop's own moves for good: U-300's swung by 0.2 bar, nine cadences
     * round (batch 2026-12-25-amine-absorption). These are stable for gas that comes up to seven cadences late, mixed over one to eight, at any draw a loop's compressor has.
     */
    static final double ROUND_SHARE = .05, ROUND_PART = .1;

    /** How many loops fill gas pocket {@code pocket}, this one among them: those whose last sample, of this cadence or the one before, counted the same vessels through another valve. */
    private int filling(long pocket) {
        int loops = 1;
        for (var other : state.levels().values())
            if (other.pocket() == pocket && other.output() != settings.output() && other.tick() + 2L * ControlService.CADENCE >= reading.tick()) loops++;
        return loops;
    }

    /**
     * A drive's law (brief 8), each line the valve's with the regulated casing in the valve's place: FLOW the casing's flow
     * corrected for the series line; PRESSURE, on the casing's discharge side, the discharge pressure that holds the sensor's;
     * LEVEL the balancing volume flow through the casing, on the action the topology gives; its own speed and a generator's
     * own power the target. The casing's flow, pressure and density are its duty sample's (ShaftTrains.Machine), the ones its
     * own regulation measures. {@code measured} the reading in the settings' unit, {@code goal} the target.
     */
    private Scan.Regulated drive(double measured, double goal) {
        var s = settings;
        if (output.kind() == ControlOutput.Kind.DRIVE_SPEED || output.kind() == ControlOutput.Kind.GENERATOR_POWER)
            return Scan.Regulated.of(Signal.of(goal, output.dimension()));
        var machine = process.machine(output.host());
        if (machine == null) return refusal(ProgramRun.MISSING_DEVICE);
        if (machine.word() != null) return refusal(machine.word());
        if (!process.coupled(sensor.source(), machine.fluid())) return refusal(ProgramRun.NOT_SAME_PROCESS);
        var side = process.action(sensor.key().host(), machine.fluid());
        var path = path(machine.fluid());
        return switch (sensor.kind()) {
            case FLOW -> driveFlow(reading.value(), measured, goal, s.unit(), machine.flow(), machine.density(), path);
            case PRESSURE -> drivePressure(side, machine.pressure(), path, measured, goal);
            // The valve's balance with the casing as the actuator: the pump fills (INLET) or empties (OUTLET) the vessel, as the
            // topology gives it, else as the settings say.
            case LEVEL -> level(goal, machine.fluid(), machine.flow(), (side != null ? side : s.action()) == ControlSettings.Action.OUTLET);
            default -> refusal("READ ONLY SENSOR");
        };
    }

    /**
     * An in-line mover's law (brief 9), each line the valve's with the mover's own pipe in the valve's place: FLOW its set flow
     * corrected for the series line ({@link #driveFlow}, on the pipe's own volume flow and density); LEVEL the balancing volume
     * flow through the mover's pipe ({@link #level}, its booked volume as a valve's), on the action the topology gives.
     */
    private Scan.Regulated mover(double measured, double goal) {
        var s = settings;
        long host = output.host();
        var pipe = world.instrumentPipeReading(host);
        var side = world.controlAction(sensor.key().host(), host);
        return switch (sensor.kind()) {
            case FLOW -> {
                if (pipe == null || pipe.volumeFlow() == null) yield refusal(ProgramRun.NO_SIGNAL);
                double volume = pipe.volumeFlow(), density = ControlLaw.feedDensity(pipe.massFlow(), volume);
                yield driveFlow(reading.value(), measured, goal, s.unit(), volume, density, path(host));
            }
            case LEVEL -> level(goal, host, pipe == null || pipe.volumeFlow() == null ? Double.NaN : pipe.volumeFlow(), (side != null ? side : s.action()) == ControlSettings.Action.OUTLET);
            default -> refusal("READ ONLY SENSOR");
        };
    }

    /**
     * A drive's FLOW law (brief 8), a control valve's with the casing in its place: where both flow, the casing's flow
     * {@code machineFlow}, m3/s, times goal over measured (the ratio has no unit); where nothing flows a volume goal as it is
     * and a mass goal over the casing's suction density {@code density}, kg/m3, NO SIGNAL with none. A reverse reading
     * REVERSE FLOW. {@code reading} the reading's own value, {@code measured} it in the settings' unit {@code unit}.
     */
    static Scan.Regulated driveFlow(double reading, double measured, double goal, Sensor.Unit unit, double machineFlow, double density) {
        if (reading < -1e-10) return Scan.Regulated.refusal("REVERSE FLOW", Dimension.VOLUME_FLOW);
        double target;
        if (reading > 1e-10 && measured > 1e-12 && machineFlow > 1e-12) target = goal * machineFlow / measured;
        else if (unit == Sensor.Unit.CUBIC_METRE_PER_SECOND) target = goal;
        else if (density > 0) target = goal / density;
        else return Scan.Regulated.refusal(ProgramRun.NO_SIGNAL, Dimension.VOLUME_FLOW);
        return Scan.Regulated.of(Signal.of(target, Dimension.VOLUME_FLOW));
    }

    /** The same; across check valves ({@code path} not null) the volume flow of {@link #across}, where both flow. */
    static Scan.Regulated driveFlow(double reading, double measured, double goal, Sensor.Unit unit, double machineFlow, double density, CheckPath path) {
        if (path == null || !(reading > 1e-10 && measured > 1e-12 && machineFlow > 1e-12 && density > 0)) return driveFlow(reading, measured, goal, unit, machineFlow, density);
        return Scan.Regulated.of(Signal.of(across(goal * reading / measured, reading, machineFlow * density, path) / density, Dimension.VOLUME_FLOW));
    }

    /**
     * A drive's PRESSURE law (brief 8): a sensor on the casing's discharge side ({@code side} the topology's action of the
     * casing on it: INLET, the pump feeds the sensor's volume; OUTLET answers CHECK FLOW DIRECTION; null, not known, holds) is
     * held by the discharge pressure {@code discharge}, Pa, that adds the line's loss: max(1, discharge + goal - measured).
     */
    static Scan.Regulated drivePressure(ControlSettings.Action side, double discharge, double measured, double goal) {
        if (side == ControlSettings.Action.OUTLET) return Scan.Regulated.refusal("CHECK FLOW DIRECTION", Dimension.PRESSURE);
        if (!Double.isFinite(discharge)) return Scan.Regulated.refusal(ProgramRun.NO_SIGNAL, Dimension.PRESSURE);
        return Scan.Regulated.of(Signal.of(Math.max(1, discharge + goal - measured), Dimension.PRESSURE));
    }

    /**
     * The same across check valves ({@code path} not null). The line's loss is the casing's to the first of them and the last one's to the sensor, each as its own network shows it. Across
     * two in a row the drive takes half the way there in a cadence ({@link #TWO_PART}); across more no part tried brings it to rest in every load, so it is refused.
     */
    static Scan.Regulated drivePressure(ControlSettings.Action side, double discharge, CheckPath path, double measured, double goal) {
        if (path != null && path.row() > 2) return Scan.Regulated.refusal(ProgramRun.TOO_MANY_BOUNDARIES, Dimension.PRESSURE);
        double part = path == null || path.row() == 1 ? 1 : TWO_PART, there = path == null ? goal : goal - path.step();
        return drivePressure(side, discharge, measured, part == 1 ? there : measured + part * (there - measured));
    }

    /**
     * A column loop's law (W6.3): the feed rate it plans for its column unit, which the column's cycle takes below its set
     * rate. FLOW: the target mass flow over the feed's molar mass. LEVEL on a vessel upstream with action OUTLET: the mass
     * flow that brings the vessel's liquid to its target at the vessel's own density, as a valve's level loop does by volume, in
     * mol/s with the same molar mass; then the plan at which the column's feed valve passes it ({@code columnFeedPlan}). A vessel
     * under its level gives nothing, and that needs no feed data: a column started before its first feed waits for its drum.
     */
    private Scan.Regulated column(double goal) {
        var s = settings;
        double molarMass = world.columnFeedMolarMass(unit);
        if (sensor.kind() == Sensor.Kind.FLOW) {
            if (!(molarMass > 0)) return refusal("NO FEED DATA");
            double mass = goal;
            if (s.unit() == Sensor.Unit.CUBIC_METRE_PER_SECOND) {
                // A volume target: to mass at the reading's own density.
                if (!(reading.secondary() > 1e-12) || !BuiltInInputs.volumeAvailable(sensor) && sensor.physical() == null)
                    return refusal("UNIT UNAVAILABLE");
                mass = goal * reading.value() / reading.secondary();
            }
            return Scan.Regulated.of(Signal.of(ControlLaw.flowFeed(mass, molarMass), Dimension.NUMBER));
        }
        if (s.action() != ControlSettings.Action.OUTLET) return refusal("LEVEL: OUTLET ACTION");
        var level = world.levelRead(sensor.key().host(), world.columnFeedValve(unit));
        if (level == null) return refusal("NO LEVEL BALANCE");
        double height = s.unit() == Sensor.Unit.HEIGHT_PERCENT ? goal * reading.span() / 100 : goal;
        if (height > reading.span()) return refusal("TARGET OUT OF RANGE");
        boolean boot = boot();
        double weight = world.denseWeight(sensor.key().host());
        double volume = level.volume(boot, weight);
        // An empty vessel has nothing to give.
        if (!(volume > 0)) return Scan.Regulated.of(Signal.of(0, Dimension.NUMBER));
        var valve = world.instrumentPipeReading(world.columnFeedValve(unit));
        if (valve == null) return refusal("NO LEVEL BALANCE");
        // The valve's loop's law (level(...)) on mass: a preheater or a flash may stand between the vessel and the feed valve, so
        // a volume at the valve is not the volume that left the vessel. The target height at the vessel's own liquid density.
        double held = level.mass(boot, weight, world.model().molecularWeights());
        double asked = level(world.columnFeedValve(unit), held, held * level.volumeAt(boot, height) / volume,
                Math.abs(valve.massFlow()), true, true, null);
        // The column's account stands between the plan and its valve: the plan at which the valve passes what is asked.
        return columnFeed(asked, molarMass, moles -> world.columnFeedPlan(unit, moles));
    }

    /**
     * The feed a column's level loop plans, mol/s: {@code plan} (NaN: the column has no cycle yet) of the mass flow {@code asked}, kg/s, over the
     * feed's molar mass {@code molarMass}, kg/mol. No flow asked needs neither.
     */
    static Scan.Regulated columnFeed(double asked, double molarMass, java.util.function.DoubleUnaryOperator plan) {
        if (asked > 0 && !(molarMass > 0)) return Scan.Regulated.refusal("NO FEED DATA", Dimension.NUMBER);
        double feed = plan.applyAsDouble(asked > 0 ? ControlLaw.flowFeed(asked, molarMass) : 0);
        if (Double.isNaN(feed) && !(asked > 0)) feed = 0;
        return Double.isNaN(feed) ? Scan.Regulated.refusal("NO FEED DATA", Dimension.NUMBER) : Scan.Regulated.of(Signal.of(feed, Dimension.NUMBER));
    }

    /** Whether the loop's level sensor stands on a drum's boot: it counts the water ({@link LevelRead}). */
    private boolean boot() {
        return sensor.key().mount().equals("level_boot");
    }

    /**
     * The volume flow through the actuator {@code actuator}, whose flow is {@code flow}, m³/s (NaN: none known), that brings the
     * sensor's level to {@code goal} in the settings' unit: the inventory error recovered over the horizon, on the balance between
     * two samples, rather than a tuned integral loop ({@link InventoryControl}). One dense fluid counts by its liquid-like weight, so
     * its loop holds a density (P2 of batch 2026-11-16-supercritical-followups); a boot's loop holds the water.
     */
    private Scan.Regulated level(double goal, long actuator, double flow, boolean outlet) {
        long vessel = sensor.key().host();
        var level = process.level(vessel, actuator);
        if (level == null || !Double.isFinite(flow)) return refusal("NO LEVEL BALANCE");
        double height = settings.unit() == Sensor.Unit.HEIGHT_PERCENT ? goal * reading.span() / 100 : goal;
        if (height > reading.span()) return refusal("TARGET OUT OF RANGE");
        boolean boot = boot();
        double asked = level(actuator, level.volume(boot, process.denseWeight(vessel)), level.volumeAt(boot, height), Math.max(0, flow), outlet, false, null);
        return Scan.Regulated.of(Signal.of(asked, Dimension.VOLUME_FLOW));
    }

    /**
     * A level loop's flow for its actuator {@code actuator} on the reading ({@link InventoryControl}): {@code inventory}
     * what the vessel holds, {@code desired} its target, {@code flowNow} the actuator's flow at the reading: m³ and m³/s,
     * or kg and kg/s where {@code mass} holds. The balance's mean flow is what the island booked through the actuator
     * between the two samples; where that history does not span them (a new island, a rebuilt one, an actuator on another
     * island's clock) it is the flow at the reading, as before. A reading that has not advanced since the last decision
     * holds that decision: the balance over a zero interval is undefined, and the output already in force is the best
     * estimate there is. It stores its sample: one call a decision.
     * <p>{@code filled}: the gas pocket, null for a level. Its gain is not the gas's mass alone, for a pressure falls too as gas cools. Where its
     * vessels are not the last sample's, a valve opened or shut among them, it tells no flow: the actuated one stands for the balance. Several loops on one pocket each see the others' flow as the pocket's
     * own: each corrects its part of the balance and of the error alone, or they would answer each other for good.
     * <p>Across check valves the balance is on the vessel and what stands in the valves together, for that is what the actuator's booked flow leaves or fills; the error is the vessel's
     * alone, and the part {@link #SHARE} says of it is taken back in a cadence. While one of the valves' lines is behind the reading the output in force stands: the decision comes with that line's commit.
     */
    private double level(long actuator, double inventory, double desired, double flowNow, boolean outlet, boolean mass, Filled filled) {
        var s = settings;
        var levels = state.levels();
        var levelDecisions = state.levelDecisions();
        var previous = levels.get(key);
        boolean same = previous != null && previous.sensor().equals(sensor.instance()) && previous.output() == s.output()
                && previous.mass() == mass;
        var path = path(actuator);
        double stock = path == null ? Double.NaN : path.stock();
        if (same && (reading.tick() == previous.tick() || path != null && Double.isNaN(stock))) {
            var last = levelDecisions.get(key);
            levelDecisions.put(key, new ControlService.LevelDecision(process.onlineTick(), previous.tick(),
                    last == null ? Double.NaN : last.horizonSeconds(), true, last != null && last.booked(), last != null && last.lacking()));
            return previous.requested();
        }
        var booked = process.transported(actuator);
        // A booking that stands at another tick than the reading's is not this sample's.
        if (booked != null && booked.tick() != reading.tick()) booked = null;
        double prior = Double.NaN, elapsed = 0, mean = flowNow, gained = 0;
        boolean exact = false;
        if (same && reading.tick() > previous.tick()) {
            // What came to stand in the check valves counts with what the vessel gained, by volume at the density at the actuator.
            double unit = mass || path == null ? 1 : density(actuator), more = path == null ? 0 : (stock - previous.stock()) / unit;
            if (!Double.isFinite(more)) more = 0;
            gained = filled == null ? 0 : filled.gained() + more;
            prior = filled == null ? previous.inventory() - more : inventory - gained;
            elapsed = process.time().seconds(reading.tick() - previous.tick());
            if (booked != null && booked.continues(previous.booked())) {
                double passed = mass ? booked.mass() - previous.booked().mass() : booked.volume() - previous.booked().volume();
                mean = Math.max(0, passed / elapsed);
                exact = true;
            }
        }
        if (path != null && filled == null) desired = inventory + (path.row() > 1 ? ROUND_SHARE : SHARE) * (desired - inventory);
        double horizon = InventoryControl.horizon(process.time().seconds(ControlService.CADENCE), elapsed,
                booked == null ? Double.NaN : process.time().seconds(booked.sliceTicks()));
        int loops = filled == null ? 1 : filling(filled.pocket());
        double cadence = process.time().seconds(ControlService.CADENCE), taken = Double.NaN, requested;
        if (filled != null && filled.round()) {
            double now = elapsed > 0 ? mean - gained / loops / elapsed : mean;
            taken = elapsed > 0 && !Double.isNaN(previous.taken()) ? previous.taken() + (1 - DeterministicMath.pow(1 - ROUND_PART, elapsed / cadence)) * (now - previous.taken()) : mean;
            requested = Math.max(0, taken + (desired - inventory) / loops / cadence);
        } else requested = Math.max(0, InventoryControl.target(inventory / loops, desired / loops, mean, prior / loops, elapsed, horizon, outlet) + (filled == null ? 0 : filled.more() / loops));
        levels.put(key, new LevelSample(sensor.instance(), s.output(), mass, filled == null ? 0 : filled.pocket(), filled == null ? 0 : filled.set(), reading.tick(),
                filled == null ? inventory : filled.over(), filled == null ? 0 : filled.drawn(), taken, booked, requested, stock));
        levelDecisions.put(key, new ControlService.LevelDecision(process.onlineTick(), reading.tick(), horizon, false, exact, same && !mass && flowNow < PASSED * previous.requested()));
        return requested;
    }

    /** An actuator that passes less than this part of the flow its level loop asked for cannot pass it: the vessel then fills or empties by what is missing, and the loop's page says why. */
    static final double PASSED = .98;

    /** The density in actuator {@code actuator}'s pipe, kg/m³; NaN where none is known. */
    private double density(long actuator) {
        var now = process.reading(actuator);
        return now == null ? Double.NaN : now.density();
    }

    /**
     * A batch still's handle (owner decision O1), each holding the distillate flow its sensor
     * reads at the target: action INLET sets the firing, action OUTLET the reflux valve. Boiling
     * steadily, the distillate is the boil-up over R + 1 and the boil-up follows the heat, so the
     * firing scales by target over measured and R + 1 by measured over target. Before any
     * distillate, full fire and the valve open; a target of 0 puts the fire out or closes the valve.
     * One correction per {@link Stills#RESPONSE_TICKS}, the time a change takes to show in the
     * distillate; a new target corrects at once. {@code measured} is the reading in the settings' unit, {@code goal} the
     * target.
     */
    private Scan.Regulated still(double measured, double goal) {
        var s = settings;
        if (sensor.kind() != Sensor.Kind.FLOW) return refusal("SELECT DISTILLATE FLOW");
        boolean firing = s.action() == ControlSettings.Action.INLET;
        var stillsNow = world.stills();
        if (!firing && !stillsNow.refluxes(s.output()))
            return refusal("NO REFLUX VALVE");
        double now = firing ? stillsNow.firing(s.output()) : stillsNow.reflux(s.output());
        if (Double.isNaN(now)) return refusal("MISSING DEVICE");
        var stills = state.stills();
        var previous = stills.get(key);
        double next;
        if (previous != null
                && previous.output() == s.output()
                && previous.firing() == firing
                && previous.target() == goal
                && reading.tick() < previous.tick() + Stills.RESPONSE_TICKS) next = previous.value();
        else {
            double target = goal;
            if (firing)
                next =
                        !(target > 0)
                                ? 0
                                : measured > FLOWING ? Math.clamp(now * target / measured, 0, 1) : 1;
            else
                next =
                        !(target > 0)
                                ? Double.POSITIVE_INFINITY
                                : measured > FLOWING
                                        ? Math.max(0, (now + 1) * measured / target - 1)
                                        : 0;
            stills.put(key, new StillSample(s.output(), firing, target, reading.tick(), next));
        }
        // A reflux ratio of +Infinity (the valve closed) is no good signal: the handle's fail value carries it.
        return Scan.Regulated.of(Signal.of(next, output.dimension()));
    }
}
