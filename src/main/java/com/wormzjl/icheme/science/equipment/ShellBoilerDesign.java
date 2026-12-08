package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.BoilerHeater;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.Mesh.Frame;
import com.wormzjl.icheme.science.equipment.Mesh.Material;
import com.wormzjl.icheme.science.equipment.ProcessUnit.Solid;

import java.util.ArrayList;
import java.util.List;

/**
 * A packaged shell boiler (steam generation batch, plan section 3.6, 8a WP4): a lying fire-tube drum 1.2 to 3.8 m across in
 * 0.2 m steps, 3 to 10 m long, on two saddles {@link #SADDLE} m high, heated as its {@link BoilerHeater} says. Its rating
 * goes with the shell's volume ({@link #rating}): 0.44 MW on the 1.2 by 3 m drum, 13.3 MW on the 3.8 by 9 m one, the
 * plan's 0.5 to 20 t/h; its heated area with the rating ({@link #area}).
 *
 * <p>Nozzles (8a WP4, the main thread's roles): the feedwater on top near the front ({@code FEEDWATER}, BULK), the steam on
 * top at the middle ({@code VAPOUR_OUTLET}, VAPOUR), the bottom blowdown under the rear ({@code DRAIN}, LIQUID), and a fuel
 * burner's fuel under the front ({@code FUEL}, BULK; a fuel heater only), declared in that order so the boiler unit's nozzles
 * ({@code BoilerCut.Nozzle}) read BULK 0, VAPOUR 0, LIQUID 0 and BULK 1. A solid heater takes its items from its slot, which
 * a hopper can feed, and has no solids nozzles; ash is not modelled. An electric heater takes FE at its service case's gland.
 *
 * <p>The body (references: Babcock Wanson SteamPack, Hurst Euro, Aalborg, Bosch UL-S; tmp cues L1 to L5): the shell in its
 * cladding between flat tube plates on two saddles on a channel skid; a manway on the top's axis; for a fired heater the
 * front door with its bolt ring and hinge, a monoblock burner (fuel: blast tube, fan box, motor) or a firing door, ash door
 * and stoker (solid), the rear smoke box and a slender stack; for an electric heater the elements' terminal enclosure on
 * the rear plate and no flue. A control cabinet stands before the front.
 */
public final class ShellBoilerDesign extends UnitDesign {
    /** The saddles' height: the shell's bottom over the ground, m. */
    static final double SADDLE = 1;
    /** The rating per cubic metre of shell, W/m³ [cand]: packaged three-pass boilers of 0.5 to 20 t/h hold 120 to 150 kW/m³. */
    static final double RATING_PER_VOLUME = 130e3;
    /** The heat flux over the heated area at the rating, W/m² [cand]: a fire-tube boiler's 25 to 35 kW/m². */
    public static final double RATED_FLUX = 26e3;

    ShellBoilerDesign() {
        // Support fixed: the design draws its own saddles SADDLE high. Layout revision 2: the drawn look (skid, front, stack).
        super(new Sizes(1.2, 3.8, .2,
                Sizes.COMPUTED, 10,
                0, 0,
                Orientation.HORIZONTAL, "shell_boiler.diameter", "shell_boiler.length", null, false,
                2));
    }

    @Override
    public int minLength(double size) {
        // Three rows at least: the feedwater and the fuel in the first, the steam and the blowdown in the last, one free
        // block between the pipes on each side, the saddles clear of the bottom nozzles' pipe blocks.
        return Math.max(3, (int) Math.ceil(1.6 * size - 1e-9));
    }

    @Override
    public int defaultLength(double size) {
        return Math.clamp((int) Math.ceil(2.3 * size - 1e-9), minLength(size), maxLength(size));
    }

    @Override
    public double startSize() {
        return 2.4;
    }

    @Override
    public int startLength(double size) {
        return defaultLength(size);
    }

