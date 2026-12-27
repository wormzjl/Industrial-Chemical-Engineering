package com.wormzjl.icheme.science.column.v3;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.column.v3.V3AmineTestInputs.Solvent;
import com.wormzjl.icheme.science.column.v3.thermo.V3AqueousProperties;
import com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties;
import com.wormzjl.icheme.science.column.v3.thermo.V3FeedPhase;
import com.wormzjl.icheme.science.column.v3.thermo.V3FugacityResult;
import com.wormzjl.icheme.science.column.v3.thermo.V3PengRobinsonThermo;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoDerivatives;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoException;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoWorkspace;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.solute.AmineLaw;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel.Root;
import com.wormzjl.icheme.science.thermo.TraceTruncationPolicy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * The property model of an aqueous amine column (package C2 of batch 2026-12-25-amine-absorption): its gas fugacities are the
 * law's, its flash its own fugacities', and it is smooth and finite over the states a column visits. That its enthalpy is the
 * network's on the true composition is {@code AmineColumnEnthalpyTest}, in {@code test}: the column's lane has no network.
 */
class V3AminePropertiesTest {
    private static final double PASCAL = 2.0e5, WATER_KG_PER_MOL = 0.0180153;
    private static final int WATER = 0, AMINE = 1, CARBON_DIOXIDE = 2, HYDROGEN_SULFIDE = 3, METHANE = 4;
    private static final List<Solvent> SOLVENTS = List.of(V3AmineTestInputs.MEA, V3AmineTestInputs.DEA, V3AmineTestInputs.MDEA);

    private static V3ColumnInput input(Solvent solvent) {
        return V3AmineTestInputs.regenerator(solvent, 30.0, 0.45, 0.05, 373.15, 20, 3, PASCAL, 7.5e6);
    }

    private static V3AqueousProperties model(Solvent solvent) { return V3AqueousProperties.of(input(solvent)); }

    private static AmineLaw.Amine law(Solvent solvent) {
        return solvent == V3AmineTestInputs.MEA ? AmineLaw.MEA : solvent == V3AmineTestInputs.DEA ? AmineLaw.DEA : AmineLaw.MDEA;
    }

    private static double[] normalized(double[] amounts) {
        double total = Arrays.stream(amounts).sum();
        return Arrays.stream(amounts).map(amount -> amount / total).toArray();
    }

    @Test
    void theGasFugacitiesAreTheLaws() {
        for (Solvent solvent : SOLVENTS) {
            var law = law(solvent);
            var model = model(solvent);
            var workspace = model.newWorkspace();
            var state = new AmineLaw.State();
            for (double celsius : new double[] {40, 80, 120}) for (double carbon : new double[] {0.1, 0.3, 0.5}) for (double sulfur : new double[] {0, 0.1, 0.3}) {
                double[] x = normalized(solvent.moles(carbon, sulfur, 0));
                double kelvin = 273.15 + celsius, kilograms = x[WATER] * WATER_KG_PER_MOL;
                var liquid = model.fugacity(kelvin, PASCAL, x, Root.LIQUID, workspace);
                AmineLaw.solve(law, kelvin, x[AMINE] / kilograms, x[CARBON_DIOXIDE] / kilograms, x[HYDROGEN_SULFIDE] / kilograms, state);
                String at = solvent.amine() + " " + celsius + " °C, " + carbon + ", " + sulfur;
                assertEquals(state.carbonDioxidePascal, fugacity(liquid, x, CARBON_DIOXIDE), 1e-12 * state.carbonDioxidePascal, at);
                if (sulfur > 0) assertEquals(state.hydrogenSulfidePascal, fugacity(liquid, x, HYDROGEN_SULFIDE), 1e-12 * state.hydrogenSulfidePascal, at);
            }
        }
    }

    private static double fugacity(V3FugacityResult phase, double[] x, int component) {
        return Math.exp(phase.logFugacityCoefficient(component)) * x[component] * PASCAL;
    }

    /**
     * The heat of absorption is in the bound compounds' records: what a mole of gas adds to the solution at 80 °C and loading
     * 0.3, less its ideal gas's enthalpy. The records' enthalpy offsets set it: 85, 68 and 55 kJ/mol of carbon dioxide in MEA,
     * DEA and MDEA, 48, 42 and 35 of hydrogen sulfide (package K1), read over a loading and not at this one, up to 1.3 more.
     */
    @Test
    void theHeatOfAbsorptionIsTheRecords() {
        double[][] measured = {{-85e3, -48e3}, {-68e3, -42e3}, {-55e3, -35e3}};
        for (int s = 0; s < SOLVENTS.size(); s++) {
            Solvent solvent = SOLVENTS.get(s);
            var model = model(solvent);
            var workspace = model.newWorkspace();
            for (int gas : new int[] {CARBON_DIOXIDE, HYDROGEN_SULFIDE}) {
                double[] pure = new double[5];
                pure[gas] = 1;
                double heat = (perAmine(model, solvent, gas, 0.31, workspace) - perAmine(model, solvent, gas, 0.30, workspace)) / 0.01
                        - model.molarEnthalpy(353.15, 1.0, pure, Root.VAPOR, workspace);
                assertEquals(measured[s][gas - CARBON_DIOXIDE], heat, 1.5e3, solvent.amine() + " " + gas);
            }
        }
    }

