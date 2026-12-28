package com.wormzjl.icheme.science.thermo.phase;

import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.thermo.phase.EquilibriumResult.Classification;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * U-400's loop hydrogen behind its effluent coolers while the feed is out (batch 2026-12-25-amine-absorption, N3): hydrogen with
 * 0.1 % water, a trace of amine and of residue at 138 bar. A mist of residue is all that condenses. The trial for a watery liquid
 * stood at a saddle of the tangent-plane distance (0.887) at one temperature: 1,000 steps moved it by 3e-10, the split was refused
 * as unresolved and the island held for good, though 0.01 K to either side the engine answered.
 */
class SaddleTrialTest {
    private static final FluidTpEquilibrium ENGINE = PackageBinding.equilibrium(MaterialCatalog.bundled().withWater("icheme:refinery"), "icheme:refinery");
    private static final List<String> BASIS = ENGINE.contract().components();
    private static final Map<String, Double> LOOP_GAS = Map.ofEntries(
            Map.entry("Methane", 0.02217579583828771), Map.entry("Ethane", 0.009134320091135052), Map.entry("Propane", 0.00460175673529866), Map.entry("Isobutane", 1.1112491619720608E-11),
            Map.entry("N-butane", 0.001658857573767895), Map.entry("Isopentane", 6.807318047175693E-11), Map.entry("N-pentane", 0.0014783852766748857), Map.entry("crude_pc01", 7.572603781357735E-4),
            Map.entry("crude_pc02", 2.115258020918516E-4), Map.entry("crude_pc03", 3.7251440389717125E-5), Map.entry("crude_pc04", 5.517758156700243E-6), Map.entry("crude_pc05", 8.74497397546512E-7),
            Map.entry("crude_pc06", 1.939772373293855E-6), Map.entry("crude_pc07", 1.9840714022514494E-6), Map.entry("crude_pc08", 1.7365464548081842E-6), Map.entry("crude_pc09", 1.2947452245187895E-6),
            Map.entry("crude_pc10", 6.403700406393029E-7), Map.entry("crude_pc11", 2.971533104383558E-7), Map.entry("crude_pc12", 1.6058801982693087E-7), Map.entry("Nitrogen", 0.011459341450591123),
            Map.entry("Hydrogen", 0.9461544263747922), Map.entry("HydrogenSulfide", 2.7610429010109377E-6), Map.entry("CarbonMonoxide", 0.0012120338696703884), Map.entry("Ammonia", 5.51205905001492E-7),
            Map.entry("Methyldiethanolamine", 1.340315441895357E-6), Map.entry("Water", 0.0010999470233512018));
    private static final double T = 374.2098523252922, P = 1.3823805068616208E7;

    private static double condensed(double t) {
        double[] z = new double[BASIS.size()];
        LOOP_GAS.forEach((name, n) -> {
            assertTrue(BASIS.contains(name), name + " in " + BASIS);
            z[BASIS.indexOf(name)] = n;
        });
        var r = ENGINE.tp(EquilibriumRequest.tp(t, P, BASIS, z, PhaseCompetition.FLUID_ONLY), ENGINE.newWorkspace());
        assertTrue(r.converged(), t + " K: " + r.detail());
        assertEquals(Classification.VAPOR_LIQUID, r.classification(), t + " K");
        assertEquals(0, r.conservationDefect(z), 1e-12);
        double liquid = 0;
        for (var phase : r.phases()) if (phase.kind() == PhaseKind.LIQUID) for (double n : phase.amounts()) liquid += n;
        return liquid;
    }

    /** The point refused lies on the line of its neighbours. */
    @Test void theRefusedPointLiesBetweenItsNeighbours() {
        double cold = condensed(T - .01), at = condensed(T), hot = condensed(T + .01);
        assertTrue(cold > at && at > hot, cold + " > " + at + " > " + hot);
        assertEquals(.5 * (cold + hot), at, 1e-4 * at);
    }
}
