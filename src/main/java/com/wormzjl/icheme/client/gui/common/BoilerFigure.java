package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.science.equipment.BoilerElevation;
import com.wormzjl.icheme.science.equipment.BoilerElevation.Piece;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

/**
 * A shell boiler's or a steam kettle's Overview figure (batch 2026-12-09-boiler-revision, D5): its side elevation as its design
 * places it ({@link BoilerElevation}), cut away to show the water to its level, the level set's mark and the steam above, the
 * furnace and tube passes or the kettle's bundle and weir; its nozzles with their valves and captions, the safety valve, the
 * PT-1 and LT-1 instruments and the readouts under the drawing. No Minecraft classes: the screen, the gates and the
 * render tool place the same layout.
 */
public final class BoilerFigure {
    private static final int GAS = 0xFF2B3944, WATER = 0xFF245179, STEEL = 0xFF607481, EMPTY = 0xFF202A31;
    private static final int GOLD = 0xFFFFD595, BLUE = 0xFF9ACDF2, REFRACTORY = 0xFF3C3531, FIRE = 0xFF7A3B22;
    private static final int TUBE = 0xFF8DABB8, CASING = 0xFF3A4650, COAL = 0xFF5A524B, ASH = 0xFF8C8A84;
    /** A port's or an instrument's hit half-size, px. */
    private static final int HIT = 4;
    /** The least drawing height, px: under it the readouts give way, and under a shell this tall nothing is drawn. */
    private static final int MIN_DRAWING = 40, MIN_SHELL = 8;
    private static final int MARGIN = 3, LABEL_GAP = 5;
    /**
     * The least shell height for the fittings' detail, px: under it a valve is its bow tie alone (no actuator, handwheel or
     * second fuel valve), so the page-scale figure reads as the boiler and not its glyphs.
     */
    public static final int DETAIL_SHELL = 48;
    /** Between two readouts joined on one line. */
    public static final String JOIN = "   ";

    public enum Kind { SHELL_BOILER, KETTLE }

    /** A port's accepted flow at its connection. */
    public enum Flow { UNAVAILABLE, IDLE, IN, OUT }

    /** What stands on a port's line: a control valve (feed water, blowdown), the steam stop valve, the fuel train, nothing. */
    public enum Fitting { NONE, CONTROL_VALVE, STOP_VALVE, FUEL_TRAIN }

    /** How a port leaves the elevation: up, down, to the front (left), to the rear (right), or end-on across the drawing. */
    public enum Way { UP, DOWN, FRONT, REAR, ACROSS }

    /**
     * A nozzle: its key (the overview's sample key), its caption ("" for none), its root in the frame (m), the way its line
     * leaves, the end of its line along that way (m: a height for UP and DOWN, a station for FRONT and REAR; NaN to the
     * drawing's edge), what stands on it, its flow and its hover.
     */
    public record Port(String key, String caption, double z, double y, Way way, double end, Fitting fitting, Flow flow,
                       List<String> tooltip) {
        public Port { tooltip = List.copyOf(tooltip); }
    }

    /** An instrument's tag on the drawing at its tap (m), its leader going {@code way} (UP, FRONT or REAR), its hover. */
    public record Instrument(String key, String tag, double z, double y, Way way, List<String> tooltip) {
        public Instrument { tooltip = List.copyOf(tooltip); }
    }

    /** The safety valve on the shell's top at station {@code z}: its tag, whether it relieves now, its hover. */
    public record Relief(String tag, double z, boolean relieving, List<String> tooltip) {
        public Relief { tooltip = List.copyOf(tooltip); }
    }

    /** A line under the drawing, in priority order (the last give way first where the glass is short). */
    public record Readout(String text, int ink) {}

    /** The phase words, and the hover of the water and the steam (level, set, datum). */
    public record Texts(String steam, String water, List<String> waterTip, List<String> steamTip) {
        public Texts { waterTip = List.copyOf(waterTip); steamTip = List.copyOf(steamTip); }
    }

    /**
     * What the figure draws: the kind and the elevation; the level and its set over the shell's bottom, m (null: unknown, the
     * shell drawn empty); whether the heater fires now (null: unknown; the furnace glows while it fires); the hopper's,
     * the ash pit's and the fuel buffer's fill, 0 to 1 (null: not drawn); a hover for any piece kind.
     */
    public record Input(Kind kind, BoilerElevation elevation, List<Port> ports, List<Instrument> instruments,
                        @Nullable Relief relief, @Nullable Double level, @Nullable Double levelSet, @Nullable Boolean firing,
                        @Nullable Double hopper, @Nullable Double ashPit, @Nullable Double buffer,
                        Map<BoilerElevation.Kind, List<String>> pieceTips, List<Readout> readouts, Texts texts) {
        public Input {
            ports = List.copyOf(ports);
            instruments = List.copyOf(instruments);
            pieceTips = Map.copyOf(pieceTips);
            readouts = List.copyOf(readouts);
        }
    }

    /** A text placed on the glass, with what it names (a port's or an instrument's key; null for none). */
    public record Label(Rect box, String text, int ink, @Nullable String key, int plate) {
        public Label(Rect box, String text, int ink, @Nullable String key) { this(box, text, ink, key, 0); }
    }

    private record Frame(double zMin, double scale, int left, int ground) {
        int x(double z) { return left + (int) Math.round((z - zMin) * scale); }
        int y(double y) { return ground - (int) Math.round(y * scale); }
    }

    /** A port's line in px: its points, its tip, its caption's side. */
    private record PlacedPort(Port port, int[] path, int tipX, int tipY, int dx, int dy) {
        Rect hitBox() { return new Rect(tipX - HIT, tipY - HIT, 2 * HIT + 1, 2 * HIT + 1); }
    }

    private record PlacedInstrument(Instrument instrument, int rootX, int rootY, int tipX, int tipY) {
        Rect hitBox() { return new Rect(tipX - HIT, tipY - HIT, 2 * HIT + 1, 2 * HIT + 1); }
    }

    private record Zone(Rect box, List<String> tooltip) {}

    /** The same immutable placement serves clicks, hovers and drawing; coordinates in GUI px. */
    public static final class Layout {
        private final Rect area;
        private final Input input;
        private final @Nullable Frame frame;
        private final List<PlacedPort> ports;
        private final List<PlacedInstrument> instruments;
        private final @Nullable Rect relief;
        private final List<Label> labels;
        private final List<Zone> zones;
        private final List<int[]> leaders;
        private final boolean detailed;

