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
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.ToIntFunction;
import org.jetbrains.annotations.Nullable;

/**
 * A display wall's face (control system brief 20, section 4.2), no Minecraft class, so the world's texture, the Wall page and the
 * render tool draw the same: on a canvas of {@code cols × CELL} by {@code rows × CELL} px, always in the dark skin, one of the
 * three layouts, and the hit list (each drawn item's rectangle with what it is) for the look line and a right-click.
 *
 * <ul>
 * <li>A, sheet and readings: a title line {@link #TITLE} px high (the title left, the alarm line right), a strip
 * {@link #STRIP} px wide at the right with the readouts of equal height, the sheet in the rest.</li>
 * <li>B, sheet with callouts: the sheet over the whole wall, each chosen reading a box {@link #CALLOUT_W} by
 * {@link #CALLOUT_H} px beside its bubble with a dashed leader; the alarm line {@link #ALARM} px high at the top only while an
 * alarm is not acknowledged.</li>
 * <li>C, panes: the left 5/7 the sheet over the alarm list (those not acknowledged first), the right 2/7 the plotted readings'
 * last 30 minutes over the readouts.</li>
 * </ul>
 * An alarm not acknowledged draws its item's frame red; blinking is the renderer's. The sheet is the console's own drawing
 * ({@link SheetPainter}, {@link PlantOverlay}) with no find box, zoom keys or panel, fitted between {@link #LEAST} and
 * {@link #MOST} (under the least, cut at its middle).
 */
public final class WallPainter {
    private WallPainter() {}

    /** A panel's px on the wall's canvas. */
    public static final int CELL = 128;
    /** Layout A's title line's height and readout strip's width, px. */
    public static final int TITLE = 38, STRIP = 158;
    /** Layout B's callout box and its alarm line's height, px. */
    public static final int CALLOUT_W = 112, CALLOUT_H = 42, ALARM = 20;
    /** The sheet's zoom bounds. */
    public static final double LEAST = .5, MOST = 2;
    /** A readout's bar's height, px. */
    public static final int BAR = 5;
    /** The least height a readout takes: one line of text. */
    public static final int LINE_READOUT = 11;
    /** Room round a fitted sheet, canvas px. */
    private static final int ROOM = 6;
    private static final double MIRROR_LABEL_SCALE = 1.25;
    private static final int TRACK = 0xFF2C3A43;

    /** What a drawn item is. */
    public enum Kind {
        /** A tile of the sheet: its key is the tile's ID. */
        TILE,
        /** A bubble: its key is the reading's or controller's key. */
        BUBBLE,
        /** A readout or a callout: its key is the reading's key. */
        READOUT,
        /** The alarm line (key empty) or an alarm of layout C's list (its reading's key). */
        ALARM
    }

    /** A drawn item's rectangle on the wall's canvas and what it is. */
    public record Hit(Rect rect, Kind kind, String key) {
        public Hit {
            Objects.requireNonNull(rect);
            Objects.requireNonNull(kind);
            Objects.requireNonNull(key);
        }
    }

    /** The item at canvas point ({@code x}, {@code y}): the one drawn last (a readout over the sheet, a bubble over its tile), or null. */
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

    /** Paints {@code view} on a wall of {@code cols} by {@code rows} panels; returns the hit list in drawing order. */
    public static List<Hit> paint(Canvas c, Skin skin, WallView view, int cols, int rows, HeatControlColumn.Texts t) {
        int w = cols * CELL, h = rows * CELL;
        var hits = new ArrayList<Hit>();
        c.fill(0, 0, w, h, Palette.BG);
        switch (view.layout()) {
            case SHEET_READINGS -> sheetReadings(c, skin, view, w, h, t, hits);
            case SHEET_CALLOUTS -> sheetCallouts(c, skin, view, w, h, t, hits);
            case PANES -> panes(c, skin, view, w, h, t, hits);
        }
        return hits;
    }

    /** Paints the DCS page the operator is viewing, without its interactive controls. */
    public static List<Hit> mirror(Canvas c, Skin skin, WallView view, CompoundTag display, int cols, int rows,
                                  ProgramUnits units, HeatControlColumn.Texts t) {
        return mirror(c, skin, view, display, cols, rows, units, t, null);
    }

