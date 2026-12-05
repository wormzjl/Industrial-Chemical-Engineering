package com.wormzjl.icheme.client.gui.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScaledCanvas;
import com.wormzjl.icheme.runtime.control.PlantBubbles;
import com.wormzjl.icheme.runtime.control.PlantSheet;
import com.wormzjl.icheme.runtime.control.WallFacts;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;

/** The display wall's painter (control system brief 20, step 4): what it draws stays inside the wall, the hit list, the bar, the zoom. */
class WallPainterTest {
    static final HeatControlColumn.Texts T = (key, args) -> key;
    static final int[][] SIZES = {{2, 1}, {4, 2}, {7, 4}, {8, 5}};

    /** Records the texts and fills drawn outside a clip (a clipped drawing is cut to its clip by the canvas). */
    static final class Recording implements Canvas {
        record Drawn(double x0, double y0, double x1, double y1, int argb, String text) {}

        final List<Drawn> free = new ArrayList<>();
        final ArrayDeque<Rect> clips = new ArrayDeque<>();
        final Measure m;

        Recording() { this(Measure.fixed(6)); }
        Recording(Measure m) { this.m = m; }

        @Override
        public Measure measure() {
            return m;
        }

        @Override
        public void fill(int x0, int y0, int x1, int y1, int argb) {
            if (clips.isEmpty()) free.add(new Drawn(x0, y0, x1, y1, argb, null));
        }

        @Override
        public void text(String text, int x, int y, int argb) {
            text(text, x, y, 1, argb);
        }

        @Override
        public void text(String text, float x, float y, float scale, int argb) {
            if (clips.isEmpty() && !text.isEmpty()) free.add(new Drawn(x, y, x + m.width(text) * scale, y + m.height() * scale, argb, text));
        }

        @Override
        public void clip(Rect area) {
            clips.push(area);
        }

        @Override
        public void unclip() {
            clips.pop();
        }
    }

    static PlantBubbles.Bubble bubble(String id, String key, PlantBubbles.Anchor at) {
        return new PlantBubbles.Bubble(id, key, false, id.substring(0, id.indexOf('-')), "", at, List.of(), List.of());
    }

    /** PlantOverlayTest's plant (a column, a drum, a placeholder, three streams) with four instruments. */
    static PlantSheet plant() {
        var base = PlantOverlayTest.plant();
        var bubbles = List.of(
                bubble("LT-0001", "lt", new PlantBubbles.Anchor("V-0001", "", "", "")),
                bubble("PT-0002", "pt", new PlantBubbles.Anchor("COL-0010", "", "reflux_pump:0", "")),
                bubble("FT-0003", "ft", new PlantBubbles.Anchor("", "8", "", "")),
                bubble("TT-0004", "tt", new PlantBubbles.Anchor("COL-0010", "", "column:0", "")));
        return new PlantSheet(base.tiles(), base.streams(), 0, bubbles, Map.of(), Map.of());
    }

    /** Eight readouts (one with no span, one in an alarm not acknowledged, one with a long value), an alarm line and three alarms. */
    static WallView view(WallFacts.Layout layout, boolean alarm) {
        var readouts = new ArrayList<WallView.Readout>();
        String[] keys = {"lt", "pt", "ft", "tt", "a5", "a6", "a7", "a8"};
        for (int i = 0; i < keys.length; i++)
            readouts.add(new WallView.Readout(keys[i], "XT-000" + i, i == 0 ? "LEVEL HIGH" : "AUTO", "Reading number " + i + " with a long name",
                    i == 2 ? "123456.78" : "42.0", i == 3 ? "kmol/min" : "bar", i == 1 ? Double.NaN : i / 8.0, alarm && i == 0 ? 2 : 0));
        var alarms = alarm ? List.of(new WallView.Alarm("pt", "PT-0002 PRESSURE HIGH", true), new WallView.Alarm("lt", "LT-0001 LEVEL HIGH", false),
                new WallView.Alarm("", "LIC-0001 PROGRAM ALARM", false)) : List.<WallView.Alarm>of();
        var trend = new float[180];
        for (int i = 0; i < trend.length; i++) trend[i] = (float) Math.sin(i / 9.0);
        var shown = Map.of("lt", new PlantOverlay.Shown("81.0 %", alarm ? 2 : 0), "pt", new PlantOverlay.Shown("9.60 bar", 0));
        return new WallView("CRUDE UNIT 1 WITH A TITLE OF 32", layout, plant(), shown, readouts, alarm ? "1 alarm not acknowledged: LT-0001 LEVEL HIGH" : "",
                alarms, List.of(new TrendPlot.Line(trend, 0xFF79D6CE)), null);
    }

