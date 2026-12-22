package com.wormzjl.icheme.client.gui.tutorial.cards;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.science.catalyst.Regeneration;
import com.wormzjl.icheme.science.tutorial.cards.PoreLifeData;

import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * The card "pore" (batch 2026-12-11-catalyst-trickle-bed; guide step {@code hydrotreating/wear}): one pore of a catalyst
 * pellet in section, to scale, its mouth at the left, over the recorded hours on stream ({@link PoreLifeData}): coke narrows
 * it evenly, metals narrow its mouth, and the smallest metal carrier stands before it. Beside it, where there is room, the mouth's width against
 * the hours, with the width at which it counts as plugged ({@link Regeneration#PLUG_RATIO}) and the hour it gets there. The
 * second option burns the coke off: the metals stay, and the mouth opens again or, spent, does not.
 */
public final class PoreCard implements Card {
    public static final String NAME = "pore";
    public static final String KEY = "tutorial.icheme.card." + NAME;
    static final int WALL = 0xFF8C99A3, CHANNEL = 0xFF1C262E, COKE = 0xFF8A6A48, METALS = 0xFFB07CC6, CARRIER = 0xFF56B4E9;
    /** The mouth layer's length on the drawing, a share of the pore's: not to scale (its shell is a few percent of the pellet). */
    private static final double MOUTH_LENGTH = .3;

    private final PoreLifeData.Life life = PoreLifeData.load();

    @Override
    public String captionKey() {
        return KEY;
    }

    @Override
    public Control control() {
        return Control.SLIDER;
    }

    @Override
    public String controlKey() {
        return KEY + ".control";
    }

    @Override
    public int steps() {
        return life.rows().size();
    }

    @Override
    public List<String> options() {
        return List.of(KEY + ".service", KEY + ".burn");
    }

    @Override
    public List<String> textKeys() {
        return List.of(KEY + ".hours", KEY + ".mouth", KEY + ".coke", KEY + ".metals", KEY + ".carrier", KEY + ".chart", KEY + ".limit", KEY + ".enters",
                KEY + ".plugged", KEY + ".cleaned", KEY + ".opens", KEY + ".spent");
    }

    /** The row at the slider's {@code control}, after its steps. */
    public PoreLifeData.Row at(double control) {
        return life.rows().get((int) Math.round(stepped(control) * (life.rows().size() - 1)));
    }

    /** The mouth's width shown, m: in service, or after the burn. */
    static double mouth(PoreLifeData.Row row, boolean burnt) {
        return burnt ? row.burntMouth() : row.mouth();
    }

    /** The verdict line's key for {@code row}. */
    static String verdict(PoreLifeData.Row row, boolean burnt) {
        return KEY + (burnt ? row.spent() ? ".spent" : row.plugged() ? ".opens" : ".cleaned" : row.plugged() ? ".plugged" : ".enters");
    }

    static String nanometres(double metres) {
        return String.format(Locale.ROOT, "%.1f", metres * 1e9);
    }

    static String hours(double hours) {
        return String.format(Locale.ROOT, "%,d", Math.round(hours)).replace(',', ' ');
    }

    @Override
    public void draw(Canvas c, Rect area, State state, Skin skin, Function<String, String> tr) {
        var m = c.measure();
        var row = at(state.control());
        boolean burnt = state.option() == 1, closed = burnt ? row.spent() : row.plugged();
        int x0 = area.x() + 4, w = area.w() - 8, top = area.y() + 2;
        String hours = Chain.fill(tr.apply(KEY + ".hours"), hours(row.hours())), mouth = Chain.fill(tr.apply(KEY + ".mouth"), nanometres(mouth(row, burnt)));
        c.text(m.cut(hours, w), x0, top, Palette.TEXT);
        // the mouth's width at the right of the hours where both fit, else under them
        boolean one = m.width(hours) + 10 + m.width(mouth) <= w;
        c.text(m.cut(mouth, w), one ? x0 + w - m.width(mouth) : x0, one ? top : top + 10, closed ? Palette.RED : Palette.WARN);
        top += one ? 12 : 22;
        var verdict = m.wrap(tr.apply(verdict(row, burnt)), w);
        int foot = area.bottom() - 2 - 10 * verdict.size();
        for (int i = 0; i < verdict.size(); i++) c.text(m.cut(verdict.get(i), w), x0, foot + 10 * i, closed ? Palette.RED : Palette.TEXT);
        var names = List.of(tr.apply(KEY + ".coke"), tr.apply(KEY + ".metals"), tr.apply(KEY + ".carrier"));
        var colours = List.of(COKE, METALS, CARRIER);
        foot -= 2 + Bars.legendHeight(c, names, w);
        Bars.legend(c, x0, foot, w, names, colours);
        foot -= 3;
        // the chart beside the pore on a wide card, under it on a narrow one with the height for both; else the pore alone
        int h = foot - top;
        boolean wide = w >= 260, both = wide || h >= 80;
        Rect pore = wide ? new Rect(x0, top, w * 11 / 20, h) : new Rect(x0, top, w, both ? h * 11 / 20 : h);
        c.batch(() -> pore(c, pore, row, burnt));
        if (both) chart(c, wide ? new Rect(pore.right() + 8, top, x0 + w - pore.right() - 8, h) : new Rect(x0, pore.bottom() + 3, w, foot - pore.bottom() - 3), row, burnt, tr);
    }

    /** The pore in section across {@code box}: walls, coke along it, metals in its mouth, the metal carrier before the mouth; all diameters to one scale. */
    private void pore(Canvas c, Rect box, PoreLifeData.Row row, boolean burnt) {
        int wall = Math.clamp(box.h() / 9, 3, 7), channel = box.h() - 2 * wall, cy = box.y() + wall + channel / 2;
        double px = channel / life.pore();
        double r = life.carrier() / 2 * px;
        int mouthX = box.x() + (int) Math.ceil(2 * r) + 7, end = box.right(), deep = mouthX + (int) Math.round(MOUTH_LENGTH * (end - mouthX));
        int y0 = box.y() + wall, y1 = y0 + channel;
        c.fill(mouthX, box.y(), end, y0, WALL);
        c.fill(mouthX, y1, end, y1 + wall, WALL);
        c.fill(mouthX, y0, end, y1, CHANNEL);
        int coke = burnt ? 0 : (int) Math.round((life.pore() - row.core()) / 2 * px);
        if (coke > 0) {
            c.fill(mouthX, y0, end, y0 + coke, COKE);
            c.fill(mouthX, y1 - coke, end, y1, COKE);
        }
        int open = (int) Math.round(mouth(row, burnt) * px), from = y0 + coke, to = y1 - coke, metals = Math.max(0, (to - from - open) / 2);
        // the deposit thins over the mouth layer's last third
        int full = deep - (deep - mouthX) / 3;
        for (int x = mouthX; x < deep; x++) {
            int t = x < full ? metals : metals * (deep - x) / Math.max(1, deep - full);
            if (t <= 0) continue;
            c.fill(x, from, x + 1, from + t, METALS);
            c.fill(x, to - t, x + 1, to, METALS);
        }
        for (int y = (int) Math.floor(cy - r); y <= (int) Math.ceil(cy + r); y++) {
            double dy = y + .5 - cy, half = Math.sqrt(Math.max(0, r * r - dy * dy));
            int a = (int) Math.round(box.x() + 1 + r - half), b = (int) Math.round(box.x() + 1 + r + half);
            if (Math.abs(dy) <= r && b > a) c.fill(a, y, b, y + 1, CARRIER);
        }
    }

    /** The mouth's width against the hours: the recorded curve up to its end, the width it is plugged at, the plug's hour, the slider's place. */
    private void chart(Canvas c, Rect box, PoreLifeData.Row row, boolean burnt, Function<String, String> tr) {
        var m = c.measure();
        var rows = life.rows();
        // its two titles where the box has the height for them and a curve
        boolean titled = box.h() >= 44;
        if (titled) c.text(m.cut(tr.apply(KEY + ".chart"), box.w()), box.x(), box.y(), Palette.MUTED);
        int top = box.y() + (titled ? 11 : 0), bottom = box.bottom() - 1, h = bottom - top, w = box.w() - 1;
        double last = rows.getLast().hours();
        java.util.function.DoubleUnaryOperator y = d -> bottom - 1 - d / life.pore() * (h - 2);
        int limit = (int) Math.round(y.applyAsDouble(life.carrier() / Regeneration.PLUG_RATIO));
        double plug = life.pluggedHours();
        c.batch(() -> {
            c.fill(box.x(), top, box.x() + 1, bottom, Bars.OUTLINE);
            c.fill(box.x(), bottom, box.x() + w, bottom + 1, Bars.OUTLINE);
            for (int x = box.x() + 2; x + 2 <= box.x() + w; x += 5) c.fill(x, limit, x + 2, limit + 1, Palette.RED);
            if (!Double.isNaN(plug)) {
                int at = box.x() + (int) Math.round(plug / last * (w - 2));
                for (int v = top; v + 2 <= bottom; v += 5) c.fill(at, v, at + 1, v + 2, Palette.RED);
            }
            int before = -1;
            for (int x = 0; x <= w - 2; x++) {
                double at = (double) x / (w - 2) * (rows.size() - 1);
                int i = Math.min(rows.size() - 2, (int) at);
                double d = mouth(rows.get(i), burnt) + (at - i) * (mouth(rows.get(i + 1), burnt) - mouth(rows.get(i), burnt));
                int v = Math.clamp((int) Math.round(y.applyAsDouble(d)), top, bottom - 1);
                c.fill(box.x() + x, before < 0 ? v : Math.min(v, before), box.x() + x + 1, (before < 0 ? v : Math.max(v, before)) + 1, METALS);
                before = v;
            }
            int hx = box.x() + (int) Math.round(row.hours() / last * (w - 2)), hy = Math.clamp((int) Math.round(y.applyAsDouble(mouth(row, burnt))), top + 1, bottom - 2);
            c.fill(Math.max(box.x(), hx - 1), hy - 1, Math.min(box.right(), hx + 2), hy + 2, Palette.TEXT);
        });
        String text = tr.apply(KEY + ".limit");
        if (titled && limit - 10 > top && m.width(text) <= w * 2 / 3) c.text(text, box.x() + 4, limit - 10, Palette.RED);
    }
}
