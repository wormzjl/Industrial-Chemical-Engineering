package com.wormzjl.icheme.science.adsorption;

/**
 * What a bed cycle runs on: the beds of the set, the equalizations, the time a bed is on feed (s), the purge ratio (the purge
 * gas's volume at the tail pressure per volume of feed at the feed pressure) and the high and the low pressure (Pa).
 */
public record SwingSettings(int beds, int equalizations, double adsorptionSeconds, double purge, double high, double low) {
    public SwingSettings {
        if (beds < 2) throw new IllegalArgumentException("a swing needs two beds, not " + beds);
        if (equalizations < 0 || equalizations > CycleChart.mostEqualizations(beds)) throw new IllegalArgumentException(equalizations + " equalizations with " + beds + " beds");
        if (!(adsorptionSeconds > 0) || Double.isInfinite(adsorptionSeconds)) throw new IllegalArgumentException("adsorption time " + adsorptionSeconds + " s");
        if (!(purge >= 0) || Double.isInfinite(purge)) throw new IllegalArgumentException("purge ratio " + purge);
        if (!(low > 0) || !(low < high) || Double.isInfinite(high)) throw new IllegalArgumentException("pressures " + low + " to " + high + " Pa");
    }
}
