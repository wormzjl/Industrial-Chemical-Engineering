package com.wormzjl.icheme.science.math;

import java.util.function.Predicate;

/**
 * The one stiff integrator (CK-1 of the combustion module, brief section 3; moved here and public for the cracking plug, T3 of
 * batch 2026-11-16-solute-reaction-system): backward Euler with step doubling and
 * Richardson extrapolation, each implicit step solved by Newton with a forward-difference Jacobian, or with the field's own
 * slopes for a {@link Sloped} field (the cracking plug's: a difference step far larger than a trace amount gives a wrong
 * slope, batch 2026-11-23-cracking-still-pipe). A numerical guard is a rejected step: an implicit solve is a solution only
 * when it converged and its last round held no amount at 0.
 */
public final class StiffMarch {
    private StiffMarch() {
    }

    /** {@code dy/dx = f(y)}: writes {@code f(y)} into {@code out}. */
    public interface Field {
        void apply(double[] y, double[] out);
    }

    /**
     * A field that gives its own slopes: every entry {@code jacobian[i * m + k] = d f_i / d y_k} at {@code y}, {@code f} the
     * field at {@code y} (already evaluated). Its implicit steps take these in place of forward differences.
     */
    public interface Sloped extends Field {
        void slopes(double[] y, double[] f, double[] jacobian);
    }

    /**
     * A march's end: the state, the steps rejected and the steps forced (taken at the smallest size without a solution),
     * whether {@code stop} accepted the state, whether the march is complete (it reached {@code x1} or {@code stop} accepted
     * the state; not when the step budget ended it or a forced step had no usable state) and the steps tried.
     */
    public record Outcome(double[] y, int rejected, int forced, boolean stopped, boolean complete, int steps) {
    }

    /** Newton's rounds of an implicit step and their tolerance (of {@code scale}). */
    public static final int ROUNDS = 12;
    static final double NEWTON_TOLERANCE = 1e-12;
    /** The forward difference's step: {@code max(DIFFERENCE × scale, RELATIVE_DIFFERENCE × |z_k|)}. */
    static final double DIFFERENCE = 1e-11, RELATIVE_DIFFERENCE = 1e-6;
    /** A round holds when it would take an amount below {@code -HELD × scale}. */
    static final double HELD = 1e-14;
    /** The smallest step, of {@code x1}: below it a step is taken as it is and counted as forced. */
    static final double SMALLEST = 1e-12;
    /** The budget of steps tried (accepted, forced and rejected together): when it is used up the march returns what it has. */
    public static final int STEPS = 20_000;

    /** Newton on {@code g(z) = 0} from {@code z0}: its last state, and whether it is a solution. */
    record Solved(double[] z, boolean ok) {
    }

    /** A Newton round's Jacobian at {@code z} into {@code jacobian} (row major), {@code gz} the residual at {@code z} (already evaluated). */
    interface Jacobian {
        void at(double[] z, double[] gz, double[] jacobian);
    }

    /** Newton on {@code g(z) = 0} with the Jacobian {@code slopes}: the pivoted solve, the hold at 0 and the tolerance. */
    static Solved newton(Field g, Jacobian slopes, double[] z0, double scale, int rounds, double tolerance) {
        int m = z0.length; double[] z = z0.clone(), gz = new double[m], jacobian = new double[m * m], dz = new double[m];
        for (int round = 0; round < rounds; round++) {
            g.apply(z, gz);
            slopes.at(z, gz, jacobian);
            System.arraycopy(gz, 0, dz, 0, m);
            if (!SmallDenseSolve.solvePivoted(jacobian, dz, m)) return new Solved(z, false);
            boolean held = false; double largest = 0;
            for (int i = 0; i < m; i++) {
                double v = z[i] - dz[i];
                if (v < 0) { if (v < -HELD * scale) held = true; v = 0; }
                largest = Math.max(largest, Math.abs(v - z[i])); z[i] = v;
            }
            if (!Double.isFinite(largest)) return new Solved(z, false);
            if (largest < tolerance * scale) return new Solved(z, !held);
        }
        return new Solved(z, false);
    }

    /** The forward difference's step at {@code z}. */
    private static double difference(double z, double scale) {
        return Math.max(DIFFERENCE * scale, Math.abs(z) * RELATIVE_DIFFERENCE);
    }

    /**
     * The field at an accepted state and beside it, one entry moved at a time: what the first Newton round of every implicit solve from
     * that state reads, whatever its step. The full step, its first half and each try after a rejection share it.
     */
    private static final class Start {
        private double[] field;
        private double[][] beside;

        double[] field(Field f, double[] y) {
            if (field == null) f.apply(y, field = new double[y.length]);
            return field;
        }

        /** The field at {@code y} with entry {@code k} at {@code value}, always the same for one {@code k}. */
        double[] beside(Field f, double[] y, int k, double value) {
            if (beside == null) beside = new double[y.length][];
            if (beside[k] == null) {
                double[] moved = y.clone();
                moved[k] = value;
                f.apply(moved, beside[k] = new double[y.length]);
            }
            return beside[k];
        }
    }

