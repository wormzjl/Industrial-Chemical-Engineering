package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.fluid.HeatUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import com.wormzjl.icheme.science.equipment.HeatSides.Side;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleFunction;
import org.jetbrains.annotations.Nullable;

/**
 * The exchanger's Overview pane (owner, 2026-12-01: "Individual tube/shell/bypass sections"): its trim's controls, then a
 * Tube and a Shell section, each read at its own nozzles (what passes the tubes, what passes the shell), then the fitted
 * bypass's section (the whole stream round the exchanger: its feed at the inlet tee, its mixed product at the outlet tee,
 * the branch and both valves), the fouling and the corrosion of both sides.
 */
public final class ExchangerOverview {
    private static final String KEY = "overview.exchanger.";
    private static final String UNAVAILABLE = "—";

    private ExchangerOverview() {}

    /** {@code stream}: the fitted side's whole stream round the exchanger; null without a bypass. */
    public record Input(Readings tube, Readings shell, @Nullable Stream stream, @Nullable Trim trim, TemperatureUnit temperature,
                        PressureUnit pressure, FlowRateUnit flow) {}

    /** A side read at its own nozzles: its stream's temperatures, its flow through the side, its duty, drop, deposit and wall. */
    public record Readings(@Nullable Double inletKelvin, @Nullable Double outletKelvin, @Nullable Double massFlow, @Nullable Double dutyWatt,
                           @Nullable Double pressureDropPa, @Nullable Double fouling, @Nullable FluidView.Integrity wall) {}

    /** The fitted side's whole stream: its flow at the inlet tee, kg/s, and its mixed product's temperature at the outlet tee, K. */
    public record Stream(@Nullable Double feedFlow, @Nullable Double mixedKelvin) {}

    /** Selector and mode follow the draft. Bypass readings refer to the last accepted interval. */
    public record Trim(Side side, boolean canEdit, boolean automatic, HeatUnit.Mode mode, @Nullable Double bypassFlow,
                       @Nullable Double bypassShare, @Nullable Double valvePosition, @Nullable String statusHint,
                       @Nullable Double exchangerValvePosition) {}

    public static VesselOverview.Layout layout(int width, int height) {
        return VesselOverview.layout(width, height);
    }

    public static List<Column.Row> rows(Input input, HeatControlColumn.Texts texts) {
        var rows = new ArrayList<Column.Row>();
        var trim = input.trim();
        if (trim != null) rows.add(controls(trim, input.temperature(), texts));
        rows.add(side(Side.TUBE, input.tube(), input, texts));
        rows.add(side(Side.SHELL, input.shell(), input, texts));
        if (trim != null) rows.add(bypass(trim, input.stream(), input, texts));
        rows.add(new Column.Group(texts.get(KEY + "fouling"), texts.get("fouling_rf.hint"), List.of(
                fouling(Side.TUBE, input.tube(), texts), fouling(Side.SHELL, input.shell(), texts))));
        // Each side's wall, Corrosion last (owner, 2026-12-01).
        var rowsOfWalls = new ArrayList<Column.Row>();
        for (var side : List.of(Side.TUBE, Side.SHELL)) {
            var wall = (side == Side.TUBE ? input.tube() : input.shell()).wall();
            String name = side.name().toLowerCase(java.util.Locale.ROOT);
            rowsOfWalls.add(new Column.Reading(name + ":wall:used", texts.get(KEY + name + "_wall"),
                    percent(wall == null ? null : wall.usedShare()), "%", texts.get("overview.wall_used.hint")));
            rowsOfWalls.add(new Column.Reading(name + ":wall:rate", texts.get(KEY + name + "_rate"),
                    wall == null ? UNAVAILABLE : DeviceMeters.value(wall.rate()), "mm/y", texts.get("wall_rate.hint")));
        }
        rows.add(new Column.Group(texts.get("overview.corrosion"), null, rowsOfWalls));
        return VesselOverview.alignedUnits(rows);
    }

    /** A side's section, read at its own nozzles: what passes its tubes or its shell (the bypassed share not counted). */
    private static Column.Group side(Side side, Readings readings, Input input, HeatControlColumn.Texts texts) {
        String name = side.name().toLowerCase(java.util.Locale.ROOT);
        var pressure = input.pressure();
        String dutyHint = texts.get(readings.dutyWatt() != null && readings.dutyWatt() < 0 ? "duty.cooled" : "duty.heated");
        return new Column.Group(texts.get(KEY + name), texts.get(KEY + name + ".hint"), List.of(
                temperature(name + ":inlet_temperature", "inlet_temperature", readings.inletKelvin(), input.temperature(), texts),
                temperature(name + ":outlet_temperature", "outlet_temperature", readings.outletKelvin(), input.temperature(), texts),
                new Column.Reading(name + ":flow", texts.get("overview.flow_rate"),
                        present(readings.massFlow(), rate -> DeviceMeters.value(input.flow().display(rate))), input.flow().unit("kg"),
                        texts.get(KEY + "passage_flow.hint")),
                new Column.Reading(name + ":duty", texts.get("heat_target.duty"),
                        present(readings.dutyWatt(), watts -> DeviceMeters.value(Math.abs(watts) / 1000)), "kW", dutyHint),
                new Column.Reading(name + ":pressure_drop", texts.get(KEY + "pressure_drop"),
                        present(readings.pressureDropPa(), pressure::number), pressure.symbol(),
                        texts.get(KEY + "pressure_drop.hint"))));
    }

