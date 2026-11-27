package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A liquid line whose high point must run part full (batch 2026-11-26-liquid-high-point, package (c1); the charge line of
 * batch 2026-11-24-test-world-desalter, reduced). A 1.5 bar water supply feeds a pump (0.02 m3/s, 50 m) that stands stopped
 * for three 0.1 s slices and then starts. Behind it: five fittings, the third at the top of a 30 m riser, then a 30 m down
 * leg and two 5 m lines into an empty 200 m3 vessel at 1 atm, or a 1 atm void.
 *
 * <p>With the top 24 m up, a full down leg would need the top below zero absolute (its 24 m of water, 235 kPa, against the
 * receiver's 1 atm and the friction below the top): the top falls to water's vapour pressure, about 3.17 kPa, and the down
 * leg runs part full. Before (c1) the fittings built on water held: 7.4e-5 s of the first 0.1 s slice in 966 accepted
 * steps, the top laid out liquid at every larger step and driven to 1 Pa ({@link StartSeeds#bubbleFlashes}).
 */
class LiquidHighPointTest extends PortFixture {
    private static final PipeResistance.Geometry RISER=new PipeResistance.Geometry(30,.1,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final PipeResistance.Geometry LINE=new PipeResistance.Geometry(5,.1,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    private static final com.wormzjl.icheme.science.machine.CentrifugalPump PUMP=new com.wormzjl.icheme.science.machine.CentrifugalPump(.02,50,.7,1475);

    /** What the started line holds at its end: the top fitting's state, the flow, the steps, the nitrogen its fittings hold
     * (mol) and how many of them are still placeholders. */
    private record Run(FluidThermodynamics.State top,double flow,int accepted,int refused,double fittingNitrogen,int placeholders) {}

    /** One mole of water with {@code dissolved} mol of nitrogen, flashed at 298.15 K and {@code pressure}. */
    private FluidThermodynamics.State supply(double dissolved,double pressure) {
        var n=new double[mw.length];n[water]=1;n[nitrogen]+=dissolved;return model.flashTP(298.15,pressure,n,NOOP);
    }

    /** The line with its top {@code top} m up into a vessel or a void, every fitting built on water at 1 atm, or as a
     * placeholder on the receiver's ambient nitrogen (as the compile builds a junction on an empty vessel's ambient,
     * {@link PassiveNetwork#placeholderJunction}); the pump stopped for three slices, then started for {@code slices}, each
     * of which must commit whole. */
    private Run run(double top,boolean toVoid,double dissolved,int slices,boolean placeholders) {
        var receiver=toVoid?new PassiveNetwork.Reservoir(7,0,nitrogenAt(101325),PassiveNetwork.NodeKind.VOID):PassiveNetwork.emptyVessel(7,0,200,model);
        var built=placeholders?receiver.state():waterSupply(101325);
        java.util.function.BiFunction<Long,Double,PassiveNetwork.Reservoir> fitting=(id,z)->placeholders?PassiveNetwork.placeholderJunction(id,z,built):new PassiveNetwork.Reservoir(id,z,built,PassiveNetwork.NodeKind.JUNCTION);
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,supply(dissolved,1.5e5),PassiveNetwork.NodeKind.GENERATOR),fitting.apply(2L,0.),fitting.apply(3L,0.),
                fitting.apply(4L,top),fitting.apply(5L,top/4),fitting.apply(6L,0.),receiver);
        var pipes=List.of(new PassiveNetwork.Pipe(11,0,1,LINE),new PassiveNetwork.Pipe(12,1,2,LINE,new FlowControl.Machine(PUMP,0,true)),
                new PassiveNetwork.Pipe(13,2,3,RISER),new PassiveNetwork.Pipe(14,3,4,RISER),new PassiveNetwork.Pipe(15,4,5,LINE),new PassiveNetwork.Pipe(16,5,6,LINE));
        var graph=PassiveNetwork.mintJunctions(new PassiveNetwork(nodes,pipes),model);
        var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result committed=null;
        for(int slice=0;slice<3;slice++) {
            solver.replayStart(graph,committed);committed=solver.solve(graph,.1,PassiveIntervalSolver.Settings.defaults(),NOOP);graph=committed.graph();
            assertEquals(.1,committed.advancedSeconds(),0,"stopped slice "+slice+" commits whole");
        }
        var started=new ArrayList<>(graph.pipes());started.set(1,started.get(1).withControl(new FlowControl.Machine(PUMP,1,true)));
        graph=new PassiveNetwork(graph.reservoirs(),started,graph.scheduledTransfers());
        int accepted=0,refused=0;
        for(int slice=0;slice<slices;slice++) {
            solver.replayStart(graph,committed);committed=solver.solve(graph,.1,PassiveIntervalSolver.Settings.defaults(),NOOP);graph=committed.graph();
            assertEquals(.1,committed.advancedSeconds(),0,"started slice "+slice+" commits whole");
            accepted+=committed.acceptedSubsteps();refused+=committed.rejectedSubsteps();
        }
        double held=0;int marked=0;
        for(int node=1;node<=5;node++){var inventory=graph.reservoirs().get(node).inventory();held+=inventory.moles()[nitrogen];if(inventory.placeholder())marked++;}
        return new Run(graph.reservoirs().get(3).state(),committed.endpointFlows()[5],accepted,refused,held,marked);
    }
    private Run run(double top,boolean toVoid,double dissolved,int slices){return run(top,toVoid,dissolved,slices,false);}

    private static String describe(Run run) {
        var top=run.top();
        return "top="+top.pressure()+"Pa/"+top.temperature()+"K vapour="+top.vaporVolume()+" liquid="+top.condensedVolume()+" column="+top.mass()/top.volume()
                +"kg/m3 flow="+run.flow()+" accepted="+run.accepted()+" refused="+run.refused()+" fittingN2="+run.fittingNitrogen()+" placeholders="+run.placeholders();
    }

    /** The top at 24 m runs at water's vapour pressure, holding vapour and liquid, and its down leg's column is part full;
     * into a vessel and into a void. */
    @Test void aHighPointTheDownLegPullsBelowTheVapourPressureRunsPartFull() {
        for(boolean toVoid:new boolean[]{false,true}) {
            var run=run(24,toVoid,0,5);var top=run.top();
            System.out.println("LIQUID_HIGH_POINT into="+(toVoid?"void":"vessel")+" "+describe(run));
            assertTrue(FluidThermodynamics.holdsPhase(top,FluidThermodynamics.GAS)&&top.condensedVolume()>0,"the top holds vapour and liquid: "+describe(run));
            assertEquals(3170,top.pressure(),60,"the top stands at water's vapour pressure: "+describe(run));
            double column=top.mass()/top.volume()/997;
            assertTrue(column>.5&&column<.99,"the down leg's column is part full: "+column);
            assertEquals(42.8,run.flow(),.2,"the pump lifts what the riser passes to the top at the vapour pressure");
        }
    }

    /** The same with nitrogen dissolved in the supply (1.25e-5 mol per mol: liquid at 1.5 bar, gas at 1 atm), as a crude's
     * light ends: the top holds gas and liquid under the receiver's pressure, part full. */
    @Test void aHighPointWithADissolvedGasRunsPartFull() {
        var run=run(24,false,1.25e-5,5);var top=run.top();
        System.out.println("LIQUID_HIGH_POINT_GAS "+describe(run));
        assertTrue(FluidThermodynamics.holdsPhase(top,FluidThermodynamics.GAS)&&top.condensedVolume()>0,"the top holds gas and liquid: "+describe(run));
        assertTrue(top.pressure()>3170&&top.pressure()<20000,"the top stands above water's vapour pressure, far below the receiver's: "+describe(run));
        double column=top.mass()/top.volume()/997;
        assertTrue(column>.5&&column<.99,"the down leg's column is part full: "+column);
    }

    /** The line built as placeholders (batch 2026-11-26-liquid-high-point, (z4) on (c1)): each fitting takes the water
     * that first reaches it and holds no nitrogen; the top runs part full at water's vapour pressure, into a vessel and
     * into a void. Before (z4)'s converged-pass adoption the pump's first step brought the placeholders nothing at its
     * start flows: their nitrogen stood compressed to 500 to 730 kPa and went into the vessel. */
    @Test void aPlaceholderLineTakesItsWaterAndItsHighPointRunsPartFull() {
        for(boolean toVoid:new boolean[]{false,true}) {
            var run=run(24,toVoid,0,5,true);var top=run.top();
            System.out.println("LIQUID_HIGH_POINT_PLACEHOLDERS into="+(toVoid?"void":"vessel")+" "+describe(run));
            assertEquals(0,run.placeholders(),"every fitting took what reached it: "+describe(run));
            assertEquals(0,run.fittingNitrogen(),0,"no fitting holds nitrogen: "+describe(run));
            assertTrue(FluidThermodynamics.holdsPhase(top,FluidThermodynamics.GAS)&&top.condensedVolume()>0,"the top holds vapour and liquid: "+describe(run));
            assertEquals(3170,top.pressure(),60,"the top stands at water's vapour pressure: "+describe(run));
            double column=top.mass()/top.volume()/997;
            assertTrue(column>.5&&column<.99,"the down leg's column is part full: "+column);
            assertEquals(42.8,run.flow(),.2,"the pump lifts what the riser passes to the top at the vapour pressure");
        }
    }

    /** Placeholders and a supply whose water carries nitrogen (an arrival that holds vapour at 1 atm): the top holds gas and
     * liquid, part full. */
    @Test void aPlaceholderLineWithADissolvedGasRunsPartFull() {
        var run=run(24,false,1.25e-5,5,true);var top=run.top();
        System.out.println("LIQUID_HIGH_POINT_PLACEHOLDERS_GAS "+describe(run));
        assertEquals(0,run.placeholders(),"every fitting took what reached it: "+describe(run));
        assertTrue(FluidThermodynamics.holdsPhase(top,FluidThermodynamics.GAS)&&top.condensedVolume()>0,"the top holds gas and liquid: "+describe(run));
        assertTrue(top.pressure()>3170&&top.pressure()<20000,"the top stands above water's vapour pressure, far below the receiver's: "+describe(run));
        double column=top.mass()/top.volume()/997;
        assertTrue(column>.5&&column<.99,"the down leg's column is part full: "+column);
    }

    /** A top the down leg does not pull below the vapour pressure stays a liquid: 0, 6 and 12 m. */
    @Test void aHighPointTheLineHoldsUpStaysLiquid() {
        for(double top:new double[]{0,6,12}) {
            var run=run(top,false,0,5);
            System.out.println("LIQUID_HIGH_POINT_LOW top="+top+" "+describe(run));
            assertFalse(FluidThermodynamics.holdsPhase(run.top(),FluidThermodynamics.GAS),"the "+top+" m top holds no vapour: "+describe(run));
            assertEquals(44.04,run.flow(),.05,"the full siphon passes its flow");
        }
    }
}
