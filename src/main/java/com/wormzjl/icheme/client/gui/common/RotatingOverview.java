package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.Nullable;

/** The operating groups of a rotating fluid device. */
public final class RotatingOverview {
    private static final int COMPACT_READINGS_WIDTH = 146;

    private RotatingOverview() {}

    public static VesselOverview.Layout layout(int width, int height) {
        return VesselOverview.layout(width, height, VesselOverview.FIGURE_WIDTH, COMPACT_READINGS_WIDTH);
    }

    public static List<Column.Row> rows(DeviceColumn.Input in, FluidView view, PressureUnit pressure, double designSpeed, boolean compact,
                                        HeatControlColumn.Texts texts) {
        var rows = new ArrayList<Column.Row>();
        rows.addAll(in.lead());
        var primary = keyReadings(in.kind() == Kind.PUMP || in.kind() == Kind.COMPRESSOR, view, pressure, designSpeed, texts);
        if (compact) rows.add(primary);
        if (in.switchable()) rows.add(DeviceColumn.runControl(in, texts));
        if (!compact) rows.add(primary);
        if (in.canEdit()) rows.addAll(DeviceColumn.settings(in, texts));

        var readings = new ArrayList<Column.Row>();
        for (var meter : in.readings()) {
            if (meter.key().equals("shaft_power")) continue;
            readings.add(new Column.Reading("reading:" + meter.key(), texts.get(meter.key()),
                    meter.value(), meter.unit(), meter.hint()));
        }
        if (!readings.isEmpty()) rows.add(new Column.Group(texts.get("device_group.process_details"), null, readings));
        if (in.suction() != null) rows.addAll(DeviceColumn.suction(in.suction(), texts));
        if (in.drive() != null) rows.add(DeviceColumn.drive(in.drive(), texts));
        if (in.power() != null) rows.add(DeviceColumn.power(in.power(), texts));
        if (in.wall() != null) rows.add(DeviceColumn.integrity(in.wall(), texts));
        return VesselOverview.alignedUnits(rows);
    }

    public static List<Column.Row> waitingRows(boolean mover, PressureUnit pressure, HeatControlColumn.Texts texts) {
        return VesselOverview.alignedUnits(List.of(keyReadings(mover, null, pressure, 0, texts)));
    }

    private static Column.Group keyReadings(boolean mover, @Nullable FluidView view, PressureUnit pressure, double designSpeed,
                                           HeatControlColumn.Texts texts) {
        var rows = new ArrayList<Column.Row>();
        if (mover) {
            var run = view == null || view.pipeInfo() == null ? null : view.pipeInfo().reading();
            rows.add(new Column.Reading("reading:discharge_pressure", texts.get("discharge_pressure"),
                    run == null ? "—" : pressure.number(run.pressure()), pressure.symbol(), texts.get("discharge_pressure.hint")));
        }
        var drive = view == null ? null : view.drive();
        rows.add(new Column.Reading("reading:shaft_duty", texts.get("shaft_duty"),
                drive == null ? "—" : DeviceMeters.value(drive.shaftPower() / 1000), "kW", texts.get("shaft_duty.hint")));
        rows.add(new Column.Reading("reading:shaft_speed", texts.get("shaft_speed"),
                speed(view, designSpeed), "rpm", texts.get("shaft_speed.hint")));
        return new Column.Group(texts.get("device_group.readings"), null, rows);
    }

    /** The casing's accepted speed share is relative to its own design RPM, including any gearbox ratio. */
    public static String speed(@Nullable FluidView view, double designSpeed) {
        return view == null || view.drive() == null || !(designSpeed > 0) ? "—"
                : String.format(Locale.ROOT, "%.0f", view.drive().share() * designSpeed);
    }
}
