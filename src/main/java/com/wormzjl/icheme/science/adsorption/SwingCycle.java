package com.wormzjl.icheme.science.adsorption;

import com.wormzjl.icheme.science.adsorption.SwingBed.End;
import com.wormzjl.icheme.science.adsorption.SwingBed.Mode;
import com.wormzjl.icheme.science.adsorption.SwingBed.Only;
import com.wormzjl.icheme.science.adsorption.SwingBed.Sink;
import java.util.Arrays;

/**
 * One cycle of one bed (the law check's {@code cycle}). Every bed of the set is this bed, shifted in time: the gas it gives
 * another bed is kept and received later in the same cycle. The order of the steps and their times are {@link CycleChart}'s.
 *
 * <p>The object owns the gas kept and the working arrays for one count of compounds. One thread reuses it cycle after cycle.
 */
public final class SwingCycle {
    /** The steps between two calls of a run's checkpoint. */
    private static final int CHECKED = 64;
    /** The most equalizations a chart has. */
    private static final int MOST_EQUALIZATIONS = 4;

    /** The feed of the whole set: mol/s as a mean over the cycle, its shares by compound (they add up to 1) and its temperature, K. The array is not copied. */
    public record Feed(double flow, double[] shares, double kelvin) {
    }

    /**
     * What a cycle did. Flows are mol/s of the whole set, mean over the cycle; amounts are mol of one bed; the arrays are new
     * with each run.
     *
     * @param cycleSeconds the bed cycle, s
     * @param unit the chart's time unit, s
     * @param perBed the feed into a bed that is on feed, mol/s
     * @param fed feed by compound
     * @param product product by compound, less what the beds take back (slightly negative is possible)
     * @param tail tail gas by compound
     * @param productKelvin the product's temperature, K; NaN without product
     * @param tailKelvin the tail gas's temperature, K; NaN without tail gas
     * @param eq the equalizations' end pressures to carry to the next cycle, Pa
     * @param reached the pressure each equalization filled the bed to, Pa
     * @param purged the purge gas a bed got
     * @param wanted the purge gas the purge ratio asks for
     * @param used the product a bed takes back
     * @param madeMoles the product a bed makes in its adsorption
     * @param held what all beds hold by compound, gas and adsorbed, the cycle's time mean, mol
     * @param bedKelvin the beds' temperature, mean over cells and time, K
     * @param end what the bed holds by compound at the cycle's end
     * @param tailEnd the bed's pressure at the cycle's end, Pa
     * @param reservoir the energy of all beds less that of the same moles as gas at the cycle's tail temperature (the feed's
     *                  without tail gas), the time mean, J: S - Q - P V + sum(held cp) (T bed - T tail), with S the adsorbent's
     *                  heat from the first fill's temperature, Q the heat of adsorption given off and P V the pressure's work
     */
    public record Result(double cycleSeconds, double unit, double perBed, double[] fed, double[] product, double[] tail, double productKelvin,
                         double tailKelvin, double[] eq, double[] reached, double purged, double wanted, double used, double madeMoles, double[] held,
                         double bedKelvin, double[] end, double tailEnd, double reservoir) {
    }

    /** What ends a run of steps before its time. */
    private enum Stop {
        /** Nothing. */
        NEVER,
        /** The bed is down to a pressure. */
        AT_PRESSURE,
        /** The product end took in an amount. */
        AT_AMOUNT
    }

    private final int compounds;
    private final Sink fed, product, tail, spare, purgeGas;
    private final Sink[] equalization = new Sink[MOST_EQUALIZATIONS];
    private final End end = new End();
    private final double[] now, mean, made, back;

    // the cycle in hand: the time the chart has run, the time stepped, and the temperature's integral
    private double largest, clock, stepped, meanKelvin, peakKelvin, stored;
    private SwingBed bed;
    private Runnable checkpoint;

    public SwingCycle(int compounds) {
        this.compounds = compounds;
        fed = new Sink(compounds);
        product = new Sink(compounds);
        tail = new Sink(compounds);
        spare = new Sink(compounds);
        purgeGas = new Sink(compounds);
        for (int k = 0; k < MOST_EQUALIZATIONS; k++) equalization[k] = new Sink(compounds);
        now = new double[compounds];
        mean = new double[compounds];
        made = new double[compounds];
        back = new double[compounds];
    }

    /** The gas's shares by compound; zeros where there is none. */
    private static void shares(Sink sink, double[] out) {
        double t = sink.total();
        for (int i = 0; i < out.length; i++) out[i] = t > 0 ? sink.moles[i] / t : 0;
    }

