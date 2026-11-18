package com.wormzjl.icheme.network;

import com.wormzjl.icheme.science.assembly.AssemblyReport;
import com.wormzjl.icheme.science.assembly.AssemblyReport.PortReport;
import com.wormzjl.icheme.science.assembly.AssemblyReport.PortState;
import com.wormzjl.icheme.science.assembly.AssemblyReport.SlotReport;
import com.wormzjl.icheme.science.assembly.AssemblyReport.State;
import com.wormzjl.icheme.science.assembly.AssemblyView;
import com.wormzjl.icheme.science.assembly.ColumnBlueprint;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The assembly protocol's wire (batch 2026-10-26-multi-machine-framework, plan section 11): a view crosses whole but for
 * its footprint, which no client reads; a read refuses counts out of range.
 */
class AssemblyNetworkCodecTest {
    private static final long COLUMN = new BlockPos(120, 64, -30).asLong(), DRUM = new BlockPos(131, 80, -30).asLong();

    @Test void aConfigurationMismatchCrossesWithItsPosition() {
        var report=new AssemblyReport(List.of(new SlotReport(ColumnBlueprint.CONDENSER,State.CONFIGURATION,AssemblyReport.NONE,DRUM,"EXCHANGER")),List.of(),Set.of(),List.of());
        var view=new AssemblyView(AssemblyView.Status.CHECKED,report,AssemblyReport.NONE);
        assertEquals(view,roundTrip(view));
    }

