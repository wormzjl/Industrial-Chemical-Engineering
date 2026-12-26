package com.wormzjl.icheme.science.equipment;

/** What an adsorber set's process reads of its beds as {@link AdsorberDesign} builds them. */
public final class AdsorberBeds {
    private AdsorberBeds() {
    }

    /** The adsorbent's depth in a fully charged bed {@code diameter} m across, m. */
    public static double depth(double diameter) {
        return AdsorberDesign.bed(diameter);
    }
}