    @Test
    void theSmallLinkedWallShowsTheSelectedTrendScaleInDisplayUnits() {
        var display = new CompoundTag();
        var screen = new CompoundTag();
        screen.putString("tab", "TRENDS");
        screen.putInt("spanSeconds", 1800);
        var picked = UUID.randomUUID();
        screen.putUUID("trend", picked);
        display.put("screen", screen);
        var trend = new CompoundTag();
        var pens = new ListTag();
        for (int i = 0; i < 8; i++) {
            var reading = new CompoundTag();
            reading.putString("id", "PT-10" + i);
            reading.putString("unit", Sensor.Unit.ABSOLUTE_PASCAL.name());
            if (i == 1) reading.putUUID("instance", picked);
            reading.putIntArray("points", new int[]{Float.floatToIntBits(100_000f), Float.floatToIntBits(200_000f)});
            pens.add(reading);
        }
        trend.put("readings", pens);
        display.put("trends", trend);
        var c = new Recording();
        var units = new ProgramUnits(ProgramUnits.SI.temperature(), PressureUnit.BAR, ProgramUnits.SI.time());
        assertTrue(WallPainter.mirror(c, PanelSkin.DARK, view(WallFacts.Layout.PANES, false), display, 2, 1, units, T).isEmpty());
        var texts = c.free.stream().map(Recording.Drawn::text).filter(java.util.Objects::nonNull).toList();
        assertTrue(texts.contains("2  PT-101 (bar)"));
        assertTrue(texts.containsAll(List.of("1", "2")));
        assertFalse(texts.contains("200000"));

        var target = new Recording();
        var nativeText = ScaledCanvas.withNativeText(target, .5);
        var details = new WallDetails.Capture(64);
        WallPainter.mirror(nativeText, PanelSkin.DARK, view(WallFacts.Layout.PANES, false), display, 16, 10, units, T,
                null, details::stroke);
        assertEquals(8, details.finish().strokes().size());
        var title = target.free.stream().filter(draw -> "control.dcs.tab.trends".equals(draw.text())).findFirst().orElseThrow();
        var chartLabel = target.free.stream().filter(draw -> "2  PT-101 (bar)".equals(draw.text())).findFirst().orElseThrow();
        assertEquals(9, title.y1() - title.y0());
        assertTrue(chartLabel.y0() > title.y1());
        assertTrue(target.free.stream().filter(draw -> draw.text() != null).allMatch(draw -> draw.y1() <= 640));
    }

    @Test
    void theLinkedWallFitsLongLocalizedTagNamesBeforeTheirValuesWhenThereIsRoom() {
        var display = new CompoundTag();
        var screen = new CompoundTag();
        screen.putString("tab", "TAGS");
        display.put("screen", screen);
        var readings = new ListTag();
        var row = new CompoundTag();
        row.putString("id", "TT-102");
        row.putString("name", "Température de sortie de la section de convection");
        row.putString("unit", Sensor.Unit.KELVIN.name());
        row.putDouble("value", 359);
        readings.add(row);
        display.put("tags", readings);

        var target = new Recording();
        WallPainter.mirror(ScaledCanvas.withNativeText(target, .5), PanelSkin.DARK, view(WallFacts.Layout.PANES, false),
                display, 16, 10, ProgramUnits.SI, T);
        var name = target.free.stream().filter(d -> "TT-102 Température de sortie de la section de convection".equals(d.text()))
                .findFirst().orElseThrow();
        var value = target.free.stream().filter(d -> "359.0 K".equals(d.text())).findFirst().orElseThrow();
        assertEquals(name.y0(), value.y0());
        assertTrue(name.x1() < value.x0());
    }

