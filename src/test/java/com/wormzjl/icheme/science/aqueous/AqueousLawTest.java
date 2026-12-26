package com.wormzjl.icheme.science.aqueous;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.solute.AmineLaw;
import com.wormzjl.icheme.science.solute.SourWaterLaw;
import com.wormzjl.icheme.science.solute.Speciation;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * The one water chemistry (batch 2026-12-25-amine-absorption, A1) against the laws it takes the place of and its reference
 * script {@code tools/amine-absorption/aqueous-law.mjs}.
 */
final class AqueousLawTest {
    /** Every master, in the order of the totals below; the bound compounds are listed too, as an island's list has them. */
    private static final List<String> COMPOUNDS = List.of("Monoethanolamine", "Diethanolamine", "Methyldiethanolamine", "Ammonia", "CarbonDioxide",
            "HydrogenSulfide", "HydrogenChloride", "MonoethanolamineCarbonDioxide", "MonoethanolamineHydrogenSulfide", "Water");
    private static final int MEA = 0, DEA = 1, MDEA = 2, NH3 = 3, CO2 = 4, H2S = 5, HCL = 6, MASTERS = 7;
    private static final AqueousPlan PLAN = AqueousPlan.of(AqueousPlanTest.RECORDS, COMPOUNDS, AqueousPlanTest.TAGS);

    private static AqueousState solve(AqueousPlan plan, double kelvin, double[] totals, double[] capacities, double anion, double cation) {
        var state = new AqueousState();
        AqueousLaw.solve(plan, kelvin, totals, capacities, anion, cation, state);
        return state;
    }

    private static double[] totals(double mea, double dea, double mdea, double ammonia, double carbon, double sulfide) {
        return new double[] {mea, dea, mdea, ammonia, carbon, sulfide, 0};
    }

    private static double held(AqueousState state, String species) { return state.molality(PLAN.speciesOf(species)); }

    private static double apart(double expected, double actual) {
        return expected == actual ? 0 : Math.abs(actual - expected) / Math.abs(expected);
    }

    private static void near(double expected, double actual, double relative, String what) {
        assertTrue(apart(expected, actual) <= relative, () -> what + ": expected " + expected + ", got " + actual);
    }

    // ---- 1. One amine alone is the amine law.

    /** The 72 states of {@code AmineLawTest}, from a list that names every other base too: each species and both pressures. */
    @Test void oneAmineAloneIsTheAmineLaw() {
        double[][] loadings = {{.01, 0}, {.1, 0}, {.3, 0}, {.5, 0}, {.8, 0}, {0, .01}, {0, .3}, {0, .8}, {.25, .25}};
        double worst = 0; int states = 0, evaluations = 0, amineEvaluations = 0, most = 0;
        for (double[] solution : new double[][] {{MEA, .3, 40}, {MEA, .3, 120}, {DEA, .3, 40}, {DEA, .3, 100}, {MDEA, .5, 40}, {MDEA, .5, 100}, {MDEA, .234, 40}, {MDEA, .234, 100}}) {
            int amine = (int) solution[0];
            var law = List.of(AmineLaw.MEA, AmineLaw.DEA, AmineLaw.MDEA).get(amine);
            String id = List.of("monoethanolamine", "diethanolamine", "methyldiethanolamine").get(amine);
            double kelvin = solution[2] + 273.15, total = solution[1] / (1 - solution[1]) / new double[] {.06108, .10514, .11916}[amine];
            for (double[] loading : loadings) {
                double[] totals = new double[MASTERS];
                totals[amine] = total; totals[CO2] = loading[0] * total; totals[H2S] = loading[1] * total;
                var old = new AmineLaw.State();
                AmineLaw.solve(law, kelvin, total, totals[CO2], totals[H2S], old);
                var state = solve(PLAN, kelvin, totals, null, 0, 0);
                String at = id + " " + Arrays.toString(solution) + " " + Arrays.toString(loading);
                assertTrue(state.converged && !state.outsideRange, at);
                double[][] pairs = {{old.molality(AmineLaw.Species.AMINE), state.molecule(amine)}, {old.molality(AmineLaw.Species.PROTONATED_AMINE), held(state, id + "_protonated")},
                        {old.molality(AmineLaw.Species.CARBAMATE), amine == MDEA ? 0 : held(state, id + "_carbamate")},
                        {old.molality(AmineLaw.Species.CARBON_DIOXIDE), state.molecule(CO2)}, {old.molality(AmineLaw.Species.BICARBONATE), held(state, "bicarbonate")},
                        {old.molality(AmineLaw.Species.CARBONATE), held(state, "carbonate")}, {old.molality(AmineLaw.Species.HYDROGEN_SULFIDE), state.molecule(H2S)},
                        {old.molality(AmineLaw.Species.BISULFIDE), held(state, "bisulfide")}, {old.molality(AmineLaw.Species.HYDROGEN_ION), held(state, "hydrogen_ion")},
                        {old.molality(AmineLaw.Species.HYDROXIDE), held(state, "hydroxide")}, {old.carbonDioxidePascal, state.pressure(CO2)}, {old.hydrogenSulfidePascal, state.pressure(H2S)},
                        {old.waterActivity, state.waterActivity}, {old.ionicStrength, state.ionicStrength}, {old.pH, state.pH}};
                for (double[] pair : pairs) worst = Math.max(worst, apart(pair[0], pair[1]));
                states++; evaluations += state.evaluations; amineEvaluations += old.evaluations; most = Math.max(most, state.evaluations);
            }
        }
        System.out.printf(Locale.ROOT, "AQUEOUS one amine: %d states, worst difference from AmineLaw %.1e; %.1f evaluations a solve (AmineLaw %.1f), at most %d%n",
                states, worst, (double) evaluations / states, (double) amineEvaluations / states, most);
        assertEquals(72, states);
        assertTrue(worst < 1e-11, "worst " + worst);
    }

