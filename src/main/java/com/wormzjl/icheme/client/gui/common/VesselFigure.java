package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.science.fluid.network.VesselGeometry;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** A side elevation on the HMI glass, projected from a vessel's installed shape and accepted inventory. */
public final class VesselFigure {
    private static final int GAS = 0xFF2B3944, OIL = 0xFF775423, WATER = 0xFF245179;
    private static final int GOLD = 0xFFFFD595, BLUE = 0xFF9ACDF2, STEEL = 0xFF607481;
    private static final int EMPTY = 0xFF202A31, SOLIDS = 0xFF484A46;

    private static final int MIN_DRAWING = 14, MAX_BODY_HEIGHT = 126;
    private static final int TOP_CLEARANCE = 16, BOTTOM_CLEARANCE = 15;
    private static final int FOOTER_LINE_LIMIT = 2;

    public enum Part { INVENTORY, VAPOUR, ORGANIC, AQUEOUS, DENSE, UNSETTLED, NOZZLE, INSTRUMENT, ACCESSORY }
    public enum Side { TOP, BOTTOM, LEFT, RIGHT, FRONT, REAR }
    public enum Flow { UNATTACHED, IDLE, IN, OUT, BOTH }

    /** The marker's stable installed key, or the empty string for the inventory and its bulk phases. */
    public record Target(Part part, String key) {}

    /** Body-relative position, with u measured rightwards across the body and v upward in units of working height. */
    public record Position(double u, double v) {}

    /**
     * A nozzle neck or mounted instrument. A sight gauge also provides its upper cap as {@code end}, with {@code at}
     * at its lower cap. Labels are brief on-glass callouts and tooltips hold the full identification and readings.
     */
    public record Marker(String key, Part part, Position at, Side side, Flow flow,
                         String label, List<String> tooltip, @Nullable Position end) {
        public Marker(String key, Part part, Position at, Side side, Flow flow, String label, List<String> tooltip) {
            this(key, part, at, side, flow, label, tooltip, null);
        }

        public Marker {
            if (part != Part.NOZZLE && part != Part.INSTRUMENT && part != Part.ACCESSORY)
                throw new IllegalArgumentException("A marker requires a nozzle, instrument or accessory");
            tooltip = List.copyOf(tooltip);
        }
    }

    /** Cumulative start volume and the two accepted liquid volumes in a settling band, m³. */
    public record Band(String key, double lowerVolume, double organicVolume, double aqueousVolume, List<String> tooltip) {
        public Band {
            tooltip = List.copyOf(tooltip);
        }
    }

    /** Phase volumes in m³ and the roof's underside in m above the body bottom, NaN while unavailable. */
    public record Contents(boolean known, boolean vapour, boolean dense, double organicVolume, double aqueousVolume,
                           double denseVolume, List<Band> bands, double roofHeight, double solidVolume,
                           boolean organicBelow, int denseColour) {
        public Contents(boolean known, boolean vapour, boolean dense, double organicVolume, double aqueousVolume,
                        double denseVolume, List<Band> bands, double roofHeight) {
            this(known, vapour, dense, organicVolume, aqueousVolume, denseVolume, bands, roofHeight, 0);
        }

        public Contents(boolean known, boolean vapour, boolean dense, double organicVolume, double aqueousVolume,
                        double denseVolume, List<Band> bands, double roofHeight, double solidVolume) {
            this(known, vapour, dense, organicVolume, aqueousVolume, denseVolume, bands, roofHeight, solidVolume, false);
        }

        public Contents(boolean known, boolean vapour, boolean dense, double organicVolume, double aqueousVolume,
                        double denseVolume, List<Band> bands, double roofHeight, double solidVolume, boolean organicBelow) {
            this(known, vapour, dense, organicVolume, aqueousVolume, denseVolume, bands, roofHeight, solidVolume,
                    organicBelow, DeviceColumn.PHASE_COLOURS[2]);
        }

        public Contents {
            bands = List.copyOf(bands);
        }
    }

    /** Translated phase and state captions, with preformatted physical level, interface and datum captions. */
    public record Texts(String inventory, String vapour, String organic, String aqueous, String dense, String unsettled,
                        String empty, String unavailable, String level, String interfaceLevel, String datum) {
        String name(Part part) {
            return switch (part) {
                case VAPOUR -> vapour;
                case ORGANIC -> organic;
                case AQUEOUS -> aqueous;
                case DENSE -> dense;
                case UNSETTLED -> unsettled;
                default -> inventory;
            };
        }
    }

