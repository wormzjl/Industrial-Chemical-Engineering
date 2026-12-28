package com.wormzjl.icheme.science.masstransfer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.masstransfer.TrayRateLaw.Gas;
import com.wormzjl.icheme.science.masstransfer.TrayRateLaw.State;
import com.wormzjl.icheme.science.masstransfer.TrayRateLaw.Tray;
import com.wormzjl.icheme.science.aqueous.AqueousRecords.Rate;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.List;
import java.util.function.ObjDoubleConsumer;
import java.util.function.ToDoubleFunction;
import org.junit.jupiter.api.Test;

/**
 * The absorber tray's rate law (batch 2026-12-25-amine-absorption, J3) against its reference script
 * {@code tools/amine-absorption/tray-rate-law.mjs}: D6's worked trays and loaded, spray and diethanolamine states, the order
 * and the limits of the efficiencies, the smoothness, the passage from spray to froth, and the bits of a repeated solve.
 */
final class TrayRateLawTest {
    private static final Rate MEA = rate("monoethanolamine"), DEA = rate("diethanolamine"), MDEA = rate("methyldiethanolamine");
    private static final List<Rate> AMINES = List.of(MEA, DEA, MDEA);

    /** An amine's rates, from its record. */
    private static Rate rate(String amine) {
        return MaterialCatalog.bundled().aqueous().masters().get(amine).rate();
    }

    private static String name(Rate amine) {
        return amine == MEA ? "MEA" : amine == DEA ? "DEA" : "MDEA";
    }

    /** The plan's 2 m tray with a 50 mm weir at 45 C: 50 bar of hydrogen on 45 wt% MDEA, else 2 bar of methane on 30 wt% amine. */
    private static Tray worked(Rate amine) {
        return amine == MDEA ? highPressure(amine) : lowPressure(amine);
    }

    private static Tray highPressure(Rate amine) {
        Tray t = tray(amine);
        t.pressure = 50e5; t.clearLiquid = .0735; t.liquidFlow = .02922; t.gasFlow = .529;
        t.gasDensity = 4.417; t.gasViscosity = 9.2e-6; t.gasMolarMass = 2.016e-3; t.gasDiffusionVolume = 6.12;
        t.liquidDensity = 1026.8; t.massFraction[0] = .45; t.free[0] = 3877;
        t.carbonDioxidePressure = .5e5; t.hydrogenSulfidePressure = .5e5;
        return t;
    }

    private static Tray lowPressure(Rate amine) {
        Tray t = tray(amine);
        t.pressure = 2e5; t.clearLiquid = .0519; t.liquidFlow = .03; t.gasFlow = 3.307;
        t.gasDensity = 1.424; t.gasViscosity = 1.2e-5; t.gasMolarMass = .016043; t.gasDiffusionVolume = 25.14;
        t.liquidDensity = 1000; t.massFraction[0] = .3; t.free[0] = amine == MEA ? 4911 : 2000;
        t.carbonDioxidePressure = .2e5; t.hydrogenSulfidePressure = amine == MEA ? 0 : 2000;
        return t;
    }

    private static Tray tray(Rate amine) {
        Tray t = new Tray();
        t.amines = new Rate[] {amine}; t.massFraction = new double[1]; t.free = new double[1]; t.temperature = 318.15; t.bubblingArea = 2.59; t.weirLength = 1.4; t.weirHeight = .05; t.freeArea = .1;
        return t;
    }

    private static Tray free(Tray t, double share) {
        t.free[0] *= share;
        return t;
    }

    private static Tray loaded(Tray t) {
        t.temperature = 333.15; t.carbonDioxideLoading = .2; t.hydrogenSulfideLoading = .15; t.free[0] = 2500; t.liquidDensity = 1060;
        t.carbonDioxidePressure = 3e5;
        return t;
    }

    private static Tray spray(Tray t) {
        t.liquidFlow = t.amines[0] == MDEA ? .002 : .005;
        return t;
    }

