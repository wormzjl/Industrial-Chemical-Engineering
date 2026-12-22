package com.wormzjl.icheme.science.fluid.network;

import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.GRAVITY;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.thermo.NumericalBox;
import java.util.*;

/**
 * What a flow valve's line carries while it runs full of liquid, the most the valve may ask of it in one solve (batch
 * 2026-12-22-test-world-vacuum-unit). A liquid line that climbs over a high point carries no more than the flow at which its
 * lowest pressure falls to the liquid's bubble pressure. Past that flow the leg behind the high point runs part full, and
 * the flow stays where the pump, the climb and the line's losses leave the high point at its bubble pressure, however far
 * the valve opens. A pass that asks the valve for more has no root as a liquid: the Newton drives the high point to the
 * box's pressure floor at every step size, and the island held for good.
 *
 * <p>So a pass that failed with a junction of the valve's run on the floor ({@link #throttle}) is solved again with the valve
 * regulating the flow that keeps every junction of its run {@link #MARGIN} over its bubble pressure ({@link #carries}): the
 * flow the part-full leg passes, with the pressure it would lose there taken across the valve. The run is the unbranched
 * line that ends at the valve, up to its first node that is no junction ({@link #run}); a pump may stand in it.
 *
 * <p>The case: the vacuum column's feed, 473 K residue lifted 28 m by its charge pump over a heater inlet 19 m above the
 * column's nozzle into 14.7 kPa. A column that starts asks for up to twice its design feed; the line carries 137 kg/s, and
 * 150 or 250 kg/s asked of it held the feed line at every retry.
 *
 * <p>One per solver ({@code PassiveStepSolver.lines}). The flows are one solve's ({@link #begin}); no saved field holds them.
 */
