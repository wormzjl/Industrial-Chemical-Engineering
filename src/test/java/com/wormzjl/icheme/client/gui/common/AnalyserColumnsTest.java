package com.wormzjl.icheme.client.gui.common;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.runtime.instrument.CompositionCard;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * A composition sensor's Analyser page (batch 2026-12-01-control-system, brief 12) on the gates of the gui-creation skill:
 * every text it names has its English line; at every width the window gives, for an editor and a reader, with one sensor
 * and with a pipe's two, the door's rows fit with nothing cut, their boxes and units in line and one widget a key; no widget
 * moves while the readings change; Use selected is off with no cell or a channel the sensor has; the card's table cuts and
 * overlaps nothing, wide or stacked, and every cell it shows is the pick at its place and ringed there.
 */
class AnalyserColumnsTest {
    private static final Measure M = Measure.fixed(6);
    private static final Function<String, String> NAMES = id -> id.equals("N-hexane") ? "n-hexane" : id.equals("Toluene") ? "toluene"
            : id.equals("N-decane") ? "n-decane" : id.equals("Water") ? "water" : id;
    private static final Sensor.Channel TOLUENE_OIL = new Sensor.Channel(Sensor.Subject.COMPOUND, Sensor.Phase.OIL, Sensor.Basis.VOLUME, "Toluene");
    private static final Sensor.Channel CUT = new Sensor.Channel(Sensor.Subject.WATER_CUT, Sensor.Phase.LIQUIDS, Sensor.Basis.VOLUME, "");
    private static final Sensor.Channel GAS = new Sensor.Channel(Sensor.Subject.PHASE, Sensor.Phase.GAS, Sensor.Basis.MASS, "");

    /** Sheet 14's card: four compounds in three phases, the same numbers in every basis. */
    static CompositionCard card(String availability) {
        var cells = List.of(List.<Double>of(.481, 0., .61), List.<Double>of(.124, 0., .042), List.<Double>of(.391, 0., .009),
                List.<Double>of(.004, 1., .339));
        var table = new CompositionCard.Table(cells, List.of(.713, .003, .284), .0042);
        return new CompositionCard(new UUID(1, 3), Sensor.SAMPLE_TAP, 9, "AT-0003", List.of(TOLUENE_OIL, CUT, GAS),
                List.of(List.of("FIC-0001"), List.of(), List.of()), List.of(List.of("Control room"), List.of(), List.of()), availability, 100,
                List.of("N-hexane", "Toluene", "N-decane", "Water"), List.of(table, table, table));
    }

    private static List<Sensor.Channel> draft(Sensor.Channel... set) {
        var out = new ArrayList<Sensor.Channel>(Arrays.asList(set));
        while (out.size() < Sensor.CHANNELS) out.add(null);
        return out;
    }

    private static List<Double> reads(Double... values) {
        var out = new ArrayList<Double>(Arrays.asList(values));
        while (out.size() < Sensor.CHANNELS) out.add(null);
        return out;
    }

    private static List<List<String>> who(List<String> first) {
        return List.of(first, List.of(), List.of(), List.of());
    }

    private static AnalyserColumns.Door door(boolean editor, boolean two, AnalyserColumns.Pick selected, Double reading) {
        return new AnalyserColumns.Door(two ? List.of("AT-0003", "AT-0012") : List.of("AT-0003"), 0, draft(TOLUENE_OIL, CUT, GAS),
                reads(reading, .0042, .00085), who(List.of("FIC-0001")), who(List.of("Control room")), selected, Sensor.Basis.VOLUME, editor, false);
    }

    private static List<AnalyserColumns.Door> doors() {
        var pick = new AnalyserColumns.Pick(Sensor.Subject.COMPOUND, Sensor.Phase.GAS, "N-hexane");
        var out = new ArrayList<AnalyserColumns.Door>();
        for (boolean editor : new boolean[]{true, false})
            for (boolean two : new boolean[]{false, true}) {
                out.add(door(editor, two, pick, .124));
                out.add(door(editor, two, null, null));
            }
        out.add(new AnalyserColumns.Door(List.of("AT-0003"), 0, draft(), reads(), who(List.of()), who(List.of()), null, Sensor.Basis.MOLE, true, true));
        return out;
    }