    /** A liquid flow at which the area is a blend of the spray and froth forms. */
    private static Tray banded(Tray t, double liquidFlow) {
        t.liquidFlow = liquidFlow;
        return t;
    }

    /** The script's numbers; per gas the efficiency, NG, the stripping factor, the enhancement, its limit and the Hatta number. */
    private record Case(Tray tray, double frothShare, double area, double liquidUnits, double film, double rate, double viscosityRatio, double amineDiffusivity,
                        double[] carbonDioxide, double[] hydrogenSulfide) {}

    private static Case[] cases() {
        return new Case[]{
            new Case(worked(MDEA), 1, 33.10572663802836, 1.2080386183001417, 0.0004116784567060221, 0.015895954097044068, 5.597339952856247, 4.753785057538768e-10,
                    new double[]{0.040586808869314824, 2.6236520683664732, 31.287559297132425, 1.0903228107373293, 223.08109138069352, 0.525280291103241},
                    new double[]{0.866411944544269, 2.6195814746922945, 10.194551954514369, 73.36157997160345, 73.36157997160345, Double.POSITIVE_INFINITY}),
            new Case(worked(MEA), 1, 54.25247281889804, 2.6421393062733696, 0.0005641020325590433, 18.711894681258872, 2.4392738794654916, 1.1674599953071017e-9,
                    new double[]{0.2289025477927939, 3.158434948633449, 190.50622244259148, 20.423346081090028, 445.3460259530737, 20.63634019700171},
                    new double[]{0.9594744164900052, 3.205821812697993, 62.20385837783645, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY}),
            new Case(free(worked(MEA), .6), 1, 54.25247281889804, 2.6421393062733696, 0.0005641020325590433, 18.711894681258872, 2.4392738794654916, 1.1674599953071017e-9,
                    new double[]{0.184897669463833, 3.158434948633449, 190.50622244259148, 15.761051258897947, 267.60761557184424, 15.98484038193166},
                    new double[]{0.9594744164900052, 3.205821812697993, 62.20385837783645, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY}),
            new Case(free(worked(MEA), .3), 1, 54.25247281889804, 2.6421393062733696, 0.0005641020325590433, 18.711894681258872, 2.4392738794654916, 1.1674599953071017e-9,
                    new double[]{0.1361846166847218, 3.158434948633449, 190.50622244259148, 11.068650375343486, 134.30380778592212, 11.30298903024844},
                    new double[]{0.9594744164900052, 3.205821812697993, 62.20385837783645, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY}),
            new Case(free(worked(MEA), .2), 1, 54.25247281889804, 2.6421393062733696, 0.0005641020325590433, 18.711894681258872, 2.4392738794654916, 1.1674599953071017e-9,
                    new double[]{0.11305286014994852, 3.158434948633449, 190.50622244259148, 8.991733250511864, 89.86920519061475, 9.228851897461446},
                    new double[]{0.9594744164900052, 3.205821812697993, 62.20385837783645, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY}),
            new Case(worked(DEA), 1, 54.25247281889804, 2.50051229734489, 0.0005338643825562136, 3.1809195380866733, 2.799479930486137, 7.427122098053794e-10,
                    new double[]{0.06692153370661211, 3.158434948633449, 190.50622244259148, 5.395484270065089, 129.5326176128944, 5.42975419047655},
                    new double[]{0.9464940652376673, 3.205821812697993, 62.20385837783645, 840.3662569561926, 840.3662569561926, Double.POSITIVE_INFINITY}),
            new Case(loaded(worked(MDEA)), 1, 34.058231630041966, 1.4388744498511916, 0.0004766298676502512, 0.03287232543265655, 5.25923862569975, 6.762826192969132e-10,
                    new double[]{0.03923641484788659, 2.7315750987168825, 39.901690481509775, 1.12650062991052, 32.962192224871714, 0.6240280245652424},
                    new double[]{0.8598518244352418, 2.7273370625643585, 12.484308786384922, 61.001349177423364, 61.001349177423364, Double.POSITIVE_INFINITY}),
            new Case(loaded(worked(DEA)), 1, 56.205945906301466, 2.975953692175081, 0.0006132893154121873, 7.874372349067327, 2.6356080290136363, 1.0154543507143842e-9,
                    new double[]{0.08466765187000785, 3.288356089828588, 242.9566413447479, 7.42220861325405, 14.807183554860654, 9.895312872420023},
                    new double[]{0.9563619421120282, 3.3376921963366373, 76.1763802908014, 1299.7271219240138, 1299.7271219240138, Double.POSITIVE_INFINITY}),
            new Case(spray(worked(MEA)), 0, 29.866570076104004, 15.852835837640216, 0.0010246884764642118, 18.711894681258872, 2.4392738794654916, 1.1674599953071017e-9,
                    new double[]{0.12845611352037975, 1.1114678810863026, 1143.0373346555486, 11.312770905363287, 445.3460259530737, 11.360527337905634},
                    new double[]{0.676366487588731, 1.1281435379384193, 373.2231502670187, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY}),
            new Case(spray(worked(MDEA)), 0, 15.220327302412986, 17.64944421336507, 0.0008954416143412547, 0.015895954097044068, 5.597339952856247, 4.753785057538768e-10,
                    new double[]{0.03699599974178689, 0.8933710879069532, 457.1112413311047, 1.0193650728361077, 223.08109138069352, 0.2414971295906963},
                    new double[]{0.5546872044694128, 0.8919850235187006, 148.94240405545492, 73.36157997160345, 73.36157997160345, Double.POSITIVE_INFINITY}),
            new Case(banded(worked(MEA), .0085), 0.27817821461362097, 33.73613993174609, 9.325197551553067, 0.0009071556571205702, 18.711894681258872, 2.4392738794654916, 1.1674599953071017e-9,
                    new double[]{0.14543588572907878, 1.3980432705429031, 672.374902738558, 12.76723422886423, 445.3460259530737, 12.8324189551533},
                    new double[]{0.7580486234607431, 1.4190184964047596, 219.5430295688345, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY}),
            new Case(banded(worked(MDEA), .005), 0.7002984807272412, 15.077062413711783, 7.0597776853460275, 0.0009039502574506947, 0.015895954097044068, 5.597339952856247, 4.753785057538768e-10,
                    new double[]{0.03725494005639935, 1.084070681638715, 182.84449653244187, 1.0190036077178386, 223.08109138069352, 0.23922398140504686},
                    new double[]{0.6180796269333246, 1.0823887470132185, 59.57696162218197, 73.36157997160345, 73.36157997160345, Double.POSITIVE_INFINITY})
        };
    }