    /** The anion of a strong acid up to twice the amine: at an anion equal to the amine the free charge is a small difference of the two. */
    @Test void aStrongAnionOnOneAmineIsTheAmineLaws() {
        double worst = 0;
        for (int amine : new int[] {MEA, DEA, MDEA}) for (double kelvin : new double[] {313.15, 393.15}) for (double share : new double[] {1e-6, .1, .9, 1, 1.1, 2}) {
            double[] totals = new double[MASTERS];
            totals[amine] = 5; totals[CO2] = 1.5; totals[H2S] = .5;
            var old = new AmineLaw.State();
            AmineLaw.solve(List.of(AmineLaw.MEA, AmineLaw.DEA, AmineLaw.MDEA).get(amine), kelvin, 5, 1.5, .5, 5 * share, old);
            var state = solve(PLAN, kelvin, totals, null, 5 * share, 0);
            assertTrue(state.converged);
            for (double[] pair : new double[][] {{old.carbonDioxidePascal, state.pressure(CO2)}, {old.hydrogenSulfidePascal, state.pressure(H2S)}, {old.pH, state.pH}}) worst = Math.max(worst, apart(pair[0], pair[1]));
        }
        System.out.printf(Locale.ROOT, "AQUEOUS strong anion on one amine: worst difference from AmineLaw %.1e%n", worst);
        assertTrue(worst < 1e-11, "worst " + worst);
    }

    /** A total of zero, of either sign, leaves no trace of its master: the bits are those of a list that does not name it. */
    @Test void aMasterAtZeroIsNotThere() {
        var alone = AqueousPlan.of(AqueousPlanTest.RECORDS, List.of("Monoethanolamine", "CarbonDioxide", "Water"), AqueousPlanTest.TAGS);
        var few = solve(alone, 353.15, new double[] {7, 2}, null, 0, 0);
        double[] totals = totals(7, -0.0, 0, -0.0, 2, 0);
        var all = solve(PLAN, 353.15, totals, null, -0.0, 0);
        assertEquals(few.pressure(1), all.pressure(CO2));
        assertEquals(few.pH, all.pH);
        assertEquals(few.bound(1, 0), all.bound(CO2, MEA));
        for (int m : new int[] {DEA, MDEA, NH3, H2S, HCL}) for (double v : new double[] {all.pressure(m), all.molecular(m), all.tagged(m), all.molecule(m), all.masterActivity(m)})
            assertEquals(0, v, PLAN.master(m));
        assertEquals(1, all.masterActivityCoefficient(NH3));
    }

    // ---- 2. Mixtures are the script's.

