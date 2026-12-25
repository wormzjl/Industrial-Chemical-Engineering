package com.wormzjl.icheme.science.solute;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.solute.SourWaterLaw.Species;
import com.wormzjl.icheme.science.solute.SourWaterLaw.State;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * The sour water law (batch 2026-12-25-amine-absorption, J2) against its reference script
 * {@code tools/amine-absorption/sour-water-law.mjs}, form {@code bromley}: the constants, Edwards' six measured points, six
 * states at a refinery's strength and eight with and without strong ions, the balances, the order of the pressures, the
 * smoothness finite differences need, the edges and the bits of a repeated solve.
 */
final class SourWaterLawTest {
    /** One state of the script's {@code point} command: totals and strong ions in mol/kg, its three fugacities (Pa) and its pH. */
    private record Point(double celsius, double ammonia, double hydrogenSulfide, double carbonDioxide, double anion, double cation,
                         double ammoniaPascal, double hydrogenSulfidePascal, double carbonDioxidePascal, double pH) {
        State solve() { return solution(celsius + 273.15, ammonia, hydrogenSulfide, carbonDioxide, anion, cation); }
    }

    /** Edwards' points (0 to 5), a refinery's strength (6 to 11), then per temperature: no strong ion, anion 0.1, anion 0.5, cation 0.2. */
    private static final Point[] POINTS = {
        new Point(80, 5.11, 1.14, 0, 0, 0, 55808.65415329152, 11684.70389503365, 0, 8.626803637428731),
        new Point(80, 5.56, 5.3, 0, 0, 0, 8952.997450551546, 889368.312612195, 0, 7.288741133314402),
        new Point(80, 9.24, 7.93, 0, 0, 0, 22842.867967650047, 746340.0351524086, 0, 7.5302045793301176),
        new Point(100, 2.9, 0, 1.45, 0, 0, 26181.033748555554, 0, 367702.71018195216, 7.544577920692007),
        new Point(100, 3.71, 0, 1.14, 0, 0, 51460.96260111102, 0, 98095.49112988896, 7.918089780143616),
        new Point(100, 4.3, 0, 0.907, 0, 0, 72862.00588228797, 0, 39478.56768259981, 8.150164683823538),
        new Point(40, 0.05, 0.05, 0, 0, 0, 12.27401956466328, 5136.3260605466385, 0, 7.809985745147722),
        new Point(110, 0.05, 0.05, 0, 0, 0, 421.07340737092727, 38150.57243491293, 0, 6.839449713341831),
        new Point(40, 0.3, 0.3, 0, 0, 0, 61.968713001627556, 25920.329626637, 0, 7.810093143443979),
        new Point(110, 0.3, 0.3, 0, 0, 0, 2204.3063138458115, 199640.1977703646, 0, 6.839563578945421),
        new Point(40, 1, 1, 0, 0, 0, 176.13234831613985, 73666.6684395989, 0, 7.810112580012243),
        new Point(110, 1, 1, 0, 0, 0, 6433.675397726391, 582647.2578499005, 0, 6.839583022384173),
        new Point(40, 1, 0.5, 0, 0, 0, 1627.1177014246543, 2666.657555039355, 0, 9.013534466915056),
        new Point(40, 1, 0.5, 0, 0.1, 0, 1305.644070977356, 3779.120585710569, 0, 8.85024073962516),
        new Point(40, 1, 0.5, 0, 0.5, 0, 123.81263320926651, 51784.08770007105, 0, 7.650798912784855),
        new Point(40, 1, 0.5, 0, 0, 0.2, 2271.6443322860964, 1149.4395940206473, 0, 9.379846764538716),
        new Point(110, 1, 0.5, 0, 0, 0, 17365.18833249457, 86387.32027659523, 0, 7.469656550768203),
        new Point(110, 1, 0.5, 0, 0.1, 0, 14406.165292702206, 115650.34038429035, 0, 7.323126021720284),
        new Point(110, 1, 0.5, 0, 0.5, 0, 4444.367315296615, 402489.72264690726, 0, 6.652084931470953),
        new Point(110, 1, 0.5, 0, 0, 0.2, 23415.58350734147, 39922.917392420866, 0, 7.8170952292892535)
    };

