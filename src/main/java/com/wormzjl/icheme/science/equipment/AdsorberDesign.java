package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Nozzle;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.Mesh.Frame;
import com.wormzjl.icheme.science.equipment.Mesh.Material;
import com.wormzjl.icheme.science.math.DeterministicMath;

import java.util.ArrayList;
import java.util.List;

/**
 * A set of pressure swing adsorber beds (batch 2026-12-25-pressure-swing-adsorption; the sizes are those of the
 * temperature-swing set it was first drawn as, owner decisions 2026-10-18, NEW_UNITS_PLAN.md): 1 to 4 bed vessels of
 * inside diameter D, 1 to 4.6 m in 0.2 m steps (4 to 5 m is the shipping limit), in a row along the unit's depth at a
 * pitch of D + 2 m, every switching valve and header at grade; {@code support} is the height of their skirts.
 *
 * <p>Proportions: the bed 2 D deep (2.5 to 9 m), the vessel 1.2 m longer tangent to tangent (support balls, cap layer,
 * inlet space), 2:1 heads; the vessels bare and painted (a pressure swing set works near ambient temperature: no
 * insulation, no cladding), each on a skirt 2 to 4 m high flush with its shell, on a concrete ring, an access opening in
 * the skirt's front and the adsorbent's unloading nozzle at 45° under a blind flange at its back. Gas flows up through a
 * bed. Its bottom nozzle (0.12 D) drops inside the skirt to the lower row 0.5 m over grade and turns both ways, out
 * through sleeves in the skirt and each way through an actuated ball valve, into the feed header on the left and the
 * tail gas header on the right. Its top nozzle's line turns over the head, comes down in front of the vessel through the
 * platform to the upper row 1.5 m over grade and turns both ways through a valve into the product header on the left
 * and the equalization and purge header (0.08 D) on the right, which joins the beds only. The headers stand in pairs,
 * one over the other, on posts with an arm under each. The platform ({@link ProcessUnit#squareDeck}) joins the beds at
 * their top tangent, for loading: grating round a square opening per bed, filled to the shell, on beams bracketed off
 * the shells, a caged ladder up its back walked through. The nozzles are header ends: FEED and PRODUCT at the front,
 * REGENERATION_OUTLET (the tail gas) at the back; every other header end is closed by a blind flange.
 */
final class AdsorberDesign extends UnitDesign {
    /**
     * The platform's front edge (frame z), the headers' ends inside the unit's front and back faces, the lower and upper
     * header rows, the concrete rings' height, m.
     */
    static final double FRONT = .5, END = .35, BOTTOM_ROW = .5, UPPER_ROW = 1.5, PLINTH = .15;

    AdsorberDesign() {
        // minLength: The beds: 1 to 4 (two is the least that runs without a stop; a single bed stands for a batch
        // guard bed).
        // Computed in its overrides: minSupport.
        // Layout 5: a pressure swing set (batch 2026-12-25-pressure-swing-adsorption): bare vessels 0.1 m slimmer, every
        // valve and header at grade; FEED, PRODUCT and REGENERATION_OUTLET moved; VENT, NITROGEN, DRAIN and
        // REGENERATION_INLET left.
        super(new Sizes(1, 4.6, .2,
                1, 4,
                Sizes.COMPUTED, 4,
                Orientation.VERTICAL, "adsorber.diameter", "adsorber.beds", "adsorber.skirt", false,
                5));
    }

    /** A new set: two beds, one on feed while the other is cleaned. */
    @Override
    public int defaultLength(double size) {
        return Math.max(minLength(size), Math.min(maxLength(size), 2));
    }

    @Override
    public boolean lengthInMetres() {
        return false;
    }

    /** The skirts: 2 m at least, and room under the bottom head for its nozzle, flanges and the elbow into the lower row. */
    @Override
    public int minSupport(double size, int length) {
        return Math.max(2, (int) Math.ceil(size / 4 + .55 * main(size) + .82 - 1e-9));
    }

    /** The survey's 1.5 + 0.25 D. */
    @Override
    public int defaultSupport(double size, int length) {
        return Math.max(minSupport(size, length), Math.min(maxSupport(), (int) Math.round(1.5 + .25 * size)));
    }

    @Override
    public Line held(EquipmentShape shape) {
        double d = shape.diameter();
        return new Line("adsorber.adsorbent", (int) shape.tangentLength(), number(Math.PI * d * d * bed(d) / 4));
    }