    /**
     * Steps the bed for {@code seconds} on the conditions in {@link #end}, or until {@code stop} meets {@code limit} (Pa or
     * mol). Returns what entered at the product end, mol.
     */
    private double steps(double seconds, Sink feedEnd, Sink productEnd, Stop stop, double limit) {
        double t = 0, given = 0;
        end.rampSeconds = seconds;
        while (t < seconds - 1e-9) {
            double ask = Math.min(largest, seconds - t);
            end.rampElapsed = t;
            double dt = bed.step(ask, end, feedEnd, productEnd);
            t += dt;
            given += Math.max(bed.lastB(), 0) * dt;
            bed.inventory(now);
            for (int i = 0; i < compounds; i++) mean[i] += now[i] * dt;
            double tb = 0;
            for (int j = 0; j < bed.cells; j++) {
                tb += bed.kelvin[j];
                peakKelvin = Math.max(peakKelvin, bed.kelvin[j]);
            }
            if (checkpoint != null && bed.steps % CHECKED == 0) checkpoint.run();
            meanKelvin += tb / bed.cells * dt;
            stored += bed.stored() * dt;
            stepped += dt;
            if (end.feedShares != null) for (int i = 0; i < compounds; i++) fed.moles[i] += Math.max(bed.lastA(), 0) * dt * end.feedShares[i];
            if (stop == Stop.AT_PRESSURE && bed.pressure() <= limit || stop == Stop.AT_AMOUNT && given >= limit) break;
        }
        clock += seconds;
        return given;
    }

    private double steps(double seconds, Sink feedEnd, Sink productEnd) {
        return steps(seconds, feedEnd, productEnd, Stop.NEVER, 0);
    }

    /** The pressure moves from the bed's own to {@code to} (Pa) over the next run of steps. */
    private void ramp(double to) {
        end.ramp = true;
        end.rampFrom = bed.pressure();
        end.rampTo = to;
    }

    /** Lets the bed down through its product end until it gave {@code wanted} mol of purge gas or is at the low pressure. */
    private void provide(double seconds, double wanted, double low) {
        end.begin(Mode.BOTH_FLOWS).b = -wanted / seconds;
        steps(seconds, spare, purgeGas, Stop.AT_PRESSURE, low);
    }

    /**
     * Runs the bed through one cycle from the state it is in. {@code carriedEq} holds the equalizations' end pressures from
     * the last cycle's {@link Result#eq}, or null for a first cycle.
     */
    public Result run(SwingBed bed, SwingSettings set, Feed feed, double[] carriedEq) {
        return run(bed, set, feed, carriedEq, null);
    }

    /** The highest temperature a cell of the bed had after a step of the last run, K. */
    public double peakKelvin() {
        return peakKelvin;
    }

