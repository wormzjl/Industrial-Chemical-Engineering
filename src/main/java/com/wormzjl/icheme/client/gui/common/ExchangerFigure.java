package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.science.equipment.HeatSides.Side;
import com.wormzjl.icheme.science.equipment.ExchangerPlantPorts;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** Two exchanger passages with selectable plant tie-ins and the installed bypass station. */
public final class ExchangerFigure {
    private static final int STEEL = 0xFF32434D, EDGE = 0xFF82959E, BORE = 0xFF1A242A;
    private static final int TIE = 34, TEE = 21, NOZZLE = 11;
    private static final int VALVE = -6, METER = 7, BRANCH_FLOW = 16, EXCHANGER_VALVE = 16, PAIRED_BYPASS_VALVE = 20;

    private ExchangerFigure() {}

    public enum Flow {
        UNAVAILABLE, IDLE, IN, OUT;

        /** Signed positive flow follows the nominal passage or branch direction. */
        public static Flow at(boolean inlet, @Nullable Double signedMassFlow) {
            if (signedMassFlow == null || !Double.isFinite(signedMassFlow)) return UNAVAILABLE;
            if (signedMassFlow == 0) return IDLE;
            return inlet == (signedMassFlow > 0) ? IN : OUT;
        }
    }

    public record Connection(String key, Side side, boolean inlet, Flow flow, String label, List<String> tooltip,
                             boolean labelledTieIn) {
        public Connection { tooltip = List.copyOf(tooltip); }

        public Connection(String key, Side side, boolean inlet, Flow flow, String label, List<String> tooltip) {
            this(key, side, inlet, flow, label, tooltip, false);
        }
    }

    /** IN is forward along the bypass, from the inlet tee toward the outlet tee. */
    public record Branch(Side side, Flow flow, List<String> inletNozzleTip, List<String> outletNozzleTip,
                         List<String> splitterTip, List<String> mixerTip, List<String> valveTip, List<String> meterTip,
                         List<String> exchangerValveTip) {
        public Branch {
            inletNozzleTip = List.copyOf(inletNozzleTip);
            outletNozzleTip = List.copyOf(outletNozzleTip);
            splitterTip = List.copyOf(splitterTip);
            mixerTip = List.copyOf(mixerTip);
            valveTip = List.copyOf(valveTip);
            meterTip = List.copyOf(meterTip);
            exchangerValveTip = List.copyOf(exchangerValveTip);
        }

        public Branch(Side side, Flow flow, List<String> inletNozzleTip, List<String> outletNozzleTip,
                      List<String> splitterTip, List<String> mixerTip, List<String> valveTip, List<String> meterTip) {
            this(side, flow, inletNozzleTip, outletNozzleTip, splitterTip, mixerTip, valveTip, meterTip, List.of());
        }

        private boolean paired() { return !exchangerValveTip.isEmpty(); }
    }

    public record Input(List<Connection> connections, @Nullable Branch branch) {
        public Input { connections = List.copyOf(connections); }
    }

    private record Frame(int centerX, int centerY, double scale) {
        int x(int x) { return centerX + (int) Math.round(x * scale); }
        int y(int y) { return centerY + (int) Math.round(y * scale); }
    }

    private record Port(Connection connection, Rect hit, int x, int y, int labelX, int labelY, List<String> lines) {}
    private record Hover(Rect box, List<String> text) {}

    public static final class Layout {
        private final Rect area;
        private final Frame frame;
        private final List<Port> ports;
        private final @Nullable Branch branch;
        private final List<Hover> hovers;

        private Layout(Rect area, Frame frame, List<Port> ports, @Nullable Branch branch, List<Hover> hovers) {
            this.area = area;
            this.frame = frame;
            this.ports = List.copyOf(ports);
            this.branch = branch;
            this.hovers = List.copyOf(hovers);
        }

        public Rect area() { return area; }

        public @Nullable String hit(double x, double y) {
            var port = portAt(x, y);
            return port == null ? null : port.connection().key();
        }

        public List<String> tip(double x, double y) {
            if (!area.contains(x, y)) return List.of();
            var port = portAt(x, y);
            if (port != null) return port.connection().tooltip();
            for (var hover : hovers) if (hover.box().contains(x, y)) return hover.text();
            return List.of();
        }

        private @Nullable Port portAt(double x, double y) {
            if (area.contains(x, y)) {
                for (var port : ports) if (port.hit().contains(x, y)) return port;
            }
            return null;
        }
    }

    public static int colour(Side side) {
        return 0xFF000000 | ExchangerPlantPorts.rgb(side);
    }

    public static Layout layout(Rect area, Input input, Measure measure) {
        return layout(area, input, measure, false);
    }

