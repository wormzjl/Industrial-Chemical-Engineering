package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.math.DeterministicMath;

/**
 * A set point on a plateau (batch 2026-11-23-drum-island-hold, HEAT_CONTROL_PLAN.md section 9, owner: "A: solve in the
 * step"): the enthalpy a stream stands at at a temperature, read at the pressure the step has, for a pure or narrow-boiling
 * stream whose curve holds a plateau ({@link HeatCurve#plateau}). On a flat plateau a temperature names no enthalpy: any part
 * condensed or boiled stands at the saturation temperature, which follows the pressure. So within {@link #BAND} of saturation
 * the target is a part condensed, a ramp between the liquid's and the vapour's enthalpy at the target temperature, and
 * outside the band the liquid's or the vapour's own:
 * {@code h(T, P) = h_liquid(T, P) + (h_vapour(T, P) − h_liquid(T, P)) ramp(T − T_sat(P))}, {@code ramp(s) = clamp((s + BAND) / (2 BAND), 0, 1)},
 * {@code h_liquid(T, P) = h_l,sat(P) + c_l (T − T_sat(P))} and the vapour's the same with its own end and slope.
 *
 * <p>The saturation line is not straight in P: steam's T_sat moves 20 K from 190 to 380 kPa and 20 K from 95 to 190. Its near
 * straight form is Clausius-Clapeyron's, 1/T_sat linear in ln P (owner, 2026-11-23: "it's not linear"). So 1/T_sat and the
 * plateau's two saturated end enthalpies are each a quadratic in {@code x = ln(P/P0)} through three samples of the plateau,
 * at P0 and at {@code P0 / PLATEAU_SPAN} and {@code P0 PLATEAU_SPAN} ({@link #fit}). A side that settles on the ramp ends
 * with its saturation temperature within the band of its target. The same function for a cooled side (an air cooler, which
 * named the liquid end there before) and a heated one (a fired coil, the vapour end).</p>
 *
 * @param pressure     P0, Pa: the pressure the stream's curve was sampled at
 * @param below        the lower sample's pressure, Pa (the fit's span; P0 / {@link #PLATEAU_SPAN} inside the numerical box)
 * @param above        the upper sample's pressure, Pa
 * @param inverse      1/T_sat against x = ln(P/P0), 1/K
 * @param liquid       the saturated liquid's enthalpy against x, J/kg
 * @param liquidSlope  the liquid's dh/dT below the plateau at P0, J/kg per K
 * @param vapour       the saturated vapour's enthalpy against x, J/kg
 * @param vapourSlope  the vapour's dh/dT above the plateau at P0, J/kg per K
 */
