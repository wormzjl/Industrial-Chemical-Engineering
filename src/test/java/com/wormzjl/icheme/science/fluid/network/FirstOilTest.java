package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.fluid.support.ConservationAssertions;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The first oil into a line and a drum full of hydrogen (batch 2026-12-23-test-world-hydroprocessing, fault 43): a step so short
 * that the oil has hardly arrived has an answer like any other.
 */
class FirstOilTest extends PortFixture {
    private static final double BAR=1e5;
    private static final PassiveNetwork.PhasePort BULK=PassiveNetwork.PhasePort.BULK,GAS=PassiveNetwork.PhasePort.VAPOR;
    private static PassiveNetwork.Pipe pipe(long id,int a,int b,double length,double diameter,FlowControl control,PassiveNetwork.PhasePort from) {
        return new PassiveNetwork.Pipe(id,a,b,List.of(new PipeResistance.Geometry(length,diameter,4.5e-5,0)),control,0,null,from,BULK);
    }
    private static PassiveNetwork.Pipe pipe(long id,int a,int b,double length,double diameter){return pipe(id,a,b,length,diameter,new FlowControl.Passive(),BULK);}
    private double[] hydrogen(double moles){var n=new double[mw.length];n[index("Hydrogen")]=moles;return n;}
    /** {@code volume} m3 of hydrogen at rest, 317.75 K and 145.05 bar. */
    private FluidThermodynamics.State rest(double volume){return model.flashTP(317.75,145.05*BAR,hydrogen(volume/model.flashTP(317.75,145.05*BAR,hydrogen(1),NOOP).volume()),NOOP);}

    /**
     * A 0.25 m line of five fittings, a drum of 27 m3 and one of 65 m3 behind it stand in hydrogen at 145 bar; a valve opens to
     * 13.35 kg/s of hydrogen with {@code oil} moles of heavy cuts a mole, at 150 bar. A fitting holds 10 kg.
     */
    private PassiveNetwork line(double oil) {
        double[] feed=hydrogen(1000),share={.0002,.005,.16,.21,.19,.15,.08,.04,.02};
        String[] cuts={"crude_pc04","crude_pc05","crude_pc06","crude_pc07","crude_pc08","crude_pc09","crude_pc10","crude_pc11","crude_pc12"};
        for(int c=0;c<cuts.length;c++)feed[index(cuts[c])]=1000*oil*share[c];
        double[] height={5,3,3,2,1};
        var nodes=new ArrayList<>(List.of(new PassiveNetwork.Reservoir(1,0,model.flashTP(362.6,150*BAR,feed,NOOP),PassiveNetwork.NodeKind.GENERATOR)));
        for(int i=0;i<5;i++)nodes.add(new PassiveNetwork.Reservoir(2+i,height[i],rest(1),PassiveNetwork.NodeKind.JUNCTION));
        nodes.add(new PassiveNetwork.Reservoir(20,3,rest(27),PassiveNetwork.NodeKind.RESERVOIR));
        nodes.add(new PassiveNetwork.Reservoir(21,7,rest(1),PassiveNetwork.NodeKind.JUNCTION));
        nodes.add(new PassiveNetwork.Reservoir(22,3,rest(65),PassiveNetwork.NodeKind.RESERVOIR));
        nodes.add(new PassiveNetwork.Reservoir(23,3,model.flashTP(298.15,137.5*BAR,hydrogen(1000),NOOP),PassiveNetwork.NodeKind.VOID));
        var pipes=List.of(pipe(11,0,1,21.5,.25,new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,13.35,PortPlan.COLUMN_SENSOR,0),BULK),
                pipe(12,1,2,3,.25),pipe(13,2,3,10,.25),pipe(14,3,4,4,.25),pipe(15,4,5,15,.25),pipe(16,5,6,22.5,.25),
                pipe(17,6,7,44.5,.2,new FlowControl.Passive(),GAS),pipe(18,7,8,48,.15),pipe(19,8,9,16,.15,new FlowControl.Passive(),GAS));
        return PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,pipes),model);
    }

    /**
     * The fittings hold most of what the valve passes in 0.2 s, and hardly any oil reaches the drum, which is laid out for the whole
     * flow's oil. In the plant this line is from (U-400, 38 mol laid out, 0.03 mol there), the pass emptied that liquid and
     * stalled, or ended on 3.8 mol of a "liquid" 99 % hydrogen that the next pass could not start from, at 0.2 s and every shorter step.
     */
    @Test void aDrumOfHydrogenTakesItsFirstOil() {
        for(double oil:new double[]{.018,.05})for(double dt:new double[]{.05,.2,1,18.8}) {
            String name=oil+" oil, "+dt+" s";var graph=line(oil);
            var result=new PassiveIntervalSolver(model).solve(graph,dt,PassiveIntervalSolver.Settings.defaults(),NOOP);
            assertTrue(result.rejectionReasons().isEmpty(),name+": "+result.rejectionReasons());
            assertEquals(13.35,result.averageMassFlows()[0],1e-6,name);
            for(var node:result.graph().reservoirs()) {
                double[] liquid=node.state().liquidAmounts();double held=Arrays.stream(liquid).sum();
                // The oil dissolves some 15 mol of hydrogen in a hundred; a liquid of hydrogen there is none.
                if(held>0&&!node.fixed())assertTrue(liquid[index("Hydrogen")]<.2*held,name+", node "+node.id()+": "+liquid[index("Hydrogen")]/held);
            }
            var external=new double[mw.length];var turnover=new double[mw.length];double energy=0,energyTurnover=0;
            for(var b:result.boundaries()) {
                var n=b.moles();for(int c=0;c<n.length;c++){external[c]+=n[c];turnover[c]+=Math.abs(n[c]);}
                energy+=b.totalEnergyJoule();energyTurnover+=Math.abs(b.totalEnergyJoule());
            }
            ConservationAssertions.components(owned(graph),owned(result.graph()),external,turnover);
            ConservationAssertions.energy(ownedEnergy(graph),ownedEnergy(result.graph()),energy,energyTurnover);
        }
    }
}
