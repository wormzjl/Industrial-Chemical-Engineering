package com.wormzjl.icheme.runtime.fluid;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A desalter's status (batch 2026-11-16-solute-reaction-system, WP6 P4, the owner's order NO FIELD > NO WASH WATER > RUNNING): one clause, its word first, its reason and remedy after it; NO WASH WATER only once the wash water is known.
 */
class DesalterStatusTest {
    static FluidView.Desalter d(boolean powered, Double wash) {
        return new FluidView.Desalter(powered, wash, null, null, null);
    }

    @Test
    void theFirstFaultInTheOwnersOrderIsSaidAlone() {
        assertEquals(DesalterStatus.NO_FIELD, DesalterStatus.word(DesalterStatus.clause(d(false, 0.0))));
        assertEquals(DesalterStatus.NO_WASH_WATER, DesalterStatus.word(DesalterStatus.clause(d(true, 0.0))));
        assertEquals("", DesalterStatus.clause(d(true, .05)), "it runs: the base status stands");
        assertEquals("", DesalterStatus.clause(null));
        for (var c : new String[]{DesalterStatus.clause(d(false, .05)), DesalterStatus.clause(d(true, 0.0))})
            assertTrue(c.matches("[A-Z ]+: [a-z].*; [a-z].*"), "word, reason; remedy: " + c);
        assertNull(DesalterStatus.word("RUNNING"));
    }

    @Test
    void noWashWaterIsSaidOnlyOnceTheShareIsKnownAndUnderTheFloor() {
        assertEquals("", DesalterStatus.clause(d(true, null)), "a null share is not said");
        assertEquals(DesalterStatus.NO_WASH_WATER, DesalterStatus.word(DesalterStatus.clause(d(true, .0049))));
        assertEquals("", DesalterStatus.clause(d(true, DesalterStatus.WASH_FLOOR)));
        assertEquals("", DesalterStatus.clause(d(true, .01)), "1 % wash water runs (35.8 % removed)");
    }

    @Test
    void theRecordHoldsSharesAndSaltsInRange() {
        assertEquals(.834, new FluidView.Desalter(true, .05, 45.7, 7.6, .834).removed());
        assertThrows(IllegalArgumentException.class, () -> new FluidView.Desalter(true, -.05, null, null, null));
        assertEquals(1.2, new FluidView.Desalter(true, 1.2, null, null, null).wash(), "more water than oil is a ratio above 1, shown as it is");
        assertThrows(IllegalArgumentException.class, () -> new FluidView.Desalter(true, null, null, null, -.1));
        assertThrows(IllegalArgumentException.class, () -> new FluidView.Desalter(true, null, -1.0, null, null));
        assertThrows(IllegalArgumentException.class, () -> new FluidView.Desalter(true, null, null, Double.NaN, null));
        var tank = new FluidView.Tank(2, false, 0, 0, 4.0, 101325.0, 120000.0);
        assertNull(tank.desalter());
        var desalter = d(true, .05);
        assertEquals(desalter, tank.withDesalter(desalter).desalter());
        assertEquals(tank, tank.withDesalter(desalter).withDesalter(null));
    }
}
