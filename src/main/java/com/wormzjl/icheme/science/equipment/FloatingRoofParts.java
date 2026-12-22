package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.Mesh.Frame;
import com.wormzjl.icheme.science.equipment.Mesh.Material;
import com.wormzjl.icheme.science.math.DeterministicMath;

import java.util.List;

/**
 * The external floating-roof tank's parts, shared by the storage tank ({@link TankDesign}) and a liquid fluid converter's
 * process tank from 4 m across ({@link ConverterDesign}; batch 2026-12-01-equipment-visual-refinements, owner: "The fluid
 * converter should use an actual floating roof tank", "Floating roof from 4 m"): the plan of a tank ({@link Plan}), its open
 * shell, top angle and ringwall, the safety grating over its rim, its access (a compact tank's rim ladder, the gauger's
 * platform, the ring walkway and the straight climb) and the client-drawn roof and rolling ladder
 * ({@link #floatingRoofTank}). The sizes and their sources are the floating-roof tank batch's
 * ({@code FLOATING_ROOF_TANKS_PLAN.md} sections 3.3 and 3.4).
 */
final class FloatingRoofParts {
    private FloatingRoofParts() {
    }

    /** The shell's height over the fill height, m: the roof's own depth (pontoon and rim seal) at its highest. */
    static final double FREEBOARD = 1;
    /** The concrete ringwall's height and its projection beyond the shell, m (photo survey: 0.3 to 0.5 m ringwalls, mostly buried). */
    static final double RINGWALL = .15, RINGWALL_OUT = .25;
    /** The walkway's width, m: room for a player round the shell between its rail and the shell ({@link Access#PLAYER}), to the next 5 cm. */
    static final double WALKWAY = Math.ceil((Access.GAP + Access.PLAYER + Access.RAIL_BAND) * 20) / 20;
    /** The top angle's outstand and depth, m. */
    static final double TOP_ANGLE = .08;
    /** The gauger's landing: its overhang over the rim, length round the shell, and knee-brace drop, m. */
    static final double OVERHANG = .8, PLATFORM = 3, BRACE_DROP = 1.5;
    /** The opening in the platform's inner rail at the rolling ladder's head, m: the ladder's 0.6 m and a player's room either side. */
    static final double LADDER_OPENING = 1.1;
    /** The roof: its legs, the pontoon ring's width over D, the rim gap to the shell, the pontoon's depth, the deck's top over the roof's underside, m. */
    static final double LEGS = 1.8, PONTOON = .1, RIM_GAP = .2, PONTOON_DEPTH = .6, DECK = .15;
    /**
     * The level gauge on the shell (owner requests 2026-10-21: the gauge was hard to pick out; it reaches the bottom, on the
     * tank as before): its column {@code GLASS_OUT} off the shell, from {@code GAUGE_LOW} over grade, piped from the shell at
     * its end caps, clipped to it every {@code CLIP} m between; on the front {@code GLASS_OFFSET} to
     * the left of its middle beside the centered nozzles on every tank (in the walkway's front gap where fitted).
     * The ladders of a small tank stand on its right side. A steel-framed
     * clear chamber on an unpainted pale scale board ({@code SCALE_HALF} either side), ticked dark every metre and longer
     * every 5 m; its cap radius is {@code GLASS_RADIUS} plus the flange allowance.
     */
    static final double GLASS_OFFSET = .85, GLASS_OUT = .5, GAUGE_LOW = .3, CLIP = 3;
    static final double GLASS_RADIUS = TankGaugeGeometry.CHAMBER_RADIUS, SCALE_HALF = TankGaugeGeometry.SCALE_HALF;

    /** Half the walkway's gap across the front, m: the overflow's pipe stands there. */
    static final double FRONT_GAP = 1.2;
    /** Least diameter with the rim-level ring walkway, m. Every noncompact tank uses straight external ladders. */
    static final double RING_SIZE = 6;
    /** Compact rim access below this size in both diameter and shell height, m. */
    static final double COMPACT_LIMIT = 6;
    /** Small-tank access stands on the right side (frame -x), clear of the centered front/back pipe lanes. */
    static final double LADDER = Math.PI;

