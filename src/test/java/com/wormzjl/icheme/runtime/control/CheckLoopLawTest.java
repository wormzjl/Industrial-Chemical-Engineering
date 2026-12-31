package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.fluid.*;
import com.wormzjl.icheme.runtime.instrument.*;
import com.wormzjl.icheme.science.control.*;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.GasPocket;
import com.wormzjl.icheme.science.fluid.network.VesselGeometry;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.plant.port.CheckLaw;
import java.util.*;
import java.util.function.DoubleBinaryOperator;
import java.util.function.DoubleUnaryOperator;
import java.util.function.IntToDoubleFunction;
import org.junit.jupiter.api.Test;

/**
 * The engine's laws across check valves ({@link CheckPath}; CHECK_VALVE_CUT_PLAN.md section 15): {@link HoldLaws} on two lines stated by hand, with {@link CheckLaw}
 * between them, a cycle and a decision every 20 s. The lines are the hand model's: a centrifugal pump of 8 bar at 5 kg/s from 1.2 bar, a line of .05 bar at 1 kg/s to
 * 1.5 bar, and between two check valves in a row one of .02 bar. Water at 1000 kg/m³. Each loop comes to rest at its set, at three loads one after another.
 */
class CheckLoopLawTest {
    private static final double CYCLE = 20, FIRST = 2, BAR = 1e5, DENSITY = 1000;
    private static final long SENSOR = 3, OUTPUT = 5, TICKS = 100;

    // ---------------- two lines and the valves between them ----------------

    private static double root(double x) { return x > 0 ? Math.sqrt(x) : 0; }

    /** The pressure at which a line passes {@code q}. */
    private static double pressure(DoubleUnaryOperator line, boolean up, double q, double low, double high) {
        for (int i = 0; i < 80; i++) { double middle = (low + high) / 2; if (line.applyAsDouble(middle) > q != up) high = middle; else low = middle; }
        return (low + high) / 2;
    }

    /** What a line does in a cycle at a port that shows {@code p} and passes {@code most}, as CheckLawTest's. */
    private static CheckLaw.Side side(DoubleUnaryOperator line, boolean up, double p, double most) {
        double free = line.applyAsDouble(p), q = Math.min(most, free), slope, at = p;
        if (q < free - 1e-12) {
            double less = Math.max(1e-4 * q, 1e-7);
            at = pressure(line, up, q, up ? p : 0, up ? 4e7 : p);
            slope = Math.abs(pressure(line, up, Math.max(0, q - less), up ? p : 0, up ? 4e7 : p) - at) / less;
        } else {
            double more = Math.max(1, 1e-5 * p), moved = Math.abs(Math.min(most, line.applyAsDouble(p + (up ? more : -more))) - q);
            slope = moved > 1e-12 ? more / moved : Double.POSITIVE_INFINITY;
        }
        double still = up || line.applyAsDouble(3.9e7) > 0 ? pressure(line, up, 1e-6, 0, 4e7) : p;
        return new CheckLaw.Side(q * CYCLE, q, at, still, slope);
    }

    private static double shows(CheckLaw.Side side) { return side.flow() > 0 ? side.pressure() : side.still(); }

    /** The check valves of one line, one after another, and what each line did at its ends in the last cycle. */
    private static final class Valves {
        final CheckLaw.State[] states;
        final double[] stock;
        CheckLaw.Side[] up, down;

        Valves(int count) { states = new CheckLaw.State[count]; stock = new double[count]; }

        void cycle(DoubleUnaryOperator before, DoubleUnaryOperator behind) {
            int n = states.length;
            up = new CheckLaw.Side[n];
            down = new CheckLaw.Side[n];
            double[] in = new double[n], room = new double[n], out = new double[n], most = new double[n];
            for (int i = 0; i < n; i++) {
                var s = states[i];
                in[i] = s == null ? 1.2 * BAR : s.offer().voidPressure();
                room[i] = s == null ? 0 : s.offer().voidFlow();
                out[i] = s == null ? 1.2 * BAR : s.offer().givePressure();
                most[i] = s == null ? 0 : Math.min(s.offer().giveFlow(), stock[i] / CYCLE * (1 - 1e-6));
            }
            for (int i = 0; i < n; i++) {
                int at = i;
                up[i] = side(i == 0 ? before : p -> Math.min(most[at - 1], root((out[at - 1] - p) / (.02 * BAR))), true, in[i], room[i]);
                down[i] = side(i == n - 1 ? behind : p -> Math.min(room[at + 1], root((p - in[at + 1]) / (.02 * BAR))), false, out[i], most[i]);
            }
            for (int i = 0; i < n; i++) {
                stock[i] += up[i].mass() - down[i].mass();
                states[i] = states[i] == null ? CheckLaw.State.start(up[i].still(), down[i].still(), FIRST) : CheckLaw.cycle(states[i], CYCLE, stock[i], up[i], down[i], FIRST);
            }
        }

