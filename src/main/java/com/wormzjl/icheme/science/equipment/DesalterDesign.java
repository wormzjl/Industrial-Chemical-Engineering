package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Nozzle;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.Mesh.Frame;
import com.wormzjl.icheme.science.equipment.Mesh.Material;
import com.wormzjl.icheme.science.equipment.ProcessUnit.Solid;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.math.DeterministicMath;

import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * An electric desalter (batch 2026-11-16-solute-reaction-system, WP6 P1; owner's layout A of 2026-11-18): a horizontal
 * pressure vessel, full of liquid, on two saddles {@link #SADDLE} m high. Diameter 2 to 5 m in 0.5 m steps, tangent length
 * 6 to 32 m in whole metres; its plan area, the oil-water interface's {@code D L}, is what settles the water.
 *
 * <p>Crude with its wash water enters low through the far head (a distributor inside); the desalted oil leaves on top near
 * the front end, the brine low on the front head. Each outlet carries its built-in control valve, the game's
 * pressure-control casting on a horizontal run, actuator up (batch 2026-11-24-test-world-desalter, D5): the oil outlet's
 * riser turns across the crown to the east (owner, 2026-11-25: "control valve should be laid horizontal", "H2 across"),
 * the brine valve sits on the head's neck. A transformer (tank, radiator fins, terminal box) stands on a bushing
 * housing on the crown at the middle; a vessel over {@link #SECOND_TRANSFORMER} m of tangent length has two, at the
 * quarter points. The pressure safety valve mounts on the reserved top flange near the front ({@link EquipmentInstruments}).
 *
 * <p>The crude and its wash water enter through their own inlets behind the far head (D7, owner "S1 two ports"): the crude
 * through its control valve and a tee, the wash water from the east into the tee through its own, both through the
 * static mixer into the feed neck (owner: "Static mixer body"); the tee and the mixer are drawn only. Each valve carries a data gland on its positioner
 * (D6, owner "(a) Glands, one port").
 *
 * <p>Ports: the top outlet draws the oil layer ({@code BOOT_HC}), the head's low outlet the water layer
 * ({@code BOOT_WATER}), the crude inlet ({@code FEED}) and the wash water inlet ({@code WATER}) are {@code BULK}
 * ({@code StructureRegistration}). It runs as the three-phase separator's
 * lying drum with its two liquid outlets; its electric field, store and salt law are later packages.
 */
final class DesalterDesign extends UnitDesign {
    /**
     * The saddles' height: the shell's bottom over the ground, m. At 2 m the service case's row (1 to 2 m) is free under the
     * vessel, so its glands' leads leave the saddle's cells within a cable's reach (at 1 m they ran in the shell's bottom row).
     */
    static final double SADDLE = 2;
    /** The tangent length above which the desalter carries a second transformer, m. */
    static final int SECOND_TRANSFORMER = 20;
    /** The saddles' width along the vessel, m: the data socket's case needs 0.28 m of web. */
    static final double SADDLE_WIDTH = .3;
    /** The default desalter's transformer tank: half its width across the vessel, half its length along it, its height, m. */
    static final double TANK_HALF_WIDTH = .6, TANK_HALF_LENGTH = .7, TANK_HEIGHT = 1.5;
    /** The default desalter's bushing housing under the tank: its half width and its height over the crown, m. */
    static final double BUSHING_HALF = .4, BUSHING_HEIGHT = .4;
    /** The plan area each transformer of the default desalter (3.5 by 16 m, one transformer) serves, m². */
    static final double DEFAULT_AREA = 3.5 * 16;

    DesalterDesign() {
        // Support fixed: the design draws its own saddles SADDLE high. Layout 2: transformers in proportion (owner, 2026-11-18); 3: the FE terminal;
        // 4: the built-in control valves, the oil outlet's run across the crown (batch 2026-11-24-test-world-desalter, D5);
        // 5: the feed inlet's static mixer, tee, crude and wash valves and the wash water inlet (D7); 6: the dressed transformer
        // and the standard service case on the front saddle, its FE feed to the transformers (batch 2026-12-01-equipment-visual-refinements);
        // 8: saddles 2 m high, the service case's glands reaching free cells under the vessel (batch 2026-12-03-performance-mod-compat);
        // 9: the FE conduit's tube-support straps (1e59a7275, batch 2026-12-04-test-world-pump-control).
        super(new Sizes(2, 5, .5,
                6, 32,
                0, 0,
                Orientation.HORIZONTAL, "desalter.diameter", "desalter.length", null, false,
                9));
    }

    @Override
    public double startSize() {
        return 3.5;
    }

    @Override
    public int startLength(double size) {
        return 16;
    }

    /** The interface's plan area, m²: the diameter times the tangent length. */
    static double planArea(double diameter, double length) {
        return diameter * length;
    }

    /** The height of a saddle's top, where the kit's saddle meets the shell, m. */
    static double saddleTop(double diameter) {
        return SADDLE + .4 * diameter / 2;
    }

    /**
     * A transformer's linear scale against the default desalter's (owner, 2026-11-18: "transformer size should be
     * proportional"): its rating is the field's, in proportion to the plan area it serves, and a transformer's size goes as
     * the cube root of its rating. 0.60 on the 2 by 6 m vessel, 1.13 on each of the 5 by 32 m vessel's two.
     */
    static double transformerScale(double diameter, double length) {
        return com.wormzjl.icheme.science.math.DeterministicMath.cbrt(planArea(diameter, length) / transformers(length) / DEFAULT_AREA);
    }

    /** The transformers a desalter of {@code length} m carries. */
    static int transformers(double length) {
        return length > SECOND_TRANSFORMER ? 2 : 1;
    }

    @Override
    public Line held(EquipmentShape shape) {
        return new Line("desalter.held", whole(shape.volume()), whole(planArea(shape.diameter(), shape.tangentLength())));
    }

    @Override
    public List<Line> datasheet(EquipmentShape shape) {
        double d = shape.diameter(), l = shape.tangentLength();
        return List.of(new Line("desalter", size(d), number(l), whole(shape.volume())), new Line("desalter.area", whole(planArea(d, l)), transformers(l)));
    }

    /**
     * The probe stations along the crown, as shares of the tangent length from its middle (owner layout A): behind the
     * single transformer, or between the two.
     */
    static double[] probeStations(double length) {
        return transformers(length) == 1 ? new double[]{.2, .3, .4} : new double[]{-.1, 0, .1};
    }

    @Override
    void build(ProcessUnit u) {
        double d = u.shape.diameter(), r = d / 2, length = u.shape.tangentLength(), depth = d / 4;
        double y = SADDLE + r, a = ProcessUnit.centre(r), top = y + r;
        int n = ProcessUnit.sides(d);
        double liquid = Math.min(PipeSizes.MAX_OUTSIDE, d / 2);
        // The front tangent leaves room for the brine outlet's neck on the front head, its face on a block face at or past 0,
        // and for its control valve at full size (owner, 2026-11-25: "Full-size brine valve"): one cell further back where
        // the head would reach the casting (the 2 to 3 m desalters), the face staying on the front block face.
        double yBrine = Math.ceil(SADDLE + .3 - .5) + .5, brineOd = ColumnStructure.size(.05 * d, liquid);
        double front = Math.ceil(depth + ProcessUnit.NECK), brineFace = Math.floor(front - depth - ProcessUnit.NECK), z0 = front;
        while (brineValve(head(Role.BOOT_DRAIN, a, y, yBrine, r, depth, z0, -1, brineOd, brineFace), y, r, depth, z0) == null)
            if (++z0 > front + 2) throw new IllegalStateException("No room for the brine valve on a " + d + " m desalter");
        double z1 = z0 + length;
        var f = new Frame(new double[]{a, y, 0}, new double[]{0, 0, 1}, new double[]{0, 1, 0});
        var back = new Frame(new double[]{a, y, 0}, new double[]{0, 0, -1}, new double[]{0, 1, 0});
        u.mesh.prism(f, r, z0, z1, n, Material.SHELL);
        u.mesh.head(f, r, z1, depth, n, Material.HEAD);
        u.mesh.head(back, r, -z0, depth, n, Material.HEAD);
        var axis = new double[]{a, y, 0};
        u.solids.add(Solid.rod(axis, 2, z0, z1, r, depth, depth));
        u.volumes.add(Solid.rod(axis, 2, z0, z1, .94 * r, .9 * depth, .9 * depth));
        u.round(a, y, z0, z1, r);
        // The node: the lowest inside cell at mid-length.
        u.fluidPoint = new double[]{a, y - r + .01, (z0 + z1) / 2};

        // The oil outlet over the crown near the front end (its collector header inside): a riser, an elbow across (east)
        // and a horizontal run to its face, its pressure control valve on the run.
        double zOil = Math.ceil(z0 + .5) + .5;
        var oil = crownRun(Role.LIQUID_OUTLET, a, y, r, n, zOil, ColumnStructure.size(.1 * d, liquid));
        u.nozzles.add(oil);
        // The brine low on the front head and the feed low on the far head: each at a cell centre, its neck rooted under the
        // head where a pipe's largest neck's edge meets it, its face on the next block face.
        double yFeed = Math.floor(y - .3 * r) + .5;
        var brine = head(Role.BOOT_DRAIN, a, y, yBrine, r, depth, z0, -1, brineOd, brineFace);
        u.nozzles.add(brine);
        feedInlet(u, a, y, yFeed, r, depth, z1, ColumnStructure.size(.1 * d, liquid), ColumnStructure.size(.05 * d, liquid));
        // The two built-in control valves at their lines' default sizes: the pressure valve on the oil outlet's run across
        // the crown, midway between its elbow and its face flange; the interface valve on the brine neck.
        double oilOd = oil.defaultOd(), oilFace = oil.face()[0] - PipeSizes.hub(oilOd) - PipeSizes.flangeThickness(oilOd);
        new Valve(new double[]{(a + oilOd + oilFace) / 2, oil.base()[1], oil.base()[2]}, oilOd, 5).draw(u, Material.DESALTER_OIL_OUT);
        brineValve(brine, y, r, depth, z0).draw(u, Material.DESALTER_BRINE_OUT);

        // The transformers on bushing housings on the crown, each with its radiators on its east side and its LV terminal box
        // on its west side.
        double mid = Math.floor((z0 + z1) / 2) + .5;
        double[] stations = transformers(length) == 1 ? new double[]{mid} : new double[]{Math.floor(mid - length / 4) + .5, Math.floor(mid + length / 4) + .5};
        // Each drawn in proportion to its rating (transformerScale).
        double k = transformerScale(d, length), width = TANK_HALF_WIDTH * k, t0 = top + BUSHING_HEIGHT * k;
        for (double z : stations) {
            transformer(u, a, top, z, k);
            // Its LV terminal box on the west side, fed from below by the conduit from the service case at grade (K-A, batch
            // 2026-12-01-equipment-visual-refinements: the FE gland is the case's, in reach; feed).
            double[] lo = {a - width - .2 * k, t0 + .1 * k, z - .4 * k}, hi = {a - width, t0 + .7 * k, z};
            u.mesh.boxWithCover(lo, hi, Mesh.ALL_FACES & ~2, 0, Material.SERVICE_COVER);
            u.feeds.add(new double[]{(lo[0] + hi[0]) / 2, lo[1], (lo[2] + hi[2]) / 2});
        }

        // Saddles 0.3 m wide at every size: the service case sits on the front one.
        double w = SADDLE_WIDTH;
        double frontSaddle = ProcessUnit.saddleAt(z0 + .2 * length, w, z0, z1);
        u.saddle(frontSaddle, a, y, r, w, 0);
        u.saddle(ProcessUnit.saddleAt(z1 - .2 * length, w, z0, z1), a, y, r, w, 0);
        // The transformers' electricity sign (S-A): out of reach on the crown, signed on the front saddle under them, on its
        // east half beside the service case on its east face.
        u.hazard(new double[]{a + .1, 0, frontSaddle - w / 2}, new double[]{a + .8 * r, y - .6 * r, frontSaddle + w / 2}, true, EquipmentSigns.Sign.W012);
    }

    /**
     * The FE feed from the service case to the transformers (owner's pick K-A, 2026-12-01; render desalter-case-whole): from
     * {@code start}, on the case's top at its back, straight up to the shell (or up clear of the case and across to it where
     * the shell's underside is lower), round the shell {@link #FEED_OFFSET} off it in the case's section, over the crown to the terminal boxes'
     * line, along the crown to the nearest box and up into its bottom; from there along the crown to each further box. Every
     * point in the frame; the shell's axis and radius come from the diameter as {@link #build} draws them. {@code boxes}: the
     * bottom centre of each box ({@link ProcessUnit#feeds}), all on one line along the vessel.
     */
    static List<List<double[]>> feed(EquipmentShape shape, double[] start, List<double[]> boxes) {
        double r = shape.diameter() / 2, y = SADDLE + r, a = ProcessUnit.centre(r), ring = r + FEED_OFFSET;
        double z = start[2], xw = boxes.getFirst()[0], dx = start[0] - a, rise = start[1] + .1, from;
        var up = new java.util.ArrayList<double[]>();
        up.add(start.clone());
        if (Math.abs(dx) < ring && y - Math.sqrt(ring * ring - dx * dx) >= rise) from = DeterministicMath.atan2(-Math.sqrt(ring * ring - dx * dx), dx);
        else {
            // The shell's underside is lower than the case's top here: up clear of the case, then across to the shell.
            from = DeterministicMath.asin(Math.clamp((rise - y) / ring, -1, 1));
            up.add(new double[]{start[0], rise, z});
        }
        double to = DeterministicMath.acos(Math.clamp((xw - a) / ring, -1, 1));
        // The wrap keeps one straight leg per 10 degrees or less of arc, so its cells match the layout.
        int steps = Math.max(2, (int) Math.ceil((to - from) / Math.toRadians(10)));
        for (int i = 0; i <= steps; i++) {
            double phi = from + (to - from) * i / steps;
            up.add(new double[]{a + ring * DeterministicMath.cos(phi), y + ring * DeterministicMath.sin(phi), z});
        }
        double crown = up.getLast()[1];
        var first = boxes.getFirst();
        if (boxes.size() == 1) {
            up.add(new double[]{xw, crown, first[2]});
            up.add(first.clone());
            return List.of(up);
        }
        var last = boxes.getLast();
        if (z > Math.min(first[2], last[2]) && z < Math.max(first[2], last[2])) {
            // The wrap enters the side of the main between the two transformers.
            return List.of(up, List.of(first.clone(), new double[]{xw, crown, first[2]},
                    new double[]{xw, crown, last[2]}, last.clone()));
        }
        if (Math.abs(first[2] - z) > Math.abs(last[2] - z)) {
            var nearer = last;
            last = first;
            first = nearer;
        }
        // Keep the main straight through the near transformer's tee. An elbow here would miss the branch.
        up.add(new double[]{xw, crown, last[2]});
        up.add(last.clone());
        return List.of(up, List.of(new double[]{xw, crown, first[2]}, first.clone()));
    }

    /** The FE feed's axis off the shell, m: a 50 mm conduit on 10 mm spacers. */
    static final double FEED_OFFSET = .035;

    /**
     * A desalter's transformer at station {@code z} on the crown at height {@code top} of a vessel whose axis is at x =
     * {@code a}, drawn at scale {@code k} (owner, 2026-12-01: "Desalter transformer looks too bare"). The real package is a
     * step-up transformer and its current-limiting reactor in one oil-filled tank, mounted on the vessel over the high-voltage
     * entrance bushing, with an oil conservator and radiators. Its cues here: the bushing housing, a flanged nozzle on the
     * crown; a steel skid; the tank under a cover with four lifting lugs; a bank of six radiator panels on its east side
     * between a top and a bottom header; the conservator on two legs on the cover, with its relay pipe and its silica-gel
     * breather. Its LV terminal box on the west side is drawn by {@link #build}, fed by {@link #feed}. Every part
     * stays inside the box the plain tank, fins and terminal box filled before (1.5 k high over the bushing housing, the
     * tank 1.4 k along the vessel), so the transformer takes no cell it did not take.
     */
    static void transformer(ProcessUnit u, double a, double top, double z, double k) {
        double width = TANK_HALF_WIDTH * k, half = TANK_HALF_LENGTH * k, t0 = top + BUSHING_HEIGHT * k;
        // The bushing housing: a nozzle on the crown under the transformer, its flange carrying the skid.
        var up = new Frame(new double[]{a, 0, z}, new double[]{0, 1, 0}, new double[]{1, 0, 0});
        double neck = .3 * k, flange = BUSHING_HALF * k, thick = .06 * k;
        int sides = ProcessUnit.sides(2 * flange);
        u.mesh.prism(up, neck, top - .05, t0 - thick, sides, Material.SHELL);
        u.mesh.ring(up, neck, flange, t0 - thick, t0, sides, 1, Material.BODY_FLANGE);
        u.mesh.bolts(up, 2 * neck, neck, flange, t0 - thick, -1, 8, Material.BOLT);
        u.solids.add(ProcessUnit.span(new double[]{a - flange, top - .05, z - flange}, new double[]{a + flange, t0, z + flange}));
        // The skid and the tank, the cover's rim 30 mm proud along the sides (the tank's ends stay on the old box's).
        double rim = .03 * k, skid = t0 + .08 * k, lid = skid + 1.05 * k, cover = lid + .05 * k, end = half - rim;
        u.box(new double[]{a - width - rim, t0, z - half}, new double[]{a + width + rim, skid, z + half}, Material.STEELWORK, false);
        u.box(new double[]{a - width, skid, z - end}, new double[]{a + width, lid, z + end}, Material.TRANSFORMER, false);
        u.box(new double[]{a - width - rim, lid, z - half}, new double[]{a + width + rim, cover, z + half}, Material.TRANSFORMER, false);
        u.solids.add(ProcessUnit.span(new double[]{a - width - rim, t0, z - half}, new double[]{a + width + rim, cover, z + half}));
        for (int sx : new int[]{-1, 1})
            for (int sz : new int[]{-1, 1}) {
                double x = a + sx * (width - .12 * k), zl = z + sz * (half - .08 * k);
                u.box(new double[]{x - .04 * k, cover, zl - .015 * k}, new double[]{x + .04 * k, cover + .09 * k, zl + .015 * k}, Material.STEELWORK, false);
            }
        // The radiators: six panels standing out from the east wall, and three behind the terminal box on the west wall (as
        // deep as the box), each bank on a top and a bottom header fed from the tank.
        double pitch = .22 * k, low = skid + .12 * k, high = lid - .1 * k;
        radiators(u, a + width, .27 * k, z, pitch, 0, 6, low, high, k);
        radiators(u, a - width, -.17 * k, z, pitch, 3, 6, low, high, k);
        // The conservator over the east half of the cover, on two legs; its relay pipe from the cover; its breather at
        // its front end, a silica-gel cylinder (orange) under a short pipe from the end cap.
        double rc = .12 * k, xc = a + width - .25 * k, yc = cover + .08 * k + rc, lc = .525 * k;
        var conservator = new Frame(new double[]{xc, yc, 0}, new double[]{0, 0, 1}, new double[]{0, 1, 0});
        u.mesh.cylinder(conservator, rc, z - lc, z + lc, ProcessUnit.sides(2 * rc), Material.TRANSFORMER);
        for (int s : new int[]{-1, 1})
            u.box(new double[]{xc - .05 * k, cover, z + s * .35 * k - .02 * k}, new double[]{xc + .05 * k, yc - .6 * rc, z + s * .35 * k + .02 * k}, Material.STEELWORK, false);
        var riser = new Frame(new double[]{xc - .09 * k, 0, z + .15 * k}, new double[]{0, 1, 0}, new double[]{1, 0, 0});
        u.mesh.cylinder(riser, .022 * k, cover, yc - .7 * rc, 6, Material.PIPE);
        u.box(new double[]{xc - .125 * k, cover + .02 * k, z + .115 * k}, new double[]{xc - .055 * k, cover + .07 * k, z + .185 * k}, Material.CABINET, false);
        double zb = z - .61 * k;
        u.mesh.cylinder(new Frame(new double[]{xc, yc, 0}, new double[]{0, 0, 1}, new double[]{0, 1, 0}), .016 * k, zb, z - lc, 6, Material.PIPE);
        var breather = new Frame(new double[]{xc, 0, zb}, new double[]{0, 1, 0}, new double[]{1, 0, 0});
        u.mesh.cylinder(breather, .016 * k, yc - .06 * k, yc + .016 * k, 6, Material.PIPE);
        u.mesh.cylinder(breather, .04 * k, cover + .015 * k, yc - .06 * k, 8, Material.ACTUATOR);
    }

    /**
     * A bank of radiator panels on a transformer's wall at x = {@code wall}, standing {@code depth} out from it (negative to
     * the west), 20 mm clear of it: the panels {@code from} to {@code to} - 1 of six at {@code pitch} round station {@code z},
     * each 50 mm thick (scaled), from {@code low} to {@code high}; a header along the bank's top and bottom, each fed from
     * the tank by a stub between two panels at the bank's middle.
     */
    private static void radiators(ProcessUnit u, double wall, double depth, double z, double pitch, int from, int to, double low, double high, double k) {
        double sign = Math.signum(depth), x0 = wall + sign * .02 * k, x1 = x0 + depth, xh = (x0 + x1) / 2, header = .045 * k;
        for (int i = from; i < to; i++) {
            double zp = z + pitch * (i - 2.5);
            u.box(new double[]{Math.min(x0, x1), low, zp - .025 * k}, new double[]{Math.max(x0, x1), high, zp + .025 * k}, Material.TRANSFORMER, false);
        }
        double z0 = z + pitch * (from - 2.7), z1 = z + pitch * (to - 1 - 2.3), stub = z + pitch * ((from + to) / 2 - 3);
        for (double y : new double[]{low + header, high - header}) {
            u.mesh.cylinder(new Frame(new double[]{xh, y, 0}, new double[]{0, 0, 1}, new double[]{0, 1, 0}), header, z0, z1, 8, Material.TRANSFORMER);
            u.mesh.cylinder(new Frame(new double[]{0, y, stub}, new double[]{1, 0, 0}, new double[]{0, 1, 0}), .8 * header, Math.min(wall, xh), Math.max(wall, xh), 8, Material.TRANSFORMER);
        }
    }

    /**
     * The feed inlet behind the far head (batch 2026-11-24-test-world-desalter, D7; owner, 2026-11-25: "It should also have a
     * 2 pipe + mixer -> 1 pipe as input", "these 2 needs control valve as well to control the feed ratio", the wash water
     * from the east; "holdon inlet should have 2 valves instead of 3", "Static mixer body"). Outward along +z from the head
     * at {@code at}: the feed neck, a static mixer (a plain in-line body between flanges, no actuator and no setting), a tee,
     * the crude control valve and the crude inlet's face ({@code FEED}); from the tee east (+x) the wash water's control
     * valve and its inlet's face ({@code WATER}). The mixer at the first cell centre where it stands {@link #VALVE_GAP} clear
     * of the head, the tee and the crude valve each one cell on, the wash valve one cell east of the tee; each valve the
     * pressure-control casting, actuator up; each face on the first block face past its valve and flange.
     */
    static void feedInlet(ProcessUnit u, double a, double y, double at, double r, double depth, double tangent, double crudeOd, double washOd) {
        var probe = head(Role.FEED, a, y, at, r, depth, tangent, 1, crudeOd, tangent + depth + ProcessUnit.NECK);
        double od = probe.defaultOd(), start = probe.base()[2];
        double zMix = Math.floor(start) + .5;
        double mixerRadius = PipeSizes.flange(od) / 2, mixerHalf = MIXER_LENGTH / 2 + PipeSizes.flangeThickness(od);
        while (!mixerClear(mixerRadius, mixerHalf, at, zMix, y, r, depth, tangent)) zMix += 1;
        double zTee = zMix + 1, zCrude = zTee + 1, xWash = a + 1;
        double crudePlane = Math.ceil(zCrude + ValveGeometry.pressureBodySize(od)[1] + VALVE_GAP + PipeSizes.hub(od) + PipeSizes.flangeThickness(od) - 1e-9);
        double washPlane = Math.ceil(xWash + ValveGeometry.pressureBodySize(washOd)[1] + VALVE_GAP + PipeSizes.hub(washOd) + PipeSizes.flangeThickness(washOd) - 1e-9);
        double ball = .6 * od;
        u.nozzles.add(new Nozzle(Role.FEED, new double[]{a, at, start}, 2, 1, crudePlane - start, od, 0));
        u.rootedNozzle(new Nozzle(Role.WATER, new double[]{a, at, zTee}, 0, 1, washPlane - a, washOd, 0),
                Math.min(washOd / 2, .8 * ball), Material.PIPE);
        staticMixer(u, a, at, zMix, od);
        new Valve(new double[]{a, at, zCrude}, od, 3).draw(u, Material.DESALTER_OIL_IN);
        new Valve(new double[]{xWash, at, zTee}, washOd, 5).draw(u, Material.DESALTER_WATER_IN);
        // The tee: a ball where the wash branch meets the feed line.
        u.mesh.pipework().sphere(new double[]{a, at, zTee}, ball, ProcessUnit.sides(2 * ball), Material.PIPE);
        u.solids.add(ProcessUnit.span(new double[]{a - ball, at - ball, zTee - ball}, new double[]{a + ball, at + ball, zTee + ball}));
    }

    /** The static mixer's body length between its flanges, m (D7; a fixed body, as the castings are). */
    static final double MIXER_LENGTH = .8;

    /** The static mixer on the feed line at ({@code x}, {@code at}, {@code z}), a line of outside {@code od}: a body 1.2 times the line, a flange at each end. */
    static void staticMixer(ProcessUnit u, double x, double at, double z, double od) {
        var frame = new Frame(new double[]{x, at, z}, new double[]{0, 0, 1}, new double[]{0, 1, 0});
        double half = MIXER_LENGTH / 2, body = .6 * od, flange = PipeSizes.flange(od) / 2, thick = PipeSizes.flangeThickness(od);
        int sides = ProcessUnit.sides(2 * flange);
        u.mesh.pipework().cylinder(frame, body, -half, half, sides, Material.PIPE);
        u.mesh.pipework().cylinder(frame, flange, -half - thick, -half, sides, Material.FLANGE);
        u.mesh.pipework().cylinder(frame, flange, half, half + thick, sides, Material.FLANGE);
        u.solids.add(ProcessUnit.span(new double[]{x - flange, at - flange, z - half - thick}, new double[]{x + flange, at + flange, z + half + thick}));
    }

    /** Whether a static mixer of flange radius {@code radius} and half length {@code half} (its flanges' outer faces) centred at {@code z} on a line at height {@code at} stands {@link #VALVE_GAP} clear of the far head. */
    static boolean mixerClear(double radius, double half, double at, double z, double y, double r, double depth, double tangent) {
        for (int j = 0; j <= 20; j++) {
            double e = (y - at - radius + 2 * radius * j / 20) / r;
            if (Math.abs(e) < 1 && z - half < tangent + depth * Math.sqrt(1 - e * e) + VALVE_GAP) return false;
        }
        return true;
    }

    /** The gap a built-in valve's casting keeps from the line's elbow and face flange, and from the vessel, m. */
    static final double VALVE_GAP = .02;

    /**
     * A built-in control valve (D5): the game's pressure-control casting ({@link ValveGeometry#pressureOnPipe}), its centre
     * {@code centre} on a line of outside {@code od} facing {@code facing} (a {@link LineGeometry#STEPS} index), its stem
     * up. It collides as two boxes, the body and the actuator.
     */
    record Valve(double[] centre, double od, int facing) {
        LineGeometry.Key key() {
            return new LineGeometry.Key(TopologyCompiler.Kind.VALVE, facing, 0, PipeSizes.code(od), 0, 0, false);
        }

        /** The transform that places the casting's unit cell: its centre at {@link #centre}. */
        Mesh.Transform place() {
            return new Mesh.Transform(Mesh.Transform.IDENTITY.matrix(), new double[]{centre[0] - .5, centre[1] - .5, centre[2] - .5});
        }

        /**
         * The casting's size on a line of outside {@code od}, m: {body radius about the line, body half length along it,
         * the actuator's cap over the line's centre, the actuator's half width across its stem}.
         */
        static double[] size(double od) {
            double[] body = ValveGeometry.pressureBodySize(od);
            double[][] outline = ValveGeometry.pressureOutline(od);
            double across = 0;
            for (var point : outline) if (point[0] > body[0]) across = Math.max(across, point[1]);
            return new double[]{body[0], body[1], outline[outline.length - 1][0], across};
        }

        void draw(ProcessUnit u, Material cover) {
            var was = u.mesh.transform();
            u.mesh.transform(was.after(place()));
            ValveGeometry.pressureOnPipe(u.mesh, key(), cover);
            // Its data gland on the positioner (D6, O9): the desalter's one data port carries the valve's channels.
            ValveGeometry.gland(u.mesh, key());
            u.mesh.transform(was);
            int axis = (facing & ~1) == 4 ? 0 : (facing & ~1) == 2 ? 2 : 1;
            double[] body = ValveGeometry.pressureBodySize(od), size = size(od);
            double cap = size[2], across = size[3];
            double[] lo = new double[3], hi = new double[3], alo = new double[3], ahi = new double[3];
            for (int i = 0; i < 3; i++) {
                double half = i == axis ? body[1] : body[0];
                lo[i] = centre[i] - half;
                hi[i] = centre[i] + half;
                alo[i] = i == 1 ? centre[1] + body[0] : centre[i] - across;
                ahi[i] = i == 1 ? centre[1] + cap : centre[i] + across;
            }
            u.solids.add(ProcessUnit.span(lo, hi));
            u.solids.add(ProcessUnit.span(alo, ahi));
        }
    }

    /**
     * The interface valve on the brine neck {@code brine} (facing -z) of a vessel whose front head (2:1, axis height
     * {@code y}, radius {@code r}, depth {@code depth}) stands at tangent {@code z0}: as near its face flange as it fits, its
     * body {@link #VALVE_GAP} clear of the flange and any part above the flange's rim inside the face plane; null when its
     * outline across the line does not then stand {@link #VALVE_GAP} clear of the head, on the vessel's centre plane, where
     * the head reaches furthest forward.
     */
    static @Nullable Valve brineValve(Nozzle brine, double y, double r, double depth, double z0) {
        double od = brine.defaultOd(), face = brine.face()[2], back = face + PipeSizes.hub(od) + PipeSizes.flangeThickness(od);
        double rim = PipeSizes.flange(od) / 2, at = brine.base()[1], c = Double.NEGATIVE_INFINITY;
        double[][] outline = ValveGeometry.pressureOutline(od);
        for (var p : outline) c = Math.max(c, (Math.abs(p[0]) <= rim + VALVE_GAP ? back + VALVE_GAP : face) + p[1]);
        for (int k = 0; k + 1 < outline.length; k++)
            for (int j = 0; j <= 20; j++) {
                double t = outline[k][0] + (outline[k + 1][0] - outline[k][0]) * j / 20, w = outline[k][1] + (outline[k + 1][1] - outline[k][1]) * j / 20;
                double e = (y - at - t) / r;
                if (Math.abs(e) < 1 && c + w > z0 - depth * Math.sqrt(1 - e * e) - VALVE_GAP) return null;
            }
        return new Valve(new double[]{brine.base()[0], at, c}, od, 2);
    }

    /**
     * The oil outlet over the crown of a body lying along z (its axis at (x, y), radius {@code r} to its {@code n}
     * vertices) at station {@code z} (owner, 2026-11-25, O7 "H2 across"): a riser from under the crown, where a pipe's
     * largest neck's edge meets it (as {@link ProcessUnit#radial}), an elbow across to the east, and a horizontal neck at
     * the cell centre where the largest line's elbow stands on the crown. Its face is the first block face past the elbow
     * at the default size, the valve's casting and the face's flange, each {@link #VALVE_GAP} apart, and at least
     * {@link ProcessUnit#NECK} past the neck's start.
     */
    static Nozzle crownRun(Role role, double x, double y, double r, int n, double z, double defaultOd) {
        double max = PipeSizes.MAX_OUTSIDE, top = y + r, run = Math.ceil(top + max - .5) + .5, start = x + max;
        double valve = 2 * ValveGeometry.pressureBodySize(defaultOd)[1], flange = PipeSizes.hub(defaultOd) + PipeSizes.flangeThickness(defaultOd);
        double plane = Math.ceil(Math.max(x + defaultOd + valve + flange + 2 * VALVE_GAP, start + ProcessUnit.NECK) - 1e-9);
        return new Nozzle(role, new double[]{start, run, z}, 0, 1, plane - start, defaultOd, y + ProcessUnit.rootUnder(r, n));
    }

    /**
     * A nozzle low on a 2:1 head at the tangent line {@code tangent}, facing {@code sign} along z, at height {@code at}: its
     * default size within 0.85 of the head's radius from the axis, its face on the block face {@code plane}.
     */
    private static Nozzle head(Role role, double a, double y, double at, double r, double depth, double tangent, int sign, double defaultOd, double plane) {
        double e = y - at, edge = (Math.abs(e) + PipeSizes.MAX_OUTSIDE / 2) / r;
        double under = depth * Math.sqrt(Math.max(0, 1 - edge * edge)), start = tangent + sign * (under - .03);
        double od = Math.min(defaultOd, 2 * (.85 * r - Math.abs(e)));
        return new Nozzle(role, new double[]{a, at, start}, 2, sign, Math.abs(plane - start), od, 0);
    }
}
