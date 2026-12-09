package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Nozzle;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.Mesh.Frame;
import com.wormzjl.icheme.science.equipment.Mesh.Material;
import com.wormzjl.icheme.science.equipment.ProcessUnit.Solid;
import com.wormzjl.icheme.science.equipment.design.UnitRatings;
import com.wormzjl.icheme.science.math.DeterministicMath;

import java.util.List;

/** A kettle reboiler ({@link #build}): bundle 0.5 to 2 m in a shell of 1.6 bundles, tubes three bundles to 10 m long; in reboiler
 * service by default, or in steam service (shape fields 20, {@link EquipmentShape.Service}): one dimension, its shell, and the
 * steam service's valves drawn (layout 3), so the service is part of the layout. */
final class KettleDesign extends UnitDesign {
    KettleDesign() {
        // minSupport: The kettle's bottom 2 m up leaves a block under its bottom nozzles for their pipes.
        // Computed in its overrides: minLength.
        // Layout 2: the standard service case (K-A, batch 2026-12-01-equipment-visual-refinements). Layout 3: the bundle on
        // the shell's bottom (TEMA K), the steam service's valves (batch 2026-12-09-boiler-revision, D2 and D10).
        super(new Sizes(.5, 2, ProcessUnit.SHELL_STEP,
                Sizes.COMPUTED, 10,
                2, EquipmentShape.MAX_SUPPORT,
                Orientation.HORIZONTAL, "bundle", "tubes", "kettle_bottom", false,
                3));
    }

    @Override
    public int minLength(double size) {
        return Math.max(2, (int) Math.ceil(3 * size - 1e-9));
    }

    /**
     * In steam service the kettle has one dimension, its shell's diameter (the owner, batch 2026-12-09-boiler-revision D1):
     * the row shows the shell, 1.25 to 3.25 m (the shells {@link UnitRatings#kettleShell} gives over the bundles from
     * {@link #minSize(EquipmentShape.Service)}); the stored size stays the bundle, the shell over 1.6; the tubes follow
     * ({@link #defaultLength(double, EquipmentShape.Service)}).
     */
    @Override
    public String sizeRow(EquipmentShape.Service service) {
        return service == EquipmentShape.Service.STEAM_GENERATOR ? "kettle_shell" : sizeRow();
    }

    @Override
    public String sizeText(double size, EquipmentShape.Service service) {
        return service == EquipmentShape.Service.STEAM_GENERATOR ? size(UnitRatings.kettleShell(size)) : sizeText(size);
    }

    @Override
    public String lengthRow(EquipmentShape.Service service) {
        return service == EquipmentShape.Service.STEAM_GENERATOR ? null : lengthRow();
    }

    @Override
    public boolean fixedProportions(EquipmentShape.Service service) {
        return service == EquipmentShape.Service.STEAM_GENERATOR || fixedProportions();
    }

    /** The steam kettle's tubes, m: 3.1 shells, whole metres, within the range: 3, 4, 5, 7, 8, 9 and 10 m over the seven shells. */
    @Override
    public int defaultLength(double size, EquipmentShape.Service service) {
        if (service != EquipmentShape.Service.STEAM_GENERATOR) return defaultLength(size);
        return Math.clamp((int) Math.ceil(STEAM_TUBES_PER_SHELL * UnitRatings.kettleShell(size) - 1e-9), minLength(size), maxLength(size));
    }

    /** A steam kettle's tubes per metre of its shell's diameter (D1). */
    static final double STEAM_TUBES_PER_SHELL = 3.1;

    /**
     * The least shell in steam service, m (batch 2026-12-09-boiler-revision, the main thread's option 2 under the owner's
     * decision D, open to the owner's veto): a steam drum keeps 150 mm and 0.12 Ds of steam space over its level, and on a
     * 0.75 m shell the level's minimums leave 94 mm. The 0.75 m kettle stays a reboiler; a saved steam one still loads and runs.
     */
    public static final double STEAM_LEAST_SHELL = 1.25;