    /**
     * A floating-roof tank's sizes, m, in its unit's frame (y up from grade, front -z): its diameter, shell height and
     * radius, its axis ({@code x}, {@code z}), the {@code base} its shell and liquid stand on, the fill height over the base,
     * the shell's facets, the access deck's outer radius, the nozzles' default size, the angle round the axis of its access
     * (the climb, the gauger's platform and the rolling ladder's hinge), whether its rim landing continues as a ring
     * walkway, whether it stands on its own ringwall, and the roof's legs.
     */
    record Plan(double d, int shell, double r, double x, double z, double base, double fill, int n, double outer, double defaultOd, double access,
                boolean ring, boolean ringwall, double legs) {
        /** A storage tank: at grade on its ringwall at its placement's axis, its access on its right side ({@link #LADDER}). */
        static Plan of(double d, int shell) {
            double r = d / 2, outer = r + (d >= RING_SIZE ? WALKWAY : Access.MIN_DECK), a = TankPlacement.of(d, shell).axis();
            return new Plan(d, shell, r, a, a, 0, shell - FREEBOARD, facets(d), outer, PipeSizes.od(.1 + .007 * d, .15, .35), LADDER, d >= RING_SIZE, true,
                    FloatingRoofParts.legs(shell - FREEBOARD));
        }

        /**
         * A tank standing on another unit's floor (a liquid converter's process tank, batch 2026-12-01-equipment-visual-refinements):
         * at ({@code x}, {@code z}) on {@code base}, with no ringwall and no ring walkway, its access at angle {@code access}, on
         * the frame's x axis (0 or {@link Math#PI}).
         */
        static Plan standing(double d, int shell, double x, double z, double base, double access) {
            double r = d / 2;
            return new Plan(d, shell, r, x, z, base, shell - FREEBOARD, facets(d), r + Access.MIN_DECK, PipeSizes.od(.1 + .007 * d, .15, .35), access, false,
                    false, FloatingRoofParts.legs(shell - FREEBOARD));
        }

        /** The shell's facets. */
        static int facets(double d) {
            return Math.max(12, 4 * (int) Math.ceil(.75 * Math.PI * d));
        }

        /** A storage tank's axis, on both frame axes. */
        double a() {
            return x;
        }

        /** The shell's top, frame y. */
        double rim() {
            return base + shell;
        }

        /** The point {@code rho} from the axis at angle {@code t} (from +x towards +z), at height {@code y}. */
        double[] at(double rho, double t, double y) {
            return Access.around(x, z, rho, t, y);
        }

        /** The level gauge's place ({@link #GLASS_OFFSET}): its column's axis (x, z) and the box axis it faces out along. */
        Gauge gauge() {
            double rho = r + GLASS_OUT;
            return new Gauge(x + GLASS_OFFSET, z - Math.sqrt(rho * rho - GLASS_OFFSET * GLASS_OFFSET), new double[]{0, 0, -1});
        }

        /** The level gauge's place, kind-neutral (batch 2026-11-12-fluid-conversion): from {@link #GAUGE_LOW} over the base to 0.3 m above the fill height. */
        GaugePlace gaugePlace() {
            var g = gauge();
            return new GaugePlace(g.x(), g.z(), g.out(), x, z, r, base, base + GAUGE_LOW, base + fill + .3, base, fill);
        }

        /** Whether the rim landing continues round the shell as a ring walkway. */
        boolean ringWalkway() {
            return ring;
        }

        boolean compact() {
            return d < COMPACT_LIMIT && shell < COMPACT_LIMIT;
        }

        /** The fixed ladder must fit across the roof at its highest level. Shell and diameter use whole metres. */
        boolean rollingLadder() {
            return !compact() && shell <= d;
        }

        /**
         * The rolling ladder's length: the fill height, or the drop from its head to the deck with the roof landed where that is
         * longer (a shell under 4 m, whose legs {@link #legs} shortened); none where it has no rolling ladder.
         */
        double ladderLength() {
            return rollingLadder() ? Math.max(fill, shell - legs) : 0;
        }
    }

    /**
     * The roof's legs for a fill height of {@code fill} m: {@link #LEGS}, shortened to {@link #LEG_SHARE} of the fill height
     * on a shell under 4 m (a converter's), so the landed roof stays under the rim and still floats over a band of levels.
     */
    static double legs(double fill) {
        // Exactly LEGS from a 3 m fill (0.6 × 3 is 1.7999999999999998 in doubles).
        return fill >= LEGS / LEG_SHARE - 1e-9 ? LEGS : LEG_SHARE * fill;
    }

