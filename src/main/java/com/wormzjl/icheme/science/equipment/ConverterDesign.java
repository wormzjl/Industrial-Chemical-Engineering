package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.Mesh.Frame;
import com.wormzjl.icheme.science.equipment.Mesh.Material;
import com.wormzjl.icheme.science.math.DeterministicMath;

import java.util.List;

/**
 * A fluid converter (batch 2026-11-12-fluid-conversion, {@code FLUID_CONVERSION_PLAN.md} 3.1; owner decisions D1, D4, D7):
 * two tanks of one size on a common slab, the Forge fluid's on the left and the process fluid's on the right as the
 * constructor sees them, joined through the middle of the bay between them by a straight transfer line through a flow
 * meter, with the controller's cabinet in the bay in front of the meter. Its {@code diameter} is each tank's width, 1 to
 * 20 m in whole metres, its {@code tangentLength} each tank's height, 2 to 24 m; the process tank holds
 * {@code π D²/4 · H} ({@link #volume}), the Forge tank the same, and the converter passes at most one tank in 1000 s of
 * process time ({@link #rate}).
 *
 * <p>The two tanks read apart by shape and finish (owner 2026-11-12: "forge drum and IChemE drum needs to clearly
 * distinguish from each other"). The Forge tank is a square sectional panel tank, a block-world tank: bare steel panels
 * on painted seams, corner posts and a base frame, a flat roof with a hatch, the Forge fluid's square flanged port low on
 * its front with its face on a block face. The process tank is a round painted vessel with its nozzles on its back: on a
 * liquid converter from {@link #FLOATING_ROOF} across the storage tank's external floating-roof tank, drawn by the tank's
 * own builder ({@link FloatingRoofParts#floatingRoofTank}; its roof floats on the process tank's level as a storage tank's does),
 * smaller an atmospheric shell under a cone roof with an open vent at its apex; either with the optional level gauge's
 * place on its front ({@link #gauge}); on a gas converter a pressure vessel on a skirt under a 2:1 head with stiffening
 * rings, and on its apex a flanged stub where a pressure safety valve mounts (owner 2026-11-12: "for gas variant, a PSV
 * needs to be installable"). From {@link #WALKED_ROOF} across a player climbs to the roofs ({@link #access}).
 */
final class ConverterDesign extends UnitDesign {
    /**
     * The slab's thickness and its margin beyond the shells, m (a floating-roof tank's ringwall's: a bottom nozzle's largest
     * neck stands clear of it); the free width between the two shells, m.
     */
    static final double SLAB = .15, MARGIN = .25;
    /** The cabinet's half width, depth and top over the slab at scale 1, m. */
    static final double CABINET = .5, CABINET_DEPTH = .5, CABINET_TOP = 1.9;
    /** The process time in which the converter passes one tank at its rated flow, s. */
    static final double TURNOVER = 1000;

    private final boolean gas;

    ConverterDesign(boolean gas) {
        // Layout 2: the standard service case (K-A, batch 2026-12-01-equipment-visual-refinements). A liquid converter's
        // layout 3: its process tank from 4 m is the floating-roof tank (same batch); layout 4: the slab reaches under that
        // tank's ladder (batch 2026-12-03-performance-mod-compat, posted-case follow-up).
        // Layout 5 (liquid) and 3 (gas): the closed service conduit joints (34a2b899b, batch 2026-12-04-test-world-pump-control).
        // Layout 6 (liquid) and 4 (gas): the ladder, roof rails and ways over of {@link #access} in place of the catwalk
        // (batch 2026-12-22-model-texture-review, structural faults). No nozzle moved.
        super(new Sizes(1, 20, 1,
                2, 24,
                0, 0,
                Orientation.VERTICAL, "converter.diameter", null, null, false,
                gas ? 4 : 6));
        this.gas = gas;
    }

    /**
     * The least process tank a liquid converter draws as the storage tank's external floating-roof tank, m: the storage
     * tank's least ({@link TankDesign}; owner 2026-12-01: "Floating roof from 4 m"). A smaller one keeps its cone roof.
     */
    static final double FLOATING_ROOF = 4;

