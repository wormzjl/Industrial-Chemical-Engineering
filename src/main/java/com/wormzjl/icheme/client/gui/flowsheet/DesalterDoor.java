package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.client.gui.common.kit.Column;

import java.math.BigDecimal;

/**
 * The electric desalter's Design tab on a sheet (batch 2026-11-16-solute-reaction-system, WP6 P5a): its field's switch, then
 * the vessel's two sizes and its pressure, then what the run read: the wash water, the water's settling number, the field's
 * power and the vessel's temperature.
 */
final class DesalterDoor {
    private DesalterDoor() {
    }

    static void design(UnitDoors.Rows r, SheetContext x, String id) {
        var u = x.units();
        r.group("field", r.choice("field", "on", "off", "on"));
        r.group("vessel", metres(r, "diameter", x.text("door.diameter")), metres(r, "length", x.text("door.length")));
        r.group("pressure", r.choice("pressure_mode", "inlet", "inlet", "set"),
                r.text("pressure_mode", "inlet").equals("set") ? r.entry("pressure", x.text("door.pressure"), UnitDoors.Quantity.PRESSURE) : r.entry("drop", x.text("door.drop"), UnitDoors.Quantity.PRESSURE));
        r.readings(Door.meter(x.text("door.wash"), r.reading("wash", 1, 1), "%"), Door.meter(x.text("door.settling"), r.reading("settling_water", 1, 1), ""),
                Door.meter(x.text("door.power"), r.reading("power", 1e3, 1), "kW"), Door.meter(x.text("door.temperature"), Reader.of(x, id).temperature(u), u.temperature().symbol()),
                // WP6 P5b: the world's Desalting words (gui.icheme.fluid.desalt_*); empty where no salt entered.
                Door.meter("desalt_removed", x.t().get("fluid.desalt_removed"), r.reading("salt_removed", .01, 1), "%"));
    }

    /** A size in metres: the plain entry with its unit. */
    private static Column.Field metres(UnitDoors.Rows r, String field, String label) {
        double value = r.number(field);
        r.entries.put(field, UnitDoors.Quantity.PLAIN);
        r.values.put(field, Double.isNaN(value) ? "" : BigDecimal.valueOf(value).stripTrailingZeros().toPlainString());
        return Door.entry(field, label, "m");
    }
}
