package com.wormzjl.icheme.client.gui.tutorial.cards;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.Skin;

import java.util.List;
import java.util.function.Function;

/**
 * The card "control_loop" (batch 2026-12-01-control-system, brief 19; guide step {@code control/loop}): a feed line into a
 * drum, a level sensor, a controller and a valve on the outlet. The slider sets the feed (2 to 10 kg/s). In Auto the level loop
 * stands at its steady state: the outlet passes the feed and the level holds its set point, 50 %, the signal lines sensor to
 * controller to valve lit (the balance flow plus the level error over the horizon, {@code InventoryControl.target}, at no
 * error). In Hand the outlet stays at 6 kg/s and the level moves at (feed − 6) × 6 % a second over an 8 s cycle, clamped to
 * 0 and 100 %. Drawn of the kit's fills, as {@link Limit} is.
 */
public final class ControlLoop implements Card {
    public static final String NAME = "control_loop";
    public static final String KEY = "tutorial.icheme.card." + NAME;
    /** The feed at the slider's ends, kg/s; Hand's fixed outlet, kg/s. */
    public static final double LEAST = 2, MOST = 10, HAND_OUTLET = 6;
    /** The level's set point, %; Hand's level change, % a second per kg/s of imbalance; the cycle, s. */
    public static final double SET = 50, RATE = 6, CYCLE = 8;
    private static final int STEEL = 0xFF8A9AA5, LIQUID = 0xFF2F6E9E, FLOW = 0xFF56B4E9;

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
        return KEY + ".feed";
    }

    @Override
    public List<String> options() {
        return List.of(KEY + ".auto", KEY + ".hand");
    }

    @Override
    public List<String> textKeys() {
        return List.of(KEY + ".level", KEY + ".rising", KEY + ".falling", KEY + ".steady");
    }

    /** The feed at slider position {@code control}, kg/s. */
    public static double feed(double control) {
        return LEAST + (MOST - LEAST) * Math.clamp(control, 0, 1);
    }

    /** Whether option {@code option} is Hand. */
    public static boolean hand(int option) {
        return option == 1;
    }

    /** The outlet's flow, kg/s: the feed in Auto, Hand's fixed flow in Hand. */
    public static double outlet(int option, double feed) {
        return hand(option) ? HAND_OUTLET : feed;
    }

    /** The level, %: the set point in Auto; in Hand, the set point moved by the imbalance over the cycle's time, clamped. */
    public static double level(int option, double feed, double phase) {
        if (!hand(option)) return SET;
        double t = phase - CYCLE * Math.floor(phase / CYCLE);
        return Math.clamp(SET + (feed - outlet(option, feed)) * RATE * t, 0, 100);
    }

    /** The word for the level's way in Hand: rising, falling or steady (null in Auto). */
    public static String way(int option, double feed) {
        if (!hand(option)) return null;
        double net = feed - outlet(option, feed);
        return net > 1e-9 ? "rising" : net < -1e-9 ? "falling" : "steady";
    }

    @Override
    public void draw(Canvas c, Rect area, State state, Skin skin, Function<String, String> tr) {
        var m = c.measure();
        int option = state.option();
        double feed = feed(state.control()), out = outlet(option, feed), level = level(option, feed, state.phase());
        boolean auto = !hand(option);
        int signal = auto ? Palette.TEAL : Palette.LINE;
        int x0 = area.x() + 4, w = area.w() - 8, top = area.y() + 14, bottom = area.bottom() - 14;
        // The drum: a quarter of the width, standing between the feed line at its top and the outlet at its foot.
        int dw = Math.max(36, w / 4), dx = x0 + (int) (w * .30), dTop = top + 18;
        int valveX = dx + dw + Math.max(30, (x0 + w - dx - dw) / 2), lineEnd = x0 + w;
        String feedText = state.massFlow().apply(feed), outText = state.massFlow().apply(out);
        String way = way(option, feed);
        String levelText = tr.apply(KEY + ".level") + " " + Math.round(level) + " %" + (way == null ? "" : ", " + tr.apply(KEY + "." + way));
        // Under the outlet: its rate at the line's end, the level under the drum; the level a line lower where the two would meet.
        int ox = Math.min(valveX + 9, lineEnd - m.width(outText));
        int lx = Math.clamp(dx + dw / 2 - m.width(levelText) / 2, x0, Math.max(x0, x0 + w - m.width(levelText)));
        int below = lx + m.width(levelText) + 4 > ox ? 10 : 0;
        int dBottom = Math.max(dTop + 30, bottom - 4 - below);
        int dh = dBottom - dTop;
        int feedY = dTop + 8, outY = dBottom - 8;
        int liquidTop = dBottom - 2 - (int) Math.round((dh - 4) * level / 100);
        int setY = dBottom - 2 - (int) Math.round((dh - 4) * SET / 100);
        // The sensor on the drum's wall, the controller over the valve.
        int ltX = dx + dw + 4, ltY = dTop + dh / 2 - 6, lcX = valveX - 9, lcY = top;
        c.batch(() -> {
            // Feed line in, outlet line out, each a 3 px pipe.
            c.fill(x0, feedY - 1, dx, feedY + 2, FLOW);
            c.fill(dx + dw, outY - 1, lineEnd, outY + 2, FLOW);
            // The drum's shell and its liquid.
            c.fill(dx, dTop, dx + dw, dBottom, STEEL);
            c.fill(dx + 2, dTop + 2, dx + dw - 2, dBottom - 2, 0xFF151C22);
            if (liquidTop < dBottom - 2) c.fill(dx + 2, liquidTop, dx + dw - 2, dBottom - 2, LIQUID);
            // The set point's mark across the drum.
            for (int x = dx + 2; x < dx + dw - 2; x += 4) c.fill(x, setY, Math.min(x + 2, dx + dw - 2), setY + 1, Palette.WARN);
            // The valve: two triangles point to point, drawn as narrowing columns.
            for (int i = 0; i < 6; i++) {
                int half = 6 - i;
                c.fill(valveX - 6 + i, outY - half, valveX - 5 + i, outY + half + 1, STEEL);
                c.fill(valveX + 5 - i, outY - half, valveX + 6 - i, outY + half + 1, STEEL);
            }
            // The signal lines, dashed: sensor to controller, controller down to the valve's stem.
            for (int x = ltX + 18; x < lcX; x += 4) c.fill(x, ltY + 6, Math.min(x + 2, lcX), ltY + 7, signal);
            for (int y = lcY + 12; y < outY - 7; y += 4) c.fill(valveX, y, valveX + 1, Math.min(y + 2, outY - 7), signal);
            for (int y = ltY + 6; y > lcY + 6; y -= 4) c.fill(lcX - 1, Math.max(y - 2, lcY + 6), lcX, y, signal);
            c.fill(lcX - 1, lcY + 6, lcX, lcY + 7, signal);
            // The two instruments' boxes.
            c.fill(ltX, ltY, ltX + 18, ltY + 12, 0xFF151C22);
            c.outline(ltX, ltY, 18, 12, Palette.TEAL);
            c.fill(lcX, lcY, lcX + 18, lcY + 12, 0xFF151C22);
            c.outline(lcX, lcY, 18, 12, auto ? Palette.TEAL : Palette.WARN);
        });
        c.text("LT", ltX + 9 - m.width("LT") / 2, ltY + 2, Palette.TEXT);
        c.text("LC", lcX + 9 - m.width("LC") / 2, lcY + 2, Palette.TEXT);
        // The feed's rate over the drum's top, clear of its shell however wide; the outlet's under the valve.
        c.text(feedText, x0, dTop - 10, Palette.TEXT);
        c.text(outText, ox, dBottom + 1, Palette.TEXT);
        c.text(levelText, lx, Math.min(dBottom + 1 + below, area.bottom() - 10), auto ? Palette.TEXT : Palette.WARN);
    }
}
