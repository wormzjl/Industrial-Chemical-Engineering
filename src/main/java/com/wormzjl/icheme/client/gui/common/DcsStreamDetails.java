package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.control.ProgramUnits;
import com.wormzjl.icheme.client.gui.flowsheet.SheetUnits;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import org.jetbrains.annotations.Nullable;

/** Read-only stream readouts and the simulator's component table, fed by a console's published pipe sample. */
public final class DcsStreamDetails {
    private static final String KEY = "control.flowsheet.stream.";
    // PanelSkin.well uses 6 px on each side and 13 px vertically. Leave a pixel inside the well.
    private static final int TABLE_MARGIN = 7;

    public enum Quality { AVAILABLE, NO_FLOW, UNAVAILABLE }

    public record Component(String id, double moleFraction) {}

    public record Sample(Quality quality, double massFlow, double molarFlow, double temperature, double pressure,
                         List<Component> components) {
        public static final Sample UNAVAILABLE = new Sample(Quality.UNAVAILABLE, Double.NaN, Double.NaN, Double.NaN,
                Double.NaN, List.of());

        public Sample {
            components = List.copyOf(components);
        }
    }

    public record View(Column.Group readings, Column.Group contents, @Nullable Composition composition) {}

    /** Already placed at the width of the panel's composition well. */
    public static final class Composition {
        private final CompositionTable.Placed table;
        private final int width;

        private Composition(CompositionTable table, int width, Measure measure) {
            this.table = table.place(width, measure);
            this.width = width;
        }

        public int height() {
            return table.height() + 2 * TABLE_MARGIN;
        }

        public void draw(Canvas canvas, Rect box) {
            var inner = new Rect(box.x() + 1, box.y() + 1, width, table.height());
            table.draw(canvas, inner, inner.y(), canvas.measure(), false);
        }
    }

    private DcsStreamDetails() {}

    public static View of(Sample sample, ProgramUnits units, int panelWidth, Measure measure,
                          HeatControlColumn.Texts t, Function<String, String> names, Comparator<String> order) {
        var sheet = new SheetUnits(units.temperature(), units.pressure(), units.time(), SheetUnits.Basis.MOLE);
        String massUnit = units.time().unit("kg");
        String molesUnit = sheet.molesUnit();
        var readings = new ArrayList<Column.Row>();
        readings.add(new Column.Reading("stream_temperature", t.get("flowsheet.door.temperature"), sheet.t(sample.temperature()),
                units.temperature().symbol(), null));
        readings.add(new Column.Reading("stream_pressure", t.get("flowsheet.door.pressure"), sheet.p(sample.pressure()),
                units.pressure().symbol(), null));
        readings.add(new Column.Reading("stream_mass_flow", t.get(KEY + "mass_flow"),
                SheetUnits.reading(2, units.time().display(sample.massFlow())), massUnit, null));
        readings.add(new Column.Reading("stream_molar_flow", t.get(KEY + "molar_flow"), sheet.moles(sample.molarFlow()),
                molesUnit, null));
        if (sample.quality() == Quality.NO_FLOW) readings.add(new Column.Line(t.get(KEY + "no_flow"), Palette.MUTED));
        if (sample.quality() == Quality.UNAVAILABLE) readings.add(new Column.Line(t.get(KEY + "unavailable"), Palette.MUTED));
        // Let flow units wrap at the slash, keeping enough room for the readout labels alongside.
        int suffix = Math.max(Column.UNIT, Math.max(measure.width("kmol"), measure.width(units.time().unit(""))));
        var readouts = new Column.Group(t.get(KEY + "readings"), t.get(KEY + "readings.hint"), readings, suffix, true);

        if (sample.components().isEmpty()) {
            var contents = new Column.Group(t.get(KEY + "composition"), null,
                    List.of(new Column.Line(t.get(KEY + "composition_unavailable"), Palette.MUTED)));
            return new View(readouts, contents, null);
        }
        var parts = sample.components().stream().map(part -> new CompositionTable.Component(part.id(), part.moleFraction(),
                sheet.moles(sample.molarFlow() * part.moleFraction()))).toList();
        var table = CompositionTable.components(t.get("flowsheet.label.component"), t.get("flowsheet.label.mole_percent"),
                molesUnit, parts, names, order);
        var composition = new Composition(table, panelWidth - 2 * (Column.INSET + TABLE_MARGIN), measure);
        var contents = new Column.Group(t.get(KEY + "composition"), t.get(KEY + "composition.hint"),
                List.of(new Column.Gap(composition.height())));
        return new View(readouts, contents, composition);
    }
}
