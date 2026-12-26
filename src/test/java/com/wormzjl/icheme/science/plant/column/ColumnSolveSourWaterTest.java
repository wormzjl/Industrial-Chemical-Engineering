package com.wormzjl.icheme.science.plant.column;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.column.v3.V3ColumnCalculator;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ColumnSpecification;
import com.wormzjl.icheme.science.column.v3.V3SourWaterTestInputs;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * The running column's solve in sour water service: the reference stripper of the column model ({@code V3SourWaterStripperTest}: 10 kg/s with
 * 0.30 mol/kg of ammonia and 0.20 of hydrogen sulfide at 95 °C, ten trays, 1.6 bar) as the network feeds it and takes its products.
 */
class ColumnSolveSourWaterTest {
    private static final double SECONDS = 5;
    private static final FluidThermodynamics WORLD = FluidThermodynamics.forNetwork(MaterialCatalog.bundled(), "icheme:refinery");
    private static final List<String> AXIS = WORLD.components();
    private static final int WATER = AXIS.size() - 1, AMMONIA = AXIS.indexOf("Ammonia"), SULFIDE = AXIS.indexOf("HydrogenSulfide");

    /** The feed of {@code design} on the world list, mol/s: every gas whole. */
    static double[] feed(V3ColumnInput design) {
        double[] out = new double[AXIS.size()], flows = design.feedComponentMolarFlowsMolPerSecond();
        for (int c = 0; c < flows.length; c++) out[AXIS.indexOf(design.componentBasis().componentId(c))] = flows[c];
        return out;
    }

