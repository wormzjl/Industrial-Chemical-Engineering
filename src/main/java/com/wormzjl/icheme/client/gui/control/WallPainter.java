package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.DcsColumns;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.flowsheet.SheetLayout;
import com.wormzjl.icheme.client.gui.flowsheet.SheetGestures;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import java.util.Locale;
import com.wormzjl.icheme.client.gui.flowsheet.SheetPainter;
import com.wormzjl.icheme.client.gui.flowsheet.SheetState;
import com.wormzjl.icheme.client.gui.flowsheet.SheetView;
import com.wormzjl.icheme.runtime.control.PlantSheet;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.ToIntFunction;
import org.jetbrains.annotations.Nullable;

/**
 * A display wall's face (control system brief 20, section 4.2), no Minecraft class, so the world's texture and the render tool
 * draw the same: on a canvas of {@code cols × CELL} by {@code rows × CELL} px, always in the dark skin, the DCS page its terminal
 * is viewing without its interactive controls, and the hit list (each drawn tile's and bubble's rectangle with what it is) for
 * the look line. A Flowsheet page draws the alarm line {@link #ALARM} px high at the top while an alarm is not acknowledged, and
 * the console's own sheet ({@link SheetPainter}, {@link PlantOverlay}) with no find box, zoom keys or panel, fitted between
 * {@link #LEAST} and {@link #MOST} (under the least, cut at its middle), and the console's values ({@link ValueStrip}) in a strip
 * at the right where it has any; an alarm not acknowledged draws its bubble and readout red, blinking is the renderer's. A view
 * without a page draws nothing.
 */
public final class WallPainter {
    private WallPainter() {}

    /** A panel's px on the wall's canvas. */
    public static final int CELL = 128;
    /** The least height of the Flowsheet page's alarm line, px. */
    public static final int ALARM = 20;
    /** The sheet's zoom bounds. */
    public static final double LEAST = .5, MOST = 2;
    /** Room round a fitted sheet, canvas px. */
    private static final int ROOM = 6;
    private static final double MIRROR_LABEL_SCALE = 1.25;

    /** What a drawn item is. */
    public enum Kind {
        /** A tile of the sheet: its key is the tile's ID. */
        TILE,
        /** A bubble: its key is the reading's or controller's key. */
        BUBBLE,
        /** A readout of the console's values: its key is the reading's key. */
        READOUT
    }

    /** A drawn item's rectangle on the wall's canvas and what it is. */
    public record Hit(Rect rect, Kind kind, String key) {
        public Hit {
            Objects.requireNonNull(rect);
            Objects.requireNonNull(kind);
            Objects.requireNonNull(key);
        }
    }

    /** The item at canvas point ({@code x}, {@code y}): the one drawn last (a bubble over its tile), or null. */
    public static @Nullable Hit at(List<Hit> hits, double x, double y) {
        for (int i = hits.size() - 1; i >= 0; i--)
            if (hits.get(i).rect().contains(x, y)) return hits.get(i);
        return null;
    }

    /**
     * The zoom that fits {@code target} (design px) in {@code box} (canvas px) with {@link #ROOM} round it, between {@link #LEAST}
     * and {@link #MOST}; 1 for nothing to fit.
     */
    public static double zoom(Rect box, @Nullable Rect target) {
        if (target == null || target.w() == 0 && target.h() == 0) return 1;
        double wide = (double) (box.w() - 2 * ROOM) / Math.max(1, target.w()), tall = (double) (box.h() - 2 * ROOM) / Math.max(1, target.h());
        return Math.clamp(Math.min(wide, tall), LEAST, MOST);
    }

    /** Paints the DCS page the operator is viewing, without its interactive controls. */
    public static List<Hit> mirror(Canvas c, Skin skin, WallView view, CompoundTag display, int cols, int rows,
                                  ProgramUnits units, HeatControlColumn.Texts t) {
        return mirror(c, skin, view, display, cols, rows, units, t, null, null, null);
    }

