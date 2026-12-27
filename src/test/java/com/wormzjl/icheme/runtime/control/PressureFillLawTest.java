package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.fluid.*;
import com.wormzjl.icheme.runtime.instrument.*;
import com.wormzjl.icheme.science.control.*;
import com.wormzjl.icheme.science.fluid.network.GasPocket;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * A control valve that feeds a gas space holds its pressure by the balance of the gas (S49 of batch 2026-12-25-amine-absorption; {@link HoldLaws}), on a
 * network that is solved: hydrogen from 160 bar into 10 m³ at 138 bar, a decision every 20 s of process time.
 */
class PressureFillLawTest {
    private static final double SET = 138e5;

    /** One loop on the rig: its sensor's device, its valve and its set, kept by the engine's own state. */
    private static final class Loop {
        final PressureFillRig rig;
        final HoldLaws.State state;
        final UUID key = UUID.randomUUID();
        final long sensor, valve;
        final Block.Hold block = new Block.Hold("hold", Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, Block.Hold.Action.AUTO, Dimension.MASS_FLOW);
        double set = SET;

        Loop(PressureFillRig rig, HoldLaws.State state, long sensor, long valve) { this.rig = rig; this.state = state; this.sensor = sensor; this.valve = valve; }

        Scan.Regulated decide() {
            var input = ControlInput.builtIn(sensor, sensor, "pressure", Sensor.Kind.PRESSURE, "OUTLET");
            var settings = new ControlSettings("", true, input.instance(), valve, Sensor.Unit.ABSOLUTE_PASCAL, set, ControlSettings.Action.INLET);
            double now = rig.pressure(sensor);
            var reading = new Sensor.Reading(input.instance(), input.kind(), input.channel(), now, 0, 0, rig.shown(sensor), Instrument.Availability.AVAILABLE);
            return new HoldLaws(null, new HoldLaws.Process() {
                public ControlSettings.Action action(long host, long valve) { return ControlSettings.Action.INLET; }
                public FluidWorldAuthority.InstrumentReading reading(long device) { return rig.reading(device); }
                public GasPocket gas(long source, long valve, double measured, double set) { return rig.pocket(source, valve, measured, set); }
                public IslandCoordinator.Transported transported(long actuator) { return rig.transported(actuator); }
                public long onlineTick() { return rig.tick(); }
                public com.wormzjl.icheme.science.fluid.SimulationTime time() { return rig.time(); }
            }, state, key, settings, input, reading, ControlOutput.of(valve, ControlOutput.Kind.VALVE_MASS_FLOW), 0)
                    .hold(block, Signal.of(now, Dimension.PRESSURE), Signal.of(set, Dimension.PRESSURE), new double[4], PressureFillRig.SECONDS);
        }
    }
    private static HoldLaws.State state() { return new HoldLaws.State(new HashMap<>(), new HashMap<>(), new HashMap<>()); }

    /** The drum's pressure over its set at each cadence's end, a share of it, and the first valve's flow, kg/s. */
    private record Run(double[] off, double[] flow) {
        /** The largest distance from the set from cadence {@code from} on. */
        double off(int from) { return Arrays.stream(off).skip(from).map(Math::abs).max().orElseThrow(); }
        double over(int from) { return Arrays.stream(off).skip(from).max().orElseThrow(); }
        double under(int from) { return -Arrays.stream(off).skip(from).min().orElseThrow(); }
        /** Cadences until the pressure stays within {@code share} of its set. */
        int within(double share) { int k = off.length; while (k > 0 && Math.abs(off[k - 1]) <= share) k--; return k; }
        double last() { return flow[flow.length - 1]; }
        void print(String what) {
            System.out.printf("PRESSURE_FILL %s: most over %.2f %%, most under %.2f %%, within 0.5 %% after %d cadences, at the end %.4f %% off at %.4f kg/s%n", what, 100 * over(0), 100 * under(0), within(.005), 100 * off[off.length - 1], last());
        }
    }