    /** The legs' share of the fill height on a shell under the storage tank's least, 4 m: 1.8 m on a 3 m fill. */
    static final double LEG_SHARE = .6;

    private static final double[] UP = {0, 1, 0};

    /** The level gauge's column axis (x, z) and the box axis it faces out along. */
    record Gauge(double x, double z, double[] out) {
    }

    /**
     * An external floating-roof tank on plan {@code p}, the storage tank's and a liquid converter's process tank's (batch
     * 2026-12-01-equipment-visual-refinements: "The fluid converter should use an actual floating roof tank"): its open
     * shell with its top angle (and ringwall where it stands on one), the safety grating over the rim where it has no rolling
     * ladder, its access at {@link Plan#access} (a compact tank's rim ladder, or the gauger's platform, the ring walkway where
     * fitted and the straight climb), and the client-drawn roof and rolling ladder, with the sight glass at {@code glass} (x,
     * z) from {@code glassLow} to {@code glassHigh}, facing {@code facing}. With {@code bodyRows}, the rows of the shell clear
     * of the access share the body geometry (the tank is its shape's own cylinder).
     */
    static void floatingRoofTank(ProcessUnit u, Plan p, boolean bodyRows, double[] glass, double glassLow, double glassHigh, double[] facing) {
        shell(u, p);
        if (!p.rollingLadder()) safetyGrating(u, p);
        if (p.compact()) {
            if (bodyRows) {
                u.bodyRows = new double[]{1, Math.floor(p.shell - TOP_ANGLE - .6 - 1e-9), 0};
                u.irregularFrom = u.mesh.facets().size();
            }
            double side = DeterministicMath.cos(p.access) > 0 ? 1 : -1;
            var climb = new Access.Climb(p.x + side * p.r + side * Access.STANDOFF, p.z, side, 0, p.base, p.rim() + Access.LANDING, p.rim());
            // Drawn from the ringwall it stands on.
            var drawn = p.ringwall() ? new Access.Climb(climb.x(), climb.z(), side, 0, RINGWALL, climb.top(), climb.rungTop()) : climb;
            Access.ladder(u.mesh, drawn, Access.roundLadderBack(p.r, p.n), false);
            u.ladders.add(climb);
        } else {
            // The straight climb steps directly onto the landing, facing the rolling ladder across its centre.
            double span = span(p, p.r + Access.MIN_DECK / 2), from = p.access - span / 2;
            if (p.ringWalkway()) walkway(u, p);
            platform(u, p, from, from + span);
            // Rows below the landing's knee braces can share the cylindrical body geometry.
            if (bodyRows) {
                u.bodyRows = new double[]{1, Math.floor(p.shell - BRACE_DROP - 1e-9), 0};
                u.irregularFrom = u.mesh.facets().size();
            }
            externalLadder(u, p);
        }
        floating(u, p, glass, glassLow, glassHigh, facing);
    }

    /** Fixed rim grating where there is no access down to the roof; its small openings collide as a continuous deck. */
    private static void safetyGrating(ProcessUnit u, Plan p) {
        double top = p.rim() + Access.DECK, inner = p.r - .06;
        var axis = new double[]{p.x, 0, p.z};
        var up = Frame.of(axis, 1, 1);
        // The rim bar lies under both.
        u.mesh.hoop(up, inner, p.r, p.rim(), top - .01, p.n, Material.STEELWORK);
        u.mesh.bore(up, inner, p.rim(), top - .01, p.n, Material.STEELWORK);
        // A bare-metal welded grid, 20 mm bars on 400 mm centres: about 90% open so the roof remains visible. The cross-bars
        // sit just below the longitudinal bars, avoiding coplanar visible faces at their intersections.
        // Recess the grid 5 mm below the rim landing so its bars cannot flicker through the landing's floor.
        double pitch = .4, bar = .02, y = top - bar / 2 - .005;
        int rows = (int) Math.floor(inner / pitch);
        for (int row = -rows; row <= rows; row++) {
            double offset = row * pitch, half = Math.sqrt(inner * inner - offset * offset) + .02;
            u.mesh.bar(new double[]{p.x - half, y, p.z + offset}, new double[]{p.x + half, y, p.z + offset}, bar, UP, Mesh.NO_ENDS, Material.PIPE);
            u.mesh.bar(new double[]{p.x + offset, y - bar, p.z - half}, new double[]{p.x + offset, y - bar, p.z + half}, bar, UP, Mesh.NO_ENDS, Material.PIPE);
        }
        u.solids.add(ProcessUnit.Solid.rod(axis, 1, p.rim(), top, p.r, 0));
    }

