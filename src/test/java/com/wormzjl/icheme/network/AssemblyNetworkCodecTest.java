package com.wormzjl.icheme.network;

import com.wormzjl.icheme.science.assembly.AssemblyReport;
import com.wormzjl.icheme.science.assembly.AssemblyReport.PortReport;
import com.wormzjl.icheme.science.assembly.AssemblyReport.PortState;
import com.wormzjl.icheme.science.assembly.AssemblyReport.SlotReport;
import com.wormzjl.icheme.science.assembly.AssemblyReport.State;
import com.wormzjl.icheme.science.assembly.AssemblyView;
import com.wormzjl.icheme.science.assembly.ColumnBlueprint;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.plant.column.OperationView;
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
            var payload = new AssemblyNetwork.StatePayload(7, view, List.of());
            AssemblyNetwork.StatePayload.STREAM_CODEC.encode(buffer, payload);
            var read = AssemblyNetwork.StatePayload.STREAM_CODEC.decode(buffer);
            assertEquals(7, read.container());
            assertTrue(read.replies().isEmpty());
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
        // The streams' contents cross after the reactions (the contents display): each stream's readings (the free water's
        // salt, acid, base and caustic after the eleven) and carriers; a view without them crosses with none.
        var tagged = reacting.withContents(List.of(new com.wormzjl.icheme.science.plant.column.OperationView.Tagged(
                com.wormzjl.icheme.science.plant.column.OperationView.CompositionKind.BOTTOMS, 0,
                new com.wormzjl.icheme.science.solute.StockContents.Reading(2.9, 61.0, 160.0, 15.8, Double.NaN, Double.NaN, 30.1, Double.NaN, .5, 98.2, 1.57, 2700.0, 973.0, 12.0, Double.NaN, true),
                List.of(new com.wormzjl.icheme.science.plant.column.OperationView.Carrier("crude_pc11", List.of(
                        new com.wormzjl.icheme.science.plant.column.OperationView.Share("sulfur", .031), new com.wormzjl.icheme.science.plant.column.OperationView.Share("nickel", 7e-5)), false),
                        new com.wormzjl.icheme.science.plant.column.OperationView.Carrier("Water", List.of(new com.wormzjl.icheme.science.plant.column.OperationView.Share("salt", 8e-5)), true)))));
        assertEquals(tagged, AssemblyNetwork.decodeOperation(AssemblyNetwork.encodeOperation(tagged)));
        // WP1 (batch 2026-12-04-steam-generation): the free water's hardness, dissolved salts, total dissolved solids and
        // conductivity cross after the stated flag.
        var hard = reacting.withContents(List.of(new com.wormzjl.icheme.science.plant.column.OperationView.Tagged(
                com.wormzjl.icheme.science.plant.column.OperationView.CompositionKind.BOTTOMS, 0,
                new com.wormzjl.icheme.science.solute.StockContents.Reading(Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN,
                        8.32, 0.0, 0.0, 0.0, Double.NaN, true, 110.0, 110.0, 220.0, 314.3, .15, 1.8), List.of())));
        assertEquals(hard, AssemblyNetwork.decodeOperation(AssemblyNetwork.encodeOperation(hard)));
        assertEquals(314.3, AssemblyNetwork.decodeOperation(AssemblyNetwork.encodeOperation(hard)).contents().getFirst().reading().waterConductivity(), 0);
        assertEquals(.15, AssemblyNetwork.decodeOperation(AssemblyNetwork.encodeOperation(hard)).contents().getFirst().reading().nitrogen(), 0, "the oil's nitrogen crosses");
        assertEquals(List.of(), AssemblyNetwork.decodeOperation(AssemblyNetwork.encodeOperation(reacting)).contents());
        // Brief 17: what a controller holds, by entry key, each the value in force (one at the saved value); none reads as none.
        var held = reacting.withHeld(java.util.Map.of("reflux", s.refluxRatio(), "condenser", 318.15, "pumparound:0", -42_000.0));
        assertEquals(held, AssemblyNetwork.decodeOperation(AssemblyNetwork.encodeOperation(held)));
        assertEquals(java.util.Map.of(), AssemblyNetwork.decodeOperation(AssemblyNetwork.encodeOperation(reacting)).held());
        // Where its condensate goes and what its trays hold (batch 2026-12-25-amine-absorption, icheme-53).
        var amine = held.withCondensate(com.wormzjl.icheme.science.equipment.Condensate.RETURNED).withWater(true);
        assertEquals(amine, AssemblyNetwork.decodeOperation(AssemblyNetwork.encodeOperation(amine)));
        var plain = AssemblyNetwork.decodeOperation(AssemblyNetwork.encodeOperation(loaded));
        assertTrue(Double.isNaN(plain.sourPh()));
        assertNull(plain.bottom());
        var bytes = AssemblyNetwork.encodeOperation(loaded);
        assertNull(AssemblyNetwork.decodeOperation(java.util.Arrays.copyOf(bytes, bytes.length / 2)), "a cut view reads as none");
        assertNull(AssemblyNetwork.decodeOperation(java.util.Arrays.copyOf(bytes, bytes.length + 1)), "trailing bytes read as none");
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            var answered = new AssemblyNetwork.StatePayload(7, complete.withOperation(loaded), List.of(
                    new AssemblyNetwork.Reply(14, "Column command queue is busy"), new AssemblyNetwork.Reply(12, ""),
                    new AssemblyNetwork.Reply(13, "No steam inlet")));
            AssemblyNetwork.StatePayload.STREAM_CODEC.encode(buffer, answered);
            assertEquals(answered, AssemblyNetwork.StatePayload.STREAM_CODEC.decode(buffer));
            for (var payload : List.of(new AssemblyNetwork.OperationPayload(3, 1, AssemblyNetwork.Action.APPLY, List.of(33.3, 318.15, 2.5, 0.0, .05, -63000.0)),
                    new AssemblyNetwork.OperationPayload(3, 2, AssemblyNetwork.Action.START, List.of()),
                    new AssemblyNetwork.OperationPayload(3, 3, AssemblyNetwork.Action.STOP, List.of()))) {
                AssemblyNetwork.OperationPayload.STREAM_CODEC.encode(buffer, payload);
                assertEquals(payload, AssemblyNetwork.OperationPayload.STREAM_CODEC.decode(buffer));
            }
            var check = new AssemblyNetwork.ValidatePayload(3, 4);
            AssemblyNetwork.ValidatePayload.STREAM_CODEC.encode(buffer, check);
            assertEquals(check, AssemblyNetwork.ValidatePayload.STREAM_CODEC.decode(buffer));
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }

    /**
     * WP7g (batch 2026-11-16-solute-reaction-system): the wall's attack crosses whole after the material, its mechanism, wet
     * flag and pH, a null mechanism and a NaN pH among them; a view without wear crosses with none.
     */
    @Test
    void theWallsAttackCrossesWithTheWear() {
        var report = new AssemblyReport(List.of(new SlotReport(ColumnBlueprint.COLUMN, State.OK, COLUMN, AssemblyReport.NONE, "")), List.of(), Set.of(), List.of(COLUMN));
        var complete = new AssemblyView(AssemblyView.Status.COMPLETE, report, AssemblyReport.NONE);
        var loaded = com.wormzjl.icheme.client.gui.common.OperationColumnTest.loaded(com.wormzjl.icheme.client.gui.common.OperationColumnTest.setpoints(2, 4, 4, true));
        var steel = com.wormzjl.icheme.science.integrity.Metallurgy.CARBON_STEEL;
        for (var wear : java.util.Arrays.asList(new com.wormzjl.icheme.science.plant.column.OperationView.Wear(.175, .38, 14.36, steel, com.wormzjl.icheme.science.integrity.Mechanism.ACID_CHLORIDE, true, .94),
                new com.wormzjl.icheme.science.plant.column.OperationView.Wear(.1, .9, .4, steel, com.wormzjl.icheme.science.integrity.Mechanism.SULFIDATION, false, Double.NaN),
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

    @Test void compositionsAndAuxiliaryReadingsCrossWithOrWithoutAnAcceptedSolve() {
        var points = com.wormzjl.icheme.client.gui.common.OperationColumnTest.setpoints(2, 4, 4, true);
        var idle = OperationView.idle(OperationView.Phase.NOT_READY, "waiting", points);
        var running = com.wormzjl.icheme.client.gui.common.OperationColumnTest.loaded(points);
        var fluids = List.of(
                new OperationView.Composition(OperationView.CompositionKind.FEED, 0, List.of(
                        new OperationView.Fraction("Nitrogen", .60, .68),
                        new OperationView.Fraction("Water", .40, .32)),
                        new OperationView.StreamState(325.15, 125_000, OperationView.ReadingSource.NOZZLE, List.of(
                                new OperationView.PhaseShare(OperationView.FluidPhase.VAPOR, .75, .82, List.of(
                                        new OperationView.Fraction("Nitrogen", .80, .83),
                                        new OperationView.Fraction("Water", .20, .17))),
                                new OperationView.PhaseShare(OperationView.FluidPhase.AQUEOUS, .25, .18, List.of(
                                        new OperationView.Fraction("Water", 1, 1)))), 12.345678901, .296123456)),
                new OperationView.Composition(OperationView.CompositionKind.PUMPAROUND_DRAW, 2, List.of()),
                new OperationView.Composition(OperationView.CompositionKind.PUMPAROUND_RETURN, 2, List.of()),
                new OperationView.Composition(OperationView.CompositionKind.PUMPAROUND_RETURN, 3, List.of(
                        new OperationView.Fraction("N-pentane", 1, 1)),
                        new OperationView.StreamState(340, Double.NaN, OperationView.ReadingSource.COOLER_MODEL, List.of(), 36.1, 2.6)),
                new OperationView.Composition(OperationView.CompositionKind.SOUR_WATER, 0, List.of(),
                        new OperationView.StreamState(Double.NaN, Double.NaN, OperationView.ReadingSource.NOZZLE, List.of(), 0, 0)),
                new OperationView.Composition(OperationView.CompositionKind.DRAW, 1, List.of(
                        new OperationView.Fraction("pentane", 1, 1)),
                        new OperationView.StreamState(370, Double.NaN, OperationView.ReadingSource.COLUMN_CYCLE, List.of(
                                new OperationView.PhaseShare(OperationView.FluidPhase.ORGANIC, 1, 1)))),
                new OperationView.Composition(OperationView.CompositionKind.EJECTOR_MOTIVE, 0, List.of(
                        new OperationView.Fraction("water", 1, 1))));
        var ejector = new OperationView.Ejector(18_000, 112_000, 670_000, .25, 13.88);
        for (var snapshot : List.of(
                idle.withReadings(fluids, OperationView.AirCondenser.UNKNOWN, OperationView.Ejector.UNKNOWN),
                running.withReadings(fluids, new OperationView.AirCondenser(-260_000), ejector))) {
            assertEquals(snapshot, roundTrip(AssemblyView.NO_DESIGN.withOperation(snapshot)).operation());
            var bytes = AssemblyNetwork.encodeOperation(snapshot);
            assertEquals(snapshot, AssemblyNetwork.decodeOperation(bytes));
            assertNull(AssemblyNetwork.decodeOperation(java.util.Arrays.copyOf(bytes, bytes.length - 1)));
        }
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
