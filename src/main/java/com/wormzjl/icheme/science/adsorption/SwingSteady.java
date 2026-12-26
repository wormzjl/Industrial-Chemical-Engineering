package com.wormzjl.icheme.science.adsorption;

import com.wormzjl.icheme.science.adsorption.SwingCycle.Feed;
import com.wormzjl.icheme.science.adsorption.SwingCycle.Result;

import static com.wormzjl.icheme.science.adsorption.SwingBed.sum;

/**
 * The steady cycle of a bed (the law check's {@code steady}): cycles from the state the bed is in until the cycle repeats.
 *
 * <p>It repeats when, against the cycle before or the one before that (some sets settle on two cycles that alternate), the
 * product, the tail and the bed's temperature profile are the same, and the mean of the last two cycles leaves nothing in the
 * bed. That mean is the result.
 *
 * <p>A small bed drifts in temperature over hundreds of cycles, because its solid holds far more heat than a cycle's gas
 * carries. Where the drift shrinks by a steady ratio, the bed jumps along it to where the ratio says it ends.
 */
public final class SwingSteady {
    /** The product and the tail repeat, and a cycle's balance closes, within this share of the feed. */
    static final double CLOSE = 1e-5;
    /** The temperature profile repeats within this, K (root mean square over the cells). */
    static final double KELVIN = 2e-4;
    /** The cycles over which a drift is measured. */
    static final int BLOCK = 10;
    /** The most a jump goes: this many times the last block's drift. */
    static final double FARTHEST = 40;
    /** The most cycles. */
    static final int MOST = 1500;

    private SwingSteady() {
    }

    /** The steady cycle's result, the cycles run and the jumps among them; {@code settled} is false when it did not repeat in {@link #MOST} cycles: then the result is the last cycle's. */
    public record Outcome(Result result, int cycles, int jumps, boolean settled) {
    }

    /** Runs a new bed to its steady cycle and leaves it there. */
    public static Outcome solve(SwingCycle cycle, SwingBed bed, SwingSettings set, Feed feed) {
        return solve(cycle, bed, set, feed, null, () -> {
        });
    }

    /**
     * Runs the bed to its steady cycle and leaves it there. {@code eq} holds the equalizations' end pressures that go with the
     * state the bed is in ({@link Result#eq} of its last cycle), null where there are none. {@code checkpoint} runs before
     * every cycle and may throw to stop the solve.
     */
    public static Outcome solve(SwingCycle cycle, SwingBed bed, SwingSettings set, Feed feed, double[] eq, Runnable checkpoint) {
        int cells = bed.cells;
        // the profile one and two blocks ago with the loading of the last block's end, and after each of the last two cycles
        double[] t0 = new double[cells], t1 = new double[cells], q1 = new double[bed.q.length], lastT = new double[cells], beforeT = new double[cells];
        Result last = null, before = null;
        int jumps = 0, blocks = 0;
        for (int k = 1; k <= MOST; k++) {
            checkpoint.run();
            Result r = cycle.run(bed, set, feed, eq);
            eq = r.eq();
            if (before != null && k > 3 && (repeats(r, last, bed, lastT) || repeats(r, before, bed, beforeT)) && closes(r, last)) return new Outcome(mean(r, last), k, jumps, true);
            copy(lastT, beforeT);
            copy(bed.kelvin, lastT);
            before = last;
            last = r;
            if (k % BLOCK != 0) continue;
            blocks++;
            if (blocks >= 3) {
                double factor = jump(bed.kelvin, t0, t1);
                if (factor > 0) {
                    move(bed, t1, q1, factor);
                    jumps++;
                    blocks = 0;
                    copy(bed.kelvin, lastT);
                    copy(bed.kelvin, beforeT);
                    before = null;
                    continue;
                }
            }
            copy(t1, t0);
            copy(bed.kelvin, t1);
            copy(bed.q, q1);
        }
        return new Outcome(last, MOST, jumps, false);
    }

    private static void copy(double[] from, double[] to) {
        System.arraycopy(from, 0, to, 0, to.length);
    }

