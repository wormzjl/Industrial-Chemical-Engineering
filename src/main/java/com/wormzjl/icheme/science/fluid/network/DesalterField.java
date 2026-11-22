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
     * The water layer's share of a steady desalter's volume (WP6 P5): its brine outlet drains the water from the bottom, so
     * the oil fills the vessel down to a thin water layer. A sheet holds no vessel state; this is the layering it settles on.
     * {@link Separation#numbers} gives no number for a layer of no volume. On the default 3.5 by 16 m vessel the oil
     * layer's plan area is 60.49 m² at 5 %, 60.77 m² at 1 % (its number 0.3 % higher); the water layer's is 25.3 and
     * 14.8 m², so the brine's own number falls with the share.
     */
    public static final double WATER_LAYER=.05;

    /**
     * A steady desalter's two settling numbers, {@link Separation#numbers}: the oil layer's (water drops leaving the oil)
     * and the water layer's (oil drops leaving the water), on the layers of {@code held} (a sheet's stream at the vessel's
     * temperature and pressure) laid as {@link #WATER_LAYER}, each layer's outflow its own outlet's {@code oilOutflow} and
     * {@code waterOutflow}, m³/s. Positive infinity where {@code held} lacks a liquid.
     */
    public static double[] numbers(FluidThermodynamics model,FluidThermodynamics.State held,VesselGeometry geometry,Separation.Drops drops,double oilOutflow,double waterOutflow,double[] particles) {
        if(held==null||!FluidThermodynamics.holdsPhase(held,FluidThermodynamics.OIL)||!FluidThermodynamics.holdsPhase(held,FluidThermodynamics.AQUEOUS))
            return new double[]{Double.POSITIVE_INFINITY,Double.POSITIVE_INFINITY};
        var scratch=new com.wormzjl.icheme.science.fluid.transport.MixtureViscosity.Workspace();
        double capacity=geometry.capacity(),water=WATER_LAYER*capacity;
        var oil=new Separation.Layer(capacity-water,PortStreams.phaseDensity(model,held,FluidThermodynamics.OIL),model.phaseCarrierViscosity(held,FluidThermodynamics.OIL,scratch,particles),oilOutflow,oilOutflow);
        var aqueous=new Separation.Layer(water,PortStreams.phaseDensity(model,held,FluidThermodynamics.AQUEOUS),model.phaseCarrierViscosity(held,FluidThermodynamics.AQUEOUS,scratch,particles),waterOutflow,waterOutflow);
        return Separation.numbers(geometry,drops,oil,aqueous);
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
