package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.diagnostics.SolveWork;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;

/**
 * A job's counted work is its own, whatever its thread solved before it ({@link SolveWork}): the job limit cuts off the same step on every
 * run only then. Work whose result is kept for a later reader is done under {@link SolveWork#hold}; a place that keeps a result without it
 * counts in the solve that comes first and not in the next one, and the two counts here differ.
 */
class SolveWorkOrderTest {
    private static final List<String> CASES=List.of("tee-at-a-tank","header-outlet-asks-less","rich-solvent-drum","first-fill-of-nothing");

    /** Each case read once and solved twice, in one order and then in the other, by a new solver each time: what the first solve left on the case's own states and in the process stands for the second. */
    @Test void theWorkOfACaseDoesNotDependOnWhatRanBeforeIt() throws Exception {
        var jobs=new ArrayList<SolverJobText.Job>();
        for(var name:CASES)try(var in=Objects.requireNonNull(getClass().getResourceAsStream("/fluid/jobs/"+name+".json"),name)){
            jobs.add(SolverJobText.read(new String(in.readAllBytes(),StandardCharsets.UTF_8),FluidTestSupport.networkModel()));
        }
        long[] first=new long[jobs.size()],second=new long[jobs.size()];
        for(int i=0;i<first.length;i++)first[i]=work(jobs.get(i));
        for(int i=second.length-1;i>=0;i--)second[i]=work(jobs.get(i));
        for(int i=0;i<first.length;i++)System.out.println("SOLVE_WORK "+CASES.get(i)+" "+first[i]+" "+second[i]);
        for(long work:first)assertTrue(work>0,"the solve is counted on its own thread");
        assertArrayEquals(first,second,"the work of "+CASES);
    }

    private static long work(SolverJobText.Job job) {
        var solver=new RetainedSolver();solver.committed(job.committed());long before=SolveWork.now();
        var result=solver.solve(job.model(),job.network(),job.seconds(),job.settings(),()->{});
        assertEquals(job.seconds(),result.advancedSeconds(),1e-9*job.seconds(),"the whole interval");
        return SolveWork.now()-before;
    }
}
