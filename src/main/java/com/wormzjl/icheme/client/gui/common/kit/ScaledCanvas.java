package com.wormzjl.icheme.client.gui.common.kit;

/**
 * A canvas that draws a picture laid out in its own px onto another canvas at ({@code x}, {@code y}), scaled by {@code scale}:
 * the display wall's face on the Wall page's glass (control system brief 20). Text is measured in the picture's px (the
 * picture lays out as it does on the wall) and drawn at the scaled size; a fill keeps at least 1 px so a line stays drawn.
 */
public final class ScaledCanvas implements Canvas {
    private final Canvas c;
    private final double x, y, scale;

    public ScaledCanvas(Canvas c, double x, double y, double scale) {
        this.c = c;
        this.x = x;
        this.y = y;
        this.scale = scale;
    }

    private int sx(double v) {
        return (int) Math.floor(x + v * scale);
    }

    private int sy(double v) {
        return (int) Math.floor(y + v * scale);
    }

    @Override
    public Measure measure() {
        return c.measure();
    }

    @Override
    public void fill(int x0, int y0, int x1, int y1, int argb) {
        int a = sx(x0), b = sy(y0);
        c.fill(a, b, Math.max(a + 1, sx(x1)), Math.max(b + 1, sy(y1)), argb);
    }

    @Override
    public void text(String text, int x0, int y0, int argb) {
        text(text, (float) x0, (float) y0, 1, argb);
    }

    @Override
    public void text(String text, float x0, float y0, float s, int argb) {
        c.text(text, (float) (x + x0 * scale), (float) (y + y0 * scale), (float) (s * scale), argb);
    }

    @Override
    public void sprite(Sprite sprite, float x0, float y0, float x1, float y1, int argb) {
        c.sprite(sprite, (float) (x + x0 * scale), (float) (y + y0 * scale), (float) (x + x1 * scale), (float) (y + y1 * scale), argb);
    }

    @Override
    public void batch(Runnable body) {
        c.batch(body);
    }

    @Override
    public void clip(Rect area) {
        int a = sx(area.x()), b = sy(area.y());
        c.clip(new Rect(a, b, Math.max(0, sx(area.right()) - a), Math.max(0, sy(area.bottom()) - b)));
    }

    @Override
    public void unclip() {
        c.unclip();
    }
}
