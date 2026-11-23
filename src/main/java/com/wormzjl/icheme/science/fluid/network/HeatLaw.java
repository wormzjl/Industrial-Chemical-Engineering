package com.wormzjl.icheme.science.fluid.network;

/**
 * How a connection exchanges heat (batch 2026-10-27-heat-exchanger-design): through a wall an exchanger's other side makes
 * ({@link HeatSide}), against an air cooler's air ({@link AirCooled}), from a fired heater's burners ({@link FiredCoil}) or from
 * the flue gas they leave ({@link ConvectionCoil}). Its heat is a
 * pure function of the connection's flow and the donor's specific enthalpy for a step, on the donor's {@link HeatCurve}:
 * no unknown, no mode, exactly zero at no flow. Facts shape its equations ({@link #shape}); slice inputs are fixed for a
 * step by whoever plans it.
 */
public sealed interface HeatLaw permits HeatSide, AirCooled, FiredCoil, ConvectionCoil, ExhaustCoil {
    /**
     * The heat (W) the stream takes up in passing, positive when it is heated, drawn at specific enthalpy {@code inlet}
     * (J/kg) on {@code curve} at {@code massFlow} (kg/s; its sign picks the direction).
     */
    double heat(HeatCurve curve,double inlet,double massFlow);
    /**
     * The heat (W) in a step whose receiving end stands {@code pressureMove} (Pa) off the pressure {@code curve} was sampled
     * at (batch 2026-11-23-drum-island-hold, P2): a law whose target is read at its outlet's pressure moves it by
     * {@code slope} (J/kg per Pa) and {@code curvature} (J/kg per Pa²) along that pressure. {@code holdRate} (kg/s) and
     * {@code held} (J/kg) are the receiving fitting's buffer over the step, at this stream's share of what the fitting
     * receives, and its specific enthalpy as the step starts, 0 and 0 where the law takes no heat for its fitting;
     * {@code headroom} (W) the most heat the law may take for its fitting. Every law but a {@link FiredCoil} reads
     * {@link #heat(HeatCurve,double,double)}.
     */
    default double heat(HeatCurve curve,double inlet,double massFlow,double slope,double curvature,double pressureMove,double holdRate,double held,double headroom) {
        return heat(curve,inlet,massFlow,slope,curvature,pressureMove,holdRate,held,headroom,null);
    }
    /**
     * That heat with the set point's {@code ramp} where the stream's curves hold a plateau about the set temperature
     * ({@link SetPointRamp}, HEAT_CONTROL_PLAN.md section 9 of batch 2026-11-23-drum-island-hold), null elsewhere: the target
     * enthalpy is then the ramp's at the outlet's pressure in the step, not the parabola's.
     */
    default double heat(HeatCurve curve,double inlet,double massFlow,double slope,double curvature,double pressureMove,double holdRate,double held,double headroom,@org.jetbrains.annotations.Nullable SetPointRamp ramp) {
        return heat(curve,inlet,massFlow);
    }
    /**
     * Whether the law holds a set point read in the step's own state (section 9; P2 for a fired coil): the step hands it the
     * outlet's pressure, its fitting and the inflow ({@link StepEquations#sideHeat}). A fired coil and an air cooler whose
     * controller holds an outlet temperature.
     */
    default boolean setPoint(){return false;}
    /** The set point's temperature, K, for a law with one ({@link #setPoint}); NaN otherwise. */
    default double setPointTemperature(){return Double.NaN;}
    /** Whether the law's set point cools its stream: on a single-phase curve's plateau end it names the liquid's. */
    default boolean cools(){return false;}
    /** The coldest and hottest temperatures the stream may approach, K: the donor's curve spans them, 10 K beyond. */
    double coldest();
    double hottest();
    /** The films the donor's curve carries. */
    HeatCurve.Films films();
    /** The facts that shape the law's equations, without its slice inputs: part of the connection's identity. */
    Record shape();
}
