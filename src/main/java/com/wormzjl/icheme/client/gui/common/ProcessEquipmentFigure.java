package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** Schematic for a converter or a fluid-side shaft machine. */
public final class ProcessEquipmentFigure {
    private static final int BODY = 0xFF273744;

    private ProcessEquipmentFigure() {}

    public enum Kind { CONVERTER, PUMP, COMPRESSOR, EXPANDER, ENGINE }

    public record Port(String key, String caption, String label, boolean inlet, boolean flowing, String status) {}

    public record Tank(String label, double share, String fill, List<String> details) {
        public Tank {
            details = List.copyOf(details);
        }
    }

    public record Input(Kind kind, List<Port> ports, @Nullable Tank forge, @Nullable Tank process,
                        int transferDirection, @Nullable String runningValue) {
        public Input {
            ports = List.copyOf(ports);
        }
    }

    private record Marker(Port port, Rect hit) {}

    public record Layout(Rect area, Input input, Rect body, List<Marker> markers) {
        public @Nullable String hit(double x, double y) {
            for (var marker : markers) if (marker.hit().contains(x, y)) return marker.port().key();
            return input.process() != null && processTank(body).contains(x, y) ? "inventory" : null;
        }

        public List<String> tip(double x, double y) {
            for (var marker : markers) if (marker.hit().contains(x, y))
                return List.of(marker.port().label(), marker.port().status());
            if (input.forge() != null && forgeTank(body).contains(x, y)) return input.forge().details();
            if (input.process() != null && processTank(body).contains(x, y)) return input.process().details();
            return List.of();
        }
    }

    public static Layout layout(Rect area, Input input) {
        int width = Math.max(24, Math.min(94, area.w() - 10));
        int height = Math.max(20, Math.min(48, area.h() - 32));
        var body = new Rect(area.x() + (area.w() - width) / 2, area.y() + (area.h() - height) / 2, width, height);
        var markers = new ArrayList<Marker>();
        for (boolean inlet : new boolean[]{true, false}) {
            var side = input.ports().stream().filter(port -> port.inlet() == inlet).toList();
            var region = input.kind() == Kind.CONVERTER ? processTank(body) : body;
            int step = region.w() / Math.max(1, side.size());
            for (int i = 0; i < side.size(); i++) {
                int x = region.x() + i * step;
                int y = inlet ? body.y() - 16 : body.bottom() + 2;
                markers.add(new Marker(side.get(i), new Rect(x, y, step, 14)));
            }
        }
        return new Layout(area, input, body, List.copyOf(markers));
    }

    public static void draw(Canvas canvas, Layout layout, @Nullable String selection) {
        canvas.clip(layout.area());
        canvas.batch(() -> {
            var body = layout.body();
            for (var marker : layout.markers()) {
                var port = marker.port();
                var slot = marker.hit();
                int x = slot.x() + slot.w() / 2;
                int colour = port.key().equals(selection) || port.flowing() ? Palette.ACCENT : Palette.MUTED;
                canvas.vLine(x, port.inlet() ? slot.bottom() - 1 : body.bottom() - 3,
                        port.inlet() ? body.y() + 3 : slot.y() + 5, colour);
                centred(canvas, port.caption(), slot, port.inlet() ? slot.y() + 1 : slot.y() + 5, colour);
            }
            if (layout.input().kind() == Kind.CONVERTER) {
                tank(canvas, forgeTank(body), layout.input().forge(), Palette.ACCENT);
                tank(canvas, processTank(body), layout.input().process(), Palette.WARN);
                int y = body.y() + body.h() / 2;
                int left = forgeTank(body).right(), right = processTank(body).x() - 1;
                int direction = layout.input().transferDirection();
                int colour = direction == 0 ? Palette.MUTED : Palette.ACCENT;
                canvas.hLine(left, right, y, colour);
                if (direction != 0) {
                    int tip = direction > 0 ? right - 1 : left;
                    for (int i = 1; i <= 3; i++) {
                        canvas.fill(tip - direction * i, y - i, tip - direction * i + 1, y - i + 1, colour);
                        canvas.fill(tip - direction * i, y + i, tip - direction * i + 1, y + i + 1, colour);
                    }
                }
            } else {
                shell(canvas, layout.input().kind(), body);
                var reading = layout.input().runningValue();
                if (reading != null) centred(canvas, reading, body, body.y() + (body.h() - 8) / 2, Palette.TEXT);
            }
        });
        canvas.unclip();
    }

    private static Rect forgeTank(Rect body) {
        return new Rect(body.x(), body.y(), Math.max(6, (body.w() - 12) / 2), body.h());
    }

    private static Rect processTank(Rect body) {
        var left = forgeTank(body);
        return new Rect(body.right() - left.w(), body.y(), left.w(), body.h());
    }

    private static void tank(Canvas canvas, Rect box, @Nullable Tank tank, int fillColour) {
        canvas.fill(box.x(), box.y(), box.right(), box.bottom(), BODY);
        canvas.outline(box.x(), box.y(), box.w(), box.h(), Palette.MUTED);
        if (tank == null) return;
        if (Double.isFinite(tank.share())) {
            int fill = (int)Math.round(Math.max(0, box.h() - 26) * Math.clamp(tank.share(), 0, 1));
            if (fill > 0) canvas.fill(box.x() + 2, box.bottom() - 2 - fill, box.right() - 2, box.bottom() - 2, fillColour);
        }
        centred(canvas, tank.label(), box, box.y() + 5, Palette.TEXT);
        if (box.h() >= 26) centred(canvas, tank.fill(), box, box.y() + 16, Palette.ACCENT);
    }

    private static void shell(Canvas canvas, Kind kind, Rect box) {
        if (kind == Kind.PUMP) {
            int radius = (box.h() - 2) / 2, halfWidth = Math.min(27, (box.w() - 2) / 2);
            int cx = box.x() + box.w() / 2, cy = box.y() + box.h() / 2;
            canvas.hLine(box.x(), box.right() - 1, cy, Palette.MUTED);
            for (int y = -radius; y <= radius; y++) {
                double heightShare = y / (double) radius;
                int half = (int)Math.round(halfWidth * Math.sqrt(1 - heightShare * heightShare));
                canvas.hLine(cx - half, cx + half, cy + y, Palette.MUTED);
                if (half > 1 && Math.abs(y) < radius - 1) canvas.hLine(cx - half + 1, cx + half - 1, cy + y, BODY);
            }
            return;
        }
        for (int x = 0; x < box.w(); x++) {
            int taper = kind == Kind.COMPRESSOR ? x : kind == Kind.EXPANDER ? box.w() - 1 - x : 0;
            int inset = taper * box.h() / (5 * Math.max(1, box.w()));
            int y = box.y() + inset, bottom = box.bottom() - inset;
            int column = box.x() + x;
            canvas.fill(column, y, column + 1, bottom, Palette.MUTED);
            if (x > 0 && x < box.w() - 1) canvas.fill(column, y + 1, column + 1, bottom - 1, BODY);
        }
    }

    private static void centred(Canvas canvas, String text, Rect box, int y, int colour) {
        Measure measure = canvas.measure();
        if (measure.width(text) > box.w() - 2) {
            var lines = measure.wrap(text, Math.max(1, box.w() - 2));
            if (lines.size() != 1 || measure.width(lines.getFirst()) > box.w() - 2) return;
            text = lines.getFirst();
        }
        canvas.text(text, box.x() + (box.w() - measure.width(text)) / 2, y, colour);
    }
}
