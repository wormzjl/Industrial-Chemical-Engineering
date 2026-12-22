package com.wormzjl.icheme.science.equipment;

import static com.wormzjl.icheme.science.equipment.Mesh.*;

import java.util.*;

/**
 * Safety sign plates on equipment (batch 2026-12-01-equipment-visual-refinements, package S-A; owner's pick 2026-12-01):
 * a plate on the part that carries a hazard when that part has a face in reach, else at its approach, at the foot of each
 * ladder or stair and on the deck it leads to. Every plate stands 1.0 to 2.0 m over a standing surface of its equipment
 * (the ground or a deck), within {@link #REACH} of an eye {@link #EYE} over that surface and in sight from it (OSHA
 * 1910.145, ANSI Z535.4: seen before the hazard is reached, on or next to its source; BS 5499-4: at eye level).
 *
 * <p>The plan is built once per shape from the shape's own mesh (the parts, the service cases), the unit's decks, ladders
 * and stairs, and the hazard parts a design names ({@link ProcessUnit#hazards}); the mesh, the click card and the gates
 * read the same plates.
 */
public final class EquipmentSigns {
    private EquipmentSigns() {}

    /** The pictograms: simplified ISO 7010 forms, drawn by {@code tools/safety-signs}. */
    public enum Sign {
        /** Electricity. */
        W012(Material.SIGN_W012),
        /** Hot surface. */
        W017(Material.SIGN_W017),
        /** Automatic start-up. */
        W018(Material.SIGN_W018),
        /** Wear ear protection. */
        M003(Material.SIGN_M003),
        /** Flammable material. */
        W021(Material.SIGN_W021),
        /** No open flame. */
        P003(Material.SIGN_P003);

        public final Material material;

        Sign(Material material) {
            this.material = material;
        }