    private static Column.Reading fouling(Side side, Readings readings, HeatControlColumn.Texts texts) {
        String name = side.name().toLowerCase(java.util.Locale.ROOT);
        return new Column.Reading(name + ":fouling", texts.get(KEY + name),
                present(readings.fouling(), rf -> DeviceMeters.value(1000 * rf)), "m²K/kW", texts.get("fouling_rf.hint"));
    }

    private static Column.Group controls(Trim trim, TemperatureUnit temperature, HeatControlColumn.Texts texts) {
        String title = texts.get(KEY + "trim");
        String manualHint = texts.get(KEY + "manual.hint");
        String autoHint = texts.get(KEY + "auto.hint");
        String outletHint = texts.get(KEY + "outlet_mode.hint");
        String dutyHint = texts.get(KEY + "duty_mode.hint");
        var selector = new Column.Selector(title,
                new Column.Button("trim:manual", texts.get(KEY + "manual"), trim.canEdit() && trim.automatic(), manualHint, !trim.automatic()),
                new Column.Button("trim:auto", texts.get(KEY + "auto"), trim.canEdit() && !trim.automatic(), autoHint, trim.automatic()));
        var rows = new ArrayList<Column.Row>();
        rows.add(selector);
        rows.add(new Column.Gap(4));
        if (trim.automatic()) {
            boolean duty = trim.mode() == HeatUnit.Mode.DUTY;
            rows.add(new Column.Buttons(List.of(
                    new Column.Button("trim:outlet_temperature", texts.get(KEY + "outlet_mode"), trim.canEdit() && duty, outletHint, !duty),
                    new Column.Button("trim:duty", texts.get("heat_target.duty"), trim.canEdit() && !duty, dutyHint, duty))));
            rows.add(new Column.Gap(2));
            rows.add(duty ? new Column.Field("trimDuty", texts.get(KEY + sideKey(trim.side(), "duty")), "kW", dutyHint)
                    : new Column.Field("trimTemperature", texts.get(KEY + sideKey(trim.side(), "temperature")), temperature.symbol(), outletHint));
        } else {
            rows.add(new Column.Field("trimBypass", texts.get(KEY + sideKey(trim.side(), "share")), "%", manualHint));
        }
        return new Column.Group(title, trim.statusHint(), rows);
    }

    /**
     * The fitted bypass's section: the whole stream round the exchanger (its feed at the inlet tee, its mixed product at the
     * outlet tee, which the trim's Outlet T controls), the branch's flow and share, and both valves.
     */
    private static Column.Group bypass(Trim trim, @Nullable Stream stream, Input input, HeatControlColumn.Texts texts) {
        var flow = input.flow();
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Reading("bypass:total", texts.get(KEY + "total_flow"),
                present(stream == null ? null : stream.feedFlow(), rate -> DeviceMeters.value(flow.display(rate))), flow.unit("kg"),
                texts.get(KEY + "total_flow.hint")));
        rows.add(temperature("bypass:mixed_temperature", KEY + "mixed_temperature", stream == null ? null : stream.mixedKelvin(),
                input.temperature(), texts));
        rows.add(new Column.Reading("bypass:flow", texts.get(KEY + "bypass_flow"),
                present(trim.bypassFlow(), rate -> DeviceMeters.value(flow.display(rate))), flow.unit("kg"), trim.statusHint()));
        rows.add(new Column.Reading("bypass:share", texts.get(KEY + "bypass_share"),
                percent(trim.bypassShare()), "%", trim.statusHint()));
        rows.add(new Column.Reading("bypass:cv1", "CV1", percent(trim.exchangerValvePosition()), "%",
                texts.get(KEY + "exchanger_valve")));
        rows.add(new Column.Reading("bypass:cv2", "CV2", percent(trim.valvePosition()), "%",
                texts.get(KEY + "bypass_valve")));
        return new Column.Group(texts.get(KEY + sideKey(trim.side(), "bypass")), trim.statusHint(), rows);
    }

    private static Column.Reading temperature(String key, String label, @Nullable Double kelvin, TemperatureUnit unit,
                                               HeatControlColumn.Texts texts) {
        return new Column.Reading(key, texts.get(label.startsWith(KEY) ? label : "overview.cooling." + label),
                present(kelvin, value -> DeviceMeters.value(unit.display(value))), unit.symbol(), null);
    }

    private static String sideKey(Side side, String label) {
        return (side == Side.TUBE ? "tube_" : "shell_") + label;
    }

    private static String percent(@Nullable Double share) {
        return present(share, value -> DeviceMeters.value(100 * value));
    }

    private static String present(@Nullable Double value, DoubleFunction<String> format) {
        return value == null ? UNAVAILABLE : format.apply(value);
    }
}