    @Override
    public List<Line> datasheet(EquipmentShape shape) {
        double d = shape.diameter();
        var p = Plan.of(d, (int) shape.tangentLength(), shape.support());
        return List.of(new Line("adsorber", size(d), number(p.bed), number(p.tt)), new Line("adsorber.deck", number(p.walk)));
    }

    /** The adsorbent's depth, m: 2 D, 2.5 to 9 m (L/D over 2; beds over 10 m are rare [GPN, CECA]). */
    static double bed(double d) {
        return Math.max(2.5, Math.min(9, 2 * d));
    }

    /** A bed vessel's tangent-to-tangent length, m: its bed and the room over and under it. */
    static double tangentLength(double d) {
        return bed(d) + 1.2;
    }

    /** The feed, product and tail gas lines (and each bed's nozzles), m: 0.12 D, 0.1 to 0.6. */
    static double main(double d) {
        return PipeSizes.od(.12 * d, .1, .6);
    }

    /** The equalization and purge line, m: 0.08 D, 0.1 to 0.4 (it carries one bed's gas to another, a part of the feed). */
    static double purge(double d) {
        return PipeSizes.od(.08 * d, .1, .4);
    }

    /** An actuated ball valve's length flange to flange, m (ASME B16.10 long pattern, about 1.3 bores and the flanges). */
    static double valveLength(double od) {
        return .25 + 1.3 * od;
    }

    /**
     * A set's sizes, m, frame y up from the ground and z back from its front face: the bed's radius and the shell's
     * outside (the skirt's too), the bed's depth and the vessel's tangent-to-tangent length, the bottom and top tangents,
     * the platform's walking level (the top tangent), the openings' half side, the platform's walkway width and half
     * width, the beds' pitch, the first bed's axis, the platform's back edge, the back face, the main and the equalization
     * line sizes, the headers' offset from the beds' axis line, how far in front of its bed's axis a top line comes down,
     * and the beds' axis line (frame x).
     */
    record Plan(double d, int beds, int support, double r, double rs, double bed, double tt, double bottom, double top, double walk, double hole,
                double width, double half, double pitch, double z0, double zb, double back, double main, double purge, double k, double rho, double a) {
        static Plan of(double d, int beds, int support) {
            double r = d / 2, rs = r + .02, bed = AdsorberDesign.bed(d), tt = tangentLength(d), bottom = support, top = bottom + tt;
            double hole = rs + .12, width = .9 + .05 * d, half = hole + width, pitch = d + 2;
            double z0 = FRONT + width + hole, zb = z0 + (beds - 1) * pitch + hole + width, back = Math.ceil(zb + 1);
            double main = AdsorberDesign.main(d), purge = AdsorberDesign.purge(d), rm = main / 2;
            // A header stands off the beds' axis line by the skirt, the valve and the header's own radius, with 0.1 m
            // between them.
            double k = Math.max(2, Math.ceil(rs + .15 + valveLength(main) + .1 + rm - 1e-9));
            // A top line comes down clear of its bed's opening in the platform and of that opening's beam.
            double rho = hole + ProcessUnit.FLANGE_BEAM + rm + .05;
            double a = Math.ceil(Math.max(half, k + .5) - .5) + .5;
            return new Plan(d, beds, support, r, rs, bed, tt, bottom, top, top, hole, width, half, pitch, z0, zb, back, main, purge, k, rho, a);
        }

        /** Bed {@code i}'s axis, frame z. */
        double z(int i) {
            return z0 + i * pitch;
        }

        /** The top head over radius {@code rho}. */
        double head(double rho) {
            double depth = d / 4 + .02;
            return top + depth * Math.sqrt(Math.max(0, 1 - rho * rho / (rs * rs)));
        }
    }

    private static final double[] UP = {0, 1, 0}, X = {1, 0, 0}, Z = {0, 0, 1};

    @Override
    void build(ProcessUnit u) {
        var p = Plan.of(u.shape.diameter(), (int) u.shape.tangentLength(), u.shape.support());
        for (int i = 0; i < p.beds; i++) {
            double z = p.z(i);
            bed(u, p, z);
            topLine(u, p, z);
            bottomLine(u, p, z);
            unloading(u, p, z);
            manway(u, p, z);
            brackets(u, p, z, i == 0, i == p.beds - 1);
        }
        deck(u, p);
        supports(u, p);
        headers(u, p);
        // The set registers as one device, at the foot of its first bed.
        u.fluidPoint = new double[]{p.a, p.bottom + .01, p.z(0)};
    }

