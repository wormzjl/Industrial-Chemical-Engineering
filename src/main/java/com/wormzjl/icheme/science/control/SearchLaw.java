package com.wormzjl.icheme.science.control;

/**
 * The search law (CONTROL_SYSTEM_PLAN.md section 5; the law for late and slow processes: batch
 * 2026-12-23-test-world-hydroprocessing, fault 28): the default {@link Scan.Regulator}, for a pair the engine has no law of its own
 * for, with nothing to tune. Trust the reading, then verify it.
 *
 * <p>It knows one number of the process, the gain: how far the reading goes for a unit of output. Each move is the error over the
 * gain. A move is also a question, and the next move waits for its answer.
 * <ol>
 * <li>A limit that is not finite: a refusal, {@link #SET_LIMITS}. The first scan gives what the output stands at already, so a loop
 * switched on moves nothing. Where that is not known: the middle of the range, a move from nowhere: its answer is waited for and
 * shows how late the process is, but no gain. Without a gain: a step of {@link #STEP} of the span the way the action says (AUTO as
 * DIRECT; from a limit it starts at, the way there is).</li>
 * <li>Trust: the first reading that moved is the answer, as long as it is the first of all or lies within a factor {@link #FACTOR}
 * of what the gain foretold. A process that answers at once is so held by the plain secant, on its target at the third scan.</li>
 * <li>Verify: any other answer shows a process that is slow or late (an exchanger's sides are two networks: two scans), and from
 * then on the law waits. It looks after one quiet time (how long a move takes to show at all), then each time the wait has doubled.
 * The reading has settled when the last half of the wait added less than {@link #REST} of all it moved. The look nearest to
 * {@link #LOOKS} quiet times ends the wait: a level never settles.</li>
 * <li>A process that feeds on itself (a reactor that heats its own feed) never rests either, and the longer the law waits the more it
 * needs. A reading that a later look finds further from its target than at the move, and still going away, is so answered at once by
 * another step the same way. Without a gain it is twice the last one, up to {@link #MOVE}. With a gain, the answers still on their
 * way are taken as come: the steps together ask for no more than the error does, so a late process is not moved twice for one error.
 * This teaches nothing: no answer came. AUTO waits: a reading that goes away is what shows it the way.</li>
 * <li>A reading still on its way is taken where it will be after as long a wait again: each half wait adds the same share of the one
 * before, as a lag does. The part of an answer that was already on its way before the move is not the move's.</li>
 * <li>The gain follows each answer, by at most {@link #FACTOR} a move. A slow process is moved only {@link #SHARE} of the way, as its
 * answer also holds what the load did meanwhile. An answer against the action is none.</li>
 * <li>A move under {@link #SMALL} of the span is lost in ripple and drift: it teaches neither the quiet time nor the sign of the
 * gain, and its size only in proportion to the move. The quiet time fades by {@link #FADE} a move, so one late answer does not slow
 * the loop for good.</li>
 * <li>A large move (over 2 {@link #STEP}) whose answer passed the target by more than it was off before, still running, came too
 * early: the quiet time and the gain double.</li>
 * <li>AUTO turns the sign of the gain round when it stands at a limit and the error has grown since it went there. Without a gain (a
 * plant that stood still) it steps back from the limit once the reading moves at all, and so learns the sign.</li>
 * <li>Within {@link #DEAD_BAND} of the target the output stays. A move is at most {@link #MOVE} of the span, and the output stays in
 * the range; nothing is summed up, so a limit leaves no wind-up. An output that stands off its target says why (no refusal):
 * {@link #LIMITED_LOW} or {@link #LIMITED_HIGH} at a limit it would pass, else {@link #SETTLING}, which has the box scanned at
 * every cadence, also when its plant has come to rest (ControlDue).</li>
 * </ol>
 */
public final class SearchLaw implements Scan.Regulator {
    public static final SearchLaw LAW = new SearchLaw();

    /** Limits that are not finite. */
    public static final String SET_LIMITS = "SET LIMITS";
    public static final String LIMITED_LOW = "LIMITED LOW", LIMITED_HIGH = "LIMITED HIGH";
    /** The output waits for the answer to its last move. */
    public static final String SETTLING = "SETTLING";
    /** The dead band, a share of |sp| (at least of 1). */
    public static final double DEAD_BAND = 1e-4;
    /** The step without a gain, a share of the span. */
    public static final double STEP = .05;
    /** The largest move, a share of the span. */
    public static final double MOVE = .25;
    /** A gain wrong by less than this still brings the error down at each move. */
    static final double FACTOR = 2;
    /** A tenth still to come is an error of a tenth in the gain. */
    static final double REST = .1;
    /** The looks fall after 1, 2 and 4 quiet times: the least that sees a delay and a lag of the same length out. */
    static final double LOOKS = 4;
    /** The least quiet time the last look counts with, scans: one scan cannot show that a reading rests. */
    static final double SCANS = 2;
    /** Of the way on a slow process: a gain read up to a fifth too low still does not pass the target. */
    static final double SHARE = .8;
    /** The smallest move that is meant as a question, a share of the span: a fifth of {@link #STEP}. */
    static final double SMALL = .01;
    /** Halves the quiet time in about 35 moves: slow against the few moves of one settling. */
    static final double FADE = .98;

