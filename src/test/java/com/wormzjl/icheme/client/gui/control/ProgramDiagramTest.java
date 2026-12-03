package com.wormzjl.icheme.client.gui.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.runtime.control.ControlOutput;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The Program page's glass (batch 2026-12-01-control-system, brief 5 step 3), gated as a drawing: every block inside the glass
 * at Fit, no text wider than its block at any zoom the view allows, pins hit where they draw, a wire's value never covering a
 * block, and the colours of a draft that differs from the running program.
 */
class ProgramDiagramTest {
    static final Measure M = Measure.fixed(6);

    /** A canvas that keeps each text with its box. */
    static final class Texts implements Canvas {
        record Drawn(String text, float x, float y, float scale) {
            double width() {
                return M.width(text) * scale;
            }
        }

        final List<Drawn> drawn = new ArrayList<>();

        public Measure measure() { return M; }
        public void fill(int x0, int y0, int x1, int y1, int argb) {}
        public void text(String text, int x, int y, int argb) { drawn.add(new Drawn(text, x, y, 1)); }
        public void text(String text, float x, float y, float scale, int argb) { drawn.add(new Drawn(text, x, y, scale)); }
        public void clip(Rect area) {}
        public void unclip() {}
    }

    static final ProgramDiagram.Names NAMES = new ProgramDiagram.Names() {
        public String reading(UUID tag) { return "T-" + tag.getLeastSignificantBits(); }
        public String handle(ControlOutput output) { return "CV-" + output.host() + " " + output.kind().name().toLowerCase(); }
        public String text(String key) { return key.substring(key.lastIndexOf('.') + 1); }
    };

    /** Every template with its parts picked, and the filter changeover with nothing picked. */
    static List<ProgramDraft> drafts() {
        var out = new ArrayList<ProgramDraft>();
        for (var t : ProgramTemplates.Template.values()) {
            var e = new ProgramEditor(ProgramTemplates.of(t));
            long n = 1000;
            for (var id : e.draft().unpicked()) {
                if (e.draft().node(id).block() instanceof Block.Tag tag) e.pickTag(id, new UUID(0, n++), tag.dimension());
                else e.pickHandle(id, ControlOutput.of(n++, t == ProgramTemplates.Template.FILTER || t == ProgramTemplates.Template.CUTOFF
                        ? ControlOutput.Kind.VALVE_SWITCH : ControlOutput.Kind.VALVE_MASS_FLOW));
            }
            out.add(e.draft());
        }
        out.add(ProgramTemplates.of(ProgramTemplates.Template.FILTER));
        return out;
    }

    /** A value on every output of {@code d}: a state on for a state's block, else a number. */
    static Map<String, List<ProgramDiagram.Value>> values(ProgramDraft d) {
        var out = new HashMap<String, List<ProgramDiagram.Value>>();
        for (var node : d.nodes()) {
            var list = new ArrayList<ProgramDiagram.Value>();
            for (int i = 0; i < node.block().outputs(); i++)
                list.add(ProgramDiagram.STATES.contains(node.kind()) ? new ProgramDiagram.Value(1, true, Dimension.STATE)
                        : new ProgramDiagram.Value(1234.5678, true, Dimension.PRESSURE));
            out.put(node.id(), list);
        }
        return out;
    }

    static ProgramDiagram diagram(ProgramDraft d, ProgramDraft running) {
        return new ProgramDiagram(new ProgramDiagram.Input(d, running, values(d), NAMES, ProgramUnits.SI, Set.of(), null, null), M);
    }

    @Test
    void everyBlockStandsInsideTheGlassAtFit() {
        for (var glass : List.of(new Rect(5, 71, 454, 100), new Rect(5, 71, 614, 175), new Rect(5, 71, 310, 70))) {
            for (var d : drafts()) {
                var diagram = diagram(d, d);
                var view = new ProgramView();
                view.layout(glass);
                view.fit(diagram.bounds());
                var f = view.frame();
                for (var part : diagram.parts().values())
                    assertTrue(ProgramDiagram.canvasRect(f, part).inside(glass), part.id() + " inside " + glass);
            }
        }
    }

