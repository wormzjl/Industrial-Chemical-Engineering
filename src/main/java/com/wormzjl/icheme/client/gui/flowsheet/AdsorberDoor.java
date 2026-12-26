package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.flowsheet.UnitDoors.Quantity;
import com.wormzjl.icheme.science.adsorption.CycleChart;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFailure;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.unit.AdsorberUnit;
import com.wormzjl.icheme.science.material.MaterialCatalog;

import java.util.ArrayList;
import java.util.List;

/**
 * The adsorber set's door on a sheet (batch 2026-12-25-pressure-swing-adsorption, S1): the adsorbent and its beds, the pressures and
 * the sequencer as the player sets them, then what the run read ({@link AdsorberUnit}'s readings).
 */
final class AdsorberDoor {
    private static final int LEAST_BEDS = 2, MOST_BEDS = 4;

    private AdsorberDoor() {
    }

    static void design(UnitDoors.Rows r, SheetContext x, String id) {
        var u = x.units();
        int beds = beds(r.unit);
        String chosen = r.text("adsorbent", "");
        // A list, whose names wrap: a key would cut the longest.
        var set = new ArrayList<Column.Row>();
        for (var adsorbent : MaterialCatalog.bundled().adsorbents().adsorbents().keySet()) set.add(new Column.Choice(name(x, adsorbent), null, adsorbent.equals(chosen), "set/adsorbent/" + adsorbent));
        var counts = new ArrayList<Column.Button>();
        for (int n = LEAST_BEDS; n <= MOST_BEDS; n++) counts.add(Door.position("beds/" + n, x.text("door.beds", n), n == beds));
        set.addAll(List.of(new Column.Buttons(counts), r.entry("diameter", x.text("door.bed_diameter"), Quantity.LENGTH, AdsorberUnit.DIAMETER), r.entry("charge", x.text("door.charge"), Quantity.PERCENT, 1)));
        r.group("adsorbent", set.toArray(Column.Row[]::new));
        r.group("pressure", r.choice("pressure_mode", "inlet", "inlet", "set"), r.text("pressure_mode", "inlet").equals("set") ? r.entry("pressure", x.text("door.product_pressure"), Quantity.PRESSURE)
                : Door.meter(x.text("door.drop"), u.p(AdsorberUnit.PRESSURE_DROP), u.pressure().symbol()), r.entry("tail_pressure", x.text("door.tail_pressure"), Quantity.PRESSURE, AdsorberUnit.TAIL_PRESSURE));
        boolean feed = r.text("step_mode", "time").equals("feed");
        r.group("sequencer", new Column.Line(x.text("door.step_ends"), Palette.TEXT), r.choice("step_mode", "time", "time", "feed"),
                feed ? r.entry("feed_volumes", x.text("door.step_feed"), Quantity.PLAIN, AdsorberUnit.STEP_VOLUMES) : r.entry("adsorption_time", x.text("door.adsorption_time"), Quantity.SECONDS, AdsorberUnit.ADSORPTION_TIME),
                r.entry("purge", x.text("door.purge_ratio"), Quantity.PLAIN, AdsorberUnit.PURGE),
                new Column.Setting("equalizations", x.text("door.equalizations"), Integer.toString(equalizations(r.unit, beds)), "", null, true));
        var read = Reader.of(x, id);
        r.readings(Door.meter(x.text("door.product_purity"), r.reading(AdsorberUnit.PURITY, .01, 4), "%"), Door.meter(x.text("door.recovery"), r.reading(AdsorberUnit.RECOVERY, .01, 1), "%"),
                Door.meter(x.text("door.product_share"), r.reading(AdsorberUnit.PRODUCT_SHARE, .01, 1), "%"), Door.meter(x.text("door.cycle_time"), r.reading(AdsorberUnit.CYCLE_TIME, 1, 0), "s"),
                Door.meter(x.text("door.step_feed"), r.reading(AdsorberUnit.FEED_VOLUMES, 1, 2), ""), Door.meter(x.text("door.gas_speed"), r.reading(AdsorberUnit.GAS_SPEED, 1, 3), "m/s"),
                Door.meter(x.text("door.lifting_speed"), r.reading(AdsorberUnit.LIFTING_SPEED, 1, 3), "m/s"), Door.meter(x.text("door.least_bed_diameter"), r.reading(AdsorberUnit.LEAST_DIAMETER, 1, 1), "m"),
                Door.meter(x.text("door.bed_drop"), r.reading(AdsorberUnit.BED_DROP, u.pressure().si(1), 3), u.pressure().symbol()),
                Door.meter(x.text("door.product_temperature"), read.temperature(u), u.temperature().symbol()), Door.meter(x.text("door.tail_temperature"), read.temperature(u, AdsorberUnit.TAIL_TEMPERATURE), u.temperature().symbol()),
                Door.meter(x.text("door.bed_temperature"), read.temperature(u, AdsorberUnit.BED_TEMPERATURE), u.temperature().symbol()),
                Door.meter(x.text("door.cycles_solved"), r.reading(AdsorberUnit.CYCLES, 1, 0), ""));
    }

    /** What the unit's panel shows beside the sheet: how pure the product is and how much of it the set keeps. */
    static List<Column.Row> panel(SheetContext x, Reader read) {
        return List.of(Door.meter(x.text("door.product_purity"), read.of(AdsorberUnit.PURITY, .01, 4), "%"), Door.meter(x.text("door.recovery"), read.of(AdsorberUnit.RECOVERY, .01, 1), "%"));
    }

    /** An adsorbent's name, or its id where the language has none. */
    private static String name(SheetContext x, String adsorbent) {
        String name = x.t().get("adsorbent." + adsorbent);
        return name.endsWith("adsorbent." + adsorbent) ? adsorbent : name;
    }

    /** The beds the door holds, and the least a set has where what it holds does not read. */
    private static int beds(Flowsheet.Unit unit) {
        try {
            return AdsorberUnit.beds(unit.params());
        } catch (FlowsheetFailure refused) {
            return LEAST_BEDS;
        }
    }

    private static int equalizations(Flowsheet.Unit unit, int beds) {
        int most = CycleChart.mostEqualizations(beds);
        try {
            return unit.params().integer("equalizations", most);
        } catch (FlowsheetFailure refused) {
            return most;
        }
    }

    /** The set's own keys: its beds, whose number bounds its equalizations, and the equalizations stepped. */
    static boolean press(SheetContext x, Flowsheet.Unit unit, String key) {
        if (!unit.type().equals(AdsorberUnit.TYPE)) return false;
        var json = unit.params().json().deepCopy();
        if (key.startsWith("beds/")) {
            int beds = Integer.parseInt(key.substring(5));
            json.addProperty("beds", beds);
            if (equalizations(unit, beds) > CycleChart.mostEqualizations(beds)) json.remove("equalizations");
        } else if (key.equals("equalizations-") || key.equals("equalizations+")) {
            int beds = beds(unit);
            json.addProperty("equalizations", Math.clamp(equalizations(unit, beds) + (key.endsWith("+") ? 1 : -1), 0, CycleChart.mostEqualizations(beds)));
        } else return false;
        x.editor().setParams(unit.id(), new Params(json), null);
        return true;
    }

    /** A typed bed diameter takes the constructor's nearest size. Every other entry is written as any door's. */
    static boolean write(SheetContext x, Flowsheet.Unit unit, String key, double value, String step) {
        if (!unit.type().equals(AdsorberUnit.TYPE) || !key.equals("diameter")) return false;
        x.editor().set(unit.id(), key, UnitDesign.of(EquipmentShape.Kind.ADSORBER).snap(value), step);
        return true;
    }
}
