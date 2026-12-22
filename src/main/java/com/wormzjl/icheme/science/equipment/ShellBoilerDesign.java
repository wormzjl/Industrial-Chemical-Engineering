package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.BoilerHeater;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Nozzle;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.Mesh.Frame;
import com.wormzjl.icheme.science.equipment.Mesh.Material;
import com.wormzjl.icheme.science.equipment.ProcessUnit.Solid;
import com.wormzjl.icheme.science.math.DeterministicMath;

import java.util.List;

/**
 * A packaged shell boiler (steam generation batch, plan section 3.6, 8a WP4; batch 2026-12-09-boiler-revision): a lying
 * fire-tube drum 1.2 to 3.8 m across in 0.2 m steps on two saddles {@link #SADDLE} m high, heated as its {@link BoilerHeater}
 * says. Its one size is the diameter; the length follows it ({@link #defaultLength}: 2.3 D, 4 m at least, the owner's one
 * dimension of 2026-12-09). Its rating goes with the shell's volume ({@link #rating}): 0.59 MW on the 1.2 by 4 m drum,
 * 13.3 MW on the 3.8 by 9 m one, the plan's 0.5 to 20 t/h; its heated area with the rating ({@link #area}).
 *
 * <p>Nozzles, declared in the boiler unit's order ({@code BoilerCut.Nozzle}: BULK 0, VAPOUR 0, LIQUID 0, BULK 1):
 * <ul>
 * <li>the feedwater on top in the first row, its riser carrying the feed control valve ({@code FEEDWATER});</li>
 * <li>the steam on top at the middle, its riser carrying the steam stop valve with its handwheel ({@code VAPOUR_OUTLET});</li>
 * <li>the blowdown low out of the +x side in the last row, its line carrying the blowdown control valve, its pipe block one
 * block over the ground ({@code DRAIN});</li>
 * <li>a liquid fuel fired boiler's fuel out of its burner's -x flank 1.5 m over the ground, through the fuel train's two
 * solenoid valves and its regulator ({@code FUEL}).</li>
 * </ul>
 * The safety valve's place is on the top's axis one row behind the steam ({@link #reliefFoot}).
 *
 * <p>A solid fuel fired boiler has its feeder in front: the coal hopper over the stoker's screw, its open top at a block face
 * with nothing above it ({@code ProcessUnit.itemInlet}, where a hopper, chute or funnel feeds it), and the ash conveyor from
 * the ash pit under the firing door to its spout, which opens down one block over the ground ({@code ProcessUnit.ashOutlet}).
 * An electric boiler takes FE at its service case's gland.
 *
 * <p>The body (references: Unical Trypass, Viessmann Vitomax 200-HS, Babcock Wanson SteamPack, Bosch UL-S): the shell in its
 * cladding between flat tube plates on two saddles on the ground (no skid); a manway on the top's axis; for a fired heater the
 * front door with its bolt ring and hinge, a monoblock burner or a firing door, ash door and stoker, the rear smoke box and
 * a slender stack; for an electric heater the elements' terminal enclosure on the rear plate and no flue. A control
 * cabinet stands before the front.
 */
public final class ShellBoilerDesign extends UnitDesign {
    /** The saddles' height: the shell's bottom over the ground, m. */
    static final double SADDLE = 1;
    /** The rating per cubic metre of shell, W/m³ [cand]: packaged three-pass boilers of 0.5 to 20 t/h hold 120 to 150 kW/m³. */
    static final double RATING_PER_VOLUME = 130e3;
    /** The heat flux over the heated area at the rating, W/m² [cand]: a fire-tube boiler's 25 to 35 kW/m². */
    public static final double RATED_FLUX = 26e3;
    /** The height of the fuel line and of the blowdown's line, m: a block over the ground, at a player's reach. */
    static final double REACH = 1.5;

    ShellBoilerDesign() {
        // Support fixed: the design draws its own saddles SADDLE high. One size: the length follows the diameter.
        // Layout revision 3 (batch 2026-12-09-boiler-revision): the port valves, the moved blowdown and fuel, the feeder.
        // Layout revision 4 (batch 2026-12-10-test-world-utilities, D12): the fuel flange at the boiler's -x face, its pipe
        // block out of the boiler's cells at every size (3.0 to 3.8 m move one cell to -x).
        // Layout 5: repairs of its walkways, signs, feet and service lines reach other cells (batch 2026-12-22-model-texture-review); no nozzle moved.
        super(new Sizes(1.2, 3.8, .2,
                Sizes.COMPUTED, 10,
                0, 0,
                Orientation.HORIZONTAL, "shell_boiler.diameter", null, null, false,
                5));
    }