    /**
     * Paints the DCS page in {@code display}'s {@code screen}, reusing the plant layout and bubble geometry in {@code cache} where
     * they still describe the current snapshot; returns the hit list in drawing order. {@code trace} takes the Trends data strokes
     * to a separate foreground layer while the grid goes on the canvas; {@code arrows} collects the Flowsheet's heads for a live
     * overlay when the presentation is cached in a framebuffer. A view without a page draws nothing.
     */
    public static List<Hit> mirror(Canvas c, Skin skin, WallView view, CompoundTag display, int cols, int rows,
                                  ProgramUnits units, HeatControlColumn.Texts t, @Nullable LayoutCache cache, TrendPlot.@Nullable Trace trace,
                                  SheetPainter.@Nullable HeadCapture arrows) {
        if (!display.contains("screen", Tag.TAG_COMPOUND)) return List.of();
        var screen = display.getCompound("screen");
        String tab = screen.getString("tab");
        int w = cols * CELL, h = rows * CELL;
        var measure = c.measure();
        c.fill(0, 0, w, h, Palette.BG);
        if (tab.equals("FLOWSHEET")) {
            var hits = new ArrayList<Hit>();
            int top = view.alarm().isEmpty() ? 0 : Math.max(ALARM, measure.height() + 11);
            if (top > 0) c.text(measure.cut(view.alarm(), w - 12), 6, 6, Palette.RED);
            var pick = new PlantOverlay.Pick(screen.getString("pickKind"), screen.getString("pickKey"), screen.getString("pickSlot"));
            int strip = view.values().isEmpty() ? 0 : ValueStrip.wallWidth(w);
            sheet(c, skin, view, new Rect(0, top, w - strip, h - top), t, hits, pick, cache, MIRROR_LABEL_SCALE,
                    display.getCompound("flowDirections")::getByte, arrows);
            if (strip > 0) {
                c.vLine(w - strip, top, h, Palette.LINE);
                for (var slot : ValueStrip.drawWall(c, new Rect(w - strip + 3, top + 3, strip - 6, h - top - 6), view.values()))
                    hits.add(new Hit(slot.rect(), Kind.READOUT, slot.key()));
            }
            return hits;
        }
        String title = t.get("control.dcs.tab." + tab.toLowerCase(Locale.ROOT));
        c.text(title, 6, 6, Palette.TEXT);
        boolean tags = tab.equals("TAGS") || screen.getBoolean("picking");
        boolean compactTags = tags && h == CELL;
        int divider = Math.max(18, measure.height() + (compactTags ? 6 : 9));
        c.hLine(0, w, divider, Palette.LINE);
        int body = divider + (compactTags ? 3 : 5);
        if (tags) {
            drawTags(c, display, w, h, body, compactTags, units, t);
        } else if (tab.equals("TRENDS")) {
            drawTrends(c, skin, display, screen, w, h, body, units, t, trace);
        }
        return List.of();
    }

    private static void drawTags(Canvas c, CompoundTag display, int w, int h, int body, boolean compact,
                                 ProgramUnits units, HeatControlColumn.Texts t) {
        var m = c.measure();
        String find = display.getString("tagFind");
        String shown = t.get("control.dcs.tags.paged", find.isEmpty() ? display.getInt("tagCount") : find,
                display.getInt("tagPage") + 1, display.getInt("tagPages"));
        c.text(m.cut(shown, w - 12), 6, body, Palette.MUTED);
        var rows = display.getList("tags", Tag.TAG_COMPOUND);
        int line = m.height() + (compact ? 1 : 3);
        int top = body + line + (compact ? 0 : 3), perColumn = Math.max(1, (h - top) / line);
        int minimumWidth = Math.max(236, 236 * m.width("0123456789") / 60);
        int first = Math.clamp(display.getCompound("screen").getInt("firstTag"), 0, Math.max(0, rows.size() - 1));
        int columns = Math.max(1, Math.min(w / minimumWidth, (rows.size() - first + perColumn - 1) / perColumn));
        var tags = new ArrayList<TagRow>();
        int naturalWidth = minimumWidth;
        for (int i = first; i < Math.min(first + columns * perColumn, rows.size()); i++) {
            var row = rows.getCompound(i);
            var values = WallViews.value(row, units);
            String value = row.getString("kind").equals("ALARM") && row.contains("value", Tag.TAG_DOUBLE)
                    ? t.get(row.getDouble("value") != 0 ? "control.dcs.raised" : "control.dcs.clear")
                    : String.join(" ", values).strip();
            String name = (row.getString("id") + " " + row.getString("name")).strip();
            int valueWidth = m.width(value);
            tags.add(new TagRow(name, value, valueWidth));
            naturalWidth = Math.max(naturalWidth, Math.max(m.width(name) + valueWidth + 18, 2 * valueWidth));
        }
        int columnWidth = Math.min(w / columns, naturalWidth);
        for (int i = 0; i < tags.size(); i++) {
            var tag = tags.get(i);
            int col = i / perColumn * columnWidth;
            int y = top + i % perColumn * line;
            int valueWidth = Math.min(tag.valueWidth(), columnWidth / 2);
            c.text(m.cut(tag.name(), columnWidth - valueWidth - 18), col + 6, y, Palette.TEXT);
            c.text(m.cut(tag.value(), valueWidth), col + columnWidth - valueWidth - 6, y, Palette.TEXT);
        }
    }

