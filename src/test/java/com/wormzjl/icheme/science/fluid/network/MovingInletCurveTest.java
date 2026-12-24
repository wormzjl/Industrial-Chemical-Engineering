package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.NodeKind;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Fault 11 of batch 2026-12-23-test-world-hydroprocessing: a heat side's curve is the one of the stream that leaves in the step.
 * A fitting full of water receives hydrogen, so what it gives the side changes within the step, by about 2.6 MJ/kg between
 * water and hydrogen at one temperature. On the curve of the step's start the side read a 39 °C stream at up to 63 °C, and an
 * air cooler in 25 °C air sent it out at 7 °C.
 */
class MovingInletCurveTest {
    private static final FluidThermodynamics MODEL=FluidTestSupport.networkModel();
    private static final Runnable NOOP=()->{};
    private static final double WARM=313.15,AMBIENT=298.15;

    private static FluidThermodynamics.State pure(String compound,double t,double p) {
        var n=new double[MODEL.componentCount()];n[MODEL.components().indexOf(compound)]=1;
        var once=MODEL.flashTP(t,p,n,NOOP);
        for(int c=0;c<n.length;c++)n[c]/=once.volume();
        return MODEL.flashTP(t,p,n,NOOP);
    }
    /** {@code feed} through a line into a fitting of {@code mass} kg of {@code held}, and on through {@code law} to a void. */
    private static PassiveNetwork line(HeatLaw law,FluidThermodynamics.State feed,FluidThermodynamics.State held,double mass,double sink) {
        var run=new PipeResistance.Geometry(10,.05,.000045,0);
        return new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,feed,NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2,0,held,NodeKind.JUNCTION,PassiveNetwork.mintedJunction(held,mass)),
                new PassiveNetwork.Reservoir(3,0,pure("Hydrogen",AMBIENT,sink),NodeKind.VOID)),
            List.of(new PassiveNetwork.Pipe(4,0,1,run),new PassiveNetwork.Pipe(5,1,2,run).withHeat(law)));
    }
    /** What a step of {@code dt} s booked on the side: the heat and the outlet's temperature on the stream's own curve, against the start's curve. */
    private record Side(double heat,double own,double start,double inlet,double outlet,long samples,double flow) {}
    private static Side step(HeatLaw law,PassiveNetwork graph,double dt) {
        var solver=new PassiveStepSolver(MODEL);var planned=solver.plan(graph,null,NOOP);
        var result=solver.solve(planned,dt,NOOP);var donor=result.states().get(1);double flow=result.massFlows()[1];
        double heat=0;for(var b:result.boundaries())if(b.kind()==ConservativeTransport.BoundaryTransfer.Kind.HEAT&&b.nodeId()==5)heat+=b.totalEnergyJoule()/dt;
        double inlet=donor.enthalpy()/donor.mass();var stands=planned.pipes().get(1).heat();
        var own=curve(donor,law);var start=curve(graph.reservoirs().get(1).state(),law);
        var side=new Side(heat,stands.heat(own,inlet,flow,0,0,0,0,0,Double.POSITIVE_INFINITY),stands.heat(start,inlet,flow,0,0,0,0,0,Double.POSITIVE_INFINITY),donor.temperature(),own.temperatureAt(inlet+heat/flow),solver.donorSamples(),flow);
        System.out.printf(Locale.ROOT,"MOVING_INLET %s: %.3f kg/s, %.2f K in, %.2f K out, booked %.1f kW, on its own curve %.1f, on the start's %.1f; %d samples, %d curves%n",
                law.getClass().getSimpleName(),flow,side.inlet,side.outlet,heat/1e3,side.own/1e3,side.start/1e3,side.samples,solver.heatCurveSamples());
        return side;
    }
    private static HeatCurve curve(FluidThermodynamics.State s,HeatLaw law) {
        double low=Math.min(s.temperature(),law.coldest())-10,high=Math.max(s.temperature(),law.hottest())+10;
        return HeatCurve.sample(MODEL,PhaseLayout.totalAmounts(s),s.pressure(),low,high,law.films(),MODEL.defaultParticles(),NOOP);
    }
    private static void washed(HeatLaw law,double coldest,double hottest) {
        var side=step(law,line(law,pure("Hydrogen",WARM,36e5),pure("Water",WARM,35.5e5),20,35e5),2);
        assertTrue(side.flow>0,"the line runs to the void");
        assertTrue(side.samples>0,"the fitting's composition moved, and the curve with it");
        assertTrue(Math.abs(side.start-side.own)>.03*Math.abs(side.own),"the case moves the reading: "+side);
        assertEquals(side.own,side.heat,.01*Math.abs(side.own),"the side takes what its own stream gives");
        assertTrue(side.outlet>=coldest-.2&&side.outlet<=hottest+.2,"the outlet lies between the inlet and the other side: "+side);
    }
    @Test void anAirCoolerNeverCoolsAChangingStreamBelowItsAir() {
        washed(new AirCooled(400,HeatSides.AIR,1,null,HeatControl.Limit.NONE),AMBIENT,WARM);
    }
    @Test void anExchangersWallReadsAChangingStreamAtItsOwnTemperature() {
        washed(new HeatSide(20,HeatCurve.Films.DEFAULT,new double[]{353.15},0,0),WARM-5,353.15);
    }
    @Test void aFiredCoilHeatsAChangingStreamToItsSetPoint() {
        washed(new FiredCoil(400,1e9,1,0),WARM-5,400);
    }
    /** The same in the balance a pass starts from (fault 33): it states the fitting's new stream as it goes, and what the side gives of it is a state of that stream. */
    @Test void aBalancesSideGivesAStateOfItsOwnStream() {
        var solver=new PassiveStepSolver(MODEL);var hydrogen=pure("Hydrogen",WARM,35.5e5);
        var graph=solver.plan(line(new FiredCoil(400,1e9,1,0),pure("Hydrogen",WARM,36e5),pure("Water",WARM,35.5e5),20,35e5),null,NOOP);
        var sampled=new FluidThermodynamics.State[2];double[] out=solver.delivered(graph,graph.pipes().get(1),hydrogen,sampled,.2,35e5,NOOP);
        var state=MODEL.flashTP(out[1],35e5,PhaseLayout.totalAmounts(hydrogen),NOOP);
        assertEquals(400,out[1],.2);assertEquals(state.enthalpy()/state.mass(),out[0],5e3,"J/kg, of 14,500 a kelvin");
        long curves=solver.heatCurveSamples();solver.delivered(graph,graph.pipes().get(1),hydrogen,sampled,.2,35e5,NOOP);
        assertEquals(curves,solver.heatCurveSamples(),"its curve is kept");
    }
    /** A side whose curve holds a point no flash answers, hydrogen sulfide with butane and hexane at a wall of 43 K and 64 bar: the fill ends, and it stopped the server. */
    @Test void aFillEndsWhereASideHasNoCurve() {
        var n=new double[MODEL.componentCount()];n[MODEL.components().indexOf("N-butane")]=.6780604;n[MODEL.components().indexOf("HydrogenSulfide")]=2.5628796;n[MODEL.components().indexOf("N-hexane")]=.0116576785;
        var feed=MODEL.flashTP(308.4505,6.42884e6,n,NOOP);var run=new PipeResistance.Geometry(10,.05,.000045,0);
        var graph=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,feed,NodeKind.GENERATOR),PassiveNetwork.placeholderJunction(2,0,feed),PassiveNetwork.placeholderJunction(3,0,feed),new PassiveNetwork.Reservoir(4,0,pure("Nitrogen",AMBIENT,58e5),NodeKind.VOID)),
            List.of(new PassiveNetwork.Pipe(5,0,1,run),new PassiveNetwork.Pipe(6,1,2,run).withHeat(new HeatSide(20,HeatCurve.Films.DEFAULT,new double[]{43.278429},0,0)),new PassiveNetwork.Pipe(7,2,3,run)));
        assertThrows(IllegalArgumentException.class,()->new PassiveStepSolver(MODEL).sideCurve(graph,graph.pipes().get(1),1,NOOP),"the case: a side with no curve");
        var filled=PassiveNetwork.mintJunctions(graph,MODEL);
        assertTrue(filled.reservoirs().get(1).state().pressure()<64.3e5&&filled.reservoirs().get(1).state().pressure()>58e5);
    }
    /** A stream whose composition stands is never sampled again, whatever its vapour share does: wet steam into a condenser. */
    @Test void wetSteamIntoACondenserKeepsTheCurveOfTheStepsStart() {
        var n=new double[MODEL.componentCount()];n[MODEL.components().indexOf("Water")]=1;
        double boiling=453;var liquid=MODEL.flashTP(boiling-20,12e5,n,NOOP);
        var steam=pure("Water",boiling+20,12.2e5);double scale=1/liquid.volume();for(int c=0;c<n.length;c++)n[c]*=scale;
        var law=new HeatSide(5,HeatCurve.Films.DEFAULT,new double[]{303.15},0,0);
        var solver=new PassiveStepSolver(MODEL);
        var result=solver.solve(line(law,steam,MODEL.flashTP(boiling-20,12e5,n,NOOP),20,11.8e5),2,NOOP);
        assertTrue(result.massFlows()[1]>0,"the condenser draws");
        assertEquals(0,solver.donorSamples(),"pure water: its composition stands");
    }
    /**
     * A steady stream's curve serves every step of an interval: each step ends on a new state of the same stream, and each took a curve of its
     * own. The next interval takes the curve of its own start, so a solver that ran before and a fresh one read the same.
     */
    @Test void aStandingStreamTakesOneCurveAnInterval() {
        var law=new HeatSide(20,HeatCurve.Films.DEFAULT,new double[]{353.15},0,0);
        var water=pure("Water",WARM,36e5);var settings=new PassiveIntervalSolver.Settings(4,8,64);
        var retained=new PassiveIntervalSolver(MODEL);
        var first=retained.solve(line(law,water,water,20,35e5),20,settings,NOOP);long once=retained.implicit.heatCurveSamples();
        assertTrue(first.acceptedSubsteps()>=3,"several steps: "+first.acceptedSubsteps());
        assertEquals(1,once,"one curve for all of them");
        var second=retained.solve(first.graph(),20,settings,NOOP);
        assertTrue(retained.implicit.heatCurveSamples()<=once+1,"the next interval's own");
        var fresh=new PassiveIntervalSolver(MODEL).solve(first.graph(),20,settings,NOOP);
        for(int i=0;i<second.graph().reservoirs().size();i++) {
            var a=second.graph().reservoirs().get(i).state();var b=fresh.graph().reservoirs().get(i).state();
            assertEquals(b.temperature(),a.temperature(),"node "+i);assertEquals(b.enthalpy(),a.enthalpy(),"node "+i);assertEquals(b.pressure(),a.pressure(),"node "+i);
        }
    }
    /** A fitting asks what phases reach it only where its mixture moves: by a thousandth of a compound or of the heat, or by a new one over a millionth of the moles. */
    @Test void aMixtureThatStandsIsAskedForNoPhases() {
        var held=pure("Water",WARM,36e5);double[] n=PhaseLayout.totalAmounts(held);double mass=held.mass(),heat=held.enthalpy();
        assertTrue(StartSeeds.near(held,n.clone(),mass,heat),"itself");
        assertTrue(StartSeeds.near(held,n.clone(),mass,heat*(1+5e-4)),"a little warmer");
        assertFalse(StartSeeds.near(held,n.clone(),mass,heat*(1+5e-3)),"a kelvin or so");
        int hydrogen=MODEL.components().indexOf("Hydrogen");double total=PhaseLayout.sum(n);
        var trace=n.clone();trace[hydrogen]=1e-7*total;assertTrue(StartSeeds.near(held,trace,mass,heat),"a trace of hydrogen");
        var gas=n.clone();gas[hydrogen]=1e-4*total;assertFalse(StartSeeds.near(held,gas,mass,heat),"hydrogen that may bring a phase");
    }
}
