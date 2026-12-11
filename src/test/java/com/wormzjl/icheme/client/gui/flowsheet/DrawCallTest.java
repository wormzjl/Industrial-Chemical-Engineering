package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter;
import com.wormzjl.icheme.client.gui.common.kit.HeldDraws;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.PanelSkin;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.Sprite;
import com.wormzjl.icheme.client.gui.control.PlantGlass;
import com.wormzjl.icheme.client.gui.control.PlantOverlay;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetSolver;
import com.wormzjl.icheme.science.flowsheet.Params;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The loops of fills draw in one batch (the owner, 2026-11-03: "A: batch the loops"): counted as the game draws them
 * (1.21.1 {@code GuiGraphics}), the sheet's grid, a circle and an LED reading are one draw call each, and the sample
 * sheet's drawing stays in its budget.
 */
class DrawCallTest {
    /** Counts draw calls as the game makes them ({@link HeldDraws}, as {@code GuiCanvas} holds a batch's texts and sprites). */
    private static final class Counting implements Canvas {
        final HeldDraws held = new HeldDraws();
        final List<Integer> arrowColumns = new ArrayList<>();
        final List<Rect> accents = new ArrayList<>();
        int fills, texts, labelPlates;

        int draws() {
            return held.draws();
        }

        @Override
        public Measure measure() {
            return SheetFixture.M;
        }

        @Override
        public void batch(Runnable body) {
            held.begin(() -> {
            });
            try {
                body.run();
            } finally {
                held.end();
            }
        }

        @Override
        public void fill(int x0, int y0, int x1, int y1, int argb) {
            fills++;
            if (argb == SheetPainter.PLATE) labelPlates++;
            if (argb == Palette.MUTED && x1 - x0 == 1 && y1 - y0 > 1) arrowColumns.add(x0);
            if (argb == Palette.ACCENT) accents.add(new Rect(x0, y0, x1 - x0, y1 - y0));
            held.fill(Math.min(x0, x1), Math.min(y0, y1), Math.max(x0, x1), Math.max(y0, y1));
        }

        @Override
        public void text(String text, int x, int y, int argb) {
            text(text, x, y, 1, argb);
        }

        @Override
        public void text(String text, float x, float y, float scale, int argb) {
            texts++;
            held.text(x, y, x + measure().width(text) * scale, y + measure().height() * scale, () -> {
            });
        }

        @Override
        public void sprite(Sprite sprite, float x0, float y0, float x1, float y1, int argb) {
            held.sprite(x0, y0, x1, y1, () -> {
            });
        }

        @Override
        public void clip(Rect area) {
            held.clip();
        }

        @Override
        public void unclip() {
            held.clip();
        }
    }

    /**
     * The sample's Flowsheet drawing, unsolved, fitted to a 900 by 440 box: 471 draw calls for its 2,851 fills since the plant's
     * own boilers and tower loop joined it, 5 units and 11 lines more (batch 2026-12-10-test-world-utilities); 327 for
     * 2,528 when the loops were batched (2026-11-03), each fill a draw call before; 10 % above that (360 before the utilities).
     */
    private static final int SAMPLE_BUDGET = 518;
    /**
     * The same drawing in a frame batch: 15 fill runs and 14 text runs with the plant's own boilers and tower loop (batch
     * 2026-12-10-test-world-utilities; 10 and 10 on the test world's crude unit, batch 2026-11-24-test-world-desalter; 8 and 7 on
     * the old sample, 2026-11-04), its sprites apart; 10 % above that (22 before the utilities).
     */
    private static final int FRAME_RUNS = 32;

    @Test
    void theGridIsOneDrawAtAnyBoxSizeAndZoom() {
        var empty = new Flowsheet(SheetFixture.basis(), List.of(), List.of(), FlowsheetSolver.Settings.DEFAULT);
        var layout = SheetLayout.of(empty, SheetFixture.M);
        var state = new SheetState(empty, null, null, 0, null);
        for (var box : List.of(new Rect(0, 0, 64, 48), new Rect(10, 20, 464, 254), new Rect(5, 5, 944, 524), new Rect(0, 0, 2000, 1200)))
            for (double zoom : new double[]{SheetView.LEAST, 0.5, 1, SheetView.MOST}) {
                var view = new SheetView();
                view.layout(box);
                view.zoom(zoom, box.x(), box.y());
                var c = new Counting();
                SheetPainter.draw(c, layout, state, view, null, null, new SheetFixture.Texts());
                assertTrue(c.fills > 1, "the grid has dots in " + box + " at zoom " + zoom);
                assertEquals(1, c.draws(), c.fills + " dots in " + box + " at zoom " + zoom);
            }
    }