    /** Paints a mirrored page, reusing the plant layout and bubble geometry where they still describe the current snapshot. */
    public static List<Hit> mirror(Canvas c, Skin skin, WallView view, CompoundTag display, int cols, int rows,
                                  ProgramUnits units, HeatControlColumn.Texts t, @Nullable LayoutCache cache) {
        return mirror(c, skin, view, display, cols, rows, units, t, cache, null);
    }

    /** Can send the Trends data strokes to a separate foreground layer while drawing the grid on the canvas. */
    public static List<Hit> mirror(Canvas c, Skin skin, WallView view, CompoundTag display, int cols, int rows,
                                  ProgramUnits units, HeatControlColumn.Texts t, @Nullable LayoutCache cache, TrendPlot.@Nullable Trace trace) {
        return mirror(c, skin, view, display, cols, rows, units, t, cache, trace, null);
    }

    /** Collects the Flowsheet's heads for a live overlay when the presentation is cached in a framebuffer. */
    public static List<Hit> mirror(Canvas c, Skin skin, WallView view, CompoundTag display, int cols, int rows,
                                  ProgramUnits units, HeatControlColumn.Texts t, @Nullable LayoutCache cache, TrendPlot.@Nullable Trace trace,
                                  SheetPainter.@Nullable HeadCapture arrows) {
        if (!display.contains("screen", Tag.TAG_COMPOUND)) return paint(c, skin, view, cols, rows, t);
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
            sheet(c, skin, view, new Rect(0, top, w, h - top), t, hits, pick, cache, MIRROR_LABEL_SCALE,
                    display.getCompound("flowDirections")::getByte, arrows);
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

    // ---- The layouts ----

    private static void sheetReadings(Canvas c, Skin skin, WallView view, int w, int h, HeatControlColumn.Texts t, List<Hit> hits) {
        var m = c.measure();
        c.fill(0, 0, w, TITLE, Palette.PANEL);
        c.hLine(0, w - 1, TITLE - 1, Palette.LINE);
        int alarmW = view.alarm().isEmpty() ? 0 : Math.min(m.width(view.alarm()), view.title().isEmpty() ? w - 12 : (w - 12) * 2 / 3);
        if (!view.title().isEmpty()) {
            int room = w - 12 - (alarmW > 0 ? alarmW + 8 : 0);
            float scale = m.width(view.title()) * 2 <= room ? 2 : 1;
            String title = m.cut(view.title(), (int) (room / scale));
            c.text(title, 6, (TITLE - m.height() * scale) / 2, scale, Palette.TEXT);
        }
        if (alarmW > 0) {
            var line = new Rect(w - 6 - alarmW, (TITLE - m.height()) / 2, alarmW, m.height());
            c.text(m.cut(view.alarm(), alarmW), line.x(), line.y(), Palette.RED);
            hits.add(new Hit(line, Kind.ALARM, ""));
        }
        boolean strip = !view.readouts().isEmpty();
        sheet(c, skin, view, sheetArea(view, w, h), t, hits);
        if (strip) {
            c.vLine(w - STRIP, TITLE - 1, h, Palette.LINE);
            readouts(c, new Rect(w - STRIP + 3, TITLE + 3, STRIP - 6, h - TITLE - 6), view.readouts(), hits);
        }
    }

    private static void sheetCallouts(Canvas c, Skin skin, WallView view, int w, int h, HeatControlColumn.Texts t, List<Hit> hits) {
        var m = c.measure();
        int top = view.alarm().isEmpty() ? 0 : ALARM;
        if (top > 0) {
            c.fill(0, 0, w, ALARM, Palette.RED_FILL);
            var line = new Rect(6, (ALARM - m.height()) / 2, Math.min(w - 12, m.width(view.alarm())), m.height());
            c.text(m.cut(view.alarm(), w - 12), line.x(), line.y(), Palette.RED);
            hits.add(new Hit(line, Kind.ALARM, ""));
        }
        var area = sheetArea(view, w, h);
        var drawn = sheet(c, skin, view, area, t, hits);
        if (drawn == null) return;
        // What a callout keeps clear of where it can: the tiles, the bubbles and their labels.
        var taken = new ArrayList<Rect>();
        for (var b : drawn.layout().boxes()) taken.add(canvas(drawn.view(), b.rect()));
        for (var b : drawn.overlay().bubbles()) {
            taken.add(canvas(drawn.view(), b.box()));
            if (b.label().w() > 0) taken.add(canvas(drawn.view(), b.label()));
        }
        var placed = new ArrayList<Rect>();
        for (var r : view.readouts()) {
            var bubble = drawn.overlay().bubbles().stream().filter(b -> b.bubble().key().equals(r.key())).findFirst().orElse(null);
            if (bubble == null) continue;
            int cx = (int) Math.round(drawn.view().canvasX(bubble.x())), cy = (int) Math.round(drawn.view().canvasY(bubble.y()));
            if (!area.contains(cx, cy)) continue;
            var box = callout(area, canvas(drawn.view(), bubble.box()), taken, placed);
            if (box == null) continue;
            placed.add(box);
            leader(c, cx, cy, box, r.tone() == 2 ? Palette.RED : PlantOverlay.SIGNAL);
            readout(c, box, r, hits);
        }
    }

    private static void panes(Canvas c, Skin skin, WallView view, int w, int h, HeatControlColumn.Texts t, List<Hit> hits) {
        var m = c.measure();
        int left = w * 5 / 7;
        var alarms = new ArrayList<>(view.alarms());
        // As the console lists them: those not acknowledged first.
        alarms.sort(Comparator.comparing(WallView.Alarm::acknowledged));
        int lines = alarmLines(view, h);
        int list = alarms.isEmpty() ? 0 : lines * 10 + 6;
        sheet(c, skin, view, sheetArea(view, w, h), t, hits);
        if (list > 0) {
            c.hLine(0, left - 1, h - list, Palette.LINE);
            for (int i = 0; i < lines; i++) {
                var a = alarms.get(i);
                var row = new Rect(6, h - list + 4 + i * 10, left - 12, m.height());
                c.text(m.cut(a.line(), row.w()), row.x(), row.y(), a.acknowledged() ? Palette.WARN : Palette.RED);
                hits.add(new Hit(row, Kind.ALARM, a.key()));
            }
        }
        c.vLine(left, 0, h, Palette.LINE);
        var plot = new Rect(left + 3, 3, w - left - 6, h / 2 - 6);
        var well = skin.well(c, plot);
        // The time marks where the oldest and now fit side by side (the plot shows its thirds only where they fit too); a narrow
        // pane keeps the time lines and draws no mark.
        var marks = TrendPlot.marks(1800, t);
        if (m.width(marks.getFirst()) + m.width(marks.getLast()) + 8 > well.w()) marks = java.util.Collections.nCopies(marks.size(), "");
        TrendPlot.layout(well, view.trends(), m).draw(c, marks, -1, null, "", well);
        if (!view.readouts().isEmpty()) readouts(c, new Rect(left + 3, h / 2 + 1, w - left - 6, h - h / 2 - 4), view.readouts(), hits);
    }

    // ---- The sheet ----

    /** Layout C's alarm list's lines on a wall {@code h} px high: as many as a third of the height holds, at least one. */
    private static int alarmLines(WallView view, int h) {
        return Math.min(view.alarms().size(), Math.max(1, (h / 3 - 6) / 10));
    }

    /** Where each layout draws the sheet on a canvas {@code w} by {@code h}. */
    static Rect sheetArea(WallView view, int w, int h) {
        return switch (view.layout()) {
            case SHEET_READINGS -> new Rect(2, TITLE + 2, (view.readouts().isEmpty() ? w : w - STRIP) - 4, h - TITLE - 4);
            case SHEET_CALLOUTS -> {
                int top = view.alarm().isEmpty() ? 0 : ALARM;
                yield new Rect(2, top + 2, w - 4, h - top - 4);
            }
            case PANES -> {
                int list = view.alarms().isEmpty() ? 0 : alarmLines(view, h) * 10 + 6;
                yield new Rect(2, 2, w * 5 / 7 - 4, h - list - 4);
            }
        };
    }

    /** Where the sheet stands on a wall's canvas: its area and its design-to-canvas view (the Wall page's framing drag reads it). */
    public record Placement(Rect area, SheetView view) {}

    /** The sheet's placement on a wall of {@code cols} by {@code rows} panels drawing {@code view}; null with no plant. */
    public static @Nullable Placement placement(WallView view, int cols, int rows, Measure m) {
        if (view.plant() == null) return null;
        var area = sheetArea(view, cols * CELL, rows * CELL);
        if (area.w() <= 0 || area.h() <= 0) return null;
        var geometry = geometry(view.plant(), m, 1);
        return new Placement(area, fitted(view, area, geometry.layout(), geometry.overlay()));
    }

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
        // Budget room for a long reading before fitting the mirrored view, without moving labels on each sample.
        int readingWidth = labelScale > 1 ? Math.max(40, measure.width("-0000.0 kg/min") + 2) : 40;
        var overlay = PlantOverlay.place(layout, plant.bubbles(),
                b -> (int) Math.ceil(Math.max(measure.width(b.id()), readingWidth) * labelScale),
                (int) Math.ceil(PlantOverlay.H * labelScale));
        return new Geometry(layout, overlay);
    }

