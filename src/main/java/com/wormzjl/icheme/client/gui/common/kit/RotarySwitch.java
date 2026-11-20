package com.wormzjl.icheme.client.gui.common.kit;

/** The panel-mounted 90-degree selector, shared by the game and software renders. */
public final class RotarySwitch {
    public static final int WIDTH = 100;
    public static final int HEIGHT = 36;
    public static final int COMPACT_HEIGHT = 28;
    private static final int MIN_WIDTH = 80;

    /** The visible position and whether an operator command awaits the engine. */
    public record State(boolean on, boolean waiting) {
    }

    private RotarySwitch() {
    }

    /**
     * Draws in a slot at least 80 by {@link #COMPACT_HEIGHT} pixels. The amber pilot distinguishes a pending command.
     * The legends use the panel's ink and fit the room beside the collar.
     */
    public static void draw(Canvas c, Skin skin, Rect slot, State position, String off, String on, boolean hover) {
        if (slot.w() < MIN_WIDTH || slot.h() < COMPACT_HEIGHT) throw new IllegalArgumentException("Slot too small for rotary switch");
        int x = slot.x() + slot.w() / 2;
        int y = slot.y() + Math.min(slot.h() / 2, slot.h() - 15);
        int tick = (skin.tone(Palette.MUTED) & 0x00FFFFFF) | 0xD3000000;
        c.batch(() -> {
            disc(c, x, y + 1, 13, 0xC02B2D2B, 0xC0131615);
            disc(c, x, y, 13, 0xFF727875, 0xFF444A49);
            disc(c, x, y, 12, hover ? 0xFFEBECE8 : 0xFFC5C9C4, hover ? 0xFFA8ADA9 : 0xFF828885);
            disc(c, x, y, 10, 0xFF212623, 0xFF303735);
            disc(c, x, y, 9, 0xFF363C38, 0xFF191E1D);
            handle(c, x, y, position.on() ? 1 : -1);
            disc(c, x + 24, y + 8, 3, 0xFF73736B, 0xFF30352E);
            disc(c, x + 24, y + 8, 2, position.waiting() ? 0xFFF6D78B : 0xFF4C4331,
                    position.waiting() ? 0xFFBE8533 : 0xFF27251B);
            c.fill(x - 12, y - 12, x - 10, y - 11, tick);
            c.fill(x + 11, y - 12, x + 13, y - 11, tick);
        });
        legend(c, skin, off, x - 18, y - 8, x - 20 - slot.x(), true);
        legend(c, skin, on, x + 16, y - 8, slot.right() - x - 18, false);
    }

    private static void legend(Canvas c, Skin skin, String text, int edge, int y, int available, boolean rightAligned) {
        int width = c.measure().width(text);
        if (width <= available) {
            skin.text(c, text, rightAligned ? edge - width : edge, y, Palette.TEXT);
        } else {
            float scale = (float) available / width;
            float top = y + (1 - scale) * c.measure().height() / 2;
            c.text(text, rightAligned ? edge - available : edge, top, scale, skin.tone(Palette.TEXT));
        }
    }

    private static void disc(Canvas c, int x, int y, int radius, int top, int bottom) {
        for (int row = -radius; row <= radius; row++) {
            int half = (int) Math.sqrt(radius * radius - row * row);
            int color = shade(top, bottom, (row + radius) / (2.0 * radius));
            c.fill(x - half, y + row, x + half + 1, y + row + 1, color);
        }
    }

    /** Molded handle with a white registration line on its tip. */
    private static void handle(Canvas c, int x, int y, int direction) {
        double diagonal = Math.sqrt(.5);
        for (int row = -11; row <= 11; row++) {
            int face = shade(0xFF656A69, 0xFF34393A, (row + 11) / 22.0);
            for (int col = -11; col <= 11; col++) {
                double along = (direction * col - row) * diagonal;
                double across = (col + direction * row) * diagonal;
                if (along < -6 || along > 11 || Math.abs(across) > (along > 8 ? 3 : 3.8)) continue;
                boolean lip = along > 9 || Math.abs(across) > 2.6;
                int color = lip ? 0xFF151A1D : face;
                if (along >= 4 && along <= 9.5 && Math.abs(across) < 1.1) color = 0xFFE8E9DD;
                c.fill(x + col, y + row + 1, x + col + 1, y + row + 2, color);
            }
        }
    }

    private static int shade(int top, int bottom, double share) {
        int color = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int a = top >> shift & 255;
            int b = bottom >> shift & 255;
            color |= (int) Math.round(a + (b - a) * share) << shift;
        }
        return color;
    }
}