    @Test
    void fitShowsAFullProgramWholeInTheSmallestWells() {
        // Eight rows of sixteen blocks, as sheet 07-full: a constant and fifteen sums, each sum but the first row's taking the row above.
        int rows = 8, cols = com.wormzjl.icheme.science.control.Program.LIMIT / rows;
        var nodes = new ArrayList<ProgramDraft.Node>();
        var wires = new ArrayList<com.wormzjl.icheme.science.control.Wire>();
        for (int r = 0; r < rows; r++)
            for (int c = 0; c < cols; c++) {
                String id = "b" + r + "_" + c;
                Block block = c == 0 ? new Block.Constant(id, Dimension.NUMBER, r) : new Block.Add(id);
                nodes.add(new ProgramDraft.Node(block, c * 110, r * 70, null));
                if (c > 0) wires.add(new com.wormzjl.icheme.science.control.Wire("b" + r + "_" + (c - 1), 0, id, 0));
                if (c > 0 && r > 0) wires.add(new com.wormzjl.icheme.science.control.Wire("b" + (r - 1) + "_" + c, 0, id, 1));
            }
        var d = new ProgramDraft(true, nodes, wires);
        var diagram = diagram(d, d);
        // The wells inside the glass at 464 by 254 and 320 by 240 (ProgramPage.layout, the skin's well: x+6, y+6, w-12, h-13).
        for (var glass : List.of(new Rect(11, 77, 442, 88), new Rect(11, 77, 298, 74))) {
            var view = new ProgramView();
            view.layout(glass);
            view.fit(diagram.bounds());
            assertTrue(view.zoom() < ProgramView.LEAST && view.zoom() >= ProgramView.FIT_LEAST, "below the wheel's least, at " + view.zoom());
            var f = view.frame();
            for (var part : diagram.parts().values()) {
                var r = ProgramDiagram.canvasRect(f, part);
                assertTrue(r.inside(glass), part.id() + " inside " + glass + " at zoom " + view.zoom());
                assertTrue(r.y() >= glass.y() + ProgramView.TOP - 1, part.id() + " clear of the zoom keys");
                assertTrue(r.w() >= 4, part.id() + " still 4 px wide");
            }
            // The wheel out stays at the fitted zoom; in, it climbs back.
            double fitted = view.zoom();
            view.wheel(-1, glass.x() + 50, glass.y() + 40);
            assertEquals(fitted, view.zoom(), 1e-12);
            view.wheel(1, glass.x() + 50, glass.y() + 40);
            assertEquals(fitted * ProgramView.STEP, view.zoom(), 1e-12);
        }
    }

    @Test
    void noTextIsWiderThanItsBlockAtAnyZoom() {
        var zooms = new ArrayList<Double>();
        for (double z : ProgramView.steps()) zooms.add(z);
        assertEquals(ProgramView.LEAST, ProgramView.steps()[0], 1e-12, "the least zoom the wheel reaches is gated too");
        zooms.addAll(List.of(.37, .5, .61, .83));
        for (var d : drafts()) {
            var diagram = diagram(d, d);
            for (double z : zooms) {
                var f = new ProgramDiagram.Frame(10, 20, z);
                var c = new Texts();
                diagram.draw(c, f);
                var p = new FlowsheetPainter(c, 10, 20, z, 1);
                if (!p.labels()) {
                    assertTrue(c.drawn.isEmpty(), "no text below the least font, zoom " + z);
                    continue;
                }
                for (var part : diagram.parts().values()) {
                    double w = ProgramDiagram.canvasRect(f, part).w();
                    assertTrue(M.width(part.text()) * p.fontScale() <= w - 2, part.id() + " text at " + z);
                    assertTrue(M.width(part.caption()) * p.fontScale() <= w + 1, part.id() + " caption at " + z);
                    int widestIn = part.ins().stream().mapToInt(M::width).max().orElse(0);
                    int widestOut = part.outs().stream().mapToInt(M::width).max().orElse(0);
                    assertTrue((widestIn + widestOut + 10) * p.fontScale() <= w, part.id() + " pins at " + z);
                }
                for (var drawn : c.drawn) assertEquals(p.fontScale(), drawn.scale(), 1e-6, drawn.text());
            }
        }
    }

