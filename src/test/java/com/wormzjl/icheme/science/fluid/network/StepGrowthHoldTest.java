package com.wormzjl.icheme.science.fluid.network;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Batch 2026-11-23-drum-island-hold (H1): {@link PassiveIntervalSolver.GrowthHold}, the interval controller's record of
 * the step sizes a failed solve refused. The cases walk the controller's own arithmetic ({@link PassiveIntervalSolver#afterRefusal}
 * on a refusal, double on an accepted step of small state change) over the step sequences the owner's island showed.
 */
class StepGrowthHoldTest {
    /** The attempts of one interval of {@code duration} s started at {@code start} s: each step and whether it passed. */
    private static List<String> attempts(double duration,double start,double maximum,BiPredicate<Double,Double> fails) {
        var hold=new PassiveIntervalSolver.GrowthHold();var out=new ArrayList<String>();double elapsed=0,h=start;int inARow=0;
        for(int attempt=0;attempt<400&&elapsed<duration;attempt++) {
            double step=Math.min(h,duration-elapsed);
            if(fails.test(step,elapsed)){out.add(step+" refused");hold.refused(step);h=PassiveIntervalSolver.afterRefusal(step,elapsed==0,++inARow);continue;}
            out.add(step+" ok");elapsed+=step;inARow=0;
            h=Math.min(Math.min(maximum,Math.max(h,step)*2),hold.cap(step));
        }
        assertEquals(duration,elapsed,1e-12,"the interval is covered");
        return out;
    }
    private static long refused(List<String> attempts){return attempts.stream().filter(a->a.endsWith("refused")).count();}

    /** The steady vent: 4 s fails at every start, 2 s converges. Before, 4 s was tried after every accepted step. */
    @Test void aSizeRefusedAgainIsHeldBeforeItIsTriedAgain() {
        var attempts=attempts(20,4,20,(step,t)->step>=4);
        assertEquals(List.of("4.0 refused","2.0 ok","4.0 refused","2.0 ok","2.0 ok","2.0 ok","2.0 ok","2.0 ok","4.0 refused","2.0 ok","2.0 ok","2.0 ok","2.0 ok"),attempts);
        assertEquals(3,refused(attempts),"3 refusals where every accepted step had one: 10");
    }

    /** The hold doubles: over 200 s the size is tried after 1, 4, 8, 16, 32 and 64 accepted steps, and every 64 from there. */
    @Test void theHoldDoublesUpToItsMaximumAndAlwaysTriesAgain() {
        var attempts=attempts(400,4,20,(step,t)->step>=4);
        var gaps=new ArrayList<Integer>();int since=0;
        for(var a:attempts){if(a.endsWith("refused")){gaps.add(since);since=0;}else since++;}
        assertEquals(List.of(0,1,5,9,17,33,65,65),gaps.subList(0,8),"accepted steps between two refusals: the held ones and the one that grows");
    }

    /** The restart: every size down to 0.125 s fails at the interval's start only. The second refusal in a row quarters the step, so four sizes
     * are refused and not six. Nothing is refused twice, so the step grows after every accepted step. */
    @Test void aPassingEventHoldsNothing() {
        var attempts=attempts(20,4,20,(step,t)->t==0&&step>=.125);
        assertEquals(List.of("4.0 refused","2.0 refused","0.5 refused","0.125 refused",
                "0.03125 ok","0.0625 ok","0.125 ok","0.25 ok","0.5 ok","1.0 ok","2.0 ok","4.0 ok","8.0 ok","4.03125 ok"),attempts);
    }

    /** Within an interval, three sizes in a row that fail are halves: the last accepted step was near. */
    @Test void withinAnIntervalTheStepIsHalved() {
        var attempts=attempts(8,1,20,(step,t)->t>=1&&t<1.5&&step>=.5);
        assertEquals(List.of("1.0 ok","2.0 refused","1.0 refused","0.5 refused","0.25 ok"),attempts.subList(0,5));
    }

    /** The first sizes of an interval are given up early; one that comes after them has every pass a converged step was seen to need, 5 failed ones. */
    @Test void aShortStepIsNotGivenUpEarly() {
        assertEquals(3,PassiveStepSolver.failuresAllowed(true,0));
        for(int inARow=3;inARow<20;inARow++)assertTrue(PassiveStepSolver.failuresAllowed(true,inARow)>5);
        assertTrue(PassiveStepSolver.failuresAllowed(false,0)>5,"after an accepted step");
    }

    /** A smaller size refused once while the limit is held (2 s between t = 8 s and 9 s) leaves the limit standing: the
     * step comes back to 2 s at once and 4 s is tried after the hold, not after every step. */
    @Test void aSmallerSizeRefusedOnceLeavesTheLimit() {
        var attempts=attempts(20,4,20,(step,t)->step>=4||step>=2&&t>=8&&t<9);
        assertEquals(List.of("4.0 refused","2.0 ok","4.0 refused","2.0 ok","2.0 ok","2.0 ok","2.0 refused","1.0 ok","2.0 ok","4.0 refused",
                "2.0 ok","2.0 ok","2.0 ok","2.0 ok","1.0 ok"),attempts);
    }

    /** A size that passes again clears its record: the limit moved, and the next refusal is a first one. */
    @Test void aSizeThatPassesClearsItsRecord() {
        // 4 s fails until t = 6 s, then 8 s fails from t = 14 s.
        var attempts=attempts(40,4,20,(step,t)->t<6?step>=4:t>=14&&step>=8);
        assertEquals(List.of("4.0 refused","2.0 ok","4.0 refused","2.0 ok","2.0 ok","2.0 ok","2.0 ok","2.0 ok","4.0 ok","8.0 refused","4.0 ok","8.0 refused",
                "4.0 ok","4.0 ok","4.0 ok","4.0 ok","4.0 ok"),attempts);
    }
}
