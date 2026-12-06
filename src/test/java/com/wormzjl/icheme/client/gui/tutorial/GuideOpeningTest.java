package com.wormzjl.icheme.client.gui.tutorial;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Which ways into the guide complete its opening step. */
class GuideOpeningTest {
    @Test
    void aToursShowMeCompletesTheOpeningStep() {
        assertTrue(GuideScreen.showing(GuideScreen.OPENED, null).completesOpening());
    }

    @Test
    void anItemLookupLeavesTheOpeningStepAlone() {
        assertFalse(GuideScreen.lookup(null).completesOpening());
    }
}