    /**
     * {@code point <C> --MEA= --DEA= --MDEA= --NH3= --CO2= --H2S= --anion= --cation=}: sour water, MDEA with ammonia, MEA with
     * MDEA, and three and four bases; then the pressures of carbon dioxide, hydrogen sulfide and ammonia (Pa), the pH and the
     * ionic strength. With {@code --density=} the engine's density of water, for the script's own stand-in differs by up to 8e-4;
     * the script's passes stop at 1e-10.
     */
    private static final double[][] POINTS = {
            {40, 0, 0, 0, 0.3, 0, 0.2, 0, 0, 0, 2553.5236673111826, 330.27083930333566, 8.690432820948981, 0.19812085523675155},
            {40, 0, 0, 0, 0.3, 0.05, 0.2, 0, 0, 1350.4370190118734, 6085.863445569493, 159.81949582761933, 8.294604790611123, 0.24786628394613333},
            {40, 0, 0, 0, 0.3, 0, 0.2, 0.05, 0, 0, 5553.244775798414, 175.45123144187082, 8.335730278787707, 0.24587829808431103},
            {40, 0, 0, 0, 3, 0.5, 1.5, 0, 0.1, 1594.0948373599138, 11437.159471839874, 2566.2781996328767, 8.767866333765724, 2.0457721382204817},
            {95, 0, 0, 0, 0.3, 0, 0.2, 0, 0, 0, 41674.577927024824, 2541.949650501791, 7.497438167662426, 0.18440921004721436},
            {95, 0, 0, 0, 0.3, 0.05, 0.2, 0, 0, 38738.75834978344, 66936.67130988571, 1702.0599259746184, 7.257386115004231, 0.22113367346922674},
            {95, 0, 0, 0, 0.3, 0, 0.2, 0.05, 0, 0, 68812.97521325332, 1666.187634731393, 7.242743830141568, 0.2242330296030309},
            {95, 0, 0, 0, 3, 0.5, 1.5, 0, 0.1, 99056.78703401519, 164131.50017351145, 22089.88641820162, 7.630445699115216, 1.9384101384441288},
            {110, 0, 0, 0, 0.3, 0, 0.2, 0, 0, 0, 73449.1295284894, 4120.996060405479, 7.267925937121299, 0.17445524995579315},
            {110, 0, 0, 0, 0.3, 0.05, 0.2, 0, 0, 74431.99425805261, 105093.94028583949, 3028.8448111098387, 7.073219988317197, 0.20647694393143992},
            {110, 0, 0, 0, 0.3, 0, 0.2, 0.05, 0, 0, 110353.5242420859, 2901.697406169273, 7.045521369628753, 0.2116008394421818},
            {110, 0, 0, 0, 3, 0.5, 1.5, 0, 0.1, 236253.67814105836, 295974.31032271025, 35679.39597898399, 7.395945454820933, 1.880535078579232},
            {125, 0, 0, 0, 0.3, 0, 0.2, 0, 0, 0, 117294.19994961057, 6533.432576606511, 7.077464806967083, 0.1606058524765882},
            {125, 0, 0, 0, 0.3, 0.05, 0.2, 0, 0, 127559.92773556402, 151732.72613029968, 5212.647435923084, 6.923008913648056, 0.1877358317281938},
            {125, 0, 0, 0, 0.3, 0, 0.2, 0.05, 0, 0, 162161.82037593864, 4896.987958233103, 6.881105479470108, 0.1955203323592919},
            {125, 0, 0, 0, 3, 0.5, 1.5, 0, 0.1, 498806.7244858329, 493473.8217223745, 56044.38901638095, 7.195321243165728, 1.793270983248589},
            {40, 0, 0, 6.86601, 0.001, 0.7, 0.7, 0, 0, 6098.637327622888, 2549.7065610582576, 0.6637781660993538, 8.678936897442833, 1.4121610728479654},
            {40, 0, 0, 6.86601, 0.1, 0.7, 1, 0, 0, 6582.01123734708, 4198.999202556076, 59.8333557207923, 8.6081893564721, 1.709189642180024},
            {40, 0, 0, 6.86601, 0.5, 0, 1, 0, 0, 0, 2192.511635313777, 641.4075624106533, 8.911724632594133, 0.9983461522860139},
            {40, 0, 0, 6.86601, 0.5, 2, 1, 0.1, 0, 19315.934090780876, 5569.950482550808, 189.71309518795778, 8.464805043947319, 3.129777486488064},
            {115, 0, 0, 6.86601, 0.001, 0.7, 0.7, 0, 0, 476608.12114957196, 64643.9970479263, 14.37956196802386, 7.342723167063408, 1.3400797774838407},
            {115, 0, 0, 6.86601, 0.1, 0.7, 1, 0, 0, 518468.6397204107, 104806.31234461306, 1290.1556807929142, 7.27473764901308, 1.6227346408241066},
            {115, 0, 0, 6.86601, 0.5, 0, 1, 0, 0, 0, 62873.815072434656, 10004.55360488984, 7.529324538351875, 0.9776544049979},
            {115, 0, 0, 6.86601, 0.5, 2, 1, 0.1, 0, 1545920.186725325, 131642.88270194968, 4631.283499067972, 7.143422931210944, 2.9495682598064703},
            {40, 1.5, 0, 5, 0, 2, 0, 0, 0, 8970.04460651269, 0, 0, 8.580197262517517, 2.0343404112640973},
            {40, 1.5, 0, 5, 0, 1, 1, 0, 0, 2658.1380150825917, 5489.279219104656, 0, 8.613409910372935, 2.0061080778748717},
            {40, 1.5, 0, 5, 0, 3, 0.5, 0.2, 0, 32263.052154149, 6584.949421890719, 0, 8.218536855140808, 3.7406955589835453},
            {40, 1.5, 0, 5, 0, 0, 2, 0, 0, 0, 7428.943732736861, 0, 8.783507794640611, 1.9942433616353015},
            {120, 1.5, 0, 5, 0, 2, 0, 0, 0, 1100637.0802941439, 0, 0, 7.273261337329941, 1.9196099035483831},
            {120, 1.5, 0, 5, 0, 1, 1, 0, 0, 505011.04204836494, 140730.51457357433, 0, 7.271699951236038, 1.9114406895100517},
            {120, 1.5, 0, 5, 0, 3, 0.5, 0.2, 0, 3059447.607515621, 133838.01772268725, 0, 6.952048991932903, 3.4583784460028544},
            {120, 1.5, 0, 5, 0, 0, 2, 0, 0, 0, 254325.4033500515, 0, 7.316890244806329, 1.9095675637588132},
            {40, 2, 2, 0, 0.5, 1, 0, 0, 0, 84.53207561369345, 0, 1026.8457278812925, 9.399734585202795, 1.0429262228485752},
            {40, 2, 2, 0, 0.5, 2, 1, 0, 0, 50658.64922440802, 63434.69901746513, 69.14484039877222, 7.859998243617749, 2.9698402886569335},
            {40, 2, 2, 0, 0.5, 1, 0.5, 0, 0.2, 146.9064797806114, 1373.7754816358613, 852.0873275744826, 9.221850349712694, 1.5360124550543106},
            {100, 2, 2, 0, 0.5, 1, 0, 0, 0, 12176.36215221981, 0, 8877.1948640845, 8.170786540976406, 1.010105486178594},
            {100, 2, 2, 0, 0.5, 2, 1, 0, 0, 985008.6983867425, 401463.6548484367, 1710.4009933191521, 7.046302555455918, 2.7596202387259545},
            {100, 2, 2, 0, 0.5, 1, 0.5, 0, 0.2, 19430.170734962114, 24611.642023381566, 7676.769512431209, 8.006332797223015, 1.4987575460582885},
            {40, 1, 1, 3, 0.4, 2, 1, 0, 0, 20429.799859483206, 16992.83482238482, 115.1980416893317, 8.236880949334132, 3.024776382745596},
            {100, 1, 1, 3, 0.4, 2, 1, 0, 0, 670686.0970413239, 169853.31314429446, 1950.4936129594537, 7.251615990023035, 2.8851334363966847},
    };