    private static ColumnSolve.Outcome solve(V3ColumnInput design, double[] feed, double anion, double cation) {
        double rate = Arrays.stream(feed).sum(), watts = 0, receiver = 0;
        for (var s : design.specifications()) {
            if (s instanceof V3ColumnSpecification.ReboilerDuty d) watts = d.watts();
            if (s instanceof V3ColumnSpecification.CondenserOutletTemperature c) receiver = c.kelvin();
        }
        var set = new Setpoints(rate, rate, receiver, 0, watts / rate, new double[0], new double[0], new double[0]);
        return ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.COMPOSITION, design, set, new ColumnSolve.Taken(feed, Double.NaN, List.of(), anion, cation, SolventFoaming.Dirt.NONE, null), null,
                ColumnComponents.Condenser.EXCHANGER), WORLD.on(List.of("Ammonia", "HydrogenSulfide")), V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {});
    }

    private static ColumnSolve.Solved solved(V3ColumnInput design, double anion, double cation) {
        var outcome = solve(design, feed(design), anion, cation);
        return assertInstanceOf(ColumnSolve.Solved.class, outcome, outcome::toString);
    }

    /** What the bottoms hold of compound {@code c} in all its forms, mg per kg of their water. */
    private static double milligrams(ColumnSolve.Solved solved, double[] feed, int c) {
        double[] bottoms = solved.table().split(feed)[solved.table().product(Port.BOTTOMS, 0)];
        return 1e6 * bottoms[c] * WORLD.molecularWeight(c) / (bottoms[WATER] * WORLD.molecularWeight(WATER));
    }

    /** The column model's bottoms at three duties, an off gas and bottoms alone, and a cycle whose moles and energy close. */
    @Test
    void theStripperOfTheNetworksSourWaterIsTheModels() {
        double[] megawatts = {2.5, 3, 3.5}, ammonia = {573, 155, 47}, sulfide = {68, 15, 2.9};
        for (int n = 0; n < megawatts.length; n++) {
            var design = V3SourWaterTestInputs.reference(megawatts[n]);
            double[] feed = feed(design);
            var solved = solved(design, 0, 0);
            var table = solved.table();
            assertEquals(List.of(Port.OFF_GAS, Port.BOTTOMS), table.products().stream().map(SplitTable.Product::port).sorted().toList());
            System.out.printf(Locale.ROOT, "SOUR_WATER_SOLVE %.1f MW: ammonia %.1f mg/kg, hydrogen sulfide %.2f, bottoms %.1f °C, condenser %.0f kW, ionised %.4f of the ammonia and %.4f of the sulfide%n", megawatts[n],
                    milligrams(solved, feed, AMMONIA), milligrams(solved, feed, SULFIDE), table.bottomsTemperature() - 273.15, table.condenserPerFeed() * Arrays.stream(feed).sum() / 1e3,
                    table.solvent().ions().share()[AMMONIA], table.solvent().ions().share()[SULFIDE]);
            assertEquals(ammonia[n], milligrams(solved, feed, AMMONIA), .03 * ammonia[n]);
            assertEquals(sulfide[n], milligrams(solved, feed, SULFIDE), .05 * sulfide[n]);
            assertNull(table.solvent().amine());
            double[] taken = Arrays.stream(feed).map(v -> v * SECONDS).toArray(), room = {Double.MAX_VALUE, Double.MAX_VALUE};
            double[][] h = solved.enthalpy();
            var step = ColumnCycle.step(table, table.reference().setpoints(), SECONDS, new Account(taken, table.reference().feedEnthalpy() * Arrays.stream(taken).sum()), List.of(), room, (k, v) -> dot(h[k], v), false);
            assertFalse(step.passing() || step.tripped(), () -> "it strips: " + step.conditions());
            double[] out = new double[AXIS.size()];
            double given = 0;
            for (var p : step.products()) {
                for (int c = 0; c < out.length; c++) out[c] += p.moles()[c];
                given += p.energy();
            }
            for (int c = 0; c < out.length; c++) assertEquals(step.feed().moles()[c], out[c], 1e-12 * Math.max(1, out[c]), AXIS.get(c));
            assertEquals(step.feed().energy() + step.reboiler() + step.condenser(), given, 1e-9 * Math.abs(given));
        }
    }

    /** 0.01 mol/kg of chloride keeps as much ammonia, 170 mg/kg, whatever the duty; as much caustic sets it free. The table says which part is ions. */
    @Test
    void chlorideFixesAmmoniaAndCausticFreesIt() {
        var design = V3SourWaterTestInputs.reference(3);
        double[] feed = feed(design);
        var clean = solved(design, 0, 0);
        var fixed = solved(design, .1, 0);
        var freed = solved(design, .1, .1);
        assertTrue(milligrams(fixed, feed, AMMONIA) > 170 && milligrams(fixed, feed, AMMONIA) < milligrams(clean, feed, AMMONIA) + 170, () -> "ammonia " + milligrams(fixed, feed, AMMONIA));
        assertEquals(milligrams(clean, feed, AMMONIA), milligrams(freed, feed, AMMONIA), 10);
        var ions = fixed.table().solvent().ions();
        double[] bottoms = fixed.table().split(feed)[fixed.table().product(Port.BOTTOMS, 0)];
        assertTrue(ions.share()[AMMONIA] * bottoms[AMMONIA] >= .099, "the chloride's ammonium, 0.1 mol/s: " + ions.share()[AMMONIA] * bottoms[AMMONIA]);
        assertEquals(.01, fixed.table().solvent().anion(), 1e-9);
        assertEquals(.01, freed.table().solvent().ions().cation(), 1e-9);
        assertNotEquals(0, ions.dissolved()[AMMONIA]);
    }

    /** Too little duty to boil the water: the column passes it, heated, as a regenerator does. */
    @Test
    void aReboilerThatDoesNotBoilTheWaterPassesIt() {
        var design = V3SourWaterTestInputs.reference(.2);
        var failed = assertInstanceOf(ColumnSolve.Failed.class, solve(design, feed(design), 0, 0));
        assertNotNull(failed.unboiled(), failed.reason());
        assertTrue(failed.unboiled().unboiled() && failed.unboiled().solvent().ions() != null);
    }

    /** What it does not take is said, never solved. */
    @Test
    void aFeedWithoutAmmoniaOrSulfideIsRefused() {
        var design = V3SourWaterTestInputs.reference(3);
        double[] feed = feed(design);
        feed[AMMONIA] = 0;
        feed[SULFIDE] = 0;
        assertEquals(SourWaterService.NO_GAS, assertInstanceOf(ColumnSolve.Failed.class, solve(design, feed, 0, 0)).reason());
    }

    private static double dot(double[] a, double[] b) {
        double t = 0;
        for (int i = 0; i < a.length; i++) t += a[i] * b[i];
        return t;
    }
}
