package com.wormzjl.icheme.science.plant.port;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleUnaryOperator;
import org.junit.jupiter.api.Test;

/**
 * {@link CheckLaw} between two sides stated by hand: each side is a flow at a pressure, run for a cycle of 20 s against what the law showed it, and
 * gives only what the account holds. The placements are the plan's (CHECK_VALVE_CUT_PLAN.md, 3.2 and 3.4); the true flow is the joined line's.
 */
class CheckLawTest {
    private static final double CYCLE = 20, FIRST = 2, BAR = 1e5;
    private static final int STEPS = 20;

    /** A side: the flow it passes at a pressure at the valve; upstream it falls with it, downstream it rises. */
    private static class Line {
        final boolean up;
        final DoubleUnaryOperator flow;
        /** The gas volume behind the line, where its pressure moves by {@code perKg} with what passes. */
        double volume = Double.NaN, perKg;
        Line(boolean up, DoubleUnaryOperator flow) { this.up = up; this.flow = flow; }
        double at(double p) { return Math.max(0, flow.applyAsDouble(p)); }
        CheckLaw.Side run(double pressure, double most) {
            double start = volume;
            var ran = go(pressure, most);
            double end = volume, slope;
            volume = start;
            if (ran.told) {
                double less = Math.max(1e-4 * ran.flow, 1e-7);
                slope = Math.abs(go(pressure, Math.max(0, ran.flow - less)).pressure - ran.pressure) / less;
            } else {
                double more = Math.max(1, 1e-5 * pressure), moved = Math.abs(go(pressure + (up ? more : -more), most).flow - ran.flow);
                slope = moved > 1e-12 ? more / moved : Double.POSITIVE_INFINITY;
            }
            volume = end;
            // Without flow: the pressure at which the line would begin to pass; behind a blocked line, the one it is offered.
            double still = up ? pressure(1e-6, 0, 4e7) : at(3.9e7) > 0 ? pressure(1e-6, 0, 4e7) : pressure;
            return new CheckLaw.Side(ran.mass, ran.flow, ran.pressure, still, slope);
        }
        private record Ran(double mass, double flow, double pressure, boolean told) {}
        private Ran go(double p, double most) {
            double mass = 0, q = 0;
            for (int i = 0; i < STEPS; i++) {
                q = Math.min(most, at(p));
                mass += q * CYCLE / STEPS;
                if (!Double.isNaN(volume)) volume += (up ? -1 : 1) * perKg * q * CYCLE / STEPS;
            }
            boolean told = q < at(p) - 1e-12;
            return new Ran(mass, q, told ? up ? pressure(q, p, 4e7) : pressure(q, 0, p) : p, told);
        }
        /** The pressure at which this side passes {@code q}. */
        double pressure(double q, double low, double high) {
            for (int i = 0; i < 80; i++) { double middle = (low + high) / 2; if (at(middle) > q != up) high = middle; else low = middle; }
            return (low + high) / 2;
        }
    }
    private static double root(double x) { return x > 0 ? Math.sqrt(x) : 0; }
    /** From a pressure, through a resistance. */
    private static Line supply(double pressure, double r) { return new Line(true, p -> root((pressure - p) / r)); }
    /** A flow valve or a level valve that passes its set up to a pressure. */
    private static Line set(double flow, double most) { return new Line(true, p -> p < most ? flow : 0); }
    private static Line plunger(double flow, double slip, double most) { return new Line(true, p -> p < most ? flow * (1 - slip * p / most) : 0); }
    /** The engine's centrifugal pump: 8 bar at 5 kg/s, from 1.2 bar. */
    private static Line pump() {
        double head = 8 * BAR, rated = 5, source = 1.2 * BAR, r = .002 * BAR;
        return new Line(true, p -> {
            if (source + head * 1.21 <= p) return 0;
            double low = 0, high = 3 * rated;
            for (int i = 0; i < 60; i++) {
                double q = (low + high) / 2, x = q / rated;
                if (source + head * (1.21 - .06 * x - .15 * x * x) - r * q * q > p) low = q; else high = q;
            }
            return low;
        });
    }
    private static Line stopped() { return new Line(true, p -> 0); }
    private static Line sink(double pressure, double r) { return new Line(false, p -> root((p - pressure) / r)); }
    private static Line blocked() { return new Line(false, p -> 0); }
    /** A flow valve behind the check valve. */
    private static Line taken(double flow, double sink, double r) { return new Line(false, p -> Math.min(flow, root((p - sink) / r))); }
    private static Line suction(double flow, double pressure) { return new Line(false, p -> flow * p / pressure); }
    private static Line vessel(boolean up, double pressure, double perKg, double r) {
        var volume = new Line[1];
        volume[0] = new Line(up, p -> root((up ? volume[0].volume - p : p - volume[0].volume) / r));
        volume[0].volume = pressure;
        volume[0].perKg = perKg;
        return volume[0];
    }