    /** Placed shell dimensions. For a cylinder, shell height includes the space above its working volume. */
    public record Input(VesselGeometry geometry, Contents contents, List<Marker> markers, Texts texts,
                        double shellHeight, double bootCenter) {
        public Input(VesselGeometry geometry, Contents contents, List<Marker> markers, Texts texts) {
            this(geometry, contents, markers, texts, geometry.height(), .5);
        }

        public Input {
            markers = List.copyOf(markers);
        }
    }

    private static final Target INVENTORY = new Target(Part.INVENTORY, "");
    private static final Target VAPOUR = new Target(Part.VAPOUR, "");
    private static final Target ORGANIC = new Target(Part.ORGANIC, "");
    private static final Target AQUEOUS = new Target(Part.AQUEOUS, "");
    private static final Target DENSE_FLUID = new Target(Part.DENSE, "");

    private record Point(int x, int y) {}
    private record Span(int left, int right) {
        int width() { return right - left + 1; }
        boolean contains(double x) { return x >= left && x < right + 1; }
    }
    private record Row(int y, Span span, Target target) {}
    private record Label(Rect box, String text, int ink, @Nullable Target target) {}
    private record ProjectedBand(Band band, Target target, int top, int bottom) {}
    private record PlacedMarker(Marker marker, Target target, Point root, Point tip, int[] path,
                                @Nullable Rect gauge, boolean dashed, int dx, int dy) {
        Rect hitBox() {
            return gauge == null ? new Rect(tip.x() - 3, tip.y() - 3, 7, 7) : gauge;
        }
    }

    /** The same immutable placement serves clicks, hovers and drawing. Coordinates are in GUI pixels. */
    public static final class Layout {
        private final Rect area;
        private final Input input;
        private final Body body;
        private final List<Row> rows;
        private final List<PlacedMarker> markers;
        private final List<Label> labels;
        private final List<ProjectedBand> bands;
        private final int levelY;
        private final int interfaceY;

        private Layout(Rect area, Input input, Body body, List<Row> rows, List<PlacedMarker> markers,
                       List<Label> labels, List<ProjectedBand> bands, int levelY, int interfaceY) {
            this.area = area;
            this.input = input;
            this.body = body;
            this.rows = List.copyOf(rows);
            this.markers = List.copyOf(markers);
            this.labels = List.copyOf(labels);
            this.bands = List.copyOf(bands);
            this.levelY = levelY;
            this.interfaceY = interfaceY;
        }

        public Rect area() { return area; }
        public Rect bounds() { return area; }

        /** A visible leader tip, caption, gauge, shell or occupied phase. */
        public @Nullable Target hit(double x, double y) {
            if (!area.contains(x, y)) return null;
            for (var marker : markers) if (marker.hitBox().contains(x, y)) return marker.target();
            for (var label : labels) if (label.target() != null && label.box().contains(x, y)) return label.target();
            for (var row : rows) {
                if (y < row.y() || y >= row.y() + 1 || !row.span().contains(x)) continue;
                if (outline(row, rows, body.open()).contains(x)) return INVENTORY;
                return row.target();
            }
            return null;
        }

        public List<String> tip(@Nullable Target target) {
            if (target == null) return List.of();
            for (var marker : markers) {
                if (marker.target().equals(target))
                    return marker.marker().tooltip().isEmpty() ? List.of(marker.marker().label()) : marker.marker().tooltip();
            }
            var texts = input.texts();
            for (var band : bands) if (band.target().equals(target))
                return band.band().tooltip().isEmpty() ? List.of(texts.unsettled()) : band.band().tooltip();
            var lines = new ArrayList<String>();
            lines.add(texts.name(target.part()));
            if (target.part() == Part.INVENTORY || target.part() == Part.ORGANIC || target.part() == Part.AQUEOUS) {
                if (!input.contents().known()) lines.add(texts.unavailable());
                else if (empty(input.contents())) lines.add(texts.empty());
                else if (!input.contents().dense()) {
                    if (!texts.level().isBlank()) lines.add(texts.level());
                    if (!texts.interfaceLevel().isBlank()) lines.add(texts.interfaceLevel());
                    if (!texts.datum().isBlank()) lines.add(texts.datum());
                }
            }
            return List.copyOf(lines);
        }
    }

