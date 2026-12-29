package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.BitSet;
import java.util.function.ToDoubleFunction;

import static com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.GAS;

/**
 * The gas a control valve fills (S49 of batch 2026-12-25-amine-absorption): the vessels joined for gas to the place a pressure is read,
 * what they hold and what they lack at the set pressure. Read from a committed network, no solve and no state; masses in kg.
 *
 * <p>The pocket goes on from its start over every line that lets fluid by both ways ({@link PassiveNetwork.Pipe#bothWays}), through exchangers
 * and beds, and through a machine, which joins the gas on its two sides. It ends at the valve itself, at any valve that regulates or is
 * shut, at a check valve, at a settled bed, at a boundary (a unit's port is one) and at a vessel open to the atmosphere. No gas passes
 * the liquid outlet of a vessel that holds liquid there, so a drum's liquid line and its pump end it too.
 *
 * <p>Only vessels count: a fitting's buffer keeps its mass whatever its pressure. A closed vessel that holds nothing yet has all its room to fill;
 * one full of liquid has none.
 *
 * <p>What a gas machine draws holds a pressure too, with a vessel or without (a recycle compressor's suction line): it takes a volume, so at a higher
 * pressure more mass. A machine counts where open lines join its suction to the place the pressure is read, with no other machine between.
 *
 * @param held    the gas its vessels hold
 * @param lack    the make-up gas they lack with the pressure at its start moved to the set, each at its own pressure moved by as much; below 0 what they hold too much
 * @param below   the make-up gas they lack with every one of them at the set pressure itself: from one reading to the next it changes by what came in less what the pocket took, a change of temperature counted as gas
 * @param drawn   the make-up gas those machines would draw more with the pressure moved to the set, kg/s; below 0 less
 * @param draws   whether one of them runs
 * @param members which vessels and machines it counts, as one number: two readings of one pocket have the same, and it changes when a valve in it shuts
 * @param feeds   whether the valve's outlet is in it
 * @param round   whether its gas reaches the place the pressure is read only by going round: the valve lets it in behind a machine, where no vessel of the pocket stands before a unit's port takes it
 * @param behind  whether the valve's inlet is in it and its outlet is not: the valve draws from this gas
 * @param room    whether there is something to balance: the vessel it was read at has gas or none of anything; at a pipe, any vessel in it has; or a machine draws from it, though it stands
 */
