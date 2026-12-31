package com.wormzjl.icheme.client.gui.control;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.flowsheet.ColumnBlock;
import com.wormzjl.icheme.client.gui.flowsheet.SheetLayout;
import com.wormzjl.icheme.client.gui.flowsheet.Symbol;
import com.wormzjl.icheme.runtime.control.PlantBubbles;
import com.wormzjl.icheme.runtime.control.PlantSheet;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetSolver;
import com.wormzjl.icheme.science.flowsheet.sizing.SizingFacts;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

/**
 * A DCS's plant sheet on the client (batch 2026-12-01-control-system, brief 13 sections 5.2, 5.3 and 7a), no Minecraft class: the
 * {@link PlantSheet} as a {@link Flowsheet} the simulator's {@code SheetLayout} and {@code SheetPainter} draw, the default places'
 * overlap rule, and where each bubble stands (beside its equipment or its line, off every tile, pill, column part and placed bubble),
 * with the controllers' signal lines as elbows.
 */
public final class PlantOverlay {
    private PlantOverlay() {}

    /** A bubble's box (design px) and the gap between it and its label. */
    public static final int W = 22, H = 18, GAP = 3;
    /** The tile margin and step of the default places' overlap rule (5.2). */
    public static final int MARGIN = 20, STEP = 28, STEPS = 64;
    /** Below these zooms the IDs leave, and then the bubbles draw as dots (5.3). */
    public static final double IDS = .8, DOTS = .5;
    /** A placeholder tile's type on the sheet: no model, so the layout draws its box with the ports its streams name. */
    public static final String PLACEHOLDER = "placeholder";

    /**
     * The plant as a sheet: a unit a tile labelled with its ID (a placeholder's type {@link #PLACEHOLDER}), its variant as the sizing's FIXED type; a
     * stream a stream, an open end a pill named as the plant names it. Default places that overlap move right (5.2): a tile whose box
     * with a 20 px margin meets a placed one moves 28 px at a time, at most 64 steps, then below the lowest tile; the player's places
     * stay.
     */
    public static Flowsheet sheet(PlantSheet plant, Measure m) {
        var units = new ArrayList<Flowsheet.Unit>();
        var sizing = SizingFacts.NONE;
        for (var t : plant.tiles()) {
            String type = t.type().isEmpty() ? PLACEHOLDER : t.type();
            // The tile's label is its ID, as a plant drawing tags its equipment; the name stands in the panel and the status line.
            var why = new JsonObject();
            if (type.equals(PLACEHOLDER)) {
                // A placeholder says it is not drawn, and its state (not assembled, no design) where it has one.
                why.addProperty("title", "control.flowsheet.placeholder");
                if (!t.state().isEmpty()) why.addProperty("mark", "control.flowsheet.state." + t.state());
            }
            // A tee carries no tag (its id is its key, PlantSheet.TEE).
            units.add(new Flowsheet.Unit(t.id(), type, t.key().startsWith(PlantSheet.TEE) ? "" : t.id(), t.x(), t.y(), t.params(), why));
            if (t.variant() != null)
                sizing = sizing.with(t.id(), new SizingFacts.UnitFacts(SizingFacts.Mode.FIXED, t.variant(), null, null, new JsonObject(), new JsonObject()));
        }
        var streams = new ArrayList<Flowsheet.Stream>();
        for (var s : plant.streams())
            streams.add(new Flowsheet.Stream(s.id(), s.name(), end(s.from()), end(s.to()), null, s.route(), new JsonObject()));
        var basis = new Flowsheet.Basis("plant", "", List.of());
        var sheet = new Flowsheet(basis, units, streams, FlowsheetSolver.Settings.DEFAULT, sizing, new JsonObject());
        return separate(sheet, plant, m);
    }

    public static SheetLayout layout(PlantSheet plant, Measure m) {
        return SheetLayout.forPlant(sheet(plant, m), m);
    }

    private static Flowsheet.@Nullable End end(PlantSheet.End e) {
        return e.isOpen() ? null : new Flowsheet.End(e.tile(), e.port(), new JsonObject());
    }

