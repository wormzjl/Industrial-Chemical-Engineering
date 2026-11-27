package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.column.v3.V3ColumnPresets;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The test world's warm wait judges V-101 against its mixed inlet temperature ((r4) of batch 2026-11-26-desalter-unit, the
 * owner's (k2)): the design's crude at the startup heater's set outlet mixed with its wash water at its share and
 * temperature. The mix closes its energy and stands between its two inlets.
 */
final class DesalterMixedInletTest {
    @Test void theMixedInletClosesItsEnergyBetweenItsTwoInlets() {
        var catalog = MaterialCatalog.bundled();
        String network = catalog.presets().network().packageId();
        MaterialRuntime.with(catalog, network, () -> {
            var model = FluidThermodynamics.forNetwork(catalog, network);
            var design = V3ColumnPresets.input(catalog.presets().column(catalog.presets().network().defaultColumnPreset()), catalog);
            // V-101's pressure as the start first reads it: the sheet's set.
            double p = CrudeUnitPlant.DESALTER_PRESSURE;
            double t = CrudeUnitPlant.Rig.mixedInlet(model, design, p);
            // The same mix by hand: each inlet's fluid enthalpy at its own temperature, their sum at the mix's.
            var ids = model.components();
            double[] crude = new double[ids.size()], flows = design.feedComponentMolarFlowsMolPerSecond();
            for (int c = 0; c < flows.length; c++) {
                int i = ids.indexOf(design.componentBasis().componentId(c));
                if (i >= 0) crude[i] += flows[c];
            }
            int water = ids.indexOf("Water");
            double[] mw = model.molecularWeights();
            double oil = 0;
            for (int i = 0; i < crude.length; i++) if (i != water) oil += crude[i] * mw[i];
            double[] wash = new double[crude.length], both = crude.clone();
            wash[water] = CrudeUnitPlant.WASH_SHARE * oil / mw[water];
            both[water] += wash[water];
            double in = model.flashTP(CrudeUnitPlant.STARTUP_OUTLET, p, crude.clone(), () -> {}).fluidEnthalpy()
                    + model.flashTP(CrudeUnitPlant.WATER_TEMPERATURE, p, wash.clone(), () -> {}).fluidEnthalpy();
            double out = model.flashTP(t, p, both.clone(), () -> {}).fluidEnthalpy();
            System.out.printf(Locale.ROOT, "mixed inlet gate: %.3f K at %.0f kPa; oil %.4f kg/s, wash %.4f mol/s; enthalpy in %.6e J/s, out %.6e J/s%n",
                    t, p / 1e3, oil, wash[water], in, out);
            assertTrue(t > CrudeUnitPlant.WATER_TEMPERATURE && t < CrudeUnitPlant.STARTUP_OUTLET, "between the two inlets: " + t);
            assertEquals(in, out, 1e-6 * Math.abs(in), "the mix closes its energy");
            assertTrue(CrudeUnitPlant.STARTUP_OUTLET - t > 1, "the cold wash takes the mix under the heater's outlet: " + t);
            return null;
        });
    }
}
