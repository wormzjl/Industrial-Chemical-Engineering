package com.wormzjl.icheme.science.column.v3;

import static com.wormzjl.icheme.science.column.v3.V3SourWaterTestInputs.AMMONIA;
import static com.wormzjl.icheme.science.column.v3.V3SourWaterTestInputs.CARBON_DIOXIDE;
import static com.wormzjl.icheme.science.column.v3.V3SourWaterTestInputs.HYDROGEN_SULFIDE;
import static com.wormzjl.icheme.science.column.v3.V3SourWaterTestInputs.METHANE;
import static com.wormzjl.icheme.science.column.v3.V3SourWaterTestInputs.WATER;
import static com.wormzjl.icheme.science.column.v3.V3SourWaterTestInputs.WATER_KG_PER_MOL;
import static com.wormzjl.icheme.science.column.v3.V3SourWaterTestInputs.moles;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties;
import com.wormzjl.icheme.science.column.v3.thermo.V3FeedPhase;
import com.wormzjl.icheme.science.column.v3.thermo.V3FugacityResult;
import com.wormzjl.icheme.science.column.v3.thermo.V3PengRobinsonThermo;
import com.wormzjl.icheme.science.column.v3.thermo.V3AqueousProperties;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoWorkspace;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.aqueous.AqueousLaw;
import com.wormzjl.icheme.science.aqueous.AqueousPlan;
import com.wormzjl.icheme.science.aqueous.AqueousState;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel.Root;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The property model of a sour water column (package C2b of batch 2026-12-25-amine-absorption): the law's fugacities for ammonia,
 * hydrogen sulfide and carbon dioxide, the cubic's on the molecular composition for the rest.
 */
class V3SourWaterPropertiesTest {
    private static final double PASCAL = 1.6e5;
    /** Strong anion and cation, mol per kg of water. */
    private static final double[][] STRONG = {{0, 0}, {0.01, 0}, {0, 0.01}, {0.02, 0.05}};

    private static V3AqueousProperties model(double... strong) {
        return V3AqueousProperties.of(V3SourWaterTestInputs.reference(3).withChemistry(new V3Chemistry(strong[0], strong[1], false)));
    }

    private static double[] normalized(double[] amounts) {
        double total = Arrays.stream(amounts).sum();
        return Arrays.stream(amounts).map(amount -> amount / total).toArray();
    }

    @Test
    void theGasFugacitiesAreTheLaws() {
        var state = new AqueousState();
        for (double[] strong : STRONG) {
            var model = model(strong);
            var workspace = model.newWorkspace();
            for (double celsius : new double[] {40, 85, 115}) for (double[] kilogram : new double[][] {moles(0.3, 0.2, 0, 0), moles(0.01, 0.001, 0, 1e-3),
                    moles(1, 1, 0.05, 0), moles(6, 2, 0.3, 0)}) {
                double[] x = normalized(kilogram);
                double kelvin = 273.15 + celsius, kilograms = x[WATER] * WATER_KG_PER_MOL;
                var liquid = model.fugacity(kelvin, PASCAL, x, Root.LIQUID, workspace);
                law(kelvin, x, kilograms, strong[0], strong[1], state);
                String at = celsius + " °C " + Arrays.toString(kilogram) + Arrays.toString(strong);
                for (int gas : new int[] {AMMONIA, HYDROGEN_SULFIDE, CARBON_DIOXIDE}) if (x[gas] > 0) {
                    double pascal = state.pressure(place(gas));
                    assertEquals(pascal, fugacity(liquid, x, gas), 1e-12 * pascal, at);
                }
            }
        }
    }

    private static AqueousPlan plan() {
        return MaterialCatalog.bundled().aqueousPlan(V3SourWaterTestInputs.BASIS.componentIds());
    }

    private static int place(int component) {
        return plan().masterOf(V3SourWaterTestInputs.BASIS.componentIds().get(component));
    }

    /** The one water chemistry on a liquid of {@code x} in {@code kilograms} of water. */
    private static void law(double kelvin, double[] x, double kilograms, double anion, double cation, AqueousState state) {
        double[] totals = new double[plan().size()];
        for (int gas : new int[] {AMMONIA, HYDROGEN_SULFIDE, CARBON_DIOXIDE}) totals[place(gas)] = Math.max(1e-14, x[gas] / kilograms);
        AqueousLaw.solve(plan(), kelvin, totals, null, anion, cation, state);
    }

    private static double fugacity(V3FugacityResult phase, double[] x, int component) {
        return Math.exp(phase.logFugacityCoefficient(component)) * x[component] * PASCAL;
    }

