package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.client.PortColours;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.runtime.control.PlantKinds;
import com.wormzjl.icheme.runtime.control.PlantSheet;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFailure;
import com.wormzjl.icheme.science.flowsheet.Passage;
import com.wormzjl.icheme.science.flowsheet.Port;
import com.wormzjl.icheme.science.flowsheet.UnitTypes;
import com.wormzjl.icheme.science.flowsheet.Wiring;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import com.wormzjl.icheme.science.flowsheet.unit.CoolingTowerUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/**
 * Where a sheet lies (batch 2026-11-02-process-simulator, W6_SCREEN_PLAN.md section 4): each unit's box and port places, each
 * stream's line and pills, and the hit tests, a pure function of the sheet's facts, in design units. No Minecraft classes.
 *
 * <p><b>Pills and {@code Stream.route}: this reads the file's {@code route} field, so it counts as format.</b> {@code route} holds the
 * corners the player gave. An end with no {@code from} or {@code to} has no port, so its pill's place is the route's first or last
 * point, and the rest are corners. A stream with both ends open and one point has one pill, a feed's if it holds a feed. An end
 * that names a port no longer live (a removed row) keeps that end, so the file keeps it and Undo restores it: it draws as an open
 * pill near its unit, and every route point is a corner there. A change of this rule needs a line in the corpus image.
 */
public final class SheetLayout {
    /** A pill's half height, least width and text room; how far a line leaves a port; a port's square. */
    public static final int PILL_HALF = 9, PILL_LEAST = 38, PILL_PAD = 12, STUB = 10, LOOP = 30, PORT = 5;
    /** The least pitch of a column's ports; the room a column's ports leave at each end of its side; a column's fewest tray slices: the height the owner approved. */
    public static final int PITCH = 14, END = 17, SLICES = 14;
    /** A junction's box on a plant's sheet: a tee of the pipes is a dot in the middle of the place its symbol would take. */
    public static final int JUNCTION = 10;
    /** The room a column's plate leaves round its name. */
    private static final int PLATE_ROOM = 5;
    private static final String BLANKET = "blanket", RELIEF = "relief";
    /** How many canvas pixels off a thing a click still finds it. */
    public static final double REACH = 3;

    public enum Side {
        LEFT(-1, 0), RIGHT(1, 0), TOP(0, -1), BOTTOM(0, 1);

        public final int dx, dy;

        Side(int dx, int dy) {
            this.dx = dx;
            this.dy = dy;
        }

        boolean across() {
            return dy == 0;
        }
    }

    /** A port's place: its unit and stable port string, its direction, its point on the box, the side it leaves by, its class's colour, whether a stream holds it. */
    public record Place(String unit, String port, Port.Direction direction, boolean required, int x, int y, Side side, int rgb, boolean held) {
    }

    /** A name on a block, at a port's or a pair's middle: its key under {@code gui.icheme.}, its argument, its place. */
    public record Mark(String key, String argument, int x, int y) {
    }

    /**
     * A unit as placed: its box; its symbol, or null for a placeholder; its ports; where its tag stands; a column's parts, and its box is their frame.
     *
     * @param tagAnchor as {@code FlowsheetPainter.label}
     */
    public record Box(Flowsheet.Unit unit, @Nullable Symbol symbol, Rect rect, List<Place> places, List<Mark> marks, int tagX, int tagY, float tagAnchor, @Nullable ColumnBlock block) {
        public Box {
            places = List.copyOf(places);
            marks = List.copyOf(marks);
        }

        public boolean placeholder() {
            return symbol == null;
        }

        /** A tee of a plant's pipes, drawn as a dot its lines meet in, each from the side it comes. */
        public boolean junction() {
            return (symbol == Symbol.MIXER || symbol == Symbol.SPLITTER) && rect.w() == JUNCTION;
        }

        /** A column, drawn as its block. */
        public boolean column() {
            return block != null;
        }
    }

    /**
     * A stream's end with no port.
     *
     * @param start  its start, not its end
     * @param feed   a feed's: outlined in the accent
     * @param lost   its end names a port no longer live, as a removed row leaves it
     * @param routed whether its place is a route point, so moving it moves that point
     */
    public record Pill(String stream, String text, boolean start, int x, int y, int w, boolean feed, boolean lost, boolean routed) {
        public Rect rect() {
            return new Rect(x - w / 2, y - PILL_HALF, w, 2 * PILL_HALF);
        }
    }

    /**
     * A stream as placed.
     *
     * @param points design points, every segment across or down; each end on a port or a pill's edge
     * @param nameX  where its name stands; {@code hasName} false where a pill says it already
     */
    public record Line(Flowsheet.Stream stream, int[] points, @Nullable Pill start, @Nullable Pill end, boolean hasName, int nameX, int nameY, int midX, int midY) {
        public int segments() {
            return points.length / 2 - 1;
        }

        /**
         * The design point the {@code first} end stands at: the first or the last point, or, on a lone pill (both ends open on
         * one route point), which has no points, the pill's place.
         */
        public int[] at(boolean first) {
            if (points.length >= 2) return first ? new int[]{points[0], points[1]} : new int[]{points[points.length - 2], points[points.length - 1]};
            var pill = start != null ? start : end;
            return pill != null ? new int[]{pill.x(), pill.y()} : new int[]{midX, midY};
        }
    }

    public enum Kind {
        PORT, PILL, NAME, UNIT, LINE
    }

    /** What lies under a point. {@code unit} on a port, a unit's name or a unit; {@code stream} on a pill, a stream's name or a line. */
    public record Hit(Kind kind, @Nullable Place place, @Nullable String unit, @Nullable String stream, int segment, boolean start) {
    }

    private final Flowsheet sheet;
    private final Wiring wiring;
    private final Map<String, Box> boxes = new LinkedHashMap<>();
    private final Map<String, Line> lines = new LinkedHashMap<>();
    private final Measure m;
    private final boolean physicalPorts;

    private SheetLayout(Flowsheet sheet, Measure m, boolean physicalPorts) {
        this.sheet = sheet;
        this.wiring = Wiring.of(sheet);
        this.m = m;
        this.physicalPorts = physicalPorts;
        place();
    }

    public static SheetLayout of(Flowsheet sheet, Measure m) {
        return new SheetLayout(sheet, m, false);
    }

    /** A DCS reads the actual connected nozzle, even if its model assigns it the opposite direction. */
    public static SheetLayout forPlant(Flowsheet sheet, Measure m) {
        return new SheetLayout(sheet, m, true);
    }