    /** {@code sheet} with its default places moved off each other (5.2), in id order; the player's places stay. */
    static Flowsheet separate(Flowsheet sheet, PlantSheet plant, Measure m) {
        var placed = new HashMap<String, Boolean>();
        for (var t : plant.tiles()) placed.put(t.id(), t.placed());
        var layout = SheetLayout.of(sheet, m);
        var size = new HashMap<String, int[]>();
        for (var b : layout.boxes()) size.put(b.unit().id(), new int[]{b.rect().x() - b.unit().x(), b.rect().y() - b.unit().y(), b.rect().w(), b.rect().h()});
        var order = new ArrayList<>(sheet.units());
        order.sort(Comparator.comparing(Flowsheet.Unit::id));
        var boxes = new ArrayList<Rect>();
        var moved = new HashMap<String, int[]>();
        // The player's places first: they never move.
        for (var u : order) if (placed.getOrDefault(u.id(), false)) boxes.add(box(u.x(), u.y(), size.get(u.id())));
        for (var u : order) {
            if (placed.getOrDefault(u.id(), false)) continue;
            var s = size.get(u.id());
            int x = u.x(), y = u.y();
            int steps = 0;
            while (meets(box(x, y, s), boxes) && steps < STEPS) {
                x += STEP;
                steps++;
            }
            if (meets(box(x, y, s), boxes)) {
                int lowest = 0;
                for (var b : boxes) lowest = Math.max(lowest, b.bottom());
                x = u.x();
                y = lowest + MARGIN - (s == null ? 0 : s[1]);
            }
            boxes.add(box(x, y, s));
            moved.put(u.id(), new int[]{x, y});
        }
        var units = new ArrayList<Flowsheet.Unit>();
        for (var u : sheet.units()) {
            var p = moved.get(u.id());
            units.add(p == null ? u : new Flowsheet.Unit(u.id(), u.type(), u.name(), p[0], p[1], u.params(), u.unknown()));
        }
        return new Flowsheet(sheet.basis(), units, sheet.streams(), sheet.settings(), sheet.sizing(), sheet.unknown(), sheet.catalysts());
    }

    private static Rect box(int x, int y, int @Nullable [] s) {
        return s == null ? new Rect(x, y, 1, 1) : new Rect(x + s[0], y + s[1], s[2], s[3]);
    }

    private static boolean meets(Rect r, List<Rect> boxes) {
        for (var b : boxes) if (meet(grow(r, MARGIN), b)) return true;
        return false;
    }

    static Rect grow(Rect r, int by) {
        return new Rect(r.x() - by, r.y() - by, r.w() + 2 * by, r.h() + 2 * by);
    }

    static boolean meet(Rect a, Rect b) {
        return a.x() < b.right() && b.x() < a.right() && a.y() < b.bottom() && b.y() < a.bottom();
    }

    /** A bubble where it stands: its centre (design px), its box, its label's box (beside it, right), its anchor point. */
    /** A placed bubble: its centre, box, label's box, its anchor's point, and whether its label stands on a backing (it crosses a line). */
    public record Placed(PlantBubbles.Bubble bubble, int x, int y, Rect box, Rect label, int ax, int ay, boolean backed) {}

    /**
     * A controller's signal line, an elbow through {@code points}, with an arrow head where it ends at a tile. {@code reading} is the key of the instrument it comes from, empty for a line to an output. A
     * program's line ({@code program}) shows while its controller or its reading is picked: a program reads and moves many things all over the sheet, and its lines at all times would hide the pipes.
     */
    public record Signal(String controller, String reading, int[] points, boolean arrow, boolean program) {
        boolean shown(@Nullable String picked) {
            return !program || controller.equals(picked) || !reading.isEmpty() && reading.equals(picked);
        }
    }

    /** The placed bubbles and the signal lines. */
    public record Overlay(List<Placed> bubbles, List<Signal> signals) {}

