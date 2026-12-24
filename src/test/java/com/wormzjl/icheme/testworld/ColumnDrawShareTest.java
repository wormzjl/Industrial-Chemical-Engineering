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

    /** The table in force at lowered draws: kept while the oil is poor, given up once it brings the liquid. */
    @Test
    void theDrawsComeBackWithTheConversion() {
        drawsAt(.5, run(.2, .5));
        drawsAt(1, run(.5, .5));
    }
}
