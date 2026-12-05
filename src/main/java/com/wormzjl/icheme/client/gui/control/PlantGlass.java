package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.flowsheet.SheetGestures;
import com.wormzjl.icheme.client.gui.flowsheet.SheetLayout;
import com.wormzjl.icheme.client.gui.flowsheet.SheetPainter;
import com.wormzjl.icheme.client.gui.flowsheet.SheetState;
import com.wormzjl.icheme.client.gui.flowsheet.SheetView;
import com.wormzjl.icheme.client.gui.flowsheet.SimulatorFrame;
import com.wormzjl.icheme.client.gui.flowsheet.SimulatorPage;
import java.util.Map;
import java.util.function.ToIntFunction;
import org.jetbrains.annotations.Nullable;

/**
 * The DCS Flowsheet page's glass (batch 2026-12-01-control-system, brief 13 section 5.4), no Minecraft class, so the screen and
 * the render tool draw the same: the status line, the well with the sheet, the bubbles, the pick's frame (a tile's selection, a
 * bubble's ring, a member's part), a moving tile's outline, the zoom keys' tray and the panel's page.
 */
public final class PlantGlass {
    private PlantGlass() {}

    /** The status line's room above the glass. */
    public static final int STATUS_ROOM = 15;

    /** The status line in the console's frame {@code f}: under the tabs. */
    public static Rect status(com.wormzjl.icheme.client.gui.common.DcsColumns.Frame f) {
        return new Rect(10, f.top(), f.width() - 20, STATUS_ROOM - 3);
    }

    /** The glass in the console's frame {@code f}: the page area less the status line's room. */
    public static Rect glass(com.wormzjl.icheme.client.gui.common.DcsColumns.Frame f) {
        return new Rect(10, f.top() + STATUS_ROOM, f.width() - 20, Math.max(40, f.view() - STATUS_ROOM));
    }

    /** The sheet's canvas in the console's frame {@code f}: the glass's well's inside. */
    public static Rect sheet(com.wormzjl.icheme.client.gui.common.DcsColumns.Frame f) {
        return SimulatorFrame.inner(glass(f));
    }

    /** What the glass draws: the sheet laid out, its state, the bubbles placed and what they show. */
    public record StreamMove(@Nullable Rect pill, int[] segment) {}

    public record Sheet(SheetLayout layout, SheetState state, PlantOverlay.Overlay overlay, Map<String, PlantOverlay.Shown> shown,
                        @Nullable StreamMove streamMove, ToIntFunction<String> flowDirections) {
        public Sheet(SheetLayout layout, SheetState state, PlantOverlay.Overlay overlay, Map<String, PlantOverlay.Shown> shown) {
            this(layout, state, overlay, shown, null, id -> 0);
        }
    }

    /**
     * Draws the status line ({@code status} in tone {@code tone}) in {@code statusLine} and the glass in {@code glass}, the view laid
     * out over its well; returns the well's inner box (the canvas).
     */
    public static Rect draw(Canvas c, Skin skin, Rect statusLine, String status, int tone, Rect glass, SheetView view, @Nullable Sheet sheet,
                            PlantOverlay.@Nullable Pick picked, PlantGestures.@Nullable Moving moving, boolean panel, HeatControlColumn.Texts t) {
        skin.recess(c, statusLine);
        skin.status(c, new Rect(statusLine.x() + 4, statusLine.y() + 2, statusLine.w() - 8, statusLine.h() - 2), c.measure().cut(status, statusLine.w() - 8), tone);
        var box = skin.well(c, glass);
        view.layout(box);
        if (sheet != null) {
            var layout = sheet.layout();
            var selected = picked == null ? null : switch (picked.kind()) {
                case "tile" -> new SheetGestures.Selection(true, picked.key());
                case "stream" -> new SheetGestures.Selection(false, picked.key());
                default -> null;
            };
            SheetPainter.draw(c, layout, sheet.state(), view, selected, null, t, null, 1, sheet.flowDirections(), null);
            c.clip(box);
            var p = new FlowsheetPainter(c, (int) Math.round(view.canvasX(0)), (int) Math.round(view.canvasY(0)), view.zoom(), 1);
            boolean bubble = picked != null && (picked.kind().equals("instrument") || picked.kind().equals("controller"));
            PlantOverlay.draw(c, p, sheet.overlay(), sheet.shown(), view.zoom(), bubble ? picked.key() : null, skin.glass());
            if (picked != null && picked.kind().equals("member")) {
                var b = layout.box(picked.key());
                var part = b == null ? null : PlantOverlay.part(b, picked.slot());
                if (part != null) frame(c, view, part.rect());
            }
            var streamMove = sheet.streamMove();
            if (streamMove != null) {
                if (streamMove.pill() != null) frame(c, view, streamMove.pill());
                var segment = streamMove.segment();
                if (segment.length == 4)
                    p.line(segment[0], segment[1], segment[2], segment[3], com.wormzjl.icheme.client.gui.common.kit.Palette.ACCENT);
            } else if (moving != null) {
                var b = layout.box(moving.tile());
                if (b != null) {
                    var r = b.rect();
                    frame(c, view, new Rect(r.x() + moving.x() - b.unit().x(), r.y() + moving.y() - b.unit().y(), r.w(), r.h()));
                }
            }
            c.unclip();
        }
        skin.softKeys(c, SimulatorFrame.zoomTray(box));
        if (panel) SimulatorPage.panel(c, skin, box);
        return box;
    }

    /** A frame round design rectangle {@code r}. */
    static void frame(Canvas c, SheetView view, Rect r) {
        int x = (int) Math.round(view.canvasX(r.x())) - 2, y = (int) Math.round(view.canvasY(r.y())) - 2;
        c.outline(x, y, (int) Math.round(r.w() * view.zoom()) + 4, (int) Math.round(r.h() * view.zoom()) + 4, Palette.TEXT);
    }

    /** The panel's door area over the canvas {@code box}: {@link FlowsheetPanel#WIDTH} less its margins, inside the panel. */
    public static Rect panelArea(Rect box) {
        var r = SimulatorFrame.panel(box);
        return new Rect(r.x() + 6, r.y() + 5, FlowsheetPanel.WIDTH - 16, r.h() - 10);
    }

    /** The panel door's scroll bar's x. */
    public static int panelBar(Rect box) {
        var r = SimulatorFrame.panel(box);
        return r.x() + FlowsheetPanel.WIDTH - 9;
    }

    /** The canvas px the panel covers at the right end of canvas {@code box}. */
    public static int cover(Rect box) {
        return box.right() - SimulatorFrame.panel(box).x();
    }

    /**
     * The find entry's place: at the sheet's top right, left of the panel where it shows, clear of the zoom keys' tray; null where
     * it has no room (a narrow window while the panel shows).
     */
    public static @Nullable Rect findBox(Rect box, boolean panel, int width) {
        int right = panel ? SimulatorFrame.panel(box).x() - 6 : box.right() - 5;
        if (right - width < SimulatorFrame.zoomTray(box).right() + 6) return null;
        return new Rect(right - width, box.y() + 5, width, 15);
    }
}