    /**
     * Where each bubble stands on {@code layout}: beside its equipment's edge, or beside its stream's line anywhere along it, at one of the {@link #RINGS}' distances. Of those places the cheapest: a bubble (22 by 18
     * with its label's box beside it, {@code labelWidth} wide) keeps off every tile, tile's tag ({@code SheetLayout.tag}), pill, column part (a column's parts and boots, not its frame) and placed bubble; then off the
     * lines; then it stands near, an instrument's leader over no line and no equipment (a controller has signal lines instead), a loop's controller towards its reading. The instruments go first, then the controllers, each in ID order. A label that crosses a line (a stream's or a column frame's edge) is {@code backed}: it draws on the glass's colour. Then the
     * signal lines.
     */
    public static Overlay place(SheetLayout layout, List<PlantBubbles.Bubble> bubbles, java.util.function.ToIntFunction<PlantBubbles.Bubble> labelWidth) {
        return place(layout, bubbles, labelWidth, H);
    }

    /** Places instrument labels with the line height reserved by the presentation. */
    static Overlay place(SheetLayout layout, List<PlantBubbles.Bubble> bubbles,
                         java.util.function.ToIntFunction<PlantBubbles.Bubble> labelWidth, int labelHeight) {
        var blocked = new ArrayList<Rect>();
        var bodies = layout.boxes().stream().filter(b -> !b.column() && !b.junction()).map(SheetLayout::body).toList();
        for (var b : layout.boxes()) {
            if (b.column() && b.block() != null) {
                for (var p : b.block().parts()) {
                    blocked.add(p.rect());
                    if (p.boot() != null) blocked.add(p.boot());
                }
            } else blocked.add(SheetLayout.body(b));
            // Its tag, so no bubble stands on an equipment's ID (a tee has none).
            if (!b.unit().name().isEmpty()) blocked.add(larger(layout.tag(b), labelHeight));
        }
        for (var l : layout.lines()) {
            if (l.start() != null) blocked.add(l.start().rect());
            if (l.end() != null) blocked.add(l.end().rect());
        }
        var ordered = new ArrayList<>(bubbles);
        ordered.sort(Comparator.comparing(PlantBubbles.Bubble::controller).thenComparing(PlantBubbles.Bubble::id).thenComparing(PlantBubbles.Bubble::key));
        var placed = new ArrayList<Placed>();
        var leaders = new ArrayList<Rect>();
        var byKey = new HashMap<String, Placed>();
        for (var bubble : ordered) {
            int lw = Math.max(0, labelWidth.applyAsInt(bubble));
            Spot best = null;
            long least = Long.MAX_VALUE;
            for (var spot : spots(layout, bubble.at())) {
                var box = new Rect(spot.x() - W / 2, spot.y() - H / 2, W, H);
                var label = new Rect(box.right() + GAP, spot.y() - labelHeight / 2, lw, labelHeight);
                long over = overlap(box, blocked) + (lw > 0 ? overlap(label, blocked) : 0);
                // A place that covers anything only where every place does.
                long cost = spot.far() + (over == 0 ? 0 : COVERS + 60L * over);
                // An instrument's leader is drawn, and drawn straight.
                if (!bubble.controller() && spot.x() != spot.ax() && spot.y() != spot.ay()) cost += SLANTED;
                for (var other : leaders) cost += (meet(box, other) ? 300 : 0) + (lw > 0 && meet(label, other) ? 100 : 0);
                if (cost < least) cost += 140L * crossed(box, layout) + (lw > 0 ? 70L * crossed(label, layout) : 0) + (bubble.controller() ? 0 : leader(spot, layout, blocked, bodies));
                // A loop's controller stands towards the reading it takes.
                if (!bubble.letters().equals(PlantBubbles.PROGRAM))
                    for (var r : bubble.reads()) if (byKey.get(r) instanceof Placed from) cost += (Math.abs(from.x() - spot.x()) + Math.abs(from.y() - spot.y())) / 4;
                if (cost >= least) continue;
                least = cost;
                best = spot;
            }
            if (best == null) continue;
            var box = new Rect(best.x() - W / 2, best.y() - H / 2, W, H);
            var label = new Rect(box.right() + GAP, best.y() - labelHeight / 2, lw, labelHeight);
            var chosen = new Placed(bubble, best.x(), best.y(), box, label, best.ax(), best.ay(), lw > 0 && crosses(label, layout));
            placed.add(chosen);
            byKey.put(bubble.key(), chosen);
            blocked.add(chosen.box());
            if (lw > 0) blocked.add(chosen.label());
            if (!bubble.controller()) leaders.add(leader(best));
        }
        var signals = new ArrayList<Signal>();
        var loops = new ArrayList<Signal>();
        var ends = new ArrayList<List<SheetLayout.Stand>>();
        for (var p : placed) {
            var b = p.bubble();
            if (!b.controller()) continue;
            boolean program = b.letters().equals(PlantBubbles.PROGRAM);
            for (var r : b.reads()) {
                var from = byKey.get(r);
                if (from == null) continue;
                if (program) {
                    signals.add(new Signal(b.key(), r, elbow(from.x(), from.y(), p.x(), p.y(), blocked), false, true));
                    continue;
                }
                loops.add(new Signal(b.key(), r, new int[0], false, false));
                ends.add(List.of(new SheetLayout.Stand(from.box(), ROUND), new SheetLayout.Stand(p.box(), ROUND)));
            }
            for (var o : b.outputs()) {
                var to = anchor(layout, o);
                if (to == null) continue;
                if (program) {
                    // To the edge that faces the controller.
                    signals.add(new Signal(b.key(), "", elbow(p.x(), p.y(), to.x() + to.w() / 2, p.y() > to.bottom() ? to.bottom() : to.y(), blocked), true, true));
                    continue;
                }
                loops.add(new Signal(b.key(), "", new int[0], true, false));
                // Into a valve from above or below, into a tower from beside it: a line of the sheet leaves the other sides.
                var of = layout.box(o.tile());
                boolean over = of != null && of.symbol() == Symbol.VALVE, beside = o.slot().startsWith("column:");
                // At the controller's own height where the tower reaches it.
                if (beside && p.y() >= to.y() && p.y() < to.bottom()) to = new Rect(to.x(), p.y(), to.w(), 1);
                ends.add(List.of(new SheetLayout.Stand(p.box(), ROUND), new SheetLayout.Stand(to, over ? List.of(SheetLayout.Side.TOP, SheetLayout.Side.BOTTOM) : beside ? List.of(SheetLayout.Side.RIGHT, SheetLayout.Side.LEFT) : ROUND)));
            }
        }
        // A loop's line shows at all times, so it goes round what stands on the sheet.
        var ways = ends.isEmpty() ? List.<int[]>of() : layout.over(ends, placed.stream().map(Placed::box).toList(), placed.stream().filter(p -> p.label().w() > 0).map(Placed::label).toList());
        for (int i = 0; i < loops.size(); i++) signals.add(new Signal(loops.get(i).controller(), loops.get(i).reading(), ways.get(i), loops.get(i).arrow(), false));
        return new Overlay(placed, signals);
    }

