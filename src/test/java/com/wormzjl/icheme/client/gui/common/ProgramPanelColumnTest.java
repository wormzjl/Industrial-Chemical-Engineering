package com.wormzjl.icheme.client.gui.common;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.control.BlockKinds;
import com.wormzjl.icheme.client.gui.control.ProgramDraft;
import com.wormzjl.icheme.client.gui.control.ProgramPage;
import com.wormzjl.icheme.client.gui.control.ProgramPanel;
import com.wormzjl.icheme.client.gui.control.ProgramPickers;
import com.wormzjl.icheme.client.gui.control.ProgramUnits;
import com.wormzjl.icheme.runtime.control.ControlOutput;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.display.DisplayUnit;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The Program page's columns and frame (batch 2026-12-01-control-system, brief 5 step 4), gated as {@link HeatControlColumnTest}
 * and {@link DeviceColumnTest} gate theirs: an English line for every text, every row inside its column at every page size, the
 * boxes in line, one widget a key, a widget keeping its slot while the scan's values change, for an editor and for a reader;
 * the frame's keys inside the page and apart, and the palette's tiles inside their well.
 */
class ProgramPanelColumnTest {
    private static final Measure M = Measure.fixed(6);
    private static final ProgramUnits UNITS = new ProgramUnits(DisplayUnit.TemperatureUnit.CELSIUS, DisplayUnit.PressureUnit.KILOPASCAL,
            DisplayUnit.FlowRateUnit.PER_HOUR);
    private static final int[][] SIZES = {{320, 240}, {464, 254}, {624, 344}, {944, 524}, {1200, 700}};

    /** Every block kind as an editor and a reader sees it; a handle with each fail action, a reading offering three quantities. */
    private static List<ProgramPanel.Input> cases(List<String> values) {
        var out = new ArrayList<ProgramPanel.Input>();
        for (boolean editor : new boolean[] {true, false})
            for (var kind : BlockKinds.Kind.values()) {
                var made = kind.make(kind.prefix + "1");
                var out7 = ControlOutput.of(7, ControlOutput.Kind.VALVE_MASS_FLOW);
                var block = made instanceof Block.Handle h0 ? new Block.Handle(h0.id(), out7.id(), h0.fail(), h0.failValue()) : made;
                var handles = block instanceof Block.Handle h ? List.of(h, new Block.Handle(h.id(), h.handle(), Block.Handle.Fail.VALUE, 0.5),
                        new Block.Handle(h.id(), h.handle(), Block.Handle.Fail.RELEASE, 0)) : List.of(block);
                for (var b : handles) {
                    var handle = b instanceof Block.Handle ? out7 : null;
                    var node = new ProgramDraft.Node(b, 0, 0, handle);
                    List<Dimension> offered = b instanceof Block.Tag ? List.of(Dimension.PRESSURE, Dimension.TEMPERATURE, Dimension.LEVEL_SHARE) : List.of();
                    out.add(new ProgramPanel.Input(node, editor, UNITS, Dimension.MASS_FLOW, "PT-101 Separator top pressure", offered,
                            values.subList(0, Math.min(values.size(), b.outputs())), b instanceof Block.Push));
                }
            }
        return out;
    }

    private static List<String> values(String v) {
        return List.of(v, v);
    }

    /** The panel's column as the screen places it: in the panel's area at the glass's right end, the scroll bar's room left. */
    private static Column place(List<Column.Row> rows, ProgramPage.Layout l, boolean bar) {
        var a = ProgramPage.panelArea(l);
        return Column.place(rows, a.x(), a.y(), a.w() - (bar ? ScrollView.BAR + 4 : 0), M, Column.Metrics.COMPACT);
    }

    private static Column place(List<Column.Row> rows, ProgramPage.Layout l) {
        return place(rows, l, false);
    }

