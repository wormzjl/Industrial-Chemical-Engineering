package com.wormzjl.icheme.client.gui.common.kit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** The places of the keys in a strip, so that no key cuts its text while the strip has the room. */
public final class KeyStrip {
    /** What a key's frame takes of its width, px. */
    private static final int FRAME = 6;

    private KeyStrip() {
    }

    /** One row of keys of one width in {@code strip}, {@code gap} apart; null where a text of {@code widths} px is wider than its key. */
    public static @Nullable List<Rect> equal(Rect strip, int gap, int... widths) {
        int n = widths.length, w = (strip.w() - gap * (n - 1)) / n;
        if (Arrays.stream(widths).anyMatch(text -> text > w - FRAME)) return null;
        var row = new int[n];
        Arrays.fill(row, w);
        return row(strip, gap, row);
    }

    /** One row of keys each as wide as its text, with the room left shared among them; null where they are wider than {@code strip} together. */
    public static @Nullable List<Rect> byText(Rect strip, int gap, int... widths) {
        int n = widths.length, spare = strip.w() - gap * (n - 1) - FRAME * n - Arrays.stream(widths).sum();
        if (spare < 0) return null;
        var row = new int[n];
        for (int i = 0; i < n; i++) row[i] = widths[i] + FRAME + spare / n + (i < spare % n ? 1 : 0);
        return row(strip, gap, row);
    }

    private static List<Rect> row(Rect strip, int gap, int[] widths) {
        var out = new ArrayList<Rect>();
        int x = strip.x();
        for (int w : widths) {
            out.add(new Rect(x, strip.y(), w, strip.h()));
            x += w + gap;
        }
        return List.copyOf(out);
    }
}