        double before() { return up[0].flow(); }
        double behind() { return down[states.length - 1].flow(); }

        /** As CheckCut.path has it. */
        CheckPath path(boolean outputBehind) {
            double step = 0;
            for (int i = 0; i < states.length; i++) step += shows(up[i]) - shows(down[i]);
            double carried = before() - behind();
            return new CheckPath(states.length, outputBehind, outputBehind ? carried : -carried, step, Arrays.stream(stock).sum());
        }
    }

    // ---------------- the loop ----------------

    /** One loop: its laws, its kept samples and what the plant shows them. */
    private static final class Loop implements HoldLaws.Process {
        final HoldLaws.State state = new HoldLaws.State(new HashMap<>(), new HashMap<>(), new HashMap<>());
        final UUID key = UUID.randomUUID();
        final Valves valves;
        final boolean behind;
        long tick;
        LevelRead level;
        double passes, passed, stands = Double.NaN;

        Loop(Valves valves, boolean behind) { this.valves = valves; this.behind = behind; }

        public ControlSettings.Action action(long host, long output) { return behind ? ControlSettings.Action.OUTLET : ControlSettings.Action.INLET; }
        public FluidWorldAuthority.InstrumentReading reading(long device) { return new FluidWorldAuthority.InstrumentReading(stands, 298.15, passes > 0, passes, passes / DENSITY, DENSITY); }
        public GasPocket gas(long source, long output, double measured, double set) { return null; }
        public IslandCoordinator.Transported transported(long actuator) { return new IslandCoordinator.Transported(1, 1, 0, tick, passed / DENSITY, passed, 100); }
        public long onlineTick() { return tick; }
        public SimulationTime time() { return new SimulationTime(4); }
        public CheckPath path(long source, long output, long tick) { return valves == null ? null : valves.path(behind); }
        public LevelRead level(long vessel, long actuator) { return level; }
        public ShaftTrains.Machine machine(long driver) { return new ShaftTrains.Machine(8, OUTPUT, passes / DENSITY, stands, DENSITY, null); }

        /** The next cadence: what the output passes and the water in the drum of 20 m³ and 5 m. */
        void shows(double flow, double water) {
            tick += TICKS;
            passes = flow;
            passed += flow * CYCLE;
            level = new LevelRead(new FluidView.State(2e5, 298.15, 20, water, new double[] {0, water / DENSITY, 20 - water / DENSITY}, new double[][] {{0}, {water / .018}, {0}}, SolidInventory.EMPTY, 20), VesselGeometry.prism(20, 5));
        }

        /** The flow the level loop asks for half a drum, kg/s. */
        double level(double water) { return DENSITY * decide(Sensor.Kind.LEVEL, Sensor.Unit.METRE, water / DENSITY / 4, 0, 5, 2.5, OUTPUT, ControlOutput.Kind.VALVE_VOLUME_FLOW); }

        boolean lacks() { return state.levelDecisions().get(key).lacking(); }

        double decide(Sensor.Kind kind, Sensor.Unit unit, double value, double secondary, double span, double set, long output, ControlOutput.Kind handle) {
            var input = ControlInput.builtIn(SENSOR, SENSOR, kind.name().toLowerCase(Locale.ROOT), kind, "OUTLET");
            var settings = new ControlSettings("", true, input.instance(), output, unit, set, action(SENSOR, output));
            var reading = new Sensor.Reading(input.instance(), kind, input.channel(), value, secondary, span, tick, Instrument.Availability.AVAILABLE);
            var dimension = ControlTemplates.dimension(unit);
            var answer = new HoldLaws(null, this, state, key, settings, input, reading, ControlOutput.of(output, handle), 0)
                    .hold(new Block.Hold("hold", Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, Block.Hold.Action.AUTO, ControlOutput.of(output, handle).dimension()),
                            Signal.of(value, dimension), Signal.of(set, dimension), new double[4], CYCLE);
            assertFalse(answer.refused(), () -> answer.status());
            return answer.out().value();
        }
    }

