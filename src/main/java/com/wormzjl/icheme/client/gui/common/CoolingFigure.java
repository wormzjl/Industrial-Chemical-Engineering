package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** A longitudinal section with selectable process connections and, for a tower, the basin. */
public final class CoolingFigure {
    public static final String BASIN = "inventory";
    private static final int STEEL = 0xFF344650, EDGE = 0xFF718A98, BORE = 0xFF1A242A, WATER = 0xFF639EDA;
    private static final int BASIN_LEFT = -36, BASIN_RIGHT = 36, BASIN_TOP = 29, BASIN_BOTTOM = 44;

    public enum Kind { AIR_COOLER, INDUCED_TOWER, NATURAL_TOWER }
    public enum Flow { UNAVAILABLE, IDLE, IN, OUT, BOTH }

    public record Connection(String key, boolean inlet, Flow flow, List<String> tooltip) {
        public Connection { tooltip = List.copyOf(tooltip); }
    }

    public record Instrument(String tag, List<String> tooltip) {
        public Instrument { tooltip = List.copyOf(tooltip); }
    }

    public record Input(Kind kind, List<Connection> connections, double basinFill, List<String> basinTip,
                        @Nullable Instrument levelTransmitter, boolean airMoving) {
        public Input {
            connections = List.copyOf(connections);
            basinTip = List.copyOf(basinTip);
        }
    }

    private record Frame(int centerX, int centerY, double scale) {
        int x(int local) { return centerX + (int) Math.round(local * scale); }
        int y(int local) { return centerY + (int) Math.round(local * scale); }
        Rect box(int left, int top, int right, int bottom) {
            return new Rect(x(left), y(top), x(right) - x(left), y(bottom) - y(top));
        }
    }

    private record Port(Connection connection, int x, int y, int rootX, int rootY, int outwardX, int outwardY) {
        boolean contains(double px, double py) { return Math.abs(px - x) <= 6 && Math.abs(py - y) <= 6; }
    }

    private record Tag(Instrument instrument, Rect box, int tapX, int tapY) {}

    public static final class Layout {
        private final Rect area;
        private final Input input;
        private final Frame frame;
        private final List<Port> ports;
        private final @Nullable Tag levelTransmitter;
        private final @Nullable Rect basin;

        private Layout(Rect area, Input input, Frame frame, List<Port> ports, @Nullable Tag levelTransmitter, @Nullable Rect basin) {
            this.area = area;
            this.input = input;
            this.frame = frame;
            this.ports = ports;
            this.levelTransmitter = levelTransmitter;
            this.basin = basin;
        }

        public Rect area() { return area; }

        public @Nullable String hit(double x, double y) {
            if (!area.contains(x, y)) return null;
            var port = portAt(x, y);
            if (port != null) return port.connection().key();
            return basin != null && basin.contains(x, y) ? BASIN : null;
        }

        public List<String> tip(double x, double y) {
            if (!area.contains(x, y)) return List.of();
            var port = portAt(x, y);
            if (port != null) return port.connection().tooltip();
            if (levelTransmitter != null && levelTransmitter.box().contains(x, y))
                return levelTransmitter.instrument().tooltip();
            return basin != null && basin.contains(x, y) ? input.basinTip() : List.of();
        }

        private @Nullable Port portAt(double x, double y) {
            for (var port : ports) if (port.contains(x, y)) return port;
            return null;
        }
    }

    private CoolingFigure() {}

    public static Layout layout(Rect area, Input input, Measure measure) {
        int tagHeight = input.levelTransmitter() == null ? 0 : measure.height() + 5;
        double scale = Math.max(0, Math.min(1, Math.min((area.w() - 16) / 94.0, (area.h() - tagHeight - 8) / 96.0)));
        var frame = new Frame(area.x() + area.w() / 2, area.y() + (area.h() - tagHeight) / 2, scale);
        if (scale < .4) return new Layout(area, input, frame, List.of(), null, null);

        var ports = new ArrayList<Port>();
        for (var connection : input.connections()) ports.add(port(input.kind(), frame, connection));
        var tag = input.levelTransmitter() == null ? null : tag(frame, input.levelTransmitter(), measure);
        if (tag != null && !tag.box().inside(area)) tag = null;
        var basin = input.kind() == Kind.AIR_COOLER ? null : frame.box(BASIN_LEFT, BASIN_TOP, BASIN_RIGHT, BASIN_BOTTOM);
        return new Layout(area, input, frame, ports, tag, basin);
    }