        private Layout(Rect area, Input input, @Nullable Frame frame, List<PlacedPort> ports, List<PlacedInstrument> instruments,
                       @Nullable Rect relief, List<Label> labels, List<Zone> zones, List<int[]> leaders, boolean detailed) {
            this.area = area;
            this.input = input;
            this.frame = frame;
            this.ports = List.copyOf(ports);
            this.instruments = List.copyOf(instruments);
            this.relief = relief;
            this.labels = List.copyOf(labels);
            this.zones = List.copyOf(zones);
            this.leaders = List.copyOf(leaders);
            this.detailed = detailed;
        }

        /** Whether the fittings are drawn in their detail ({@link #DETAIL_SHELL}). */
        public boolean detailed() { return detailed; }

        /** The captions' leader lines, each {x0, y0, x1, y1, x2, y2}: from the nozzle's tip to its caption. */
        public List<int[]> leaders() { return leaders; }

        public Rect area() { return area; }

        public Input input() { return input; }

        /** Every text placed, for the gates. */
        public List<Label> labels() { return labels; }

        /** Whether the elevation is drawn (the glass holds it). */
        public boolean drawn() { return frame != null; }

        /** The port under this point (its tip or its caption), by its key; null elsewhere. */
        public @Nullable String hit(double x, double y) {
            if (!area.contains(x, y)) return null;
            var port = portAt(x, y);
            return port == null ? null : port.port().key();
        }

        /** The hover under this point: a port's, an instrument's, the safety valve's, a piece's, the water's or the steam's. */
        public List<String> tip(double x, double y) {
            if (!area.contains(x, y)) return List.of();
            var port = portAt(x, y);
            if (port != null) return port.port().tooltip();
            for (var placed : instruments) if (placed.hitBox().contains(x, y)) return placed.instrument().tooltip();
            for (var label : labels) if (label.key() != null && label.box().contains(x, y)) {
                for (var placed : instruments) if (placed.instrument().key().equals(label.key())) return placed.instrument().tooltip();
                if (input.relief() != null && label.key().equals(RELIEF)) return input.relief().tooltip();
            }
            if (relief != null && relief.contains(x, y) && input.relief() != null) return input.relief().tooltip();
            for (var zone : zones) if (zone.box().contains(x, y)) return zone.tooltip();
            return List.of();
        }

        private @Nullable PlacedPort portAt(double x, double y) {
            PlacedPort closest = null;
            double nearest = Double.POSITIVE_INFINITY;
            for (var port : ports) {
                if (!port.hitBox().contains(x, y)) continue;
                double dx = x - port.tipX(), dy = y - port.tipY(), distance = dx * dx + dy * dy;
                if (distance < nearest) {
                    closest = port;
                    nearest = distance;
                }
            }
            if (closest != null) return closest;
            for (var label : labels) {
                if (label.key() == null || !label.box().contains(x, y)) continue;
                for (var port : ports) if (port.port().key().equals(label.key())) return port;
            }
            return null;
        }
    }

    private static final String RELIEF = "relief";

    private BoilerFigure() {}

    /**
     * The figure in {@code area}: one caption row over the drawing, or two where one row leaves a top caption out, two
     * place more of them, and the drawing keeps four fifths of its scale.
     */
    public static Layout layout(Rect area, Input input, Measure measure) {
        var one = layout(area, input, measure, 1);
        long wanted = input.ports().stream().filter(p -> !p.caption().isBlank()).count();
        if (captions(one) == wanted) return one;
        var two = layout(area, input, measure, 2);
        // The second row only where the drawing keeps most of its size: a caption left out is in the nozzle's hover.
        boolean kept = one.frame == null || two.frame != null && two.frame.scale() >= .8 * one.frame.scale();
        return kept && captions(two) > captions(one) ? two : one;
    }

    private static long captions(Layout layout) {
        return layout.labels.stream().filter(l -> l.key() != null && layout.ports.stream().anyMatch(p -> p.port().key().equals(l.key()))).count();
    }

