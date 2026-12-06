package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.control.FlowsheetPanel;
import com.wormzjl.icheme.client.gui.control.ProgramUnits;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DcsStreamDetailsTest {
    private static final ProgramUnits UNITS = new ProgramUnits(TemperatureUnit.CELSIUS, PressureUnit.BAR, FlowRateUnit.PER_MINUTE);
    private static final String KEY = "control.flowsheet.stream.";

    @Test
    void showsConvertedMeasurementsAndPlacesComposition() {
        var sample = new DcsStreamDetails.Sample(DcsStreamDetails.Quality.AVAILABLE, 2.5, 100, 373.15, 250_000,
                List.of(new DcsStreamDetails.Component("water", 1)));
        var measure = Measure.fixed(6);
        var view = view(sample);

        assertReading(view, 0, "100.0", "°C");
        assertReading(view, 1, "2.50", "bar");
        assertReading(view, 2, "150.00", "kg/min");
        assertReading(view, 3, "6.0", "kmol/min");
        assertNotNull(view.composition());
        var slot = assertInstanceOf(Column.Gap.class, view.contents().rows().getFirst());
        assertEquals(view.composition().height(), slot.height());
        var column = Column.place(List.of(view.readings()), 0, 0, FlowsheetPanel.WIDTH - 16, measure, Column.Metrics.COMPACT);
        assertTrue(column.bounds().h() <= 106, "The four readouts should fit below Back in the compact console");
    }

    @Test
    void distinguishesAStoppedStreamFromOneWithoutReadings() {
        var stopped = view(new DcsStreamDetails.Sample(DcsStreamDetails.Quality.NO_FLOW, 0, 0, Double.NaN, 125_000, List.of()));
        assertReading(stopped, 0, "—", "°C");
        assertReading(stopped, 1, "1.25", "bar");
        assertReading(stopped, 2, "0.00", "kg/min");
        assertReading(stopped, 3, "0.0", "kmol/min");
        assertStatus(stopped, "no_flow");

        var missing = view(DcsStreamDetails.Sample.UNAVAILABLE);
        assertReading(missing, 1, "—", "bar");
        assertReading(missing, 2, "—", "kg/min");
        assertStatus(missing, "unavailable");
    }

    private static DcsStreamDetails.View view(DcsStreamDetails.Sample sample) {
        return DcsStreamDetails.of(sample, UNITS, FlowsheetPanel.WIDTH - 16, Measure.fixed(6), (key, args) -> switch (key) {
            case "flowsheet.door.temperature" -> "Temperature";
            case "flowsheet.door.pressure" -> "Pressure";
            case KEY + "readings" -> "Readings";
            case KEY + "mass_flow" -> "Mass flow";
            case KEY + "molar_flow" -> "Molar flow";
            default -> key;
        }, id -> id,
                Comparator.naturalOrder());
    }

    private static void assertReading(DcsStreamDetails.View view, int index, String value, String unit) {
        var row = assertInstanceOf(Column.Reading.class, view.readings().rows().get(index));
        assertEquals(value, row.value());
        assertEquals(unit, row.unit());
    }

    private static void assertStatus(DcsStreamDetails.View view, String status) {
        var line = assertInstanceOf(Column.Line.class, view.readings().rows().getLast());
        assertEquals(KEY + status, line.text());
        assertNull(view.composition());
    }
}
