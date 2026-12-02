package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

/**
 * The console's equipment panel (batch 2026-12-01-control-system, brief 14, 6.4): who holds each value a controller may set,
 * sent only while an equipment is picked, and Add controller checked as Open page is.
 */
class ConsoleOutputsTest {
    static final String WORLD = "minecraft:overworld";

    @Test
    void aHeldValveSaysItsHolderAReservedMoverItsColumnAndAFreeOneByHand() {
        var box = ControlService.hostedPanel(new ControlFacts(), 5, true, WORLD, BlockPos.ZERO);
        var flow = ControlOutput.of(31, ControlOutput.Kind.VALVE_MASS_FLOW);
        var held = ControlPublication.outputRows(List.of(flow), Map.of(ControlService.Claim.of(flow), box), p -> "FIC-0101", "");
        assertEquals("held", held.getCompound(0).getString("word"));
        assertEquals("FIC-0101", held.getCompound(0).getString("holderId"));
        assertEquals(box.id().toString(), held.getCompound(0).getString("holder"), "a press picks that controller's bubble");
        var run = ControlOutput.of(11, ControlOutput.Kind.MOVER_RUN);
        assertEquals("column", ControlPublication.outputRows(List.of(run), Map.of(), p -> "", "column").getCompound(0).getString("word"));
        assertEquals("ratio", ControlPublication.outputRows(List.of(run), Map.of(), p -> "", "ratio").getCompound(0).getString("word"));
        assertEquals("hand", ControlPublication.outputRows(List.of(run), Map.of(), p -> "", "").getCompound(0).getString("word"));
    }

    /** Brief 17, step 5 (icheme-32): a set point's row names its index, written only when not 0, in the Outputs and the handle rows. */
    @Test
    void aSetPointsRowNamesItsIndex() {
        var box = ControlService.hostedPanel(new ControlFacts(), 5, true, WORLD, BlockPos.ZERO);
        var draw = ControlOutput.of(30, ControlOutput.Kind.COLUMN_DRAW, 2);
        var reflux = ControlOutput.of(30, ControlOutput.Kind.COLUMN_REFLUX);
        var rows = ControlPublication.outputRows(List.of(draw, reflux), Map.of(ControlService.Claim.of(draw), box), p -> "FIC-0101", "");
        assertEquals(2, rows.getCompound(0).getInt("index"));
        assertEquals("held", rows.getCompound(0).getString("word"));
        assertEquals(false, rows.getCompound(1).contains("index"), "an index of 0 is not written");
        assertEquals("hand", rows.getCompound(1).getString("word"), "the reflux is its own claim");
        var handles = ControlPublication.handles(List.of(draw, reflux), Map.of(ControlService.Claim.of(draw), box));
        assertEquals(2, handles.getCompound(0).getInt("index"));
        assertEquals(false, handles.getCompound(1).contains("index"));
    }

    @Test
    void theRowsGoOutOnlyWhileAnEquipmentIsPicked() {
        var sheet = PlantReadingsTest.sheet();
        var cached = new CompoundTag();
        var run = ControlOutput.of(7, ControlOutput.Kind.MOVER_RUN);
        cached.put("7", ControlPublication.outputRows(List.of(run), Map.of(), p -> "", ""));
        cached.put("11", ControlPublication.outputRows(List.of(ControlOutput.of(11, ControlOutput.Kind.MOVER_FLOW)), Map.of(), p -> "", "column"));
        assertNull(ControlPublication.pickOutputs(cached, sheet, "", ""), "nothing picked: nothing sent");
        var pump = ControlPublication.pickOutputs(cached, sheet, "7", "");
        assertNotNull(pump);
        assertEquals(1, pump.size());
        assertEquals(7L, pump.getCompound(0).getLong("host"));
        var member = ControlPublication.pickOutputs(cached, sheet, "1,2,3", "reflux_pump:0");
        assertEquals("column", member.getCompound(0).getString("word"), "a member's rows through its part's devices");
        assertNull(ControlPublication.pickOutputs(cached, sheet, "9,9,9", ""), "a tile the sheet does not draw");
        assertEquals(0, ControlPublication.pickOutputs(new CompoundTag(), sheet, "7", "").size(), "a host with no handle: no row");
        assertEquals(Tag.TAG_COMPOUND, pump.getElementType());
        // Add controller's list follows the same pick: the tile's hosts, or the member's part's devices.
        assertEquals(List.of(7L), ControlPublication.pickedDevices(sheet, "7", ""));
        assertEquals(List.of(11L), ControlPublication.pickedDevices(sheet, "1,2,3", "reflux_pump:0"));
        assertNull(ControlPublication.pickedDevices(sheet, "1,2,3", "reflux_pump:5"), "a part the tile does not have");
        assertNull(ControlPublication.pickedDevices(sheet, "", ""));
    }

    @Test
    void addControllerMakesOnePanelOnADrawnHostThatMayHoldOne() {
        var sheet = PlantReadingsTest.sheet();
        assertNull(ConsoleOpens.controller(sheet, 7, true, true));
        assertEquals(ConsoleOpens.GONE, ConsoleOpens.controller(sheet, 99, true, true), "not drawn");
        assertEquals(ConsoleOpens.NOT_EDITOR, ConsoleOpens.controller(sheet, 7, false, true), "a reader adds none");
        assertEquals(ConsoleOpens.NO_CONTROLLER, ConsoleOpens.controller(sheet, 7, true, false), "a host that may hold none is refused");
        assertNull(ConsoleOpens.controller(sheet, 11, true, true), "a column's member, drawn through its part");
        var facts = new ControlFacts();
        var made = ControlService.hostedPanel(facts, 7, true, WORLD, new BlockPos(1, 64, 1));
        var again = ControlService.hostedPanel(facts, 7, true, WORLD, new BlockPos(1, 64, 1));
        assertEquals(made.id(), again.id());
        assertEquals(1, facts.panels().size(), "a second press makes no second panel");
    }
}
