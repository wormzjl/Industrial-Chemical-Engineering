package com.wormzjl.icheme.science.equipment;

import static com.wormzjl.icheme.science.equipment.Mesh.*;

import com.wormzjl.icheme.science.math.DeterministicMath;

import java.util.*;

/** Physical probe locations and the manual/built-in policy, shared by placement and drawing. */
public final class EquipmentInstruments {
    private EquipmentInstruments() {}

    public enum Quantity {
        PRESSURE,
        TEMPERATURE,
        FLOW,
        LEVEL,
        SPEED,
        /** A composition sensor's sample tap (batch 2026-12-01-control-system): a retractable lance into the liquid. */
        COMPOSITION
    }

    public record Probe(
            String id,
            Quantity quantity,
            double[] centre,
            double[] tap,
            double[] normal,
            boolean top,
            boolean manual,
            boolean display,
            double[] tip,
            double[] bracket) {
        public Probe {
            Objects.requireNonNull(id);
            Objects.requireNonNull(quantity);
            centre = centre.clone();
            tap = tap.clone();
            normal = normal.clone();
            tip = tip == null ? null : tip.clone();
            bracket = bracket == null ? null : bracket.clone();
        }

        @Override
        public double[] centre() {
            return centre.clone();
        }

        @Override
        public double[] tap() {
            return tap.clone();
        }

        @Override
        public double[] normal() {
            return normal.clone();
        }

        @Override
        public double[] tip() {
            return tip == null ? null : tip.clone();
        }

        @Override
        public double[] bracket() {
            return bracket == null ? null : bracket.clone();
        }

        public int face() {
            return EquipmentServices.face(normal);
        }

        public double depth() {
            return tip == null ? .12 : Math.sqrt(dot(sub(tip, tap), sub(tip, tap)));
        }

        /** The one electrical entry datum used by the head and its protected short surface drop. */
        public double[] entry() {
            var right = cross(new double[] {0, 1, 0}, normal);
            double offset = quantity == Quantity.LEVEL ? .080 : .060;
            return plus(
                    centre,
                    plus(
                            scale(right, offset),
                            top
                                    ? plus(new double[] {0, -.115, 0}, scale(normal, -.025))
                                    : scale(normal, -.065)));
        }

        Probe turn(Transform t) {
            return new Probe(
                    id,
                    quantity,
                    t.point(centre),
                    t.point(tap),
                    t.direction(normal),
                    top,
                    manual,
                    display,
                    tip == null ? null : t.point(tip),
                    bracket == null ? null : t.point(bracket));
        }
    }

    public record Reservation(String id, String purpose, double[] low, double[] high) {
        public Reservation {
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
    }

    public record Plan(List<Probe> probes, List<Reservation> reserved) {
        public Plan {
            probes = List.copyOf(probes);
            reserved = List.copyOf(reserved);
        }
    }

    public static boolean automatic(EquipmentShape.Kind kind) {
        return kind.mover()
                || switch (kind) {
                    case COLUMN,
                                    EXCHANGER,
                                    // A desalter's pressure, temperature and level come with it (owner, 2026-11-27: "built-in P, T,
                                    // level, optional PSV"); its safety valve stays a fitting on its reserved flange.
                                    DESALTER,
                                    KETTLE,
                                    // A shell boiler's drum pressure and level come with it, as its alarms and channels do (batch
                                    // 2026-12-09-boiler-revision, D4); its safety valve stays a fitting on its own place.
                                    SHELL_BOILER,
                                    AIR_COOLER,
                                    VERTICAL_HEATER,
                                    CABIN_HEATER,
                                    STEAM_TURBINE,
                                    MOTOR,
                                    GENERATOR ->
                            true;
                    default -> false;
                };
    }

    public static Plan of(EquipmentShape shape) {
        return ShapeRasterizer.instruments(shape);
    }