    @Test
    void pinsHitWhereTheyDraw() {
        for (var d : drafts())
            for (double z : ProgramView.steps()) {
                var diagram = diagram(d, d);
                var f = new ProgramDiagram.Frame(3, 7, z);
                for (var part : diagram.parts().values()) {
                    for (int i = 0; i < part.outs().size(); i++) {
                        var r = ProgramDiagram.pinRect(f, part, true, i);
                        assertEquals(new ProgramDiagram.Pin(part.id(), true, i), diagram.hit(f, f.x(part.x() + part.w()), f.y(part.pinY(i))).pin(), part.id());
                        assertTrue(r.contains(f.x(part.x() + part.w()), f.y(part.pinY(i))));
                    }
                    for (int i = 0; i < part.ins().size(); i++)
                        assertEquals(new ProgramDiagram.Pin(part.id(), false, i), diagram.hit(f, f.x(part.x()), f.y(part.pinY(i))).pin(), part.id());
                    // The drawn square sits inside the hit box; the pin's own point is on it.
                    for (int i = 0; i < part.ins().size(); i++) {
                        var pin = new ProgramDiagram.Pin(part.id(), false, i);
                        assertTrue(diagram.onDrawnPin(f, pin, f.x(part.x()), f.y(part.pinY(i))), part.id());
                        var drawn = ProgramDiagram.drawnPinRect(f, part, false, i);
                        assertTrue(drawn.w() <= ProgramDiagram.pinRect(f, part, false, i).w() + 2, part.id() + " at " + z);
                        assertFalse(diagram.onDrawnPin(f, pin, drawn.right() + 1, drawn.y() + drawn.h() / 2.0), part.id());
                    }
                    var r = ProgramDiagram.canvasRect(f, part);
                    assertEquals(part.id(), diagram.blockAt(f, r.x() + r.w() / 2.0, r.y() + r.h() / 2.0));
                    // The block's middle, away from its pins, hits the block.
                    assertEquals(new ProgramDiagram.Hit(part.id(), null), diagram.hit(f, r.x() + r.w() / 2.0, r.y() + r.h() / 2.0), part.id());
                }
                assertEquals(new ProgramDiagram.Hit(null, null), diagram.hit(f, -500, -500));
            }
    }

    /**
     * Every template's every output wire shows its value in the well at 464 by 254 (the painter drops a label it cannot place clear
     * of the blocks): at zoom 1, the view's own and the most a fit takes, and at the fitted zoom where that draws texts
     * ({@link FlowsheetPainter#MIN_FONT}; a template of three or four rows fits the 88 px well below it and draws none).
     */
    @Test
    void everyTemplatesOutputWiresShowTheirValuesAt464() {
        var glass = new Rect(11, 77, 442, 88);
        var all = drafts();
        for (int i = 0; i < ProgramTemplates.Template.values().length; i++) {
            var d = all.get(i);
            var diagram = diagram(d, d);
            var view = new ProgramView();
            view.layout(glass);
            view.fit(diagram.bounds());
            var outputs = new java.util.HashSet<String>();
            for (var w : d.wires()) outputs.add(w.from() + ":" + w.out());
            var frames = new ArrayList<ProgramDiagram.Frame>(List.of(new ProgramDiagram.Frame(glass.x(), glass.y(), 1)));
            if (view.zoom() >= FlowsheetPainter.MIN_FONT) frames.add(view.frame());
            for (var f : frames) {
                var placed = diagram.values(new FlowsheetPainter(new Texts(), f.ox(), f.oy(), f.zoom(), 1), f);
                assertEquals(outputs.size(), placed.size(), ProgramTemplates.Template.values()[i] + ": a value on every output's wire, zoom " + f.zoom());
            }
        }
    }

    @Test
    void aWiresValueNeverCoversABlock() {
        for (var d : drafts()) {
            var diagram = diagram(d, d);
            for (double z : List.of(.5, .8, 1.0, 1.25, 2.0)) {
                var f = new ProgramDiagram.Frame(0, 0, z);
                var placed = diagram.values(new FlowsheetPainter(new Texts(), 0, 0, z, 1), f);
                if (z >= 1) assertFalse(placed.isEmpty(), "values show at zoom " + z);
                for (var label : placed)
                    for (var part : diagram.parts().values())
                        assertFalse(label.box().overlaps(ProgramDiagram.canvasRect(f, part)), label.text() + " over " + part.id() + " at " + z);
            }
        }
    }

