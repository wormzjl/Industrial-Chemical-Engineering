package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import org.junit.jupiter.api.Test;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Gas under liquid in a line at rest changes places with it ({@link RisingGas}, batch 2026-12-25-amine-absorption): a line of 0.2 m bore and 2 m, water and nitrogen at 2.6 bar. */
final class RisingGasTest extends PortFixture {
    private static final PipeResistance.Geometry BORE=new PipeResistance.Geometry(2,.2,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final double P=2.6e5,AREA=Math.PI*.01;

    private PassiveNetwork.Reservoir fitting(long id,double y,FluidThermodynamics.State s){return new PassiveNetwork.Reservoir(id,y,s,PassiveNetwork.NodeKind.JUNCTION);}
    private static PassiveNetwork.Pipe line(FlowControl control,PassiveNetwork.PhasePort atFirst){return new PassiveNetwork.Pipe(10,0,1,List.of(BORE),control,0,null,atFirst,PassiveNetwork.PhasePort.BULK);}
    private static PassiveNetwork.Pipe line(){return line(new FlowControl.Passive(),PassiveNetwork.PhasePort.BULK);}
    private PassiveNetwork of(PassiveNetwork.Reservoir a,PassiveNetwork.Reservoir b,PassiveNetwork.Pipe pipe){return PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(List.of(a,b),List.of(pipe)),model);}
    private RisingGas.Risen after(PassiveNetwork graph,double flow,double dt){return RisingGas.after(graph,new double[]{flow},dt,model,NOOP);}
    private static double gas(PassiveNetwork graph,int node){var s=graph.reservoirs().get(node).state();return s.vaporVolume()/s.volume();}
    /** A closed vessel of 20 m3 at {@code y} holding {@code level} of water under nitrogen. */
    private PassiveNetwork.Reservoir drum(double y,double level) {
        var n=PhaseLayout.totalAmounts(waterUnderNitrogen(level,P));for(int c=0;c<n.length;c++)n[c]*=20;var s=model.flashTP(298.15,P,n,NOOP);
        return new PassiveNetwork.Reservoir(1,y,s,PassiveNetwork.NodeKind.RESERVOIR,new PassiveNetwork.Inventory(20,PhaseLayout.totalAmounts(s),s.internalEnergy()).withRigid(true));
    }
    /** {@code after} holds what {@code before} held, to the last bits, and each fitting its mass. */
    private void assertKept(PassiveNetwork before,PassiveNetwork after) {
        double[] a=owned(before),b=owned(after);for(int c=0;c<a.length;c++)assertEquals(a[c],b[c],4*Math.ulp(a[c]),model.components().get(c));
        double scale=0;for(var node:before.reservoirs())scale+=Math.abs(node.inventory().internalEnergy());
        assertEquals(ownedEnergy(before),ownedEnergy(after),1e-15*scale);
        for(int i=0;i<2;i++)if(before.reservoirs().get(i).junction()){double m=PassiveNetwork.bufferMass(before.reservoirs().get(i),model);assertEquals(m,PassiveNetwork.bufferMass(after.reservoirs().get(i),model),1e-14*m);}
    }

    /** One second passes the gas a bubble of the bore carries, 0.35 (g D)^0.5 of it, up, and its mass of water down; both nodes keep their mass and the two their amounts and energy. */
    @Test
    void gasUnderWaterRisesAtTheBubblesClimbAndAsMuchWaterComesDown() {
        var graph=of(fitting(1,70,waterSupply(P)),fitting(2,68,nitrogenAt(P)),line());
        var risen=after(graph,0,.1);var gas=graph.reservoirs().get(1).state();double density=gas.mass()/gas.volume();
        double expected=density*AREA*.35*Math.sqrt(PassiveStepSolver.GRAVITY*.2*(1-density/997))*.1;
        var t=risen.transfers().getFirst();
        assertEquals(expected,t.reverse().massKg(),2e-3*expected);assertEquals(0,t.netMassKg());
        assertTrue(t.reverse().phaseVolumes()[2]>0&&t.reverse().phaseVolumes()[1]==0,"gas goes up");assertTrue(t.forward().phaseVolumes()[1]>0&&t.forward().phaseVolumes()[2]==0,"water comes down");
        assertTrue(risen.boundaries().isEmpty());
        assertKept(graph,risen.graph());
    }

    /** The leg is full of water at the end and the exchange stops; whichever way the line is laid. */
    @Test
    void aLegUnderWaterFills() {
        for(boolean turned:new boolean[]{false,true}) {
            var water=fitting(1,70,waterSupply(P));var gas=fitting(2,68,nitrogenAt(P));
            // The leg is the lighter of the two buffers, sized on gas.
            var graph=turned?of(gas,water,line()):of(water,gas,line());int leg=turned?0:1;var end=graph;int n=0;
            for(var r=after(end,0,1);r!=null&&n<100;r=after(end,0,1)){end=r.graph();n++;}
            assertTrue(n>0&&n<100,n+" exchanges");assertTrue(gas(end,leg)<=RisingGas.LEAST,"gas left in the leg: "+gas(end,leg));
            assertKept(graph,end);assertFalse(RisingGas.due(end,model));
        }
    }