    /** {@code tag} as large as its letters stand beside labels {@code labelHeight} high: a wall's are larger than the sheet's own. */
    private static Rect larger(Rect tag, int labelHeight) {
        int w = tag.w() * (labelHeight - H) / H / 2, h = tag.h() * (labelHeight - H) / H / 2;
        return new Rect(tag.x() - w, tag.y() - h, tag.w() + 2 * w, tag.h() + 2 * h);
    }

    /** A place for a bubble: its centre, the point its leader comes from, and what its distance costs. */
    private record Spot(int x, int y, int ax, int ay, int far) {}

    /** The places round {@code a}: beside each side of its equipment, at its middle, its quarters and its ends, and off its corners; along a stream, beside each of its runs. The nearest and the middle ones cost least. */
    private static List<Spot> spots(SheetLayout layout, PlantBubbles.Anchor a) {
        var out = new ArrayList<Spot>();
        var line = a.stream().isEmpty() ? null : layout.line(a.stream());
        if (line != null) {
            int[] p = line.points();
            for (int i = 0; i + 3 < p.length; i += 2) {
                boolean across = p[i + 1] == p[i + 3];
                int length = Math.abs(p[i + 2] - p[i]) + Math.abs(p[i + 3] - p[i + 1]);
                for (int at = Math.min(ALONG, length / 2); at < length; at += ALONG) {
                    int x = p[i] + Integer.signum(p[i + 2] - p[i]) * at, y = p[i + 1] + Integer.signum(p[i + 3] - p[i + 1]) * at;
                    int off = (Math.abs(x - line.midX()) + Math.abs(y - line.midY())) / 8;
                    for (int d : RINGS) for (int side = -1; side <= 1; side += 2) out.add(new Spot(across ? x : x + side * d, across ? y + side * d : y, x, y, d + off));
                }
            }
            if (!out.isEmpty()) return out;
        }
        var r = anchor(layout, a);
        if (r == null) return out;
        for (int d : RINGS) {
            // Off its corners, where nothing beside its sides is free.
            for (int sx = -1; sx <= 1; sx += 2) for (int sy = -1; sy <= 1; sy += 2) {
                int x = sx < 0 ? r.x() : r.right(), y = sy < 0 ? r.y() : r.bottom();
                out.add(new Spot(x + sx * d, y + sy * d, x, y, 2 * d + CORNER));
            }
            for (int q : new int[]{4, 2, 6, 1, 7}) {
                int x = r.x() + r.w() * q / 8, y = r.y() + r.h() * q / 8, off = 2 * Math.abs(q - 4);
                out.add(new Spot(x, r.y() - d, x, r.y(), d + off));
                out.add(new Spot(r.right() + d, y, r.right(), y, d + off + 2));
                out.add(new Spot(x, r.bottom() + d, x, r.bottom(), d + off + 3));
                out.add(new Spot(r.x() - d, y, r.x(), y, d + off + 2));
            }
        }
        return out;
    }

