package com.wormzjl.icheme.science.equipment;

import static com.wormzjl.icheme.science.equipment.Mesh.*;

import com.wormzjl.icheme.science.math.DeterministicMath;

import java.util.*;

/**
 * Equipment-owned service cases. Geometry, sockets and physical solids share this plan.
 *
 * <p>One standard case on every equipment kind with a data or FE socket (K-A; batch 2026-12-01-equipment-visual-refinements,
 * the owner's pick of 2026-12-01): a body {@link #CASE_WIDTH} wide, {@link #CASE_HEIGHT} high and {@link #CASE_DEPTH} deep,
 * its centre {@link #CASE_CENTRE} m over the ground the equipment stands on (y = 0 of its frame; a 1 m machine table's deck
 * where it crosses the case at grade), never scaled by the
 * equipment's size; a lid with four screws and a tag plate, a rain hood; on two channel brackets onto its support, or on its
 * own post from the ground where no support holds it. Seen facing the lid, the data gland is on its left side and the FE
 * gland on its right, both at mid-height, and no part of the equipment stands within {@link #GLAND_ROOM} m in front of
 * either (owner, 2026-12-01: nothing may block a socket a player plugs into). A feed from the case to the machine leaves
 * through its back, or through its top at the back (a desalter's transformers).
 */
public final class EquipmentServices {
    private EquipmentServices() {}

    /** The standard case's body: across its lid, high and deep, m; its centre's height over the ground, m. */
    public static final double CASE_WIDTH = .40, CASE_HEIGHT = .40, CASE_DEPTH = .25, CASE_CENTRE = 1.2;
    /** The room kept free of the equipment in front of each gland, m. */
    public static final double GLAND_ROOM = .3;
    /** A socket's datum out of the case's side, the gland's reach past it and its flange's radius, m ({@link SocketGeometry#polygons}). */
    static final double SOCKET_OUT = .04, GLAND_TIP = .055, GLAND_RADIUS = .11;
    /**
     * A gland's lead ({@link com.wormzjl.icheme.runtime.control.DataPorts}): how many of the structure's own cells it steps
     * through, and how far from the socket its first free cell may be, m. Past either, the cable cell falls back to the
     * structure's own cell and no cable reaches the socket.
     */
    static final int LEAD_STEPS = 8;
    static final double LEAD_REACH = 4;
    /** The gap between the case's back and a flat support, bridged by its brackets' legs, m; the most it stands off a curved one. */
    static final double STANDOFF = .03, MAX_STANDOFF = .3;
    /** The channel brackets: their height centres from the case's centre, their section, their reach past the case's sides, m. */
    static final double BRACKET_AT = .12, BRACKET = .041, BRACKET_OVER = .03;
    /** The post: its 60 mm square's half, its axis behind the case's back; its base plate's half width and thickness, m. */
    static final double POST = .03, POST_BACK = .07, PLATE = .1, PLATE_THICK = .012;
    /** The farthest a case on a machine stands out from its post on the machine's base, on its channel arms, m. */
    static final double MAX_ARM = .6;
    /** The lid: its inset from the body's edges and how far it stands proud; its screws' radius and inset; the tag plate, m. */
    static final double LID_INSET = .025, LID = .012, SCREW = .012, SCREW_INSET = .05, TAG_HALF_WIDTH = .14, TAG_HALF_HEIGHT = .026, TAG_DROP = .075, TAG = .004;
    /** The rain hood: its thickness, its overhang past the front and both sides, its front lip's depth, m. */
    static final double HOOD = .005, HOOD_OVER = .03, HOOD_LIP = .04;
    /** A feed conduit from the case to the machine: its radius and how far it leaves the case's back before it turns, m. */
    static final double FEED = .025, FEED_OUT = .1;
    /** How far a post-mounted case is searched for round its preferred place, and the step, m. */
    static final double SEARCH = 4, SEARCH_STEP = .05;

    /** The case's body box and its lid's face (2 to 5), in the owner's local metres. */
    public record Enclosure(double[] low, double[] high, int face) {
        public Enclosure {
            low = low.clone();
            high = high.clone();
        }

        @Override
        public double[] low() {
            return low.clone();
        }

        @Override
        public double[] high() {
            return high.clone();
        }

        public double[] centre() {
            return new double[] {
                (low[0] + high[0]) / 2, (low[1] + high[1]) / 2, (low[2] + high[2]) / 2
            };
        }

        boolean inside(double[] p) {
            for (int a = 0; a < 3; a++) if (p[a] < low[a] || p[a] > high[a]) return false;
            return true;
        }
    }

    /**
     * Where a case stands: its body's centre, its lid's face (2 to 5), and the point on its support behind it, or null where
     * it stands on its own post.
     */
    record Place(double[] centre, int front, double[] support, boolean mirror, double foot, boolean end, double postBack) {
        Place {
            centre = centre.clone();
            support = support == null ? null : support.clone();
        }

        /** A case with the data gland on the lid's left, its post (where it has one) from the ground. */
        Place(double[] centre, int front, double[] support) {
            this(centre, front, support, false, Double.NaN, false, POST_BACK);
        }

        Place turn(Transform t) {
            return new Place(t.point(centre), face(t.direction(LineGeometry.step(front))), support == null ? null : t.point(support), mirror, foot, end, postBack);
        }

        /**
         * The side of the data gland, seen facing the lid: -1 left (K-A), +1 right where it is mirrored so that it faces a
         * driven machine's coupling ({@link #atShaftEnd}).
         */
        int dataSide() {
            return mirror ? 1 : -1;
        }

        /** The height a post stands on: the ground under the case, or a machine's base ({@link #atShaftEnd}). */
        double bottom() {
            return Double.isNaN(foot) ? centre[1] - CASE_CENTRE : foot;
        }

        /** The lid's outward normal. */
        double[] n() {
            return LineGeometry.step(front);
        }

        /** The viewer's right, seen facing the lid: the FE gland's side. */
        double[] s() {
            var n = n();
            return new double[] {n[2], 0, -n[0]};
        }

        /**
         * The world box of the part of the case from {@code n0} to {@code n1} along the lid's normal, {@code s0} to
         * {@code s1} toward the viewer's right and {@code y0} to {@code y1} up, each from the centre.
         */
        double[] box(double n0, double n1, double s0, double s1, double y0, double y1) {
            var n = n();
            var s = s();
            var out = new double[6];
            for (int a : new int[] {0, 2}) {
                double p = centre[a] + n[a] * n0 + s[a] * s0, q = centre[a] + n[a] * n1 + s[a] * s1;
                out[a] = Math.min(p, q);
                out[a + 3] = Math.max(p, q);
            }
            out[1] = centre[1] + y0;
            out[4] = centre[1] + y1;
            return out;
        }

        /** A point {@code along} the lid's normal, {@code right} toward the viewer's right and {@code up} from the centre. */
        double[] at(double along, double right, double up) {
            var n = n();
            var s = s();
            return new double[] {
                centre[0] + n[0] * along + s[0] * right, centre[1] + up, centre[2] + n[2] * along + s[2] * right
            };
        }
    }

    public static final class Plan {
        private final List<Enclosure> cases;
        private final SocketGeometry.Socket data;
        private final SocketGeometry.Socket power;
        private final List<Polygon> polygons;
        private final double[] entry;
        /** The case's place in the shape's frame, for the low-detail drawing; null without a case. */
        private final Place place;

        private Plan(
                List<Enclosure> cases,
                SocketGeometry.Socket data,
                SocketGeometry.Socket power,
                List<Polygon> polygons,
                double[] entry,
                Place place) {
            this.cases = List.copyOf(cases);
            this.data = data;
            this.power = power;
            this.polygons = List.copyOf(polygons);
            this.entry = entry == null ? null : entry.clone();
            this.place = place;
        }

        /** The standard case's body, one or none. */
        public List<Enclosure> enclosures() {
            return cases;
        }

        public SocketGeometry.Socket data() {
            return data;
        }

        /** The FE socket on the case's right side, or null where the equipment takes no FE. */
        public SocketGeometry.Socket power() {
            return power;
        }

        public List<Polygon> polygons() {
            return polygons;
        }

        public double[] instrumentEntry() {
            return entry == null ? null : entry.clone();
        }

        boolean inside(double[] world) {
            return cases.stream().anyMatch(c -> c.inside(world));
        }

        /** The case's place in the shape's frame (its lid, its mirror, its post's foot); null without a case. */
        Place place() {
            return place;
        }
    }

    /** The faces a case's brackets root on. */
    private static final Set<Material> MOUNT =
            Set.of(
                    Material.SUPPORT,
                    Material.STEELWORK,
                    Material.FAN_GUARD,
                    Material.CONCRETE,
                    Material.CHIMNEY_BRICK,
                    Material.SHELL,
                    Material.HEAD,
                    Material.TOWER_PANEL);

    static Plan build(EquipmentShape shape, Mesh nativeMesh, ProcessUnit unit) {
        return build(shape, nativeMesh, unit, null);
    }