    /** {@code cadences} of the loops, each decision in force {@code late} cadences after it is made. */
    private static Run run(PressureFillRig rig, int cadences, int late, Loop... loops) {
        var pending = new ArrayDeque<double[]>();
        var off = new double[cadences];
        var flow = new double[cadences];
        for (int k = 0; k < cadences; k++) {
            var asked = new double[loops.length];
            for (int i = 0; i < asked.length; i++) {
                var a = loops[i].decide();
                assertFalse(a.refused(), () -> a.status());
                asked[i] = a.out().value();
            }
            pending.add(asked);
            if (pending.size() > late) {
                var act = pending.remove();
                for (int i = 0; i < act.length; i++) rig.set(loops[i].valve, act[i]);
            }
            rig.cadence();
            off[k] = rig.pressure(rig.drum) / loops[0].set - 1;
            flow[k] = rig.reading(loops[0].valve).massFlow();
        }
        rig.sound("pressure fill");
        return new Run(off, flow);
    }

    private static PressureFillRig rig(boolean loop, boolean two, boolean source) {
        var rig = new PressureFillRig(loop, two, source, 10);
        rig.cadence();
        rig.cadence();
        return rig;
    }

    /** Filled to 100 bar, then 138 bar wanted and 0.5 kg/s taken; then 1 kg/s. */
    private static void holds(String what, boolean looped, int late, double over) {
        var rig = rig(looped, false, true);
        var loop = new Loop(rig, state(), rig.drum, rig.valve);
        loop.set = 100e5;
        run(rig, 15, late, loop).print(what + ", from empty to 100 bar");
        loop.set = SET;
        rig.set(rig.outlet, .5);
        var up = run(rig, 45, late, loop);
        up.print(what + ", 100 to 138 bar at 0.5 kg/s");
        assertTrue(up.over(0) < over, "over by " + up.over(0));
        assertTrue(up.within(late == 0 ? .005 : .02) <= 15, "within 0.5 % after " + up.within(.005));
        rig.set(rig.outlet, 1);
        var dip = run(rig, 45, late, loop);
        dip.print(what + ", 0.5 to 1 kg/s");
        assertTrue(dip.within(.005) <= 12, "within 0.5 % again after " + dip.within(.005));
        assertTrue(dip.off(40) < .0005, "it stands: " + dip.off(40));
        assertEquals(1, dip.last(), .01);
        if (looped) {
            var pocket = rig.pocket(rig.drum, rig.valve, SET, SET);
            assertEquals(rig.gas(rig.drum) + rig.gas(rig.vessel), pocket.held(), 1e-9 * pocket.held(), "both vessels' gas");
            assertTrue(pocket.feeds());
        }
    }

    @Test void aDrumsPressureIsReachedAndHeldAtWhatItGives() { holds("drum", false, 0, .01); }

    @Test void aLoopsPressureIsHeldThroughItsCompressor() { holds("loop", true, 0, .01); }

    @Test void aCadenceOfDeadTimeLeavesItStable() { holds("drum, a cadence late", false, 1, .02); }

    @Test void nothingBehindTheValveWindsNothingUp() {
        var rig = rig(false, false, false);
        var loop = new Loop(rig, state(), rig.drum, rig.valve);
        double first = 0;
        for (int k = 0; k < 20; k++) {
            var a = loop.decide();
            rig.set(rig.valve, a.out().value());
            rig.cadence();
            if (k == 0) first = a.out().value();
            assertTrue(a.out().value() <= first, "it asks for a part of what the drum lacks and no more: " + a.out());
        }
        assertEquals(0, rig.gas(rig.drum));
        assertTrue(first > 0);
        rig.source();
        var run = run(rig, 25, 0, loop);
        run.print("source placed late, from empty");
        assertTrue(run.over(0) < .01, "over by " + run.over(0));
        assertTrue(run.within(.01) <= 20, "within 1 % after " + run.within(.01));
    }

