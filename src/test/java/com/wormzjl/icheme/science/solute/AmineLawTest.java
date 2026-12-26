package com.wormzjl.icheme.science.solute;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.solute.AmineLaw.Amine;
import com.wormzjl.icheme.science.solute.AmineLaw.Interaction;
import com.wormzjl.icheme.science.solute.AmineLaw.Species;
import com.wormzjl.icheme.science.solute.AmineLaw.State;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * The amine equilibrium law (batch 2026-12-25-amine-absorption, J1) against its reference script
 * {@code tools/amine-absorption/dm-law.mjs}: the constants, 72 states, the balances, the order of the pressures, the
 * smoothness finite differences need, the edges and the bits of a repeated solve.
 */
final class AmineLawTest {
    private static final List<Amine> AMINES = List.of(AmineLaw.MEA, AmineLaw.DEA, AmineLaw.MDEA);

    /** One state of the script's {@code point} command: loadings in mol per mol of amine, its two fugacities (Pa) and its pH. */
    private record Point(Amine amine, double massFraction, double celsius, double carbonDioxide, double hydrogenSulfide,
                         double carbonDioxidePascal, double hydrogenSulfidePascal, double pH) {
        double total() { return molality(amine, massFraction); }
        State solve() { return solution(amine, celsius + 273.15, total(), carbonDioxide * total(), hydrogenSulfide * total()); }
    }

