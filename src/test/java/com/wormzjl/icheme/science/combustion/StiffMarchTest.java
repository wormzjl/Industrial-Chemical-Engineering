package com.wormzjl.icheme.science.combustion;

import com.wormzjl.icheme.science.math.StiffMarch;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.science.combustion.Cases.*;
import static org.junit.jupiter.api.Assertions.*;

/** The march always ends (CK-1b): within its step budget, on a field of no number, on a solve that is never a solution, and on an empty feed. */
class StiffMarchTest {
    /** The most field calls a march can make: every step tried, three implicit solves, each of its rounds the residual and one difference per entry. */
    private static long callBound(int m) { return (long) StiffMarch.STEPS * 3 * StiffMarch.ROUNDS * (m + 1); }

    @Test void aFieldOfNoNumberEndsIncompleteAtItsStart() {
        long[] calls = {0};
        double[] y0 = {1, 2};
        var o = StiffMarch.march((y, out) -> { calls[0]++; java.util.Arrays.fill(out, Double.NaN); }, y0, 1, 1e-6, 1, null);
        print("CK1B_NAN: %d steps tried, %d forced, %d rejected, %d field calls (bound %d), complete %s", o.steps(), o.forced(), o.rejected(), calls[0], callBound(2), o.complete());
        assertFalse(o.complete());
        assertArrayEquals(y0, o.y());
        assertTrue(o.steps() <= StiffMarch.STEPS);
        assertTrue(calls[0] <= callBound(2), calls[0] + " field calls");
    }

    @Test void aDecayIsExactAndUnforced() {
        var o = StiffMarch.march((y, out) -> out[0] = -y[0], new double[] {1}, 1, 1e-6, 1, null);
        print("CK1B_DECAY: y %.9f against %.9f, %d steps tried, %d rejected", o.y()[0], Math.exp(-1), o.steps(), o.rejected());
        assertTrue(o.complete());
        assertEquals(Math.exp(-1), o.y()[0], 1e-5);
        assertEquals(0, o.forced());
    }

    @Test void aSolveThatIsNeverASolutionEndsWithinTheBudgetAndKeepsTheAmountsAtOrAboveZero() {
        var o = StiffMarch.march((y, out) -> out[0] = -1, new double[] {0}, 1, 1e-6, 1, null);
        print("CK1B_NEVER: %d steps tried, %d forced, %d rejected, complete %s, y %s", o.steps(), o.forced(), o.rejected(), o.complete(), o.y()[0]);
        assertTrue(!o.complete() || o.forced() > 0);
        assertTrue(o.steps() <= StiffMarch.STEPS);
        assertTrue(o.y()[0] >= 0);
    }

    @Test void aFeedOfNoGasIsRefused() {
        var empty = feed(Map.of(), List.of(), 1000);
        var plug = assertThrows(IllegalArgumentException.class, () -> Plug.run(MECHANISM, empty, 1e5, 1, 0, Energy.adiabatic(), 1e-4));
        var zone = assertThrows(IllegalArgumentException.class, () -> Stirred.run(MECHANISM, empty, 1e5, 1, 0, Energy.adiabatic(), Stirred.Start.FEED));
        assertEquals("feed: no gas", plug.getMessage());
        assertEquals("feed: no gas", zone.getMessage());
    }
}