    /**
     * Water, methane and the enthalpy are the network's cubic on the molecules: the ions are no component of it, so the enthalpy of
     * the apparent mole is that of its molecules alone.
     */
    @Test
    void theRestIsTheCubicOnTheMolecules() {
        var ids = new ArrayList<>(V3SourWaterTestInputs.BASIS.componentIds());
        ids.remove("Water");
        var view = MaterialCatalog.bundled().restrict(V3AmineTestInputs.PACKAGE_ID, ids).withWater(V3AmineTestInputs.PACKAGE_ID);
        MaterialRuntime.with(view, V3AmineTestInputs.PACKAGE_ID, () -> {
            var cubic = V3PengRobinsonThermo.fromRegisteredPackage(V3AmineTestInputs.PACKAGE_ID);
            var held = cubic.componentBasis().componentIds();
            var state = new AqueousState();
            var model = model(0.01, 0);
            for (double kelvin : new double[] {323.15, 388.15}) for (double[] kilogram : new double[][] {moles(0.3, 0.2, 0.05, 1e-3), moles(5, 2, 0, 1e-3)}) {
                double[] x = normalized(kilogram), molecules = new double[held.size()];
                double kilograms = x[WATER] * WATER_KG_PER_MOL;
                law(kelvin, x, kilograms, 0.01, 0, state);
                molecules[held.indexOf("Water")] = x[WATER];
                molecules[held.indexOf("Methane")] = x[METHANE];
                molecules[held.indexOf("Ammonia")] = state.molecule(place(AMMONIA)) * kilograms;
                molecules[held.indexOf("HydrogenSulfide")] = state.molecule(place(HYDROGEN_SULFIDE)) * kilograms;
                molecules[held.indexOf("CarbonDioxide")] = x[CARBON_DIOXIDE] == 0 ? 0 : state.molecule(place(CARBON_DIOXIDE)) * kilograms;
                double[] truth = normalized(molecules);
                double total = Arrays.stream(molecules).sum();
                var expected = cubic.fugacity(kelvin, PASCAL, truth, Root.LIQUID, cubic.newWorkspace());
                var liquid = model.fugacity(kelvin, PASCAL, x, Root.LIQUID, model.newWorkspace());
                for (int c : new int[] {WATER, METHANE}) {
                    int place = held.indexOf(V3SourWaterTestInputs.BASIS.componentIds().get(c));
                    assertEquals(Math.log(truth[place]) + expected.logFugacityCoefficient(place), Math.log(x[c]) + liquid.logFugacityCoefficient(c), 1e-10);
                }
                assertEquals(total * expected.molarEnthalpyJoulesPerMol(), liquid.molarEnthalpyJoulesPerMol(), 1e-7 * Math.abs(liquid.molarEnthalpyJoulesPerMol()));
            }
            return null;
        });
    }

    /**
     * Feeds of 2 to 98 % water from 85 to 140 °C and 1.2 to 10 bar, whatever their gas: each splits with both phases at one fugacity
     * or is one phase. Colder than that, a feed of little water and much ammonium bisulfide has no solution: it would be a solid.
     */
    @Test
    void theFlashAgreesWithTheFugacities() {
        var model = model(0, 0);
        var workspace = model.newWorkspace();
        int split = 0;
        for (double kelvin : new double[] {358.15, 378.15, 413.15}) for (double pascal : new double[] {1.2e5, 3e5, 1e6}) for (double water : new double[] {0.02, 0.3, 0.6, 0.98})
            for (double base : new double[] {0, 0.02, 0.5, 0.98, 1}) for (double carbon : new double[] {0, 0.1}) for (double methane : new double[] {0, 0.5}) {
                double gas = (1 - water) * (1 - methane), acid = gas * (1 - base);
                double[] z = {water, gas * base, acid * (1 - carbon), acid * carbon, (1 - water) * methane};
                String at = kelvin + " K " + pascal + " Pa " + Arrays.toString(z);
                if (kelvin < 370 && pascal > 5e5 && water < 0.6) continue;
                var flash = model.flashTP(kelvin, pascal, z, workspace);
                if (flash.phase() != V3FeedPhase.TWO_PHASE) continue;
                split++;
                double[] x = flash.liquidComposition(), y = flash.vaporComposition();
                var liquid = model.fugacity(kelvin, pascal, x, Root.LIQUID, workspace);
                var vapor = model.fugacity(kelvin, pascal, y, Root.VAPOR, workspace);
                for (int c = 0; c < z.length; c++) {
                    assertEquals(z[c], (1 - flash.vaporFraction()) * x[c] + flash.vaporFraction() * y[c], 1e-12, at);
                    if (z[c] > 0) assertEquals(Math.log(y[c]) + vapor.logFugacityCoefficient(c), Math.log(x[c]) + liquid.logFugacityCoefficient(c), 1e-10, at);
                }
                assertEquals((1 - flash.vaporFraction()) * liquid.molarEnthalpyJoulesPerMol() + flash.vaporFraction() * vapor.molarEnthalpyJoulesPerMol(),
                        flash.molarEnthalpyJoulesPerMol(), 1e-6, at);
            }
        assertTrue(split > 200, "split " + split);
        assertEquals(V3FeedPhase.LIQUID, model.flashTP(313.15, PASCAL, moles(0.3, 0.2, 0, 0), workspace).phase());
        assertEquals(V3FeedPhase.VAPOR, model.flashTP(400, PASCAL, new double[] {0.4, 0.3, 0.3, 0, 0}, workspace).phase());
    }