    /** One cycle of a run: what was taken and given, kg/s, the account after it, kg, the state, and what the upstream line stood at without flow. */
    private record Cycle(double taken, double given, double account, CheckLaw.State state, double still) {}
    private static List<Cycle> run(Line up, Line down, double start, int cycles, Map<Integer, Line> changes) {
        var state = CheckLaw.State.start(up.pressure(1e-6, 0, 4e7), start, FIRST);
        double account = 0;
        var ran = new ArrayList<Cycle>();
        for (int n = 0; n < cycles; n++) {
            var change = changes.get(n);
            if (change != null) { if (change.up) up = change; else down = change; }
            var offer = state.offer();
            var above = up.run(offer.voidPressure(), offer.voidFlow());
            var below = down.run(offer.givePressure(), Math.min(offer.giveFlow(), account / CYCLE * (1 - 1e-6)));
            account += above.mass() - below.mass();
            assertTrue(account >= 0, "cycle " + n + " gave more than the account held");
            state = CheckLaw.cycle(state, CYCLE, account, above, below, FIRST);
            ran.add(new Cycle(above.mass() / CYCLE, below.mass() / CYCLE, account, state, above.still()));
        }
        return ran;
    }
    private record Placement(String name, Line up, Line down, double start, double flow) {}
    private static List<Placement> placements() {
        return List.of(
                new Placement("a level valve, a long line, a drum", set(1.82, 130 * BAR), sink(1.75 * BAR, .15 * BAR / 3.3124), 1.75 * BAR, 1.82),
                new Placement("a plunger pump into a reactor line", plunger(.72, .004, 165 * BAR), sink(49 * BAR, .02 * BAR / .5184), 49 * BAR, .7191),
                new Placement("a pump of 12 bar, a long line", supply(12 * BAR, .025 * BAR), sink(2 * BAR, .2 * BAR), 2 * BAR, 6.6667),
                new Placement("a centrifugal pump, a long line", pump(), sink(1.2 * BAR, .3 * BAR), 1.2 * BAR, 5.124),
                new Placement("a centrifugal pump, a flow valve behind", pump(), taken(4, 1.5 * BAR, .05 * BAR), 1.5 * BAR, 4),
                new Placement("a make-up train on its spillback, a flow valve behind", supply(159.6 * BAR, .3 * BAR / .3969), taken(.63, 152 * BAR, 2 * BAR / .3969), 152 * BAR, .63),
                new Placement("an import into a header with two suctions", supply(21.5 * BAR, 2e3 / 1.96), suction(1.4, 21.5 * BAR), 20 * BAR, 1.3987),
                new Placement("drum to drum by gravity", supply(1.23 * BAR, 20), sink(1.2 * BAR, 100), 1.2 * BAR, 5));
    }

    @Test
    void everyPlacementPassesTheJoinedLinesFlowBySixCycles() {
        for (var place : placements()) {
            var ran = run(place.up, place.down, place.start, 40, Map.of());
            for (int n = 6; n < 40; n++) assertEquals(place.flow, ran.get(n).given, .03 * place.flow, place.name + ", given in cycle " + n);
            var rest = ran.getLast();
            assertEquals(place.flow, rest.given, 1e-3 * place.flow, place.name + ", given at rest");
            assertEquals(place.flow, rest.taken, 1e-3 * place.flow, place.name + ", taken at rest");
            double cycles = rest.account / (place.flow * CYCLE);
            assertTrue(cycles > 1.24 && cycles < 2.01, place.name + ": " + cycles + " cycles in the account");
            assertTrue(rest.state.settled(), place.name);
        }
    }

    @Test
    void theOutletIsNeverShownMoreThanTheUpstreamLineCanReach() {
        for (var place : placements())
            for (var cycle : run(place.up, place.down, place.start, 40, Map.of()))
                assertTrue(cycle.state.offer().givePressure() <= 1.0011 * cycle.still, place.name + ": " + cycle.state.offer() + " over " + cycle.still);
    }