    private static double perAmine(V3AqueousProperties model, Solvent solvent, int gas, double loading, V3ThermoWorkspace workspace) {
        double[] x = normalized(solvent.moles(gas == CARBON_DIOXIDE ? loading : 0, gas == CARBON_DIOXIDE ? 0 : loading, 0));
        return model.molarEnthalpy(353.15, PASCAL, x, Root.LIQUID, workspace) / x[AMINE];
    }

    /**
     * What the law does not give is the network's cubic on the true composition: the fugacity of water, the free amine and
     * methane there, over the apparent mole fraction each is asked at.
     */
    @Test
    void theOtherFugacitiesAreTheCubicsOnTheTrueComposition() {
        for (Solvent solvent : SOLVENTS) {
            var model = model(solvent);
            var ids = new ArrayList<>(solvent.basis().componentIds());
            ids.add(V3Chemistry.boundCarbonDioxide(solvent.amine()));
            ids.add(V3Chemistry.boundHydrogenSulfide(solvent.amine()));
            ids.remove("Water");
            var view = MaterialCatalog.bundled().restrict(V3AmineTestInputs.PACKAGE_ID, ids).withWater(V3AmineTestInputs.PACKAGE_ID);
            MaterialRuntime.with(view, V3AmineTestInputs.PACKAGE_ID, () -> {
                var cubic = V3PengRobinsonThermo.fromRegisteredPackage(V3AmineTestInputs.PACKAGE_ID);
                var held = cubic.componentBasis().componentIds();
                var state = new AmineLaw.State();
                var law = law(solvent);
                for (double celsius : new double[] {40, 120}) for (double carbon : new double[] {0.1, 0.45}) {
                    double kelvin = 273.15 + celsius;
                    double[] x = normalized(solvent.moles(carbon, 0.1, 1e-2));
                    double kilograms = x[WATER] * WATER_KG_PER_MOL;
                    AmineLaw.solve(law, kelvin, x[AMINE] / kilograms, x[CARBON_DIOXIDE] / kilograms, x[HYDROGEN_SULFIDE] / kilograms, state);
                    double freeCarbon = state.molality(AmineLaw.Species.CARBON_DIOXIDE) * kilograms;
                    double freeSulfur = state.molality(AmineLaw.Species.HYDROGEN_SULFIDE) * kilograms;
                    double[] moles = new double[held.size()];
                    moles[held.indexOf("Water")] = x[WATER];
                    moles[held.indexOf("Methane")] = x[METHANE];
                    moles[held.indexOf("CarbonDioxide")] = freeCarbon;
                    moles[held.indexOf("HydrogenSulfide")] = freeSulfur;
                    moles[held.indexOf(V3Chemistry.boundCarbonDioxide(solvent.amine()))] = x[CARBON_DIOXIDE] - freeCarbon;
                    moles[held.indexOf(V3Chemistry.boundHydrogenSulfide(solvent.amine()))] = x[HYDROGEN_SULFIDE] - freeSulfur;
                    moles[held.indexOf(solvent.amine())] = x[AMINE] - (x[CARBON_DIOXIDE] - freeCarbon) - (x[HYDROGEN_SULFIDE] - freeSulfur);
                    double[] truth = normalized(moles);
                    var expected = cubic.fugacity(kelvin, PASCAL, truth, Root.LIQUID, cubic.newWorkspace());
                    var liquid = model.fugacity(kelvin, PASCAL, x, Root.LIQUID, model.newWorkspace());
                    for (int c : new int[] {WATER, AMINE, METHANE}) {
                        int place = held.indexOf(solvent.basis().componentIds().get(c));
                        assertEquals(Math.log(truth[place]) + expected.logFugacityCoefficient(place), Math.log(x[c]) + liquid.logFugacityCoefficient(c),
                                1e-6, solvent.amine() + " " + celsius + " °C, " + carbon + ", component " + c);
                    }
                }
                return null;
            });
        }
    }

    /** A feed that is mostly gas, whose own composition the law may refuse as a liquid; and one without water, which has no chemistry. */
    @Test
    void aMostlyGaseousFeedFlashesAndADryOneIsRefused() {
        for (Solvent solvent : SOLVENTS) {
            var model = model(solvent);
            var workspace = model.newWorkspace();
            for (double[] z : new double[][] {{0.30, 0.02, 0.68, 0, 0}, {0.30, 0.02, 0.38, 0.30, 0}, {0.60, 0.04, 0.16, 0, 0.20}}) {
                var flash = model.flashTP(373, PASCAL, z, workspace);
                assertEquals(V3FeedPhase.TWO_PHASE, flash.phase(), solvent.amine() + Arrays.toString(z));
                double[] x = flash.liquidComposition(), y = flash.vaporComposition();
                for (int c = 0; c < z.length; c++) {
                    assertEquals(z[c], (1 - flash.vaporFraction()) * x[c] + flash.vaporFraction() * y[c], 1e-12);
                }
                assertTrue(x[CARBON_DIOXIDE] + x[HYDROGEN_SULFIDE] < x[AMINE], "the liquid holds less than a mole of gas per amine");
            }
            assertEquals(V3ThermoException.Code.DOMAIN, assertThrows(V3ThermoException.class,
                    () -> model.flashTP(373, PASCAL, new double[] {0, 0.02, 0.98, 0, 0}, workspace)).code());
        }
    }

