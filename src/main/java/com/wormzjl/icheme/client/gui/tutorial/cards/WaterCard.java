package com.wormzjl.icheme.client.gui.tutorial.cards;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.science.tutorial.cards.BlowdownCase;

import java.util.List;
import java.util.function.Function;

/**
 * The card "water" (steam generation batch, WP10; guide step {@code steam/water}): a pot of intake water and a slider over
 * the share boiled off, up to nine tenths. The steam leaves pure; the hardness and the dissolved salts stay, as dots that
 * crowd into the water left, and the two readings rise as one over the share left: from the intake's 110 mg/kg each
 * ({@link BlowdownCase#FEED_HARDNESS}, {@link BlowdownCase#FEED_SALTS}) to ten times that.
 */
public final class WaterCard implements Card {
    public static final String NAME = "water";
    public static final String KEY = "tutorial.icheme.card." + NAME;
    /** The largest share boiled off, at the slider's end. */
    public static final double MOST = .9;
    private static final int DOTS = 24, WATER = 0xFF1F4E6B, WALL = 0xFF7A8794, SALT = 0xFFEAF1F5, HARD = 0xFFEF9F27, STEAM = 0xFFA9BCC7;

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
    public List<String> textKeys() {
        return List.of(KEY + ".hardness", KEY + ".salts", KEY + ".steam");
    }

    /** The share of the water boiled off at the slider's {@code control}. */
    public static double boiled(double control) {
        return MOST * Math.clamp(control, 0, 1);
    }

    /** A concentration, kg/kg, after {@code boiled} of the water has left as pure steam. */
    public static double concentrated(double feed, double boiled) {
        return feed / (1 - boiled);
    }

    @Override
    public void draw(Canvas c, Rect area, State state, Skin skin, Function<String, String> tr) {
        var m = c.measure();
        double x = boiled(state.control());
        int x0 = area.x() + 4, w = area.w() - 8;
        int potW = Math.min(w / 2, 80), potX = x0, potTop = area.y() + 20, potBottom = area.bottom() - 4;
        int full = potBottom - potTop - 4, level = potBottom - 2 - (int) Math.round(full * (1 - x));
        c.batch(() -> {
            c.fill(potX, potTop, potX + 2, potBottom, WALL);
            c.fill(potX + potW - 2, potTop, potX + potW, potBottom, WALL);
            c.fill(potX, potBottom - 2, potX + potW, potBottom, WALL);
            c.fill(potX + 2, level, potX + potW - 2, potBottom - 2, WATER);
            // The dots stay in the water left: a fixed scatter, squeezed into its height.
            int h = Math.max(1, potBottom - 4 - level);
            for (int i = 0; i < DOTS; i++) {
                int dx = potX + 4 + (int) ((i * 37L % 97) / 97.0 * (potW - 10));
                int dy = level + 1 + (int) ((i * 53L % 89) / 89.0 * (h - 2));
                c.fill(dx, dy, dx + 2, dy + 2, i % 2 == 0 ? HARD : SALT);
            }
            // Steam rising off the surface, drifting with the card's phase.
            if (x > 0)
                for (int i = 0; i < 4; i++) {
                    int sx = potX + 10 + i * (potW - 20) / 3;
                    int rise = (int) ((state.phase() * 12 + i * 5) % Math.max(1, level - area.y() - 4));
                    int sy = level - 4 - rise;
                    if (sy > area.y()) c.fill(sx, sy, sx + 1, sy + 3, STEAM);
                }
        });
        int tx = potX + potW + 8, tw = Math.max(10, x0 + w - tx), ty = potTop + 2;
        String hardness = Chain.fill(tr.apply(KEY + ".hardness"), Long.toString(Math.round(1e6 * concentrated(BlowdownCase.FEED_HARDNESS, x))));
        String salts = Chain.fill(tr.apply(KEY + ".salts"), Long.toString(Math.round(1e6 * concentrated(BlowdownCase.FEED_SALTS, x))));
        String steam = Chain.fill(tr.apply(KEY + ".steam"), Math.round(100 * x) + " %");
        c.text(m.cut(steam, w), x0, area.y() + 3, STEAM);
        // Each reading wraps beside its key where the card is narrow.
        var hardLines = m.wrap(hardness, tw - 8);
        var saltLines = m.wrap(salts, tw - 8);
        int saltY = ty + hardLines.size() * 10 + 4;
        c.fill(tx, ty + 2, tx + 4, ty + 6, HARD);
        for (int i = 0; i < hardLines.size(); i++) c.text(m.cut(hardLines.get(i), tw - 8), tx + 8, ty + i * 10, Palette.TEXT);
        c.fill(tx, saltY + 2, tx + 4, saltY + 6, SALT);
        for (int i = 0; i < saltLines.size(); i++) c.text(m.cut(saltLines.get(i), tw - 8), tx + 8, saltY + i * 10, Palette.TEXT);
    }
}