    private static Layout layout(Rect area, Input input, Measure measure, int rowsUp) {
        var labels = new ArrayList<Label>();
        var e = input.elevation();
        int lane = Measure.LINE;
        boolean up = input.ports().stream().anyMatch(p -> p.way() == Way.UP && !p.caption().isBlank());
        boolean down = input.ports().stream().anyMatch(p -> p.way() != Way.UP && !p.caption().isBlank());
        int top = area.y() + MARGIN + (up ? rowsUp * lane : 0);
        // The readouts under the drawing, the last first to give way where the drawing would get too short.
        int width = area.w() - 2 * MARGIN;
        var footer = new ArrayList<List<String>>();
        var readouts = joined(input.readouts(), measure, width);
        for (var readout : readouts) {
            var lines = measure.wrap(readout.text(), width);
            boolean whole = lines.stream().allMatch(line -> measure.width(line) <= width)
                    && String.join(" ", lines).equals(readout.text().trim());
            footer.add(whole ? lines : List.of());
        }
        // A readout that is not whole at this width ends the list: the ones after it give way too.
        int shown = 0;
        while (shown < footer.size() && !footer.get(shown).isEmpty()) shown++;
        while (shown > 0 && footerBottom(area, footer, shown) - (down ? lane : 0) - top < MIN_DRAWING) shown--;
        int footerHeight = area.bottom() - MARGIN - footerBottom(area, footer, shown);
        var drawing = new Rect(area.x() + MARGIN, top, width, Math.max(0, area.bottom() - MARGIN - footerHeight - (down ? lane : 0) - top));

        // One scale fits the elevation: its pieces, the top nozzles' risers and the stack cut over them.
        double[] b = e.bounds();
        double zMin = b[0], zMax = b[2], shellTop = e.bottom() + e.diameter(), yMax = shellTop + .3;
        for (var port : input.ports()) {
            if (port.way() == Way.UP && Double.isFinite(port.end())) yMax = Math.max(yMax, port.end());
            if (port.way() == Way.FRONT && Double.isFinite(port.end())) zMin = Math.min(zMin, port.end());
            if (port.way() == Way.REAR && Double.isFinite(port.end())) zMax = Math.max(zMax, port.end());
        }
        if (input.relief() != null) yMax = Math.max(yMax, shellTop + .9);
        int sideRoom = HIT + 1;
        double scale = Math.min((drawing.w() - 2.0 * sideRoom) / (zMax - zMin), (drawing.h() - 2.0 * HIT - 2) / yMax);
        if (!(scale * e.diameter() >= MIN_SHELL) || drawing.h() <= 0) {
            placeFooter(labels, readouts, footer, shown, area.bottom() - MARGIN - footerHeight + 1, area, measure);
            return new Layout(area, input, null, List.of(), List.of(), null, labels, List.of(), List.of(), false);
        }
        // A glass taller than the drawing needs: the lanes, the drawing and the readouts as one block in its middle.
        int needed = (int) Math.round(yMax * scale) + 2 * HIT + 2;
        if (needed < drawing.h()) {
            int spare = drawing.h() - needed;
            drawing = new Rect(drawing.x(), drawing.y() + spare / 2, drawing.w(), needed);
        }
        placeFooter(labels, readouts, footer, shown, drawing.bottom() + (down ? lane : 0) + 1, area, measure);
        int left = drawing.x() + (drawing.w() - (int) Math.round((zMax - zMin) * scale)) / 2;
        int ground = drawing.bottom() - HIT - 1 - (drawing.h() - 2 * HIT - 2 - (int) Math.round(yMax * scale)) / 2;
        var frame = new Frame(zMin, scale, left, ground);
        int stackCut = frame.y(yMax);
        boolean detailed = scale * e.diameter() >= DETAIL_SHELL;

        var ports = new ArrayList<PlacedPort>();
        for (var port : input.ports()) ports.add(place(port, frame, drawing, stackCut));
        var instruments = new ArrayList<PlacedInstrument>();
        for (var instrument : input.instruments()) instruments.add(place(instrument, frame, e, drawing));
        Rect relief = null;
        if (input.relief() != null) {
            int x = frame.x(input.relief().z()), y0 = frame.y(shellTop);
            relief = new Rect(x - 3, y0 - 10, 9, 11);
        }

        // The captions: the top ports' over the drawing, the others under it; each where it is whole, inside the glass, clear
        // of every placed text and hit box; one that finds no place is left to the hover.
        var hits = new ArrayList<Rect>(steel(frame, e, ports, instruments, detailed));
        for (var p : ports) hits.add(p.hitBox());
        for (var p : instruments) hits.add(p.hitBox());
        if (relief != null) hits.add(relief);
        // Each caption at its nozzle: over (or under) its tip, else beside its line at the tip; else in the lane near it, with
        // a leader to the tip. The shorter captions choose first, so "Steam" sits over its riser and "Feed water" beside its own.
        var leaders = new ArrayList<int[]>();
        var byWidth = new ArrayList<>(ports);
        byWidth.sort(java.util.Comparator.comparingInt(p -> measure.width(p.port().caption())));
        for (var p : byWidth) {
            String text = p.port().caption();
            if (text.isBlank()) continue;
            int w = measure.width(text), h = measure.height();
            boolean upward = p.dy() < 0;
            int near = upward ? drawing.y() - lane : drawing.bottom() + 1;
            // Over the tip, then over it held inside the glass (a nozzle near the glass's edge keeps its caption at that edge).
            int held = Math.clamp(p.tipX() - w / 2, area.x() + MARGIN, Math.max(area.x() + MARGIN, area.right() - MARGIN - w));
            var candidates = new ArrayList<Rect>(List.of(new Rect(p.tipX() - w / 2, near, w, h), new Rect(held, near, w, h),
                    new Rect(p.tipX() + 2, p.tipY() - h / 2, w, h), new Rect(p.tipX() - w - 2, p.tipY() - h / 2, w, h),
                    new Rect(p.tipX() + 2, upward ? p.tipY() + 2 : p.tipY() - h - 2, w, h),
                    new Rect(p.tipX() - w - 2, upward ? p.tipY() + 2 : p.tipY() - h - 2, w, h)));
            for (int row = 0; row < (upward ? rowsUp : 1); row++) {
                int laneY = upward ? drawing.y() - (row + 1) * lane : drawing.bottom() + 1;
                // At either end of the lane: a neighbour's caption takes the middle (a kettle's Blowdown beside its Feed water).
                candidates.add(new Rect(area.x() + MARGIN, laneY, w, h));
                candidates.add(new Rect(area.right() - MARGIN - w, laneY, w, h));
                for (int shift = 0; shift <= area.w(); shift += 4) {
                    candidates.add(new Rect(p.tipX() + 2 + shift, laneY, w, h));
                    candidates.add(new Rect(p.tipX() - w - 2 - shift, laneY, w, h));
                }
                if (row > 0) {
                    candidates.add(new Rect(p.tipX() - w / 2, laneY, w, h));
                    candidates.add(new Rect(p.tipX() + 2, laneY, w, h));
                    candidates.add(new Rect(p.tipX() - w - 2, laneY, w, h));
                }
            }
            for (var candidate : candidates) {
                if (!add(labels, hits, area, candidate, text, Palette.MUTED, p.port().key(), p.hitBox())) continue;
                var leader = leader(p, candidate);
                if (leader != null) leaders.add(leader);
                break;
            }
        }
        if (input.relief() != null && relief != null) {
            String tag = input.relief().tag();
            int w = measure.width(tag), h = measure.height(), x = relief.x(), y0 = relief.y();
            int ink = input.relief().relieving() ? Palette.WARN : Palette.ACCENT;
            var candidates = List.of(new Rect(relief.right() + 1, y0, w, h), new Rect(x - w - 1, y0, w, h),
                    new Rect(relief.right() + 1, y0 - h, w, h), new Rect(x - w - 1, y0 - h, w, h));
            for (var candidate : candidates) if (add(labels, hits, area, candidate, tag, ink, RELIEF, relief)) break;
        }
        for (var p : instruments) {
            String tag = p.instrument().tag();
            int w = measure.width(tag), h = measure.height();
            var candidates = new ArrayList<Rect>();
            int midY = p.tipY() - h / 2;
            if (p.instrument().way() == Way.FRONT) candidates.add(new Rect(p.tipX() - HIT - w - 1, midY, w, h));
            candidates.add(new Rect(p.tipX() + HIT + 1, midY, w, h));
            candidates.add(new Rect(p.tipX() - HIT - w - 1, midY, w, h));
            candidates.add(new Rect(p.tipX() - w / 2, p.tipY() - HIT - h, w, h));
            for (var candidate : candidates)
                if (add(labels, hits, area, candidate, tag, Palette.ACCENT, p.instrument().key(), p.hitBox())) break;
        }

        // The phase words inside their own space where whole; the hover names them where they are not.
        var shell = e.piece(BoilerElevation.Kind.SHELL);
        var zones = new ArrayList<Zone>();
        if (shell != null) {
            int sx0 = frame.x(shell.z0()) + 1, sx1 = frame.x(shell.z1()) - 1, sTop = frame.y(shell.y1()) + 1, sBottom = frame.y(shell.y0()) - 1;
            if (input.level() != null) {
                int levelY = frame.y(shell.y0() + input.level());
                zones.add(new Zone(new Rect(sx0, sTop, sx1 - sx0, Math.max(0, levelY - sTop)), input.texts().steamTip()));
                zones.add(new Zone(new Rect(sx0, levelY, sx1 - sx0, Math.max(0, sBottom - levelY + 1)), input.texts().waterTip()));
                phase(labels, hits, area, measure, input.texts().steam(), sx0, sx1, sTop, levelY - 1, Palette.TEXT, GAS);
                phase(labels, hits, area, measure, input.texts().water(), sx0, sx1, levelY + 1, sBottom, BLUE, WATER);
            }
        }
        for (var piece : e.pieces()) {
            var tip = input.pieceTips().get(piece.kind());
            if (tip == null || tip.isEmpty()) continue;
            double crest = piece.kind() == BoilerElevation.Kind.WEIR && input.levelSet() != null
                    ? Math.max(piece.y1(), e.bottom() + input.levelSet()) : piece.y1();
            int x0 = frame.x(piece.z0()), x1 = frame.x(piece.z1()), y0 = frame.y(crest), y1 = frame.y(piece.y0());
            // A thin piece (the weir's plate) keeps a hover three pixels wide.
            int zx = Math.min(x0, x1), zw = Math.abs(x1 - x0) + 1;
            if (zw < 3) {
                zx = (x0 + x1) / 2 - 1;
                zw = 3;
            }
            zones.addFirst(new Zone(new Rect(zx, Math.min(y0, y1), zw, Math.abs(y1 - y0) + 1), tip));
        }
        return new Layout(area, input, frame, ports, instruments, relief, labels, zones, leaders, detailed);
    }

