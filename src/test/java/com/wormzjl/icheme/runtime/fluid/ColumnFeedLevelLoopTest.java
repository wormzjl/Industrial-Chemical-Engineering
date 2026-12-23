package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.control.InventoryControl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A level loop whose output is a column's feed (batch 2026-12-23-test-world-hydroprocessing, fault 14): the plan that makes
 * the feed valve pass what the loop asks ({@link ColumnOperation#inletPlan}), and the loop closed on a drum by mass. The
 * numbers are U-300's: 22.09 kg/s of oil through D-302 to T-301, a cadence of 20 s of process, 8,500 kg in the drum.
 */
class ColumnFeedLevelLoopTest {
    private static final double CADENCE = 20, AIM = ColumnOperation.INLET_AIM_CYCLES * CADENCE, MOLAR = .16, FEED = 22.09 / MOLAR,
            DESIGN = 27.3 / MOLAR, SET = 8500;

    /** On an empty account, one at its aim, one at twice its aim and one far over it: the valve passes what was asked. */
    @ParameterizedTest(name = "account at {0} of its aim")
    @ValueSource(doubles = {0, 1, 2, 10})
    void theValvePassesWhatTheLoopAsks(double fill) {
        double held = fill * FEED * AIM;
        for (double asked : new double[] {.1 * FEED, FEED, 1.3 * FEED}) {
            double plan = ColumnOperation.inletPlan(asked, held, AIM);
            assertEquals(asked * MOLAR, ColumnOperation.inletTarget(new ColumnOperation.Level(0, held, plan, MOLAR), AIM, DESIGN), 1e-9);
            assertEquals(plan, ColumnOperation.inletPlan(ColumnOperation.inletTarget(new ColumnOperation.Level(0, held, plan, MOLAR), AIM, DESIGN) / MOLAR, held, AIM), 1e-9);
        }
        assertEquals(0, ColumnOperation.inletTarget(new ColumnOperation.Level(0, held, ColumnOperation.inletPlan(0, held, AIM), MOLAR), AIM, DESIGN),
                "asked nothing, the valve passes nothing");
        assertTrue(ColumnOperation.inletPlan(-1, held, AIM) >= 0, "no negative plan");
    }

    /**
     * The drum's oil is cold and the valve's is hot and in part gas, lighter the less flows. The feed to the drum steps up by a
     * tenth. The decision follows the drum's commit and the column's cycle follows the decision, as the engine runs them. The
     * loop holds the drum at its set and the valve at the new feed. (With the plan taken as the valve's flow, or the balance on
     * the valve's volumes, U-300's valve swung between 16.5 and 26.8 kg/s; HYDROPROCESSING_REVIEW.md.)
     */
    @Test
    void theDrumSettlesWithoutASwing() {
        double drum = SET, before = SET, account = FEED * AIM, plan = FEED, peak = 0, step = 1.1 * FEED * MOLAR;
        for (int k = 0; k < 60; k++) {
            // The cycle takes its feed; the valve then passes what the account's level and the plan give, to the next cycle.
            account -= Math.min(account, plan * CADENCE);
            double level = account, passed = ColumnOperation.inletTarget(new ColumnOperation.Level(0, level, plan, MOLAR), AIM, DESIGN);
            drum += (step - passed) * CADENCE;
            account += passed / MOLAR * CADENCE;
            peak = Math.max(peak, Math.abs(drum - SET));
            double asked = InventoryControl.target(drum, SET, passed, before, CADENCE, InventoryControl.horizon(CADENCE, CADENCE, CADENCE), true);
            plan = Math.min(DESIGN, ColumnOperation.inletPlan(asked / MOLAR, level, AIM));
            before = drum;
            // The account follows its aim to the new feed over some twelve cycles; the drum leans on it by a few kilograms.
            double drift = k < 5 ? Double.POSITIVE_INFINITY : k < 50 ? 1e-3 : 5e-5;
            assertEquals(SET, drum, drift * SET, "the drum at interval " + k);
            assertEquals(step, passed, 10 * drift * step, "the valve at interval " + k);
        }
        assertTrue(peak <= 1.001 * .1 * FEED * MOLAR * CADENCE, "the drum moved by " + peak + " kg, over one cadence of the step");
    }
}