    /** Whether a converter of {@code diameter} m, liquid unless {@code gas}, draws its process tank as a floating-roof tank. */
    static boolean floatingRoof(double diameter, boolean gas) {
        return !gas && diameter >= FLOATING_ROOF;
    }

    /**
     * A floating-roof converter's process tank ({@link FloatingRoofParts#floatingRoofTank}): on the slab at the process tank's axis,
     * its access (climb, gauger's platform, rolling ladder's hinge) on its outer side (+x), away from the transfer line and the
     * catwalk in the bay; no ring walkway, which would reach past the slab in front and behind.
     */
    static FloatingRoofParts.Plan tank(double diameter, double shell) {
        double r = diameter / 2, a = ProcessUnit.centre(r + MARGIN);
        return FloatingRoofParts.Plan.standing(diameter, (int) shell, a + Math.ceil(diameter) + bay(diameter), a, SLAB, 0);
    }

    /** One tank's volume, m³: its shell's cylinder. */
    static double volume(double diameter, double shell) {
        return Math.PI * diameter * diameter / 4 * shell;
    }

    /** The converter's rated flow, L per second of process time: one tank in {@link #TURNOVER}. */
    static double rate(double diameter, double shell) {
        return rated(volume(diameter, shell));
    }

    /** The rated flow of a process tank of {@code volume} m³, L per second of process time. */
    static double rated(double volume) {
        return 1000 * volume / TURNOVER;
    }

    @Override
    public boolean fixedProportions() {
        return true;
    }

    /** A new converter's shells: 1.2 D, within their range. */
    @Override
    public int defaultLength(double size) {
        return Math.max(minLength(size), Math.min(maxLength(size), (int) Math.round(1.2 * size)));
    }

    @Override
    public Line held(EquipmentShape shape) {
        return new Line("converter.held", whole(volume(shape.diameter(), shape.tangentLength())), whole(rate(shape.diameter(), shape.tangentLength())));
    }

    @Override
    public List<Line> datasheet(EquipmentShape shape) {
        double d = shape.diameter(), h = shape.tangentLength();
        return List.of(new Line("converter", size(d), (int) h, whole(volume(d, h))), new Line("converter.rate", whole(rate(d, h))));
    }

    /** The free width between the two shells, whole metres: 2 m between the smallest tanks, 6 m from 16 m across. */
    static int bay(double diameter) {
        return (int) ProcessUnit.clamp(Math.round(.25 * diameter) + 2, 2, 6);
    }

    /** The cabinet's scale: from 0.55 of its drawn size beside the smallest tanks to 1.7 beside the largest. */
    static double cabinet(double diameter) {
        return ProcessUnit.clamp(.45 + .1 * diameter, .55, 1.7);
    }

    /**
     * The optional level gauge's place on a liquid converter's process tank: its column's axis (x, z) in the unit's frame,
     * on the front, 0.7 of the radius outboard of the middle, a gauge's stand-off from the shell.
     */
    static double[] gauge(double diameter) {
        double r = diameter / 2, a = ProcessUnit.centre(r + MARGIN), o = .7 * r, rho = r + GAUGE_OUT;
        return new double[]{a + Math.ceil(diameter) + bay(diameter) + o, a - Math.sqrt(rho * rho - o * o)};
    }

    /**
     * The optional level gauge's place on a liquid converter's process tank (W3, plan D11), kind-neutral: at {@link #gauge},
     * facing the front, its chamber from 0.3 m over the slab to 0.2 m under the shell's top, ticked over the tank's floor.
     */
    static GaugePlace gaugePlace(double diameter, double shell) {
        double r = diameter / 2, a = ProcessUnit.centre(r + MARGIN);
        var g = gauge(diameter);
        return new GaugePlace(g[0], g[1], new double[]{0, 0, -1}, a + Math.ceil(diameter) + bay(diameter), a, r, SLAB, SLAB + .3, SLAB + shell - .2, SLAB, shell - .5);
    }

