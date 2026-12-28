package com.wormzjl.icheme.science.plant.column;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.column.v3.V3AmineTestInputs;
import com.wormzjl.icheme.science.column.v3.V3ColumnCalculator;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ColumnSpecification;
import com.wormzjl.icheme.science.column.v3.V3ComponentBasis;
import com.wormzjl.icheme.science.column.v3.V3SourWaterTestInputs;
import com.wormzjl.icheme.science.column.v3.V3SteamFeedSpec;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/** The trays hold what comes to them ({@code UNIFIED_AQUEOUS_A3_DESIGN.md} section 4): one column on oil, on water and back, whatever it was designed for. */
class ColumnTrayLiquidTest {
    private static final FluidThermodynamics WORLD = FluidThermodynamics.forNetwork(MaterialCatalog.bundled(), "icheme:refinery");
    private static final List<String> AXIS = WORLD.components();
    private static final int WATER = AXIS.size() - 1, AMMONIA = AXIS.indexOf("Ammonia");

    /** An oil's stripper, 100 mol/s of propane and butanes on tray 5 of 10, a reflux ratio of 2. */
    private static V3ColumnInput oil() {
        return oil(310, 1.5e6);
    }

    /** The same column with its condenser at {@code receiver} K and {@code watts} in its reboiler. */
    private static V3ColumnInput oil(double receiver, double watts) {
        return new V3ColumnInput(V3ColumnInput.SCHEMA_VERSION, "icheme:refinery", "icheme:light_ends", new V3ComponentBasis(List.of("Propane", "N-butane", "N-pentane")), new double[] {30, 40, 30},
                330, 10, 5, 8e5, 700, List.of(new V3ColumnSpecification.CondenserOutletTemperature(receiver), new V3ColumnSpecification.OrganicRefluxRatio(2), new V3ColumnSpecification.ReboilerDuty(watts)), List.of(),
                List.of(), List.of(), V3ColumnInput.PRESCRIBED_DROP_DIAMETER);
    }

    private static double[] feed(V3ColumnInput design) {
        return ColumnSolveSourWaterTest.feed(design);
    }