    private record TagRow(String name, String value, int valueWidth) {}

    private static void drawTrends(Canvas c, Skin skin, CompoundTag display, CompoundTag screen, int w, int h, int body,
                                   ProgramUnits units, HeatControlColumn.Texts t, TrendPlot.@Nullable Trace trace) {
        var readings = display.getCompound("trends").getList("readings", Tag.TAG_COMPOUND);
        var m = c.measure();
        int line = m.height() + (h == CELL ? 1 : 3), columns = 2;
        int perColumn = (readings.size() + columns - 1) / columns;
        int legend = perColumn * line;
        var plot = skin.well(c, new Rect(4, body, w - 8, h - body - 7 - legend));
        var points = new ArrayList<TrendPlot.Line>();
        int selected = -1;
        for (int i = 0; i < readings.size(); i++) {
            var row = readings.getCompound(i);
            int colour = DcsColumns.TREND_COLOURS.get(i % DcsColumns.TREND_COLOURS.size());
            points.add(TrendReadings.line(row, colour, units, t));
            boolean chosen = screen.hasUUID("trend") && row.hasUUID("instance") && screen.getUUID("trend").equals(row.getUUID("instance"));
            int x = 7 + i / perColumn * (w / columns), y = h - legend - 3 + i % perColumn * line;
            if (chosen) {
                selected = i;
                c.hLine(x, x + w / columns - 14, y + m.height(), colour);
            }
            String reading = row.getString("id");
            if (reading.isEmpty()) reading = t.get("control.dcs.trends.gone");
            String value = String.join(" ", WallViews.value(row, units)).strip();
            c.text(m.cut(reading + "  " + value, w / columns - 14), x, y, colour);
        }
        var marks = TrendPlot.marks(screen.getInt("spanSeconds"), t);
        TrendPlot.layout(plot, points, m).draw(c, marks, selected, null, "", plot, trace);
    }

    // ---- The sheet ----

    /** The view that fits the framed part, else the whole sheet with its bubbles, in {@code area}, centred. */
    private static SheetView fitted(WallView view, Rect area, SheetLayout layout, PlantOverlay.Overlay overlay) {
        var target = view.framed() != null ? view.framed() : PlantOverlay.bounds(layout.bounds(), overlay);
        var v = new SheetView();
        v.layout(area);
        double zoom = zoom(area, target);
        if (target == null) v.restore(zoom, 0, 0);
        else
            // Centred: a sheet larger than the least zoom shows is cut at its middle.
            v.restore(zoom, (area.w() - target.w() * zoom) / 2 - target.x() * zoom, (area.h() - target.h() * zoom) / 2 - target.y() * zoom);
        return v;
    }

    /** One wall's design-space geometry. Clear this when its font metrics change. */
    public static final class LayoutCache {
        private @Nullable PlantSheet plant;
        private @Nullable Geometry geometry;

        Geometry resolve(PlantSheet current, Measure measure) {
            if (geometry == null || !current.equals(plant)) {
                geometry = geometry(current, measure, MIRROR_LABEL_SCALE);
                plant = current;
            }
            return geometry;
        }

