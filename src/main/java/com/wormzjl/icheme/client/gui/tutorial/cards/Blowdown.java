package com.wormzjl.icheme.client.gui.tutorial.cards;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.science.fluid.network.BoilerLaws;
import com.wormzjl.icheme.science.tutorial.cards.BlowdownCase;

import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * The card "blowdown" (steam generation batch, WP10; guide step {@code steam/blowdown}): a stepped slider over the boiler's
 * total dissolved solids target, 500 to 5000 mg/kg, and what it gives on a 10 bar drum fed intake water
 * ({@link BlowdownCase}, plan section 1.3): the cycles of concentration, the blowdown as a share of the steam, the heat it
 * carries away, and the process hours until the scale reaches FOULED, each a bar against its largest value on the slider.
 * A higher target saves water and heat and scales the drum sooner.
 */
public final class Blowdown implements Card {
    public static final String NAME = "blowdown";
    public static final String KEY = "tutorial.icheme.card." + NAME;
    /** The slider's positions: every 500 mg/kg from 500 to 5000. */
    public static final int STEPS = 10;
    private static final String[] ROWS = {"cycles", "blowdown", "heat", "fouled"};
    private static final int TRACK = 0xFF2B3740, BAR = 0xFF56B4E9;
    /**
     * The most blowdown the boiler unit draws at its design load, as a share of the steam: {@link BoilerLaws#BLOWDOWN_BOUND}
     * of the capacity, the design load being the capacity over 1.2 (the design excess rule): 0.12. A target whose blowdown
     * passes it gives HIGH_TDS at that load, and the card marks it.
     */
    public static final double MOST_BLOWDOWN = BoilerLaws.BLOWDOWN_BOUND * 1.2;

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
        return STEPS;
    }

    @Override
    public List<String> textKeys() {
        return List.of(KEY + ".target", KEY + ".row.cycles", KEY + ".row.blowdown", KEY + ".row.heat", KEY + ".row.fouled", KEY + ".hours", KEY + ".limit");
    }

    /** The case at the slider's {@code control}, after its steps. */
    public BlowdownCase at(double control) {
        return BlowdownCase.at(stepped(control));
    }

    /** The row values of {@code k}, in the rows' order, and their text. */
    static double[] values(BlowdownCase k) {
        return new double[]{k.cycles(), k.blowdown(), k.heatLost(), k.hoursToFouled()};
    }

    static String text(int row, double value, Function<String, String> tr) {
        return switch (row) {
            case 0 -> String.format(Locale.ROOT, "%.1f", value);
            case 1, 2 -> String.format(Locale.ROOT, "%.1f %%", 100 * value);
            default -> Chain.fill(tr.apply(KEY + ".hours"), Long.toString(Math.round(value)));
        };
    }

    @Override
    public void draw(Canvas c, Rect area, State state, Skin skin, Function<String, String> tr) {
        var m = c.measure();
        var k = at(state.control());
        double[] v = values(k), most = new double[ROWS.length];
        for (double s : new double[]{0, 1}) {
            double[] ends = values(BlowdownCase.at(s));
            for (int i = 0; i < most.length; i++) most[i] = Math.max(most[i], ends[i]);
        }
        int x0 = area.x() + 4, w = area.w() - 8, y = area.y() + 3;
        String target = Chain.fill(tr.apply(KEY + ".target"), Long.toString(Math.round(k.target() * 1e6)));
        int labelW = 0, valueW = 0;
        for (int i = 0; i < ROWS.length; i++) {
            labelW = Math.max(labelW, m.width(tr.apply(KEY + ".row." + ROWS[i])));
            valueW = Math.max(valueW, m.width(text(i, most[i], tr)));
        }
        // Labels beside the bars where they fit in half the width; else each label on its own line over a full-width bar.
        boolean stacked = labelW > w / 2;
        int barX = stacked ? x0 : x0 + labelW + 6, barW = Math.max(10, x0 + w - valueW - 6 - barX);
        var targetLines = m.wrap(target, w);
        int top = y + 10 * targetLines.size() + 4, lines = stacked ? 2 : 1;
        int rowH = Math.clamp((area.bottom() - 2 - top) / ROWS.length, 10 * lines, 18 + 10 * (lines - 1)), bh = Math.max(4, rowH - 6 - 10 * (lines - 1));
        int barOffset = stacked ? 10 : 0;
        boolean over = k.blowdown() > MOST_BLOWDOWN;
        for (int i = 0; i < targetLines.size(); i++) c.text(m.cut(targetLines.get(i), w), x0, y + 10 * i, Palette.WARN);
        c.batch(() -> {
            for (int i = 0; i < ROWS.length; i++) {
                int ry = top + i * rowH + barOffset;
                c.fill(barX, ry, barX + barW, ry + bh, TRACK);
                int filled = (int) Math.round(Math.clamp(v[i] / most[i], 0, 1) * barW);
                if (filled > 0) c.fill(barX, ry, barX + filled, ry + bh, i == 1 && over ? Palette.RED : i == 3 ? Palette.WARN : BAR);
            }
        });
        for (int i = 0; i < ROWS.length; i++) {
            int ry = top + i * rowH, by = ry + barOffset, ty = by + Math.max(0, (bh - 8) / 2);
            String label = tr.apply(KEY + ".row." + ROWS[i]);
            if (stacked) c.text(m.cut(label, w), x0, ry, Palette.TEXT);
            else c.text(m.cut(label, labelW), x0, ty, Palette.TEXT);
            c.text(text(i, v[i], tr), barX + barW + 6, ty, i == 1 && over ? Palette.RED : Palette.TEXT);
        }
        // Where the target asks more blowdown than the valve gives at full load, say so under the rows, else in the target's line.
        if (over) {
            String limit = tr.apply(KEY + ".limit");
            int under = top + ROWS.length * rowH + 2;
            if (under + 8 <= area.bottom() - 2) c.text(m.cut(limit, w), x0, under, Palette.RED);
            else if (targetLines.size() == 1 && m.width(target) + 8 + m.width(limit) <= w) c.text(limit, x0 + w - m.width(limit), y, Palette.RED);
        }
    }
}
