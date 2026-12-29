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

        /** The pressure at its sensor: a vessel's, or a line's as an instrument on it reads. */
        double reads() {
            if (sensor == rig.drum && (rig.compressor == 0 || rig.round)) return rig.pressure(sensor);
            var line = rig.reading(sensor);
            return line == null ? 1e5 : line.pressure();
        }

        Scan.Regulated decide() {
            var input = ControlInput.builtIn(sensor, sensor, "pressure", Sensor.Kind.PRESSURE, "OUTLET");
            var settings = new ControlSettings("", true, input.instance(), valve, Sensor.Unit.ABSOLUTE_PASCAL, set, ControlSettings.Action.INLET);
            double now = reads();
            var reading = new Sensor.Reading(input.instance(), input.kind(), input.channel(), now, 0, 0, rig.shown(sensor), Instrument.Availability.AVAILABLE);
            return new HoldLaws(null, new HoldLaws.Process() {
                public ControlSettings.Action action(long host, long valve) { return ControlSettings.Action.INLET; }
                public FluidWorldAuthority.InstrumentReading reading(long device) { return rig.reading(device); }
                public GasPocket gas(long source, long valve, double measured, double set) { return rig.pocket(source, valve, measured, set); }
                public IslandCoordinator.Transported transported(long actuator) { return rig.transported(actuator); }
                public long onlineTick() { return rig.tick(); }
                public com.wormzjl.icheme.science.fluid.SimulationTime time() { return rig.time(); }
                public CheckPath path(long source, long output, long tick) { return rig.path(source, output, tick); }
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
            off[k] = loops[0].reads() / loops[0].set - 1;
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

    /** The make-up valve before a check valve, the drum behind it: the pocket is read in the drum's network, and the drum comes to its set and stays there. */
    @Test void aDrumsPressureIsHeldThroughACheckValve() {
        var rig = rig(false, false, true).checked();
        assertNotNull(rig.path(rig.drum, rig.valve, rig.tick()));
        assertTrue(rig.pocket(rig.drum, rig.valve, SET, SET).feeds(), "the check valve's port feeds it");
        var loop = new Loop(rig, state(), rig.drum, rig.valve);
        loop.set = 100e5;
        run(rig, 40, 0, loop).print("through a check valve, from empty to 100 bar");
        loop.set = SET;
        rig.set(rig.outlet, .5);
        var up = run(rig, 60, 0, loop);
        up.print("through a check valve, 100 to 138 bar at 0.5 kg/s");
        assertTrue(up.off(50) < .005, "it stands: " + up.off(50));
        assertEquals(.5, up.last(), .02);
    }

    @Test void aLoopsPressureIsHeldThroughItsCompressor() { holds("loop", true, 0, .01); }

    /** An absorber's gas space in the loop takes 2 % of the gas that comes round: the make-up covers that too, and the pressure stands on its set. */
    @Test void aLoopWithAnAbsorberIsHeldAtItsSet() {
        var rig = rig(true, false, true);
        var loop = new Loop(rig, state(), rig.drum, rig.valve);
        run(rig, 45, 0, loop).print("loop before its absorber, from empty");
        rig.set(rig.outlet, .5);
        run(rig, 30, 0, loop).print("loop before its absorber, 0.5 kg/s taken");
        rig.absorbs(.02);
        var on = run(rig, 45, 0, loop);
        on.print("loop, its absorber on");
        assertTrue(on.under(0) < .01, "under by " + on.under(0));
        assertTrue(on.off(40) < .0005, "it stands: " + on.off(40));
        // The make-up joins ahead of the absorber: 2 % of it and of what the compressor sends round, 0.067 m3/s of the drum's gas.
        assertEquals((.5 + .02 * .067 * rig.gas(rig.drum) / 10) / .98, on.last(), 2e-3, "the make-up covers what the solvent takes");
        var pocket = rig.pocket(rig.drum, rig.valve, SET, SET);
        assertEquals(rig.gas(rig.drum) + rig.gas(rig.vessel), pocket.held(), 1e-9 * pocket.held(), "the absorber's gas is the loop's");
        assertTrue(pocket.feeds());
    }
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

    private static final double SUCTION = 120e5, DRAW = .05;

    /** The loop of a transmitter on {@link PressureFillRig#suction}'s lines, two cadences after its build, nothing in the lines yet. */
    private static Loop suction(double volume) {
        var rig = PressureFillRig.suction(DRAW, volume);
        rig.cadence();
        rig.cadence();
        var loop = new Loop(rig, state(), rig.pipe, rig.valve);
        loop.set = SUCTION;
        return loop;
    }

    /** Lines alone, from empty: the machine's draw brings the suction to its set, and the make-up is what the machine draws less what else comes in; {@code late} cadences of dead time. */
    private static void draws(String what, double volume, int late, int decisions, double over) {
        var loop = suction(volume);
        var rig = loop.rig;
        rig.set(rig.inlet, .3);
        var up = run(rig, 45, late, loop);
        up.print(what + ", from empty with 0.3 kg/s beside it");
        double draw = rig.reading(rig.compressor).massFlow();
        assertTrue(up.over(0) < over, "over by " + up.over(0));
        assertTrue(up.within(.01) <= decisions, "within 1 % after " + up.within(.01));
        assertTrue(up.off(40) < .002, "it stands: " + up.off(40));
        assertEquals(draw - .3, up.last(), .01 * draw);
        rig.set(rig.inlet, .15);
        var dip = run(rig, 45, late, loop);
        dip.print(what + ", half of it lost");
        assertTrue(dip.within(.01) <= decisions, "within 1 % again after " + dip.within(.01));
        assertEquals(draw - .15, dip.last(), .01 * draw);
    }

    @Test void aCompressorsSuctionIsHeldWithoutAVessel() { draws("suction", 0, 0, 20, .01); }

    @Test void aCadenceOfDeadTimeLeavesASuctionStable() { draws("suction, a cadence late", 0, 1, 30, .02); }

    @Test void aSuctionDrumIsHeldByBoth() { draws("suction with 2 m3", 2, 0, 25, .02); }

    @Test void aCadenceOfDeadTimeLeavesASuctionDrumStable() { draws("suction with 2 m3, a cadence late", 2, 1, 25, .02); }

    /**
     * A recycle loop: what the compressor draws comes back at the suction less the 0.1 kg/s the loop uses, a cadence later and mixed over {@code mixed} cadences of the
     * loop's vessels. What the machine draws more then adds up in the loop: a correction by the draw's lack alone swings for good. From empty, then with the use
     * doubled, each within 1 % in {@code decisions}.
     */
    private static void loops(int late, double mixed, int decisions) {
        var loop = suction(0);
        var rig = loop.rig;
        double back = 0, use = .1, most = 0, least = 0;
        int cadences = 100, settled = 0;
        var asked = new ArrayDeque<Double>();
        for (int k = 0; k < 2 * cadences; k++) {
            if (k == cadences) use = .2;
            var line = rig.reading(rig.compressor);
            double draw = line == null ? 0 : line.massFlow();
            back += (1 - Math.exp(-1 / mixed)) * (Math.max(0, draw - use) - back);
            asked.add(loop.decide().out().value());
            if (asked.size() > late) rig.set(rig.valve, asked.remove());
            rig.set(rig.inlet, back);
            rig.cadence();
            double off = loop.reads() / SUCTION - 1;
            most = Math.max(most, off);
            least = Math.min(least, off);
            if (Math.abs(off) > .01) settled = k % cadences + 1;
            if (k == cadences - 1 || k == 2 * cadences - 1) {
                System.out.printf("PRESSURE_FILL loop, late %d, mixed over %.0f, use %.1f: most over %.1f %%, most under %.1f %%, within 1 %% after %d cadences, at the end %.3f %% off at %.4f kg/s%n", late, mixed, use, 100 * most, -100 * least, settled, 100 * off, rig.reading(rig.valve).massFlow());
                assertTrue(settled <= decisions, "within 1 % after " + settled);
                assertEquals(use, rig.reading(rig.valve).massFlow(), .002);
                most = least = settled = 0;
            }
        }
        rig.sound("loop");
    }

    @Test void aLoopsOwnGasComingRoundIsNoSwing() {
        for (double mixed : new double[] {1, 3, 15}) {
            loops(0, mixed, 55);
            loops(1, mixed, 85);
        }
    }

    /**
     * U-300's loop: the make-up joins behind the recycle compressor, and a reactor takes it before it reaches the drum, {@code round} cadences later. From empty and with the use half as much
     * again the pressure comes to its set and stands there.
     */
    @Test void aMakeupThatGoesRoundFirstComesToRest() {
        for (int round : new int[] {1, 3, 6}) {
            var rig = PressureFillRig.round(.155, 30);
            rig.cadence();
            rig.cadence();
            var loop = new Loop(rig, state(), rig.drum, rig.valve);
            loop.set = 46.5e5;
            var back = new ArrayDeque<>(Collections.nCopies(round, 0.0));
            double use = .05, most = 0, dip = 0, last = 0;
            for (int k = 0; k < 420; k++) {
                if (k == 210) use = .075;
                var drawn = rig.reading(rig.compressor);
                var fed = rig.reading(rig.valve);
                back.add(Math.max(0, (drawn == null ? 0 : drawn.massFlow()) + (fed == null ? 0 : fed.massFlow()) - use));
                rig.set(rig.inlet, back.remove());
                rig.set(rig.valve, Math.min(1, loop.decide().out().value()));
                rig.cadence();
                double off = loop.reads() / loop.set - 1;
                if (k >= 210) dip = Math.min(dip, off);
                most = Math.max(most, off);
                if (k == 209 || k == 419) {
                    assertEquals(0, off, 1e-3, "at its set, " + round + " cadences round");
                    assertEquals(last, off, 1e-4, "it stands");
                    assertEquals(use, rig.reading(rig.valve).massFlow(), .03 * use);
                }
                last = off;
            }
            assertTrue(rig.pocket(rig.drum, rig.valve, loop.set, loop.set).round(), "nothing the valve fills stands before the user");
            System.out.printf("PRESSURE_FILL round after %d cadences: most over %.2f %%, dip with the use half as much again %.2f %%%n", round, 100 * most, 100 * dip);
            assertTrue(most < .1, "over by " + most);
            rig.sound("round");
        }
        var joined = rig(true, false, true);
        assertFalse(joined.pocket(joined.drum, joined.valve, SET, SET).round(), "a vessel behind the machine takes the make-up at once");
    }

    @Test void aMachineThatStandsAsksForNothing() {
        var loop = suction(0);
        var rig = loop.rig;
        run(rig, 20, 0, loop);
        rig.run(false);
        var still = run(rig, 6, 0, loop);
        assertEquals(0, loop.decide().out().value());
        assertEquals(0, still.last(), 1e-6);
        rig.run(true);
        var again = run(rig, 45, 0, loop);
        again.print("suction, the machine started again");
        assertTrue(again.within(.01) <= 35, "within 1 % after " + again.within(.01));
        assertEquals(rig.reading(rig.compressor).massFlow(), again.last(), 1e-3);
        assertTrue(again.last() > .4, "it draws again: " + again.last());
        // Read behind the machine: what it draws from is another space.
        var behind = rig.pocket(rig.outlet, rig.valve, SUCTION, SUCTION + 1e5);
        assertTrue(behind == null || !behind.draws(), "a machine draws nothing from its discharge");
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
