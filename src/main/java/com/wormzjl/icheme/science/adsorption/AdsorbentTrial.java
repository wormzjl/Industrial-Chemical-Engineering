package com.wormzjl.icheme.science.adsorption;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.Arrays;
import java.util.List;

/**
 * The pilot trial of a process record (batch 2026-12-25-pressure-swing-adsorption, C): its set run to the steady cycle
 * ({@link SwingSteady}) at three adsorption times, which show how a shorter step trades the product's amount for its purity.
 * Nothing is kept between runs.
 */
public final class AdsorbentTrial {
    /** The trial's adsorption times, as shares of the record's; {@link #RECORD} is the record's own. */
    public static final List<Double> STEP_SCALES = List.of(.8, 1., 1.2);
    public static final int RECORD = 1;

    private AdsorbentTrial() {
    }

    /** What the trial runs on: the feed's compounds in the record's order, the product's place among them, the cycle, the feed and a bed's diameter and height, m. */
    public record Inputs(List<String> compounds, int light, SwingSettings settings, SwingCycle.Feed feed, double diameter, double height) {
    }

    /**
     * A trial's steady cycle.
     *
     * @param seconds       the adsorption time, s
     * @param purity        the product gas's share of the product
     * @param recovery      the share of the fed product gas that leaves in the product
     * @param productShare  the share of the feed that leaves as product
     * @param tailShares    the tail gas's shares by compound
     * @param speed         the gas's speed over a bed on feed, m/s
     * @param lift          the speed that lifts the pellets, m/s
     * @param productKelvin the product's temperature, K
     * @param cycles        the cycles the solve took
     * @param settled       whether the cycle repeated; where it did not, the numbers are the last cycle's
     */
    public record Outcome(double seconds, double purity, double recovery, double productShare, double[] tailShares, double speed, double lift, double productKelvin, int cycles, boolean settled) {
    }

    /** What the bed reads of the trial's gas: {@code compounds} at {@code shares}, {@code kelvin} and {@code pascal}. */
    @FunctionalInterface
    public interface Properties {
        AdsorbentBed.Gases of(List<String> compounds, double[] shares, double kelvin, double pascal);

        /** The properties of {@code model}'s material package. */
        static Properties of(FluidThermodynamics model, Runnable checkpoint) {
            return (compounds, shares, kelvin, pascal) -> {
                double[] amounts = new double[model.componentCount()];
                for (int i = 0; i < shares.length; i++) amounts[model.components().indexOf(compounds.get(i))] = shares[i];
                return AdsorbentBed.Gases.of(model, compounds, kelvin, AdsorbentBed.viscosity(model, model.flashTP(kelvin, pascal, amounts, checkpoint)));
            };
        }
    }

    /** What {@code process}'s trial runs on with its adsorption time {@code scale} times the record's. */
    public static Inputs inputs(AdsorptionProcess process, double scale) {
        var t = process.trial();
        var compounds = List.copyOf(t.feed().keySet());
        double[] shares = compounds.stream().mapToDouble(t.feed()::get).toArray();
        return new Inputs(compounds, compounds.indexOf(process.product()),
                new SwingSettings(t.beds(), t.equalizations(), t.adsorptionSeconds() * scale, t.purgeRatio(), t.adsorptionPascal(), t.tailPascal()),
                new SwingCycle.Feed(t.feedMolPerSecond(), shares, t.feedKelvin()), t.bedDiameter(), t.bedHeight());
    }

    /** Runs {@code process}'s trial on {@code adsorbent}, its record's. {@code checkpoint} runs before every cycle and may throw to stop it. */
    public static Outcome run(AdsorptionProcess process, Adsorbent adsorbent, double scale, Properties properties, Runnable checkpoint) {
        var in = inputs(process, scale);
        var set = in.settings();
        var feed = in.feed();
        var bed = new AdsorbentBed(adsorbent, in.compounds(), in.diameter(), in.height(), AdsorbentBed.CELLS, properties.of(in.compounds(), feed.shares(), feed.kelvin(), set.high()));
        bed.fill(set, feed);
        var steady = SwingSteady.solve(new SwingCycle(in.compounds().size()), bed.bed(), set, feed, null, checkpoint);
        var result = steady.result();
        var read = bed.readings(set, feed, result, in.light());
        return new Outcome(set.adsorptionSeconds(), read.purity(), read.recovery(), read.product() / read.feed(), Arrays.stream(result.tail()).map(x -> x / read.tail()).toArray(),
                read.speed(), read.lift(), result.productKelvin(), steady.cycles(), steady.settled());
    }
}
