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

/** The exchanger's inspected-side readings and the installed branch's independent controls. */
public final class ExchangerOverview {
    private static final String KEY = "overview.exchanger.";
    private static final String UNAVAILABLE = "—";

    private ExchangerOverview() {}

    public record Input(Side inspected, Readings readings, @Nullable Trim trim, TemperatureUnit temperature,
                        PressureUnit pressure, FlowRateUnit flow) {}

    public record Readings(@Nullable Double inletKelvin, @Nullable Double outletKelvin, @Nullable Double dutyWatt,
                           @Nullable Double pressureDropPa, @Nullable Double fouling, @Nullable FluidView.Integrity wall) {}

    /** Selector and mode follow the draft. Bypass readings refer to the last accepted interval. */
    public record Trim(Side side, boolean canEdit, boolean automatic, HeatUnit.Mode mode, @Nullable Double bypassFlow,
                       @Nullable Double bypassShare, @Nullable Double valvePosition, @Nullable String statusHint,
                       boolean paired, @Nullable Double exchangerValvePosition) {
        public Trim(Side side, boolean canEdit, boolean automatic, HeatUnit.Mode mode, @Nullable Double bypassFlow,
                    @Nullable Double bypassShare, @Nullable Double valvePosition, @Nullable String statusHint) {
            this(side, canEdit, automatic, mode, bypassFlow, bypassShare, valvePosition, statusHint, false, null);
        }
    }

    public static VesselOverview.Layout layout(int width, int height) {
        return VesselOverview.layout(width, height);
    }

    public static List<Column.Row> rows(Input input, HeatControlColumn.Texts texts) {
        var rows = new ArrayList<Column.Row>();
        var trim = input.trim();
        if (trim != null) rows.add(controls(trim, input.temperature(), texts));

        var readings = input.readings();
        var temperature = input.temperature();
        var pressure = input.pressure();
        String dutyHint = texts.get(readings.dutyWatt() != null && readings.dutyWatt() < 0 ? "duty.cooled" : "duty.heated");
        rows.add(new Column.Group(texts.get(KEY + sideKey(input.inspected(), "readings")), null, List.of(
                temperature("outlet_temperature", readings.outletKelvin(), temperature, texts),
                temperature("inlet_temperature", readings.inletKelvin(), temperature, texts),
                new Column.Reading("reading:duty", texts.get("heat_target.duty"),
                        present(readings.dutyWatt(), watts -> DeviceMeters.value(watts / 1000)), "kW", dutyHint),
                new Column.Reading("reading:pressure_drop", texts.get(KEY + "pressure_drop"),
                        present(readings.pressureDropPa(), pressure::number), pressure.symbol(),
                        texts.get(KEY + "pressure_drop.hint")))));
        if (trim != null) rows.add(bypass(trim, input.flow(), texts));

        rows.add(new Column.Group(texts.get(KEY + "fouling"), null, List.of(
                new Column.Reading("fouling:rf", texts.get(KEY + "resistance"),
                        present(readings.fouling(), rf -> DeviceMeters.value(1000 * rf)), "m²K/kW", texts.get("fouling_rf.hint")))));
        var wall = readings.wall();
        rows.add(new Column.Group(texts.get("overview.corrosion"), null, List.of(
                new Column.Reading("wall:used", texts.get("overview.wall_used"),
                        percent(wall == null ? null : wall.usedShare()), "%", texts.get("overview.wall_used.hint")),
                new Column.Reading("wall:rate", texts.get(KEY + "wall_rate"),
                        wall == null ? UNAVAILABLE : DeviceMeters.value(wall.rate()), "mm/y", texts.get("wall_rate.hint")))));
        return VesselOverview.alignedUnits(rows);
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

    private static Column.Group bypass(Trim trim, FlowRateUnit flow, HeatControlColumn.Texts texts) {
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Reading("bypass:flow", texts.get(KEY + "bypass_flow"),
                present(trim.bypassFlow(), rate -> DeviceMeters.value(flow.display(rate))), flow.unit("kg"), trim.statusHint()));
        rows.add(new Column.Reading("bypass:share", texts.get(KEY + "bypass_share"),
                percent(trim.bypassShare()), "%", trim.statusHint()));
        if (trim.paired()) {
            rows.add(new Column.Reading("bypass:cv1", "CV1", percent(trim.exchangerValvePosition()), "%",
                    texts.get(KEY + "exchanger_valve")));
            rows.add(new Column.Reading("bypass:cv2", "CV2", percent(trim.valvePosition()), "%",
                    texts.get(KEY + "bypass_valve")));
        } else if (trim.valvePosition() != null) {
            rows.add(new Column.Reading("bypass:position", texts.get(KEY + "valve_position"), percent(trim.valvePosition()), "%", null));
        }
        return new Column.Group(texts.get("bypass"), trim.statusHint(), rows);
    }

    private static Column.Reading temperature(String key, @Nullable Double kelvin, TemperatureUnit unit,
                                               HeatControlColumn.Texts texts) {
        return new Column.Reading("reading:" + key, texts.get("overview.cooling." + key),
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
