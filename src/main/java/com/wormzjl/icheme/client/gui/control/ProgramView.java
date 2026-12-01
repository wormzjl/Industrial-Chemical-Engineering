package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.client.gui.common.kit.Rect;
import org.jetbrains.annotations.Nullable;

/**
 * Pan and zoom over the Program page's glass (batch 2026-12-01-control-system, brief 5), as the process simulator's sheet keeps
 * them ({@code SheetView}): one zoom step a wheel notch about the pointer, a drag pans, Fit shows the whole program never
 * above zoom 1. No Minecraft class.
 */
public final class ProgramView {
    public static final double LEAST = .2, MOST = 2, STEP = 1.25;
    /** Fit leaves this much room round a program, canvas px; the top more, for the zoom keys' tray. */
    public static final int ROOM = 6, TOP = 24;

    private double zoom = 1, x, y;
    private Rect box = new Rect(0, 0, 0, 0);

    public void layout(Rect box) {
        this.box = box;
    }

    public Rect box() {
        return box;
    }

    public double zoom() {
        return zoom;
    }

    /** The frame the diagram draws at: the design origin on the canvas, and the zoom. */
    public ProgramDiagram.Frame frame() {
        return new ProgramDiagram.Frame((int) Math.round(box.x() + x), (int) Math.round(box.y() + y), zoom);
    }

    public void pan(double dx, double dy) {
        x += dx;
        y += dy;
    }

    /** Zooms by {@code factor} about canvas point ({@code cx}, {@code cy}), held in its limits. */
    public void zoom(double factor, double cx, double cy) {
        double dx = (cx - box.x() - x) / zoom, dy = (cy - box.y() - y) / zoom;
        zoom = Math.clamp(zoom * factor, LEAST, MOST);
        x = cx - box.x() - dx * zoom;
        y = cy - box.y() - dy * zoom;
    }

    public void wheel(double delta, double cx, double cy) {
        zoom(delta > 0 ? STEP : 1 / STEP, cx, cy);
    }

    /** Shows {@code sheet} (design px) whole, never above zoom 1; an empty program at the glass's top left. */
    public void fit(@Nullable Rect sheet) {
        if (sheet == null) {
            zoom = 1;
            x = ROOM + 20;
            y = TOP + 16;
            return;
        }
        double wide = (double) (box.w() - 2 * ROOM) / Math.max(1, sheet.w()), tall = (double) (box.h() - ROOM - TOP) / Math.max(1, sheet.h());
        zoom = Math.clamp(Math.min(wide, tall), LEAST, 1);
        x = (box.w() - sheet.w() * zoom) / 2 - sheet.x() * zoom;
        y = TOP + (box.h() - TOP - ROOM - sheet.h() * zoom) / 2 - sheet.y() * zoom;
    }

    /** Every zoom a player reaches from 1 by the wheel, least first: the steps a gate checks. */
    public static double[] steps() {
        var list = new java.util.ArrayList<Double>();
        for (double z = 1; z >= LEAST - 1e-9; z /= STEP) list.addFirst(Math.max(LEAST, z));
        // The wheel's last step below is clamped to the least zoom: it is a step a player reaches too.
        list.addFirst(LEAST);
        for (double z = STEP; z <= MOST + 1e-9; z *= STEP) list.add(z);
        list.add(MOST);
        return list.stream().distinct().mapToDouble(Double::doubleValue).toArray();
    }
}
