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
        return heat(curve,inlet,massFlow);
    }
    /** The coldest and hottest temperatures the stream may approach, K: the donor's curve spans them, 10 K beyond. */
    double coldest();
    double hottest();
    /** The films the donor's curve carries. */
    HeatCurve.Films films();
    /** The facts that shape the law's equations, without its slice inputs: part of the connection's identity. */
    Record shape();
}
