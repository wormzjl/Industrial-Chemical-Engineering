package com.wormzjl.icheme.client.gui.tutorial.cards;

import com.google.gson.JsonParser;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.control.ProgramDiagram;
import com.wormzjl.icheme.client.gui.tutorial.GuidePage;
import com.wormzjl.icheme.science.tutorial.guide.GuideFile;
import com.wormzjl.icheme.science.tutorial.guide.Progress;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The worked control cases of the Field Guide (batch 2026-12-01-control-system, brief 19): each case's draft compiles with no
 * refusal; a real scan at each moment gives the numbers of the brief's table (section 4.3) within 1e-9, the filter's latch holding
 * at moment 3; every part of every diagram and its sentence stand inside the card's area at 464 by 254 and 312 by 232, and at
 * 464 by 254 the zoom keeps the glass's texts (at least {@code FlowsheetPainter.MIN_FONT}).
 */
class ControlCaseTest {
    static final Measure M = Measure.fixed(6);
    static final int[][] SIZES = {{GuidePage.DESIGN_WIDTH, GuidePage.DESIGN_HEIGHT}, {312, 232}};

    static Map<String, String> english() throws Exception {
        var json = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/icheme/lang/en_us.json"))).getAsJsonObject();
        var lang = new HashMap<String, String>();
        for (var e : json.entrySet()) lang.put(e.getKey(), e.getValue().getAsString());
        return lang;
    }

    static Function<String, String> tr(Map<String, String> lang) {
        return key -> {
            assertTrue(lang.containsKey(key), "an English line for " + key);
            return lang.get(key);
        };
    }

    /** The card's drawing area on the guide's glass at {@code w} by {@code h}, as the guide places an open card. */
    static Rect area(Card card, int w, int h, Function<String, String> tr) {
        var page = GuidePage.place(new GuidePage.Input(GuideFile.load(), new Progress(Set.of()), "welcome", null), w, h, M, tr, "Light panel");
        var view = card.wide() ? com.wormzjl.icheme.client.gui.tutorial.FilmLayout.glass(com.wormzjl.icheme.client.gui.common.kit.PanelSkin.LIGHT, GuidePage.wideWell(w, h))
                : page.view();
        return GuidePage.card("control/case", card, view, M, tr).drawing();
    }

    /** A canvas that draws nothing, in the tests' font: the painter only places labels on it. */
    static final com.wormzjl.icheme.client.gui.common.kit.Canvas NO_CANVAS = new com.wormzjl.icheme.client.gui.common.kit.Canvas() {
        public Measure measure() { return M; }
        public void fill(int x0, int y0, int x1, int y1, int argb) {}
        public void text(String text, int x, int y, int argb) {}
        public void text(String text, float x, float y, float scale, int argb) {}
        public void clip(Rect area) {}
        public void unclip() {}
    };

    /** Whether two boxes share a pixel. */
    static boolean meets(Rect a, Rect b) {
        return a.x() < b.right() && b.x() < a.right() && a.y() < b.bottom() && b.y() < a.bottom();
    }

    static double handle(ControlCase card, int moment, com.wormzjl.icheme.runtime.control.ControlOutput output) {
        var s = card.results().get(moment).handles().get(output.id());
        assertNotNull(s, card.name() + " moment " + (moment + 1) + ": writes " + output);
        assertTrue(s.good(), card.name() + " moment " + (moment + 1) + ": a good signal to " + output);
        return s.value();
    }

    static double value(ControlCase card, int moment, String block) {
        var s = card.results().get(moment).values().get(block)[0];
        assertTrue(s.good(), card.name() + " moment " + (moment + 1) + ": " + block + " good");
        return s.value();
    }

    @Test
    void eachDraftCompilesWithNoRefusal() {
        for (var name : ControlCase.NAMES) {
            var card = (ControlCase) Cards.build(name);
            assertNotNull(card, name);
            assertNull(card.draft().refusal(ControlCase.catalog(card.draft())), name);
            assertTrue(card.draft().unpicked().isEmpty(), name + ": every reading and handle picked");
            assertEquals(card.moments().size(), card.steps(), name + ": a slider step a moment");
            assertEquals(card.moments().size(), card.results().size(), name);
            for (var r : card.results()) assertNull(r.status(), name + ": no refusal or notice");
            assertEquals(0, card.moment(0), name);
            assertEquals(card.moments().size() - 1, card.moment(1), name);
            assertFalse(card.done(.4, Set.of()), name);
            assertTrue(card.done(1, Set.of()), name + ": the last moment ends the step");
        }
    }

    @Test
    void theCascadesInnerSetPointIsTheOuterHoldsAnswer() {
        var card = new ControlCase(ControlCase.CASCADE);
        assertEquals(4.0, handle(card, 0, ControlCase.FV_0005), 1e-9);
        assertEquals(4.6, value(card, 1, "outer"), 1e-9, "the inner hold's set point pin");
        assertEquals(4.6, handle(card, 1, ControlCase.FV_0005), 1e-9);
    }

    @Test
    void theRatioIsTheWildFlowTimesItsEntry() {
        var card = new ControlCase(ControlCase.RATIO);
        assertEquals(2.0, handle(card, 0, ControlCase.FV_0002), 1e-9);
        assertEquals(1.5, handle(card, 1, ControlCase.FV_0002), 1e-9);
    }

    @Test
    void theOverridePassesTheLowerAnswer() {
        var card = new ControlCase(ControlCase.OVERRIDE);
        assertEquals(6.0, handle(card, 0, ControlCase.FV_0004), 1e-9);
        assertEquals(2.5, handle(card, 1, ControlCase.FV_0004), 1e-9);
    }