    private static State solution(Tray tray) {
        State state = new State();
        TrayRateLaw.solve(tray, state);
        return state;
    }

    private static double carbon(Tray tray) { return solution(tray).carbonDioxide.efficiency; }
    private static double sulfide(Tray tray) { return solution(tray).hydrogenSulfide.efficiency; }

    private static void near(double expected, double actual, double relative, String what) {
        assertTrue(expected == actual || Math.abs(actual - expected) <= relative * Math.abs(expected), () -> what + ": expected " + expected + ", got " + actual);
    }

    @Test void theTraysAreTheScripts() {
        int number = 0;
        for (Case c : cases()) {
            State s = solution(c.tray);
            String what = "case " + number++;
            assertEquals(c.frothShare, s.frothShare, 1e-9, what);
            near(c.area, s.interfaceArea, 1e-9, "area, " + what);
            near(c.liquidUnits, s.liquidUnits, 1e-9, "NL, " + what);
            near(c.film, s.filmCoefficient, 1e-9, "kL, " + what);
            near(c.rate, s.rateConstant, 1e-9, "k2, " + what);
            near(c.viscosityRatio, s.viscosityRatio, 1e-9, "viscosity, " + what);
            near(c.amineDiffusivity, s.amineDiffusivity, 1e-9, "amine diffusivity, " + what);
            gas(c.carbonDioxide, s.carbonDioxide, "carbon dioxide, " + what);
            gas(c.hydrogenSulfide, s.hydrogenSulfide, "hydrogen sulfide, " + what);
        }
    }

