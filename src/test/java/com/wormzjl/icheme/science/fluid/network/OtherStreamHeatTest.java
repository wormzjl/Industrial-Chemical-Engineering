package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.NodeKind;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * An exchanger side whose fitting held one liquid and draws another (batch 2026-12-25-amine-absorption, NETWORK_FAULTS_REVIEW.md section 9): the curve is the held liquid's, and
 * the law reads the other one on it at its own temperature. T-501's cold feed line stood full of one oil at 325.7 K beside a wall of 325.7 K; the next oil came at 330 K and took
 * 165 kJ/kg on the first one's curve.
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
    private static HeatCurve curve(double[] make){return HeatCurve.sample(MODEL,make,PRESSURE,WALL-15,WALL+15,SIDE.films(),MODEL.defaultParticles(),NOOP);}
    private static double inlet(HeatCurve curve,double[] make,double t){return curve.inlet(enthalpy(make,t),t,false,HeatCurve.shares(MODEL,HELD),HeatCurve.shares(MODEL,make));}

    @Test void aLiquidOfAnotherMakeAtTheWallsTemperatureTakesNoHeat() {
        var held=curve(HELD);var own=curve(OTHER);
        assertTrue(Math.abs(enthalpy(OTHER,WALL)-enthalpy(HELD,WALL))>5e4,"the two lie apart");
        for(double q:new double[]{1e-9,1,20})for(double off:new double[]{0,-5,5}) {
            double t=WALL+off,h=enthalpy(OTHER,t),taken=SIDE.heat(held,inlet(held,OTHER,t),q)/q,right=SIDE.heat(own,h,q)/q;
            System.out.printf(java.util.Locale.ROOT,"OTHER_STREAM %.0e kg/s, %+.0f K: %.1f J/kg, on its own curve %.1f, uncorrected %.0f%n",q,off,taken,right,SIDE.heat(held,h,q)/q);
            if(off==0){assertEquals(0,taken,100,"J/kg at "+q+" kg/s: a twentieth of a kelvin");continue;}
            assertEquals(-Math.signum(off),Math.signum(taken),"a warmer stream gives heat, a colder one takes it");
            // At a low flow the liquid comes to the wall: the two heat capacities' difference. At 20 kg/s the film counts, and the curve's is the held, thinner liquid's.
            if(q<20)assertEquals(right,taken,.06*Math.abs(right),"at "+q+" kg/s and "+off+" K");
            else assertTrue(taken/right>1&&taken/right<1.7,"at "+q+" kg/s and "+off+" K: "+taken/right);
        }
    }
    @Test void aStreamOfTheCurvesOwnMakeIsReadAsItWas() {
        var held=curve(HELD);double h=enthalpy(HELD,WALL+3)+17;var near=HELD.clone();
        assertEquals(h,held.inlet(h,WALL+3,false,HeatCurve.shares(MODEL,HELD),HeatCurve.shares(MODEL,near)),0,"itself, to the bit");
        near[MODEL.components().indexOf("N-hexane")]*=1+1e-4;
        assertEquals(h,held.inlet(h,WALL+3,false,HeatCurve.shares(MODEL,HELD),HeatCurve.shares(MODEL,near)),0,"a move under a ten-thousandth of the mass");
        // From there to twice that the reading goes over to the temperature without a step.
        double last=h,most=Math.abs(held.lowestEnthalpyAt(WALL+3)-h);
        for(double move=1e-4;move<1e-3;move+=1e-5) {
            near=HELD.clone();near[MODEL.components().indexOf("N-hexane")]*=1+move;
            double read=held.inlet(h,WALL+3,false,HeatCurve.shares(MODEL,HELD),HeatCurve.shares(MODEL,near));
            assertTrue(Math.abs(read-last)<=.05*most,"no step at "+move);last=read;
        }
        assertEquals(held.lowestEnthalpyAt(WALL+3),last,1e-9*Math.abs(h));
    }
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
    private static double[] moles(Map<String,Double> make) {
        var n=new double[MODEL.componentCount()];make.forEach((c,v)->n[MODEL.components().indexOf(c)]=v);return n;
    }
}