    /** The level gauge's column off the shell, m. */
    static final double GAUGE_OUT = .5;

    /**
     * The rows from the process tank's node (its lowest inside cell) to the cell of its hidden high contact (batch
     * 2026-11-12-fluid-conversion, W3): the top row inside its shell, at least one row up.
     */
    static int rise(double diameter, double shell, boolean gas) {
        double base = gas ? SLAB + skirt(diameter) : SLAB;
        return Math.max(1, (int) Math.floor(base + shell - .5) - (int) Math.floor(base + .01));
    }

    /** A gas converter's apex stub's top (plan D9): the safety valve's inlet flange, {x, y, z} in the unit's frame. */
    static double[] reliefFoot(double diameter, double shell) {
        double r = diameter / 2, a = ProcessUnit.centre(r + MARGIN), crown = SLAB + skirt(diameter) + shell + r / 2;
        return new double[]{a + Math.ceil(diameter) + bay(diameter), crown + ProcessUnit.clamp(.3 * r, .15, .3) + .05, a};
    }

    /**
     * A gas converter's gas blanketing valve's foot (W3): on the 2:1 head a cell in front of the apex, {x, y, z} in the unit's
     * frame; null where that point lies outside 0.8 of the radius (a vessel under 2.5 m across takes none).
     */
    static double[] blanketFoot(double diameter, double shell) {
        double r = diameter / 2, a = ProcessUnit.centre(r + MARGIN), top = SLAB + skirt(diameter) + shell, rho = 1;
        if (rho > .8 * r) return null;
        return new double[]{a + Math.ceil(diameter) + bay(diameter), top + r / 2 * Math.sqrt(1 - rho * rho / (r * r)), a - rho};
    }

    /** The skirt under a gas converter's vessels, m. */
    static double skirt(double diameter) {
        return ProcessUnit.clamp(.25 * diameter, .4, 1.5);
    }