    /** The inputs are kelvin, ammonia, hydrogen sulfide, carbon dioxide and, where given, the strong anion and cation. */
    private static State solution(double... in) {
        State state = new State();
        if (in.length == 4) SourWaterLaw.solve(in[0], in[1], in[2], in[3], state);
        else SourWaterLaw.solve(in[0], in[1], in[2], in[3], in[4], in[5], state);
        return state;
    }

    private static double[] fugacities(State state) {
        return new double[]{state.ammoniaPascal, state.hydrogenSulfidePascal, state.carbonDioxidePascal};
    }

    private static void near(double expected, double actual, double relative, String what) {
        assertTrue(Math.abs(actual - expected) <= relative * Math.abs(expected), () -> what + ": expected " + expected + ", got " + actual);
    }

    @Test void theConstantsAreTheScripts() {
        constant(SourWaterLaw.WATER, 1, 1.0038384159054444e-14, 5.595572680831907e-13);
        constant(SourWaterLaw.CARBONIC, 1, 4.376591249184482e-7, 3.95393515917158e-7);
        constant(SourWaterLaw.BICARBONATE, 1, 4.654120749059621e-11, 7.076362157358993e-11);
        constant(SourWaterLaw.SULFIDE, 1, 9.924920255556368e-8, 3.406259849867953e-7);
        constant(SourWaterLaw.BASE, 1, 1.761876786187435e-5, 1.4502726997705284e-5);
        constant(SourWaterLaw.CARBAMATE, 1, 3.085296184139022, .4367796649264235);
        constant(SourWaterLaw.HENRY_AMMONIA, 101325, 1665.1389815667567, 25261.9745370306);
        constant(SourWaterLaw.HENRY_CARBON_DIOXIDE, 101325, 2904491.2062106454, 9867795.115147842);
        constant(SourWaterLaw.HENRY_HYDROGEN_SULFIDE, 101325, 986798.6924422786, 2784123.5184956277);
    }

    private static void constant(SourWaterLaw.Constant constant, double scale, double at25, double at100) {
        near(at25, constant.at(298.15) * scale, 1e-12, constant + " at 25 C");
        near(at100, constant.at(373.15) * scale, 1e-12, constant + " at 100 C");
    }

    @Test void theStatesAreTheScripts() {
        double worst = 0;
        int evaluations = 0, passes = 0;
        for (Point point : POINTS) {
            State state = point.solve();
            assertTrue(state.converged, point.toString());
            assertFalse(state.outsideRange);
            double[] expected = {point.ammoniaPascal, point.hydrogenSulfidePascal, point.carbonDioxidePascal}, actual = fugacities(state);
            for (int gas = 0; gas < 3; gas++) {
                near(expected[gas], actual[gas], 1e-9, "gas " + gas + " at " + point);
                if (expected[gas] > 0) worst = Math.max(worst, Math.abs(actual[gas] / expected[gas] - 1));
            }
            near(point.pH, state.pH, 1e-9, "pH at " + point);
            evaluations = Math.max(evaluations, state.evaluations);
            passes = Math.max(passes, state.passes);
        }
        System.out.printf(Locale.ROOT, "SOUR_WATER_LAW worst fugacity difference from the script %.2e, at most %d evaluations in %d passes%n", worst, evaluations, passes);
        assertTrue(evaluations <= 100, "evaluations: " + evaluations);
    }