    /** The shell's volume, m³: the cylinder between its flat end plates. */
    static double shellVolume(double diameter, double length) {
        return Math.PI * diameter * diameter / 4 * length;
    }

    /** The rating, W into the water: {@link #RATING_PER_VOLUME} times the shell's volume. */
    public static double rating(double diameter, double length) {
        return RATING_PER_VOLUME * shellVolume(diameter, length);
    }

    /** The heated area, m²: the furnace and the tube passes, the rating over {@link #RATED_FLUX}. */
    public static double area(double diameter, double length) {
        return rating(diameter, length) / RATED_FLUX;
    }

    @Override
    public Line held(EquipmentShape shape) {
        double d = shape.diameter(), l = shape.tangentLength();
        return new Line("shell_boiler.held", number(rating(d, l) / 1e6), whole(area(d, l)));
    }

    @Override
    public String variant(EquipmentShape shape) {
        return "." + shape.boilerHeater().key();
    }

    @Override
    public List<Line> datasheet(EquipmentShape shape) {
        double d = shape.diameter(), l = shape.tangentLength();
        return List.of(new Line("shell_boiler", size(d), number(l), whole(shape.volume())),
                new Line("shell_boiler.rating", number(rating(d, l) / 1e6), whole(area(d, l))),
                new Line("shell_boiler.heater." + shape.boilerHeater().key()));
    }

    @Override
    void build(ProcessUnit u) {
        var heater = u.shape.boilerHeater();
        double d = u.shape.diameter(), r = d / 2, length = u.shape.tangentLength();
        double y = SADDLE + r, a = ProcessUnit.centre(r), top = y + r;
        int n = ProcessUnit.sides(d);
        // The firing front stands one block clear of the frame's front for the door, the burner or the terminal box.
        double z0 = 1, z1 = z0 + length, plate = .06;
        var f = new Frame(new double[]{a, y, 0}, new double[]{0, 0, 1}, new double[]{0, 1, 0});
        // L1: the shell in its cladding (straps in the sprite) between its flat tube plates.
        u.mesh.prism(f, r, z0, z1, n, Material.CLADDING);
        u.mesh.ring(f, 0, r + .03, z0 - plate, z0, n, 3, Material.HEAD);
        u.mesh.ring(f, 0, r + .03, z1, z1 + plate, n, 3, Material.HEAD);
        var axis = new double[]{a, y, 0};
        u.solids.add(Solid.rod(axis, 2, z0 - plate, z1 + plate, r + .03, 0));
        u.volumes.add(Solid.rod(axis, 2, z0, z1, .94 * r, 0));
        u.round(a, y, z0, z1, r);
        // The drum's node: the lowest inside cell at mid-length.
        u.fluidPoint = new double[]{a, y - r + .01, (z0 + z1) / 2};

        // L4: a fired boiler's rear smoke box over the rear plate and its stack; an electric one ends at its rear plate.
        double back = z1 + plate, end = back + (heater.fired() ? smokeBox(d) : SMOKE_BOX);
        // L1: the skid, two channels along the shell just outside the saddles' base plates, joined at its ends; behind the
        // rear plate it carries the smoke box, or the blowdown's room on an electric boiler. The saddles stand on the ground
        // between its channels, where the service case finds them.
        double rail = .8 * r + .13, front = z0 - plate;
        for (int s = -1; s <= 1; s += 2)
            u.box(new double[]{a + s * rail - .07, 0, .1}, new double[]{a + s * rail + .07, SKID, end}, Material.STEELWORK, true);
        for (double z : new double[]{.1, end - .14})
            u.box(new double[]{a - rail + .07, 0, z}, new double[]{a + rail - .07, SKID - .04, z + .14}, Material.STEELWORK, true);
        // The furnace tube's mouth, low on the front plate.
        double furnace = y - .3 * r;
        switch (heater) {
            case SOLID -> solidFront(u, f, a, y, r, n, furnace, front);
            case FUEL -> fuelFront(u, f, a, y, r, n, furnace, front);
            case ELECTRIC -> cabinet(u, a - .3 * r, front, d);
        }
        if (heater.fired()) smoke(u, a, y, top, d, back);
        else elements(u, a, y, r, back);

        // L3: the manway on the axis, one row behind the feedwater.
        double zFeed = Math.floor(z0) + .5, zLast = Math.ceil(z1 - 1e-9) - .5, zFuel = zFeed, zDrain = zLast;
        double zSteam = Math.min(zLast, Math.max(zFeed + 2, Math.floor((z0 + z1) / 2) + .5));
        manway(u, a, y, r, zFeed + 1);

        // The nozzles, in the boiler unit's order: feedwater, steam, blowdown, fuel.
        double water = Math.min(PipeSizes.MAX_OUTSIDE, .15 * d), steam = Math.min(PipeSizes.MAX_OUTSIDE, .2 * d);
        // Each at a cell centre over the shell: the feedwater and the fuel in the first row, the blowdown in the last, the
        // steam at the middle, two rows at least behind the feedwater (one free block between their pipes).
        u.radialNozzle(ProcessUnit.radial(Role.FEEDWATER, a, y, r, n, zFeed, 1, ColumnStructure.size(.05 * d, water)), r, n);
        u.radialNozzle(ProcessUnit.radial(Role.VAPOUR_OUTLET, a, y, r, n, zSteam, 1, ColumnStructure.size(.1 * d, steam)), r, n);
        u.radialNozzle(ProcessUnit.radial(Role.DRAIN, a, y, r, n, zDrain, -1, ColumnStructure.size(.03 * d, water)), r, n);
        var under = new ArrayList<Double>(List.of(zDrain));
        if (heater == BoilerHeater.FUEL) {
            u.radialNozzle(ProcessUnit.radial(Role.FUEL, a, y, r, n, zFuel, -1, ColumnStructure.size(.03 * d, water)), r, n);
            under.add(zFuel);
        }
        double[] pipes = under.stream().mapToDouble(Double::doubleValue).toArray();
        double w = ProcessUnit.saddleWidth(r);
        u.saddle(ProcessUnit.saddleAt(z0 + .2 * length, w, z0, z1, pipes), a, y, r, w, 0);
        u.saddle(ProcessUnit.saddleAt(z1 - .2 * length, w, z0, z1, pipes), a, y, r, w, 0);
    }

