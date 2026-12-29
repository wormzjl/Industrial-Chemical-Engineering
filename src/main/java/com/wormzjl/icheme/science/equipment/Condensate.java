package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ColumnSpecification;

/**
 * Where a condenser's condensate goes (batch 2026-12-25-amine-absorption, shape fields 22): a fact the player sets beside the condenser's
 * kind, saved by name. It is the column's hardware, its receiver, tee, distillate and water outlet ({@link Overhead}), and says nothing of what
 * flows through it. What the trays hold, an oil or water, follows from what comes to them ({@code WaterTrays}).
 *
 * <p>A shape read with a name that is no constant here falls back to {@link #PARTED} with a repair ({@code ShapeRepair}), and the
 * next write drops the name. So a constant that is renamed keeps its old name as an alias in that reader.</p>
 */
public enum Condensate {
    /** Parted by a reflux ratio: a distillate, and a water outlet at the receiver. */
    PARTED,
    /** All of it goes back to the column: an off gas alone leaves at the top. */
    RETURNED;

    /** The condensate of a column's request; an absorber's, which has none, reads parted. */
    public static Condensate of(V3ColumnInput input) {
        return input.specifications().stream().anyMatch(V3ColumnSpecification.TotalReflux.class::isInstance) ? RETURNED : PARTED;
    }

    /** The specification of a column's reflux at {@code ratio}. */
    public V3ColumnSpecification reflux(double ratio) {
        return this == RETURNED ? new V3ColumnSpecification.TotalReflux() : new V3ColumnSpecification.OrganicRefluxRatio(ratio);
    }

    /**
     * Whether such a column cannot stand at {@code topPressure}, Pa, on {@code vacuum}: one that returns all of its
     * condensate has no water outlet for a steam ejector's condensed steam, so under vacuum it takes a vacuum pump (S33).
     */
    public boolean refusesEjector(double topPressure, ColumnComponents.Vacuum vacuum) {
        return this == RETURNED && ColumnComponents.ejectorRequired(topPressure) && !vacuum.pump();
    }
}
