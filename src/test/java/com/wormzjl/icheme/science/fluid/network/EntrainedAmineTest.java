package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A regenerator's steam line with entrained amine (batch 2026-12-25-amine-absorption, H1): superheated steam that carries drops of a
 * loaded solution down to the air. The drops dry to a strong solution, a phase the flash used to refuse, and the line runs on.
 */
class EntrainedAmineTest {
    private static final String PACKAGE = "icheme:refinery", AMINE = "Monoethanolamine", BOUND = "MonoethanolamineCarbonDioxide";
    private static final Runnable NOOP = () -> {};
    private final FluidThermodynamics model = FluidThermodynamics.forNetwork(MaterialCatalog.bundled().restrict(PACKAGE, List.of("Nitrogen", AMINE, BOUND)), PACKAGE);

    private int index(String id) { return model.components().indexOf(id); }
    private static double sum(double[] x) { return Arrays.stream(x).sum(); }

    @Test void superheatedSteamCarriesLoadedAmineToTheAir() {
        double[] wet = new double[model.componentCount()], air = wet.clone();
        // A thousandth of the steam's moles as amine, a twentieth of it loaded.
        wet[index("Water")] = 1;
        wet[index(AMINE)] = 9.5e-4;
        wet[index(BOUND)] = 5e-5;
        air[index("Nitrogen")] = 1;
        var steam = model.flashTP(398.15, 1.5e5, wet, NOOP);
        assertTrue(sum(steam.vaporAmountsView()) > 0.9 && sum(steam.aqueousAmountsView()) + sum(steam.liquidAmountsView()) > 0, "steam with drops");
        var graph = PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(List.of(
                new PassiveNetwork.Reservoir(1, 0, steam, PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2, 0, model.flashTP(398.15, PhaseLayout.AMBIENT_PRESSURE, air.clone(), NOOP), PassiveNetwork.NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(3, 0, model.flashTP(398.15, PhaseLayout.AMBIENT_PRESSURE, air, NOOP), PassiveNetwork.NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(10, 0, 1, new PipeResistance.Geometry(5, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0)),
                        new PassiveNetwork.Pipe(11, 1, 2, new PipeResistance.Geometry(5, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0)))), model);
        double[] start = graph.reservoirs().get(1).inventory().moles(), in = new double[start.length], out = new double[start.length];
        var solver = new PassiveIntervalSolver(model);
        for (int second = 0; second < 20; second++) {
            var result = solver.solve(graph, 1, PassiveIntervalSolver.Settings.defaults(), NOOP);
            graph = result.graph();
            for (var b : result.boundaries()) for (int i = 0; i < start.length; i++) (b.nodeId() == 1 ? in : out)[i] += b.moles()[i];
        }
        var fitting = graph.reservoirs().get(1);
        double[] end = fitting.inventory().moles();
        System.out.printf("ENTRAINED_AMINE %.1f mol of steam in, %.4f mol bound, fitting %.2f K %.0f Pa%n", in[index("Water")], in[index(BOUND)], fitting.state().temperature(), fitting.state().pressure());
        assertTrue(in[index("Water")] > 10, "the line runs: " + in[index("Water")] + " mol");
        assertEquals(5e-5, in[index(BOUND)] / in[index("Water")], 1e-9, "the drops come with the steam");
        for (int i = 0; i < start.length; i++) assertEquals(start[i] + in[i] + out[i], end[i], 1e-9 * (Math.abs(in[i]) + start[i]), model.components().get(i) + " is conserved");
        assertTrue(fitting.state().vaporAmountsView()[index(BOUND)] < 1e-6 * end[index(BOUND)], "the bound gas stays in the drops");
        assertTrue(sum(fitting.state().vaporAmountsView()) > 0.9 * sum(end), "in steam");
    }
}