    private static final Set<Material> BODY = Set.of(Material.HEAD, Material.SHELL);
    /**
     * A drum's body where the probes' taps stand (batch 2026-12-09-boiler-revision, D4): a shell boiler's shell is drawn in its
     * cladding ({@link Material#CLADDING}), which {@link #BODY} misses.
     */
    private static final Set<Material> CLAD_BODY = Set.of(Material.HEAD, Material.SHELL, Material.CLADDING);
    /** A boiler's pressure head's offset from the shell's axis across its top, m: clear of the manway's cover and a riser on the axis. */
    static final double BOILER_PT_OFFSET = .40;

    static Plan build(EquipmentShape shape, List<Polygon> nativePolys, ProcessUnit unit) {
        var north = ServiceSurface.north(shape);
        var toNorth = ServiceSurface.between(shape.transform(), north.transform());
        var turn = ServiceSurface.between(north.transform(), shape.transform());
        var surface = new ServiceSurface(ServiceSurface.turn(nativePolys, toNorth));
        var points = new ArrayList<Probe>();
        var reserved = new ArrayList<Reservation>();
        double d = shape.diameter();
        var kind = shape.kind();
        // The policy: a kind whose instruments come with it has no probe the accessory wrench fits.
        boolean manual = !automatic(kind);
        switch (kind) {
            case DRUM, DESALTER -> {
                var b = surface.bounds(BODY);
                double cx = (b[0] + b[3]) / 2, cz = (b[2] + b[5]) / 2;
                if (!shape.orientation().horizontal()) {
                    double r = Math.max(.30, Math.min(.3 * d / 2, 1.05));
                    points.add(
                            top(
                                    surface,
                                    "pressure_top",
                                    Quantity.PRESSURE,
                                    cx - r,
                                    cz - r,
                                    new double[] {0, 0, -1},
                                    cx,
                                    cz,
                                    d / 2,
                                    manual));
                    points.add(
                            top(
                                    surface,
                                    "temperature_top",
                                    Quantity.TEMPERATURE,
                                    cx + r,
                                    cz - r,
                                    new double[] {0, 0, -1},
                                    cx,
                                    cz,
                                    d / 2,
                                    manual));
                    points.add(
                            top(
                                    surface,
                                    "level_body",
                                    Quantity.LEVEL,
                                    cx,
                                    cz - r,
                                    new double[] {0, 0, -1},
                                    cx,
                                    cz,
                                    d / 2,
                                    manual));
                    // The sample tap: on the front, low on the shell, in the liquid and within reach from the ground.
                    if (kind == EquipmentShape.Kind.DRUM) {
                        var shell = surface.bounds(Set.of(Material.SHELL));
                        double low = shell[1] + Math.min(.6, .25 * (shell[4] - shell[1]));
                        var candidates = new ArrayList<double[]>();
                        for (double y = low; y <= (shell[1] + shell[4]) / 2; y += .25)
                            for (double dx : new double[] {0, .25 * d, -.25 * d}) candidates.add(new double[] {cx + dx, y, 0});
                        sample(surface, 2, -1, candidates, EquipmentServices.clearances(north, unit), manual).ifPresent(points::add);
                    }
                    for (int i = 0; i < 2; i++) {
                        double pad = Math.min(r, .16 * d),
                                half = Math.min(.5, .175 * d),
                                x = cx + (i == 0 ? -pad : pad),
                                z = cz + 1.2 * pad;
                        if (i == 1 && Math.floor(x) == Math.floor(cx - pad)) {
                            // Both flanges in one cell (a drum 3 m across, batch 2026-11-11-gas-blanketing): the safety valve's
                            // takes the next free roof cell, beside the first, clear of the top nozzles and the probes, with
                            // its foot at least a quarter metre inside the roof's edge. A drum with none keeps the flange in the first one's cell,
                            // where the safety valve finds no room (ReliefValveGeometry).
                            double fx = Math.floor(cx - pad) + .5, fz = Math.floor(z) + .5;
                            var nozzles = new ArrayList<double[]>();
                            for (var nozzle : north.nozzles()) {
                                var at = north.transform().point(nozzle.base());
                                if (at[1] > (b[1] + b[4]) / 2) nozzles.add(at);
                            }
                            double[] found = null;
                            for (double[] step : new double[][] {{1, 0}, {-1, 0}, {0, 1}, {1, 1}, {-1, 1}, {1, -1}, {-1, -1}, {0, -1}}) {
                                double px = fx + step[0], pz = fz + step[1];
                                double ex = px - cx, ez = pz - cz, reach = d / 2 - .25;
                                if (reach < 0 || ex * ex + ez * ez > reach * reach) continue;
                                boolean busy = false;
                                for (var at : nozzles) busy |= Math.floor(at[0]) == Math.floor(px) && Math.floor(at[2]) == Math.floor(pz);
                                for (var probe : points) {
                                    double qx = probe.tap()[0] - px, qz = probe.tap()[2] - pz;
                                    busy |= qx * qx + qz * qz < .25;
                                }
                                if (busy) continue;
                                found = new double[] {px, pz};
                                break;
                            }
                            if (found != null) {
                                x = found[0];
                                z = found[1];
                            }
                        }
                        var tap = surface.ray(1, new double[] {x, 0, z}, 1, BODY);
                        var lo = plus(tap, new double[] {-half, .08, -half});
                        reserved.add(
                                new Reservation(
                                        i == 0 ? "F1" : "F2",
                                        i == 0 ? "Gas blanketing valve" : "PSV",
                                        lo,
                                        plus(lo, new double[] {2 * half, 1.5, 2 * half})));
                    }
                } else {
                    double length = shape.tangentLength();
                    boolean boot = shape.boot();
                    boolean desalter = kind == EquipmentShape.Kind.DESALTER;
                    double[] positions = {
                        cz + (boot ? .03 : -.2) * length,
                        cz + (boot ? .16 : 0) * length,
                        cz + (boot ? .28 : .2) * length
                    };
                    // A desalter's probes stand clear of its transformers (batch 2026-11-16-solute-reaction-system, WP6).
                    if (desalter) {
                        var shares = DesalterDesign.probeStations(length);
                        for (int k = 0; k < 3; k++) positions[k] = cz + shares[k] * length;
                    }
                    // The two top flanges on the crown line, one at each end of the drum, outside its nozzles and the probe row
                    // between them (owner, 2026-11-11: "these 2 should be placed on top of drums"; of the first place, beside a
                    // probe at mid-drum, "this location is not good"): the gas blanketing valve's at the rear, the safety valve's
                    // at the front. Each at the outermost cell centre the drum's top still carries (at most a tenth of the
                    // diameter past the tangent line) that stands a cell from every top nozzle and half a cell from every
                    // probe station; an end with no such station reserves none.
                    double half = Math.min(.5, .175 * d);
                    var busy = new ArrayList<Double>();
                    for (var nozzle : north.nozzles()) {
                        var at = north.transform().point(nozzle.base());
                        if (at[1] > (b[1] + b[4]) / 2) busy.add(at[2]);
                    }
                    // A desalter runs full of liquid: no gas blanketing valve, its safety valve's flange alone.
                    for (int i = desalter ? 1 : 0; i < 2; i++) {
                        int inward = i == 0 ? -1 : 1;
                        double end = cz - inward * .5 * length, station = Double.NaN;
                        double z = i == 0 ? Math.floor(end + .1 * d - .5) + .5 : Math.ceil(end - .1 * d - .5) + .5;
                        search:
                        for (; i == 0 ? z > cz : z < cz; z += inward) {
                            for (double o : busy) if (Math.abs(o - z) < 1 - 1e-9) continue search;
                            for (double o : positions) if (Math.abs(o - z) < .5) continue search;
                            station = z;
                            break;
                        }
                        if (Double.isNaN(station)) continue;
                        var tap = surface.ray(1, new double[] {cx, 0, station}, 1, BODY);
                        var lo = plus(tap, new double[] {-half, .08, -half});
                        reserved.add(new Reservation(i == 0 ? "F1" : "F2", i == 0 ? "Gas blanketing valve" : "PSV", lo, plus(lo, new double[] {2 * half, 1.5, 2 * half})));
                    }
                    for (int i = 0; i < 3; i++)
                        points.add(
                                top(
                                        surface,
                                        i == 0
                                                ? "pressure_top"
                                                : i == 1 ? "temperature_top" : "level_body",
                                        i == 0
                                                ? Quantity.PRESSURE
                                                : i == 1 ? Quantity.TEMPERATURE : Quantity.LEVEL,
                                        cx,
                                        positions[i],
                                        new double[] {1, 0, 0},
                                        cx,
                                        cz,
                                        d / 2,
                                        manual));
                    // The sample tap: on the side the heads face, below the drum's axis, in the liquid.
                    if (kind == EquipmentShape.Kind.DRUM) {
                        double axisY = surface.ray(1, new double[] {cx, 0, cz}, 1, BODY)[1] - d / 2;
                        var candidates = new ArrayList<double[]>();
                        for (double share : new double[] {-.3, .3, -.15, .15, 0, -.4, .4})
                            candidates.add(new double[] {0, axisY - .25 * d, cz + share * length});
                        sample(surface, 0, 1, candidates, EquipmentServices.clearances(north, unit), manual).ifPresent(points::add);
                    }
                    if (north.bootPlace() != null) {
                        var bootPlace = north.bootPlace();
                        var axis =
                                north.transform()
                                        .point(
                                                new double[] {
                                                    north.axis(), bootPlace.station(), north.axis()
                                                });
                        var p =
                                top(
                                        surface,
                                        "level_boot",
                                        Quantity.LEVEL,
                                        axis[0],
                                        axis[2],
                                        new double[] {1, 0, 0},
                                        cx,
                                        cz,
                                        d / 2,
                                        manual);
                        var tip =
                                north.transform()
                                        .point(
                                                new double[] {
                                                    north.axis()
                                                            - d / 2
                                                            - bootPlace.length()
                                                            - bootPlace.diameter() / 4,
                                                    bootPlace.station(),
                                                    north.axis()
                                                });
                        tip[1] += .2;
                        points.add(
                                new Probe(
                                        p.id,
                                        p.quantity,
                                        p.centre,
                                        p.tap,
                                        p.normal,
                                        true,
                                        manual,
                                        true,
                                        tip,
                                        null));
                    }
                }
            }
            case TANK -> {
                double a = FloatingRoofParts.Plan.of(d, (int) shape.tangentLength()).a(), r = d / 2;
                for (int i = 0; i < 3; i++) {
                    double x = a + (i == 0 ? -.3 : i == 1 ? .3 : -.85), y = i == 2 ? 1.35 : .8;
                    var tap =
                            surface.ray(
                                    2,
                                    north.transform().point(new double[] {x, y, 0}),
                                    -1,
                                    Set.of(Material.SHELL));
                    var centre = plus(tap, new double[] {0, 0, -.16});
                    points.add(
                            new Probe(
                                    i == 0
                                            ? "pressure_bottom"
                                            : i == 1 ? "temperature_bottom" : "level_body",
                                    i == 0
                                            ? Quantity.PRESSURE
                                            : i == 1 ? Quantity.TEMPERATURE : Quantity.LEVEL,
                                    centre,
                                    tap,
                                    new double[] {0, 0, -1},
                                    false,
                                    true,
                                    true,
                                    null,
                                    null));
                }
                // The sample tap: at the grade-level service area, beside the other taps.
                sample(surface, 2, -1, List.of(north.transform().point(new double[] {a + .85, .8, 0})), List.of(), true)
                        .ifPresent(points::add);
            }
            case SPHERE -> {
                var p = SphereDesign.Plan.of(d, shape.support());
                double y = p.level() + Access.DECK, r = p.rp() + .085;
                var zones = EquipmentServices.clearances(north, unit);
                // The sample tap (batch 2026-12-01-control-system): a sphere's low shell cannot be reached, so its
                // composition sensor is a dip probe on the top platform, beside its other heads, at the platform's side.
                String[] ids = {"pressure_top", "temperature_top", "level_body", "sample_tap"};
                Quantity[] kinds = {Quantity.PRESSURE, Quantity.TEMPERATURE, Quantity.LEVEL, Quantity.COMPOSITION};
                double[] preferred = {-Math.PI / 4, -3 * Math.PI / 4, -Math.PI / 2, 0};
                for (int index = 0; index < ids.length; index++) {
                    int which = index;
                    var angles = new ArrayList<Double>();
                    for (int i = 0; i < 72; i++) angles.add(i * Math.PI / 36);
                    angles.sort(
                            Comparator.comparingDouble(
                                    a ->
                                            Math.abs(
                                                    DeterministicMath.atan2(
                                                            DeterministicMath.sin(
                                                                    a - preferred[which]),
                                                            DeterministicMath.cos(
                                                                    a - preferred[which])))));
                    boolean found = false;
                    for (double angle : angles) {
                        var n =
                                new double[] {
                                    DeterministicMath.cos(angle), 0, DeterministicMath.sin(angle)
                                };
                        var centre =
                                north.transform()
                                        .point(
                                                new double[] {
                                                    p.a() + r * n[0], y + .85, p.a() + r * n[2]
                                                });
                        if (points.stream()
                                .anyMatch(
                                        q ->
                                                dot(sub(q.centre, centre), sub(q.centre, centre))
                                                        < .49)) continue;
                        if (surface.overlaps(
                                        sub(centre, new double[] {.17, .15, .17}),
                                        plus(centre, new double[] {.17, .15, .17}),
                                        Set.of(Material.HEAD, Material.GRATING))
                                || !ServiceSurface.clear(centre, zones)) continue;
                        try {
                            var edge =
                                    north.transform()
                                            .point(
                                                    new double[] {
                                                        p.a() + (p.rp() - .06) * n[0],
                                                        y,
                                                        p.a() + (p.rp() - .06) * n[2]
                                                    });
                            var bracket = surface.ray(1, edge, 1, Set.of(Material.GRATING));
                            if (Math.abs(bracket[1] - edge[1]) > 1e-7) continue;
                            var tap = surface.ray(1, centre, 1, BODY);
                            double[] tip =
                                    kinds[index] == Quantity.TEMPERATURE || kinds[index] == Quantity.COMPOSITION
                                            ? plus(
                                                    surface.ray(1, centre, -1, BODY),
                                                    new double[] {0, .2, 0})
                                            : null;
                            points.add(
                                    new Probe(
                                            ids[index],
                                            kinds[index],
                                            centre,
                                            tap,
                                            neg(n),
                                            true,
                                            true,
                                            true,
                                            tip,
                                            bracket));
                            found = true;
                            break;
                        } catch (IllegalArgumentException unavailable) {
                            /* Try another point on the actual platform rim. */
                        }
                    }
                    // A sphere with no clear place for the sample tap has none: its three heads are required, the tap is not.
                    if (!found && kinds[index] != Quantity.COMPOSITION)
                        throw new IllegalArgumentException(
                                "No clear top-platform instrument position for " + ids[index]);
                }
            }
            case SHELL_BOILER -> boilerProbes(shape, north, surface, points, manual);
            case KETTLE -> {
                // A kettle in steam service is a boiler's drum (D4); a reboiler's shell has none.
                if (shape.steamService()) boilerProbes(shape, north, surface, points, manual);
            }
            case EXCHANGER -> {
                for (var port : north.nozzles()) {
                    var axis =
                            plus(
                                    north.transform().point(port.face()),
                                    scale(north.transform().direction(port.direction()), -.28));
                    var tap = surface.ray(0, axis, 1, Set.of(Material.PIPE));
                    points.add(
                            new Probe(
                                    "temperature_" + port.role().name().toLowerCase(Locale.ROOT),
                                    Quantity.TEMPERATURE,
                                    plus(tap, new double[] {.18, 0, 0}),
                                    tap,
                                    new double[] {1, 0, 0},
                                    false,
                                    false,
                                    // The transmitter head every other instrument has (owner, 2026-11-17), not a blind cap.
                                    true,
                                    axis,
                                    null));
                }
            }
            default -> {}
        }
        var reserves = new ArrayList<Reservation>();
        for (var r : reserved) {
            var a = turn.point(r.low);
            var b = turn.point(r.high);
            reserves.add(
                    new Reservation(
                            r.id,
                            r.purpose,
                            new double[] {
                                Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.min(a[2], b[2])
                            },
                            new double[] {
                                Math.max(a[0], b[0]), Math.max(a[1], b[1]), Math.max(a[2], b[2])
                            }));
        }
        return new Plan(points.stream().map(p -> p.turn(turn)).toList(), reserves);
    }