    @Override
    void build(ProcessUnit u) {
        double d = u.shape.diameter(), h = u.shape.tangentLength(), r = d / 2;
        double a = ProcessUnit.centre(r + MARGIN), xl = a, xr = a + Math.ceil(d) + bay(d), zc = a, xm = (xl + xr) / 2;
        int n = u.mesh.detail().sides(Math.max(12, 4 * (int) Math.ceil(.75 * Math.PI * d)));
        double pipe = ProcessUnit.clamp(.03 + .02 * d, .05, .2);
        var floating = floatingRoof(d, gas) ? tank(d, h) : null;
        // The slab: under both tanks and the bay between them, and on a floating-roof tank's side under its ladder's climb
        // zone, so the player stands at the ladder's foot (on the slab) to climb it.
        double slabEnd = xr + r + (floating == null ? MARGIN : Math.max(MARGIN, Access.STANDOFF + Access.Climb.REACH));
        u.box(new double[]{xl - r - MARGIN, 0, zc - r - MARGIN}, new double[]{slabEnd, SLAB, zc + r + MARGIN}, Material.CONCRETE, true);
        double base = gas ? SLAB + skirt(d) : SLAB, top = base + h;
        panelTank(u, xl, zc, r, top);
        if (floating != null) {
            // The storage tank's own builder: its shell, access and client-drawn roof, with the converter's gauge place.
            var g = gaugePlace(d, h);
            FloatingRoofParts.floatingRoofTank(u, floating, false, new double[]{g.x(), g.z()}, g.low(), g.high(), g.out());
        } else vessel(u, xr, zc, r, n, base, top);
        // The process tank's node (W3): its lowest inside point; the hidden ports meet it from there and from {@link #rise} rows up.
        u.fluidPoint = new double[]{xr, base + .01, zc};

        // The transfer line (owner 2026-11-12: "in the middle"): straight from the Forge tank's side to the process tank's
        // through the middle of the bay, the flow meter half way.
        double ym = SLAB + pipe + .25, half = Math.max(.25, 2.5 * pipe);
        u.pipe(pipe, Material.PIPE, true, new double[]{xl + r - .05, ym, zc}, new double[]{xm - half, ym, zc});
        u.pipe(pipe, Material.PIPE, true, new double[]{xm + half, ym, zc}, new double[]{xr - r + .05, ym, zc});
        var along = Frame.of(new double[]{xm - half, ym, zc}, 0, 1);
        double body = 1.7 * pipe, flange = 2.1 * pipe;
        u.mesh.cylinder(along, flange, 0, .04, 12, Material.FLANGE);
        u.mesh.cylinder(along, body, .04, 2 * half - .04, 12, Material.MACHINE);
        u.mesh.cylinder(along, flange, 2 * half - .04, 2 * half, 12, Material.FLANGE);
        u.solids.add(ProcessUnit.span(new double[]{xm - half, ym - flange, zc - flange}, new double[]{xm + half, ym + flange, zc + flange}));

        // The controller: a cabinet on two legs in the bay in front of the meter, its door on the tanks' front line (nearer
        // the meter between the smallest tanks), under a canopy; its door a framed panel with a display, three lamps and
        // a handle; a conduit along the slab to the meter's transmitter. Its size follows the tanks' ({@link #cabinet}).
        double k = cabinet(d), cab = k * CABINET;
        double z0 = Math.min(zc - r, zc - flange - .1 - k * CABINET_DEPTH), z1 = z0 + k * CABINET_DEPTH, y0 = SLAB + .35 * k, y1 = SLAB + k * CABINET_TOP;
        for (int s = -1; s <= 1; s += 2)
            u.box(new double[]{xm + s * (cab - .08 * k) - .04 * k, SLAB, z0 + .1 * k}, new double[]{xm + s * (cab - .08 * k) + .04 * k, y0, z1 - .1 * k}, Material.STEELWORK, true);
        u.mesh.box(new double[]{xm - cab, y0, z0}, new double[]{xm + cab, y1, z1}, Mesh.ALL_FACES, Material.CABINET, 4, Material.CABINET_DOOR);
        u.solids.add(ProcessUnit.Solid.box(new double[]{xm - cab, y0, z0}, new double[]{xm + cab, y1, z1}));
        // The cabinet is the converter's service enclosure (W4): its data socket on its side toward the process tank.
        u.serviceHousing = new double[]{xm - cab, y0, z0, xm + cab, y1, z1};
        u.box(new double[]{xm - cab - .1 * k, y1, z0 - .25 * k}, new double[]{xm + cab + .1 * k, y1 + .05, z1 + .05 * k}, Material.STEELWORK, false);
        double[] out = {0, 0, -1};
        for (int s = -1; s <= 1; s += 2) {
            u.mesh.bar(new double[]{xm + s * (cab - .06 * k), y0 + .06 * k, z0 - .01}, new double[]{xm + s * (cab - .06 * k), y1 - .06 * k, z0 - .01}, .04 * k, out, Material.STEELWORK);
            u.mesh.bar(new double[]{xm - cab + .06 * k, s < 0 ? y0 + .06 * k : y1 - .06 * k, z0 - .01}, new double[]{xm + cab - .06 * k, s < 0 ? y0 + .06 * k : y1 - .06 * k, z0 - .01}, .04 * k, out, Material.STEELWORK);
        }
        u.mesh.box(new double[]{xm - .3 * k, y1 - .6 * k, z0 - .02}, new double[]{xm + .3 * k, y1 - .2 * k, z0}, Mesh.ALL_FACES, Material.GAUGE_SCALE);
        for (int lamp = -1; lamp <= 1; lamp++)
            u.mesh.cylinder(Frame.of(new double[]{xm + .2 * k * lamp, y1 - .8 * k, z0}, 2, -1), .04 * k, 0, .03, 8, Material.ACTUATOR);
        u.mesh.box(new double[]{xm + .285 * k, y0 + .3 * k, z0 - .03 - .015 * k}, new double[]{xm + .315 * k, y0 + .6 * k, z0}, Mesh.ALL_FACES & ~32, Material.FLANGE);
        double run = SLAB + .04, drop = z1 - .06 * k;
        u.mesh.bar(new double[]{xm, y0, drop}, new double[]{xm, run, drop}, .04, new double[]{1, 0, 0}, Material.PIPE);
        u.mesh.bar(new double[]{xm, run, drop}, new double[]{xm, run, zc}, .04, new double[]{0, 1, 0}, Material.PIPE);
        u.mesh.bar(new double[]{xm, run, zc}, new double[]{xm, ym - body, zc}, .04, new double[]{1, 0, 0}, Material.PIPE);
        int spans = Math.max(2, (int) Math.ceil((zc - drop) / 2));
        for (int i = 1; i < spans; i++) {
            double station = drop + (zc - drop) * i / spans;
            var clip = new Frame(new double[]{xm, run, station}, new double[]{0, 0, 1}, Mesh.unit(1, 1, 0));
            TubeSupport.draw(u.mesh, clip, Math.sqrt(2) * .02, 4, new double[]{0, 1, 0}, run - SLAB);
        }

        access(u, d, r, xl, xr, zc, top, floating);

        // The Forge fluid's port: a square flanged pad low on the Forge tank's front, its face on the nearest block face in
        // front of the wall (flush with it on a tank an odd number of metres across).
        double port = Math.min(.4, .45 * r), face = Math.floor(zc - r + 1e-9), py = SLAB + .1;
        // Drawn 4 mm proud: in the wall's plane it would flicker.
        u.mesh.box(new double[]{xl - port, py, face - .004}, new double[]{xl + port, py + 2 * port, zc - r + .1}, Mesh.ALL_FACES, Material.FLANGE);
        u.solids.add(ProcessUnit.Solid.box(new double[]{xl - port, py, face}, new double[]{xl + port, py + 2 * port, zc - r + .1}));
        // Its capability answers on this face only (W3).
        u.forgePort = new double[]{xl, py + port, face, 0, 0, -1};
        u.mesh.box(new double[]{xl - .7 * port, py + .3 * port, face - .02}, new double[]{xl + .7 * port, py + 1.7 * port, face}, Mesh.ALL_FACES, Material.CABINET);
        for (int sx = -1; sx <= 1; sx += 2)
            for (int sy = -1; sy <= 1; sy += 2)
                u.mesh.cylinder(Frame.of(new double[]{xl + sx * .85 * port, py + port + sy * .85 * port, face}, 2, -1), .08 * port + .01, 0, .03, 6, Material.BOLT);

        // The process nozzles, on the process tank's back: liquid low and the feed high, or a gas converter's drain low
        // and its gas high.
        double od = PipeSizes.od(.1 + .007 * d, .15, .35), high = Math.floor(top) - .5;
        u.nozzles.add(ProcessUnit.radialSide(gas ? Role.DRAIN : Role.BOTTOM, xr, .5, zc, r, n, 1, od));
        u.nozzles.add(ProcessUnit.radialSide(gas ? Role.VAPOUR_OUTLET : Role.PROCESS_INLET, xr, high, zc, r, n, 1, od));
    }

