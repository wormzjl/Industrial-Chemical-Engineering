package com.wormzjl.icheme.runtime;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import static org.junit.jupiter.api.Assertions.*;
import com.wormzjl.icheme.science.fluid.diagnostics.SolveWork;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import com.wormzjl.icheme.runtime.fluid.*;

class FluidIslandCommandTest {
    /**
     * A job that runs past what was the soft budget is the full solve, up to its limits: the clock advances 1 ns
     * per read, so the old 1 ns soft budget cut this job at its first checkpoint and started the approximate fallback.
     * Owner decision D37 (S2) removed that mode, so the job is the same computation as a solve with no clock at all.
     */
    @Test void aJobPastTheOldSoftBudgetIsTheFullSolveOnTheWholeWallBudget() {
        var model=FluidTestSupport.networkModel();
        var graph=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,model.initialNitrogenCharge(1,350,150000,()->{}),PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2,0,model.initialNitrogenCharge(1,350,149000,()->{}))),List.of(new PassiveNetwork.Pipe(1,0,1,new PipeResistance.Geometry(100,.01,.000045,0))));
        graph=new PassiveIntervalSolver(model).solve(graph,.05,PassiveIntervalSolver.Settings.defaults(),()->{}).graph();
        var command=new ProcessSolveJobs.FluidIslandCommand(model,graph,5,PassiveIntervalSolver.Settings.defaults(),1_000_000);
        var clock=new AtomicLong();var result=assertInstanceOf(ProcessSolveJobs.FluidIslandSolveResult.class,command.solve(token(false),clock::getAndIncrement));
        assertEquals("FULL",result.detail());assertTrue(clock.get()>1,"the job read the clock past the old soft budget");
        var reference=new PassiveIntervalSolver(model).solve(graph,5,PassiveIntervalSolver.Settings.defaults(),()->{});
        assertTrue(reference.averageMassFlows()[0]>0);
        assertArrayEquals(reference.averageMassFlows(),result.candidate().orElseThrow().averageMassFlows());
        assertEquals(reference.graph().reservoirs().get(1).inventory(),result.candidate().orElseThrow().graph().reservoirs().get(1).inventory());
    }
    private ProcessSolveJobs.FluidIslandCommand command() {
        var model=FluidTestSupport.networkModel();
        var state=model.initialNitrogenCharge(1,298.15,101325,()->{});
        return new ProcessSolveJobs.FluidIslandCommand(model,new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,state)),List.of()),5,PassiveIntervalSolver.Settings.defaults(),100);
    }
    private BoundedCpuSolveService.CancellationToken token(boolean cancelled) {
        return new BoundedCpuSolveService.CancellationToken(){
            public void throwIfCancellationRequested(){if(cancelled)throw new CancellationException("test cancellation");}
        };
    }
    /** Nitrogen from a generator into a vessel: a slice of several steps. */
    private static PassiveNetwork flowing(FluidThermodynamics model) {
        return new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1,0,model.initialNitrogenCharge(1,350,150000,()->{}),PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2,0,model.initialNitrogenCharge(1,350,149000,()->{}))),List.of(new PassiveNetwork.Pipe(1,0,1,new PipeResistance.Geometry(100,.01,.000045,0))));
    }
    private static ProcessSolveJobs.FluidIslandCommand flowing(FluidThermodynamics model,long workLimit) {
        return new ProcessSolveJobs.FluidIslandCommand(model,flowing(model),20,new PassiveIntervalSolver.Settings(.25,1,1024),IslandCoordinator.Settings.DEFAULT_JOB_LIMIT_NANOS,new RetainedSolver(),
                java.util.Map.of(),java.util.Map.of(),com.wormzjl.icheme.science.reaction.TagPlan.EMPTY,com.wormzjl.icheme.science.combustion.Decoke.Requests.NONE,workLimit);
    }
    /** A job ends after its work, not after a time: on a fast and on a slow clock it stops at the same step, pass and count. */
    @Test void aJobIsCutOffAtTheSameWorkOnEveryRun() {
        var model=FluidTestSupport.networkModel();long before=SolveWork.now();
        var whole=(ProcessSolveJobs.FluidIslandSolveResult)flowing(model,SolveWork.DEFAULT_JOB_WORK_LIMIT).solve(token(false),()->0);
        assertEquals("FULL",whole.detail());long all=SolveWork.now()-before,limit=all*3/4;assertTrue(limit>0,"the whole job counts work");
        String[] line=new String[2];long[] work=new long[2];double[] elapsed=new double[2];
        for(int run=0;run<2;run++) {
            var command=flowing(model,limit);var clock=new AtomicLong();long tick=run==0?1:1_000_000;before=SolveWork.now();
            var cut=(ProcessSolveJobs.FluidIslandSolveResult)command.solve(token(false),()->clock.getAndAdd(tick));
            assertEquals(ProcessSolveJobs.WORK_LIMIT,cut.detail());assertTrue(cut.candidate().isEmpty());
            work[run]=SolveWork.now()-before;var tally=command.retained().tally();line[run]=tally.line();elapsed[run]=tally.elapsed();
        }
        assertEquals(work[0],work[1]);assertEquals(line[0],line[1]);assertEquals(elapsed[0],elapsed[1]);
        assertTrue(work[0]>=limit&&work[0]<all,"cut at "+work[0]+" of "+all+", limit "+limit);
        assertTrue(elapsed[0]>0&&elapsed[0]<20,"what the job had passed: "+elapsed[0]+" s");
    }
    /** Past the 45 s that ended a job before, one under its work limit runs on; only the stall guard ends it by the clock. */
    @Test void theClockEndsOnlyAStalledJob() {
        var model=FluidTestSupport.networkModel();
        for(long seconds:new long[]{46,299,300}) {
            var clock=new AtomicLong();
            var result=(ProcessSolveJobs.FluidIslandSolveResult)flowing(model,SolveWork.DEFAULT_JOB_WORK_LIMIT).solve(token(false),()->clock.getAndSet(seconds*1_000_000_000L));
            assertEquals(seconds<300?"FULL":ProcessSolveJobs.WALL_DEADLINE,result.detail(),seconds+" s");
        }
    }
    @Test void localWorkerDeadlineReturnsAHeldCandidateWithoutAdvancingTheSnapshot() {
        var command=command();var time=new AtomicLong();
        var result=assertInstanceOf(ProcessSolveJobs.FluidIslandSolveResult.class,command.solve(token(false),()->time.getAndAdd(100)));
        assertTrue(result.candidate().isEmpty());assertTrue(result.detail().contains("wall deadline"));assertEquals(1,command.snapshot().reservoirs().getFirst().state().volume(),1e-12);
    }
    @Test void cancellationPropagatesAndSuccessfulIdleIntervalsRemainImmutable() {
        var command=command();assertThrows(CancellationException.class,()->command.solve(token(true),()->0));
        var result=assertInstanceOf(ProcessSolveJobs.FluidIslandSolveResult.class,command.solve(token(false),()->0));
        assertEquals(5,result.candidate().orElseThrow().advancedSeconds());assertEquals(command.snapshot(),result.candidate().orElseThrow().graph());
    }
}