    /**
     * Two check valves in a row, a plain line of .02 bar at 1 kg/s between them, from each supply into a flow valve or an open line: the first gulp starves the
     * line between, and both valves still come to the joined line's flow.
     */
    @Test
    void twoValvesInARowPassTheFlow() {
        var cases = List.of(
                new Placement("a pump, a flow valve", pump(), taken(3, 1.5 * BAR, .05 * BAR), 1.2 * BAR, 3),
                new Placement("a pump, a small flow", pump(), taken(1, 1.5 * BAR, .05 * BAR), 1.2 * BAR, 1),
                new Placement("a tank at 1.5 bar, a flow valve", supply(1.5 * BAR, .02 * BAR), taken(1, .95 * BAR, .02 * BAR), 1.2 * BAR, 1),
                new Placement("a pump, a long line", pump(), sink(1.2 * BAR, .3 * BAR), 1.2 * BAR, 4.98),
                new Placement("a level valve, a long line", set(1.82, 130 * BAR), sink(1.75 * BAR, .045 * BAR), 1.75 * BAR, 1.82));
        for (var place : cases) {
            double between = .02 * BAR;
            CheckLaw.State one = null, two = null;
            double first = 0, second = 0, given = 0;
            for (int n = 0; n < 150; n++) {
                double shown = one == null ? place.start : one.offer().givePressure(), most = one == null ? 0 : Math.min(one.offer().giveFlow(), first / CYCLE * (1 - 1e-6));
                double wanted = two == null ? place.start : two.offer().voidPressure(), room = two == null ? 0 : two.offer().voidFlow();
                var a = place.up.run(one == null ? place.start : one.offer().voidPressure(), one == null ? 0 : one.offer().voidFlow());
                var b = new Line(false, p -> Math.min(room, root((p - wanted) / between))).run(shown, most);
                var c = new Line(true, p -> Math.min(most, root((shown - p) / between))).run(wanted, room);
                var d = place.down.run(two == null ? place.start : two.offer().givePressure(), two == null ? 0 : Math.min(two.offer().giveFlow(), second / CYCLE * (1 - 1e-6)));
                first += a.mass() - b.mass();
                second += c.mass() - d.mass();
                given = d.mass() / CYCLE;
                one = one == null ? CheckLaw.State.start(a.still(), b.still(), FIRST) : CheckLaw.cycle(one, CYCLE, first, a, b, FIRST);
                two = two == null ? CheckLaw.State.start(c.still(), d.still(), FIRST) : CheckLaw.cycle(two, CYCLE, second, c, d, FIRST);
                if (n >= 60) assertEquals(place.flow, given, .01 * place.flow, place.name + ", given in cycle " + n);
            }
            assertTrue(first + second < 6 * place.flow * CYCLE, place.name + ": " + (first + second) + " kg in the two");
        }
    }

    @Test
    void aBlockedLineShutsTheValveWithinThreeCyclesAndOpensItAgain() {
        for (var place : placements().subList(0, 4)) {
            var ran = run(place.up, place.down, place.start, 60, Map.of(20, blocked(), 40, place.down));
            for (int n = 23; n < 40; n++) assertEquals(0, ran.get(n).taken, 1e-4 * place.flow, place.name + ", taken in cycle " + n);
            for (int n = 20; n < 40; n++) assertEquals(0, ran.get(n).given, place.name + ", given in cycle " + n);
            assertTrue(ran.get(39).account < 4.1 * place.flow * CYCLE, place.name + ": " + ran.get(39).account + " kg behind a blocked line");
            for (int n = 47; n < 60; n++) assertEquals(place.flow, ran.get(n).given, .03 * place.flow, place.name + ", given again in cycle " + n);
        }
    }

    @Test
    void aStoppedPumpGivesWhatStoodInTheValveAndNothingComesBack() {
        var ran = run(pump(), sink(1.2 * BAR, .3 * BAR), 1.2 * BAR, 70, Map.of(20, stopped(), 40, pump()));
        for (int n = 23; n <= 40; n++) assertEquals(0, ran.get(n).given, .01, "given in cycle " + n);
        assertEquals(0, ran.get(39).account, .1, "left in the valve");
        assertEquals(5.124, ran.getLast().given, .01, "given after the pump's restart");
    }