    /**
     * The gauger's platform's angle round the axis: {@link #PLATFORM} long at radius {@code mid}, and its inner edge the
     * ladder's opening and a rail band either side, where each of the inner rail's pieces ends at its posts. The platform
     * narrows to its inner edge: on a tank under about 17 m the opening took the whole edge, the inner rail and its posts
     * were left out and the rails across the open end stopped in the air (owner report 2026-10-25, a 7 m tank).
     */
    private static double span(Plan p, double mid) {
        return Math.max(PLATFORM / mid, (LADDER_OPENING + 2 * Access.RAIL_BAND) / (p.r - OVERHANG));
    }

    /** One continuous straight climb from grade to the rim landing, clear of both pipe lanes and the level gauge. */
    private static void externalLadder(ProcessUnit u, Plan p) {
        u.verticalLadder(p.x, p.z, p.r, p.access, p.base, p.rim() + Access.DECK + Access.LANDING, true);
    }

    /**
     * The shell, outside and in (its inside shows over the roof), in courses of {@link ShapeRasterizer#COURSE} from grade
     * on plates about {@link ShapeRasterizer#PLATE_LENGTH} long, as a drum's; its top angle and its ringwall. It encloses
     * its inside up to its top, as a drum does, but collides only as a wall {@link Access#NARROW_BAND} thick: inside it the
     * floating roof collides ({@code FloatingRoofs}), in the cells the wall crosses too (owner report 2026-10-25: the whole
     * inside collided in those cells, and a climber on the rolling ladder met it under the platform).
     */
    private static void shell(ProcessUnit u, Plan p) {
        int sides = u.mesh.detail().sides(p.n);
        double r = p.r, in = r - EquipmentShape.PLATE, y0 = p.base, s = p.rim(), chord = 2 * r * DeterministicMath.sin(Math.PI / sides), circumference = sides * chord;
        double plates = circumference / Math.max(1, Math.round(circumference / ShapeRasterizer.PLATE_LENGTH));
        var axis = new double[]{p.x, 0, p.z};
        // The courses count from the shell's foot.
        var courses = new Mesh.Uv(new double[]{p.x, y0, p.z}, UP, 0, 2 * ShapeRasterizer.COURSE);
        var round = new Mesh.Radial(axis, UP);
        var inward = new Mesh.Inward(axis, UP);
        for (int i = 0; i < sides; i++) {
            double t0 = 2 * Math.PI * i / sides, t1 = 2 * Math.PI * (i + 1) / sides;
            double[] a = p.at(r, t0, y0), b = p.at(r, t1, y0);
            var tangent = Mesh.unit(b[0] - a[0], 0, b[2] - a[2]);
            var around = new Mesh.Uv(a, Mesh.neg(tangent), -i * chord, plates);
            u.mesh.add(List.of(a, b, p.at(r, t1, s), p.at(r, t0, s)), new double[]{p.x, (y0 + s) / 2, p.z}, round, Material.SHELL, around, courses);
            double mid = (t0 + t1) / 2;
            u.mesh.add(List.of(p.at(in, t0, y0), p.at(in, t1, y0), p.at(in, t1, s), p.at(in, t0, s)), p.at(2 * r, mid, (y0 + s) / 2), inward, Material.SHELL, around, courses);
        }
        var up = Frame.of(axis, 1, 1);
        u.mesh.annulus(up, in, r, s, sides, 1, Material.HEAD);
        u.mesh.hoop(up, r, r + TOP_ANGLE, s - TOP_ANGLE, s, sides, Material.HEAD);
        if (p.ringwall()) {
            u.mesh.prism(up, r + RINGWALL_OUT, 0, RINGWALL, sides, Material.CONCRETE);
            u.mesh.annulus(up, r, r + RINGWALL_OUT, RINGWALL, sides, 1, Material.CONCRETE);
        }
        u.solids.add(ProcessUnit.Solid.ring(p.x, p.z, y0, s, r - Access.NARROW_BAND, r, 0, 0));
        if (p.ringwall()) u.solids.add(ProcessUnit.Solid.ring(p.x, p.z, 0, RINGWALL, r, r + RINGWALL_OUT, 0, 0));
        u.solids.add(ProcessUnit.Solid.ring(p.x, p.z, s - TOP_ANGLE, s, r, r + TOP_ANGLE, 0, 0));
        u.volumes.add(ProcessUnit.Solid.rod(axis, 1, y0, s, r, 0));
        u.round(p.x, p.z, y0, s, r, 1);
    }

