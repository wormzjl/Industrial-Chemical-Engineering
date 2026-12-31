package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
        return new PlantSheet.Node(id, key, null, "");
    }

    static PlantSheet.Node port(long id, String key, String port) {
        return new PlantSheet.Node(id, key, port, "");
    }

    static String text(PlantSheet sheet) {
        return sheet.streams().stream().map(s -> end(s.from()) + ">" + end(s.to())).collect(Collectors.joining(" "));
    }

    static String end(PlantSheet.End e) {
        return e.isOpen() ? "(" + e.name() + ")" : e.tile() + "." + e.port();
    }

    @Test
    void boundaryNameAndRouteFollowItsPhysicalEndWhenFlowReverses() {
        var specs = List.of(drum("a", "V-1", 0));
        var nodes = List.of(port(1, "a", "free"), PlantSheet.Node.fold(-4), PlantSheet.Node.open(5, "Crude tank"));
        String key = PlantSheet.boundaryKey(5);
        var styles = Map.of(key, new ControlFacts.StreamStyle("Crude charge",
                List.of(new ControlFacts.Place(14, 28), new ControlFacts.Place(42, 56))));
        var forward = new PlantSheet.Island(nodes, List.of(new PlantSheet.Run(91, 0, 1, null, null, 1),
                new PlantSheet.Run(18, 1, 2, null, null, 1)));
        var backward = new PlantSheet.Island(nodes, List.of(new PlantSheet.Run(91, 0, 1, null, null, -1),
                new PlantSheet.Run(18, 1, 2, null, null, -1)));
        var outward = PlantSheet.build(specs, List.of(forward), Map.of(), styles);
        var inward = PlantSheet.build(specs, List.of(backward), Map.of(), styles);
        var out = outward.streams().getFirst();
        var in = inward.streams().getFirst();
        assertEquals("18", in.id());
        assertEquals("91", out.id());
        assertEquals(key, out.key());
        assertEquals(out.key(), in.key());
        assertEquals("Crude charge", in.name());
        assertEquals("Crude tank", in.defaultName(), "a reset gives the stream back to its device label");
        assertEquals(List.of(new Flowsheet.Point(14, 28), new Flowsheet.Point(42, 56)), in.route());
        assertEquals(in.route().reversed(), out.route());
        assertEquals(out, PlantSheet.load(outward.save()).streams().getFirst());
    }

    @Test
    void aCrossKeepsBothInletsAndBothOutletsPointingTheRightWay() {
        var specs = List.of(drum("a", "V-1", 0), drum("b", "V-2", 10), drum("c", "V-3", 40), drum("d", "V-4", 50));
        var nodes = List.of(port(1, "a", "oil"), port(2, "b", "oil"), PlantSheet.Node.fold(-1), port(3, "c", "in"), port(4, "d", "in"));
        var runs = List.of(new PlantSheet.Run(11, 0, 2, null, null, 1), new PlantSheet.Run(12, 1, 2, null, null, 1),
                new PlantSheet.Run(13, 2, 3, null, null, 1), new PlantSheet.Run(14, 2, 4, null, null, 1));
        var sheet = PlantSheet.build(specs, List.of(new PlantSheet.Island(nodes, runs)));
        assertEquals(5, sheet.streams().size(), "four physical lines and the connector between the two symbols");
        assertTrue(sheet.streams().stream().noneMatch(stream -> stream.from().isOpen() || stream.to().isOpen()));
        assertEquals(List.of("V-1", "V-2"), sheet.streams().stream().filter(s -> s.to().tile().equals("tee:-1")).map(s -> s.from().tile()).sorted().toList());
        assertEquals(List.of("V-3", "V-4"), sheet.streams().stream().filter(s -> s.from().tile().equals("tee:-1:out")).map(s -> s.to().tile()).sorted().toList());
        var moved = PlantSheet.build(specs, List.of(new PlantSheet.Island(nodes, runs)), Map.of("tee:-1", new ControlFacts.Place(840, 126),
                "c", new ControlFacts.Place(480, 84), "d", new ControlFacts.Place(600, 224)));
        var splitter = moved.tiles().stream().filter(t -> t.id().equals("tee:-1:out")).findFirst().orElseThrow();
        assertEquals(896, splitter.x(), "the default splitter remains east of an explicitly placed mixer");
        assertEquals(154, splitter.y(), "two arranged neighbours use the midpoint of their rows");
        assertEquals(sheet.streams(), moved.streams());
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
        assertEquals(0, sheet.hidden());
        assertEquals(List.of("10", "11", "12"), sheet.streams().stream().map(PlantSheet.Stream::id).toList());
        assertEquals(10L, sheet.streams().getFirst().pipe());
    }

    @Test
    void externalRunsBetweenTheColumnsPumparoundsAndTheFurnacesCoilsStayConnected() {
        var column = new PlantSheet.Spec("column", "T-101", "", PlantKinds.COLUMN, ColumnDoor.drawn(PlantKindsTest.ASSEMBLED),
                List.of(2L, 3L, 4L, 5L, 10L), "", 10, 0);
        var kind = EquipmentShape.Kind.VERTICAL_HEATER;
        var heater = new PlantSheet.Spec("heater", "H-101", "", PlantKinds.structure(kind, false, null),
                PlantKinds.params(kind), List.of(6L, 7L, 8L, 9L), "", 20, 0);
        var nodes = List.of(port(1, "pump", "out"), port(2, "column", "pa/1/a"), port(3, "column", "pa/1/b"),
                port(4, "column", "pa/2/a"), port(5, "column", "pa/2/b"), port(6, "heater", "convection_a"),
                port(7, "heater", "convection_b"), port(8, "heater", "radiant_a"), port(9, "heater", "radiant_b"),
                port(10, "column", "feed"), PlantSheet.Node.fold(-1));
        var runs = List.of(new PlantSheet.Run(30, 0, 1, null, null, Double.NaN),
                new PlantSheet.Run(31, 3, 10, null, null, Double.NaN),
                new PlantSheet.Run(32, 10, 2, null, null, Double.NaN),
                new PlantSheet.Run(33, 4, 5, null, null, Double.NaN),
                new PlantSheet.Run(34, 7, 6, null, null, Double.NaN),
                new PlantSheet.Run(35, 8, 9, null, null, Double.NaN));
        var sheet = PlantSheet.build(List.of(pump("pump", "P-101"), column, heater), List.of(new PlantSheet.Island(nodes, runs)));

        assertEquals("P-101.out>T-101.pa/1/a T-101.pa/1/b>T-101.pa/2/a T-101.pa/2/b>H-101.convection_a "
                + "H-101.convection_b>H-101.radiant_a H-101.radiant_b>T-101.feed", text(sheet));
        assertEquals(sheet.streamOf().get(31L), sheet.streamOf().get(32L));
        assertTrue(sheet.inner().isEmpty());
    }

    @Test
    void fittingsFoldAndAnInLineValvesEndsAreItsRolesWhateverTheFlow() {
        var nodes = List.of(tile(1, "a"), PlantSheet.Node.fold(-1), PlantSheet.Node.fold(-2), tile(2, "b"));
        var specs = List.of(valve("a", "XV-0001"), valve("b", "XV-0002"));
        // An in-line valve's ends are named from its facing (its design direction): b sends the flow out, a takes it in. A
        // negative flow on the runs (a reversed flow) keeps the stream from XV-0001.b to XV-0002.a; the sign shows on its pipe.
        var flowing = List.of(new PlantSheet.Run(1, 0, 1, "b", null, -2), new PlantSheet.Run(2, 1, 2, null, null, -2), new PlantSheet.Run(3, 2, 3, null, "a", -2));
        var sheet = PlantSheet.build(specs, List.of(new PlantSheet.Island(nodes, flowing)));
        assertEquals("XV-0001.b>XV-0002.a", text(sheet));
        assertEquals(1L, sheet.streams().getFirst().pipe());
        var still = List.of(new PlantSheet.Run(1, 3, 2, "a", null, Double.NaN), new PlantSheet.Run(2, 2, 1, null, null, Double.NaN), new PlantSheet.Run(3, 1, 0, null, "b", Double.NaN));
        assertEquals("XV-0001.b>XV-0002.a", text(PlantSheet.build(specs, List.of(new PlantSheet.Island(nodes, still)))), "two in-line valves in series: a to b with no flow");
    }

    /**
     * The direction rule at an open end: an in-line valve's b end sends its stream out to an unnamed open end (an unreached
     * sink), and an unnamed open end (an unreached source) sends its stream into the valve's a end, with no flow and against the
     * ids' order alike (an open end's id, "", is the lower).
     */
    @Test
    void anInLineValvesEndsDirectItsStreamsAtUnnamedOpenEnds() {
        var nodes = List.of(port(1, "v", "a"), port(2, "v", "b"), PlantSheet.Node.open(3, ""), PlantSheet.Node.open(4, ""));
        var runs = List.of(new PlantSheet.Run(10, 2, 0, null, null, Double.NaN), new PlantSheet.Run(11, 3, 1, null, null, Double.NaN));
        var sheet = PlantSheet.build(List.of(valve("v", "XV-0009")), List.of(new PlantSheet.Island(nodes, runs)));
        assertEquals("()>XV-0009.a XV-0009.b>()", text(sheet));
    }

    @Test
    void aTeeOfThreeRunsIsASplitterWithOneWayInAndAMixerWithOneWayOut() {
        var specs = List.of(pump("p", "P-0007"), drum("a", "V-0001", 0), drum("b", "V-0002", 5));
        var nodes = List.of(tile(1, "p"), PlantSheet.Node.fold(-1), tile(2, "a"), tile(3, "b"));
        var runs = List.of(new PlantSheet.Run(1, 0, 1, "out", null, 1), new PlantSheet.Run(2, 1, 2, null, "in", 1), new PlantSheet.Run(3, 1, 3, null, "in", 1));
        var sheet = PlantSheet.build(specs, List.of(new PlantSheet.Island(nodes, runs)));
        assertEquals("P-0007.out>tee:-1.in tee:-1.out/1>V-0001.in tee:-1.out/2>V-0002.in", text(sheet));
        var tee = sheet.tiles().stream().filter(t -> t.id().equals("tee:-1")).findFirst().orElseThrow();
        assertEquals("splitter", tee.type());
        // Two pumps into one line: a mixer.
        var two = List.of(pump("p", "P-0007"), pump("q", "P-0008"), drum("a", "V-0001", 0));
        var mixing = List.of(tile(1, "p"), tile(2, "q"), PlantSheet.Node.fold(-1), tile(3, "a"));
        var into = List.of(new PlantSheet.Run(1, 0, 2, "out", null, 1), new PlantSheet.Run(2, 1, 2, "out", null, 1), new PlantSheet.Run(3, 2, 3, null, "in", 1));
        assertEquals("P-0007.out>tee:-1.in/1 P-0008.out>tee:-1.in/2 tee:-1.out>V-0001.in", text(PlantSheet.build(two, List.of(new PlantSheet.Island(mixing, into)))));
    }

    @Test
    void aStalledExchangerAndTwoInletsKeepAllThreeSplitterLegs() {
        var exchanger = new PlantSheet.Spec("hx", "HX-0016", "", PlantKinds.structure(EquipmentShape.Kind.EXCHANGER, false, null),
                Params.none(), List.of(16L), "", 0, 0);
        var specs = List.of(exchanger, drum("a", "V-1", 10), drum("b", "V-2", 20));
        var nodes = List.of(port(18, "a", "in"), port(21, "b", "in"), PlantSheet.Node.fold(-1), port(16, "hx", "tube_b"));
        var runs = List.of(new PlantSheet.Run(2, 0, 2, null, null, 0), new PlantSheet.Run(3, 1, 2, null, null, 0),
                new PlantSheet.Run(1, 3, 2, null, null, 0));
        var sheet = PlantSheet.build(specs, List.of(new PlantSheet.Island(nodes, runs)));
        assertEquals("tee:-1.out/1>V-1.in tee:-1.out/2>V-2.in HX-0016.tube_b>tee:-1.in", text(sheet));
        assertEquals(Map.of("1", true, "2", false, "3", false), sheet.pipeForward());
    }

    @Test
    void aReversedChainSamplesItsFirstDrawnPipeAndKeepsTheRouteWhenFlowReverses() {
        var specs = List.of(drum("a", "V-1", 0), drum("b", "V-2", 10));
        var nodes = List.of(port(1, "a", "in"), PlantSheet.Node.fold(-1), port(2, "b", "oil"));
        var runs = List.of(new PlantSheet.Run(17, 0, 1, null, null, 0), new PlantSheet.Run(18, 1, 2, null, null, 0));
        var sheet = PlantSheet.build(specs, List.of(new PlantSheet.Island(nodes, runs))).withPipeNodes(Map.of(18L, 2L));
        assertEquals("V-2.oil>V-1.in", text(sheet));
        assertEquals(Map.of("18", false), sheet.pipeForward());
        assertEquals(1, PlantStreamDetails.flowDirections(sheet, node -> Map.of(18L, -1)).getByte("18"));
        assertEquals(-1, PlantStreamDetails.flowDirections(sheet, node -> Map.of(18L, 1)).getByte("18"));
        assertTrue(PlantStreamDetails.flowDirections(sheet, node -> Map.of()).isEmpty());
    }

    @Test
    void anAutomaticTeeFollowsMovedNeighboursAndKeepsAnExplicitPlace() {
        var specs = List.of(pump("p", "P-0007"), drum("a", "V-0001", 50), drum("b", "V-0002", 100));
        var nodes = List.of(tile(1, "p"), PlantSheet.Node.fold(-1), tile(2, "a"), tile(3, "b"));
        var runs = List.of(new PlantSheet.Run(1, 0, 1, "out", null, 1), new PlantSheet.Run(2, 1, 2, null, "in", 1),
                new PlantSheet.Run(3, 1, 3, null, "in", 1));
        var islands = List.of(new PlantSheet.Island(nodes, runs));
        var world = PlantSheet.build(specs, islands);
        var worldTee = world.tiles().stream().filter(t -> t.id().equals("tee:-1")).findFirst().orElseThrow();
        assertEquals(602, worldTee.x());
        assertEquals(0, worldTee.y());
        assertFalse(worldTee.placed());

        var places = new java.util.HashMap<>(Map.of("p", new ControlFacts.Place(14, 28), "a", new ControlFacts.Place(154, 98),
                "b", new ControlFacts.Place(154, 294)));
        var moved = PlantSheet.build(specs, islands, places);
        var movedTee = moved.tiles().stream().filter(t -> t.id().equals("tee:-1")).findFirst().orElseThrow();
        assertEquals(112, movedTee.x());
        assertEquals(98, movedTee.y(), "the far end does not pull the junction away from the middle row");
        assertFalse(movedTee.placed());

        places.put("tee:-1", new ControlFacts.Place(35, 63));
        var pinned = PlantSheet.build(specs, islands, places);
        var pinnedTee = pinned.tiles().stream().filter(t -> t.id().equals("tee:-1")).findFirst().orElseThrow();
        assertEquals(35, pinnedTee.x());
        assertEquals(63, pinnedTee.y());
        assertTrue(pinnedTee.placed());
        assertEquals(world.streams(), moved.streams());
        assertEquals(world.streams(), pinned.streams());
    }

    /** On a sheet the player arranged a valve they have not placed stands in its line, between the equipment at its two ends, and not where its blocks do; with none of them placed it stands by its blocks. */
    @Test
    void aValveWithNoPlaceOfItsOwnStandsInItsLineBetweenPlacedEquipment() {
        var specs = List.of(drum("a", "V-0001", 50), valve("v", "CV-0003"), drum("b", "V-0002", 100));
        var nodes = List.of(port(1, "a", "oil"), port(2, "v", "a"), port(3, "v", "b"), port(4, "b", "in"));
        var islands = List.of(new PlantSheet.Island(nodes, List.of(new PlantSheet.Run(1, 0, 1, null, null, 1), new PlantSheet.Run(2, 2, 3, null, null, 1))));
        var world = valve(PlantSheet.build(specs, islands));
        assertEquals(List.of(0, 0), List.of(world.x(), world.y()));
        var places = new java.util.HashMap<>(Map.of("a", new ControlFacts.Place(100, 280), "b", new ControlFacts.Place(380, 140)));
        var between = valve(PlantSheet.build(specs, islands, places));
        assertEquals(240, between.x(), 7);
        assertEquals(210, between.y(), 7);
        assertFalse(between.placed());
        places.put("v", new ControlFacts.Place(35, 63));
        var own = valve(PlantSheet.build(specs, islands, places));
        assertEquals(List.of(35, 63), List.of(own.x(), own.y()));
    }

    private static PlantSheet.Tile valve(PlantSheet sheet) {
        return sheet.tiles().stream().filter(t -> t.id().equals("CV-0003")).findFirst().orElseThrow();
    }

    @Test
    void twoStreamsOnOnePortGetAnAddedMixer() {
        var specs = List.of(pump("p", "P-0007"), pump("q", "P-0008"), drum("a", "V-0001", 0));
        var nodes = List.of(tile(1, "p"), tile(2, "q"), tile(3, "a"));
        var runs = List.of(new PlantSheet.Run(1, 0, 2, "out", "in", 1), new PlantSheet.Run(2, 1, 2, "out", "in", 1));
        var sheet = PlantSheet.build(specs, List.of(new PlantSheet.Island(nodes, runs)));
        assertEquals("P-0007.out>tee:a:in.in/1 P-0008.out>tee:a:in.in/2 tee:a:in.out>V-0001.in", text(sheet));
        // The added tee's stub is named from its tee and port.
        assertTrue(sheet.streams().stream().anyMatch(s -> s.id().equals("tee:a:in:out")), "stub ids: " + sheet.streams().stream().map(PlantSheet.Stream::id).toList());
    }

    /** A tee's id and its stub's are its key and port: a tee added before it elsewhere moves neither (brief pitfall 2). */
    @Test
    void aTeesIdAndItsStubsStandWhateverTeesComeBefore() {
        var specs = List.of(pump("p", "P-0007"), pump("q", "P-0008"), drum("a", "V-0001", 0));
        var nodes = List.of(tile(1, "p"), tile(2, "q"), tile(3, "a"));
        var runs = List.of(new PlantSheet.Run(1, 0, 2, "out", "in", 1), new PlantSheet.Run(2, 1, 2, "out", "in", 1));
        var alone = PlantSheet.build(specs, List.of(new PlantSheet.Island(nodes, runs)));
        var more = new ArrayList<>(specs);
        more.addAll(List.of(pump("r", "P-0009"), drum("b", "V-0002", 5), drum("c", "V-0003", 9)));
        var other = List.of(tile(4, "r"), PlantSheet.Node.fold(-9), tile(5, "b"), tile(6, "c"));
        var otherRuns = List.of(new PlantSheet.Run(4, 0, 1, "out", null, 1), new PlantSheet.Run(5, 1, 2, null, "in", 1), new PlantSheet.Run(6, 1, 3, null, "in", 1));
        var both = PlantSheet.build(more, List.of(new PlantSheet.Island(other, otherRuns), new PlantSheet.Island(nodes, runs)));
        var ids = both.tiles().stream().map(PlantSheet.Tile::id).toList();
        assertTrue(ids.contains("tee:-9") && ids.contains("tee:a:in"), "tee ids: " + ids);
        for (var s : alone.streams())
            assertTrue(both.streams().stream().anyMatch(o -> o.id().equals(s.id())), "stream " + s.id() + " kept");
    }

    /** A pipe inside a column between two fittings carries both fittings' slots from its end nodes (7a). */
    @Test
    void anInnerPipeCarriesItsEndNodesSlots() {
        var specs = List.of(drum("c", "COL", 0));
        var nodes = List.of(new PlantSheet.Node(30, "c", null, "", "reflux_tee:0"), new PlantSheet.Node(31, "c", null, "", "reflux_valve:0"));
        var sheet = PlantSheet.build(specs, List.of(new PlantSheet.Island(nodes, List.of(new PlantSheet.Run(62, 0, 1, null, null, 1)))));
        var inner = sheet.inner().get(62L);
        assertEquals("reflux_tee:0", inner.slotA());
        assertEquals("reflux_valve:0", inner.slotB());
        assertTrue(sheet.streams().isEmpty());
    }

    /** The owner's rule (2026-12-02): a source or sink the console's cable does not reach is an open end with no name. */
    @Test
    void anUnreachedSourceOrSinkIsAnOpenEndWithNoName() {
        var G = TopologyCompiler.Kind.GENERATOR;
        assertEquals(PlantSheet.Node.open(5, ""), PlantSources.node(5, G, G, false, () -> "Feed 1"));
        assertEquals(PlantSheet.Node.open(5, PlantSheet.SOURCE + "Feed 1"), PlantSources.node(5, G, G, true, () -> "Feed 1"));
        var V = TopologyCompiler.Kind.VOID;
        assertEquals(PlantSheet.Node.open(6, ""), PlantSources.node(6, V, V, false, () -> "Sink 1"));
        assertEquals(PlantSheet.Node.open(6, PlantSheet.SINK + "Sink 1"), PlantSources.node(6, V, V, true, () -> "Sink 1"));
        var nodes = List.of(tile(1, "a"), PlantSources.node(5, G, G, false, () -> "Feed 1"));
        var sheet = PlantSheet.build(List.of(drum("a", "V-0001", 0)), List.of(new PlantSheet.Island(nodes, List.of(new PlantSheet.Run(1, 1, 0, null, "in", 1)))));
        assertEquals("()>V-0001.in", text(sheet), "an open end, no name");
    }

    /** An in-line valve the cable does not reach is an open end: no line through it; a plain pipe still folds. */
    @Test
    void anUnreachedInLineValveBetweenTwoDrumsEndsBothStreamsOpen() {
        var P = TopologyCompiler.Kind.PIPE;
        var valve = PlantSources.node(9, P, TopologyCompiler.Kind.VALVE, false, () -> "XV-0009");
        assertEquals(PlantSheet.Node.open(9, ""), valve);
        assertEquals(PlantSheet.Node.open(9, ""), PlantSources.node(9, P, TopologyCompiler.Kind.PUMP, false, () -> "P-0009"), "an in-line pump too");
        assertEquals(PlantSheet.Node.fold(8), PlantSources.node(8, P, P, false, () -> "pipe"));
        var specs = List.of(drum("a", "V-0001", 0), drum("b", "V-0002", 5));
        var runs = List.of(new PlantSheet.Run(1, 0, 1, "oil", null, 1), new PlantSheet.Run(2, 1, 2, null, "in", 1));
        var cut = PlantSheet.build(specs, List.of(new PlantSheet.Island(List.of(tile(1, "a"), valve, tile(2, "b")), runs)));
        assertEquals("V-0001.oil>() ()>V-0002.in", text(cut), "two streams, each ending open at the valve");
        var piped = PlantSheet.build(specs, List.of(new PlantSheet.Island(List.of(tile(1, "a"), PlantSources.node(8, P, P, false, () -> "pipe"), tile(2, "b")), runs)));
        assertEquals("V-0001.oil>V-0002.in", text(piped), "a plain pipe folds into one stream");
    }

    /** A tee is drawn only where tees alone join it to a drawn tile: a far tee among unreached devices is neither drawn nor counted. */
    @Test
    void aTeeAmongUnreachedDevicesIsNotDrawnAndOneBetweenReachedTilesStays() {
        var specs = List.of(drum("a", "V-0001", 0), drum("b", "V-0002", 5));
        // a - near tee - b, the near tee's third run to an unreached device, which leads on to a far tee among two more.
        var nodes = List.of(tile(1, "a"), PlantSheet.Node.fold(-1), tile(2, "b"), PlantSheet.Node.open(-5, ""), PlantSheet.Node.fold(-2),
                PlantSheet.Node.open(-7, ""), PlantSheet.Node.open(-8, ""));
        var runs = List.of(new PlantSheet.Run(1, 0, 1, "oil", null, 1), new PlantSheet.Run(2, 1, 2, null, "in", 1), new PlantSheet.Run(3, 1, 3, null, null, 1),
                new PlantSheet.Run(4, 3, 4, null, null, 1), new PlantSheet.Run(5, 4, 5, null, null, 1), new PlantSheet.Run(6, 4, 6, null, null, 1));
        var sheet = PlantSheet.build(specs, List.of(new PlantSheet.Island(nodes, runs)));
        var ids = sheet.tiles().stream().map(PlantSheet.Tile::id).toList();
        assertTrue(ids.contains("tee:-1"), "the tee between two reached drums stays: " + ids);
        assertFalse(ids.contains("tee:-2"), "no tile for the far tee: " + ids);
        assertEquals(3, sheet.streams().size(), text(sheet));
        assertEquals(0, sheet.hidden(), "the far tee is not counted");
        // Two tees joined to each other, one of them to a drum: both drawn.
        var chained = List.of(tile(1, "a"), PlantSheet.Node.fold(-1), PlantSheet.Node.fold(-2), PlantSheet.Node.open(-5, ""), PlantSheet.Node.open(-7, ""),
                PlantSheet.Node.open(-8, ""));
        var chainRuns = List.of(new PlantSheet.Run(1, 0, 1, "oil", null, 1), new PlantSheet.Run(2, 1, 2, null, null, 1), new PlantSheet.Run(3, 1, 3, null, null, 1),
                new PlantSheet.Run(4, 2, 4, null, null, 1), new PlantSheet.Run(5, 2, 5, null, null, 1));
        var both = PlantSheet.build(List.of(drum("a", "V-0001", 0)), List.of(new PlantSheet.Island(chained, chainRuns)));
        var bothIds = both.tiles().stream().map(PlantSheet.Tile::id).toList();
        assertTrue(bothIds.containsAll(List.of("tee:-1", "tee:-2")), "a tee joined through a tee to the drum: " + bothIds);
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
        assertEquals(300 - PlantSheet.MAX_TILES, sheet.hidden());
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
        var second = sheet.streams().get(1);
        assertEquals("(Creative source)>P-0007.in", end(second.from()) + ">" + end(second.to()));
    }

    /** A COMPLETE column as its sources give it (7a): one tile; its tower, members, valves and footprint pipes its nodes. */
    static PlantSheet.Spec column() {
        var door = com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor.drawn(PlantKindsTest.ASSEMBLED);
        return new PlantSheet.Spec("0,64,0", "COLUMN #1", "", PlantKinds.COLUMN, door, List.of(1L, 2L, 3L, 4L), "", 0, 0,
                List.of(new PlantSheet.Part("condenser", 0, List.of(2L), List.of("HX-0002"), ""), new PlantSheet.Part("reflux_pump", 0, List.of(3L), List.of("P-0003"), "running")));
    }

    @Test
    void aCompleteColumnIsOneTileWhoseInnerRunsAreNoStreamsAndWhoseRunsLeaveAtItsBlocksPorts() {
        String c = "0,64,0";
        // 0 tower, 1 receiver, 2 reflux pump's node, 3 a footprint tee, 4 and 5 the distillate valve's two ends (its block port),
        // 6 the product sink, 7 and 8 the condenser's water side ends (condenser_a, condenser_b), 9 a source, 10 a sink.
        var nodes = List.of(tile(1, c), tile(2, c), tile(3, c), new PlantSheet.Node(-1, c, null, ""), port(-2, c, "distillate"), port(-3, c, "distillate"),
                PlantSheet.Node.open(6, PlantSheet.SINK + "Distillate tank"), port(-4, c, "condenser_a"), port(-5, c, "condenser_b"),
                PlantSheet.Node.open(9, PlantSheet.SOURCE + "Cooling water"), PlantSheet.Node.open(10, PlantSheet.SINK + "Return"));
        var runs = List.of(new PlantSheet.Run(1, 0, 1, null, null, 1), new PlantSheet.Run(2, 1, 2, null, null, 1), new PlantSheet.Run(3, 2, 3, null, null, 1),
                new PlantSheet.Run(4, 3, 4, null, null, 1), new PlantSheet.Run(5, 5, 6, null, null, 1), new PlantSheet.Run(6, 9, 7, null, null, 1),
                new PlantSheet.Run(7, 8, 10, null, null, 1));
        var sheet = PlantSheet.build(List.of(column()), List.of(new PlantSheet.Island(nodes, runs)));
        assertEquals(1, sheet.tiles().size());
        assertEquals("column", sheet.tiles().getFirst().type());
        assertEquals(2, sheet.tiles().getFirst().parts().size());
        assertEquals("COLUMN #1.distillate>(Distillate tank) (Cooling water)>COLUMN #1.condenser_a COLUMN #1.condenser_b>(Return)", text(sheet));
        assertEquals(sheet.tiles(), PlantSheet.load(sheet.save()).tiles());
    }

    @Test
    void aColumnThatIsNotAssembledIsAPlaceholderTowerWithItsMembersAsTiles() {
        var tower = new PlantSheet.Spec("0,64,0", "COLUMN #1", "", PlantKinds.Kind.PLACEHOLDER, Params.none(), List.of(1L), "not_assembled", 0, 0);
        var receiver = new PlantSheet.Spec("3,64,0", "DRUM #2", "", PlantKinds.structure(EquipmentShape.Kind.DRUM, true, null), Params.none(), List.of(2L), "", 3, 0);
        var nodes = List.of(tile(1, "0,64,0"), tile(2, "3,64,0"));
        var runs = List.of(new PlantSheet.Run(1, 0, 1, PlantKinds.placeholder(EquipmentShape.Role.VAPOUR_OUTLET), "in", 1));
        var sheet = PlantSheet.build(List.of(tower, receiver), List.of(new PlantSheet.Island(nodes, runs)));
        assertEquals("COLUMN #1.vapour_outlet>DRUM #2.in", text(sheet));
        assertEquals("not_assembled", sheet.tiles().getFirst().state());
    }

    @Test
    void placesFollowTheWorldTwelvePixelsABlockSnappedAndThePlayersOverThem() {
        var specs = List.of(drum("10,64,20", "V-0001", 10), drum("15,64,20", "V-0002", 15));
        var sheet = PlantSheet.build(specs, List.of(), java.util.Map.of("15,64,20", new ControlFacts.Place(100, 40)));
        var a = sheet.tiles().get(0);
        var b = sheet.tiles().get(1);
        assertEquals(0, a.x());
        assertFalse(a.placed());
        assertEquals(100, b.x());
        assertEquals(40, b.y());
        assertTrue(b.placed());
        // Without the player's place: 5 blocks at 12 px is 60 px, snapped to 56.
        assertEquals(56, PlantSheet.build(specs, List.of()).tiles().get(1).x());
    }

    @Test
    void theCacheBuildsOnlyWhenItsKeyMovesComparedByValue() {
        var cache = new PlantSheet.Cache();
        for (int i = 0; i < 5; i++) cache.get(List.of(3L, List.of(8L, 9L)), () -> PlantSheet.EMPTY);
        assertEquals(1, cache.builds());
        // An equal key made anew does not rebuild: the values decide, not their objects.
        cache.get(new ArrayList<>(List.of(3L, new ArrayList<>(List.of(8L, 9L)))), () -> PlantSheet.EMPTY);
        assertEquals(1, cache.builds());
        // A drawn column's stored entry: another object rebuilds, the same object does not (7a).
        Object entry = new Object();
        cache.get(List.of(3L), List.of(entry), () -> PlantSheet.EMPTY);
        cache.get(List.of(3L), List.of(entry), () -> PlantSheet.EMPTY);
        assertEquals(2, cache.builds());
        cache.get(List.of(3L), List.of(new Object()), () -> PlantSheet.EMPTY);
        assertEquals(3, cache.builds());
        cache.get(List.of(4L), List.of(), () -> PlantSheet.EMPTY);
        cache.get(List.of(4L, 9L), List.of(), () -> PlantSheet.EMPTY);
        cache.get(List.of(4L, 9L), List.of(), () -> PlantSheet.EMPTY);
        assertEquals(5, cache.builds());
    }

    /** The sheet's tag is written once a build: the same object while the key holds, the new sheet's after a rebuild. */
    @Test
    void theCacheWritesASheetsTagOnceABuild() {
        var cache = new PlantSheet.Cache();
        var sheet = new PlantSheet(List.of(new PlantSheet.Tile("V-0001", "4", "", "drum", null, Params.none(), List.of(4L), "", 0, 0, false, List.of())), List.of(), 0);
        cache.get(List.of(1L), () -> PlantSheet.EMPTY);
        var empty = cache.saved();
        assertEquals(PlantSheet.EMPTY.save(), empty);
        cache.get(List.of(1L), () -> sheet);
        assertSame(empty, cache.saved());
        cache.get(List.of(2L), () -> sheet);
        assertEquals(sheet.save(), cache.saved());
        assertSame(cache.saved(), cache.saved());
    }

    /** The words a publication sends replace a tile's state and name and its parts' states; a tile they do not name keeps its own. */
    @Test
    void thePublicationsWordsGoOverTheCachedSheet() {
        var parts = List.of(new PlantSheet.Part("reflux_pump", 0, List.of(11L), List.of("P-0011"), ""));
        var tiles = List.of(new PlantSheet.Tile("COL", "1,2,3", "", "column", null, Params.none(), List.of(10L, 11L), "", 0, 0, false, parts),
                new PlantSheet.Tile("V-0001", "4", "", "drum", null, Params.none(), List.of(4L), "no_design", 0, 0, false, List.of()));
        var sheet = new PlantSheet(tiles, List.of(), 0);
        var words = new net.minecraft.nbt.ListTag();
        var w = new net.minecraft.nbt.CompoundTag();
        w.putString("key", "1,2,3");
        w.putString("name", "Crude column");
        var p = new net.minecraft.nbt.CompoundTag();
        p.putString("slot", "reflux_pump:0");
        p.putString("state", "failed");
        var ps = new net.minecraft.nbt.ListTag();
        ps.add(p);
        w.put("parts", ps);
        words.add(w);
        var merged = sheet.withWords(words);
        assertEquals("Crude column", merged.tiles().get(0).name());
        assertEquals("failed", merged.tiles().get(0).parts().get(0).state());
        assertEquals("no_design", merged.tiles().get(1).state());
    }
}
