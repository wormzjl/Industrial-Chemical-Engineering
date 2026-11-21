package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FurnaceStatusTest {
    private static final HeatControlColumn.Texts TEXT = (key, args) -> key + (args.length > 0 ? " " + args[0] : "");

    @Test
    void bothCoilsUseTheRadiantOutletAndFuelAlarmTakesPriority() {
        var radiant = FurnaceStatus.read(view("RADIANT", List.of(), true), true, TemperatureUnit.CELSIUS, TEXT);
        var convection = FurnaceStatus.read(view("CONVECTION", List.of(), true), true, TemperatureUnit.CELSIUS, TEXT);
        assertEquals(radiant, convection);
        assertTrue(radiant.warning());
        assertTrue(radiant.text().contains("10.0 °C"), radiant.text());

        var limited = FurnaceStatus.read(view("CONVECTION", List.of("LOW FUEL"), true), true, TemperatureUnit.CELSIUS, TEXT);
        assertEquals(new FurnaceStatus.Reading("overview.furnace.status.low_fuel", true), limited);
        var noSample = FurnaceStatus.read(view("CONVECTION", List.of(), false), true, TemperatureUnit.CELSIUS, TEXT);
        assertEquals(new FurnaceStatus.Reading("overview.furnace.status.firing", false), noSample);
        var off = FurnaceStatus.read(view("CONVECTION", List.of(), false), false, TemperatureUnit.CELSIUS, TEXT);
        assertEquals(new FurnaceStatus.Reading("heat_status.burners_out", false), off);
    }

    @Test
    void invalidTextCannotBlockStoppingButValidDraftStillApplies() {
        assertEquals(520, FurnaceStatus.targetForApply(() -> { throw new IllegalArgumentException(); }, false, 520));
        assertEquals(520, FurnaceStatus.targetForApply(() -> -1, false, 520));
        assertEquals(510, FurnaceStatus.targetForApply(() -> 510, false, 520));
        assertThrows(IllegalArgumentException.class, () -> FurnaceStatus.targetForApply(() -> Double.NaN, true, 520));
    }

    private static FluidView view(String side, List<String> alarms, boolean outlet) {
        var ports = outlet ? List.of(new FluidView.Port("RADIANT_OUTLET", 510.0, 200_000.0, 1,
                new double[3][1], new double[3])) : List.<FluidView.Port>of();
        var heat = new FluidView.Heat("FIRED_HEATER", side, true, side.equals("RADIANT") ? 510 : 380,
                100, null, null, 1.0, 520.0, null, null)
                .with("burners", null, "NONE", ports, null)
                .withFuel(new FluidView.Fuel(.01, 50_000_000, 500_000, 600_000, 100, alarms));
        return new FluidView(1, 1, 1, 1, "STEADY", null, 1, List.of()).withHeat(heat);
    }
}
