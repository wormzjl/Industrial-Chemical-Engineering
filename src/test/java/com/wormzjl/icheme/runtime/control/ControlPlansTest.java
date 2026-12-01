package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.wormzjl.icheme.science.fluid.network.FlowControl;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The plans kept by box (batch 2026-12-01-control-system, brief 4 step 3): a box scans when it is due, and the plans are the
 * union of every box's last writes. No world: the plans' commit reads none.
 */
class ControlPlansTest {
    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2);
    private static final FlowControl.ControlValve LAW = new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 2, new UUID(5, 1), 3);

    private static Map<ControlOutput, HandleWrite> valve(long host, double target) {
        return Map.of(ControlOutput.of(host, ControlOutput.Kind.VALVE_MASS_FLOW), new HandleWrite.Valve(LAW.withMassTarget(target)));
    }

    @Test
    void aScanOfOneBoxLeavesAnothersPlanAndTheChangedSetSaysOnlyTheMovedHosts() {
        var plans = new ControlPlans(null);
        plans.scanned(A, valve(10, 1));
        plans.scanned(B, valve(20, 2));
        assertEquals(Set.of(10L, 20L), plans.commit());
        plans.scanned(A, valve(10, 1.5));
        assertEquals(Set.of(10L), plans.commit(), "only box A's host moved");
        assertEquals(1.5, plans.valve(10).massTarget());
        assertEquals(2, plans.valve(20).massTarget(), "box B's plan stays");
        plans.scanned(A, valve(10, 1.5));
        assertEquals(Set.of(), plans.commit(), "the same write moves nothing");
    }

    @Test
    void aBoxThatNoLongerRunsLosesItsPlanAtTheCadence() {
        var plans = new ControlPlans(null);
        plans.scanned(A, valve(10, 1));
        plans.scanned(B, valve(20, 2));
        plans.commit();
        plans.retain(Set.of(B));
        assertEquals(Set.of(10L), plans.commit());
        assertNull(plans.valve(10));
        assertEquals(2, plans.valve(20).massTarget());
        plans.retain(Set.of());
        assertEquals(Set.of(20L), plans.commit());
        assertEquals(true, plans.isEmpty());
    }

    @Test
    void twoBoxesColumnFeedsGiveTheLowestAndWakeNothing() {
        var plans = new ControlPlans(null);
        plans.scanned(A, Map.of(ControlOutput.of(30, ControlOutput.Kind.COLUMN_FEED), new HandleWrite.Feed(5, 2)));
        plans.scanned(B, Map.of(ControlOutput.of(31, ControlOutput.Kind.COLUMN_FEED), new HandleWrite.Feed(5, 1)));
        assertEquals(Set.of(), plans.commit(), "a column's feed plan is read at its own cycle: no island wakes");
        assertEquals(1, plans.columnFeed(5));
        plans.scanned(B, Map.of());
        plans.commit();
        assertEquals(2, plans.columnFeed(5), "box A's feed stands once B plans none");
    }

    @Test
    void ofTwoBoxesWritingOneHandleTheLaterInIdOrderStands() {
        var plans = new ControlPlans(null);
        plans.scanned(B, valve(10, 2));
        plans.scanned(A, valve(10, 1));
        plans.commit();
        assertEquals(2, plans.valve(10).massTarget(), "B after A, as one map of every box's writes in id order");
    }
}