    private static void gas(double[] expected, Gas gas, String what) {
        double[] actual = {gas.efficiency, gas.gasUnits, gas.strippingFactor, gas.enhancement, gas.enhancementLimit, gas.hatta};
        for (int i = 0; i < actual.length; i++) near(expected[i], actual[i], 1e-9, "value " + i + " of " + what);
        assertTrue(gas.efficiency > 0 && gas.efficiency < 1, what);
    }

    /** The plan's table, on its own assumptions but with water's surface tension: 15 % less area, 5 % less carbon dioxide into MEA. */
    @Test void theWorkedNumbersAreThePlans() {
        State mdea = solution(worked(MDEA)), mea = solution(worked(MEA));
        near(2.62, mdea.hydrogenSulfide.gasUnits, .03, "NG");
        near(1.21, mdea.liquidUnits, .03, "NL");
        near(75, mdea.hydrogenSulfide.enhancement, .03, "E of hydrogen sulfide");
        near(.87, mdea.hydrogenSulfide.efficiency, .03, "hydrogen sulfide into MDEA");
        near(.042, mdea.carbonDioxide.efficiency, .05, "carbon dioxide into MDEA");
        near(.24, mea.carbonDioxide.efficiency, .05, "carbon dioxide into MEA");
        near(.0687, TrayRateLaw.surfaceTension(318.15), 2e-3, "water's surface tension at 45 C");
    }

    @Test void hydrogenSulfidesHenryConstantIsTheEquilibriumLaws() {
        var henry = MaterialCatalog.bundled().aqueous().constants().get("hydrogen_sulfide_henry");
        for (double kelvin : new double[]{298.15, 318.15, 393.15}) near(henry.at(kelvin), TrayRateLaw.henryHydrogenSulfide(kelvin), 1e-12, "Henry at " + kelvin);
    }

    @Test void theAminesAndTheGasesStandInTheirOrder() {
        for (boolean high : new boolean[]{true, false}) {
            double last = 1;
            for (Rate amine : AMINES) {
                Tray t = high ? highPressure(amine) : lowPressure(amine);
                t.massFraction[0] = .3; t.free[0] = 2000; t.hydrogenSulfidePressure = .01 * t.pressure;
                State s = solution(t);
                assertTrue(s.carbonDioxide.efficiency < last, name(amine) + " after the one before it");
                assertTrue(s.hydrogenSulfide.efficiency > s.carbonDioxide.efficiency, name(amine));
                last = s.carbonDioxide.efficiency;
            }
        }
    }

    @Test void carbonDioxidesRisesWithTheRateTheFreeAmineAndTheTemperature() {
        for (Rate amine : AMINES) {
            double last = 0;
            for (double factor : new double[]{.1, .5, 1, 2, 10}) {
                Rate scaled = new Rate(amine.source(), amine.kilogramsPerMole(), factor * amine.constant(), amine.activation(), factor * amine.zwitterion(), factor * amine.byBase(),
                        factor * amine.byWater(), amine.perMole(), amine.diffusivity(), amine.viscosity());
                Tray tray = worked(amine);
                tray.amines[0] = scaled;
                State state = new State();
                TrayRateLaw.solve(tray, state);
                assertTrue(state.carbonDioxide.efficiency > last, name(amine) + " at the rate times " + factor);
                last = state.carbonDioxide.efficiency;
            }
            rises(worked(amine), (t, x) -> t.free[0] = x, TrayRateLawTest::carbon, 0, 1, 10, 100, 500, 1000, 2000, 4000);
            // Methyldiethanolamine at 2 bar is no case of this: there its physical absorption rules, which falls with the temperature.
            rises(worked(amine), (t, x) -> t.temperature = x, TrayRateLawTest::carbon, 298.15, 308.15, 318.15, 328.15, 343.15, 358.15);
        }
    }