    /**
     * A caption's leader where it sits away from its nozzle's tip: up (or down) from the tip to the caption's middle, then
     * across to its near edge; null where it is beside or over the tip.
     */
    private static int @Nullable [] leader(PlacedPort p, Rect box) {
        int x = p.tipX(), y = p.tipY();
        boolean over = box.x() - 3 <= x && x <= box.right() + 2;
        int gap = p.dy() < 0 ? y - box.bottom() : box.y() - y;
        if (over && gap <= HIT + 3) return null;
        if (!over && Math.abs(box.y() + box.h() / 2 - y) <= box.h()) return null;
        int mid = box.y() + box.h() / 2 - 1;
        int edge = x < box.x() ? box.x() - 2 : box.right() + 1;
        int from = p.dy() < 0 ? y - 3 : y + 3;
        return over ? new int[]{x, from, x, p.dy() < 0 ? box.bottom() + 1 : box.y() - 2, x, p.dy() < 0 ? box.bottom() + 1 : box.y() - 2}
                : new int[]{x, from, x, mid, edge, mid};
    }

    /** What the drawing occupies outside the shell's inside: the pieces' boxes (not the internals), the lines and fittings. */
    private static List<Rect> steel(Frame f, BoilerElevation e, List<PlacedPort> ports, List<PlacedInstrument> instruments, boolean detailed) {
        var out = new ArrayList<Rect>();
        for (var piece : e.pieces()) {
            switch (piece.kind()) {
                case FURNACE, TUBES, REVERSAL, ELEMENT_RODS, BUNDLE, WEIR -> { continue; }
                default -> {}
            }
            double z1 = piece.z1() + (piece.kind() == BoilerElevation.Kind.SHELL ? piece.extra() : 0);
            int x0 = f.x(Math.min(piece.z0(), z1)), x1 = f.x(Math.max(piece.z0(), z1));
            int y0 = f.y(Math.max(piece.y0(), piece.y1())), y1 = f.y(Math.min(piece.y0(), piece.y1()));
            out.add(new Rect(x0 - 1, y0 - 1, x1 - x0 + 3, y1 - y0 + 3));
        }
        for (var port : ports) {
            int[] p = port.path();
            for (int i = 0; i + 3 < p.length; i += 2)
                out.add(new Rect(Math.min(p[i], p[i + 2]) - 1, Math.min(p[i + 1], p[i + 3]) - 1, Math.abs(p[i + 2] - p[i]) + 3, Math.abs(p[i + 3] - p[i + 1]) + 3));
            if (port.port().fitting() != Fitting.NONE) {
                int half = detailed ? 6 : 3;
                out.add(new Rect((p[0] + p[2]) / 2 - half, (p[1] + p[3]) / 2 - half, 2 * half + 1, 2 * half + 1));
            }
        }
        for (var placed : instruments)
            out.add(new Rect(Math.min(placed.rootX(), placed.tipX()), Math.min(placed.rootY(), placed.tipY()),
                    Math.abs(placed.tipX() - placed.rootX()) + 1, Math.abs(placed.tipY() - placed.rootY()) + 1));
        return out;
    }

    /** The readouts on one line where they fit it whole, each as it is elsewhere. */
    static List<Readout> joined(List<Readout> readouts, Measure measure, int width) {
        if (readouts.size() < 2) return readouts;
        var text = String.join(JOIN, readouts.stream().map(Readout::text).toList());
        return measure.width(text) <= width ? List.of(new Readout(text, readouts.getFirst().ink())) : readouts;
    }

    private static void placeFooter(List<Label> labels, List<Readout> readouts, List<List<String>> footer, int shown, int y, Rect area, Measure measure) {
        for (int i = 0; i < shown; i++) {
            for (String line : footer.get(i)) {
                labels.add(new Label(new Rect(area.x() + MARGIN, y, measure.width(line), measure.height()), line,
                        readouts.get(i).ink(), null));
                y += Measure.LINE;
            }
        }
    }

