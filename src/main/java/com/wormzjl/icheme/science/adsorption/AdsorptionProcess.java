package com.wormzjl.icheme.science.adsorption;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * A separation that a pressure swing adsorption set does: the gas that passes the bed as the product, the adsorbent that
 * holds the others back, and a pilot trial that shows it (batch 2026-12-25-pressure-swing-adsorption, A2). A refusal names
 * the record's field.
 *
 * @param product   the component id of the product
 * @param adsorbent the id of the {@link Adsorbent} it runs on
 */
public record AdsorptionProcess(String id, String revision, String source, String product, String adsorbent, Trial trial) {
    /** How far a trial feed's shares may add up from 1. */
    private static final double SHARES = 1e-9;

    public AdsorptionProcess {
        AdsorbentJson.record(id, revision, source);
        Objects.requireNonNull(product);
        Objects.requireNonNull(adsorbent);
        if (!trial.feed().containsKey(product)) throw new IllegalArgumentException("product: " + product + " is not in the trial's feed");
    }

    /**
     * A pilot run of the process: its feed, its cycle and its beds.
     *
     * @param feed              mole shares by component id, in the record's order
     * @param feedKelvin        K
     * @param feedMolPerSecond  the feed of the whole set, the mean over a cycle, mol/s
     * @param adsorptionPascal  the pressure on feed, Pa
     * @param tailPascal        the pressure the beds are let down to, Pa
     * @param beds              the beds of the set
     * @param equalizations     the pressure equalizations a bed gives in a cycle
     * @param adsorptionSeconds a bed's time on feed in a cycle, s
     * @param purgeRatio        the purge gas's volume at the tail pressure over a step's feed volume at the adsorption pressure
     * @param bedDiameter       m
     * @param bedHeight         the adsorbent's height in a bed, m
     */
    public record Trial(Map<String, Double> feed, double feedKelvin, double feedMolPerSecond, double adsorptionPascal, double tailPascal, int beds,
            int equalizations, double adsorptionSeconds, double purgeRatio, double bedDiameter, double bedHeight) {
        public Trial {
            feed = Collections.unmodifiableMap(new LinkedHashMap<>(feed));
            double sum = 0;
            for (var gas : feed.entrySet()) { AdsorbentJson.positive("feed." + gas.getKey(), gas.getValue()); sum += gas.getValue(); }
            if (!(Math.abs(sum - 1) <= SHARES)) throw new IllegalArgumentException("feed: the shares add up to 1, got " + sum);
            AdsorbentJson.positive("feed_kelvin", feedKelvin);
            AdsorbentJson.positive("feed_mol_per_s", feedMolPerSecond);
            AdsorbentJson.positive("adsorption_pascal", adsorptionPascal);
            AdsorbentJson.positive("tail_pascal", tailPascal);
            if (tailPascal >= adsorptionPascal) throw new IllegalArgumentException("tail_pascal: below the adsorption pressure " + adsorptionPascal + ", got " + tailPascal);
            if (beds < 2) throw new IllegalArgumentException("beds: at least 2, got " + beds);
            if (equalizations < 0) throw new IllegalArgumentException("equalizations: not below 0, got " + equalizations);
            AdsorbentJson.positive("adsorption_seconds", adsorptionSeconds);
            AdsorbentJson.notNegative("purge_ratio", purgeRatio);
            AdsorbentJson.positive("bed_diameter_m", bedDiameter);
            AdsorbentJson.positive("bed_height_m", bedHeight);
        }
    }
}
