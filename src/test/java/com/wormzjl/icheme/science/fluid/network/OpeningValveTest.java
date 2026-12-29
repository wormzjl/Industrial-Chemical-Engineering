package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.fluid.support.ConservationAssertions;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A valve that stands shut and opens within a step (batch 2026-12-23-test-world-hydroprocessing, faults 17 and 22): the pass
 * that opens it holds no flow behind it, so the next one starts from the balance of the open line.
 */
class OpeningValveTest extends PortFixture {
    private static final double BAR=1e5;
    private static final PassiveIntervalSolver.Settings SETTINGS=PassiveIntervalSolver.Settings.defaults();
    private static PipeResistance.Geometry line(double length,double diameter){return new PipeResistance.Geometry(length,diameter,4.5e-5,0);}
    private static PassiveNetwork.Pipe pipe(long id,int a,int b,double length,double diameter,FlowControl control){return new PassiveNetwork.Pipe(id,a,b,List.of(line(length,diameter)),control);}
    private static FlowControl flow(double target){return new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,target,PortPlan.COLUMN_SENSOR,0);}
    private static FlowControl pressure(double target){return new FlowControl.ControlValve(FlowControl.ValveSource.PRESSURE,target,PortPlan.COLUMN_SENSOR,0);}
    private PassiveNetwork.Reservoir fitting(long id,double elevation){return PassiveNetwork.placeholderJunction(id,elevation,nitrogenAt(1.01325*BAR));}
    /** {@code volume} m3 of nitrogen at 298.15 K. */
    private PassiveNetwork.Reservoir gas(long id,double elevation,double volume,double pressure,PassiveNetwork.NodeKind kind){return new PassiveNetwork.Reservoir(id,elevation,model.initialNitrogenCharge(volume,298.15,pressure,NOOP),kind);}
    private static double pressure(PassiveNetwork graph,int node){return graph.reservoirs().get(node).state().pressure();}

    /**
     * A let-down drum of 20 m3 fills at 0.3 kg/s, 13 mbar a second, and its pressure valve opens at 6.00 bar onto a cooler's fitting and
     * a drum that holds nothing yet. The empty fittings stand under the empty drum, which reads as a flow out of it: the line between
     * them was closed for the solve that opens the valve, and the gas had nowhere to go at any step size.
     */
    @Test void aPressureValveOpensIntoADrumThatHoldsNothing() {
        var nodes=List.of(gas(1,0,1,10*BAR,PassiveNetwork.NodeKind.GENERATOR),gas(2,4,20,5.98*BAR,PassiveNetwork.NodeKind.RESERVOIR),fitting(3,8),fitting(4,13),fitting(5,11),PassiveNetwork.emptyVessel(6,4,24,model));
        var pipes=List.of(pipe(11,0,1,5,.05,flow(.3)),pipe(12,1,2,1.5,.2,new FlowControl.Passive()),pipe(13,2,3,31,.2,pressure(6*BAR)),pipe(14,3,4,10,.2,new FlowControl.Passive()),pipe(15,4,5,22,.2,new FlowControl.Passive()));
        var graph=PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,pipes),model);var solver=new PassiveIntervalSolver(model);
        var before=owned(graph);var external=new double[mw.length];var turnover=new double[mw.length];double energy=ownedEnergy(graph),externalEnergy=0,energyTurnover=0;
        var first=solver.solve(graph,1,SETTINGS,NOOP);var second=solver.solve(first.graph(),4,SETTINGS,NOOP);
        for(var result:List.of(first,second))for(var b:result.boundaries()) {
            var n=b.moles();for(int c=0;c<n.length;c++){external[c]+=n[c];turnover[c]+=Math.abs(n[c]);}
            externalEnergy+=b.totalEnergyJoule();energyTurnover+=Math.abs(b.totalEnergyJoule());
        }
        assertEquals(FlowControl.Mode.CLOSED,first.endpointModes().get(2));assertEquals(FlowControl.Mode.VALVE_REGULATING,second.endpointModes().get(2));
        // One attempt more at the opening: the interval solver opens the lines the dry end closed and solves the step again at its length.
        assertTrue(second.rejectionReasons().keySet().stream().allMatch(reason->reason.contains("boundary reopened")),second.rejectionReasons().toString());
        assertEquals(6*BAR,pressure(second.graph(),2),1,"the valve holds its inlet");assertEquals(6*BAR,pressure(second.graph(),1),.01*BAR,"and the drum with it");
        double drum=second.graph().reservoirs().get(5).state().mass();
        assertTrue(drum>.5&&drum<1.5,"the empty drum takes what the valve lets out of the 1.5 kg fed: "+drum);
        ConservationAssertions.components(before,owned(second.graph()),external,turnover);
        ConservationAssertions.energy(energy,ownedEnergy(second.graph()),externalEnergy,energyTurnover);
    }

    /** A header (1, 2) at {@code header} bar between a feed valve, a user's valve and a spillback set at 5 bar, whose line ends in a drum that holds nothing yet. */
    private PassiveNetwork header(double header) {
        var full=PassiveNetwork.placeholderJunction(2,0,nitrogenAt(header*BAR));
        var nodes=List.of(gas(1,0,1,10*BAR,PassiveNetwork.NodeKind.GENERATOR),full,PassiveNetwork.placeholderJunction(3,0,nitrogenAt(header*BAR)),fitting(4,0),fitting(5,0),PassiveNetwork.emptyVessel(6,1,7,model),gas(7,0,1,BAR,PassiveNetwork.NodeKind.VOID));
        var pipes=List.of(pipe(11,0,1,5,.05,flow(.1)),pipe(12,1,2,3,.1,new FlowControl.Passive()),pipe(13,2,3,6,.05,pressure(5*BAR)),pipe(14,3,4,10,.1,new FlowControl.Passive()),pipe(15,5,4,2,.1,new FlowControl.Passive()),pipe(16,2,6,5,.05,flow(.1)));
        return new PassiveNetwork(nodes,pipes);
    }
    private static List<FlowControl.Mode> modes(FlowControl.Mode spillback) {
        return new ArrayList<>(List.of(FlowControl.Mode.VALVE_REGULATING,FlowControl.Mode.PASSIVE,spillback,FlowControl.Mode.PASSIVE,FlowControl.Mode.PASSIVE,FlowControl.Mode.VALVE_REGULATING));
    }
    /**
     * The drum's nozzle, shut on the pressures the solve started from, is the only way on from a spillback that regulates (batch 2026-12-25-amine-absorption,
     * NETWORK_FAULTS_REVIEW.md section 20): shut, the fittings between the two have no row for their pressure, singular at every step size. It is taken back,
     * and only there.
     */
    @Test void theOnlyWayOnFromARegulatingValveStaysOpen() {
        var graph=header(6);
        for(boolean regulating:new boolean[]{true,false}) {
            boolean[] shut=new boolean[6],closed=new boolean[6];shut[4]=closed[4]=true;
            OneWayClosures.openSealedOutlets(graph,shut,closed,modes(regulating?FlowControl.Mode.VALVE_REGULATING:FlowControl.Mode.CLOSED));
            assertEquals(!regulating,closed[4]);
        }
        // Another way on, a second nozzle: the closure stands.
        var pipes=new ArrayList<>(graph.pipes());pipes.add(pipe(17,4,6,5,.05,new FlowControl.Passive()));var modes=modes(FlowControl.Mode.VALVE_REGULATING);modes.add(FlowControl.Mode.PASSIVE);
        boolean[] shut=new boolean[7],closed=new boolean[7];shut[4]=closed[4]=true;
        OneWayClosures.openSealedOutlets(new PassiveNetwork(graph.reservoirs(),pipes),shut,closed,modes);assertTrue(closed[4]);
    }
    /**
     * A header whose set flows balance: the flows say nothing of its pressure, and a compressor's took it to its own relief rise, where Newton stalled at every
     * step size. The failed iterate has it over the spillback's set, so the spillback opens with its line, once a solve; under the set it stays shut.
     */
    @Test void aSpillbackOpensWhereTheIterateStandsOverItsSet() {
        for(double at:new double[]{6,4}) {
            var graph=header(at);var states=graph.reservoirs().stream().map(PassiveNetwork.Reservoir::state).toList();
            var modes=modes(FlowControl.Mode.CLOSED);boolean[] shut=new boolean[6],closed=new boolean[6],lifted=new boolean[6];shut[4]=closed[4]=true;
            assertEquals(at>5,DeviceModes.liftForLevel(graph,()->states,modes,closed,shut,lifted));
            assertEquals(at>5?FlowControl.Mode.VALVE_REGULATING:FlowControl.Mode.CLOSED,modes.get(2));assertEquals(at<5,closed[4]);
            modes.set(2,FlowControl.Mode.CLOSED);assertFalse(DeviceModes.liftForLevel(graph,()->states,modes,closed,shut,lifted));
        }
    }

    /**
     * A make-up valve asked for more hydrogen than its line passes, from the start with every flow valve shut: it stands open and
     * the line runs at its cap. Regulated at 5 kg/s it has no balance; opened from the shut line's point, at rest and at the void's
     * pressure, the matrix was singular, and so was the solve's last start.
     */
    @Test void aFlowValveOpensOntoALineThatPassesLess() {
        var n=new double[mw.length];n[index("Hydrogen")]=1;
        for(double supply:new double[]{10,17,30})for(boolean vessel:new boolean[]{false,true})for(double length:new double[]{5,60}) {
            var end=vessel?gas(4,0,20,1.05*BAR,PassiveNetwork.NodeKind.RESERVOIR):gas(4,0,1,1.05*BAR,PassiveNetwork.NodeKind.VOID);
            var nodes=List.of(new PassiveNetwork.Reservoir(1,0,model.flashTP(298.15,supply*BAR,n,NOOP),PassiveNetwork.NodeKind.GENERATOR),fitting(2,2),fitting(3,2),end);
            var pipes=List.of(pipe(11,0,1,3,.1,flow(5)),pipe(12,1,2,length,.047,new FlowControl.Passive()),pipe(13,2,3,5,.15,new FlowControl.Passive()));
            var solver=new PassiveStepSolver(model);solver.valvesShut=true;
            var result=solver.solve(PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,pipes),model),1,NOOP);
            assertEquals(FlowControl.Mode.VALVE_OPEN,result.modes().getFirst());
            // The cap: 100 m/s of what enters the 47 mm run, at most the supply's 0.0807 kg/m3 a bar.
            double q=result.massFlows()[0],cap=100*Math.PI/4*.047*.047*supply*BAR*2.016e-3/(FluidThermodynamics.R*298.15);
            assertTrue(q>.9*cap&&q<1.01*cap,"what the line passes: "+q+" of "+cap);
            for(double line:result.massFlows())assertEquals(q,line,1e-6*q);
        }
    }

    /**
     * Hydrogen at 60 bar opens 25 mm into fittings that stood shut at 1 bar, before a drum at 1 bar. To pass 0.1 kg/s the first of them have to
     * stand at some 2 bar and more: laid out for that flow at the pressures of the shut line, or on a balance that had not
     * ended, no step size had a solution.
     */
    @Test void aThinLineOpensIntoFittingsAtRest() {
        double[][][] lines={{{10,.05},{1,.1},{3,.05},{10,.1},{1,.15}},{{1,.25},{3,.1},{3,.25}}};
        for(int k=0;k<2;k++) {
            var runs=lines[k];int last=runs.length;var nodes=new ArrayList<PassiveNetwork.Reservoir>(List.of(hydrogen(1)));for(int i=0;i<last;i++)nodes.add(fitting(2+i,0));
            nodes.add(gas(20,0,20,1.01325*BAR,PassiveNetwork.NodeKind.RESERVOIR));
            var pipes=new ArrayList<PassiveNetwork.Pipe>(List.of(pipe(100,0,1,3,.025,flow(0))));for(int i=0;i<last;i++)pipes.add(pipe(101+i,1+i,2+i,runs[i][0],runs[i][1],new FlowControl.Passive()));
            int at=k==0?5:2;nodes.add(hydrogen(31));pipes.add(pipe(121,nodes.size()-1,at,3,.025,flow(0)));
            if(k==1){nodes.add(gas(33,0,1,1.05*BAR,PassiveNetwork.NodeKind.VOID));pipes.add(pipe(123,3,nodes.size()-1,3,.025,new FlowControl.Passive()));nodes.add(fitting(34,0));pipes.add(pipe(124,3,nodes.size()-1,3,.1,new FlowControl.Passive()));}
            var solver=new PassiveIntervalSolver(model);var graph=solver.solve(PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,pipes),model),5,SETTINGS,NOOP).graph();
            var open=new ArrayList<>(pipes);open.set(0,pipe(100,0,1,3,.025,flow(.1)));graph=new PassiveNetwork(graph.reservoirs(),open,graph.scheduledTransfers());
            for(int j=0;j<4;j++) {
                var result=solver.solve(graph,5,SETTINGS,NOOP);graph=result.graph();
                // Steps refused for want of a solution: one at most, in the slice that opens the valve. It goes on from the shut line's accepted step, so it is halved
                // before a start from rest is tried.
                int refused=result.rejectionReasons().entrySet().stream().filter(e->!e.getKey().contains("state change")&&!e.getKey().contains("boundary reopened")).mapToInt(e->e.getValue()).sum();
                assertTrue(refused<=(j==0?1:0),"case "+k+", slice "+j+": "+result.rejectionReasons());
                assertEquals(FlowControl.Mode.VALVE_REGULATING,result.endpointModes().getFirst(),"case "+k);
            }
        }
    }
    private PassiveNetwork.Reservoir hydrogen(long id){var n=new double[mw.length];n[index("Hydrogen")]=1000;return new PassiveNetwork.Reservoir(id,0,model.flashTP(313.15,60*BAR,n,NOOP),PassiveNetwork.NodeKind.GENERATOR);}

    /**
     * A line filled at another pressure than its supplies give, far under them and far over: a fitting holds a fraction of a second of its flow, so
     * the first step has it right again, at its whole length.
     */
    @Test void aLineFilledWrongIsRightAfterOneStep() {
        for(double wrong:new double[]{1.2,14,400}) {
            var nodes=List.of(gas(1,0,1,149*BAR,PassiveNetwork.NodeKind.GENERATOR),fitting(2,3),fitting(3,8),fitting(4,5),fitting(5,0),fitting(6,9),gas(7,0,1,131*BAR,PassiveNetwork.NodeKind.VOID),gas(8,0,1,147*BAR,PassiveNetwork.NodeKind.GENERATOR),gas(9,0,4,135*BAR,PassiveNetwork.NodeKind.RESERVOIR));
            var open=new FlowControl.Passive();
            var pipes=List.of(pipe(11,0,1,20,.05,open),pipe(12,1,2,20,.25,open),pipe(13,2,3,20,.1,open),pipe(14,3,4,5,.15,open),pipe(15,4,6,10,.05,open),pipe(16,2,5,3,.25,open),pipe(17,7,3,3,.1,flow(4)),pipe(18,3,8,10,.1,open));
            var right=PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,pipes),model);var filled=new ArrayList<PassiveNetwork.Reservoir>();
            for(var node:right.reservoirs()) {
                if(!node.junction()){filled.add(node);continue;}
                var state=model.flashTP(node.state().temperature(),wrong*BAR,com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(node.state()),NOOP);
                filled.add(new PassiveNetwork.Reservoir(node.id(),node.elevation(),state,node.kind(),PassiveNetwork.mintedJunction(state,PassiveNetwork.bufferMass(node,model))));
            }
            var graph=new PassiveNetwork(filled,right.pipes(),right.scheduledTransfers());
            var before=owned(graph);var external=new double[mw.length];var turnover=new double[mw.length];double energy=ownedEnergy(graph),externalEnergy=0,energyTurnover=0;int[] checks={0};
            var solver=new PassiveIntervalSolver(model);var first=solver.solve(graph,.2,SETTINGS,()->checks[0]++);var second=solver.solve(first.graph(),1,SETTINGS,()->checks[0]++);
            var as=new PassiveIntervalSolver(model).solve(right,.2,SETTINGS,NOOP);
            for(var result:List.of(first,second)) {
                assertEquals(0,result.rejectedSubsteps(),wrong+" bar: "+result.rejectionReasons());
                for(var b:result.boundaries()) {
                    var n=b.moles();for(int c=0;c<n.length;c++){external[c]+=n[c];turnover[c]+=Math.abs(n[c]);}
                    externalEnergy+=b.totalEnergyJoule();energyTurnover+=Math.abs(b.totalEnergyJoule());
                }
            }
            assertTrue(checks[0]<6_000,wrong+" bar: checks "+checks[0]);
            for(int i=1;i<6;i++)assertEquals(pressure(as.graph(),i),pressure(first.graph(),i),.002*pressure(as.graph(),i),"fitting "+i+" from "+wrong+" bar");
            ConservationAssertions.components(before,owned(second.graph()),external,turnover);ConservationAssertions.energy(energy,ownedEnergy(second.graph()),externalEnergy,energyTurnover);
        }
    }

    /** Solved cold, the feed starts wide open and lifts the drum over the valve's set; once it regulates, the pressure valve shuts again. */
    @Test void aValveOpensAndShutsAgainWithinOneSolve() {
        var nodes=List.of(gas(1,0,1,10*BAR,PassiveNetwork.NodeKind.GENERATOR),gas(2,4,1,5.9*BAR,PassiveNetwork.NodeKind.RESERVOIR),fitting(3,8),gas(4,0,1,1.05*BAR,PassiveNetwork.NodeKind.VOID));
        var pipes=List.of(pipe(12,1,2,1.5,.05,new FlowControl.Passive()),pipe(13,2,3,20,.05,pressure(6*BAR)),pipe(11,0,1,5,.05,flow(.01)));
        var result=new PassiveStepSolver(model).solve(PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,pipes),model),1,NOOP);
        assertEquals(List.of(FlowControl.Mode.PASSIVE,FlowControl.Mode.CLOSED,FlowControl.Mode.VALVE_REGULATING),result.modes());
        double p=result.states().get(1).pressure();assertTrue(p>5.9*BAR&&p<5.92*BAR,"the regulated feed alone: "+p);
    }
}
