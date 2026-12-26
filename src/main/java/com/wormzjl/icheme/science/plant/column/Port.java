package com.wormzjl.icheme.science.plant.column;

/**
 * A running column's port at a boundary valve (plan section 4.2): two inlets, which are sinks at the required pressure,
 * and five product outlets, which are generators that give what their accounts hold; {@link #MOTIVE}, the motive steam of a
 * vacuum column's steam ejector (batch 2026-12-22-test-world-vacuum-unit), a third inlet; {@link #SOLVENT}, an absorber's solvent
 * (batch 2026-12-25-amine-absorption), whose {@link #FEED} is its gas. Saved by name.
 */
public enum Port {
    FEED, STEAM, OFF_GAS, SOUR_WATER, DISTILLATE, DRAW, BOTTOMS, MOTIVE, SOLVENT;

    /** Whether the port takes from the network (an inlet) rather than gives to it. */
    public boolean inlet() {
        return this == FEED || this == STEAM || this == MOTIVE || this == SOLVENT;
    }

    /** Whether the port's buffer holds a gas product. */
    public boolean gas() {
        return this == OFF_GAS;
    }
}
