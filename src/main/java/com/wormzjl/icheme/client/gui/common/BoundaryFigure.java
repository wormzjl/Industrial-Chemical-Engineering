package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** Boundary equipment and its attached process pipes, drawn inside the Overview glass. */
public final class BoundaryFigure {
    private static final int SHELL = 0xFF647B88, STEEL = 0xFF344650, BORE = 0xFF1A242A;
    private static final int BRICK = 0xFF513D36, MORTAR = 0xFF8D7165, WATER = 0xFF9ACDF2;

    public enum Kind {
        GENERATOR, VOID, GAS_INTAKE, WATER_INTAKE, LIQUID_HOPPER, WASTE_OUTFALL, FLARE, STEEL_CHIMNEY, BRICK_CHIMNEY;

        private boolean stack() {
            return this == FLARE || this == STEEL_CHIMNEY || this == BRICK_CHIMNEY;
        }
    }

    public enum Face { NORTH, EAST, SOUTH, WEST, UP, DOWN }
    public enum Flow { UNAVAILABLE, IDLE, IN, OUT, BOTH }

    public record Connection(String key, Face face, Flow flow, String label, List<String> tooltip) {
        public Connection { tooltip = List.copyOf(tooltip); }
    }

    public record Instrument(String label, List<String> tooltip) {
        public Instrument { tooltip = List.copyOf(tooltip); }
    }

    public record Input(Kind kind, List<Connection> connections, List<Instrument> instruments,
                        boolean active, List<String> activityTip) {
        public Input {
            connections = List.copyOf(connections);
            instruments = List.copyOf(instruments);
            activityTip = List.copyOf(activityTip);
        }
    }

    private record Frame(int x, int y, double scale) {
        private int px(int u) { return x + (int) Math.round(u * scale); }
        private int py(int v) { return y + (int) Math.round(v * scale); }

        private Rect box(int left, int top, int right, int bottom) {
            return new Rect(px(left), py(top), px(right) - px(left), py(bottom) - py(top));
        }
    }

    private record Port(Connection connection, int x, int y, int rootX, int rootY,
                        int dx, int dy, @Nullable Rect caption) {
        private boolean contains(double mx, double my) {
            return (Math.abs(mx - x) <= 5 && Math.abs(my - y) <= 5)
                    || (caption != null && caption.contains(mx, my));
        }
    }

    private record Label(String text, Rect box, List<String> tooltip) {}

    public static final class Layout {
        private final Rect area;
        private final Input input;
        private final Frame frame;
        private final List<Port> ports;
        private final List<Label> instruments;
        private final Rect indicator;

        private Layout(Rect area, Input input, Frame frame, List<Port> ports, List<Label> instruments, Rect indicator) {
            this.area = area;
            this.input = input;
            this.frame = frame;
            this.ports = ports;
            this.instruments = instruments;
            this.indicator = indicator;
        }

        /** Only pipe connections select composition. Atmospheric releases, supplies and instruments use hovers. */
        public @Nullable String hit(double x, double y) {
            Port port = portAt(x, y);
            return port == null ? null : port.connection().key();
        }

        public List<String> tip(double x, double y) {
            Port port = portAt(x, y);
            if (port != null) return port.connection().tooltip();
            for (var instrument : instruments) if (instrument.box().contains(x, y)) return instrument.tooltip();
            return indicator.contains(x, y) ? input.activityTip() : List.of();
        }

        private @Nullable Port portAt(double x, double y) {
            if (!area.contains(x, y)) return null;
            for (var port : ports) if (port.contains(x, y)) return port;
            return null;
        }
    }

    private BoundaryFigure() {}

