package com.wormzjl.icheme.science.control;

/**
 * The search law (CONTROL_SYSTEM_PLAN.md section 5): the default {@link Scan.Regulator}, for a pair the engine has no law of
 * its own for, which rises or falls steadily. The secant through the last two samples, a bounded step where there is no
 * secant, and a dead band; no PID and nothing to tune. Its cells hold the output of the scan before ({@code lastOut}) and the
 * sample before that ({@code prevOut}, {@code prevPv}); the pv it gets now is what {@code lastOut} gave.
 * <ol>
 * <li>A limit that is not finite: a refusal, {@link #SET_LIMITS}.</li>
 * <li>The first scan ({@code lastOut} NaN): the middle of the range.</li>
 * <li>pv within {@link #DEAD_BAND} of sp (relative, at least absolute): the output stays.</li>
 * <li>With a sample before, both moves not 0 and a slope the action allows (DIRECT rising, REVERSE falling, AUTO either):
 * the secant's output, {@code lastOut + (sp - pv) * dOut / dPv}.</li>
 * <li>Otherwise a step of {@link #STEP} of the span the way the action says (AUTO as DIRECT).</li>
 * <li>The move held to {@link #MOVE} of the span a scan, then the output to the range: an output at a limit while the
 * unclamped one lay beyond it says {@link #LIMITED_LOW} or {@link #LIMITED_HIGH} (no refusal).</li>
 * </ol>
 */
public final class SearchLaw implements Scan.Regulator {
    public static final SearchLaw LAW = new SearchLaw();

    /** Limits that are not finite. */
    public static final String SET_LIMITS = "SET LIMITS";
    public static final String LIMITED_LOW = "LIMITED LOW", LIMITED_HIGH = "LIMITED HIGH";
    /** The dead band, a share of |sp| (at least of 1). */
    public static final double DEAD_BAND = 1e-4;
    /** The step without a secant, a share of the span. */
    public static final double STEP = .05;
    /** The largest move a scan, a share of the span. */
    public static final double MOVE = .25;

    private SearchLaw() {}

    @Override
    public Scan.Regulated hold(Block.Hold block, Signal pv, Signal sp, double[] cells) {
        double low = block.low(), high = block.high();
        if (!Double.isFinite(low) || !Double.isFinite(high)) return Scan.Regulated.refusal(SET_LIMITS, block.out());
        double span = high - low, lastOut = cells[0], prevOut = cells[1], prevPv = cells[2];
        double x = pv.value(), target = sp.value();
        double out;
        String status = null;
        if (Double.isNaN(lastOut)) out = (low + high) / 2;
        else if (Math.abs(target - x) <= DEAD_BAND * Math.max(Math.abs(target), 1)) out = lastOut;
        else {
            double dOut = lastOut - prevOut, dPv = x - prevPv;
            boolean secant = Double.isFinite(prevOut) && Double.isFinite(prevPv) && dOut != 0 && dPv != 0
                    && allows(block.action(), dPv / dOut);
            if (secant) out = lastOut + (target - x) * dOut / dPv;
            else {
                boolean up = x < target;
                if (block.action() == Block.Hold.Action.REVERSE) up = !up;
                out = up ? lastOut + STEP * span : lastOut - STEP * span;
            }
            double most = MOVE * span;
            if (out > lastOut + most) out = lastOut + most;
            else if (out < lastOut - most) out = lastOut - most;
        }
        if (out > high) {
            out = high;
            status = LIMITED_HIGH;
        } else if (out < low) {
            out = low;
            status = LIMITED_LOW;
        }
        cells[1] = lastOut;
        cells[2] = x;
        cells[0] = out;
        return new Scan.Regulated(Signal.of(out, block.out()), status, false);
    }

    private static boolean allows(Block.Hold.Action action, double slope) {
        return switch (action) {
            case AUTO -> true;
            case DIRECT -> slope > 0;
            case REVERSE -> slope < 0;
        };
    }
}
