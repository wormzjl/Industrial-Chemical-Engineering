package com.wormzjl.icheme.client.gui.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.flowsheet.SheetLayout;
import com.wormzjl.icheme.client.gui.flowsheet.Symbol;
import com.wormzjl.icheme.client.gui.flowsheet.Tiles;
import com.wormzjl.icheme.runtime.control.PlantBubbles;
import com.wormzjl.icheme.runtime.control.PlantKinds;
import com.wormzjl.icheme.runtime.control.PlantSheet;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.Port;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The plant sheet on the client (batch 2026-12-01-control-system, brief 13 step 5, sections 5.2, 5.3 and 7a): the plant as a sheet
 * (variants, placeholders, pills), the default places off each other, where bubbles stand (off tiles, pills, a column's parts and
 * each other), the signal lines, what a press picks (a member's part, the column's tower), and every block port a run may meet.
 */
class PlantOverlayTest {
    static final Measure M = Measure.fixed(6);

    static PlantSheet.Tile tile(String id, PlantKinds.Kind kind, Params params, List<Long> hosts, int x, int y, boolean placed, List<PlantSheet.Part> parts) {
        return new PlantSheet.Tile(id, id, "", kind.type(), kind.variant(), params, hosts, "", x, y, placed, parts);
    }

    static final ColumnTrays TRAYS = new ColumnTrays(20, 10, List.of(5, 9), List.of(18), List.of(new ColumnTrays.Pumparound(4, 2), new ColumnTrays.Pumparound(8, 6)),
            new ColumnComponents(ColumnComponents.Condenser.EXCHANGER, ColumnComponents.Pump.STANDARD, List.of(ColumnComponents.Pump.STANDARD, ColumnComponents.Pump.STANDARD), true, true));

    static PlantSheet plant() {
        var parts = List.of(new PlantSheet.Part("column", 0, List.of(10L), List.of("COL-0010"), ""), new PlantSheet.Part("reflux_pump", 0, List.of(11L), List.of("P-0011"), "running"));
        var tiles = List.of(
                tile("COL-0010", PlantKinds.COLUMN, ColumnDoor.drawn(TRAYS), List.of(10L, 11L), 0, 0, false, parts),
                tile("V-0001", PlantKinds.structure(EquipmentShape.Kind.DRUM, true, null), Params.none(), List.of(1L), 280, 0, false, List.of()),
                tile("R-0002", PlantKinds.Kind.PLACEHOLDER, Params.none(), List.of(2L), 280, 140, true, List.of()));
        var streams = List.of(new PlantSheet.Stream("7", new PlantSheet.End("COL-0010", "distillate", ""), new PlantSheet.End("V-0001", "in", ""), 7),
                new PlantSheet.Stream("8", new PlantSheet.End("V-0001", "oil", ""), PlantSheet.End.open("Storage"), 8),
                new PlantSheet.Stream("9", PlantSheet.End.open("Feed"), new PlantSheet.End("R-0002", "feed", ""), 9));
        return new PlantSheet(tiles, streams, 0);
    }

    @Test
    void thePlantIsASheetWithItsVariantsPlaceholdersAndPills() {
        var sheet = PlantOverlay.sheet(plant(), M);
        assertEquals(PlantOverlay.PLACEHOLDER, sheet.units().stream().filter(u -> u.id().equals("R-0002")).findFirst().orElseThrow().type());
        var layout = SheetLayout.of(sheet, M);
        assertEquals(Symbol.LYING, layout.box("V-0001").symbol(), "a lying drum by its variant");
        assertTrue(layout.box("R-0002").placeholder());
        assertTrue(layout.box("COL-0010").column());
        assertNotNull(layout.line("8").end(), "an open end is a pill");
        assertNotNull(layout.line("9").start());
        assertNotNull(layout.place("COL-0010", "distillate"));
    }