    /**
     * Fit the shell with a single aspect-preserving scale. The drawing gets the inner rectangle returned by
     * {@link Skin#well}; the fitting leaves room for an outer flange, a route to it and the level readout.
     */
    public static Layout layout(Rect area, Input input, Measure measure) {
        var contents = input.contents();
        var texts = input.texts();
        var labels = new ArrayList<Label>();
        int footer = area.bottom() - 2;
        if (!contents.known() || empty(contents)) {
            String status = contents.known() ? texts.empty() : texts.unavailable();
            footer = footer(labels, area, measure, footer, status, Palette.MUTED);
        } else if (!contents.dense()) {
            String level = texts.level();
            if (!level.isBlank() && !texts.datum().isBlank()) {
                String withDatum = level + "  " + texts.datum();
                // At tall sizes even three wrapped captions leave room for the full drawing.
                int tall = TOP_CLEARANCE + MAX_BODY_HEIGHT + BOTTOM_CLEARANCE + 2 + 3 * FOOTER_LINE_LIMIT * Measure.LINE;
                if (measure.width(withDatum) <= area.w() - 8) level = withDatum;
                else if (area.h() >= tall) footer = footer(labels, area, measure, footer, texts.datum(), Palette.MUTED);
            }
            footer = footer(labels, area, measure, footer, texts.interfaceLevel(), BLUE);
            footer = footer(labels, area, measure, footer, level, GOLD);
        }
        var drawing = new Rect(area.x(), area.y(), area.w(), Math.max(0, footer - area.y()));
        var body = Body.fit(drawing, input);
        if (drawing.w() < MIN_DRAWING || drawing.h() < MIN_DRAWING)
            return new Layout(area, input, body, List.of(), List.of(), labels, List.of(), Integer.MAX_VALUE, Integer.MAX_VALUE);

        var markers = new ArrayList<PlacedMarker>();
        for (var marker : input.markers()) markers.add(place(marker, drawing, body, markers));
        var liquid = regions(body, contents);
        var rows = liquid.rows();
        var bands = liquid.bands();
        for (var band : bands) {
            if (!phaseLabel(labels, rows, markers, drawing, measure, band.target(), texts.unsettled())) {
                var flag = new Marker(band.target().key(), Part.INSTRUMENT,
                        new Position(.9, body.height(band.top()) / body.geometry().height()),
                        Side.RIGHT, Flow.IDLE, texts.unsettled(), band.band().tooltip());
                var at = place(flag, drawing, body, markers);
                markers.add(new PlacedMarker(flag, band.target(), at.root(), at.tip(), at.path(), null, false, at.dx(), at.dy()));
            }
        }
        var steelwork = steelwork(body);
        for (var marker : markers) placeLabel(labels, marker, markers, rows, steelwork, drawing, measure);
        phaseLabel(labels, rows, markers, drawing, measure, VAPOUR, texts.vapour());
        phaseLabel(labels, rows, markers, drawing, measure, ORGANIC, texts.organic());
        phaseLabel(labels, rows, markers, drawing, measure, AQUEOUS, texts.aqueous());
        phaseLabel(labels, rows, markers, drawing, measure, DENSE_FLUID, texts.dense());
        return new Layout(area, input, body, rows, markers, labels, bands, liquid.levelY(), liquid.interfaceY());
    }

    private static boolean empty(Contents contents) {
        return !contents.vapour() && !contents.dense() && contents.organicVolume() + contents.aqueousVolume()
                + contents.solidVolume() == 0;
    }