    /** The least bundle whose shell is {@link #STEAM_LEAST_SHELL} or more in steam service; every bundle in reboiler service. */
    @Override
    public double minSize(EquipmentShape.Service service) {
        if (service != EquipmentShape.Service.STEAM_GENERATOR) return minSize();
        for (double size = minSize(); size <= maxSize() + 1e-9; size = step(size, 1))
            if (UnitRatings.kettleShell(size) >= STEAM_LEAST_SHELL - 1e-9) return size;
        return maxSize();
    }

    @Override
    public Line held(EquipmentShape shape) {
        double d = shape.diameter();
        return new Line("kettle_surface", size(UnitRatings.kettleShell(d)), number(UnitRatings.tubeSurface(d, shape.tangentLength())));
    }

    /**
     * The kettle's datasheet: its bundle and tubes; in steam service (shape fields 20, steam generation batch, WP5,
     * {@link EquipmentShape.Service}) a line that says its shell raises steam as a boiler unit: FEED its feedwater, VAPOUR_OUTLET
     * its steam, LIQUID_OUTLET past the weir its blowdown, no nozzle added.
     */
    @Override
    public List<Line> datasheet(EquipmentShape shape) {
        double d = shape.diameter(), tubes = shape.tangentLength();
        var bundle = new Line("bundle", size(d), size(UnitRatings.kettleShell(d)));
        var surface = new Line("tubes", number(tubes), number(UnitRatings.tubeSurface(d, tubes)));
        return shape.steamService() ? List.of(bundle, surface, new Line("kettle_steam_service")) : List.of(bundle, surface);
    }