    private static int footerBottom(Rect area, List<List<String>> footer, int shown) {
        int lines = 0;
        for (int i = 0; i < shown; i++) lines += footer.get(i).size();
        return area.bottom() - MARGIN - lines * Measure.LINE + (lines > 0 ? 1 : 0);
    }

    private static boolean add(List<Label> labels, List<Rect> hits, Rect area, Rect box, String text, int ink,
                               @Nullable String key, @Nullable Rect own) {
        var inner = new Rect(area.x() + 1, area.y() + 1, area.w() - 2, area.h() - 2);
        if (!box.inside(inner)) return false;
        // Two texts on one row keep a word's gap, so neighbouring captions do not read as one phrase.
        var spaced = new Rect(box.x() - LABEL_GAP, box.y(), box.w() + 2 * LABEL_GAP, box.h());
        for (var label : labels) if (label.box().overlaps(spaced)) return false;
        for (var hit : hits) if (hit != own && hit.overlaps(box)) return false;
        labels.add(new Label(box, text, ink, key));
        return true;
    }

    private static void phase(List<Label> labels, List<Rect> hits, Rect area, Measure measure, String text, int x0, int x1,
                              int top, int bottom, int ink, int plate) {
        if (text.isBlank()) return;
        int w = measure.width(text), h = measure.height();
        if (bottom - top + 1 < h || x1 - x0 < w + 2) return;
        int x = (x0 + x1 - w) / 2;
        // Inside the shell: clear of the other texts and the nozzles' and instruments' marks, over the internals on a plate.
        var marks = hits.stream().filter(r -> r.w() <= 2 * HIT + 1 && r.h() <= 2 * HIT + 1).toList();
        for (int step = 0; step < 2 * (bottom - top + 1); step++) {
            int at = (top + bottom - h) / 2 + (step + 1) / 2 * (step % 2 == 0 ? -1 : 1);
            if (at < top || at + h - 1 > bottom) continue;
            var box = new Rect(x, at, w, h);
            if (add(labels, marks, area, box, text, ink, null, null)) {
                var placed = labels.removeLast();
                labels.add(new Label(placed.box(), placed.text(), placed.ink(), null, plate));
                return;
            }
        }
    }

    private static PlacedPort place(Port port, Frame f, Rect drawing, int stackCut) {
        int x = f.x(port.z()), y = f.y(port.y());
        int top = Math.max(drawing.y() + HIT, stackCut), bottom = drawing.bottom() - HIT;
        return switch (port.way()) {
            case UP -> {
                int tip = Double.isFinite(port.end()) ? Math.max(top, f.y(port.end())) : top;
                yield new PlacedPort(port, new int[]{x, y, x, tip}, x, tip, 0, -1);
            }
            case DOWN, ACROSS -> new PlacedPort(port, new int[]{x, y, x, bottom}, x, bottom, 0, 1);
            case FRONT -> {
                int end = Double.isFinite(port.end()) ? f.x(port.end()) : drawing.x() + HIT;
                end = Math.max(drawing.x() + HIT, end);
                yield new PlacedPort(port, new int[]{x, y, end, y, end, bottom}, end, bottom, 0, 1);
            }
            case REAR -> {
                int end = Double.isFinite(port.end()) ? f.x(port.end()) : drawing.right() - HIT;
                end = Math.min(drawing.right() - HIT - 1, end);
                yield new PlacedPort(port, new int[]{x, y, end, y, end, bottom}, end, bottom, 0, 1);
            }
        };
    }

    private static PlacedInstrument place(Instrument instrument, Frame f, BoilerElevation e, Rect drawing) {
        int x = f.x(instrument.z()), y = f.y(instrument.y());
        return switch (instrument.way()) {
            case UP -> new PlacedInstrument(instrument, x, y, x, Math.max(drawing.y() + HIT, y - 7));
            case FRONT -> new PlacedInstrument(instrument, x, y, Math.max(drawing.x() + HIT, x - 7), y);
            default -> new PlacedInstrument(instrument, x, y, Math.min(drawing.right() - HIT - 1, x + 7), y);
        };
    }

    /** Draw on the HMI glass the caller drew; {@code selected} the selected port's key. */
    public static void draw(Canvas canvas, Layout layout, @Nullable String selected) {
        canvas.clip(layout.area);
        canvas.batch(() -> {
            if (layout.frame != null) drawElevation(canvas, layout, selected);
            for (var l : layout.leaders) {
                for (int y = Math.min(l[1], l[3]); y <= Math.max(l[1], l[3]); y += 2) canvas.fill(l[0], y, l[0] + 1, y + 1, Palette.LINE);
                for (int x = Math.min(l[2], l[4]); x <= Math.max(l[2], l[4]); x += 2) canvas.fill(x, l[3], x + 1, l[3] + 1, Palette.LINE);
            }
            for (var label : layout.labels) {
                boolean active = label.key() != null && label.key().equals(selected);
                if (label.plate() != 0) canvas.fill(label.box().x() - 1, label.box().y(), label.box().right() + 1, label.box().bottom() - 1, label.plate());
                canvas.text(label.text(), label.box().x(), label.box().y(), active ? Palette.ACCENT : label.ink());
            }
        });
        canvas.unclip();
    }

