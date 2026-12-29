package com.wormzjl.icheme.science.fluid.network;

import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.GRAVITY;
import static com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.forwardForbidden;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.*;

/**
 * The device active set of a step solve: each pump's and valve's mode at the solve's start ({@link #initialModes}, the
 * carry's tests {@link #shutoffMargin} and {@link #moverBounds}), the one statement of the transitions at a converged
 * point ({@link #nextMode}, with the band its tests read, {@link #shutoffBand}, and the head a closed mover must beat,
 * {@link #demand}), the pumps that return to their law with a flow valve that opens ({@link #lawBehindOpening}), the series rule of a pressure valve beside a flow regulator ({@link #regulatesInSeries},
 * {@link #regulating}), and the changes a failed pass makes ({@link #cavitates}, {@link #openForLevel}, {@link #openStarved}, {@link #openFailedRegulators}, {@link #shutReversed}). One per solver
 * ({@code PassiveStepSolver.devices}), built with it; it reads the solve constants, the suction readings and the movers'
 * laws through {@code solver} and holds no state of its own: the modes are the solve's (S-01, batch
 * 2026-11-13-codebase-review, D-S5: moved out of the solver with every body unchanged but its qualifiers, and two
 * {@code StepEquations.Transport} density reads by the record's accessor).
 */