    /** Two level fittings of one line come to one share of gas and stop there; the drier of two is not emptied. */
    @Test
    void levelFittingsComeToEqualShares() {
        var graph=of(fitting(1,70,waterSupply(P)),fitting(2,70,nitrogenAt(P)),line());var end=graph;int n=0;
        for(var r=after(end,0,1);r!=null&&n<200;r=after(end,0,1)){end=r.graph();n++;}
        assertTrue(n>0&&n<200,n+" exchanges");
        double a=gas(end,0);assertTrue(a>0&&a<1);assertEquals(a,gas(end,1),RisingGas.LEAST);assertKept(graph,end);
        assertNull(after(of(fitting(1,70,nitrogenAt(P)),fitting(2,70,nitrogenAt(P)),line()),0,1));
    }

    /** A leg over its line keeps its gas, and so does one whose line climbs over both ends. */
    @Test
    void aLegOverTheLineKeepsItsGas() {
        assertNull(after(of(fitting(1,70,waterSupply(P)),fitting(2,72,nitrogenAt(P)),line()),0,1));
        assertNull(after(of(fitting(1,70,waterSupply(P)),fitting(2,68,nitrogenAt(P)),line().withCrest(71)),0,1));
    }

    /** A line that runs faster than the bubble climbs sweeps it along; a check valve and a valve that regulates let nothing back, and a machine nothing by. */
    @Test
    void aFastLineAndOneThatLetsNothingBackAreLeft() {
        var water=fitting(1,70,waterSupply(P));var gas=fitting(2,68,nitrogenAt(P));var graph=of(water,gas,line());
        assertNull(after(graph,.5*AREA*997,1));assertNotNull(after(graph,.48*AREA*997,1));
        var oneWay=line().withForbiddenDirections(2);
        for(var pipe:List.of(oneWay,line(new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,1,new UUID(0,1),0),PassiveNetwork.PhasePort.BULK),line().withBlockedDirections(3),line(new FlowControl.Machine(new com.wormzjl.icheme.science.machine.CentrifugalPump(.05,20,.7),0,true),PassiveNetwork.PhasePort.BULK)))
            assertNull(after(of(water,gas,pipe),0,1),pipe.toString());
    }

    /** A closed drum's liquid nozzle over a leg of gas: it gives the leg water and takes the gas, though nothing drives it. The island is not at rest till then, and its books close. */
    @Test
    void aLegUnderADrumFillsWithItsWater() {
        var start=of(drum(60,.3),fitting(2,55,nitrogenAt(P)),line(new FlowControl.Passive(),PassiveNetwork.PhasePort.LIQUID));
        assertFalse(NetworkReduction.atRest(start,model));
        var solver=new PassiveIntervalSolver(model);var graph=start;
        for(int i=0;i<10;i++) {
            var r=solver.solve(graph,5,PassiveIntervalSolver.Settings.defaults(),NOOP);
            for(var b:r.boundaries())assertTrue(Arrays.stream(b.moles()).allMatch(n->Math.abs(n)<1e-9),"nothing crosses the boundary: "+b);
            graph=r.graph();
        }
        assertEquals(0,gas(graph,1),RisingGas.LEAST,"the leg holds the drum's water");
        double[] a=owned(start),b=owned(graph);for(int c=0;c<a.length;c++)assertEquals(a[c],b[c],1e-11*Math.max(1,a[c]),model.components().get(c));
        assertEquals(ownedEnergy(start),ownedEnergy(graph),1e-10*Math.abs(ownedEnergy(start)));
        assertTrue(NetworkReduction.atRest(graph,model));
    }

    /** One exchange with a vessel: it is stated at what it then holds, at its wall. One without room for the gas takes none, and a vessel never gives its own gas. */
    @Test
    void aVesselIsStatedAtWhatItThenHolds() {
        var liquid=line(new FlowControl.Passive(),PassiveNetwork.PhasePort.LIQUID);
        var graph=of(drum(60,.3),fitting(2,55,nitrogenAt(P)),liquid);
        var risen=after(graph,0,1);assertKept(graph,risen.graph());assertTrue(risen.boundaries().isEmpty());
        var drum=risen.graph().reservoirs().getFirst();
        assertTrue(drum.state().pressure()>graph.reservoirs().getFirst().state().pressure(),"it took gas for the same mass of water");
        assertEquals(20,drum.state().volume(),1e-6);assertEquals(drum.inventory().internalEnergy(),drum.state().internalEnergy(),1e-7*Math.abs(drum.state().internalEnergy()));
        assertNull(after(of(drum(60,.99),fitting(2,55,nitrogenAt(P)),liquid),0,1),"no room");
        assertNull(after(of(drum(60,.3),fitting(2,64,waterSupply(P)),line(new FlowControl.Passive(),PassiveNetwork.PhasePort.VAPOR)),0,1),"a vessel's gas");
    }
}