    @Test
    void aCircleIsOneDraw() {
        for (int r : new int[]{2, 6, 20}) {
            var c = new Counting();
            new FlowsheetPainter(c, 0, 0, 1, 1).circle(50, 50, r, FlowsheetPainter.Look.TEAL);
            assertTrue(c.fills > 2 * r, "radius " + r + " in rows");
            assertEquals(1, c.draws(), "radius " + r);
        }
    }

    @Test
    void anLedReadingIsOneDraw() {
        for (var skin : List.of(PanelSkin.LIGHT, PanelSkin.DARK))
            for (String value : List.of("0", "123.4", "8888.88")) {
                // The window's bezel and glass are three fills of their own; the reading is the fourth draw.
                var c = new Counting();
                skin.meter(c, new Rect(0, 0, 80, 16), value);
                assertTrue(c.fills > 3 + 7, value + " in segments");
                assertEquals(4, c.draws(), "the window and one draw for " + value);
                var lcd = new Counting();
                skin.field(lcd, new Rect(0, 0, 80, 16), value, "", false);
                assertEquals(4, lcd.draws(), "an entry's " + value);
            }
    }

    /** A DCS plant sheet's bubbles and signal lines (brief 13): one batch, whatever their number, at reading size and as dots. */
    @Test
    void thePlantSheetsBubblesAreOneBatch() {
        var tile = new com.wormzjl.icheme.runtime.control.PlantSheet.Tile("V-0001", "1", "", "drum", null, com.wormzjl.icheme.science.flowsheet.Params.none(), List.of(1L), "", 0, 0, false, List.of());
        var plant = new com.wormzjl.icheme.runtime.control.PlantSheet(List.of(tile), List.of(), 0);
        var layout = SheetLayout.of(com.wormzjl.icheme.client.gui.control.PlantOverlay.sheet(plant, SheetFixture.M), SheetFixture.M);
        var bubbles = new java.util.ArrayList<com.wormzjl.icheme.runtime.control.PlantBubbles.Bubble>();
        var at = new com.wormzjl.icheme.runtime.control.PlantBubbles.Anchor("V-0001", "", "", "");
        for (int i = 0; i < 12; i++) bubbles.add(new com.wormzjl.icheme.runtime.control.PlantBubbles.Bubble("TT-" + i, "t" + i, false, "TT", "", at, List.of(), List.of()));
        bubbles.add(new com.wormzjl.icheme.runtime.control.PlantBubbles.Bubble("TIC-1", "c", true, "TIC", "", at, List.of("t0"), List.of(at)));
        var overlay = com.wormzjl.icheme.client.gui.control.PlantOverlay.place(layout, bubbles, b -> 40);
        var shown = new java.util.HashMap<String, com.wormzjl.icheme.client.gui.control.PlantOverlay.Shown>();
        for (var b : bubbles) shown.put(b.key(), new com.wormzjl.icheme.client.gui.control.PlantOverlay.Shown("352 °C", 0));
        for (double zoom : new double[]{0.4, 1}) {
            var c = new Counting();
            com.wormzjl.icheme.client.gui.control.PlantOverlay.draw(c, new FlowsheetPainter(c, 0, 0, zoom, 1), overlay, shown, zoom, "t3");
            assertTrue(c.fills > 13, "the bubbles at zoom " + zoom);
            assertTrue(c.draws() <= 2, c.draws() + " draw calls at zoom " + zoom);
        }
    }

