package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.client.gui.common.CalculatorColumn;
import com.wormzjl.icheme.client.gui.common.FluidGuiLayout;
import com.wormzjl.icheme.client.gui.common.TourAnchors;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.science.tutorial.guide.Guide;
import com.wormzjl.icheme.science.tutorial.guide.GuideFile;
import com.wormzjl.icheme.science.tutorial.guide.Tour;
import com.wormzjl.icheme.science.tutorial.guide.TourFile;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The simulator's help tours (batch 2026-11-12-tutorial-system, P4b): each of the five tabs has its tour; every stop's anchor
 * stands on its tab at every frame size, on the bundled small crude unit with and without a run, resolved as the screen
 * resolves it (a frame key or named area, else a door row's widget); the ? key stands beside the theme key on the title row
 * and covers no other key; the steps the screen reports are the guide's reading steps.
 */
class SimulatorTourTest {
    static final int[][] SIZES = {{464, 254}, {624, 344}, {790, 524}, {944, 524}, {1280, 720}};

    /** The anchors the screen resolves on {@code tab}: the frame's, then the door's rows placed as the door places them. */
    static Map<String, Rect> anchors(SheetContext x, SimulatorFrame frame, SimulatorFrame.Tab tab, int w) {
        var out = new HashMap<>(SimulatorTour.frame(frame, tab, w, SimulatorPage.frameKeys(x, tab, frame, x.host(), x.editor())));
        List<? extends Column.Row> rows = switch (tab) {
            case RESULTS -> ResultsPage.rows(x, new ResultsPage.State());
            case SIZING -> SizingPage.rows(x, new SizingPage.State());
            case METALLURGY -> MaterialsPage.rows(x, new MaterialsPage.State());
            case BASIS -> BasisPage.rows(x);
            case FLOWSHEET -> List.of();
        };
        if (!rows.isEmpty())
            SimulatorTour.door(Column.place(rows, 10, SimulatorFrame.DOOR_TOP, SimulatorTour.door(tab) - 10, SheetFixture.M, Column.Metrics.COMPACT)).forEach(out::putIfAbsent);
        return out;
    }

    static List<SheetContext> contexts() {
        var texts = new SheetFixture.Texts();
        var sheet = SheetFixture.example(SimulatorTour.EXAMPLE);
        var editor = SheetFixture.editor(sheet);
        var none = new SheetContext(editor, SheetState.of(editor.sheet(), null), SheetUnits.DEFAULT, texts, texts.measure, SheetFixture.FLUIDS, SimulatorHost.NONE, List.of());
        var ran = new SheetContext(editor, SheetState.of(editor.sheet(), new SimulatorHost.Finished(editor.sheet(), com.wormzjl.icheme.science.flowsheet.FlowsheetRun.none(), 1)),
                SheetUnits.DEFAULT, texts, texts.measure, SheetFixture.FLUIDS, SimulatorHost.NONE, List.of());
        return List.of(none, ran);
    }

    @Test
    void everyStopStandsOnItsTabAtEveryFrameSize() {
        var tours = TourFile.load();
        for (var tab : SimulatorFrame.Tab.values()) {
            var tour = tours.get(SimulatorTour.page(tab));
            assertNotNull(tour, tab + " has its tour");
            for (var size : SIZES)
                for (var x : contexts()) {
                    var frame = new SimulatorFrame(size[0], size[1]);
                    var anchors = anchors(x, frame, tab, size[0]);
                    for (var stop : tour.stops()) {
                        var r = anchors.get(stop.anchor());
                        assertNotNull(r, size[0] + " by " + size[1] + ", " + tab + ": " + stop.anchor());
                        assertTrue(r.w() > 0 && r.h() > 0 && r.x() >= 0 && r.y() >= 0 && r.right() <= size[0] && r.bottom() <= size[1], tab + ": " + stop.anchor() + " on the panel: " + r);
                    }
                }
        }
    }

    @Test
    void editorToursPointAtTheControlsTheirEditorsPlace() {
        var tours = TourFile.load();
        for (var x : contexts()) {
            var feed = x.editor().sheet().streams().stream().filter(StreamDoors::isFeed).findFirst().orElseThrow();
            var column = x.editor().sheet().units().stream().filter(unit -> unit.type().equals("column")).findFirst().orElseThrow();
            var pump = x.editor().sheet().units().stream().filter(unit -> unit.type().equals("pump")).findFirst().orElseThrow();
            var wired = x.editor().sheet().streams().stream().filter(stream -> stream.from() != null && stream.to() != null).findFirst().orElseThrow();
            var product = x.editor().sheet().streams().stream().filter(stream -> stream.from() != null && stream.to() == null).findFirst().orElseThrow();
            assertEditorAnchors(UnitDoors.door(x, pump.id(), new Door.View()), SimulatorTour.UNIT_PAGE, tours);
            assertEditorAnchors(StreamDoors.door(x, wired.id(), new Door.View()), SimulatorTour.STREAM_PAGE, tours);
            assertEditorAnchors(StreamDoors.door(x, product.id(), new Door.View()), SimulatorTour.STREAM_PAGE, tours);
            var view = new Door.View();
            for (int tab = 0; tab < 3; tab++) {
                view.tab = tab;
                assertEditorAnchors(StreamDoors.door(x, feed.id(), view), SimulatorTour.feedPage(tab), tours);
            }
            for (var page : CalculatorColumn.Page.values()) {
                view.tab = page.ordinal();
                assertEditorAnchors(ColumnDoors.door(x, column.id(), view), SimulatorTour.columnPage(view.tab), tours);
            }
        }
    }

    /** The reactor designer's five pages (batch 2026-12-11-catalyst-trickle-bed): each its own tour, for an editor and a reader, on a run with its life. */
    @Test
    void theReactorDesignersPagesHaveTheirOwnTours() {
        var tours = TourFile.load();
        assertEquals(SimulatorTour.UNIT_PAGE, SimulatorTour.unitPage("pump", 0));
        for (var x : TrickleBedDoorTest.ranAndReader())
            for (var page : TrickleBedDoor.Page.values()) {
                var view = new Door.View();
                view.tab = page.ordinal();
                String name = SimulatorTour.unitPage(com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit.TYPE, view.tab);
                assertEquals(SimulatorTour.reactorPage(view.tab), name);
                assertEditorAnchors(UnitDoors.door(x, "R", view), name, tours, key -> x.t().get(key));
            }
        assertEquals("hydrotreating/simulate", tours.get(SimulatorTour.reactorPage(0)).show(), "the Reactor page's last stop shows the guide's step");
        for (int tab = 0; tab < 5; tab++) {
            var show = tours.get(SimulatorTour.reactorPage(tab)).show();
            if (show != null) assertNotNull(GuideFile.load().step(show), show);
        }
    }

    private static void assertEditorAnchors(Door door, String page, Map<String, Tour> tours) {
        assertEditorAnchors(door, page, tours, key -> key);
    }

    private static void assertEditorAnchors(Door door, String page, Map<String, Tour> tours, java.util.function.Function<String, String> line) {
        var tour = tours.get(page);
        assertNotNull(tour, page);
        for (var size : SIZES) {
            int width = FluidGuiLayout.imageWidth(size[0]), height = FluidGuiLayout.imageHeight(size[1]);
            var frame = SimulatorTour.editorFrame(door, width, height, SheetFixture.M);
            var areas = DoorFrame.areas(door, width, height);
            var rows = DoorFrame.columns(door, width);
            var columns = new ArrayList<Column>();
            for (int i = 0; i < rows.size(); i++) {
                var area = areas.get(i);
                columns.add(Column.place(rows.get(i), area.x(), area.y(), area.w(), SheetFixture.M, Column.Metrics.COMPACT));
            }
            for (var stop : tour.stops()) {
                var anchor = stop.anchor();
                var rect = frame.get(anchor);
                if (rect == null) rect = TourAnchors.find(anchor, columns, line);
                assertNotNull(rect, page + ": " + anchor + " at width " + width);
                assertTrue(rect.w() > 0 && rect.h() > 0, page + ": " + anchor);
            }
            assertFalse(SimulatorTour.editorHelp(width).overlaps(CalculatorColumn.theme(width)));
            assertFalse(SimulatorTour.editorHelp(width).overlaps(frame.get("title")));
        }
    }

    @Test
    void theHelpKeyStandsBesideTheThemeKeyAndCoversNoOtherKey() {
        for (var size : SIZES) {
            var frame = new SimulatorFrame(size[0], size[1]);
            var help = frame.help();
            assertFalse(help.overlaps(frame.theme()), size[0] + ": ? and theme apart");
            assertEquals(frame.theme().y(), help.y(), "on the title row");
            assertTrue(help.right() <= frame.theme().x(), "left of the theme key");
            for (var tab : SimulatorFrame.Tab.values())
                for (var slot : SimulatorPage.frameKeys(contexts().getFirst(), tab, frame, SimulatorHost.NONE, contexts().getFirst().editor()))
                    assertFalse(help.overlaps(slot.rect()), size[0] + ", " + tab + ": ? over " + slot.button().key());
        }
    }

    @Test
    void theStepsTheScreenReportsAreTheGuidesReadingSteps() {
        var guide = GuideFile.load();
        for (var id : List.of(SimulatorTour.SHEET_STEP, SimulatorTour.OPEN_STEP, SimulatorTour.SIZE_STEP)) {
            var step = guide.step(id);
            assertNotNull(step, id);
            assertEquals(Guide.Check.CLIENT, step.check(), id + ": the client reports it");
        }
        assertEquals(SimulatorTour.SHOWN_STEP, TourFile.load().get(SimulatorTour.page(SimulatorFrame.Tab.FLOWSHEET)).show(), "the sheet tour's last stop shows chapter 4's card");
        assertInstanceOf(Guide.Card.class, guide.step(SimulatorTour.SHOWN_STEP).media());
        assertNotNull(SheetFixture.example(SimulatorTour.EXAMPLE), "the example the open step names is bundled");
    }
}