    /** The skid's height, m. */
    static final double SKID = .2;

    /** The least depth of the smoke box behind the rear plate, and the electric boiler's skid behind it, m. */
    static final double SMOKE_BOX = .6;

    /** The rear smoke box's depth behind the rear plate, m: room for the stack's breeching on its top. */
    static double smokeBox(double d) {
        return Math.max(SMOKE_BOX, stackOd(d) + .24);
    }

    /** The stack's outside diameter, m [cand]: about 0.35 m on a 0.4 MW boiler to 1 m on a 13 MW one (flue gas near 8 m/s). */
    static double stackOd(double d) {
        return .08 + .25 * d;
    }

    /**
     * L2: the front door (a little wider than the shell, its bolt ring, its hinge on the +x side) over the front plate, from
     * {@code front} forward; its face's station returned.
     */
    private static double door(ProcessUnit u, Frame f, double a, double y, double r, int n, double front) {
        double depth = .1 + .06 * r, rd = r + .05, face = front - depth;
        u.mesh.ring(f, 0, rd, face, front, n, 3, Material.HEAD);
        u.mesh.bolts(f, 2 * rd, rd - .1, rd - .01, face, -1, 4 * Math.max(3, (int) Math.round(2.5 * r)), Material.BOLT);
        u.solids.add(Solid.rod(new double[]{a, y, 0}, 2, face, front, rd, 0));
        // The hinge: a post beside the door's rim, two arms to the door.
        double xp = a + rd + .07, zp = face + depth / 2, arm = .45 * r;
        u.mesh.bar(new double[]{xp, y - arm - .1, zp}, new double[]{xp, y + arm + .1, zp}, .06, new double[]{0, 0, 1}, Material.STEELWORK);
        for (double h : new double[]{-arm, arm})
            u.mesh.bar(new double[]{a + .8 * rd, y + h, zp}, new double[]{xp, y + h, zp}, .05, new double[]{0, 1, 0}, Material.STEELWORK);
        return face;
    }