    /** The plan's table 3.4: what is given in the first, third and eighth cycle after a disturbance, and at the end. */
    @Test
    void aDisturbedLineGoesToItsNewFlow() {
        assertAfter("the line's resistance doubled", run(supply(12 * BAR, .025 * BAR), sink(2 * BAR, .2 * BAR), 2 * BAR, 60, Map.of(20, sink(2 * BAR, .4 * BAR))), 4.71, 4.83, 4.85, 4.851);
        assertAfter("the flow valve from 4 to 2 kg/s", run(pump(), taken(4, 1.5 * BAR, .05 * BAR), 1.5 * BAR, 60, Map.of(20, taken(2, 1.5 * BAR, .05 * BAR))), 2, 2, 2, 2);
        assertAfter("the lower drum 2 of 3 kPa higher", run(supply(1.23 * BAR, 20), sink(1.2 * BAR, 100), 1.2 * BAR, 60, Map.of(20, sink(1.22 * BAR, 100))), 2.24, 2.79, 2.89, 2.887);
        // The header falls under the loop: what the account held goes, and nothing after it.
        assertAfter("the make-up's header at 140 bar", run(supply(159.6 * BAR, .3 * BAR / .3969), taken(.63, 152 * BAR, 2 * BAR / .3969), 152 * BAR, 60, Map.of(20, supply(140 * BAR, .3 * BAR / .3969))), .63, 0, 0, 0);
    }
    private static void assertAfter(String what, List<Cycle> ran, double first, double third, double eighth, double end) {
        assertEquals(first, ran.get(20).given, .02, what + ", first cycle");
        assertEquals(third, ran.get(22).given, .02, what + ", third cycle");
        assertEquals(eighth, ran.get(27).given, .02, what + ", eighth cycle");
        assertEquals(end, ran.getLast().given, .005, what + ", at the end");
        assertEquals(ran.getLast().given, ran.getLast().taken, .005, what + ", taken at the end");
    }

    /** A level valve of 1.82 kg/s into a flow valve of 1: the line passes the smaller, and the level valve's side stands at its own pressure. */
    @Test
    void ofTwoSetFlowsTheSmallerIsTheLines() {
        var ran = run(set(1.82, 130 * BAR), taken(1, 2 * BAR, .05 * BAR), 2 * BAR, 60, Map.of());
        for (int n = 10; n < 60; n++) {
            assertEquals(1, ran.get(n).given, 1e-6, "given in cycle " + n);
            assertEquals(1, ran.get(n).taken, n < 40 ? 1e-3 : 1e-6, "taken in cycle " + n);
        }
        assertEquals(130 * BAR, ran.getLast().state.offer().givePressure(), .01 * 130 * BAR);
    }

    /**
     * A flow valve on each side, from 8 bar and into 1.5, over 5,000 cycles, some seven hours of play. At one set of 2 kg/s the pressure between them is free and stands where it was. With the first 5 %
     * over, it goes up until that valve stands wide open; with it 5 % under, down until the second does; and then the two flows are one.
     */
    @Test
    void betweenTwoFlowValvesThePressureStands() {
        double[][] cases = {{2, 2, 0}, {2.1, 2, 7.8}, {1.9, 2, 1.68}};
        for (var c : cases) {
            var ran = run(new Line(true, p -> Math.min(c[0], root((8 * BAR - p) / (.05 * BAR)))), taken(c[1], 1.5 * BAR, .05 * BAR), 1.2 * BAR, 5000, Map.of());
            double flow = Math.min(c[0], c[1]), began = shown(ran.get(40).state);
            for (int n = 40; n < 5000; n++) {
                var cycle = ran.get(n);
                String what = c[0] + " before and " + c[1] + " behind, cycle " + n;
                assertEquals(flow, cycle.given, 1e-3 * flow, what + ", given");
                assertEquals(flow, cycle.taken, 1e-3 * flow, what + ", taken");
                assertEquals(began, shown(cycle.state), .01 * began, what + ", the pressure");
            }
            if (c[2] > 0) assertEquals(c[2] * BAR, shown(ran.getLast().state), .01 * c[2] * BAR, c[0] + " before and " + c[1] + " behind");
            assertTrue(ran.getLast().state.settled());
        }
    }
    /** The pressure the law found; the other port stands a little off it. */
    private static double shown(CheckLaw.State state) { return state.flowDown() ? state.offer().voidPressure() : state.offer().givePressure(); }

