package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** Readings and existing controls on a boundary equipment's Overview door. */
public final class BoundaryOverview {
    private static final int FIGURE_WIDTH = 88;

    private BoundaryOverview() {}

    public static VesselOverview.Layout layout(int width, int height) {
        return VesselOverview.layout(width, height, FIGURE_WIDTH);
    }

    /** The first screen can draw its Readings group before the device has published anything. */
    public static List<Column.Row> waitingRows(@Nullable BoundaryFigure.Kind kind, TemperatureUnit temperature,
                                               PressureUnit pressure, FlowRateUnit flow, HeatControlColumn.Texts texts) {
        List<Column.Row> readings = kind == BoundaryFigure.Kind.STEEL_CHIMNEY || kind == BoundaryFigure.Kind.BRICK_CHIMNEY
                ? readings(DeviceMeters.chimneyReadings(null, temperature, pressure, flow, texts), false, texts)
                : List.of(new Column.Paragraph(texts.get("overview.waiting"), Palette.MUTED, null));
        return VesselOverview.alignedUnits(List.of(readingsGroup(readings, texts)));
    }

    public static List<Column.Row> rows(DeviceColumn.Input input, @Nullable Double corrosionUsedPercent, HeatControlColumn.Texts texts) {
        var rows = new ArrayList<Column.Row>();
        if (input.switchable()) rows.add(DeviceColumn.runControl(input, texts));
        if (input.canEdit()) rows.addAll(DeviceColumn.settings(input, texts));

        var readings = readings(input.readings(), input.canEdit(), texts);
        if (!readings.isEmpty()) rows.add(readingsGroup(readings, texts));
        rows.addAll(input.lead());
        if (input.wall() != null && corrosionUsedPercent != null) {
            rows.add(VesselOverview.corrosion(input.wall(), corrosionUsedPercent, texts));
        }
        return VesselOverview.alignedUnits(rows);
    }

    private static Column.Group readingsGroup(List<Column.Row> readings, HeatControlColumn.Texts texts) {
        return new Column.Group(texts.get("device_group.readings"), null, readings);
    }

    private static List<Column.Row> readings(List<DeviceColumn.Meter> meters, boolean canEdit, HeatControlColumn.Texts texts) {
        var readings = new ArrayList<Column.Row>();
        for (var meter : meters) {
            if (canEdit && (meter.key().equals("pressure") || meter.key().equals("temperature"))) continue;
            String label = switch (meter.key()) {
                case "pressure" -> "overview.boundary_pressure";
                case "temperature" -> "overview.supply_temperature";
                case "throughput" -> "overview.boundary_flow";
                default -> meter.key();
            };
            readings.add(new Column.Reading("reading:" + meter.key(), texts.get(label), meter.value(), meter.unit(), meter.hint()));
        }
        return readings;
    }
}