    @Test
    void aOneRowWallStillFitsSevenTagsWithTheTallerFont() {
        var display = new CompoundTag();
        var screen = new CompoundTag();
        screen.putString("tab", "TAGS");
        display.put("screen", screen);
        var readings = new ListTag();
        for (int i = 0; i < 8; i++) {
            var row = new CompoundTag();
            row.putString("id", "PT-10" + i);
            readings.add(row);
        }
        display.put("tags", readings);
        var target = new Recording(new Measure() {
            @Override public int width(String text) { return 6 * text.length(); }
            @Override public int height() { return 12; }
        });

        WallPainter.mirror(target, PanelSkin.DARK, view(WallFacts.Layout.PANES, false), display, 2, 1, ProgramUnits.SI, T);
        var names = target.free.stream().filter(d -> d.text() != null && d.text().startsWith("PT-")).toList();
        assertEquals(7, names.size());
        assertTrue(names.getLast().y1() <= WallPainter.CELL);
    }

    @Test
    void theMirrorReusesGeometryAcrossLiveSnapshots() {
        var display = new CompoundTag();
        var screen = new CompoundTag();
        screen.putString("tab", "FLOWSHEET");
        display.put("screen", screen);
        var clear = view(WallFacts.Layout.SHEET_READINGS, false);
        var alarm = view(WallFacts.Layout.SHEET_READINGS, true);
        assertNotSame(clear.plant(), alarm.plant());
        assertEquals(clear.plant(), alarm.plant());

        var cache = new WallPainter.LayoutCache();
        var canvas = new Recording();
        var first = WallPainter.mirror(canvas, PanelSkin.DARK, clear, display, 7, 4, ProgramUnits.SI, T, cache);
        var geometry = cache.resolve(clear.plant(), canvas.measure());
        var next = WallPainter.mirror(canvas, PanelSkin.DARK, alarm, display, 7, 4, ProgramUnits.SI, T, cache);

        assertSame(geometry, cache.resolve(alarm.plant(), canvas.measure()));
        assertNotEquals(first, next, "the alarm line moves the sheet and hit boxes");
        assertEquals(WallPainter.mirror(new Recording(), PanelSkin.DARK, alarm, display, 7, 4, ProgramUnits.SI, T), next);
    }

    @Test
    void theMirroredLayoutFollowsPlantAndFontChanges() {
        var cache = new WallPainter.LayoutCache();
        var first = plant();
        var measure = Measure.fixed(6);
        var initial = cache.resolve(first, measure);
        var tiles = new ArrayList<>(first.tiles());
        var tile = tiles.getFirst();
        tiles.set(0, new PlantSheet.Tile(tile.id(), tile.key(), tile.name(), tile.type(), tile.variant(), tile.params(), tile.hosts(),
                tile.state(), tile.x() + 200, tile.y(), true, tile.parts()));
        var moved = new PlantSheet(tiles, first.streams(), first.hidden(), first.bubbles(), first.streamOf(), first.inner());
        var relocated = cache.resolve(moved, measure);

        assertNotSame(initial, relocated);
        assertNotEquals(initial.layout().box(tile.id()).rect(), relocated.layout().box(tile.id()).rect());
        cache.clear();
        var remeasured = cache.resolve(moved, Measure.fixed(12));
        assertNotSame(relocated, remeasured);
        assertTrue(remeasured.overlay().bubbles().getFirst().label().w() > relocated.overlay().bubbles().getFirst().label().w());
    }

    @Test
    void everyItemStaysInsideTheWallAtEachSize() {
        for (var size : SIZES)
            for (var layout : WallFacts.Layout.values())
                for (boolean alarm : new boolean[] {false, true}) {
                    var c = new Recording();
                    var hits = WallPainter.paint(c, PanelSkin.DARK, view(layout, alarm), size[0], size[1], T);
                    var wall = new Rect(0, 0, size[0] * WallPainter.CELL, size[1] * WallPainter.CELL);
                    String what = layout + " " + size[0] + "x" + size[1] + (alarm ? " alarm" : "");
                    assertFalse(hits.isEmpty(), what);
                    for (var hit : hits) assertTrue(hit.rect().inside(wall), what + ": " + hit);
                    for (var d : c.free)
                        assertTrue(d.x0() >= 0 && d.y0() >= 0 && d.x1() <= wall.w() + 1e-9 && d.y1() <= wall.h() + 1e-9, what + ": " + d);
                    // No two readouts or callouts meet; a readout's texts stay inside its box.
                    var boxes = hits.stream().filter(h -> h.kind() == WallPainter.Kind.READOUT).map(WallPainter.Hit::rect).toList();
                    for (int i = 0; i < boxes.size(); i++)
                        for (int j = i + 1; j < boxes.size(); j++) assertFalse(boxes.get(i).overlaps(boxes.get(j)), what + ": " + boxes.get(i) + " meets " + boxes.get(j));
                    for (var hit : hits) {
                        if (hit.kind() != WallPainter.Kind.READOUT) continue;
                        var r = hit.rect();
                        for (var d : c.free)
                            if (d.text() != null && r.contains(d.x0() + .5, d.y0() + .5))
                                assertTrue(d.x1() <= r.right() && d.y1() <= r.bottom(), what + ": " + d + " outside " + r);
                    }
                }
    }