    /** The leader of {@code spot}, from just off its anchor to its bubble. */
    private static Rect leader(Spot spot) {
        int dx = Integer.signum(spot.x() - spot.ax()), dy = Integer.signum(spot.y() - spot.ay());
        int x0 = spot.ax() + 2 * dx, y0 = spot.ay() + 2 * dy, x1 = spot.x() - dx * W / 2, y1 = spot.y() - dy * H / 2;
        return new Rect(Math.min(x0, x1), Math.min(y0, y1), Math.abs(x1 - x0) + 1, Math.abs(y1 - y0) + 1);
    }

    /** What the leader of {@code spot} costs for the lines and the labels it passes over, and most for equipment. */
    private static long leader(Spot spot, SheetLayout layout, List<Rect> blocked, List<Rect> bodies) {
        var over = leader(spot);
        long cost = 40L * crossed(over, layout);
        for (var b : blocked) if (meet(over, b)) cost += 40;
        for (var b : bodies) if (meet(over, b)) cost += 200;
        return cost;
    }

    /** The elbow from {@code x0, y0} to {@code x1, y1}, across then down or down then across: the one over fewer pieces. */
    private static int[] elbow(int x0, int y0, int x1, int y1, List<Rect> blocked) {
        int[] across = {x0, y0, x1, y0, x1, y1}, down = {x0, y0, x0, y1, x1, y1};
        return over(down, blocked) < over(across, blocked) ? down : across;
    }

    private static int over(int[] p, List<Rect> blocked) {
        int count = 0;
        for (int i = 0; i + 3 < p.length; i += 2) for (var b : blocked) if (meet(run(p, i), b)) count++;
        return count;
    }

    private static Rect run(int[] p, int i) {
        return new Rect(Math.min(p[i], p[i + 2]), Math.min(p[i + 1], p[i + 3]), Math.abs(p[i + 2] - p[i]) + 1, Math.abs(p[i + 3] - p[i + 1]) + 1);
    }

    /** How many runs of the streams' lines {@code r} meets. */
    private static int crossed(Rect r, SheetLayout layout) {
        int count = 0;
        for (var l : layout.lines()) {
            int[] p = l.points();
            for (int i = 0; i + 3 < p.length; i += 2) if (meet(r, run(p, i))) count++;
        }
        return count;
    }

    /** Whether {@code r} meets a line on {@code layout}: a stream's straight run or a column frame's edge. */
    static boolean crosses(Rect r, SheetLayout layout) {
        if (crossed(r, layout) > 0) return true;
        // A column's frame: its edges are lines too (a bubble may stand on the frame, not on its parts).
        for (var box : layout.boxes()) {
            if (!box.column()) continue;
            var f = box.rect();
            if (meet(r, new Rect(f.x(), f.y(), f.w(), 1)) || meet(r, new Rect(f.x(), f.bottom() - 1, f.w(), 1))
                    || meet(r, new Rect(f.x(), f.y(), 1, f.h())) || meet(r, new Rect(f.right() - 1, f.y(), 1, f.h()))) return true;
        }
        return false;
    }