    private static int footer(List<Label> labels, Rect area, Measure measure, int bottom, String text, int ink) {
        if (text.isBlank() || area.w() <= 8) return bottom;
        var lines = measure.wrap(text, area.w() - 8);
        int top = bottom - lines.size() * Measure.LINE;
        if (lines.size() > FOOTER_LINE_LIMIT || top - area.y() < MIN_DRAWING) return bottom;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            var bounds = new Rect(area.x() + 4, top + i * Measure.LINE, measure.width(line), measure.height());
            labels.add(new Label(bounds, line, ink, null));
        }
        return top;
    }

    private record Body(VesselGeometry geometry, double shellHeight, double width, double pixels, double center,
                        int bottom, double bootU) {
        static Body fit(Rect area, Input input) {
            var g = input.geometry();
            double width = switch (g.form()) {
                case HORIZONTAL_DRUM -> g.length() + g.diameter() / 2;
                case HORIZONTAL_CYLINDER -> g.length();
                case PRISM -> Math.sqrt(g.capacity() / g.height());
                default -> g.diameter();
            };
            double shellHeight = g.form() == VesselGeometry.Form.CYLINDER
                    ? Math.max(g.height(), input.shellHeight()) : g.height();
            int roomX = Math.max(1, Math.min(154, area.w() - 36));
            int roomY = Math.max(1, area.h() - TOP_CLEARANCE - BOTTOM_CLEARANCE);
            double pixels = Math.min(roomX / width, Math.min(MAX_BODY_HEIGHT, roomY) / (shellHeight + g.bootDepth()));
            double center = area.x() + area.w() / 2.0;
            int bottom = area.y() + TOP_CLEARANCE + (int) Math.round((roomY + (shellHeight - g.bootDepth()) * pixels) / 2.0);
            return new Body(g, shellHeight, width, pixels, center, bottom, input.bootCenter());
        }

        boolean open() { return geometry.form() == VesselGeometry.Form.CYLINDER; }
        int y(double height) { return bottom - (int) Math.round(height * pixels); }
        double height(int y) { return (bottom - y) / pixels; }
        int x(double u) { return (int) Math.round(center + (u - .5) * width * pixels); }
        int top() { return y(shellHeight); }
        int floor() { return y(-geometry.bootDepth()); }

        Span span(int y) {
            double height = Math.clamp(height(y), -geometry.bootDepth(), shellHeight), d = geometry.diameter();
            double midpoint = center, half;
            if (y > bottom && geometry.boot()) {
                midpoint = x(bootU);
                half = head(geometry.bootDiameter() / 2, geometry.bootDiameter() / 4, height + geometry.bootDepth());
            } else {
                half = switch (geometry.form()) {
                    case CYLINDER, PRISM -> width / 2;
                    case SPHERE -> head(d / 2, d / 2, Math.min(height, d - height));
                    case VERTICAL_DRUM -> head(d / 2, d / 4, Math.min(height, geometry.height() - height));
                    case HORIZONTAL_DRUM -> geometry.length() / 2 + head(d / 4, d / 2, Math.min(height, d - height));
                    case HORIZONTAL_CYLINDER -> geometry.length() / 2;
                };
            }
            return new Span((int) Math.round(midpoint - half * pixels), (int) Math.round(midpoint + half * pixels));
        }

        private static double head(double radius, double depth, double elevation) {
            double fraction = 1 - Math.clamp(elevation / depth, 0, 1);
            return radius * Math.sqrt(1 - fraction * fraction);
        }

        Point at(Position p, Rect drawing) {
            return clamp(new Point(x(p.u()), y(p.v() * geometry.height())), drawing);
        }
    }

    private record Regions(List<Row> rows, List<ProjectedBand> bands, int levelY, int interfaceY) {}

    private static Regions regions(Body body, Contents contents) {
        var g = body.geometry();
        double liquid = contents.organicVolume() + contents.aqueousVolume();
        double occupied = liquid + contents.solidVolume();
        double lowerVolume = contents.organicBelow() ? contents.organicVolume() : contents.aqueousVolume();
        double lower = liquid > 0 ? lowerVolume + contents.solidVolume() * (lowerVolume / liquid) : 0;
        double capacity = g.capacity();
        boolean hasLevel = contents.known() && !contents.dense() && occupied > 0;
        int levelY = hasLevel ? body.y(g.heightAt(Math.min(capacity, occupied))) : Integer.MAX_VALUE;
        var bands = new ArrayList<ProjectedBand>();
        var accepted = new ArrayList<Band>();
        if (hasLevel) {
            double prev = 0;
            for (var band : contents.bands().stream().sorted(Comparator.comparingDouble(Band::lowerVolume)).toList()) {
                double start = band.lowerVolume();
                double end = start + band.organicVolume() + band.aqueousVolume();
                if (!(start >= prev && band.organicVolume() >= 0 && band.aqueousVolume() >= 0
                        && end > start && end <= occupied && end <= capacity)) continue;
                lower -= contents.organicBelow() ? band.organicVolume() : band.aqueousVolume();
                accepted.add(band);
                bands.add(new ProjectedBand(band, new Target(Part.UNSETTLED, band.key()), body.y(g.heightAt(end)),
                        body.y(g.heightAt(start))));
                prev = end;
            }
        }
        for (var band : accepted) {
            if (band.lowerVolume() <= lower) lower += band.organicVolume() + band.aqueousVolume();
        }
        int interfaceY = hasLevel && lowerVolume > 0 && lowerVolume < liquid
                ? body.y(g.heightAt(Math.clamp(lower, 0, capacity))) : Integer.MAX_VALUE;
        Target lowerTarget = contents.organicBelow() ? ORGANIC : AQUEOUS;
        Target upperTarget = contents.organicBelow() ? AQUEOUS : ORGANIC;
        var rows = new ArrayList<Row>();
        for (int y = body.top(); y <= body.floor(); y++) {
            Target target = INVENTORY;
            if (contents.known()) {
                if (contents.dense()) target = DENSE_FLUID;
                else if (y >= levelY) {
                    if (liquid > 0) {
                        if (lowerVolume == liquid || y >= interfaceY) target = lowerTarget;
                        else target = upperTarget;
                    }
                    for (var band : bands) {
                        if (y >= band.top() && y < band.bottom()) target = band.target();
                    }
                } else if (contents.vapour() && !body.open()) target = VAPOUR;
            }
            rows.add(new Row(y, body.span(y), target));
        }
        // Boundaries that sit in a published mixed region use the hatching edges.
        return new Regions(rows, bands, levelY, interfaceY);
    }

    private static Point clamp(Point p, Rect area) {
        return new Point(Math.clamp(p.x(), area.x() + 4, area.right() - 5),
                Math.clamp(p.y(), area.y() + 4, area.bottom() - 5));
    }

    private static PlacedMarker place(Marker marker, Rect area, Body body, List<PlacedMarker> placed) {
        Point root = body.at(marker.at(), area);
        var target = new Target(marker.part(), marker.key());
        if (marker.end() != null) {
            var cap = body.at(marker.end(), area);
            int x = marker.side() == Side.LEFT ? Math.min(cap.x(), body.x(0) - 7) : Math.max(cap.x(), body.x(1) + 7);
            Point top = clamp(new Point(x, cap.y()), area);
            var box = new Rect(top.x() - 3, Math.min(top.y(), root.y()) - 2, 7, Math.abs(root.y() - top.y()) + 5);
            return new PlacedMarker(marker, target, root, top, new int[0], box, false, 1, 0);
        }
        boolean riser = body.geometry().form() == VesselGeometry.Form.SPHERE && marker.side() == Side.FRONT
                && marker.part() == Part.NOZZLE && marker.at().v() < .25;
        int dx = switch (marker.side()) {
            case TOP, BOTTOM -> 0;
            case LEFT, FRONT -> riser ? 1 : -1;
            case RIGHT, REAR -> 1;
        };
        int dy = marker.side() == Side.TOP ? -1 : marker.side() == Side.BOTTOM ? 1 : 0;
        int length = switch (marker.part()) {
            case NOZZLE -> 11;
            case ACCESSORY -> 5;
            default -> 0;
        };
        int stemY = riser ? Math.max(root.y() + 3, body.bottom() + 8) : root.y();
        var stem = clamp(new Point(root.x(), stemY), area);
        int tipX = stem.x() + dx * length;
        if (body.open() && marker.part() == Part.NOZZLE) {
            if (marker.side() == Side.FRONT) tipX = Math.min(tipX, body.x(0) - 9);
            if (marker.side() == Side.REAR) tipX = Math.max(tipX, body.x(1) + 9);
        }
        Point tip = freeTip(clamp(new Point(tipX, stem.y() + dy * length), area), dx != 0, area, placed);
        var elbow = dx == 0 ? new Point(tip.x(), stem.y()) : new Point(stem.x(), tip.y());
        int[] path = {root.x(), root.y(), stem.x(), stem.y(), elbow.x(), elbow.y(), tip.x(), tip.y()};
        return new PlacedMarker(marker, target, root, tip, path, null, marker.side() == Side.REAR, dx, dy);
    }

    /** Spread crowded callouts along the flange rail and leave their leaders on the supplied mounts. */
    private static Point freeTip(Point preferred, boolean alongY, Rect area, List<PlacedMarker> placed) {
        for (int slot = 0; slot < 13; slot++) {
            int shift = (slot + 1) / 2 * (slot % 2 == 0 ? 7 : -7);
            Point candidate = clamp(new Point(preferred.x() + (alongY ? 0 : shift),
                    preferred.y() + (alongY ? shift : 0)), area);
            var hit = new Rect(candidate.x() - 3, candidate.y() - 3, 7, 7);
            if (placed.stream().noneMatch(other -> other.hitBox().overlaps(hit))) return candidate;
        }
        return preferred;
    }

    private static void placeLabel(List<Label> labels, PlacedMarker marker, List<PlacedMarker> markers,
                                   List<Row> rows, List<Rect> steelwork, Rect area, Measure measure) {
        String text = marker.marker().label();
        if (text.isBlank()) return;
        int width = measure.width(text), h = measure.height(), x = marker.tip().x(), y = marker.tip().y();
        if (width > area.w() || h > area.h()) return;
        int centre = Math.clamp(x - width / 2, area.x(), area.right() - width);
        int left = x - width - 4, right = x + 4;
        int near = marker.dx() < 0 ? left : right;
        int far = marker.dx() < 0 ? right : left;
        int middle = y - h / 2, above = y - h - 4, below = y + 4;
        int vertical = marker.dy() > 0 ? below : above;
        int opposite = marker.dy() > 0 ? above : below;
        var candidates = marker.dx() == 0
                ? List.of(new Rect(centre, vertical, width, h), new Rect(near, middle, width, h),
                        new Rect(far, middle, width, h), new Rect(centre, opposite, width, h))
                : List.of(new Rect(near, middle, width, h), new Rect(near, vertical, width, h),
                        new Rect(near, opposite, width, h), new Rect(far, middle, width, h),
                        new Rect(centre, vertical, width, h), new Rect(centre, opposite, width, h));
        var target = marker.target();
        int ink = markerInk(marker.marker());
        for (var candidate : candidates) {
            if (coversShell(candidate, rows) || steelwork.stream().anyMatch(candidate::overlaps)) continue;
            if (addLabel(labels, markers, area, candidate, text, ink, target)) return;
        }
        // A marker crowded at a head, the pane's edge on one side and the shell on the other (a desalter's crude and wash
        // inlets): its label over or under the shell, level with it.
        if (rows.isEmpty()) return;
        int top = rows.stream().mapToInt(Row::y).min().orElseThrow(), bottom = rows.stream().mapToInt(Row::y).max().orElseThrow() + 1;
        for (var candidate : List.of(new Rect(centre, top - h - 3, width, h), new Rect(centre, bottom + 3, width, h))) {
            if (steelwork.stream().anyMatch(candidate::overlaps)) continue;
            if (addLabel(labels, markers, area, candidate, text, ink, target)) return;
        }
    }

    private static boolean coversShell(Rect box, List<Row> rows) {
        for (var row : rows) {
            if (row.y() >= box.y() && row.y() < box.bottom()
                    && box.x() <= row.span().right() && box.right() > row.span().left()) return true;
        }
        return false;
    }

    private static boolean phaseLabel(List<Label> labels, List<Row> rows, List<PlacedMarker> markers, Rect area,
                                      Measure measure, Target target, String text) {
        if (text.isBlank()) return false;
        var phase = rows.stream().filter(r -> r.target().equals(target)).toList();
        int h = measure.height(), width = measure.width(text);
        int lastStart = phase.size() - h;
        for (int step = 0; step <= lastStart; step++) {
            int at = lastStart / 2 + (step + 1) / 2 * (step % 2 == 0 ? -1 : 1);
            var sample = phase.get(at + h / 2).span();
            int x = (sample.left() + sample.right() - width) / 2;
            var box = new Rect(x, phase.get(at).y(), width, h);
            if (fitsPhase(phase, at, box) && addLabel(labels, markers, area, box, text, ink(target), target)) return true;
        }
        return false;
    }

    private static boolean fitsPhase(List<Row> phase, int start, Rect box) {
        for (int i = 0; i < box.h(); i++) {
            var row = phase.get(start + i);
            if (row.y() != box.y() + i || row.span().left() >= box.x() || row.span().right() < box.right())
                return false;
        }
        return true;
    }

    private static boolean addLabel(List<Label> labels, List<PlacedMarker> markers, Rect area, Rect box, String text,
                                    int ink, Target target) {
        if (!box.inside(area) || labels.stream().anyMatch(label -> label.box().overlaps(box))
                || markers.stream().anyMatch(marker -> marker.hitBox().overlaps(box))) return false;
        labels.add(new Label(box, text, ink, target));
        return true;
    }

    private record Edges(Span span, int leftEnd, int rightStart) {
        boolean contains(double x) { return span.contains(x) && (x <= leftEnd || x >= rightStart); }
    }

    private static Edges outline(Row row, List<Row> rows, boolean open) {
        int i = row.y() - rows.getFirst().y();
        if (i + 1 == rows.size() || i == 0 && !open)
            return new Edges(row.span(), row.span().right(), row.span().left());
        var above = rows.get(Math.max(0, i - 1)).span();
        var below = rows.get(i + 1).span();
        return new Edges(row.span(), Math.min(row.span().right(), Math.max(above.left(), below.left())),
                Math.max(row.span().left(), Math.min(above.right(), below.right())));
    }

    /** Draw after the caller draws the panel's HMI well to give both themes the same glass palette. */
    public static void draw(Canvas canvas, Layout layout, @Nullable Target selected) {
        if (layout.rows.isEmpty()) return;
        canvas.clip(layout.area);
        canvas.batch(() -> {
            var body = layout.body;
            var geometry = body.geometry();
            var contents = layout.input.contents();
            for (var piece : steelwork(body)) {
                canvas.fill(piece.x(), piece.y(), piece.right(), piece.bottom(), STEEL);
            }
            for (var row : layout.rows) {
                var span = row.span();
                var target = row.target();
                boolean active = target.equals(selected) && !target.equals(INVENTORY);
                int fill = fill(target, contents, row.y() >= layout.levelY, active);
                canvas.hLine(span.left(), span.right(), row.y(), fill);
                if (target.part() == Part.UNSETTLED) {
                    for (int x = span.left() + Math.floorMod(row.y() - span.left(), 4); x <= span.right(); x += 4)
                        canvas.fill(x, row.y(), x + 1, row.y() + 1, active ? BLUE : WATER);
                }
                if (row.y() == layout.levelY || row.y() == layout.interfaceY && target.part() != Part.UNSETTLED)
                    canvas.hLine(span.left(), span.right(), row.y(), ink(target));
                var edge = outline(row, layout.rows, body.open());
                int steel = INVENTORY.equals(selected) ? Palette.ACCENT : Palette.MUTED;
                canvas.hLine(span.left(), edge.leftEnd(), row.y(), steel);
                canvas.hLine(edge.rightStart(), span.right(), row.y(), steel);
            }
            if (body.open()) drawTank(canvas, body, contents);
            if (geometry.demister()) drawDemister(canvas, body, layout.markers);
            var painter = new FlowsheetPainter(canvas, 0, 0, 1, 1);
            for (var marker : layout.markers) drawMarker(painter, marker, body, layout, selected);
            for (var label : layout.labels)
                canvas.text(label.text(), label.box().x(), label.box().y(), label.target() != null && label.target().equals(selected)
                        ? Palette.ACCENT : label.ink());
        });
        canvas.unclip();
    }

    private static int fill(Target target, Contents contents, boolean condensed, boolean active) {
        return switch (target.part()) {
            case VAPOUR -> active ? 0xFF3C626C : GAS;
            case ORGANIC -> active ? 0xFF986E36 : OIL;
            case AQUEOUS -> active ? 0xFF326F9E : WATER;
            case DENSE -> DenseLabel.blend(EMPTY, contents.denseColour(), active ? .60 : .37);
            case UNSETTLED -> active ? GOLD : OIL;
            default -> condensed && contents.solidVolume() > 0 ? SOLIDS : EMPTY;
        };
    }

    private static int ink(Target target) {
        return switch (target.part()) {
            case ORGANIC -> GOLD;
            case AQUEOUS -> BLUE;
            case DENSE, UNSETTLED, VAPOUR -> Palette.TEXT;
            default -> Palette.MUTED;
        };
    }

    /** The lines outside the shell that also have to leave room for the callouts. */
    private static List<Rect> steelwork(Body body) {
        if (body.open()) {
            var rim = body.span(body.top());
            return List.of(new Rect(rim.left() - 3, body.bottom() + 2, rim.width() + 6, 1));
        }
        if (body.geometry().form() != VesselGeometry.Form.SPHERE) return List.of();
        var pieces = new ArrayList<Rect>(4);
        int equator = body.y(body.geometry().height() / 2), foot = body.bottom() + 7;
        for (double u : new double[]{.2, .8}) {
            int x = body.x(u);
            pieces.add(new Rect(x, equator + 1, 1, foot - equator));
            pieces.add(new Rect(x - 3, foot, 7, 1));
        }
        return pieces;
    }

    private static void drawTank(Canvas c, Body body, Contents contents) {
        var rim = body.span(body.top());
        c.hLine(rim.left() - 2, rim.left() + 4, body.top(), Palette.MUTED);
        c.hLine(rim.right() - 4, rim.right() + 2, body.top(), Palette.MUTED);
        if (!Double.isFinite(contents.roofHeight())) return;
        int roofY = body.y(Math.clamp(contents.roofHeight(), 0, body.shellHeight()));
        c.hLine(rim.left() + 1, rim.right() - 1, roofY - 1, Palette.MUTED);
        c.hLine(rim.left() + 1, rim.right() - 1, roofY, STEEL);
        for (double u : new double[]{.22, .78})
            c.vLine(body.x(u), roofY - 1, Math.min(body.bottom() + 1, roofY + Math.max(2, (int) Math.round(body.pixels() * 1.8))), STEEL);
    }

    private static void drawDemister(Canvas c, Body body, List<PlacedMarker> markers) {
        if (body.bottom() - body.top() < 6) return;
        int y = Math.max(body.top() + 3, body.y(body.geometry().height() - .16 * body.geometry().diameter()));
        var span = body.span(y);
        int x = markers.stream().filter(m -> m.marker().part() == Part.NOZZLE && m.marker().side() == Side.TOP)
                .findFirst().map(m -> m.root().x()).orElseGet(() -> body.x(.5));
        int half = Math.max(2, (int) Math.round(body.geometry().diameter() * body.pixels() * .35));
        int left = Math.max(span.left() + 1, x - half), right = Math.min(span.right() - 1, x + half);
        if (left >= right) return;
        c.hLine(left, right, y, STEEL);
        for (int i = left; i <= right; i += 2) c.fill(i, y - 1, i + 1, y, Palette.MUTED);
    }

    private static int markerInk(Marker marker) {
        if (marker.part() == Part.ACCESSORY) return Palette.WARN;
        if (marker.part() == Part.INSTRUMENT) return Palette.ACCENT;
        return switch (marker.flow()) {
            case UNATTACHED -> STEEL;
            case IDLE -> Palette.MUTED;
            default -> Palette.ACCENT;
        };
    }

    private static void drawMarker(FlowsheetPainter painter, PlacedMarker placed, Body body, Layout layout,
                                   @Nullable Target selected) {
        var c = painter.canvas();
        var marker = placed.marker();
        var tip = placed.tip();
        boolean active = placed.target().equals(selected);
        int colour = active ? Palette.TEXT : markerInk(marker);
        if (placed.gauge() != null) {
            drawGauge(c, placed, body, layout, colour);
        } else {
            painter.wire(placed.path(), false, placed.dashed(), colour);
            if (marker.part() == Part.NOZZLE) {
                int dx = placed.dx(), dy = placed.dy();
                if (marker.flow() == Flow.OUT || marker.flow() == Flow.BOTH) arrow(c, tip.x(), tip.y(), dx, dy, colour);
                if (marker.flow() == Flow.IN || marker.flow() == Flow.BOTH)
                    arrow(c, tip.x() - dx * 5, tip.y() - dy * 5, -dx, -dy, colour);
                if (marker.flow() == Flow.UNATTACHED || marker.flow() == Flow.IDLE) {
                    if (dx == 0) c.hLine(tip.x() - 2, tip.x() + 2, tip.y(), colour);
                    else c.vLine(tip.x(), tip.y() - 3, tip.y() + 3, colour);
                    if (marker.flow() == Flow.IDLE) c.fill(tip.x() - 1, tip.y() - 1, tip.x() + 2, tip.y() + 2, colour);
                }
            } else {
                c.fill(tip.x() - 1, tip.y() - 1, tip.x() + 2, tip.y() + 2, EMPTY);
                c.outline(tip.x() - 2, tip.y() - 2, 5, 5, colour);
                if (marker.part() == Part.ACCESSORY && marker.flow() == Flow.OUT)
                    arrow(c, tip.x() + 4 * placed.dx(), tip.y() + 4 * placed.dy(), placed.dx(), placed.dy(), colour);
            }
        }
        if (active) c.outline(tip.x() - 3, tip.y() - 3, 7, 7, Palette.ACCENT);
    }

    private static void arrow(Canvas c, int x, int y, int dx, int dy, int colour) {
        for (int k = 0; k < 3; k++) {
            int tx = x - dx * k, ty = y - dy * k;
            if (dx == 0) c.hLine(tx - k, tx + k, ty, colour);
            else c.fill(tx, ty - k, tx + 1, ty + k + 1, colour);
        }
    }

    private static void drawGauge(Canvas c, PlacedMarker placed, Body body, Layout layout, int colour) {
        int x = placed.tip().x();
        int top = Math.min(placed.tip().y(), placed.root().y()), bottom = Math.max(placed.tip().y(), placed.root().y());
        int wall = body.x(x < body.x(.5) ? 0 : 1);
        c.hLine(wall, x, top, STEEL);
        c.hLine(wall, x, bottom, STEEL);
        c.fill(x - 1, top, x + 2, bottom + 1, EMPTY);
        c.outline(x - 2, top, 5, bottom - top + 1, colour);
        for (var row : layout.rows) {
            if (row.y() <= top || row.y() >= bottom || row.y() < layout.levelY) continue;
            c.fill(x, row.y(), x + 1, row.y() + 1, ink(row.target()));
        }
    }
}
