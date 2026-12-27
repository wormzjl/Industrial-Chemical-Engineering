package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.client.gui.common.CalculatorColumn;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.science.column.v3.V3ColumnInspection;
import com.wormzjl.icheme.science.display.DisplayUnit;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetSolver;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import java.util.List;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * In the simulator's doors every flow and pressure entry follows the display keys (D1 and D2, 2026-11-04): the number it shows, its unit and how it
 * reads what is typed. A unit's own flow stays molar, for a draw's or an outlet's makeup is known only after a run; only its time follows the key.
 * D2 was the column's top pressure shown in kPa under a fixed "bar"; D1 a splitter's typed flow read as kmol/h whatever the time key.
 */
class DoorUnitsTest {
    private static final SheetUnits KPA_PER_MINUTE = new SheetUnits(DisplayUnit.TemperatureUnit.CELSIUS, DisplayUnit.PressureUnit.KILOPASCAL, DisplayUnit.FlowRateUnit.PER_MINUTE,
            SheetUnits.Basis.MASS);

    private static SheetContext context(SheetEditor editor, SheetUnits units) {
        var texts = new SheetFixture.Texts();
        return new SheetContext(editor, new SheetState(editor.sheet(), null, null, 1.2, null), units, texts, texts.measure, SheetFixture.FLUIDS, SimulatorHost.NONE, java.util.List.of());
    }

    private static @Nullable Column.Field field(List<Column.Row> rows, String key) {
        for (var row : rows) {
            if (row instanceof Column.Field f && f.key().equals(key)) return f;
            if (row instanceof Column.Group g && field(g.rows(), key) instanceof Column.Field f) return f;
        }
        return null;
    }

    private static Column.Field field(Door door, String key) {
        for (var column : door.columns()) if (field(column, key) instanceof Column.Field f) return f;
        throw new AssertionError("no entry " + key);
    }

    @Test
    void theColumnDoorsPressureAndFlowsFollowTheKeys() {
        var editor = SheetFixture.editor(SheetFixture.sample());
        var view = new Door.View();
        view.connection = CalculatorColumn.Connection.DRAW;
        for (var units : List.of(SheetUnits.DEFAULT, KPA_PER_MINUTE)) {
            var x = context(editor, units);
            var door = ColumnDoors.door(x, "T-101", view);
            var column = ColumnDoor.of(editor.unit("T-101").params());
            assertEquals(units.pressure().symbol(), field(door, "s7").unit(), "top pressure's unit");
            assertEquals(units.p(column.topPressure()), door.values().get("s7"), "top pressure's number in that unit");
            assertEquals(units.molesUnit(), field(door, "d0rate").unit(), "a draw's flow: molar, on the time key");
            assertEquals(units.moles(column.draws().getFirst().flow()), door.values().get("d0rate"));
        }
        var x = context(editor, KPA_PER_MINUTE);
        var door = ColumnDoors.door(x, "T-101", view);
        door.actions().entry("s7", "300");
        door.actions().entry("d0rate", "6");
        var column = ColumnDoor.of(editor.unit("T-101").params());
        assertEquals(3e5, column.topPressure(), 1e-6, "300 kPa typed");
        assertEquals(6 * 1000 / 60.0, column.draws().getFirst().flow(), 1e-9, "6 kmol/min typed");
    }

    /** The column door's Results glass reads on the keys as its entries do (1b, 2026-11-04): Products and Tray, flows molar on the time key. */
    @Test
    void theColumnsResultsGlassReadsOnTheKeys() {
        var editor = SheetFixture.editor(SheetFixture.sample());
        var x = context(editor, KPA_PER_MINUTE);
        assertEquals(List.of("6.0 kmol/min", "120.0 kg/min", "100.0 °C", "250.0 kPa"), values(ColumnGlass.streamPairs(x, 100, 2, 373.15, 250_000)), "Products: 100 mol/s, 2 kg/s, 373.15 K, 250 kPa");
        var heads = ColumnGlass.productHeader(x);
        assertEquals("kmol/min", heads.get(2));
        assertEquals("kg/min", heads.get(4));
        var node = new V3ColumnInspection.Node(373.15, 250_000, 100, 50, 10, 0, List.of(1.0), List.of(1.0));
        assertEquals(List.of("100.0 °C", "250.0 kPa", "0.700 kPa", "6.0 kmol/min", "3.0 kmol/min", "0.600 kmol/min", "0.0 kmol/min"), values(ColumnGlass.nodePairs(x, node, 700)), "Tray: a flow under 1 to three significant figures");
        assertEquals(List.of("100.0 °C", "2.50 bar", "0.0070 bar", "360.0 kmol/h", "180.0 kmol/h", "36.0 kmol/h", "0.0 kmol/h"), values(ColumnGlass.nodePairs(context(editor, SheetUnits.DEFAULT), node, 700)),
                "the default keys; a tray's drop two digits finer than a pressure");
        assertEquals("—", ColumnGlass.nodePairs(x, node, Double.NaN).get(2).get(1), "the condenser and the reboiler have no tray drop");
        // 1c: the Profiles view's drops and the status line's column drop go the same way.
        assertEquals("21.500 kPa", ColumnGlass.dropText(x, 21_500));
        assertEquals("0.2150 bar", ColumnGlass.dropText(context(editor, SheetUnits.DEFAULT), 21_500));
    }

