package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.fluid.FluidPresetCatalog;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.machine.GasEntrainment;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.Random;
import java.util.function.DoubleUnaryOperator;
import org.junit.jupiter.api.Test;

/**
 * {@link ReleasePressure}'s search asks few of the bisection's midpoints and ends on the bisection's own pressure, to the bit:
 * on made curves of every shape, and on the crudes a pump draws, at their own enthalpy.
 */
final class ReleasePressureSearchTest {
    private static final double NONE = Double.POSITIVE_INFINITY;

    /** A trial that counts how often it is asked. */
    private static final class Counted implements DoubleUnaryOperator {
        final DoubleUnaryOperator trial;
        int asked;

        Counted(DoubleUnaryOperator trial) {
            this.trial = trial;
        }

        @Override
        public double applyAsDouble(double p) {
            asked++;
            return trial.applyAsDouble(p);
        }
    }

    /** The bisection in ln P the search stands in for, every midpoint asked. */
    private static double bisection(DoubleUnaryOperator trial, DoubleUnaryOperator share, double lo, double hi, double width) {
        double top = trial.applyAsDouble(hi);
        if (Double.isNaN(top)) return NONE;
        if (!(top <= share.applyAsDouble(hi))) return hi;
        double bottom = trial.applyAsDouble(lo);
        if (bottom <= share.applyAsDouble(lo)) return NONE;
        boolean vapour = bottom > 0;
        while (hi > lo * (1 + width)) {
            double mid = Math.sqrt(lo * hi), at = trial.applyAsDouble(mid);
            if (at <= share.applyAsDouble(mid)) hi = mid;
            else {
                lo = mid;
                vapour |= at > 0;
            }
        }
        return vapour ? hi : NONE;
    }

    /** Both searches on one trial, the same pressure; how often each asked. */
    private static int[] same(String label, DoubleUnaryOperator trial, DoubleUnaryOperator share, double lo, double hi, double width) {
        var fast = new Counted(trial);
        var plain = new Counted(trial);
        double expected = bisection(plain, share, lo, hi, width);
        assertEquals(expected, ReleasePressure.lowest(fast, share, lo, hi, width), 0, label);
        double held = ReleasePressure.lowestHeld(trial, share, lo, hi, width);
        if (expected < NONE && expected < hi) assertEquals(trial.applyAsDouble(expected) > 0 ? expected : NONE, held, 0, label + ": held");
        return new int[]{fast.asked, plain.asked};
    }

    @Test
    void theMadeCurvesEndWhereTheBisectionEnds() {
        var random = new Random(20261222);
        int fast = 0, plain = 0, most = 0;
        for (int k = 0; k < 4000; k++) {
            double hi = Math.exp(random.nextDouble() * 10 + 6), edge = Math.exp(random.nextDouble() * Math.log(hi) * 1.1), power = .3 + 3 * random.nextDouble();
            // From its edge down a vapour share that rises to near 1, smooth or in a jump; below a second pressure no answer.
            double jump = random.nextInt(4) == 0 ? .5 : 0, silent = random.nextInt(5) == 0 ? edge * random.nextDouble() : 0;
            boolean whole = random.nextInt(6) == 0;
            DoubleUnaryOperator trial = p -> p >= edge ? 0 : p < silent ? Double.NaN : whole ? 1 : Math.min(1, jump + (1 - jump) * Math.pow(1 - p / edge, power));
            double some = random.nextDouble() * .2;
            DoubleUnaryOperator share = random.nextBoolean() ? p -> 0 : p -> some * Math.min(1, p / hi + .1);
            var asked = same("curve " + k, trial, share, 1, hi, 1e-6);
            fast += asked[0];
            plain += asked[1];
            most = Math.max(most, asked[0]);
        }
        System.out.println("RELEASE_SEARCH made curves: " + fast / 4000. + " trials each for the bisection's " + plain / 4000. + ", most " + most);
        // Most of these are no liquid's curve: the search may not cost more than the bisection on them, a tenth allowed.
        assertTrue(fast < 1.1 * plain && most <= 60, fast + " of " + plain + ", most " + most);
    }

    @Test
    void aPumpedCrudesPressuresAreTheBisectionsAtLessThanHalfItsTrials() {
        var model = FluidTestSupport.networkModel();
        int water = model.componentCount() - 1, fast = 0, plain = 0, cases = 0;
        for (var preset : FluidPresetCatalog.resolve(MaterialCatalog.bundled())) {
            if (!preset.id().endsWith("crude")) continue;
            for (double[] at : new double[][]{{310, 4e5, 0}, {393.15, 15e5, .5}, {393.15, 15e5, 0}, {600, 10e5, 0}}) {
                var moles = preset.moleFractions().clone();
                if (moles.length != model.componentCount()) continue;
                moles[water] += at[2];
                var s = model.flashTP(at[0], at[1], moles, () -> {});
                double[] x = PhaseLayout.totalAmounts(s);
                DoubleUnaryOperator trial = p -> {
                    try {
                        return ReleasePressure.vapourVolumeShare(model.equilibriumPH(s.temperature(), p, s.enthalpy(), x.clone(), () -> {}));
                    } catch (IllegalArgumentException refused) {
                        return Double.NaN;
                    }
                };
                if (FluidThermodynamics.holdsPhase(s, FluidThermodynamics.GAS)) continue;
                for (DoubleUnaryOperator share : new DoubleUnaryOperator[]{p -> 0, GasEntrainment::cleanShare}) {
                    var asked = same(preset.id() + " at " + at[0] + " K, " + at[1] + " Pa, water " + at[2], trial, share, 1, s.pressure(), 1e-6);
                    System.out.println("RELEASE_SEARCH " + preset.id() + " " + at[0] + " K " + at[1] + " Pa water " + at[2] + ": " + asked[0] + " for " + asked[1]);
                    fast += asked[0];
                    plain += asked[1];
                    cases++;
                }
            }
        }
        assertTrue(cases >= 6, cases + " cases");
        assertTrue(fast < .4 * plain, fast + " trials for the bisection's " + plain);
    }
}