    private static final Point[] POINTS = {
            new Point(AmineLaw.MEA, 0.3, 40, 0.01, 0, 0.013301394, 0, 11.192582),
            new Point(AmineLaw.MEA, 0.3, 40, 0.1, 0, 1.3154244, 0, 10.233909),
            new Point(AmineLaw.MEA, 0.3, 40, 0.3, 0, 43.457836, 0, 9.479393),
            new Point(AmineLaw.MEA, 0.3, 40, 0.5, 0, 8442.4409, 0, 8.317769),
            new Point(AmineLaw.MEA, 0.3, 40, 0.8, 0, 2254761.0, 0, 6.897599),
            new Point(AmineLaw.MEA, 0.3, 40, 0, 0.01, 0, 2.3354896, 11.217654),
            new Point(AmineLaw.MEA, 0.3, 40, 0, 0.3, 0, 1930.6793, 9.657994),
            new Point(AmineLaw.MEA, 0.3, 40, 0, 0.8, 0, 75256.024, 8.565842),
            new Point(AmineLaw.MEA, 0.3, 40, 0.25, 0.25, 179.05799, 8226.1851, 8.998609),
            new Point(AmineLaw.MEA, 0.3, 120, 0.01, 0, 24.881123, 0, 9.528910),
            new Point(AmineLaw.MEA, 0.3, 120, 0.1, 0, 2225.6445, 0, 8.570375),
            new Point(AmineLaw.MEA, 0.3, 120, 0.3, 0, 60491.140, 0, 7.845383),
            new Point(AmineLaw.MEA, 0.3, 120, 0.5, 0, 1195407.6, 0, 7.158557),
            new Point(AmineLaw.MEA, 0.3, 120, 0.8, 0, 13325166, 0, 6.544660),
            new Point(AmineLaw.MEA, 0.3, 120, 0, 0.01, 0, 147.87483, 9.537003),
            new Point(AmineLaw.MEA, 0.3, 120, 0, 0.3, 0, 104621.14, 8.004594),
            new Point(AmineLaw.MEA, 0.3, 120, 0, 0.8, 0, 2037517.6, 7.143171),
            new Point(AmineLaw.MEA, 0.3, 120, 0.25, 0.25, 181322.58, 340092.40, 7.431802),
            new Point(AmineLaw.DEA, 0.3, 40, 0.01, 0, 0.46698902, 0, 10.525248),
            new Point(AmineLaw.DEA, 0.3, 40, 0.1, 0, 51.537050, 0, 9.566720),
            new Point(AmineLaw.DEA, 0.3, 40, 0.3, 0, 1297.3375, 0, 8.863193),
            new Point(AmineLaw.DEA, 0.3, 40, 0.5, 0, 20898.505, 0, 8.213585),
            new Point(AmineLaw.DEA, 0.3, 40, 0.8, 0, 636976.15, 0, 7.273589),
            new Point(AmineLaw.DEA, 0.3, 40, 0, 0.01, 0, 6.5801766, 10.591683),
            new Point(AmineLaw.DEA, 0.3, 40, 0, 0.3, 0, 5220.2730, 9.030587),
            new Point(AmineLaw.DEA, 0.3, 40, 0, 0.8, 0, 133535.10, 8.057370),
            new Point(AmineLaw.DEA, 0.3, 40, 0.25, 0.25, 3846.9897, 16720.062, 8.457132),
            new Point(AmineLaw.DEA, 0.3, 100, 0.01, 0, 34.623194, 0, 9.385610),
            new Point(AmineLaw.DEA, 0.3, 100, 0.1, 0, 3369.2309, 0, 8.404470),
            new Point(AmineLaw.DEA, 0.3, 100, 0.3, 0, 73199.626, 0, 7.716995),
            new Point(AmineLaw.DEA, 0.3, 100, 0.5, 0, 710622.88, 0, 7.174781),
            new Point(AmineLaw.DEA, 0.3, 100, 0.8, 0, 5667918.7, 0, 6.622489),
            new Point(AmineLaw.DEA, 0.3, 100, 0, 0.01, 0, 119.37729, 9.399648),
            new Point(AmineLaw.DEA, 0.3, 100, 0, 0.3, 0, 82615.965, 7.867116),
            new Point(AmineLaw.DEA, 0.3, 100, 0, 0.8, 0, 1210627.3, 7.082296),
            new Point(AmineLaw.DEA, 0.3, 100, 0.25, 0.25, 175524.64, 215825.02, 7.356696),
            new Point(AmineLaw.MDEA, 0.5, 40, 0.01, 0, 109.12355, 0, 9.738441),
            new Point(AmineLaw.MDEA, 0.5, 40, 0.1, 0, 5280.0739, 0, 8.897648),
            new Point(AmineLaw.MDEA, 0.5, 40, 0.3, 0, 20519.055, 0, 8.603990),
            new Point(AmineLaw.MDEA, 0.5, 40, 0.5, 0, 29922.715, 0, 8.508861),
            new Point(AmineLaw.MDEA, 0.5, 40, 0.8, 0, 47154.765, 0, 8.300419),
            new Point(AmineLaw.MDEA, 0.5, 40, 0, 0.01, 0, 29.568779, 9.740243),
            new Point(AmineLaw.MDEA, 0.5, 40, 0, 0.3, 0, 14525.284, 8.357046),
            new Point(AmineLaw.MDEA, 0.5, 40, 0, 0.8, 0, 177511.72, 7.692597),
            new Point(AmineLaw.MDEA, 0.5, 40, 0.25, 0.25, 24292.719, 13529.027, 8.303180),
            new Point(AmineLaw.MDEA, 0.5, 100, 0.01, 0, 3911.9900, 0, 8.657443),
            new Point(AmineLaw.MDEA, 0.5, 100, 0.1, 0, 176690.70, 0, 7.821590),
            new Point(AmineLaw.MDEA, 0.5, 100, 0.3, 0, 685677.44, 0, 7.525960),
            new Point(AmineLaw.MDEA, 0.5, 100, 0.5, 0, 1007327.5, 0, 7.430328),
            new Point(AmineLaw.MDEA, 0.5, 100, 0.8, 0, 1541045.2, 0, 7.237080),
            new Point(AmineLaw.MDEA, 0.5, 100, 0, 0.01, 0, 421.49016, 8.649192),
            new Point(AmineLaw.MDEA, 0.5, 100, 0, 0.3, 0, 181709.65, 7.289562),
            new Point(AmineLaw.MDEA, 0.5, 100, 0, 0.8, 0, 1527123.0, 6.749166),
            new Point(AmineLaw.MDEA, 0.5, 100, 0.25, 0.25, 796077.27, 167468.97, 7.234296),
            new Point(AmineLaw.MDEA, 0.234, 40, 0.01, 0, 12.553399, 0, 10.022443),
            new Point(AmineLaw.MDEA, 0.234, 40, 0.1, 0, 937.44133, 0, 9.158879),
            new Point(AmineLaw.MDEA, 0.234, 40, 0.3, 0, 6853.0550, 0, 8.700563),
            new Point(AmineLaw.MDEA, 0.234, 40, 0.5, 0, 18719.546, 0, 8.429567),
            new Point(AmineLaw.MDEA, 0.234, 40, 0.8, 0, 74185.853, 0, 7.964274),
            new Point(AmineLaw.MDEA, 0.234, 40, 0, 0.01, 0, 10.244776, 10.117678),
            new Point(AmineLaw.MDEA, 0.234, 40, 0, 0.3, 0, 6242.9765, 8.646258),
            new Point(AmineLaw.MDEA, 0.234, 40, 0, 0.8, 0, 92264.608, 7.845535),
            new Point(AmineLaw.MDEA, 0.234, 40, 0.25, 0.25, 10626.271, 8983.1689, 8.379766),
            new Point(AmineLaw.MDEA, 0.234, 100, 0.01, 0, 529.43897, 0, 9.004819),
            new Point(AmineLaw.MDEA, 0.234, 100, 0.1, 0, 33198.952, 0, 8.103912),
            new Point(AmineLaw.MDEA, 0.234, 100, 0.3, 0, 227341.23, 0, 7.645088),
            new Point(AmineLaw.MDEA, 0.234, 100, 0.5, 0, 590034.16, 0, 7.384574),
            new Point(AmineLaw.MDEA, 0.234, 100, 0.8, 0, 1864533.0, 0, 7.002103),
            new Point(AmineLaw.MDEA, 0.234, 100, 0, 0.01, 0, 150.43082, 9.019362),
            new Point(AmineLaw.MDEA, 0.234, 100, 0, 0.3, 0, 78741.962, 7.581269),
            new Point(AmineLaw.MDEA, 0.234, 100, 0, 0.8, 0, 734184.89, 6.940709),
            new Point(AmineLaw.MDEA, 0.234, 100, 0.25, 0.25, 329497.47, 104864.00, 7.337331)
    };