    private static void drawElevation(Canvas c, Layout layout, @Nullable String selected) {
        var f = layout.frame;
        var input = layout.input;
        var e = input.elevation();
        var drawing = e.bounds();
        int stackCut = layout.ports.stream().filter(p -> p.dy() < 0).mapToInt(PlacedPort::tipY).min()
                .orElse(f.y(e.bottom() + e.diameter() + .3));
        stackCut = Math.min(stackCut, f.y(e.bottom() + e.diameter() + .3));
        // The ground under the unit.
        c.hLine(f.x(drawing[0]) - 2, f.x(drawing[2]) + 2, f.ground(), Palette.LINE);
        var shell = e.piece(BoilerElevation.Kind.SHELL);
        var cone = e.piece(BoilerElevation.Kind.CONE);
        for (var piece : e.pieces()) {
            switch (piece.kind()) {
                case SADDLE -> saddle(c, f, piece, shell);
                case STACK -> stack(c, f, piece, stackCut);
                case SMOKE_BOX, ELEMENTS -> box(c, f, piece, CASING, Palette.MUTED);
                case CHANNEL -> box(c, f, piece, STEEL, Palette.MUTED);
                case SHELL -> vessel(c, f, shell, cone, input);
                default -> {}
            }
        }
        // The internals, cut away, over the water.
        boolean firing = Boolean.TRUE.equals(input.firing());
        for (var piece : e.pieces()) {
            switch (piece.kind()) {
                case FURNACE -> {
                    box(c, f, piece, firing ? FIRE : REFRACTORY, Palette.LINE);
                    if (firing) flame(c, f, piece);
                }
                case REVERSAL -> box(c, f, piece, REFRACTORY, Palette.LINE);
                case TUBES -> tubes(c, f, piece);
                case ELEMENT_RODS -> rods(c, f, piece);
                case BUNDLE -> bundle(c, f, piece);
                case WEIR -> {
                    // The crest holds the level: up to the published level set.
                    double crest = input.levelSet() == null ? piece.y1() : Math.max(piece.y1(), e.bottom() + input.levelSet());
                    c.fill(f.x(piece.z0()), f.y(crest), Math.max(f.x(piece.z1()), f.x(piece.z0()) + 1), f.y(piece.y0()), STEEL);
                }
                default -> {}
            }
        }
        if (input.levelSet() != null && shell != null) setMark(c, f, shell, cone, shell.y0() + input.levelSet());
        // The front: doors, the feeder, the burner.
        for (var piece : e.pieces()) {
            switch (piece.kind()) {
                case DOOR -> box(c, f, piece, STEEL, Palette.MUTED);
                case FIRING_DOOR -> box(c, f, piece, REFRACTORY, Palette.LINE);
                case ASH_DOOR -> pit(c, f, piece, input.ashPit());
                case SCREW -> box(c, f, piece, STEEL, Palette.LINE);
                case HOPPER -> hopper(c, f, piece, input.hopper());
                case ASH_SPOUT -> spout(c, f, piece);
                case BURNER -> burner(c, f, piece, input.buffer(), firing);
                default -> {}
            }
        }
        for (var placed : layout.ports) port(c, placed, placed.port().key().equals(selected), layout.detailed);
        if (layout.relief != null && input.relief() != null) relief(c, layout.relief, input.relief().relieving());
        for (var placed : layout.instruments) instrument(c, placed);
    }

    /** The shell's span at height {@code y} (m): the shell's box with its dished rear head, and a kettle's cone. */
    private static double[] span(Piece shell, @Nullable Piece cone, double y) {
        if (y < shell.y0() || y > shell.y1()) return null;
        double left = shell.z0(), right = shell.z1();
        if (shell.extra() > 0) {
            double r = (shell.y1() - shell.y0()) / 2, t = (y - (shell.y0() + r)) / r;
            right += shell.extra() * Math.sqrt(Math.max(0, 1 - t * t));
        }
        if (cone != null) {
            double small = cone.extra();
            if (y <= small) left = cone.z0();
            else left = cone.z0() + (y - small) / (cone.y1() - small) * (cone.z1() - cone.z0());
        }
        return new double[]{left, right};
    }

    private static void vessel(Canvas c, Frame f, Piece shell, @Nullable Piece cone, Input input) {
        int top = f.y(shell.y1()), bottom = f.y(shell.y0());
        Integer levelY = input.level() == null ? null : f.y(shell.y0() + Math.clamp(input.level(), 0, shell.y1() - shell.y0()));
        int previousLeft = Integer.MIN_VALUE, previousRight = Integer.MIN_VALUE;
        for (int y = top; y <= bottom; y++) {
            double h = shell.y0() + (f.ground() - y) / f.scale();
            var s = span(shell, cone, Math.clamp(h, shell.y0(), shell.y1()));
            if (s == null) continue;
            int x0 = f.x(s[0]), x1 = f.x(s[1]);
            int fill = levelY == null ? EMPTY : y >= levelY ? WATER : GAS;
            c.hLine(x0, x1, y, fill);
            if (levelY != null && y == levelY) c.hLine(x0, x1, y, BLUE);
            boolean edge = y == top || y == bottom;
            if (edge) c.hLine(x0, x1, y, Palette.MUTED);
            else {
                c.hLine(Math.min(x0, previousLeft == Integer.MIN_VALUE ? x0 : previousLeft), x0, y, Palette.MUTED);
                c.hLine(x1, Math.max(x1, previousRight == Integer.MIN_VALUE ? x1 : previousRight), y, Palette.MUTED);
            }
            previousLeft = x0;
            previousRight = x1;
        }
        // A flat plate stands at each end of a shell boiler's shell; a kettle's shell meets its cone.
        c.vLine(f.x(shell.z0()), top - 1, bottom + 1, Palette.MUTED);
        if (shell.extra() == 0) c.vLine(f.x(shell.z1()), top - 1, bottom + 1, Palette.MUTED);
    }

    private static void setMark(Canvas c, Frame f, Piece shell, @Nullable Piece cone, double height) {
        if (height < shell.y0() || height > shell.y1()) return;
        var s = span(shell, cone, height);
        int y = f.y(height), x0 = f.x(s[0]), x1 = f.x(s[1]);
        for (int x = x0 + 1; x < x1; x += 3) c.fill(x, y, x + 1, y + 1, GOLD);
        // The set's pointer outside the rear plate.
        for (int k = 0; k < 3; k++) c.fill(x1 + 1 + k, y - k, x1 + 2 + k, y + k + 1, GOLD);
    }

    private static void box(Canvas c, Frame f, Piece p, int fill, int edge) {
        int x0 = f.x(Math.min(p.z0(), p.z1())), x1 = f.x(Math.max(p.z0(), p.z1())), y0 = f.y(Math.max(p.y0(), p.y1())), y1 = f.y(Math.min(p.y0(), p.y1()));
        if (x1 <= x0) x1 = x0 + 1;
        if (y1 <= y0) y1 = y0 + 1;
        c.fill(x0, y0, x1 + 1, y1 + 1, fill);
        c.outline(x0, y0, x1 - x0 + 1, y1 - y0 + 1, edge);
    }

