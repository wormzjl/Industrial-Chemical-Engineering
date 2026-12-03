package com.wormzjl.icheme.client.gui.tutorial.cards;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The card "control_loop" (batch 2026-12-01-control-system, brief 19): in Auto the level loop's steady state, the outlet passing
 * the feed with the level at its set point, wherever the slider stands; in Hand the outlet stays at 6 kg/s and the level drifts
 * with the imbalance, clamped to 0 and 100 %. Its lines are in English.
 */
class ControlLoopTest {
    @Test
    void inAutoTheOutletPassesTheFeedAndTheLevelHolds() {
        var card = new ControlLoop();
        assertEquals(Card.Control.SLIDER, card.control());
        for (double control : new double[]{0, .5, 1}) {
            double feed = ControlLoop.feed(control);
            assertEquals(feed, ControlLoop.outlet(0, feed), 1e-12, "outlet equals feed at " + control);
            for (double phase : new double[]{0, 3, 7.9}) assertEquals(50, ControlLoop.level(0, feed, phase), 1e-12, "the level at its set point");
            assertNull(ControlLoop.way(0, feed));
        }
        assertEquals(2, ControlLoop.feed(0), 1e-12);
        assertEquals(10, ControlLoop.feed(1), 1e-12);
        assertFalse(card.done(.5, Set.of()));
        assertTrue(card.done(1, Set.of()), "the slider at its end");
    }

    @Test
    void inHandTheLevelDriftsAndIsClamped() {
        assertEquals(6, ControlLoop.outlet(1, 10), 1e-12);
        assertEquals(50 + 4 * 6 * 1, ControlLoop.level(1, 10, 1), 1e-9, "4 kg/s too much: 24 % a second");
        assertEquals(100, ControlLoop.level(1, 10, 7.9), 1e-12, "full");
        assertEquals(0, ControlLoop.level(1, 2, 7.9), 1e-12, "empty");
        assertEquals(50, ControlLoop.level(1, 10, 8), 1e-12, "the cycle starts again");
        assertEquals(50, ControlLoop.level(1, 6, 5), 1e-12, "in balance");
        assertEquals("rising", ControlLoop.way(1, 10));
        assertEquals("falling", ControlLoop.way(1, 2));
        assertEquals("steady", ControlLoop.way(1, 6));
        for (double phase = 0; phase < 16; phase += .25)
            for (double control : new double[]{0, .25, .5, .75, 1}) {
                double level = ControlLoop.level(1, ControlLoop.feed(control), phase);
                assertTrue(level >= 0 && level <= 100, "clamped: " + level);
            }
    }

    @Test
    void everyLineIsInEnglish() throws Exception {
        var lang = ControlCaseTest.english();
        var card = new ControlLoop();
        assertTrue(lang.containsKey(card.captionKey()));
        assertTrue(lang.containsKey(card.controlKey()));
        for (var key : card.options()) assertTrue(lang.containsKey(key), key);
        for (var key : card.textKeys()) assertTrue(lang.containsKey(key), key);
    }
}