    @Test
    void aMovedAndRenamedOutletKeepsItsNozzleAndRoutesAroundEquipment() {
        var source = tile("V-0001", PlantKinds.structure(EquipmentShape.Kind.DRUM, false, null),
                Params.none(), List.of(1L), 40, 100, true, List.of());
        var outlet = new PlantSheet.Stream("8", new PlantSheet.End(source.id(), "oil", ""), PlantSheet.End.open("Oil"), 8);
        var before = PlantOverlay.layout(new PlantSheet(List.of(source), List.of(outlet), 0), M);
        var nozzle = before.place(source.id(), "oil");
        var blocker = new PlantSheet.Tile("FLARE", "FLARE", "", "flare", null,
                Params.none(), List.of(2L), "", nozzle.x() + 1, 115, true, List.of());
        int movedX = 280, movedY = nozzle.y();
        var moved = outlet.withPresentation("Oil to storage", List.of(new Flowsheet.Point(movedX, movedY)));
        var plant = new PlantSheet(List.of(source, blocker), List.of(moved), 0);
        var layout = PlantOverlay.layout(plant, M);
        var drawn = layout.line(moved.id());

        assertArrayEquals(new int[]{nozzle.x(), nozzle.y()}, drawn.at(true));
        assertEquals(movedX, drawn.end().x());
        assertEquals(movedY, drawn.end().y());
        assertEquals("Oil to storage", drawn.end().text());
        assertEquals(PlantOverlay.pick(moved), PlantOverlay.pick(layout, new PlantOverlay.Overlay(List.of(), List.of()),
                plant, movedX, movedY, 1));
        var box = layout.box(blocker.id()).rect();
        assertTrue(box.y() < movedY && movedY < box.bottom(), "the straight path would hit the flare");
        int[] points = drawn.points();
        boolean detour = false;
        for (int i = 1; i < points.length; i += 2)
            if (points[i] <= box.y() || points[i] >= box.bottom()) detour = true;
        assertTrue(detour, "moving the pill must keep the automatic route active");
    }

    @Test
    void aPhysicalPipeStaysOnItsNamedNozzlesWhenItsArrowDisagreesWithTheModel() {
        var drum = PlantKinds.structure(EquipmentShape.Kind.DRUM, true, null);
        var cooler = PlantKinds.structure(EquipmentShape.Kind.AIR_COOLER, true, null);
        var a = tile("V-0001", drum, Params.none(), List.of(1L), 0, 0, true, List.of());
        var b = tile("V-0002", drum, Params.none(), List.of(2L), 280, 0, true, List.of());
        var bank = tile("AC-0003", cooler, Params.none(), List.of(3L), 560, 0, true, List.of());
        var rigid = new PlantSheet.Stream("71", new PlantSheet.End(a.id(), "oil", ""), new PlantSheet.End(b.id(), "oil", ""), 71);
        var flexible = new PlantSheet.Stream("72", new PlantSheet.End(a.id(), "in", ""), new PlantSheet.End(bank.id(), "b", ""), 72);
        var opposed = new PlantSheet.Stream("73", new PlantSheet.End(b.id(), "gas", ""), new PlantSheet.End(bank.id(), "a", ""), 73);
        var unknown = new PlantSheet.Stream("74", new PlantSheet.End(a.id(), "gas", ""), new PlantSheet.End(bank.id(), "missing", ""), 74);
        var plant = new PlantSheet(List.of(a, b, bank), List.of(rigid, flexible, opposed, unknown), 0);

        var layout = PlantOverlay.layout(plant, M);
        assertPipeEnds(layout, rigid);
        assertPipeEnds(layout, flexible);
        assertPipeEnds(layout, opposed);
        assertTrue(layout.line(unknown.id()).end().lost(), "a genuinely missing nozzle stays a lost end");

        var simulator = SheetLayout.of(layout.sheet(), M);
        assertTrue(simulator.line(rigid.id()).end().lost(), "the simulator still checks its model direction");
        assertTrue(simulator.line(flexible.id()).start().lost());
        assertTrue(simulator.line(opposed.id()).end().lost(), "the simulator still assigns opposite passage roles");
    }

    private static void assertPipeEnds(SheetLayout layout, PlantSheet.Stream stream) {
        var line = layout.line(stream.id());
        assertNull(line.start());
        assertNull(line.end());
        var start = layout.place(stream.from().tile(), stream.from().port());
        var end = layout.place(stream.to().tile(), stream.to().port());
        assertTrue(start.held());
        assertTrue(end.held());
        assertArrayEquals(new int[]{start.x(), start.y()}, line.at(true));
        assertArrayEquals(new int[]{end.x(), end.y()}, line.at(false));
    }

