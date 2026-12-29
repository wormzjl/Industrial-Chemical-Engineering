package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.transport.MixtureViscosity;
import java.util.*;

/**
 * Liquid runs down into a still line under its vessel and what is lighter rises out of it (S48 of batch
 * 2026-12-25-amine-absorption). A fitting's buffer is renewed by flow alone, so a pump's suction line that was built on gas
 * kept it for good: a centrifugal pump's head is a height of what stands at its suction, on gas it stays closed, and closed it
 * moves nothing (U-500's P-502 under D-502).
 *
 * <p>The rule, at an interval's start: a fitting none of whose connections moves more than a flow gauge reads
 * ({@link NetworkReduction#resolutionFlow}), joined to a vessel's liquid outlet by open lines that stay at or under the outlet's
 * height, which is its nozzle's ({@link PassiveNetwork.Pipe#nozzle}), and holding something lighter than what the outlet gives, takes the same mass of that and gives its own to the vessel.
 * The mint fills a line at rest from its supply by the same stream ({@link PortStreams#endStream}) and the same shut lines
 * ({@link DeviceModes#shut}); it fills by the flows of a balance and makes matter, this exchanges it.
 *
 * <p>A line is open here where fluid passes it both ways, for the gas comes back up as the liquid goes down: no mover, no valve
 * but one that stands open, no check valve, no settled bed. A line with ups and downs under the outlet floods; one that climbs over
 * the outlet's height anywhere ({@link PassiveNetwork.Pipe#crest}) does not. A pocket of gas under a high point is not kept.
 *
 * <p>The walk goes from each vessel's liquid outlets hop by hop, once over each fitting, and ends at the first that still holds
 * something lighter: one that flows, one the vessel has no room or no liquid for. It reads densities; a fitting that takes costs three flashes at most.
 *
 * <p>Booking: nothing enters or leaves the island. The vessel's amounts and energy and the fitting's change by what the other gave,
 * the energy as a stream's enthalpy, as a flow books it. The two streams stand in the interval's transfers
 * ({@link Exchange#on}), equal and opposite on every line they passed, so no meter reads them and the tag pass
 * ({@link TagTransport}) moves their contents.
 */
final class StillLines {
    /** How much lighter than the outlet's stream a fitting's fluid is before it rises: less is the same liquid at another temperature. */
    static final double LIGHTER=.05;
    /**
     * The part of the vessel's space over its liquid, and of the liquid at the outlet, that one fitting takes at most. The liquid that
     * comes down has the fitting's mass, not its volume, so the gas that rises is pressed into that space.
     */
    static final double ROOM=.5;
    private StillLines() {}

    /** The island after its exchanges, and per connection the streams that passed it; {@code graph} itself and no transfer where nothing moved. */
    record Exchange(PassiveNetwork graph,List<PipeTransfer> transfers) {
        boolean moved(){return !transfers.isEmpty();}
        /** {@code result} with the exchange's streams in its transfers. */
        PassiveIntervalSolver.Result on(PassiveIntervalSolver.Result result) {
            if(!moved())return result;
            var all=new PipeTransfer.Accumulator();all.add(result.pipeTransfers(),1);all.add(transfers,1);
            return new PassiveIntervalSolver.Result(result.graph(),result.advancedSeconds(),result.averageMassFlows(),result.acceptedSubsteps(),result.rejectedSubsteps(),result.pumpWorkJoule(),result.boundaries(),
                    result.rejectionReasons(),result.endpointModes(),result.endpointHeads(),result.endpointFlows(),all.snapshot(),result.observations(),result.towers(),result.tagBoundaries(),result.startStates());
        }
    }