    public Flowsheet sheet() {
        return sheet;
    }

    Wiring wiring() {
        return wiring;
    }

    public List<Box> boxes() {
        return List.copyOf(boxes.values());
    }

    public List<Line> lines() {
        return List.copyOf(lines.values());
    }

    public @Nullable Box box(String unit) {
        return boxes.get(unit);
    }

    public @Nullable Line line(String stream) {
        return lines.get(stream);
    }

    public @Nullable Place place(String unit, String port) {
        var box = boxes.get(unit);
        if (box != null) for (var place : box.places()) if (place.port().equals(port)) return place;
        return null;
    }

    /** A port's colour by its class, the laying tool's. */
    public static int rgb(String port) {
        return switch (port) {
            case "gas", "overhead", "vapour" -> PortColours.VAPOUR;
            case "oil", "water", "liquid", "distillate", "bottoms" -> PortColours.LIQUID;
            case "overflow" -> PortColours.OVERFLOW;
            default -> PortColours.BULK;
        };
    }

    // ---- Units ----

    /** The live ports a stream may stand on, and whose ports these are. */
    private record Live(String unit, String port) {
    }

    private void place() {
        var held = new HashSet<Live>();
        var claimed = new HashSet<String>();
        var live = new HashMap<String, List<Port>>();
        var connected = physicalPorts ? connectedPorts() : Map.<String, Set<String>>of();
        for (var unit : sheet.units()) live.put(unit.id(), ports(unit, wiring, connected.getOrDefault(unit.id(), Set.of())));
        // A port holds one stream, as in the compiler: the first that names it.
        for (var stream : sheet.streams()) {
            if (claims(stream.from(), Port.Direction.OUT, live) && claimed.add("o " + stream.from().unit() + " " + stream.from().port())) held.add(new Live(stream.from().unit(), stream.from().port()));
            if (claims(stream.to(), Port.Direction.IN, live) && claimed.add("i " + stream.to().unit() + " " + stream.to().port())) held.add(new Live(stream.to().unit(), stream.to().port()));
        }
        for (var unit : sheet.units()) boxes.put(unit.id(), box(unit, live.get(unit.id()), held, wiring));
        int free = 0;
        for (var stream : sheet.streams()) lines.put(stream.id(), line(stream, free++));
        if (physicalPorts) route();
    }

    /** A plant's automatic lines, laid together once every open end has its pill ({@link DcsPipeRoute}); a line with corners of the player's stays as it is. */
    private void route() {
        var routed = new ArrayList<Line>();
        var wires = new ArrayList<DcsPipeRoute.Wire>();
        var fixed = new ArrayList<int[]>();
        for (var line : lines.values()) {
            if (line.points().length < 4) continue;
            int open = (line.stream().from() == null ? 1 : 0) + (line.stream().to() == null ? 1 : 0);
            if (line.stream().route().size() > open) {
                fixed.add(line.points());
                continue;
            }
            routed.add(line);
            int[] p = line.points();
            wires.add(new DcsPipeRoute.Wire(p, end(line.start(), line.stream().from(), p[p.length - 2]), end(line.end(), line.stream().to(), p[0])));
        }
        // The painter fills a column's whole frame, including the space between its parts.
        var laid = DcsPipeRoute.lay(wires, boxes.values().stream().map(Box::rect).toList(), labels(), fixed, DcsPipeRoute.CROSS);
        for (int i = 0; i < routed.size(); i++) {
            var line = routed.get(i);
            int[] name = name(laid.get(i), line.stream().name());
            lines.put(line.stream().id(), new Line(line.stream(), laid.get(i), line.start(), line.end(), line.hasName(), name[0], name[1], name[2], name[3]));
        }
    }

    /** An end of a line over the sheet ({@link #over}): the box it leaves and the sides it may leave by. */
    public record Stand(Rect box, List<Side> sides) {
        private DcsPipeRoute.End end() {
            return new DcsPipeRoute.End(sides.stream().map(this::middle).toList(), box);
        }

        private Anchor middle(Side side) {
            int x = side.dx < 0 ? box.x() : side.dx > 0 ? box.right() : box.x() + box.w() / 2, y = side.dy < 0 ? box.y() : side.dy > 0 ? box.bottom() : box.y() + box.h() / 2;
            return new Anchor(x, y, side);
        }
    }

    /** The ways of lines drawn over the sheet, as a controller's signals, each from the first to the second of its {@code ends}: off the equipment and the boxes {@code more}, clear of the {@code labels}, over few of the sheet's lines. */
    public List<int[]> over(List<List<Stand>> ends, List<Rect> more, List<Rect> labels) {
        var boxes = new ArrayList<>(more);
        for (var box : this.boxes.values()) {
            if (box.block() == null) boxes.add(body(box));
            else for (var part : box.block().parts()) boxes.add(part.rect());
        }
        var clear = new ArrayList<>(labels);
        clear.addAll(labels());
        var wires = new ArrayList<DcsPipeRoute.Wire>();
        for (var pair : ends) {
            var from = pair.getFirst().end();
            var to = pair.getLast().end();
            var a = from.anchors().getFirst();
            var b = to.anchors().getFirst();
            wires.add(new DcsPipeRoute.Wire(new int[]{a.x(), a.y(), b.x(), a.y(), b.x(), b.y()}, from, to));
        }
        return DcsPipeRoute.lay(wires, boxes, clear, lines.values().stream().map(Line::points).toList(), DcsPipeRoute.SIGNAL);
    }

    /** What a piece fills of its box: under a valve's body its box is empty. */
    public static Rect body(Box box) {
        var r = box.rect();
        return box.symbol() == Symbol.VALVE ? new Rect(r.x(), r.y(), r.w(), 3 * r.h() / 4) : r;
    }

    /** The tags and the pills. */
    private List<Rect> labels() {
        var out = new ArrayList<Rect>();
        for (var box : boxes.values()) if (!box.unit().name().isBlank()) out.add(tag(box));
        for (var line : lines.values()) for (var pill : new Pill[]{line.start(), line.end()}) if (pill != null) out.add(pill.rect());
        return out;
    }