    /**
     * At an absorber's 7 to 20 MPa, where a gas's root of the cubic can pass for a liquid's: a solvent is one liquid whatever its
     * loading, a gas without water and amine one vapour, and a solvent with more methane than it dissolves is both.
     */
    @Test
    void aPhaseIsKnownByItsRoleAtAnAbsorbersPressure() {
        for (double pascal : new double[] {7.0e6, 1.45e7, 2.0e7}) for (Solvent solvent : SOLVENTS) {
            var model = model(solvent);
            var workspace = model.newWorkspace();
            for (double celsius : new double[] {40, 70, 120}) {
                for (double[] loaded : new double[][] {{0, 0}, {0.05, 0}, {0.45, 0}, {0, 0.45}}) {
                    var flash = model.flashTP(273.15 + celsius, pascal, solvent.moles(loaded[0], loaded[1], 0), workspace);
                    assertEquals(V3FeedPhase.LIQUID, flash.phase(), solvent.amine() + " " + celsius + " °C " + Arrays.toString(loaded));
                }
                for (double[] gas : new double[][] {{0, 0, 1, 0, 0}, {0, 0, 0.3, 0.7, 0}, {0, 0, 0.03, 0.02, 0.95}}) {
                    assertEquals(V3FeedPhase.VAPOR, model.flashTP(273.15 + celsius, pascal, gas, workspace).phase());
                }
            }
            var both = model.flashTP(313.15, pascal, solvent.moles(0.45, 0, 0.5), workspace);
            assertEquals(V3FeedPhase.TWO_PHASE, both.phase());
            assertTrue(both.vaporComposition()[METHANE] > 0.99 && both.vaporFraction() > 0.02 && both.vaporFraction() < 0.06, pascal + " " +
                    solvent.amine() + " " + both.vaporFraction());
        }
    }

    /**
     * The gas of a treating loop, 47 to 200 bar. A nearly dry one is a vapour: water of 0.1 % has a thirtieth of its saturation at 140 °C
     * and 145 bar. Hydrogen with 2 % water is no liquid. Water with 15 % gas gives that gas off, and no more: the cubic's own liquid water
     * is no vapour.
     */
    @Test
    void aLoopsGasIsAVapourAndItsWaterALiquid() {
        for (Solvent solvent : SOLVENTS) {
            var model = model(solvent);
            var workspace = model.newWorkspace();
            for (double[] dry : new double[][] {{1.45e7, 413, 1e-6, 0.999, 0, 0}, {2.0e7, 303, 1e-6, 0.4895, 0.01, 0.4995},
                    {2.0e7, 393, 1e-9, 0.02937, 0.0006, 0.96903}}) {
                double[] gas = {1e-3, dry[2], dry[3], dry[4], dry[5]};
                assertEquals(V3FeedPhase.VAPOR, model.flashTP(dry[1], dry[0], gas, workspace).phase(), solvent.amine() + " " + Arrays.toString(dry));
            }
            for (double pascal : new double[] {4.7e6, 1.45e7}) for (double kelvin : new double[] {303, 353}) {
                var wet = model.flashTP(kelvin, pascal, new double[] {0.85, 8.5e-7, 0.075, 0, 0.075}, workspace);
                assertEquals(V3FeedPhase.TWO_PHASE, wet.phase());
                assertTrue(wet.vaporFraction() > 0.1 && wet.vaporFraction() < 0.16, solvent.amine() + " " + wet.vaporFraction());
            }
        }
        double[] feed = V3AbsorberTestInputs.flows(0, 0, 5, 5, 40, 90, 0);
        var input = V3AbsorberTestInputs.amine("Monoethanolamine", V3AbsorberTestInputs.flows(800, 100, 1, 1, 0, 0, 0), 40, feed, 40, 10, 50);
        var model = V3AqueousProperties.of(input);
        List<String> axis = input.componentBasis().componentIds();
        double[] hydrogen = new double[axis.size()];
        hydrogen[axis.indexOf("Water")] = 0.02;
        hydrogen[axis.indexOf("Monoethanolamine")] = 2e-6;
        hydrogen[axis.indexOf("HydrogenSulfide")] = 1e-6;
        hydrogen[axis.indexOf("Methane")] = 0.0089;
        hydrogen[axis.indexOf("Hydrogen")] = 0.971;
        var flash = model.flashTP(303, 1.45e7, hydrogen, model.newWorkspace());
        assertEquals(V3FeedPhase.TWO_PHASE, flash.phase());
        assertTrue(flash.vaporFraction() > 0.97, () -> "vapour " + flash.vaporFraction());
    }