    /**
     * L2 for a fuel heater: a forced-draught monoblock burner on the door at the furnace's mouth (its blast tube, its fan box
     * with the air intake's louvres on its front and a motor on its +x flank) and the control cabinet on the ground before
     * the door's -x side.
     */
    private static void fuelFront(ProcessUnit u, Frame f, double a, double y, double r, int n, double furnace, double front) {
        double face = door(u, f, a, y, r, n, front), d = 2 * r;
        double tube = .08 + .05 * d, hx = .18 + .1 * d, zt = face - .12, zb = Math.max(.12, zt - (.3 + .1 * d));
        var blast = new Frame(new double[]{a, furnace, 0}, new double[]{0, 0, 1}, new double[]{0, 1, 0});
        u.mesh.cylinder(blast, tube, zt, face, ProcessUnit.sides(2 * tube), Material.BURNER);
        double[] lo = {a - hx, furnace - .75 * hx, zb}, hi = {a + hx, furnace + 1.05 * hx, zt};
        u.box(lo, hi, Material.BURNER, false);
        u.solids.add(Solid.box(lo.clone(), new double[]{hi[0], hi[1], face}));
        // The air intake: louvre bars across the lower half of the fan box's front.
        for (int k = 0; k < 4; k++) {
            double yl = lo[1] + .12 * hx + k * .2 * hx;
            u.mesh.bar(new double[]{lo[0] + .1 * hx, yl, zb - .02}, new double[]{hi[0] - .1 * hx, yl, zb - .02}, .05, new double[]{0, 1, -1}, Material.STEELWORK);
        }
        double rm = .07 + .05 * d, ym = furnace + .2 * hx;
        u.motor(new Frame(new double[]{a + hx, ym, (zb + zt) / 2}, new double[]{1, 0, 0}, new double[]{0, 1, 0}), rm, 0, 2.6 * rm, 0,
                ym - .6 * rm, ProcessUnit.MotorDetail.PLAIN);
        cabinet(u, a - hx - .08, face, d);
    }

    /**
     * L2 for a solid heater: the firing door at the furnace's mouth, the ash door under it, the stoker's screw into the
     * furnace under the firing door and its hopper over the screw's front, and the control cabinet before the door's -x side.
     */
    private static void solidFront(ProcessUnit u, Frame f, double a, double y, double r, int n, double furnace, double front) {
        double face = door(u, f, a, y, r, n, front), d = 2 * r;
        double hf = Math.max(.22, .3 * r);
        u.box(new double[]{a - hf, furnace + .1 * hf, face - .07}, new double[]{a + hf, furnace + 1.2 * hf, face}, Material.MACHINE, true);
        u.box(new double[]{a - .7 * hf, y - .85 * r, face - .06}, new double[]{a + .7 * hf, y - .85 * r + .9 * hf, face}, Material.MACHINE, true);
        double rs = .08 + .03 * d, ys = furnace - .35 * hf, hop = Math.min(.3, .18 + .04 * d), zh = face - .12 - hop;
        var screw = new Frame(new double[]{a, ys, 0}, new double[]{0, 0, 1}, new double[]{0, 1, 0});
        u.mesh.cylinder(screw, rs, zh - hop, face, ProcessUnit.sides(2 * rs), Material.MACHINE);
        u.mesh.disc(screw, rs, zh - hop, ProcessUnit.sides(2 * rs), -1, Material.MACHINE);
        u.solids.add(Solid.rod(new double[]{a, ys, 0}, 2, zh - hop, face, rs, 0));
        double h0 = ys + rs, h1 = h0 + .35 + .1 * d;
        var up = Frame.of(new double[]{a, 0, zh}, 1, 1);
        u.mesh.frustum(up, rs + .02, hop, h0, h1, 4, Material.STEELWORK);
        u.mesh.annulus(up, .9 * hop, hop, h1, 4, 1, Material.STEELWORK);
        u.mesh.annulus(up, 0, .9 * hop, h1 - .05, 4, 1, Material.OPENING);
        u.solids.add(ProcessUnit.span(new double[]{a - hop, h0, zh - hop}, new double[]{a + hop, h1, zh + hop}));
        cabinet(u, a - Math.max(hop, rs) - .08, face, d);
    }