    /** Where a line may leave its end from: a nozzle by its own side, a pill and a junction by any; a pill's top and foot over or under the line's other end {@code across}, where that stands within its width. */
    private DcsPipeRoute.End end(@Nullable Pill pill, @Nullable Flowsheet.End end, int across) {
        if (pill != null) {
            var r = pill.rect();
            int x = across > r.x() + PILL_HALF && across < r.right() - PILL_HALF ? across : pill.x();
            return new DcsPipeRoute.End(List.of(new Anchor(r.x(), pill.y(), Side.LEFT), new Anchor(r.x() + 2 * (pill.w() / 2), pill.y(), Side.RIGHT), new Anchor(x, r.y(), Side.TOP), new Anchor(x, r.bottom(), Side.BOTTOM)), r);
        }
        var box = boxes.get(end.unit());
        var place = place(end.unit(), end.port());
        if (!box.junction()) return new DcsPipeRoute.End(List.of(new Anchor(place.x(), place.y(), place.side())), box.rect());
        return new DcsPipeRoute.End(java.util.Arrays.stream(Side.values()).map(side -> new Anchor(place.x(), place.y(), side)).toList(), box.rect());
    }

    private Map<String, Set<String>> connectedPorts() {
        var ends = new HashMap<String, Set<String>>();
        for (var stream : sheet.streams()) {
            var from = stream.from();
            var to = stream.to();
            if (from != null) ends.computeIfAbsent(from.unit(), id -> new java.util.TreeSet<>()).add(from.port());
            if (to != null) ends.computeIfAbsent(to.unit(), id -> new java.util.TreeSet<>()).add(to.port());
        }
        return ends;
    }

    private boolean claims(@Nullable Flowsheet.End end, Port.Direction direction, Map<String, List<Port>> live) {
        if (end == null || !live.containsKey(end.unit())) return false;
        return live.get(end.unit()).stream().anyMatch(port -> port.id().equals(end.port()) && accepts(port.direction(), direction));
    }

    private boolean accepts(Port.Direction model, Port.Direction stream) {
        return physicalPorts || model == stream;
    }

    /**
     * A unit's ports as the sheet shows them: its model's, each passage's two ends in place of its roles, each end in the direction
     * the streams give it ({@link Wiring}); or, for a unit that cannot say, what its streams name, as its placeholder keeps them.
     */
    private List<Port> ports(Flowsheet.Unit unit, Wiring wiring, Set<String> connected) {
        if (physicalPorts) {
            var built = PlantKinds.physicalPorts(unit.type(), unit.params());
            if (built != null) return withSupplementalPorts(unit, built, connected);
        }
        var model = UnitTypes.model(unit.type());
        if (model != null) try {
            var roles = model.ports(unit.params());
            var passages = model.passages(unit.params());
            var ports = passages.isEmpty() ? roles : shown(unit, roles, passages, wiring);
            return connected.isEmpty() ? ports : withSupplementalPorts(unit, ports, connected);
        } catch (FlowsheetFailure noPorts) {
            // A placeholder keeps what its streams name.
        }
        var kept = new ArrayList<Port>();
        var seen = new HashSet<String>();
        for (var stream : sheet.streams()) {
            if (stream.to() != null && stream.to().unit().equals(unit.id()) && seen.add((physicalPorts ? "" : "i") + stream.to().port())) kept.add(Port.optionalIn(stream.to().port()));
            if (stream.from() != null && stream.from().unit().equals(unit.id()) && seen.add((physicalPorts ? "" : "o") + stream.from().port())) kept.add(Port.out(stream.from().port()));
        }
        return kept;
    }

    private static List<Port> withSupplementalPorts(Flowsheet.Unit unit, List<Port> ports, Set<String> connected) {
        var supplemental = new ArrayList<Port>();
        for (var id : connected) {
            var direction = PlantKinds.auxiliaryPortDirection(unit.type(), id);
            if (direction != null && ports.stream().noneMatch(port -> port.id().equals(id)))
                supplemental.add(new Port(id, direction, false));
        }
        if (supplemental.isEmpty()) return ports;
        var all = new ArrayList<>(ports);
        all.addAll(supplemental);
        return all;
    }

    /** {@code roles} with each passage's two ends where its inlet role stood: each end the inlet or the outlet as the wiring says, with that role's flags. */
    private static List<Port> shown(Flowsheet.Unit unit, List<Port> roles, List<Passage> passages, Wiring wiring) {
        var byId = new HashMap<String, Port>();
        for (var role : roles) byId.put(role.id(), role);
        var shown = new ArrayList<Port>();
        for (var role : roles) {
            var passage = passages.stream().filter(p -> p.in().equals(role.id()) || p.out().equals(role.id())).findFirst().orElse(null);
            if (passage == null) shown.add(role);
            else if (passage.in().equals(role.id())) for (var end : List.of(passage.a(), passage.b())) {
                boolean inlet = Boolean.TRUE.equals(wiring.isInlet(unit.id(), end));
                var played = byId.get(inlet ? passage.in() : passage.out());
                shown.add(new Port(end, played.direction(), played.required(), played.utility()));
            }
        }
        return shown;
    }

    private boolean runs(Flowsheet.Unit unit) {
        var model = UnitTypes.model(unit.type());
        if (model == null) return false;
        try {
            model.ports(unit.params());
            return true;
        } catch (FlowsheetFailure noPorts) {
            return false;
        }
    }

    private Box box(Flowsheet.Unit unit, List<Port> ports, Set<Live> held, Wiring wiring) {
        var symbol = runs(unit) ? Tiles.symbol(unit, sheet.sizing()) : null;
        if (symbol == null) return placeholder(unit, ports, held);
        if (unit.type().equals("column")) return column(unit, ports, held, wiring);
        if (physicalPorts && unit.id().startsWith(PlantSheet.TEE)) return junction(unit, symbol, ports, held);
        int w = symbol.w, h = symbol.h;
        if (symbol == Symbol.MIXER) h = Math.max(h, (ports.size() - 2) * PITCH + 12);
        if (symbol == Symbol.SPLITTER) h = Math.max(h, (ports.size() - 2) * PITCH + 12);
        if (symbol == Symbol.STILL) h = Math.max(h, (cuts(ports) - 1) * PITCH + 24);
        var at = new ArrayList<Place>();
        int inlets = 0, outlets = 0;
        boolean turned = physicalPorts && turned(unit);
        for (var port : ports) {
            // A passage end stands where it stands whichever way its stream runs: its first end where an inlet stood.
            var passage = wiring.passage(unit.id(), port.id());
            boolean first = passage != null ? passage.a().equals(port.id()) != turned : port.direction() == Port.Direction.IN;
            int[] spot = spot(unit, symbol, port, first, w, h, port.direction() == Port.Direction.IN ? inlets : outlets, ports);
            if (port.direction() == Port.Direction.IN) inlets++;
            else outlets++;
            at.add(place(unit, port, unit.x() + spot[0], unit.y() + spot[1], side(spot[2]), held));
        }
        // A lead leaves a top port upward, so the tag stands left of it.
        int lead = at.stream().filter(p -> p.side() == Side.TOP).mapToInt(Place::x).min().orElse(-1);
        // A trickle bed takes its oil and its hydrogen at the top, one from either side, and its quench at the left: its tag stands beside the bed, at the right.
        if (symbol == Symbol.TRICKLE) return new Box(unit, symbol, new Rect(unit.x(), unit.y(), w, h), at, List.of(), unit.x() + w + 4, unit.y() + h / 6, 0, null);
        boolean clear = lead < 0;
        return new Box(unit, symbol, new Rect(unit.x(), unit.y(), w, h), at, List.of(), clear ? unit.x() + w / 2 : lead - 5, unit.y() - 7, clear ? .5f : 1f, null);
    }

