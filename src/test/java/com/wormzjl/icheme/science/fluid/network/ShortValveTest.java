package com.wormzjl.icheme.science.fluid.network;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * One flow valve asked for more than its line brings opens alone; the others of its island go on regulating (batch
 * 2026-12-25-amine-absorption). The hydrogen header makes one network of three units: the feed valve of a column, asked for
 * 30 kg/s of a line that brought less, opened the 16 flow valves of all three, and the slice had no result.
 */
class ShortValveTest extends PortFixture {
    private static final PipeResistance.Geometry LINE=new PipeResistance.Geometry(5,.1,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final double WITHIN=3;
    private static final int SHORT=2,OTHER=5;
    private static FlowControl.ControlValve asks(double massFlow,long sensor){return new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,massFlow,new UUID(7,sensor),0);}
    private PassiveNetwork.Reservoir fitting(long id){return PassiveNetwork.placeholderJunction(id,0,nitrogenAt(2e5));}
    private PassiveNetwork.Reservoir sink(long id){return new PassiveNetwork.Reservoir(id,0,nitrogenAt(2e5),PassiveNetwork.NodeKind.VOID);}
    /** Water at 6 bar feeds two lines of their own, each through two fittings to a flow valve into 2 bar. */
    private PassiveNetwork lines(double asked) {
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,waterSupply(6e5),PassiveNetwork.NodeKind.GENERATOR),fitting(2),fitting(3),sink(4),fitting(5),fitting(6),sink(7));
        var pipes=List.of(new PassiveNetwork.Pipe(11,0,1,LINE),new PassiveNetwork.Pipe(12,1,2,LINE),new PassiveNetwork.Pipe(13,2,3,LINE,asks(asked,1)),
                new PassiveNetwork.Pipe(14,0,4,LINE),new PassiveNetwork.Pipe(15,4,5,LINE),new PassiveNetwork.Pipe(16,5,6,LINE,asks(WITHIN,2)));
        return PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,pipes),model);
    }
    @Test void aValveShortOfItsSetOpensAlone() {
        var tally=new SolveTally();var solver=new PassiveIntervalSolver(model,com.wormzjl.icheme.science.fluid.SolverOwnership.confinedToCurrentThread(),tally);
        var graph=lines(WITHIN);PassiveIntervalSolver.Result run=null;
        for(double asked:new double[]{WITHIN,1000}) {
            var pipes=new ArrayList<>(graph.pipes());pipes.set(SHORT,pipes.get(SHORT).withControl(asks(asked,1)));graph=new PassiveNetwork(graph.reservoirs(),pipes,graph.scheduledTransfers());
            solver.replayStart(graph,run);tally.begin(1);run=solver.solve(graph,1,PassiveIntervalSolver.Settings.defaults(),NOOP);graph=run.graph();
            System.out.println("SHORT_VALVE asked="+asked+" flows="+run.endpointFlows()[SHORT]+", "+run.endpointFlows()[OTHER]+" modes="+run.endpointModes()+" "+tally.line());
            assertEquals(WITHIN,run.endpointFlows()[OTHER],1e-6*WITHIN,"the valve within reach passes its set");
            assertEquals(FlowControl.Mode.VALVE_REGULATING,run.endpointModes().get(OTHER));
            assertEquals(0,tally.openedAllPasses(),"no pass opened both");
        }
        assertEquals(FlowControl.Mode.VALVE_OPEN,run.endpointModes().get(SHORT),"asked for more than its line brings it stands open");
        assertTrue(run.endpointFlows()[SHORT]>50&&run.endpointFlows()[SHORT]<1000,"and passes what comes: "+run.endpointFlows()[SHORT]);
        assertTrue(tally.openedShortPasses()>0,"a failed pass opened it");
    }
}