    /**
     * The Forge fluid's tank at (x, z): a square sectional panel tank of side 2 {@code r} from the slab to {@code top}, its
     * bare panels a metre square (two from 11 m across) between painted seams, on a base frame between corner posts under
     * a rim angle, a hatch on its flat roof.
     */
    private static void panelTank(ProcessUnit u, double x, double z, double r, double top) {
        u.box(new double[]{x - r, SLAB, z - r}, new double[]{x + r, top, z + r}, Mesh.ALL_FACES & ~4, Material.PIPE, true);
        double pitch = Math.max(1, Math.ceil(2 * r / 10)), seam = .03, proud = .02;
        for (int axis = 0; axis <= 2; axis += 2)
            for (int sign = -1; sign <= 1; sign += 2) {
                int across = 2 - axis;
                double[] centre = {x, 0, z};
                double wall = centre[axis] + sign * r, lo = centre[across] - r, hi = centre[across] + r;
                // The upright seams and the corner posts, then the level seams, the base frame and the rim angle.
                for (double at = lo; at <= hi + 1e-9; at += pitch) {
                    boolean corner = at < lo + 1e-9 || at > hi - 1e-9;
                    strip(u, axis, sign, wall, corner ? .05 : proud, at - (corner ? .08 : seam), at + (corner ? .08 : seam), SLAB, top);
                }
                for (double y = SLAB + pitch; y < top - .3; y += pitch) strip(u, axis, sign, wall, proud, lo, hi, y - seam, y + seam);
                strip(u, axis, sign, wall, .05, lo - .05, hi + .05, SLAB, SLAB + .12);
                strip(u, axis, sign, wall, .05, lo - .05, hi + .05, top - .08, top);
            }
        // The hatch: beside the way across on a roof that is walked on ({@link #access}).
        double hatch = ProcessUnit.clamp(.15 * 2 * r, .12, .45);
        var up = Frame.of(new double[]{x, 0, 2 * r < WALKED_ROOF ? z : z + Math.max(1.1, .5 * r)}, 1, 1);
        u.mesh.cylinder(up, hatch, top, top + .12, 12, Material.FLANGE);
        u.mesh.bolts(up, 2 * hatch, .7 * hatch, hatch, top + .12, 1, Material.BOLT);
    }