    /**
     * The cells: the output, the one before it (the same: no move waits; none: the first), the reading at the move, the gain, the seconds since the
     * move, what of the reading was still to come at the move, the reading and the seconds at the last look, whether the process is
     * slow (0 or 1), the quiet time, s, and whether the move has shown (0 or 1).
     */
    private static final int OUT = 0, BEFORE = 1, FROM = 2, GAIN = 3, AGE = 4, COMING = 5, MARK = 6, MARK_AGE = 7, SLOW = 8, QUIET = 9, SHOWN = 10;
    static final int CELLS = 11;

    private SearchLaw() {}

    @Override
    public Scan.Regulated hold(Block.Hold block, Signal pv, Signal sp, double[] cells, double seconds) {
        return hold(block, pv, sp, cells, seconds, Double.NaN);
    }

    /** Whether the hold of {@code cells} starts at its next scan: it was not scanned yet, or another held its output since ({@link #restart}). */
    public static boolean starts(double[] cells) {
        return Double.isNaN(cells[OUT]);
    }

    /** Makes the hold of {@code cells} start anew: of its memory only its last output stays, for a start that finds no other. Returns whether it changed. */
    public static boolean restart(double[] cells) {
        if (starts(cells)) return false;
        double last = cells[OUT];
        java.util.Arrays.fill(cells, Double.NaN);
        cells[BEFORE] = last;
        return true;
    }

    /**
     * The hold of {@code cells} passed over by a select, which put {@code output} on the handle: its own output was never there, so no
     * answer to it comes and none is waited for. It goes on from {@code output}, with what it knows of the process, and moves again
     * at its next scan. Returns whether it was passed over ({@code output} is not its own).
     */
    public static boolean passedOver(double[] cells, double output) {
        if (starts(cells) || cells[OUT] == output) return false;
        cells[OUT] = cells[BEFORE] = output;
        cells[COMING] = cells[AGE] = cells[MARK_AGE] = cells[SHOWN] = 0;
        return true;
    }

    /**
     * As the regulator's; a hold that {@linkplain #starts starts} takes over at {@code stands}, what its output stands at now;
     * where that is not known (NaN), at its last output, and without one at the middle of its limits.
     */
    public Scan.Regulated hold(Block.Hold block, Signal pv, Signal sp, double[] cells, double seconds, double stands) {
        double low = block.low(), high = block.high();
        if (!Double.isFinite(low) || !Double.isFinite(high)) return Scan.Regulated.refusal(SET_LIMITS, block.out());
        double x = pv.value(), target = sp.value(), stood = cells[OUT];
        double out = move(block, x, target, cells, seconds, stands);
        var status = status(block, x, target, out, cells[GAIN]);
        // A move from a known output is the loop at work; a start only took over what stood, so it reads SETTLING and is scanned again.
        boolean moved = !Double.isNaN(stood) && out != stood;
        return new Scan.Regulated(Signal.of(out, block.out()), moved && SETTLING.equals(status) ? null : status, false);
    }

    /** What output {@code out} says of a reading off its target, or null where it is on it. */
    private static String status(Block.Hold block, double x, double target, double out, double gain) {
        double off = target - x;
        if (Math.abs(off) <= band(target)) return null;
        boolean up = off > 0 == (Double.isNaN(gain) ? block.action() != Block.Hold.Action.REVERSE : gain > 0);
        return up && out >= block.high() ? LIMITED_HIGH : !up && out <= block.low() ? LIMITED_LOW : SETTLING;
    }

    private static double band(double target) {
        return DEAD_BAND * Math.max(Math.abs(target), 1);
    }

