package com.wormzjl.icheme.science.control;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Display walls from display panels (control system brief 20, section 4.1), pure: plain ints, no game class. A panel is a
 * cell and the horizontal direction its screen faces ({@code facing}: 0 south, 1 west, 2 north, 3 east, the game's 2D
 * data value). Panels of one facing in one plane joined edge to edge are a {@link Component}; a component is a wall when
 * it fills its bounding rectangle, at least {@link #MIN_COLS} by {@link #MIN_ROWS} and at most {@link #MAX_COLS} wide and
 * {@link #MAX_ROWS} high. A wall's origin is its lower-left panel seen from the front; its columns run to the viewer's right.
 * <p>
 * One rule set for a placement and a removal ({@link #resolve}), and the one refusal ({@link #joinsTwo}):
 * <ol>
 * <li>A component with no record that is a wall gets a new record.</li>
 * <li>A component with one record: the record follows it where it is a wall (origin, columns, rows); where it is none, the
 * record keeps its columns and rows and stands on the component's lowest, then leftmost (viewer's left) panel, and the
 * panels show the component's {@link State}. A record's position is always a cell that holds one of its own panels.</li>
 * <li>A placement that would join two components that each hold a record is refused: no record is dropped by a join. A
 * component that holds two or more records all the same (panels that came with no placement, a refusal that met an
 * unloaded chunk) shows {@link State#TWO_WALLS_JOINED} and holds no record until a removal parts it again. Its records keep
 * their rectangles, except that a record whose origin cell holds no panel of the component (its origin panel broken at the
 * seam) moves its origin, columns and rows kept, to the lowest, then leftmost panel of the component inside its own
 * rectangle on which no other of its records stands, the records taken in id order; a record with no such panel stays
 * (rule 5 removes it once none of its rectangle's panels stands). A record's position is always a cell that holds one of
 * its own panels, joined or not.</li>
 * <li>A removal that splits a component: the record stays with the part holding most of its rectangle's panels, a tie to
 * the part with the lowest origin (by x, y, z); the other parts are components of their own (rule 1).</li>
 * <li>A record none of whose rectangle's panels stands any more is removed.</li>
 * </ol>
 */
public final class WallShapes {
    public static final int MIN_COLS = 2, MIN_ROWS = 1, MAX_COLS = 16, MAX_ROWS = 10;
    /** The most panels a fill gathers into one component: no larger component can be a wall. */
    public static final int FILL_LIMIT = 256;

    /** What a component shows: a wall, or the reason it is none. */
    public enum State { WALL, NOT_A_RECTANGLE, TOO_LARGE, TOO_SMALL, TWO_WALLS_JOINED }

    private static final int[] DX = {0, -1, 0, 1}, DZ = {1, 0, -1, 0};

    private WallShapes() {
    }

    /** A display panel: its cell and the facing of its screen. */
    public record Panel(int x, int y, int z, int facing) {
        public Panel {
            if (facing < 0 || facing > 3) throw new IllegalArgumentException("facing " + facing);
        }

        /** Its place across the plane, to the viewer's right. */
        int u() {
            return x * DZ[facing] - z * DX[facing];
        }

        /** The plane it stands in, along its screen's normal. */
        int plane() {
            return x * DX[facing] + z * DZ[facing];
        }

        /** The panel at {@code du} to the right and {@code dv} up, of the same facing. */
        public Panel step(int du, int dv) {
            return new Panel(x + du * DZ[facing], y + dv, z - du * DX[facing], facing);
        }
    }

    /** A wall's rectangle: its facing, its origin (the lower-left panel seen from the front), its columns and rows. */
    public record Rect(int facing, int x, int y, int z, int cols, int rows) {
        public Rect {
            if (facing < 0 || facing > 3 || cols < 1 || rows < 1) throw new IllegalArgumentException("Invalid wall rectangle");
        }

        public Panel origin() {
            return new Panel(x, y, z, facing);
        }

        /** Whether panel {@code p} is one of its cells. */
        public boolean contains(Panel p) {
            if (p.facing() != facing || p.plane() != origin().plane()) return false;
            int c = p.u() - origin().u(), r = p.y() - y;
            return c >= 0 && c < cols && r >= 0 && r < rows;
        }

        /** Its panel at column {@code col} and row {@code row}. */
        public Panel cell(int col, int row) {
            return origin().step(col, row);
        }

        /** Panel {@code p}'s column and row, {@code {col, row}}; outside the rectangle where it is no cell of it. */
        public int[] place(Panel p) {
            return new int[] {p.u() - origin().u(), p.y() - y};
        }

        /** Whether its size is a wall's. */
        public boolean sized() {
            return cols >= MIN_COLS && rows >= MIN_ROWS && cols <= MAX_COLS && rows <= MAX_ROWS;
        }
    }

    /** A saved wall: its record's identity and its rectangle. */
    public record Wall(UUID id, Rect rect) {
        public Wall {
            Objects.requireNonNull(id);
            Objects.requireNonNull(rect);
        }
    }

    /** Panels of one facing in one plane joined edge to edge, in x, y, z order; its bounding rectangle and its state. */
    public record Component(int facing, List<Panel> cells, Rect bounds, State state) {
        public Panel origin() {
            return bounds.origin();
        }
    }

    /**
     * One component after a change: the record it holds ({@code record}, null for none, and for two or more joined), the
     * rectangle that record holds now ({@code next}: the component's bounds where it is a wall, else the record's columns and
     * rows from the component's anchor panel; for a new record and for joined records the bounds), and
     * whether the record is new ({@code created}: a wall that held none; the caller makes it with {@code next}).
     */
    public record Resolved(Component component, UUID record, Rect next, boolean created) {}

    /**
     * All components after a change, the records whose rectangle moved, and the records with no panel left (rule 5);
     * {@code joined}: the new rectangles of the records moved inside a joined component (rule 3), which hold no {@link Resolved}.
     */
    public record Outcome(List<Resolved> components, Set<UUID> moved, Set<UUID> removed, Map<UUID, Rect> joined) {}

    /** The components of {@code cells}, ordered by origin (x, y, z). */
    public static List<Component> components(Iterable<Panel> cells) {
        var left = new LinkedHashSet<Panel>();
        for (var p : cells) left.add(p);
        var sorted = new ArrayList<>(left);
        sorted.sort(ORDER);
        var seen = new HashSet<Panel>();
        var out = new ArrayList<Component>();
        for (var start : sorted) {
            if (!seen.add(start)) continue;
            var group = new ArrayList<Panel>();
            var queue = new ArrayList<Panel>();
            queue.add(start);
            while (!queue.isEmpty()) {
                var p = queue.removeLast();
                group.add(p);
                for (var n : List.of(p.step(1, 0), p.step(-1, 0), p.step(0, 1), p.step(0, -1)))
                    if (left.contains(n) && seen.add(n)) queue.add(n);
            }
            group.sort(ORDER);
            out.add(component(group));
        }
        out.sort(Comparator.comparing(Component::origin, ORDER));
        return out;
    }

    private static Component component(List<Panel> group) {
        int facing = group.getFirst().facing();
        int uMin = Integer.MAX_VALUE, uMax = Integer.MIN_VALUE, vMin = Integer.MAX_VALUE, vMax = Integer.MIN_VALUE;
        for (var p : group) {
            uMin = Math.min(uMin, p.u());
            uMax = Math.max(uMax, p.u());
            vMin = Math.min(vMin, p.y());
            vMax = Math.max(vMax, p.y());
        }
        int plane = group.getFirst().plane();
        // Back from (u, plane) to (x, z): u = x dz - z dx, plane = x dx + z dz.
        int x = uMin * DZ[facing] + plane * DX[facing], z = -uMin * DX[facing] + plane * DZ[facing];
        var bounds = new Rect(facing, x, vMin, z, uMax - uMin + 1, vMax - vMin + 1);
        return new Component(facing, List.copyOf(group), bounds, state(bounds, group.size()));
    }

    private static State state(Rect bounds, int count) {
        if (bounds.cols() > MAX_COLS || bounds.rows() > MAX_ROWS) return State.TOO_LARGE;
        if (count != bounds.cols() * bounds.rows()) return State.NOT_A_RECTANGLE;
        if (bounds.cols() < MIN_COLS || bounds.rows() < MIN_ROWS) return State.TOO_SMALL;
        return State.WALL;
    }

    /** Panels by x, then y, then z: the order that breaks a tie between parts (rule 4). */
    public static final Comparator<Panel> ORDER =
            Comparator.comparingInt(Panel::x).thenComparingInt(Panel::y).thenComparingInt(Panel::z).thenComparingInt(Panel::facing);

    /** The rules 1 to 5 on the panels standing now, {@code cells}, and the saved {@code walls}. */
    public static Outcome resolve(List<Wall> walls, Iterable<Panel> cells) {
        var components = components(cells);
        var owner = assign(walls, components);
        var resolved = new ArrayList<Resolved>();
        var moved = new HashSet<UUID>();
        var removed = new HashSet<UUID>();
        var joined = new HashMap<UUID, Rect>();
        for (var w : walls) if (!owner.containsKey(w.id())) removed.add(w.id());
        // Per component, its records: one follows it; two or more stay untouched (never dropped, never moved) and the component
        // shows TWO_WALLS_JOINED with none.
        var byComponent = new HashMap<Integer, List<Wall>>();
        for (var w : walls) {
            var c = owner.get(w.id());
            if (c != null) byComponent.computeIfAbsent(c, k -> new ArrayList<>()).add(w);
        }
        for (int i = 0; i < components.size(); i++) {
            var c = components.get(i);
            var held = byComponent.getOrDefault(i, List.of());
            if (held.isEmpty()) {
                resolved.add(new Resolved(c, null, c.bounds(), c.state() == State.WALL));
            } else if (held.size() > 1) {
                joined.putAll(reanchored(held, c));
                moved.addAll(joined.keySet());
                resolved.add(new Resolved(new Component(c.facing(), c.cells(), c.bounds(), State.TWO_WALLS_JOINED), null, c.bounds(), false));
            } else {
                var record = held.getFirst();
                var next = c.state() == State.WALL ? c.bounds() : anchored(record.rect(), c);
                if (!next.equals(record.rect())) moved.add(record.id());
                resolved.add(new Resolved(c, record.id(), next, false));
            }
        }
        return new Outcome(List.copyOf(resolved), Set.copyOf(moved), Set.copyOf(removed), Map.copyOf(joined));
    }

    /**
     * Rule 3's one move in a joined component {@code c}: each of {@code held}, in id order, whose origin cell holds no panel of
     * {@code c}, onto the lowest, then leftmost panel of {@code c} inside its own rectangle that no other record stands on.
     */
    private static Map<UUID, Rect> reanchored(List<Wall> held, Component c) {
        var stands = new HashSet<>(c.cells());
        var records = new ArrayList<>(held);
        records.sort(Comparator.comparing(Wall::id));
        var taken = new HashSet<Panel>();
        for (var w : records) if (stands.contains(w.rect().origin())) taken.add(w.rect().origin());
        var out = new HashMap<UUID, Rect>();
        for (var w : records) {
            if (stands.contains(w.rect().origin())) continue;
            Panel anchor = null;
            for (var p : c.cells())
                if (w.rect().contains(p) && !taken.contains(p) && (anchor == null || p.y() < anchor.y() || p.y() == anchor.y() && p.u() < anchor.u()))
                    anchor = p;
            if (anchor == null) continue;
            taken.add(anchor);
            out.put(w.id(), new Rect(w.rect().facing(), anchor.x(), anchor.y(), anchor.z(), w.rect().cols(), w.rect().rows()));
        }
        return out;
    }

    /** {@code rect}'s columns and rows from {@code c}'s anchor: its lowest panel, of those the leftmost seen from the front. */
    private static Rect anchored(Rect rect, Component c) {
        Panel anchor = null;
        for (var p : c.cells())
            if (anchor == null || p.y() < anchor.y() || p.y() == anchor.y() && p.u() < anchor.u()) anchor = p;
        return new Rect(rect.facing(), anchor.x(), anchor.y(), anchor.z(), rect.cols(), rect.rows());
    }

    /** Each wall's component (its index in {@code components}): the one holding most of its rectangle's panels; none for none. */
    private static Map<UUID, Integer> assign(List<Wall> walls, List<Component> components) {
        var out = new HashMap<UUID, Integer>();
        for (var w : walls) {
            int best = -1, most = 0;
            for (int i = 0; i < components.size(); i++) {
                int n = inside(w.rect(), components.get(i));
                // Components come in origin order: a tie keeps the lower origin (rule 4).
                if (n > most) {
                    most = n;
                    best = i;
                }
            }
            if (best >= 0) out.put(w.id(), best);
        }
        return out;
    }

    private static int inside(Rect rect, Component c) {
        if (c.facing() != rect.facing()) return 0;
        int n = 0;
        for (var p : c.cells()) if (rect.contains(p)) n++;
        return n;
    }

    /**
     * Rule 3: whether placing {@code added} beside the standing {@code cells} would join two components that each hold one
     * of {@code walls}' records.
     */
    public static boolean joinsTwo(List<Wall> walls, Iterable<Panel> cells, Panel added) {
        var components = components(cells);
        var owner = assign(walls, components);
        var touched = new HashSet<Integer>();
        var neighbours = Set.of(added.step(1, 0), added.step(-1, 0), added.step(0, 1), added.step(0, -1));
        for (int i = 0; i < components.size(); i++)
            for (var p : components.get(i).cells())
                if (neighbours.contains(p)) touched.add(i);
        var holders = new HashSet<Integer>();
        for (var e : owner.entrySet()) if (touched.contains(e.getValue())) holders.add(e.getValue());
        return holders.size() >= 2;
    }
}
