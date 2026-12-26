package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.science.column.v3.V3Foaming;
import com.wormzjl.icheme.science.masstransfer.FoamingLaw;
import java.util.Arrays;
import java.util.Locale;

/**
 * What foams the amine solvent a column takes ({@link FoamingLaw}; package F1b of batch 2026-12-25-amine-absorption), and the share
 * of the trays' capacity it leaves. The solve reads it ({@link #request}), so its flood already holds the factor; between two
 * solves it moves with what the solvent brings, and {@link DriftBands} asks a solve where the factor has moved.
 *
 * @param oil      weighted liquid oil, mg per kg of solvent
 * @param salts    anions of heat stable salts, percent of the solvent's mass
 * @param degraded degraded amine, percent of its mass
 * @param solids   particles, mg per kg of solvent
 * @param clean    the factor of the column's trays on a clean solvent
 */
public record SolventFoaming(double oil, double salts, double degraded, double solids, double clean) {
    /** How far the factor stands under the clean one before a column says that its solvent foams. */
    public static final double NOTICED = .04;

    public SolventFoaming {
        for (double v : new double[] {oil, salts, degraded, solids}) if (!(v >= 0) || !Double.isFinite(v)) throw new IllegalArgumentException("Invalid foaming amount " + v);
        if (!(clean >= FoamingLaw.LEAST && clean <= 1)) throw new IllegalArgumentException("Invalid clean system factor " + clean);
    }

    /** What a solvent carries beside its compounds, kg (or kg/s): the anions of its strong acids, its degraded amine and its particles. */
    public record Dirt(double salts, double degraded, double solids) {
        public static final Dirt NONE = new Dirt(0, 0, 0);

        public Dirt {
            for (double v : new double[] {salts, degraded, solids}) if (!(v >= 0) || !Double.isFinite(v)) throw new IllegalArgumentException("Invalid solvent dirt " + v);
        }

        public Dirt times(double by) {
            return new Dirt(salts * by, degraded * by, solids * by);
        }
    }

    /** A solvent of {@code mass} kg with {@code oil} kg of weighted liquid oil and {@code dirt}, in a column of clean factor {@code clean}. */
    public static SolventFoaming of(double mass, double oil, Dirt dirt, double clean) {
        return new SolventFoaming(1e6 * oil / mass, 100 * dirt.salts / mass, 100 * dirt.degraded / mass, 1e6 * dirt.solids / mass, clean);
    }

    /**
     * This solvent with other {@code dirt} on {@code mass} kg, whose foaming hydrocarbons, liquid and dissolved, weigh {@code heavier}
     * mg/kg more than when its liquid oil was read: what is dissolved stays, so the difference is liquid.
     */
    public SolventFoaming moved(double mass, double heavier, Dirt dirt) {
        return new SolventFoaming(Math.max(0, oil + heavier), 100 * dirt.salts / mass, 100 * dirt.degraded / mass, 1e6 * dirt.solids / mass, clean);
    }

    /** The share of a clean, non-foaming column's capacity its trays keep. */
    public double factor() {
        return FoamingLaw.systemFactor(clean, FoamingLaw.foam(oil, salts, degraded, solids));
    }

    /** Whether it foams enough to say so. */
    public boolean foams() {
        return clean - factor() >= NOTICED;
    }

    /** What foams it most. */
    public FoamingLaw.Cause cause() {
        return FoamingLaw.cause(oil, salts, degraded, solids);
    }

    /** The finding in words. */
    public String text() {
        return String.format(Locale.ROOT, "the solvent foams: the trays keep %.0f %% of their capacity; most of it from %s", 100 * factor(), cause().words);
    }

    /** As the column model reads it. */
    public V3Foaming request() {
        return new V3Foaming(oil, salts, degraded, solids, clean, true);
    }

    /** Kg of weighted foaming hydrocarbon in {@code moles}, by each compound's weight and molar mass. */
    static double weighted(double[] moles, double[] weights, double[] molarMasses) {
        double kg = 0;
        for (int i = 0; i < moles.length; i++) if (weights[i] > 0) kg += weights[i] * moles[i] * molarMasses[i];
        return kg;
    }

    /** Kg of {@code moles}. */
    static double mass(double[] moles, double[] molarMasses) {
        double kg = 0;
        for (int i = 0; i < moles.length; i++) kg += moles[i] * molarMasses[i];
        return kg;
    }

    /**
     * The solvent {@code now}, moles, against {@code then}, the one a solve read {@code this} from: its hydrocarbons beside the
     * solved ones, its dirt as it is ({@link #moved}).
     */
    public SolventFoaming on(double[] now, double[] then, Dirt dirt, double[] weights, double[] molarMasses) {
        double mass = mass(now, molarMasses), before = mass(then, molarMasses);
        if (!(mass > 0) || !(before > 0) || Arrays.stream(now).sum() <= 0) return this;
        return moved(mass, 1e6 * (weighted(now, weights, molarMasses) / mass - weighted(then, weights, molarMasses) / before), dirt);
    }
}