    @Test
    void theHitListFindsEachTileBubbleAndReadout() {
        for (var layout : List.of(WallFacts.Layout.SHEET_READINGS, WallFacts.Layout.PANES)) {
            var hits = WallPainter.paint(new Recording(), PanelSkin.DARK, view(layout, true), 7, 4, T);
            var tiles = new HashSet<String>();
            for (var t : plant().tiles()) tiles.add(t.id());
            for (var hit : hits) {
                var r = hit.rect();
                boolean found = false;
                // Some point of the item finds it (a bubble may lie over part of a tile).
                for (int x = r.x(); x < r.right() && !found; x++)
                    for (int y = r.y(); y < r.bottom() && !found; y++) found = hit.equals(WallPainter.at(hits, x + .5, y + .5));
                assertTrue(found, layout + ": " + hit);
                if (hit.kind() == WallPainter.Kind.TILE) tiles.remove(hit.key());
            }
            assertEquals(java.util.Set.of(), tiles, layout + ": every tile is drawn and found");
            for (var key : List.of("lt", "pt", "ft", "tt"))
                assertTrue(hits.stream().anyMatch(h -> h.kind() == WallPainter.Kind.BUBBLE && h.key().equals(key)), layout + ": bubble " + key);
            int readouts = (int) hits.stream().filter(h -> h.kind() == WallPainter.Kind.READOUT).count();
            assertEquals(8, readouts, layout + ": every readout");
            assertTrue(hits.stream().anyMatch(h -> h.kind() == WallPainter.Kind.ALARM), layout + ": the alarm line or list");
        }
        // B: a callout beside each chosen reading's bubble on the sheet; the alarm line while an alarm is not acknowledged.
        var hits = WallPainter.paint(new Recording(), PanelSkin.DARK, view(WallFacts.Layout.SHEET_CALLOUTS, true), 7, 4, T);
        var callouts = hits.stream().filter(h -> h.kind() == WallPainter.Kind.READOUT).toList();
        var keys = callouts.stream().map(WallPainter.Hit::key).toList();
        assertTrue(keys.size() >= 3 && List.of("lt", "pt", "ft", "tt").containsAll(keys), "a callout a reading with a bubble, as many as find a free place: " + keys);
        for (var h : callouts) assertEquals(new Rect(h.rect().x(), h.rect().y(), WallPainter.CALLOUT_W, WallPainter.CALLOUT_H), h.rect());
        assertTrue(hits.stream().anyMatch(h -> h.kind() == WallPainter.Kind.ALARM));
        assertTrue(WallPainter.paint(new Recording(), PanelSkin.DARK, view(WallFacts.Layout.SHEET_CALLOUTS, false), 7, 4, T).stream()
                .noneMatch(h -> h.kind() == WallPainter.Kind.ALARM), "no alarm line with no alarm not acknowledged");
    }

    @Test
    void aCalloutStandsBesideItsBubbleAndNeverCoversAnother() {
        var area = new Rect(0, 0, 600, 300);
        var bubble = new Rect(291, 141, 18, 18);
        var right = WallPainter.callout(area, bubble, List.of(), List.of());
        assertEquals(new Rect(313, 129, WallPainter.CALLOUT_W, WallPainter.CALLOUT_H), right, "first to the right of the bubble");
        var left = WallPainter.callout(area, bubble, List.of(), List.of(right));
        assertEquals(new Rect(291 - 4 - WallPainter.CALLOUT_W, 129, WallPainter.CALLOUT_W, WallPainter.CALLOUT_H), left, "then to its left");
        var tile = new Rect(300, 100, 200, 100);
        var clear = WallPainter.callout(area, bubble, List.of(tile), List.of());
        assertFalse(clear.overlaps(tile), "a tile in the way is kept clear of where a place is free: " + clear);
        assertNull(WallPainter.callout(new Rect(0, 0, 240, 100), new Rect(111, 41, 18, 18), List.of(), List.of(new Rect(0, 0, 240, 100))),
                "no place free of callouts: none");
        assertNull(WallPainter.callout(new Rect(0, 0, 100, 30), new Rect(41, 6, 18, 18), List.of(), List.of()), "no room for a callout: none");
    }