    /** {@code sheet} (the layout's bounds) with every bubble, its label and every line of {@code overlay} that shows at all times: what Fit shows. */
    public static @Nullable Rect bounds(@Nullable Rect sheet, Overlay overlay) {
        var all = new ArrayList<Rect>();
        if (sheet != null) all.add(sheet);
        for (var b : overlay.bubbles()) {
            all.add(b.box());
            if (b.label().w() > 0) all.add(b.label());
        }
        for (var s : overlay.signals()) if (!s.program()) for (int i = 0; i + 3 < s.points().length; i += 2) all.add(run(s.points(), i));
        if (all.isEmpty()) return null;
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE;
        for (var r : all) {
            x0 = Math.min(x0, r.x());
            y0 = Math.min(y0, r.y());
            x1 = Math.max(x1, r.right());
            y1 = Math.max(y1, r.bottom());
        }
        return new Rect(x0, y0, x1 - x0, y1 - y0);
    }

    /** How far off its equipment or its line a bubble's place is sought, nearest first; and the step along a line. */
    static final int[] RINGS = {18, 24, 32, 42, 54, 68, 84, 100};
    static final int ALONG = 12;
    /** What a place that covers something costs, one off a corner over its distance, and one with a slanted leader. */
    private static final int COVERS = 100_000, CORNER = 60, SLANTED = 1_000;
    private static final List<SheetLayout.Side> ROUND = List.of(SheetLayout.Side.LEFT, SheetLayout.Side.RIGHT, SheetLayout.Side.TOP, SheetLayout.Side.BOTTOM);

    /** The area {@code r} shares with the blocked boxes (0: free). */
    private static long overlap(Rect r, List<Rect> blocked) {
        long a = 0;
        for (var b : blocked) {
            int w = Math.min(r.right(), b.right()) - Math.max(r.x(), b.x());
            int h = Math.min(r.bottom(), b.bottom()) - Math.max(r.y(), b.y());
            if (w > 0 && h > 0) a += (long) w * h;
        }
        return a;
    }


    /**
     * The point (as a rect) a bubble's anchor names on {@code layout}: a tile's box; on a column its slot's part (its {@code x},
     * {@code y}), two slots' middle, the tower's middle half; a stream's middle. Null where the layout holds none of it.
     */
    public static @Nullable Rect anchor(SheetLayout layout, PlantBubbles.Anchor a) {
        if (!a.stream().isEmpty()) {
            var line = layout.line(a.stream());
            return line == null ? null : new Rect(line.midX(), line.midY(), 1, 1);
        }
        var box = layout.box(a.tile());
        if (box == null) return null;
        if (a.slot().isEmpty() || box.block() == null) return SheetLayout.body(box);
        var one = part(box, a.slot());
        if (one == null) return box.rect();
        if (a.slot().startsWith("column:")) {
            // The middle half of the tower, from wall to wall.
            return new Rect(one.rect().x(), one.rect().y() + one.rect().h() / 4, one.rect().w(), one.rect().h() / 2);
        }
        if (a.slot2().isEmpty()) return new Rect(one.x(), one.y(), 1, 1);
        var two = part(box, a.slot2());
        if (two == null) return new Rect(one.x(), one.y(), 1, 1);
        return new Rect((one.x() + two.x()) / 2, (one.y() + two.y()) / 2, 1, 1);
    }

    /** The part of column box {@code box} that slot {@code slot} ({@code "part:index"}) names, or null. */
    public static ColumnBlock.@Nullable Part part(SheetLayout.Box box, String slot) {
        if (box.block() == null) return null;
        for (var p : box.block().parts()) if ((p.slot().part() + ":" + p.slot().index()).equals(slot)) return p;
        return null;
    }

    /**
     * What a press picks (5.4, 7a): {@code kind} {@code instrument} or {@code controller} (its bubble's key), {@code member} (a
     * column's part: the column's tile id and the part's slot, {@code "part:index"}), {@code tile} (a tile's id: a column's tower,
     * frame or plate picks the column).
     */
    public record Pick(String kind, String key, String slot) {}