    /** The column door's Service keys (batch 2026-12-25-amine-absorption): one edit each, the reflux ratio kept for the way back, and what amine service refuses on the status line. */
    @Test
    void theColumnDoorSetsItsService() {
        var editor = SheetFixture.editor(SheetFixture.sample());
        var view = new Door.View();
        double ratio = ColumnDoor.of(editor.unit("T-101").params()).reflux();
        assertNotNull(field(ColumnDoors.door(context(editor, SheetUnits.DEFAULT), "T-101", view), "s6"));
        ColumnDoors.door(context(editor, SheetUnits.DEFAULT), "T-101", view).actions().button("service:amine");
        assertEquals(com.wormzjl.icheme.science.equipment.ColumnService.AMINE, ColumnDoor.of(editor.unit("T-101").params()).service());
        var x = context(editor, SheetUnits.DEFAULT);
        var amine = ColumnDoors.door(x, "T-101", view);
        assertTrue(amine.columns().stream().allMatch(rows -> field(rows, "s6") == null), "no reflux ratio");
        assertEquals(x.text("door.status.amine_draws"), amine.status(), "the sample's draws");
        amine.actions().button("service:hydrocarbon");
        var back = ColumnDoor.of(editor.unit("T-101").params());
        assertEquals(com.wormzjl.icheme.science.equipment.ColumnService.HYDROCARBON, back.service());
        assertEquals(ratio, back.reflux(), 0);
    }

    /** An amine in a hydrocarbon column's feed is on its status line before any run; the service the column needs takes it away. */
    @Test
    void anAmineInAHydrocarbonColumnIsSaidBeforeTheRun() {
        var sample = SheetFixture.sample();
        var column = sample.units().stream().filter(u -> u.id().equals("T-101")).findFirst().orElseThrow();
        var view = new Door.View();
        SheetEditor editor = null;
        for (var amounts : List.of(java.util.Map.of("Water", 60.0, "Methane", 8.0), java.util.Map.of("Water", 60.0, "Methyldiethanolamine", 8.0))) {
            var feed = new Flowsheet.Stream("F", "F", null, new Flowsheet.End("T-101", "feed"), new Flowsheet.Feed(330, 8e5, amounts, List.of()));
            editor = SheetFixture.editor(new Flowsheet(sample.basis(), List.of(column), List.of(feed), sample.settings()));
            var x = context(editor, SheetUnits.DEFAULT);
            assertEquals(amounts.containsKey("Methyldiethanolamine"), x.text("column.unserved").equals(ColumnDoors.door(x, "T-101", view).status()));
        }
        var x = context(editor, SheetUnits.DEFAULT);
        assertEquals(x.text("column.unserved"), ColumnDoors.door(x, "T-101", view).status());
        ColumnDoors.door(x, "T-101", view).actions().button("service:amine");
        x = context(editor, SheetUnits.DEFAULT);
        assertNotEquals(x.text("column.unserved"), ColumnDoors.door(x, "T-101", view).status());
    }