    /** A tee as a dot in the middle of its symbol's place, so one the player placed stands where it did; every port of it is that point. */
    private Box junction(Flowsheet.Unit unit, Symbol symbol, List<Port> ports, Set<Live> held) {
        int x = unit.x() + symbol.w / 2, y = unit.y() + symbol.h / 2;
        var at = ports.stream().map(port -> place(unit, port, x, y, port.direction() == Port.Direction.IN ? Side.LEFT : Side.RIGHT, held)).toList();
        return new Box(unit, symbol, new Rect(x - JUNCTION / 2, y - JUNCTION / 2, JUNCTION, JUNCTION), at, List.of(), x, unit.y() - 7, .5f, null);
    }

    /** Whether a valve, a filter or a cooler, whose symbol reads the same both ways, has its first end at the right: each end faces what its line goes to; where both stand on one side, the nearer has it. */
    private boolean turned(Flowsheet.Unit unit) {
        if (!unit.type().equals("valve") && !unit.type().equals("filter") && !unit.type().equals("cooler")) return false;
        var passages = Wiring.passages(unit);
        if (passages.size() != 1) return false;
        int[] a = beyond(unit.id(), passages.getFirst().a()), b = beyond(unit.id(), passages.getFirst().b());
        if (a == null || b == null) return a != null ? a[0] > unit.x() : b != null && b[0] < unit.x();
        boolean right = a[0] > unit.x();
        if (right != b[0] > unit.x()) return right;
        return away(unit, a) < away(unit, b) == right;
    }

    private static int away(Flowsheet.Unit unit, int[] at) {
        return Math.abs(at[0] - unit.x()) + Math.abs(at[1] - unit.y());
    }

    /** Where what the line on port {@code port} of {@code unit} goes to stands; null where nothing says. */
    private int @Nullable [] beyond(String unit, String port) {
        for (var stream : sheet.streams()) {
            boolean from = stream.from() != null && stream.from().unit().equals(unit) && stream.from().port().equals(port);
            if (!from && (stream.to() == null || !stream.to().unit().equals(unit) || !stream.to().port().equals(port))) continue;
            var other = from ? stream.to() : stream.from();
            if (other != null) return sheet.units().stream().filter(u -> u.id().equals(other.unit())).map(u -> new int[]{u.x(), u.y()}).findFirst().orElse(null);
            if (stream.route().isEmpty()) return null;
            var end = from ? stream.route().getLast() : stream.route().getFirst();
            return new int[]{end.x(), end.y()};
        }
        return null;
    }

    private Place place(Flowsheet.Unit unit, Port port, int x, int y, Side side, Set<Live> held) {
        int colour = physicalPorts && (port.id().equals(BLANKET) || port.id().equals(RELIEF)) ? PortColours.VAPOUR : rgb(port.id());
        return new Place(unit.id(), port.id(), port.direction(), port.required(), x, y, side, colour, held.contains(new Live(unit.id(), port.id())));
    }

    private static Side side(int index) {
        return Side.values()[index];
    }

    private static final int L = 0, R = 1, T = 2, B = 3;