    @Test
    void fittedVesselAuxiliaryNozzlesHaveTheirOwnCrownConnections() {
        var drum = PlantKinds.structure(EquipmentShape.Kind.DRUM, true, null);
        var sphere = PlantKinds.structure(EquipmentShape.Kind.SPHERE, false, null);
        for (var kind : List.of(drum, sphere)) {
            var vessel = tile("V-0010", kind, Params.none(), List.of(10L), 0, 0, true, List.of());
            var unused = tile("V-0020", kind, Params.none(), List.of(20L), 140, 0, true, List.of());
            var ordinary = new PlantSheet.Stream("81", new PlantSheet.End(vessel.id(), "gas", ""), PlantSheet.End.open("Process gas"), 81);
            var blanket = new PlantSheet.Stream("82", PlantSheet.End.open("Nitrogen"), new PlantSheet.End(vessel.id(), "blanket", ""), 82);
            var relief = new PlantSheet.Stream("83", new PlantSheet.End(vessel.id(), "relief", ""), PlantSheet.End.open("Flare"), 83);
            var plant = new PlantSheet(List.of(vessel, unused), List.of(ordinary, blanket, relief), 0);
            var layout = PlantOverlay.layout(plant, M);
            var gas = layout.place(vessel.id(), "gas");
            var input = layout.place(vessel.id(), "blanket");
            var output = layout.place(vessel.id(), "relief");

            assertEquals(Port.Direction.IN, input.direction());
            assertEquals(Port.Direction.OUT, output.direction());
            assertTrue(input.held() && output.held() && gas.held());
            assertEquals(SheetLayout.Side.TOP, input.side());
            assertEquals(SheetLayout.Side.TOP, output.side());
            assertTrue(input.x() < gas.x() && gas.x() < output.x());
            assertArrayEquals(new int[]{gas.x(), gas.y()}, layout.line(ordinary.id()).at(true));
            assertArrayEquals(new int[]{input.x(), input.y()}, layout.line(blanket.id()).at(false));
            assertArrayEquals(new int[]{output.x(), output.y()}, layout.line(relief.id()).at(true));
            assertEquals(input, layout.at(input.x(), input.y(), .2).place());
            assertEquals(gas, layout.at(gas.x(), gas.y(), .2).place());
            assertEquals(output, layout.at(output.x(), output.y(), .2).place());
            assertNull(layout.place(unused.id(), "blanket"));
            assertNull(layout.place(unused.id(), "relief"));

            var simulator = SheetLayout.of(layout.sheet(), M);
            assertNull(simulator.place(vessel.id(), "blanket"));
            assertNull(simulator.place(vessel.id(), "relief"));
        }
    }

    @Test
    void zoomedOutSelectionPicksTheActualPipeNozzleBesideAnEarlierTile() {
        var drum = PlantKinds.structure(EquipmentShape.Kind.DRUM, true, null);
        var source = tile("V-0001", drum, Params.none(), List.of(1L), 0, 0, true, List.of());
        int outletX = PlantOverlay.layout(new PlantSheet(List.of(source), List.of(), 0), M).place(source.id(), "oil").x();
        var adjacent = tile("V-0002", drum, Params.none(), List.of(2L), outletX + 8, 0, true, List.of());
        var target = tile("V-0003", drum, Params.none(), List.of(3L), 280, 100, true, List.of());
        var run = new PlantSheet.Stream("74", new PlantSheet.End(source.id(), "oil", ""), new PlantSheet.End(target.id(), "in", ""), 74);
        var plant = new PlantSheet(List.of(adjacent, source, target), List.of(run), 0);
        var layout = PlantOverlay.layout(plant, M);

        var outlet = layout.place(source.id(), "oil");
        var inlet = layout.place(target.id(), "in");
        assertArrayEquals(new int[]{outlet.x(), outlet.y()}, layout.line(run.id()).at(true));
        assertArrayEquals(new int[]{inlet.x(), inlet.y()}, layout.line(run.id()).at(false));
        assertEquals(outlet, layout.at(outlet.x(), outlet.y(), .2).place());
        assertEquals(new PlantOverlay.Pick("tile", source.id(), ""),
                PlantOverlay.pick(layout, new PlantOverlay.Overlay(List.of(), List.of()), plant, outlet.x(), outlet.y(), .2));
    }