    @Test void bothFallWithTheGasRate() {
        for (Rate amine : AMINES) for (boolean high : new boolean[]{true, false}) {
            Tray t = high ? highPressure(amine) : lowPressure(amine);
            double base = t.gasFlow, carbon = 1, sulfide = 1;
            for (double factor = .02; factor < 3; factor *= 1.05) {
                t.gasFlow = factor * base;
                State s = solution(t);
                assertTrue(s.carbonDioxide.efficiency < carbon && s.hydrogenSulfide.efficiency < sulfide, name(amine) + " at the gas rate times " + factor);
                carbon = s.carbonDioxide.efficiency; sulfide = s.hydrogenSulfide.efficiency;
            }
        }
    }

    private static void rises(Tray tray, ObjDoubleConsumer<Tray> set, ToDoubleFunction<Tray> value, double... inputs) {
        double last = 0;
        for (double input : inputs) {
            set.accept(tray, input);
            double now = value.applyAsDouble(tray);
            assertTrue(now > last, name(tray.amines[0]) + " at " + input + ": " + now + " after " + last);
            last = now;
        }
    }

    @Test void theLimitsHaveTheirValues() {
        for (Rate amine : AMINES) {
            State none = solution(free(worked(amine), 0));
            assertEquals(1, none.carbonDioxide.enhancement);
            assertEquals(1, none.hydrogenSulfide.enhancement);
            Gas gas = none.carbonDioxide;
            near(1 - Math.exp(-1 / (1 / gas.gasUnits + gas.strippingFactor / none.liquidUnits)), gas.efficiency, 1e-12, "physical absorption");

            Tray t = worked(amine);
            t.carbonDioxidePressure = 0; t.hydrogenSulfidePressure = 0;
            State trace = solution(t);
            near(trace.carbonDioxide.hatta / Math.tanh(trace.carbonDioxide.hatta), trace.carbonDioxide.enhancement, 1e-12, "no pressure: pseudo first order");
            near(1 - Math.exp(-trace.hydrogenSulfide.gasUnits), trace.hydrogenSulfide.efficiency, 1e-12, "no pressure: the gas film alone");

            t = worked(amine);
            t.gasFlow = 0;
            State still = solution(t);
            near(1 - Math.exp(-still.carbonDioxide.gasUnits), still.carbonDioxide.efficiency, 1e-12, "no gas flow: the gas film alone");
            near(1 - Math.exp(-still.hydrogenSulfide.gasUnits), still.hydrogenSulfide.efficiency, 1e-12, "no gas flow: the gas film alone");

            // No liquid flow: the liquid on the tray, renewed by the gas; the limit of a small flow.
            t = worked(amine);
            t.liquidFlow = 0;
            State held = solution(t);
            t.liquidFlow = 1e-12;
            State little = solution(t);
            assertEquals(1, held.carbonDioxide.enhancement);
            assertTrue(held.carbonDioxide.efficiency > 0 && held.hydrogenSulfide.efficiency > held.carbonDioxide.efficiency);
            near(little.carbonDioxide.efficiency, held.carbonDioxide.efficiency, 1e-3, "no liquid flow");
            near(little.hydrogenSulfide.efficiency, held.hydrogenSulfide.efficiency, 1e-3, "no liquid flow");

            t = worked(amine);
            t.clearLiquid = 0;
            assertEquals(0, carbon(t));
            assertEquals(0, sulfide(t));
            t = worked(amine);
            t.gasFlow *= 1000;
            assertEquals(0, carbon(t), "far above flooding the gas side is gone");
            t.gasFlow = 0; t.liquidFlow = 0; t.clearLiquid = 0;
            assertEquals(0, sulfide(t));
        }
    }