    private static AqueousState point(double[] p) {
        return solve(PLAN, p[0] + 273.15, totals(p[1], p[2], p[3], p[4], p[5], p[6]), null, p[7], p[8]);
    }

    @Test void theMixturesAreTheScripts() {
        double worst = 0;
        for (double[] p : POINTS) {
            var state = point(p);
            assertTrue(state.converged, Arrays.toString(p));
            for (double[] pair : new double[][] {{p[9], state.pressure(CO2)}, {p[10], state.pressure(H2S)}, {p[11], state.pressure(NH3)}, {p[12], state.pH}, {p[13], state.ionicStrength}}) {
                near(pair[0], pair[1], 1e-10, Arrays.toString(p));
                worst = Math.max(worst, apart(pair[0], pair[1]));
            }
        }
        System.out.printf(Locale.ROOT, "AQUEOUS mixtures: %d states, worst difference from the script %.1e%n", POINTS.length, worst);
        assertEquals(40, POINTS.length);
    }

    /** Weiland's constants and one activity form in place of Edwards' and Bromley's: no pin, a band (plan section 4). */
    @Test void sourWaterStaysNearItsOldLaw() {
        double[] low = {9, 9}, high = {-9, -9};
        for (double celsius : new double[] {95, 105, 115, 125}) for (double anion : new double[] {0, .05, .1}) {
            var old = new SourWaterLaw.State();
            SourWaterLaw.solve(celsius + 273.15, .3, .2, 0, anion, 0, old);
            var state = solve(PLAN, celsius + 273.15, totals(0, 0, 0, .3, 0, .2), null, anion, 0);
            double[] moved = {state.pressure(NH3) / old.ammoniaPascal - 1, state.pressure(H2S) / old.hydrogenSulfidePascal - 1};
            for (int g = 0; g < 2; g++) { low[g] = Math.min(low[g], moved[g]); high[g] = Math.max(high[g], moved[g]); }
        }
        System.out.printf(Locale.ROOT, "AQUEOUS sour water over SourWaterLaw: ammonia %+.1f to %+.1f %%, hydrogen sulfide %+.1f to %+.1f %%%n", 100 * low[0], 100 * high[0], 100 * low[1], 100 * high[1]);
        assertTrue(low[0] > 0 && high[0] < .08 && low[1] > -.03 && high[1] < .11);
    }

