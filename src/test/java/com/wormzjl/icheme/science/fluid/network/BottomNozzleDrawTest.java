package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.PhasePort;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.thermo.TestPhases;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * What a bottom (LIQUID) nozzle draws from two settled liquids (batch 2026-12-25-amine-absorption, BOTTOM_NOZZLE_DRAW_PLAN.md):
 * the lower layer's height over the bore is its volume share of the stream ({@link PhaseDraw#lowerShare}), whatever the step.
 * The case the law was written for is a lying drum, 2 m by 6 m, with 5.12 L of water under 4.641 m3 of oil: a 5.9 mm layer
 * over a 150 mm bore, 3.9 % of the draw. Drawn at the oil's volume rate, that water left in a quarter of a second.
 */
class BottomNozzleDrawTest extends PortFixture {
    private static final int GAS=FluidThermodynamics.GAS,OIL=FluidThermodynamics.OIL,WATER=FluidThermodynamics.AQUEOUS;
    private static final VesselGeometry LYING=VesselGeometry.round(VesselGeometry.Form.HORIZONTAL_DRUM,2,6,0,0);
    private static final double BORE=.15;
    private final int pentane=index("N-pentane");

    /** {@code oil} and {@code water} m3 of n-pentane and water under nitrogen at 298.15 K and 250 kPa, filling {@code g}. */
    private PassiveNetwork.Reservoir vessel(VesselGeometry g,double oil,double waterVolume) {
        double t=298.15,p=250000,gas=g.capacity()-oil-waterVolume;double[] n=new double[mw.length];
        n[pentane]=oil*626/mw[pentane];n[water]=waterVolume*997/mw[water];n[nitrogen]=p*gas/(FluidThermodynamics.R*t);
        var state=model.flashTP(t,p,n,NOOP);
        for(int i=0;i<20;i++) {
            n[pentane]*=oil/TestPhases.liquidVolume(state);n[water]+=(waterVolume-TestPhases.waterVolume(state))*997/mw[water];n[nitrogen]*=gas/state.vaporVolume();
            state=model.flashTP(t,p,n,NOOP);
        }
        var inventory=new PassiveNetwork.Inventory(g.capacity(),PhaseLayout.totalAmounts(state),state.internalEnergy(),state.solids(),g.height(),false,g);
        return new PassiveNetwork.Reservoir(1,0,state,PassiveNetwork.NodeKind.RESERVOIR,inventory);
    }
    /** {@code vessel} drained through its bottom nozzle by {@code length} m of line of {@code bore} to a void at 1 atm. */
    private PassiveNetwork drain(PassiveNetwork.Reservoir vessel,double length,double bore,ScheduledTransfer... transfers) {
        return new PassiveNetwork(List.of(vessel,new PassiveNetwork.Reservoir(2,0,nitrogenAt(101325),PassiveNetwork.NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(10,0,1,new PipeResistance.Geometry(length,bore,PipeResistance.DEFAULT_ROUGHNESS_METRES,0)).withPorts(PhasePort.LIQUID,PhasePort.BULK)),List.of(transfers));
    }
    /** One step of {@code dt}: what {@code graph} owns after it is what it owned and what crossed its boundary, moles and energy. */
    private PassiveStepSolver.Result step(PassiveStepSolver solver,PassiveNetwork graph,double dt) {
        var result=solver.solve(graph,dt,NOOP);var next=PassiveIntervalSolver.replace(graph,result);
        double[] before=owned(graph),after=owned(next),external=result.externalMoles();
        for(int c=0;c<before.length;c++)assertEquals(before[c]+external[c],after[c],1e-9*Math.max(1,before[c]),model.components().get(c)+" adds up at "+dt+" s");
        double energy=ownedEnergy(graph);
        assertEquals(energy+result.externalEnergyJoule()+result.pumpWorkJoule(),ownedEnergy(next),1e-9*Math.max(1,Math.abs(energy)),"the energy adds up at "+dt+" s");
        return result;
    }
    private static PipeTransfer.Stream out(PassiveStepSolver.Result result){return result.pipeTransfers().getFirst().forward();}
    /** The water's share of the liquid volume a step drew. */
    private static double waterShare(PipeTransfer.Stream stream){return stream.phaseVolumes()[1]/(stream.phaseVolumes()[0]+stream.phaseVolumes()[1]);}
    /** The water's share the law gives {@code graph}'s vessel. */
    private double law(PassiveNetwork graph){return 1-PhaseDraw.oilShare(model,graph.reservoirs().getFirst().state(),PortEnd.first(graph,graph.pipes().getFirst()));}

    /** Against the heights worked by hand: a flat floor's are its volumes; the lying drum's 5.12 L stand 5.86 mm deep, its
     * 1.040 m3 0.2 m; the standing drum's bottom head holds 91.9 L under 150 mm and 24.7 L under 75 mm. */
    @Test void theShareIsTheLowerLayersHeightOverTheBore() {
        var flat=VesselGeometry.prism(2,1);
        assertEquals(.4,PhaseDraw.lowerShare(flat,.05,.04,1),1e-12);assertEquals(1,PhaseDraw.lowerShare(flat,.05,.1,1));assertEquals(1,PhaseDraw.lowerShare(flat,.05,.5,1));
        assertEquals(.03904,PhaseDraw.lowerShare(LYING,BORE,.00512,4.641),1e-4);
        assertEquals(.4,PhaseDraw.lowerShare(LYING,.5,1.03965,4),1e-4);
        var standing=VesselGeometry.round(VesselGeometry.Form.VERTICAL_DRUM,1.5,3,0,0);
        assertEquals(.5,PhaseDraw.lowerShare(standing,BORE,.024740,2.4),1e-4);
        assertEquals(1,PhaseDraw.lowerShare(standing,BORE,.0919,2.4),1e-4);assertEquals(1,PhaseDraw.lowerShare(standing,.05,.25,2.4));
    }
    /** The share has no step: where the lower layer reaches the bore, where the liquid's depth falls under the bore (each layer
     * by its part of the depth) and down to films the heights do not resolve. */
    @Test void theShareIsContinuousInBothLayers() {
        var flat=VesselGeometry.prism(1,1);
        for(var g:List.of(flat,LYING,VesselGeometry.round(VesselGeometry.Form.VERTICAL_DRUM,1.5,3,0,0))) {
            double full=g.volumeAt(BORE);
            assertEquals(1,PhaseDraw.lowerShare(g,BORE,full*(1-1e-9),1),1e-8);
            assertEquals(PhaseDraw.lowerShare(g,BORE,full/3,full*2/3*(1-1e-9)),PhaseDraw.lowerShare(g,BORE,full/3,full*2/3*(1+1e-9)),1e-8);
            double previous=0;
            for(int i=0;i<=40;i++){double share=PhaseDraw.lowerShare(g,BORE,full*i/40,1);assertTrue(share>=previous&&share<=1);previous=share;}
            assertEquals(1,previous,1e-12);
            for(double film:new double[]{1e-12,1e-24,1e-60}) {
                double share=PhaseDraw.lowerShare(g,BORE,film,film);assertTrue(share>0&&share<=1,"a film's share is a share: "+share);
                assertTrue(PhaseDraw.lowerShare(g,BORE,film,1)<1e-5,"a film under oil is next to nothing");
            }
        }
        assertEquals(.5,PhaseDraw.lowerShare(flat,.05,.01,.01),1e-12);
    }
    /** The column of a line that holds both stands at the share the end draws them in, up to what the vessel holds, and gives
     * one phase's own density where that phase fills it. */
    @Test void theLinesColumnStandsAtTheShare() {
        var graph=drain(vessel(LYING,4.641,.00512),10,BORE);var state=graph.reservoirs().getFirst().state();var end=PortEnd.first(graph,graph.pipes().getFirst());
        double oil=PortStreams.phaseDensity(model,state,OIL),heavy=PortStreams.phaseDensity(model,state,WATER),share=law(graph);
        // The 0.177 m3 line would take 6.9 L of water at the share; the drum holds 5.12 L, and oil fills the rest.
        double held=FluidThermodynamics.phaseVolume(state,WATER)/end.volume();assertTrue(held<share);
        assertEquals(held*heavy+(1-held)*oil,PortStreams.columnDensity(model,state,end),1e-9*oil);
        assertEquals(share*heavy+(1-share)*oil,PortStreams.columnDensity(model,state,end.over(.05)),1e-9*oil);
        assertEquals(oil,PortStreams.columnDensity(model,state,end,1));
    }
    /**
     * One step on the drum of the class comment, through a line that passes about 0.04 m3/s: the water leaves at its share of
     * the draw, about 1.5 kg/s, in a step of 0.1, 0.5 or 1 s alike. Five seconds of that is more than the drum holds: the step
     * takes the 5.1 kg there are, 1.0 kg/s, never more than the law.
     */
    @Test void theWatersRateDoesNotFollowTheStep() {
        var graph=drain(vessel(LYING,4.641,.00512),1000,BORE);double law=law(graph);assertEquals(.039,law,.001);
        double first=Double.NaN;
        for(double dt:new double[]{.1,.5,1}) {
            var stream=out(step(new PassiveStepSolver(model),graph,dt));double rate=mass(stream.phaseMoles()[1])/dt;
            assertEquals(law,waterShare(stream),1e-6,"the share at "+dt+" s");assertEquals(0,stream.phaseVolumes()[2],1e-14);
            if(Double.isNaN(first))first=rate;else assertEquals(first,rate,.02*first,"the rate at "+dt+" s");
        }
        double stock=model.phaseMass(graph.reservoirs().getFirst().state(),WATER);
        var stream=out(step(new PassiveStepSolver(model),graph,5));double drawn=mass(stream.phaseMoles()[1]);
        assertEquals(stock,drawn,1e-6*stock);assertTrue(drawn/5<first,"no more than the law");assertEquals(0,stream.phaseVolumes()[2],1e-14);
    }
    /**
     * Water fed to the same drum at 0.4 kg/s leaves at 0.4 kg/s, at any step. In steps of 0.5 s its layer stands where its
     * height over the bore is its share of the draw (about 1.6 mm, 0.7 kg); in steps of 5 s each step takes what the step
     * before was fed, so 2 kg stand.
     */
    @Test void waterFedInLeavesAtTheRateItComes() {
        double fed=.4;var supply=waterSupply(300000);double[] rate=PhaseLayout.totalAmounts(supply);for(int c=0;c<rate.length;c++)rate[c]*=fed/supply.mass();
        for(double dt:new double[]{.5,5}) {
            var graph=drain(vessel(LYING,4.641,.002),1000,BORE,new ScheduledTransfer.Injection(90,0,rate,fed*supply.enthalpy()/supply.mass()));
            var solver=new PassiveStepSolver(model);PipeTransfer.Stream stream=null;
            for(int i=0;i<Math.round(30/dt);i++){var result=step(solver,graph,dt);stream=out(result);graph=PassiveIntervalSolver.replace(graph,result);}
            assertEquals(fed,mass(stream.phaseMoles()[1])/dt,.05*fed,"out at "+dt+" s");
            double held=FluidThermodynamics.phaseVolume(graph.reservoirs().getFirst().state(),WATER);
            double flow=(stream.phaseVolumes()[0]+stream.phaseVolumes()[1])/dt,layer=BORE*fed/997/flow;
            double expected=dt<1?LYING.volumeAt(layer):fed*dt/997;
            assertEquals(expected,held,.1*expected,"the layer at "+dt+" s");
        }
    }
    /**
     * A standing drum of 1.5 m with 0.25 m3 of water under 2.4 m3 of oil, drained through a 100 mm nozzle: 0.207 m3 of water
     * leave alone, until its layer is 100 mm deep (42.9 L in the bottom head); from there the oil's share grows with every
     * step. No gas leaves, and the vessel and what its line carried add up to what it held.
     */
    @Test void aDrumGivesItsWaterThenBoth() {
        double bore=.1;var g=VesselGeometry.round(VesselGeometry.Form.VERTICAL_DRUM,1.5,3,0,0);assertEquals(.04294,g.volumeAt(bore),1e-5);
        var graph=drain(vessel(g,2.4,.25),100,bore);var solver=new PassiveStepSolver(model);
        double[] initial=owned(graph),left=new double[mw.length];double share=1,alone=0;boolean both=false;
        for(int i=0;i<50;i++) {
            // Under a third of the bore the last litres are the step's stock, not the law's share: the test above.
            double law=law(graph),stock=FluidThermodynamics.phaseVolume(graph.reservoirs().getFirst().state(),WATER);if(law<.33)break;
            var result=step(solver,graph,.2);var stream=out(result);
            assertEquals(law,waterShare(stream),1e-6,"step "+i);assertEquals(0,stream.phaseVolumes()[2],1e-14,"step "+i+": no gas");
            if(!both&&stream.phaseVolumes()[0]>0){both=true;assertTrue(stock<=g.volumeAt(bore)*(1+1e-9)&&stock>=g.volumeAt(bore)-alone,"the oil comes once the layer is under the bore: "+stock);}
            if(both)assertTrue(law<=share,"the water's share only falls");
            share=law;alone=stream.phaseVolumes()[0]+stream.phaseVolumes()[1];
            for(var moles:stream.phaseMoles())for(int c=0;c<left.length;c++)left[c]+=moles[c];
            graph=PassiveIntervalSolver.replace(graph,result);
        }
        assertTrue(both&&share<.9,"the drain reaches the mixed draw");
        var now=owned(graph);for(int c=0;c<now.length;c++)assertEquals(initial[c],now[c]+left[c],1e-9*Math.max(1,initial[c]),model.components().get(c)+" adds up");
    }
    /**
     * 50 mL of water under 0.5 m3 of oil, a 0.27 mm layer in 123 mm of liquid (less than the bore: 0.22 % of the draw), and 4 MJ of heat within one step of 0.2 s: the drum warms by some 3 K,
     * and its gas takes up the whole layer. The nozzle still draws the water at its share, under 20 mL, from the step's start;
     * the rest leaves the layer as vapour. The next step draws oil alone.
     */
    @Test void aLayerThatEvaporatesWithinTheStepLeavesByItsShare() {
        var graph=drain(vessel(LYING,.5,5e-5),1000,BORE,new ScheduledTransfer.Injection(91,0,new double[mw.length],2e7));
        var start=graph.reservoirs().getFirst().state();double law=law(graph);assertEquals(.0022,law,1e-4);
        var solver=new PassiveStepSolver(model);var result=step(solver,graph,.2);var stream=out(result);
        assertFalse(FluidThermodynamics.holdsPhase(result.states().getFirst(),WATER),"the layer has evaporated");
        assertEquals(law,waterShare(stream),1e-6);assertEquals(0,stream.phaseVolumes()[2],1e-14);
        assertTrue(mass(stream.phaseMoles()[1])<.5*model.phaseMass(start,WATER),"most of it as vapour");
        var next=out(step(solver,PassiveIntervalSolver.replace(graph,result),.2));
        assertEquals(0,next.phaseVolumes()[1]);assertEquals(0,next.phaseVolumes()[2],1e-14);assertTrue(next.phaseVolumes()[0]>0);
    }
    /**
     * The segment of a thin layer (water at 3.9 % by volume, 1 kg/s of it drawable over the step): drawn at its share while
     * that is within its stock, also where the pass's seed has lost it (a layer that evaporates within the step), then at the
     * start state's density; at its capacity, the oil taking the rest, where the share asks for more; the gas only once both
     * liquids are gone. A layer over the bore goes first, alone.
     */
    @Test void aThinLayerKeepsItsShareUntilItsStockIsAsked() {
        double oilShare=.961,oil=867,heavy=985,waterMass=.039*heavy/(.039*heavy+.961*oil);
        double[] capacity=new double[3];capacity[GAS]=100;capacity[OIL]=800;capacity[WATER]=1;
        boolean[] all={true,true,true},dried=new boolean[3],gone=new boolean[3];dried[GAS]=dried[OIL]=true;gone[GAS]=true;
        for(var held:List.of(all,dried)) {
            var segment=PhaseDraw.Segment.mixed(oilShare,capacity,held,all,10,oil,heavy,true,0,null);
            assertTrue(segment.mixed());assertEquals(0,segment.pinned().length);
            var rates=segment.rates(segment.marginalAt(held),10,oil,held[WATER]?heavy:0,oil,heavy);
            assertEquals(10*waterMass,rates[held[WATER]?WATER:3+WATER],1e-12);assertEquals(0,rates[held[WATER]?3+WATER:WATER]);
            assertEquals(10*(1-waterMass),rates[OIL],1e-12);assertEquals(10,Arrays.stream(rates).sum(),1e-12);
        }
        var asked=PhaseDraw.Segment.mixed(oilShare,capacity,all,all,30,oil,heavy,true,0,null);
        assertFalse(asked.mixed());assertTrue(asked.pins(WATER));assertEquals(OIL,asked.marginal());
        var rates=asked.rates(OIL,30,oil,heavy,oil,heavy);assertEquals(1,rates[3+WATER]);assertEquals(29,rates[OIL],1e-12);
        var empty=PhaseDraw.Segment.mixed(oilShare,capacity,gone,all,900,oil,heavy,true,0,null);
        assertTrue(empty.pins(WATER)&&empty.pins(OIL));assertEquals(GAS,empty.marginal());
        var covered=PhaseDraw.Segment.mixed(0,capacity,all,all,.5,oil,heavy,true,0,null);
        assertFalse(covered.mixed());assertEquals(WATER,covered.marginal());assertEquals(0,covered.pinned().length);
    }
}