        /** The sign's language key: {@code gui.icheme.sign.<id>} (its name), and {@code .advice} after it (one line of advice). */
        public String key() {
            return "gui.icheme.sign." + name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * A part a design names as a hazard's carrier, a box {@code low} to {@code high} in its frame: its {@code signs} (the
     * kind's own where empty), {@code reached} where a player meets the part from the ground or a deck, else signed at its
     * approach (the climbs that lead up to it); {@code own} where the part is low and carries its own plate at its own height
     * ({@link #OWN} and up: a small motor's terminal box) rather than a post in front of it.
     */
    record Hazard(double[] low, double[] high, Set<Sign> signs, boolean reached, boolean own) {
        Hazard {
            low = low.clone();
            high = high.clone();
            signs = signs.isEmpty() ? Set.of() : Collections.unmodifiableSet(EnumSet.copyOf(signs));
        }

        Hazard(double[] low, double[] high, Set<Sign> signs, boolean reached) {
            this(low, high, signs, reached, false);
        }
    }

    /** The plate's side, its thickness, the gap between two plates side by side, m. */
    public static final double PLATE = .32, THICK = .02, BETWEEN = .05;
    /** An eye over the standing surface, the reach round it, m (the game's player; the option sheet's true-scale panels). */
    public static final double EYE = 1.62, REACH = 4.5;
    /** The band a plate's centre stands in over its surface, the centre preferred, and the approach plates' centre, m. */
    public static final double LOW = 1.0, HIGH = 2.0, PREFERRED = 1.75;
    /** The lowest centre of a low part's own plate ({@link Hazard#own}), m (owner's choice A, 2026-12-01). */
    public static final double OWN = .4;
    /** The largest motor whose frame was one block high, kW: its automatic start-up sign is on its terminal box, its own height. */
    public static final double SMALL_MOTOR = 11;

    /** Whether {@code shape} is a small motor ({@link #SMALL_MOTOR}): its plate on its terminal box at the box's own height. */
    public static boolean smallMotor(EquipmentShape shape) {
        return shape.kind() == EquipmentShape.Kind.MOTOR && shape.duty().power() <= SMALL_MOTOR + 1e-9;
    }

    /** A plate's stand-off from its carrier (the bracket), the longest bracket, a sign post's side, m. */
    static final double STANDOFF = .03, BRACKET = .2, POST = .05;
    /** Half a bracket's section, m, and the most its corners' seats may differ in depth (a round shell's curve). */
    static final double BRACKET_HALF_WIDTH = .03, BRACKET_HALF_HEIGHT = .05, SEAT = .03;
    /** A sign post's base plate past the post, and its thickness, m. */
    static final double FOOT = .05, FOOT_THICK = .015;
    /** A plate's distance from the box it stands beside, m. */
    static final double BESIDE = .08;
    /** How far a service case's lid opens in front of it, m. */
    static final double LID_ROOM = .35;
    /** The room kept in front of a socket, and round it, m: the gland's 55 mm and the owner's 0.3 m past its end (the K-A gate). */
    static final double SOCKET_ROOM = .055 + .3, SOCKET_HALF = .12;

    /**
     * One plate in the shape's box: its pictogram, the centre of its face, the face it looks out of (a {@link
     * LineGeometry} face, 2 to 5), the standing surface it is read from (box y), its box, and the eye that reads it.
     */
    public record Plate(Sign sign, double[] centre, int face, double surface, double[] low, double[] high, double[] eye) {
        public Plate {
            centre = centre.clone();
            low = low.clone();
            high = high.clone();
            eye = eye.clone();
        }

        @Override
        public double[] centre() {
            return centre.clone();
        }

        @Override
        public double[] low() {
            return low.clone();
        }

        @Override
        public double[] high() {
            return high.clone();
        }

        @Override
        public double[] eye() {
            return eye.clone();
        }
    }

    public static final class Plan {
        static final Plan EMPTY = new Plan(List.of(), List.of());
        private final List<Plate> plates;
        private final List<Polygon> polygons;

        Plan(List<Plate> plates, List<Polygon> polygons) {
            this.plates = List.copyOf(plates);
            this.polygons = List.copyOf(polygons);
        }

        public List<Plate> plates() {
            return plates;
        }

        public List<Polygon> polygons() {
            return polygons;
        }

        /** The nearest plate the ray from {@code from} along unit {@code dir} (box coordinates) meets within {@code range}, or null. */
        public Plate hit(double[] from, double[] dir, double range) {
            Plate best = null;
            double nearest = range;
            for (var p : plates) {
                double t = slab(from, dir, p.low, p.high);
                if (t >= 0 && t < nearest) {
                    nearest = t;
                    best = p;
                }
            }
            return best;
        }
    }

    /** The coverage table of the plan (owner's pick S-A): the pictograms a shape carries. */
    public static Set<Sign> signs(EquipmentShape shape) {
        var out = EnumSet.noneOf(Sign.class);
        switch (shape.kind()) {
            case DESALTER, SUBSTATION -> out.add(Sign.W012);
            case MOTOR -> {
                out.add(Sign.W018);
                if (shape.duty().power() > MotorDesign.LOW_VOLTAGE) out.add(Sign.W012);
            }
            case GENERATOR -> {
                if (shape.duty().power() > MotorDesign.LOW_VOLTAGE) out.add(Sign.W012);
            }
            case BATCH_STILL -> out.add(EquipmentServices.electricStill(shape) ? Sign.W012 : Sign.W017);
            // A shell boiler (steam generation batch, WP4): its elements' electricity, else its fire.
            case SHELL_BOILER -> out.add(shape.boilerHeater() == EquipmentShape.BoilerHeater.ELECTRIC ? Sign.W012 : Sign.W017);
            case CABIN_HEATER, VERTICAL_HEATER, GRATE_BOILER, FLUIDIZED_BED_BOILER -> out.add(Sign.W017);
            case STEAM_TURBINE, GAS_TURBINE, COMBUSTION_ENGINE -> {
                out.add(Sign.W017);
                out.add(Sign.M003);
            }
            case COMPRESSOR, CENTRIFUGAL_COMPRESSOR -> {
                out.add(Sign.W018);
                out.add(Sign.M003);
            }
            case PUMP, PLUNGER_PUMP, LIQUID_RING_PUMP, DRY_SCREW_PUMP, GEARBOX, AIR_COOLER, INDUCED_DRAFT_COOLING_TOWER ->
                    out.add(Sign.W018);
            case TANK, SPHERE -> {
                out.add(Sign.W021);
                out.add(Sign.P003);
            }
            case FLARE_STACK -> out.add(Sign.W021);
            default -> {}
        }
        return out;
    }

    // ---- The plan ----------------------------------------------------------------------------------------------------

    /** A facet in the frame: its points, unit normal, plane offset and bounds. */
    private record Face(double[][] points, double[] normal, double offset, double[] min, double[] max) {}

    /** The faces a line along axis a can cross, in the shape's order, and four numbers each: its span along b and along y, widened by 1e-9. */
    private record Across(Face[] faces, double[] spans) {
        static Across of(List<Face> all, int a, int b) {
            var faces = all.stream().filter(f -> !(Math.abs(f.normal[a]) < 1e-6)).toArray(Face[]::new);
            var spans = new double[4 * faces.length];
            for (int i = 0; i < faces.length; i++) {
                spans[4 * i] = faces[i].min[b] - 1e-9;
                spans[4 * i + 1] = faces[i].max[b] + 1e-9;
                spans[4 * i + 2] = faces[i].min[1] - 1e-9;
                spans[4 * i + 3] = faces[i].max[1] + 1e-9;
            }
            return new Across(faces, spans);
        }
    }

    private static final int[] FACES = {2, 5, 4, 3};

    static Plan build(EquipmentShape shape, Mesh mesh, ProcessUnit unit, EquipmentServices.Plan services) {
        var signs = signs(shape);
        if (signs.isEmpty() || unit == null) return Plan.EMPTY;
        return new Builder(shape, mesh, unit, services, signs).build();
    }

    private static final class Builder {
        final EquipmentShape shape;
        final ProcessUnit unit;
        final Transform transform;
        final Set<Sign> signs;
        final List<Face> faces = new ArrayList<>();
        /** The faces' boxes, set with the last face. */
        final BoxIndex boxes;
        /** The faces a line along each axis can cross, set at its first search ({@link #outermost}; none along y). */
        final Across[] across = new Across[3];
        final List<double[]> keepOut = new ArrayList<>();
        final double[] frame;
        final double ground;
        final List<Double> decks = new ArrayList<>();
        final Mesh out;
        final List<Plate> plates = new ArrayList<>();
        /** Boxes already taken by plates and their posts, in the frame. */
        final List<double[]> taken = new ArrayList<>();

        Builder(EquipmentShape shape, Mesh mesh, ProcessUnit unit, EquipmentServices.Plan services, Set<Sign> signs) {
            this.shape = shape;
            this.unit = unit;
            this.signs = signs;
            transform = shape.transform();
            frame = unit.box();
            ground = frame[1];
            for (var f : mesh.facets()) {
                var pts = new double[f.positions().size()][];
                for (int i = 0; i < pts.length; i++) pts[i] = transform.local(f.positions().get(i));
                var n = transform.local(plus(f.normal(), transform.offset()));
                double len = Math.sqrt(dot(n, n));
                if (len < 1e-12) continue;
                n = scale(n, 1 / len);
                double[] min = pts[0].clone(), max = pts[0].clone();
                for (var p : pts)
                    for (int a = 0; a < 3; a++) {
                        min[a] = Math.min(min[a], p[a]);
                        max[a] = Math.max(max[a], p[a]);
                    }
                faces.add(new Face(pts, n, dot(n, pts[0]), min, max));
            }
            boxes = new BoxIndex(faces.stream().map(f -> new double[] {f.min[0], f.min[1], f.min[2], f.max[0], f.max[1], f.max[2]}).toList());
            for (var nozzle : shape.nozzles()) {
                // Its neck and flange at a pipe's largest outside (no bore search: that reads this geometry).
                double od = PipeSizes.MAX_OUTSIDE, r = PipeSizes.flange(od) / 2 + .01;
                double[] na = shape.transform().point(nozzle.base()), nb = shape.transform().point(nozzle.face());
                var neck = new double[6];
                for (int i = 0; i < 3; i++) {
                    boolean along = Math.abs(na[i] - nb[i]) > 1e-9;
                    neck[i] = Math.min(na[i], nb[i]) - (along ? 0 : r);
                    neck[i + 3] = Math.max(na[i], nb[i]) + (along ? 0 : r);
                }
                keepOut.add(local(neck));
                // The pipe block beyond the nozzle's face, where a line connects.
                var face = shape.transform().point(nozzle.face());
                var dir = shape.transform().direction(nozzle.direction());
                var cell = new double[6];
                for (int a = 0; a < 3; a++) {
                    cell[a] = Math.floor(face[a] + .5 * dir[a]);
                    cell[a + 3] = cell[a] + 1;
                }
                keepOut.add(local(cell));
            }
            // The shaft block beyond each coupling's face, where a drive shaft joins (ShapeRasterizer.shafts): its cell, as a nozzle's pipe block.
            for (var end : unit.shaftEnds()) {
                var v = new double[3];
                v[end.axis()] = end.sign();
                var face = transform.point(end.face());
                var dir = transform.direction(v);
                var cell = new double[6];
                for (int a = 0; a < 3; a++) {
                    cell[a] = Math.floor(face[a] + .5 * dir[a]);
                    cell[a + 3] = cell[a] + 1;
                }
                keepOut.add(local(cell));
            }
            var sockets = new ArrayList<SocketGeometry.Socket>();
            if (services.data() != null) sockets.add(services.data());
            if (services.power() != null) sockets.add(services.power());
            for (var s : sockets) {
                var n = LineGeometry.step(s.face());
                double[] p = {s.x(), s.y(), s.z()}, q = plus(p, scale(n, SOCKET_ROOM));
                // The data cable of a shaft train runs on beside the shaft: its cells from the gland to the coupling's end stay free.
                if (s == services.data() && EquipmentServices.rotating(shape.kind())) {
                    double[] way = {Math.floor(p[0]), Math.floor(p[1]), p[2], Math.floor(p[0]) + 1, Math.floor(p[1]) + 1, p[2]};
                    if (n[2] == 0) {
                        way[0] = way[3] = p[0];
                        way[2] = Math.floor(p[2]);
                        way[5] = way[2] + 1;
                    }
                    int along = n[2] == 0 ? 0 : 2;
                    way[n[along] > 0 ? along + 3 : along] = n[along] > 0 ? along == 0 ? shape.sizeX() : shape.sizeZ() : 0;
                    keepOut.add(local(way));
                }
                var box = new double[6];
                for (int a = 0; a < 3; a++) {
                    box[a] = Math.min(p[a], q[a]) - (Math.abs(n[a]) > .5 ? 0 : SOCKET_HALF);
                    box[a + 3] = Math.max(p[a], q[a]) + (Math.abs(n[a]) > .5 ? 0 : SOCKET_HALF);
                }
                keepOut.add(local(box));
            }
            // The service case and the swing of its lid.
            for (var enclosure : services.enclosures()) {
                var n = LineGeometry.step(enclosure.face());
                double[] p = enclosure.low(), q = enclosure.high();
                var box = new double[6];
                for (int i = 0; i < 3; i++) {
                    box[i] = Math.min(p[i], q[i]) - .02 + Math.min(0, n[i] * LID_ROOM);
                    box[i + 3] = Math.max(p[i], q[i]) + .02 + Math.max(0, n[i] * LID_ROOM);
                }
                keepOut.add(local(box));
            }
            // The parts the design keeps clear of plates (a burner's air inlet and fan motor), in the frame already.
            for (var o : unit.signClear) keepOut.add(o.clone());
            for (var d : unit.decks()) decks.add(d.level() + Access.DECK);
            out = new Mesh(mesh.detail());
            out.transform(transform);
        }

        /** A box in the shape's box coordinates, in the frame. */
        double[] local(double[] box) {
            var a = transform.local(new double[] {box[0], box[1], box[2]});
            var b = transform.local(new double[] {box[3], box[4], box[5]});
            return new double[] {
                Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.min(a[2], b[2]),
                Math.max(a[0], b[0]), Math.max(a[1], b[1]), Math.max(a[2], b[2])
            };
        }

        Plan build() {
            var hazards = new ArrayList<>(unit.hazards);
            // The whole unit where its design names no part: a storage vessel's roof and a tower's fan deck are out of reach,
            // signed at their stairs and ladders.
            var kind = shape.kind();
            boolean high = kind == EquipmentShape.Kind.TANK || kind == EquipmentShape.Kind.SPHERE || kind == EquipmentShape.Kind.INDUCED_DRAFT_COOLING_TOWER;
            // An electric still's electricity sign on its terminal box (its service housing).
            if (hazards.isEmpty() && EquipmentServices.electricStill(shape) && unit.serviceHousing != null)
                hazards.add(new Hazard(Arrays.copyOfRange(unit.serviceHousing, 0, 3), Arrays.copyOfRange(unit.serviceHousing, 3, 6), Set.of(), true));
            // A small motor's sign on its terminal box, at the box's own height (owner, 2026-12-01: the label on the machine itself).
            if (smallMotor(shape) && unit.terminalBox != null && !unit.shaftEnds().isEmpty()) {
                double r = ProcessUnit.motorDiameter(shape.duty().power()) / 2, shaft = unit.shaftEnds().getFirst().face()[1];
                var c = unit.terminalBox;
                hazards.clear();
                hazards.add(new Hazard(new double[] {c[0] - .35 * r, shaft + r - .02, c[2] - .275 * r},
                        new double[] {c[0] + .35 * r, shaft + 1.45 * r, c[2] + .275 * r}, Set.of(), true, true));
            }
            if (hazards.isEmpty()) hazards.add(new Hazard(Arrays.copyOfRange(frame, 0, 3), Arrays.copyOfRange(frame, 3, 6), Set.of(), !high));
            for (var h : hazards) {
                var carried = EnumSet.noneOf(Sign.class);
                carried.addAll(h.signs().isEmpty() ? signs : h.signs());
                carried.retainAll(signs);
                if (carried.isEmpty()) continue;
                var list = List.copyOf(carried);
                if (!h.reached()) approach(h, list);
                // A part whose faces hold no plate in reach: the unit round it carries its signs.
                else if (!onPart(h, list))
                    onPart(new Hazard(Arrays.copyOfRange(frame, 0, 3), Arrays.copyOfRange(frame, 3, 6), Set.of(), true), list);
            }
            return new Plan(plates, out.facets().stream().map(Mesh::whole).toList());
        }

        // ---- Rule 1: on the part that carries the hazard ----------------------------------------------------------

        /**
         * One place from the ground and one from the lowest deck that reaches the part (a heater's casing beside its peep
         * doors, read from its first platform); whether any was placed.
         */
        boolean onPart(Hazard h, List<Sign> list) {
            boolean placed = h.low()[1] - PLATE / 2 <= ground + HIGH && onPart(h, list, ground);
            for (double s : decks.stream().sorted().distinct().filter(d -> d > ground + 1e-6).toList()) {
                if (h.low()[1] - PLATE / 2 > s + HIGH || h.high()[1] < s - 1e-6) continue;
                if (onPart(h, list, s)) return true;
            }
            return placed;
        }

        boolean onPart(Hazard h, List<Sign> list, double s) {
            double width = width(list.size());
            double lo = Math.max(s + LOW, h.low()[1] + PLATE / 2), hi = Math.min(s + HIGH, h.high()[1] - PLATE / 2);
            // A low part's own plate at its own height, its centre on the part (a terminal box smaller than the plate).
            if (h.own() && hi < lo) {
                double top = Math.min(s + HIGH, frame[4] - PLATE / 2 - .01);
                lo = Math.max(s + OWN, h.low()[1] + PLATE / 2);
                hi = Math.min(top, h.high()[1] - PLATE / 2);
                if (hi < lo) lo = hi = Math.min(top, Math.max(s + OWN, (h.low()[1] + h.high()[1]) / 2));
            }
            if (hi >= lo) {
                var heights = band(lo, hi, s + PREFERRED);
                for (int face : FACES) {
                    if (shaftFace(face)) continue;
                    int a = LineGeometry.axis(face), b = a == 0 ? 2 : 0;
                    double sign = (face & 1) == 1 ? 1 : -1;
                    for (double u : spread(h.low()[b] + width / 2, h.high()[b] - width / 2, (h.low()[b] + h.high()[b]) / 2))
                        for (double y : heights) if (mounted(h, list, face, a, b, sign, u, y, s)) return true;
                }
            }
            // The part's face holds no plate in the band from this surface (a low part): a post in front of it.
            for (int face : FACES) {
                if (shaftFace(face)) continue;
                int a = LineGeometry.axis(face), b = a == 0 ? 2 : 0;
                double sign = (face & 1) == 1 ? 1 : -1;
                // A terminal box's post stands beside it: in front it would bar the door and hide the nameplate.
                if (h.own()) for (double u : new double[] {h.high()[b] + BESIDE + width / 2, h.low()[b] - BESIDE - width / 2})
                    if (post(list, face, a, b, sign, u, s, (sign > 0 ? h.high()[a] : h.low()[a]) - sign * POST, h.high()[1])) return true;
                for (double u : spread(h.low()[b] + width / 2, h.high()[b] - width / 2, (h.low()[b] + h.high()[b]) / 2))
                    if (post(h, list, face, a, b, sign, u, s)) return true;
            }
            return false;
        }

        /** Whether a plate looking out of {@code face} would look along a shaft end, at the machine its shaft joins. */
        boolean shaftFace(int face) {
            for (var end : unit.shaftEnds()) {
                var d = new double[3];
                d[end.axis()] = end.sign();
                if (snapAll(d) == face) return true;
            }
            return false;
        }

        /** Half the section of the brackets {@link #mounted} tries, m. */
        private double bracketWidth, bracketHeight;

        /** Plates on brackets off the part's face at height y, read from surface s. */
        boolean mounted(Hazard h, List<Sign> list, int face, int a, int b, double sign, double u, double y, double s) {
            double width = width(list.size());
            double[] hits = new double[list.size()];
            double back = Double.NEGATIVE_INFINITY;
            // A small terminal box carries a bracket no wider than itself.
            bracketWidth = h.own() ? Math.min(BRACKET_HALF_WIDTH, .3 * (h.high()[b] - h.low()[b])) : BRACKET_HALF_WIDTH;
            bracketHeight = h.own() ? Math.min(BRACKET_HALF_HEIGHT, .3 * (h.high()[1] - h.low()[1])) : BRACKET_HALF_HEIGHT;
            for (int i = 0; i < list.size(); i++) {
                double c = u - width / 2 + PLATE / 2 + i * (PLATE + BETWEEN);
                Double hit = outermost(a, b, sign, c, y);
                if (hit == null || !within(hit, h.low()[a] - .05, h.high()[a] + .05)) return false;
                // The bracket's whole end meets the part, and it runs in to the deepest of its corners.
                double seat = hit * sign;
                for (double dc : new double[] {-bracketWidth, bracketWidth})
                    for (double dy : new double[] {-bracketHeight, bracketHeight}) {
                        Double corner = outermost(a, b, sign, c + dc, y + dy);
                        if (corner == null || (hit - corner) * sign > SEAT) return false;
                        seat = Math.min(seat, corner * sign);
                    }
                hits[i] = sign * seat;
                back = Math.max(back, hit * sign);
            }
            // The corners only bring the plates further out: the search ends at the first that puts one past its bracket.
            if (!bracketed(back, hits, sign)) return false;
            for (int i = 0; i < list.size(); i++) {
                double c = u - width / 2 + PLATE / 2 + i * (PLATE + BETWEEN);
                for (double dc : new double[] {-PLATE / 2, PLATE / 2})
                    for (double dy : new double[] {-PLATE / 2, PLATE / 2}) {
                        Double corner = outermost(a, b, sign, c + dc, y + dy);
                        if (corner == null || !(corner * sign > back)) continue;
                        back = corner * sign;
                        if (!bracketed(back, hits, sign)) return false;
                    }
            }
            back = sign * (back + STANDOFF);
            return place(list, face, a, b, sign, u, y, s, back, hits, null);
        }

        /** Whether plates standing off {@code back} (along {@code sign}) reach each of {@code hits} with a bracket. */
        private static boolean bracketed(double back, double[] hits, double sign) {
            for (double hit : hits) if (Math.abs(sign * (back + STANDOFF) - hit) > BRACKET) return false;
            return true;
        }

        /** Plates on a sign post standing on surface s in front of the part's face. */
        boolean post(Hazard h, List<Sign> list, int face, int a, int b, double sign, double u, double s) {
            double probe = Math.clamp((h.low()[1] + h.high()[1]) / 2, s + .05, s + HIGH);
            Double hit = outermost(a, b, sign, u, probe);
            if (hit == null || !within(hit, h.low()[a] - .05, h.high()[a] + .05)) return false;
            return post(list, face, a, b, sign, u, s, hit + sign * .06, h.high()[1]);
        }

        /** A sign post at u, its back at {@code back}, for a part {@code top} high: a low part's plate stands at 1.25 m. */
        boolean post(List<Sign> list, int face, int a, int b, double sign, double u, double s, double back, double top) {
            double y = s + (top < s + LOW ? 1.25 : PREFERRED), postFace = back + sign * POST;
            var post = new double[6];
            post[a] = Math.min(back, postFace);
            post[a + 3] = Math.max(back, postFace);
            post[b] = u - POST / 2;
            post[b + 3] = u + POST / 2;
            post[1] = s;
            post[4] = y + PLATE / 2 - .02;
            if (!free(post)) return false;
            return place(list, face, a, b, sign, u, y, s, postFace, null, post);
        }

        // ---- Rule 2: at the approach -----------------------------------------------------------------------------

        void approach(Hazard h, List<Sign> list) {
            // The foot of each climb from the ground, and the deck at the top of the climbs that reach the part.
            double top = Double.NEGATIVE_INFINITY;
            for (var c : unit.ladders()) {
                double deck = c.rungTop() < c.top() ? c.top() - Access.LANDING : c.top();
                if (c.base() <= ground + .3) ladderFoot(c, list);
                if (deck <= h.high()[1] + .1) top = Math.max(top, deck);
            }
            for (var f : unit.stairs()) {
                if (f.base() <= ground + .3) stairFoot(f, list);
                if (f.top() <= h.high()[1] + .1) top = Math.max(top, f.top());
            }
            for (var w : unit.woundStairs()) {
                var n = w.nodes();
                if (n[0][1] <= ground + .3) woundFoot(w, list);
                if (n[n.length - 1][1] <= h.high()[1] + .1) top = Math.max(top, n[n.length - 1][1]);
            }
            if (top > ground + 1) {
                for (var c : unit.ladders()) {
                    double deck = c.rungTop() < c.top() ? c.top() - Access.LANDING : c.top();
                    if (Math.abs(deck - top) < 1e-6) gate(new double[] {c.x(), deck, c.z()}, new double[] {c.outX(), 0, c.outZ()}, list);
                }
                for (var f : unit.stairs())
                    if (Math.abs(f.top() - top) < 1e-6) gate(f.at(f.length(), 0, f.top()), f.at(-1, 0, 0), f.at(0, 0, 0), list);
                for (var w : unit.woundStairs()) {
                    var n = w.nodes();
                    var last = n[n.length - 1];
                    if (Math.abs(last[1] - top) < 1e-6) {
                        var prev = n[n.length - 2];
                        gate(last, sub(new double[] {prev[0], last[1], prev[2]}, last), list);
                    }
                }
            }
        }

        void gate(double[] at, double[] towardFrom, double[] from, List<Sign> list) {
            gate(at, sub(towardFrom, from), list);
        }

        /** Beside the landing at {@code at} on its deck: a post plate read from the deck, the climb behind it along {@code back}. */
        void gate(double[] at, double[] back, List<Sign> list) {
            double s = at[1];
            double width = width(list.size());
            var dir = horizontal(back);
            var across = new double[] {-dir[2], 0, dir[0]};
            for (double o : new double[] {-.7, -1.1, -.4, -1.5, 0, .4, .7})
                for (double off : new double[] {.6 + width / 2, -.6 - width / 2, 1 + width / 2, -1 - width / 2, 1.5 + width / 2, -1.5 - width / 2, 0})
                    for (int face : FACES) {
                        var foot = plus(plus(at, scale(dir, o)), scale(across, off));
                        double walk = walking(foot[0], foot[2], s);
                        if (Double.isNaN(walk)) continue;
                        foot[1] = walk;
                        if (!standing(foot, walk)) continue;
                        if (postAt(list, face, foot, walk)) return;
                    }
        }

        /** The top of the deck under (x, z) 0.25 m over to 0.4 m under {@code near}, or NaN where there is none. */
        double walking(double x, double z, double near) {
            for (double y = near + .25; y >= near - .4; y -= .02)
                if (unit.inside(new double[] {x, y, z})) {
                    double lo = y, hi = y + .02;
                    for (int i = 0; i < 24; i++) {
                        double m = (lo + hi) / 2;
                        if (unit.inside(new double[] {x, m, z})) lo = m;
                        else hi = m;
                    }
                    return hi;
                }
            return Double.NaN;
        }

        void ladderFoot(Access.Climb c, List<Sign> list) {
            double width = width(list.size());
            var out = horizontal(new double[] {c.outX(), 0, c.outZ()});
            int face = snap(out);
            int a = LineGeometry.axis(face), b = a == 0 ? 2 : 0;
            double sign = (face & 1) == 1 ? 1 : -1;
            double y = c.base() + PREFERRED;
            double plane = (a == 0 ? c.x() : c.z()) + sign * .04;
            double centre = b == 0 ? c.x() : c.z();
            for (int side : new int[] {1, -1}) {
                double u = centre + side * (Access.LADDER_HALF + .04 + width / 2);
                // A flat bar from the ladder's stile, behind the plates to the last one's middle.
                double far = u + side * (width - PLATE) / 2;
                var bar = new double[6];
                bar[a] = Math.min(plane, plane + sign * .02);
                bar[a + 3] = Math.max(plane, plane + sign * .02);
                bar[b] = Math.min(centre + side * Access.LADDER_HALF, far);
                bar[b + 3] = Math.max(centre + side * Access.LADDER_HALF, far);
                bar[1] = y - .02;
                bar[4] = y + .02;
                if (place(list, face, a, b, sign, u, y, c.base(), plane + sign * .02, null, bar)) return;
            }
        }

        void stairFoot(ProcessUnit.Stair f, List<Sign> list) {
            double width = width(list.size());
            for (double off : new double[] {f.width() / 2 + .15 + width / 2, -f.width() / 2 - .15 - width / 2})
                for (double s0 : new double[] {-.3, .3, -.8}) {
                    var foot = f.at(s0, off, f.base());
                    var towards = sub(f.at(-1, off, f.base()), foot);
                    int face = snap(horizontal(towards));
                    if (postAt(list, face, foot, f.base())) return;
                }
        }

        void woundFoot(Access.WoundStair w, List<Sign> list) {
            var n = w.nodes();
            double width = width(list.size());
            var t = horizontal(sub(n[1], n[0]));
            var across = new double[] {-t[2], 0, t[0]};
            for (double o : new double[] {.4, .9, 1.5})
                for (double off : new double[] {w.width() / 2 + .2 + width / 2, -w.width() / 2 - .2 - width / 2})
                    for (int face : new int[] {snap(scale(t, -1)), snap(across), snap(scale(across, -1))}) {
                        var foot = plus(sub(n[0], scale(t, o)), scale(across, off));
                        foot[1] = n[0][1];
                        if (postAt(list, face, foot, n[0][1])) return;
                    }
        }

        /** Plates on a sign post at {@code foot} on surface s, looking out of {@code face}. */
        boolean postAt(List<Sign> list, int face, double[] foot, double s) {
            int a = LineGeometry.axis(face), b = a == 0 ? 2 : 0;
            double sign = (face & 1) == 1 ? 1 : -1;
            // Under the frame's top: a tank's roof platform stands 2 m under it.
            double y = Math.min(s + PREFERRED, frame[4] - PLATE / 2 - .02);
            if (y < s + LOW) return false;
            var post = new double[6];
            post[a] = foot[a] - POST / 2;
            post[a + 3] = foot[a] + POST / 2;
            post[b] = foot[b] - POST / 2;
            post[b + 3] = foot[b] + POST / 2;
            post[1] = s;
            post[4] = y + PLATE / 2 - .02;
            if (!free(post) || s > ground + 1e-6 && !seated(foot, s)) return false;
            return place(list, face, a, b, sign, foot[b], y, s, foot[a] + sign * POST / 2, null, post);
        }

        /** Whether a post's base plate at {@code foot} lies whole on a deck at height s: a safety net's bars hold none. */
        boolean seated(double[] foot, double s) {
            for (int sx = -1; sx <= 1; sx += 2)
                for (int sz = -1; sz <= 1; sz += 2) {
                    double[] p = {foot[0] + sx * (POST / 2 + FOOT), s, foot[2] + sz * (POST / 2 + FOOT)};
                    boolean met = false;
                    for (var f : faces) {
                        if (f.normal[1] < .99 || Math.abs(f.min[1] - s) > .03 || p[0] < f.min[0] || p[0] > f.max[0] || p[2] < f.min[2] || p[2] > f.max[2]) continue;
                        if (met = inPolygon(f, new double[] {p[0], f.min[1], p[2]})) break;
                    }
                    if (!met) return false;
                }
            return true;
        }

        // ---- Checks and drawing ----------------------------------------------------------------------------------

        /**
         * Places the plates whose back stands at {@code back} on axis a, centred at (u, y), if they are inside the frame,
         * clear of the parts, the sockets' room and the nozzles' pipe blocks, and read from surface s; draws them and
         * their brackets (one to each hit) or their {@code mount} (a post, a bar).
         */
        boolean place(List<Sign> list, int face, int a, int b, double sign, double u, double y, double s, double back,
                      double[] hits, double[] mount) {
            double width = width(list.size());
            var all = new double[6];
            all[a] = Math.min(back, back + sign * THICK);
            all[a + 3] = Math.max(back, back + sign * THICK);
            all[b] = u - width / 2;
            all[b + 3] = u + width / 2;
            all[1] = y - PLATE / 2;
            all[4] = y + PLATE / 2;
            if (!inFrame(all) || (mount != null && !inFrame(mount))) return false;
            if (!free(all)) return false;
            for (var k : keepOut) if (overlaps(all, k) || mount != null && overlaps(mount, k)) return false;
            for (var t : taken) if (overlaps(all, t)) return false;
            var normal = LineGeometry.step(face);
            var centre = new double[3];
            centre[a] = back + sign * THICK;
            centre[b] = u;
            centre[1] = y;
            var eye = eye(centre, normal, s);
            if (eye == null) return false;
            for (int i = 0; i < list.size(); i++) {
                double c = u - width / 2 + PLATE / 2 + i * (PLATE + BETWEEN);
                var lo = all.clone();
                lo[b] = c - PLATE / 2;
                lo[b + 3] = c + PLATE / 2;
                out.box(new double[] {lo[0], lo[1], lo[2]}, new double[] {lo[3], lo[4], lo[5]}, ALL_FACES, Material.STEELWORK,
                        2 * a + ((face & 1)), list.get(i).material);
                if (hits != null) {
                    var bracket = new double[6];
                    bracket[a] = Math.min(hits[i], back);
                    bracket[a + 3] = Math.max(hits[i], back);
                    bracket[b] = c - bracketWidth;
                    bracket[b + 3] = c + bracketWidth;
                    bracket[1] = y - bracketHeight;
                    bracket[4] = y + bracketHeight;
                    if (bracket[a + 3] - bracket[a] > 1e-4)
                        out.box(new double[] {bracket[0], bracket[1], bracket[2]}, new double[] {bracket[3], bracket[4], bracket[5]},
                                ALL_FACES & ~(1 << (2 * a + ((face & 1) ^ 1))), Material.STEELWORK);
                }
                var pc = centre.clone();
                pc[b] = c;
                var boxLo = transform.point(new double[] {lo[0], lo[1], lo[2]});
                var boxHi = transform.point(new double[] {lo[3], lo[4], lo[5]});
                plates.add(new Plate(list.get(i), transform.point(pc), EquipmentServices.face(transform.direction(normal)),
                        transform.point(new double[] {0, s, 0})[1],
                        min(boxLo, boxHi), max(boxLo, boxHi), transform.point(eye)));
            }
            if (mount != null) {
                out.box(new double[] {mount[0], mount[1], mount[2]}, new double[] {mount[3], mount[4], mount[5]}, ALL_FACES, Material.STEELWORK);
                // A post's base plate on the surface it stands on.
                double[] foot = {mount[0] - FOOT, mount[1], mount[2] - FOOT, mount[3] + FOOT, mount[1] + FOOT_THICK, mount[5] + FOOT};
                if (Math.abs(mount[1] - s) < 1e-9) {
                    if (inFrame(foot)) out.box(new double[] {foot[0], foot[1], foot[2]}, new double[] {foot[3], foot[4], foot[5]}, ALL_FACES, Material.STEELWORK);
                    // Plates side by side hang on a flat bar across the post.
                    if (list.size() > 1) {
                        double[] lo = new double[3], hi = new double[3];
                        lo[a] = Math.min(back, back - sign * .02);
                        hi[a] = Math.max(back, back - sign * .02);
                        lo[b] = u - (width - PLATE) / 2;
                        hi[b] = u + (width - PLATE) / 2;
                        lo[1] = y - .02;
                        hi[1] = y + .02;
                        out.box(lo, hi, ALL_FACES, Material.STEELWORK);
                    }
                }
            }
            taken.add(all);
            if (mount != null) taken.add(mount);
            return true;
        }

        /** An eye {@link #EYE} over surface s in front of the plate, standing there and seeing its centre, or null. */
        double[] eye(double[] centre, double[] normal, double s) {
            for (double d : new double[] {1, .7, 1.5, 2, 3}) {
                var e = plus(centre, scale(normal, d));
                e[1] = s + EYE;
                if (distance(e, centre) > REACH) continue;
                var foot = e.clone();
                foot[1] = s;
                if (!standing(foot, s)) continue;
                if (clear(e, plus(centre, scale(normal, .01)))) return e;
            }
            return null;
        }

        /** Whether a player stands at {@code foot} on surface s: on the ground or on a solid deck, the body's room free. */
        boolean standing(double[] foot, double s) {
            if (s > ground + 1e-6 && !unit.inside(new double[] {foot[0], s - .03, foot[2]})) return false;
            for (double dy : new double[] {.1, .9, 1.7})
                if (unit.inside(new double[] {foot[0], s + dy, foot[2]})) return false;
            return true;
        }

        boolean inFrame(double[] box) {
            for (int a = 0; a < 3; a++) if (box[a] < frame[a] - 1e-6 || box[a + 3] > frame[a + 3] + 1e-6) return false;
            return true;
        }

        /** Whether no facet crosses the box. */
        boolean free(double[] box) {
            boxes.find(new double[] {box[0], box[1], box[2]}, new double[] {box[3], box[4], box[5]}, 0);
            for (int i = 0; i < boxes.count; i++) {
                var f = faces.get(boxes.found[i]);
                boolean apart = false;
                for (int a = 0; a < 3 && !apart; a++) apart = f.max[a] <= box[a] + 1e-6 || f.min[a] >= box[a + 3] - 1e-6;
                if (apart) continue;
                // The plane against the box's corners.
                double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY;
                for (int k = 0; k < 8; k++) {
                    double d = f.normal[0] * box[(k & 1) * 3] + f.normal[1] * box[1 + (k >> 1 & 1) * 3] + f.normal[2] * box[2 + (k >> 2 & 1) * 3] - f.offset;
                    lo = Math.min(lo, d);
                    hi = Math.max(hi, d);
                }
                if (lo < -1e-6 && hi > 1e-6) return false;
            }
            return true;
        }

        /** Whether the segment from p to q meets no facet. */
        boolean clear(double[] p, double[] q) {
            boxes.find(min(p, q), max(p, q), 1e-8);
            var near = new ArrayList<Face>(boxes.count);
            for (int i = 0; i < boxes.count; i++) near.add(faces.get(boxes.found[i]));
            return clearOf(near, p, q);
        }

        /** The outermost facet crossing the line along axis a (sign outward) at (b = u, y = y), or null. */
        Double outermost(int a, int b, double sign, double u, double y) {
            Double best = null;
            if (across[a] == null) across[a] = Across.of(faces, a, b);
            var spans = across[a].spans();
            for (int i = 0, k = 0; k < spans.length; i++, k += 4) {
                if (u < spans[k] || u > spans[k + 1] || y < spans[k + 2] || y > spans[k + 3]) continue;
                var f = across[a].faces()[i];
                double at = (f.offset - f.normal[b] * u - f.normal[1] * y) / f.normal[a];
                var p = new double[3];
                p[a] = at;
                p[b] = u;
                p[1] = y;
                if (!inPolygon(f, p)) continue;
                if (best == null || at * sign > best * sign) best = at;
            }
            return best;
        }
    }

    private static boolean clearOf(List<Face> faces, double[] p, double[] q) {
        var lo = min(p, q);
        var hi = max(p, q);
        for (var f : faces) {
            boolean apart = false;
            for (int a = 0; a < 3 && !apart; a++) apart = f.max[a] < lo[a] - 1e-9 || f.min[a] > hi[a] + 1e-9;
            if (apart) continue;
            double dp = dot(f.normal, p) - f.offset, dq = dot(f.normal, q) - f.offset;
            if (dp > 1e-9 == dq > 1e-9 && dp < -1e-9 == dq < -1e-9) continue;
            if (Math.abs(dp - dq) < 1e-12) continue;
            double t = dp / (dp - dq);
            if (inPolygon(f, plus(p, scale(sub(q, p), t)))) return false;
        }
        return true;
    }

    /** Whether the segment from p to q meets none of the {@code polygons} (the gates' sight check on a shape's drawn body). */
    static boolean clear(List<Polygon> polygons, double[] p, double[] q) {
        var faces = new ArrayList<Face>();
        for (var polygon : polygons) {
            var v = polygon.positions();
            int k = v.length / 3;
            if (k < 3) continue;
            var pts = new double[k][];
            for (int i = 0; i < k; i++) pts[i] = new double[] {v[3 * i], v[3 * i + 1], v[3 * i + 2]};
            double[] min = pts[0].clone(), max = pts[0].clone(), n = new double[3];
            for (int i = 0; i < k; i++) {
                var x = pts[i];
                var y = pts[(i + 1) % k];
                n[0] += (x[1] - y[1]) * (x[2] + y[2]);
                n[1] += (x[2] - y[2]) * (x[0] + y[0]);
                n[2] += (x[0] - y[0]) * (x[1] + y[1]);
                for (int a = 0; a < 3; a++) {
                    min[a] = Math.min(min[a], x[a]);
                    max[a] = Math.max(max[a], x[a]);
                }
            }
            double len = Math.sqrt(dot(n, n));
            if (len < 1e-12) continue;
            n = scale(n, 1 / len);
            faces.add(new Face(pts, n, dot(n, pts[0]), min, max));
        }
        return clearOf(faces, p, q);
    }

    private static boolean inPolygon(Face f, double[] p) {
        var pts = f.points;
        for (int i = 0; i < pts.length; i++) {
            double[] from = pts[i], to = pts[i + 1 == pts.length ? 0 : i + 1], n = f.normal;
            double ex = to[0] - from[0], ey = to[1] - from[1], ez = to[2] - from[2], x = p[0] - from[0], y = p[1] - from[1], z = p[2] - from[2];
            if ((ey * z - ez * y) * n[0] + (ez * x - ex * z) * n[1] + (ex * y - ey * x) * n[2] < -1e-7) return false;
        }
        return true;
    }

    private static double width(int count) {
        return count * PLATE + (count - 1) * BETWEEN;
    }

    private static boolean within(double v, double lo, double hi) {
        return v >= Math.min(lo, hi) && v <= Math.max(lo, hi);
    }

    /** Heights from lo to hi, the preferred one first, then outward in 5 cm steps. */
    private static List<Double> band(double lo, double hi, double preferred) {
        var out = new ArrayList<Double>();
        double start = Math.clamp(preferred, lo, hi);
        out.add(start);
        for (double d = .05; d <= hi - lo + 1e-9; d += .05) {
            if (start - d >= lo - 1e-9) out.add(start - d);
            if (start + d <= hi + 1e-9) out.add(start + d);
        }
        return out;
    }

    /** Places along a face from lo to hi: its middle first, then outward in 0.35 m steps. */
    private static List<Double> spread(double lo, double hi, double middle) {
        var out = new ArrayList<Double>();
        if (hi < lo) return List.of((lo + hi) / 2);
        double m = Math.clamp(middle, lo, hi);
        out.add(m);
        for (double d = .35; d <= hi - lo + 1e-9; d += .35) {
            if (m - d >= lo - 1e-9) out.add(m - d);
            if (m + d <= hi + 1e-9) out.add(m + d);
        }
        return out;
    }

    private static int snapAll(double[] d) {
        return Math.abs(d[1]) > .5 ? (d[1] > 0 ? 1 : 0) : snap(d);
    }

    private static int snap(double[] d) {
        return Math.abs(d[0]) >= Math.abs(d[2]) ? (d[0] > 0 ? 5 : 4) : (d[2] > 0 ? 3 : 2);
    }

    private static double[] horizontal(double[] d) {
        double l = Math.sqrt(d[0] * d[0] + d[2] * d[2]);
        return l < 1e-12 ? new double[] {0, 0, -1} : new double[] {d[0] / l, 0, d[2] / l};
    }

    private static boolean overlaps(double[] a, double[] b) {
        for (int i = 0; i < 3; i++) if (a[i] >= b[i + 3] - 1e-6 || b[i] >= a[i + 3] - 1e-6) return false;
        return true;
    }

    private static double distance(double[] a, double[] b) {
        var d = sub(a, b);
        return Math.sqrt(dot(d, d));
    }

    private static double[] min(double[] a, double[] b) {
        return new double[] {Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.min(a[2], b[2])};
    }

    private static double[] max(double[] a, double[] b) {
        return new double[] {Math.max(a[0], b[0]), Math.max(a[1], b[1]), Math.max(a[2], b[2])};
    }

    private static double[] scale(double[] v, double k) {
        return new double[] {v[0] * k, v[1] * k, v[2] * k};
    }

    /** The distance along unit {@code dir} from {@code from} to the box, or -1 where the ray misses it. */
    static double slab(double[] from, double[] dir, double[] lo, double[] hi) {
        double t0 = 0, t1 = Double.POSITIVE_INFINITY;
        for (int a = 0; a < 3; a++) {
            if (Math.abs(dir[a]) < 1e-12) {
                if (from[a] < lo[a] || from[a] > hi[a]) return -1;
                continue;
            }
            double ta = (lo[a] - from[a]) / dir[a], tb = (hi[a] - from[a]) / dir[a];
            t0 = Math.max(t0, Math.min(ta, tb));
            t1 = Math.min(t1, Math.max(ta, tb));
        }
        return t0 <= t1 ? t0 : -1;
    }
}