    /** Pick live overlays before the shared sheet's equipment and streams. */
    public static @Nullable Pick pick(SheetLayout layout, Overlay overlay, PlantSheet plant, double x, double y, double zoom) {
        for (int i = overlay.bubbles().size() - 1; i >= 0; i--) {
            var b = overlay.bubbles().get(i);
            if (x >= b.box().x() && x < b.box().right() && y >= b.box().y() && y < b.box().bottom())
                return new Pick(b.bubble().controller() ? "controller" : "instrument", b.bubble().key(), "");
        }
        var part = layout.part(x, y, zoom);
        if (part != null && !part.slot().part().equals("column"))
            for (var box : layout.boxes()) {
                if (box.block() == null || !box.block().parts().contains(part)) continue;
                var tile = tiles(plant).get(box.unit().id());
                String slot = part.slot().part() + ":" + part.slot().index();
                if (tile != null) for (var held : tile.parts()) if ((held.part() + ":" + held.index()).equals(slot)) return new Pick("member", tile.id(), slot);
            }
        var hit = layout.at(x, y, zoom);
        if (hit != null && hit.unit() != null) return new Pick("tile", hit.unit(), "");
        if (hit != null && hit.stream() != null)
            for (var stream : plant.streams()) if (stream.id().equals(hit.stream())) return pick(stream);
        return null;
    }

    public static Pick pick(PlantSheet.Stream stream) {
        return new Pick("stream", stream.id(), stream.key());
    }

    /**
     * What a bubble shows beside it: its value's text (a dash with no signal) and its tone (0 good, 1 no signal or held, 2 in alarm not
     * acknowledged, 3 in alarm acknowledged: brief 15).
     */
    public record Shown(String value, int tone) {}

    /** The dashed signal lines' colour. */
    public static final int SIGNAL = 0xFF5F8F88;

    /**
     * Draws {@code overlay} with {@code p} (the sheet's painter at its view): the signal lines under the bubbles, then each bubble
     * (round for an instrument, square for a controller, in the alarm tone while its alarm is active), its letters, its ID (from zoom
     * {@link #IDS}) and its value; below zoom {@link #DOTS} a dot in its tone. The picked bubble ({@code picked}, its key) is ringed.
     * One batch.
     */
    public static void draw(com.wormzjl.icheme.client.gui.common.kit.Canvas c, com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter p, Overlay overlay,
                            Map<String, Shown> shown, double zoom, @Nullable String picked) {
        draw(c, p, overlay, shown, zoom, picked, com.wormzjl.icheme.client.gui.common.kit.Palette.BG);
    }