    /**
     * A bed's vessel: the concrete ring, the skirt with its base ring, anchor chairs (from 1.5 m) and access opening, the
     * bottom head inside it, the bare painted shell and top head flush over it.
     */
    private static void bed(ProcessUnit u, Plan p, double z) {
        double a = p.a, d = p.d, rs = p.rs;
        int n = ProcessUnit.sides(2 * rs);
        var axis = new double[]{a, 0, z};
        var up = Frame.of(axis, 1, 1);
        u.mesh.cylinder(up, rs + .25, 0, PLINTH, n, Material.CONCRETE);
        u.solids.add(ProcessUnit.Solid.rod(axis, 1, 0, PLINTH, rs + .25, 0));
        // The skirt on its base ring, the anchor chairs between its openings.
        u.mesh.prism(up, rs, PLINTH, p.bottom, n, Material.SUPPORT);
        u.mesh.prism(up, rs + .1, PLINTH, PLINTH + .03, n, Material.SUPPORT);
        u.mesh.annulus(up, rs, rs + .1, PLINTH + .03, n, 1, Material.SUPPORT);
        if (d >= 1.5 - 1e-9) {
            int chairs = 4 * Math.max(2, (int) Math.round(2 * Math.PI * rs / 4));
            for (int k = 0; k < chairs; k++) {
                double t = 2 * Math.PI * (k + .5) / chairs, c = DeterministicMath.cos(t), s = DeterministicMath.sin(t);
                u.mesh.block(new double[]{a + (rs + .06) * c, PLINTH + .155, z + (rs + .06) * s}, new double[]{.05 * c, 0, .05 * s}, new double[]{0, .125, 0},
                        new double[]{-.09 * s, 0, .09 * c}, Material.SUPPORT);
            }
        }
        u.solids.add(ProcessUnit.Solid.rod(axis, 1, PLINTH, p.bottom, rs, 0));
        u.round(a, z, PLINTH, p.bottom, rs, 1);
        double ro = Math.min(.3, .15 + .05 * d), yc = PLINTH + .25 + ro;
        var opening = Frame.of(new double[]{a, yc, z}, 2, -1);
        int no = ProcessUnit.sides(2 * ro + .1);
        u.mesh.ring(opening, ro, ro + .05, rs - .06, rs + .06, no, 2, Material.SUPPORT);
        u.mesh.annulus(opening, 0, ro, rs + .01, no, 1, Material.OPENING);
        // The bottom head inside the skirt closes the bed's inside; the bed encloses with both of its heads.
        u.mesh.head(Frame.of(axis, 1, -1), rs, -p.bottom, d / 4 + .02, n, Material.HEAD);
        // The shell from the skirt's top and the top head, bare.
        u.mesh.prism(up, rs, p.bottom, p.top, n, Material.SHELL);
        u.mesh.head(up, rs, p.top, d / 4 + .02, n, Material.HEAD);
        u.solids.add(ProcessUnit.Solid.rod(axis, 1, p.bottom, p.top, rs, d / 4 + .02));
        u.volumes.add(ProcessUnit.Solid.rod(axis, 1, p.bottom, p.top, .94 * p.r, .9 * d / 4, .9 * d / 4));
        u.round(a, z, p.bottom, p.top, rs, 1);
    }

