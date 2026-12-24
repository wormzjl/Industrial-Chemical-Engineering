package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.runtime.fluid.*;
import com.wormzjl.icheme.runtime.instrument.*;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.Scan;
import com.wormzjl.icheme.science.control.Signal;
import com.wormzjl.icheme.science.fluid.network.*;

import java.util.*;

/**
 * The engine's own laws for a control box's {@link Block.Hold} (batch 2026-12-01-control-system, brief 1 step 3;
 * CONTROL_SYSTEM_PLAN.md section 5, the native and balance laws), moved from {@code ControlLaw.decide} with every operation
 * and its order: a control valve's flow (the series correction), pressure (the intervening line's loss) and level (the
 * inventory balance, {@link InventoryControl}); a heat outlet's target; a still's firing or reflux; a column's feed. One
 * per decision: it holds the key and settings, sensor, reading and handle it answers for. Each law answers the setpoint, or
 * as a refusal the status the law gave there. The level and still samples are {@link State}, which {@code ControlLaw} keeps
 * between cadences by key (a hold's cells cannot hold them); the hold's limits are infinite and none of these laws reads
 * them. A box's one loop is keyed by the box's id and runs on its settings; a native pair of a box's program (brief 3,
 * {@link ProgramRun}) by a key derived from the box's and the hold block's ids, on the settings the pair stands for.
 * <p>
 * The pv and sp the hold gets are the reading in the settings' unit and the target, the same doubles the laws read before.
 * A control valve's answer carries the valve source in its dimension: the flow law's series correction turns a volume
 * target into a mass flow one.
 */
final class HoldLaws implements Scan.Regulator {
    /**
     * A level controller's last sample: its sensor and output, the reading's tick and inventory, what the island booked
     * through the actuator at that tick (null where none is), and the flow it asked for (the output in force). The inventory
     * and the flow are a volume, or a mass where {@code mass} holds (a column's feed); a sample of the other is no history.
     */
    record LevelSample(UUID sensor, long output, boolean mass, long tick, double inventory, IslandCoordinator.Transported booked, double requested) {}

    /** A still controller's last correction: its pot, handle and target, the reading's tick and the setpoint. */
    record StillSample(long output, boolean firing, double target, long tick, double value) {}

    /** The laws' samples by key, kept between cadences: state, never saved. */
    record State(Map<UUID, LevelSample> levels, Map<UUID, ControlService.LevelDecision> levelDecisions, Map<UUID, StillSample> stills) {}

    /** Below this, kg/s, a still is taken to give no distillate. */
    private static final double FLOWING = 1e-9;