    @Test
    void aReadoutWithNoSpanDrawsNoBar() {
        for (int h : new int[] {WallPainter.FULL, WallPainter.MEDIUM, WallPainter.SMALL}) {
            var spanned = new Recording();
            WallPainter.readout(spanned, new Rect(0, 0, 150, h), new WallView.Readout("k", "LT-1", "AUTO", "Level", "50.0", "%", .5, 0), new ArrayList<>());
            var none = new Recording();
            WallPainter.readout(none, new Rect(0, 0, 150, h), new WallView.Readout("k", "PT-1", "AUTO", "Pressure", "9.60", "bar", Double.NaN, 0), new ArrayList<>());
            assertEquals(spanned.free.stream().filter(d -> d.text() == null).count() - 3, none.free.stream().filter(d -> d.text() == null).count(),
                    "height " + h + ": the bar's track, fill and mark are the only difference");
            int markX = 4 + (int) Math.round(.5 * (150 - 8 - 2));
            assertTrue(spanned.free.stream().anyMatch(d -> d.text() == null && d.x0() == markX && d.x1() == markX + 2), "the mark at the value");
        }
    }

    @Test
    void theZoomIsNeverUnderAHalfNorOverTwo() {
        var box = new Rect(2, 40, 94, 86);
        assertEquals(WallPainter.LEAST, WallPainter.zoom(box, new Rect(0, 0, 5000, 3000)), "a large sheet is cut at its middle");
        assertEquals(WallPainter.MOST, WallPainter.zoom(box, new Rect(0, 0, 10, 10)));
        assertEquals(1, WallPainter.zoom(box, null));
        assertEquals((86 - 12) / 148.0, WallPainter.zoom(box, new Rect(0, 0, 100, 148)), 1e-12);
    }

    /** The framing drag's base (step 5): a part framed from the placement's view is shown whole in the sheet's area, zoomed in. */
    @Test
    void aFramedPartFromThePlacementShowsInTheSheetsArea() {
        for (var layout : WallFacts.Layout.values()) {
            var whole = view(layout, false);
            var p = WallPainter.placement(whole, 7, 4, Measure.fixed(6));
            assertNotNull(p, layout + ": a plant has a placement");
            var a = p.area();
            double x0 = p.view().designX(a.x() + a.w() * .3), y0 = p.view().designY(a.y() + a.h() * .3);
            double x1 = p.view().designX(a.x() + a.w() * .6), y1 = p.view().designY(a.y() + a.h() * .6);
            var framed = new Rect((int) x0, (int) y0, (int) (x1 - x0), (int) (y1 - y0));
            var part = new WallView(whole.title(), layout, whole.plant(), whole.shown(), whole.readouts(), whole.alarm(), whole.alarms(), whole.trends(), framed);
            var q = WallPainter.placement(part, 7, 4, Measure.fixed(6));
            assertEquals(a, q.area(), layout + ": the same area");
            assertTrue(q.view().zoom() > p.view().zoom() || q.view().zoom() == WallPainter.MOST, layout + ": framed is closer");
            assertTrue(q.view().canvasX(framed.x()) >= a.x() - 1 && q.view().canvasX(framed.right()) <= a.right() + 1, layout + ": the part whole across");
            assertTrue(q.view().canvasY(framed.y()) >= a.y() - 1 && q.view().canvasY(framed.bottom()) <= a.bottom() + 1, layout + ": the part whole down");
        }
        var empty = new WallView("", WallFacts.Layout.SHEET_READINGS, null, Map.of(), List.of(), "", List.of(), List.of(), null);
        assertNull(WallPainter.placement(empty, 2, 1, Measure.fixed(6)), "no plant, no placement");
    }
}