    /** All feed of a cycle, mol/s, to measure a flow by. */
    private static double fed(Result r) {
        double f = sum(r.fed());
        return f != 0 ? f : 1;
    }

    /** True where a cycle's flows and the bed's temperatures are those of an earlier cycle. */
    private static boolean repeats(Result r, Result earlier, SwingBed bed, double[] earlierKelvin) {
        double f = fed(r), apart = 0, x = 0;
        for (int i = 0; i < bed.compounds; i++) {
            apart = Math.max(Math.max(apart, Math.abs(r.product()[i] - earlier.product()[i]) / f), Math.abs(r.tail()[i] - earlier.tail()[i]) / f);
        }
        for (int j = 0; j < bed.cells; j++) x += (bed.kelvin[j] - earlierKelvin[j]) * (bed.kelvin[j] - earlierKelvin[j]);
        return apart < CLOSE && Math.sqrt(x / bed.cells) < KELVIN;
    }

    /** True where the mean of two cycles leaves nothing of any compound in the bed. */
    private static boolean closes(Result r, Result last) {
        double f = fed(r), left = 0;
        for (int i = 0; i < r.fed().length; i++) {
            left = Math.max(left, Math.abs(.5 * (r.fed()[i] + last.fed()[i]) - .5 * (r.product()[i] + last.product()[i]) - .5 * (r.tail()[i] + last.tail()[i])) / f);
        }
        return left < CLOSE;
    }

    /**
     * How far the temperature profile still drifts, in moves of its last block, where its last two moves point the same way
     * and shrink by a steady ratio (a geometric series); 0 where they do not. {@code t0} and {@code t1} are the profiles two
     * blocks and one block ago.
     */
    private static double jump(double[] t, double[] t0, double[] t1) {
        double n0 = 0, n1 = 0, dot = 0;
        for (int j = 0; j < t.length; j++) {
            double a = t1[j] - t0[j], b = t[j] - t1[j];
            n0 += a * a;
            n1 += b * b;
            dot += a * b;
        }
        double ratio = dot / n0, cos = dot / Math.sqrt(n0 * n1);
        return cos > .9 && ratio > .5 && ratio < 1 ? Math.min(ratio / (1 - ratio), FARTHEST) : 0;
    }

    /** Moves the bed's temperatures and loadings {@code factor} times their last block's drift; the gas keeps its pressure and shares. */
    private static void move(SwingBed bed, double[] t1, double[] q1, double factor) {
        for (int j = 0; j < bed.cells; j++) {
            double t = bed.kelvin[j], to = t + factor * (t - t1[j]), scale = t / to;
            for (int x = j * bed.compounds; x < (j + 1) * bed.compounds; x++) {
                bed.q[x] = Math.max(0, bed.q[x] + factor * (bed.q[x] - q1[x]));
                bed.g[x] *= scale;
            }
            bed.kelvin[j] = to;
        }
    }

    private static double mean(double a, double b) {
        return .5 * (a + b);
    }

    private static double[] mean(double[] a, double[] b) {
        double[] out = new double[a.length];
        for (int i = 0; i < out.length; i++) out[i] = mean(a[i], b[i]);
        return out;
    }

    private static Result mean(Result a, Result b) {
        return new Result(mean(a.cycleSeconds(), b.cycleSeconds()), mean(a.unit(), b.unit()), mean(a.perBed(), b.perBed()), mean(a.fed(), b.fed()), mean(a.product(), b.product()),
                mean(a.tail(), b.tail()), mean(a.productKelvin(), b.productKelvin()), mean(a.tailKelvin(), b.tailKelvin()), mean(a.eq(), b.eq()), mean(a.reached(), b.reached()),
                mean(a.purged(), b.purged()), mean(a.wanted(), b.wanted()), mean(a.used(), b.used()), mean(a.madeMoles(), b.madeMoles()), mean(a.held(), b.held()),
                mean(a.bedKelvin(), b.bedKelvin()), mean(a.end(), b.end()), mean(a.tailEnd(), b.tailEnd()), mean(a.reservoir(), b.reservoir()));
    }
}