    /** {@code n} equal pumps, each behind its own check valve, into one line of {@code r} bar at 1 kg/s from each: per cycle, the first one's given flow and whether it says it is settled. */
    private static List<double[]> sideBySide(int n, double r, int cycles) {
        double sink = 1.2 * BAR, line = r * BAR / n / n, own = .002 * BAR;
        var pumps = new Line[n];
        var states = new CheckLaw.State[n];
        double[] account = new double[n];
        for (int i = 0; i < n; i++) { pumps[i] = pump(); states[i] = CheckLaw.State.start(pumps[i].pressure(1e-6, 0, 4e7), sink, FIRST); }
        var ran = new ArrayList<double[]>();
        for (int k = 0; k < cycles; k++) {
            var above = new CheckLaw.Side[n];
            double[] most = new double[n], shown = new double[n];
            for (int i = 0; i < n; i++) {
                above[i] = pumps[i].run(states[i].offer().voidPressure(), states[i].offer().voidFlow());
                most[i] = Math.min(states[i].offer().giveFlow(), account[i] / CYCLE * (1 - 1e-6));
                shown[i] = states[i].offer().givePressure();
            }
            double joint = joint(most, shown, own, line, sink);
            var below = new CheckLaw.Side[n];
            for (int i = 0; i < n; i++) {
                double q = given(joint, most[i], shown[i], own), slope;
                boolean told = q >= most[i] - 1e-9;
                if (told) {
                    double less = Math.max(1e-4 * most[i], 1e-7);
                    var moved = most.clone();
                    moved[i] -= less;
                    slope = Math.abs(joint - joint(moved, shown, own, line, sink)) / less + 2 * own * q;
                } else {
                    var moved = shown.clone();
                    moved[i] += 10;
                    slope = 10 / Math.max(1e-15, given(joint(most, moved, own, line, sink), most[i], moved[i], own) - q);
                }
                below[i] = new CheckLaw.Side(q * CYCLE, q, told ? joint + own * q * q : shown[i], joint, slope);
            }
            for (int i = 0; i < n; i++) {
                account[i] += above[i].mass() - below[i].mass();
                states[i] = CheckLaw.cycle(states[i], CYCLE, account[i], above[i], below[i], FIRST);
            }
            ran.add(new double[] {below[0].flow(), states[0].settled() ? 1 : 0});
        }
        return ran;
    }
    private static double given(double joint, double most, double shown, double own) { return Math.min(most, root((shown - joint) / own)); }
    /** The pressure where the pumps' lines meet: what they give there goes down the common line. */
    private static double joint(double[] most, double[] shown, double own, double line, double sink) {
        double low = 0, high = 4e7;
        for (int i = 0; i < 80; i++) {
            double p = (low + high) / 2, sum = -root((p - sink) / line);
            for (int k = 0; k < most.length; k++) sum += given(p, most[k], shown[k], own);
            if (sum > 0) low = p; else high = p;
        }
        return (low + high) / 2;
    }

    @Test
    void pumpsSideBySideSettleOnALineThatPassesTheirFlow() {
        double[][] cases = {{2, .05, 9.283}, {2, .3, 5.109}, {2, 2, 2.149}, {4, .05, 9.283}, {4, .3, 5.109}};
        for (var c : cases) {
            var ran = sideBySide((int) c[0], c[1], 100);
            for (int n = 60; n < 100; n++) {
                assertEquals(c[2], ran.get(n)[0], .01 * c[2], c[0] + " pumps, line " + c[1] + ", cycle " + n);
                assertEquals(1, ran.get(n)[1], c[0] + " pumps, line " + c[1] + ", cycle " + n + " reads not settled");
            }
        }
    }

    /**
     * The stated limit: four pumps that their line throttles to 2 of their 5 kg/s swing for ever, between .8 and 2.7 kg/s about the true flow. The valve
     * says so and goes on saying it, and none stands still for good.
     */
    @Test
    void fourPumpsOnAThrottledLineSayTheyAreNotSettled() {
        var ran = sideBySide(4, 2, 380);
        for (int from = 40; from < 340; from += 60) {
            var part = ran.subList(from, from + 60);
            var flows = part.stream().mapToDouble(x -> x[0]).summaryStatistics();
            assertTrue(flows.getMax() - flows.getMin() > .8, "cycles from " + from + " settled after all: " + flows);
            assertEquals(2.15, flows.getAverage(), .3, "cycles from " + from + ": " + flows);
            assertTrue(part.stream().allMatch(x -> x[1] == 0), "cycles from " + from + " read settled");
        }
    }

    /** The other stated limit: two gas volumes that would equalise at 1.5 bar within a cycle end up to 8 % off it, the lower one over the upper; no gas stays in the valve and none is lost. */
    @Test
    void twoGasVolumesEndNearOneAnother() {
        double[] volumes = {1, 10, 100};
        for (double volume : volumes) {
            double perKg = 89e3 / volume;
            var up = vessel(true, 2 * BAR, perKg, 5e5);
            var down = vessel(false, BAR, perKg, 5e5);
            var ran = run(up, down, BAR, 60, Map.of());
            String what = volume + " m3: " + up.volume / BAR + " and " + down.volume / BAR + " bar, left " + ran.getLast().account + " kg";
            assertTrue(up.volume >= 1.38 * BAR && up.volume <= 1.5 * BAR && down.volume >= 1.5 * BAR && down.volume <= 1.62 * BAR, what);
            assertEquals(0, ran.getLast().account, .01 * 3 * BAR / perKg, what);
            assertEquals(3 * BAR, up.volume + down.volume + perKg * ran.getLast().account, 1, what);
        }
    }