    /** A port's spot in its symbol's box and the side it leaves by; {@code in}: an inlet, or a passage's first end. */
    private static int[] spot(Flowsheet.Unit unit, Symbol symbol, Port port, boolean in, int w, int h, int order, List<Port> ports) {
        String id = port.id();
        return switch (unit.type()) {
            case "pump" -> new int[]{in ? 0 : w, 13, in ? L : R};
            case "compressor", "vacuum_pump" -> new int[]{in ? 0 : w, 19, in ? L : R};
            // The motive nozzle on the axis at the left end, the suction's branch on top of the chest, the diffuser's exit at the right.
            case "ejector" -> switch (id) {
                case "suction" -> new int[]{10, 0, T};
                case "motive" -> new int[]{0, h / 2, L};
                default -> new int[]{w, h / 2, R};
            };
            case "mixer" -> in ? new int[]{0, stacked(order, ports.size() - 1, h), L} : new int[]{w, h / 2, R};
            // A flare's gas enters its riser near the foot.
            case "flare" -> new int[]{0, h - 8, L};
            // A chimney's gas enters its foot.
            case "chimney" -> new int[]{0, h - 8, L};
            // Fuel enters the combustor at the left. The water and steam ports bracket the duct, and rejected fuel leaves at the right.
            case "gas_turbine" -> switch (id) {
                case "feedwater" -> new int[]{w - 10, h, B};
                case "steam" -> new int[]{w - 10, 0, T};
                case com.wormzjl.icheme.science.flowsheet.unit.PrimeMoverUnit.REJECTED_FUEL -> new int[]{w, h / 2, R};
                default -> new int[]{0, h / 2, L};
            };
            case "splitter" -> in ? new int[]{0, h / 2, L} : new int[]{w, stacked(order, ports.size() - 1, h), R};
            // A batch still (batch 2026-11-09-batch-distiller, W7): the charge into the pot, the drain under the firebox, the vent on the worm
            // tub, the cuts down the tub's side.
            case "batch_still" -> switch (id) {
                case "charge" -> new int[]{0, h / 2, L};
                case "fuel" -> new int[]{0, h - 10, L};
                case "residue" -> new int[]{16, h, B};
                case "vent" -> new int[]{w - 9, 0, T};
                case "vapour" -> new int[]{w, 12, R};
                case "water_a" -> new int[]{w / 5, 0, T};
                case "water_b" -> new int[]{w / 2, 0, T};
                default -> new int[]{w, stacked(portGroupIndex(ports, "cut/", id), cuts(ports), h), R};
            };
            // Crude and wash enter the left, oil and relief leave the crown, and brine leaves the bottom.
            case "desalter" -> switch (id) {
                case "in" -> new int[]{0, h / 2, L};
                case "wash" -> new int[]{0, 3 * h / 4, L};
                case "oil" -> new int[]{w / 2, 0, T};
                case RELIEF -> new int[]{3 * w / 4, 0, T};
                default -> new int[]{w / 2, h, B};
            };
            // The adsorber set: gas in high on the left, off gas from the top, the product low on the right.
            case com.wormzjl.icheme.science.flowsheet.unit.AdsorberUnit.TYPE -> switch (id) {
                case "in" -> new int[]{0, h / 4, L};
                case "off_gas" -> new int[]{w / 2, 0, T};
                default -> new int[]{w, 3 * h / 4, R};
            };
            // A trickle bed (batch 2026-12-11-catalyst-trickle-bed, S1.4): the oil and the hydrogen into the top head, the cold quench
            // at the side between the beds, the effluent out of the bottom.
            case "trickle_bed" -> switch (id) {
                case "feed" -> new int[]{w / 3, 0, T};
                case "hydrogen" -> new int[]{2 * w / 3, 0, T};
                case "quench" -> new int[]{0, 21 * h / 50, L};
                default -> new int[]{w / 2, h, B};
            };
            // The shell boiler (WP9): feedwater at the left, steam from the crown, blowdown from the bottom; on a plant sheet its
            // burner's fuel low on the fired front head, below the feedwater, and a safety valve's outlet on the crown (batch
            // 2026-12-12-dcs-boiler-lines). The feedwater stands a quarter down so the two ends' pills clear each other.
            case "shell_boiler" -> switch (id) {
                case "feed" -> new int[]{0, h / 4, L};
                case "steam" -> new int[]{w / 2, 0, T};
                case "fuel" -> new int[]{0, 3 * h / 4, L};
                case RELIEF -> new int[]{3 * w / 4, 0, T};
                default -> new int[]{w / 2, h, B};
            };
            case "drum", "storage_tank" -> switch (id) {
                case "in" -> new int[]{0, h / 2, L};
                case BLANKET -> new int[]{w / 4, 0, T};
                case "gas" -> new int[]{w / 2, 0, T};
                case RELIEF -> new int[]{3 * w / 4, 0, T};
                case "oil" -> new int[]{w, h / 2, R};
                case "overflow" -> new int[]{w, h / 4, R};
                default -> {
                    // A built drum's side nozzles, a built tank's inlets and outlets.
                    for (var group : new String[]{"side/", "in/"}) if (id.startsWith(group)) yield new int[]{0, portGroupOffset(ports, group, id, h), L};
                    if (id.startsWith("out/")) yield new int[]{portGroupOffset(ports, "out/", id, w), h, B};
                    yield new int[]{w / 2, h, B};
                }
            };
            case "exchanger" -> switch (id) {
                case "tube_a" -> new int[]{0, 14, L};
                case "tube_b" -> new int[]{w, 14, R};
                case "shell_a" -> new int[]{48, h, B};
                default -> new int[]{16, h, B};
            };
            case "kettle" -> switch (id) {
                case "tube_a" -> new int[]{0, 11, L};
                case "tube_b" -> new int[]{0, 23, L};
                case "feed" -> new int[]{46, h, B};
                case "gas" -> new int[]{44, 0, T};
                default -> new int[]{w, 24, R};
            };
            // Either end of its bank takes the stream (owner 2026-11-04), so it stands as every passage does: first end left.
            case "cooler" -> new int[]{in ? 0 : w, 8, in ? L : R};
            // The basin's makeup enters low on the inlet's side and its blowdown leaves from the bottom (D7 of batch 2026-12-10-test-world-utilities).
            case CoolingTowerUnit.INDUCED, CoolingTowerUnit.NATURAL -> switch (id) {
                case CoolingTowerUnit.MAKEUP_IN -> new int[]{0, 5 * h / 6, L};
                case CoolingTowerUnit.BLOWDOWN_OUT -> new int[]{w / 2, h, B};
                default -> in ? new int[]{0, h / 2, L} : new int[]{w, 5 * h / 6, R};
            };
            // A cabin's convection box sits on its radiant box, narrower: its coil ends stand on the box's sides.
            case "fired_heater" -> symbol == Symbol.CABIN ? switch (id) {
                case "convection_a" -> new int[]{16, 18, L};
                case "convection_b" -> new int[]{58, 18, R};
                case "a", "radiant_a" -> new int[]{0, 56, L};
                case "fuel" -> new int[]{w / 2, h, B};
                default -> new int[]{w, 46, R};
            } : switch (id) {
                case "convection_a" -> new int[]{7, 20, L};
                case "convection_b" -> new int[]{51, 20, R};
                case "a", "radiant_a" -> new int[]{0, 66, L};
                case "fuel" -> new int[]{w / 2, h, B};
                default -> new int[]{58, 42, R};
            };
            default -> new int[]{in ? 0 : w, h / 2, in ? L : R};
        };
    }

    /** A batch still's cut ports, which come first among its outlets. */
    private static int cuts(List<Port> ports) {
        return Math.max(1, (int) ports.stream().filter(p -> p.id().startsWith("cut/")).count());
    }

    private static int portGroupIndex(List<Port> ports, String prefix, String id) {
        int index = 0;
        for (var port : ports) {
            if (port.id().equals(id)) break;
            if (port.id().startsWith(prefix)) index++;
        }
        return index;
    }

    private static int portGroupOffset(List<Port> ports, String prefix, String id, int length) {
        long count = ports.stream().filter(port -> port.id().startsWith(prefix)).count();
        return (portGroupIndex(ports, prefix, id) + 1) * length / ((int) count + 1);
    }

    /** The {@code order}th of {@code n} ports at {@link #PITCH}, about the middle of a box {@code h} high. */
    private static int stacked(int order, int n, int h) {
        return h / 2 + (2 * order - (n - 1)) * PITCH / 2;
    }

