package com.wormzjl.icheme.client.gui.control;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * What the client keeps for Open page and Back to console (batch 2026-12-01-control-system, brief 14, 6.3): a console's view by
 * panel id, at most eight; the console to return to, kept while the pages it leads to follow each other.
 */
class ConsoleViewsTest {
    @AfterEach
    void clear() {
        ConsoleViews.clear();
        ConsoleReturn.forget();
    }

    @Test
    void nineConsolesKeepEightTheOldestUsedDropped() {
        var ids = new ArrayList<UUID>();
        for (int i = 0; i < 9; i++) ids.add(UUID.randomUUID());
        for (int i = 0; i < 8; i++) ConsoleViews.keep(ids.get(i), new ConsoleViews.Kept("FLOWSHEET", 1, i, 0, null));
        // The first console opened again: the second is now the oldest used.
        assertNotNull(ConsoleViews.kept(ids.get(0)));
        ConsoleViews.keep(ids.get(8), new ConsoleViews.Kept("TAGS", 2, 0, 0, new PlantOverlay.Pick("equipment", "7", "")));
        assertEquals(ConsoleViews.MAX, ConsoleViews.size());
        assertNull(ConsoleViews.kept(ids.get(1)), "the oldest used is dropped");
        assertNotNull(ConsoleViews.kept(ids.get(0)));
        assertEquals("7", ConsoleViews.kept(ids.get(8)).pick().key());
    }

    @Test
    void theConsoleToReturnToHoldsWhileItsPagesFollowAndDropsOnAnyOther() {
        ConsoleReturn.Keeps page = () -> true;
        ConsoleReturn.Keeps other = () -> false;
        var at = new BlockPos(3, 64, 3);
        ConsoleReturn.remember(at, UUID.randomUUID());
        ConsoleReturn.follow(page);
        for (int i = 0; i < ConsoleReturn.GRACE; i++) ConsoleReturn.follow(null);
        assertEquals(at, ConsoleReturn.console(), "a menu change under way keeps it");
        ConsoleReturn.follow(page);
        ConsoleReturn.follow(other);
        assertNull(ConsoleReturn.console(), "another screen drops it");
        ConsoleReturn.remember(at, UUID.randomUUID());
        for (int i = 0; i <= ConsoleReturn.GRACE; i++) ConsoleReturn.follow(null);
        assertNull(ConsoleReturn.console(), "no screen for longer than a menu change drops it");
        ConsoleReturn.remember(at, UUID.randomUUID());
        ConsoleReturn.follow("a screen of another mod");
        assertNull(ConsoleReturn.console());
    }

    @Test
    void aDatasheetsCloseReturnsToTheHeldConsoleAndOnlyThen() {
        var sent = new ArrayList<BlockPos>();
        assertFalse(ConsoleReturn.closeTo(sent::add), "no console held: the datasheet just closes");
        assertTrue(sent.isEmpty());
        var at = new BlockPos(3, 64, 3);
        ConsoleReturn.remember(at, UUID.randomUUID());
        ConsoleReturn.Keeps datasheet = () -> true;
        ConsoleReturn.follow(datasheet);
        assertTrue(ConsoleReturn.closeTo(sent::add), "a console held: its close sends Back");
        assertEquals(java.util.List.of(at), sent);
    }
}