    @Test void aStrongAnionDrivesTheSulfideOutAndAStrongCationTheAmmonia() {
        for (int base : new int[]{12, 16}) {
            State none = POINTS[base].solve(), little = POINTS[base + 1].solve(), much = POINTS[base + 2].solve(), cation = POINTS[base + 3].solve();
            assertTrue(none.hydrogenSulfidePascal < little.hydrogenSulfidePascal && little.hydrogenSulfidePascal < much.hydrogenSulfidePascal);
            assertTrue(none.ammoniaPascal > little.ammoniaPascal && little.ammoniaPascal > much.ammoniaPascal);
            assertTrue(cation.hydrogenSulfidePascal < none.hydrogenSulfidePascal && cation.ammoniaPascal > none.ammoniaPascal);
        }
    }

    @Test void theBalancesClose() {
        for (Point p : POINTS) balances(p.solve(), p.ammonia, p.hydrogenSulfide, p.carbonDioxide, p.anion, p.cation, p.toString());
    }

    private static void balances(State s, double nitrogen, double sulfur, double carbon, double anion, double cation, String what) {
        near(nitrogen, s.molality(Species.AMMONIA) + s.molality(Species.AMMONIUM) + s.molality(Species.CARBAMATE), 1e-12, "nitrogen at " + what);
        near(sulfur, s.molality(Species.HYDROGEN_SULFIDE) + s.molality(Species.BISULFIDE), 1e-12, "sulfur at " + what);
        near(carbon, s.molality(Species.CARBON_DIOXIDE) + s.molality(Species.BICARBONATE) + s.molality(Species.CARBONATE) + s.molality(Species.CARBAMATE), 1e-12, "carbon at " + what);
        double cations = cation, anions = anion;
        for (Species species : Species.values()) {
            double charge = species.charge() * s.molality(species);
            if (charge > 0) cations += charge; else anions -= charge;
        }
        near(cations, anions, 1e-12, "charge at " + what);
    }

    @Test void aPressureRisesWithItsTotalAndTheTemperatureAndAmmoniaHoldsTheSulfide() {
        double[] totals = {.001, .01, .05, .1, .3, .5, 1, 2, 4, 6, 9};
        for (double celsius : new double[]{25, 40, 80, 110, 140}) for (double other : new double[]{.05, .3, 1, 3}) for (double third : new double[]{0, .05, 1}) {
            double kelvin = celsius + 273.15;
            double[] last = new double[3];
            for (double total : totals) {
                double[][] in = {{kelvin, total, other, third}, {kelvin, other, total, third}, {kelvin, other, third, total}};
                for (int gas = 0; gas < 3; gas++) {
                    String what = "gas " + gas + " at " + celsius + " C, " + total + ", " + other + ", " + third;
                    double value = fugacities(solution(in[gas]))[gas];
                    assertTrue(value > last[gas], "over its total, " + what);
                    last[gas] = value;
                    double[] hot = in[gas].clone();
                    hot[0] += 10;
                    assertTrue(fugacities(solution(hot))[gas] > value, "over the temperature, " + what);
                }
                assertTrue(solution(kelvin, 1.2 * other, total, third).hydrogenSulfidePascal < last[1], "hydrogen sulfide with more ammonia at " + celsius + " C, " + total);
            }
        }
    }

    /** The column takes its derivatives by differences at relative steps of 1e-6. */
    @Test void theFugacitiesAreSmoothAtTheColumnsSteps() {
        for (double[] inputs : new double[][]{{313.15, .3, .3, .01}, {383.15, 1, 1, .05}, {353.15, 5.11, 1.14, .2}})
            for (int input = 0; input < 4; input++) for (int gas = 0; gas < 3; gas++)
                near(slope(inputs, input, gas, 1e-5), slope(inputs, input, gas, 1e-6), 1e-5, inputs[0] + " K, input " + input + ", gas " + gas);
    }

    private static double slope(double[] inputs, int input, int gas, double step) {
        double[] up = inputs.clone(), down = inputs.clone();
        up[input] *= 1 + step;
        down[input] *= 1 - step;
        return Math.log(fugacities(solution(up))[gas] / fugacities(solution(down))[gas]) / Math.log(up[input] / down[input]);
    }

