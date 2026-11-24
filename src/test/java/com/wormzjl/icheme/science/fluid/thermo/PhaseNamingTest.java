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
}
