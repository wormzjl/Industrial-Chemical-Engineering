package com.wormzjl.icheme.science.adsorption;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * An adsorbent: one named grade of a porous solid as its source measured it (batch 2026-12-25-pressure-swing-adsorption,
 * A2). It holds the solid's bed and pellet numbers and, by component id, what it holds of each gas. A gas without an entry
 * is unknown to the adsorbent; a gas with a capacity of 0 is known to pass. A refusal names the record's field.
 *
 * @param bulkDensity   the packed bed's density, kg of adsorbent per m3 of bed
 * @param pelletDensity one pellet's density with its pores, kg/m3
 * @param bedVoid       the share of the bed between the pellets
 * @param pelletVoid    the share of a pellet that is pores
 * @param pelletDiameter the pellet's diameter, m
 * @param heatCapacity  J/(kg K)
 * @param gases         by component id, in the record's order
 */
public record Adsorbent(String id, String revision, String source, double bulkDensity, double pelletDensity, double bedVoid, double pelletVoid,
        double pelletDiameter, double heatCapacity, Map<String, Gas> gases) {
    /** The constants of one site: k1 to k6. */
    public static final int CONSTANTS = 6;

    public Adsorbent {
        AdsorbentJson.record(id, revision, source);
        AdsorbentJson.positive("bulk_density_kg_per_m3", bulkDensity);
        AdsorbentJson.positive("pellet_density_kg_per_m3", pelletDensity);
        share("bed_void", bedVoid);
        share("pellet_void", pelletVoid);
        AdsorbentJson.positive("pellet_diameter_m", pelletDiameter);
        AdsorbentJson.positive("heat_capacity_j_per_kg_k", heatCapacity);
        if (gases.isEmpty()) throw new IllegalArgumentException("gases: at least one gas");
        gases = Collections.unmodifiableMap(new LinkedHashMap<>(gases));
    }

    private static void share(String field, double value) {
        if (!(value > 0 && value < 1)) throw new IllegalArgumentException(field + ": between 0 and 1, got " + value);
    }

    /**
     * What the adsorbent holds of one gas. Each site holds {@code q = qm B p^n / (1 + sum of B p^n over the gases)} mol/kg,
     * with {@code qm = k1 + k2 T}, {@code B = k3 exp(k4 / T)}, {@code n = k5 + k6 / T}, p in atmospheres and T in K; the
     * sites add up.
     *
     * @param sites one or two rows of k1 to k6 (copied in and out)
     * @param heat  the heat released as the gas is held, J/mol
     * @param rate  the linear driving force constant of the approach to that loading, 1/s
     */
    public record Gas(double[][] sites, double heat, double rate) {
        public Gas {
            if (sites == null || sites.length < 1 || sites.length > 2) throw new IllegalArgumentException("sites: one or two rows");
            sites = copy(sites);
            for (int s = 0; s < sites.length; s++) {
                if (sites[s].length != CONSTANTS) throw new IllegalArgumentException("sites[" + s + "]: six constants, got " + sites[s].length);
                for (double k : sites[s]) if (!Double.isFinite(k)) throw new IllegalArgumentException("sites[" + s + "]: finite constants, got " + k);
            }
            AdsorbentJson.notNegative("heat_j_per_mol", heat);
            AdsorbentJson.notNegative("rate_per_s", rate);
        }

        @Override public double[][] sites() { return copy(sites); }

        /** Equal by value: the same constants, heat and rate. */
        @Override public boolean equals(Object other) {
            return other instanceof Gas g && Arrays.deepEquals(sites, g.sites) && Double.compare(heat, g.heat) == 0 && Double.compare(rate, g.rate) == 0;
        }
        @Override public int hashCode() { return 31 * (31 * Arrays.deepHashCode(sites) + Double.hashCode(heat)) + Double.hashCode(rate); }
        @Override public String toString() { return "Gas[sites=" + Arrays.deepToString(sites) + ", heat=" + heat + ", rate=" + rate + "]"; }

        private static double[][] copy(double[][] rows) {
            var copy = new double[rows.length][];
            for (int s = 0; s < rows.length; s++) copy[s] = rows[s].clone();
            return copy;
        }
    }
}