    /**
     * A loop gas at 145 bar and 45 °C as its water grows from dry to 1 %: a vapour up to its dew point, then a split whose phases
     * stand at one fugacity and whose liquid grows from nothing. Its enthalpy is that of its phases, runs on across the dew point, and
     * then falls by the heat of the water that condenses, 43 kJ/mol.
     */
    @Test
    void aLoopGasCrossesItsDewPoint() {
        var input = V3AbsorberTestInputs.amine("Methyldiethanolamine", V3AbsorberTestInputs.flows(800, 100, 1, 1, 0, 0, 0), 40,
                V3AbsorberTestInputs.flows(0, 0, 5, 5, 40, 90, 0), 40, 10, 50);
        var model = V3AqueousProperties.of(input);
        var workspace = model.newWorkspace();
        List<String> axis = input.componentBasis().componentIds();
        double low = 1e-4, high = 1e-2;
        while (high / low > 1 + 1e-9) {
            double water = Math.sqrt(low * high);
            if (model.flashTP(318.15, 1.45e7, loopGas(axis, water), workspace).phase() == V3FeedPhase.VAPOR) low = water; else high = water;
        }
        // Steam tables: 0.0959 bar of water at 45 °C, 0.66 per mille of 145 bar; the pressure on the liquid and the gas's own pull raise it.
        assertTrue(low > 0.7e-3 && low < 1.4e-3, "dew point at " + low);
        double dew = model.flashTP(318.15, 1.45e7, loopGas(axis, low), workspace).molarEnthalpyJoulesPerMol();
        double before = low;
        double[] last = {dew};
        for (double over : new double[] {1 + 1e-6, 1.01, 1.5, 4}) {
            double[] feed = loopGas(axis, low * over);
            var flash = model.flashTP(318.15, 1.45e7, feed, workspace);
            assertEquals(V3FeedPhase.TWO_PHASE, flash.phase(), "water " + low * over);
            double liquid = 1 - flash.vaporFraction();
            assertEquals(low * (over - 1), liquid, 0.02 * low * (over - 1) + 1e-9, "the water over the dew point condenses");
            var x = model.fugacity(318.15, 1.45e7, flash.liquidComposition(), Root.LIQUID, workspace);
            var y = model.fugacity(318.15, 1.45e7, flash.vaporComposition(), Root.VAPOR, workspace);
            for (int c = 0; c < feed.length; c++) {
                if (feed[c] > 0) assertEquals(Math.log(flash.liquidComposition()[c]) + x.logFugacityCoefficient(c), Math.log(flash.vaporComposition()[c]) + y.logFugacityCoefficient(c), 1e-9, axis.get(c));
            }
            assertEquals(liquid * x.molarEnthalpyJoulesPerMol() + (1 - liquid) * y.molarEnthalpyJoulesPerMol(), flash.molarEnthalpyJoulesPerMol(), 1e-6);
            if (over < 1.0001) assertEquals(dew, flash.molarEnthalpyJoulesPerMol(), 0.01, "no jump at the dew point");
            else assertEquals(-43e3 * (low * over - before), flash.molarEnthalpyJoulesPerMol() - last[0], 3e3 * (low * over - before) + 0.02, "water " + low * over);
            last[0] = flash.molarEnthalpyJoulesPerMol();
            before = low * over;
        }
    }

    /** A gas of 2 % hydrogen sulfide in hydrogen with this share of water. */
    private static double[] loopGas(List<String> axis, double water) {
        double[] gas = new double[axis.size()];
        gas[axis.indexOf("Water")] = water;
        gas[axis.indexOf("HydrogenSulfide")] = 0.0204;
        gas[axis.indexOf("Methane")] = 0.0089;
        gas[axis.indexOf("Hydrogen")] = 1 - water - 0.0204 - 0.0089;
        return gas;
    }

    /**
     * The solvent an absorber takes at 47 to 200 bar is a liquid: hundreds of times over its bubble pressure, where its own vapour would be steam and
     * is none. A solution with more gas than it holds at that pressure gives it off.
     */
    @Test
    void anAbsorbersSolventStandsOverItsBubblePressure() {
        for (Solvent solvent : SOLVENTS) {
            var model = model(solvent);
            var workspace = model.newWorkspace();
            for (double pascal : new double[] {4.7e6, 1.45e7, 2e7}) for (double kelvin : new double[] {303, 323, 353}) {
                for (double loading : new double[] {0, 1e-6, 0.005, 0.1, 0.5}) {
                    var lean = model.flashTP(kelvin, pascal, new double[] {0.88, 0.12, 0.06 * loading, 0.06 * loading, 0}, workspace);
                    assertEquals(V3FeedPhase.LIQUID, lean.phase(), solvent.amine() + " " + pascal + " " + kelvin + " " + loading);
                }
                assertEquals(V3FeedPhase.TWO_PHASE, model.flashTP(kelvin, pascal, new double[] {0.88, 0.12, 0.01, 0.01, 0.05}, workspace).phase());
            }
        }
    }

