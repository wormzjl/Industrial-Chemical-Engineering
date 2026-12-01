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
 * the program's memory.
 */
final class ControlLaw {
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
    private final HoldLaws.State samples = new HoldLaws.State(new HashMap<>(), new HashMap<>(), new HashMap<>());
    private final Map<UUID, Compiled> programs = new HashMap<>();
    /** Each loop's program memory (an on/off loop's last switch). State, never saved. */
    private final Map<UUID, Scan.Memory> memories = new HashMap<>();

    ControlLaw(FluidWorldAuthority world, ControlHosts hosts) {
        this.world = world;
        this.hosts = hosts;
    }

    /**
     * Whether a loop regulates on a reading of {@code kind}; else it answers {@code SELECT A MEASUREMENT}. An alarm is read and
     * shown, never regulated on (batch 2026-11-09-furnace-fuel-power); so is a pollution index (batch
     * 2026-11-15-pollution-system, WP10: a gas interlock is a later batch's) and a power (control system, brief 2).
     */
    static boolean regulated(Sensor.Kind kind) {
        return switch (kind) {
            case PRESSURE, TEMPERATURE, FLOW, LEVEL, SPEED -> true;
            case ALARM, ANALYSER, POWER -> false;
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
    }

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
        if (unit != 0) {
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
        var output = ControlOutputs.resolve(s, sensor, device, unit);
        if (output == null)
            return Decision.noSetpoint(sensor.kind() == Sensor.Kind.TEMPERATURE ? "SELECT HEAT OUTLET"
                    : !(device.control() instanceof FlowControl.ControlValve) ? "SELECT CONTROL VALVE" : "READ ONLY SENSOR");
        var compiled = program(panel, output, sensor);
        var memory = memories.getOrDefault(panel.id(), Scan.Memory.EMPTY);
        // An on/off loop's first decision, or one after the loop was forgotten (applyEdits forgets it when its output
        // changes), starts from the valve's own position, the one saved with it.
        if (output.kind() == ControlOutput.Kind.VALVE_SWITCH && memory.cells(ControlTemplates.COMPARE) == null)
            memory = ControlTemplates.switched(memory, s, ((FlowControl.ControlValve) device.control()).massTarget() > 0);
        var laws = new HoldLaws(world, samples, panel, sensor, reading, output, unit);
        var pv = Signal.of(measured(s, reading), ControlTemplates.dimension(s.unit()));
        var result = Scan.run(compiled, new Scan.Inputs() {
            @Override
            public Signal tag(UUID tag) {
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
        return switch (output.kind()) {
            case VALVE_MASS_FLOW, VALVE_VOLUME_FLOW, VALVE_PRESSURE -> {
                var law = (FlowControl.ControlValve) device.control();
                // The law's answer carries its source: a flow target corrected for the series line is a mass flow.
                var source = signal.dimension() == Dimension.PRESSURE ? FlowControl.ValveSource.PRESSURE
                        : signal.dimension() == Dimension.VOLUME_FLOW ? FlowControl.ValveSource.VOLUME_FLOW
                        : FlowControl.ValveSource.MASS_FLOW;
                double target = value;
                double p = source == FlowControl.ValveSource.PRESSURE ? target : law.targetPressure();
                double m = source == FlowControl.ValveSource.MASS_FLOW ? target : law.massTarget(),
                        v = source == FlowControl.ValveSource.VOLUME_FLOW ? target : law.volumeTarget();
                yield Decision.valveLaw(output,
                        new FlowControl.ControlValve(source, p, m, v, sensor.instance(), panel.revision()));
            }
            case VALVE_SWITCH -> {
                boolean open = value != 0;
                yield Decision.onOff(output, ((FlowControl.ControlValve) device.control()).withMassTarget(open ? 1 : 0), open);
            }
            // A diverter valve: its straight outlet while the reading stands below the target, its first
            // side outlet at or above it. Two in a line give three cuts.
            case DIVERTER_OUTLET -> Decision.divert(output, value != 0 ? 1 : 0);
            case HEAT_OUTLET -> Decision.outletTarget(output, value);
            case STILL_FIRING -> Decision.stillFiring(output, value);
            case STILL_REFLUX -> Decision.stillReflux(output, value);
            case COLUMN_FEED -> Decision.columnFeed(output, unit, value);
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
     * A column feed valve's density, kg/m³, from its pipe reading's mass and volume flow; NaN where nothing flows. The
     * magnitudes: a reading's sign is its pipe run's compiled sense, and a running column's feed flows only into it.
     */
    static double feedDensity(double massFlow, double volumeFlow) {
        double v = Math.abs(volumeFlow), m = Math.abs(massFlow);
        return v > 1e-12 && m > 1e-12 ? m / v : Double.NaN;
    }

    /** A flow loop's planned feed, mol/s: the target mass flow, kg/s, over the feed's molar mass, kg/mol (W6.3). */
    static double flowFeed(double massTarget, double molarMass) {
        return Math.max(0, massTarget) / molarMass;
    }

    /** A level loop's planned feed, mol/s: the volume flow, m³/s, at the feed's density, kg/m³, over its molar mass, kg/mol (W6.3). */
    static double levelFeed(double volumeFlow, double density, double molarMass) {
        return Math.max(0, volumeFlow) * density / molarMass;
    }

    /** The reading in the settings' unit: its primary value, or its secondary one. */
    private static double measured(ControlSettings s, Sensor.Reading reading) {
        return s.unit() == reading.unit() ? reading.value() : reading.secondary();
    }
}