    /** The tray at a flow parameter of {@code ratio} times its value at the spray and froth switch, by its liquid flow. */
    private static Tray atSwitch(Tray t, double ratio) {
        t.liquidFlow = ratio * 3 * t.weirLength * t.clearLiquid / t.bubblingArea * t.gasFlow * Math.sqrt(t.gasDensity / t.liquidDensity);
        return t;
    }

    /**
     * Zuiderweg's two forms do not meet at the switch (the froth's area is .59 and .79 of the spray's on these trays): between
     * half and twice the switch the area goes from one to the other, so carbon dioxide's efficiency into MEA has no jump.
     */
    @Test void theAreaGoesFromSprayToFrothWithoutAJump() {
        double[] ratios = {.5, Math.sqrt(.5), 1, Math.sqrt(2), 2}, shares = {0, .15625, .5, .84375, 1};
        double[][] efficiencies = {{.22420, .23277, .23043, .23445, .25843}, {.13064, .14203, .15142, .16669, .19288}};
        for (int tray = 0; tray < 2; tray++) for (int i = 0; i < ratios.length; i++) {
            boolean high = tray == 0;
            String what = (high ? "50" : "2") + " bar at " + ratios[i] + " of the switch";
            State at = solution(atSwitch(high ? highPressure(MEA) : lowPressure(MEA), ratios[i]));
            near(ratios[i], at.switchRatio, 1e-12, what);
            assertEquals(shares[i], at.frothShare, 1e-9, what);
            near(efficiencies[tray][i], at.carbonDioxide.efficiency, 1e-4, what);
            State below = solution(atSwitch(high ? highPressure(MEA) : lowPressure(MEA), ratios[i] * (1 - 1e-9)));
            State above = solution(atSwitch(high ? highPressure(MEA) : lowPressure(MEA), ratios[i] * (1 + 1e-9)));
            near(below.interfaceArea, above.interfaceArea, 1e-8, "the area, " + what);
            near(below.carbonDioxide.efficiency, above.carbonDioxide.efficiency, 1e-8, "carbon dioxide, " + what);
        }
        assertEquals(1, solution(highPressure(MDEA)).frothShare);
        assertEquals(1, solution(lowPressure(MEA)).frothShare);
    }

    @Test void theEfficienciesAreSmoothAcrossTheSwitch() {
        for (Rate amine : AMINES) for (boolean high : new boolean[]{true, false}) for (double ratio : new double[]{.5, 1, 2})
            for (int input = 1; input < 4; input++) {
                double[] slopes = new double[2];
                for (int i = 0; i < 2; i++) {
                    double step = i == 0 ? 1e-5 : 1e-6;
                    Tray up = atSwitch(high ? highPressure(amine) : lowPressure(amine), ratio), down = atSwitch(high ? highPressure(amine) : lowPressure(amine), ratio);
                    slopes[i] = Math.log(input(up, input, 1 + step) / input(down, input, 1 - step));
                    slopes[i] = Math.log(carbon(up) / carbon(down)) / slopes[i];
                }
                near(slopes[0], slopes[1], 1e-4, name(amine) + (high ? " at 50 bar, " : " at 2 bar, ") + ratio + " of the switch, input " + input);
            }
    }

    private static double input(Tray t, int input, double factor) {
        return switch (input) {
            case 0 -> t.temperature *= factor;
            case 1 -> t.gasFlow *= factor;
            case 2 -> t.liquidFlow *= factor;
            case 3 -> t.clearLiquid *= factor;
            case 4 -> t.free[0] *= factor;
            case 5 -> t.carbonDioxidePressure *= factor;
            case 6 -> t.hydrogenSulfidePressure *= factor;
            case 7 -> t.pressure *= factor;
            case 8 -> t.carbonDioxideLoading *= factor;
            default -> t.liquidDensity *= factor;
        };
    }

