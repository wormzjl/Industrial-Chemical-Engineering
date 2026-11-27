package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.PhasePort;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.wormzjl.icheme.science.fluid.thermo.TestPhases;

/**
 * Decision D10 of documentation/2026-09-26-phase-ports-and-compressor (the base defect of PHASE_PORTS_REVIEW.md, WP1
 * section 8): a junction seeded dry that receives water it cannot see. Water vapour that stays unsaturated at the junction
 * does not change the junction's phase code, so no phase correction reseeds it; before D10 its {@code PhaseLayout} had no
 * water, the reconstruction booked the arriving water into it anyway, and the equation gate refused every step at every
 * step size (1.3058e-8 at 0.5 % water, 2.6151e-8 at 1 %). A junction whose reachable set holds water is now seeded with a
 * water entry trace ({@code PassiveStepSolver.initialPhaseSeeds}). Each case - a humid (unsaturated) nitrogen vessel on a
 * BULK line, and a wet two-phase vessel's VAPOR port - runs through a junction seeded as dry nitrogen to a void, at 0.1 s
 * and 5 s slices: every slice commits whole, the component ledger (vessel plus the junction's owned holdup against the
 * boundaries) closes to 1e-12 and the energy ledger to 1e-10, the junction's own inventory starts dry (the trace is a seed,
 * never stock), and the water reaches the void.
 */
class JunctionWaterTraceTest extends PortFixture {
    private static final double COMPONENT_LEDGER=1e-12,ENERGY_LEDGER=1e-10;
    private static final PipeResistance.Geometry LINE=new PipeResistance.Geometry(10,.01,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);

    /** 1 m3 of nitrogen with {@code humidity} (mole fraction) of water at 298.15 K and 200 kPa, or, for a negative
     * argument, half water and half nitrogen (two-phase). */
    private FluidThermodynamics.State vessel(double humidity) {
        double t=298.15,p=200000;double[] n=new double[mw.length];
        if(humidity>=0){n[nitrogen]=1-humidity;n[water]=humidity;}
        else{n[water]=.5*997/mw[water];n[nitrogen]=p*.5/(FluidThermodynamics.R*t);}
        var unit=model.flashTP(t,p,n,NOOP);for(int c=0;c<n.length;c++)n[c]/=unit.volume();
        return model.flashTP(t,p,n,NOOP);
    }
    private PassiveNetwork line(FluidThermodynamics.State tank,PhasePort port) {
        var dry=model.initialNitrogenCharge(1,298.15,101325,NOOP);
        var nodes=List.of(new PassiveNetwork.Reservoir(1,0,tank),new PassiveNetwork.Reservoir(2,0,dry,PassiveNetwork.NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(3,0,dry,PassiveNetwork.NodeKind.VOID));
        return PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(nodes,List.of(
                new PassiveNetwork.Pipe(20,0,1,List.of(LINE),new FlowControl.Passive(),0,null,port,PhasePort.BULK),new PassiveNetwork.Pipe(21,1,2,LINE))),model);
    }

    @Test void unsaturatedWaterVapourThroughABulkLineIntoADrySeededJunction() {
        for(double humidity:new double[]{.005,.01}) {
            var tank=vessel(humidity);
            assertEquals(0,TestPhases.waterLiquid(tank),"the vessel's water is all vapour");
            integrate("bulk "+humidity,line(tank,PhasePort.BULK));
        }
    }
    @Test void aWetVesselsVaporPortIntoADrySeededJunction() {
        var tank=vessel(-1);
        assertTrue(TestPhases.waterLiquid(tank)>0&&TestPhases.waterVapor(tank)>0,"two-phase wet vessel");
        integrate("vapor port",line(tank,PhasePort.VAPOR));
    }