    /** The script's molality of an unloaded solution, mol of amine per kg of water. */
    private static double molality(Amine amine, double massFraction) {
        double molarMass = amine == AmineLaw.MEA ? .06108 : amine == AmineLaw.DEA ? .10514 : .11916;
        return massFraction / (1 - massFraction) / molarMass;
    }

    private static State solution(Amine amine, double kelvin, double total, double carbon, double sulfur) {
        State state = new State();
        AmineLaw.solve(amine, kelvin, total, carbon, sulfur, state);
        return state;
    }

    private static State salted(Amine amine, double kelvin, double total, double carbon, double sulfur, double strongAnion) {
        State state = new State();
        AmineLaw.solve(amine, kelvin, total, carbon, sulfur, strongAnion, state);
        return state;
    }

    private static void near(double expected, double actual, double relative, String what) {
        assertTrue(Math.abs(actual - expected) <= relative * Math.abs(expected), () -> what + ": expected " + expected + ", got " + actual);
    }

    private static double pK(AmineLaw.Constant constant) {
        return -Math.log(constant.at(298.15)) / Math.log(10);
    }

    @Test void theConstantsAreTheScripts() {
        assertEquals(9.496, pK(AmineLaw.MEA.acid()), 5e-4);
        assertEquals(8.879, pK(AmineLaw.DEA.acid()), 5e-4);
        assertEquals(8.524, pK(AmineLaw.MDEA.acid()), 5e-4);
        near(54924.78280002227, AmineLaw.MEA.carbamate().at(298.15), 1e-9, "carbamate, MEA");
        near(1641.0903921046656, AmineLaw.DEA.carbamate().at(298.15), 1e-9, "carbamate, DEA");
        assertNull(AmineLaw.MDEA.carbamate());
        constant(AmineLaw.CARBONIC, 4.3874567520428525e-7, 3.777592044116322e-7);
        constant(AmineLaw.BICARBONATE, 4.6195185305159296e-11, 7.535538054200583e-11);
        constant(AmineLaw.SULFIDE, 9.981949643605015e-8, 2.490935349147879e-7);
        constant(AmineLaw.HENRY_CARBON_DIOXIDE, 3041269.9430793053, 9721557.540335009);
        constant(AmineLaw.HENRY_HYDROGEN_SULFIDE, 963502.7382393583, 2747935.0805600993);
        constant(AmineLaw.WATER, 1.0038384159054444e-14, 5.595572680831907e-13);
    }

