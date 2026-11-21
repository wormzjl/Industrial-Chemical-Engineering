package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter;
import com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter.Look;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** The furnace Overview's two coil passes and physical connection markers. */
public final class FurnaceFigure {
    private static final List<Role> PROCESS = List.of(Role.CONVECTION_INLET, Role.CONVECTION_OUTLET,
            Role.RADIANT_INLET, Role.RADIANT_OUTLET);
    private static final Look STEEL = new Look(FlowsheetPainter.BODY, Palette.LINE, Palette.TEXT);
    private static final Look REFRACTORY = new Look(0xFF3C3531, Palette.LINE, Palette.TEXT);
    private static final int COIL = 0xFF8DABB8;
    private static final int HIT = 6;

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

    /** A missing kind uses a generic furnace silhouette until the placed shape is known. */
    public record Input(@Nullable Kind kind, List<Connection> connections) {
        public Input { connections = List.copyOf(connections); }
    }

    private record Frame(int x, int y, double scale) {
        int x(int point) { return x + (int) Math.round(point * scale); }
        int y(int point) { return y + (int) Math.round(point * scale); }
    }

    private record Port(Connection connection, int rootX, int rootY, int x, int y) {}

    public static final class Layout {
        private final Rect area;
        private final Frame frame;
        private final boolean cabin;
        private final List<Port> ports;

        private Layout(Rect area, Frame frame, boolean cabin, List<Port> ports) {
            this.area = area;
            this.frame = frame;
            this.cabin = cabin;
            this.ports = List.copyOf(ports);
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

    public static Layout layout(Rect area, Input input) {
        double scale = Math.min(1, Math.min((area.w() - 2 * HIT - 2) / 84.0, (area.h() - 2 * HIT - 2) / 92.0));
        var frame = new Frame(area.x() + area.w() / 2, area.y() + area.h() / 2, scale);
        boolean cabin = input.kind() == Kind.CABIN_HEATER;
        var ports = new ArrayList<Port>();
        if (scale >= .4) {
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
        return new Layout(area, frame, cabin, ports);
    }

    public static void draw(Canvas canvas, Layout layout, @Nullable String selectedKey) {
        var frame = layout.frame;
        if (frame.scale() < .4) return;
        var painter = new FlowsheetPainter(canvas, frame.x(), frame.y(), frame.scale(), 1);
        canvas.clip(layout.area());
        canvas.batch(() -> {
            drawHeater(painter, layout.cabin);
            for (var port : layout.ports) drawPort(painter, port, port.connection().role().name().equals(selectedKey));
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