    /** The least tank whose roof a player walks on, m: a smaller one's hatch is reached from the ground beside it. */
    static final double WALKED_ROOF = 4;

    /**
     * The access from {@link #WALKED_ROOF} across, on shells of 4 m or more: a caged ladder up the Forge tank's side in the
     * bay, a handrail round its roof, and the way over to the process tank. A compact floating-roof tank takes a catwalk onto
     * its rim's safety grating. A gas converter's vessel takes a stair on the Forge tank's roof up to a bridge over the head,
     * and a railed platform round the safety valve on its apex.
     */
    private void access(ProcessUnit u, double d, double r, double xl, double xr, double zc, double top, FloatingRoofParts.Plan floating) {
        if (d < WALKED_ROOF || u.shape.tangentLength() < 4) return;
        double wall = xl + r, up = top - Access.DECK, over = floating == null ? 0 : r + FloatingRoofParts.TOP_ANGLE, half = .5;
        boolean catwalk = floating != null && !floating.rollingLadder();
        // The ladder stands behind the way over, from the slab to the roof.
        double zl = zc + 1.25;
        var side = new Access.Line(new double[]{wall, 0, zc - r}, new double[]{0, 0, 1}, new double[]{1, 0, 0}, 2 * r);
        u.climb(side, SLAB, top, zl - (zc - r));
        double[] ladder = {zl - (zc - r) - Access.WALK_THROUGH, zl - (zc - r) + Access.WALK_THROUGH};
        // The roof's rails, along its edges: each side's runs corner to corner.
        for (int s = 0; s < 4; s++) {
            double[] out = s == 0 ? new double[]{1, 0, 0} : s == 1 ? new double[]{0, 0, 1} : s == 2 ? new double[]{-1, 0, 0} : new double[]{0, 0, -1};
            double[] along = {-out[2], 0, out[0]};
            var edge = new Access.Line(new double[]{xl + r * (out[0] - along[0]), 0, zc + r * (out[2] - along[2])}, along, out, 2 * r);
            if (s > 0) u.rails(edge, up, 0, false, false);
            else if (catwalk) u.rails(edge, up, 0, false, false, r - half, r + half, ladder[0], ladder[1]);
            else u.rails(edge, up, 0, false, false, ladder[0], ladder[1]);
        }
        if (catwalk) {
            double x1 = xr - Math.sqrt(over * over - half * half);
            bridge(u, wall - .1, x1, zc, up + .01, half);
            return;
        }
        if (!gas) return;
        // The platform round the apex: its hole clears the safety valve and the blanketing valve in front of it.
        // A vessel under 8 m across takes the half towards the bridge: the whole ring would reach past its shell.
        double crown = top + r / 2, level = crown + .15, deck = level + Access.DECK, hole = 1.4, edge = hole + 1.15, sweep = r < 4 ? Math.PI / 2 : Math.PI;
        var ring = new Access.Arc(xr, zc, hole - Access.GAP, Math.PI - sweep, Math.PI + sweep, edge, Access.Arc.step(edge));
        double mid = sweep * edge, gap = half + .05;
        u.platform(ring, level, edge - hole + Access.GAP, Access.RAILED | Access.WALL_EDGE, r < 4, r < 4, mid - gap, mid + gap);
        // Its inner edge is railed too: past it a player would walk down over the open side of the dome.
        if (r < 4) u.rails(ring, level, Access.GAP + Access.RAIL_BAND, false, false);
        int legs = r < 4 ? 4 : 6;
        for (int k = 0; k < legs; k++) stand(u, xr, zc, r, top, Math.min(edge - .25, .85 * r), Math.PI - sweep + 2 * sweep * (k + .5) / legs, level);
        // The stair on the Forge tank's roof, its head over the roof's edge; the bridge from it over the head.
        double rise = deck - top, run = Math.ceil(rise / ProcessUnit.STAIR_RISE - 1e-9) * ProcessUnit.STAIR_GOING, head = wall - .4;
        u.stair(head - run, zc, 0, 1, 2 * half, top, deck);
        bridge(u, head, xr - Math.sqrt(edge * edge - half * half), zc, level, half);
        for (int s = -1; s <= 1; s += 2) u.post(head - .05, zc + s * (half - .06), top, level, .1, true);
        // Posts from the head under the bridge, every 4 m or less.
        double first = xr - .93 * r, last = xr - edge;
        int bents = last - first < 1 ? 0 : (int) Math.ceil((last - first) / 4);
        for (int k = 0; k < bents; k++) {
            double x = first + (last - first) * k / bents, rho = xr - x;
            for (int s = -1; s <= 1; s += 2) stand(u, xr, zc, r, top, Math.sqrt(rho * rho + .44 * .44), Math.PI + s * DeterministicMath.atan2(-.44, rho), level);
        }
    }