    private static Layout layout(Rect area, Input input, Measure measure, boolean compactLabels) {
        int labelWidth = Math.max(1, area.w() / 2 - 5);
        var labels = input.connections().stream()
                .map(port -> compactLabels && port.labelledTieIn()
                        ? List.of(ExchangerPlantPorts.Id.at(port.side(), port.inlet()).name())
                        : measure.wrap(port.label(), labelWidth))
                .toList();
        int top = 0, bottom = 0;
        for (int i = 0; i < labels.size(); i++) {
            int height = labels.get(i).size() * Measure.LINE + 7;
            if (end(input.connections().get(i)) < 0) top = Math.max(top, height);
            else bottom = Math.max(bottom, height);
        }
        double scale = Math.min((area.w() - 8) / 94.0, (area.h() - top - bottom) / (2.0 * TIE));
        if (scale < .65 && !compactLabels && input.connections().stream().anyMatch(Connection::labelledTieIn))
            return layout(area, input, measure, true);
        var frame = new Frame(area.x() + area.w() / 2, area.y() + (area.h() + top - bottom) / 2, Math.clamp(scale, 0, 1));
        if (frame.scale() < .45) return new Layout(area, frame, List.of(), null, List.of());

        var ports = new ArrayList<Port>();
        for (int i = 0; i < labels.size(); i++) {
            var connection = input.connections().get(i);
            var lines = labels.get(i);
            int x = frame.x(portX(connection.side(), connection.inlet()));
            int y = frame.y(end(connection) * TIE);
            int labelX = area.x() + area.w() * (connection.side() == Side.TUBE ? 1 : 3) / 4;
            int labelY = end(connection) < 0 ? y - 5 - lines.size() * Measure.LINE : y + 6;
            ports.add(new Port(connection, new Rect(x - 5, y - 5, 11, 11), x, y, labelX, labelY, lines));
        }
        var branch = input.branch();
        return new Layout(area, frame, ports, branch, branch == null ? List.of() : branchHovers(frame, branch));
    }

    private static List<Hover> branchHovers(Frame frame, Branch branch) {
        var side = branch.side();
        int inlet = portX(side, true), outlet = portX(side, false);
        int sign = side == Side.TUBE ? 1 : -1;
        int rail = rail(side);
        var hovers = new ArrayList<Hover>();
        if (branch.paired()) hovers.add(hover(frame, inlet, sign * EXCHANGER_VALVE, 4, branch.exchangerValveTip()));
        hovers.add(hover(frame, inlet, sign * NOZZLE, 3, branch.inletNozzleTip()));
        hovers.add(hover(frame, outlet, -sign * NOZZLE, 3, branch.outletNozzleTip()));
        hovers.add(hover(frame, inlet, sign * TEE, 4, branch.splitterTip()));
        hovers.add(hover(frame, outlet, -sign * TEE, 4, branch.mixerTip()));
        hovers.add(hover(frame, rail, branch.paired() ? -sign * PAIRED_BYPASS_VALVE : VALVE, 5, branch.valveTip()));
        hovers.add(hover(frame, rail, METER, 4, branch.meterTip()));
        return hovers;
    }

    private static Hover hover(Frame frame, int x, int y, int radius, List<String> text) {
        return new Hover(new Rect(frame.x(x) - radius, frame.y(y) - radius, 2 * radius + 1, 2 * radius + 1), text);
    }

    private static int portX(Side side, boolean inlet) {
        if (side == Side.TUBE) return -25;
        return inlet ? 24 : 9;
    }

    private static int end(Connection port) {
        return port.inlet() == (port.side() == Side.TUBE) ? 1 : -1;
    }

    private static int rail(Side side) {
        return side == Side.TUBE ? -44 : 44;
    }

    public static void draw(Canvas canvas, Layout layout, @Nullable String selected) {
        var frame = layout.frame;
        if (frame.scale() < .45) return;
        var painter = new FlowsheetPainter(canvas, frame.centerX(), frame.centerY(), frame.scale(), 1);
        canvas.clip(layout.area);
        canvas.batch(() -> {
            drawBody(painter);
            if (layout.branch != null) drawBranch(painter, layout.branch);
            for (var port : layout.ports) drawPort(painter, port, port.connection().key().equals(selected));
        });
        canvas.unclip();
    }

    private static void drawBody(FlowsheetPainter p) {
        var canvas = p.canvas();
        var look = new FlowsheetPainter.Look(STEEL, EDGE, Palette.TEXT);
        p.vessel(p.x(-36), p.y(-11), p.x(36), p.y(12), p.px(6), p.px(6), look);
        p.wire(new int[]{-16, -11, -16, 11}, false, false, EDGE);
        p.wire(new int[]{29, -10, 29, 10}, false, false, EDGE);
        canvas.fill(p.x(-13), p.y(12), p.x(-8), p.y(16), EDGE);
        canvas.fill(p.x(22), p.y(12), p.x(27), p.y(16), EDGE);
        p.wire(new int[]{-25, 11, -25, 4, 26, 4, 26, -4, -25, -4, -25, -11}, false, false, colour(Side.TUBE));
        p.wire(new int[]{24, -11, 24, -7, 13, -7, 13, 7, 9, 7, 9, 11}, false, false, colour(Side.SHELL));
    }

