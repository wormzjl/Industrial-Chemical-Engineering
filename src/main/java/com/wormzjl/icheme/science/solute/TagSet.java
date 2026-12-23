package com.wormzjl.icheme.science.solute;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A stock's solute amounts (batch 2026-11-16-solute-reaction-system, plan 5.3, decision D-a of WP2): kg of each tag on each
 * carrier, {@code [tag][carrier]}, on a model's tag axis ({@link TagModel#tags}) and its conserved axis (its compounds, then
 * the water), so the amounts move between compound lists exactly as moles do. Immutable; every value finite, and not negative except on
 * an account (WP4d-1, plan 7.5 and D15: an ion tag of a speciation record, {@link TagModel#accountAt}), whose negative
 * amount is a debt of its compound in transit. Only {@link #of(double[][], int, boolean[])} with the axis's account mask
 * builds a set with a debt; {@link #plus}, {@link #rescaled} and {@link #mapped} keep each value's sign. A stock without a
 * {@code TagSet} has its default contents (D8).
 *
 * <p>Most tags of most stocks are zero on every carrier, so a row of zeros is one array shared by every set
 * ({@link #ZEROS}, batch 2026-12-23-codebase-optimization). No row leaves the class: {@link #kg} copies.</p>
 */
public final class TagSet {
    private final double[][] kg;
    private final int carriers;

    private TagSet(double[][] kg, int carriers) { this.kg = kg; this.carriers = carriers; }

    /** The shared rows of zeros by length: every thread reads them, none writes one. */
    private static final Map<Integer, double[]> ZEROS = new ConcurrentHashMap<>();
    private static double[] zeros(int carriers) { return ZEROS.computeIfAbsent(carriers, double[]::new); }
    /** Whether every value of {@code row} is 0 by its bits (a zero of the other sign is a value). */
    private static boolean allZero(double[] row) {
        for (double value : row) if (Double.doubleToRawLongBits(value) != 0) return false;
        return true;
    }

    /** A copy of {@code kg}; refuses a ragged array, NaN, infinity and a negative value. An empty array has no carriers: see {@link #of(double[][], int)}. */
    public static TagSet of(double[][] kg) { return of(kg, kg.length == 0 ? 0 : kg[0].length); }
    /** {@link #of(double[][])} on {@code carriers} carriers: every row must have that length. A model without tag records has a set of no rows on its carriers. */
    public static TagSet of(double[][] kg, int carriers) { return of(kg, carriers, null); }
    /**
     * {@link #of(double[][], int)} where a row {@code t} with {@code accounts[t]} may hold negative values (a debt); every
     * other row is refused below 0 as there. {@code accounts} null: none. Its length must equal the row count.
     */
    public static TagSet of(double[][] kg, int carriers, boolean[] accounts) {
        var copy = new double[kg.length][];
        for (int t = 0; t < kg.length; t++) copy[t] = allZero(kg[t]) ? kg[t] : kg[t].clone();
        return adopt(copy, carriers, accounts);
    }
    /**
     * {@link #of(double[][], int, boolean[])} of an array the caller made for this set and gives up: checked as there, not
     * copied, and never written by the caller again. A row left null is a row of zeros.
     */
    static TagSet adopt(double[][] kg, int carriers, boolean[] accounts) {
        if (carriers < 0) throw new IllegalArgumentException("tag amounts: a negative carrier count");
        if (accounts != null && accounts.length != kg.length) throw new IllegalArgumentException("tag amounts: an account mask of " + accounts.length + " on " + kg.length + " tags");
        for (int t = 0; t < kg.length; t++) {
            if (kg[t] != null && kg[t].length != carriers) throw new IllegalArgumentException("tag amounts: a ragged array");
            if (kg[t] == null || allZero(kg[t])) { kg[t] = zeros(carriers); continue; }
            boolean signed = accounts != null && accounts[t];
            for (double value : kg[t])
                if (signed ? !Double.isFinite(value) : !(value >= 0) || Double.isInfinite(value))
                    throw new IllegalArgumentException(signed ? "tag amounts: an account must be finite, got " + value : "tag amounts: must be finite and not negative, got " + value);
        }
        return new TagSet(kg, carriers);
    }

    /** {@code profile[t][c] * moles[c] * molarMass[c]}: a stock's default contents, kg (profile kg/kg, moles mol, molar mass kg/mol). */
    public static TagSet defaults(double[][] profile, double[] moles, double[] molarMass) {
        if (moles.length != molarMass.length) throw new IllegalArgumentException("moles and molar masses differ in length");
        var out = new double[profile.length][];
        double[] row = null;
        for (int t = 0; t < profile.length; t++) {
            if (profile[t].length != moles.length) throw new IllegalArgumentException("profile and moles differ in length");
            if (row == null) row = new double[moles.length];
            for (int c = 0; c < moles.length; c++) row[c] = profile[t][c] * moles[c] * molarMass[c];
            if (!allZero(row)) { out[t] = row; row = null; }
        }
        return adopt(out, moles.length, null);
    }

    public int tags() { return kg.length; }
    public int carriers() { return carriers; }
    public double get(int tag, int carrier) { return kg[tag][carrier]; }
    /** A copy of the amounts. */
    public double[][] kg() {
        var copy = new double[kg.length][];
        for (int t = 0; t < kg.length; t++) copy[t] = kg[t].clone();
        return copy;
    }
    /** Tag {@code tag}'s amount over every carrier, summed in index order. */
    public double total(int tag) {
        double sum = 0;
        for (double value : kg[tag]) sum += value;
        return sum;
    }
    /** Whether any amount is below 0 (a debt on an account). */
    public boolean signed() {
        for (var row : kg) for (double value : row) if (value < 0) return true;
        return false;
    }
    /** Whether every amount is 0. */
    public boolean zero() {
        for (var row : kg) for (double value : row) if (value != 0) return false;
        return true;
    }
    /** The amounts of both, added per (tag, carrier). */
    public TagSet plus(TagSet other) {
        if (other.tags() != tags() || other.carriers != carriers) throw new IllegalArgumentException("tag sets on different axes");
        var out = new double[kg.length][];
        for (int t = 0; t < kg.length; t++) {
            if (allZero(kg[t]) && allZero(other.kg[t])) { out[t] = zeros(carriers); continue; }
            out[t] = new double[carriers];
            for (int c = 0; c < carriers; c++) out[t][c] = kg[t][c] + other.kg[t][c];
        }
        return new TagSet(out, carriers);
    }
    /**
     * Each carrier's column times {@code newMoles[c] / oldMoles[c]}, 0 where {@code oldMoles[c]} is 0: the same contents per kg
     * of carrier on another amount (a junction buffer sized again; WP2b).
     */
    public TagSet rescaled(double[] oldMoles, double[] newMoles) {
        if (oldMoles.length != carriers || newMoles.length != carriers) throw new IllegalArgumentException("moles and tag carriers differ in length");
        var out = new double[kg.length][carriers];
        for (int c = 0; c < carriers; c++) {
            if (oldMoles[c] == 0) continue;
            double ratio = newMoles[c] / oldMoles[c];
            for (int t = 0; t < kg.length; t++) {
                out[t][c] = kg[t][c] * ratio;
                if (!Double.isFinite(out[t][c])) throw new IllegalArgumentException("tag amounts: a rescale to " + out[t][c]);
            }
        }
        // The sign of each value is kept (a debt rescaled stays a debt).
        return new TagSet(out, carriers);
    }
    /**
     * The amounts on another compound list (WP2b): column {@code i} goes to column {@code map[i]} of {@code carriers}; a
     * column with {@code map[i] < 0} must hold exactly 0 (its bits), else refused as a remap bug, never dropped. Columns no
     * entry names are 0. The list's moles move by the same map ({@code IslandSets}).
     */
    public TagSet mapped(int[] map, int carriers) {
        if (map.length != this.carriers) throw new IllegalArgumentException("A map of " + map.length + " entries on " + this.carriers + " tag carriers");
        if (carriers < 0) throw new IllegalArgumentException("tag amounts: a negative carrier count");
        var out = new double[kg.length][];
        for (int t = 0; t < kg.length; t++) {
            if (allZero(kg[t])) { out[t] = zeros(carriers); continue; }
            out[t] = new double[carriers];
            for (int c = 0; c < this.carriers; c++) {
                if (map[c] >= 0) out[t][map[c]] = kg[t][c];
                else if (Double.doubleToRawLongBits(kg[t][c]) != 0)
                    throw new IllegalStateException("Island compound set: tags hold " + kg[t][c] + " of a compound the new list does not carry");
            }
        }
        return new TagSet(out, carriers);
    }
    @Override public boolean equals(Object other) {
        // Arrays.deepEquals compares the rows with Arrays.equals(double[], double[]): on the bits (doubleToLongBits).
        return other instanceof TagSet value && value.carriers == carriers && Arrays.deepEquals(kg, value.kg);
    }
    @Override public int hashCode() {
        int hash = carriers;
        for (var row : kg) hash = 31 * hash + Arrays.hashCode(row);
        return hash;
    }
    @Override public String toString() { return "TagSet" + Arrays.deepToString(kg); }
}