    /** What a pump of 8 bar at 5 kg/s, turning at the share {@code speed}, shows at its casing at {@code q} kg/s from 1.2 bar. */
    private static double discharge(double speed, double q) { double x = q / 5; return 1.2 * BAR + 8 * BAR * (1.21 * speed * speed - .06 * speed * x - .15 * x * x); }

    /** That pump and a line of {@code r} Pa at 1 kg/s to the check valve. */
    private static DoubleUnaryOperator pump(double speed, double r) {
        return p -> {
            if (discharge(speed, 0) <= p) return 0;
            double low = 0, high = 15;
            for (int i = 0; i < 60; i++) { double q = (low + high) / 2; if (discharge(speed, q) - r * q * q > p) low = q; else high = q; }
            return low;
        };
    }

    /** Asserts that {@code series} stands within {@code off} of {@code set} over the last ten cycles of each load of {@code cycles}. */
    private static void rests(String what, double[] series, int cycles, IntToDoubleFunction set, double off) {
        for (int load = 0; load < 3; load++)
            for (int n = (load + 1) * cycles - 10; n < (load + 1) * cycles; n++)
                assertEquals(set.applyAsDouble(load), series[n], off, what + ", load " + load + ", cycle " + n);
    }

    // ---------------- level ----------------

    /** A drum of 20 m³, half full of water, whose other stream runs at 3, 4, then 2 kg/s; its level valve stands on the far side of the check valves. */
    private static void level(int valves, boolean behind, int cycles) {
        double[] others = {3, 4, 2};
        var line = new Valves(valves);
        var loop = new Loop(line, behind);
        double water = 10_000, asked = 0;
        var levels = new double[3 * cycles];
        var flows = new double[3 * cycles];
        for (int n = 0; n < 3 * cycles; n++) {
            double most = asked;
            line.cycle(behind ? pump(1, .002 * BAR) : p -> Math.min(most, root((8 * BAR - p) / (.05 * BAR))),
                    behind ? p -> Math.min(most, root((p - 1.5 * BAR) / (.05 * BAR))) : p -> root((p - 1.5 * BAR) / (.02 * BAR)));
            water += (behind ? others[n / cycles] - line.before() : line.behind() - others[n / cycles]) * CYCLE;
            loop.shows(behind ? line.behind() : line.before(), water);
            asked = loop.level(water);
            levels[n] = water;
            flows[n] = asked;
        }
        String what = "a level valve " + (behind ? "behind " : "before ") + valves + " check valves";
        rests(what + ", the water, kg", levels, cycles, load -> 10_000, 20);
        rests(what + ", the flow asked, kg/s", flows, cycles, load -> others[load], .06);
        // One valve: never further off than the hand model's 165 kg, a tenth of a metre at most.
        if (valves == 1) for (double kg : levels) assertEquals(10_000, kg, 200, what);
    }

    /** The commonest layout of all: a drum, its pump, the pump's check valve, then the level valve. */
    @Test void aLevelValveBehindItsPumpsCheckValveComesToRest() { level(1, true, 53); }

    @Test void aLevelValveThatFillsThroughACheckValveComesToRest() { level(1, false, 53); }

    /** A line that passes 1 kg/s of the drum's 3 for sixty cycles: the drum fills by the difference, the loop says that its valve passes less, and the level comes back when the line opens. */
    @Test void aDrumFillsWhileItsValveCannotPassTheFlow() {
        var line = new Valves(1);
        var loop = new Loop(line, true);
        double water = 10_000, asked = 0;
        for (int n = 0; n < 400; n++) {
            double most = n >= 100 && n < 160 ? Math.min(1, asked) : asked;
            line.cycle(pump(1, .002 * BAR), p -> Math.min(most, root((p - 1.5 * BAR) / (.05 * BAR))));
            water += (3 - line.before()) * CYCLE;
            loop.shows(line.behind(), water);
            asked = loop.level(water);
            if (n == 99 || n == 399) {
                assertEquals(10_000, water, 20, "cycle " + n);
                assertFalse(loop.lacks(), "cycle " + n);
            }
            if (n >= 110 && n < 160) assertTrue(loop.lacks(), "cycle " + n);
        }
        assertTrue(line.stock[0] < 180, "the valve keeps under three cycles of its flow: " + line.stock[0]);
    }