    private static void constant(AmineLaw.Constant constant, double at25, double at100) {
        near(at25, constant.at(298.15), 1e-9, constant + " at 25 C");
        near(at100, constant.at(373.15), 1e-9, constant + " at 100 C");
    }

    @Test void theStatesAreTheScripts() {
        double worst = 0;
        int evaluations = 0, passes = 0;
        for (Point point : POINTS) {
            State state = point.solve();
            assertTrue(state.converged, point.toString());
            assertFalse(state.outsideRange);
            near(point.carbonDioxidePascal, state.carbonDioxidePascal, 2e-3, "carbon dioxide at " + point);
            near(point.hydrogenSulfidePascal, state.hydrogenSulfidePascal, 2e-3, "hydrogen sulfide at " + point);
            near(point.pH, state.pH, 2e-3, "pH at " + point);
            if (point.carbonDioxide > 0) worst = Math.max(worst, Math.abs(state.carbonDioxidePascal / point.carbonDioxidePascal - 1));
            if (point.hydrogenSulfide > 0) worst = Math.max(worst, Math.abs(state.hydrogenSulfidePascal / point.hydrogenSulfidePascal - 1));
            evaluations = Math.max(evaluations, state.evaluations);
            passes = Math.max(passes, state.passes);
        }
        System.out.printf(Locale.ROOT, "AMINE_LAW worst fugacity difference from the script %.2e, at most %d evaluations in %d passes%n", worst, evaluations, passes);
        assertTrue(evaluations <= 100, "evaluations: " + evaluations);
    }

    @Test void theBalancesClose() {
        for (Point point : POINTS) balances(point.solve(), point.total(), point.carbonDioxide * point.total(), point.hydrogenSulfide * point.total(), 0, point.toString());
    }

    private static void balances(State s, double amine, double carbon, double sulfur, double strongAnion, String what) {
        near(amine, s.molality(Species.AMINE) + s.molality(Species.PROTONATED_AMINE) + s.molality(Species.CARBAMATE), 1e-12, "amine at " + what);
        near(carbon, s.molality(Species.CARBON_DIOXIDE) + s.molality(Species.BICARBONATE) + s.molality(Species.CARBONATE) + s.molality(Species.CARBAMATE), 1e-12, "carbon at " + what);
        near(sulfur, s.molality(Species.HYDROGEN_SULFIDE) + s.molality(Species.BISULFIDE), 1e-12, "sulfur at " + what);
        double cations = 0, anions = strongAnion;
        for (Species species : Species.values()) {
            double charge = species.charge() * s.molality(species);
            if (charge > 0) cations += charge; else anions -= charge;
        }
        near(cations, anions, 1e-12, "charge at " + what);
    }

    @Test void aPressureRisesWithItsLoadingTheTemperatureAndTheOtherGas() {
        double[] loadings = {.001, .01, .05, .1, .2, .3, .4, .5, .6, .7, .8, .9, 1, 1.1};
        for (Amine amine : AMINES) {
            double total = molality(amine, amine == AmineLaw.MDEA ? .5 : .3);
            for (double celsius : new double[]{25, 40, 80, 120}) {
                double kelvin = celsius + 273.15, carbon = 0, sulfur = 0;
                for (double loading : loadings) {
                    String at = amine.id() + " at " + celsius + " C, loading " + loading;
                    State c = solution(amine, kelvin, total, loading * total, 0), s = solution(amine, kelvin, total, 0, loading * total);
                    assertTrue(c.carbonDioxidePascal > carbon, "carbon dioxide over loading, " + at);
                    assertTrue(s.hydrogenSulfidePascal > sulfur, "hydrogen sulfide over loading, " + at);
                    carbon = c.carbonDioxidePascal; sulfur = s.hydrogenSulfidePascal;
                    assertTrue(solution(amine, kelvin + 10, total, loading * total, 0).carbonDioxidePascal > carbon, "carbon dioxide over temperature, " + at);
                    assertTrue(solution(amine, kelvin + 10, total, 0, loading * total).hydrogenSulfidePascal > sulfur, "hydrogen sulfide over temperature, " + at);
                    assertTrue(solution(amine, kelvin, total, loading * total, .1 * total).carbonDioxidePascal > carbon, "carbon dioxide with hydrogen sulfide, " + at);
                }
            }
        }
    }