    /** {@code design} on {@code feed} at the design's feed temperature, its set points per mole of its own feed, its trays holding water ({@code standing}) or oil now, null for neither. */
    private static ColumnSolve.Outcome solve(V3ColumnInput design, double[] feed, @org.jetbrains.annotations.Nullable Boolean standing) {
        double rate = Arrays.stream(feed).sum(), watts = 0, receiver = 0, reflux = 0;
        for (var s : design.specifications()) {
            if (s instanceof V3ColumnSpecification.ReboilerDuty d) watts = d.watts();
            if (s instanceof V3ColumnSpecification.CondenserOutletTemperature c) receiver = c.kelvin();
            if (s instanceof V3ColumnSpecification.OrganicRefluxRatio r) reflux = r.ratio();
        }
        var steam = design.steamFeeds().stream().map(s -> new ColumnSolve.Steam(s.molarFlowMolPerSecond(), s.temperatureKelvin(), Double.NaN)).toList();
        var set = new Setpoints(rate, rate, receiver, reflux, watts / rate, steam.stream().mapToDouble(s -> s.rate() / rate).toArray(), new double[0], new double[0]);
        return ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.COMPOSITION, design, set, new ColumnSolve.Taken(feed, Double.NaN, steam, 0, 0, SolventFoaming.Dirt.NONE, null), null,
                ColumnComponents.Condenser.EXCHANGER).standing(standing), WORLD, V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {});
    }

    private static ColumnSolve.Solved solved(V3ColumnInput design, double[] feed, boolean standing) {
        var out = solve(design, feed, standing);
        return assertInstanceOf(ColumnSolve.Solved.class, out, out::toString);
    }

    private static boolean water(ColumnSolve.Solved solved) {
        return solved.table().reference().solvent() == null ? solved.table().solvent() != null : solved.table().reference().solvent().trays() != null;
    }

    /** A column made for an oil, given sour water: it strips the gas out of it and parts its condensate by its own reflux ratio, so its distillate is water. */
    @Test
    void anOilsColumnRunsOnSourWater() {
        double[] sour = feed(V3SourWaterTestInputs.reference(3));
        var design = oil(333.15, 7e6);
        var solved = solved(design, sour, false);
        assertTrue(water(solved));
        var table = solved.table();
        double[][] split = table.split(sour);
        System.out.println("TRAY_LIQUID sour water on an oil's column: " + table.products().stream().map(SplitTable.Product::port).toList() + " water " + Arrays.stream(split).map(p -> String.format(Locale.ROOT, "%.2f", p[WATER])).toList()
                + " ammonia " + Arrays.stream(split).map(p -> String.format(Locale.ROOT, "%.4f", p[AMMONIA])).toList());
        int distillate = table.product(Port.DISTILLATE, 0);
        assertTrue(split[distillate][WATER] > .7 * Arrays.stream(split[distillate]).sum(), "a distillate of water with its gas in it");
        for (int c = 0; c < sour.length; c++) {
            double all = 0;
            for (double[] p : split) all += p[c];
            assertEquals(sour[c], all, 1e-12 * Math.max(1, sour[c]), AXIS.get(c));
        }
        assertTrue(split[table.product(Port.BOTTOMS, 0)][AMMONIA] < .2 * sour[AMMONIA], "stripped");
    }

    /** From an oil to sour water and back: each feed solves on its own liquid, and between them the liquid that stands stays. */
    @Test
    void aFeedThatTurnsFromOilToWaterAndBackTurnsTheTrays() {
        var design = oil(333.15, 7e6);
        double[] oil = feed(oil()), sour = feed(V3SourWaterTestInputs.reference(3));
        boolean[] from = {false, false, true, true};
        double[][] fed = {oil, sour, sour, oil};
        for (int n = 0; n < fed.length; n++) {
            boolean asked = fed[n] == sour;
            assertEquals(asked, water(solved(asked ? design : oil(), fed[n], from[n])), "feed " + n);
        }
    }

    /** Open steam in the sump in place of a reboiler: the water it brings leaves with the lean solvent, and the solvent is as lean as the same heat makes it. */
    @Test
    void anAmineColumnRunsOnLiveSteam() {
        var heated = V3AmineTestInputs.regenerator(V3AmineTestInputs.MEA, 30, .45, 0, 373.15, 16, 3, 2e5, 7.5e6);
        double steam = 150;
        var open = new V3ColumnInput(heated.schemaVersion(), heated.packageId(), heated.assayId(), heated.componentBasis(), heated.feedComponentMolarFlowsMolPerSecond(), heated.feedTemperatureKelvin(), 16, 3, 2e5, 700,
                List.of(new V3ColumnSpecification.CondenserOutletTemperature(323.15), new V3ColumnSpecification.TotalReflux(), new V3ColumnSpecification.ReboilerDuty(0)), List.of(), List.of(new V3SteamFeedSpec(17, steam, 420)),
                List.of(), V3ColumnInput.PRESCRIBED_DROP_DIAMETER).withChemistry(heated.chemistry());
        var trays = WaterTrays.on(MaterialCatalog.bundled(), AXIS);
        double[] feed = trays.network(feed(heated), 373.15, com.wormzjl.icheme.science.column.v3.V3Chemistry.WATER);
        var solved = solved(open, feed, true);
        var table = solved.table();
        double[] bottoms = table.split(feed)[table.product(Port.BOTTOMS, 0)];
        double loading = trays.loading(bottoms), rich = trays.loading(feed);
        System.out.printf(Locale.ROOT, "TRAY_LIQUID amine on %.0f mol/s of open steam: loading %.4f to %.4f, sump %.1f C, live steam %s%n", steam, rich, loading, table.bottomsTemperature() - 273.15, Arrays.toString(table.reference().steamRatios()));
        assertTrue(loading < .5 * rich, "regenerated: " + loading);
    }

    /** Water that outweighs its oil takes the trays, and holds them down to half the oil's weight; a feed without water never asks. */
    @Test
    void theStandingLiquidHoldsUntilTheOtherIsTwiceAsHeavy() {
        double[] mixed = feed(oil());
        double kilograms = SolventFoaming.mass(mixed, WORLD.molecularWeights());
        mixed[WATER] = 1.3 * kilograms / .0180153;
        mixed[AMMONIA] = 1;
        for (boolean standing : new boolean[] {false, true}) assertEquals(standing, water(solved(oil(333.15, standing ? 7e6 : 3.5e6), mixed, standing)), "1.3 times the oil's weight");
        mixed[WATER] = 2.3 * kilograms / .0180153;
        assertTrue(water(solved(oil(333.15, 7e6), mixed, false)), "2.3 times");
    }

    /** A start stands on nothing, so the heavier liquid of what comes is the trays', whichever its design was solved on; a column that runs keeps its own up to twice the weight. */
    @Test
    void anEmptyColumnTakesTheHeavierLiquid() {
        double[] mixed = feed(oil());
        double kilograms = SolventFoaming.mass(mixed, WORLD.molecularWeights());
        mixed[AMMONIA] = 1;
        for (double weight : new double[] {.7, 1.3}) for (boolean designed : new boolean[] {false, true}) {
            mixed[WATER] = weight * kilograms / .0180153;
            var design = oil(333.15, weight > 1 ? 7e6 : 3.5e6);
            if (designed) design = design.withChemistry(com.wormzjl.icheme.science.column.v3.V3Chemistry.WATER);
            assertEquals(weight > 1, water(assertInstanceOf(ColumnSolve.Solved.class, solve(design, mixed, null))), weight + " times the oil's weight on a design of " + (designed ? "water" : "oil"));
        }
        assertTrue(water(solved(oil(333.15, 7e6).withChemistry(com.wormzjl.icheme.science.column.v3.V3Chemistry.WATER), mixed, true)));
    }
}