    /**
     * A bed's top line (its product end): the nozzle on the head's apex, the flange pair, the line over the head and down
     * in front of the vessel, through a collar in the platform and held off the shell by guides, to its tee in the upper
     * row; from the tee the product line left and the equalization and purge line right, each through its valve.
     */
    private static void topLine(ProcessUnit u, Plan p, double z) {
        double a = p.a, rm = p.main / 2, rp = p.purge / 2, apex = p.head(0), y = UPPER_ROW, zd = z - p.rho;
        nozzle(u, new double[]{a, 0, z}, 1, apex, p.main);
        double over = apex + .27 + Math.max(.3, 1.5 * p.main);
        u.pipe(rm, Material.PIPE, true, new double[]{a, apex + .24, z}, new double[]{a, over, z}, new double[]{a, over, zd}, new double[]{a, y, zd});
        var down = Frame.of(new double[]{a, 0, zd}, 1, 1);
        int n = PipeSizes.sides(2 * rm + .1);
        u.mesh.ring(down, rm + .005, rm + .05, p.walk - .02, p.walk + .1, n, 3, Material.STEELWORK);
        for (double yc = p.bottom + 1; yc < p.top - .4; yc += 3) {
            u.mesh.ring(down, rm, rm + .015, yc - .05, yc + .05, n, 3, Material.STEELWORK);
            u.box(new double[]{a - .05, yc - .04, zd + rm}, new double[]{a + .05, yc + .04, z - p.rs + .02}, Material.STEELWORK, false);
        }
        double half = ProcessUnit.tee(u.mesh.pipework(Role.PRODUCT), Frame.of(new double[]{0, y, zd}, 0, 1), a, rp, rm, rm, Material.PIPE);
        u.solids.add(ProcessUnit.Solid.rod(new double[]{0, y, zd}, 0, a - half, a + half, ProcessUnit.teeBody(rm), 0));
        branch(u, a, y, zd, 1, p.k, p.rs + .05, p.main, rm, Role.PRODUCT);
        branch(u, a, y, zd, -1, p.k, p.rs + .05, p.purge, rp, null);
        headerTee(u, a + p.k, y, zd, rm, rm, Role.PRODUCT);
        headerTee(u, a - p.k, y, zd, rp, rp, null);
    }

    /**
     * A forged tee (ASME B16.9) on a header along z of outside radius {@code r}, at a branch of outside radius {@code rb}:
     * its body with bevelled ends, in the finish of {@code port}'s line, if any.
     */
    private static void headerTee(ProcessUnit u, double x, double y, double z, double r, double rb, Role port) {
        var pipework = port == null ? u.mesh.pipework() : u.mesh.pipework(port);
        var f = Frame.of(new double[]{x, y, 0}, 2, 1);
        double half = ProcessUnit.tee(pipework, f, z, r, r, rb, Material.PIPE);
        u.solids.add(ProcessUnit.Solid.rod(new double[]{x, y, 0}, 2, z - half, z + half, ProcessUnit.teeBody(r), 0));
    }

    /**
     * A bed's bottom line (its feed end): the nozzle under the bottom head's apex, the flange pair, the drop inside the
     * skirt to the lower row, and from its tee the feed line left and the tail gas line right, out through sleeves in the
     * skirt and each through its valve.
     */
    private static void bottomLine(ProcessUnit u, Plan p, double z) {
        double a = p.a, rm = p.main / 2, apex = p.bottom - p.d / 4 - .02, y = BOTTOM_ROW;
        nozzle(u, new double[]{a, 0, z}, -1, apex, p.main);
        u.pipe(rm, Material.PIPE, true, new double[]{a, y, z}, new double[]{a, apex - .24, z});
        double half = ProcessUnit.tee(u.mesh.pipework(Role.FEED), Frame.of(new double[]{0, y, z}, 0, 1), a, rm, rm, rm, Material.PIPE);
        u.solids.add(ProcessUnit.Solid.rod(new double[]{0, y, z}, 0, a - half, a + half, ProcessUnit.teeBody(rm), 0));
        branch(u, a, y, z, 1, p.k, p.rs + .05, p.main, rm, Role.FEED);
        branch(u, a, y, z, -1, p.k, p.rs + .05, p.main, rm, Role.REGENERATION_OUTLET);
        headerTee(u, a + p.k, y, z, rm, rm, Role.FEED);
        headerTee(u, a - p.k, y, z, rm, rm, Role.REGENERATION_OUTLET);
        for (int sx = -1; sx <= 1; sx += 2)
            u.mesh.ring(Frame.of(new double[]{a, y, z}, 0, sx), rm + .02, rm + .07, p.rs - .04, p.rs + .06, ProcessUnit.sides(2 * rm + .14), 3, Material.SUPPORT);
    }

