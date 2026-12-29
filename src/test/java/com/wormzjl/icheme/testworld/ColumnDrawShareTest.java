package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.column.v3.V3ColumnCalculator;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ColumnOutcome;
import com.wormzjl.icheme.science.column.v3.V3ColumnSpecification;
import com.wormzjl.icheme.science.column.v3.V3SolveStrategy;
import com.wormzjl.icheme.science.column.v3.V3SteamFeedSpec;
import com.wormzjl.icheme.science.column.v3.thermo.V3PengRobinsonThermo;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnOperatingPoint;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.plant.column.ColumnSolve;
import com.wormzjl.icheme.science.plant.column.DriftBands;
import com.wormzjl.icheme.science.plant.column.Port;
import com.wormzjl.icheme.science.plant.column.Setpoints;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A cracker's fractionator on its first oil (batch 2026-12-23-test-world-hydroprocessing, start review issue 5): poorly converted oil brings
 * less diesel than its side draw is set for, and the column runs at a share of its draws. The column is U-500's as it was without recycle; with it, T-501 finds its draws on any oil.
 */
class ColumnDrawShareTest {
    /** What the column takes at its design, mol/s; its diameter, m, its feed's temperature, K. */
    private static final HydroUnit.Column COLUMN = new HydroUnit.Column(4, 594.51, Map.ofEntries(
            Map.entry("Methane", 0.00395511), Map.entry("Ethane", 0.0167512), Map.entry("Propane", 1.06553), Map.entry("Isobutane", 4.67349), Map.entry("N-butane", 1.75166),
            Map.entry("Isopentane", 2.93623e-11), Map.entry("N-pentane", 1.6481), Map.entry("crude_pc01", 9.46545), Map.entry("crude_pc02", 14.081), Map.entry("crude_pc03", 14.695),
            Map.entry("crude_pc04", 13.9388), Map.entry("crude_pc05", 11.4175), Map.entry("crude_pc06", 22.3579), Map.entry("crude_pc07", 25.4297), Map.entry("crude_pc08", 11.1178),
            Map.entry("crude_pc09", 0.0243101), Map.entry("crude_pc10", 5.18027e-8), Map.entry("Hydrogen", 1.1023), Map.entry("HydrogenSulfide", 0.0594289),
            Map.entry("Ammonia", 2.23683e-7), Map.entry("Nitrogen", 0.0000501563), Map.entry("CarbonMonoxide", 0.00232005)), .4);
    /** Its door at the design margin over jet and diesel draws of 22 mol/s each; its stripping steam, mol/s. */
    private static final String DOOR = "{\"assay\":\"\",\"stages\":30,\"feed_stage\":26,\"top_pressure\":160000,\"stage_drop\":700,\"diameter\":2.5,\"condenser\":\"EXCHANGER\",\"condenser_temperature\":313.15,\"reflux\":3,"
            + "\"reboiler_duty\":0,\"draws\":[{\"id\":\"1\",\"tray\":10,\"flow\":%1$s},{\"id\":\"2\",\"tray\":18,\"flow\":%1$s}],\"steam\":[{\"id\":\"1\",\"stage\":31,\"flow\":50,\"temperature\":573.15}],\"pumparounds\":[]}";
    private static V3ColumnInput design;
    private static FluidThermodynamics model;
    private static double[] converted, raw;
    private static Setpoints sets;

    @BeforeAll
    static void column() {
        var sized = new HydroUnit.Sized(Map.of(), Map.of(), Map.of(), Map.of(), COLUMN, Map.of(), Map.of());
        design = HydroUnit.design(HydroSizing.CATALOG, sized, DOOR.formatted(HydroUnit.DESIGN_MARGIN * 22), new V3SteamFeedSpec(31, HydroUnit.DESIGN_MARGIN * 50, 573.15));
        sets = Setpoints.of(ColumnOperatingPoint.of(design));
        var axis = HydroSizing.MODEL.whole().components();
        converted = new double[axis.size()];
        raw = new double[axis.size()];
        COLUMN.feed().forEach((id, n) -> converted[axis.indexOf(id)] = n);
        HydroUnitSheets.GAS_OIL.amounts().forEach((id, n) -> raw[axis.indexOf(id)] = n);
        var ids = new ArrayList<String>();
        for (int i = 0; i < raw.length; i++) if (converted[i] + raw[i] > 0) ids.add(axis.get(i));
        model = HydroSizing.MODEL.on(ids, true);
    }

