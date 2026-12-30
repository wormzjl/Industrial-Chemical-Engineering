package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.NodeKind;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.Pipe;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.Reservoir;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The rows of the pressure and flow model ({@link PressureFlowModel}) on the fluid a step starts with: its devices are bounds, its fittings store nothing, its answer is one. */
class PressureFlowModelTest extends PortFixture {
    private static final PipeResistance.Geometry LINE=line(10,.05),LONG=line(200,.05);
    private static PipeResistance.Geometry line(double length,double diameter){return new PipeResistance.Geometry(length,diameter,.000045,0);}
    private static FlowControl flowValve(double kilogramsPerSecond){return new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,kilogramsPerSecond,new UUID(1,1),0);}
    private static FlowControl pressureValve(double pascal){return new FlowControl.ControlValve(FlowControl.ValveSource.PRESSURE,pascal,new UUID(1,2),0);}
    private Reservoir node(long id,FluidThermodynamics.State state,NodeKind kind){return new Reservoir(id,0,state,kind);}
    private Reservoir supply(long id,double pressure){return node(id,nitrogenAt(pressure),NodeKind.GENERATOR);}
    private Reservoir sink(long id,double pressure){return node(id,nitrogenAt(pressure),NodeKind.VOID);}

    /** What the model reads of a solve ({@code SolveConstants}: held openings, suctions) is set by the solve it stands in for; the failed or finished exact one leaves it. */
    private record Asked(PassiveStepSolver solver,PressureFlowModel rows,double[] flows) {}
    private Asked ask(PassiveNetwork graph,double dt,double[] carried) {
        graph=PassiveNetwork.sizeJunctionHoldups(graph,model);
        var solver=new PassiveStepSolver(model);solver.solve(graph,dt,NOOP);
        var modes=new ArrayList<FlowControl.Mode>();
        for(var pipe:graph.pipes())modes.add(pipe.control() instanceof FlowControl.Mover?FlowControl.Mode.MOVER_LAW:pipe.control() instanceof FlowControl.Valve?FlowControl.Mode.VALVE_OPEN:FlowControl.Mode.PASSIVE);
        var rows=new PressureFlowModel(solver,model,graph,dt,NOOP);assertTrue(rows.start(modes,carried),"the rows have an answer");
        return new Asked(solver,rows,rows.flows());
    }

    @Test void aOneWayLineNeverFlowsBack() {
        var graph=new PassiveNetwork(List.of(node(1,nitrogenAt(110000),NodeKind.RESERVOIR),node(2,nitrogenAt(300000),NodeKind.RESERVOIR)),
                List.of(new Pipe(3,0,1,LINE).withForbiddenDirections(2),new Pipe(4,0,1,LINE)));
        var flows=ask(graph,1,null).flows;
        assertEquals(0,flows[0],"shut against the higher pressure");assertTrue(flows[1]<-.01,"the free line beside it flows back: "+flows[1]);
    }
    /** On a line long enough to stay below its velocity cap. */
    @Test void aFlowValvePassesItsSetAndNeverMore() {
        double wide=ask(new PassiveNetwork(List.of(supply(1,300000),sink(2,101325)),List.of(new Pipe(3,0,1,LONG))),1,null).flows[0];
        for(double set:new double[]{.1*wide,.5*wide,3*wide}) {
            double flow=ask(new PassiveNetwork(List.of(supply(1,300000),sink(2,101325)),List.of(new Pipe(3,0,1,LONG,flowValve(set)))),1,null).flows[0];
            assertTrue(flow<=set*(1+1e-9),flow+" kg/s through a valve set to "+set);
            assertEquals(Math.min(set,wide),flow,1e-6*wide,"its set, or what the line takes");
        }
    }
    @Test void aPressureValveIsShutBelowItsSetAndOpenAboveItsBand() {
        double wide=ask(new PassiveNetwork(List.of(supply(1,300000),sink(2,101325)),List.of(new Pipe(3,0,1,LINE))),1,null).flows[0];
        for(double set:new double[]{310000,299000}) {
            double flow=ask(new PassiveNetwork(List.of(supply(1,300000),sink(2,101325)),List.of(new Pipe(3,0,1,LINE,pressureValve(set)))),1,null).flows[0];
            assertEquals(set>300000?0:wide,flow,1e-6*wide,"set to "+set+" Pa under a supply at 300000 Pa");
        }
    }
    /** The suction line, 200 m of 25 mm, carries far less than the pump asks: the pump pulls its suction to its limit, within the band its rise fades over, and passes what arrives. */
    @Test void aPumpAtItsSuctionLimitPassesWhatArrives() {
        var graph=new PassiveNetwork(List.of(node(1,waterSupply(101325),NodeKind.GENERATOR),node(2,waterSupply(101325),NodeKind.JUNCTION),node(3,waterSupply(101325),NodeKind.VOID)),
                List.of(new Pipe(4,0,1,line(200,.025)),new Pipe(5,1,2,line(5,.05),new FlowControl.Pump(.01,500000))));
        var asked=ask(graph,1,null);double arrives=asked.flows[0],passes=asked.flows[1],suction=asked.rows.pressures()[1];
        double limit=asked.solver.suctions.suctionLimitPressure(PassiveNetwork.sizeJunctionHoldups(graph,model),1,0);
        assertTrue(arrives>.05&&arrives<5,"less than the 10 kg/s asked: "+arrives);assertEquals(arrives,passes,1e-6*arrives,"the pump passes what arrives");
        assertTrue(suction>=limit&&suction<=limit+2000,"suction at "+suction+" Pa, limit "+limit);
    }
    /** Two supplies, two sinks and three fittings with a loop between them: at the answer each fitting passes what it receives. */
    private PassiveNetwork loop() {
        return new PassiveNetwork(List.of(supply(1,300000),supply(2,250000),sink(3,101325),sink(4,150000),
                node(5,nitrogenAt(200000),NodeKind.JUNCTION),node(6,nitrogenAt(200000),NodeKind.JUNCTION),node(7,nitrogenAt(200000),NodeKind.JUNCTION)),
                List.of(new Pipe(11,0,4,LINE),new Pipe(12,1,5,LINE),new Pipe(13,4,5,line(30,.05)),new Pipe(14,5,6,LINE),new Pipe(15,6,4,line(20,.05)),new Pipe(16,6,2,LINE),new Pipe(17,4,3,LINE)));
    }
    @Test void aFittingStoresNothing() {
        var graph=loop();double[] flows=ask(graph,4,null).flows,net=new double[graph.reservoirs().size()];double most=0;
        for(int e=0;e<flows.length;e++){var pipe=graph.pipes().get(e);net[pipe.first()]-=flows[e];net[pipe.second()]+=flows[e];most=Math.max(most,Math.abs(flows[e]));}
        for(int i=4;i<7;i++)assertEquals(0,net[i],1e-6*most,"fitting "+i);
        assertTrue(net[0]<0&&net[2]>0);
    }
    @Test void theAnswerDoesNotDependOnTheStartPoint() {
        var graph=loop();var rest=ask(graph,4,null);var other=ask(graph,4,new double[]{-2,1,.5,-.3,2,0,-1});
        double most=0;for(double q:rest.flows)most=Math.max(most,Math.abs(q));
        for(int e=0;e<rest.flows.length;e++)assertEquals(rest.flows[e],other.flows[e],1e-6*most,"connection "+e);
        for(int i=4;i<7;i++)assertEquals(rest.rows.pressures()[i],other.rows.pressures()[i],1e-6*rest.rows.pressures()[i],"fitting "+i);
    }
    /** The balance changes flows that do not close by the least, each in proportion to itself, and leaves flows that do. */
    @Test void theBalancedFlowsCloseAtEveryFitting() {
        var graph=loop();double[] flows=ask(graph,4,null).flows;flows[0]*=1.01;double[] given=new double[7];given[5]=.02;
        double[] out=PressureFlowModel.balanced(graph,flows,given),net=given.clone();
        for(int e=0;e<out.length;e++){var pipe=graph.pipes().get(e);net[pipe.first()]-=out[e];net[pipe.second()]+=out[e];assertTrue(out[e]*flows[e]>=0,"none turns round");}
        for(int i=4;i<7;i++)assertEquals(0,net[i],1e-10,"fitting "+i);
    }
    /** A tenth of a cubic metre of gas on a wide line to a large vessel, over 4 s: a lagged row would overshoot its neighbour many times over. */
    @Test void aSmallGasVesselDoesNotOvershootItsNeighbour() {
        var small=model.initialNitrogenCharge(.1,298.15,200000,NOOP);var large=model.initialNitrogenCharge(100,298.15,500000,NOOP);
        var graph=new PassiveNetwork(List.of(node(1,small,NodeKind.RESERVOIR),node(2,large,NodeKind.RESERVOIR)),List.of(new Pipe(3,1,0,line(2,.2))));
        var step=new PassiveStepSolver(model).modelStep(graph,4,NOOP,null);double end=step.states().getFirst().pressure(),neighbour=step.states().get(1).pressure();
        assertTrue(step.modelled());assertTrue(end>200000&&end<=neighbour*(1+1e-6),"from 200000 Pa to "+end+", its neighbour at "+neighbour);
        assertTrue(end>.95*neighbour,"a wide line fills it in 4 s: "+end);
    }
}
