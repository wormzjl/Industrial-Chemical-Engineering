package com.wormzjl.icheme.science.fluid.thermo;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * Of two fluid phases the liquid is the denser by mass (hold fix 2, 2026-11-24,
 * {@link com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator#liquidOfTwo}). Coking seed 274's sealed cracking tank
 * (the 2026-11-24 full lane, island 30, committed at tick 2228): 786.06 kg at 727.05 K and 11.63 MPa in 1 m3, an oil and a
 * methane-rich gas whose molar volume (5.17e-4 m3/mol) is below the oil's (5.62e-4). Named by molar volume the gas was the
 * liquid, which has only a vapour-like root, and every restatement of the tank was refused.
 *
 * <p>Of three fluid phases the vapour is likewise the least dense by mass (batch 2026-12-23, fault 1,
 * {@code DryCore.threePhaseResult}): above about 8 MPa a gas oil's or a residue's molar volume exceeds that of the hydrogen beside
 * it, and named by molar volume the oil was the vapour. Before the fix 61 of the 162 separator states of
 * {@link #separatorStatesNameHydrogenTheVapourOilTheLiquidAndWaterTheAqueous} were refused (a liquid with only a vapour-like
 * root) and 20 placed the oil in the vapour slot, diesel at 17 MPa and more among them.</p>
 */
class PhaseNamingTest {
    private static final Runnable NOOP = () -> {};
    private static final FluidThermodynamics MODEL = FluidTestSupport.networkModel();
    private static final double T = 727.0498771792617, P = 1.1627869318024674E7, U = 6.489882733644665E8;

    /** The tank's stock, mol, on the network package: the island's list held the package's first 19 and four products. */
    private static double[] tank() {
        double[] island = {279.85350434050616, 0.004675184254178408, 0.05416891156161296, 0.03969571899367434, 46.48901468701075, 0.12969573169434387,
                39.82855473519584, 42.726539580559624, 53.30481109434915, 48.881740047697626, 47.136672700298924, 46.66320189246627, 46.256153174782746,
                53.34277949893057, 72.68353205384159, 122.90522611096434, 189.53461542803421, 268.1518123666113, 165.59260851060458};
        var n = new double[MODEL.componentCount()];
        System.arraycopy(island, 0, n, 0, island.length);
        n[MODEL.components().indexOf("HydrogenSulfide")] = 22.90101419239388;
        n[MODEL.components().indexOf("Ethylene")] = 144.02895699092474;
        n[MODEL.components().indexOf("Propylene")] = 88.90676357464488;
        n[MODEL.components().indexOf("HydrogenChloride")] = 1.10633309832373;
        return n;
    }
    private static double sum(double[] v) { double s = 0; for (double x : v) s += x; return s; }
    private static double massDensity(double[] amounts, double volume) {
        var w = MODEL.molecularWeights(); double kg = 0;
        for (int c = 0; c < amounts.length; c++) kg += amounts[c] * w[c];
        return kg / volume;
    }
    private static void sameAmounts(double[] expected, FluidThermodynamics.State s) {
        var got = PhaseLayout.totalAmounts(s);
        for (int c = 0; c < expected.length; c++) assertEquals(expected[c], got[c], 1e-14 * Math.max(expected[c], 1e-30), "component " + c);
    }
    private static void theOilIsTheLiquid(FluidThermodynamics.State s, String how) {
        double[] l = s.liquidAmounts(), v = s.vaporAmounts();
        double xl = l[0] / sum(l), xv = v[0] / sum(v);
        double rl = massDensity(l, s.liquidSlotVolume()), rv = massDensity(v, s.vaporVolume());
        System.out.printf(Locale.ROOT, "PHASE_NAMING %s: T=%.6f K P=%.6e Pa; liquid slot x0=%.5f %.2f kg/m3 (%.4f m3), vapour slot x0=%.5f %.2f kg/m3 (%.6f m3)%n",
                how, s.temperature(), s.pressure(), xl, rl, s.liquidSlotVolume(), xv, rv, s.vaporVolume());
        assertEquals(.154, xl, .005, how + ": the liquid slot holds the heavy-ended phase");
        assertTrue(xv > .4, how + ": the vapour slot holds the methane-rich gas");
        assertTrue(rl > 5 * rv, how + ": the liquid is the denser by mass");
    }

    @Test void aSealedCrackingTanksOilIsItsLiquidAtItsOwnTemperatureAndPressure() {
        var n = tank();
        var s = MODEL.flashTP(T, P, n, NOOP);
        theOilIsTheLiquid(s, "TP");
        assertEquals(T, s.temperature(), 1e-6 * T); assertEquals(P, s.pressure(), 1e-6 * P);
        assertEquals(U, s.internalEnergy(), 1e-6 * U, "the committed energy at the committed temperature and pressure");
        sameAmounts(n, s);
    }

    @Test void theSameTankAtItsWallAndEnergyIsTheCommittedState() {
        var n = tank();
        var s = MODEL.equilibriumAtVolume(T, P, U, 1, n, NOOP);
        assertNotNull(s, "the energy-volume equilibrium adopts");
        theOilIsTheLiquid(s, "UV");
        assertEquals(T, s.temperature(), 1e-6 * T, "the committed temperature"); assertEquals(P, s.pressure(), 1e-6 * P, "the committed pressure");
        assertEquals(U, s.internalEnergy(), 1e-12 * U, "the energy");
        assertEquals(1, s.volume(), 1e-9);
        sameAmounts(n, s);
    }

    @Test void anOrdinaryCutBesideMethaneAtLowPressureIsNamedAsByMolarVolume() {
        var n = new double[MODEL.componentCount()];
        n[MODEL.components().indexOf("crude_pc08")] = 10; n[MODEL.components().indexOf("Methane")] = 10;
        var s = MODEL.flashTP(330, 300000, n, NOOP);
        double[] l = s.liquidAmounts(), v = s.vaporAmounts();
        assertTrue(sum(l) > 0 && sum(v) > 0, "two phases");
        double vl = s.liquidSlotVolume() / sum(l), vv = s.vaporVolume() / sum(v);
        System.out.printf(Locale.ROOT, "PHASE_NAMING low pressure: liquid %.6e m3/mol %.2f kg/m3, vapour %.6e m3/mol %.2f kg/m3%n",
                vl, massDensity(l, s.liquidSlotVolume()), vv, massDensity(v, s.vaporVolume()));
        assertTrue(vv > vl, "the vapour has the larger molar volume, as the rule before named it");
        assertTrue(massDensity(l, s.liquidSlotVolume()) > massDensity(v, s.vaporVolume()), "and the liquid the larger mass density");
        assertTrue(l[MODEL.components().indexOf("crude_pc08")] / sum(l) > .5, "the cut is the liquid");
    }

    /** Oil cuts {@code crude_pc01..12}, mol parts, of the three hydroprocessing feeds (the column test world's products, main 0.44.8). */
    private static final double[] DIESEL = {.62, 2.74, 8.58, 68.87, 51.15, 0, 0, 0, 0, 0, 0, 0};
    private static final double[] GAS_OIL = {0, 0, 0, 0, .12, 20.69, 37.37, 29.73, .18, 0, 0, 0};
    private static final double[] RESIDUE = {0, 0, 0, 0, 1.32, 42.61, 56.34, 51.00, 39.59, 20.96, 10.20, 5.73};
    /**
     * Hydrogen, hydrogen sulfide and water per mole of oil at the three units' cold separators: U-300's D-301 (2.1, 0.04,
     * 0.3), U-400's (3, 0.35, 0.3: 10 % hydrogen sulfide in the recycle gas) and U-500's (15, 0.4, 1).
     */
    private static final double[][] GASES = {{2.1, .04, .3}, {3, .35, .3}, {15, .4, 1}};

    private static double[] separatorFeed(double[] oil, double[] gas) {
        var n = new double[MODEL.componentCount()];
        double total = sum(oil);
        for (int k = 0; k < oil.length; k++) if (oil[k] > 0) n[MODEL.components().indexOf(String.format(Locale.ROOT, "crude_pc%02d", k + 1))] = oil[k] / total;
        n[MODEL.components().indexOf("Hydrogen")] = gas[0];
        n[MODEL.components().indexOf("HydrogenSulfide")] = gas[1];
        n[n.length - 1] = gas[2];
        return n;
    }
    /** The mole fraction of oil (everything but hydrogen, hydrogen sulfide and water) in {@code amounts}. */
    private static double oilFraction(double[] amounts) {
        int water = amounts.length - 1;
        return 1 - (amounts[MODEL.components().indexOf("Hydrogen")] + amounts[MODEL.components().indexOf("HydrogenSulfide")] + amounts[water]) / sum(amounts);
    }
    /** The mass fraction of oil in {@code amounts}. */
    private static double oilMassFraction(double[] amounts) {
        var w = MODEL.molecularWeights(); int water = amounts.length - 1;
        int h = MODEL.components().indexOf("Hydrogen"), s = MODEL.components().indexOf("HydrogenSulfide");
        double all = 0, light = amounts[h] * w[h] + amounts[s] * w[s] + amounts[water] * w[water];
        for (int c = 0; c < amounts.length; c++) all += amounts[c] * w[c];
        return 1 - light / all;
    }

    /**
     * Diesel, gas oil and residue with hydrogen, hydrogen sulfide and water at 318, 353 and 423 K and 5 to 19.5 MPa: the
     * vapour slot holds the gas (oil under 5 mol%; steam counts with the gas, about 10 % of it at 423 K and 5 MPa), the
     * liquid slot the oil (over 95 % by mass; by mole down to 67 %, as hydrogen and hydrogen sulfide dissolve in a
     * residue of 0.5 kg/mol at 17 MPa), the aqueous slot water (over 99 mol%, hydrogen sulfide the rest), amounts exact.
     */
    @Test void separatorStatesNameHydrogenTheVapourOilTheLiquidAndWaterTheAqueous() {
        int states = 0, aqueous = 0;
        for (double[] oil : new double[][] {DIESEL, GAS_OIL, RESIDUE}) for (double[] gas : GASES) for (double t : new double[] {318.15, 353.15, 423.15})
            for (double bar : new double[] {50, 80, 110, 140, 170, 195}) {
                var n = separatorFeed(oil, gas);
                String at = String.format(Locale.ROOT, "%s with %s at %.2f K, %.0f bar", oil == DIESEL ? "diesel" : oil == GAS_OIL ? "gas oil" : "residue",
                        java.util.Arrays.toString(gas), t, bar);
                var s = MODEL.flashTP(t, bar * 1e5, n, NOOP);
                double[] v = s.vaporAmounts(), l = s.liquidAmounts(), a = s.aqueousAmounts();
                assertTrue(sum(v) > 0 && sum(l) > 0, at + ": a vapour and an oil");
                assertTrue(oilFraction(v) < .05, at + ": the vapour slot holds the gas, oil " + oilFraction(v));
                assertTrue(oilMassFraction(l) > .95, at + ": the liquid slot holds the oil, by mass " + oilMassFraction(l));
                if (sum(a) > 0) {
                    assertTrue(a[a.length - 1] / sum(a) > .99, at + ": the aqueous slot holds water, " + a[a.length - 1] / sum(a));
                    aqueous++;
                }
                sameAmounts(n, s);
                states++;
            }
        assertEquals(162, states);
        assertTrue(aqueous > 120, "most states hold a water phase: " + aqueous);
    }

    /**
     * Two phases on the three-slot path (water present, all of it in the gas): the slots order by molar volume, and the
     * two-phase answer names by mass density. Residue under hydrogen at 423 K and 19.5 MPa: the gas has the smaller molar
     * volume and is still the vapour.
     */
    @Test void aDenseHydrogenBesideResidueIsTheVapourOnTheThreeSlotPath() {
        var n = separatorFeed(RESIDUE, new double[] {15, .4, .01});
        var s = MODEL.flashTP(423.15, 1.95e7, n, NOOP);
        double[] v = s.vaporAmounts(), l = s.liquidAmounts();
        assertEquals(0, sum(s.aqueousAmounts()), "the water is all in the gas");
        double vv = s.vaporVolume() / sum(v), vl = s.liquidSlotVolume() / sum(l);
        System.out.printf(Locale.ROOT, "PHASE_NAMING three-slot two phases: vapour %.4e m3/mol, liquid %.4e m3/mol%n", vv, vl);
        assertTrue(vv < vl, "the gas has the smaller molar volume");
        assertTrue(oilFraction(v) < .05 && oilMassFraction(l) > .95, "and is the vapour; the oil the liquid");
        sameAmounts(n, s);
    }
}