    /**
     * A composition sensor's sample tap on the shell (batch 2026-12-01-control-system; owner, 2026-12-01: the retractable
     * lance, "Side, in the liquid"): the first of {@code candidates} where the ray along {@code axis} from the {@code sign}
     * side meets the shell and the lance stands clear of {@code zones}. The head stands a lance's length out
     * ({@link InstrumentGeometry#LANCE}), facing outward, and its probe tip reaches into the liquid. None where no candidate
     * is clear.
     */
    private static Optional<Probe> sample(
            ServiceSurface surface, int axis, int sign, List<double[]> candidates, List<double[]> zones, boolean manual) {
        var normal = new double[3];
        normal[axis] = sign;
        for (var at : candidates) {
            double[] tap;
            try {
                tap = surface.ray(axis, at, sign, Set.of(Material.SHELL));
            } catch (IllegalArgumentException outside) {
                continue;
            }
            var centre = plus(tap, scale(normal, InstrumentGeometry.LANCE));
            if (!ServiceSurface.clear(centre, zones) || !ServiceSurface.clear(plus(tap, scale(normal, .15)), zones)) continue;
            return Optional.of(
                    new Probe(
                            "sample_tap",
                            Quantity.COMPOSITION,
                            centre,
                            tap,
                            normal,
                            false,
                            manual,
                            true,
                            plus(tap, scale(normal, -InstrumentGeometry.LANCE_DEPTH)),
                            null));
        }
        return Optional.empty();
    }

