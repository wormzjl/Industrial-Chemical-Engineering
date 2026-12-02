package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import net.minecraft.nbt.NbtIo;
import org.junit.jupiter.api.Test;

/** The plant sheet's build (batch 2026-12-01-control-system, brief 13 step 2): tiles, folding, tees, directions, bounds, its codec. */
class PlantSheetTest {
    static PlantSheet.Spec drum(String key, String id, int x) {
        return new PlantSheet.Spec(key, id, "", PlantKinds.structure(EquipmentShape.Kind.DRUM, false, null), Params.none(), List.of((long) id.hashCode()), "", x, 0);
    }

    static PlantSheet.Spec pump(String key, String id) {
        return new PlantSheet.Spec(key, id, "", PlantKinds.structure(EquipmentShape.Kind.PUMP, false, null), Params.none(), List.of(7L), "Running", 0, 0);
    }

    static PlantSheet.Spec valve(String key, String id) {
        return new PlantSheet.Spec(key, id, "", PlantKinds.device(TopologyCompiler.Kind.VALVE, null), Params.none(), List.of(9L), "", 0, 0);
    }

    static PlantSheet.Node tile(long id, String key) {
        return new PlantSheet.Node(id, key, null, "", 0, 0);
    }

    static PlantSheet.Node port(long id, String key, String port) {
        return new PlantSheet.Node(id, key, port, "", 0, 0);
    }

    static String text(PlantSheet sheet) {
        return sheet.streams().stream().map(s -> end(s.from()) + ">" + end(s.to())).collect(Collectors.joining(" "));
    }

    static String end(PlantSheet.End e) {
        return e.isOpen() ? "(" + e.name() + ")" : e.tile() + "." + e.port();
    }

    @Test
    void streamsRunTileToTileFromAnOutletToAnInletAndASinkTakesItsRun() {
        var nodes = List.of(tile(1, "p"), tile(2, "d"), port(3, "v", "a"), port(4, "v", "b"), PlantSheet.Node.open(5, PlantSheet.SINK + "Sink 1"));
        // The pump's run is listed from the drum's end: the roles turn it.
        var runs = List.of(new PlantSheet.Run(10, 1, 0, "in", "out", Double.NaN), new PlantSheet.Run(11, 1, 2, "oil", null, Double.NaN),
                new PlantSheet.Run(12, 4, 3, null, null, Double.NaN));
        var sheet = PlantSheet.build(List.of(pump("p", "P-0007"), drum("d", "V-0002", 10), valve("v", "XV-0009")), List.of(new PlantSheet.Island(nodes, runs)));
        assertEquals("P-0007.out>V-0002.in V-0002.oil>XV-0009.a XV-0009.b>(Sink 1)", text(sheet));
        assertEquals(3, sheet.tiles().size());
        assertFalse(sheet.cut());
    }

    @Test
    void fittingsFoldAndTheFlowSignThenTheIdsDecideWhereRolesDoNot() {
        var nodes = List.of(tile(1, "a"), PlantSheet.Node.fold(-1, 0, 0), PlantSheet.Node.fold(-2, 0, 0), tile(2, "b"));
        var specs = List.of(valve("a", "XV-0001"), valve("b", "XV-0002"));
        // A valve's passage ends have no direction: no role decides. A negative flow on the first run sends it from b to a.
        var flowing = List.of(new PlantSheet.Run(1, 0, 1, "b", null, -2), new PlantSheet.Run(2, 1, 2, null, null, -2), new PlantSheet.Run(3, 2, 3, null, "a", -2));
        var sheet = PlantSheet.build(specs, List.of(new PlantSheet.Island(nodes, flowing)));
        assertEquals("XV-0002.a>XV-0001.b", text(sheet));
        assertEquals(List.of(3L, 2L, 1L), sheet.streams().getFirst().pipes());
        var still = List.of(new PlantSheet.Run(1, 3, 2, "a", null, Double.NaN), new PlantSheet.Run(2, 2, 1, null, null, Double.NaN), new PlantSheet.Run(3, 1, 0, null, "b", Double.NaN));
        assertEquals("XV-0001.b>XV-0002.a", text(PlantSheet.build(specs, List.of(new PlantSheet.Island(nodes, still)))));
    }

