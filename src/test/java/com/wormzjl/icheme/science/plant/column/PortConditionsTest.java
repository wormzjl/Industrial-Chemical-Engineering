package com.wormzjl.icheme.science.plant.column;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.wormzjl.icheme.science.equipment.ColumnOperatingPoint;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** A port stands at V3's stage pressure: tray 1 at the top pressure, the sump at the bottom tray's. */
class PortConditionsTest {
    private static final double TOP = 200_000, DROP = 1_000;
    private static final ColumnOperatingPoint POINT = new ColumnOperatingPoint("icheme:a", "icheme:b", List.of("Methane"), List.of(1.0), 600, TOP, DROP, 330, 2, 0,
            List.of(new ColumnOperatingPoint.Steam(1, 500), new ColumnOperatingPoint.Steam(1, 510)), List.of(.1), List.of());
    private static final ColumnTrays TRAYS = new ColumnTrays(20, 12, List.of(6), List.of(15, 21), List.of());

    private static double pressure(Port port, int index) {
        return PortConditions.estimate(POINT, TRAYS, port, index).pressure();
    }

    @Test void aPortStandsAtItsStagesPressure() {
        assertEquals(TOP + 11 * DROP, pressure(Port.FEED, 0), "feed on tray 12");
        assertEquals(TOP + 5 * DROP, pressure(Port.DRAW, 0), "draw on tray 6");
        assertEquals(TOP + 14 * DROP, pressure(Port.STEAM, 0), "steam on tray 15");
    }

    @Test void theSumpStandsAtTheBottomTraysPressure() {
        assertEquals(TOP + 19 * DROP, pressure(Port.BOTTOMS, 0), "bottoms");
        assertEquals(TOP + 19 * DROP, pressure(Port.STEAM, 1), "steam into the sump, stage 21");
    }

    /**
     * WP8 of batch 2026-11-27-port-lines-and-desalter-unit: on a design, each port at its stage of the interval given. The
     * default crude column (40 trays, feed 37, draws 10, 18, 28, steam into the sump, top 250 kPa) at its start's drop,
     * 21,349.3 Pa over 39 intervals (step A): the draws at 254.93, 259.31 and 264.78 kPa, the feed at 269.71, the bottoms
     * and the sump's steam at 271.35, the condenser's ports at the top.
     */
    @Test void onADesignEachPortStandsAtItsStageOfTheInterval() {
        var catalog = com.wormzjl.icheme.science.material.MaterialCatalog.bundled();
        var design = com.wormzjl.icheme.science.column.v3.V3ColumnPresets.input(catalog.presets().column(catalog.presets().network().defaultColumnPreset()), catalog);
        double top = 250_000, interval = 21_349.3 / 39;
        assertEquals(top, design.topPressurePascal());
        assertEquals(top + 36 * interval, PortConditions.pressure(design, interval, Port.FEED, 0), 1e-9, "feed on tray 37");
        assertEquals(269_707.0, PortConditions.pressure(design, interval, Port.FEED, 0), .1);
        int[] trays = {10, 18, 28};
        double[] kpa = {254_926.8, 259_306.1, 264_780.3};
        for (int i = 0; i < 3; i++) {
            assertEquals(top + (trays[i] - 1) * interval, PortConditions.pressure(design, interval, Port.DRAW, i), 1e-9, "draw " + i);
            assertEquals(kpa[i], PortConditions.pressure(design, interval, Port.DRAW, i), .1, "draw " + i);
        }
        assertEquals(top + 39 * interval, PortConditions.pressure(design, interval, Port.BOTTOMS, 0), 1e-9, "bottoms on tray 40");
        assertEquals(top + 39 * interval, PortConditions.pressure(design, interval, Port.STEAM, 0), 1e-9, "steam into the sump, stage 41");
        assertEquals(271_349.3, PortConditions.pressure(design, interval, Port.STEAM, 0), .1);
        for (var port : List.of(Port.OFF_GAS, Port.SOUR_WATER, Port.DISTILLATE)) assertEquals(top, PortConditions.pressure(design, interval, port, 0), port.name());
        assertEquals(Double.NaN, PortConditions.pressure(design, interval, Port.DRAW, 3), "no fourth draw");
        assertEquals(Double.NaN, PortConditions.pressure(design, interval, Port.STEAM, 1), "no second steam");
        assertEquals(TOP + 14 * DROP, PortConditions.stage(TOP, DROP, 20, 15), "the estimate's rule");
        assertEquals(TOP + 19 * DROP, PortConditions.stage(TOP, DROP, 20, 21), "the sump");
    }

    @Test void theCondensersPortsStandAtTheTopPressure() {
        for (var port : List.of(Port.OFF_GAS, Port.SOUR_WATER, Port.DISTILLATE)) assertEquals(TOP, pressure(port, 0), port.name());
        assertEquals(844_375, pressure(Port.MOTIVE, 0), 1, "an ejector's steam where it still discharges to the ambient, whatever the top");
    }
}