    static Plan build(EquipmentShape shape, Mesh nativeMesh, ProcessUnit unit, Plan physical) {
        if (!serviced(shape, unit)) return empty();
        var north = ServiceSurface.north(shape);
        var toNorth = ServiceSurface.between(shape.transform(), north.transform());
        var fromNorth = ServiceSurface.between(north.transform(), shape.transform());
        var surface =
                new ServiceSurface(
                        ServiceSurface.turn(
                                nativeMesh.facets().stream()
                                        .filter(f -> f.part() < 0)
                                        .map(Mesh::whole)
                                        .toList(),
                                toNorth));
        boolean fe = powered(shape);
        // The low-detail drawing keeps the physical plan's place: its mesh is not the one the search ran on.
        var place =
                physical != null && physical.place != null
                        ? physical.place.turn(toNorth)
                        : place(north, unit, surface, fe);
        var mesh = new Mesh(nativeMesh.detail());
        draw(mesh, surface, place);
        double side = CASE_WIDTH / 2 + SOCKET_OUT;
        var s = place.s();
        int ds = place.dataSide();
        var at = place.at(0, ds * side, 0);
        var data = new SocketGeometry.Socket(at[0], at[1], at[2], face(scale(s, ds)), false);
        SocketGeometry.Socket power = null;
        if (fe) {
            var other = place.at(0, -ds * side, 0);
            power = new SocketGeometry.Socket(other[0], other[1], other[2], face(scale(s, -ds)), false);
        }
        // Motor, generator and desalter feeds are bronze service conduit; the others stay steel pipe.
        var feed = switch (north.kind()) {
            case MOTOR, GENERATOR, DESALTER -> Material.SERVICE_CONDUIT;
            default -> Material.PIPE;
        };
        feeds(mesh, surface, north, unit, place, feed);
        // The instruments' cable enters the case's back low on its data side (the wiring's no-top-entry rule).
        var entry = place.at(-CASE_DEPTH / 2, ds * .09, -CASE_HEIGHT / 2 + .07);
        var body = place.box(-CASE_DEPTH / 2, CASE_DEPTH / 2, -CASE_WIDTH / 2, CASE_WIDTH / 2, -CASE_HEIGHT / 2, CASE_HEIGHT / 2);
        var enclosure = new Enclosure(Arrays.copyOfRange(body, 0, 3), Arrays.copyOfRange(body, 3, 6), place.front());
        return finish(enclosure, data, power, mesh, fromNorth, entry, place);
    }

    /** Whether {@code shape} carries a service case: every kind with a data or FE socket. */
    static boolean serviced(EquipmentShape shape, ProcessUnit unit) {
        return switch (shape.kind()) {
            case DESALTER, DRUM, COLUMN, TANK, SPHERE, STEEL_STACK, BRICK_CHIMNEY, FLARE_STACK, AIR_COOLER, EXCHANGER, KETTLE,
                    COMPRESSOR, VERTICAL_HEATER, CABIN_HEATER, PUMP, CENTRIFUGAL_COMPRESSOR, INDUCED_DRAFT_COOLING_TOWER,
                    NATURAL_DRAFT_COOLING_TOWER, STEAM_TURBINE, FLUID_CONVERTER, GAS_CONVERTER, SHELL_BOILER -> true;
            // Its thermowells, alarms and quench handles (batch 2026-12-23-test-world-hydroprocessing, fault 76).
            case TRICKLE_BED_REACTOR -> true;
            // Its purity, its bed temperature, its alarms and its sequencer's handles (batch 2026-12-25-pressure-swing-adsorption, W3).
            case ADSORBER -> true;
            // The vacuum and plunger pumps' channels (BuiltInInputs, as every mover's) take a data case at their shaft end.
            case LIQUID_RING_PUMP, DRY_SCREW_PUMP, PLUNGER_PUMP -> true;
            case MOTOR, GENERATOR -> unit != null && unit.terminalBox != null;
            // A substation's data and its one power socket (batch 2026-12-01-control-system).
            case SUBSTATION -> true;
            // Only the electric still takes a controller (owner, 2026-11-09).
            case BATCH_STILL -> electricStill(shape);
            default -> false;
        };
    }

    /**
     * Whether {@code shape} takes FE at its case's FE gland: an electric machine; a fired heater's combustion-air fans (batch
     * 2026-11-09-furnace-fuel-power); a fan unit's fans; an electric still (batch 2026-11-09-batch-distiller, W6); a
     * desalter's transformers; a substation's one power socket (owner, 2026-12-02).
     */
    public static boolean powered(EquipmentShape shape) {
        return switch (shape.kind()) {
            case MOTOR, GENERATOR, AIR_COOLER, INDUCED_DRAFT_COOLING_TOWER, VERTICAL_HEATER, CABIN_HEATER, DESALTER, SUBSTATION -> true;
            case BATCH_STILL -> electricStill(shape);
            // An electric shell boiler's elements (steam generation batch, WP4).
            case SHELL_BOILER -> shape.boilerHeater() == EquipmentShape.BoilerHeater.ELECTRIC;
            default -> false;
        };
    }

    /** Whether {@code shape} is a batch still heated electrically: its terminal box takes FE (batch 2026-11-09-batch-distiller, W6). */
    public static boolean electricStill(EquipmentShape shape) {
        return shape.kind() == EquipmentShape.Kind.BATCH_STILL && shape.still().heater() == BatchStillOptions.Heater.ELECTRIC;
    }