    /** One rim-level ring, open beside the straight ladder and across the front nozzle/gauge service lane. */
    private static void walkway(ProcessUnit u, Plan p) {
        double edge = p.outer;
        double gap = DeterministicMath.asin(Math.min(1, FRONT_GAP / p.r)), clear = Access.clearance(p.r);
        double start = -Math.PI / 2 + gap, stop = 3 * Math.PI / 2 - gap;
        u.platform(new Access.Arc(p.x, p.z, p.r, start, p.access - clear, edge, Access.Arc.step(edge)), p.rim(), WALKWAY,
                Access.ALL_PARTS, true, false);
        u.platform(new Access.Arc(p.x, p.z, p.r, p.access + clear, stop, edge, Access.Arc.step(edge)), p.rim(), WALKWAY,
                Access.ALL_PARTS, false, true);
        double half = span(p, p.r + Access.MIN_DECK / 2) / 2;
        // Put the inner fence over the shell rim; its band ends where the grating starts, preserving the walking lane.
        for (var angles : new double[][]{{start, p.access - half}, {p.access + half, stop}})
            u.rails(new Access.Arc(p.x, p.z, p.r - 1, angles[0], angles[1], p.r, Access.Arc.step(edge)),
                    p.rim(), 1 + Access.GAP, false, false);
    }