    /**
     * A kettle reboiler (TEMA AKT) lying along z, its kettle's bottom {@code support} up: the channel at the front (steam
     * in at its top, condensate out at its bottom), a cone up to the kettle's shell (1.6 times the bundle), the shell
     * (liquid fed low at its front, vapour out on top) and its back head, where the product leaves low behind the weir.
     */
    @Override
    void build(ProcessUnit u) {
        double db = u.shape.diameter(), rb = db / 2, dk = UnitRatings.kettleShell(db), rk = dk / 2, y = u.shape.support() + rk, a = ProcessUnit.centre(rk);
        // The bundle lies on the shell's bottom (TEMA K, batch 2026-12-09-boiler-revision, D2): its lowest tubes BUNDLE_CLEARANCE
        // shells over the bottom; the channel on the bundle's axis.
        double yb = u.shape.support() + BUNDLE_CLEARANCE * dk + rb;
        int n = ProcessUnit.sides(dk), nb = ProcessUnit.sides(db);
        double channel = .5 * db + .2, zn = Math.ceil(.08 + channel / 2 - .5) + .5;
        double c0 = zn - channel / 2 - .08, ch1 = zn + channel / 2, cone = Math.max(.3, .6 * (dk - db)), s0 = ch1 + .1 + cone, s1 = s0 + .9 * u.shape.tangentLength() + .3;
        // The channel's flanges at least as wide as their nuts need (as the exchanger's: Mesh.boltLand).
        double cover = rb + Math.max(.1 * rb, Mesh.boltLand(db)), joint = rb + Math.max(.12 * rb, Mesh.boltLand(db));
        var fb = new Frame(new double[]{a, yb, 0}, new double[]{0, 0, 1}, new double[]{0, 1, 0});
        var f = new Frame(new double[]{a, y, 0}, new double[]{0, 0, 1}, new double[]{0, 1, 0});
        u.mesh.ring(fb, 0, cover, c0, c0 + .08, nb, 3, Material.BODY_FLANGE);
        u.mesh.bolts(fb, db, rb, cover, c0, -1, Material.BOLT);
        u.mesh.prism(fb, rb, c0 + .08, ch1, nb, Material.SHELL);
        u.mesh.ring(fb, rb, joint, ch1, ch1 + .1, nb, 3, Material.BODY_FLANGE);
        u.mesh.bolts(fb, db, rb, joint, ch1, -1, Material.BOLT);
        // The eccentric cone: from the channel's joint up to the kettle, flat along its bottom.
        eccentricCone(u, a, yb, 1.05 * rb, ch1 + .1, y, rk, s0, n, Material.SHELL);
        u.mesh.prism(f, rk, s0, s1, n, Material.SHELL);
        u.mesh.head(f, rk, s1, dk / 4, n, Material.HEAD);
        // Channel, cone and kettle collide as drawn and enclose their insides; the eccentric cone's solid is four rods along
        // it, each round the cone's centre at its middle and as wide as the cone's wider end.
        var axis = new double[]{a, y, 0};
        var bundleAxis = new double[]{a, yb, 0};
        u.solids.add(Solid.rod(bundleAxis, 2, c0, ch1 + .1, joint, 0));
        u.volumes.add(Solid.rod(bundleAxis, 2, c0 + .1, ch1 + .1, .94 * rb, 0));
        double cz0 = ch1 + .1;
        for (int i = 0; i < 4; i++) {
            double t0 = i / 4.0, t1 = (i + 1) / 4.0, tm = (t0 + t1) / 2, rr = 1.05 * rb + (rk - 1.05 * rb) * t1;
            var centre = new double[]{a, yb + (y - yb) * tm, 0};
            u.solids.add(Solid.rod(centre, 2, cz0 + (s0 - cz0) * t0, cz0 + (s0 - cz0) * t1, rr, 0));
            u.volumes.add(Solid.rod(centre, 2, cz0 + (s0 + .02 - cz0) * t0, cz0 + (s0 + .02 - cz0) * t1, .94 * (1.05 * rb + (rk - 1.05 * rb) * t0), 0));
        }
        u.solids.add(Solid.rod(axis, 2, s0, s1, rk, dk / 4));
        u.volumes.add(Solid.rod(axis, 2, s0 + .02, s1, .94 * rk, .9 * dk / 4));
        u.round(a, yb, c0, ch1 + .1, rb);
        u.round(a, y, s0, s1, rk);
        // The shell's pool node (W7): its lowest inside cell, under the back of its cylinder, clear of the feed.
        u.fluidPoint = new double[]{a, y - rk + .01, s1 - .25};

        double tube = Math.min(PipeSizes.MAX_OUTSIDE, .4 * db), liquid = Math.min(PipeSizes.MAX_OUTSIDE, db / 2), vapour = Math.min(PipeSizes.MAX_OUTSIDE, dk / 2), flange = PipeSizes.flange(liquid);
        u.radialNozzle(ProcessUnit.radial(Role.TUBE_INLET, a, yb, rb, nb, zn, 1, ColumnStructure.size(.25 * db, tube)), rb, nb);
        u.radialNozzle(ProcessUnit.radial(Role.TUBE_OUTLET, a, yb, rb, nb, zn, -1, ColumnStructure.size(.15 * db, tube)), rb, nb);
        // The feed near the cone, two rows at least behind the channel's outlet (one free block between pipes).
        double zFeed = Math.max(Math.ceil(s0 + flange / 2 + .1 - .5) + .5, zn + 2), zVapour = Math.floor((s0 + s1) / 2) + .5;
        boolean steam = u.shape.steamService();
        double feedOd = ColumnStructure.size(.15 * db, liquid), vapourOd = ColumnStructure.size(.3 * dk, vapour);
        var feed = ProcessUnit.radial(Role.FEED, a, y, rk, n, zFeed, -1, feedOd);
        u.radialNozzle(feed, rk, n);
        // In steam service (batch 2026-12-09-boiler-revision, D10) the feed's control valve on its neck, where the neck holds
        // it, and the steam's stop valve on a riser a block taller than a plain neck.
        if (steam && feed.length() > .55) u.ownLine(Role.FEED, () -> u.valve(a, y - rk - .3, zFeed, feedOd / 2, new double[]{-1, 0, 0}));
        var vapourLine = ProcessUnit.radial(Role.VAPOUR_OUTLET, a, y, rk, n, zVapour, 1, vapourOd);
        if (steam) vapourLine = new Nozzle(Role.VAPOUR_OUTLET, vapourLine.base(), 1, 1, vapourLine.length() + 1, vapourOd, 0);
        u.radialNozzle(vapourLine, rk, n);
        double stopAt = (y + rk + vapourLine.base()[1] + vapourLine.length()) / 2;
        if (steam) u.ownLine(Role.VAPOUR_OUTLET, () -> ProcessUnit.stopValve(u, a, stopAt, zVapour, vapourOd));
        // The product: low on the back head, at the lowest cell centre 0.3 m over the shell's bottom, its default size
        // within 0.85 of the head's radius from the axis; its neck rooted under the head where a pipe's largest neck's
        // edge meets it (owner decision 2026-10-21: a 1 m pipe has a 1 m root).
        double yP = Math.ceil(u.shape.support() + .3 - .5) + .5, e = y - yP, depth = dk / 4;
        double od = Math.min(liquid, 2 * (.85 * rk - Math.abs(e)));
        double edge = (Math.abs(e) + PipeSizes.MAX_OUTSIDE / 2) / rk, under = depth * Math.sqrt(Math.max(0, 1 - edge * edge)), start = s1 + under - .03;
        // In steam service the blowdown's line runs a block further for its control valve.
        double productFace = Math.ceil(s1 + depth + ProcessUnit.NECK) + (steam ? 1 : 0), productOd = ColumnStructure.size(.15 * db, od);
        var product = new Nozzle(Role.LIQUID_OUTLET, new double[]{a, yP, start}, 2, 1, productFace - start, productOd, 0);
        if (edge > 1)
            u.rootedNozzle(product, product.defaultOd() / 2, Material.PIPE);
        else
            u.nozzles.add(product);
        var level = new ProcessUnit.ControlValve(new double[]{a, yP, productFace - .5}, productOd, 3);
        if (steam) u.ownLine(Role.LIQUID_OUTLET, () -> level.draw(u, Material.VALVE_POSITIONER_COVER));
        double w = ProcessUnit.saddleWidth(rk), length = s1 - s0;
        u.saddle(ProcessUnit.saddleAt(s0 + .2 * length, w, s0, s1, zFeed), a, y, rk, w, 0);
        u.saddle(ProcessUnit.saddleAt(s1 - .2 * length, w, s0, s1, zFeed), a, y, rk, w, 0);
    }