    /**
     * The case's place on the north-facing shape: on the kind's support where it holds the standard case clear of the
     * equipment, else on its own post on the ground inside the frame.
     */
    private static Place place(EquipmentShape north, ProcessUnit unit, ServiceSurface surface, boolean fe) {
        var kind = north.kind();
        var fit = new Fit(north, surface, clearances(north, unit), necks(north), fe, 0);
        if (rotating(kind)) {
            var end = atShaftEnd(fit, north, unit, surface);
            if (end != null) return end;
        }
        double size = north.diameter(), y = CASE_CENTRE;
        int front = 5;
        double[] anchor = null, preferred = null;
        // Further places along the equipment, tried in turn before a post: its other supports, a tower's wall further round.
        List<double[]> further = List.of();
        Set<Material> carrier = MOUNT;
        switch (kind) {
            // A desalter on its front saddle (batch 2026-11-16-solute-reaction-system, WP6); a lying drum on its first support.
            case DESALTER -> {
                further = surface.supports(y, true, fit.zones);
                anchor = further.isEmpty() ? null : further.getFirst();
            }
            case DRUM -> {
                if (north.orientation().horizontal()) {
                    further = surface.supports(y, true, fit.zones);
                    anchor = further.isEmpty() ? null : further.getFirst();
                }
                else {
                    double a = north.axis(), z = a + Math.min(Math.max(.6, .16 * size), .6 * size / 2);
                    carrier = north.support() > 0 ? Set.of(Material.SUPPORT) : Set.of(Material.SUPPORT, Material.SHELL, Material.HEAD);
                    var on = carrier;
                    anchor = attempt(() -> mountingPoint(surface, 0, new double[] {0, y, z}, 1, on, a));
                }
            }
            // A pilot reactor hangs in its steel frame: on a column of it. A larger one stands on a skirt, its ladders at the back
            // and the right and its outlet turned by the player: on the skirt's left, else its front, back or right.
            case TRICKLE_BED_REACTOR -> {
                if (TrickleBedReactorDesign.pilot(size)) {
                    further = surface.supports(y, false, fit.zones);
                    anchor = further.isEmpty() ? null : further.getFirst();
                    break;
                }
                var axis = north.transform().point(unit.fluidPoint);
                double off = Math.min(Math.max(.6, .16 * size), .6 * size / 2);
                var skirt = Set.of(Material.SUPPORT);
                for (int f : new int[] {5, 2, 3, 4}) {
                    int along = f < 4 ? 2 : 0;
                    double[] wanted = {axis[0], y, axis[2]};
                    wanted[2 - along] += off;
                    var at = attempt(() -> mountingPoint(surface, along, wanted, (f & 1) == 1 ? 1 : -1, skirt, axis[2 - along]));
                    var on = at == null ? null : fit.onSupport(at, f, skirt);
                    if (on != null) return on;
                }
            }
            // An adsorber set on the skirt of its first bed: at its sides over the lower lines, else at its front, where the first top line's tee stands.
            case ADSORBER -> {
                var axis = north.transform().point(unit.fluidPoint);
                var skirt = Set.of(Material.SUPPORT);
                for (int f : new int[] {5, 4, 2}) {
                    int along = f < 4 ? 2 : 0;
                    double[] wanted = {axis[0], y, axis[2]};
                    var at = attempt(() -> mountingPoint(surface, along, wanted, (f & 1) == 1 ? 1 : -1, skirt, axis[2 - along]));
                    var on = at == null ? null : fit.onSupport(at, f, skirt);
                    if (on != null) return on;
                }
            }
            case COLUMN -> {
                double a = north.axis(), z = a + Math.min(Math.max(.6, .16 * size), .6 * size / 2);
                carrier = Set.of(Material.SUPPORT);
                anchor = attempt(() -> mountingPoint(surface, 0, new double[] {0, y, z}, 1, Set.of(Material.SUPPORT), a));
            }
            case TANK -> {
                double x = FloatingRoofParts.Plan.of(size, (int) north.tangentLength()).a() + Math.min(1.7, .65 * size / 2);
                front = 2;
                carrier = Set.of(Material.SHELL);
                anchor = attempt(() -> surface.ray(2, north.transform().point(new double[] {x, y, 0}), -1, Set.of(Material.SHELL)));
            }
            case SPHERE -> {
                var plan = SphereDesign.Plan.of(size, north.support());
                var foot = north.transform().point(plan.at(plan.legs(), plan.leg(0), 0));
                front = 2;
                carrier = Set.of(Material.SUPPORT);
                anchor = attempt(() -> surface.ray(2, new double[] {foot[0], y, foot[2]}, -1, Set.of(Material.SUPPORT)));
            }
            case STEEL_STACK, BRICK_CHIMNEY, FLARE_STACK -> {
                // On the foot's side: a steel stack's and a flare's plinth, a brick chimney's shell.
                var body = Set.of(kind == EquipmentShape.Kind.BRICK_CHIMNEY ? Material.CHIMNEY_BRICK : Material.SUPPORT);
                var foot = surface.bounds(body);
                double z = (foot[2] + foot[5]) / 2;
                carrier = body;
                anchor = attempt(() -> mountingPoint(surface, 0, new double[] {0, y, z}, 1, body, z));
            }
            case AIR_COOLER -> {
                // On the front corner leg's inner face, the lid into the bay under the bank.
                var leg = unit.serviceAnchor;
                carrier = Set.of(Material.STEELWORK);
                anchor = nearest(surface, new double[] {leg[0] + 1, y, leg[2]}, new double[] {-1, 0, 0}, Set.of(Material.STEELWORK), 1.2);
            }
            case EXCHANGER, KETTLE, COMPRESSOR, VERTICAL_HEATER, CABIN_HEATER -> {
                further = surface.supports(y, false, fit.zones);
                anchor = further.isEmpty() ? null : further.getFirst();
            }
            // A shell boiler's saddles stand under its cladding and reach 0.24 m up its drum: its case hangs on a saddle's web
            // below the cladding, its top at the saddle's (batch 2026-12-09-boiler-revision, D4: its probes' cable runs down the
            // saddle; at the standard height no saddle holds it and its own post stood clear of the cladding).
            case SHELL_BOILER -> {
                double top = surface.bounds(Set.of(Material.SUPPORT))[4];
                double low = Double.isFinite(top) ? Math.min(y, top - CASE_HEIGHT / 2 - .01) : y;
                further = surface.supports(low, false, fit.zones);
                anchor = further.isEmpty() ? null : further.getFirst();
            }
            case INDUCED_DRAFT_COOLING_TOWER -> {
                front = 2;
                carrier = Set.of(Material.TOWER_PANEL);
                anchor = attempt(() -> surface.ray(2, north.transform().point(new double[] {size - .5, y, 0}), -1, Set.of(Material.TOWER_PANEL)));
            }
            case NATURAL_DRAFT_COOLING_TOWER -> {
                double a = size / 2 + .5;
                carrier = Set.of(Material.CONCRETE);
                anchor = attempt(() -> surface.ray(0, north.transform().point(new double[] {0, y, a + 1.5}), 1, Set.of(Material.CONCRETE)));
                // On a large tower the wall runs on in the case's cell column past its glands' leads' reach: further round.
                var round = new ArrayList<double[]>();
                for (double off = 3.5; off <= 7.5; off += 2) {
                    double at = off;
                    var hit = attempt(() -> surface.ray(0, north.transform().point(new double[] {0, y, a + at}), 1, Set.of(Material.CONCRETE)));
                    if (hit != null) round.add(hit);
                }
                further = round;
            }
            // A pump's case on its own post beside the baseplate's corner (data only).
            case PUMP, CENTRIFUGAL_COMPRESSOR -> {
                var plate = surface.bounds(Set.of(Material.PUMP_BASE));
                preferred = new double[] {plate[3] + .35, y, plate[5] - .3};
            }
            // A machine's case on its post where its design leaves room for it, its FE fed to the terminal box from the back.
            case MOTOR, GENERATOR -> preferred = north.transform().point(unit.serviceAnchor);
            // A substation's case on its post by the kiosk's control cubicle: its lid away from the kiosk (+x), its glands to the
            // front and the back, its feed out of its back into the kiosk's end wall.
            case SUBSTATION -> {
                front = 5;
                preferred = north.transform().point(unit.serviceAnchor);
            }
            // Beside a turbine's governor housing, an electric still's terminal box, a converter's cabinet, fed from its back.
            case STEAM_TURBINE, BATCH_STILL, FLUID_CONVERTER, GAS_CONVERTER -> {
                if (unit == null || unit.serviceHousing == null)
                    throw new IllegalArgumentException("Missing native service housing: " + kind);
                var b = unit.serviceHousing;
                var lo = north.transform().point(Arrays.copyOfRange(b, 0, 3));
                var hi = north.transform().point(Arrays.copyOfRange(b, 3, 6));
                front = kind == EquipmentShape.Kind.BATCH_STILL ? 2 : kind.converter() ? 5 : 4;
                var n = LineGeometry.step(front);
                preferred = new double[] {(lo[0] + hi[0]) / 2 + .5 * n[0], y, (lo[2] + hi[2]) / 2 + .5 * n[2]};
            }
            // Only where no place at the shaft end holds the case (the services gate names such a shape).
            case LIQUID_RING_PUMP, DRY_SCREW_PUMP, PLUNGER_PUMP -> {}
            default -> throw new IllegalArgumentException("No service case for " + kind);
        }
        if (anchor != null) {
            var on = fit.onSupport(anchor, front, carrier);
            if (on != null) return on;
            on = roundSupport(fit, surface, anchor, front, carrier);
            if (on != null) return on;
            if (preferred == null) preferred = anchor;
        }
        // A lying vessel in a narrow frame (its saddles' ends on the frame's sides): on a saddle's web, facing along the vessel.
        if (switch (kind) {
            case DESALTER, EXCHANGER, KETTLE, SHELL_BOILER -> true;
            case DRUM -> north.orientation().horizontal();
            default -> false;
        })
            // A tube-side bypass station's risers drop at the channel end (ExchangerBypassRoute): the rear saddle first.
            for (int sign : north.exchangerBypass().fitted() && north.exchangerBypass().tube() ? new int[] {1, -1} : new int[] {-1, 1}) {
                var web = attempt(() -> surface.ray(2, new double[] {north.sizeX() / 2., y, sign < 0 ? 0 : north.sizeZ()}, sign, Set.of(Material.SUPPORT)));
                if (web == null) continue;
                var on = fit.onSupport(web, sign < 0 ? 2 : 3, Set.of(Material.SUPPORT));
                if (on != null) return on;
            }
        if (kind == EquipmentShape.Kind.AIR_COOLER) {
            var on = legFront(fit, surface, unit);
            if (on != null) return on;
        }
        // Further along the equipment: its other supports in turn (a heater's other pedestals), a tower's wall further round.
        for (var at : further) {
            if (at == anchor) continue;
            var on = fit.onSupport(at, front, carrier);
            if (on == null) on = roundSupport(fit, surface, at, front, carrier);
            if (on != null) return on;
        }
        if (preferred == null) {
            var n = LineGeometry.step(front);
            preferred = new double[] {n[0] > 0 ? north.sizeX() - .6 : north.sizeX() / 2., y, n[2] < 0 ? .6 : north.sizeZ() / 2.};
        }
        var posted = fit.onPost(preferred, front);
        if (posted != null) return posted;
        // A machine on a table whose deck crosses the case's height at grade (a 1 m table): the deck is the ground it stands
        // on, the case on its post on the deck, its centre 1.2 m over it (owner's pick, 2026-12-01).
        if (kind == EquipmentShape.Kind.PUMP || kind == EquipmentShape.Kind.CENTRIFUGAL_COMPRESSOR) {
            var plate = surface.bounds(Set.of(Material.PUMP_BASE));
            var deck = new Fit(north, surface, fit.zones, fit.necks, fe, plate[4]);
            var on = deck.onPost(new double[] {plate[3] - .4, plate[4], plate[5] - .35}, front);
            if (on != null) return on;
        }
        // No free place: the case stays inside the frame where it is least in the way; the services gate names the shape.
        fit.strict = false;
        posted = fit.onPost(preferred, front);
        return posted != null ? posted : new Place(preferred, front, null);
    }

    /**
     * The case on another face of the member its anchor lies on (its other side, then its two flanks), where it holds the
     * standard case and its glands' leads reach free cells ({@link Fit#ok}): turned round its support rather than posted
     * off the equipment (owner, 2026-12-03, on the desalter: "it should be on the equipment").
     */
    private static Place roundSupport(Fit fit, ServiceSurface surface, double[] anchor, int front, Set<Material> carrier) {
        var n0 = LineGeometry.step(front);
        double[] inside = {anchor[0] - n0[0] * .05, anchor[1], anchor[2] - n0[2] * .05};
        for (int f : new int[] {front ^ 1, front < 4 ? 5 : 3, front < 4 ? 4 : 2}) {
            var n = LineGeometry.step(f);
            var from = new double[] {inside[0] + n[0] * ROUND_REACH, inside[1], inside[2] + n[2] * ROUND_REACH};
            var hit = nearest(surface, from, neg(n), carrier, ROUND_REACH + .05);
            if (hit == null) continue;
            var on = fit.onSupport(hit, f, carrier);
            if (on != null) return on;
        }
        return null;
    }

    /**
     * An air cooler's case on its front corner leg's front face, the lid to the front, slid toward the bay until its glands
     * stand inside the frame (owner's pick E, 2026-12-04): where a beam at the motors' level runs along the leg line through
     * the case's cells (4 m legs under a wide bay), so that the gland facing along it has no free cell in reach.
     */
    private static Place legFront(Fit fit, ServiceSurface surface, ProcessUnit unit) {
        double y = CASE_CENTRE;
        var leg = unit.serviceAnchor;
        var face = attempt(() -> surface.ray(2, new double[] {leg[0], y, 0}, -1, Set.of(Material.STEELWORK)));
        if (face == null) return null;
        double side = .01 + CASE_WIDTH / 2 + SOCKET_OUT + GLAND_TIP + .005;
        for (double x = Math.max(face[0], side); x <= side + .2; x += .025) {
            var on = fit.pad(new double[] {x, y, face[2]}, 2);
            if (on != null) return on;
        }
        return null;
    }

    /** How far from its anchor a case turned round its support looks for the member's other faces, m. */
    private static final double ROUND_REACH = 1.2;