    /** Across two in a row the answer comes later still: the smaller part of the error, and a longer way to rest. */
    @Test void aLevelValveBehindTwoCheckValvesComesToRest() {
        level(2, true, 150);
        level(2, false, 150);
    }

    // ---------------- rows ----------------

    /**
     * One, two and three check valves in a row between a pump at a fixed speed and an open line, whose resistance moves, come to rest at the flow the joined line would have; three in a row may go on swinging about it. Two in a row once swung for good
     * where the line behind them lost more than the one before: each saw the other's port and not the line behind it.
     */
    @Test void valvesInARowComeToRest() {
        for (int valves = 1; valves <= 3; valves++) for (double[] loads : new double[][] {{.4, .1, .8}, {2, .3, 5}, {.15, 3, .4}}) {
            var line = new Valves(valves);
            for (double load : loads) {
                double loses = load * BAR, mean = 0, least = Double.MAX_VALUE, most = 0;
                for (int n = 0; n < 140; n++) {
                    line.cycle(pump(.9, .004 * BAR), p -> root((p - 2 * BAR) / loses));
                    if (n < 100) continue;
                    mean += line.behind() / 40;
                    least = Math.min(least, line.behind());
                    most = Math.max(most, line.behind());
                }
                double low = 0, high = 15, before = .004 * BAR + (valves - 1) * .02 * BAR;
                for (int i = 0; i < 60; i++) { double q = (low + high) / 2; if (discharge(.9, q) - before * q * q > 2 * BAR + loses * q * q) low = q; else high = q; }
                String what = valves + " in a row, " + load + " bar at 1 kg/s, " + least + " to " + most + " kg/s, joined " + low;
                assertEquals(low, mean, (valves < 3 ? .01 : .05) * low, what);
                assertTrue(valves == 3 || most - least < .01 * low, what);
            }
        }
    }

    // ---------------- pressure ----------------

    /** A drive holds the pressure behind its pump's check valve at 6 bar: into an open line whose resistance moves, and onto a flow valve whose set moves. */
    @Test void aDriveComesToRestOnItsDischargePressureBehindItsCheckValve() { drive(1, 40, .01 * BAR); }

    /** Across two in a row at half its correction. */
    @Test void aDriveComesToRestAcrossTwoUnitBoundaries() { drive(2, 100, .05 * BAR); }

    /** Across three it is refused, whatever the sensor reads. */
    @Test void aDriveIsRefusedAcrossMoreThanTwoUnitBoundaries() {
        var refused = HoldLaws.drivePressure(ControlSettings.Action.INLET, 6 * BAR, new CheckPath(3, false, 0, 0, 0), 5 * BAR, 6 * BAR);
        assertTrue(refused.refused());
        assertEquals(ProgramRun.TOO_MANY_BOUNDARIES, refused.status());
        assertEquals("TOO MANY UNIT BOUNDARIES", refused.status(), "the loop's page looks for it");
    }

    private static void drive(int valves, int cycles, double off) {
        double[] resistance = {.4, .6, .3}, taken = {3, 4, 2};
        var lines = new LinkedHashMap<String, DoubleBinaryOperator>();
        lines.put("an open line", (load, p) -> root((p - 2 * BAR) / (resistance[(int) load] * BAR)));
        lines.put("flow valves", (load, p) -> Math.min(taken[(int) load], root((p - 2 * BAR) / (.05 * BAR))));
        for (var each : lines.entrySet()) {
            double own = .004 * BAR, set = 6 * BAR, speed = speed(set, 0);
            var line = new Valves(valves);
            var loop = new Loop(line, false);
            var reads = new double[3 * cycles];
            for (int n = 0; n < 3 * cycles; n++) {
                int load = n / cycles;
                line.cycle(pump(speed, own), p -> each.getValue().applyAsDouble(load, p));
                loop.tick += TICKS;
                loop.passes = line.before();
                loop.stands = discharge(speed, loop.passes);
                reads[n] = shows(line.down[valves - 1]) - own * line.behind() * line.behind();
                double wanted = loop.decide(Sensor.Kind.PRESSURE, Sensor.Unit.ABSOLUTE_PASCAL, reads[n], 0, 0, set, 9, ControlOutput.Kind.DRIVE_PRESSURE);
                speed = speed(wanted, loop.passes);
            }
            rests("a drive across " + valves + " into " + each.getKey(), reads, cycles, load -> set, off);
        }
    }

