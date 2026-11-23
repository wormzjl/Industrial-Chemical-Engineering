package com.wormzjl.icheme.science.fluid.network;

import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * An air cooler's process side (batch 2026-10-27-heat-exchanger-design, plan section 4, W5; its own law since W4): the
 * stream passes {@code area} m² of bare tube against air at a constant temperature, every tube row meeting fresh air, under
 * the effective films the {@code air} gives at the {@code draught}, the air through the bank as a share of full fans' air.
 * The louvers and the fans are its actuator, one effort (the owner's test, 2026-10-28: "AC should be able to adjust its duty
 * to match target T as well as furnace"): 0 with the louvers shut (no air, no heat), {@link Air#natural} with the louvers
 * open and the fans still, 1 at full fans. Without a controller, or in manual, the player sets the fans and the louvers
 * stand open ({@link Air#draught}); a controller plans the effort for each step ({@link #planned}), as a fired coil's firing
 * is. Its heat is one exact march against the flat air temperature: no unknown, zero at no flow. A controller on an outlet
 * temperature (batch 2026-11-23-drum-island-hold, HEAT_CONTROL_PLAN.md section 9) holds it in the step instead, on the form of
 * the fired coil's P2: the cooling the target wants at the step's own flow, inlet and outlet pressure, between the louvers
 * shut and the most air ({@link #heat(HeatCurve,double,double,double,double,double,double,double,double,SetPointRamp)}), the
 * air share read back from the booked heat after the step ({@link #readBack}), within its deadband of the standing one
 * ({@link #readsAs}); the plan forecasts it ({@link #planned}) only for the first step under a new control.
 *
 * @param limit why the planned effort stands where it does ({@link HeatControl.Limit#NONE} unplanned)
 * @param fanLimit the most of full speed the fans may turn at this slice (batch 2026-11-03-rotating-machinery W5: 0 when
 *                 the cooler's electric store runs empty, 1 otherwise): a dispatch input ({@link ShaftPlan}), not a fact; the
 *                 louvers stay open, so the air falls to natural draught, and a controller short of its target reports it
 * @param conductance the bank's UA as the step's plan read it ({@link #conductance(HeatCurve,double,double)}, decision D16 of
 *                    batch 2026-11-16-fouling-corrosion), null where none was planned: a reading for the heat page, not an
 *                    input to the side's equations, so it takes no part in {@link #equals}
 */
public record AirCooled(double area,Air air,double draught,@Nullable HeatControl control,HeatControl.Limit limit,double fanLimit,@Nullable ExchangerRelay.Conductance conductance) implements HeatLaw {
    /**
     * The air of an air cooler's bank, per m² of its bundle face: at {@code temperature} K, over {@code barePerFace} m² of
     * bare tube; at full fans the air's film on the fins ({@code film}, W/K) and its heat capacity rate ({@code capacity},
     * W/K); natural draught moves the share {@code natural} of full air. {@code process} are the films inside the tubes
     * ({@link HeatCurve.Films#DEFAULT} for a clean bundle; batch 2026-11-16-fouling-corrosion: behind its deposit,
     * {@link #fouled}).
     */
    public record Air(double temperature,double barePerFace,double film,double capacity,double natural,HeatCurve.Films process) {
        public Air(double temperature,double barePerFace,double film,double capacity,double natural){this(temperature,barePerFace,film,capacity,natural,HeatCurve.Films.DEFAULT);}
        public Air {
            Objects.requireNonNull(process);
            if(process.outer()!=null)throw new IllegalArgumentException("An air cooler's process films have no outer side");
            if(!(temperature>0)||!(barePerFace>0)||!(film>0)||!(capacity>0)||!(natural>0&&natural<1)||!Double.isFinite(temperature+barePerFace+film+capacity))
                throw new IllegalArgumentException("Invalid air side");
        }
        /** This air against tubes fouled by a deposit of {@code rf} m²K/W inside ({@link HeatCurve.Films#fouled}); itself at 0. */
        public Air fouled(double rf){var films=process.fouled(rf);return films==process?this:new Air(temperature,barePerFace,film,capacity,natural,films);}
        /** The air with the louvers open and the fans at {@code fans} of full speed, a share of full air: natural draught at 0. */
        public double draught(double fans) {
            if(!(fans>=0&&fans<=1))throw new IllegalArgumentException("Invalid fan share "+fans);
            return natural+(1-natural)*fans;
        }
        /**
         * The films on the bare tube, per phase, with {@code draught} of full air through the bank (plan section 4): the
         * stream sees the air through UA_eff = C (1 − e^(−UA/C)) per m² of face, with UA the process film
         * ({@link #process}) on the bare tube in series with the air's film on the fins, and C the air's
         * capacity rate; the air's film and capacity scale with its flow. Shut louvers leave the films' limit at no air,
         * which is zero: they are kept just above it, as a curve's films are positive, and move no heat a march can see.
         * The films returned are the {@link #process} films with this air as their {@link HeatCurve.Films.Outer}, so a
         * liquid film's resistance (decisions D13 and D15 of batch 2026-11-16-fouling-corrosion) lies inside the tubes; the wall's
         * effective films are {@link HeatCurve.Films#wallLiquid} and its siblings.
         */
        public HeatCurve.Films films(double draught) {
            if(!(draught>=0&&draught<=1))throw new IllegalArgumentException("Invalid air share "+draught);
            double share=Math.max(draught,SHUT),air=film*share,rate=capacity*share;
            return process.withOuter(new HeatCurve.Films.Outer(barePerFace,air,rate));
        }
    }
    /** The air share the films take for shut louvers: a curve's films are positive. */
    private static final double SHUT=1e-12;
    public AirCooled(double area,Air air,double draught,@Nullable HeatControl control,HeatControl.Limit limit){this(area,air,draught,control,limit,1);}
    public AirCooled(double area,Air air,double draught,@Nullable HeatControl control,HeatControl.Limit limit,double fanLimit){this(area,air,draught,control,limit,fanLimit,null);}
    public AirCooled {
        Objects.requireNonNull(air);Objects.requireNonNull(limit);
        if(!(area>0)||!Double.isFinite(area)||!(draught>=0&&draught<=1)||!(fanLimit>=0&&fanLimit<=1))throw new IllegalArgumentException("Invalid air cooler side");
    }
    /** The air share the bank moves: its draught, at most what fans at {@link #fanLimit} with the louvers open give. */
    public double airShare(){return Math.min(draught,air.draught(fanLimit));}
    /** The facts that shape the side's equations, without its actuator. */
    public record Shape(double area,Air air,HeatControl control) {}
    @Override public Shape shape(){return new Shape(area,air,control);}
    @Override public double coldest(){return air.temperature();}
    @Override public double hottest(){return air.temperature();}
    @Override public HeatCurve.Films films(){return air.films(airShare());}
    @Override public double heat(HeatCurve curve,double inlet,double massFlow) {
        double mass=Math.abs(massFlow);
        if(mass==0||airShare()==0)return 0;
        return mass*(curve.march(inlet,mass,area,air.temperature())-inlet);
    }
    /** A controller on an outlet temperature holds its set point in the step (HEAT_CONTROL_PLAN.md section 9). */
    @Override public boolean setPoint(){return control!=null&&control.target()==HeatControl.Target.OUTLET_TEMPERATURE;}
    @Override public double setPointTemperature(){return setPoint()?control.value():Double.NaN;}
    @Override public boolean cools(){return true;}
    /** The most air the bank may take, a share of full air: fans at {@link #fanLimit} with the louvers open. */
    private double most(){return air.draught(fanLimit);}
    /** The cooling (W, positive) of a stream at {@code mass} kg/s from {@code inlet} on {@code curve} with {@code share} of full air: one march on the curve re-filmed without a flash. */
    private double cooling(HeatCurve curve,double inlet,double mass,double share) {
        return share==0?0:mass*(inlet-curve.withFilms(air.films(share)).march(inlet,mass,area,air.temperature()));
    }
    /**
     * The heat in the step's own state for a controller on an outlet temperature (HEAT_CONTROL_PLAN.md section 9; the form of
     * the fired coil's P2): the cooling the controller wants, {@code |q| (h_in − h_set(P))} plus, into a sized fitting, its share
     * of the heat that puts the fitting on the set point, {@code holdRate (held − h_set(P))}, bounded as P2's by the stream's
     * own change either way, then by the low limit read in the same evaluation, then between nothing (the louvers shut) and the
     * law's cooling at the most air the bank may take, at the evaluation's flow and inlet. h_set(P) is the ramp's where
     * {@code ramp} is not null ({@link SetPointRamp}), else {@link HeatCurve#lowestEnthalpyAt} on P2's parabola. The air share
     * that made the booked heat is read back after the step ({@link #readBack}). Every other control reads the planned air.
     */
    @Override public double heat(HeatCurve curve,double inlet,double massFlow,double slope,double curvature,double pressureMove,double holdRate,double held,double headroom,SetPointRamp ramp) {
        if(!setPoint())return heat(curve,inlet,massFlow);
        double mass=Math.abs(massFlow);
        if(mass==0)return 0;
        double set=ramp!=null?ramp.enthalpy(control.value(),pressureMove):curve.lowestEnthalpyAt(control.value())+slope*pressureMove+curvature*pressureMove*pressureMove;
        double own=mass*(inlet-set),wanted=own;
        if(holdRate!=0){double bound=Math.max(0,own);wanted=own+Math.clamp(holdRate*(held-set),-bound,bound);}
        if(control.lowLimit()>0)wanted=Math.min(wanted,Math.max(0,mass*(inlet-curve.lowestEnthalpyAt(control.lowLimit()))));
        if(!(wanted>0))return 0;
        return -Math.min(wanted,cooling(curve,inlet,mass,most()));
    }
    /**
     * This side with the air share that made {@code booked} W of heat (negative: cooled) on a stream at {@code massFlow} kg/s
     * from {@code inlet} on {@code curve} (section 9): the controller's own root search on the re-filmed curve
     * ({@link HeatControl#reach}, as {@link #planned}), once, outside the Newton, with its limit: {@code HIGHEST} where the
     * cooling stood at the most air, {@code LOWEST} at none, {@code LOW_LIMIT} where the low limit bounded it. Itself without a
     * set point or without flow.
     */
    public AirCooled readBack(HeatCurve curve,double inlet,double massFlow,double booked) {
        double mass=Math.abs(massFlow);
        if(!setPoint()||mass==0)return this;
        double most=most(),wanted=-booked,full=cooling(curve,inlet,mass,most);
        if(!(wanted>0))return withDraught(0,HeatControl.Limit.LOWEST);
        if(wanted>=full)return withDraught(most,HeatControl.Limit.HIGHEST);
        var setting=HeatControl.reach(u->{double a=Math.min(u,most);return -cooling(curve,inlet,mass,a);},-1,wanted,-full);
        var why=HeatControl.Limit.NONE;
        if(control.lowLimit()>0){double allowed=mass*(inlet-curve.lowestEnthalpyAt(control.lowLimit()));if(Math.abs(wanted-allowed)<=1e-9*Math.max(1,allowed))why=HeatControl.Limit.LOW_LIMIT;}
        return withDraught(Math.min(setting.effort(),most),why);
    }
    /**
     * Whether this side, read back, reads as {@code standing}: the same but for an air share within
     * {@link PassiveStepSolver#VALVE_DEADBAND} of it, at the same limit: the share is a planned actuator, as a valve's target is
     * (it seeds the step's start), and a settled interval's steps move it by up to 4.5e-4 of itself (rig A of batch
     * 2026-11-23-drum-island-hold: the 1 s step against the 2 s ones).
     */
    public boolean readsAs(AirCooled standing) {
        return equals(standing)||withDraught(standing.draught,limit).equals(standing)
                &&Math.abs(draught-standing.draught)<=PassiveStepSolver.VALVE_DEADBAND*Math.max(draught,standing.draught);
    }
    /** The fans' share of full speed: still until the louvers stand open. */
    public double fans(){return Math.max(0,(airShare()-air.natural())/(1-air.natural()));}
    /** The louvers' opening, 0 shut to 1 open: open once the fans turn. */
    public double louvers(){return Math.min(1,airShare()/air.natural());}
    public AirCooled withDraught(double value,HeatControl.Limit why){return new AirCooled(area,air,value,control,why,fanLimit,conductance);}
    /** This side with its fans held at most at {@code value} of full speed (W5's dispatch input). */
    public AirCooled withFanLimit(double value){return value==fanLimit?this:new AirCooled(area,air,draught,control,limit,value,conductance);}
    /** This side with the bank's UA as planned, {@code value} (null for none). */
    public AirCooled withConductance(@Nullable ExchangerRelay.Conductance value){return value==conductance?this:new AirCooled(area,air,draught,control,limit,fanLimit,value);}
    /** The pieces of the bank's surface its UA is summed over ({@link #conductance(HeatCurve,double,double)}). */
    public static final int PIECES=8;
    /**
     * The bank's UA, W/K, for a stream drawing {@code massFlow} (kg/s) at {@code inlet} (J/kg) on {@code curve}, a sampled
     * curve of its stream (decision D16 of batch 2026-11-16-fouling-corrosion): the films its march uses, the process film
     * inside the tubes in series with the air at the bank's air share ({@link #films}, {@link HeatCurve.Films.Outer}), summed
     * over {@link #PIECES} equal pieces of its surface, each at the film of the mean of the specific enthalpies the stream
     * enters and leaves it with; its clean UA the same with the clean process films ({@link HeatCurve.Films#clean}). No
     * flash: the curve is re-filmed. Null without flow.
     */
    public @Nullable ExchangerRelay.Conductance conductance(HeatCurve curve,double inlet,double massFlow) {
        double mass=Math.abs(massFlow);if(mass==0)return null;
        var films=films();
        return new ExchangerRelay.Conductance(bank(curve.withFilms(films),inlet,mass),bank(curve.withFilms(films.clean()),inlet,mass));
    }
    private double bank(HeatCurve curve,double inlet,double mass) {
        double piece=area/PIECES,h=inlet,ua=0;
        for(int k=0;k<PIECES;k++){double out=curve.march(h,mass,piece,air.temperature());ua+=piece*curve.filmAt((h+out)/2);h=out;}
        return ua;
    }
    @Override public boolean equals(Object other) {
        return other instanceof AirCooled c&&Double.compare(area,c.area)==0&&air.equals(c.air)&&Double.compare(draught,c.draught)==0&&java.util.Objects.equals(control,c.control)
                &&limit==c.limit&&Double.compare(fanLimit,c.fanLimit)==0;
    }
    @Override public int hashCode(){return Objects.hash(area,air,draught,control,limit,fanLimit);}
    /**
     * This side with its louvers and fans planned for a step that starts drawing {@code massFlow} (kg/s) at {@code inlet}
     * (J/kg) on {@code curve}, a sampled curve with this side's films ({@link HeatControl#setting}: each trial share re-films
     * the curve without a flash). In manual the player's fans hold with the louvers open. Itself without a controller.
     */
    public AirCooled planned(HeatCurve curve,double inlet,double massFlow) {
        if(control==null)return this;
        double mass=Math.abs(massFlow);
        // Fans without power (W5) cap the effort at the louvers' natural draught: a target past it stands at its highest.
        double most=air.draught(fanLimit);
        var setting=control.setting(u->{double a=Math.min(u,most);return a==0?0:mass*(curve.withFilms(air.films(a)).march(inlet,mass,area,air.temperature())-inlet);},curve,inlet,mass,draught);
        double effort=control.target()==HeatControl.Target.MANUAL?air.draught(setting.effort()):setting.effort();
        var why=setting.limit();
        if(effort>most){effort=most;if(why==HeatControl.Limit.NONE&&control.target()!=HeatControl.Target.MANUAL)why=HeatControl.Limit.HIGHEST;}
        return withDraught(effort,why);
    }
}