    @Test
    void everyBlockPortARunLeavingAnAssemblyMeetsHasAPlaceOnTheSheet() {
        var tile = tile("COL-0010", PlantKinds.COLUMN, ColumnDoor.drawn(TRAYS), List.of(10L), 0, 0, false, List.of());
        var layout = SheetLayout.of(PlantOverlay.sheet(new PlantSheet(List.of(tile), List.of(), 0), M), M);
        for (var port : List.of("overhead", "water", "distillate", "feed", "bottoms", "steam/1", "draw/1", "draw/2", "condenser_a", "condenser_b",
                "reboiler_a", "reboiler_b", "pa/1/a", "pa/1/b", "pa/2/a", "pa/2/b", "motive"))
            assertNotNull(layout.place("COL-0010", port), port);
    }

    @Test
    void defaultPlacesThatMeetMoveRightAndThePlayersStay() {
        var a = tile("V-0001", PlantKinds.structure(EquipmentShape.Kind.DRUM, false, null), Params.none(), List.of(1L), 0, 0, false, List.of());
        var b = tile("V-0002", PlantKinds.structure(EquipmentShape.Kind.DRUM, false, null), Params.none(), List.of(2L), 0, 0, false, List.of());
        var c = tile("V-0003", PlantKinds.structure(EquipmentShape.Kind.DRUM, false, null), Params.none(), List.of(3L), 0, 0, true, List.of());
        var sheet = PlantOverlay.sheet(new PlantSheet(List.of(a, b, c), List.of(), 0), M);
        var units = new java.util.HashMap<String, int[]>();
        for (var u : sheet.units()) units.put(u.id(), new int[]{u.x(), u.y()});
        assertArrayEquals(new int[]{0, 0}, units.get("V-0003"), "the player's place stays");
        assertTrue(units.get("V-0001")[0] > 0 && units.get("V-0001")[0] % PlantOverlay.STEP == 0, "moved right in 28 px steps");
        assertTrue(units.get("V-0002")[0] > units.get("V-0001")[0]);
        var layout = SheetLayout.of(sheet, M);
        var boxes = layout.boxes();
        for (int i = 0; i < boxes.size(); i++)
            for (int j = i + 1; j < boxes.size(); j++) assertFalse(PlantOverlay.meet(boxes.get(i).rect(), boxes.get(j).rect()), "no two tiles meet");
    }

    @Test
    void bubblesMissTilesPillsAColumnsPartsAndEachOtherAndSignalLinesJoinThem() {
        var plant = plant();
        var layout = SheetLayout.of(PlantOverlay.sheet(plant, M), M);
        var bubbles = new ArrayList<PlantBubbles.Bubble>();
        bubbles.add(new PlantBubbles.Bubble("LT-0001", "lt", false, "LT", "", new PlantBubbles.Anchor("V-0001", "", "", ""), List.of(), List.of()));
        bubbles.add(new PlantBubbles.Bubble("PT-0002", "pt", false, "PT", "", new PlantBubbles.Anchor("COL-0010", "", "reflux_pump:0", ""), List.of(), List.of()));
        bubbles.add(new PlantBubbles.Bubble("FT-0003", "ft", false, "FT", "", new PlantBubbles.Anchor("", "8", "", ""), List.of(), List.of()));
        bubbles.add(new PlantBubbles.Bubble("TT-0004", "tt", false, "TT", "", new PlantBubbles.Anchor("COL-0010", "", "column:0", ""), List.of(), List.of()));
        var lic = new PlantBubbles.Bubble("LIC-0001", "lic", true, "LIC", "", new PlantBubbles.Anchor("COL-0010", "", "reflux_pump:0", ""), List.of("lt"),
                List.of(new PlantBubbles.Anchor("COL-0010", "", "reflux_pump:0", "")));
        bubbles.add(lic);
        var overlay = PlantOverlay.place(layout, bubbles, b -> 40);
        assertEquals(5, overlay.bubbles().size());
        var blocked = new ArrayList<Rect>();
        for (var box : layout.boxes()) {
            if (box.block() != null) for (var p : box.block().parts()) blocked.add(p.rect());
            else blocked.add(box.rect());
        }
        for (var l : layout.lines()) {
            if (l.start() != null) blocked.add(l.start().rect());
            if (l.end() != null) blocked.add(l.end().rect());
        }
        var placed = overlay.bubbles();
        for (int i = 0; i < placed.size(); i++) {
            for (var r : blocked) assertFalse(PlantOverlay.meet(placed.get(i).box(), r), placed.get(i).bubble().id() + " meets " + r);
            for (int j = i + 1; j < placed.size(); j++) assertFalse(PlantOverlay.meet(placed.get(i).box(), placed.get(j).box()));
        }
        assertEquals(2, overlay.signals().size(), "from its reading, to its output's part");
        assertTrue(overlay.signals().stream().anyMatch(PlantOverlay.Signal::arrow));
    }