    /**
     * The landing facing the straight ladder. On a wide tank its inward extension fills the ring walkway out over the
     * rim, sharing the same floor and outer railing; a narrow tank has a standalone landing. The inner railing opens
     * at the rolling ladder's head where fitted, with a short guard across each exposed inner end.
     */
    private static void platform(ProcessUnit u, Plan p, double from, double to) {
        double wall = p.r - OVERHANG - Access.GAP, s = p.rim(), step = Access.Arc.step(p.outer);
        double edgeRadius = p.r + Access.GAP, width = edgeRadius - wall;
        var run = new Access.Arc(p.x, p.z, wall, from, to, edgeRadius, step);
        // Infill ends inboard of the climb: leave its vertical shaft open so the player can reach the step-through top.
        Access.deck(u.mesh, run, s, width, Access.WALL_EDGE);
        u.solids.add(ProcessUnit.Solid.ring(p.x, p.z, s, s + Access.DECK, wall + Access.GAP, edgeRadius, from, to));
        if (!p.ringWalkway()) {
            double clear = Access.clearance(p.r), outerWidth = p.outer - p.r;
            u.platform(new Access.Arc(p.x, p.z, p.r, from, p.access - clear, p.outer, step), s, outerWidth,
                    Access.ALL_PARTS, true, false);
            u.platform(new Access.Arc(p.x, p.z, p.r, p.access + clear, to, p.outer, step), s, outerWidth,
                    Access.ALL_PARTS, false, true);
        }
        // The inner edge over the tank: a rail whose band runs along the deck's inner edge, open at the rolling ladder's head
        // in its middle (owner report 2026-10-21: the rail kept the player from the ladder).
        var edge = new Access.Arc(p.x, p.z, wall - 1, from, to, wall + Access.GAP, step);
        if (p.rollingLadder()) {
            double head = LADDER_OPENING / 2 / (wall + Access.GAP) * edge.length() / (to - from);
            u.rails(edge, s, 1 + Access.GAP + Access.RAIL_BAND, false, false, edge.length() / 2 - head, edge.length() / 2 + head);
        } else u.rails(edge, s, 1 + Access.GAP + Access.RAIL_BAND, false, false);
        // Guard the overhang's ends without fencing across the ring's walking lane or the ladder's step-off.
        for (int end = 0; end < 2; end++) {
            double open = end == 0 ? from : to, limit = p.r + Access.GAP, sign = end == 0 ? -1 : 1;
            double deck = s + Access.DECK, inner = wall + Access.GAP, length = limit - inner, inward = Access.RAIL_BAND / 2;
            double[] radial = {DeterministicMath.cos(open), 0, DeterministicMath.sin(open)}, back = {sign * DeterministicMath.sin(open), 0, -sign * DeterministicMath.cos(open)};
            var centre = p.at(inner + length / 2, open, deck + Access.FENCE / 2);
            centre[0] += inward * back[0];
            centre[2] += inward * back[2];
            u.solids.add(ProcessUnit.Solid.block(centre, Mesh.scale(radial, length / 2), new double[]{0, Access.FENCE / 2, 0}, Mesh.scale(back, inward)));
            for (double over : new double[]{Access.RAIL, Access.MID_RAIL}) {
                var a = p.at(inner + .12, open, deck + over);
                var b = p.at(limit - .03 + (over == Access.RAIL ? Access.BAR / 2 : 0), open, deck + over);
                for (var q : new double[][]{a, b}) {
                    q[0] += .03 * back[0];
                    q[2] += .03 * back[2];
                }
                u.mesh.bar(a, b, Access.BAR, UP, Mesh.START, Material.HANDRAIL);
            }
            var post = p.at(limit - .03, open, deck - .04);
            post[0] += .03 * back[0];
            post[2] += .03 * back[2];
            u.mesh.bar(post, new double[]{post[0], deck + Access.RAIL + Access.BAR / 2, post[2]}, Access.BAR, radial, Mesh.NO_ENDS, Material.HANDRAIL);
        }
        // Knee braces from the shell under the deck's ends, and the rolling ladder's hinge.
        double span = to - from;
        for (double t : new double[]{from + .15 * span, to - .15 * span})
            u.mesh.bar(p.at(p.r + .02, t, s - BRACE_DROP), p.at(p.outer - .1, t, s - .03), .08, new double[]{-DeterministicMath.sin(t), 0, DeterministicMath.cos(t)}, Material.STEELWORK);
        if (p.rollingLadder()) {
            double mid = (from + to) / 2;
            // Under the deck's slab, clear of its faces (owner report 2026-10-21: the hinge's top flickered in the grating's plane).
            var hinge = p.at(p.r - OVERHANG + .1, mid, s - .07);
            u.mesh.block(hinge, Mesh.scale(new double[]{DeterministicMath.cos(mid), 0, DeterministicMath.sin(mid)}, .1), new double[]{0, .06, 0},
                    Mesh.scale(new double[]{-DeterministicMath.sin(mid), 0, DeterministicMath.cos(mid)}, .4), Material.STEELWORK);
        }
    }

