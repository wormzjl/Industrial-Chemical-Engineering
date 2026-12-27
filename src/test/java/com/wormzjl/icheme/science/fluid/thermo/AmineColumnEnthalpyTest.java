package com.wormzjl.icheme.science.fluid.thermo;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.wormzjl.icheme.science.column.v3.V3AmineTestInputs;
import com.wormzjl.icheme.science.column.v3.V3AmineTestInputs.Solvent;
import com.wormzjl.icheme.science.column.v3.V3Chemistry;
import com.wormzjl.icheme.science.column.v3.thermo.V3AqueousProperties;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.solute.AmineLaw;
import com.wormzjl.icheme.science.solute.AmineLaw.Species;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel.Root;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The enthalpy an amine column reads against the network's (package C2 of batch 2026-12-25-amine-absorption): the same but for
 * water, which the network corrects to the steam tables ({@code WaterShare}) and every column reads from the cubic.
 */
class AmineColumnEnthalpyTest {
    private static final String PACKAGE = "icheme:refinery";
    private static final double PASCAL = 2.0e5, WATER_KG_PER_MOL = 0.0180153;
    private static final int WATER = 0, AMINE = 1, CARBON_DIOXIDE = 2, HYDROGEN_SULFIDE = 3;

    /**
     * The apparent liquid's enthalpy is the network's on the true composition, which this test splits by the plan's formula,
     * less water's correction, read on pure water. What is left is the network's volume translation, proportional to the
     * pressure: at 2 bar 21 J per mole of diethanolamine's bound carbon dioxide, 1.0 to 1.6 J per mole of these liquids.
     */
    @Test
    void theLiquidsEnthalpyIsTheNetworksOnTheTrueComposition() {
        for (Solvent solvent : List.of(V3AmineTestInputs.MEA, V3AmineTestInputs.DEA, V3AmineTestInputs.MDEA)) {
            var model = V3AqueousProperties.of(V3AmineTestInputs.regenerator(solvent, 30.0, 0.45, 0.05, 373.15, 20, 3, PASCAL, 7.5e6));
            var workspace = model.newWorkspace();
            var ids = new ArrayList<>(solvent.basis().componentIds());
            ids.addAll(List.of(V3Chemistry.boundCarbonDioxide(solvent.amine()), V3Chemistry.boundHydrogenSulfide(solvent.amine()), "Nitrogen"));
            ids.remove("Water");
            var network = FluidThermodynamics.forNetwork(MaterialCatalog.bundled().restrict(PACKAGE, ids), PACKAGE);
            var order = network.components();
            var state = new AmineLaw.State();
            var law = solvent == V3AmineTestInputs.MEA ? AmineLaw.MEA : solvent == V3AmineTestInputs.DEA ? AmineLaw.DEA : AmineLaw.MDEA;
            for (double celsius : new double[] {40, 80, 120}) for (double carbon : new double[] {0.1, 0.45}) for (double sulfur : new double[] {0.05, 0.3}) {
                double kelvin = 273.15 + celsius;
                double[] x = solvent.moles(carbon, sulfur, 1e-4);
                double total = Arrays.stream(x).sum();
                for (int c = 0; c < x.length; c++) x[c] /= total;
                double kilograms = x[WATER] * WATER_KG_PER_MOL;
                AmineLaw.solve(law, kelvin, x[AMINE] / kilograms, x[CARBON_DIOXIDE] / kilograms, x[HYDROGEN_SULFIDE] / kilograms, state);
                double boundCarbon = x[CARBON_DIOXIDE] - state.molality(Species.CARBON_DIOXIDE) * kilograms;
                double boundSulfur = x[HYDROGEN_SULFIDE] - state.molality(Species.HYDROGEN_SULFIDE) * kilograms;
                double[] amounts = new double[order.size()];
                for (int c = 0; c < x.length; c++) amounts[order.indexOf(solvent.basis().componentIds().get(c))] = x[c];
                amounts[order.indexOf(solvent.amine())] -= boundCarbon + boundSulfur;
                amounts[order.indexOf("CarbonDioxide")] -= boundCarbon;
                amounts[order.indexOf("HydrogenSulfide")] -= boundSulfur;
                amounts[order.indexOf(V3Chemistry.boundCarbonDioxide(solvent.amine()))] = boundCarbon;
                amounts[order.indexOf(V3Chemistry.boundHydrogenSulfide(solvent.amine()))] = boundSulfur;
                double expected = network.state(kelvin, PASCAL, new double[amounts.length], new double[amounts.length], amounts).enthalpy();
                double[] water = new double[amounts.length];
                water[order.indexOf("Water")] = 1;
                double correction = network.state(kelvin, PASCAL, new double[water.length], new double[water.length], water).enthalpy()
                        - model.molarEnthalpy(kelvin, PASCAL, new double[] {1, 0, 0, 0, 0}, Root.LIQUID, workspace);
                assertEquals(76, correction, 8, "J per mole of water at " + celsius + " °C");
                assertEquals(expected - x[WATER] * correction, model.molarEnthalpy(kelvin, PASCAL, x, Root.LIQUID, workspace), 2,
                        solvent.amine() + " " + celsius + " °C, " + carbon + ", " + sulfur);
            }
        }
    }
}