    private static Port port(Kind kind, Frame frame, Connection connection) {
        if (kind == Kind.AIR_COOLER) {
            int x = frame.x(connection.inlet() ? -28 : 29);
            return connection.inlet() ? new Port(connection, x, frame.y(-29), x, frame.y(-10), 0, -1)
                    : new Port(connection, x, frame.y(22), x, frame.y(3), 0, 1);
        }
        if (connection.inlet()) {
            int y = frame.y(kind == Kind.NATURAL_TOWER ? 5 : -11);
            return new Port(connection, frame.x(-47), y, frame.x(-27), y, -1, 0);
        }
        int y = frame.y(36);
        return new Port(connection, frame.x(47), y, frame.x(BASIN_RIGHT - 1), y, 1, 0);
    }

    private static Tag tag(Frame frame, Instrument instrument, Measure measure) {
        int height = measure.height() + 2;
        int width = measure.width(instrument.tag()) + 6;
        int x = frame.x(20);
        int top = frame.y(BASIN_BOTTOM) + 4;
        return new Tag(instrument, new Rect(x - width / 2, top, width, height), x, frame.y(BASIN_BOTTOM - 2));
    }

    public static void draw(Canvas canvas, Layout layout, @Nullable String selectedKey) {
        if (layout.frame.scale() < .4) return;
        canvas.clip(layout.area);
        canvas.batch(() -> {
            var sketch = new Sketch(canvas, layout.frame);
            var input = layout.input;
            int air = input.airMoving() ? Palette.ACCENT : Palette.LINE;
            switch (input.kind()) {
                case AIR_COOLER -> sketch.airCooler(air);
                case INDUCED_TOWER -> sketch.inducedTower(air);
                case NATURAL_TOWER -> sketch.naturalTower(air);
            }
            if (layout.basin != null) sketch.basin(layout.basin, input.basinFill(), BASIN.equals(selectedKey));
            for (var port : layout.ports) drawPort(canvas, port, port.connection().key().equals(selectedKey));
            if (layout.levelTransmitter != null) drawTag(canvas, layout.levelTransmitter);
        });
        canvas.unclip();
    }

    private static void drawPort(Canvas c, Port port, boolean selected) {
        var flow = port.connection().flow();
        int ink = selected ? Palette.TEXT : switch (flow) {
            case UNAVAILABLE -> EDGE;
            case IDLE -> Palette.MUTED;
            case IN, OUT, BOTH -> Palette.ACCENT;
        };
        int x = port.x(), y = port.y(), dx = port.outwardX(), dy = port.outwardY();
        if (dx == 0) c.vLine(x, port.rootY(), y, ink);
        else c.hLine(port.rootX(), x, y, ink);
        if (flow == Flow.IN || flow == Flow.BOTH) arrow(c, x - 5 * dx, y - 5 * dy, -dx, -dy, ink);
        if (flow == Flow.OUT || flow == Flow.BOTH) arrow(c, x, y, dx, dy, ink);
        if (flow == Flow.UNAVAILABLE || flow == Flow.IDLE) {
            c.outline(x - 2, y - 2, 5, 5, ink);
            if (flow == Flow.UNAVAILABLE) c.fill(x - 1, y - 1, x + 2, y + 2, BORE);
        }
        if (selected) c.outline(x - 5, y - 5, 11, 11, Palette.ACCENT);
    }

    private static void arrow(Canvas c, int x, int y, int dx, int dy, int ink) {
        square(c, x, y, ink);
        square(c, x - dx - dy, y - dy + dx, ink);
        square(c, x - dx + dy, y - dy - dx, ink);
        square(c, x - 2 * dx - 2 * dy, y - 2 * dy + 2 * dx, ink);
        square(c, x - 2 * dx + 2 * dy, y - 2 * dy - 2 * dx, ink);
    }

    private static void square(Canvas c, int x, int y, int ink) { c.fill(x, y, x + 1, y + 1, ink); }

    private static void drawTag(Canvas c, Tag tag) {
        var b = tag.box();
        c.vLine(tag.tapX(), tag.tapY(), b.y(), Palette.MUTED);
        c.fill(b.x(), b.y(), b.right(), b.bottom(), BORE);
        c.outline(b.x(), b.y(), b.w(), b.h(), EDGE);
        c.text(tag.instrument().tag(), b.x() + 3, b.y() + 1, Palette.TEXT);
    }