    @Test
    void aDcsRouteDragIndicatorFollowsTheSheetPanAndZoom() {
        var sheet = new Flowsheet(SheetFixture.basis(), List.of(), List.of(), FlowsheetSolver.Settings.DEFAULT);
        var layout = SheetLayout.forPlant(sheet, SheetFixture.M);
        var state = new SheetState(sheet, null, null, 0, null);
        var overlay = new PlantOverlay.Overlay(List.of(), List.of());
        var glass = new Rect(24, 42, 380, 280);
        for (double zoom : new double[]{0.65, 1.3}) {
            for (int[] segment : List.of(new int[]{80, 90, 114, 90}, new int[]{80, 90, 80, 114})) {
                var view = new SheetView();
                view.restore(zoom, 93.2, 52.7);
                var drawing = new PlantGlass.Sheet(layout, state, overlay, Map.of(), new PlantGlass.StreamMove(null, segment), id -> 0);
                var canvas = new Counting();
                PlantGlass.draw(canvas, PanelSkin.DARK, new Rect(24, 24, 380, 12), "", 0, glass, view,
                        drawing, null, null, false, new SheetFixture.Texts());
                int x = (int) Math.round(view.canvasX(0)) + (int) Math.round(segment[0] * zoom);
                int y = (int) Math.round(view.canvasY(0)) + (int) Math.round(segment[1] * zoom);
                int width = (int) Math.round(segment[2] * zoom) - (int) Math.round(segment[0] * zoom) + 1;
                int height = (int) Math.round(segment[3] * zoom) - (int) Math.round(segment[1] * zoom) + 1;
                assertEquals(List.of(new Rect(x, y, width, height)), canvas.accents);
            }
        }
    }

    @Test
    void theSampleSheetsDrawingStaysInItsBudget() {
        var sheet = SheetFixture.sample();
        var layout = SheetLayout.of(sheet, SheetFixture.M);
        var view = new SheetView();
        view.layout(new Rect(0, 0, 900, 440));
        view.fit(layout.bounds());
        var c = new Counting();
        SheetPainter.draw(c, layout, new SheetState(sheet, null, null, 0, null), view, null, null, new SheetFixture.Texts());
        System.out.println("sample sheet: " + c.draws() + " draw calls, " + c.fills + " fills");
        assertTrue(c.draws() <= SAMPLE_BUDGET, c.draws() + " draw calls (" + c.fills + " fills) against " + SAMPLE_BUDGET);
    }

    @Test
    void unnamedDcsStreamsAndJunctionsDrawNoLabelPlates() {
        var units = List.of(new Flowsheet.Unit("P-101", "pump", "P-101", 18, 40, Params.none()),
                new Flowsheet.Unit("tee:5", "splitter", "", 116, 40, Params.none()),
                new Flowsheet.Unit("P-102", "pump", "P-102", 210, 40, Params.none()));
        var inlet = new Flowsheet.Stream("supply", "", new Flowsheet.End("P-101", "out"), new Flowsheet.End("tee:5", "in"), null);
        var view = new SheetView();
        view.layout(new Rect(0, 0, 300, 125));
        for (String name : List.of("", "   ", "Crude charge")) {
            var stream = new Flowsheet.Stream("charge", name, new Flowsheet.End("tee:5", "out/1"), new Flowsheet.End("P-102", "in"), null);
            var sheet = new Flowsheet(SheetFixture.basis(), units, List.of(inlet, stream), FlowsheetSolver.Settings.DEFAULT);
            var layout = SheetLayout.forPlant(sheet, SheetFixture.M);
            var canvas = new Counting();
            SheetPainter.draw(canvas, layout, new SheetState(sheet, null, null, 0, null), view, null, null, new SheetFixture.Texts());
            assertEquals(name.isBlank() ? 2 : 3, canvas.labelPlates, "only named units and streams get a label plate");
        }
    }

    @Test
    void liveHeadsFollowTheObservedDirectionWhileTheRouteStaysInPlace() {
        var units = List.of(new Flowsheet.Unit("P-101", "pump", "P-101", 18, 40, Params.none()),
                new Flowsheet.Unit("P-102", "pump", "P-102", 210, 40, Params.none()));
        var stream = new Flowsheet.Stream("charge", "", new Flowsheet.End("P-101", "out"), new Flowsheet.End("P-102", "in"), null);
        var sheet = new Flowsheet(SheetFixture.basis(), units, List.of(stream), FlowsheetSolver.Settings.DEFAULT);
        var layout = SheetLayout.forPlant(sheet, SheetFixture.M);
        var view = new SheetView();
        view.layout(new Rect(0, 0, 300, 125));
        var state = new SheetState(sheet, null, null, 0, null);
        for (int sign : new int[]{1, 0, -1}) {
            var canvas = new Counting();
            SheetPainter.draw(canvas, layout, state, view, null, null, new SheetFixture.Texts(), null, 1,
                    id -> id.equals("charge") ? sign : 0, null);
            if (sign == 0) assertTrue(canvas.arrowColumns.isEmpty());
            else {
                assertFalse(canvas.arrowColumns.isEmpty());
                assertTrue(canvas.arrowColumns.stream().allMatch(x -> sign > 0 ? x > 125 : x < 125));
            }
        }
        var simulator = new Counting();
        SheetPainter.draw(simulator, layout, state, view, null, null, new SheetFixture.Texts());
        assertFalse(simulator.arrowColumns.isEmpty());
        assertTrue(simulator.arrowColumns.stream().allMatch(x -> x > 125));
    }

