package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.Arrays;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * The relay between an exchanger's two sides (batch 2026-10-27-heat-exchanger-design, plan section 5.2; owner Q10: the wall
 * holds no heat, Q16: form C, the coupling fence). Each side lives in its own island and plans its slice at the slice start
 * from the other side as read: it heads for the exchanger's quasi-steady wall, and it gives back its share of the heat in
 * transit, the energy the two sides booked differently while each still saw the other as it was.
 *
 * <p>Pure functions of curves and numbers: the island's worker builds both curves and plans each coupled side once per
 * slice ({@link PassiveStepSolver#couple}); the server reads and books only numbers.
 */
public final class ExchangerRelay {
    private ExchangerRelay(){}
    /** A cell's wall temperature is solved to this, K, and the sweeps stop once no cell moves by more (plan section 5.2). */
    public static final double TOLERANCE=.01;
    /** The most sweeps of the wall solve; a wall stopped short is still a valid wall (energy stays exact, only the transient changes). */
    public static final int MAXIMUM_SWEEPS=200;
    /** A controlled side's bypass and wall are solved in turn until the bypass moves by less than this (W4, plan section 6)... */
    public static final double BYPASS_TOLERANCE=1e-6;
    /** ...or for at most this many rounds; the next slice goes on from where they stop. */
    public static final int MAXIMUM_ROUNDS=8;

    /**
     * The other side as read at the slice start: the state of the node its stream is drawn from ({@code donor}) with the
     * port and connection volume it is drawn through, its mass flow (kg/s, its sign in that side's own forward direction) and
     * its heat side, whose surface, films and bypass it passes the cells with. A kettle's pool (W7) is read as its vessel's
     * contents alone ({@link #pool(PassiveNetwork.Reservoir)}): no stream, no heat side.
     */
    public record Partner(FluidThermodynamics.State donor,PassiveNetwork.PhasePort port,double volume,double massFlow,@Nullable HeatSide law,
                          @Nullable Bath bath,@Nullable FluidThermodynamics model,double feedMassFlow,@Nullable double[] particles) {
        public Partner(FluidThermodynamics.State donor,PassiveNetwork.PhasePort port,double volume,double massFlow,
                       @Nullable HeatSide law,@Nullable Bath bath,@Nullable FluidThermodynamics model,double feedMassFlow) {
            this(donor,port,volume,massFlow,law,bath,model,feedMassFlow,null);
        }
        public Partner(FluidThermodynamics.State donor,PassiveNetwork.PhasePort port,double volume,double massFlow,
                       @Nullable HeatSide law,@Nullable Bath bath,@Nullable FluidThermodynamics model,@Nullable double[] particles) {
            this(donor,port,volume,massFlow,law,bath,model,massFlow,particles);
        }
        public Partner(FluidThermodynamics.State donor,PassiveNetwork.PhasePort port,double volume,double massFlow,
                       @Nullable HeatSide law,@Nullable Bath bath,@Nullable FluidThermodynamics model) {
            this(donor,port,volume,massFlow,law,bath,model,massFlow,null);
        }
        public Partner(FluidThermodynamics.State donor,PassiveNetwork.PhasePort port,double volume,double massFlow,@Nullable HeatSide law,@Nullable Bath bath){this(donor,port,volume,massFlow,law,bath,(FluidThermodynamics)null);}
        /** This read with the model of the island it was taken from (batch 2026-11-04-refinery-compounds, V2: an island carries its own
         * compound list, so the reading side evaluates its partner's stream on the partner's model); null reads it on the reader's own. */
        public Partner withModel(@Nullable FluidThermodynamics value){return new Partner(donor,port,volume,massFlow,law,bath,value,feedMassFlow,particles);}
        /** The reference feed includes the bypass; the thermal balance still uses the body flow. */
        public Partner withFeedMassFlow(double feed) {return new Partner(donor,port,volume,massFlow,law,bath,model,feed,particles);}
        /** This read with its donor node's particle vector on the partner's model (WP5v-2: the stream's liquid viscosity reads
         * its own contents, {@link com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics#particles}); null reads that
         * model's default vector. Memory only. */
        public Partner withParticles(@Nullable double[] value){return new Partner(donor,port,volume,massFlow,law,bath,model,feedMassFlow,value);}
        /** The particle vector this stream is read on: its donor's, or {@code on}'s default where none is carried. */
        public double[] particlesOn(FluidThermodynamics on){return particles!=null?particles:on.defaultParticles();}
        public Partner {Objects.requireNonNull(donor);Objects.requireNonNull(port);if(!Double.isFinite(massFlow)||!Double.isFinite(feedMassFlow)||!(volume>=0)||(law==null)==(bath==null)||bath!=null&&massFlow!=0)throw new IllegalArgumentException("Invalid partner read");}
        public Partner(FluidThermodynamics.State donor,PassiveNetwork.PhasePort port,double volume,double massFlow,HeatSide law){this(donor,port,volume,massFlow,law,null);}
        /** A kettle's pool as its tube side reads it: vessel {@code node}'s contents at its temperature and film ({@link Pool#film}),
         * or null where it holds no fluid (it then takes no heat). */
        public static @Nullable Partner pool(PassiveNetwork.Reservoir node) {
            if(PassiveStepSolver.holdsNoFluid(node))return null;
            var bath=new Bath(node.state().temperature(),node.inventory().pool().film(node.state(),node.inventory().geometry()));
            return new Partner(node.state(),PassiveNetwork.PhasePort.BULK,0,0,null,bath);
        }
        /** Whether this is a kettle's pool (W7). */
        public boolean pool(){return bath!=null;}
    }
    /**
     * A kettle's pool as the other side of its tube bundle (W7, plan section 8): isothermal at {@code temperature} K, its film
     * {@code film} W/m²K on the tubes ({@link Pool#film}), its capacity unbounded.
     */
    /**
     * The real valve a side's control works once its exchanger's lines are complete (batch 2026-10-27-heat-exchanger-design,
     * W8, plan section 7): the control valve whose node is {@code valve} (its registration), regulating the mass flow of the
     * connection it drives. A bypass valve ({@code feed} false) takes the share of the side's stream its controller plans
     * for the internal bypass, which then stays shut; a feed valve ({@code feed} true) holds the side's feed at {@code ratio}
     * times the other side's flow as read, or, on a column condenser's water side ({@code rise} above 0, U2 of batch
     * 2026-11-02-process-simulator), the flow that carries the heat the column asks for ({@link Read#heatRate}) with the water
     * rising {@code rise} K, never past the column's ceiling ({@link Read#ceiling}).
     */
    public record Operation(long valve,boolean feed,double ratio,double rise,@Nullable PhysicalBypass physicalBypass) {
        public Operation(long valve,boolean feed,double ratio,double rise){this(valve,feed,ratio,rise,null);}
        /** The independent fitted branch, attached to a feed-station operation when both are in use. */
        public static Operation withPhysicalBypass(@Nullable Operation station, PhysicalBypass bypass) {
            if(station==null)return new Operation(0,false,0,0,bypass);
            return new Operation(station.valve,station.feed,station.ratio,station.rise,bypass);
        }
        public Operation {if(feed&&!((ratio>0)!=(rise>0)&&Double.isFinite(ratio+rise)&&ratio>=0&&rise>=0)||!feed&&(ratio!=0||rise!=0))throw new IllegalArgumentException("Invalid exchanger operation");}
        public static Operation bypass(long valve){return new Operation(valve,false,0,0);}
        public static Operation feed(long valve,double ratio){return new Operation(valve,true,ratio,0);}
        /** A column condenser's water side: its feed valve set by the column, the water rising {@code rise} K at most. */
        public static Operation column(long valve,double rise){return new Operation(valve,true,0,rise);}
        /** Whether a column sets this feed valve. */
        public boolean column(){return rise>0;}
    }
    public record Bath(double temperature,double film) {
        public Bath {if(!(temperature>0)||!(film>0)||!Double.isFinite(temperature+film))throw new IllegalArgumentException("Invalid bath");}
    }
    /** A physical tee leg and its nominal flow direction relative to the compiled pipe. */
    public record FlowTap(long pipe,boolean forward) {
        public double flow(PassiveNetwork graph,double[] flows) {
            if(flows==null||flows.length!=graph.pipes().size())return Double.NaN;
            int index=index(graph);
            return index<0?Double.NaN:forward?flows[index]:-flows[index];
        }
        int index(PassiveNetwork graph) {
            for(int i=0;i<graph.pipes().size();i++)if(graph.pipes().get(i).id()==pipe)return i;
            return -1;
        }
    }

    /**
     * The bypass valve and the passage valve, with the combined feed and mixed product flow taps. A station whose bypass valve
     * is not bound ({@code valve} 0) has no controller; a controlled one has both taps.
     */
    public record PhysicalBypass(long valve,@Nullable HeatControl controller,FlowTap feed,@Nullable FlowTap product,long exchangerValve) {
        public PhysicalBypass {
            Objects.requireNonNull(feed);
            if(valve<0||valve==0&&controller!=null||exchangerValve<=0||exchangerValve==valve)throw new IllegalArgumentException("Invalid bypass valve");
            if(controller!=null&&product==null)throw new IllegalArgumentException("A controlled bypass reads its product");
        }
    }

    /** A fitted bypass's share of the feed through the exchanger and why it stands there ({@link #mixing}). */
    record Mixing(double share,HeatControl.Limit limit) {}
    /** The smallest difference of the legs' outflows (J/kg) a fitted bypass splits on: under it the share stands. */
    static final double MIXING_FLOOR=1;
    /**
     * A fitted bypass's share of the feed through the exchanger for the slice (HEAT_CONTROL_PLAN.md section 10, batch
     * 2026-11-23-drum-island-hold): mixing arithmetic on the legs' own outflows as the slice starts, the exchanger's body's
     * {@code passage} and the bypass valve's {@code bypass} (J/kg). The region between the valves and the product tap adds no
     * heat, so {@code F h_mix = q_p h_p + q_b h_b} and the share that puts the mix on the target is
     * {@code s = (h_target - h_b) / (h_p - h_b)}, clamped to [0, 1]: {@code HIGHEST} where the target lies past what the passage
     * delivers, {@code LOWEST} where it lies past the bypass. The target: an outlet temperature's enthalpy on the feed's
     * {@code product} curve at the mixer's pressure (the plateau's liquid end on a cooled side, its vapour end on a heated one,
     * as {@link HeatControl#setting}); the manual share in manual.
     * On a cooled side the low limit then holds the mix at its enthalpy at most ({@code LOW_LIMIT}), in every mode. The legs
     * within {@link #MIXING_FLOOR} of each other (no heat, no flow, a stopped partner): the share stands, {@code previous}
     * (the manual one in manual).
     */
    static Mixing mixing(HeatControl control,double passage,double bypass,double feed,@Nullable HeatCurve product,double previous) {
        double span=passage-bypass;
        if(!(Math.abs(span)>=MIXING_FLOOR))return new Mixing(control.target()==HeatControl.Target.MANUAL?control.manual():previous,HeatControl.Limit.NONE);
        double share=control.manual();var limit=HeatControl.Limit.NONE;
        if(control.target()!=HeatControl.Target.MANUAL) {
            double target=span<0?product.lowestEnthalpyAt(control.value()):product.enthalpyAt(control.value());
            double raw=(target-bypass)/span;
            share=Math.clamp(raw,0,1);limit=raw>1?HeatControl.Limit.HIGHEST:raw<0?HeatControl.Limit.LOWEST:HeatControl.Limit.NONE;
        }
        if(span<0&&control.lowLimit()>0&&product!=null) {
            double most=(product.lowestEnthalpyAt(control.lowLimit())-bypass)/span;
            if(share>most){share=Math.clamp(most,0,1);limit=HeatControl.Limit.LOW_LIMIT;}
        }
        return new Mixing(share,limit);
    }
    /**
     * One coupled side's slice inputs, read on the server at its dispatch: the other side as read ({@code partner}, null
     * where none is known), whether it counts as {@code stopped} (no island, held, phase-parked: it then moves no heat and
     * the read only bounds the give-back), the heat in transit due as of the slice start ({@code transitDue}, J, the energy
     * the exchanger holds: positive is owed to the streams), the other side's slice length ({@code partnerSeconds}, s, for
     * the share) and the share of this slice the other side spent counting this one stopped ({@code sitOut}, 0 to 1). With
     * the exchanger's lines complete (W8, plan section 7), {@code operation} names the valve the side's control works. A fired
     * heater's convection coil reads only {@code heatRate}: its radiant coil's heat (W) as of the slice start (F1). A side
     * whose other side is a running column's condenser (batch 2026-10-28-column-operation, C6b) reads no stream but a
     * {@code ceiling} (K, 0 for none): it takes the heat in transit the column owes it, its outlet no warmer than that; its
     * {@code heatRate} is then the heat the column asks its water to take, W, which a feed valve the column sets carries (U2).
     * A side that gives a running column heat (W4, a reboiler's tubes, {@link #heating}) reads its floor in the ceiling's place
     * and a negative {@code heatRate}, the heat it is asked to give.
     */
    public record Read(@Nullable Partner partner,boolean stopped,double transitDue,double partnerSeconds,double sitOut,@Nullable Operation operation,double heatRate,double ceiling,
                       @Nullable ColumnStream stream) {
        public Read(@Nullable Partner partner,boolean stopped,double transitDue,double partnerSeconds,double sitOut,@Nullable Operation operation,double heatRate,double ceiling){this(partner,stopped,transitDue,partnerSeconds,sitOut,operation,heatRate,ceiling,null);}
        public Read {if(stream!=null&&!(ceiling>0&&heatRate>=0))throw new IllegalArgumentException("A column's stream goes with a cooling read");if(!Double.isFinite(transitDue)||!(partnerSeconds>=0)||!Double.isFinite(partnerSeconds)||!(sitOut>=0&&sitOut<=1)||!Double.isFinite(heatRate)||!(ceiling>=0)||!Double.isFinite(ceiling))throw new IllegalArgumentException("Invalid side read");}
        public Read(@Nullable Partner partner,boolean stopped,double transitDue,double partnerSeconds,double sitOut,@Nullable Operation operation,double heatRate){this(partner,stopped,transitDue,partnerSeconds,sitOut,operation,heatRate,0);}
        /** A running column's condenser read by its water side: the heat it owes (J) as of the slice start, the outlet's ceiling (K). */
        public static Read column(double transitDue,double seconds,double ceiling){return column(transitDue,seconds,ceiling,0);}
        /** {@link #column(double,double,double)} with the heat the column asks its water to take over the slice, W (U2). */
        public static Read column(double transitDue,double seconds,double ceiling,double heatRate){return column(transitDue,seconds,ceiling,heatRate,null);}
        /**
         * {@link #column(double,double,double,double)} with the column's own stream on the other side of the wall (L5 of batch
         * 2026-11-17-column-cold-feed: a pumparound's draw liquid at its circulation), or null: the ceiling alone bounds the heat.
         */
        public static Read column(double transitDue,double seconds,double ceiling,double heatRate,@Nullable ColumnStream stream){if(!(ceiling>0)||!(heatRate>=0))throw new IllegalArgumentException("A column partner has a ceiling");return new Read(null,false,transitDue,seconds,0,null,heatRate,ceiling,stream);}
        /**
         * A running column's reboiler read by its heating utility, a kettle's tubes (W4, batch 2026-11-10-column-failure-modes):
         * the heat it owes the column (J, negative: the side gives it) as of the slice start, the outlet's floor (K) in the
         * place of a ceiling, and the heat the column asks the side to give over the slice, W, carried as a negative
         * {@link #heatRate}.
         */
        public static Read heating(double transitDue,double seconds,double floor,double heatRate){if(!(floor>0)||!(heatRate>=0))throw new IllegalArgumentException("A column partner has a floor");return new Read(null,false,transitDue,seconds,0,null,-heatRate,floor);}
        /** Whether this is a column's read of a side that gives it heat (its bound a floor, W4). */
        public boolean gives(){return ceiling>0&&heatRate<0;}
        /** This read with the real valve {@code value} a side's control works (W8; U2: a column's water side). */
        public Read withOperation(@Nullable Operation value){return new Read(partner,stopped,transitDue,partnerSeconds,sitOut,value,heatRate,ceiling,stream);}
        public Read(@Nullable Partner partner,boolean stopped,double transitDue,double partnerSeconds,double sitOut,@Nullable Operation operation){this(partner,stopped,transitDue,partnerSeconds,sitOut,operation,0);}
        public Read(@Nullable Partner partner,boolean stopped,double transitDue,double partnerSeconds,double sitOut){this(partner,stopped,transitDue,partnerSeconds,sitOut,null);}
        /** A convection coil's read of its radiant coil in another island (the owner's test of 2026-10-28, F1): the radiant
         * coil's heat (W) as its island committed it as of the slice start; nothing else. */
        public static Read radiant(double heatRate){return new Read(null,false,0,0,0,null,heatRate);}
        /** No partner known, nothing in transit: the side moves no heat. */
        public static final Read NONE=new Read(null,true,0,0,0);
    }
    /**
     * A running column's own stream through a utility's exchanger (L5 of batch 2026-11-17-column-cold-feed): a pumparound's draw
     * liquid on its {@code curve}, arriving at {@code inlet} J/kg at {@code massFlow} kg/s, counterflow to the side that reads
     * it. It meets the same wall: its cells and surface are the reading side's.
     */
    public record ColumnStream(HeatCurve curve,double inlet,double massFlow) {
        public ColumnStream {Objects.requireNonNull(curve);if(!Double.isFinite(inlet)||!(massFlow>0)||!Double.isFinite(massFlow))throw new IllegalArgumentException("Invalid column stream");}
    }
    /**
     * A stream as the plan sees it: its curve, the specific enthalpy it arrives at (J/kg), its mass flow (kg/s, the sign in
     * its own side's forward direction), its heat side and whether its forward direction meets the wall's cells in their
     * order ({@code forward}: the planning side's; the other side's runs the other way, counterflow).
     */
    public record Stream(HeatCurve curve,double inlet,double massFlow,HeatSide law,boolean forward) {
        /** The flow through the cells, kg/s: the bypass passes outside them. */
        double through(){return (1-law.bypass())*Math.abs(massFlow);}
        /** Whether it meets the cells in the wall's order. */
        boolean ascending(){return forward==(massFlow>=0);}
        double cell(){return law.area()/law.cells();}
        double temperature(){return curve.temperatureAt(inlet);}
        /** The same stream through {@code side}'s cells (another bypass). */
        Stream through(HeatSide side){return new Stream(curve,inlet,massFlow,side,forward);}
        /** The same stream on its side's films without their deposit ({@link HeatCurve.Films#clean}, no flash); itself on clean films. */
        Stream clean(){var films=law.films();return films.deposit()==0?this:new Stream(curve.withFilms(films.clean()),inlet,massFlow,law,forward);}
    }
    /**
     * A unit's overall conductance as one side planned its slice (decision D16 of batch 2026-11-16-fouling-corrosion): its
     * {@code ua}, W/K, both sides' films and deposits in series over the whole surface, and its {@code clean} UA, W/K, the
     * same without the deposits. A reading carried with the planned side ({@link HeatSide#conductance}), not an input to
     * its equations.
     */
    public record Conductance(double ua,double clean) {
        public Conductance {if(!(ua>0)||!(clean>0)||!Double.isFinite(ua+clean))throw new IllegalArgumentException("Invalid conductance");}
        /** A planned reading within this share of the last one stands, so a steady plant keeps its graph. */
        public static final double DEADBAND=1e-4;
        /** Whether {@code a} and {@code b} read the same within {@link #DEADBAND} (both null alike). */
        public static boolean same(@Nullable Conductance a,@Nullable Conductance b) {
            if(a==null||b==null)return a==b;
            return Math.abs(a.ua-b.ua)<=DEADBAND*Math.max(a.ua,b.ua)&&Math.abs(a.clean-b.clean)<=DEADBAND*Math.max(a.clean,b.clean);
        }
    }
    /**
     * The exchanger's UA as a side plans it (D16): over the wall's cells, {@code Σ A_k / (1/h_a,k + 1/h_b,k)}, each film the
     * one that stream's march meets in cell k, its curve's film at the cell's mean specific enthalpy ({@link #cellFilms});
     * the wall holds no heat and has no resistance of its own. The clean UA is the same sum on both curves re-filmed without
     * their deposits. Symmetric in the two streams. Null where either draws nothing; no flash.
     */
    public static @Nullable Conductance conductance(Stream a,Stream b,double[] wall) {
        if(a.massFlow==0||b.massFlow==0)return null;
        return new Conductance(sum(cellFilms(a,wall),cellFilms(b,wall),a.cell()),sum(cellFilms(a.clean(),wall),cellFilms(b.clean(),wall),a.cell()));
    }
    /** A kettle's UA (D16): its tubes' films against the pool's {@code bath} film, cell by cell; the pool has no deposit. Null where the tubes draw nothing. */
    public static @Nullable Conductance conductance(Stream tube,Bath bath,double[] wall) {
        if(tube.massFlow==0)return null;
        double[] pool=new double[wall.length];Arrays.fill(pool,bath.film());
        return new Conductance(sum(cellFilms(tube,wall),pool,tube.cell()),sum(cellFilms(tube.clean(),wall),pool,tube.cell()));
    }
    private static double sum(double[] a,double[] b,double cell) {
        double ua=0;for(int k=0;k<a.length;k++)ua+=cell/(1/a[k]+1/b[k]);
        return ua;
    }
    /**
     * The film {@code s} meets in each cell of {@code wall} (in the wall's order), W/m²K: marched through the cells as its
     * heat is ({@link #outlet}), each cell's film its curve's at the mean of the specific enthalpies it enters and leaves
     * the cell with. A stream whose flow all passes the bypass meets every cell at its inlet's film: the bypass changes
     * the flow through the cells, not the surface.
     */
    static double[] cellFilms(Stream s,double[] wall) {
        int n=wall.length;double[] film=new double[n];double through=s.through();
        if(!(through>0)){Arrays.fill(film,s.curve.filmAt(s.inlet));return film;}
        double cell=s.cell();double[] at=wall.clone();
        var routing=s.law.routing();
        routing.visit(s.curve,s.inlet,through,s.law.area(),at,routing==HeatRouting.SERIES?s.ascending():s.massFlow>=0,null,(k,h,mass)-> {
            film[k]=s.curve.filmAt((h+s.curve.march(h,mass,cell,at[k]))/2);
            return at[k];
        });
        return film;
    }
    /** A solved wall, in the planning side's forward order, the sweeps it took and whether it reached the tolerance. */
    public record Wall(double[] temperatures,int sweeps,boolean converged) {}

    /**
     * The exchanger's quasi-steady wall with both streams marched through its cells on their curves (plan section 5.2):
     * in each cell the heat one stream gives up is what the other takes. Each sweep passes the cells in one stream's
     * order and then in the other's; a cell's temperature is the root of its two heats, bracketed by the two streams'
     * temperatures as they enter it, solved to a tenth of {@link #TOLERANCE}. Starts from {@code start} where it fits (the
     * side's last planned wall), else from the mean of the inlets. A start the first sweep moves by less than the tolerance
     * is kept as it is, so a side at its steady state plans the same wall slice after slice and its island can certify.
     */
    public static Wall wall(Stream a,Stream b,@Nullable double[] start) {
        int n=a.law.cells();if(b.law.cells()!=n)throw new IllegalArgumentException("The two sides of a wall need the same cells");
        boolean routed=a.law.routing()!=HeatRouting.SERIES||b.law.routing()!=HeatRouting.SERIES;
        double[] t=new double[n],ha=new double[n],hb=new double[n];
        double ta=a.temperature(),tb=b.temperature();
        boolean warm=start!=null&&start.length==n;
        if(warm)for(int k=0;k<n;k++)t[k]=Math.clamp(start[k],Math.min(ta,tb),Math.max(ta,tb));
        else Arrays.fill(t,(ta+tb)/2);
        double[] kept=t.clone();
        enter(b,t,hb);
        for(int sweep=1;sweep<=MAXIMUM_SWEEPS;sweep++) {
            double change=Math.max(pass(a,b,t,ha,hb),pass(b,a,t,hb,ha));
            if(change<(routed?TOLERANCE/100:TOLERANCE)&&(!routed||balanced(a,b,t)))
                return new Wall(warm&&sweep==1&&(!routed||balanced(a,b,kept))?kept:t,sweep,true);
        }
        return new Wall(t,MAXIMUM_SWEEPS,false);
    }
    private static boolean balanced(Stream a,Stream b,double[] wall) {
        double qa=a.through()*(outlet(a,wall)-a.inlet),qb=b.through()*(outlet(b,wall)-b.inlet);
        return Math.abs(qa+qb)<=Math.max(.01,1e-6*Math.max(Math.abs(qa),Math.abs(qb)));
    }
    /** The enthalpy {@code s} enters each cell with against wall {@code t}. */
    private static void enter(Stream s,double[] t,double[] entering) {
        if(s.law.routing()!=HeatRouting.SERIES) {
            s.law.routing().visit(s.curve,s.inlet,s.through(),s.law.area(),t,s.massFlow>=0,entering,null);
            return;
        }
        int n=t.length;double h=s.inlet,through=s.through();
        for(int i=0;i<n;i++){int k=s.ascending()?i:n-1-i;entering[k]=h;h=s.curve.march(h,through,s.cell(),t[k]);}
    }
    /** One pass in {@code s}'s order: each cell solved against {@code o} as it last entered; returns the largest move, K. */
    private static double pass(Stream s,Stream o,double[] t,double[] hs,double[] ho) {
        if(s.law.routing()!=HeatRouting.SERIES) {
            double[] change={0};
            s.law.routing().visit(s.curve,s.inlet,s.through(),s.law.area(),t,s.massFlow>=0,hs,(k,h,mass)-> {
                double other=o.law.routing().laneFlow(o.through(),t.length);
                double next=root(s.curve.temperatureAt(h),o.curve.temperatureAt(ho[k]),t[k],wall->
                        mass*(s.curve.march(h,mass,s.cell(),wall)-h)+other*(o.curve.march(ho[k],other,o.cell(),wall)-ho[k]),TOLERANCE/1000);
                change[0]=Math.max(change[0],Math.abs(next-t[k]));
                return next;
            });
            return change[0];
        }
        int n=t.length;double h=s.inlet,through=s.through(),change=0;
        for(int i=0;i<n;i++) {
            int k=s.ascending()?i:n-1-i;hs[k]=h;
            double next=cell(s,o,h,ho[k],t[k]);change=Math.max(change,Math.abs(next-t[k]));t[k]=next;
            h=s.curve.march(h,through,s.cell(),t[k]);
        }
        return change;
    }
    /** The heat (W) both streams take up in one cell at wall temperature {@code wall}: zero at the cell's steady wall. */
    private static double balance(Stream s,Stream o,double hs,double ho,double wall) {
        double ms=s.through(),mo=o.through();
        return ms*(s.curve.march(hs,ms,s.cell(),wall)-hs)+mo*(o.curve.march(ho,mo,o.cell(),wall)-ho);
    }
    /** One cell's steady wall: an Illinois root of {@link #balance}, bracketed by the two entering temperatures, from {@code guess}. */
    private static double cell(Stream s,Stream o,double hs,double ho,double guess) {
        return root(s.curve.temperatureAt(hs),o.curve.temperatureAt(ho),guess,wall->balance(s,o,hs,ho,wall));
    }
    /**
     * The wall temperature between {@code a} and {@code b} (K) at which {@code balance}, rising with the wall, is zero, to a
     * tenth of {@link #TOLERANCE}: an Illinois root from {@code guess}, an end where the balance does not change sign.
     */
    private static double root(double a,double b,double guess,java.util.function.DoubleUnaryOperator balance) {
        return root(a,b,guess,balance,TOLERANCE/10);
    }
    private static double root(double a,double b,double guess,java.util.function.DoubleUnaryOperator balance,double tolerance) {
        double lo=Math.min(a,b),hi=Math.max(a,b);
        if(hi-lo<=tolerance)return (lo+hi)/2;
        // The balance rises with the wall: below both sides both are cooled, above both both are heated.
        double flo=balance.applyAsDouble(lo),fhi=balance.applyAsDouble(hi);
        if(flo>=0)return lo;
        if(fhi<=0)return hi;
        if(guess>lo&&guess<hi) {
            double f=balance.applyAsDouble(guess);if(f==0)return guess;
            if(f<0){lo=guess;flo=f;}else{hi=guess;fhi=f;}
        }
        int side=0;
        for(int iteration=0;iteration<64&&hi-lo>tolerance;iteration++) {
            double x=(lo*fhi-hi*flo)/(fhi-flo);
            if(!(x>lo&&x<hi))x=(lo+hi)/2;
            double f=balance.applyAsDouble(x);
            if(f==0)return x;
            if(f<0){lo=x;flo=f;if(side==-1)fhi/=2;side=-1;}
            else{hi=x;fhi=f;if(side==1)flo/=2;side=1;}
        }
        return (lo*fhi-hi*flo)/(fhi-flo);
    }

    /**
     * A tube bundle's wall in a kettle's pool (W7): {@code s} marched through its cells in its own order, each cell's wall
     * where the heat the stream gives up is what the pool takes through its film, h_pool A_cell (T_wall - T_pool). One pass:
     * the pool is the same at every cell. In the wall's order, as {@link #wall} returns it.
     */
    public static double[] bathWall(Stream s,Bath bath) {
        int n=s.law.cells();double[] t=new double[n];double h=s.inlet,through=s.through(),cell=s.cell();
        for(int i=0;i<n;i++) {
            int k=s.ascending()?i:n-1-i;double entering=h;
            t[k]=root(s.curve.temperatureAt(entering),bath.temperature(),bath.temperature(),
                    wall->through*(s.curve.march(entering,through,cell,wall)-entering)+bath.film()*cell*(wall-bath.temperature()));
            h=s.curve.march(h,through,cell,t[k]);
        }
        return t;
    }
    /** The specific enthalpy {@code s} leaves its cells with against {@code wall} (in the wall's order), J/kg. */
    public static double outlet(Stream s,double[] wall) {
        if(s.law.routing()!=HeatRouting.SERIES)return s.law.routing().visit(s.curve,s.inlet,s.through(),s.law.area(),wall,s.massFlow>=0,null,null);
        int n=wall.length;double h=s.inlet,through=s.through();
        for(int i=0;i<n;i++){int k=s.ascending()?i:n-1-i;h=s.curve.march(h,through,s.cell(),wall[k]);}
        return h;
    }
    /**
     * The heat capacity rate (W/K) {@code s} passes the cells with against {@code wall}: its heat over its temperature
     * change, or where it barely changes temperature its curve's slope at the inlet, unbounded on a plateau (a condensing or
     * boiling stream). Zero without flow through the cells.
     */
    public static double capacityRate(Stream s,double[] wall) {
        double through=s.through();if(through==0)return 0;
        double out=outlet(s,wall),change=s.curve.temperatureAt(out)-s.temperature();
        if(Math.abs(change)>1e-3)return through*(out-s.inlet)/change;
        double slope=s.curve.temperatureSlope(s.inlet);
        return slope>0?through/slope:Double.POSITIVE_INFINITY;
    }
    /**
     * The side's share of the heat in transit (plan section 5.2): its slice heat capacity against the two,
     * W_own Δt_own / (W_own Δt_own + W_other Δt_other). A side without flow takes none; a stopped or still other side
     * leaves it all; an unbounded (condensing or boiling) side takes all of it at its constant temperature, half each when
     * both are.
     */
    static double share(double own,double seconds,double other,double otherSeconds) {
        if(!(own>0))return 0;
        if(!(other>0))return 1;
        if(own==Double.POSITIVE_INFINITY)return other==Double.POSITIVE_INFINITY?.5:1;
        if(other==Double.POSITIVE_INFINITY)return 0;
        double a=own*seconds,b=other*otherSeconds;
        return a/(a+b);
    }

    /**
     * {@code own} planned for a slice of {@code seconds} s (plan section 5.2): its wall and give-back fixed for the slice and
     * its cells active but for the sit-out. {@code stream} is the side's own stream at the slice start (its flow 0 where none
     * is known), {@code other} the other side's as read (null where none is known). With both streams flowing the wall is
     * the quasi-steady wall. With the other stopped or still the wall, which holds no heat, stands at the side's own stream:
     * its cells move nothing for the slice, and it keeps its last wall to start from when the other moves again. With the
     * side's own flow unknown or still the wall is its last one, held between the two inlets ({@link #controlled}). A side's controller (W4, plan section 6) sets its
     * bypass against the wall: the two are solved in turn, the wall at the bypass and the bypass on the wall
     * ({@link HeatControl#setting}, the give-back not counted), until the bypass settles, so the quasi-steady exchanger as
     * planned meets the target at the other side as read. With the other side not moving, the bypass stands. The give-back
     * is the side's share of {@code read}'s transit due, an enthalpy shift on its whole flow, scaled down so that its outlet
     * at the slice start stays between the two inlet temperatures (the rest stays in transit); none without flow or without
     * a read of the other side. The planned side carries the unit's UA ({@link #conductance}) on its planned wall and bypass,
     * at the whole surface whatever the sit-out; none where the other side is not read or counts as stopped.
     */
    public static HeatSide plan(HeatSide own,Stream stream,@Nullable Stream other,Read read,double seconds) {
        if(other==null&&read.ceiling()>0)return column(own,stream,read,seconds).withConductance(null);
        boolean moving=other!=null&&!read.stopped()&&other.through()>0;
        var planned=controlled(own,stream,moving?(at,last)->wall(at,other,last).temperatures():null,moving?other.temperature():0,read);
        double[] wall=planned.wall();double bypass=planned.bypass(),mass=Math.abs(stream.massFlow());var limit=planned.limit();var at=stream.through(planned);
        planned=planned.withConductance(other==null||read.stopped()?null:conductance(at,other,wall));
        if(other==null||mass==0||read.transitDue()==0)return planned;
        double share=share(capacityRate(at,wall),seconds,moving?capacityRate(other,wall):0,read.partnerSeconds());
        if(share==0)return planned;
        double shift=share*read.transitDue()/(mass*seconds);
        double mixed=stream.inlet+planned.heat(stream.curve,stream.inlet,stream.massFlow)/mass;
        double bound=stream.curve.enthalpyAt(other.temperature()),lo=Math.min(stream.inlet,bound),hi=Math.max(stream.inlet,bound);
        double allowed=Math.clamp(mixed+shift,lo,hi),scale=Math.clamp((allowed-mixed)/shift,0,1);
        return planned.withInputs(wall,bypass,scale*shift,planned.active(),limit);
    }
    /**
     * A side whose other side is a running column's condenser (C6b, plan section 10): no cells move (the column is no stream),
     * and the give-back is all the heat the column owes over the slice, an enthalpy shift on the side's whole flow, scaled
     * down so that its outlet at the slice start stays at or below the ceiling (the rest stays owed, and the column, finding
     * its condenser short, cuts its throughput). None without flow. A column's heating side (W4, {@link Read#heating}: a
     * reboiler's tubes) is the same with the other sign: the transit due is negative, the shift takes heat from the stream,
     * and its outlet stays at or above the floor the read carries in the ceiling's place. Where the read carries the column's
     * own stream (L5, {@link Read#stream}), the shift is bounded too by the heat the wall moves from that stream to this one,
     * through this side's cells and surface, over the slice ({@link #wall}): a short surface takes less than its duty.
     */
    static HeatSide column(HeatSide own,Stream stream,Read read,double seconds) {
        var still=controlled(own,stream,null,0,read);double mass=Math.abs(stream.massFlow());
        if(mass==0||read.transitDue()==0||!(seconds>0))return still;
        double shift=read.transitDue()/(mass*seconds);
        double mixed=stream.inlet+still.heat(stream.curve,stream.inlet,stream.massFlow)/mass;
        double bound=stream.curve.enthalpyAt(read.ceiling()),lo=Math.min(stream.inlet,bound),hi=Math.max(stream.inlet,bound);
        if(read.stream()!=null&&shift>0)hi=Math.min(hi,mixed+wallHeat(still,stream,read.stream())/mass);
        double allowed=Math.clamp(mixed+shift,Math.min(lo,hi),hi),scale=Math.clamp((allowed-mixed)/shift,0,1);
        return own.withInputs(still.wall(),still.bypass(),scale*shift,still.active(),still.limit());
    }
    /**
     * The heat (W, into {@code stream}) the wall between {@code stream}, through {@code side}'s cells, and the column's
     * {@code partner}, counterflow on the same cells and surface with no bypass, moves at its quasi-steady state (L5); none
     * where it would move heat the other way or either draws nothing through the cells.
     */
    static double wallHeat(HeatSide side,Stream stream,ColumnStream partner) {
        var at=stream.through(side);
        if(!(at.through()>0))return 0;
        var other=new Stream(partner.curve(),partner.inlet(),partner.massFlow(),side.withInputs(side.wall(),0,0,1),false);
        var wall=wall(at,other,side.wall());
        // The heat as the stream that changes the more temperature carries it: the other's change is within the wall's
        // tolerance where its flow is far the larger (a cooler's water on a small draw).
        double own=outlet(at,wall.temperatures()),theirs=outlet(other,wall.temperatures());
        boolean mine=Math.abs(at.curve().temperatureAt(own)-at.temperature())>=Math.abs(other.curve().temperatureAt(theirs)-other.temperature());
        return Math.max(0,mine?at.through()*(own-at.inlet):other.through()*(other.inlet-theirs));
    }
    /**
     * A kettle's tube side planned for a slice (W7, plan section 8): as {@link #plan} against a pool at {@code bath} (null
     * where none is known: the pool holds nothing), the wall from {@link #bathWall}. It takes none of the heat in transit: the
     * pool's capacity is unbounded, so the pool takes it all ({@link #planPool}). It carries the kettle's UA against the
     * pool ({@link #conductance(Stream,Bath,double[])}), none where the pool is not read or counts as stopped.
     */
    public static HeatSide plan(HeatSide own,Stream stream,@Nullable Bath bath,Read read) {
        boolean moving=bath!=null&&!read.stopped();
        var planned=controlled(own,stream,moving?(at,last)->bathWall(at,bath):null,moving?bath.temperature():0,read);
        return planned.withConductance(moving?conductance(stream.through(planned),bath,planned.wall()):null);
    }
    /**
     * {@code own}'s wall, bypass and active share for a slice: with {@code wallAt} (null where the other side does not move,
     * so the cells move nothing and keep their last wall) the wall at a bypass, from the last wall, and the bypass on the wall
     * by the side's controller ({@link HeatControl#setting}, the give-back not counted), in turn until the bypass settles. A
     * flow that passes no cells keeps the last wall, held between its own temperature and the other side's, {@code still} K: the
     * flow may only be unknown (a network just rebuilt), and a wall at the other's inlet then took from a stream with the better
     * film all it holds down to that, 640 MJ in a slice for 77 (fault 36 of batch 2026-12-23-test-world-hydroprocessing). Its
     * give-back is 0.
     */
    private static HeatSide controlled(HeatSide own,Stream stream,@Nullable java.util.function.BiFunction<Stream,double[],double[]> wallAt,double still,Read read) {
        int n=own.cells();double[] wall=own.wall();double active=1-read.sitOut(),bypass=own.bypass(),mass=Math.abs(stream.massFlow());
        var limit=HeatControl.Limit.NONE;
        if(wallAt==null)active=0;
        else for(int round=1;;round++) {
            var at=stream.through(own.withInputs(wall,bypass,0,1));
            if(at.through()==0) {
                double cold=Math.min(stream.temperature(),still),hot=Math.max(stream.temperature(),still);
                wall=own.wall();for(int k=0;k<n;k++)wall[k]=Math.clamp(wall[k],cold,hot);
            }
            else wall=wallAt.apply(at,wall);
            if(own.control()==null||round>MAXIMUM_ROUNDS)break;
            double[] fixed=wall;
            var setting=own.control().setting(u->own.withInputs(fixed,1-u,0,1).heat(stream.curve,stream.inlet,stream.massFlow),stream.curve,stream.inlet,mass,1-bypass);
            double next=1-setting.effort();limit=setting.limit();
            boolean settled=Math.abs(next-bypass)<BYPASS_TOLERANCE;bypass=next;
            if(settled)break;
        }
        return own.withInputs(wall,bypass,0,active,limit);
    }
    /**
     * A kettle's pool planned for a slice of {@code seconds} s (W7, plan section 8): the wall its tube side's stream as read
     * ({@code tube}, null where none is known) makes against the pool at {@code bath} ({@link #bathWall}), active but for the
     * sit-out, and the give-back: all the heat in transit due, over the slice (plan section 5.2's share: the pool's capacity is
     * unbounded). With the tubes stopped or still the wall stands at the pool and moves nothing; the transit still returns.
     */
    public static Pool planPool(Pool own,Bath bath,@Nullable Stream tube,Read read,double seconds) {
        boolean moving=tube!=null&&!read.stopped()&&tube.through()>0;
        if(moving&&tube.law.cells()!=own.cells())throw new IllegalArgumentException("A pool and its tubes need the same cells");
        double[] wall;
        if(moving)wall=bathWall(tube,bath);
        else{wall=new double[own.cells()];Arrays.fill(wall,bath.temperature());}
        return own.withInputs(wall,seconds>0?read.transitDue()/seconds:0,moving?1-read.sitOut():0);
    }
}
