package com.wormzjl.icheme.science.tutorial;

import com.wormzjl.icheme.science.tutorial.guide.BoilerCondition;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/** The steam chapter's running step: its matching rule (steam generation batch, WP10; criterion {@code boiler_state}). */
class BoilerConditionTest {
    private static final BoilerCondition RUNNING = new BoilerCondition(Optional.of(.02), Optional.of(true));

    @Test
    void aConditionLeftOutHolds() {
        var any = new BoilerCondition(Optional.empty(), Optional.empty());
        assertTrue(any.matches(null, 0, 0));
        assertTrue(any.matches(5e5, 10.2e5, 1));
    }

    @Test
    void theDrumWithinTwoPercentOfItsSetWithSteamLeaving() {
        assertTrue(RUNNING.matches(10.2e5, 10.2e5, .7));
        assertTrue(RUNNING.matches(10.0e5, 10.2e5, .7), "the floor at the delivery pressure: 2.0 % under a set 0.2 bar above it");
        assertTrue(RUNNING.matches(10.4e5, 10.2e5, .7), "1.96 % over");
        assertFalse(RUNNING.matches(10.45e5, 10.2e5, .7), "a shut header's peak, 2.5 % over");
        assertFalse(RUNNING.matches(9.9e5, 10.2e5, .7), "below the floor");
        assertFalse(RUNNING.matches(10.2e5, 10.2e5, 0), "no steam leaving: a header that takes none");
        assertFalse(RUNNING.matches(null, 10.2e5, .7), "no cycle yet");
        assertFalse(RUNNING.matches(10.2e5, 0, .7), "no set");
        assertFalse(RUNNING.matches(Double.NaN, 10.2e5, .7));
    }

    @Test
    void aBandOutsideItsRangeIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new BoilerCondition(Optional.of(0.0), Optional.empty()));
        assertThrows(IllegalArgumentException.class, () -> new BoilerCondition(Optional.of(1.0), Optional.empty()));
    }
}
