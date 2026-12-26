package com.wormzjl.icheme.science.equipment;

/**
 * What stands on a column's top (batch 2026-12-25-amine-absorption): the one question behind its receiver, tee, distillate, water
 * outlet and reflux ratio. It follows from the column's condenser and its service.
 */
public enum Overhead {
    /** A condenser whose condensate is parted by a reflux ratio: a distillate, and a water outlet at the receiver. */
    REFLUX_RATIO,
    /** A condenser that returns all it condenses: an off gas alone. */
    RETURNS_ALL,
    /** No condenser: an absorber, whose solvent enters on the top tray and whose gas leaves as it stands there. */
    NONE;

    /** The overhead of a column with {@code condenser} in {@code service}. */
    public static Overhead of(ColumnComponents.Condenser condenser, ColumnService service) {
        return condenser == ColumnComponents.Condenser.NONE ? NONE : service.returnsCondensate() ? RETURNS_ALL : REFLUX_RATIO;
    }

    /** Whether the condensate is parted, so the column has a distillate, a water outlet and a reflux ratio. */
    public boolean parts() {
        return this == REFLUX_RATIO;
    }
}