    /** The speed share at which the pump shows {@code wanted} at its last flow, as a train turns the order into one. */
    private static double speed(double wanted, double q) {
        double low = .1, high = 1.1;
        for (int i = 0; i < 50; i++) { double s = (low + high) / 2; if (discharge(s, q) > wanted) high = s; else low = s; }
        return low;
    }

    /** A valve behind the check valve holds the pressure before it, at 6, 8, then 4 bar. */
    @Test void aBackPressureValveBehindTheCheckValveComesToRest() {
        double[] sets = {6 * BAR, 8 * BAR, 4 * BAR};
        var line = new Valves(1);
        var loop = new Loop(line, true);
        double held = sets[0];
        var reads = new double[120];
        for (int n = 0; n < 120; n++) {
            double at = held;
            line.cycle(pump(1, .002 * BAR), p -> root((p - at) / (.004 * BAR)));
            loop.tick += TICKS;
            loop.passes = line.behind();
            loop.stands = at;
            reads[n] = shows(line.up[0]);
            held = Math.max(1.2 * BAR, loop.decide(Sensor.Kind.PRESSURE, Sensor.Unit.ABSOLUTE_PASCAL, reads[n], 0, 0, sets[Math.min(2, (n + 1) / 40)], OUTPUT, ControlOutput.Kind.VALVE_PRESSURE));
        }
        rests("a back-pressure valve", reads, 40, load -> sets[load], .01 * BAR);
    }

    // ---------------- flow ----------------

    /** A flow valve on a meter on the other side, at 3, 4, then 2 kg/s; with a branch of 1 kg/s between the meter and the check valve, and one between it and the valve. */
    @Test void aFlowValveComesToRestOnAMeterOnTheOtherSide() {
        double[] sets = {3, 4, 2};
        for (int valves = 1; valves <= 2; valves++)
            for (boolean behind : new boolean[] {true, false})
                for (double[] branch : new double[][] {{0, 0}, {1, 0}, {0, 1}, {1, 1}}) {
                    int cycles = 60 * valves;
                    var line = new Valves(valves);
                    var loop = new Loop(line, behind);
                    double asked = sets[0];
                    var reads = new double[3 * cycles];
                    for (int n = 0; n < 3 * cycles; n++) {
                        double most = asked, beside = branch[1];
                        line.cycle(behind ? pump(1, .002 * BAR) : p -> Math.max(0, Math.min(most, root((8 * BAR - p) / (.05 * BAR))) - beside),
                                behind ? p -> { double free = root((p - 1.5 * BAR) / (.05 * BAR)); return Math.min(most, free) + Math.min(beside, free); } : p -> root((p - 1.5 * BAR) / (.02 * BAR)));
                        loop.tick += TICKS;
                        double near = behind ? line.before() : line.behind(), far = behind ? line.behind() : line.before();
                        loop.passes = behind ? Math.max(0, Math.min(most, far - beside)) : far > 0 ? far + beside : 0;
                        reads[n] = Math.max(0, near + (behind ? branch[0] : -branch[0]));
                        asked = loop.decide(Sensor.Kind.FLOW, Sensor.Unit.KILOGRAM_PER_SECOND, reads[n], reads[n] / DENSITY, 0, sets[Math.min(2, (n + 1) / cycles)], OUTPUT, ControlOutput.Kind.VALVE_MASS_FLOW);
                    }
                    rests("a flow valve " + (behind ? "behind " : "before ") + valves + ", branches " + Arrays.toString(branch), reads, cycles, load -> sets[load], .02);
                }
    }

    // ---------------- the laws themselves ----------------

