package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.Nullable;

/**
 * A fluid converter's groups on its process vessel's door column (batch 2026-11-12-fluid-conversion, W5, plan 3.6), the
 * rows the device column leads with ({@code DeviceColumn.Input.lead}): Mode (Off, Balance, To IChemE, To Forge, a
 * selector), Rate (the most it converts, its rated flow, the deadband in Balance), Alarm levels (the four thresholds), then
 * the texts that follow the plant: Tanks (the Forge tank, then the process tank, each a bar and its fill and amount), Rule
 * (the rule it last read, each range beside the value it reads, one outside its range in the warning colour) and
 * Converting (the booked rate and the direction). The status word and the alarms stand on the message display. No Minecraft
 * classes.
 *
 * <p>Widget keys: {@code converter_mode:off}, {@code converter_mode:balance}, {@code converter_mode:to_icheme},
 * {@code converter_mode:to_forge}; the fields' draft keys {@code converterRate}, {@code converterDeadband} (%),
 * {@code converterIchemeHigh}, {@code converterIchemeLow}, {@code converterForgeHigh}, {@code converterForgeLow} (%,
 * blank for none).
 */
public final class ConverterDoor {
    private ConverterDoor() {
    }

    /** The modes, in the selector's order, each by its settings name. */
    public enum Mode {
        OFF, BALANCE, TO_ICHEME, TO_FORGE;

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** The four thresholds' draft keys, in {@code ConverterUnit.ICHEME_HIGH} order. */
    public static final List<String> THRESHOLDS = List.of("converterIchemeHigh", "converterIchemeLow", "converterForgeHigh", "converterForgeLow");
    /** The thresholds' label keys, in the same order. */
    private static final List<String> LABELS = List.of("icheme_high", "icheme_low", "forge_high", "forge_low");

    /** A tank as shown: its fill (0 to 1, NaN while unknown), its fill in % and what it holds, as shown. */
    public record Tank(double share, String fill, String amount) {
    }

    /** A rule's row as shown: its name, the value it reads, its bounds' words, its unit, and whether the value lies outside. */
    public record Range(String name, String value, String bounds, String unit, boolean outside) {
    }

    /**
     * What the groups read: whether this client may edit; the drafted mode; the rate's unit (L per the player's time basis),
     * the rated flow as shown; for a reader the settings as shown (the rate, the deadband in %, the thresholds in %, "—" for
     * none); the Forge tank, its fluid's name (null for none), the process tank; the rule's id (null for none), whether it
     * is a reverse rule, its rows; the booked rate as shown and the direction's key ({@code none}, {@code to_icheme},
     * {@code to_forge}). What a data-network controller holds while its plans stand (control system brief 17): the mode in force and
     * the rate in force as shown, null where no plan does.
     */
    public record Input(boolean canEdit, Mode mode, String rateUnit, String rated, String rate, String deadband, List<String> thresholds,
                        Tank forge, String fluid, Tank process, String rule, boolean reverse, List<Range> ranges, String booked, String direction,
                        @Nullable Mode heldMode, @Nullable String heldRate) {
        /** Every field but a controller's hold. */
        public Input(boolean canEdit, Mode mode, String rateUnit, String rated, String rate, String deadband, List<String> thresholds,
                     Tank forge, String fluid, Tank process, String rule, boolean reverse, List<Range> ranges, String booked, String direction) {
            this(canEdit, mode, rateUnit, rated, rate, deadband, thresholds, forge, fluid, process, rule, reverse, ranges, booked, direction, null, null);
        }

        public Input {
            thresholds = List.copyOf(thresholds);
            ranges = List.copyOf(ranges);
        }
    }

    public static final String KEY = "converter_";

    public static List<Column.Row> rows(Input in, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        rows.add(mode(in, t));
        rows.add(rate(in, t, true));
        rows.add(levels(in, t));
        rows.addAll(plant(in, t, true));
        return rows;
    }

    /** For the equipment Overview, the schematic displays both tank fills beside the operating groups. */
    public static List<Column.Row> overview(Input in, List<DeviceColumn.Meter> meters, HeatControlColumn.Texts t) {
        var controls = new ArrayList<>(mode(in, t).rows());
        controls.addAll(rate(in, t, false).rows());
        var readings = conversion(in, t);
        readings.add(new Column.Reading("converter:rated", t.get(KEY + "rated"), in.rated(), in.rateUnit(), t.get(KEY + "rated.hint")));
        for (var meter : meters) {
            if (meter.key().equals("temperature") || meter.key().equals("top_pressure") || meter.key().equals("bottom_pressure"))
                readings.add(new Column.Reading("reading:" + meter.key(), t.get(meter.key()), meter.value(), meter.unit(), meter.hint()));
        }
        return VesselOverview.alignedUnits(List.of(new Column.Group(t.get("heat_group.control"), t.get(KEY + "group.mode.hint"), controls),
                new Column.Group(t.get("device_group.readings"), null, readings), levels(in, t), rule(in, t)));
    }

    private static Column.Group mode(Input in, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>(List.of(
                new Column.Buttons(List.of(position(Mode.OFF, in, t), position(Mode.BALANCE, in, t))),
                new Column.Buttons(List.of(position(Mode.TO_ICHEME, in, t), position(Mode.TO_FORGE, in, t)))));
        // A controller's run plan in force (brief 17): the selector keeps the saved mode, the line the one the converter acts in.
        if (in.heldMode() != null) rows.add(ControllerHeld.row(t.get(KEY + "mode." + in.heldMode().key()), t));
        return new Column.Group(t.get(KEY + "group.mode"), t.get(KEY + "group.mode.hint"), rows);
    }