    // ---- 3. The two links to the other phases.

    /** A vessel at the tray's fugacities, whose gas and oil hold molecules too, has the tray's water. */
    @Test void aVesselAtATraysPressuresHoldsTheSameIons() {
        double worst = 0;
        for (double[] p : POINTS) {
            var tray = point(p);
            double[] totals = totals(p[1], p[2], p[3], p[4], p[5], p[6]), capacities = new double[MASTERS];
            Arrays.fill(capacities, AqueousLaw.IN_WATER);
            for (int gas : new int[] {NH3, CO2, H2S}) if (totals[gas] > 0) {
                // 3 mol of the gas in every phase for each in the water, over a kilogram of water.
                double everywhere = 3 * tray.molecule(gas);
                capacities[gas] = everywhere / tray.masterActivity(gas);
                totals[gas] += everywhere - tray.molecule(gas);
            }
            var vessel = solve(PLAN, p[0] + 273.15, totals, capacities, p[7], p[8]);
            for (int gas : new int[] {NH3, CO2, H2S}) {
                worst = Math.max(worst, apart(tray.pressure(gas), vessel.pressure(gas)));
                worst = Math.max(worst, apart(3 * tray.molecule(gas) + tray.molecular(gas) - tray.molecule(gas), vessel.molecular(gas)));
                worst = Math.max(worst, apart(tray.tagged(gas), vessel.tagged(gas)));
            }
            for (int i = 0; i < PLAN.species.size(); i++) worst = Math.max(worst, apart(tray.molality(i), vessel.molality(i)));
        }
        System.out.printf(Locale.ROOT, "AQUEOUS vessel link: worst difference from the tray %.1e%n", worst);
        assertTrue(worst < 1e-10, "worst " + worst);
    }

    // ---- 4. The homes.