    @Test
    void theFiltersLatchHoldsUntilReset() {
        var card = new ControlCase(ControlCase.FILTER);
        assertEquals(20e3, value(card, 0, "dp"), 1e-9);
        assertEquals(0, value(card, 0, "cmp"), 1e-9, "20 kPa is under 50 - 5 kPa");
        assertEquals(0, value(card, 0, "lat"), 1e-9);
        assertEquals(0, handle(card, 0, ControlCase.XV_0031), 1e-9, "the standby pair shut");
        assertEquals(1, handle(card, 0, ControlCase.XV_0032), 1e-9, "the duty pair open");
        assertEquals(60e3, value(card, 1, "dp"), 1e-9);
        assertEquals(1, value(card, 1, "lat"), 1e-9, "60 kPa is over 50 + 5 kPa");
        assertEquals(1, handle(card, 1, ControlCase.XV_0031), 1e-9);
        assertEquals(0, handle(card, 1, ControlCase.XV_0032), 1e-9);
        assertEquals(0, value(card, 2, "cmp"), 1e-9, "the drop is back under the limit");
        assertEquals(1, value(card, 2, "lat"), 1e-9, "the latch holds");
        assertEquals(1, handle(card, 2, ControlCase.XV_0031), 1e-9);
        assertEquals(0, handle(card, 2, ControlCase.XV_0032), 1e-9);
    }

    @Test
    void theCompensatedSetPointFollowsThePressure() {
        var card = new ControlCase(ControlCase.COMPENSATED);
        assertEquals(353.15, value(card, 0, "line"), 1e-9, "T = 353.15 K (80 °C) at the base pressure");
        assertEquals(4.0, handle(card, 0, ControlCase.FV_0005), 1e-9);
        assertEquals(353.75, value(card, 1, "line"), 1e-9, "3e-5 K/Pa over 20 kPa: 0.6 K more");
        assertEquals(3.7, handle(card, 1, ControlCase.FV_0005), 1e-9);
    }

    @Test
    void everyDiagramStandsWholeInsideItsCard() throws Exception {
        var tr = tr(english());
        for (var name : ControlCase.NAMES) {
            var card = new ControlCase(name);
            for (var size : SIZES) {
                var area = area(card, size[0], size[1], tr);
                for (int k = 0; k < card.moments().size(); k++) {
                    var at = name + " moment " + (k + 1) + " at " + size[0] + "x" + size[1];
                    var l = card.layout(area, M, tr, Card.UNITS, k);
                    assertTrue(l.box().inside(area), at + ": the diagram's box in the area");
                    for (var part : l.diagram().parts().values()) {
                        var r = ProgramDiagram.canvasRect(l.frame(), part);
                        assertTrue(r.inside(l.box()), at + ": " + part.id() + " " + r + " in " + l.box());
                    }
                    var b = l.diagram().bounds();
                    var whole = new Rect(l.frame().x(b.x()), l.frame().y(b.y()), (int) Math.ceil(b.w() * l.frame().zoom()), (int) Math.ceil(b.h() * l.frame().zoom()));
                    assertTrue(whole.inside(l.box()), at + ": the captions and pins too, " + whole + " in " + l.box());
                    assertTrue(l.sentenceY() >= l.box().bottom(), at + ": the sentence under the diagram");
                    for (var line : l.sentence()) assertTrue(M.width(line) <= area.w() - 8, at + ": " + line);
                    System.out.printf(java.util.Locale.ROOT, "ZOOM %s area %dx%d box %dx%d sheet %dx%d zoom %.3f%n", at, area.w(), area.h(), l.box().w(), l.box().h(), b.w(), b.h(), l.frame().zoom());
                    if (size[0] == GuidePage.DESIGN_WIDTH) {
                        assertTrue(l.frame().zoom() >= .6, at + ": the texts and wire values drawn, zoom " + l.frame().zoom());
                        // Every output's value finds room on the glass: the painter drops a label it cannot place clear of the blocks.
                        var outputs = new java.util.HashSet<String>();
                        for (var w : card.draft().wires()) if (card.values(k).getOrDefault(w.from(), java.util.List.of()).size() > w.out()) outputs.add(w.from() + ":" + w.out());
                        var placed = l.diagram().values(new com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter(NO_CANVAS, l.frame().ox(), l.frame().oy(), l.frame().zoom(), 1), l.frame());
                        assertEquals(outputs.size(), placed.size(), at + ": a value on every output's wire");
                    }
                    // No two blocks overlap, nor a block and another's caption.
                    var parts = java.util.List.copyOf(l.diagram().parts().values());
                    for (int i = 0; i < parts.size(); i++)
                        for (int j = i + 1; j < parts.size(); j++) {
                            var a = parts.get(i);
                            var o = parts.get(j);
                            assertFalse(meets(a.rect(), o.rect()), at + ": " + a.id() + " and " + o.id() + " overlap");
                            assertFalse(meets(a.rect(), o.captionRect(M)) || meets(o.rect(), a.captionRect(M)), at + ": " + a.id() + " and " + o.id() + "'s captions");
                        }
                }
            }
        }
    }

    @Test
    void everyLineIsInEnglish() throws Exception {
        var lang = english();
        for (var name : ControlCase.NAMES) {
            var card = Cards.build(name);
            assertTrue(lang.containsKey(card.captionKey()), card.captionKey());
            assertTrue(lang.containsKey(card.controlKey()), card.controlKey());
            for (var key : card.textKeys()) assertTrue(lang.containsKey(key), key);
        }
    }
}