    public static Layout layout(Rect area, Input input, Measure measure) {
        int instrumentHeight = input.instruments().isEmpty() ? 0 : measure.height() + 5;
        double scale = Math.max(0, Math.min(1, Math.min((area.w() - 26) / 64.0,
                (area.h() - instrumentHeight - 4) / 92.0)));
        var frame = new Frame(area.x() + area.w() / 2, area.y() + (area.h() - instrumentHeight) / 2, scale);
        if (scale < .4) return new Layout(area, input, frame, List.of(), List.of(), new Rect(area.x(), area.y(), 0, 0));

        var ports = new ArrayList<Port>();
        for (var connection : input.connections()) ports.add(port(area, input.kind(), connection, frame, measure));
        var instruments = instrumentLabels(area, input.instruments(), frame.py(46) + 2, measure);
        Rect indicator = switch (input.kind()) {
            case GAS_INTAKE, LIQUID_HOPPER -> frame.box(-17, -41, 17, -13);
            case WATER_INTAKE, WASTE_OUTFALL -> frame.box(-19, 12, 19, 40);
            case FLARE, STEEL_CHIMNEY, BRICK_CHIMNEY -> frame.box(-18, -46, 18, -19);
            default -> frame.box(-16, -14, 16, 14);
        };
        return new Layout(area, input, frame, ports, instruments, indicator);
    }

    private static Port port(Rect area, Kind kind, Connection connection, Frame f, Measure measure) {
        int base = kind.stack() ? 24 : 0;
        int halfWidth = kind == Kind.BRICK_CHIMNEY ? 14 : kind.stack() ? 11 : 18;
        int rootX = 0, rootY = base, x = 0, y = base, dx = 0, dy = 0;
        switch (connection.face()) {
            case EAST -> { rootX = halfWidth; x = 35; dx = 1; }
            case WEST -> { rootX = -halfWidth; x = -35; dx = -1; }
            case NORTH -> { rootX = halfWidth - 5; rootY = base - 8; x = 30; y = base - 18; dx = 1; }
            case SOUTH -> { rootX = 5 - halfWidth; rootY = base + 7; x = -30; y = base + 18; dx = -1; }
            case UP -> { rootX = x = -11; rootY = kind.stack() ? base - 6 : -14; y = -40; dy = -1; }
            case DOWN -> { rootX = x = 11; rootY = kind.stack() ? base + 8 : 13; y = 43; dy = 1; }
        }
        int tipX = f.px(x), tipY = f.py(y);
        int width = measure.width(connection.label());
        int labelX = dx < 0 ? tipX - 6 - width : tipX + 6;
        int labelY = tipY - measure.height() / 2;
        var caption = new Rect(labelX, labelY, width, measure.height());
        return new Port(connection, tipX, tipY, f.px(rootX), f.py(rootY), dx, dy,
                width > 0 && caption.inside(area) ? caption : null);
    }

    private static List<Label> instrumentLabels(Rect area, List<Instrument> instruments, int y, Measure measure) {
        if (instruments.isEmpty()) return List.of();
        int width = instruments.stream().mapToInt(i -> measure.width(i.label()) + 10).sum() - 4;
        if (width > area.w() - 4) {
            var text = "+" + instruments.size();
            var lines = instruments.stream().flatMap(i -> i.tooltip().stream()).toList();
            return List.of(new Label(text, new Rect(area.x() + (area.w() - measure.width(text) - 6) / 2,
                    y, measure.width(text) + 6, measure.height() + 2), lines));
        }
        var result = new ArrayList<Label>();
        int x = area.x() + (area.w() - width) / 2;
        for (var item : instruments) {
            int labelWidth = measure.width(item.label()) + 6;
            var box = new Rect(x, y, labelWidth, measure.height() + 2);
            result.add(new Label(item.label(), box, item.tooltip()));
            x += labelWidth + 4;
        }
        return result;
    }