        public void clear() {
            plant = null;
            geometry = null;
        }
    }

    record Geometry(SheetLayout layout, PlantOverlay.Overlay overlay) {}

    private static Geometry geometry(PlantSheet plant, Measure measure, double labelScale) {
        var layout = PlantOverlay.layout(plant, measure);
        // Budget room for a long reading before fitting the mirrored view, without moving labels on each sample. A controller shows its ID alone.
        int readingWidth = labelScale > 1 ? Math.max(40, measure.width("-0000.0 kg/min") + 2) : 40;
        var overlay = PlantOverlay.place(layout, plant.bubbles(),
                b -> (int) Math.ceil(Math.max(measure.width(b.id()), b.controller() ? 0 : readingWidth) * labelScale),
                (int) Math.ceil(PlantOverlay.H * labelScale));
        return new Geometry(layout, overlay);
    }

    /** The station's sheet in {@code area}, fitted to the framed part or the whole sheet; its tiles and bubbles join the hit list. */
    private static void sheet(Canvas c, Skin skin, WallView view, Rect area, HeatControlColumn.Texts t, List<Hit> hits,
                              PlantOverlay.@Nullable Pick pick, @Nullable LayoutCache cache, double labelScale,
                              ToIntFunction<String> directions, SheetPainter.@Nullable HeadCapture arrows) {
        var plant = view.plant();
        if (plant == null || area.w() <= 0 || area.h() <= 0) return;
        var measure = c.measure();
        var geometry = cache == null ? geometry(plant, measure, labelScale) : cache.resolve(plant, measure);
        var layout = geometry.layout();
        var overlay = geometry.overlay();
        var v = fitted(view, area, layout, overlay);
        var selection = pick != null && pick.kind().equals("tile") ? new SheetGestures.Selection(true, pick.key()) : null;
        SheetPainter.draw(c, layout, new SheetState(layout.sheet(), null, null, 0, null), v, selection, null, t, null, labelScale, directions, arrows);
        c.clip(area);
        var p = new FlowsheetPainter(c, (int) Math.round(v.canvasX(0)), (int) Math.round(v.canvasY(0)), v.zoom(), labelScale);
        boolean bubble = pick != null && (pick.kind().equals("instrument") || pick.kind().equals("controller"));
        PlantOverlay.draw(c, p, overlay, view.shown(), v.zoom(), bubble ? pick.key() : null, skin.glass());
        if (pick != null && pick.kind().equals("member")) {
            var box = layout.box(pick.key());
            var part = box == null ? null : PlantOverlay.part(box, pick.slot());
            if (part != null) PlantGlass.frame(c, v, part.rect());
        }
        c.unclip();
        for (var b : layout.boxes()) {
            var r = clipped(canvas(v, b.rect()), area);
            if (r != null) hits.add(new Hit(r, Kind.TILE, b.unit().id()));
        }
        for (var b : overlay.bubbles()) {
            var r = clipped(canvas(v, b.box()), area);
            if (r != null) hits.add(new Hit(r, Kind.BUBBLE, b.bubble().key()));
        }
    }

    /** Design rectangle {@code r} on the canvas of view {@code v}. */
    private static Rect canvas(SheetView v, Rect r) {
        int x0 = (int) Math.floor(v.canvasX(r.x())), y0 = (int) Math.floor(v.canvasY(r.y()));
        int x1 = (int) Math.ceil(v.canvasX(r.right())), y1 = (int) Math.ceil(v.canvasY(r.bottom()));
        return new Rect(x0, y0, Math.max(1, x1 - x0), Math.max(1, y1 - y0));
    }

    /** {@code r} cut to {@code area}; null where nothing of it is inside. */
    private static @Nullable Rect clipped(Rect r, Rect area) {
        int x0 = Math.max(r.x(), area.x()), y0 = Math.max(r.y(), area.y()), x1 = Math.min(r.right(), area.right()), y1 = Math.min(r.bottom(), area.bottom());
        return x1 > x0 && y1 > y0 ? new Rect(x0, y0, x1 - x0, y1 - y0) : null;
    }
}