    /** A post from the 2:1 head at radius {@code rho} and angle {@code t} up to a deck's underside at {@code level}, on a pad lying on the head. */
    private static void stand(ProcessUnit u, double x, double z, double r, double top, double rho, double t, double level) {
        double c = DeterministicMath.cos(t), s = DeterministicMath.sin(t), h = Math.sqrt(r * r - rho * rho), foot = top + h / 2;
        double[] at = {x + rho * c, foot, z + rho * s}, normal = Mesh.unit(rho * c, 2 * h, rho * s), across = {-s, 0, c};
        u.mesh.bar(new double[]{at[0], foot - .05, at[2]}, new double[]{at[0], level + .01, at[2]}, .09, across, Material.STEELWORK);
        u.mesh.block(at, Mesh.scale(across, .12), Mesh.scale(normal, .03), Mesh.scale(Mesh.cross(across, normal), .12), Material.STEELWORK);
    }

    /** A bridge along x from {@code x0} to {@code x1} on {@code z}, {@code half} wide either side, railed both sides, on two stringers. */
    private static void bridge(ProcessUnit u, double x0, double x1, double z, double level, double half) {
        double width = 2 * half + Access.GAP;
        var far = new Access.Line(new double[]{x1, 0, z - half - Access.GAP}, new double[]{-1, 0, 0}, new double[]{0, 0, 1}, x1 - x0);
        u.platform(far, level, width, Access.RAILED | Access.NARROW_SIDE, false, false);
        var near = new Access.Line(new double[]{x0, 0, z + half + Access.GAP}, new double[]{1, 0, 0}, new double[]{0, 0, -1}, x1 - x0);
        u.rails(near, level, width, Access.NARROW_SIDE, false, false);
        Access.toeBoard(u.mesh, near, level, width);
        for (int s = -1; s <= 1; s += 2)
            u.mesh.bar(new double[]{x0, level - .08, z + s * (half - .06)}, new double[]{x1 + .05, level - .08, z + s * (half - .06)}, .16, new double[]{0, 1, 0}, Material.STEELWORK);
    }