    private Box placeholder(Flowsheet.Unit unit, List<Port> ports, Set<Live> held) {
        int w = Symbol.HEATER.w, in = (int) ports.stream().filter(p -> p.direction() == Port.Direction.IN).count(), out = ports.size() - in;
        int h = Math.max(Symbol.HEATER.h, 2 * END + (Math.max(in, out) - 1) * PITCH);
        var at = new ArrayList<Place>();
        int i = 0, o = 0;
        for (var port : ports) {
            boolean inlet = port.direction() == Port.Direction.IN;
            int y = spaced(inlet ? i++ : o++, inlet ? in : out, h);
            at.add(place(unit, port, unit.x() + (inlet ? 0 : w), unit.y() + y, inlet ? Side.LEFT : Side.RIGHT, held));
        }
        return new Box(unit, null, new Rect(unit.x(), unit.y(), w, h), at, List.of(), unit.x() + w / 2, unit.y() - 7, .5f, null);
    }

    /** The {@code order}th of {@code n} ports spaced to fill a side {@code h} high. */
    private static int spaced(int order, int n, int h) {
        return n == 1 ? h / 2 : END + order * (h - 2 * END) / (n - 1);
    }

    /** Section 3.11's rule, drawn by {@link ColumnBlock}: its frame is the box, and its ports stand on the frame. */
    private Box column(Flowsheet.Unit unit, List<Port> ports, Set<Live> held, Wiring wiring) {
        // A utility side whose stream enters by its second end draws its arrows that way.
        var reversed = new HashSet<String>();
        for (var passage : Wiring.passages(unit)) if (passage.b().equals(wiring.inlet(unit.id(), passage))) reversed.add(passage.a());
        var block = ColumnBlock.of(unit, ColumnDoor.of(unit.params()), reversed);
        var at = new ArrayList<Place>();
        for (var port : ports) {
            var spot = block.spot(port.id());
            at.add(place(unit, port, spot.x(), spot.y(), spot.side(), held));
        }
        var frame = block.frame();
        return new Box(unit, Symbol.COLUMN_TOP, frame, at, block.marks(), frame.x() + PLATE_ROOM + 6, frame.y(), 0f, block);
    }

    // ---- Lines ----

    /** Where a line ends: a point, the side it leaves by. */
    record Anchor(int x, int y, Side side) {
    }

    private @Nullable Place live(@Nullable Flowsheet.End end, Port.Direction direction) {
        if (end == null) return null;
        var place = place(end.unit(), end.port());
        return place != null && accepts(place.direction(), direction) ? place : null;
    }

    private int pillWidth(String text) {
        return Math.max(PILL_LEAST, m.width(text) + PILL_PAD);
    }

    private Line line(Flowsheet.Stream stream, int order) {
        var route = new ArrayList<int[]>();
        for (var point : stream.route()) route.add(new int[]{point.x(), point.y()});
        var from = live(stream.from(), Port.Direction.OUT);
        var to = live(stream.to(), Port.Direction.IN);
        // A pill's place is a route point only where its end is open; a lost end's stands near its unit.
        boolean openStart = stream.from() == null, openEnd = stream.to() == null;
        int w = pillWidth(stream.name());
        int[] startAt = openStart && !route.isEmpty() ? route.removeFirst() : null;
        int[] endAt = openEnd && !route.isEmpty() ? route.removeLast() : null;
        if (openStart && openEnd && endAt == null && startAt != null) {
            // Both ends open on one point: one pill, a feed's if it holds a feed.
            boolean feed = stream.feed() != null;
            var pill = new Pill(stream.id(), stream.name(), feed, startAt[0], startAt[1], w, feed, false, true);
            return new Line(stream, new int[0], feed ? pill : null, feed ? null : pill, false, 0, 0, startAt[0], startAt[1]);
        }
        var first = route.isEmpty() ? null : route.getFirst();
        var last = route.isEmpty() ? null : route.getLast();
        if (startAt == null && from == null) startAt = free(stream.from(), to, first, order, w, true);
        if (endAt == null && to == null) endAt = free(stream.to(), from, last, order, w, false);
        Pill start = null, end = null;
        Anchor a, b;
        int[] towardsB = first != null ? first : to != null ? new int[]{to.x(), to.y()} : endAt;
        int[] towardsA = last != null ? last : from != null ? new int[]{from.x(), from.y()} : startAt;
        if (from != null) a = new Anchor(from.x(), from.y(), from.side());
        else {
            boolean routed = openStart && !stream.route().isEmpty();
            start = new Pill(stream.id(), stream.name(), true, startAt[0], startAt[1], w, stream.feed() != null, !openStart, routed);
            a = edge(start, towardsB);
        }
        if (to != null) b = new Anchor(to.x(), to.y(), to.side());
        else {
            boolean routed = openEnd && !stream.route().isEmpty();
            end = new Pill(stream.id(), stream.name(), false, endAt[0], endAt[1], w, false, !openEnd, routed);
            b = edge(end, towardsA);
        }
        if (!physicalPorts && route.isEmpty() && from != null && to != null && from.unit().equals(to.unit())
                && a.side().across() && b.side().across() && a.side() != b.side()) {
            var box = boxes.get(from.unit()).rect();
            int above = (a.y() - box.y()) + (b.y() - box.y());
            int below = (box.bottom() - a.y()) + (box.bottom() - b.y());
            // The top lead also clears the equipment tag.
            int turnY = above + STUB <= below ? box.y() - 2 * STUB : box.bottom() + STUB;
            int leadX = a.side() == Side.LEFT ? box.x() - STUB : box.right() + STUB;
            int trailX = b.side() == Side.LEFT ? box.x() - STUB : box.right() + STUB;
            route.add(new int[]{leadX, a.y()});
            route.add(new int[]{leadX, turnY});
            route.add(new int[]{trailX, turnY});
            route.add(new int[]{trailX, b.y()});
        }
        int[] points = points(a, b, route);
        int[] name = name(points, stream.name());
        return new Line(stream, points, start, end, start == null && end == null, name[0], name[1], name[2], name[3]);
    }

