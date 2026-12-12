package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.catalyst.Wear;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The life of a bed at a setup as it stands (K3.12): over a span, step by step, the bed solve on the slices' states, the deposit
 * each slice's pass lays ({@link Wear#lay}: the metals and the coke toward its level), and a row at each mark. The solve is a
 * function ({@link Solve}): the shop's Test page and the designer's Catalyst life page give it {@link BedSolve} on the engine's
 * thermo; the tests give it the law check's plug. It solves for nothing: no temperature, flow or size is searched. Pure; on the
 * simulator's thread or a worker, never on the tick.
 *
 * <p>The slices are the bed's from top to bottom, zone after zone ({@code zoneSlices} of each), each with its zone's pellet. A
 * row reads the states the step met, before that step's deposit: the process hours, the solve's readings, the mean share of the
 * sites working, the metals and coke taken up, the top slice's mouth pore, and by zone the mean sites working and whether the
 * zone is spent (no open pore volume in any of its slices).
 */
public final class BedLife {
    private BedLife() {
    }

    /**
     * What the solve read on a step: the sulfur, nitrogen, metals, nickel, vanadium and asphaltenes removed (shares of the feed's;
     * NaN where the solve did not read it, a mark-only reading on a step between marks) and the pressure drop (Pa).
     */
    public record Readings(double sulfur, double nitrogen, double metals, double nickel, double vanadium, double asphaltenes, double pressureDrop) {
    }

    /**
     * A step's solve: each slice's pass and the conditions it met (top to bottom, one per slice), the metal classes the passes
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

    /** The bed solve at {@code hours} of process on the slices in {@code states}; {@code mark}: whether the step is a mark's. */
    @FunctionalInterface
    public interface Solve {
        Solved at(double hours, List<CatalystState> states, boolean mark);
    }

    /**
     * A mark's row: the process hours; the readings; the mean share of the sites working over the bed; the metals taken up, mean
     * and top slice (kg per kg of catalyst); the mean coke (kg/kg); the top slice's mouth pore (m); by zone, the mean share of
     * the sites working and whether the zone is spent.
     */
    public record Row(double hours, Readings readings, double meanSiteActivity, double metalAverage, double metalTop, double cokeAverage,
                      double mouthPoreTop, double[] zoneActivity, boolean[] zoneSpent) {
    }

    /** A life: its rows, and the slices' states after the span. */
    public record Life(List<Row> rows, List<CatalystState> states) {
    }

    /**
     * The life from {@code start} (one state per slice, top to bottom; {@code pellets} the slices' pellets, {@code zoneSlices}
     * the slices of each zone in order) over {@code hours} in steps of {@code stepHours}: a step at 0 and at each step after it
     * up to {@code hours}, a row at the first step at or after each of {@code marks} (hours, rising).
     */
    public static Life run(List<Pellet> pellets, int[] zoneSlices, List<CatalystState> start, Solve solve, double hours, double stepHours, double[] marks) {
        int n = start.size();
        if (pellets.size() != n) throw new IllegalArgumentException("one pellet per slice, got " + pellets.size() + " for " + n);
        int counted = 0;
        for (int z : zoneSlices) counted += z;
        if (counted != n) throw new IllegalArgumentException("the zones' slices sum to " + counted + ", the bed has " + n);
        if (!(stepHours > 0)) throw new IllegalArgumentException("step hours above 0, got " + stepHours);
        var states = new ArrayList<>(start);
        var rows = new ArrayList<Row>();
        int next = 0;
        for (double t = 0; t <= hours + 1e-9; t += stepHours) {
            boolean mark = next < marks.length && t >= marks[next] - 1e-9;
            var solved = solve.at(t, List.copyOf(states), mark);
            if (solved.passes().size() != n) throw new IllegalStateException("the solve passed " + solved.passes().size() + " slices of " + n);
            if (mark) {
                rows.add(row(t, solved, states, pellets, zoneSlices));
                while (next < marks.length && t >= marks[next] - 1e-9) next++;
            }
            for (int s = 0; s < n; s++)
                states.set(s, Wear.lay(pellets.get(s), states.get(s), solved.classes(), solved.passes().get(s), solved.conditions().get(s)));
        }
        return new Life(rows, List.copyOf(states));
    }

    private static Row row(double t, Solved solved, List<CatalystState> states, List<Pellet> pellets, int[] zoneSlices) {
        int n = states.size();
        double sites = 0, metal = 0, coke = 0;
        for (int s = 0; s < n; s++) {
            sites += solved.passes().get(s).activity().sites();
            metal += states.get(s).metal();
            coke += states.get(s).coke();
        }
        double[] zoneActivity = new double[zoneSlices.length];
        boolean[] zoneSpent = new boolean[zoneSlices.length];
        int s = 0;
        for (int z = 0; z < zoneSlices.length; z++) {
            double a = 0;
            boolean spent = zoneSlices[z] > 0;
            for (int k = 0; k < zoneSlices[z]; k++, s++) {
                a += solved.passes().get(s).activity().sites();
                if (Wear.open(pellets.get(s), states.get(s)) > 0) spent = false;
            }
            zoneActivity[z] = zoneSlices[z] > 0 ? a / zoneSlices[z] : 0;
            zoneSpent[z] = spent;
        }
        return new Row(t, solved.readings(), sites / n, metal / n, states.get(0).metal(), coke / n, solved.passes().get(0).activity().mouthPore(), zoneActivity, zoneSpent);
    }
}
