package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.column.v3.V3ColumnCalculator;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnOperatingPoint;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.plant.column.ColumnSolve;
import com.wormzjl.icheme.science.plant.column.DriftBands;
import com.wormzjl.icheme.science.plant.column.Port;
import com.wormzjl.icheme.science.plant.column.Setpoints;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * U-500's T-501 on its first oil (batch 2026-12-23-test-world-hydroprocessing, start review issue 5): poorly converted oil brings
 * less diesel than its side draw is set for, and the column runs at a share of its draws.
 */
class ColumnDrawShareTest {
    private static V3ColumnInput design;
    private static FluidThermodynamics model;
    private static double[] converted, raw;
    private static Setpoints sets;

    @BeforeAll
    static void column() {
        design = HydroCrackerUnit.column(HydroSizing.CATALOG, HydroCrackerUnit.SIZED);
        sets = Setpoints.of(ColumnOperatingPoint.of(design));
        var axis = HydroSizing.MODEL.whole().components();
        converted = new double[axis.size()];
        raw = new double[axis.size()];
        HydroCrackerUnit.SIZED.column().feed().forEach((id, n) -> converted[axis.indexOf(id)] = n);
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
        double[] feed = new double[axis.size()];
        for (var pair : ("Propane 5.826e-4 Isobutane 1.339e-3 N-butane 2.644e-3 N-pentane 0.02597 crude_pc01 0.05134 crude_pc02 0.1464 crude_pc03 0.2117 crude_pc04 0.2681 crude_pc05 0.3805"
                + " crude_pc06 16.343 crude_pc07 30.253 crude_pc08 23.846 crude_pc09 0.1390 Hydrogen 1.0989 HydrogenSulfide 0.01126 Ammonia 8.047e-4 Water 15.215").split(" (?=[A-Zc])")) {
            var at = pair.split(" ");
            feed[axis.indexOf(at[0])] = Double.parseDouble(at[1]);
        }
        var ids = new ArrayList<String>();
        for (int i = 0; i < feed.length; i++) if (feed[i] > 0 && !axis.get(i).equals("Water")) ids.add(axis.get(i));
        double feedPressure = 173727, rate = Arrays.stream(feed).sum();
        var outcome = ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.COMPOSITION, design, sets, new ColumnSolve.Taken(feed, 88544, List.of(new ColumnSolve.Steam(33.633, 573.15, Double.NaN))), null,
                ColumnComponents.Condenser.EXCHANGER, new double[0], feedPressure, new double[] {175923}, List.of(), 1), HydroSizing.MODEL.on(ids, true), V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {});
        var solved = assertInstanceOf(ColumnSolve.Solved.class, outcome, outcome::toString);
        drawsAt(.25, solved);
        var table = solved.table();
        double[][] split = table.split(feed);
        int hydrogen = axis.indexOf("Hydrogen");
        assertEquals(feed[hydrogen], split[table.product(Port.OFF_GAS, 0)][hydrogen], .01 * feed[hydrogen]);
        double boiled = 0;
        for (var port : List.of(Port.DISTILLATE, Port.DRAW)) for (int j = 0; table.product(port, j) >= 0 && j < (port == Port.DRAW ? 2 : 1); j++) boiled += table.perFeed(table.product(port, j));
        System.out.printf("T501 first oil: %.4f of the feed leaves above the feed tray, bottoms at %.1f °C%n", boiled, table.products().get(table.product(Port.BOTTOMS, 0)).temperature() - 273.15);
        assertEquals(558.3, table.products().get(table.product(Port.BOTTOMS, 0)).temperature(), 1);
    }

    /** The table in force at lowered draws: kept while the oil is poor, given up once it brings the liquid. */
    @Test
    void theDrawsComeBackWithTheConversion() {
        drawsAt(.5, run(.2, .5));
        drawsAt(1, run(.5, .5));
    }
}