    private final FluidWorldAuthority world;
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
        this.world = world;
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
            case VALVE_MASS_FLOW, VALVE_VOLUME_FLOW, VALVE_PRESSURE -> valve(pv.value(), sp.value());
            case DRIVE_SPEED, DRIVE_FLOW, DRIVE_PRESSURE, GENERATOR_POWER -> drive(pv.value(), sp.value());
            // A run takes a program's state wire only (brief 8).
            // An effort is held by the search law in a program (no native pair resolves to it).
            // A set point (brief 17) is held by the search law in a program: ControlOutputs.resolve names none, so no native
            // pair resolves to it.
            case VALVE_SWITCH, DIVERTER_OUTLET, DRIVE_RUN, GENERATOR_RUN, HEAT_EFFORT, MOVER_RUN,
                 COLUMN_CONDENSER, COLUMN_REFLUX, COLUMN_REBOILER, COLUMN_STEAM, COLUMN_DRAW, COLUMN_PUMPAROUND,
                 CONVERTER_RUN, CONVERTER_RATE, DESALTER_PRESSURE, DESALTER_INTERFACE, DESALTER_FEED, DESALTER_RATIO,
                 BOILER_PRESSURE, BOILER_TDS, TOWER_TDS, REACTOR_QUENCH ->
                    throw new IllegalStateException("No hold acts on " + output.kind());
        };
    }

    private Scan.Regulated refusal(String status) {
        return Scan.Regulated.refusal(status, output.dimension());
    }

    /**
     * A control valve's law on its sensor: FLOW its target, corrected for the series line where both flow; PRESSURE the
     * upstream node's pressure that holds the sensor's; LEVEL the balancing volume flow. {@code measured} is the reading in
     * the settings' unit, {@code goal} the target.
     */
    private Scan.Regulated valve(double measured, double goal) {
        var s = settings;
        if (sensor.kind() == Sensor.Kind.LEVEL || sensor.kind() == Sensor.Kind.PRESSURE) {
            var action = world.controlAction(sensor.key().host(), s.output());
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
                var output = world.instrumentPipeReading(s.output());
                if (reading.value() < -1e-10) return refusal("REVERSE FLOW");
                if (output != null && reading.value() > 1e-10 && output.massFlow() > 1e-10) {
                    if (measured > 1e-12) {
                        source = FlowControl.ValveSource.MASS_FLOW;
                        target = goal * output.massFlow() / measured;
                    }
                }
            }
            case PRESSURE -> {
                if (s.action() != ControlSettings.Action.OUTLET)
                    return refusal("PRESSURE: OUTLET ACTION");
                var local = world.instrumentPipeReading(s.output());
                if (local == null) return refusal("NO SIGNAL");
                source = FlowControl.ValveSource.PRESSURE;
                // The native valve holds its upstream node. Correct the intervening line's measured
                // pressure loss.
                target = Math.max(1, local.pressure() + goal - measured);
            }
            case LEVEL -> {
                var level = world.levelRead(sensor.key().host());
                var output = world.instrumentPipeReading(s.output());
                if (level == null
                        || output == null
                        || output.volumeFlow() == null
                        || sensor.key().mount().equals("level_boot"))
                    return refusal("NO LEVEL BALANCE");
                double height =
                        s.unit() == Sensor.Unit.HEIGHT_PERCENT
                                ? goal * reading.span() / 100
                                : goal;
                if (height > reading.span()) return refusal("TARGET OUT OF RANGE");
                // The level's volume (P2 of batch 2026-11-16-supercritical-followups): one dense fluid counts by its
                // liquid-like weight, so its loop holds a density; any other contents read as before.
                double volume = DenseReadings.levelVolume(level.state(), world.denseWeight(sensor.key().host()));
                double desired = level.geometry().volumeAt(height),
                        flow = Math.max(0, output.volumeFlow());
                // The inventory error recovered over the horizon, on the balance between two samples, rather than a tuned
                // integral loop (InventoryControl; the hold on a reading that has not advanced, level(...)).
                source = FlowControl.ValveSource.VOLUME_FLOW;
                target = level(s.output(), volume, desired, flow, s.action() == ControlSettings.Action.OUTLET);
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
        var machine = world.shafts().machine(output.host());
        if (machine == null) return refusal(ProgramRun.MISSING_DEVICE);
        if (machine.word() != null) return refusal(machine.word());
        if (!world.controlCoupled(sensor.source(), machine.fluid())) return refusal(ProgramRun.NOT_SAME_PROCESS);
        var side = world.controlAction(sensor.key().host(), machine.fluid());
        return switch (sensor.kind()) {
            case FLOW -> driveFlow(reading.value(), measured, goal, s.unit(), machine.flow(), machine.density());
            case PRESSURE -> drivePressure(side, machine.pressure(), measured, goal);
            case LEVEL -> {
                var level = world.levelRead(sensor.key().host());
                if (level == null || !Double.isFinite(machine.flow()) || sensor.key().mount().equals("level_boot"))
                    yield refusal("NO LEVEL BALANCE");
                double height = s.unit() == Sensor.Unit.HEIGHT_PERCENT ? goal * reading.span() / 100 : goal;
                if (height > reading.span()) yield refusal("TARGET OUT OF RANGE");
                double volume = DenseReadings.levelVolume(level.state(), world.denseWeight(sensor.key().host()));
                // The valve's balance (level(...)) with the casing as the actuator: the pump fills (INLET) or empties (OUTLET) the
                // vessel, as the topology gives it, else as the settings say.
                boolean outlet = (side != null ? side : s.action()) == ControlSettings.Action.OUTLET;
                yield Scan.Regulated.of(Signal.of(level(machine.fluid(), volume, level.geometry().volumeAt(height), Math.max(0, machine.flow()), outlet),
                        Dimension.VOLUME_FLOW));
            }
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
                yield driveFlow(reading.value(), measured, goal, s.unit(), volume, density);
            }
            case LEVEL -> {
                var level = world.levelRead(sensor.key().host());
                if (level == null || pipe == null || pipe.volumeFlow() == null || sensor.key().mount().equals("level_boot"))
                    yield refusal("NO LEVEL BALANCE");
                double height = s.unit() == Sensor.Unit.HEIGHT_PERCENT ? goal * reading.span() / 100 : goal;
                if (height > reading.span()) yield refusal("TARGET OUT OF RANGE");
                double volume = DenseReadings.levelVolume(level.state(), world.denseWeight(sensor.key().host()));
                boolean outlet = (side != null ? side : s.action()) == ControlSettings.Action.OUTLET;
                yield Scan.Regulated.of(Signal.of(level(host, volume, level.geometry().volumeAt(height), Math.max(0, pipe.volumeFlow()), outlet),
                        Dimension.VOLUME_FLOW));
            }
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
     * A column loop's law (W6.3): the feed rate it plans for its column unit, which the column's cycle takes below its set
     * rate. FLOW: the target mass flow over the feed's molar mass. LEVEL on a vessel upstream with action OUTLET: the volume
     * flow that brings the level to its target in one cadence ({@link InventoryControl#target}, as a valve's level loop),
     * turned to mass with the feed valve's pipe reading and to mol/s with the same molar mass.
     */
    private Scan.Regulated column(double goal) {
        var s = settings;
        double molarMass = world.columnFeedMolarMass(unit);
        if (!(molarMass > 0)) return refusal("NO FEED DATA");
        if (sensor.kind() == Sensor.Kind.FLOW) {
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
        var level = world.levelRead(sensor.key().host());
        var valve = world.instrumentPipeReading(world.columnFeedValve(unit));
        if (level == null || valve == null || sensor.key().mount().equals("level_boot"))
            return refusal("NO LEVEL BALANCE");
        double height = s.unit() == Sensor.Unit.HEIGHT_PERCENT ? goal * reading.span() / 100 : goal;
        if (height > reading.span()) return refusal("TARGET OUT OF RANGE");
        double weight = world.denseWeight(sensor.key().host());
        double volume = DenseReadings.levelVolume(level.state(), weight);
        // An empty vessel has nothing to give.
        if (!(volume > 0)) return Scan.Regulated.of(Signal.of(0, Dimension.NUMBER));
        // The valve's loop's law (level(...)) on mass: a preheater or a flash may stand between the vessel and the feed valve, so
        // a volume at the valve is not the volume that left the vessel. The target height at the vessel's own liquid density.
        double held = DenseReadings.levelMass(level.state(), weight, world.model().molecularWeights());
        double asked = level(world.columnFeedValve(unit), held, held * level.geometry().volumeAt(height) / volume,
                Math.abs(valve.massFlow()), true, true);
        // The column's account stands between the plan and its valve: the plan at which the valve passes what is asked.
        double plan = world.columnFeedPlan(unit, ControlLaw.flowFeed(asked, molarMass));
        return Double.isNaN(plan) ? refusal("NO FEED DATA") : Scan.Regulated.of(Signal.of(plan, Dimension.NUMBER));
    }

    /** {@link #level(long, double, double, double, boolean, boolean)} on volumes, m³ and m³/s. */
    private double level(long actuator, double volume, double desired, double flowNow, boolean outlet) {
        return level(actuator, volume, desired, flowNow, outlet, false);
    }

    /**
     * A level loop's flow for its actuator {@code actuator} on the reading ({@link InventoryControl}): {@code inventory}
     * what the vessel holds, {@code desired} its target, {@code flowNow} the actuator's flow at the reading: m³ and m³/s,
     * or kg and kg/s where {@code mass} holds. The balance's mean flow is what the island booked through the actuator
     * between the two samples; where that history does not span them (a new island, a rebuilt one, an actuator on another
     * island's clock) it is the flow at the reading, as before. A reading that has not advanced since the last decision
     * holds that decision: the balance over a zero interval is undefined, and the output already in force is the best
     * estimate there is. It stores its sample: one call a decision.
     */
    private double level(long actuator, double inventory, double desired, double flowNow, boolean outlet, boolean mass) {
        var s = settings;
        var levels = state.levels();
        var levelDecisions = state.levelDecisions();
        var previous = levels.get(key);
        boolean same = previous != null && previous.sensor().equals(sensor.instance()) && previous.output() == s.output()
                && previous.mass() == mass;
        if (same && reading.tick() == previous.tick()) {
            var last = levelDecisions.get(key);
            levelDecisions.put(key, new ControlService.LevelDecision(world.onlineTick(), previous.tick(),
                    last == null ? Double.NaN : last.horizonSeconds(), true, last != null && last.booked()));
            return previous.requested();
        }
        var booked = world.transported(actuator);
        // A booking that stands at another tick than the reading's is not this sample's.
        if (booked != null && booked.tick() != reading.tick()) booked = null;
        double prior = Double.NaN, elapsed = 0, mean = flowNow;
        boolean exact = false;
        if (same && reading.tick() > previous.tick()) {
            prior = previous.inventory();
            elapsed = world.time().seconds(reading.tick() - previous.tick());
            if (booked != null && booked.continues(previous.booked())) {
                double passed = mass ? booked.mass() - previous.booked().mass() : booked.volume() - previous.booked().volume();
                mean = Math.max(0, passed / elapsed);
                exact = true;
            }
        }
        double horizon = InventoryControl.horizon(world.time().seconds(ControlService.CADENCE), elapsed,
                booked == null ? Double.NaN : world.time().seconds(booked.sliceTicks()));
        double requested = Math.max(0, InventoryControl.target(inventory, desired, mean, prior, elapsed, horizon, outlet));
        levels.put(key, new LevelSample(sensor.instance(), s.output(), mass, reading.tick(), inventory, booked, requested));
        levelDecisions.put(key, new ControlService.LevelDecision(world.onlineTick(), reading.tick(), horizon, false, exact));
        return requested;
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