    /** The rotating machines on the shaft trains: their case stands at their shaft end (batch 2026-12-01, case placement). */
    static boolean rotating(EquipmentShape.Kind kind) {
        return switch (kind) {
            case PUMP, CENTRIFUGAL_COMPRESSOR, COMPRESSOR, MOTOR, GENERATOR, STEAM_TURBINE, LIQUID_RING_PUMP, DRY_SCREW_PUMP, PLUNGER_PUMP -> true;
            default -> false;
        };
    }

    /** Whether a machine of {@code kind} drives its train: its case on its own +x, a driven machine's on its own -x. */
    static boolean driver(EquipmentShape.Kind kind) {
        return kind == EquipmentShape.Kind.MOTOR || kind == EquipmentShape.Kind.STEAM_TURBINE;
    }

    /** The faces a case's post stands on when it stands on the machine: its baseplate, plinth, skid or frame. */
    private static final Set<Material> BASE =
            Set.of(Material.PUMP_BASE, Material.PUMP_CHANNEL, Material.CONCRETE, Material.STEELWORK, Material.SUPPORT, Material.COMPRESSOR_FRAME);

    /** The faces a rotating machine's case's brackets root on: the supports', and its base's sides. */
    private static final Set<Material> MACHINE_MOUNT = union(MOUNT, BASE);

    private static Set<Material> union(Set<Material> a, Set<Material> b) {
        var all = EnumSet.copyOf(a);
        all.addAll(b);
        return Set.copyOf(all);
    }

    /**
     * A rotating machine's case at its shaft end (the owner's sketch, 2026-12-01): in the cell column beside the shaft, the
     * driver's on its +x and the driven machine's on its -x, so that the two cases of a train laid back to back stand on one
     * side of the shaft (on the left, seen from the driver toward the driven machine). The lid faces out, away from the shaft;
     * the data gland faces along the shaft toward the coupling (a driven machine's case is mirrored: data on the lid's right,
     * FE on its left), so its cable's first cell is the cell beside the shaft block beyond the coupling face, where the
     * partner's data cable starts too: one cable joins both. The FE gland faces the machine's outboard end. The case stands on a
     * short post on the machine's base, or on brackets onto a table or frame behind it; never on its own post from the ground.
     * Null where no such place holds it.
     */
    private static Place atShaftEnd(Fit fit, EquipmentShape north, ProcessUnit unit, ServiceSurface surface) {
        if (unit == null) return null;
        var t = north.transform();
        double[] face = null;
        for (var end : unit.shaftEnds()) {
            var v = new double[3];
            v[end.axis()] = end.sign();
            if (t.direction(v)[2] > .5) face = t.point(end.face());
        }
        if (face == null) return null;
        var place = shaftEnd(fit, surface, face);
        if (place != null) return place;
        // A machine on a table whose deck crosses the case's height at grade: the case 1.2 m over the deck (owner, 2026-12-01).
        var plate = attempt(() -> surface.bounds(Set.of(Material.PUMP_BASE)));
        if (plate != null && Double.isFinite(plate[4]) && plate[4] > CASE_CENTRE - CASE_HEIGHT / 2 - .05)
            return shaftEnd(new Fit(north, surface, fit.zones, fit.necks, fit.fe, plate[4]), surface, face);
        return null;
    }

    /**
     * The search behind {@link #atShaftEnd} on {@code fit}'s ground: the column beside the shaft, then the next ones out, to a
     * large machine's base step beyond it (MotorDesign).
     */
    private static Place shaftEnd(Fit fit, ServiceSurface surface, double[] face) {
        int side = driver(fit.north.kind()) ? 1 : -1, front = side > 0 ? 5 : 4, c = (int) Math.floor(face[0]);
        double end = face[2], reach = CASE_WIDTH / 2 + SOCKET_OUT;
        for (int k = 1; k <= 5; k++) {
            int col = c + side * k;
            // The gland as near the coupling face as its tip allows (its cable's first cell the one beyond the face,
            // DataPorts.create), then back along the machine up to two cells, its cable then running straight on beside the
            // machine to the face.
            for (double zc = end - reach - GLAND_TIP - .01; zc + reach - .075 > end - 3 + 1e-6; zc -= .05)
                for (int i = 0; i < 20; i++) {
                    double cx = side > 0 ? col + .01 + .05 * i : col + 1 - .01 - .05 * i;
                    var place = mounted(fit, surface, new double[] {cx, fit.ground + CASE_CENTRE, zc}, front, side < 0);
                    if (place != null && fit.straight(col, zc + reach, end)) return place;
                }
        }
        return null;
    }

    /** A case at {@code centre} with its lid to {@code front}: on brackets onto a face behind it, else on a post on the machine's base. */
    private static Place mounted(Fit fit, ServiceSurface surface, double[] centre, int front, boolean mirror) {
        var n = LineGeometry.step(front);
        // Brackets onto a face of the machine behind the case at either bracket's height: a table's or frame's side, the
        // baseplate's edge.
        for (double y : new double[] {-BRACKET_AT, BRACKET_AT}) {
            var back = new double[] {centre[0] - n[0] * CASE_DEPTH / 2, centre[1] + y, centre[2]};
            var hit = nearest(surface, back, neg(n), MACHINE_MOUNT, MAX_STANDOFF);
            if (hit == null || dot(sub(back, hit), n) < STANDOFF - 1e-9) continue;
            var place = new Place(centre, front, hit, mirror, Double.NaN, true, POST_BACK);
            if (fit.ok(place)) return place;
            break;
        }
        // The post on the machine's base behind the case, as near the case as the base reaches; channel arms out to the case.
        int tries = 0;
        for (double arm = POST_BACK; arm <= MAX_ARM + 1e-9 && tries < 6; arm += .05) {
            // From the case's mid-height: a post may stand on a ledge of the base a little above the case's bottom. At grade
            // the base must rise off the ground (no post from the ground); on a table's deck the deck is the machine's base.
            var post = new double[] {centre[0] - n[0] * (CASE_DEPTH / 2 + arm), centre[1], centre[2]};
            var base = nearest(surface, post, new double[] {0, -1, 0}, BASE, centre[1]);
            double lowest = fit.ground > 0 ? fit.ground - .01 : .05;
            if (base == null || base[1] < lowest || base[1] > centre[1] - .1) continue;
            tries++;
            var place = new Place(centre, front, null, mirror, base[1], true, arm);
            if (fit.ok(place)) return place;
        }
        return null;
    }

    private interface Attempt {
        double[] get();
    }

    /** The anchor {@code attempt} finds, or null where the kind's carrier has no face there. */
    private static double[] attempt(Attempt attempt) {
        try {
            return attempt.get();
        } catch (IllegalArgumentException missing) {
            return null;
        }
    }

    /** The place search: a candidate's frame, necks, clearances and the equipment's own polygons. */
    private static final class Fit {
        final EquipmentShape north;
        final ServiceSurface surface;
        final List<double[]> zones, necks;
        /** The necks a gland's lead must pass clear of too: a trickle-bed reactor's, whose outlet the player turns to any free side. */
        final List<double[]> leadNecks;
        final boolean fe;
        /** The height of the ground the case's post stands on, m: the frame's (0), or a machine table's deck. */
        final double ground;
        /** Whether a place must clear the equipment's polygons; false only for the last resort. */
        boolean strict = true;
        /** The native polygons low enough to meet a case or its glands' leads, each with its box {x0, y0, z0, x1, y1, z1}. */
        private final double[][] low;
        private final BoxIndex boxes;

        Fit(EquipmentShape north, ServiceSurface surface, List<double[]> zones, List<double[]> necks, boolean fe, double ground) {
            this.north = north;
            this.surface = surface;
            this.zones = zones;
            this.necks = necks;
            this.leadNecks = north.kind() == EquipmentShape.Kind.TRICKLE_BED_REACTOR ? necks : List.of();
            this.fe = fe;
            this.ground = ground;
            // Up to the top of the cell row the case and its glands' leads stand in.
            double top = Math.floor(ground + CASE_CENTRE) + 1 + .05;
            low = surface.polygons.stream().map(Polygon::positions).filter(p -> !(bounds(p)[1] > top)).toArray(double[][]::new);
            boxes = new BoxIndex(Arrays.stream(low).map(EquipmentServices::bounds).toList());
        }

        /** Whether one of the {@link #low} polygons cuts into {@code box}. */
        private boolean meets(double[] box) {
            boxes.find(new double[] {box[0], box[1], box[2]}, new double[] {box[3], box[4], box[5]}, 0);
            for (int i = 0; i < boxes.count; i++) {
                var polygon = low[boxes.found[i]];
                if (overlap(bounds(polygon), box) && touches(polygon, box)) return true;
            }
            return false;
        }

        /** On a support at {@code anchor}: standing off it as far as a curved carrier needs, then slid along it. */
        Place onSupport(double[] anchor, int front, Set<Material> carrier) {
            var direct = pad(anchor, front);
            if (direct != null) return direct;
            var n = LineGeometry.step(front);
            int axis = n[0] != 0 ? 0 : 2, along = 2 - axis, sign = n[axis] > 0 ? 1 : -1;
            for (int step = 1; step <= 80; step++)
                for (int side : new int[] {1, -1}) {
                    var wanted = anchor.clone();
                    wanted[along] += side * step * .025;
                    double[] point;
                    try {
                        point = surface.ray(axis, wanted, sign, carrier);
                    } catch (IllegalArgumentException missing) {
                        continue;
                    }
                    // A ray past the carrier's edge can meet a face far behind it.
                    if (Math.abs(point[axis] - anchor[axis]) > 1) continue;
                    var place = pad(point, front);
                    if (place != null) return place;
                }
            return null;
        }

