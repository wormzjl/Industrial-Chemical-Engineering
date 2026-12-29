package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.SolverOwnership;
import com.wormzjl.icheme.science.machine.CentrifugalPump;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * What the solve of a large joined network does not try again and again (batch 2026-12-25-amine-absorption, NETWORK_FAULTS_REVIEW.md, section 22): a main whose only way out is
 * shut, a pump that cannot lift into the empty line above it, and a step size that the refusals before it already rule out.
 */
class JoinedMainTest extends PortFixture {
    private static final PipeResistance.Geometry LINE=new PipeResistance.Geometry(5,.1,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final PipeResistance.Geometry RISER=new PipeResistance.Geometry(30,.1,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private final SolveTally tally=new SolveTally();
    private final PassiveIntervalSolver solver=new PassiveIntervalSolver(model,SolverOwnership.confinedToCurrentThread(),tally);
    private static FlowControl.ControlValve asks(double massFlow,long sensor){return new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,massFlow,new UUID(8,sensor),0);}

    /** Three supplies of nitrogen through a flow valve each into a main, and one valve out of it; a drum on the third fills all the while. */
    private PassiveNetwork main(double out) {
        var nodes=new ArrayList<PassiveNetwork.Reservoir>();
        for(int i=0;i<3;i++)nodes.add(new PassiveNetwork.Reservoir(1+i,0,nitrogenAt((8+i)*1e5),PassiveNetwork.NodeKind.GENERATOR));
        for(int i=0;i<3;i++)nodes.add(PassiveNetwork.placeholderJunction(4+i,0,nitrogenAt(6e5)));
        nodes.add(new PassiveNetwork.Reservoir(7,0,nitrogenAt(2e5),PassiveNetwork.NodeKind.VOID));
        double[] n=nitrogenAt(2e5).vaporAmounts();for(int c=0;c<n.length;c++)n[c]*=50/nitrogenAt(2e5).volume();
        nodes.add(new PassiveNetwork.Reservoir(8,0,model.flashTP(298.15,2e5,n,NOOP)));
        var pipes=new ArrayList<PassiveNetwork.Pipe>();
        for(int i=0;i<3;i++)pipes.add(new PassiveNetwork.Pipe(11+i,i,3+i,LINE,asks(.1*(1+i),1+i)));
        pipes.add(new PassiveNetwork.Pipe(14,3,4,LINE));pipes.add(new PassiveNetwork.Pipe(15,4,5,LINE));pipes.add(new PassiveNetwork.Pipe(16,5,6,LINE,asks(out,4)));
        pipes.add(new PassiveNetwork.Pipe(17,2,7,LINE,asks(.01,5)));
        return PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,pipes),model);
    }
    /** The user takes 0.5 kg/s, then nothing: the main fills to its strongest supply and stands, at every slice without a pass that fails. */
    @Test void aMainWhoseUserIsShutStands() {
        var graph=main(.5);PassiveIntervalSolver.Result run=null;
        for(int slice=0;slice<6;slice++) {
            if(slice==2){var pipes=new ArrayList<>(graph.pipes());pipes.set(5,pipes.get(5).withControl(asks(0,4)));graph=new PassiveNetwork(graph.reservoirs(),pipes,graph.scheduledTransfers());}
            solver.replayStart(graph,run);tally.begin(5);run=solver.solve(graph,5,PassiveIntervalSolver.Settings.defaults(),NOOP);graph=run.graph();
            System.out.println("JOINED_MAIN slice="+slice+" flows="+java.util.Arrays.toString(run.endpointFlows())+" modes="+run.endpointModes()+" "+tally.line());
            if(slice<2){assertEquals(.5,run.endpointFlows()[5],1e-6);continue;}
            assertEquals(.01,run.endpointFlows()[6],1e-9,"the drum fills on");
            for(int e=0;e<6;e++)assertEquals(0,run.endpointFlows()[e],1e-9,"connection "+e+" in slice "+slice);
            assertEquals(10e5,graph.reservoirs().get(4).state().pressure(),200,"the main stands at its strongest supply");
            assertEquals(0,tally.failedPasses(),"slice "+slice);
            assertTrue(tally.passes()<=8,"passes in slice "+slice+": "+tally.passes());
        }
    }

    /** A pump at a tenth of its speed under an empty line that climbs 24 m lifts 0.5 m: it stands, and the line stays empty. */
    @Test void aPumpThatCannotLiftIntoItsEmptyLineStands() {
        var pump=new CentrifugalPump(.02,50,.7,1475);var receiver=PassiveNetwork.emptyVessel(6,24,20,model);var built=receiver.state();
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,waterSupply(1.02e5),PassiveNetwork.NodeKind.GENERATOR),PassiveNetwork.placeholderJunction(2,0,built),PassiveNetwork.placeholderJunction(3,0,built),
                PassiveNetwork.placeholderJunction(4,12,built),PassiveNetwork.placeholderJunction(5,24,built),receiver);
        var pipes=List.of(new PassiveNetwork.Pipe(11,0,1,LINE),new PassiveNetwork.Pipe(12,1,2,LINE,new FlowControl.Machine(pump,0,true)),new PassiveNetwork.Pipe(13,2,3,RISER),
                new PassiveNetwork.Pipe(14,3,4,RISER),new PassiveNetwork.Pipe(15,4,5,LINE));
        var graph=PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,pipes),model);PassiveIntervalSolver.Result run=null;
        for(double speed:new double[]{0,.1,.1,1}) {
            var turned=new ArrayList<>(graph.pipes());turned.set(1,turned.get(1).withControl(new FlowControl.Machine(pump,speed,true)));graph=new PassiveNetwork(graph.reservoirs(),turned,graph.scheduledTransfers());
            solver.replayStart(graph,run);tally.begin(1);run=solver.solve(graph,1,PassiveIntervalSolver.Settings.defaults(),NOOP);graph=run.graph();
            int empty=0;for(var node:graph.reservoirs())if(node.junction()&&node.inventory().placeholder())empty++;
            System.out.println("EMPTY_LINE speed="+speed+" empty="+empty+" flow="+run.endpointFlows()[1]+" modes="+run.endpointModes()+" "+tally.line());
            if(speed<1){assertEquals(0,run.endpointFlows()[1],1e-9);assertEquals(3,empty,"nothing was filled at speed "+speed);assertEquals(0,tally.failedPasses(),"speed "+speed);
                // Its drive reads the speed it needs off the head: 24 m of water and what the receiver stands over the supply.
                if(speed>0){double lift=receiver.state().pressure()-1.02e5+985*9.81*24;assertEquals(lift,run.endpointHeads()[1],.03*lift,"what the line asks, at speed "+speed);
                double asked=com.wormzjl.icheme.science.machine.SpeedControl.requiredSpeed(pump,.01,run.endpointHeads()[1],985,1.02e5,1,.1,1.2);assertTrue(asked>.65,"its drive's speed "+asked);}}
            else{assertTrue(run.endpointFlows()[1]>1,"at its full speed it lifts");assertEquals(0,empty);}
        }
    }

    /** A closed vessel of 5 m3 that 1 kg/s of nitrogen fills from 1.2 bar changes by 15 % a second: the first size is 4 s, and two refusals name one that passes. */
    @Test void twoRefusalsNameTheSizeThatPasses() {
        double[] n=nitrogenAt(1.2e5).vaporAmounts();for(int c=0;c<n.length;c++)n[c]*=5/nitrogenAt(1.2e5).volume();
        var graph=PassiveNetwork.mintJunctions(new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,nitrogenAt(20e5),PassiveNetwork.NodeKind.GENERATOR),PassiveNetwork.placeholderJunction(2,0,nitrogenAt(1.2e5)),
                new PassiveNetwork.Reservoir(3,0,model.flashTP(298.15,1.2e5,n,NOOP))),List.of(new PassiveNetwork.Pipe(11,0,1,LINE,asks(1,1)),new PassiveNetwork.Pipe(12,1,2,LINE))),model);
        double before=graph.reservoirs().get(2).inventory().moles()[nitrogen];
        solver.replayStart(graph,null);tally.begin(8);var run=solver.solve(graph,8,PassiveIntervalSolver.Settings.defaults(),NOOP);
        System.out.println("REFUSED_SIZES refused="+run.rejectedSubsteps()+" "+tally.line());
        assertTrue(run.rejectedSubsteps()<=3,"sizes refused: "+run.rejectedSubsteps());
        assertEquals(8/mw[nitrogen],run.graph().reservoirs().get(2).inventory().moles()[nitrogen]-before,1e-6*8/mw[nitrogen],"all of it arrives");
    }
}