    @Test void oneAmineBindsAllTheIonisedGas() {
        for (int amine : new int[] {MEA, DEA, MDEA}) for (double kelvin : new double[] {313.15, 393.15}) for (double loading : new double[] {.001, .2, .45}) {
            double[] totals = new double[MASTERS];
            totals[amine] = 5; totals[CO2] = 5 * loading; totals[H2S] = 5 * loading;
            var s = solve(PLAN, kelvin, totals, null, 0, 0);
            double carbamate = amine == MDEA ? 0 : held(s, amine == MEA ? "monoethanolamine_carbamate" : "diethanolamine_carbamate");
            assertEquals(held(s, "bisulfide"), s.bound(H2S, amine), "to the bit: the share is 1");
            assertEquals(carbamate + (held(s, "bicarbonate") + held(s, "carbonate")), s.bound(CO2, amine), 1e-15 * totals[CO2]);
            assertEquals(0, s.tagged(CO2));
            assertEquals(0, s.tagged(H2S));
            assertEquals(s.molecule(H2S), s.molecular(H2S));
        }
    }

    /** 1 mol of amine to 2 million of ammonia: the compounds hold a trace, the tags the rest. */
    @Test void aTraceOfAmineInSourWaterHoldsATrace() {
        var s = solve(PLAN, 313.15, totals(0, 0, 1e-6, 2, .3, .8), null, 0, 0);
        assertTrue(s.bound(H2S, MDEA) > 0 && s.bound(CO2, MDEA) > 0 && s.bound(H2S, MDEA) + s.bound(CO2, MDEA) < 1e-6);
        near(.8 - s.molecular(H2S), s.tagged(H2S), 1e-5, "bisulfide");
        near(held(s, "ammonium") + held(s, "ammonia_carbamate"), s.tagged(NH3), 1e-15, "ammonium");
    }

    /** Any mixture, strong ions among it: solved, its elements and charges closed, no compound above its amine. */
    @Test void fiveThousandRandomWaters() {
        var random = new Random(20261226);
        double element = 0, charge = 0; int most = 0, passes = 0;
        for (int k = 0; k < 5000; k++) {
            double[] totals = new double[MASTERS];
            double kelvin = 283.15 + 130 * random.nextDouble();
            for (int m : new int[] {MEA, DEA, MDEA}) if (random.nextInt(3) == 0) totals[m] = random.nextInt(4) == 0 ? Math.pow(10, -8 * random.nextDouble()) : 3 * random.nextDouble();
            for (int m : new int[] {NH3, CO2, H2S}) if (random.nextInt(3) > 0) totals[m] = random.nextInt(4) == 0 ? Math.pow(10, -8 * random.nextDouble()) : 2 * random.nextDouble();
            if (random.nextInt(4) == 0) totals[HCL] = Math.pow(10, -6 * random.nextDouble());
            double anion = random.nextInt(4) == 0 ? .5 * random.nextDouble() : 0, cation = random.nextInt(4) == 0 ? .5 * random.nextDouble() : 0;
            double[] capacities = new double[MASTERS];
            for (int m = 0; m < MASTERS; m++) capacities[m] = m >= NH3 && random.nextBoolean() ? Math.pow(10, 3 - 5 * random.nextDouble()) : AqueousLaw.IN_WATER;
            var s = solve(PLAN, kelvin, totals, capacities, anion, cation);
            String at = k + ": " + kelvin + " K " + Arrays.toString(totals) + " " + Arrays.toString(capacities) + " " + anion + " " + cation;
            assertTrue(s.converged, at);
            most = Math.max(most, s.evaluations); passes = Math.max(passes, s.passes);
            for (int m = 0; m < MASTERS; m++) {
                double sum = s.molecular(m) + s.tagged(m), bound = 0;
                for (int amine : new int[] {MEA, DEA, MDEA}) sum += s.bound(m, amine);
                for (int gas : new int[] {CO2, H2S}) bound += s.bound(gas, m);
                sum += bound;
                assertTrue(bound <= totals[m] * (1 + 1e-12) && s.molecular(m) >= 0 && s.tagged(m) >= 0, at + " " + PLAN.master(m) + ": bound " + bound);
                double off = apart(totals[m], sum);
                assertTrue(off < 1e-12, at + " " + PLAN.master(m) + ": " + off);
                element = Math.max(element, off);
            }
            double positive = cation, negative = anion;
            for (int i = 0; i < PLAN.species.size(); i++) {
                double z = PLAN.species.get(i).charge() * s.molality(i);
                if (z > 0) positive += z; else negative -= z;
            }
            charge = Math.max(charge, Math.abs(positive - negative) / positive);
        }
        System.out.printf(Locale.ROOT, "AQUEOUS random: elements close to %.1e, charges to %.1e; at most %d evaluations in %d passes%n", element, charge, most, passes);
        assertTrue(charge < 1e-10, "charge " + charge);
    }