    /**
     * One backward Euler step of {@code h} from {@code y}: Newton on {@code z - y - h f(z)}. For a {@link Sloped} field its
     * Jacobian is {@code I - h J_f(z)}, {@code J_f} the field's slopes at the round's {@code z} with the {@code f(z)} the round
     * just evaluated; for any other field, forward differences.
     */
    private static Solved euler(Field f, double[] y, double h, double scale, Start start) {
        int m = y.length;
        double[] fz = new double[m];
        if (!(f instanceof Sloped sloped)) {
            double[] zk = new double[m];
            boolean[] first = {true};
            return newton((z, out) -> {
                double[] at = fz;
                if (first[0]) at = start.field(f, y);
                else f.apply(z, fz);
                for (int i = 0; i < m; i++) out[i] = z[i] - y[i] - h * at[i];
            }, (z, gz, jacobian) -> {
                for (int k = 0; k < m; k++) {
                    double e = difference(z[k], scale), at = z[k] + e;
                    double[] fk = fz;
                    if (first[0]) fk = start.beside(f, y, k, at);
                    else {
                        System.arraycopy(z, 0, zk, 0, m); zk[k] = at;
                        f.apply(zk, fz);
                    }
                    for (int i = 0; i < m; i++) jacobian[i * m + k] = ((i == k ? at : z[i]) - y[i] - h * fk[i] - gz[i]) / e;
                }
                first[0] = false;
            }, y, scale, ROUNDS, NEWTON_TOLERANCE);
        }
        Field g = (z, out) -> {
            f.apply(z, fz);
            for (int i = 0; i < z.length; i++) out[i] = z[i] - y[i] - h * fz[i];
        };
        return newton(g, (z, gz, jacobian) -> {
            sloped.slopes(z, fz, jacobian);
            for (int i = 0; i < m; i++) for (int k = 0; k < m; k++) jacobian[i * m + k] = (i == k ? 1 : 0) - h * jacobian[i * m + k];
        }, y, scale, ROUNDS, NEWTON_TOLERANCE);
    }

    /**
     * The march of {@code dy/dx = f(y)} from {@code y0} over {@code [0, x1]}, the error of each step (its full step against
     * its two halves) at most {@code tolerance × scale} in every entry; {@code stop}, when not null, ends it after the first
     * accepted step whose state it accepts. It ends within {@link #STEPS} steps tried; a forced step whose state is not
     * finite and at or above 0 ends it at once, with the state before that step.
     */
    public static Outcome march(Field f, double[] y0, double x1, double tolerance, double scale, Predicate<double[]> stop) {
        return march(f, y0, x1, tolerance, scale, stop, null);
    }

    /** What a march has accepted: its position {@code x} and state {@code y} after each accepted step (read only; not kept). */
    @FunctionalInterface
    public interface Observer {
        void accepted(double x, double[] y);
    }

    /** {@link #march(Field, double[], double, double, double, Predicate)} with {@code observer}, when not null, told each accepted step before {@code stop} reads it. */
    public static Outcome march(Field f, double[] y0, double x1, double tolerance, double scale, Predicate<double[]> stop, Observer observer) {
        int m = y0.length; double[] y = y0.clone(); double x = 0, h = x1 / 16; int rejected = 0, forced = 0, steps = 0; var start = new Start();
        while (x < x1 - 1e-15) {
            if (steps == STEPS) return new Outcome(y, rejected, forced, false, false, steps);
            steps++;
            h = Math.min(h, x1 - x);
            var full = euler(f, y, h, scale, start); var half = euler(f, y, h / 2, scale, start); var halves = euler(f, half.z(), h / 2, scale, new Start());
            double error = 0;
            for (int i = 0; i < m; i++) error = Math.max(error, Math.abs(full.z()[i] - halves.z()[i]) / (scale * tolerance));
            boolean good = full.ok() && half.ok() && halves.ok() && Double.isFinite(error), last = h < SMALLEST * x1;
            if (good && error <= 1 || last) {
                if (!good) {
                    for (double v : halves.z()) if (!(v >= 0 && v < Double.POSITIVE_INFINITY)) return new Outcome(y, rejected, forced, false, false, steps);
                    forced++;
                }
                x += h;
                double[] rich = new double[m]; boolean positive = true;
                for (int i = 0; i < m; i++) { rich[i] = 2 * halves.z()[i] - full.z()[i]; positive &= rich[i] >= 0; }
                y = good && positive ? rich : halves.z(); start = new Start();
                if (observer != null) observer.accepted(x, y);
                if (stop != null && stop.test(y)) return new Outcome(y, rejected, forced, true, true, steps);
                // After a forced step the march tries to grow again.
                h *= good ? Math.min(4, Math.max(.3, .9 / Math.sqrt(error + 1e-12))) : 4;
            } else {
                rejected++;
                h *= good ? Math.max(.2, .9 / Math.sqrt(error)) : .25;
            }
        }
        return new Outcome(y, rejected, forced, false, true, steps);
    }
}
