package com.wormzjl.icheme.science.material;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.thermo.HydrocarbonModel;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel.Root;
import com.wormzjl.icheme.science.thermo.phase.EquilibriumRequest;
import com.wormzjl.icheme.science.thermo.phase.EquilibriumResult;
import com.wormzjl.icheme.science.thermo.phase.FluidTpEquilibrium;
import com.wormzjl.icheme.science.thermo.phase.PackageBinding;
import com.wormzjl.icheme.science.thermo.phase.PhaseAmounts;
import com.wormzjl.icheme.science.thermo.phase.PhaseCompetition;
import com.wormzjl.icheme.science.thermo.phase.PhaseKind;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The shipped amines and their bound-gas compounds (batch 2026-12-25-amine-absorption, K1) in the reference solutions, MEA
 * and DEA 30 wt%, MDEA 50 wt%: one aqueous liquid that keeps the bound compound, Weiland, Dingman and Cronin's (1998)
 * densities and heat capacities, and the heat of absorption in the compounds' enthalpy.
 */
final class AmineRecordsTest {
    private static final String PACKAGE = "icheme:refinery", WATER = "Water";
    private static final double BAR = 1e5, KELVIN = 273.15;
    private static final String[] GASES = {"CarbonDioxide", "HydrogenSulfide"};

    /** Weight percent; loading and g/mL, loading and J/(g K), at 25 C with carbon dioxide; kJ/mol for each gas. */
    private record Solution(String amine, double percent, double[][] density, double[][] heatCapacity, double[] heat) {}

    private static final List<Solution> SOLUTIONS = List.of(
            new Solution("Monoethanolamine", 30, new double[][] {{0, 1.013}, {0.25, 1.065}, {0.5, 1.117}}, new double[][] {{0, 3.734}, {0.3, 3.457}, {0.5, 3.359}}, new double[] {-85, -48}),
            new Solution("Diethanolamine", 30, new double[][] {{0, 1.035}, {0.25, 1.064}, {0.5, 1.094}}, new double[][] {{0, 3.778}, {0.3, 3.565}, {0.5, 3.474}}, new double[] {-68, -42}),
            new Solution("Methyldiethanolamine", 50, new double[][] {{0, 1.044}, {0.25, 1.084}, {0.5, 1.124}}, new double[][] {{0, 3.407}, {0.3, 3.163}, {0.5, 3.094}}, new double[] {-55, -35}));

    /** The network's model and the engine on one short compound list of the shipped package. */
    private static final class Model {
        final FluidThermodynamics network;
        final FluidTpEquilibrium engine;
        final List<String> basis;
        final double[] mass;
        final Solution solution;

        Model(Solution solution, String... others) {
            this.solution = solution;
            var ids = new ArrayList<>(List.of(others));
            ids.add(solution.amine);
            for (String gas : GASES) ids.add(solution.amine + gas);
            var view = MaterialCatalog.bundled().restrict(PACKAGE, ids);
            network = FluidThermodynamics.forNetwork(view, PACKAGE);
            engine = PackageBinding.derivedEquilibrium(view.withWater(PACKAGE), PACKAGE);
            basis = network.components();
            mass = network.molecularWeights();
        }

        int index(String id) { return basis.indexOf(id); }

        /** Moles per mole of amine, bound and free, {@code loading} of it bound to {@code gas}. */
        double[] liquid(String gas, double loading) {
            double[] n = new double[basis.size()];
            n[index(WATER)] = (100 - solution.percent) / mass[index(WATER)] * mass[index(solution.amine)] / solution.percent;
            n[index(solution.amine)] = 1 - loading;
            n[index(solution.amine + gas)] += loading;
            return n;
        }

        double grams(double[] n) { double m = 0; for (int i = 0; i < n.length; i++) m += 1000 * n[i] * mass[i]; return m; }
        FluidThermodynamics.State state(double t, double p, double[] n) { return network.state(t, p, new double[n.length], new double[n.length], n); }

        EquilibriumResult flash(double t, double p, double[] n) {
            var result = engine.tp(EquilibriumRequest.tp(t, p, basis, n, PhaseCompetition.FLUID_ONLY));
            assertTrue(result.converged(), solution.amine + ": " + result.detail());
            return result;
        }
    }

    private static boolean dense(PhaseAmounts q) { return q.kind() == PhaseKind.LIQUID || q.kind() == PhaseKind.FLUID && q.traits().reducedDensity() > 1; }

    /** Binding makes no mass: each bound compound weighs what its amine and its gas weigh. */
    @Test void aBoundCompoundWeighsWhatItsPartsWeigh() {
        for (var solution : SOLUTIONS) for (String gas : GASES) {
            var m = new Model(solution, gas);
            double parts = m.mass[m.index(solution.amine)] + m.mass[m.index(gas)];
            assertEquals(parts, m.mass[m.index(solution.amine + gas)], 1e-15 * parts, solution.amine + gas);
        }
    }