        Place pad(double[] anchor, int front) {
            var n = LineGeometry.step(front);
            for (int k = 0; STANDOFF + .01 * k <= MAX_STANDOFF + 1e-9; k++) {
                double off = STANDOFF + .01 * k + CASE_DEPTH / 2;
                var centre = new double[] {anchor[0] + n[0] * off, ground + CASE_CENTRE, anchor[2] + n[2] * off};
                var support = anchor.clone();
                support[1] = ground + CASE_CENTRE;
                var place = new Place(centre, front, support);
                if (ok(place)) return place;
            }
            return null;
        }

        /** On its own post: the nearest free place to {@code preferred}, the lid to {@code front} first, then the other sides. */
        Place onPost(double[] preferred, int front) {
            int steps = (int) Math.round(SEARCH / SEARCH_STEP);
            var offsets = new ArrayList<int[]>();
            for (int i = -steps; i <= steps; i++)
                for (int j = -steps; j <= steps; j++)
                    if (i * i + j * j <= steps * steps) offsets.add(new int[] {i, j});
            offsets.sort(Comparator.<int[]>comparingInt(o -> o[0] * o[0] + o[1] * o[1]).thenComparingInt(o -> o[0]).thenComparingInt(o -> o[1]));
            int[] fronts = {front, front ^ 1, front < 4 ? 5 : 3, front < 4 ? 4 : 2};
            for (var o : offsets)
                for (int f : fronts) {
                    var place = new Place(new double[] {preferred[0] + o[0] * SEARCH_STEP, ground + CASE_CENTRE, preferred[2] + o[1] * SEARCH_STEP}, f, null);
                    if (ok(place)) return place;
                }
            return null;
        }

        /**
         * Whether the cells of column {@code col} at the case's height from the data gland's first cable cell (its datum at
         * {@code gland} along z) to the coupling face at {@code end} are free of the equipment: its cable runs straight on.
         */
        boolean straight(int col, double gland, double end) {
            int first = (int) Math.ceil(gland - .075), y = (int) Math.floor(ground + CASE_CENTRE);
            for (int row = first; row < (int) Math.round(end); row++) {
                double[] cell = {col + 1e-4, y + 1e-4, row + 1e-4, col + 1 - 1e-4, y + 1 - 1e-4, row + 1 - 1e-4};
                if (meets(cell)) return false;
            }
            return true;
        }

        boolean ok(Place p) {
            double sideReach = CASE_WIDTH / 2 + SOCKET_OUT + GLAND_TIP;
            double back = p.support() == null ? CASE_DEPTH / 2 + p.postBack() + Math.max(POST, PLATE) : CASE_DEPTH / 2;
            var whole = p.box(-back, CASE_DEPTH / 2 + HOOD_OVER, -sideReach, sideReach,
                    -CASE_HEIGHT / 2, CASE_HEIGHT / 2 + HOOD);
            if (p.support() == null) whole[1] = p.bottom();
            if (!fits(north, whole)) return false;
            if (!clearOf(necks, whole)) return false;
            if (!ServiceSurface.clear(p.centre(), zones)) return false;
            var parts = new ArrayList<double[]>();
            parts.add(p.box(-CASE_DEPTH / 2, CASE_DEPTH / 2 + HOOD_OVER, -CASE_WIDTH / 2 - HOOD_OVER, CASE_WIDTH / 2 + HOOD_OVER,
                    -CASE_HEIGHT / 2, CASE_HEIGHT / 2 + HOOD));
            double reach = CASE_WIDTH / 2 + SOCKET_OUT + GLAND_TIP + GLAND_ROOM, across = GLAND_RADIUS + .01;
            int ds = p.dataSide();
            parts.add(ds < 0 ? p.box(-across, across, -reach, -CASE_WIDTH / 2, -across, across) : p.box(-across, across, CASE_WIDTH / 2, reach, -across, across));
            if (fe) parts.add(ds < 0 ? p.box(-across, across, CASE_WIDTH / 2, reach, -across, across) : p.box(-across, across, -reach, -CASE_WIDTH / 2, -across, across));
            if (p.support() == null) {
                double y = p.centre()[1] - p.bottom();
                parts.add(p.box(-CASE_DEPTH / 2 - p.postBack() - POST, -CASE_DEPTH / 2, -CASE_WIDTH / 2 - BRACKET_OVER, CASE_WIDTH / 2 + BRACKET_OVER,
                        arms(p)[0] - BRACKET / 2, BRACKET_AT + BRACKET / 2));
                parts.add(p.box(-CASE_DEPTH / 2 - p.postBack() - POST, -CASE_DEPTH / 2 - p.postBack() + POST, -POST, POST, (p.end() ? .001 : PLATE_THICK) - y, 0));
                if (!p.end()) parts.add(p.box(-CASE_DEPTH / 2 - p.postBack() - PLATE, -CASE_DEPTH / 2 - p.postBack() + PLATE, -PLATE, PLATE, .001 - y, PLATE_THICK - y));
            }
            if (!strict) return true;
            for (var part : parts) if (meets(part)) return false;
            parts.clear();
            // A cable's lead runs from each gland out through the structure's own cells to the first free one
            // (DataPorts.create): nothing of the equipment on that line either.
            for (int side : fe ? new int[] {ds, -ds} : new int[] {ds}) {
                var socket = p.at(0, side * (CASE_WIDTH / 2 + SOCKET_OUT), 0);
                var out = scale(p.s(), side);
                int axis = Math.abs(out[0]) > .5 ? 0 : 2, sign = out[axis] > 0 ? 1 : -1;
                double ahead = socket[axis] - .075 * sign;
                int first = sign > 0 ? (int) Math.ceil(ahead) : (int) Math.floor(ahead) - 1;
                boolean reached = false;
                for (int k = 0; k < LEAD_STEPS; k++) {
                    int c = first + sign * k;
                    var cell = new double[6];
                    double away = 0;
                    for (int a = 0; a < 3; a++) {
                        double at = a == axis ? c : Math.floor(socket[a]);
                        cell[a] = at + 1e-4;
                        cell[a + 3] = at + 1 - 1e-4;
                        away += (at + .5 - socket[a]) * (at + .5 - socket[a]);
                    }
                    // A cell of the structure: one the equipment's polygons or the case itself reach.
                    if (!overlap(whole, cell) && !meets(cell) && clearOf(leadNecks, cell)) {
                        reached = away <= LEAD_REACH * LEAD_REACH;
                        break;
                    }
                    var line = p.box(-across, across, side * CASE_WIDTH / 2, side * CASE_WIDTH / 2, -across, across);
                    line[axis] = cell[axis];
                    line[axis + 3] = cell[axis + 3];
                    parts.add(collisionBand(line, socket, axis));
                }
                // A lead that finds no free cell in reach ends on the structure's own cell, where no cable is laid.
                if (!reached) return false;
            }
            for (var part : parts) if (meets(part) || !clearOf(leadNecks, part)) return false;
            return true;
        }
    }

    /** A cable lead's radius as the laying check sweeps it ({@code LinePlacement.bounds}): 3/32 m, or half the cable. */
    static final double LEAD_RADIUS = Math.max(3.0 / 32, CableMedium.OUTSIDE / 2);

    /**
     * Lead box {@code line} (along {@code axis}, through {@code socket}) widened, across the lead, to every centre of the
     * 1/{@link ShapeRasterizer#SOLID_RESOLUTION} m voxels its tube of {@link #LEAD_RADIUS} reaches. The structure's
     * collision is that sampling ({@link ShapeRasterizer#solid}): a member whose solid holds a voxel centre fills the whole
     * voxel, so a lead clearing a member's faces by less than a voxel still meets its collision, and the cable is refused
     * at that cell (a shell boiler's control cabinet 2.7 cm off its case's data lead).
     */
    static double[] collisionBand(double[] line, double[] socket, int axis) {
        var band = line.clone();
        double s = ShapeRasterizer.SOLID_RESOLUTION;
        for (int a = 0; a < 3; a++) {
            if (a == axis) continue;
            double lo = Math.floor((socket[a] - LEAD_RADIUS) * s) / s + .5 / s, hi = Math.ceil((socket[a] + LEAD_RADIUS) * s) / s - .5 / s;
            band[a] = Math.min(band[a], lo);
            band[a + 3] = Math.max(band[a + 3], hi);
        }
        return band;
    }

    /**
     * The heights of a case's two channel bars from its centre: low and high across its back; on a post on a machine's base,
     * at mid-height and high, clear of a baseplate's deck at the case's foot.
     */
    static double[] arms(Place p) {
        return p.end() && p.support() == null ? new double[] {0, BRACKET_AT} : new double[] {-BRACKET_AT, BRACKET_AT};
    }

    /** The box {x0, y0, z0, x1, y1, z1} round flat positions {@code p}. */
    static double[] bounds(double[] p) {
        double[] b = {p[0], p[1], p[2], p[0], p[1], p[2]};
        for (int i = 3; i < p.length; i++) {
            b[i % 3] = Math.min(b[i % 3], p[i]);
            b[i % 3 + 3] = Math.max(b[i % 3 + 3], p[i]);
        }
        return b;
    }

    private static boolean overlap(double[] a, double[] b) {
        for (int i = 0; i < 3; i++) if (a[i + 3] <= b[i] + 1e-6 || a[i] >= b[i + 3] - 1e-6) return false;
        return true;
    }

