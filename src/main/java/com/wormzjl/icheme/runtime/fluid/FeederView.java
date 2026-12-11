package com.wormzjl.icheme.runtime.fluid;

import java.util.Objects;

/**
 * A solid fire's feeder readings (batch 2026-12-09-boiler-revision D8), display data read from the engine's cached state: the
 * firing, the heat into the water or the pot as a share of the rating; the fuel left, s, the fuel slots' heat and the burning
 * item's at that firing over the grate's efficiency; the ash share by mass of the fuel that burns next ({@code null} for an
 * item without a fuel record); the ash pit's fill, its ash items' and remainder's mass over what the ash slots hold; the item
 * that burns next (an item id, empty for none) and its fuel slot (-1 for none). {@code null} where the engine has no value.
 */
public record FeederView(long unit, Double firing, Double secondsLeft, Double ashShare, double pitFill, String burning, int burningSlot) {
    public FeederView {
        Objects.requireNonNull(burning);
        for (Double v : new Double[]{firing, secondsLeft, ashShare}) if (v != null && (!(v >= 0) || !Double.isFinite(v))) throw new IllegalArgumentException("Invalid feeder reading");
        if (!(pitFill >= 0) || !Double.isFinite(pitFill) || burningSlot < -1 || burningSlot >= ItemSlots.FUEL) throw new IllegalArgumentException("Invalid feeder reading");
    }
}
