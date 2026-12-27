package com.wormzjl.icheme.science.adsorption;

import com.wormzjl.icheme.science.math.DeterministicMath;
import java.util.List;

/**
 * One adsorbent on a compound axis: the numbers a {@link SwingBed} needs (the law check's {@code compile}). Immutable.
 *
 * <p>The isotherm is the loading ratio correlation. A site loads {@code qm a_i / (1 + sum a_j)} of compound {@code i}, with
 * {@code qm = k1 + k2 T} (mol/kg), {@code a = k3 exp(k4 / T) p^n}, {@code n = k5 + k6 / T} and {@code p} in atmospheres. A
 * compound may have a second site with its own six constants: the loading is the sum of the two, and each site has its own
 * competition. Langmuir is {@code k5 = 1, k6 = 0}.
 */
public final class SwingSolid {
    /** The gas constant, J/(mol K). */
    public static final double GAS_CONSTANT = 8.314462618;
    /** One atmosphere, Pa: the isotherm constants are per atmosphere. */
    public static final double ATMOSPHERE = 101325;
    /** The constants of a site: k1 to k6. */
    static final int CONSTANTS = 6;

    /**
     * What the adsorbent does with one compound: one or two sites of six constants (k1 to k6), the heat of adsorption (J/mol)
     * and the linear driving force constant (1/s).
     */
    public record Gas(double[][] sites, double heat, double rate) {
    }

    /** The compounds on the axis. */
    final int compounds;
    /** The mass of adsorbent in a volume of bed, kg/m3. */
    final double bulkDensity;
    /** The share of the bed between the pellets, and that share with the pellets' pores. */
    final double bedVoid, totalVoid;
    /** The adsorbent's heat capacity, J/(kg K). */
    final double heatCapacity;
    /** The pellet's diameter, m, and its density, kg/m3. */
    final double pelletDiameter, pelletDensity;
    /** The sites a compound can have here: 1, or 2 when any compound has a second one. */
    final int sites;
    /** The isotherm constants: index {@code (site * 6 + m) * compounds + i}, {@code m} 0 to 5 for k1 to k6. */
    final double[] k;
    /** The heat of adsorption by compound, J/mol. */
    final double[] heat;
    /** The linear driving force constant by compound, 1/s. */
    final double[] rate;
    /** False for a compound the adsorbent has no constants for: it moves through the bed as gas and never adsorbs. */
    final boolean[] held;

    private SwingSolid(double bulkDensity, double bedVoid, double pelletVoid, double heatCapacity, double pelletDiameter, double pelletDensity, Gas[] gases) {
        this.bulkDensity = positive(bulkDensity, "bulk density");
        this.bedVoid = share(bedVoid, "bed void");
        this.totalVoid = bedVoid + (1 - bedVoid) * share(pelletVoid, "pellet void");
        this.heatCapacity = positive(heatCapacity, "heat capacity");
        this.pelletDiameter = positive(pelletDiameter, "pellet diameter");
        this.pelletDensity = positive(pelletDensity, "pellet density");
        compounds = gases.length;
        if (compounds == 0) throw new IllegalArgumentException("no compound");
        int most = 1;
        for (int i = 0; i < compounds; i++) if (gases[i] != null) most = Math.max(most, checked(gases[i], i).sites.length);
        sites = most;
        k = new double[sites * CONSTANTS * compounds];
        heat = new double[compounds];
        rate = new double[compounds];
        held = new boolean[compounds];
        for (int i = 0; i < compounds; i++) {
            Gas gas = gases[i];
            if (gas == null) continue;
            held[i] = true;
            for (int s = 0; s < gas.sites.length; s++) for (int m = 0; m < CONSTANTS; m++) k[(s * CONSTANTS + m) * compounds + i] = gas.sites[s][m];
            heat[i] = gas.heat;
            rate[i] = gas.rate;
        }
    }

    /**
     * An adsorbent from its plain numbers: densities (kg/m3), voids (shares), heat capacity (J/(kg K)), pellet diameter (m) and
     * one entry a compound of the axis, null for a compound it has no constants for. The arrays are copied.
     */
    public static SwingSolid of(double bulkDensity, double bedVoid, double pelletVoid, double heatCapacity, double pelletDiameter, double pelletDensity, Gas[] gases) {
        return new SwingSolid(bulkDensity, bedVoid, pelletVoid, heatCapacity, pelletDiameter, pelletDensity, gases);
    }

