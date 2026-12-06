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
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;

/** The display wall's painter (control system brief 20, step 4): the mirrored pages stay inside the wall, the geometry cache, the zoom. */
class WallPainterTest {
    static final HeatControlColumn.Texts T = (key, args) -> key;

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

    /** The plant with two bubbles' values, one in an alarm not acknowledged with the alarm line. */
    static WallView view(boolean alarm) {
        var shown = Map.of("lt", new PlantOverlay.Shown("81.0 %", alarm ? 2 : 0), "pt", new PlantOverlay.Shown("9.60 bar", 0));
        return new WallView(plant(), shown, alarm ? "1 alarm not acknowledged: LT-0001 LEVEL HIGH" : "", null);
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
        assertTrue(WallPainter.mirror(c, PanelSkin.DARK, view(false), display, 2, 1, units, T).isEmpty());
        var texts = c.free.stream().map(Recording.Drawn::text).filter(java.util.Objects::nonNull).toList();
        assertTrue(texts.contains("2  PT-101 (bar)"));
        assertTrue(texts.containsAll(List.of("1", "2")));
        assertFalse(texts.contains("200000"));

        var target = new Recording();
        var nativeText = ScaledCanvas.withNativeText(target, .5);
        var details = new WallDetails.Capture(64);
        WallPainter.mirror(nativeText, PanelSkin.DARK, view(false), display, 16, 10, units, T,
                null, details::stroke, null);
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
        WallPainter.mirror(ScaledCanvas.withNativeText(target, .5), PanelSkin.DARK, view(false),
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

        WallPainter.mirror(target, PanelSkin.DARK, view(false), display, 2, 1, ProgramUnits.SI, T);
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
        var clear = view(false);
        var alarm = view(true);
        assertNotSame(clear.plant(), alarm.plant());
        assertEquals(clear.plant(), alarm.plant());

        var cache = new WallPainter.LayoutCache();
        var canvas = new Recording();
        var first = WallPainter.mirror(canvas, PanelSkin.DARK, clear, display, 7, 4, ProgramUnits.SI, T, cache, null, null);
        var geometry = cache.resolve(clear.plant(), canvas.measure());
        var next = WallPainter.mirror(canvas, PanelSkin.DARK, alarm, display, 7, 4, ProgramUnits.SI, T, cache, null, null);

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
    void theZoomIsNeverUnderAHalfNorOverTwo() {
        var box = new Rect(2, 40, 94, 86);
        assertEquals(WallPainter.LEAST, WallPainter.zoom(box, new Rect(0, 0, 5000, 3000)), "a large sheet is cut at its middle");
        assertEquals(WallPainter.MOST, WallPainter.zoom(box, new Rect(0, 0, 10, 10)));
        assertEquals(1, WallPainter.zoom(box, null));
        assertEquals((86 - 12) / 148.0, WallPainter.zoom(box, new Rect(0, 0, 100, 148)), 1e-12);
    }
    @Test
    void theLinkedWallDrawsTheConsolesValuesInAStripAtItsRight() {
        var display = new CompoundTag();
        var screen = new CompoundTag();
        screen.putString("tab", "FLOWSHEET");
        display.put("screen", screen);
        var values = List.of(new ValueStrip.Readout("lt", "LT-0001", "LEVEL HIGH", "Drum level", "4.05", "m", .81, 2),
                new ValueStrip.Readout("pt", "PT-0002", "", "Reflux discharge", "9.60", "bar", Double.NaN, 0),
                new ValueStrip.Readout("gone", "No longer on this console's data network", "", "", "—", "", Double.NaN, 1));
        var base = view(true);
        var view = new WallView(base.plant(), base.shown(), base.alarm(), null, values);
        for (var size : new int[][]{{5, 3}, {2, 1}}) {
            int w = size[0] * WallPainter.CELL, h = size[1] * WallPainter.CELL, strip = ValueStrip.wallWidth(w);
            var c = new Recording();
            var hits = WallPainter.mirror(c, PanelSkin.DARK, view, display, size[0], size[1], ProgramUnits.SI, T);
            var readouts = hits.stream().filter(hit -> hit.kind() == WallPainter.Kind.READOUT).toList();
            assertEquals(List.of("lt", "pt", "gone"), readouts.stream().map(WallPainter.Hit::key).toList(), size[0] + " by " + size[1]);
            for (var r : readouts) assertTrue(r.rect().x() >= w - strip && r.rect().right() <= w && r.rect().bottom() <= h);
            for (var hit : hits)
                if (hit.kind() != WallPainter.Kind.READOUT) assertTrue(hit.rect().right() <= w - strip, "the sheet stays left of the strip");
            for (var d : c.free)
                if (d.text() != null && d.x0() >= w - strip) assertTrue(d.x1() <= w && d.y1() <= h, d.text());
        }
        var plain = WallPainter.mirror(new Recording(), PanelSkin.DARK, base, display, 5, 3, ProgramUnits.SI, T);
        assertTrue(plain.stream().noneMatch(hit -> hit.kind() == WallPainter.Kind.READOUT), "no values: no strip");
    }
}
