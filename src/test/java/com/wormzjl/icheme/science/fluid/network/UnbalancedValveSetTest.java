package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A gas header whose every way in and out is a flow valve (batch 2026-12-23-test-world-hydroprocessing, fault 42): two supplies
 * at 160 and 170 bar, an outlet into 150 bar and a branch into 158 bar that passes only where the header stands above it. Where
 * the set flows do not balance no pressure of the header gives them all, and the plant's header moves until one valve stands
 * wide open. The hydroprocessing unit's recycle header held its network for good in a feed outage: 1.264 kg/s came, its
 * quench valve asked for 1.53, and the reactor's own line was shut.
 */
class UnbalancedValveSetTest extends PortFixture {
    private static final PipeResistance.Geometry LINE=new PipeResistance.Geometry(5,.1,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final UUID SENSOR=new UUID(7,9);
    private static final int FIRST=0,SECOND=1,OUTLET=2,BRANCH=3;

    private PassiveNetwork.Pipe valve(long id,int from,int to,double flow) {
        return new PassiveNetwork.Pipe(id,from,to,LINE,new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,flow,SENSOR,0));
    }
    private PassiveNetwork header(double first,double second,double outlet,double branch) {
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,nitrogenAt(160e5),PassiveNetwork.NodeKind.GENERATOR),new PassiveNetwork.Reservoir(2,0,nitrogenAt(170e5),PassiveNetwork.NodeKind.GENERATOR),
                PassiveNetwork.placeholderJunction(3,0,nitrogenAt(151e5)),PassiveNetwork.placeholderJunction(4,0,nitrogenAt(151e5)),
                new PassiveNetwork.Reservoir(5,0,nitrogenAt(150e5),PassiveNetwork.NodeKind.VOID),new PassiveNetwork.Reservoir(6,0,nitrogenAt(158e5),PassiveNetwork.NodeKind.VOID));
        var pipes=List.of(valve(11,0,2,first),valve(12,1,2,second),valve(13,3,4,outlet),valve(14,3,5,branch),new PassiveNetwork.Pipe(15,2,3,LINE));
        return PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,pipes),model);
    }
    private PassiveIntervalSolver.Result run(double first,double second,double outlet) {
        var balanced=header(.6,.6,1.2,10);
        return run(balanced,balanced.reservoirs().get(5),header(first,second,outlet,10).pipes().subList(0,BRANCH),balanced.pipes().get(BRANCH));
    }
    /** Three slices of the valves {@code asked} and the branch {@code branch} to {@code end} after one of the balanced header, each of which commits whole. */
    private PassiveIntervalSolver.Result run(PassiveNetwork balanced,PassiveNetwork.Reservoir end,List<PassiveNetwork.Pipe> asked,PassiveNetwork.Pipe branch) {
        var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result committed=null;var graph=balanced;
        for(int slice=0;slice<4;slice++) {
            if(slice==1) {
                var nodes=new ArrayList<>(graph.reservoirs());nodes.set(5,end);var pipes=new ArrayList<>(asked);pipes.add(branch);pipes.add(graph.pipes().getLast());
                graph=new PassiveNetwork(nodes,pipes,graph.scheduledTransfers());
            }
            solver.replayStart(graph,committed);committed=solver.solve(graph,1,PassiveIntervalSolver.Settings.defaults(),NOOP);graph=committed.graph();
            assertEquals(1,committed.advancedSeconds(),0,"slice "+slice+" commits whole");
        }
        return committed;
    }
    private static String describe(PassiveIntervalSolver.Result run) {
        return Arrays.toString(run.endpointFlows())+" "+run.endpointModes()+" header "+run.graph().reservoirs().get(3).state().pressure()+" Pa";
    }

    /** The outlet asks for more than the supplies bring: the header falls to the outlet's pressure and its valve stands open. */
    @Test void anOutletAskedForMoreThanComesStandsOpen() {
        var run=run(.6,.6,1.5);var flows=run.endpointFlows();
        assertEquals(1.2,flows[OUTLET],1e-6,describe(run));
        assertEquals(FlowControl.Mode.VALVE_OPEN,run.endpointModes().get(OUTLET),describe(run));
        assertEquals(0,flows[BRANCH],0,describe(run));
        assertTrue(run.graph().reservoirs().get(3).state().pressure()<150.5e5,"the header stands just over the outlet's 150 bar: "+describe(run));
    }

    /** The same with a piston compressor for the second supply: its displacement gives a flow, and no pressure of the header. */
    @Test void aCompressorsFlowIsAsSetAsAValves() {
        var balanced=header(.6,.6,1.2,10);var nodes=new ArrayList<>(balanced.reservoirs());nodes.set(1,new PassiveNetwork.Reservoir(2,0,nitrogenAt(140e5),PassiveNetwork.NodeKind.GENERATOR));
        double volume=.6/nitrogenAt(140e5).mass();var pipes=new ArrayList<>(balanced.pipes());pipes.set(SECOND,new PassiveNetwork.Pipe(12,1,2,LINE,new FlowControl.Compressor(volume,3)));
        var asked=new ArrayList<>(pipes.subList(0,BRANCH));asked.set(OUTLET,valve(13,3,4,1.5));
        var run=run(new PassiveNetwork(nodes,pipes),nodes.get(5),asked,pipes.get(BRANCH));var flows=run.endpointFlows();
        assertEquals(.6,flows[SECOND],.02,describe(run));
        assertEquals(flows[FIRST]+flows[SECOND],flows[OUTLET],1e-6,describe(run));
        assertEquals(FlowControl.Mode.VALVE_OPEN,run.endpointModes().get(OUTLET),describe(run));
        assertEquals(0,flows[BRANCH],0,describe(run));
    }

    /** The supplies are asked for more than the outlet takes: the header rises until the branch into the higher pressure takes the rest. */
    @Test void aHeaderWithMoreThanItsOutletTakesOpensItsBranch() {
        var run=run(.6,.6,1);var flows=run.endpointFlows();
        assertEquals(1,flows[OUTLET],1e-6,describe(run));
        assertEquals(.2,flows[BRANCH],1e-6,describe(run));
        assertTrue(run.graph().reservoirs().get(3).state().pressure()>158e5,"the header stands over the branch's 158 bar: "+describe(run));
    }

    /**
     * A third supply at 140 bar, asked for all it has, is shut by the header over it, and the other two bring more than the
     * outlet takes: the header rises to the weaker one, whose valve stands open and passes what is left.
     */
    @Test void aSupplyOfTooMuchGivesWay() {
        var weak=new PassiveNetwork.Reservoir(6,0,nitrogenAt(140e5),PassiveNetwork.NodeKind.GENERATOR);
        var committed=run(header(.6,.6,1.2,0),weak,header(.6,.6,1,0).pipes().subList(0,BRANCH),valve(14,5,2,10));var flows=committed.endpointFlows();
        assertEquals(.4,flows[FIRST],1e-6,describe(committed));assertEquals(.6,flows[SECOND],1e-6,describe(committed));assertEquals(1,flows[OUTLET],1e-6,describe(committed));
        assertEquals(0,flows[BRANCH],0,describe(committed));assertEquals(160e5,committed.graph().reservoirs().get(3).state().pressure(),.5e5,describe(committed));
    }

    /**
     * The same header with a back-pressure valve, shut at its set of 155 bar, for the branch: the supplies are asked for more than the outlet
     * takes, and the header rises to that set before it reaches the weaker supply's 160 bar. The valve opens, holds it and takes the rest.
     */
    @Test void aShutPressureValveTakesWhatAHeaderHasTooMuch() {
        var end=new PassiveNetwork.Reservoir(6,0,nitrogenAt(140e5),PassiveNetwork.NodeKind.VOID);
        var relief=new PassiveNetwork.Pipe(14,3,5,LINE,new FlowControl.ControlValve(FlowControl.ValveSource.PRESSURE,155e5,SENSOR,0));
        var before=header(.6,.6,1.2,0);var nodes=new ArrayList<>(before.reservoirs());nodes.set(5,end);var pipes=new ArrayList<>(before.pipes());pipes.set(BRANCH,relief);
        var balanced=new PassiveNetwork(nodes,pipes,before.scheduledTransfers());
        var run=run(balanced,end,header(.6,.6,1,0).pipes().subList(0,BRANCH),relief);var flows=run.endpointFlows();
        assertEquals(.6,flows[FIRST],1e-6,describe(run));assertEquals(.6,flows[SECOND],1e-6,describe(run));assertEquals(1,flows[OUTLET],1e-6,describe(run));
        assertEquals(.2,flows[BRANCH],1e-6,describe(run));assertEquals(FlowControl.Mode.VALVE_REGULATING,run.endpointModes().get(BRANCH),describe(run));
        assertEquals(155e5,run.graph().reservoirs().get(3).state().pressure(),1,describe(run));
    }

    /**
     * A hydrogen header (batch 2026-12-25-amine-absorption): a valve gives a unit's product to a compressor, whose header feeds a user's flow
     * valve, an import at 156 bar and a spillback to the compressor's suction at 160. The user takes 1.34 and the import gives what the unit does
     * not; then the unit gives more than the user takes. The import shuts, the header rises to the spillback's set, and the suction rises to the
     * unit's pressure, whose valve stands open and passes what the user takes: what goes round the spillback changes no balance. Then the unit gives 0.36: the spillback
     * shuts, the header falls to the import's pressure and the import gives the rest again.
     */
    @Test void aHeadersSpillbackOpensWhenItsImportShuts() {
        double user=1.34,volume=1.6/nitrogenAt(22e5).mass();
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,nitrogenAt(22e5),PassiveNetwork.NodeKind.GENERATOR),PassiveNetwork.placeholderJunction(2,0,nitrogenAt(10e5)),
                PassiveNetwork.placeholderJunction(3,0,nitrogenAt(156e5)),new PassiveNetwork.Reservoir(4,0,nitrogenAt(152e5),PassiveNetwork.NodeKind.VOID),
                new PassiveNetwork.Reservoir(5,0,nitrogenAt(156e5),PassiveNetwork.NodeKind.GENERATOR));
        var spillback=new PassiveNetwork.Pipe(25,2,1,LINE,new FlowControl.ControlValve(FlowControl.ValveSource.PRESSURE,160e5,SENSOR,0));
        var graph=PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,List.of(valve(21,0,1,.6),new PassiveNetwork.Pipe(22,1,2,LINE,new FlowControl.Compressor(volume,20)),valve(23,2,3,user),
                new PassiveNetwork.Pipe(24,4,2,LINE),spillback)),model);
        var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result committed=null;
        for(int slice=0;slice<7;slice++) {
            if(slice==2||slice==4){var pipes=new ArrayList<>(graph.pipes());pipes.set(0,valve(21,0,1,slice==2?1.42:.36));graph=new PassiveNetwork(graph.reservoirs(),pipes,graph.scheduledTransfers());}
            solver.replayStart(graph,committed);committed=solver.solve(graph,1,PassiveIntervalSolver.Settings.defaults(),NOOP);graph=committed.graph();
            assertEquals(1,committed.advancedSeconds(),0,"slice "+slice+" commits whole");
            if(slice==1)assertEquals(user-.6,committed.endpointFlows()[3],1e-6,"the import gives the rest: "+Arrays.toString(committed.endpointFlows()));
            if(slice==3) {
                var flows=committed.endpointFlows();String said=Arrays.toString(flows)+" "+committed.endpointModes();
                assertEquals(user,flows[2],1e-6,said);assertEquals(user,flows[0],1e-6,said);assertEquals(0,flows[3],0,said);
                assertEquals(flows[1]-user,flows[4],1e-6,said);assertTrue(flows[4]>.1,said);
                assertEquals(FlowControl.Mode.VALVE_OPEN,committed.endpointModes().get(0),said);
                assertEquals(160e5,graph.reservoirs().get(2).state().pressure(),1,said);assertEquals(22e5,graph.reservoirs().get(1).state().pressure(),.1e5,said);
            }
        }
        var flows=committed.endpointFlows();String said=Arrays.toString(flows)+" "+committed.endpointModes();
        assertEquals(.36,flows[0],1e-6,said);assertEquals(user,flows[2],1e-6,said);assertEquals(user-.36,flows[3],1e-6,said);assertEquals(0,flows[4],0,said);
        assertEquals(156e5,graph.reservoirs().get(2).state().pressure(),.1e5,said);
    }

    /**
     * The same header at rest on its spillback, its user nearly shut; then the user opens for {@code draw}, over three times what the compressor gives, and the header falls
     * to the import's 156 bar, under the spillback's set of 160. A valve that holds a pressure passes gas only down its own pressure difference, so the spillback
     * shuts within the step that opens the user: asked for the set, it would draw the gas back out of the compressor's suction.
     */
    @Test void aSpillbackWhoseHeaderFallsUnderItsSetShuts() {
        double draw=5.5,volume=1.6/nitrogenAt(22e5).mass();
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,nitrogenAt(22e5),PassiveNetwork.NodeKind.GENERATOR),PassiveNetwork.placeholderJunction(2,0,nitrogenAt(22e5)),
                PassiveNetwork.placeholderJunction(3,0,nitrogenAt(160e5)),new PassiveNetwork.Reservoir(4,0,nitrogenAt(145e5),PassiveNetwork.NodeKind.VOID),
                new PassiveNetwork.Reservoir(5,0,nitrogenAt(156e5),PassiveNetwork.NodeKind.GENERATOR));
        var spillback=new PassiveNetwork.Pipe(25,2,1,LINE,new FlowControl.ControlValve(FlowControl.ValveSource.PRESSURE,160e5,SENSOR,0));
        var graph=PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,List.of(valve(21,0,1,1.5),new PassiveNetwork.Pipe(22,1,2,LINE,new FlowControl.Compressor(volume,20)),valve(23,2,3,.05),
                new PassiveNetwork.Pipe(24,4,2,LINE),spillback)),model);
        var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result committed=null;
        for(int slice=0;slice<6;slice++) {
            if(slice==3){var pipes=new ArrayList<>(graph.pipes());pipes.set(2,valve(23,2,3,draw));graph=new PassiveNetwork(graph.reservoirs(),pipes,graph.scheduledTransfers());}
            solver.replayStart(graph,committed);SolverDiagnostics.reset();SolverDiagnostics.ENABLED=true;
            try{committed=solver.solve(graph,4,PassiveIntervalSolver.Settings.defaults(),NOOP);graph=committed.graph();}finally{SolverDiagnostics.ENABLED=false;}
            assertEquals(slice==3?1:0,SolverDiagnostics.sample().value("reversedValvesShut"),"slice "+slice+": the valve is shut on the failed pass of the step that opens the user, and stays shut");
            var flows=committed.endpointFlows();String said="slice "+slice+": "+Arrays.toString(flows)+" "+committed.endpointModes()+" header "+graph.reservoirs().get(2).state().pressure();
            assertEquals(4,committed.advancedSeconds(),0,said);
            assertTrue(committed.averageMassFlows()[4]>=0&&flows[4]>=0,"no gas goes back through the spillback: "+said);
            if(slice==2){assertEquals(FlowControl.Mode.VALVE_REGULATING,committed.endpointModes().get(4),said);assertEquals(160e5,graph.reservoirs().get(2).state().pressure(),1,said);}
            if(slice>=3) {
                assertEquals(FlowControl.Mode.CLOSED,committed.endpointModes().get(4),said);assertEquals(0,flows[4],0,said);assertEquals(draw,flows[2],1e-6,said);
                assertTrue(graph.reservoirs().get(2).state().pressure()<157e5,said);
            }
        }
    }

    /**
     * The gas of a reactor (batch 2026-12-25-amine-absorption): a compressor on a supply {@code supply} feeds a quench valve set for .94 kg/s into 135 bar and the
     * reactor's own inlet, an open line into 135.2 that lets nothing back.
     */
    private PassiveNetwork quenched(double supply) {
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,nitrogenAt(supply),PassiveNetwork.NodeKind.GENERATOR),PassiveNetwork.placeholderJunction(2,0,nitrogenAt(136e5)),
                new PassiveNetwork.Reservoir(3,0,nitrogenAt(135e5),PassiveNetwork.NodeKind.VOID),new PassiveNetwork.Reservoir(4,0,nitrogenAt(135.2e5),PassiveNetwork.NodeKind.VOID));
        return PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,List.of(new PassiveNetwork.Pipe(31,0,1,LINE,new FlowControl.Compressor(2/nitrogenAt(100e5).mass(),3)),valve(32,1,2,.94),
                new PassiveNetwork.Pipe(33,1,3,LINE))),model);
    }

    /**
     * The compressor gives 2 kg/s, and both ways take gas. Then its supply falls to 46 bar, close to its largest ratio, and it passes less than the quench asks for: the valve
     * stands open and passes that, and nothing runs back out of the reactor's inlet. The supply comes back, and the inlet takes its share again.
     */
    @Test void aStarvedValveOpensBeforeAOneWayEndShuts() {
        var graph=quenched(100e5);var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result committed=null;
        for(int slice=0;slice<6;slice++) {
            if(slice==2||slice==4){var nodes=new ArrayList<>(graph.reservoirs());nodes.set(0,new PassiveNetwork.Reservoir(1,0,nitrogenAt(slice==2?46e5:100e5),PassiveNetwork.NodeKind.GENERATOR));graph=new PassiveNetwork(nodes,graph.pipes(),graph.scheduledTransfers());}
            solver.replayStart(graph,committed);committed=solver.solve(graph,1,PassiveIntervalSolver.Settings.defaults(),NOOP);graph=committed.graph();
            var flows=committed.endpointFlows();String said="slice "+slice+" "+Arrays.toString(flows)+" "+committed.endpointModes();
            assertEquals(1,committed.advancedSeconds(),0,said);assertEquals(flows[0],flows[1]+flows[2],1e-6,said);
            if(slice==2||slice==3) {
                assertTrue(flows[0]>.01&&flows[0]<.94,said);assertEquals(flows[0],flows[1],1e-6,said);assertEquals(0,flows[2],0,said);
                assertEquals(FlowControl.Mode.VALVE_OPEN,committed.endpointModes().get(1),said);
            } else {assertEquals(.94,flows[1],1e-6,said);assertTrue(flows[2]>.5,said);}
        }
    }

    /** A drum of 50 m3 of gas at {@code pressure}. */
    private PassiveNetwork.Reservoir drum(double pressure){return new PassiveNetwork.Reservoir(1,0,model.initialNitrogenCharge(50,298.15,pressure,NOOP),PassiveNetwork.NodeKind.RESERVOIR);}

    /**
     * A back-pressure valve that holds the gas ahead of it at 142 bar feeds a compressor from a drum at 142.5. Then the drum stands at 141.9: the set asks for gas back out of
     * the compressor. The valve shuts, and the compressor stands on its own suction.
     */
    @Test void aValveWhoseSetAsksForGasShutsBeforeItsCompressor() {
        var nodes=List.of(drum(142.5e5),PassiveNetwork.placeholderJunction(2,0,nitrogenAt(100e5)),PassiveNetwork.placeholderJunction(3,0,nitrogenAt(135e5)),new PassiveNetwork.Reservoir(4,0,nitrogenAt(135e5),PassiveNetwork.NodeKind.VOID),
                PassiveNetwork.placeholderJunction(5,0,nitrogenAt(142e5)));
        var graph=PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,List.of(new PassiveNetwork.Pipe(41,1,2,LINE,new FlowControl.Compressor(2/nitrogenAt(100e5).mass(),3)),
                new PassiveNetwork.Pipe(42,4,1,LINE,new FlowControl.ControlValve(FlowControl.ValveSource.PRESSURE,142e5,SENSOR,0)),new PassiveNetwork.Pipe(43,2,3,LINE),new PassiveNetwork.Pipe(44,0,4,LINE))),model);
        var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result committed=null;
        for(int slice=0;slice<4;slice++) {
            if(slice==2){var changed=new ArrayList<>(graph.reservoirs());changed.set(0,drum(141.9e5));graph=new PassiveNetwork(changed,graph.pipes(),graph.scheduledTransfers());}
            solver.replayStart(graph,committed);committed=solver.solve(graph,1,PassiveIntervalSolver.Settings.defaults(),NOOP);graph=committed.graph();
            String said="slice "+slice+" "+Arrays.toString(committed.endpointFlows())+" "+committed.endpointModes();
            assertEquals(1,committed.advancedSeconds(),0,said);
            if(slice<2)assertTrue(committed.endpointFlows()[0]>1,said);
            else{assertEquals(FlowControl.Mode.CLOSED,committed.endpointModes().get(1),said);assertEquals(0,committed.endpointFlows()[0],1e-6,said);}
        }
    }

    /**
     * A gas valve opens into a loop beside a make-up valve from a header at 160 bar. The header's import at 156 bar and the loop's own way out are shut on the pressures the solve
     * started from. The way out is taken back with the valve. The import is not while the make-up valve holds its flow: the header stands where it stood. Wide open, the valve joins the two.
     */
    @Test void anOpenedValveTakesBackItsOwnLineAlone() {
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,nitrogenAt(156e5),PassiveNetwork.NodeKind.GENERATOR),PassiveNetwork.placeholderJunction(2,0,nitrogenAt(160e5)),PassiveNetwork.placeholderJunction(3,0,nitrogenAt(130e5)),
                new PassiveNetwork.Reservoir(4,0,nitrogenAt(140e5),PassiveNetwork.NodeKind.GENERATOR),new PassiveNetwork.Reservoir(5,0,nitrogenAt(135e5),PassiveNetwork.NodeKind.VOID));
        var graph=new PassiveNetwork(nodes,List.of(new PassiveNetwork.Pipe(51,0,1,LINE),valve(52,1,2,.6),valve(53,3,2,2),new PassiveNetwork.Pipe(54,2,4,LINE)));
        for(var makeup:List.of(FlowControl.Mode.VALVE_REGULATING,FlowControl.Mode.VALVE_OPEN)) {
            boolean[] start={true,false,false,true},closed=start.clone();boolean joined=makeup==FlowControl.Mode.VALVE_OPEN;
            var modes=new ArrayList<>(List.of(FlowControl.Mode.PASSIVE,makeup,FlowControl.Mode.VALVE_REGULATING,FlowControl.Mode.PASSIVE));
            assertArrayEquals(new boolean[]{joined,false,false,true},OneWayClosures.reopenLine(graph,2,start,closed,modes),makeup.name());
            assertArrayEquals(new boolean[]{!joined,false,false,false},closed,makeup.name());
        }
    }
}
