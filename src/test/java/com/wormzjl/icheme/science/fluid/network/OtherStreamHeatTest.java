package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.NodeKind;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * An exchanger side whose fitting held one fluid and draws another (batch 2026-12-25-amine-absorption, NETWORK_FAULTS_REVIEW.md sections 9 and 14): the curve is of the stream that
 * comes in. T-501's cold feed line stood full of one oil at 325.7 K beside a wall of 325.7 K; the next oil came at 330 K and took 165 kJ/kg on the first one's curve.
 */
class OtherStreamHeatTest {
    private static final FluidThermodynamics MODEL=FluidTestSupport.networkModel();
    private static final Runnable NOOP=()->{};
    private static final double WALL=325.7,PRESSURE=5e5;
    private static final HeatSide SIDE=new HeatSide(400,HeatCurve.Films.DEFAULT,new double[]{WALL,WALL,WALL},0,0);
    /** A naphtha; a gas oil, 85 kJ/kg from it at the wall's temperature; and a naphtha with its water beside it, two liquids, 500 kJ/kg from it. */
    private static final double[] HELD=moles(Map.of("N-hexane",.3,"crude_pc01",.4,"crude_pc02",.3)),OTHER=moles(Map.of("crude_pc08",.2,"crude_pc09",.3,"crude_pc10",.3,"crude_pc11",.2)),
            WET=moles(Map.of("crude_pc01",.2,"crude_pc02",.18,"Water",.62));