    /** {@link #draw(com.wormzjl.icheme.client.gui.common.kit.Canvas, com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter, Overlay, Map, double, String)} on glass of colour {@code glass} (a backed label's backing). */
    public static void draw(com.wormzjl.icheme.client.gui.common.kit.Canvas c, com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter p, Overlay overlay,
                            Map<String, Shown> shown, double zoom, @Nullable String picked, int glass) {
        var good = new com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter.Look(com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter.BODY,
                com.wormzjl.icheme.client.gui.common.kit.Palette.MUTED, com.wormzjl.icheme.client.gui.common.kit.Palette.TEXT);
        var alarm = new com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter.Look(com.wormzjl.icheme.client.gui.common.kit.Palette.RED_FILL,
                com.wormzjl.icheme.client.gui.common.kit.Palette.RED, 0xFFFFB4B0);
        // Acknowledged (brief 15): the red ring and letters with no fill. No blinking.
        var acknowledged = new com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter.Look(com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter.BODY, com.wormzjl.icheme.client.gui.common.kit.Palette.RED, 0xFFFFB4B0);
        var loop = new com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter.Look(com.wormzjl.icheme.client.gui.common.kit.Palette.TEAL_FILL,
                com.wormzjl.icheme.client.gui.common.kit.Palette.TEAL, com.wormzjl.icheme.client.gui.common.kit.Palette.ACCENT);
        // Three passes in one batch: the signal and leader lines, then the bubbles' shapes, then every text. No fill then lies over
        // a text that waits, so the batch goes out as one run of fills and one of texts (DrawCallTest).
        c.batch(() -> {
            for (var sig : overlay.signals()) if (sig.shown(picked)) p.wire(sig.points(), sig.arrow(), true, SIGNAL);
            boolean dots = zoom < DOTS, ids = zoom >= IDS;
            int r = dots ? Math.max(2, p.px(3)) : Math.max(5, p.px(9));
            int rowOffset = Math.max(5, (int) Math.ceil(p.lineHeight() / (2 * zoom)));
            if (!dots)
                for (var b : overlay.bubbles())
                    if (!b.bubble().controller())
                        p.line(p.x(b.ax()), p.y(b.ay()), p.x(b.x()), p.y(b.y()), look(b.bubble(), shown, good, alarm, acknowledged, loop).stroke());
            for (var b : overlay.bubbles()) {
                var bubble = b.bubble();
                var look = look(bubble, shown, good, alarm, acknowledged, loop);
                int cx = p.x(b.x()), cy = p.y(b.y());
                if (dots) {
                    c.fill(cx - r, cy - r, cx + r, cy + r, look.stroke());
                    continue;
                }
                if (bubble.controller()) p.box(cx - r - 2, cy - r, cx + r + 3, cy + r + 1, look);
                else p.circle(cx, cy, r, look);
                if (bubble.key().equals(picked)) c.outline(cx - r - 5, cy - r - 3, 2 * r + 11, 2 * r + 7, com.wormzjl.icheme.client.gui.common.kit.Palette.TEXT);
                // A label over a stream's line stands on the glass, so the line does not strike it through: the backing covers
                // the lines as drawn (the font keeps its size where the design zooms, so the label's box in design units would not).
                if (b.backed()) {
                    var value = shown.getOrDefault(bubble.key(), new Shown("", 0)).value();
                    if (ids || !value.isEmpty()) {
                        float fs = p.fontScale(), lh = p.lineHeight();
                        int top = p.y(b.y() - (ids ? rowOffset : 0));
                        int bottom = p.y(b.y() + (value.isEmpty() ? -rowOffset : ids ? rowOffset : 0));
                        int w = (int) Math.ceil(Math.max(ids ? c.measure().width(bubble.id()) : 0, c.measure().width(value)) * fs);
                        int lx = p.x(b.label().x());
                        c.fill(lx - 1, (int) Math.floor(top - lh / 2 + fs) - 1, lx + w + 1, (int) Math.ceil(bottom + lh / 2 + fs) + 1, glass);
                    }
                }
            }
            if (dots) return;
            for (var b : overlay.bubbles()) {
                var bubble = b.bubble();
                var value = shown.getOrDefault(bubble.key(), new Shown("", 0));
                if (p.labels()) p.label(bubble.letters(), b.x(), b.y(), .5f, look(bubble, shown, good, alarm, acknowledged, loop).text());
                int lx = b.label().x();
                if (ids) p.label(bubble.id(), lx, b.y() - rowOffset, 0f, com.wormzjl.icheme.client.gui.common.kit.Palette.MUTED);
                if (!value.value().isEmpty())
                    p.label(value.value(), lx, b.y() + (ids ? rowOffset : 0), 0f, value.tone() >= 2 ? 0xFFFF8A80 : value.tone() == 1 ? com.wormzjl.icheme.client.gui.common.kit.Palette.MUTED
                            : com.wormzjl.icheme.client.gui.common.kit.Palette.ACCENT);
            }
        });
    }

    /** A bubble's look: a controller's teal, an instrument in alarm red, else the plain one. */
    private static com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter.Look look(PlantBubbles.Bubble bubble, Map<String, Shown> shown,
            com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter.Look good, com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter.Look alarm,
            com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter.Look acknowledged, com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter.Look loop) {
        if (bubble.controller()) return loop;
        var value = shown.get(bubble.key());
        return value == null ? good : value.tone() == 2 ? alarm : value.tone() == 3 ? acknowledged : good;
    }

    /** The plant's tiles by id, for the panel. */
    public static Map<String, PlantSheet.Tile> tiles(PlantSheet plant) {
        var out = new HashMap<String, PlantSheet.Tile>();
        for (var t : plant.tiles()) out.put(t.id(), t);
        return out;
    }
}
