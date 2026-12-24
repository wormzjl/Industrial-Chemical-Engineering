package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** Operating schematics for fluid equipment and inline fittings. */
public final class ProcessEquipmentFigure {
    private static final int BODY = 0xFF273744;

    private ProcessEquipmentFigure() {}

    public enum Kind { CONVERTER, PUMP, COMPRESSOR, EXPANDER, ENGINE, KETTLE, STILL, EJECTOR, RESERVOIR, PIPE, FILTER,
        VALVE, DIVERTER, SAFETY_VALVE, PURIFIER }

    public record Port(String key, String caption, String label, boolean inlet, boolean flowing, String status) {}

    public record Tank(String label, double share, String fill, List<String> details, double organic, double aqueous) {
        public Tank(String label, double share, String fill, List<String> details) {
            this(label, share, fill, details, 1, 0);
        }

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
            return input.process() != null && inventoryBox(input.kind(), body).contains(x, y) ? "inventory" : null;
        }

        public List<String> tip(double x, double y) {
            for (var marker : markers) if (marker.hit().contains(x, y))
                return List.of(marker.port().label(), marker.port().status());
            if (input.forge() != null && forgeTank(body).contains(x, y)) return input.forge().details();
            if (input.process() != null && inventoryBox(input.kind(), body).contains(x, y)) return input.process().details();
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
            var region = input.process() == null ? body : inventoryBox(input.kind(), body);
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
                tank(canvas, forgeTank(body), layout.input().forge(), Palette.ACCENT, false);
                tank(canvas, processTank(body), layout.input().process(), Palette.WARN, false);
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
            } else if (layout.input().process() != null) {
                var vessel = inventoryBox(layout.input().kind(), body);
                tank(canvas, vessel, layout.input().process(), 0xFF715833, true);
                if (layout.input().kind() == Kind.STILL) {
                    int x = vessel.x() + vessel.w() / 2;
                    canvas.outline(x - 5, vessel.y() - 7, 11, 8, Palette.MUTED);
                    canvas.hLine(x - 4, x + 4, vessel.y() - 4, Palette.MUTED);
                }
            } else {
                shell(canvas, layout.input().kind(), body);
                var reading = layout.input().runningValue();
                if (reading != null) {
                    int y = body.y() + (body.h() - 8) / 2;
                    if (layout.input().kind() == Kind.SAFETY_VALVE) y += 16;
                    centred(canvas, reading, body, y, Palette.TEXT);
                }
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

    private static Rect inventoryBox(Kind kind, Rect body) {
        if (kind == Kind.CONVERTER) return processTank(body);
        if (kind != Kind.RESERVOIR) return body;
        int inset = body.w() / 6;
        return new Rect(body.x() + inset, body.y(), body.w() - 2 * inset, body.h());
    }

    private static void tank(Canvas canvas, Rect box, @Nullable Tank tank, int fillColour, boolean fullHeight) {
        canvas.fill(box.x(), box.y(), box.right(), box.bottom(), BODY);
        canvas.outline(box.x(), box.y(), box.w(), box.h(), Palette.MUTED);
        if (tank == null) return;
        if (Double.isFinite(tank.share())) {
            int fill = (int)Math.round(Math.max(0, box.h() - (fullHeight ? 4 : 26)) * Math.clamp(tank.share(), 0, 1));
            double liquid = tank.organic() + tank.aqueous();
            int aqueous = liquid > 0 ? (int) Math.round(fill * tank.aqueous() / liquid) : 0;
            int bottom = box.bottom() - 2;
            if (fill > aqueous) canvas.fill(box.x() + 2, bottom - fill, box.right() - 2, bottom - aqueous, fillColour);
            if (aqueous > 0) canvas.fill(box.x() + 2, bottom - aqueous, box.right() - 2, bottom, 0xFF315C82);
        }
        centred(canvas, tank.label(), box, box.y() + 5, Palette.TEXT);
        if (box.h() >= 26) centred(canvas, tank.fill(), box, box.y() + 16, Palette.ACCENT);
    }

    private static void shell(Canvas canvas, Kind kind, Rect box) {
        switch (kind) {
            case PIPE, FILTER, VALVE, DIVERTER, SAFETY_VALVE, EJECTOR -> {
                inline(canvas, kind, box);
                return;
            }
            default -> { }
        }
        if (kind == Kind.PURIFIER) {
            // Two beds under one top and one bottom header.
            int bed = Math.max(8, box.w() / 4), top = box.y() + 6, height = box.h() - 12;
            canvas.hLine(box.x() + box.w() / 4 - 1, box.x() + 3 * box.w() / 4, box.y() + 2, Palette.MUTED);
            canvas.hLine(box.x() + box.w() / 4 - 1, box.x() + 3 * box.w() / 4, box.bottom() - 3, Palette.MUTED);
            for (int side = 1; side <= 3; side += 2) {
                int centre = box.x() + side * box.w() / 4;
                canvas.vLine(centre, box.y() + 2, box.bottom() - 3, Palette.MUTED);
                canvas.fill(centre - bed / 2, top, centre + bed / 2, top + height, BODY);
                canvas.outline(centre - bed / 2, top, bed, height, Palette.MUTED);
                for (int y = top + 5; y < top + height - 4; y += 4)
                    for (int x = centre - bed / 2 + 3 + (y - top) / 4 % 2 * 2; x < centre + bed / 2 - 2; x += 4) canvas.fill(x, y, x + 1, y + 1, Palette.MUTED);
            }
            return;
        }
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

    private static void inline(Canvas canvas, Kind kind, Rect box) {
        int x = box.x() + box.w() / 2, y = box.y() + box.h() / 2;
        int left = box.x(), right = box.right() - 1;
        if (kind == Kind.EJECTOR) {
            ejector(canvas, box, x, y);
            return;
        }
        canvas.hLine(left, right, y - 4, Palette.MUTED);
        canvas.hLine(left, right, y + 4, Palette.MUTED);
        switch (kind) {
            case PIPE -> {
                canvas.vLine(x, y - 14, y - 4, Palette.MUTED);
                canvas.outline(x - 5, y - 22, 11, 9, Palette.MUTED);
                canvas.hLine(x - 2, x + 2, y - 18, Palette.ACCENT);
            }
            case FILTER -> {
                canvas.fill(x - 18, y - 13, x + 18, y + 13, BODY);
                canvas.outline(x - 18, y - 13, 36, 26, Palette.MUTED);
                for (int rib : new int[]{-13, -9, 8, 12}) canvas.vLine(x + rib, y - 8, y + 8, Palette.MUTED);
            }
            case VALVE, DIVERTER -> {
                canvas.fill(x - 16, y - 11, x + 17, y + 12, BODY);
                canvas.outline(x - 16, y - 11, 33, 23, Palette.MUTED);
                canvas.vLine(x, y - 19, y - 11, Palette.MUTED);
                canvas.hLine(x - 7, x + 7, y - 19, Palette.MUTED);
                if (kind == Kind.DIVERTER) {
                    for (int offset : new int[]{-12, 0, 12})
                        canvas.vLine(x + offset, y + 12, y + 19, Palette.MUTED);
                }
            }
            case SAFETY_VALVE -> {
                canvas.vLine(x - 4, y - 10, y - 4, Palette.MUTED);
                canvas.vLine(x + 4, y - 10, y - 4, Palette.MUTED);
                canvas.outline(x - 9, y - 20, 19, 12, Palette.MUTED);
                canvas.vLine(x, y - 25, y - 20, Palette.MUTED);
                canvas.hLine(x - 6, x + 6, y - 25, Palette.MUTED);
                canvas.hLine(x + 10, x + 25, y - 18, Palette.MUTED);
                canvas.hLine(x + 10, x + 25, y - 12, Palette.MUTED);
            }
            default -> { }
        }
    }

    private static void ejector(Canvas canvas, Rect box, int x, int y) {
        int suction = box.x() + box.w() / 4, motive = x + box.w() / 4;
        canvas.vLine(suction, box.y() + 1, y - 8, Palette.MUTED);
        canvas.hLine(suction, x, y - 8, Palette.MUTED);
        canvas.vLine(motive, box.y() + 1, y - 13, Palette.MUTED);
        canvas.hLine(x, motive, y - 13, Palette.MUTED);
        canvas.vLine(x, y - 13, y - 8, Palette.MUTED);
        for (int dy = 0; dy <= 21; dy++) {
            int half = 3 + Math.abs(dy - 10) / 2;
            canvas.hLine(x - half, x + half, y + dy - 8, Palette.MUTED);
            canvas.hLine(x - half + 1, x + half - 1, y + dy - 8, BODY);
        }
        canvas.vLine(x, y + 13, Math.max(y + 13, box.bottom() - 2), Palette.MUTED);
    }

    private static void centred(Canvas canvas, String text, Rect box, int y, int colour) {
        Measure measure = canvas.measure();
        if (measure.width(text) > box.w() - 2) {
            int room = box.w() - 2 - measure.width("…");
            if (room <= 0) return;
            text = measure.cut(text, room) + "…";
        }
        canvas.text(text, box.x() + (box.w() - measure.width(text)) / 2, y, colour);
    }
}