    private void integrate(String label,PassiveNetwork initial) {
        assertEquals(0,initial.reservoirs().get(1).inventory().moles()[water],label+": the junction starts dry");
        for(double interval:new double[]{.1,5}) {
            int count=interval==5?4:40;var graph=initial;
            double[] start=owned(graph),external=new double[mw.length];double startEnergy=ownedEnergy(graph),externalEnergy=0,worstMoles=0,worstEnergy=0,voidWater=0;int accepted=0,rejected=0;
            var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result committed=null;
            for(int slice=0;slice<count;slice++) {
                solver.replayStart(graph,committed);
                var result=solver.solve(graph,interval,PassiveIntervalSolver.Settings.defaults(),NOOP);committed=result;graph=result.graph();
                assertEquals(interval,result.advancedSeconds(),0,label+" at "+interval+" s slice "+slice+": the whole slice commits");
                accepted+=result.acceptedSubsteps();rejected+=result.rejectedSubsteps();
                for(var transfer:result.boundaries()){var n=transfer.moles();for(int c=0;c<n.length;c++)external[c]+=n[c];externalEnergy+=transfer.totalEnergyJoule();
                    if(transfer.nodeId()==3)voidWater-=n[water];}
                var now=owned(graph);
                for(int c=0;c<now.length;c++){double error=Math.abs(now[c]-start[c]-external[c])/Math.max(1,start[c]);worstMoles=Math.max(worstMoles,error);
                    assertTrue(error<COMPONENT_LEDGER,label+" at "+interval+" s slice "+slice+": component "+c+" ledger "+error);}
                double error=Math.abs(ownedEnergy(graph)-startEnergy-externalEnergy)/Math.max(1,Math.abs(startEnergy));worstEnergy=Math.max(worstEnergy,error);
                assertTrue(error<ENERGY_LEDGER,label+" at "+interval+" s slice "+slice+": energy ledger "+error);
            }
            var junction=graph.reservoirs().get(1).state();
            System.out.println("JUNCTION_WATER_TRACE "+label+" interval="+interval+" slices="+count+" accepted="+accepted+" rejected="+rejected+" worstComponentLedger="+worstMoles
                    +" worstEnergyLedger="+worstEnergy+" junctionWaterFraction="+waterFraction(junction)+" waterToVoid="+voidWater);
            assertTrue(voidWater>0,label+" at "+interval+" s: the water passes the junction to the void");
            assertTrue(TestPhases.waterVapor(junction)>0,label+" at "+interval+" s: the junction carries the water it receives");
        }
    }
    /** A state's water mole fraction. */
    private double waterFraction(FluidThermodynamics.State s) {
        var n=com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(s);double total=0;for(double x:n)total+=x;
        return n[water]/total;
    }