    private static List<Candidate> candidates() {
        var out = new ArrayList<Candidate>();
        for (int i = 0; i < 11; i++)
            out.add(new Candidate("pick:" + new UUID(0, i), "PT-10" + i + " Drum " + i, "Pressure at the drum's top",
                    List.of(i % 2 == 0 ? Dimension.PRESSURE : Dimension.TEMPERATURE), i == 3 ? "Box 2" : null, i == 0));
        return out;
    }

    private record Candidate(String key, String label, String hint, List<Dimension> offered, String holder, boolean chosen) {
        ProgramPickers.Candidate shipped() {
            return new ProgramPickers.Candidate(key, label, hint, offered, holder, chosen);
        }
    }

    private static List<List<Column.Row>> pickers(HeatControlColumn.Texts t) {
        var all = candidates().stream().map(Candidate::shipped).toList();
        var out = new ArrayList<List<Column.Row>>();
        for (boolean handles : new boolean[] {true, false})
            for (var f : ProgramPickers.Filter.values())
                for (int page = 0; page < 2; page++) out.add(ProgramPickers.rows(handles, all, f, page, page, 2, t));
        out.add(ProgramPickers.rows(true, List.of(), ProgramPickers.Filter.ALL, 0, 0, 1, t));
        return out;
    }

    private static void assertFits(Column column, String what) {
        var bounds = column.bounds();
        for (var p : column.rows()) {
            assertTrue(p.rect().x() >= bounds.x() && p.rect().right() <= bounds.right(), what);
            for (var text : p.texts()) assertTrue(M.width(text) <= p.rect().w(), what + ": a text cut: " + text);
            for (var s : p.slots().values()) assertTrue(s.inside(p.rect()) && s.w() >= 40, what + ": a box: " + s);
            if (p.row() instanceof Column.Group g) assertEquals(1, p.texts().size(), what + ": a plate in one line: " + g.title());
            if (p.row() instanceof Column.Reading r && !r.unit().isEmpty())
                assertTrue(p.texts().contains(r.unit()) || String.join("", p.texts()).contains(r.unit()), what + ": a unit whole: " + r.unit());
        }
        column.slots();
        DeviceColumnTest.assertInLine(column, what);
    }