    /** Central differences at two steps agree: the law's tolerance leaves no noise in a Jacobian. */
    @Test
    void theModelIsSmoothInFlowsAndTemperature() {
        for (double[] strong : STRONG) {
            var model = model(strong);
            var workspace = model.newWorkspace();
            for (double[] kilogram : new double[][] {moles(0.3, 0.2, 0.05, 1e-3), moles(0.015, 0.0005, 0, 0), moles(6, 2, 0, 0), moles(0.05, 1, 0, 0), moles(0, 0, 0, 0)}) {
                double[] x = normalized(kilogram);
                for (double kelvin : new double[] {323.15, 388.15}) for (int variable = 0; variable <= x.length; variable++) {
                    if (variable < x.length && x[variable] == 0) continue;
                    double[] fine = slopes(model, x, kelvin, variable, 1e-5, workspace), coarse = slopes(model, x, kelvin, variable, 1e-4, workspace);
                    for (int row = 0; row < fine.length; row++) {
                        double floor = row < x.length ? 1e-3 : 10;
                        assertEquals(coarse[row], fine[row], 1e-4 * Math.max(floor, Math.abs(coarse[row])),
                                Arrays.toString(kilogram) + Arrays.toString(strong) + " " + kelvin + " K, row " + row + ", variable " + variable);
                    }
                }
            }
        }
    }

    private static double[] slopes(V3ColumnProperties model, double[] x, double kelvin, int variable, double step, V3ThermoWorkspace workspace) {
        double[][] values = new double[2][];
        for (int side = 0; side < 2; side++) {
            double signed = side == 0 ? step : -step;
            double[] moved = x.clone();
            if (variable < x.length) moved[variable] *= Math.exp(signed);
            var liquid = model.fugacity(variable < x.length ? kelvin : kelvin + signed, PASCAL, moved, Root.LIQUID, workspace);
            values[side] = Arrays.copyOf(liquid.logFugacityCoefficients(), x.length + 1);
            values[side][x.length] = liquid.molarEnthalpyJoulesPerMol();
        }
        double[] slopes = new double[x.length + 1];
        for (int row = 0; row < slopes.length; row++) slopes[row] = (values[0][row] - values[1][row]) / (2 * step);
        return slopes;
    }

    /** Any total zero, all of them, little water or none, both strong ions, and far outside the temperatures: always a value. */
    @Test
    void everyLiquidIsFinite() {
        for (double[] strong : STRONG) {
            var model = model(strong);
            var workspace = model.newWorkspace();
            for (double[] x : new double[][] {moles(0, 0, 0, 0), moles(0.3, 0, 0, 0), moles(0, 0.3, 0, 0), moles(0, 0, 0.3, 0), moles(0.3, 0.3, 0.3, 0.1), moles(60, 30, 30, 0),
                    {1e-7, 0.5, 0.2, 0.2, 0.1}, {0, 1, 0, 0, 0}, {0, 0, 1, 0, 0}, {0, 0, 0, 0, 1}}) {
                for (double kelvin : new double[] {250, 313.15, 393.15, 500}) {
                    var liquid = model.fugacity(kelvin, PASCAL, x, Root.LIQUID, workspace);
                    for (double value : liquid.logFugacityCoefficients()) assertTrue(Double.isFinite(value), Arrays.toString(x));
                    assertTrue(Double.isFinite(liquid.molarEnthalpyJoulesPerMol()), Arrays.toString(x));
                    double density = model.liquidDensityKgPerCubicMetre(kelvin, x, workspace);
                    assertTrue(density > 0 && Double.isFinite(density), Arrays.toString(x));
                }
            }
        }
        var model = model(0, 0);
        var workspace = model.newWorkspace();
        assertNull(model.liquidNotice(358.15, moles(6, 2, 0, 0), workspace));
        assertEquals("holds too little water for its chemistry", model.liquidNotice(358.15, new double[] {1e-7, 1, 0, 0, 0}, workspace));
        assertEquals("holds a liquid outside the data of its water's chemistry", model.liquidNotice(323.15, moles(24, 12, 0, 0), workspace));
        assertEquals("holds a liquid outside the data of its water's chemistry", model.liquidNotice(430, moles(0.1, 0, 0, 0), workspace));
    }

