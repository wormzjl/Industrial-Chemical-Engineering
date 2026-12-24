package com.wormzjl.icheme.science.thermo.phase;

import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.thermo.phase.EquilibriumResult.Classification;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The overhead of U-400's steam flash before the steam is on (fault 34 of batch 2026-12-23-test-world-hydroprocessing): hydrogen
 * with hydrogen sulfide and a little ammonia over a middle distillate, 0.04 % water. Its air cooler asks for it down to the
 * air's 288 K. The steam is at 56 Pa, far under its saturation, so gas and oil are all there is. Whether a watery liquid could
 * form is asked with a trial: water that takes up ammonia and hydrogen sulfide holds them the less the more it has, so each
 * step of the trial undid the last, between 91 and 59 % water, for a thousand steps; the split was then refused as unresolved and the
 * island held for good.
 */
class SwingingSubstitutionTest {
    private static final FluidTpEquilibrium ENGINE = PackageBinding.equilibrium(MaterialCatalog.bundled().withWater("icheme:refinery"), "icheme:refinery");
    private static final List<String> BASIS = ENGINE.contract().components();
    private static final Map<String, Double> OVERHEAD = Map.ofEntries(Map.entry("Isopentane", 1.1624386936741753e-7), Map.entry("N-pentane", 2.0879566108100314e-7),
            Map.entry("crude_pc01", 2.862597073484496e-6), Map.entry("crude_pc02", 7.588103862215983e-6), Map.entry("crude_pc03", .002368492268734752), Map.entry("crude_pc04", .0196167044769258),
            Map.entry("crude_pc05", .19493486452317862), Map.entry("crude_pc06", 2.199339908643183), Map.entry("crude_pc07", .8493276225515762), Map.entry("crude_pc08", .13190239534226542),
            Map.entry("crude_pc09", .006235392010464269), Map.entry("crude_pc10", 2.084221271032612e-8), Map.entry("crude_pc11", 1.0113385343362874e-8), Map.entry("crude_pc12", 5.663716381973543e-9),
            Map.entry("Hydrogen", 267.7502486095546), Map.entry("HydrogenSulfide", 18.637889327267406), Map.entry("Ammonia", 3.512687096208543), Map.entry("Water", .11674144770502978));

    private static double[] feed(double water) {
        double[] z = new double[BASIS.size()];
        OVERHEAD.forEach((name, n) -> {
            assertTrue(BASIS.contains(name), name + " in " + BASIS);
            z[BASIS.indexOf(name)] = n * (name.equals("Water") ? water : 1);
        });
        return z;
    }

    private static EquilibriumResult tp(double t, double p, double[] z) {
        return ENGINE.tp(EquilibriumRequest.tp(t, p, BASIS, z, PhaseCompetition.FLUID_ONLY), ENGINE.newWorkspace());
    }

    /** The state U-400's cooler asked for: gas and oil, in some hundred evaluations. */
    @Test void theCoolersOverheadIsGasAndOil() {
        var z = feed(1);
        var r = tp(288.15, 140253.4757334219, z);
        assertTrue(r.converged(), r.detail());
        assertEquals(Classification.VAPOR_LIQUID, r.classification());
        assertEquals(0, r.conservationDefect(z), 1e-12);
        assertTrue(r.diagnostics().kernelEvaluations() < 1000, "the trial converges: " + r.diagnostics().kernelEvaluations() + " evaluations (4,473 before, and no answer)");
    }

    /** From deep frost to a hot overhead, 1 to 20 bar, a tenth to a thousand times its water: every state is answered. */
    @Test void everyStateRoundItIsAnswered() {
        var refused = new ArrayList<String>();
        int watery = 0, all = 0;
        for (double t = 250; t <= 420; t += 5)
            for (double p : new double[]{1.05e5, 1.4e5, 3e5, 6e5, 20e5})
                for (double water : new double[]{.1, .3, 1, 3, 10, 100, 1000}) {
                    var z = feed(water);
                    var r = tp(t, p, z);
                    all++;
                    if (!r.converged()) {
                        refused.add(t + " K, " + p + " Pa, water times " + water + ": " + r.detail());
                        continue;
                    }
                    assertEquals(0, r.conservationDefect(z), 1e-10);
                    if (r.classification() == Classification.VAPOR_LIQUID_LIQUID) watery++;
                }
        assertEquals(List.of(), refused, "of " + all);
        assertTrue(watery > 50, "where there is water enough, a watery liquid stands beside the oil: " + watery);
    }
}