    /** The script's {@code point} at 120 C with {@code --strong}: 30 wt% MEA at a CO2 loading of 0.15, 45 wt% MDEA at an H2S loading of 0.01. */
    @Test void aStrongAcidsAnionRaisesTheFugacitiesAsInTheScript() {
        double[] anion = {0, .1, .3, .6}, carbonDioxide = {6056.2499, 6788.0883, 8410.8172, 11329.057}, hydrogenSulfide = {921.65247, 1852.4592, 3331.3280, 5181.0830};
        double mea = molality(AmineLaw.MEA, .3), mdea = molality(AmineLaw.MDEA, .45);
        for (int i = 0; i < anion.length; i++) {
            near(carbonDioxide[i], salted(AmineLaw.MEA, 393.15, mea, .15 * mea, 0, anion[i]).carbonDioxidePascal, 2e-3, "MEA with " + anion[i]);
            near(hydrogenSulfide[i], salted(AmineLaw.MDEA, 393.15, mdea, 0, .01 * mdea, anion[i]).hydrogenSulfidePascal, 2e-3, "MDEA with " + anion[i]);
        }
    }

    /** Up to twice the amine; at an anion equal to the amine the free charge is a small difference of the two. */
    @Test void aStrongAcidsAnionKeepsTheBalancesAndTheOrder() {
        for (Amine amine : AMINES) for (double kelvin : new double[]{313.15, 393.15}) for (double loading : new double[]{.01, .3, .9}) {
            double total = molality(amine, .3), carbon = 0, sulfur = 0;
            for (double share : new double[]{0, 1e-6, .01, .1, .5, .9, 1, 1.1, 2}) {
                State state = salted(amine, kelvin, total, loading * total, .1 * total, share * total);
                String what = amine.id() + " " + kelvin + " K, loading " + loading + ", anion per amine " + share;
                assertTrue(state.converged, what);
                balances(state, total, loading * total, .1 * total, share * total, what);
                assertTrue(state.carbonDioxidePascal > carbon && state.hydrogenSulfidePascal > sulfur, what);
                carbon = state.carbonDioxidePascal; sulfur = state.hydrogenSulfidePascal;
                if (share > 1) assertTrue(state.pH < 7, what + ": pH " + state.pH);
            }
        }
    }

    @Test void upToTheCapTheInteractionsAreThePublishedOnes() {
        for (Amine amine : AMINES) {
            double cap = amine.interactionCapMolality();
            Amine open = new Amine(amine.id(), amine.revision(), amine.acid(), amine.carbamate(), amine.protonatedSize(), amine.carbamateSize(),
                    Double.POSITIVE_INFINITY, amine.interactions());
            for (double kelvin : new double[]{313.15, 393.15}) for (double loading : new double[]{.01, .5, 1}) {
                for (double total : new double[]{cap, Math.nextDown(cap), .999 * cap}) {
                    State state = solution(amine, kelvin, total, loading * total, .1 * total);
                    assertFalse(state.outsideRange);
                    assertArrayEquals(bits(solution(open, kelvin, total, loading * total, .1 * total)), bits(state), amine.id() + " at " + total);
                }
                double above = cap * (1 + 1e-9), below = cap * (1 - 1e-9);
                State high = solution(amine, kelvin, above, loading * above, .1 * above), low = solution(amine, kelvin, below, loading * below, .1 * below);
                assertTrue(high.outsideRange);
                near(low.carbonDioxidePascal, high.carbonDioxidePascal, 1e-6, "carbon dioxide across the cap, " + amine.id());
                near(low.hydrogenSulfidePascal, high.hydrogenSulfidePascal, 1e-6, "hydrogen sulfide across the cap, " + amine.id());
            }
        }
    }

    /** Without the cap the carbon dioxide fugacity over MDEA falls with loading from 56 wt% up (at 60 wt% from a loading of 0.38). */
    @Test void aboveTheCapThePressuresStillRiseWithLoading() {
        rises(AmineLaw.MDEA, .56, .6, .7);
        rises(AmineLaw.MEA, .4, .5);
        rises(AmineLaw.DEA, .5, .6);
    }

