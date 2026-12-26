package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.catalyst.Wear;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The life of a bed at a setup as it stands: over a span, step by step, the bed solve on the zones' states, the deposit
 * each zone's pass lays ({@link Wear#lay}: the metals and the coke toward its level), and a row at each mark. A zone's catalyst
 * is one bulk with one state. The solve is a function ({@link Solve}): the shop's Test page and the
 * designer's Catalyst life page give it {@link BedSolve} on the engine's thermo; the tests give it the law check's plug. It
 * solves for nothing: no temperature, flow or size is searched. Pure; on the simulator's thread or a worker, never on the tick.
 *
 * <p>The states are the zones holding catalyst, top to bottom, each with its pellet. A row reads the states the step met,
 * before that step's deposit: the process hours, the solve's readings, the mean share of the sites working over the zones, the
 * metals and coke taken up, the top zone's mouth pore, and by zone the sites working and whether the zone is plugged
 * ({@code Regeneration#plugged}: by metals, which a burn does not open, or by coke, which it does).
 */
public final class BedLife {
    private BedLife() {
    }

    /** The span and the step of a life the shop's test and the simulator's reactor page work out, h: one bed solve a step. */
    public static final double SPAN_HOURS = 20_000, STEP_HOURS = 500;

    /**
     * What the solve read on a step: the sulfur, nitrogen, metals, nickel, vanadium and asphaltenes removed (shares of the feed's;
     * NaN where the solve did not read it, a mark-only reading on a step between marks) and the pressure drop (Pa).
     */
    public record Readings(double sulfur, double nitrogen, double metals, double nickel, double vanadium, double asphaltenes, double pressureDrop) {
    }

    /**
     * A step's solve: each zone's pass and the conditions it met (top to bottom, one per zone holding catalyst), the metal classes the passes
     * are by, and the readings.
     */
    public record Solved(List<Wear.Pass> passes, List<Wear.Conditions> conditions, List<Wear.MetalClass> classes, Readings readings) {
        public Solved {
            passes = List.copyOf(passes);
            conditions = List.copyOf(conditions);
            classes = List.copyOf(classes);
            Objects.requireNonNull(readings);
            if (passes.size() != conditions.size()) throw new IllegalArgumentException("one condition per pass, got " + conditions.size() + " for " + passes.size());
        }
    }

    /** The bed solve at {@code hours} of process on the zones' {@code states}; {@code mark}: whether the step is a mark's. */
    @FunctionalInterface
    public interface Solve {
        Solved at(double hours, List<CatalystState> states, boolean mark);
    }

    /**
     * A mark's row: the process hours; the readings; the mean share of the sites working over the zones; the metals taken up,
     * mean and the top zone's (kg per kg of catalyst); the mean coke (kg/kg); the top zone's mouth pore (m); by zone, the share
     * of the sites working and whether the zone is plugged.
     */
    public record Row(double hours, Readings readings, double meanSiteActivity, double metalAverage, double metalTopZone, double cokeAverage,
                      double mouthPoreTopZone, double[] zoneActivity, boolean[] zoneSpent) {
    }

    /** A life: its rows, and the zones' states after the span. */
    public record Life(List<Row> rows, List<CatalystState> states) {
    }

    /**
     * The life from {@code start} (one state per zone holding catalyst, top to bottom; {@code pellets} their pellets) over
     * {@code hours} in steps of {@code stepHours}: a step at 0 and at each step after it up to {@code hours}, a row at the first
     * step at or after each of {@code marks} (hours, rising). A row's zone is spent where it is plugged to free metal carriers
     * of {@code freeCarrier} metres ({@link com.wormzjl.icheme.science.catalyst.Regeneration#plugged}, {@code Regeneration.freeCarrier}
     * of the solve's records; 0: no mouth plugs by its metals, only a pellet with no pore volume open).
     */
    public static Life run(List<Pellet> pellets, List<CatalystState> start, Solve solve, double hours, double stepHours, double[] marks, double freeCarrier) {
        int n = start.size();
        if (pellets.size() != n) throw new IllegalArgumentException("one pellet per zone, got " + pellets.size() + " for " + n);
        if (!(stepHours > 0)) throw new IllegalArgumentException("step hours above 0, got " + stepHours);
        var states = new ArrayList<>(start);
        var rows = new ArrayList<Row>();
        int next = 0;
        for (double t = 0; t <= hours + 1e-9; t += stepHours) {
            boolean mark = next < marks.length && t >= marks[next] - 1e-9;
            var solved = solve.at(t, List.copyOf(states), mark);
            if (solved.passes().size() != n) throw new IllegalStateException("the solve passed " + solved.passes().size() + " zones of " + n);
            if (mark) {
                rows.add(row(t, solved, states, pellets, freeCarrier));
                while (next < marks.length && t >= marks[next] - 1e-9) next++;
            }
            for (int z = 0; z < n; z++)
                states.set(z, Wear.lay(pellets.get(z), states.get(z), solved.classes(), solved.passes().get(z), solved.conditions().get(z)));
        }
        return new Life(rows, List.copyOf(states));
    }

    /** The shortest step an aged bed is worn in, h: the coke's fast rise takes the first 200 h or so ({@code CokeLaw.SLOW_HOURS} 60 h). */
    public static final double AGE_STEP_HOURS = 100;

    /** The bed solve on the zones' {@code states} for a step of {@code span} hours. */
    @FunctionalInterface
    public interface Step {
        Solved over(double span, List<CatalystState> states);
    }

    /**
     * The zones' states after {@code hours} from {@code start}, each step half the age it starts at, never under {@link #AGE_STEP_HOURS}:
     * a bed wears fast when it is fresh and slowly after. A year takes 12 solves. Against steps of 100 h the sites stand within 0.01
     * and the sulfur left within 5 % of itself (a gas oil's beds after 8,760 h, a residue's after 1,000 and 4,000 h).
     */
    public static List<CatalystState> aged(List<Pellet> pellets, List<CatalystState> start, double hours, Step solve) {
        if (pellets.size() != start.size()) throw new IllegalArgumentException("one pellet per zone, got " + pellets.size() + " for " + start.size());
        var states = new ArrayList<>(start);
        for (double t = 0, span; t < hours; t += span) {
            span = Math.max(AGE_STEP_HOURS, t / 2);
            // a last step of under a fifth of one joins the step before it
            if (t + 1.2 * span > hours) span = hours - t;
            var solved = solve.over(span, List.copyOf(states));
            for (int z = 0; z < states.size(); z++)
                states.set(z, Wear.lay(pellets.get(z), states.get(z), solved.classes(), solved.passes().get(z), solved.conditions().get(z)));
        }
        return List.copyOf(states);
    }

    private static Row row(double t, Solved solved, List<CatalystState> states, List<Pellet> pellets, double freeCarrier) {
        int n = states.size();
        double sites = 0, metal = 0, coke = 0;
        double[] zoneActivity = new double[n];
        boolean[] zoneSpent = new boolean[n];
        for (int z = 0; z < n; z++) {
            zoneActivity[z] = solved.passes().get(z).activity().sites();
            zoneSpent[z] = com.wormzjl.icheme.science.catalyst.Regeneration.plugged(pellets.get(z), states.get(z), freeCarrier);
            sites += zoneActivity[z];
            metal += states.get(z).metal();
            coke += states.get(z).coke();
        }
        return new Row(t, solved.readings(), sites / n, metal / n, states.get(0).metal(), coke / n, solved.passes().get(0).activity().mouthPore(), zoneActivity, zoneSpent);
    }
}
