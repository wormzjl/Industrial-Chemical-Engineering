package com.wormzjl.icheme.runtime.fluid;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A desalter's status (batch 2026-11-16-solute-reaction-system, WP6 P4, the owner's order NO FIELD > GASSING > NO WASH WATER >
 * RUNNING): one clause, its word first, its reason and remedy after it; NO WASH WATER only once the wash water is known.
 */
class DesalterStatusTest {
    static FluidView.Desalter d(boolean powered, boolean gas, Double wash) {
        return new FluidView.Desalter(powered, gas, wash, null, null, null);
    }

    @Test
    void theFirstFaultInTheOwnersOrderIsSaidAlone() {
        assertEquals(DesalterStatus.NO_FIELD, DesalterStatus.word(DesalterStatus.clause(d(false, true, 0.0))));
        assertEquals(DesalterStatus.GASSING, DesalterStatus.word(DesalterStatus.clause(d(true, true, 0.0))));
        assertEquals(DesalterStatus.NO_WASH_WATER, DesalterStatus.word(DesalterStatus.clause(d(true, false, 0.0))));
        assertEquals("", DesalterStatus.clause(d(true, false, .05)), "it runs: the base status stands");
        assertEquals("", DesalterStatus.clause(null));
        for (var c : new String[]{DesalterStatus.clause(d(false, false, .05)), DesalterStatus.clause(d(true, true, .05)), DesalterStatus.clause(d(true, false, 0.0))})
            assertTrue(c.matches("[A-Z ]+: [a-z].*; [a-z].*"), "word, reason; remedy: " + c);
        assertNull(DesalterStatus.word("RUNNING"));
    }

    @Test
    void noWashWaterIsSaidOnlyOnceTheShareIsKnownAndUnderTheFloor() {
        assertEquals("", DesalterStatus.clause(d(true, false, null)), "a null share is not said");
        assertEquals(DesalterStatus.NO_WASH_WATER, DesalterStatus.word(DesalterStatus.clause(d(true, false, .0049))));
        assertEquals("", DesalterStatus.clause(d(true, false, DesalterStatus.WASH_FLOOR)));
        assertEquals("", DesalterStatus.clause(d(true, false, .01)), "1 % wash water runs (35.8 % removed)");
    }

    @Test
    void theRecordHoldsSharesAndSaltsInRangeAndItsFieldIsPowerWithoutGas() {
        assertTrue(new FluidView.Desalter(true, false, .05, 45.7, 7.6, .834).field());
        assertFalse(d(false, false, null).field());
        assertFalse(d(true, true, null).field());
        assertThrows(IllegalArgumentException.class, () -> new FluidView.Desalter(true, false, -.05, null, null, null));
        assertEquals(1.2, new FluidView.Desalter(true, false, 1.2, null, null, null).wash(), "more water than oil is a ratio above 1, shown as it is");
        assertThrows(IllegalArgumentException.class, () -> new FluidView.Desalter(true, false, null, null, null, -.1));
        assertThrows(IllegalArgumentException.class, () -> new FluidView.Desalter(true, false, null, -1.0, null, null));
        assertThrows(IllegalArgumentException.class, () -> new FluidView.Desalter(true, false, null, null, Double.NaN, null));
        var tank = new FluidView.Tank(2, false, 0, 0, 4.0, 101325.0, 120000.0);
        assertNull(tank.desalter());
        var desalter = d(true, false, .05);
        assertEquals(desalter, tank.withDesalter(desalter).desalter());
        assertEquals(tank, tank.withDesalter(desalter).withDesalter(null));
    }
}