    private static void rises(Amine amine, double... massFractions) {
        for (double fraction : massFractions) for (double celsius : new double[]{25, 40, 80, 120}) {
            double total = molality(amine, fraction), carbon = 0, sulfur = 0;
            for (int i = 0; i <= 24; i++) {
                double loading = i == 24 ? 1.2 : .01 + .05 * i;
                State c = solution(amine, celsius + 273.15, total, loading * total, 0), s = solution(amine, celsius + 273.15, total, 0, loading * total);
                String what = amine.id() + " " + fraction + " at " + celsius + " C, loading " + loading;
                assertTrue(c.converged && s.converged && c.outsideRange, what);
                assertTrue(c.carbonDioxidePascal > carbon, "carbon dioxide, " + what);
                assertTrue(s.hydrogenSulfidePascal > sulfur, "hydrogen sulfide, " + what);
                carbon = c.carbonDioxidePascal; sulfur = s.hydrogenSulfidePascal;
            }
        }
    }

    /** The column takes its derivatives by differences at relative steps of 1e-6. */
    @Test void theFugacitiesAreSmoothAtTheColumnsSteps() {
        double mea = molality(AmineLaw.MEA, .3), dea = molality(AmineLaw.DEA, .3), mdea = molality(AmineLaw.MDEA, .5);
        smooth(AmineLaw.MEA, 313.15, mea, .25 * mea, .25 * mea);
        smooth(AmineLaw.DEA, 373.15, dea, .01 * dea, .01 * dea);
        smooth(AmineLaw.MDEA, 373.15, mdea, .8 * mdea, .1 * mdea);
    }

    private static void smooth(Amine amine, double... inputs) {
        for (int input = 0; input < inputs.length; input++) for (int gas = 0; gas < 2; gas++) {
            double fine = slope(amine, inputs, input, gas, 1e-6), coarse = slope(amine, inputs, input, gas, 1e-5);
            near(coarse, fine, 1e-5, amine.id() + ", input " + input + ", gas " + gas);
        }
    }

    private static double slope(Amine amine, double[] inputs, int input, int gas, double step) {
        double[] up = inputs.clone(), down = inputs.clone();
        up[input] *= 1 + step;
        down[input] *= 1 - step;
        State high = solution(amine, up[0], up[1], up[2], up[3]), low = solution(amine, down[0], down[1], down[2], down[3]);
        double ratio = gas == 0 ? high.carbonDioxidePascal / low.carbonDioxidePascal : high.hydrogenSulfidePascal / low.hydrogenSulfidePascal;
        return Math.log(ratio) / Math.log(up[input] / down[input]);
    }

    @Test void theEdgesAreFiniteAndBalanced() {
        double[] gases = {0, 1e-12, 1e-6, .01, 3};
        for (Amine amine : AMINES) for (double kelvin : new double[]{273.15, 313.15, 423.15}) {
            for (double total : new double[]{0, 1e-12, 1e-6, 1, 4}) for (double carbon : gases) for (double sulfur : gases) {
                State state = solution(amine, kelvin, total, carbon, sulfur);
                String what = amine.id() + " " + kelvin + " K, " + total + ", " + carbon + ", " + sulfur;
                assertTrue(state.converged, what);
                assertFalse(state.outsideRange, what);
                assertTrue(Double.isFinite(state.pH) && Double.isFinite(state.waterActivity) && Double.isFinite(state.ionicStrength), what);
                for (Species species : Species.values())
                    assertTrue(state.molality(species) >= 0 && Double.isFinite(state.molality(species)) && state.activity(species) > 0 && Double.isFinite(state.activity(species)), what);
                assertEquals(carbon > 0, state.carbonDioxidePascal > 0, what);
                assertEquals(sulfur > 0, state.hydrogenSulfidePascal > 0, what);
                balances(state, total, carbon, sulfur, 0, what);
            }
        }
        State lean = solution(AmineLaw.MEA, 298.15, molality(AmineLaw.MEA, .3), 0, 0);
        assertEquals(0, lean.carbonDioxidePascal);
        assertEquals(0, lean.hydrogenSulfidePascal);
        assertTrue(lean.pH > 11.5 && lean.pH < 13, "a lean amine's pH: " + lean.pH);
        assertEquals(7, solution(AmineLaw.MEA, 298.15, 0, 0, 0).pH, .01, "pure water's pH");
    }