    /** A head's nozzle on the vertical through {@code axis} (its y unused), out from {@code apex} along y {@code sign}: neck, flange pair and bolts, 0.27 m. */
    private static void nozzle(ProcessUnit u, double[] axis, int sign, double apex, double od) {
        var pipework = u.mesh.pipework();
        double r = od / 2, fl = PipeSizes.flange(od) / 2;
        var f = Frame.of(axis, 1, sign);
        int n = ProcessUnit.sides(2 * fl);
        double at = sign * apex;
        pipework.prism(f, r, at - .1, at + .15, n, Material.PIPE);
        pipework.cylinder(f, fl, at + .15, at + .21, n, Material.FLANGE);
        pipework.cylinder(f, fl, at + .21, at + .27, n, Material.FLANGE);
        pipework.flangeBolts(f, od, r + .01, fl, at + .27, 1, Material.BOLT);
        u.solids.add(ProcessUnit.Solid.rod(axis, 1, Math.min(apex - .1 * sign, apex + .27 * sign), Math.max(apex - .1 * sign, apex + .27 * sign), fl, 0));
    }

    /**
     * A line from its tee at (a, y, z) out along x (side {@code sx}) to the header {@code k} away: its bare pipe ({@code r}
     * out, in the finish of the line {@code port} joins, if any) and its valve of {@code od} half way between {@code clear}
     * and the header.
     */
    private static void branch(ProcessUnit u, double a, double y, double z, int sx, double k, double clear, double od, double r, Role port) {
        double lv = valveLength(od), mid = (clear + .1 + k - r - .1) / 2;
        double[][] runs = {{0, mid - lv / 2}, {mid + lv / 2, k}};
        for (var run : runs) {
            double[] from = {a + sx * run[0], y, z}, to = {a + sx * run[1], y, z};
            if (port == null) u.pipe(r, Material.PIPE, true, from, to);
            else u.pipe(r, Material.PIPE, true, port, from, to);
        }
        valve(u, new double[]{a + sx * mid, y, z}, od, lv);
    }

    /**
     * A switching valve (four a bed: feed, tail gas, product, equalization and purge) on a line of {@code od} along x,
     * centred at c, {@code length} from pipe to pipe: at each end the pipe's flange bolted to the valve's, the valve's
     * neck, and between them the automated ball valve of the pipelines with its rack-and-pinion (from 0.3 m scotch-yoke)
     * actuator, switch box and pilot valve ({@link ValveGeometry#automated}). The valve collides to its flanges; its
     * actuator does not (owner, 2026-12-25: a valve's operator blocks the way).
     */
    private static void valve(ProcessUnit u, double[] c, double od, double length) {
        var pipework = u.mesh.pipework();
        double r = od / 2, fl = PipeSizes.flange(od) / 2, half = length / 2, plate = PipeSizes.flangeThickness(od), joint = .006;
        double body = Math.min(ValveGeometry.shutoffHalf(od), half - 2 * plate - joint);
        int n = PipeSizes.sides(od);
        for (int side = -1; side <= 1; side += 2) {
            var f = Frame.of(new double[]{c[0], c[1], c[2]}, 0, side);
            pipework.cylinder(f, fl, half - plate, half, n, Material.FLANGE);
            pipework.cylinder(f, fl, half - 2 * plate - joint, half - plate - joint, n, Material.FLANGE);
            pipework.prism(f, (r + fl) / 2, half - plate - joint, half - plate, n, Material.OPENING);
            pipework.prism(f, 1.1 * r, body - .02, half - 2 * plate - joint, n, Material.FLANGE);
            pipework.flangeBolts(f, od, r + .01, fl, half, 1, Material.BOLT);
        }
        ValveGeometry.automated(u.mesh, c, od);
        u.solids.add(ProcessUnit.Solid.rod(new double[]{0, c[1], c[2]}, 0, c[0] - half, c[0] + half, fl, 0));
    }

    /**
     * The adsorbent's unloading nozzle (DN 100 to 300) out of the bottom head at 45° towards the back, through the skirt,
     * under a blind flange: as near the axis as keeps its flange over the concrete ring.
     */
    private static void unloading(ProcessUnit u, Plan p, double z) {
        var pipework = u.mesh.pipework();
        double od = PipeSizes.od(.06 * p.d, .1, .3), ru = od / 2, fl = PipeSizes.flange(od) / 2, depth = p.d / 4 + .02, s = Math.sqrt(.5);
        for (double k = .6; k < .85; k += .1) {
            double rho = k * p.r, y0 = p.bottom - depth * Math.sqrt(1 - k * k), out = p.rs - rho + .25;
            if (y0 - out - fl * s < PLINTH + .15) continue;
            var f = new Frame(new double[]{p.a, y0, z + rho}, new double[]{0, -s, s}, X);
            double length = out * Math.sqrt(2);
            int n = ProcessUnit.sides(2 * fl);
            pipework.prism(f, ru, -.05, length, n, Material.PIPE);
            pipework.cylinder(f, fl, length, length + .06, n, Material.FLANGE);
            pipework.cylinder(f, fl, length + .06, length + .12, n, Material.FLANGE);
            pipework.flangeBolts(f, od, ru + .01, fl, length + .12, 1, Material.BOLT);
            double[] c = f.along(length + .06);
            u.solids.add(ProcessUnit.Solid.box(new double[]{c[0] - fl, c[1] - fl, c[2] - fl}, new double[]{c[0] + fl, c[1] + fl, c[2] + fl}));
            return;
        }
    }

