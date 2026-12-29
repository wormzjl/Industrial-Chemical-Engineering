package com.wormzjl.icheme.science.fluid.network;

import java.util.*;
import java.util.function.BiFunction;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A pumped liquid line that climbs over a high point to a flow valve and a low-pressure receiver (batch
 * 2026-12-22-test-world-vacuum-unit): the vacuum column's charge line, reduced to water. A 1.5 bar supply, a pump (0.02 m3/s,
 * 50 m), a 25 m riser to a fitting at the top, a 25 m down leg and a flow valve into a 14.7 kPa void. The heater inlet of a
 * vacuum unit stands 10 to 20 m over its column's nozzle, and the column asks for its feed when it starts, at up to twice
 * its design rate, whatever its line holds then.
 *
 * <p>Three things held the line for good, each at every step size: the pump, closed on its tie with the shut line it had
 * pressed up to its shutoff head, stayed closed when the valve opened ({@link DeviceModes#lawBehindOpening}); a first fill
 * began with the valve wide open ({@link DeviceModes#initialModes}); and a flow asked for that the pump cannot lift to the
 * high point has no root as a liquid ({@link LineCapacity}).
 */
class FlowValveLineTest extends PortFixture {
    private static final double RECEIVER=14668,SLICE=.2;
    private static final PipeResistance.Geometry LEG=new PipeResistance.Geometry(25,.1,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final PipeResistance.Geometry LINE=new PipeResistance.Geometry(5,.1,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final com.wormzjl.icheme.science.machine.CentrifugalPump PUMP=new com.wormzjl.icheme.science.machine.CentrifugalPump(.02,50,.7,1475);
    private static final UUID SENSOR=new UUID(7,7);
    private static final int TOP=3,VALVE=4;

    private static FlowControl.ControlValve asks(double massFlow){return new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,massFlow,SENSOR,0);}
    /** The line with its top {@code top} m up and its valve set to {@code flow} kg/s: fittings that hold nothing of the process yet, on the receiver's nitrogen. */
    private PassiveNetwork line(double top,double flow) {
        BiFunction<Long,Double,PassiveNetwork.Reservoir> fitting=(id,z)->PassiveNetwork.placeholderJunction(id,z,nitrogenAt(RECEIVER));
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,waterSupply(1.5e5),PassiveNetwork.NodeKind.GENERATOR),fitting.apply(2L,0.),fitting.apply(3L,0.),
                fitting.apply(4L,top),fitting.apply(5L,0.),new PassiveNetwork.Reservoir(6,0,nitrogenAt(RECEIVER),PassiveNetwork.NodeKind.VOID));
        var pipes=List.of(new PassiveNetwork.Pipe(11,0,1,LINE),new PassiveNetwork.Pipe(12,1,2,LINE,new FlowControl.Machine(PUMP,1,true)),
                new PassiveNetwork.Pipe(13,2,3,LEG),new PassiveNetwork.Pipe(14,3,4,LEG),new PassiveNetwork.Pipe(15,4,5,LINE,asks(flow)));
        return PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,pipes),model);
    }
    private static PassiveNetwork set(PassiveNetwork graph,double flow) {
        var pipes=new ArrayList<>(graph.pipes());pipes.set(VALVE,pipes.get(VALVE).withControl(asks(flow)));
        return new PassiveNetwork(graph.reservoirs(),pipes,graph.scheduledTransfers());
    }
    /** The last of {@code slices} slices of {@code graph}, each of which must commit whole; the valve shut for a slice first where {@code pressed}, the pump holding the line at its shutoff head. */
    private PassiveIntervalSolver.Result run(PassiveNetwork graph,double flow,boolean pressed,int slices) {
        var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result committed=null;
        for(int slice=pressed?-1:0;slice<slices;slice++) {
            graph=set(graph,slice<0?0:flow);solver.replayStart(graph,committed);
            committed=solver.solve(graph,SLICE,PassiveIntervalSolver.Settings.defaults(),NOOP);graph=committed.graph();
            assertEquals(SLICE,committed.advancedSeconds(),0,"slice "+slice+" at "+flow+" kg/s commits whole");
            if(slice<0){assertEquals(0,committed.endpointFlows()[VALVE],0,"a valve set to no flow is shut");assertEquals(FlowControl.Mode.CLOSED,committed.endpointModes().get(1),"the pump stands closed at its shutoff head");}
        }
        return committed;
    }
    private static String describe(PassiveIntervalSolver.Result run) {
        var top=run.graph().reservoirs().get(TOP).state();
        return "flow="+run.endpointFlows()[VALVE]+" valve="+run.endpointModes().get(VALVE)+" pump="+run.endpointModes().get(1)+" top="+top.pressure()+"Pa vapour="+top.vaporVolume();
    }

    /** The valve opens on a line its pump holds at the shutoff head, and passes what it is set to. */
    @Test void aPumpHeldShutByItsLineRunsAgainWhenTheValveOpens() {
        for(double flow:new double[]{.5,5,15,25}) {
            var run=run(line(12,flow),flow,true,2);
            assertEquals(flow,run.endpointFlows()[VALVE],1e-6*flow,describe(run));
            assertEquals(FlowControl.Mode.MOVER_LAW,run.endpointModes().get(1),describe(run));
            assertEquals(FlowControl.Mode.VALVE_REGULATING,run.endpointModes().get(VALVE),describe(run));
        }
    }

    /** The first fill of a line that holds none of its liquid yet passes what the valve is set to. */
    @Test void anEmptyLineFillsAtTheFlowItsValveIsSetTo() {
        for(double flow:new double[]{.5,5,15,25}) {
            var run=run(line(12,flow),flow,false,2);
            assertEquals(flow,run.endpointFlows()[VALVE],1e-6*flow,describe(run));
            assertEquals(0,run.graph().reservoirs().get(TOP).state().vaporVolume(),0,"the top is full of water: "+describe(run));
        }
    }

    /**
     * A valve asked for more than the pump lifts to the high point passes what the line carries full: the flow the same
     * riser delivers into a void at the top at the water's bubble pressure and {@link LineCapacity#MARGIN}, whatever more is
     * asked, from an empty line and from one at the pump's shutoff head.
     */
    @Test void aFlowTheLineCannotLiftSettlesAtWhatItCarriesFull() {
        double top=40,least=3170+LineCapacity.MARGIN;
        var whole=line(top,0);var nodes=new ArrayList<>(whole.reservoirs().subList(0,TOP));nodes.add(new PassiveNetwork.Reservoir(4,top,nitrogenAt(least),PassiveNetwork.NodeKind.VOID));
        var riser=new PassiveNetwork(nodes,whole.pipes().subList(0,TOP));
        var lifted=new PassiveIntervalSolver(model).solve(riser,SLICE,PassiveIntervalSolver.Settings.defaults(),NOOP);
        double carries=lifted.endpointFlows()[2];
        System.out.println("FLOW_VALVE_LINE riser carries "+carries+" kg/s");
        for(double asked:new double[]{carries*1.1,60,200})for(boolean pressed:new boolean[]{false,true}) {
            var run=run(line(top,asked),asked,pressed,3);
            System.out.println("FLOW_VALVE_LINE asked="+asked+" pressed="+pressed+" "+describe(run));
            assertEquals(carries,run.endpointFlows()[VALVE],.005*carries,describe(run));
            assertTrue(run.graph().reservoirs().get(TOP).state().pressure()>3170,"the top stands over the water's bubble pressure: "+describe(run));
            // Regulated on the line's limit it is full; wide open from an empty line, the top stands on its boiling point with a wisp of steam.
            var high=run.graph().reservoirs().get(TOP).state();
            assertTrue(Arrays.stream(high.vaporAmounts()).sum()<1e-5*high.mass()/mw[water],"the line stays full: "+describe(run));
            assertEquals(298.15,high.temperature(),.1,"the fitting's first fill holds the water's own heat: "+describe(run));
        }
    }

    /** Asked again for what it can lift, the line passes that. */
    @Test void aLimitedLineFollowsItsValveBackDown() {
        double top=40;var solver=new PassiveIntervalSolver(model);var graph=line(top,200);PassiveIntervalSolver.Result committed=null;
        for(double flow:new double[]{200,200,2,200,5}) {
            graph=set(graph,flow);solver.replayStart(graph,committed);
            committed=solver.solve(graph,SLICE,PassiveIntervalSolver.Settings.defaults(),NOOP);graph=committed.graph();
            assertEquals(SLICE,committed.advancedSeconds(),0,"the slice at "+flow+" kg/s commits whole");
            if(flow<100)assertEquals(flow,committed.endpointFlows()[VALVE],1e-6*flow,describe(committed));
        }
    }

    /** The run a valve's limit is read on ends at the first node that is no junction, holds its pump, and is none where the line branches. */
    @Test void aValvesRunIsItsUnbranchedLine() {
        var graph=line(12,5);
        assertEquals(List.of(new LineCapacity.Leg(0,0,1),new LineCapacity.Leg(1,1,2),new LineCapacity.Leg(2,2,3),new LineCapacity.Leg(3,3,4)),LineCapacity.run(graph,VALVE,new boolean[VALVE+1]));
        var nodes=new ArrayList<>(graph.reservoirs());nodes.add(new PassiveNetwork.Reservoir(9,12,nitrogenAt(RECEIVER),PassiveNetwork.NodeKind.VOID));
        var pipes=new ArrayList<>(graph.pipes());pipes.add(new PassiveNetwork.Pipe(19,TOP,6,LINE));
        var branched=new PassiveNetwork(nodes,pipes);
        assertEquals(List.of(),LineCapacity.run(branched,VALVE,new boolean[pipes.size()]));
        var closed=new boolean[pipes.size()];closed[pipes.size()-1]=true;
        assertEquals(4,LineCapacity.run(branched,VALVE,closed).size(),"a closed branch carries nothing");
    }

    /**
     * A shut flow valve and an open one read one column in their line: that of what comes to the valve, for nothing else ever fills it (batch 2026-12-25-amine-absorption).
     * U-500's exchanger as it was held, in water and nitrogen: a main line of {@code feed} kg/s falls 5 m, and beside it a valve 2 m over a fitting of gas leads to its foot.
     * The gas behind the valve stands over the valve's pressure by what the main line's fall weighs less its loss. Where that is less than 2 m of water, the water falls
     * through and the valve goes on its set; where it is more, the gas keeps the valve shut.
     */
    @org.junit.jupiter.params.ParameterizedTest @org.junit.jupiter.params.provider.CsvSource({"24, false", "28, true", "30, true"})
    void aValveOverGasReadsTheLiquidThatComesToIt(double feed,boolean falls) {
        double pressure=20e5,asked=8.8;var wide=new PipeResistance.Geometry(5,.2,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
        BiFunction<Double,Double,PipeResistance.Geometry> run=(length,bore)->new PipeResistance.Geometry(length,bore,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
        var nodes=List.of(new PassiveNetwork.Reservoir(1,5,waterSupply(30e5),PassiveNetwork.NodeKind.GENERATOR),new PassiveNetwork.Reservoir(2,5,waterSupply(pressure),PassiveNetwork.NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(3,3,nitrogenAt(pressure),PassiveNetwork.NodeKind.JUNCTION),new PassiveNetwork.Reservoir(4,0,waterSupply(pressure),PassiveNetwork.NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(5,0,waterSupply(pressure),PassiveNetwork.NodeKind.VOID));
        var pipes=List.of(new PassiveNetwork.Pipe(10,0,1,wide,new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,feed,new UUID(7,8),0)),new PassiveNetwork.Pipe(11,1,3,run.apply(5.,.07)),
                new PassiveNetwork.Pipe(12,3,4,wide),new PassiveNetwork.Pipe(13,2,3,run.apply(3.,.15)),new PassiveNetwork.Pipe(14,1,2,run.apply(2.,.15),asks(0)));
        var graph=PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(nodes,pipes),model);var interval=new PassiveIntervalSolver(model);
        var shut=interval.solve(graph,1,PassiveIntervalSolver.Settings.defaults(),NOOP);graph=shut.graph();
        double rise=graph.reservoirs().get(2).state().pressure()-graph.reservoirs().get(1).state().pressure(),two=2*9.80665;
        var water=graph.reservoirs().get(1).state();var gas=graph.reservoirs().get(2).state();
        assertTrue(rise>two*gas.mass()/gas.volume(),"the gas alone would rise through the valve");
        assertEquals(falls,rise<two*water.mass()/water.volume(),"the water falls through it");
        graph=set(graph,asked);interval.replayStart(graph,shut);
        var run4=interval.solve(graph,4,PassiveIntervalSolver.Settings.defaults(),NOOP);
        assertEquals(0,run4.rejectedSubsteps(),run4.rejectionReasons().toString());
        assertEquals(falls?asked:0,run4.endpointFlows()[VALVE],1e-6);
        assertEquals(falls?FlowControl.Mode.VALVE_REGULATING:FlowControl.Mode.CLOSED,run4.endpointModes().get(VALVE));
    }

    /**
     * What a valve that holds a volume brings is weighed in the fluid that comes to it in the step, not in the one that stood there (batch 2026-12-25-amine-absorption), from
     * U-500's wash water as it was held: water at 20 bar behind a fitting still full of gas, a valve of 0.01 m3/s, and at once behind it one that takes {@code taken} kg/s.
     * The valve would bring 10 kg/s of water, so the pressure between the two rises until the first stands wide open and the line passes what the second takes.
     */
    @org.junit.jupiter.params.ParameterizedTest @org.junit.jupiter.params.provider.ValueSource(doubles={1,2.36,5})
    void aVolumeOfTheWaterThatComesFillsTheLineBehindIt(double taken) {
        BiFunction<Double,Double,PipeResistance.Geometry> run=(length,bore)->new PipeResistance.Geometry(length,bore,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,waterSupply(20e5),PassiveNetwork.NodeKind.GENERATOR),new PassiveNetwork.Reservoir(2,0,nitrogenAt(19.5e5),PassiveNetwork.NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(3,0,nitrogenAt(4e5),PassiveNetwork.NodeKind.JUNCTION),new PassiveNetwork.Reservoir(4,0,nitrogenAt(1.2e5),PassiveNetwork.NodeKind.VOID));
        var pipes=List.of(new PassiveNetwork.Pipe(10,0,1,run.apply(20.,.1)),new PassiveNetwork.Pipe(11,1,2,run.apply(10.,.1),new FlowControl.ControlValve(FlowControl.ValveSource.VOLUME_FLOW,200000,0,.01,new UUID(7,9),0)),
                new PassiveNetwork.Pipe(12,2,3,run.apply(10.,.1),asks(taken)));
        var graph=PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(nodes,pipes),model);
        var result=new PassiveIntervalSolver(model).solve(graph,8,new PassiveIntervalSolver.Settings(8,8,64),NOOP);
        assertEquals(0,result.rejectedSubsteps(),result.rejectionReasons().toString());
        for(double flow:result.averageMassFlows())assertEquals(taken,flow,1e-6);
        assertEquals(List.of(FlowControl.Mode.PASSIVE,FlowControl.Mode.VALVE_OPEN,FlowControl.Mode.VALVE_REGULATING),result.endpointModes());
        assertEquals(20,result.graph().reservoirs().get(2).state().pressure()/1e5,.1);
    }
}
