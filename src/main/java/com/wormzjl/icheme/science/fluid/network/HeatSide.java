package com.wormzjl.icheme.science.fluid.network;

import java.util.Arrays;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * A connection that exchanges heat with a wall: one side of an exchanger or a kettle's tube bundle (batch
 * 2026-10-27-heat-exchanger-design, plan section 5.1). Its hydraulics are its connection's sections; its heat
 * is a pure function of the connection's flow and the donor's specific enthalpy for a step, on the donor's
 * {@link HeatCurve}: no unknown, no mode, exactly zero at no flow.
 *
 * <p>The facts are the side's wall surface ({@code area}, m2), its {@link HeatCurve.Films} and its {@code partner}: the
 * connection id of the exchanger's other side, whose stream makes the wall (plan section 5.2), or 0 for a side whose wall
 * is fixed (an air cooler's air). The slice inputs, fixed for a slice by whoever plans it, are the wall temperature of each
 * cell in the order a forward flow (first end to second) meets them ({@code wall}, K; a reversed flow meets them the other
 * way, parallel to the profile for that slice), the bypass share {@code bypass} of the flow that passes outside the cells
 * and rejoins at the outlet, the give-back {@code giveBack} (J/kg), an enthalpy shift on the whole flow that returns heat
 * in transit as far as the {@code bound} (K) lets it ({@link #returned}), and the {@code active} share of the slice in which the cells move heat (1 but where the partner counted this
 * side stopped and so moved none: the sit-out of plan section 5.2). Its built-in {@code control} (W4, plan section 6; null
 * for none) is a fact; it plans the bypass with the wall at each slice start ({@link ExchangerRelay#plan}), and {@code limit}
 * records why the planned bypass stands where it does. Only the facts are the connection's identity ({@link #shape}).
 *
 * <p>{@code conductance} (decision D16 of batch 2026-11-16-fouling-corrosion) is the unit's overall UA as the side's last
 * plan read it ({@link ExchangerRelay#conductance}), null where none was planned: a reading for the heat page, not an input
 * to the side's equations, so it takes no part in {@link #equals}. The slice inputs carry it ({@link #withInputs}).</p>
 *
 * <p>{@code bound} is the temperature (K) the give-back may bring the outlet to, at most: the other side's inlet as read, or a
 * column's ceiling or floor. It holds at every flow and inlet of the slice, not only at those it starts with (fault 98 of batch
 * 2026-12-23-test-world-hydroprocessing). 0 for a give-back without a bound, and without a give-back.</p>
 */
public record HeatSide(double area,HeatCurve.Films films,double[] wall,double bypass,double giveBack,long partner,double active,@Nullable HeatControl control,HeatControl.Limit limit,HeatRouting routing,@Nullable ExchangerRelay.Conductance conductance,double bound) implements HeatLaw {
    public HeatSide(double area,HeatCurve.Films films,double[] wall,double bypass,double giveBack,long partner,double active,@Nullable HeatControl control,HeatControl.Limit limit,HeatRouting routing) {
        this(area,films,wall,bypass,giveBack,partner,active,control,limit,routing,null,0);
    }
    public HeatSide(double area,HeatCurve.Films films,double[] wall,double bypass,double giveBack,long partner,double active,@Nullable HeatControl control,HeatControl.Limit limit) {
        this(area,films,wall,bypass,giveBack,partner,active,control,limit,HeatRouting.SERIES);
    }
    public HeatSide {
        Objects.requireNonNull(films);Objects.requireNonNull(limit);Objects.requireNonNull(routing);routing.validate(wall.length);
        if(films.outer()!=null)throw new IllegalArgumentException("A heat side's films have no outer side (an air cooler's law has)");
        if(!(area>0)||!Double.isFinite(area)||wall.length<1||!(bypass>=0&&bypass<=1)||!Double.isFinite(giveBack)||!(active>=0&&active<=1)||!(bound>=0)||!Double.isFinite(bound))throw new IllegalArgumentException("Invalid heat side");
        if(giveBack==0)bound=0;
        wall=wall.clone();
        for(double temperature:wall)if(!(temperature>0)||!Double.isFinite(temperature))throw new IllegalArgumentException("Invalid wall temperature");
    }
    /** A side without a partner, its cells active the whole slice. */
    public HeatSide(double area,HeatCurve.Films films,double[] wall,double bypass,double giveBack){this(area,films,wall,bypass,giveBack,0,1);}
    /** A side without a controller. */
    public HeatSide(double area,HeatCurve.Films films,double[] wall,double bypass,double giveBack,long partner,double active){this(area,films,wall,bypass,giveBack,partner,active,null,HeatControl.Limit.NONE);}
    /** The facts that shape the side's equations, without the slice inputs. */
    public record Shape(double area,HeatCurve.Films films,int cells,long partner,HeatControl control,HeatRouting routing) {}
    @Override public Shape shape(){return new Shape(area,films,wall.length,partner,control,routing);}
    @Override public double[] wall(){return wall.clone();}
    public int cells(){return wall.length;}
    public double wallTemperature(int cell){return wall[cell];}
    public double coldestWall(){double t=wall[0];for(double w:wall)t=Math.min(t,w);return t;}
    public double hottestWall(){double t=wall[0];for(double w:wall)t=Math.max(t,w);return t;}
    @Override public double coldest(){return bound>0?Math.min(bound,coldestWall()):coldestWall();}
    @Override public double hottest(){return Math.max(bound,hottestWall());}
    /** Whether the side's wall is made by an exchanger's other side (plan section 5.2). */
    public boolean coupled(){return partner!=0;}
    /** This side with other slice inputs, its cells active the whole slice. */
    public HeatSide withInputs(double[] wall,double bypass,double giveBack){return withInputs(wall,bypass,giveBack,1);}
    /** This side with other slice inputs, its controller's limit as it was. */
    public HeatSide withInputs(double[] wall,double bypass,double giveBack,double active){return withInputs(wall,bypass,giveBack,active,limit);}
    /** This side with other slice inputs. */
    public HeatSide withInputs(double[] wall,double bypass,double giveBack,double active,HeatControl.Limit why){return new HeatSide(area,films,wall,bypass,giveBack,partner,active,control,why,routing,conductance,bound);}
    /** This side returning {@code giveBack} J/kg of heat in transit, its outlet brought to {@code bound} K at most ({@link #returned}). */
    public HeatSide withGiveBack(double giveBack,double bound){return new HeatSide(area,films,wall,bypass,giveBack,partner,active,control,limit,routing,conductance,bound);}
    /** This side with the unit's UA as planned, {@code value} (null for none). */
    public HeatSide withConductance(@Nullable ExchangerRelay.Conductance value){return value==conductance?this:new HeatSide(area,films,wall,bypass,giveBack,partner,active,control,limit,routing,value,bound);}

    /** A temporary control for planning a fitted bypass's external valve. */
    HeatSide withControl(HeatControl value) {
        return new HeatSide(area,films,wall,bypass,giveBack,partner,active,value,limit,routing,conductance,bound);
    }
    /**
     * The heat (W) the stream takes up in passing, positive when it is heated: the share {@code 1 - bypass} of
     * {@code |massFlow|} marched through the cells against their wall temperatures on {@code curve}, from the donor's
     * specific enthalpy {@code inlet}, for the active share of the slice; plus the give-back on the whole flow ({@link #returned}).
     * {@code massFlow}'s sign picks the order the cells are met in.
     */
    @Override public double heat(HeatCurve curve,double inlet,double massFlow) {
        double mass=Math.abs(massFlow);
        if(mass==0)return 0;
        double moved=moved(curve,inlet,massFlow);
        return moved+mass*returned(curve,inlet,moved/mass);
    }
    /** The heat (W) the cells move, without the give-back. */
    private double moved(HeatCurve curve,double inlet,double massFlow) {
        double through=(1-bypass)*Math.abs(massFlow),value=inlet;
        if(routing!=HeatRouting.SERIES)value=routing.visit(curve,inlet,through,area,wall,massFlow>0,null,null);
        else if(through>0&&active>0){double cell=area/wall.length;for(int k=0;k<wall.length;k++)value=curve.march(value,through,cell,wall[massFlow>0?k:wall.length-1-k]);}
        return active*through*(value-inlet);
    }
    /** The heat in transit (J/kg) this side returns to a flow of {@code massFlow} kg/s drawn at {@code inlet} J/kg. */
    double returnedTo(HeatCurve curve,double inlet,double massFlow){return massFlow==0?0:returned(curve,inlet,moved(curve,inlet,massFlow)/Math.abs(massFlow));}
    /**
     * The give-back (J/kg) on a stream drawn at {@code inlet} J/kg whose cells gave it {@code taken} J/kg: all of it, but the
     * outlet stays between the stream's own inlet and the {@link #bound}, as a wall between two streams brings neither past
     * the other. What is not given stays in transit. Bounded at the slice's start alone, an outlet that a stream's cooling
     * inlet or falling flow had brought near the bound went past it: a hydrocracker's effluent left its exchanger at -107 °C,
     * between streams at 40 and 325 °C, and froze it shut.
     */
    private double returned(HeatCurve curve,double inlet,double taken) {
        if(bound==0)return giveBack;
        double end=curve.enthalpyAt(bound)-inlet;
        return giveBack>0?Math.clamp(Math.max(0,end)-taken,0,giveBack):Math.clamp(Math.min(0,end)-taken,giveBack,0);
    }
    @Override public boolean equals(Object other) {
        return other instanceof HeatSide side&&Double.compare(area,side.area)==0&&films.equals(side.films)&&Arrays.equals(wall,side.wall)
                &&Double.compare(bypass,side.bypass)==0&&Double.compare(giveBack,side.giveBack)==0&&Double.compare(bound,side.bound)==0&&partner==side.partner&&Double.compare(active,side.active)==0
                &&Objects.equals(control,side.control)&&limit==side.limit&&routing==side.routing;
    }
    @Override public int hashCode(){return 31*Objects.hash(area,films,bypass,giveBack,bound,partner,active,control,limit,routing)+Arrays.hashCode(wall);}
    @Override public String toString(){return "HeatSide[area="+area+", films="+films+", wall="+Arrays.toString(wall)+", bypass="+bypass+", giveBack="+giveBack+", bound="+bound+", partner="+partner+", active="+active+", control="+control+", limit="+limit+", conductance="+conductance+"]";}
}
