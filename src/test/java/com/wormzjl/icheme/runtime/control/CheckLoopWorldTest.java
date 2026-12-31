package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.fluid.*;
import com.wormzjl.icheme.runtime.instrument.*;
import com.wormzjl.icheme.science.control.*;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.GasPocket;
import java.util.*;
import org.junit.jupiter.api.Test;

/** A loop across a pump's check valve in a world whose networks are solved ({@link CheckLoopRig}): the drum's level and its flow, each held by the valve behind. */
class CheckLoopWorldTest {
    /** The loop on the rig: a level loop on the drum, or with {@code flow} a flow loop on the meter before the pump; it decides at the engine's decision points. */
    private static final class Loop implements HoldLaws.Process {
        final CheckLoopRig rig;
        final boolean flow;
        final HoldLaws.State state = new HoldLaws.State(new HashMap<>(), new HashMap<>(), new HashMap<>());
        final UUID key = UUID.randomUUID();
        double set, reads;

        Loop(CheckLoopRig rig, boolean flow, double set) { this.rig = rig; this.flow = flow; this.set = set; }

        public ControlSettings.Action action(long host, long output) { return ControlSettings.Action.OUTLET; }
        public FluidWorldAuthority.InstrumentReading reading(long device) { return rig.reading(device); }
        public GasPocket gas(long source, long output, double measured, double set) { return null; }
        public IslandCoordinator.Transported transported(long actuator) { return rig.transported(actuator); }
        public long onlineTick() { return rig.tick(); }
        public SimulationTime time() { return rig.time(); }
        public CheckPath path(long source, long output, long tick) { return rig.path(source, output, tick); }
        public LevelRead level(long vessel, long actuator) { return rig.level(); }

        void decide() {
            long sensor = flow ? rig.meter : rig.drum;
            var kind = flow ? Sensor.Kind.FLOW : Sensor.Kind.LEVEL;
            var unit = flow ? Sensor.Unit.KILOGRAM_PER_SECOND : Sensor.Unit.METRE;
            var line = flow ? rig.reading(sensor) : null;
            // Before the first solve the instruments show nothing.
            if (rig.shown(sensor) < 0 || flow && line == null) return;
            // The drum is upright: its height goes with its volume.
            reads = flow ? line.massFlow() : rig.level().volume(false, Double.NaN) / rig.level().geometry().capacity() * rig.level().geometry().height();
            var input = ControlInput.builtIn(sensor, sensor, flow ? "mass_flow" : "level", kind, "OUTLET");
            var settings = new ControlSettings("", true, input.instance(), rig.valve, unit, set, ControlSettings.Action.OUTLET);
            var reading = new Sensor.Reading(input.instance(), kind, input.channel(), reads, flow && line.volumeFlow() != null ? line.volumeFlow() : 0, flow ? 0 : rig.level().geometry().height(), rig.shown(sensor), Instrument.Availability.AVAILABLE);
            var output = ControlOutput.of(rig.valve, flow ? ControlOutput.Kind.VALVE_MASS_FLOW : ControlOutput.Kind.VALVE_VOLUME_FLOW);
            var dimension = ControlTemplates.dimension(unit);
            var answer = new HoldLaws(null, this, state, key, settings, input, reading, output, 0)
                    .hold(new Block.Hold("hold", Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, Block.Hold.Action.AUTO, output.dimension()),
                            Signal.of(reads, dimension), Signal.of(set, dimension), new double[4], rig.time().seconds(ControlService.CADENCE));
            if (!answer.refused()) rig.set(rig.valve, answer.out().value(), answer.out().dimension() == Dimension.VOLUME_FLOW);
        }

        /** Runs {@code cycles} cadences, then ten more in which the reading stands within {@code off} of the set and the valve's flow, kg/s, within {@code part} of {@code flow}. */
        void rests(String what, int cycles, double off, double flow, double part) {
            rig.run(cycles);
            for (int k = 0; k < 10; k++) {
                rig.run(1);
                assertEquals(set, reads, off, what + ", the reading in cadence " + k);
                assertEquals(flow, rig.reading(rig.valve).massFlow(), part, what + ", the valve's flow in cadence " + k);
            }
            rig.sound(what);
        }
    }

    /** One step from the drum's network to the valve's, and none across the drum itself, which stands in one network with its feed. */
    @Test void checkValvesAloneMakeOneProcess() {
        var one = new CheckLoopRig(1, 5);
        assertEquals(List.of(List.of(one.check)), one.steps(one.drum, one.valve), "downstream");
        assertEquals(List.of(List.of(one.check)), one.steps(one.valve, one.drum), "and back");
        assertEquals(List.of(), one.steps(one.drum, one.feed), "one network");
        assertNull(one.path(one.drum, one.feed, one.tick()));
        one.run(3);
        var path = one.path(one.drum, one.valve, one.shown(one.drum));
        assertTrue(path.down() && path.row() == 1 && path.stock() >= 0, path.toString());
        assertFalse(one.path(one.valve, one.drum, one.shown(one.valve)).down());
    }

    /** A drum of 5 m³ kept at a metre: its feed runs at 2, then 4 kg/s, and the valve behind the pump's check valve comes to it. */
    @Test void theDrumsLevelIsHeldBehindItsPumpsCheckValve() {
        var rig = new CheckLoopRig(1, 5);
        var loop = new Loop(rig, false, 1);
        rig.decides(loop::decide);
        rig.set(rig.feed, 2, false);
        loop.rests("a feed of 2 kg/s", 40, .01, 2, .1);
        rig.set(rig.feed, 4, false);
        loop.rests("a feed of 4 kg/s", 40, .01, 4, .2);
    }

    /** The same behind two check valves in a row, with the smaller part of the error. */
    @Test void theDrumsLevelIsHeldBehindTwoCheckValves() {
        var rig = new CheckLoopRig(2, 5);
        assertEquals(2, rig.steps(rig.drum, rig.valve).size());
        var loop = new Loop(rig, false, 1);
        rig.decides(loop::decide);
        rig.set(rig.feed, 2, false);
        loop.rests("a feed of 2 kg/s behind two", 150, .02, 2, .1);
    }

    /** The meter before the pump, the valve behind its check valve: the flow stands at 2, then 4 kg/s. */
    @Test void aFlowIsHeldOnAMeterBeforeTheCheckValve() {
        var rig = new CheckLoopRig(1, 8);
        var loop = new Loop(rig, true, 2);
        rig.decides(loop::decide);
        rig.set(rig.feed, 3, false);
        loop.rests("2 kg/s", 25, .02, 2, .02);
        loop.set = 4;
        loop.rests("4 kg/s", 25, .04, 4, .04);
    }
}
