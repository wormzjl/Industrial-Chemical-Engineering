package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter;
import com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter.Look;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** The furnace Overview's two coil passes, absorbed duty and physical connection markers. */
public final class FurnaceFigure {
    private static final List<Role> PROCESS = List.of(Role.CONVECTION_INLET, Role.CONVECTION_OUTLET,
            Role.RADIANT_INLET, Role.RADIANT_OUTLET);
    private static final Look STEEL = new Look(FlowsheetPainter.BODY, Palette.LINE, Palette.TEXT);
    private static final Look REFRACTORY = new Look(0xFF3C3531, Palette.LINE, Palette.TEXT);
    private static final int COIL = 0xFF8DABB8;
    private static final int HIT = 6;
    private static final int FRAME_MARGIN = 2 * HIT + 2, SHAPE_WIDTH = 84, SHAPE_HEIGHT = 92;
    private static final double MIN_SCALE = .4;
    private static final int MIN_FRAME_WIDTH = FRAME_MARGIN + (int) Math.ceil(SHAPE_WIDTH * MIN_SCALE);
    private static final int MIN_FRAME_HEIGHT = FRAME_MARGIN + (int) Math.ceil(SHAPE_HEIGHT * MIN_SCALE);
    private static final int SIDE_READOUT_WIDTH = 62;

    public enum Flow {
        UNAVAILABLE, IDLE, IN, OUT;

        /** Converts accepted signed passage flow into direction at the connection. */
        public static Flow at(Role role, double signedMassFlow) {
            if (signedMassFlow == 0) return IDLE;
            boolean inlet = role == Role.CONVECTION_INLET || role == Role.RADIANT_INLET || role == Role.FUEL;
            return inlet == (signedMassFlow > 0) ? IN : OUT;
        }
    }

    public record Connection(Role role, Flow flow, List<String> tooltip) {
        public Connection { tooltip = List.copyOf(tooltip); }
    }

    /** A coil's section name, formatted absorbed duty and share of combined duty. */
    public record CoilReading(String label, String duty, String share) {}

    /** A missing kind uses a generic furnace silhouette until the placed shape is known. */
    public record Input(@Nullable Kind kind, List<Connection> connections,
                        @Nullable CoilReading convection, @Nullable CoilReading radiant) {
        public Input { connections = List.copyOf(connections); }

        public Input(@Nullable Kind kind, List<Connection> connections) {
            this(kind, connections, null, null);
        }
    }

    private record Frame(int x, int y, double scale) {
        int x(int point) { return x + (int) Math.round(point * scale); }
        int y(int point) { return y + (int) Math.round(point * scale); }
    }

    private record Port(Connection connection, int rootX, int rootY, int x, int y) {}

    private record Readout(List<String> names, List<String> values) {
        int height() { return (names.size() + values.size()) * Measure.LINE; }

        void place(List<Caption> captions, int centerX, int top, Measure measure) {
            int y = top;
            for (String name : names) {
                captions.add(new Caption(name, centerX - measure.width(name) / 2, y, Palette.MUTED));
                y += Measure.LINE;
            }
            for (String value : values) {
                captions.add(new Caption(value, centerX - measure.width(value) / 2, y, Palette.TEXT));
                y += Measure.LINE;
            }
        }
    }

    private record Caption(String text, int x, int y, int colour) {}

    public static final class Layout {
        private final Rect area;
        private final Frame frame;
        private final boolean cabin;
        private final List<Port> ports;
        private final List<Caption> captions;

        private Layout(Rect area, Frame frame, boolean cabin, List<Port> ports, List<Caption> captions) {
            this.area = area;
            this.frame = frame;
            this.cabin = cabin;
            this.ports = List.copyOf(ports);
            this.captions = List.copyOf(captions);
        }

        public Rect area() { return area; }

        /** The connection under this point, keyed by its nozzle role. */
        public @Nullable String hit(double x, double y) {
            var port = portAt(x, y);
            return port == null ? null : port.connection().role().name();
        }

        public List<String> tip(double x, double y) {
            var port = portAt(x, y);
            return port == null ? List.of() : port.connection().tooltip();
        }

        private @Nullable Port portAt(double x, double y) {
            if (!area.contains(x, y)) return null;
            Port closest = null;
            double nearest = Double.POSITIVE_INFINITY;
            for (var port : ports) {
                double dx = x - frame.x(port.x()), dy = y - frame.y(port.y());
                if (Math.abs(dx) > HIT || Math.abs(dy) > HIT) continue;
                double distance = dx * dx + dy * dy;
                if (distance < nearest) {
                    closest = port;
                    nearest = distance;
                }
            }
            return closest;
        }
    }