    private static void saddle(Canvas c, Frame f, Piece p, @Nullable Piece shell) {
        int x0 = f.x(p.z0()), x1 = f.x(p.z1()), top = f.y(p.y1()), bottom = f.ground();
        int inset = Math.max(1, (x1 - x0) / 4);
        for (int y = top; y < bottom; y++) {
            int k = (int) Math.round((double) (bottom - y) / Math.max(1, bottom - top) * inset);
            c.hLine(x0 + k, x1 - k, y, STEEL);
        }
        c.hLine(x0 - 1, x1 + 1, bottom - 1, Palette.MUTED);
    }

    private static void stack(Canvas c, Frame f, Piece p, int cut) {
        int x0 = f.x(p.z0()), x1 = Math.max(f.x(p.z1()), x0 + 2), bottom = f.y(p.y0()), top = Math.max(cut, f.y(p.y1()));
        c.fill(x0, top, x1 + 1, bottom, STEEL);
        c.vLine(x0, top - 1, bottom, Palette.MUTED);
        c.vLine(x1, top - 1, bottom, Palette.MUTED);
        // Cut short where it rises past the drawing: the break line.
        if (top > f.y(p.y1())) for (int x = x0; x <= x1; x++) c.fill(x, top + ((x - x0) % 2), x + 1, top + ((x - x0) % 2) + 1, Palette.MUTED);
        else c.hLine(x0, x1, top, Palette.MUTED);
    }

    private static void flame(Canvas c, Frame f, Piece p) {
        int x0 = f.x(p.z0()) + 2, x1 = f.x(p.z1()) - 2, y0 = f.y(p.y1()) + 2, y1 = f.y(p.y0()) - 2;
        if (x1 - x0 < 4 || y1 - y0 < 2) return;
        int mid = (y0 + y1) / 2, reach = x0 + (x1 - x0) * 2 / 3;
        for (int x = x0; x <= reach; x++) {
            int half = Math.max(0, (int) Math.round((y1 - y0) / 2.0 * (1 - (double) (x - x0) / (reach - x0 + 1)) * .8));
            c.fill(x, mid - half, x + 1, mid + half + 1, Palette.WARN);
        }
    }

    private static void tubes(Canvas c, Frame f, Piece p) {
        int x0 = f.x(p.z0()), x1 = f.x(p.z1()), y0 = f.y(p.y1()), y1 = f.y(p.y0());
        for (int y = y0 + 1; y <= y1; y += 2) c.hLine(x0, x1, y, TUBE);
    }

    private static void rods(Canvas c, Frame f, Piece p) {
        int x0 = f.x(p.z0()), x1 = f.x(p.z1()), y0 = f.y(p.y1()), y1 = f.y(p.y0());
        int step = Math.max(2, (y1 - y0) / 3);
        for (int y = y0 + 1; y <= y1; y += step) {
            c.hLine(x0, x1, y, Palette.WARN);
            c.vLine(x0, y - 1, y + 1, Palette.WARN);
        }
    }

    private static void bundle(Canvas c, Frame f, Piece p) {
        int x0 = f.x(p.z0()), x1 = f.x(p.z1()), y0 = f.y(p.y1()), y1 = f.y(p.y0());
        for (int y = y0; y <= y1; y += 2) c.hLine(x0, x1, y, TUBE);
        // The U-bends' end.
        c.vLine(x1, y0 - 1, y1 + 1, TUBE);
        c.vLine(x0, y0 - 1, y1 + 1, Palette.MUTED);
    }

    private static void hopper(Canvas c, Frame f, Piece p, @Nullable Double fill) {
        int top = f.y(p.y1()), bottom = f.y(p.y0()), left = f.x(p.z0()), right = f.x(p.z1());
        double mid = (p.z0() + p.z1()) / 2;
        int fillTop = fill == null ? bottom + 1 : bottom - (int) Math.round(Math.clamp(fill, 0, 1) * (bottom - top));
        for (int y = top; y <= bottom; y++) {
            double t = (double) (y - top) / Math.max(1, bottom - top), half = (p.z1() - p.z0()) / 2 * (1 - t) + p.extra() * t;
            int x0 = f.x(mid - half), x1 = f.x(mid + half);
            c.hLine(x0, x1, y, y >= fillTop ? COAL : EMPTY);
            c.fill(x0, y, x0 + 1, y + 1, Palette.MUTED);
            c.fill(x1, y, x1 + 1, y + 1, Palette.MUTED);
        }
        c.hLine(left - 1, left + 1, top, Palette.MUTED);
        c.hLine(right - 1, right + 1, top, Palette.MUTED);
    }

    private static void pit(Canvas c, Frame f, Piece p, @Nullable Double fill) {
        box(c, f, p, EMPTY, Palette.LINE);
        if (fill == null) return;
        int x0 = f.x(p.z0()) + 1, x1 = f.x(p.z1()) - 1, y1 = f.y(p.y0()) - 1, y0 = f.y(p.y1()) + 1;
        int h = (int) Math.round(Math.clamp(fill, 0, 1) * (y1 - y0 + 1));
        if (h > 0 && x1 >= x0) c.fill(x0, y1 - h + 1, x1 + 1, y1 + 1, ASH);
    }

    private static void spout(Canvas c, Frame f, Piece p) {
        int x0 = f.x(p.z0()), x1 = Math.max(f.x(p.z1()), x0 + 2), y0 = f.y(p.y1()), y1 = f.y(p.y0());
        c.fill(x0, y0, x1 + 1, y1, STEEL);
        c.vLine(x0, y0 - 1, y1, Palette.MUTED);
        c.vLine(x1, y0 - 1, y1, Palette.MUTED);
        c.hLine(x0, x1, y0, Palette.MUTED);
    }

    private static void burner(Canvas c, Frame f, Piece p, @Nullable Double buffer, boolean firing) {
        box(c, f, p, CASING, Palette.MUTED);
        int x0 = f.x(p.z0()), x1 = f.x(p.z1()), y0 = f.y(p.y1()), y1 = f.y(p.y0());
        // The fuel buffer's fill: a gauge inside the fan box's front.
        if (buffer != null && y1 - y0 >= 6 && x1 - x0 >= 4) {
            int gx = x0 + 2, gTop = y0 + 2, gBottom = y1 - 2;
            c.fill(gx, gTop, gx + 2, gBottom + 1, EMPTY);
            int h = (int) Math.round(Math.clamp(buffer, 0, 1) * (gBottom - gTop + 1));
            if (h > 0) c.fill(gx, gBottom - h + 1, gx + 2, gBottom + 1, GOLD);
        }
        if (firing) c.fill(x1 - 2, (y0 + y1) / 2 - 1, x1, (y0 + y1) / 2 + 1, Palette.WARN);
    }