    @Test void theEfficienciesAreSmooth() {
        for (Rate amine : AMINES) for (int input = 0; input < 10; input++) for (int gas = 0; gas < 2; gas++)
            assertEquals(slope(amine, input, gas, 1e-5), slope(amine, input, gas, 1e-6), 1e-7, name(amine) + ", input " + input + ", gas " + gas);
    }

    private static double slope(Rate amine, int input, int gas, double step) {
        Tray up = loaded(worked(amine)), down = loaded(worked(amine));
        double high = input(up, input, 1 + step), low = input(down, input, 1 - step);
        if (high == low) return 0;
        return Math.log(gas == 0 ? carbon(up) / carbon(down) : sulfide(up) / sulfide(down)) / Math.log(high / low);
    }

    /** An amine in two halves is the amine; two amines take more carbon dioxide than the slower alone and less than the faster; a gas the water ionises meets the gas film alone. */
    @Test void severalAminesReactSideBySide() {
        for (Rate amine : AMINES) {
            Tray one = loaded(worked(amine)), halves = loaded(worked(amine));
            halves.amines = new Rate[] {amine, amine};
            halves.massFraction = new double[] {one.massFraction[0] / 2, one.massFraction[0] / 2};
            halves.free = new double[] {one.free[0] / 2, one.free[0] / 2};
            // The zwitterion form takes each half's own moles, so only the other two are the same.
            if (amine != DEA) near(solution(one).carbonDioxide.efficiency, solution(halves).carbonDioxide.efficiency, 1e-13, name(amine));
            near(solution(one).hydrogenSulfide.efficiency, solution(halves).hydrogenSulfide.efficiency, 1e-13, name(amine));
        }
        Tray both = lowPressure(MDEA);
        both.amines = new Rate[] {MDEA, MEA};
        both.massFraction = new double[] {.2, .1};
        both.free = new double[] {1300, 700};
        double[] alone = new double[2];
        for (int i = 0; i < 2; i++) {
            Tray t = lowPressure(i == 0 ? MDEA : MEA);
            t.massFraction[0] = .3; t.free[0] = 2000;
            alone[i] = carbon(t);
        }
        assertTrue(carbon(both) > alone[0] && carbon(both) < alone[1], carbon(both) + " between " + alone[0] + " and " + alone[1]);
        Tray t = worked(MDEA);
        double film = TrayRateLaw.gasFilm(t, .017031, 20.7);
        assertTrue(film > sulfide(t) && film < 1, "ammonia " + film);
        near(-Math.expm1(-solution(t).hydrogenSulfide.gasUnits), TrayRateLaw.gasFilm(t, .03408, 27.52), 1e-14, "the gas film of hydrogen sulfide");
        t.clearLiquid = 0;
        assertEquals(0, TrayRateLaw.gasFilm(t, .017031, 20.7));
    }

    /** The Hatta number's series and its closed form meet. */
    @Test void aSlowReactionHasNoStep() {
        Tray t = worked(MDEA);
        double last = 0;
        for (double share = 1e-4; share < .05; share *= 1.01) {
            t.free[0] = share * 3877;
            Gas gas = solution(t).carbonDioxide;
            double excess = (gas.enhancement - 1) / (gas.hatta * gas.hatta);
            assertTrue(gas.enhancement > 1 && gas.enhancement < 1.02);
            if (last > 0) near(last, excess, .02, "the enhancement over the Hatta number squared at " + gas.hatta);
            last = excess;
        }
    }

