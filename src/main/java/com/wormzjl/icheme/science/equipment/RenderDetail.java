package com.wormzjl.icheme.science.equipment;

/** Drawing only. Never selects placement, collision, connections or process geometry. */
public enum RenderDetail {
    NORMAL,
    LOW,
    /**
     * The chunk drawing of a shell under a shader pack (batch 2026-12-03-performance-mod-compat, D2): Iris lights each quad
     * with its own face normal, so a curved surface shows one light step per facet. A round of {@link #FINE_FROM} sides or
     * more doubles them, halving each step; everything else draws as at {@link #NORMAL}.
     */
    FINE;

    /** The fewest sides a round has where {@link #FINE} doubles them: a shell's, not a small pipe's or a bolt's. */
    static final int FINE_FROM = 24;

    /**
     * Idempotent cap keeps mating primitive edges on the same angular grid. Small pipe profiles
     * stay unchanged.
     */
    public int sides(int normal) {
        return switch (this) {
            case NORMAL -> normal;
            case LOW -> Math.min(normal, 24);
            case FINE -> normal >= FINE_FROM ? 2 * normal : normal;
        };
    }

    /** A head's bands: as its sides ({@link Mesh#head}, at least six bands where its round has {@link #FINE_FROM} sides). */
    public int bands(int normal) {
        return switch (this) {
            case NORMAL -> normal;
            case LOW -> Math.min(normal, 6);
            case FINE -> normal >= FINE_FROM / 4 ? 2 * normal : normal;
        };
    }

    /** Whether small parts (bolts, a pump's disc) are drawn: at every detail but {@link #LOW}. */
    public boolean full() {
        return this != LOW;
    }
}