    /** Chloride holds ammonia as ammonium and lowers its pressure; sodium sets it free again and holds the sulfide. */
    @Test
    void strongIonsHoldAndFreeAmmonia() {
        double[] x = normalized(moles(0.015, 0.001, 0, 0));
        double[] none = pressures(x, 0, 0), chloride = pressures(x, 0.01, 0), both = pressures(x, 0.01, 0.01), sodium = pressures(x, 0, 0.01);
        assertTrue(chloride[AMMONIA] < 0.5 * none[AMMONIA] && chloride[HYDROGEN_SULFIDE] > 2 * none[HYDROGEN_SULFIDE]);
        assertEquals(none[AMMONIA], both[AMMONIA], 0.05 * none[AMMONIA]);
        assertTrue(sodium[AMMONIA] > none[AMMONIA] && sodium[HYDROGEN_SULFIDE] < 0.5 * none[HYDROGEN_SULFIDE]);
    }

    private static double[] pressures(double[] x, double anion, double cation) {
        var model = model(anion, cation);
        var liquid = model.fugacity(387.15, PASCAL, x, Root.LIQUID, model.newWorkspace());
        double[] pressures = new double[x.length];
        for (int c = 0; c < x.length; c++) pressures[c] = fugacity(liquid, x, c);
        return pressures;
    }

    @Test
    void theSelectorAnswersTheSourWaterModelAndRefusesAWrongAxis() {
        var input = V3SourWaterTestInputs.reference(3);
        var model = assertInstanceOf(V3AqueousProperties.class, V3ColumnProperties.of(input));
        assertTrue(model.datasetRevision().contains("ammonia_set@"), model::datasetRevision);
        var amine = V3AqueousProperties.of(withComponent(input, "Methane", "Diethanolamine"));
        assertTrue(amine.datasetRevision().contains("diethanolamine_pairs@"), amine::datasetRevision);
        assertRefused(withComponent(input, "Methane", "MonoethanolamineCarbonDioxide"), "total gases");
        assertRefused(withComponent(input, "Water", "Nitrogen"), "need Water");
        assertThrows(IllegalArgumentException.class, () -> new V3Chemistry(-0.1, 0, false));
        assertThrows(IllegalArgumentException.class, () -> new V3Chemistry(0, Double.NaN, false));
    }

    private static V3ColumnInput withComponent(V3ColumnInput input, String component, String instead) {
        var ids = new ArrayList<>(input.componentBasis().componentIds());
        ids.set(ids.indexOf(component), instead);
        return new V3ColumnInput(input.schemaVersion(), input.packageId(), input.assayId(), new V3ComponentBasis(ids), input.feedComponentMolarFlowsMolPerSecond(),
                input.feedTemperatureKelvin(), input.stageCount(), input.feedStageNumber(), input.topPressurePascal(), input.stagePressureDropPascal(),
                input.specifications(), List.of(), List.of(), List.of(), input.columnDiameterMetres(), 0, input.chemistry());
    }

    private static void assertRefused(V3ColumnInput input, String words) {
        var refused = assertInstanceOf(V3ColumnOutcome.Failure.class, V3TestInputs.calculate(input));
        assertEquals(V3SolverFailureCode.INVALID_INPUT, refused.code(), refused::toString);
        assertTrue(refused.summary().contains(words), refused::summary);
    }

    /** Both strong ions are part of the request and of its digest. */
    @Test
    void theStrongIonsArePartOfTheRequest() {
        var input = V3SourWaterTestInputs.reference(3);
        var salted = input.withChemistry(new V3Chemistry(0.01, 0, false));
        assertNotEquals(input, salted);
        assertEquals(input, salted.withChemistry(new V3Chemistry(-0.0, 0, false)));
        var digests = List.of(input, salted, input.withChemistry(new V3Chemistry(0, 0.01, false)), input.withChemistry(null)).stream().map(request ->
                V3InputDigest.of(V3ColumnProblemResolver.resolve(request, V3CondenserPhaseBranch.TWO_PHASE), "f", "p", "a").hexadecimalSha256()).distinct().toList();
        assertEquals(4, digests.size());
    }
}
