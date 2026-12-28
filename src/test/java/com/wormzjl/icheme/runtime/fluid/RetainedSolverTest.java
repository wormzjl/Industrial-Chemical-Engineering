package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import static org.junit.jupiter.api.Assertions.*;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class RetainedSolverTest {
    private static FluidThermodynamics model() {
        return FluidTestSupport.networkModel();
    }
    private static PassiveNetwork graph(FluidThermodynamics model) {
        return new PassiveNetwork(List.of(
                new PassiveNetwork.Reservoir(1,0,model.initialNitrogenCharge(1,350,150000,()->{}),PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2,0,model.initialNitrogenCharge(1,350,149000,()->{}))),
                List.of(new PassiveNetwork.Pipe(1,0,1,new PipeResistance.Geometry(100,.01,.000045,0))));
    }

    @Test void aRetainedSolverReusesItsStructureAcrossTheIntervalBoundary() {
        var model=model();var retained=new RetainedSolver();var settings=PassiveIntervalSolver.Settings.defaults();
        var next=retained.solve(model,graph(model),5,settings,()->{}).graph();
        var results=new PassiveIntervalSolver.Result[2];
        var carried=measure(()->results[0]=retained.solve(model,next,5,settings,()->{}));
        var cold=measure(()->results[1]=new RetainedSolver().solve(model,next,5,settings,()->{}));
        assertEquals(0,carried.value("luOrderings"),"the fill-reducing ordering must survive the interval boundary");
        assertTrue(cold.value("luOrderings")>0,"a fresh handle still orders the matrix");
        // Nothing numeric crosses a job boundary (deterministic replay, WP1 of the mixed-gas junction batch): the
        // carried job builds exactly the Jacobians a fresh handle builds and reaches the same state bit for bit.
        assertEquals(cold.value("jacobianBuilds"),carried.value("jacobianBuilds"),"carried vs fresh Jacobian builds");
        for(int i=0;i<next.reservoirs().size();i++) {
            assertEquals(results[1].graph().reservoirs().get(i).inventory(),results[0].graph().reservoirs().get(i).inventory(),"a job must not depend on what the handle solved before");
            assertEquals(results[1].graph().reservoirs().get(i).state().pressure(),results[0].graph().reservoirs().get(i).state().pressure(),0.0);
        }
    }
    private static SolverDiagnostics.Sample measure(Runnable work) {
        SolverDiagnostics.reset();SolverDiagnostics.ENABLED=true;
        try{work.run();}finally{SolverDiagnostics.ENABLED=false;}
        return SolverDiagnostics.sample();
    }

    /** A job stopped from outside returns nothing; its handle's tally says how far it came, and the next job begins it again. */
    @Test void aStoppedJobLeavesItsCounters() {
        var model=model();var retained=new RetainedSolver();var settings=PassiveIntervalSolver.Settings.defaults();var graph=graph(model);
        var results=new PassiveIntervalSolver.Result[1];
        var whole=measure(()->results[0]=retained.solve(model,graph,5,settings,()->{}));var tally=retained.tally();
        assertEquals(whole.value("activeSetPasses"),tally.passes(),"every pass of the job");
        assertEquals(0,tally.failedPasses());
        assertTrue(tally.states()>0&&tally.states()<=whole.value("stateCalls"),"the state calls up to the last pass: "+tally.states()+" of "+whole.value("stateCalls"));
        assertTrue(tally.line().contains(" steps_accepted="+results[0].acceptedSubsteps()+" steps_refused="+results[0].rejectedSubsteps()+" at=5.000/5.000s "),tally.line());
        int passes=tally.passes();
        assertThrows(IllegalStateException.class,()->retained.solve(model,graph,5,settings,()->{if(tally.passes()==1&&tally.states()==0)return;if(tally.passes()>1)throw new IllegalStateException("stopped");}));
        assertTrue(tally.passes()>1&&tally.passes()<passes,"the stopped job's own passes: "+tally.passes()+" of "+passes);
        assertFalse(tally.line().contains("at=5.000/"),tally.line());
    }

    /** The handle after a job that was cut off starts its first job at the smallest step that one had accepted; those after it at the largest the last one took, until the slice is whole again. */
    @Test void theRetryOfACutOffJobStartsWhereItsStepsPassed() {
        var model=model();var cut=new RetainedSolver();var graph=graph(model);var settings=PassiveIntervalSolver.Settings.defaults();
        var small=new PassiveIntervalSolver.Settings(.25,settings.maximumStep(),settings.maximumAttempts());
        cut.solve(model,graph,5,settings,()->{});var plain=cut.tally().line();
        assertThrows(IllegalStateException.class,()->cut.solve(model,graph,5,small,()->{if(cut.tally().line().contains("steps_accepted=2 "))throw new IllegalStateException("cut");}));
        assertEquals(.25,cut.tally().smallest());
        var retry=RetainedSolver.afterCutOff(cut);
        // A retry cut off before its first step ended keeps the size.
        assertThrows(IllegalStateException.class,()->retry.solve(model,graph,5,settings,()->{throw new IllegalStateException("cut");}));
        assertEquals(.25,RetainedSolver.afterCutOff(retry).startsAt());
        retry.solve(model,graph,5,settings,()->{});
        assertTrue(retry.tally().line().contains(" sizes=0.2500,"),retry.tally().line());
        assertEquals(retry.tally().largest(),retry.startsAt(),"the slices after it go on from the largest step it took");
        retry.startAnew();
        retry.solve(model,graph,5,settings,()->{});
        assertEquals(plain.split("sizes=")[1],retry.tally().line().split("sizes=")[1]);
    }

    @Test void aRetainedSolverIsExclusiveAndIsHandedBackAfterEveryOutcome() {
        var model=model();var retained=new RetainedSolver();var settings=PassiveIntervalSolver.Settings.defaults();
        var graph=graph(model);var concurrent=new AtomicReference<Throwable>();
        retained.solve(model,graph,5,settings,()->{
            if(concurrent.get()!=null)return;
            var other=new Thread(()->{
                try{retained.solve(model,graph,5,settings,()->{});concurrent.set(new AssertionError("second job was admitted"));}
                catch(Throwable expected){concurrent.set(expected);}
            });
            other.start();
            try{other.join();}catch(InterruptedException interrupted){Thread.currentThread().interrupt();}
        });
        assertInstanceOf(IllegalStateException.class,concurrent.get(),"a second concurrent job must fail fast");
        // The failed interval below must still hand the latch back, or this last solve would throw.
        assertThrows(RuntimeException.class,()->retained.solve(model,graph,5,settings,()->{throw new IllegalStateException("cancelled");}));
        assertNotNull(retained.solve(model,graph,5,settings,()->{}));
    }
}
