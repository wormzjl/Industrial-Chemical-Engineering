package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A closed drum of gas over water while its water freezes (fault 29 of batch 2026-12-23-test-world-hydroprocessing). A cold
 * separator let down from 145 to 81 bar cools its hydrogen by expansion, from 45 C to some 269 K; its water gives the gas heat and starts
 * to freeze. From then on water and ice stand together, and the drum on water's melting line: 272.56 K at 81 bar, 273.02 K at 19
 * bar. The heat taken moves the ice, hardly the temperature. At a fixed temperature the volume steps there, from
 * the water's to the ice's; the search refused every state inside that step.
 */
class MeltingLineVesselTest {
    private final FluidThermodynamics model = FluidTestSupport.networkModel();

    private double[] feed(Object... pairs) {
        double[] n = new double[model.componentCount()];
        for (int k = 0; k < pairs.length; k += 2) {
            int i = model.components().indexOf((String) pairs[k]);
            assertTrue(i >= 0, pairs[k] + " in " + model.components());
            n[i] = ((Number) pairs[k + 1]).doubleValue();
        }
        return n;
    }

    /** The drum chilled from its water's last liquid state to its last water, in equal steps of energy: ice grows, the drum stays on the melting line. */
    private void freezes(String label, double pressure, boolean sour, double... n) {
        var ice = model.crystalSolids().all().stream().filter(c -> model.components().get(c.component()).equals("Water")).findFirst().orElseThrow();
        int k = model.crystalSolids().all().indexOf(ice);
        double line = 273.16 - 7.4e-8 * pressure, volume = model.flashTP(line, pressure, n, () -> {}).volume();
        double energy = model.flashTP(line, pressure, n, () -> {}).internalEnergy(), latent = 6010 * n[ice.component()];
        double before = 0, warmest = 0, coldest = 1000;
        for (int s = 1; s <= 19; s++) {
            double u = energy - latent * s / 20;
            var answer = model.crystalsAtVolume(n, u, volume, Double.NaN, Double.NaN, true, () -> {});
            double frozen = answer.crystalMoles()[k];
            System.out.printf(Locale.ROOT, "MELTING_LINE %s %d/20: %.4f K, %.0f Pa, ice %.4f of the water%n", label, s, answer.temperature(), answer.pressure(), frozen / n[ice.component()]);
            assertTrue(frozen > before && frozen < n[ice.component()], label + ": the ice grows with the heat taken: " + frozen + " after " + before);
            double pure = 273.16 - 7.4e-8 * answer.pressure();
            if (sour) assertTrue(answer.temperature() < pure, label + ": what the water holds lowers its freezing point: " + answer.temperature() + " under " + pure);
            else assertEquals(pure, answer.temperature(), 0.02, label + ": on the melting line");
            before = frozen;
            warmest = Math.max(warmest, answer.temperature());
            coldest = Math.min(coldest, answer.temperature());
            // The refresh of a drum that holds this energy ends in the same state, its own books kept.
            var start = model.flashTP(answer.temperature(), answer.pressure(), n, () -> {});
            var drum = new PassiveNetwork.Reservoir(1, 0, start, PassiveNetwork.NodeKind.RESERVOIR,
                    new PassiveNetwork.Inventory(volume, PhaseLayout.totalAmounts(start), u, SolidInventory.EMPTY).withRigid(true));
            var after = InventoryEquilibrium.refresh(new PassiveNetwork(List.of(drum), List.of()), model, () -> {}).graph().reservoirs().getFirst();
            assertEquals(answer.temperature(), after.state().temperature(), 0.02, label + ": the drum's temperature");
            assertEquals(volume, after.state().volume(), 1e-8 * volume, label + ": the drum is full");
            double water = after.inventory().moles()[ice.component()], solid = 0;
            for (var population : after.inventory().solids().crystals()) solid += ice.moles(population.massKg());
            assertEquals(n[ice.component()], water + solid, 1e-9 * n[ice.component()], label + ": the water is kept");
            // The drum counts its ice with the ice record's constants, the search with the engine's crystal.
            assertEquals(frozen, solid, 0.02 * frozen, label + ": the drum's ice");
        }
        if (!sour) assertTrue(warmest - coldest < 0.05, label + ": the drum hardly cools while it freezes: " + warmest + " to " + coldest);
    }

    /** U-400's cold separator, 81 bar, before the oil: the loop's hydrogen with its nitrogen and methane over the wash water. */
    @Test void hydrogenOverWaterAt81Bar() {
        freezes("81 bar", 81e5, false, feed("Hydrogen", 60000, "Nitrogen", 30, "Methane", 30, "Water", 30000));
    }

    /** The same with the oil in: recycle gas with hydrogen sulfide over sour water. */
    @Test void hydrogenOverSourWaterAt81Bar() {
        freezes("81 bar, sour", 81e5, true, feed("Hydrogen", 60000, "Methane", 4000, "HydrogenSulfide", 1500, "Water", 30000));
    }

    /** The same with its oil: four phases while the water freezes. */
    @Test void hydrogenOverOilAndWaterAt81Bar() {
        freezes("81 bar with oil", 81e5, true, feed("Hydrogen", 60000, "Methane", 4000, "HydrogenSulfide", 1500, "N-hexane", 9000, "Water", 30000));
    }

    /** U-300's cold separator, 19 bar: the first case met. */
    @Test void hydrogenOverWaterAt19Bar() {
        freezes("19 bar", 19e5, false, feed("Hydrogen", 14000, "Water", 40000));
    }
}