    public static void draw(Canvas canvas, Layout layout, @Nullable String selectedKey) {
        if (layout.frame.scale() < .4) return;
        canvas.clip(layout.area);
        canvas.batch(() -> {
            var sketch = new Sketch(canvas, layout.frame);
            var kind = layout.input.kind();
            boolean active = layout.input.active();
            int signal = active ? Palette.ACCENT : Palette.MUTED;
            switch (kind) {
                case GENERATOR -> sketch.boundary(false, signal);
                case VOID -> sketch.boundary(true, signal);
                case GAS_INTAKE -> sketch.gasIntake(signal);
                case WATER_INTAKE -> sketch.waterIntake(active ? WATER : SHELL);
                case LIQUID_HOPPER -> sketch.hopper(active ? WATER : SHELL);
                case WASTE_OUTFALL -> sketch.outfall(active ? WATER : SHELL);
                case FLARE -> sketch.steel(true, active);
                case STEEL_CHIMNEY -> sketch.steel(false, active);
                case BRICK_CHIMNEY -> sketch.brick(active);
            }
            for (var port : layout.ports) drawPort(canvas, port, port.connection().key().equals(selectedKey));
            for (var instrument : layout.instruments) {
                Rect box = instrument.box();
                canvas.outline(box.x(), box.y(), box.w(), box.h(), SHELL);
                canvas.text(instrument.text(), box.x() + 3, box.y() + 1, Palette.ACCENT);
            }
        });
        canvas.unclip();
    }

    private static void drawPort(Canvas c, Port port, boolean selected) {
        var flow = port.connection().flow();
        int ink = selected ? Palette.TEXT : switch (flow) {
            case UNAVAILABLE -> SHELL;
            case IDLE -> Palette.MUTED;
            case IN, OUT, BOTH -> Palette.ACCENT;
        };
        int x = port.x(), y = port.y(), dx = port.dx(), dy = port.dy();
        c.hLine(port.rootX(), x, y, ink);
        if (port.rootY() != y) c.vLine(port.rootX(), port.rootY(), y, ink);
        c.fill(port.rootX() - 1, port.rootY() - 1, port.rootX() + 2, port.rootY() + 2, ink);
        if (flow == Flow.OUT || flow == Flow.BOTH) arrow(c, x, y, dx, dy, ink);
        if (flow == Flow.IN || flow == Flow.BOTH) arrow(c, x - dx * 6, y - dy * 6, -dx, -dy, ink);
        if (flow == Flow.UNAVAILABLE) c.outline(x - 2, y - 2, 5, 5, ink);
        if (flow == Flow.IDLE) c.fill(x - 1, y - 1, x + 2, y + 2, ink);
        if (selected) c.outline(x - 4, y - 4, 9, 9, Palette.ACCENT);
        if (port.caption() != null) c.text(port.connection().label(), port.caption().x(), port.caption().y(), ink);
    }

    private static void arrow(Canvas c, int x, int y, int dx, int dy, int ink) {
        for (int step = 0; step < 3; step++) {
            int pointX = x - dx * step, pointY = y - dy * step;
            if (dx == 0) c.hLine(pointX - step, pointX + step, pointY, ink);
            else c.fill(pointX, pointY - step, pointX + 1, pointY + step + 1, ink);
        }
    }

    private record Sketch(Canvas c, Frame f) {
        private void fill(int left, int top, int right, int bottom, int ink) {
            Rect box = f.box(left, top, right, bottom);
            if (box.w() > 0 && box.h() > 0) c.fill(box.x(), box.y(), box.right(), box.bottom(), ink);
        }

        private void shell(int left, int top, int right, int bottom, int fill) {
            fill(left, top, right, bottom, fill);
            Rect box = f.box(left, top, right, bottom);
            c.outline(box.x(), box.y(), box.w(), box.h(), SHELL);
        }

        private void line(int left, int right, int y, int ink) {
            c.hLine(f.px(left), f.px(right), f.py(y), ink);
        }

        private void vertical(int x, int top, int bottom, int ink) {
            c.vLine(f.px(x), f.py(top), f.py(bottom), ink);
        }

        private void arrowAt(int x, int y, int dx, int dy, int ink) {
            arrow(c, f.px(x), f.py(y), dx, dy, ink);
        }

        private void boundary(boolean sink, int ink) {
            shell(-18, -14, 19, 15, STEEL);
            fill(-14, -10, 15, 11, BORE);
            int direction = sink ? 1 : -1;
            vertical(0, -8, 8, ink);
            arrowAt(0, direction * 5, 0, direction, ink);
            line(-7, 7, direction * (sink ? 9 : -9), SHELL);
        }