    /** A painted strip {@code proud} of the wall at {@code wall} on frame axis {@code axis} towards {@code sign}, from a0 to a1 across and y0 to y1. */
    private static void strip(ProcessUnit u, int axis, int sign, double wall, double proud, double a0, double a1, double y0, double y1) {
        double[] lo = new double[3], hi = new double[3];
        lo[axis] = Math.min(wall, wall + sign * proud);
        hi[axis] = Math.max(wall, wall + sign * proud);
        lo[2 - axis] = a0;
        hi[2 - axis] = a1;
        lo[1] = y0;
        hi[1] = y1;
        u.mesh.box(lo, hi, Mesh.ALL_FACES, Material.STEELWORK);
    }

    /** The process fluid's vessel at (x, z), from {@code base} to its tangent line {@code top}: a liquid converter's tank or a gas converter's pressure vessel. */
    private void vessel(ProcessUnit u, double x, double z, double r, int n, double base, double top) {
        var pipework = u.mesh.pipework();
        var axis = new double[]{x, 0, z};
        var up = Frame.of(axis, 1, 1);
        if (gas) {
            u.mesh.prism(up, r - .02, SLAB, base, n, Material.SUPPORT);
            u.mesh.hoop(up, r - .02, r + .1, SLAB, SLAB + .05, n, Material.SUPPORT);
        }
        u.mesh.prism(up, r, base, top, n, Material.SHELL);
        u.solids.add(ProcessUnit.Solid.rod(axis, 1, SLAB, top, r, 0));
        u.round(x, z, SLAB, top, r, 1);
        double crown, fitting = ProcessUnit.clamp(.05 * 2 * r, .06, .25);
        if (gas) {
            // Stiffening rings, eight at most; a 2:1 head, the safety valve's stub on its apex.
            double pitch = Math.max(1, (top - base) / 8);
            for (double y = base + pitch; y < top - .3; y += pitch) u.mesh.hoop(up, r, r + .07, y - .04, y + .04, n, Material.STEELWORK);
            crown = top + r / 2;
            u.mesh.head(up, r, top, r / 2, n, Material.HEAD);
            u.solids.add(ProcessUnit.Solid.rod(axis, 1, top, crown, .7 * r, 0));
            double stub = crown + ProcessUnit.clamp(.3 * r, .15, .3);
            pipework.prism(up, fitting, crown - .05, stub, 12, Material.PIPE);
            pipework.cylinder(up, 1.6 * fitting, stub, stub + .05, 12, Material.FLANGE);
            pipework.flangeBolts(up, 2 * fitting, fitting, 1.6 * fitting, stub + .05, 1, Material.BOLT);
            u.solids.add(ProcessUnit.Solid.rod(axis, 1, crown - .05, stub + .05, 1.6 * fitting, 0));
        } else {
            // A cone roof over a rim angle, the open vent under its weather cap at the apex.
            double rise = Math.max(.15, r / 6), tip = Math.min(.15, r / 3);
            crown = top + rise;
            u.mesh.hoop(up, r, r + .08, top - .08, top, n, Material.HEAD);
            u.mesh.frustum(up, r, tip, top, crown, n, Material.HEAD);
            u.mesh.annulus(up, 0, tip, crown, n, 1, Material.HEAD);
            u.solids.add(ProcessUnit.Solid.rod(axis, 1, top, crown, r / 2, 0));
            double neck = crown + ProcessUnit.clamp(.25 * 2 * r, .2, .4), cap = neck + 1.5 * fitting;
            pipework.prism(up, fitting, crown - .02, neck, 12, Material.PIPE);
            pipework.frustum(up, 2 * fitting, .4 * fitting, neck, cap, 12, Material.FLANGE);
            pipework.annulus(up, 0, 2 * fitting, neck, 12, -1, Material.FLANGE);
            pipework.annulus(up, 0, .4 * fitting, cap, 12, 1, Material.FLANGE);
        }
    }

}
