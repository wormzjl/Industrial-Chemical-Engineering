package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import java.util.List;
import net.minecraft.nbt.CompoundTag;

/** Adapts a published DCS trend to the client chart without changing its SI samples. */
public final class TrendReadings {
    private TrendReadings() {}

    public static TrendPlot.Line line(CompoundTag row, int colour, ProgramUnits units, HeatControlColumn.Texts texts) {
        var dimension = WallViews.dimension(row.getString("unit"));
        boolean alarm = row.getString("kind").equals("ALARM");
        var states = alarm ? List.of(texts.get("control.dcs.clear"), texts.get("control.dcs.raised")) : List.<String>of();
        return new TrendPlot.Line(points(row), colour, row.getString("id"), alarm ? "" : units.symbol(dimension),
                value -> units.display(value, dimension), states);
    }

    /** Oldest first, with NaN marking a gap in the published history. */
    public static float[] points(CompoundTag row) {
        var bits = row.getIntArray("points");
        var points = new float[bits.length];
        for (int i = 0; i < bits.length; i++) points[i] = Float.intBitsToFloat(bits[i]);
        return points;
    }
}
