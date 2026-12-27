package com.wormzjl.icheme.science.column.v3;

import com.wormzjl.icheme.science.aqueous.AqueousPlan;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import java.util.List;

/**
 * The strong ions in the water of a column whose trays hold water (batch 2026-12-25-amine-absorption,
 * UNIFIED_AQUEOUS_A3_DESIGN.md section 3); a request without this record has oil trays. What else the water holds and how it
 * reacts comes from the column's components alone.
 *
 * <p>The component axis of such a column holds apparent components only: water, and all of each compound in all its forms. The
 * bound compounds of an amine, which the network's streams carry, never stand on it, nor do ions, which the network carries as
 * tags.</p>
 *
 * <p>A salt goes with what does not boil. Where the amines outweigh the strong acid the salt is theirs: a tray holds it in
 * proportion to its amines, so none above the feed. Else it is counted per kg of water, at one strength on every stage, though it
 * enters with the feed: above it, and where steam condenses into the liquid, less of it is there.</p>
 *
 * @param strongAnion mol of charge of a strong acid's anion, which holds a base as its cation, per mol of the tray's amines or per kg of its water
 * @param strongCation the same of caustic's cation, which sets the base free
 * @param perAmine which of the two they are counted per; false without either ion
 */
public record V3Chemistry(double strongAnion, double strongCation, boolean perAmine) {
    /** Water without strong ions. */
    public static final V3Chemistry WATER = new V3Chemistry(0.0, 0.0, false);

    static final String REVISION = "v3-chemistry-r2";

    public V3Chemistry {
        strongAnion = charge(strongAnion);
        strongCation = charge(strongCation);
        perAmine &= strongAnion > 0.0 || strongCation > 0.0;
    }

    /** Strong ions of {@code anion} and {@code cation} mol of charge in a liquid of {@code amines} mol and {@code kilograms} of water, by the rule of the class note. */
    public static V3Chemistry of(double anion, double cation, double amines, double kilograms) {
        boolean perAmine = amines > anion;
        double per = perAmine ? amines : kilograms;
        return per > 0.0 ? new V3Chemistry(anion / per, cation / per, perAmine) : WATER;
    }

    private static double charge(double strongIon) {
        if (!Double.isFinite(strongIon) || strongIon < 0.0) throw new IllegalArgumentException("V3 strong ions must be finite and nonnegative");
        // One zero: a -0.0 would read as zero everywhere but in the bits the record compares.
        return strongIon == 0.0 ? 0.0 : strongIon;
    }

    /**
     * Refuses an axis water trays cannot run on.
     *
     * @throws IllegalArgumentException for an axis without water, or with a compound an amine binds a gas in
     */
    public static void requireAxis(V3ComponentBasis basis) {
        List<String> axis = basis.componentIds();
        if (!axis.contains(AqueousPlan.WATER)) throw new IllegalArgumentException("V3 water trays need " + AqueousPlan.WATER + " among the column's components");
        var records = MaterialRuntime.current().aqueous();
        for (String amine : records.amines()) for (String bound : records.bound(amine))
            if (axis.contains(bound)) throw new IllegalArgumentException("V3 water trays take total gases; the column holds " + bound);
    }

    /** By component of {@code axis}: whether it is an amine of the records. */
    public static boolean[] amines(List<String> axis) {
        var amines = MaterialRuntime.current().aqueous().amines();
        boolean[] out = new boolean[axis.size()];
        for (int c = 0; c < out.length; c++) out[c] = amines.contains(axis.get(c));
        return out;
    }

    /** The amine of {@code axis}, or null: the columns' services know one. */
    public static String amineOf(List<String> axis) {
        boolean[] amines = amines(axis);
        for (int c = 0; c < amines.length; c++) if (amines[c]) return axis.get(c);
        return null;
    }

    /** The amines the columns' services know, and the compounds of one. */
    public static final List<String> AMINES = List.of("Monoethanolamine", "Diethanolamine", "Methyldiethanolamine");
    public static String boundCarbonDioxide(String amineId) { return amineId + "CarbonDioxide"; }
    public static String boundHydrogenSulfide(String amineId) { return amineId + "HydrogenSulfide"; }
}