    @Test void aSetBelowTheReadingAsksForNothing() {
        var rig = rig(false, false, true);
        var loop = new Loop(rig, state(), rig.drum, rig.valve);
        run(rig, 15, 0, loop);
        loop.set = 120e5;
        var above = run(rig, 4, 0, loop);
        assertEquals(0, above.last());
        rig.set(rig.outlet, .5);
        var held = run(rig, 40, 0, loop);
        held.print("set lowered to 120 bar, then 0.5 kg/s taken");
        assertTrue(held.under(0) < .11, "it comes on before the pressure is far under: " + held.under(0));
        assertTrue(held.off(35) < .002);
    }

    @Test void twoValvesOnOnePocketShareIt() {
        var rig = rig(false, true, true);
        var state = state();
        var loops = new Loop[] {new Loop(rig, state, rig.drum, rig.valve), new Loop(rig, state, rig.drum, rig.second)};
        rig.set(rig.outlet, .5);
        run(rig, 45, 0, loops).print("two valves, from empty at 0.5 kg/s");
        rig.set(rig.outlet, 1);
        var run = run(rig, 45, 0, loops);
        run.print("two valves, 0.5 to 1 kg/s");
        assertTrue(run.within(.005) <= 12, "within 0.5 % again after " + run.within(.005));
        assertTrue(run.off(40) < .0005);
        assertEquals(1, rig.reading(rig.valve).massFlow() + rig.reading(rig.second).massFlow(), .01);
    }

    /** At a pipe the walk starts where the pipe stands; a sensor on the valve's inlet side is told so; a vessel without gas has no balance. */
    @Test void theSensorsPlaceDecides() {
        var rig = rig(true, false, true);
        rig.cadence();
        var at = rig.pocket(rig.pipe, rig.valve, 1e5, SET);
        assertEquals(rig.pocket(rig.drum, rig.valve, 1e5, SET), at, "a pipe between the valve and the loop");
        assertTrue(at.feeds() && at.room());
        var full = new GasPocket(0, 0, 0, 1, true, false, false);
        var behind = new GasPocket(5, 1, 1, 1, false, true, true);
        assertEquals("NO GAS BALANCE", decided(null, Double.POSITIVE_INFINITY).status());
        assertEquals("NO GAS BALANCE", decided(full, Double.POSITIVE_INFINITY).status());
        assertEquals("CHECK FLOW DIRECTION", decided(behind, Double.POSITIVE_INFINITY).status());
        // 40 kg wanted, a quarter of it over 20 s: 0.5 kg/s, or the hold's limit.
        var short40 = new GasPocket(5, 40, 40, 1, true, false, true);
        assertEquals(Signal.of(.5, Dimension.MASS_FLOW), decided(short40, Double.POSITIVE_INFINITY).out());
        assertEquals(Signal.of(.3, Dimension.MASS_FLOW), decided(short40, .3).out());
    }

    private static Scan.Regulated decided(GasPocket pocket, double most) {
        var input = ControlInput.builtIn(1, 1, "pressure", Sensor.Kind.PRESSURE, "OUTLET");
        var settings = new ControlSettings("", true, input.instance(), 2, Sensor.Unit.ABSOLUTE_PASCAL, SET, ControlSettings.Action.INLET);
        return new HoldLaws(null, new HoldLaws.Process() {
            public ControlSettings.Action action(long host, long valve) { return null; }
            public FluidWorldAuthority.InstrumentReading reading(long device) { return null; }
            public GasPocket gas(long source, long valve, double measured, double set) { return pocket; }
            public IslandCoordinator.Transported transported(long actuator) { return null; }
            public long onlineTick() { return 100; }
            public com.wormzjl.icheme.science.fluid.SimulationTime time() { return new com.wormzjl.icheme.science.fluid.SimulationTime(4); }
        }, state(), UUID.randomUUID(), settings, input, new Sensor.Reading(input.instance(), input.kind(), input.channel(), 1e5, 0, 0, 100, Instrument.Availability.AVAILABLE),
                ControlOutput.of(2, ControlOutput.Kind.VALVE_MASS_FLOW), 0)
                .hold(new Block.Hold("hold", 0, most, Block.Hold.Action.AUTO, Dimension.MASS_FLOW), Signal.of(1e5, Dimension.PRESSURE), Signal.of(SET, Dimension.PRESSURE), new double[4], 20);
    }
}