    /** The bundle's lowest tubes over the shell's bottom, a share of the shell's diameter (TEMA K; D2). */
    public static final double BUNDLE_CLEARANCE = .05;

    /**
     * An eccentric cone along z from the circle of radius {@code r0} round (a, {@code y0}) at {@code z0} to the circle of
     * {@code r1} round (a, {@code y1}) at {@code z1}, of {@code n} sides, facing out: a TEMA K kettle's reducer, its bottom
     * nearly flat where the circles' bottoms meet.
     */
    static void eccentricCone(ProcessUnit u, double a, double y0, double r0, double z0, double y1, double r1, double z1, int n, Material material) {
        var inside = new double[]{a, (y0 + y1) / 2, (z0 + z1) / 2};
        for (int i = 0; i < n; i++) {
            double t0 = 2 * Math.PI * i / n, t1 = 2 * Math.PI * (i + 1) / n;
            double[] p0 = {a + r0 * DeterministicMath.sin(t0), y0 + r0 * DeterministicMath.cos(t0), z0}, p1 = {a + r0 * DeterministicMath.sin(t1), y0 + r0 * DeterministicMath.cos(t1), z0};
            double[] q0 = {a + r1 * DeterministicMath.sin(t0), y1 + r1 * DeterministicMath.cos(t0), z1}, q1 = {a + r1 * DeterministicMath.sin(t1), y1 + r1 * DeterministicMath.cos(t1), z1};
            u.sheet(List.of(p0, p1, q1), inside, material, false);
            u.sheet(List.of(p0, q1, q0), inside, material, false);
        }
    }

    /**
     * A steam kettle's safety valve foot (batch 2026-12-09-boiler-revision, D4), in the box frame: on the kettle's top on its
     * axis one row behind the steam outlet, or in front of it where the shell ends first (the shortest kettles); null in
     * reboiler service, or where neither row lies on the shell.
     */
    public static double[] reliefFoot(EquipmentShape shape) {
        if (!shape.steamService()) return null;
        double row = reliefRow(shape);
        if (Double.isNaN(row)) return null;
        double dk = UnitRatings.kettleShell(shape.diameter());
        return shape.transform().point(new double[]{ProcessUnit.centre(dk / 2), shape.support() + dk, row});
    }