    /**
     * The door without a condenser (batch 2026-12-25-amine-absorption): the Equipment page's None makes it an absorber, whose draws go, whose
     * trays count from its top one and whose gas and solvent are its streams'; it saves with both streams there; a condenser comes back whole.
     */
    @Test
    void theColumnDoorWithoutACondenserIsAnAbsorber() {
        var c = com.wormzjl.icheme.science.plant.column.AbsorberTestCase.treater();
        var sample = SheetFixture.sample();
        var column = sample.units().stream().filter(u -> u.id().equals("T-101")).findFirst().orElseThrow();
        var gas = new Flowsheet.Stream("G", "G", null, new Flowsheet.End("T-101", "feed"), new Flowsheet.Feed(c.gasKelvin(), 48e5, amounts(c.gas()), List.of()));
        var lean = new Flowsheet.Stream("S", "S", null, new Flowsheet.End("T-101", "solvent"), new Flowsheet.Feed(c.solventKelvin(), 48e5, amounts(c.solvent()), List.of()));
        var editor = SheetFixture.editor(new Flowsheet(sample.basis(), List.of(column), List.of(gas), sample.settings()));
        var view = new Door.View();
        view.tab = CalculatorColumn.Page.EQUIPMENT.ordinal();
        int trays = ColumnDoor.of(column.params()).stages();
        ColumnDoors.door(context(editor, SheetUnits.DEFAULT), "T-101", view).actions().button("condenser:none");
        var door = ColumnDoor.of(editor.unit("T-101").params());
        assertTrue(door.absorber());
        assertFalse(editor.unit("T-101").params().json().has("draws"));
        var x = context(editor, SheetUnits.DEFAULT);
        assertNull(ColumnDoors.input(x, "T-101"), "no solvent yet: no design");
        view.tab = CalculatorColumn.Page.COLUMN.ordinal();
        var shown = ColumnDoors.door(x, "T-101", view);
        assertEquals(Integer.toString(trays), shown.values().get("s2"), "the trays alone");
        for (String gone : List.of("s4", "s5", "s6", "s3")) assertTrue(shown.columns().stream().allMatch(rows -> field(rows, gone) == null), gone);
        shown.actions().entry("s2", "15");
        shown.actions().entry("s7", "47");
        shown.actions().entry("s9", "1");
        shown.actions().button("service:amine");
        assertEquals(15, ColumnDoor.of(editor.unit("T-101").params()).stages());

        var both = SheetFixture.editor(new Flowsheet(sample.basis(), List.of(editor.unit("T-101")), List.of(gas, lean), sample.settings()));
        x = context(both, SheetUnits.DEFAULT);
        var design = ColumnDoors.input(x, "T-101");
        assertNotNull(design);
        assertTrue(design.absorber());
        assertEquals(com.wormzjl.icheme.science.plant.column.AqueousService.amineOf(c.design()), com.wormzjl.icheme.science.plant.column.AqueousService.amineOf(design));
        assertEquals(265, design.furtherFeeds().getFirst().componentMolarFlowsMolPerSecond().stream().mapToDouble(Double::doubleValue).sum(), 1);
        for (var page : CalculatorColumn.Page.values()) {
            view.tab = page.ordinal();
            var at = ColumnDoors.door(x, "T-101", view);
            assertFalse(at.status().contains("column."), at.status());
        }
        // Under ambient pressure it is refused, and the door says so before a run.
        view.tab = CalculatorColumn.Page.COLUMN.ordinal();
        ColumnDoors.door(x, "T-101", view).actions().entry("s7", "0.5");
        x = context(both, SheetUnits.DEFAULT);
        assertEquals(x.text("column.absorber_vacuum"), ColumnDoors.door(x, "T-101", view).status());
        ColumnDoors.door(x, "T-101", view).actions().button("condenser:exchanger");
        var back = ColumnDoor.of(both.unit("T-101").params());
        assertFalse(back.absorber());
        assertEquals(15, back.stages());
    }

    private static java.util.Map<String, Double> amounts(double[] moles) {
        var out = new java.util.LinkedHashMap<String, Double>();
        for (int i = 0; i < moles.length; i++) if (moles[i] > 0) out.put(SheetFixture.FLUIDS.axis().get(i), moles[i]);
        return out;
    }

    /** In amine service under vacuum the door's Ejector key is off with its reason, and the status line says it until a vacuum pump is set (S33). */
    @Test
    void anAmineColumnUnderVacuumTakesAPump() {
        var editor = SheetFixture.editor(SheetFixture.sample());
        var json = editor.unit("T-101").params().json().deepCopy();
        json.addProperty(ColumnDoor.SERVICE, "AMINE");
        json.addProperty("top_pressure", .5e5);
        json.addProperty("reboiler_duty", 7.5e6);
        json.remove("draws");
        json.remove("steam");
        editor.setParams("T-101", new com.wormzjl.icheme.science.flowsheet.Params(json), null);
        var view = new Door.View();
        view.tab = CalculatorColumn.Page.EQUIPMENT.ordinal();
        var x = context(editor, SheetUnits.DEFAULT);
        var door = ColumnDoors.door(x, "T-101", view);
        assertEquals(x.text("door.status.amine_ejector"), door.status());
        var keys = new java.util.HashMap<String, Column.Button>();
        for (var rows : door.columns()) buttons(rows, keys);
        assertFalse(keys.get("vacuum:ejector").active());
        assertEquals(x.text("door.status.amine_ejector"), keys.get("vacuum:ejector").hint());
        door.actions().button("vacuum:liquid_ring");
        x = context(editor, SheetUnits.DEFAULT);
        assertNotEquals(x.text("door.status.amine_ejector"), ColumnDoors.door(x, "T-101", view).status());
    }

    private static void buttons(List<Column.Row> rows, java.util.Map<String, Column.Button> into) {
        for (var row : rows) {
            if (row instanceof Column.Group group) buttons(group.rows(), into);
            else if (row instanceof Column.Buttons keys) for (var key : keys.buttons()) into.put(key.key(), key);
        }
    }

    private static List<String> values(List<List<String>> pairs) {
        return pairs.stream().map(pair -> pair.get(1)).toList();
    }

    @Test
    void aSplittersTypedFlowReadsOnTheTimeKey() {
        var params = SheetEditor.defaults("splitter", SheetFixture::column);
        var sheet = new Flowsheet(SheetFixture.basis(), List.of(new Flowsheet.Unit("SP", "splitter", "SP-1", 0, 0, params)), List.of(), FlowsheetSolver.Settings.DEFAULT);
        var editor = SheetFixture.editor(sheet);
        var door = UnitDoors.door(context(editor, KPA_PER_MINUTE), "SP", new Door.View());
        door.actions().entry("flow/1", "6");
        var outlet = editor.unit("SP").params().rows("outlets").getFirst();
        assertEquals(6 * 1000 / 60.0, outlet.number("flow", Double.NaN), 1e-9, "6 kmol/min typed, not 6 kmol/h");
    }
}
