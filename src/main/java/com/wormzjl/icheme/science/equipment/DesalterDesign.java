package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Nozzle;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.Mesh.Frame;
import com.wormzjl.icheme.science.equipment.Mesh.Material;
import com.wormzjl.icheme.science.equipment.ProcessUnit.Solid;

import java.util.List;

/**
 * An electric desalter (batch 2026-11-16-solute-reaction-system, WP6 P1; owner's layout A of 2026-11-18): a horizontal
 * pressure vessel, full of liquid, on two saddles {@link #SADDLE} m high. Diameter 2 to 5 m in 0.5 m steps, tangent length
 * 6 to 32 m in whole metres; its plan area, the oil-water interface's {@code D L}, is what settles the water.
 *
 * <p>Crude with its wash water enters low through the far head (a distributor inside); the desalted oil leaves on top near
 * the front end, the brine low on the front head. A transformer (tank, radiator fins, terminal box) stands on a bushing
 * housing on the crown at the middle; a vessel over {@link #SECOND_TRANSFORMER} m of tangent length has two, at the
 * quarter points. The pressure safety valve mounts on the reserved top flange near the front ({@link EquipmentInstruments}).
 *
 * <p>Ports: the top outlet draws the oil layer ({@code BOOT_HC}), the head's low outlet the water layer
 * ({@code BOOT_WATER}), the feed is {@code BULK} ({@code StructureRegistration}). It runs as the three-phase separator's
 * lying drum with its two liquid outlets; its electric field, store and salt law are later packages.
 */
final class DesalterDesign extends UnitDesign {
    /** The saddles' height: the shell's bottom over the ground, m. */
    static final double SADDLE = 1;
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
        // Support fixed: the design draws its own saddles SADDLE high. Layout 2: transformers in proportion (owner, 2026-11-18); 3: the FE terminal.
        super(new Sizes(2, 5, .5,
                6, 32,
                0, 0,
                Orientation.HORIZONTAL, "desalter.diameter", "desalter.length", null, false,
                3));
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
        // The front tangent leaves room for the brine outlet's neck on the front head, its face on a block face at or past 0.
        double z0 = Math.ceil(depth + ProcessUnit.NECK), z1 = z0 + length;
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

        double liquid = Math.min(PipeSizes.MAX_OUTSIDE, d / 2);
        // The oil outlet on the crown near the front end (its collector header inside).
        double zOil = Math.ceil(z0 + .5) + .5;
        u.nozzles.add(ProcessUnit.radial(Role.LIQUID_OUTLET, a, y, r, n, zOil, 1, ColumnStructure.size(.1 * d, liquid)));
        // The brine low on the front head and the feed low on the far head: each at a cell centre, its neck rooted under the
        // head where a pipe's largest neck's edge meets it, its face on the next block face.
        double yBrine = Math.ceil(SADDLE + .3 - .5) + .5, yFeed = Math.floor(y - .3 * r) + .5;
        u.nozzles.add(head(Role.BOOT_DRAIN, a, y, yBrine, r, depth, z0, -1, ColumnStructure.size(.05 * d, liquid)));
        u.nozzles.add(head(Role.FEED, a, y, yFeed, r, depth, z1, 1, ColumnStructure.size(.1 * d, liquid)));

        // The transformers on bushing housings on the crown, each with radiator fins on its east side and a terminal box on
        // its west side.
        double mid = Math.floor((z0 + z1) / 2) + .5;
        double[] stations = transformers(length) == 1 ? new double[]{mid} : new double[]{Math.floor(mid - length / 4) + .5, Math.floor(mid + length / 4) + .5};
        // Each drawn in proportion to its rating (transformerScale).
        double k = transformerScale(d, length), bushing = BUSHING_HALF * k, width = TANK_HALF_WIDTH * k, half = TANK_HALF_LENGTH * k;
        for (double z : stations) {
            u.box(new double[]{a - bushing, top - .05, z - bushing}, new double[]{a + bushing, top + BUSHING_HEIGHT * k, z + bushing}, Material.STEELWORK, true);
            double t0 = top + BUSHING_HEIGHT * k, t1 = t0 + TANK_HEIGHT * k;
            u.box(new double[]{a - width, t0, z - half}, new double[]{a + width, t1, z + half}, Material.MACHINE, true);
            for (int fin = -2; fin <= 2; fin++)
                u.box(new double[]{a + width, t0 + .15 * k, z + .25 * k * fin - .04}, new double[]{a + width + .3 * k, t1 - .15 * k, z + .25 * k * fin + .04}, Material.STEELWORK, false);
            u.box(new double[]{a - width - .2 * k, t0 + .1 * k, z - .4 * k}, new double[]{a - width, t0 + .7 * k, z}, Material.MACHINE, false);
        }
        // The FE ports (WP6 P2): the centre of each transformer's terminal box, the front one's first; both feed the one
        // store. (A point inside the tank can fall in a cell the tank fills whole: a cell with no surface is no block.)
        double t0 = top + BUSHING_HEIGHT * k;
        u.terminal = new double[]{a - width - .1 * k, t0 + .4 * k, stations[0] - .2 * k};
        for (int i = 1; i < stations.length; i++) u.moreTerminals.add(new double[]{a - width - .1 * k, t0 + .4 * k, stations[i] - .2 * k});

        // Saddles 0.3 m wide at every size: the data socket's case sits on the front one.
        double w = SADDLE_WIDTH;
        u.saddle(ProcessUnit.saddleAt(z0 + .2 * length, w, z0, z1), a, y, r, w, 0);
        u.saddle(ProcessUnit.saddleAt(z1 - .2 * length, w, z0, z1), a, y, r, w, 0);
    }

    /**
     * A nozzle low on a 2:1 head at the tangent line {@code tangent}, facing {@code sign} along z, at height {@code at}: its
     * default size within 0.85 of the head's radius from the axis.
     */
    private static Nozzle head(Role role, double a, double y, double at, double r, double depth, double tangent, int sign, double defaultOd) {
        double e = y - at, edge = (Math.abs(e) + PipeSizes.MAX_OUTSIDE / 2) / r;
        double under = depth * Math.sqrt(Math.max(0, 1 - edge * edge)), start = tangent + sign * (under - .03);
        double plane = sign > 0 ? Math.ceil(tangent + depth + ProcessUnit.NECK) : Math.floor(tangent - depth - ProcessUnit.NECK);
        double od = Math.min(defaultOd, 2 * (.85 * r - Math.abs(e)));
        return new Nozzle(role, new double[]{a, at, start}, 2, sign, Math.abs(plane - start), od, 0);
    }
}