        private void gasIntake(int ink) {
            shell(-18, -14, 19, 15, STEEL);
            fill(-14, -10, 15, 11, BORE);
            for (int y = -6; y <= 6; y += 4) line(-10, 10, y, SHELL);
            line(-7, 11, -32, ink);
            line(-7, 7, -27, ink);
            arrowAt(0, -18, 0, 1, ink);
        }

        private void waterIntake(int ink) {
            shell(-18, -14, 19, 14, STEEL);
            shell(-8, -4, 9, 20, BORE);
            for (int x = -5; x <= 5; x += 5) vertical(x, 2, 13, SHELL);
            arrowAt(0, 24, 0, -1, ink);
            waterLine(30, ink);
            waterLine(35, ink);
        }

        private void hopper(int ink) {
            shell(-18, -2, 19, 15, STEEL);
            for (int y = f.py(-19), end = f.py(-3); y <= end; y++) {
                int half = Math.max(3, f.px(5) - f.x() + (end - y) * 2 / 3);
                c.hLine(f.x() - half, f.x() + half, y, BORE);
                c.fill(f.x() - half, y, f.x() - half + 1, y + 1, SHELL);
                c.fill(f.x() + half, y, f.x() + half + 1, y + 1, SHELL);
            }
            line(-17, 17, -20, SHELL);
            vertical(1, -33, -9, ink);
            arrowAt(1, -8, 0, 1, ink);
        }

        private void outfall(int ink) {
            shell(-18, -14, 19, 14, STEEL);
            shell(-9, -6, 9, 17, BORE);
            fill(-8, 14, 8, 18, BORE);
            vertical(-2, 14, 28, ink);
            arrowAt(-2, 29, 0, 1, ink);
            line(-18, 18, 35, SHELL);
        }

        private void steel(boolean flare, boolean active) {
            int half = flare ? 5 : 8;
            shell(-half, -23, half + 1, 23, STEEL);
            fill(-2, -22, 3, 24, BORE);
            shell(-11, 17, 12, 33, STEEL);
            line(-17, 17, 33, SHELL);
            shell(-half - 2, -26, half + 3, -20, BORE);
            for (int y : new int[]{-14, 2, 17}) line(-half, half, y, SHELL);
            if (!flare) {
                line(-13, 13, -17, SHELL);
                plume(active);
                return;
            }
            vertical(half + 4, -29, -15, SHELL);
            if (active) {
                fill(-4, -33, 5, -27, Palette.WARN);
                fill(-3, -37, 4, -33, Palette.WARN);
                fill(-1, -41, 3, -37, Palette.WARN);
                fill(1, -44, 3, -41, Palette.WARN);
                fill(-1, -34, 2, -28, Palette.TEXT);
            }
        }

        private void brick(boolean active) {
            int top = f.py(-26), bottom = f.py(32);
            for (int y = top; y <= bottom; y++) {
                int half = f.px(9) - f.x() + (y - top) / 8;
                c.hLine(f.x() - half, f.x() + half, y, BRICK);
                c.fill(f.x() - half, y, f.x() - half + 1, y + 1, MORTAR);
                c.fill(f.x() + half, y, f.x() + half + 1, y + 1, MORTAR);
            }
            int course = 0;
            for (int y = -18; y <= 27; y += 6) {
                int half = 9 + (y + 26) / 9;
                line(-half + 1, half - 1, y, MORTAR);
                for (int x = -half + 4 + course % 2 * 3; x < half; x += 6)
                    vertical(x, y - 5, y, MORTAR);
                course++;
            }
            shell(-12, -28, 13, -23, BORE);
            line(-19, 19, 33, MORTAR);
            plume(active);
        }

        private void plume(boolean active) {
            if (!active) return;
            vertical(0, -40, -29, Palette.MUTED);
            arrowAt(0, -42, 0, -1, Palette.MUTED);
            line(5, 9, -36, SHELL);
            line(-9, -6, -32, SHELL);
        }

        private void waterLine(int y, int ink) {
            for (int x = -16; x < 16; x += 8) {
                line(x, x + 3, y, ink);
                line(x + 4, x + 7, y + 2, ink);
            }
        }
    }
}
