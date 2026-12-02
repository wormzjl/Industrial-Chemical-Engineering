package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * One acknowledged state an alarm (batch 2026-12-01-control-system, brief 15, section 7.5): the book's four rules, a level that
 * rises past the one acknowledged, an alarm not read this cadence, and the ids.
 */
class AlarmBookTest {
    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2);

    @Test
    void anAlarmIsAcknowledgedAtItsLevelOrBelow() {
        var book = new AlarmBook();
        assertFalse(book.acknowledged(A, 1));
        book.acknowledge(A, 1);
        assertTrue(book.acknowledged(A, 1));
        assertFalse(book.acknowledged(A, 2), "a gas alarm acknowledged at 1 that reads 2 announces itself again");
        book.acknowledge(A, 2);
        assertTrue(book.acknowledged(A, 1) && book.acknowledged(A, 2));
        assertFalse(book.acknowledged(B, 1));
        assertThrows(IllegalArgumentException.class, () -> book.acknowledge(B, 0), "a clear alarm is not acknowledged");
    }

    @Test
    void theSettleDropsAClearAlarmLowersALevelAndDropsOneGone() {
        var book = new AlarmBook();
        book.acknowledge(A, 2);
        book.acknowledge(B, 1);
        // A read at 1: held at 1 from now on; B read clear: dropped.
        book.settle(Map.of(A, 1, B, 0), id -> true);
        assertTrue(book.acknowledged(A, 1));
        assertFalse(book.acknowledged(A, 2), "lowered to the level read");
        assertFalse(book.acknowledged(B, 1), "a clear alarm leaves the book");
        // Its input gone: it leaves too.
        book.settle(Map.of(), id -> !id.equals(A));
        assertEquals(0, book.size());
    }

    @Test
    void anAlarmNotReadThisCadenceStaysAcknowledged() {
        var book = new AlarmBook();
        book.acknowledge(A, 1);
        // No console open and no beacon on A's bus: nobody read it, it has not cleared.
        book.settle(Map.of(B, 0), Set.of(A, B)::contains);
        assertTrue(book.acknowledged(A, 1));
        // Read raised again at a later cadence: still acknowledged.
        book.settle(Map.of(A, 1), Set.of(A, B)::contains);
        assertTrue(book.acknowledged(A, 1));
    }

    @Test
    void theLevelsAndTheIds() {
        assertEquals(0, AlarmBook.level(.49, false));
        assertEquals(1, AlarmBook.level(1, false));
        assertEquals(1, AlarmBook.level(2, false), "only a gas alarm has a second level");
        assertEquals(1, AlarmBook.level(1, true));
        assertEquals(2, AlarmBook.level(2, true));
        assertEquals(0, AlarmBook.level(Double.NaN, true));
        var panel = new UUID(5, 5);
        assertEquals(AlarmBook.programAlarm(panel, "hi"), AlarmBook.programAlarm(panel, "hi"), "the same id every cadence and every load");
        assertNotEquals(AlarmBook.programAlarm(panel, "hi"), AlarmBook.programAlarm(panel, "lo"));
        assertNotEquals(AlarmBook.programAlarm(panel, "hi"), AlarmBook.programAlarm(new UUID(5, 6), "hi"));
    }
}
