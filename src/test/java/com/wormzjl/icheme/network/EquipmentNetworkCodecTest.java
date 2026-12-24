package com.wormzjl.icheme.network;

import com.wormzjl.icheme.client.gui.flowsheet.SizingCoverageTest;
import com.wormzjl.icheme.network.EquipmentNetwork.Action;
import com.wormzjl.icheme.network.EquipmentNetwork.ConstructorPayload;
import com.wormzjl.icheme.network.EquipmentNetwork.ImportAnswer;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnDesign;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.SentDesign;
import com.wormzjl.icheme.science.equipment.VesselPlacement;
import com.wormzjl.icheme.science.flowsheet.sizing.ColumnSizing;
import com.wormzjl.icheme.world.level.block.entity.EquipmentConstructorBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.EquipmentConstructorBlockEntity.Design;
import com.wormzjl.icheme.world.level.block.entity.SentDesignTags;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The equipment protocol's wire (batch 2026-10-27-constructor-import): the screen's draft crosses with what to do with
 * it, an import lands on that draft, and the answer carries the imported design whole or only why there is none. S5's Import
 * gate (batch 2026-11-02-process-simulator): the list and the choice cross, a simulator's designs read back as it stored them, and
 * every size the stage proposes lands on the draft as the equipment it is.
 */
class EquipmentNetworkCodecTest {
    private static final BlockPos AT = new BlockPos(40, 70, -12);
    private static final ColumnComponents COMPONENTS = new ColumnComponents(ColumnComponents.Condenser.EXCHANGER, ColumnComponents.Pump.IN_LINE,
            List.of(ColumnComponents.Pump.STANDARD), true, false);
    /** The constructor's stored design: a 6 m column imported earlier, right in front of the constructor. */
    private static final Design STORED = Design.DEFAULT.imported(new ColumnDesign(new ColumnTrays(20, 15, List.of(8), List.of(21),
            List.of(new ColumnTrays.Pumparound(8, 6)), COMPONENTS), 6));
    /** The open screen's draft: the player moved the column, repainted it and turned its sump steam to the front. */
    private static final Design DRAFT = new Design(STORED.diameter(), STORED.tangentLength(), STORED.form(), STORED.support(), new VesselPlacement(5, -2, 1),
            STORED.trays(), STORED.connections(), new Paint(0x123456, 0x654321), STORED.bank(), STORED.boot(), STORED.outlet(), STORED.column(),
            List.of(new ColumnTrays.Turn(EquipmentShape.Role.STEAM, 1, 0)), com.wormzjl.icheme.science.equipment.TowerBank.ONE);