    /** T-501 on oil {@code share} of the way from the unit's feed to its design's, on a table solved at {@code draws} of its side draws. */
    private static ColumnSolve.Solved run(double share, double draws) {
        double[] feed = new double[raw.length];
        for (int i = 0; i < feed.length; i++) feed[i] = share * converted[i] + (1 - share) * raw[i];
        double rate = Arrays.stream(feed).sum(), p = ColumnSolve.Job.stagePressure(design, design.feedStageNumber());
        double h = HydroSizing.MODEL.whole().flashTP(design.feedTemperatureKelvin(), p, feed.clone(), () -> {}).enthalpy() / rate;
        var steam = design.steamFeeds().stream().map(s -> new ColumnSolve.Steam(sets.steamPerFeed()[0] * rate, s.temperatureKelvin(), Double.NaN)).toList();
        var outcome = ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.COMPOSITION, design, sets, new ColumnSolve.Taken(feed, h, steam), null, ColumnComponents.Condenser.EXCHANGER,
                sets.pumparoundsPerFeed(), p, ColumnSolve.Job.steamPressures(design), List.of(), draws), model, V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {});
        return assertInstanceOf(ColumnSolve.Solved.class, outcome, outcome::toString);
    }

    private static void drawsAt(double share, ColumnSolve.Solved solved) {
        var table = solved.table();
        for (int j = 0; j < sets.drawsPerFeed().length; j++)
            assertEquals(share * sets.drawsPerFeed()[j], table.perFeed(table.product(Port.DRAW, j)), .01 * sets.drawsPerFeed()[j], "draw " + j);
        assertArrayEquals(sets.drawsPerFeed(), table.reference().setpoints().drawsPerFeed(), "the set points stand");
        assertEquals(share < 1, solved.note().contains("side draws at"), solved.note());
    }

    @Test
    void poorlyConvertedOilRunsAtAShareOfTheDraws() {
        drawsAt(.75, run(.2, 1));
    }

    /**
     * T-501 on what it took 5,800 ticks after U-500's settings (batch 2026-12-25-amine-absorption): oil two per cent converted, 21 K under the
     * design's temperature. A fifth of it boils over the steam and next to nothing without, so the start is of a hotter feed; the column then
     * holds a quarter of its draws and strips the hydrogen to its overhead.
     */
    @Test
    void theFirstOilStartsAColumnThatBoilsOnlyOverItsSteam() {
        var axis = HydroSizing.MODEL.whole().components();
        double[] feed = firstOil();
        double feedPressure = 173727, rate = Arrays.stream(feed).sum();
        var outcome = ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.COMPOSITION, design, sets, new ColumnSolve.Taken(feed, 88544, List.of(new ColumnSolve.Steam(33.633, 573.15, Double.NaN))), null,
                ColumnComponents.Condenser.EXCHANGER, new double[0], feedPressure, new double[] {175923}, List.of(), 1), on(feed, true), V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {});
        var solved = assertInstanceOf(ColumnSolve.Solved.class, outcome, outcome::toString);
        drawsAt(.25, solved);
        var table = solved.table();
        double[][] split = table.split(feed);
        int hydrogen = axis.indexOf("Hydrogen");
        assertEquals(feed[hydrogen], split[table.product(Port.OFF_GAS, 0)][hydrogen], .01 * feed[hydrogen]);
        assertEquals(558.3, table.products().get(table.product(Port.BOTTOMS, 0)).temperature(), 1);
    }

    /**
     * What T-501 took 5,200 ticks after U-500's settings: oil at 227 °C that boils next to nothing. The trays over the feed hold 1.6 mol/s of
     * liquid under draws set for 20, so the column runs without them: the gas and a little naphtha go over its top. It is
     * asked without draws first, and no share of them is tried.
     */
    @Test
    void aColumnWhoseDrawTraysAreDryRunsWithoutItsDraws() {
        var axis = HydroSizing.MODEL.whole().components();
        double[] feed = feed("Ethane 0.000003277 Propane 0.000080715 Isobutane 0.0000072418 N-butane 0.00075594 N-pentane 0.01105 crude_pc01 0.02128 crude_pc02 0.070522"
                + " crude_pc03 0.10561 crude_pc04 0.13442 crude_pc05 0.22335 crude_pc06 13.193 crude_pc07 23.807 crude_pc08 18.776 crude_pc09 0.11039"
                + " crude_pc10 0.0000012511 Hydrogen 0.38447 HydrogenSulfide 0.0015258 Ammonia 0.000057989 Water 3.6463");
        long[] checkpoints = {0};
        var outcome = ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.COMPOSITION, design, sets, new ColumnSolve.Taken(feed, 41715.23, List.of(new ColumnSolve.Steam(23.1189, 573.15, Double.NaN))), null,
                ColumnComponents.Condenser.EXCHANGER, new double[0], 173726.65, new double[] {175922.92}, List.of(), 1), on(feed, true), V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> checkpoints[0]++);
        var solved = assertInstanceOf(ColumnSolve.Solved.class, outcome, outcome::toString);
        var table = solved.table();
        assertTrue(solved.note().contains("no side draws"), solved.note());
        for (int j = 0; j < sets.drawsPerFeed().length; j++) assertEquals(-1, table.product(Port.DRAW, j));
        assertArrayEquals(sets.drawsPerFeed(), table.reference().setpoints().drawsPerFeed(), "the set points stand");
        double[][] split = table.split(feed);
        int hydrogen = axis.indexOf("Hydrogen");
        assertEquals(feed[hydrogen], split[table.product(Port.OFF_GAS, 0)][hydrogen], .01 * feed[hydrogen]);
        for (int i = 0; i < feed.length; i++) {
            double out = 0;
            for (double[] product : split) out += product[i];
            assertEquals(feed[i], out, 1e-9 * feed[i], axis.get(i));
        }
        System.out.println("DRY_DRAWS checkpoints=" + checkpoints[0]);
        assertTrue(checkpoints[0] < 1_000_000, "0.2 million for the column without draws; the set draws and their shares take many times that: " + checkpoints[0]);
    }

    /**
     * A start that stands at its feed's own temperature stays there, however little vapour the feed gives: a third of the design's oil in the first
     * at 200 °C over half its steam, under 4 % vapour without it, whose top is at 81 °C. Down from a feed heated to boil the column does not come to it.
     * The design's oil is the one this start was measured on, U-500's sheet of 2026-12-26: on the sheet's own feed since, 5 % richer in naphtha, the start does not solve.
     */
    @Test
    void aStartThatStandsIsNotHeated() {
        var axis = HydroSizing.MODEL.whole().components();
        double[] feed = feed("Propane 8.074e-5 Isobutane 3.131e-5 N-butane 6.597e-4 N-pentane 9.681e-3 crude_pc01 0.0190 crude_pc02 0.06473 crude_pc03 0.1004 crude_pc04 0.1321 crude_pc05 0.2185"
                + " crude_pc06 14.407 crude_pc07 27.131 crude_pc08 21.563 crude_pc09 0.1269 crude_pc10 1.440e-6 Hydrogen 0.8762 HydrogenSulfide 1.089e-3 Ammonia 6.276e-5 Water 5.913");
        double[] oil = feed("Methane 0.00292510 Ethane 0.0109434 Propane 0.981282 Isobutane 4.38390 N-butane 1.64231 Isopentane 2.51784e-11 N-pentane 1.54715 crude_pc01 8.98869 crude_pc02 13.3922 crude_pc03 13.9786"
                + " crude_pc04 13.2679 crude_pc05 10.8911 crude_pc06 22.3952 crude_pc07 26.1415 crude_pc08 12.0047 crude_pc09 0.0290678 crude_pc10 7.38540e-8 Hydrogen 1.09380 HydrogenSulfide 0.0650406 Ammonia 4.27823e-7");
        double rate = Arrays.stream(feed).sum(), of = Arrays.stream(oil).sum();
        for (int i = 0; i < feed.length; i++) feed[i] = .65 * feed[i] + .35 * rate * oil[i] / of;
        double water = feed[axis.indexOf("Water")];
        var dry = on(feed, false);
        var outcome = MaterialRuntime.with(dry.catalog(), design.packageId(), () -> {
            var basis = V3PengRobinsonThermo.fromRegisteredPackage(design.packageId()).componentBasis();
            double[] dryFeed = new double[basis.componentCount()];
            for (int c = 0; c < dryFeed.length; c++) if (!basis.componentId(c).equals("Water")) dryFeed[c] = feed[axis.indexOf(basis.componentId(c))];
            return V3ColumnCalculator.calculateWithStrategy(new V3ColumnInput(design.schemaVersion(), design.packageId(), design.assayId(), basis, dryFeed, 473.15, design.stageCount(), design.feedStageNumber(),
                    design.topPressurePascal(), design.stagePressureDropPascal(), List.of(new V3ColumnSpecification.CondenserOutletTemperature(313.15), new V3ColumnSpecification.OrganicRefluxRatio(3),
                    new V3ColumnSpecification.ReboilerDuty(0)), List.of(), List.of(new V3SteamFeedSpec(design.stageCount() + 1, 13.485, 573.15), new V3SteamFeedSpec(design.feedStageNumber(), water, 473.15)), List.of(),
                    design.columnDiameterMetres()), () -> {}, V3SolveStrategy.AGGRESSIVE, null, V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO);
        });
        var solved = assertInstanceOf(V3ColumnOutcome.Success.class, outcome, outcome::toString);
        assertEquals(354, solved.result().inspection().orElseThrow().nodes().get(1).temperatureKelvin(), 2);
    }

    /** {@code feed}'s compounds alone, with water or without. */
    private static FluidThermodynamics on(double[] feed, boolean water) {
        var axis = HydroSizing.MODEL.whole().components();
        var ids = new ArrayList<String>();
        for (int i = 0; i < feed.length; i++) if (feed[i] > 0 && !axis.get(i).equals("Water")) ids.add(axis.get(i));
        return HydroSizing.MODEL.whole().on(ids, water);
    }

    /** What T-501 took 5,800 ticks after the settings, mol/s. */
    private static double[] firstOil() {
        return feed("Propane 5.826e-4 Isobutane 1.339e-3 N-butane 2.644e-3 N-pentane 0.02597 crude_pc01 0.05134 crude_pc02 0.1464 crude_pc03 0.2117 crude_pc04 0.2681 crude_pc05 0.3805"
                + " crude_pc06 16.343 crude_pc07 30.253 crude_pc08 23.846 crude_pc09 0.1390 Hydrogen 1.0989 HydrogenSulfide 0.01126 Ammonia 8.047e-4 Water 15.215");
    }

    private static double[] feed(String moles) {
        var axis = HydroSizing.MODEL.whole().components();
        double[] feed = new double[axis.size()];
        for (var pair : moles.split(" (?=[A-Zc])")) {
            var at = pair.split(" ");
            feed[axis.indexOf(at[0])] = Double.parseDouble(at[1]);
        }
        return feed;
    }

    /** The table in force at lowered draws: kept while the oil is poor, given up once it brings the liquid. */
    @Test
    void theDrawsComeBackWithTheConversion() {
        drawsAt(.5, run(.2, .5));
        drawsAt(1, run(.5, .5));
    }
}