    // ---------------- from JunctionArrivingPhaseTest ----------------
    /*
     * Group L of the phase-ports batch (PHASE_PORTS_REVIEW.md "Group L: a junction's first step admits the phase that arrives
     * (2026-10-13)", A300-A303): a junction's first pass is laid out for the phases the step's inflow leaves in it
     * ({@code PassiveStepSolver.arrivingPhases}).
     *
     * <p>Card L's world (world defaults seed 745 under the physical start, A286): a 1 atm water generator 1 m above a fitting
     * that also feeds a void at its own height, 0.05 m pipes. The fitting holds air, the game's ambient nitrogen at 298.15 K and
     * 101 325 Pa, as a placed block does (A280); its buffer is D25's, 0.0112 kg of that gas. In real life the water falls 1 m
     * (about 9.8 kPa of drive), the air leaves within milliseconds and the fitting passes several kg/s into the void. Before
     * the rule the first pass was laid out with the air's phase alone, the junction's mixing and enthalpy rows carried the
     * residual, the trial temperatures left the water data and every step size failed. The graph is built directly, so it
     * holds air whatever junction start the world mints with.
     */
    private static final Runnable NOOP=()->{};
    private final FluidThermodynamics model=FluidTestSupport.networkModel();
    private final int water=model.components().indexOf("Water");
    private static final PipeResistance.Geometry PIPE=new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0);

    @Test void waterReachingAnAirFilledJunctionDisplacesTheAir() {
        double[] n=new double[model.molecularWeights().length];n[water]=1;
        var generator=model.flashTP(298.15,101325,n,NOOP);
        var air=model.initialNitrogenCharge(1,298.15,101325,NOOP);
        var graph=PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,1,generator,PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2,0,air,PassiveNetwork.NodeKind.JUNCTION),new PassiveNetwork.Reservoir(3,0,air,PassiveNetwork.NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(10,0,1,PIPE),new PassiveNetwork.Pipe(11,1,2,PIPE))),model);
        assertEquals(0,TestPhases.waterLiquid(graph.reservoirs().get(1).state())+TestPhases.waterVapor(graph.reservoirs().get(1).state()),"the fitting starts as air");
        var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result committed=null;double toVoid=0;
        for(int slice=0;slice<20;slice++) {
            solver.replayStart(graph,committed);
            var result=solver.solve(graph,.1,PassiveIntervalSolver.Settings.defaults(),NOOP);committed=result;graph=result.graph();
            assertEquals(.1,result.advancedSeconds(),0,"slice "+slice+": the whole slice commits");
            for(var transfer:result.boundaries())if(transfer.nodeId()==3)toVoid-=transfer.moles()[water]*model.molecularWeights()[water];
        }
        var junction=graph.reservoirs().get(1).state();
        double share=TestPhases.waterLiquid(junction)*model.molecularWeights()[water]/junction.mass();
        System.out.println("JUNCTION_ARRIVING_PHASE waterToVoidKg="+toVoid+" junctionLiquidWaterMassShare="+share+" junctionT="+junction.temperature());
        assertTrue(share>.99,"the fitting holds water: liquid water share "+share);
        assertTrue(toVoid/2>1,"the water passes into the void at more than 1 kg/s: "+toVoid/2+" kg/s");
    }

    /*
     * Group L after a device change (owner, 2026-11-25, batch 2026-11-24-test-world-desalter, option (v1)). The review world's
     * brine line: 358.7 K water at 1.8 bar 1 m above a fitting that holds air, a flow valve set to no flow between the
     * fitting and a void. The fitting stands as compressed air while the valve is shut. The player then sets the valve to
     * 2 kg/s; the edit is the same lines (here at the same revision: this branch has no (u1)), so the job continues with the valve carried CLOSED, its first pass
     * converges shut and opens it, and a later pass sets it regulating. In real life the water pushes the air out at once and the fitting passes
     * 2 kg/s of water. Before the rule the regulating pass kept the fitting laid out as its air: no unknown for the water,
     * and the Newton stalled on the fitting's enthalpy row (run 40 of that batch: 1.15 kg of placeholder nitrogen, 8.37 kg/s,
     * 111.7 K). Here the edit took 12 solves, each from the shut valve, under a form of the rule that gave an opened valve
     * no flow; one with it.
     */
    @Test void aFlowValveOpenedOntoAnAirFilledJunctionPassesItsWater() {
        double[] n=new double[model.molecularWeights().length];n[water]=1;
        var generator=model.flashTP(358.7,180000,n,NOOP);
        var air=model.initialNitrogenCharge(1,298.15,101325,NOOP);
        var sensor=new UUID(0x76316272696e65L,1);
        var graph=PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,1,generator,PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2,0,air,PassiveNetwork.NodeKind.JUNCTION),new PassiveNetwork.Reservoir(3,0,air,PassiveNetwork.NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(10,0,1,PIPE),new PassiveNetwork.Pipe(11,1,2,List.of(PIPE),new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,0,sensor,1)))),model);
        var solver=new PassiveIntervalSolver(model);PassiveIntervalSolver.Result committed=null;
        for(int slice=0;slice<5;slice++) {
            solver.replayStart(graph,committed);
            var result=solver.solve(graph,.1,PassiveIntervalSolver.Settings.defaults(),NOOP);committed=result;graph=result.graph();
            assertEquals(.1,result.advancedSeconds(),0,"shut slice "+slice+": the whole slice commits");
        }
        assertEquals(FlowControl.Mode.CLOSED,committed.endpointModes().get(1),"the shut valve stands closed");
        assertEquals(0,TestPhases.waterLiquid(graph.reservoirs().get(1).state()),"the fitting stands as air behind the shut valve");
        // The new target at the same revision: this branch has no (u1), so a set-point edit is the same lines only where the
        // revision stays (Pipe.Identity.line drops the target, not the revision; a column's planned valve is one such).
        var shut=graph;var edited=new PassiveNetwork(shut.reservoirs(),List.of(shut.pipes().get(0),
                shut.pipes().get(1).withControl(new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,2,sensor,1))),shut.scheduledTransfers());
        assertTrue(PassiveNetwork.sameLines(edited,committed.graph()),"a set-point edit is the same lines");
        graph=edited;double toVoid=0;
        for(int slice=0;slice<20;slice++) {
            solver.replayStart(graph,committed);
            var result=solver.solve(graph,.1,PassiveIntervalSolver.Settings.defaults(),NOOP);committed=result;graph=result.graph();
            assertEquals(.1,result.advancedSeconds(),0,"open slice "+slice+": the whole slice commits");
            assertEquals(0,result.rejectedSubsteps(),"open slice "+slice+": no step is refused");
            for(var transfer:result.boundaries())if(transfer.nodeId()==3)toVoid-=transfer.moles()[water]*model.molecularWeights()[water];
        }
        var junction=graph.reservoirs().get(1).state();
        double share=TestPhases.waterLiquid(junction)*model.molecularWeights()[water]/junction.mass();
        System.out.println("JUNCTION_OPENED_VALVE waterToVoidKg="+toVoid+" junctionLiquidWaterMassShare="+share+" junctionT="+junction.temperature()+" mode="+committed.endpointModes().get(1));
        assertTrue(share>.99,"the fitting holds water: liquid water share "+share);
        assertEquals(2,toVoid/2,.1,"the valve passes its 2 kg/s of water");
        assertTrue(junction.temperature()>350&&junction.temperature()<359,"the fitting stands near the water's 358.7 K: "+junction.temperature());
    }
}