    /** Inside one network the level takes all of its error back in a cadence, the flow and the pressure loops their old forms: each number is the old law's, written out, to the bit. */
    @Test void insideOneNetworkEveryLawIsAsItWas() {
        var loop = new Loop(null, true);
        double[] water = {10_300, 10_260, 10_130}, flow = {3, 3.5, 4.25};
        double before = Double.NaN;
        for (int n = 0; n < water.length; n++) {
            loop.shows(flow[n], water[n]);
            double is = water[n] / DENSITY, passed = n == 0 ? flow[n] / DENSITY : (loop.passed / DENSITY - (loop.passed - flow[n] * CYCLE) / DENSITY) / CYCLE;
            double horizon = InventoryControl.horizon(CYCLE, n == 0 ? 0 : CYCLE, CYCLE);
            assertEquals(Math.max(0, InventoryControl.target(is, 10, passed, before, n == 0 ? 0 : CYCLE, horizon, true)) * DENSITY, loop.level(water[n]), "the level, cadence " + n);
            before = is;
        }
        loop.stands = 6.5 * BAR;
        assertEquals(6.5 * BAR + 6 * BAR - 7.25 * BAR, loop.decide(Sensor.Kind.PRESSURE, Sensor.Unit.ABSOLUTE_PASCAL, 7.25 * BAR, 0, 0, 6 * BAR, OUTPUT, ControlOutput.Kind.VALVE_PRESSURE), "the pressure");
        assertEquals(4 * loop.passes / 3.3, loop.decide(Sensor.Kind.FLOW, Sensor.Unit.KILOGRAM_PER_SECOND, 3.3, 3.3 / DENSITY, 0, 4, OUTPUT, ControlOutput.Kind.VALVE_MASS_FLOW), "the flow");
    }

    /** On a line at rest the valves have nothing under way, and each law answers what it does inside one network. */
    @Test void onALineAtRestTheValvesChangeNothing() {
        var rest = new CheckPath(1, true, 0, 0, 100);
        assertEquals(4, HoldLaws.across(4, 4, 4, rest), "on its set the flow stands");
        assertEquals(5, HoldLaws.across(4, 3, 4, rest), "and moves by what the meter is off");
        var inside = HoldLaws.driveFlow(4, 4, 4, Sensor.Unit.KILOGRAM_PER_SECOND, .004, 1000);
        assertEquals(inside.out().value(), HoldLaws.driveFlow(4, 4, 4, Sensor.Unit.KILOGRAM_PER_SECOND, .004, 1000, rest).out().value(), 1e-18);
        assertEquals(HoldLaws.driveFlow(3, 3, 4, Sensor.Unit.KILOGRAM_PER_SECOND, .005, 1000), HoldLaws.driveFlow(3, 3, 4, Sensor.Unit.KILOGRAM_PER_SECOND, .005, 1000, null), "inside one network, to the bit");
    }

    // ---------------- a separator whose oil is gone ----------------

    /**
     * A separator of 3 m by 8 m whose water drain is shut (batch 2026-12-31-hold-17039): the water rises out of its boot, the last oil leaves, and the oil
     * valve shuts. The gas that follows the oil counts as volume that passes the valve and does not hold it open. {@code overWater} false is the loop that
     * counts all the liquid, which emptied a hydrogen loop.
     */
    @Test void theOilValveShutsWhenOnlyWaterIsLeft() {
        var drum = VesselGeometry.round(VesselGeometry.Form.HORIZONTAL_DRUM, 3, 8, 1, 1.6);
        double set = .075, water = 1.2, oil = drum.volumeAt(set) - water, asked = 0;
        var loop = new Loop(null, true);
        for (int n = 0; n < 200; n++) {
            double left = Math.min(oil, asked * CYCLE);
            loop.shows(asked * DENSITY, 0);
            oil += (n < 60 ? .002 : 0) * CYCLE - left;
            water += .001 * CYCLE;
            double gas = drum.capacity() - oil - water;
            loop.level = new LevelRead(new FluidView.State(130e5, 318, drum.capacity(), (oil + water) * DENSITY, new double[] {oil, water, gas}, new double[][] {{oil}, {water}, {gas}}, SolidInventory.EMPTY, drum.capacity()), drum, true);
            asked = loop.decide(Sensor.Kind.LEVEL, Sensor.Unit.METRE, drum.heightAt(oil + water), 0, 3, set, OUTPUT, ControlOutput.Kind.VALVE_VOLUME_FLOW);
        }
        assertTrue(water > drum.bootCapacity() + .5 && oil < 1e-3 + drum.volumeAt(set), "water " + water + ", oil " + oil);
        assertEquals(0, asked, "the valve's flow, m3/s, with oil " + oil);
    }
}
