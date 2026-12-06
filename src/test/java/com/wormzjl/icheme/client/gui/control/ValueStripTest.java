package com.wormzjl.icheme.client.gui.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.client.gui.common.DcsColumns;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.flowsheet.SheetView;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;

/**
 * A DCS console's values (batch 2026-12-04-test-world-pump-control, brief B): where the strip shows on the Flowsheet page, its
 * slots and their press, its texts whole, the room it leaves the sheet's fit.
 */
class ValueStripTest {
    /** The English line of "and n more", as the game fills it; other keys as written. */
    static final HeatControlColumn.Texts T = (key, args) -> key.equals("control.flowsheet.values.more") ? "and " + args[0] + " more" : key;

    static ValueStrip.Readout readout(String tag, String value, String unit) {
        return new ValueStrip.Readout(tag, tag, "", "", value, unit, Double.NaN, 0);
    }

    static List<ValueStrip.Readout> readouts(int n) {
        var out = new ArrayList<ValueStrip.Readout>();
        for (int i = 0; i < n; i++) out.add(readout(String.format("FT-%04d", i + 1), "1108", "kg/min"));
        return out;
    }

    /** The canvas of the Flowsheet page's glass in a window {@code w} by {@code h}, as the screen lays it. */
    static Rect canvas(int w, int h) {
        return PlantGlass.sheet(DcsColumns.frame(w + 8, h + 8));
    }

    @Test
    void theStripShowsWhereTheSheetKeepsItsRoomAndGivesWayToANarrowPanel() {
        for (var size : new int[][]{{464, 254}, {320, 240}}) {
            var box = canvas(size[0], size[1]);
            assertTrue(ValueStrip.shows(box, 0, 1), "nothing picked at " + size[0] + " by " + size[1]);
            assertFalse(ValueStrip.shows(box, 0, 0), "no recorded reading: no strip");
            assertFalse(ValueStrip.shows(box, PlantGlass.cover(box), 1), "a pick's panel at " + size[0] + " by " + size[1]);
        }
        var wide = canvas(944, 524);
        assertTrue(ValueStrip.shows(wide, PlantGlass.cover(wide), 8), "beside the panel of a wide window");
    }

    @Test
    void theSlotsStandInTheStripAndTheLastSaysHowManyMoreWhereTheyDoNotAllFit() {
        var box = canvas(320, 240);
        var strip = ValueStrip.console(box);
        assertTrue(strip.inside(box) && strip.y() >= com.wormzjl.icheme.client.gui.flowsheet.SimulatorFrame.zoomTray(box).bottom());
        int fit = (strip.h() + ValueStrip.GAP) / (ValueStrip.SLOT + ValueStrip.GAP);
        assertTrue(fit >= 3 && fit < 8, "the smallest window holds some, not all eight: " + fit);
        var slots = ValueStrip.slots(strip, readouts(8));
        assertEquals(fit, slots.size());
        assertEquals("", slots.getLast().key(), "the last slot holds the line and n more");
        assertEquals("FT-0001", slots.getFirst().key());
        for (var s : slots) assertTrue(s.rect().inside(strip));
        var all = ValueStrip.slots(strip, readouts(2));
        assertEquals(List.of("FT-0001", "FT-0002"), all.stream().map(ValueStrip.Slot::key).toList());
        var first = all.getFirst().rect();
        assertEquals("FT-0001", Objects.requireNonNull(ValueStrip.at(all, first.x() + 2, first.y() + 2)).key());
        assertNull(ValueStrip.at(all, first.x() + 2, strip.bottom() - 1), "below the last slot");
    }

    @Test
    void aConsoleReadoutShowsItsTagAndValueWholeAndTheMoreLineInItsSlot() {
        var c = new WallPainterTest.Recording();
        var box = canvas(320, 240);
        var strip = ValueStrip.console(box);
        var list = new ArrayList<ValueStrip.Readout>();
        list.add(readout("LT-0107", "1108", "kg/min"));
        list.add(new ValueStrip.Readout("t", "TT-0102", "control.alarm.level_high", "", "352.0", "°C", .5, 2));
        list.addAll(readouts(6));
        var slots = ValueStrip.drawConsole(c, strip, list, T);
        var texts = c.free.stream().map(WallPainterTest.Recording.Drawn::text).filter(Objects::nonNull).toList();
        assertTrue(texts.containsAll(List.of("LT-0107", "1108 kg/min", "TT-0102", "352.0 °C")), texts.toString());
        assertTrue(texts.contains("and " + (list.size() - slots.size() + 1) + " more"), texts.toString());
        for (var d : c.free)
            if (d.text() != null) assertTrue(d.x0() >= strip.x() && d.x1() <= strip.right() && d.y1() <= strip.bottom(), d.text());
    }

    @Test
    void fitAndCentreWorkRightOfTheValues() {
        var view = new SheetView();
        var box = new Rect(10, 20, 400, 200);
        view.layout(box);
        var gestures = new PlantGestures(view);
        gestures.inset(ValueStrip.inset());
        assertEquals(new Rect(10 + ValueStrip.inset(), 20, 400 - ValueStrip.inset(), 200), gestures.room());
        var sheet = new Rect(0, 0, 600, 300);
        gestures.fit(sheet);
        assertTrue(view.canvasX(sheet.x()) >= box.x() + ValueStrip.inset(), "the fitted sheet starts right of the values");
        assertTrue(view.canvasX(sheet.right()) <= box.right());
        gestures.centre(100, 50);
        var room = gestures.room();
        assertEquals(room.x() + room.w() / 2.0, view.canvasX(100), 1e-9);
        gestures.inset(0);
        assertEquals(box, gestures.room(), "no values: the whole canvas");
    }
}