    private FurnaceFigure() {}

    /** The two process passes in order, followed by any fuel nozzle and stack mouth shown by the placed design. */
    public static List<Role> roles(@Nullable EquipmentShape shape) {
        if (shape == null) return PROCESS;
        var nozzles = shape.nozzles();
        var roles = new ArrayList<Role>(6);
        for (var role : PROCESS) {
            if (nozzles.stream().anyMatch(nozzle -> nozzle.role() == role)) roles.add(role);
        }
        if (nozzles.stream().anyMatch(nozzle -> nozzle.role() == Role.FUEL)) roles.add(Role.FUEL);
        if (ShapeRasterizer.marks(shape).keySet().stream().anyMatch(name -> name.startsWith("stack_top_")))
            roles.add(Role.FLUE_GAS);
        return List.copyOf(roles);
    }

    public static Layout layout(Rect area, Input input, Measure measure) {
        var captions = new ArrayList<Caption>();
        Rect drawing = placeReadouts(area, input, measure, captions);
        double scale = Math.min(wideScale(drawing.w()), (drawing.h() - FRAME_MARGIN) / (double) SHAPE_HEIGHT);
        var frame = new Frame(drawing.x() + drawing.w() / 2, drawing.y() + drawing.h() / 2, scale);
        boolean cabin = input.kind() == Kind.CABIN_HEATER;
        var ports = new ArrayList<Port>();
        if (scale >= MIN_SCALE) {
            int radiant = cabin ? 29 : 21;
            int convection = cabin ? 22 : 16;
            for (var connection : input.connections()) {
                var port = switch (connection.role()) {
                    case CONVECTION_INLET -> new Port(connection, -convection, -18, -42, -18);
                    case CONVECTION_OUTLET -> new Port(connection, convection, -9, 42, -9);
                    case RADIANT_INLET -> new Port(connection, radiant, 8, 42, 8);
                    case RADIANT_OUTLET -> new Port(connection, -radiant, 28, -42, 28);
                    case FUEL -> new Port(connection, 0, 42, -42, 42);
                    case FLUE_GAS -> new Port(connection, 0, -36, 0, -46);
                    default -> throw new IllegalArgumentException("Unexpected furnace connection " + connection.role());
                };
                ports.add(port);
            }
        }
        return new Layout(area, frame, cabin, ports, captions);
    }

    private static double wideScale(int width) {
        return Math.min(1, (width - FRAME_MARGIN) / (double) SHAPE_WIDTH);
    }

    /** Reserve separate text space so no caption can cover a port's hit target. */
    private static Rect placeReadouts(Rect area, Input input, Measure measure, List<Caption> captions) {
        if (input.convection() == null && input.radiant() == null) return area;
        if (area.w() < MIN_FRAME_WIDTH || area.h() < MIN_FRAME_HEIGHT) return area;

        int centerX = area.x() + area.w() / 2;
        var convection = readout(input.convection(), area.w() - 2, measure, false);
        var radiant = readout(input.radiant(), area.w() - 2, measure, false);
        int drawingSpace = area.h() - convection.height() - radiant.height();
        if (drawingSpace >= MIN_FRAME_HEIGHT) {
            int drawingHeight = Math.min(drawingSpace, FRAME_MARGIN + (int) Math.ceil(SHAPE_HEIGHT * wideScale(area.w())));
            int top = area.y() + (drawingSpace - drawingHeight) / 2;
            int drawingTop = top + convection.height();
            convection.place(captions, centerX, top, measure);
            radiant.place(captions, centerX, drawingTop + drawingHeight, measure);
            return new Rect(area.x(), drawingTop, area.w(), drawingHeight);
        }

        int sideWidth = Math.min(SIDE_READOUT_WIDTH, area.w() - MIN_FRAME_WIDTH);
        if (sideWidth <= 2) return area;
        convection = readout(input.convection(), sideWidth - 2, measure, true);
        radiant = readout(input.radiant(), sideWidth - 2, measure, true);
        int upperHeight = area.h() / 2;
        int lowerHeight = area.h() - upperHeight;
        if (convection.height() > upperHeight || radiant.height() > lowerHeight) return area;
        int sideCenter = area.right() - (sideWidth + 1) / 2;
        convection.place(captions, sideCenter, area.y() + (upperHeight - convection.height()) / 2, measure);
        radiant.place(captions, sideCenter, area.y() + upperHeight + (lowerHeight - radiant.height()) / 2, measure);
        return new Rect(area.x(), area.y(), area.w() - sideWidth, area.h());
    }

