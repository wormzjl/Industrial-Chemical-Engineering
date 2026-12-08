package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.solute.TagUnits;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A boiler unit's pane (steam generation batch, WP8; plan 3.3 "Page"), one for every boiler kind: a fired or electric drum,
 * a kettle in steam service and a shell boiler. Its set points lead under Controls (the delivery pressure, the drum
 * pressure set, the dissolved solids target and, on a fired or electric drum, the firing limit), each with the controller's
 * line while a plan holds it; then the Readings of the drum, its water, its flows and its scale, from the last publication.
 * No Minecraft classes: the gates and the render tool place the rows the screen draws.
 */
public final class BoilerColumn {
    private BoilerColumn() {}

    /** The entries' keys: the form's fields. */
    public static final String DELIVERY = "boiler_delivery", SET = "boiler_set", TDS = "boiler_tds", LIMIT = "boiler_limit";

    /**
     * The pane's unit slot, px: wide enough for its longest units on one line (mg/kg, µS/cm, kg/m², m²K/kW), where the
     * vessel Overview's shared slot breaks them at the slash.
     */
    public static final int UNIT_WIDTH = 36;

    /**
     * How the pane writes its values: a pressure, a temperature and a mass flow in the player's units (the number, the
     * symbol), a plain number.
     */
    public interface Units {
        String pressure(double pascals);
        String pressureSymbol();
        String temperature(double kelvin);
        String temperatureSymbol();
        String number(double value);
        /** A mass flow, kg/s, in the player's flow unit. */
        String flow(double kgPerSecond);
        /** The player's mass flow unit ("kg/s", "kg/min", "kg/h"). */
        String flowSymbol();
    }

    /**
     * The pane of boiler {@code page}: entries for an editor ({@code canEdit}, the form holds their drafts), meters of the
     * stored sets for a reader.
     */
    public static List<Column.Row> rows(FluidView.Boiler page, boolean canEdit, Units u, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        rows.add(controls(page, canEdit, u, t));
        rows.addAll(readings(page, u, t));
        return rows;
    }

    /** The Controls group: the set points, the controller's line under each a plan holds. */
    public static Column.Group controls(FluidView.Boiler page, boolean canEdit, Units u, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        var held = page.held();
        String p = u.pressureSymbol();
        rows.add(entry(DELIVERY, canEdit, u.pressure(page.delivery()), p, t));
        rows.add(entry(SET, canEdit, u.pressure(page.set()), p, t));
        if (held != null && held.pressure() != null) rows.add(ControllerHeld.row(u.pressure(held.pressure()) + " " + p, t));
        rows.add(entry(TDS, canEdit, u.number(milligrams(page.tdsTarget())), "mg/kg", t));
        if (held != null && held.tds() != null) rows.add(ControllerHeld.row(u.number(milligrams(held.tds())) + " mg/kg", t));
        if (fired(page)) {
            rows.add(entry(LIMIT, canEdit, u.number(100 * page.limit()), "%", t));
            if (held != null && held.limit() != null) rows.add(ControllerHeld.row(u.number(100 * held.limit()) + " %", t));
        }
        return new Column.Group(t.get("device_group.boiler_controls"), t.get("boiler_controls.hint"), rows);
    }

    /** The Readings: the drum, its water, its flows and its scale, each a meter of the last publication ("—" before it). */
    public static List<Column.Row> readings(FluidView.Boiler page, Units u, HeatControlColumn.Texts t) {
        String p = u.pressureSymbol(), temperature = u.temperatureSymbol();
        var drum = new ArrayList<Column.Row>();
        drum.add(meter("drum_pressure", page.pressure() == null ? null : u.pressure(page.pressure()), p, t));
        drum.add(meter("drum_temperature", page.temperature() == null ? null : u.temperature(page.temperature()), temperature, t));
        drum.add(meter("level", page.level() == null ? null : u.number(page.level()), "m", t));
        drum.add(meter("level_set", u.number(page.levelSet()), "m", t));
        drum.add(meter("high_pressure", u.pressure(page.high()), p, t));
        var water = new ArrayList<Column.Row>();
        water.add(meter("dissolved_solids", page.tds() == null ? null : u.number(milligrams(page.tds())), "mg/kg", t));
        water.add(meter("conductivity", page.tds() == null ? null : u.number(milligrams(page.tds()) * TagUnits.CONDUCTIVITY_PER_TDS), "µS/cm", t));
        water.add(meter("hardness", page.hardness() == null ? null : u.number(milligrams(page.hardness())), "mg/kg", t));
        var flows = new ArrayList<Column.Row>();
        flows.add(meter("steam", page.steam() == null ? null : u.flow(page.steam()), u.flowSymbol(), t));
        flows.add(meter("feed", page.feed() == null ? null : u.flow(page.feed()), u.flowSymbol(), t));
        flows.add(meter("blowdown", page.blowdown() == null ? null : u.flow(page.blowdown()), u.flowSymbol(), t));
        if (fired(page)) flows.add(meter("firing", page.firing() == null ? null : u.number(page.firing() / 1000), "kW", t));
        var scale = new ArrayList<Column.Row>();
        scale.add(meter("scale_load", u.number(page.scaleLoad()), "kg/m²", t));
        scale.add(meter("scale_resistance", u.number(1000 * page.resistance()), "m²K/kW", t));
        if (fired(page))
            scale.add(meter("metal_temperature", page.metalTemperature() == null ? null : u.temperature(page.metalTemperature()), temperature, t));
        return List.of(new Column.Group(t.get("device_group.boiler_drum"), null, drum),
                new Column.Group(t.get("device_group.boiler_water"), null, water),
                new Column.Group(t.get("device_group.boiler_flows"), null, flows),
                new Column.Group(t.get("device_group.boiler_scale"), t.get("boiler_scale.hint"), scale));
    }

    /** {@code rows} with every group's units in the pane's one slot, {@link #UNIT_WIDTH}: boxes and units in line down the column. */
    public static List<Column.Row> aligned(List<Column.Row> rows) {
        return rows.stream().map(row -> row instanceof Column.Group group
                ? new Column.Group(group.title(), group.hint(), group.rows(), UNIT_WIDTH, true) : row).toList();
    }

    /** Whether {@code page}'s boiler fires (fuel, solid or electric): it has a firing limit, a firing and a metal temperature. */
    public static boolean fired(FluidView.Boiler page) {
        return switch (page.heater()) {
            case "SOLID", "FUEL", "ELECTRIC" -> true;
            default -> false;
        };
    }

    /** {@code kgPerKg} in mg/kg. */
    public static double milligrams(double kgPerKg) {
        return kgPerKg * 1e6;
    }

    private static Column.Row entry(String key, boolean canEdit, String shown, String unit, HeatControlColumn.Texts t) {
        return canEdit ? new Column.Field(key, t.get("device_field." + key), unit, t.get("device_field." + key + ".hint"))
                : new Column.Reading("meter:" + key, t.get("device_field." + key), shown, unit, t.get("device_field." + key + ".hint"));
    }

    private static Column.Reading meter(String key, @Nullable String value, String unit, HeatControlColumn.Texts t) {
        return new Column.Reading("boiler:" + key, t.get("boiler." + key), value == null ? "—" : value, unit, t.get("boiler." + key + ".hint"));
    }
}