    /**
     * On the three bundled sample plants, an instrument on every tile and every stream and a controller on every pump: no bubble's
     * box or label meets a tile's tag or a pill, and a label that crosses a line (a stream's or a column frame's edge) is backed (review of brief 13).
     */
    @Test
    void onTheSamplePlantsNoBubbleStandsOnATagOrAPill() {
        var examples = com.wormzjl.icheme.client.gui.flowsheet.FlowsheetExamples.read(name -> PlantOverlayTest.class.getResourceAsStream("/" + name));
        assertEquals(3, examples.size(), "the bundled sample plants");
        for (var example : examples) {
            var flowsheet = example.sheet();
            assertNotNull(flowsheet, example.stem() + ": " + example.refused());
            var tiles = new ArrayList<PlantSheet.Tile>();
            long host = 1;
            for (var u : flowsheet.units())
                tiles.add(new PlantSheet.Tile(u.id(), u.id(), "", u.type(), null, u.params(), List.of(host++), "", u.x(), u.y(), true, List.of()));
            var streams = new ArrayList<PlantSheet.Stream>();
            long pipe = 1000;
            for (var st : flowsheet.streams())
                streams.add(new PlantSheet.Stream(st.id(), st.from() == null ? PlantSheet.End.open(st.name()) : new PlantSheet.End(st.from().unit(), st.from().port(), ""),
                        st.to() == null ? PlantSheet.End.open(st.name()) : new PlantSheet.End(st.to().unit(), st.to().port(), ""), pipe++));
            var plant = new PlantSheet(tiles, streams, 0);
            var layout = SheetLayout.of(PlantOverlay.sheet(plant, M), M);
            var bubbles = new ArrayList<PlantBubbles.Bubble>();
            int n = 0;
            for (var t : tiles) {
                bubbles.add(new PlantBubbles.Bubble(String.format("PT-%04d", ++n), "i" + n, false, "PT", "", new PlantBubbles.Anchor(t.id(), "", "", ""), List.of(), List.of()));
                if (t.type().equals("pump"))
                    bubbles.add(new PlantBubbles.Bubble(String.format("FIC-%04d", ++n), "c" + n, true, "FIC", "", new PlantBubbles.Anchor(t.id(), "", "", ""), List.of(),
                            List.of(new PlantBubbles.Anchor(t.id(), "", "", ""))));
            }
            for (var s : streams)
                bubbles.add(new PlantBubbles.Bubble(String.format("FT-%04d", ++n), "s" + n, false, "FT", "", new PlantBubbles.Anchor("", s.id(), "", ""), List.of(), List.of()));
            var overlay = PlantOverlay.place(layout, bubbles, b -> M.width(b.id()));
            var avoid = new ArrayList<Rect>();
            for (var box : layout.boxes()) if (!box.unit().name().isEmpty()) avoid.add(layout.tag(box));
            for (var l : layout.lines()) {
                if (l.start() != null) avoid.add(l.start().rect());
                if (l.end() != null) avoid.add(l.end().rect());
            }
            for (var p : overlay.bubbles()) {
                for (var r : avoid) {
                    assertFalse(PlantOverlay.meet(p.box(), r), example.stem() + ": " + p.bubble().id() + "'s bubble meets " + r);
                    assertFalse(PlantOverlay.meet(p.label(), r), example.stem() + ": " + p.bubble().id() + "'s label meets " + r);
                }
                assertEquals(PlantOverlay.crosses(p.label(), layout), p.backed(), p.bubble().id() + ": backed where it crosses a line");
                // Fit shows it: the bounds Fit takes hold every bubble and its label.
                var fit = PlantOverlay.bounds(layout.bounds(), overlay);
                assertTrue(fit.x() <= p.box().x() && fit.y() <= p.box().y() && fit.right() >= p.box().right() && fit.bottom() >= p.box().bottom()
                        && fit.right() >= p.label().right() && fit.bottom() >= p.label().bottom(), p.bubble().id() + ": inside what Fit shows");
            }
            // A column's frame edge is a line a label is backed on (the render's TT-0102 stood on one).
            for (var box : layout.boxes())
                if (box.column()) assertTrue(PlantOverlay.crosses(new Rect(box.rect().x() - 2, box.rect().y() + box.rect().h() / 2, 4, 4), layout), example.stem() + ": a frame edge");
        }
    }

