package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.math.DeterministicMath;

/**
 * An electric desalter's field (batch 2026-11-16-solute-reaction-system, WP6 P2): the power its grids draw and the drops
 * the field leaves to settle. The field's current rises with the oil's conductivity, so its power rises with temperature:
 * {@link #AREA_POWER} per m² of plan area at {@link #REFERENCE}, doubling every {@link #DOUBLING}. Gas in the vessel rises to
 * its top and leaves there with the oil, so liquid stands between the grids whatever the crude brings (owner, 2026-12-23;
 * before, any gas shorted them).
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

    /**
     * The field's drops merge by collisions: the time between two collisions goes as the oil's viscosity to
     * {@link #COALESCENCE_EXPONENT} and does not depend on the drop's size (Ramirez-Argaez, Abreu-Lopez, Gracia-Fadrique and
     * Dutta, Processes 9 (2021) 1226, eq. 28, CC BY; after Bresciani et al., Chem. Eng. Technol. 33 (2010) 237). Each
     * doubling of a drop's volume takes a time in that proportion, so over the vessel's fixed residence time
     * {@code ln(d / D0)} goes as the viscosity to minus the exponent: {@code d = D0 exp(G (MU_REF / mu)^0.968)}, clamped to
     * the drop without a field below and {@link Separation#FIELD}'s above.
     */
    public static final double COALESCENCE_EXPONENT = .968;
    /** The drop the mixing valve leaves, m (50 µm). */
    public static final double MIXED_DROP = 5e-5;
    /**
     * The oil's carrier viscosity at the design point, Pa s: the medium crude at 120 °C with 5 % wash, 1.441 to 1.463 mPa s
     * over a running desalter's intervals, rounded up. There and below, the drop is {@link Separation#FIELD}'s.
     */
    public static final double DESIGN_VISCOSITY = 1.47e-3;
    /** {@code ln(FIELD / MIXED_DROP)}: the growth that brings the mixed drop to the full one at {@link #DESIGN_VISCOSITY}. */
    public static final double GROWTH = DeterministicMath.log(Separation.FIELD.water() / MIXED_DROP);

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

    /** Whether a desalter in {@code committed} state holds a field: liquid between its grids. */
    public static boolean holds(FluidThermodynamics.State committed) {
        return committed != null && committed.volume() > 0 && (FluidThermodynamics.holdsPhase(committed, FluidThermodynamics.OIL) || FluidThermodynamics.holdsPhase(committed, FluidThermodynamics.AQUEOUS));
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
     * {@code waterOutflow}, m³/s; the drops {@link #field} at the oil's carrier viscosity where {@code field} holds, else
     * {@link Separation#NO_FIELD}. Positive infinity where {@code held} lacks a liquid.
     */
    public static double[] numbers(FluidThermodynamics model,FluidThermodynamics.State held,VesselGeometry geometry,boolean field,double oilOutflow,double waterOutflow,double[] particles) {
        if(held==null||!FluidThermodynamics.holdsPhase(held,FluidThermodynamics.OIL)||!FluidThermodynamics.holdsPhase(held,FluidThermodynamics.AQUEOUS))
            return new double[]{Double.POSITIVE_INFINITY,Double.POSITIVE_INFINITY};
        var scratch=new com.wormzjl.icheme.science.fluid.transport.MixtureViscosity.Workspace();
        double capacity=geometry.capacity(),water=WATER_LAYER*capacity;
        double oilViscosity=model.phaseCarrierViscosity(held,FluidThermodynamics.OIL,scratch,particles);
        var oil=new Separation.Layer(capacity-water,PortStreams.phaseDensity(model,held,FluidThermodynamics.OIL),oilViscosity,oilOutflow,oilOutflow);
        var aqueous=new Separation.Layer(water,PortStreams.phaseDensity(model,held,FluidThermodynamics.AQUEOUS),model.phaseCarrierViscosity(held,FluidThermodynamics.AQUEOUS,scratch,particles),waterOutflow,waterOutflow);
        return Separation.numbers(geometry,field?field(oilViscosity):Separation.NO_FIELD,oil,aqueous);
    }

    /**
     * A node's drops (the salt law's reader, WP6 P3): {@link Separation#DROPS} where it is no desalter ({@code desalter}
     * false), {@link #field} at {@code oilViscosity} (the committed state's oil carrier viscosity, Pa s) where its store is
     * powered and its committed state holds the field, else {@link Separation#NO_FIELD}. Pure.
     */
    public static Separation.Drops drops(boolean desalter, boolean powered, FluidThermodynamics.State committed, double oilViscosity) {
        if (!desalter) return Separation.DROPS;
        return powered && holds(committed) ? field(oilViscosity) : Separation.NO_FIELD;
    }

    /**
     * The field's drops at the oil's carrier viscosity {@code oilViscosity}, Pa s: the water drop and the brine drop are the
     * one drop {@code d = MIXED_DROP exp(GROWTH (DESIGN_VISCOSITY / mu)^COALESCENCE_EXPONENT)}, at least
     * {@link Separation#NO_FIELD}'s and at most {@link Separation#FIELD}'s; the oil drop is {@link Separation#FIELD}'s.
     * 0.21 mm at 4.07 mPa s, 1.02 mm at 1.86 mPa s, the full 2.2 mm at the design viscosity and below, the 0.1 mm floor
     * from 8.49 mPa s. A viscosity that is
     * not finite or not above 0 gives no number to scale by: {@link Separation#FIELD}.
     */
    public static Separation.Drops field(double oilViscosity) {
        if (!(oilViscosity > 0) || !Double.isFinite(oilViscosity)) return Separation.FIELD;
        double d = MIXED_DROP * DeterministicMath.exp(GROWTH * DeterministicMath.pow(DESIGN_VISCOSITY / oilViscosity, COALESCENCE_EXPONENT));
        if (d >= Separation.FIELD.water()) return Separation.FIELD;
        d = Math.max(Separation.NO_FIELD.water(), d);
        return new Separation.Drops(d, Separation.FIELD.oil(), d);
    }
}
