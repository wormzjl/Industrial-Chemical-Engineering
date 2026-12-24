package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.material.PilotCryogenicTestCatalog;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.function.DoubleFunction;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The last bubble of a vessel that goes full of liquid (fault 46 of batch 2026-12-23-test-world-hydroprocessing). The gas shrinks to
 * nothing as heat leaves the liquid room to fill the vessel, or as its enthalpy falls to the bubble point. The stability test
 * finds a gas only from {@code 1e-8} below the tangent plane, so the bubble leaves at a finite size, and the volume and the
 * enthalpy step there by a few parts in a million; the searches refused every state inside that step.
 */
class LastBubbleTest {
    private static final MaterialCatalog CATALOG = PilotCryogenicTestCatalog.catalog();
    private static final String PACKAGE = FluidMaterialCatalog.networkPackage(CATALOG);

    /** The gas at rising {@code specifications}: less at each until it is gone, then none; every component kept in each answer. */
    private static void shrinks(String label, FluidThermodynamics model, double[] n, double[] specifications, DoubleFunction<FluidThermodynamics.CrystalAnswer> ask) {
        double before = Double.POSITIVE_INFINITY;
        for (double x : specifications) {
            var answer = ask.apply(x);
            double gas = Arrays.stream(answer.fluid().vaporAmounts()).sum();
            assertTrue(gas < before || gas == 0 && before == 0, label + " at " + x + ": the gas shrinks: " + gas + " after " + before);
            before = gas;
            double[] kept = new double[n.length], vapor = answer.fluid().vaporAmounts(), liquid = answer.fluid().liquidAmounts(), aqueous = answer.fluid().aqueousAmounts();
            for (int i = 0; i < n.length; i++) kept[i] = vapor[i] + liquid[i] + aqueous[i];
            var crystals = model.crystalSolids().all();
            for (int k = 0; k < crystals.size(); k++) kept[crystals.get(k).component()] += answer.crystalMoles()[k];
            for (int i = 0; i < n.length; i++) assertEquals(n[i], kept[i], 1e-12 * n[i], label + " at " + x + ": " + model.components().get(i) + " is kept");
        }
        assertEquals(0, before, label + ": the vessel ends without gas");
    }

    /** Cold hold-fuzz seed 431's tank of 1 m3, liquid methane beside dry ice, at the energy that was refused and up to 1 kJ about it. */
    @Test void theLastBubbleOfAFullTankBesideDryIce() {
        MaterialRuntime.with(CATALOG, PACKAGE, () -> {
            var model = FluidThermodynamics.forNetwork(CATALOG, PACKAGE);
            double[] n = {69.96083543306882, 20518.332620590725, 193.7399144738234, 964.7362506087286, 0.0};
            double u = -2.728422626584686E8;
            shrinks("full tank", model, n, new double[]{u - 1000, u - 300, u - 100, u - 30, u, u + 30, u + 100, u + 1000}, x -> {
                var answer = model.crystalsAtVolume(n, x, 1.0, 157.28936344600524, 1530500.722563477, true, () -> {});
                assertEquals(1.0, answer.volume(), 1e-6, "the tank is full");
                return answer;
            });
            return null;
        });
    }

    /** Methane with a ten-thousandth of nitrogen cooled at 14 bar to its bubble point: the enthalpies refused spanned 727 J. */
    @Test void theLastBubbleAtAFixedPressure() {
        MaterialRuntime.with(CATALOG, PACKAGE, () -> {
            var model = FluidThermodynamics.forNetwork(CATALOG, PACKAGE);
            double[] n = {2, 20518, 0, 0, 0};
            double p = 14e5, cold = 150, warm = 165;
            for (int i = 0; i < 50; i++) {
                double t = 0.5 * (cold + warm);
                if (model.flashTP(t, p, n, () -> {}).vaporVolume() > 0) warm = t;
                else cold = t;
            }
            double bubble = model.flashTP(cold, p, n, () -> {}).enthalpy();
            double[] h = new double[13];
            for (int i = 0; i < h.length; i++) h[i] = bubble + 1000 - 100 * i;
            shrinks("at 14 bar", model, n, h, x -> model.crystalsAtPressure(n, x, p, false, () -> {}));
            return null;
        });
    }
}
