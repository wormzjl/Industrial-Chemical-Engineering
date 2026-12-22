package com.wormzjl.icheme.science.flowsheet;

import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.catalyst.Regeneration;
import com.wormzjl.icheme.science.catalyst.Wear;
import com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The Catalyst life page's plugged hour (batch 2026-12-11-catalyst-trickle-bed, S2.4): a zone is spent where, and only where,
 * {@link Regeneration#plugged} says so (the merged rule: plugged in service, spent only after a burn), at the first step it does; the life reads that rule and no other (not the open pore
 * volume of {@code BedLife.Row.zoneSpent}).
 */
class TrickleBedLifeTest {
    private static final com.wormzjl.icheme.science.catalyst.CatalystCatalog CATALOG = MaterialCatalog.bundled().catalysts();

    @Test void aZoneEndsAtTheFirstStepRegenerationCallsItPlugged() {
        var pellet = Pellet.of(CATALOG.designs().get(TrickleBedUnit.REFERENCE_CATALYST).design(), CATALOG);
        // Every pore filled with the metals' sulfides (WearTest's state): no open pore volume.
        double metalHeld = pellet.poreVolume() / Wear.SULFIDE_VOLUME;
        var full = new CatalystState(0, metalHeld / 4, metalHeld * 3 / 4, 0, 0, 0, 1, 1000);
        var fresh = CatalystState.fresh(1);
        assertTrue(Regeneration.plugged(pellet, full, 0), "the full pellet is plugged by the catalyst's own rule");
        assertFalse(Regeneration.plugged(pellet, fresh, 0), "a fresh pellet is not");
        double[] spent = {Double.NaN, Double.NaN};
        var pellets = List.of(pellet, pellet);
        TrickleBedUnit.pluggedAt(500, pellets, List.of(fresh, full), 0, spent);
        assertTrue(Double.isNaN(spent[0]), "the fresh zone stays unspent");
        assertEquals(500, spent[1], "the full zone spent at this step's hours");
        TrickleBedUnit.pluggedAt(1000, pellets, List.of(full, full), 0, spent);
        assertEquals(1000, spent[0], "the first zone spent at the step that first fills it");
        assertEquals(500, spent[1], "a zone's spent hour is its first");
    }

    @Test void theLifeReadsRegenerationsRuleAndNoOther() throws IOException {
        String source = Files.readString(Path.of("src/main/java/com/wormzjl/icheme/science/flowsheet/unit/TrickleBedUnit.java"));
        int life = source.indexOf("public static Life life("), end = source.indexOf("public static void pluggedAt(");
        assertTrue(life > 0 && end > life, "the life and its spent rule stand in TrickleBedUnit");
        String body = source.substring(life, end);
        assertTrue(body.contains("pluggedAt("), "the life marks its zones through pluggedAt");
        assertFalse(body.contains("zoneSpent") || body.contains("Wear.open"), "and through no other rule");
        String rule = source.substring(end, Math.min(source.length(), end + 400));
        assertTrue(rule.contains("Regeneration.plugged("), "pluggedAt asks Regeneration.plugged");
    }
}