    /**
     * Mostly gaseous feeds from 1.2 to 70 bar with and without amine: each splits, its liquid the aqueous one and both phases
     * at one fugacity, or is a vapour whose dew point it is above. Every tenth of the 7,200 the flash was proved on, all of
     * which close.
     */
    @Test
    void everyMostlyGaseousFeedCloses() {
        int state = 0, split = 0;
        for (Solvent solvent : SOLVENTS) {
            var model = model(solvent);
            var workspace = model.newWorkspace();
            for (double kelvin : new double[] {303, 323, 353, 373, 393, 413}) for (double pascal : new double[] {1.2e5, 2e5, 1e6, 7e6})
                for (double water : new double[] {1e-3, 0.01, 0.1, 0.3, 0.6}) for (double amine : new double[] {0, 1e-6, 1e-3, 0.02, 0.1})
                    for (double sulfide : new double[] {0, 0.3}) for (double methane : new double[] {0, 0.5}) {
                        if (state++ % 10 != 3) continue;
                        double gas = 1 - water - amine * water;
                        double[] z = {water, amine * water, gas * (1 - sulfide) * (1 - methane), gas * sulfide * (1 - methane), gas * methane};
                        String at = solvent.amine() + " " + kelvin + " K " + pascal + " Pa " + Arrays.toString(z);
                        var flash = model.flashTP(kelvin, pascal, z, workspace);
                        if (flash.phase() == V3FeedPhase.VAPOR) continue;
                        assertEquals(V3FeedPhase.TWO_PHASE, flash.phase(), at);
                        split++;
                        double[] x = flash.liquidComposition(), y = flash.vaporComposition();
                        assertTrue(x[WATER] + x[AMINE] > 0.5, at);
                        var liquid = model.fugacity(kelvin, pascal, x, Root.LIQUID, workspace);
                        var vapor = model.fugacity(kelvin, pascal, y, Root.VAPOR, workspace);
                        for (int c = 0; c < z.length; c++) if (z[c] > 0) {
                            assertEquals(Math.log(y[c]) + vapor.logFugacityCoefficient(c), Math.log(x[c]) + liquid.logFugacityCoefficient(c), 1e-10, at);
                        }
                    }
        }
        assertTrue(split > 300 && split < 450, "split " + split);
    }

    /** Loaded solutions between 100 and 125 °C, and a regenerator's overhead at 50 °C: water, gas and a trace of amine. */
    @Test
    void theFlashAgreesWithTheFugacities() {
        var mea = V3AmineTestInputs.MEA;
        double[][] mixtures = {mea.moles(0.5, 0, 0), mea.moles(0.3, 0, 0), mea.moles(0.5, 0, 0), mea.moles(0.1, 0, 0),
                mea.moles(0.4, 0.1, 0.05), {0.6, 1e-5, 0.39999, 0, 0}, {0.6, 1e-5, 0.3, 0.09999, 0}};
        double[] celsius = {100, 122, 120, 125, 110, 50, 50};
        var model = model(mea);
        var workspace = model.newWorkspace();
        for (int m = 0; m < mixtures.length; m++) {
            double[] z = normalized(mixtures[m]);
            double kelvin = 273.15 + celsius[m];
            var flash = model.flashTP(kelvin, PASCAL, z, workspace);
            assertEquals(V3FeedPhase.TWO_PHASE, flash.phase(), "mixture " + m);
            double[] x = flash.liquidComposition(), y = flash.vaporComposition();
            var liquid = model.fugacity(kelvin, PASCAL, x, Root.LIQUID, workspace);
            var vapor = model.fugacity(kelvin, PASCAL, y, Root.VAPOR, workspace);
            for (int c = 0; c < z.length; c++) {
                assertEquals(z[c], (1 - flash.vaporFraction()) * x[c] + flash.vaporFraction() * y[c], 1e-12);
                if (z[c] == 0) continue;
                assertEquals(Math.log(y[c]) + vapor.logFugacityCoefficient(c), Math.log(x[c]) + liquid.logFugacityCoefficient(c), 1e-10,
                        "mixture " + m + ", component " + c);
            }
            assertEquals((1 - flash.vaporFraction()) * liquid.molarEnthalpyJoulesPerMol()
                    + flash.vaporFraction() * vapor.molarEnthalpyJoulesPerMol(), flash.molarEnthalpyJoulesPerMol(), 1e-6);
        }
        assertEquals(V3FeedPhase.LIQUID, model.flashTP(323.15, PASCAL, mea.moles(0.45, 0, 0), workspace).phase());
        assertEquals(V3FeedPhase.VAPOR, model.flashTP(400.0, PASCAL, new double[] {0.6, 1e-5, 0.4, 0, 0}, workspace).phase());
        assertThrows(IllegalArgumentException.class, () -> model.flashTP(373.15, PASCAL, mea.moles(0.45, 0, 0),
                TraceTruncationPolicy.of(1e-4), workspace, () -> { }));
    }