    private static Probe top(
            ServiceSurface surface,
            String id,
            Quantity quantity,
            double x,
            double z,
            double[] normal,
            double cx,
            double cz,
            double radius,
            boolean manual) {
        return top(surface, id, quantity, x, z, normal, cx, cz, radius, manual, BODY);
    }

    private static Probe top(
            ServiceSurface surface,
            String id,
            Quantity quantity,
            double x,
            double z,
            double[] normal,
            double cx,
            double cz,
            double radius,
            boolean manual,
            Set<Material> body) {
        var head = new double[] {x, 0, z};
        double[] tap;
        try {
            tap = surface.ray(1, head, 1, body);
        } catch (IllegalArgumentException outside) {
            double dx = x - cx,
                    dz = z - cz,
                    length = Math.sqrt(dx * dx + dz * dz),
                    scale = Math.min(1, .68 * radius / length);
            tap = surface.ray(1, new double[] {cx + dx * scale, 0, cz + dz * scale}, 1, body);
        }
        // Small heads use a supported short process extension to keep the three readouts apart.
        head[1] = tap[1] + .55;
        double[] tip =
                quantity == Quantity.TEMPERATURE
                        ? plus(surface.ray(1, tap, -1, body), new double[] {0, .20, 0})
                        : null;
        return new Probe(id, quantity, head, tap, normal, true, manual, true, tip, null);
    }

