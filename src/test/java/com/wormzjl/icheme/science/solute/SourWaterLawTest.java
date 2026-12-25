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
        new Point(80, 5.11, 1.14, 0, 0, 0, 55805.63389904352, 11197.751634186163, 0, 8.636033739371552),
        new Point(80, 5.56, 5.3, 0, 0, 0, 8893.816356419758, 879442.5137063336, 0, 7.289738074155128),
        new Point(80, 9.24, 7.93, 0, 0, 0, 22795.234699708162, 738351.3095491299, 0, 7.532088136999471),
        new Point(100, 2.9, 0, 1.45, 0, 0, 26130.094957141217, 0, 354639.21347178257, 7.551761254616418),
        new Point(100, 3.71, 0, 1.14, 0, 0, 51426.758348717514, 0, 94067.44249824353, 7.926442295799844),
        new Point(100, 4.3, 0, 0.907, 0, 0, 72835.65163056923, 0, 37739.17577524046, 8.159000431220806),
        new Point(40, 0.05, 0.05, 0, 0, 0, 12.210375527835541, 5109.726067676128, 0, 7.80998427817794),
        new Point(110, 0.05, 0.05, 0, 0, 0, 419.6019500759955, 38017.4100286467, 0, 6.839448689864121),
        new Point(40, 0.3, 0.3, 0, 0, 0, 60.854036761616285, 25454.220688644305, 0, 7.810091920282641),
        new Point(110, 0.3, 0.3, 0, 0, 0, 2173.3336965399517, 196835.80025056688, 0, 6.839562662154218),
        new Point(40, 1, 1, 0, 0, 0, 172.41947980567036, 72113.96775323889, 0, 7.8101119855836165),
        new Point(110, 1, 1, 0, 0, 0, 6313.009980545177, 571720.6891849623, 0, 6.839582539967065),
        new Point(40, 1, 0.5, 0, 0, 0, 1626.8324530153595, 2550.3045043992697, 0, 9.023183057986987),
        new Point(40, 1, 0.5, 0, 0.1, 0, 1305.2396358596786, 3612.0828006456427, 0, 8.859998437724958),
        new Point(40, 1, 0.5, 0, 0.5, 0, 121.2257428490141, 50702.264952548045, 0, 7.650993132990866),
        new Point(40, 1, 0.5, 0, 0, 0.2, 2271.507369186287, 1099.0256102504009, 0, 9.389558363440328),
        new Point(110, 1, 0.5, 0, 0, 0, 17329.01973655374, 83116.53890897821, 0, 7.47758440822714),
        new Point(110, 1, 0.5, 0, 0.1, 0, 14359.100209135868, 111391.54102857532, 0, 7.330682296542626),
        new Point(110, 1, 0.5, 0, 0.5, 0, 4363.827324902883, 395196.6241465953, 0, 6.652925509012447),
        new Point(110, 1, 0.5, 0, 0, 0.2, 23397.56690274562, 38302.01074539762, 0, 7.82575626339254)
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