    @Test void outsideItsTemperaturesTheLawExtrapolates() {
        for (Amine amine : AMINES) for (double kelvin : new double[]{250, 273.1, 423.2, 473.15, 600}) {
            State state = solution(amine, kelvin, 4, 1, .5);
            assertTrue(state.outsideRange && state.converged, amine.id() + " at " + kelvin + " K");
            assertTrue(state.carbonDioxidePascal > 0 && Double.isFinite(state.carbonDioxidePascal));
            assertTrue(state.hydrogenSulfidePascal > 0 && Double.isFinite(state.hydrogenSulfidePascal));
        }
        // Far past water's critical point no number is promised, only that nothing is thrown.
        for (double kelvin : new double[]{1, 50, 1000, 1e5}) assertTrue(solution(AmineLaw.MEA, kelvin, 4, 1, .5).outsideRange);
    }

    @Test void aWrongInputIsRefused() {
        for (double wrong : new double[]{-1e-9, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> solution(AmineLaw.MEA, wrong, 1, 1, 1));
            assertThrows(IllegalArgumentException.class, () -> solution(AmineLaw.MEA, 300, wrong, 1, 1));
            assertThrows(IllegalArgumentException.class, () -> solution(AmineLaw.MEA, 300, 1, wrong, 1));
            assertThrows(IllegalArgumentException.class, () -> solution(AmineLaw.MEA, 300, 1, 1, wrong));
            assertThrows(IllegalArgumentException.class, () -> salted(AmineLaw.MEA, 300, 1, 1, 1, wrong));
        }
        var twice = List.of(new Interaction(Species.AMINE, Species.BISULFIDE, .1), new Interaction(Species.BISULFIDE, Species.AMINE, .2));
        assertThrows(IllegalArgumentException.class, () -> new Amine("x", "r", AmineLaw.MEA.acid(), null, 4, 4, 1, twice));
    }

    /** MDEA's interactions times -2 make the undamped passes diverge, times -5 the damped ones too. */
    @Test void passesThatDoNotConvergeAreDampedAndThenReported() {
        double total = 8.4;
        State damped = solution(scaled(-2), 313.15, total, .3 * total, .3 * total);
        assertTrue(damped.converged && damped.passes > AmineLaw.CHECK, "passes: " + damped.passes);
        balances(damped, total, .3 * total, .3 * total, 0, "the damped state");
        State open = solution(scaled(-5), 313.15, total, .8 * total, 0);
        assertFalse(open.converged);
        assertEquals(AmineLaw.PASSES, open.passes);
    }

    private static Amine scaled(double factor) {
        Amine base = AmineLaw.MDEA;
        return new Amine("scaled", "test", base.acid(), base.carbamate(), base.protonatedSize(), base.carbamateSize(), Double.POSITIVE_INFINITY,
                base.interactions().stream().map(pair -> new Interaction(pair.first(), pair.second(), factor * pair.beta())).toList());
    }

    @Test void aSolveHoldsNoMemoryOfTheOneBefore() {
        Point point = POINTS[44];
        double total = point.total();
        State first = point.solve(), used = new State();
        AmineLaw.solve(AmineLaw.MEA, 400, 1, .9, 2, used);
        for (int repeat = 0; repeat < 2; repeat++) {
            AmineLaw.solve(point.amine, point.celsius + 273.15, total, point.carbonDioxide * total, point.hydrogenSulfide * total, used);
            assertArrayEquals(bits(first), bits(used));
        }
    }

    private static long[] bits(State state) {
        double[] values = new double[25];
        for (int i = 0; i < 10; i++) { values[i] = state.molality[i]; values[10 + i] = state.activity[i]; }
        values[20] = state.waterActivity; values[21] = state.ionicStrength; values[22] = state.pH;
        values[23] = state.carbonDioxidePascal; values[24] = state.hydrogenSulfidePascal;
        long[] bits = new long[27];
        for (int i = 0; i < 25; i++) bits[i] = Double.doubleToRawLongBits(values[i]);
        bits[25] = state.evaluations; bits[26] = state.passes;
        return bits;
    }
}
