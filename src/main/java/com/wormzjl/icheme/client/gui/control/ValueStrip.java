package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.flowsheet.SimulatorFrame;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A DCS console's values (batch 2026-12-04-test-world-pump-control, brief B; owner's pick A, 2026-12-06): the readings the
 * console records, as readouts in a strip, no Minecraft class, so the screen, a display wall and the render tool draw the same.
 * On the console's Flowsheet page the strip stands at the glass's left under the zoom keys, {@link #WIDTH} px wide, one readout a
 * {@link #SLOT} px slot (its tag and value over its span's bar), and gives way while it would leave the sheet under {@link #ROOM}
 * px; on a wall it stands at the right, a third of the wall and at most {@link #WALL} px wide, each readout as large as its share
 * of the height allows (the old wall layout A's readouts, {@code WallPainter} at {@code 8efd36f9f}).
 */
public final class ValueStrip {
    private ValueStrip() {}

    /** The console's strip width, its readout slot's height and the room between slots, px. */
    public static final int WIDTH = 120, SLOT = 22, GAP = 2;
    /** The least sheet width the strip leaves beside it on the console, px. */
    public static final int ROOM = 150;
    /** The wall's strip's greatest width, canvas px. */
    public static final int WALL = 158;
    /** A readout's height from which it shows its name and its value at 3×; at 2× without the name; the tag and value over the bar. */
    public static final int FULL = 60, MEDIUM = 38, SMALL = 22;
    /** A readout's least height for one line, and for its tag over its value. */
    static final int LINE_READOUT = 11, TWO_LINES = 22;
    /** A readout's bar's height, px. */
    public static final int BAR = 5;
    private static final int TRACK = 0xFF2C3A43;

    /**
     * A reading as a readout: its {@code key} (the reading's instance, its bubble's key), {@code tag} (its ID, or the gone word),
     * {@code mode} (its alarm's word while in alarm, else empty), {@code name}, {@code value} and {@code unit} in the client's units,
     * its span's {@code fraction} (NaN: no span, no bar) and {@code tone} (0 good, 1 no signal, 2 alarm not acknowledged, 3 alarm
     * acknowledged).
     */
    public record Readout(String key, String tag, String mode, String name, String value, String unit, double fraction, int tone) {
        public Readout {
            Objects.requireNonNull(key);
            Objects.requireNonNull(tag);
            Objects.requireNonNull(mode);
            Objects.requireNonNull(name);
            Objects.requireNonNull(value);
            Objects.requireNonNull(unit);
        }

        /** This readout with an alarm not acknowledged drawn as acknowledged (a wall's blink). */
        public Readout acknowledged() {
            return tone == 2 ? new Readout(key, tag, mode, name, value, unit, fraction, 3) : this;
        }
    }

    /** A drawn readout's rectangle and its reading's key; the "and n more" line has an empty key. */
    public record Slot(Rect rect, String key) {}

    // ---- The console ----

    /** Whether the console's strip shows on the canvas {@code box} with {@code cover} px under the panel and {@code readouts} chosen. */
    public static boolean shows(Rect box, int cover, int readouts) {
        return readouts > 0 && box.w() - cover - WIDTH - 4 >= ROOM;
    }

    /** The canvas px the console's strip takes at the canvas's left: the sheet's fit and centre work in the rest. */
    public static int inset() {
        return WIDTH + 4;
    }

    /** The console's strip on the canvas {@code box}: at its left under the zoom keys' tray, down to its bottom. */
    public static Rect console(Rect box) {
        var tray = SimulatorFrame.zoomTray(box);
        int top = tray.bottom() + 3;
        return new Rect(box.x() + 2, top, WIDTH, Math.max(0, box.bottom() - 3 - top));
    }

    /**
     * The console's slots in {@code strip} for {@code readouts} readings, in order, {@link #SLOT} px each, {@link #GAP} apart; where
     * they do not all fit, the last slot that fits holds the line "and n more" (an empty key).
     */
    public static List<Slot> slots(Rect strip, List<Readout> readouts) {
        int fit = Math.max(0, (strip.h() + GAP) / (SLOT + GAP));
        int n = readouts.size() <= fit ? readouts.size() : Math.max(0, fit - 1);
        var out = new ArrayList<Slot>();
        for (int i = 0; i < n; i++) out.add(new Slot(new Rect(strip.x(), strip.y() + i * (SLOT + GAP), strip.w(), SLOT), readouts.get(i).key()));
        if (n < readouts.size() && fit > 0) out.add(new Slot(new Rect(strip.x(), strip.y() + n * (SLOT + GAP), strip.w(), SLOT), ""));
        return out;
    }

    /** Draws the console's strip in {@code strip}; returns its slots. */
    public static List<Slot> drawConsole(Canvas c, Rect strip, List<Readout> readouts, HeatControlColumn.Texts t) {
        var slots = slots(strip, readouts);
        var m = c.measure();
        for (int i = 0; i < slots.size(); i++) {
            var r = slots.get(i).rect();
            if (slots.get(i).key().isEmpty()) {
                c.fill(r.x(), r.y(), r.right(), r.bottom(), Palette.PANEL);
                c.outline(r.x(), r.y(), r.w(), r.h(), Palette.LINE);
                String more = t.get("control.flowsheet.values.more", readouts.size() - i);
                c.text(m.cut(more, r.w() - 8), r.x() + 4, r.y() + (r.h() - m.height()) / 2, Palette.MUTED);
            } else readout(c, r, readouts.get(i));
        }
        return slots;
    }

    /** The slot at screen point ({@code x}, {@code y}); null for none. */
    public static Slot at(List<Slot> slots, double x, double y) {
        for (var s : slots) if (s.rect().contains(x, y)) return s;
        return null;
    }

    // ---- The wall ----

    /** The wall's strip's width on a canvas {@code w} px wide: a third of it, at most {@link #WALL}. */
    public static int wallWidth(int w) {
        return Math.min(WALL, w / 3);
    }

    /**
     * The wall's readouts in {@code strip}, of equal height with 2 px between them: as many as hold one line each (two where the
     * strip is too narrow for a tag and its value on one line), in order; returns their slots.
     */
    public static List<Slot> drawWall(Canvas c, Rect strip, List<Readout> readouts) {
        int least = LINE_READOUT;
        for (var r : readouts) if (!oneLine(c.measure(), r, strip.w() - 8)) least = TWO_LINES;
        int n = Math.min(readouts.size(), Math.max(0, (strip.h() + 2) / (least + 2)));
        var out = new ArrayList<Slot>();
        if (n == 0) return out;
        int each = (strip.h() - 2 * (n - 1)) / n;
        for (int i = 0; i < n; i++) {
            var r = new Rect(strip.x(), strip.y() + i * (each + 2), strip.w(), each);
            readout(c, r, readouts.get(i));
            out.add(new Slot(r, readouts.get(i).key()));
        }
        return out;
    }

    // ---- A readout ----

    /** Whether {@code r}'s tag and value stand on one line {@code w} px wide. */
    static boolean oneLine(Measure m, Readout r, int w) {
        return m.width(r.tag()) + 4 + m.width(r.value() + unit(r)) <= w;
    }

    private static String unit(Readout r) {
        return r.unit().isEmpty() ? "" : " " + r.unit();
    }

    /**
     * One readout in {@code r}, in the fullest form its height holds: the tag and the mode word, the name, the value at 3× with its
     * unit at 1×, a bar where its instrument has a span (from {@link #FULL} px); without the name, the value at 2× (from
     * {@link #MEDIUM} px); the tag and the value on one line over the bar (from {@link #SMALL} px), or the tag over the value where
     * one line is too narrow; one line.
     */
    static void readout(Canvas c, Rect r, Readout readout) {
        var m = c.measure();
        int frame = readout.tone() == 2 ? Palette.RED : readout.tone() == 3 ? 0xFF8A4A48 : Palette.LINE;
        c.fill(r.x(), r.y(), r.right(), r.bottom(), Palette.PANEL);
        c.outline(r.x(), r.y(), r.w(), r.h(), frame);
        int x = r.x() + 4, w = Math.max(0, r.w() - 8), fh = m.height();
        int valueColour = readout.tone() >= 2 ? 0xFFFF8A80 : readout.tone() == 1 ? Palette.MUTED : Palette.ACCENT;
        int modeColour = readout.tone() >= 2 ? Palette.RED : Palette.TEAL;
        boolean bar = !Double.isNaN(readout.fraction());
        String unit = unit(readout);
        if (r.h() >= MEDIUM) {
            int y = r.y() + 3;
            head(c, x, y, w, readout, modeColour);
            y += Measure.LINE;
            if (r.h() >= FULL) {
                c.text(m.cut(readout.name(), w), x, y, Palette.MUTED);
                y += Measure.LINE;
            }
            int unitW = m.width(unit);
            float scale = r.h() >= FULL ? 3 : 2;
            while (scale > 1 && m.width(readout.value()) * scale + unitW > w) scale--;
            String value = m.cut(readout.value(), (int) ((w - (scale > 1 ? unitW : 0)) / scale));
            c.text(value, x, y, scale, valueColour);
            int vx = x + (int) Math.ceil(m.width(value) * scale);
            if (!unit.isEmpty() && vx + unitW <= x + w) c.text(unit, vx, y + (int) (fh * scale) - fh, Palette.MUTED);
            if (bar) bar(c, new Rect(x, r.bottom() - 3 - BAR, w, BAR), readout.fraction());
        } else if (!oneLine(m, readout, w) && r.h() >= TWO_LINES) {
            // The tag over the value, each whole where the box is too narrow for both on one line.
            int y = r.y() + 2;
            String value = readout.value() + unit;
            c.text(m.cut(readout.tag(), w), x, y, Palette.TEXT);
            int vw = Math.min(m.width(value), w);
            c.text(m.cut(value, vw), x + w - vw, y + Measure.LINE, valueColour);
            if (bar && r.h() >= TWO_LINES + BAR + 2) bar(c, new Rect(x, r.bottom() - 3 - BAR, w, BAR), readout.fraction());
        } else {
            int y = r.y() + (r.h() >= SMALL ? 3 : Math.max(1, (r.h() - fh) / 2));
            String value = readout.value() + unit;
            int vw = Math.min(m.width(value), w * 2 / 3);
            c.text(m.cut(readout.tag(), Math.max(0, w - vw - 4)), x, y, Palette.TEXT);
            c.text(m.cut(value, vw), x + w - vw, y, valueColour);
            if (bar && r.h() >= SMALL) bar(c, new Rect(x, r.bottom() - 3 - BAR, w, BAR), readout.fraction());
        }
    }

    /** The tag whole, and the mode word at the right where it fits whole beside it. */
    private static void head(Canvas c, int x, int y, int w, Readout readout, int modeColour) {
        var m = c.measure();
        int mw = readout.mode().isEmpty() || m.width(readout.tag()) + 4 + m.width(readout.mode()) > w ? 0 : m.width(readout.mode());
        c.text(m.cut(readout.tag(), w), x, y, Palette.TEXT);
        if (mw > 0) c.text(readout.mode(), x + w - mw, y, modeColour);
    }

    /** The span's bar: its track, filled to the value, a mark at the value. */
    private static void bar(Canvas c, Rect r, double fraction) {
        if (r.w() < 4) return;
        double f = Math.clamp(fraction, 0, 1);
        int at = r.x() + (int) Math.round(f * (r.w() - 2));
        c.fill(r.x(), r.y(), r.right(), r.bottom(), TRACK);
        c.fill(r.x(), r.y() + 1, at, r.bottom() - 1, Palette.TEAL_FILL);
        c.fill(at, r.y(), at + 2, r.bottom(), Palette.TEXT);
    }
}