    /** A make-up valve of 0.7 kg/s from 160 bar fills 10 m³ of hydrogen from 1 bar, 17 bar a cycle: the vessel takes what comes, little stands in the valve, and it comes to its source's pressure and no further. Shown a tenth over its pressure at most, it once took 2 % of it. */
    @Test
    void aVesselFillsAtTheFlowThatIsHeld() {
        double perKg = 1.23e5;
        var vessel = vessel(false, BAR, perKg, 1e6);
        var ran = run(set(.7, 160 * BAR), vessel, BAR, 20, Map.of());
        for (int n = 3; n < 9; n++) {
            String what = "cycle " + n + ": " + ran.get(n).taken + " in, " + ran.get(n).given + " out, " + ran.get(n).account + " kg";
            assertEquals(.7, ran.get(n).taken, 1e-6, what);
            assertTrue(ran.get(n).given > .5 && ran.get(n).account < 2.5 * .7 * CYCLE, what);
        }
        assertEquals(160 * BAR, vessel.volume, 3 * BAR, "it stands at what the source reaches");
        assertEquals(0, ran.getLast().taken, 0);
    }

    /**
     * Lean solvent from 57.6 bar to an absorber at 46.2: the empty line behind the valve ends at a flow valve of 2.6 kg/s and shows the 1.01 bar it was built with until something passes. The law once took that
     * for what stands there and offered 29.3 bar, half way, for good. The offer climbs to what the vessel needs, never over the source's pressure, and the flow is the valve's within eight cycles.
     */
    @Test
    void anEmptyLineBeforeAVesselUnderPressureIsNoLowPressure() {
        double source = 57.6 * BAR, set = 2.6;
        var empty = new Line(false, p -> Math.min(set, root((p - 46.2 * BAR) / (.05 * BAR)))) {
            boolean passed;
            @Override CheckLaw.Side run(double pressure, double most) {
                var side = super.run(pressure, most);
                passed |= side.mass() > 0;
                return passed ? side : new CheckLaw.Side(0, 0, pressure, 1.01 * BAR, Double.NaN);
            }
        };
        var ran = run(supply(source, .05 * BAR), empty, 1.01 * BAR, 60, Map.of());
        for (int n = 0; n < 60; n++) {
            assertTrue(ran.get(n).state.offer().givePressure() <= source * (1 + 1e-9), "cycle " + n + ": " + ran.get(n).state.offer());
            if (n >= 8) assertEquals(set, ran.get(n).given, .02 * set, "given in cycle " + n);
        }
        assertEquals(set, ran.getLast().taken, .01 * set, "taken at the end");
    }

    /** What the gas of a header does in a cycle: from {@code pressure}, fed at {@code shown} up to {@code most}, drawn on by voids of {@code wanted} up to {@code room}. Its pressure moves by {@code perKg}; the flows are those at the end. */
    private record Header(double pressure, double highest, double in, double[] out, double mass, double[] masses) {
        static Header run(double pressure, double perKg, double shown, double most, double[] wanted, double[] room) {
            int steps = 4000;
            double r = .01 * BAR, mass = 0, highest = pressure, in = 0, dt = CYCLE / steps;
            var out = new double[wanted.length];
            var masses = new double[wanted.length];
            for (int k = 0; k < steps; k++) {
                double gone = 0;
                for (int i = 0; i < out.length; i++) { out[i] = Math.min(room[i], root((pressure - wanted[i]) / r)); gone += out[i]; masses[i] += out[i] * dt; }
                // No more comes in a step than brings the header to what feeds it.
                in = Math.min(Math.min(most, root((shown - pressure) / r)), gone + Math.max(0, shown - pressure) / (perKg * dt));
                mass += in * dt;
                pressure += perKg * (in - gone) * dt;
                highest = Math.max(highest, pressure);
            }
            return new Header(pressure, highest, in, out, mass, masses);
        }
    }