    /** What a drawn sheet laid out: for the callouts. */
    private record Drawn(SheetLayout layout, PlantOverlay.Overlay overlay, SheetView view) {}

    /** The station's sheet in {@code area}, fitted to the framed part or the whole sheet; its tiles and bubbles join the hit list. */
    private static @Nullable Drawn sheet(Canvas c, Skin skin, WallView view, Rect area, HeatControlColumn.Texts t, List<Hit> hits) {
        return sheet(c, skin, view, area, t, hits, null, null, 1, id -> 0, null);
    }

    private static @Nullable Drawn sheet(Canvas c, Skin skin, WallView view, Rect area, HeatControlColumn.Texts t, List<Hit> hits,
                                         PlantOverlay.@Nullable Pick pick, @Nullable LayoutCache cache, double labelScale,
                                         ToIntFunction<String> directions, SheetPainter.@Nullable HeadCapture arrows) {
        var plant = view.plant();
        if (plant == null || area.w() <= 0 || area.h() <= 0) return null;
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
        return new Drawn(layout, overlay, v);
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

    // ---- Callouts ----

    /** The gaps between a bubble's box and a callout's candidates, nearest first. */
    private static final int[] GAPS = {4, 40};

    /**
     * A callout's box beside the bubble whose canvas box is {@code bubble}, as the overlay places a bubble's label: candidates right,
     * left, below and above it, then at its four corners, at each of {@link #GAPS}. Of those inside {@code area} that meet no callout
     * placed, the first that meets nothing {@code taken} (tiles, bubbles, labels), else the one that overlaps least; where no
     * candidate is inside, the first moved inside. Null where every place meets a callout: a callout never covers another (a small
     * wall shows fewer).
     */
    static @Nullable Rect callout(Rect area, Rect bubble, List<Rect> taken, List<Rect> placed) {
        if (area.w() < CALLOUT_W || area.h() < CALLOUT_H) return null;
        int cx = bubble.x() + bubble.w() / 2, cy = bubble.y() + bubble.h() / 2;
        var candidates = new ArrayList<Rect>();
        for (int gap : GAPS) {
            int right = bubble.right() + gap, left = bubble.x() - gap - CALLOUT_W, below = bubble.bottom() + gap, above = bubble.y() - gap - CALLOUT_H;
            int[][] at = {{right, cy - CALLOUT_H / 2}, {left, cy - CALLOUT_H / 2}, {cx - CALLOUT_W / 2, below}, {cx - CALLOUT_W / 2, above},
                    {right, below}, {left, below}, {right, above}, {left, above}};
            for (var a : at) candidates.add(new Rect(a[0], a[1], CALLOUT_W, CALLOUT_H));
        }
        Rect best = null;
        long least = Long.MAX_VALUE;
        boolean inside = false;
        for (var r : candidates) {
            if (!r.inside(area)) continue;
            inside = true;
            if (overlap(r, placed) > 0) continue;
            long overlap = overlap(r, taken);
            if (overlap == 0) return r;
            if (overlap < least) {
                least = overlap;
                best = r;
            }
        }
        if (best != null || inside) return best;
        var first = candidates.getFirst();
        var moved = new Rect(Math.clamp(first.x(), area.x(), area.right() - CALLOUT_W), Math.clamp(first.y(), area.y(), area.bottom() - CALLOUT_H), CALLOUT_W, CALLOUT_H);
        return overlap(moved, placed) > 0 ? null : moved;
    }

    private static long overlap(Rect r, List<Rect> others) {
        long a = 0;
        for (var b : others) {
            int w = Math.min(r.right(), b.right()) - Math.max(r.x(), b.x()), h = Math.min(r.bottom(), b.bottom()) - Math.max(r.y(), b.y());
            if (w > 0 && h > 0) a += (long) w * h;
        }
        return a;
    }

    /** A dashed leader from the bubble's centre to the nearest point of {@code box}'s edge. */
    private static void leader(Canvas c, int cx, int cy, Rect box, int colour) {
        int tx = Math.clamp(cx, box.x(), box.right() - 1), ty = Math.clamp(cy, box.y(), box.bottom() - 1);
        int steps = Math.max(Math.abs(tx - cx), Math.abs(ty - cy));
        c.batch(() -> {
            for (int i = 0; i <= steps; i++) {
                if (i % 6 >= 3) continue;
                int x = cx + (int) Math.round((tx - cx) * (double) i / Math.max(1, steps)), y = cy + (int) Math.round((ty - cy) * (double) i / Math.max(1, steps));
                c.fill(x, y, x + 1, y + 1, colour);
            }
        });
    }

    // ---- Readouts ----

    /**
     * The readouts in {@code strip}, of equal height with 2 px between them: as many as hold one line each
     * ({@link #LINE_READOUT}), in order.
     */
    static void readouts(Canvas c, Rect strip, List<WallView.Readout> readouts, List<Hit> hits) {
        // A strip too narrow for a tag and its value on one line gives each readout two lines.
        int least = LINE_READOUT;
        for (var r : readouts) if (!oneLine(c.measure(), r, strip.w() - 8)) least = TWO_LINES;
        int n = Math.min(readouts.size(), Math.max(0, (strip.h() + 2) / (least + 2)));
        if (n == 0) return;
        int each = (strip.h() - 2 * (n - 1)) / n;
        for (int i = 0; i < n; i++) readout(c, new Rect(strip.x(), strip.y() + i * (each + 2), strip.w(), each), readouts.get(i), hits);
    }

    /**
     * One readout in {@code r}, in the fullest form its height holds: the tag ID and the mode word, the name, the value at 3× with its
     * unit at 1×, a bar where its instrument has a span (from {@link #FULL} px); without the name, the value at 2× (from
     * {@link #MEDIUM} px); the tag and the value on one line over the bar (from {@link #SMALL} px); one line.
     */
    static void readout(Canvas c, Rect r, WallView.Readout readout, List<Hit> hits) {
        var m = c.measure();
        int frame = readout.tone() == 2 ? Palette.RED : readout.tone() == 3 ? 0xFF8A4A48 : Palette.LINE;
        c.fill(r.x(), r.y(), r.right(), r.bottom(), Palette.PANEL);
        c.outline(r.x(), r.y(), r.w(), r.h(), frame);
        int x = r.x() + 4, w = Math.max(0, r.w() - 8), fh = m.height();
        int valueColour = readout.tone() >= 2 ? 0xFFFF8A80 : readout.tone() == 1 ? Palette.MUTED : Palette.ACCENT;
        int modeColour = readout.tone() >= 2 ? Palette.RED : Palette.TEAL;
        boolean bar = readout.bar();
        String unit = readout.unit().isEmpty() ? "" : " " + readout.unit();
        if (r.h() >= MEDIUM) {
            int y = r.y() + 3;
            head(c, x, y, w, readout, modeColour);
            y += Measure.LINE;
            if (r.h() >= FULL) {
                c.text(m.cut(readout.name(), w), x, y, Palette.MUTED);
                y += Measure.LINE;
            }
            int unitW = m.width(unit);
            float scale = r.h() >= FULL ? 3 : 2;
            while (scale > 1 && m.width(readout.value()) * scale + unitW > w) scale--;
            String value = m.cut(readout.value(), (int) ((w - (scale > 1 ? unitW : 0)) / scale));
            c.text(value, x, y, scale, valueColour);
            int vx = x + (int) Math.ceil(m.width(value) * scale);
            if (!unit.isEmpty() && vx + unitW <= x + w) c.text(unit, vx, y + (int) (fh * scale) - fh, Palette.MUTED);
            if (bar) bar(c, new Rect(x, r.bottom() - 3 - BAR, w, BAR), readout.fraction());
        } else if (!oneLine(m, readout, w) && r.h() >= TWO_LINES) {
            // The tag over the value, each whole where the box is too narrow for both on one line.
            int y = r.y() + 2;
            String value = readout.value() + unit;
            c.text(m.cut(readout.tag(), w), x, y, Palette.TEXT);
            int vw = Math.min(m.width(value), w);
            c.text(m.cut(value, vw), x + w - vw, y + Measure.LINE, valueColour);
            if (bar && r.h() >= TWO_LINES + BAR + 2) bar(c, new Rect(x, r.bottom() - 3 - BAR, w, BAR), readout.fraction());
        } else {
            int y = r.y() + (r.h() >= SMALL ? 3 : Math.max(1, (r.h() - fh) / 2));
            String value = readout.value() + unit;
            int vw = Math.min(m.width(value), w * 2 / 3);
            c.text(m.cut(readout.tag(), Math.max(0, w - vw - 4)), x, y, Palette.TEXT);
            c.text(m.cut(value, vw), x + w - vw, y, valueColour);
            if (bar && r.h() >= SMALL) bar(c, new Rect(x, r.bottom() - 3 - BAR, w, BAR), readout.fraction());
        }
        hits.add(new Hit(r, Kind.READOUT, readout.key()));
    }

    /** A readout's height from which it shows its name and its value at 3×; at 2× without the name; the tag and value over the bar. */
    public static final int FULL = 60, MEDIUM = 38, SMALL = 22;

    /** A readout's height for its tag over its value. */
    static final int TWO_LINES = 22;

    /** Whether readout {@code r}'s tag and value with its unit stand whole on one line {@code w} px wide. */
    private static boolean oneLine(Measure m, WallView.Readout r, int w) {
        return m.width(r.tag()) + 4 + m.width(r.value() + (r.unit().isEmpty() ? "" : " " + r.unit())) <= w;
    }

    /** The tag ID left and the mode word right on one line. */
    private static void head(Canvas c, int x, int y, int w, WallView.Readout readout, int modeColour) {
        var m = c.measure();
        // The tag whole where it can: the mode word takes what is left of the line, at least half of it.
        int mw = readout.mode().isEmpty() ? 0 : Math.min(m.width(readout.mode()), Math.max(w / 2, w - m.width(readout.tag()) - 4));
        c.text(m.cut(readout.tag(), Math.max(0, w - mw - (mw > 0 ? 4 : 0))), x, y, Palette.TEXT);
        if (mw > 0) c.text(m.cut(readout.mode(), mw), x + w - mw, y, modeColour);
    }

    /** The span's bar: its track, filled to the value, a mark at the value. */
    private static void bar(Canvas c, Rect r, double fraction) {
        if (r.w() < 4) return;
        double f = Math.clamp(fraction, 0, 1);
        int at = r.x() + (int) Math.round(f * (r.w() - 2));
        c.fill(r.x(), r.y(), r.right(), r.bottom(), TRACK);
        c.fill(r.x(), r.y() + 1, at, r.bottom() - 1, Palette.TEAL_FILL);
        c.fill(at, r.y(), at + 2, r.bottom(), Palette.TEXT);
    }
}