    /** {@link #run(SwingBed, SwingSettings, Feed, double[])} that calls {@code checkpoint} now and then: what it throws ends the run. */
    public Result run(SwingBed bed, SwingSettings set, Feed feed, double[] carriedEq, Runnable checkpoint) {
        int beds = set.beds(), equalizations = set.equalizations();
        double high = set.high(), low = set.low(), adsorption = set.adsorptionSeconds();
        if (bed.compounds != compounds || feed.shares.length != compounds) throw new IllegalArgumentException("a cycle for " + compounds + " compounds, a bed for " + bed.compounds + ", a feed of " + feed.shares.length);
        if (carriedEq != null && carriedEq.length != equalizations) throw new IllegalArgumentException(carriedEq.length + " carried pressures for " + equalizations + " equalizations");
        double unit = CycleChart.unit(beds, equalizations, adsorption), tE = CycleChart.equalization(unit), tPurge = CycleChart.purge(unit);
        double cycleSeconds = CycleChart.cycleSeconds(beds, equalizations, adsorption);
        double perBed = feed.flow * cycleSeconds / (beds * adsorption); // mol/s while the bed is on feed
        this.bed = bed;
        this.checkpoint = checkpoint;
        largest = CycleChart.largestStep(adsorption);
        clock = stepped = meanKelvin = peakKelvin = stored = 0;
        Arrays.fill(mean, 0);
        fed.clear();
        product.clear();
        tail.clear();
        spare.clear();
        purgeGas.clear();
        for (int k = 0; k < equalizations; k++) equalization[k].clear();

        // adsorption: the feed first brings the bed to its pressure, then the product leaves
        end.begin(Mode.BACK_PRESSURE).a = perBed;
        end.pressure = high;
        end.feedShares = feed.shares;
        end.feedKelvin = feed.kelvin;
        steps(adsorption, spare, product);
        shares(product, made);
        double madeKelvin = product.kelvin(), madeMoles = product.total();
        double used = 0; // product a bed takes back

        // equalizations given from the product end; the purge gas after the first of them, by letting the bed down further
        // (three beds and more; two beds purge with product)
        double[] eq = new double[equalizations];
        for (int k = 0; k < equalizations; k++) eq[k] = carriedEq != null ? carriedEq[k] : high - (k + 1) * (high - low) / (equalizations + 2);
        double wanted = set.purge() * perBed * adsorption * low / high;
        if (beds >= 3 && equalizations == 0) provide(CycleChart.provide(unit), wanted, low);
        for (int k = 0; k < equalizations; k++) {
            if (eq[k] < bed.pressure()) {
                end.begin(Mode.FEED_FLOW_AND_PRESSURE).only = Only.OUT;
                ramp(Math.max(eq[k], low));
                steps(tE, spare, equalization[k]);
            } else clock += tE;
            if (beds >= 3 && k == 0) provide(CycleChart.provide(unit), wanted, low);
        }

        // blowdown to the tail
        end.begin(Mode.PRODUCT_FLOW_AND_PRESSURE);
        ramp(low);
        steps(CycleChart.blowdown(unit), tail, spare);

        // purge, with the gas kept for it or with product
        double purged;
        end.begin(Mode.PRODUCT_FLOW_AND_PRESSURE).pressure = low;
        if (beds >= 3) {
            purged = purgeGas.total();
            shares(purgeGas, back);
            end.backShares = back;
            end.backKelvin = purgeGas.kelvin();
        } else {
            purged = Math.min(wanted, madeMoles);
            used += purged;
            end.backShares = made;
            end.backKelvin = madeKelvin;
        }
        end.b = purged / tPurge;
        if (purged > 0) steps(tPurge, tail, spare);
        else clock += tPurge;

        // equalizations received, the last given first
        double[] reached = new double[equalizations];
        for (int k = equalizations - 1; k >= 0; k--) {
            double got = equalization[k].total();
            if (got > 0) {
                end.begin(Mode.BOTH_FLOWS).b = got / tE;
                shares(equalization[k], back);
                end.backShares = back;
                end.backKelvin = equalization[k].kelvin();
                steps(tE, spare, spare);
            } else clock += tE;
            reached[k] = bed.pressure();
        }

        // the product fills the bed to its pressure, as far as the product goes (three beds and more)
        if (beds >= 3) {
            double left = madeMoles - used;
            if (left > 0 && bed.pressure() < high) {
                end.begin(Mode.FEED_FLOW_AND_PRESSURE).only = Only.IN;
                end.backShares = made;
                end.backKelvin = madeKelvin;
                ramp(high);
                used += Math.min(left, steps(CycleChart.fill(unit), spare, spare, Stop.AT_AMOUNT, left));
            } else clock += CycleChart.fill(unit);
        }
        for (double x : spare.moles) if (Math.abs(x) > 1e-9 * (1 + madeMoles)) throw new IllegalStateException("gas left by a closed end: " + Arrays.toString(spare.moles));

        double scale = beds / cycleSeconds; // one bed's cycle to the set's rates
        double[] fedRate = new double[compounds], productRate = new double[compounds], tailRate = new double[compounds], held = new double[compounds], left = new double[compounds];
        for (int i = 0; i < compounds; i++) {
            fedRate[i] = fed.moles[i] * scale;
            productRate[i] = (product.moles[i] - used * made[i]) * scale;
            tailRate[i] = tail.moles[i] * scale;
            held[i] = mean[i] / stepped * beds;
        }
        bed.inventory(left);
        double leaves = Double.isNaN(tail.kelvin()) ? feed.kelvin : tail.kelvin();
        double reservoir = stored / stepped * beds + bed.capacity(held) * (meanKelvin / stepped - leaves), end = bed.pressure();
        for (int k = 0; k < equalizations; k++) eq[k] = .5 * (reached[k] + eq[k]);
        this.bed = null;
        this.checkpoint = null;
        return new Result(cycleSeconds, unit, perBed, fedRate, productRate, tailRate, madeKelvin, tail.kelvin(), eq, reached, purged, wanted, used, madeMoles,
                held, meanKelvin / stepped, left, end, reservoir);
    }
}
