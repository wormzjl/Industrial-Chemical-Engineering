package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PortPlan;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * A certified island's replay stops at its ports' {@link IslandCoordinator.Ports#replayThrough} (steam generation batch,
 * WP7, the main thread's decision D A): a cooling tower's port island books nothing past a cycle that has not run, however
 * far online time, a save's read or its own horizon would carry it, and it replays on once the cycle has run.
 */
final class ReplayThroughTest extends CertifyingRig.Islands {
    /** A unit's ports with a pending cycle at {@code cycle[0]}: slices and replays end there and none starts past it. */
    private static final class Unit implements IslandCoordinator.Ports {
        final long[] cycle={Long.MAX_VALUE};long latest=Long.MIN_VALUE,bookings;
        public boolean ready(long island,PassiveNetwork graph,long start){return start<cycle[0];}
        public Map<Long,PortPlan> plans(long island,PassiveNetwork graph,com.wormzjl.icheme.runtime.fluid.IslandClock.Slice slice){return Map.of();}
        public void booked(long island,PassiveNetwork graph,long start,long end,PassiveIntervalSolver.Result result){latest=Math.max(latest,end);bookings++;}
        @Override public long inputThrough(long island,PassiveNetwork graph,long committed){return cycle[0];}
        @Override public long replayThrough(long island,PassiveNetwork graph,long committed){return cycle[0];}
    }

    @Test @org.junit.jupiter.api.Timeout(120) void aCertifiedIslandBooksNothingPastACycleThatHasNotRunAndReplaysOnceItHas() {
        var rig=rig(CertificatePolicy.defaults());var unit=new Unit();
        rig.coordinator.ports(unit);
        rig.register(1,generatorToVoid(1,0));
        long certified=rig.certifiedAt(1,4000);
        assertTrue(certified>0,"the through-flow certifies: "+rig.coordinator.certificationRefusal(1));
        long committed=rig.stored(1).clock().committedTick();
        // The unit's next cycle, 50 ticks on; another of its port islands is behind, so the cycle waits while time runs on.
        long cycle=committed+50;unit.cycle[0]=cycle;rig.coordinator.reconsiderShaftInput(1);
        // Online time, the due deadlines and a save's read would each carry a replay past the tick; none does, and none spins.
        // (A stalled replay whose horizon deadline stayed due would spin here: the deadline waits behind the cap.)
        rig.run(500);rig.read(1);rig.checkpoint();
        assertTrue(rig.coordinator.certified(1),"still certified: "+rig.stored(1).status());
        assertEquals(cycle,rig.stored(1).clock().committedTick(),"the replay stands at the pending cycle");
        assertEquals(cycle,unit.latest,"no booking ends past the pending cycle");
        // The cycle runs: the unit re-weighs the island, and its replay reaches the next one.
        long next=cycle+100;unit.cycle[0]=next;rig.coordinator.reconsiderShaftInput(1);
        long before=unit.bookings;
        rig.tick();rig.read(1);
        assertTrue(rig.coordinator.certified(1),"the certificate stands across the cycle");
        assertEquals(next,rig.stored(1).clock().committedTick(),"the replay reaches the next cycle and stops there");
        assertEquals(next,unit.latest,"its booking ends there");
        assertTrue(unit.bookings>before,"the replay booked the span");
    }
}