    private static <T> T roundTrip(StreamCodec<? super RegistryFriendlyByteBuf, T> codec, T payload) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            codec.encode(buffer, payload);
            var read = codec.decode(buffer);
            assertEquals(0, buffer.readableBytes());
            return read;
        } finally {
            buffer.release();
        }
    }

    @Test void deconstructionRequestsRoundTrip() {
        // One protocol for every registrar since icheme-1 (codebase review P3-22); the equipment payloads were equipment-23.
        // icheme-2: the pollution map's payloads joined (WP9).
        // icheme-3: the steam classes gained LP, first, so their ordinals moved; the conversion rules sync and the alarm beacon's payloads (batch 2026-11-15-fluid-interfaces).
        // icheme-5: the constructor's design carries its material of construction (batch 2026-11-16-fouling-corrosion, WP3).
        // icheme-7: a vessel's view carries its carry-over (batch 2026-11-17-three-phase-separator); icheme-6 is another batch's;
        // icheme-27: icheme-26 with the solute readings (batch 2026-11-16-solute-reaction-system).
        // icheme-28 (provisional, batch 2026-11-24-test-world-desalter, D0): the constructor's design carries a desalter's operating pressure.
        // icheme-29: without the heat page's Clean and the column's CLEAN action (batch 2026-11-28-engine-equipment-tweaks).
        // icheme-30: the two together (main 0.37.3 merged into batch 2026-11-27-port-lines-and-desalter-unit).
        // icheme-32: a control box's program edit and push press (batch 2026-12-01-control-system, brief 5), a handle's index (brief 17).
        // icheme-41 (batch 2026-12-04-steam-generation, plan 3.10): the constructor's design carries a kettle's service.
        // icheme-42 (batch 2026-12-09-boiler-revision): D8's solid fire feeder menu and its payloads; a boiler's on/off switch
        // in its edit form's set points.
        // icheme-43 (batch 2026-12-12-catalyst-item-shop, C1.5 and C2's design list): the catalyst shop's payloads.
        // icheme-44 (batch 2026-12-11-catalyst-trickle-bed, S1.6): a trickle bed's design in the sent designs and the draft.
        // icheme-45 (batch 2026-12-12-turbine-duty-mode): a driver's DUTY mode in its settings, its control in the live data.
        // icheme-49: a gas purifier's product pressure in the fluid menu's controls (batch 2026-12-23-test-world-hydroprocessing).
        // icheme-48: the catalyst shop's Make and the reactor's catalyst menu (batch 2026-12-22-catalyst-reactor-cleanup).
        assertEquals("icheme-49", NetworkProtocol.VERSION);
        var request = new EquipmentNetwork.Deconstruct(AT, AT.north(5), 12345, 99, new VesselPlacement(4, -3, 2));
        assertEquals(request, roundTrip(EquipmentNetwork.Deconstruct.STREAM_CODEC, request));

    }

    /** The removal group's Repair and its structure state (batch 2026-11-16-fouling-corrosion, WP4, still icheme-5). */
    @Test void repairAndStructureStateRoundTrip() {
        var repair = new EquipmentNetwork.Repair(AT, AT.north(5), -778, 12, new VesselPlacement(4, 2, -1));
        assertEquals(repair, roundTrip(EquipmentNetwork.Repair.STREAM_CODEC, repair));
        // RepairAnswer carries a Component, as DeconstructAnswer does: its codec needs the game's bootstrap, so it is not round-tripped here.
        var ask = new EquipmentNetwork.StructureState(AT, AT.north(5), 4321, 5, -2, 1, 18);
        assertEquals(ask, roundTrip(EquipmentNetwork.StructureState.STREAM_CODEC, ask));
        assertEquals(new VesselPlacement(5, -2, 1), ask.placement());
        assertEquals(new VesselPlacement(VesselPlacement.MAX_FORWARD, -VesselPlacement.MAX_SHIFT, VesselPlacement.MAX_SHIFT),
                new EquipmentNetwork.StructureState(AT, AT, 0, 99, -99, 99, 19).placement(), "the server bounds the line it looks along");
        assertEquals(1, new EquipmentNetwork.StructureState(AT, AT, 0, -3, 0, 0, 20).placement().forward());
        var state = new EquipmentNetwork.StructureStateAnswer(AT, AT.north(5), .72f, "LEAKING · FAILED", 18);
        assertEquals(state, roundTrip(EquipmentNetwork.StructureStateAnswer.STREAM_CODEC, state));
        var none = new EquipmentNetwork.StructureStateAnswer(AT, AT, -1, "", 19);
        assertEquals(none, roundTrip(EquipmentNetwork.StructureStateAnswer.STREAM_CODEC, none));
    }

    @Test
    void exchangerSubTypeCrossesWithTheConstructorDraftAndImportedShape() {
        var type=com.wormzjl.icheme.science.equipment.ExchangerType.CROSSFLOW;
        var legacy=EquipmentShape.unit(EquipmentShape.Kind.EXCHANGER,1.5,6,EquipmentShape.Heading.NORTH,2).withExchangerType(type);
        assertEquals(EquipmentShape.ExchangerBypass.NONE, Design.DEFAULT.landed(new SentDesign("E-1", "", 1, legacy, null)).exchangerBypass());
        for (var fitted : List.of(EquipmentShape.ExchangerBypass.TUBE_PAIRED, EquipmentShape.ExchangerBypass.SHELL_PAIRED)) {
            var shape = legacy.withExchangerBypass(fitted);
            var sent = new SentDesign("E-1", "", 1, shape, null);
            var stored = SentDesignTags.read(SentDesignTags.write(List.of(sent), List.of()));
            assertTrue(stored.whole(), stored.repairs().toString());
            assertEquals(List.of(sent), stored.designs(), "Saved shapes preserve their installed pipe policy");
            var draft = Design.DEFAULT.landed(sent);
            assertEquals(type, draft.exchangerType());
            assertEquals(fitted, draft.exchangerBypass(), "A draft builds the paired station");
            var wire = EquipmentNetwork.ConstructorPayload.of(AT, draft, EquipmentNetwork.Action.KEEP);
            var read = roundTrip(EquipmentNetwork.ConstructorPayload.STREAM_CODEC, wire);
            assertEquals(type, read.exchangerType());
            assertEquals(type, read.design(STORED).exchangerType());
            assertEquals(fitted, read.design(STORED).shape(net.minecraft.core.Direction.NORTH).exchangerBypass());
        }
    }

    /**
     * A trickle bed's design (protocol icheme-44, S1.6) lands on the draft with its shape; the server's wire draft keeps the stored one,
     * as it keeps an imported column, since the client never sends it; the answer's draft carries it; it goes with a trickle bed only.
     */
    @Test
    void aReactorsDesignCrossesWithTheDraftAndNeverFromTheClient() {
        var zone = new com.wormzjl.icheme.science.reactor.ReactorDesign.Zone(2, java.util.Optional.empty(), 0);
        var reactor = new com.wormzjl.icheme.science.reactor.ReactorDesign(.6, List.of(zone, zone), List.of(new com.wormzjl.icheme.science.reactor.ReactorDesign.Distributor(false, 0)),
                List.of(new com.wormzjl.icheme.science.reactor.ReactorDesign.Thermowell(1, 1.5)), new com.wormzjl.icheme.science.reactor.ReactorDesign.Sets(3e6, new double[]{0}));
        var shape = com.wormzjl.icheme.science.equipment.ReactorLayout.shape(reactor, EquipmentShape.Heading.NORTH,
                com.wormzjl.icheme.science.equipment.ReactorLayout.leastSupport(reactor), 0);
        var sent = new SentDesign("R-1", "", 1, shape, null, reactor);
        var stored = SentDesignTags.read(SentDesignTags.unwrap(SentDesignTags.wrap(List.of(sent))));
        assertTrue(stored.whole(), stored.repairs().toString());
        assertEquals(List.of(sent), stored.designs());
        var draft = Design.DEFAULT.landed(sent);
        assertEquals(reactor, draft.reactor());
        assertEquals(shape, draft.shape(net.minecraft.core.Direction.SOUTH), "a constructor facing south builds a structure heading north");
        var read = roundTrip(EquipmentNetwork.ConstructorPayload.STREAM_CODEC, EquipmentNetwork.ConstructorPayload.of(AT, draft, EquipmentNetwork.Action.KEEP));
        assertEquals(reactor, read.design(draft).reactor(), "the server keeps its own");
        assertNull(read.design(STORED).reactor(), "the client sends none");
        var tag = new net.minecraft.nbt.CompoundTag();
        com.wormzjl.icheme.world.level.block.entity.EquipmentConstructorBlockEntity.writeDesign(tag, draft);
        var answered = com.wormzjl.icheme.world.level.block.entity.EquipmentConstructorBlockEntity.readDesign(tag, Design.DEFAULT, repair -> fail(repair));
        assertEquals(reactor, answered.reactor());
        var drum = EquipmentShape.drum(2, 4, EquipmentShape.Orientation.VERTICAL, EquipmentShape.Heading.NORTH, 2);
        assertThrows(IllegalArgumentException.class, () -> new SentDesign("V-1", "", 1, drum, null, reactor));
    }

    /**
     * The material of construction (protocol icheme-5, shape fields 13): it crosses on the draft, a stored design (Send to
     * block) carries it in its shape and an Import lands it on the draft; a name the server does not have reads carbon steel.
     */
    @Test
    void aMaterialCrossesWithTheDraftAndAStoredDesign() {
        for (var material : com.wormzjl.icheme.science.integrity.Metallurgy.values()) {
            var shape = EquipmentShape.drum(2, 4, EquipmentShape.Orientation.VERTICAL, EquipmentShape.Heading.NORTH, 2).withMaterial(material);
            var sent = new SentDesign("V-1", "", 1, shape, null);
            var stored = SentDesignTags.read(SentDesignTags.write(List.of(sent), List.of()));
            assertTrue(stored.whole(), stored.repairs().toString());
            assertEquals(List.of(sent), stored.designs());
            var draft = Design.DEFAULT.landed(sent);
            assertEquals(material, draft.material());
            var read = roundTrip(ConstructorPayload.STREAM_CODEC, ConstructorPayload.of(AT, draft, Action.KEEP));
            assertEquals(material, read.material());
            assertEquals(material, read.design(STORED).material());
            assertEquals(material, read.design(STORED).shape(net.minecraft.core.Direction.NORTH).material());
        }
        var column = SentDesign.column("T-1", STORED.column());
        var nickel = new SentDesign(column.tag(), column.member(), 1, column.shape().withMaterial(com.wormzjl.icheme.science.integrity.Metallurgy.NICKEL_ALLOY), column.column());
        assertEquals(com.wormzjl.icheme.science.integrity.Metallurgy.NICKEL_ALLOY, Design.DEFAULT.landed(nickel).material());
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            ConstructorPayload.STREAM_CODEC.encode(buffer, ConstructorPayload.of(AT, DRAFT, Action.KEEP));
            // Replace the UTF field and preserve the demister, zero import request, zero field mask, bypass, operating pressure and service.
            int materialStart = buffer.writerIndex() - "CARBON_STEEL".length() - 14;
            buffer.writerIndex(materialStart);
            buffer.writeUtf("TITANIUM", 64);
            buffer.writeBoolean(false);
            buffer.writeVarLong(0);
            buffer.writeVarInt(0);
            buffer.writeEnum(EquipmentShape.ExchangerBypass.NONE);
            buffer.writeDouble(0);
            buffer.writeEnum(EquipmentShape.Service.REBOILER);
            var decoded = ConstructorPayload.STREAM_CODEC.decode(buffer);
            assertEquals(com.wormzjl.icheme.science.integrity.Metallurgy.CARBON_STEEL, decoded.material());
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }

    /**
     * A drum's demister (icheme-7, shape fields 14): it crosses on the draft, a stored design carries it in its shape and an
     * Import lands it on the draft; a form that builds no drum keeps the choice and builds without.
     */
    @Test
    void aDemisterCrossesWithTheDraftAndAStoredDesign() {
        for (var orientation : EquipmentShape.Orientation.values()) {
            var shape = EquipmentShape.drum(2, 6, orientation, EquipmentShape.Heading.NORTH, EquipmentShape.defaultSupport(2, orientation)).withDemister(true);
            var sent = new SentDesign("V-1", "", 1, shape, null);
            var stored = SentDesignTags.read(SentDesignTags.write(List.of(sent), List.of()));
            assertTrue(stored.whole(), stored.repairs().toString());
            assertEquals(List.of(sent), stored.designs());
            var draft = Design.DEFAULT.landed(sent);
            assertTrue(draft.demister());
            var read = roundTrip(ConstructorPayload.STREAM_CODEC, ConstructorPayload.of(AT, draft, Action.KEEP));
            assertTrue(read.demister());
            assertTrue(read.design(STORED).demister());
            assertTrue(read.design(STORED).shape(net.minecraft.core.Direction.NORTH).demister());
        }
        assertFalse(roundTrip(ConstructorPayload.STREAM_CODEC, ConstructorPayload.of(AT, DRAFT, Action.KEEP)).demister());
    }

    /**
     * A kettle's service (icheme-41, shape fields 20, plan 3.10): a sent design carries it in its shape and lands it on the
     * draft; it crosses on the draft and a guarded write keeps it where the player chose it; the draft saves it by name; the
     * constructor builds the kettle in steam service. A form that builds no kettle keeps the choice and builds a reboiler.
     */
    @Test
    void aKettlesServiceCrossesWithTheDraftAndBuildsInSteamService() {
        var kettle = com.wormzjl.icheme.science.equipment.UnitDesign.of(EquipmentShape.Kind.KETTLE);
        double size = kettle.minSize();
        int length = kettle.defaultLength(size);
        var shape = EquipmentShape.designed(EquipmentShape.Kind.KETTLE, size, length, EquipmentShape.Heading.NORTH, kettle.defaultSupport(size, length),
                com.wormzjl.icheme.science.equipment.ProcessUnit.Bank.ONE).withService(EquipmentShape.Service.STEAM_GENERATOR);
        var sent = new SentDesign("E-1", "", 1, shape, null);
        var stored = SentDesignTags.read(SentDesignTags.write(List.of(sent), List.of()));
        assertTrue(stored.whole(), stored.repairs().toString());
        assertEquals(List.of(sent), stored.designs());
        var draft = Design.DEFAULT.landed(sent);
        assertEquals(VesselPlacement.Form.KETTLE, draft.form());
        assertEquals(EquipmentShape.Service.STEAM_GENERATOR, draft.service());
        var read = roundTrip(ConstructorPayload.STREAM_CODEC, ConstructorPayload.of(AT, draft, Action.BUILD));
        assertEquals(EquipmentShape.Service.STEAM_GENERATOR, read.service());
        var built = read.design(STORED).shape(net.minecraft.core.Direction.NORTH);
        assertEquals(EquipmentShape.Kind.KETTLE, built.kind());
        assertEquals(EquipmentShape.Service.STEAM_GENERATOR, built.service(), "the constructor builds the kettle in steam service");
        // The draft saves the service by name and reads it back; an unknown name reads a reboiler, a repair.
        var tag = new net.minecraft.nbt.CompoundTag();
        com.wormzjl.icheme.world.level.block.entity.EquipmentConstructorBlockEntity.writeDesign(tag, draft);
        assertEquals("STEAM_GENERATOR", tag.getString("Service"));
        assertEquals(EquipmentShape.Service.STEAM_GENERATOR, com.wormzjl.icheme.world.level.block.entity.EquipmentConstructorBlockEntity.readDesign(tag, Design.DEFAULT, r -> fail(r)).service());
        tag.putString("Service", "NO_SUCH_SERVICE");
        var repairs = new java.util.ArrayList<String>();
        assertEquals(EquipmentShape.Service.REBOILER, com.wormzjl.icheme.world.level.block.entity.EquipmentConstructorBlockEntity.readDesign(tag, Design.DEFAULT, repairs::add).service());
        assertEquals(List.of("service NO_SUCH_SERVICE -> reboiler"), repairs);
        var reboiler = new net.minecraft.nbt.CompoundTag();
        com.wormzjl.icheme.world.level.block.entity.EquipmentConstructorBlockEntity.writeDesign(reboiler, draft.withService(EquipmentShape.Service.REBOILER));
        assertFalse(reboiler.contains("Service"), "a reboiler writes no service");
        // A guarded write: the player's choice after the import stands, an untouched field takes the server's.
        var chosen = roundTrip(ConstructorPayload.STREAM_CODEC, ConstructorPayload.of(AT, draft, Action.KEEP, 48, draft.withService(EquipmentShape.Service.REBOILER)));
        assertEquals(EquipmentShape.Service.STEAM_GENERATOR, chosen.design(draft.withService(EquipmentShape.Service.REBOILER)).service());
        var untouched = roundTrip(ConstructorPayload.STREAM_CODEC, ConstructorPayload.of(AT, draft, Action.KEEP, 48, draft));
        assertEquals(EquipmentShape.Service.REBOILER, untouched.design(draft.withService(EquipmentShape.Service.REBOILER)).service());
        // Another form keeps the choice and builds no kettle; a new draft is a reboiler.
        assertEquals(EquipmentShape.Service.REBOILER, Design.DEFAULT.withService(EquipmentShape.Service.STEAM_GENERATOR).shape(net.minecraft.core.Direction.NORTH).service());
        assertEquals(EquipmentShape.Service.REBOILER, roundTrip(ConstructorPayload.STREAM_CODEC, ConstructorPayload.of(AT, DRAFT, Action.KEEP)).service());
    }

    @Test
    void aColumnTemplateCrossesWithItsNameAndInput() {
        var c = com.wormzjl.icheme.science.material.MaterialCatalog.bundled();
        var input = com.wormzjl.icheme.science.column.v3.V3ColumnPresets.input(c.presets().column(c.presets().network().defaultColumnPreset()), c);
        var read = roundTrip(EquipmentNetwork.TemplatePayload.STREAM_CODEC, new EquipmentNetwork.TemplatePayload(AT, 71, "Medium crude (default)", input));
        assertEquals(AT, read.position());
        assertEquals(71, read.request());
        assertEquals("Medium crude (default)", read.name());
        assertEquals(input, read.input());
    }

    @Test
    void aDraftCrossesWithWhatToDoWithIt() {
        for (var action : Action.values()) {
            var read = roundTrip(ConstructorPayload.STREAM_CODEC, ConstructorPayload.of(AT, DRAFT, action, 48, STORED));
            assertEquals(AT, read.position());
            assertEquals(action, read.action());
            assertEquals(48, read.afterImport());
            // The payload carries no column: the server keeps its own.
            assertEquals(DRAFT, read.design(STORED));
        }
    }

    /** A machine's design point crosses whole (protocol 18): its numbers, its drive and its steam class. */
    @Test
    void aMachinesDesignPointCrosses() {
        var points = List.of(new Design(0, 0, VesselPlacement.Form.STEAM_TURBINE, 4, new VesselPlacement(3, 1, 0), Design.TRAYS, List.of(), Paint.DEFAULT,
                        com.wormzjl.icheme.science.equipment.ProcessUnit.Bank.ONE, false, 0, null, List.of(), com.wormzjl.icheme.science.equipment.TowerBank.ONE,
                        com.wormzjl.icheme.science.equipment.MachineDuty.turbine(2500, com.wormzjl.icheme.science.equipment.MachineDuty.Steam.VHP, 10)),
                // The LP class, the first ordinal on the wire (icheme-3).
                new Design(0, 0, VesselPlacement.Form.STEAM_TURBINE, 4, new VesselPlacement(3, 1, 0), Design.TRAYS, List.of(), Paint.DEFAULT,
                        com.wormzjl.icheme.science.equipment.ProcessUnit.Bank.ONE, false, 0, null, List.of(), com.wormzjl.icheme.science.equipment.TowerBank.ONE,
                        com.wormzjl.icheme.science.equipment.MachineDuty.turbine(800, com.wormzjl.icheme.science.equipment.MachineDuty.Steam.LP, 150)),
                new Design(0, 0, VesselPlacement.Form.MOTOR, 2, new VesselPlacement(3, 1, 0), Design.TRAYS, List.of(), Paint.DEFAULT,
                        com.wormzjl.icheme.science.equipment.ProcessUnit.Bank.ONE, false, 0, null, List.of(), com.wormzjl.icheme.science.equipment.TowerBank.ONE,
                        com.wormzjl.icheme.science.equipment.MachineDuty.motor(4500, 6, com.wormzjl.icheme.science.equipment.MachineDuty.Drive.VARIABLE)));
        for (var draft : points) assertEquals(draft, roundTrip(ConstructorPayload.STREAM_CODEC, ConstructorPayload.of(AT, draft, Action.KEEP)).design(Design.DEFAULT));
    }

    /** Import sends the draft first: a simulator's column lands on it as the calculator's design did, and the player's edits stay. */
    @Test
    void anImportLandsOnTheDraftTheScreenSent() {
        var next = new ColumnDesign(new ColumnTrays(24, 12, List.of(6), List.of(25), List.of(new ColumnTrays.Pumparound(6, 4)), COMPONENTS), 4);
        var imported = roundTrip(ConstructorPayload.STREAM_CODEC, ConstructorPayload.of(AT, DRAFT, Action.KEEP)).design(STORED).landed(SentDesign.column("T-101", next));
        assertEquals(next, imported.column());
        assertEquals(DRAFT.placement(), imported.placement());
        assertEquals(DRAFT.paint(), imported.paint());
        assertEquals(DRAFT.turns(), imported.turns());
        // On the stored design, as before the fix, the edits are lost.
        assertNotEquals(DRAFT.placement(), STORED.imported(next).placement());
    }

    /** Each list request and each full design choice carries its own identity. */
    @Test
    void theListAndTheChoiceCross() {
        var list = new EquipmentNetwork.ImportList(AT, 40);
        assertEquals(list, roundTrip(EquipmentNetwork.ImportList.STREAM_CODEC, list));
        var choice = new EquipmentNetwork.ImportChoice(AT, 41, 3,
                SentDesignTags.wrap(List.of(SentDesign.column("T-101", STORED.column()))), "T-101");
        assertEquals(choice, roundTrip(EquipmentNetwork.ImportChoice.STREAM_CODEC, choice));
    }

    @Test
    void anImportResultKeepsLaterEditsAndUsesItsOwnColumn() {
        var predicted = STORED;
        var edited = DRAFT;
        var confirmed = Design.DEFAULT.imported(new ColumnDesign(STORED.column().trays(), 8)).withName("T-102");
        var rebased = predicted.rebase(edited, confirmed);
        assertEquals(edited.placement(), rebased.placement());
        assertEquals(edited.paint(), rebased.paint());
        assertEquals(edited.turns(), rebased.turns());
        assertEquals(confirmed.column(), rebased.column());
        assertEquals(confirmed.support(), rebased.support());
        assertEquals(confirmed.name(), rebased.name());
        var build = ConstructorPayload.of(AT, edited, Action.BUILD, 41, predicted);
        assertEquals(rebased, roundTrip(ConstructorPayload.STREAM_CODEC, build).design(confirmed));
    }

    @Test
    void renameAndSimulatorAnswersCarryTheirRequest() {
        var rename = new EquipmentNetwork.Rename(AT, "V-101", 85);
        assertEquals(rename, roundTrip(EquipmentNetwork.Rename.STREAM_CODEC, rename));
        var renamed = new EquipmentNetwork.RenameAnswer(85, true);
        assertEquals(renamed, roundTrip(EquipmentNetwork.RenameAnswer.STREAM_CODEC, renamed));
        byte[] bytes = {1, 2, 3};
        var part = roundTrip(ProcessSimulatorNetwork.SheetPart.STREAM_CODEC, new ProcessSimulatorNetwork.SheetPart(7, 86, 0, 1, bytes));
        assertEquals(86, part.request());
        assertArrayEquals(bytes, part.data());
        var answer = new ProcessSimulatorNetwork.Answer(7, 86, ProcessSimulatorNetwork.SAVED, "");
        assertEquals(answer, roundTrip(ProcessSimulatorNetwork.Answer.STREAM_CODEC, answer));
    }

    /** What Send to block sends reads back on the server as the client wrote it; the list the constructor gets reads back the same way. */
    @Test
    void aSimulatorsDesignsReadBackAsSent() {
        var sent = sent();
        var read = roundTrip(ProcessSimulatorNetwork.SendDesigns.STREAM_CODEC, ProcessSimulatorNetwork.SendDesigns.of(7, 44, sent));
        assertEquals(7, read.container());
        assertEquals(44, read.request());
        var whole = SentDesignTags.read(read.designs().getList("Designs", net.minecraft.nbt.Tag.TAG_COMPOUND));
        assertTrue(whole.whole(), whole.repairs().toString());
        assertEquals(sent, whole.designs());
        assertEquals(sent, new EquipmentNetwork.ImportListAnswer(AT, 40, net.minecraft.network.chat.Component.empty(), read.designs()).listed());
    }

    /** Every size the stage proposes, as Send to block stores it. */
    private static List<SentDesign> sent() {
        var out = new ArrayList<SentDesign>();
        for (var size : SizingCoverageTest.samples()) {
            var shape = size.shape();
            if (shape == null) continue;
            out.add(size instanceof ColumnSizing.Size c ? SentDesign.column("T-101", new ColumnDesign(c.layout(), c.diameter()))
                    : new SentDesign("X-" + out.size(), out.size() % 2 == 0 ? "" : "pa 1 cooler", size.count(), shape, null, SizingCoverageTest.payload(size)));
        }
        return out;
    }

    /**
     * Every size the stage proposes lands on the draft as the equipment it is (plan section 3.10: the type travels with the size): its kind,
     * a drum's orientation, its sizes, support, an air cooler's bank, a drum's boot and its outlet. The draft's place and paint stay; a column
     * lands as the calculator's design did, its skirt at least its least.
     */
    @Test
    void everySentSizeLandsAsTheEquipmentItIs() {
        for (var sent : sent()) {
            var landed = DRAFT.landed(sent);
            var built = landed.shape(net.minecraft.core.Direction.SOUTH);
            var shape = sent.shape();
            String what = sent.tag() + " " + shape.kind();
            assertEquals(DRAFT.placement(), landed.placement(), what);
            assertEquals(DRAFT.paint(), landed.paint(), what);
            assertEquals(shape.kind(), built.kind(), what);
            assertEquals(shape.orientation(), built.orientation(), what);
            assertEquals(shape.diameter(), built.diameter(), 1e-9, what);
            // A trickle bed lands with its setup, the sheet's reactor (batch 2026-12-11-catalyst-trickle-bed, S1.7).
            if (sent.reactor() != null) assertEquals(sent.reactor(), landed.reactor(), what);
            if (sent.column() != null) {
                assertEquals(sent.column(), landed.column(), what);
                assertEquals(Math.max(DRAFT.support(), EquipmentShape.minimumSkirt(shape.diameter())), built.support(), what);
                continue;
            }
            assertEquals(shape.tangentLength(), built.tangentLength(), 1e-9, what);
            assertEquals(shape.support(), built.support(), what);
            assertEquals(shape.bank(), built.bank(), what);
            assertEquals(shape.boot(), built.boot(), what);
            assertEquals(shape.outlet(), built.outlet(), what);
            assertEquals(DRAFT.column(), landed.column(), "the draft keeps its imported column for the column form");
        }
        // A lying drum laid crosswise stays crosswise.
        var lying = sent().stream().filter(s -> s.shape().kind() == EquipmentShape.Kind.DRUM && s.shape().orientation().horizontal()).findFirst().orElseThrow();
        var crosswise = DRAFT.landed(lying).withTurns(List.of());
        var turned = new Design(crosswise.diameter(), crosswise.tangentLength(), VesselPlacement.Form.CROSSWISE, crosswise.support(), crosswise.placement(), crosswise.trays(),
                crosswise.connections(), crosswise.paint(), crosswise.bank(), crosswise.boot(), crosswise.outlet(), crosswise.column(), crosswise.turns(), crosswise.towerBank());
        assertEquals(VesselPlacement.Form.CROSSWISE, turned.landed(lying).form());
    }

    /**
     * The answer's design tags (what {@link ImportAnswer} carries) read back on the client as the server wrote them, with
     * no repair. The answer's message is Minecraft's component codec, which reaches the item registry a unit test lacks.
     */
    @Test
    void anAnsweredDesignReadsBackAsTheServerWroteIt() {
        var tag = new CompoundTag();
        EquipmentConstructorBlockEntity.writeDesign(tag, DRAFT);
        var repairs = new ArrayList<String>();
        assertEquals(DRAFT, EquipmentConstructorBlockEntity.readDesign(tag, Design.DEFAULT, repairs::add));
        assertEquals(List.of(), repairs);
    }

    /** N1: a design's name crosses in its tags, a constructor saved before names reads unnamed, and one that breaks the rule is cleaned, a repair. */
    @Test
    void aDesignsNameReadsBackAndASavedOneBeforeNamesReadsUnnamed() {
        var named = DRAFT.withName("E-101");
        var tag = new CompoundTag();
        EquipmentConstructorBlockEntity.writeDesign(tag, named);
        var repairs = new ArrayList<String>();
        assertEquals(named, EquipmentConstructorBlockEntity.readDesign(tag, Design.DEFAULT, repairs::add));
        assertEquals(List.of(), repairs);
        tag.remove("Name");
        assertEquals("", EquipmentConstructorBlockEntity.readDesign(tag, Design.DEFAULT, repairs::add).name());
        assertEquals(List.of(), repairs);
        var unnamed = new CompoundTag();
        EquipmentConstructorBlockEntity.writeDesign(unnamed, DRAFT);
        assertFalse(unnamed.contains("Name"), "an unnamed design writes no name");
        tag.putString("Name", "  §cE-1\u000701  ");
        assertEquals("E-101", EquipmentConstructorBlockEntity.readDesign(tag, Design.DEFAULT, repairs::add).name());
        assertEquals(1, repairs.size(), repairs.toString());
    }

    /** N1: an import names the draft; a hand edit keeps the name, as it keeps the imported column; a new import replaces it. */
    @Test
    void anImportNamesTheDraftAndAHandEditKeepsIt() {
        var sent = new SentDesign("E-101", "", 1, EquipmentShape.designed(EquipmentShape.Kind.EXCHANGER, 1.5, 5, EquipmentShape.Heading.NORTH, 2,
                com.wormzjl.icheme.science.equipment.ProcessUnit.Bank.ONE, 0), null);
        var landed = DRAFT.landed(sent).withName("E-101");
        assertEquals("E-101", landed.name());
        assertEquals("E-101", landed.keepingColumn(DRAFT).name(), "a hand edit keeps the name");
        assertEquals("E-101", landed.withTurns(List.of()).name());
        assertEquals("E-101", landed.withTowerBank(com.wormzjl.icheme.science.equipment.TowerBank.ONE).name());
        assertEquals("E-102", landed.landed(sent).withName("E-102").name(), "a new import replaces it");
        assertEquals("", Design.DEFAULT.name(), "a design built by hand starts unnamed");
    }

    /** N1: a rename crosses whole, at most {@link EquipmentNetwork.Rename#MAX_TEXT} characters on the wire. */
    @Test
    void aRenameCrosses() {
        var rename = new EquipmentNetwork.Rename(AT, "P-101 水泵");
        assertEquals(rename, roundTrip(EquipmentNetwork.Rename.STREAM_CODEC, rename));
        assertThrows(Exception.class, () -> roundTrip(EquipmentNetwork.Rename.STREAM_CODEC, new EquipmentNetwork.Rename(AT, "x".repeat(EquipmentNetwork.Rename.MAX_TEXT + 1))));
    }

    /**
     * The far silhouettes (batch 2026-11-10-custom-shader-system, W10): the subscription crosses within its radius cap, and the
     * registry's records cross whole (origin, shape as the shell's tag, paint); a full set leaves in batches of 32, the reset
     * on the first and the removals on the last.
     */
    @Test void silhouetteWatchAndBatchesRoundTrip() {
        var watch = new EquipmentNetwork.SilhouetteWatch(com.wormzjl.icheme.runtime.fluid.Silhouettes.MAXIMUM_RADIUS, true);
        assertEquals(watch, roundTrip(EquipmentNetwork.SilhouetteWatch.STREAM_CODEC, watch));
        assertThrows(IllegalArgumentException.class, () -> new EquipmentNetwork.SilhouetteWatch(com.wormzjl.icheme.runtime.fluid.Silhouettes.MAXIMUM_RADIUS + 1, true));
        var pump = EquipmentShape.unit(EquipmentShape.Kind.PUMP, .25, 1, EquipmentShape.Heading.NORTH, 0);
        var tower = EquipmentShape.unit(EquipmentShape.Kind.INDUCED_DRAFT_COOLING_TOWER, 8, 2, EquipmentShape.Heading.NORTH, 0)
                .withTowerBank(new com.wormzjl.icheme.science.equipment.TowerBank(2, 1));
        var placed = new ArrayList<com.wormzjl.icheme.runtime.fluid.Silhouettes.Placement>();
        for (int i = 0; i < 70; i++)
            placed.add(new com.wormzjl.icheme.runtime.fluid.Silhouettes.Placement(AT.east(20 * i), i % 2 == 0 ? pump : tower, i % 3 == 0 ? Paint.DEFAULT : new Paint(0xF7B500, 0x2F4538)));
        var parts = EquipmentNetwork.split(new com.wormzjl.icheme.runtime.fluid.Silhouettes.Batch(true, placed, List.of(AT.below())));
        assertEquals(3, parts.size());
        assertTrue(parts.get(0).reset());
        assertFalse(parts.get(1).reset() || parts.get(2).reset());
        assertEquals(List.of(), parts.get(0).removed());
        assertEquals(List.of(AT.below()), parts.get(2).removed());
        var back = new ArrayList<com.wormzjl.icheme.runtime.fluid.Silhouettes.Placement>();
        for (var part : parts) {
            var read = roundTrip(EquipmentNetwork.SilhouetteBatch.STREAM_CODEC, part);
            assertEquals(part, read);
            back.addAll(read.placed());
        }
        assertEquals(placed, back);
        // Removals alone still cross, in one batch.
        var removal = EquipmentNetwork.split(new com.wormzjl.icheme.runtime.fluid.Silhouettes.Batch(false, List.of(), List.of(AT)));
        assertEquals(1, removal.size());
        assertEquals(removal.getFirst(), roundTrip(EquipmentNetwork.SilhouetteBatch.STREAM_CODEC, removal.getFirst()));
        assertThrows(IllegalArgumentException.class, () -> new EquipmentNetwork.SilhouetteBatch(false, placed, List.of()));
    }
}