    private record Sketch(Canvas canvas, Frame frame) {
        void body(int left, int top, int right, int bottom, int fill, int stroke) {
            var box = frame.box(left, top, right, bottom);
            canvas.fill(box.x(), box.y(), box.right(), box.bottom(), fill);
            canvas.outline(box.x(), box.y(), box.w(), box.h(), stroke);
        }

        void horizontal(int left, int right, int y, int ink) {
            canvas.hLine(frame.x(left), frame.x(right), frame.y(y), ink);
        }

        void vertical(int x, int top, int bottom, int ink) {
            canvas.vLine(frame.x(x), frame.y(top), frame.y(bottom), ink);
        }

        void up(int x, int top, int bottom, int air) {
            vertical(x, top, bottom, air);
            arrow(canvas, frame.x(x), frame.y(top), 0, -1, air);
        }

        void airCooler(int air) {
            // The process enters above the front header and leaves beneath the rear header.
            body(-35, -11, 36, 5, STEEL, EDGE);
            body(-35, -11, -25, 5, BORE, EDGE);
            body(25, -11, 36, 5, BORE, EDGE);
            for (int y = -7; y <= 1; y += 4) horizontal(-24, 24, y, Palette.MUTED);
            for (int x = -20; x < 24; x += 5) vertical(x, -9, 4, EDGE);
            body(-25, 5, 24, 14, STEEL, EDGE);
            body(-21, 14, 20, 21, BORE, EDGE);
            horizontal(-18, 17, 17, Palette.MUTED);
            horizontal(-37, 38, 39, Palette.LINE);
            vertical(-30, 5, 39, EDGE);
            vertical(31, 5, 39, EDGE);
            for (int x : new int[]{-11, 10}) {
                up(x, -29, -15, air);
                up(x, 24, 35, air);
            }
        }

        void inducedTower(int air) {
            body(-31, -25, 31, BASIN_TOP, STEEL, EDGE);
            body(-22, -35, 22, -25, BORE, EDGE);
            horizontal(-18, 18, -30, Palette.MUTED);
            spray(-11);
            fillPack(-26, 26, 1, 12);
            for (int y = 17; y <= 25; y += 4) {
                horizontal(-31, -22, y, Palette.MUTED);
                horizontal(22, 31, y, Palette.MUTED);
            }
            up(0, -46, -35, air);
            up(0, 16, 27, air);
        }

        void naturalTower(int air) {
            int top = frame.y(-39), bottom = frame.y(18), axis = frame.x(0);
            for (int y = top; y <= bottom; y++) {
                double height = (double) (bottom - y) / (bottom - top);
                int half = Math.max(1, frame.x((int) Math.round(21 + 9 * Math.pow(1 - height / .68, 2))) - axis);
                canvas.hLine(axis - half, axis + half, y, STEEL);
                square(canvas, axis - half, y, EDGE);
                square(canvas, axis + half, y, EDGE);
            }
            horizontal(-23, 23, -39, EDGE);
            spray(5);
            fillPack(-24, 24, 13, 18);
            for (int x : new int[]{-28, -19, 19, 28}) vertical(x, 18, BASIN_TOP, EDGE);
            up(0, -47, -24, air);
            up(0, -17, 0, air);
            for (int edge : new int[]{-35, 35}) {
                int tip = edge < 0 ? -15 : 15;
                horizontal(edge, tip, 24, air);
                arrow(canvas, frame.x(tip), frame.y(24), edge < 0 ? 1 : -1, 0, air);
            }
        }

        void spray(int y) {
            horizontal(-27, 22, y, Palette.MUTED);
            for (int x = -18; x <= 18; x += 9) {
                vertical(x, y, y + 4, Palette.MUTED);
                square(canvas, frame.x(x - 2), frame.y(y + 6), WATER);
                square(canvas, frame.x(x + 2), frame.y(y + 6), WATER);
            }
        }

        void fillPack(int left, int right, int top, int bottom) {
            body(left, top, right, bottom, BORE, EDGE);
            for (int x = left + 4; x < right; x += 4) vertical(x, top, bottom, Palette.LINE);
        }

        void basin(Rect box, double share, boolean selected) {
            canvas.fill(box.x(), box.y(), box.right(), box.bottom(), BORE);
            if (Double.isFinite(share) && share > 0) {
                int bottom = box.bottom() - 1;
                int depth = Math.max(1, (int) Math.round(Math.min(1, share) * (box.h() - 2)));
                canvas.fill(box.x() + 1, bottom - depth, box.right() - 1, bottom, WATER);
            }
            canvas.outline(box.x(), box.y(), box.w(), box.h(), selected ? Palette.ACCENT : EDGE);
        }
    }
}