    /**
     * A boiler drum's two probes (batch 2026-12-09-boiler-revision, D4): a shell boiler's, or a kettle's in steam service. The
     * pressure transmitter on the shell's top toward the front, {@link #BOILER_PT_OFFSET} to the +x side of the axis, facing
     * out that way; the level transmitter on the -x side at the drum's normal level ({@link
     * com.wormzjl.icheme.science.fluid.network.BoilerLaws#level}), on the same station. The station: a shell boiler's manway
     * row, between the feedwater and the steam (its rows, {@link ShellBoilerDesign#rows}); a kettle's first row beside its
     * steam outlet, toward the front first, that is on the shell's crown and clear of the safety valve's place, else the
     * steam outlet's row. Taps on the shell or its cladding ({@link #CLAD_BODY}).
     */
    private static void boilerProbes(EquipmentShape shape, EquipmentShape north, ServiceSurface surface, List<Probe> points, boolean manual) {
        boolean boiler = shape.kind() == EquipmentShape.Kind.SHELL_BOILER;
        double d = boiler ? shape.diameter() : com.wormzjl.icheme.science.equipment.design.UnitRatings.kettleShell(shape.diameter()), r = d / 2;
        double bottom = boiler ? ShellBoilerDesign.SADDLE : shape.support(), ax = ProcessUnit.centre(r);
        var t = north.transform();
        double station;
        if (boiler) station = ShellBoilerDesign.rows(shape.boilerHeater(), shape.tangentLength())[1];
        else {
            double steam = Double.NaN;
            for (var nozzle : north.nozzles()) if (nozzle.role() == EquipmentShape.Role.VAPOUR_OUTLET) steam = nozzle.base()[2];
            var foot = KettleDesign.reliefFoot(north);
            station = steam;
            for (double step : new double[] {-1, 1, -2, 2}) {
                double z = steam + step;
                var crown = t.point(new double[] {ax, 0, z});
                double top = t.point(new double[] {ax, bottom + d, z})[1];
                double[] hit;
                try {
                    hit = surface.ray(1, crown, 1, CLAD_BODY);
                } catch (IllegalArgumentException outside) {
                    continue;
                }
                if (hit[1] < top - .05) continue;
                if (foot != null && Math.abs(foot[0] - crown[0]) + Math.abs(foot[2] - crown[2]) < .5) continue;
                station = z;
                break;
            }
        }
        var centre = t.point(new double[] {ax, 0, station});
        var out = t.direction(new double[] {1, 0, 0});
        var head = t.point(new double[] {ax + BOILER_PT_OFFSET, 0, station});
        points.add(top(surface, "pressure_top", Quantity.PRESSURE, head[0], head[2], new double[] {out[0], 0, out[2]}, centre[0], centre[2], r, manual, CLAD_BODY));
        var geometry = north.fluidGeometry();
        double level = bottom + geometry.heightAt(com.wormzjl.icheme.science.fluid.network.BoilerLaws.level(geometry));
        var side = t.direction(new double[] {-1, 0, 0});
        int axis = Math.abs(side[0]) > .5 ? 0 : 2, sign = side[axis] > 0 ? 1 : -1;
        var tap = surface.ray(axis, t.point(new double[] {ax, level, station}), sign, CLAD_BODY);
        var normal = new double[3];
        normal[axis] = sign;
        points.add(new Probe("level_body", Quantity.LEVEL, plus(tap, scale(normal, .16)), tap, normal, false, manual, true, null, null));
    }
}