    /**
     * The client-drawn parts (plan section 3.4): the roof landed on its legs, a pontoon ring 0.1 D wide round its centre
     * deck, its rim seal to the shell, its legs and drain sump and the ladder's runway on the deck, in the structure
     * colour; the rolling ladder ({@link Plan#ladderLength}), drawn level from its hinge at the access angle towards the axis;
     * the sight glass at {@code glass} (x, z) from {@code glassLow} to {@code glassHigh}, facing {@code facing}.
     */
    private static void floating(ProcessUnit u, Plan p, double[] glass, double glassLow, double glassHigh, double[] facing) {
        double rr = p.r - RIM_GAP, pw = PONTOON * p.d, under = p.base + p.legs, top = under + PONTOON_DEPTH, deck = under + DECK, hinge = p.access;
        var up = Frame.of(new double[]{p.x, 0, p.z}, 1, 1);
        var roof = u.roof;
        roof.prism(up, rr, under, top, p.n, Material.SUPPORT);
        roof.bore(up, rr - pw, deck, top, p.n, Material.SUPPORT);
        roof.annulus(up, rr - pw, rr, top, p.n, 1, Material.SUPPORT);
        roof.annulus(up, 0, rr, under, p.n, -1, Material.SUPPORT);
        roof.annulus(up, 0, rr - pw, deck, p.n, 1, Material.STEELWORK);
        // Rim-mounted secondary seal: overlapping bare-metal compression plates bridge the clearance, with only a
        // narrow flexible wiper at the shell. The upper face must look into the tank opening; an outward-facing
        // frustum widens upwards here and points down instead. Both sides of each thin sheet are visible.
        double seal = p.r - EquipmentShape.PLATE + .01, metal = seal - .02;
        double metalTop = top + .15 * (metal - rr) / (seal - rr);
        int sides = roof.detail().sides(p.n);
        for (int i = 0; i < sides; i++) {
            double a0 = 2 * Math.PI * i / sides, a1 = 2 * Math.PI * (i + 1) / sides;
            var plate = List.of(up.at(a0, rr, top), up.at(a1, rr, top), up.at(a1, metal, metalTop), up.at(a0, metal, metalTop));
            roof.flat(plate, UP, Material.PIPE);
            roof.flat(plate, Mesh.neg(UP), Material.PIPE);
            var wiper = List.of(up.at(a0, metal, metalTop), up.at(a1, metal, metalTop), up.at(a1, seal, top + .15), up.at(a0, seal, top + .15));
            roof.flat(wiper, UP, Material.OPENING);
            roof.flat(wiper, Mesh.neg(UP), Material.OPENING);
            if (i % 2 == 0) roof.bar(up.at(a0, rr, top + .008), up.at(a0, metal, metalTop + .008), .008, UP, Material.PIPE);
        }
        roof.cylinder(up, .3, under - .3, under, 12, Material.SUPPORT);
        // Legs on the pontoon and on the deck, about 4 m apart round each ring.
        for (double ring : new double[]{rr - pw / 2, (rr - pw) / 2}) {
            int count = Math.max(3, (int) Math.round(2 * Math.PI * ring / 4));
            for (int i = 0; i < count; i++) {
                double t = 2 * Math.PI * (i + .5) / count;
                roof.bar(p.at(ring, t, p.base), p.at(ring, t, under), .08, new double[]{1, 0, 0}, Material.STEELWORK);
            }
        }
        // The ladder's hinge over the rim, the runway from the rim towards the axis along the deck.
        double length = p.ladderLength(), runway = Math.min(length, 2 * rr - .6);
        double[] along = {-DeterministicMath.cos(hinge), 0, -DeterministicMath.sin(hinge)}, axis = {along[2], 0, -along[0]};
        // The ladder's head at the platform's inner edge, level with its deck (a climber steps off it onto the deck with
        // nothing overhead; owner report 2026-10-21), its hinge under the deck's slab.
        var pivot = p.at(p.r - OVERHANG, hinge, p.rim() + Access.DECK);
        if (length > 0) {
            for (double side : new double[]{-.3, .3}) {
                var from = p.at(rr - .1, hinge, deck + .03);
                from[0] += side * axis[0];
                from[2] += side * axis[2];
                roof.bar(from, new double[]{from[0] + runway * along[0], deck + .03, from[2] + runway * along[2]}, .06, UP, Material.STEELWORK);
                // The stringers and treads under the walking line through the pivot, their tops on it (they stood half over it,
                // through the deck's edge at the head); the first tread half a pitch from the head, at the deck's edge.
                var foot = pivot.clone();
                foot[0] += side * axis[0];
                foot[1] -= .04;
                foot[2] += side * axis[2];
                u.ladder.bar(foot, new double[]{foot[0] + length * along[0], foot[1], foot[2] + length * along[2]}, .08, UP, Material.STEELWORK);
            }
            for (double s = .15; s < length - .1; s += .3) {
                double[] c = {pivot[0] + s * along[0], pivot[1] - .03, pivot[2] + s * along[2]};
                u.ladder.bar(new double[]{c[0] - .3 * axis[0], c[1], c[2] - .3 * axis[2]}, new double[]{c[0] + .3 * axis[0], c[1], c[2] + .3 * axis[2]}, .05, UP,
                        Mesh.NO_ENDS, Material.HANDRAIL);
            }
        }
        u.floating = new ProcessUnit.Floating(under, p.base + p.fill, DECK, pivot, along, axis, length, runway, glass, glassLow, glassHigh, facing, p.base);
        u.roofPlan = new ProcessUnit.RoofPlan(new double[]{p.x, 0, p.z}, rr, rr - pw, PONTOON_DEPTH);
    }
}