    /** The windows swept: the smallest GUI window to a wide one, in steps of 7; heights with them. */
    private static List<int[]> windows() {
        var out = new ArrayList<int[]>();
        for (int w = 320; w <= 1300; w += 7) out.add(new int[]{w, Math.max(240, w * 9 / 16)});
        out.add(new int[]{464, 254});
        return out;
    }

    @Test
    void everyTextThePageNamesHasItsEnglishLine() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var d : doors()) AnalyserColumns.rows(d, NAMES, texts);
        for (var availability : List.of("AVAILABLE", "NO_FLOW", "UNAVAILABLE"))
            for (var basis : Sensor.Basis.values()) AnalyserColumns.card(card(availability), basis, NAMES, 300, M, texts);
        AnalyserColumns.card(null, Sensor.Basis.VOLUME, NAMES, 300, M, texts);
        for (var phase : Sensor.Phase.values())
            for (var basis : Sensor.Basis.values()) AnalyserColumns.words(new Sensor.Channel(Sensor.Subject.COMPOUND, phase, basis, "Toluene"), NAMES, texts);
        for (var phase : CompositionCard.PHASES) AnalyserColumns.words(new Sensor.Channel(Sensor.Subject.PHASE, phase, Sensor.Basis.MASS, ""), NAMES, texts);
        AnalyserColumns.status("AT-0003", Sensor.SAMPLE_TAP, 3, true, texts);
        AnalyserColumns.status("", "pipe_north", 0, false, texts);
        // The keys the screen reads itself: the tab, the basis keys and their hint, Apply's hover, the replies.
        for (var key : List.of("fluid.analyser", "fluid.analyser.basis_key.mole", "fluid.analyser.basis_key.mass", "fluid.analyser.basis_key.volume",
                "fluid.analyser.basis_key.hint", "fluid.analyser.apply.hint"))
            texts.get(key);
        assertEquals(Set.of(), texts.missing);
    }

    @Test
    void theWordsAndTheNumbersAreWrittenOut() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        assertEquals("Toluene in the oil, by volume", AnalyserColumns.words(TOLUENE_OIL, NAMES, texts), "a capital first, whatever the compound's name");
        assertEquals("Water cut, by volume", AnalyserColumns.words(CUT, NAMES, texts));
        assertEquals("Gas share of all, by mass", AnalyserColumns.words(GAS, NAMES, texts));
        assertArrayEquals(new String[]{"12.4", "%"}, AnalyserColumns.reading(.124));
        assertArrayEquals(new String[]{"0.42", "%"}, AnalyserColumns.reading(.0042));
        assertArrayEquals(new String[]{"0.0", "%"}, AnalyserColumns.reading(0.));
        assertArrayEquals(new String[]{"100.0", "%"}, AnalyserColumns.reading(1.));
        assertArrayEquals(new String[]{"850", "ppm"}, AnalyserColumns.reading(.00085), "ppm below 0.1 %");
        assertArrayEquals(new String[]{"—", ""}, AnalyserColumns.reading(null));
        assertArrayEquals(new String[]{"0.10", "%"}, AnalyserColumns.reading(.0009996), "never 1000 ppm");
        assertEquals("850 ppm", AnalyserColumns.cell(.00085));
        assertEquals("AT-0003 on the sample tap. 3 of 4 channels set.", AnalyserColumns.status("AT-0003", Sensor.SAMPLE_TAP, 3, false, texts));
    }

    private static void gate(Column column, String at) {
        var bounds = column.bounds();
        var boxes = new HashSet<List<Integer>>();
        for (var p : column.rows()) {
            assertTrue(p.rect().x() >= bounds.x() && p.rect().right() <= bounds.right(), at);
            for (var t : p.texts()) assertTrue(M.width(t) <= p.rect().w(), at + ": a text cut: " + t);
            for (var s : p.slots().values()) assertTrue(s.inside(p.rect()) && s.w() >= 40, at + ": a widget " + s);
            if (p.row() instanceof Column.Group g) assertEquals(1, p.texts().size(), at + ": a plate in one line: " + g.title());
            if (p.row() instanceof Column.Reading r) assertTrue(r.unit().isEmpty() || p.texts().contains(r.unit()), at + ": a unit whole: " + r.unit());
            if (p.row() instanceof Column.Reading) {
                var box = p.slots().values().iterator().next();
                boxes.add(List.of(box.x(), box.w()));
                var unit = p.unitSlot();
                if (unit != null) assertTrue(p.unitWidth(M) <= unit.w(), at + ": a unit wider than its place: " + p.texts().getLast());
            }
        }
        assertTrue(boxes.size() <= 1, at + ": boxes out of line " + boxes);
        column.slots();
    }

    private static Map<String, Rect> widgets(Column column) {
        var out = new LinkedHashMap<String, Rect>();
        for (var p : column.rows())
            if (p.row() instanceof Column.Buttons || p.row() instanceof Column.Reading)
                for (var e : p.slots().entrySet()) assertNull(out.put(e.getKey(), e.getValue()), "one widget a key: " + e.getKey());
        return out;
    }

    @Test
    void theDoorFitsEveryWidthForAnEditorAndAReader() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var w : windows()) {
            var layout = AnalyserColumns.layout(w[0], w[1]);
            assertTrue(layout.door().right() < layout.glass().x() && layout.glass().right() <= w[0] - 8, w[0] + ": the door and the glass side by side");
            assertTrue(layout.glass().w() - DcsColumns.WELL_W >= 148, w[0] + ": a glass the table fits: " + layout.glass().w());
            for (int width : new int[]{layout.door().w(), layout.door().w() - ScrollView.BAR - 4})
                for (var d : doors()) {
                    var rows = AnalyserColumns.rows(d, NAMES, texts);
                    var column = Column.place(rows, 0, 0, width, M, Column.Metrics.COMPACT);
                    gate(column, w[0] + "x" + w[1] + " at " + width);
                    var keys = widgets(column).keySet();
                    for (int i = 0; i < Sensor.CHANNELS; i++) {
                        assertTrue(keys.contains("reads:" + i));
                        assertEquals(d.editor(), keys.contains("use:" + i) && keys.contains("clear:" + i), "an editor's keys, a reader's none");
                    }
                    assertEquals(d.ids().size() > 1, keys.contains("sensor:1"), "a chooser only where the host has two");
                }
        }
    }

    @Test
    void aWidgetKeepsItsSlotWhileTheReadingsChange() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        var before = widgets(Column.place(AnalyserColumns.rows(door(true, true, null, .124), NAMES, texts), 0, 0, 140, M, Column.Metrics.COMPACT));
        var after = widgets(Column.place(AnalyserColumns.rows(door(true, true, null, .00001), NAMES, texts), 0, 0, 140, M, Column.Metrics.COMPACT));
        assertEquals(before, after);
    }

    @Test
    void useSelectedIsOffWithNoCellOrAChannelTheSensorHasAndItsHoverNamesWhoLosesTheTag() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        Function<AnalyserColumns.Door, Map<String, Column.Button>> buttons = d -> {
            var out = new LinkedHashMap<String, Column.Button>();
            for (var row : AnalyserColumns.rows(d, NAMES, texts))
                if (row instanceof Column.Group g) for (var r : g.rows()) if (r instanceof Column.Buttons b) for (var k : b.buttons()) out.put(k.key(), k);
            return out;
        };
        assertFalse(buttons.apply(door(true, false, null, .1)).get("use:0").active(), "no cell selected");
        var has = buttons.apply(door(true, false, AnalyserColumns.Pick.of(CUT), .1));
        assertFalse(has.get("use:3").active(), "the water cut by volume is channel 2 already");
        assertTrue(has.get("use:3").hint().contains(texts.get("fluid.analyser.use.exists")));
        var free = buttons.apply(door(true, false, new AnalyserColumns.Pick(Sensor.Subject.COMPOUND, Sensor.Phase.GAS, "N-hexane"), .1));
        assertTrue(free.get("use:3").active());
        assertTrue(free.get("use:0").hint().contains("FIC-0001") && free.get("use:0").hint().contains("Control room"),
                "who reads the old tag and the console that plots it, in one hover");
        assertTrue(free.get("clear:0").hint().contains("FIC-0001") && free.get("clear:0").hint().contains(texts.get("fluid.analyser.new_tag")));
        assertFalse(free.get("use:1").hint().contains("FIC-0001"), "a channel nothing reads warns of nothing");
        assertFalse(free.get("clear:3").active(), "nothing to clear on a slot not set");
    }

    @Test
    void theCardCutsAndOverlapsNothingAndEveryCellIsThePickAtItsPlace() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        var card = card("AVAILABLE");
        boolean sawWide = false, sawStacked = false;
        for (int width = 148; width <= 1200; width += 7) {
            var shown = AnalyserColumns.card(card, Sensor.Basis.VOLUME, NAMES, width, M, texts);
            sawWide |= !shown.table().stacked();
            sawStacked |= shown.table().stacked();
            for (var line : shown.table().lines()) {
                int end = 0;
                for (var cell : line.cells()) {
                    assertTrue(cell.x() >= end, width + ": cells overlap at " + cell.text());
                    end = cell.x() + M.width(cell.text()) + 2;
                    assertTrue(cell.x() >= 3 && cell.x() + M.width(cell.text()) <= width - 3, width + ": a cell outside the glass: " + cell.text());
                }
            }
            // Every cell's centre is its pick, ringed where it stands.
            var expected = new ArrayList<AnalyserColumns.Pick>();
            for (var id : card.compounds()) for (var p : CompositionCard.PHASES) expected.add(new AnalyserColumns.Pick(Sensor.Subject.COMPOUND, p, id));
            for (var p : CompositionCard.PHASES) expected.add(new AnalyserColumns.Pick(Sensor.Subject.PHASE, p, ""));
            expected.add(AnalyserColumns.Pick.of(CUT));
            for (var pick : expected) {
                var ring = AnalyserColumns.ring(shown, card, pick);
                assertNotNull(ring, width + ": " + pick);
                assertTrue(ring.x() >= 0 && ring.right() <= width, width + ": a ring off the glass " + ring);
                assertEquals(pick, AnalyserColumns.pickAt(shown, card, ring.x() + ring.w() / 2, ring.y() + ring.h() / 2), width + ": the pick at the ring's centre");
            }
            assertNull(AnalyserColumns.pickAt(shown, card, width - 10, 4), "the header is no cell");
            // A name is no cell: beside its numbers where it stands in its column, on its own line above them where the table stacks.
            var first = AnalyserColumns.ring(shown, card, expected.getFirst());
            assertNull(shown.table().stacked() ? AnalyserColumns.pickAt(shown, card, shown.rights()[0] - 4, first.y() - DialogColumns.PITCH + 5)
                    : AnalyserColumns.pickAt(shown, card, 4, first.y() + 5), width + ": a name is no cell");
            var cut = AnalyserColumns.ring(shown, card, AnalyserColumns.Pick.of(CUT));
            assertNull(AnalyserColumns.pickAt(shown, card, shown.rights()[0] - 4, cut.y() + 5), "the water cut stands under Water alone");
        }
        assertTrue(sawWide && sawStacked, "the sweep covers both forms");
        var wide = AnalyserColumns.card(card, Sensor.Basis.VOLUME, NAMES, 300, M, texts);
        var all = new StringBuilder();
        for (var line : wide.table().lines()) for (var cell : line.cells()) all.append('|').append(cell.text());
        assertTrue(all.toString().contains("|0.42") && all.toString().contains(texts.get("fluid.analyser.note.volume")), all.toString());
        var stopped = AnalyserColumns.card(card("NO_FLOW"), Sensor.Basis.MASS, NAMES, 300, M, texts);
        assertEquals(Palette.WARN, stopped.table().lines().getFirst().cells().getFirst().colour(), "NO FLOW in the warning tone, above the header");
        assertTrue(stopped.table().lines().get(1).header() || stopped.table().lines().get(2).header());
        var none = AnalyserColumns.card(null, Sensor.Basis.MASS, NAMES, 300, M, texts);
        assertEquals(texts.get("fluid.analyser.none"), none.table().lines().getLast().cells().getFirst().text());
        assertNull(AnalyserColumns.pickAt(none, null, 150, 20));
    }

    @Test
    void theBasisKeysShareTheTray() {
        var tray = new Rect(250, 200, 200, 24);
        var keys = AnalyserColumns.basisKeys(tray, 203, 18);
        assertEquals(3, keys.size());
        assertEquals(tray.x(), keys.getFirst().x());
        assertEquals(tray.right(), keys.getLast().right());
        for (int i = 1; i < 3; i++) assertTrue(keys.get(i).x() > keys.get(i - 1).right(), "no overlap");
        for (var k : keys) assertTrue(k.w() >= 40);
    }
}