public record SetPointRamp(double pressure,double below,double above,Quadratic inverse,Quadratic liquid,double liquidSlope,
                           Quadratic vapour,double vapourSlope) {
    /** The ramp's half width, K (owner decision E4 of HEAT_CONTROL_PLAN.md): inside it a temperature target is a part condensed. */
    public static final double BAND=.25;
    /** The factor the fit's samples stand off P0 at, each way (owner, 2026-11-23). */
    public static final double PLATEAU_SPAN=2;
    /** {@code y(x) = value + slope x + curvature x²}. */
    public record Quadratic(double value,double slope,double curvature) {
        public double at(double x){return value+x*(slope+x*curvature);}
        /** Through {@code (x1, y1)}, {@code (0, y0)} and {@code (x2, y2)}, {@code x1 < 0 < x2}. */
        static Quadratic through(double x1,double y1,double y0,double x2,double y2) {
            double r1=(y1-y0)/x1,r2=(y2-y0)/x2,c=(r1-r2)/(x1-x2);
            return new Quadratic(y0,r1-c*x1,c);
        }
    }
    public SetPointRamp {
        if(!(pressure>0)||!(below>0)||!(below<pressure)||!(above>pressure)||!Double.isFinite(above)||inverse==null||liquid==null||vapour==null
                ||!Double.isFinite(inverse.value()+inverse.slope()+inverse.curvature()+liquid.value()+liquid.slope()+liquid.curvature()
                +vapour.value()+vapour.slope()+vapour.curvature()+liquidSlope+vapourSlope)
                ||!(inverse.value()>0)||!(liquidSlope>0)||!(vapourSlope>0)||!(vapour.value()>liquid.value()))throw new IllegalArgumentException("Invalid set point ramp");
    }
    /**
     * The ramp through three plateaus ({@link HeatCurve#plateau}) of one stream: {@code centre} at P0, {@code low} at
     * {@code below} and {@code high} at {@code above} Pa. Each plateau's temperature is its saturation temperature and its
     * ends are carried to it along their own slopes; the slopes beside the plateau are P0's.
     */
    public static SetPointRamp fit(double pressure,double[] centre,double below,double[] low,double above,double[] high) {
        double x1=DeterministicMath.log(below/pressure),x2=DeterministicMath.log(above/pressure);
        return new SetPointRamp(pressure,below,above,
                Quadratic.through(x1,1/low[0],1/centre[0],x2,1/high[0]),
                Quadratic.through(x1,saturatedLiquid(low),saturatedLiquid(centre),x2,saturatedLiquid(high)),centre[3],
                Quadratic.through(x1,saturatedVapour(low),saturatedVapour(centre),x2,saturatedVapour(high)),centre[6]);
    }
    /** A plateau's liquid end carried to its temperature, J/kg. */
    public static double saturatedLiquid(double[] plateau){return plateau[2]+plateau[3]*(plateau[0]-plateau[1]);}
    /** A plateau's vapour end carried to its temperature, J/kg. */
    public static double saturatedVapour(double[] plateau){return plateau[5]+plateau[6]*(plateau[0]-plateau[4]);}
    /** x = ln(P/P0) {@code pressureMove} Pa off P0; a move to no pressure takes the lowest the box holds. */
    private double logPressure(double pressureMove) {
        return DeterministicMath.log1p(Math.max(pressureMove/pressure,com.wormzjl.icheme.science.thermo.NumericalBox.MINIMUM_PRESSURE/pressure-1));
    }
    /** The saturation temperature {@code pressureMove} Pa off P0, K. */
    public double saturationAt(double pressureMove){return 1/inverse.at(logPressure(pressureMove));}
    /** The saturated liquid's enthalpy {@code pressureMove} Pa off P0, J/kg. */
    public double saturatedLiquidAt(double pressureMove){return liquid.at(logPressure(pressureMove));}
    /** The saturated vapour's enthalpy {@code pressureMove} Pa off P0, J/kg. */
    public double saturatedVapourAt(double pressureMove){return vapour.at(logPressure(pressureMove));}
    /** The share of the plateau the target names {@code pressureMove} Pa off P0: 0 all liquid, 1 all vapour. */
    public double share(double target,double pressureMove){return Math.clamp((target-saturationAt(pressureMove)+BAND)/(2*BAND),0,1);}
    /** The temperature of a stream at {@code enthalpy} J/kg {@code pressureMove} Pa off P0, K: the saturation temperature
     * there between the plateau's ends, the liquid's or the vapour's along their slopes beyond them. */
    public double temperatureAt(double enthalpy,double pressureMove) {
        double x=logPressure(pressureMove),saturated=1/inverse.at(x),wet=liquid.at(x),dry=vapour.at(x);
        if(enthalpy<wet)return saturated-(wet-enthalpy)/liquidSlope;
        if(enthalpy>dry)return saturated+(enthalpy-dry)/vapourSlope;
        return saturated;
    }
    /** The enthalpy at {@code target} K {@code pressureMove} Pa off P0, J/kg. */
    public double enthalpy(double target,double pressureMove) {
        double x=logPressure(pressureMove),saturated=1/inverse.at(x);
        double wet=liquid.at(x)+liquidSlope*(target-saturated),dry=vapour.at(x)+vapourSlope*(target-saturated);
        return wet+(dry-wet)*Math.clamp((target-saturated+BAND)/(2*BAND),0,1);
    }
}
