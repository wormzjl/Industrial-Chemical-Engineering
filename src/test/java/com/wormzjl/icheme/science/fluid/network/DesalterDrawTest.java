package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.thermo.TestPhases;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A desalter passes crude and its wash water (batch 2026-11-16-solute-reaction-system, WP6 P1): the default 3.5 by 16 m
 * vessel holding 70 % oil over 10 % water and dissolved nitrogen, fed oil and water at 4 bar through its feed (the bulk), its top outlet
 * on the oil layer and its brine outlet on the water layer, as the registration declares them. Each outlet draws its own
 * layer clean (no carry-over law yet), and over every slice the vessel's moles of each compound and its energy change by
 * exactly what crossed its boundary.
 */
class DesalterDrawTest extends PortFixture {
    private static final int OIL = 10, BRINE = 11, FEED = 12;
    private static final double COMPONENT_LEDGER = 1e-12, ENERGY_LEDGER = 1e-10;
    private static final EquipmentShape DESALTER = EquipmentShape.unit(EquipmentShape.Kind.DESALTER, 3.5, 16, EquipmentShape.Heading.NORTH, 0);

    /** {@code capacity} m3 at 298.15 K and {@code p}: {@code oil} of it pentane, {@code aqueous} water, and the nitrogen of the rest
     * at {@code p}, which the oil dissolves. */
    private FluidThermodynamics.State charge(double oil, double aqueous, double capacity, double p) {
        double t = 298.15, gas = 1 - oil - aqueous;
        int pentane = index("N-pentane");
        double[] n = new double[mw.length];
        n[pentane] = oil * 626 / mw[pentane];
        n[water] = aqueous * 997 / mw[water];
        n[nitrogen] = p * gas / (FluidThermodynamics.R * t);
        var state = model.flashTP(t, p, n, NOOP);
        for (int i = 0; i < 10; i++) {
            n[pentane] *= oil * capacity / TestPhases.liquidVolume(state);
            n[water] *= aqueous * capacity / TestPhases.waterVolume(state);
            state = model.flashTP(t, p, n, NOOP);
        }
        return state;
    }

    private PassiveNetwork desalter() {
        var g = DESALTER.fluidGeometry();
        var state = charge(.7, .1, g.capacity(), 250000);
        var inventory = new PassiveNetwork.Inventory(g.capacity(), PhaseLayout.totalAmounts(state), state.internalEnergy(), state.solids(), g.height(), false, g);
        var nodes = new ArrayList<PassiveNetwork.Reservoir>();
        var pipes = new ArrayList<PassiveNetwork.Pipe>();
        nodes.add(new PassiveNetwork.Reservoir(1, 0, state, PassiveNetwork.NodeKind.RESERVOIR, inventory));
        for (int i = 0; i < 2; i++) nodes.add(new PassiveNetwork.Reservoir(2 + i, 0, nitrogenAt(101325), PassiveNetwork.NodeKind.VOID));
        // Crude with 5 % wash water at 4 bar.
        double[] n = new double[mw.length];
        n[index("N-pentane")] = .95 * 626 / mw[index("N-pentane")];
        n[water] = .05 * 997 / mw[water];
        nodes.add(new PassiveNetwork.Reservoir(4, 0, model.flashTP(298.15, 400000, n, NOOP), PassiveNetwork.NodeKind.GENERATOR));
        var line = new PipeResistance.Geometry(10, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);
        pipes.add(new PassiveNetwork.Pipe(OIL, 0, 1, line).withPorts(PassiveNetwork.PhasePort.BOOT_HC, PassiveNetwork.PhasePort.BULK));
        pipes.add(new PassiveNetwork.Pipe(BRINE, 0, 2, new PipeResistance.Geometry(10, .02, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0))
                .withPorts(PassiveNetwork.PhasePort.BOOT_WATER, PassiveNetwork.PhasePort.BULK));
        pipes.add(new PassiveNetwork.Pipe(FEED, 3, 0, line));
        return new PassiveNetwork(nodes, pipes);
    }

    @Test
    void aDesalterPassesCrudeAndWaterWithEachLayerDrawnAndItsLedgersExact() {
        var graph = desalter();
        var solver = new PassiveIntervalSolver(model);
        PassiveIntervalSolver.Result committed = null;
        double[] initial = owned(graph), external = new double[mw.length];
        double initialEnergy = ownedEnergy(graph), externalEnergy = 0;
        double[] oil = new double[3], brine = new double[3], fed = new double[3];
        for (int slice = 0; slice < 4; slice++) {
            solver.replayStart(graph, committed);
            var result = solver.solve(graph, 2, PassiveIntervalSolver.Settings.defaults(), NOOP);
            committed = result;
            graph = result.graph();
            for (var transfer : result.boundaries()) {
                var m = transfer.moles();
                for (int c = 0; c < m.length; c++) external[c] += m[c];
                externalEnergy += transfer.totalEnergyJoule();
            }
            externalEnergy += result.pumpWorkJoule();
            for (var transfer : result.pipeTransfers()) {
                double[] v = transfer.forward().phaseVolumes(), into = transfer.pipeId() == OIL ? oil : transfer.pipeId() == BRINE ? brine : transfer.pipeId() == FEED ? fed : null;
                if (into != null) for (int p = 0; p < 3; p++) into[p] += v[p];
            }
            var now = owned(graph);
            for (int c = 0; c < now.length; c++) {
                double error = Math.abs(now[c] - initial[c] - external[c]) / Math.max(1, initial[c]);
                assertTrue(error < COMPONENT_LEDGER, "slice " + slice + ": " + model.components().get(c) + " ledger " + error);
            }
            double error = Math.abs(ownedEnergy(graph) - initialEnergy - externalEnergy) / Math.max(1, Math.abs(initialEnergy));
            assertTrue(error < ENERGY_LEDGER, "slice " + slice + ": energy ledger " + error);
        }
        assertTrue(fed[0] > 0 && fed[1] > 0, "crude and water entered: " + fed[0] + " " + fed[1]);
        assertTrue(oil[0] > 0 && brine[1] > 0, "oil left on top, brine low: " + oil[0] + " " + brine[1]);
        assertEquals(0, oil[1] + oil[2], "the top outlet draws the oil layer alone");
        assertEquals(0, brine[0] + brine[2], "the brine outlet draws the water layer alone");
    }
}