    private static Column.Group rate(Input in, HeatControlColumn.Texts t, boolean includeRated) {
        var rate = new ArrayList<Column.Row>();
        rate.add(in.canEdit() ? new Column.Field("converterRate", t.get(KEY + "field.rate"), in.rateUnit(), t.get(KEY + "field.rate.hint", in.rated(), in.rateUnit()))
                : new Column.Reading("converter:rate", t.get(KEY + "field.rate"), in.rate(), in.rateUnit(), t.get(KEY + "field.rate.hint", in.rated(), in.rateUnit())));
        if (in.heldRate() != null) rate.add(ControllerHeld.row(in.heldRate() + " " + in.rateUnit(), t));
        if (includeRated)
            rate.add(new Column.Reading("converter:rated", t.get(KEY + "rated"), in.rated(), in.rateUnit(), t.get(KEY + "rated.hint")));
        if (in.mode() == Mode.BALANCE)
            rate.add(in.canEdit() ? new Column.Field("converterDeadband", t.get(KEY + "field.deadband"), "%", t.get(KEY + "field.deadband.hint"))
                    : new Column.Reading("converter:deadband", t.get(KEY + "field.deadband"), in.deadband(), "%", t.get(KEY + "field.deadband.hint")));
        return new Column.Group(t.get(KEY + "group.rate"), t.get(KEY + "group.rate.hint"), rate);
    }

    private static Column.Group levels(Input in, HeatControlColumn.Texts t) {
        var levels = new ArrayList<Column.Row>();
        for (int i = 0; i < THRESHOLDS.size(); i++) {
            String key = THRESHOLDS.get(i), label = t.get(KEY + "field." + LABELS.get(i)), hint = t.get(KEY + "field.threshold.hint");
            levels.add(in.canEdit() ? new Column.Field(key, label, "%", hint) : new Column.Reading("converter:" + key, label, in.thresholds().get(i), "%", hint));
        }
        return new Column.Group(t.get(KEY + "group.levels"), t.get(KEY + "group.levels.hint"), levels);
    }

    /**
     * The groups that follow the plant and hold no widget: the tanks, the rule and what it books. Without {@code process}
     * the process tank is left out: a liquid hopper (batch 2026-11-15-fluid-interfaces, W4) has its Forge tank only, and
     * no setting, so its page is these groups alone.
     */
    public static List<Column.Row> plant(Input in, HeatControlColumn.Texts t, boolean process) {
        var rows = new ArrayList<Column.Row>();
        var tanks = new ArrayList<Column.Row>();
        tanks.add(new Column.Line(t.get(KEY + "tank.forge"), Palette.MUTED));
        tanks.add(bar(in.forge()));
        tanks.add(new Column.Line(t.get(KEY + "tank.line", in.forge().fill(), in.forge().amount()), Palette.TEXT));
        tanks.add(in.fluid() == null ? new Column.Line(t.get(KEY + "tank.empty"), Palette.MUTED) : new Column.Paragraph(in.fluid(), Palette.TEXT, null));
        if (process) {
            tanks.add(new Column.Line(t.get(KEY + "tank.process"), Palette.MUTED));
            tanks.add(bar(in.process()));
            tanks.add(new Column.Line(t.get(KEY + "tank.line", in.process().fill(), in.process().amount()), Palette.TEXT));
        }
        rows.add(new Column.Group(t.get(KEY + "group.tanks"), t.get(KEY + "group.tanks.hint"), tanks));
        rows.add(rule(in, t));
        rows.add(new Column.Group(t.get(KEY + "group.converting"), null, conversion(in, t)));
        return rows;
    }

    private static Column.Group rule(Input in, HeatControlColumn.Texts t) {
        var rule = new ArrayList<Column.Row>();
        if (in.rule() == null) rule.add(new Column.Line(t.get(KEY + "rule.none"), Palette.MUTED));
        else {
            rule.add(new Column.Paragraph(in.rule(), Palette.TEXT, t.get(KEY + (in.reverse() ? "rule.reverse.hint" : "rule.forward.hint"))));
            for (var r : in.ranges())
                rule.add(new Column.Paragraph(t.get(KEY + "range", r.name(), r.value(), r.unit(), r.bounds()), r.outside() ? Palette.WARN : Palette.TEXT,
                        r.outside() ? t.get(KEY + "range.outside.hint") : null));
        }
        return new Column.Group(t.get(KEY + "group.rule"), t.get(KEY + "group.rule.hint"), rule);
    }

    private static ArrayList<Column.Row> conversion(Input in, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Reading("converter:booked", t.get(KEY + "booked"), in.booked(), in.rateUnit(), t.get(KEY + "booked.hint")));
        rows.add(new Column.Line(t.get(KEY + "direction." + in.direction()), Palette.TEXT));
        return rows;
    }

    private static Column.Bar bar(Tank tank) {
        return new Column.Bar(Double.isFinite(tank.share()) ? Math.clamp(tank.share(), 0, 1) : 0);
    }

    /** A position of the mode selector: latched where it stands, a click moves it there while this client edits. */
    private static Column.Button position(Mode mode, Input in, HeatControlColumn.Texts t) {
        boolean current = in.mode() == mode;
        return new Column.Button("converter_mode:" + mode.key(), t.get(KEY + "mode." + mode.key()), in.canEdit() && !current, t.get(KEY + "mode." + mode.key() + ".hint"), current);
    }
}
