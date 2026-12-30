package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.BoundedCpuSolveService;
import com.wormzjl.icheme.runtime.ProcessSolveJobs;
import com.wormzjl.icheme.runtime.fluid.RetainedSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.NodeKind;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.Pipe;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.Reservoir;
import com.wormzjl.icheme.science.fluid.solver.SparseNewton;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.DataRangeNotices;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The step taken on the pressure and flow model where the exact solve fails ({@link PassiveStepSolver#modelStep}): what it agrees with, and where it is not taken. */
class ModelStepTest extends PortFixture {
    private static PipeResistance.Geometry line(double length,double diameter){return new PipeResistance.Geometry(length,diameter,.000045,0);}
    private static Reservoir vessel(long id,FluidThermodynamics.State state){return new Reservoir(id,0,state,NodeKind.RESERVOIR);}

    private PassiveNetwork vesselsAndAValve() {
        return new PassiveNetwork(List.of(vessel(1,nitrogenAt(400000)),vessel(2,nitrogenAt(150000))),
                List.of(new Pipe(3,0,1,line(10,.05),new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,.05,new UUID(1,1),0))));
    }
    private PassiveNetwork pumpBetweenTanks() {
        return new PassiveNetwork(List.of(vessel(1,waterUnderNitrogen(.5,150000)),vessel(2,waterUnderNitrogen(.3,200000))),
                List.of(new Pipe(3,0,1,line(10,.05),new FlowControl.Pump(.002,300000)).withPorts(PassiveNetwork.PhasePort.LIQUID,PassiveNetwork.PhasePort.BULK)));
    }
    private PassiveNetwork compressorWithASpillback() {
        var middle=nitrogenAt(200000);
        return PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(List.of(vessel(1,nitrogenAt(200000)),new Reservoir(2,0,middle,NodeKind.JUNCTION),new Reservoir(3,0,middle,NodeKind.JUNCTION),vessel(4,nitrogenAt(250000))),
                List.of(new Pipe(5,0,1,line(5,.05)),new Pipe(6,1,2,line(2,.05),new FlowControl.Compressor(.02,2)),new Pipe(7,2,3,line(5,.05)),new Pipe(8,2,1,line(5,.02)))),model);
    }
    /** The model's step against the exact one: every vessel's pressure and amount within 0.1 %, every flow within 1 % of the largest, and the ledger closed. */
    private void agrees(String name,PassiveNetwork graph,double dt) {
        var exact=new PassiveStepSolver(model).solve(graph,dt,NOOP);var own=new PassiveStepSolver(model).modelStep(graph,dt,NOOP,null);
        assertFalse(exact.modelled(),name);assertTrue(own.modelled(),name);double most=0;
        for(double q:exact.massFlows())most=Math.max(most,Math.abs(q));assertTrue(most>0,name);
        for(int e=0;e<graph.pipes().size();e++)assertEquals(exact.massFlows()[e],own.massFlows()[e],.01*most,name+", connection "+e);
        for(int i=0;i<graph.reservoirs().size();i++) {
            if(graph.reservoirs().get(i).junction())continue;
            double p=exact.states().get(i).pressure(),n=mass(exact.inventories().get(i).moles());
            assertEquals(p,own.states().get(i).pressure(),.001*p,name+", pressure of vessel "+i);assertEquals(n,mass(own.inventories().get(i).moles()),.001*n,name+", kg in vessel "+i);
        }
        double[] before=owned(graph),after=owned(PassiveIntervalSolver.replace(graph,own)),external=own.externalMoles();
        for(int c=0;c<before.length;c++)assertEquals(before[c]+external[c],after[c],1e-12*Math.max(1,before[c]),name+", component "+c);
        double energy=ownedEnergy(graph);
        assertEquals(energy+own.externalEnergyJoule()+own.pumpWorkJoule(),ownedEnergy(PassiveIntervalSolver.replace(graph,own)),1e-10*Math.abs(energy),name+", energy");
    }
    @Test void twoVesselsAndAValve(){agrees("two vessels and a valve",vesselsAndAValve(),1);}
    @Test void aPumpBetweenTwoTanks(){agrees("a pump between two tanks",pumpBetweenTanks(),1);}
    @Test void aCompressorWithASpillback(){agrees("a compressor with a spillback",compressorWithASpillback(),1);}

    /** Two tanks of water, a pump behind a suction line of the given bore, and a flow valve asked for {@code asked} kg/s at its discharge; the second tank at {@code beyond} Pa. */
    private PassiveNetwork pumpBeforeAValve(double suctionBore,double asked,double beyond) {
        var water=waterUnderNitrogen(.9999,155000);
        return PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(List.of(vessel(1,waterUnderNitrogen(.5,150000)),new Reservoir(2,0,water,NodeKind.JUNCTION),new Reservoir(3,0,water,NodeKind.JUNCTION),vessel(4,waterUnderNitrogen(.3,beyond))),
                List.of(new Pipe(5,0,1,line(20,suctionBore)).withPorts(PassiveNetwork.PhasePort.LIQUID,PassiveNetwork.PhasePort.BULK),new Pipe(6,1,2,line(2,.05),new FlowControl.Pump(.002,300000)),
                        new Pipe(7,2,3,line(10,.05),new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,asked,new UUID(1,1),0)))),model);
    }
    /** Both steps of {@code graph}, the exact one first. A model step reports a mover's mode as the exact step does for the same end: the screens, the next step's start and the certificates read it. */
    private List<PassiveStepSolver.Result> sameMoverModes(PassiveNetwork graph) {
        var exact=new PassiveStepSolver(model).solve(graph,1,NOOP);var own=new PassiveStepSolver(model).modelStep(graph,1,NOOP,null);
        assertFalse(exact.modelled());assertTrue(own.modelled());
        for(int e=0;e<graph.pipes().size();e++)if(graph.pipes().get(e).control() instanceof FlowControl.Mover)assertEquals(exact.modes().get(e),own.modes().get(e),"connection "+e);
        assertEquals(exact.massFlows()[1],own.massFlows()[1],.06*exact.massFlows()[1]+1e-9);
        return List.of(exact,own);
    }
    @Test void aPumpAgainstAShutValveHasTheExactStepsMode() {
        var steps=sameMoverModes(pumpBeforeAValve(.05,0,200000));
        assertEquals(0,steps.get(0).massFlows()[1]);assertEquals(steps.get(0).devicePressureChanges()[1],steps.get(1).devicePressureChanges()[1],100,"it lifts its full rise");
    }
    @Test void aPumpWhoseLineAsksForMoreThanItLiftsHasTheExactStepsMode() {
        assertEquals(0,sameMoverModes(pumpBeforeAValve(.05,1,900000)).get(0).massFlows()[1]);
    }
    @Test void aPumpHeldBackByItsSuctionHasTheExactStepsMode() {
        var steps=sameMoverModes(pumpBeforeAValve(.02,50,200000));assertTrue(steps.get(0).massFlows()[1]>0);
        assertEquals(FlowControl.Mode.PUMP_SUCTION_LIMIT,steps.get(0).modes().get(1),"the exact step's: else the fixture does not reach the limit");
    }
    @Test void aRunningPumpHasTheExactStepsMode(){assertTrue(sameMoverModes(pumpBeforeAValve(.05,1,200000)).get(0).massFlows()[1]>0);}

    /** Fails once, where the exact solve first asks: what follows is not that solve's. */
    private static Runnable failsOnce(RuntimeException failure,int[] calls){return ()->{if(calls[0]++==0)throw failure;};}

    @Test void aFailedExactStepIsTakenOnTheModel() {
        int[] calls={0};var step=new PassiveStepSolver(model).solve(pumpBetweenTanks(),1,failsOnce(new SparseNewton.Nonconvergence("no root"),calls));
        assertTrue(step.modelled());assertTrue(calls[0]>1,"the model polls the checkpoint too");
    }
    /**
     * A deadline, a cancellation or a defect inside the model's try is no refusal: it reaches the caller as it is, wherever in the try it is thrown. The exact step after it is
     * to the last bit the one that follows the same failed exact solve with no try at all.
     */
    @Test void anExceptionThatIsNoRefusalPassesThrough() {
        var graph=pumpBetweenTanks();
        for(int fails:new int[]{1,12})for(int into:new int[]{1,6}) {
            var deadline=new RuntimeException("deadline");int[] calls={0};var solver=new PassiveStepSolver(model);
            assertSame(deadline,assertThrows(RuntimeException.class,()->solver.solve(graph,1,()->{
                if(++calls[0]==fails)throw new SparseNewton.Nonconvergence("no root");
                if(calls[0]==fails+into)throw deadline;
            })));
            assertEquals(fails+into,calls[0],"nothing was tried after it");
            int[] alone={0};var untried=new PassiveStepSolver(model);
            assertThrows(SparseNewton.Nonconvergence.class,()->untried.solveExact(graph,1,()->{if(++alone[0]==fails)throw new SparseNewton.Nonconvergence("no root");},false,null));
            same(untried.solve(graph,.5,NOOP),solver.solve(graph,.5,NOOP));
        }
    }
    /** Fails at the {@code at}th time the solve asks, once. */
    private static Runnable failsAt(int at){int[] calls={0};return ()->{if(++calls[0]==at)throw new SparseNewton.Nonconvergence("no root");};}
    /**
     * A model step the interval refuses for its size leaves nothing behind either: the shorter try from the same start is to the last bit the one that follows the same failed
     * exact solve alone. Its point stands on the refused end, which is no start of that try (cold fuzz seed 226: a tank first filled, no root at any step size).
     */
    @Test void aModelStepTheIntervalRefusesLeavesNothingBehind() {
        for(var graph:List.of(pumpBetweenTanks(),compressorWithASpillback())) {
            int[] asks={0};new PassiveStepSolver(model).solveExact(graph,1,()->asks[0]++,false,null);int failed=0;
            for(int at=1;at<=asks[0];at++) {
                // A pass that fails here and there is answered by another one: such a solve does not fail.
                var alone=new PassiveStepSolver(model);
                try{alone.solveExact(graph,1,failsAt(at),false,null);continue;}catch(SparseNewton.Nonconvergence expected){failed++;}
                var solver=new PassiveStepSolver(model);assertTrue(solver.solve(graph,1,failsAt(at)).modelled());
                var expected=alone.solve(graph,.5,NOOP);var step=solver.solve(graph,.5,NOOP);
                assertFalse(expected.modelled());assertFalse(step.modelled());same(expected,step);
            }
            assertTrue(failed>1,"the solve fails at its start and later: "+failed+" of "+asks[0]);
        }
    }
    /** An accepted model step hands its point to the step that goes on from its end, as one taken alone does. */
    @Test void anAcceptedModelStepHandsItsPointOn() {
        var graph=pumpBetweenTanks();var alone=new PassiveStepSolver(model);var solver=new PassiveStepSolver(model);
        var own=alone.modelStep(graph,1,NOOP,null);var step=solver.solve(graph,1,failsAt(1));assertTrue(step.modelled());same(own,step);
        var next=PassiveIntervalSolver.replace(graph,step);alone.markBackwardEulerAccepted(next,own);solver.markBackwardEulerAccepted(next,step);
        same(alone.solve(next,.5,NOOP),solver.solve(next,.5,NOOP));
    }
    /** An island's job in which one exact solve fails: the interval counts the step, whose certificate then refuses it, and tells the player once. */
    @Test void anIntervalWithAModelStepCountsItAndSaysSo() {
        boolean[] failed={false};
        BoundedCpuSolveService.CancellationToken once=()->{
            if(!failed[0]&&StackWalker.getInstance().walk(frames->frames.anyMatch(f->f.getMethodName().equals("solveExact")))){failed[0]=true;throw new SparseNewton.Nonconvergence("no root");}
        };
        for(var token:List.of(FluidTestSupport.NEVER,once)) {
            var result=(ProcessSolveJobs.FluidIslandSolveResult)new ProcessSolveJobs.FluidIslandCommand(model,pumpBetweenTanks(),1,PassiveIntervalSolver.Settings.defaults(),Long.MAX_VALUE,new RetainedSolver()).solve(token);
            boolean modelled=token==once;assertEquals(modelled,failed[0]);assertEquals("FULL",result.detail());
            assertEquals(modelled?1:null,result.candidate().orElseThrow().rejectionReasons().get(PassiveIntervalSolver.MODEL_STEP));
            assertEquals(modelled?1:0,result.notices().stream().filter(n->n.what().equals(DataRangeNotices.MODEL_STEP)).count());
        }
    }
    @Test void aPhaseHoldIsThrownAndNotTaken() {
        var hold=new FluidThermodynamics.UnsupportedPhases("icheme:refinery",260,101325,FluidThermodynamics.UnsupportedPhases.Kind.THREE_PHASES,"a third fluid phase");
        var failure=new SparseNewton.Nonconvergence("held",null,hold);int[] calls={0};
        assertSame(failure,assertThrows(SparseNewton.Nonconvergence.class,()->new PassiveStepSolver(model).solve(pumpBetweenTanks(),1,failsOnce(failure,calls))));
        assertEquals(1,calls[0],"nothing was tried after it");
    }
    @Test void aRateSolveIsNeverTakenOnTheModel() {
        var failure=new SparseNewton.Nonconvergence("no root");int[] calls={0};
        assertSame(failure,assertThrows(SparseNewton.Nonconvergence.class,()->new PassiveStepSolver(model).solveRate(pumpBetweenTanks(),failsOnce(failure,calls))));
        assertEquals(1,calls[0]);
    }
    /** Refused, the model's step leaves nothing behind: the exact step solved after it is the exact step to the last bit. */
    @Test void aFilterRefusesItAndTheNextExactStepIsBitEqual() {
        var graph=new PassiveNetwork(List.of(vessel(1,waterUnderNitrogen(.5,200000)),vessel(2,waterUnderNitrogen(.3,150000))),
                List.of(new Pipe(3,0,1,line(10,.05)).withPorts(PassiveNetwork.PhasePort.LIQUID,PassiveNetwork.PhasePort.BULK).withFilter(new InlineFilter(1e-5,1e6,SolidInventory.EMPTY,0))));
        var solver=new PassiveStepSolver(model);
        assertTrue(assertThrows(SparseNewton.Nonconvergence.class,()->solver.modelStep(graph,1,NOOP,null)).getMessage().contains("filter"));
        same(new PassiveStepSolver(model).solve(graph,1,NOOP),solver.solve(graph,1,NOOP));
        // The failure the player's log reads is the first one.
        var failure=new SparseNewton.Nonconvergence("no root");
        assertSame(failure,assertThrows(SparseNewton.Nonconvergence.class,()->solver.solve(graph,1,failsOnce(failure,new int[1]))));
    }
    /** A model step that starts and is refused inside its pass, by an empty line first reached, leaves nothing behind either. */
    @Test void aStepThatFirstReachesAnEmptyLineIsRefused() {
        var empty=new Reservoir(2,0,nitrogenAt(101325),NodeKind.JUNCTION);
        var sized=PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(List.of(vessel(1,waterUnderNitrogen(.5,300000)),empty,vessel(3,waterUnderNitrogen(.3,150000))),
                List.of(new Pipe(4,0,1,line(10,.05)).withPorts(PassiveNetwork.PhasePort.LIQUID,PassiveNetwork.PhasePort.BULK),new Pipe(5,1,2,line(10,.05)))),model);
        var nodes=new java.util.ArrayList<>(sized.reservoirs());var j=nodes.get(1);nodes.set(1,new Reservoir(j.id(),j.elevation(),j.state(),j.kind(),j.inventory().withPlaceholder(true)));
        var graph=new PassiveNetwork(nodes,sized.pipes(),sized.scheduledTransfers());var solver=new PassiveStepSolver(model);
        assertTrue(assertThrows(SparseNewton.Nonconvergence.class,()->solver.modelStep(graph,.05,NOOP,null)).getMessage().contains("empty line"));
        same(new PassiveStepSolver(model).solve(graph,.05,NOOP),solver.solve(graph,.05,NOOP));
    }
    private static void same(PassiveStepSolver.Result a,PassiveStepSolver.Result b) {
        assertArrayEquals(a.massFlows(),b.massFlows());assertArrayEquals(a.devicePressureChanges(),b.devicePressureChanges());assertEquals(a.modes(),b.modes());
        for(int i=0;i<a.states().size();i++){
            assertEquals(a.states().get(i).pressure(),b.states().get(i).pressure());assertEquals(a.states().get(i).temperature(),b.states().get(i).temperature());
            assertArrayEquals(a.inventories().get(i).moles(),b.inventories().get(i).moles());assertEquals(a.inventories().get(i).internalEnergy(),b.inventories().get(i).internalEnergy());}
    }
}