    private static double enthalpy(double[] make,double t){return HeatCurve.specificEnthalpy(MODEL,make,PRESSURE,t,NOOP);}
    /** A step that flushes the fitting: the next liquid passes the wall at the wall's temperature, 5 K over it and 5 K under it. The heat it takes is what the wall gives. */
    @Test void aFlushedFittingsSideTakesItsHeatAtTheNewLiquidsTemperature() {
        for(double[] make:new double[][]{OTHER,WET})for(double off:new double[]{0,5,-5}) {
            var feed=MODEL.flashTP(WALL+off,PRESSURE,make,NOOP);assertEquals(make==WET?5:1,FluidThermodynamics.phaseBits(feed));var held=MODEL.flashTP(WALL,PRESSURE,HELD,NOOP);var run=new PipeResistance.Geometry(10,.05,.000045,0);
            var graph=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,feed,NodeKind.GENERATOR),
                    new PassiveNetwork.Reservoir(2,0,held,NodeKind.JUNCTION,PassiveNetwork.mintedJunction(held,1)),new PassiveNetwork.Reservoir(3,0,held,NodeKind.JUNCTION,PassiveNetwork.mintedJunction(held,1)),
                    new PassiveNetwork.Reservoir(4,0,MODEL.flashTP(WALL,PRESSURE-3e5,HELD,NOOP),NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(5,0,1,run),new PassiveNetwork.Pipe(6,1,2,run).withHeat(SIDE),new PassiveNetwork.Pipe(7,2,3,run)));
            var solver=new PassiveStepSolver(MODEL);var step=solver.solve(solver.plan(graph,null,NOOP),4,NOOP);
            double q=step.massFlows()[1],wall=0,crossed=0,before=0,after=0;
            for(var b:step.boundaries()){crossed+=b.totalEnergyJoule();if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.HEAT)wall+=b.totalEnergyJoule();}
            for(int i=1;i<3;i++){before+=graph.reservoirs().get(i).inventory().internalEnergy();after+=step.inventories().get(i).internalEnergy();}
            double inlet=step.states().get(1).temperature(),outlet=step.states().get(2).temperature();
            System.out.printf(java.util.Locale.ROOT,"FLUSHED %s %+.0f K: %.2f kg/s, inlet %.2f K, wall %.0f J/kg, outlet %.2f K%n",make==WET?"wet":"dry",off,q,inlet,wall/4/q,outlet);
            assertTrue(4*q>4,"the step flushes the fitting of 1 kg: "+q);
            assertEquals(after-before,crossed,1e-9*Math.abs(before),"the heat the stream took is the heat the wall gave");
            // Mixed with what the outlet fitting held, the two move the temperature by some tenths of a kelvin of their own.
            assertTrue(outlet>=Math.min(inlet,WALL)-.5&&outlet<=Math.max(inlet,WALL)+.5,"between the inlet and the wall: "+outlet);
            // The mixing of the two moved the inlet a little off the wall's temperature: what is left to the wall is the way from there.
            double[] left=step.states().get(1).totals();double way=enthalpy(left,WALL)-enthalpy(left,inlet);
            if(off==0)assertTrue(Math.abs(way)<1000,"half a kelvin: "+way);else assertEquals(-Math.signum(off),Math.signum(wall));
            assertEquals(way,wall/4/q,.1*Math.abs(way),"the heat to the wall's temperature on the liquid's own enthalpy");
        }
    }
    /** The gas U-400's loop holds as its feed stops, 3.3 g/mol, and what its reactor sends as the oil comes back, 19 g/mol, of which some hundredths by volume are oil. */
    private static final double[] LOOP_GAS=moles(Map.of("Hydrogen",.9492,"Methane",.0204,"Nitrogen",.0112,"Ethane",.0084,"Propane",.0043,"N-butane",.0016,"N-pentane",.0014)),
            OILY=moles(Map.ofEntries(Map.entry("Hydrogen",.9194),Map.entry("Methane",.0172),Map.entry("Nitrogen",.0095),Map.entry("Ethane",.0071),Map.entry("Propane",.0036),Map.entry("N-butane",.0013),Map.entry("N-pentane",.0012),
                    Map.entry("crude_pc06",.0071),Map.entry("crude_pc07",.0094),Map.entry("crude_pc08",.0085),Map.entry("crude_pc09",.0066),Map.entry("crude_pc10",.0035),Map.entry("crude_pc11",.0017)));
    private static final double GAS=353.15,OIL=435,HOT_WALL=474.3;
    /**
     * U-400's E-401 beside its open bypass, 4.1 kg/s, a seventh of its flow, on the way down: {@code feed} into the ring's {@code fittings}. 1 and 4 are the bypass's two tees,
     * 2 and 3 the exchanger's ends, 5 the valve's inlet, 6 the line on.
     */
    private static PassiveNetwork ring(FluidThermodynamics.State feed,List<PassiveNetwork.Reservoir> fittings,double wall) {
        var walls=new double[8];java.util.Arrays.fill(walls,wall);var nodes=new java.util.ArrayList<PassiveNetwork.Reservoir>();
        nodes.add(new PassiveNetwork.Reservoir(1,0,feed,NodeKind.GENERATOR));nodes.addAll(fittings);
        nodes.add(new PassiveNetwork.Reservoir(8,3,MODEL.flashTP(GAS,138.2e5,LOOP_GAS,NOOP),NodeKind.VOID));
        var in=new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,4.1,new java.util.UUID(0,1),0);var bypass=new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,10,new java.util.UUID(0,2),0);
        return new PassiveNetwork(nodes,List.of(
                new PassiveNetwork.Pipe(11,0,1,List.of(new PipeResistance.Geometry(20,.25,4.5e-5,0)),in),
                new PassiveNetwork.Pipe(12,1,2,new PipeResistance.Geometry(3,.25,4.5e-5,0)),
                new PassiveNetwork.Pipe(13,2,3,List.of(new PipeResistance.Geometry(10,.0173,1.5e-6,0,221)),new FlowControl.Passive()).withHeat(new HeatSide(169,HeatCurve.Films.DEFAULT,walls,0,0)),
                new PassiveNetwork.Pipe(14,3,4,new PipeResistance.Geometry(3,.25,4.5e-5,0)),
                new PassiveNetwork.Pipe(15,1,5,new PipeResistance.Geometry(2,.3,4.5e-5,0)),
                new PassiveNetwork.Pipe(16,5,4,List.of(new PipeResistance.Geometry(16,.3,4.5e-5,0)),bypass),
                new PassiveNetwork.Pipe(17,4,6,new PipeResistance.Geometry(5,.25,4.5e-5,0)),
                new PassiveNetwork.Pipe(18,6,7,new PipeResistance.Geometry(15,.25,4.5e-5,0))));
    }
    /**
     * Gas with oil in it comes into an exchanger that held hydrogen (section 14): the ring runs on the gas beside a wall as warm as it, then the oily gas comes at 435 K and the
     * other side at 474 K. Read on the hydrogen's curve, 1 MJ/kg away, the oily stream left at 760 K and no pass converged. The heated leg is the lighter, so the flow through it
     * may turn; no temperature leaves the span of what is there, and one step takes it.
     */
    @Test void oilThatComesIntoAnExchangerOfHydrogenStaysUnderItsWall() {
        var held=MODEL.flashTP(GAS,138.2e5,LOOP_GAS,NOOP);var feed=MODEL.flashTP(OIL,150e5,OILY,NOOP);
        assertEquals(3,FluidThermodynamics.phaseBits(feed),"gas and oil");
        var fittings=new java.util.ArrayList<PassiveNetwork.Reservoir>();double[] heights={5,3,2,0,7,4};
        for(int i=0;i<heights.length;i++)fittings.add(new PassiveNetwork.Reservoir(2+i,heights[i],held,NodeKind.JUNCTION,PassiveNetwork.mintedJunction(held,.13)));
        var solver=new PassiveIntervalSolver(MODEL);var settings=new PassiveIntervalSolver.Settings(4,8,64);
        var gas=solver.solve(ring(MODEL.flashTP(GAS,150e5,LOOP_GAS,NOOP),fittings,GAS),20,settings,NOOP);
        assertTrue(gas.averageMassFlows()[2]>.2&&gas.averageMassFlows()[5]>2,"both legs run on the gas: "+java.util.Arrays.toString(gas.averageMassFlows()));
        long curves=solver.implicit.heatCurveSamples();
        var graph=ring(feed,gas.graph().reservoirs().subList(1,7),HOT_WALL);var oil=solver.solve(graph,4,settings,NOOP);
        double booked=0,crossed=0,before=0,after=0;double[] net=new double[MODEL.componentCount()];
        for(var b:oil.boundaries()){crossed+=b.totalEnergyJoule();if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.HEAT)booked+=b.totalEnergyJoule();else for(int c=0;c<net.length;c++)net[c]+=b.moles()[c];}
        var temperatures=new double[7];
        for(int i=1;i<7;i++) {
            var was=graph.reservoirs().get(i).inventory();var is=oil.graph().reservoirs().get(i).inventory();before+=was.internalEnergy();after+=is.internalEnergy();
            for(int c=0;c<net.length;c++)net[c]+=was.moles()[c]-is.moles()[c];
            temperatures[i]=oil.graph().reservoirs().get(i).state().temperature();
        }
        System.out.printf(java.util.Locale.ROOT,"OILY steps %d, refused %d %s, gas flows %s; flows %s; temperatures %s; %.1f kW, %d curves%n",oil.acceptedSubsteps(),oil.rejectedSubsteps(),oil.rejectionReasons(),java.util.Arrays.toString(gas.averageMassFlows()),java.util.Arrays.toString(oil.averageMassFlows()),java.util.Arrays.toString(temperatures),booked/4e3,solver.implicit.heatCurveSamples()-curves);
        assertEquals(1,oil.acceptedSubsteps(),"one step");assertEquals(0,oil.rejectedSubsteps(),"none refused");
        for(int i=1;i<7;i++)assertTrue(temperatures[i]>=GAS-.5&&temperatures[i]<=HOT_WALL+.5,"fitting "+i+" at "+temperatures[i]+" K");
        for(int c=0;c<net.length;c++)assertEquals(0,net[c],1e-7,MODEL.components().get(c));
        assertEquals(after-before,crossed,1e-9*Math.max(Math.abs(booked),5e6),"the heat the stream took is the heat the wall gave");
    }
    private static double[] moles(Map<String,Double> make) {
        var n=new double[MODEL.componentCount()];make.forEach((c,v)->n[MODEL.components().indexOf(c)]=v);return n;
    }
}