    /** Where a pill stands with no route point for it: out from the port at the line's other end, or near the unit its lost end names. */
    private int[] free(@Nullable Flowsheet.End lost, @Nullable Place other, int @Nullable [] corner, int order, int w, boolean start) {
        if (lost != null) {
            var box = boxes.get(lost.unit());
            if (box != null) {
                int count = 0;
                for (var stream : sheet.streams()) {
                    var end = start ? stream.to() : stream.from();
                    if (end != null && end.unit().equals(lost.unit())) count++;
                }
                int y = box.rect().y() + 12 + Math.floorMod(order, Math.max(1, count + 1)) * (2 * PILL_HALF + 4);
                return new int[]{start ? box.rect().x() - w / 2 - 20 : box.rect().right() + w / 2 + 20, y};
            }
        }
        if (corner != null) return new int[]{corner[0] + (start ? -1 : 1) * (w / 2 + 12), corner[1]};
        if (other != null) {
            var side = other.side();
            int x = other.x() + side.dx * (w / 2 + 2 * STUB + 2) + (side.across() ? 0 : w / 2 + 2 * STUB);
            int y = other.y() + side.dy * (PILL_HALF + 2 * STUB);
            if (physicalPorts && !side.across()) {
                // Labels on adjacent top or bottom nozzles are wider than their port spacing.
                while (coversOpenEnd(new Rect(x - w / 2, y - PILL_HALF, w, 2 * PILL_HALF)))
                    y += side.dy * (2 * PILL_HALF + 4);
            }
            return new int[]{x, y};
        }
        return new int[]{40, 20 + 2 * PILL_HALF * order};
    }

    private boolean coversOpenEnd(Rect rect) {
        for (var line : lines.values()) {
            if (line.start() != null && line.start().rect().overlaps(rect)) return true;
            if (line.end() != null && line.end().rect().overlaps(rect)) return true;
        }
        return false;
    }

    /** A pill's line joins the edge nearer the line's other end. */
    private static Anchor edge(Pill pill, int @Nullable [] towards) {
        boolean left = towards != null && towards[0] < pill.x();
        return new Anchor(pill.x() + (left ? -1 : 1) * pill.w() / 2, pill.y(), left ? Side.LEFT : Side.RIGHT);
    }

    /** An orthogonal line: with no corners, out of each end by {@link #STUB}, then one or two bends, a line between two ports on one face standing {@link #LOOP} off it so it reads as a line and not as the box's edge; with corners, through them, an elbow where two points share neither x nor y. */
    private static int[] points(Anchor a, Anchor b, List<int[]> corners) {
        var out = new ArrayList<int[]>();
        out.add(new int[]{a.x(), a.y()});
        if (corners.isEmpty()) {
            int ax = a.x() + a.side().dx * STUB, ay = a.y() + a.side().dy * STUB, bx = b.x() + b.side().dx * STUB, by = b.y() + b.side().dy * STUB;
            if (a.y() == b.y() && a.side().across() && b.side().across() && a.side().dx > 0 == a.x() < b.x() && a.side() != b.side()) {
                out.add(new int[]{b.x(), b.y()});
                return flat(out);
            }
            if (a.x() == b.x() && !a.side().across() && !b.side().across() && a.side() != b.side() && a.side().dy > 0 == a.y() < b.y()) {
                out.add(new int[]{b.x(), b.y()});
                return flat(out);
            }
            out.add(new int[]{ax, ay});
            if (a.side().across() && b.side().across()) {
                int mid = a.side() != b.side() ? (ax + bx) / 2 : a.x() == b.x() ? a.x() + a.side().dx * LOOP : a.side().dx < 0 ? Math.min(ax, bx) : Math.max(ax, bx);
                out.add(new int[]{mid, ay});
                out.add(new int[]{mid, by});
            } else if (!a.side().across() && !b.side().across()) {
                int mid = a.side() != b.side() ? (ay + by) / 2 : a.y() == b.y() ? a.y() + a.side().dy * LOOP : a.side().dy < 0 ? Math.min(ay, by) : Math.max(ay, by);
                out.add(new int[]{ax, mid});
                out.add(new int[]{bx, mid});
            } else if (a.side().across()) out.add(new int[]{bx, ay});
            else out.add(new int[]{ax, by});
            out.add(new int[]{bx, by});
            out.add(new int[]{b.x(), b.y()});
            return flat(out);
        }
        boolean across = a.side().across();
        var through = new ArrayList<>(corners);
        through.add(new int[]{b.x(), b.y()});
        for (int i = 0; i < through.size(); i++) {
            int[] p = out.getLast(), q = through.get(i);
            if (p[0] != q[0] && p[1] != q[1]) {
                boolean last = i == through.size() - 1;
                // Into an end along the side it leaves by.
                out.add((last ? !b.side().across() : across) ? new int[]{q[0], p[1]} : new int[]{p[0], q[1]});
            }
            int[] r = out.getLast();
            across = r[1] != q[1];
            out.add(q);
        }
        return flat(out);
    }

    /** {@code points} with repeats and points on a straight run left out. */
    static int[] flat(List<int[]> points) {
        var kept = new ArrayList<int[]>();
        for (var p : points) {
            if (!kept.isEmpty() && kept.getLast()[0] == p[0] && kept.getLast()[1] == p[1]) continue;
            if (kept.size() >= 2) {
                int[] a = kept.get(kept.size() - 2), b = kept.getLast();
                boolean straight = a[0] == b[0] && b[0] == p[0] && (b[1] - a[1]) * (p[1] - b[1]) >= 0 || a[1] == b[1] && b[1] == p[1] && (b[0] - a[0]) * (p[0] - b[0]) >= 0;
                if (straight) kept.removeLast();
            }
            kept.add(p);
        }
        int[] flat = new int[kept.size() * 2];
        for (int i = 0; i < kept.size(); i++) {
            flat[2 * i] = kept.get(i)[0];
            flat[2 * i + 1] = kept.get(i)[1];
        }
        return flat;
    }

    /** A stream's name: over its longest across segment, on its longest down one where the name does not fit that; then a place on that segment beside the name, for its tear. */
    private int[] name(int[] p, String text) {
        int across = -1, down = -1, wide = 0, tall = 0;
        for (int i = 0; i + 3 < p.length; i += 2) {
            int dx = Math.abs(p[i + 2] - p[i]), dy = Math.abs(p[i + 3] - p[i + 1]);
            if (dy == 0 && dx > wide) {
                wide = dx;
                across = i;
            }
            if (dx == 0 && dy > tall) {
                tall = dy;
                down = i;
            }
        }
        if (across >= 0 && (wide >= m.width(text) + 4 || down < 0)) {
            int mx = (p[across] + p[across + 2]) / 2, my = p[across + 1];
            return new int[]{mx, my - 8, mx + Math.max(0, Math.min(m.width(text) / 2 + 11, wide / 2 - 8)), my};
        }
        if (down >= 0) {
            int mx = p[down], my = (p[down + 1] + p[down + 3]) / 2;
            return new int[]{mx, my, mx, my + Math.max(0, Math.min(16, tall / 2 - 8))};
        }
        return new int[]{p.length > 0 ? p[0] : 0, p.length > 1 ? p[1] : 0, 0, 0};
    }