    @Override
    public int minLength(double size) {
        // A saved boiler of the two-size constructor keeps its length: three rows at least.
        return Math.max(3, (int) Math.ceil(1.6 * size - 1e-9));
    }

    @Override
    public boolean fixedProportions() {
        return true;
    }

    /** The length the diameter gives: 2.3 D (packaged three-pass boilers run 2 to 2.5), and 4 rows for the safety valve's place. */
    @Override
    public int defaultLength(double size) {
        return Math.clamp(Math.max(4, (int) Math.ceil(2.3 * size - 1e-9)), minLength(size), maxLength(size));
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

    /** Where the shell's front plate stands, frame z: a solid fuel fired boiler's feeder takes the row before it. */
    static double front(BoilerHeater heater) {
        return heater == BoilerHeater.SOLID ? 2 : 1;
    }

    /** The rows of the top's nozzles along z: the feedwater, the manway, the steam, the safety valve (NaN: no room). */
    static double[] rows(BoilerHeater heater, double length) {
        double z0 = front(heater), z1 = z0 + length;
        double feed = Math.floor(z0) + .5, last = Math.ceil(z1 - 1e-9) - .5;
        double steam = Math.min(last, Math.max(feed + 2, Math.floor((z0 + z1) / 2) + .5));
        return new double[]{feed, feed + 1, steam, steam + 1 <= last ? steam + 1 : Double.NaN};
    }

    /**
     * The safety valve's foot (batch 2026-12-09-boiler-revision, D4), in the box frame: on the shell's top on its axis one
     * row behind the steam valve; null for a saved boiler three rows long, which has no room for it.
     */
    public static double[] reliefFoot(EquipmentShape shape) {
        double d = shape.diameter(), r = d / 2, row = rows(shape.boilerHeater(), shape.tangentLength())[3];
        if (Double.isNaN(row)) return null;
        return shape.transform().point(new double[]{ProcessUnit.centre(r), SADDLE + d, row});
    }

    /**
     * The boiler's side elevation for the Overview's figure (batch 2026-12-09-boiler-revision, D5), in the frame
     * {@link #build} draws in, from the same numbers: the shell between its plates, the front (the feeder's hopper, screw,
     * firing and ash doors and the ash spout; the burner's fan box; nothing for an electric boiler), the rear smoke box and
     * its stack (fired) or the elements' enclosure (electric), the saddles. The furnace tube, the tube passes and the reversal
     * chamber are drawn inside the internals' band ({@link EquipmentShape#BOILER_INTERNALS_TOP}), as a drawing, not a model.
     */
    public static BoilerElevation elevation(EquipmentShape shape) {
        var heater = shape.boilerHeater();
        double d = shape.diameter(), r = d / 2, length = shape.tangentLength();
        double y = SADDLE + r, top = y + r, z0 = front(heater), z1 = z0 + length, plate = .06;
        double back = z1 + plate, frontPlate = z0 - plate, furnace = y - .3 * r;
        var pieces = new java.util.ArrayList<BoilerElevation.Piece>();
        double w = ProcessUnit.saddleWidth(r);
        for (double zc : new double[]{ProcessUnit.saddleAt(z0 + .2 * length, w, z0, z1, new double[0]), ProcessUnit.saddleAt(z1 - .2 * length, w, z0, z1, new double[0])})
            pieces.add(new BoilerElevation.Piece(BoilerElevation.Kind.SADDLE, zc - w / 2 - .15, 0, zc + w / 2 + .15, SADDLE + .12 * d));
        if (heater.fired()) {
            double box = smokeBox(d), rh = .9 * r, door = .07 + .02 * r;
            double od = stackOd(d), zs = back + (box - door) / 2;
            pieces.add(new BoilerElevation.Piece(BoilerElevation.Kind.STACK, zs - od / 2, y + rh, zs + od / 2, top + 2 + 1.2 * d));
            pieces.add(new BoilerElevation.Piece(BoilerElevation.Kind.SMOKE_BOX, back, y - rh, back + box, y + rh));
        } else {
            pieces.add(new BoilerElevation.Piece(BoilerElevation.Kind.ELEMENTS, back, y - .55 * r, back + .22 + .1 * r, y + .5 * r));
        }
        pieces.add(new BoilerElevation.Piece(BoilerElevation.Kind.SHELL, frontPlate, SADDLE, back, top));
        double band = SADDLE + EquipmentShape.BOILER_INTERNALS_TOP * d, reversal = Math.max(.3, .12 * d);
        if (heater.fired()) {
            pieces.add(new BoilerElevation.Piece(BoilerElevation.Kind.TUBES, z0 + .05, furnace + .2 * d + .03 * d, z1 - reversal, band));
            pieces.add(new BoilerElevation.Piece(BoilerElevation.Kind.FURNACE, z0, furnace - .2 * d, z1 - reversal, furnace + .2 * d));
            pieces.add(new BoilerElevation.Piece(BoilerElevation.Kind.REVERSAL, z1 - reversal, SADDLE + .12 * d, z1, band));
        } else {
            pieces.add(new BoilerElevation.Piece(BoilerElevation.Kind.ELEMENT_RODS, z1 - .55 * length, SADDLE + .1 * d, z1, band));
        }
        double face = frontPlate - (.1 + .06 * r), rd = r + .05;
        switch (heater) {
            case SOLID -> {
                pieces.add(new BoilerElevation.Piece(BoilerElevation.Kind.DOOR, face, y - rd, frontPlate, y + rd));
                double hf = Math.max(.22, .3 * r), ashLow = y - .85 * r;
                double rs = .08 + .03 * d, ys = furnace - .35 * hf, zh = .5, h0 = ys + rs, mouth = Math.ceil(h0 + .45);
                pieces.add(new BoilerElevation.Piece(BoilerElevation.Kind.FIRING_DOOR, face - .07, furnace + .1 * hf, face, furnace + 1.2 * hf));
                pieces.add(new BoilerElevation.Piece(BoilerElevation.Kind.ASH_DOOR, face - .06, ashLow, face, ashLow + .9 * hf));
                pieces.add(new BoilerElevation.Piece(BoilerElevation.Kind.SCREW, zh - .3, ys - rs, face, ys + rs));
                pieces.add(new BoilerElevation.Piece(BoilerElevation.Kind.HOPPER, zh - .4, h0, zh + .4, mouth, rs + .04));
                pieces.add(new BoilerElevation.Piece(BoilerElevation.Kind.ASH_SPOUT, zh - .13, 1, zh + .13, 1.45));
            }
            case FUEL -> {
                pieces.add(new BoilerElevation.Piece(BoilerElevation.Kind.DOOR, face, y - rd, frontPlate, y + rd));
                var box = fanBox(ProcessUnit.centre(r), furnace, face, d);
                pieces.add(new BoilerElevation.Piece(BoilerElevation.Kind.BURNER, box[0][2], box[0][1], box[1][2], box[1][1]));
            }
            case ELECTRIC -> {
            }
        }
        double[] row = rows(heater, length);
        return new BoilerElevation(pieces, SADDLE, d, row[3], row[1]);
    }

    @Override
    void build(ProcessUnit u) {
        var heater = u.shape.boilerHeater();
        double d = u.shape.diameter(), r = d / 2, length = u.shape.tangentLength();
        double y = SADDLE + r, a = ProcessUnit.centre(r), top = y + r;
        int n = ProcessUnit.sides(d);
        double z0 = front(heater), z1 = z0 + length, plate = .06;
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
        // L1: no skid (the owner, batch 2026-12-09-boiler-revision): the saddles stand on the ground, the smoke box and the
        // elements' enclosure hang on the rear plate.
        double back = z1 + plate, front = z0 - plate;
        // The furnace tube's mouth, low on the front plate.
        double furnace = y - .3 * r;
        switch (heater) {
            case SOLID -> solidFront(u, f, a, y, r, n, furnace, front);
            case FUEL -> fuelFront(u, f, a, y, r, n, furnace, front);
            case ELECTRIC -> cabinet(u, a - .3 * r, front, d);
        }
        if (heater.fired()) smoke(u, f, a, y, r, n, top, d, back);
        else elements(u, a, y, r, back);

        // L3: the manway on the axis, one row behind the feedwater.
        double[] row = rows(heater, length);
        manway(u, a, y, r, row[1]);

        // The nozzles, in the boiler unit's order: feedwater, steam, blowdown, fuel.
        double water = Math.min(PipeSizes.MAX_OUTSIDE, .15 * d), steam = Math.min(PipeSizes.MAX_OUTSIDE, .2 * d);
        double feedOd = ColumnStructure.size(.05 * d, water), steamOd = ColumnStructure.size(.1 * d, steam), blowOd = ColumnStructure.size(.03 * d, water);
        // The top's two risers stand a block taller than a plain nozzle's neck: each carries its valve.
        var feed = riser(Role.FEEDWATER, a, y, r, n, row[0], feedOd);
        u.radialNozzle(feed, r, n);
        double feedTop = feed.base()[1] + feed.length();
        u.ownLine(Role.FEEDWATER, () -> u.valve(a, (top + feedTop) / 2 + .05, row[0], feedOd / 2, new double[]{-1, 0, 0}));
        var steamLine = riser(Role.VAPOUR_OUTLET, a, y, r, n, row[2], steamOd);
        u.radialNozzle(steamLine, r, n);
        double stopAt = (top + steamLine.base()[1] + steamLine.length()) / 2;
        u.ownLine(Role.VAPOUR_OUTLET, () -> ProcessUnit.stopValve(u, a, stopAt, row[2], steamOd));
        // The blowdown: low out of the +x side in the last row, its control valve on its line.
        double dy = REACH - y, half = Math.sqrt(Math.max(0, r * r - dy * dy)), base = a + half - .05;
        double plane = Math.ceil(a + half + ProcessUnit.NECK), zDrain = Math.ceil(z1 - 1e-9) - .5;
        // The valve's actuator stands up beside the shell, which bulges out above the line: the valve stands where its
        // actuator, with its positioner beside the stem, clears the shell's widest point within its height, and the line
        // reaches a block further where its face would then crowd the valve (the owner: the actuator cut into the shell).
        double[] valve = ProcessUnit.ControlValve.size(blowOd);
        double actuatorTop = Math.min(REACH + valve[2], y), bulge = Math.sqrt(Math.max(0, r * r - (actuatorTop - y) * (actuatorTop - y)));
        double xv = Math.max((a + half + plane) / 2, a + bulge + valve[3] + POSITIONER + ProcessUnit.VALVE_GAP);
        plane = Math.max(plane, Math.ceil(xv + valve[1] + .1));
        u.nozzles.add(new Nozzle(Role.DRAIN, new double[]{base, REACH, zDrain}, 0, 1, plane - base, blowOd, 0));
        var blowdown = new ProcessUnit.ControlValve(new double[]{xv, REACH, zDrain}, blowOd, 5);
        u.ownLine(Role.DRAIN, () -> blowdown.draw(u, Material.VALVE_POSITIONER_COVER));
        if (heater == BoilerHeater.FUEL) fuelLine(u, a, y, r, furnace, front, d);

        double w = ProcessUnit.saddleWidth(r);
        u.saddle(ProcessUnit.saddleAt(z0 + .2 * length, w, z0, z1, new double[0]), a, y, r, w, 0);
        u.saddle(ProcessUnit.saddleAt(z1 - .2 * length, w, z0, z1, new double[0]), a, y, r, w, 0);
    }

    /** A top nozzle at station {@code z} whose flange face stands a block over a plain one's: its riser carries a valve. */
    private static Nozzle riser(Role role, double a, double y, double r, int n, double z, double od) {
        var plain = ProcessUnit.radial(role, a, y, r, n, z, 1, od);
        return new Nozzle(role, plain.base(), plain.axis(), plain.sign(), plain.length() + 1, plain.defaultOd(), plain.riser());
    }

    /** The control valve's positioner beside its stem, past the actuator's casing, m. */
    static final double POSITIONER = .12;

    /** The control cabinet's plinth, m. */
    static final double PLINTH = .2;

    /** The least depth of the smoke box behind the rear plate, m. */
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
     * A cast housing from {@code lo} to {@code hi}: a box whose four edges along x are rounded to radius {@code rc}, in
     * {@code k} facets each; flat ends (the x faces) and flat runs between the rounds.
     */
    private static void housing(Mesh mesh, double[] lo, double[] hi, double rc, Material material) {
        int k = 4;
        double[] inside = {(lo[0] + hi[0]) / 2, (lo[1] + hi[1]) / 2, (lo[2] + hi[2]) / 2}, x = {1, 0, 0};
        // The section's outline in (y, z), counter-clockwise seen from +x; each point with the round it lies on (null on a flat).
        double[][] centres = {{hi[1] - rc, hi[2] - rc}, {hi[1] - rc, lo[2] + rc}, {lo[1] + rc, lo[2] + rc}, {lo[1] + rc, hi[2] - rc}};
        var outline = new java.util.ArrayList<double[]>();
        for (int c = 0; c < 4; c++)
            for (int j = 0; j <= k; j++) {
                double t = Math.PI / 2 * (c + (double) j / k);
                outline.add(new double[]{centres[c][0] + rc * DeterministicMath.sin(t), centres[c][1] + rc * DeterministicMath.cos(t), c});
            }
        int m = outline.size();
        for (int i = 0; i < m; i++) {
            double[] p = outline.get(i), q = outline.get((i + 1) % m);
            var quad = List.of(new double[]{lo[0], p[0], p[1]}, new double[]{hi[0], p[0], p[1]}, new double[]{hi[0], q[0], q[1]}, new double[]{lo[0], q[0], q[1]});
            int c = (int) p[2];
            boolean round = c == (int) q[2];
            mesh.add(quad, inside, round ? new Mesh.Radial(new double[]{0, centres[c][0], centres[c][1]}, x) : Mesh.FLAT, material, null, null);
        }
        for (double end : new double[]{lo[0], hi[0]}) {
            var face = new java.util.ArrayList<double[]>();
            for (var p : outline) face.add(new double[]{end, p[0], p[1]});
            mesh.add(face, inside, Mesh.FLAT, material, null, null);
        }
    }

    /** The burner's fan box, frame corners {lo, hi}: round the blast tube, down to the fuel line's height at least. */
    private static double[][] fanBox(double a, double furnace, double face, double d) {
        double hx = .18 + .1 * d, zt = face - .12, zb = Math.max(.12, zt - (.3 + .1 * d));
        return new double[][]{{a - hx, Math.min(furnace - .75 * hx, REACH - .14), zb}, {a + hx, furnace + 1.05 * hx, zt}};
    }

    /**
     * L2 for a liquid fuel fired heater: a forced-draught monoblock burner on the door at the furnace's mouth and the control
     * cabinet on the ground before the door's +x side, past the motor (the fuel line leaves the -x flank). As a monoblock
     * burner is built (batch 2026-12-12-boiler-finish): a cast fan housing in its maker's red enamel, its edges along the
     * fan's axis rounded; the fan's motor bolted on its +x flank (a motor on the face away from the boiler would leave the
     * boiler's cells: the door stands 0.6 to 0.75 m in); the round air inlet with its guard in the upper half of that face,
     * which no sign plate covers; the blast tube from the housing into the door, bolted to it by its mounting plate.
     */
    private static void fuelFront(ProcessUnit u, Frame f, double a, double y, double r, int n, double furnace, double front) {
        double face = door(u, f, a, y, r, n, front), d = 2 * r;
        double tube = .08 + .05 * d;
        var box = fanBox(a, furnace, face, d);
        double[] lo = box[0], hi = box[1];
        double hx = hi[0] - a, zt = hi[2], zb = lo[2];
        int st = ProcessUnit.sides(2 * tube);
        var blast = new Frame(new double[]{a, furnace, 0}, new double[]{0, 0, 1}, new double[]{0, 1, 0});
        u.mesh.prism(blast, tube, zt, face - .03, st, Material.MACHINE);
        u.mesh.ring(blast, 0, 1.7 * tube, face - .03, face, st, 1, Material.MACHINE);
        // The rounding stays clear of the fuel line's flange on the -x flank, REACH over the ground.
        double rc = Math.min(Math.min(.45 * (zt - zb), .3 * (hi[1] - lo[1])), REACH - lo[1]);
        housing(u.mesh, lo, hi, rc, Material.BURNER_CASING);
        u.solids.add(Solid.box(lo.clone(), new double[]{hi[0], hi[1], face}));
        // The burner carries the hot surface's sign, on its own faces: not over its motor or its air inlet.
        u.hazard(lo, hi, true);
        // The air inlet: a bell-mouth ring round the dark inlet behind its guard, in the flat of the face's upper half. Where
        // the housing is tall enough for both, it leaves a sign plate's room under it on the face.
        double tall = hi[1] - lo[1], ri = Math.min(.55 * hx, (tall - 2 * rc) / 2 - .02);
        double under = (tall - rc - EquipmentSigns.PLATE - .11) / 2;
        if (under >= .12) ri = Math.min(ri, under);
        double yi = hi[1] - rc - ri - .01;
        if (ri > .06) {
            int si = ProcessUnit.sides(2 * ri);
            var inlet = Frame.of(new double[]{a, yi, 0}, 2, -1);
            u.mesh.ring(inlet, ri, ri + .04, -zb, -zb + .04, si, 2, Material.BURNER_CASING);
            u.mesh.disc(inlet, ri, -zb + .004, si, 1, Material.OPENING);
            u.mesh.disc(inlet, ri, -zb + .03, si, 1, Material.FAN_GUARD);
            u.signClear.add(new double[]{a - ri - .04, yi - ri - .04, zb - EquipmentSigns.BRACKET - EquipmentSigns.THICK, a + ri + .04, yi + ri + .04, zb});
        }
        double rm = .07 + .05 * d, ym = furnace + .2 * hx, zm = (zb + zt) / 2;
        u.motor(new Frame(new double[]{a + hx, ym, zm}, new double[]{1, 0, 0}, new double[]{0, 1, 0}), rm, 0, 2.6 * rm, 0,
                ym - .6 * rm, ProcessUnit.MotorDetail.PLAIN);
        double rf = rm + .05;
        u.signClear.add(new double[]{a + hx, ym - rf, zm - rf - EquipmentSigns.BRACKET - EquipmentSigns.THICK, a + hx + 2.6 * rm + .05, ym + rf, zm + rf});
        double width = Math.min(.7, .25 + .12 * d);
        cabinet(u, a + hx + 2.6 * rm + .12 + width, face, d);
    }

    /**
     * The liquid fuel's line (batch 2026-12-09-boiler-revision, D9): the FUEL nozzle out of the fan box's -x flank in the
     * front row at {@link #REACH} over the ground, horizontal, through the fuel train: two solenoid valves in series (their
     * coil boxes on top) and the regulator's bell, the burner's end first. Its flange stands a neck clear of the fan box's
     * flank, and no further in than the cell face west of the boiler's -x face (its shell in the head rings' radius,
     * {@code a - r - .03}), so the pipe block before it lies outside the boiler (batch 2026-12-10-test-world-utilities, D12):
     * from 3.2 m the head ring reached into that block.
     */
    private static void fuelLine(ProcessUnit u, double a, double y, double r, double furnace, double front, double d) {
        double face = front - (.1 + .06 * r);
        var box = fanBox(a, furnace, face, d);
        double zLine = .5, side = box[0][0], base = side + .05, plane = Math.min(Math.floor(side - ProcessUnit.NECK), Math.floor(a - r - .03));
        double od = ColumnStructure.size(.03 * d, Math.min(PipeSizes.MAX_OUTSIDE, .15 * d));
        u.nozzles.add(new Nozzle(Role.FUEL, new double[]{base, REACH, zLine}, 0, -1, base - plane, od, 0));
        double rl = Math.max(.03, od / 2), x = side - .12;
        var pipework = u.mesh.pipework();
        for (int k = 0; k < 2 && x - .14 > plane + .12; k++, x -= .2) {
            // A solenoid valve: its body round the line, its coil box over it.
            var along = Frame.of(new double[]{0, REACH, zLine}, 0, -1);
            pipework.cylinder(along, rl + .03, -x - .05, -x + .05, 8, Material.VALVE_BODY);
            u.mesh.box(new double[]{x - .04, REACH + rl, zLine - .04}, new double[]{x + .04, REACH + rl + .1, zLine + .04}, Mesh.ALL_FACES, Material.ACTUATOR);
        }
        if (x - .1 > plane + .1) {
            // The regulator: its body and its spring bell over it.
            var bell = Frame.of(new double[]{x, 0, zLine}, 1, 1);
            u.mesh.cylinder(bell, rl + .02, REACH - rl - .02, REACH + rl + .02, 8, Material.VALVE_BODY);
            u.mesh.frustum(bell, rl + .02, .07, REACH + rl + .02, REACH + rl + .12, 10, Material.ACTUATOR);
            u.mesh.annulus(bell, 0, .07, REACH + rl + .12, 10, 1, Material.ACTUATOR);
        }
        u.solids.add(ProcessUnit.span(new double[]{plane + .12, REACH - rl - .03, zLine - .06}, new double[]{side, REACH + rl + .12, zLine + .06}));
    }

    /**
     * L2 for a solid fuel fired heater (batch 2026-12-09-boiler-revision, D7): the firing door at the furnace's mouth and the
     * ash door under it; in the row before the door the stoker's coal hopper over its screw into the furnace, its open top
     * the item inlet; the ash conveyor's trough from the ash door up to its spout on the +x side, opening down, the ash
     * outlet; the control cabinet before the door's -x side.
     */
    private static void solidFront(ProcessUnit u, Frame f, double a, double y, double r, int n, double furnace, double front) {
        double face = door(u, f, a, y, r, n, front), d = 2 * r;
        double hf = Math.max(.22, .3 * r);
        u.box(new double[]{a - hf, furnace + .1 * hf, face - .07}, new double[]{a + hf, furnace + 1.2 * hf, face}, Material.MACHINE, true);
        double ashLow = y - .85 * r, ashHigh = ashLow + .9 * hf;
        u.box(new double[]{a - .7 * hf, ashLow, face - .06}, new double[]{a + .7 * hf, ashHigh, face}, Material.MACHINE, true);
        // The stoker's screw from under the hopper into the furnace under the firing door.
        double rs = .08 + .03 * d, ys = furnace - .35 * hf, zh = .5;
        var screw = new Frame(new double[]{a, ys, 0}, new double[]{0, 0, 1}, new double[]{0, 1, 0});
        u.mesh.cylinder(screw, rs, zh - .3, face, ProcessUnit.sides(2 * rs), Material.MACHINE);
        u.mesh.disc(screw, rs, zh - .3, ProcessUnit.sides(2 * rs), -1, Material.MACHINE);
        u.solids.add(Solid.rod(new double[]{a, ys, 0}, 2, zh - .3, face, rs, 0));
        // The screw's gear motor on its front end.
        double rm = .06 + .02 * d;
        u.motor(new Frame(new double[]{a, ys, zh - .3}, new double[]{0, 0, -1}, new double[]{0, 1, 0}), rm, 0, .2, 0, ys - rm, ProcessUnit.MotorDetail.PLAIN);
        // The coal hopper: a square frustum from the screw up to its open top at the next block face, 0.4 m from its centre
        // each way, its foot astride the screw down to its axis; nothing of the boiler stands over it.
        double h0 = ys + rs, mouth = Math.ceil(h0 + .45), hop = .4, corner = hop * Math.sqrt(2), s = Math.sqrt(.5);
        // The frame's reference at 45 degrees: the four-sided frustum's faces stand square to x and z.
        var up = new Frame(new double[]{a, 0, zh}, new double[]{0, 1, 0}, new double[]{s, 0, s});
        double foot = (rs + .005) * Math.sqrt(2);
        u.mesh.prism(up, foot, ys, h0, 4, Material.STEELWORK);
        u.mesh.frustum(up, foot, corner, h0, mouth, 4, Material.STEELWORK);
        u.mesh.annulus(up, .9 * corner, corner, mouth, 4, 1, Material.STEELWORK);
        u.mesh.bore(up, .9 * corner, mouth - .06, mouth, 4, Material.STEELWORK);
        u.mesh.annulus(up, 0, .9 * corner, mouth - .06, 4, 1, Material.OPENING);
        u.solids.add(ProcessUnit.span(new double[]{a - hop, h0, zh - hop}, new double[]{a + hop, mouth, zh + hop}));
        u.itemInlet = new double[]{a, mouth, zh, 0, 1, 0};
        // The ash conveyor: a trough from the ash door up and out to its spout one block to +x in the hopper's row; the
        // spout's mouth opens down one block over the ground, where a hopper or a bin takes the ash.
        double xs = a + 1, spoutTop = 1.45;
        u.bar(new double[]{a + .2 * hf, (ashLow + ashHigh) / 2, face - .08}, new double[]{xs, spoutTop - .06, zh}, .16, new double[]{0, 1, 0}, 3, Material.MACHINE, true);
        // The spout's bottom is open: its dark mouth just inside it, in its own cell (the cell under it stays free).
        u.box(new double[]{xs - .13, 1, zh - .13}, new double[]{xs + .13, spoutTop, zh + .13}, Mesh.ALL_FACES & ~4, Material.MACHINE, true);
        u.mesh.box(new double[]{xs - .13, 1.01, zh - .13}, new double[]{xs + .13, 1.011, zh + .13}, 1 << 2, Material.OPENING);
        u.ashOutlet = new double[]{xs, 1, zh, 0, -1, 0};
        cabinet(u, a - Math.max(hf, rs) - .08, face, d);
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
        double[] lo = {right - width, PLINTH, face - depth}, hi = {right, PLINTH + .9 + .15 * d, face};
        u.box(new double[]{lo[0] + .03, 0, lo[2] + .03}, new double[]{hi[0] - .03, PLINTH, hi[2] - .03}, Material.STEELWORK, true);
        u.mesh.box(lo, hi, Mesh.ALL_FACES, Material.CABINET, 4, Material.CABINET_DOOR);
        u.solids.add(Solid.box(lo.clone(), hi.clone()));
    }

    /**
     * L4 (batch 2026-12-09-boiler-revision, the owner: the chimney "still looks bad"; references: the Cleaver-Brooks and
     * Viessmann rear smoke boxes): the rear smoke box is a short drum 0.9 of the shell's diameter behind the rear tube plate,
     * closed by its bolted rear door hung on two hinges on the +x side; the flue gas leaves it upward through a round flanged
     * outlet on its crown, on which the stack stands: a flanged joint, the draught damper and its actuator, bands, the open
     * dark top with its rim and lightning rod ({@link ProcessUnit#stack}). No square box and no pyramid transition.
     */
    private static void smoke(ProcessUnit u, Frame f, double a, double y, double r, int n, double top, double d, double back) {
        double box = smokeBox(d), rh = .9 * r, door = .07 + .02 * r, rear = back + box;
        u.mesh.prism(f, rh, back, rear - door, n, Material.CLADDING);
        u.mesh.ring(f, 0, rh + .04, rear - door, rear, n, 3, Material.HEAD);
        u.mesh.bolts(f, 2 * (rh + .04), rh - .06, rh + .03, rear, 1, 4 * Math.max(3, (int) Math.round(2.5 * r)), Material.BOLT);
        u.solids.add(Solid.rod(new double[]{a, y, 0}, 2, back, rear, rh + .04, 0));
        u.round(a, y, back, rear, rh);
        // The rear door's hinges: two lugs on its +x rim and the pin post.
        double xp = a + rh + .1, arm = .45 * r;
        u.mesh.bar(new double[]{xp, y - arm - .08, rear - door / 2}, new double[]{xp, y + arm + .08, rear - door / 2}, .05, new double[]{0, 0, 1}, Material.STEELWORK);
        for (double h : new double[]{-arm, arm})
            u.mesh.bar(new double[]{a + .85 * rh, y + h, rear - door / 2}, new double[]{xp, y + h, rear - door / 2}, .045, new double[]{0, 1, 0}, Material.STEELWORK);
        // The flue outlet on the smoke box's crown: its collar and flange, the stack's joint on it.
        double od = stackOd(d), rs = od / 2, zs = back + (box - door) / 2, crown = y + rh, collar = crown + .2;
        var up = Frame.of(new double[]{a, 0, zs}, 1, 1);
        int ns = ProcessUnit.sides(od);
        u.mesh.cylinder(up, rs + .02, crown - .15, collar, ns, Material.STEELWORK);
        u.mesh.ring(up, 0, rs + .09, collar, collar + .04, ns, 3, Material.FLANGE);
        u.mesh.ring(up, 0, rs + .09, collar + .04, collar + .08, ns, 3, Material.FLANGE);
        u.mesh.bolts(up, 2 * (rs + .09), rs + .023, rs + .087, collar + .08, 1, Material.BOLT);
        u.solids.add(Solid.rod(new double[]{a, 0, zs}, 1, crown - .15, collar + .08, rs + .09, 0));
        double stackTop = top + 2 + 1.2 * d;
        u.stack(a, zs, od, ns, collar + .08, stackTop, Material.STEELWORK, null, true);
        // The stack's mouth, as the fired heaters' (package B: the fly ash leaves there; the stack's smoke reads it).
        u.mouth("stack_top_0", a, zs, .92 * rs, stackTop);
    }

    /** L3: the manway on the shell's top on its axis at {@code z}: its neck, its bolted cover as wide as its nuts need ({@link Mesh#boltLand}). */
    private static void manway(ProcessUnit u, double a, double y, double r, double z) {
        double rm = Math.min(.25, .12 + .05 * r * 2), cover = rm + Mesh.boltLand(2 * rm), lip = y + r + .12;
        var up = Frame.of(new double[]{a, 0, z}, 1, 1);
        u.mesh.cylinder(up, rm, y + r - .1, lip, ProcessUnit.sides(2 * rm), Material.SHELL);
        u.mesh.ring(up, 0, cover, lip, lip + .05, ProcessUnit.sides(2 * rm), 3, Material.HEAD);
        u.mesh.bolts(up, 2 * rm, rm, cover, lip + .05, 1, Material.BOLT);
        u.solids.add(Solid.rod(new double[]{a, 0, z}, 1, y + r - .1, lip + .05, cover, 0));
    }
}