    /** The safety valve's row along the frame's z ({@link #reliefFoot}), NaN where neither row lies on the shell. */
    static double reliefRow(EquipmentShape shape) {
        double db = shape.diameter(), dk = UnitRatings.kettleShell(db);
        double channel = .5 * db + .2, zn = Math.ceil(.08 + channel / 2 - .5) + .5, ch1 = zn + channel / 2;
        double s0 = ch1 + .1 + Math.max(.3, .6 * (dk - db)), s1 = s0 + .9 * shape.tangentLength() + .3;
        double steam = Math.floor((s0 + s1) / 2) + .5, row = steam + 1;
        if (row > s1 - .3) row = steam - 1;
        return row < s0 + .3 ? Double.NaN : row;
    }

    /**
     * The kettle's side elevation for the Overview's figure in steam service (batch 2026-12-09-boiler-revision, D5), in the
     * frame {@link #build} draws in, from the same numbers: the channel, the eccentric cone flat along its bottom, the shell
     * with its dished back head, the bundle on the shell's bottom ({@link #BUNDLE_CLEARANCE}) as long as the tubes, the weir
     * past it over the top tubes (the figure draws its crest at the level set), the saddles. The instruments' station is the first row beside the
     * steam outlet, toward the front first, on the shell and clear of the safety valve.
     */
    public static BoilerElevation elevation(EquipmentShape shape) {
        double db = shape.diameter(), rb = db / 2, dk = UnitRatings.kettleShell(db), rk = dk / 2, bottom = shape.support();
        double yb = bottom + BUNDLE_CLEARANCE * dk + rb;
        double channel = .5 * db + .2, zn = Math.ceil(.08 + channel / 2 - .5) + .5;
        double c0 = zn - channel / 2 - .08, ch1 = zn + channel / 2, cone = Math.max(.3, .6 * (dk - db)), s0 = ch1 + .1 + cone, s1 = s0 + .9 * shape.tangentLength() + .3;
        double liquid = Math.min(PipeSizes.MAX_OUTSIDE, db / 2), flange = PipeSizes.flange(liquid);
        double zFeed = Math.max(Math.ceil(s0 + flange / 2 + .1 - .5) + .5, zn + 2);
        var pieces = new java.util.ArrayList<BoilerElevation.Piece>();
        double w = ProcessUnit.saddleWidth(rk), length = s1 - s0;
        for (double zc : new double[]{ProcessUnit.saddleAt(s0 + .2 * length, w, s0, s1, zFeed), ProcessUnit.saddleAt(s1 - .2 * length, w, s0, s1, zFeed)})
            pieces.add(new BoilerElevation.Piece(BoilerElevation.Kind.SADDLE, zc - w / 2 - .15, 0, zc + w / 2 + .15, bottom + .12 * dk));
        pieces.add(new BoilerElevation.Piece(BoilerElevation.Kind.CHANNEL, c0, yb - rb, ch1 + .1, yb + rb));
        pieces.add(new BoilerElevation.Piece(BoilerElevation.Kind.CONE, ch1 + .1, bottom, s0, bottom + dk, yb + 1.05 * rb));
        pieces.add(new BoilerElevation.Piece(BoilerElevation.Kind.SHELL, s0, bottom, s1, bottom + dk, dk / 4));
        double end = Math.min(ch1 + .1 + shape.tangentLength(), s1 - .2);
        pieces.add(new BoilerElevation.Piece(BoilerElevation.Kind.BUNDLE, ch1 + .1, yb - rb, end, yb + rb));
        double weir = Math.min(end + .15, s1 + dk / 8);
        // The weir rises past the top tubes; the figure carries its crest up to the published level set.
        pieces.add(new BoilerElevation.Piece(BoilerElevation.Kind.WEIR, weir - .03, bottom, weir + .03, yb + rb));
        double relief = reliefRow(shape), steam = Math.floor((s0 + s1) / 2) + .5, station = steam;
        for (double step : new double[]{-1, 1, -2, 2}) {
            double z = steam + step;
            if (z < s0 + .3 || z > s1 - .3 || z == relief) continue;
            station = z;
            break;
        }
        return new BoilerElevation(pieces, bottom, dk, relief, station);
    }

}