    private static int ink(PlacedPort placed, boolean selected) {
        if (selected) return Palette.TEXT;
        return switch (placed.port().flow()) {
            case UNAVAILABLE -> Palette.LINE;
            case IDLE -> Palette.MUTED;
            case IN, OUT -> Palette.ACCENT;
        };
    }

    private static void port(Canvas c, PlacedPort placed, boolean selected, boolean detailed) {
        int ink = ink(placed, selected);
        int[] p = placed.path();
        for (int i = 0; i + 3 < p.length; i += 2) {
            if (p[i] == p[i + 2]) c.vLine(p[i], p[i + 1], p[i + 3], ink);
            else c.hLine(p[i], p[i + 2], p[i + 1], ink);
            c.fill(p[i + 2], p[i + 3], p[i + 2] + 1, p[i + 3] + 1, ink);
        }
        // An end-on nozzle (across the drawing) shows its mouth as a ring at its root.
        if (placed.port().way() == Way.ACROSS) c.outline(p[0] - 1, p[1] - 1, 3, 3, ink);
        // The fitting on the line's first leg, midway.
        int fx = (p[0] + p[2]) / 2, fy = (p[1] + p[3]) / 2;
        boolean vertical = p[0] == p[2];
        switch (placed.port().fitting()) {
            case CONTROL_VALVE -> { valve(c, fx, fy, vertical, ink); if (detailed) actuator(c, fx, fy, vertical, ink); }
            case STOP_VALVE -> { valve(c, fx, fy, vertical, ink); if (detailed) handwheel(c, fx, fy, vertical, ink); }
            case FUEL_TRAIN -> {
                if (!detailed) {
                    valve(c, fx, fy, vertical, ink);
                    break;
                }
                int span = vertical ? Math.abs(p[3] - p[1]) : Math.abs(p[2] - p[0]);
                int step = Math.max(4, Math.min(7, span / 3));
                int sx = vertical ? 0 : Integer.signum(p[2] - p[0]) * step / 2, sy = vertical ? Integer.signum(p[3] - p[1]) * step / 2 : 0;
                valve(c, fx - sx, fy - sy, vertical, ink);
                valve(c, fx + sx, fy + sy, vertical, ink);
            }
            case NONE -> {}
        }
        int x = placed.tipX(), y = placed.tipY();
        var flow = placed.port().flow();
        int dy = placed.dy();
        if (flow == Flow.OUT) arrow(c, x, y, dy, ink);
        else if (flow == Flow.IN) arrow(c, x, y - dy * 4, -dy, ink);
        else {
            if (flow == Flow.UNAVAILABLE) c.fill(x - 1, y - 1, x + 2, y + 2, Palette.BG);
            c.outline(x - 2, y - 2, 5, 5, ink);
        }
        if (selected) c.outline(x - HIT - 1, y - HIT - 1, 2 * HIT + 3, 2 * HIT + 3, Palette.ACCENT);
    }

    /** A vertical arrow's head at ({@code x}, {@code y}) pointing {@code dy}. */
    private static void arrow(Canvas c, int x, int y, int dy, int ink) {
        for (int k = 0; k < 3; k++) c.hLine(x - k, x + k, y - dy * k, ink);
    }

    /** A gate valve's bow tie across its line. */
    private static void valve(Canvas c, int x, int y, boolean vertical, int ink) {
        for (int k = -2; k <= 2; k++) {
            int half = Math.abs(k);
            if (vertical) c.hLine(x - half, x + half, y + k, ink);
            else c.vLine(x + k, y - half - 1, y + half + 1, ink);
        }
    }

    private static void actuator(Canvas c, int x, int y, boolean vertical, int ink) {
        if (vertical) {
            c.hLine(x + 1, x + 4, y, ink);
            c.vLine(x + 4, y - 3, y + 3, ink);
            c.vLine(x + 5, y - 2, y + 2, ink);
        } else {
            c.vLine(x, y - 4, y - 1, ink);
            c.hLine(x - 3, x + 3, y - 4, ink);
            c.hLine(x - 2, x + 2, y - 5, ink);
        }
    }

    private static void handwheel(Canvas c, int x, int y, boolean vertical, int ink) {
        if (vertical) {
            c.hLine(x - 5, x - 1, y, ink);
            c.vLine(x - 5, y - 3, y + 3, ink);
        } else {
            c.vLine(x, y - 5, y - 1, ink);
            c.hLine(x - 3, x + 3, y - 5, ink);
        }
    }

    private static void relief(Canvas c, Rect box, boolean relieving) {
        int ink = relieving ? Palette.WARN : Palette.ACCENT;
        int x = box.x() + 3, foot = box.bottom() - 1;
        // The inlet up from the top, the body, the spring bonnet, the outlet to the rear with its discharge.
        c.vLine(x, foot - 3, foot + 1, ink);
        valve(c, x, foot - 5, true, ink);
        c.fill(x - 1, box.y(), x + 2, foot - 7, ink);
        c.hLine(x + 1, box.right() - 1, foot - 5, ink);
        if (relieving) for (int k = 0; k < 3; k++) c.vLine(box.right() - 1 - k, foot - 5 - k, foot - 5 + k + 1, ink);
    }

    private static void instrument(Canvas c, PlacedInstrument p) {
        int x = p.tipX(), y = p.tipY();
        if (p.rootX() == x) c.vLine(x, Math.min(y, p.rootY()), Math.max(y, p.rootY()), Palette.ACCENT);
        else c.hLine(Math.min(x, p.rootX()), Math.max(x, p.rootX()), y, Palette.ACCENT);
        c.fill(x - 2, y - 2, x + 3, y + 3, EMPTY);
        c.outline(x - 2, y - 2, 5, 5, Palette.ACCENT);
        c.fill(p.rootX(), p.rootY(), p.rootX() + 1, p.rootY() + 1, Palette.ACCENT);
    }
}