    /**
     * Whether the flat convex polygon {@code p} cuts into the box {x0, y0, z0, x1, y1, z1} (separating axes: the box's,
     * the polygon's normal, each edge across each box axis); a polygon that only touches the box's surface does not.
     */
    static boolean touches(double[] p, double[] box) {
        double[] c = {(box[0] + box[3]) / 2, (box[1] + box[4]) / 2, (box[2] + box[5]) / 2},
                h = {(box[3] - box[0]) / 2, (box[4] - box[1]) / 2, (box[5] - box[2]) / 2};
        int m = p.length / 3;
        for (int k = 0; k < 3; k++) {
            var a = new double[3];
            a[k] = 1;
            if (separates(a, p, c, h)) return false;
        }
        for (int i = 1; i + 1 < m; i++) {
            var normal = cross(sub(Arrays.copyOfRange(p, 3 * i, 3 * i + 3), Arrays.copyOfRange(p, 0, 3)),
                    sub(Arrays.copyOfRange(p, 3 * i + 3, 3 * i + 6), Arrays.copyOfRange(p, 0, 3)));
            if (dot(normal, normal) > 1e-18) {
                if (separates(normal, p, c, h)) return false;
                break;
            }
        }
        for (int i = 0; i < m; i++) {
            int j = (i + 1) % m;
            var e = new double[] {p[3 * j] - p[3 * i], p[3 * j + 1] - p[3 * i + 1], p[3 * j + 2] - p[3 * i + 2]};
            for (int k = 0; k < 3; k++) {
                var u = new double[3];
                u[k] = 1;
                var a = cross(e, u);
                if (dot(a, a) > 1e-18 && separates(a, p, c, h)) return false;
            }
        }
        return true;
    }