    /**
     * The exchanges of {@code graph} at an interval's start. {@code committed} is the same island with the closures its last
     * interval left (a settled bed lets nothing by), {@code flows} that interval's last flows, kg/s by connection: null where none
     * is known, and then nothing is known to stand still.
     */
    static Exchange exchange(PassiveNetwork graph,PassiveNetwork committed,FluidThermodynamics model,boolean[] shut,double[] flows,Runnable checkpoint) {
        var none=new Exchange(graph,List.of());
        if(flows==null)return none;
        int[][] edges=null;boolean[] still=null;ArrayList<PassiveNetwork.Reservoir> nodes=null;var moved=new PipeTransfer.Accumulator();boolean any=false;long walked=0;
        var scratch=new MixtureViscosity.Workspace();
        for(int outlet=0;outlet<shut.length;outlet++)for(int side=0;side<2;side++) {
            var line=graph.pipes().get(outlet);int vessel=side==0?line.first():line.second();var port=line.portAt(vessel);
            if(!liquidOutlet(port)||graph.reservoirs().get(vessel).kind()!=PassiveNetwork.NodeKind.RESERVOIR||!open(graph,committed,shut,outlet))continue;
            var drum=nodes==null?graph.reservoirs().get(vessel):nodes.get(vessel);
            if(drum.empty()||drum.state().dense())continue;
            var end=PortEnd.at(graph,line,vessel);
            if(!(outletVolume(drum.state(),port)>0))continue;
            double height=line.nozzle()==PassiveNetwork.Pipe.NO_CREST?drum.elevation():line.nozzle(),density=PortStreams.endDensity(model,drum.state(),end);
            if(edges==null)edges=PassiveStepSolver.incidence(graph);
            // The line each fitting was reached by, from the vessel's outlet on.
            var reached=new HashMap<Integer,Integer>();var next=new ArrayDeque<int[]>();next.add(new int[]{vessel,outlet});reached.put(vessel,-1);
            while(!next.isEmpty()) {
                int[] step=next.remove();var pipe=graph.pipes().get(step[1]);int at=pipe.first()==step[0]?pipe.second():pipe.first();
                if(reached.containsKey(at))continue;
                var node=nodes==null?graph.reservoirs().get(at):nodes.get(at);
                if(!node.junction()||node.inventory().tower()!=null||node.elevation()>height||pipe.crest()>height)continue;
                reached.put(at,step[1]);walked++;
                if(node.state().mass()/node.state().volume()<density*(1-LIGHTER)) {
                    if(still==null)still=still(graph,model,flows,edges,scratch);
                    if(!still[at]||!node.inventory().solids().empty()||PassiveNetwork.unsized(node))continue;
                    var taken=take(model,drum,node,end,port,checkpoint);if(taken==null)continue;
                    if(nodes==null)nodes=new ArrayList<>(graph.reservoirs());
                    nodes.set(vessel,taken.vessel);nodes.set(at,taken.fitting);drum=taken.vessel;any=true;
                    SolverDiagnostics.count(SolverDiagnostics.stillLineExchanges);
                    for(int n=at;n!=vessel;) {
                        int e=reached.get(n);var passed=graph.pipes().get(e);boolean down=passed.second()==n;
                        moved.add(List.of(new PipeTransfer(passed.id(),down?taken.fell:taken.rose,down?taken.rose:taken.fell)),1);
                        n=down?passed.first():passed.second();
                    }
                }
                for(int e:edges[at])if(e!=step[1]&&open(graph,committed,shut,e))next.add(new int[]{at,e});
            }
        }
        SolverDiagnostics.count(SolverDiagnostics.stillLineFittings,walked);
        return any?new Exchange(new PassiveNetwork(nodes,graph.pipes(),graph.scheduledTransfers()),moved.snapshot()):none;
    }
    static boolean liquidOutlet(PassiveNetwork.PhasePort port) {
        return port==PassiveNetwork.PhasePort.LIQUID||port==PassiveNetwork.PhasePort.BOOT_WATER||port==PassiveNetwork.PhasePort.BOOT_HC;
    }
    /** Whether connection {@code e} lets fluid by both ways at once. */
    private static boolean open(PassiveNetwork graph,PassiveNetwork committed,boolean[] shut,int e) {
        var pipe=graph.pipes().get(e);
        return !shut[e]&&pipe.bothWays()&&committed.pipes().get(e).effectiveBlockedDirections()==0;
    }
    /** Per node, whether every connection of it moves no more than a gauge reads. */
    private static boolean[] still(PassiveNetwork graph,FluidThermodynamics model,double[] flows,int[][] edges,MixtureViscosity.Workspace scratch) {
        var still=new boolean[edges.length];
        for(int n=0;n<still.length;n++) {
            still[n]=graph.reservoirs().get(n).junction();
            for(int k=0;k<edges[n].length&&still[n];k++){double q=Math.abs(flows[edges[n][k]]);still[n]=q==0||q<=NetworkReduction.resolutionFlow(graph,model,edges[n][k],scratch);}
        }
        return still;
    }
    /** The liquid, m3, a vessel's {@code port} draws first; 0 where it draws gas. */
    static double outletVolume(FluidThermodynamics.State state,PassiveNetwork.PhasePort port) {
        double water=port==PassiveNetwork.PhasePort.BOOT_HC?0:FluidThermodynamics.phaseVolume(state,FluidThermodynamics.AQUEOUS),oil=port==PassiveNetwork.PhasePort.BOOT_WATER?0:FluidThermodynamics.phaseVolume(state,FluidThermodynamics.OIL);
        return Math.max(0,water)+Math.max(0,oil);
    }
    private record Taken(PassiveNetwork.Reservoir vessel,PassiveNetwork.Reservoir fitting,PipeTransfer.Stream fell,PipeTransfer.Stream rose) {}
    /** {@code node}'s fluid for the same mass of what {@code vessel}'s outlet gives; null where the vessel has no room or no liquid for it, or a flash is refused. */
    private static Taken take(FluidThermodynamics model,PassiveNetwork.Reservoir vessel,PassiveNetwork.Reservoir node,PortEnd end,PassiveNetwork.PhasePort port,Runnable checkpoint) {
        var stream=PortStreams.endStream(model,vessel.state(),end);
        if(stream==null||!FluidThermodynamics.holdsLiquid(stream))return null;
        double[] own=node.inventory().moles(),held=vessel.inventory().moles(),down=PhaseLayout.totalAmounts(stream);
        double mass=PassiveNetwork.bufferMass(node,model),share=mass/stream.mass();
        // What the gas takes in the vessel: its volume at the vessel's pressure, in the space over its liquid. A lighter liquid needs none.
        double rises=FluidThermodynamics.phaseVolume(node.state(),FluidThermodynamics.GAS)*(mass/node.state().mass())*(node.state().pressure()/vessel.state().pressure());
        if(rises>ROOM*Math.max(0,vessel.inventory().volume()-vessel.state().condensedVolume()-vessel.inventory().solids().volume())||share*stream.volume()>ROOM*outletVolume(vessel.state(),port))return null;
        for(int c=0;c<down.length;c++){down[c]*=share;held[c]+=own[c]-down[c];if(!(held[c]>=0))return null;}
        double energy=share*stream.enthalpy();
        try {
            // Both are restated at the start: the vessel closed to what it holds, the fitting's pressure by the step's balance, whose terms these are: the head of the liquid in the vessel, and the line's column from the vessel's own height. It stands under the outlet's liquid.
            var solids=vessel.inventory().solids();var inventory=vessel.inventory().with(held,vessel.inventory().internalEnergy()+(node.inventory().internalEnergy()-energy),solids);
            var atPressure=model.flashTP(vessel.state().temperature(),vessel.state().pressure(),held.clone(),checkpoint);if(!solids.empty())atPressure=atPressure.withSolids(solids);
            double under=vessel.state().pressure()+PortStreams.portHead(model,vessel,port,vessel.state())+stream.mass()/stream.volume()*PassiveStepSolver.GRAVITY*(vessel.elevation()-node.elevation());
            var state=model.flashTP(stream.temperature(),under,PhaseLayout.totalAmounts(stream),checkpoint);
            return new Taken(new PassiveNetwork.Reservoir(vessel.id(),vessel.elevation(),SoluteExchange.stated(model,vessel.state(),inventory,atPressure,checkpoint),vessel.kind(),inventory),
                    new PassiveNetwork.Reservoir(node.id(),node.elevation(),state,node.kind(),node.inventory().with(down,energy,SolidInventory.EMPTY).withPlaceholder(false)),
                    PipeTransfer.of(0,stream,mass,true).forward(),rising(node,mass));
        } catch(IllegalArgumentException|com.wormzjl.icheme.science.fluid.solver.SparseNewton.Nonconvergence refused){return null;}
    }
    /** What a fitting gives up: its own amounts, each in the phases its state holds it in. */
    private static PipeTransfer.Stream rising(PassiveNetwork.Reservoir node,double mass) {
        var state=node.state();double[] own=node.inventory().moles(),total=state.totals(),volumes=new double[3];double[][] rows=new double[3][own.length];
        for(int phase:new int[]{FluidThermodynamics.OIL,FluidThermodynamics.AQUEOUS,FluidThermodynamics.GAS}) {
            int slot=state.slot(phase),row=phase==FluidThermodynamics.GAS?2:phase==FluidThermodynamics.OIL?0:1;if(slot<0)continue;
            double[] amounts=state.amountsView(slot);
            for(int c=0;c<own.length;c++)if(total[c]>0)rows[row][c]=own[c]*(amounts[c]/total[c]);
            volumes[row]=mass/state.mass()*state.slotVolume(slot);
        }
        for(int c=0;c<own.length;c++)if(!(total[c]>0))rows[2][c]=own[c];
        return new PipeTransfer.Stream(mass,rows,volumes);
    }
}