    /**
     * An import of 21.5 bar whose pipe passes 8 kg/s at any lower pressure, a check valve, a dead-ended header of some 2 kg of hydrogen, and three make-up valves on it that draw .07, .3 and .67 kg/s for their
     * machines at 19 bar (U-800's header in the refinery's plot: its import once gave at 50 bar, for the law asked what pressure would press the 8 kg/s into the header and never whether the import had it). The
     * header never stands over the import, each machine gets its flow, and nothing is lost on the way.
     */
    @Test
    void aSourceBeforeADeadEndedHeaderNeverRaisesItOverItsOwnPressure() {
        double source = 21.5 * BAR, perKg = 10 * BAR, p = BAR;
        double[] draws = {.07, .3, .67}, stock = new double[3];
        var importing = new Line(true, x -> x < source ? 8 : 0);
        var machines = new Line[] {taken(draws[0], 19 * BAR, .05 * BAR), taken(draws[1], 19 * BAR, .05 * BAR), taken(draws[2], 19 * BAR, .05 * BAR)};
        var valve = CheckLaw.State.start(source, p, FIRST);
        var made = new CheckLaw.State[3];
        for (int i = 0; i < 3; i++) made[i] = CheckLaw.State.start(p, p, FIRST);
        double account = 0, brought = 0, drawn = 0, first = p, last = BAR;
        for (int n = 0; n < 200; n++) {
            var offer = valve.offer();
            // A shut line keeps the pressure of its last flow; one that passes stands at the valve's.
            double taken = importing.at(offer.voidPressure()) > 0 ? Math.min(8, offer.voidFlow()) : 0;
            last = taken > 0 ? taken < 8 ? source : offer.voidPressure() : offer.voidFlow() > 0 ? source : last;
            var above = new CheckLaw.Side(taken * CYCLE, taken, taken > 0 ? last : offer.voidPressure(), last, !(taken > 0) ? Double.NaN : taken < 8 ? 0 : Double.POSITIVE_INFINITY);
            double most = Math.min(offer.giveFlow(), account / CYCLE * (1 - 1e-6));
            double[] wanted = new double[3], room = new double[3];
            for (int i = 0; i < 3; i++) { wanted[i] = made[i].offer().voidPressure(); room[i] = made[i].offer().voidFlow(); }
            var ran = Header.run(p, perKg, offer.givePressure(), most, wanted, room);
            assertTrue(ran.highest <= source * (1 + 1e-9), "cycle " + n + ": the header at " + ran.highest / BAR + " bar");
            boolean told = ran.in >= most * (1 - 1e-9);
            double less = Math.max(1e-3 * ran.in, 1e-6);
            double slope = ran.in > 1e-9 ? told ? Math.abs(Header.run(p, perKg, offer.givePressure(), ran.in - less, wanted, room).pressure - ran.pressure) / less : 2 * .01 * BAR * ran.in : Double.NaN;
            var below = new CheckLaw.Side(ran.mass, ran.in, told && ran.in > 1e-9 ? ran.pressure + .01 * BAR * ran.in * ran.in : offer.givePressure(), ran.pressure, slope);
            account += above.mass() - below.mass();
            brought += above.mass();
            for (int i = 0; i < 3; i++) {
                double q = ran.out[i];
                boolean held = q >= room[i] * (1 - 1e-9);
                var up = new CheckLaw.Side(ran.masses[i], q, held && q > 1e-9 ? ran.pressure - .01 * BAR * q * q : wanted[i], ran.pressure, q > 1e-9 ? 2 * .01 * BAR * q : Double.NaN);
                var down = machines[i].run(made[i].offer().givePressure(), Math.min(made[i].offer().giveFlow(), stock[i] / CYCLE * (1 - 1e-6)));
                assertTrue(made[i].offer().givePressure() <= source * 1.0001, "cycle " + n + ": a make-up valve gives at " + made[i].offer().givePressure() / BAR + " bar");
                stock[i] += up.mass() - down.mass();
                drawn += down.mass();
                made[i] = CheckLaw.cycle(made[i], CYCLE, stock[i], up, down, FIRST);
                if (n >= 60) assertEquals(draws[i], down.mass() / CYCLE, .03 * draws[i], "cycle " + n + ", machine " + i);
            }
            valve = CheckLaw.cycle(valve, CYCLE, account, above, below, FIRST);
            p = ran.pressure;
            assertEquals(brought, drawn + account + java.util.Arrays.stream(stock).sum() + (p - first) / perKg, 1e-6 * Math.max(1, brought), "cycle " + n + ": what came is what went and what stands");
        }
    }