    /**
     * The loading manway on the top head towards the back left, clear of the top line, sized from the shared access
     * catalog where it fits beside the top nozzle. A fitted opening below 500 mm is an inspection hatch; none under
     * 0.25 m. Its neck, flange and bolted cover, and the davit at its back-right edge with its arm over the cover.
     */
    private static void manway(ProcessUnit u, Plan p, double z) {
        double rs = p.rs, riser = PipeSizes.flange(p.main) / 2, s = Math.sqrt(.5);
        double size = Manway.preferredSize(p.d), cover = 0, rho = 0;
        for (; size >= .25 - 1e-9; size -= .05) {
            cover = .6 * size + .01;
            rho = riser + .06 + cover;
            if (rho + cover <= .9 * rs) break;
        }
        if (size < .25 - 1e-9) return;
        double mx = p.a + rho * s, mz = z + rho * s, surface = p.head(rho), face = surface + .3;
        var f = Frame.of(new double[]{mx, 0, mz}, 1, 1);
        int n = ProcessUnit.sides(2 * cover);
        u.mesh.prism(f, size / 2, surface - .1, face - .06, n, Material.SHELL);
        u.mesh.cylinder(f, cover, face - .06, face, n, Material.FLANGE);
        u.mesh.cylinder(f, cover, face, face + .06, n, Material.FLANGE);
        u.mesh.bolts(f, size, size / 2 + .02, cover, face + .06, 1, Material.BOLT);
        u.solids.add(ProcessUnit.Solid.rod(new double[]{mx, 0, mz}, 1, surface - .1, face + .06, cover, 0));
        double px = mx - (cover + .08) * s, pz = mz + (cover + .08) * s, pr = Math.sqrt((px - p.a) * (px - p.a) + (pz - z) * (pz - z));
        if (pr > .9 * rs) return;
        double top = face + .7 + .2 * size, post = .03 + .005 * p.d;
        u.mesh.cylinder(Frame.of(new double[]{px, 0, pz}, 1, 1), post, p.head(pr) - .05, top, 8, Material.PIPE);
        u.mesh.bar(new double[]{px, top - .03, pz}, new double[]{mx, top - .03, mz}, .05, UP, Material.PIPE);
        u.mesh.bar(new double[]{mx, top - .05, mz}, new double[]{mx, top - .3, mz}, .025, X, Material.PIPE);
        u.solids.add(ProcessUnit.Solid.rod(new double[]{px, 0, pz}, 1, p.head(pr), top, post, 0));
    }

    /**
     * The platform's brackets off a bed's shell: a beam out under the deck's edge beams on its left and right (and to
     * the front on the first bed, to the back on the last), each with a strut down to a pad on the shell. The first bed's
     * front bracket is a pair, one to each side of the top line coming down there.
     */
    private static void brackets(ProcessUnit u, Plan p, double z, boolean first, boolean last) {
        double level = p.walk - Access.DECK, lo = level - beam(p.d), drop = .8 + .15 * p.d, reach = p.half - .15, aside = p.main / 2 + .25;
        for (int k = 0; k < 4; k++) {
            int dx = k == 0 ? 1 : k == 1 ? -1 : 0, dz = k == 2 ? -1 : k == 3 ? 1 : 0;
            if (dz < 0 && !first || dz > 0 && !last) continue;
            for (double off : dz < 0 ? new double[]{-aside, aside} : new double[]{0}) {
                double a = p.a + off, rr = Math.sqrt(p.rs * p.rs - off * off);
                double[] near = {a + dx * (rr - .02), 0, z + dz * (rr - .02)}, far = {a + dx * reach, 0, z + dz * reach};
                double[] across = {dz * .06, 0, dx * .06};
                u.box(new double[]{Math.min(near[0], far[0]) - Math.abs(across[0]), lo, Math.min(near[2], far[2]) - Math.abs(across[2])},
                        new double[]{Math.max(near[0], far[0]) + Math.abs(across[0]), level, Math.max(near[2], far[2]) + Math.abs(across[2])}, Material.STEELWORK, true);
                double foot = lo - drop, toe = rr + .7 * (reach - rr);
                u.mesh.bar(new double[]{a + dx * rr, foot, z + dz * rr}, new double[]{a + dx * toe, lo, z + dz * toe}, .1, new double[]{dz, 0, dx}, Material.STEELWORK);
                u.mesh.block(new double[]{a + dx * (rr + .01), foot + .1, z + dz * (rr + .01)}, new double[]{dx * .02, 0, dz * .02}, new double[]{0, .18, 0},
                        new double[]{dz * .1, 0, dx * .1}, Material.STEELWORK);
            }
        }
    }

