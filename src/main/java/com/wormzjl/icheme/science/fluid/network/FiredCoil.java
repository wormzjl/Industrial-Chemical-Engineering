package com.wormzjl.icheme.science.fluid.network;

/**
 * A fired heater's radiant coil (batch 2026-10-27-heat-exchanger-design, plan section 4, owner Q11): its burners heat the
 * stream towards the set temperature {@code setTemperature} (K), at most at its {@code duty} (W; 0 with the burners out)
 * times its {@code limit}. The heat is β · |ṁ| · (h_set − h_in), h_set the donor curve's enthalpy at the set temperature
 * ({@link HeatCurve#enthalpyAt}, the vapour end of a plateau): linear in the flow, zero at no flow, and while β is 1 it never
 * carries the outlet past the set point. β, the {@code firing} share, is a slice input that {@link #planned} sets for a step
 * from its start: 1 while the duty covers the demand, the duty over the demand when it does not (the coil fires at its
 * maximum and the outlet stays below the set point), 0 for a stream that arrives at or above the set point. The flue gas it
 * leaves then crosses the heater's convection coil ({@link ConvectionCoil}, the owner's test of 2026-10-28), which reads
 * this coil's heat.
 *
 * <p>The heat comes from the burners' fuel (batch 2026-11-09-furnace-fuel-power, {@link Burners}): {@code limit}, a slice
 * input from 0 to 1, is the share of the design duty that the fuel and the combustion-air fans allow: 0 with the fans
 * unpowered or no fuel, 1 while the burners deliver the fuel asked for (the receiver covers a slice's rise), and
 * {@link Burners#limit} of the fired heat over the duty when the fuel is short or has not arrived yet.
 * The fuel's heat is booked by the burners, the coil's own as its {@code HEAT} boundary.</p>
 *
 * <p>{@code reaction} (batch 2026-11-16-solute-reaction-system, T3 stage 2, the owner's S2), a slice input: the reaction heat
 * of a hot coil's cracking, J per kg passing, of either sign, the same value its pipe's reaction heat holds
 * ({@link PassiveNetwork.Pipe#reactionHeat}). The demand counts it: the heat is β · |ṁ| · (h_set − h_in − q), so with β at 1 the
 * outlet holds its set point while the stream cracks, and the duty caps the sum. 0 for a coil that cracks nothing (or
 * cracks in its warm form, whose heat its receiving vessel takes). Below 0 the cracking takes heat, as it does in an oil. Above 0
 * the light compounds' steps run back and give some: in a recycle of hydrogen at 145 bar and 460 °C a trace of an olefin takes hydrogen
 * up, and once no oil brings more to crack that is all that is left. The coil then fires that much less, and never below nothing.</p>
 *
 * <p>The local solve (batch 2026-11-23-drum-island-hold, P2): in a step, h_set is read at the pressure the coil's outlet has
 * in that step, an unknown of the step, on a parabola in that pressure sampled with the curve
 * ({@code PassiveStepSolver.setParabola}; a flashing stream at a fixed enthalpy moves 0.025 to 0.035 K per kPa), and where
 * the coil delivers into a junction it also takes the heat that puts that fitting's contents on the set point within the
 * step ({@link #heat(HeatCurve,double,double,double,double,double,double,double)}): the outlet's reading is on the set point
 * whatever its pressure does and whatever its buffer holds, while the bound and the duty allow it.</p>
 *
 * <p>A set point on a plateau (HEAT_CONTROL_PLAN.md section 9): where the stream's curves hold a plateau whose saturation
 * temperature over the pressures sampled brackets the set point, h_set is a {@link SetPointRamp}'s: a coil set exactly on a pure
 * stream's saturation temperature boils half of it, one set {@link SetPointRamp#BAND} above boils all of it, and its own
 * boiling settles its outlet's pressure where saturation meets the set point. Elsewhere, and on every stream without a plateau
 * (a crude), the parabola.</p>
 *
 * @param partner the convection coil's connection id, 0 for none: the coil whose flue gas this one's heat sets
 */
