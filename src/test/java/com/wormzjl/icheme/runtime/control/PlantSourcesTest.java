package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.wormzjl.icheme.science.assembly.AssemblyReport;
import com.wormzjl.icheme.science.assembly.AssemblyReport.SlotReport;
import com.wormzjl.icheme.science.assembly.AssemblyReport.State;
import com.wormzjl.icheme.science.assembly.Blueprint;
import com.wormzjl.icheme.science.assembly.ColumnBlueprint;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * What a COMPLETE column's tile is made of (batch 2026-12-01-control-system, brief 13 section 7a), without a world: which slots
 * are fittings, the parts with a fitting's device and label, and a mover's state word.
 */
class PlantSourcesTest {
    /** A report: the tower at origin 100 and a receiver at 200 (units, in its members), a distillate valve at position 300 (a fitting). */
    static AssemblyReport report() {
        var slots = List.of(new SlotReport(ColumnBlueprint.COLUMN, State.OK, 100, AssemblyReport.NONE, ""),
                new SlotReport(new Blueprint.Slot("receiver", 0), State.OK, 200, AssemblyReport.NONE, ""),
                new SlotReport(ColumnBlueprint.DISTILLATE_VALVE, State.OK, 300, AssemblyReport.NONE, ""),
                new SlotReport(ColumnBlueprint.FEED_VALVE, State.MISSING, AssemblyReport.NONE, AssemblyReport.NONE, ""));
        return new AssemblyReport(slots, List.of(), Set.of(), List.of(100L, 200L));
    }

    @Test
    void aSlotWhoseMemberIsNoUnitIsAFitting() {
        var fittings = PlantSources.fittings(report());
        assertEquals(java.util.Map.of(300L, ColumnBlueprint.DISTILLATE_VALVE), fittings);
    }

    @Test
    void aDistillateValveIsAPartWithItsDeviceAndLabel() {
        var slotOf = new HashMap<Long, Blueprint.Slot>();
        slotOf.put(10L, ColumnBlueprint.COLUMN);
        slotOf.put(20L, new Blueprint.Slot("receiver", 0));
        // The valve registered at the fitting's position, device 31.
        slotOf.put(31L, ColumnBlueprint.DISTILLATE_VALVE);
        var parts = PlantSources.parts(report(), slotOf, id -> id == 31 ? "CV-0031" : id == 20 ? "RESERVOIR #20" : "COL-0010 / SHELL");
        var valve = parts.stream().filter(p -> p.part().equals("distillate_valve")).findFirst().orElseThrow();
        assertEquals(List.of(31L), valve.devices());
        assertEquals(List.of("CV-0031"), valve.labels());
        assertEquals(List.of("COL-0010"), parts.get(0).labels(), "a label's stem");
        assertFalse(parts.stream().anyMatch(p -> p.part().equals("feed_valve")), "an empty slot is no part");
    }

    @Test
    void aMoversWordComesFromItsPageBeforeItsSwitch() {
        assertEquals("on", PlantSources.word(true, 1, "", ""));
        assertEquals("off", PlantSources.word(false, Double.NaN, "", ""));
        assertEquals("failed", PlantSources.word(true, 0, "", ""), "a failed pump is not on");
        assertEquals("no_power", PlantSources.word(true, .8, "NO POWER", ""));
        assertEquals("no_driver", PlantSources.word(true, .8, "", "NO DRIVER"));
    }
}