    /**
     * The P, T key's lines (the owner, 2026-11-04: "Add a button to show/hide boundary conditions on the GUI (P, T)"): the
     * streams' T and P lines draw on the sample's canvas, in one batch of their own: a fill run for their plates, a text run.
     */
    @Test
    void theStreamsConditionsDrawInOneBatch() {
        var sheet = SheetFixture.sample();
        var layout = SheetLayout.of(sheet, SheetFixture.M);
        var view = new SheetView();
        view.layout(new Rect(0, 0, 900, 440));
        view.fit(layout.bounds());
        var state = new SheetState(sheet, null, null, 0, null);
        var bare = new Counting();
        SheetPainter.draw(bare, layout, state, view, null, null, new SheetFixture.Texts());
        var shown = new Counting();
        SheetPainter.draw(shown, layout, state, view, null, null, new SheetFixture.Texts(), stream -> List.of("100.0 °C", "2.50 bar"));
        assertTrue(shown.texts >= bare.texts + layout.lines().size(), shown.texts + " texts against " + bare.texts + " for " + layout.lines().size() + " streams");
        assertTrue(shown.draws() <= bare.draws() + 2, shown.draws() + " draw calls against " + bare.draws());
    }

    /**
     * In the screen's frame batch (P5, 2026-11-04) the sheet's texts and sprites wait, so they no longer break its fill runs:
     * the sample's drawing, its labels and its symbols in a few runs, each sprite still a draw of its own.
     */
    @Test
    void inTheFrameBatchTheSheetsTextsNoLongerBreakItsFills() {
        var sheet = SheetFixture.sample();
        var layout = SheetLayout.of(sheet, SheetFixture.M);
        var view = new SheetView();
        view.layout(new Rect(0, 0, 900, 440));
        view.fit(layout.bounds());
        var c = new Counting();
        c.batch(() -> SheetPainter.draw(c, layout, new SheetState(sheet, null, null, 0, null), view, null, null, new SheetFixture.Texts()));
        var held = c.held;
        System.out.println("sample sheet in a frame batch: " + held.fillDraws() + " fill runs, " + held.textDraws() + " text runs, " + held.spriteDraws() + " sprites");
        assertTrue(held.fillDraws() + held.textDraws() <= FRAME_RUNS, held.fillDraws() + " fill runs and " + held.textDraws() + " text runs against " + FRAME_RUNS);
    }

    /** A help tour's stop over the simulator (batch 2026-11-12-tutorial-system, P4b): the dim, the frame and the bubble with its sentence and keys, in one batch. */
    private static final int TOUR_DRAWS = 4;

    /**
     * An open tour adds a few draw calls to the screen's frame (P4b): the stop's fills go in runs and its texts wait for them,
     * at every stop of the simulator's sheet tour, the last one with its Show me key, at the smallest and the design frame.
     */
    @Test
    void aTourStopIsAFewDraws() {
        var words = new com.wormzjl.icheme.client.gui.tutorial.TourLayout.Words("Back", "Next", "Done", "Close", "Show me");
        int most = 0;
        for (int[] size : new int[][]{{SimulatorFrame.LEAST_W, SimulatorFrame.LEAST_H}, {SimulatorFrame.DOOR_W, SimulatorFrame.DOOR_H}}) {
            var frame = new SimulatorFrame(size[0], size[1]);
            for (var lit : List.of(frame.status(), frame.palette(), SimulatorFrame.inner(frame.well()), frame.help()))
                for (boolean last : new boolean[]{false, true}) {
                    var layout = com.wormzjl.icheme.client.gui.tutorial.TourLayout.of(size[0], size[1], lit,
                            "Drag a unit from these tiles onto the sheet to add it, then join its ports with lines.", !last, last, last, words, SheetFixture.M);
                    var c = new Counting();
                    layout.draw(c, PanelSkin.DARK, "next");
                    assertTrue(c.texts > 0 && c.fills > 0);
                    most = Math.max(most, c.draws());
                }
        }
        System.out.println("a tour stop: at most " + most + " draw calls");
        assertTrue(most <= TOUR_DRAWS, most + " draw calls against " + TOUR_DRAWS);
    }

