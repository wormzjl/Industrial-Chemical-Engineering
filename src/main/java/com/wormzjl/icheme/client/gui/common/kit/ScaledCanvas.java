package com.wormzjl.icheme.client.gui.common.kit;

/**
 * A canvas that draws a picture laid out in its own px onto another canvas scaled by {@code scale}: the display wall's face in
 * its framebuffer (control system brief 20). A fill keeps at least 1 px so a line stays drawn. Text keeps its native size,
 * pixel-aligned, and its measurements reserve enough logical px.
 */
public final class ScaledCanvas implements Canvas {
    private final Canvas c;
    private final double scale;
    private final Measure measure;

    /** Keeps the font at its target pixel size when the geometry is scaled down into a framebuffer. */
    public static ScaledCanvas withNativeText(Canvas c, double scale) {
        return new ScaledCanvas(c, scale);
    }

    private ScaledCanvas(Canvas c, double scale) {
        this.c = c;
        this.scale = scale;
        var font = c.measure();
        measure = new Measure() {
            @Override public int width(String text) { return (int) Math.ceil(font.width(text) / scale); }
            @Override public int height() { return (int) Math.ceil(font.height() / scale); }
            @Override public String cut(String text, int width) { return font.cut(text, Math.max(0, (int) Math.floor(width * scale))); }
            @Override public java.util.List<String> wrap(String text, int width) {
                return font.wrap(text, Math.max(1, (int) Math.floor(width * scale)));
            }
        };
    }

    private int sx(double v) {
        return (int) Math.floor(v * scale);
    }

    private int sy(double v) {
        return (int) Math.floor(v * scale);
    }

    @Override
    public Measure measure() {
        return measure;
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
        c.text(text, sx(x0), sy(y0), s, argb);
    }

    @Override
    public void sprite(Sprite sprite, float x0, float y0, float x1, float y1, int argb) {
        c.sprite(sprite, (float) (x0 * scale), (float) (y0 * scale), (float) (x1 * scale), (float) (y1 * scale), argb);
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