final class LineCapacity {
    /** The pressure the run keeps over its bubble pressure, Pa: 0.13 m of oil. The laws are summed on the pass's seeds, and
     * the converged point's densities and losses may differ from those. On the case above it is 0.4 % of the flow. */
    static final double MARGIN=1000;
    /** Solves of one valve's line in one solve, and the share of the last flow each repeat may ask for at most. */
    private static final int TRIES=4;private static final double REPEAT_SHARE=.97;
    private final PassiveStepSolver solver;
    private final FluidThermodynamics model;
    /** Per connection, the most its flow valve may ask in this solve, kg/s; infinite where its line set no limit. */
    private double[] most=new double[0];
    private int tries;
    LineCapacity(PassiveStepSolver solver,FluidThermodynamics model){this.solver=solver;this.model=model;}
    /** Starts a solve of {@code edges} connections with no line limited. */
    void begin(int edges){most=new double[edges];Arrays.fill(most,Double.POSITIVE_INFINITY);tries=0;}
    /** The mass flow {@code valve} on connection {@code edge} regulates in this solve: its target at {@code density}, or what its line carries where that is less. */
    double target(int edge,FlowControl.Valve valve,double density) {
        double asked=valve.targetMassFlow(density);
        return edge<most.length&&most[edge]<asked?most[edge]:asked;
    }
    /** The point a pass starts again from: its connections' flows, kg/s, and its nodes' states. */
    record Start(double[] flows,List<FluidThermodynamics.State> seeds) {}
    /**
     * The point a failed pass starts again from, its first flow valve whose run the iterate holds within one flash step of
     * the box's floor set to regulate what its line carries; null where there is none, where its run cannot be read, or where
     * the line carries nothing. The run starts at that flow and at the pressures it leaves there, each junction its own split
     * at its pressure: the seeds may be those of the line wide open, boiled empty at its high point. {@code trial} are the
     * failed iterate's flows, which the other connections keep.
     */
    Start throttle(StepEquations equations,List<FlowControl.Mode> modes,boolean[] closed,List<FluidThermodynamics.State> seeds,
                      List<FluidThermodynamics.State> iterate,double[] trial,Runnable checkpoint) {
        if(tries>=TRIES)return null;
        var graph=equations.graph;
        for(int e=0;e<modes.size();e++) {
            var mode=modes.get(e);
            if(closed[e]||mode!=FlowControl.Mode.VALVE_OPEN&&mode!=FlowControl.Mode.VALVE_REGULATING||!ControlConstraints.flowRegulator(graph,e)||solver.constants.standing.get(e)
                    ||!Double.isNaN(equations.fixedOpenings[e])||equations.mixed(e))continue;
            var run=run(graph,e,closed);
            if(run.stream().anyMatch(leg->graph.pipes().get(leg.edge).control() instanceof FlowControl.Mover&&modes.get(leg.edge)!=FlowControl.Mode.MOVER_LAW&&modes.get(leg.edge)!=FlowControl.Mode.PUMP_SUCTION_LIMIT))continue;
            if(run.stream().noneMatch(leg->floored(graph,iterate,leg.from)||floored(graph,iterate,leg.to)))continue;
            var pipe=graph.pipes().get(e);
            double asked=((FlowControl.Valve)pipe.control()).targetMassFlow(PortStreams.endDensity(model,seeds.get(pipe.first()),pipe.firstPort(),pipe.volume()));
            double flow=carries(graph,run,seeds,leastPressures(graph,run,seeds,checkpoint),Math.min(asked,most[e]*REPEAT_SHARE));
            if(!(flow>0)||flow>=asked&&mode==FlowControl.Mode.VALVE_REGULATING)continue;
            tries++;most[e]=flow;modes.set(e,FlowControl.Mode.VALVE_REGULATING);
            double[] start=trial.clone(),pressures=pressures(graph,run,seeds,flow);start[e]=flow;var states=new ArrayList<>(seeds);
            // Below the flow at which a pump sits on its suction limit it is on its law ({@link DeviceModes#lawBelowSuctionLimit}).
            for(var leg:run) {
                start[leg.edge]=leg.from==graph.pipes().get(leg.edge).first()?flow:-flow;
                if(modes.get(leg.edge)==FlowControl.Mode.PUMP_SUCTION_LIMIT)modes.set(leg.edge,FlowControl.Mode.MOVER_LAW);
                var seed=seeds.get(leg.to);
                var own=seed.mass()>0?solver.seeding.flashAt(PhaseLayout.totalAmounts(seed),seed,pressures[leg.to],seed,0,checkpoint):null;
                if(own!=null)states.set(leg.to,own);
            }
            return new Start(start,states);
        }
        return null;
    }
    private static boolean floored(PassiveNetwork graph,List<FluidThermodynamics.State> iterate,int node) {
        return graph.reservoirs().get(node).junction()&&iterate.get(node).pressure()<NumericalBox.MINIMUM_PRESSURE*StartSeeds.FLASH_STEP;
    }
    /** One connection of a run, walked from node {@code from} to node {@code to}. */
    record Leg(int edge,int from,int to) {}
    /**
     * The run that ends at valve {@code valve}, in the flow's order: from the first node up the line that is no junction,
     * through junctions with one other open connection each. Empty where the line branches, or where it holds a device other
     * than a mover that pumps toward the valve.
     */
    static List<Leg> run(PassiveNetwork graph,int valve,boolean[] closed) {
        var run=new ArrayDeque<Leg>();int at=graph.pipes().get(valve).first(),from=valve;
        while(graph.reservoirs().get(at).junction()&&run.size()<graph.pipes().size()) {
            int next=-1;
            for(int e=0;e<graph.pipes().size();e++) {
                var pipe=graph.pipes().get(e);if(e==from||closed[e]||pipe.first()!=at&&pipe.second()!=at)continue;
                if(next>=0)return List.of();
                next=e;
            }
            if(next<0)return List.of();
            var pipe=graph.pipes().get(next);boolean forward=pipe.second()==at;
            if(!(pipe.control() instanceof FlowControl.Passive)&&!(pipe.control() instanceof FlowControl.Mover&&forward))return List.of();
            int up=forward?pipe.first():pipe.second();run.addFirst(new Leg(next,up,at));at=up;from=next;
        }
        return graph.reservoirs().get(at).junction()?List.of():List.copyOf(run);
    }
    /**
     * Per node, the least pressure the run may stand at: a junction's bubble pressure ({@link StartSeeds#bubblePressure}, read up
     * to the pressure it stands at with no flow) plus {@link #MARGIN}, and the box's floor for every other node. A junction
     * behind a heat side that holds vapour boils there by design and limits nothing. One before it carries the liquid the run
     * took in, whatever its seed holds: the start of a wide open line lays its high point out boiled empty and cold.
     */
    private double[] leastPressures(PassiveNetwork graph,List<Leg> run,List<FluidThermodynamics.State> seeds,Runnable checkpoint) {
        double[] least=new double[seeds.size()],rest=pressures(graph,run,seeds,0);Arrays.fill(least,NumericalBox.MINIMUM_PRESSURE);boolean heated=false;
        var taken=seeds.get(run.getFirst().from);
        for(var leg:run) {
            var seed=seeds.get(leg.to);heated|=graph.pipes().get(leg.edge).heat()!=null;
            if(heated&&seed.vaporVolume()>0||!(seed.mass()>0)||!(rest[leg.to]>NumericalBox.MINIMUM_PRESSURE))continue;
            if(!heated&&taken.mass()>0&&!(taken.vaporVolume()>0))seed=taken;
            double bubble=solver.seeding.bubblePressure(PhaseLayout.totalAmounts(seed),seed,NumericalBox.MINIMUM_PRESSURE,rest[leg.to],checkpoint);
            least[leg.to]=(bubble<Double.POSITIVE_INFINITY?bubble:NumericalBox.MINIMUM_PRESSURE)+MARGIN;
        }
        return least;
    }
    /** The most flow, kg/s and at most {@code asked}, at which every junction of {@code run} stands at its {@code least} pressure or above; 0 where none does. */
    double carries(PassiveNetwork graph,List<Leg> run,List<FluidThermodynamics.State> seeds,double[] least,double asked) {
        if(stands(graph,run,seeds,least,asked))return asked;
        double low=0,high=asked;
        for(int k=0;k<50;k++){double flow=(low+high)/2;if(stands(graph,run,seeds,least,flow))low=flow;else high=flow;}
        return low;
    }
    /** Whether the run holds its {@code least} pressures at {@code flow}. */
    private boolean stands(PassiveNetwork graph,List<Leg> run,List<FluidThermodynamics.State> seeds,double[] least,double flow) {
        double[] pressures=pressures(graph,run,seeds,flow);
        for(var leg:run)if(!(pressures[leg.to]>=least[leg.to]))return false;
        return !run.isEmpty();
    }
    /** The pressures {@code flow} leaves at the run's nodes, Pa, by node: each connection's own laws, summed down the line from its first node's pressure on {@code seeds}. */
    private double[] pressures(PassiveNetwork graph,List<Leg> run,List<FluidThermodynamics.State> seeds,double flow) {
        double[] at=new double[seeds.size()];double pressure=Double.NaN;
        for(var leg:run) {
            var pipe=graph.pipes().get(leg.edge);var port=pipe.portAt(leg.from);var stream=seeds.get(leg.from);
            if(Double.isNaN(pressure))pressure=PortStreams.endPressure(model,graph.reservoirs().get(leg.from),port,stream);
            double density=PortStreams.endDensity(model,stream,port,pipe.volume());
            if(pipe.control() instanceof FlowControl.Mover)pressure+=solver.lawRise(graph,leg.edge,flow/density,solver.suctions.riseDensity(leg.edge,density),pressure);
            pressure-=pipe.pressureDrop(flow,density,solver.endViscosity(leg.from,stream,port,pipe.volume()))
                    +density*GRAVITY*(graph.reservoirs().get(leg.to).elevation()-graph.reservoirs().get(leg.from).elevation());
            at[leg.to]=pressure;
        }
        return at;
    }
}