    /**
     * The electric heater's elements: their flanges on the rear plate under the terminal enclosure, its door to the rear
     * (the front keeps its plain plate and the control cabinet).
     */
    private static void elements(ProcessUnit u, double a, double y, double r, double back) {
        double hx = .62 * r, depth = .22 + .1 * r;
        double[] lo = {a - hx, y - .55 * r, back}, hi = {a + hx, y + .5 * r, back + depth};
        u.mesh.box(lo, hi, Mesh.ALL_FACES, Material.CABINET, 5, Material.CABINET_DOOR);
        u.solids.add(Solid.box(lo.clone(), hi.clone()));
    }

    /** The control cabinet on the ground, its right side at x {@code right}, its back on the face at {@code face}, its door forward. */
    private static void cabinet(ProcessUnit u, double right, double face, double d) {
        double width = Math.min(.7, .25 + .12 * d), depth = Math.min(.3, face - .12);
        double[] lo = {right - width, SKID, face - depth}, hi = {right, SKID + .9 + .15 * d, face};
        u.box(new double[]{lo[0] + .03, 0, lo[2] + .03}, new double[]{hi[0] - .03, SKID, hi[2] - .03}, Material.STEELWORK, true);
        u.mesh.box(lo, hi, Mesh.ALL_FACES, Material.CABINET, 4, Material.CABINET_DOOR);
        u.solids.add(Solid.box(lo.clone(), hi.clone()));
    }

    /**
     * L4: the rear smoke box over the rear plate (its top flat for the breeching) and the slender stack from it: a
     * transition up to its neck, bands, its open dark top with its rim and lightning rod ({@link ProcessUnit#stack}).
     */
    private static void smoke(ProcessUnit u, double a, double y, double top, double d, double back) {
        double box = smokeBox(d), r = d / 2, od = stackOd(d), zs = back + box / 2, base = y + .9 * r;
        u.box(new double[]{a - .9 * r, y - .9 * r, back}, new double[]{a + .9 * r, base, back + box}, Material.STEELWORK, true);
        double bx = Math.min(.9 * r, od / 2 + .12), bz = box / 2 - .04;
        u.stack(a, zs, od, ProcessUnit.sides(od), base, top + 2 + 1.2 * d, Material.STEELWORK, new ProcessUnit.Breeching(a - bx, a + bx, zs - bz, zs + bz), false);
    }

    /** L3: the manway on the shell's top on its axis at {@code z}: its neck, its bolted cover. */
    private static void manway(ProcessUnit u, double a, double y, double r, double z) {
        double rm = Math.min(.25, .12 + .05 * r * 2), lip = y + r + .12;
        var up = Frame.of(new double[]{a, 0, z}, 1, 1);
        u.mesh.cylinder(up, rm, y + r - .1, lip, ProcessUnit.sides(2 * rm), Material.SHELL);
        u.mesh.ring(up, 0, rm + .05, lip, lip + .05, ProcessUnit.sides(2 * rm), 3, Material.HEAD);
        u.mesh.bolts(up, 2 * rm, rm + .005, rm + .05, lip + .05, 1, Material.BOLT);
        u.solids.add(Solid.rod(new double[]{a, 0, z}, 1, y + r - .1, lip + .05, rm + .05, 0));
    }
}
