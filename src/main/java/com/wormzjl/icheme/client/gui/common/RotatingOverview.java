package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import java.util.ArrayList;
import java.util.List;

/** The operating groups of a rotating fluid device. */
public final class RotatingOverview {
    private RotatingOverview() {}

    public static List<Column.Row> rows(DeviceColumn.Input in, HeatControlColumn.Texts texts) {
        var rows = new ArrayList<Column.Row>();
        rows.addAll(in.lead());
        if (in.switchable()) rows.add(DeviceColumn.runControl(in, texts));
        if (in.canEdit()) rows.addAll(DeviceColumn.settings(in, texts));

        var readings = new ArrayList<Column.Row>();
        for (var meter : in.readings()) {
            readings.add(new Column.Reading("reading:" + meter.key(), texts.get(meter.key()),
                    meter.value(), meter.unit(), meter.hint()));
        }
        if (!readings.isEmpty()) rows.add(new Column.Group(texts.get("device_group.readings"), null, readings));
        if (in.suction() != null) rows.addAll(DeviceColumn.suction(in.suction(), texts));
        if (in.drive() != null) rows.add(DeviceColumn.drive(in.drive(), texts));
        if (in.wall() != null) rows.add(DeviceColumn.integrity(in.wall(), texts));
        if (in.power() != null) rows.add(DeviceColumn.power(in.power(), texts));
        return VesselOverview.alignedUnits(rows);
    }
}
