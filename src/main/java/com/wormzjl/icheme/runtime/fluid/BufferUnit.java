package com.wormzjl.icheme.runtime.fluid;

import java.util.Objects;

/**
 * A placed electrical substation's facts (batch 2026-12-01-control-system, brief 18): an energy store on one power circuit,
 * no fluid device. Its identity is its own, beside the devices, the column and shaft units; its position is its structure's
 * origin; its rated power, W, is its size (the most it takes in or gives out). Its content is its electric store's fact, in
 * the ledger's stores by the same identity. Saved in the fluid facts' buffers section ({@link BufferFacts}).
 */
public record BufferUnit(long id, PhysicalFluidTopology.Position position, double ratedPower) {
    public BufferUnit {
        Objects.requireNonNull(position);
        if (id <= 0) throw new IllegalArgumentException("Invalid buffer unit identity " + id);
        if (!(ratedPower > 0) || !Double.isFinite(ratedPower)) throw new IllegalArgumentException("Invalid buffer rated power " + ratedPower);
    }

    /** This unit at {@code moved} with {@code rated} power, its identity kept (a refreshed structure, its origin moved or its size changed). */
    public BufferUnit at(PhysicalFluidTopology.Position moved, double rated) {
        return moved.equals(position) && rated == ratedPower ? this : new BufferUnit(id, moved, rated);
    }
}