    @Test
    void aTeeOfThreeRunsIsASplitterWithOneWayInAndAMixerWithOneWayOut() {
        var specs = List.of(pump("p", "P-0007"), drum("a", "V-0001", 0), drum("b", "V-0002", 5));
        var nodes = List.of(tile(1, "p"), PlantSheet.Node.fold(-1, 3, 4), tile(2, "a"), tile(3, "b"));
        var runs = List.of(new PlantSheet.Run(1, 0, 1, "out", null, 1), new PlantSheet.Run(2, 1, 2, null, "in", 1), new PlantSheet.Run(3, 1, 3, null, "in", 1));
        var sheet = PlantSheet.build(specs, List.of(new PlantSheet.Island(nodes, runs)));
        assertEquals("P-0007.out>TEE-1.in TEE-1.out/1>V-0001.in TEE-1.out/2>V-0002.in", text(sheet));
        var tee = sheet.tiles().stream().filter(t -> t.id().equals("TEE-1")).findFirst().orElseThrow();
        assertEquals("splitter", tee.type());
        // Two pumps into one line: a mixer.
        var two = List.of(pump("p", "P-0007"), pump("q", "P-0008"), drum("a", "V-0001", 0));
        var mixing = List.of(tile(1, "p"), tile(2, "q"), PlantSheet.Node.fold(-1, 0, 0), tile(3, "a"));
        var into = List.of(new PlantSheet.Run(1, 0, 2, "out", null, 1), new PlantSheet.Run(2, 1, 2, "out", null, 1), new PlantSheet.Run(3, 2, 3, null, "in", 1));
        assertEquals("P-0007.out>TEE-1.in/1 P-0008.out>TEE-1.in/2 TEE-1.out>V-0001.in", text(PlantSheet.build(two, List.of(new PlantSheet.Island(mixing, into)))));
    }

    @Test
    void twoStreamsOnOnePortGetAnAddedMixer() {
        var specs = List.of(pump("p", "P-0007"), pump("q", "P-0008"), drum("a", "V-0001", 0));
        var nodes = List.of(tile(1, "p"), tile(2, "q"), tile(3, "a"));
        var runs = List.of(new PlantSheet.Run(1, 0, 2, "out", "in", 1), new PlantSheet.Run(2, 1, 2, "out", "in", 1));
        var sheet = PlantSheet.build(specs, List.of(new PlantSheet.Island(nodes, runs)));
        assertEquals("P-0007.out>TEE-1.in/1 P-0008.out>TEE-1.in/2 TEE-1.out>V-0001.in", text(sheet));
    }

    @Test
    void aRunInsideOneTileIsNoStreamAndANozzleWithoutAPortOrAnUnreachedDeviceEndsOpen() {
        var specs = List.of(drum("a", "V-0001", 0));
        var nodes = List.of(tile(1, "a"), PlantSheet.Node.open(2, ""), port(3, "a", "in"));
        var runs = List.of(new PlantSheet.Run(1, 0, 1, "gas", null, 1), new PlantSheet.Run(2, 0, 2, "oil", null, 1), new PlantSheet.Run(3, 1, 0, null, null, 1));
        var sheet = PlantSheet.build(specs, List.of(new PlantSheet.Island(nodes, runs)));
        // The drum's oil runs back into its own inlet (inside the tile); a run with open ends at both is no stream either.
        assertEquals("V-0001.gas>()", text(sheet));
    }

    @Test
    void aPlantOverTheBoundIsCutAndASheetOfTheBoundStaysUnder64KB() throws Exception {
        var specs = new ArrayList<PlantSheet.Spec>();
        var nodes = new ArrayList<PlantSheet.Node>();
        var runs = new ArrayList<PlantSheet.Run>();
        for (int i = 0; i < 300; i++) {
            specs.add(drum("k" + i, String.format("V-%04d", i), i * 3));
            nodes.add(tile(i, "k" + i));
            if (i > 0) runs.add(new PlantSheet.Run(i, i - 1, i, "gas", "in", 1));
        }
        var sheet = PlantSheet.build(specs, List.of(new PlantSheet.Island(nodes, runs)));
        assertEquals(PlantSheet.MAX_TILES, sheet.tiles().size());
        assertTrue(sheet.cut());
        var bytes = new ByteArrayOutputStream();
        NbtIo.write(sheet.save(), new DataOutputStream(bytes));
        assertTrue(bytes.size() < 64 * 1024, bytes.size() + " bytes");
        System.out.println("PLANT SHEET 256 tiles " + sheet.streams().size() + " streams " + bytes.size() + " bytes");
    }

    @Test
    void theCodecKeepsTheSheet() {
        var nodes = List.of(tile(1, "p"), tile(2, "d"), PlantSheet.Node.open(5, PlantSheet.SOURCE + "Creative source"));
        var runs = List.of(new PlantSheet.Run(10, 0, 1, "out", "in", Double.NaN), new PlantSheet.Run(11, 0, 2, "in", null, Double.NaN));
        var sheet = PlantSheet.build(List.of(pump("p", "P-0007"), drum("d", "V-0002", 10)), List.of(new PlantSheet.Island(nodes, runs)));
        var back = PlantSheet.load(sheet.save());
        assertEquals(sheet.tiles(), back.tiles());
        assertEquals(text(sheet), text(back));
        assertEquals("(Creative source)>P-0007.in", text(sheet).split(" ")[1]);
    }

    @Test
    void theCacheBuildsOnlyWhenARevisionMoves() {
        var cache = new PlantSheet.Cache();
        for (int i = 0; i < 5; i++) cache.get(3, 8, () -> PlantSheet.EMPTY);
        assertEquals(1, cache.builds());
        cache.get(4, 8, () -> PlantSheet.EMPTY);
        cache.get(4, 9, () -> PlantSheet.EMPTY);
        cache.get(4, 9, () -> PlantSheet.EMPTY);
        assertEquals(3, cache.builds());
    }
}