    /** A loop's lines show at all times, so they go round the equipment; a program's, which reads and moves many things, only while it or its reading is picked. */
    @Test
    void aLoopsLinesGoRoundTheEquipmentAndAProgramsShowWhilePicked() {
        var drum = PlantKinds.structure(EquipmentShape.Kind.DRUM, true, null);
        var tiles = List.of(tile("V-0001", drum, Params.none(), List.of(1L), 0, 0, true, List.of()), tile("V-0002", drum, Params.none(), List.of(2L), 140, 0, true, List.of()),
                tile("V-0003", drum, Params.none(), List.of(3L), 280, 0, true, List.of()));
        var layout = PlantOverlay.layout(new PlantSheet(tiles, List.of(), 0), M);
        var from = new PlantBubbles.Anchor("V-0001", "", "", "");
        var to = new PlantBubbles.Anchor("V-0003", "", "", "");
        var overlay = PlantOverlay.place(layout, List.of(new PlantBubbles.Bubble("LT-0001", "lt", false, "LT", "", from, List.of(), List.of()),
                new PlantBubbles.Bubble("LIC-0001", "lic", true, "LIC", "", to, List.of("lt"), List.of(to)),
                new PlantBubbles.Bubble("LC-0002", "xc", true, PlantBubbles.PROGRAM, "", to, List.of("lt"), List.of(to))), b -> 40);
        assertEquals(4, overlay.signals().size());
        for (var signal : overlay.signals()) {
            boolean program = signal.controller().equals("xc");
            assertEquals(!program, signal.shown(null));
            assertTrue(signal.shown(signal.controller()));
            assertEquals(!program || !signal.reading().isEmpty(), signal.shown("lt"));
            int[] p = signal.points();
            if (!program) for (int i = 0; i + 3 < p.length; i += 2)
                for (var box : layout.boxes()) assertFalse(PlantOverlay.meet(PlantOverlay.grow(box.rect(), -1), new Rect(Math.min(p[i], p[i + 2]), Math.min(p[i + 1], p[i + 3]),
                        Math.abs(p[i + 2] - p[i]) + 1, Math.abs(p[i + 3] - p[i + 1]) + 1)), box.unit().id());
        }
    }

    @Test
    void aPressOnAPartPicksTheMemberAndOnTheTowerTheColumn() {
        var plant = plant();
        var layout = SheetLayout.of(PlantOverlay.sheet(plant, M), M);
        var overlay = new PlantOverlay.Overlay(List.of(), List.of());
        var block = layout.box("COL-0010").block();
        var pump = block.parts().stream().filter(p -> p.slot().part().equals("reflux_pump")).findFirst().orElseThrow();
        var pick = PlantOverlay.pick(layout, overlay, plant, pump.x(), pump.y(), 1);
        assertEquals(new PlantOverlay.Pick("member", "COL-0010", "reflux_pump:0"), pick);
        var tower = block.parts().stream().filter(p -> p.slot().part().equals("column")).findFirst().orElseThrow();
        var r = tower.rect();
        assertEquals(new PlantOverlay.Pick("tile", "COL-0010", ""), PlantOverlay.pick(layout, overlay, plant, r.x() + r.w() / 2.0, r.y() + r.h() / 2.0, 1));
        // A part the report does not hold (the receiver here) picks the column.
        var receiver = block.parts().stream().filter(p -> p.slot().part().equals("receiver")).findFirst().orElseThrow();
        assertEquals("tile", PlantOverlay.pick(layout, overlay, plant, receiver.x(), receiver.y(), 1).kind());
        assertNotNull(Tiles.symbol("column"));
    }
}
