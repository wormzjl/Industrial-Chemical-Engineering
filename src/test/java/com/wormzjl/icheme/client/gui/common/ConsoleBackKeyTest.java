package com.wormzjl.icheme.client.gui.common;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Back to console in the footers of the three screens a console's Open page leads to (batch 2026-12-01-control-system, brief 14,
 * 6.3): the device page, the machine page and a built-in controller's page, at 464x254 and 320x240: inside the screen, clear of
 * every footer key, its text whole.
 */
class ConsoleBackKeyTest {
    static final Measure M = Measure.fixed(6);
    static final String TEXT = "Back to console";

    static void gate(Rect back, List<Rect> keys, int width, int height, String what) {
        assertTrue(back.x() >= 10 && back.right() <= width - 10 && back.bottom() <= height, what + ": inside the screen " + back);
        assertTrue(back.w() >= M.width(TEXT) + 8, what + ": its text whole");
        for (var k : keys) assertFalse(back.x() < k.right() && k.x() < back.right() && back.y() < k.bottom() && k.y() < back.bottom(), what + ": clear of " + k);
    }

    @Test
    void theKeyStandsClearOfEachScreensFooter() {
        for (int[] size : new int[][]{{464, 254}, {320, 240}}) {
            int w = size[0], h = size[1];
            // The device page: Close and the secondary push slot at the left, the four display keys at the right.
            var slots = FluidGuiLayout.footer(w);
            var device = new ArrayList<Rect>();
            for (var s : slots) device.add(new Rect(s.x(), h - 27, s.width(), 18));
            device.add(FluidGuiLayout.copy(w, h, true));
            var back = FluidGuiLayout.back(w, h, slots.get(1).x() + slots.get(1).width() + 6, slots.get(2).x() - 6, M.width(TEXT));
            gate(back, device, w, h, "device page " + w + "x" + h);
            // The machine page: Close, Datasheet and Apply from the left.
            var machine = List.of(new Rect(10, h - 27, 50, 18), new Rect(66, h - 27, 60, 18), new Rect(132, h - 27, 60, 18));
            gate(FluidGuiLayout.back(w, h, 198, w - 10, M.width(TEXT)), machine, w, h, "machine page " + w + "x" + h);
            // A built-in controller's page: Close and Apply share the row.
            // Its page is at most 246 wide; its door, shortened by the row Back takes, ends above the key.
            var page = ControlColumns.backRoom(ControlColumns.layout(w + 8, h + 8, false));
            var hosted = new ArrayList<Rect>(DialogColumns.footer(page.width(), page.height(), 2));
            hosted.addAll(page.areas());
            gate(FluidGuiLayout.back(page.width(), page.height(), page.width() - 10, page.width() - 10, M.width(TEXT)), hosted, page.width(), page.height(),
                    "built-in controller in a " + w + "x" + h + " window");
        }
    }
}
