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
 * pressure set, the dissolved solids target, each with the controller's line while a plan holds it, and on a fired or
 * electric drum the On and Off keys of its burners, damper or heater, which act at once as a queued edit); then the Readings of the drum, its water, its flows and its scale, from the last publication.
 * No Minecraft classes: the gates and the render tool place the rows the screen draws.
 */
public final class BoilerColumn {
    private BoilerColumn() {}

    /** The entries' keys: the form's fields. */
    public static final String DELIVERY = "boiler_delivery", SET = "boiler_set", TDS = "boiler_tds";
    /** The switch's keys (boiler revision, the owner: "add a on/off switch"): each acts at once, queued as an edit. */
    public static final String OFF = "boiler_switch:off", ON = "boiler_switch:on";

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
        /** An item's name for the player, from its id ({@code minecraft:coal}); the id where none is known. */
        default String itemName(String id) { return id; }
    }

    /**
     * The pane of boiler {@code page}: entries for an editor ({@code canEdit}, the form holds their drafts), meters of the
     * stored sets for a reader; a solid heater's Fuel group follows Controls.
     */
    public static List<Column.Row> rows(FluidView.Boiler page, boolean canEdit, Units u, HeatControlColumn.Texts t) {
        return rows(page, canEdit, null, u, t);
    }

    /** As above, with {@code switching} the state a queued switch asks (null for none): its key shows as the current one. */
    public static List<Column.Row> rows(FluidView.Boiler page, boolean canEdit, @Nullable Boolean switching, Units u, HeatControlColumn.Texts t) {
        return rows(page, canEdit, switching, page.relieving() != null, u, t);
    }

    /** As above, with {@code valve} whether a safety valve is fitted: its flow's meter stands from the first publication. */
    public static List<Column.Row> rows(FluidView.Boiler page, boolean canEdit, @Nullable Boolean switching, boolean valve, Units u, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        rows.add(controls(page, canEdit, switching, u, t));
        if (page.heater().equals("SOLID")) rows.add(fuel(page, canEdit, u, t));
        rows.addAll(readings(page, valve, u, t));
        return rows;
    }

    /** The Controls group: the set points, the controller's line under each a plan holds. */
    public static Column.Group controls(FluidView.Boiler page, boolean canEdit, Units u, HeatControlColumn.Texts t) {
        return controls(page, canEdit, null, u, t);
    }

    /** As above, with {@code switching} the state a queued switch asks (null for none). */
    public static Column.Group controls(FluidView.Boiler page, boolean canEdit, @Nullable Boolean switching, Units u, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        var held = page.held();
        String p = u.pressureSymbol();
        // A fired or electric drum's burners, damper or heater first, as a furnace's burners and a cooler's fans: On fires up
        // to the rating, Off fires nothing (the group's first rows stand in view at the page's smallest size).
        if (fired(page)) {
            String heater = page.heater().toLowerCase(java.util.Locale.ROOT);
            boolean on = switching != null ? switching : page.on();
            rows.add(new Column.Selector(t.get("boiler_switch." + heater),
                    new Column.Button(OFF, t.get("heat_switch.off"), canEdit && on, t.get("boiler_switch.off.hint." + heater), !on),
                    new Column.Button(ON, t.get("heat_switch.on"), canEdit && !on, t.get("boiler_switch.on.hint." + heater), on)));
        }
        rows.add(entry(DELIVERY, canEdit, u.pressure(page.delivery()), p, t));
        rows.add(entry(SET, canEdit, u.pressure(page.set()), p, t));
        if (held != null && held.pressure() != null) rows.add(ControllerHeld.row(u.pressure(held.pressure()) + " " + p, t));
        rows.add(entry(TDS, canEdit, u.number(milligrams(page.tdsTarget())), "mg/kg", t));
        if (held != null && held.tds() != null) rows.add(ControllerHeld.row(u.number(milligrams(held.tds())) + " mg/kg", t));
        return new Column.Group(t.get("device_group.boiler_controls"), t.get("boiler_controls.hint"), rows);
    }

    /** The Readings: the drum, its water, its flows and its scale, each a meter of the last publication ("—" before it). */
    public static List<Column.Row> readings(FluidView.Boiler page, Units u, HeatControlColumn.Texts t) {
        return readings(page, page.relieving() != null, u, t);
    }

    /** As above, with {@code valve} whether a safety valve is fitted: its flow's meter reads "—" before the first cycle. */
    public static List<Column.Row> readings(FluidView.Boiler page, boolean valve, Units u, HeatControlColumn.Texts t) {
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
        var supply = page.supply();
        // A fitted safety valve's flow (batch 2026-12-09-boiler-revision, D4).
        if (valve || page.relieving() != null) flows.add(meter("relieving", page.relieving() == null ? null : u.flow(page.relieving()), u.flowSymbol(), t));
        if (page.heater().equals("FUEL")) {
            flows.add(meter("fuel_flow", supply == null || supply.fuelFlow() == null ? null : u.flow(supply.fuelFlow()), u.flowSymbol(), t));
            // The burner's fuel buffer's fill (D9).
            flows.add(meter("fuel_buffer", supply == null || supply.buffer() == null ? null : u.number(100 * supply.buffer()), "%", t));
        }
        if (page.heater().equals("ELECTRIC"))
            flows.add(meter("stored_energy", supply == null || supply.stored() == null ? null : u.number(supply.stored() / 1e6), "MJ", t));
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

    /**
     * {@code rows} with every group's units in the vessel Overviews' one slot ({@link VesselOverview#alignedUnits}), its
     * ratio units (mg/kg, µS/cm, kg/m², m²K/kW) broken at the slash: boxes and units in line down the column, the labels
     * beside their boxes where they fit in two lines.
     */
    public static List<Column.Row> aligned(List<Column.Row> rows) {
        return VesselOverview.alignedUnits(rows);
    }

    /** The Fuel group's key that opens the feeder's screen (batch 2026-12-09-boiler-revision D8): the still's, for a boiler too. */
    public static final String OPEN_FEEDER = StillDoor.OPEN_FEEDER;

    /**
     * A solid heater's Fuel group: Open feeder (an editor's; the feeder's screen holds the slots), the item that burns next or
     * Empty, the items in the three fuel slots and how long they and the burning item last at the last firing, h
     * ({@link FluidDeviceSpec.Heater#drawn}: over the grate's efficiency).
     */
    public static Column.Group fuel(FluidView.Boiler page, boolean canEdit, Units u, HeatControlColumn.Texts t) {
        var supply = page.supply();
        boolean empty = supply == null || supply.fuel().isEmpty();
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Buttons(List.of(new Column.Button(OPEN_FEEDER, t.get("still_fuel.open_feeder"), canEdit, t.get("still_fuel.open_feeder.hint")))));
        rows.add(empty ? new Column.Line(t.get("still_fuel.empty"), com.wormzjl.icheme.client.gui.common.kit.Palette.MUTED)
                : new Column.Paragraph(u.itemName(supply.fuel()), com.wormzjl.icheme.client.gui.common.kit.Palette.TEXT, null));
        rows.add(new Column.Reading("boiler:fuel_count", t.get("still_fuel.count"), supply == null ? "—" : Integer.toString(supply.fuelCount()), "", t.get("still_fuel.count.hint")));
        double heat = supply == null ? 0 : supply.fuelStock() + supply.burning();
        double draw = page.firing() == null ? 0 : com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec.Heater.SOLID.drawn(page.firing());
        rows.add(new Column.Reading("boiler:fuel_left", t.get("still_fuel.left"), draw > 0 ? u.number(heat / draw / 3600) : "—", "h",
                t.get("boiler.fuel_left.hint", u.number(heat / 1e9))));
        return new Column.Group(t.get("still_group.fuel"), t.get("still_group.fuel.hint"), rows);
    }

    /** Whether {@code page}'s boiler fires (fuel, solid or electric): it has an on/off switch, a firing and a metal temperature. */
    /**
     * The status line's words for a fired or electric drum switched off (batch 2026-12-09-boiler-revision): the damper shut,
     * the burners out or the heater off, as its switch reads; null where the engine's own words stand (switched on, a stream-
     * heated drum, a hold, an error or the first cycle not yet run). A drum switched off still steams from its stored heat
     * while it stands over the delivery pressure; the words say only that it fires nothing.
     */
    public static @Nullable String status(FluidView.Boiler page, String engineStatus, HeatControlColumn.Texts t) {
        if (!fired(page) || page.on()) return null;
        if (engineStatus.contains("HELD") || engineStatus.contains("ERROR") || engineStatus.contains("UNBOUND") || engineStatus.contains("WAITING"))
            return null;
        return t.get("boiler_status.off." + page.heater().toLowerCase(java.util.Locale.ROOT));
    }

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