    @Test
    void everyTextThePageNamesHasItsEnglishLine() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var in : cases(values("12.5 kg/h"))) ProgramPanel.rows(in, texts);
        pickers(texts);
        ProgramPickers.templates(0, texts);
        for (var size : SIZES) {
            var l = ProgramPage.layout(size[0], size[1]);
            for (var page : ProgramPage.Page.values())
                for (int family = 0; family < BlockKinds.Family.values().length; family++)
                    ProgramPage.keys(l, new ProgramPage.State(page, true, family, 0, true, true, true, false, true, "°C", "kPa", "/h"), texts);
            ProgramPage.keys(l, new ProgramPage.State(ProgramPage.Page.PROGRAM, true, 0, 0, true, true, true, false, false, "°C", "kPa", "/h"), texts);
            ProgramPage.keys(l, new ProgramPage.State(ProgramPage.Page.PROGRAM, true, 0, 0, true, true, true, false, true, "°C", "kPa", "/h", true), texts);
        }
        for (var kind : BlockKinds.Kind.values()) {
            texts.get(kind.key());
            ProgramPage.sign(kind, texts);
            for (int i = 0; i < kind.ins.size(); i++) if (kind.pinKey(false, i) != null) texts.get(kind.pinKey(false, i));
        }
        assertEquals("Measured value", texts.get(BlockKinds.Kind.HOLD.pinKey(false, 0)));
        assertEquals("Set point", texts.get(BlockKinds.Kind.HOLD.pinKey(false, 1)));
        for (var d : Dimension.values()) texts.get("control.program.dimension." + d.name().toLowerCase(java.util.Locale.ROOT));
        for (var key : List.of("on", "off", "push", "bad", "pick_reading", "pick_handle", "press_pending", "drop_pending", "drop_refused", "unwired"))
            texts.get("control.program." + key);
        ProgramPage.simpleKeys(true, "note", true, texts);
        ProgramPage.simpleKeys(true, true, "note", true, texts);
        for (var mode : List.of("HAND", "AUTO", "REMOTE")) texts.get("control.mode." + mode);
        assertEquals(Set.of(), texts.missing);
        assertTrue(texts.asked.size() > 150, "the cases ask for the page's texts: " + texts.asked.size());
    }

    @Test
    void thePanelFitsAtEveryPageSize() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var size : SIZES) {
            var panel = ProgramPage.layout(size[0], size[1]);
            for (var in : cases(values("12 345.6 m³/h"))) {
                String what = in.node().kind() + (in.editor() ? "" : " reader") + " " + in.node().block() + " at " + size[0];
                for (boolean bar : new boolean[] {false, true}) assertFits(place(ProgramPanel.rows(in, texts), panel, bar), what + (bar ? " with its bar" : ""));
            }
            for (var rows : pickers(texts)) for (boolean bar : new boolean[] {false, true}) assertFits(place(rows, panel, bar), "a picker at " + size[0] + (bar ? " with its bar" : ""));
            var l = ProgramPage.layout(size[0], size[1]);
            assertFits(Column.place(ProgramPickers.templates(2, texts), l.list().x(), l.list().y(), l.list().w() - ScrollView.BAR - 4, M, Column.Metrics.COMPACT),
                    "the templates at " + size[0]);
        }
    }

    @Test
    void aReaderHasNoWidget() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        var panel = ProgramPage.layout(464, 254);
        for (var in : cases(values("1.0 kg/h"))) {
            if (in.editor()) continue;
            var column = place(ProgramPanel.rows(in, texts), panel);
            for (var p : column.rows()) {
                assertFalse(p.row() instanceof Column.Field || p.row() instanceof Column.Wide, in.node().kind() + ": a reader types nothing");
                if (p.row() instanceof Column.Buttons b) for (var key : b.buttons()) assertFalse(key.active(), in.node().kind() + ": a reader presses nothing: " + key.key());
            }
        }
    }

    @Test
    void aWidgetKeepsItsSlotWhileTheValuesChange() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var size : SIZES) {
            var panel = ProgramPage.layout(size[0], size[1]);
            var before = cases(values("1"));
            var after = cases(values("12 345 678.9 kg/h"));
            for (int i = 0; i < before.size(); i++) {
                var a = widgets(place(ProgramPanel.rows(before.get(i), texts), panel));
                var b = widgets(place(ProgramPanel.rows(after.get(i), texts), panel));
                assertEquals(a, b, before.get(i).node().kind() + " at " + size[0]);
            }
        }
    }

    private static Map<String, Rect> widgets(Column column) {
        var out = new LinkedHashMap<String, Rect>();
        for (var p : column.rows())
            if (p.row() instanceof Column.Field || p.row() instanceof Column.Wide || p.row() instanceof Column.Buttons || p.row() instanceof Column.Selector)
                out.putAll(p.slots());
        return out;
    }

    @Test
    void theFramesKeysStandInsideThePageAndApart() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (int w = 312; w <= 944; w += 8)
            for (int h : new int[] {232, 254, 344, 524}) {
                var l = ProgramPage.layout(w + 8, h + 8);
                assertEquals(w, l.w());
                assertTrue(l.glass().h() >= 20 && l.glass().bottom() < l.palette().y(), "the glass above the palette at " + w + "x" + h);
                assertTrue(l.palette().bottom() < l.footer(), "the palette above the footer at " + w + "x" + h);
                for (var page : ProgramPage.Page.values())
                    for (boolean editor : new boolean[] {true, false})
                        for (boolean hosted : new boolean[] {false, true}) {
                        var keys = ProgramPage.keys(l, new ProgramPage.State(page, editor, 2, 0, true, true, true, true, true, "°C", "kPa", "/h", hosted), texts);
                        var page_ = new Rect(0, 0, l.w(), l.h());
                        var seen = new java.util.HashSet<String>();
                        for (var k : keys) {
                            String what = k.key() + " " + page + (editor ? "" : " reader") + (hosted ? " hosted" : "") + " at " + w + "x" + h;
                            assertTrue(seen.add(k.key()), what + ": one key a widget");
                            assertTrue(k.rect().inside(page_), what + ": inside the page");
                            assertTrue(M.width(k.text()) <= k.rect().w() - 4, what + ": its word fits: " + k.text());
                            for (var o : keys) if (o != k) assertFalse(k.rect().overlaps(o.rect()), what + " over " + o.key());
                            // The title row's keys stand apart: at least 4 px between neighbours (a device's own controller has five).
                            if (k.rect().y() == 29)
                                for (var o : keys)
                                    if (o != k && o.rect().y() == 29 && o.rect().x() >= k.rect().right())
                                        assertTrue(o.rect().x() - k.rect().right() >= 4, what + " touches " + o.key());
                        }
                    }
            }
    }

    @Test
    void aDevicesOwnControllerLeadsWithItsDevicesTabs() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var size : SIZES) {
            var l = ProgramPage.layout(size[0], size[1]);
            var keys = ProgramPage.keys(l, new ProgramPage.State(ProgramPage.Page.PROGRAM, true, 0, 0, false, false, false, false, true, "°C", "kPa", "/h", true), texts);
            assertEquals(List.of("page:overview", "page:simple", "page:program"), keys.subList(0, 3).stream().map(ProgramPage.Key::key).toList());
            var box = ProgramPage.keys(l, new ProgramPage.State(ProgramPage.Page.PROGRAM, true, 0, 0, false, false, false, false, true, "°C", "kPa", "/h"), texts);
            assertEquals("page:simple", box.getFirst().key(), "a control box has no Overview");
        }
        var simple = ProgramPage.simpleKeys(true, false, null, false, texts);
        var row = (Column.Buttons) simple.getFirst();
        assertEquals(List.of("page:overview", "page:simple", "page:program"), row.buttons().stream().map(Column.Button::key).toList());
        assertTrue(row.buttons().get(1).latched(), "Simple is the page shown");
        var box = (Column.Buttons) ProgramPage.simpleKeys(false, false, null, false, texts).getFirst();
        assertEquals(List.of("page:simple", "page:program"), box.buttons().stream().map(Column.Button::key).toList());
    }

    @Test
    void theModeIsWhoHoldsTheHandles() {
        assertEquals("HAND", ProgramPage.mode(List.of()));
        assertEquals("AUTO", ProgramPage.mode(List.of("AUTO", "HAND")));
        assertEquals("REMOTE", ProgramPage.mode(List.of("AUTO", "REMOTE")), "a box holding any of the valve's handles");
    }

    /** A canvas that keeps nothing: the palette's painting for its returned tiles. */
    private static final com.wormzjl.icheme.client.gui.common.kit.Canvas BLANK = new com.wormzjl.icheme.client.gui.common.kit.Canvas() {
        public Measure measure() {
            return M;
        }

        public void fill(int x0, int y0, int x1, int y1, int argb) {}

        public void text(String text, int x, int y, int argb) {}

        public void text(String text, float x, float y, float scale, int argb) {}

        public void clip(Rect area) {}

        public void unclip() {}
    };

    @Test
    void theDrawnTilesAreTheClickedTilesAtEveryWidth() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var skin : List.of(com.wormzjl.icheme.client.gui.common.kit.PanelSkin.LIGHT, com.wormzjl.icheme.client.gui.common.kit.PanelSkin.DARK))
            for (int w = 312; w <= 1200; w += 8)
                for (int h : new int[] {232, 254, 344, 524}) {
                    var l = ProgramPage.layout(w + 8, h + 8);
                    for (int f = 0; f < BlockKinds.Family.values().length; f++)
                        for (int first = 0; first < BlockKinds.family(BlockKinds.Family.values()[f]).size(); first++)
                            assertEquals(ProgramPage.shownTiles(l, skin, f, first), ProgramPage.paintPalette(BLANK, skin, M, l, true, f, first, null, "", texts),
                                    "family " + f + " from " + first + " at " + w + "x" + h);
                }
    }

    /** Brief 16: every sign written out stands whole in its box on every tile, at every width the page takes. */
    @Test
    void everySignStandsWholeOnItsTileAtEveryWidth() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (int w = 312; w <= 1200; w += 8)
            for (int h : new int[] {232, 524}) {
                var l = ProgramPage.layout(w + 8, h + 8);
                for (int f = 0; f < BlockKinds.Family.values().length; f++)
                    for (int first = 0; first < BlockKinds.family(BlockKinds.Family.values()[f]).size(); first++)
                        for (var tile : ProgramPage.shownTiles(l, com.wormzjl.icheme.client.gui.common.kit.PanelSkin.LIGHT, f, first)) {
                            String sign = ProgramPage.sign(tile.kind(), texts);
                            var box = ProgramPage.signBox(tile.rect(), M.width(sign), ProgramPage.captions(l));
                            assertTrue(box.inside(tile.rect()) && M.width(sign) <= box.w() - 2, tile.kind() + " sign " + sign + " at " + w + "x" + h);
                        }
            }
    }

    /** Brief 16: a block its kind's prefix named shows its kind's name in full with its number; a given name stays; the id does not change. */
    @Test
    void aBlockNamedByItsPrefixShowsItsKindsName() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        java.util.function.Function<String, String> t = k -> texts.get(k);
        assertEquals("Compare 1", BlockKinds.shown("cmp1", BlockKinds.Kind.COMPARE, t));
        assertEquals("Subtract 12", BlockKinds.shown("sub12", BlockKinds.Kind.SUBTRACT, t));
        assertEquals("Multiply", BlockKinds.shown("mul", BlockKinds.Kind.MULTIPLY, t));
        assertEquals("Constant", BlockKinds.shown("const", BlockKinds.Kind.CONSTANT, t));
        assertEquals("Publish 3", BlockKinds.shown("pub3", BlockKinds.Kind.PUBLISH, t));
        assertEquals("lim", BlockKinds.shown("lim", BlockKinds.Kind.CONSTANT, t), "a template's name stays");
        assertEquals("cmp01", BlockKinds.shown("cmp01", BlockKinds.Kind.COMPARE, t), "not a number the prefix gave");
        assertEquals("cmpx", BlockKinds.shown("cmpx", BlockKinds.Kind.COMPARE, t));
        assertEquals("total", BlockKinds.shown("total", BlockKinds.Kind.ENTRY, t), "another kind's prefix names nothing");
    }

    @Test
    void theTilesStandInsideTheirWell() {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var size : SIZES) {
            var l = ProgramPage.layout(size[0], size[1]);
            var well = ProgramPage.tileBox(l, com.wormzjl.icheme.client.gui.common.kit.PanelSkin.LIGHT);
            for (int f = 0; f < BlockKinds.Family.values().length; f++) {
                var kinds = BlockKinds.family(BlockKinds.Family.values()[f]);
                var shown = new java.util.HashSet<BlockKinds.Kind>();
                for (int first = 0; first < kinds.size(); ) {
                    var tiles = ProgramPage.tiles(l, well, f, first);
                    assertFalse(tiles.isEmpty(), "family " + f + " from " + first + " at " + size[0]);
                    for (var tile : tiles) {
                        assertTrue(tile.rect().inside(well) && tile.rect().w() >= 40, tile.kind() + " at " + size[0]);
                        shown.add(tile.kind());
                        if (ProgramPage.captions(l))
                            assertTrue(M.wrap(texts.get(tile.kind().key()), tile.rect().w() - 2).size() <= 2, tile.kind() + " caption at " + size[0]);
                        // Brief 16: the sign written out stands whole in its box, the box inside its tile.
                        String sign = ProgramPage.sign(tile.kind(), texts);
                        var box = ProgramPage.signBox(tile.rect(), M.width(sign), ProgramPage.captions(l));
                        assertTrue(box.inside(tile.rect()) && M.width(sign) <= box.w() - 2, tile.kind() + " sign " + sign + " in " + box.w() + " px at " + size[0]);
                        for (var o : tiles) if (o != tile) assertFalse(tile.rect().overlaps(o.rect()), tile.kind() + " over " + o.kind());
                        assertEquals(tile.kind(), ProgramPage.tileAt(tiles, tile.rect().x() + 3, tile.rect().y() + 3));
                    }
                    if (!l.tiny()) {
                        assertEquals(kinds.size(), tiles.size(), "every tile of family " + f + " at once at " + size[0]);
                        break;
                    }
                    first += tiles.size();
                }
                assertEquals(Set.copyOf(kinds), shown, "every tile of family " + f + " reachable at " + size[0]);
            }
        }
    }

    @Test
    void anEntryTypedInTheClientsUnitsIsKeptInSi() {
        var hold = new ProgramDraft.Node(new Block.Hold("hold", 0, 2, Block.Hold.Action.AUTO, Dimension.MASS_FLOW), 0, 0, null);
        var typed = (Block.Hold) ProgramPanel.entered(hold, "high", "3600", UNITS, null);
        assertEquals(1.0, typed.high(), 1e-12);
        assertEquals("7200", ProgramPanel.fields(hold, UNITS, null).get("high"));
        assertNull(ProgramPanel.entered(hold, "high", "abc", UNITS, null), "no valid entry keeps the block");
        var band = new ProgramDraft.Node(new Block.Compare("cmp", Block.Compare.Mode.ABOVE, 2, false), 0, 0, null);
        assertEquals(2.0, ((Block.Compare) ProgramPanel.entered(band, "band", "2", UNITS, Dimension.TEMPERATURE)).band(), 1e-9, "a temperature band has no offset");
        var table = new ProgramDraft.Node(new Block.Table("tab", new double[] {0, 1}, new double[] {0, 1}, Dimension.NUMBER), 0, 0, null);
        var t2 = (Block.Table) ProgramPanel.entered(table, "points", "0 0; 2 10; 4 12", UNITS, null);
        assertArrayEquals(new double[] {0, 2, 4}, t2.x());
        assertNull(ProgramPanel.entered(table, "points", "0 0; 2", UNITS, null));
        assertEquals(Block.Hold.Action.REVERSE, ((Block.Hold) ProgramPanel.pressed(hold.block(), "action:REVERSE")).action());
        assertEquals(Dimension.VOLUME_FLOW, ((Block.Hold) ProgramPanel.pressed(hold.block(), "dimension")).out());
    }

    /** "Direct" is the controller that raises its output on a high reading, as its hint says: the block of a reading that falls as the output rises. */
    @Test
    void theDirectionKeysNameTheController() {
        var node = new ProgramDraft.Node(new Block.Hold("hold", 0, 2, Block.Hold.Action.REVERSE, Dimension.MASS_FLOW), 0, 0, null);
        var keys = ProgramPanel.rows(new ProgramPanel.Input(node, true, UNITS, null, "", List.of(), List.of(), false), (key, args) -> key).stream()
                .filter(r -> r instanceof Column.Group).flatMap(r -> ((Column.Group) r).rows().stream())
                .filter(r -> r instanceof Column.Buttons).flatMap(r -> ((Column.Buttons) r).buttons().stream()).filter(k -> k.key().startsWith("action:")).toList();
        assertEquals(List.of("action:AUTO", "action:REVERSE", "action:DIRECT"), keys.stream().map(Column.Button::key).toList());
        assertEquals(List.of("auto", "direct", "reverse"), keys.stream().map(k -> k.text().substring(k.text().lastIndexOf('.') + 1)).toList());
        assertEquals(List.of(false, true, false), keys.stream().map(Column.Button::latched).toList());
    }

    @Test
    void aSmallValueShowsFourFiguresAndAnUntouchedEntryKeepsItsBlock() {
        assertEquals("0.001230", ProgramUnits.number(0.00123));
        assertEquals("0.1235", ProgramUnits.number(0.123456));
        assertEquals("1.230e-05", ProgramUnits.number(1.23e-5));
        var timer = new ProgramDraft.Node(new Block.Timer("tmr", Block.Timer.Mode.ON_DELAY, 0.001234567), 0, 0, null);
        var shown = ProgramPanel.fields(timer, UNITS, null).get("seconds");
        assertSame(timer.block(), ProgramPanel.entered(timer, "seconds", shown, UNITS, null), "the shown text puts back the block's own value");
        var hold = new ProgramDraft.Node(new Block.Hold("hold", 0, 1.23456789, Block.Hold.Action.AUTO, Dimension.PRESSURE), 0, 0, null);
        assertSame(hold.block(), ProgramPanel.entered(hold, "high", ProgramPanel.fields(hold, UNITS, null).get("high"), UNITS, null));
        assertEquals(2000.0, ((Block.Hold) ProgramPanel.entered(hold, "high", "2", UNITS, null)).high(), 1e-9, "an edit is read in kPa");
    }

    /** The line over a table's points that names their units. */
    private static String unitsLine(ProgramPanel.Input in) {
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        return ProgramPanel.rows(in, texts).stream().filter(r -> r instanceof Column.Group).map(r -> (Column.Group) r)
                .filter(g -> g.title().equals(texts.get("control.program.points"))).findFirst().orElseThrow().rows().stream()
                .filter(r -> r instanceof Column.Line).map(r -> ((Column.Line) r).text()).findFirst().orElseThrow();
    }

    @Test
    void aTablesPointsAreTypedAndShownInTheClientsUnitsPerColumn() {
        // Temperature in, mass flow out: typed in °C and kg/h, kept in K and kg/s, each point converted on its own (affine).
        var table = new ProgramDraft.Node(new Block.Table("tab", new double[] {0, 1}, new double[] {0, 1}, Dimension.MASS_FLOW), 0, 0, null);
        var typed = (Block.Table) ProgramPanel.entered(table, "points", "20 0; 100 3600", UNITS, Dimension.TEMPERATURE);
        assertArrayEquals(new double[] {293.15, 373.15}, typed.x(), 1e-9);
        assertArrayEquals(new double[] {0, 1}, typed.y(), 1e-12);
        var kept = new ProgramDraft.Node(typed, 0, 0, null);
        assertEquals("20.00 0; 100.0 3600", ProgramPanel.fields(kept, UNITS, Dimension.TEMPERATURE).get("points"));
        assertEquals("x °C, y kg/h", unitsLine(new ProgramPanel.Input(kept, true, UNITS, Dimension.TEMPERATURE, "", List.of(), List.of(), false)));
        // A client in K and per second sees SI.
        assertEquals("293.2 0; 373.2 1.00", ProgramPanel.fields(kept, ProgramUnits.SI, Dimension.TEMPERATURE).get("points"));
        assertEquals("x K, y kg/s", unitsLine(new ProgramPanel.Input(kept, false, ProgramUnits.SI, Dimension.TEMPERATURE, "", List.of(), List.of(), false)));
        // Nothing wired to the input: x is a plain number; a plain-number output is one too.
        var plain = new ProgramDraft.Node(new Block.Table("tab", new double[] {0, 1}, new double[] {0, 1}, Dimension.NUMBER), 0, 0, null);
        var p2 = (Block.Table) ProgramPanel.entered(plain, "points", "20 5; 40 7", UNITS, null);
        assertArrayEquals(new double[] {20, 40}, p2.x());
        assertArrayEquals(new double[] {5, 7}, p2.y());
        assertEquals("20.00 5.00; 40.00 7.00", ProgramPanel.fields(new ProgramDraft.Node(p2, 0, 0, null), UNITS, null).get("points"));
        assertEquals("x number, y number", unitsLine(new ProgramPanel.Input(plain, true, UNITS, null, "", List.of(), List.of(), false)));
    }
}
