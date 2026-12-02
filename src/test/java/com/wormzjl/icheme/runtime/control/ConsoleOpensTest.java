package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * A console's Open page and Back (batch 2026-12-01-control-system, brief 14, 6.2 and 6.3): only what the cached sheet draws
 * opens, a part its member, an unloaded cell answers its line, and Back from too far opens nothing.
 */
class ConsoleOpensTest {
    @Test
    void aDrawnTileOpensItsHostAndATileNotOnTheSheetDoesNot() {
        var sheet = PlantReadingsTest.sheet();
        var pump = ConsoleOpens.target(sheet, "7", "", h -> false);
        assertNull(pump.refusal());
        assertEquals(7L, pump.device());
        assertEquals(ConsoleOpens.GONE, ConsoleOpens.target(sheet, "9,9,9", "", h -> false).refusal(), "not drawn: not opened");
        assertEquals(ConsoleOpens.GONE, ConsoleOpens.target(null, "7", "", h -> false).refusal(), "no sheet published yet");
    }

    @Test
    void aPartOpensItsMemberAndTheColumnTileHasNoPageHere() {
        var sheet = PlantReadingsTest.sheet();
        var member = ConsoleOpens.target(sheet, "1,2,3", "reflux_pump:0", h -> h == 10);
        assertNull(member.refusal());
        assertEquals(11L, member.device(), "the reflux pump's own page, not the column's assembly screen");
        assertEquals(31L, ConsoleOpens.target(sheet, "1,2,3", "distillate_valve:0", h -> h == 10).device());
        assertEquals(ConsoleOpens.GONE, ConsoleOpens.target(sheet, "1,2,3", "feed_valve:0", h -> h == 10).refusal(), "a part the sheet does not draw");
        assertEquals(ConsoleOpens.NO_PAGE, ConsoleOpens.target(sheet, "1,2,3", "", h -> h == 10).refusal(), "a column keeps the console's own page");
    }

    @Test
    void anUnloadedCellAnswersItsLineAndBackFromTooFarOpensNothing() {
        assertNull(ConsoleOpens.place(true, true));
        assertEquals(ConsoleOpens.UNLOADED, ConsoleOpens.place(true, false));
        assertEquals(ConsoleOpens.UNLOADED, ConsoleOpens.place(false, true), "another dimension");
        assertTrue(ConsoleOpens.back(true, true));
        assertFalse(ConsoleOpens.back(true, false), "too far for the console's own reach");
        assertFalse(ConsoleOpens.back(false, true), "its cell not loaded");
    }
}