    private static void drawPort(FlowsheetPainter p, Port port, boolean selected) {
        var canvas = p.canvas();
        var connection = port.connection();
        int sign = end(connection), rootX = portX(connection.side(), connection.inlet());
        int ink = colour(connection.side());
        p.wire(new int[]{rootX, sign * NOZZLE, rootX, sign * TIE}, false, false, ink);
        if (connection.labelledTieIn()) {
            canvas.outline(port.x() - 4, port.y() - 4, 9, 9, ink);
            drawFlow(p, port.x(), port.y(), connection.inlet() ? -sign : sign, connection.inlet() ? Flow.IN : Flow.OUT, ink);
        } else {
            int direction = connection.flow() == Flow.IN ? -sign : sign;
            drawFlow(p, port.x(), port.y(), direction, connection.flow(), ink);
        }
        if (selected) canvas.outline(port.x() - 5, port.y() - 5, 11, 11, Palette.ACCENT);
        for (int i = 0; i < port.lines().size(); i++) {
            String line = port.lines().get(i);
            canvas.text(line, port.labelX() - canvas.measure().width(line) / 2, port.labelY() + i * Measure.LINE, ink);
        }
    }

    private static void drawBranch(FlowsheetPainter p, Branch branch) {
        var canvas = p.canvas();
        var side = branch.side();
        int sign = side == Side.TUBE ? 1 : -1;
        int rail = rail(side);
        int inlet = portX(side, true), outlet = portX(side, false);
        int ink = colour(side);
        int line = branch.flow() == Flow.UNAVAILABLE || branch.flow() == Flow.IDLE ? Palette.MUTED : ink;
        p.wire(new int[]{inlet, sign * TEE, rail, sign * TEE, rail, -sign * TEE, outlet, -sign * TEE}, false, false, line);
        tee(canvas, p.x(inlet), p.y(sign * TEE), ink);
        tee(canvas, p.x(outlet), p.y(-sign * TEE), ink);
        int x = p.x(rail), valve = p.y(branch.paired() ? -sign * PAIRED_BYPASS_VALVE : VALVE), meter = p.y(METER);
        valve(p, x, valve, ink);
        if (branch.paired()) {
            int inletValveX = p.x(inlet), inletValveY = p.y(sign * EXCHANGER_VALVE);
            valve(p, inletValveX, inletValveY, ink);
            valveId(canvas, "CV1", inletValveX, inletValveY, side == Side.TUBE, ink);
            valveId(canvas, "CV2", x, valve, side == Side.TUBE, ink);
        }
        p.rounded(x - 4, meter - 3, x + 5, meter + 4, 3, new FlowsheetPainter.Look(BORE, ink, Palette.TEXT));
        canvas.hLine(x - 1, x + 1, meter, ink);
        int direction = branch.flow() == Flow.IN ? -sign : sign;
        drawFlow(p, x, p.y(BRANCH_FLOW), direction, branch.flow(), ink);
        canvas.hLine(p.x(inlet) - 2, p.x(inlet) + 2, p.y(sign * NOZZLE), ink);
        canvas.hLine(p.x(outlet) - 2, p.x(outlet) + 2, p.y(-sign * NOZZLE), ink);
    }

    private static void valve(FlowsheetPainter p, int x, int y, int ink) {
        p.canvas().fill(x - 4, y - 4, x + 5, y + 5, BORE);
        p.line(x - 3, y - 4, x + 3, y - 4, ink);
        p.line(x - 3, y + 4, x + 3, y + 4, ink);
        p.line(x - 3, y - 4, x + 3, y + 4, ink);
        p.line(x + 3, y - 4, x - 3, y + 4, ink);
    }

    private static void valveId(Canvas canvas, String id, int x, int y, boolean toRight, int ink) {
        int label = toRight ? x + 6 : x - 6 - canvas.measure().width(id);
        canvas.fill(label - 1, y - 4, label + canvas.measure().width(id) + 1, y + 5, BORE);
        canvas.text(id, label, y - 4, ink);
    }

    private static void tee(Canvas canvas, int x, int y, int ink) {
        canvas.fill(x - 1, y - 1, x + 2, y + 2, ink);
    }

    private static void drawFlow(FlowsheetPainter p, int x, int y, int direction, Flow flow, int ink) {
        var canvas = p.canvas();
        switch (flow) {
            case IN, OUT -> {
                p.line(x - 3, y - 3 * direction, x, y, ink);
                p.line(x + 3, y - 3 * direction, x, y, ink);
            }
            case IDLE -> tee(canvas, x, y, ink);
            case UNAVAILABLE -> {
                canvas.fill(x - 2, y - 2, x + 3, y + 3, BORE);
                canvas.outline(x - 2, y - 2, 5, 5, ink);
            }
        }
    }
}
