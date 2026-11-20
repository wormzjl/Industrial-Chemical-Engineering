package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** Readings and existing controls on a boundary equipment's Overview door. */
public final class BoundaryOverview {
    private static final int FIGURE_WIDTH = 88;
    /** Fits kmol/min beside the meter, including at the compact pane width. */
    private static final int UNIT_WIDTH = 48;

    private BoundaryOverview() {}

    public static VesselOverview.Layout layout(int width, int height) {
        return VesselOverview.layout(width, height, FIGURE_WIDTH);
    }

    public static List<Column.Row> rows(DeviceColumn.Input input, @Nullable Double corrosionUsedPercent, HeatControlColumn.Texts texts) {
        var rows = new ArrayList<Column.Row>();
        if (input.switchable()) rows.add(DeviceColumn.runControl(input, texts));
        if (input.canEdit()) rows.addAll(DeviceColumn.settings(input, texts));

        var readings = new ArrayList<Column.Row>();
        for (var meter : input.readings()) {
            if (input.canEdit() && (meter.key().equals("pressure") || meter.key().equals("temperature"))) continue;
            String label = switch (meter.key()) {
                case "pressure" -> "overview.boundary_pressure";
                case "temperature" -> "overview.supply_temperature";
                case "throughput" -> "overview.boundary_flow";
                default -> meter.key();
            };
            readings.add(new Column.Reading("reading:" + meter.key(), texts.get(label), meter.value(), meter.unit(), meter.hint()));
        }
        if (!readings.isEmpty()) rows.add(new Column.Group(texts.get("device_group.readings"), null, readings));
        if (input.wall() != null && corrosionUsedPercent != null) {
            rows.add(VesselOverview.corrosion(input.wall(), corrosionUsedPercent, texts));
        }
        rows.addAll(input.lead());
        return VesselOverview.alignedUnits(rows, UNIT_WIDTH);
    }
}
