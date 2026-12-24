package com.wormzjl.icheme.runtime.control;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** A column's level loop on from the build (batch 2026-12-23-test-world-hydroprocessing, start review 2a): it waits for its drum without feed data. */
class ColumnFeedLawTest {
    private static final double MOLAR = .16, CADENCE = 20, IN = 22.09, SET = 8500, DESIGN = 27.3 / MOLAR;

    @Test
    void noFlowNeedsNoFeedData() {
        assertEquals(0, HoldLaws.columnFeed(0, Double.NaN, moles -> Double.NaN).out().value(), 0, "no feed data and no cycle yet");
        assertEquals(3, HoldLaws.columnFeed(0, Double.NaN, moles -> 3 + moles).out().value(), 0, "a cycle's own plan for no flow, its account's rest");
        assertTrue(HoldLaws.columnFeed(1, Double.NaN, moles -> moles).refused(), "a flow has no moles without them");
        assertTrue(HoldLaws.columnFeed(1, MOLAR, moles -> Double.NaN).refused());
        assertEquals(1 / MOLAR, HoldLaws.columnFeed(1, MOLAR, moles -> moles).out().value(), 0);
    }

    /** An empty drum fills at 22.09 kg/s with the column started: the column takes nothing until the drum is within a cadence of its set, then the drum's inflow. */
    @Test
    void aColumnTakesNoFeedBeforeItsDrumIsAtItsSet() {
        double drum = 0, before = Double.NaN, passed = 0, opened = Double.NaN;
        for (int k = 0; k < 60; k++) {
            double asked = InventoryControl.target(drum, SET, passed, before, Double.isNaN(before) ? 0 : CADENCE, InventoryControl.horizon(CADENCE, Double.isNaN(before) ? 0 : CADENCE, CADENCE), true);
            var plan = HoldLaws.columnFeed(asked, Double.isNaN(opened) && !(asked > 0) ? Double.NaN : MOLAR, moles -> Math.min(DESIGN, moles));
            assertFalse(plan.refused(), "at interval " + k);
            passed = plan.out().value() * MOLAR;
            if (passed > 0 && Double.isNaN(opened)) opened = drum;
            before = drum;
            drum += (IN - passed) * CADENCE;
        }
        assertEquals(SET, opened, 2 * IN * CADENCE, "opens near the set");
        assertEquals(SET, drum, 1e-3 * SET);
        assertEquals(IN, passed, 1e-3 * IN);
    }
}