public record GasPocket(double held,double lack,double below,double drawn,boolean draws,long members,boolean feeds,boolean round,boolean behind,boolean room) {
    /** A pocket no machine draws from. */
    public GasPocket(double held,double lack,double below,long members,boolean feeds,boolean behind,boolean room){this(held,lack,below,0,false,members,feeds,false,behind,room);}
    /**
     * The pocket at device {@code sensor} of {@code graph}, a node or a place on connection {@code line} (0: on none), filled by control valve {@code valve}, where {@code measured} Pa is read
     * and {@code set} Pa wanted. Null where the network knows no such place or valve, or the place is a boundary, an open vessel, or on another valve's or a machine's line.
     */
    public static GasPocket read(PassiveNetwork graph,FluidThermodynamics model,long sensor,long line,long valve,double measured,double set) {
        return read(graph,model,sensor,line,valve,measured,set,Double.NaN,pipe->0);
    }
    /** The same with the suction volume flow, m³/s, each machine's connection is seen to pass, 0 for none: one that runs and passes none draws at its set or rated flow. */
    public static GasPocket read(PassiveNetwork graph,FluidThermodynamics model,long sensor,long line,long valve,double measured,double set,ToDoubleFunction<PassiveNetwork.Pipe> passes) {
        return read(graph,model,sensor,line,valve,measured,set,Double.NaN,passes);
    }
    /** The molar mass of the gas control valve {@code valve} of {@code graph} lets through, kg/mol, for a pocket in another network; that of the lightest compound the network knows where nothing has reached the valve yet, or without one. */
    public static double makeup(PassiveNetwork graph,FluidThermodynamics model,long valve) {
        for(var pipe:graph.pipes()) {
            var donor=graph.reservoirs().get(pipe.first());
            if(pipe.control() instanceof FlowControl.ControlValve&&donor.id()==valve&&!donor.inventory().placeholder())return GasBlanket.molarMass(model,donor);
        }
        return Arrays.stream(model.molecularWeights()).min().orElseThrow();
    }
    /**
     * The same with {@code makeup}: NaN, or, where the control valve stands in another network, the molar mass of its gas, kg/mol; {@code valve} is then the port node its gas comes in at.
     */
    public static GasPocket read(PassiveNetwork graph,FluidThermodynamics model,long sensor,long line,long valve,double measured,double set,double makeup,ToDoubleFunction<PassiveNetwork.Pipe> passes) {
        int actuated=-1,start=-1;
        for(int e=0;e<graph.pipes().size();e++){var pipe=graph.pipes().get(e);if((pipe.control() instanceof FlowControl.ControlValve||makeup>0&&pipe.control() instanceof FlowControl.Valve)&&graph.reservoirs().get(pipe.first()).id()==valve)actuated=e;}
        if(actuated<0)return null;
        for(int n=0;n<graph.reservoirs().size();n++)if(graph.reservoirs().get(n).id()==sensor)start=n;
        // A place on a line that is no node: either end of an open line is joined to it, and on the valve's own line the outlet.
        for(int e=0;e<graph.pipes().size()&&start<0;e++) {
            var pipe=graph.pipes().get(e);
            if(line!=0&&pipe.id()==line&&(e==actuated||pipe.bothWays()))start=e==actuated||ends(graph.reservoirs().get(pipe.first()))?pipe.second():pipe.first();
        }
        if(start<0||ends(graph.reservoirs().get(start)))return null;
        var edges=PassiveStepSolver.incidence(graph);var in=new BitSet();var next=new ArrayDeque<Integer>();next.add(start);in.set(start);
        var donor=graph.reservoirs().get(graph.pipes().get(actuated).first());
        BitSet side=null;double held=0,moles=0,lack=0,below=0,drawn=0,lightest=Double.POSITIVE_INFINITY;long members=0,walked=0;boolean any=false,machines=false,draws=false;
        // Open lines first: what they reach is the space the pressure is read in, and the machines' far sides after it.
        var beyond=new ArrayDeque<Integer>();boolean near=true;
        while(!next.isEmpty()||!beyond.isEmpty()) {
            if(next.isEmpty()){if(near)side=(BitSet)in.clone();near=false;for(int to:beyond)if(!in.get(to)){in.set(to);next.add(to);}beyond.clear();if(next.isEmpty())break;}
            int at=next.remove();var node=graph.reservoirs().get(at);walked++;
            if(node.kind()==PassiveNetwork.NodeKind.RESERVOIR&&GasBlanket.roomy(node)) {
                any=true;members+=mixed(node.id());
                lack+=GasBlanket.lack(node,Math.max(1,node.state().pressure()+(set-measured)));below+=GasBlanket.lack(node,Math.max(1,set));
                if(GasBlanket.gas(node)){held+=model.phaseMass(node.state(),GAS);for(double n:FluidThermodynamics.phaseMoles(node.state(),GAS))moles+=n;}
            }
            for(int e:edges[at]) {
                var pipe=graph.pipes().get(e);int to=pipe.first()==at?pipe.second():pipe.first();
                boolean machine=pipe.control() instanceof FlowControl.Mover;
                if(near&&pipe.first()==at&&pipe.control() instanceof FlowControl.Mover mover&&!mover.liquid()&&!liquid(node,pipe.portAt(at))) {
                    machines=true;members+=mixed(pipe.id());double volume=mover.targetVolumeFlow(),passed=volume>0?passes.applyAsDouble(pipe):0;
                    if(volume>0){draws=true;drawn+=(passed>0?passed:volume)*thinner(node,set-measured);if(gas(node.state()))lightest=Math.min(lightest,GasBlanket.molarMass(model,node));}
                }
                if(e==actuated||in.get(to)||!joins(pipe)||liquid(node,pipe.portAt(at)))continue;
                var other=graph.reservoirs().get(to);
                if(ends(other)||liquid(other,pipe.portAt(to)))continue;
                if(near&&machine){beyond.add(to);continue;}
                in.set(to);next.add(to);
            }
        }
        SolverDiagnostics.count(SolverDiagnostics.gasPockets);SolverDiagnostics.count(SolverDiagnostics.gasPocketNodes,walked);
        // What comes in is the make-up gas: the valve's, or the pocket's own where that is lighter, so that a change of gas brings too little and never too much.
        // Before a fitting that nothing has reached yet stands no gas of the plant's: the lightest the network knows, for the same reason.
        double each=makeup>0?makeup:donor.inventory().placeholder()?Arrays.stream(model.molecularWeights()).min().orElseThrow():GasBlanket.molarMass(model,donor);if(moles>0)each=Math.min(each,held/moles);each=Math.min(each,lightest);
        var valveLine=graph.pipes().get(actuated);boolean feeds=in.get(valveLine.second()),round=feeds&&side!=null&&!side.get(valveLine.second())&&!meets(graph,edges,actuated,valveLine.second()),first=graph.reservoirs().get(start).kind()==PassiveNetwork.NodeKind.RESERVOIR;
        return new GasPocket(held,lack*each,below*each,drawn*each,draws,members,feeds,round,in.get(valveLine.first())&&!feeds,machines||(first?GasBlanket.roomy(graph.reservoirs().get(start)):any));
    }
    /** Whether open lines join node {@code from}, behind the connection {@code actuated}, to a vessel that takes gas, no machine between. */
    private static boolean meets(PassiveNetwork graph,int[][] edges,int actuated,int from) {
        var in=new BitSet();var next=new ArrayDeque<Integer>();next.add(from);in.set(from);
        while(!next.isEmpty()) {
            int at=next.remove();var node=graph.reservoirs().get(at);if(node.kind()==PassiveNetwork.NodeKind.RESERVOIR&&GasBlanket.roomy(node))return true;
            for(int e:edges[at]) {
                var pipe=graph.pipes().get(e);int to=pipe.first()==at?pipe.second():pipe.first();
                if(e==actuated||in.get(to)||!pipe.bothWays()||liquid(node,pipe.portAt(at))||ends(graph.reservoirs().get(to))||liquid(graph.reservoirs().get(to),pipe.portAt(to)))continue;
                in.set(to);next.add(to);
            }
        }
        return false;
    }
    private static boolean gas(FluidThermodynamics.State state){return FluidThermodynamics.holdsPhase(state,GAS)&&state.vaporVolume()>0;}
    /** The moles of gas a m³ of suction {@code node} lacks at {@code more} Pa over its pressure: the gas at hand at its temperature, as an ideal one; all of them where nothing has reached it yet. */
    private static double thinner(PassiveNetwork.Reservoir node,double more) {
        var state=node.state();double pressure=state.pressure(),to=Math.max(1,pressure+more);
        if(node.empty()||node.inventory().placeholder())return to/(FluidThermodynamics.R*state.temperature());
        if(!gas(state))return 0;
        double moles=0;for(double n:FluidThermodynamics.phaseMoles(state,GAS))moles+=n;
        return moles/state.vaporVolume()*(to/pressure-1);
    }
    /** Whether the gas on the two sides of {@code pipe} is one pocket. */
    private static boolean joins(PassiveNetwork.Pipe pipe) {
        return pipe.bothWays()||pipe.control() instanceof FlowControl.Mover&&pipe.effectiveBlockedDirections()==0;
    }
    private static boolean ends(PassiveNetwork.Reservoir node){return node.fixed()||node.kind()==PassiveNetwork.NodeKind.RESERVOIR&&node.inventory().open();}
    /** Whether {@code port} of {@code node} stands in the vessel's liquid. */
    private static boolean liquid(PassiveNetwork.Reservoir node,PassiveNetwork.PhasePort port) {
        return node.kind()==PassiveNetwork.NodeKind.RESERVOIR&&StillLines.liquidOutlet(port)&&!node.empty()&&!node.state().dense()&&StillLines.outletVolume(node.state(),port)>0;
    }
    /** {@code id} spread over 64 bits, so a sum of them names a set. */
    private static long mixed(long id){long z=id+0x9e3779b97f4a7c15L;z=(z^(z>>>30))*0xbf58476d1ce4e5b9L;z=(z^(z>>>27))*0x94d049bb133111ebL;return z^(z>>>31);}
}
