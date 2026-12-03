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
import com.wormzjl.icheme.science.flowsheet.Params;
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