public record FiredCoil(double setTemperature,double duty,double firing,long partner,double limit,double reaction) implements HeatLaw {
    public FiredCoil {
        if(!(setTemperature>0)||!Double.isFinite(setTemperature)||!(duty>=0)||!Double.isFinite(duty)||!(firing>=0&&firing<=1)||!(limit>=0&&limit<=1)||!Double.isFinite(reaction))
            throw new IllegalArgumentException("Invalid fired coil");
    }
    /** A coil whose stream cracks nothing on it. */
    public FiredCoil(double setTemperature,double duty,double firing,long partner,double limit){this(setTemperature,duty,firing,partner,limit,0);}
    /** A coil whose burners have all the fuel and air they ask for. */
    public FiredCoil(double setTemperature,double duty,double firing,long partner){this(setTemperature,duty,firing,partner,1);}
    /** The facts that shape the coil's equations, without its firing share and limit. */
    public record Shape(double setTemperature,double duty,long partner) {}
    @Override public Shape shape(){return new Shape(setTemperature,duty,partner);}
    @Override public double coldest(){return setTemperature;}
    @Override public double hottest(){return setTemperature;}
    @Override public HeatCurve.Films films(){return HeatCurve.Films.DEFAULT;}
    @Override public double heat(HeatCurve curve,double inlet,double massFlow) {
        double mass=Math.abs(massFlow);
        if(mass==0||firing==0)return 0;
        // Burners never cool a stream: one that arrives above the set point takes none (WP4).
        return firing*Math.max(0,mass*(curve.enthalpyAt(setTemperature)-inlet-reaction));
    }
    /**
     * The heat in the step's own state (batch 2026-11-23-drum-island-hold, P2): the set enthalpy read at the outlet's
     * pressure, {@code h_set(P) = h_set(P0) + slope (P − P0) + curvature (P − P0)²} ({@code pressureMove} = P − P0), and,
     * where the coil delivers into a fitting ({@code holdRate} > 0: m_J/dt times the coil's share of what the fitting
     * receives), the heat that puts the fitting's contents on the set point within the step, {@code fit = holdRate (h_set(P) −
     * held)}, at most the stream's own rise either way and at most {@code headroom} (W) of heat: β · max(0, |ṁ| rise +
     * clamp(fit, −|ṁ| rise, min(|ṁ| rise, headroom))), rise = h_set(P) − h_in − q. {@code headroom} is what the duty left
     * over the stream's own demand as the step was planned ({@link #headroom}), so the heat stays within the duty but for
     * the stream's own change inside the step. Without a fitting the heat is {@link #heat(HeatCurve,double,double)}'s on h_set(P).
     */
    @Override public double heat(HeatCurve curve,double inlet,double massFlow,double slope,double curvature,double pressureMove,double holdRate,double held,double headroom) {
        return heat(curve,inlet,massFlow,slope,curvature,pressureMove,holdRate,held,headroom,null);
    }
    /** That heat with the set point on a plateau's ramp where {@code ramp} is not null (section 9; {@link #setEnthalpy(HeatCurve,double,double,double,SetPointRamp)}). */
    @Override public double heat(HeatCurve curve,double inlet,double massFlow,double slope,double curvature,double pressureMove,double holdRate,double held,double headroom,SetPointRamp ramp) {
        double mass=Math.abs(massFlow);
        if(mass==0||firing==0)return 0;
        double set=setEnthalpy(curve,slope,curvature,pressureMove,ramp),rise=set-inlet-reaction;
        double bound=Math.max(0,mass*rise);
        if(holdRate==0)return firing*bound;
        return firing*Math.max(0,mass*rise+Math.clamp(holdRate*(set-held),-bound,Math.min(bound,Math.max(0,headroom))));
    }
    /** The set enthalpy, J/kg, {@code pressureMove} Pa off the curve's pressure on the parabola {@code slope}, {@code curvature}. */
    double setEnthalpy(HeatCurve curve,double slope,double curvature,double pressureMove) {
        return setEnthalpy(curve,slope,curvature,pressureMove,null);
    }
    /**
     * The set enthalpy on a plateau's ramp where {@code ramp} is not null (HEAT_CONTROL_PLAN.md section 9): a stream boiling at
     * the set temperature is boiled in part, half of it where its saturation temperature at the outlet's pressure equals the
     * set point and all of it {@link SetPointRamp#BAND} below, so the coil's own boiling settles its pressure where saturation
     * meets the set point; elsewhere P2's parabola.
     */
    double setEnthalpy(HeatCurve curve,double slope,double curvature,double pressureMove,@org.jetbrains.annotations.Nullable SetPointRamp ramp) {
        if(ramp!=null)return ramp.enthalpy(setTemperature,pressureMove);
        double set=curve.enthalpyAt(setTemperature);
        return slope==0&&curvature==0?set:set+slope*pressureMove+curvature*pressureMove*pressureMove;
    }
    @Override public boolean setPoint(){return true;}
    @Override public double setPointTemperature(){return setTemperature;}
    public FiredCoil withFiring(double value){return new FiredCoil(setTemperature,duty,value,partner,limit,reaction);}
    public FiredCoil withLimit(double value){return new FiredCoil(setTemperature,duty,firing,partner,value,reaction);}
    /** This coil with the reaction heat {@code value} J/kg (T3 stage 2), of either sign. */
    public FiredCoil withReaction(double value){double q=value==0?0:value;return Double.compare(q,reaction)==0?this:new FiredCoil(setTemperature,duty,firing,partner,limit,q);}
    /** The most heat the coil may take now, W: its duty at its limit. */
    public double available(){return duty*limit;}
    /** This coil with the firing share for a step that starts drawing {@code massFlow} (kg/s) at {@code inlet} (J/kg) on {@code curve}. */
    public FiredCoil planned(HeatCurve curve,double inlet,double massFlow) {
        double rise=curve.enthalpyAt(setTemperature)-inlet-reaction,cap=available();
        if(!(rise>0)||cap==0)return withFiring(0);
        double demand=Math.abs(massFlow)*rise;
        return withFiring(demand<=cap?1:cap/demand);
    }
    /** This coil with the firing share for a step whose stream's curve is not known: full firing where its burners allow any
     * heat, none at limit 0 (batch 2026-11-27-port-lines-and-desalter-unit, WP4). */
    public FiredCoil unplanned(){return withFiring(available()>0?1:0);}
    /**
     * What the duty leaves over the stream's own demand for a step that starts drawing {@code massFlow} at {@code inlet} on
     * {@code curve}, W (P2): {@code max(0, available − |ṁ0| rise0)}, at the step's start flow and pressure; 0 for a coil the
     * duty limits, whose fitting's heat can then only take heat away. The bound of the fitting's heat in
     * {@link #heat(HeatCurve,double,double,double,double,double,double,double,double)}.
     */
    public double headroom(HeatCurve curve,double inlet,double massFlow) {
        return Math.max(0,available()-Math.abs(massFlow)*(curve.enthalpyAt(setTemperature)-inlet-reaction));
    }
}