    // ---- The algebras.

    /** The general algebra on the same water: a species of three masters that is all but absent takes the closed forms away. */
    @Test void theGeneralAlgebraGivesTheClosedForms() {
        var records = AqueousPlanTest.RECORDS;
        var constants = new java.util.HashMap<>(records.constants());
        constants.put("none", new AqueousRecords.Constant("none", "r1", "A test's.", 0, 0, -400, 0, 0));
        var species = new java.util.HashMap<>(records.species());
        species.put("ring", new AqueousRecords.Species("ring", "r1", "A test's.", java.util.Map.of("monoethanolamine", 1, "diethanolamine", 1, "ammonia", 1), 1, 0, -1, 4, java.util.Map.of("none", 1)));
        species.put("pair", new AqueousRecords.Species("pair", "r1", "A test's.", java.util.Map.of("monoethanolamine", 1, "ammonia", 1), 1, 0, -1, 4, java.util.Map.of("none", 1)));
        var general = AqueousPlan.of(new AqueousRecords(records.masters(), species, constants, records.pairs(), records.strongIons()), COMPOUNDS, AqueousPlanTest.TAGS);
        assertEquals(AqueousPlan.Algebra.GENERAL, general.parts(0b011011).getFirst().algebra());
        double worst = 0;
        for (double[] p : POINTS) if (p[1] > 0 && p[2] > 0) {
            var closed = point(p);
            var other = solve(general, p[0] + 273.15, totals(p[1], p[2], p[3], p[4], p[5], p[6]), null, p[7], p[8]);
            assertTrue(other.converged, Arrays.toString(p));
            for (int m = 0; m < MASTERS; m++) worst = Math.max(worst, Math.max(apart(closed.masterActivity(m), other.masterActivity(m)), apart(closed.tagged(m), other.tagged(m))));
        }
        System.out.printf(Locale.ROOT, "AQUEOUS general algebra: worst difference from the star %.1e%n", worst);
        assertTrue(worst < 1e-10, "worst " + worst);
    }

    /** Ions of three masters and of one twice, a set of records with no closed form: the balances close. */
    @Test void aMadeUpChemistrySolves() {
        var plan = AqueousPlan.of(AqueousPlanTest.madeUp(), List.of("Water", "Monoethanolamine", "Ammonia", "CarbonDioxide", "HydrogenSulfide"), AqueousPlanTest.TAGS);
        var random = new Random(7);
        for (int k = 0; k < 300; k++) {
            double[] totals = {4 * random.nextDouble(), 2 * random.nextDouble(), 2 * random.nextDouble(), 2 * random.nextDouble()};
            var s = solve(plan, 300 + 90 * random.nextDouble(), totals, null, 0, 0);
            String at = Arrays.toString(totals);
            assertTrue(s.converged, at);
            for (int m = 0; m < 4; m++) {
                double sum = s.molecule(m);
                for (int i = 0; i < plan.species.size(); i++) sum += plan.species.get(i).masters().getOrDefault(plan.master(m), 0) * s.molality(i);
                near(totals[m], sum, 1e-11, at + " " + plan.master(m));
            }
        }
    }

    // ---- 6. Hydrogen chloride.

    /** Its pressure over an acid at 25 °C, the mean activity coefficient squared, against the network's Bromley form. */
    @Test void hydrogenChlorideKeepsItsPressure() {
        double[] molality = {.001, .003, .01, .03, .1, .3, .5, 1, 1.5, 2, 2.5, 3};
        var text = new StringBuilder();
        for (double m : molality) {
            double[] totals = new double[MASTERS];
            totals[HCL] = m;
            var s = solve(PLAN, 298.15, totals, null, 0, 0);
            double gamma = Speciation.gamma(.1433, s.ionicStrength), ratio = s.activityCoefficient(PLAN.speciesOf("hydrogen_ion")) * s.activityCoefficient(PLAN.speciesOf("chloride")) / (gamma * gamma);
            text.append(String.format(Locale.ROOT, " %s: %.3f", m, ratio));
            assertTrue(ratio > .94 && ratio < 1.051, "at " + m + ": " + ratio);
            near(m, s.tagged(HCL), 1e-15, "all of it is chloride");
            assertEquals(0, s.molecular(HCL));
            assertEquals(0, s.molecule(HCL));
            // The record's K = gamma^2 h m / f, f in atm.
            near(s.pressure(HCL) / AqueousLaw.ATMOSPHERE * 2.03e6, ratio * gamma * gamma * held(s, "hydrogen_ion") * held(s, "chloride"), 1e-12, "pressure at " + m);
        }
        System.out.println("AQUEOUS hydrogen chloride's pressure over today's, by mol/kg:" + text);
    }