    @Test void aWrongInputIsRefused() {
        List<ObjDoubleConsumer<Tray>> fields = List.of((t, x) -> t.temperature = x, (t, x) -> t.pressure = x, (t, x) -> t.bubblingArea = x, (t, x) -> t.weirLength = x,
                (t, x) -> t.weirHeight = x, (t, x) -> t.freeArea = x, (t, x) -> t.clearLiquid = x, (t, x) -> t.liquidFlow = x, (t, x) -> t.gasFlow = x,
                (t, x) -> t.gasDensity = x, (t, x) -> t.gasViscosity = x, (t, x) -> t.gasMolarMass = x, (t, x) -> t.gasDiffusionVolume = x, (t, x) -> t.liquidDensity = x,
                (t, x) -> t.massFraction[0] = x, (t, x) -> t.carbonDioxideLoading = x, (t, x) -> t.hydrogenSulfideLoading = x, (t, x) -> t.free[0] = x,
                (t, x) -> t.carbonDioxidePressure = x, (t, x) -> t.hydrogenSulfidePressure = x);
        for (int i = 0; i < fields.size(); i++) for (double wrong : new double[]{-1e-9, Double.NaN, Double.POSITIVE_INFINITY}) {
            Tray t = worked(MDEA);
            fields.get(i).accept(t, wrong);
            assertThrows(IllegalArgumentException.class, () -> solution(t), "input " + i + " at " + wrong);
        }
        assertFalse(Double.isNaN(carbon(worked(MDEA))));
    }

    @Test void aSolveHoldsNoMemoryOfTheOneBefore() {
        State first = solution(loaded(worked(DEA))), used = new State();
        TrayRateLaw.solve(spray(worked(MDEA)), used);
        for (int repeat = 0; repeat < 2; repeat++) {
            TrayRateLaw.solve(loaded(worked(DEA)), used);
            assertArrayEquals(bits(first), bits(used));
        }
    }

    private static long[] bits(State s) {
        double[] values = new double[28];
        double[] tray = {s.interfaceArea, s.switchRatio, s.frothShare, s.liquidTime, s.liquidUnits, s.filmCoefficient, s.viscosityRatio, s.diffusivity, s.amineDiffusivity, s.rateConstant};
        System.arraycopy(tray, 0, values, 0, tray.length);
        int at = tray.length;
        for (Gas g : new Gas[]{s.carbonDioxide, s.hydrogenSulfide})
            for (double v : new double[]{g.efficiency, g.gasUnits, g.overallUnits, g.strippingFactor, g.hatta, g.enhancement, g.enhancementLimit, g.henry, g.gasDiffusivity}) values[at++] = v;
        long[] bits = new long[values.length];
        for (int i = 0; i < bits.length; i++) bits[i] = Double.doubleToRawLongBits(values[i]);
        return bits;
    }

    /** A water without a base takes both gases by the two films alone; a trace of an amine or of ammonia moves nothing, and more ammonia takes the hydrogen sulfide's proton at once. */
    @Test
    void aWaterNeedsNoBase() {
        State none = new State(), some = new State();
        Tray water = highPressure(MDEA);
        water.amines = new Rate[0];
        water.massFraction = water.free = new double[0];
        TrayRateLaw.solve(water, none);
        for (var gas : List.of(none.carbonDioxide, none.hydrogenSulfide)) {
            assertEquals(1, gas.enhancement, 0);
            assertTrue(gas.efficiency > 0 && gas.efficiency < 1);
        }
        assertEquals(1, none.viscosityRatio, 0);
        double before = none.hydrogenSulfide.efficiency;
        for (Rate base : List.of(MDEA, rate("ammonia"))) {
            Tray trace = highPressure(base);
            trace.massFraction[0] = 1e-7;
            trace.free[0] = 1e-4;
            TrayRateLaw.solve(trace, some);
            assertEquals(none.carbonDioxide.efficiency, some.carbonDioxide.efficiency, 1e-5);
            assertEquals(before, some.hydrogenSulfide.efficiency, 1e-5);
        }
        Tray ammonia = highPressure(rate("ammonia"));
        ammonia.massFraction[0] = .01;
        ammonia.free[0] = 300;
        TrayRateLaw.solve(ammonia, some);
        assertTrue(some.hydrogenSulfide.enhancement > 2 && some.hydrogenSulfide.efficiency > before);
        // 0.107 m3/(mol s) at 5 °C, the value a thesis works out from Pinsent's expression.
        assertEquals(.107, rate("ammonia").at(278.15, 0, 0), .001);
    }
}