    @Test void theSolutionIsOneAqueousLiquidUnderATreatedGasAndKeepsItsBoundGas() {
        for (var solution : SOLUTIONS) {
            var m = new Model(solution, "Hydrogen", "Methane");
            for (String gas : GASES) for (double loading : new double[] {0, 0.3}) {
                String at = solution.amine + " " + gas + " " + loading;
                double[] n = m.liquid(gas, loading);
                double total = 0;
                for (double v : n) total += v;
                int bound = m.index(solution.amine + gas), water = m.index(WATER);
                double[] fed = n.clone();
                fed[m.index("Hydrogen")] = 0.9 * total;
                fed[m.index("Methane")] = 0.1 * total;
                var cold = m.flash(40 + KELVIN, 50 * BAR, fed).phases();
                assertEquals(2, cold.size(), at + ": " + cold);
                var liquids = cold.stream().filter(AmineRecordsTest::dense).toList();
                assertEquals(1, liquids.size(), at);
                assertTrue(liquids.getFirst().amount(water) > 0.99 * fed[water], at + ": the water is in it");
                assertTrue(liquids.getFirst().amount(bound) >= fed[bound] * (1 - 1e-9), at + ": so is the bound gas");
                for (var q : m.flash(130 + KELVIN, 1.5 * BAR, n).phases())
                    if (!dense(q)) assertTrue(q.amount(bound) < 1e-9 * q.total(), at + ": bound in the vapour " + q.amount(bound) / q.total());
            }
        }
    }

    @Test void theSolutionsHaveTheirMeasuredDensityAndHeatCapacity() {
        for (var solution : SOLUTIONS) {
            var m = new Model(solution, "Hydrogen");
            for (double[] row : solution.density) {
                double[] n = m.liquid("CarbonDioxide", row[0]);
                double own = m.grams(n) / (1e6 * m.state(298.15, 101_325, n).volume());
                assertEquals(row[1], own, 0.02 * row[1], solution.amine + " g/mL at loading " + row[0]);
            }
            for (double[] row : solution.heatCapacity) {
                double[] n = m.liquid("CarbonDioxide", row[0]);
                double own = (m.state(298.65, 101_325, n).enthalpy() - m.state(297.65, 101_325, n).enthalpy()) / m.grams(n);
                assertEquals(row[1], own, 0.05 * row[1], solution.amine + " J/(g K) at loading " + row[0]);
            }
        }
    }

    /** Binding 0.01 mol of gas at a loading of 0.3 and 80 C, at 5 bar: the liquid's enthalpy after less before, less the ideal gas's. */
    @Test void bindingTheGasReleasesItsHeatOfAbsorption() {
        double t = 80 + KELVIN, step = 0.01;
        for (var solution : SOLUTIONS) for (int g = 0; g < 2; g++) {
            var m = new Model(solution, GASES[g]);
            double[] before = m.liquid(GASES[g], 0.3), after = m.liquid(GASES[g], 0.3 + step);
            double released = (m.state(t, 5 * BAR, after).enthalpy() - m.state(t, 5 * BAR, before).enthalpy()) / step
                    - m.network.hydrocarbon.idealGasEnthalpy(m.index(GASES[g]), t);
            assertEquals(solution.heat[g], released / 1000, 1, solution.amine + " with " + GASES[g] + ", kJ/mol");
        }
    }

    /** The field on the network's model of a liquid mixture: the enthalpy falls by the mole fraction times the offset, the fugacities keep their bits. */
    @Test void anEnthalpyOffsetIsInTheMixturesEnthalpyAndNotInItsFugacities() {
        double offset = -30_000;
        var resources = new LinkedHashMap<>(MaterialCatalog.bundled().resources());
        String path = "data/icheme/materials/properties/chemsep_ethanol.json";
        var record = JsonParser.parseString(resources.get(path)).getAsJsonObject();
        record.addProperty("enthalpy_offset_j_per_mol", offset);
        resources.put(path, record.toString());
        var pair = List.of("N-hexane", "Ethanol");
        double[] z = {0.4, 0.6, 0};
        var before = new HydrocarbonModel(MaterialCatalog.bundled().restrict(PACKAGE, pair), PACKAGE).phase(330, 3e5, z, Root.LIQUID);
        var after = new HydrocarbonModel(MaterialCatalog.parse(resources).restrict(PACKAGE, pair), PACKAGE).phase(330, 3e5, z, Root.LIQUID);
        assertArrayEquals(before.logFugacity(), after.logFugacity(), 0);
        assertEquals(before.molarEnthalpy() + 0.6 * offset, after.molarEnthalpy(), 1e-7);
    }
}