    /**
     * P5: an equipment page draws no more than the guide's busiest chapter page at the same size (its budget: the page shows in
     * the chapter's place), and the unit map card no more than the sample sheet's budget.
     */
    @Test
    void anEquipmentPageAndTheUnitMapStayInTheGuidesBudget() {
        var guide = com.wormzjl.icheme.science.tutorial.guide.GuideFile.load();
        var pages = com.wormzjl.icheme.science.tutorial.guide.PageFile.load();
        java.util.function.Function<String, String> tr = key -> key;
        var state = com.wormzjl.icheme.client.gui.tutorial.cards.Card.State.of(0, 0);
        for (int[] size : new int[][]{{464, 254}, {312, 232}}) {
            int budget = 0, most = 0;
            for (var chapter : guide.chapters()) {
                var p = com.wormzjl.icheme.client.gui.tutorial.GuidePage.place(new com.wormzjl.icheme.client.gui.tutorial.GuidePage.Input(guide,
                        com.wormzjl.icheme.science.tutorial.guide.Progress.NONE, chapter.id(), null), size[0], size[1], SheetFixture.M, tr, "theme");
                var c = new Counting();
                p.draw(c, PanelSkin.LIGHT, 0, null, state);
                budget = Math.max(budget, c.draws());
            }
            for (var id : pages.pages().keySet()) {
                var p = com.wormzjl.icheme.client.gui.tutorial.GuidePage.place(new com.wormzjl.icheme.client.gui.tutorial.GuidePage.Input(guide,
                        com.wormzjl.icheme.science.tutorial.guide.Progress.NONE, "unit", null).withPage(pages, id), size[0], size[1], SheetFixture.M, tr, "theme");
                var c = new Counting();
                p.draw(c, PanelSkin.LIGHT, 0, null, state);
                // Its picture: the game's draws for the still frame (SceneView: the depth clear, an actor each, dots, flames, liquids).
                var picture = com.wormzjl.icheme.science.tutorial.films.PagePicture.of(java.util.Objects.requireNonNull(p.equipment()).page());
                assertNotNull(picture, id + ": a picture");
                most = Math.max(most, c.draws() + com.wormzjl.icheme.science.tutorial.films.PagePicture.draws(picture));
            }
            System.out.println(size[0] + " by " + size[1] + ": an equipment page with its picture at most " + most + " draw calls, a chapter page " + budget);
            assertTrue(most <= budget, most + " draw calls against the chapter pages' " + budget);
            var map = com.wormzjl.icheme.client.gui.tutorial.GuidePage.place(new com.wormzjl.icheme.client.gui.tutorial.GuidePage.Input(guide,
                    com.wormzjl.icheme.science.tutorial.guide.Progress.NONE, "unit", "unit/map"), size[0], size[1], SheetFixture.M, tr, "theme");
            var c = new Counting();
            map.draw(c, PanelSkin.LIGHT, 0, null, state);
            System.out.println(size[0] + " by " + size[1] + ": the unit map card " + c.draws() + " draw calls");
            assertTrue(c.draws() <= SAMPLE_BUDGET, c.draws() + " draw calls against " + SAMPLE_BUDGET);
        }
    }
    /** A console's trend plot (brief 11): eight lines of 240 points, its grid, numbers, times and cursor are one run of fills and one of texts. */
    @Test
    void aTrendPlotIsTwoDraws() {
        var lines = new java.util.ArrayList<com.wormzjl.icheme.client.gui.control.TrendPlot.Line>();
        for (int l = 0; l < 8; l++) {
            var points = new float[240];
            for (int i = 0; i < 240; i++) points[i] = i % 50 == 7 ? Float.NaN : (float) Math.sin(i / (5.0 + l));
            lines.add(new com.wormzjl.icheme.client.gui.control.TrendPlot.Line(points, 0xFF000000 | l * 0x101010));
        }
        var c = new Counting();
        var box = new Rect(5, 91, 614, 140);
        var plot = com.wormzjl.icheme.client.gui.control.TrendPlot.layout(box, lines, SheetFixture.M);
        plot.draw(c, List.of("2 hours ago", "80 min", "40 min", "now"), 0, plot.hover(300, 130, 0), "1 hour ago", box);
        assertTrue(c.fills > 8 * 240, c.fills + " fills");
        assertTrue(c.draws() <= 2, c.draws() + " draw calls (" + c.fills + " fills)");
    }
}
