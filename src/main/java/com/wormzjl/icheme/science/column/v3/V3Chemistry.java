package com.wormzjl.icheme.science.column.v3;

import com.wormzjl.icheme.science.aqueous.AqueousPlan;
import com.wormzjl.icheme.science.masstransfer.FoamingLaw;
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
 * <p>A salt goes with what does not boil, so its ions are counted per kg of a tray's water and of its amines, a mole of amine as
 * {@link #KILOGRAMS_PER_AMINE} kg of water. In an amine solution they stand by that where its amines do, none above the feed. In a
 * water without amine they stand at one strength on every stage, though they enter with the feed: above it, and where steam
 * condenses into the liquid, less of them is there. One measure, so no trace of an amine changes a result by a jump.</p>
 *
 * @param strongAnion mol of charge of a strong acid's anion, which holds a base as its cation, per kg of {@link #holds}
 * @param strongCation the same of caustic's cation, which sets the base free
 */
public record V3Chemistry(double strongAnion, double strongCation) {
    /** Water without strong ions. */
    public static final V3Chemistry WATER = new V3Chemistry(0.0, 0.0);
    /** The water, kg, that a mole of amine weighs as where the strong ions stand: at the least amine of a solvent ({@link FoamingLaw#SOLVENT}) as much as all of its water. */
    public static final double KILOGRAMS_PER_AMINE = 0.0180153 / FoamingLaw.SOLVENT;

    static final String REVISION = "v3-chemistry-r3";

    public V3Chemistry {
        strongAnion = charge(strongAnion);
        strongCation = charge(strongCation);
    }

    /** What holds the strong ions of a liquid of {@code amines} mol and {@code kilograms} of water, kg: the measure of the class note. */
    public static double holds(double amines, double kilograms) {
        return kilograms + KILOGRAMS_PER_AMINE * amines;
    }

    /** Strong ions of {@code anion} and {@code cation} mol of charge in a liquid of {@code amines} mol and {@code kilograms} of water. */
    public static V3Chemistry of(double anion, double cation, double amines, double kilograms) {
        double holds = holds(amines, kilograms);
        return holds > 0.0 ? new V3Chemistry(anion / holds, cation / holds) : WATER;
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

    /** Whether {@code axis} names an amine of the records. */
    public static boolean holdsAmine(List<String> axis) {
        for (boolean amine : amines(axis)) if (amine) return true;
        return false;
    }
}