    // ---- Hit tests ----

    /** What lies at design point ({@code x}, {@code y}), or null: port, pill, name, unit, line, within {@link #REACH} canvas pixels at {@code zoom}. */
    public @Nullable Hit at(double x, double y, double zoom) {
        double reach = REACH / zoom;
        Place nearest = null;
        double nearestDistance = Double.POSITIVE_INFINITY;
        for (var box : boxes.values()) if (!box.junction()) for (var place : box.places()) {
            double dx = x - place.x(), dy = y - place.y();
            if (!(Math.abs(dx) <= PORT / 2.0 + reach && Math.abs(dy) <= PORT / 2.0 + reach)) continue;
            if (!physicalPorts) return new Hit(Kind.PORT, place, place.unit(), null, 0, false);
            // At low zoom adjacent nozzles can both be under the pointer. Pick the one nearest the pointer.
            double distance = dx * dx + dy * dy;
            if (distance >= nearestDistance) continue;
            nearest = place;
            nearestDistance = distance;
        }
        if (nearest != null) return new Hit(Kind.PORT, nearest, nearest.unit(), null, 0, false);
        for (var line : lines.values())
            for (var pill : new Pill[]{line.start(), line.end()})
                if (pill != null && pill.rect().contains(x, y)) return new Hit(Kind.PILL, null, null, pill.stream(), 0, pill.start());
        for (var box : boxes.values())
            if (tag(box).contains(x, y)) return new Hit(Kind.NAME, null, box.unit().id(), null, 0, false);
        for (var line : lines.values())
            if (line.hasName() && name(line).contains(x, y)) return new Hit(Kind.NAME, null, null, line.stream().id(), 0, false);
        for (var box : boxes.values())
            if (grabs(box, x, y, reach)) return new Hit(Kind.UNIT, null, box.unit().id(), null, 0, false);
        for (var line : lines.values()) {
            int[] p = line.points();
            for (int i = 0; i + 3 < p.length; i += 2) if (onSegment(p, i, x, y, reach)) return new Hit(Kind.LINE, null, null, line.stream().id(), i / 2, false);
        }
        return null;
    }

    /**
     * Whether a press at ({@code x}, {@code y}) takes the unit: a symbol's box; on a column, what is drawn: the frame's outline,
     * the tower, the members and the pipes between them, within {@code reach}. The empty plate inside pans (the owner, 2026-11-04,
     * "Empty inside pans", in place of D23's grab anywhere in the frame); the tag and the ports are found before.
     */
    private static boolean grabs(Box box, double x, double y, double reach) {
        var block = box.block();
        if (block == null) return box.rect().contains(x, y);
        var f = block.frame();
        if (x < f.x() - reach || x > f.right() + reach || y < f.y() - reach || y > f.bottom() + reach) return false;
        if (x < f.x() + reach || x > f.right() - reach || y < f.y() + reach || y > f.bottom() - reach) return true;
        // The tower is a part.
        for (var part : block.parts()) if (part.at(x, y, reach)) return true;
        for (var pipe : block.pipes()) {
            int[] p = pipe.points();
            for (int i = 0; i + 3 < p.length; i += 2) if (onSegment(p, i, x, y, reach)) return true;
        }
        return false;
    }

    /** Whether ({@code x}, {@code y}) lies within {@code reach} of the straight segment from point {@code i} of {@code p} to the next. */
    private static boolean onSegment(int[] p, int i, double x, double y, double reach) {
        double dx = Math.max(Math.min(p[i], p[i + 2]) - x, x - Math.max(p[i], p[i + 2])), dy = Math.max(Math.min(p[i + 1], p[i + 3]) - y, y - Math.max(p[i + 1], p[i + 3]));
        return dx <= reach && dy <= reach;
    }

    /** The box a unit's tag stands in, as the painter places it at full size: a column's is the plate on its frame's top edge. */
    public Rect tag(Box box) {
        int w = m.width(box.unit().name()) + 2;
        if (box.column()) return new Rect(box.tagX() - PLATE_ROOM, box.tagY() - 6, w + 2 * PLATE_ROOM - 2, 12);
        return new Rect(box.tagX() - (int) (w * box.tagAnchor()), box.tagY() - 6, w, 11);
    }

    /** The part of a column at design point ({@code x}, {@code y}), within {@link #REACH} canvas pixels at {@code zoom}, or null. A valve stands before the tower it may touch. */
    public ColumnBlock.@Nullable Part part(double x, double y, double zoom) {
        double reach = REACH / zoom;
        for (var box : boxes.values()) {
            if (box.block() == null) continue;
            var parts = box.block().parts();
            for (int i = parts.size() - 1; i >= 0; i--) if (parts.get(i).at(x, y, reach)) return parts.get(i);
        }
        return null;
    }

    /** The box a stream's name stands in, as the painter places it at full size. */
    public Rect name(Line line) {
        int w = m.width(line.stream().name()) + 2;
        return new Rect(line.nameX() - w / 2, line.nameY() - 6, w, 11);
    }

    /** The sheet's extent, ports and pills too; a sheet with nothing on it has none. */
    public @Nullable Rect bounds() {
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE;
        var rects = new ArrayList<Rect>();
        for (var box : boxes.values()) {
            rects.add(box.rect());
            rects.add(tag(box));
        }
        for (var line : lines.values()) {
            if (line.start() != null) rects.add(line.start().rect());
            if (line.end() != null) rects.add(line.end().rect());
            int[] p = line.points();
            for (int i = 0; i + 1 < p.length; i += 2) rects.add(new Rect(p[i], p[i + 1], 0, 0));
        }
        for (var r : rects) {
            x0 = Math.min(x0, r.x());
            y0 = Math.min(y0, r.y());
            x1 = Math.max(x1, r.right());
            y1 = Math.max(y1, r.bottom());
        }
        return rects.isEmpty() ? null : new Rect(x0, y0, x1 - x0, y1 - y0);
    }
}
