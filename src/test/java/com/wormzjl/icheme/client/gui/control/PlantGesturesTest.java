package com.wormzjl.icheme.client.gui.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.flowsheet.SheetView;
import com.wormzjl.icheme.runtime.control.PlantSheet;
import org.junit.jupiter.api.Test;

/**
 * The DCS Flowsheet page's pointer (batch 2026-12-01-control-system, brief 13 step 6): a press and a release in place is a click;
 * a drag on the empty sheet pans; an editor's drag on a tile moves it on the places' grid and gives its place once; the wheel and
 * the keys zoom about the middle and fit; a find brings its point to the middle.
 */
class PlantGesturesTest {
    static PlantGestures gestures() {
        var view = new SheetView();
        view.layout(new Rect(0, 0, 400, 200));
        return new PlantGestures(view);
    }

    @Test
    void aPressReleasedInPlaceIsAClickAndADragPans() {
        var g = gestures();
        g.press(100, 100, null, 0, 0);
        g.drag(101, 101);
        var click = g.release(102, 101);
        assertNotNull(click);
        assertTrue(click.click(), "within the slop: a click");
        double before = g.view().canvasX(0);
        g.press(100, 100, null, 0, 0);
        g.drag(130, 100);
        g.drag(150, 110);
        assertEquals(before + 50, g.view().canvasX(0), 1e-9, "the sheet follows the pointer");
        assertNull(g.release(150, 110), "a pan picks nothing");
        assertNull(g.moving());
    }

    @Test
    void aDraggedTileMovesOnTheGridAndGivesItsPlaceOnce() {
        var g = gestures();
        g.press(50, 50, "V-0001", 28, 14);
        g.drag(80, 70);
        var moving = g.moving();
        assertNotNull(moving);
        assertEquals("V-0001", moving.tile());
        assertEquals(0, moving.x() % PlantSheet.SNAP);
        assertEquals(0, moving.y() % PlantSheet.SNAP);
        double origin = g.view().canvasX(0);
        var release = g.release(80, 70);
        assertNotNull(release);
        assertFalse(release.click());
        assertEquals(PlantGestures.snap(28 + 30), release.px());
        assertEquals(PlantGestures.snap(14 + 20), release.py());
        assertEquals(origin, g.view().canvasX(0), "a move pans nothing");
        assertNull(g.release(80, 70), "given once");
        // Back where it stood: no place to send.
        g.press(50, 50, "V-0001", 28, 14);
        g.drag(60, 50);
        assertNull(g.release(51, 50));
    }

    @Test
    void theKeysZoomAndFitAndAFindCentresItsPoint() {
        var g = gestures();
        double zoom = g.view().zoom();
        g.key("in", null);
        assertEquals(zoom * SheetView.STEP, g.view().zoom(), 1e-9);
        g.key("out", null);
        assertEquals(zoom, g.view().zoom(), 1e-9);
        g.key("fit", new Rect(0, 0, 1600, 400));
        assertTrue(g.view().zoom() < 1, "a large plant fits below zoom 1");
        g.centre(800, 200);
        assertEquals(200, g.view().canvasX(800), 1e-6);
        assertEquals(100, g.view().canvasY(200), 1e-6);
    }

    /** With the panel over the canvas's right 180 px, fit and a find work in the 220 px it leaves; the canvas stays whole. */
    @Test
    void thePanelsCoverIsLeftOutOfFitAndCentre() {
        var g = gestures();
        g.cover(180);
        assertEquals(new Rect(0, 0, 220, 200), g.room());
        g.fit(new Rect(0, 0, 1000, 100));
        assertTrue(g.view().canvasX(1000) <= 220, "the plant's right end clear of the panel: " + g.view().canvasX(1000));
        assertEquals(new Rect(0, 0, 400, 200), g.view().box(), "the view keeps the whole canvas");
        g.centre(500, 50);
        assertEquals(110, g.view().canvasX(500), 1e-6);
    }

    /** Fit leaves the find entry's box clear where the fitted sheet would reach under it; a sheet that does not keeps its fit. */
    @Test
    void fitLeavesTheFindEntryClear() {
        var g = gestures();
        var entry = new Rect(270, 5, 120, 15);
        g.entry(entry);
        g.fit(new Rect(0, 0, 400, 200));
        assertTrue(g.view().canvasY(0) >= entry.bottom(), "the sheet's top below the entry: " + g.view().canvasY(0));
        assertTrue(g.view().canvasY(200) <= 200, "and its bottom inside the canvas: " + g.view().canvasY(200));
        assertEquals(new Rect(0, 0, 400, 200), g.view().box(), "the view keeps the whole canvas");
        // A narrow sheet fitted in the middle never reaches the entry: its fit is the plain one.
        g.fit(new Rect(0, 0, 100, 400));
        assertTrue(g.view().canvasX(100) < entry.x() && g.view().canvasY(0) < entry.bottom(), "unchanged: " + g.view().canvasY(0));
    }
}