    /** The platform's beams' depth, m. */
    private static double beam(double d) {
        return .2 + .02 * d;
    }

    /**
     * The platform at the top tangent ({@link ProcessUnit#squareDeck}): grating on its beams round each bed's square
     * opening, filled to the shell, railed round its edges but where the ladder lands at the back, the pieces between
     * the beds without rails; its frame of beams along its edges and the openings' sides, and the caged ladder up its back
     * ({@link #climb}).
     */
    private static void deck(ProcessUnit u, Plan p) {
        double a = p.a, h = p.hole, half = p.half, level = p.walk - Access.DECK;
        var centres = new double[p.beds];
        for (int i = 0; i < p.beds; i++) centres[i] = p.z(i);
        u.squareDeck(a - half, a + half, FRONT, p.zb, level, 2, a, h, centres, p.rs + .04, 32, Access.RAILED | Access.WALL_EDGE, new double[][]{null, null, {a - Access.WALK_THROUGH, a + Access.WALK_THROUGH}, null}, null);
        climb(u, p);
        double lo = level - beam(p.d), fb = ProcessUnit.FLANGE_BEAM / 2;
        for (double off : new double[]{h + fb, half - fb})
            for (int s = -1; s <= 1; s += 2) u.box(new double[]{a + s * off - fb, lo, FRONT}, new double[]{a + s * off + fb, level, p.zb}, Material.STEELWORK, true);
        var ends = new ArrayList<Double>(List.of(FRONT + fb, p.zb - fb));
        for (int i = 0; i < p.beds; i++) {
            ends.add(p.z(i) - h - fb);
            ends.add(p.z(i) + h + fb);
        }
        for (double zz : ends) u.box(new double[]{a - half, lo, zz - fb}, new double[]{a + half, level, zz + fb}, Material.STEELWORK, true);
    }

    /**
     * The caged ladder up the platform's back, walked through onto it at the opening in its rail ({@link ProcessUnit#climb}),
     * however long (owner 2026-12-01: no rest platforms).
     */
    private static void climb(ProcessUnit u, Plan p) {
        double a = p.a, z = p.zb, x0 = a - .6, x1 = a + 1.6;
        u.climb(new Access.Line(new double[]{x0, 0, z}, X, Z, x1 - x0), 0, p.walk, .6);
    }

    /**
     * The headers' supports, in front of the first top line, between the beds (half way from one bed's lower valves to
     * the next bed's upper ones) and behind the platform: on each side a post on a base plate inside the pair of headers,
     * an arm out under each header and a shoe on it.
     */
    private static void supports(ProcessUnit u, Plan p) {
        double rm = p.main / 2, rp = p.purge / 2;
        var stations = new ArrayList<Double>(List.of(END + .17, p.zb - .1));
        for (int i = 0; i + 1 < p.beds; i++) stations.add((p.z(i) + p.z(i + 1) - p.rho) / 2);
        for (double zz : stations)
            for (int s = -1; s <= 1; s += 2) {
                double x = p.a + s * p.k, post = p.a + s * (p.k - rm - .16), upper = s > 0 ? rm : rp;
                u.post(post, zz, 0, UPPER_ROW - upper - .04, .12, true);
                for (double[] row : new double[][]{{BOTTOM_ROW, rm}, {UPPER_ROW, upper}}) {
                    double seat = row[0] - row[1] - .04;
                    u.box(new double[]{Math.min(post, x + s * .12), seat - .1, zz - .05}, new double[]{Math.max(post, x + s * .12), seat, zz + .05}, Material.STEELWORK, false);
                    u.box(new double[]{x - .08, seat, zz - .1}, new double[]{x + .08, row[0] - row[1] + .01, zz + .1}, Material.STEELWORK, false);
                }
            }
    }