    /**
     * An adsorbent record on a compound axis (component ids). Every compound needs an entry in the record: one it does not
     * know stays off the model's axis and leaves with the tail gas, so here it is refused. An entry of zeros is a gas that
     * passes: it has no isotherm term and no rate, so the bed treats it as a compound without constants.
     */
    public static SwingSolid of(Adsorbent adsorbent, List<String> compounds) {
        var gases = new Gas[compounds.size()];
        for (int i = 0; i < gases.length; i++) {
            var gas = adsorbent.gases().get(compounds.get(i));
            if (gas == null) throw new IllegalArgumentException("adsorbent " + adsorbent.id() + " has no entry for " + compounds.get(i));
            gases[i] = new Gas(gas.sites(), gas.heat(), gas.rate());
        }
        return new SwingSolid(adsorbent.bulkDensity(), adsorbent.bedVoid(), adsorbent.pelletVoid(), adsorbent.heatCapacity(), adsorbent.pelletDiameter(), adsorbent.pelletDensity(), gases);
    }

    private static double positive(double x, String what) {
        if (!(x > 0) || Double.isInfinite(x)) throw new IllegalArgumentException(what + " is not positive: " + x);
        return x;
    }

    private static double share(double x, String what) {
        if (!(x > 0 && x < 1)) throw new IllegalArgumentException(what + " is not between 0 and 1: " + x);
        return x;
    }

    private static double notNegative(double x, String what) {
        if (!(x >= 0) || Double.isInfinite(x)) throw new IllegalArgumentException(what + " is negative or not finite: " + x);
        return x;
    }

    private static Gas checked(Gas gas, int i) {
        String of = " of compound " + i;
        if (gas.sites == null || gas.sites.length < 1 || gas.sites.length > 2) throw new IllegalArgumentException("sites" + of + " are not one or two rows");
        for (double[] row : gas.sites) {
            if (row == null || row.length != CONSTANTS) throw new IllegalArgumentException("a site" + of + " has not six constants");
            for (double x : row) if (!Double.isFinite(x)) throw new IllegalArgumentException("a site constant" + of + " is not finite: " + x);
        }
        notNegative(gas.heat, "heat" + of);
        notNegative(gas.rate, "rate" + of);
        return gas;
    }

    /** The compounds on the axis. */
    public int compounds() {
        return compounds;
    }

    /**
     * The compound a bed keeps least of what is fed: the light gas, which leaves as the product. {@code shares} are the feed's,
     * each over 0, at {@code pascal} and {@code kelvin}. By compound it compares the loading at equilibrium with the feed, as far
     * as the compound's rate brings it in {@code seconds} on feed, per share of the feed. A compound under a tenth of the
     * largest share is no product, however little the bed keeps of it (argon beside oxygen in air).
     */
    public int light(double[] shares, double pascal, double kelvin, double seconds) {
        double[] partial = new double[compounds];
        for (int i = 0; i < compounds; i++) partial[i] = shares[i] * pascal;
        int light = 0;
        double least = Double.POSITIVE_INFINITY, largest = 0;
        for (double share : shares) largest = Math.max(largest, share);
        for (int i = 0; i < compounds; i++) {
            if (shares[i] < .1 * largest) continue;
            double kept = loading(i, partial, kelvin) * (1 - DeterministicMath.exp(-rate[i] * seconds)) / shares[i];
            if (kept < least) {
                least = kept;
                light = i;
            }
        }
        return light;
    }

    /** The loading of compound {@code i} at equilibrium with gas at the given partial pressures (Pa) and temperature, mol/kg. */
    public double loading(int i, double[] partialPascal, double kelvin) {
        double q = 0;
        for (int s = 0; s < sites; s++) {
            double den = 1, own = 0;
            for (int j = 0; j < compounds; j++) {
                double k3 = k[(s * CONSTANTS + 2) * compounds + j];
                if (!held[j] || !(partialPascal[j] > 0) || !(k3 > 0)) continue;
                double a = k3 * DeterministicMath.exp(k[(s * CONSTANTS + 3) * compounds + j] / kelvin)
                        * DeterministicMath.pow(partialPascal[j] / ATMOSPHERE, k[(s * CONSTANTS + 4) * compounds + j] + k[(s * CONSTANTS + 5) * compounds + j] / kelvin);
                den += a;
                if (j == i) own = a;
            }
            q += Math.max(0, k[s * CONSTANTS * compounds + i] + k[(s * CONSTANTS + 1) * compounds + i] * kelvin) * own / den;
        }
        return q;
    }
}
