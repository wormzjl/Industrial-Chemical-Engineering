package com.wormzjl.icheme.client.gui.tutorial.cards;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.Skin;

import java.util.List;
import java.util.function.Function;

/**
 * The card "boundary" (batch 2026-12-25-amine-absorption, CHECK_VALVE_CUT_PLAN.md section 16; guide step {@code boundary/fault}): two units joined by one line with a
 * check valve on it, the left one with a fault. With the switch off both are one network and both stand still; with the valve marked a unit boundary the right one runs on.
 * Each unit is a loop of pipe through a drum and a pump, its flow dots that go round; the boundary a dashed line through the valve.
 */
public final class BoundaryCard implements Card {
    public static final String NAME = "boundary";
    public static final String KEY = "tutorial.icheme.card." + NAME;
    private static final int RUNS = 0xFF56B4E9, STANDS = 0xFF7A8794, DOTS = 6;
    /** Pixels a dot goes in a second. */
    private static final double PACE = 14;

    @Override
    public String captionKey() {
        return KEY;
    }

    @Override
    public Control control() {
        return Control.SWITCH;
    }

    @Override
    public String controlKey() {
        return KEY + ".control";
    }

    @Override
    public List<String> textKeys() {
        return List.of(KEY + ".left", KEY + ".right", KEY + ".runs", KEY + ".stands");
    }

    /** Whether the right unit runs, or with {@code right} false the left one, which holds the fault, with the boundary {@code marked} or not. */
    public static boolean runs(boolean right, boolean marked) {
        return right && marked;
    }

    @Override
    public void draw(Canvas c, Rect area, State state, Skin skin, Function<String, String> tr) {
        boolean marked = state.control() >= .5;
        int x0 = area.x() + 4, w = area.w() - 8, gap = Math.clamp(w / 6, 26, 60), unitW = (w - gap) / 2;
        int top = area.y() + 14, bottom = area.bottom() - 14, middle = (top + bottom) / 2, valve = x0 + unitW + gap / 2;
        c.batch(() -> {
            for (int i = 0; i < 2; i++) unit(c, new Rect(x0 + i * (unitW + gap), top, unitW, bottom - top), i == 1, runs(i == 1, marked), state.phase(), area, tr);
            // The line from the left loop to the right one; it carries nothing while the left unit stands.
            pipe(c, x0 + unitW - INSET, middle, valve, STANDS);
            pipe(c, valve, middle, x0 + unitW + gap + INSET, runs(true, marked) ? RUNS : STANDS);
            if (marked) for (int y = top; y + 3 <= bottom; y += 6) c.fill(valve, y, valve + 1, y + 3, Palette.ACCENT);
            // The check valve: an arrow the way it lets through, and its seat.
            int colour = marked ? Palette.ACCENT : Palette.TEXT;
            for (int i = 0; i < 6; i++) c.fill(valve - 5 + i, middle - 5 + i, valve - 4 + i, middle + 6 - i, colour);
            c.fill(valve + 2, middle - 5, valve + 4, middle + 6, colour);
        });
    }

    /** How far a unit's loop stands inside its frame. */
    private static final int INSET = 12;

    private static void pipe(Canvas c, int from, int y, int to, int colour) {
        c.fill(from, y - 1, to, y + 1, colour);
    }

    private static void unit(Canvas c, Rect frame, boolean right, boolean runs, double phase, Rect area, Function<String, String> tr) {
        var m = c.measure();
        int colour = runs ? RUNS : STANDS;
        c.text(m.cut(tr.apply(KEY + (right ? ".right" : ".left")), frame.w()), frame.x(), area.y() + 3, Palette.TEXT);
        c.text(m.cut(tr.apply(KEY + (runs ? ".runs" : ".stands")), frame.w()), frame.x(), frame.bottom() + 4, runs ? RUNS : Palette.WARN);
        c.fill(frame.x(), frame.y(), frame.right(), frame.bottom(), 0xFF151C22);
        c.outline(frame.x(), frame.y(), frame.w(), frame.h(), colour);
        var loop = new Rect(frame.x() + INSET, frame.y() + INSET, frame.w() - 2 * INSET, frame.h() - 2 * INSET);
        c.outline(loop.x() - 1, loop.y() - 1, loop.w() + 2, loop.h() + 2, colour);
        c.outline(loop.x(), loop.y(), loop.w(), loop.h(), colour);
        // Its flow: dots round the loop, where they were while it stands.
        int round = 2 * (loop.w() + loop.h());
        for (int i = 0; i < DOTS; i++) {
            var at = along(loop, ((runs ? phase * PACE : 0) + i * (double) round / DOTS) % round);
            c.fill(at[0] - 1, at[1] - 1, at[0] + 2, at[1] + 2, Palette.TEXT);
        }
        // A drum on the loop's top, half full, and a pump on its bottom; the left unit's pump holds the fault.
        int cx = loop.x() + loop.w() / 2, drumW = Math.min(26, loop.w() - 10), pumpY = loop.bottom();
        c.fill(cx - drumW / 2, loop.y() - 6, cx + drumW / 2, loop.y() + 8, 0xFF2B3740);
        c.fill(cx - drumW / 2, loop.y() + 1, cx + drumW / 2, loop.y() + 8, 0xFF1F4E6B);
        c.outline(cx - drumW / 2, loop.y() - 6, drumW, 14, colour);
        int pump = right ? 0xFF2B3740 : Palette.RED;
        c.fill(cx - 5, pumpY - 6, cx + 5, pumpY + 5, pump);
        c.outline(cx - 5, pumpY - 6, 10, 11, right ? colour : Palette.RED);
        if (!right) c.text("!", cx - m.width("!") / 2, pumpY - 4, Palette.TEXT);
    }

    /** The point {@code far} pixels round {@code loop} from its top left corner, clockwise. */
    private static int[] along(Rect loop, double far) {
        int d = (int) far;
        if (d < loop.w()) return new int[] {loop.x() + d, loop.y()};
        d -= loop.w();
        if (d < loop.h()) return new int[] {loop.right() - 1, loop.y() + d};
        d -= loop.h();
        if (d < loop.w()) return new int[] {loop.right() - 1 - d, loop.bottom() - 1};
        return new int[] {loop.x(), loop.bottom() - 1 - (d - loop.w())};
    }
}
