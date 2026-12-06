package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.flowsheet.SheetView;
import com.wormzjl.icheme.runtime.control.PlantSheet;
import org.jetbrains.annotations.Nullable;

/**
 * The DCS Flowsheet page's pointer (batch 2026-12-01-control-system, brief 13 section 5.4), no Minecraft class: the simulator's
 * pan, zoom and fit without its sheet editor. A press on the empty sheet and a drag pans; a press on a tile an editor may move and
 * a drag moves it, in {@link PlantSheet#SNAP} px steps; a press and a release within {@link #SLOP} px is a click, which the page
 * turns into a pick. The drag stays out of the screen's rebuild signature: the view moves, no widget does.
 */
public final class PlantGestures {
    /** How far (screen px) the pointer may go between press and release for a click. */
    public static final int SLOP = 3;

    /** What a press began. */
    public enum Mode { NONE, PAN, MOVE }

    /**
     * A release: a click at screen ({@code x}, {@code y}), or a tile moved to design place ({@code px}, {@code py}) ({@code tile}
     * its sheet id).
     */
    public record Release(boolean click, double x, double y, @Nullable String tile, int px, int py) {}

    private final SheetView view;
    /** The canvas px the panel covers at its right end: fit, the zoom keys and a find work in what is left. */
    private int cover;
    /** The canvas px the console's values take at its left end (brief B): fit and centre work right of them. */
    private int inset;
    /** The find entry's box on the canvas (null where it has none): Fit leaves it clear. */
    private @Nullable Rect entry;
    private Mode mode = Mode.NONE;
    private double startX, startY, lastX, lastY;
    private boolean beyond;
    private @Nullable String tile;
    private int tileX, tileY;

    public PlantGestures(SheetView view) {
        this.view = view;
    }

    public SheetView view() {
        return view;
    }

    public Mode mode() {
        return mode;
    }

    /** The panel covers {@code px} of the canvas at its right end (0 with no panel). */
    public void cover(int px) {
        cover = Math.max(0, px);
    }

    /** The console's values take {@code px} of the canvas at its left end (0 with none shown). */
    public void inset(int px) {
        inset = Math.max(0, px);
    }

    /** The find entry stands at {@code box} on the canvas (null: none), over the sheet's top right. */
    public void entry(@Nullable Rect box) {
        entry = box;
    }

    /** The part of the canvas the panel and the values leave. */
    public Rect room() {
        var box = view.box();
        int left = Math.min(inset, Math.max(0, box.w() - cover - 1));
        return new Rect(box.x() + left, box.y(), Math.max(1, box.w() - cover - left), box.h());
    }

    /** A press at screen ({@code x}, {@code y}): on {@code tile} (null for none, or a reader) standing at design ({@code tileX}, {@code tileY}). */
    public void press(double x, double y, @Nullable String tile, int tileX, int tileY) {
        mode = tile == null ? Mode.PAN : Mode.MOVE;
        startX = lastX = x;
        startY = lastY = y;
        beyond = false;
        this.tile = tile;
        this.tileX = tileX;
        this.tileY = tileY;
    }

    /** The pointer dragged to ({@code x}, {@code y}): the view pans, or the tile follows, once past {@link #SLOP}. */
    public void drag(double x, double y) {
        if (mode == Mode.NONE) return;
        if (!beyond && Math.hypot(x - startX, y - startY) > SLOP) beyond = true;
        if (beyond && mode == Mode.PAN) view.pan(x - lastX, y - lastY);
        lastX = x;
        lastY = y;
    }

    /** The tile being moved and its design place now, else null. */
    public @Nullable Moving moving() {
        if (mode != Mode.MOVE || !beyond || tile == null) return null;
        return new Moving(tile, snap(tileX + (lastX - startX) / view.zoom()), snap(tileY + (lastY - startY) / view.zoom()));
    }

    /** A tile on its way: its sheet id and design place. */
    public record Moving(String tile, int x, int y) {}

    /** The press ends at ({@code x}, {@code y}): a click, a move, or nothing (a pan). */
    public @Nullable Release release(double x, double y) {
        if (mode == Mode.NONE) return null;
        drag(x, y);
        var moved = moving();
        var was = mode;
        mode = Mode.NONE;
        if (!beyond) return new Release(true, x, y, null, 0, 0);
        if (was == Mode.MOVE && moved != null && (moved.x() != tileX || moved.y() != tileY)) return new Release(false, x, y, moved.tile(), moved.x(), moved.y());
        return null;
    }

    /** The wheel at ({@code x}, {@code y}): zooms about the pointer. */
    public void wheel(double delta, double x, double y) {
        view.wheel(delta, x, y);
    }

    /** The zoom keys: out and in about the middle of what the panel leaves, fit to {@code bounds} there. */
    public void key(String key, @Nullable Rect bounds) {
        var room = room();
        double cx = room.x() + room.w() / 2.0, cy = room.y() + room.h() / 2.0;
        switch (key) {
            case "out" -> view.zoom(1 / SheetView.STEP, cx, cy);
            case "in" -> view.zoom(SheetView.STEP, cx, cy);
            case "fit" -> fit(bounds);
            default -> {
            }
        }
    }

    /** Shows {@code bounds} whole in what the panel and the values leave. */
    public void fit(@Nullable Rect bounds) {
        var box = view.box();
        var room = room();
        int left = room.x() - box.x();
        view.layout(room);
        view.fit(bounds);
        view.layout(box);
        // The offsets stand from the laid-out box's left: a room right of the values gets its own left added back.
        view.pan(left, 0);
        // Where the fitted sheet reaches under the find entry, fit it again in the room below the entry (the view's offsets stand
        // from the canvas's top, so the room's own top is added back).
        if (bounds == null || entry == null) return;
        int x0 = (int) Math.floor(view.canvasX(bounds.x())), y0 = (int) Math.floor(view.canvasY(bounds.y()));
        int x1 = (int) Math.ceil(view.canvasX(bounds.right())), y1 = (int) Math.ceil(view.canvasY(bounds.bottom()));
        if (x1 <= entry.x() || entry.right() <= x0 || y1 <= entry.y() || entry.bottom() <= y0) return;
        int top = entry.bottom() + 2 - room.y();
        if (top <= 0 || room.h() - top < 40) return;
        view.layout(new Rect(room.x(), room.y() + top, room.w(), room.h() - top));
        view.fit(bounds);
        view.layout(box);
        view.pan(left, top);
    }

    /** Brings design point ({@code x}, {@code y}) to the middle of what the panel and the values leave, the zoom kept. */
    public void centre(double x, double y) {
        var room = room();
        view.pan(room.x() + room.w() / 2.0 - view.canvasX(x), room.y() + room.h() / 2.0 - view.canvasY(y));
    }

    /** A design coordinate on the places' grid. */
    public static int snap(double v) {
        return (int) Math.round(v / PlantSheet.SNAP) * PlantSheet.SNAP;
    }
}