    /** Totals from 0 to 5 mol/kg with strong ions beside and equal to them: at an equality the free charge is a small difference. */
    @Test void theEdgesAreFiniteAndBalanced() {
        double[] totals = {0, 1e-12, 1e-6, .3, 5}, strong = {0, 1e-6, .3, 6};
        for (double kelvin : new double[]{273.15, 313.15, 423.15}) for (double n : totals) for (double s : totals) for (double c : totals)
            for (double anion : strong) for (double cation : strong) {
                State state = solution(kelvin, n, s, c, anion, cation);
                String what = kelvin + " K, " + n + ", " + s + ", " + c + ", anion " + anion + ", cation " + cation;
                assertTrue(state.converged && !state.outsideRange, what);
                assertTrue(state.evaluations <= 100, what);
                assertTrue(Double.isFinite(state.pH) && Double.isFinite(state.waterActivity) && Double.isFinite(state.ionicStrength), what);
                for (Species species : Species.values())
                    assertTrue(state.molality(species) >= 0 && Double.isFinite(state.molality(species)) && state.activity(species) > 0 && state.activity(species) <= 1, what);
                assertEquals(n > 0, state.ammoniaPascal > 0, what);
                assertEquals(s > 0, state.hydrogenSulfidePascal > 0, what);
                assertEquals(c > 0, state.carbonDioxidePascal > 0, what);
                balances(state, n, s, c, anion, cation, what);
            }
        near(-Math.log10(SourWaterLaw.WATER.at(298.15)) / 2, solution(298.15, 0, 0, 0).pH, 1e-12, "pure water's pH");
        assertTrue(solution(313.15, .3, .1, 0, 1, 0).pH < 1, "more anion than ammonia is acid water");
    }

    @Test void outsideItsTemperaturesTheLawExtrapolates() {
        for (double kelvin : new double[]{200, 273.1, 423.2, 473.15, 600}) {
            State state = solution(kelvin, 1, .5, .2);
            assertTrue(state.outsideRange && state.converged, kelvin + " K");
            for (double fugacity : fugacities(state)) assertTrue(fugacity > 0 && Double.isFinite(fugacity), kelvin + " K");
        }
        // Far past water's critical point no number is promised, only that nothing is thrown.
        for (double kelvin : new double[]{1, 50, 1000, 1e5}) assertTrue(solution(kelvin, 1, .5, .2).outsideRange);
    }

    @Test void aWrongInputIsRefused() {
        for (double wrong : new double[]{-1e-9, Double.NaN, Double.POSITIVE_INFINITY}) for (int input = 0; input < 6; input++) {
            double[] in = {300, 1, 1, 1, 1, 1};
            in[input] = wrong;
            assertThrows(IllegalArgumentException.class, () -> solution(in));
        }
    }

    @Test void aSolveHoldsNoMemoryOfTheOneBefore() {
        Point p = POINTS[13];
        State first = p.solve(), used = new State();
        SourWaterLaw.solve(400, 5, .1, 2, used);
        for (int repeat = 0; repeat < 2; repeat++) {
            SourWaterLaw.solve(p.celsius + 273.15, p.ammonia, p.hydrogenSulfide, p.carbonDioxide, p.anion, p.cation, used);
            assertArrayEquals(bits(first), bits(used));
        }
    }

    private static long[] bits(State state) {
        long[] bits = new long[28];
        for (int i = 0; i < 10; i++) {
            bits[i] = Double.doubleToRawLongBits(state.molality[i]);
            bits[10 + i] = Double.doubleToRawLongBits(state.activity[i]);
        }
        double[] fugacities = fugacities(state);
        for (int gas = 0; gas < 3; gas++) bits[20 + gas] = Double.doubleToRawLongBits(fugacities[gas]);
        bits[23] = Double.doubleToRawLongBits(state.waterActivity);
        bits[24] = Double.doubleToRawLongBits(state.ionicStrength);
        bits[25] = Double.doubleToRawLongBits(state.pH);
        bits[26] = state.evaluations;
        bits[27] = state.passes;
        return bits;
    }
}
