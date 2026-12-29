package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Which of two lines is shut where both carry one forbidden flow across a junction ({@link PassiveStepSolver#plainBeside}, batch 2026-12-25-amine-absorption): a pump that lifts 500 kPa at no
 * flow draws water at 150 kPa and gives into a check valve that points back at it; the plain line behind the valve is open to 95 kPa.
 */
final class PlainLineClosureTest extends PortFixture {
    private static final PipeResistance.Geometry LINE=new PipeResistance.Geometry(3,.1,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final int NODE=1;

    /** The pump's line lets nothing into the valve's node, the plain line nothing out of it; {@code plainFirst}: the plain line stands before the pump's in the network. */
    private PassiveNetwork network(boolean plainFirst) {
        var bulk=PassiveNetwork.PhasePort.BULK;
        var lines=new ArrayList<>(List.of(new PassiveNetwork.Pipe(10,0,NODE,List.of(LINE),new FlowControl.Pump(.01,500_000),0,null,bulk,bulk,1),
                new PassiveNetwork.Pipe(11,NODE,2,List.of(LINE),new FlowControl.Passive(),0,null,bulk,bulk,1)));
        if(plainFirst)lines.add(lines.removeFirst());
        return new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,waterSupply(150_000),PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2,0,waterSupply(95_000),PassiveNetwork.NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(3,0,waterSupply(95_000),PassiveNetwork.NodeKind.VOID)),lines);
    }

    /**
     * Its run proves that the plain line is the one shut, in both orders of the lines and whichever of the two flows rounding makes the larger, and that a device's line whose neighbour
     * carries another flow, or is shut already, is shut itself.
     */
    @ParameterizedTest
    @ValueSource(booleans={false,true})
    void ofTwoLinesWithOneForbiddenFlowThePlainOneIsShut(boolean plainFirst) {
        var graph=network(plainFirst);int pump=plainFirst?1:0,plain=1-pump;
        for(double larger:new double[]{1,1+1e-12,1-1e-12}) {
            var flows=new double[2];flows[pump]=9.97*larger;flows[plain]=9.97;
            for(int edge=0;edge<2;edge++)assertEquals(plain,PassiveStepSolver.plainBeside(graph,flows,new boolean[2],edge));
        }
        var split=new double[2];split[pump]=9.97;split[plain]=5;
        assertEquals(pump,PassiveStepSolver.plainBeside(graph,split,new boolean[2],pump));
        var shut=new boolean[2];shut[plain]=true;
        assertEquals(pump,PassiveStepSolver.plainBeside(graph,new double[]{9.97,9.97},shut,pump));
    }

    /**
     * Its run proves that the pump presses its shutoff head, 650 kPa, on the valve over three intervals in both orders of the lines, with nothing passing and no step rejected: it is not
     * switched off, which would leave the valve's node at the 95 kPa behind.
     */
    @ParameterizedTest
    @ValueSource(booleans={false,true})
    void thePumpStandsAtItsShutoffHeadWhicheverLineStandsFirst(boolean plainFirst) {
        var graph=network(plainFirst);var solver=new PassiveIntervalSolver(model);
        for(int i=0;i<3;i++) {
            var r=solver.solve(graph,5,PassiveIntervalSolver.Settings.defaults(),NOOP);
            assertEquals(5,r.advancedSeconds(),1e-9);
            assertEquals(0,r.rejectedSubsteps(),"interval "+i);
            assertArrayEquals(new double[2],r.endpointFlows(),1e-9,"nothing passes, interval "+i);
            assertEquals(650_000,r.graph().reservoirs().get(NODE).state().pressure(),1_000,"at the valve, interval "+i);
            graph=r.graph();
        }
    }
}
