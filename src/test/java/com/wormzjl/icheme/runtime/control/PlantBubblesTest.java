package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.network.ControlNetwork;
import com.wormzjl.icheme.science.flowsheet.Params;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;

/**
 * The plant sheet's bubbles (batch 2026-12-01-control-system, brief 13 step 4, sections 5.3 and 7a): an instrument's anchor (its
 * host's tile, a column member's slot, a pipe's stream, a footprint pipe's two slots), a controller's letters, reads and outputs,
 * the bound, the codec, and the browse's picked reading.
 */
class PlantBubblesTest {
    static PlantSheet.Tile tile(String id, List<Long> hosts, List<PlantSheet.Part> parts) {
        return new PlantSheet.Tile(id, id, "", parts.isEmpty() ? "drum" : "column", null, Params.none(), hosts, "", 0, 0, false, parts);
    }

    /** A drum V-0001 (host 1), a column COL (tower 10, reflux pump 11, receiver 12), a stream "50" folding pipes 50 and 51, a footprint pipe 60. */
    static PlantSheet sheet() {
        var parts = List.of(new PlantSheet.Part("column", 0, List.of(10L), List.of("COL"), ""), new PlantSheet.Part("reflux_pump", 0, List.of(11L), List.of("P-0011"), ""),
                new PlantSheet.Part("receiver", 0, List.of(12L), List.of("V-0012"), ""));
        var tiles = List.of(tile("V-0001", List.of(1L), List.of()), tile("COL", List.of(10L, 11L, 12L), parts));
        var streams = List.of(new PlantSheet.Stream("50", new PlantSheet.End("V-0001", "oil", ""), PlantSheet.End.open(""), 50));
        return new PlantSheet(tiles, streams, 0, List.of(), Map.of(50L, "50", 51L, "50"),
                Map.of(60L, new PlantSheet.Inner("COL", 12, 11, "receiver:0", "reflux_pump:0"), 61L, new PlantSheet.Inner("COL", 10, 12, "column:0", "receiver:0"),
                        62L, new PlantSheet.Inner("COL", 30, 31, "reflux_tee:0", "reflux_valve:0")));
    }

    static List<Long> pipes(long device) {
        return switch ((int) device) {
            case 20 -> List.of(51L);
            case 21 -> List.of(60L);
            case 22 -> List.of(61L);
            case 23 -> List.of(62L);
            default -> List.of();
        };
    }

    @Test
    void anInstrumentStandsAtItsTileItsMembersSlotItsStreamOrBetweenItsRunsTwoSlots() {
        var instruments = List.of(new PlantBubbles.Instrument("a", "LT-0001", "", 1), new PlantBubbles.Instrument("b", "PT-0002", "", 11),
                new PlantBubbles.Instrument("c", "FT-0003", "", 20), new PlantBubbles.Instrument("d", "TT-0004", "", 21),
                new PlantBubbles.Instrument("e", "TT-0005", "", 22), new PlantBubbles.Instrument("f", "PT-0006", "", 99),
                new PlantBubbles.Instrument("g", "FT-0007", "", 23));
        var result = PlantBubbles.of(sheet(), instruments, List.of(), PlantBubblesTest::pipes);
        var at = new java.util.HashMap<String, PlantBubbles.Anchor>();
        for (var b : result.bubbles()) at.put(b.key(), b.at());
        assertEquals(new PlantBubbles.Anchor("V-0001", "", "", ""), at.get("a"));
        assertEquals(new PlantBubbles.Anchor("COL", "", "reflux_pump:0", ""), at.get("b"), "a member's reading: its slot");
        assertEquals(new PlantBubbles.Anchor("", "50", "", ""), at.get("c"), "a pipe's: its stream");
        assertEquals(new PlantBubbles.Anchor("COL", "", "receiver:0", "reflux_pump:0"), at.get("d"), "a footprint pipe's: its run's two slots");
        assertEquals(new PlantBubbles.Anchor("COL", "", "receiver:0", ""), at.get("e"), "one end the tower: the other slot alone");
        assertFalse(at.containsKey("f"), "a host the sheet does not draw: no bubble");
        // The pipe between the reflux tee and the reflux valve: both fittings' slots, from its run's end nodes (fittings' nodes are
        // no part's devices).
        assertEquals(new PlantBubbles.Anchor("COL", "", "reflux_tee:0", "reflux_valve:0"), at.get("g"), "between two fittings: both slots");
        assertEquals("FT", result.bubbles().stream().filter(b -> b.key().equals("c")).findFirst().orElseThrow().letters());
    }

    @Test
    void aControllerCarriesItsLettersItsReadsAndItsOutputs() {
        var instruments = List.of(new PlantBubbles.Instrument("lt", "LT-0001", "", 1));
        var loop = new PlantBubbles.Controller("k1", "LIC-0001", "Drum level", "lt", "LT-0001", false, List.of(), List.of(), 11);
        var program = new PlantBubbles.Controller("k2", "XC-0002", "", null, null, true, List.of("lt"), List.of(1L), 0);
        var nothing = new PlantBubbles.Controller("k3", "XC-0003", "", null, null, true, List.of(), List.of(), 0);
        var result = PlantBubbles.of(sheet(), instruments, List.of(loop, program, nothing), PlantBubblesTest::pipes);
        var lic = result.bubbles().stream().filter(b -> b.key().equals("k1")).findFirst().orElseThrow();
        assertEquals("LIC", lic.letters());
        assertTrue(lic.controller());
        assertEquals(List.of("lt"), lic.reads());
        assertEquals(List.of(new PlantBubbles.Anchor("COL", "", "reflux_pump:0", "")), lic.outputs(), "the signal line ends at the part");
        assertEquals(lic.outputs().getFirst(), lic.at());
        var xc = result.bubbles().stream().filter(b -> b.key().equals("k2")).findFirst().orElseThrow();
        assertEquals("XC", xc.letters());
        assertEquals(List.of(new PlantBubbles.Anchor("V-0001", "", "", "")), xc.outputs());
        assertTrue(result.bubbles().stream().noneMatch(b -> b.key().equals("k3")), "with no reading and no output: not drawn");
    }

    @Test
    void theBubblesAreBoundedAndRideThePlantsCodec() {
        var many = new ArrayList<PlantBubbles.Instrument>();
        for (int i = 0; i < 300; i++) many.add(new PlantBubbles.Instrument("k" + i, String.format("TT-%04d", i), "n" + i, 1));
        var result = PlantBubbles.of(sheet(), many, List.of(), PlantBubblesTest::pipes);
        assertEquals(PlantBubbles.MAX, result.bubbles().size());
        assertEquals(300 - PlantBubbles.MAX, result.hidden());
        var drawn = sheet().with(result);
        assertEquals(300 - PlantBubbles.MAX, drawn.hidden());
        assertEquals(drawn.bubbles(), PlantSheet.load(drawn.save()).bubbles());
    }

    @Test
    void theBrowseCarriesThePickedReadingAndEquipment() {
        var pick = new UUID(3, 4);
        for (var sent : List.of(new ControlNetwork.Browse(7, 0, 0, 5, 0, "", 0, 1, false, pick, "", ""),
                new ControlNetwork.Browse(7, 0, 0, 5, 0, "", 0, 1, false, null, "1,2,3", "reflux_valve:0"))) {
            var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
            ControlNetwork.Browse.CODEC.encode(buf, sent);
            assertEquals(sent, ControlNetwork.Browse.CODEC.decode(buf));
        }
    }
}