    /**
     * The four headers along the row, a pair on each side, and their ends. Left: the feed header in the lower row and
     * the product header in the upper, FEED and PRODUCT at the front, each face on a block face END beyond the header's
     * end, both closed behind the last support. Right: the tail gas header in the lower row, closed at the front, with
     * REGENERATION_OUTLET at the back; the equalization and purge header in the upper row, closed at both ends.
     */
    private static void headers(ProcessUnit u, Plan p) {
        double rm = p.main / 2, rp = p.purge / 2, e0 = END, e1 = p.back - END, front = END - .15, shut = p.zb + .25;
        double left = p.a + p.k, right = p.a - p.k, usual = PipeSizes.od(.1 * p.d, .05, p.main);
        for (int row = 0; row < 2; row++) {
            double y = row == 0 ? BOTTOM_ROW : UPPER_ROW;
            var role = row == 0 ? Role.FEED : Role.PRODUCT;
            u.pipe(rm, Material.PIPE, true, role, new double[]{left, y, e0}, new double[]{left, y, shut - .09});
            cap(u.mesh.pipework(role), left, y, e0, rm, -1);
            blind(u, left, y, shut, 1, p.main, role);
            u.rootedNozzle(new Nozzle(role, new double[]{left, y, e0 + .03}, 2, -1, e0 + .03, usual, 0), rm, Material.PIPE);
        }
        u.pipe(rm, Material.PIPE, true, Role.REGENERATION_OUTLET, new double[]{right, BOTTOM_ROW, front + .09}, new double[]{right, BOTTOM_ROW, e1});
        blind(u, right, BOTTOM_ROW, front, -1, p.main, Role.REGENERATION_OUTLET);
        cap(u.mesh.pipework(Role.REGENERATION_OUTLET), right, BOTTOM_ROW, e1, rm, 1);
        u.rootedNozzle(new Nozzle(Role.REGENERATION_OUTLET, new double[]{right, BOTTOM_ROW, e1 - .03}, 2, 1, END + .03, usual, 0), rm, Material.PIPE);
        u.pipe(rp, Material.PIPE, true, new double[]{right, UPPER_ROW, front + .09}, new double[]{right, UPPER_ROW, shut - .09});
        blind(u, right, UPPER_ROW, front, -1, p.purge, null);
        blind(u, right, UPPER_ROW, shut, 1, p.purge, null);
    }

    /** A header's end face at z, facing {@code sign} along z, with the pipe's facets ({@link PipeSizes#sides}, as the kit's {@link ProcessUnit#pipe}). */
    private static void cap(Mesh pipework, double x, double y, double z, double r, int sign) {
        pipework.annulus(Frame.of(new double[]{x, y, 0}, 2, 1), 0, r, z, PipeSizes.sides(2 * r), sign, Material.PIPE);
    }

    /**
     * A blind flange closing a header along z of {@code od} at {@code z}, its face looking along z {@code sign}: the
     * header's flange and the blind bolted to it, 0.12 m, in the finish of {@code port}'s line, if any. The caller ends
     * the header inside it.
     */
    private static void blind(ProcessUnit u, double x, double y, double z, int sign, double od, Role port) {
        var pipework = port == null ? u.mesh.pipework() : u.mesh.pipework(port);
        double fl = PipeSizes.flange(od) / 2, at = sign * z;
        var f = Frame.of(new double[]{x, y, 0}, 2, sign);
        int n = ProcessUnit.sides(2 * fl);
        pipework.cylinder(f, fl, at - .12, at - .06, n, Material.FLANGE);
        pipework.cylinder(f, fl, at - .06, at, n, Material.FLANGE);
        pipework.bolts(f, od, od / 2 + .01, fl, at, 1, Material.BOLT);
        u.solids.add(ProcessUnit.Solid.rod(new double[]{x, y, 0}, 2, Math.min(z, z - sign * .12), Math.max(z, z - sign * .12), fl, 0));
    }
}