    /** The next output, and the cells it leaves. */
    private static double move(Block.Hold block, double x, double target, double[] c, double seconds, double stands) {
        double low = block.low(), high = block.high(), span = high - low, band = band(target), off = target - x;
        boolean auto = block.action() == Block.Hold.Action.AUTO, rising = block.action() == Block.Hold.Action.DIRECT;
        if (starts(c)) {
            double from = Double.isNaN(stands) ? c[BEFORE] : stands;
            java.util.Arrays.fill(c, 0);
            c[GAIN] = Double.NaN;
            c[FROM] = c[MARK] = x;
            c[BEFORE] = Math.min(high, Math.max(low, from));
            return c[OUT] = Double.isNaN(from) ? (low + high) / 2 : c[BEFORE];
        }
        // The limits were changed.
        if (c[OUT] < low || c[OUT] > high) {
            c[OUT] = c[BEFORE] = Math.min(high, Math.max(low, c[OUT]));
            c[FROM] = x;
        }
        // The action was changed.
        if (!auto && c[GAIN] > 0 != rising) c[GAIN] = Double.NaN;
        double u = c[OUT];
        if (!(seconds > 0)) return u;
        double was = target - c[FROM], age = c[AGE] += seconds, coming = 0, runs = 0;
        if (c[BEFORE] != u) {
            // A move waits for its answer.
            double du = u - c[BEFORE], moved = x - c[FROM], first = moved / du / c[GAIN];
            boolean shows = Math.abs(moved) > band, question = !(Math.abs(du) < SMALL * span), settled = true, early = false;
            if (shows && c[SHOWN] == 0) {
                c[SHOWN] = 1;
                if (question) c[QUIET] = Math.max(c[QUIET] * FADE, age);
            }
            if (c[SLOW] != 0 || !shows || first < 1 / FACTOR || first > FACTOR) {
                c[SLOW] = 1;
                double last = x - c[MARK], earlier = moved - last;
                if (age - c[MARK_AGE] < Math.max(c[MARK_AGE], c[QUIET])) return u;
                boolean away = c[MARK_AGE] > 0 && !auto && off * was > 0 && Math.abs(off) > Math.abs(was) + band && last * off < 0;
                c[MARK] = x;
                c[MARK_AGE] = age;
                settled = shows && Math.abs(last) <= REST * Math.abs(moved);
                // The scan nearest to the end of the wait: one that falls short of it by less than half a scan is the last look.
                early = !settled && age + seconds / 2 < LOOKS * Math.max(c[QUIET], SCANS * seconds);
                if (early) {
                    if (!away) return u;
                    // What is still on its way: this move's answer, and of the moves before what runs to the target.
                    if (!Double.isNaN(c[GAIN])) coming = c[GAIN] * du + (c[COMING] * off > 0 ? c[COMING] : 0);
                    if ((off - coming) * Math.signum(off) <= band || (off > 0 == rising ? u >= high : u <= low)) return u;
                } else {
                    double share = earlier * last > 0 ? Math.min(1, last / earlier) : 1;
                    coming = last * share * (1 + share);
                }
                if (away && !settled) runs = du;
            }
            double own = moved - c[COMING], slope = own / du, ratio = slope / c[GAIN];
            double most = 1 + (FACTOR - 1) * Math.min(1, Math.abs(du) / (SMALL * span));
            if (!early && !Double.isNaN(du) && Math.abs(own) > band && (auto || slope > 0 == rising)) {
                if (ratio > 0) c[GAIN] *= Math.min(most, Math.max(1 / most, ratio));
                else if (question || Double.isNaN(c[GAIN])) c[GAIN] = slope;
            }
            if (!settled && Math.abs(du) > 2 * STEP * span && off * was < 0 && Math.abs(off) > Math.abs(was)) {
                c[QUIET] *= 2;
                c[GAIN] *= 2;
            }
            c[BEFORE] = u;
        }
        double error = off - coming;
        if (Math.abs(off) <= band || Math.abs(error) <= band) return u;
        boolean blind = Double.isNaN(c[GAIN]);
        double step = error > 0 == (block.action() != Block.Hold.Action.REVERSE) ? STEP * span : -STEP * span;
        // The last move the same way did not stop a reading that goes away.
        if (runs * step > 0) step = Math.copySign(Math.min(MOVE * span, 2 * Math.abs(runs)), step);
        double way = blind ? step : Math.min(MOVE * span, Math.max(-MOVE * span, (c[SLOW] != 0 ? SHARE : 1) * error / c[GAIN]));
        double out = Math.min(high, Math.max(low, u + way));
        if (out == u) {
            // At a limit. Blind there with nothing asked yet: it started at it.
            if (auto && (blind ? c[SLOW] == 0 || Math.abs(x - c[FROM]) > band : c[SLOW] != 0 && Math.abs(off) > Math.abs(was) + band))
                c[GAIN] = blind ? -error / step : -c[GAIN];
            return u;
        }
        c[OUT] = out;
        c[BEFORE] = u;
        c[FROM] = c[MARK] = x;
        c[COMING] = coming;
        c[AGE] = c[MARK_AGE] = c[SHOWN] = 0;
        return out;
    }

    /**
     * The cells of a hold saved with the law's first three (its output, the output and the reading of the scan before; saves before
     * 2026-12-24): its output stands, no move waits, and the gain is learned again.
     */
    static double[] ofThree(double[] saved) {
        var c = new double[CELLS];
        java.util.Arrays.fill(c, Double.isNaN(saved[0]) ? Double.NaN : 0);
        c[OUT] = c[BEFORE] = saved[0];
        c[FROM] = c[MARK] = Double.isNaN(saved[2]) ? 0 : saved[2];
        c[GAIN] = Double.NaN;
        return c;
    }
}
