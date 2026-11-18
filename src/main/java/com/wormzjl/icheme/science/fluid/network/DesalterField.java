package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.math.DeterministicMath;

/**
 * An electric desalter's field (batch 2026-11-16-solute-reaction-system, WP6 P2): the power its grids draw and the drops
 * the field leaves to settle. The field's current rises with the oil's conductivity, so its power rises with temperature:
 * {@link #AREA_POWER} per m² of plan area at {@link #REFERENCE}, doubling every {@link #DOUBLING}. Gas between the grids
 * shorts them: no field.
 */
public final class DesalterField {
    /** The field's power per m² of plan area at {@link #REFERENCE}, W/m². */
    public static final double AREA_POWER = 300;
    /** The temperature of {@link #AREA_POWER}, K (100 °C). */
    public static final double REFERENCE = 373.15;
    /** The temperature rise that doubles the power, K. */
    public static final double DOUBLING = 40;
    /** The temperature a transformer is rated at, K (150 °C): its store's rated draw. */
    public static final double RATED = 423.15;

    private DesalterField() {
    }

    /** The field's power over {@code area} m² of plan area at {@code temperature} K, W: 8.1, 13.6, 22.9, 38.5 kW for 54 m² at 60 to 150 °C. */
    public static double power(double area, double temperature) {
        if (!(area > 0) || !Double.isFinite(temperature)) return 0;
        return AREA_POWER * area * DeterministicMath.pow(2, (temperature - REFERENCE) / DOUBLING);
    }

    /** A transformer's rated draw for {@code area} m² of plan area, W: the field at {@link #RATED}, 38.5 kW for 54 m². */
    public static double rated(double area) {
        return power(area, RATED);
    }

    /** Whether a desalter in {@code committed} state holds a field: liquid between its grids and no gas phase. */
    public static boolean holds(FluidThermodynamics.State committed) {
        return committed != null && committed.volume() > 0 && !FluidThermodynamics.holdsPhase(committed, FluidThermodynamics.GAS);
    }

    /**
     * A node's drops (the salt law's reader, WP6 P3): {@link Separation#DROPS} where it is no desalter ({@code desalter}
     * false), {@link Separation#FIELD} where its store is powered and its committed state holds the field, else
     * {@link Separation#NO_FIELD}. Pure.
     */
    public static Separation.Drops drops(boolean desalter, boolean powered, FluidThermodynamics.State committed) {
        if (!desalter) return Separation.DROPS;
        return powered && holds(committed) ? Separation.FIELD : Separation.NO_FIELD;
    }
}
