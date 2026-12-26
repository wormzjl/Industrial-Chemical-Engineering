package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.equipment.ColumnOperatingPoint;
import com.wormzjl.icheme.science.equipment.ColumnService;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * What a built column's saved operating point asks: the calculator's request at the built diameter and its set points, or the
 * reason its service cannot run on it. The one reading of a saved point: the running column's solve, Start, an edit of the
 * set points and the operation page all take it here, so none runs what another refuses, and each has the reason.
 *
 * @param input     the request; null where refused
 * @param setpoints the set points; for a refused point its temperatures, ratio and duty per mole of its own feed, to be read only; null for a design without a point
 * @param refusal   why the column cannot run on it, for the player; null where it can
 */
public record ColumnPoint(@Nullable V3ColumnInput input, @Nullable Setpoints setpoints, @Nullable String refusal) {
    public ColumnPoint {
        if (refusal == null) {
            Objects.requireNonNull(input, "input");
            Objects.requireNonNull(setpoints, "setpoints");
        }
    }

    /** The saved point of {@code shape}, null for no column. */
    public static ColumnPoint of(@Nullable EquipmentShape shape) {
        var trays = shape == null ? null : shape.trays();
        var point = trays == null ? null : trays.operating();
        if (point == null) return new ColumnPoint(null, null, Refusal.NO_OPERATING_POINT.text());
        var components = trays.components();
        var service = components == null ? ColumnService.HYDROCARBON : components.service();
        try {
            String refused = components == null ? null : service.refuses(false, false, false, true, point.topPressure(), components.vacuum());
            if (refused != null) throw new IllegalArgumentException(refused);
            return new ColumnPoint(point.input(trays, shape.diameter()), Setpoints.of(point, service), null);
        } catch (IllegalArgumentException refused) {
            return new ColumnPoint(null, readings(point), Objects.toString(refused.getMessage(), Refusal.NO_OPERATING_POINT.text()));
        }
    }

    private static Setpoints readings(ColumnOperatingPoint point) {
        double f = point.feedRate();
        if (point.solvent() != null) return Setpoints.absorber(f, 0);
        return new Setpoints(f, f, point.condenserTemperature(), point.refluxRatio(), point.reboilerDuty() / f, new double[0], new double[0], new double[0]);
    }
}