    // ---- The solve itself.

    @Test void whatASolveCosts() {
        var text = new StringBuilder();
        double[][] waters = {totals(7, 0, 0, 0, 2.5, .3), totals(0, 0, 0, .3, 0, .2), totals(0, 0, 0, .3, .05, .2), totals(0, 0, 7, .1, .7, .7), totals(2, 2, 0, .5, 2, 1)};
        String[] names = {"one amine", "sour water", "sour water with carbon dioxide", "MDEA with ammonia", "three bases"};
        for (int w = 0; w < waters.length; w++) {
            int evaluations = 0, passes = 0, steps = 0, count = 0;
            for (double celsius = 40; celsius <= 120; celsius += 10, count++) {
                var s = solve(PLAN, celsius + 273.15, waters[w], null, 0, 0);
                evaluations += s.evaluations; passes += s.passes; steps += s.innerSteps;
            }
            text.append(String.format(Locale.ROOT, "%n  %s: %.0f balances, %.0f passes, %.0f inner steps", names[w], (double) evaluations / count, (double) passes / count, (double) steps / count));
            assertTrue(evaluations < 200 * count, names[w]);
        }
        System.out.println("AQUEOUS cost a solve:" + text);
    }

    @Test void aStateForgetsWhatItHeldAndASolveAllocatesNothing() {
        var used = new AqueousState();
        double[] first = totals(2, 2, 1, .5, 2, 1), second = totals(0, 0, 0, .3, 0, .2);
        AqueousLaw.solve(PLAN, 393.15, first, null, .1, 0, used);
        AqueousLaw.solve(PLAN, 313.15, second, null, 0, 0, used);
        var fresh = solve(PLAN, 313.15, second, null, 0, 0);
        assertArrayEquals(fresh.molality, used.molality);
        assertArrayEquals(fresh.bound, used.bound);
        assertArrayEquals(fresh.pressure, used.pressure);
        assertEquals(fresh.pH, used.pH);
        assertEquals(fresh.evaluations, used.evaluations);

        var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        for (int i = 0; i < 50; i++) AqueousLaw.solve(PLAN, 393.15, first, null, .1, 0, used);
        long before = threads.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 100; i++) AqueousLaw.solve(PLAN, 393.15, first, null, .1, 0, used);
        long bytes = threads.getCurrentThreadAllocatedBytes() - before;
        assertTrue(bytes < 1000, "bytes in 100 solves: " + bytes);
    }

    @Test void aBadInputIsRefusedAndAnOddOneIsNot() {
        for (double bad : new double[] {-1e-9, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> solve(PLAN, 313.15, totals(1, 0, 0, 0, bad, 0), null, 0, 0));
            assertThrows(IllegalArgumentException.class, () -> solve(PLAN, 313.15, totals(1, 0, 0, 0, 0, 0), null, bad, 0));
        }
        assertThrows(IllegalArgumentException.class, () -> solve(PLAN, 0, totals(1, 0, 0, 0, 0, 0), null, 0, 0));
        var pure = solve(PLAN, 298.15, new double[MASTERS], null, 0, 0);
        assertTrue(pure.converged && !pure.outsideRange);
        assertEquals(7, pure.pH, .01);
        assertTrue(solve(PLAN, 440, totals(5, 0, 0, 0, 1, 0), null, 0, 0).outsideRange);
        assertTrue(solve(PLAN, 313.15, totals(9.1, 0, 0, 0, 1, 0), null, 0, 0).outsideRange, "above the pair terms' cap");
        assertFalse(solve(PLAN, 313.15, totals(8.9, 0, 0, 0, 1, 0), null, 0, 0).outsideRange);
    }
}
