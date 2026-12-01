package com.wormzjl.icheme.client.gui.screens.inventory;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.client.gui.common.BoundaryFigure;
import com.wormzjl.icheme.client.gui.common.ControlColumns;
import com.wormzjl.icheme.client.gui.common.DeviceMeters;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.network.FluidNetwork;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * A composition sensor's readings on the device screens (batch 2026-12-01-control-system, brief 6, section 6.7): every
 * builder skips them, with no row and no exception; the sensor's own page comes with its own brief.
 */
class CompositionRowsTest {
    private static final HeatControlColumn.Texts T = (key, args) -> args.length == 0 ? key : key + Arrays.toString(args);
    private static final List<String> AXIS = List.of("Hexane", "Water");
    private static final List<Double> WEIGHTS = List.of(0.086, 0.018);

    private static final Sensor.Reading PRESSURE = new Sensor.Reading(new UUID(1, 1), Sensor.Kind.PRESSURE, "pressure_top", 120000, 0, 0, 100, Instrument.Availability.AVAILABLE);

    /** Readings of composition channels on one sample tap, each availability, beside one pressure reading. */
    private static List<Sensor.Reading> readings() {
        var out = new ArrayList<Sensor.Reading>();
        out.add(PRESSURE);
        int i = 0;
        for (var availability : Instrument.Availability.values())
            out.add(new Sensor.Reading(new UUID(7, i++), Sensor.Kind.COMPOSITION, Sensor.SAMPLE_TAP, .25, 0, 1, 100, availability));
        return out;
    }

    private static FluidView view() {
        var state = new FluidView.State(120000, 320, 1.0, 600, new double[] {0.6, 0.4, 0}, new double[][] {{100, 0}, {0, 50}, {0, 0}}, SolidInventory.EMPTY, 4.0);
        var tank = new FluidView.Tank(2, false, 0, 0, 4.0, 101325.0, 120000.0);
        return new FluidView(2, 1, 100, 100, "FULL", state, 0, List.of(), null, 1, List.of(), null, null, List.of(), tank);
    }

    @Test
    void theDoorMetersShowNoCompositionRow() {
        java.util.function.Function<List<Sensor.Reading>, DeviceMeters> meters = sensors -> new DeviceMeters(
                new DeviceMeters.Data(Kind.RESERVOIR, view(), AXIS, WEIGHTS, true, null, false, sensors), null, DeviceMeters.PhaseRatioBasis.MOLAR,
                TemperatureUnit.KELVIN, PressureUnit.KILOPASCAL, FlowRateUnit.PER_HOUR, true, T);
        var with = assertDoesNotThrow(() -> meters.apply(readings()).meters());
        assertEquals(meters.apply(List.of(PRESSURE)).meters(), with, "the composition readings add no row");
        assertTrue(with.stream().anyMatch(m -> m.key().equals("pressure_probe")), "the pressure sensor keeps its row");
    }

    @Test
    void theBoundaryOverviewShowsNoCompositionInstrument() {
        var controls = new FluidNetwork.Controls(298.15, 101325, .05, .000045, .01, 500000, new double[] {1, 0});
        java.util.function.Function<List<Sensor.Reading>, BoundaryOverviewData.Overview> overview = sensors -> BoundaryOverviewData.view(BoundaryFigure.Kind.FLARE,
                new FluidNetwork.MenuData(Kind.RESERVOIR, view(), controls, AXIS, List.of(), "", Map.of(), WEIGHTS, sensors, null),
                TemperatureUnit.KELVIN, PressureUnit.KILOPASCAL, FlowRateUnit.PER_HOUR, T);
        var with = assertDoesNotThrow(() -> overview.apply(readings()));
        assertEquals(overview.apply(List.of(PRESSURE)).figure().instruments(), with.figure().instruments());
        assertEquals(1, with.figure().instruments().size(), "the pressure sensor only");
    }

    /** The panel screen reads an input's kind by name ({@code ControlPanelScreen}): every sensor kind, the next one too, names a variable. */
    @Test
    void everySensorKindNamesAControlColumnsVariable() {
        for (var kind : Sensor.Kind.values()) assertEquals(kind.name(), assertDoesNotThrow(() -> ControlColumns.Variable.valueOf(kind.name()), kind.name()).name());
    }
}
