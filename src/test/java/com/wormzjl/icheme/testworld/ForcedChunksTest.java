package com.wormzjl.icheme.testworld;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The test world's ledger of forced chunks: a chunk two owners hold is let go only when the second lets go, in either order. */
final class ForcedChunksTest {
    private static final long SHARED = 7L, START_ONLY = 3L, YARD_ONLY = 11L;

    private static ForcedChunks.Ledger claimed() {
        var ledger = new ForcedChunks.Ledger();
        assertTrue(ledger.claim("start", START_ONLY));
        assertTrue(ledger.claim("start", SHARED));
        assertFalse(ledger.claim("yard", SHARED), "the shared chunk was already held");
        assertTrue(ledger.claim("yard", YARD_ONLY));
        return ledger;
    }

    @Test
    void theStartEndsFirstAndTheSharedChunkStaysForTheYard() {
        var ledger = claimed();
        assertEquals(List.of(START_ONLY), ledger.release("start"));
        assertTrue(ledger.owned(SHARED));
        assertEquals(List.of(SHARED, YARD_ONLY), ledger.release("yard"));
        assertFalse(ledger.owned(SHARED));
    }

    @Test
    void theYardEndsFirstAndTheSharedChunkStaysForTheStart() {
        var ledger = claimed();
        assertEquals(List.of(YARD_ONLY), ledger.release("yard"));
        assertTrue(ledger.owned(SHARED));
        assertEquals(List.of(START_ONLY, SHARED), ledger.release("start"));
        assertFalse(ledger.owned(SHARED));
    }

    @Test
    void aSecondReleaseAndAnOwnerThatNeverClaimedLetNothingGo() {
        var ledger = claimed();
        assertEquals(List.of(), ledger.release("nobody"));
        ledger.release("yard");
        assertEquals(List.of(), ledger.release("yard"));
        assertTrue(ledger.owned(SHARED));
    }
}
