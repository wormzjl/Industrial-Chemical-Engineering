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

    /**
     * Fault 58: where Newton stalls on the phases of a fitting, the next pass starts it from the flash of what the iterate gave
     * it. R-502's first oil passed hot hydrogen fittings at their dew point and stalled at every step over 0.5 s, 45 s of solving
     * in all. The stall is stated here, by the split of two fittings moved off a solved step's.
     */
    @Test void aFittingNewtonStalledOnStartsFromItsOwnFlash() {
        var graph=line(.05);var solver=new PassiveStepSolver(model);var seeds=solver.solve(graph,18.8,NOOP).states();
        var equations=solver.acceptedEquations();double[] x=solver.acceptedPoint().clone();var stalled=new int[]{2,3};
        for(int node:stalled) {
            var layout=equations.layout[node];assertEquals(PassiveNetwork.NodeKind.JUNCTION,graph.reservoirs().get(node).kind());
            for(int local=0;local<layout.size();local++)if(layout.ratioComponent(local)==index("crude_pc06"))x[equations.offsets[node]+local]+=2;
        }
        double[] rows=equations.worstRows(x);
        for(int node:stalled)assertTrue(rows[node]>1,"node "+node+" stands off its equilibrium: "+rows[node]);
        var restated=new boolean[graph.reservoirs().size()];
        var next=solver.phaseSet.stalled(equations,x,seeds,restated,NOOP);assertNotNull(next,"two fittings to start again");
        var at=equations.states(x);
        for(int i=0;i<seeds.size();i++) {
            boolean moved=i==stalled[0]||i==stalled[1];assertEquals(moved,restated[i],"node "+i);
            if(!moved){assertSame(seeds.get(i),next.get(i),"node "+i);continue;}
            double[] held=com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(at.get(i)),own=com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(next.get(i));
            assertArrayEquals(held,own,1e-9*Arrays.stream(held).sum(),"node "+i+" holds what the iterate gave it");
            assertArrayEquals(model.equilibriumPH(at.get(i).temperature(),at.get(i).pressure(),at.get(i).enthalpy(),held,NOOP).vaporAmounts(),next.get(i).vaporAmounts(),"node "+i+" stands at its flash");
        }
        assertNull(solver.phaseSet.stalled(equations,x,seeds,restated,NOOP),"once per fitting and solve");
    }

    /**
     * Fault 102: a fitting of water and a little hydrogen that an iterate leaves below its vapour pressure starts again as the water it
     * holds, a few hundredths of it steam. Flashed at the iterate's temperature it was steam alone, with 2.4 MJ/kg it did not hold.
     */
    @Test void aStalledFittingOfWaterDoesNotStartAgainAsSteam() {
        double[] n=hydrogen(.02);n[index("Water")]=55;
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,model.flashTP(316.4,2*BAR,n,NOOP),PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2,0,model.flashTP(316.4,1.5*BAR,n,NOOP),PassiveNetwork.NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(3,0,model.flashTP(316.4,BAR,n,NOOP),PassiveNetwork.NodeKind.VOID));
        var graph=PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,List.of(pipe(11,0,1,20,.1),pipe(12,1,2,20,.1))),model);
        var solver=new PassiveStepSolver(model);var seeds=solver.solve(graph,1,NOOP).states();
        var equations=solver.acceptedEquations();double[] x=solver.acceptedPoint().clone();var layout=equations.layout[1];
        assertEquals(2,layout.activePhaseCount(),"water and hydrogen");
        x[equations.offsets[1]+layout.pressureVariable()]=Math.log(.078);
        var at=equations.states(x).get(1);var own=solver.phaseSet.stalled(equations,x,seeds,new boolean[3],NOOP).get(1);
        assertEquals(.078*BAR,own.pressure(),1e-6*BAR);
        double water=own.aqueousAmounts()[index("Water")]+own.liquidAmounts()[index("Water")];
        assertTrue(water>.95*com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(at)[index("Water")],"still water: "+water);
        assertEquals(at.enthalpy(),own.enthalpy(),1e-6*Math.abs(at.enthalpy()),"at the heat it holds");
        assertTrue(own.temperature()<at.temperature(),"what boils cools the rest: "+own.temperature());
    }

    /**
     * Fault 60: a trial that moves a two-phase fitting's split by orders of magnitude takes the phases' equilibrium at its own amounts for it. R-501's
     * first oil met full, cold fittings: the linear split took the hydrogen out of the oil by e to the 12 and more a step, and no step was left.
     */
    @Test void aTrialsSplitThatLeapsFollowsItsPhases() {
        var graph=line(.05);var solver=new PassiveStepSolver(model);solver.solve(graph,18.8,NOOP);
        var equations=solver.acceptedEquations();double[] x=solver.acceptedPoint();int node=2;var layout=equations.layout[node];int offset=equations.offsets[node];
        assertEquals(2,layout.activePhaseCount(),"a fitting of gas and oil");
        double[] near=x.clone(),far=x.clone();int moved=0;
        for(int local=0;local<layout.size();local++)if(layout.ratioComponent(local)==index("Hydrogen")){near[offset+local]-=.5;far[offset+local]-=12;moved++;}
        assertTrue(moved>0);double[] kept=near.clone();
        equations.project(x,near);assertArrayEquals(kept,near,"a small move is the Newton's own");
        double before=equations.worstRows(far)[node];equations.project(x,far);double after=equations.worstRows(far)[node];
        assertTrue(before>1,"hydrogen e^12 off its split: "+before);assertTrue(after<1e-2*before,"on its phases' equilibrium: "+after+" after "+before);
        for(int c=0;c<x.length;c++)if(c<offset||c>=offset+layout.size())assertEquals(x[c],far[c],"no other node moves");
    }

    /**
     * Fault 61: hydrogen comes out of water beside a trace of residue. The flash may try each missing phase once; with one try in all it spent it on
     * the oil that 1e-34 of a residue cut forms on water, and refused the hydrogen's gas as a fourth phase.
     */
    @Test void aTraceOfOilDoesNotHideTheGas() {
        for(String cut:new String[]{"crude_pc09","crude_pc10","crude_pc11","crude_pc12"})for(double trace:new double[]{0,2e-34,1e-20,1e-12}) {
            var n=new double[mw.length];n[index("Water")]=.9999063278622744;n[index("Hydrogen")]=9.367213772549065e-5;n[index(cut)]=trace;
            var state=model.flashTP(318.163808776265,1.4166012418943878e7,n,NOOP);
            assertTrue(state.vaporAmounts()[index("Hydrogen")]>0,cut+" "+trace+": the hydrogen's gas");
            assertArrayEquals(n,com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(state),1e-12,cut+" "+trace);
        }
    }
}