    /** Central differences at two steps agree: the law's tolerance and the flash of the ions leave no noise in a Jacobian. */
    @Test
    void theModelIsSmoothInFlowsAndTemperature() {
        for (Solvent solvent : SOLVENTS) {
            var model = model(solvent);
            var workspace = model.newWorkspace();
            for (double[] amounts : new double[][] {solvent.moles(0.01, 0, 1e-4), solvent.moles(0.5, 0.1, 1e-3), solvent.moles(0, 0, 0)}) {
                double[] x = normalized(amounts);
                for (double kelvin : new double[] {313.15, 393.15}) for (int variable = 0; variable <= x.length; variable++) {
                    if (variable < x.length && x[variable] == 0) continue;
                    double unit = variable < x.length ? 1e-6 : Math.max(1e-4, 1e-6 * kelvin);
                    double[] fine = slopes(model, x, kelvin, variable, unit, workspace), coarse = slopes(model, x, kelvin, variable, 10 * unit, workspace);
                    for (int row = 0; row < fine.length; row++) {
                        // Relative, with a floor for a slope that is nearly zero: ln phi to 1e-3, the enthalpy to 10 J/mol.
                        double floor = row < x.length ? 1e-3 : 10;
                        assertEquals(coarse[row], fine[row], 1e-4 * Math.max(floor, Math.abs(coarse[row])),
                                solvent.amine() + " " + kelvin + " K, row " + row + ", variable " + variable);
                    }
                }
            }
        }
    }

