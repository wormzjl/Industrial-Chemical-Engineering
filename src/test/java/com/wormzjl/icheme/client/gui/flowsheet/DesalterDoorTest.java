package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetRun;
import com.wormzjl.icheme.science.flowsheet.FlowsheetSolver;
import com.wormzjl.icheme.science.flowsheet.Params;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The sheet desalter's Desalting meters (batch 2026-11-16-solute-reaction-system, WP6 P5c): Salt in, the inlet's Contents salt
 * (the chlorine of {@code salt} and {@code hydrolysable_chloride} over the oil's kg, as sodium chloride, as a stream's and a
 * vessel's page read it), Salt out, in times one less the unit's Removed. The medium crude's assay (91 mg/kg of chloride,
 * 0.1667 of it hydrolysable) with 5 % wash water at 120 °C through the default vessel: 150.0 to 14.9 mg/kg (45.7 to 4.5 PTB
 * before the owner's metric units), 90.1 % removed. A dry feed
 * removes nothing; a feed that states no salt leaves the meters empty.
 */
class DesalterDoorTest {
    private static final Map<String, Double> ASSAY = Map.of("salt", 91e-6 * (1 - .1667), "hydrolysable_chloride", 91e-6 * .1667);

    private static Flowsheet.Feed crude(double wash, Map<String, Double> targets) {
        var base = com.wormzjl.icheme.science.column.v3.V3ColumnPresets.input(SheetFixture.CATALOG.presets().column(SheetFixture.CATALOG.presets().network().defaultColumnPreset()), SheetFixture.CATALOG);
        var ids = base.componentBasis().componentIds();
        var model = SheetFixture.FLUIDS.model();
        var axis = model.components();
        double[] flows = base.feedComponentMolarFlowsMolPerSecond(), mw = model.molecularWeights();
        var amounts = new LinkedHashMap<String, Double>();
        double oil = 0;
        for (int i = 0; i < flows.length; i++)
            if (flows[i] > 0) {
                amounts.put(ids.get(i), flows[i]);
                oil += flows[i] * mw[axis.indexOf(ids.get(i))];
            }
        amounts.merge("Water", wash * oil / mw[mw.length - 1], Double::sum);
        return new Flowsheet.Feed(393.15, 10e5, amounts, List.of(), new com.google.gson.JsonObject(), new Flowsheet.Crude("medium_crude", Map.of(), new com.google.gson.JsonObject(), targets));
    }

    /** The door's three Desalting meters: Salt in, Salt out, Removed, as shown. */
    private static List<String> meters(Flowsheet.Feed feed) {
        var sheet = new Flowsheet(SheetFixture.basis(), List.of(new Flowsheet.Unit("V", "desalter", "V-101", 200, 60, Params.none())),
                List.of(new Flowsheet.Stream("feed", "CRUDE", null, new Flowsheet.End("V", "in"), feed), new Flowsheet.Stream("oil", "OIL", new Flowsheet.End("V", "oil"), null, null),
                        new Flowsheet.Stream("brine", "BRINE", new Flowsheet.End("V", "brine"), null, null)), FlowsheetSolver.Settings.DEFAULT);
        var run = com.wormzjl.icheme.science.flowsheet.FlowsheetRuns.run(sheet, SheetFixture.CATALOG, () -> {
        });
        assertEquals(FlowsheetRun.Status.STEADY, run.status(), () -> "log " + run.log());
        var texts = new SheetFixture.Texts();
        var editor = SheetFixture.editor(sheet);
        var x = new SheetContext(editor, new SheetState(editor.sheet(), sheet, run, 1.2, null), SheetUnits.DEFAULT, texts, texts.measure, SheetFixture.FLUIDS, SimulatorHost.NONE, List.of());
        var door = UnitDoors.door(x, "V", new Door.View());
        var found = new LinkedHashMap<String, String>();
        for (var row : rows(door.columns().getFirst())) if (row instanceof Column.Reading r && r.key().startsWith("meter:desalt_")) found.put(r.key(), r.value() + " " + r.unit());
        assertEquals(List.of("meter:desalt_salt_in", "meter:desalt_salt_out", "meter:desalt_removed"), List.copyOf(found.keySet()), "the three meters, in the world's order");
        System.out.printf(Locale.ROOT, "WP6 P5c door: %s%n", found);
        return found.values().stream().map(v -> v.split(" ", -1)[0]).toList();
    }

    private static List<Column.Row> rows(List<Column.Row> rows) {
        var out = new java.util.ArrayList<Column.Row>();
        for (var row : rows) {
            out.add(row);
            if (row instanceof Column.Group g) out.addAll(rows(g.rows()));
        }
        return out;
    }

    @Test void theMetersReadTheSaltInAndOutInMgPerKgAndTheShareRemoved() {
        var values = meters(crude(.05, ASSAY));
        double in = Double.parseDouble(values.get(0)), out = Double.parseDouble(values.get(1)), removed = Double.parseDouble(values.get(2));
        assertEquals(150.0, in, .05, "salt in, mg of sodium chloride per kg of oil");
        assertEquals(14.9, out, .1, "salt out, mg of sodium chloride per kg of oil");
        assertEquals(90.1, removed, .05, "removed, %");
        assertEquals(in * (1 - removed / 100), out, .1, "out is in times one less removed");
    }

    @Test void aDryFeedRemovesNothingAndAFeedWithoutSaltLeavesTheMetersEmpty() {
        var dry = meters(crude(0, ASSAY));
        assertEquals(dry.get(0), dry.get(1), "nothing removed without wash water");
        assertEquals("0.0", dry.get(2));
        assertEquals(List.of("", "", ""), meters(crude(.05, Map.of())), "no salt entered: empty meters");
    }
}