final class DeviceModes {
    /** The solver whose devices these are: its solve constants, its suction readings and its movers' laws. */
    private final PassiveStepSolver solver;
    /** The solver's thermodynamics, the same object. */
    private final FluidThermodynamics model;
    DeviceModes(PassiveStepSolver solver,FluidThermodynamics model){this.solver=solver;this.model=model;}
    /**
     * The device mode the pass loop moves connection {@code i} to from {@code mode} at a converged point ({@code flow},
     * {@code head}, the node {@code states}, the first node's state {@code up} and what its first end draws, {@code suction});
     * {@code mode} itself when the point holds it. The one statement of the pump and valve transitions, read by the pass
     * loop and by {@link PassiveStepSolver#polishRefusedPoint}, which must accept a point only where the pass loop would.
     */
    /**
     * Owner decision of 2026-11-02 ("Lower target wins") where a pressure valve and a flow regulator carry one flow ({@link
     * ControlConstraints#series}; batch 2026-11-11-valve-followups, item 3) and the regulator stands downstream of the valve
     * ({@link ControlConstraints#opposes}): with both regulating, the pressure valve holding
     * its first node and the flow regulator the flow, their junction's pressure is in no row and the pass is singular. So
     * the lower flow wins one change at a time (decision A272): where connection {@code edge} would move to {@code next} and
     * regulate while a connection of the other kind in its series regulates, that one stands open instead. A pressure valve
     * then holds its node and the flow valve passes less than its target, or the flow valve holds its target and the
     * pressure valve stands wide open, its node rising above its set pressure. Returns the valve to open, {@code edge}
     * itself where that is a pressure valve beside a running set-flow mover (a mover cannot stand open), or -1.
     */
    int regulatesInSeries(PassiveNetwork graph,List<FlowControl.Mode> modes,int edge,FlowControl.Mode next) {
        int[] series=solver.constants.series;
        if(series==null||series.length!=modes.size()||series[edge]<0||!regulating(graph,edge,next)||regulating(graph,edge,modes.get(edge)))return -1;
        boolean pressure=ControlConstraints.pressureRegulator(graph,edge);
        for(int e=0;e<modes.size();e++) {
            if(e==edge||series[e]!=series[edge]||ControlConstraints.pressureRegulator(graph,e)==pressure||!regulating(graph,e,modes.get(e))
                    ||!ControlConstraints.opposes(graph,pressure?edge:e,pressure?e:edge))continue;
            return graph.pipes().get(e).control() instanceof FlowControl.Valve?e:pressure?edge:-1;
        }
        return -1;
    }
    /**
     * Whether a mover {@code mover} that a converged point runs backwards keeps its law, for the pressure valve that feeds it ({@link ControlConstraints#opposes}) shuts
     * (batch 2026-12-25-amine-absorption): the valve regulates and the same flow runs back through it. Its set asks for the gas, and the mover only passes it on; shut, the
     * mover would leave the valve holding its first node with no flow to do it by, a pass with no root, and open, the valve would take turns with its own set.
     */
    private static boolean askedBack(StepEquations equations,double[] x,List<FlowControl.Mode> modes,int mover) {
        for(int e=0;e<modes.size();e++)
            if(modes.get(e)==FlowControl.Mode.VALVE_REGULATING&&ControlConstraints.pressureRegulator(equations.graph,e)&&equations.flow(e,x[equations.edgeOffset+e],equations.cachedTransport)<-1e-10
                    &&ControlConstraints.opposes(equations.graph,e,mover))return true;
        return false;
    }
    /**
     * Option E1 of START_HOLD_REVIEW.md (batch 2026-11-16-review-plant-sizing), beside {@link #regulatesInSeries}: the pump
     * that returns to its law in the same change as flow valve {@code edge} goes to {@code next}, or -1. A pump's suction
     * limit, {@code max(E, pv + bd(Q))} ({@link MoverSuction#suctionLimit}), does not fall as its flow falls, and its suction
     * pressure does not fall either (its suction line's loss shrinks, and no other device changes mode in the same pass,
     * decision A272). So below the flow at which a pump sits on its suction limit its suction stands at or above its floor
     * and the pump is on its law. The pump is the one on {@code PUMP_SUCTION_LIMIT} that carries one flow with the valve by
     * the junction balances ({@link ControlConstraints#inSeries}), where the valve's change to {@code VALVE_REGULATING} is due
     * and its target, as a mass flow at {@code density}, lies below the pump's converged flow {@code flows}. A valve set to
     * 167 kg/s behind a crude pump on its limit at 216 kg/s otherwise regulated with the pump still on its limit, a pass with
     * no root (its limit 138 kPa, its suction line 149.85 kPa), and the valve opened, regulated and cycled.
     */
    static int lawBelowSuctionLimit(PassiveNetwork graph,List<FlowControl.Mode> modes,int edge,FlowControl.Mode next,double[] flows,double density) {
        if(next!=FlowControl.Mode.VALVE_REGULATING||!(graph.pipes().get(edge).control() instanceof FlowControl.Valve valve)||valve.pressureControl()||valve.bare())return -1;
        double target=valve.targetMassFlow(density);
        for(int e=0;e<modes.size();e++)
            if(modes.get(e)==FlowControl.Mode.PUMP_SUCTION_LIMIT&&target<flows[e]&&ControlConstraints.inSeries(graph,e,edge))return e;
        return -1;
    }
    /** Whether connection {@code e} in {@code mode} fixes what it regulates: a valve regulating, or a set-flow mover on its law (its displacement on its supply's density, {@link MoverSuction#riseDensity}) or closed (no flow). */
    static boolean regulating(PassiveNetwork graph,int e,FlowControl.Mode mode) {
        return graph.pipes().get(e).control() instanceof FlowControl.Valve?mode==FlowControl.Mode.VALVE_REGULATING:mode==FlowControl.Mode.CLOSED||mode==FlowControl.Mode.INLET_WRONG_PHASE;
    }
    FlowControl.Mode nextMode(StepEquations equations,double[] x,List<FlowControl.Mode> modes,int i,FlowControl.Mode mode,double flow,double head,List<FluidThermodynamics.State> states,
                                      FluidThermodynamics.State up,StepEquations.Transport suction,double tolerance) {
        var graph=equations.graph;var pipe=graph.pipes().get(i);double rho=suction.density();var next=mode;
        // Owner decision of 2026-11-10 (option A, batch 2026-11-10-custom-shader-system): a closed device never reopens toward
        // a flow its own end forbids, a discharge into a generator or a suction from a void: it can never deliver there, so it
        // stands dead-headed. Bundled random 575's pump into a 254 kPa gas generator reopened on its rise every step, stalled
        // its Newton on the law (its suction junction pulled to 75 kPa) and closed again, 4 to 8 passes a step, and the step
        // controller cut the steps to 6 ms until the island held on its wall deadline.
        if(mode==FlowControl.Mode.CLOSED&&forwardForbidden(graph,pipe))return FlowControl.Mode.CLOSED;
        if(pipe.control() instanceof FlowControl.Mover pump) {
            double band=shutoffBand(equations.pressureScales[i],tolerance);
            // A mover on its own law (batch 2026-11-03-rotating-machinery): it closes on a reverse drive (its check valve; the
            // curve itself reaches zero flow at its shutoff, owner decision D12), opens where its rise at
            // no flow beats the demand (a set-flow pump's rise on its supply, {@link MoverSuction#riseDensity}), goes on its suction limit
            // where its law holds its suction below its floor at its flow, the vapour pressure of the liquid it draws and its
            // breakdown NPSH (owner decisions D59 (4), D14 and D20 Q11 A, {@link MoverSuction#suctionLimit}), and
            // leaves it where its law cannot hold the point the suction line delivers.
            // Owner decision D16 A: a vapour-locked pump ({@link MoverSuction#vapourLocks}, one fact per solve on the start states) is
            // closed, whatever its mode and its rise, and never reopens in the solve; any other pump the converged point holds
            // below its floor goes on its suction limit, never closed for vapour lock. Read on the pass's point, D15's test
            // disagreed with itself: bundled random 575 and cold random 181 reopened a pump on its closed converged point
            // (+117 kPa and +400 Pa of suction head) and closed it again on the failed iterate its own law drained (the
            // supplier pulled to 7 to 73 kPa and 14 to 28 kPa), an active-set cycle (D15_HOLDS_REVIEW.md).
            if(pump.targetVolumeFlow()==0||solver.suctions.vapourLocked(i))next=FlowControl.Mode.CLOSED;
            else if(mode==FlowControl.Mode.MOVER_LAW&&flow<-1e-10)next=askedBack(equations,x,modes,i)?mode:FlowControl.Mode.CLOSED;
            else if(mode==FlowControl.Mode.CLOSED&&solver.riseLimit(graph,i,solver.suctions.riseDensity(i,rho),states.get(pipe.first()).pressure())-demand(graph,i,states,rho)>band)next=FlowControl.Mode.MOVER_LAW;
            else if(mode==FlowControl.Mode.MOVER_LAW&&pump.liquid()&&solver.suctions.starved(equations,i,states,flow/rho,band))next=FlowControl.Mode.PUMP_SUCTION_LIMIT;
            else if(mode==FlowControl.Mode.PUMP_SUCTION_LIMIT&&flow<-1e-10)next=FlowControl.Mode.CLOSED;
            else if(mode==FlowControl.Mode.PUMP_SUCTION_LIMIT&&solver.lawResidual(graph,i,flow/rho,head,solver.suctions.riseDensity(i,rho),states.get(pipe.first()).pressure())>band)next=FlowControl.Mode.MOVER_LAW;
        }else if(pipe.control() instanceof FlowControl.Valve valve) {
            if(!Double.isNaN(equations.fixedOpenings[i]))return equations.fixedOpenings[i]==0?FlowControl.Mode.CLOSED:FlowControl.Mode.VALVE_CONFLICT;
            if(valve.bare())return FlowControl.Mode.VALVE_OPEN;
            if(!valve.pressureControl()) {
                double planned=solver.lines.target(i,valve,rho);boolean stands=solver.constants.standing.get(i);
                if(planned==0&&!stands)return FlowControl.Mode.CLOSED;
                // HEAT_CONTROL_PLAN.md section 10, stage 2: a fitted bypass's regulating valve is tested on the flow its row asks of its
                // leg at this point (StepEquations#mixTarget): open where that is more than the open valve passes, shut where it is
                // less than nothing.
                double mixed=equations.mixTarget(i,x);boolean row=!Double.isNaN(mixed);
                double target=row?mixed:planned,band=Math.max(1e-10,1e-8*Math.abs(target));
                if(mode==FlowControl.Mode.VALVE_REGULATING) {
                    if(flow<-band)return FlowControl.Mode.CLOSED;
                    if(head<-.01||target>equations.capLimit(i,0,equations.cachedTransport[pipe.first()])*(1+1e-8))return FlowControl.Mode.VALVE_OPEN;
                } else if(mode==FlowControl.Mode.VALVE_OPEN) {
                    if(flow<-band)return FlowControl.Mode.CLOSED;
                    return flowValve(stands&&!overItsSet(graph,modes,equations.boundaryClosed,i,flow,target),flow,target);
                } else if(mode==FlowControl.Mode.CLOSED&&head>.01) {
                    // Batch 2026-11-23-drum-island-hold (K1): a closed valve with a target reopens regulating where its line, open
                    // on this closed point's pressures, would pass more than the target, and open where it would pass less. Open
                    // first, a column outlet starting again from 2.5 bar into a header at rest was solved at the 147 kg/s its
                    // open line passes before it might regulate its 5.46 kg/s, and that pass failed at every step size.
                    if(row&&!(target>band))return FlowControl.Mode.CLOSED;
                    double open=solver.lawFlow(graph,pipe,states.get(pipe.first()).pressure(),states.get(pipe.second()).pressure());
                    return flowValve(stands,open,target);
                }
                return next;
            }
            if(mode==FlowControl.Mode.VALVE_REGULATING&&flow<-1e-10)next=FlowControl.Mode.CLOSED;
            else if(mode==FlowControl.Mode.VALVE_REGULATING&&flow>equations.capLimit(i,0,equations.cachedTransport[pipe.first()])*(1+1e-8))next=FlowControl.Mode.VALVE_OPEN;
            else if(mode==FlowControl.Mode.VALVE_REGULATING&&head<-.01)next=FlowControl.Mode.VALVE_OPEN;
            else if(mode==FlowControl.Mode.VALVE_OPEN&&flow<-1e-10)next=FlowControl.Mode.CLOSED;
            else if(mode==FlowControl.Mode.VALVE_OPEN&&!graph.reservoirs().get(pipe.first()).fixed()&&up.pressure()<valve.targetPressure()-.01&&flow>1e-10)next=FlowControl.Mode.VALVE_REGULATING;
            else if(mode==FlowControl.Mode.CLOSED&&up.pressure()>valve.targetPressure()+.01&&head>.01)next=FlowControl.Mode.VALVE_REGULATING;
        }
        return next;
    }
    /**
     * What a flow valve with a target does where its line, wide open, passes {@code open}, kg/s: it regulates where that is more
     * than its target and stands open where it is not, or where the junction balances fix its flow ({@code stands}). The one
     * statement for a solve's pass ({@link #nextMode}) and for the mint's balance ({@link #heldToTheirSets}).
     */
    private static FlowControl.Mode flowValve(boolean stands,double open,double target) {
        return !stands&&open>target+Math.max(1e-10,1e-8*Math.abs(target))?FlowControl.Mode.VALVE_REGULATING:FlowControl.Mode.VALVE_OPEN;
    }
    /**
     * Whether valve {@code edge}, which stands open behind the others' sets ({@link ControlConstraints#standing}) and passes {@code flow}, does so over
     * its set {@code target}, kg/s (batch 2026-12-25-amine-absorption, NETWORK_FAULTS_REVIEW.md section 44). The choice of who stands reads the graph alone, as if every
     * other valve passed its set. What a shut one leaves out, and what an open one passes short of its set, is asked of the valve that stands: one purge of a hydrogen main gave a
     * plant all it asked for, 1.27 times the purge's set, while the main's three other supplies stood shut. Read on the pass's own {@code modes}: a shut line carries
     * nothing and a regulating valve its set. Where these fix the valve's flow at its set or under it, it is not over it but by the solve's rounding.
     */
    private static boolean overItsSet(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] closed,int edge,double flow,double target) {
        if(!(flow>target+Math.max(1e-10,1e-8*Math.abs(target))))return false;
        double fixed=ControlConstraints.fixedFlow(graph,edge,setFlows(graph,modes,closed));
        return Double.isNaN(fixed)||fixed>target*(1+LEVEL_BALANCE)+1e-10;
    }
    /** What the {@code modes} set of each connection's flow, kg/s: nothing through a shut one, its set through a valve that regulates a mass flow; NaN for the others. */
    private static double[] setFlows(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] closed) {
        double[] set=new double[modes.size()];
        for(int e=0;e<set.length;e++)set[e]=PassiveStepSolver.closedEdge(modes.get(e),closed[e])?0
                :modes.get(e)==FlowControl.Mode.VALVE_REGULATING&&graph.pipes().get(e).control() instanceof FlowControl.Valve valve&&!valve.bare()&&valve.massControl()?valve.targetMassFlow(1):Double.NaN;
        return set;
    }
    /** The regulating flow valve other than {@code but} that the flows the {@code modes} set leave less than its set; -1 for none. */
    private static int shortOfItsSet(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] closed,int but) {
        double[] set=setFlows(graph,modes,closed);
        for(int e=0;e<set.length;e++)if(e!=but&&modes.get(e)==FlowControl.Mode.VALVE_REGULATING&&set[e]>0&&ControlConstraints.fixedFlow(graph,e,set)<set[e]*(1-LEVEL_BALANCE))return e;
        return -1;
    }
    /**
     * Whether the flow valves that regulate in the {@code accepted} modes of the step before go on doing so, though the choice of who stands names one of them: each
     * valve they leave open still gets no more than its set. Laid open again at every step, the one that was found over its set was found so again.
     */
    boolean setsHold(PassiveNetwork graph,List<FlowControl.Mode> accepted,boolean[] closed) {
        double[] set=setFlows(graph,accepted,closed);boolean open=false;
        for(int e=0;e<set.length;e++)if(accepted.get(e)==FlowControl.Mode.VALVE_OPEN&&graph.pipes().get(e).control() instanceof FlowControl.Valve valve&&!valve.bare()&&valve.massControl()) {
            double target=valve.targetMassFlow(1),fixed=ControlConstraints.fixedFlow(graph,e,set);
            if(!(fixed<=target*(1+LEVEL_BALANCE)+1e-10))return false;
            open=true;
        }
        return open;
    }
    /**
     * Moves each open or regulating flow valve of {@code modes} to what it does on the mint's balance {@code start}
     * ({@link #flowValve}): an open one on the flow the balance gives it, a regulating one on what its line would pass wide open
     * between the balanced ends. Whether any moved. {@code stands} is {@link ControlConstraints#standing}. A regulating valve
     * opens only where the sets at its ends converged ({@link BalanceStart.Start#balanced}; the others say nothing of it): a gas loop's make-up valve into a drum still empty took turns on two that did not,
     * its first end at 59 bar on the open one and drained to 0.3 bar on the regulating one.
     */
    boolean heldToTheirSets(BalanceStart.Start start,List<FlowControl.Mode> modes,boolean[] closed,BitSet stands) {
        var graph=start.graph();boolean moved=false;
        for(int e=0;e<modes.size();e++) {
            var mode=modes.get(e);var pipe=graph.pipes().get(e);
            if(closed[e]||mode!=FlowControl.Mode.VALVE_OPEN&&(mode!=FlowControl.Mode.VALVE_REGULATING||!start.balanced()[e])||!ControlConstraints.flowRegulator(graph,e))continue;
            double target=solver.lines.target(e,(FlowControl.Valve)pipe.control(),PortStreams.endDensity(model,graph.reservoirs().get(pipe.first()).state(),PortEnd.first(graph,pipe)));
            double open=mode==FlowControl.Mode.VALVE_OPEN?start.transported()[e]:solver.initialMassFlow(graph,pipe);
            var next=flowValve(stands.get(e),open,target);
            // A valve that stands and is over its set changes places with one the balance then leaves short of its own: a balance opens none by itself.
            if(next==mode&&mode==FlowControl.Mode.VALVE_OPEN&&overItsSet(graph,modes,closed,e,open,target)) {
                modes.set(e,FlowControl.Mode.VALVE_REGULATING);int other=shortOfItsSet(graph,modes,closed,e);
                if(other>=0){modes.set(other,FlowControl.Mode.VALVE_OPEN);moved=true;}else modes.set(e,mode);
                continue;
            }
            if(next!=mode){modes.set(e,next);moved=true;}
        }
        return moved;
    }
    /**
     * Owner decision D59 (4) on a failed Newton: the first pump on its law whose suction the last iterate
     * holds below the vapour pressure ({@link MoverSuction#starved}, by more than {@link #shutoffBand}) is put on its suction
     * limit; true if one was. The mode is part of the cycle key, so the sequence stays finite. Owner decision D16 A: the
     * iterate is never read for vapour lock, a point the pump's own law drained (575's and 181's failed iterates pulled the
     * supplier below its floor and closed a pump the closed point then reopened); a vapour-locked pump ({@link MoverSuction#vapourLocks})
     * is closed for the whole solve and never on its law here.
     *
     * <p>One that has just come back to its law ({@code returned}, -1 for none) because a converged pass on its suction limit left its head short of what the line asks has neither
     * root on the fluid at its suction: its law pulls that under its floor, and at the floor it cannot lift. It passes nothing, its check valve shuts and it stands bound by the gas,
     * vapour-locked for the rest of the solve (batch 2026-12-25-amine-absorption, COLUMN_FAULTS_REVIEW.md section 14: the first oil on a leg of water boils it).</p>
     */
    boolean cavitates(StepEquations equations,double[] last,List<FlowControl.Mode> modes,boolean[] boundaryClosed,double tolerance,int returned) {
        List<FluidThermodynamics.State> states=null;
        for(int i=0;i<modes.size();i++) {
            var mode=modes.get(i);
            if(boundaryClosed[i]||mode!=FlowControl.Mode.MOVER_LAW||!(equations.graph.pipes().get(i).control() instanceof FlowControl.Mover liquid&&liquid.liquid()))continue;
            if(states==null)try{states=equations.states(last);}catch(IllegalArgumentException outsideDomain){return false;}
            // The iterate's own suction volume flow, as the row reads it (owner decision D20 Q11 A, {@link MoverSuction#suctionLimit}).
            int a=equations.graph.pipes().get(i).first();double flow=equations.flow(i,last[equations.edgeOffset+i],equations.cachedTransport);
            if(solver.suctions.starved(equations,i,states,flow/equations.drawn(i,0,equations.cachedTransport[a],flow).density(),shutoffBand(equations.pressureScales[i],tolerance)))
            {
                if(i==returned){solver.suctions.lock(i);modes.set(i,FlowControl.Mode.CLOSED);}else modes.set(i,FlowControl.Mode.PUMP_SUCTION_LIMIT);
                return true;
            }
        }
        return false;
    }
    /** How far the closed mover on connection {@code edge} out-rises, at no flow, what its ends ask on the step's start
     * states: its rise limit ({@link MoverSuction#riseDensity}) less the discharge end's pressure over the suction end's and the static
     * column between them (Pa). */
    double shutoffMargin(PassiveNetwork graph,int edge) {
        var pipe=graph.pipes().get(edge);var a=graph.reservoirs().get(pipe.first());var b=graph.reservoirs().get(pipe.second());
        double suction=PortStreams.endDensity(model,a.state(),PortEnd.first(graph,pipe));
        double lifts=solver.riseLimit(graph,edge,solver.suctions.riseDensity(edge,suction),a.state().pressure()),line=emptyLine(graph,edge,a.state(),suction);
        if(!Double.isNaN(line))return lifts-line;
        return lifts-(PortStreams.columnEndPressure(model,b,pipe.secondPort(),b.state(),suction)-PortStreams.columnEndPressure(model,a,pipe.firstPort(),a.state(),suction)
                +suction*GRAVITY*(b.elevation()-a.elevation()));
    }
    /** Whether pressure valve {@code edge}, open or regulating, passes {@code flow} back though its first end stands under its set: it holds a pressure there by letting out, and lets nothing in. */
    static boolean letsBack(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed,int edge,double flow,List<FluidThermodynamics.State> states) {
        return flow<-1e-10&&!boundaryClosed[edge]&&(modes.get(edge)==FlowControl.Mode.VALVE_OPEN||modes.get(edge)==FlowControl.Mode.VALVE_REGULATING)&&ControlConstraints.pressureRegulator(graph,edge)
                &&states.get(graph.pipes().get(edge).first()).pressure()<((FlowControl.Valve)graph.pipes().get(edge).control()).targetPressure();
    }
    /** What each connection's series passes at most on its set-flow movers' laws ({@link ControlConstraints#moverBounds}):
     * a mover's set flow at its suction stream's density on {@code graph}'s states (kg/s). */
    double[] moverBounds(PassiveNetwork graph) {
        return ControlConstraints.moverBounds(graph,e->{var pipe=graph.pipes().get(e);
            return ((FlowControl.Mover)pipe.control()).targetVolumeFlow()*PortStreams.endDensity(model,graph.reservoirs().get(pipe.first()).state(),PortEnd.first(graph,pipe));});
    }
    /** Sets every regulating flow valve that {@link InletPhase#starved} finds without stock on {@code graph} (the solve's
     * input graph; {@code emptying} the vessels this pass runs dry, or null) to open; whether any was. */
    static boolean openStarved(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] emptying) {
        boolean changed=false;
        for(int edge=0;edge<modes.size();edge++)
            if(modes.get(edge)==FlowControl.Mode.VALVE_REGULATING&&graph.pipes().get(edge).control() instanceof FlowControl.Valve valve&&!valve.pressureControl()
                    &&InletPhase.starved(graph,edge,node->emptying!=null&&emptying[node])){modes.set(edge,FlowControl.Mode.VALVE_OPEN);changed=true;}
        return changed;
    }
    /**
     * A failed pass whose modes state every flow into and out of a set of junctions (batch 2026-12-23-test-world-hydroprocessing,
     * fault 42): the set is a pocket ({@link PassiveStepSolver#pockets}) between regulating flow valves, set-flow movers that give into it and shut connections, so its mass
     * has no root unless the set flows balance, and nothing states its pressure. In the plant the pressure moves until a valve
     * stands wide open: it falls where the outlets ask for more than the inlets bring, so an outlet opens, the one into the
     * highest pressure; it rises where they ask for less, so an inlet opens, the one from the lowest. That valve passes what
     * the others leave it, less than its set. A pressure that rises opens a shut pressure valve first, the one with the lowest set, where
     * that set lies under the inlet's pressure (batch 2026-12-25-amine-absorption: a hydrogen header between its compressors and its users,
     * whose spillback stayed shut). What such a valve lets go may come back to the same movers' suction and leaves the balance as it was: so the
     * same is asked of each group joined through movers and pressure valves too ({@link #groups}). A group's pressure that falls shuts such a valve
     * first, the one with the highest set: regulating, it states a pressure that nothing in the group can hold up. It opens next a one-way line into
     * the group that the solve shut on the pressures it started from ({@code startClosed}), the one from the highest pressure, before an outlet into a lower one:
     * the header's import, shut behind its check valve while the unit gave enough.
     * The group is asked first: what a mover gives a pocket is its displacement only once what reaches its suction is settled. {@code last} is the
     * failed iterate, which may have left its start by nothing: a regulating valve counts with its set flow, a volume in the fluid the pass started with and not in the one the
     * step found there (water that comes for gas is thirty times as much), a mover with the iterate's, about its
     * displacement. Whether a valve was moved.
     */
    boolean openForLevel(StepEquations equations,double[] last,List<FlowControl.Mode> modes,boolean[] boundaryClosed,boolean[] startClosed) {
        return openForLevel(equations,last,Arrays.copyOfRange(last,equations.edgeOffset,equations.edgeOffset+modes.size()),modes,boundaryClosed,startClosed);
    }
    /**
     * The same before a pass whose sets alone say that it has no root (batch 2026-12-25-amine-absorption): valves regulate every flow of a set of junctions, and what they
     * let in is not what they let out. Such a pass fails, at the price of several that converge, and its failure says nothing more: a purifier's gas main whose outlet
     * shuts cost each step three. Not asked of a set a mover gives into, or of one that a density decides ({@link #openUnbalanced}'s {@code certain}):
     * a valve that holds a volume flow, or a full fitting, which passes on what its volume does not hold at the pressure it stands at ({@link ConservativeTransport.Emptying}).
     */
    boolean levelHasNoRoot(StepEquations equations,List<FlowControl.Mode> modes,boolean[] boundaryClosed,boolean[] startClosed) {
        boolean regulated=false;for(int edge=0;edge<modes.size()&&!regulated;edge++)regulated=regulatesFlow(equations.graph,modes,boundaryClosed,edge);
        if(!regulated)return false;
        double[] flows=new double[modes.size()];Arrays.fill(flows,Double.NaN);return openForLevel(equations,null,flows,modes,boundaryClosed,startClosed);
    }
    /** {@code last}: the failed iterate; null before a pass, where a fitted bypass's valve and a mover have no flow yet. */
    private boolean openForLevel(StepEquations equations,double @org.jetbrains.annotations.Nullable [] last,double[] flows,List<FlowControl.Mode> modes,boolean[] boundaryClosed,boolean[] startClosed) {
        var graph=equations.graph;
        for(int edge=0;edge<flows.length;edge++)if(regulatesFlow(graph,modes,boundaryClosed,edge)&&(last==null?!equations.mixed(edge):Double.isNaN(equations.mixTarget(edge,last)))) {
            var pipe=graph.pipes().get(edge);
            flows[edge]=solver.lines.target(edge,(FlowControl.Valve)pipe.control(),PortStreams.endDensity(model,equations.seeds.get(pipe.first()),PortEnd.first(graph,pipe)));
        }
        var full=last==null?solver.emptyings:null;
        return openUnbalanced(graph,modes,boundaryClosed,startClosed,flows,groups(graph,modes,boundaryClosed),last==null,full)
                ||openUnbalanced(graph,modes,boundaryClosed,startClosed,flows,PassiveStepSolver.pockets(graph,modes,boundaryClosed,true),last==null,full);
    }
    /**
     * Opens, once a solve ({@code lifted}, per connection, set here), every shut pressure valve out of a pocket ({@link PassiveStepSolver#pockets}) whose
     * pressure the failed iterate has over the valve's set; whether any was. Where the set flows balance, {@link #openForLevel} finds nothing to open, and
     * the pocket's level is only what its movers make of it: a compressor whose suction gives what the valve behind it takes, to 1e-10 of the flow, stood
     * at its own relief rise, 499 bar, where Newton stalled at every step size, past a spillback set at 160 (batch 2026-12-25-amine-absorption,
     * NETWORK_FAULTS_REVIEW.md section 20). The valve opens on the way there, and its line with it ({@link OneWayClosures#reopenLine}).
     */
    static boolean liftForLevel(PassiveNetwork graph,java.util.function.Supplier<List<FluidThermodynamics.State>> iterate,List<FlowControl.Mode> modes,boolean[] boundaryClosed,boolean[] startClosed,boolean[] lifted) {
        List<FluidThermodynamics.State> states=null;int[] pocket=null;boolean changed=false;
        for(int edge=0;edge<modes.size();edge++) {
            if(lifted[edge]||boundaryClosed[edge]||modes.get(edge)!=FlowControl.Mode.CLOSED||!ControlConstraints.pressureRegulator(graph,edge))continue;
            var pipe=graph.pipes().get(edge);
            if(pocket==null)pocket=PassiveStepSolver.pockets(graph,modes,boundaryClosed,true);
            if(pocket[pipe.first()]<0||pocket[pipe.second()]==pocket[pipe.first()]||forwardForbidden(graph,pipe))continue;
            if(states==null)try{states=iterate.get();}catch(IllegalArgumentException outsideDomain){return false;}
            double set=((FlowControl.Valve)pipe.control()).targetPressure();
            if(states.get(pipe.first()).pressure()>set&&set>states.get(pipe.second()).pressure()){modes.set(edge,FlowControl.Mode.VALVE_REGULATING);OneWayClosures.reopenLine(graph,edge,startClosed,boundaryClosed,modes);lifted[edge]=changed=true;}
        }
        return changed;
    }
    /**
     * {@link #openForLevel}'s change on the sets of junctions {@code of}: by node, the index of its set, or -1. {@code certain}: only on a set whose flows are all known
     * and that no density can balance: one whose valves all hold a mass flow or all let in, or all let out, and that has no full fitting ({@code full}, by node; null: none).
     *
     * <p>The valve that stands wide open is the last the moving pressure comes to. One it passes on the way, which the others do without, ends shut: a pressure that rises
     * past what an inlet comes from stops it, and one that falls under what an outlet gives into stops that. A main without an outlet ends at its strongest inlet's pressure, every
     * other inlet shut. A shut valve that the converged point finds with a head opens again ({@link #nextMode}).</p>
     */
    private static boolean openUnbalanced(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed,boolean[] startClosed,double[] flows,int[] of,boolean certain,ConservativeTransport.Emptying @org.jetbrains.annotations.Nullable [] full) {
        double[] net=new double[of.length],through=new double[of.length];boolean[] dense=new boolean[of.length],gives=new boolean[of.length];
        if(full!=null)for(int node=0;node<of.length;node++)if(of[node]>=0&&full[node]!=null&&full[node].volume()>0&&!full[node].stands())gives[of[node]]=true;
        for(int edge=0;edge<modes.size();edge++)if(regulatesFlow(graph,modes,boundaryClosed,edge)||PassiveStepSolver.displaces(graph.pipes().get(edge),modes.get(edge),boundaryClosed[edge])) {
            int from=of[graph.pipes().get(edge).first()],to=of[graph.pipes().get(edge).second()];if(from==to)continue;
            boolean volume=!(graph.pipes().get(edge).control() instanceof FlowControl.ControlValve valve)||valve.source()==FlowControl.ValveSource.VOLUME_FLOW;
            if(from>=0){net[from]-=flows[edge];through[from]+=Math.abs(flows[edge]);dense[from]|=volume;}
            if(to>=0){net[to]+=flows[edge];through[to]+=Math.abs(flows[edge]);dense[to]|=volume;}
        }
        boolean changed=false;
        for(int set=0;set<net.length;set++) {
            if(!(Math.abs(net[set])>LEVEL_BALANCE*through[set])||certain&&(gives[set]||dense[set]&&Math.abs(net[set])<through[set]*(1-LEVEL_BALANCE)))continue;
            for(double left=net[set];;) {
                int opens=-1;double most=0;
                for(int edge=0;edge<modes.size();edge++)if(regulatesFlow(graph,modes,boundaryClosed,edge)) {
                    var pipe=graph.pipes().get(edge);int from=of[pipe.first()],to=of[pipe.second()];
                    if(from==to||(net[set]<0?from:to)!=set)continue;
                    double pressure=net[set]<0?graph.reservoirs().get(pipe.second()).state().pressure():-graph.reservoirs().get(pipe.first()).state().pressure();
                    if(opens<0||pressure>most){opens=edge;most=pressure;}
                }
                int relief=net[set]>0?relief(graph,modes,boundaryClosed,of,set,opens<0?Double.POSITIVE_INFINITY:-most):spillback(graph,modes,boundaryClosed,of,set);
                if(relief>=0){modes.set(relief,net[set]>0?FlowControl.Mode.VALVE_REGULATING:FlowControl.Mode.CLOSED);if(net[set]>0)OneWayClosures.reopenLine(graph,relief,startClosed,boundaryClosed,modes);changed=true;}
                int supply=relief<0&&net[set]<0?supply(graph,modes,boundaryClosed,startClosed,of,set,opens<0?0:most):-1;
                if(supply>=0){boundaryClosed[supply]=startClosed[supply]=false;if(OneWayClosures.bareValve(graph.pipes().get(supply)))modes.set(supply,FlowControl.Mode.VALVE_OPEN);changed=true;}
                else if(relief<0&&opens>=0) {
                    // Without it the others still bring, or take, too much: the pressure goes on past it.
                    double rest=net[set]<0?left+Math.abs(flows[opens]):left-Math.abs(flows[opens]);boolean passed=net[set]<0?rest<-LEVEL_BALANCE*through[set]:rest>LEVEL_BALANCE*through[set];
                    modes.set(opens,passed?FlowControl.Mode.CLOSED:FlowControl.Mode.VALVE_OPEN);changed=true;
                    if(passed){left=rest;continue;}
                }
                break;
            }
        }
        return changed;
    }
    /** The shut pressure valve out of {@code set} that a rising pressure opens first: the lowest set under {@code under}, Pa, and over what it gives into; -1 for none. */
    private static int relief(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed,int[] of,int set,double under) {
        int relief=-1;
        for(int edge=0;edge<modes.size();edge++)if(!boundaryClosed[edge]&&modes.get(edge)==FlowControl.Mode.CLOSED&&graph.pipes().get(edge).control() instanceof FlowControl.Valve valve&&valve.pressureControl()) {
            var pipe=graph.pipes().get(edge);double opensAt=valve.targetPressure();
            if(of[pipe.first()]==set&&of[pipe.second()]!=set&&!forwardForbidden(graph,pipe)&&opensAt<under&&opensAt>graph.reservoirs().get(pipe.second()).state().pressure()){relief=edge;under=opensAt;}
        }
        return relief;
    }
    /** The regulating pressure valve from {@code set} back into it that a falling pressure shuts first: the highest set; -1 for none. */
    private static int spillback(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed,int[] of,int set) {
        int spillback=-1;double most=0;
        for(int edge=0;edge<modes.size();edge++)if(!boundaryClosed[edge]&&modes.get(edge)==FlowControl.Mode.VALVE_REGULATING&&graph.pipes().get(edge).control() instanceof FlowControl.Valve valve&&valve.pressureControl()) {
            var pipe=graph.pipes().get(edge);
            if(of[pipe.first()]==set&&of[pipe.second()]==set&&valve.targetPressure()>most){spillback=edge;most=valve.targetPressure();}
        }
        return spillback;
    }
    /** The line into {@code set} shut on the start's pressures that a falling pressure opens first: the one from the highest pressure over {@code over}, Pa; -1 for none. Once a solve: what a converged point shuts stays shut. */
    private static int supply(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed,boolean[] startClosed,int[] of,int set,double over) {
        int supply=-1;
        for(int edge=0;edge<modes.size();edge++)if(boundaryClosed[edge]&&startClosed[edge]) {
            var pipe=graph.pipes().get(edge);if(!(pipe.control() instanceof FlowControl.Passive)&&!OneWayClosures.bareValve(pipe))continue;
            boolean forward=of[pipe.second()]==set;if(forward==(of[pipe.first()]==set))continue;
            double pressure=graph.reservoirs().get(forward?pipe.first():pipe.second()).state().pressure();
            if(pressure>over&&PassiveStepSolver.boundaryAllowed(graph,pipe,forward?1:-1)){supply=edge;over=pressure;}
        }
        return supply;
    }
    /**
     * The flow valve that stands wide open before one-way end {@code edge}, which a converged point's {@code flows} cross the forbidden way, is shut (batch
     * 2026-12-25-amine-absorption): one that asks a pocket ({@link PassiveStepSolver#pockets}) for more than the others bring it draws the rest out of that end. In the
     * plant the pocket's pressure falls until the valve is wide open and passes what there is, and nothing runs back. Of several the one into the
     * highest pressure, as in {@link #openForLevel}; -1 where the pocket has its flows without that end.
     */
    static int starvedBehind(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed,int edge,double[] flows) {
        var shut=boundaryClosed.clone();shut[edge]=true;int[] of=PassiveStepSolver.pockets(graph,modes,shut,true);
        var end=graph.pipes().get(edge);int set=of[flows[edge]>0?end.second():end.first()];if(set<0)return -1;
        double net=0,through=0,most=0;int opens=-1;
        for(int e=0;e<modes.size();e++) {
            var pipe=graph.pipes().get(e);int from=of[pipe.first()],to=of[pipe.second()];if(shut[e]||from==to||from!=set&&to!=set)continue;
            net+=to==set?flows[e]:-flows[e];through+=Math.abs(flows[e]);
            if(from!=set||!regulatesFlow(graph,modes,shut,e))continue;
            double pressure=graph.reservoirs().get(pipe.second()).state().pressure();if(opens<0||pressure>most){opens=e;most=pressure;}
        }
        return net<-LEVEL_BALANCE*through?opens:-1;
    }
    /** By node, the group of junctions it is joined to by every open connection but the regulating flow valves (the index of a member); -1 where the group reaches a node that is no junction. */
    private static int[] groups(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed) {
        int[] group=new int[graph.reservoirs().size()];for(int i=0;i<group.length;i++)group[i]=i;
        for(boolean moved=true;moved;) {
            moved=false;
            for(int edge=0;edge<modes.size();edge++) {
                if(PassiveStepSolver.closedEdge(modes.get(edge),boundaryClosed[edge])||regulatesFlow(graph,modes,boundaryClosed,edge))continue;
                var pipe=graph.pipes().get(edge);int least=Math.min(group[pipe.first()],group[pipe.second()]);
                if(group[pipe.first()]!=least||group[pipe.second()]!=least){group[pipe.first()]=group[pipe.second()]=least;moved=true;}
            }
        }
        boolean[] open=new boolean[group.length];
        for(int i=0;i<group.length;i++)if(!graph.reservoirs().get(i).junction())open[group[i]]=true;
        for(int i=0;i<group.length;i++)if(open[group[i]])group[i]=-1;
        return group;
    }
    /** The share of what passes a set of junctions below which its set flows balance: the tolerance a pass's rows converge to. */
    private static final double LEVEL_BALANCE=PassiveStepSolver.NEWTON_TOLERANCE;
    private static boolean regulatesFlow(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed,int edge) {
        return !boundaryClosed[edge]&&modes.get(edge)==FlowControl.Mode.VALVE_REGULATING&&graph.pipes().get(edge).control() instanceof FlowControl.Valve valve&&!valve.pressureControl();
    }
    /**
     * A failed pass's last change (batch 2026-11-16-review-plant-sizing, VALVE_HOLD_TRACE.md, option B): every flow valve
     * regulating in it that this rule has not opened yet in this solve ({@code opened}, per connection, set here) is set to
     * open; whether any was. A flow valve asked for more than its line passes stands open and the line carries what it can,
     * but a pass that states it regulating has no root: a valve set to 60 kg/s on a pump's line that passes 51 drove the
     * pump's discharge to the property box's floor at every step size. The open pass that follows regulates again where it
     * passes more than the target, as after {@link #openStarved}, whose rule this is without its condition. Once per valve
     * per solve, so a valve that fails regulating after it was opened ends the solve. Only for a failed pass whose iterate has
     * no valve short of its set: {@link #openPumping} is asked first and opens that one alone.
     *
     * <p>A size that is a guess ({@code trial}) opens a valve only where it is the one that regulates (batch 2026-12-25-amine-absorption): of several, one may be short and
     * the others let their lines go, and a shorter step costs less than the passes that bring them back. A network of four units opened thirty of them at 4 s, and
     * spent half its solve on heater coils at 100 times their flow.</p>
     */
    static boolean openFailedRegulators(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] opened,boolean trial) {
        boolean changed=false;
        if(trial){int regulating=0;for(int edge=0;edge<modes.size();edge++)if(modes.get(edge)==FlowControl.Mode.VALVE_REGULATING&&graph.pipes().get(edge).control() instanceof FlowControl.Valve valve&&!valve.pressureControl())regulating++;if(regulating>1)return false;}
        for(int edge=0;edge<modes.size();edge++)
            if(!opened[edge]&&modes.get(edge)==FlowControl.Mode.VALVE_REGULATING&&graph.pipes().get(edge).control() instanceof FlowControl.Valve valve&&!valve.pressureControl())
                {modes.set(edge,FlowControl.Mode.VALVE_OPEN);opened[edge]=true;changed=true;}
        return changed;
    }
    /**
     * Shuts, once a solve ({@code shut}, per connection, set here), every regulating pressure valve that the failed pass's last iterate
     * runs backwards ({@code flows}); whether any was (batch 2026-12-25-amine-absorption). Such a valve holds its first node at its set and
     * passes gas only down its own pressure difference: a node that stands under the set shuts it. The pass that states it regulating asks for
     * the gas back instead, which has no root where the second node cannot give it: a draw opened on a header at 160 bar, the header fell to
     * 156, and its spillback drew 25 to 245 kg/s from the compressor's suction at 22 bar. {@link #nextMode} shuts the valve at a converged point, which
     * such a pass never gives; it decides at the next one whether the valve regulates again. There is one kind: no valve's row holds its second node.
     */
    static boolean shutReversed(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed,double[] flows,boolean[] shut) {
        boolean changed=false;
        for(int edge=0;edge<modes.size();edge++)
            if(!shut[edge]&&!boundaryClosed[edge]&&modes.get(edge)==FlowControl.Mode.VALVE_REGULATING&&flows[edge]<-1e-10&&ControlConstraints.pressureRegulator(graph,edge))
                {modes.set(edge,FlowControl.Mode.CLOSED);shut[edge]=true;changed=true;}
        return changed;
    }
    /**
     * Opens, once a solve ({@code opened}), every regulating flow valve that the failed pass's iterate {@code states} asks to pump: its
     * inlet stands below its outlet. A valve only takes pressure away, so its line brings less than its set; it stands open and passes what
     * comes. The phases such an iterate lost are the valve's pull and no evidence: a fitting full of water, whose valve wanted 16 kg/s as
     * hydrogen reached the line, stood at 0.001 bar as steam, and every step size went on from there (batch
     * 2026-12-23-test-world-hydroprocessing, fault 96). Asked where the iterate lost a phase, and again before {@link #openFailedRegulators}
     * for every failed pass that comes to it (batch 2026-12-25-amine-absorption): the valves within their lines' reach go on
     * regulating. Whether any was opened.
     */
    boolean openPumping(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed,boolean[] opened,List<FluidThermodynamics.State> states) {
        boolean changed=false;
        for(int edge=0;edge<modes.size();edge++) {
            if(opened[edge]||!regulatesFlow(graph,modes,boundaryClosed,edge))continue;
            var pipe=graph.pipes().get(edge);
            if(!(demand(graph,pipe,states,PortStreams.endDensity(model,states.get(pipe.first()),PortEnd.first(graph,pipe)))>0))continue;
            modes.set(edge,FlowControl.Mode.VALVE_OPEN);opened[edge]=true;changed=true;
        }
        return changed;
    }
    /**
     * The head this connection demands of its device at the point one active-set pass converged to: the discharge
     * pressure less the suction pressure, plus the static column between them. A closed mover reopens where its rise at no
     * flow exceeds it by more than {@link #shutoffBand}: in {@code CLOSED} the actuator row pins the flow to zero, so the
     * free head unknown is this demand and the margin is how much head the mover has in hand.
     */
    private double demand(PassiveNetwork graph,int edge,List<FluidThermodynamics.State> states,double density) {
        double line=emptyLine(graph,edge,states.get(graph.pipes().get(edge).first()),density);
        return Double.isNaN(line)?demand(graph,graph.pipes().get(edge),states,density):line;
    }
    /**
     * What an empty line asks of the mover {@code edge} before it: the pressure of the node it would come to, over its {@code suction}'s, and the column of what it lifts,
     * of {@code density}, up to there; of several the least. NaN where its discharge is no placeholder, or the line ends nowhere, or at another mover: what stands past
     * that one is its own to lift to (three compressors in a row, each asked for the header's 112 bar, never started). The placeholders hold what they were
     * built on and say nothing of it (batch 2026-12-25-amine-absorption): a pump at a tenth of its speed under a line that climbs 15 m found its first fitting at the
     * air's pressure, started at every step, was filled in after three passes without a root, and shut on the column it then stood under.
     */
    private double emptyLine(PassiveNetwork graph,int edge,FluidThermodynamics.State suction,double density) {
        var pipe=graph.pipes().get(edge);if(!placeholder(graph,pipe.second()))return Double.NaN;
        var seen=new boolean[graph.reservoirs().size()];var reached=new java.util.ArrayDeque<Integer>();seen[pipe.first()]=seen[pipe.second()]=true;reached.add(pipe.second());
        double least=Double.NaN;var first=graph.reservoirs().get(pipe.first());
        while(!reached.isEmpty()) {
            int at=reached.poll();
            for(int e=0;e<graph.pipes().size();e++) {
                var line=graph.pipes().get(e);boolean forward=line.first()==at;if(e==edge||!forward&&line.second()!=at)continue;
                int next=forward?line.second():line.first();
                // A running mover that draws from the line takes it on from there: what its first machine lifts to is that mover's matter, though a line goes round it too.
                if(line.control() instanceof FlowControl.Mover mover){if(forward&&mover.targetVolumeFlow()>0)return Double.NaN;continue;}
                if(seen[next]||setShut(line.control(),false)||!PassiveStepSolver.boundaryAllowed(graph,line,forward?1:-1))continue;
                seen[next]=true;if(placeholder(graph,next)){reached.add(next);continue;}
                var end=graph.reservoirs().get(next);
                double asks=end.state().pressure()-PortStreams.columnEndPressure(model,first,pipe.firstPort(),suction,density)+density*GRAVITY*(end.elevation()-first.elevation());
                if(!(asks>=least))least=asks;
            }
        }
        return least;
    }
    /**
     * Sets the head of each mover that stands before an empty line, in {@code heads}, to what that line asks of it ({@link #emptyLine}): its drive reads the speed it needs off it. The
     * line's first fitting would ask next to nothing, and a pump kept at that speed never opens (the sour water pump of U-700, 2026-12-29).
     */
    void askEmptyLines(PassiveNetwork graph,List<FlowControl.Mode> modes,List<FluidThermodynamics.State> states,double[] heads) {
        for(int e=0;e<heads.length;e++) {
            var pipe=graph.pipes().get(e);if(modes.get(e)!=FlowControl.Mode.CLOSED||!(pipe.control() instanceof FlowControl.Mover))continue;
            var suction=states.get(pipe.first());double line=emptyLine(graph,e,suction,PortStreams.endDensity(model,suction,PortEnd.first(graph,pipe)));
            if(!Double.isNaN(line))heads[e]=line;
        }
    }
    private static boolean placeholder(PassiveNetwork graph,int node){var at=graph.reservoirs().get(node);return at.junction()&&at.inventory().placeholder();}
    private double demand(PassiveNetwork graph,PassiveNetwork.Pipe pipe,List<FluidThermodynamics.State> states,double density) {
        return PortStreams.columnEndPressure(model,graph.reservoirs().get(pipe.second()),pipe.secondPort(),states.get(pipe.second()),density)
                -PortStreams.columnEndPressure(model,graph.reservoirs().get(pipe.first()),pipe.firstPort(),states.get(pipe.first()),density)
                +density*GRAVITY*(graph.reservoirs().get(pipe.second()).elevation()-graph.reservoirs().get(pipe.first()).elevation());
    }
    /**
     * How much head margin this edge's own rows can resolve, and so the band around the shutoff corner inside which a
     * device's mode may not be decided by the sign of a flow. The pressure-dimensioned rows of an edge are stated in
     * {@link StepEquations#pressureScales}, so a solve converged to {@code tolerance} has decided them to
     * {@code tolerance*scale} Pa (1e-4 Pa on an atmospheric island, 6e-4 Pa at 6 bar), a flow resolution of order
     * 1e-5 kg/s. The floor of 0.01 Pa keeps the reopening test bit for bit what it was at or below 1e5 Pa (every island
     * of the regression reference). A mover's suction limit reads the same band, against its law's residual and its
     * cavitation margin.
     */
    static double shutoffBand(double pressureScale,double tolerance) {
        return Math.max(.01,tolerance*Math.max(1e5,pressureScale));
    }
    /**
     * The movers that return to their law in the same change as flow valve {@code edge} leaves {@code CLOSED} (batch
     * 2026-12-22-test-world-vacuum-unit): each one closed that carries one flow with it by the junction balances ({@link
     * ControlConstraints#inSeries}), with a flow to give and no closure of its own (a vapour lock, a closed boundary). Behind
     * a shut valve a pump holds the line at its shutoff head and stands {@code CLOSED} on that tie. A closed mover pins the
     * flow to zero, so with the valve open or regulating and the pump still closed the pass asks for a flow through a shut
     * line: singular, or stalled at every step size. The vacuum column's charge line, pressed up to 382 kPa by its pump while the
     * column's feed valve stood shut, held at every feed rate when the valve opened again.
     */
    void lawBehindOpening(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed,int edge) {
        for(int e=0;e<modes.size();e++)
            if(modes.get(e)==FlowControl.Mode.CLOSED&&!boundaryClosed[e]&&graph.pipes().get(e).control() instanceof FlowControl.Mover mover&&mover.targetVolumeFlow()>0
                    &&!solver.suctions.vapourLocked(e)&&ControlConstraints.inSeries(graph,e,edge))modes.set(e,FlowControl.Mode.MOVER_LAW);
    }
    /**
     * {@code keep} with the passive connections that supply a flow valve which starts closed and asks for flow, exempt from the
     * closures a solve takes before its first pass ({@link OneWayClosures}); {@code keep} itself where there is none. The
     * pressures there are the line's at rest: a pump's suction fitting left 3 Pa or 16 kPa above its supply read as a flow into
     * the supply, and the supply line, closed for the whole solve, held the pump closed behind the open valve at every step
     * size (batch 2026-12-22-test-world-vacuum-unit). The walk goes up from the valve through junctions, passive connections
     * and movers that pump toward it, over the connections whose ends may give what flows its way.
     */
    boolean[] suppliesOfOpening(PassiveNetwork graph,List<FlowControl.Mode> modes,boolean[] boundaryClosed,boolean[] keep) {
        BitSet stands=null;boolean[] seen=null;
        for(int v=0;v<modes.size();v++) {
            if(modes.get(v)!=FlowControl.Mode.CLOSED||boundaryClosed[v]||!(graph.pipes().get(v).control() instanceof FlowControl.Valve valve)||!ControlConstraints.flowRegulator(graph,v)||!(valve.targetMassFlow(1)>0))continue;
            if(stands==null){stands=ControlConstraints.standing(graph);seen=new boolean[graph.reservoirs().size()];}
            if(stands.get(v))continue;
            var open=new ArrayDeque<Integer>();open.add(graph.pipes().get(v).first());
            while(!open.isEmpty()) {
                int at=open.poll();if(seen[at]||!graph.reservoirs().get(at).junction())continue;
                seen[at]=true;
                for(int e=0;e<modes.size();e++) {
                    var pipe=graph.pipes().get(e);if(e==v||boundaryClosed[e]||pipe.first()!=at&&pipe.second()!=at)continue;
                    boolean forward=pipe.second()==at,passive=pipe.control() instanceof FlowControl.Passive;
                    if(!passive&&!(pipe.control() instanceof FlowControl.Mover&&forward)||!PassiveStepSolver.boundaryAllowed(graph,pipe,forward?1:-1))continue;
                    if(passive){if(keep==null)keep=new boolean[modes.size()];keep[e]=true;}
                    open.add(forward?pipe.first():pipe.second());
                }
            }
        }
        return keep;
    }
    /**
     * The flow (kg/s) at which pressure valve {@code edge}, which the pass that converged to {@code states} opens, lets out over
     * {@code dt} what the vessels behind it hold above its set pressure: their gas volume by the overshoot over the pressure,
     * of what stands at the valve's inlet. NaN where no vessel or a source of fixed pressure stands behind it. The balance holds
     * a vessel at its pressure, so a drum of 17 m3 of steam 0.09 bar over the set gave 17.7 kg/s through the open valve where
     * the step passes under 1, and the empty drum beyond was laid out for the condensate of the first
     * (batch 2026-12-23-test-world-hydroprocessing, fault 22).
     */
    static double relief(PassiveNetwork graph,List<FluidThermodynamics.State> states,List<FlowControl.Mode> modes,boolean[] boundaryClosed,int edge,double dt) {
        int inlet=graph.pipes().get(edge).first();var at=states.get(inlet);double over=at.pressure()-((FlowControl.Valve)graph.pipes().get(edge).control()).targetPressure(),volume=0;
        int[][] nodeEdges=PassiveStepSolver.incidence(graph);boolean[] seen=new boolean[states.size()];var open=new ArrayDeque<Integer>();open.add(inlet);
        while(!open.isEmpty()) {
            int node=open.poll();if(seen[node])continue;seen[node]=true;var reservoir=graph.reservoirs().get(node);
            if(reservoir.kind()==PassiveNetwork.NodeKind.RESERVOIR){var s=states.get(node);if(!reservoir.empty())volume+=Math.max(0,s.volume()-s.condensedVolume())*over/s.pressure();continue;}
            if(!reservoir.junction()||reservoir.fixed())return Double.NaN;
            for(int e:nodeEdges[node]) {
                var pipe=graph.pipes().get(e);if(e==edge||boundaryClosed[e]||modes.get(e)==FlowControl.Mode.CLOSED||!OneWayClosures.plain(pipe,modes.get(e)))continue;
                open.add(pipe.first()==node?pipe.second():pipe.first());
            }
        }
        return over>0&&volume>0?at.mass()/at.volume()*volume/dt:Double.NaN;
    }
    /** Whether {@code graph} holds a flow valve that asks for flow and does not stand open behind a lower target: one a second start opens ({@link PassiveStepSolver#solve}). */
    boolean opensValves(PassiveNetwork graph) {
        var stands=ControlConstraints.standing(graph);
        for(int e=0;e<graph.pipes().size();e++)
            if(graph.pipes().get(e).control() instanceof FlowControl.Valve valve&&ControlConstraints.flowRegulator(graph,e)&&valve.targetMassFlow(1)>0&&!stands.get(e))return true;
        return false;
    }
    /** The initial device modes of a solve on {@code graph}'s states (the mint reads them too): the switch of {@link PassiveStepSolver#solve}.
     * A vapour-locked pump ({@link MoverSuction#vapourLocks}, owner decision D16 A) starts closed, as one set to no flow does. A flow
     * valve set to no flow starts closed too, unless it stands open behind a lower target ({@link ControlConstraints#standing}):
     * the fact the carry and a converged pass already state ({@link #nextMode}). Started open, it closed only after an open
     * pass converged, and a cold solve of the level loop's drum had none: the level valve, set to zero by its controller,
     * drew 790 kg/s down the outlet of a drum holding 7.9 L at every step size (batch 2026-11-11-aqueous-solvents,
     * FINAL_LANE_FIXES_REVIEW.md section 3). On a solve's second start every flow valve does ({@link PassiveStepSolver#solve}). */
    List<FlowControl.Mode> initialModes(PassiveNetwork graph) {
        var modes=new ArrayList<FlowControl.Mode>();var stands=ControlConstraints.standing(graph);var heldOpenings=solver.constants.heldOpenings;
        for(var pipe:graph.pipes())modes.add(switch(pipe.control()) {
            case FlowControl.Passive ignored->FlowControl.Mode.PASSIVE;
            case FlowControl.Mover pump->setShut(pump,false)||solver.suctions.vapourLocked(modes.size())?FlowControl.Mode.CLOSED:FlowControl.Mode.MOVER_LAW;
            case FlowControl.Valve valve->heldOpenings.length==graph.pipes().size()&&!Double.isNaN(heldOpenings[modes.size()])?(heldOpenings[modes.size()]==0?FlowControl.Mode.CLOSED:FlowControl.Mode.VALVE_CONFLICT):setShut(valve,stands.get(modes.size()))?FlowControl.Mode.CLOSED
                    :valve.bare()||!valve.pressureControl()||graph.reservoirs().get(pipe.first()).state().pressure()>valve.targetPressure()+.01
                    ?FlowControl.Mode.VALVE_OPEN:FlowControl.Mode.CLOSED;
        });
        return modes;
    }
    /** Whether {@code control}'s own setting shuts its line: a mover at no speed, a flow valve set to nothing that does not stand open. Its start mode is then closed, whatever the line holds. */
    private boolean setShut(FlowControl control,boolean stands) {
        return switch(control) {
            case FlowControl.Mover mover->mover.targetVolumeFlow()==0;
            case FlowControl.Valve valve->!valve.bare()&&!valve.pressureControl()&&(valve.targetMassFlow(1)==0||solver.valvesShut&&!(valve instanceof FlowControl.Turbine))&&!stands;
            default->false;
        };
    }
    /** The connections of {@code graph} that are shut before anything is solved: by their settings ({@link #setShut}) or both ways by a cutoff. */
    boolean[] shut(PassiveNetwork graph) {
        var stands=ControlConstraints.standing(graph);var shut=new boolean[graph.pipes().size()];
        for(int e=0;e<shut.length;e++){var pipe=graph.pipes().get(e);shut[e]=pipe.effectiveBlockedDirections()==3||setShut(pipe.control(),stands.get(e));}
        return shut;
    }
}