    /**
     * 50 bar before the valve and 5 behind it, a machine that draws .67 kg/s: while the source was gone the valve ran empty and the machine's line stood, for want of gas and not by itself. With the source back it
     * draws again. The law once took the line that got nothing for one that takes nothing, shut its void on it by halves, and the make-up valves of two units passed nothing for good.
     */
    @Test
    void anEmptyValvePassesAgainWhenItsSourceIsBack() {
        var source = supply(50 * BAR, .01 * BAR);
        var ran = run(source, taken(.67, 5 * BAR, .05 * BAR), 5 * BAR, 100, Map.of(20, supply(BAR, .01 * BAR), 60, source));
        for (int n = 30; n < 60; n++) assertEquals(0, ran.get(n).given, 1e-6, "given in cycle " + n);
        assertEquals(0, ran.get(59).account, 1e-6, "left in the valve");
        for (int n = 66; n < 100; n++) assertEquals(.67, ran.get(n).given, .02, "given in cycle " + n);
        assertEquals(.67, ran.getLast().taken, 1e-3, "taken at the end");
    }

    /**
     * The hydrogen line of a hydrocracker whose machine stood (the refinery test world, 2026-12-30): its header passed 3.8 kg/s near the greatest speed, a held flow, and the line behind the valve took 1e-6 kg/s at
     * 12.5 bar on a slope of 2.9e9 Pa s/kg. The law asked the header for 120,000 bar, a pressure no state is formed at. It asks for no more than four times what either line has shown and a tenth over it; the header,
     * which stands at 15.8 bar, passes nothing there, and is not asked again for what it cannot reach.
     */
    @Test
    void aTrickleAsksForNoPressureFarFromWhatTheLinesHaveShown() {
        double held = 3.824391458881341, stands = 1577865.2239773162, behind = 1252890.7013;
        var offer = new CheckLaw.Offer(1275231.8888322525, 5.37, stands, 5.384072474930497);
        var state = new CheckLaw.State(true, Double.POSITIVE_INFINITY, Double.NaN, held, 0, stands, held, stands, stands, offer, CheckLaw.Swings.NONE);
        var trickle = new CheckLaw.Side(1e-5, 1.1281714398142398e-6, behind, behind, 2.8537577051692495e9);
        double account = 239.5;
        state = CheckLaw.cycle(state, CYCLE, account, new CheckLaw.Side(held * CYCLE, held, 1275231.8888322525, stands, 2.7460446625160088e10), trickle, FIRST);
        assertTrue(state.offer().voidPressure() > stands, "over what the header stands at, so it tells: " + state.offer().voidPressure());
        for (int n = 0; n < 20; n++) {
            assertTrue(state.offer().stands() && state.offer().voidPressure() <= 1.1 * CheckLaw.GROWTH * stands * (1 + 1e-9), "cycle " + n + ": the header is asked for " + state.offer().voidPressure() + " Pa");
            assertTrue(state.offer().givePressure() <= stands * (1 + 1e-9), "cycle " + n + ": given at " + state.offer().givePressure() + " Pa");
            // The header against a pressure over its own passes nothing, and shows what it stands at.
            state = CheckLaw.cycle(state, CYCLE, account, new CheckLaw.Side(0, 0, state.offer().voidPressure(), stands, Double.NaN), trickle, FIRST);
        }
    }

    /** A slope the solve could not give leaves the law on what it knew: a settled line stays where it is. */
    @Test
    void aMissingSlopeKeepsTheLastLaw() {
        var ran = run(supply(12 * BAR, .025 * BAR), sink(2 * BAR, .2 * BAR), 2 * BAR, 30, Map.of());
        var rest = ran.getLast();
        double q = 20 / 3.0, p = 2 * BAR + .2 * BAR * q * q;
        var up = new CheckLaw.Side(q * CYCLE, q, p, 12 * BAR, Double.NaN);
        var down = new CheckLaw.Side(q * CYCLE, q, p, 2 * BAR, Double.NaN);
        var next = CheckLaw.cycle(rest.state, CYCLE, rest.account, up, down, FIRST);
        assertEquals(q, next.flow(), 1e-3 * q);
        assertEquals(rest.state.offer().givePressure(), next.offer().givePressure(), 1e-3 * p);
    }

    @Test
    void whatNoSolveCanGiveIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new CheckLaw.Side(1, 1, Double.NaN, 1e5, 1));
        assertThrows(IllegalArgumentException.class, () -> new CheckLaw.Side(-1, 1, 1e5, 1e5, 1));
        var side = new CheckLaw.Side(0, 0, 1e5, 1e5, Double.NaN);
        assertThrows(IllegalArgumentException.class, () -> CheckLaw.cycle(CheckLaw.State.start(1e5, 1e5, FIRST), 0, 0, side, side, FIRST));
        assertThrows(IllegalArgumentException.class, () -> CheckLaw.cycle(CheckLaw.State.start(1e5, 1e5, FIRST), CYCLE, -1, side, side, FIRST));
    }
}