    private static AssemblyView roundTrip(AssemblyView view) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            var payload = new AssemblyNetwork.StatePayload(7, view);
            AssemblyNetwork.StatePayload.STREAM_CODEC.encode(buffer, payload);
            var read = AssemblyNetwork.StatePayload.STREAM_CODEC.decode(buffer);
            assertEquals(7, read.container());
            assertEquals(0, buffer.readableBytes());
            return read.view();
        } finally {
            buffer.release();
        }
    }

    @Test
    void aViewCrossesWholeButForItsFootprint() {
        var report = new AssemblyReport(List.of(new SlotReport(ColumnBlueprint.COLUMN, State.OK, COLUMN, AssemblyReport.NONE, ""),
                new SlotReport(ColumnBlueprint.RECEIVER, State.WRONG_KIND, DRUM, DRUM, "DRUM_STANDING"),
                new SlotReport(ColumnBlueprint.drawValve(2), State.OPEN_END, AssemblyReport.NONE, new BlockPos(-5, -60, 7).asLong(), "")),
                List.of(new PortReport(COLUMN, Role.VAPOUR_OUTLET, 0, PortState.CONNECTED), new PortReport(DRUM, Role.SIDE, 3, PortState.UNUSED)),
                Set.of(1L, 2L, 3L), List.of(COLUMN, DRUM));
        var checked = new AssemblyView(AssemblyView.Status.CHECKED, report, AssemblyReport.NONE);
        var read = roundTrip(checked);
        assertEquals(new AssemblyView(AssemblyView.Status.CHECKED, new AssemblyReport(report.slots(), report.ports(), Set.of(), report.members()), AssemblyReport.NONE), read);
        assertEquals(1, read.report().connected());
        assertEquals(1, read.report().misplaced());
        assertEquals(1, read.report().missing());
        var reverted = new AssemblyView(AssemblyView.Status.NOT_VALIDATED, null, DRUM);
        assertEquals(reverted, roundTrip(reverted));
        assertEquals(AssemblyView.NO_DESIGN, roundTrip(AssemblyView.NO_DESIGN));
    }

    /** The Operation tab (C7): a view's operation crosses whole, a column never run and a running one; a command with its set points. */
    @Test
    void anOperationAndItsCommandsCross() {
        var report = new AssemblyReport(List.of(new SlotReport(ColumnBlueprint.COLUMN, State.OK, COLUMN, AssemblyReport.NONE, "")), List.of(), Set.of(), List.of(COLUMN));
        var complete = new AssemblyView(AssemblyView.Status.COMPLETE, report, AssemblyReport.NONE);
        var s = com.wormzjl.icheme.client.gui.common.OperationColumnTest.setpoints(2, 4, 4, true);
        for (var operation : List.of(com.wormzjl.icheme.client.gui.common.OperationColumnTest.running(s, com.wormzjl.icheme.science.plant.column.OperationView.Phase.LIMITED),
                com.wormzjl.icheme.science.plant.column.OperationView.idle(com.wormzjl.icheme.science.plant.column.OperationView.Phase.NOT_READY, "a vacuum column cannot run yet", s))) {
            var view = complete.withOperation(operation);
            assertEquals(view, roundTrip(view));
        }
        // The conditions cross whole (W1): their kinds, shares, indices (none is -1) and texts; and the accepted set points beside the requested ones (W2).
        var running = com.wormzjl.icheme.client.gui.common.OperationColumnTest.running(s, com.wormzjl.icheme.science.plant.column.OperationView.Phase.LIMITED);
        var accepted = com.wormzjl.icheme.client.gui.common.OperationColumnTest.setpoints(2, 4, 4, false);
        var refused = new com.wormzjl.icheme.science.plant.column.OperationView(running.phase(), running.conditions(), running.alpha(), running.resolving(), running.engine(),
                running.running(), running.editable(), running.setpoints(), accepted, running.streams(), running.duties(), running.solve());
        var back = roundTrip(complete.withOperation(refused)).operation();
        assertEquals(refused, back);
        assertEquals(refused.conditions(), back.conditions());
        assertEquals(-1, back.conditions().getFirst().index());
        assertEquals(accepted, back.accepted());
        // A view with no operation (no design, a watch) crosses with none.
        assertNull(roundTrip(complete).operation());
        // The trays cross (W7); the DCS's column page carries the same encoding in the control publication's bytes (W6.2).
        var loaded = com.wormzjl.icheme.client.gui.common.OperationColumnTest.loaded(s);
        assertEquals(loaded, roundTrip(complete.withOperation(loaded)).operation());
        assertEquals(loaded, AssemblyNetwork.decodeOperation(AssemblyNetwork.encodeOperation(loaded)));
        // The reactions cross after the wear (WP9 P3 of batch 2026-11-16-solute-reaction-system): the sour water's pH and the
        // bottom's site; a view without them crosses with NaN and none.
        var reacting = com.wormzjl.icheme.client.gui.common.OperationColumnTest.stopped(s).withReactions(1.94, new com.wormzjl.icheme.science.plant.column.OperationView.Bottom(453,
                List.of(new com.wormzjl.icheme.science.plant.column.OperationView.Conversion("chloride_hydrolysis", 1), new com.wormzjl.icheme.science.plant.column.OperationView.Conversion("core_coking", 0))));
        assertEquals(reacting, AssemblyNetwork.decodeOperation(AssemblyNetwork.encodeOperation(reacting)));
        var plain = AssemblyNetwork.decodeOperation(AssemblyNetwork.encodeOperation(loaded));
        assertTrue(Double.isNaN(plain.sourPh()));
        assertNull(plain.bottom());
        var bytes = AssemblyNetwork.encodeOperation(loaded);
        assertNull(AssemblyNetwork.decodeOperation(java.util.Arrays.copyOf(bytes, bytes.length / 2)), "a cut view reads as none");
        assertNull(AssemblyNetwork.decodeOperation(java.util.Arrays.copyOf(bytes, bytes.length + 1)), "trailing bytes read as none");
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            for (var payload : List.of(new AssemblyNetwork.OperationPayload(3, AssemblyNetwork.Action.APPLY, List.of(33.3, 318.15, 2.5, 0.0, .05, -63000.0)),
                    new AssemblyNetwork.OperationPayload(3, AssemblyNetwork.Action.START, List.of()), new AssemblyNetwork.OperationPayload(3, AssemblyNetwork.Action.STOP, List.of()))) {
                AssemblyNetwork.OperationPayload.STREAM_CODEC.encode(buffer, payload);
                assertEquals(payload, AssemblyNetwork.OperationPayload.STREAM_CODEC.decode(buffer));
            }
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }

    /**
     * WP7f (batch 2026-11-16-solute-reaction-system): the wall's parts cross whole after the material, a null mechanism and a
     * NaN pH among them; a view without wear crosses with none, and one whose wear lists no parts with an empty list.
     */
    @Test
    void theWallsPartsCrossWithTheWear() {
        var report = new AssemblyReport(List.of(new SlotReport(ColumnBlueprint.COLUMN, State.OK, COLUMN, AssemblyReport.NONE, "")), List.of(), Set.of(), List.of(COLUMN));
        var complete = new AssemblyView(AssemblyView.Status.COMPLETE, report, AssemblyReport.NONE);
        var loaded = com.wormzjl.icheme.client.gui.common.OperationColumnTest.loaded(com.wormzjl.icheme.client.gui.common.OperationColumnTest.setpoints(2, 4, 4, true));
        var steel = com.wormzjl.icheme.science.integrity.Metallurgy.CARBON_STEEL;
        var parts = List.of(new com.wormzjl.icheme.science.plant.column.OperationView.Wear.Part(com.wormzjl.icheme.science.integrity.ColumnParts.Kind.BOTTOM, 0, .97, .40, com.wormzjl.icheme.science.integrity.Mechanism.SULFIDATION, false, Double.NaN, steel),
                new com.wormzjl.icheme.science.plant.column.OperationView.Wear.Part(com.wormzjl.icheme.science.integrity.ColumnParts.Kind.DRAW, 2, 1, 0, null, false, Double.NaN, com.wormzjl.icheme.science.integrity.Metallurgy.STAINLESS_STEEL),
                new com.wormzjl.icheme.science.plant.column.OperationView.Wear.Part(com.wormzjl.icheme.science.integrity.ColumnParts.Kind.TOP, 0, .38, 14.36, com.wormzjl.icheme.science.integrity.Mechanism.ACID_CHLORIDE, true, .94, steel),
                new com.wormzjl.icheme.science.plant.column.OperationView.Wear.Part(com.wormzjl.icheme.science.integrity.ColumnParts.Kind.CONDENSER, 0, .82, 4.2, com.wormzjl.icheme.science.integrity.Mechanism.ACID_CHLORIDE, true, 1.94, steel));
        for (var wear : java.util.Arrays.asList(new com.wormzjl.icheme.science.plant.column.OperationView.Wear(.175, .38, 14.36, steel, parts),
                new com.wormzjl.icheme.science.plant.column.OperationView.Wear(0, 1, 0, steel), null)) {
            var view = new com.wormzjl.icheme.science.plant.column.OperationView(loaded.phase(), loaded.conditions(), loaded.alpha(), loaded.resolving(), loaded.engine(), loaded.running(),
                    loaded.editable(), loaded.setpoints(), loaded.accepted(), loaded.streams(), loaded.duties(), loaded.solve(), loaded.trays(), wear);
            var back = roundTrip(complete.withOperation(view)).operation();
            assertEquals(view, back, "wear " + wear);
            assertEquals(wear, back.wear());
            assertEquals(view, AssemblyNetwork.decodeOperation(AssemblyNetwork.encodeOperation(view)));
        }
        assertNull(roundTrip(complete.withOperation(new com.wormzjl.icheme.science.plant.column.OperationView(loaded.phase(), loaded.conditions(), loaded.alpha(), loaded.resolving(), loaded.engine(),
                loaded.running(), loaded.editable(), loaded.setpoints(), loaded.accepted(), loaded.streams(), loaded.duties(), loaded.solve(), loaded.trays(), null))).operation().wear(), "no wear");
    }

    /** The laying tool's watch (W7): a watched column's view, or its end, crosses with its master. */
    @Test
    void aWatchedViewOrItsEndCrossesWithItsMaster() {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            var reverted = new AssemblyView(AssemblyView.Status.NOT_VALIDATED, null, DRUM);
            for (var payload : List.of(new AssemblyNetwork.WatchedPayload(COLUMN, java.util.Optional.of(reverted)), new AssemblyNetwork.WatchedPayload(COLUMN, java.util.Optional.empty()))) {
                AssemblyNetwork.WatchedPayload.STREAM_CODEC.encode(buffer, payload);
                assertEquals(payload, AssemblyNetwork.WatchedPayload.STREAM_CODEC.decode(buffer));
            }
            AssemblyNetwork.WatchPayload.STREAM_CODEC.encode(buffer, new AssemblyNetwork.WatchPayload(true));
            assertTrue(AssemblyNetwork.WatchPayload.STREAM_CODEC.decode(buffer).on());
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }

    @Test
    void aReadRefusesCountsOutOfRange() {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            buffer.writeVarInt(1);
            buffer.writeEnum(AssemblyView.Status.CHECKED);
            buffer.writeLong(AssemblyReport.NONE);
            buffer.writeVarInt(AssemblyNetwork.MAX_SLOTS + 1);
            assertThrows(DecoderException.class, () -> AssemblyNetwork.StatePayload.STREAM_CODEC.decode(buffer));
        } finally {
            buffer.release();
        }
    }
}