    private static boolean separates(double[] a, double[] p, double[] c, double[] h) {
        double length = Math.sqrt(dot(a, a)), r = (h[0] * Math.abs(a[0]) + h[1] * Math.abs(a[1]) + h[2] * Math.abs(a[2])) / length;
        double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < p.length; i += 3) {
            double d = (a[0] * (p[i] - c[0]) + a[1] * (p[i + 1] - c[1]) + a[2] * (p[i + 2] - c[2])) / length;
            min = Math.min(min, d);
            max = Math.max(max, d);
        }
        return min >= r - 1e-6 || max <= -r + 1e-6;
    }

    /** How far outside a face's box a ray may still count as meeting the face, m: more than the face test's own tolerance (1e-8 of an edge). */
    static final double BOX_MARGIN = 1e-5;

    /**
     * The point where the ray from {@code from} along {@code direction} (a unit axis) first meets a face of
     * {@code materials} within {@code reach}; null where it meets none.
     */
    static double[] nearest(ServiceSurface surface, double[] from, double[] direction, Set<Material> materials, double reach) {
        int axis = Math.abs(direction[0]) > .5 ? 0 : Math.abs(direction[1]) > .5 ? 1 : 2, sign = direction[axis] > 0 ? 1 : -1;
        int u = (axis + 1) % 3, v = (axis + 2) % 3;
        double best = Double.POSITIVE_INFINITY;
        var faces = surface.of(materials);
        // Only a face whose box the ray crosses within its reach can be met.
        double[] lo = from.clone(), hi = from.clone();
        if (sign > 0) hi[axis] += reach;
        else lo[axis] -= reach;
        var near = faces.boxes();
        near.find(lo, hi, BOX_MARGIN);
        for (int f = 0; f < near.count; f++) {
            var p = faces.positions()[near.found[f]];
            for (int i = 1; 3 * (i + 1) < p.length; i++) {
                int a = 3 * i, b = 3 * (i + 1);
                double x = p[a + u] - p[u], y = p[a + v] - p[v], X = p[b + u] - p[u], Y = p[b + v] - p[v], det = x * Y - y * X;
                if (Math.abs(det) < 1e-11) continue;
                double dx = from[u] - p[u], dy = from[v] - p[v], s = (dx * Y - dy * X) / det, t = (x * dy - y * dx) / det;
                if (s < -1e-8 || t < -1e-8 || s + t > 1 + 1e-8) continue;
                double at = p[axis] + s * (p[a + axis] - p[axis]) + t * (p[b + axis] - p[axis]), distance = (at - from[axis]) * sign;
                if (distance > -1e-9 && distance < best) best = distance;
            }
        }
        if (best > reach) return null;
        var point = from.clone();
        point[axis] += sign * best;
        return point;
    }

    /** The case at {@code p}: its body, lid, screws, tag plate and hood; its brackets onto its support, or its post. */
    private static void draw(Mesh mesh, ServiceSurface surface, Place p) {
        double w = CASE_WIDTH / 2, h = CASE_HEIGHT / 2, d = CASE_DEPTH / 2;
        var n = p.n();
        int axis = n[0] != 0 ? 0 : 2, front = 2 * axis + (n[axis] > 0 ? 1 : 0);
        var body = p.box(-d, d, -w, w, -h, h);
        mesh.box(lo(body), hi(body), ALL_FACES, Material.SERVICE_CASE);
        var lid = p.box(d, d + LID, -w + LID_INSET, w - LID_INSET, -h + LID_INSET, h - LID_INSET);
        mesh.boxWithCover(lo(lid), hi(lid), ALL_FACES & ~(1 << (front ^ 1)), front, Material.SERVICE_COVER);
        // Four corner screws, flush relief faces on the lid.
        for (int a : new int[] {-1, 1})
            for (int b : new int[] {-1, 1})
                mesh.disc(new Frame(p.at(d + LID, a * (w - SCREW_INSET), b * (h - SCREW_INSET)), n, new double[] {0, 1, 0}),
                        SCREW, .0004, 6, 1, Material.BOLT_FACE);
        var tag = p.box(d + LID, d + LID + TAG, -TAG_HALF_WIDTH, TAG_HALF_WIDTH, h - TAG_DROP - TAG_HALF_HEIGHT, h - TAG_DROP + TAG_HALF_HEIGHT);
        mesh.box(lo(tag), hi(tag), ALL_FACES & ~(1 << (front ^ 1)), Material.GAUGE_SCALE);
        // The rain hood over the top, past the front and both sides, and its front lip.
        var hood = p.box(-d, d + HOOD_OVER, -w - HOOD_OVER, w + HOOD_OVER, h, h + HOOD);
        mesh.box(lo(hood), hi(hood), ALL_FACES, Material.SERVICE_CASE);
        var lip = p.box(d + HOOD_OVER - HOOD, d + HOOD_OVER, -w - HOOD_OVER, w + HOOD_OVER, h + HOOD - HOOD_LIP, h);
        mesh.box(lo(lip), hi(lip), ALL_FACES & ~(1 << 3), Material.SERVICE_CASE);
        // Two horizontal channel brackets across the back.
        double depth = p.support() == null ? p.postBack() - POST : BRACKET / 2;
        for (double y : arms(p)) {
            var bar = p.box(-d - depth, -d, -w - BRACKET_OVER, w + BRACKET_OVER, y - BRACKET / 2, y + BRACKET / 2);
            mesh.box(lo(bar), hi(bar), ALL_FACES, Material.STEELWORK);
            if (p.support() != null) legs(mesh, surface, p, y, d + depth);
        }
        if (p.support() == null) {
            double y = p.centre()[1] - p.bottom();
            var post = p.box(-d - p.postBack() - POST, -d - p.postBack() + POST, -POST, POST, (p.end() ? 0 : PLATE_THICK) - y, h - .02);
            mesh.box(lo(post), hi(post), ALL_FACES & ~(1 << 2), Material.STEELWORK);
            // A post on a machine's base is bolted to it; one on the ground stands on its base plate.
            if (!p.end()) {
                var plate = p.box(-d - p.postBack() - PLATE, -d - p.postBack() + PLATE, -PLATE, PLATE, -y, PLATE_THICK - y);
                mesh.box(lo(plate), hi(plate), ALL_FACES, Material.STEELWORK);
            }
        }
    }

    /**
     * A bracket's legs at height {@code y} from the case's centre, from its back ({@code back} behind the centre) to the
     * support: at its ends where the support is behind both, else nearer the middle.
     */
    private static void legs(Mesh mesh, ServiceSurface surface, Place p, double y, double back) {
        var n = p.n();
        var behind = neg(n);
        double stand = p.support() == null ? 0 : dot(sub(p.centre(), p.support()), n) - CASE_DEPTH / 2;
        double far = Math.max(MAX_STANDOFF, stand) + .05;
        for (double across : new double[] {CASE_WIDTH / 2 + BRACKET_OVER - BRACKET / 2, .12, 0}) {
            var roots = new ArrayList<double[]>();
            var at = new ArrayList<Double>();
            for (double side : across == 0 ? new double[] {0} : new double[] {-across, across}) {
                var from = p.at(-back, side, y);
                var root = nearest(surface, from, behind, p.end() ? MACHINE_MOUNT : MOUNT, far);
                if (root == null) break;
                roots.add(root);
                at.add(side);
            }
            if (roots.size() < (across == 0 ? 1 : 2)) continue;
            for (int i = 0; i < roots.size(); i++) {
                double reach = dot(sub(p.at(-back, at.get(i), y), roots.get(i)), n);
                if (reach < 1e-4) continue;
                var leg = p.box(-back - reach, -back, at.get(i) - BRACKET / 2, at.get(i) + BRACKET / 2, y - BRACKET / 2, y + BRACKET / 2);
                mesh.box(lo(leg), hi(leg), ALL_FACES, Material.STEELWORK);
            }
            return;
        }
        // A case standing past its member's edge (an air cooler's leg front, legFront): one leg where the member is behind it.
        for (double side = -(CASE_WIDTH / 2 + BRACKET_OVER - BRACKET / 2); side <= CASE_WIDTH / 2 + BRACKET_OVER - BRACKET / 2 + 1e-9; side += .02) {
            var from = p.at(-back, side, y);
            var root = nearest(surface, from, behind, MOUNT, far);
            if (root == null) continue;
            double reach = dot(sub(from, root), n);
            if (reach < 1e-4) return;
            var leg = p.box(-back - reach, -back, side - BRACKET / 2, side + BRACKET / 2, y - BRACKET / 2, y + BRACKET / 2);
            mesh.box(lo(leg), hi(leg), ALL_FACES, Material.STEELWORK);
            return;
        }
    }

    /**
     * The feed from the case's back to the machine it serves: a motor's or generator's terminal box; a turbine's governor
     * housing, a still's terminal box, a converter's cabinet; a desalter's transformers, through the case's top at the back
     * and over the shell ({@link DesalterDesign#feed}). The feed is drawn in {@code feed}.
     */
    private static void feeds(Mesh mesh, ServiceSurface surface, EquipmentShape north, ProcessUnit unit, Place p, Material feed) {
        if (unit == null) return;
        var t = north.transform();
        switch (north.kind()) {
            case DESALTER -> {
                if (unit.feeds.isEmpty()) return;
                var start = t.local(p.at(-CASE_DEPTH / 2 + .05, .12, CASE_HEIGHT / 2));
                for (var line : DesalterDesign.feed(north, start, unit.feeds)) {
                    var points = line.stream().map(t::point).toList();
                    boolean caseEnd = Arrays.equals(start, line.getFirst());
                    boolean transformerStart = unit.feeds.stream().anyMatch(box -> Arrays.equals(box, line.getFirst()));
                    boolean transformerEnd = unit.feeds.stream().anyMatch(box -> Arrays.equals(box, line.getLast()));
                    if (caseEnd) shellFeedTube(mesh, points, transformerEnd, feed);
                    else tube(mesh, points, transformerStart, transformerEnd, feed);
                    desalterFeedSupports(mesh, north, line, start[2], caseEnd, transformerEnd);
                }
            }
            case MOTOR, GENERATOR -> {
                var box = t.point(unit.terminalBox);
                double dx = box[0] - p.centre()[0], dz = box[2] - p.centre()[2];
                // Clear of the line on which a cable leaves the case's gland.
                if (unit.terminalFromBelow && Math.abs(dx) < LEAD_CLEAR) {
                    box[0] = p.at(-LEAD_CLEAR, 0, 0)[0];
                    dx = box[0] - p.centre()[0];
                }
                // A long feed goes through the base: past the machine it would cross an end enclosure.
                if (!unit.terminalFromBelow || dx * dx + dz * dz < LONG_FEED * LONG_FEED || !throughBase(mesh, surface, p, box, feed))
                    run(mesh, p, box, unit.terminalFromBelow, feed);
            }
            // A substation's feed into its kiosk's end wall.
            case SUBSTATION -> run(mesh, p, t.point(unit.terminalBox), false, feed);
            case STEAM_TURBINE, BATCH_STILL, FLUID_CONVERTER, GAS_CONVERTER -> {
                var b = unit.serviceHousing;
                // A turbine's governor sits at the far end of the train: through the base, and up the front standard's face.
                if (north.kind() == EquipmentShape.Kind.STEAM_TURBINE
                        && throughBase(mesh, surface, p, t.point(new double[] {(b[0] + b[3]) / 2, b[1], b[5] - FEED - .004}), feed)) return;
                var lo = t.point(Arrays.copyOfRange(b, 0, 3));
                var hi = t.point(Arrays.copyOfRange(b, 3, 6));
                run(mesh, p, new double[] {(lo[0] + hi[0]) / 2, (lo[1] + hi[1]) / 2, (lo[2] + hi[2]) / 2}, false, feed);
            }
            default -> {}
        }
    }

    /** Put saddles on the wrap and crown straights, with space for turns and transformer entries. */
    private static void desalterFeedSupports(Mesh mesh, EquipmentShape shape, List<double[]> line, double wrapStation,
                                             boolean caseEnd, boolean transformerEnd) {
        var transform = shape.transform();
        double r = shape.diameter() / 2, a = ProcessUnit.centre(r), y = DesalterDesign.SADDLE + r;
        double ring = r + DesalterDesign.FEED_OFFSET;
        double seat = TubeSupport.seatingRadius(mesh, r, ProcessUnit.sides(2 * r)) - .003;
        int wrapStart = Math.abs(DeterministicMath.hypot(line.get(1)[0] - a, line.get(1)[1] - y) - ring) < EPS ? 1 : 2;
        int wrapEnd = line.size() - (transformerEnd ? 4 : 2);
        for (int i = 0; i + 1 < line.size(); i++) {
            var from = line.get(i);
            var to = line.get(i + 1);
            boolean wrap = caseEnd && i >= wrapStart && i < wrapEnd
                    && (i == wrapStart + (wrapEnd - wrapStart) / 3 || i == wrapStart + 2 * (wrapEnd - wrapStart) / 3);
            boolean crown = Math.abs(from[2] - to[2]) >= .32 && Math.abs(from[0] - to[0]) < EPS
                    && Math.abs(from[1] - to[1]) < EPS
                    && Math.abs(DeterministicMath.hypot(from[0] - a, from[1] - y) - ring) < EPS;
            if (!wrap && !crown) continue;
            var tangent = unit(sub(to, from));
            for (double fraction : crown && Math.abs(from[2] - to[2]) >= 1.4 ? new double[]{.3, .7} : new double[]{.5}) {
                var centre = lerp(from, to, fraction);
                if (crown && Math.abs(centre[2] - wrapStation) < .14) continue;
                var radial = new double[]{centre[0] - a, centre[1] - y, 0};
                double clearance = Math.sqrt(dot(radial, radial)) - seat;
                var normal = unit(radial);
                var frame = new Frame(transform.point(centre), transform.direction(tangent), transform.direction(normal));
                TubeSupport.draw(mesh, frame, FEED, 6, transform.direction(normal), clearance);
            }
        }
    }

    /**
     * A conduit from the case's back, high on its FE side, to {@code target}: straight back, then behind the case, under it
     * or over it to the target's station and across to it, the first of these that stays out of both glands' room. Where
     * {@code fromBelow} (a gland plate under a terminal box) it runs under, below the target, and rises into it. The
     * conduit is drawn in {@code material}.
     */
    private static void run(Mesh mesh, Place p, double[] target, boolean fromBelow, Material material) {
        var offset = sub(target, p.centre());
        double fs = -p.dataSide(), side = dot(offset, p.s()), ahead = dot(offset, p.n()), back = -CASE_DEPTH / 2 - FEED_OUT, up = target[1] - p.centre()[1];
        double over = Math.max(up, CASE_HEIGHT / 2 + HOOD + .15), under = Math.min(fromBelow ? up - .2 : up, -CASE_HEIGHT / 2 - .15);
        var start = List.of(p.at(-CASE_DEPTH / 2, fs * .09, .1), p.at(back, fs * .09, .1));
        var routes = new ArrayList<List<double[]>>();
        if (ahead <= back && !fromBelow) routes.add(List.of(p.at(back, fs * .09, up), p.at(back, side, up), target));
        double across = GLAND_RADIUS + .01 + FEED;
        for (double y : fromBelow ? new double[] {under} : up < 0 ? new double[] {under, over} : new double[] {over, under})
            routes.add(List.of(p.at(back, fs * .09, y), p.at(ahead, fs * .09, y), p.at(ahead, side, y), target));
        // A box over the glands' height fed from below: behind the case to the box's station, up behind it, across above the
        // glands and their leads, and up into the box's gland plate; where the route under would rise through a lead.
        if (fromBelow && up - .2 > across)
            routes.add(List.of(p.at(back, side, .1), p.at(back, side, up - .2), p.at(ahead, side, up - .2), target));
        // A box fed from below keeps both glands' leads clear the whole way out (EquipmentServicesTest: nothing on a lead).
        double reach = fromBelow ? 8 : CASE_WIDTH / 2 + SOCKET_OUT + GLAND_TIP + GLAND_ROOM;
        var rooms = List.of(p.box(-across, across, -reach, -CASE_WIDTH / 2, -across, across), p.box(-across, across, CASE_WIDTH / 2, reach, -across, across));
        var chosen = routes.getFirst();
        search:
        for (var route : routes) {
            var points = new ArrayList<>(start);
            points.addAll(route);
            for (int i = 1; i < points.size(); i++)
                for (var room : rooms)
                    if (crosses(points.get(i - 1), points.get(i), room)) continue search;
            chosen = route;
            break;
        }
        var points = new ArrayList<>(start);
        points.addAll(chosen);
        tube(mesh, points, true, true, material);
    }

    /** How far a conduit up into a terminal box stands inboard of the line of the case's glands, m. */
    private static final double LEAD_CLEAR = .2;
    /** A feed of this length or more, m, along the machine goes through its base. */
    private static final double LONG_FEED = 2;

    /**
     * A conduit through the machine's base: from the case's back down into the deck, and out of it again under {@code target}
     * and up to it, a gland at each entry. False, with nothing drawn, where no base lies under both.
     */
    private static boolean throughBase(Mesh mesh, ServiceSurface surface, Place p, double[] target, Material material) {
        double fs = -p.dataSide(), back = -CASE_DEPTH / 2 - FEED_OUT;
        double[] down = {0, -1, 0}, out = p.at(back, fs * .09, .1), under = {target[0], target[1] - .01, target[2]};
        var in = nearest(surface, out, down, MACHINE_MOUNT, BASE_REACH);
        var up = nearest(surface, under, down, MACHINE_MOUNT, BASE_REACH);
        if (in == null || up == null) return false;
        tube(mesh, List.of(p.at(-CASE_DEPTH / 2, fs * .09, .1), out, in), true, true, material);
        tube(mesh, List.of(up, target), true, true, material);
        for (var entry : List.of(in, up)) mesh.cylinder(Frame.of(new double[] {entry[0], 0, entry[2]}, 1, 1), 2 * FEED, entry[1], entry[1] + .03, 8, Material.BARE_STEELWORK);
        return true;
    }

    /** How far under a feed's end its machine's base may lie, m: a large turbine's shaft stands 3 m over its frame. */
    private static final double BASE_REACH = 6;

    /** Whether the segment from {@code a} to {@code b} passes through the box {x0, y0, z0, x1, y1, z1}. */
    private static boolean crosses(double[] a, double[] b, double[] box) {
        double t0 = 0, t1 = 1;
        for (int k = 0; k < 3; k++) {
            double d = b[k] - a[k];
            if (Math.abs(d) < 1e-12) {
                if (a[k] <= box[k] || a[k] >= box[k + 3]) return false;
                continue;
            }
            double u = (box[k] - a[k]) / d, v = (box[k + 3] - a[k]) / d;
            t0 = Math.max(t0, Math.min(u, v));
            t1 = Math.min(t1, Math.max(u, v));
            if (t0 >= t1) return false;
        }
        return true;
    }

    /** Sweep the conduit through its bends, in {@code material}. Only ends entering equipment overlap their mounting face. */
    static void tube(Mesh mesh, List<double[]> path, boolean insetStart, boolean insetEnd, Material material) {
        var points = new ArrayList<double[]>(path.size());
        for (var point : path)
            if (points.isEmpty() || SurfaceSection.distance(points.getLast(), point) > 1e-4) points.add(point);
        if (points.size() < 2) return;
        if (insetStart) {
            var first = points.getFirst();
            points.set(0, plus(first, scale(unit(sub(first, points.get(1))), FEED)));
        }
        if (insetEnd) {
            int last = points.size() - 1;
            var end = points.getLast();
            points.set(last, plus(end, scale(unit(sub(end, points.get(last - 1))), FEED)));
        }
        LineGeometry.tube(mesh, points, 2 * FEED, 6, material);
    }

    /**
     * The shell wrap is drawn leg by leg as straight prisms so its cells match the layout. The last arc leg feeds the
     * fitted turn onto the crown.
     */
    private static void shellFeedTube(Mesh mesh, List<double[]> points, boolean transformerEnd, Material material) {
        int approach = points.size() - (transformerEnd ? 4 : 2);
        for (int i = 1; i <= approach; i++) {
            var a = points.get(i - 1);
            var span = sub(points.get(i), a);
            double length = Math.sqrt(dot(span, span));
            if (length < 1e-6) continue;
            var axis = scale(span, 1 / length);
            var ref = Math.abs(axis[1]) < .9 ? new double[] {0, 1, 0} : new double[] {1, 0, 0};
            ref = unit(sub(ref, scale(axis, dot(axis, ref))));
            mesh.prism(new Frame(a, axis, ref), FEED, -FEED, length + FEED, 6, material);
        }
        tube(mesh, points.subList(approach, points.size()), true, transformerEnd, material);
    }

    private static double[] lo(double[] box) {
        return Arrays.copyOfRange(box, 0, 3);
    }

    private static double[] hi(double[] box) {
        return Arrays.copyOfRange(box, 3, 6);
    }

    private static Plan empty() {
        return new Plan(List.of(), null, null, List.of(), null, null);
    }

    private static Plan finish(
            Enclosure enclosure,
            SocketGeometry.Socket data,
            SocketGeometry.Socket power,
            Mesh mesh,
            Transform turn,
            double[] entry,
            Place place) {
        var a = turn.point(enclosure.low);
        var b = turn.point(enclosure.high);
        var turned =
                new Enclosure(
                        new double[] {Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.min(a[2], b[2])},
                        new double[] {Math.max(a[0], b[0]), Math.max(a[1], b[1]), Math.max(a[2], b[2])},
                        face(turn.direction(LineGeometry.step(enclosure.face))));
        var polygons = mesh.facets().stream().map(Mesh::whole).toList();
        return new Plan(
                List.of(turned),
                turn(data, turn),
                turn(power, turn),
                ServiceSurface.turn(polygons, turn),
                entry == null ? null : turn.point(entry),
                place.turn(turn));
    }

    private static SocketGeometry.Socket turn(SocketGeometry.Socket socket, Transform turn) {
        if (socket == null) return null;
        var p = turn.point(new double[] {socket.x(), socket.y(), socket.z()});
        return new SocketGeometry.Socket(
                p[0], p[1], p[2], face(turn.direction(LineGeometry.step(socket.face()))), false);
    }

    static int face(double[] n) {
        return n[0] > .5 ? 5 : n[0] < -.5 ? 4 : n[2] > .5 ? 3 : 2;
    }

    /** Whether {@code box} lies inside the frame, 10 mm in from its faces (a face on a frame face could fall to the cell outside). */
    private static boolean fits(EquipmentShape shape, double[] box) {
        int[] size = {shape.sizeX(), shape.sizeY(), shape.sizeZ()};
        for (int a = 0; a < 3; a++)
            if (box[a] < (a == 1 ? -1e-6 : .01) || box[a + 3] > size[a] - .01) return false;
        return true;
    }

    private static double[] mountingPoint(
            ServiceSurface surface,
            int axis,
            double[] wanted,
            int sign,
            Set<Material> materials,
            double centre) {
        try {
            return surface.ray(axis, wanted, sign, materials);
        } catch (IllegalArgumentException interrupted) {
            double best = Double.POSITIVE_INFINITY;
            double[] chosen = null;
            for (var polygon : surface.polygons) {
                if (!materials.contains(polygon.material())) continue;
                var v = polygon.positions();
                var n =
                        cross(
                                sub(Arrays.copyOfRange(v, 3, 6), Arrays.copyOfRange(v, 0, 3)),
                                sub(Arrays.copyOfRange(v, 6, 9), Arrays.copyOfRange(v, 0, 3)));
                if (sign * n[axis] < 1e-10) continue;
                var p = new double[3];
                for (int i = 0; i < v.length; i++) p[i % 3] += v[i] / polygon.size();
                double score = 0;
                for (int a = 0; a < 3; a++)
                    if (a != axis) score += DeterministicMath.pow(p[a] - wanted[a], 2);
                if (score < best) {
                    best = score;
                    chosen = p;
                }
            }
            if (chosen != null) {
                chosen[1] = wanted[1];
                return surface.rayNear(axis, chosen, sign, materials, chosen[axis]);
            }
            throw interrupted;
        }
    }

    /**
     * The room each nozzle's neck and flange take at its largest pipe, boxes {x0, y0, z0, x1, y1, z1} in the
     * frame: a column's nozzle takes what its place clears ({@link NozzleBore}), so a column has none.
     */
    static List<double[]> necks(EquipmentShape north) {
        // A plunger pump's nozzles also take what their place clears (NozzleBore searches its solid, this case in it).
        if (north.kind() == EquipmentShape.Kind.COLUMN || north.kind() == EquipmentShape.Kind.PLUNGER_PUMP) return List.of();
        var result = new ArrayList<double[]>();
        var t = north.transform();
        for (int k = 0; k < north.nozzles().size(); k++) {
            var nozzle = north.nozzles().get(k);
            double od = PipeSizes.outside(NozzleBore.largest(north, k));
            double flange = PipeSizes.flangeThickness(od) + PipeSizes.hub(od);
            var start = nozzle.base().clone();
            var collar = nozzle.face();
            collar[nozzle.axis()] -= nozzle.sign() * Math.min(flange, nozzle.length());
            result.add(neck(t.point(start), t.point(nozzle.face()), od / 2 + .01));
            result.add(neck(t.point(collar), t.point(nozzle.face()), PipeSizes.flange(od) / 2 + .01));
        }
        return List.copyOf(result);
    }

    /** The box round the segment {@code a} to {@code b} along one axis, {@code r} across it. */
    private static double[] neck(double[] a, double[] b, double r) {
        var box = new double[6];
        for (int i = 0; i < 3; i++) {
            boolean along = Math.abs(a[i] - b[i]) > 1e-9;
            box[i] = Math.min(a[i], b[i]) - (along ? 0 : r);
            box[i + 3] = Math.max(a[i], b[i]) + (along ? 0 : r);
        }
        return box;
    }

    /** Whether the box {@code b} ({x0, y0, z0, x1, y1, z1}) overlaps none of the {@code boxes}. */
    private static boolean clearOf(List<double[]> boxes, double[] b) {
        for (var z : boxes) {
            boolean overlaps = true;
            for (int i = 0; i < 3; i++) overlaps &= b[i] < z[i + 3] && b[i + 3] > z[i];
            if (overlaps) return false;
        }
        return true;
    }

    static List<double[]> clearances(EquipmentShape north, ProcessUnit unit) {
        var result = new ArrayList<double[]>();
        var climbs = unit == null ? List.<Access.Climb>of() : unit.ladders();
        for (var climb : climbs) {
            double[] b = {
                Double.POSITIVE_INFINITY,
                climb.base() - .1,
                Double.POSITIVE_INFINITY,
                Double.NEGATIVE_INFINITY,
                climb.top() + 1.8,
                Double.NEGATIVE_INFINITY
            };
            for (var corner : climb.footprint()) {
                var p = north.transform().point(new double[] {corner[0], 0, corner[1]});
                b[0] = Math.min(b[0], p[0] - .4);
                b[2] = Math.min(b[2], p[2] - .4);
                b[3] = Math.max(b[3], p[0] + .4);
                b[5] = Math.max(b[5], p[2] + .4);
            }
            result.add(b);
        }
        return List.copyOf(result);
    }
}
