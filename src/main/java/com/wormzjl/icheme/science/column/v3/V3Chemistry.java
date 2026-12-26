package com.wormzjl.icheme.science.column.v3;

import java.util.List;
import java.util.Objects;

/**
 * The chemistry of a column's aqueous liquid (packages C2 and C2b of batch 2026-12-25-amine-absorption), of one of two kinds:
 * an amine solvent, by the component id of the amine that binds the acid gases and the strong acid's anion it carries as a heat
 * stable salt, mol of charge per mol of amine; or sour water, whose ammonia, hydrogen sulfide and carbon dioxide ionise one
 * another.
 *
 * <p>The component axis of such a column holds apparent components only: water, the amine, and all of each gas in all its forms.
 * The bound compounds of an amine, which the network's streams carry, never stand on it, nor do the ions of sour water, which
 * the network carries as tags.</p>
 *
 * @param amineId null for sour water
 * @param sourWater null for an amine solvent
 */
public record V3Chemistry(String amineId, double strongAnionPerAmine, SourWater sourWater) {
    public enum Kind { AMINE_SOLVENT, SOUR_WATER }

    /**
     * The strong ions of a sour water, mol of charge per kg of water: the anion of a strong acid (hydrogen chloride's chloride),
     * which holds ammonia as ammonium, and the cation of caustic (sodium), which sets it free. They stand on every stage at the
     * same strength, though they enter with the feed: above it, and where steam condenses into the liquid, less of them is there.
     */
    public record SourWater(double strongAnion, double strongCation) {
        public SourWater {
            strongAnion = charge(strongAnion);
            strongCation = charge(strongCation);
        }
    }

    /** The amines the property model has a law for. */
    public static final List<String> AMINES = List.of("Monoethanolamine", "Diethanolamine", "Methyldiethanolamine");

    static final String REVISION = "v3-chemistry-r1";

    public V3Chemistry {
        if (sourWater == null) Objects.requireNonNull(amineId, "amineId");
        else if (amineId != null || strongAnionPerAmine != 0.0) throw new IllegalArgumentException("V3 sour water has no amine");
        strongAnionPerAmine = charge(strongAnionPerAmine);
    }

    /** An amine solvent. */
    public V3Chemistry(String amineId, double strongAnionPerAmine) {
        this(Objects.requireNonNull(amineId, "amineId"), strongAnionPerAmine, null);
    }

    /** Sour water with these strong ions, mol of charge per kg of water. */
    public static V3Chemistry sourWater(double strongAnion, double strongCation) {
        return new V3Chemistry(null, 0.0, new SourWater(strongAnion, strongCation));
    }

    public Kind kind() { return sourWater == null ? Kind.AMINE_SOLVENT : Kind.SOUR_WATER; }

    private static double charge(double strongIon) {
        if (!Double.isFinite(strongIon) || strongIon < 0.0) throw new IllegalArgumentException("V3 strong ions must be finite and nonnegative");
        // One zero: a -0.0 would read as zero everywhere but in the bits the record compares.
        return strongIon == 0.0 ? 0.0 : strongIon;
    }

    /** The components the law reads: the solution without the gases that only dissolve in it. */
    List<String> components() {
        return sourWater == null ? List.of("Water", amineId, "CarbonDioxide", "HydrogenSulfide") : List.of("Water", "Ammonia", "CarbonDioxide", "HydrogenSulfide");
    }

    /** The compound of {@code amineId} that holds bound carbon dioxide. */
    public static String boundCarbonDioxide(String amineId) { return amineId + "CarbonDioxide"; }

    /** The compound of {@code amineId} that holds bound hydrogen sulfide. */
    public static String boundHydrogenSulfide(String amineId) { return amineId + "HydrogenSulfide"; }

    /**
     * Refuses an axis this chemistry cannot run on.
     *
     * @throws IllegalArgumentException for an amine without a law, an axis without water or the amine, with another amine or
     *         with a bound compound
     */
    public void requireAxis(V3ComponentBasis basis) {
        if (sourWater == null && !AMINES.contains(amineId)) throw new IllegalArgumentException("V3 chemistry has no law for the amine " + amineId);
        List<String> axis = basis.componentIds();
        for (String needed : components().subList(0, sourWater == null ? 2 : 1)) {
            if (!axis.contains(needed)) throw new IllegalArgumentException("V3 chemistry needs " + needed + " among the column's components");
        }
        for (String amine : AMINES) {
            if (!amine.equals(amineId) && axis.contains(amine)) {
                throw new IllegalArgumentException("V3 chemistry takes " + (sourWater == null ? "one amine; the column also holds " : "no amine in sour water; the column holds ") + amine);
            }
            for (String bound : List.of(boundCarbonDioxide(amine), boundHydrogenSulfide(amine))) {
                if (axis.contains(bound)) throw new IllegalArgumentException("V3 chemistry takes total gases; the column holds " + bound);
            }
        }
    }
}