    private static Readout readout(@Nullable CoilReading reading, int width, Measure measure, boolean stacked) {
        if (reading == null) return new Readout(List.of(), List.of());
        var names = measure.wrap(reading.label(), width);
        String combined = reading.share().isEmpty() ? reading.duty() : reading.duty() + "  " + reading.share();
        if (!stacked && measure.width(combined) <= width) return new Readout(names, List.of(combined));
        var values = new ArrayList<>(measure.wrap(reading.duty(), width));
        if (!reading.share().isEmpty()) values.addAll(measure.wrap(reading.share(), width));
        return new Readout(names, values);
    }

    public static void draw(Canvas canvas, Layout layout, @Nullable String selectedKey) {
        var frame = layout.frame;
        if (frame.scale() < MIN_SCALE) return;
        var painter = new FlowsheetPainter(canvas, frame.x(), frame.y(), frame.scale(), 1);
        canvas.clip(layout.area());
        canvas.batch(() -> {
            drawHeater(painter, layout.cabin);
            for (var port : layout.ports) drawPort(painter, port, port.connection().role().name().equals(selectedKey));
            for (var caption : layout.captions) canvas.text(caption.text(), caption.x(), caption.y(), caption.colour());
        });
        canvas.unclip();
    }

    private static void drawHeater(FlowsheetPainter p, boolean cabin) {
        int radiant = cabin ? 29 : 21;
        int convection = cabin ? 22 : 16;
        // Casing, breeching and stack follow the two heater designs in simplified elevation.
        box(p, -5, -36, 5, -25, STEEL);
        p.trapezoid(p.x(-convection), p.y(-26), p.x(convection), p.y(-22),
                p.px(convection - 5), 0, STEEL);
        box(p, -convection, -22, convection, -5, STEEL);
        p.trapezoid(p.x(-radiant), p.y(-5), p.x(radiant), p.y(4), p.px(radiant - convection), 0, STEEL);
        box(p, -radiant, 4, radiant, 35, REFRACTORY);
        if (!cabin) {
            // A cylindrical casing has a shoulder inside each outer edge.
            p.wire(new int[]{-radiant + 4, 4, -radiant + 4, 34}, false, false, Palette.LINE);
            p.wire(new int[]{radiant - 4, 4, radiant - 4, 34}, false, false, Palette.LINE);
        }
        // Each coil has its own continuous passage and its own pair of nozzles.
        p.wire(new int[]{-convection, -18, convection - 5, -18, convection - 5, -14,
                -convection + 5, -14, -convection + 5, -9, convection, -9}, false, false, COIL);
        int turn = radiant - (cabin ? 6 : 7);
        p.wire(new int[]{radiant, 8, turn, 8, turn, 29, turn - 5, 29, turn - 5, 8, -turn + 5, 8,
                -turn + 5, 29, -turn, 29, -turn, 28, -radiant, 28}, false, false, COIL);
        for (int x : new int[]{-7, 0, 7}) {
            box(p, x - 2, 35, x + 2, 39, STEEL);
            p.wire(new int[]{x, 39, x, 42, 0, 42}, false, false, Palette.LINE);
        }
    }

    private static void box(FlowsheetPainter p, int left, int top, int right, int bottom, Look look) {
        p.box(p.x(left), p.y(top), p.x(right), p.y(bottom), look);
    }

    private static void drawPort(FlowsheetPainter p, Port port, boolean selected) {
        var canvas = p.canvas();
        int x = p.x(port.x()), y = p.y(port.y());
        var flow = port.connection().flow();
        int ink = selected ? Palette.TEXT : switch (flow) {
            case UNAVAILABLE -> Palette.LINE;
            case IDLE -> Palette.MUTED;
            case IN, OUT -> Palette.ACCENT;
        };
        int[] outward = {port.rootX(), port.rootY(), port.x(), port.y()};
        p.wire(outward, flow == Flow.OUT, false, ink);
        if (flow == Flow.IN) {
            int arrowX = port.x() + (port.rootX() - port.x()) / 2;
            int arrowY = port.y() + (port.rootY() - port.y()) / 2;
            p.wire(new int[]{port.x(), port.y(), arrowX, arrowY}, true, false, ink);
        }
        if (flow != Flow.OUT) {
            if (flow == Flow.UNAVAILABLE) canvas.fill(x - 1, y - 1, x + 2, y + 2, Palette.BG);
            canvas.outline(x - 2, y - 2, 5, 5, ink);
        }
        if (selected) canvas.outline(x - 5, y - 5, 11, 11, Palette.ACCENT);
    }
}
