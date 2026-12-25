package com.wormzjl.icheme.science.column.v3;

import java.util.List;
import java.util.Objects;

/**
 * The chemistry of a column's liquid (package C2 of batch 2026-12-25-amine-absorption): the amine that binds the acid gases,
 * by its component id, and the strong acid's anion it carries as a heat stable salt, mol of charge per mol of amine.
 *
 * <p>The component axis of such a column holds apparent components only: water, the amine, all of the carbon dioxide, all of
 * the hydrogen sulfide and the other gases. The bound compounds of the amine, which the network's streams carry, never stand
 * on it.</p>
 */
public record V3Chemistry(String amineId, double strongAnionPerAmine) {
    /** The amines the property model has a law for. */
    public static final List<String> AMINES = List.of("Monoethanolamine", "Diethanolamine", "Methyldiethanolamine");

    static final String REVISION = "v3-chemistry-r1";

    public V3Chemistry {
        amineId = Objects.requireNonNull(amineId, "amineId");
        if (!Double.isFinite(strongAnionPerAmine) || strongAnionPerAmine < 0.0) {
            throw new IllegalArgumentException("V3 strong anion must be finite and nonnegative");
        }
        // One zero: a -0.0 would read as zero everywhere but in the bits the record compares.
        if (strongAnionPerAmine == 0.0) strongAnionPerAmine = 0.0;
    }

    /** The compound of {@code amineId} that holds bound carbon dioxide. */
    public static String boundCarbonDioxide(String amineId) { return amineId + "CarbonDioxide"; }

    /** The compound of {@code amineId} that holds bound hydrogen sulfide. */
    public static String boundHydrogenSulfide(String amineId) { return amineId + "HydrogenSulfide"; }

    /**
     * Refuses an axis this chemistry cannot run on.
     *
     * @throws IllegalArgumentException for an amine without a law, an axis without water or the amine, with a second amine or
     *         with a bound compound
     */
    public void requireAxis(V3ComponentBasis basis) {
        if (!AMINES.contains(amineId)) throw new IllegalArgumentException("V3 chemistry has no law for the amine " + amineId);
        List<String> axis = basis.componentIds();
        for (String needed : List.of("Water", amineId)) {
            if (!axis.contains(needed)) throw new IllegalArgumentException("V3 chemistry needs " + needed + " among the column's components");
        }
        for (String amine : AMINES) {
            if (!amine.equals(amineId) && axis.contains(amine)) {
                throw new IllegalArgumentException("V3 chemistry takes one amine; the column also holds " + amine);
            }
            for (String bound : List.of(boundCarbonDioxide(amine), boundHydrogenSulfide(amine))) {
                if (axis.contains(bound)) throw new IllegalArgumentException("V3 chemistry takes total gases; the column holds " + bound);
            }
        }
    }
}