    @Test
    void aDraftThatDiffersFromTheRunningProgramIsAmberAndShowsNoValue() {
        var running = drafts().get(2);
        var e = new ProgramEditor(running);
        var added = e.add(BlockKinds.Kind.NOT, 300, 100);
        e.set("sp", new Block.Constant("sp", Dimension.MASS_FLOW, 2), null);
        var diagram = new ProgramDiagram(new ProgramDiagram.Input(e.draft(), running, values(running), NAMES, ProgramUnits.SI, Set.of(), null, null), M);
        assertTrue(diagram.differs(added));
        assertTrue(diagram.differs("sp"), "a changed entry");
        assertFalse(diagram.differs("hold"));
        assertNull(diagram.value("sp", 0), "a changed block has no value");
        assertNotNull(diagram.value("hold", 0));
        var spWire = e.draft().into("hold", 1);
        assertEquals(com.wormzjl.icheme.client.gui.common.kit.Palette.WARN, diagram.colour(spWire));
        assertEquals(ProgramDiagram.NUMBER, diagram.colour(e.draft().into("out", 0)));
        // A bad signal is red, a state on teal and off grey, dashed (a state).
        var bad = new HashMap<>(values(running));
        bad.put("hold", List.of(new ProgramDiagram.Value(0, false, Dimension.MASS_FLOW)));
        var red = new ProgramDiagram(new ProgramDiagram.Input(running, running, bad, NAMES, ProgramUnits.SI, Set.of(), null, null), M);
        assertEquals(com.wormzjl.icheme.client.gui.common.kit.Palette.RED, red.colour(running.into("out", 0)));
        assertEquals("bad", red.valueText(red.value("hold", 0)));
        var cut = drafts().get(8);
        var logic = diagram(cut, cut);
        assertTrue(logic.state("lat", 0));
        assertEquals(com.wormzjl.icheme.client.gui.common.kit.Palette.TEAL, logic.colour(cut.into("inv", 0)));
        assertEquals("on", logic.valueText(logic.value("lat", 0)));
    }

    @Test
    void aValueReadsInTheClientsUnits() {
        var u = new ProgramUnits(com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit.CELSIUS,
                com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit.BAR, com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit.PER_HOUR);
        assertEquals("64.60 °C", u.format(337.75, Dimension.TEMPERATURE, "on", "off"));
        assertEquals("4.82 bar", u.format(4.82e5, Dimension.PRESSURE, "on", "off"));
        assertEquals("3600 kg/h", u.format(1, Dimension.MASS_FLOW, "on", "off"));
        assertEquals(1.0, u.parse("3600", Dimension.MASS_FLOW), 1e-12);
        assertEquals(273.15 + 65, u.parse("65", Dimension.TEMPERATURE), 1e-9);
        assertTrue(Double.isNaN(u.parse("abc", Dimension.NUMBER)));
        assertEquals(Double.POSITIVE_INFINITY, u.parse("∞", Dimension.MASS_FLOW));
    }

    @Test
    void drawingAFullProgramFormatsNothing() {
        // A full program: a constant and LIMIT - 1 lines in a chain, each with its value; the draft is the running program.
        int full = com.wormzjl.icheme.science.control.Program.LIMIT;
        var nodes = new ArrayList<ProgramDraft.Node>();
        var wires = new ArrayList<com.wormzjl.icheme.science.control.Wire>();
        nodes.add(new ProgramDraft.Node(new Block.Constant("c", Dimension.PRESSURE, 1), 0, 0, null));
        for (int i = 1; i < full; i++) {
            nodes.add(new ProgramDraft.Node(new Block.Linear("l" + i, 1, i, Dimension.PRESSURE), 90 * i, (i % 4) * 40, null));
            wires.add(new com.wormzjl.icheme.science.control.Wire(i == 1 ? "c" : "l" + (i - 1), 0, "l" + i, 0));
        }
        var d = new ProgramDraft(true, nodes, wires);
        var values = new HashMap<String, List<ProgramDiagram.Value>>();
        for (int i = 0; i < full; i++) values.put(i == 0 ? "c" : "l" + i, List.of(new ProgramDiagram.Value(1000 + i, true, Dimension.PRESSURE)));
        int[] asked = {0};
        var counting = new ProgramDiagram.Names() {
            public String reading(UUID tag) { return "T"; }
            public String handle(ControlOutput output) { return "CV"; }
            public String text(String key) { asked[0]++; return key; }
        };
        var diagram = new ProgramDiagram(new ProgramDiagram.Input(d, d, values, counting, ProgramUnits.SI, Set.of(), null, null), M);
        assertTrue(asked[0] > 0, "the labels' texts are made with the diagram");
        asked[0] = 0;
        for (double z : ProgramView.steps()) diagram.draw(new Texts(), new ProgramDiagram.Frame(0, 0, z));
        // A value text asks for the words on and off: before, a frame of 128 blocks made 127 texts and searched up to 8128 more for colours.
        assertEquals(0, asked[0], "a frame makes no value text");
    }
}