    private static double[] slopes(V3AqueousProperties model, double[] x, double kelvin, int variable, double step, V3ThermoWorkspace workspace) {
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

    @Test
    void everyLiquidIsFinite() {
        for (Solvent solvent : SOLVENTS) {
            var model = model(solvent);
            var workspace = model.newWorkspace();
            for (double[] x : new double[][] {solvent.moles(0, 0, 0), solvent.moles(0.3, 0, 0), solvent.moles(0, 0.3, 0), solvent.moles(1.2, 0, 0),
                    {0.98, 0, 0.02, 0, 0}, {1, 0, 0, 0, 0}, {1e-7, 0.5, 0.2, 0.2, 0.1}, {0, 1, 0, 0, 0}, {1e-9, 0, 1, 0, 0}, {0, 0, 0, 0, 1}}) {
                for (double kelvin : new double[] {250, 313.15, 393.15, 500}) {
                    var liquid = model.fugacity(kelvin, PASCAL, x, Root.LIQUID, workspace);
                    for (double value : liquid.logFugacityCoefficients()) assertTrue(Double.isFinite(value), Arrays.toString(x));
                    double weight = 0;
                    for (int c = 0; c < x.length; c++) weight += x[c] * model.componentMolecularWeightKgPerMol(c);
                    double density = model.liquidDensityKgPerCubicMetre(kelvin, x, workspace);
                    assertTrue(weight > 0 && density > 0 && Double.isFinite(density), Arrays.toString(x));
                }
            }
            assertNull(model.liquidNotice(353.15, solvent.moles(0.3, 0, 0), workspace));
            assertEquals("holds too little water for its chemistry", model.liquidNotice(353.15, new double[] {1e-7, 1, 0, 0, 0}, workspace));
            assertEquals("holds a liquid outside the data of its water's chemistry",
                    model.liquidNotice(353.15, new double[] {1, 1, 0.1, 0, 0}, workspace));
        }
    }

    /**
     * Where the law's passes do not converge (a few states of MDEA with tens of moles of gas per kg of water) the model gives a
     * typed refusal, and a value everywhere else.
     */
    @Test
    void aLiquidTheLawDoesNotSettleIsRefused() {
        var model = model(V3AmineTestInputs.MDEA);
        var workspace = model.newWorkspace();
        var state = new AmineLaw.State();
        int refused = 0;
        for (int molality = 20; molality <= 100; molality++) {
            double[] liquid = {1 / WATER_KG_PER_MOL, molality, 97, 0, 0};
            AmineLaw.solve(AmineLaw.MDEA, 423, molality, 97, 1e-14 * molality, state);
            try {
                assertTrue(Double.isFinite(model.fugacity(423, PASCAL, liquid, Root.LIQUID, workspace).logFugacityCoefficient(CARBON_DIOXIDE)));
                assertTrue(state.converged, "molality " + molality);
            } catch (V3ThermoException unsettled) {
                refused++;
                assertEquals(V3ThermoException.Code.DOMAIN, unsettled.code());
                assertFalse(state.converged, "molality " + molality);
                assertThrows(V3ThermoException.class, () -> model.molarEnthalpy(423, PASCAL, liquid, Root.LIQUID, workspace));
                assertThrows(V3ThermoException.class, () -> model.liquidDensityKgPerCubicMetre(423, liquid, workspace));
            }
        }
        assertTrue(refused > 0, "no state left that the law does not settle");
    }

    /** One liquid evaluation is one law solve; a probe moves one unknown up and down and reads both phases of its stage. */
    @Test
    void aLocalJacobianOfTwentyTraysCostsTwoProbesPerUnknown() {
        var input = input(V3AmineTestInputs.MEA);
        var model = V3AqueousProperties.of(input);
        assertFalse((V3ColumnProperties) model instanceof V3ThermoDerivatives);
        var problem = V3ColumnProblemResolver.resolve(input, V3CondenserPhaseBranch.TWO_PHASE);
        var state = V3ColumnInitializer.initialize(problem, model, model.newWorkspace()).state();
        var evaluations = new AtomicInteger();
        var laws = new AtomicInteger();
        var counting = new V3ColumnPropertiesTest.Forwarding(model, evaluations) {
            @Override public V3FugacityResult fugacity(double t, double p, double[] x, Root phase, V3ThermoWorkspace w) {
                if (phase == Root.LIQUID) laws.incrementAndGet();
                return super.fugacity(t, p, x, phase, w);
            }
        };
        var evaluator = new V3MeshResidualEvaluator(problem, counting, 0.0);
        var coordinates = new V3DryMeshCoordinateMap(problem);
        V3BlockJacobianAssembler.assembleLocal(problem, evaluator, coordinates, state, counting::newWorkspace,
                V3FiniteDifferenceJacobian.DifferenceScale.FINE, V3SolveControl.UNBOUNDED);
        int nodes = problem.topology().nodeCount();
        assertEquals(2 * coordinates.coordinateCount() + nodes, laws.get());
        assertEquals(2 * laws.get(), evaluations.get());
    }

    @Test
    void theSelectorAnswersTheWaterModelAndRefusesAWrongAxis() {
        var input = input(V3AmineTestInputs.MEA);
        var model = assertInstanceOf(V3AqueousProperties.class, V3ColumnProperties.of(input));
        assertEquals(input.componentBasis(), model.componentBasis());
        assertTrue(model.datasetRevision().contains("monoethanolamine_pairs@monoethanolamine_pairs-r1"), model::datasetRevision);
        var other = V3PengRobinsonThermo.fromRegisteredPackage(input.packageId());
        assertThrows(IllegalArgumentException.class, () -> model.fugacity(353.15, PASCAL, new double[] {1, 0, 0, 0, 0}, Root.LIQUID, other.newWorkspace()));

        var two = V3AqueousProperties.of(on(input, "Methane", "Diethanolamine"));
        assertTrue(two.datasetRevision().contains("diethanolamine_pairs@"), two::datasetRevision);
        assertRefused(on(input, "Methane", "MonoethanolamineCarbonDioxide"), "total gases");
        assertRefused(on(input, "Water", "Nitrogen"), "need Water");
        var cut = assertInstanceOf(V3ColumnOutcome.Failure.class, V3ColumnCalculator.calculate(input, V3SolveControl.UNBOUNDED, 1e-4, 0,
                V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO));
        assertEquals(V3SolverFailureCode.INVALID_INPUT, cut.code());
        assertTrue(cut.summary().contains("cutoff"), cut::summary);
        assertThrows(IllegalArgumentException.class, () -> new V3Chemistry(-0.1, 0, true));
    }

    private static V3ColumnInput on(V3ColumnInput input, String component, String instead) {
        var ids = new ArrayList<>(input.componentBasis().componentIds());
        ids.set(ids.indexOf(component), instead);
        return new V3ColumnInput(input.schemaVersion(), input.packageId(), input.assayId(), new V3ComponentBasis(ids),
                input.feedComponentMolarFlowsMolPerSecond(), input.feedTemperatureKelvin(), input.stageCount(), input.feedStageNumber(),
                input.topPressurePascal(), input.stagePressureDropPascal(), input.specifications(), input.sideDraws(), input.steamFeeds(),
                input.pumparounds(), input.columnDiameterMetres(), input.refluxFreeWaterMolPerSecond(), input.chemistry());
    }

    private static void assertRefused(V3ColumnInput input, String words) {
        var refused = assertInstanceOf(V3ColumnOutcome.Failure.class, V3TestInputs.calculate(input));
        assertEquals(V3SolverFailureCode.INVALID_INPUT, refused.code(), refused::toString);
        assertTrue(refused.summary().contains(words), refused::summary);
    }

    /** The chemistry is part of the request and of its digest; a request without one keeps both as they were. */
    @Test
    void theChemistryIsPartOfTheRequest() {
        var input = input(V3AmineTestInputs.MEA);
        var plain = input.withChemistry(null);
        var salted = input.withChemistry(new V3Chemistry(0.02, 0, true));
        assertNotEquals(input, plain);
        assertNotEquals(input, salted);
        assertEquals(input, salted.withChemistry(input.chemistry()));
        assertEquals(input.chemistry(), input.withColumnDiameter(3).chemistry());
        assertEquals(input.chemistry(), V3ContinuationLadder.withStageGeometry(input, 8).chemistry());
        var digests = java.util.stream.Stream.of(input, plain, salted).map(request -> V3InputDigest.of(
                V3ColumnProblemResolver.resolve(request, V3CondenserPhaseBranch.TWO_PHASE), "f", "p", "a").hexadecimalSha256()).distinct().toList();
        assertEquals(3, digests.size());
    }

    /** One calculation keeps the feed flashes of two strengths of a salt apart. */
    @Test
    void theStoreOfFeedFlashesKnowsTheSalt() {
        var input = input(V3AmineTestInputs.MEA);
        var salted = input.withChemistry(new V3Chemistry(0.05, 0, true));
        V3SolveScratch.within(() -> {
            var clean = V3ProcessFeeds.flash(V3ColumnProblemResolver.resolve(input, V3CondenserPhaseBranch.TWO_PHASE), V3AqueousProperties.of(input), input.feeds().getFirst());
            var other = V3ProcessFeeds.flash(V3ColumnProblemResolver.resolve(salted, V3CondenserPhaseBranch.TWO_PHASE), V3AqueousProperties.of(salted), salted.feeds().getFirst());
            assertNotSame(clean, other);
            assertSame(clean, V3ProcessFeeds.flash(V3ColumnProblemResolver.resolve(input, V3CondenserPhaseBranch.TWO_PHASE), V3AqueousProperties.of(input), input.feeds().getFirst()));
            return null;
        });
    }

    /**
     * Water that holds nothing the chemistry reads is the package's cubic to the bit; a second amine that is not there moves no gas;
     * ammonia beside the amine binds sulfide too, so the sulfide's pressure falls and part of the ammonia is no molecule.
     */
    @Test
    void oneModelReadsWhatTheAxisHolds() {
        var plain = on(on(on(on(input(V3AmineTestInputs.MEA), V3AmineTestInputs.MEA.amine(), "Hydrogen"), "CarbonDioxide", "Nitrogen"), "HydrogenSulfide", "Ethane"), "Methane", "Propane");
        var ids = new ArrayList<>(plain.componentBasis().componentIds());
        ids.remove("Water");
        var view = com.wormzjl.icheme.science.material.MaterialCatalog.bundled().restrict(plain.packageId(), ids).withWater(plain.packageId());
        double[] x = normalized(new double[] {50, 0.01, 0.02, 0.01, 0.03});
        com.wormzjl.icheme.science.material.MaterialRuntime.with(view, plain.packageId(), () -> {
            var cubic = V3PengRobinsonThermo.fromRegisteredPackage(plain.packageId());
            var model = V3AqueousProperties.of(plain);
            double[] on = new double[x.length];
            for (int c = 0; c < x.length; c++) on[cubic.componentBasis().componentIds().indexOf(plain.componentBasis().componentId(c))] = x[c];
            var expected = cubic.fugacity(353.15, PASCAL, on, Root.LIQUID, cubic.newWorkspace());
            var liquid = model.fugacity(353.15, PASCAL, x, Root.LIQUID, model.newWorkspace());
            for (int c = 0; c < x.length; c++) assertEquals(expected.logFugacityCoefficient(cubic.componentBasis().componentIds().indexOf(plain.componentBasis().componentId(c))),
                    liquid.logFugacityCoefficient(c));
            assertEquals(expected.molarEnthalpyJoulesPerMol(), liquid.molarEnthalpyJoulesPerMol());
            assertNull(model.liquidNotice(353.15, x, model.newWorkspace()));
            return null;
        });
        var mdea = V3AmineTestInputs.MDEA;
        var one = model(mdea);
        var two = V3AqueousProperties.of(on(input(mdea), "Methane", "Monoethanolamine"));
        var ammonia = V3AqueousProperties.of(on(input(mdea), "Methane", "Ammonia"));
        double[] rich = normalized(mdea.moles(0.05, 0.3, 0)), sour = rich.clone();
        sour[METHANE] = 0.02 * rich[AMINE];
        double sulfide = fugacity(one.fugacity(353.15, PASCAL, rich, Root.LIQUID, one.newWorkspace()), rich, HYDROGEN_SULFIDE);
        assertEquals(sulfide, fugacity(two.fugacity(353.15, PASCAL, rich, Root.LIQUID, two.newWorkspace()), rich, HYDROGEN_SULFIDE), 1e-9 * sulfide);
        assertTrue(fugacity(ammonia.fugacity(353.15, PASCAL, sour, Root.LIQUID, ammonia.newWorkspace()), sour, HYDROGEN_SULFIDE) < 0.99 * sulfide);
        double molecule = ammonia.moleculeShares(353.15, sour, ammonia.newWorkspace())[METHANE];
        assertTrue(molecule > 0.1 && molecule < 0.9, "the ammonia's molecule: " + molecule);
    }

    /** A strong acid's anion holds amine: less gas is bound, so its fugacity rises. */
    @Test
    void aHeatStableSaltRaisesTheGasFugacity() {
        var solvent = V3AmineTestInputs.MEA;
        double[] x = normalized(solvent.moles(0.3, 0, 0));
        var clean = model(solvent);
        var salted = V3AqueousProperties.of(input(solvent).withChemistry(new V3Chemistry(0.05, 0, true)));
        assertTrue(salted.fugacity(393.15, PASCAL, x, Root.LIQUID, salted.newWorkspace()).logFugacityCoefficient(CARBON_DIOXIDE)
                > clean.fugacity(393.15, PASCAL, x, Root.LIQUID, clean.newWorkspace()).logFugacityCoefficient(CARBON_DIOXIDE) + 0.1);
        assertArrayEquals(clean.componentBasis().componentIds().toArray(), salted.componentBasis().componentIds().toArray());
    }
}
